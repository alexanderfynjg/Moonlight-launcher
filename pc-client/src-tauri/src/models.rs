use serde::{Deserialize, Serialize};
use serde_json::Value;

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct AccountRecord {
    pub id: String,
    #[serde(rename = "type")]
    pub account_type: String, // "microsoft" | "offline"
    pub username: String,
    pub uuid: String,
    pub skin_url: Option<String>,
    pub has_minecraft_entitlement: bool,
    pub last_used_at: String,
    pub created_at: String,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ProfileRecord {
    pub id: String,
    pub name: String,
    pub kind: String,
    pub mc_version: String,
    pub mod_loader: String,
    pub loader_version: Option<String>,
    pub ram_mb: u32,
    pub java_path: Option<String>,
    pub jvm_args: String,
    pub optimization_preset: String,
    #[serde(default)]
    pub renderer: Option<String>,
    pub hud_layout: Value,
    pub game_dir: String,
    pub resolution_width: u32,
    pub resolution_height: u32,
    pub fullscreen: bool,
    pub last_played_at: Option<String>,
    pub play_time_seconds: u64,
    pub created_at: String,
}

fn default_render_scale() -> u32 { 100 }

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
