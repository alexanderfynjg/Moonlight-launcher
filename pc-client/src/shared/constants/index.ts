import type { HudLayout, HudModuleConfig, OptimizationPresetId } from '../types'

export const DISCORD_INVITE = 'https://discord.gg/CXEGubDhJs'

export const BRAND = {
  name: 'Minevex Client',
  tagline: 'Built for Performance. Designed for PvP.',
  version: '1.0.75',
  website: 'https://minevex.site',
  downloadPage: 'https://minevex.site/client/download',
  mobilePage: 'https://minevex.site/client/mobile',
  updatesPage: 'https://minevex.site/client/updates',
  changelogs: 'https://minevex.site/changelogs',
  discord: 'https://minevex.site/community',
  serverName: 'MinevexSMP',
  serverAddress: 'mc.minevex.site',
  hazzardAddress: 'mc.minevex.site',
  hazzardWebsite: 'https://minevex.site/servers',
} as const

export const JVM_STARTUP_PRESETS = {
  universal: {
    label: 'All Devices (Auto)',
    summary: 'Relaxed 60ms pause G1GC with string deduplication and no periodic GC wakeups. Safe on Java 8, 17, and 21.',
    flags:
      '-XX:+UseG1GC -XX:+ParallelRefProcEnabled -XX:MaxGCPauseMillis=60 -XX:+UnlockExperimentalVMOptions -XX:+DisableExplicitGC -XX:+PerfDisableSharedMem -XX:+UseStringDeduplication -XX:InitiatingHeapOccupancyPercent=30 -Djava.net.preferIPv4Stack=true',
  },
  lowEnd: {
    label: 'Low-End Laptop',
    summary: 'Low-overhead G1GC for 4 to 8 GB PCs and integrated GPUs, with no periodic uncommit to wake the JVM mid-game.',
    flags:
      '-XX:+UseG1GC -XX:+ParallelRefProcEnabled -XX:MaxGCPauseMillis=60 -XX:+UnlockExperimentalVMOptions -XX:+DisableExplicitGC -XX:+PerfDisableSharedMem -XX:+UseStringDeduplication -XX:InitiatingHeapOccupancyPercent=30 -Djava.net.preferIPv4Stack=true',
  },
  highRam: {
    label: 'High-RAM Desktop',
    summary: 'Generational ZGC ultra-low latency collector for Java 21 desktops with 16 GB+ system memory.',
    flags:
      '-XX:+UseZGC -XX:+ZGenerational -XX:+UnlockExperimentalVMOptions -XX:+DisableExplicitGC -XX:+PerfDisableSharedMem -XX:+UseStringDeduplication -Djava.net.preferIPv4Stack=true',
  },
} as const

export const OFFLINE_WARNING =
  'Offline accounts are intended for local and offline-compatible gameplay. Some multiplayer servers and online Minecraft services require an authenticated Microsoft account.'

export const SUPPORTED_MC_VERSION = '1.21.11'
export const SUPPORTED_MC_VERSIONS = ['26.3', '1.21.11', '1.21.1'] as const
export const POPULAR_MC_VERSIONS = ['26.3', '1.21.11', '1.21.1']

