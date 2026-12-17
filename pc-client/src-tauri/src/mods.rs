use std::collections::HashSet;
use std::fs;
use std::path::{Path, PathBuf};
use chrono::Utc;
use serde_json::Value;
use sha1::Sha1;
use sha2::{Digest, Sha256};
use sysinfo::{CpuRefreshKind, Disks, MemoryRefreshKind, Pid, ProcessRefreshKind, RefreshKind, System};

use crate::models::{InstalledMod, ModrinthHit, ProfileRecord, ServerLiveStatus, SystemMetrics};

const MODRINTH: &str = "https://api.modrinth.com/v2";
/// Modrinth project id of Fabric API, required by the bundled Minevex Core mod.
const FABRIC_API_PROJECT_ID: &str = "P7dR8mSH";

fn content_dir(profile: &ProfileRecord, kind: &str) -> PathBuf {
    let sub = match kind {
        "resourcepack" => "resourcepacks",
        "shader" => "shaderpacks",
        "schematic" => "schematics",
        _ => "mods",
    };
    let p = Path::new(&profile.game_dir).join(sub);
    let _ = fs::create_dir_all(&p);
    p
}

fn is_schematic_ext(ext: &str) -> bool {
    matches!(ext, "litematic" | "schem" | "schematic" | "nbt")
}

/// OptiFine/Iris shader zip: has a shaders/ entry and no pack.mcmeta
/// (resource packs carry pack.mcmeta). Mirrors the mobile import guard.
fn zip_looks_like_shader_pack(path: &Path) -> bool {
    let f = match fs::File::open(path) {
        Ok(f) => f,
        Err(_) => return false,
    };
    let mut archive = match zip::ZipArchive::new(f) {
        Ok(a) => a,
        Err(_) => return false,
    };
    let mut has_shaders = false;
    for i in 0..archive.len() {
        let entry = match archive.by_index(i) {
            Ok(e) => e,
            Err(_) => continue,
        };
        let n = entry.name().replace('\\', "/").to_ascii_lowercase();
        if n.ends_with("pack.mcmeta") {
            return false;
        }
        if n.starts_with("shaders/") || n.contains("/shaders/") {
            has_shaders = true;
        }
    }
    has_shaders
}

fn has_worldedit_mod(profile: &ProfileRecord) -> bool {
    let mods_dir = Path::new(&profile.game_dir).join("mods");
    if let Ok(rd) = fs::read_dir(mods_dir) {
        for e in rd.flatten() {
            let n = e.file_name().to_string_lossy().to_ascii_lowercase();
            if n.ends_with(".jar") && (n.contains("worldedit") || n.contains("fawe")) {
                return true;
            }
        }
    }
    false
}

/// Maximum accepted upload size (200 MiB). Anything larger is rejected before
/// a destination file is created.
const MAX_UPLOAD_BYTES: u64 = 200 * 1024 * 1024;

/// Reduce a user-supplied path to a single safe file name component. Separators,
/// traversal segments, and `.disabled` names are rejected outright; the upload
/// feature must never enable or alter a mod that is already installed.
fn sanitize_upload_name(raw: &str) -> Result<String, String> {
    let base = raw.replace('\\', "/").rsplit('/').next().unwrap_or("").trim().to_string();
    if base.is_empty() || base == "." || base == ".." {
        return Err("Invalid file name.".into());
    }
    if base.to_ascii_lowercase().contains(".disabled") {
        return Err("Files ending in .disabled cannot be uploaded. Remove that suffix first.".into());
    }
    let mut clean = String::with_capacity(base.len());
    for ch in base.chars() {
        let safe = ch.is_ascii_alphanumeric()
            || matches!(ch, '.' | '-' | '_' | ' ' | '(' | ')' | '[' | ']' | '+' | ',' | '\'');
        clean.push(if safe { ch } else { '_' });
    }
    let clean = clean.trim_start_matches('.').to_string();
    if clean.is_empty() {
        return Err("Invalid file name.".into());
    }
    Ok(clean)
}

/// Copy one user-selected jar/zip into the profile content directory using a
/// sanitized base name. Existing files are never overwritten, and the copy is
/// removed again if the archive cannot be opened. No entry is extracted and no
/// code from the archive is executed.
pub fn upload_content(
    profile: &ProfileRecord,
    path: &str,
    kind: &str,
    bytes: Option<&[u8]>,
) -> Result<String, String> {
    let name = sanitize_upload_name(path)?;
    let ext = Path::new(&name)
        .extension()
        .and_then(|e| e.to_str())
        .unwrap_or("")
        .to_ascii_lowercase();
    let allowed = if kind == "mod" {
        ext == "jar" || ext == "zip"
    } else if kind == "schematic" {
        is_schematic_ext(&ext) || ext == "zip"
    } else {
        ext == "zip"
    };
    if !allowed {
        return Err(if kind == "mod" {
            "Only .jar and .zip files can be uploaded as mods.".into()
        } else if kind == "schematic" {
            "Only .litematic, .schem, .schematic, .nbt, or .zip files can be uploaded as schematics.".into()
        } else {
            "Only .zip files can be uploaded for this content type.".into()
        });
    }

    // Resolve and size-check the source before creating anything on disk.
    let mut source_file = None;
    let len = if let Some(b) = bytes {
        b.len() as u64
    } else {
        let f = fs::File::open(path).map_err(|e| format!("Cannot open file: {}", e))?;
        let len = f.metadata().map_err(|e| e.to_string())?.len();
        source_file = Some(f);
        len
    };
    if len == 0 {
        return Err("The selected file is empty.".into());
    }
    if len > MAX_UPLOAD_BYTES {
        return Err(format!(
            "File is too large ({} MB). The upload limit is 200 MB.",
            len / (1024 * 1024)
        ));
    }

    let dir = content_dir(profile, kind);
    let dest = dir.join(&name);
    // create_new gives a clear error instead of silently replacing a file the
    // user may already have installed.
    let mut out = fs::OpenOptions::new()
        .write(true)
        .create_new(true)
        .open(&dest)
        .map_err(|e| {
            if e.kind() == std::io::ErrorKind::AlreadyExists {
                format!("A file named '{}' already exists. Remove it before uploading again.", name)
            } else {
                format!("Cannot create '{}': {}", name, e)
            }
        })?;

    let copied = (|| -> Result<(), String> {
        use std::io::{self, Write};
        match bytes {
            Some(b) => out.write_all(b).map_err(|e| e.to_string())?,
            None => {
                let mut f = source_file.take().ok_or_else(|| "Source file missing".to_string())?;
                io::copy(&mut f, &mut out).map_err(|e| e.to_string())?;
            }
        }
        out.flush().map_err(|e| e.to_string())
    })();
    drop(out);
    if let Err(e) = copied {
        let _ = fs::remove_file(&dest);
        return Err(e);
    }

    // Bulk Mods (.zip): extract every valid .jar mod inside the archive into mods/
    if kind == "mod" && ext == "zip" {
        let mut extracted = 0usize;
        let result = (|| -> Result<usize, String> {
            let f = fs::File::open(&dest).map_err(|e| format!("Cannot open '{}': {}", name, e))?;
            let mut archive = zip::ZipArchive::new(f)
                .map_err(|e| format!("'{}' is not a valid zip archive: {}", name, e))?;
            for i in 0..archive.len() {
                let mut entry = archive.by_index(i).map_err(|e| e.to_string())?;
                if entry.is_dir() { continue; }
                let entry_name = entry.name().replace('\\', "/");
                if entry_name.contains("__MACOSX/") { continue; }
                let base = entry_name.rsplit('/').next().unwrap_or("");
                if base.starts_with("._") || !base.to_ascii_lowercase().ends_with(".jar") { continue; }
                let safe = sanitize_upload_name(base)?;
                let mut data = Vec::new();
                std::io::Read::read_to_end(&mut entry, &mut data).map_err(|e| e.to_string())?;
                if data.len() < 64 || &data[0..2] != b"PK" { continue; }
                fs::write(dir.join(&safe), &data).map_err(|e| format!("Failed writing '{}': {}", safe, e))?;
                extracted += 1;
            }
            Ok(extracted)
        })();
        let _ = fs::remove_file(&dest);
        let count = result?;
        if count == 0 {
            return Err(format!("No valid .jar mod files were found inside '{}'.", name));
        }
        return Ok(format!("{} mod(s) from {}", count, name));
    }

    // Schematics (.litematic, .schem, .schematic, .nbt, or .zip bundle)
    if kind == "schematic" {
        let we_dir = if has_worldedit_mod(profile) {
            let p = Path::new(&profile.game_dir).join("config").join("worldedit").join("schematics");
            let _ = fs::create_dir_all(&p);
            Some(p)
        } else {
            None
        };
        if ext == "zip" {
            let mut extracted = 0usize;
            let result = (|| -> Result<usize, String> {
                let f = fs::File::open(&dest).map_err(|e| format!("Cannot open '{}': {}", name, e))?;
                let mut archive = zip::ZipArchive::new(f)
                    .map_err(|e| format!("'{}' is not a valid zip archive: {}", name, e))?;
                for i in 0..archive.len() {
                    let mut entry = archive.by_index(i).map_err(|e| e.to_string())?;
                    if entry.is_dir() { continue; }
                    let entry_name = entry.name().replace('\\', "/");
                    if entry_name.contains("__MACOSX/") { continue; }
                    let base = entry_name.rsplit('/').next().unwrap_or("");
                    if base.starts_with("._") { continue; }
                    let e_ext = Path::new(base).extension().and_then(|s| s.to_str()).unwrap_or("").to_ascii_lowercase();
                    if !is_schematic_ext(&e_ext) { continue; }
                    let safe = sanitize_upload_name(base)?;
                    let mut data = Vec::new();
                    std::io::Read::read_to_end(&mut entry, &mut data).map_err(|e| e.to_string())?;
                    fs::write(dir.join(&safe), &data).map_err(|e| format!("Failed writing '{}': {}", safe, e))?;
                    if let Some(ref wd) = we_dir {
                        if e_ext == "schem" || e_ext == "schematic" {
                            let _ = fs::write(wd.join(&safe), &data);
                        }
                    }
                    extracted += 1;
                }
                Ok(extracted)
            })();
            let _ = fs::remove_file(&dest);
            let count = result?;
            if count == 0 {
                return Err(format!("No schematic files (.litematic/.schem/.schematic/.nbt) found inside '{}'.", name));
            }
            return Ok(format!("{} schematic(s) from {}", count, name));
        }
        if let Some(ref wd) = we_dir {
            if ext == "schem" || ext == "schematic" {
                let _ = fs::copy(&dest, wd.join(&name));
            }
        }
        return Ok(name);
    }

    // Read-only check: opening the archive reads its central directory only.
    // Nothing is extracted, and no class or code inside is inspected or run.
    let verified = fs::File::open(&dest)
        .map_err(|e| format!("Cannot verify '{}': {}", name, e))
        .and_then(|f| {
            zip::ZipArchive::new(f)
                .map(|_| ())
                .map_err(|e| format!("'{}' is not a valid zip/jar archive: {}", name, e))
        });
    if let Err(e) = verified {
        let _ = fs::remove_file(&dest);
        return Err(e);
    }

    // Same misroute protection as mobile: a shader zip picked as a texture pack
    // belongs in shaderpacks/; a non-shader zip picked as a shader is rejected
    // instead of crashing Iris when the pack is enabled.
    if ext == "zip" && (kind == "shader" || kind == "resourcepack") {
        let looks_like_shader = zip_looks_like_shader_pack(&dest);
        if kind == "shader" && !looks_like_shader {
            let _ = fs::remove_file(&dest);
            return Err(format!(
                "'{}' is not a shader pack (no shaders/ folder inside). If this is a texture pack, import it via Texture Packs instead.",
                name
            ));
        }
        if kind == "resourcepack" && looks_like_shader {
            let sp_dir = content_dir(profile, "shader");
            let sp_dest = sp_dir.join(&name);
            if sp_dest.exists() {
                let _ = fs::remove_file(&dest);
                return Err(format!(
                    "'{}' is a shader pack and already exists in shaderpacks/. Remove it there before importing again.",
                    name
                ));
            }
            fs::rename(&dest, &sp_dest).map_err(|e| format!("Cannot move shader pack into shaderpacks/: {}", e))?;
            return Ok(format!("{} (shader pack -> shaderpacks/)", name));
        }
    }

    // Importing a newer build of an already-installed mod supersedes the old jar.
    if kind == "mod" {
        let mut notes = Vec::new();
        retire_superseded_mod_jars(&dir, &name, None, &mut notes);
    }

    Ok(name)
}

