import { useRef, useState } from 'react'
import { Check, Search, Upload } from 'lucide-react'
import type { AccountRecord, ProfileRecord } from '../../shared/types'
import { cleanupStagedFile, mvx, notifySkinUpdated, stageBrowserFile, STEVE_FALLBACK_SVG } from '../services/client'
import SkinViewer3D, { normalizeSkinPreviewDataUrl } from '../components/SkinViewer3D'
import minevexHeroBg from '../assets/minevex-hero-bg.jpg'

const STORAGE_KEY = 'minevex_custom_skins_v1'
const SKIN_NAME_KEY = 'minevex_custom_skin_names_v1'

interface BrowseSkinItem {
  name: string
  mcUser: string
}

const CURATED_SKINS: BrowseSkinItem[] = [
  { name: 'ClownPierce', mcUser: 'ClownPierce' },
  { name: 'Marlowww', mcUser: 'Marlowww' },
  { name: 'Wemmbu', mcUser: 'Wemmbu' },
  { name: 'FlameFrags', mcUser: 'FlameFrags' },
  { name: 'ItzRealMe', mcUser: 'ItzRealMe' },
  { name: 'Technoblade', mcUser: 'Technoblade' },
  { name: 'Dream', mcUser: 'Dream' },
  { name: 'Fruitberries', mcUser: 'fruitberries' },
  { name: 'Minemanner', mcUser: 'Minemanner' },
  { name: 'Calvin', mcUser: 'Calvin' },
  { name: 'TapL', mcUser: 'TapL' },
  { name: 'Purpled', mcUser: 'Purpled' },
  { name: 'Sapnap', mcUser: 'Sapnap' },
  { name: 'Punz', mcUser: 'Punz' },
  { name: 'Notch', mcUser: 'Notch' },
  { name: 'Steve', mcUser: 'MHF_Steve' },
  { name: 'GeorgeNotFound', mcUser: 'GeorgeNotFound' },
  { name: 'TommyInnit', mcUser: 'TommyInnit' },
  { name: 'MumboJumbo', mcUser: 'MumboJumbo' },
  { name: 'Grian', mcUser: 'Grian' },
  { name: 'Docm77', mcUser: 'Docm77' },
  { name: 'EthosLab', mcUser: 'EthosLab' },
  { name: 'SmallishBeans', mcUser: 'SmallishBeans' },
  { name: 'LDShadowLady', mcUser: 'LDShadowLady' },
  { name: 'CaptainSparklez', mcUser: 'CaptainSparklez' },
  { name: 'Rendog', mcUser: 'Rendog' },
  { name: 'ImpulseSV', mcUser: 'ImpulseSV' },
  { name: 'GoodTimesWithScar', mcUser: 'GoodTimesWithScar' },
  { name: 'Xisumavoid', mcUser: 'Xisumavoid' },
  { name: 'Skizzleman', mcUser: 'Skizzleman' },
  { name: 'iJevin', mcUser: 'iJevin' },
  { name: 'ZedaphPlays', mcUser: 'ZedaphPlays' },
]

function loadJsonMap(key: string): Record<string, string> {
  try {
    return JSON.parse(localStorage.getItem(key) || '{}')
  } catch {
    return {}
  }
}

