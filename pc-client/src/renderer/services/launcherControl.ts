// Admin-pushed launcher control from GET /api/client/launcher-config?platform=pc:
// launcher-only announcements (changes / upcoming updates) and disabled app/MC
// versions with reasons. Fail-open: any fetch/parse problem keeps the last cached
// config (or empty) and never blocks the launcher.

export type LauncherAnnouncement = {
  id: string
  title: string
  body: string
  type: string
  platform: string
  createdAt?: string | null
}

export type DisabledVersion = {
  platform: string
  targetType: string
  version: string
  reason: string
}

export type LauncherConfig = {
  announcements: LauncherAnnouncement[]
  disabled: DisabledVersion[]
  platform: string
}

const EMPTY: LauncherConfig = { announcements: [], disabled: [], platform: 'pc' }
const CACHE_KEY = 'minevex_launcher_config_pc'
const DISMISSED_KEY = 'minevex_launcher_ann_dismissed_pc'

function readCache(): LauncherConfig {
  try {
    const raw = localStorage.getItem(CACHE_KEY)
    if (!raw) return EMPTY
    const parsed = JSON.parse(raw) as LauncherConfig
    return {
      announcements: Array.isArray(parsed.announcements) ? parsed.announcements : [],
      disabled: Array.isArray(parsed.disabled) ? parsed.disabled : [],
      platform: typeof parsed.platform === 'string' ? parsed.platform : 'pc',
    }
  } catch {
    return EMPTY
  }
}

export async function fetchLauncherConfig(): Promise<LauncherConfig> {
  const ctrl = new AbortController()
  const timer = window.setTimeout(() => ctrl.abort(), 8000)
  try {
    const res = await fetch('https://minevex.site/api/client/launcher-config?platform=pc', {
      cache: 'no-store',
      signal: ctrl.signal,
    })
    if (!res.ok) return readCache()
    const data = (await res.json()) as LauncherConfig
    const cfg: LauncherConfig = {
      announcements: Array.isArray(data.announcements) ? data.announcements : [],
      disabled: Array.isArray(data.disabled) ? data.disabled : [],
      platform: 'pc',
    }
    try { localStorage.setItem(CACHE_KEY, JSON.stringify(cfg)) } catch {}
    return cfg
  } catch {
    return readCache()
  } finally {
    window.clearTimeout(timer)
  }
}

/** Disabled reason for this MC version, or null when usable. */
export function mcBlockReason(cfg: LauncherConfig, mcVersion?: string | null): string | null {
  return cfg.disabled.find(d => d.targetType === 'mc' && d.version?.trim().toLowerCase() === (mcVersion ?? '').trim().toLowerCase())?.reason?.trim()
    || (cfg.disabled.some(d => d.targetType === 'mc' && d.version?.trim().toLowerCase() === (mcVersion ?? '').trim().toLowerCase())
      ? 'This version is currently disabled by the Minevex team.'
      : null)
}

/** Disabled reason for this exact app version, or null when usable. */
export function appBlockReason(cfg: LauncherConfig, appVersion?: string | null): string | null {
  if (!appVersion) return null
  const hit = cfg.disabled.find(d => d.targetType === 'app' && d.version?.trim().toLowerCase() === appVersion.trim().toLowerCase())
  if (!hit) return null
  return hit.reason?.trim() || 'This version is currently disabled by the Minevex team.'
}

/** Map of mcVersion -> reason for every disabled MC version (VersionsPage badges/gates). */
export function disabledMcMap(cfg: LauncherConfig): Record<string, string> {
  const out: Record<string, string> = {}
  for (const d of cfg.disabled) {
    if (d.targetType === 'mc') out[d.version.trim().toLowerCase()] = d.reason?.trim() || 'This version is currently disabled by the Minevex team.'
  }
  return out
}

export function readDismissedAnnouncements(): string[] {
  try {
    const raw = localStorage.getItem(DISMISSED_KEY)
    const parsed = raw ? JSON.parse(raw) : []
    return Array.isArray(parsed) ? parsed.filter(x => typeof x === 'string') : []
  } catch {
    return []
  }
}

export function dismissAnnouncement(id: string) {
  try {
    const next = [...new Set([...readDismissedAnnouncements(), id])]
    localStorage.setItem(DISMISSED_KEY, JSON.stringify(next))
  } catch {}
}
