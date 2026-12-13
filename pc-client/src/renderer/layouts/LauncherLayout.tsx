import { useEffect, useMemo, useRef, useState, type ReactNode } from 'react'
import {
  ArrowDownToLine,
  Ban,
  Blocks,
  Check,
  ChevronDown,
  Copy,
  FolderInput,
  Home,
  Layers,
  LogOut,
  Minus,
  Play,
  RefreshCw,
  Search,
  Settings,
  Shirt,
  Sliders,
  Sparkles,
  Square,
  Terminal,
  Trash2,
  UserPlus,
  Users,
  X,
} from 'lucide-react'
import type { AccountRecord, DownloadItem, LaunchStatus, ProfileRecord, UpdateState } from '../../shared/types'
import { BRAND } from '../../shared/constants'
import { avatarUrl, formatBytes, mvx, STEVE_FALLBACK_SVG } from '../services/client'
import minevexLogo from '../assets/minevex-logo.png'
import minevexHeroBg from '../assets/minevex-hero-bg.jpg'
import { ScreenRecorderController } from '../components/ScreenRecorder'

export type NavId = 'home' | 'play' | 'versions' | 'mods' | 'skins' | 'imports' | 'hud' | 'accounts' | 'settings'

const PRIMARY_NAV: { id: NavId; label: string; icon: typeof Home }[] = [
  { id: 'home', label: 'Home', icon: Home },
  { id: 'versions', label: 'Versions', icon: Layers },
  { id: 'mods', label: 'Mods', icon: Blocks },
  { id: 'accounts', label: 'Accounts', icon: Users },
  { id: 'settings', label: 'Settings', icon: Settings },
]

const MicrosoftLogo = ({ size = 12 }: { size?: number }) => (
  <svg width={size} height={size} viewBox="0 0 21 21" className="shrink-0">
    <rect x="1" y="1" width="9" height="9" fill="#F25022" />
    <rect x="11" y="1" width="9" height="9" fill="#7FBA00" />
    <rect x="1" y="11" width="9" height="9" fill="#00A4EF" />
    <rect x="11" y="11" width="9" height="9" fill="#FFB900" />
  </svg>
)

const ElyByLogo = ({ size = 12 }: { size?: number }) => (
  <svg width={size} height={size} viewBox="0 0 24 24" className="shrink-0">
    <rect x="2" y="2" width="20" height="20" rx="5" fill="#26B968" />
    <path d="M8 7h8v2.4h-5.2v2.1h4.6v2.3h-4.6v2.2H16V18H8V7z" fill="#FFFFFF" />
  </svg>
)

