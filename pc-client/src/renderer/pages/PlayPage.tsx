import { useEffect, useRef, useState } from 'react'
import { FolderOpen, Globe, Play, Plus, Save, Search, SlidersHorizontal, Square, Trash2, Upload } from 'lucide-react'
import type { LaunchStatus, ModLoader, ProfileRecord } from '../../shared/types'
import { JVM_STARTUP_PRESETS, POPULAR_MC_VERSIONS } from '../../shared/constants'
import { cleanupStagedFile, formatBytes, formatPlayTime, mvx, stageBrowserFile } from '../services/client'
import MinecraftIcon, { MC_ICONS, getProfileMcIcon, setProfileMcIcon, type McIconId } from '../components/MinecraftIcon'
import mcVersion12111Bg from '../assets/mc-version-1-21-11.jpg'
import mcVersion263Bg from '../assets/mc-version-26-3.jpg'
import mcVersion1211Bg from '../assets/mc-version-1-21-1.jpg'

function maxUsableRamMb(totalRamMb: number): number {
  const reserveMb = Math.max(1536, Math.floor(totalRamMb / 4))
  return Math.max(1024, Math.floor((totalRamMb - reserveMb) / 256) * 256)
}

const KIND_TINT: Record<string, string> = {
  pvp: 'bg-[#141417]',
  performance: 'from-[#22C55E]/35 via-[#18181B]/85 to-[#18181B]',
  survival: 'from-[#38BDF8]/35 via-[#18181B]/85 to-[#18181B]',
  vanilla: 'from-slate-600/35 via-[#18181B]/85 to-[#18181B]',
  custom: 'bg-[#141417]',
}

