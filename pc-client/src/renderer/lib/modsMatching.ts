import type { InstalledMod, ModrinthHit } from '../../shared/types'

// Tokens that describe the game version, loader or build flavour rather than
// the project itself. They are stripped from the end of mod file names so that
// `sodium-fabric-mc1.20.1-0.5.3.jar` resolves to the key `sodium`.
const LOADER_TOKENS = new Set(['fabric', 'forge', 'neoforge', 'quilt', 'minecraft', 'mc', 'universal', 'all', 'release'])

// Common trailing words that Modrinth uses in slugs/titles but that are often
// omitted from the jar file name (Iris Shaders -> iris, Cloth Config API ->
// cloth-config, Sodium Fabric -> sodium).
const STRIPPABLE_SUFFIXES = ['shaders', 'fabric', 'forge', 'neoforge', 'quilt', 'api', 'mod']

export type HitIdentity = Pick<ModrinthHit, 'projectId' | 'slug' | 'title'>

export function normalizeModKey(value: string): string {
  return value.toLowerCase().replace(/[^a-z0-9]/g, '')
}

/** Normalized key plus a few conservative aliases for known naming variants. */
function aliasKeys(key: string): Set<string> {
  const out = new Set<string>()
  if (!key) return out
  out.add(key)
  let current = key
  for (let i = 0; i < 3; i += 1) {
    const suffix = STRIPPABLE_SUFFIXES.find(word => current.length > word.length && current.endsWith(word))
    if (!suffix) break
    current = current.slice(0, -suffix.length)
    if (current.length >= 3) out.add(current)
  }
  return out
}

/**
 * Extracts the project key from an installed file name such as
 * `ferritecore-6.0.0-fabric.jar` or `iris-mc1.20.1-1.6.4.jar.disabled`.
 */
function fileKeys(fileName: string): string[] {
  const clean = fileName.replace(/\.disabled$/i, '').replace(/\.(jar|zip)$/i, '')
  const tokens = clean.split(/[^a-z0-9]+/i).filter(Boolean)
  if (tokens.length === 0) return []

  const parts = [...tokens]
  while (parts.length > 1) {
    const last = parts[parts.length - 1].toLowerCase()
    if (/\d/.test(last) || LOADER_TOKENS.has(last)) parts.pop()
    else break
  }

  const key = normalizeModKey(parts.join(''))
  return key ? [key] : []
}

function installedKeys(mod: InstalledMod): Set<string> {
  const keys = new Set<string>()
  for (const source of [mod.fileName, mod.name]) {
    for (const key of fileKeys(source)) {
      for (const alias of aliasKeys(key)) keys.add(alias)
    }
  }
  return keys
}

/**
 * Matches a Modrinth search result against the mods currently installed in a
 * profile. Project id wins when present; otherwise the normalized slug/title
 * is compared against normalized keys derived from installed file names.
 */
export function isModrinthHitInstalled(hit: HitIdentity, installed: InstalledMod[]): boolean {
  const hitProjectId = hit.projectId ? normalizeModKey(hit.projectId) : ''
  const hitKeys = new Set<string>()
  for (const source of [hit.slug, hit.title]) {
    for (const alias of aliasKeys(normalizeModKey(source))) hitKeys.add(alias)
  }

  for (const mod of installed) {
    if (hitProjectId && mod.projectId && normalizeModKey(mod.projectId) === hitProjectId) return true
    const keys = installedKeys(mod)
    for (const key of hitKeys) {
      if (keys.has(key)) return true
    }
  }

  return false
}