pub async fn search_modrinth(query: &str, mc_version: &str, loader: &str, project_type: &str, offset: u32) -> Result<Vec<ModrinthHit>, String> {
    search_modrinth_sorted(query, mc_version, loader, project_type, offset, "").await
}

pub async fn search_modrinth_sorted(query: &str, mc_version: &str, loader: &str, project_type: &str, offset: u32, sort: &str) -> Result<Vec<ModrinthHit>, String> {
    let mut facets: Vec<Vec<String>> = vec![vec![format!("project_type:{}", project_type)]];
    if project_type == "modpack" {
        facets.push(vec!["categories:fabric".into()]);
        let pack_ver = if mc_version == "26.3" { "26.3" } else if mc_version == "1.21.1" { "1.21.1" } else { "1.21.11" };
        facets.push(vec![format!("versions:{}", pack_ver)]);
    } else {
        if !mc_version.is_empty() { facets.push(vec![format!("versions:{}", mc_version)]); }
        if project_type == "mod" && loader != "vanilla" {
            facets.push(vec![format!("categories:{}", loader)]);
        }
    }
    let facets_str = serde_json::to_string(&facets).unwrap_or_default();
    let sort_index = match sort {
        "downloads" => "&index=downloads",
        "newest" => "&index=newest",
        "updated" => "&index=updated",
        "name" => "&index=name",
        _ => "",
    };
    let url = format!(
        "{}/search?query={}&limit=20&offset={}&facets={}{}",
        MODRINTH,
        urlencoding::encode(query.trim()),
        offset,
        urlencoding::encode(&facets_str),
        sort_index
    );
    let http = reqwest::Client::builder().user_agent("MINEVEX-CLIENT/1.0").build().map_err(|e| e.to_string())?;
    let data: Value = http.get(url).send().await.map_err(|e| e.to_string())?.json().await.map_err(|e| e.to_string())?;
    let mut out = Vec::new();
    if let Some(hits) = data["hits"].as_array() {
        for h in hits {
            out.push(ModrinthHit {
                project_id: h["project_id"].as_str().unwrap_or("").into(),
                slug: h["slug"].as_str().unwrap_or("").into(),
                title: h["title"].as_str().unwrap_or("").into(),
                description: h["description"].as_str().unwrap_or("").into(),
                icon_url: h["icon_url"].as_str().map(|s| s.into()),
                downloads: h["downloads"].as_u64().unwrap_or(0),
                categories: h["categories"].as_array().map(|a| a.iter().filter_map(|x| x.as_str().map(|s| s.into())).collect()).unwrap_or_default(),
                versions: h["versions"].as_array().map(|a| a.iter().filter_map(|x| x.as_str().map(|s| s.into())).collect()).unwrap_or_default(),
                author: h["author"].as_str().unwrap_or("Unknown").into(),
                project_type: h["project_type"].as_str().unwrap_or(project_type).into(),
            });
        }
    }
    Ok(out)
}

/// CurseForge goes through the Minevex Worker proxy so the API key stays
/// server-side (same pattern as the mobile launcher). Read-only search/file
/// endpoints only; installs apply the same safety rules as Modrinth below
/// (exact MC version + loader match, duplicate skip, hash verification).
const CF_PROXY: &str = "https://minevex.site/api/client/cf";

fn cf_class_id(project_type: &str) -> u32 {
    match project_type {
        "modpack" => 4471,
        "resourcepack" => 12,
        "shader" => 6552,
        _ => 6,
    }
}

/// Best available profile image for a CurseForge mod object: full-size logo,
/// then its thumbnail, then the first screenshot. None only when the mod
/// genuinely has no imagery.
fn cf_icon_url(v: &Value) -> Option<String> {
    if let Some(s) = v["logo"]["url"].as_str().or_else(|| v["logo"]["thumbnailUrl"].as_str()) {
        if !s.trim().is_empty() { return Some(s.to_string()); }
    }
    if let Some(shot) = v["screenshots"].as_array().and_then(|a| a.first()) {
        if let Some(s) = shot["url"].as_str().or_else(|| shot["thumbnailUrl"].as_str()) {
            if !s.trim().is_empty() { return Some(s.to_string()); }
        }
    }
    None
}

/// Real CurseForge profile data saved next to the installed file so Installed
/// cards show the mod's actual title/icon/categories instead of the raw
/// filename. Keyed by (clean) file name in `.minevex-cf-meta.json`.
#[derive(Debug, Clone, serde::Serialize, serde::Deserialize)]
struct CfInstalledMeta {
    mod_id: u64,
    title: String,
    icon_url: Option<String>,
    categories: Vec<String>,
}

fn cf_meta_path(dir: &Path) -> PathBuf {
    dir.join(".minevex-cf-meta.json")
}

fn load_cf_meta(dir: &Path) -> std::collections::HashMap<String, CfInstalledMeta> {
    fs::read_to_string(cf_meta_path(dir)).ok()
        .and_then(|raw| serde_json::from_str(&raw).ok())
        .unwrap_or_default()
}

fn save_cf_meta(dir: &Path, map: &std::collections::HashMap<String, CfInstalledMeta>) {
    if let Ok(out) = serde_json::to_string_pretty(map) {
        let _ = fs::write(cf_meta_path(dir), out);
    }
}

/// Fetch a mod's real CurseForge profile (name/logo/categories) via the proxy.
/// Best-effort by design: returns None on any failure so installs never fail
/// just because the metadata lookup did.
async fn fetch_cf_installed_meta(http: &reqwest::Client, mod_id: u64) -> Option<CfInstalledMeta> {
    let url = format!("{}/mods/{}", CF_PROXY, mod_id);
    let resp = http.get(&url).send().await.ok()?;
    if !resp.status().is_success() { return None; }
    let data: Value = resp.json().await.ok()?;
    let m = &data["data"];
    if m["id"].as_u64().is_none() { return None; }
    Some(CfInstalledMeta {
        mod_id,
        title: m["name"].as_str().unwrap_or("").trim().to_string(),
        icon_url: cf_icon_url(m),
        categories: m["categories"].as_array()
            .map(|a| a.iter().filter_map(|c| c["name"].as_str().map(|s| s.to_lowercase())).collect())
            .unwrap_or_default(),
    })
}

/// Record (or refresh) the CF profile metadata for one installed file.
async fn remember_cf_installed_meta(http: &reqwest::Client, dest_dir: &Path, filename: &str, mod_id: u64) {
    if let Some(meta) = fetch_cf_installed_meta(http, mod_id).await {
        if meta.title.is_empty() && meta.icon_url.is_none() { return; }
        let mut map = load_cf_meta(dest_dir);
        map.insert(filename.to_string(), meta);
        save_cf_meta(dest_dir, &map);
    }
}

fn cf_sort_field(sort: &str) -> (u32, &str) {
    match sort {
        "downloads" => (6, "desc"),
        "newest" => (3, "desc"),
        "name" => (4, "asc"),
        _ => (1, "desc"),
    }
}

