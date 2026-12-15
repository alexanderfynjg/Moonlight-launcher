import { useEffect, useState } from 'react'
import { invoke } from '@tauri-apps/api/core'
import {
  AlertTriangle,
  ChevronDown,
  Cpu,
  Download,
  DownloadCloud,
  EyeOff,
  FolderOpen,
  Gamepad2,
  PawPrint,
  RefreshCw,
  Rocket,
  Save,
  ScrollText,
  ShieldCheck,
  Trash2,
  UserCheck,
} from 'lucide-react'
import type { JavaRuntimeInfo, LauncherSettings, ProfileRecord, UpdateState } from '../../shared/types'
import { mvx } from '../services/client'
import DebugCenter from '../components/DebugCenter'
import PerformancePage from './PerformancePage'

function PillToggle({ checked, onChange }: { checked: boolean; onChange: (v: boolean) => void }) {
  return (
    <button
      type="button"
      onClick={() => onChange(!checked)}
      className={`relative h-6 w-11 shrink-0 rounded-full border transition-all duration-150 ${
        checked
          ? 'border-[#A78BFA]/60 bg-gradient-to-r from-[#8B5CF6] to-[#6366F1] shadow-[0_0_12px_rgba(139,92,246,0.45)]'
          : 'border-white/[0.1] bg-white/[0.08]'
      }`}
    >
      <span
        className={`absolute top-0.5 h-[18px] w-[18px] rounded-full transition-all duration-150 ${
          checked ? 'left-[22px] bg-white shadow-sm' : 'left-0.5 bg-[#94A3B8]'
        }`}
      />
    </button>
  )
}

