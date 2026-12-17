import { invoke } from '@tauri-apps/api/core'
import { listen } from '@tauri-apps/api/event'
import { getCurrentWindow } from '@tauri-apps/api/window'
import type {
  AccountRecord,
  DownloadItem,
  HudLayout,
  InstalledMod,
  JavaRuntimeInfo,
  LauncherSettings,
  LaunchIssue,
  LaunchStatus,
  McVersionSummary,
  ModLoader,
  ModrinthHit,
  OptimizationPresetId,
  ProfileRecord,
  ServerLiveStatus,
  SystemMetrics,
  UpdateState,
} from '../../shared/types'

/** listen() resolves asynchronously. Keep that promise so a cleanup that runs
 *  before it resolves still disposes the listener once registration completes. */
function subscribe<T>(event: string, cb: (payload: T) => void): () => void {
  let active = true
  let unlisten: (() => void) | null = null
  const pending = listen<T>(event, ev => {
    if (active) cb(ev.payload)
  })
    .then(fn => {
      if (!active) {
        fn()
        return
      }
      unlisten = fn
    })
    .catch(() => {})
  return () => {
    active = false
    void pending.then(() => {
      unlisten?.()
      unlisten = null
    })
  }
}

/** Streams any browser File to a temporary disk path in 2 MB base64 chunks (fixes RangeError: Invalid array length on large .zip profiles & resource packs). */
function bytesToBase64(bytes: Uint8Array): string {
  const parts: string[] = []
  const sliceSize = 0x8000
  for (let i = 0; i < bytes.length; i += sliceSize) {
    const sub = bytes.subarray(i, Math.min(i + sliceSize, bytes.length))
    let bin = ''
    for (let j = 0; j < sub.length; j++) {
      bin += String.fromCharCode(sub[j])
    }
    parts.push(bin)
  }
  return btoa(parts.join(''))
}

export async function stageBrowserFile(file: File): Promise<string> {
  const stagedPath = await invoke<string>('upload_stage_begin', { fileName: file.name })
  const chunkSize = 2 * 1024 * 1024
  try {
    for (let offset = 0; offset < file.size; offset += chunkSize) {
      const buf = await file.slice(offset, Math.min(offset + chunkSize, file.size)).arrayBuffer()
      const b64 = bytesToBase64(new Uint8Array(buf))
      await invoke<number>('upload_stage_chunk', { stagedPath, chunkB64: b64 })
    }
    return stagedPath
  } catch (err) {
    await invoke<void>('upload_stage_cleanup', { stagedPath }).catch(() => {})
    throw err
  }
}

export async function cleanupStagedFile(stagedPath: string): Promise<void> {
  await invoke<void>('upload_stage_cleanup', { stagedPath }).catch(() => {})
}