pub async fn search_curseforge(query: &str, mc_version: &str, loader: &str, project_type: &str, offset: u32, sort: &str) -> Result<Vec<ModrinthHit>, String> {
    let (sort_field, sort_order) = cf_sort_field(sort);
    let mut url = format!(
        "{}/mods/search?gameId=432&classId={}&index={}&pageSize=20&searchFilter={}&sortField={}&sortOrder={}",
        CF_PROXY,
        cf_class_id(project_type),
        offset,
        urlencoding::encode(query.trim()),
        sort_field,
        sort_order
    );
    if !mc_version.is_empty() {
        url.push_str(&format!("&gameVersion={}", urlencoding::encode(mc_version)));
    }
    if project_type == "mod" {
        // CurseForge ModLoaderType: 1 Forge, 4 Fabric, 5 Quilt, 6 NeoForge
        // (3 is LiteLoader - using it filtered out every Fabric mod).
        let lt = match loader {
            "forge" => Some(1),
            "fabric" => Some(4),
            "quilt" => Some(5),
            "neoforge" => Some(6),
            _ => None,
        };
        if let Some(lt) = lt {
            url.push_str(&format!("&modLoaderType={}", lt));
        }
    }
    let http = reqwest::Client::builder().user_agent("MINEVEX-CLIENT/1.0").build().map_err(|e| e.to_string())?;
    let resp = http.get(&url).send().await.map_err(|e| e.to_string())?;
    if resp.status().as_u16() == 503 {
        return Err("CurseForge is not configured on the server yet. Use Modrinth for now.".into());
    }
    if !resp.status().is_success() {
        return Err(format!("CurseForge search failed with HTTP {}", resp.status()));
    }
    let data: Value = resp.json().await.map_err(|e| e.to_string())?;
    let mut out = Vec::new();
    if let Some(hits) = data["data"].as_array() {
        for h in hits {
            let id = h["id"].as_u64().unwrap_or(0);
            if id == 0 { continue; }
            let mut versions: Vec<String> = Vec::new();
            if let Some(files) = h["latestFiles"].as_array() {
                for f in files {
                    if let Some(gvs) = f["gameVersions"].as_array() {
                        for gv in gvs.iter().filter_map(|x| x.as_str()) {
                            if !versions.iter().any(|v| v.eq_ignore_ascii_case(gv)) {
                                versions.push(gv.to_string());
                            }
                        }
                    }
                }
            }
            out.push(ModrinthHit {
                project_id: id.to_string(),
                slug: format!("cf:{}", id),
                title: h["name"].as_str().unwrap_or("").into(),
                description: h["summary"].as_str().unwrap_or("").into(),
                // Prefer the full-size logo: thumbnailUrl is often null/hotlink-blocked
                // and renders as a broken image on the cards. Fall back to the
                // first screenshot when a mod has no logo at all.
                icon_url: cf_icon_url(&h),
                downloads: h["downloadCount"].as_u64().unwrap_or(0),
                categories: h["categories"].as_array().map(|a| a.iter().filter_map(|x| x["name"].as_str().map(|s| s.to_lowercase())).collect()).unwrap_or_default(),
                versions,
                author: h["authors"].as_array().and_then(|a| a.first()).and_then(|x| x["name"].as_str()).unwrap_or("Unknown").into(),
                project_type: project_type.into(),
            });
        }
    }
    Ok(out)
}

fn cf_hash_matches(bytes: &[u8], hashes: &Value) -> bool {
    let Some(arr) = hashes.as_array() else { return true };
    for h in arr {
        let value = h["value"].as_str().unwrap_or("").trim();
        if value.is_empty() { continue; }
        if value.len() == 40 {
            let mut hasher = Sha1::new();
            hasher.update(bytes);
            if hex::encode(hasher.finalize()).eq_ignore_ascii_case(value) { return true; }
        } else if value.len() == 32 {
            use md5::Digest as _;
            let mut hasher = md5::Md5::new();
            hasher.update(bytes);
            if hex::encode(hasher.finalize()).eq_ignore_ascii_case(value) { return true; }
        }
    }
    // No recognized hash present: nothing to verify against.
    !arr.iter().any(|h| matches!(h["value"].as_str().map(|v| v.trim().len()), Some(40) | Some(32)))
}

async fn install_curseforge_file(
    http: &reqwest::Client,
    profile: &ProfileRecord,
    mod_id: u64,
    kind: &str,
    visited: &mut HashSet<u64>,
    installed: &mut Vec<String>,
    skipped: &mut Vec<String>,
    depth: u32,
) -> Result<(), String> {
    if depth > 8 || mod_id == 0 || !visited.insert(mod_id) {
        return Ok(());
    }
    let url = format!("{}/mods/{}/files?index=0&pageSize=50", CF_PROXY, mod_id);
    let resp = http.get(&url).send().await.map_err(|e| e.to_string())?;
    if !resp.status().is_success() {
        return Err(format!("CurseForge files query failed with HTTP {}", resp.status()));
    }
    let data: Value = resp.json().await.map_err(|e| e.to_string())?;
    let files = data["data"].as_array().cloned().unwrap_or_default();
    let loader_name = match profile.mod_loader.as_str() {
        "fabric" => "Fabric",
        "forge" => "Forge",
        "neoforge" => "NeoForge",
        "quilt" => "Quilt",
        _ => "",
    };
    let mut candidates: Vec<&Value> = Vec::new();
    for f in &files {
        let gvs: Vec<String> = f["gameVersions"].as_array()
            .map(|a| a.iter().filter_map(|x| x.as_str().map(|s| s.to_string())).collect())
            .unwrap_or_default();
        let version_ok = gvs.iter().any(|v| v.eq_ignore_ascii_case(&profile.mc_version));
        if !version_ok { continue; }
        if kind == "mod" && !loader_name.is_empty()
            && !gvs.iter().any(|v| v.eq_ignore_ascii_case(loader_name)) {
            continue;
        }
        candidates.push(f);
    }
    candidates.sort_by(|a, b| {
        let da = a["fileDate"].as_str().unwrap_or("");
        let db = b["fileDate"].as_str().unwrap_or("");
        db.cmp(da)
    });
    let Some(file) = candidates.first() else {
        return Err(format!(
            "No CurseForge build for MC {} on {} (incompatible version or loader).",
            profile.mc_version, profile.mod_loader
        ));
    };
    let raw_name = file["fileName"].as_str().unwrap_or("").trim();
    let filename: String = raw_name.rsplit(['/', '\\']).next().unwrap_or("").chars()
        .filter(|c| !matches!(c, '/' | '\\' | ':' | '*' | '?' | '"' | '<' | '>' | '|'))
        .collect();
    if filename.is_empty() {
        return Err("CurseForge file has no usable filename.".into());
    }
    let dest_dir = content_dir(profile, kind);
    let dest = dest_dir.join(&filename);
    if dest.exists() {
        // Already present: backfill its real CF profile data if we have none yet,
        // so the Installed card shows the actual mod instead of the filename.
        if !load_cf_meta(&dest_dir).contains_key(&filename) {
            remember_cf_installed_meta(http, &dest_dir, &filename, mod_id).await;
        }
        skipped.push(filename.clone());
        return Ok(());
    }
    let download_url = file["downloadUrl"].as_str().unwrap_or("").trim();
    if download_url.is_empty() {
        return Err(format!("CurseForge file '{}' has no download URL (download it from curseforge.com).", filename));
    }
    let bytes = http.get(download_url).send().await.map_err(|e| e.to_string())?
        .error_for_status().map_err(|e| e.to_string())?
        .bytes().await.map_err(|e| e.to_string())?;
    if bytes.is_empty() {
        return Err(format!("Downloaded '{}' was empty.", filename));
    }
    if !cf_hash_matches(&bytes, &file["hashes"]) {
        return Err(format!("Hash verification failed for '{}' (corrupt download).", filename));
    }
    fs::write(&dest, &bytes).map_err(|e| format!("Cannot write {}: {}", filename, e))?;
    // Verified new build supersedes older jars of the same mod (fabric id match,
    // with the filename's first token as a conservative fallback hint).
    if kind == "mod" {
        let hint = filename.split('-').next().unwrap_or("").to_string();
        retire_superseded_mod_jars(&dest_dir, &filename, Some(&hint), skipped);
    }
    // Save the mod's real CurseForge profile (title/icon/categories) for the
    // Installed list. Best-effort: never fails the install.
    remember_cf_installed_meta(http, &dest_dir, &filename, mod_id).await;
    installed.push(filename);
    // Required dependencies (relationType 3) ride along like Modrinth deps.
    if kind == "mod" {
        if let Some(deps) = file["dependencies"].as_array() {
            for dep in deps {
                if dep["relationType"].as_u64() == Some(3) {
                    if let Some(dep_id) = dep["modId"].as_u64() {
                        if let Err(e) = Box::pin(install_curseforge_file(http, profile, dep_id, kind, visited, installed, skipped, depth + 1)).await {
                            skipped.push(format!("dependency {}: {}", dep_id, e));
                        }
                    }
                }
            }
        }
    }
    Ok(())
}

pub async fn install_curseforge(profile: &ProfileRecord, mod_id: u64, kind: &str) -> Result<(Vec<String>, Vec<String>), String> {
    if kind == "modpack" {
        return Err("CurseForge modpacks: use Modrinth packs here, or download the pack zip from CurseForge and install it via Import Hub > Modpacks.".into());
    }
    if kind == "mod" && profile.mod_loader == "vanilla" {
        return Err("Switch profile to Fabric, Forge, or NeoForge before installing mods.".into());
    }
    let http = reqwest::Client::builder().user_agent("MINEVEX-CLIENT/1.0").build().map_err(|e| e.to_string())?;
    let mut installed = Vec::new();
    let mut skipped = Vec::new();
    let mut visited = HashSet::new();
    install_curseforge_file(&http, profile, mod_id, kind, &mut visited, &mut installed, &mut skipped, 0).await?;
    if kind == "mod" && profile.mod_loader == "fabric" && !installed.is_empty() {
        // Keep the bundled core mod's Fabric API guarantee, same as Modrinth installs.
        // Box::pin breaks the install_modrinth <-> install_curseforge async recursion.
        if let Ok((deps, dep_skipped)) = Box::pin(install_modrinth(profile, FABRIC_API_PROJECT_ID, "mod")).await {
            for d in deps { if !installed.contains(&d) { installed.push(d); } }
            skipped.extend(dep_skipped);
        }
    }
    Ok((installed, skipped))
}

/// Derive a Modrinth search query ("entity-model-features") from an installed jar
/// file name by dropping trailing version/loader tokens.
fn modrinth_query_for_file(file_name: &str) -> String {
    let clean = file_name.trim_end_matches(".disabled");
    let clean = clean.trim_end_matches(".jar").trim_end_matches(".zip");
    let mut parts: Vec<&str> = clean.split(['-', '_']).filter(|s| !s.is_empty()).collect();
    while parts.len() > 1 {
        let last = parts[parts.len() - 1].to_lowercase();
        let numeric = last.chars().any(|c| c.is_ascii_digit());
        let loader = matches!(last.as_str(), "fabric" | "forge" | "neoforge" | "quilt" | "minecraft" | "mc" | "universal" | "all" | "release");
        if numeric || loader { parts.pop(); } else { break; }
    }
    parts.join("-").to_lowercase()
}

fn normalize_key(s: &str) -> String {
    s.to_lowercase().chars().filter(|c| c.is_ascii_alphanumeric()).collect()
}

