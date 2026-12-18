#![cfg_attr(not(debug_assertions), windows_subsystem = "windows")]

mod auth;
mod db;
mod discord_rpc;
mod downloads;
mod integrity;
mod minecraft;
mod models;
mod mods;
mod preflight;
mod recorder_and_import;
mod telemetry;
mod updater;

use std::fs;
use std::path::{Path, PathBuf};
use std::sync::atomic::Ordering;
use std::sync::Arc;
use chrono::Utc;
use serde_json::{json, Value};
use tauri::{AppHandle, Emitter, State};

use db::{default_hud_json, AppDb};
use minecraft::LauncherState;
use models::{AccountRecord, DownloadProgress, InstalledMod, JavaRuntimeInfo, LauncherSettings, LaunchStatus, McVersionSummary, ModrinthHit, ProfileRecord, ServerLiveStatus, SystemMetrics, UpdateState};

#[tauri::command]
fn open_external(url: String) -> Result<(), String> {
    if !url.starts_with("https://") && !url.starts_with("http://") {
        return Err("Blocked unsafe URL protocol.".into());
    }
    open::that(url).map_err(|e| e.to_string())
}

#[tauri::command]
fn open_folder(dir_path: String) -> Result<(), String> {
    let _ = std::fs::create_dir_all(&dir_path);
    open::that(dir_path).map_err(|e| e.to_string())
}

#[tauri::command]
fn accounts_list(db: State<AppDb>) -> Value {
    json!({ "accounts": db.list_accounts(), "activeAccountId": db.get_kv("active_account_id") })
}

#[tauri::command]
async fn accounts_sign_in_microsoft(app: AppHandle, db: State<'_, AppDb>) -> Result<AccountRecord, String> {
    auth::sign_in_microsoft(&app, &db).await
}

#[tauri::command]
async fn accounts_sign_in_elyby(db: State<'_, AppDb>, login: String, password: String) -> Result<AccountRecord, String> {
    auth::sign_in_elyby(&db, &login, &password).await
}

#[tauri::command]
fn accounts_add_offline(db: State<AppDb>, username: String) -> Result<AccountRecord, String> {
    auth::create_offline_account(&db, &username)
}

#[tauri::command]
fn accounts_set_active(app: AppHandle, db: State<AppDb>, id: String) -> Result<(), String> {
    db.set_kv("active_account_id", &id)?;
    let name = db.list_accounts().into_iter().find(|a| a.id == id).map(|a| a.username).unwrap_or_default();
    push_event_log(&app, &format!("[ACCOUNT] active account -> {}", name));
    Ok(())
}

#[tauri::command]
fn accounts_remove(db: State<AppDb>, id: String) -> Result<(), String> {
    auth::delete_ms_tokens(&id);
    db.delete_account(&id)
}

#[tauri::command]
fn profiles_list(db: State<AppDb>) -> Value {
    let mut profiles = db.list_profiles();
    for p in &mut profiles {
        minecraft::merge_hud_from_profile_file(p);
    }
    json!({ "profiles": profiles, "activeProfileId": db.get_kv("active_profile_id") })
}

#[tauri::command]
fn profiles_save(app: AppHandle, db: State<AppDb>, profile: ProfileRecord) -> Result<ProfileRecord, String> {
    db.upsert_profile(&profile)?;
    push_event_log(&app, &format!("[PROFILE] saved {} mc={} loader={} preset={} ram={}MB", profile.name, profile.mc_version, profile.mod_loader, profile.optimization_preset, profile.ram_mb));
    Ok(profile)
}

#[tauri::command]
fn profiles_create(app: AppHandle, db: State<AppDb>, name: String, mc_version: String, mod_loader: String, kind: String) -> Result<ProfileRecord, String> {
    let settings = db.get_settings();
    let id = format!("prof-{}", Utc::now().timestamp_millis());
    let slug: String = name.to_lowercase().chars().map(|c| if c.is_ascii_alphanumeric() { c } else { '-' }).collect();
    let p = ProfileRecord {
        id: id.clone(),
        name: name.trim().to_string(),
        kind,
        mc_version,
        mod_loader,
        loader_version: None,
        ram_mb: settings.default_ram_mb,
        java_path: settings.default_java_path,
        jvm_args: db::DEFAULT_OPTIMIZED_JVM_ARGS.into(),
        optimization_preset: "competitive".into(),
        renderer: None,
        hud_layout: default_hud_json(),
        game_dir: Path::new(&settings.minecraft_root_dir).join("profiles").join(format!("{}-{}", slug, &id[id.len().saturating_sub(4)..])).to_string_lossy().to_string(),
        resolution_width: 1280,
        resolution_height: 720,
        fullscreen: false,
        last_played_at: None,
        play_time_seconds: 0,
        created_at: Utc::now().to_rfc3339(),
    };
    db.upsert_profile(&p)?;
    db.set_kv("active_profile_id", &p.id)?;
    push_event_log(&app, &format!("[PROFILE] created {} mc={} loader={}", p.name, p.mc_version, p.mod_loader));
    if p.mod_loader == "fabric" {
        let _ = minecraft::deploy_minevex_core_mod(&p);
        let p_clone = p.clone();
        tauri::async_runtime::spawn(async move {
            let _ = minecraft::deploy_minevex_mod_pack(&p_clone, false).await;
        });
    }
    Ok(p)
}

fn decode_b64_chunk(input: &str) -> Result<Vec<u8>, String> {
    let mut out = Vec::with_capacity((input.len() * 3) / 4);
    let mut buf: u32 = 0;
    let mut bits: u32 = 0;
    for b in input.bytes() {
        let val = match b {
            b'A'..=b'Z' => b - b'A',
            b'a'..=b'z' => b - b'a' + 26,
            b'0'..=b'9' => b - b'0' + 52,
            b'+' => 62,
            b'/' => 63,
            b'=' | b'\r' | b'\n' | b' ' | b'\t' => continue,
            _ => return Err("Invalid base64 chunk payload.".into()),
        };
        buf = (buf << 6) | (val as u32);
        bits += 6;
        if bits >= 8 {
            bits -= 8;
            out.push(((buf >> bits) & 0xFF) as u8);
        }
    }
    Ok(out)
}