const bridge = {
  window: {
    minimize: () => getCurrentWindow().minimize(),
    maximize: () => getCurrentWindow().toggleMaximize(),
    close: () => getCurrentWindow().close(),
    openExternal: (url: string) => invoke<void>('open_external', { url }),
    openFolder: (dirPath: string) => invoke<void>('open_folder', { dirPath }),
  },
  accounts: {
    list: () => invoke<{ accounts: AccountRecord[]; activeAccountId: string | null }>('accounts_list'),
    signInMicrosoft: () => invoke<AccountRecord>('accounts_sign_in_microsoft'),
    signInElyBy: (login: string, password: string) => invoke<AccountRecord>('accounts_sign_in_elyby', { login, password }),
    addOffline: (username: string) => invoke<AccountRecord>('accounts_add_offline', { username }),
    setActive: (id: string) => invoke<void>('accounts_set_active', { id }),
    remove: (id: string) => invoke<void>('accounts_remove', { id }),
  },
  profiles: {
    list: () => invoke<{ profiles: ProfileRecord[]; activeProfileId: string | null }>('profiles_list'),
    save: (profile: ProfileRecord) => invoke<ProfileRecord>('profiles_save', { profile }),
    create: (input: { name: string; mcVersion: string; modLoader: ModLoader; kind: ProfileRecord['kind'] }) =>
      invoke<ProfileRecord>('profiles_create', {
        name: input.name,
        mcVersion: input.mcVersion,
        modLoader: input.modLoader,
        kind: input.kind,
      }),
    importZip: (path: string, bytes?: Uint8Array) =>
      invoke<{ profile: ProfileRecord; filesExtracted: number; modsCount: number; resourcePacksCount: number }>('profiles_import_zip', {
        path,
        bytes: bytes && bytes.length <= 4 * 1024 * 1024 ? Array.from(bytes) : null,
      }),
    remove: (id: string) => invoke<void>('profiles_remove', { id }),
    setActive: (id: string) => invoke<void>('profiles_set_active', { id }),
    saveHud: (profileId: string, layout: HudLayout) => invoke<ProfileRecord>('profiles_save_hud', { profileId, layout }),
    saveSkin: (profileId: string, skinName: string, skinPngStagedPath?: string) =>
      invoke<void>('profiles_save_skin', { profileId, skinName, skinPngStagedPath: skinPngStagedPath ?? null }),
  },
  versions: {
    list: (includeSnapshots?: boolean) => invoke<McVersionSummary[]>('versions_list', { includeSnapshots }),
    fabricLoaders: async (_mcVersion: string) => [] as string[],
    installFabric: (mcVersion: string, loaderVersion?: string) =>
      invoke<{ customId: string; loaderVersion: string }>('versions_install_fabric', { mcVersion, loaderVersion }),
    download: (mcVersion: string, modLoader?: string) =>
      invoke<{ mcVersion: string; javaMajor: number; javaPath: string; librariesDownloaded: number; fabricId?: string | null }>('versions_download', { mcVersion, modLoader: modLoader ?? 'fabric' }),
    deleteInstalled: (versionId: string) => invoke<void>('versions_delete_installed', { versionId }),
  },
  mods: {
    search: (opts: { query: string; mcVersion: string; loader: ModLoader; projectType: 'mod' | 'modpack' | 'resourcepack' | 'shader'; offset?: number }) =>
      invoke<ModrinthHit[]>('mods_search', {
        query: opts.query,
        mcVersion: opts.mcVersion,
        loader: opts.loader,
        projectType: opts.projectType,
        offset: opts.offset ?? 0,
      }),
    searchSorted: (opts: { query: string; mcVersion: string; loader: ModLoader; projectType: 'mod' | 'modpack' | 'resourcepack' | 'shader'; offset?: number; sort?: string }) =>
      invoke<ModrinthHit[]>('mods_search_sorted', {
        query: opts.query,
        mcVersion: opts.mcVersion,
        loader: opts.loader,
        projectType: opts.projectType,
        offset: opts.offset ?? 0,
        sort: opts.sort ?? '',
      }),
    searchCurseforge: (opts: { query: string; mcVersion: string; loader: ModLoader; projectType: 'mod' | 'modpack' | 'resourcepack' | 'shader'; offset?: number; sort?: string }) =>
      invoke<ModrinthHit[]>('mods_search_curseforge', {
        query: opts.query,
        mcVersion: opts.mcVersion,
        loader: opts.loader,
        projectType: opts.projectType,
        offset: opts.offset ?? 0,
        sort: opts.sort ?? '',
      }),
    install: (profileId: string, slug: string, kind?: 'mod' | 'resourcepack' | 'shader') =>
      invoke<{ installed: string[]; skipped: string[] }>('mods_install', { profileId, slug, kind }),
    installModpack: (slug: string, title: string) =>
      invoke<{ profile: ProfileRecord; modsInstalled: number; overridesExtracted: number }>('mods_install_modpack', { slug, title }),
    uploadFile: (profileId: string, path: string, kind: 'mod' | 'resourcepack' | 'shader' | 'schematic', bytes?: Uint8Array) =>
      invoke<string>('mods_upload_file', { profileId, path, kind, bytes: bytes ?? null }),
    listInstalled: (profileId: string, kind?: 'mod' | 'resourcepack' | 'shader' | 'schematic') =>
      invoke<InstalledMod[]>('mods_list_installed', { profileId, kind }),
    toggle: (profileId: string, fileName: string, kind?: 'mod' | 'resourcepack' | 'shader' | 'schematic') =>
      invoke<void>('mods_toggle', { profileId, fileName, kind }),
    remove: (profileId: string, fileName: string, kind?: 'mod' | 'resourcepack' | 'shader' | 'schematic') =>
      invoke<void>('mods_remove', { profileId, fileName, kind }),
    deployMinevexPack: (profileId: string) =>
      invoke<{ installed: string[]; skipped: string[] }>('mods_deploy_minevex_pack', { profileId }),
  },
  ai: {
    // Pet chat via Rust backend (webview fetch proved unreliable in Tauri:
    // CORS/Cloudflare browser checks rejected it, leaving only generic fallbacks).
    assistant: (message: string) => invoke<string>('ai_assistant', { message }),
  },
  optimization: {
    applyPreset: (profileId: string, presetId: OptimizationPresetId, installMods: boolean) =>
      invoke<{ appliedSettings: number; installedMods: string[]; skippedMods: string[]; warnings: string[] }>('opt_apply_preset', {
        profileId,
        presetId,
        installMods,
      }),
    restoreOptions: (profileId: string) => invoke<boolean>('opt_restore_options', { profileId }),
  },
  launcher: {
    play: (profileId: string, serverAddress?: string | null) => invoke<void>('launcher_play', { profileId, serverAddress }),
    stop: () => invoke<void>('launcher_stop'),
    getStatus: () => invoke<LaunchStatus>('launcher_status'),
    getLogs: () => invoke<string[]>('launcher_logs'),
    preflight: (profileId: string) => invoke<LaunchIssue[]>('launcher_preflight', { profileId }),
    preflightFix: (profileId: string, issueIds: string[]) => invoke<string[]>('launcher_preflight_fix', { profileId, issueIds }),
    preflightIgnore: (issueIds: string[]) => invoke<void>('launcher_preflight_ignore', { issueIds }),
    preflightReset: () => invoke<void>('launcher_preflight_reset'),
    onStatus: (cb: (status: LaunchStatus) => void) => subscribe<LaunchStatus>('launcher:status', cb),
    onLog: (cb: (line: string) => void) => subscribe<string>('launcher:log', cb),
  },
  debug: {
    report: (profileId: string) => invoke<string>('debug_report', { profileId }),
  },
  downloads: {
    list: () => invoke<DownloadItem[]>('downloads_list'),
    cancel: (id: string) => invoke<void>('downloads_cancel', { id }),
    onChange: (cb: (items: DownloadItem[]) => void) => subscribe<DownloadItem[]>('downloads:change', cb),
  },
  system: {
    detectJava: () => invoke<JavaRuntimeInfo[]>('system_detect_java'),
    installJava: (major: number) => invoke<string>('system_install_java', { major }),
    metrics: () => invoke<SystemMetrics>('system_metrics'),
    serverStatus: (address: string) => invoke<ServerLiveStatus>('system_server_status', { address }),
    downloadStagedBuild: (sha: string) => invoke<string>('system_download_staged_build', { sha }),
  },
  site: {
    feed: () =>
      invoke<{
        connected: boolean
        client?: { name: string; latestVersion: string; downloadUrl: string; changelogsUrl: string }
        featuredServer?: { name: string; address: string; edition: string }
        news: { version: string; date: string; title: string; summary: string; url: string }[]
      }>('site_news_feed'),
  },
  settings: {
    get: () => invoke<LauncherSettings>('settings_get'),
    save: (patch: Partial<LauncherSettings>) => invoke<LauncherSettings>('settings_save', { patch }),
    clearData: (deleteGameFiles: boolean) => invoke<void>('settings_clear_data', { deleteGameFiles }),
  },
  updates: {
    getState: () => invoke<UpdateState>('updates_state'),
    check: () => invoke<UpdateState>('updates_check'),
    download: () => invoke<UpdateState>('updates_install'),
    install: () => invoke<UpdateState>('updates_install'),
    onChange: (cb: (state: UpdateState) => void) => subscribe<UpdateState>('updates:change', cb),
  },
  worlds: {
    importOffline: (profileId: string, mode: 'zip' | 'folder', path?: string) =>
      invoke<{
        worldName: string
        destination: string
        filesCopied: number
        totalBytes: number
        elapsedMs: number
      } | null>('worlds_import_offline', { profileId, mode, path: path ?? null }),
    onProgress: (
      cb: (p: { worldName: string; percent: number; bytesCopied: number; totalBytes: number; stage: string }) => void,
    ) => subscribe('world-import-progress', cb),
  },
  modImporters: {
    detect: (profileId: string) =>
      invoke<{
        id: string
        modName: string
        label: string
        targetRelDir: string
        targetAbsDir: string
        extensions: string[]
        fileCount: number
      }[]>('mods_detect_importers', { profileId }),
    importDirect: (profileId: string, importerId: string) =>
      invoke<{ importerId: string; modName: string; targetDir: string; files: string[]; count: number } | null>(
        'mods_import_direct',
        { profileId, importerId },
      ),
  },
  recorder: {
    getVideosDir: () => invoke<string>('recorder_get_videos_dir'),
    openVideosDir: () => invoke<void>('recorder_open_videos_dir'),
    startFile: (ext: string) => invoke<{ id: string; path: string }>('recorder_start_file', { ext }),
    writeChunk: (id: string, bytes: number[]) => invoke<number>('recorder_write_chunk', { id, bytes }),
    finishFile: (id: string) => invoke<{ path: string; bytes: number; folder: string }>('recorder_finish_file', { id }),
    setHotkeys: (toggleKey: string, pauseKey: string) =>
      invoke<void>('recorder_set_hotkeys', { toggleKey, pauseKey }),
    setFloatingHud: (open: boolean) => invoke<void>('recorder_set_floating_hud', { open }),
    hudAction: (action: 'pause' | 'stop') => invoke<void>('recorder_hud_action', { action }),
    hudSync: (recording: boolean, paused: boolean, elapsedSec: number, micOn: boolean) =>
      invoke<void>('recorder_hud_sync', { recording, paused, elapsedSec, micOn }),
    onHotkey: (cb: (ev: { action: 'toggle' | 'pause' }) => void) => subscribe('recorder-hotkey', cb),
    onHudAction: (cb: (ev: { action: 'pause' | 'stop' }) => void) => subscribe('recorder-hud-action', cb),
    onHudState: (cb: (ev: { recording: boolean; paused: boolean; elapsedSec: number; micOn: boolean }) => void) =>
      subscribe('recorder-hud-state', cb),
  },
}

