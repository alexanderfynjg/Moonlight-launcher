import { useEffect, useState } from 'react'
import { Cpu, Download, Gauge, HardDrive, MemoryStick, RotateCcw, Zap } from 'lucide-react'
import type { OptimizationPresetId, ProfileRecord, SystemMetrics } from '../../shared/types'
import { OPTIMIZATION_MODS, OPTIMIZATION_PRESETS } from '../../shared/constants'
import { formatPlayTime, mvx } from '../services/client'

function errorMessage(e: unknown): string {
  return e instanceof Error ? e.message : String(e)
}

export default function PerformancePage({
  activeProfile,
  onRefreshProfiles,
  notify,
}: {
  activeProfile: ProfileRecord | null
  onRefreshProfiles: () => Promise<void>
  notify: (kind: 'success' | 'error' | 'info', title: string, detail?: string) => void
}) {
  const [metrics, setMetrics] = useState<SystemMetrics | null>(null)
  const [installMods, setInstallMods] = useState(true)
  const [busyPreset, setBusyPreset] = useState<OptimizationPresetId | null>(null)
  const [busyMod, setBusyMod] = useState<string | null>(null)

  useEffect(() => {
    const pull = () => {
      if (document.hidden) return
      void mvx().system.metrics().then(setMetrics).catch(() => {})
    }
    pull()
    const id = window.setInterval(pull, 4000)
    return () => window.clearInterval(id)
  }, [])

  const applyPreset = async (presetId: OptimizationPresetId) => {
    if (!activeProfile) return
    setBusyPreset(presetId)
    try {
      const res = await mvx().optimization.applyPreset(activeProfile.id, presetId, installMods)
      await onRefreshProfiles()
      notify(
        'success',
        `${OPTIMIZATION_PRESETS[presetId].name} Applied`,
        `Updated ${res.appliedSettings} options.txt settings${res.installedMods.length ? ` and installed ${res.installedMods.length} mod(s)` : ''}.`,
      )
      if (res.warnings.length) {
        notify('info', 'Compatibility Notes', res.warnings[0])
      }
    } catch (e) {
      notify('error', 'Optimization Failed', errorMessage(e))
    } finally {
      setBusyPreset(null)
    }
  }

  const restore = async () => {
    if (!activeProfile) return
    try {
      const ok = await mvx().optimization.restoreOptions(activeProfile.id)
      notify(ok ? 'success' : 'info', ok ? 'Settings Restored' : 'No Backup Found', ok ? 'Restored previous options.txt.' : 'Apply a preset first to create a backup.')
    } catch (e) {
      notify('error', 'Restore Failed', errorMessage(e))
    }
  }

  const installSingleMod = async (slug: string, name: string) => {
    if (!activeProfile) return
    setBusyMod(slug)
    try {
      await mvx().mods.install(activeProfile.id, slug, 'mod')
      notify('success', `Installed ${name}`, `Added to ${activeProfile.name}`)
    } catch (e) {
      notify('error', `Could not install ${name}`, errorMessage(e))
    } finally {
      setBusyMod(null)
    }
  }

  return (
    <div className="mx-auto max-w-[1160px] space-y-5">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div>
          <h1 className="text-lg font-bold text-white">Performance &amp; Telemetry</h1>
          <p className="text-xs text-[#64748B]">Real Minecraft optimization mods and options.txt tuning with instant backup and restore.</p>
        </div>
        <div className="flex items-center gap-2">
          <label className="flex cursor-pointer items-center gap-2 rounded-md border border-white/[0.08] bg-[#18181B] px-3 py-1.5 text-xs text-[#CBD5E1]">
            <input type="checkbox" checked={installMods} onChange={e => setInstallMods(e.target.checked)} />
            Auto-install compatible mods
          </label>
          <button onClick={() => void restore()} className="mvx-btn-ghost py-1.5">
            <RotateCcw size={13} /> Restore Backup
          </button>
        </div>
      </div>

      {/* Unified Horizontal Telemetry Strip */}
      <div className="mvx-card grid divide-y divide-white/[0.06] sm:grid-cols-2 sm:divide-x sm:divide-y-0 lg:grid-cols-4">
        <div className="p-4">
          <p className="flex items-center gap-1.5 text-[11px] font-medium text-[#94A3B8]"><Cpu size={13} className="text-[#94A3B8]" /> System CPU</p>
          <p className="mt-1 font-mono text-xl font-bold tabular-nums text-[#F8FAFC]">{metrics ? `${metrics.cpuUsagePct}%` : 'Loading...'}</p>
        </div>
        <div className="p-4">
          <p className="flex items-center gap-1.5 text-[11px] font-medium text-[#94A3B8]"><MemoryStick size={13} className="text-[#94A3B8]" /> Memory Used</p>
          <p className="mt-1 font-mono text-xl font-bold tabular-nums text-[#F8FAFC]">
            {metrics ? `${(metrics.usedMemMb / 1024).toFixed(1)} / ${(metrics.totalMemMb / 1024).toFixed(0)} GB` : 'Loading...'}
          </p>
        </div>
        <div className="p-4">
          <p className="flex items-center gap-1.5 text-[11px] font-medium text-[#94A3B8]"><HardDrive size={13} className="text-[#94A3B8]" /> Free Disk Space</p>
          <p className="mt-1 font-mono text-xl font-bold tabular-nums text-[#F8FAFC]">{metrics ? `${metrics.diskFreeGb} GB` : 'Loading...'}</p>
        </div>
        <div className="p-4">
          <p className="flex items-center gap-1.5 text-[11px] font-medium text-[#94A3B8]"><Gauge size={13} className="text-[#94A3B8]" /> Game Process</p>
          <p className="mt-1 font-mono text-lg font-bold text-[#F8FAFC]">
            {metrics ? (metrics.gameRunning ? `Running (${formatPlayTime(metrics.sessionSeconds)})` : 'Idle') : 'Loading...'}
          </p>
        </div>
      </div>

      {/* 3 Optimization Presets */}
      <div className="grid gap-3.5 lg:grid-cols-3">
        {(['low-end', 'balanced', 'competitive'] as OptimizationPresetId[]).map(id => {
          const p = OPTIMIZATION_PRESETS[id]
          const isCurrent = activeProfile?.optimizationPreset === id
          return (
            <div key={id} className={`mvx-card flex flex-col justify-between gap-4 p-4 ${isCurrent ? 'border-[#8B5CF6]/70' : ''}`}>
              <div>
                <div className="flex items-center justify-between">
                  <h2 className="text-sm font-bold text-[#F8FAFC]">{p.name}</h2>
                  {isCurrent && <span className="rounded bg-[#22C55E]/15 px-2 py-0.5 text-[10px] font-semibold text-[#22C55E]">Active</span>}
                </div>
                <p className="mt-1.5 text-xs leading-relaxed text-[#94A3B8]">{p.summary}</p>
                <p className="mt-2.5 font-mono text-[11px] text-[#38BDF8]">Recommended RAM: {(p.recommendedRamMb / 1024).toFixed(1)} GB</p>
              </div>
              <button
                disabled={busyPreset !== null || !activeProfile}
                onClick={() => void applyPreset(id)}
                className={isCurrent ? 'mvx-btn-ghost w-full' : 'mvx-btn-primary w-full'}
              >
                <Zap size={13} /> {busyPreset === id ? 'Applying...' : `Apply ${p.name}`}
              </button>
            </div>
          )
        })}
      </div>

      {/* Clean Compact Optimization Mod List */}
      <div className="mvx-card overflow-hidden">
        <div className="border-b border-white/[0.06] bg-[#141417] px-4 py-3">
          <h2 className="text-xs font-semibold text-[#94A3B8]">Supported Performance Mods (Modrinth)</h2>
        </div>
        <div className="divide-y divide-white/[0.05]">
          {OPTIMIZATION_MODS.map(m => (
            <div key={m.slug} className="flex items-center justify-between gap-4 px-4 py-3 transition hover:bg-white/[0.02]">
              <div className="min-w-0">
                <div className="flex items-center gap-2">
                  <p className="text-xs font-bold text-white">{m.name}</p>
                  <span className="font-mono text-[10px] uppercase text-[#64748B]">{m.loaders.join(' · ')}</span>
                </div>
                <p className="mt-0.5 text-xs text-[#94A3B8]">{m.description}</p>
              </div>
              <button
                disabled={busyMod === m.slug || !activeProfile}
                onClick={() => void installSingleMod(m.slug, m.name)}
                className="mvx-btn-ghost shrink-0 px-3 py-1.5 text-[11px]"
              >
                <Download size={12} /> {busyMod === m.slug ? '...' : 'Install'}
              </button>
            </div>
          ))}
        </div>
      </div>
    </div>
  )
}
