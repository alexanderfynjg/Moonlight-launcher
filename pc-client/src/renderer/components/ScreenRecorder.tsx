import { useCallback, useEffect, useRef, useState } from 'react'
import { FolderOpen, Keyboard, Mic, MicOff, Pause, Play, Settings2, Square, Video, Volume2, X } from 'lucide-react'
import { mvx } from '../services/client'

export interface RecorderSettings {
  resolution: 'native' | '1080p' | '720p'
  fps: 30 | 60
  quality: 'high' | 'medium' | 'low'
  recordSystemAudio: boolean
  recordMic: boolean
  micDeviceId: string
  micGain: number
  showFloatingHud: boolean
  toggleHotkey: string
  pauseHotkey: string
}

const STORAGE_KEY = 'mvx_recorder_settings_v1'

const DEFAULT_SETTINGS: RecorderSettings = {
  resolution: '1080p',
  fps: 60,
  quality: 'high',
  recordSystemAudio: true,
  recordMic: true,
  micDeviceId: '',
  micGain: 100,
  showFloatingHud: true,
  toggleHotkey: 'F9',
  pauseHotkey: 'F10',
}

function loadSettings(): RecorderSettings {
  try {
    const raw = localStorage.getItem(STORAGE_KEY)
    if (!raw) return DEFAULT_SETTINGS
    return { ...DEFAULT_SETTINGS, ...JSON.parse(raw) }
  } catch {
    return DEFAULT_SETTINGS
  }
}

function formatTimer(sec: number): string {
  const h = Math.floor(sec / 3600)
  const m = Math.floor((sec % 3600) / 60)
  const s = sec % 60
  const pad = (n: number) => String(n).padStart(2, '0')
  return h > 0 ? `${h}:${pad(m)}:${pad(s)}` : `${pad(m)}:${pad(s)}`
}

function pickBestMime(): { mimeType: string; ext: string } {
  const candidates = [
    { mimeType: 'video/mp4;codecs=avc1.42E01E,mp4a.40.2', ext: 'mp4' },
    { mimeType: 'video/mp4', ext: 'mp4' },
    { mimeType: 'video/webm;codecs=vp9,opus', ext: 'webm' },
    { mimeType: 'video/webm;codecs=vp8,opus', ext: 'webm' },
    { mimeType: 'video/webm', ext: 'webm' },
  ]
  for (const c of candidates) {
    if (typeof MediaRecorder !== 'undefined' && MediaRecorder.isTypeSupported(c.mimeType)) {
      return c
    }
  }
  return { mimeType: '', ext: 'webm' }
}

function bitrateForQuality(q: RecorderSettings['quality']): number {
  if (q === 'high') return 8_000_000
  if (q === 'medium') return 4_500_000
  return 2_200_000
}

function formatKeyEvent(e: KeyboardEvent): string | null {
  const k = e.key
  if (['Control', 'Shift', 'Alt', 'Meta'].includes(k)) return null
  const mods: string[] = []
  if (e.ctrlKey) mods.push('Ctrl')
  if (e.shiftKey) mods.push('Shift')
  if (e.altKey) mods.push('Alt')
  let main = k.length === 1 ? k.toUpperCase() : k
  if (/^F([1-9]|1[0-2])$/i.test(main)) main = main.toUpperCase()
  else if (main === ' ') return null
  return mods.length ? `${mods.join('+')}+${main}` : main
}

// ============================================================================
// TOP-BAR RECORDER ICON + RIGHT-CLICK SCROLLABLE SETTINGS + GLOBAL HOTKEY ENGINE
// ============================================================================

