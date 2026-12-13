use std::sync::{Arc, Condvar, Mutex};
use std::time::Duration;
use chrono::Utc;
use serde_json::{json, Value};

use crate::db::AppDb;

const FEED_URL: &str = "https://minevex.site/api/client/feed";
const KV_RPC_APP_ID: &str = "discord_rpc_app_id";

#[derive(Clone, Debug, PartialEq, Eq)]
pub enum RpcActivity {
    Paused,
    LauncherIdle,
    Playing {
        details: String,
        state: String,
        large_text: String,
        started_at: i64,
    },
}

struct RpcInner {
    app_id: String,
    desired: RpcActivity,
    generation: u64,
    shutdown: bool,
}

pub struct DiscordRpcManager {
    inner: Mutex<RpcInner>,
    wake: Condvar,
}

impl DiscordRpcManager {
    pub fn start(db: AppDb) -> Arc<Self> {
        let cached_id = db
            .get_kv(KV_RPC_APP_ID)
            .unwrap_or_default()
            .chars()
            .filter(|c| c.is_ascii_digit())
            .collect::<String>();

        let mgr = Arc::new(Self {
            inner: Mutex::new(RpcInner {
                app_id: cached_id,
                desired: RpcActivity::LauncherIdle,
                generation: 1,
                shutdown: false,
            }),
            wake: Condvar::new(),
        });

        // Background fetch of live discordRpcAppId from minevex.site so app ID updates
        // propagate automatically without requiring a launcher rebuild.
        {
            let mgr_fetch = mgr.clone();
            let db_fetch = db.clone();
            std::thread::Builder::new()
                .name("mvx-rpc-config".into())
                .spawn(move || {
                    if let Ok(rt) = tokio::runtime::Builder::new_current_thread()
                        .enable_all()
                        .build()
                    {
                        if let Some(id) = rt.block_on(fetch_remote_app_id()) {
                            let _ = db_fetch.set_kv(KV_RPC_APP_ID, &id);
                            mgr_fetch.set_app_id(id);
                        }
                    }
                })
                .ok();
        }

        // Background IPC worker thread (Windows Named Pipe \\.\pipe\discord-ipc-0..9)
        #[cfg(windows)]
        {
            let mgr_worker = mgr.clone();
            std::thread::Builder::new()
                .name("mvx-discord-rpc".into())
                .spawn(move || rpc_worker_loop(mgr_worker))
                .ok();
        }

        mgr
    }

    pub fn app_id(&self) -> String {
        self.inner.lock().unwrap().app_id.clone()
    }

    pub fn set_app_id(&self, raw: String) {
        let clean: String = raw.chars().filter(|c| c.is_ascii_digit()).collect();
        if clean.len() < 16 {
            return;
        }
        let mut g = self.inner.lock().unwrap();
        if g.app_id != clean {
            g.app_id = clean;
            g.generation = g.generation.wrapping_add(1);
            self.wake.notify_all();
        }
    }

    pub fn set_launcher_idle(&self) {
        let mut g = self.inner.lock().unwrap();
        if g.desired != RpcActivity::LauncherIdle {
            g.desired = RpcActivity::LauncherIdle;
            g.generation = g.generation.wrapping_add(1);
            self.wake.notify_all();
        }
    }

    pub fn pause_for_in_game_mod(&self) {
        let mut g = self.inner.lock().unwrap();
        if g.desired != RpcActivity::Paused {
            g.desired = RpcActivity::Paused;
            g.generation = g.generation.wrapping_add(1);
            self.wake.notify_all();
        }
    }