fn uploads_stage_dir() -> PathBuf {
    let dir = std::env::temp_dir().join("minevex-staged-uploads");
    let _ = fs::create_dir_all(&dir);
    dir
}

fn validate_staged_path(raw: &str) -> Result<PathBuf, String> {
    let stage_dir = uploads_stage_dir();
    let target = PathBuf::from(raw.trim());
    let parent = target.parent().ok_or_else(|| "Invalid staged path.".to_string())?;
    let grand = parent.parent().ok_or_else(|| "Invalid staged path.".to_string())?;
    if grand != stage_dir {
        return Err("Blocked path outside Minevex upload staging directory.".into());
    }
    let dir_name = parent.file_name().and_then(|n| n.to_str()).unwrap_or("");
    let file_name = target.file_name().and_then(|n| n.to_str()).unwrap_or("");
    if dir_name.is_empty() || file_name.is_empty() || dir_name.contains("..") || file_name.contains("..") {
        return Err("Invalid staged file name.".into());
    }
    Ok(stage_dir.join(dir_name).join(file_name))
}

#[tauri::command]
fn upload_stage_begin(file_name: String) -> Result<String, String> {
    let clean: String = Path::new(file_name.trim())
        .file_name()
        .and_then(|n| n.to_str())
        .unwrap_or("upload.bin")
        .chars()
        .map(|c| if c.is_ascii_alphanumeric() || c == '.' || c == '-' || c == '_' || c == ' ' { c } else { '_' })
        .collect();
    let safe = if clean.trim().is_empty() { "upload.bin".to_string() } else { clean.trim().to_string() };
    let session_dir = uploads_stage_dir().join(format!("{}-{}", Utc::now().timestamp_millis(), &uuid::Uuid::new_v4().simple().to_string()[..8]));
    fs::create_dir_all(&session_dir).map_err(|e| format!("Failed creating staging folder: {}", e))?;
    let staged = session_dir.join(safe);
    fs::File::create(&staged).map_err(|e| format!("Failed creating staged upload file: {}", e))?;
    Ok(staged.to_string_lossy().to_string())
}

#[tauri::command]
fn upload_stage_chunk(staged_path: String, chunk_b64: String) -> Result<u64, String> {
    use std::io::Write;
    let target = validate_staged_path(&staged_path)?;
    let bytes = decode_b64_chunk(&chunk_b64)?;
    let mut f = fs::OpenOptions::new()
        .append(true)
        .open(&target)
        .map_err(|e| format!("Failed opening staged upload file: {}", e))?;
    f.write_all(&bytes).map_err(|e| format!("Failed writing upload chunk: {}", e))?;
    let meta = f.metadata().map_err(|e| e.to_string())?;
    if meta.len() > 2 * 1024 * 1024 * 1024 {
        let _ = fs::remove_file(&target);
        return Err("Uploaded file exceeds 2 GB safety limit.".into());
    }
    Ok(meta.len())
}

#[tauri::command]
fn upload_stage_cleanup(staged_path: String) {
    if let Ok(target) = validate_staged_path(&staged_path) {
        let _ = fs::remove_file(&target);
        if let Some(parent) = target.parent() {
            let _ = fs::remove_dir(parent);
        }
    }
}

