import { useEffect, useState } from 'react'
import {
  Ban,
  Blocks,
  Check,
  Cpu,
  Download,
  Globe,
  Play,
  Plus,
  RefreshCw,
  Sliders,
  Trash2,
  Upload,
} from 'lucide-react'
import type { JavaRuntimeInfo, McVersionSummary, ProfileRecord } from '../../shared/types'
import { formatBytes, mvx } from '../services/client'
import type { NavId } from '../layouts/LauncherLayout'
import mcVersion12111Bg from '../assets/mc-version-1-21-11.jpg'
import mcVersion263Bg from '../assets/mc-version-26-3.jpg'
import mcVersion1211Bg from '../assets/mc-version-1-21-1.jpg'

function versionArtwork(versionId: string): string {
  if (versionId === '26.3') return mcVersion263Bg
  if (versionId === '1.21.1') return mcVersion1211Bg
  return mcVersion12111Bg
}

type VersionFilter = 'all' | 'installed' | 'fabric'

export default function VersionsPage({
  activeProfile,
  disabledMc,
  onRefreshProfiles,
  onNav,
  notify,
}: {
  disabledMc?: Record<string, string>
  activeProfile: ProfileRecord | null
  onPlay: (server?: string | null) => void
  onRefreshProfiles: () => Promise<void>
  onNav?: (id: NavId) => void
  notify: (kind: 'success' | 'error' | 'info', title: string, detail?: string) => void
}) {
  const [versions, setVersions] = useState<McVersionSummary[]>([])
  const [filter, setFilter] = useState<VersionFilter>('all')
  const [confirmDeleteId, setConfirmDeleteId] = useState<string | null>(null)
  const [loading, setLoading] = useState(true)
  const [busyId, setBusyId] = useState<string | null>(null)
  const [downloadingId, setDownloadingId] = useState<string | null>(null)
  const [javas, setJavas] = useState<JavaRuntimeInfo[]>([])
  const [installingJavaMajor, setInstallingJavaMajor] = useState<number | null>(null)
  const [worldProgress, setWorldProgress] = useState<{
    worldName: string
    percent: number
    bytesCopied: number
    totalBytes: number
    stage: string
  } | null>(null)

  const load = async () => {
    setLoading(true)
    try {
      const list = await mvx().versions.list(false)
      setVersions(list)
    } catch (e) {
      notify('error', 'Version Manifest Error', e instanceof Error ? e.message : 'Could not fetch Mojang versions')
    } finally {
      setLoading(false)
    }
  }

  const refreshJavas = async () => {
    try {
      const list = await mvx().system.detectJava()
      setJavas(list)
    } catch {}
  }

  useEffect(() => { void load() }, [])
  useEffect(() => { void refreshJavas() }, [])

  useEffect(() => {
    return mvx().worlds.onProgress(p => {
      setWorldProgress(p.percent >= 100 ? null : p)
    })
  }, [])

  const hasJava25 = javas.some(j => j.major >= 25)
  const hasJava21 = javas.some(j => j.major >= 21)

  const manualInstallJava = async (major: number) => {
    setInstallingJavaMajor(major)
    try {
      await mvx().system.installJava(major)
      await refreshJavas()
      notify('success', `Java ${major} Ready`, `Verified Java ${major} runtime installed via Rust FastDL.`)
    } catch (e) {
      notify('error', `Java ${major} Download Failed`, e instanceof Error ? e.message : String(e))
    } finally {
      setInstallingJavaMajor(null)
    }
  }

  const blockReasonFor = (mcVersion: string) => disabledMc?.[mcVersion.trim().toLowerCase()] ?? null

  const manualDownloadVersion = async (mcVersion: string) => {
    const blocked = blockReasonFor(mcVersion)
    if (blocked) {
      notify('error', 'Version Disabled', `Minecraft ${mcVersion} is currently disabled.\n\n${blocked}`)
      return
    }
    setDownloadingId(mcVersion)
    try {
      const res = await mvx().versions.download(mcVersion, 'fabric')
      await refreshJavas()
      await load()
      notify(
        'success',
        `Minecraft ${mcVersion} Downloaded`,
        `Java ${res.javaMajor} + client + ${res.librariesDownloaded} libraries ready offline.`,
      )
    } catch (e) {
      notify('error', `Download ${mcVersion} Failed`, e instanceof Error ? e.message : String(e))
    } finally {
      setDownloadingId(null)
    }
  }

  const installFabric = async (mcVersion: string) => {
    const blocked = blockReasonFor(mcVersion)
    if (blocked) {
      notify('error', 'Version Disabled', `Minecraft ${mcVersion} is currently disabled.\n\n${blocked}`)
      return
    }
    setBusyId(mcVersion)
    try {
      const res = await mvx().versions.installFabric(mcVersion)
      await mvx().profiles.create({ name: `Minevex ${mcVersion}`, mcVersion, modLoader: 'fabric', kind: 'pvp' })
      await onRefreshProfiles()
      await load()
      notify('success', `Switched to Minecraft ${mcVersion}`, `Active profile ready with ${res.customId}`)
    } catch (e) {
      notify('error', 'Fabric Install Failed', e instanceof Error ? e.message : 'Could not install Fabric')
    } finally {
      setBusyId(null)
    }
  }

  const removeInstalled = async (id: string) => {
    try {
      await mvx().versions.deleteInstalled(id)
      await load()
      notify('info', 'Installation Removed', id)
    } catch (e) {
      notify('error', 'Delete Failed', e instanceof Error ? e.message : 'Error')
    }
  }

  const handleUploadWorld = async () => {
    if (!activeProfile) return
    try {
      const res = await mvx().worlds.importOffline(activeProfile.id, 'zip')
      if (!res) return
      setWorldProgress(null)
      notify('success', `World Imported: ${res.worldName}`, `${res.filesCopied} files (${formatBytes(res.totalBytes)}) copied offline.`)
    } catch (e) {
      setWorldProgress(null)
      notify('error', 'World Upload Failed', e instanceof Error ? e.message : String(e))
    }
  }

  // Always show 1.21.11, 26.3, and 1.21.1 (Trial Chambers)
  const supported = ['1.21.11', '26.3', '1.21.1'].map(id => {
    const found = versions.find(v => v.id === id)
    return found ?? {
      id,
      type: 'release' as const,
      releaseTime: id === '26.3' ? '2026-09-15' : id === '1.21.1' ? '2024-08-08' : '2025-12-09',
      url: '',
      installed: false,
    }
  }).filter(v => {
    if (filter === 'installed') return Boolean(v.installed)
    return true
  })

  return (
    <div className="mx-auto max-w-[1160px] space-y-4">
      {/* Compact 1-Line Approved Header */}
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div className="flex items-center gap-3.5">
          <h1 className="text-2xl font-extrabold tracking-tight text-white">Versions</h1>
          <div className="inline-flex items-center gap-1 rounded-xl border border-white/[0.10] bg-[#18181B]/85 p-1">
            {(['all', 'installed', 'fabric'] as VersionFilter[]).map(f => (
              <button
                key={f}
                type="button"
                onClick={() => setFilter(f)}
                className={`rounded-lg px-3 py-1 text-xs font-semibold capitalize transition ${
                  filter === f ? 'bg-white/[0.12] text-white' : 'text-[#A1A1AA] hover:text-white'
                }`}
              >
                {f}
              </button>
            ))}
          </div>
        </div>

        <div className="flex items-center gap-2">
          <button
            type="button"
            onClick={() => onNav?.('imports')}
            className="inline-flex h-9 items-center gap-2 rounded-xl border border-white/[0.13] bg-[#18181B]/85 px-3.5 text-xs font-semibold text-[#F4F4F5] transition hover:border-white/30 hover:text-white"
          >
            <Upload size={13} /> Import .zip
          </button>
          <button
            type="button"
            onClick={() => onNav?.('play')}
            className="inline-flex h-9 items-center gap-2 rounded-xl border border-white/[0.13] bg-[#18181B]/85 px-3.5 text-xs font-semibold text-[#F4F4F5] transition hover:border-white/30 hover:text-white"
          >
            <Plus size={14} /> New Profile
          </button>
          <button
            type="button"
            onClick={() => void load()}
            title="Refresh version list"
            className="grid h-9 w-9 place-items-center rounded-xl border border-white/[0.13] bg-[#18181B]/85 text-[#D4D4D8] transition hover:border-white/30 hover:text-white"
          >
            <RefreshCw size={13} className={loading ? 'animate-spin' : ''} />
          </button>
        </div>
      </div>

      {/* Offline World Streaming Progress Banner (only visible when actively importing) */}
      {worldProgress && (
        <div className="rounded-2xl border border-[#34D399]/40 bg-[#111114]/90 px-4 py-3">
          <div className="flex items-center justify-between text-xs">
            <span className="font-semibold text-[#6EE7B7]">
              {worldProgress.stage} {worldProgress.worldName} ({formatBytes(worldProgress.bytesCopied)} / {formatBytes(worldProgress.totalBytes)})
            </span>
            <span className="font-mono font-bold text-[#34D399]">{worldProgress.percent}%</span>
          </div>
          <div className="mt-2 h-1.5 w-full overflow-hidden rounded-full bg-white/[0.08]">
            <div className="h-full bg-[#34D399] transition-all duration-150" style={{ width: `${Math.max(2, worldProgress.percent)}%` }} />
          </div>
        </div>
      )}

      {/* Approved 3-Column Square/Portrait Box Cards Grid */}
      <div className="grid grid-cols-1 gap-4 sm:grid-cols-2 lg:grid-cols-3">
        {supported.map(v => {
          const is263 = v.id === '26.3'
          const isActive = activeProfile?.mcVersion === v.id
          const isBusy = busyId === v.id
          const isDl = downloadingId === v.id
          const blockReason = blockReasonFor(v.id)

          return (
            <article
              key={v.id}
              className={`group flex flex-col overflow-hidden rounded-[22px] bg-[#111114] shadow-[0_14px_36px_rgba(0,0,0,0.45)] transition ${
                blockReason
                  ? 'border border-rose-500/35 opacity-60 saturate-50'
                  : isActive ? 'border-[1.5px] border-[#8B5CF6]/75' : 'border border-white/[0.12] hover:border-white/25'
              }`}
            >
              {/* Real Minecraft Artwork Top Half */}
              <div className="relative h-[206px] w-full overflow-hidden bg-[#18181B]">
                <img
                  src={versionArtwork(v.id)}
                  alt={`Minecraft ${v.id}`}
                  className="h-full w-full object-cover object-center transition duration-500 group-hover:scale-105"
                />
                <div
                  className="pointer-events-none absolute inset-0"
                  style={{
                    background:
                      'linear-gradient(180deg, rgba(9,9,11,0.18) 0%, rgba(9,9,11,0) 40%, rgba(17,17,20,0.92) 92%, #111114 100%)',
                  }}
                />
                <div className="absolute inset-x-3 top-3 flex items-center justify-between">
                  {blockReason ? (
                    <span className="inline-flex items-center gap-1 rounded-full border border-rose-500/40 bg-rose-500/20 px-2.5 py-1 text-[10.5px] font-bold text-rose-100 backdrop-blur-md">
                      <Ban size={11} strokeWidth={3} /> Disabled
                    </span>
                  ) : (
                    <span className="rounded-full border border-white/[0.14] bg-[#09090B]/70 px-2.5 py-1 text-[10.5px] font-bold text-[#FAFAFA] backdrop-blur-md">
                      {is263 ? 'More FPS' : v.id === '1.21.1' ? 'Optimized' : 'Recommended'}
                    </span>
                  )}
                  {isActive ? (
                    <span className="inline-flex items-center gap-1 rounded-full border border-white/25 bg-[#7C3AED]/85 px-2.5 py-1 text-[10.5px] font-bold text-white">
                      <Check size={11} strokeWidth={3} /> Active
                    </span>
                  ) : v.installed ? (
                    <span className="inline-flex items-center gap-1 rounded-full border border-[#4ADE80]/35 bg-[#14532D]/75 px-2.5 py-1 text-[10.5px] font-bold text-[#BBF7D0] backdrop-blur-md">
                      <Check size={11} strokeWidth={3} /> Installed
                    </span>
                  ) : null}
                </div>
              </div>

              {/* Card Body */}
              <div className="flex flex-1 flex-col justify-between px-4 pb-4 pt-1">
                <div>
                  <h2 className="text-xl font-extrabold tracking-tight text-white">Minecraft {v.id}</h2>
                  <div className="mt-1 flex items-center gap-1.5 text-[11.5px] font-semibold text-[#A1A1AA]">
                    <span className="rounded border border-white/[0.14] bg-white/[0.09] px-1.5 py-0.5 text-[10.5px] font-bold text-[#E4E4E7]">
                      Fabric
                    </span>
                    <span>·</span>
                    <span>{is263 ? 'Java 25' : 'Java 21'}</span>
                    <span>·</span>
                    <span>{is263 ? 'Realms Ready' : 'Vulkan & Realms'}</span>
                  </div>
                </div>

                {blockReason && (
                  <p className="mt-2 line-clamp-2 text-[11px] leading-relaxed text-rose-200/90">{blockReason}</p>
                )}

                {/* Bottom Action Row */}
                <div className="mt-4 flex items-center gap-2">
                  {blockReason ? (
                    <button
                      type="button"
                      onClick={() => notify('error', 'Version Disabled', `Minecraft ${v.id} is currently disabled.\n\n${blockReason}`)}
                      className="inline-flex h-10 flex-1 items-center justify-center gap-1.5 rounded-xl border border-rose-500/40 bg-rose-500/15 text-xs font-bold text-rose-200 transition hover:bg-rose-500/25"
                    >
                      <Ban size={12} /> Disabled
                    </button>
                  ) : isActive ? (
                    <button
                      type="button"
                      onClick={() => onNav?.('home')}
                      className="inline-flex h-10 flex-1 items-center justify-center gap-1.5 rounded-xl border border-white/[0.16] bg-white/[0.08] text-xs font-bold text-[#FAFAFA] transition hover:bg-white/[0.12]"
                    >
                      <Check size={14} className="text-[#C4B5FD]" /> Selected
                    </button>
                  ) : (
                    <button
                      type="button"
                      disabled={isBusy}
                      onClick={() => void installFabric(v.id)}
                      className="inline-flex h-10 flex-1 items-center justify-center gap-1.5 rounded-xl border border-white/[0.18] text-xs font-bold text-white transition hover:brightness-110 disabled:opacity-55"
                      style={{ background: 'linear-gradient(135deg, #8B5CF6 0%, #7C3AED 100%)' }}
                    >
                      <Play size={12} fill="currentColor" />
                      {isBusy ? 'Preparing...' : `Use ${v.id}`}
                    </button>
                  )}

                  <button
                    type="button"
                    disabled={isDl}
                    onClick={() => void manualDownloadVersion(v.id)}
                    title={v.installed ? `Re-download ${v.id} offline files` : `Download ${v.id} offline files`}
                    className="grid h-10 w-10 shrink-0 place-items-center rounded-xl border border-white/[0.11] bg-white/[0.06] text-[#D4D4D8] transition hover:border-white/25 hover:text-white disabled:opacity-45"
                  >
                    <Download size={14} className={isDl ? 'animate-pulse text-[#C4B5FD]' : ''} />
                  </button>

                  <button
                    type="button"
                    onClick={() => onNav?.('mods')}
                    title="Manage Mods"
                    className="grid h-10 w-10 shrink-0 place-items-center rounded-xl border border-white/[0.11] bg-white/[0.06] text-[#D4D4D8] transition hover:border-white/25 hover:text-white"
                  >
                    <Blocks size={14} />
                  </button>

                  <button
                    type="button"
                    onClick={() => onNav?.('settings')}
                    title="Instance Settings"
                    className="grid h-10 w-10 shrink-0 place-items-center rounded-xl border border-white/[0.11] bg-white/[0.06] text-[#D4D4D8] transition hover:border-white/25 hover:text-white"
                  >
                    <Sliders size={14} />
                  </button>

                  {v.installed && (
                    confirmDeleteId === v.id ? (
                      <button
                        type="button"
                        onClick={() => { setConfirmDeleteId(null); void removeInstalled(v.id) }}
                        className="h-10 shrink-0 rounded-xl border border-rose-500/40 bg-rose-500/20 px-2.5 text-[11px] font-bold text-rose-200"
                      >
                        Confirm
                      </button>
                    ) : (
                      <button
                        type="button"
                        onClick={() => setConfirmDeleteId(v.id)}
                        title="Remove installed version files"
                        className="grid h-10 w-10 shrink-0 place-items-center rounded-xl border border-white/[0.11] bg-white/[0.06] text-[#A1A1AA] transition hover:border-rose-500/40 hover:text-rose-300"
                      >
                        <Trash2 size={14} />
                      </button>
                    )
                  )}
                </div>
              </div>
            </article>
          )
        })}

        {/* Card 3: Custom Instance / Import Pack Box Card */}
        <article className="flex min-h-[346px] flex-col items-center justify-center gap-3 rounded-[22px] border-[1.5px] border-dashed border-white/[0.16] bg-[#111114]/65 p-6 text-center">
          <div className="grid h-14 w-14 place-items-center rounded-2xl border border-white/[0.14] bg-white/[0.06] text-[#E4E4E7]">
            <Plus size={24} />
          </div>
          <h2 className="text-lg font-extrabold text-[#FAFAFA]">Custom Instance</h2>
          <p className="max-w-[240px] text-xs leading-relaxed text-[#A1A1AA]">
            Create a new Fabric/Vanilla profile, upload an offline world, or import a modpack .zip/.mrpack.
          </p>
          <div className="mt-2 flex w-full max-w-[260px] gap-2">
            <button
              type="button"
              onClick={() => onNav?.('play')}
              className="inline-flex h-9 flex-1 items-center justify-center rounded-xl border border-white/[0.14] bg-white/[0.08] text-xs font-bold text-[#FAFAFA] transition hover:bg-white/[0.14]"
            >
              New Profile
            </button>
            <button
              type="button"
              onClick={() => onNav?.('imports')}
              className="inline-flex h-9 flex-1 items-center justify-center rounded-xl border border-white/[0.14] bg-white/[0.08] text-xs font-bold text-[#FAFAFA] transition hover:bg-white/[0.14]"
            >
              Import Pack
            </button>
          </div>
          {activeProfile && (
            <button
              type="button"
              onClick={() => void handleUploadWorld()}
              className="inline-flex items-center gap-1.5 text-[11px] font-semibold text-[#A1A1AA] transition hover:text-white"
            >
              <Globe size={12} /> Upload Offline World (.zip)
            </button>
          )}
        </article>
      </div>

      {/* Compact Single-Line JVM Runtime Footer Strip (keeps FastDL controls without crowding the top!) */}
      <div className="flex flex-wrap items-center justify-between gap-3 rounded-2xl border border-white/[0.09] bg-[#111114]/80 px-4 py-2.5">
        <div className="flex flex-wrap items-center gap-2 text-xs">
          <Cpu size={14} className="text-[#A1A1AA]" />
          <span className="font-semibold text-[#E4E4E7]">Runtimes:</span>
          <span className={`rounded-md px-2 py-0.5 font-mono text-[10.5px] font-semibold ${hasJava21 ? 'bg-emerald-500/15 text-emerald-300' : 'bg-white/[0.07] text-[#A1A1AA]'}`}>
            Java 21 {hasJava21 ? '✓' : 'Missing'}
          </span>
          <span className={`rounded-md px-2 py-0.5 font-mono text-[10.5px] font-semibold ${hasJava25 ? 'bg-emerald-500/15 text-emerald-300' : 'bg-amber-500/15 text-amber-300'}`}>
            Java 25 {hasJava25 ? '✓' : 'Missing'}
          </span>
        </div>
        <div className="flex items-center gap-2">
          <button
            type="button"
            disabled={installingJavaMajor !== null}
            onClick={() => void manualInstallJava(21)}
            className="rounded-lg border border-white/[0.12] bg-white/[0.06] px-2.5 py-1 text-[11px] font-semibold text-[#E4E4E7] transition hover:bg-white/[0.12] disabled:opacity-50"
          >
            {installingJavaMajor === 21 ? 'Installing...' : hasJava21 ? 'Reinstall Java 21' : 'Install Java 21'}
          </button>
          <button
            type="button"
            disabled={installingJavaMajor !== null}
            onClick={() => void manualInstallJava(25)}
            className="rounded-lg border border-white/[0.12] bg-white/[0.06] px-2.5 py-1 text-[11px] font-semibold text-[#E4E4E7] transition hover:bg-white/[0.12] disabled:opacity-50"
          >
            {installingJavaMajor === 25 ? 'Installing...' : hasJava25 ? 'Reinstall Java 25' : 'Install Java 25'}
          </button>
        </div>
      </div>
    </div>
  )
}