export default function SettingsPage({
  activeProfile,
  onRefreshProfiles,
  updateState,
  onCheckUpdates,
  onOpenUpdates,
  onInstallUpdate,
  notify,
}: {
  activeProfile: ProfileRecord | null
  onRefreshProfiles: () => Promise<void>
  updateState: UpdateState
  onCheckUpdates: () => Promise<void>
  onOpenUpdates: () => void
  onInstallUpdate: () => Promise<void>
  notify: (kind: 'success' | 'error' | 'info', title: string, detail?: string) => void
}) {
  const [settingsTab, setSettingsTab] = useState<'general' | 'optimize'>('general')
  const [settings, setSettings] = useState<LauncherSettings | null>(null)
  const [savedSnapshot, setSavedSnapshot] = useState('')
  const [javas, setJavas] = useState<JavaRuntimeInfo[]>([])
  const [scanningJava, setScanningJava] = useState(true)
  const [maxRamMb, setMaxRamMb] = useState(8192)
  const [showAdvancedJava, setShowAdvancedJava] = useState(false)
  const [installingJava, setInstallingJava] = useState(false)
  const [javaInstallMajor, setJavaInstallMajor] = useState(25)
  const [stagedSha, setStagedSha] = useState('')
  const [stagedBusy, setStagedBusy] = useState(false)
  const [stagedNotice, setStagedNotice] = useState<{ kind: 'success' | 'error'; text: string } | null>(null)
  const [hide3d, setHide3d] = useState<boolean>(() => localStorage.getItem('minevex_hide_3d') === '1')
  const [mouseSpeed, setMouseSpeed] = useState(100)
  const [confirmClear, setConfirmClear] = useState(false)
  const [deleteGameFiles, setDeleteGameFiles] = useState(false)
  const [clearingData, setClearingData] = useState(false)

  useEffect(() => {
    void mvx().settings.get().then(s => {
      setSettings(s)
      setSavedSnapshot(JSON.stringify(s))
    })

    setScanningJava(true)
    void mvx().system.detectJava()
      .then(setJavas)
      .catch(() => {})
      .finally(() => setScanningJava(false))

    void mvx().system.metrics()
      .then(m => {
        if (m.totalMemMb >= 2048) {
          setMaxRamMb(Math.floor(m.totalMemMb / 256) * 256)
        }
      })
      .catch(() => {})
  }, [])

  const save = async () => {
    if (!settings) return
    const saved = await mvx().settings.save(settings)
    setSettings(saved)
    setSavedSnapshot(JSON.stringify(saved))
    notify('success', 'Settings Saved', 'Launcher preferences updated.')
  }

  const toggleHide3d = (next: boolean) => {
    setHide3d(next)
    localStorage.setItem('minevex_hide_3d', next ? '1' : '0')
    window.dispatchEvent(new Event('minevex:prefs'))
  }

  useEffect(() => {
    void invoke<number>('mouse_speed_get').then(v => {
      const pct = Number.isFinite(v) ? Math.max(1, Math.min(300, Math.round(v))) : 100
      setMouseSpeed(pct)
    }).catch(() => {})
  }, [])

  const setMouseSpeedClamped = (pct: number) => {
    const v = Math.max(1, Math.min(300, Math.round(pct)))
    setMouseSpeed(v)
    void invoke('mouse_speed_set', { pct: v }).catch(() => {})
  }

  const rescanJava = async () => {
    setScanningJava(true)
    try {
      const list = await mvx().system.detectJava()
      setJavas(list)
      notify('info', 'Java Scan Complete', `Detected ${list.length} Java runtime(s).`)
    } finally {
      setScanningJava(false)
    }
  }

  const installJava = async (overrideMajor?: number) => {
    const targetMajor = overrideMajor ?? javaInstallMajor
    setJavaInstallMajor(targetMajor)
    setInstallingJava(true)
    try {
      const path = await mvx().system.installJava(targetMajor)
      const list = await mvx().system.detectJava()
      setJavas(list)
      const current = await mvx().settings.get()
      // Keep defaultJavaPath on Auto ("") so MC 26.3 uses Java 25 and MC 1.21.11 uses Java 21 cleanly
      const nextJavaPath = current.defaultJavaPath ? path : null
      const saved = await mvx().settings.save({ ...current, defaultJavaPath: nextJavaPath })
      setSettings(saved)
      setSavedSnapshot(JSON.stringify(saved))
      notify('success', `Java ${targetMajor} Installed`, 'The verified runtime is ready to use.')
    } catch (e) {
      notify('error', 'Java Install Failed', e instanceof Error ? e.message : String(e))
    } finally {
      setInstallingJava(false)
    }
  }

  const downloadStaged = async () => {
    setStagedBusy(true)
    setStagedNotice(null)
    try {
      const path = await mvx().system.downloadStagedBuild(stagedSha)
      setStagedNotice({ kind: 'success', text: `Staged build saved to ${path}` })
      notify('success', 'Staged Build Downloaded', path)
    } catch (e) {
      const detail = e instanceof Error ? e.message : String(e)
      setStagedNotice({ kind: 'error', text: detail })
      notify('error', 'Staged Build Failed', detail)
    } finally {
      setStagedBusy(false)
    }
  }

  const handleClearData = async () => {
    setClearingData(true)
    try {
      await mvx().settings.clearData(deleteGameFiles)
      try { localStorage.clear() } catch {}
      notify('success', 'Launcher Data Cleared', 'Reloading Minevex Client with fresh defaults...')
      setTimeout(() => { window.location.reload() }, 450)
    } catch (e) {
      notify('error', 'Clear Data Failed', e instanceof Error ? e.message : String(e))
      setClearingData(false)
    }
  }

  const dirty = settings ? JSON.stringify(settings) !== savedSnapshot : false

  if (!settings) {
    return (
      <div className="mx-auto max-w-4xl space-y-3">
        <div className="h-8 w-40 animate-pulse rounded bg-white/[0.06]" />
        <div className="h-20 animate-pulse rounded-lg bg-[#18181B]" />
        <div className="h-20 animate-pulse rounded-lg bg-[#18181B]" />
      </div>
    )
  }

  return (
    <div className="mx-auto max-w-[1040px] space-y-5 pb-6">
      {/* Header + Segmented Tabs (General | Optimize) */}
      <div className="mvx-card flex flex-wrap items-center justify-between gap-3 p-4">
        <div>
          <h1 className="text-lg font-bold tracking-tight text-white">Settings</h1>
          <p className="mt-0.5 text-xs text-[#A1A1AA]">Launcher preferences, FPS optimization presets, memory allocation, and Java runtime.</p>
        </div>

        <div className="flex flex-wrap items-center gap-2.5">
          <div className="inline-flex rounded-full border border-white/[0.1] bg-[#09090B]/80 p-1">
            <button
              type="button"
              onClick={() => setSettingsTab('general')}
              className={`rounded-full px-3.5 py-1 text-xs font-semibold transition ${
                settingsTab === 'general'
                  ? 'bg-[#8B5CF6] text-white shadow'
                  : 'text-[#A1A1AA] hover:text-white'
              }`}
            >
              General
            </button>
            <button
              type="button"
              onClick={() => setSettingsTab('optimize')}
              className={`rounded-full px-3.5 py-1 text-xs font-semibold transition ${
                settingsTab === 'optimize'
                  ? 'bg-[#8B5CF6] text-white shadow'
                  : 'text-[#A1A1AA] hover:text-white'
              }`}
            >
              Optimize &amp; FPS
            </button>
          </div>

          {settingsTab === 'general' && (
            <>
              {dirty && <span className="text-[11px] font-medium text-[#FBBF24]">Unsaved changes</span>}
              <button onClick={() => void save()} className="mvx-btn-primary">
                <Save size={13} /> Save Changes
              </button>
            </>
          )}
        </div>
      </div>

      {settingsTab === 'optimize' ? (
        <PerformancePage
          activeProfile={activeProfile}
          onRefreshProfiles={onRefreshProfiles}
          notify={notify}
        />
      ) : (
      <>
      {/* GENERAL */}
      <section className="space-y-2.5">
        <h2 className="px-1 text-[11px] font-semibold uppercase tracking-[0.14em] text-[#64748B]">General</h2>

        <div className="mvx-card flex items-center justify-between gap-4 px-5 py-4">
          <div className="flex items-center gap-4">
            <Gamepad2 size={18} className="shrink-0 text-[#94A3B8]" />
            <div>
              <p className="text-sm font-medium text-white">Auto-Close Launcher on Start (Max FPS)</p>
              <p className="mt-0.5 text-xs text-[#717A8C]">Automatically closes the launcher right after Minecraft starts to free 100% of launcher RAM &amp; CPU.</p>
            </div>
          </div>
          <PillToggle
            checked={settings.closeLauncherOnStart}
            onChange={v => setSettings({ ...settings, closeLauncherOnStart: v })}
          />
        </div>

        <div className="mvx-card flex items-center justify-between gap-4 px-5 py-4">
          <div className="flex items-center gap-4">
            <EyeOff size={18} className="shrink-0 text-[#94A3B8]" />
            <div>
              <p className="text-sm font-medium text-white">Hide 3D Character</p>
              <p className="mt-0.5 text-xs text-[#717A8C]">Disable the 3D skin preview on the home screen to save GPU resources.</p>
            </div>
          </div>
          <PillToggle checked={hide3d} onChange={toggleHide3d} />
        </div>

        <div className="mvx-card flex items-center justify-between gap-4 px-5 py-4">
          <div className="flex items-center gap-4">
            <UserCheck size={18} className="shrink-0 text-[#94A3B8]" />
            <div>
              <p className="text-sm font-medium text-white">Allow Local Offline Accounts</p>
              <p className="mt-0.5 text-xs text-[#717A8C]">Play single-player, LAN, and offline-compatible servers locally.</p>
            </div>
          </div>
          <PillToggle
            checked={settings.allowOfflineAccounts}
            onChange={v => setSettings({ ...settings, allowOfflineAccounts: v })}
          />
        </div>

        {/* Mouse Speed */}
        <div className="mvx-card px-5 py-4">
          <div className="flex items-center justify-between gap-4">
            <div className="flex items-center gap-4">
              <Gamepad2 size={18} className="shrink-0 text-[#94A3B8]" />
              <div>
                <p className="text-sm font-medium text-white">Mouse Speed</p>
                <p className="mt-0.5 text-xs text-[#717A8C]">Mouse sensitivity multiplier, 1% to 300%.</p>
              </div>
            </div>
            <span className="rounded-md border border-white/[0.08] bg-black/30 px-2 py-0.5 font-mono text-xs text-[#C4B5FD]">{mouseSpeed}%</span>
          </div>
          <input
            type="range"
            min={1}
            max={300}
            value={mouseSpeed}
            onChange={e => setMouseSpeedClamped(Number(e.target.value))}
            className="mt-3 w-full accent-[#8B5CF6]"
          />
        </div>

        {/* Fullscreen */}
        <div className="mvx-card flex items-center justify-between gap-4 px-5 py-4">
          <div className="flex items-center gap-4">
            <Gamepad2 size={18} className="shrink-0 text-[#94A3B8]" />
            <div>
              <p className="text-sm font-medium text-white">Enable Full Screen</p>
              <p className="mt-0.5 text-xs text-[#717A8C]">Launches Minecraft fullscreen. Turn off to start in a window.</p>
            </div>
          </div>
          <PillToggle
            checked={settings.gameFullscreen}
            onChange={v => setSettings({ ...settings, gameFullscreen: v })}
          />
        </div>

        {/* AI Pet Fox */}
        <div className="mvx-card flex flex-wrap items-center justify-between gap-4 px-5 py-4">
          <div className="flex items-center gap-4">
            <PawPrint size={18} className="shrink-0 text-[#94A3B8]" />
            <div>
              <p className="text-sm font-medium text-white">
                AI Pet Fox ({settings.petName?.trim() || 'Vexo'}){' '}
                <span className="ml-1 rounded-md border border-amber-500/40 bg-amber-500/10 px-1.5 py-0.5 align-middle font-mono text-[10px] font-semibold text-amber-400">
                  BETA
                </span>
              </p>
              <p className="mt-0.5 text-xs text-[#717A8C]">
                Off by default. Turn on to show your pet companion over the launcher — she walks around,
                jumps onto PLAY, gets hungry, and chats by text or voice. Rename her anytime.
              </p>
            </div>
          </div>
          <div className="flex items-center gap-3">
            <input
              value={settings.petName ?? 'Vexo'}
              maxLength={16}
              onChange={e => {
                const petName = e.target.value.slice(0, 16)
                setSettings({ ...settings, petName })
                try {
                  localStorage.setItem('minevex_pet_prefs', JSON.stringify({ enabled: !!settings.petEnabled, petName: petName.trim() || 'Vexo' }))
                } catch { /* best effort */ }
                window.dispatchEvent(new Event('minevex-pet-settings'))
              }}
              placeholder="Pet name"
              className="w-32 rounded-lg border border-white/[0.08] bg-[#0E0E11] px-3 py-1.5 text-xs text-white outline-none focus:border-[#8B5CF6]/60"
            />
            <PillToggle
              checked={!!settings.petEnabled}
              onChange={v => {
                setSettings({ ...settings, petEnabled: v })
                try {
                  localStorage.setItem('minevex_pet_prefs', JSON.stringify({ enabled: v, petName: (settings.petName ?? 'Vexo').trim() || 'Vexo' }))
                } catch { /* best effort */ }
                window.dispatchEvent(new Event('minevex-pet-settings'))
              }}
            />
          </div>
        </div>
      </section>

      {/* PERFORMANCE */}
      <section className="space-y-2.5">
        <h2 className="px-1 text-[11px] font-semibold uppercase tracking-[0.14em] text-[#64748B]">Performance</h2>

        <div className="mvx-card flex flex-wrap items-center justify-between gap-4 px-5 py-4">
          <div className="flex items-center gap-4">
            <Cpu size={18} className="shrink-0 text-[#94A3B8]" />
            <div>
              <p className="text-sm font-medium text-white">Default Memory Allocation</p>
              <p className="mt-0.5 text-xs text-[#717A8C]">
                Recommended: 2.0 to 4.0 GB on 8 GB PCs. Max available: {(maxRamMb / 1024).toFixed(1)} GB.
              </p>
            </div>
          </div>
          <div className="flex items-center gap-3.5">
            <span className="min-w-[68px] rounded-md border border-white/[0.08] bg-[#0E0E11] px-3 py-1.5 text-center font-mono text-xs font-semibold tabular-nums text-[#F8FAFC]">
              {(Math.min(settings.defaultRamMb, maxRamMb) / 1024).toFixed(1)} GB
            </span>
            <input
              type="range"
              min={1024}
              max={maxRamMb}
              step={256}
              value={Math.min(settings.defaultRamMb, maxRamMb)}
              onChange={e => setSettings({ ...settings, defaultRamMb: Number(e.target.value) })}
              className="w-40 accent-[#8B5CF6]"
            />
          </div>
        </div>

        {/* Collapsible Advanced Java Options */}
        <div className="mvx-card overflow-hidden">
          <button
            type="button"
            onClick={() => setShowAdvancedJava(v => !v)}
            className="flex w-full items-center justify-between px-5 py-4 text-left transition hover:bg-white/[0.02]"
          >
            <div className="flex items-center gap-3">
              <ChevronDown size={16} className={`text-[#94A3B8] transition-transform duration-150 ${showAdvancedJava ? 'rotate-180' : ''}`} />
              <span className="text-sm font-medium text-white">Advanced Java &amp; Storage Options</span>
            </div>
            <span className="font-mono text-[11px] text-[#64748B]">
              {scanningJava ? 'Scanning Java...' : `${javas.length} runtime(s) detected`}
            </span>
          </button>

          {showAdvancedJava && (
            <div className="space-y-4 border-t border-white/[0.06] bg-[#0D1017]/60 px-5 py-4">
              <div className="flex flex-wrap items-center justify-between gap-3">
                <div>
                  <p className="text-xs font-medium text-white">Java Runtime</p>
                  <p className="text-[11px] text-[#64748B]">Auto-selects the Java release required by the Minecraft version.</p>
                </div>
                <div className="flex items-center gap-2">
                  <select
                    value={settings.defaultJavaPath ?? ''}
                    onChange={e => setSettings({ ...settings, defaultJavaPath: e.target.value || null })}
                    className="mvx-input w-72 font-mono text-xs"
                  >
                    <option value="">Auto-select compatible Java</option>
                    {javas.map(j => (
                      <option key={j.path} value={j.path}>
                        Java {j.major} ({j.version} · {j.vendor})
                      </option>
                    ))}
                  </select>
                  <button onClick={() => void rescanJava()} disabled={scanningJava} className="mvx-btn-ghost p-2" title="Rescan Java">
                    <RefreshCw size={13} className={scanningJava ? 'animate-spin' : ''} />
                  </button>
                </div>
              </div>

              <div className="flex flex-wrap items-center justify-between gap-3 rounded-lg border border-white/[0.06] bg-white/[0.02] p-3">
                <div>
                  <p className="text-xs font-medium text-white">Manual Java Runtime Download (Rust FastDL)</p>
                  <p className="text-[11px] text-[#64748B]">
                    Auto-downloads on Play, or download manually here. MC 26.3 needs Java 25 · MC 1.21.11 needs Java 21.
                  </p>
                </div>
                <div className="flex flex-wrap items-center gap-2">
                  <button onClick={() => void installJava(25)} disabled={installingJava} className="mvx-btn-primary flex items-center gap-1.5 text-xs">
                    <Download size={13} /> {installingJava && javaInstallMajor === 25 ? 'Installing Java 25...' : 'Download Java 25'}
                  </button>
                  <button onClick={() => void installJava(21)} disabled={installingJava} className="mvx-btn-ghost flex items-center gap-1.5 text-xs">
                    <Download size={13} /> {installingJava && javaInstallMajor === 21 ? 'Installing Java 21...' : 'Download Java 21'}
                  </button>
                </div>
              </div>

              <div className="space-y-1.5">
                <p className="text-xs font-medium text-white">Minecraft Data Directory</p>
                <div className="flex gap-2">
                  <input
                    value={settings.minecraftRootDir}
                    onChange={e => setSettings({ ...settings, minecraftRootDir: e.target.value })}
                    className="mvx-input flex-1 font-mono text-xs"
                  />
                  <button onClick={() => void mvx().window.openFolder(settings.minecraftRootDir)} className="mvx-btn-ghost">
                    <FolderOpen size={13} /> Open
                  </button>
                </div>
              </div>

              <div className="space-y-2 rounded-lg border border-white/[0.06] bg-white/[0.02] p-3">
                <p className="text-xs font-medium text-white">Download by SHA-256</p>
                <div className="flex flex-wrap items-end gap-2">
                  <label className="min-w-[260px] flex-1 text-xs font-medium text-[#94A3B8]">
                    Staged build SHA-256
                    <input
                      value={stagedSha}
                      onChange={e => setStagedSha(e.target.value)}
                      placeholder="64 hex characters"
                      spellCheck={false}
                      className="mvx-input mt-1.5 w-full font-mono text-xs"
                    />
                  </label>
                  <button
                    type="button"
                    onClick={() => void downloadStaged()}
                    disabled={stagedBusy || !stagedSha.trim()}
                    className="mvx-btn-ghost flex items-center gap-1.5"
                  >
                    <Download size={13} /> {stagedBusy ? 'Downloading...' : 'Download Staged Build'}
                  </button>
                </div>
                <p className="text-[11px] text-[#64748B]">
                  Downloads a specific released build by its SHA-256 hash and saves the verified file. Use this to update to a specific version or roll back.
                </p>
                {stagedNotice && (
                  <p className={`text-[11px] ${stagedNotice.kind === 'error' ? 'text-rose-400' : 'text-emerald-400'}`}>
                    {stagedNotice.text}
                  </p>
                )}
              </div>
            </div>
          )}
        </div>
      </section>

      {/* UPDATES & PRIVACY */}
      <section className="space-y-2.5">
        <h2 className="px-1 text-[11px] font-semibold uppercase tracking-[0.14em] text-[#64748B]">Updates &amp; Privacy</h2>

        <div className="mvx-card flex flex-wrap items-center justify-between gap-4 px-5 py-4">
          <div className="flex items-center gap-4">
            <Rocket size={18} className="shrink-0 text-[#94A3B8]" />
            <div>
              <p className="text-sm font-medium text-[#F8FAFC]">Minevex Client v{updateState.currentVersion}</p>
              <p className="mt-0.5 text-xs text-[#94A3B8]">
                {updateState.status === 'available'
                  ? `Update v${updateState.latestVersion} available on minevex.site (optional, applies in place).`
                  : updateState.status === 'applying'
                    ? 'Applying update directly to minevex-client.exe...'
                    : updateState.status === 'downloading'
                      ? `Downloading update (${updateState.progress ?? 0}%)...`
                      : updateState.status === 'checking'
                        ? 'Checking minevex.site for updates...'
                        : updateState.error
                          ? updateState.error
                          : 'Up to date with minevex.site · Above-Normal process priority active.'}
              </p>
            </div>
          </div>
          <div className="flex flex-wrap items-center gap-2">
            <button onClick={onOpenUpdates} className="mvx-btn-ghost">
              Changelogs
            </button>
            <button
              disabled={updateState.status === 'checking' || updateState.status === 'downloading'}
              onClick={() => void onCheckUpdates()}
              className="mvx-btn-ghost"
            >
              <RefreshCw size={12} className={updateState.status === 'checking' ? 'animate-spin text-[#94A3B8]' : 'text-[#94A3B8]'} /> Check Updates
            </button>
            {updateState.status === 'available' && (
              <button onClick={() => void onInstallUpdate()} className="mvx-btn-primary">
                <Download size={12} /> Install v{updateState.latestVersion}
              </button>
            )}
          </div>
        </div>

        <div className="mvx-card flex items-center justify-between gap-4 px-5 py-4">
          <div className="flex items-center gap-4">
            <ShieldCheck size={18} className="shrink-0 text-[#94A3B8]" />
            <div>
              <p className="text-sm font-medium text-white">Anonymous Crash Telemetry</p>
              <p className="mt-0.5 text-xs text-[#717A8C]">Disabled by default. No personal data is collected.</p>
            </div>
          </div>
          <PillToggle
            checked={settings.enableTelemetry}
            onChange={v => setSettings({ ...settings, enableTelemetry: v })}
          />
        </div>

        <div className="mvx-card flex items-center justify-between gap-4 px-5 py-4">
          <div className="flex items-center gap-4">
            <RefreshCw size={18} className="shrink-0 text-[#94A3B8]" />
            <div>
              <p className="text-sm font-medium text-white">Check for Updates on Startup</p>
              <p className="mt-0.5 text-xs text-[#717A8C]">Looks for new Minevex Client releases when the launcher opens.</p>
            </div>
          </div>
          <PillToggle
            checked={settings.checkUpdatesOnStartup}
            onChange={v => setSettings({ ...settings, checkUpdatesOnStartup: v })}
          />
        </div>

        <div className="mvx-card flex items-center justify-between gap-4 px-5 py-4">
          <div className="flex items-center gap-4">
            <DownloadCloud size={18} className="shrink-0 text-[#94A3B8]" />
            <div>
              <p className="text-sm font-medium text-white">Auto-Download Updates</p>
              <p className="mt-0.5 text-xs text-[#717A8C]">Downloads available updates in the background. You still choose when to install.</p>
            </div>
          </div>
          <PillToggle
            checked={settings.autoDownloadUpdates}
            onChange={v => setSettings({ ...settings, autoDownloadUpdates: v })}
          />
        </div>

        <div className="mvx-card flex items-center justify-between gap-4 px-5 py-4">
          <div className="flex items-center gap-4">
            <ScrollText size={18} className="shrink-0 text-[#94A3B8]" />
            <div>
              <p className="text-sm font-medium text-white">Keep Logs Open</p>
              <p className="mt-0.5 text-xs text-[#717A8C]">Retains the live game log panel while Minecraft runs.</p>
            </div>
          </div>
          <PillToggle
            checked={settings.keepLogsOpen}
            onChange={v => setSettings({ ...settings, keepLogsOpen: v })}
          />
        </div>
      </section>

      <DebugCenter notify={notify} />

      {/* LEGAL & ATTRIBUTION */}
      <section className="space-y-2.5">
        <h2 className="flex items-center gap-1.5 px-1 text-[11px] font-semibold uppercase tracking-[0.14em] text-[#64748B]">
          <ShieldCheck size={12} /> Legal, Attribution &amp; Privacy
        </h2>
        <div className="mvx-card space-y-2.5 px-5 py-4 text-xs text-[#94A3B8]">
          <p className="font-medium text-white">
            Not an official Minecraft product. Not approved by or associated with Mojang or Microsoft.
          </p>
          <p>
            Minevex Client downloads official Minecraft files directly from Mojang and Fabric distribution servers. Built with Tauri, React, Rust crates, Fabric, and the Inter font (SIL OFL 1.1).
          </p>
          <div className="flex flex-wrap gap-2 pt-1">
            <button onClick={() => void mvx().window.openExternal('https://minevex.site/privacy')} className="mvx-btn-ghost">
              Privacy Policy
            </button>
            <button onClick={() => void mvx().window.openExternal('https://minevex.site/terms')} className="mvx-btn-ghost">
              Terms of Service
            </button>
            <button onClick={() => void mvx().window.openExternal('https://minevex.site/dmca')} className="mvx-btn-ghost">
              Copyright / DMCA
            </button>
          </div>
        </div>
      </section>

      {/* DANGER ZONE */}
      <section className="space-y-2.5">
        <h2 className="flex items-center gap-1.5 px-1 text-[11px] font-bold uppercase tracking-[0.14em] text-rose-400">
          <AlertTriangle size={12} /> Danger Zone
        </h2>

        <div className="rounded-xl border border-rose-500/45 bg-gradient-to-br from-rose-950/35 via-[#1A0E17]/90 to-[#0E0E11] p-5 shadow-[0_0_28px_rgba(244,63,94,0.14)]">
          <div className="flex flex-wrap items-center justify-between gap-4">
            <div className="flex items-start gap-3.5">
              <div className="grid h-10 w-10 shrink-0 place-items-center rounded-xl border border-rose-500/40 bg-rose-500/15 text-rose-400">
                <Trash2 size={18} />
              </div>
              <div>
                <p className="text-sm font-bold text-rose-100">Clear Launcher Data</p>
                <p className="mt-0.5 max-w-xl text-xs text-rose-200/75">
                  Resets all Minevex Client settings, saved accounts, profiles list, skin/cape preferences, and cached launcher state back to factory defaults. This action cannot be undone.
                </p>
              </div>
            </div>

            {!confirmClear && (
              <button
                type="button"
                onClick={() => setConfirmClear(true)}
                className="inline-flex shrink-0 items-center gap-2 rounded-xl border border-rose-500/70 bg-rose-600/90 px-4 py-2.5 text-xs font-extrabold tracking-wide text-white shadow-[0_6px_20px_rgba(225,29,72,0.38)] transition hover:bg-rose-500 active:scale-95"
              >
                <Trash2 size={14} /> Clear Data
              </button>
            )}
          </div>

          {confirmClear && (
            <div className="mt-4 space-y-3 rounded-xl border border-rose-500/45 bg-rose-950/50 p-4">
              <p className="text-xs font-semibold text-rose-200">
                Confirm permanent reset? You will need to sign in again after clearing data.
              </p>
              <label className="flex cursor-pointer items-center gap-2.5 text-xs text-rose-200/85 select-none">
                <input
                  type="checkbox"
                  checked={deleteGameFiles}
                  onChange={e => setDeleteGameFiles(e.target.checked)}
                  className="h-4 w-4 rounded border-rose-400/50 accent-rose-500"
                />
                <span>Also delete downloaded Minecraft versions, mods, resource packs &amp; worlds inside <span className="font-mono text-rose-100">.minevex-client</span></span>
              </label>
              <div className="flex flex-wrap items-center gap-2.5 pt-1">
                <button
                  type="button"
                  disabled={clearingData}
                  onClick={() => void handleClearData()}
                  className="inline-flex items-center gap-2 rounded-lg bg-rose-600 px-4 py-2 text-xs font-extrabold text-white shadow-[0_0_16px_rgba(244,63,94,0.45)] transition hover:bg-rose-500 disabled:opacity-60"
                >
                  <AlertTriangle size={13} /> {clearingData ? 'Clearing Data...' : 'Yes, Clear All Data'}
                </button>
                <button
                  type="button"
                  disabled={clearingData}
                  onClick={() => { setConfirmClear(false); setDeleteGameFiles(false) }}
                  className="rounded-lg border border-white/15 bg-white/[0.06] px-4 py-2 text-xs font-semibold text-[#CBD5E1] transition hover:bg-[#8B5CF6]/20 hover:text-white"
                >
                  Cancel
                </button>
              </div>
            </div>
          )}
        </div>
      </section>
      </>
      )}
    </div>
  )
}