#[tauri::command]
fn profiles_import_zip(db: State<AppDb>, path: String, bytes: Option<Vec<u8>>) -> Result<Value, String> {
    let raw_name = Path::new(path.trim())
        .file_name()
        .and_then(|n| n.to_str())
        .unwrap_or("ImportedProfile.zip")
        .to_string();
    if !raw_name.to_ascii_lowercase().ends_with(".zip") {
        return Err(format!("Only .zip files are supported for Profile Upload (selected: {}).", raw_name));
    }

    let tmp_dir = std::env::temp_dir().join("minevex-profile-imports");
    let _ = fs::create_dir_all(&tmp_dir);
    let tmp_zip = tmp_dir.join(format!("import-{}.zip", Utc::now().timestamp_millis()));
    if let Some(ref data) = bytes {
        if data.len() > 500 * 1024 * 1024 {
            return Err("Profile archive exceeds 500 MB safety limit.".into());
        }
        if data.len() < 22 || &data[..2] != b"PK" {
            return Err("Invalid file: only valid .zip archives are allowed.".into());
        }
        fs::write(&tmp_zip, data).map_err(|e| format!("Failed staging zip: {}", e))?;
    } else {
        let src = Path::new(path.trim());
        let meta = fs::metadata(src).map_err(|e| format!("Could not read selected .zip: {}", e))?;
        if meta.len() > 2 * 1024 * 1024 * 1024 {
            return Err("Profile archive exceeds 2 GB safety limit.".into());
        }
        let mut f = fs::File::open(src).map_err(|e| format!("Could not open .zip: {}", e))?;
        let mut head = [0u8; 2];
        use std::io::Read;
        f.read_exact(&mut head).map_err(|_| "Invalid .zip archive.".to_string())?;
        if &head != b"PK" {
            return Err("Invalid file: only valid .zip archives are allowed.".into());
        }
        fs::copy(src, &tmp_zip).map_err(|e| format!("Failed staging zip: {}", e))?;
    }

    let result: Result<Value, String> = (|| {
        let zip_file = fs::File::open(&tmp_zip).map_err(|e| format!("Could not open .zip: {}", e))?;
        let mut archive = zip::ZipArchive::new(zip_file).map_err(|e| format!("Invalid .zip archive: {}", e))?;

        let mut common_root: Option<String> = None;
        let mut same_root = true;
        let mut detected_mc = "1.21.11".to_string();
        for i in 0..archive.len() {
            let entry = archive.by_index(i).map_err(|e| format!("Corrupt zip entry: {}", e))?;
            let raw = entry.name().replace('\\', "/");
            let trimmed = raw.trim_start_matches('/');
            if trimmed.is_empty() || trimmed.starts_with("__MACOSX/") {
                continue;
            }
            let lower = trimmed.to_ascii_lowercase();
            for v in ["26.3", "1.21.11", "1.21.10", "1.21.8", "1.21.5", "1.21.4", "1.21.1", "1.20.4", "1.20.1", "1.19.4", "1.18.2", "1.16.5", "1.12.2", "1.8.9"] {
                if lower.contains(v) {
                    detected_mc = v.to_string();
                    break;
                }
            }
            if let Some(slash) = trimmed.find('/') {
                let first = trimmed[..slash].to_string();
                if matches!(first.as_str(), "mods" | "config" | "resourcepacks" | "shaderpacks" | "saves") {
                    same_root = false;
                } else if let Some(ref cur) = common_root {
                    if cur != &first { same_root = false; }
                } else {
                    common_root = Some(first);
                }
            } else {
                same_root = false;
            }
        }
        let strip_prefix = if same_root { common_root.map(|r| format!("{}/", r)) } else { None };

        let settings = db.get_settings();
        let base_name = raw_name.trim_end_matches(".zip").trim_end_matches(".ZIP").trim().to_string();
        let clean_name = if base_name.is_empty() { "Imported Profile".to_string() } else { base_name.chars().take(48).collect() };
        let id = format!("prof-{}", Utc::now().timestamp_millis());
        let slug: String = clean_name.to_lowercase().chars().map(|c| if c.is_ascii_alphanumeric() { c } else { '-' }).collect();
        let game_dir_path = Path::new(&settings.minecraft_root_dir)
            .join("profiles")
            .join(format!("{}-{}", slug, &id[id.len().saturating_sub(4)..]));
        fs::create_dir_all(&game_dir_path).map_err(|e| format!("Could not create profile folder: {}", e))?;

        let mut files_extracted: usize = 0;
        let mut mods_count: usize = 0;
        let mut rp_count: usize = 0;
        let mut total_unpacked: u64 = 0;
        let max_unpacked: u64 = 1024 * 1024 * 1024; // 1 GiB decompression bomb guard

        for i in 0..archive.len() {
            let mut entry = archive.by_index(i).map_err(|e| format!("Corrupt zip entry: {}", e))?;
            let raw = entry.name().replace('\\', "/");
            let mut rel = raw.trim_start_matches('/').to_string();
            if rel.is_empty() || rel.starts_with("__MACOSX/") {
                continue;
            }
            if let Some(ref pref) = strip_prefix {
                if let Some(rest) = rel.strip_prefix(pref) {
                    rel = rest.to_string();
                }
            }
            if rel.is_empty() { continue; }
            // Zip-Slip guard: reject any path with .. or absolute/drive components
            let rel_path = Path::new(&rel);
            let mut safe_rel = PathBuf::new();
            let mut unsafe_entry = false;
            for comp in rel_path.components() {
                match comp {
                    std::path::Component::Normal(seg) => safe_rel.push(seg),
                    std::path::Component::CurDir => {}
                    _ => { unsafe_entry = true; break; }
                }
            }
            if unsafe_entry || safe_rel.as_os_str().is_empty() {
                continue;
            }
            let out_path = game_dir_path.join(&safe_rel);
            if entry.is_dir() {
                let _ = fs::create_dir_all(&out_path);
                continue;
            }
            if let Some(parent) = out_path.parent() {
                let _ = fs::create_dir_all(parent);
            }
            let mut out_file = fs::File::create(&out_path).map_err(|e| format!("Extract failed: {}", e))?;
            let copied = std::io::copy(&mut entry, &mut out_file).map_err(|e| format!("Extract failed: {}", e))?;
            total_unpacked = total_unpacked.saturating_add(copied);
            if total_unpacked > max_unpacked {
                return Err("Security block: extracted profile exceeds 1 GB safety limit.".into());
            }
            files_extracted += 1;
            let low = rel.to_ascii_lowercase();
            if low.starts_with("mods/") && low.ends_with(".jar") { mods_count += 1; }
            if low.starts_with("resourcepacks/") && low.ends_with(".zip") { rp_count += 1; }
        }

        let p = ProfileRecord {
            id: id.clone(),
            name: clean_name,
            kind: "custom".into(),
            mc_version: detected_mc,
            mod_loader: "fabric".into(),
            loader_version: None,
            ram_mb: settings.default_ram_mb,
            java_path: settings.default_java_path,
            jvm_args: db::DEFAULT_OPTIMIZED_JVM_ARGS.into(),
            optimization_preset: "competitive".into(),
            renderer: None,
            hud_layout: default_hud_json(),
            game_dir: game_dir_path.to_string_lossy().to_string(),
            resolution_width: 1280,
            resolution_height: 720,
            fullscreen: false,
            last_played_at: None,
            play_time_seconds: 0,
            created_at: Utc::now().to_rfc3339(),
        };
        db.upsert_profile(&p)?;
        db.set_kv("active_profile_id", &p.id)?;

        Ok(json!({
            "profile": p,
            "filesExtracted": files_extracted,
            "modsCount": mods_count,
            "resourcePacksCount": rp_count,
        }))
    })();

    let _ = fs::remove_file(&tmp_zip);
    result
}

#[tauri::command]
fn profiles_remove(db: State<AppDb>, id: String) -> Result<(), String> {
    if db.list_profiles().len() <= 1 { return Err("You must keep at least one profile.".into()); }
    db.delete_profile(&id)
}

#[tauri::command]
fn profiles_set_active(db: State<AppDb>, id: String) -> Result<(), String> {
    db.set_kv("active_profile_id", &id)
}

