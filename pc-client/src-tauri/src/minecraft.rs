use std::collections::HashMap;
use std::error::Error as StdError;
use std::fs::{self, File};
use std::io::{BufRead, BufReader, Write};
use std::path::{Component, Path, PathBuf};
use std::process::{Child, Command, ExitStatus, Stdio};
use std::sync::atomic::{AtomicBool, AtomicUsize, Ordering};
use std::sync::{Arc, Mutex};
use std::time::{Duration, Instant, SystemTime};
use chrono::Utc;
use futures_util::stream::{self, StreamExt};
use serde_json::Value;
use sha1::{Digest, Sha1};
use sha2::Sha256;
use sysinfo::System;
use tauri::{AppHandle, Emitter};

use tauri::Manager;
#[cfg(windows)]
use std::os::windows::process::CommandExt;
#[cfg(unix)]
use std::os::unix::process::ExitStatusExt;

use crate::auth::valid_mc_access_token;
use crate::db::AppDb;
use crate::downloads::DownloadTracker;
use crate::models::{AccountRecord, JavaRuntimeInfo, LaunchStatus, McVersionSummary, ProfileRecord};
use crate::mods;

const MOJANG_MANIFEST: &str = "https://piston-meta.mojang.com/mc/game/version_manifest_v2.json";
const FABRIC_META: &str = "https://meta.fabricmc.net/v2";
const MINEVEX_MOD_1_21_1: &[u8] = include_bytes!("../resources/minevex-client-mod-1.21.1.jar");
const MINEVEX_MOD_1_21_4: &[u8] = include_bytes!("../resources/minevex-client-mod-1.0.0.jar");
const MINEVEX_MOD_1_21_11: &[u8] = include_bytes!("../resources/minevex-client-mod-1.21.11.jar");
const MINEVEX_MOD_26_3: &[u8] = include_bytes!("../resources/minevex-client-mod-26.3.jar");

/// Minecraft Java's Max FPS slider accepts 10-260 and labels the top value 260 "Unlimited"
/// in game, although it is still a 260 FPS cap. Values outside that range, including 0, are
/// rejected and fall back to the 120 FPS default, which is why the slider showed 120 FPS.
const UNCAPPED_MAX_FPS: &str = "260";

pub fn deploy_minevex_core_mod(profile: &ProfileRecord) -> Option<String> {
    if profile.mod_loader != "fabric" {
        return None;
    }
    let (fname, bytes): (&str, &[u8]) = match profile.mc_version.as_str() {
        "26.3" => ("minevex-client-mod-1.0.0+26.3.jar", MINEVEX_MOD_26_3),
        "1.21.11" => ("minevex-client-mod-1.0.0+1.21.11.jar", MINEVEX_MOD_1_21_11),
        "1.21.1" => ("minevex-client-mod-1.0.0+1.21.1.jar", MINEVEX_MOD_1_21_1),
        "1.21.4" => ("minevex-client-mod-1.0.0.jar", MINEVEX_MOD_1_21_4),
        _ => return None,
    };
    let mods_dir = Path::new(&profile.game_dir).join("mods");
    let _ = fs::create_dir_all(&mods_dir);
    let dest = mods_dir.join(fname);
    let disabled = mods_dir.join(format!("{}.disabled", fname));
    if disabled.exists() {
        return None; // Respect user disabling the mod
    }
    // Always rewrite the core mod so an older build with the same file size is
    // never left in the profile folder. It is only a few MB and guarantees the
    // current UI, splash screen and theme fixes are actually used.
    if fs::write(&dest, bytes).is_ok() {
        Some(fname.to_string())
    } else {
        None
    }
}

#[cfg(windows)]
const CREATE_NO_WINDOW: u32 = 0x08000000;
#[cfg(windows)]
const ABOVE_NORMAL_PRIORITY_CLASS: u32 = 0x00008000;

pub struct LauncherState {
    pub status: Mutex<LaunchStatus>,
    pub logs: Mutex<Vec<String>>,
    pub child: Mutex<Option<Child>>,
    /// Set by launcher_stop before killing the child so the exit monitor can tell an
    /// intentional stop apart from a real crash (Windows TerminateProcess exits with code 1).
    pub stop_requested: AtomicBool,
}

impl LauncherState {
    pub fn new() -> Self {
        Self {
            stop_requested: AtomicBool::new(false),
            status: Mutex::new(LaunchStatus {
                state: "idle".into(),
                profile_id: None,
                message: "Ready to play".into(),
                progress: 0,
                pid: None,
                started_at: None,
                exit_code: None,
                server_address: None,
            }),
            logs: Mutex::new(Vec::new()),
            child: Mutex::new(None),
        }
    }

    pub fn set_status(&self, app: &AppHandle, st: LaunchStatus) {
        *self.status.lock().unwrap() = st.clone();
        let _ = app.emit("launcher:status", st);
    }

    pub fn push_log(&self, app: &AppHandle, msg: &str) {
        let line = format!("[{}] {}", Utc::now().format("%H:%M:%S"), msg.trim());
        {
            let mut l = self.logs.lock().unwrap();
            l.push(line.clone());
            if l.len() > 400 {
                let drain = l.len() - 300;
                l.drain(0..drain);
            }
        }
        let _ = app.emit("launcher:log", line);
    }
}

/// Returns (exit code, terminating signal on Unix). A signalled process has no exit
/// code, so it is reported as -1 instead of being mistaken for a clean exit 0.
fn minecraft_exit_code(status: &ExitStatus) -> (i32, Option<i32>) {
    #[cfg(unix)]
    {
        (status.code().unwrap_or(-1), status.signal())
    }
    #[cfg(not(unix))]
    {
        // Windows ExitStatus has no signal() API; a missing code means abnormal termination.
        (status.code().unwrap_or(-1), None)
    }
}

/// Pushes the head (Description, exception, Caused by chain and the first stack frames)
/// plus the tail of a crash report written during this launch into the launcher log so the
/// renderer can surface the real failure. Read-only: never touches game or mod files.
/// Every pushed line is length-bounded so one huge line cannot flood the console.
fn push_latest_crash_report(
    app: &AppHandle,
    state: &LauncherState,
    game_dir: &Path,
    launch_started: SystemTime,
) {
    const MAX_LINE_CHARS: usize = 220;
    const MAX_HEAD_LINES: usize = 30;
    const TAIL_LINES: usize = 18;

    let truncate = |line: &str| -> String {
        if line.chars().count() > MAX_LINE_CHARS {
            format!("{}...", line.chars().take(MAX_LINE_CHARS - 3).collect::<String>())
        } else {
            line.to_string()
        }
    };

    let report_dir = game_dir.join("crash-reports");
    let mut newest: Option<(SystemTime, PathBuf)> = None;
    if let Ok(entries) = fs::read_dir(report_dir) {
        for entry in entries.flatten() {
            let path = entry.path();
            let is_crash_report = path
                .file_name()
                .and_then(|n| n.to_str())
                .map(|n| (n.starts_with("crash-") && n.ends_with(".txt")) || (n.starts_with("hs_err_pid") && n.ends_with(".log")))
                .unwrap_or(false);
            if !is_crash_report || !path.is_file() {
                continue;
            }
            let modified = entry
                .metadata()
                .and_then(|m| m.modified())
                .unwrap_or(SystemTime::UNIX_EPOCH);
            // A report older than this launch belongs to an earlier crash, so skip it.
            if modified.duration_since(launch_started).is_err() {
                continue;
            }
            if newest.as_ref().map(|(t, _)| modified > *t).unwrap_or(true) {
                newest = Some((modified, path));
            }
        }
    }

    let (_, path) = match newest {
        Some(found) => found,
        None => return,
    };
    let raw = match fs::read_to_string(&path) {
        Ok(text) => text,
        Err(_) => return,
    };
    let lines: Vec<&str> = raw.lines().collect();
    let label = path
        .file_name()
        .map(|n| n.to_string_lossy().into_owned())
        .unwrap_or_else(|| "crash report".into());

    // The exception and its stack trace live at the top of a vanilla crash report.
    // Push the Description line, then the exception, its Caused by chain and the
    // first stack frames, stopping before the detailed walkthrough repeats them.
    if let Some(di) = lines.iter().position(|l| l.trim_start().starts_with("Description:")) {
        state.push_log(app, &format!("[Crash report] {} (head):", label));
        state.push_log(app, &truncate(lines[di].trim_end()));
        let mut pushed = 0usize;
        for line in lines.iter().skip(di + 1) {
            let trimmed = line.trim();
            if trimmed.is_empty() {
                continue;
            }
            if trimmed.starts_with("A detailed walkthrough")
                || trimmed.starts_with("-- Head --")
                || trimmed.starts_with("-- System Details --")
            {
                break;
            }
            state.push_log(app, &truncate(line.trim_end()));
            pushed += 1;
            if pushed >= MAX_HEAD_LINES {
                break;
            }
        }
    }

    // Keep the existing tail as well (system details and mod list).
    let start = lines.len().saturating_sub(TAIL_LINES);
    state.push_log(app, &format!("[Crash report] {} (tail):", label));
    for line in lines.iter().skip(start) {
        state.push_log(app, &truncate(line.trim_end()));
    }
}

fn build_fast_client() -> reqwest::Client {
    reqwest::Client::builder()
        .pool_max_idle_per_host(64)
        .tcp_nodelay(true)
        .connect_timeout(std::time::Duration::from_secs(20))
        .read_timeout(std::time::Duration::from_secs(90))
        .user_agent("MINEVEX-CLIENT/1.0.60")
        .build()
        .unwrap_or_else(|_| reqwest::Client::new())
}

/// Minimum Java feature release required by a Minecraft version.
/// Mojang uses two schemes: legacy "1.26.x" IDs (minor segment >= 26) and new "26.3"
/// style IDs (first segment >= 26). Both require Java 25; 1.21.x and older need Java 21.
pub fn required_java_for_mc(mc_version: &str) -> u32 {
    let leading_number = |s: &str| -> u32 {
        let digits: String = s.chars().take_while(|c| c.is_ascii_digit()).collect();
        digits.parse::<u32>().unwrap_or(0)
    };
    let parts: Vec<&str> = mc_version.split('.').collect();
    let first = parts.first().map(|s| leading_number(s)).unwrap_or(0);
    let second = parts.get(1).map(|s| leading_number(s)).unwrap_or(0);
    if first >= 26 || (first == 1 && second >= 26) { 25 } else { 21 }
}

pub fn detect_java_runtimes() -> Vec<JavaRuntimeInfo> {
    let mut candidates: Vec<PathBuf> = Vec::new();
    let probe_exe = if cfg!(windows) { "java.exe" } else { "java" };
    if let Ok(jh) = std::env::var("JAVA_HOME") {
        let p = PathBuf::from(jh).join("bin").join(probe_exe);
        if p.exists() { candidates.push(p); }
    }
    if cfg!(windows) {
        for root in [
            r"C:\Program Files\Java",
            r"C:\Program Files\Microsoft",
            r"C:\Program Files\Eclipse Adoptium",
            r"C:\Program Files\Zulu",
        ] {
            if let Ok(rd) = fs::read_dir(root) {
                for e in rd.flatten() {
                    let p = e.path().join("bin").join(probe_exe);
                    if p.exists() { candidates.push(p); }
                }
            }
        }
    }
    // JREs installed by the launcher itself.
    let installed_root = crate::db::app_data_dir().join("java");
    if let Ok(rd) = fs::read_dir(&installed_root) {
        for e in rd.flatten() {
            let p = e.path().join("bin").join(probe_exe);
            if p.exists() { candidates.push(p); }
        }
    }

    let mut out: Vec<JavaRuntimeInfo> = Vec::new();
    if let Some(info) = probe_java(probe_exe, true) {
        out.push(info);
    }
    for c in candidates {
        let s = c.to_string_lossy().to_string();
        if let Some(info) = probe_java(&s, false) {
            if !out.iter().any(|x| x.path.eq_ignore_ascii_case(&info.path)) {
                out.push(info);
            }
        }
    }
    out.sort_by(|a, b| b.major.cmp(&a.major));
    out
}

fn probe_java(exe: &str, is_default: bool) -> Option<JavaRuntimeInfo> {
    // javaw.exe writes no -version output on Windows, so probing it directly yields None
    // and callers silently assume Java 21. Probe the java.exe sibling when available.
    #[cfg(windows)]
    let probe_exe: String = if exe.to_lowercase().ends_with("javaw.exe") {
        let sibling = format!("{}a.exe", &exe[..exe.len() - 5]);
        if Path::new(&sibling).exists() { sibling } else { exe.to_string() }
    } else {
        exe.to_string()
    };
    #[cfg(not(windows))]
    let probe_exe: String = exe.to_string();
    let mut cmd = Command::new(&probe_exe);
    cmd.arg("-version");
    #[cfg(windows)]
    cmd.creation_flags(CREATE_NO_WINDOW);
    let output = cmd.output().ok()?;
    let text = format!("{}\n{}", String::from_utf8_lossy(&output.stderr), String::from_utf8_lossy(&output.stdout));
    let ver = text.split('"').nth(1)?.to_string();
    let major: u32 = if ver.starts_with("1.") {
        ver.split('.').nth(1).and_then(|s| s.parse().ok()).unwrap_or(0)
    } else {
        ver.split('.').next().and_then(|s| s.parse().ok()).unwrap_or(0)
    };
    if major == 0 { return None; }
    let vendor = if text.contains("Microsoft") { "Microsoft OpenJDK" }
        else if text.contains("Temurin") || text.contains("Adoptium") { "Eclipse Temurin" }
        else if text.contains("Zulu") { "Azul Zulu" }
        else { "OpenJDK" };
    // Return javaw.exe path on Windows if sibling exists so Minecraft launches cleanly without a console window
    let launch_path = if cfg!(windows) && exe.to_lowercase().ends_with("java.exe") {
        let javaw = format!("{}w.exe", &exe[..exe.len() - 4]);
        if Path::new(&javaw).exists() { javaw } else { exe.to_string() }
    } else {
        exe.to_string()
    };
    Some(JavaRuntimeInfo { path: launch_path, version: ver, major, vendor: vendor.into(), is_default })
}

/// Hosts that may serve Java metadata or archives. Redirects are checked against the same list.
const JAVA_DOWNLOAD_HOSTS: &[&str] = &[
    "api.adoptium.net",
    "github.com",
    "release-assets.githubusercontent.com",
    "objects.githubusercontent.com",
];

fn java_host_allowed(url: &str) -> bool {
    let host = url
        .split("://")
        .nth(1)
        .unwrap_or("")
        .split('/')
        .next()
        .unwrap_or("")
        .split(':')
        .next()
        .unwrap_or("")
        .to_lowercase();
    JAVA_DOWNLOAD_HOSTS.contains(&host.as_str())
}

