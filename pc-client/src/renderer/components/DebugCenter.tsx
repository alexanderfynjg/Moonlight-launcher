import { useEffect, useState } from 'react'
import { Bug, Check, Copy, FolderOpen, RefreshCw, RotateCcw } from 'lucide-react'
import type { ProfileRecord } from '../../shared/types'
import { mvx } from '../services/client'

type Notify = (kind: 'success' | 'error' | 'info', title: string, detail?: string) => void

/** One place to grab everything support needs: launcher log, latest.log, newest crash
 *  report, mod list and detected problems, plus shortcuts to the log folders. */
export default function DebugCenter({ notify }: { notify: Notify }) {
  const [profiles, setProfiles] = useState<ProfileRecord[]>([])
  const [profileId, setProfileId] = useState('')
  const [report, setReport] = useState('')
  const [loading, setLoading] = useState(false)
  const [copied, setCopied] = useState(false)

  useEffect(() => {
    void mvx().profiles.list().then(res => {
      setProfiles(res.profiles)
      setProfileId(res.activeProfileId ?? res.profiles[0]?.id ?? '')
    }).catch(() => {})
  }, [])

  const profile = profiles.find(p => p.id === profileId) ?? null

  const generate = async () => {
    if (!profileId) { notify('info', 'No profile', 'Create a profile first.'); return }
    setLoading(true)
    try {
      setReport(await mvx().debug.report(profileId))
    } catch (e) {
      notify('error', 'Could not build report', typeof e === 'string' ? e : 'Unexpected error.')
    } finally {
      setLoading(false)
    }
  }

  const copy = async () => {
    let text = report
    if (!text) {
      if (!profileId) return
      try { text = await mvx().debug.report(profileId); setReport(text) } catch { return }
    }
    try {
      await navigator.clipboard.writeText(text)
      setCopied(true)
      window.setTimeout(() => setCopied(false), 1800)
      notify('success', 'Debug report copied', 'Paste it to support or in the Discord ticket.')
    } catch {
      notify('error', 'Copy blocked', 'Select the text in the box and press Ctrl+C.')
    }
  }

  const openSub = (sub: string) => {
    if (!profile) return
    void mvx().window.openFolder(`${profile.gameDir}\\${sub}`)
  }

  return (
    <section className="space-y-2.5">
      <h2 className="flex items-center gap-1.5 px-1 text-[11px] font-semibold uppercase tracking-[0.14em] text-[#64748B]">
        <Bug size={12} /> Debug Center
      </h2>
      <div className="mvx-card space-y-3 px-5 py-4">
        <p className="text-xs text-[#94A3B8]">
          Get your logs in one click. The report has the launcher log, latest.log, the newest crash report, your mod list and detected problems. No passwords or tokens are included.
        </p>

        <div className="flex flex-wrap items-center gap-2">
          <select
            value={profileId}
            onChange={e => { setProfileId(e.target.value); setReport('') }}
            className="rounded-lg border border-white/[0.1] bg-[#0E0E11] px-3 py-1.5 text-xs text-white"
          >
            {profiles.map(p => <option key={p.id} value={p.id}>{p.name} · MC {p.mcVersion}</option>)}
          </select>
          <button onClick={() => void copy()} className="mvx-btn-primary" disabled={!profileId}>
            {copied ? <Check size={13} /> : <Copy size={13} />} Copy full report
          </button>
          <button onClick={() => void generate()} className="mvx-btn-ghost" disabled={loading || !profileId}>
            <RefreshCw size={13} className={loading ? 'animate-spin' : ''} /> Preview
          </button>
          <button onClick={() => openSub('logs')} className="mvx-btn-ghost" disabled={!profile}>
            <FolderOpen size={13} /> Logs folder
          </button>
          <button onClick={() => openSub('crash-reports')} className="mvx-btn-ghost" disabled={!profile}>
            <FolderOpen size={13} /> Crash reports
          </button>
          <button
            onClick={() => { void mvx().launcher.preflightReset().then(() => notify('success', 'Warnings reset', 'Mod warnings will show again before launch.')) }}
            className="mvx-btn-ghost"
          >
            <RotateCcw size={13} /> Reset ignored warnings
          </button>
        </div>

        {report && (
          <textarea
            readOnly
            value={report}
            className="h-56 w-full resize-y rounded-lg border border-white/[0.08] bg-[#09090B] p-3 font-mono text-[11px] leading-relaxed text-[#CBD5E1]"
          />
        )}
      </div>
    </section>
  )
}