#[tauri::command]
fn profiles_save_hud(db: State<AppDb>, profile_id: String, layout: Value) -> Result<ProfileRecord, String> {
    let mut p = db.list_profiles().into_iter().find(|x| x.id == profile_id).ok_or("Profile not found")?;
    p.hud_layout = layout;
    db.upsert_profile(&p)?;
    minecraft::sync_hud_to_profile(&p)?;
    Ok(p)
}

#[tauri::command]
fn profiles_save_skin(
    db: State<AppDb>,
    profile_id: String,
    skin_name: String,
    skin_png_staged_path: Option<String>,
) -> Result<(), String> {
    let p = db.list_profiles().into_iter().find(|x| x.id == profile_id).ok_or("Profile not found")?;
    let skin_png = if let Some(path) = skin_png_staged_path {
        let staged = validate_staged_path(&path)?;
        let bytes = fs::read(&staged).map_err(|e| format!("Failed reading staged skin PNG: {}", e))?;
        let _ = fs::remove_file(staged);
        Some(bytes)
    } else {
        None
    };
    let active_aid = db.get_kv("active_account_id").unwrap_or_default();
    let skin_username = if active_aid.is_empty() {
        String::new()
    } else {
        db.list_accounts().into_iter().find(|a| a.id == active_aid).map(|a| a.username).unwrap_or_default()
    };
    // Remember the choice in the ACTIVE account's own slot so launching a
    // different account later never inherits this skin (and vice versa).
    if !active_aid.is_empty() {
        minecraft::store_account_skin_slot(&db, &active_aid, &skin_name, skin_png.as_deref());
    }
    minecraft::sync_skin_to_profile(&p, &skin_username, &skin_name, skin_png.as_deref())
}

#[tauri::command]
async fn versions_list(db: State<'_, AppDb>, include_snapshots: Option<bool>) -> Result<Vec<McVersionSummary>, String> {
    minecraft::fetch_mc_versions(&db.get_settings().minecraft_root_dir, include_snapshots.unwrap_or(false)).await
}

#[tauri::command]
async fn versions_install_fabric(db: State<'_, AppDb>, mc_version: String, loader_version: Option<String>) -> Result<Value, String> {
    let (custom_id, lv) = minecraft::install_fabric_profile(&db.get_settings().minecraft_root_dir, &mc_version, loader_version).await?;
    Ok(json!({ "customId": custom_id, "loaderVersion": lv }))
}

#[tauri::command]
async fn versions_download(
    app: AppHandle,
    db: State<'_, AppDb>,
    tracker: State<'_, Arc<downloads::DownloadTracker>>,
    mc_version: String,
    mod_loader: Option<String>,
) -> Result<Value, String> {
    let root = db.get_settings().minecraft_root_dir;
    let loader = mod_loader.unwrap_or_else(|| "fabric".into());
    minecraft::download_version_files(app, tracker.inner().clone(), &root, &mc_version, &loader).await
}

#[tauri::command]
fn versions_delete_installed(db: State<AppDb>, version_id: String) -> Result<(), String> {
    let target = Path::new(&db.get_settings().minecraft_root_dir).join("versions").join(&version_id);
    if target.exists() { std::fs::remove_dir_all(target).map_err(|e| e.to_string())?; }
    Ok(())
}

#[tauri::command]
async fn mods_search(query: String, mc_version: String, loader: String, project_type: String, offset: Option<u32>) -> Result<Vec<ModrinthHit>, String> {
    mods::search_modrinth(&query, &mc_version, &loader, &project_type, offset.unwrap_or(0)).await
}

#[tauri::command]
async fn mods_search_sorted(query: String, mc_version: String, loader: String, project_type: String, offset: Option<u32>, sort: Option<String>) -> Result<Vec<ModrinthHit>, String> {
    mods::search_modrinth_sorted(&query, &mc_version, &loader, &project_type, offset.unwrap_or(0), sort.as_deref().unwrap_or("")).await
}

/// Structured launcher-event logging for the Console + Debug Report events
/// section: mirrors the mobile [SIGNAL]/[MODSYNC]/... tags so bug reports
/// show installs, toggles, imports, updates and settings changes up front.
fn push_event_log(app: &AppHandle, msg: &str) {
    use tauri::Manager as _;
    if let Some(st) = app.try_state::<std::sync::Arc<crate::minecraft::LauncherState>>() {
        st.push_log(app, msg);
    } else {
        use tauri::Emitter as _;
        let _ = app.emit("launcher:log", format!("[{}] {}", Utc::now().format("%H:%M:%S"), msg));
    }
}

#[tauri::command]
async fn mods_search_curseforge(query: String, mc_version: String, loader: String, project_type: String, offset: Option<u32>, sort: Option<String>) -> Result<Vec<ModrinthHit>, String> {
    mods::search_curseforge(&query, &mc_version, &loader, &project_type, offset.unwrap_or(0), sort.as_deref().unwrap_or("")).await
}

#[tauri::command]
async fn mods_install(app: AppHandle, db: State<'_, AppDb>, profile_id: String, slug: String, kind: Option<String>) -> Result<Value, String> {
    let p = db.list_profiles().into_iter().find(|x| x.id == profile_id).ok_or("Profile not found")?;
    push_event_log(&app, &format!("[MODSYNC] install start slug={} kind={} profile={}", slug, kind.as_deref().unwrap_or("mod"), p.name));
    ensure_java_for_profile(&p)?;
    let result = mods::install_modrinth(&p, &slug, kind.as_deref().unwrap_or("mod")).await;
    match &result {
        Ok((installed, skipped)) => push_event_log(&app, &format!("[MODSYNC] installed slug={} files={:?} skipped={:?}", slug, installed, skipped)),
        Err(e) => push_event_log(&app, &format!("[MODSYNC] install FAILED slug={} err={}", slug, e)),
    }
    let (installed, skipped) = result?;
    Ok(json!({ "installed": installed, "skipped": skipped }))
}

