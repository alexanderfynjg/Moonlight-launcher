import { useEffect, useRef, useState } from 'react'
import { Download, Grid, Magnet, RotateCcw, Save, Upload } from 'lucide-react'
import type { HudLayout, HudModuleConfig, ProfileRecord } from '../../shared/types'
import { BRAND, DEFAULT_HUD_MODULES, HUD_PRESETS } from '../../shared/constants'
import { mvx } from '../services/client'
import minevexHeroBg from '../assets/minevex-hero-bg.jpg'
import minevexLogo from '../assets/minevex-logo.png'

const SWATCHES = ['#F8FAFC', '#A855F7', '#34D399', '#38BDF8', '#FBBF24', '#FB7185']

const KNOWN_MODULE_IDS = new Set([...DEFAULT_HUD_MODULES.map(m => m.id), 'server', 'coords', 'stopwatch', 'session-stats'])

// Merge saved layout with DEFAULT_HUD_MODULES so every HUD & PvP Visual module
// always has a valid category/label and appears in the side switcher with On/Off toggles.
function normalizeLayout(layout: HudLayout): HudLayout {
  const savedById = new Map<string, HudModuleConfig>()
  for (const m of layout.modules ?? []) {
    const normId = m.id === 'ping' ? 'server' : m.id
    if (!KNOWN_MODULE_IDS.has(m.id) && !KNOWN_MODULE_IDS.has(normId)) continue
    if (!savedById.has(normId)) {
      savedById.set(normId, normId === m.id ? m : { ...m, id: normId })
    }
  }
  const out: HudModuleConfig[] = []
  const seen = new Set<string>()
  for (const def of DEFAULT_HUD_MODULES) {
    const normId = def.id === 'ping' ? 'server' : def.id
    if (seen.has(normId)) continue
    seen.add(normId)
    const saved = savedById.get(normId) ?? savedById.get(def.id)
    if (saved) {
      out.push({
        ...def,
        ...saved,
        id: normId,
        label: saved.label || def.label,
        category: saved.category === 'visual' || saved.category === 'hud' ? saved.category : def.category,
      })
    } else {
      out.push({ ...def, id: normId, enabled: false })
    }
  }
  return { ...layout, modules: out }
}

function ToggleSwitch({ checked, onChange }: { checked: boolean; onChange: (v: boolean) => void }) {
  return (
    <button
      type="button"
      onClick={e => { e.stopPropagation(); onChange(!checked) }}
      className={`relative h-5 w-9 shrink-0 rounded-full transition-colors duration-150 ${
        checked ? 'bg-[#34D399]' : 'bg-[#8B5CF6]/20'
      }`}
    >
      <span
        className={`absolute top-0.5 h-4 w-4 rounded-full bg-white transition-transform duration-150 ${
          checked ? 'left-[18px]' : 'left-0.5'
        }`}
      />
    </button>
  )
}

