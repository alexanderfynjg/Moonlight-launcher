use std::collections::HashMap;
use std::fs::{self, File};
use std::io::Write;
use std::path::{Path, PathBuf};
use std::sync::{Arc, Mutex};
use std::thread;
use std::time::Duration;
use chrono::Utc;
use serde::{Deserialize, Serialize};
use serde_json::json;
use sysinfo::System;

use crate::models::{AccountRecord, LauncherSettings, ProfileRecord};

/// Java 8 safe, low-latency G1GC baseline. G1 region and young-generation sizing are
/// intentionally left out so minecraft.rs can compute them from the actual heap and CPU
/// count instead of every profile overriding those hardware-adaptive defaults.
pub const DEFAULT_OPTIMIZED_JVM_ARGS: &str = "-XX:+UseG1GC -XX:+ParallelRefProcEnabled -XX:MaxGCPauseMillis=60 -XX:+UnlockExperimentalVMOptions -XX:+DisableExplicitGC -XX:+PerfDisableSharedMem -XX:InitiatingHeapOccupancyPercent=30 -Djava.net.preferIPv4Stack=true";

/// Keys owned by the old Aikar-style client flag string. When migrating a legacy profile
/// these are replaced by DEFAULT_OPTIMIZED_JVM_ARGS; unrelated user flags are preserved.
const LEGACY_JVM_ARG_KEYS: &[&str] = &[
    "xx:useg1gc",
    "xx:parallelrefproccenabled",
    "xx:maxgcpausemillis",
    "xx:unlockexperimentalvmoptions",
    "xx:disableexplicitgc",
    "xx:perfdisablesharedmem",
    "xx:usestringdeduplication",
    "xx:g1newsizepercent",
    "xx:g1maxnewsizepercent",
    "xx:g1heapregionsize",
    "xx:g1reservepercent",
    "xx:g1heapwastepercent",
    "xx:g1mixedgccounttarget",
    "xx:initiatingheapoccupancypercent",
    "xx:g1mixedgclivethresholdpercent",
    "xx:g1rsetupdatingpausetimepercent",
    "xx:survivorratio",
    "xx:maxtenuringthreshold",
    "xx:minheapfreeratio",
    "xx:maxheapfreeratio",
    "xx:g1periodicgcinterval",
    "xx:g1periodicgcinvokesconcurrent",
    "d:java.net.preferipv4stack",
];

fn jvm_arg_key(tok: &str) -> String {
    let low = tok.to_ascii_lowercase();
    if let Some(rest) = low.strip_prefix("-xx:+").or_else(|| low.strip_prefix("-xx:-")) {
        return format!("xx:{}", rest.split('=').next().unwrap_or(rest));
    }
    if let Some(rest) = low.strip_prefix("-xx:") {
        return format!("xx:{}", rest.split('=').next().unwrap_or(rest));
    }
    if let Some(rest) = low.strip_prefix("-d") {
        return format!("d:{}", rest.split('=').next().unwrap_or(rest));
    }
    low
}

fn is_legacy_jvm_args(args: &str) -> bool {
    let low = args.to_ascii_lowercase();
    ["maxgcpausemillis=25", "survivorratio=32", "maxtenuringthreshold=1", "g1periodicgc", "g1newsizepercent=20"]
        .iter()
        .any(|marker| low.contains(marker))
}

/// Returns a refreshed string only for profiles still carrying the legacy flag set.
/// Extra flags the user added themselves are kept unless they duplicate a legacy/default key.
fn refresh_legacy_jvm_args(args: &str) -> Option<String> {
    if !is_legacy_jvm_args(args) {
        return None;
    }
    let default_keys: Vec<String> = DEFAULT_OPTIMIZED_JVM_ARGS.split_whitespace().map(jvm_arg_key).collect();
    let mut refreshed = DEFAULT_OPTIMIZED_JVM_ARGS.to_string();
    for tok in args.split_whitespace() {
        let key = jvm_arg_key(tok);
        if LEGACY_JVM_ARG_KEYS.contains(&key.as_str()) || default_keys.contains(&key) {
            continue;
        }
        refreshed.push(' ');
        refreshed.push_str(tok);
    }
    Some(refreshed)
}

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
struct StoreData {
    #[serde(default)]
    accounts: Vec<AccountRecord>,
    #[serde(default)]
    profiles: Vec<ProfileRecord>,
    #[serde(default)]
    kv: HashMap<String, String>,
}

