use std::cmp::Ordering;
use std::fs::{self, File};
use std::io::{Read, Write};
use std::path::{Path, PathBuf};
use std::process::Command;
use std::sync::{Arc, Mutex};
use std::time::{Duration, Instant};

#[cfg(windows)]
use std::os::windows::process::CommandExt;

use chrono::Utc;
use flate2::read::GzDecoder;
use futures_util::StreamExt;
use serde_json::Value;
use sha2::{Digest, Sha256};
use tauri::{AppHandle, Emitter, Manager as _};

use crate::db::{self, AppDb};
use crate::downloads::DownloadTracker;
use crate::models::{ClientReleaseInfo, ReleaseChangeItem, UpdateState};
use crate::telemetry;

pub const CURRENT_VERSION: &str = env!("CARGO_PKG_VERSION");
const UPDATES_API_URL: &str = "https://minevex.site/api/client/updates";
const UPDATES_PAGE_URL: &str = "https://minevex.site/client/updates";
const DOWNLOAD_PAGE_URL: &str = "https://minevex.site/client/download";
const BY_SHA_API_URL: &str = "https://minevex.site/api/client/releases/by-sha/";

#[cfg(windows)]
const CREATE_NO_WINDOW: u32 = 0x08000000;

pub struct UpdaterState {
    pub state: Mutex<UpdateState>,
}

impl UpdaterState {
    pub fn new() -> Self {
        Self {
            state: Mutex::new(UpdateState {
                status: "idle".into(),
                current_version: CURRENT_VERSION.into(),
                latest_version: Some(CURRENT_VERSION.into()),
                optional: true,
                progress: None,
                downloaded_bytes: None,
                total_bytes: None,
                release_date: None,
                release_title: None,
                release_notes: None,
                download_url: None,
                file_name: None,
                size_bytes: None,
                sha256: None,
                binary_url: None,
                binary_sha256: None,
                binary_size_bytes: None,
                changes: Vec::new(),
                releases: Vec::new(),
                updates_page_url: UPDATES_PAGE_URL.into(),
                download_page_url: DOWNLOAD_PAGE_URL.into(),
                installer_path: None,
                checked_at: None,
                error: None,
            }),
        }
    }

    pub fn get(&self) -> UpdateState {
        self.state.lock().unwrap().clone()
    }

    pub fn set(&self, app: &AppHandle, next: UpdateState) {
        *self.state.lock().unwrap() = next.clone();
        let _ = app.emit("updates:change", next);
    }
}

/// Remove any leftover `minevex-client.exe.old` from a completed in-place self-update.
pub fn cleanup_old_binary() {
    if let Ok(exe) = std::env::current_exe() {
        let old = exe.with_extension("exe.old");
        if old.exists() && fs::remove_file(&old).is_err() {
            // Previous process may take a fraction of a second to release the handle
            std::thread::spawn(move || {
                for _ in 0..5 {
                    std::thread::sleep(Duration::from_millis(800));
                    if !old.exists() || fs::remove_file(&old).is_ok() {
                        break;
                    }
                }
            });
        }
    }
}

pub fn compare_semver(a: &str, b: &str) -> Ordering {
    let parse = |s: &str| -> (u64, u64, u64) {
        let clean = s.trim().trim_start_matches('v').split('-').next().unwrap_or("0.0.0");
        let mut parts = clean.split('.').map(|p| p.parse::<u64>().unwrap_or(0));
        (
            parts.next().unwrap_or(0),
            parts.next().unwrap_or(0),
            parts.next().unwrap_or(0),
        )
    };
    parse(a).cmp(&parse(b))
}