#[derive(Clone)]
struct ModrinthEnrichHit {
    project_id: String,
    title: String,
    icon_url: Option<String>,
    categories: Vec<String>,
}

/// Enrich installed mods with REAL Modrinth data (project id, title, categories,
/// icon fallback) matched strictly by slug/title — never guessed. Results are
/// session-cached per derived query; lookups time out after 5s each and run in
/// parallel so an offline launch can never hang the Installed list.
pub async fn enrich_installed_from_modrinth(mods: &mut Vec<InstalledMod>) {
    use std::collections::HashMap;
    use std::sync::{Mutex, OnceLock};
    static CACHE: OnceLock<Mutex<HashMap<String, Option<ModrinthEnrichHit>>>> = OnceLock::new();
    let cache = CACHE.get_or_init(|| Mutex::new(HashMap::new()));

    let mut queries: Vec<String> = Vec::new();
    for m in mods.iter() {
        if m.kind != "mod" { continue; }
        let q = modrinth_query_for_file(&m.file_name);
        if !q.is_empty() && !queries.contains(&q) { queries.push(q); }
    }

    let mut lookups: Vec<(String, tokio::task::JoinHandle<Option<ModrinthEnrichHit>>)> = Vec::new();
    for q in queries {
        let cached = cache.lock().map(|g| g.contains_key(&q)).unwrap_or(false);
        if cached { continue; }
        let query = q.clone();
        lookups.push((q, tokio::spawn(async move {
            let inner = async {
                let hits = search_modrinth(&query, "", "", "mod", 0).await.ok()?;
                let want = normalize_key(&query);
                let hit = hits.iter().find(|h| normalize_key(&h.slug) == want || normalize_key(&h.title) == want)?;
                Some(ModrinthEnrichHit {
                    project_id: hit.project_id.clone(),
                    title: hit.title.clone(),
                    icon_url: hit.icon_url.clone(),
                    categories: hit.categories.clone(),
                })
            };
            tokio::time::timeout(std::time::Duration::from_secs(5), inner).await.ok().flatten()
        })));
    }
    for (q, handle) in lookups {
        let found = handle.await.ok().flatten();
        if let Ok(mut guard) = cache.lock() { guard.insert(q, found); }
    }

    for m in mods.iter_mut() {
        if m.kind != "mod" { continue; }
        let q = modrinth_query_for_file(&m.file_name);
        let hit = cache.lock().ok().and_then(|g| g.get(&q).cloned().flatten());
        if let Some(h) = hit {
            if m.project_id.is_none() { m.project_id = Some(h.project_id); }
            if m.categories.is_empty() { m.categories = h.categories; }
            if m.modrinth_title.is_none() { m.modrinth_title = Some(h.title); }
            if m.icon_url.is_none() { m.icon_url = h.icon_url; }
        }
    }
}

/// Enrich CF-installed mods that predate the saved-profile sidecar (or were
/// imported manually) with their real CurseForge title/icon/categories.
/// Strict title match only, session-cached, 5s timeout per lookup, parallel —
/// an offline or unreachable proxy can never hang the Installed list.
pub async fn enrich_installed_from_curseforge(mods: &mut Vec<InstalledMod>) {
    use std::collections::HashMap;
    use std::sync::{Mutex, OnceLock};
    static CACHE: OnceLock<Mutex<HashMap<String, Option<ModrinthEnrichHit>>>> = OnceLock::new();
    let cache = CACHE.get_or_init(|| Mutex::new(HashMap::new()));

    let mut queries: Vec<String> = Vec::new();
    for m in mods.iter() {
        if m.kind != "mod" || m.modrinth_title.is_some() { continue; }
        let q = modrinth_query_for_file(&m.file_name);
        if !q.is_empty() && !queries.contains(&q) { queries.push(q); }
    }

    let mut lookups: Vec<(String, tokio::task::JoinHandle<Option<ModrinthEnrichHit>>)> = Vec::new();
    for q in queries {
        let cached = cache.lock().map(|g| g.contains_key(&q)).unwrap_or(false);
        if cached { continue; }
        let query = q.clone();
        lookups.push((q, tokio::spawn(async move {
            let inner = async {
                let hits = search_curseforge(&query, "", "", "mod", 0, "").await.ok()?;
                let want = normalize_key(&query);
                let hit = hits.iter().find(|h| normalize_key(&h.title) == want)?;
                Some(ModrinthEnrichHit {
                    project_id: hit.project_id.clone(),
                    title: hit.title.clone(),
                    icon_url: hit.icon_url.clone(),
                    categories: hit.categories.clone(),
                })
            };
            tokio::time::timeout(std::time::Duration::from_secs(5), inner).await.ok().flatten()
        })));
    }
    for (q, handle) in lookups {
        let found = handle.await.ok().flatten();
        if let Ok(mut guard) = cache.lock() { guard.insert(q, found); }
    }

    for m in mods.iter_mut() {
        if m.kind != "mod" || m.modrinth_title.is_some() { continue; }
        let q = modrinth_query_for_file(&m.file_name);
        let hit = cache.lock().ok().and_then(|g| g.get(&q).cloned().flatten());
        if let Some(h) = hit {
            if m.project_id.is_none() { m.project_id = Some(h.project_id); }
            if m.categories.is_empty() { m.categories = h.categories; }
            if m.modrinth_title.is_none() { m.modrinth_title = Some(h.title); }
            if m.icon_url.is_none() { m.icon_url = h.icon_url; }
        }
    }
}

/// First two numeric segments of a Minecraft version id (1.21.10 -> 1.21, 26.3 -> 26.3).
fn mc_version_family(v: &str) -> String {
    let mut nums = Vec::new();
    for seg in v.split('.') {
        let digits: String = seg.chars().take_while(|c| c.is_ascii_digit()).collect();
        if !digits.is_empty() {
            nums.push(digits);
        }
        if nums.len() == 2 {
            break;
        }
    }
    nums.join(".")
}

/// Numeric segments used only to order same-family versions newest-first.
fn mc_version_key(v: &str) -> Vec<u64> {
    v.split('.')
        .filter_map(|seg| {
            let digits: String = seg.chars().take_while(|c| c.is_ascii_digit()).collect();
            digits.parse::<u64>().ok()
        })
        .collect()
}

/// True when a Modrinth version explicitly lists the profile's exact MC
/// version in its `game_versions` array. Same-family builds are NOT accepted.
fn version_supports_exact(v: &Value, mc_version: &str) -> bool {
    v["game_versions"]
        .as_array()
        .map(|a| a.iter().any(|x| x.as_str() == Some(mc_version)))
        .unwrap_or(false)
}

/// Explicit releases always rank first; beta builds are accepted when no stable
/// release exists for a newly released Minecraft version (e.g. Sodium 26.3 beta).
/// Alpha builds are never installed automatically.
fn is_installable_version_type(v: &Value) -> bool {
    !matches!(v["version_type"].as_str(), Some("alpha"))
}

fn version_type_rank(v: &Value) -> u8 {
    match v["version_type"].as_str() {
        Some("release") => 2,
        Some("beta") => 1,
        None => 1,
        _ => 0,
    }
}

/// True when the only exact-MC-version builds available are alpha previews.
fn has_only_unstable_exact_version(versions: &[Value], mc_version: &str) -> bool {
    versions.iter().any(|v| version_supports_exact(v, mc_version))
        && !versions
            .iter()
            .any(|v| version_supports_exact(v, mc_version) && is_installable_version_type(v))
}

/// Pick the best build that explicitly supports `mc_version`, ignoring array
/// order. Explicit releases always win over betas; alpha builds are filtered out.
/// Never returns a same-family-only build.
fn pick_exact_version(versions: &[Value], mc_version: &str) -> Option<Value> {
    let mut candidates: Vec<&Value> = versions
        .iter()
        .filter(|v| version_supports_exact(v, mc_version))
        .filter(|v| is_installable_version_type(v))
        .collect();
    candidates.sort_by(|a, b| {
        version_type_rank(b)
            .cmp(&version_type_rank(a))
            .then_with(|| {
                let ad = a["date_published"].as_str().unwrap_or("");
                let bd = b["date_published"].as_str().unwrap_or("");
                bd.cmp(ad)
            })
    });
    candidates.first().map(|v| (*v).clone())
}

/// A required Modrinth dependency discovered while resolving a mod install.
struct RequiredModDep {
    project_id: String,
    pinned_version: Option<String>,
    verified_file: Option<String>,
}

/// A pinned dependency version is only usable when it belongs to the queried
/// project, explicitly supports the profile's exact MC version, is a stable
/// build, and (for mods) lists the profile's loader. A pinned beta/alpha build
/// is rejected so a release is resolved from the filtered query instead.
fn pinned_version_usable(v: &Value, cur: &str, mc_version: &str, loader: &str, kind: &str) -> bool {
    if v["id"].as_str().is_none() || !v["files"].as_array().map(|a| !a.is_empty()).unwrap_or(false) {
        return false;
    }
    if v["project_id"].as_str() != Some(cur) {
        return false;
    }
    if !version_supports_exact(v, mc_version) || !is_installable_version_type(v) {
        return false;
    }
    if kind == "mod" {
        let loader_ok = v["loaders"]
            .as_array()
            .map(|a| a.iter().any(|x| x.as_str() == Some(loader)))
            .unwrap_or(false);
        if !loader_ok {
            return false;
        }
    }
    true
}

/// Prefer the primary file, falling back to the first listed file.
fn pick_mod_file(v: &Value) -> Option<Value> {
    v["files"]
        .as_array()
        .and_then(|fs| fs.iter().find(|f| f["primary"].as_bool() == Some(true)).or_else(|| fs.first()).cloned())
}