/// Extracts a zip while rejecting absolute paths, traversal, and non-normal components.
fn extract_java_zip(zip_path: &Path, dest: &Path) -> Result<(), String> {
    let file = File::open(zip_path).map_err(|e| format!("Could not open Java archive: {}", e))?;
    let mut archive = zip::ZipArchive::new(file).map_err(|e| format!("Invalid Java archive: {}", e))?;
    let root = dest.canonicalize().unwrap_or_else(|_| dest.to_path_buf());
    for i in 0..archive.len() {
        let mut entry = archive.by_index(i).map_err(|e| e.to_string())?;
        let name = entry.name().to_string();
        let mut out = root.clone();
        for component in Path::new(&name).components() {
            match component {
                Component::Normal(part) => out.push(part),
                Component::CurDir => {}
                _ => return Err(format!("Unsafe path in Java archive: {}", name)),
            }
        }
        if out == root {
            continue;
        }
        if !out.starts_with(&root) {
            return Err(format!("Unsafe path in Java archive: {}", name));
        }
        if entry.is_dir() {
            fs::create_dir_all(&out).map_err(|e| e.to_string())?;
        } else {
            if let Some(parent) = out.parent() {
                fs::create_dir_all(parent).map_err(|e| e.to_string())?;
            }
            let mut target = File::create(&out).map_err(|e| format!("Could not extract {}: {}", name, e))?;
            std::io::copy(&mut entry, &mut target).map_err(|e| e.to_string())?;
        }
    }
    Ok(())
}

/// Downloads and installs an Eclipse Temurin JRE for the requested Java feature release.
/// Metadata and archive hosts are allowlisted, SHA-256 is verified before extraction, and
/// every zip entry is checked for path traversal. Returns the javaw.exe launch path.
pub async fn install_java(app: AppHandle, tracker: Arc<DownloadTracker>, major: u32) -> Result<String, String> {
    if major != 21 && major != 25 {
        return Err(format!("Automatic Java install supports releases 21 and 25, got {}.", major));
    }
    let meta_url = format!(
        "https://api.adoptium.net/v3/assets/latest/{}/hotspot?architecture=x64&image_type=jre&os=windows&vendor=eclipse",
        major
    );
    if !java_host_allowed(&meta_url) {
        return Err("Refused to fetch Java metadata from an untrusted host.".into());
    }
    let http = reqwest::Client::builder()
        .timeout(std::time::Duration::from_secs(300))
        .user_agent("MINEVEX-CLIENT-JAVA-INSTALLER")
        .build()
        .map_err(|e| e.to_string())?;

    let meta: Value = http
        .get(&meta_url)
        .send()
        .await
        .map_err(|e| format!("Failed to reach Java download service: {}", e))?
        .json()
        .await
        .map_err(|e| e.to_string())?;
    let asset = meta
        .as_array()
        .and_then(|a| a.first())
        .ok_or("No Java build available for this platform.")?;
    let link = asset["binary"]["package"]["link"]
        .as_str()
        .ok_or("Java build is missing its download URL.")?;
    let expected_sha = asset["binary"]["package"]["checksum"]
        .as_str()
        .filter(|s| s.len() == 64)
        .ok_or("Java build is missing its SHA-256 checksum.")?;
    if !java_host_allowed(link) {
        return Err("Refused to download Java from an untrusted host.".into());
    }

    let root = crate::db::app_data_dir().join("java");
    fs::create_dir_all(&root).map_err(|e| e.to_string())?;
    let staging = root.join(format!(".staging-{}", major));
    if staging.exists() {
        let _ = fs::remove_dir_all(&staging);
    }
    fs::create_dir_all(&staging).map_err(|e| e.to_string())?;
    let zip_path = staging.join("jre.zip");

    let resp = http
        .get(link)
        .send()
        .await
        .map_err(|e| format!("Java download failed: {}", e))?;
    if !resp.status().is_success() {
        let _ = fs::remove_dir_all(&staging);
        return Err(format!("Java download failed with HTTP {}", resp.status().as_u16()));
    }
    let final_host = resp.url().host_str().unwrap_or("").to_lowercase();
    if !JAVA_DOWNLOAD_HOSTS.contains(&final_host.as_str()) {
        let _ = fs::remove_dir_all(&staging);
        return Err(format!("Refused Java download redirected to untrusted host: {}", final_host));
    }

    let download_id = format!("java-{}", major);
    let total = resp.content_length().filter(|&n| n > 0);
    tracker.start(&app, &download_id, &format!("Java {} runtime", major), total);

    let mut file = File::create(&zip_path).map_err(|e| {
        tracker.fail_if_active(&app, &download_id, &format!("Java download failed: {}", e));
        e.to_string()
    })?;
    let mut hasher = Sha256::new();
    let mut downloaded: u64 = 0;
    let mut stream = resp.bytes_stream();
    let mut last_emit = Instant::now();
    while let Some(chunk_res) = stream.next().await {
        if tracker.is_cancelled(&download_id) {
            let _ = fs::remove_dir_all(&staging);
            tracker.set_status(&app, &download_id, "cancelled", None);
            return Err("Java download cancelled.".into());
        }
        let chunk = chunk_res.map_err(|e| {
            let _ = fs::remove_dir_all(&staging);
            tracker.fail_if_active(&app, &download_id, &format!("Java download failed: {}", e));
            format!("Java download failed: {}", e)
        })?;
        file.write_all(&chunk).map_err(|e| {
            let _ = fs::remove_dir_all(&staging);
            tracker.fail_if_active(&app, &download_id, &format!("Java download failed: {}", e));
            format!("Java download failed: {}", e)
        })?;
        hasher.update(&chunk);
        downloaded += chunk.len() as u64;
        if last_emit.elapsed() >= Duration::from_millis(120) {
            tracker.progress(&app, &download_id, downloaded, total);
            last_emit = Instant::now();
        }
    }
    drop(file);
    tracker.progress(&app, &download_id, downloaded, total);
    tracker.set_status(&app, &download_id, "verifying", None);

    let actual_sha = hex::encode(hasher.finalize());
    if !actual_sha.eq_ignore_ascii_case(expected_sha) {
        let _ = fs::remove_dir_all(&staging);
        tracker.fail_if_active(
            &app,
            &download_id,
            &format!("Java archive failed SHA-256 verification ({} bytes downloaded).", downloaded),
        );
        return Err(format!(
            "Java archive failed SHA-256 verification ({} bytes downloaded).",
            downloaded
        ));
    }
    tracker.set_status(&app, &download_id, "completed", None);

    if let Err(e) = extract_java_zip(&zip_path, &staging) {
        let _ = fs::remove_dir_all(&staging);
        return Err(e);
    }
    let _ = fs::remove_file(&zip_path);

    let mut jre_home: Option<PathBuf> = None;
    for entry in fs::read_dir(&staging).map_err(|e| e.to_string())?.flatten() {
        let p = entry.path();
        if p.is_dir() && p.join("bin").join("java.exe").exists() {
            jre_home = Some(p);
            break;
        }
    }
    let jre_home = jre_home.ok_or("Downloaded Java archive did not contain bin/java.exe.")?;

    let final_dir = root.join(format!("jre{}", major));
    if final_dir.exists() {
        fs::remove_dir_all(&final_dir).map_err(|e| e.to_string())?;
    }
    fs::rename(&jre_home, &final_dir).map_err(|e| format!("Could not install Java: {}", e))?;
    let _ = fs::remove_dir_all(&staging);

    let java_exe = final_dir.join("bin").join("java.exe").to_string_lossy().to_string();
    let info = probe_java(&java_exe, false).ok_or("Installed Java could not be verified.")?;
    if info.major != major {
        return Err(format!("Installed Java {} but expected Java {}.", info.major, major));
    }
    Ok(info.path)
}

/// Returns true when Windows reports a real hardware display adapter. Virtual/basic adapters
/// (RDP, VMware, WARP, Microsoft Basic Display) cannot provide the desktop OpenGL Minecraft
/// needs, so the launcher must let LWJGL use its software fallback on those machines.
#[cfg(windows)]
fn has_hardware_gpu() -> bool {
    static CACHED_GPU: std::sync::OnceLock<bool> = std::sync::OnceLock::new();
    *CACHED_GPU.get_or_init(|| {
        let mut cmd = Command::new("powershell.exe");
        cmd.args([
            "-NoProfile", "-NonInteractive", "-Command",
            "Get-CimInstance Win32_VideoController | ForEach-Object { $_.Name }",
        ]);
        cmd.creation_flags(CREATE_NO_WINDOW);
        let output = match cmd.output() {
            Ok(o) => o,
            Err(_) => return true,
        };
        if !output.status.success() { return true; }
        let text = String::from_utf8_lossy(&output.stdout).to_lowercase();
        if text.trim().is_empty() { return true; }
        let software = text.contains("basic display")
            || text.contains("basic render")
            || text.contains("microsoft remote display")
            || text.contains("vmware")
            || text.contains("virtualbox")
            || text.contains("hyper-v")
            || text.contains("llvmpipe")
            || text.contains("swiftshader")
            || text.contains("warp");
        !software
    })
}

#[cfg(not(windows))]
fn has_hardware_gpu() -> bool { true }

pub async fn fetch_mc_versions(mc_root: &str, include_snapshots: bool) -> Result<Vec<McVersionSummary>, String> {
    let http = build_fast_client();
    let data: Value = http.get(MOJANG_MANIFEST).send().await.map_err(|e| e.to_string())?.json().await.map_err(|e| e.to_string())?;
    let versions_dir = Path::new(mc_root).join("versions");
    let list = data["versions"].as_array().ok_or("Invalid Mojang manifest")?;
    let mut out = Vec::new();
    for v in list {
        let vtype = v["type"].as_str().unwrap_or("release");
        if vtype != "release" && !(include_snapshots && vtype == "snapshot") { continue; }
        let id = v["id"].as_str().unwrap_or("").to_string();
        let installed = versions_dir.join(&id).join(format!("{}.json", id)).exists();
        out.push(McVersionSummary {
            id,
            version_type: vtype.into(),
            release_time: v["releaseTime"].as_str().unwrap_or("").into(),
            url: v["url"].as_str().unwrap_or("").into(),
            installed,
        });
        if out.len() >= 100 { break; }
    }
    Ok(out)
}

fn reqwest_error_context(context: &str, error: reqwest::Error) -> String {
    let mut message = format!("{}: {}", context, error);
    let mut source = StdError::source(&error);
    while let Some(cause) = source {
        message.push_str("; caused by: ");
        message.push_str(&cause.to_string());
        source = StdError::source(cause);
    }
    message
}

fn find_cached_fabric_profile(mc_root: &str, mc_version: &str) -> Option<(String, String)> {
    let versions_dir = Path::new(mc_root).join("versions");
    let prefix = "fabric-loader-";
    let suffix = format!("-{}", mc_version);
    let mut cached = Vec::new();
    let entries = fs::read_dir(versions_dir).ok()?;
    for entry in entries.flatten() {
        let name = entry.file_name().to_string_lossy().to_string();
        if !name.starts_with(prefix) || !name.ends_with(&suffix) { continue; }
        let loader = &name[prefix.len()..name.len() - suffix.len()];
        if loader.is_empty() { continue; }
        let json_path = entry.path().join(format!("{}.json", name));
        if json_path.is_file() { cached.push((name.clone(), loader.to_string())); }
    }
    cached.sort_by(|a, b| a.1.cmp(&b.1));
    cached.into_iter().next_back()
}

async fn fetch_json_with_retries(http: &reqwest::Client, url: &str, context: &str) -> Result<Value, String> {
    let mut last_error = String::new();
    for attempt in 1u64..=3 {
        match http.get(url).send().await {
            Ok(response) => {
                let status = response.status();
                if !status.is_success() {
                    last_error = format!("{}: Fabric Meta returned HTTP {} for {}", context, status, url);
                } else {
                    match response.json::<Value>().await {
                        Ok(value) => return Ok(value),
                        Err(error) => last_error = reqwest_error_context(context, error),
                    }
                }
            }
            Err(error) => last_error = reqwest_error_context(context, error),
        }
        if attempt < 3 {
            tokio::time::sleep(Duration::from_millis(350 * attempt)).await;
        }
    }
    Err(format!("{} (3 attempts)", last_error))
}

pub async fn install_fabric_profile(mc_root: &str, mc_version: &str, preferred_loader: Option<String>) -> Result<(String, String), String> {
    let http = build_fast_client();
    let preferred_loader = preferred_loader.and_then(|v| {
        let trimmed = v.trim().to_string();
        if trimmed.is_empty() { None } else { Some(trimmed) }
    });

    // A complete cached Fabric profile >= 0.20.x can launch without any Fabric Meta request.
    // Older cached loaders (< 0.20.1) are refreshed so Sodium Extra 0.9.7+ on MC 1.21.1 boots cleanly.
    let cached_fallback = if preferred_loader.is_none() {
        find_cached_fabric_profile(mc_root, mc_version)
    } else {
        None
    };
    if let Some((ref cid, ref clv)) = cached_fallback {
        if clv.starts_with("0.20.") || clv.starts_with("0.21.") {
            return Ok((cid.clone(), clv.clone()));
        }
    }

    let loader_ver = match preferred_loader {
        Some(v) => v,
        None => {
            let url = format!("{}/versions/loader/{}", FABRIC_META, urlencoding::encode(mc_version));
            match fetch_json_with_retries(&http, &url, "Fabric loader metadata request failed").await {
                Ok(loaders) => {
                    let list = loaders.as_array().ok_or("Fabric is not available for this Minecraft version.")?;
                    let chosen = list.iter()
                        .find(|entry| entry["loader"]["stable"].as_bool().unwrap_or(false))
                        .or_else(|| list.first())
                        .ok_or("Fabric is not available for this Minecraft version.")?;
                    chosen["loader"]["version"].as_str().ok_or("Fabric is not available for this Minecraft version.")?.to_string()
                }
                Err(e) => {
                    if let Some(cached) = cached_fallback {
                        return Ok(cached);
                    }
                    return Err(e);
                }
            }
        }
    };
    let custom_id = format!("fabric-loader-{}-{}", loader_ver, mc_version);
    let dir = Path::new(mc_root).join("versions").join(&custom_id);
    fs::create_dir_all(&dir).map_err(|e| e.to_string())?;
    let json_path = dir.join(format!("{}.json", custom_id));
    if !json_path.exists() {
        let url = format!("{}/versions/loader/{}/{}/profile/json", FABRIC_META, urlencoding::encode(mc_version), urlencoding::encode(&loader_ver));
        let mut last_error = String::new();
        let mut txt = None;
        for attempt in 1u64..=3 {
            match http.get(url.clone()).send().await {
                Ok(response) if response.status().is_success() => match response.text().await {
                    Ok(body) => { txt = Some(body); break; }
                    Err(error) => last_error = reqwest_error_context("Fabric profile download failed", error),
                },
                Ok(response) => last_error = format!("Fabric profile download failed: Fabric Meta returned HTTP {} for {}", response.status(), url),
                Err(error) => last_error = reqwest_error_context("Fabric profile download failed", error),
            }
            if attempt < 3 { tokio::time::sleep(Duration::from_millis(350 * attempt)).await; }
        }
        let txt = txt.ok_or_else(|| format!("{} (3 attempts)", last_error))?;
        fs::write(&json_path, txt).map_err(|e| e.to_string())?;
    }
    Ok((custom_id, loader_ver))
}