export function ScreenRecorderController({
  notify,
}: {
  notify?: (kind: 'success' | 'error' | 'info', title: string, detail?: string) => void
}) {
  const [settings, setSettings] = useState<RecorderSettings>(loadSettings)
  const [settingsOpen, setSettingsOpen] = useState(false)
  const [recording, setRecording] = useState(false)
  const [paused, setPaused] = useState(false)
  const [elapsedSec, setElapsedSec] = useState(0)
  const [videosDir, setVideosDir] = useState('')
  const [mics, setMics] = useState<MediaDeviceInfo[]>([])
  const [rebinding, setRebinding] = useState<'toggleHotkey' | 'pauseHotkey' | null>(null)

  const popRef = useRef<HTMLDivElement>(null)
  const recorderRef = useRef<MediaRecorder | null>(null)
  const streamsRef = useRef<MediaStream[]>([])
  const audioCtxRef = useRef<AudioContext | null>(null)
  const sessionIdRef = useRef<string | null>(null)
  const writeQueueRef = useRef<Promise<unknown>>(Promise.resolve())
  const stateRef = useRef({ recording: false, paused: false })

  useEffect(() => {
    stateRef.current = { recording, paused }
  }, [recording, paused])

  const updateSettings = (patch: Partial<RecorderSettings>) => {
    setSettings(prev => {
      const next = { ...prev, ...patch }
      try { localStorage.setItem(STORAGE_KEY, JSON.stringify(next)) } catch {}
      return next
    })
  }

  // Sync videos dir & global Rust hotkeys
  useEffect(() => {
    void mvx().recorder.getVideosDir().then(setVideosDir).catch(() => {})
  }, [])

  useEffect(() => {
    void mvx().recorder.setHotkeys(settings.toggleHotkey, settings.pauseHotkey).catch(() => {})
  }, [settings.toggleHotkey, settings.pauseHotkey])

  // Load microphones when settings open
  useEffect(() => {
    if (!settingsOpen || !navigator.mediaDevices?.enumerateDevices) return
    void navigator.mediaDevices.enumerateDevices().then(devs => {
      setMics(devs.filter(d => d.kind === 'audioinput'))
    }).catch(() => {})
  }, [settingsOpen])

  // Close settings popover on outside click
  useEffect(() => {
    const onDown = (e: MouseEvent) => {
      if (popRef.current && !popRef.current.contains(e.target as Node)) {
        setSettingsOpen(false)
        setRebinding(null)
      }
    }
    window.addEventListener('mousedown', onDown)
    return () => window.removeEventListener('mousedown', onDown)
  }, [])

  // Keybind capture mode
  useEffect(() => {
    if (!rebinding) return
    const onKey = (e: KeyboardEvent) => {
      e.preventDefault()
      e.stopPropagation()
      if (e.key === 'Escape') {
        setRebinding(null)
        return
      }
      const combo = formatKeyEvent(e)
      if (combo) {
        updateSettings({ [rebinding]: combo } as Partial<RecorderSettings>)
        setRebinding(null)
      }
    }
    window.addEventListener('keydown', onKey, true)
    return () => window.removeEventListener('keydown', onKey, true)
  }, [rebinding])

  // Timer + sync state to floating HUD window
  useEffect(() => {
    if (!recording) return
    void mvx().recorder.hudSync(true, paused, elapsedSec, settings.recordMic).catch(() => {})
    if (paused) return
    const t = window.setInterval(() => {
      setElapsedSec(prev => {
        const next = prev + 1
        void mvx().recorder.hudSync(true, false, next, settings.recordMic).catch(() => {})
        return next
      })
    }, 1000)
    return () => window.clearInterval(t)
  }, [recording, paused, settings.recordMic])

  const cleanupStreams = useCallback(() => {
    for (const s of streamsRef.current) {
      s.getTracks().forEach(t => { try { t.stop() } catch {} })
    }
    streamsRef.current = []
    if (audioCtxRef.current) {
      void audioCtxRef.current.close().catch(() => {})
      audioCtxRef.current = null
    }
  }, [])

  const stopRecording = useCallback(async () => {
    const rec = recorderRef.current
    if (!rec) return
    recorderRef.current = null
    try {
      if (rec.state !== 'inactive') {
        rec.stop()
      }
    } catch {
      cleanupStreams()
      setRecording(false)
      setPaused(false)
      void mvx().recorder.setFloatingHud(false).catch(() => {})
    }
  }, [cleanupStreams])

  const togglePause = useCallback(() => {
    const rec = recorderRef.current
    if (!rec) return
    try {
      if (rec.state === 'recording') {
        rec.pause()
        setPaused(true)
        void mvx().recorder.hudSync(true, true, elapsedSec, settings.recordMic).catch(() => {})
      } else if (rec.state === 'paused') {
        rec.resume()
        setPaused(false)
        void mvx().recorder.hudSync(true, false, elapsedSec, settings.recordMic).catch(() => {})
      }
    } catch (err) {
      // Some WebView2 builds throw on pause/resume; keep the recording state
      // untouched instead of desyncing the UI from the actual recorder.
      notify?.('error', 'Pause Unavailable', err instanceof Error ? err.message : String(err))
    }
  }, [elapsedSec, settings.recordMic, notify])

  const startRecording = useCallback(async () => {
    if (stateRef.current.recording) return
    try {
      const videoConstraints: MediaTrackConstraints = {
        frameRate: { ideal: settings.fps, max: settings.fps },
      }
      if (settings.resolution === '1080p') {
        videoConstraints.width = { ideal: 1920 }
        videoConstraints.height = { ideal: 1080 }
      } else if (settings.resolution === '720p') {
        videoConstraints.width = { ideal: 1280 }
        videoConstraints.height = { ideal: 720 }
      }

      const displayStream = await navigator.mediaDevices.getDisplayMedia({
        video: videoConstraints,
        audio: settings.recordSystemAudio,
      })
      streamsRef.current.push(displayStream)

      let micStream: MediaStream | null = null
      if (settings.recordMic) {
        try {
          micStream = await navigator.mediaDevices.getUserMedia({
            audio: settings.micDeviceId
              ? { deviceId: { exact: settings.micDeviceId }, echoCancellation: true, noiseSuppression: true }
              : { echoCancellation: true, noiseSuppression: true },
          })
          streamsRef.current.push(micStream)
        } catch {
          notify?.('info', 'Microphone Unavailable', 'Recording screen without microphone.')
        }
      }

      // Mix screen/game audio + microphone cleanly via AudioContext so BOTH record simultaneously
      const finalTracks: MediaStreamTrack[] = [...displayStream.getVideoTracks()]
      const hasSysAudio = displayStream.getAudioTracks().length > 0
      const hasMicAudio = Boolean(micStream && micStream.getAudioTracks().length > 0)

      if (hasSysAudio && hasMicAudio && micStream) {
        const ctx = new AudioContext()
        audioCtxRef.current = ctx
        const dest = ctx.createMediaStreamDestination()
        const sysSrc = ctx.createMediaStreamSource(new MediaStream(displayStream.getAudioTracks()))
        sysSrc.connect(dest)
        const micSrc = ctx.createMediaStreamSource(micStream)
        const gain = ctx.createGain()
        gain.gain.value = Math.max(0.1, Math.min(2.0, settings.micGain / 100))
        micSrc.connect(gain)
        gain.connect(dest)
        finalTracks.push(...dest.stream.getAudioTracks())
      } else if (hasMicAudio && micStream) {
        finalTracks.push(...micStream.getAudioTracks())
      } else if (hasSysAudio) {
        finalTracks.push(...displayStream.getAudioTracks())
      }

      const combined = new MediaStream(finalTracks)
      const { mimeType, ext } = pickBestMime()
      const started = await mvx().recorder.startFile(ext)
      sessionIdRef.current = started.id
      writeQueueRef.current = Promise.resolve()

      const rec = new MediaRecorder(combined, {
        ...(mimeType ? { mimeType } : {}),
        videoBitsPerSecond: bitrateForQuality(settings.quality),
      })
      recorderRef.current = rec

      rec.ondataavailable = ev => {
        if (!ev.data || ev.data.size === 0) return
        const sid = sessionIdRef.current
        if (!sid) return
        // Keep the chain alive even if one IPC write fails: a rejected link
        // used to silently drop every later chunk and block finishFile, which
        // left the Rust BufWriter unflushed (truncated, unplayable file).
        writeQueueRef.current = writeQueueRef.current
          .then(async () => {
            const buf = await ev.data.arrayBuffer()
            await mvx().recorder.writeChunk(sid, Array.from(new Uint8Array(buf)))
          })
          .catch(err => {
            console.error('[recorder] chunk write failed', err)
          })
      }

      rec.onstop = () => {
        const sid = sessionIdRef.current
        sessionIdRef.current = null
        cleanupStreams()
        setRecording(false)
        setPaused(false)
        setElapsedSec(0)
        void mvx().recorder.setFloatingHud(false).catch(() => {})
        if (sid) {
          // Drain until the write queue is stable BEFORE finishing: the final
          // dataavailable (which carries the MP4 moov tail) can land after
          // onstop in some WebView2 builds. Finishing on a captured promise
          // truncated that tail and produced unplayable files.
          void (async () => {
            let last: Promise<unknown>
            do {
              last = writeQueueRef.current
              await last.catch(() => {})
            } while (last !== writeQueueRef.current)
            try {
              const res = await mvx().recorder.finishFile(sid)
              notify?.(
                'success',
                'Recording Saved to Videos',
                `Saved automatically in ${res.folder} (ready in Photos & Videos).`,
              )
            } catch (err) {
              notify?.('error', 'Save Recording Failed', err instanceof Error ? err.message : String(err))
            }
          })()
        }
      }

      // Auto-stop if user clicks Windows "Stop sharing" banner
      const vTrack = displayStream.getVideoTracks()[0]
      if (vTrack) {
        vTrack.onended = () => {
          void stopRecording()
        }
      }

      rec.start(1000)
      setElapsedSec(0)
      setPaused(false)
      setRecording(true)
      setSettingsOpen(false)
      if (settings.showFloatingHud) {
        void mvx().recorder.setFloatingHud(true).then(() => {
          void mvx().recorder.hudSync(true, false, 0, settings.recordMic)
        }).catch(() => {})
      }
      notify?.(
        'info',
        'Screen Recording Started',
        `Press ${settings.toggleHotkey} to stop or ${settings.pauseHotkey} to pause. Auto-saves to Videos.`,
      )
    } catch (err) {
      cleanupStreams()
      const msg = err instanceof Error ? err.message : String(err)
      if (!/cancel|denied|NotAllowedError/i.test(msg)) {
        notify?.('error', 'Screen Recorder Error', msg)
      }
    }
  }, [settings, cleanupStreams, stopRecording, notify])

  const toggleRecording = useCallback(() => {
    if (stateRef.current.recording) {
      void stopRecording()
    } else {
      void startRecording()
    }
  }, [startRecording, stopRecording])

  // Listen to global Rust hotkeys, floating HUD button clicks, and Mods-page quick triggers
  useEffect(() => {
    const unsubHk = mvx().recorder.onHotkey(ev => {
      if (ev.action === 'toggle') toggleRecording()
      else if (ev.action === 'pause' && stateRef.current.recording) togglePause()
    })
    const unsubHud = mvx().recorder.onHudAction(ev => {
      if (ev.action === 'stop') void stopRecording()
      else if (ev.action === 'pause') togglePause()
    })
    const onCustom = (e: Event) => {
      const detail = (e as CustomEvent<{ action?: string }>).detail
      if (detail?.action === 'toggle') toggleRecording()
      else if (detail?.action === 'settings') setSettingsOpen(true)
    }
    window.addEventListener('mvx:recorder', onCustom)
    return () => {
      unsubHk()
      unsubHud()
      window.removeEventListener('mvx:recorder', onCustom)
    }
  }, [toggleRecording, togglePause, stopRecording])

  return (
    <div ref={popRef} className="relative flex items-center gap-1">
      {/* Main Top-Bar Recorder Icon (Left-click: Start/Stop, Right-click: Scrollable Settings) */}
      <button
        type="button"
        onClick={toggleRecording}
        onContextMenu={e => {
          e.preventDefault()
          setSettingsOpen(v => !v)
        }}
        title={
          recording
            ? `Recording (${formatTimer(elapsedSec)}) — Left-click to Stop · Right-click for Settings`
            : `Built-in Screen Recorder — Left-click to Record (${settings.toggleHotkey}) · Right-click for Settings`
        }
        className={`flex h-7 items-center gap-1.5 rounded-lg border px-2 text-[11px] font-semibold transition active:scale-95 ${
          recording
            ? paused
              ? 'border-amber-400/60 bg-amber-500/20 text-amber-200'
              : 'border-rose-500/70 bg-rose-500/20 text-rose-200 shadow-[0_0_12px_rgba(244,63,94,0.3)]'
            : 'border-white/[0.08] bg-[#141417]/85 text-[#94A3B8] hover:border-[#8B5CF6]/60 hover:text-white'
        }`}
      >
        {recording ? (
          <>
            <span className={`h-2 w-2 rounded-full ${paused ? 'bg-amber-400' : 'animate-pulse bg-rose-500'}`} />
            <span className="font-mono text-[10.5px] tabular-nums">{formatTimer(elapsedSec)}</span>
          </>
        ) : (
          <>
            <Video size={13} className="text-[#C4B5FD]" />
            <span>REC</span>
          </>
        )}
      </button>

      {/* Quick inline Pause & Stop buttons when recording */}
      {recording && (
        <>
          <button
            type="button"
            onClick={togglePause}
            title={paused ? `Resume (${settings.pauseHotkey})` : `Pause (${settings.pauseHotkey})`}
            className="grid h-7 w-7 place-items-center rounded-lg border border-amber-500/40 bg-amber-500/15 text-amber-300 transition hover:bg-amber-500/25"
          >
            {paused ? <Play size={11} fill="currentColor" /> : <Pause size={11} fill="currentColor" />}
          </button>
          <button
            type="button"
            onClick={() => void stopRecording()}
            title={`Stop & Save to Videos (${settings.toggleHotkey})`}
            className="grid h-7 w-7 place-items-center rounded-lg border border-rose-500/50 bg-rose-600 text-white transition hover:bg-rose-500"
          >
            <Square size={10} fill="currentColor" />
          </button>
        </>
      )}

      {/* Right-Click Scrollable Recorder Settings Popover */}
      {settingsOpen && (
        <div className="animate-pop absolute right-0 top-full z-[120] mt-2 w-80 overflow-hidden rounded-xl border border-[#27272A] bg-[#141417] shadow-2xl">
          <div className="flex items-center justify-between border-b border-white/[0.07] bg-[#18181B] px-3.5 py-2.5">
            <div className="flex items-center gap-2">
              <Settings2 size={14} className="text-[#A78BFA]" />
              <span className="text-xs font-bold text-white">Screen Recorder Settings</span>
            </div>
            <button
              type="button"
              onClick={() => { setSettingsOpen(false); setRebinding(null) }}
              className="rounded p-1 text-[#94A3B8] hover:bg-white/10 hover:text-white"
            >
              <X size={13} />
            </button>
          </div>

          {/* Scrollable Settings Body */}
          <div className="max-h-[380px] space-y-3.5 overflow-y-auto p-3.5 text-xs">
            {/* Resolution & FPS */}
            <div className="grid grid-cols-2 gap-2.5">
              <label className="space-y-1">
                <span className="text-[10.5px] font-semibold text-[#94A3B8]">Resolution</span>
                <select
                  value={settings.resolution}
                  onChange={e => updateSettings({ resolution: e.target.value as RecorderSettings['resolution'] })}
                  className="mvx-input w-full py-1.5 text-xs"
                >
                  <option value="native">Native Screen</option>
                  <option value="1080p">1080p (Full HD)</option>
                  <option value="720p">720p (Low Lag)</option>
                </select>
              </label>
              <label className="space-y-1">
                <span className="text-[10.5px] font-semibold text-[#94A3B8]">Frame Rate</span>
                <select
                  value={settings.fps}
                  onChange={e => updateSettings({ fps: Number(e.target.value) as 30 | 60 })}
                  className="mvx-input w-full py-1.5 text-xs"
                >
                  <option value={60}>60 FPS</option>
                  <option value={30}>30 FPS</option>
                </select>
              </label>
            </div>

            {/* Quality */}
            <div className="space-y-1">
              <span className="text-[10.5px] font-semibold text-[#94A3B8]">Video Quality</span>
              <div className="grid grid-cols-3 gap-1.5">
                {(['low', 'medium', 'high'] as const).map(q => (
                  <button
                    key={q}
                    type="button"
                    onClick={() => updateSettings({ quality: q })}
                    className={`rounded-lg border py-1.5 text-[11px] font-semibold capitalize transition ${
                      settings.quality === q
                        ? 'border-[#8B5CF6] bg-[#8B5CF6]/20 text-white'
                        : 'border-white/[0.08] bg-white/[0.02] text-[#94A3B8] hover:text-white'
                    }`}
                  >
                    {q}
                  </button>
                ))}
              </div>
            </div>

            {/* Audio Toggles (Screen + Mic simultaneously) */}
            <div className="space-y-2 rounded-lg border border-white/[0.07] bg-[#0E0E11] p-2.5">
              <label className="flex cursor-pointer items-center justify-between gap-2">
                <span className="flex items-center gap-2 text-[11.5px] text-[#E2E8F0]">
                  <Volume2 size={13} className="text-[#38BDF8]" />
                  Record Screen / Game Audio
                </span>
                <input
                  type="checkbox"
                  checked={settings.recordSystemAudio}
                  onChange={e => updateSettings({ recordSystemAudio: e.target.checked })}
                  className="accent-[#8B5CF6]"
                />
              </label>

              <label className="flex cursor-pointer items-center justify-between gap-2">
                <span className="flex items-center gap-2 text-[11.5px] text-[#E2E8F0]">
                  {settings.recordMic ? <Mic size={13} className="text-[#34D399]" /> : <MicOff size={13} className="text-[#94A3B8]" />}
                  Record Microphone (Simultaneous)
                </span>
                <input
                  type="checkbox"
                  checked={settings.recordMic}
                  onChange={e => updateSettings({ recordMic: e.target.checked })}
                  className="accent-[#8B5CF6]"
                />
              </label>

              {settings.recordMic && (
                <div className="space-y-2 border-t border-white/[0.06] pt-2">
                  <select
                    value={settings.micDeviceId}
                    onChange={e => updateSettings({ micDeviceId: e.target.value })}
                    className="mvx-input w-full py-1 text-[11px]"
                  >
                    <option value="">Default Microphone</option>
                    {mics.map((m, idx) => (
                      <option key={m.deviceId || idx} value={m.deviceId}>
                        {m.label || `Microphone ${idx + 1}`}
                      </option>
                    ))}
                  </select>
                  <div className="flex items-center justify-between text-[10.5px] text-[#94A3B8]">
                    <span>Mic Volume</span>
                    <span className="font-mono text-[#E2E8F0]">{settings.micGain}%</span>
                  </div>
                  <input
                    type="range"
                    min={20}
                    max={180}
                    value={settings.micGain}
                    onChange={e => updateSettings({ micGain: Number(e.target.value) })}
                    className="w-full accent-[#8B5CF6]"
                  />
                </div>
              )}
            </div>

            {/* Floating Overlay Toggle */}
            <label className="flex cursor-pointer items-center justify-between rounded-lg border border-white/[0.07] bg-[#0E0E11] px-2.5 py-2">
              <span className="text-[11.5px] text-[#E2E8F0]">Floating Pause &amp; Stop Pop-up</span>
              <input
                type="checkbox"
                checked={settings.showFloatingHud}
                onChange={e => updateSettings({ showFloatingHud: e.target.checked })}
                className="accent-[#8B5CF6]"
              />
            </label>

            {/* Keybinds */}
            <div className="space-y-2 rounded-lg border border-white/[0.07] bg-[#0E0E11] p-2.5">
              <div className="flex items-center gap-1.5 text-[10.5px] font-semibold text-[#94A3B8]">
                <Keyboard size={12} className="text-[#C4B5FD]" />
                Global Keybinds (works in-game)
              </div>
              <div className="flex items-center justify-between gap-2">
                <span className="text-[11px] text-[#CBD5E1]">Start / Stop Record</span>
                <button
                  type="button"
                  onClick={() => setRebinding(rebinding === 'toggleHotkey' ? null : 'toggleHotkey')}
                  className={`rounded border px-2.5 py-1 font-mono text-[11px] font-semibold ${
                    rebinding === 'toggleHotkey'
                      ? 'border-[#38BDF8] bg-[#38BDF8]/20 text-[#38BDF8]'
                      : 'border-white/15 bg-[#18181B] text-white hover:border-[#8B5CF6]'
                  }`}
                >
                  {rebinding === 'toggleHotkey' ? 'Press key...' : settings.toggleHotkey}
                </button>
              </div>
              <div className="flex items-center justify-between gap-2">
                <span className="text-[11px] text-[#CBD5E1]">Pause / Resume</span>
                <button
                  type="button"
                  onClick={() => setRebinding(rebinding === 'pauseHotkey' ? null : 'pauseHotkey')}
                  className={`rounded border px-2.5 py-1 font-mono text-[11px] font-semibold ${
                    rebinding === 'pauseHotkey'
                      ? 'border-[#38BDF8] bg-[#38BDF8]/20 text-[#38BDF8]'
                      : 'border-white/15 bg-[#18181B] text-white hover:border-[#8B5CF6]'
                  }`}
                >
                  {rebinding === 'pauseHotkey' ? 'Press key...' : settings.pauseHotkey}
                </button>
              </div>
            </div>

            {/* Auto-Save Videos Folder */}
            <div className="space-y-1.5 rounded-lg border border-white/[0.07] bg-[#0E0E11] p-2.5">
              <span className="text-[10.5px] font-semibold text-[#94A3B8]">Auto-Save Video Folder (Photos &amp; Videos)</span>
              <p className="truncate font-mono text-[10px] text-[#CBD5E1]" title={videosDir}>
                {videosDir || 'Videos\\Minevex Recordings'}
              </p>
              <button
                type="button"
                onClick={() => void mvx().recorder.openVideosDir()}
                className="mvx-btn-ghost w-full justify-center py-1.5 text-[11px]"
              >
                <FolderOpen size={12} /> Open Recordings Folder
              </button>
            </div>
          </div>

          <div className="border-t border-white/[0.07] bg-[#18181B] px-3.5 py-2 text-[10px] text-[#94A3B8]">
            Tip: Left-click <strong className="text-white">REC</strong> to start/stop · Right-click to open settings.
          </div>
        </div>
      )}
    </div>
  )
}