/// Resolve the stable, exact-MC-version jar for a project without writing any
/// files. Returns (filename, Modrinth SHA-1). The built-in pack uses this to
/// retire stale jars only after the replacement is present and verified.
pub async fn resolve_stable_mod_file(profile: &ProfileRecord, slug: &str) -> Result<(String, String), String> {
    let http = reqwest::Client::builder().user_agent("MINEVEX-CLIENT/1.0").build().map_err(|e| e.to_string())?;
    let url = format!(
        "{}/project/{}/version?game_versions={}&loaders={}",
        MODRINTH,
        urlencoding::encode(slug),
        urlencoding::encode(&format!("[\"{}\"]", profile.mc_version)),
        urlencoding::encode(&format!("[\"{}\"]", profile.mod_loader))
    );
    let resp = http.get(&url).send().await.map_err(|e| e.to_string())?;
    if !resp.status().is_success() {
        return Err(format!("Modrinth query for '{}' failed with HTTP {}", slug, resp.status()));
    }
    let versions: Value = resp.json().await.map_err(|e| e.to_string())?;
    let all = versions.as_array().cloned().unwrap_or_default();
    let version = pick_exact_version(&all, &profile.mc_version)
        .ok_or_else(|| format!("No stable exact-{} build for '{}'", profile.mc_version, slug))?;
    let file = pick_mod_file(&version)
        .ok_or_else(|| format!("No downloadable stable file for '{}'", slug))?;
    let filename = file["filename"].as_str()
        .ok_or_else(|| format!("Missing filename for '{}'", slug))?
        .to_string();
    let sha1 = file["hashes"]["sha1"].as_str()
        .ok_or_else(|| format!("Missing SHA-1 for '{}'", filename))?
        .to_string();
    Ok((filename, sha1))
}

/// Verify a downloaded (or already present) file against Modrinth's SHA-1.
fn sha1_matches(bytes: &[u8], expected: Option<&str>) -> bool {
    match expected {
        Some(expected) => {
            let mut hasher = Sha1::new();
            hasher.update(bytes);
            hex::encode(hasher.finalize()).eq_ignore_ascii_case(expected)
        }
        None => true,
    }
}

fn mark_dep_verified(deps: &mut [RequiredModDep], project: &str, filename: &str) {
    if let Some(dep) = deps.iter_mut().find(|d| d.project_id.eq_ignore_ascii_case(project)) {
        dep.verified_file = Some(filename.to_string());
    }
}

/// Build the candidate `game_versions` list for an install call: the exact
/// profile version first, then same-family releases newest-first (max 8).
/// The manifest host is allowlisted; failures fall back to the exact version.
async fn modrinth_game_versions(http: &reqwest::Client, mc_version: &str) -> Vec<String> {
    let fallback = vec![mc_version.to_string()];
    const MANIFEST: &str = "https://piston-meta.mojang.com/mc/game/version_manifest_v2.json";

    let Ok(resp) = http.get(MANIFEST).send().await else {
        return fallback;
    };
    if !resp.status().is_success() {
        return fallback;
    }
    let Ok(data) = resp.json::<Value>().await else {
        return fallback;
    };
    let Some(versions) = data["versions"].as_array() else {
        return fallback;
    };
    let family = mc_version_family(mc_version);
    if family.is_empty() {
        return fallback;
    }

    let mut rest = Vec::new();
    for v in versions {
        if v["type"].as_str() != Some("release") {
            continue;
        }
        let Some(id) = v["id"].as_str() else {
            continue;
        };
        if id == mc_version || mc_version_family(id) != family {
            continue;
        }
        rest.push(id.to_string());
    }
    rest.sort_by(|a, b| mc_version_key(b).cmp(&mc_version_key(a)));
    rest.dedup();

    let mut out = vec![mc_version.to_string()];
    out.extend(rest.into_iter().take(7));
    out
}

/// Declared Fabric mod id of a jar (None for non-Fabric jars / unreadable files).
fn fabric_mod_id(path: &Path) -> Option<String> {
    use std::io::Read;
    let f = fs::File::open(path).ok()?;
    let mut zip = zip::ZipArchive::new(f).ok()?;
    let mut entry = zip.by_name("fabric.mod.json").ok()?;
    if entry.size() > 256 * 1024 { return None; }
    let mut buf = Vec::new();
    entry.by_ref().take(256 * 1024).read_to_end(&mut buf).ok()?;
    let v: Value = serde_json::from_slice(&buf).ok()?;
    v.get("id")?.as_str().map(|s| s.trim().to_lowercase()).filter(|s| !s.is_empty())
}

/// True when a jar filename clearly belongs to `slug` (slug tokens prefix the
/// filename tokens and the next token looks like a loader/version marker).
/// Conservative fallback for jars without fabric.mod.json (Forge/NeoForge).
fn filename_matches_slug_prefix(lower_name: &str, slug: &str) -> bool {
    let clean = lower_name.strip_suffix(".disabled").unwrap_or(lower_name);
    let Some(stem) = clean.strip_suffix(".jar") else { return false };
    let tokens: Vec<&str> = stem.split(|c: char| c == '-' || c == '.' || c == '+').filter(|t| !t.is_empty()).collect();
    let slug_lower = slug.to_ascii_lowercase();
    let slug_tokens: Vec<&str> = slug_lower.split('-').filter(|t| !t.is_empty()).collect();
    if slug_tokens.is_empty() || slug_tokens.len() >= tokens.len() { return false; }
    if !slug_tokens.iter().zip(tokens.iter()).all(|(s, f)| s == f) { return false; }
    let next = tokens[slug_tokens.len()];
    next.eq_ignore_ascii_case("fabric") || next.eq_ignore_ascii_case("forge")
        || next.eq_ignore_ascii_case("neoforge") || next.eq_ignore_ascii_case("quilt")
        || next.starts_with("mc")
        || next.chars().next().map(|c| c.is_ascii_digit()).unwrap_or(false)
}

/// After a verified install, delete other jars of the same mod so updating a
/// mod never leaves the old version enabled next to the new one (duplicate-mod
/// conflicts). Identity is the declared fabric.mod.json id when available;
/// the slug-prefix fallback only applies to jars without one. The just-written
/// file itself is never removed, and failures are reported, never silent.
fn retire_superseded_mod_jars(dir: &Path, keep_filename: &str, slug_hint: Option<&str>, notes: &mut Vec<String>) {
    let keep_id = fabric_mod_id(&dir.join(keep_filename));
    let Ok(entries) = fs::read_dir(dir) else { return };
    for e in entries.flatten() {
        if !e.path().is_file() { continue; }
        let name = e.file_name().to_string_lossy().to_string();
        if name.eq_ignore_ascii_case(keep_filename) { continue; }
        let lower = name.to_ascii_lowercase();
        let clean = lower.strip_suffix(".disabled").unwrap_or(&lower);
        if !clean.ends_with(".jar") { continue; }
        let same = match (&keep_id, fabric_mod_id(&e.path())) {
            (Some(a), Some(b)) => a.as_str() == b.as_str(),
            _ => slug_hint.map(|s| filename_matches_slug_prefix(&lower, s)).unwrap_or(false),
        };
        if same {
            match fs::remove_file(e.path()) {
                Ok(_) => notes.push(format!("Removed outdated version '{}' (superseded by '{}').", name, keep_filename)),
                Err(err) => notes.push(format!("Could not remove outdated '{}': {}", name, err)),
            }
        }
    }
}