export const DEFAULT_HUD_MODULES: HudModuleConfig[] = [
  { id: 'fps', label: 'FPS Counter', category: 'hud', enabled: false, x: 2, y: 3, scale: 1.0, opacity: 0.85, color: '#A855F7', bgColor: '#0B1020' },
  { id: 'cps', label: 'CPS Counter', category: 'hud', enabled: false, x: 2, y: 10, scale: 1.0, opacity: 0.85, color: '#34D399', bgColor: '#0B1020' },
  { id: 'server', label: 'Server & Ping', category: 'hud', enabled: false, x: 2, y: 17, scale: 0.95, opacity: 0.85, color: '#A855F7', bgColor: '#0B1020' },
  { id: 'health-indicator', label: 'Health Indicator', category: 'hud', enabled: false, x: 38, y: 74, scale: 1.0, opacity: 0.85, color: '#34D399', bgColor: '#0B1020' },
  { id: 'keystrokes', label: 'Keystrokes', category: 'hud', enabled: false, x: 84, y: 3, scale: 1.0, opacity: 0.82, color: '#8B5CF6', bgColor: '#0B1020' },
  { id: 'coords', label: 'Coordinates', category: 'hud', enabled: false, x: 2, y: 24, scale: 0.95, opacity: 0.82, color: '#38BDF8', bgColor: '#0B1020' },
  { id: 'nether-coords', label: 'Nether Coords', category: 'hud', enabled: false, x: 2, y: 30, scale: 0.95, opacity: 0.82, color: '#FB7185', bgColor: '#0B1020' },
  { id: 'compass', label: 'Compass', category: 'hud', enabled: false, x: 40, y: 2, scale: 0.95, opacity: 0.85, color: '#38BDF8', bgColor: '#0B1020' },
  { id: 'armor', label: 'Armor & Durability', category: 'hud', enabled: false, x: 84, y: 74, scale: 1.0, opacity: 0.85, color: '#34D399', bgColor: '#0B1020' },
  { id: 'inventory', label: 'Inventory Viewer', category: 'hud', enabled: false, x: 50, y: 62, scale: 0.9, opacity: 0.85, color: '#A855F7', bgColor: '#0B1020' },
  { id: 'reach', label: 'Reach Display', category: 'hud', enabled: false, x: 38, y: 86, scale: 0.95, opacity: 0.85, color: '#FBBF24', bgColor: '#0B1020' },
  { id: 'combo', label: 'Combo Counter', category: 'hud', enabled: false, x: 56, y: 86, scale: 0.95, opacity: 0.85, color: '#FB7185', bgColor: '#0B1020' },
  { id: 'attack-cooldown', label: 'Crit Charge', category: 'hud', enabled: false, x: 44, y: 54, scale: 0.95, opacity: 0.85, color: '#34D399', bgColor: '#0B1020' },
  { id: 'totems', label: 'Totem Counter', category: 'hud', enabled: false, x: 84, y: 56, scale: 0.95, opacity: 0.85, color: '#FBBF24', bgColor: '#0B1020' },
  { id: 'crystals', label: 'Crystal PvP HUD', category: 'hud', enabled: false, x: 84, y: 20, scale: 0.95, opacity: 0.85, color: '#A855F7', bgColor: '#0B1020' },
  { id: 'arrows', label: 'Arrow Counter', category: 'hud', enabled: false, x: 84, y: 44, scale: 0.95, opacity: 0.85, color: '#F8FAFC', bgColor: '#0B1020' },
  { id: 'pearls', label: 'Pearl & Gap HUD', category: 'hud', enabled: false, x: 84, y: 32, scale: 0.95, opacity: 0.85, color: '#A855F7', bgColor: '#0B1020' },
  { id: 'potions', label: 'Potion Status', category: 'hud', enabled: false, x: 2, y: 52, scale: 0.95, opacity: 0.82, color: '#A855F7', bgColor: '#0B1020' },
  { id: 'stopwatch', label: 'Stopwatch', category: 'hud', enabled: false, x: 2, y: 36, scale: 0.95, opacity: 0.82, color: '#38BDF8', bgColor: '#0B1020' },
  { id: 'session-stats', label: 'Session Stats', category: 'hud', enabled: false, x: 2, y: 44, scale: 0.9, opacity: 0.82, color: '#34D399', bgColor: '#0B1020' },
  { id: 'speed', label: 'Speedometer', category: 'hud', enabled: false, x: 2, y: 60, scale: 0.95, opacity: 0.82, color: '#38BDF8', bgColor: '#0B1020' },
  { id: 'biome', label: 'Biome Display', category: 'hud', enabled: false, x: 2, y: 68, scale: 0.95, opacity: 0.82, color: '#38BDF8', bgColor: '#0B1020' },
  { id: 'ram', label: 'Memory Usage', category: 'hud', enabled: false, x: 2, y: 76, scale: 0.95, opacity: 0.82, color: '#34D399', bgColor: '#0B1020' },
  { id: 'clock', label: 'Real-Time Clock', category: 'hud', enabled: false, x: 84, y: 92, scale: 0.95, opacity: 0.82, color: '#A855F7', bgColor: '#0B1020' },
  { id: 'crosshair', label: 'Custom Crosshair', category: 'hud', enabled: false, x: 50, y: 50, scale: 1.0, opacity: 1.0, color: '#FFFFFF', bgColor: 'transparent', settings: { style: 'cross', gap: 3, size: 6, thickness: 2 } },
  // PvP & Performance Tools (all start OFF on fresh install so players opt in)
  { id: 'toggle-sprint', label: 'Toggle Sprint', category: 'visual', enabled: false, x: 2, y: 92, scale: 0.9, opacity: 0.85, color: '#22C55E', bgColor: '#0B1020' },
  { id: 'toggle-sneak', label: 'Toggle Sneak', category: 'visual', enabled: false, x: 0, y: 0, scale: 1.0, opacity: 1.0, color: '#38BDF8', bgColor: 'transparent' },
  { id: 'fullbright', label: 'Fullbright (Max Gamma)', category: 'visual', enabled: false, x: 0, y: 0, scale: 1.0, opacity: 1.0, color: '#FBBF24', bgColor: 'transparent' },
  { id: 'low-fire', label: 'Low Fire Overlay', category: 'visual', enabled: false, x: 0, y: 0, scale: 1.0, opacity: 1.0, color: '#FB7185', bgColor: 'transparent' },
  { id: 'low-shield', label: 'Low Shield', category: 'visual', enabled: false, x: 0, y: 0, scale: 1.0, opacity: 1.0, color: '#38BDF8', bgColor: 'transparent' },
  { id: 'no-hurt-cam', label: 'No Hurt Cam', category: 'visual', enabled: false, x: 0, y: 0, scale: 1.0, opacity: 1.0, color: '#34D399', bgColor: 'transparent' },
  { id: 'no-pumpkin', label: 'No Pumpkin Blur', category: 'visual', enabled: false, x: 0, y: 0, scale: 1.0, opacity: 1.0, color: '#FBBF24', bgColor: 'transparent' },
  { id: 'clean-overlays', label: 'Clean Overlays (No Vignette)', category: 'visual', enabled: false, x: 0, y: 0, scale: 1.0, opacity: 1.0, color: '#38BDF8', bgColor: 'transparent' },
  { id: 'zoom', label: 'Opti-Zoom (C Key)', category: 'visual', enabled: false, x: 0, y: 0, scale: 1.0, opacity: 1.0, color: '#38BDF8', bgColor: 'transparent' },
  { id: 'freelook', label: 'Freelook 360', category: 'visual', enabled: false, x: 0, y: 0, scale: 1.0, opacity: 1.0, color: '#A855F7', bgColor: 'transparent' },
  { id: 'reduce-particles', label: 'Low Ambient Particles (FPS)', category: 'visual', enabled: false, x: 0, y: 0, scale: 1.0, opacity: 1.0, color: '#34D399', bgColor: 'transparent' },
  { id: 'no-block-particles', label: 'No Block Break Dust (FPS)', category: 'visual', enabled: false, x: 0, y: 0, scale: 1.0, opacity: 1.0, color: '#A855F7', bgColor: 'transparent' },
  { id: 'no-fog', label: 'No Fog (Clear + FPS)', category: 'visual', enabled: false, x: 0, y: 0, scale: 1.0, opacity: 1.0, color: '#38BDF8', bgColor: 'transparent' },
  { id: 'no-weather', label: 'Clear Weather (No Rain FPS)', category: 'visual', enabled: false, x: 0, y: 0, scale: 1.0, opacity: 1.0, color: '#FBBF24', bgColor: 'transparent' },
  { id: 'no-clouds', label: 'No Clouds (FPS Boost)', category: 'visual', enabled: false, x: 0, y: 0, scale: 1.0, opacity: 1.0, color: '#38BDF8', bgColor: 'transparent' },
  { id: 'no-view-bob', label: 'No View Bobbing', category: 'visual', enabled: false, x: 0, y: 0, scale: 1.0, opacity: 1.0, color: '#38BDF8', bgColor: 'transparent' },
  { id: 'auto-memory-trim', label: 'Auto RAM Cleaner', category: 'visual', enabled: false, x: 0, y: 0, scale: 1.0, opacity: 1.0, color: '#34D399', bgColor: 'transparent' },
]