/// Pet AI chat via the Rust backend: the webview fetch to minevex.site is
/// unreliable in Tauri (CORS preflight + Cloudflare browser checks rejected
/// WebView2 requests, so the pet always fell back to generic local replies).
/// reqwest from Rust has no CORS/browser fingerprint issues. Returns the
/// assistant reply text (empty on any upstream failure; caller falls back).
#[tauri::command]
async fn ai_assistant(message: String) -> Result<String, String> {
    let http = reqwest::Client::builder()
        .user_agent("MinevexClient/1.0")
        .timeout(std::time::Duration::from_secs(30))
        .build()
        .map_err(|e| e.to_string())?;
    let resp = http
        .post("https://minevex.site/api/ai/assistant")
        .json(&json!({ "message": message }))
        .send()
        .await
        .map_err(|e| e.to_string())?;
    if !resp.status().is_success() {
        return Err(format!("AI HTTP {}", resp.status()));
    }
    let v: Value = resp.json().await.map_err(|e| e.to_string())?;
    Ok(v.get("reply").and_then(|x| x.as_str()).unwrap_or("").trim().to_string())
}

#[tauri::command]
async fn mods_list_installed(db: State<'_, AppDb>, profile_id: String, kind: Option<String>) -> Result<Vec<InstalledMod>, String> {
    let p = db.list_profiles().into_iter().find(|x| x.id == profile_id).ok_or("Profile not found")?;
    let mut mods = mods::list_installed_content(&p, kind.as_deref().unwrap_or("mod"));
    mods::enrich_installed_from_modrinth(&mut mods).await;
    // CF-installed mods without saved profile data get their real CF
    // title/icon/categories here too (strict title match, best-effort).
    mods::enrich_installed_from_curseforge(&mut mods).await;
    Ok(mods)
}

#[tauri::command]
fn mods_upload_file(
    app: AppHandle,
    db: State<AppDb>,
    profile_id: String,
    path: String,
    kind: Option<String>,
    bytes: Option<Vec<u8>>,
) -> Result<String, String> {
    let p = db.list_profiles().into_iter().find(|x| x.id == profile_id).ok_or("Profile not found")?;
    // `bytes` is a Tauri v2 fallback: a webview <input type="file"> exposes the
    // file contents but no absolute path, so the renderer passes both.
    let result = mods::upload_content(&p, &path, kind.as_deref().unwrap_or("mod"), bytes.as_deref());
    match &result {
        Ok(name) => push_event_log(&app, &format!("[IMPORT] uploaded {} -> profile {}", name, p.name)),
        Err(e) => push_event_log(&app, &format!("[IMPORT] upload FAILED {} err={}", path, e)),
    }
    result
}

#[tauri::command]
fn mods_toggle(app: AppHandle, db: State<AppDb>, profile_id: String, file_name: String, kind: Option<String>) -> Result<(), String> {
    let p = db.list_profiles().into_iter().find(|x| x.id == profile_id).ok_or("Profile not found")?;
    let result = mods::toggle_content(&p, &file_name, kind.as_deref().unwrap_or("mod"));
    match &result {
        Ok(_) => push_event_log(&app, &format!("[MODSYNC] toggled {} -> {}", file_name, if file_name.ends_with(".disabled") { "enabled" } else { "disabled" })),
        Err(e) => push_event_log(&app, &format!("[MODSYNC] toggle FAILED {} err={}", file_name, e)),
    }
    result
}

#[tauri::command]
async fn mods_deploy_minevex_pack(app: AppHandle, db: State<'_, AppDb>, profile_id: String) -> Result<Value, String> {
    let p = db.list_profiles().into_iter().find(|x| x.id == profile_id).ok_or("Profile not found")?;
    push_event_log(&app, &format!("[MODSYNC] pack sync start profile={}", p.name));
    let (installed, skipped) = minecraft::deploy_minevex_mod_pack(&p, true).await;
    push_event_log(&app, &format!("[MODSYNC] pack sync done profile={} installed={:?} skipped={:?}", p.name, installed, skipped));
    Ok(json!({ "installed": installed, "skipped": skipped }))
}

#[tauri::command]
async fn mods_install_modpack(app: AppHandle, db: State<'_, AppDb>, slug: String, title: String) -> Result<Value, String> {
    let settings = db.get_settings();
    push_event_log(&app, &format!("[MODSYNC] modpack install start slug={} title={}", slug, title));
    let pack_result = mods::install_modrinth_modpack(&settings.minecraft_root_dir, &slug, &title).await;
    match &pack_result {
        Ok((pack_name, mc_version, _, mods_installed, overrides_extracted)) => push_event_log(&app, &format!("[MODSYNC] modpack installed {} mc={} mods={} overrides={}", pack_name, mc_version, mods_installed, overrides_extracted)),
        Err(e) => push_event_log(&app, &format!("[MODSYNC] modpack install FAILED slug={} err={}", slug, e)),
    }
    let (pack_name, mc_version, game_dir, mods_installed, overrides_extracted) = pack_result?;
    let id = format!("pack-{}", Utc::now().timestamp_millis());
    let profile = ProfileRecord {
        id: id.clone(),
        name: pack_name,
        kind: "modded".into(),
        mc_version,
        mod_loader: "fabric".into(),
        loader_version: None,
        ram_mb: settings.default_ram_mb.max(3072),
        java_path: settings.default_java_path,
        jvm_args: db::DEFAULT_OPTIMIZED_JVM_ARGS.into(),
        optimization_preset: "balanced".into(),
        renderer: None,
        hud_layout: default_hud_json(),
        game_dir: game_dir.to_string_lossy().to_string(),
        resolution_width: 1280,
        resolution_height: 720,
        fullscreen: false,
        last_played_at: None,
        play_time_seconds: 0,
        created_at: Utc::now().to_rfc3339(),
    };
    db.upsert_profile(&profile)?;
    db.set_kv("active_profile_id", &profile.id)?;
    Ok(json!({
        "profile": profile,
        "modsInstalled": mods_installed,
        "overridesExtracted": overrides_extracted
    }))
}

