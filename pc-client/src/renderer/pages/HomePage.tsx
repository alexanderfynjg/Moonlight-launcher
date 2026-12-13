import { useEffect, useState } from 'react'
import { ChevronDown, FolderOpen, Pencil } from 'lucide-react'
import type { AccountRecord, LaunchStatus, ProfileRecord, UpdateState } from '../../shared/types'
import { mvx } from '../services/client'
import type { NavId } from '../layouts/LauncherLayout'
import MinecraftIcon, { getProfileMcIcon } from '../components/MinecraftIcon'
import SkinViewer3D from '../components/SkinViewer3D'

export interface SiteNewsItem {
  version: string
  date: string
  title: string
  summary: string
  url: string
}

export default function HomePage({
  activeAccount,
  profiles,
  activeProfile,
  launchStatus,
  onSelectProfile,
  onNav,
  notify,
}: {
  activeAccount: AccountRecord | null
  profiles: ProfileRecord[]
  activeProfile: ProfileRecord | null
  launchStatus: LaunchStatus
  updateState: UpdateState
  news: SiteNewsItem[]
  newsLoaded: boolean
  onSelectProfile: (id: string) => void
  onRefreshProfiles: () => Promise<void>
  onPlay: (serverAddress?: string | null) => void
  onStop: () => void
  onOpenAccounts: () => void
  onNav: (id: NavId) => void
  notify: (kind: 'success' | 'error' | 'info', title: string, detail?: string) => void
}) {
  const [pickerOpen, setPickerOpen] = useState(false)
  const [hide3d, setHide3d] = useState(() => localStorage.getItem('minevex_hide_3d') === '1')

  useEffect(() => {
    const onPrefs = () => setHide3d(localStorage.getItem('minevex_hide_3d') === '1')
    window.addEventListener('minevex:prefs', onPrefs)
    return () => window.removeEventListener('minevex:prefs', onPrefs)
  }, [])

  const isBusy =
    launchStatus.state === 'preparing' ||
    launchStatus.state === 'downloading' ||
    launchStatus.state === 'launching'
  const isRunning = launchStatus.state === 'running'

  const mcVersion = activeProfile?.mcVersion ?? '1.21.11'
  const loaderLabel = activeProfile?.modLoader
    ? activeProfile.modLoader.charAt(0).toUpperCase() + activeProfile.modLoader.slice(1)
    : 'Fabric'
  const javaLabel = mcVersion === '26.3' ? 'Java 25' : 'Java 21'

  return (
    <div className="relative flex h-full w-full flex-col justify-end pb-5">
      {/* Grounded 3D Player Character Standing on Floor Facing the Sunlit Window (Spring-Back Rotation on Release!) */}
      {!hide3d && (
        <div
          onDoubleClick={() => onNav('skins')}
          title="Hold & drag to rotate 360° (returns to window on release) · Double-click for Skin Studio"
          className="pointer-events-auto absolute bottom-0 left-[55%] z-10 flex flex-col items-center select-none"
        >
          {/* Warm golden sunlit rim glow from the window */}
          <div
            className="pointer-events-none absolute right-4 top-10 h-56 w-40 blur-2xl"
            style={{
              background:
                'radial-gradient(ellipse 55% 60% at 62% 44%, rgba(255,241,186,0.28) 0%, rgba(255,224,130,0.08) 55%, transparent 80%)',
              mixBlendMode: 'screen',
            }}
          />
          {/* Realistic diagonal sunbeam cast shadow + grounded contact shadow directly under both boots */}
          <div
            className="pointer-events-none absolute -bottom-1 -left-8 h-8 w-52 blur-[5px]"
            style={{
              background:
                'radial-gradient(ellipse 56% 52% at 64% 50%, rgba(10,6,3,0.80) 0%, rgba(16,10,5,0.42) 55%, rgba(16,10,5,0) 100%)',
              transform: 'rotate(-8deg) skewX(-38deg)',
            }}
          />
          <div
            className="pointer-events-none absolute bottom-[2px] left-1/2 h-4 w-28 -translate-x-1/2 blur-[3px]"
            style={{
              background:
                'radial-gradient(ellipse 54% 54% at 50% 50%, rgba(4,2,1,0.92) 0%, rgba(4,2,1,0) 100%)',
            }}
          />

          <span className="relative z-20 -mb-9 rounded-md bg-[#09090B]/55 px-2.5 py-0.5 font-mono text-xs font-bold tracking-wide text-white backdrop-blur-md drop-shadow-[0_1px_6px_rgba(0,0,0,0.85)]">
            {activeAccount?.username ?? 'Steve'}
          </span>

          <div
            className="relative z-10"
            style={{
              filter:
                'drop-shadow(-5px 6px 10px rgba(10,6,3,0.48)) drop-shadow(3px -1px 7px rgba(255,240,185,0.34))',
            }}
          >
            <SkinViewer3D
              username={activeAccount?.username ?? 'Steve'}
              profileId={activeProfile?.id}
              paused={isBusy || isRunning}
              width={248}
              height={320}
              zoom={0.95}
              groundAlign={true}
              defaultPose="window"
              forcedCape="none"
              springBackOnRelease={true}
              showControls={false}
              notify={notify}
            />
          </div>
        </div>
      )}

      {/* Ultra-Clean Lower-Left Hero (padded right of the left vertical glass dock so profile title is never covered) */}
      <div className="relative z-20 max-w-xl space-y-2.5 pl-[88px]">
        <div className="relative flex items-center gap-3">
          <h1 className="max-w-[380px] truncate text-4xl font-extrabold tracking-tight text-white drop-shadow-[0_6px_26px_rgba(0,0,0,0.58)] sm:text-[46px] sm:leading-[1.06]">
            {activeProfile?.name || `Minevex ${mcVersion}`}
          </h1>

          <button
            type="button"
            onClick={() => setPickerOpen(v => !v)}
            title="Switch active profile"
            className="grid h-9 w-9 shrink-0 place-items-center rounded-full border border-white/[0.14] bg-[#0C0C10]/60 text-white shadow-lg backdrop-blur-xl transition hover:border-white/35 hover:bg-[#18181B]"
          >
            <ChevronDown size={16} className={`transition-transform duration-150 ${pickerOpen ? 'rotate-180' : ''}`} />
          </button>

          <button
            type="button"
            onClick={() => onNav('play')}
            title="Edit profiles & instances"
            className="grid h-9 w-9 shrink-0 place-items-center rounded-full border border-white/[0.14] bg-[#0C0C10]/60 text-[#F4F4F5] shadow-lg backdrop-blur-xl transition hover:border-white/35 hover:text-white"
          >
            <Pencil size={14} />
          </button>

          {activeProfile && (
            <button
              type="button"
              onClick={() => void mvx().window.openFolder(activeProfile.gameDir)}
              title="Open instance folder"
              className="grid h-9 w-9 shrink-0 place-items-center rounded-full border border-white/[0.14] bg-[#0C0C10]/60 text-[#F4F4F5] shadow-lg backdrop-blur-xl transition hover:border-white/35 hover:text-white"
            >
              <FolderOpen size={14} />
            </button>
          )}

          {pickerOpen && (
            <div className="animate-pop absolute bottom-full left-0 z-40 mb-3 w-80 max-h-64 overflow-y-auto rounded-2xl border border-white/15 bg-[#111114]/95 p-2 shadow-2xl backdrop-blur-2xl">
              {profiles.map(p => {
                const supported = p.mcVersion === '1.21.1' || p.mcVersion === '1.21.11' || p.mcVersion === '26.3'
                return (
                  <button
                    key={p.id}
                    type="button"
                    onClick={() => {
                      if (!supported) {
                        notify('info', 'Version Disabled', `MC ${p.mcVersion} is disabled. Supported: 1.21.1, 1.21.11 and 26.3.`)
                        return
                      }
                      onSelectProfile(p.id)
                      setPickerOpen(false)
                    }}
                    className={`flex w-full items-center justify-between gap-2 rounded-xl px-3 py-2 text-left text-xs transition ${
                      !supported
                        ? 'cursor-not-allowed text-[#71717A] opacity-45'
                        : p.id === activeProfile?.id
                          ? 'bg-white/[0.10] font-semibold text-white'
                          : 'text-[#D4D4D8] hover:bg-white/[0.06] hover:text-white'
                    }`}
                  >
                    <span className="flex min-w-0 items-center gap-2.5">
                      <MinecraftIcon icon={getProfileMcIcon(p.id, p.kind)} size={20} />
                      <span className="truncate">{p.name}</span>
                    </span>
                    <span className="shrink-0 font-mono text-[10.5px] text-[#A1A1AA]">
                      {p.mcVersion}
                    </span>
                  </button>
                )
              })}
            </div>
          )}
        </div>

        {/* Clean Neutral Metadata Line (Non-purple Fabric pill!) */}
        <div className="flex items-center gap-2.5 text-sm font-semibold text-white/90 drop-shadow-[0_2px_10px_rgba(0,0,0,0.65)]">
          <span>{mcVersion}</span>
          <span className="text-white/35">|</span>
          <span className="rounded-md border border-white/[0.22] bg-white/[0.14] px-2.5 py-0.5 text-xs font-bold text-white backdrop-blur-md">
            {loaderLabel}
          </span>
          <span className="text-white/35">|</span>
          <span>{javaLabel}</span>
        </div>

        {/* Launch progress bar ONLY shown while actively preparing/downloading/launching */}
        {isBusy && (
          <div className="max-w-xs space-y-1 pt-1">
            <div className="flex items-center justify-between text-[11px] text-[#E4E4E7]">
              <span className="truncate">{launchStatus.message || 'Launching...'}</span>
              <span className="font-mono text-white">{launchStatus.progress}%</span>
            </div>
            <div className="h-1.5 w-full overflow-hidden rounded-full bg-white/15">
              <div
                className="h-full rounded-full bg-[#8B5CF6] transition-all duration-300"
                style={{ width: `${Math.max(6, launchStatus.progress)}%` }}
              />
            </div>
          </div>
        )}
      </div>
    </div>
  )
}
