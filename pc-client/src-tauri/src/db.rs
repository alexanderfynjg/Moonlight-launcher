use std::collections::HashMap;
use std::fs;
use std::path::PathBuf;
use std::sync::{Arc, Mutex};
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
    accounts: Vec<AccountRecord>,
    profiles: Vec<ProfileRecord>,
    kv: HashMap<String, String>,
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
            { "id": "server", "label": "Server & Ping", "category": "hud", "enabled": false, "x": 2, "y": 17, "scale": 0.95, "opacity": 0.85, "color": "#38BDF8", "bgColor": "#0B1020" },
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
        let data = if path.exists() {
            fs::read_to_string(&path)
                .ok()
                .and_then(|s| serde_json::from_str::<StoreData>(&s).ok())
                .unwrap_or_default()
        } else {
            StoreData::default()
        };
        let db = Self {
            path,
            data: Arc::new(Mutex::new(data)),
        };
        db.seed_defaults()?;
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
        let tmp = self.path.with_extension("json.tmp");
        fs::write(&tmp, json).map_err(|e| e.to_string())?;
        let _ = fs::rename(&tmp, &self.path).or_else(|_| fs::copy(&tmp, &self.path).map(|_| ()));
        let _ = fs::remove_file(&tmp);
        Ok(())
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
        d.profiles.retain(|x| x.id != id);
        if d.kv.get("active_profile_id").map(|s| s.as_str()) == Some(id) {
            let next = d.profiles.first().map(|p| p.id.clone()).unwrap_or_default();
            d.kv.insert("active_profile_id".into(), next);
        }
        self.flush(&d)
    }
}
