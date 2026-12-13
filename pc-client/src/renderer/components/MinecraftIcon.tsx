export type McIconId = 'grass' | 'sword' | 'obsidian' | 'pearl' | 'minevex' | 'command' | 'redstone' | 'tnt' | 'star'

export const MC_ICONS: { id: McIconId; label: string }[] = [
  { id: 'grass', label: 'Terrain Block' },
  { id: 'sword', label: 'Crystal Blade' },
  { id: 'obsidian', label: 'Obsidian' },
  { id: 'pearl', label: 'Ender Sphere' },
  { id: 'minevex', label: 'Minevex Core' },
  { id: 'command', label: 'Logic Core' },
  { id: 'redstone', label: 'Redstone' },
  { id: 'tnt', label: 'Blaster Block' },
  { id: 'star', label: 'Astral Star' },
]

export function getProfileMcIcon(profileId: string, kind?: string): McIconId {
  try {
    const saved = localStorage.getItem(`minevex_profile_icon_${profileId}`) as McIconId | null
    if (saved && MC_ICONS.some(i => i.id === saved)) return saved
  } catch {}
  if (kind === 'pvp') return 'sword'
  if (kind === 'modded') return 'obsidian'
  if (kind === 'performance') return 'pearl'
  return 'grass'
}

export function setProfileMcIcon(profileId: string, icon: McIconId) {
  try {
    localStorage.setItem(`minevex_profile_icon_${profileId}`, icon)
  } catch {}
}

export default function MinecraftIcon({ icon, size = 28 }: { icon: McIconId; size?: number }) {
  return (
    <svg
      width={size}
      height={size}
      viewBox="0 0 8 8"
      shapeRendering="crispEdges"
      className="shrink-0 rounded-md border border-[#27272A] bg-[#0E0E11] p-0.5"
    >
      {icon === 'sword' && (
        <>
          <rect x="6" y="0" width="2" height="2" fill="#67E8F9" />
          <rect x="5" y="1" width="2" height="2" fill="#22D3EE" />
          <rect x="4" y="2" width="2" height="2" fill="#06B6D4" />
          <rect x="3" y="3" width="2" height="2" fill="#0891B2" />
          <rect x="1" y="4" width="3" height="1" fill="#F59E0B" />
          <rect x="3" y="5" width="1" height="2" fill="#F59E0B" />
          <rect x="1" y="6" width="2" height="1" fill="#92400E" />
          <rect x="0" y="7" width="2" height="1" fill="#78350F" />
        </>
      )}
      {icon === 'obsidian' && (
        <>
          <rect width="8" height="8" fill="#1E1B2E" />
          <rect x="1" y="1" width="2" height="2" fill="#3B0764" />
          <rect x="5" y="2" width="2" height="2" fill="#581C87" />
          <rect x="2" y="5" width="3" height="2" fill="#4C1D95" />
          <rect x="6" y="6" width="1" height="1" fill="#A855F7" />
          <rect x="2" y="2" width="1" height="1" fill="#C084FC" />
        </>
      )}
      {icon === 'pearl' && (
        <>
          <rect x="2" y="1" width="4" height="6" fill="#0F766E" />
          <rect x="1" y="2" width="6" height="4" fill="#14B8A6" />
          <rect x="2" y="2" width="4" height="4" fill="#2DD4BF" />
          <rect x="3" y="3" width="2" height="2" fill="#042F2E" />
          <rect x="2" y="2" width="1" height="1" fill="#CCFBF1" />
        </>
      )}
      {(icon === 'minevex' || (icon as string) === 'creeper') && (
        <>
          <rect width="8" height="8" fill="#0F172A" />
          <rect x="2" y="1" width="4" height="6" fill="#6366F1" />
          <rect x="1" y="2" width="6" height="4" fill="#8B5CF6" />
          <rect x="3" y="2" width="2" height="4" fill="#A78BFA" />
          <rect x="3" y="3" width="2" height="2" fill="#E0E7FF" />
        </>
      )}
      {icon === 'command' && (
        <>
          <rect width="8" height="8" fill="#C27849" />
          <rect x="1" y="1" width="6" height="6" fill="#A15D35" />
          <rect x="2" y="2" width="4" height="4" fill="#1E293B" />
          <rect x="3" y="2" width="2" height="1" fill="#38BDF8" />
          <rect x="2" y="3" width="1" height="2" fill="#22C55E" />
          <rect x="5" y="3" width="1" height="2" fill="#EF4444" />
          <rect x="3" y="5" width="2" height="1" fill="#FACC15" />
        </>
      )}
      {icon === 'redstone' && (
        <>
          <rect width="8" height="8" fill="#991B1B" />
          <rect x="1" y="1" width="6" height="6" fill="#DC2626" />
          <rect x="2" y="2" width="2" height="2" fill="#F87171" />
          <rect x="5" y="4" width="2" height="2" fill="#EF4444" />
        </>
      )}
      {icon === 'tnt' && (
        <>
          <rect width="8" height="8" fill="#DC2626" />
          <rect x="0" y="2" width="8" height="4" fill="#F8FAFC" />
          <rect x="1" y="3" width="1" height="2" fill="#0F172A" />
          <rect x="3" y="3" width="2" height="2" fill="#0F172A" />
          <rect x="6" y="3" width="1" height="2" fill="#0F172A" />
        </>
      )}
      {icon === 'star' && (
        <>
          <rect x="3" y="0" width="2" height="8" fill="#E0E7FF" />
          <rect x="0" y="3" width="8" height="2" fill="#E0E7FF" />
          <rect x="2" y="2" width="4" height="4" fill="#C4B5FD" />
          <rect x="3" y="3" width="2" height="2" fill="#FFFFFF" />
        </>
      )}
      {icon === 'grass' && (
        <>
          <rect width="8" height="8" fill="#7C4D2B" />
          <rect x="1" y="4" width="2" height="2" fill="#6B3F21" />
          <rect x="5" y="5" width="2" height="2" fill="#5D361B" />
          <rect x="0" y="0" width="8" height="2" fill="#4ADE80" />
          <rect x="0" y="2" width="2" height="1" fill="#22C55E" />
          <rect x="3" y="2" width="2" height="2" fill="#22C55E" />
          <rect x="6" y="2" width="2" height="1" fill="#16A34A" />
        </>
      )}
    </svg>
  )
}