/// Ensures a compatible Java runtime (Java 25 for MC 26.3+, Java 21 for 1.21.x) is available,
/// automatically downloading and verifying it via Rust when missing.
pub async fn ensure_java_for_mc_version(
    app: &AppHandle,
    tracker: Arc<DownloadTracker>,
    mc_version: &str,
) -> Result<(u32, String), String> {
    let needed = required_java_for_mc(mc_version);
    let runtimes = tokio::task::spawn_blocking(detect_java_runtimes)
        .await
        .map_err(|e| e.to_string())?;
    if let Some(j) = runtimes
        .iter()
        .find(|j| j.major == needed)
        .or_else(|| runtimes.iter().find(|j| j.major > needed))
    {
        return Ok((j.major, j.path.clone()));
    }
    let installed = install_java(app.clone(), tracker, needed).await?;
    Ok((needed, installed))
}

/// Manual Rust pre-downloader for any supported Minecraft version (e.g. 26.3, 1.21.11):
/// downloads required Java (Java 25 for 26.3), Mojang version JSON, Client JAR, all OS libraries
/// (24x concurrent Rust streams), and optional Fabric Loader metadata.
pub async fn download_version_files(
    app: AppHandle,
    tracker: Arc<DownloadTracker>,
    mc_root: &str,
    mc_version: &str,
    mod_loader: &str,
) -> Result<Value, String> {
    let download_id = format!("mc-version-{}", mc_version);
    tracker.start(&app, &download_id, &format!("Minecraft {} ({})", mc_version, mod_loader), Some(100));

    let (java_major, java_path) = match ensure_java_for_mc_version(&app, tracker.clone(), mc_version).await {
        Ok(res) => res,
        Err(e) => {
            tracker.fail_if_active(&app, &download_id, &e);
            return Err(e);
        }
    };
    tracker.progress(&app, &download_id, 20, Some(100));

    let http = build_fast_client();
    let root = PathBuf::from(mc_root);
    let ver_dir = root.join("versions").join(mc_version);
    let ver_json_path = ver_dir.join(format!("{}.json", mc_version));
    if !ver_json_path.exists() {
        let manifest: Value = http
            .get(MOJANG_MANIFEST)
            .send()
            .await
            .map_err(|e| e.to_string())?
            .json()
            .await
            .map_err(|e| e.to_string())?;
        let entry = manifest["versions"]
            .as_array()
            .and_then(|arr| arr.iter().find(|v| v["id"].as_str() == Some(mc_version)))
            .ok_or_else(|| format!("Minecraft version {} not found in Mojang manifest.", mc_version))?;
        let url = entry["url"].as_str().ok_or("Missing version metadata URL")?;
        download_fast(&http, url, &ver_json_path, entry["sha1"].as_str(), None).await?;
    }
    let ver_meta: Value = serde_json::from_str(
        &fs::read_to_string(&ver_json_path).map_err(|e| e.to_string())?,
    )
    .map_err(|e| e.to_string())?;
    tracker.progress(&app, &download_id, 30, Some(100));

    let client_jar = ver_dir.join(format!("{}.jar", mc_version));
    if let Some(url) = ver_meta["downloads"]["client"]["url"].as_str() {
        download_fast(
            &http,
            url,
            &client_jar,
            ver_meta["downloads"]["client"]["sha1"].as_str(),
            ver_meta["downloads"]["client"]["size"].as_u64(),
        )
        .await?;
    }
    tracker.progress(&app, &download_id, 45, Some(100));

    let libs_dir = root.join("libraries");
    let mut jobs: Vec<(String, PathBuf, Option<String>, Option<u64>)> = Vec::new();
    if let Some(libs_arr) = ver_meta["libraries"].as_array() {
        for lib in libs_arr {
            if !lib_allowed_on_os(lib) { continue; }
            if let Some(art) = lib["downloads"]["artifact"].as_object() {
                if let (Some(p), Some(u)) = (
                    art.get("path").and_then(|x| x.as_str()),
                    art.get("url").and_then(|x| x.as_str()),
                ) {
                    jobs.push((
                        u.to_string(),
                        libs_dir.join(p),
                        art.get("sha1").and_then(|x| x.as_str()).map(|s| s.to_string()),
                        art.get("size").and_then(|x| x.as_u64()),
                    ));
                }
            }
        }
    }

    let fabric_id = if mod_loader.eq_ignore_ascii_case("fabric") {
        let (cid, _lv) = install_fabric_profile(mc_root, mc_version, None).await?;
        let f_json_path = root.join("versions").join(&cid).join(format!("{}.json", cid));
        if let Ok(raw) = fs::read_to_string(&f_json_path) {
            if let Ok(f_meta) = serde_json::from_str::<Value>(&raw) {
                if let Some(flibs) = f_meta["libraries"].as_array() {
                    for flib in flibs {
                        if let Some(name) = flib["name"].as_str() {
                            if let Some(rel) = maven_to_path(name) {
                                let base = flib["url"].as_str().unwrap_or("https://maven.fabricmc.net/");
                                let url = format!("{}{}", if base.ends_with('/') { base.to_string() } else { format!("{}/", base) }, rel);
                                jobs.push((url, libs_dir.join(&rel), None, None));
                            }
                        }
                    }
                }
            }
        }
        Some(cid)
    } else {
        None
    };

    let total_libs = jobs.len();
    let done_libs = Arc::new(std::sync::atomic::AtomicUsize::new(0));
    let mut results = futures_util::stream::iter(jobs.into_iter().map(|(u, dst, sha, sz)| {
        let h = http.clone();
        let tr = tracker.clone();
        let a = app.clone();
        let dl_id = download_id.clone();
        let done = done_libs.clone();
        async move {
            download_fast(&h, &u, &dst, sha.as_deref(), sz).await?;
            let cur = done.fetch_add(1, std::sync::atomic::Ordering::Relaxed) + 1;
            if total_libs > 0 && (cur % 6 == 0 || cur == total_libs) {
                let pct = 45 + ((cur * 50) / total_libs) as u64;
                tr.progress(&a, &dl_id, pct.min(95), Some(100));
            }
            Ok::<(), String>(())
        }
    }))
    .buffer_unordered(24);

    while let Some(res) = results.next().await {
        if let Err(e) = res {
            tracker.fail_if_active(&app, &download_id, &e);
            return Err(e);
        }
    }

    tracker.progress(&app, &download_id, 100, Some(100));
    tracker.set_status(&app, &download_id, "completed", None);
    Ok(serde_json::json!({
        "mcVersion": mc_version,
        "javaMajor": java_major,
        "javaPath": java_path,
        "librariesDownloaded": total_libs,
        "fabricId": fabric_id,
    }))
}

/// Fast cache check (metadata size) + SHA-1 verification + 4x retry on transient body/network drops.
async fn download_fast(
    http: &reqwest::Client,
    url: &str,
    dest: &Path,
    expected_sha1: Option<&str>,
    expected_size: Option<u64>,
) -> Result<(), String> {
    if let Ok(meta) = fs::metadata(dest) {
        if meta.len() > 0 {
            if let Some(sz) = expected_size {
                if meta.len() == sz {
                    return Ok(());
                }
            } else {
                return Ok(());
            }
        }
    }
    if let Some(p) = dest.parent() {
        let _ = fs::create_dir_all(p);
    }
    let file_label = dest.file_name().and_then(|s| s.to_str()).unwrap_or(url);
    let mut last_err = String::new();
    for attempt in 0..4u32 {
        let res = async {
            let resp = http
                .get(url)
                .send()
                .await
                .map_err(|e| format!("Network error fetching {}: {}", file_label, e))?;
            if !resp.status().is_success() {
                return Err(format!("HTTP {} downloading {}", resp.status().as_u16(), file_label));
            }
            let bytes = resp
                .bytes()
                .await
                .map_err(|e| format!("Stream interrupted while downloading {} ({}): {}", file_label, url, e))?;
            if let Some(sz) = expected_size {
                if bytes.len() as u64 != sz {
                    return Err(format!("Incomplete download for {} (got {} of {} bytes)", file_label, bytes.len(), sz));
                }
            }
            if let Some(sha) = expected_sha1 {
                let actual = hex::encode(Sha1::digest(&bytes));
                if !actual.eq_ignore_ascii_case(sha) {
                    return Err(format!("SHA-1 mismatch for {}", file_label));
                }
            }
            let tmp = dest.with_extension(format!("tmp.{}", attempt));
            fs::write(&tmp, &bytes).map_err(|e| format!("Write failed for {}: {}", file_label, e))?;
            let _ = fs::remove_file(dest);
            fs::rename(&tmp, dest).map_err(|e| format!("Rename failed for {}: {}", file_label, e))?;
            Ok::<(), String>(())
        }
        .await;
        match res {
            Ok(()) => return Ok(()),
            Err(e) => {
                last_err = e;
                if attempt < 3 {
                    tokio::time::sleep(std::time::Duration::from_millis(600 * (attempt as u64 + 1))).await;
                }
            }
        }
    }
    Err(last_err)
}

fn maven_to_path(name: &str) -> Option<String> {
    let parts: Vec<&str> = name.split(':').collect();
    if parts.len() < 3 { return None; }
    let group = parts[0].replace('.', "/");
    let artifact = parts[1];
    let version = parts[2];
    Some(format!("{}/{}/{}/{}-{}.jar", group, artifact, version, artifact, version))
}

fn lib_allowed_on_os(lib: &Value) -> bool {
    let rules = match lib["rules"].as_array() {
        Some(r) => r,
        None => return true,
    };
    let os_name = if cfg!(windows) { "windows" } else if cfg!(target_os = "macos") { "osx" } else { "linux" };
    let mut allow = false;
    for rule in rules {
        let action = rule["action"].as_str().unwrap_or("allow");
        let matches = rule["os"]["name"].as_str().map(|n| n == os_name).unwrap_or(true);
        if matches { allow = action == "allow"; }
    }
    allow
}

/// Reads the live in-game config/minevex-hud.json (if present) and merges its module positions/scales/toggles
/// back into the profile's hud_layout so launcher restarts/updates never reset in-game HUD edits.
pub fn merge_hud_from_profile_file(profile: &mut ProfileRecord) {
    let hud_file = Path::new(&profile.game_dir).join("config").join("minevex-hud.json");
    let Ok(raw) = fs::read_to_string(&hud_file) else { return; };
    let Ok(disk) = serde_json::from_str::<serde_json::Value>(&raw) else { return; };
    let Some(disk_mods) = disk.get("modules").and_then(|v| v.as_array()) else { return; };
    if disk_mods.is_empty() { return; }
    if let Some(obj) = profile.hud_layout.as_object_mut() {
        if let Some(preset) = disk.get("preset") {
            obj.insert("preset".into(), preset.clone());
        }
        obj.insert("modules".into(), serde_json::Value::Array(disk_mods.clone()));
    }
}

/// Sets `mouseSpeedPct` (clamped 1-300) under "settings" in profile `minevex-hud.json`
/// without disturbing other HUD customization. Safe when the file does not exist.
pub fn apply_mouse_speed_to_hud(profile: &ProfileRecord, pct: i64) {
    let cfg_dir = Path::new(&profile.game_dir).join("config");
    let _ = fs::create_dir_all(&cfg_dir);
    let hud_file = cfg_dir.join("minevex-hud.json");
    let mut root = fs::read_to_string(&hud_file)
        .ok()
        .and_then(|s| serde_json::from_str::<serde_json::Value>(&s).ok())
        .and_then(|v| v.as_object().cloned())
        .unwrap_or_default();
    let mut settings = root
        .get("settings")
        .and_then(|v| v.as_object().cloned())
        .unwrap_or_default();
    settings.insert(
        "mouseSpeedPct".into(),
        serde_json::Value::Number(serde_json::Number::from(pct.clamp(1, 300))),
    );
    root.insert("settings".into(), serde_json::Value::Object(settings));
    if let Ok(out) = serde_json::to_string_pretty(&serde_json::Value::Object(root)) {
        let _ = fs::write(&hud_file, out);
    }
}

/// Writes `fullscreen:<enabled>` into the profile options.txt while preserving every other
/// option. The launcher setting is authoritative, so a stale in-game fullscreen value cannot
/// override the user's Settings choice.
pub fn apply_fullscreen_option(profile: &ProfileRecord, enabled: bool) {
    let path = Path::new(&profile.game_dir).join("options.txt");
    let value = if enabled { "true" } else { "false" };
    let existing = fs::read_to_string(&path).unwrap_or_default();
    let mut found = false;
    let mut lines: Vec<String> = existing
        .lines()
        .map(|line| {
            if line.starts_with("fullscreen:") {
                found = true;
                format!("fullscreen:{}", value)
            } else {
                line.to_string()
            }
        })
        .collect();
    if !found {
        lines.push(format!("fullscreen:{}", value));
    }
    let _ = fs::write(&path, lines.join("\n") + "\n");
}

pub fn ensure_hud_file_exists(profile: &ProfileRecord) -> Result<(), String> {
    let cfg_dir = Path::new(&profile.game_dir).join("config");
    fs::create_dir_all(&cfg_dir).map_err(|e| e.to_string())?;
    let hud_file = cfg_dir.join("minevex-hud.json");
    if !hud_file.exists() {
        let txt = serde_json::to_string_pretty(&profile.hud_layout).map_err(|e| e.to_string())?;
        fs::write(hud_file, txt).map_err(|e| e.to_string())?;
    }
    Ok(())
}