#[tauri::command]
fn mods_remove(app: AppHandle, db: State<AppDb>, profile_id: String, file_name: String, kind: Option<String>) -> Result<(), String> {
    let p = db.list_profiles().into_iter().find(|x| x.id == profile_id).ok_or("Profile not found")?;
    let result = mods::remove_content(&p, &file_name, kind.as_deref().unwrap_or("mod"));
    match &result {
        Ok(_) => push_event_log(&app, &format!("[MODSYNC] removed {} from profile {}", file_name, p.name)),
        Err(e) => push_event_log(&app, &format!("[MODSYNC] remove FAILED {} err={}", file_name, e)),
    }
    result
}

#[tauri::command]
async fn opt_apply_preset(app: AppHandle, db: State<'_, AppDb>, profile_id: String, preset_id: String, install_mods: bool) -> Result<Value, String> {
    let mut p = db.list_profiles().into_iter().find(|x| x.id == profile_id).ok_or("Profile not found")?;
    let applied = minecraft::apply_options_preset(&p, &preset_id)?;
    push_event_log(&app, &format!("[SETTINGS] preset applied profile={} preset={} keys={}", p.name, preset_id, applied));
    p.optimization_preset = preset_id.clone();
    // Previously the preset only changed visuals. Apply a sensible RAM target too so a
    // low-end profile actually runs with a smaller heap instead of keeping 4-8GB.
    let mut sys = sysinfo::System::new();
    sys.refresh_memory();
    let total_mb = (sys.total_memory() / (1024 * 1024) as u64).max(2048) as u32;
    let target: u32 = match preset_id.as_str() {
        "low-end" => 2048,
        "competitive" => 4096,
        _ => 3072,
    };
    p.ram_mb = target.min(total_mb * 3 / 4).max(1024);
    db.upsert_profile(&p)?;
    let mut installed = Vec::new();
    let mut skipped = Vec::new();
    let mut warnings = Vec::new();
    let pack_marker = Path::new(&p.game_dir).join(".minevex-pack-v1");
    if install_mods && p.mod_loader != "vanilla" && !pack_marker.exists() {
        for slug in ["sodium", "lithium", "ferrite-core", "immediatelyfast", "entityculling"] {
            match mods::install_modrinth(&p, slug, "mod").await {
                Ok((ins, sk)) => { installed.extend(ins); skipped.extend(sk); }
                Err(e) => warnings.push(format!("{}: {}", slug, e)),
            }
        }
    }
    Ok(json!({ "appliedSettings": applied, "installedMods": installed, "skippedMods": skipped, "warnings": warnings }))
}

#[tauri::command]
fn opt_restore_options(db: State<AppDb>, profile_id: String) -> Result<bool, String> {
    let p = db.list_profiles().into_iter().find(|x| x.id == profile_id).ok_or("Profile not found")?;
    Ok(minecraft::restore_options(&p))
}

fn ensure_java_for_profile(_p: &ProfileRecord) -> Result<(), String> {
    // Compatible Java (Java 25 for MC 26.3, Java 21 for MC 1.21.11) is automatically
    // resolved or downloaded via Rust inside launch_minecraft — never block Play or mod install.
    Ok(())
}

#[tauri::command]
async fn launcher_play(app: AppHandle, db: State<'_, AppDb>, launcher: State<'_, Arc<LauncherState>>, profile_id: String, server_address: Option<String>) -> Result<(), String> {
    let mut p = db.list_profiles().into_iter().find(|x| x.id == profile_id).ok_or("Profile not found")?;
    ensure_java_for_profile(&p)?;
    let active_acc = db.get_kv("active_account_id").ok_or("Please sign in with Microsoft or create an Offline Account first.")?;
    let acc = db.list_accounts().into_iter().find(|a| a.id == active_acc).ok_or("Active account not found.")?;
    let settings = db.get_settings();
    let root = settings.minecraft_root_dir;
    // Skin sync: write the LAUNCHING account's own saved skin slot into the
    // profile (or clear the override when it has none), so SP/MP never wear
    // another account's uploaded PNG / skin-name.
    minecraft::sync_launching_account_skin(&db, &p, &acc);
    minecraft::write_saved_accounts_fallback(&p, &db.list_accounts());
    p.last_played_at = Some(Utc::now().to_rfc3339());
    let _ = db.upsert_profile(&p);
    minecraft::launch_minecraft(app, launcher.inner().clone(), root, p, acc, server_address).await
}

fn find_profile(db: &AppDb, profile_id: &str) -> Result<ProfileRecord, String> {
    db.list_profiles().into_iter().find(|x| x.id == profile_id).ok_or_else(|| "Profile not found".to_string())
}

#[tauri::command]
fn launcher_preflight(db: State<AppDb>, profile_id: String) -> Result<Vec<preflight::LaunchIssue>, String> {
    let p = find_profile(&db, &profile_id)?;
    Ok(preflight::preflight(&db, &p))
}

#[tauri::command]
fn launcher_preflight_fix(db: State<AppDb>, profile_id: String, issue_ids: Vec<String>) -> Result<Vec<String>, String> {
    let p = find_profile(&db, &profile_id)?;
    Ok(preflight::apply_fixes(&p, &issue_ids))
}

#[tauri::command]
fn launcher_preflight_ignore(db: State<AppDb>, issue_ids: Vec<String>) -> Result<(), String> {
    for id in issue_ids {
        preflight::ignore(&db, &id)?;
    }
    Ok(())
}

#[tauri::command]
fn launcher_preflight_reset(db: State<AppDb>) {
    preflight::reset_ignored(&db);
}

