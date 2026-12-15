import { useCallback, useEffect, useRef, useState } from 'react'
import { Drumstick, MessageCircle, Mic, Send, X } from 'lucide-react'
import { mvx } from '../services/client'
import foxIdle from '../assets/fox-pet.png'
import foxBlink from '../assets/fox-pet-blink.png'
import foxStepA from '../assets/fox-pet-step-a.png'
import foxStepB from '../assets/fox-pet-step-b.png'

/**
 * Minevex AI pet ("Vexy" by default): a draggable pixel fox that floats over the
 * launcher, walks and jumps around on its own, can be thrown anywhere, gets
 * hungry/sleepy, shows emotions, and chats by text or voice via the Minevex AI
 * assistant endpoint (API keys stay server-side; local replies are the fallback).
 * Disabled by default — users opt in from Settings.
 */

const PET_STORE_KEY = 'minevex_pet_v1'
const PREFS_STORE_KEY = 'minevex_pet_prefs'
const BOX_W = 184
const BOX_H = 196
const FOX_H = 104

type PetPos = { x: number; y: number }
type HeartBit = { id: number; left: number }
type Mood = 'happy' | 'excited' | 'sleepy' | 'hungry'

function loadPetState(): { hunger: number; lastDecay: number; pos: PetPos | null; stay: boolean } {
  try {
    const raw = localStorage.getItem(PET_STORE_KEY)
    if (raw) {
      const p = JSON.parse(raw) as { hunger?: number; lastDecay?: number; pos?: PetPos | null; stay?: boolean }
      return {
        hunger: typeof p.hunger === 'number' ? p.hunger : 85,
        lastDecay: typeof p.lastDecay === 'number' ? p.lastDecay : Date.now(),
        pos: p.pos && typeof p.pos.x === 'number' && typeof p.pos.y === 'number' ? p.pos : null,
        stay: p.stay === true,
      }
    }
  } catch { /* ignore */ }
  return { hunger: 85, lastDecay: Date.now(), pos: null, stay: false }
}

function loadPrefsMirror(): { enabled?: boolean; petName?: string } {
  try {
    const raw = localStorage.getItem(PREFS_STORE_KEY)
    if (raw) return JSON.parse(raw) as { enabled?: boolean; petName?: string }
  } catch { /* ignore */ }
  return {}
}

const IDLE_LINES = [
  'Watching you play... you\'re doing great!',
  'Did you know? Long-press me for snacks.',
  'I love wandering around the launcher with you.',
  'Throw me anywhere — I always land on my paws!',
  'I\'m your AI pet. Ask me anything — by voice, text, or both!',
  'Shiny shaders, smooth FPS... good choices!',
]

const HUNGRY_LINES = [
  "I'm so hungry... pick Feed from my menu, please?",
  'My tummy is rumbling. Snacks?',
  'Too hungry to walk fast... feed me?',
  'A berry/apple would make my day...',
]

const FED_LINES = ['Yum! Thank you!', 'Nom nom nom. Delicious!', 'Best snack ever. I feel strong again!']
const PET_LINES = ['Hehe, that tickles!', "You're my favorite human.", 'Happy fox noises!', 'Best day ever!']

function greetingLine(): string {
  const h = new Date().getHours()
  if (h < 5) return 'Up at this hour? I\'m here with you.'
  if (h < 12) return 'Good morning! Ready to play?'
  if (h < 18) return 'Good afternoon! Hold me for a snack menu.'
  return 'Good evening! One more world before bed?'
}