    pub fn set_playing_profile(
        &self,
        profile_name: &str,
        mc_version: &str,
        mod_loader: &str,
        server_address: Option<&str>,
    ) {
        let loader_label = format_loader_label(mod_loader);
        let clean_ver = mc_version.trim();
        let details = clamp_rpc_str(&format!("Minecraft {} · {}", clean_ver, loader_label));
        let clean_profile = profile_name.trim();
        let state = match server_address.map(str::trim).filter(|s| !s.is_empty()) {
            Some(srv) => clamp_rpc_str(&format!("Playing {}", srv)),
            None if !clean_profile.is_empty() => clamp_rpc_str(&format!("Profile: {}", clean_profile)),
            None => "In Game".to_string(),
        };
        let large_text = if !clean_profile.is_empty() {
            clamp_rpc_str(&format!("Minevex Client · {}", clean_profile))
        } else {
            clamp_rpc_str(&format!("Minevex Client · {}", clean_ver))
        };

        let mut g = self.inner.lock().unwrap();
        g.desired = RpcActivity::Playing {
            details,
            state,
            large_text,
            started_at: Utc::now().timestamp(),
        };
        g.generation = g.generation.wrapping_add(1);
        self.wake.notify_all();
    }

    #[allow(dead_code)]
    pub fn shutdown(&self) {
        let mut g = self.inner.lock().unwrap();
        g.shutdown = true;
        self.wake.notify_all();
    }
}

pub fn format_loader_label(raw: &str) -> String {
    match raw.trim().to_ascii_lowercase().as_str() {
        "" | "vanilla" => "Vanilla".to_string(),
        "fabric" => "Fabric".to_string(),
        "forge" => "Forge".to_string(),
        "neoforge" => "NeoForge".to_string(),
        "quilt" => "Quilt".to_string(),
        other => {
            let mut ch = other.chars();
            match ch.next() {
                Some(first) => format!("{}{}", first.to_uppercase(), ch.as_str()),
                None => "Vanilla".to_string(),
            }
        }
    }
}

fn clamp_rpc_str(s: &str) -> String {
    let trimmed = s.trim();
    if trimmed.len() < 2 {
        return format!("{} ", trimmed);
    }
    trimmed.chars().take(126).collect()
}

pub async fn fetch_remote_app_id() -> Option<String> {
    let client = reqwest::Client::builder()
        .timeout(Duration::from_secs(4))
        .user_agent("Minevex-Client/1.0")
        .build()
        .ok()?;
    let resp = client.get(FEED_URL).send().await.ok()?;
    if !resp.status().is_success() {
        return None;
    }
    let val: Value = resp.json().await.ok()?;
    let raw = val
        .get("client")
        .and_then(|c| c.get("discordRpcAppId"))
        .and_then(|v| v.as_str())?;
    let clean: String = raw.chars().filter(|c| c.is_ascii_digit()).collect();
    if clean.len() >= 16 {
        Some(clean)
    } else {
        None
    }
}

#[cfg(windows)]
mod win_ipc {
    use super::*;
    use std::fs::{File, OpenOptions};
    use std::io::{Read, Write};

    pub struct DiscordPipe {
        file: File,
        app_id: String,
        nonce: u64,
    }

    impl DiscordPipe {
        pub fn connect(app_id: &str) -> Option<Self> {
            for idx in 0..10 {
                let path = format!(r"\\.\pipe\discord-ipc-{}", idx);
                let Ok(mut file) = OpenOptions::new().read(true).write(true).open(&path) else {
                    continue;
                };
                let handshake = json!({ "v": 1, "client_id": app_id }).to_string();
                if write_frame(&mut file, 0, &handshake).is_err() {
                    continue;
                }
                if read_frame(&mut file).is_err() {
                    continue;
                }
                return Some(Self {
                    file,
                    app_id: app_id.to_string(),
                    nonce: 1,
                });
            }
            None
        }

        pub fn app_id(&self) -> &str {
            &self.app_id
        }