pub async fn install_modrinth(profile: &ProfileRecord, slug: &str, kind: &str) -> Result<(Vec<String>, Vec<String>), String> {
    if let Some(cf_id) = slug.strip_prefix("cf:") {
        let mod_id: u64 = cf_id.trim().parse().map_err(|_| format!("Invalid CurseForge id '{}'", slug))?;
        return install_curseforge(profile, mod_id, kind).await;
    }
    if kind == "mod" && profile.mod_loader == "vanilla" {
        return Err("Switch profile to Fabric, Forge, or NeoForge before installing mods.".into());
    }
    let http = reqwest::Client::builder().user_agent("MINEVEX-CLIENT/1.0").build().map_err(|e| e.to_string())?;

    // The family list is only used to discover available builds. The actual
    // choice is filtered for the profile's exact MC version (see
    // pick_exact_version) for the root and every required dependency.
    let game_versions = modrinth_game_versions(&http, &profile.mc_version).await;
    let game_versions_json = serde_json::to_string(&game_versions)
        .unwrap_or_else(|_| format!("[\"{}\"]", profile.mc_version));

    let mut installed = Vec::new();
    let mut skipped = Vec::new();
    let mut visited = HashSet::new();
    let mut required_deps: Vec<RequiredModDep> = Vec::new();
    // (project id or slug, pinned Modrinth version id, is_root)
    let mut queue = vec![(slug.to_string(), None, true)];
    // The bundled Minevex Core mod always needs fabric-api, even when the
    // requested mod declares it only as optional (or not at all). Queue an
    // exact-MC build as a mandatory dependency so the root jar is never
    // written without it. Skipped when fabric-api itself is the request.
    if kind == "mod" && profile.mod_loader == "fabric"
        && !slug.eq_ignore_ascii_case("fabric-api")
        && !slug.eq_ignore_ascii_case(FABRIC_API_PROJECT_ID)
    {
        required_deps.push(RequiredModDep {
            project_id: FABRIC_API_PROJECT_ID.to_string(),
            pinned_version: None,
            verified_file: None,
        });
        queue.push((FABRIC_API_PROJECT_ID.to_string(), None, false));
    }
    // Resolved plans; no file is written until every project is resolved.
    // (project, is_root, version, file)
    let mut plans: Vec<(String, bool, Value, Value)> = Vec::new();

    while let Some((cur, pinned, is_root)) = queue.pop() {
        if !visited.insert(cur.to_lowercase()) {
            continue;
        }
        let mut chosen: Option<Value> = None;

        // A required dependency may pin an exact Modrinth version id. Honour
        // it only after project / exact MC version / loader checks pass;
        // otherwise warn and fall back to the filtered query.
        if let Some(vid) = pinned.as_deref() {
            let exact_url = format!("{}/version/{}", MODRINTH, urlencoding::encode(vid));
            let pinned_version = match http.get(&exact_url).send().await {
                Ok(r) if r.status().is_success() => r.json::<Value>().await.ok(),
                _ => None,
            };
            if let Some(v) = pinned_version.filter(|v| {
                pinned_version_usable(v, &cur, &profile.mc_version, &profile.mod_loader, kind)
            }) {
                chosen = Some(v);
            } else {
                let msg = format!(
                    "Pinned version {} for {} rejected (wrong project, MC {}, loader {}, or beta/alpha build); using filtered query.",
                    vid, cur, profile.mc_version, profile.mod_loader
                );
                eprintln!("[mods] {}", msg);
                skipped.push(msg);
            }
        }

        if chosen.is_none() {
            let mut url = format!(
                "{}/project/{}/version?game_versions={}",
                MODRINTH,
                urlencoding::encode(&cur),
                urlencoding::encode(&game_versions_json)
            );
            if kind == "mod" {
                url.push_str(&format!("&loaders={}", urlencoding::encode(&format!("[\"{}\"]", profile.mod_loader))));
            }
            let resp = match http.get(&url).send().await {
                Ok(r) if r.status().is_success() => r,
                Ok(r) => {
                    let msg = format!("Modrinth query for '{}' failed with HTTP {}", cur, r.status());
                    eprintln!("[mods] {}", msg);
                    skipped.push(msg.clone());
                    if is_root { return Err(msg); }
                    continue;
                }
                Err(e) => {
                    let msg = format!("Failed to query Modrinth for '{}': {}", cur, e);
                    eprintln!("[mods] {}", msg);
                    skipped.push(msg.clone());
                    if is_root { return Err(msg); }
                    continue;
                }
            };
            let versions: Value = match resp.json().await {
                Ok(v) => v,
                Err(e) => {
                    let msg = format!("Failed to read Modrinth versions for '{}': {}", cur, e);
                    eprintln!("[mods] {}", msg);
                    skipped.push(msg.clone());
                    if is_root { return Err(msg); }
                    continue;
                }
            };
            let all = versions.as_array().cloned().unwrap_or_default();
            chosen = pick_exact_version(&all, &profile.mc_version);
            if chosen.is_none() {
                let msg = if has_only_unstable_exact_version(&all, &profile.mc_version) {
                    format!(
                        "Skipped '{}': only beta/alpha builds exist for MC {}; no stable release installed.",
                        cur, profile.mc_version
                    )
                } else {
                    let family = mc_version_family(&profile.mc_version);
                    format!(
                        "No exact {} build for {}; skipped incompatible {} build.",
                        profile.mc_version, cur, family
                    )
                };
                eprintln!("[mods] {}", msg);
                skipped.push(msg);
                continue;
            }
        }

        let version = chosen.expect("chosen is set above");

        // Queue any required Modrinth dependencies (e.g., cloth-config for
        // moreculling, fabric-api). Track each one explicitly so a failure
        // can never be silent. Optional dependencies stay ignored.
        if kind == "mod" {
            if let Some(deps) = version["dependencies"].as_array() {
                for dep in deps {
                    if dep["dependency_type"].as_str() != Some("required") {
                        continue;
                    }
                    let dep_pinned = dep["version_id"].as_str().map(|s| s.to_string());
                    let dep_id = dep["project_id"].as_str().map(|s| s.to_string()).or_else(|| dep_pinned.clone());
                    if let Some(pid) = dep_id {
                        if !visited.contains(&pid.to_lowercase())
                            && !required_deps.iter().any(|d| d.project_id.eq_ignore_ascii_case(&pid))
                        {
                            required_deps.push(RequiredModDep {
                                project_id: pid.clone(),
                                pinned_version: dep_pinned.clone(),
                                verified_file: None,
                            });
                            queue.push((pid, dep_pinned, false));
                        }
                    }
                }
            }
        }

        let Some(file) = pick_mod_file(&version) else {
            let msg = format!("No downloadable file for '{}' on MC {}", cur, profile.mc_version);
            eprintln!("[mods] {}", msg);
            skipped.push(msg);
            continue;
        };
        plans.push((cur, is_root, version, file));
    }

    // Install required dependencies first, then the root. No root jar is
    // written until every required dependency has a verified file on disk.
    let dir = content_dir(profile, kind);
    let mut dep_failures: Vec<String> = Vec::new();
    let ordered: Vec<&(String, bool, Value, Value)> = plans.iter().filter(|p| !p.1)
        .chain(plans.iter().filter(|p| p.1))
        .collect();

    for item in ordered {
        let (project, is_root, _, file) = item;
        if *is_root && required_deps.iter().any(|d| d.verified_file.is_none()) {
            let msg = format!("Root mod '{}' not installed: required dependencies failed.", slug);
            eprintln!("[mods] {}", msg);
            skipped.push(msg);
            continue;
        }
        let Some(filename) = file["filename"].as_str() else {
            let msg = format!("Missing filename for '{}'", project);
            skipped.push(msg.clone());
            if !*is_root { dep_failures.push(msg); }
            continue;
        };
        let Some(dl_url) = file["url"].as_str() else {
            let msg = format!("Missing download URL for '{}'", filename);
            skipped.push(msg.clone());
            if !*is_root { dep_failures.push(msg); }
            continue;
        };
        if !dl_url.starts_with("https://") {
            let msg = format!("Blocked non-HTTPS download for '{}'", filename);
            eprintln!("[mods] {}", msg);
            skipped.push(msg.clone());
            if !*is_root { dep_failures.push(msg); }
            continue;
        }

        let expected_sha1 = file["hashes"]["sha1"].as_str();
        let dest = dir.join(filename);
        if dest.exists() {
            let verified = match fs::read(&dest) {
                Ok(bytes) => sha1_matches(&bytes, expected_sha1),
                Err(e) => {
                    let msg = format!("Cannot verify existing '{}': {}; re-downloading", filename, e);
                    eprintln!("[mods] {}", msg);
                    skipped.push(msg);
                    false
                }
            };
            if verified {
                skipped.push(format!("{} already present", filename));
                if !*is_root { mark_dep_verified(&mut required_deps, project, filename); }
                continue;
            }
            // A truncated or foreign jar under the exact Modrinth filename
            // must not permanently suppress the install. Report the warning
            // and fall through to a fresh download of the verified build.
            let msg = format!("Existing '{}' failed SHA-1 verification; re-downloading", filename);
            eprintln!("[mods] {}", msg);
            skipped.push(msg);
        }

        let resp = match http.get(dl_url).send().await {
            Ok(r) if r.status().is_success() => r,
            Ok(r) => {
                let msg = format!("HTTP {} while downloading '{}'", r.status(), filename);
                skipped.push(msg.clone());
                if !*is_root { dep_failures.push(msg); }
                continue;
            }
            Err(e) => {
                let msg = format!("Failed to download '{}': {}", filename, e);
                skipped.push(msg.clone());
                if !*is_root { dep_failures.push(msg); }
                continue;
            }
        };
        let bytes = match resp.bytes().await {
            Ok(b) => b,
            Err(e) => {
                let msg = format!("Failed to read '{}': {}", filename, e);
                skipped.push(msg.clone());
                if !*is_root { dep_failures.push(msg); }
                continue;
            }
        };
        if !sha1_matches(&bytes, expected_sha1) {
            let msg = format!("SHA-1 mismatch for '{}', file not installed", filename);
            eprintln!("[mods] {}", msg);
            skipped.push(msg.clone());
            if !*is_root { dep_failures.push(msg); }
            continue;
        }
        match fs::write(&dest, &bytes) {
            Ok(_) => {
                installed.push(filename.to_string());
                if !*is_root { mark_dep_verified(&mut required_deps, project, filename); }
                // Verified new build supersedes older jars of the same mod.
                retire_superseded_mod_jars(&dir, filename, Some(project), &mut skipped);
            }
            Err(e) => {
                let msg = format!("Failed to write '{}': {}", filename, e);
                eprintln!("[mods] {}", msg);
                skipped.push(msg.clone());
                if !*is_root { dep_failures.push(msg); }
            }
        }
    }

    // Never report success unless every required dependency was verified.
    let missing: Vec<String> = required_deps.iter()
        .filter(|d| d.verified_file.is_none())
        .map(|d| format!("{} (pinned {})", d.project_id, d.pinned_version.as_deref().unwrap_or("none")))
        .collect();
    if !missing.is_empty() {
        let mut msg = format!("Required dependencies failed for '{}': {}", slug, missing.join(", "));
        for failure in dep_failures {
            msg.push_str("; ");
            msg.push_str(&failure);
        }
        return Err(msg);
    }

    Ok((installed, skipped))
}

fn b64_encode(data: &[u8]) -> String {
    const T: &[u8] = b"ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/";
    let mut out = String::with_capacity((data.len() + 2) / 3 * 4);
    for ch in data.chunks(3) {
        let b0 = ch[0] as u32;
        let b1 = *ch.get(1).unwrap_or(&0) as u32;
        let b2 = *ch.get(2).unwrap_or(&0) as u32;
        let n = (b0 << 16) | (b1 << 8) | b2;
        out.push(T[((n >> 18) & 63) as usize] as char);
        out.push(T[((n >> 12) & 63) as usize] as char);
        out.push(if ch.len() > 1 { T[((n >> 6) & 63) as usize] as char } else { '=' });
        out.push(if ch.len() > 2 { T[(n & 63) as usize] as char } else { '=' });
    }
    out
}

/// Real mod/pack icon from inside the archive: fabric.mod.json "icon" path
/// (fallback icon.png at jar root) for mods, pack.png for resource/shader packs.
/// Capped at 512 KiB so listing stays fast; returned as a data: URL.
fn installed_icon_url(path: &Path, kind: &str) -> Option<String> {
    use std::io::Read;
    const MAX_ICON: u64 = 512 * 1024;
    let f = fs::File::open(path).ok()?;
    let mut zip = zip::ZipArchive::new(f).ok()?;
    let read_entry = |zip: &mut zip::ZipArchive<std::fs::File>, name: &str| -> Option<Vec<u8>> {
        let mut entry = zip.by_name(name).ok()?;
        if entry.size() > MAX_ICON { return None; }
        let mut buf = Vec::new();
        entry.by_ref().take(MAX_ICON).read_to_end(&mut buf).ok()?;
        if buf.is_empty() { None } else { Some(buf) }
    };
    let bytes = if kind == "mod" {
        // Declared icon may be a string path, a {"16": path, "32": path} size map
        // (common in modern Fabric mods), or an array. Pick the largest declared size.
        let declared: Option<String> = read_entry(&mut zip, "fabric.mod.json").and_then(|meta| {
            let v: Value = serde_json::from_slice(&meta).ok()?;
            let clean = |s: &str| s.trim().trim_start_matches('/').to_string();
            match v.get("icon")? {
                Value::String(s) => Some(clean(s)),
                Value::Object(map) => {
                    let mut best: Option<(u64, String)> = None;
                    for (k, val) in map {
                        if let Some(s) = val.as_str() {
                            let n: u64 = k.parse().unwrap_or(0);
                            if best.as_ref().map(|(bn, _)| n > *bn).unwrap_or(true) {
                                best = Some((n, clean(s)));
                            }
                        }
                    }
                    best.map(|(_, s)| s)
                }
                Value::Array(a) => a.iter().find_map(|x| x.as_str()).map(clean),
                _ => None,
            }
        });
        let mut found: Option<Vec<u8>> = None;
        if let Some(p) = &declared {
            if !p.is_empty() { found = read_entry(&mut zip, p); }
        }
        if found.is_none() { found = read_entry(&mut zip, "icon.png"); }
        if found.is_none() { found = read_entry(&mut zip, "pack.png"); }
        if found.is_none() {
            // Last resort: any entry whose basename looks like an icon (assets/<id>/icon.png etc.).
            let mut candidates: Vec<String> = Vec::new();
            for i in 0..zip.len() {
                if let Ok(entry) = zip.by_index(i) {
                    let name = entry.name().to_string();
                    let base = name.rsplit('/').next().unwrap_or("").to_ascii_lowercase();
                    if (base.starts_with("icon") && base.ends_with(".png")) || base == "logo.png" {
                        candidates.push(name);
                    }
                }
            }
            for cand in candidates {
                if let Some(b) = read_entry(&mut zip, &cand) { found = Some(b); break; }
            }
        }
        found?
    } else {
        read_entry(&mut zip, "pack.png")?
    };
    Some(format!("data:image/png;base64,{}", b64_encode(&bytes)))
}