export const HUD_PRESETS: Record<'minimal' | 'competitive' | 'clean', HudLayout> = {
  minimal: {
    preset: 'minimal',
    modules: DEFAULT_HUD_MODULES.map(m => ({
      ...m,
      enabled: ['fps', 'ping', 'coords', 'crosshair', 'toggle-sprint', 'fullbright', 'zoom'].includes(m.id) && m.id !== 'inventory',
    })),
  },
  competitive: {
    preset: 'competitive',
    modules: DEFAULT_HUD_MODULES.map(m => ({
      ...m,
      enabled: !['stopwatch', 'session-stats'].includes(m.id),
    })),
  },
  clean: {
    preset: 'clean',
    modules: DEFAULT_HUD_MODULES.map(m => ({
      ...m,
      opacity: 0.65,
      enabled: ['fps', 'cps', 'ping', 'armor', 'potions', 'crosshair', 'toggle-sprint', 'fullbright', 'zoom'].includes(m.id) && m.id !== 'inventory',
    })),
  },
}

export interface OptimizationModSpec {
  slug: string
  name: string
  description: string
  loaders: ('fabric' | 'forge' | 'neoforge')[]
  conflictsWith?: string[]
  requires?: string[]
}

export const OPTIMIZATION_MODS: OptimizationModSpec[] = [
  { slug: 'sodium', name: 'Sodium', description: 'Modern OpenGL rendering engine that dramatically reduces frame times and stutter.', loaders: ['fabric', 'neoforge'], conflictsWith: ['optifine'] },
  { slug: 'lithium', name: 'Lithium', description: 'Optimizes game physics, mob AI, and chunk ticking without altering vanilla mechanics.', loaders: ['fabric', 'neoforge'] },
  { slug: 'ferrite-core', name: 'FerriteCore', description: 'Reduces Minecraft memory (RAM) footprint across blockstates and models.', loaders: ['fabric', 'forge', 'neoforge'] },
  { slug: 'immediatelyfast', name: 'ImmediatelyFast', description: 'Batches immediate-mode rendering for entities, HUD, text, and block entities.', loaders: ['fabric', 'forge', 'neoforge'] },
  { slug: 'entityculling', name: 'EntityCulling', description: 'Skips rendering entities and block entities hidden behind solid walls.', loaders: ['fabric', 'forge', 'neoforge'] },
  { slug: 'modernfix', name: 'ModernFix', description: 'All-in-one memory, startup speed, and model caching optimization suite.', loaders: ['fabric', 'forge', 'neoforge'] },
  { slug: 'moreculling', name: 'MoreCulling', description: 'Additional culling for leaves, item frames, paintings, and block faces.', loaders: ['fabric'] },
  { slug: 'ebe', name: 'Enhanced Block Entities', description: 'Converts chests, signs, beds, and shulkers to fast baked chunk models.', loaders: ['fabric'] },
]

