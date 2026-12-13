import path from 'node:path'

const MC_USERNAME_RE = /^[A-Za-z0-9_]{3,16}$/
const PROFILE_NAME_RE = /^[A-Za-z0-9 _\-().]{1,40}$/

export function validateMinecraftUsername(raw: string): { ok: boolean; value: string; error?: string } {
  const value = String(raw ?? '').trim()
  if (value.length < 3 || value.length > 16) {
    return { ok: false, value, error: 'Minecraft usernames must be between 3 and 16 characters.' }
  }
  if (!MC_USERNAME_RE.test(value)) {
    return { ok: false, value, error: 'Usernames may only contain letters (A-Z), numbers (0-9), and underscores (_).' }
  }
  return { ok: true, value }
}

export function validateProfileName(raw: string): { ok: boolean; value: string; error?: string } {
  const value = String(raw ?? '').trim()
  if (!PROFILE_NAME_RE.test(value)) {
    return { ok: false, value, error: 'Profile name must be 1–40 characters using letters, numbers, spaces, or - _ ( ).' }
  }
  return { ok: true, value }
}

export function clampRamMb(requestedMb: number, totalSystemMb: number): number {
  const safeMax = Math.max(1024, Math.min(16384, Math.floor(totalSystemMb * 0.75)))
  const rounded = Math.round(requestedMb / 256) * 256
  return Math.max(1024, Math.min(safeMax, rounded))
}

/** Prevents path traversal when resolving files inside a sandboxed root directory. */
export function safeResolveInside(baseDir: string, ...segments: string[]): string {
  const root = path.resolve(baseDir)
  const target = path.resolve(root, ...segments)
  const rel = path.relative(root, target)
  if (rel.startsWith('..') || path.isAbsolute(rel)) {
    throw new Error('Blocked path traversal attempt outside allowed directory.')
  }
  return target
}

/** Validates JVM arguments to block dangerous or shell-injection flags. */
export function sanitizeJvmArgs(raw: string): string {
  const tokens = String(raw ?? '')
    .split(/\s+/)
    .map(t => t.trim())
    .filter(Boolean)
    .filter(t => t.startsWith('-') && !/[;&|`$<>]/.test(t) && !t.toLowerCase().startsWith('-javaagent'))
  return tokens.join(' ')
}