fn parse_release(v: &Value) -> Option<ClientReleaseInfo> {
    let version = v["version"].as_str()?.trim().to_string();
    if version.is_empty() {
        return None;
    }
    let changes = v["changes"]
        .as_array()
        .map(|arr| {
            arr.iter()
                .filter_map(|item| {
                    let text = item["text"].as_str()?.trim().to_string();
                    let category = item["category"].as_str().unwrap_or("Improved").trim().to_string();
                    Some(ReleaseChangeItem { category, text })
                })
                .collect()
        })
        .unwrap_or_default();

    let mc_versions = v["mcVersions"]
        .as_array()
        .map(|arr| arr.iter().filter_map(|x| x.as_str().map(|s| s.to_string())).collect())
        .unwrap_or_default();

    Some(ClientReleaseInfo {
        version,
        date: v["date"].as_str().unwrap_or("").into(),
        title: v["title"].as_str().unwrap_or("Minevex Client Update").into(),
        summary: v["summary"].as_str().unwrap_or("").into(),
        platform: v["platform"].as_str().unwrap_or("Windows 10 / 11 (x64)").into(),
        file_name: v["fileName"].as_str().unwrap_or("Minevex-Client-Setup.exe").into(),
        download_url: v["downloadUrl"].as_str().unwrap_or("").into(),
        size_bytes: v["sizeBytes"].as_u64().unwrap_or(0),
        sha256: v["sha256"].as_str().filter(|s| !s.trim().is_empty()).map(|s| s.to_string()),
        binary_url: v["binaryUrl"].as_str().filter(|s| !s.trim().is_empty()).map(|s| s.to_string()),
        binary_sha256: v["binarySha256"].as_str().filter(|s| !s.trim().is_empty()).map(|s| s.to_string()),
        binary_size_bytes: v["binarySizeBytes"].as_u64().filter(|&n| n > 0),
        optional: v["optional"].as_bool().unwrap_or(true),
        mc_versions,
        changes,
    })
}

const MAX_UPDATE_BYTES: u64 = 200 * 1024 * 1024;

/// Strict official download URL allowlist for PC client updates & staged builds.
/// Allowed: HTTPS files under https://minevex.site/downloads/ OR the official
/// GitHub Releases of kervvsacer-eng/minevex-launcher (the 1.0.8x installers are
/// published there because release assets exceed the website asset limits).
/// Redirects are never followed blindly: the single GitHub release-asset CDN
/// hop is validated explicitly in the download path.
fn validate_trusted_pc_download_url(raw_url: &str) -> Result<reqwest::Url, String> {
    let parsed = reqwest::Url::parse(raw_url.trim())
        .map_err(|_| "Refused update: invalid download URL.".to_string())?;
    if parsed.scheme() != "https"
        || !parsed.username().is_empty()
        || parsed.password().is_some()
    {
        return Err("Security block: refused to download update from an untrusted host.".into());
    }
    let path = parsed.path();
    let lower = path.to_lowercase();
    let host = parsed.host_str().unwrap_or("").to_lowercase();
    let on_minevex_site = host == "minevex.site" && path.starts_with("/downloads/");
    let on_github_releases = host == "github.com"
        && lower.starts_with("/kervvsacer-eng/minevex-launcher/releases/download/");
    if !on_minevex_site && !on_github_releases {
        return Err("Security block: refused to download update from an untrusted host.".into());
    }
    if lower.contains("..")
        || lower.contains("%2e")
        || lower.contains('\\')
    {
        return Err("Security block: update URL path is not allowed.".into());
    }
    let valid_ext = lower.ends_with(".exe")
        || lower.ends_with(".exe.gz")
        || lower.ends_with(".msi")
        || lower.ends_with(".zip");
    if !valid_ext {
        return Err("Security block: unsupported update file type.".into());
    }
    Ok(parsed)
}

/// Validates binary file magic bytes to block spoofed HTML/scripts or invalid payloads.
fn has_valid_pc_magic(head: &[u8], lower_url: &str) -> bool {
    if head.len() < 4 {
        return false;
    }
    let is_pe = head[0] == b'M' && head[1] == b'Z';
    let is_gz = head[0] == 0x1f && head[1] == 0x8b;
    let is_msi = head[0] == 0xd0 && head[1] == 0xcf && head[2] == 0x11 && head[3] == 0xe0;
    let is_zip = head[0] == 0x50 && head[1] == 0x4b && head[2] == 0x03 && head[3] == 0x04;
    if lower_url.ends_with(".exe.gz") {
        is_gz
    } else if lower_url.ends_with(".exe") {
        is_pe
    } else if lower_url.ends_with(".msi") {
        is_msi
    } else if lower_url.ends_with(".zip") {
        is_zip
    } else {
        false
    }
}

/// Reduce a release fileName to a bare, safe file name with no separators or traversal.
fn safe_release_file_name(raw: &str) -> Result<String, String> {
    let name = Path::new(raw.trim())
        .file_name()
        .and_then(|n| n.to_str())
        .ok_or_else(|| "The staged release did not provide a valid fileName.".to_string())?;
    if name.is_empty()
        || name == "."
        || name == ".."
        || name.contains('/')
        || name.contains('\\')
        || name.contains('\0')
        || Path::new(name).components().count() != 1
    {
        return Err("The staged release fileName is not a bare file name.".into());
    }
    Ok(name.to_string())
}