export default function PetCompanion() {
  const [enabled, setEnabled] = useState(false)
  const [petName, setPetName] = useState('Vexo')
  const initial = useRef(loadPetState()).current
  const [hunger, setHunger] = useState(initial.hunger)
  const [pos, setPos] = useState<PetPos | null>(initial.pos)
  const [bubble, setBubble] = useState('')
  const [bubbleVisible, setBubbleVisible] = useState(false)
  const [mood, setMood] = useState<Mood>('happy')
  const [hearts, setHearts] = useState<HeartBit[]>([])
  const [menuOpen, setMenuOpen] = useState(false)
  const [chatOpen, setChatOpen] = useState(false)
  const [chatText, setChatText] = useState('')
  const [jumping, setJumping] = useState(false)
  const [walking, setWalking] = useState(false)
  const [blinking, setBlinking] = useState(false)
  const [walkPhase, setWalkPhase] = useState(false)
  const [rotation, setRotation] = useState(0)

  const posRef = useRef<PetPos>({ x: 0, y: 0 })
  const dragRef = useRef<{
    downX: number; downY: number; startX: number; startY: number; downT: number
    lastX: number; lastY: number; lastT: number; vx: number; vy: number; moved: boolean
  } | null>(null)
  const chatOpenRef = useRef(false)
  useEffect(() => { chatOpenRef.current = chatOpen }, [chatOpen])
  // Persistent "stay where you are" mode (survives client restarts).
  const [staying, setStayingState] = useState(initial.stay)
  const stayingRef = useRef(initial.stay)
  useEffect(() => { stayingRef.current = staying }, [staying])
  const [quickOpen, setQuickOpen] = useState(false)
  const lastTapRef = useRef(0)
  const flingRef = useRef<number | null>(null)
  const hideTimer = useRef<number | null>(null)
  const hungerRef = useRef(hunger)
  hungerRef.current = hunger
  const lastDecayRef = useRef(initial.lastDecay)
  const greetedRef = useRef(false)

  // Bounds are for the FOX itself (bottom-right 40px of the 184x196 box), not
  // the whole box: clamping by the box stopped throws ~150px before the fox
  // visually reached any screen edge ("nabangga agad").
  const clampPos = useCallback((x: number, y: number): PetPos => {
    const foxLeft = BOX_W - 40
    const foxTop = BOX_H - 50
    const minX = -foxLeft
    const minY = -foxTop
    const maxX = Math.max(minX, window.innerWidth - foxLeft - 40)
    const maxY = Math.max(minY, window.innerHeight - foxTop - 50)
    return { x: Math.max(minX, Math.min(maxX, x)), y: Math.max(minY, Math.min(maxY, y)) }
  }, [])

  const savePetState = useCallback((h: number, p: PetPos | null) => {
    try {
      localStorage.setItem(PET_STORE_KEY, JSON.stringify({
        hunger: h,
        lastDecay: lastDecayRef.current,
        pos: p,
        stay: stayingRef.current,
      }))
    } catch { /* best effort */ }
  }, [])

  const applyDecay = useCallback((): number => {
    const now = Date.now()
    const elapsedMin = Math.max(0, Math.floor((now - lastDecayRef.current) / 60000))
    if (elapsedMin <= 0) return hungerRef.current
    const next = Math.max(0, hungerRef.current - Math.ceil(elapsedMin * 0.25))
    lastDecayRef.current = now
    setHunger(next)
    return next
  }, [])

  const showBubble = useCallback((text: string, ms = 4200) => {
    setBubble(text)
    setBubbleVisible(true)
    if (hideTimer.current !== null) window.clearTimeout(hideTimer.current)
    hideTimer.current = window.setTimeout(() => setBubbleVisible(false), ms)
  }, [])

  const refreshMood = useCallback((h: number): Mood => {
    const hour = new Date().getHours()
    const m: Mood = h < 20 ? 'hungry' : hour < 5 ? 'sleepy' : 'happy'
    setMood(prev => (prev === 'excited' ? prev : m))
    return m
  }, [])

  const excite = useCallback((ms: number) => {
    setMood('excited')
    window.setTimeout(() => {
      setMood(prev => (prev === 'excited' ? refreshMood(hungerRef.current) : prev))
    }, ms)
  }, [refreshMood])

  const spawnHearts = useCallback(() => {
    const bits: HeartBit[] = [0, 1, 2].map(i => ({ id: Date.now() + i, left: 18 + Math.round(Math.random() * 36) }))
    setHearts(prev => [...prev, ...bits])
    window.setTimeout(() => {
      setHearts(prev => prev.filter(hb => !bits.some(b => b.id === hb.id)))
    }, 1050)
  }, [])

  const doJump = useCallback(() => {
    setJumping(true)
    window.setTimeout(() => setJumping(false), 450)
  }, [])

  // --- settings (Rust canonical + localStorage mirror for instant toggle) ---
  useEffect(() => {
    let cancelled = false
    const refresh = async () => {
      try {
        const s = await mvx().settings.get()
        const mirror = loadPrefsMirror()
        if (cancelled) return
        setEnabled(mirror.enabled ?? !!s.petEnabled)
        setPetName((mirror.petName ?? s.petName ?? 'Vexo').trim() || 'Vexo')
      } catch { /* keep mirrored values */ }
    }
    void refresh()
    const onPrefs = () => { void refresh() }
    window.addEventListener('minevex-pet-settings', onPrefs)
    return () => { cancelled = true; window.removeEventListener('minevex-pet-settings', onPrefs) }
  }, [])

  // --- initial position + hunger decay + greeting ---
  useEffect(() => {
    if (!enabled) return
    const h = applyDecay()
    refreshMood(h)
    if (!posRef.current.x && !posRef.current.y) {
      const start = pos ?? clampPos(window.innerWidth - BOX_W - 10, window.innerHeight - BOX_H - 90)
      posRef.current = start
      setPos(start)
    }
    if (!greetedRef.current) {
      greetedRef.current = true
      const t = window.setTimeout(() => {
        showBubble(`Hi! I'm ${petName}, your Minevex AI pet! Drag or throw me anywhere, hold me for snacks.`, 5600)
      }, 800)
      return () => window.clearTimeout(t)
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [enabled])

  // --- idle mood bubbles ---
  useEffect(() => {
    if (!enabled) return
    const tick = window.setInterval(() => {
      const h = applyDecay()
      savePetState(h, posRef.current)
      if (chatOpenRef.current) return // stay still and quiet while the user is typing
      refreshMood(h)
      // Speech is tap/chat-triggered only: decay + mood still refresh here,
      // but no spontaneous lines (they buried her chat replies).
    }, 18000)
    return () => window.clearInterval(tick)
  }, [enabled, applyDecay, refreshMood, savePetState, showBubble])

  // --- wander: walk anywhere (sometimes onto PLAY), sit pauses, jumps ---
  useEffect(() => {
    if (!enabled) return
    let alive = true
    let timer = 0
    const schedule = (delay: number) => {
      timer = window.setTimeout(() => {
        if (!alive || dragRef.current || flingRef.current !== null || chatOpenRef.current || stayingRef.current) { schedule(4000); return }
        if (Math.random() < 0.15) {
          doJump()
          schedule(7000 + Math.random() * 7000)
          return
        }
        let tx: number
        let ty: number
        let toPlay = false
        const anchor = document.getElementById('minevex-play-anchor')
        if (anchor && Math.random() < 0.3) {
          const r = anchor.getBoundingClientRect()
          tx = r.left + r.width / 2 - BOX_W / 2
          ty = r.top + 10 - 104
          toPlay = true
        } else {
          tx = 8 + Math.random() * Math.max(1, window.innerWidth - BOX_W - 16)
          ty = 8 + Math.random() * Math.max(1, window.innerHeight - BOX_H - 16)
        }
        const clamped = clampPos(tx, ty)
        const dist = Math.hypot(clamped.x - posRef.current.x, clamped.y - posRef.current.y)
        if (dist > 110 || toPlay) {
          setWalking(true)
          posRef.current = clamped
          setPos(clamped)
          window.setTimeout(() => {
            if (!alive) return
            setWalking(false)
            savePetState(hungerRef.current, clamped)
            if (toPlay) {
              doJump()
              excite(3000)
            } else if (Math.random() < 0.35) {
              doJump()
            }
          }, 950)
        }
        schedule(7000 + Math.random() * 7000)
      }, delay)
    }
    schedule(9000)
    return () => { alive = false; window.clearTimeout(timer) }
  }, [enabled, clampPos, doJump, excite, savePetState, showBubble])

  // Blink: closed-eye frame for ~140ms every few seconds (paused while walking).
  useEffect(() => {
    if (!enabled) return
    let alive = true
    let t1 = 0
    let t2 = 0
    const loop = () => {
      t1 = window.setTimeout(() => {
        if (!alive) return
        setBlinking(true)
        t2 = window.setTimeout(() => { if (alive) setBlinking(false) }, 140)
        loop()
      }, 2400 + Math.random() * 2800)
    }
    loop()
    return () => { alive = false; window.clearTimeout(t1); window.clearTimeout(t2) }
  }, [enabled])

  // Walk cycle: alternate paw frames while wandering.
  useEffect(() => {
    if (!walking) return
    const iv = window.setInterval(() => setWalkPhase(v => !v), 180)
    return () => window.clearInterval(iv)
  }, [walking])

  useEffect(() => {
    const onResize = () => {
      const c = clampPos(posRef.current.x, posRef.current.y)
      posRef.current = c
      setPos(c)
    }
    window.addEventListener('resize', onResize)
    return () => window.removeEventListener('resize', onResize)
  }, [clampPos])

  // --- drag & fling ---
  const stopFling = useCallback(() => {
    if (flingRef.current !== null) {
      cancelAnimationFrame(flingRef.current)
      flingRef.current = null
    }
    setRotation(0)
  }, [])

  const startFling = useCallback((vx: number, vy: number) => {
    stopFling()
    let px = posRef.current.x
    let py = posRef.current.y
    let cvx = vx
    let cvy = vy
    let last = performance.now()
    const step = (now: number) => {
      const dt = Math.max(1, now - last)
      last = now
      px += cvx * dt
      py += cvy * dt
      const foxLeft = BOX_W - 40
      const foxTop = BOX_H - 50
      const minX = -foxLeft
      const minY = -foxTop
      const maxX = Math.max(minX, window.innerWidth - foxLeft - 40)
      const maxY = Math.max(minY, window.innerHeight - foxTop - 50)
      if (px < minX) { px = minX; cvx = Math.abs(cvx) * 0.55 }
      if (px > maxX) { px = maxX; cvx = -Math.abs(cvx) * 0.55 }
      if (py < minY) { py = minY; cvy = Math.abs(cvy) * 0.55 }
      if (py > maxY) { py = maxY; cvy = -Math.abs(cvy) * 0.55 }
      posRef.current = { x: px, y: py }
      setPos({ x: px, y: py })
      setRotation(Math.max(-26, Math.min(26, cvx * 14)))
      const decay = Math.pow(0.5, dt / 1000)
      cvx *= decay
      cvy *= decay
      if (Math.hypot(cvx, cvy) < 0.035) {
        flingRef.current = null
        setRotation(0)
        savePetState(hungerRef.current, posRef.current)
        excite(2500)
        showBubble('Wheee! I flew!', 2600)
        return
      }
      flingRef.current = requestAnimationFrame(step)
    }
    flingRef.current = requestAnimationFrame(step)
  }, [excite, savePetState, showBubble, stopFling])

  const onPointerDown = (e: React.PointerEvent<HTMLDivElement>) => {
    stopFling()
    setQuickOpen(false)
    ;(e.currentTarget as HTMLDivElement).setPointerCapture(e.pointerId)
    dragRef.current = {
      downX: e.clientX, downY: e.clientY,
      startX: posRef.current.x, startY: posRef.current.y,
      downT: Date.now(), lastX: e.clientX, lastY: e.clientY, lastT: Date.now(),
      vx: 0, vy: 0, moved: false,
    }
  }

  const onPointerMove = (e: React.PointerEvent<HTMLDivElement>) => {
    const drag = dragRef.current
    if (!drag) return
    const nx = drag.startX + (e.clientX - drag.downX)
    const ny = drag.startY + (e.clientY - drag.downY)
    if (Math.abs(e.clientX - drag.downX) + Math.abs(e.clientY - drag.downY) > 8) drag.moved = true
    const c = clampPos(nx, ny)
    posRef.current = c
    setPos(c)
    const now = Date.now()
    const dt = Math.max(1, now - drag.lastT)
    if (dt <= 120) {
      drag.vx = (e.clientX - drag.lastX) / dt
      drag.vy = (e.clientY - drag.lastY) / dt
    }
    drag.lastX = e.clientX
    drag.lastY = e.clientY
    drag.lastT = now
  }

  const onPointerUp = () => {
    const drag = dragRef.current
    dragRef.current = null
    if (!drag) return
    const heldMs = Date.now() - drag.downT
    if (!drag.moved) {
      if (heldMs >= 500) {
        setMenuOpen(v => !v)
        setChatOpen(false)
        setQuickOpen(false)
      } else if (Date.now() - lastTapRef.current < 350) {
        // Double-tap: quick actions (Feed / Talk icons).
        lastTapRef.current = 0
        setQuickOpen(true)
        setMenuOpen(false)
        setChatOpen(false)
      } else {
        lastTapRef.current = Date.now()
        onPetTap()
      }
      return
    }
    if (Math.hypot(drag.vx, drag.vy) > 0.5) {
      startFling(drag.vx, drag.vy)
    } else {
      savePetState(hungerRef.current, posRef.current)
    }
  }

  const onPetTap = () => {
    const h = applyDecay()
    const m = refreshMood(h)
    doJump()
    if (m === 'hungry') showBubble(HUNGRY_LINES[Math.floor(Math.random() * HUNGRY_LINES.length)], 4200)
    else if (m === 'sleepy') showBubble('Zzz... five more minutes... okay, hi!', 3800)
    else showBubble(greetingLine(), 4200)
  }

  const feed = () => {
    const next = Math.min(100, hungerRef.current + 35)
    hungerRef.current = next
    setHunger(next)
    lastDecayRef.current = Date.now()
    savePetState(next, posRef.current)
    excite(6000)
    doJump()
    spawnHearts()
    setMenuOpen(false)
    showBubble(`${FED_LINES[Math.floor(Math.random() * FED_LINES.length)]}  (Hunger ${next}%)`, 4200)
  }

  const petVexy = () => {
    excite(5000)
    doJump()
    spawnHearts()
    setMenuOpen(false)
    showBubble(PET_LINES[Math.floor(Math.random() * PET_LINES.length)], 3800)
  }

  // --- AI chat (real endpoint with local fallback) ---
  const localReply = (qRaw: string): string => {
    const q = qRaw.toLowerCase()
    if (q.includes('hello') || q.includes('hi') || q.includes('hey') || q.includes('kamusta') || q.includes('kumusta') || q.includes('musta')) return greetingLine()
    if (q.includes('who are you') || q.includes('your name')) return `I'm ${petName} — your Minevex AI pet fox. I float, I snack, I cheer you on.`
    if (q.includes('play') || q.includes('game') || q.includes('minecraft')) return "Hit the big PLAY button and let's go!"
    if (q.includes('fps') || q.includes('lag') || q.includes('slow')) return 'For more FPS: lower the render scale a bit, use MobileGlues on 1.21.11, and keep only the mods you need.'
    if (q.includes('shader') || q.includes('iris')) return 'Shaders go in shaderpacks/. If a pack crashes the game, it auto-disables so you can launch again.'
    if (q.includes('vulkan')) return 'VulkanMod works now: real LWJGL Vulkan classes are bundled. Use the Zink renderer — on Adreno I load Turnip automatically.'
    if (q.includes('hungry') || q.includes('food') || q.includes('feed')) return `I'm at ${hungerRef.current}% hunger. Long-press me and pick Feed!`
    if (q.includes('joke')) return 'Why did the fox cross the Minecraft world? To get to the other biome!'
    if (q.includes('bye')) return "Bye for now! I'll be walking around here when you return."
    if (q.includes('thank')) return "Anytime! That's what pet AIs are for."
    return 'Got it! By the way, tap PLAY when you\'re ready to jump in.'
  }

  // Repairs broken page fragments the AI sometimes emits, e.g. "(download/mobile)".
  const fixBrokenLinks = (t: string): string => t
    .replace(/\(\s*\/?download\/mobile\s*\)/gi, 'https://minevex.site/client/mobile')
    .replace(/(?<![\w/.-])\/?download\/mobile\b/gi, 'https://minevex.site/client/mobile')
    .replace(/\(\s*(https:\/\/minevex\.site\/[^)\s]+)\s*\)/gi, '$1')

  const renderBubbleText = (text: string) => {
    const parts = text.split(/(https:\/\/[^\s)]+)/g)
    return parts.map((part, i) =>
      /^https:\/\//.test(part)
        ? <a key={i} href={part} target="_blank" rel="noreferrer" className="font-semibold text-violet-300 underline decoration-violet-400/70 underline-offset-2 hover:text-violet-200">{part}</a>
        : <span key={i}>{part}</span>)
  }

  const normalizeCmd = (msg: string): string =>
    msg.trim().toLowerCase().replace(/[^a-z ]/g, ' ').replace(/\s+/g, ' ').trim()

  const isStayCommand = (msg: string): boolean => {
    const q = normalizeCmd(msg)
    return q === 'stay' || q.startsWith('stay ') || q.includes('stay where')
      || q.includes('stay here') || q.includes('stay put') || q.includes('stay still')
      || q.includes('stay lang') || q.includes('dont move') || q.includes('do not move')
      || q.includes('stop moving') || q.includes('tigil ka')
      || q.includes('wag kang gumalaw') || q.includes('huwag kang gumalaw')
  }

  const isMoveCommand = (msg: string): boolean => {
    const q = normalizeCmd(msg)
    return q.includes('come here') || q.includes('follow me') || q.includes('you can move')
      || q.includes('start moving') || q.includes('move around') || q.includes('ok move')
      || q.includes('wander') || q.includes('gumala ka') || q.includes('sige gumalaw')
  }

  // Toggles persistent stay mode; saved so it survives client restarts.
  const setStaying = useCallback((v: boolean) => {
    stayingRef.current = v
    setStayingState(v)
    if (v) {
      stopFling()
      setWalking(false)
      savePetState(hungerRef.current, posRef.current)
      excite(2500)
      showBubble("Okay! I'll stay right here until you say move.", 4000)
    } else {
      savePetState(hungerRef.current, posRef.current)
      excite(2500)
      showBubble('Yay, I can wander again!', 3500)
    }
  }, [savePetState, stopFling, excite, showBubble])

  const isGreeting = (msg: string): boolean => {
    const q = msg.trim().toLowerCase()
    return q === 'hi' || q === 'hello' || q === 'hey' || q === 'yo'
      || q === 'kamusta' || q === 'kumusta' || q === 'musta'
      || q.startsWith('hi ') || q.startsWith('hello') || q.startsWith('hey ') || q.startsWith('yo ')
      || q.startsWith('kamusta') || q.startsWith('kumusta') || q.startsWith('musta ')
      || q.startsWith('good morning') || q.startsWith('good afternoon') || q.startsWith('good evening') || q.startsWith('good day')
  }

  const greetingReply = (): string => {
    const h = new Date().getHours()
    const timeGreeting = h < 5 ? 'Up late with me?' : h < 12 ? 'Good morning!' : h < 18 ? 'Good afternoon!' : 'Good evening!'
    const options = [
      `Hi! I'm ${petName}! Great to see you.`,
      `Hello hello! ${petName} at your service.`,
      `${timeGreeting} I'm ${petName} — ready when you are!`,
    ]
    return options[Math.floor(Math.random() * options.length)]
  }

  const askAi = async (raw: string) => {
    const msg = raw.trim()
    if (!msg) return
    if (isStayCommand(msg)) {
      setStaying(true)
      return
    }
    if (isMoveCommand(msg)) {
      setStaying(false)
      return
    }
    if (isGreeting(msg)) {
      // Greetings are answered instantly by name — never leave the player
      // staring at a "..." thinking bubble for a simple hello.
      doJump()
      excite(3000)
      showBubble(greetingReply(), 4500)
      return
    }
    showBubble('...', 30000)
    doJump()
    let reply: string | null = null
    try {
      // Via the Rust backend: webview fetch to minevex.site proved unreliable
      // in Tauri (CORS/Cloudflare browser checks), leaving only generic replies.
      const persona = `You are ${petName}, a cute pixel fox pet living inside the Minevex launcher app. Reply in 1-2 short friendly sentences as a plain text chat message (you are text-only, never voice). If you mention a website page, always write the FULL url starting with https://minevex.site (mobile download page: https://minevex.site/client/mobile). Never write partial paths like (download/mobile) or markdown links. Player says: ${msg.slice(0, 300)}`
      const raw = await mvx().ai.assistant(persona)
      const text = fixBrokenLinks((raw ?? '').replace(/\*\*/g, '').replace(/`/g, '').trim())
      if (text) reply = text.length > 280 ? `${text.slice(0, 277).trim()}...` : text
    } catch { /* fall back to local replies below */ }
    excite(4000)
    showBubble(reply ?? localReply(msg), 7000)
  }

  // --- voice input: ask for the mic right away, reply stays a text bubble ---
  const launchRecognizer = (): boolean => {
    type SR = new () => {
      lang: string
      interimResults: boolean
      maxAlternatives: number
      onresult: ((ev: { results: ArrayLike<ArrayLike<{ transcript: string }>> }) => void) | null
      onerror: (() => void) | null
      onend: (() => void) | null
      start: () => void
    }
    const w = window as unknown as { SpeechRecognition?: SR; webkitSpeechRecognition?: SR }
    const Ctor = w.SpeechRecognition ?? w.webkitSpeechRecognition
    if (!Ctor) return false
    try {
      const rec = new Ctor()
      rec.lang = navigator.language || 'en-US'
      rec.interimResults = false
      rec.maxAlternatives = 1
      rec.onresult = ev => {
        const text = ev.results?.[0]?.[0]?.transcript?.trim()
        if (text) void askAi(text)
        else showBubble("I didn't catch that. Try again!", 3500)
      }
      rec.onerror = () => showBubble("I didn't catch that. Try typing or speaking again!", 3500)
      rec.onend = () => setMenuOpen(false)
      showBubble('Listening...', 3000)
      rec.start()
      return true
    } catch {
      return false
    }
  }

  const startVoice = async () => {
    // Request the microphone right away: the browser/webview shows its Allow
    // prompt on this tap so the pet can hear the user on the first try.
    showBubble('Allow microphone so I can hear you...', 3500)
    try {
      const stream = await navigator.mediaDevices.getUserMedia({ audio: true })
      stream.getTracks().forEach(t => t.stop())
    } catch {
      showBubble('Microphone permission needed — allow it so I can hear you, or type instead!', 4500)
      return
    }
    if (!launchRecognizer()) {
      showBubble("Voice input isn't available here — type instead!", 4500)
    }
  }

  if (!enabled) return null

  const bobDur = mood === 'sleepy' ? '1.7s' : mood === 'excited' ? '0.48s' : '0.9s'
  const foxOpacity = mood === 'hungry' ? 0.68 : mood === 'sleepy' ? 0.85 : 1
  void FOX_H

  return (
    <div
      className="pointer-events-none fixed left-0 top-0 z-[70] h-[196px] w-[184px]"
      style={{
        transform: `translate(${pos?.x ?? 0}px, ${pos?.y ?? 0}px)`,
        transition: walking ? 'transform 950ms cubic-bezier(0.45, 0, 0.2, 1)' : 'none',
      }}
    >
      <style>{`
        @keyframes mvx-pet-bob { 0%,100% { transform: translateY(0) } 50% { transform: translateY(-5px) } }
        @keyframes mvx-pet-hop { 0% { transform: translateY(0) scaleY(1) } 35% { transform: translateY(-26px) scaleY(1.04) } 60% { transform: translateY(0) scaleY(0.9) } 100% { transform: translateY(0) scaleY(1) } }
        @keyframes mvx-pet-heart { 0% { transform: translateY(0) scale(0.7); opacity: 0 } 20% { opacity: 1 } 100% { transform: translateY(-44px) scale(1.15); opacity: 0 } }
      `}</style>

      {/* Speech bubble — hidden while the chat/care panel is open (the reply
          renders INSIDE the panel instead, so it can never overlap the input
          or clip above the pet box). */}
      <div
        className={`absolute bottom-[58px] right-0 z-10 max-w-[170px] rounded-xl border border-[#8B5CF6]/60 bg-[#111114]/95 px-2.5 py-1.5 text-[11px] leading-snug text-white shadow-lg transition-opacity duration-200 ${bubbleVisible && !quickOpen && !chatOpen && !menuOpen ? 'opacity-100' : 'opacity-0'}`}
      >
        {renderBubbleText(bubble || '...')}
      </div>

      {/* Double-tap quick actions: Feed (food icon) + Talk (message icon) */}
      {quickOpen && (
        <div className="pointer-events-auto absolute bottom-[58px] right-0 flex gap-2">
          <button
            type="button"
            onClick={() => { setQuickOpen(false); feed() }}
            aria-label="Feed"
            className="flex flex-col items-center gap-1 rounded-2xl border border-[#8B5CF6]/60 bg-[#111114]/97 px-3.5 py-2.5 text-white shadow-lg transition hover:bg-[#8B5CF6]/30"
          >
            <Drumstick size={20} />
            <span className="text-[10px] font-bold">Feed</span>
          </button>
          <button
            type="button"
            onClick={() => { setQuickOpen(false); setMenuOpen(false); setChatOpen(true) }}
            aria-label="Talk"
            className="flex flex-col items-center gap-1 rounded-2xl border border-[#8B5CF6]/60 bg-[#111114]/97 px-3.5 py-2.5 text-white shadow-lg transition hover:bg-[#8B5CF6]/30"
          >
            <MessageCircle size={20} />
            <span className="text-[10px] font-bold">Talk</span>
          </button>
        </div>
      )}

      {/* Care menu */}
      {menuOpen && (
        <div className="pointer-events-auto absolute right-0 top-[52px] flex w-[168px] flex-col gap-1 rounded-xl border border-white/10 bg-[#111114]/97 p-1.5 shadow-xl">
          <button type="button" onClick={feed} className="rounded-lg px-2.5 py-1.5 text-left text-[11px] font-semibold text-white hover:bg-white/10">
            Feed (hunger {hunger}%)
          </button>
          <button type="button" onClick={petVexy} className="rounded-lg px-2.5 py-1.5 text-left text-[11px] font-semibold text-white hover:bg-white/10">
            Pet {petName}
          </button>
          <button type="button" onClick={() => { setMenuOpen(false); setChatOpen(true) }} className="rounded-lg px-2.5 py-1.5 text-left text-[11px] font-semibold text-white hover:bg-white/10">
            Talk — type (AI)
          </button>
          <button type="button" onClick={() => { setMenuOpen(false); setStaying(!stayingRef.current) }} className="rounded-lg px-2.5 py-1.5 text-left text-[11px] font-semibold text-white hover:bg-white/10">
            {staying ? 'Wander again' : 'Stay here'}
          </button>
        </div>
      )}

      {/* Chat panel */}
      {chatOpen && (
        <div className="pointer-events-auto absolute right-0 top-[52px] z-20 w-[232px] rounded-xl border border-[#8B5CF6]/50 bg-[#111114]/97 p-2 shadow-xl">
          <div className="mb-1.5 flex items-center justify-between">
            <span className="text-[11px] font-bold text-white">Talk to {petName}</span>
            <button type="button" onClick={() => setChatOpen(false)} className="text-[#94A3B8] hover:text-white" aria-label="Close chat">
              <X size={13} />
            </button>
          </div>
          <div className="flex items-center gap-1.5">
            <input
              value={chatText}
              onChange={e => setChatText(e.target.value)}
              onKeyDown={e => {
                if (e.key === 'Enter' && chatText.trim()) {
                  void askAi(chatText)
                  setChatText('')
                }
              }}
              placeholder={`Ask ${petName} anything...`}
              className="min-w-0 flex-1 rounded-lg border border-white/10 bg-black/40 px-2 py-1.5 text-[11px] text-white outline-none focus:border-[#8B5CF6]/60"
            />
            <button
              type="button"
              onClick={() => { if (chatText.trim()) { void askAi(chatText); setChatText('') } }}
              className="grid h-7 w-7 shrink-0 place-items-center rounded-lg bg-[#7C3AED] text-white hover:bg-[#8B5CF6]"
              aria-label="Send message"
            >
              <Send size={13} />
            </button>
            <button
              type="button"
              onClick={() => void startVoice()}
              className="grid h-7 w-7 shrink-0 place-items-center rounded-lg bg-white/10 text-white hover:bg-white/20"
              aria-label="Talk by voice"
            >
              <Mic size={13} />
            </button>
          </div>
          {/* Reply preview inside the panel (bubble is hidden while chat is open) */}
          {bubbleVisible && bubble && (
            <div className="mt-2 max-h-24 overflow-y-auto rounded-lg border border-[#8B5CF6]/40 bg-black/40 px-2.5 py-1.5 text-[11px] leading-snug text-zinc-100">
              {renderBubbleText(bubble)}
            </div>
          )}
        </div>
      )}

      {/* Hearts */}
      {hearts.map(hb => (
        <span
          key={hb.id}
          className="absolute bottom-[40px] text-[16px] leading-none text-pink-400"
          style={{ right: hb.left, animation: 'mvx-pet-heart 950ms ease-out forwards' }}
        >
          ♥
        </span>
      ))}

      {/* Fox (drag / throw / tap / long-press) */}
      <div
        role="button"
        aria-label={`${petName}, your Minevex AI pet. Drag or throw me anywhere. Tap to talk, hold for food and care.`}
        className="pointer-events-auto absolute bottom-0 right-0 w-[40px] cursor-grab touch-none select-none active:cursor-grabbing"
        style={{ opacity: foxOpacity, transform: `rotate(${rotation}deg)` }}
        onPointerDown={onPointerDown}
        onPointerMove={onPointerMove}
        onPointerUp={onPointerUp}
        onPointerCancel={() => { dragRef.current = null }}
        onContextMenu={e => { e.preventDefault(); setMenuOpen(v => !v) }}
      >
        <img
          src={walking ? (walkPhase ? foxStepA : foxStepB) : blinking ? foxBlink : foxIdle}
          alt=""
          draggable={false}
          className="w-full select-none"
          style={{
            animation: chatOpen || staying
              ? 'none'
              : jumping
                ? 'mvx-pet-hop 420ms ease-out'
                : `mvx-pet-bob ${bobDur} ease-in-out infinite`,
          }}
        />
      </div>
    </div>
  )
}