export const mvx = () => bridge

export function avatarUrl(username: string, _uuid?: string, size = 64): string {
  const clean = (username || 'Steve').trim()
  return `https://mc-heads.net/avatar/${encodeURIComponent(clean)}/${size}`
}

const CUSTOM_SKIN_PNG_KEY = 'minevex_custom_skins_v1'
const CUSTOM_SKIN_NAME_KEY = 'minevex_custom_skin_names_v1'
const SKIN_HEAD_CACHE = new Map<string, string>()

function readSkinStorageMap(key: string): Record<string, string> {
  try {
    const raw = localStorage.getItem(key)
    return raw ? (JSON.parse(raw) as Record<string, string>) : {}
  } catch {
    return {}
  }
}

/** Extracts an 8x8 face + hat overlay from a 64x64 / 64x32 Minecraft skin data URL. */
export function extractHeadFromSkinDataUrl(skinDataUrl: string, size = 64): Promise<string> {
  const cacheKey = `${size}:${skinDataUrl.slice(0, 96)}:${skinDataUrl.length}`
  const cached = SKIN_HEAD_CACHE.get(cacheKey)
  if (cached) return Promise.resolve(cached)
  return new Promise(resolve => {
    const img = new Image()
    img.onload = () => {
      try {
        const w = img.naturalWidth || img.width
        const h = img.naturalHeight || img.height
        if (w < 32 || h < 32) { resolve(STEVE_FALLBACK_SVG); return }
        const canvas = document.createElement('canvas')
        canvas.width = size
        canvas.height = size
        const ctx = canvas.getContext('2d')
        if (!ctx) { resolve(STEVE_FALLBACK_SVG); return }
        ctx.imageSmoothingEnabled = false
        const scale = w / 64
        const s = Math.max(1, Math.round(8 * scale))
        ctx.drawImage(img, Math.round(8 * scale), Math.round(8 * scale), s, s, 0, 0, size, size)
        ctx.drawImage(img, Math.round(40 * scale), Math.round(8 * scale), s, s, 0, 0, size, size)
        const out = canvas.toDataURL('image/png')
        SKIN_HEAD_CACHE.set(cacheKey, out)
        resolve(out)
      } catch {
        resolve(STEVE_FALLBACK_SVG)
      }
    }
    img.onerror = () => resolve(STEVE_FALLBACK_SVG)
    img.src = skinDataUrl
  })
}