#[tauri::command]
fn debug_report(db: State<AppDb>, launcher: State<Arc<LauncherState>>, profile_id: String) -> Result<String, String> {
    let p = find_profile(&db, &profile_id)?;
    let logs = launcher.logs.lock().unwrap().clone();
    Ok(preflight::build_debug_report(&p, &logs, env!("CARGO_PKG_VERSION")))
}

#[tauri::command]
fn launcher_stop(launcher: State<Arc<LauncherState>>) {
    let mut child_guard = launcher.child.lock().unwrap();
    if let Some(ref mut ch) = *child_guard {
        // Mark this as an intentional stop before killing: Windows reports a killed
        // process as exit code 1, which the exit monitor would otherwise call a crash.
        launcher.stop_requested.store(true, Ordering::SeqCst);
        let _ = ch.kill();
    }
}

#[tauri::command]
fn launcher_status(launcher: State<Arc<LauncherState>>) -> LaunchStatus {
    launcher.status.lock().unwrap().clone()
}

#[tauri::command]
fn launcher_logs(launcher: State<Arc<LauncherState>>) -> Vec<String> {
    launcher.logs.lock().unwrap().clone()
}

#[tauri::command]
async fn system_detect_java() -> Vec<JavaRuntimeInfo> {
    tokio::task::spawn_blocking(minecraft::detect_java_runtimes)
        .await
        .unwrap_or_default()
}

#[tauri::command]
async fn system_install_java(
    app: AppHandle,
    tracker: State<'_, Arc<downloads::DownloadTracker>>,
    major: u32,
) -> Result<String, String> {
    minecraft::install_java(app, tracker.inner().clone(), major).await
}

#[tauri::command]
fn system_metrics(launcher: State<Arc<LauncherState>>) -> SystemMetrics {
    let st = launcher.status.lock().unwrap();
    mods::collect_system_metrics(st.state == "running", st.pid, st.started_at)
}

#[tauri::command]
async fn system_server_status(address: String) -> ServerLiveStatus {
    mods::fetch_server_status(&address).await
}

#[tauri::command]
async fn system_download_staged_build(
    app: AppHandle,
    tracker: State<'_, Arc<downloads::DownloadTracker>>,
    sha: String,
) -> Result<String, String> {
    updater::download_staged_build(app, tracker.inner().clone(), sha).await
}

#[tauri::command]
fn downloads_list(tracker: State<'_, Arc<downloads::DownloadTracker>>) -> Vec<DownloadProgress> {
    tracker.list()
}

#[tauri::command]
fn downloads_cancel(id: String, app: AppHandle, tracker: State<'_, Arc<downloads::DownloadTracker>>) {
    tracker.cancel(&app, &id);
}

#[tauri::command]
async fn telemetry_report(
    db: State<'_, AppDb>,
    event: String,
    platform: String,
    version: String,
    client_id: String,
) -> Result<(), String> {
    telemetry::report(&db, &event, &platform, &version, &client_id).await
}

#[tauri::command]
async fn site_news_feed() -> Value {
    mods::fetch_site_feed().await
}

#[tauri::command]
fn settings_get(db: State<AppDb>) -> LauncherSettings {
    db.get_settings()
}

#[tauri::command]
fn settings_save(db: State<AppDb>, patch: Value) -> Result<LauncherSettings, String> {
    let mut cur = serde_json::to_value(db.get_settings()).map_err(|e| e.to_string())?;
    if let (Some(co), Some(po)) = (cur.as_object_mut(), patch.as_object()) {
        for (k, v) in po { co.insert(k.clone(), v.clone()); }
    }
    let next: LauncherSettings = serde_json::from_value(cur).map_err(|e| e.to_string())?;
    db.save_settings(&next)?;
    Ok(next)
}

#[tauri::command]
fn settings_clear_data(
    db: State<AppDb>,
    launcher: State<Arc<LauncherState>>,
    delete_game_files: bool,
) -> Result<(), String> {
    let st = launcher.status.lock().unwrap();
    if st.state == "running" || st.state == "launching" || st.state == "preparing" {
        return Err("Stop Minecraft first before clearing launcher data.".to_string());
    }
    drop(st);
    db.clear_all_data(delete_game_files)
}

#[tauri::command]
fn updates_state(updater: State<Arc<updater::UpdaterState>>) -> UpdateState {
    updater.get()
}

#[tauri::command]
fn mouse_speed_get(db: State<'_, AppDb>) -> i64 {
    db.get_kv("mouse_speed_pct")
        .and_then(|v| v.parse::<i64>().ok())
        .unwrap_or(100)
        .clamp(1, 300)
}

#[tauri::command]
fn mouse_speed_set(db: State<'_, AppDb>, pct: i64) -> Result<(), String> {
    db.set_kv("mouse_speed_pct", &pct.clamp(1, 300).to_string())
}

#[tauri::command]
async fn updates_check(app: AppHandle, updater: State<'_, Arc<updater::UpdaterState>>) -> Result<UpdateState, String> {
    Ok(updater::check_updates(app, updater.inner().clone()).await)
}

#[tauri::command]
async fn updates_install(
    app: AppHandle,
    updater: State<'_, Arc<updater::UpdaterState>>,
    db: State<'_, AppDb>,
    tracker: State<'_, Arc<downloads::DownloadTracker>>,
) -> Result<UpdateState, String> {
    updater::download_and_install(app, updater.inner().clone(), db.inner().clone(), tracker.inner().clone()).await
}

#[tauri::command]
async fn worlds_import_offline(
    app: AppHandle,
    db: State<'_, AppDb>,
    profile_id: String,
    mode: String,
    path: Option<String>,
) -> Result<Option<recorder_and_import::WorldImportResult>, String> {
    let p = db.list_profiles().into_iter().find(|x| x.id == profile_id).ok_or("Profile not found")?;
    recorder_and_import::import_world_offline(app, p, mode, path).await
}

