import { useEffect, useLayoutEffect, useRef, useState } from 'react'
import { createPortal } from 'react-dom'
import { AlertTriangle, CheckCircle2, ChevronDown, Download, FolderOpen, HardDrive, Package, RefreshCw, Search, Trash2, Upload, Video } from 'lucide-react'
import type { InstalledMod, LaunchIssue, ModrinthHit, ProfileRecord } from '../../shared/types'
import { isModrinthHitInstalled } from '../lib/modsMatching'
import { cleanupStagedFile, formatBytes, mvx, stageBrowserFile } from '../services/client'
import modrinthIcon from '../assets/modrinth.svg'
import curseforgeIcon from '../assets/curseforge.svg'

type ModSource = 'modrinth' | 'curseforge'
type ModSort = 'relevance' | 'downloads' | 'newest' | 'name'

/**
 * Minevex sort glyph family (own design, not stock icons):
 * relevance = spark star, downloads = stacked chevrons, newest = hourglass,
 * name = A over Z with a sort arrow.
 */
function SortGlyph({ kind, size = 14, className = '' }: { kind: ModSort; size?: number; className?: string }) {
  const common = {
    width: size,
    height: size,
    viewBox: '0 0 24 24',
    fill: 'none',
    stroke: 'currentColor',
    strokeWidth: 1.9,
    strokeLinecap: 'round' as const,
    strokeLinejoin: 'round' as const,
    'aria-hidden': true,
    className,
  }
  if (kind === 'relevance') {
    return (
      <svg {...common}>
        <path d="M12 3.5l1.9 6.6 6.6 1.9-6.6 1.9-1.9 6.6-1.9-6.6L3.5 12l6.6-1.9z" />
        <circle cx="12" cy="12" r="1.3" fill="currentColor" stroke="none" />
      </svg>
    )
  }
  if (kind === 'downloads') {
    return (
      <svg {...common}>
        <path d="M12 3.5v7" />
        <path d="M8.8 7.6L12 10.8l3.2-3.2" />
        <path d="M7 13.5l5 3.4 5-3.4" />
        <path d="M7 18l5 3 5-3" />
      </svg>
    )
  }
  if (kind === 'newest') {
    return (
      <svg {...common}>
        <path d="M6.5 3.5h11" />
        <path d="M6.5 20.5h11" />
        <path d="M8 3.5c0 5 4 5.6 4 8.5s-4 3.5-4 8.5" />
        <path d="M16 3.5c0 5-4 5.6-4 8.5s4 3.5 4 8.5" />
      </svg>
    )
  }
  return (
    <svg {...common}>
      <path d="M4.5 9.5l3-6 3 6" />
      <path d="M5.6 7.2h3.8" />
      <path d="M4.5 15h6l-6 5.5h6" />
      <path d="M19 4.5v13" />
      <path d="M16.6 15.2L19 17.8l2.4-2.6" />
    </svg>
  )
}

function GlassDropdown({
  label,
  valueLabel,
  icon,
  options,
  onPick,
}: {
  label: string
  valueLabel: string
  icon: React.ReactNode
  options: { id: string; label: string; icon?: React.ReactNode }[]
  onPick: (id: string) => void
}) {
  const [open, setOpen] = useState(false)
  const [pos, setPos] = useState<{ top: number; left: number; width: number }>({ top: 0, left: 0, width: 0 })
  const rootRef = useRef<HTMLDivElement>(null)
  const menuRef = useRef<HTMLDivElement>(null)

  // Portal + fixed positioning: the menu always paints above the cards below
  // (backdrop-blur cards create their own stacking contexts, so a plain
  // absolute menu gets covered no matter its z-index).
  useLayoutEffect(() => {
    if (!open) return
    const place = () => {
      const el = rootRef.current
      if (!el) return
      const r = el.getBoundingClientRect()
      const menuH = 52 + options.length * 38
      const below = r.bottom + 8
      const top = below + menuH > window.innerHeight - 8 && r.top - 8 - menuH > 8 ? r.top - 8 - menuH : below
      setPos({ top, left: r.left, width: r.width })
    }
    place()
    const onKey = (e: KeyboardEvent) => { if (e.key === 'Escape') setOpen(false) }
    const onDown = (e: MouseEvent) => {
      const t = e.target as Node
      if (rootRef.current?.contains(t) || menuRef.current?.contains(t)) return
      setOpen(false)
    }
    document.addEventListener('keydown', onKey)
    document.addEventListener('mousedown', onDown)
    window.addEventListener('resize', place)
    window.addEventListener('scroll', place, true)
    return () => {
      document.removeEventListener('keydown', onKey)
      document.removeEventListener('mousedown', onDown)
      window.removeEventListener('resize', place)
      window.removeEventListener('scroll', place, true)
    }
  }, [open, options.length])

  return (
    <div ref={rootRef} className="relative">
      <p className="mb-1.5 text-[10px] font-bold uppercase tracking-[0.14em] text-[#71717A]">{label}</p>
      <button
        type="button"
        onClick={() => setOpen(v => !v)}
        aria-haspopup="menu"
        aria-expanded={open}
        className="flex w-full items-center gap-2.5 rounded-xl border border-white/[0.12] bg-white/[0.06] px-3 py-2.5 text-left shadow-[inset_0_1px_0_rgba(255,255,255,0.06)] backdrop-blur-xl transition hover:border-[#8B5CF6]/50"
      >
        <span className="grid h-6 w-6 shrink-0 place-items-center">{icon}</span>
        <span className="min-w-0 flex-1 truncate text-xs font-semibold text-white">{valueLabel}</span>
        <ChevronDown size={14} className={`shrink-0 text-[#A1A1AA] transition-transform duration-300 ${open ? 'rotate-180' : ''}`} />
      </button>
      {open && createPortal(
        <div
          ref={menuRef}
          role="menu"
          style={{ top: pos.top, left: pos.left, width: pos.width }}
          className="animate-pop fixed z-[9999] overflow-hidden rounded-2xl border border-white/[0.12] bg-[#141417]/95 p-1.5 shadow-[0_24px_60px_-12px_rgba(0,0,0,0.75)] backdrop-blur-2xl"
        >
          {options.map(o => (
            <button
              key={o.id}
              type="button"
              role="menuitem"
              onClick={() => { onPick(o.id); setOpen(false) }}
              className="flex w-full items-center gap-2.5 rounded-xl px-2.5 py-2 text-left text-xs font-semibold text-[#E4E4E7] transition hover:bg-white/[0.08]"
            >
              {o.icon}
              <span className="flex-1">{o.label}</span>
              {valueLabel === o.label && <CheckCircle2 size={13} className="text-[#A78BFA]" />}
            </button>
          ))}
        </div>,
        document.body,
      )}
    </div>
  )
}