function renderWidgetPreview(m: HudModuleConfig) {
  switch (m.id) {
    case 'fps':
      return (
        <div className="flex items-center gap-1.5 px-2.5 py-1 font-mono text-[11px]">
          <span className="text-[#94A3B8]">FPS</span>
          <span className="font-bold">240</span>
        </div>
      )
    case 'cps':
      return (
        <div className="flex items-center gap-1.5 px-2.5 py-1 font-mono text-[11px]">
          <span className="text-[#94A3B8]">CPS</span>
          <span className="font-bold">12 | 9</span>
        </div>
      )
    case 'ping':
    case 'server':
      return (
        <div className="flex items-center gap-2 px-2.5 py-1.5 font-mono">
          <img src={minevexLogo} alt="" className="h-5 w-5 rounded-sm object-contain" />
          <div className="leading-tight">
            <div className="text-[11px] font-bold text-white">{BRAND.serverAddress}</div>
            <div className="text-[9px] text-[#34D399]">Port 25565 · 24ms</div>
          </div>
        </div>
      )
    case 'keystrokes':
      return (
        <div className="grid w-[98px] gap-1 p-1 font-mono text-[9px] font-bold">
          <div className="grid grid-cols-3 gap-1">
            <div />
            <div className="grid h-6 place-items-center rounded bg-gradient-to-br from-[#8B5CF6] to-[#6366F1] text-white">W</div>
            <div />
          </div>
          <div className="grid grid-cols-3 gap-1">
            <div className="grid h-6 place-items-center rounded bg-white/[0.08]">A</div>
            <div className="grid h-6 place-items-center rounded bg-white/[0.08]">S</div>
            <div className="grid h-6 place-items-center rounded bg-white/[0.08]">D</div>
          </div>
          <div className="grid grid-cols-2 gap-1">
            <div className="grid h-5 place-items-center rounded bg-white/[0.08] text-[8px]">LMB</div>
            <div className="grid h-5 place-items-center rounded bg-white/[0.08] text-[8px]">RMB</div>
          </div>
          <div className="grid h-4 place-items-center rounded bg-white/[0.08] text-[8px]">SPACE</div>
        </div>
      )
    case 'coords':
      return (
        <div className="px-2.5 py-1 font-mono text-[11px]">
          <span className="text-[#94A3B8]">XYZ </span>
          <span className="font-bold">124 64 -310</span>
          <span className="ml-1 text-[#E2E8F0]">(N)</span>
        </div>
      )
    case 'direction':
    case 'compass':
      return (
        <div className="flex items-center gap-2 px-3 py-1 font-mono text-[10px] font-bold">
          <span className="text-[#64748B]">NW</span>
          <span className="text-[#34D399]">N 358°</span>
          <span className="text-[#64748B]">NE</span>
        </div>
      )
    case 'health-indicator':
      return (
        <div className="w-[126px] space-y-1 px-2 py-1.5 font-mono">
          <div className="flex items-center justify-between text-[10px]">
            <span className="font-bold text-white">Steve</span>
            <span className="text-[#94A3B8]">2.8m</span>
          </div>
          <div className="text-[9px] font-bold text-[#34D399]">15.5 / 20 +4 ❤</div>
          <div className="relative h-1.5 w-full overflow-hidden bg-[#1E293B]">
            <div className="h-full w-[78%] bg-[#34D399]" />
            <div className="absolute left-0 top-0 h-[2px] w-[20%] bg-[#FBBF24]" />
          </div>
        </div>
      )
    case 'attack-cooldown':
      return (
        <div className="w-[74px] space-y-1 px-2 py-1 font-mono">
          <div className="text-[9px] font-bold text-[#34D399]">CRIT READY</div>
          <div className="h-1 w-full bg-[#34D399]" />
        </div>
      )
    case 'reach':
      return <div className="flex items-center gap-1.5 px-2.5 py-1 font-mono text-[10px]"><span className="text-[#94A3B8]">REACH</span><span className="font-bold">2.84 b</span></div>
    case 'combo':
      return <div className="flex items-center gap-1.5 px-2.5 py-1 font-mono text-[10px]"><span className="text-[#94A3B8]">COMBO</span><span className="font-bold">4 Hits</span></div>
    case 'totems':
      return <div className="flex items-center gap-1.5 px-2.5 py-1 font-mono text-[10px]"><span className="text-[#94A3B8]">TOTEMS</span><span className="font-bold text-[#FBBF24]">3</span></div>
    case 'crystals':
      return <div className="flex items-center gap-1.5 px-2.5 py-1 font-mono text-[10px]"><span className="text-[#94A3B8]">CPVP</span><span className="font-bold">32C · 64O</span></div>
    case 'arrows':
      return <div className="flex items-center gap-1.5 px-2.5 py-1 font-mono text-[10px]"><span className="text-[#94A3B8]">ARROWS</span><span className="font-bold">64</span></div>
    case 'pearls':
      return <div className="flex items-center gap-1.5 px-2.5 py-1 font-mono text-[10px]"><span className="text-[#94A3B8]">PVP</span><span className="font-bold">16P · 8G</span></div>
    case 'speed':
      return <div className="flex items-center gap-1.5 px-2.5 py-1 font-mono text-[10px]"><span className="text-[#94A3B8]">SPEED</span><span className="font-bold">5.61 b/s</span></div>
    case 'biome':
      return <div className="flex items-center gap-1.5 px-2.5 py-1 font-mono text-[10px]"><span className="text-[#94A3B8]">BIOME</span><span className="font-bold">Plains</span></div>
    case 'nether-coords':
      return <div className="flex items-center gap-1.5 px-2.5 py-1 font-mono text-[10px]"><span className="text-[#94A3B8]">NETHER</span><span className="font-bold">15, -11</span></div>
    case 'clock':
      return <div className="flex items-center gap-1.5 px-2.5 py-1 font-mono text-[10px]"><span className="text-[#94A3B8]">CLOCK</span><span className="font-bold">02:45 PM</span></div>
    case 'ram':
      return <div className="flex items-center gap-1.5 px-2.5 py-1 font-mono text-[10px]"><span className="text-[#94A3B8]">RAM</span><span className="font-bold text-[#34D399]">48%</span></div>
    case 'armor':
      return (
        <div className="space-y-0.5 px-2 py-1 font-mono text-[10px]">
          <div className="flex items-center justify-between gap-2"><span>Helm</span><span className="text-[#34D399]">100%</span></div>
          <div className="flex items-center justify-between gap-2"><span>Chest</span><span className="text-[#34D399]">98%</span></div>
          <div className="flex items-center justify-between gap-2"><span>Legs</span><span className="text-amber-400">62%</span></div>
          <div className="flex items-center justify-between gap-2"><span>Boots</span><span className="text-[#34D399]">95%</span></div>
        </div>
      )
    case 'potions':
      return <div className="px-2.5 py-1 font-mono text-[10px] font-semibold">Speed II · 1:42</div>
    case 'stopwatch':
      return <div className="px-2.5 py-1 font-mono text-[11px] font-bold">04:18.2</div>
    case 'session-stats':
      return <div className="px-2.5 py-1 font-mono text-[10px] font-bold">W: 7 · K: 24</div>
    case 'crosshair':
      return <div className="grid h-6 w-6 place-items-center font-mono text-base font-bold leading-none">+</div>
    case 'toggle-sprint':
      return <div className="px-2.5 py-1 font-mono text-[10px] font-semibold">[Sprinting (Toggled)]</div>
    case 'inventory':
      return (
        <div className="w-[124px] space-y-1.5 p-1.5">
          <div className="grid grid-cols-9 gap-[2px]">
            {Array.from({ length: 27 }).map((_, i) => (
              <div key={i} className="h-2.5 w-2.5 rounded-[2px] border border-white/[0.14] bg-white/[0.04]" />
            ))}
          </div>
          <div className="flex items-center gap-[3px]">
            {['#34D399', '#22C55E', '#FBBF24', '#FB7185', '#8B5CF6'].map((c, i) => (
              <div key={i} className="h-3 w-2 rounded-[2px] border border-white/10" style={{ backgroundColor: c, opacity: 0.85 }} />
            ))}
          </div>
          <div className="text-center font-mono text-[9px] text-[#94A3B8]">Inventory Viewer</div>
        </div>
      )
    default:
      return null
  }
}