/// Reads a UTF-8 file with brief retry backoff to survive transient Windows Defender or
/// concurrent-process sharing locks instead of treating a lock as missing/corrupt data.
fn read_string_with_retry(path: &Path) -> Option<String> {
    for attempt in 0..6 {
        match fs::read_to_string(path) {
            Ok(s) if !s.trim().is_empty() => return Some(s),
            Ok(_) => {
                // Empty file may be mid-truncation; wait briefly before giving up.
                if attempt < 5 {
                    thread::sleep(Duration::from_millis(40));
                }
            }
            Err(e) if e.kind() == std::io::ErrorKind::NotFound => return None,
            Err(_) => {
                if attempt < 5 {
                    thread::sleep(Duration::from_millis(40));
                }
            }
        }
    }
    None
}

/// Lenient per-record JSON recovery so a single malformed account or profile field can never
/// wipe every other account, profile, and setting in minevex-client-db.json.
fn recover_store_lenient(raw: &str) -> Option<StoreData> {
    let val: serde_json::Value = serde_json::from_str(raw).ok()?;
    let obj = val.as_object()?;
    let mut out = StoreData::default();
    if let Some(arr) = obj.get("accounts").and_then(|v| v.as_array()) {
        for item in arr {
            if let Ok(acc) = serde_json::from_value::<AccountRecord>(item.clone()) {
                if !acc.id.trim().is_empty() && !acc.username.trim().is_empty() {
                    out.accounts.push(acc);
                }
            }
        }
    }
    if let Some(arr) = obj.get("profiles").and_then(|v| v.as_array()) {
        for item in arr {
            if let Ok(pr) = serde_json::from_value::<ProfileRecord>(item.clone()) {
                if !pr.id.trim().is_empty() && !pr.game_dir.trim().is_empty() {
                    out.profiles.push(pr);
                }
            }
        }
    }
    if let Some(kv_obj) = obj.get("kv").and_then(|v| v.as_object()) {
        for (k, v) in kv_obj {
            if let Some(s) = v.as_str() {
                out.kv.insert(k.clone(), s.to_string());
            }
        }
    }
    if out.accounts.is_empty() && out.profiles.is_empty() && out.kv.is_empty() {
        None
    } else {
        Some(out)
    }
}

/// Crash-safe atomic JSON write with fsync, Windows rename retry backoff, and rolling .bak snapshot.
pub fn atomic_write_json_with_backup(path: &Path, json: &str) -> Result<(), String> {
    if !json.trim_start().starts_with('{') {
        return Err("Refusing to persist malformed JSON payload".into());
    }
    if let Some(parent) = path.parent() {
        let _ = fs::create_dir_all(parent);
    }

    let pid = std::process::id();
    let file_name = path
        .file_name()
        .and_then(|n| n.to_str())
        .unwrap_or("minevex-client-db.json");

    // 1. Preserve the current valid primary file into a rolling .bak before touching primary.
    let bak = path.with_file_name(format!("{}.bak", file_name));
    if let Some(prev) = read_string_with_retry(path) {
        if prev.trim_start().starts_with('{') && serde_json::from_str::<serde_json::Value>(&prev).is_ok() {
            let bak_tmp = path.with_file_name(format!("{}.bak.tmp.{}", file_name, pid));
            if let Ok(mut bf) = File::create(&bak_tmp) {
                if bf.write_all(prev.as_bytes()).is_ok() && bf.sync_all().is_ok() {
                    drop(bf);
                    for _ in 0..4 {
                        if fs::rename(&bak_tmp, &bak).is_ok() {
                            break;
                        }
                        thread::sleep(Duration::from_millis(20));
                    }
                }
                let _ = fs::remove_file(&bak_tmp);
            }
        }
    }

    // 2. Write and fsync the new payload to a PID-scoped temp file.
    let tmp = path.with_file_name(format!("{}.tmp.{}", file_name, pid));
    {
        let mut f = File::create(&tmp).map_err(|e| e.to_string())?;
        f.write_all(json.as_bytes()).map_err(|e| e.to_string())?;
        f.sync_all().map_err(|e| e.to_string())?;
    }

    // 3. Atomically replace primary with retry backoff (handles transient Windows AV / sharing locks).
    let mut replaced = false;
    for attempt in 0..8 {
        if fs::rename(&tmp, path).is_ok() {
            replaced = true;
            break;
        }
        if attempt < 7 {
            thread::sleep(Duration::from_millis(35));
        }
    }
    if !replaced {
        // Last resort if Windows keeps refusing rename; .bak already holds the last-known-good copy.
        fs::copy(&tmp, path).map_err(|e| e.to_string())?;
    }
    let _ = fs::remove_file(&tmp);
    Ok(())
}

