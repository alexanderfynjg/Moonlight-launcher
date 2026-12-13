import { useEffect, useRef, useState } from 'react'
import {
  Blocks,
  Box,
  FolderArchive,
  FolderOpen,
  Globe,
  Image as ImageIcon,
  Layers,
  Package,
  Sparkles,
  Upload,
} from 'lucide-react'
import type { ProfileRecord } from '../../shared/types'
import { cleanupStagedFile, formatBytes, mvx, stageBrowserFile } from '../services/client'
import importBgWorlds from '../assets/import_bg_worlds.jpg'
import importBgShaders from '../assets/import_bg_shaders.jpg'
import importBgTextures from '../assets/import_bg_textures.jpg'
import importBgSchematics from '../assets/import_bg_schematics.jpg'
import importBgMods from '../assets/import_bg_mods.jpg'
import importBgControls from '../assets/import_bg_controls.jpg'

type ImportCategory = 'All' | 'Worlds & Builds' | 'Visuals' | 'Mods'

interface DirectImporter {
  id: string
  modName: string
  label: string
  targetRelDir: string
  targetAbsDir: string
  extensions: string[]
  fileCount: number
}

export default function ImportsPage({
  activeProfile,
  onRefreshProfiles,
  notify,
}: {
  activeProfile: ProfileRecord | null
  onRefreshProfiles: () => Promise<void>
  notify: (kind: 'success' | 'error' | 'info', title: string, detail?: string) => void
}) {
  const [category, setCategory] = useState<ImportCategory>('All')
  const [busyKey, setBusyKey] = useState<string | null>(null)
  const [counts, setCounts] = useState({ mod: 0, resourcepack: 0, shader: 0, schematic: 0 })
  const [directImporters, setDirectImporters] = useState<DirectImporter[]>([])
  const [worldProgress, setWorldProgress] = useState<{
    worldName: string
    percent: number
    bytesCopied: number
    totalBytes: number
    stage: string
  } | null>(null)

  const fileInputRef = useRef<HTMLInputElement>(null)
  const pendingKindRef = useRef<'mod' | 'modpack' | 'resourcepack' | 'shader' | 'schematic'>('mod')

  const loadCounts = async () => {
    if (!activeProfile) return
    try {
      const [mods, rps, shaders, schematics] = await Promise.all([
        mvx().mods.listInstalled(activeProfile.id, 'mod').catch(() => []),
        mvx().mods.listInstalled(activeProfile.id, 'resourcepack').catch(() => []),
        mvx().mods.listInstalled(activeProfile.id, 'shader').catch(() => []),
        mvx().mods.listInstalled(activeProfile.id, 'schematic').catch(() => []),
      ])
      setCounts({
        mod: mods.length,
        resourcepack: rps.length,
        shader: shaders.length,
        schematic: schematics.length,
      })
      const imps = await mvx().modImporters.detect(activeProfile.id).catch(() => [])
      setDirectImporters(imps)
    } catch {}
  }

  useEffect(() => {
    void loadCounts()
  }, [activeProfile?.id])

  useEffect(() => {
    return mvx().worlds.onProgress(p => {
      setWorldProgress(p.percent >= 100 ? null : p)
    })
  }, [])

  const handleImportWorld = async (mode: 'zip' | 'folder') => {
    if (!activeProfile) return
    setBusyKey(`world-${mode}`)
    try {
      const res = await mvx().worlds.importOffline(activeProfile.id, mode)
      if (!res) return
      setWorldProgress(null)
      notify(
        'success',
        `World Imported: ${res.worldName}`,
        `${res.filesCopied} files (${formatBytes(res.totalBytes)}) -> saves/${res.worldName}`,
      )
    } catch (e) {
      setWorldProgress(null)
      notify('error', 'World Import Failed', e instanceof Error ? e.message : String(e))
    } finally {
      setBusyKey(null)
    }
  }

  const triggerFileImport = (kind: 'mod' | 'modpack' | 'resourcepack' | 'shader' | 'schematic', accept: string) => {
    if (!activeProfile) {
      notify('error', 'No active profile', 'Create or select a profile first.')
      return
    }
    pendingKindRef.current = kind
    if (fileInputRef.current) {
      fileInputRef.current.accept = accept
      fileInputRef.current.multiple = kind !== 'modpack'
      fileInputRef.current.click()
    }
  }

  const handleFilesSelected = async (e: React.ChangeEvent<HTMLInputElement>) => {
    const files = Array.from(e.target.files ?? [])
    e.currentTarget.value = ''
    if (!files.length || !activeProfile) return
    const kind = pendingKindRef.current
    setBusyKey(kind)
    let ok = 0
    try {
      for (const file of files) {
        const staged = await stageBrowserFile(file)
        try {
          if (kind === 'modpack') {
            await mvx().profiles.importZip(staged)
            await onRefreshProfiles()
          } else {
            await mvx().mods.uploadFile(activeProfile.id, staged, kind)
          }
          ok++
        } finally {
          void cleanupStagedFile(staged)
        }
      }
      await loadCounts()
      notify('success', `Imported ${ok} ${kind}${ok === 1 ? '' : 's'}`, `Saved into ${activeProfile.name}.`)
    } catch (err) {
      notify('error', 'Import Failed', err instanceof Error ? err.message : String(err))
    } finally {
      setBusyKey(null)
    }
  }

  const handleDirectImport = async (imp: DirectImporter) => {
    if (!activeProfile) return
    setBusyKey(`direct-${imp.id}`)
    try {
      const res = await mvx().modImporters.importDirect(activeProfile.id, imp.id)
      if (!res) return
      await loadCounts()
      notify('success', `Imported into ${imp.modName}`, `${res.count} file(s) -> ${imp.targetRelDir}`)
    } catch (e) {
      notify('error', 'Import Failed', e instanceof Error ? e.message : String(e))
    } finally {
      setBusyKey(null)
    }
  }

  const cards = [
    {
      id: 'worlds',
      category: 'Worlds & Builds' as const,
      title: 'Minecraft Worlds',
      subtitle: 'Singleplayer saves (.zip or world folder)',
      target: 'saves/',
      icon: Globe,
      iconColor: '#34D399',
      bg: importBgWorlds,
      badge: 'Offline Fast Copy',
      actions: (
        <div className="flex items-center gap-1.5">
          <button
            type="button"
            disabled={busyKey !== null}
            onClick={() => void handleImportWorld('zip')}
            className="mvx-btn-primary px-3 py-1.5 text-[11px]"
          >
            <Upload size={11} /> Import ZIP
          </button>
          <button
            type="button"
            disabled={busyKey !== null}
            onClick={() => void handleImportWorld('folder')}
            className="mvx-btn-ghost px-2.5 py-1.5 text-[11px]"
          >
            <FolderOpen size={11} /> Folder
          </button>
        </div>
      ),
    },
    {
      id: 'shaders',
      category: 'Visuals' as const,
      title: 'Shader Packs',
      subtitle: 'Iris / OptiFine shaders (.zip)',
      target: 'shaderpacks/',
      icon: Sparkles,
      iconColor: '#FBBF24',
      bg: importBgShaders,
      badge: `${counts.shader} installed`,
      actions: (
        <button
          type="button"
          disabled={busyKey !== null}
          onClick={() => triggerFileImport('shader', '.zip')}
          className="mvx-btn-primary px-3 py-1.5 text-[11px]"
        >
          <Upload size={11} /> Import Shaders
        </button>
      ),
    },
    {
      id: 'resourcepacks',
      category: 'Visuals' as const,
      title: 'Texture / Resource Packs',
      subtitle: 'PvP packs, 16x/32x textures, audio packs (.zip)',
      target: 'resourcepacks/',
      icon: ImageIcon,
      iconColor: '#38BDF8',
      bg: importBgTextures,
      badge: `${counts.resourcepack} installed`,
      actions: (
        <button
          type="button"
          disabled={busyKey !== null}
          onClick={() => triggerFileImport('resourcepack', '.zip')}
          className="mvx-btn-primary px-3 py-1.5 text-[11px]"
        >
          <Upload size={11} /> Import Packs
        </button>
      ),
    },
    {
      id: 'schematics',
      category: 'Worlds & Builds' as const,
      title: 'Litematica & Schematics',
      subtitle: 'Builds for Litematica, WorldEdit, Axiom (.litematic, .schem)',
      target: 'schematics/',
      icon: Box,
      iconColor: '#22D3EE',
      bg: importBgSchematics,
      badge: `${counts.schematic} installed`,
      actions: (
        <button
          type="button"
          disabled={busyKey !== null}
          onClick={() => triggerFileImport('schematic', '.litematic,.schem,.schematic,.nbt,.bp')}
          className="mvx-btn-primary px-3 py-1.5 text-[11px]"
        >
          <Upload size={11} /> Import Schematics
        </button>
      ),
    },
    {
      id: 'mods',
      category: 'Mods' as const,
      title: 'Fabric Mods',
      subtitle: 'Add custom client or optimization mods (.jar)',
      target: 'mods/',
      icon: Blocks,
      iconColor: '#C084FC',
      bg: importBgMods,
      badge: `${counts.mod} installed`,
      actions: (
        <button
          type="button"
          disabled={busyKey !== null}
          onClick={() => triggerFileImport('mod', '.jar')}
          className="mvx-btn-primary px-3 py-1.5 text-[11px]"
        >
          <Upload size={11} /> Import JAR
        </button>
      ),
    },
    {
      id: 'modpacks',
      category: 'Mods' as const,
      title: 'Modpacks',
      subtitle: 'Import full Modrinth or ZIP modpacks (.mrpack, .zip)',
      target: 'profiles/',
      icon: FolderArchive,
      iconColor: '#A78BFA',
      bg: importBgControls,
      badge: 'New Profile',
      actions: (
        <button
          type="button"
          disabled={busyKey !== null}
          onClick={() => triggerFileImport('modpack', '.mrpack,.zip')}
          className="mvx-btn-primary px-3 py-1.5 text-[11px]"
        >
          <Upload size={11} /> Import Pack
        </button>
      ),
    },
  ]

  const visibleCards = cards.filter(c => category === 'All' || c.category === category)

  return (
    <div className="mx-auto max-w-[1120px] space-y-4">
      <input ref={fileInputRef} type="file" onChange={e => void handleFilesSelected(e)} className="hidden" />

      {/* Header */}
      <div className="mvx-card flex flex-wrap items-center justify-between gap-3 p-5">
        <div>
          <h1 className="text-lg font-bold tracking-tight text-white">Unified Import Hub</h1>
          <p className="mt-0.5 text-xs text-[#A1A1AA]">
            Import Worlds, Shaders, Texture Packs, Litematica Schematics, and Mods directly into{' '}
            <span className="font-semibold text-white">{activeProfile?.name ?? 'your active profile'}</span>.
          </p>
        </div>
        {activeProfile && (
          <button
            type="button"
            onClick={() => void mvx().window.openFolder(activeProfile.gameDir)}
            className="mvx-btn-ghost"
          >
            <FolderOpen size={13} /> Open Instance Folder
          </button>
        )}
      </div>

      {/* World Import Progress Bar */}
      {worldProgress && (
        <div className="mvx-card p-4">
          <div className="flex items-center justify-between text-xs">
            <span className="font-semibold text-white">Importing {worldProgress.worldName} ({worldProgress.stage})</span>
            <span className="font-mono text-[#A1A1AA]">{worldProgress.percent}%</span>
          </div>
          <div className="mt-2 h-1.5 w-full overflow-hidden rounded-full bg-white/10">
            <div className="h-full rounded-full bg-white transition-all" style={{ width: `${worldProgress.percent}%` }} />
          </div>
        </div>
      )}

      {/* Category Filter Pills */}
      <div className="flex flex-wrap gap-1.5">
        {(['All', 'Worlds & Builds', 'Visuals', 'Mods'] as const).map(cat => (
          <button
            key={cat}
            type="button"
            onClick={() => setCategory(cat)}
            className={`rounded-xl px-3 py-1.5 text-xs font-semibold transition ${
              category === cat
                ? 'bg-white text-[#09090B]'
                : 'border border-white/[0.08] bg-[#141417]/80 text-[#A1A1AA] hover:border-white/25 hover:text-white'
            }`}
          >
            {cat}
          </button>
        ))}
      </div>

      {/* Category Cards Grid with Generated Minecraft Artwork Backgrounds */}
      <div className="grid grid-cols-1 gap-3.5 md:grid-cols-2 lg:grid-cols-3">
        {visibleCards.map(card => {
          const Icon = card.icon
          return (
            <div
              key={card.id}
              className="group relative flex min-h-[196px] flex-col justify-between overflow-hidden rounded-2xl border border-white/[0.11] bg-[#121216] shadow-lg transition hover:border-white/[0.24]"
            >
              {/* Generated Minecraft Artwork Banner */}
              <img
                src={card.bg}
                alt={card.title}
                className="pointer-events-none absolute inset-0 h-full w-full object-cover object-center brightness-[0.82] saturate-[1.06] transition duration-300 group-hover:scale-[1.03]"
              />
              <div
                className="pointer-events-none absolute inset-0"
                style={{
                  background:
                    'linear-gradient(180deg, rgba(9,9,12,0.12) 0%, rgba(9,9,12,0.44) 44%, rgba(11,11,15,0.94) 76%, rgba(11,11,15,0.99) 100%)',
                }}
              />

              {/* Top Row: Crisp Icon Badge + Status Tag */}
              <div className="relative z-10 flex items-center justify-between p-3.5">
                <div
                  className="grid h-9 w-9 shrink-0 place-items-center rounded-xl border border-white/[0.18] bg-[#0C0C10]/80 backdrop-blur-md"
                  style={{ color: card.iconColor }}
                >
                  <Icon size={18} />
                </div>
                <span className="shrink-0 rounded-full border border-white/[0.15] bg-[#0C0C10]/75 px-2.5 py-0.5 text-[10px] font-bold tracking-wide text-[#E4E4E7] backdrop-blur-md">
                  {card.badge}
                </span>
              </div>

              {/* Bottom Info + Action Bar */}
              <div className="relative z-10 space-y-2.5 px-3.5 pb-3.5 pt-8">
                <div>
                  <h3 className="truncate text-[15px] font-extrabold text-white drop-shadow">{card.title}</h3>
                  <p className="mt-0.5 truncate text-[11px] text-[#A1A1AA]">{card.subtitle}</p>
                </div>
                <div className="flex items-center justify-between border-t border-white/[0.08] pt-2.5">
                  <span className="font-mono text-[10.5px] text-[#A1A1AA]">{card.target}</span>
                  {card.actions}
                </div>
              </div>
            </div>
          )
        })}
      </div>

      {/* Dynamic Direct Mod Importers (ReplayMod, Flashback, Axiom, etc.) */}
      {directImporters.length > 0 && (
        <div className="space-y-2.5 pt-2">
          <div className="flex items-center gap-2 text-[11px] font-semibold uppercase tracking-[0.14em] text-[#71717A]">
            <Layers size={12} /> Detected Mod-Specific Importers
          </div>
          <div className="grid grid-cols-1 gap-3 md:grid-cols-2">
            {directImporters.map(imp => (
              <div key={imp.id} className="mvx-card flex items-center justify-between gap-3 p-4">
                <div className="flex min-w-0 items-center gap-3">
                  <div className="grid h-10 w-10 shrink-0 place-items-center rounded-xl border border-white/[0.1] bg-white/[0.05] text-white">
                    <Package size={18} />
                  </div>
                  <div className="min-w-0">
                    <p className="truncate text-xs font-bold text-white">{imp.modName} — {imp.label}</p>
                    <p className="truncate font-mono text-[10.5px] text-[#A1A1AA]">
                      {imp.targetRelDir} · {imp.fileCount} files · {imp.extensions.join(', ')}
                    </p>
                  </div>
                </div>
                <button
                  type="button"
                  disabled={busyKey !== null}
                  onClick={() => void handleDirectImport(imp)}
                  className="mvx-btn-primary shrink-0 px-3 py-1.5 text-[11px]"
                >
                  <Upload size={11} /> Import
                </button>
              </div>
            ))}
          </div>
        </div>
      )}
    </div>
  )
}