// Minecraft Java's Max FPS slider accepts 10-260 and calls 260 "Unlimited" in game,
// but that is still a 260 FPS cap. Out-of-range values such as 0 fall back to 120 FPS.
export const OPTIMIZATION_PRESETS: Record<OptimizationPresetId, {
  name: string
  summary: string
  recommendedRamMb: number
  mods: string[]
  optionsTxt: Record<string, string>
}> = {
  'low-end': {
    name: 'Low-End Mode',
    summary: 'Conservative RAM usage, reduced particles, FPS cap raised to 260 (vanilla max), VSync off, and full culling for older GPUs and laptops.',
    recommendedRamMb: 2048,
    mods: ['sodium', 'lithium', 'ferrite-core', 'immediatelyfast', 'entityculling', 'modernfix', 'moreculling', 'ebe'],
    optionsTxt: {
      renderDistance: '6',
      simulationDistance: '4',
      particles: '2',
      graphicsMode: '0',
      ao: 'false',
      renderClouds: '"false"',
      entityShadows: 'false',
      enableVsync: 'false',
      maxFps: '260',
      mipmapLevels: '0',
      biomeBlendRadius: '0',
      entityDistanceScaling: '0.5',
      inactivityFpsLimit: '"minimized"',
      glDebugVerbosity: '0',
      bobView: 'false',
      fovEffectScale: '0.0',
      screenEffectScale: '0.3',
    },
  },
  balanced: {
    name: 'Balanced Mode',
    summary: 'Smooth frame pacing with crisp visuals, FPS cap raised to 260 (vanilla max) with VSync off, and proven core optimization mods.',
    recommendedRamMb: 3072,
    mods: ['sodium', 'lithium', 'ferrite-core', 'immediatelyfast', 'entityculling'],
    optionsTxt: {
      renderDistance: '10',
      simulationDistance: '6',
      particles: '1',
      graphicsMode: '1',
      ao: 'true',
      renderClouds: '"fast"',
      entityShadows: 'false',
      enableVsync: 'false',
      maxFps: '260',
      mipmapLevels: '2',
      biomeBlendRadius: '2',
      inactivityFpsLimit: '"minimized"',
      bobView: 'false',
    },
  },
  competitive: {
    name: 'Competitive Mode',
    summary: 'Prioritizes input responsiveness and visual clarity for PvP: FPS cap raised to 260 (vanilla max), VSync off, clean particles, and low visual clutter.',
    recommendedRamMb: 4096,
    mods: ['sodium', 'lithium', 'ferrite-core', 'immediatelyfast', 'entityculling', 'moreculling'],
    optionsTxt: {
      renderDistance: '8',
      simulationDistance: '5',
      particles: '2',
      graphicsMode: '0',
      ao: 'false',
      renderClouds: '"false"',
      entityShadows: 'false',
      enableVsync: 'false',
      maxFps: '260',
      bobView: 'false',
      fovEffectScale: '0.0',
      screenEffectScale: '0.3',
      mipmapLevels: '0',
      biomeBlendRadius: '0',
      entityDistanceScaling: '0.65',
      inactivityFpsLimit: '"minimized"',
      glDebugVerbosity: '0',
    },
  },
}