export default function PlayPage({
  profiles,
  activeProfile,
  launchStatus,
  onRefresh,
  onSelectProfile,
  onPlay,
  onStop,
  notify,
}: {
  profiles: ProfileRecord[]
  activeProfile: ProfileRecord | null
  launchStatus: LaunchStatus
  logs: string[]
  onRefresh: () => Promise<void>
  onSelectProfile: (id: string) => void
  onPlay: (server?: string | null) => void
  onStop: () => void
  notify: (kind: 'success' | 'error' | 'info', title: string, detail?: string) => void
}) {
  const [draft, setDraft] = useState<ProfileRecord | null>(activeProfile)
  const [search, setSearch] = useState('')
  const [creating, setCreating] = useState(false)
  const [newName, setNewName] = useState('')
  const [newVer, setNewVer] = useState('26.3')
  const [newLoader, setNewLoader] = useState<ModLoader>('fabric')
  const [mcVersions] = useState<string[]>(['26.3', '1.21.11', '1.21.1'])
  const [maxRamMb, setMaxRamMb] = useState<number | null>(null)
  const [, setIconTick] = useState(0)
  const zipInputRef = useRef<HTMLInputElement>(null)
  const [importingZip, setImportingZip] = useState(false)
  const [worldMenuProfileId, setWorldMenuProfileId] = useState<string | null>(null)
  const [worldProgress, setWorldProgress] = useState<{
    worldName: string
    percent: number
    bytesCopied: number
    totalBytes: number
    stage: string
  } | null>(null)

  useEffect(() => {
    return mvx().worlds.onProgress(p => {
      setWorldProgress(p.percent >= 100 ? null : p)
    })
  }, [])

  const handleUploadWorld = async (profileId: string, mode: 'zip' | 'folder') => {
    setWorldMenuProfileId(null)
    try {
      const res = await mvx().worlds.importOffline(profileId, mode)
      if (!res) return
      setWorldProgress(null)
      const sec = (res.elapsedMs / 1000).toFixed(1)
      notify(
        'success',
        `World Imported: ${res.worldName}`,
        `${res.filesCopied} files (${formatBytes(res.totalBytes)}) copied offline in ${sec}s -> saves/${res.worldName}`,
      )
    } catch (err) {
      setWorldProgress(null)
      notify('error', 'Upload World Failed', err instanceof Error ? err.message : String(err))
    }
  }

  const handleImportProfileZip = async (e: React.ChangeEvent<HTMLInputElement>) => {
    const file = e.currentTarget.files?.[0]
    e.currentTarget.value = ''
    if (!file) return
    if (!/\.zip$/i.test(file.name)) {
      notify('error', 'Invalid File', 'Only .zip archives are supported for Profile Upload.')
      return
    }
    setImportingZip(true)
    let stagedPath: string | null = null
    try {
      const nativePath = (file as File & { path?: string }).path
      const importPath = nativePath || (stagedPath = await stageBrowserFile(file))
      const res = await mvx().profiles.importZip(importPath, undefined)
      await onRefresh()
      onSelectProfile(res.profile.id)
      notify(
        'success',
        'Profile Imported (.zip)',
        `${res.profile.name} (${res.profile.mcVersion}) · ${res.filesExtracted} files (${res.modsCount} mods, ${res.resourcePacksCount} texture packs).`,
      )
    } catch (err) {
      notify('error', 'Profile Import Failed', err instanceof Error ? err.message : String(err))
    } finally {
      if (stagedPath) void cleanupStagedFile(stagedPath)
      setImportingZip(false)
    }
  }

  const handleSelectIcon = (profileId: string, icon: McIconId) => {
    setProfileMcIcon(profileId, icon)
    setIconTick(v => v + 1)
  }

  useEffect(() => { setDraft(activeProfile) }, [activeProfile])

  useEffect(() => {
    void mvx().system.metrics().then(m => {
      if (m.totalMemMb > 0) {
        const limit = maxUsableRamMb(m.totalMemMb)
        setMaxRamMb(limit)
        setDraft(current => current && current.ramMb > limit ? { ...current, ramMb: limit } : current)
      }
    }).catch(() => {})
  }, [])

  const handleSave = async () => {
    if (!draft) return
    await mvx().profiles.save(draft)
    await onRefresh()
    notify('success', 'Profile Saved', `${draft.name} (${draft.mcVersion}) updated.`)
  }

  const handleCreate = async () => {
    if (!newName.trim()) return
    try {
      await mvx().profiles.create({ name: newName.trim(), mcVersion: newVer, modLoader: newLoader, kind: 'custom' })
      setNewName('')
      setCreating(false)
      await onRefresh()
      notify('success', 'Profile Created', `${newName} is ready to play.`)
    } catch (e) {
      notify('error', 'Create Failed', e instanceof Error ? e.message : 'Invalid profile name.')
    }
  }

  const filtered = profiles.filter(p =>
    p.name.toLowerCase().includes(search.toLowerCase()) ||
    p.mcVersion.includes(search) ||
    p.modLoader.includes(search.toLowerCase())
  )

  const isRunning = launchStatus.state === 'running'
  const isBusy =
    launchStatus.state === 'preparing' ||
    launchStatus.state === 'downloading' ||
    launchStatus.state === 'launching'
  const ramLimitMb = maxRamMb ?? Math.max(1024, draft?.ramMb ?? 1024)
  const ramPct = draft ? Math.round((draft.ramMb / ramLimitMb) * 100) : 0

  return (
    <div className="mx-auto max-w-[1220px] space-y-5">
      {/* Header + Search */}
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div>
          <h1 className="text-lg font-bold text-[#F8FAFC]">Play &amp; Profiles</h1>
          <p className="text-xs text-[#94A3B8]">Configure Minecraft versions, mod loaders, RAM allocation, and isolated launch profiles.</p>
        </div>
        <div className="flex items-center gap-2">
          <div className="relative">
            <Search size={13} className="pointer-events-none absolute left-3 top-1/2 -translate-y-1/2 text-[#94A3B8]" />
            <input
              value={search}
              onChange={e => setSearch(e.target.value)}
              placeholder="Search profiles..."
              className="mvx-input w-56 py-1.5 pl-9 text-xs"
            />
          </div>
          <input
            ref={zipInputRef}
            type="file"
            accept=".zip"
            onChange={e => void handleImportProfileZip(e)}
            className="hidden"
          />
          <button
            disabled={importingZip}
            onClick={() => zipInputRef.current?.click()}
            className="mvx-btn-ghost"
            title="Upload a Minecraft profile archive (.zip only) and auto-extract it into a new profile"
          >
            <Upload size={14} className={importingZip ? 'animate-pulse' : ''} />
            {importingZip ? 'Extracting...' : 'Upload Profile (.zip)'}
          </button>
          <button onClick={() => setCreating(v => !v)} className="mvx-btn-primary">
            <Plus size={14} /> New Profile
          </button>
        </div>
      </div>

      {/* Live Launch Progress or Error Banner */}
      {(isBusy || launchStatus.state === 'crashed') && (
        <div className={`mvx-card px-4 py-3 ${launchStatus.state === 'crashed' ? 'border-rose-500/40' : 'border-[#8B5CF6]/70'}`}>
          <div className="flex items-center justify-between gap-3 text-xs">
            <span className={launchStatus.state === 'crashed' ? 'font-medium text-rose-400' : 'font-medium text-[#F8FAFC]'}>
              {launchStatus.message}
            </span>
            {isBusy && (
              <span className="font-mono font-semibold tabular-nums text-[#38BDF8]">{launchStatus.progress}%</span>
            )}
          </div>
          {isBusy && (
            <div className="mt-2 h-1.5 w-full overflow-hidden rounded-full bg-white/[0.08]">
              <div className="h-full bg-gradient-to-r from-[#8B5CF6] to-[#38BDF8] transition-all duration-200" style={{ width: `${Math.max(4, launchStatus.progress)}%` }} />
            </div>
          )}
        </div>
      )}

      {/* Create Profile Bar */}
      {creating && (
        <div className="animate-pop mvx-card grid gap-3 p-4 sm:grid-cols-4">
          <input
            value={newName}
            onChange={e => setNewName(e.target.value)}
            placeholder="Profile name (e.g. Crystal PvP)"
            className="mvx-input text-xs sm:col-span-2"
            autoFocus
          />
          <select value={newVer} onChange={e => setNewVer(e.target.value)} className="mvx-input text-xs">
            {mcVersions.map(v => <option key={v} value={v}>Minecraft {v}</option>)}
          </select>
          <div className="flex gap-2">
            <select value={newLoader} onChange={e => setNewLoader(e.target.value as ModLoader)} className="mvx-input flex-1 text-xs">
              <option value="fabric">Fabric</option>
              <option value="vanilla">Vanilla</option>
              <option value="forge">Forge</option>
              <option value="neoforge">NeoForge</option>
            </select>
            <button onClick={() => void handleCreate()} className="mvx-btn-primary">Create</button>
          </div>
        </div>
      )}

      {/* Offline World Streaming Progress Banner */}
      {worldProgress && (
        <div className="mvx-card border-[#34D399]/40 px-4 py-3">
          <div className="flex items-center justify-between text-xs">
            <span className="font-semibold text-[#6EE7B7]">
              {worldProgress.stage} {worldProgress.worldName} ({formatBytes(worldProgress.bytesCopied)} / {formatBytes(worldProgress.totalBytes)})
            </span>
            <span className="font-mono font-bold text-[#34D399]">{worldProgress.percent}%</span>
          </div>
          <div className="mt-2 h-1.5 w-full overflow-hidden rounded-full bg-white/[0.08]">
            <div className="h-full bg-gradient-to-r from-[#34D399] to-[#38BDF8] transition-all duration-150" style={{ width: `${Math.max(2, worldProgress.percent)}%` }} />
          </div>
        </div>
      )}

      {/* Rich Atmospheric Profile Cards Grid */}
      <div className="grid gap-3.5 sm:grid-cols-2 lg:grid-cols-4">
        {filtered.map(p => {
          const supported = p.mcVersion === '1.21.11' || p.mcVersion === '26.3' || p.mcVersion === '1.21.1'
          const active = supported && p.id === activeProfile?.id
          const tint = KIND_TINT[p.kind] ?? KIND_TINT.custom
          return (
            <div
              key={p.id}
              onClick={() => {
                if (!supported) {
                  notify('info', 'Version Disabled', `MC ${p.mcVersion} is disabled. Supported versions: Minecraft 26.3, 1.21.11, and 1.21.1.`)
                  return
                }
                onSelectProfile(p.id)
              }}
              className={`group overflow-visible rounded-2xl border transition-all duration-150 ${
                !supported
                  ? 'cursor-not-allowed border-white/[0.06] bg-[#141417]/80 opacity-45'
                  : active
                    ? 'cursor-pointer border-[#8B5CF6]/75 bg-[#141417]/90 shadow-[0_8px_28px_rgba(139,92,246,0.18)] hover:-translate-y-0.5'
                    : 'cursor-pointer border-white/[0.09] bg-[#141417]/85 hover:-translate-y-0.5 hover:border-white/[0.22]'
              }`}
            >
              {/* Real Minecraft Version Artwork Box Header */}
              <div className="relative h-24 overflow-hidden rounded-t-2xl px-3.5 py-3">
                <img
                  src={p.mcVersion === '26.3' ? mcVersion263Bg : p.mcVersion === '1.21.1' ? mcVersion1211Bg : mcVersion12111Bg}
                  alt=""
                  className="pointer-events-none absolute inset-0 h-full w-full object-cover opacity-70 transition-transform duration-300 group-hover:scale-105"
                />
                <div
                  className="pointer-events-none absolute inset-0"
                  style={{ background: 'linear-gradient(180deg, rgba(9,9,11,0.22) 0%, rgba(20,20,23,0.94) 100%)' }}
                />
                <div className="relative z-10 flex items-start justify-between gap-2">
                  <span className="rounded-full border border-white/15 bg-[#09090B]/75 px-2.5 py-0.5 font-mono text-[10px] font-semibold capitalize text-white backdrop-blur-md">
                    {p.modLoader} {p.mcVersion}
                  </span>
                  {!supported && (
                    <span className="rounded bg-rose-500/20 px-2 py-0.5 text-[9.5px] font-semibold text-rose-300 backdrop-blur-sm">
                      Disabled · 26.3 / 1.21.11 / 1.21.1
                    </span>
                  )}
                </div>
              </div>

              {/* Card Body */}
              <div className="space-y-3 px-3.5 pb-3.5 pt-2">
                <div className="flex items-center gap-2.5">
                  <MinecraftIcon icon={getProfileMcIcon(p.id, p.kind)} size={28} />
                  <div className="min-w-0 flex-1">
                    <p className="truncate text-sm font-bold text-white">{p.name}</p>
                    <p className="mt-0.5 font-mono text-[10px] tabular-nums text-[#64748B]">
                      {supported
                        ? `${(p.ramMb / 1024).toFixed(1)} GB RAM · ${formatPlayTime(p.playTimeSeconds)} played`
                        : 'Disabled · Only MC 26.3 / 1.21.11 / 1.21.1 supported'}
                    </p>
                  </div>
                </div>

                <div className="relative flex gap-1.5">
                  <button
                    disabled={!supported}
                    onClick={e => {
                      e.stopPropagation()
                      if (!supported) return
                      onSelectProfile(p.id)
                      onPlay(null)
                    }}
                    className={
                      !supported
                        ? 'mvx-btn-ghost flex-1 cursor-not-allowed py-1.5 text-[11px] opacity-60'
                        : active
                          ? 'mvx-btn-primary flex-1 py-1.5 text-[11px]'
                          : 'mvx-btn-ghost flex-1 py-1.5 text-[11px]'
                    }
                  >
                    <Play size={11} fill="currentColor" /> {supported ? 'Play' : 'Disabled'}
                  </button>
                  <button
                    onClick={e => { e.stopPropagation(); void mvx().window.openFolder(p.gameDir) }}
                    className="mvx-btn-ghost px-2.5 py-1.5 text-[11px]"
                    title="Open profile folder"
                  >
                    <FolderOpen size={12} />
                  </button>
                  {supported && (
                    <button
                      disabled={Boolean(worldProgress)}
                      onClick={e => {
                        e.stopPropagation()
                        setWorldMenuProfileId(prev => prev === p.id ? null : p.id)
                      }}
                      className="mvx-btn-ghost border-[#34D399]/30 bg-[#34D399]/10 px-2.5 py-1.5 text-[11px] text-[#6EE7B7] hover:bg-[#34D399]/20"
                      title="Upload World (Offline Rust fast importer — .zip or folder, 2GB+)"
                    >
                      <Globe size={12} />
                    </button>
                  )}
                  {worldMenuProfileId === p.id && (
                    <div
                      onClick={e => e.stopPropagation()}
                      className="animate-pop absolute right-0 top-full z-50 mt-1.5 w-48 rounded-xl border border-[#27272A] bg-[#18181B] p-1.5 shadow-2xl"
                    >
                      <button
                        onClick={() => void handleUploadWorld(p.id, 'zip')}
                        className="flex w-full items-center gap-2 rounded-lg px-2.5 py-1.5 text-left text-[11px] text-white hover:bg-white/[0.06]"
                      >
                        <Globe size={12} className="text-[#34D399]" /> Upload World (.zip)
                      </button>
                      <button
                        onClick={() => void handleUploadWorld(p.id, 'folder')}
                        className="flex w-full items-center gap-2 rounded-lg px-2.5 py-1.5 text-left text-[11px] text-white hover:bg-white/[0.06]"
                      >
                        <FolderOpen size={12} className="text-[#38BDF8]" /> Upload World Folder
                      </button>
                    </div>
                  )}
                </div>
              </div>
            </div>
          )
        })}
      </div>

      {/* Spacious Selected Profile Editor */}
      {draft && (
        <div className="mvx-card overflow-hidden">
          <div className="flex flex-wrap items-center justify-between gap-3 border-b border-white/[0.06] bg-[#141417] px-5 py-3.5">
            <div className="flex items-center gap-2.5">
              <SlidersHorizontal size={15} className="text-[#94A3B8]" />
              <div>
                <h2 className="text-sm font-bold text-[#F8FAFC]">Configure: {draft.name}</h2>
                <p className="font-mono text-[10px] text-[#94A3B8]">{draft.gameDir}</p>
              </div>
            </div>
            <div className="flex items-center gap-2">
              <button onClick={() => void handleSave()} className="mvx-btn-ghost py-1.5">
                <Save size={13} /> Save Changes
              </button>
              {profiles.length > 1 && (
                <button
                  onClick={async () => { await mvx().profiles.remove(draft.id); await onRefresh(); notify('info', 'Profile Deleted', draft.name) }}
                  className="mvx-btn-danger px-2.5 py-1.5"
                  title="Delete profile"
                >
                  <Trash2 size={13} />
                </button>
              )}
              {isRunning ? (
                <button onClick={onStop} className="mvx-btn bg-rose-600 py-1.5 text-white hover:bg-rose-500">
                  <Square size={12} fill="currentColor" /> Stop
                </button>
              ) : (
                <button onClick={() => onPlay(null)} className="mvx-btn-primary py-1.5">
                  <Play size={12} fill="currentColor" /> Launch
                </button>
              )}
            </div>
          </div>

          <div className="grid gap-5 p-5 md:grid-cols-2">
            {/* Left Column: Core Profile Fields */}
            <div className="space-y-4">
              <label className="block text-xs font-medium text-[#94A3B8]">
                Profile Name
                <input
                  value={draft.name}
                  onChange={e => setDraft({ ...draft, name: e.target.value })}
                  className="mvx-input mt-1.5 w-full text-xs"
                />
              </label>

              <div>
                <span className="block text-xs font-medium text-[#94A3B8]">Minecraft Profile Icon</span>
                <div className="mt-1.5 flex flex-wrap gap-1.5">
                  {MC_ICONS.map(item => {
                    const selected = getProfileMcIcon(draft.id, draft.kind) === item.id
                    return (
                      <button
                        key={item.id}
                        type="button"
                        onClick={() => handleSelectIcon(draft.id, item.id)}
                        title={item.label}
                        className={`flex items-center gap-1.5 rounded-lg border px-2 py-1 text-[11px] font-medium transition ${
                          selected
                            ? 'border-[#8B5CF6]/70 bg-[#8B5CF6]/20 text-white'
                            : 'border-white/[0.08] bg-[#141417] text-[#94A3B8] hover:text-white'
                        }`}
                      >
                        <MinecraftIcon icon={item.id} size={18} />
                        <span>{item.label.split(' ')[0]}</span>
                      </button>
                    )
                  })}
                </div>
              </div>

              <div className="grid grid-cols-2 gap-3">
                <label className="block text-xs font-medium text-[#94A3B8]">
                  Minecraft Version
                  <select
                    value={draft.mcVersion === '26.3' ? '26.3' : draft.mcVersion === '1.21.1' ? '1.21.1' : '1.21.11'}
                    onChange={e => setDraft({ ...draft, mcVersion: e.target.value })}
                    className="mvx-input mt-1.5 w-full text-xs"
                  >
                    <option value="26.3">26.3 (Latest · Java 25)</option>
                    <option value="1.21.11">1.21.11 (Minevex Core + PvP)</option>
                    <option value="1.21.1">1.21.1 (Trial Chambers · Synced Stack)</option>
                  </select>
                </label>

                <label className="block text-xs font-medium text-[#94A3B8]">
                  Mod Loader
                  <select
                    value={draft.modLoader}
                    onChange={e => setDraft({ ...draft, modLoader: e.target.value as ModLoader })}
                    className="mvx-input mt-1.5 w-full text-xs"
                  >
                    <option value="fabric">Fabric (Recommended)</option>
                    <option value="vanilla">Vanilla</option>
                    <option value="forge">Forge</option>
                    <option value="neoforge">NeoForge</option>
                  </select>
                </label>
              </div>

              <label className="block text-xs font-medium text-[#94A3B8]">
                Renderer
                <select
                  value={draft.renderer ?? 'auto'}
                  onChange={e => setDraft({ ...draft, renderer: e.target.value === 'auto' ? null : e.target.value })}
                  className="mvx-input mt-1.5 w-full text-xs"
                >
                  <option value="auto">Auto</option>
                  <option value="vulkan">Vulkan (Zink)</option>
                </select>
                <span className="mt-1 block text-[11px] text-[#64748B]">
                  Vulkan routes rendering through Mesa Zink when the driver is available.
                </span>
              </label>

              <div className="space-y-1.5">
                <div className="flex flex-wrap items-center justify-between gap-2">
                  <span className="text-xs font-medium text-[#94A3B8]">Optimized JVM Startup Flags</span>
                  <div className="flex flex-wrap gap-1">
                    {([
                      ['universal', JVM_STARTUP_PRESETS.universal],
                      ['lowEnd', JVM_STARTUP_PRESETS.lowEnd],
                      ['highRam', JVM_STARTUP_PRESETS.highRam],
                    ] as const).map(([key, preset]) => (
                      <button
                        key={key}
                        type="button"
                        onClick={() => setDraft({ ...draft, jvmArgs: preset.flags })}
                        title={preset.summary}
                        className={`rounded border px-2 py-0.5 text-[10px] font-medium transition ${
                          draft.jvmArgs.trim() === preset.flags
                            ? 'border-[#8B5CF6]/70 bg-[#8B5CF6]/20 text-[#F8FAFC]'
                            : 'border-white/[0.08] bg-[#141417] text-[#94A3B8] hover:text-[#F8FAFC]'
                        }`}
                      >
                        {preset.label}
                      </button>
                    ))}
                  </div>
                </div>
                <textarea
                  rows={3}
                  value={draft.jvmArgs}
                  onChange={e => setDraft({ ...draft, jvmArgs: e.target.value })}
                  className="mvx-input w-full resize-none font-mono text-[11px] leading-relaxed"
                />
                <p className="text-[11px] text-[#64748B]">
                  Automatically adapts GC threads, heap region size, and Java 8/17/21 compatibility for any PC.
                </p>
              </div>
            </div>

            {/* Right Column: Memory & Window */}
            <div className="space-y-4">
              <div className="rounded-md border border-white/[0.06] bg-[#141417] p-3.5">
                <div className="flex items-center justify-between text-xs">
                  <span className="font-medium text-[#94A3B8]">Maximum RAM Allocation</span>
                  <span className="font-mono font-semibold tabular-nums text-white">
                    {(Math.min(draft.ramMb, ramLimitMb) / 1024).toFixed(1)} GB / {(ramLimitMb / 1024).toFixed(1)} GB Max
                  </span>
                </div>
                <input
                  type="range"
                  min={1024}
                  max={ramLimitMb}
                  step={256}
                  value={Math.min(draft.ramMb, ramLimitMb)}
                  onChange={e => setDraft({ ...draft, ramMb: Number(e.target.value) })}
                  className="mt-3 w-full accent-[#8B5CF6]"
                />
                <p className={`mt-1.5 text-[11px] ${ramPct > 75 ? 'text-amber-400' : 'text-[#64748B]'}`}>
                  {ramPct > 75
                    ? `High allocation (${ramPct}% of system RAM). 2.0 to 4.0 GB keeps Windows smooth.`
                    : 'The maximum reserves memory for Windows. The launcher may lower the game heap if free RAM is low.'}
                </p>
              </div>

              <div className="flex items-end gap-3">
                <label className="flex-1 text-xs font-medium text-[#94A3B8]">
                  Window Resolution (Width x Height)
                  <div className="mt-1.5 flex gap-2">
                    <input
                      type="number"
                      value={draft.resolutionWidth}
                      onChange={e => setDraft({ ...draft, resolutionWidth: Number(e.target.value) || 1280 })}
                      className="mvx-input w-full font-mono text-xs"
                    />
                    <input
                      type="number"
                      value={draft.resolutionHeight}
                      onChange={e => setDraft({ ...draft, resolutionHeight: Number(e.target.value) || 720 })}
                      className="mvx-input w-full font-mono text-xs"
                    />
                  </div>
                </label>

              </div>
            </div>
          </div>
        </div>
      )}
    </div>
  )
}
