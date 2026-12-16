import { useCallback, useEffect, useRef, useState } from 'react'
import { AlertCircle, CheckCircle2, Info, X } from 'lucide-react'
import type { AccountRecord, DownloadItem, LaunchIssue, LaunchStatus, ProfileRecord, UpdateState } from '../shared/types'
import { BRAND } from '../shared/constants'
import { mvx } from './services/client'
import LauncherLayout, { type NavId } from './layouts/LauncherLayout'
import {
  appBlockReason,
  dismissAnnouncement as persistDismissedAnnouncement,
  disabledMcMap,
  fetchLauncherConfig,
  mcBlockReason,
  readDismissedAnnouncements,
  type LauncherConfig,
} from './services/launcherControl'
import { LauncherAnnouncementBanner, LauncherBlockedModal } from './components/LauncherControlNotice'
import AccountModal from './components/AccountModal'
import ErrorModal, { type DiagnosticError } from './components/ErrorModal'
import UpdateModal from './components/UpdateModal'
import PreflightModal from './components/PreflightModal'
import HomePage, { type SiteNewsItem } from './pages/HomePage'
import PlayPage from './pages/PlayPage'
import VersionsPage from './pages/VersionsPage'
import ModsPage from './pages/ModsPage'
import SkinsPage from './pages/SkinsPage'
import ImportsPage from './pages/ImportsPage'
import HudEditorPage from './pages/HudEditorPage'
import AccountsPage from './pages/AccountsPage'
import SettingsPage from './pages/SettingsPage'
import minevexLogo from './assets/minevex-logo.png'

type Toast = { id: string; kind: 'success' | 'error' | 'info'; title: string; detail?: string }

/** Tauri commands reject with the raw Err(String) payload, which is a plain JS string,
 *  not an Error instance. Keep that text so the user sees the real cause instead of a
 *  generic "Could not ..." fallback.
 */
function errorText(e: unknown, fallback: string): string {
  if (typeof e === 'string' && e.trim()) return e.trim()
  if (e instanceof Error && e.message.trim()) return e.message.trim()
  if (e && typeof e === 'object') {
    const o = e as { message?: unknown; error?: unknown }
    if (typeof o.message === 'string' && o.message.trim()) return o.message.trim()
    if (typeof o.error === 'string' && o.error.trim()) return o.error.trim()
  }
  return fallback
}

