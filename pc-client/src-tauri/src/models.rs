use serde::{Deserialize, Serialize};
use serde_json::Value;

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct AccountRecord {
    pub id: String,
    #[serde(rename = "type", default)]
    pub account_type: String, // "microsoft" | "offline" | "elyby"
    pub username: String,
    #[serde(default)]
    pub uuid: String,
    #[serde(default)]
    pub skin_url: Option<String>,
    #[serde(default)]
    pub has_minecraft_entitlement: bool,
    #[serde(default)]
    pub last_used_at: String,
    #[serde(default)]
    pub created_at: String,
}

fn default_ram_mb() -> u32 { 2048 }
fn default_res_w() -> u32 { 1280 }
fn default_res_h() -> u32 { 720 }

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ProfileRecord {
    pub id: String,
    pub name: String,
    #[serde(default)]
    pub kind: String,
    pub mc_version: String,
    #[serde(default)]
    pub mod_loader: String,
    #[serde(default)]
    pub loader_version: Option<String>,
    #[serde(default = "default_ram_mb")]
    pub ram_mb: u32,
    #[serde(default)]
    pub java_path: Option<String>,
    #[serde(default)]
    pub jvm_args: String,
    #[serde(default)]
    pub optimization_preset: String,
    #[serde(default)]
    pub renderer: Option<String>,
    #[serde(default)]
    pub hud_layout: Value,
    pub game_dir: String,
    #[serde(default = "default_res_w")]
    pub resolution_width: u32,
    #[serde(default = "default_res_h")]
    pub resolution_height: u32,
    #[serde(default)]
    pub fullscreen: bool,
    #[serde(default)]
    pub last_played_at: Option<String>,
    #[serde(default)]
    pub play_time_seconds: u64,
    #[serde(default)]
    pub created_at: String,
}

fn default_render_scale() -> u32 { 100 }

fn default_pet_name() -> String { "Vexo".to_string() }

fn default_true() -> bool { true }

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct LauncherSettings {
    pub minecraft_root_dir: String,
    pub default_java_path: Option<String>,
    pub default_ram_mb: u32,
    #[serde(default = "default_render_scale")]
    pub render_scale: u32,
    // Older settings saves predate this flag; default it to false so they still load.
    #[serde(default)]
    pub close_launcher_on_start: bool,
    pub keep_logs_open: bool,
    pub check_updates_on_startup: bool,
    pub auto_download_updates: bool,
    pub enable_telemetry: bool,
    /// Launches Minecraft fullscreen. Existing saves default to ON.
    #[serde(default = "default_true")]
    pub game_fullscreen: bool,
    pub allow_offline_accounts: bool,
    /// AI pet fox overlay (Settings opt-in, default OFF).
    #[serde(default)]
    pub pet_enabled: bool,
    #[serde(default = "default_pet_name")]
    pub pet_name: String,
    pub accent_color: String,
    pub microsoft_client_id: String,
}

/// Live byte-level progress for a single launcher download.
/// `total_bytes`/`percent` are `None` when the remote server did not report a size.
#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct DownloadProgress {
    pub id: String,
    pub label: String,
    pub bytes_downloaded: u64,
    pub total_bytes: Option<u64>,
    pub percent: Option<u8>,
    pub status: String,
    pub error: Option<String>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct LaunchStatus {
    pub state: String,
    pub profile_id: Option<String>,
    pub message: String,
    pub progress: u8,
    pub pid: Option<u32>,
    pub started_at: Option<i64>,
    pub exit_code: Option<i32>,
    pub server_address: Option<String>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct McVersionSummary {
    pub id: String,
    #[serde(rename = "type")]
    pub version_type: String,
    pub release_time: String,
    pub url: String,
    pub installed: bool,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ModrinthHit {
    pub project_id: String,
    pub slug: String,
    pub title: String,
    pub description: String,
    pub icon_url: Option<String>,
    pub downloads: u64,
    pub categories: Vec<String>,
    pub versions: Vec<String>,
    pub author: String,
    pub project_type: String,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct InstalledMod {
    pub file_name: String,
    pub name: String,
    pub project_id: Option<String>,
    pub version: Option<String>,
    pub enabled: bool,
    pub size_bytes: u64,
    pub sha256: String,
    pub kind: String,
    pub compatible: bool,
    pub warning: Option<String>,
    /// Real icon extracted from inside the jar/zip (fabric.mod.json "icon"
    /// path, or pack.png) as a data: URL, so Installed cards show the actual
    /// mod art like Browse instead of letter tiles. None when absent.
    pub icon_url: Option<String>,
    /// Real Modrinth categories for this installed mod (enriched from the
    /// Modrinth API by slug match; empty when no confident match).
    #[serde(default)]
    pub categories: Vec<String>,
    /// Real Modrinth project title when matched (else None).
    #[serde(default)]
    pub modrinth_title: Option<String>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct JavaRuntimeInfo {
    pub path: String,
    pub version: String,
    pub major: u32,
    pub vendor: String,
    pub is_default: bool,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct SystemMetrics {
    pub total_mem_mb: u64,
    pub free_mem_mb: u64,
    pub used_mem_mb: u64,
    pub cpu_usage_pct: u32,
    pub game_running: bool,
    pub game_pid: Option<u32>,
    pub game_mem_mb: Option<u64>,
    pub session_seconds: u64,
    pub disk_free_gb: f64,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ServerLiveStatus {
    pub address: String,
    pub online: bool,
    pub players_online: u32,
    pub players_max: u32,
    pub version: Option<String>,
    pub motd: Option<String>,
    pub latency_ms: Option<u64>,
    pub icon: Option<String>,
    pub checked_at: String,
    pub error: Option<String>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ReleaseChangeItem {
    pub category: String,
    pub text: String,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ClientReleaseInfo {
    pub version: String,
    pub date: String,
    pub title: String,
    pub summary: String,
    pub platform: String,
    pub file_name: String,
    pub download_url: String,
    pub size_bytes: u64,
    pub sha256: Option<String>,
    pub binary_url: Option<String>,
    pub binary_sha256: Option<String>,
    pub binary_size_bytes: Option<u64>,
    pub optional: bool,
    pub mc_versions: Vec<String>,
    pub changes: Vec<ReleaseChangeItem>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct UpdateState {
    pub status: String,
    pub current_version: String,
    pub latest_version: Option<String>,
    pub optional: bool,
    pub progress: Option<u8>,
    pub downloaded_bytes: Option<u64>,
    pub total_bytes: Option<u64>,
    pub release_date: Option<String>,
    pub release_title: Option<String>,
    pub release_notes: Option<String>,
    pub download_url: Option<String>,
    pub file_name: Option<String>,
    pub size_bytes: Option<u64>,
    pub sha256: Option<String>,
    pub binary_url: Option<String>,
    pub binary_sha256: Option<String>,
    pub binary_size_bytes: Option<u64>,
    pub changes: Vec<ReleaseChangeItem>,
    pub releases: Vec<ClientReleaseInfo>,
    pub updates_page_url: String,
    pub download_page_url: String,
    pub installer_path: Option<String>,
    pub checked_at: Option<String>,
    pub error: Option<String>,
}