/// Bi-directional safe merge: merges `modules` by id (normalizing legacy `ping` -> `server`)
/// while preserving every existing disk module and all in-game mod fields (`settings`, `toolSettings`, etc.)
/// so launcher restarts/updates never re-enable disabled HUD tools.
pub fn sync_hud_to_profile(profile: &ProfileRecord) -> Result<(), String> {
    let cfg_dir = Path::new(&profile.game_dir).join("config");
    fs::create_dir_all(&cfg_dir).map_err(|e| e.to_string())?;
    let hud_file = cfg_dir.join("minevex-hud.json");
    let mut merged = fs::read_to_string(&hud_file)
        .ok()
        .and_then(|s| serde_json::from_str::<serde_json::Value>(&s).ok())
        .and_then(|v| v.as_object().cloned())
        .unwrap_or_default();
    if let Some(src) = profile.hud_layout.as_object() {
        if let Some(preset) = src.get("preset") {
            merged.insert("preset".into(), preset.clone());
        }
        if let Some(src_mods) = src.get("modules").and_then(|v| v.as_array()) {
            let mut by_id: Vec<(String, serde_json::Value)> = Vec::new();
            let norm = |id: &str| -> String {
                if id == "ping" { "server".to_string() } else { id.to_string() }
            };
            if let Some(disk_mods) = merged.get("modules").and_then(|v| v.as_array()) {
                for dm in disk_mods {
                    if let Some(id) = dm.get("id").and_then(|v| v.as_str()) {
                        let k = norm(id);
                        let mut item = dm.clone();
                        if let Some(obj) = item.as_object_mut() {
                            obj.insert("id".into(), serde_json::Value::String(k.clone()));
                        }
                        if let Some(pos) = by_id.iter().position(|(ek, _)| ek == &k) {
                            by_id[pos].1 = item;
                        } else {
                            by_id.push((k, item));
                        }
                    }
                }
            }
            for sm in src_mods {
                if let Some(id) = sm.get("id").and_then(|v| v.as_str()) {
                    let k = norm(id);
                    let mut item = sm.clone();
                    if let Some(obj) = item.as_object_mut() {
                        obj.insert("id".into(), serde_json::Value::String(k.clone()));
                    }
                    if let Some(pos) = by_id.iter().position(|(ek, _)| ek == &k) {
                        by_id[pos].1 = item;
                    } else {
                        by_id.push((k, item));
                    }
                }
            }
            let merged_arr: Vec<serde_json::Value> = by_id.into_iter().map(|(_, v)| v).collect();
            // Sync PvP & Performance visual flags directly into settings so MinevexClientMod applies them immediately
            let mut settings = merged
                .get("settings")
                .and_then(|v| v.as_object().cloned())
                .unwrap_or_default();
            for item in &merged_arr {
                let Some(id) = item.get("id").and_then(|v| v.as_str()) else { continue; };
                let Some(en) = item.get("enabled").and_then(|v| v.as_bool()) else { continue; };
                let key = match id {
                    "fullbright" => Some("fullbright"),
                    "toggle-sprint" => Some("toggleSprint"),
                    "toggle-sneak" => Some("toggleSneak"),
                    "low-fire" => Some("lowFire"),
                    "low-shield" => Some("lowShield"),
                    "no-hurt-cam" => Some("noHurtCam"),
                    "no-pumpkin" => Some("noPumpkinBlur"),
                    "clean-overlays" => Some("cleanOverlays"),
                    "zoom" => Some("zoom"),
                    "freelook" => Some("freelook"),
                    "reduce-particles" => Some("reduceParticles"),
                    "no-block-particles" => Some("noBlockParticles"),
                    "no-fog" => Some("noFog"),
                    "no-weather" => Some("noWeather"),
                    "no-clouds" => Some("noClouds"),
                    "no-view-bob" => Some("noViewBob"),
                    "auto-memory-trim" => Some("autoMemoryTrim"),
                    "potions" => Some("potions"),
                    "stopwatch" => Some("stopwatch"),
                    "session-stats" => Some("sessionStats"),
                    "crosshair" => Some("showCrosshair"),
                    _ => None,
                };
                if let Some(sk) = key {
                    settings.insert(sk.into(), serde_json::Value::Bool(en));
                }
            }
            merged.insert("settings".into(), serde_json::Value::Object(settings));
            merged.insert("modules".into(), serde_json::Value::Array(merged_arr));
        }
    }
    let txt = serde_json::to_string_pretty(&serde_json::Value::Object(merged)).map_err(|e| e.to_string())?;
    fs::write(hud_file, txt).map_err(|e| e.to_string())?;
    Ok(())
}

/// Persists the selected username and optional uploaded PNG for the in-game Fabric skin loader.
/// The metadata is tagged with the owning account username so the mod only applies the
/// override to that account (switching accounts never inherits another account's skin).
pub fn sync_skin_to_profile(profile: &ProfileRecord, username: &str, skin_name: &str, skin_png: Option<&[u8]>) -> Result<(), String> {
    let cfg_dir = Path::new(&profile.game_dir).join("config");
    fs::create_dir_all(&cfg_dir).map_err(|e| e.to_string())?;

    let skin_file = cfg_dir.join("minevex-custom-skin.png");
    if let Some(bytes) = skin_png {
        const PNG_SIGNATURE: [u8; 8] = [137, 80, 78, 71, 13, 10, 26, 10];
        if bytes.len() < 24 || bytes.len() > 2 * 1024 * 1024 || bytes.get(0..8) != Some(&PNG_SIGNATURE) {
            return Err("Skin must be a valid PNG under 2 MB.".into());
        }
        if bytes.get(12..16) != Some(b"IHDR") {
            return Err("Skin PNG is missing a valid image header.".into());
        }
        let width = u32::from_be_bytes(bytes[16..20].try_into().map_err(|_| "Invalid skin PNG width.")?);
        let height = u32::from_be_bytes(bytes[20..24].try_into().map_err(|_| "Invalid skin PNG height.")?);
        if !(width == 64 || width == 128) || !(height == width || height == width / 2) {
            return Err(format!("Skin PNG must be 64x64, 64x32, 128x128 or 128x64 (received {}x{}).", width, height));
        }
        fs::write(&skin_file, bytes).map_err(|e| format!("Failed saving custom skin PNG: {}", e))?;
    } else {
        let _ = fs::remove_file(&skin_file);
    }

    let hud_file = cfg_dir.join("minevex-hud.json");
    let mut root = fs::read_to_string(&hud_file)
        .ok()
        .and_then(|s| serde_json::from_str::<serde_json::Value>(&s).ok())
        .and_then(|v| v.as_object().cloned())
        .unwrap_or_default();
    let mut settings = root
        .get("settings")
        .and_then(|v| v.as_object().cloned())
        .unwrap_or_default();
    settings.insert("customSkinName".into(), serde_json::Value::String(skin_name.trim().to_string()));
    root.insert("settings".into(), serde_json::Value::Object(settings));
    let txt = serde_json::to_string_pretty(&serde_json::Value::Object(root)).map_err(|e| e.to_string())?;
    fs::write(hud_file, txt).map_err(|e| e.to_string())?;

    let skin_metadata = serde_json::json!({
        "username": username.trim(),
        "skinName": skin_name.trim(),
        "customSkinPath": if skin_png.is_some() { "minevex-custom-skin.png" } else { "" },
    });
    fs::write(cfg_dir.join("minevex-skin.json"), serde_json::to_vec_pretty(&skin_metadata).map_err(|e| e.to_string())?)
        .map_err(|e| format!("Failed saving skin metadata: {}", e))?;
    Ok(())
}

/// Per-account skin slot: uploaded PNG bytes live at
/// <appData>/account-skins/<accountId>.png and the skin-name choice under kv
/// `account_skin_name:<accountId>`. Mirrors the mobile launcher's per-username
/// storage (getCustomSkinFile/getSavedSkinName) so each account keeps its own
/// skin instead of inheriting whoever saved a skin last on this profile.
pub fn account_skin_png_path(account_id: &str) -> PathBuf {
    let safe: String = account_id
        .chars()
        .map(|c| if c.is_ascii_alphanumeric() || c == '-' || c == '_' || c == '.' { c } else { '_' })
        .collect();
    crate::db::app_data_dir().join("account-skins").join(format!("{}.png", safe))
}

pub fn store_account_skin_slot(db: &crate::db::AppDb, account_id: &str, skin_name: &str, skin_png: Option<&[u8]>) {
    let _ = db.set_kv(&format!("account_skin_name:{}", account_id), skin_name.trim());
    let path = account_skin_png_path(account_id);
    match skin_png {
        Some(bytes) => {
            if let Some(parent) = path.parent() {
                let _ = fs::create_dir_all(parent);
            }
            let _ = fs::write(&path, bytes);
        }
        None => {
            let _ = fs::remove_file(&path);
        }
    }
}

pub fn load_account_skin_slot(db: &crate::db::AppDb, account_id: &str) -> (String, Option<Vec<u8>>) {
    let name = db.get_kv(&format!("account_skin_name:{}", account_id)).unwrap_or_default();
    let png = fs::read(account_skin_png_path(account_id)).ok().filter(|b| b.len() > 64);
    (name, png)
}

/// Syncs EVERY account's skin slot into the profile config so the in-game
/// account switcher can show each row's real synced head (same precedence as
/// the launcher Accounts page / SkinViewer: uploaded PNG > skinName > own):
///   config/minevex-skins.json       { "<lower-username>": {"skinName": "...",
///                                     "png": "minevex-skin-cache/<lower>.png"} }
///   config/minevex-skin-cache/<lower>.png  (uploaded PNG bytes, when present)
/// Only accounts WITH an override get an entry; the mod falls back to the
/// active-account meta (minevex-skin.json) and then mc-heads for the rest.
pub fn sync_all_account_skins_to_profile(db: &crate::db::AppDb, profile: &ProfileRecord) {
    let cfg_dir = Path::new(&profile.game_dir).join("config");
    let cache_dir = cfg_dir.join("minevex-skin-cache");
    if fs::create_dir_all(&cache_dir).is_err() {
        return;
    }
    let mut map = serde_json::Map::new();
    for acc in db.list_accounts() {
        let key = acc.username.trim().to_lowercase();
        if key.is_empty() {
            continue;
        }
        let (skin_name, skin_png) = load_account_skin_slot(db, &acc.id);
        let mut entry = serde_json::Map::new();
        if let Some(bytes) = &skin_png {
            if fs::write(cache_dir.join(format!("{}.png", key)), bytes).is_ok() {
                entry.insert("png".into(), serde_json::Value::String(format!("minevex-skin-cache/{}.png", key)));
            }
        }
        if !skin_name.trim().is_empty() {
            entry.insert("skinName".into(), serde_json::Value::String(skin_name.trim().to_string()));
        }
        if !entry.is_empty() {
            map.insert(key, serde_json::Value::Object(entry));
        }
    }
    let _ = fs::write(
        cfg_dir.join("minevex-skins.json"),
        serde_json::to_vec_pretty(&serde_json::Value::Object(map)).unwrap_or_default(),
    );
}

/// Writes config/minevex-saved-accounts.json from the launcher accounts so the
/// in-game account switcher always lists exactly the launcher's accounts
/// (the mod reads this file from the game config dir on every platform).
pub fn write_saved_accounts_fallback(profile: &ProfileRecord, accounts: &[crate::models::AccountRecord]) {
    let cfg_dir = Path::new(&profile.game_dir).join("config");
    if fs::create_dir_all(&cfg_dir).is_err() {
        return;
    }
    let tokens: std::collections::HashMap<String, String> = fs::read_to_string(crate::db::app_data_dir().join("ms_tokens.json"))
        .ok()
        .and_then(|s| serde_json::from_str::<serde_json::Value>(&s).ok())
        .and_then(|v| v.as_object().cloned())
        .map(|obj| {
            obj.into_iter()
                .filter_map(|(k, v)| v.get("mc_access_token").and_then(|t| t.as_str()).map(|t| (k, t.to_string())))
                .collect()
        })
        .unwrap_or_default();
    let arr: Vec<serde_json::Value> = accounts
        .iter()
        .map(|a| {
            let mut o = serde_json::json!({
                "id": a.id,
                "username": a.username,
                "uuid": a.uuid,
                "type": a.account_type,
            });
            if let Some(tok) = tokens.get(&a.id) {
                o["accessToken"] = serde_json::Value::String(tok.clone());
            }
            o
        })
        .collect();
    let root = serde_json::json!({ "accounts": arr });
    let _ = fs::write(
        cfg_dir.join("minevex-saved-accounts.json"),
        serde_json::to_vec_pretty(&root).unwrap_or_default(),
    );
}

/// Launch-time skin sync for the account that is about to launch.
///
/// The previous implementation merely re-stamped the username tag onto the
/// profile's existing skinName/customSkinPath — so launching account B wore
/// account A's uploaded PNG/name override (the reported "white skin shows as
/// the other account's black skin in SP/MP" bug). Instead, the launching
/// account's OWN slot is synced; when it has none, the profile metadata is
/// cleared so the mod falls back to that account's own skin. A one-time
/// migration first seeds the previous owner's slot from the legacy
/// profile-global files before anything is overwritten.
pub fn sync_launching_account_skin(db: &crate::db::AppDb, profile: &ProfileRecord, account: &crate::models::AccountRecord) {
    let cfg_dir = Path::new(&profile.game_dir).join("config");
    let (mut skin_name, mut skin_png) = load_account_skin_slot(db, &account.id);

    if skin_name.trim().is_empty() && skin_png.is_none() {
        if let Ok(raw) = fs::read_to_string(cfg_dir.join("minevex-skin.json")) {
            if let Ok(v) = serde_json::from_str::<serde_json::Value>(&raw) {
                let meta_user = v.get("username").and_then(|x| x.as_str()).unwrap_or("").trim().to_string();
                let meta_name = v.get("skinName").and_then(|x| x.as_str()).unwrap_or("").trim().to_string();
                let custom = v.get("customSkinPath").and_then(|x| x.as_str()).unwrap_or("").trim().to_string();
                let mut meta_png: Option<Vec<u8>> = None;
                if !custom.is_empty() {
                    if let Ok(bytes) = fs::read(cfg_dir.join(&custom)) {
                        if bytes.len() > 64 {
                            meta_png = Some(bytes);
                        }
                    }
                }
                if !meta_user.is_empty() && (!meta_name.is_empty() || meta_png.is_some()) {
                    let owner = db
                        .list_accounts()
                        .into_iter()
                        .find(|a| a.username.eq_ignore_ascii_case(&meta_user));
                    if let Some(owner) = owner {
                        let owner_id = owner.id.clone();
                        store_account_skin_slot(db, &owner_id, &meta_name, meta_png.as_deref());
                        if owner_id == account.id {
                            skin_name = meta_name;
                            skin_png = meta_png;
                        }
                    }
                }
            }
        }
    }

    let _ = sync_skin_to_profile(profile, &account.username, &skin_name, skin_png.as_deref());
    // Also sync every OTHER account's skin slot so the in-game switcher heads
    // match the launcher Accounts page (per-account PNG/name), not just mc-heads.
    sync_all_account_skins_to_profile(db, profile);
}