// ============================================================================
// ALWAYS-ON-TOP FLOATING PAUSE & STOP POP-UP WINDOW
// ============================================================================

export function RecorderFloatingHud() {
  const [paused, setPaused] = useState(false)
  const [elapsedSec, setElapsedSec] = useState(0)
  const [micOn, setMicOn] = useState(true)

  useEffect(() => {
    const unsub = mvx().recorder.onHudState(ev => {
      setPaused(ev.paused)
      setElapsedSec(ev.elapsedSec)
      setMicOn(ev.micOn)
    })
    return () => unsub()
  }, [])

  return (
    <div
      data-tauri-drag-region
      className="flex h-screen w-screen select-none items-center justify-between gap-2 rounded-xl border border-[#8B5CF6]/50 bg-[#0E0E11]/95 px-3 text-white shadow-2xl"
    >
      <div data-tauri-drag-region className="flex items-center gap-2">
        <span className={`h-2.5 w-2.5 rounded-full ${paused ? 'bg-amber-400' : 'animate-pulse bg-rose-500 shadow-[0_0_8px_#f43f5e]'}`} />
        <span data-tauri-drag-region className="font-mono text-xs font-bold tabular-nums">
          {formatTimer(elapsedSec)}
        </span>
        {micOn ? <Mic size={12} className="text-[#34D399]" /> : <MicOff size={12} className="text-[#64748B]" />}
      </div>

      <div className="flex items-center gap-1.5">
        <button
          type="button"
          onClick={() => void mvx().recorder.hudAction('pause')}
          title={paused ? 'Resume recording' : 'Pause recording'}
          className="flex h-7 items-center gap-1 rounded-lg border border-amber-400/40 bg-amber-500/20 px-2.5 text-[11px] font-semibold text-amber-200 transition hover:bg-amber-500/30"
        >
          {paused ? <Play size={11} fill="currentColor" /> : <Pause size={11} fill="currentColor" />}
          {paused ? 'Resume' : 'Pause'}
        </button>
        <button
          type="button"
          onClick={() => void mvx().recorder.hudAction('stop')}
          title="Stop recording & save to Videos"
          className="flex h-7 items-center gap-1 rounded-lg bg-rose-600 px-2.5 text-[11px] font-semibold text-white transition hover:bg-rose-500"
        >
          <Square size={10} fill="currentColor" />
          Stop
        </button>
      </div>
    </div>
  )
}