/// ADMIN: resolve a staged release by its SHA-256 capability token and download it into
/// the application data `staged` folder. The SHA is verified against the downloaded bytes.
pub async fn download_staged_build(app: AppHandle, tracker: Arc<DownloadTracker>, sha: String) -> Result<String, String> {
    let sha = sha.trim().to_lowercase();
    if sha.len() != 64 || !sha.bytes().all(|b| b.is_ascii_hexdigit()) {
        return Err("SHA-256 must be exactly 64 hexadecimal characters.".into());
    }
    let download_id = format!("staged-build-{}", &sha[..sha.len().min(12)]);

    let lookup_url = format!("{}{}", BY_SHA_API_URL, sha);
    let http = reqwest::Client::builder()
        .user_agent(format!("Minevex-Client/{}", CURRENT_VERSION))
        .timeout(Duration::from_secs(30))
        .redirect(reqwest::redirect::Policy::none())
        .build()
        .map_err(|e| e.to_string())?;

    let resp = http
        .get(&lookup_url)
        .send()
        .await
        .map_err(|e| format!("Could not look up staged build: {}", e))?;
    if !resp.status().is_success() {
        return Err(format!("Staged build lookup failed with HTTP {}.", resp.status().as_u16()));
    }
    let data: Value = resp
        .json()
        .await
        .map_err(|e| format!("Invalid staged build response: {}", e))?;

    let platform = data["platform"].as_str().unwrap_or("");
    if !platform.eq_ignore_ascii_case("pc") {
        return Err(format!("Security block: staged SHA-256 belongs to '{}' platform, not Windows PC.", platform));
    }
    let file_name = safe_release_file_name(data["fileName"].as_str().unwrap_or(""))?;
    let download_url = data["downloadUrl"].as_str().unwrap_or("");
    let parsed_url = validate_trusted_pc_download_url(download_url)?;
    // The lookup SHA is the capability token. A response claiming a different digest is rejected.
    match data["sha256"].as_str().map(|s| s.trim()) {
        Some(returned) if returned.len() == 64 && returned.eq_ignore_ascii_case(&sha) => {}
        _ => return Err("Security block: staged release digest is missing or does not match requested SHA-256.".into()),
    }

    let staged_dir = db::app_data_dir().join("staged");
    fs::create_dir_all(&staged_dir).map_err(|e| format!("Could not create staged folder: {}", e))?;
    let dest = staged_dir.join(&file_name);

    let download_client = reqwest::Client::builder()
        .user_agent(format!("Minevex-Client/{}", CURRENT_VERSION))
        .timeout(Duration::from_secs(300))
        .redirect(reqwest::redirect::Policy::none())
        .build()
        .map_err(|e| e.to_string())?;
    let resp = download_client
        .get(parsed_url.as_str())
        .send()
        .await
        .map_err(|e| format!("Staged build download failed: {}", e))?;
    if !resp.status().is_success() {
        return Err(format!("Staged build download failed with HTTP {}.", resp.status().as_u16()));
    }

    // Only a size actually reported by the server is used; no estimated progress.
    let total = resp
        .content_length()
        .or_else(|| data["sizeBytes"].as_u64())
        .filter(|&n| n > 0);
    tracker.start(&app, &download_id, &format!("Staged build ({})", file_name), total);

    let mut file = File::create(&dest).map_err(|e| {
        tracker.fail_if_active(&app, &download_id, &format!("Could not write staged build: {}", e));
        format!("Could not write staged build: {}", e)
    })?;
    let mut hasher = Sha256::new();
    let mut magic = [0u8; 4];
    let mut magic_len: usize = 0;
    let mut downloaded: u64 = 0;
    let mut stream = resp.bytes_stream();
    let mut last_emit = Instant::now();
    let lower_url = parsed_url.as_str().to_lowercase();
    while let Some(chunk_res) = stream.next().await {
        if tracker.is_cancelled(&download_id) {
            let _ = fs::remove_file(&dest);
            tracker.set_status(&app, &download_id, "cancelled", None);
            return Err("Staged build download cancelled.".into());
        }
        let chunk = chunk_res.map_err(|e| {
            let _ = fs::remove_file(&dest);
            tracker.fail_if_active(&app, &download_id, &format!("Staged build download interrupted: {}", e));
            format!("Staged build download interrupted: {}", e)
        })?;
        if magic_len < 4 {
            let take = (4 - magic_len).min(chunk.len());
            magic[magic_len..magic_len + take].copy_from_slice(&chunk[..take]);
            magic_len += take;
        }
        downloaded += chunk.len() as u64;
        if downloaded > MAX_UPDATE_BYTES {
            let _ = fs::remove_file(&dest);
            tracker.fail_if_active(&app, &download_id, "Security block: staged build exceeded 200 MB safety limit.");
            return Err("Security block: staged build exceeded 200 MB safety limit.".into());
        }
        file.write_all(&chunk).map_err(|e| {
            let _ = fs::remove_file(&dest);
            tracker.fail_if_active(&app, &download_id, &format!("Could not write staged build: {}", e));
            format!("Could not write staged build: {}", e)
        })?;
        hasher.update(&chunk);
        if last_emit.elapsed() >= Duration::from_millis(120) {
            tracker.progress(&app, &download_id, downloaded, total);
            last_emit = Instant::now();
        }
    }
    drop(file);
    if magic_len < 4 || !has_valid_pc_magic(&magic, &lower_url) {
        let _ = fs::remove_file(&dest);
        tracker.fail_if_active(&app, &download_id, "Security block: downloaded file is not a valid Windows binary/archive.");
        return Err("Security block: downloaded file is not a valid Windows binary/archive.".into());
    }
    tracker.progress(&app, &download_id, downloaded, total);
    tracker.set_status(&app, &download_id, "verifying", None);

    let actual = hex::encode(hasher.finalize());
    if !actual.eq_ignore_ascii_case(&sha) {
        let _ = fs::remove_file(&dest);
        tracker.fail_if_active(
            &app,
            &download_id,
            "Staged build failed SHA-256 verification. The downloaded file was removed.",
        );
        return Err("Staged build failed SHA-256 verification. The downloaded file was removed.".into());
    }
    tracker.set_status(&app, &download_id, "completed", None);

    Ok(dest.to_string_lossy().to_string())
}