fn norm_dir_key(p: &str) -> String {
    p.trim().replace('/', "\\").trim_end_matches('\\').to_ascii_lowercase()
}

/// Infers a supported Minecraft version (26.3, 1.21.11, 1.21.1) from a profile folder's name or mods/.
fn infer_supported_mc_from_profile_dir(dir: &Path) -> Option<(&'static str, &'static str)> {
    let folder_low = dir
        .file_name()
        .and_then(|n| n.to_str())
        .unwrap_or("")
        .to_ascii_lowercase();
    let mods_dir = dir.join("mods");
    let mut jar_names: Vec<String> = Vec::new();
    if let Ok(rd) = fs::read_dir(&mods_dir) {
        for e in rd.flatten() {
            let n = e.file_name().to_string_lossy().to_ascii_lowercase();
            if n.ends_with(".jar") || n.ends_with(".jar.disabled") {
                jar_names.push(n);
            }
        }
    }
    if jar_names.is_empty() {
        return None;
    }
    let has_any = |needle: &str| jar_names.iter().any(|j| j.contains(needle));
    let mc_ver = if has_any("26.3") || folder_low.contains("26-3") || folder_low.contains("26.3") {
        "26.3"
    } else if has_any("1.21.11") || folder_low.contains("1-21-11") || folder_low.contains("1.21.11") {
        "1.21.11"
    } else if has_any("1.21.1") && !has_any("1.21.10") && !has_any("1.21.11") {
        "1.21.1"
    } else {
        return None;
    };
    let loader = if has_any("fabric") || has_any("sodium") || has_any("lithium") {
        "fabric"
    } else {
        "vanilla"
    };
    Some((mc_ver, loader))
}

#[derive(Clone)]
pub struct AppDb {
    path: PathBuf,
    data: Arc<Mutex<StoreData>>,
}

pub fn app_data_dir() -> PathBuf {
    let base = dirs::data_dir().unwrap_or_else(|| PathBuf::from("."));
    let dir = base.join("minevex-client");
    let _ = fs::create_dir_all(&dir);
    dir
}

pub fn default_mc_root() -> String {
    let base = dirs::data_dir().unwrap_or_else(|| PathBuf::from("."));
    base.join(".minevex-client").to_string_lossy().to_string()
}