const MINEVEX_STACK = [
  { key: 'minevex-client-mod', name: 'Minevex Client Core', category: 'PvP' },
  { key: 'modmenu', name: 'ModMenu', category: 'Utility' },
  { key: 'fabric-api', name: 'Fabric API', category: 'Utility' },
  { key: 'cloth-config', name: 'Cloth Config', category: 'Utility' },
  { key: 'sodium-fabric', name: 'Sodium', category: 'Performance' },
  { key: 'sodium-extra', name: 'Sodium Extra', category: 'Performance' },
  { key: 'reeses-sodium-options', name: "Reese's Sodium", category: 'Visual' },
  { key: 'lithium', name: 'Lithium', category: 'Performance' },
  { key: 'ferritecore', name: 'FerriteCore', category: 'Performance' },
  { key: 'immediatelyfast', name: 'ImmediatelyFast', category: 'Performance' },
  { key: 'entityculling', name: 'EntityCulling', category: 'Performance' },
  { key: 'moreculling', name: 'MoreCulling', category: 'Performance' },
  { key: 'badoptimizations', name: 'BadOptimizations', category: 'Performance' },
  { key: 'dynamic-fps', name: 'Dynamic FPS', category: 'Performance' },
]

const MOD_CATEGORIES = ['All', 'Performance', 'PvP', 'Utility', 'Visual', 'Other'] as const
type ModCategory = (typeof MOD_CATEGORIES)[number]

function classifyModFile(fileName: string): Exclude<ModCategory, 'All'> {
  const lower = fileName.toLowerCase()
  const stackHit = MINEVEX_STACK.find(s => lower.includes(s.key))
  if (stackHit) return stackHit.category as Exclude<ModCategory, 'All'>
  if (/sodium|lithium|ferrite|cull|fast|fps|optim|krypton|starlight|noisium|c2me/.test(lower)) return 'Performance'
  if (/pvp|minevex|armor|toggle|sprint|keystroke|cps|zoom|freelook|tiptap/.test(lower)) return 'PvP'
  if (/iris|shader|cape|cosmetic|sound|anim|visual|fog|fullbright|reese|entity|model|texture/.test(lower)) return 'Visual'
  if (/modmenu|fabric-api|cloth|config|jei|rei|emi|voice|map|litematica|appleskin/.test(lower)) return 'Utility'
  return 'Other'
}

/** Browse-card style title for an installed file: Minevex stack names first,
 *  otherwise strip trailing version/platform tokens from the jar filename
 *  (e.g. cloth-config-fabric-26.3.181 -> Cloth Config, appleskin-fabric-mc26.3-3.0.10 -> Appleskin). */
function cleanInstalledName(m: InstalledMod): string {
  const lower = m.fileName.toLowerCase()
  const stackHit = MINEVEX_STACK.find(s => lower.includes(s.key))
  if (stackHit) return stackHit.name
  const base = m.name.replace(/\.(jar|zip)(\.disabled)?$/i, '')
  const droppable = (t: string) => t.length === 0 || /^v?\d/.test(t) || /^mc\d/i.test(t) || /^(fabric|forge|neoforge|quilt|minecraft)$/i.test(t)
  const parts = base.split(/[-_]+/)
  while (parts.length > 1 && droppable(parts[parts.length - 1])) parts.pop()
  const cleaned = parts.join(' ').trim()
  return cleaned ? cleaned.charAt(0).toUpperCase() + cleaned.slice(1) : m.name
}

function avatarHue(name: string): number {
  let h = 0
  for (const c of name) h = (h * 31 + c.charCodeAt(0)) >>> 0
  return h % 360
}

const FEATURED_MODPACKS = [
  { slug: 'fabulously-optimized', title: 'Fabulously Optimized' },
  { slug: 'simply-optimized', title: 'Simply Optimized' },
  { slug: 'adrenaline', title: 'Adrenaline' },
  { slug: 'additive', title: 'Additive' },
]