pub fn apply_options_preset(profile: &ProfileRecord, preset_id: &str) -> Result<usize, String> {
    fs::create_dir_all(&profile.game_dir).map_err(|e| e.to_string())?;
    let opt_path = Path::new(&profile.game_dir).join("options.txt");
    let bak_path = Path::new(&profile.game_dir).join("options.txt.minevex.bak");
    let mut map: HashMap<String, String> = HashMap::new();
    if opt_path.exists() {
        if !bak_path.exists() { let _ = fs::copy(&opt_path, &bak_path); }
        if let Ok(raw) = fs::read_to_string(&opt_path) {
            for line in raw.lines() {
                if let Some((k, v)) = line.split_once(':') {
                    map.insert(k.to_string(), v.to_string());
                }
            }
        }
    }
    let pairs: Vec<(&str, &str)> = match preset_id {
        "low-end" => vec![
            ("renderDistance", "6"),
            ("simulationDistance", "4"),
            ("particles", "2"),
            ("graphicsMode", "0"),
            ("ao", "false"),
            ("entityShadows", "false"),
            ("renderClouds", "\"false\""),
            ("mipmapLevels", "0"),
            ("biomeBlendRadius", "0"),
            ("entityDistanceScaling", "0.5"),
            ("inactivityFpsLimit", "\"minimized\""),
            ("enableVsync", "false"),
            ("maxFps", UNCAPPED_MAX_FPS),
            ("glDebugVerbosity", "0"),
            ("bobView", "false"),
            ("fovEffectScale", "0.0"),
            ("screenEffectScale", "0.3"),
        ],
        "competitive" => vec![
            ("renderDistance", "8"),
            ("simulationDistance", "5"),
            ("particles", "2"),
            ("graphicsMode", "0"),
            ("ao", "false"),
            ("entityShadows", "false"),
            ("renderClouds", "\"false\""),
            ("mipmapLevels", "0"),
            ("biomeBlendRadius", "0"),
            ("entityDistanceScaling", "0.65"),
            ("inactivityFpsLimit", "\"minimized\""),
            ("enableVsync", "false"),
            ("maxFps", UNCAPPED_MAX_FPS),
            ("bobView", "false"),
            ("glDebugVerbosity", "0"),
            ("fovEffectScale", "0.0"),
            ("screenEffectScale", "0.3"),
        ],
        _ => vec![
            ("renderDistance", "10"),
            ("simulationDistance", "6"),
            ("particles", "1"),
            ("graphicsMode", "1"),
            ("ao", "true"),
            ("entityShadows", "false"),
            ("renderClouds", "\"fast\""),
            ("mipmapLevels", "2"),
            ("biomeBlendRadius", "2"),
            ("inactivityFpsLimit", "\"minimized\""),
            ("enableVsync", "false"),
            ("maxFps", UNCAPPED_MAX_FPS),
            ("bobView", "false"),
        ],
    };
    for (k, v) in &pairs {
        map.insert((*k).into(), (*v).into());
    }
    let out: String = map.iter().map(|(k, v)| format!("{}:{}\n", k, v)).collect();
    fs::write(opt_path, out).map_err(|e| e.to_string())?;
    apply_hardware_fps_configs(profile, preset_id);
    Ok(pairs.len())
}

/// Applies real hardware-aware Sodium, Sodium Extra, and ImmediatelyFast configs
/// tuned specifically so low-core CPUs & Intel iGPUs launch at high FPS immediately!
pub fn apply_hardware_fps_configs(profile: &ProfileRecord, preset_id: &str) {
    let cfg_dir = Path::new(&profile.game_dir).join("config");
    let _ = fs::create_dir_all(&cfg_dir);

    let logical_cpus = std::thread::available_parallelism().map(|n| n.get()).unwrap_or(4);
    // One builder starves chunk updates on a 4-core CPU; two leaves the render thread and
    // GC enough room while keeping chunk rebuilds from queuing up during high-FPS movement.
    let chunk_threads = match logical_cpus {
        0..=2 => 1,
        3..=4 => 2,
        _ => (logical_cpus / 3).clamp(2, 6),
    };
    let low_overhead = preset_id == "low-end" || preset_id == "competitive" || logical_cpus <= 4;
    // Keep CPU render-ahead at 1 on low-core/PvP setups for input latency; 2 on larger CPUs.
    let render_ahead = if low_overhead { 1 } else { 2 };

    // 1. ImmediatelyFast: safe HUD/font/buffer batching compatible with Intel HD & AMD iGPUs.
    // Create-only: this file is user-owned after first creation. Rewriting it on
    // every launch silently reset players' in-game settings (reported bug).
    let if_path = cfg_dir.join("immediatelyfast.json");
    if !if_path.exists() {
    let _ = fs::write(
        &if_path,
        r#"{
  "font_atlas_resizing": true,
  "map_atlas_generation": true,
  "hud_batching": true,
  "fast_text_lookup": true,
  "fast_buffer_upload": false,
  "experimental_sign_text_buffering": false
}"#,
    );
    }

    // 2. Sodium Core: bounded chunk threads for low-core CPUs + safe GPU staging for Intel/AMD iGPUs.
    // Existing files are the player's: only repair a missing/invalid thread count.
    let sodium_json = format!(
        r#"{{
  "quality": {{
    "hidden_fluid_culling": true,
    "improved_fluid_shaping": false,
    "use_closest_point_entity_sort": false,
    "pixel_filtering_mode": "NEAREST"
  }},
  "performance": {{
    "chunk_builder_threads": {},
    "animate_only_visible_textures": true,
    "use_entity_culling": true,
    "use_fog_occlusion": false,
    "use_block_face_culling": true,
    "use_no_error_g_l_context": false,
    "quad_splitting_mode": "OFF"
  }},
  "advanced": {{
    "enable_memory_tracing": false,
    "use_advanced_staging_buffers": false,
    "cpu_render_ahead_limit": {}
  }},
  "debug": {{
    "terrain_sorting_enabled": true
  }}
}}"#,
        chunk_threads, render_ahead
    );
    let sodium_path = cfg_dir.join("sodium-options.json");
    if !sodium_path.exists() {
        let _ = fs::write(&sodium_path, sodium_json);
    } else if let Ok(raw) = fs::read_to_string(&sodium_path) {
        // Preserve the player's in-game Sodium settings. Only repair the thread
        // count when it is missing/invalid/out of sane range (1..=8); forcing the
        // computed default over a valid user choice was the settings-reset bug.
        if let Ok(mut root) = serde_json::from_str::<serde_json::Value>(&raw) {
            if !root.is_object() {
                let _ = fs::write(&sodium_path, sodium_json);
            } else {
            let cur = root.pointer("/performance/chunk_builder_threads").and_then(|v| v.as_i64());
            let needs_fix = !matches!(cur, Some(1..=8));
            let unparseable_shape = root.get("performance").map(|p| !p.is_object()).unwrap_or(true);
            if needs_fix || unparseable_shape {
                if root.get("performance").map(|p| !p.is_object()).unwrap_or(true) {
                    root["performance"] = serde_json::json!({});
                }
                root["performance"]["chunk_builder_threads"] = serde_json::json!(chunk_threads);
                if let Ok(out) = serde_json::to_string_pretty(&root) {
                    let _ = fs::write(&sodium_path, out);
                }
            }
            }
        } else {
            // Unparseable existing file: regenerate the tuned template (repair).
            let _ = fs::write(&sodium_path, sodium_json);
        }
    }

    // 3. Sodium Extra: disable heavy per-tick texture atlas uploads & fog/weather on low-end / iGPU
    // Create-only for the same user-settings reason as above.
    let anim = if low_overhead { "false" } else { "true" };
    let particles = if low_overhead { "false" } else { "true" };
    let sx_json = format!(
        r#"{{
  "animation_settings": {{ "animation": {}, "water": {}, "lava": {}, "fire": {}, "portal": {}, "block_animations": false, "sculk_sensor": false }},
  "particle_settings": {{ "particles": {}, "rain_splash": false, "block_break": false, "block_breaking": false }},
  "detail_settings": {{ "sky": true, "sun": true, "moon": true, "stars": false, "rain_snow": false, "biome_colors": true, "sky_colors": true }},
  "render_settings": {{ "fog_distance": 0, "multi_dimension_fog_control": false, "light_updates": true, "item_frame": true, "armor_stand": true, "painting": true, "piston": true, "beacon_beam": true, "limit_beacon_beam_height": true, "enchanting_table_book": false, "item_frame_name_tag": false, "player_name_tag": true }},
  "extra_settings": {{ "overlay_corner": "TOP_LEFT", "text_contrast": "NONE", "show_fps": false, "show_f_p_s_extended": false, "show_coords": false, "reduce_resolution_on_mac": true, "use_adaptive_sync": false, "cloud_height": 192, "toasts": true, "advancement_toast": true, "recipe_toast": false, "system_toast": true, "tutorial_toast": false, "instant_sneak": false, "prevent_shaders": false, "steady_debug_hud": true, "steady_debug_hud_refresh_interval": 1 }}
}}"#,
        anim, anim, anim, anim, anim, particles
    );
    let sx_path = cfg_dir.join("sodium-extra-options.json");
    if !sx_path.exists() {
        let _ = fs::write(&sx_path, sx_json);
    }

    // 4. BadOptimizations: remove legacy incomplete 4-line stub so BadOptimizations 3.x
    //    generates its full valid config (fixes "Config option ignore_mod_incompatibilities not found").
    let badopt_path = cfg_dir.join("badoptimizations.txt");
    if let Ok(raw) = fs::read_to_string(&badopt_path) {
        if raw.len() < 500 && !raw.contains("ignore_mod_incompatibilities") {
            let _ = fs::remove_file(&badopt_path);
        }
    }

    // 5. EntityCulling: aggressive async entity & block-entity raycast culling for 1.21.11 & 26.3
    let ec_path = cfg_dir.join("entityculling.json");
    if !ec_path.exists() {
        let _ = fs::write(
            &ec_path,
            r#"{
  "configVersion": 7,
  "renderNametagsThroughWalls": true,
  "tracingDistance": 128,
  "debugMode": false,
  "sleepDelay": 10,
  "hitboxLimit": 50,
  "skipMarkerArmorStands": true,
  "tickCulling": true,
  "disableF3": false
}"#,
        );
    }

    // 6. MoreCulling: aggressive block-state, leaves, item frame & beacon culling for 1.21.11 & 26.3
    //    NOTE: LeavesCullingMode is a Java enum and MUST be uppercase ("CHECK"), otherwise AutoConfig
    //    leaves it null and Sodium's EnumOption.isValueAllowed crashes with NPE on startup!
    let mc_path = cfg_dir.join("moreculling.toml");
    let fix_moreculling = match fs::read_to_string(&mc_path) {
        Ok(raw) => raw.contains("\"check\""),
        Err(_) => true,
    };
    if fix_moreculling {
        let _ = fs::write(
            &mc_path,
            "version = 1\nenableSodiumMenu = true\ncloudCulling = true\nsignTextCulling = true\nrainCulling = true\nuseBlockStateCulling = true\nuseCustomItemFrameRenderer = true\nitemFrameMapCulling = true\npaintingCulling = true\nleavesCullingMode = \"CHECK\"\nleavesCullingAmount = 2\nendGatewayCulling = true\nbeaconBeamCulling = true\n",
        );
    }

    // 6b. Dynamic FPS config writing REMOVED (crashed launches: shipped builds
    //     differ in frame_rate_target type (number vs object) and PowerState enum
    //     members (no OCCLUDED on 26.3 build), so any launcher-written config
    //     risks a startup Gson crash). Cleanup only: delete config/dynamic_fps.json
    //     when it matches the signature of configs this launcher previously wrote
    //     (every state present with target -1, number or object form) so broken
    //     installs self-heal and the mod regenerates its own defaults. Genuine
    //     user configs are kept. Mirrors mobile MinecraftInstaller cleanup.
    {
        let dyn_path = cfg_dir.join("dynamic_fps.json");
        if let Ok(raw) = fs::read_to_string(&dyn_path) {
            if let Ok(root) = serde_json::from_str::<serde_json::Value>(&raw) {
                let is_unlimited = |v: &serde_json::Value| -> bool {
                    match v {
                        serde_json::Value::Number(n) => n.as_i64() == Some(-1),
                        serde_json::Value::Object(o) => o.get("value").and_then(|x| x.as_i64()) == Some(-1),
                        _ => false,
                    }
                };
                let ours = root.get("states").and_then(|s| s.as_object()).map(|states| {
                    states.len() >= 6
                        && states.values().all(|so| {
                            so.as_object()
                                .and_then(|o| o.get("frame_rate_target"))
                                .map(is_unlimited)
                                .unwrap_or(false)
                        })
                }).unwrap_or(false);
                if ours {
                    let _ = fs::remove_file(&dyn_path);
                }
            }
        }
    }

    // 7. ModMenu: make the "Mods" button clearly visible on both Title Screen & Pause Menu
    //    (ModMenu 21.x on MC 26.3 defaults to a tiny "icon" button).
    let modmenu_path = cfg_dir.join("modmenu.json");
    let rewrite_modmenu = match fs::read_to_string(&modmenu_path) {
        Ok(raw) => raw.contains("\"mods_button_style\": \"icon\""),
        Err(_) => true,
    };
    if rewrite_modmenu {
        let _ = fs::write(
            &modmenu_path,
            r#"{
  "mods_button_style": "classic",
  "game_menu_button_style": "below_bugs",
  "modify_title_screen": true,
  "modify_game_menu": true
}"#,
        );
    }
}

pub fn restore_options(profile: &ProfileRecord) -> bool {
    let opt = Path::new(&profile.game_dir).join("options.txt");
    let bak = Path::new(&profile.game_dir).join("options.txt.minevex.bak");
    if bak.exists() { fs::copy(bak, opt).is_ok() } else { false }
}

/// Projects owned by the built-in optimization pack. Only active jars that
/// clearly belong to one of these projects may be replaced on a pack restore.
const MANAGED_PACK_SLUGS: &[&str] = &["sodium", "sodium-extra", "reeses-sodium-options", "fabric-api"];