pub fn default_hud_json() -> serde_json::Value {
    json!({
        "preset": "clean",
        "modules": [
            { "id": "fps", "label": "FPS Counter", "category": "hud", "enabled": false, "x": 2, "y": 3, "scale": 1.0, "opacity": 0.85, "color": "#F8FAFC", "bgColor": "#0B1020" },
            { "id": "cps", "label": "CPS Counter", "category": "hud", "enabled": false, "x": 2, "y": 10, "scale": 1.0, "opacity": 0.85, "color": "#F8FAFC", "bgColor": "#0B1020" },
            { "id": "keystrokes", "label": "Keystrokes", "category": "hud", "enabled": false, "x": 84, "y": 3, "scale": 1.0, "opacity": 0.82, "color": "#8B5CF6", "bgColor": "#0B1020" },
            { "id": "server", "label": "Server & Ping", "category": "hud", "enabled": false, "x": 2, "y": 17, "scale": 0.95, "opacity": 0.85, "color": "#FFFFFF", "bgColor": "#0B1020" },
            { "id": "coords", "label": "Coordinates", "category": "hud", "enabled": false, "x": 2, "y": 24, "scale": 0.95, "opacity": 0.82, "color": "#F8FAFC", "bgColor": "#0B1020" },
            { "id": "armor", "label": "Armor & Durability", "category": "hud", "enabled": false, "x": 84, "y": 74, "scale": 1.0, "opacity": 0.85, "color": "#F8FAFC", "bgColor": "#0B1020" },
            { "id": "inventory", "label": "Inventory Viewer", "category": "hud", "enabled": false, "x": 2, "y": 52, "scale": 1.0, "opacity": 0.88, "color": "#A855F7", "bgColor": "#0B1020" },
            { "id": "potions", "label": "Potion Status", "category": "hud", "enabled": false, "x": 2, "y": 42, "scale": 0.95, "opacity": 0.82, "color": "#A855F7", "bgColor": "#0B1020" },
            { "id": "health-indicator", "label": "Health Indicator", "category": "hud", "enabled": false, "x": 38, "y": 74, "scale": 1.0, "opacity": 0.85, "color": "#34D399", "bgColor": "#0B1020" },
            { "id": "crosshair", "label": "Custom Crosshair", "category": "hud", "enabled": false, "x": 50, "y": 50, "scale": 1.0, "opacity": 1.0, "color": "#FFFFFF", "bgColor": "transparent" },
            { "id": "toggle-sprint", "label": "Toggle Sprint", "category": "visual", "enabled": false, "x": 2, "y": 92, "scale": 0.9, "opacity": 0.85, "color": "#22C55E", "bgColor": "#0B1020" },
            { "id": "fullbright", "label": "Fullbright", "category": "visual", "enabled": false, "x": 0, "y": 0, "scale": 1.0, "opacity": 1.0, "color": "#F8FAFC", "bgColor": "transparent" },
            { "id": "zoom", "label": "Opti-Zoom (C Key)", "category": "visual", "enabled": false, "x": 0, "y": 0, "scale": 1.0, "opacity": 1.0, "color": "#38BDF8", "bgColor": "transparent" }
        ]
    })
}

impl AppDb {
    pub fn open() -> Result<Self, String> {
        let path = app_data_dir().join("minevex-client-db.json");
        let bak_path = app_data_dir().join("minevex-client-db.json.bak");
        let primary_exists = path.exists();
        let primary_raw = read_string_with_retry(&path);

        let (data, recovered_from_corrupt) = match primary_raw.as_deref() {
            Some(raw) => match serde_json::from_str::<StoreData>(raw) {
                Ok(parsed) => (parsed, false),
                Err(_) => {
                    // Never silently wipe: preserve the unreadable file, then prefer .bak or lenient recovery.
                    let stamp = Utc::now().timestamp();
                    let corrupt_copy = app_data_dir().join(format!("minevex-client-db.json.corrupt.{}", stamp));
                    let _ = fs::copy(&path, &corrupt_copy);

                    if let Some(bak_raw) = read_string_with_retry(&bak_path) {
                        if let Ok(bak_parsed) = serde_json::from_str::<StoreData>(&bak_raw) {
                            (bak_parsed, true)
                        } else if let Some(lenient) = recover_store_lenient(raw).or_else(|| recover_store_lenient(&bak_raw)) {
                            (lenient, true)
                        } else {
                            (StoreData::default(), true)
                        }
                    } else if let Some(lenient) = recover_store_lenient(raw) {
                        (lenient, true)
                    } else {
                        (StoreData::default(), true)
                    }
                }
            },
            None => {
                // Primary was missing or 0-byte (e.g. crash during old non-atomic copy): try .bak first!
                if let Some(bak_raw) = read_string_with_retry(&bak_path) {
                    if let Ok(bak_parsed) = serde_json::from_str::<StoreData>(&bak_raw) {
                        (bak_parsed, true)
                    } else if let Some(lenient) = recover_store_lenient(&bak_raw) {
                        (lenient, true)
                    } else {
                        (StoreData::default(), primary_exists)
                    }
                } else {
                    (StoreData::default(), false)
                }
            }
        };

        let db = Self {
            path,
            data: Arc::new(Mutex::new(data)),
        };
        db.seed_defaults()?;
        if recovered_from_corrupt {
            let d = db.data.lock().unwrap();
            let _ = db.flush(&d);
        }
        Ok(db)
    }

