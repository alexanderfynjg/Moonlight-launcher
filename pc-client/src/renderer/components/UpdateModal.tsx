import { ArrowDownToLine, Check, ExternalLink, RefreshCw, ShieldCheck, X } from 'lucide-react'
import type { DownloadItem, UpdateState } from '../../shared/types'
import { BRAND } from '../../shared/constants'
import { formatBytes, mvx } from '../services/client'

export default function UpdateModal({
  open,
  updateState,
  downloads,
  skippedVersion,
  onClose,
  onCheck,
  onInstall,
  onSkipVersion,
}: {
  open: boolean
  updateState: UpdateState
  downloads: DownloadItem[]
  skippedVersion: string | null
  onClose: () => void
  onCheck: () => Promise<void>
  onInstall: () => Promise<void>
  onSkipVersion: (version: string | null) => void
}) {
  if (!open) return null

  const isAvailable = updateState.status === 'available'
  const isDownloading = updateState.status === 'downloading' || updateState.status === 'applying'
  const isApplying = updateState.status === 'applying'
  const isDownloaded = updateState.status === 'downloaded'
  const isChecking = updateState.status === 'checking'
  // Prefer the byte-level tracker over the coarse updater state. It reports
  // real percentages and keeps `percent` null when the server sent no size.
  const trackedUpdate =
    downloads
      .slice()
      .reverse()
      .find(d => d.id.startsWith('update-') || d.id.startsWith('staged-build-')) ?? null
  const pct = trackedUpdate ? trackedUpdate.percent : updateState.progress ?? null
  const releases = updateState.releases ?? []
  const changes = updateState.changes ?? []
  const latestVer = updateState.latestVersion ?? updateState.currentVersion
  const pkgSize = updateState.binarySizeBytes ?? updateState.sizeBytes

  return (
    <div className="fixed inset-0 z-[90] flex items-center justify-center bg-black/75 p-4 backdrop-blur-sm">
      <div className="animate-pop mvx-card flex max-h-[84vh] w-full max-w-lg flex-col overflow-hidden border-[#27272A] bg-[#0F0F13]">
        <div className="h-[2px] w-full bg-[#8B5CF6]" />
        {/* Header */}
        <div className="flex items-start justify-between gap-4 border-b border-white/[0.08] bg-[#141418] px-5 py-4">
          <div>
            <div className="flex items-center gap-2">
              <span className="rounded-md bg-[#8B5CF6] px-1.5 py-0.5 font-mono text-[9px] font-bold uppercase tracking-wider text-white">
                {isAvailable || isDownloading || isDownloaded ? 'Update' : 'Channel'}
              </span>
              <h2 className="text-sm font-bold text-[#FAFAFA]">
                {isAvailable || isDownloading || isDownloaded
                  ? `Minevex Client v${latestVer}`
                  : 'Minevex Client Updates'}
              </h2>
              <span className="rounded-md border border-white/[0.09] bg-[#0B0B0E] px-2 py-0.5 font-mono text-[10px] font-medium text-[#A1A1AA]">
                v{updateState.currentVersion}
              </span>
            </div>
            <p className="mt-1 text-xs text-[#A1A1AA]">
              {isAvailable
                ? 'A newer version is ready on minevex.site. Updates apply directly in place.'
                : isApplying
                  ? 'Applying verified update directly to minevex-client.exe...'
                  : isDownloading
                    ? 'Downloading verified binary update from minevex.site...'
                    : isDownloaded
                      ? 'Update applied cleanly. Restarting Minevex Client...'
                      : 'Connected to minevex.site release channel.'}
            </p>
          </div>
          <button
            type="button"
            disabled={isDownloading}
            onClick={onClose}
            className="rounded p-1 text-[#94A3B8] transition hover:bg-white/[0.06] hover:text-[#F8FAFC] disabled:opacity-40"
            aria-label="Close"
          >
            <X size={16} />
          </button>
        </div>

        {/* Body */}
        <div className="flex-1 space-y-4 overflow-y-auto p-5">
          {updateState.error && (
            <div className="rounded-md border border-rose-500/30 bg-rose-500/10 px-3.5 py-2.5 text-xs text-rose-200">
              {updateState.error}
            </div>
          )}

          {/* Download & In-Place Swap Progress */}
          {(isDownloading || isDownloaded || trackedUpdate) && (
            <div className="rounded-md border border-white/[0.08] bg-[#141417] p-3.5">
              <div className="flex items-center justify-between text-xs">
                <span className="font-medium text-[#F8FAFC]">
                  {isDownloaded
                    ? 'Restarting into v' + latestVer + '...'
                    : isApplying
                      ? 'Updating minevex-client.exe in place...'
                      : `Downloading Minevex Client v${latestVer}...`}
                </span>
                <span className="font-mono font-semibold tabular-nums text-[#F8FAFC]">
                  {pct != null ? `${pct}%` : '...'}
                </span>
              </div>
              <div className="mt-2 h-1.5 w-full overflow-hidden rounded-full bg-white/[0.08]">
                <div
                  className={`h-full rounded-full bg-[#8B5CF6] transition-all duration-150 ${
                    pct == null ? 'w-1/3 animate-pulse' : ''
                  }`}
                  style={pct != null ? { width: `${Math.max(3, Math.min(100, pct))}%` } : undefined}
                />
              </div>
              {(trackedUpdate || typeof updateState.downloadedBytes === 'number') && (
                <p className="mt-1.5 font-mono text-[11px] text-[#94A3B8]">
                  {trackedUpdate
                    ? `${formatBytes(trackedUpdate.bytesDownloaded)}${trackedUpdate.totalBytes != null ? ` / ${formatBytes(trackedUpdate.totalBytes)}` : ''}`
                    : `${formatBytes(updateState.downloadedBytes ?? 0)}${updateState.totalBytes != null ? ` / ${formatBytes(updateState.totalBytes)}` : ''}`}
                </p>
              )}
            </div>
          )}

          {/* Latest Release Highlights / Changelogs */}
          <div className="space-y-2.5">
            <div className="flex items-center justify-between">
              <p className="text-xs font-semibold text-[#F8FAFC]">
                {updateState.releaseTitle || `Release v${latestVer}`}
              </p>
              {updateState.releaseDate && (
                <span className="font-mono text-[11px] text-[#94A3B8]">{updateState.releaseDate}</span>
              )}
            </div>

            {updateState.releaseNotes && (
              <p className="text-xs leading-relaxed text-[#94A3B8]">{updateState.releaseNotes}</p>
            )}

            {changes.length > 0 ? (
              <div className="divide-y divide-white/[0.06] rounded-xl border border-white/[0.08] bg-[#141418]">
                {changes.map((c, idx) => {
                  const catLower = c.category.toLowerCase()
                  const badgeTone = catLower.includes('fix')
                    ? 'border-emerald-500/30 bg-emerald-500/10 text-emerald-300'
                    : catLower.includes('add')
                      ? 'border-[#8B5CF6]/40 bg-[#8B5CF6]/15 text-[#C4B5FD]'
                      : 'border-sky-500/30 bg-sky-500/10 text-sky-300'
                  return (
                    <div key={idx} className="flex items-start gap-2.5 px-3.5 py-2.5 text-xs">
                      <span className={`mt-0.5 shrink-0 rounded-md border px-1.5 py-0.5 font-mono text-[10px] font-semibold ${badgeTone}`}>
                        {c.category}
                      </span>
                      <span className="leading-relaxed text-[#D4D4D8]">{c.text}</span>
                    </div>
                  )
                })}
              </div>
            ) : releases.length > 0 ? (
              <div className="space-y-2.5">
                {releases.slice(0, 3).map(rel => (
                  <div key={rel.version} className="rounded-md border border-white/[0.07] bg-[#141417] p-3.5">
                    <div className="flex items-center justify-between gap-2">
                      <span className="text-xs font-semibold text-[#F8FAFC]">v{rel.version} · {rel.title}</span>
                      <span className="font-mono text-[10px] text-[#94A3B8]">{rel.date}</span>
                    </div>
                    <p className="mt-1 text-xs text-[#94A3B8]">{rel.summary}</p>
                  </div>
                ))}
              </div>
            ) : (
              <div className="rounded-md border border-white/[0.07] bg-[#141417] p-3.5 text-xs text-[#94A3B8]">
                No changelog entries loaded yet. Click Check Again to fetch the latest release info from minevex.site.
              </div>
            )}
          </div>

          {/* Package Integrity Info */}
          {(updateState.fileName || pkgSize) && (
            <div className="flex flex-wrap items-center justify-between gap-2 rounded-md border border-white/[0.06] bg-[#141417] px-3.5 py-2.5 text-[11px] text-[#94A3B8]">
              <span className="inline-flex items-center gap-1.5">
                <ShieldCheck size={13} className="text-[#94A3B8]" />
                SHA-256 verified · In-place update
                {pkgSize ? ` (${formatBytes(pkgSize)})` : ''}
              </span>
              <button
                type="button"
                onClick={() => void mvx().window.openExternal(updateState.updatesPageUrl || BRAND.updatesPage)}
                className="inline-flex items-center gap-1 text-[#CBD5E1] hover:text-white"
              >
                Full history <ExternalLink size={11} />
              </button>
            </div>
          )}
        </div>

        {/* Footer Actions */}
        <div className="flex flex-wrap items-center justify-between gap-2 border-t border-white/[0.07] bg-[#141417] px-5 py-3.5">
          <div className="flex items-center gap-2">
            {isAvailable && !isDownloading && (
              <button
                type="button"
                onClick={() => {
                  onSkipVersion(latestVer)
                  onClose()
                }}
                className="text-xs font-medium text-[#94A3B8] transition hover:text-[#F8FAFC]"
              >
                Skip v{latestVer}
              </button>
            )}
            {!isAvailable && skippedVersion && (
              <button
                type="button"
                onClick={() => onSkipVersion(null)}
                className="text-xs font-medium text-[#94A3B8] transition hover:text-[#F8FAFC]"
              >
                Reset skipped version
              </button>
            )}
          </div>

          <div className="flex items-center gap-2">
            {!isAvailable && !isDownloading && (
              <button
                type="button"
                disabled={isChecking}
                onClick={() => void onCheck()}
                className="mvx-btn-ghost py-1.5 text-xs"
              >
                <RefreshCw size={13} className={isChecking ? 'animate-spin text-[#94A3B8]' : 'text-[#94A3B8]'} />
                {isChecking ? 'Checking...' : 'Check Again'}
              </button>
            )}

            <button
              type="button"
              disabled={isDownloading}
              onClick={onClose}
              className="mvx-btn-ghost py-1.5 text-xs"
            >
              {isAvailable ? 'Not Now' : 'Close'}
            </button>

            {isAvailable && (
              <button
                type="button"
                disabled={isDownloading}
                onClick={() => void onInstall()}
                className="mvx-btn-primary py-1.5 text-xs"
              >
                <ArrowDownToLine size={13} /> Install Update
              </button>
            )}

            {updateState.status === 'up-to-date' && (
              <span className="inline-flex items-center gap-1.5 rounded-md border border-white/[0.08] bg-[#18181B] px-3 py-1.5 text-xs font-medium text-[#CBD5E1]">
                <Check size={13} className="text-[#94A3B8]" /> Up to date
              </span>
            )}
          </div>
        </div>
      </div>
    </div>
  )
}
