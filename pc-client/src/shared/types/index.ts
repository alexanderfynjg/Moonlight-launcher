export type AccountType = 'microsoft' | 'elyby' | 'offline'

export interface AccountRecord {
  id: string
  type: AccountType
  username: string
  uuid: string
  skinUrl?: string | null
  hasMinecraftEntitlement: boolean
  lastUsedAt: string
  createdAt: string
}

export type ModLoader = 'vanilla' | 'fabric' | 'forge' | 'neoforge'
export type OptimizationPresetId = 'low-end' | 'balanced' | 'competitive'
export type HudPresetId = 'minimal' | 'competitive' | 'clean' | 'custom'

export interface HudModuleConfig {
  id: string
  label: string
  category: 'hud' | 'visual'
  enabled: boolean
  x: number // 0..100%
  y: number // 0..100%
  scale: number // 0.6..2.0
  opacity: number // 0.2..1.0
  color: string
  bgColor: string
  settings?: Record<string, string | number | boolean>
}

export interface HudLayout {
  preset: HudPresetId
  modules: HudModuleConfig[]
}

export interface ProfileRecord {
  id: string
  name: string
  kind: 'pvp' | 'survival' | 'performance' | 'vanilla' | 'custom'
  mcVersion: string
  modLoader: ModLoader
  loaderVersion: string | null
  ramMb: number
  javaPath: string | null
  jvmArgs: string
  optimizationPreset: OptimizationPresetId
  renderer?: string | null
  hudLayout: HudLayout
  gameDir: string
  resolutionWidth: number
  resolutionHeight: number
  fullscreen: boolean
  lastPlayedAt: string | null
  playTimeSeconds: number
  createdAt: string
}

export interface McVersionSummary {
  id: string
  type: 'release' | 'snapshot' | 'old_beta' | 'old_alpha'
  releaseTime: string
  url: string
  installed?: boolean
}

export interface ModrinthHit {
  projectId: string
  slug: string
  title: string
  description: string
  iconUrl: string | null
  downloads: number
  categories: string[]
  versions: string[]
  author: string
  projectType: 'mod' | 'resourcepack' | 'shader'
}

export interface InstalledMod {
  fileName: string
  name: string
  projectId: string | null
  version: string | null
  enabled: boolean
  sizeBytes: number
  sha256: string
  kind: 'mod' | 'resourcepack' | 'shader'
  compatible: boolean
  warning?: string
  iconUrl?: string | null
  /** Real Modrinth categories enriched in Rust (empty when no confident match). */
  categories?: string[]
  /** Real Modrinth project title when matched, else null. */
  modrinthTitle?: string | null
}

export type DownloadStatus = 'queued' | 'downloading' | 'verifying' | 'completed' | 'failed' | 'cancelled'

/** Mirrors the Rust `DownloadProgress` event payload. `percent` and `totalBytes`
 *  are null when the server did not report a content length, so the UI can show
 *  an indeterminate state instead of inventing a number. */
export interface DownloadProgress {
  id: string
  label: string
  bytesDownloaded: number
  totalBytes: number | null
  percent: number | null
  status: DownloadStatus
  error?: string | null
}

export type DownloadItem = DownloadProgress

export interface LaunchIssue {
  id: string
  severity: 'critical' | 'warning'
  title: string
  message: string
  suggestions: string[]
  fixLabel: string | null
  disableFiles: string[]
}

export interface LaunchStatus {
  state: 'idle' | 'preparing' | 'downloading' | 'launching' | 'running' | 'crashed' | 'exited' | 'stopped'
  profileId: string | null
  message: string
  progress: number // 0..100
  pid: number | null
  startedAt: number | null
  exitCode: number | null
  serverAddress?: string | null
}

export interface ServerLiveStatus {
  address: string
  online: boolean
  playersOnline: number
  playersMax: number
  version: string | null
  motd: string | null
  latencyMs: number | null
  icon: string | null
  checkedAt: string
  error?: string
}

export interface JavaRuntimeInfo {
  path: string
  version: string
  major: number
  vendor: string
  isDefault: boolean
}

export interface SystemMetrics {
  totalMemMb: number
  freeMemMb: number
  usedMemMb: number
  cpuUsagePct: number
  gameRunning: boolean
  gamePid: number | null
  gameMemMb: number | null
  sessionSeconds: number
  diskFreeGb: number
}

export interface LauncherSettings {
  minecraftRootDir: string
  defaultJavaPath: string | null
  defaultRamMb: number
  renderScale: number
  closeLauncherOnStart: boolean
  keepLogsOpen: boolean
  checkUpdatesOnStartup: boolean
  autoDownloadUpdates: boolean
  enableTelemetry: boolean
  gameFullscreen: boolean
  allowOfflineAccounts: boolean
  /** AI pet fox overlay (default off; opt in from Settings). */
  petEnabled?: boolean
  petName?: string
  accentColor: string
  microsoftClientId: string
}

export interface ReleaseChangeItem {
  category: string
  text: string
}

export interface ClientReleaseInfo {
  version: string
  date: string
  title: string
  summary: string
  platform: string
  fileName: string
  downloadUrl: string
  sizeBytes: number
  sha256?: string | null
  optional: boolean
  mcVersions: string[]
  changes: ReleaseChangeItem[]
}

export interface UpdateState {
  status: 'idle' | 'checking' | 'available' | 'downloading' | 'applying' | 'downloaded' | 'up-to-date' | 'error'
  currentVersion: string
  latestVersion?: string | null
  optional?: boolean
  progress?: number | null
  downloadedBytes?: number | null
  totalBytes?: number | null
  releaseDate?: string | null
  releaseTitle?: string | null
  releaseNotes?: string | null
  downloadUrl?: string | null
  fileName?: string | null
  sizeBytes?: number | null
  sha256?: string | null
  binaryUrl?: string | null
  binarySha256?: string | null
  binarySizeBytes?: number | null
  changes?: ReleaseChangeItem[]
  releases?: ClientReleaseInfo[]
  updatesPageUrl?: string
  downloadPageUrl?: string
  installerPath?: string | null
  checkedAt?: string | null
  error?: string | null
}