export default function HudEditorPage({
  activeProfile,
  onSaved,
  notify,
}: {
  activeProfile: ProfileRecord | null
  onSaved: () => Promise<void>
  notify: (kind: 'success' | 'error' | 'info', title: string, detail?: string) => void
}) {
  const [layout, setLayout] = useState<HudLayout>(normalizeLayout(activeProfile?.hudLayout ?? HUD_PRESETS.competitive))
  const [selectedId, setSelectedId] = useState<string>('fps')
  const [draggingId, setDraggingId] = useState<string | null>(null)
  const [listTab, setListTab] = useState<'hud' | 'visual'>('hud')
  const [showGrid, setShowGrid] = useState(true)
  const [snapGrid, setSnapGrid] = useState(true)
  const [saving, setSaving] = useState(false)
  const canvasRef = useRef<HTMLDivElement>(null)
  const dirtyRef = useRef(false)
  const dragOffsetRef = useRef<{ dx: number; dy: number }>({ dx: 0, dy: 0 })
  const rafRef = useRef<number | null>(null)
  const pendingDragRef = useRef<{ id: string; x: number; y: number } | null>(null)
  const layoutRef = useRef<HudLayout>(layout)
  layoutRef.current = layout

  useEffect(() => {
    dirtyRef.current = false
    if (activeProfile?.hudLayout) setLayout(normalizeLayout(activeProfile.hudLayout))
  }, [activeProfile?.id])

  // Auto-persist ONLY after the user makes an actual edit (never on initial mount,
  // so opening HUD Studio never overwrites live in-game minevex-hud.json edits).
  useEffect(() => {
    if (!activeProfile || !dirtyRef.current) return
    const timer = window.setTimeout(() => {
      void mvx().profiles.saveHud(activeProfile.id, layout).then(() => onSaved()).catch(() => {})
    }, 500)
    return () => window.clearTimeout(timer)
  }, [layout, activeProfile?.id])

  const selected = layout.modules.find(m => m.id === selectedId) ?? layout.modules[0]

  useEffect(() => {
    const onKeyDown = (e: KeyboardEvent) => {
      if (!selectedId) return
      const tag = (e.target as HTMLElement | null)?.tagName
      if (tag === 'INPUT' || tag === 'TEXTAREA' || tag === 'SELECT') return
      const step = e.shiftKey ? 4 : 1
      let dx = 0
      let dy = 0
      if (e.key === 'ArrowLeft') dx = -step
      else if (e.key === 'ArrowRight') dx = step
      else if (e.key === 'ArrowUp') dy = -step
      else if (e.key === 'ArrowDown') dy = step
      else return
      e.preventDefault()
      setLayout(prev => ({
        preset: 'custom',
        modules: prev.modules.map(m =>
          m.id === selectedId
            ? {
                ...m,
                x: Math.max(0, Math.min(92, m.x + dx)),
                y: Math.max(0, Math.min(92, m.y + dy)),
              }
            : m,
        ),
      }))
    }
    window.addEventListener('keydown', onKeyDown)
    return () => window.removeEventListener('keydown', onKeyDown)
  }, [selectedId])

  const resetSelectedModule = () => {
    if (!selected) return
    const def = DEFAULT_HUD_MODULES.find(m => m.id === selected.id)
    if (!def) return
    updateModule(selected.id, {
      x: def.x,
      y: def.y,
      scale: def.scale,
      opacity: def.opacity,
      color: def.color,
      bgColor: def.bgColor,
    })
  }

  const updateModule = (id: string, patch: Partial<HudModuleConfig>) => {
    dirtyRef.current = true
    setLayout(prev => ({
      preset: 'custom',
      modules: prev.modules.map(m => (m.id === id ? { ...m, ...patch } : m)),
    }))
  }

  useEffect(() => {
    return () => {
      if (rafRef.current !== null) cancelAnimationFrame(rafRef.current)
    }
  }, [])

  const handlePointerMove = (e: React.PointerEvent<HTMLDivElement>) => {
    if (!draggingId || !canvasRef.current) return
    const rect = canvasRef.current.getBoundingClientRect()
    const rawX = ((e.clientX - rect.left - dragOffsetRef.current.dx) / rect.width) * 100
    const rawY = ((e.clientY - rect.top - dragOffsetRef.current.dy) / rect.height) * 100
    let x = Math.max(0.5, Math.min(92, rawX))
    let y = Math.max(0.5, Math.min(92, rawY))
    if (snapGrid) {
      // Smooth fine 0.5% snap + magnetic center lock (eliminates choppy 2% jumps)
      x = Math.abs(x - 46) <= 1.2 ? 46 : Math.round(x * 2) / 2
      y = Math.abs(y - 46) <= 1.2 ? 46 : Math.round(y * 2) / 2
    } else {
      x = Math.round(x * 4) / 4
      y = Math.round(y * 4) / 4
    }
    pendingDragRef.current = { id: draggingId, x, y }
    if (rafRef.current === null) {
      rafRef.current = requestAnimationFrame(() => {
        rafRef.current = null
        const p = pendingDragRef.current
        if (p) updateModule(p.id, { x: p.x, y: p.y })
      })
    }
  }

  const finishDrag = () => {
    if (!draggingId) return
    if (rafRef.current !== null) {
      cancelAnimationFrame(rafRef.current)
      rafRef.current = null
    }
    const p = pendingDragRef.current
    pendingDragRef.current = null
    setDraggingId(null)
    if (p) updateModule(p.id, { x: p.x, y: p.y })
    if (activeProfile && dirtyRef.current) {
      void mvx().profiles.saveHud(activeProfile.id, layoutRef.current).then(() => onSaved()).catch(() => {})
    }
  }

  const handleSave = async () => {
    if (!activeProfile) return
    setSaving(true)
    try {
      await mvx().profiles.saveHud(activeProfile.id, layout)
      await onSaved()
      notify('success', 'HUD Saved', `Synced to ${activeProfile.name}/config/minevex-hud.json (Press Right Shift in-game to edit live).`)
    } catch (e) {
      notify('error', 'Save Failed', e instanceof Error ? e.message : 'Error')
    } finally {
      setSaving(false)
    }
  }

  const exportJson = () => {
    const blob = new Blob([JSON.stringify(layout, null, 2)], { type: 'application/json' })
    const url = URL.createObjectURL(blob)
    const a = document.createElement('a')
    a.href = url
    a.download = `minevex-hud-${activeProfile?.name.toLowerCase().replace(/\s+/g, '-') || 'layout'}.json`
    a.click()
    URL.revokeObjectURL(url)
  }

  const importJson = (e: React.ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0]
    if (!file) return
    const reader = new FileReader()
    reader.onload = () => {
      try {
        const parsed = JSON.parse(String(reader.result)) as HudLayout
        if (!Array.isArray(parsed.modules)) throw new Error('Invalid HUD layout file.')
        setLayout(normalizeLayout(parsed))
        notify('success', 'HUD Imported', file.name)
      } catch (err) {
        notify('error', 'Import Failed', err instanceof Error ? err.message : 'Invalid JSON')
      }
    }
    reader.readAsText(file)
  }

  const listedModules = layout.modules.filter(m => m.category === listTab)

  return (
    <div className="mx-auto max-w-[1220px] space-y-4">
      {/* Studio Toolbar */}
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div>
          <h1 className="text-lg font-bold text-white">PvP HUD Studio</h1>
          <p className="text-xs text-[#64748B]">Drag widgets on the live viewport or press Right Shift in-game to customize live.</p>
        </div>

        <div className="flex flex-wrap items-center gap-1.5">
          <div className="mr-1 flex rounded-md border border-white/[0.08] bg-[#141417] p-0.5">
            {(['minimal', 'competitive', 'clean'] as const).map(p => (
              <button
                key={p}
                onClick={() => setLayout(HUD_PRESETS[p])}
                className={`rounded px-2.5 py-1 text-[11px] font-semibold capitalize transition ${
                  layout.preset === p ? 'bg-white/[0.1] text-white' : 'text-[#94A3B8] hover:text-white'
                }`}
              >
                {p}
              </button>
            ))}
          </div>

          <button onClick={() => setShowGrid(v => !v)} className={`mvx-btn-ghost px-2.5 py-1.5 text-[11px] ${showGrid ? 'border-[#8B5CF6]/70 bg-[#8B5CF6]/20 text-white' : ''}`} title="Toggle grid">
            <Grid size={12} /> Grid
          </button>
          <button onClick={() => setSnapGrid(v => !v)} className={`mvx-btn-ghost px-2.5 py-1.5 text-[11px] ${snapGrid ? 'border-[#38BDF8]/60 bg-[#38BDF8]/15 text-[#BAE6FD]' : ''}`} title="Magnetic snap">
            <Magnet size={12} /> Snap
          </button>
          <button onClick={exportJson} className="mvx-btn-ghost px-2.5 py-1.5 text-[11px]" title="Export JSON">
            <Download size={12} />
          </button>
          <label className="mvx-btn-ghost cursor-pointer px-2.5 py-1.5 text-[11px]" title="Import JSON">
            <Upload size={12} />
            <input type="file" accept="application/json" onChange={importJson} className="hidden" />
          </label>
          <button onClick={() => setLayout(HUD_PRESETS.competitive)} className="mvx-btn-ghost px-2.5 py-1.5 text-[11px]" title="Reset layout">
            <RotateCcw size={12} />
          </button>
          <button disabled={saving || !activeProfile} onClick={() => void handleSave()} className="mvx-btn-primary py-1.5">
            <Save size={13} /> {saving ? 'Saving...' : 'Save HUD'}
          </button>
        </div>
      </div>

      {/* Two-Column Studio Workspace */}
      <div className="grid gap-4 lg:grid-cols-[1.65fr_0.95fr]">
        {/* Interactive 16:9 Live Game Viewport */}
        <div className="mvx-card relative overflow-hidden p-3">
          <div
            ref={canvasRef}
            onPointerMove={handlePointerMove}
            onPointerUp={finishDrag}
            onPointerCancel={finishDrag}
            className="relative aspect-video w-full select-none overflow-hidden rounded-xl border border-white/[0.1] bg-[#09090B] shadow-inner"
          >
            <img src={minevexHeroBg} alt="" className="pointer-events-none absolute inset-0 h-full w-full object-cover opacity-50" />
            <div className="pointer-events-none absolute inset-0 bg-[#09090B]/40" />

            {showGrid && (
              <>
                <div
                  className="pointer-events-none absolute inset-0"
                  style={{
                    backgroundImage:
                      'linear-gradient(rgba(167,139,250,0.06) 1px, transparent 1px), linear-gradient(90deg, rgba(167,139,250,0.06) 1px, transparent 1px)',
                    backgroundSize: '32px 32px',
                  }}
                />
                <div className="pointer-events-none absolute inset-y-0 left-1/2 w-px bg-[#8B5CF6]/20" />
                <div className="pointer-events-none absolute inset-x-0 top-1/2 h-px bg-[#38BDF8]/20" />
              </>
            )}

            {layout.modules
              .filter(m => m.enabled)
              .map(m => {
                const content = renderWidgetPreview(m)
                if (!content) return null
                const isSelected = selectedId === m.id
                const isDrag = draggingId === m.id
                return (
                  <div
                    key={m.id}
                    onPointerDown={e => {
                      e.stopPropagation()
                      const elRect = e.currentTarget.getBoundingClientRect()
                      dragOffsetRef.current = {
                        dx: e.clientX - elRect.left,
                        dy: e.clientY - elRect.top,
                      }
                      canvasRef.current?.setPointerCapture(e.pointerId)
                      setSelectedId(m.id)
                      setDraggingId(m.id)
                    }}
                    style={{
                      left: `${m.x}%`,
                      top: `${m.y}%`,
                      transform: `translate3d(0,0,0) scale(${m.scale})`,
                      transformOrigin: 'top left',
                      willChange: isDrag ? 'left, top, transform' : 'auto',
                      opacity: m.opacity,
                      color: m.color,
                      backgroundColor: m.bgColor === 'transparent' ? 'transparent' : 'rgba(11, 17, 32, 0.84)',
                    }}
                    className={`absolute cursor-grab rounded-lg border active:cursor-grabbing ${
                      isDrag
                        ? 'z-30 border-[#8B5CF6]/70 '
                        : isSelected
                          ? 'z-20 border-[#8B5CF6]/70 '
                          : m.bgColor === 'transparent'
                            ? 'border-transparent hover:border-[#38BDF8]/50'
                            : 'border-white/[0.12] hover:border-[#38BDF8]/55'
                    }`}
                  >
                    {content}
                  </div>
                )
              })}

            {draggingId && selected && (
              <>
                {Math.abs(selected.x - 46) <= 1.5 && (
                  <div className="pointer-events-none absolute inset-y-0 left-1/2 w-[1.5px] bg-[#8B5CF6]/20 " />
                )}
                {Math.abs(selected.y - 46) <= 1.5 && (
                  <div className="pointer-events-none absolute inset-x-0 top-1/2 h-[1.5px] bg-[#38BDF8]/90 shadow-[0_0_10px_#38BDF8]" />
                )}
                <div className="pointer-events-none absolute bottom-2.5 left-1/2 -translate-x-1/2 rounded-lg border border-[#8B5CF6]/70 bg-[#09090B]/95 px-3 py-1 font-mono text-[10.5px] font-semibold text-[#E2E8F0] shadow-xl">
                  {selected.label} · X {selected.x.toFixed(1)}% · Y {selected.y.toFixed(1)}%
                </div>
              </>
            )}
          </div>

          <div className="mt-2.5 flex items-center justify-between px-1 text-[11px] text-[#94A3B8]">
            <span>Tip: Drag widgets or use Arrow Keys (Shift+Arrow for fast nudge).</span>
            <span className="rounded-md border border-white/[0.08] bg-white/[0.03] px-2 py-0.5 font-mono text-[10px] text-[#E2E8F0]">In-game: Right Shift</span>
          </div>
        </div>

        {/* Clean Right Inspector + Module List */}
        <div className="mvx-card flex flex-col divide-y divide-white/[0.06] overflow-hidden">
          {selected && (
            <div className="space-y-3.5 p-4">
              <div className="flex items-center justify-between">
                <div>
                  <h2 className="text-sm font-bold text-white">{selected.label}</h2>
                  <p className="font-mono text-[10px] uppercase text-[#64748B]">
                    {selected.category} · X {selected.x}% · Y {selected.y}%
                  </p>
                </div>
                <ToggleSwitch
                  checked={selected.enabled}
                  onChange={v => updateModule(selected.id, { enabled: v })}
                />
              </div>

              <div className="grid grid-cols-2 gap-3">
                <label className="block text-[11px] text-[#94A3B8]">
                  <div className="flex justify-between">
                    <span>Scale</span>
                    <span className="font-mono text-white">{selected.scale.toFixed(2)}x</span>
                  </div>
                  <input
                    type="range"
                    min={0.6}
                    max={1.6}
                    step={0.05}
                    value={selected.scale}
                    onChange={e => updateModule(selected.id, { scale: Number(e.target.value) })}
                    className="mt-1.5 w-full accent-[#8B5CF6]"
                  />
                </label>

                <label className="block text-[11px] text-[#94A3B8]">
                  <div className="flex justify-between">
                    <span>Opacity</span>
                    <span className="font-mono text-white">{Math.round(selected.opacity * 100)}%</span>
                  </div>
                  <input
                    type="range"
                    min={0.25}
                    max={1.0}
                    step={0.05}
                    value={selected.opacity}
                    onChange={e => updateModule(selected.id, { opacity: Number(e.target.value) })}
                    className="mt-1.5 w-full accent-[#8B5CF6]"
                  />
                </label>
              </div>

              <div className="flex items-center justify-between gap-2 pt-0.5">
                <div className="flex items-center gap-1.5">
                  {SWATCHES.map(hex => (
                    <button
                      key={hex}
                      type="button"
                      onClick={() => updateModule(selected.id, { color: hex })}
                      style={{ backgroundColor: hex }}
                      className={`h-5 w-5 rounded-full border transition ${
                        selected.color.toLowerCase() === hex.toLowerCase() ? 'scale-110 border-white' : 'border-white/20'
                      }`}
                    />
                  ))}
                  <input
                    type="color"
                    value={selected.color}
                    onChange={e => updateModule(selected.id, { color: e.target.value })}
                    className="h-5 w-6 cursor-pointer rounded border border-white/15 bg-transparent"
                    title="Custom color"
                  />
                </div>
                <div className="flex items-center gap-1.5">
                  <button
                    type="button"
                    onClick={resetSelectedModule}
                    title="Reset this module to defaults"
                    className="mvx-btn-ghost px-2 py-1 text-[10px]"
                  >
                    <RotateCcw size={11} />
                  </button>
                  <button
                    type="button"
                    onClick={() => updateModule(selected.id, { bgColor: selected.bgColor === 'transparent' ? '#0E0E11' : 'transparent' })}
                    className="mvx-btn-ghost px-2.5 py-1 text-[10px]"
                  >
                    {selected.bgColor === 'transparent' ? 'No Box' : 'Dark Box'}
                  </button>
                </div>
              </div>
            </div>
          )}

          {/* Compact Tabbed Module Switcher */}
          <div className="flex flex-1 flex-col p-3.5">
            <div className="mb-2.5 flex rounded-md border border-white/[0.08] bg-[#09090B] p-0.5 text-[11px] font-semibold">
              <button
                onClick={() => setListTab('hud')}
                className={`flex-1 rounded py-1 transition ${listTab === 'hud' ? 'bg-[#8B5CF6]/20 text-white' : 'text-[#94A3B8]'}`}
              >
                HUD Modules ({layout.modules.filter(m => m.category === 'hud').length})
              </button>
              <button
                onClick={() => setListTab('visual')}
                className={`flex-1 rounded py-1 transition ${listTab === 'visual' ? 'bg-[#8B5CF6]/20 text-white' : 'text-[#94A3B8]'}`}
              >
                PvP Visuals ({layout.modules.filter(m => m.category === 'visual').length})
              </button>
            </div>

            <div className="max-h-[340px] space-y-1 overflow-y-auto pr-1">
              {listedModules.map(m => {
                const active = selectedId === m.id
                return (
                  <div
                    key={m.id}
                    onClick={() => setSelectedId(m.id)}
                    className={`flex cursor-pointer items-center justify-between rounded-md border px-3 py-2 text-xs transition ${
                      active
                        ? 'border-white/30 bg-[#1B2438] text-[#F8FAFC]'
                        : 'border-transparent bg-[#141417] text-[#94A3B8] hover:border-white/[0.08] hover:text-[#F8FAFC]'
                    }`}
                  >
                    <span className="truncate font-medium">{m.label}</span>
                    <ToggleSwitch
                      checked={m.enabled}
                      onChange={v => updateModule(m.id, { enabled: v })}
                    />
                  </div>
                )
              })}
            </div>
          </div>
        </div>
      </div>
    </div>
  )
}
