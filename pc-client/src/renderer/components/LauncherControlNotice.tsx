import { AlertTriangle, Ban, ExternalLink, Info, Megaphone, Wrench, X } from 'lucide-react'
import type { LauncherAnnouncement } from '../services/launcherControl'
import { mvx } from '../services/client'

const tone: Record<string, { pill: string; icon: typeof Info; label: string }> = {
  info: { pill: 'border-sky-500/30 bg-sky-500/10 text-sky-200', icon: Info, label: 'Info' },
  update: { pill: 'border-[#8B5CF6]/40 bg-[#8B5CF6]/15 text-[#C4B5FD]', icon: Megaphone, label: 'Update' },
  maintenance: { pill: 'border-amber-500/30 bg-amber-500/10 text-amber-200', icon: Wrench, label: 'Maintenance' },
  warning: { pill: 'border-rose-500/40 bg-rose-500/10 text-rose-200', icon: AlertTriangle, label: 'Warning' },
}

function toneFor(type?: string) {
  return tone[(type ?? 'info').toLowerCase()] ?? tone.info
}

/** Dismissible Minevex-styled banner for the newest unseen launcher announcement. */
export function LauncherAnnouncementBanner({
  announcement,
  onDismiss,
}: {
  announcement: LauncherAnnouncement
  onDismiss: (id: string) => void
}) {
  const t = toneFor(announcement.type)
  const Icon = t.icon
  return (
    <div className="mb-4 flex items-start gap-3 rounded-2xl border border-[#8B5CF6]/30 bg-[#111114]/95 px-4 py-3.5 shadow-[0_14px_36px_rgba(0,0,0,0.45)]">
      <div className="grid h-9 w-9 shrink-0 place-items-center rounded-xl border border-white/[0.12] bg-white/[0.06] text-[#C4B5FD]">
        <Icon size={16} />
      </div>
      <div className="min-w-0 flex-1">
        <div className="flex flex-wrap items-center gap-2">
          <span className={`rounded-full border px-2 py-0.5 text-[10px] font-bold uppercase tracking-wider ${t.pill}`}>
            {announcement.type ?? 'Info'}
          </span>
          <span className="text-[10px] font-bold uppercase tracking-[0.14em] text-[#71717A]">Minevex Launcher</span>
        </div>
        <p className="mt-1.5 text-sm font-bold text-[#FAFAFA]">{announcement.title}</p>
        {announcement.body && (
          <p className="mt-0.5 max-h-28 overflow-y-auto whitespace-pre-line text-xs leading-relaxed text-[#A1A1AA]">
            {announcement.body}
          </p>
        )}
      </div>
      <button
        type="button"
        onClick={() => onDismiss(announcement.id)}
        aria-label="Dismiss announcement"
        className="grid h-7 w-7 shrink-0 place-items-center rounded-lg border border-white/[0.12] bg-white/[0.06] text-[#A1A1AA] transition hover:border-white/30 hover:text-white"
      >
        <X size={13} />
      </button>
    </div>
  )
}

/** Blocking Minevex-styled modal shown when this exact app version is disabled. */
export function LauncherBlockedModal({
  appVersion,
  reason,
}: {
  appVersion: string
  reason: string
}) {
  return (
    <div className="fixed inset-0 z-[95] flex items-center justify-center bg-black/75 p-4 backdrop-blur-sm">
      <div className="animate-pop mvx-card flex max-h-[84vh] w-full max-w-lg flex-col overflow-hidden border-[#27272A] bg-[#0F0F13]">
        <div className="h-[2px] w-full bg-rose-500" />
        <div className="flex items-start justify-between gap-4 border-b border-white/[0.08] bg-[#141418] px-5 py-4">
          <div>
            <div className="flex items-center gap-2">
              <span className="inline-flex items-center gap-1 rounded-md border border-rose-500/40 bg-rose-500/10 px-1.5 py-0.5 text-[9px] font-bold uppercase tracking-wider text-rose-200">
                <Ban size={10} /> Version disabled
              </span>
              <span className="font-mono text-[10px] font-medium text-[#71717A]">v{appVersion}</span>
            </div>
            <h2 className="mt-2 text-sm font-bold text-[#FAFAFA]">This version can no longer be used</h2>
            <p className="mt-1 text-xs text-[#A1A1AA]">
              Minevex Client v{appVersion} is disabled by the Minevex team. Please update to the latest release to keep playing.
            </p>
          </div>
        </div>
        <div className="space-y-4 p-5">
          <div className="rounded-xl border border-white/[0.08] bg-[#141417] px-3.5 py-3">
            <p className="text-[10px] font-bold uppercase tracking-[0.14em] text-[#71717A]">Reason</p>
            <p className="mt-1 whitespace-pre-line text-xs leading-relaxed text-[#D4D4D8]">{reason}</p>
          </div>
        </div>
        <div className="flex flex-wrap items-center justify-end gap-2 border-t border-white/[0.07] bg-[#141417] px-5 py-3.5">
          <button
            type="button"
            onClick={() => void mvx().window.close()}
            className="mvx-btn-ghost py-1.5 text-xs"
          >
            Close
          </button>
          <button
            type="button"
            onClick={() => void mvx().window.openExternal('https://minevex.site/client/download')}
            className="mvx-btn-primary py-1.5 text-xs"
          >
            <ExternalLink size={13} /> Open download page
          </button>
        </div>
      </div>
    </div>
  )
}