/** Resolves the effective skin head URL for an account, hooking custom uploaded PNG skins & Skin Studio picks. */
export function resolveAccountAvatarAsync(username: string, uuid?: string, size = 64): Promise<string> {
  const key = (username || 'Steve').trim().toLowerCase()
  const customPng = readSkinStorageMap(CUSTOM_SKIN_PNG_KEY)[key]
  if (customPng) {
    return extractHeadFromSkinDataUrl(customPng, Math.max(32, size))
  }
  const customName = readSkinStorageMap(CUSTOM_SKIN_NAME_KEY)[key]
  if (customName && customName.trim()) {
    return Promise.resolve(avatarUrl(customName.trim(), undefined, size))
  }
  return Promise.resolve(avatarUrl(username, uuid, size))
}

/** Synchronous immediate fallback URL (checks saved custom skin username before falling back to account IGN). */
export function resolveAccountAvatarSync(username: string, uuid?: string, size = 64): string {
  const key = (username || 'Steve').trim().toLowerCase()
  const customPng = readSkinStorageMap(CUSTOM_SKIN_PNG_KEY)[key]
  if (customPng) {
    const cacheKey = `${Math.max(32, size)}:${customPng.slice(0, 96)}:${customPng.length}`
    const cached = SKIN_HEAD_CACHE.get(cacheKey)
    if (cached) return cached
  }
  const customName = readSkinStorageMap(CUSTOM_SKIN_NAME_KEY)[key]
  if (customName && customName.trim()) {
    return avatarUrl(customName.trim(), undefined, size)
  }
  return avatarUrl(username, uuid, size)
}