/// Return the pack slug an active jar belongs to. Token-prefix matching keeps
/// "sodium-extra-..." out of the "sodium" bucket, and the longest matching slug
/// always wins. The token after the slug must look like a loader or version
/// marker so unrelated user jars are never claimed.
fn managed_slug_for_file(file_name: &str) -> Option<&'static str> {
    if file_name.ends_with(".disabled") { return None; }
    let stem = file_name.strip_suffix(".jar")?.to_lowercase();
    let file_tokens: Vec<&str> = stem
        .split(|c: char| c == '-' || c == '.' || c == '+')
        .filter(|t| !t.is_empty())
        .collect();
    let mut best: Option<&'static str> = None;
    for &slug in MANAGED_PACK_SLUGS {
        let slug_tokens: Vec<&str> = slug.split('-').filter(|t| !t.is_empty()).collect();
        if slug_tokens.len() >= file_tokens.len() { continue; }
        if !slug_tokens.iter().zip(file_tokens.iter()).all(|(s, f)| s == f) { continue; }
        let next = file_tokens[slug_tokens.len()];
        let marker = next.eq_ignore_ascii_case("fabric")
            || next.starts_with("mc")
            || next.chars().next().map(|c| c.is_ascii_digit()).unwrap_or(false);
        if marker && best.map(|b| slug.len() > b.len()).unwrap_or(true) {
            best = Some(slug);
        }
    }
    best
}

/// Retire stale jars for one managed project after a pack restore. The fresh
/// stable exact-MC-version jar must exist and pass SHA-1 verification first;
/// otherwise every existing jar is left untouched.
async fn retire_stale_pack_jar(
    profile: &ProfileRecord,
    mods_dir: &Path,
    slug: &str,
    skipped: &mut Vec<String>,
) {
    let (fresh, sha1) = match mods::resolve_stable_mod_file(profile, slug).await {
        Ok(v) => v,
        Err(e) => {
            skipped.push(format!("Could not resolve stable {} build: {}", slug, e));
            return;
        }
    };
    let verified = fs::read(mods_dir.join(&fresh)).ok().map(|bytes| {
        hex::encode(Sha1::digest(&bytes)).eq_ignore_ascii_case(&sha1)
    }).unwrap_or(false);
    if !verified {
        skipped.push(format!(
            "Stable {} jar '{}' is missing or failed SHA-1 verification; existing jars kept.",
            slug, fresh
        ));
        return;
    }
    let Ok(entries) = fs::read_dir(mods_dir) else { return; };
    for entry in entries.flatten() {
        if !entry.path().is_file() { continue; }
        let name = entry.file_name().to_string_lossy().to_string();
        if !name.ends_with(".jar") || name.eq_ignore_ascii_case(&fresh) { continue; }
        if managed_slug_for_file(&name) != Some(slug) { continue; }
        match fs::remove_file(entry.path()) {
            Ok(_) => skipped.push(format!("Removed outdated {} jar '{}'; using stable '{}'.", slug, name, fresh)),
            Err(e) => skipped.push(format!("Could not remove outdated jar '{}': {}", name, e)),
        }
    }
}

pub async fn deploy_minevex_mod_pack(profile: &ProfileRecord, force: bool) -> (Vec<String>, Vec<String>) {
    let mut installed = Vec::new();
    let mut skipped = Vec::new();
    if profile.mod_loader != "fabric" {
        return (installed, skipped);
    }
    // The optimization pack is downloaded once per profile (v2 upgrades older 1.21.11 profiles
    // to full 26.3 optimization parity: Sodium + Lithium + FerriteCore + ImmediatelyFast +
    // EntityCulling + MoreCulling + Krypton + BadOptimizations + DynamicFPS + ThreadTweak).
    let marker = Path::new(&profile.game_dir).join(".minevex-pack-v3");
    let pack_already_installed = marker.exists() && !force;
    let mods_dir = Path::new(&profile.game_dir).join("mods");
    let _ = fs::create_dir_all(&mods_dir);

    // Deploy built-in MINEVEX Client Core mod for supported Fabric versions (26.3 & 1.21.11)
    if let Some(fname) = deploy_minevex_core_mod(profile) {
        installed.push(fname);
    }

    let logical_cpus = std::thread::available_parallelism().map(|n| n.get()).unwrap_or(4);

    // Complete crash-free max-FPS optimization + ModMenu suite (verified compatible on Modrinth for 1.21.11 & 26.3)
    let mut slugs: Vec<String> = vec![
        "fabric-api".into(),
        "cloth-config".into(),
        "modmenu".into(),
        "sodium".into(),
        "sodium-extra".into(),
        "reeses-sodium-options".into(),
        "lithium".into(),
        "ferrite-core".into(),
        "immediatelyfast".into(),
        "entityculling".into(),
        "moreculling".into(),
        "krypton".into(),
        "badoptimizations".into(),
        "dynamic-fps".into(),
        "threadtweak".into(),
    ];
    // C2ME rewrites chunk generation and costs CPU/memory; it hurt more than it helped in
    // singleplayer on low-end profiles. Keep it out unless the profile is explicitly balanced
    // or competitive and the machine has enough cores.
    let low_overhead = profile.optimization_preset == "low-end"
        || profile.optimization_preset.is_empty()
        || logical_cpus <= 4;
    if !low_overhead && logical_cpus >= 6 {
        slugs.push("c2me-fabric".into());
    }

    apply_hardware_fps_configs(profile, &profile.optimization_preset);

    let slugs = if pack_already_installed { Vec::new() } else { slugs };
    let results: Vec<(String, Result<(Vec<String>, Vec<String>), String>)> = stream::iter(slugs.into_iter().map(|slug| {
        let p_c = profile.clone();
        let s_c = slug.clone();
        async move { (s_c, mods::install_modrinth(&p_c, &slug, "mod").await) }
    }))
    .buffer_unordered(6)
    .collect()
    .await;

    for (slug, r) in results {
        if let Ok((ins, sk)) = r {
            installed.extend(ins);
            skipped.extend(sk);
        }
        if MANAGED_PACK_SLUGS.contains(&slug.as_str()) {
            retire_stale_pack_jar(profile, &mods_dir, &slug, &mut skipped).await;
        }
    }
    if !pack_already_installed && (!installed.is_empty() || !skipped.is_empty()) {
        let _ = fs::write(&marker, "v3");
    }
    (installed, skipped)
}