export default function ModsPage({
  activeProfile,
  onRefreshProfiles,
  onError,
  notify,
}: {
  activeProfile: ProfileRecord | null
  onRefreshProfiles: () => Promise<void>
  onError?: (context: string, message: string) => void
  notify: (kind: 'success' | 'error' | 'info', title: string, detail?: string) => void
}) {
  const [kind, setKind] = useState<'mod' | 'modpack' | 'resourcepack' | 'shader' | 'schematic'>('mod')
  const [tab, setTab] = useState<'installed' | 'browse'>('installed')
  const [source, setSource] = useState<ModSource>('modrinth')
  const [sort, setSort] = useState<ModSort>('relevance')
  const [category, setCategory] = useState<ModCategory>('All')
  const [query, setQuery] = useState('')
  const [hits, setHits] = useState<ModrinthHit[]>([])
  const [installed, setInstalled] = useState<InstalledMod[]>([])
  const [schematicModDetected, setSchematicModDetected] = useState<string | null>(null)
  const [directImporters, setDirectImporters] = useState<{
    id: string
    modName: string
    label: string
    targetRelDir: string
    targetAbsDir: string
    extensions: string[]
    fileCount: number
  }[]>([])
  const [importingModId, setImportingModId] = useState<string | null>(null)
  const [compatIssues, setCompatIssues] = useState<LaunchIssue[]>([])
  const [fixingCompat, setFixingCompat] = useState(false)
  const [loading, setLoading] = useState(false)
  const [loadingMore, setLoadingMore] = useState(false)
  const [offset, setOffset] = useState(0)
  const [hasMore, setHasMore] = useState(false)
  const sentinelRef = useRef<HTMLDivElement | null>(null)
  const uploadRef = useRef<HTMLInputElement>(null)
  const uploadZipRef = useRef<HTMLInputElement>(null)
  const [syncingPack, setSyncingPack] = useState(false)
  const [uploading, setUploading] = useState(false)
  const [busySlug, setBusySlug] = useState<string | null>(null)

  const detectSchematicMod = (mods: InstalledMod[]): string | null => {
    for (const m of mods) {
      const n = m.fileName.toLowerCase()
      if (!n.endsWith('.jar')) continue
      if (n.includes('litematica') || n.includes('forgematica') || n.includes('syncmatica')) return 'Litematica'
      if (n.includes('worldedit') || n.includes('fawe')) return 'WorldEdit'
      if (n.includes('axiom')) return 'Axiom'
      if (n.includes('schematica') || n.includes('schematic')) return 'Schematic Mod'
      if (n.includes('structurize')) return 'Structurize'
      if (n.includes('create')) return 'Create'
      if (n.includes('effortless')) return 'Effortless'
    }
    return null
  }

  const runAutoCompatCheck = async (notifyIfIssues = false) => {
    if (!activeProfile) return
    try {
      const issues = await mvx().launcher.preflight(activeProfile.id)
      setCompatIssues(issues)
      if (notifyIfIssues && issues.length > 0) {
        notify('error', `Auto Compatibility Check (${issues.length} Issue${issues.length === 1 ? '' : 's'})`, issues.map(i => i.title).slice(0, 3).join(' · '))
      }
    } catch {
      // ignore preflight errors when profile is incomplete
    }
  }

  const handleAutoFixCompat = async () => {
    if (!activeProfile || compatIssues.length === 0) return
    setFixingCompat(true)
    try {
      const fixable = compatIssues.filter(i => Boolean(i.fixLabel) || i.disableFiles.length > 0).map(i => i.id)
      if (fixable.length > 0) {
        const actions = await mvx().launcher.preflightFix(activeProfile.id, fixable)
        await loadInstalled()
        await runAutoCompatCheck(false)
        notify('success', 'Auto-Fixed Mod Issues', actions.join(' · ') || 'Resolved incompatible/duplicate mods.')
      }
    } catch (e) {
      notify('error', 'Auto-Fix Failed', e instanceof Error ? e.message : String(e))
    } finally {
      setFixingCompat(false)
    }
  }

  const loadInstalled = async () => {
    if (!activeProfile || kind === 'modpack') {
      setInstalled([])
      return
    }
    const list = await mvx().mods.listInstalled(activeProfile.id, kind)
    setInstalled(list)
    if (kind === 'mod') {
      setSchematicModDetected(detectSchematicMod(list))
      void runAutoCompatCheck(false)
    } else {
      const modList = await mvx().mods.listInstalled(activeProfile.id, 'mod')
      setSchematicModDetected(detectSchematicMod(modList))
    }
    try {
      const imps = await mvx().modImporters.detect(activeProfile.id)
      setDirectImporters(imps)
    } catch {
      setDirectImporters([])
    }
  }

  const handleDirectModImport = async (importerId: string, modName: string) => {
    if (!activeProfile) return
    setImportingModId(importerId)
    try {
      const res = await mvx().modImporters.importDirect(activeProfile.id, importerId)
      if (!res) return
      await loadInstalled()
      notify('success', `${modName} Imported`, `Imported ${res.count} file(s) directly into ${res.targetDir}`)
    } catch (e) {
      notify('error', `${modName} Import Failed`, e instanceof Error ? e.message : String(e))
    } finally {
      setImportingModId(null)
    }
  }

  const doSearch = async (nextOffset = 0) => {
    if (!activeProfile || kind === 'schematic') return
    if (nextOffset === 0) setLoading(true)
    else setLoadingMore(true)
    try {
      const res = source === 'curseforge'
        ? await mvx().mods.searchCurseforge({
            query,
            mcVersion: activeProfile.mcVersion,
            loader: activeProfile.modLoader,
            projectType: kind as 'mod' | 'modpack' | 'resourcepack' | 'shader',
            offset: nextOffset,
            sort,
          })
        : await mvx().mods.searchSorted({
            query,
            mcVersion: activeProfile.mcVersion,
            loader: activeProfile.modLoader,
            projectType: kind as 'mod' | 'modpack' | 'resourcepack' | 'shader',
            offset: nextOffset,
            sort,
          })
      setHits(prev => (nextOffset === 0 ? res : [...prev, ...res]))
      setOffset(nextOffset + res.length)
      setHasMore(res.length === 20)
    } catch (e) {
      const msg = e instanceof Error ? e.message : 'Network error'
      const title = source === 'curseforge' ? 'CurseForge Search Failed' : 'Modrinth Search Failed'
      notify('error', title, msg)
      onError?.(title, msg)
    } finally {
      setLoading(false)
      setLoadingMore(false)
    }
  }

  const loadMore = () => {
    if (loading || loadingMore || !hasMore) return
    void doSearch(offset)
  }

  useEffect(() => {
    if (kind === 'schematic') {
      if (tab !== 'installed') {
        setTab('installed')
        return
      }
      void loadInstalled()
      return
    }
    if (kind === 'modpack') {
      if (tab !== 'browse') {
        setTab('browse')
        return
      }
      void doSearch(0)
      return
    }
    void loadInstalled()
    if (tab === 'browse') void doSearch(0)
  }, [activeProfile?.id, kind, tab, source, sort])

  useEffect(() => {
    const node = sentinelRef.current
    if (!node || tab !== 'browse' || !hasMore || loading || loadingMore) return
    const observer = new IntersectionObserver(entries => {
      if (entries[0]?.isIntersecting) loadMore()
    }, { rootMargin: '180px' })
    observer.observe(node)
    return () => observer.disconnect()
  }, [tab, hasMore, loading, loadingMore, offset, activeProfile?.id, kind, query])

  const handleSyncMinevexPack = async () => {
    if (!activeProfile) return
    setSyncingPack(true)
    try {
      const res = await mvx().mods.deployMinevexPack(activeProfile.id)
      await loadInstalled()
      await runAutoCompatCheck(true)
      const skipped = res.skipped ?? []
      if (skipped.length > 0) {
        const detail = skipped.join('; ')
        notify(
          'error',
          res.installed.length > 0 ? 'Minevex Mods Restored With Warnings' : 'Minevex Mods Not Restored',
          res.installed.length > 0
            ? `Installed ${res.installed.length} compatible mod(s) for MC ${activeProfile.mcVersion}. Skipped: ${detail}`
            : `No compatible mods installed for MC ${activeProfile.mcVersion}. Skipped: ${detail}`
        )
        return
      }
      notify(
        'success',
        'Minevex Mods Restored',
        res.installed.length > 0
          ? `Installed ${res.installed.length} compatible mod(s) for MC ${activeProfile.mcVersion}.`
          : 'All compatible Minevex and optimization mods are already installed.'
      )
    } catch (e) {
      const msg = e instanceof Error ? e.message : 'Could not sync mods.'
      notify('error', 'Sync Failed', msg)
      onError?.('Minevex Mod Sync Failed', msg)
    } finally {
      setSyncingPack(false)
    }
  }

  const handleUploadFile = async (e: React.ChangeEvent<HTMLInputElement>, forcedKind?: 'mod' | 'resourcepack' | 'shader' | 'schematic') => {
    const files = Array.from(e.currentTarget.files ?? [])
    e.currentTarget.value = ''
    if (files.length === 0 || !activeProfile) return
    const targetKind: 'mod' | 'resourcepack' | 'shader' | 'schematic' =
      forcedKind ?? (kind === 'resourcepack' ? 'resourcepack' : kind === 'shader' ? 'shader' : kind === 'schematic' ? 'schematic' : 'mod')
    const label = targetKind === 'resourcepack' ? 'Texture Pack' : targetKind === 'shader' ? 'Shader' : targetKind === 'schematic' ? 'Schematic' : 'Mod'
    const extOk = (name: string) =>
      targetKind === 'mod' ? /\.(jar|zip)$/i.test(name)
      : targetKind === 'schematic' ? /\.(litematic|schem|schematic|nbt|zip)$/i.test(name)
      : /\.zip$/i.test(name)
    const extHint = targetKind === 'mod'
      ? 'Only .jar and .zip files are supported for mods.'
      : targetKind === 'schematic'
        ? 'Supported formats: .litematic, .schem, .schematic, .nbt, or .zip.'
        : `Only .zip files are supported for ${label.toLowerCase()}s.`
    setUploading(true)
    let okCount = 0
    const addedNames: string[] = []
    const failures: string[] = []
    try {
      for (const file of files) {
        if (!extOk(file.name)) {
          failures.push(`${file.name}: ${extHint}`)
          continue
        }
        let stagedPath: string | null = null
        try {
          const nativePath = (file as File & { path?: string }).path
          const uploadPath = nativePath || (stagedPath = await stageBrowserFile(file))
          const added = await mvx().mods.uploadFile(activeProfile.id, uploadPath, targetKind, undefined)
          addedNames.push(added)
          okCount++
        } catch (err) {
          failures.push(`${file.name}: ${err instanceof Error ? err.message : String(err)}`)
        } finally {
          if (stagedPath) void cleanupStagedFile(stagedPath)
        }
      }
      if (okCount > 0) {
        await loadInstalled()
        if (targetKind === 'mod') await runAutoCompatCheck(true)
        notify('success', `${label} Uploaded`, okCount === 1
          ? `${addedNames[0]} was added to ${activeProfile.name}.${targetKind === 'mod' ? ' It loads in game on your next Minecraft launch.' : ''}`
          : `${okCount} ${label.toLowerCase()}s added to ${activeProfile.name}.${failures.length ? ` ${failures.length} failed.` : ''}`)
      }
      if (failures.length > 0) {
        notify('error', `Upload ${label} Failed`, failures.join('\n'))
        if (okCount === 0) onError?.(`Upload ${label} Failed`, failures[0])
      }
    } finally {
      setUploading(false)
    }
  }

  const handleInstall = async (slug: string, title: string) => {
    if (!activeProfile) return
    if (isModrinthHitInstalled({ projectId: '', slug, title }, installed)) {
      notify('info', 'Already Installed', `${title} is already installed in this profile.`)
      return
    }
    setBusySlug(slug)
    try {
      if (kind === 'schematic') {
      if (tab !== 'installed') {
        setTab('installed')
        return
      }
      void loadInstalled()
      return
    }
    if (kind === 'modpack') {
        notify('info', `Installing ${title}...`, 'Downloading .mrpack archive, verifying SHA-1 hashes, and creating isolated profile.')
        const res = await mvx().mods.installModpack(slug, title)
        await onRefreshProfiles()
        notify(
          'success',
          `Modpack Ready: ${res.profile.name}`,
          `Installed ${res.modsInstalled} mod(s) and ${res.overridesExtracted} override file(s) for MC ${res.profile.mcVersion}. Set as active profile.`
        )
      } else {
        const res = await mvx().mods.install(activeProfile.id, slug, kind as 'mod' | 'resourcepack' | 'shader')
        await loadInstalled()
        if (kind === 'mod') await runAutoCompatCheck(true)
        const skipped = res.skipped ?? []
        if (skipped.length > 0) {
          const detail = skipped.join('; ')
          notify(
            'error',
            res.installed.length > 0 ? `Installed ${title} With Warnings` : `Install Skipped: ${title}`,
            res.installed.length > 0
              ? `Added ${res.installed.length} file(s). Skipped: ${detail}`
              : `No files installed. Skipped: ${detail}`
          )
          return
        }
        notify('success', `Installed ${title}`, res.installed.length ? `Added ${res.installed.length} file(s). It loads in game on your next Minecraft launch.` : 'Already installed.')
      }
    } catch (e) {
      const msg = e instanceof Error ? e.message : 'Incompatible version or download error.'
      notify('error', kind === 'modpack' ? 'Modpack Install Failed' : 'Install Failed', msg)
      onError?.(kind === 'modpack' ? `Modpack Install (${title})` : `Content Install (${title})`, msg)
    } finally {
      setBusySlug(null)
    }
  }

  if (!activeProfile) {
    return <div className="mvx-card p-10 text-center text-sm text-[#94A3B8]">Select a profile first to manage mods.</div>
  }

  const activeCount = MINEVEX_STACK.filter(item =>
    installed.some(m => m.fileName.toLowerCase().includes(item.key))
  ).length

  const filteredInstalled = installed.filter(m => {
    if (kind === 'mod' && category !== 'All' && classifyModFile(`${m.modrinthTitle ?? ''} ${m.fileName}`) !== category) return false
    // In Installed mode the search box live-filters locally (never jumps to Modrinth browse).
    if (tab === 'installed') {
      const q = query.trim().toLowerCase()
      if (q && !(m.name.toLowerCase().includes(q) || m.fileName.toLowerCase().includes(q))) return false
    }
    return true
  })

  const sortLabel = sort === 'downloads' ? 'Most downloaded' : sort === 'newest' ? 'Newest first' : sort === 'name' ? 'Name A-Z' : 'Most relevant'
  const sourceOptions = [
    { id: 'modrinth', label: 'Modrinth', icon: <img src={modrinthIcon} alt="Modrinth" className="h-4 w-4" /> },
    { id: 'curseforge', label: 'CurseForge', icon: <img src={curseforgeIcon} alt="CurseForge" className="h-4 w-4" /> },
  ]
  // Plain gray glyphs only (no colors), matching the mobile dropdown icon set.
  const sortOptions = [
    { id: 'relevance', label: 'Most relevant', icon: <SortGlyph kind="relevance" className="text-[#A1A1AA]" /> },
    { id: 'downloads', label: 'Most downloaded', icon: <SortGlyph kind="downloads" className="text-[#A1A1AA]" /> },
    { id: 'newest', label: 'Newest first', icon: <SortGlyph kind="newest" className="text-[#A1A1AA]" /> },
    { id: 'name', label: 'Name A-Z', icon: <SortGlyph kind="name" className="text-[#A1A1AA]" /> },
  ]

  return (
    <div className="mx-auto max-w-[1320px] space-y-3">
      {/* Hidden file inputs kept wired for direct Upload Mod / Zip / Texture / Shader / Schematic */}
      {kind !== 'modpack' && (
        <>
          <input
            ref={uploadRef}
            type="file"
            multiple
            accept={kind === 'mod' ? '.jar' : kind === 'schematic' ? '.litematic,.schem,.schematic,.nbt,.zip' : '.zip'}
            onChange={e => void handleUploadFile(e)}
            className="hidden"
          />
          <input
            ref={uploadZipRef}
            type="file"
            multiple
            accept=".zip"
            onChange={e => void handleUploadFile(e, 'mod')}
            className="hidden"
          />
        </>
      )}

      <div className="flex items-start gap-4">
      <div className="min-w-0 flex-1 space-y-3">
      {/* Compact source/sort dropdowns for narrow windows (panel below on wide) */}
      <div className="flex gap-2 lg:hidden">
        <div className="min-w-0 flex-1">
          <GlassDropdown
            label="Source"
            valueLabel={source === 'curseforge' ? 'CurseForge' : 'Modrinth'}
            icon={source === 'curseforge'
              ? <img src={curseforgeIcon} alt="CurseForge" className="h-4 w-4" />
              : <img src={modrinthIcon} alt="Modrinth" className="h-4 w-4" />}
            options={sourceOptions}
            onPick={id => setSource(id as ModSource)}
          />
        </div>
        <div className="min-w-0 flex-1">
          <GlassDropdown
            label="Sort by"
            valueLabel={sortLabel}
            icon={<SortGlyph kind={sort} size={15} className="text-[#A1A1AA]" />}
            options={sortOptions}
            onPick={id => setSort(id as ModSort)}
          />
        </div>
      </div>

      {/* Approved Single Ultra-Compact Toolbar Row (Leaves 80%+ viewport for spacious Mod Box Cards!) */}
      <div className="flex flex-wrap items-center gap-2.5">
        {/* Segmented Primary Switcher: Browse | Installed (N) | Packs | Textures | Shaders */}
        <div className="inline-flex items-center gap-0.5 rounded-[13px] border border-white/[0.11] bg-[#111114]/90 p-1">
          <button
            type="button"
            onClick={() => { if (kind !== 'schematic') setTab('browse') }}
            className={`rounded-[9px] px-3 py-1.5 text-xs font-semibold transition ${
              tab === 'browse' ? 'bg-white/[0.12] text-white' : 'text-[#A1A1AA] hover:text-white'
            }`}
          >
            Browse
          </button>
          <button
            type="button"
            onClick={() => { if (kind === 'modpack') { setKind('mod') } setTab('installed') }}
            className={`inline-flex items-center gap-1.5 rounded-[9px] px-3 py-1.5 text-xs font-semibold transition ${
              tab === 'installed' ? 'bg-white/[0.12] text-white' : 'text-[#A1A1AA] hover:text-white'
            }`}
          >
            <span>Installed</span>
            <span className="rounded-full bg-white/[0.10] px-1.5 py-0.2 text-[10px] font-bold text-[#D4D4D8]">
              {installed.length}
            </span>
          </button>
          <button
            type="button"
            onClick={() => { setKind('modpack'); setTab('browse') }}
            className={`rounded-[9px] px-3 py-1.5 text-xs font-semibold transition ${
              kind === 'modpack' ? 'bg-white/[0.12] text-white' : 'text-[#A1A1AA] hover:text-white'
            }`}
          >
            Packs
          </button>
          <button
            type="button"
            onClick={() => setKind('resourcepack')}
            className={`rounded-[9px] px-3 py-1.5 text-xs font-semibold transition ${
              kind === 'resourcepack' ? 'bg-white/[0.12] text-white' : 'text-[#A1A1AA] hover:text-white'
            }`}
          >
            Textures
          </button>
          <button
            type="button"
            onClick={() => setKind('shader')}
            className={`rounded-[9px] px-3 py-1.5 text-xs font-semibold transition ${
              kind === 'shader' ? 'bg-white/[0.12] text-white' : 'text-[#A1A1AA] hover:text-white'
            }`}
          >
            Shaders
          </button>
          {schematicModDetected && (
            <button
              type="button"
              onClick={() => { setKind('schematic'); setTab('installed') }}
              className={`rounded-[9px] px-3 py-1.5 text-xs font-semibold transition ${
                kind === 'schematic' ? 'bg-white/[0.12] text-white' : 'text-[#A1A1AA] hover:text-white'
              }`}
            >
              Schematics
            </button>
          )}
        </div>

        {/* Inline Search Box with Icon-Only Search Button */}
        <div className="relative flex h-10 min-w-[200px] flex-1 items-center rounded-[13px] border border-white/[0.12] bg-[#111114]/90 pl-3 pr-1.5">
          <input
            value={query}
            onChange={e => setQuery(e.target.value)}
            onKeyDown={e => {
              if (e.key === 'Enter') {
                if (tab === 'installed' && kind !== 'schematic') return // live local filter, stay in Installed
                if (tab !== 'browse' && kind !== 'schematic') setTab('browse')
                void doSearch(0)
              }
            }}
            placeholder={tab === 'installed' ? `Search installed ${kind === 'mod' ? 'mods' : `${kind}s`}...` : `Search ${source === 'curseforge' ? 'CurseForge' : 'Modrinth'} ${kind === 'mod' ? 'Fabric mods' : `${kind}s`}...`}
            className="w-full bg-transparent text-xs text-white placeholder-[#71717A] outline-none"
          />
          <button
            type="button"
            onClick={() => {
              if (tab === 'installed' && kind !== 'schematic') return // live local filter, stay in Installed
              if (tab !== 'browse' && kind !== 'schematic') setTab('browse')
              void doSearch(0)
            }}
            title={`Search (${activeProfile.mcVersion} · ${activeProfile.modLoader})`}
            aria-label="Search Modrinth"
            className="ml-2 inline-flex h-7 w-8 shrink-0 items-center justify-center rounded-[9px] bg-[#7C3AED] text-white transition hover:bg-[#8B5CF6] active:scale-95"
          >
            <Search size={14} />
          </button>
        </div>

        {/* Compact Stack / Auto-Fix Status Pill (replaces giant Optimization Stack banner!) */}
        {kind === 'mod' && activeProfile.modLoader === 'fabric' && (
          compatIssues.length > 0 ? (
            <button
              type="button"
              disabled={fixingCompat}
              onClick={() => void handleAutoFixCompat()}
              className="inline-flex h-10 items-center gap-1.5 rounded-[13px] border border-[#FB7185]/40 bg-[#2A1219] px-3 text-xs font-semibold text-[#FDA4AF] transition hover:bg-[#3A1822]"
            >
              <AlertTriangle size={13} />
              {fixingCompat ? 'Fixing...' : `Fix ${compatIssues.length}`}
            </button>
          ) : (
            <button
              type="button"
              disabled={syncingPack}
              onClick={() => void handleSyncMinevexPack()}
              title="Click to sync / restore Minevex Optimization Stack"
              className="inline-flex h-10 items-center gap-1.5 rounded-[13px] border border-[#4ADE80]/32 bg-[#14532D]/35 px-3 text-xs font-semibold text-[#BBF7D0] transition hover:bg-[#14532D]/55 disabled:opacity-60"
            >
              <CheckCircle2 size={13} className={syncingPack ? 'animate-spin' : ''} />
              {syncingPack ? 'Syncing...' : `Stack ${activeCount}/${MINEVEX_STACK.length}`}
            </button>
          )
        )}

        {/* Compact Import Button */}
        {kind !== 'modpack' && (
          <button
            type="button"
            disabled={uploading}
            onClick={() => uploadRef.current?.click()}
            onContextMenu={e => { if (kind === 'mod') { e.preventDefault(); uploadZipRef.current?.click() } }}
            title={kind === 'mod' ? 'Left-click: Import .jar · Right-click: Import mods .zip' : 'Import file'}
            className="inline-flex h-10 items-center gap-1.5 rounded-[13px] border border-white/[0.12] bg-[#111114]/90 px-3.5 text-xs font-semibold text-[#F4F4F5] transition hover:border-white/30 hover:text-white disabled:opacity-50"
          >
            <Upload size={13} className={uploading ? 'animate-pulse' : ''} />
            {uploading ? 'Importing...' : 'Import'}
          </button>
        )}
      </div>

      {/* Optional compact sub-strip ONLY when on Installed Mods (category filter) or Packs (featured quick-install) */}
      {kind === 'mod' && tab === 'installed' && (
        <div className="flex flex-wrap items-center justify-between gap-2">
          <div className="flex flex-wrap items-center gap-1">
            {MOD_CATEGORIES.map(cat => (
              <button
                key={cat}
                onClick={() => setCategory(cat)}
                className={`rounded-lg border px-2.5 py-1 text-[11px] font-semibold transition ${
                  category === cat
                    ? 'border-white/25 bg-white/[0.12] text-white'
                    : 'border-white/[0.08] bg-[#111114]/80 text-[#A1A1AA] hover:text-white'
                }`}
              >
                {cat}
              </button>
            ))}
          </div>
          {directImporters.length > 0 && (
            <div className="flex flex-wrap items-center gap-1.5">
              {directImporters.map(imp => (
                <button
                  key={imp.id}
                  disabled={importingModId === imp.id}
                  onClick={() => void handleDirectModImport(imp.id, imp.modName)}
                  className="inline-flex items-center gap-1 rounded-lg border border-white/[0.10] bg-[#111114]/85 px-2.5 py-1 text-[11px] font-semibold text-[#D4D4D8] transition hover:border-white/25 hover:text-white"
                  title={`Import files directly into ${imp.targetRelDir}/`}
                >
                  <Upload size={10} /> {imp.modName} ({imp.fileCount})
                </button>
              ))}
            </div>
          )}
        </div>
      )}

      {kind === 'modpack' && (
        <div className="flex flex-wrap items-center gap-1.5">
          <span className="mr-1 inline-flex items-center gap-1 text-[11px] font-semibold text-[#A1A1AA]">
            <Package size={12} /> Featured:
          </span>
          {FEATURED_MODPACKS.map(fp => (
            <button
              key={fp.slug}
              disabled={busySlug !== null}
              onClick={() => void handleInstall(fp.slug, fp.title)}
              className="inline-flex items-center gap-1.5 rounded-lg border border-white/[0.10] bg-[#111114]/85 px-2.5 py-1 text-[11px] font-semibold text-[#E4E4E7] transition hover:border-[#8B5CF6]/60 hover:text-white disabled:opacity-50"
            >
              <Download size={10} />
              {busySlug === fp.slug ? 'Installing...' : fp.title}
            </button>
          ))}
        </div>
      )}

      {kind !== 'mod' && kind !== 'modpack' && kind !== 'schematic' && (
        <div className="flex items-center gap-1.5">
          <button
            type="button"
            onClick={() => setTab('browse')}
            className={`rounded-lg px-2.5 py-1 text-[11px] font-semibold ${tab === 'browse' ? 'bg-white/[0.12] text-white' : 'text-[#A1A1AA]'}`}
          >
            Browse Modrinth
          </button>
          <button
            type="button"
            onClick={() => setTab('installed')}
            className={`rounded-lg px-2.5 py-1 text-[11px] font-semibold ${tab === 'installed' ? 'bg-white/[0.12] text-white' : 'text-[#A1A1AA]'}`}
          >
            Installed ({installed.length})
          </button>
        </div>
      )}

      {/* Unified Table / Clean List */}
      {tab === 'browse' ? (
        loading ? (
          <div className="mvx-card p-10 text-center text-xs text-[#94A3B8]">Searching {source === 'curseforge' ? 'CurseForge' : 'Modrinth'}...</div>
        ) : (
          <>
            <div className="grid grid-cols-1 gap-3 sm:grid-cols-2 lg:grid-cols-3">
            {hits.map(h => {
              const dlText = h.downloads >= 1_000_000
                ? `${(h.downloads / 1_000_000).toFixed(1)}M`
                : h.downloads >= 1_000
                  ? `${(h.downloads / 1_000).toFixed(1)}K`
                  : String(h.downloads)
              return (
              <div
                key={h.projectId}
                className="mvx-card flex min-h-[172px] flex-col justify-between gap-3 p-4 transition hover:-translate-y-0.5 hover:border-[#8B5CF6]/45"
              >
                {/* Top: Icon + Name + Download Icon Count, Author underneath */}
                <div className="flex items-start gap-3">
                  <div className="relative grid h-11 w-11 shrink-0 place-items-center overflow-hidden rounded-xl border border-white/[0.1] bg-[#09090B] text-[#A1A1AA]">
                    <Package size={18} />
                    {h.iconUrl ? (
                      <img
                        src={h.iconUrl}
                        alt=""
                        className="absolute inset-0 h-full w-full object-cover"
                        onError={e => { e.currentTarget.style.display = 'none' }}
                      />
                    ) : null}
                  </div>
                  <div className="min-w-0 flex-1">
                    <div className="flex items-center justify-between gap-2">
                      <h3 className="truncate text-sm font-bold text-white">{h.title}</h3>
                      <span
                        className="inline-flex shrink-0 items-center gap-1 rounded-md border border-white/[0.08] bg-white/[0.04] px-2 py-0.5 font-mono text-[10.5px] font-semibold text-[#D4D4D8]"
                        title={`${h.downloads.toLocaleString()} downloads`}
                      >
                        <Download size={11} className="text-[#A1A1AA]" />
                        {dlText}
                      </span>
                    </div>
                    <p className="mt-0.5 truncate text-[11px] font-medium text-[#A1A1AA]">by {h.author}</p>
                  </div>
                </div>

                {/* Middle: Description */}
                <p className="line-clamp-2 text-xs leading-relaxed text-[#A1A1AA]">{h.description}</p>

                {/* Category tags (mirrors Installed chips): classified + real Modrinth categories */}
                <div className="flex flex-wrap items-center gap-1.5">
                  {h.slug.startsWith('cf:') && (
                    <span className="inline-flex items-center gap-1 rounded bg-[#F16436]/15 px-1.5 py-0.5 text-[10px] font-semibold text-[#FDAA7A]">
                      <img src={curseforgeIcon} alt="" className="h-3 w-3" /> CurseForge
                    </span>
                  )}
                  <span className="rounded bg-white/[0.05] px-1.5 py-0.5 text-[10px] font-medium text-[#94A3B8]">
                    {classifyModFile(`${h.slug} ${h.title}`)}
                  </span>
                  {h.categories
                    .filter(c => !['fabric', 'forge', 'neoforge', 'quilt', 'optimization'].includes(c.toLowerCase()))
                    .slice(0, 2)
                    .map(c => (
                      <span key={c} className="capitalize rounded bg-white/[0.05] px-1.5 py-0.5 text-[10px] font-medium text-[#94A3B8]">
                        {c.replace(/-/g, ' ')}
                      </span>
                    ))}
                </div>

                {/* Bottom Right: Install Button */}
                <div className="flex items-center justify-end border-t border-white/[0.06] pt-2.5">
                  {isModrinthHitInstalled(h, installed) ? (
                    <span className="inline-flex shrink-0 items-center gap-1.5 rounded-lg border border-[#22C55E]/35 bg-[#22C55E]/15 px-3 py-1.5 text-[11px] font-semibold text-[#86EFAC]">
                      <CheckCircle2 size={12} /> Installed
                    </span>
                  ) : (
                    <button
                      disabled={busySlug === h.slug}
                      onClick={() => void handleInstall(h.slug, h.title)}
                      className="mvx-btn-primary shrink-0 px-3.5 py-1.5 text-[11px]"
                    >
                      <Download size={12} />{' '}
                      {busySlug === h.slug
                        ? kind === 'modpack' ? 'Installing...' : 'Installing...'
                        : kind === 'modpack' ? 'Install Pack' : 'Install'}
                    </button>
                  )}
                </div>
              </div>
              )
            })}
            </div>
            <div ref={sentinelRef} className="h-1" aria-hidden />
            <div className="flex justify-center pt-1">
              {hasMore ? (
                <button onClick={loadMore} disabled={loadingMore} className="mvx-btn-ghost">
                  {loadingMore ? 'Loading Next Page...' : 'Load More (Next Page)'}
                </button>
              ) : (
                hits.length > 0 && <span className="text-[11px] text-[#64748B]">All results loaded ({hits.length})</span>
              )}
            </div>
          </>
        )
      ) : filteredInstalled.length === 0 ? (
        <div className="mvx-card p-10 text-center text-xs text-[#94A3B8]">
          {installed.length === 0 ? (
            kind === 'mod'
              ? <>No mods installed in <b className="text-[#F8FAFC]">{activeProfile.name}</b> yet. Click <b>Sync Minevex Mods</b> above.</>
              : <>No {kind}s installed in <b className="text-[#F8FAFC]">{activeProfile.name}</b> yet. Add some from <b>Browse</b> above or the <b>Import</b> button.</>
          ) : (
            <>No installed mods match the <b className="text-[#F8FAFC]">{category}</b> category.</>
          )}
        </div>
      ) : (
        <div className="grid grid-cols-1 gap-3 sm:grid-cols-2 lg:grid-cols-3">
          {filteredInstalled.map(m => {
            const title = cleanInstalledName(m)
            const isMinevex = m.fileName.startsWith('minevex-client-mod')
            const hue = avatarHue(m.fileName)
            // Matched Modrinth hit (when browsed/loaded) drives BOTH the fallback icon
            // and the category chips, exactly like Browse cards: classified chip from
            // the hit's slug/title + the hit's real Modrinth categories.
            const matchedHit = hits.find(h => isModrinthHitInstalled(h, [m])) || null
            // Real Modrinth data enriched in Rust wins; browse-hit matching is only a fallback.
            const realTitle = m.modrinthTitle || matchedHit?.title || null
            const displayTitle = isMinevex ? title : (realTitle || title)
            const cat = matchedHit ? classifyModFile(`${matchedHit.slug} ${matchedHit.title}`) : classifyModFile(`${m.modrinthTitle ?? ''} ${m.fileName}`)
            const iconUrl = m.iconUrl || matchedHit?.iconUrl || null
            const realCategories = (m.categories?.length ? m.categories : matchedHit?.categories ?? [])
              .filter(c => !['fabric', 'forge', 'neoforge', 'quilt', 'optimization'].includes(c.toLowerCase()))
              .slice(0, 2)
            return (
              <div
                key={m.fileName}
                className={`mvx-card flex min-h-[172px] flex-col justify-between gap-3 p-4 transition hover:-translate-y-0.5 hover:border-[#8B5CF6]/45 ${m.enabled ? '' : 'opacity-60'}`}
              >
                {/* Top: Icon tile + Name + Size pill, filename underneath (mirrors Browse cards) */}
                <div className="flex items-start gap-3">
                  {iconUrl ? (
                    <div className="relative grid h-11 w-11 shrink-0 place-items-center overflow-hidden rounded-xl border border-white/[0.1] bg-[#09090B]">
                      <span className="text-sm font-black text-white">{title.charAt(0).toUpperCase()}</span>
                      <img
                        src={iconUrl}
                        alt=""
                        className="absolute inset-0 h-full w-full object-cover"
                        onError={e => { e.currentTarget.style.display = 'none' }}
                      />
                    </div>
                  ) : isMinevex ? (
                    <div className="grid h-11 w-11 shrink-0 place-items-center rounded-xl border border-[#8B5CF6]/40 bg-[#8B5CF6]/20 text-sm font-black text-[#C4B5FD]">V</div>
                  ) : (
                    <div
                      className="grid h-11 w-11 shrink-0 place-items-center rounded-xl border border-white/[0.1] text-sm font-black text-white"
                      style={{ background: `hsl(${hue} 45% 32%)` }}
                    >
                      {title.charAt(0).toUpperCase()}
                    </div>
                  )}
                  <div className="min-w-0 flex-1">
                    <div className="flex items-center justify-between gap-2">
                      <h3 className={`truncate text-sm font-bold ${m.enabled ? 'text-white' : 'text-zinc-500'}`}>{displayTitle}</h3>
                      <span
                        className="inline-flex shrink-0 items-center gap-1 rounded-md border border-white/[0.08] bg-white/[0.04] px-2 py-0.5 font-mono text-[10.5px] font-semibold text-[#D4D4D8]"
                        title={m.fileName}
                      >
                        <HardDrive size={11} className="text-[#A1A1AA]" />
                        {formatBytes(m.sizeBytes)}
                      </span>
                    </div>
                    <p className="mt-0.5 truncate font-mono text-[10px] text-[#94A3B8]">{m.fileName}</p>
                  </div>
                </div>

                {/* Middle: category / warning chips */}
                <div className="flex flex-wrap items-center gap-1.5">
                  {isMinevex && (
                    <span className="inline-flex items-center gap-1 rounded bg-[#8B5CF6]/20 px-1.5 py-0.5 text-[10px] font-semibold text-[#E2E8F0]">
                      <CheckCircle2 size={10} /> Minevex
                    </span>
                  )}
                  {kind === 'mod' && (
                    <span className="rounded bg-white/[0.05] px-1.5 py-0.5 text-[10px] font-medium text-[#94A3B8]">
                      {cat}
                    </span>
                  )}
                  {kind === 'mod' && realCategories
                    .map(c => (
                      <span key={c} className="capitalize rounded bg-white/[0.05] px-1.5 py-0.5 text-[10px] font-medium text-[#94A3B8]">
                        {c.replace(/-/g, ' ')}
                      </span>
                    ))}
                  {m.warning && (
                    <span className="inline-flex items-center gap-1 rounded bg-amber-500/15 px-1.5 py-0.5 text-[10px] font-semibold text-amber-300">
                      <AlertTriangle size={10} /> {m.warning}
                    </span>
                  )}
                </div>

                {/* Bottom: status pill left, toggle + delete right */}
                <div className="flex items-center justify-between gap-2 border-t border-white/[0.06] pt-2.5">
                  {m.enabled ? (
                    <span className="inline-flex shrink-0 items-center gap-1.5 rounded-lg border border-[#22C55E]/35 bg-[#22C55E]/15 px-3 py-1.5 text-[11px] font-semibold text-[#86EFAC]">
                      <CheckCircle2 size={12} /> Enabled
                    </span>
                  ) : (
                    <span className="inline-flex shrink-0 items-center gap-1.5 rounded-lg border border-white/[0.1] bg-white/[0.05] px-3 py-1.5 text-[11px] font-semibold text-[#94A3B8]">
                      Disabled
                    </span>
                  )}
                  <div className="flex items-center gap-2.5">
                    <button
                      onClick={async () => {
                        if (kind === 'modpack') return
                        await mvx().mods.toggle(activeProfile.id, m.fileName, kind)
                        await loadInstalled()
                      }}
                      aria-label="Toggle mod"
                      className={`relative h-5 w-9 rounded-full transition-colors duration-150 ${
                        m.enabled ? 'bg-[#22C55E]' : 'bg-[#8B5CF6]/20'
                      }`}
                    >
                      <span
                        className={`absolute top-0.5 h-4 w-4 rounded-full bg-white transition-transform duration-150 ${
                          m.enabled ? 'left-[18px]' : 'left-0.5'
                        }`}
                      />
                    </button>
                    <button
                      onClick={async () => {
                        if (kind === 'modpack') return
                        await mvx().mods.remove(activeProfile.id, m.fileName, kind)
                        await loadInstalled()
                        notify('info', 'Removed', m.name)
                      }}
                      className="mvx-btn-danger p-1.5"
                    >
                      <Trash2 size={13} />
                    </button>
                  </div>
                </div>
              </div>
            )
          })}
        </div>
      )}
      </div>

      {/* Right glass panel: download source + sort (replaces the old empty side space) */}
      <aside className="sticky top-4 hidden w-[248px] shrink-0 space-y-3 lg:block">
        <div className="mvx-card space-y-4 p-4 backdrop-blur-xl">
          <div>
            <h3 className="text-sm font-bold text-white">Download from</h3>
            <p className="mt-0.5 text-[11px] leading-relaxed text-[#8E8E96]">
              Builds are matched to MC {activeProfile.mcVersion} and {activeProfile.modLoader} before downloading. Duplicates and incompatible files are skipped.
            </p>
          </div>
          <GlassDropdown
            label="Source"
            valueLabel={source === 'curseforge' ? 'CurseForge' : 'Modrinth'}
            icon={source === 'curseforge'
              ? <img src={curseforgeIcon} alt="CurseForge" className="h-4 w-4" />
              : <img src={modrinthIcon} alt="Modrinth" className="h-4 w-4" />}
            options={sourceOptions}
            onPick={id => setSource(id as ModSource)}
          />
          <GlassDropdown
            label="Sort by"
            valueLabel={sortLabel}
            icon={<SortGlyph kind={sort} size={15} className="text-[#A1A1AA]" />}
            options={sortOptions}
            onPick={id => setSort(id as ModSort)}
          />
          <p className="text-[11px] leading-relaxed text-[#8E8E96]">
            {source === 'curseforge'
              ? 'CurseForge modpacks install via Import Hub. Required dependencies are downloaded with the mod.'
              : 'Required dependencies download with the mod and are verified by SHA-1.'}
          </p>
          <p className="text-[11px] leading-relaxed text-[#8E8E96]">
            Mods load when Minecraft starts, so a newly installed mod appears in game after your next launch (the Installed list here updates immediately).
          </p>
          <p className="text-[10.5px] leading-relaxed text-[#71717A]">
            Mod data and files come from Modrinth and CurseForge. Minevex is not affiliated with or endorsed by them.
          </p>
        </div>
        <div className="mvx-card p-4">
          <p className="text-[10px] font-bold uppercase tracking-[0.14em] text-[#71717A]">Profile</p>
          <p className="mt-1.5 text-xs font-semibold text-[#E4E4E7]">
            Minecraft {activeProfile.mcVersion} <span className="text-[#71717A]">·</span> {activeProfile.modLoader}
          </p>
          <p className="mt-0.5 text-[11px] text-[#8E8E96]">
            {installed.length} installed file{installed.length === 1 ? '' : 's'} in this section
          </p>
        </div>
      </aside>
      </div>
    </div>
  )
}