    pub fn clear_all_data(&self, delete_game_files: bool) -> Result<(), String> {
        let mc_root = self.get_settings().minecraft_root_dir;
        {
            let mut d = self.data.lock().unwrap();
            *d = StoreData::default();
        }
        let _ = fs::remove_file(&self.path);
        if delete_game_files && !mc_root.trim().is_empty() {
            let root_path = PathBuf::from(&mc_root);
            let default_root = PathBuf::from(default_mc_root());
            // Safety guard: only recursively delete the Minevex root directory itself
            let safe_target = root_path == default_root
                || root_path
                    .file_name()
                    .and_then(|n| n.to_str())
                    .map(|n| n.to_ascii_lowercase().contains("minevex"))
                    .unwrap_or(false);
            if safe_target && root_path.exists() {
                let _ = fs::remove_dir_all(&root_path);
            }
        }
        self.seed_defaults()?;
        Ok(())
    }

    fn flush(&self, data: &StoreData) -> Result<(), String> {
        let json = serde_json::to_string_pretty(data).map_err(|e| e.to_string())?;
        atomic_write_json_with_backup(&self.path, &json)
    }

    fn seed_defaults(&self) -> Result<(), String> {
        let mut d = self.data.lock().unwrap();
        let mut changed = false;
        if d.profiles.is_empty() {
            let mut sys = System::new();
            sys.refresh_memory();
            let total_mb = (sys.total_memory() / (1024 * 1024)) as u32;
            let rec_ram = if total_mb <= 8600 {
                2048
            } else {
                ((total_mb as f32 * 0.25) as u32 / 256 * 256).clamp(2048, 4096)
            };
            let root = PathBuf::from(default_mc_root());
            let now = Utc::now().to_rfc3339();
            let hud = default_hud_json();

            let defs = vec![
                ("prof-pvp", "Minevex PvP", "pvp", "1.21.11", "fabric", rec_ram, "competitive", "pvp", None),
                ("prof-pvp-26-3", "Minevex 26.3", "pvp", "26.3", "fabric", rec_ram, "competitive", "pvp-26-3", None),
                ("prof-pvp-1-21-1", "Minevex 1.21.1", "pvp", "1.21.1", "fabric", rec_ram, "competitive", "pvp-1-21-1", None),
                ("prof-vanilla", "Clean Vanilla", "vanilla", "1.21.11", "vanilla", 2048, "balanced", "vanilla", None),
            ];
            for (id, name, kind, ver, loader, ram, opt, folder, renderer) in defs {
                d.profiles.push(ProfileRecord {
                    id: id.into(),
                    name: name.into(),
                    kind: kind.into(),
                    mc_version: ver.into(),
                    mod_loader: loader.into(),
                    loader_version: None,
                    ram_mb: ram,
                    java_path: None,
                    jvm_args: DEFAULT_OPTIMIZED_JVM_ARGS.into(),
                    optimization_preset: opt.into(),
                    renderer: renderer.map(|r: &str| r.to_string()),
                    hud_layout: hud.clone(),
                    game_dir: root.join("profiles").join(folder).to_string_lossy().to_string(),
                    resolution_width: 1280,
                    resolution_height: 720,
                    fullscreen: false,
                    last_played_at: None,
                    play_time_seconds: 0,
                    created_at: now.clone(),
                });
            }
            d.kv.insert("active_profile_id".into(), "prof-pvp".into());
            changed = true;
        }
        // Upgrade existing profiles: bare flags and the old 25ms/SurvivorRatio/periodic-GC
        // set both keep waking the JVM and show up as 60 FPS stutter in crash reports.
        for p in &mut d.profiles {
            let trimmed = p.jvm_args.trim();
            if trimmed.is_empty() || trimmed.eq_ignore_ascii_case("-XX:+UseG1GC") {
                p.jvm_args = DEFAULT_OPTIMIZED_JVM_ARGS.into();
                changed = true;
            } else if let Some(refreshed) = refresh_legacy_jvm_args(trimmed) {
                p.jvm_args = refreshed;
                changed = true;
            }
        }
        // Remove old built-in legacy default profiles (<1.21.11) on update, keep user custom profiles intact
        // (they remain visible but disabled/dimmed in the UI), and guarantee 1.21.11 & 26.3 profiles exist.
        let is_supported_mc = |v: &str| v == "1.21.11" || v == "26.3" || v == "1.21.1";
        let before_len = d.profiles.len();
        d.profiles.retain(|p| {
            let is_legacy_default = matches!(p.id.as_str(), "prof-perf" | "prof-survival" | "prof-vulkan");
            !(is_legacy_default && !is_supported_mc(&p.mc_version))
        });
        if d.profiles.len() != before_len {
            changed = true;
        }
        for p in &mut d.profiles {
            if matches!(p.id.as_str(), "prof-pvp" | "prof-vanilla") && p.mc_version != "1.21.11" {
                p.mc_version = "1.21.11".into();
                changed = true;
            }
        }
        if !d.profiles.iter().any(|p| p.mc_version == "1.21.11") {
            let root = PathBuf::from(default_mc_root());
            d.profiles.insert(0, ProfileRecord {
                id: "prof-pvp".into(),
                name: "Minevex PvP".into(),
                kind: "pvp".into(),
                mc_version: "1.21.11".into(),
                mod_loader: "fabric".into(),
                loader_version: None,
                ram_mb: 3072,
                java_path: None,
                jvm_args: DEFAULT_OPTIMIZED_JVM_ARGS.into(),
                optimization_preset: "competitive".into(),
                renderer: None,
                hud_layout: default_hud_json(),
                game_dir: root.join("profiles").join("pvp").to_string_lossy().to_string(),
                resolution_width: 1280,
                resolution_height: 720,
                fullscreen: false,
                last_played_at: None,
                play_time_seconds: 0,
                created_at: Utc::now().to_rfc3339(),
            });
            changed = true;
        }
        // Auto-provision an optimized MC 26.3 Fabric profile for existing installations
        if !d.profiles.iter().any(|p| p.mc_version == "26.3") && !d.kv.contains_key("seeded_26_3") {
            let root = PathBuf::from(default_mc_root());
            let pos = if d.profiles.is_empty() { 0 } else { 1 };
            d.profiles.insert(pos, ProfileRecord {
                id: "prof-pvp-26-3".into(),
                name: "Minevex 26.3".into(),
                kind: "pvp".into(),
                mc_version: "26.3".into(),
                mod_loader: "fabric".into(),
                loader_version: None,
                ram_mb: 3072,
                java_path: None,
                jvm_args: DEFAULT_OPTIMIZED_JVM_ARGS.into(),
                optimization_preset: "competitive".into(),
                renderer: None,
                hud_layout: default_hud_json(),
                game_dir: root.join("profiles").join("pvp-26-3").to_string_lossy().to_string(),
                resolution_width: 1280,
                resolution_height: 720,
                fullscreen: false,
                last_played_at: None,
                play_time_seconds: 0,
                created_at: Utc::now().to_rfc3339(),
            });
            d.kv.insert("seeded_26_3".into(), "1".into());
            changed = true;
        }
        // Auto-provision an optimized MC 1.21.1 Fabric profile for existing installations
        if !d.profiles.iter().any(|p| p.mc_version == "1.21.1") && !d.kv.contains_key("seeded_1_21_1") {
            let root = PathBuf::from(default_mc_root());
            let pos = std::cmp::min(2, d.profiles.len());
            d.profiles.insert(pos, ProfileRecord {
                id: "prof-pvp-1-21-1".into(),
                name: "Minevex 1.21.1".into(),
                kind: "pvp".into(),
                mc_version: "1.21.1".into(),
                mod_loader: "fabric".into(),
                loader_version: None,
                ram_mb: 3072,
                java_path: None,
                jvm_args: DEFAULT_OPTIMIZED_JVM_ARGS.into(),
                optimization_preset: "competitive".into(),
                renderer: None,
                hud_layout: default_hud_json(),
                game_dir: root.join("profiles").join("pvp-1-21-1").to_string_lossy().to_string(),
                resolution_width: 1280,
                resolution_height: 720,
                fullscreen: false,
                last_played_at: None,
                play_time_seconds: 0,
                created_at: Utc::now().to_rfc3339(),
            });
            d.kv.insert("seeded_1_21_1".into(), "1".into());
            changed = true;
        }
        // Auto-recover any existing supported profile folders on disk (with installed mods)
        // that are not registered in minevex-client-db.json and were not explicitly deleted.
        let mc_root_dir = d
            .kv
            .get("settings")
            .and_then(|s| serde_json::from_str::<LauncherSettings>(s).ok())
            .map(|s| s.minecraft_root_dir)
            .filter(|s| !s.trim().is_empty())
            .unwrap_or_else(default_mc_root);
        let profiles_root = PathBuf::from(&mc_root_dir).join("profiles");
        let deleted_dirs: Vec<String> = d
            .kv
            .get("deleted_profile_dirs")
            .and_then(|s| serde_json::from_str::<Vec<String>>(s).ok())
            .unwrap_or_default();
        if let Ok(entries) = fs::read_dir(&profiles_root) {
            let mut sys = System::new();
            sys.refresh_memory();
            let total_mb = (sys.total_memory() / (1024 * 1024)) as u32;
            let rec_ram = if total_mb <= 8600 {
                2048
            } else {
                ((total_mb as f32 * 0.25) as u32 / 256 * 256).clamp(2048, 4096)
            };
            let now = Utc::now().to_rfc3339();
            for entry in entries.flatten() {
                let dir_path = entry.path();
                if !dir_path.is_dir() {
                    continue;
                }
                let dir_str = dir_path.to_string_lossy().to_string();
                let key = norm_dir_key(&dir_str);
                if deleted_dirs.iter().any(|x| norm_dir_key(x) == key) {
                    continue;
                }
                if d.profiles.iter().any(|p| norm_dir_key(&p.game_dir) == key) {
                    continue;
                }
                if let Some((mc_ver, loader)) = infer_supported_mc_from_profile_dir(&dir_path) {
                    let folder_name = dir_path
                        .file_name()
                        .and_then(|n| n.to_str())
                        .unwrap_or("recovered");
                    let hud_path = dir_path.join("config").join("minevex-hud.json");
                    let hud = fs::read_to_string(&hud_path)
                        .ok()
                        .and_then(|s| serde_json::from_str::<serde_json::Value>(&s).ok())
                        .unwrap_or_else(default_hud_json);
                    d.profiles.push(ProfileRecord {
                        id: format!("prof-recovered-{}", folder_name.to_ascii_lowercase()),
                        name: format!("Recovered ({})", folder_name),
                        kind: "custom".into(),
                        mc_version: mc_ver.into(),
                        mod_loader: loader.into(),
                        loader_version: None,
                        ram_mb: rec_ram,
                        java_path: None,
                        jvm_args: DEFAULT_OPTIMIZED_JVM_ARGS.into(),
                        optimization_preset: "competitive".into(),
                        renderer: None,
                        hud_layout: hud,
                        game_dir: dir_str,
                        resolution_width: 1280,
                        resolution_height: 720,
                        fullscreen: false,
                        last_played_at: None,
                        play_time_seconds: 0,
                        created_at: now.clone(),
                    });
                    changed = true;
                }
            }
        }

        let active_ok = d.kv.get("active_profile_id")
            .and_then(|aid| d.profiles.iter().find(|p| &p.id == aid))
            .map(|p| is_supported_mc(&p.mc_version))
            .unwrap_or(false);
        if !active_ok {
            if let Some(first_id) = d.profiles.iter().find(|p| is_supported_mc(&p.mc_version)).map(|p| p.id.clone()) {
                d.kv.insert("active_profile_id".into(), first_id);
                changed = true;
            }
        }
        if !d.kv.contains_key("settings") {
            let s = LauncherSettings {
                minecraft_root_dir: default_mc_root(),
                default_java_path: None,
                default_ram_mb: 2048,
                render_scale: 100,
                close_launcher_on_start: false,
                keep_logs_open: true,
                check_updates_on_startup: true,
                auto_download_updates: false,
                enable_telemetry: false,
                game_fullscreen: true,
                allow_offline_accounts: true,
                pet_enabled: false,
                pet_name: "Vexo".into(),
                accent_color: "#8B5CF6".into(),
                microsoft_client_id: "00000000402b5328".into(),
            };
            d.kv.insert("settings".into(), serde_json::to_string(&s).unwrap());
            changed = true;
        }
        if !d.kv.contains_key("telemetry_client_id") {
            let id = crate::telemetry::new_client_id();
            d.kv.insert("telemetry_client_id".into(), id);
            changed = true;
        }
        if changed {
            self.flush(&d)?;
        }
        Ok(())
    }

