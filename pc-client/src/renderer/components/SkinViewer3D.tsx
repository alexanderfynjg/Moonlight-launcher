import { useEffect, useRef, useState } from 'react'
import { SkinViewer, IdleAnimation, WalkingAnimation, WaveAnimation } from 'skinview3d'
import { Upload, User, Wind } from 'lucide-react'
import { avatarUrl, cleanupStagedFile, mvx, stageBrowserFile, STEVE_FALLBACK_SVG } from '../services/client'

const STORAGE_KEY = 'minevex_custom_skins_v1'
const SKIN_NAME_KEY = 'minevex_custom_skin_names_v1'
const CAPE_PREF_KEY = 'minevex_preview_cape_v1'
const POSE_PREF_KEY = 'minevex_preview_pose_v1'

type CapeStyle = 'obsidian_cape' | 'silver_cape' | 'ghost_cape' | 'none'
type PoseStyle = 'window' | 'idle' | 'walk' | 'wave'

const CAPE_ORDER: CapeStyle[] = ['obsidian_cape', 'silver_cape', 'ghost_cape', 'none']
const CAPE_LABELS: Record<CapeStyle, string> = {
  obsidian_cape: 'Obsidian',
  silver_cape: 'Silver',
  ghost_cape: 'Ghost',
  none: 'Off',
}

const POSE_ORDER: PoseStyle[] = ['window', 'idle', 'walk', 'wave']
const POSE_LABELS: Record<PoseStyle, string> = {
  window: 'Window',
  idle: 'Idle',
  walk: 'Walk',
  wave: 'Wave',
}

function loadCustomSkins(): Record<string, string> {
  try {
    return JSON.parse(localStorage.getItem(STORAGE_KEY) || '{}')
  } catch {
    return {}
  }
}

function loadCustomSkinNames(): Record<string, string> {
  try {
    return JSON.parse(localStorage.getItem(SKIN_NAME_KEY) || '{}')
  } catch {
    return {}
  }
}

function loadCapePref(): CapeStyle {
  try {
    const v = localStorage.getItem(CAPE_PREF_KEY) as CapeStyle | null
    if (v && CAPE_ORDER.includes(v)) return v
  } catch {}
  return 'obsidian_cape'
}

function loadPosePref(): PoseStyle {
  try {
    const v = localStorage.getItem(POSE_PREF_KEY) as PoseStyle | null
    if (v && POSE_ORDER.includes(v)) return v
  } catch {}
  return 'window'
}

/** Generates a crisp 64x32 Minevex 3D Cape texture in the monochrome gray/black/white palette. */
function buildMinevexCapeDataUrl(style: CapeStyle): string | null {
  if (style === 'none' || typeof document === 'undefined') return null
  const c = document.createElement('canvas')
  c.width = 64
  c.height = 32
  const ctx = c.getContext('2d')
  if (!ctx) return null

  const palettes: Record<Exclude<CapeStyle, 'none'>, { top: string; bot: string; trim: string; emblem: string }> = {
    obsidian_cape: { top: '#18181B', bot: '#09090B', trim: '#71717A', emblem: '#FFFFFF' },
    silver_cape: { top: '#3F3F46', bot: '#18181B', trim: '#E4E4E7', emblem: '#FAFAFA' },
    ghost_cape: { top: '#E4E4E7', bot: '#A1A1AA', trim: '#FFFFFF', emblem: '#09090B' },
  }
  const pal = palettes[style]

  ctx.fillStyle = pal.bot
  ctx.fillRect(0, 0, 64, 32)

  const paintFace = (ox: number, oy: number, w: number, h: number, drawEmblem: boolean) => {
    const grad = ctx.createLinearGradient(ox, oy, ox, oy + h)
    grad.addColorStop(0, pal.top)
    grad.addColorStop(1, pal.bot)
    ctx.fillStyle = grad
    ctx.fillRect(ox, oy, w, h)

    ctx.fillStyle = pal.trim
    ctx.fillRect(ox, oy, w, 1)
    ctx.fillRect(ox, oy + h - 1, w, 1)
    ctx.fillRect(ox, oy, 1, h)
    ctx.fillRect(ox + w - 1, oy, 1, h)

    if (drawEmblem) {
      ctx.fillStyle = pal.emblem
      const vPixels: Array<[number, number]> = [
        [2, 4], [7, 4],
        [2, 5], [7, 5],
        [3, 6], [6, 6],
        [3, 7], [6, 7],
        [4, 8], [5, 8],
        [4, 9], [5, 9],
        [4, 10], [5, 10],
      ]
      for (const [px, py] of vPixels) {
        ctx.fillRect(ox + px, oy + py, 1, 1)
      }
      ctx.fillStyle = '#F8FAFC'
      ctx.fillRect(ox + 4, oy + 11, 2, 1)
    }
  }

  paintFace(1, 1, 10, 16, true)
  paintFace(12, 1, 10, 16, false)
  return c.toDataURL('image/png')
}