const OfflineLogo = ({ size = 12 }: { size?: number }) => (
  <svg width={size} height={size} viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2.2" strokeLinecap="round" strokeLinejoin="round" className="shrink-0 text-[#A1A1AA]">
    <path d="M2 2l20 20" />
    <path d="M8.5 16.5a5 5 0 0 1 7 0" />
    <path d="M5 12.859a10 10 0 0 1 5.17-2.69" />
    <path d="M19 12.859a10 10 0 0 0-2.007-1.523" />
    <path d="M12 20h.01" />
  </svg>
)

const QUICK_TOOLS: { id: NavId; label: string; icon: typeof Home }[] = [
  { id: 'play', label: 'Profiles', icon: Play },
  { id: 'skins', label: '3D Skins', icon: Shirt },
  { id: 'imports', label: 'Import Hub', icon: FolderInput },
  { id: 'hud', label: 'HUD Studio', icon: Sliders },
]

export default function LauncherLayout({
  activeNav,
  onNav,
  accounts,
  activeAccount,
  activeProfile,
  launchStatus,
  downloads,
  logs,
  consoleOpen,
  siteConnected,
  updateState,
  onOpenUpdates,
  onToggleConsole,
  onClearLogs,
  onPlayGame,
  onStopGame,
  onSelectAccount,
  onOpenAccountModal,
  onSignOut,
  notify,
  children,
}: {
  activeNav: NavId
  onNav: (id: NavId) => void
  accounts: AccountRecord[]
  activeAccount: AccountRecord | null
  activeProfile: ProfileRecord | null
  launchStatus: LaunchStatus
  downloads: DownloadItem[]
  logs: string[]
  consoleOpen: boolean
  siteConnected: boolean
  updateState: UpdateState
  onOpenUpdates: () => void
  onToggleConsole: () => void
  onClearLogs: () => void
  onPlayGame: () => void
  onStopGame: () => void
  onSelectAccount: (id: string) => void
  onOpenAccountModal: () => void
  onSignOut: () => void
  notify?: (kind: 'success' | 'error' | 'info', title: string, detail?: string) => void
  children: ReactNode
}) {
  const [menuOpen, setMenuOpen] = useState(false)
  const [downloadsOpen, setDownloadsOpen] = useState(false)
  const [logFilter, setLogFilter] = useState<'all' | 'errors'>('all')
  const [logSearch, setLogSearch] = useState('')
  const menuRef = useRef<HTMLDivElement>(null)
  const downloadsRef = useRef<HTMLDivElement>(null)
  const logEndRef = useRef<HTMLDivElement>(null)

  const activeDownloads = downloads.filter(
    d => d.status === 'queued' || d.status === 'downloading' || d.status === 'verifying'
  )
  const primaryDownload = activeDownloads[0] ?? null
  const isRunning = launchStatus.state === 'running'
  const isBusy =
    launchStatus.state === 'preparing' ||
    launchStatus.state === 'downloading' ||
    launchStatus.state === 'launching'
  const isHome = activeNav === 'home'

  useEffect(() => {
    const onDown = (e: MouseEvent) => {
      const target = e.target as Node
      if (menuRef.current && !menuRef.current.contains(target)) {
        setMenuOpen(false)
      }
      if (downloadsRef.current && !downloadsRef.current.contains(target)) {
        setDownloadsOpen(false)
      }
    }
    window.addEventListener('mousedown', onDown)
    return () => window.removeEventListener('mousedown', onDown)
  }, [])

  useEffect(() => {
    if (consoleOpen) {
      logEndRef.current?.scrollIntoView({ behavior: 'auto' })
    }
  }, [logs.length, consoleOpen])

  const filteredLogs = useMemo(() => {
    return logs.filter(line => {
      if (logFilter === 'errors' && !/ERROR|Exception|WARN|Caused by/i.test(line)) return false
      if (logSearch.trim() && !line.toLowerCase().includes(logSearch.toLowerCase())) return false
      return true
    })
  }, [logs, logFilter, logSearch])

  const errorCount = useMemo(
    () => logs.filter(l => /ERROR|Exception/i.test(l)).length,
    [logs]
  )

  return (
    <div className="relative flex h-screen w-screen flex-col overflow-hidden bg-[#09090B] text-[#FAFAFA]">
      {/* Global User Sunlit Minecraft Bedroom Backdrop */}
      <img
        src={minevexHeroBg}
        alt=""
        className={`pointer-events-none fixed inset-0 h-full w-full object-cover object-center transition duration-500 ${
          isHome ? 'opacity-100' : 'opacity-28'
        }`}
      />
      <div
        className="pointer-events-none fixed inset-0 transition duration-500"
        style={{
          background: isHome
            ? 'linear-gradient(180deg, rgba(9,9,11,0.38) 0%, rgba(9,9,11,0.03) 22%, rgba(9,9,11,0.05) 60%, rgba(9,9,11,0.78) 100%), radial-gradient(ellipse 52% 55% at 12% 84%, rgba(9,9,11,0.62) 0%, rgba(9,9,11,0.12) 60%, rgba(9,9,11,0) 100%)'
            : 'radial-gradient(ellipse 80% 70% at 62% 38%, rgba(9,9,11,0.72) 0%, rgba(9,9,11,0.95) 80%, rgba(9,9,11,0.99) 100%)',
        }}
      />

      {/* Main Full-Width Stage */}
      <div className="relative z-10 flex min-h-0 flex-1 flex-col overflow-hidden">
        {/* Approved Minimal Floating Top Bar */}
        <header
          data-tauri-drag-region
          className="drag-region relative z-50 flex h-16 shrink-0 items-center justify-between px-6"
        >
          <div className="no-drag flex items-center gap-3">
            {/* Combined Frosted-Obsidian Brand + Account Pill */}
            <div ref={menuRef} className="relative z-50">
              <div className="flex h-11 items-center gap-3 rounded-full border border-white/[0.14] bg-[#0C0C10]/60 pl-2.5 pr-3.5 shadow-[0_10px_32px_rgba(0,0,0,0.36)] backdrop-blur-2xl">
                <button
                  type="button"
                  onClick={() => onNav('home')}
                  className="inline-flex items-center gap-2 transition hover:opacity-90"
                  title="Minevex Client"
                >
                  <img src={minevexLogo} alt="" className="h-6 w-6 object-contain drop-shadow-[0_0_8px_rgba(139,92,246,0.45)]" />
                  <span className="font-minevex text-[15px] tracking-[0.04em] text-white">Minevex Client</span>
                </button>

                <span className="h-5 w-px bg-white/[0.16]" />

                <button
                  type="button"
                  onClick={() => setMenuOpen(v => !v)}
                  className="flex items-center gap-2 text-left transition hover:opacity-95"
                >
                  {activeAccount ? (
                    <>
                      <img
                        src={avatarUrl(activeAccount.username, activeAccount.uuid, 24)}
                        onError={e => { e.currentTarget.src = STEVE_FALLBACK_SVG }}
                        alt={activeAccount.username}
                        className="pixelated h-6 w-6 rounded-md border border-white/20 bg-[#18181B]"
                      />
                      <span className="max-w-[120px] truncate text-[13px] font-bold text-[#FAFAFA]">{activeAccount.username}</span>
                      <span className="rounded-full border border-white/[0.12] bg-white/[0.09] px-2 py-0.5 text-[10px] font-semibold text-[#D4D4D8]">
                        {activeAccount.type === 'microsoft' ? 'Microsoft' : activeAccount.type === 'elyby' ? 'Ely.by' : 'Offline'}
                      </span>
                      <ChevronDown size={13} className={`text-[#A1A1AA] transition-transform ${menuOpen ? 'rotate-180' : ''}`} />
                    </>
                  ) : (
                    <span className="px-1 text-xs font-semibold text-[#D4D4D8]">Sign in</span>
                  )}
                </button>
              </div>

              {menuOpen && (
                <div className="animate-pop absolute left-[156px] top-full z-50 mt-2 w-[296px] overflow-hidden rounded-2xl border border-white/[0.16] bg-[#0E0E12]/90 p-2.5 shadow-[0_22px_54px_rgba(0,0,0,0.72)] backdrop-blur-2xl">
                  <div className="px-2 pb-1.5 pt-1 text-[10px] font-bold uppercase tracking-[0.14em] text-[#71717A]">
                    Switch Account
                  </div>
                  <div className="max-h-56 space-y-1 overflow-y-auto">
                    {accounts.length === 0 ? (
                      <p className="px-2.5 py-2 text-xs text-[#A1A1AA]">No accounts added yet.</p>
                    ) : (
                      accounts.map(acc => {
                        const isCurrent = acc.id === activeAccount?.id
                        return (
                          <button
                            key={acc.id}
                            onClick={() => { onSelectAccount(acc.id); setMenuOpen(false) }}
                            className={`flex w-full items-center gap-2.5 rounded-xl px-2.5 py-2 text-left transition ${
                              isCurrent
                                ? 'border border-white/[0.12] bg-white/[0.09]'
                                : 'border border-transparent hover:bg-white/[0.05]'
                            }`}
                          >
                            <img
                              src={avatarUrl(acc.username, acc.uuid, 32)}
                              onError={e => { e.currentTarget.src = STEVE_FALLBACK_SVG }}
                              alt={acc.username}
                              className="pixelated h-7 w-7 rounded-lg border border-white/15 bg-[#18181B]"
                            />
                            <div className="min-w-0 flex-1">
                              <p className="truncate text-[13px] font-bold text-[#FAFAFA]">{acc.username}</p>
                              <p className="mt-0.5 flex items-center gap-1.5 text-[10.5px] font-semibold text-[#A1A1AA]">
                                {acc.type === 'microsoft' ? (
                                  <><MicrosoftLogo size={11} /> Microsoft</>
                                ) : acc.type === 'elyby' ? (
                                  <><ElyByLogo size={12} /> Ely.by</>
                                ) : (
                                  <><OfflineLogo size={12} /> Offline Mode</>
                                )}
                              </p>
                            </div>
                            {isCurrent && (
                              <span className="grid h-5 w-5 shrink-0 place-items-center rounded-full border border-[#A78BFA]/55 bg-[#8B5CF6]/25 text-[#E9D5FF]">
                                <Check size={11} strokeWidth={3} />
                              </span>
                            )}
                          </button>
                        )
                      })
                    )}
                  </div>

                  <div className="my-2 h-px bg-white/[0.10]" />

                  <div className="space-y-1">
                    <button
                      onClick={() => { setMenuOpen(false); onOpenAccountModal() }}
                      className="flex w-full items-center gap-2.5 rounded-xl border border-[#8B5CF6]/35 bg-[#8B5CF6]/15 px-2.5 py-2 text-xs font-semibold text-[#F5F3FF] transition hover:bg-[#8B5CF6]/25"
                    >
                      <UserPlus size={14} className="text-[#C4B5FD]" />
                      <span>Add Account</span>
                      <span className="ml-auto inline-flex items-center gap-1.5">
                        <MicrosoftLogo size={12} />
                        <ElyByLogo size={12} />
                        <OfflineLogo size={12} />
                      </span>
                    </button>
                    <button
                      onClick={() => { setMenuOpen(false); onNav('skins') }}
                      className="flex w-full items-center gap-2.5 rounded-xl px-2.5 py-2 text-xs font-semibold text-[#E4E4E7] transition hover:bg-white/[0.06]"
                    >
                      <Shirt size={14} className="text-[#A1A1AA]" /> Customize 3D Skin
                    </button>
                    <button
                      onClick={() => { setMenuOpen(false); onNav('accounts') }}
                      className="flex w-full items-center gap-2.5 rounded-xl px-2.5 py-2 text-xs font-semibold text-[#E4E4E7] transition hover:bg-white/[0.06]"
                    >
                      <Users size={14} className="text-[#A1A1AA]" /> Manage Accounts
                    </button>
                    {activeAccount && (
                      <button
                        onClick={() => { setMenuOpen(false); onSignOut() }}
                        className="flex w-full items-center gap-2.5 rounded-xl px-2.5 py-2 text-xs font-semibold text-[#FDA4AF] transition hover:bg-rose-500/10"
                      >
                        <LogOut size={14} className="text-[#FDA4AF]" /> Sign Out
                      </button>
                    )}
                  </div>
                </div>
              )}
            </div>

            {downloads.length > 0 && (
              <div ref={downloadsRef} className="relative">
                <button
                  type="button"
                  onClick={() => setDownloadsOpen(v => !v)}
                  title="Show download progress"
                  className="flex w-48 flex-col gap-1 rounded-lg border border-[#38BDF8]/30 bg-[#38BDF8]/10 px-2.5 py-1 text-left transition hover:border-[#38BDF8]/60"
                >
                  <span className="flex items-center justify-between gap-2 text-[10px] font-medium leading-none text-[#38BDF8]">
                    <span className="truncate">
                      {primaryDownload ? primaryDownload.label : 'Downloads'}
                    </span>
                    <span className="shrink-0 font-mono font-semibold tabular-nums">
                      {primaryDownload
                        ? primaryDownload.percent != null
                          ? `${primaryDownload.percent}%`
                          : activeDownloads.length > 1
                            ? `${activeDownloads.length} files`
                            : '...'
                        : `${downloads.length} done`}
                    </span>
                  </span>
                  <span className="h-1 w-full overflow-hidden rounded-full bg-[#38BDF8]/15">
                    <span
                      className={`block h-full rounded-full bg-[#38BDF8] transition-all duration-150 ${
                        primaryDownload && primaryDownload.percent == null ? 'w-1/3 animate-pulse' : ''
                      }`}
                      style={
                        primaryDownload?.percent != null
                          ? { width: `${Math.max(2, Math.min(100, primaryDownload.percent))}%` }
                          : undefined
                      }
                    />
                  </span>
                </button>

                {downloadsOpen && (
                  <div className="animate-pop absolute left-0 top-full z-50 mt-2 w-80 rounded-2xl border border-white/[0.12] bg-[#111115]/95 p-2 shadow-2xl backdrop-blur-2xl">
                    <div className="flex items-center justify-between px-2 pb-1.5 pt-1">
                      <span className="text-[11px] font-semibold text-[#A1A1AA]">Downloads</span>
                      {activeDownloads.length > 0 && (
                        <span className="font-mono text-[10px] text-[#C4B5FD]">
                          {activeDownloads.length} active
                        </span>
                      )}
                    </div>
                    <div className="max-h-72 space-y-1 overflow-y-auto">
                      {downloads
                        .slice()
                        .reverse()
                        .map(d => {
                          const isActive =
                            d.status === 'queued' || d.status === 'downloading' || d.status === 'verifying'
                          const barColor =
                            d.status === 'completed'
                              ? 'bg-[#22C55E]'
                              : d.status === 'failed'
                                ? 'bg-rose-500'
                                : 'bg-[#8B5CF6]'
                          return (
                            <div
                              key={d.id}
                              className="rounded-xl border border-white/[0.08] bg-[#17171C] px-2.5 py-2"
                            >
                              <div className="flex items-center justify-between gap-2">
                                <span className="truncate text-[11px] font-medium text-[#F8FAFC]" title={d.label}>
                                  {d.label}
                                </span>
                                <span className="shrink-0 font-mono text-[10px] tabular-nums text-[#CBD5E1]">
                                  {d.percent != null
                                    ? `${d.percent}%`
                                    : d.status === 'completed'
                                      ? 'Done'
                                      : isActive
                                        ? '...'
                                        : d.status}
                                </span>
                              </div>
                              <div className="mt-1.5 h-1 w-full overflow-hidden rounded-full bg-white/[0.08]">
                                <div
                                  className={`h-full rounded-full transition-all duration-150 ${barColor} ${
                                    d.percent == null && isActive ? 'w-1/3 animate-pulse' : ''
                                  }`}
                                  style={
                                    d.percent != null
                                      ? { width: `${Math.max(isActive ? 2 : 100, Math.min(100, d.percent))}%` }
                                      : undefined
                                  }
                                />
                              </div>
                              <div className="mt-1 flex items-center justify-between gap-2 text-[10px] text-[#94A3B8]">
                                <span className="font-mono">
                                  {formatBytes(d.bytesDownloaded)}
                                  {d.totalBytes != null ? ` / ${formatBytes(d.totalBytes)}` : ''}
                                </span>
                                {isActive ? (
                                  <button
                                    type="button"
                                    onClick={() => void mvx().downloads.cancel(d.id)}
                                    title="Cancel download"
                                    aria-label={`Cancel ${d.label}`}
                                    className="text-[#94A3B8] transition hover:text-rose-300"
                                  >
                                    <X size={12} />
                                  </button>
                                ) : (
                                  <span className="capitalize">{d.status}</span>
                                )}
                              </div>
                              {d.error && <p className="mt-1 text-[10px] text-rose-300">{d.error}</p>}
                            </div>
                          )
                        })}
                    </div>
                  </div>
                )}
              </div>
            )}

          </div>

          {/* Right Controls: Clean Icon-Only Circular Pills (Quick Tools, Recorder, Console, Updates, Window) */}
          <div className="no-drag flex items-center gap-1.5">
            {(updateState.status === 'available' || updateState.status === 'downloading' || updateState.status === 'applying') && (
              <button
                onClick={onOpenUpdates}
                className="flex items-center gap-1.5 rounded-full border border-[#8B5CF6]/60 bg-[#8B5CF6]/20 px-3 py-1.5 text-[11px] font-semibold text-white backdrop-blur-xl transition hover:bg-[#8B5CF6]/35"
              >
                <ArrowDownToLine size={12} />
                <span>
                  {updateState.status === 'applying'
                    ? 'Applying...'
                    : updateState.status === 'downloading'
                      ? `${updateState.progress ?? 0}%`
                      : `v${updateState.latestVersion}`}
                </span>
              </button>
            )}

            {/* Clean Icon-Only Tool Circles (Profiles, 3D Skins, Import Hub, HUD Studio) */}
            <div className="flex items-center gap-1 rounded-full border border-white/[0.1] bg-[#09090B]/65 p-1 backdrop-blur-xl">
              {QUICK_TOOLS.map(tool => {
                const Icon = tool.icon
                const active = activeNav === tool.id
                return (
                  <button
                    key={tool.id}
                    type="button"
                    onClick={() => onNav(tool.id)}
                    title={tool.label}
                    aria-label={tool.label}
                    className={`grid h-7 w-7 place-items-center rounded-full transition ${
                      active
                        ? 'bg-[#8B5CF6] text-white shadow'
                        : 'text-[#A1A1AA] hover:bg-white/[0.08] hover:text-white'
                    }`}
                  >
                    <Icon size={13} />
                  </button>
                )
              })}
              <button
                type="button"
                onClick={() =>
                  notify?.(
                    'info',
                    'Cosmetics Store — Coming Soon',
                    'A dedicated Minevex Cosmetics Store is in development.'
                  )
                }
                title="Cosmetics Store (Coming Soon)"
                aria-label="Cosmetics Store Coming Soon"
                className="relative grid h-7 w-7 place-items-center rounded-full text-[#A1A1AA] transition hover:bg-white/[0.08] hover:text-white"
              >
                <Sparkles size={13} />
                <span className="pointer-events-none absolute -bottom-0.5 -right-0.5 grid h-3.5 w-3.5 place-items-center rounded-full bg-[#09090B] text-rose-400">
                  <Ban size={10} strokeWidth={2.6} />
                </span>
              </button>
            </div>

            <ScreenRecorderController notify={notify} />

            <button
              onClick={onToggleConsole}
              aria-label="Toggle Game Console"
              title={errorCount > 0 ? `Console (${errorCount} errors)` : 'Toggle Game Console'}
              className={`relative grid h-8 w-8 place-items-center rounded-full border backdrop-blur-xl transition ${
                consoleOpen
                  ? 'border-[#8B5CF6] bg-[#8B5CF6]/25 text-white'
                  : 'border-white/[0.12] bg-[#09090B]/70 text-[#D4D4D8] hover:border-white/30 hover:text-white'
              }`}
            >
              <Terminal size={13} />
              {errorCount > 0 && (
                <span className="absolute -right-0.5 -top-0.5 h-2 w-2 rounded-full bg-rose-500" />
              )}
            </button>

            <button
              type="button"
              onClick={onOpenUpdates}
              title={`Minevex v${BRAND.version} · Check for updates`}
              className="relative grid h-8 w-8 place-items-center rounded-full border border-white/[0.12] bg-[#09090B]/70 text-[#D4D4D8] backdrop-blur-xl transition hover:border-white/30 hover:text-white"
            >
              {updateState.status === 'available' && (
                <span className="absolute right-0.5 top-0.5 h-2 w-2 rounded-full bg-[#22C55E]" />
              )}
              <RefreshCw size={13} className={updateState.status === 'checking' ? 'animate-spin' : ''} />
            </button>

            <div className="ml-1 flex items-center border-l border-white/10 pl-1.5">
              <button
                onClick={() => void mvx().window.minimize()}
                aria-label="Minimize"
                className="grid h-8 w-8 place-items-center rounded-lg text-[#94A3B8] transition hover:bg-white/[0.06] hover:text-white"
              >
                <Minus size={14} />
              </button>
              <button
                onClick={() => void mvx().window.maximize()}
                aria-label="Maximize"
                className="grid h-8 w-8 place-items-center rounded-lg text-[#94A3B8] transition hover:bg-white/[0.06] hover:text-white"
              >
                <Square size={11} />
              </button>
              <button
                onClick={() => void mvx().window.close()}
                aria-label="Close"
                className="grid h-8 w-8 place-items-center rounded-lg text-[#94A3B8] transition hover:bg-rose-600 hover:text-white"
              >
                <X size={14} />
              </button>
            </div>
          </div>
        </header>

        {/* Main Content Canvas */}
        <main className={`relative z-10 min-h-0 flex-1 ${isHome ? 'overflow-hidden px-7 pb-2 pt-1' : 'overflow-y-auto overflow-x-hidden px-7 pb-4 pt-2'}`}>
          <div key={activeNav} className={`animate-page ${isHome ? 'h-full' : 'min-h-full'}`}>
            {children}
          </div>
        </main>

        {/* Approved Signature Minevex Bottom Command Dock + Zero-Glow PLAY CTA */}
        <footer className="relative z-30 flex shrink-0 items-center justify-between gap-4 px-7 pb-5 pt-2">
          <nav className="grid h-[60px] min-w-0 flex-1 max-w-[820px] grid-cols-5 items-center gap-1 rounded-[20px] border border-white/[0.14] bg-[#0A0A0D]/70 p-1.5 shadow-[0_14px_40px_rgba(0,0,0,0.52)] backdrop-blur-2xl">
            {PRIMARY_NAV.map(item => {
              const Icon = item.icon
              const active = activeNav === item.id
              return (
                <button
                  key={item.id}
                  type="button"
                  onClick={() => onNav(item.id)}
                  className={`relative flex h-12 flex-col items-center justify-center gap-0.5 rounded-[15px] transition-all duration-150 active:scale-95 ${
                    active
                      ? 'border border-[#A78BFA]/35 bg-gradient-to-b from-[#8B5CF6]/22 to-white/[0.06] text-white'
                      : 'border border-transparent text-[#A1A1AA] hover:bg-white/[0.05] hover:text-white'
                  }`}
                >
                  <Icon size={17} className={active ? 'text-[#C4B5FD]' : 'text-[#A1A1AA]'} />
                  <span className="text-[11px] font-semibold leading-none">{item.label}</span>
                  {active && (
                    <span className="absolute bottom-[3px] h-[2.5px] w-5 rounded-full bg-[#A78BFA]" />
                  )}
                </button>
              )
            })}
          </nav>

          {/* Right Primary CTA: Clean Purple PLAY / STOP (Zero outer neon glow!) */}
          {isRunning ? (
            <button
              type="button"
              onClick={onStopGame}
              className="flex h-[60px] w-[224px] shrink-0 items-center justify-center gap-2.5 rounded-[20px] border border-white/20 bg-gradient-to-r from-rose-600 to-red-600 px-8 text-base font-extrabold tracking-[0.16em] text-white shadow-[0_6px_18px_rgba(0,0,0,0.42)] transition hover:brightness-110 active:scale-95"
            >
              <Square size={15} fill="currentColor" /> STOP
            </button>
          ) : (
            <button
              type="button"
              disabled={isBusy || !activeProfile}
              onClick={onPlayGame}
              className="flex h-[60px] w-[224px] shrink-0 items-center justify-center gap-2.5 rounded-[20px] border border-white/20 px-8 text-base font-extrabold tracking-[0.16em] text-white shadow-[0_6px_18px_rgba(0,0,0,0.42)] transition hover:brightness-110 active:scale-95 disabled:opacity-55"
              style={{ background: 'linear-gradient(135deg, #8B5CF6 0%, #7C3AED 100%)' }}
            >
              <Play size={16} fill="currentColor" />
              {isBusy ? `${launchStatus.progress}%` : 'PLAY'}
            </button>
          )}
        </footer>

        {/* Slide-Up Console Drawer (Matte Obsidian Card) */}
        {consoleOpen && (
          <section className="animate-drawer relative z-40 flex h-60 shrink-0 flex-col border-t border-[#8B5CF6]/40 bg-[#09090B] shadow-[0_-12px_32px_rgba(0,0,0,0.65)]">
            <div className="flex items-center justify-between border-b border-white/[0.08] bg-[#111114] px-4 py-2.5">
              <div className="flex items-center gap-2.5">
                <span className="grid h-6 w-6 place-items-center rounded-md border border-white/[0.08] bg-[#18181D] text-[#A78BFA]">
                  <Terminal size={12} />
                </span>
                <span className="text-xs font-bold tracking-tight text-[#FAFAFA]">Game Console</span>
                <span className="rounded-md border border-white/[0.09] bg-[#0B0B0E] px-2 py-0.5 font-mono text-[10px] uppercase text-[#A1A1AA]">
                  {launchStatus.state}
                </span>
                <div className="flex rounded-lg border border-white/[0.09] bg-[#09090B] p-0.5 text-[10px] font-semibold">
                  <button
                    onClick={() => setLogFilter('all')}
                    className={`rounded-md px-2.5 py-0.5 transition ${logFilter === 'all' ? 'bg-[#8B5CF6] text-white' : 'text-[#A1A1AA] hover:text-white'}`}
                  >
                    All ({logs.length})
                  </button>
                  <button
                    onClick={() => setLogFilter('errors')}
                    className={`rounded-md px-2.5 py-0.5 transition ${logFilter === 'errors' ? 'bg-rose-500/25 text-rose-200' : 'text-[#A1A1AA] hover:text-white'}`}
                  >
                    Errors ({errorCount})
                  </button>
                </div>
              </div>

              <div className="flex items-center gap-2">
                <div className="relative">
                  <Search size={12} className="pointer-events-none absolute left-2.5 top-1/2 -translate-y-1/2 text-[#71717A]" />
                  <input
                    value={logSearch}
                    onChange={e => setLogSearch(e.target.value)}
                    placeholder="Filter logs..."
                    className="mvx-input w-44 py-1 pl-8 text-[11px]"
                  />
                </div>
                <button
                  onClick={() => void navigator.clipboard.writeText(filteredLogs.join('\n'))}
                  className="mvx-btn-ghost px-2.5 py-1 text-[11px]"
                >
                  <Copy size={12} /> Copy
                </button>
                <button onClick={onClearLogs} className="mvx-btn-ghost px-2.5 py-1 text-[11px]">
                  <Trash2 size={12} /> Clear
                </button>
                <button onClick={onToggleConsole} className="rounded-lg p-1 text-[#A1A1AA] hover:bg-white/[0.08] hover:text-white">
                  <X size={14} />
                </button>
              </div>
            </div>

            <div className="flex-1 overflow-y-auto px-3 py-2 font-mono text-[11px] leading-relaxed select-text">
              {filteredLogs.length === 0 ? (
                <div className="flex h-full items-center justify-center text-xs text-[#71717A]">
                  No game output yet. Launch Minecraft to inspect startup and runtime logs.
                </div>
              ) : (
                filteredLogs.map((line, i) => {
                  const isErr = /ERROR|Exception|Caused by/i.test(line)
                  const isWarn = /WARN/i.test(line)
                  return (
                    <div
                      key={i}
                      className={`flex items-start gap-2.5 rounded px-2 py-0.5 ${
                        isErr
                          ? 'bg-rose-500/[0.08] text-rose-300'
                          : isWarn
                            ? 'bg-amber-500/[0.06] text-amber-300'
                            : 'text-[#A1A1AA] hover:bg-white/[0.02]'
                      }`}
                    >
                      <span className="w-7 shrink-0 select-none text-right text-[10px] text-[#52525B]">
                        {i + 1}
                      </span>
                      <span className="min-w-0 break-all">{line}</span>
                    </div>
                  )
                })
              )}
              <div ref={logEndRef} />
            </div>
          </section>
        )}
      </div>
    </div>
  )
}