    pub fn get_kv(&self, key: &str) -> Option<String> {
        let d = self.data.lock().unwrap();
        d.kv.get(key).cloned()
    }

    pub fn set_kv(&self, key: &str, val: &str) -> Result<(), String> {
        let mut d = self.data.lock().unwrap();
        d.kv.insert(key.to_string(), val.to_string());
        self.flush(&d)
    }

    pub fn get_settings(&self) -> LauncherSettings {
        self.get_kv("settings")
            .and_then(|s| serde_json::from_str(&s).ok())
            .unwrap_or_else(|| LauncherSettings {
                minecraft_root_dir: default_mc_root(),
                default_java_path: None,
                default_ram_mb: 2048,
                render_scale: 100,
                close_launcher_on_start: false,
                keep_logs_open: true,
                check_updates_on_startup: true,
                auto_download_updates: false,
                enable_telemetry: false,
                game_fullscreen: true,
                allow_offline_accounts: true,
                pet_enabled: false,
                pet_name: "Vexo".into(),
                accent_color: "#8B5CF6".into(),
                microsoft_client_id: "00000000402b5328".into(),
            })
    }

    pub fn save_settings(&self, s: &LauncherSettings) -> Result<(), String> {
        let txt = serde_json::to_string(s).map_err(|e| e.to_string())?;
        self.set_kv("settings", &txt)
    }