/**
 * Normalizes an uploaded skin PNG to the standard 64x64 (or keeps a valid
 * 64x32 legacy) layout for the 3D preview. Oversized/HD uploads otherwise
 * distort the model (skinview3d maps UVs on the 64-wide layout). The original
 * file bytes are still what gets staged/saved for in-game use.
 */
export async function normalizeSkinPreviewDataUrl(file: File): Promise<string> {
  const raw = await new Promise<string>((resolve, reject) => {
    const reader = new FileReader()
    reader.onload = () => typeof reader.result === 'string' ? resolve(reader.result) : reject(new Error('Could not read the PNG file.'))
    reader.onerror = () => reject(new Error('Could not read the PNG file.'))
    reader.readAsDataURL(file)
  })
  if (typeof document === 'undefined') return raw
  try {
    const img = await new Promise<HTMLImageElement>((resolve, reject) => {
      const im = new Image()
      im.onload = () => resolve(im)
      im.onerror = () => reject(new Error('Could not decode the PNG file.'))
      im.src = raw
    })
    if (img.width === 64 && (img.height === 64 || img.height === 32)) return raw
    const c = document.createElement('canvas')
    c.width = 64
    c.height = 64
    const g = c.getContext('2d')
    if (!g) return raw
    g.imageSmoothingEnabled = false
    g.drawImage(img, 0, 0, 64, 64)
    return c.toDataURL('image/png')
  } catch {
    return raw
  }
}