pub async fn check_updates(app: AppHandle, updater: Arc<UpdaterState>) -> UpdateState {
    let mut checking = updater.get();
    if checking.status == "downloading" || checking.status == "applying" {
        return checking;
    }
    checking.status = "checking".into();
    checking.error = None;
    updater.set(&app, checking);

    let http = match reqwest::Client::builder()
        .user_agent(format!("Minevex-Client/{}", CURRENT_VERSION))
        .timeout(Duration::from_secs(10))
        .build()
    {
        Ok(c) => c,
        Err(e) => {
            let mut failed = updater.get();
            failed.status = "error".into();
            failed.error = Some(format!("Could not initialize update client: {}", e));
            failed.checked_at = Some(Utc::now().to_rfc3339());
            updater.set(&app, failed.clone());
            return failed;
        }
    };

    let url = format!("{}?current={}", UPDATES_API_URL, urlencoding::encode(CURRENT_VERSION));
    let resp = match http.get(&url).send().await {
        Ok(r) if r.status().is_success() => r,
        Ok(r) => {
            let mut failed = updater.get();
            failed.status = "error".into();
            failed.error = Some(format!("Update server returned HTTP {}", r.status().as_u16()));
            if let Some(st) = app.try_state::<std::sync::Arc<crate::minecraft::LauncherState>>() {
                st.push_log(&app, &format!("[UPDATE] check FAILED http={}", r.status().as_u16()));
            }
            failed.checked_at = Some(Utc::now().to_rfc3339());
            updater.set(&app, failed.clone());
            return failed;
        }
        Err(_) => {
            let mut failed = updater.get();
            failed.status = "error".into();
            failed.error = Some("Could not reach minevex.site to check for updates.".into());
            if let Some(st) = app.try_state::<std::sync::Arc<crate::minecraft::LauncherState>>() {
                st.push_log(&app, "[UPDATE] check FAILED network unreachable");
            }
            failed.checked_at = Some(Utc::now().to_rfc3339());
            updater.set(&app, failed.clone());
            return failed;
        }
    };

    let data: Value = match resp.json().await {
        Ok(v) => v,
        Err(e) => {
            let mut failed = updater.get();
            failed.status = "error".into();
            failed.error = Some(format!("Invalid update manifest from minevex.site: {}", e));
            failed.checked_at = Some(Utc::now().to_rfc3339());
            updater.set(&app, failed.clone());
            return failed;
        }
    };

    let releases: Vec<ClientReleaseInfo> = data["releases"]
        .as_array()
        .map(|arr| arr.iter().filter_map(parse_release).collect())
        .unwrap_or_default();

    let latest = parse_release(&data["latest"]).or_else(|| releases.first().cloned());
    let latest_version = data["latestVersion"]
        .as_str()
        .map(|s| s.to_string())
        .or_else(|| latest.as_ref().map(|r| r.version.clone()))
        .unwrap_or_else(|| CURRENT_VERSION.to_string());

    let has_newer = compare_semver(&latest_version, CURRENT_VERSION) == Ordering::Greater;
    let updates_page_url = data["updatesPageUrl"]
        .as_str()
        .unwrap_or(UPDATES_PAGE_URL)
        .to_string();
    let download_page_url = data["downloadPageUrl"]
        .as_str()
        .unwrap_or(DOWNLOAD_PAGE_URL)
        .to_string();

    let next = UpdateState {
        status: if has_newer { "available".into() } else { "up-to-date".into() },
        current_version: CURRENT_VERSION.into(),
        latest_version: Some(latest_version),
        optional: latest.as_ref().map(|r| r.optional).unwrap_or(true),
        progress: None,
        downloaded_bytes: None,
        total_bytes: latest.as_ref().and_then(|r| r.binary_size_bytes.or(Some(r.size_bytes))),
        release_date: latest.as_ref().map(|r| r.date.clone()),
        release_title: latest.as_ref().map(|r| r.title.clone()),
        release_notes: latest.as_ref().map(|r| r.summary.clone()),
        download_url: latest.as_ref().map(|r| r.download_url.clone()),
        file_name: latest.as_ref().map(|r| r.file_name.clone()),
        size_bytes: latest.as_ref().map(|r| r.size_bytes),
        sha256: latest.as_ref().and_then(|r| r.sha256.clone()),
        binary_url: latest.as_ref().and_then(|r| r.binary_url.clone()),
        binary_sha256: latest.as_ref().and_then(|r| r.binary_sha256.clone()),
        binary_size_bytes: latest.as_ref().and_then(|r| r.binary_size_bytes),
        changes: latest.as_ref().map(|r| r.changes.clone()).unwrap_or_default(),
        releases,
        updates_page_url,
        download_page_url,
        installer_path: None,
        checked_at: Some(Utc::now().to_rfc3339()),
        error: None,
    };

    if let Some(st) = app.try_state::<std::sync::Arc<crate::minecraft::LauncherState>>() {
        st.push_log(&app, &format!("[UPDATE] check ok current={} latest={} available={}", CURRENT_VERSION, next.latest_version.as_deref().unwrap_or("-"), has_newer));
    }
    updater.set(&app, next.clone());
    next
}