    pub fn list_accounts(&self) -> Vec<AccountRecord> {
        let d = self.data.lock().unwrap();
        let mut list = d.accounts.clone();
        list.sort_by(|a, b| b.last_used_at.cmp(&a.last_used_at));
        list
    }

    pub fn upsert_account(&self, acc: &AccountRecord) -> Result<(), String> {
        let mut d = self.data.lock().unwrap();
        if let Some(pos) = d.accounts.iter().position(|x| x.id == acc.id) {
            d.accounts[pos] = acc.clone();
        } else {
            d.accounts.push(acc.clone());
        }
        self.flush(&d)
    }

    pub fn delete_account(&self, id: &str) -> Result<(), String> {
        let mut d = self.data.lock().unwrap();
        d.accounts.retain(|x| x.id != id);
        if d.kv.get("active_account_id").map(|s| s.as_str()) == Some(id) {
            let next = d.accounts.first().map(|a| a.id.clone()).unwrap_or_default();
            d.kv.insert("active_account_id".into(), next);
        }
        self.flush(&d)
    }

    pub fn list_profiles(&self) -> Vec<ProfileRecord> {
        let d = self.data.lock().unwrap();
        d.profiles.clone()
    }

    pub fn upsert_profile(&self, p: &ProfileRecord) -> Result<(), String> {
        let mut d = self.data.lock().unwrap();
        if let Some(pos) = d.profiles.iter().position(|x| x.id == p.id) {
            d.profiles[pos] = p.clone();
        } else {
            d.profiles.push(p.clone());
        }
        self.flush(&d)
    }

    pub fn delete_profile(&self, id: &str) -> Result<(), String> {
        let mut d = self.data.lock().unwrap();
        if let Some(removed) = d.profiles.iter().find(|p| p.id == id).map(|p| p.game_dir.clone()) {
            let mut deleted_dirs: Vec<String> = d
                .kv
                .get("deleted_profile_dirs")
                .and_then(|s| serde_json::from_str::<Vec<String>>(s).ok())
                .unwrap_or_default();
            let key = norm_dir_key(&removed);
            if !deleted_dirs.iter().any(|x| norm_dir_key(x) == key) {
                deleted_dirs.push(removed);
                if let Ok(encoded) = serde_json::to_string(&deleted_dirs) {
                    d.kv.insert("deleted_profile_dirs".into(), encoded);
                }
            }
        }
        d.profiles.retain(|x| x.id != id);
        if d.kv.get("active_profile_id").map(|s| s.as_str()) == Some(id) {
            let next = d.profiles.first().map(|p| p.id.clone()).unwrap_or_default();
            d.kv.insert("active_profile_id".into(), next);
        }
        self.flush(&d)
    }
}