export default function SkinViewer3D({
  username,
  profileId,
  paused = false,
  width = 236,
  height = 258,
  zoom = 0.88,
  groundAlign = false,
  enableZoom = false,
  showControls = true,
  defaultPose,
  springBackOnRelease = false,
  previewSkinName,
  previewSkinUrl,
  forcedPose,
  forcedCape,
  autoRotate = false,
  notify,
}: {
  username: string
  profileId?: string | null
  paused?: boolean
  width?: number
  height?: number
  zoom?: number
  groundAlign?: boolean
  enableZoom?: boolean
  showControls?: boolean
  defaultPose?: PoseStyle
  springBackOnRelease?: boolean
  previewSkinName?: string | null
  previewSkinUrl?: string | null
  forcedPose?: PoseStyle
  forcedCape?: CapeStyle
  autoRotate?: boolean
  notify?: (kind: 'success' | 'error' | 'info', title: string, detail?: string) => void
}) {
  const canvasRef = useRef<HTMLCanvasElement>(null)
  const fileRef = useRef<HTMLInputElement>(null)
  const viewerRef = useRef<SkinViewer | null>(null)
  const [windowFocused, setWindowFocused] = useState(true)
  const [customSkin, setCustomSkin] = useState<string | null>(() => loadCustomSkins()[username.toLowerCase()] ?? null)
  const [skinName, setSkinName] = useState<string>(() => loadCustomSkinNames()[username.toLowerCase()] ?? '')
  const [pausedHeadUrl, setPausedHeadUrl] = useState<string | null>(null)
  const [capeStyle, setCapeStyle] = useState<CapeStyle>(() => loadCapePref())
  const [poseStyle, setPoseStyle] = useState<PoseStyle>(() => defaultPose ?? loadPosePref())
  const [editingSkin, setEditingSkin] = useState(false)
  const [draftName, setDraftName] = useState('')

  const effectivePose = forcedPose ?? poseStyle
  const effectiveCape = forcedCape ?? capeStyle

  useEffect(() => {
    setCustomSkin(loadCustomSkins()[username.toLowerCase()] ?? null)
    setSkinName(loadCustomSkinNames()[username.toLowerCase()] ?? '')
  }, [username])

  // Sync the paused in-game 2D head with the user's actual active skin (custom PNG crop or chosen skin name)
  useEffect(() => {
    let alive = true
    const rawCustom = previewSkinUrl || (!previewSkinName ? customSkin : null)
    if (rawCustom) {
      const img = new Image()
      img.crossOrigin = 'anonymous'
      img.onload = () => {
        if (!alive) return
        try {
          const c = document.createElement('canvas')
          c.width = 96
          c.height = 96
          const g = c.getContext('2d')
          if (g) {
            g.imageSmoothingEnabled = false
            const sx = img.width / 64
            const sy = img.height >= 64 ? img.height / 64 : img.height / 32
            // Base 8x8 face at (8, 8)
            g.drawImage(img, 8 * sx, 8 * sy, 8 * sx, 8 * sy, 0, 0, 96, 96)
            // Outer 8x8 hat/helmet layer at (40, 8)
            g.drawImage(img, 40 * sx, 8 * sy, 8 * sx, 8 * sy, 0, 0, 96, 96)
            setPausedHeadUrl(c.toDataURL('image/png'))
            return
          }
        } catch {
          // fall through to avatarUrl
        }
        setPausedHeadUrl(null)
      }
      img.onerror = () => { if (alive) setPausedHeadUrl(null) }
      img.src = rawCustom
    } else {
      setPausedHeadUrl(null)
    }
    return () => { alive = false }
  }, [customSkin, previewSkinUrl, previewSkinName, skinName, username])

  useEffect(() => {
    const onBlur = () => setWindowFocused(false)
    const onFocus = () => setWindowFocused(true)
    const onVis = () => setWindowFocused(!document.hidden)
    window.addEventListener('blur', onBlur)
    window.addEventListener('focus', onFocus)
    document.addEventListener('visibilitychange', onVis)
    return () => {
      window.removeEventListener('blur', onBlur)
      window.removeEventListener('focus', onFocus)
      document.removeEventListener('visibilitychange', onVis)
    }
  }, [])

  // Completely free WebGL GPU context whenever Minecraft is running or launcher is unfocused!
  const suspended = paused || !windowFocused

  useEffect(() => {
    if (suspended) return
    const canvas = canvasRef.current
    if (!canvas) return

    const viewer = new SkinViewer({
      canvas,
      width,
      height,
    })
    viewer.renderer.setPixelRatio(Math.min(window.devicePixelRatio || 1, 1.75))
    viewer.setSize(width, height)
    viewer.fov = 38
    viewer.zoom = zoom
    viewer.autoRotate = autoRotate
    viewer.autoRotateSpeed = 0.55
    viewer.controls.enableRotate = true
    viewer.controls.enableZoom = enableZoom
    viewer.controls.enablePan = false
    viewer.controls.minPolarAngle = 0.25
    viewer.controls.maxPolarAngle = Math.PI - 0.25

    // Set animation BEFORE applying resting yaw on playerWrapper (set animation resets playerObject.rotation to 0)
    if (effectivePose === 'window') {
      const idle = new IdleAnimation()
      idle.speed = 0.52
      viewer.animation = idle
      // Facing forward at a clean 3/4 side angle matching Mobile Home
      viewer.playerWrapper.rotation.y = -0.52
    } else if (effectivePose === 'walk') {
      const walk = new WalkingAnimation()
      walk.speed = 0.75
      viewer.animation = walk
      viewer.playerWrapper.rotation.y = 0.35
    } else if (effectivePose === 'wave') {
      const wave = new WaveAnimation()
      wave.speed = 0.72
      viewer.animation = wave
      viewer.playerWrapper.rotation.y = 0.15
    } else {
      const idle = new IdleAnimation()
      idle.speed = 0.65
      viewer.animation = idle
      viewer.playerWrapper.rotation.y = 0.25
    }

    if (groundAlign) {
      // Shift character down inside the frustum so boots plant directly near the canvas bottom edge
      viewer.playerWrapper.position.y = -2.2
    }
    viewerRef.current = viewer

    // Lock OrbitControls distance when zoom is disabled so camera distance can never drift
    const restTarget = viewer.controls.target.clone()
    const restOffset = viewer.camera.position.clone().sub(restTarget)
    const restRadius = restOffset.length()
    const restTheta = Math.atan2(restOffset.x, restOffset.z)
    const restPhi = Math.acos(Math.max(-1, Math.min(1, restOffset.y / (restRadius || 1))))
    if (!enableZoom) {
      viewer.controls.minDistance = restRadius
      viewer.controls.maxDistance = restRadius
    }

    // Optional spherical spring-back rotation: orbits smoothly on constant radius (never zooms in!)
    let springRaf = 0
    let dragging = false
    const onPointerDown = () => { dragging = true }
    const onPointerUp = () => { dragging = false }
    if (springBackOnRelease) {
      canvas.addEventListener('pointerdown', onPointerDown)
      window.addEventListener('pointerup', onPointerUp)
      window.addEventListener('pointercancel', onPointerUp)
      const tickSpring = () => {
        if (!dragging && viewerRef.current === viewer) {
          const target = viewer.controls.target
          const offset = viewer.camera.position.clone().sub(target)
          const curR = offset.length() || restRadius
          const curTheta = Math.atan2(offset.x, offset.z)
          const curPhi = Math.acos(Math.max(-1, Math.min(1, offset.y / curR)))
          let dTheta = restTheta - curTheta
          while (dTheta > Math.PI) dTheta -= Math.PI * 2
          while (dTheta < -Math.PI) dTheta += Math.PI * 2
          const dPhi = restPhi - curPhi
          const dR = restRadius - curR
          if (Math.abs(dTheta) > 0.002 || Math.abs(dPhi) > 0.002 || Math.abs(dR) > 0.01) {
            const nextTheta = curTheta + dTheta * 0.14
            const nextPhi = curPhi + dPhi * 0.14
            const sinPhi = Math.sin(nextPhi)
            viewer.camera.position.set(
              target.x + restRadius * sinPhi * Math.sin(nextTheta),
              target.y + restRadius * Math.cos(nextPhi),
              target.z + restRadius * sinPhi * Math.cos(nextTheta),
            )
            viewer.controls.update()
          }
        }
        springRaf = window.requestAnimationFrame(tickSpring)
      }
      springRaf = window.requestAnimationFrame(tickSpring)
    }

    const activeSkinUser = (previewSkinName || skinName || username || 'Steve').trim()
    const primarySrc = previewSkinUrl || (previewSkinName ? `https://mc-heads.net/skin/${encodeURIComponent(previewSkinName)}` : customSkin) || `https://mc-heads.net/skin/${encodeURIComponent(activeSkinUser)}`
    viewer.loadSkin(primarySrc, { model: 'auto-detect' }).catch(() => {
      void viewer.loadSkin(`https://minotar.net/skin/${encodeURIComponent(activeSkinUser)}`, { model: 'auto-detect' }).catch(() => {
        void viewer.loadSkin('https://mc-heads.net/skin/Steve', { model: 'auto-detect' }).catch(() => {})
      })
    })

    const capeUrl = buildMinevexCapeDataUrl(effectiveCape)
    if (capeUrl) {
      void viewer.loadCape(capeUrl).catch(() => {})
    } else {
      viewer.loadCape(null)
    }

    return () => {
      if (springRaf) window.cancelAnimationFrame(springRaf)
      if (springBackOnRelease) {
        canvas.removeEventListener('pointerdown', onPointerDown)
        window.removeEventListener('pointerup', onPointerUp)
        window.removeEventListener('pointercancel', onPointerUp)
      }
      viewer.dispose()
      viewerRef.current = null
    }
  }, [username, skinName, customSkin, previewSkinName, previewSkinUrl, effectiveCape, effectivePose, springBackOnRelease, autoRotate, enableZoom, zoom, groundAlign, width, height, suspended])

  const cycleCape = () => {
    const next = CAPE_ORDER[(CAPE_ORDER.indexOf(capeStyle) + 1) % CAPE_ORDER.length]
    setCapeStyle(next)
    try { localStorage.setItem(CAPE_PREF_KEY, next) } catch {}
  }

  const cyclePose = () => {
    const next = POSE_ORDER[(POSE_ORDER.indexOf(poseStyle) + 1) % POSE_ORDER.length]
    setPoseStyle(next)
    try { localStorage.setItem(POSE_PREF_KEY, next) } catch {}
  }

  const applySkinName = () => {
    const clean = draftName.trim().replace(/[^a-zA-Z0-9_]/g, '').slice(0, 16)
    const names = loadCustomSkinNames()
    if (clean) {
      names[username.toLowerCase()] = clean
    } else {
      delete names[username.toLowerCase()]
    }
    localStorage.setItem(SKIN_NAME_KEY, JSON.stringify(names))
    const skins = loadCustomSkins()
    if (skins[username.toLowerCase()]) {
      delete skins[username.toLowerCase()]
      localStorage.setItem(STORAGE_KEY, JSON.stringify(skins))
      setCustomSkin(null)
    }
    setSkinName(clean)
    setEditingSkin(false)
    if (profileId) {
      void mvx().profiles.saveSkin(profileId, clean).then(() => {
        notify?.('success', 'Skin saved', clean ? `Using ${clean}'s Minecraft skin in game.` : 'Using the default account skin in game.')
      }).catch(err => {
        notify?.('error', 'Could not save skin', err instanceof Error ? err.message : String(err))
      })
    }
  }

  const onPickSkin = async (e: React.ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0]
    if (!file) return
    e.currentTarget.value = ''
    if (!profileId) {
      notify?.('error', 'Select a profile first', 'A custom skin needs a game profile to be saved for in-game use.')
      return
    }
    if (file.size > 2 * 1024 * 1024) {
      notify?.('error', 'Skin image is too large', 'Choose a PNG under 2 MB.')
      return
    }

    let stagedPath: string | null = null
    try {
      const preview = await normalizeSkinPreviewDataUrl(file)
      stagedPath = await stageBrowserFile(file)
      await mvx().profiles.saveSkin(profileId, skinName, stagedPath)

      const map = loadCustomSkins()
      map[username.toLowerCase()] = preview
      localStorage.setItem(STORAGE_KEY, JSON.stringify(map))
      setCustomSkin(preview)
      notify?.('success', 'Custom skin saved', 'Your PNG will be used in singleplayer and multiplayer.')
    } catch (err) {
      notify?.('error', 'Could not save skin', err instanceof Error ? err.message : String(err))
    } finally {
      if (stagedPath) void cleanupStagedFile(stagedPath)
    }
  }

  return (
    <div className="group relative flex flex-col items-center justify-center select-none">
      {/* Subtle Warm Window Rim & Monochrome Floor Glow */}
      <div
        className="pointer-events-none absolute top-1/2 left-1/2 -z-10 h-48 w-48 -translate-x-1/2 -translate-y-1/2 rounded-full blur-3xl"
        style={{
          background:
            'radial-gradient(circle, rgba(255,255,255,0.14) 0%, rgba(255,255,255,0.04) 55%, transparent 78%)',
        }}
      />
      <div className="relative flex flex-col items-center justify-center">
        {suspended ? (
          <div
            style={{ width, height }}
            className="flex flex-col items-center justify-center gap-2.5 text-center"
          >
            <img
              src={pausedHeadUrl || avatarUrl((previewSkinName || skinName || username || 'Steve').trim(), undefined, 96)}
              onError={e => { e.currentTarget.src = STEVE_FALLBACK_SVG }}
              alt={username}
              className="pixelated h-24 w-24 rounded-xl border border-white/15 bg-[#111114]"
            />
            <span className="rounded-full border border-white/10 bg-[#09090B]/85 px-3 py-1 text-[10px] font-medium text-[#A1A1AA]">
              3D preview paused while in-game
            </span>
          </div>
        ) : (
          <canvas
            ref={canvasRef}
            style={{ width, height, aspectRatio: `${width} / ${height}` }}
            className="relative z-10 shrink-0 cursor-grab active:cursor-grabbing drop-shadow-[0_22px_28px_rgba(0,0,0,0.8)]"
          />
        )}
      </div>

      <input ref={fileRef} type="file" accept="image/png" onChange={e => void onPickSkin(e)} className="hidden" />

      {/* Compact Floating Customizer Bar (Pose, Cape, Skin Name, Upload PNG) */}
      {showControls && (editingSkin ? (
        <div className="mt-2 flex items-center gap-1.5 rounded-xl border border-white/20 bg-[#141417]/95 p-1.5 shadow-2xl backdrop-blur-md">
          <input
            type="text"
            value={draftName}
            onChange={e => setDraftName(e.target.value)}
            onKeyDown={e => {
              if (e.key === 'Enter') applySkinName()
              if (e.key === 'Escape') setEditingSkin(false)
            }}
            placeholder="MC username..."
            maxLength={16}
            autoFocus
            className="w-28 rounded-lg bg-white/[0.07] px-2 py-1 text-[11px] text-white outline-none placeholder:text-[#71717A]"
          />
          <button
            type="button"
            onClick={applySkinName}
            className="rounded-lg bg-white px-2.5 py-1 text-[11px] font-bold text-[#09090B] transition hover:bg-[#E4E4E7]"
          >
            Apply
          </button>
        </div>
      ) : (
        <div className="mt-2 flex items-center gap-1.5 opacity-85 transition duration-200 group-hover:opacity-100">
          <button
            type="button"
            onClick={cyclePose}
            className="inline-flex items-center gap-1 rounded-lg border border-white/[0.12] bg-[#141417]/85 px-2.5 py-1 text-[10.5px] font-semibold text-[#E4E4E7] backdrop-blur-md transition hover:border-white/35 hover:text-white"
            title="Switch 3D character pose (Window / Idle / Walk / Wave)"
          >
            <Wind size={11} className="text-[#A1A1AA]" />
            {POSE_LABELS[poseStyle]}
          </button>
          <button
            type="button"
            onClick={cycleCape}
            className="inline-flex items-center gap-1 rounded-lg border border-white/[0.12] bg-[#141417]/85 px-2.5 py-1 text-[10.5px] font-semibold text-[#E4E4E7] backdrop-blur-md transition hover:border-white/35 hover:text-white"
            title="Preview Minevex 3D Cape"
          >
            Cape: {CAPE_LABELS[capeStyle]}
          </button>
          <button
            type="button"
            onClick={() => { setDraftName(skinName || username); setEditingSkin(true) }}
            className="inline-flex items-center gap-1 rounded-lg border border-white/[0.12] bg-[#141417]/85 px-2.5 py-1 text-[10.5px] font-semibold text-[#E4E4E7] backdrop-blur-md transition hover:border-white/35 hover:text-white"
            title="Set skin by Minecraft player name"
          >
            <User size={11} />
            {skinName || 'Skin'}
          </button>
          <button
            type="button"
            onClick={() => fileRef.current?.click()}
            className="inline-flex items-center gap-1 rounded-lg border border-white/[0.12] bg-[#141417]/85 px-2 py-1 text-[10.5px] font-semibold text-[#A1A1AA] backdrop-blur-md transition hover:border-white/35 hover:text-white"
            title="Upload custom Minecraft skin PNG"
          >
            <Upload size={11} />
          </button>
        </div>
      ))}
    </div>
  )
}