export function notifySkinUpdated(): void {
  window.dispatchEvent(new Event('minevex-skin-updated'))
}

export function bodyUrl(username: string, height = 200): string {
  const clean = (username || 'Steve').trim()
  return `https://mc-heads.net/body/${encodeURIComponent(clean)}/${height}`
}

export const STEVE_FALLBACK_SVG =
  'data:image/svg+xml;utf8,' +
  encodeURIComponent(
    '<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 8 8" shape-rendering="crispEdges"><rect width="8" height="8" fill="#B58463"/><rect width="8" height="2" fill="#3B2516"/><rect x="0" y="2" width="1" height="1" fill="#3B2516"/><rect x="7" y="2" width="1" height="1" fill="#3B2516"/><rect x="1" y="4" width="1" height="1" fill="#FFFFFF"/><rect x="2" y="4" width="1" height="1" fill="#463783"/><rect x="5" y="4" width="1" height="1" fill="#463783"/><rect x="6" y="4" width="1" height="1" fill="#FFFFFF"/><rect x="3" y="5" width="2" height="1" fill="#9A6B4C"/><rect x="2" y="6" width="4" height="1" fill="#6B4226"/></svg>'
  )

export function formatBytes(bytes: number): string {
  if (bytes < 1024) return `${bytes} B`
  if (bytes < 1024 * 1024) return `${(bytes / 1024).toFixed(1)} KB`
  return `${(bytes / (1024 * 1024)).toFixed(1)} MB`
}

export function formatPlayTime(sec: number): string {
  if (!sec || sec < 60) return `${sec || 0}s`
  const h = Math.floor(sec / 3600)
  const m = Math.floor((sec % 3600) / 60)
  return h > 0 ? `${h}h ${m}m` : `${m}m`
}
