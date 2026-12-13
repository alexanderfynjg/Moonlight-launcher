import { useEffect, useState } from 'react'
import { AlertTriangle, Lightbulb, Play, X } from 'lucide-react'
import type { LaunchIssue } from '../../shared/types'

/** Shown before launch when the profile contains a known crash combination.
 *  Nothing is changed unless the player picks the fix button. */
export default function PreflightModal({
  issues,
  busy,
  onFixAndPlay,
  onPlayAnyway,
  onCancel,
}: {
  issues: LaunchIssue[] | null
  busy: boolean
  onFixAndPlay: (dontAskIds: string[]) => void
  onPlayAnyway: (dontAskIds: string[]) => void
  onCancel: () => void
}) {
  const [dontAsk, setDontAsk] = useState<Record<string, boolean>>({})

  useEffect(() => { setDontAsk({}) }, [issues])

  if (!issues || issues.length === 0) return null

  const fixable = issues.filter(i => i.fixLabel && i.disableFiles.length > 0)
  const fixLabel = fixable.length === 1 ? fixable[0].fixLabel! : 'Apply fixes & play'
  const checkedIds = () => issues.filter(i => dontAsk[i.id]).map(i => i.id)

  return (
    <div className="fixed inset-0 z-[90] flex items-center justify-center bg-black/70 p-4 backdrop-blur-sm">
      <div className="flex max-h-[88vh] w-full max-w-xl flex-col overflow-hidden rounded-2xl border border-amber-400/30 bg-[#0F1526] shadow-2xl">
        <div className="flex items-start justify-between gap-3 border-b border-white/[0.06] px-5 py-4">
          <div className="flex items-start gap-3">
            <div className="grid h-9 w-9 shrink-0 place-items-center rounded-xl border border-amber-400/40 bg-amber-400/10 text-amber-300">
              <AlertTriangle size={18} />
            </div>
            <div>
              <h2 className="text-sm font-bold text-white">Heads up before you play</h2>
              <p className="mt-0.5 text-xs text-[#94A3B8]">
                {issues.length === 1 ? 'We found a mod problem that can crash the game.' : `We found ${issues.length} mod problems that can crash the game.`}
              </p>
            </div>
          </div>
          <button onClick={onCancel} className="text-[#94A3B8] hover:text-white" aria-label="Cancel"><X size={16} /></button>
        </div>

        <div className="space-y-3 overflow-y-auto px-5 py-4">
          {issues.map(issue => (
            <div key={issue.id} className="rounded-xl border border-white/[0.08] bg-white/[0.03] p-4">
              <div className="flex items-center gap-2">
                <span className={`rounded px-1.5 py-0.5 text-[10px] font-bold uppercase ${issue.severity === 'critical' ? 'bg-rose-500/20 text-rose-300' : 'bg-amber-400/20 text-amber-300'}`}>
                  {issue.severity === 'critical' ? 'Will likely crash' : 'Warning'}
                </span>
                <p className="text-[13px] font-semibold text-white">{issue.title}</p>
              </div>
              <p className="mt-2 text-xs leading-relaxed text-[#94A3B8]">{issue.message}</p>
              <div className="mt-3 flex items-start gap-2 rounded-lg bg-[#8B5CF6]/20 p-2.5">
                <Lightbulb size={13} className="mt-0.5 shrink-0 text-[#E2E8F0]" />
                <ul className="space-y-1 text-[11.5px] text-[#CBD5E1]">
                  {issue.suggestions.map((s, idx) => <li key={idx}>{s}</li>)}
                </ul>
              </div>
              <label className="mt-3 flex cursor-pointer items-center gap-2 text-[11.5px] text-[#94A3B8]">
                <input
                  type="checkbox"
                  checked={Boolean(dontAsk[issue.id])}
                  onChange={e => setDontAsk(prev => ({ ...prev, [issue.id]: e.target.checked }))}
                  className="accent-[#8B5CF6]"
                />
                Do not ask me about this again
              </label>
            </div>
          ))}
        </div>

        <div className="flex flex-wrap items-center justify-end gap-2 border-t border-white/[0.06] px-5 py-3.5">
          <button onClick={onCancel} disabled={busy} className="mvx-btn-ghost">Cancel</button>
          <button onClick={() => onPlayAnyway(checkedIds())} disabled={busy} className="mvx-btn-ghost">
            Continue playing
          </button>
          {fixable.length > 0 && (
            <button onClick={() => onFixAndPlay(checkedIds())} disabled={busy} className="mvx-btn-primary">
              <Play size={13} /> {fixLabel}
            </button>
          )}
        </div>
      </div>
    </div>
  )
}