/// Real native Rust Minecraft Java launcher with 48x concurrent downloads,
/// instant cached-file verification, optimized G1GC startup flags, and auto-installed Fabric optimization mods.
pub async fn launch_minecraft(
    app: AppHandle,
    state: Arc<LauncherState>,
    mc_root: String,
    profile: ProfileRecord,
    account: AccountRecord,
    server_address: Option<String>,
) -> Result<(), String> {
    // A new launch clears any stop request left over from the previous run.
    state.stop_requested.store(false, Ordering::SeqCst);
    state.push_log(&app, &format!("[SIGNAL] launch start profile={} mc={} loader={} preset={} ram={}MB server={}", profile.name, profile.mc_version, profile.mod_loader, profile.optimization_preset, profile.ram_mb, server_address.as_deref().unwrap_or("-")));
    let root = PathBuf::from(&mc_root);
    let game_dir = PathBuf::from(&profile.game_dir);
    fs::create_dir_all(&root).map_err(|e| e.to_string())?;
    fs::create_dir_all(&game_dir).map_err(|e| e.to_string())?;
    // Preserve any in-game HUD Editor & Settings changes across restarts!
    ensure_hud_file_exists(&profile)?;
    // Client Settings: Mouse Speed (1-100%) scales mouse sensitivity for this launch.
    let mouse_speed_pct: i64 = app
        .state::<AppDb>()
        .get_kv("mouse_speed_pct")
        .and_then(|v| v.parse::<i64>().ok())
        .unwrap_or(100)
        .clamp(1, 300);
    apply_mouse_speed_to_hud(&profile, mouse_speed_pct);
    // Client Settings: Enable Full Screen, default ON. OFF launches Minecraft windowed.
    let game_fullscreen = app.state::<AppDb>().get_settings().game_fullscreen;
    apply_fullscreen_option(&profile, game_fullscreen);

    // Always enforce hardware-tuned FPS configs & clean startup options on launch
    // (fixes existing profiles stuck with mipmapLevels:4, renderClouds:true, or C2ME render-thread starvation!)
    if !game_dir.join("options.txt").exists() {
        let _ = apply_options_preset(&profile, &profile.optimization_preset);
    } else {
        // Patch critical FPS killer keys cleanly without overwriting user keybinds/sensitivity.
        // VSync stays off, the idle limiter stays minimized and the frame cap is raised to the
        // vanilla maximum (260) on every profile, not just the performance ones, so an old
        // options.txt left at maxFps:60 cannot survive.
        let opt_path = game_dir.join("options.txt");
        if let Ok(raw) = fs::read_to_string(&opt_path) {
            let mut map: HashMap<String, String> = HashMap::new();
            for line in raw.lines() {
                if let Some((k, v)) = line.split_once(':') {
                    map.insert(k.to_string(), v.to_string());
                }
            }
            map.insert("inactivityFpsLimit".into(), "\"minimized\"".into());
            map.insert("enableVsync".into(), "false".into());
            map.insert("maxFps".into(), UNCAPPED_MAX_FPS.into());
            if profile.optimization_preset == "low-end" || profile.optimization_preset == "competitive" {
                map.insert("mipmapLevels".into(), "0".into());
                map.insert("renderClouds".into(), "\"false\"".into());
                map.insert("biomeBlendRadius".into(), "0".into());
                map.insert("entityShadows".into(), "false".into());
                map.insert("ao".into(), "false".into());
                map.insert("glDebugVerbosity".into(), "0".into());
                map.insert("bobView".into(), "false".into());
                map.insert("fovEffectScale".into(), "0.0".into());
                map.insert("screenEffectScale".into(), "0.3".into());
            }
            let out: String = map.iter().map(|(k, v)| format!("{}:{}\n", k, v)).collect();
            let _ = fs::write(&opt_path, out);
        }
        apply_hardware_fps_configs(&profile, &profile.optimization_preset);
    }

    state.set_status(&app, LaunchStatus {
        state: "preparing".into(),
        profile_id: Some(profile.id.clone()),
        message: format!("Preparing Minecraft {} ({})...", profile.mc_version, profile.mod_loader),
        progress: 5,
        pid: None,
        started_at: None,
        exit_code: None,
        server_address: server_address.clone(),
    });

    // 1. Java runtime. Pick the release required by this Minecraft version, installing it
    //    automatically via Rust when the machine has nothing compatible (or if profile.java_path
    //    points to an older Java release such as Java 21 while launching MC 26.3).
    let needed_java = required_java_for_mc(&profile.mc_version);
    let valid_profile_java = if let Some(ref jp) = profile.java_path {
        let jp_clone = jp.clone();
        let probed = tokio::task::spawn_blocking(move || probe_java(&jp_clone, false))
            .await
            .ok()
            .flatten();
        match probed {
            Some(info) if info.major >= needed_java => Some(info.path),
            Some(info) => {
                state.push_log(
                    &app,
                    &format!(
                        "Selected Java {} is too old for Minecraft {} (requires Java {}). Switching/installing Java {} automatically...",
                        info.major, profile.mc_version, needed_java, needed_java
                    ),
                );
                None
            }
            None => None,
        }
    } else {
        None
    };

    let java_exe = if let Some(path) = valid_profile_java {
        path
    } else {
        let runtimes = tokio::task::spawn_blocking(detect_java_runtimes)
            .await
            .map_err(|e| e.to_string())?;
        let compatible = runtimes
            .iter()
            .find(|j| j.major == needed_java)
            .or_else(|| runtimes.iter().find(|j| j.major > needed_java))
            .map(|j| j.path.clone());
        match compatible {
            Some(path) => path,
            None => {
                state.set_status(&app, LaunchStatus {
                    state: "downloading".into(),
                    profile_id: Some(profile.id.clone()),
                    message: format!("Auto-downloading Java {} runtime (Rust FastDL)...", needed_java),
                    progress: 8,
                    pid: None,
                    started_at: None,
                    exit_code: None,
                    server_address: server_address.clone(),
                });
                state.push_log(
                    &app,
                    &format!("No Java {} runtime found. Auto-downloading and installing via Rust...", needed_java),
                );
                let tracker = app.state::<Arc<DownloadTracker>>().inner().clone();
                let installed = install_java(app.clone(), tracker, needed_java).await?;
                state.push_log(&app, &format!("Installed Java {} automatically.", needed_java));
                installed
            }
        }
    };

    // 2. Mojang version JSON
    let http = build_fast_client();
    let ver_dir = root.join("versions").join(&profile.mc_version);
    let ver_json_path = ver_dir.join(format!("{}.json", profile.mc_version));
    if !ver_json_path.exists() {
        let manifest: Value = http.get(MOJANG_MANIFEST).send().await.map_err(|e| e.to_string())?.json().await.map_err(|e| e.to_string())?;
        let entry = manifest["versions"].as_array()
            .and_then(|arr| arr.iter().find(|v| v["id"].as_str() == Some(&profile.mc_version)))
            .ok_or(format!("Minecraft version {} not found in Mojang manifest.", profile.mc_version))?;
        let url = entry["url"].as_str().ok_or("Missing version metadata URL")?;
        download_fast(&http, url, &ver_json_path, entry["sha1"].as_str(), None).await?;
    }
    let ver_meta: Value = serde_json::from_str(&fs::read_to_string(&ver_json_path).map_err(|e| e.to_string())?).map_err(|e| e.to_string())?;

    // 3. Client JAR
    state.set_status(&app, LaunchStatus {
        state: "downloading".into(), profile_id: Some(profile.id.clone()),
        message: format!("Checking Minecraft {} client...", profile.mc_version),
        progress: 12, pid: None, started_at: None, exit_code: None, server_address: server_address.clone(),
    });
    let client_jar = ver_dir.join(format!("{}.jar", profile.mc_version));
    if let Some(url) = ver_meta["downloads"]["client"]["url"].as_str() {
        download_fast(
            &http,
            url,
            &client_jar,
            ver_meta["downloads"]["client"]["sha1"].as_str(),
            ver_meta["downloads"]["client"]["size"].as_u64(),
        ).await?;
    }

    // 3b. Ensure default Minevex optimization mod pack is installed once for Fabric profiles
    //     (covers auto-provisioned profiles like "Minevex 26.3" that never went through profiles_create).
    if profile.mod_loader.eq_ignore_ascii_case("fabric")
        && !Path::new(&profile.game_dir).join(".minevex-pack-v3").exists()
    {
        state.set_status(&app, LaunchStatus {
            state: "downloading".into(), profile_id: Some(profile.id.clone()),
            message: format!("Installing Minevex {} optimization mods...", profile.mc_version),
            progress: 16, pid: None, started_at: None, exit_code: None, server_address: server_address.clone(),
        });
        let (pack_ins, pack_skip) = deploy_minevex_mod_pack(&profile, false).await;
        if !pack_ins.is_empty() {
            state.push_log(
                &app,
                &format!("[Minevex] Installed {} default {} optimization mod(s): {}", pack_ins.len(), profile.mc_version, pack_ins.join(", ")),
            );
        }
        for s in pack_skip {
            state.push_log(&app, &format!("[Minevex] Pack note: {}", s));
        }
    }

    // 3c. Always deploy/refresh the built-in Minevex Client Core mod (26.3 / 1.21.11 / 1.21.4)
    //     on every Fabric launch (unless the user explicitly disabled it), plus one-time FPS & ModMenu
    //     config upgrade for existing 1.21.11 and 26.3 Fabric profiles.
    if profile.mod_loader.eq_ignore_ascii_case("fabric") {
        if let Some(core_name) = deploy_minevex_core_mod(&profile) {
            state.push_log(&app, &format!("[Minevex] Ready built-in core mod: {}", core_name));
        }
        let fps_v3_marker = Path::new(&profile.game_dir).join(".minevex-fps-v3");
        if !fps_v3_marker.exists() {
            apply_hardware_fps_configs(&profile, &profile.optimization_preset);
            let _ = fs::write(&fps_v3_marker, "v3");
        }
    }

    // 4. Libraries & Classpath (24x concurrent downloads, deduplicated by Maven group:artifact!)
    let libs_dir = root.join("libraries");
    let natives_dir = ver_dir.join("natives");
    fs::create_dir_all(&natives_dir).map_err(|e| e.to_string())?;
    let mut cp_map: HashMap<String, String> = HashMap::new();
    let mut cp_order: Vec<String> = Vec::new();
    let mut lib_jobs: Vec<(String, PathBuf, Option<String>, Option<u64>)> = Vec::new();

    let mut register_cp = |key: String, path_str: String| {
        if !cp_map.contains_key(&key) {
            cp_order.push(key.clone());
        }
        cp_map.insert(key, path_str);
    };

    if let Some(libs_arr) = ver_meta["libraries"].as_array() {
        for lib in libs_arr {
            if !lib_allowed_on_os(lib) { continue; }
            if let Some(art) = lib["downloads"]["artifact"].as_object() {
                if let (Some(p), Some(u)) = (art.get("path").and_then(|x| x.as_str()), art.get("url").and_then(|x| x.as_str())) {
                    let dest = libs_dir.join(p);
                    let key = lib["name"]
                        .as_str()
                        .map(|n| {
                            let parts: Vec<&str> = n.split(':').collect();
                            if parts.len() >= 4 {
                                format!("{}:{}:{}", parts[0], parts[1], parts[3])
                            } else if parts.len() >= 2 {
                                format!("{}:{}", parts[0], parts[1])
                            } else {
                                p.to_string()
                            }
                        })
                        .unwrap_or_else(|| p.to_string());
                    register_cp(key, dest.to_string_lossy().to_string());
                    let expected_sz = art.get("size").and_then(|x| x.as_u64());
                    let cached = fs::metadata(&dest).map(|m| expected_sz.map(|s| m.len() == s).unwrap_or(m.len() > 0)).unwrap_or(false);
                    if !cached {
                        lib_jobs.push((u.to_string(), dest, art.get("sha1").and_then(|x| x.as_str()).map(|s| s.to_string()), expected_sz));
                    }
                }
            }
        }
    }

    if !lib_jobs.is_empty() {
        let total = lib_jobs.len();
        let done = Arc::new(AtomicUsize::new(0));
        state.set_status(&app, LaunchStatus {
            state: "downloading".into(), profile_id: Some(profile.id.clone()),
            message: format!("Downloading {} libraries in parallel...", total),
            progress: 22, pid: None, started_at: None, exit_code: None, server_address: server_address.clone(),
        });
        let http_ref = &http;
        let results: Vec<Result<(), String>> = stream::iter(lib_jobs.into_iter().map(|(u, dest, sha, sz)| {
            let done_c = done.clone();
            let app_c = app.clone();
            let st_c = state.clone();
            let pid_c = profile.id.clone();
            let srv_c = server_address.clone();
            async move {
                let res = download_fast(http_ref, &u, &dest, sha.as_deref(), sz).await;
                let cur = done_c.fetch_add(1, Ordering::Relaxed) + 1;
                if cur % 4 == 0 || cur == total {
                    let pct = 22 + ((cur * 26) / total.max(1)) as u8;
                    st_c.set_status(&app_c, LaunchStatus {
                        state: "downloading".into(), profile_id: Some(pid_c),
                        message: format!("Downloading libraries ({}/{})...", cur, total),
                        progress: pct, pid: None, started_at: None, exit_code: None, server_address: srv_c,
                    });
                }
                res
            }
        }))
        .buffer_unordered(24)
        .collect()
        .await;
        for r in results { r?; }
    }

    // 5. Optional Fabric Loader libraries (overrides Mojang ASM/etc. cleanly) + Auto-install Core Optimization Mods
    let mut main_class = ver_meta["mainClass"].as_str().unwrap_or("net.minecraft.client.main.Main").to_string();
    if profile.mod_loader == "fabric" {
        let (custom_id, _) = install_fabric_profile(&mc_root, &profile.mc_version, profile.loader_version.clone()).await?;
        let fab_json_path = root.join("versions").join(&custom_id).join(format!("{}.json", custom_id));
        if let Ok(raw) = fs::read_to_string(fab_json_path) {
            if let Ok(fab) = serde_json::from_str::<Value>(&raw) {
                if let Some(mc) = fab["mainClass"].as_str() { main_class = mc.to_string(); }
                let mut fab_jobs: Vec<(String, PathBuf)> = Vec::new();
                if let Some(flibs) = fab["libraries"].as_array() {
                    for fl in flibs {
                        if let Some(name) = fl["name"].as_str() {
                            if let Some(rel) = maven_to_path(name) {
                                let base = fl["url"].as_str().unwrap_or("https://maven.fabricmc.net/");
                                let url = format!("{}/{}", base.trim_end_matches('/'), rel);
                                let dest = libs_dir.join(&rel);
                                let parts: Vec<&str> = name.split(':').collect();
                                let key = if parts.len() >= 4 {
                                    format!("{}:{}:{}", parts[0], parts[1], parts[3])
                                } else if parts.len() >= 2 {
                                    format!("{}:{}", parts[0], parts[1])
                                } else {
                                    rel.clone()
                                };
                                register_cp(key, dest.to_string_lossy().to_string());
                                if !dest.exists() {
                                    fab_jobs.push((url, dest));
                                }
                            }
                        }
                    }
                }
                if !fab_jobs.is_empty() {
                    let http_ref = &http;
                    let res: Vec<Result<(), String>> = stream::iter(fab_jobs.into_iter().map(|(u, d)| async move {
                        download_fast(http_ref, &u, &d, None, None).await
                    }))
                    .buffer_unordered(16)
                    .collect()
                    .await;
                    for r in res { r?; }
                }
            }
        }

        // Auto-deploy built-in Minevex Client Core (1.21.4 & 1.21.11) + ModMenu + full optimization stack
        let mods_dir = game_dir.join("mods");
        let _ = fs::create_dir_all(&mods_dir);
        if let Some(fname) = deploy_minevex_core_mod(&profile) {
            state.push_log(&app, &format!("Deployed {} (Custom Minevex loading screen + Right-Shift HUD).", fname));
        }

        // Optimization mods are downloaded once when the profile is created. Anything the
        // player removes afterwards stays removed; it can be added back from the Mods tab.
    }
    let mut cp_entries: Vec<String> = cp_order.into_iter().filter_map(|k| cp_map.remove(&k)).collect();
    cp_entries.push(client_jar.to_string_lossy().to_string());

    // 6. Asset Index & Assets (48x concurrent downloads, instant cache skip!)
    let assets_dir = root.join("assets");
    let asset_index_id = ver_meta["assetIndex"]["id"].as_str().unwrap_or("legacy").to_string();
    if let Some(ai_url) = ver_meta["assetIndex"]["url"].as_str() {
        let ai_path = assets_dir.join("indexes").join(format!("{}.json", asset_index_id));
        download_fast(
            &http,
            ai_url,
            &ai_path,
            ver_meta["assetIndex"]["sha1"].as_str(),
            ver_meta["assetIndex"]["size"].as_u64(),
        ).await?;
        if let Ok(raw) = fs::read_to_string(&ai_path) {
            if let Ok(ai) = serde_json::from_str::<Value>(&raw) {
                if let Some(objs) = ai["objects"].as_object() {
                    let mut missing_assets: Vec<(String, PathBuf, String, Option<u64>)> = Vec::new();
                    for (_k, obj) in objs.iter() {
                        if let Some(hash) = obj["hash"].as_str() {
                            if hash.len() >= 2 {
                                let obj_path = assets_dir.join("objects").join(&hash[0..2]).join(hash);
                                let expected_sz = obj["size"].as_u64();
                                let ok = fs::metadata(&obj_path)
                                    .map(|m| expected_sz.map(|s| m.len() == s).unwrap_or(m.len() > 0))
                                    .unwrap_or(false);
                                if !ok {
                                    let u = format!("https://resources.download.minecraft.net/{}/{}", &hash[0..2], hash);
                                    missing_assets.push((u, obj_path, hash.to_string(), expected_sz));
                                }
                            }
                        }
                    }

                    if !missing_assets.is_empty() {
                        let total = missing_assets.len();
                        let done = Arc::new(AtomicUsize::new(0));
                        state.set_status(&app, LaunchStatus {
                            state: "downloading".into(), profile_id: Some(profile.id.clone()),
                            message: format!("Downloading {} assets (48x parallel)...", total),
                            progress: 60, pid: None, started_at: None, exit_code: None, server_address: server_address.clone(),
                        });
                        let http_ref = &http;
                        let _ = stream::iter(missing_assets.into_iter().map(|(u, dest, sha, sz)| {
                            let done_c = done.clone();
                            let app_c = app.clone();
                            let st_c = state.clone();
                            let pid_c = profile.id.clone();
                            let srv_c = server_address.clone();
                            async move {
                                let _ = download_fast(http_ref, &u, &dest, Some(&sha), sz).await;
                                let cur = done_c.fetch_add(1, Ordering::Relaxed) + 1;
                                if cur % 40 == 0 || cur == total {
                                    let pct = 60 + ((cur * 34) / total.max(1)) as u8;
                                    st_c.set_status(&app_c, LaunchStatus {
                                        state: "downloading".into(), profile_id: Some(pid_c),
                                        message: format!("Downloading assets ({}/{})...", cur, total),
                                        progress: pct, pid: None, started_at: None, exit_code: None, server_address: srv_c,
                                    });
                                }
                            }
                        }))
                        .buffer_unordered(48)
                        .collect::<Vec<_>>()
                        .await;
                    }
                }
            }
        }
    }

    // 7. Auth token (Microsoft OAuth, Ely.by, or local offline token "0")
    let (access_token, user_type) = if account.account_type == "microsoft" {
        let db = app.state::<AppDb>();
        let token = valid_mc_access_token(&account.id, &db).await?;
        state.push_log(&app, "[Minevex] Microsoft session verified for online play.");
        (token, "msa")
    } else if account.account_type == "elyby" {
        let token = crate::auth::load_ms_tokens(&account.id)
            .map(|t| t.mc_access_token)
            .filter(|t| !t.is_empty())
            .unwrap_or_else(|| "0".to_string());
        state.push_log(&app, "[Minevex] Ely.by session ready.");
        (token, "mojang")
    } else {
        ("0".to_string(), "legacy")
    };

    // 8. Spawn Java Process with Hardware-Adaptive Cross-Device Optimization Startup Flags
    let mut sys = System::new();
    sys.refresh_memory();
    let max_sys_mb = ((sys.total_memory() / (1024 * 1024)) as u32).max(2048);
    let reserved_mb = 1536u32.max(max_sys_mb / 4);
    let max_heap_mb = max_sys_mb.saturating_sub(reserved_mb).max(1024).min(max_sys_mb);
    let ram = profile.ram_mb.clamp(1024, max_heap_mb);
    let cpu_threads = std::thread::available_parallelism().map(|n| n.get()).unwrap_or(4);
    let java_major = probe_java(&java_exe, false).map(|j| j.major).unwrap_or(21);

    let sep = if cfg!(windows) { ";" } else { ":" };
    let classpath = cp_entries.join(sep);
    let mut cmd = Command::new(&java_exe);

    // Vulkan (Zink) renderer: route LWJGL/GL through Mesa's Zink driver so the game
    // renders through Vulkan. Only the Vulkan profile gets this variable; all other
    // renderers keep the existing hardware/software OpenGL behavior below.
    let renderer = profile.renderer.as_deref().unwrap_or("auto");
    if renderer.eq_ignore_ascii_case("vulkan") {
        cmd.env("MESA_LOADER_DRIVER_OVERRIDE", "zink");
        state.push_log(
            &app,
            "[Minevex] Vulkan (Zink) renderer requested; falling back to software OpenGL if the Zink driver is unavailable.",
        );
    }

    let init_heap = if max_sys_mb <= 8600 { 256 } else { 512.min(ram / 2) };
    let region_size = if ram >= 6144 { "16M" } else { "8M" };
    let new_size_pct = if ram >= 4096 { "30" } else { "20" };
    let (parallel_gc, conc_gc) = if cpu_threads <= 4 {
        (2, 1)
    } else if cpu_threads <= 8 {
        (4, 2)
    } else {
        (6, 2)
    };

    // Normalize flag key so user-supplied flags override defaults without JVM duplicate-option conflicts
    let flag_key = |tok: &str| -> String {
        let low = tok.to_lowercase();
        if let Some(rest) = low.strip_prefix("-xx:+").or_else(|| low.strip_prefix("-xx:-")) {
            return format!("xx:{}", rest);
        }
        if let Some(rest) = low.strip_prefix("-xx:") {
            return format!("xx:{}", rest.split('=').next().unwrap_or(rest));
        }
        if let Some(rest) = low.strip_prefix("-d") {
            return format!("d:{}", rest.split('=').next().unwrap_or(rest));
        }
        if low.starts_with("-xmx") { return "xmx".into(); }
        if low.starts_with("-xms") { return "xms".into(); }
        low
    };

    let mut flag_order: Vec<String> = Vec::new();
    let mut flag_map: HashMap<String, String> = HashMap::new();
    let mut push_flag = |f: String| {
        let k = flag_key(&f);
        if !flag_map.contains_key(&k) {
            flag_order.push(k.clone());
        }
        flag_map.insert(k, f);
    };

    push_flag(format!("-Xmx{}M", ram));
    push_flag(format!("-Xms{}M", init_heap));
    // Universal G1GC low-pause, zero-stutter startup optimization (supported on Java 8, 17, 21)
    // Relaxed G1GC baseline. The previous 25ms pause target plus tiny survivor ratio and
    // periodic uncommit kept waking the JVM on low-end machines, which showed up as stutter.
    push_flag("-XX:+UseG1GC".into());
    push_flag("-XX:+ParallelRefProcEnabled".into());
    push_flag("-XX:MaxGCPauseMillis=60".into());
    push_flag("-XX:+UnlockExperimentalVMOptions".into());
    push_flag("-XX:+DisableExplicitGC".into());
    push_flag(format!("-XX:G1NewSizePercent={}", new_size_pct));
    push_flag("-XX:G1MaxNewSizePercent=40".into());
    push_flag(format!("-XX:G1HeapRegionSize={}", region_size));
    push_flag("-XX:G1ReservePercent=15".into());
    push_flag("-XX:InitiatingHeapOccupancyPercent=30".into());
    push_flag("-XX:G1MixedGCCountTarget=4".into());
    push_flag("-XX:G1HeapWastePercent=5".into());
    push_flag("-XX:SurvivorRatio=32".into());
    push_flag("-XX:MaxTenuringThreshold=1".into());
    push_flag("-XX:+PerfDisableSharedMem".into());
    push_flag("-XX:ReservedCodeCacheSize=256M".into());
    push_flag(format!("-XX:ParallelGCThreads={}", parallel_gc));
    push_flag(format!("-XX:ConcGCThreads={}", conc_gc));
    if ram <= 30000 {
        push_flag("-XX:+UseCompressedOops".into());
    }
    if java_major >= 25 {
        push_flag("-XX:+UseCompactObjectHeaders".into());
    }
    push_flag("-Djava.net.preferIPv4Stack=true".into());
    push_flag("-Djava.net.preferIPv6Addresses=false".into());
    push_flag("-Dsun.net.inetaddr.ttl=60".into());
    push_flag("-Dsun.net.inetaddr.negative.ttl=5".into());
    push_flag("-Dio.netty.resolver.dns.queryTimeoutMillis=1800".into());
    push_flag("-Dcom.sun.jndi.dns.timeout.initial=800".into());
    push_flag("-Dcom.sun.jndi.dns.timeout.retries=2".into());
    // Only forbid software OpenGL when a real GPU is present. On RDP/VM/basic-display
    // machines this flag prevents LWJGL from creating any display at all.
    if has_hardware_gpu() {
        push_flag("-Dorg.lwjgl.opengl.Display.allowSoftwareOpenGL=false".into());
    } else {
        state.push_log(&app, "[Minevex] No hardware GPU detected; allowing software OpenGL fallback.");
    }

    // Merge user-configured profile JVM args cleanly (skipping unsafe agents & Java 12+ flags on Java 8)
    for tok in profile.jvm_args.split_whitespace() {
        let low = tok.to_lowercase();
        if !tok.starts_with('-') || low.starts_with("-javaagent") || low.starts_with("-xmx") || low.starts_with("-xms") {
            continue;
        }
        if java_major < 12 && (low.contains("g1periodicgc") || low.contains("usezgc") || low.contains("zgenerational")) {
            continue;
        }
        if java_major < 21 && low.contains("zgenerational") {
            continue;
        }
        // Periodic concurrent GC wakes the JVM even while the game is idle in a world.
        if low.contains("g1periodicgc") {
            continue;
        }
        // String deduplication adds G1GC pause overhead and can trigger native access violations
        // (0xc0000005 in jvm.dll) under heavy chunk/string churn on both Java 21 (1.21.11) and Java 25 (26.3).
        if low.contains("usestringdeduplication") {
            continue;
        }
        push_flag(tok.to_string());
    }

    // If user explicitly selected ZGC on Java 17/21, drop G1-specific flags so JVM boots cleanly
    let uses_zgc = flag_map.values().any(|v| v.to_lowercase().contains("usezgc"));
    for k in &flag_order {
        if let Some(val) = flag_map.get(k) {
            let low = val.to_lowercase();
            if uses_zgc && (low.contains("useg1gc") || low.contains("g1") || low.contains("initiatingheapoccupancy")) {
                continue;
            }
            cmd.arg(val);
        }
    }

    let loader_label = crate::discord_rpc::format_loader_label(&profile.mod_loader);
    let mut rpc_app_id = app
        .try_state::<Arc<crate::discord_rpc::DiscordRpcManager>>()
        .map(|m| m.app_id())
        .unwrap_or_default();
    if rpc_app_id.is_empty() {
        if let Some(fetched) = crate::discord_rpc::fetch_remote_app_id().await {
            if let Some(rpc) = app.try_state::<Arc<crate::discord_rpc::DiscordRpcManager>>() {
                rpc.set_app_id(fetched.clone());
            }
            if let Some(db) = app.try_state::<crate::db::AppDb>() {
                let _ = db.set_kv("discord_rpc_app_id", &fetched);
            }
            rpc_app_id = fetched;
        }
    }
    let has_minevex_mod = profile.mod_loader.eq_ignore_ascii_case("fabric")
        && matches!(profile.mc_version.trim(), "1.21.11" | "26.3" | "1.21.1")
        && std::fs::read_dir(game_dir.join("mods"))
            .ok()
            .map(|rd| {
                rd.flatten().any(|e| {
                    let n = e.file_name().to_string_lossy().to_lowercase();
                    n.starts_with("minevex-client-mod-") && n.ends_with(".jar")
                })
            })
            .unwrap_or(false);

    let natives_lwjgl = natives_dir.join("lwjgl");
    let natives_jna = natives_dir.join("jna");
    let natives_netty = natives_dir.join("netty");
    let crash_dir = game_dir.join("crash-reports");
    let _ = fs::create_dir_all(&natives_lwjgl);
    let _ = fs::create_dir_all(&natives_jna);
    let _ = fs::create_dir_all(&natives_netty);
    let _ = fs::create_dir_all(&crash_dir);

    #[cfg(windows)]
    cmd.arg("-XX:HeapDumpPath=MojangTricksIntelDriversForPerformance_javaw.exe_minecraft.exe.heapdump");
    cmd.arg(format!("-XX:ErrorFile={}", crash_dir.join("hs_err_pid%p.log").to_string_lossy()));

    if java_major >= 21 {
        cmd.arg("-XX:StackShadowPages=32");
    }
    if java_major >= 25 || required_java_for_mc(&profile.mc_version) >= 25 {
        cmd.arg("--enable-native-access=ALL-UNNAMED")
            .arg("--add-exports=java.base/jdk.internal.misc=ALL-UNNAMED");
    }
    cmd.arg(format!("-Djava.library.path={}", natives_dir.to_string_lossy()))
        .arg("-Xss4M")
        .arg("-XX:MaxDirectMemorySize=1G")
        .arg("-Dio.netty.maxDirectMemory=0")
        .arg("-Dorg.lwjgl.system.stackSize=512")
        .arg(format!("-Djna.tmpdir={}", natives_jna.to_string_lossy()))
        .arg(format!("-Dorg.lwjgl.system.SharedLibraryExtractPath={}", natives_lwjgl.to_string_lossy()))
        .arg(format!("-Dio.netty.native.workdir={}", natives_netty.to_string_lossy()))
        .arg("-Dminecraft.launcher.brand=Minevex-Client")
        .arg("-Dminecraft.launcher.version=1.0.73")
        .arg(format!("-Dminevex.profile.name={}", profile.name.trim()))
        .arg(format!("-Dminevex.profile.version={}", profile.mc_version.trim()))
        .arg(format!("-Dminevex.profile.loader={}", loader_label));
    if !rpc_app_id.is_empty() {
        cmd.arg(format!("-Dminevex.discord.app_id={}", rpc_app_id));
    }

    state.push_log(
        &app,
        &format!(
            "Startup Optimization: Java {} | {} CPU threads | {}MB max ({}MB init) | {} mode",
            java_major,
            cpu_threads,
            ram,
            init_heap,
            if uses_zgc { "Generational ZGC" } else { "Tuned G1GC" }
        ),
    );

    #[cfg(windows)]
    cmd.creation_flags(ABOVE_NORMAL_PRIORITY_CLASS | CREATE_NO_WINDOW);

    cmd.arg("-cp").arg(classpath)
        .arg(&main_class)
        .arg("--username").arg(&account.username)
        .arg("--version").arg(&profile.mc_version)
        .arg("--gameDir").arg(&game_dir)
        .arg("--assetsDir").arg(&assets_dir)
        .arg("--assetIndex").arg(&asset_index_id)
        .arg("--uuid").arg(account.uuid.replace('-', ""))
        .arg("--accessToken").arg(access_token)
        .arg("--userType").arg(user_type)
        .arg("--width").arg(profile.resolution_width.to_string())
        .arg("--height").arg(profile.resolution_height.to_string());

    if game_fullscreen { cmd.arg("--fullscreen"); }
    if let Some(ref addr) = server_address {
        if !addr.trim().is_empty() {
            cmd.arg("--quickPlayMultiplayer").arg(addr.trim());
        }
    }

    let launch_started = SystemTime::now();
    cmd.current_dir(&game_dir).stdout(Stdio::piped()).stderr(Stdio::piped());
    let mut child = cmd.spawn().map_err(|e| format!("Failed to start Java: {}", e))?;
    let pid = child.id();
    let stdout = child.stdout.take();
    let stderr = child.stderr.take();
    *state.child.lock().unwrap() = Some(child);

    if let Some(rpc) = app.try_state::<Arc<crate::discord_rpc::DiscordRpcManager>>() {
        if has_minevex_mod {
            rpc.pause_for_in_game_mod();
        } else {
            rpc.set_playing_profile(
                &profile.name,
                &profile.mc_version,
                &profile.mod_loader,
                server_address.as_deref(),
            );
        }
    }

    state.set_status(&app, LaunchStatus {
        state: "running".into(),
        profile_id: Some(profile.id.clone()),
        message: format!("Running Minecraft {} (PID {})", profile.mc_version, pid),
        progress: 100,
        pid: Some(pid),
        started_at: Some(Utc::now().timestamp_millis()),
        exit_code: None,
        server_address,
    });
    state.push_log(&app, &format!("Launched Minecraft {} as {} (PID {}) [{}MB RAM]", profile.mc_version, account.username, pid, ram));

    // Windows-only: when Auto-Close Launcher on Start is enabled, exit the launcher cleanly
    // after Minecraft has spawned so 100% of WebView2 RAM & CPU is freed for Minecraft FPS.
    #[cfg(windows)]
    {
        if app.try_state::<crate::db::AppDb>()
            .map(|db| db.get_settings().close_launcher_on_start)
            .unwrap_or(false)
        {
            state.push_log(
                &app,
                "[Minevex] Auto-closing launcher after Minecraft started to free maximum RAM & CPU.",
            );
            let app_exit = app.clone();
            std::thread::spawn(move || {
                std::thread::sleep(std::time::Duration::from_millis(600));
                app_exit.exit(0);
            });
        }
    }

    // Stream logs & monitor exit on background thread. Keep the reader handles so the
    // monitor can drain both pipes before it publishes the terminal status event.
    let stdout_reader = stdout.map(|out| {
        let app_log = app.clone();
        let st_log = state.clone();
        std::thread::spawn(move || {
            for line in BufReader::new(out).lines().flatten() {
                st_log.push_log(&app_log, &line);
            }
        })
    });
    let stderr_reader = stderr.map(|err| {
        let app_log = app.clone();
        let st_log = state.clone();
        std::thread::spawn(move || {
            for line in BufReader::new(err).lines().flatten() {
                st_log.push_log(&app_log, &line);
            }
        })
    });
    let app_wait = app.clone();
    let st_wait = state.clone();
    let game_dir_wait = game_dir.clone();
    std::thread::spawn(move || {
        // None means there is no child to report an exit status for. Fabricating -1 here
        // used to surface a false crash, so it is handled separately below.
        let exit_status = loop {
            std::thread::sleep(std::time::Duration::from_millis(600));
            let mut guard = st_wait.child.lock().unwrap();
            if let Some(ref mut ch) = *guard {
                if let Ok(Some(status)) = ch.try_wait() {
                    let result = minecraft_exit_code(&status);
                    *guard = None;
                    drop(guard);
                    break Some(result);
                }
            } else {
                drop(guard);
                break None;
            }
        };
        let stop_requested = st_wait.stop_requested.load(Ordering::SeqCst);

        // Join only the log readers, never the child again. Their pipes close when the
        // process exits, so this flushes all output without risking a child-lock deadlock.
        if let Some(handle) = stdout_reader {
            let _ = handle.join();
        }
        if let Some(handle) = stderr_reader {
            let _ = handle.join();
        }

        if let Some(rpc) = app_wait.try_state::<Arc<crate::discord_rpc::DiscordRpcManager>>() {
            rpc.set_launcher_idle();
        }

        match exit_status {
            Some((code, _)) if stop_requested => {
                // The user asked for this exit (TerminateProcess reports code 1 on Windows).
                // Do not inject a crash report or publish a "crashed" status for it.
                st_wait.push_log(&app_wait, "[Minevex] Minecraft was stopped by the user.");
                st_wait.set_status(&app_wait, LaunchStatus {
                    state: "stopped".into(),
                    profile_id: None,
                    message: "Minecraft was stopped.".into(),
                    progress: 0,
                    pid: None,
                    started_at: None,
                    exit_code: Some(code),
                    server_address: None,
                });
            }
            Some((code, signal)) => {
                if code != 0 {
                    push_latest_crash_report(&app_wait, &st_wait, &game_dir_wait, launch_started);
                }

                let message = if code == 0 {
                    "Minecraft closed cleanly.".into()
                } else if let Some(sig) = signal {
                    format!("Minecraft was terminated by signal {} (exit code {}).", sig, code)
                } else {
                    format!("Minecraft exited with code {}.", code)
                };
                st_wait.set_status(&app_wait, LaunchStatus {
                    state: if code == 0 { "exited".into() } else { "crashed".into() },
                    profile_id: None,
                    message,
                    progress: 0,
                    pid: None,
                    started_at: None,
                    exit_code: Some(code),
                    server_address: None,
                });
            }
            None => {
                st_wait.push_log(&app_wait, "[Minevex] Minecraft child process was already closed; no exit status to report.");
                st_wait.set_status(&app_wait, LaunchStatus {
                    state: if stop_requested { "stopped" } else { "exited" }.into(),
                    profile_id: None,
                    message: if stop_requested {
                        "Minecraft was stopped.".into()
                    } else {
                        "Minecraft process was already closed.".into()
                    },
                    progress: 0,
                    pid: None,
                    started_at: None,
                    exit_code: None,
                    server_address: None,
                });
            }
        }
    });

    Ok(())
}