async fn stream_download_verified(
    app: &AppHandle,
    updater: &Arc<UpdaterState>,
    tracker: &Arc<DownloadTracker>,
    download_id: &str,
    label: &str,
    dl_state: &mut UpdateState,
    url: &str,
    dest: &PathBuf,
    expected_sha256: Option<&str>,
    fallback_size: Option<u64>,
) -> Result<u64, String> {
    let parsed_url = validate_trusted_pc_download_url(url)?;
    let expected = expected_sha256
        .map(|s| s.trim())
        .filter(|s| s.len() == 64 && s.bytes().all(|b| b.is_ascii_hexdigit()))
        .ok_or_else(|| "Security block: update manifest is missing a valid 64-char SHA-256 digest.".to_string())?;

    // Never follow redirects during update downloads so an open redirect can never deliver external malware.
    let http = reqwest::Client::builder()
        .user_agent(format!("Minevex-Client/{}", CURRENT_VERSION))
        .timeout(Duration::from_secs(300))
        .redirect(reqwest::redirect::Policy::none())
        .build()
        .map_err(|e| e.to_string())?;

    let mut resp = http
        .get(parsed_url.as_str())
        .send()
        .await
        .map_err(|e| format!("Failed to download update package: {}", e))?;

    // GitHub Releases answer with a single 302 to their signed release-asset CDN.
    // Follow exactly that one hop, only to release-assets.githubusercontent.com
    // over HTTPS; every other redirect is refused.
    if matches!(resp.status().as_u16(), 301 | 302 | 303 | 307 | 308) {
        let location = resp
            .headers()
            .get(reqwest::header::LOCATION)
            .and_then(|v| v.to_str().ok())
            .ok_or_else(|| "Security block: update redirect is missing its target.".to_string())?;
        let target = reqwest::Url::parse(location)
            .map_err(|_| "Security block: update redirect target is invalid.".to_string())?;
        if target.scheme() != "https"
            || target.host_str() != Some("release-assets.githubusercontent.com")
        {
            return Err("Security block: refused to follow update redirect to an untrusted host.".into());
        }
        resp = http
            .get(target)
            .send()
            .await
            .map_err(|e| format!("Failed to download update package: {}", e))?;
    }

    if !resp.status().is_success() {
        return Err(format!("Update download failed with HTTP {}", resp.status().as_u16()));
    }

    let total = resp.content_length().or(fallback_size).filter(|&n| n > 0);
    if let Some(t) = total {
        if t > MAX_UPDATE_BYTES {
            return Err("Security block: update payload exceeds 200 MB safety limit.".into());
        }
    }
    dl_state.total_bytes = total;
    tracker.start(app, download_id, label, total);

    let mut file = File::create(dest).map_err(|e| {
        tracker.fail_if_active(app, download_id, &format!("Could not write temp update file: {}", e));
        format!("Could not write temp update file: {}", e)
    })?;
    let mut hasher = Sha256::new();
    let mut magic = [0u8; 4];
    let mut magic_len: usize = 0;
    let mut downloaded: u64 = 0;
    let mut stream = resp.bytes_stream();
    let mut last_emit = Instant::now();
    let lower_url = parsed_url.as_str().to_lowercase();

    while let Some(chunk_res) = stream.next().await {
        if tracker.is_cancelled(download_id) {
            let _ = fs::remove_file(dest);
            tracker.set_status(app, download_id, "cancelled", None);
            return Err("Download cancelled.".into());
        }
        let chunk = chunk_res.map_err(|e| {
            let _ = fs::remove_file(dest);
            tracker.fail_if_active(app, download_id, &format!("Download interrupted: {}", e));
            format!("Download interrupted: {}", e)
        })?;
        if magic_len < 4 {
            let take = (4 - magic_len).min(chunk.len());
            magic[magic_len..magic_len + take].copy_from_slice(&chunk[..take]);
            magic_len += take;
        }
        downloaded += chunk.len() as u64;
        if downloaded > MAX_UPDATE_BYTES {
            let _ = fs::remove_file(dest);
            tracker.fail_if_active(app, download_id, "Security block: update payload exceeded 200 MB safety limit.");
            return Err("Security block: update payload exceeded 200 MB safety limit.".into());
        }
        file.write_all(&chunk).map_err(|e| {
            let _ = fs::remove_file(dest);
            tracker.fail_if_active(app, download_id, &format!("Failed writing update file: {}", e));
            format!("Failed writing update file: {}", e)
        })?;
        hasher.update(&chunk);

        if last_emit.elapsed() >= Duration::from_millis(120) {
            let pct = total.map(|t| ((downloaded as f64 / t as f64) * 100.0).min(100.0) as u8);
            dl_state.progress = pct;
            dl_state.downloaded_bytes = Some(downloaded);
            updater.set(app, dl_state.clone());
            tracker.progress(app, download_id, downloaded, total);
            last_emit = Instant::now();
        }
    }
    drop(file);

    // Verify binary magic bytes before hash & execution
    if magic_len < 4 || !has_valid_pc_magic(&magic, &lower_url) {
        let _ = fs::remove_file(dest);
        return Err("Security block: downloaded update is not a valid Windows executable/archive.".into());
    }

    // Make sure the final bytes are visible even if the last chunk arrived
    // inside the throttle window.
    let final_pct = total.map(|t| ((downloaded as f64 / t as f64) * 100.0).min(100.0) as u8);
    dl_state.progress = final_pct;
    dl_state.downloaded_bytes = Some(downloaded);
    updater.set(app, dl_state.clone());
    tracker.progress(app, download_id, downloaded, total);
    tracker.set_status(app, download_id, "verifying", None);

    // Mandatory SHA-256 verification (never skipped)
    let actual_sha = hex::encode(hasher.finalize());
    if !actual_sha.eq_ignore_ascii_case(expected) {
        let _ = fs::remove_file(dest);
        return Err("Security block: downloaded update failed SHA-256 integrity verification and was deleted.".into());
    }

    Ok(downloaded)
}