#[tauri::command]
fn mods_detect_importers(
    db: State<AppDb>,
    profile_id: String,
) -> Result<Vec<recorder_and_import::DetectedModImporter>, String> {
    let p = db.list_profiles().into_iter().find(|x| x.id == profile_id).ok_or("Profile not found")?;
    Ok(recorder_and_import::detect_mod_importers(&p))
}

#[tauri::command]
async fn mods_import_direct(
    db: State<'_, AppDb>,
    profile_id: String,
    importer_id: String,
) -> Result<Option<Value>, String> {
    let p = db.list_profiles().into_iter().find(|x| x.id == profile_id).ok_or("Profile not found")?;
    recorder_and_import::import_mod_assets_direct(p, importer_id).await
}

#[tauri::command]
fn recorder_get_videos_dir() -> String {
    recorder_and_import::RecorderState::videos_dir().to_string_lossy().to_string()
}

#[tauri::command]
fn recorder_open_videos_dir() -> Result<(), String> {
    let dir = recorder_and_import::RecorderState::videos_dir();
    open::that(dir).map_err(|e| e.to_string())
}

#[tauri::command]
fn recorder_start_file(
    rec: State<Arc<recorder_and_import::RecorderState>>,
    ext: String,
) -> Result<Value, String> {
    let (id, path) = rec.start_file(&ext)?;
    Ok(json!({ "id": id, "path": path }))
}

#[tauri::command]
fn recorder_write_chunk(
    rec: State<Arc<recorder_and_import::RecorderState>>,
    id: String,
    bytes: Vec<u8>,
) -> Result<u64, String> {
    rec.write_chunk(&id, &bytes)
}

#[tauri::command]
fn recorder_finish_file(
    rec: State<Arc<recorder_and_import::RecorderState>>,
    id: String,
) -> Result<Value, String> {
    rec.finish_file(&id)
}

#[tauri::command]
fn recorder_set_hotkeys(
    app: AppHandle,
    rec: State<Arc<recorder_and_import::RecorderState>>,
    toggle_key: String,
    pause_key: String,
) -> Result<(), String> {
    rec.set_hotkeys(toggle_key, pause_key);
    rec.ensure_hotkey_listener(app);
    Ok(())
}

#[tauri::command]
fn recorder_set_floating_hud(app: AppHandle, open: bool) -> Result<(), String> {
    recorder_and_import::set_floating_hud(&app, open)
}

#[tauri::command]
fn recorder_hud_action(app: AppHandle, action: String) -> Result<(), String> {
    app.emit("recorder-hud-action", json!({ "action": action })).map_err(|e| e.to_string())
}

#[tauri::command]
fn recorder_hud_sync(app: AppHandle, recording: bool, paused: bool, elapsed_sec: u64, mic_on: bool) -> Result<(), String> {
    app.emit("recorder-hud-state", json!({
        "recording": recording,
        "paused": paused,
        "elapsedSec": elapsed_sec,
        "micOn": mic_on,
    })).map_err(|e| e.to_string())
}

fn main() {
    updater::cleanup_old_binary();
    let db = AppDb::open().expect("Failed to initialize Minevex database");
    let launcher = Arc::new(LauncherState::new());
    let updater_state = Arc::new(updater::UpdaterState::new());
    let download_tracker = Arc::new(downloads::DownloadTracker::new());
    let recorder_state = Arc::new(recorder_and_import::RecorderState::new());
    let discord_rpc = discord_rpc::DiscordRpcManager::start(db.clone());

    // Telemetry runs entirely in the background: one client_use per session and a
    // 60s flush loop for queued events. Nothing here blocks startup. The session
    // event is only queued when the user has enabled telemetry in settings.
    telemetry::start_flush_loop(db.clone());
    if db.get_settings().enable_telemetry {
        telemetry::fire(&db, "client_use");
    }

    tauri::Builder::default()
        .setup(|app| {
            if let Err(reason) = integrity::verify_pc_integrity(app.handle()) {
                eprintln!("[Minevex Security] {}", reason);
                std::process::exit(1);
            }
            Ok(())
        })
        .manage(db)
        .manage(launcher)
        .manage(updater_state)
        .manage(download_tracker)
        .manage(recorder_state)
        .manage(discord_rpc)
        .invoke_handler(tauri::generate_handler![
            open_external, open_folder,
            upload_stage_begin, upload_stage_chunk, upload_stage_cleanup,
            worlds_import_offline, mods_detect_importers, mods_import_direct,
            recorder_get_videos_dir, recorder_open_videos_dir, recorder_start_file, recorder_write_chunk, recorder_finish_file,
            recorder_set_hotkeys, recorder_set_floating_hud, recorder_hud_action, recorder_hud_sync,
            accounts_list, accounts_sign_in_microsoft, accounts_sign_in_elyby, accounts_add_offline, accounts_set_active, accounts_remove,
            profiles_list, profiles_save, profiles_create, profiles_import_zip, profiles_remove, profiles_set_active, profiles_save_hud, profiles_save_skin,
            versions_list, versions_install_fabric, versions_download, versions_delete_installed,
            mods_search, mods_search_sorted, mods_search_curseforge, mods_install, mods_list_installed, mods_upload_file, mods_toggle, mods_remove, mods_deploy_minevex_pack, mods_install_modpack,
            ai_assistant,
            opt_apply_preset, opt_restore_options,
            launcher_play, launcher_stop, launcher_status, launcher_logs,
            launcher_preflight, launcher_preflight_fix, launcher_preflight_ignore, launcher_preflight_reset, debug_report,
            system_detect_java, system_install_java, system_metrics, system_server_status, site_news_feed,
            system_download_staged_build, telemetry_report, downloads_list, downloads_cancel,
            settings_get, settings_save, settings_clear_data, updates_state, updates_check, updates_install,
            mouse_speed_get, mouse_speed_set
        ])
        .run(tauri::generate_context!())
        .expect("Error running Minevex Client");
}