pub fn list_installed_content(profile: &ProfileRecord, kind: &str) -> Vec<InstalledMod> {
    let dir = content_dir(profile, kind);
    // Saved CurseForge profiles (recorded at install time) keyed by clean file
    // name, so CF-installed mods show their real title/icon/categories here.
    let cf_meta = load_cf_meta(&dir);
    let mut out = Vec::new();
    let mut seen = HashSet::new();
    if let Ok(rd) = fs::read_dir(dir) {
        for e in rd.flatten() {
            if !e.path().is_file() { continue; }
            let fname = e.file_name().to_string_lossy().to_string();
            let enabled = !fname.ends_with(".disabled");
            let clean = fname.trim_end_matches(".disabled");
            if kind == "mod" && !clean.ends_with(".jar") { continue; }
            if kind == "schematic" {
                let e_ext = Path::new(clean).extension().and_then(|s| s.to_str()).unwrap_or("").to_ascii_lowercase();
                if !is_schematic_ext(&e_ext) { continue; }
            } else if kind != "mod" && !clean.ends_with(".zip") {
                continue;
            }
            let size = e.metadata().map(|m| m.len()).unwrap_or(0);
            let sha = fs::read(e.path()).map(|b| hex::encode(Sha256::digest(&b))[..16].to_string()).unwrap_or_default();
            let base = clean.split('-').next().unwrap_or(clean).to_lowercase();
            let display_name = clean
                .trim_end_matches(".jar")
                .trim_end_matches(".zip")
                .to_string();
            let dup = !seen.insert(base);
            // Real CurseForge profile for this exact file, when recorded.
            let cf = cf_meta.get(clean).or_else(|| cf_meta.get(&fname));
            let mut project_id: Option<String> = None;
            let mut categories: Vec<String> = Vec::new();
            let mut modrinth_title: Option<String> = None;
            let mut icon_url = installed_icon_url(&e.path(), kind);
            if let Some(meta) = cf {
                // Numeric id matches the CF browse hits' projectId, so the
                // Installed card state resolves correctly in Browse too.
                project_id = Some(meta.mod_id.to_string());
                if !meta.title.trim().is_empty() {
                    modrinth_title = Some(meta.title.clone());
                }
                categories = meta.categories.clone();
                if icon_url.is_none() {
                    icon_url = meta.icon_url.clone();
                }
            }
            out.push(InstalledMod {
                file_name: fname,
                name: display_name,
                project_id,
                version: None,
                enabled,
                size_bytes: size,
                sha256: sha,
                kind: kind.into(),
                compatible: !dup,
                warning: if dup { Some("Possible duplicate mod detected.".into()) } else { None },
                icon_url,
                categories,
                modrinth_title,
            });
        }
    }
    out.sort_by(|a, b| a.name.cmp(&b.name));
    out
}

pub fn toggle_content(profile: &ProfileRecord, file_name: &str, kind: &str) -> Result<(), String> {
    let dir = content_dir(profile, kind);
    let src = dir.join(file_name);
    if !src.exists() { return Err("File not found.".into()); }
    let next = if file_name.ends_with(".disabled") {
        file_name.trim_end_matches(".disabled").to_string()
    } else {
        format!("{}.disabled", file_name)
    };
    fs::rename(src, dir.join(next)).map_err(|e| e.to_string())
}

pub fn remove_content(profile: &ProfileRecord, file_name: &str, kind: &str) -> Result<(), String> {
    let dir = content_dir(profile, kind);
    let p = dir.join(file_name);
    if p.exists() { fs::remove_file(p).map_err(|e| e.to_string())?; }
    // Drop the saved CF profile for this file so a later import of a different
    // file with the same name cannot inherit a stale title/icon.
    let clean = file_name.trim_end_matches(".disabled");
    let mut map = load_cf_meta(&dir);
    if map.remove(clean).is_some() || map.remove(file_name).is_some() {
        save_cf_meta(&dir, &map);
    }
    Ok(())
}

pub async fn fetch_site_feed() -> Value {
    let http = reqwest::Client::builder()
        .user_agent("Minevex-Client/1.0")
        .timeout(std::time::Duration::from_secs(6))
        .build();
    let Ok(client) = http else {
        return serde_json::json!({ "connected": false, "news": [] });
    };
    match client.get("https://minevex.site/api/client/feed").send().await {
        Ok(res) if res.status().is_success() => {
            let mut val: Value = res.json().await.unwrap_or_else(|_| serde_json::json!({ "news": [] }));
            if let Some(obj) = val.as_object_mut() {
                obj.insert("connected".into(), Value::Bool(true));
            }
            val
        }
        _ => serde_json::json!({ "connected": false, "news": [] }),
    }
}

pub async fn fetch_server_status(address: &str) -> ServerLiveStatus {
    let clean = address.trim().to_lowercase();
    let t0 = std::time::Instant::now();
    let http = reqwest::Client::builder()
        .user_agent("Minevex-Client/1.0")
        .connect_timeout(std::time::Duration::from_secs(2))
        .timeout(std::time::Duration::from_millis(3500))
        .build();
    let Ok(client) = http else {
        return ServerLiveStatus { address: clean, online: false, players_online: 0, players_max: 0, version: None, motd: None, latency_ms: None, icon: None, checked_at: Utc::now().to_rfc3339(), error: Some("HTTP client error".into()) };
    };
    // Primary: official minevex.site fast SRV-aware SLP status endpoint
    if let Ok(res) = client.get(format!("https://minevex.site/api/status?address={}", urlencoding::encode(&clean))).send().await {
        if res.status().is_success() {
            if let Ok(d) = res.json::<Value>().await {
                if d.get("online").and_then(|v| v.as_bool()).is_some() {
                    let ms = d["latency"].as_u64().unwrap_or_else(|| t0.elapsed().as_millis() as u64);
                    let online = d["online"].as_bool().unwrap_or(false);
                    let motd = d["motd"]["clean"].as_array().map(|a| a.iter().filter_map(|x| x.as_str()).collect::<Vec<_>>().join(" ")).filter(|s| !s.trim().is_empty());
                    return ServerLiveStatus {
                        address: clean,
                        online,
                        players_online: d["players"]["online"].as_u64().unwrap_or(0) as u32,
                        players_max: d["players"]["max"].as_u64().unwrap_or(0) as u32,
                        version: d["version"]["name_clean"].as_str().or_else(|| d["version"].as_str()).map(|s| s.into()),
                        motd,
                        latency_ms: if online { Some(ms) } else { None },
                        icon: d["icon"].as_str().filter(|s| s.starts_with("data:image/")).map(|s| s.into()),
                        checked_at: Utc::now().to_rfc3339(),
                        error: None,
                    };
                }
            }
        }
    }
    // Secondary fallback: fast mcstatus.io v2
    if let Ok(res) = client.get(format!("https://api.mcstatus.io/v2/status/java/{}", urlencoding::encode(&clean))).send().await {
        if res.status().is_success() {
            if let Ok(d) = res.json::<Value>().await {
                if let Some(online) = d.get("online").and_then(|v| v.as_bool()) {
                    let ms = t0.elapsed().as_millis() as u64;
                    let motd = d["motd"]["clean"].as_str().map(|s| s.replace('\n', " ")).filter(|s| !s.trim().is_empty());
                    return ServerLiveStatus {
                        address: clean,
                        online,
                        players_online: d["players"]["online"].as_u64().unwrap_or(0) as u32,
                        players_max: d["players"]["max"].as_u64().unwrap_or(0) as u32,
                        version: d["version"]["name_clean"].as_str().map(|s| s.into()),
                        motd,
                        latency_ms: if online { Some(ms) } else { None },
                        icon: d["icon"].as_str().filter(|s| s.starts_with("data:image/")).map(|s| s.into()),
                        checked_at: Utc::now().to_rfc3339(),
                        error: None,
                    };
                }
            }
        }
    }
    // Tertiary fallback: public mcsrvstat.us v3
    match client.get(format!("https://api.mcsrvstat.us/3/{}", urlencoding::encode(&clean))).send().await {
        Ok(res) if res.status().is_success() => {
            let ms = t0.elapsed().as_millis() as u64;
            let d: Value = res.json().await.unwrap_or(Value::Null);
            let online = d["online"].as_bool().unwrap_or(false);
            let motd = d["motd"]["clean"].as_array().map(|a| a.iter().filter_map(|x| x.as_str()).collect::<Vec<_>>().join(" "));
            ServerLiveStatus {
                address: clean,
                online,
                players_online: d["players"]["online"].as_u64().unwrap_or(0) as u32,
                players_max: d["players"]["max"].as_u64().unwrap_or(0) as u32,
                version: d["version"].as_str().map(|s| s.into()),
                motd,
                latency_ms: if online { Some(ms) } else { None },
                icon: d["icon"].as_str().filter(|s| s.starts_with("data:image/")).map(|s| s.into()),
                checked_at: Utc::now().to_rfc3339(),
                error: None,
            }
        }
        _ => ServerLiveStatus { address: clean, online: false, players_online: 0, players_max: 0, version: None, motd: None, latency_ms: None, icon: None, checked_at: Utc::now().to_rfc3339(), error: Some("Server unreachable".into()) }
    }
}