export default function App() {
  const [nav, setNav] = useState<NavId>('home')
  const [bootProgress, setBootProgress] = useState(14)
  const [bootStage, setBootStage] = useState('Starting Minevex Client...')
  const [bootDone, setBootDone] = useState(false)

  const [accounts, setAccounts] = useState<AccountRecord[]>([])
  const [activeAccountId, setActiveAccountId] = useState<string | null>(null)
  const [profiles, setProfiles] = useState<ProfileRecord[]>([])
  const [activeProfileId, setActiveProfileId] = useState<string | null>(null)
  const [launchStatus, setLaunchStatus] = useState<LaunchStatus>({
    state: 'idle', profileId: null, message: 'Ready to play', progress: 0, pid: null, startedAt: null, exitCode: null,
  })
  const [logs, setLogs] = useState<string[]>([])
  const [consoleOpen, setConsoleOpen] = useState(false)
  const [downloads, setDownloads] = useState<DownloadItem[]>([])
  const [updateState, setUpdateState] = useState<UpdateState>({
    status: 'idle',
    currentVersion: BRAND.version,
    updatesPageUrl: BRAND.updatesPage,
    downloadPageUrl: BRAND.downloadPage,
  })
  const [updateModalOpen, setUpdateModalOpen] = useState(false)
  const [skippedVersion, setSkippedVersion] = useState<string | null>(() => {
    try { return localStorage.getItem('minevex_skipped_version') } catch { return null }
  })
  const [launcherConfig, setLauncherConfig] = useState<LauncherConfig>({ announcements: [], disabled: [], platform: 'pc' })
  const [dismissedAnnIds, setDismissedAnnIds] = useState<string[]>(() => readDismissedAnnouncements())
  const [news, setNews] = useState<SiteNewsItem[]>([])
  const [newsLoaded, setNewsLoaded] = useState(false)
  const [siteConnected, setSiteConnected] = useState(false)
  const [accountModalOpen, setAccountModalOpen] = useState(false)
  const [diagnosticError, setDiagnosticError] = useState<DiagnosticError | null>(null)
  const [toasts, setToasts] = useState<Toast[]>([])
  const [preflight, setPreflight] = useState<{ issues: LaunchIssue[]; serverAddress: string | null } | null>(null)
  const [preflightBusy, setPreflightBusy] = useState(false)
  const logsRef = useRef<string[]>([])
  const launchingRef = useRef(false)
  useEffect(() => { logsRef.current = logs }, [logs])

  const handleSkipVersion = useCallback((ver: string | null) => {
    setSkippedVersion(ver)
    try {
      if (ver) localStorage.setItem('minevex_skipped_version', ver)
      else localStorage.removeItem('minevex_skipped_version')
    } catch {}
  }, [])

  const notify = useCallback((kind: Toast['kind'], title: string, detail?: string) => {
    const id = `${Date.now()}-${Math.random().toString(36).slice(2, 6)}`
    setToasts(prev => [...prev.slice(-3), { id, kind, title, detail }])
    window.setTimeout(() => setToasts(prev => prev.filter(t => t.id !== id)), 4500)
  }, [])

  const loadAccounts = useCallback(async () => {
    const res = await mvx().accounts.list()
    setAccounts(res.accounts)
    setActiveAccountId(res.activeAccountId)
  }, [])

  const loadProfiles = useCallback(async () => {
    const res = await mvx().profiles.list()
    setProfiles(res.profiles)
    setActiveProfileId(res.activeProfileId)
  }, [])

  useEffect(() => {
    let alive = true
    const boot = async () => {
      try {
        setBootProgress(30)
        setBootStage('Loading accounts...')
        await loadAccounts()
        if (!alive) return

        setBootProgress(62)
        setBootStage('Loading profiles...')
        await loadProfiles()
        if (!alive) return

        setBootProgress(86)
        setBootStage('Connecting to minevex.site...')
        const [st, lg, dl, up] = await Promise.all([
          mvx().launcher.getStatus(),
          mvx().launcher.getLogs(),
          mvx().downloads.list(),
          mvx().updates.getState(),
        ])
        if (!alive) return
        setLaunchStatus(st)
        setLogs(lg)
        setDownloads(dl)
        setUpdateState(up)

        // Fetch live news & run real update check against minevex.site without blocking splash
        void mvx().site.feed()
          .then(feed => {
            if (!alive) return
            setSiteConnected(Boolean(feed.connected))
            setNews(Array.isArray(feed.news) ? feed.news : [])
          })
          .catch(() => {
            if (alive) setSiteConnected(false)
          })
          .finally(() => {
            if (alive) setNewsLoaded(true)
          })

        // Admin launcher control (announcements + disabled versions), fail-open.
        void fetchLauncherConfig()
          .then(cfg => { if (alive) setLauncherConfig(cfg) })
          .catch(() => {})

        void mvx().updates.check()
          .then(next => {
            if (!alive) return
            setUpdateState(next)
            if (next.status === 'available' && next.latestVersion) {
              const skipped = localStorage.getItem('minevex_skipped_version')
              if (skipped !== next.latestVersion) {
                setUpdateModalOpen(true)
              }
            }
          })
          .catch(() => {})

        setBootProgress(100)
        setBootStage('Ready')
      } finally {
        window.setTimeout(() => { if (alive) setBootDone(true) }, 220)
      }
    }
    void boot()

    const offStatus = mvx().launcher.onStatus(async next => {
      setLaunchStatus(next)
      if (next.state === 'crashed') {
        // The streamed log events can still be in flight when the crash status
        // arrives, so read the authoritative log buffer from the backend.
        let freshLogs = logsRef.current
        try {
          const latest = await mvx().launcher.getLogs()
          if (Array.isArray(latest) && latest.length > 0) {
            freshLogs = latest
            logsRef.current = latest
            setLogs(latest)
          }
        } catch {}
        setDiagnosticError({
          context: 'Minecraft Game Process Exited Unexpectedly',
          message: next.message || `Game exited with code ${next.exitCode ?? -1}.`,
          logs: freshLogs,
        })
      }
    })
    const offLog = mvx().launcher.onLog(line => setLogs(prev => [...prev.slice(-399), line]))
    const offDl = mvx().downloads.onChange(setDownloads)
    const offUpd = mvx().updates.onChange(setUpdateState)
    return () => { alive = false; offStatus(); offLog(); offDl(); offUpd() }
  }, [loadAccounts, loadProfiles])

  const isSupportedMc = (v?: string | null) => v === '26.3' || v === '1.21.11' || v === '1.21.1'
  const activeAccount = accounts.find(a => a.id === activeAccountId) ?? accounts[0] ?? null
  const activeProfile =
    profiles.find(p => p.id === activeProfileId && isSupportedMc(p.mcVersion)) ??
    profiles.find(p => isSupportedMc(p.mcVersion)) ??
    profiles[0] ??
    null

  const cfgAppBlock = appBlockReason(launcherConfig, updateState.currentVersion)
  const bannerAnnouncement = launcherConfig.announcements.find(a => a.id && !dismissedAnnIds.includes(a.id)) ?? null
  const handleDismissAnnouncement = useCallback((id: string) => {
    persistDismissedAnnouncement(id)
    setDismissedAnnIds(prev => [...new Set([...prev, id])])
  }, [])

  const handleSelectProfile = async (id: string) => {
    const target = profiles.find(p => p.id === id)
    const targetBlock = target ? mcBlockReason(launcherConfig, target.mcVersion) : null
    if (target && targetBlock) {
      notify('error', 'Version Disabled', `Minecraft ${target.mcVersion} is currently disabled.\n\n${targetBlock}`)
      return
    }
    if (target && !isSupportedMc(target.mcVersion)) {
      notify('info', 'Version Disabled', `MC ${target.mcVersion} is disabled. Supported versions: Minecraft 26.3, 1.21.11 and 1.21.1.`)
      return
    }
    await mvx().profiles.setActive(id)
    setActiveProfileId(id)
  }

  const handlePlay = async (serverAddress?: string | null, skipPreflight = false) => {
    // A ref lock closes the gap before the first async status event arrives, so rapid
    // double clicks cannot start two Minecraft processes.
    if (launchingRef.current) return
    if (launchStatus.state === 'preparing' || launchStatus.state === 'downloading' ||
        launchStatus.state === 'launching' || launchStatus.state === 'running') {
      notify('info', 'Already launching', 'Minecraft is already starting or running.')
      return
    }
    if (!activeProfile) {
      notify('error', 'No profile selected', 'Create or select a profile first.')
      return
    }
    if (cfgAppBlock) {
      notify('error', 'Version Disabled', `Minevex Client v${updateState.currentVersion} can no longer be used.\n\n${cfgAppBlock}`)
      return
    }
    const activeBlock = mcBlockReason(launcherConfig, activeProfile.mcVersion)
    if (activeBlock) {
      notify('error', 'Version Disabled', `Minecraft ${activeProfile.mcVersion} is currently disabled.\n\n${activeBlock}`)
      return
    }
    if (!isSupportedMc(activeProfile.mcVersion)) {
      notify('error', 'Unsupported Version', `MC ${activeProfile.mcVersion} is disabled. Supported versions: Minecraft 26.3, 1.21.11 and 1.21.1.`)
      return
    }
    if (!activeAccount) {
      setAccountModalOpen(true)
      notify('info', 'Account required', 'Sign in with Microsoft or create an Offline account to play.')
      return
    }
    // Known crash combinations (e.g. VulkanMod + Meteor Client) are shown as an alert first.
    // The player decides: fix and continue, continue anyway, or never ask again.
    if (!skipPreflight) {
      try {
        const issues = await mvx().launcher.preflight(activeProfile.id)
        if (issues.length > 0) {
          setPreflight({ issues, serverAddress: serverAddress ?? null })
          return
        }
      } catch {
        // A failed scan must never block launching.
      }
    }
    launchingRef.current = true
    try {
      await mvx().launcher.play(activeProfile.id, serverAddress ?? null)
      await loadProfiles()
      notify('success', 'Launching Minecraft', serverAddress ? `Connecting to ${serverAddress}` : `${activeProfile.name} (${activeProfile.mcVersion})`)
    } catch (e) {
      const msg = errorText(e, 'Could not launch Minecraft.')
      setDiagnosticError({
        context: `Launch Failed (${activeProfile.name} · MC ${activeProfile.mcVersion})`,
        message: msg,
        logs: logsRef.current,
      })
      notify('error', 'Launch failed', msg)
    } finally {
      launchingRef.current = false
    }
  }

  const finishPreflight = async (fix: boolean, dontAskIds: string[]) => {
    if (!preflight || !activeProfile) return
    setPreflightBusy(true)
    try {
      if (dontAskIds.length > 0) await mvx().launcher.preflightIgnore(dontAskIds)
      if (fix) {
        const ids = preflight.issues.filter(i => i.fixLabel && i.disableFiles.length > 0).map(i => i.id)
        const notes = await mvx().launcher.preflightFix(activeProfile.id, ids)
        if (notes.length > 0) notify('info', 'Mods disabled', `${notes.length} file(s) renamed to .disabled. Re-enable them any time from the Mods tab.`)
      }
    } catch (e) {
      notify('error', 'Could not apply fix', errorText(e, 'Unexpected error.'))
    } finally {
      setPreflightBusy(false)
    }
    const addr = preflight.serverAddress
    setPreflight(null)
    await handlePlay(addr, true)
  }

  const handleStop = async () => {
    await mvx().launcher.stop()
    notify('info', 'Minecraft stopped', 'Game process terminated.')
  }

  const handleCheckUpdates = useCallback(async (manual = false) => {
    try {
      const next = await mvx().updates.check()
      setUpdateState(next)
      if (manual) {
        if (next.status === 'available' && next.latestVersion) {
          setUpdateModalOpen(true)
          notify('info', `Update v${next.latestVersion} available`, 'Review the changelog or install whenever ready.')
        } else if (next.status === 'up-to-date') {
          notify('success', 'Minevex Client is up to date', `Running latest version v${next.currentVersion}.`)
        } else if (next.error) {
          notify('error', 'Update check failed', next.error)
        }
      }
    } catch (e) {
      if (manual) {
        notify('error', 'Update check failed', errorText(e, 'Could not reach minevex.site.'))
      }
    }
  }, [notify])

  const handleInstallUpdate = useCallback(async () => {
    try {
      await mvx().updates.install()
      notify('success', 'Update Applied', 'Restarting Minevex Client into the new version...')
    } catch (e) {
      notify('error', 'Update failed', errorText(e, 'Could not download or apply update.'))
    }
  }, [notify])

  return (
    <>
      {/* Startup Splash with Live Percentage */}
      {!bootDone && (
        <div className="fixed inset-0 z-[100] flex flex-col items-center justify-center bg-[#0E0E11]">
          <img src={minevexLogo} alt="Minevex Client" className="h-14 w-14 rounded-xl" />
          <h1 className="mt-3.5 text-base font-bold text-[#F8FAFC]">{BRAND.name}</h1>
          <div className="mt-4 w-60">
            <div className="mb-1.5 flex items-center justify-between text-[11px]">
              <span className="font-normal text-[#94A3B8]">{bootStage}</span>
              <span className="font-mono font-semibold tabular-nums text-[#38BDF8]">{bootProgress}%</span>
            </div>
            <div className="h-1.5 w-full overflow-hidden rounded-full bg-white/[0.08]">
              <div
                className="h-full bg-gradient-to-r from-[#8B5CF6] to-[#38BDF8] transition-all duration-200"
                style={{ width: `${bootProgress}%` }}
              />
            </div>
          </div>
        </div>
      )}

      <LauncherLayout
        activeNav={nav}
        onNav={setNav}
        accounts={accounts}
        activeAccount={activeAccount}
        activeProfile={activeProfile}
        launchStatus={launchStatus}
        downloads={downloads}
        logs={logs}
        consoleOpen={consoleOpen}
        siteConnected={siteConnected}
        updateState={updateState}
        onOpenUpdates={() => setUpdateModalOpen(true)}
        onToggleConsole={() => setConsoleOpen(v => !v)}
        onClearLogs={() => setLogs([])}
        onPlayGame={() => handlePlay(null)}
        onStopGame={handleStop}
        onSelectAccount={async id => {
          await mvx().accounts.setActive(id)
          await loadAccounts()
          const picked = accounts.find(a => a.id === id)
          if (picked) notify('info', 'Account switched', `Active player: ${picked.username}`)
        }}
        onOpenAccountModal={() => setAccountModalOpen(true)}
        onSignOut={async () => {
          if (activeAccount) {
            await mvx().accounts.remove(activeAccount.id)
            await loadAccounts()
            notify('info', 'Signed out', activeAccount.username)
          }
        }}
        notify={notify}
      >
        {bannerAnnouncement && !cfgAppBlock && (
          <div className="mx-auto w-full max-w-[1160px]">
            <LauncherAnnouncementBanner announcement={bannerAnnouncement} onDismiss={handleDismissAnnouncement} />
          </div>
        )}
        {nav === 'home' && (
          <HomePage
            activeAccount={activeAccount}
            profiles={profiles}
            activeProfile={activeProfile}
            launchStatus={launchStatus}
            updateState={updateState}
            news={news}
            newsLoaded={newsLoaded}
            onSelectProfile={handleSelectProfile}
            onRefreshProfiles={loadProfiles}
            onPlay={handlePlay}
            onStop={handleStop}
            onOpenAccounts={() => setAccountModalOpen(true)}
            onNav={setNav}
            notify={notify}
          />
        )}
        {nav === 'play' && (
          <PlayPage
            profiles={profiles}
            activeProfile={activeProfile}
            launchStatus={launchStatus}
            logs={logs}
            onRefresh={loadProfiles}
            onSelectProfile={handleSelectProfile}
            onPlay={handlePlay}
            onStop={handleStop}
            notify={notify}
          />
        )}
        {nav === 'versions' && (
          <VersionsPage
            disabledMc={disabledMcMap(launcherConfig)}
            activeProfile={activeProfile}
            onPlay={handlePlay}
            onRefreshProfiles={loadProfiles}
            onNav={setNav}
            notify={notify}
          />
        )}
        {nav === 'mods' && (
          <ModsPage
            activeProfile={activeProfile}
            onRefreshProfiles={loadProfiles}
            onError={(context, message) => setDiagnosticError({ context, message, logs: logsRef.current })}
            notify={notify}
          />
        )}
        {nav === 'skins' && (
          <SkinsPage
            activeAccount={activeAccount}
            activeProfile={activeProfile}
            paused={launchStatus.state === 'running' || launchStatus.state === 'launching'}
            notify={notify}
          />
        )}
        {nav === 'imports' && (
          <ImportsPage
            activeProfile={activeProfile}
            onRefreshProfiles={loadProfiles}
            notify={notify}
          />
        )}
        {nav === 'hud' && <HudEditorPage activeProfile={activeProfile} onSaved={loadProfiles} notify={notify} />}
        {nav === 'accounts' && <AccountsPage accounts={accounts} activeAccountId={activeAccountId} onChanged={loadAccounts} notify={notify} />}
        {nav === 'settings' && (
          <SettingsPage
            activeProfile={activeProfile}
            onRefreshProfiles={loadProfiles}
            updateState={updateState}
            onCheckUpdates={() => handleCheckUpdates(true)}
            onOpenUpdates={() => setUpdateModalOpen(true)}
            onInstallUpdate={handleInstallUpdate}
            notify={notify}
          />
        )}
      </LauncherLayout>

      {bootDone && cfgAppBlock && (
        <LauncherBlockedModal appVersion={updateState.currentVersion} reason={cfgAppBlock} />
      )}

      <AccountModal
        open={accountModalOpen}
        accounts={accounts}
        activeAccountId={activeAccountId}
        onClose={() => setAccountModalOpen(false)}
        onChanged={loadAccounts}
        notify={notify}
      />

      <UpdateModal
        open={updateModalOpen}
        updateState={updateState}
        downloads={downloads}
        skippedVersion={skippedVersion}
        onClose={() => setUpdateModalOpen(false)}
        onCheck={() => handleCheckUpdates(true)}
        onInstall={handleInstallUpdate}
        onSkipVersion={handleSkipVersion}
      />

      <PreflightModal
        issues={preflight?.issues ?? null}
        busy={preflightBusy}
        onFixAndPlay={ids => void finishPreflight(true, ids)}
        onPlayAnyway={ids => void finishPreflight(false, ids)}
        onCancel={() => setPreflight(null)}
      />

      <ErrorModal
        error={diagnosticError}
        onClose={() => setDiagnosticError(null)}
        onOpenConsole={() => setConsoleOpen(true)}
      />

      {/* Desktop Toast Notifications */}
      <div className="pointer-events-none fixed bottom-12 right-4 z-50 flex w-80 flex-col gap-2">
        {toasts.map(t => {
          const Icon = t.kind === 'success' ? CheckCircle2 : t.kind === 'error' ? AlertCircle : Info
          return (
            <div key={t.id} className="toast-slide pointer-events-auto flex items-start gap-3 rounded-lg border border-white/10 bg-[#18181B]/95 p-3.5 shadow-2xl backdrop-blur-xl">
              <Icon size={16} className="mt-0.5 shrink-0 text-[#94A3B8]" />
              <div className="min-w-0 flex-1">
                <p className="text-xs font-semibold text-[#F8FAFC]">{t.title}</p>
                {t.detail && <p className="mt-0.5 text-[11px] font-normal text-[#94A3B8]">{t.detail}</p>}
              </div>
              <button onClick={() => setToasts(prev => prev.filter(x => x.id !== t.id))} className="text-[#94A3B8] hover:text-white"><X size={13} /></button>
            </div>
          )
        })}
      </div>
    </>
  )
}