export default function SkinsPage({
  activeAccount,
  activeProfile,
  paused = false,
  notify,
}: {
  activeAccount: AccountRecord | null
  activeProfile: ProfileRecord | null
  paused?: boolean
  notify: (kind: 'success' | 'error' | 'info', title: string, detail?: string) => void
}) {
  const accountKey = (activeAccount?.username || 'Steve').toLowerCase()
  const [appliedSkinName, setAppliedSkinName] = useState<string>(
    () => loadJsonMap(SKIN_NAME_KEY)[accountKey] || activeAccount?.username || 'Steve',
  )
  const [previewUser, setPreviewUser] = useState<string>(
    () => loadJsonMap(SKIN_NAME_KEY)[accountKey] || activeAccount?.username || 'Steve',
  )
  const [previewDataUrl, setPreviewDataUrl] = useState<string | null>(
    () => loadJsonMap(STORAGE_KEY)[accountKey] || null,
  )
  const [search, setSearch] = useState('')
  const [applying, setApplying] = useState(false)
  const fileRef = useRef<HTMLInputElement>(null)

  const filtered = CURATED_SKINS.filter(item => {
    const q = search.trim().toLowerCase()
    if (q && !item.name.toLowerCase().includes(q) && !item.mcUser.toLowerCase().includes(q)) return false
    return true
  })

  const handleApplyUsername = async (mcUser: string) => {
    const clean = mcUser.trim().replace(/[^a-zA-Z0-9_]/g, '').slice(0, 16)
    if (!clean) return
    setApplying(true)
    try {
      const names = loadJsonMap(SKIN_NAME_KEY)
      names[accountKey] = clean
      localStorage.setItem(SKIN_NAME_KEY, JSON.stringify(names))

      const skins = loadJsonMap(STORAGE_KEY)
      if (skins[accountKey]) {
        delete skins[accountKey]
        localStorage.setItem(STORAGE_KEY, JSON.stringify(skins))
      }

      setPreviewDataUrl(null)
      setPreviewUser(clean)
      setAppliedSkinName(clean)

      if (activeProfile) {
        await mvx().profiles.saveSkin(activeProfile.id, clean)
      }
      notifySkinUpdated()
      notify('success', 'Skin Applied', `Now wearing ${clean}'s skin.`)
    } catch (e) {
      notify('error', 'Could not apply skin', e instanceof Error ? e.message : String(e))
    } finally {
      setApplying(false)
    }
  }

  const handleUploadPng = async (e: React.ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0]
    e.currentTarget.value = ''
    if (!file) return
    if (!activeProfile) {
      notify('error', 'Select a profile first', 'A custom PNG skin needs an active profile.')
      return
    }
    if (file.size > 2 * 1024 * 1024) {
      notify('error', 'Skin PNG too large', 'Choose a Minecraft skin PNG under 2 MB.')
      return
    }
    setApplying(true)
    let stagedPath: string | null = null
    try {
      const dataUrl = await normalizeSkinPreviewDataUrl(file)
      stagedPath = await stageBrowserFile(file)
      await mvx().profiles.saveSkin(activeProfile.id, '', stagedPath)
      const skins = loadJsonMap(STORAGE_KEY)
      skins[accountKey] = dataUrl
      localStorage.setItem(STORAGE_KEY, JSON.stringify(skins))
      setPreviewDataUrl(dataUrl)
      setAppliedSkinName(file.name.replace(/\.png$/i, ''))
      notifySkinUpdated()
      notify('success', 'Custom Skin Uploaded', `${file.name} applied to your profile.`)
    } catch (err) {
      notify('error', 'Skin Upload Failed', err instanceof Error ? err.message : String(err))
    } finally {
      if (stagedPath) void cleanupStagedFile(stagedPath)
      setApplying(false)
    }
  }

  const isSelectedApplied = !previewDataUrl && appliedSkinName.toLowerCase() === previewUser.toLowerCase()

  return (
    <div className="mx-auto grid h-full max-w-[1160px] grid-cols-1 gap-4 lg:grid-cols-12">
      {/* LEFT: Ultra-Clean 3D Preview Stage (NO Window/Walk/Cape/Drag badges!) */}
      <section className="relative flex min-h-[420px] flex-col justify-between overflow-hidden rounded-[22px] border border-white/[0.14] bg-[#111114] p-4 shadow-[0_16px_40px_rgba(0,0,0,0.48)] lg:col-span-5">
        <img
          src={minevexHeroBg}
          alt=""
          className="pointer-events-none absolute inset-0 h-full w-full object-cover object-[62%_45%] opacity-90"
        />
        <div
          className="pointer-events-none absolute inset-0"
          style={{
            background:
              'linear-gradient(180deg, rgba(9,9,11,0.52) 0%, rgba(9,9,11,0.06) 36%, rgba(9,9,11,0.14) 65%, rgba(9,9,11,0.88) 100%)',
          }}
        />

        <div className="relative z-10 flex items-center justify-between">
          <span className="rounded-full border border-white/[0.14] bg-[#09090B]/65 px-3 py-1 text-xs font-extrabold text-white backdrop-blur-md">
            {previewDataUrl ? appliedSkinName : previewUser}
          </span>
        </div>

        <div className="relative z-10 flex flex-1 items-center justify-center">
          <SkinViewer3D
            username={activeAccount?.username || 'Steve'}
            profileId={activeProfile?.id}
            paused={paused}
            previewSkinName={previewDataUrl ? null : previewUser}
            previewSkinUrl={previewDataUrl}
            forcedPose="idle"
            forcedCape="none"
            width={256}
            height={304}
            enableZoom={true}
            showControls={false}
            notify={notify}
          />
        </div>

        <div className="relative z-10 flex items-center gap-2">
          <button
            type="button"
            disabled={applying}
            onClick={() => void handleApplyUsername(previewUser)}
            className="inline-flex h-10 flex-[1.3] items-center justify-center gap-1.5 rounded-xl border border-white/[0.20] text-xs font-extrabold text-white transition hover:brightness-110 disabled:opacity-55"
            style={{ background: 'linear-gradient(135deg, #8B5CF6 0%, #7C3AED 100%)' }}
          >
            <Check size={14} strokeWidth={2.8} />
            {applying ? 'Applying...' : isSelectedApplied ? 'Active Skin' : 'Use Skin'}
          </button>

          <input
            ref={fileRef}
            type="file"
            accept=".png,image/png"
            onChange={e => void handleUploadPng(e)}
            className="hidden"
          />
          <button
            type="button"
            disabled={applying}
            onClick={() => fileRef.current?.click()}
            className="inline-flex h-10 flex-1 items-center justify-center gap-1.5 rounded-xl border border-white/[0.16] bg-[#18181B]/90 text-xs font-bold text-[#FAFAFA] transition hover:border-white/30"
          >
            <Upload size={13} /> Upload .png
          </button>
        </div>
      </section>

      {/* RIGHT: Clean Skin Browser (Search + Individual Name-on-Top / Skin-Preview-Below Cards — NO PvP/All/Dark/Classic!) */}
      <section className="flex min-h-0 flex-col gap-3 rounded-[22px] border border-white/[0.11] bg-[#111114]/90 p-4 lg:col-span-7">
        <div className="flex items-center gap-2">
          <div className="relative flex h-10 flex-1 items-center rounded-xl border border-white/[0.12] bg-[#09090B]/75 px-3">
            <Search size={14} className="mr-2 shrink-0 text-[#71717A]" />
            <input
              value={search}
              onChange={e => setSearch(e.target.value)}
              onKeyDown={e => {
                if (e.key === 'Enter' && search.trim()) {
                  setPreviewDataUrl(null)
                  setPreviewUser(search.trim())
                }
              }}
              placeholder="Search Minecraft username..."
              className="w-full bg-transparent text-xs text-white placeholder-[#71717A] outline-none"
            />
          </div>
          {search.trim().length >= 3 && (
            <button
              type="button"
              onClick={() => {
                setPreviewDataUrl(null)
                setPreviewUser(search.trim())
              }}
              className="h-10 rounded-xl border border-white/[0.14] bg-white/[0.08] px-3.5 text-xs font-bold text-white transition hover:bg-white/[0.15]"
            >
              Preview
            </button>
          )}
        </div>

        <div className="grid flex-1 grid-cols-2 gap-2.5 overflow-y-auto pr-0.5 sm:grid-cols-3 md:grid-cols-4">
          {filtered.map(item => {
            const isSelected = !previewDataUrl && previewUser.toLowerCase() === item.mcUser.toLowerCase()
            const isActive = !previewDataUrl && appliedSkinName.toLowerCase() === item.mcUser.toLowerCase()
            return (
              <button
                key={item.mcUser}
                type="button"
                onClick={() => {
                  setPreviewDataUrl(null)
                  setPreviewUser(item.mcUser)
                }}
                className={`group flex flex-col items-center justify-between overflow-hidden rounded-2xl p-2.5 text-left transition ${
                  isSelected
                    ? 'border-[1.5px] border-[#8B5CF6]/75 bg-[#8B5CF6]/14'
                    : 'border border-white/[0.09] bg-[#18181B]/75 hover:border-white/25'
                }`}
              >
                {/* Name on TOP */}
                <div className="flex w-full items-center justify-between gap-1 px-0.5">
                  <span className="truncate text-xs font-extrabold text-[#FAFAFA]">{item.name}</span>
                  {(isSelected || isActive) && (
                    <span className="grid h-4 w-4 shrink-0 place-items-center rounded-full bg-[#7C3AED] text-white">
                      <Check size={10} strokeWidth={3} />
                    </span>
                  )}
                </div>

                {/* Full Skin Preview BELOW */}
                <div
                  className="mt-2 flex h-28 w-full items-center justify-center overflow-hidden rounded-xl"
                  style={{
                    background:
                      'radial-gradient(circle at 50% 62%, rgba(255,255,255,0.07) 0%, rgba(9,9,11,0.55) 100%)',
                  }}
                >
                  <img
                    src={`https://mc-heads.net/body/${encodeURIComponent(item.mcUser)}/120`}
                    onError={e => {
                      e.currentTarget.src = STEVE_FALLBACK_SVG
                    }}
                    alt={item.name}
                    loading="lazy"
                    className="pixelated h-24 w-auto object-contain transition duration-200 group-hover:scale-105"
                  />
                </div>
              </button>
            )
          })}
        </div>

        {/* More skins online: external skin sites (links only, previews via MC Heads/Minotar) */}
        <div className="flex flex-wrap items-center gap-1.5">
          <span className="text-[10px] font-bold uppercase tracking-[0.14em] text-[#71717A]">More skins online</span>
          {[
            { label: 'MCHeads', url: 'https://mc-heads.net/' },
            { label: 'Minotar', url: 'https://minotar.net/' },
            { label: 'Crafatar', url: 'https://crafatar.com/' },
            { label: 'NameMC', url: `https://namemc.com/search?q=${encodeURIComponent(previewUser)}` },
            { label: 'Crafty.GG', url: 'https://crafty.gg/' },
            { label: 'NovaSkin', url: 'https://novaskin.me/' },
            { label: 'The Skindex', url: 'https://www.minecraftskins.com/' },
          ].map(site => (
            <button
              key={site.label}
              type="button"
              onClick={() => void mvx().window.openExternal(site.url)}
              className="rounded-lg border border-white/[0.12] bg-white/[0.04] px-2 py-1 text-[10.5px] font-semibold text-[#D4D4D8] transition hover:border-white/35 hover:text-white"
            >
              {site.label}
            </button>
          ))}
        </div>
        <p className="text-[10px] leading-relaxed text-[#71717A]">
          Skin previews are rendered by MC Heads and Minotar from Mojang skin data. The linked sites open in your browser; skins belong to their creators. Not affiliated with Mojang, Microsoft, or the linked sites.
        </p>
      </section>
    </div>
  )
}