pub fn collect_system_metrics(game_running: bool, game_pid: Option<u32>, started_at: Option<i64>) -> SystemMetrics {
    let mut sys = System::new_with_specifics(
        RefreshKind::new()
            .with_memory(MemoryRefreshKind::everything())
            .with_cpu(CpuRefreshKind::new().with_cpu_usage()),
    );
    sys.refresh_memory();
    sys.refresh_cpu_usage();
    let total_mb = sys.total_memory() / (1024 * 1024);
    let used_mb = sys.used_memory() / (1024 * 1024);
    let free_mb = total_mb.saturating_sub(used_mb);
    let cpu = sys.global_cpu_usage().round() as u32;
    let disks = Disks::new_with_refreshed_list();
    let free_gb = disks.list().first().map(|d| (d.available_space() as f64 / 1_073_741_824.0 * 10.0).round() / 10.0).unwrap_or(0.0);
    let session_sec = if game_running {
        started_at.map(|s| ((Utc::now().timestamp_millis() - s).max(0) / 1000) as u64).unwrap_or(0)
    } else { 0 };
    // Resident set size of the active game process, in MB. A missing PID or a
    // process that has already exited leaves this unset.
    let game_mem_mb = game_pid.and_then(|pid| {
        let proc_sys = System::new_with_specifics(
            RefreshKind::new().with_processes(ProcessRefreshKind::new().with_memory()),
        );
        proc_sys
            .process(Pid::from_u32(pid))
            .map(|p| p.memory() / (1024 * 1024))
    });
    SystemMetrics {
        total_mem_mb: total_mb,
        free_mem_mb: free_mb,
        used_mem_mb: used_mb,
        cpu_usage_pct: cpu,
        game_running,
        game_pid,
        game_mem_mb,
        session_seconds: session_sec,
        disk_free_gb: free_gb,
    }
}

fn is_trusted_pack_url(url: &str) -> bool {
    if !url.starts_with("https://") { return false; }
    let host = url.trim_start_matches("https://").split('/').next().unwrap_or("").to_lowercase();
    matches!(
        host.as_str(),
        "cdn.modrinth.com" | "cdn-raw.modrinth.com" | "api.modrinth.com" | "minevex.site"
            | "maven.fabricmc.net" | "libraries.minecraft.net" | "github.com" | "objects.githubusercontent.com"
    ) || host.ends_with(".modrinth.com") || host.ends_with(".githubusercontent.com")
}

fn safe_join_inside(root: &Path, rel: &str) -> Result<PathBuf, String> {
    let norm = rel.replace('\\', "/");
    if norm.is_empty() || norm.starts_with('/') || norm.contains('\0') || norm.contains(':') {
        return Err(format!("Safety guard blocked unsafe path: {}", rel));
    }
    let mut out = root.to_path_buf();
    for seg in norm.split('/') {
        if seg.is_empty() || seg == "." { continue; }
        if seg == ".." {
            return Err(format!("Safety guard blocked path traversal: {}", rel));
        }
        out.push(seg);
    }
    Ok(out)
}

fn copy_dir_safe(src: &Path, dst_root: &Path, cur_rel: &str, count: &mut usize) -> Result<(), String> {
    let entries = fs::read_dir(src).map_err(|e| e.to_string())?;
    for entry in entries.flatten() {
        let path = entry.path();
        let name = entry.file_name().to_string_lossy().to_string();
        let next_rel = if cur_rel.is_empty() { name } else { format!("{}/{}", cur_rel, name) };
        let target = safe_join_inside(dst_root, &next_rel)?;
        if path.is_dir() {
            fs::create_dir_all(&target).map_err(|e| e.to_string())?;
            copy_dir_safe(&path, dst_root, &next_rel, count)?;
        } else if path.is_file() {
            if let Some(p) = target.parent() { fs::create_dir_all(p).map_err(|e| e.to_string())?; }
            fs::copy(&path, &target).map_err(|e| e.to_string())?;
            *count += 1;
        }
    }
    Ok(())
}

pub async fn install_modrinth_modpack(
    minecraft_root: &str,
    slug: &str,
    fallback_title: &str,
) -> Result<(String, String, PathBuf, usize, usize), String> {
    let http = reqwest::Client::builder()
        .user_agent("Minevex-Client/1.0.4")
        .timeout(std::time::Duration::from_secs(60))
        .build()
        .map_err(|e| e.to_string())?;

    // Strictly query Minecraft 1.21.11 Fabric builds ONLY — never download MC 26.x or older (<1.21.11) modpacks!
    let supported_mc = "1.21.11";
    let ver_url = format!(
        "{}/project/{}/version?game_versions={}&loaders={}",
        MODRINTH,
        urlencoding::encode(slug),
        urlencoding::encode("[\"1.21.11\"]"),
        urlencoding::encode("[\"fabric\"]")
    );
    let versions: Value = http.get(&ver_url).send().await.map_err(|e| e.to_string())?.json().await.map_err(|e| e.to_string())?;
    let ver_arr = versions.as_array().ok_or_else(|| format!("No Minecraft {} Fabric builds found for '{}'", supported_mc, fallback_title))?;
    let has_mc = |v: &Value| -> bool {
        v["game_versions"].as_array().map(|gvs| gvs.iter().any(|g| g.as_str() == Some(supported_mc))).unwrap_or(false)
    };
    let latest = ver_arr.iter().find(|v| v["version_type"].as_str() == Some("release") && has_mc(v))
        .or_else(|| ver_arr.iter().find(|v| v["version_type"].as_str() == Some("beta") && has_mc(v)))
        .or_else(|| ver_arr.iter().find(|v| has_mc(v)))
        .ok_or_else(|| format!("No Minecraft {} Fabric build found for '{}'", supported_mc, fallback_title))?;
    let pack_file = latest["files"]
        .as_array()
        .and_then(|fs| fs.iter().find(|f| f["filename"].as_str().unwrap_or("").ends_with(".mrpack") || f["primary"].as_bool() == Some(true)).or_else(|| fs.first()))
        .ok_or("No .mrpack download file found.")?;
    let dl_url = pack_file["url"].as_str().ok_or("Missing .mrpack URL")?;
    if !is_trusted_pack_url(dl_url) {
        return Err("Safety guard blocked untrusted modpack URL.".into());
    }

    let tmp_root = std::env::temp_dir().join(format!("minevex-pack-{}", Utc::now().timestamp_millis()));
    let stage_dir = tmp_root.join("stage");
    fs::create_dir_all(&stage_dir).map_err(|e| e.to_string())?;
    let mrpack_path = tmp_root.join("pack.mrpack");

    let bytes = http.get(dl_url).send().await.map_err(|e| e.to_string())?.bytes().await.map_err(|e| e.to_string())?;
    fs::write(&mrpack_path, &bytes).map_err(|e| e.to_string())?;

    // Unpack .mrpack safely via Windows built-in bsdtar (hidden window)
    let mut cmd = std::process::Command::new("tar.exe");
    cmd.args(["-xf", &mrpack_path.to_string_lossy(), "-C", &stage_dir.to_string_lossy()]);
    #[cfg(target_os = "windows")]
    {
        use std::os::windows::process::CommandExt;
        cmd.creation_flags(0x08000000);
    }
    let st = cmd.status().map_err(|e| format!("Failed to extract .mrpack: {}", e))?;
    if !st.success() {
        let _ = fs::remove_dir_all(&tmp_root);
        return Err("Could not extract .mrpack archive.".into());
    }

    let index_raw = fs::read_to_string(stage_dir.join("modrinth.index.json"))
        .map_err(|_| "Invalid .mrpack: missing modrinth.index.json".to_string())?;
    let idx: Value = serde_json::from_str(index_raw.trim_start_matches('\u{feff}')).map_err(|e| e.to_string())?;
    let declared_mc = idx["dependencies"]["minecraft"].as_str().unwrap_or(supported_mc);
    if declared_mc != supported_mc {
        let _ = fs::remove_dir_all(&tmp_root);
        return Err(format!("This modpack targets Minecraft {}, but only Minecraft {} is supported.", declared_mc, supported_mc));
    }
    let mc_version = supported_mc.to_string();
    let pack_name = idx["name"].as_str().filter(|s| !s.trim().is_empty()).unwrap_or(fallback_title).to_string();

    let clean_slug: String = slug.chars().filter(|c| c.is_ascii_alphanumeric() || *c == '-' || *c == '_').collect();
    let profile_dir = Path::new(minecraft_root)
        .join("profiles")
        .join(format!("pack-{}-{}", clean_slug, Utc::now().timestamp_millis() % 10000));
    fs::create_dir_all(&profile_dir).map_err(|e| e.to_string())?;

    let mut mods_installed: usize = 0;
    if let Some(files) = idx["files"].as_array() {
        for pf in files {
            if pf["env"]["client"].as_str() == Some("unsupported") { continue; }
            let Some(rel_path) = pf["path"].as_str() else { continue; };
            let dest = safe_join_inside(&profile_dir, rel_path)?;
            let Some(url) = pf["downloads"].as_array().and_then(|arr| arr.iter().filter_map(|v| v.as_str()).find(|u| is_trusted_pack_url(u))) else {
                continue;
            };
            let expected_sha1 = pf["hashes"]["sha1"].as_str().unwrap_or("");
            if let Some(parent) = dest.parent() { fs::create_dir_all(parent).map_err(|e| e.to_string())?; }
            let data = http.get(url).send().await.map_err(|e| format!("Failed downloading {}: {}", rel_path, e))?.bytes().await.map_err(|e| e.to_string())?;
            if !expected_sha1.is_empty() {
                let mut h = Sha1::new();
                h.update(&data);
                let got = hex::encode(h.finalize());
                if !got.eq_ignore_ascii_case(expected_sha1) {
                    let _ = fs::remove_dir_all(&tmp_root);
                    return Err(format!("SHA-1 mismatch on modpack file: {}", rel_path));
                }
            }
            fs::write(&dest, &data).map_err(|e| e.to_string())?;
            mods_installed += 1;
        }
    }

    let mut overrides_extracted: usize = 0;
    for ov in ["overrides", "client-overrides"] {
        let ov_dir = stage_dir.join(ov);
        if ov_dir.is_dir() {
            copy_dir_safe(&ov_dir, &profile_dir, "", &mut overrides_extracted)?;
        }
    }
    let _ = fs::remove_dir_all(&tmp_root);
    Ok((pack_name, mc_version, profile_dir, mods_installed, overrides_extracted))
}