/// Applies the update directly to the running `minevex-client.exe` in place (zero setup window)
/// and relaunches the updated binary cleanly.
pub async fn download_and_install(app: AppHandle, updater: Arc<UpdaterState>, db: AppDb, tracker: Arc<DownloadTracker>) -> Result<UpdateState, String> {
    let mut cur = updater.get();
    if cur.binary_url.as_deref().unwrap_or("").is_empty() && cur.download_url.as_deref().unwrap_or("").is_empty() {
        cur = check_updates(app.clone(), updater.clone()).await;
    }

    let current_exe = std::env::current_exe().map_err(|e| format!("Could not resolve launcher executable path: {}", e))?;
    let exe_dir = current_exe.parent().ok_or("Invalid executable directory")?;

    let mut dl_state = cur.clone();
    dl_state.status = "downloading".into();
    dl_state.progress = Some(0);
    dl_state.downloaded_bytes = Some(0);
    dl_state.error = None;
    updater.set(&app, dl_state.clone());

    let temp_dir = std::env::temp_dir().join("minevex-updates");
    fs::create_dir_all(&temp_dir).map_err(|e| format!("Failed to create temp update folder: {}", e))?;

    // Preferred path: seamless in-place binary replacement (no separate installer window!)
    if let Some(bin_url) = cur.binary_url.clone().filter(|u| !u.is_empty()) {
        let is_gzip = bin_url.to_lowercase().ends_with(".gz");
        let temp_dl = temp_dir.join(if is_gzip { "minevex-update.exe.gz" } else { "minevex-update.exe" });

        let downloaded = match stream_download_verified(
            &app,
            &updater,
            &tracker,
            "update-binary",
            "Minevex Client binary update",
            &mut dl_state,
            &bin_url,
            &temp_dl,
            cur.binary_sha256.as_deref(),
            cur.binary_size_bytes,
        )
        .await
        {
            Ok(n) => n,
            Err(msg) => {
                dl_state.status = "error".into();
                dl_state.error = Some(msg.clone());
                tracker.fail_if_active(&app, "update-binary", &msg);
                updater.set(&app, dl_state);
                return Err(msg);
            }
        };
        tracker.set_status(&app, "update-binary", "completed", None);

        // Transition to applying phase
        dl_state.status = "applying".into();
        dl_state.progress = Some(98);
        dl_state.downloaded_bytes = Some(downloaded);
        dl_state.total_bytes = Some(downloaded);
        updater.set(&app, dl_state.clone());

        let new_exe = exe_dir.join("minevex-client.exe.new");
        let old_exe = current_exe.with_extension("exe.old");

        // Decompress (or copy) verified update directly beside minevex-client.exe
        let write_result: Result<(), String> = (|| {
            let mut out = File::create(&new_exe)
                .map_err(|e| format!("Cannot write update next to minevex-client.exe ({}).", e))?;
            if is_gzip {
                let gz_file = File::open(&temp_dl).map_err(|e| e.to_string())?;
                let mut decoder = GzDecoder::new(gz_file);
                let mut buf = [0u8; 65536];
                let mut header = [0u8; 2];
                let mut got_header = false;
                loop {
                    let n = decoder.read(&mut buf).map_err(|e| format!("Corrupted update archive: {}", e))?;
                    if n == 0 {
                        break;
                    }
                    if !got_header {
                        if n < 2 {
                            return Err("Invalid Windows executable payload.".into());
                        }
                        header.copy_from_slice(&buf[..2]);
                        if &header != b"MZ" {
                            return Err("Downloaded payload is not a valid Windows executable.".into());
                        }
                        got_header = true;
                    }
                    out.write_all(&buf[..n]).map_err(|e| e.to_string())?;
                }
            } else {
                let bytes = fs::read(&temp_dl).map_err(|e| e.to_string())?;
                if bytes.len() < 2 || &bytes[..2] != b"MZ" {
                    return Err("Downloaded payload is not a valid Windows executable.".into());
                }
                out.write_all(&bytes).map_err(|e| e.to_string())?;
            }
            out.flush().map_err(|e| e.to_string())?;
            Ok(())
        })();

        let _ = fs::remove_file(&temp_dl);

        if let Err(err_msg) = write_result {
            let _ = fs::remove_file(&new_exe);
            dl_state.status = "error".into();
            dl_state.error = Some(err_msg.clone());
            updater.set(&app, dl_state);
            return Err(err_msg);
        }

        // Atomic Windows NTFS in-place executable swap:
        // Windows allows renaming a running .exe on the same volume, then moving the new .exe into place.
        let _ = fs::remove_file(&old_exe);
        if let Err(e) = fs::rename(&current_exe, &old_exe) {
            let _ = fs::remove_file(&new_exe);
            let msg = format!("Could not swap running executable: {}", e);
            dl_state.status = "error".into();
            dl_state.error = Some(msg.clone());
            updater.set(&app, dl_state);
            return Err(msg);
        }

        if let Err(e) = fs::rename(&new_exe, &current_exe) {
            // Roll back immediately so the user never loses their working binary
            let _ = fs::rename(&old_exe, &current_exe);
            let _ = fs::remove_file(&new_exe);
            let msg = format!("Failed to activate updated executable: {}", e);
            dl_state.status = "error".into();
            dl_state.error = Some(msg.clone());
            updater.set(&app, dl_state);
            return Err(msg);
        }

        dl_state.status = "downloaded".into();
        dl_state.progress = Some(100);
        dl_state.installer_path = Some(current_exe.to_string_lossy().to_string());
        updater.set(&app, dl_state.clone());

        // Telemetry is queued before the relaunch, so a failed report is retried next launch.
        telemetry::fire(&db, "client_download");

        // Relaunch the newly updated minevex-client.exe directly and close the old process
        let mut relaunch = Command::new(&current_exe);
        #[cfg(windows)]
        relaunch.creation_flags(CREATE_NO_WINDOW);
        relaunch
            .spawn()
            .map_err(|e| format!("Update applied, please reopen Minevex Client: {}", e))?;

        let app_exit = app.clone();
        tokio::spawn(async move {
            tokio::time::sleep(Duration::from_millis(400)).await;
            app_exit.exit(0);
        });

        return Ok(dl_state);
    }

    // Silent fallback ONLY if an older manifest does not include `binaryUrl`
    let setup_url = cur
        .download_url
        .clone()
        .filter(|u| !u.is_empty())
        .ok_or_else(|| "No update package URL available for this release.".to_string())?;
    let dest = temp_dir.join("Minevex-Client-Update-Setup.exe");

    let downloaded = match stream_download_verified(
        &app,
        &updater,
        &tracker,
        "update-setup",
        "Minevex Client setup update",
        &mut dl_state,
        &setup_url,
        &dest,
        cur.sha256.as_deref(),
        cur.size_bytes,
    )
    .await
    {
        Ok(n) => n,
        Err(msg) => {
            dl_state.status = "error".into();
            dl_state.error = Some(msg.clone());
            tracker.fail_if_active(&app, "update-setup", &msg);
            updater.set(&app, dl_state);
            return Err(msg);
        }
    };
    tracker.set_status(&app, "update-setup", "completed", None);

    dl_state.status = "downloaded".into();
    dl_state.progress = Some(100);
    dl_state.downloaded_bytes = Some(downloaded);
    dl_state.total_bytes = Some(downloaded);
    dl_state.installer_path = Some(dest.to_string_lossy().to_string());
    updater.set(&app, dl_state.clone());

    // Telemetry is queued before the installer runs, so a failed report is retried next launch.
    telemetry::fire(&db, "client_download");

    // Silent NSIS update (/S) so no setup wizard opens
    let mut installer = Command::new(&dest);
    installer.arg("/S");
    #[cfg(windows)]
    installer.creation_flags(CREATE_NO_WINDOW);
    installer
        .spawn()
        .map_err(|e| format!("Downloaded update, but failed to apply silently: {}", e))?;

    let app_exit = app.clone();
    tokio::spawn(async move {
        tokio::time::sleep(Duration::from_millis(450)).await;
        app_exit.exit(0);
    });

    Ok(dl_state)
}