        pub fn set_activity(&mut self, activity: &RpcActivity) -> Result<(), std::io::Error> {
            self.nonce = self.nonce.wrapping_add(1);
            let pid = std::process::id();
            let payload = match activity {
                RpcActivity::Paused => json!({
                    "cmd": "SET_ACTIVITY",
                    "args": { "pid": pid },
                    "nonce": format!("mvx-{}", self.nonce),
                }),
                RpcActivity::LauncherIdle => json!({
                    "cmd": "SET_ACTIVITY",
                    "args": {
                        "pid": pid,
                        "activity": {
                            "details": "In Minevex Launcher",
                            "state": "Ready to play Minecraft",
                            "assets": {
                                "large_image": "minevex_logo",
                                "large_text": "Minevex Client"
                            },
                            "buttons": [
                                { "label": "Get Minevex Client", "url": "https://minevex.site/client/download" }
                            ]
                        }
                    },
                    "nonce": format!("mvx-{}", self.nonce),
                }),
                RpcActivity::Playing {
                    details,
                    state,
                    large_text,
                    started_at,
                } => json!({
                    "cmd": "SET_ACTIVITY",
                    "args": {
                        "pid": pid,
                        "activity": {
                            "details": details,
                            "state": state,
                            "timestamps": { "start": started_at },
                            "assets": {
                                "large_image": "minevex_logo",
                                "large_text": large_text
                            },
                            "buttons": [
                                { "label": "Get Minevex Client", "url": "https://minevex.site/client/download" },
                                { "label": "Minevex Website", "url": "https://minevex.site" }
                            ]
                        }
                    },
                    "nonce": format!("mvx-{}", self.nonce),
                }),
            };
            write_frame(&mut self.file, 1, &payload.to_string())?;
            let _ = read_frame(&mut self.file)?;
            Ok(())
        }

        pub fn close(mut self) {
            let _ = write_frame(&mut self.file, 2, "{}");
        }
    }

    fn write_frame(file: &mut File, opcode: i32, json_str: &str) -> Result<(), std::io::Error> {
        let bytes = json_str.as_bytes();
        let mut header = [0u8; 8];
        header[0..4].copy_from_slice(&opcode.to_le_bytes());
        header[4..8].copy_from_slice(&(bytes.len() as u32).to_le_bytes());
        file.write_all(&header)?;
        file.write_all(bytes)?;
        file.flush()?;
        Ok(())
    }

    fn read_frame(file: &mut File) -> Result<(i32, String), std::io::Error> {
        let mut header = [0u8; 8];
        file.read_exact(&mut header)?;
        let opcode = i32::from_le_bytes([header[0], header[1], header[2], header[3]]);
        let len = u32::from_le_bytes([header[4], header[5], header[6], header[7]]) as usize;
        if len > 1_048_576 {
            return Err(std::io::Error::new(std::io::ErrorKind::InvalidData, "RPC frame too large"));
        }
        let mut buf = vec![0u8; len];
        file.read_exact(&mut buf)?;
        Ok((opcode, String::from_utf8_lossy(&buf).into_owned()))
    }
}

#[cfg(windows)]
fn rpc_worker_loop(mgr: Arc<DiscordRpcManager>) {
    let mut pipe: Option<win_ipc::DiscordPipe> = None;
    let mut last_gen: u64 = 0;

    loop {
        let (app_id, desired, gen, shutdown) = {
            let g = mgr.inner.lock().unwrap();
            (g.app_id.clone(), g.desired.clone(), g.generation, g.shutdown)
        };
        if shutdown {
            if let Some(p) = pipe.take() {
                p.close();
            }
            return;
        }

        // When paused (Fabric 1.21.11 mod owns Discord RPC) or no app_id yet, close our pipe cleanly.
        if app_id.len() < 16 || desired == RpcActivity::Paused {
            if let Some(p) = pipe.take() {
                p.close();
            }
            last_gen = gen;
            let guard = mgr.inner.lock().unwrap();
            let _ = mgr.wake.wait_timeout(guard, Duration::from_secs(10));
            continue;
        }

        // Reconnect if app_id changed
        if let Some(ref p) = pipe {
            if p.app_id() != app_id {
                if let Some(old) = pipe.take() {
                    old.close();
                }
            }
        }

        if pipe.is_none() {
            pipe = win_ipc::DiscordPipe::connect(&app_id);
            if pipe.is_some() {
                last_gen = 0; // force immediate activity push after connect
            }
        }

        if let Some(ref mut p) = pipe {
            if last_gen != gen {
                if p.set_activity(&desired).is_err() {
                    pipe = None;
                } else {
                    last_gen = gen;
                }
            }
        }

        let wait_secs = if pipe.is_some() { 15 } else { 10 };
        let guard = mgr.inner.lock().unwrap();
        if guard.generation == gen && !guard.shutdown {
            let _ = mgr.wake.wait_timeout(guard, Duration::from_secs(wait_secs));
        }
    }
}
