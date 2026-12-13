package site.minevex.client;

import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderContext;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.RenderSetup;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.particle.DustParticleEffect;
import net.minecraft.particle.ParticleEffect;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;

/**
 * Lunar-Client-inspired emissive 3D Aura & glowing side-particle renderer.
 * Uses RenderPipelines.RENDERTYPE_LIGHTNING (pure additive fullbright blending) so every ribbon,
 * ground bloom ring, halo crown, and orbiting shard glows vividly even in pitch-black caves & night,
 * paired with real Minecraft side particles that drift and trail around the player.
 */
public final class MinevexAuraRenderer {
    private static final RenderLayer AURA_GLOW_LAYER = RenderLayer.of(
            "minevex_aura_glow",
            RenderSetup.builder(RenderPipelines.RENDERTYPE_LIGHTNING).translucent().build()
    );

    private static int tickCounter = 0;

    private MinevexAuraRenderer() {}

    private record AuraPalette(
            int r1, int g1, int b1, // primary neon color
            int r2, int g2, int b2, // secondary accent color
            int dustRgb1,
            int dustRgb2,
            int style // 0=cosmic_halo, 1=dragon_helix, 2=frost_wind, 3=solar_flame, 4=thunder_pulse, 5=sakura_bloom
    ) {}

    private static AuraPalette paletteFor(String aura) {
        if (aura == null) return null;
        return switch (aura) {
            case "amethyst_halo" -> new AuraPalette(0xC0, 0x84, 0xFC, 0x38, 0xBD, 0xF8, 0xC084FC, 0x67E8F9, 0);
            case "dragon_void"   -> new AuraPalette(0xA8, 0x55, 0xF7, 0xEC, 0x48, 0x99, 0x9333EA, 0xF472B6, 1);
            case "frost_ring"    -> new AuraPalette(0x38, 0xBD, 0xF8, 0xE0, 0xF2, 0xFE, 0x38BDF8, 0xBAE6FD, 2);
            case "solar_spark"   -> new AuraPalette(0xFB, 0xBF, 0x24, 0xF9, 0x73, 0x16, 0xFBBF24, 0xFB923C, 3);
            case "thunder_pulse" -> new AuraPalette(0x38, 0xBD, 0xF8, 0xA5, 0xF3, 0xFC, 0x0EA5E9, 0xE0F2FE, 4);
            case "sakura_bloom"  -> new AuraPalette(0xF4, 0x72, 0xB6, 0xFD, 0xE6, 0x8A, 0xF472B6, 0xFCE7F3, 5);
            default -> null;
        };
    }

    private static String resolveAuraForPlayer(MinecraftClient client, PlayerEntity p) {
        if (p == null) return "none";
        if (p == client.player) {
            return MinevexClientMod.CONFIG.equippedAura != null ? MinevexClientMod.CONFIG.equippedAura : "none";
        }
        if (!MinevexClientMod.CONFIG.showOtherPlayersCosmetics) return "none";
        String name = p.getGameProfile() != null ? p.getGameProfile().name() : "";
        return MinevexClientPresence.getEquippedAura(name);
    }

    /** Spawns lightweight Lunar-style glowing particles around local & remote Minevex Client players (PC & Mobile). */
    public static void tickAuraParticles(MinecraftClient client) {
        if (client == null || client.world == null || client.player == null || client.isPaused()) return;
        tickCounter++;
        boolean localFirstPerson = client.options != null && client.options.getPerspective().isFirstPerson();

        for (PlayerEntity p : client.world.getPlayers()) {
            if (p == null || p.isInvisible() || p.isSpectator()) continue;
            boolean isLocal = (p == client.player);
            if (!isLocal && p.squaredDistanceTo(client.player) > 48.0 * 48.0) continue;

            String aura = resolveAuraForPlayer(client, p);
            AuraPalette pal = paletteFor(aura);
            if (pal == null) continue;

            boolean fp = isLocal && localFirstPerson;
            if (fp && (tickCounter % 3 != 0)) continue;
            if (!isLocal && (tickCounter % 2 != 0)) continue;

            Vec3d pos = p.getEntityPos();
            double baseY = pos.y;
            double angle = (tickCounter * 0.34);
            double sideRadius = fp ? 0.92 : 0.72;

            for (int arm = 0; arm < (fp ? 1 : 2); arm++) {
                double a = angle + arm * Math.PI + (Math.random() - 0.5) * 0.35;
                double px = pos.x + Math.cos(a) * sideRadius;
                double pz = pos.z + Math.sin(a) * sideRadius;
                double py = baseY + 0.25 + ((tickCounter * 0.09 + arm * 0.85) % 1.45);
                double vx = -Math.sin(a) * 0.025;
                double vy = 0.028 + Math.random() * 0.02;
                double vz = Math.cos(a) * 0.025;

                int rgb = (arm == 0) ? pal.dustRgb1 : pal.dustRgb2;
                client.world.addParticleClient(new DustParticleEffect(rgb, fp ? 0.65F : 0.85F), px, py, pz, vx, vy, vz);
            }

            if (tickCounter % 2 == 0) {
                double a = angle * 1.45 + Math.random() * Math.PI * 2.0;
                double r = sideRadius * (0.85 + Math.random() * 0.35);
                double px = pos.x + Math.cos(a) * r;
                double pz = pos.z + Math.sin(a) * r;
                double py = baseY + 0.18 + Math.random() * 1.55;
                ParticleEffect accent = switch (pal.style) {
                    case 0 -> (tickCounter % 4 == 0 ? ParticleTypes.END_ROD : ParticleTypes.GLOW);
                    case 1 -> (tickCounter % 4 == 0 ? ParticleTypes.REVERSE_PORTAL : ParticleTypes.WITCH);
                    case 2 -> (tickCounter % 4 == 0 ? ParticleTypes.SNOWFLAKE : ParticleTypes.GLOW);
                    case 3 -> (tickCounter % 4 == 0 ? ParticleTypes.SMALL_FLAME : ParticleTypes.END_ROD);
                    case 4 -> ParticleTypes.ELECTRIC_SPARK;
                    case 5 -> (tickCounter % 4 == 0 ? ParticleTypes.CHERRY_LEAVES : ParticleTypes.END_ROD);
                    default -> ParticleTypes.END_ROD;
                };
                client.world.addParticleClient(accent, px, py, pz, 0.0, 0.018, 0.0);
            }
        }
    }

    /** Renders fullbright additive glowing ribbons, floor bloom ring, orbiting 3D shards, and halo crown for ALL Minevex Client players (PC & Mobile). */
    public static void render(WorldRenderContext context) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client == null || client.world == null || client.player == null || client.options == null) return;

        boolean localFirstPerson = client.options.getPerspective().isFirstPerson();
        Vec3d cam = client.gameRenderer.getCamera().getCameraPos();
        double timeSec = (System.currentTimeMillis() % 120000L) / 1000.0;
        float pulse = 0.82F + 0.18F * MathHelper.sin((float) (timeSec * 3.2));

        java.util.List<PlayerEntity> targets = new java.util.ArrayList<>();
        java.util.List<AuraPalette> palettes = new java.util.ArrayList<>();
        for (PlayerEntity p : client.world.getPlayers()) {
            if (p == null || p.isInvisible() || p.isSpectator()) continue;
            if (p != client.player && p.squaredDistanceTo(client.player) > 64.0 * 64.0) continue;
            AuraPalette pal = paletteFor(resolveAuraForPlayer(client, p));
            if (pal != null) {
                targets.add(p);
                palettes.add(pal);
            }
        }
        if (targets.isEmpty()) return;

        MatrixStack matrices = new MatrixStack();
        matrices.translate(-cam.x, -cam.y, -cam.z);

        context.commandQueue().submitCustom(matrices, AURA_GLOW_LAYER, (entry, consumer) -> {
            for (int idx = 0; idx < targets.size(); idx++) {
                PlayerEntity p = targets.get(idx);
                AuraPalette pal = palettes.get(idx);
                boolean fp = (p == client.player) && localFirstPerson;
                Box pBox = p.getBoundingBox();
                float cx = (float) ((pBox.minX + pBox.maxX) * 0.5);
                float feetY = (float) pBox.minY;
                float headY = (float) pBox.maxY;
                float cz = (float) ((pBox.minZ + pBox.maxZ) * 0.5);

                float groundY = feetY + 0.04F;
                float outerAlphaScale = fp ? 0.55F : 1.0F;
                drawGlowRing(entry, consumer, cx, groundY, cz, 0.52F, 0.92F, 36,
                        pal.r1, pal.g1, pal.b1, (int) (42 * pulse * outerAlphaScale), 0);
                drawGlowRing(entry, consumer, cx, groundY + 0.005F, cz, 0.60F, 0.72F, 36,
                        pal.r2, pal.g2, pal.b2, (int) (115 * pulse * outerAlphaScale), (int) (18 * pulse * outerAlphaScale));

                if (fp) {
                    drawOrbitingShards(entry, consumer, cx, feetY, cz, timeSec, 0.88F, 6, pal, 0.55F);
                    continue;
                }

                int ribbonCount = (pal.style == 2 || pal.style == 1) ? 3 : 2;
                for (int arm = 0; arm < ribbonCount; arm++) {
                    double armPhase = timeSec * (pal.style == 4 ? 3.2 : 1.85) + arm * (Math.PI * 2.0 / ribbonCount);
                    boolean useAlt = (arm % 2 == 1);
                    int rr = useAlt ? pal.r2 : pal.r1;
                    int gg = useAlt ? pal.g2 : pal.g1;
                    int bb = useAlt ? pal.b2 : pal.b1;
                    float radius = (pal.style == 2 ? 0.76F : 0.66F) + arm * 0.05F;
                    float tilt = (pal.style == 2) ? 0.42F : 0.18F;
                    drawSpiralRibbon(entry, consumer, cx, feetY + 0.18F, cz, radius, 1.38F, armPhase, tilt,
                            rr, gg, bb, pal.style == 4);
                }

                drawOrbitingShards(entry, consumer, cx, feetY, cz, timeSec, 0.74F, 12, pal, 1.0F);

                if (pal.style != 1 && pal.style != 4) {
                    float haloY = headY + 0.20F + MathHelper.sin((float) (timeSec * 2.4)) * 0.035F;
                    drawGlowRing(entry, consumer, cx, haloY, cz, 0.24F, 0.48F, 28,
                            pal.r1, pal.g1, pal.b1, (int) (72 * pulse), 0);
                    drawGlowRing(entry, consumer, cx, haloY + 0.004F, cz, 0.31F, 0.38F, 28,
                            255, 255, 255, (int) (165 * pulse), (int) (45 * pulse));
                }

                if (pal.style == 4) {
                    drawLightningArcs(entry, consumer, cx, feetY + 0.15F, cz, 0.68F, 1.55F, timeSec, pal);
                }
            }
        });
    }

    /** Draws a double-sided horizontal additive glow ring (inner radius -> outer radius with alpha falloff). */
    private static void drawGlowRing(MatrixStack.Entry entry, VertexConsumer vc,
                                     float cx, float y, float cz,
                                     float rInner, float rOuter, int segs,
                                     int r, int g, int b, int aInner, int aOuter) {
        for (int i = 0; i < segs; i++) {
            double a0 = (i * Math.PI * 2.0) / segs;
            double a1 = ((i + 1) * Math.PI * 2.0) / segs;
            float c0 = (float) Math.cos(a0), s0 = (float) Math.sin(a0);
            float c1 = (float) Math.cos(a1), s1 = (float) Math.sin(a1);

            float ix0 = cx + c0 * rInner, iz0 = cz + s0 * rInner;
            float ix1 = cx + c1 * rInner, iz1 = cz + s1 * rInner;
            float ox0 = cx + c0 * rOuter, oz0 = cz + s0 * rOuter;
            float ox1 = cx + c1 * rOuter, oz1 = cz + s1 * rOuter;

            emitQuadDoubleSided(entry, vc,
                    ix0, y, iz0, r, g, b, aInner,
                    ox0, y, oz0, r, g, b, aOuter,
                    ox1, y, oz1, r, g, b, aOuter,
                    ix1, y, iz1, r, g, b, aInner);
        }
    }

    /** Draws a smooth glowing 3D energy ribbon wrapping around the player's sides with outer bloom + bright core. */
    private static void drawSpiralRibbon(MatrixStack.Entry entry, VertexConsumer vc,
                                         float cx, float baseY, float cz,
                                         float radius, float heightSpan, double phase, float waveTilt,
                                         int r, int g, int b, boolean jitter) {
        int steps = 22;
        double arcLen = Math.PI * 1.45;
        for (int i = 0; i < steps; i++) {
            float t0 = i / (float) steps;
            float t1 = (i + 1) / (float) steps;
            float fade0 = MathHelper.sin(t0 * (float) Math.PI);
            float fade1 = MathHelper.sin(t1 * (float) Math.PI);

            double a0 = phase + t0 * arcLen;
            double a1 = phase + t1 * arcLen;
            float r0 = radius + MathHelper.sin((float) (phase + t0 * 5.0)) * 0.06F;
            float r1 = radius + MathHelper.sin((float) (phase + t1 * 5.0)) * 0.06F;

            float j0 = jitter ? (MathHelper.sin((float) (t0 * 27.0 + phase * 9.0)) * 0.05F) : 0F;
            float j1 = jitter ? (MathHelper.sin((float) (t1 * 27.0 + phase * 9.0)) * 0.05F) : 0F;

            float x0 = cx + (float) Math.cos(a0) * (r0 + j0);
            float z0 = cz + (float) Math.sin(a0) * (r0 + j0);
            float y0 = baseY + t0 * heightSpan + (float) Math.sin(a0 * 2.0) * waveTilt;

            float x1 = cx + (float) Math.cos(a1) * (r1 + j1);
            float z1 = cz + (float) Math.sin(a1) * (r1 + j1);
            float y1 = baseY + t1 * heightSpan + (float) Math.sin(a1 * 2.0) * waveTilt;

            // Outer glowing bloom band
            float bloomHalf = 0.065F * (0.45F + 0.55F * fade0);
            float bloomHalf1 = 0.065F * (0.45F + 0.55F * fade1);
            int ba0 = (int) (95 * fade0);
            int ba1 = (int) (95 * fade1);
            emitQuadDoubleSided(entry, vc,
                    x0, y0 - bloomHalf, z0, r, g, b, ba0,
                    x0, y0 + bloomHalf, z0, r, g, b, ba0,
                    x1, y1 + bloomHalf1, z1, r, g, b, ba1,
                    x1, y1 - bloomHalf1, z1, r, g, b, ba1);

            // White-hot inner luminous core band
            float coreHalf = 0.020F * (0.4F + 0.6F * fade0);
            float coreHalf1 = 0.020F * (0.4F + 0.6F * fade1);
            int ca0 = (int) (185 * fade0);
            int ca1 = (int) (185 * fade1);
            int cr = Math.min(255, r + 90), cg = Math.min(255, g + 90), cb = Math.min(255, b + 90);
            emitQuadDoubleSided(entry, vc,
                    x0, y0 - coreHalf, z0, cr, cg, cb, ca0,
                    x0, y0 + coreHalf, z0, cr, cg, cb, ca0,
                    x1, y1 + coreHalf1, z1, cr, cg, cb, ca1,
                    x1, y1 - coreHalf1, z1, cr, cg, cb, ca1);
        }
    }

    /** Draws glowing 3D diamond/star energy motes orbiting & rising along the player's sides. */
    private static void drawOrbitingShards(MatrixStack.Entry entry, VertexConsumer vc,
                                           float cx, float feetY, float cz,
                                           double timeSec, float baseRadius, int count,
                                           AuraPalette pal, float alphaScale) {
        for (int i = 0; i < count; i++) {
            float seed = i / (float) count;
            double cycle = (timeSec * 0.42 + seed) % 1.0;
            float fade = MathHelper.sin((float) (cycle * Math.PI));
            double angle = timeSec * (1.2 + (i % 3) * 0.35) + seed * Math.PI * 2.0;
            float rad = baseRadius + MathHelper.sin((float) (timeSec * 2.1 + i * 1.7)) * 0.14F;

            float sx = cx + (float) Math.cos(angle) * rad;
            float sy = feetY + 0.12F + (float) cycle * 1.75F;
            float sz = cz + (float) Math.sin(angle) * rad;

            boolean alt = (i % 2 == 1);
            int r = alt ? pal.r2 : pal.r1;
            int g = alt ? pal.g2 : pal.g1;
            int b = alt ? pal.b2 : pal.b1;

            // Outer soft glow diamond
            float glowSize = (0.055F + (i % 3) * 0.012F) * (0.5F + 0.5F * fade);
            int ga = (int) (110 * fade * alphaScale);
            drawCrossDiamond(entry, vc, sx, sy, sz, glowSize, r, g, b, ga);

            // Bright white inner star sparkle
            float coreSize = glowSize * 0.48F;
            int ca = (int) (215 * fade * alphaScale);
            drawCrossDiamond(entry, vc, sx, sy, sz, coreSize, 255, 255, 255, ca);
        }
    }

    /** Draws jagged crackling neon lightning arcs around the sides for Thunder Pulse aura. */
    private static void drawLightningArcs(MatrixStack.Entry entry, VertexConsumer vc,
                                          float cx, float baseY, float cz,
                                          float radius, float heightSpan, double timeSec, AuraPalette pal) {
        long stepSeed = (long) (timeSec * 14.0);
        for (int bolt = 0; bolt < 3; bolt++) {
            double baseAngle = (stepSeed * 1.37 + bolt * 2.09) % (Math.PI * 2.0);
            int segs = 6;
            float px = cx + (float) Math.cos(baseAngle) * radius;
            float py = baseY;
            float pz = cz + (float) Math.sin(baseAngle) * radius;
            for (int s = 1; s <= segs; s++) {
                float t = s / (float) segs;
                double a = baseAngle + Math.sin(stepSeed * 3.1 + bolt * 7.0 + s * 2.3) * 0.28;
                float rOff = radius + (float) Math.cos(stepSeed * 2.7 + s * 4.1 + bolt) * 0.10F;
                float nx = cx + (float) Math.cos(a) * rOff;
                float ny = baseY + t * heightSpan;
                float nz = cz + (float) Math.sin(a) * rOff;

                float w = 0.022F;
                emitQuadDoubleSided(entry, vc,
                        px - w, py, pz, pal.r1, pal.g1, pal.b1, 145,
                        px + w, py, pz, pal.r1, pal.g1, pal.b1, 145,
                        nx + w, ny, nz, pal.r2, pal.g2, pal.b2, 165,
                        nx - w, ny, nz, pal.r2, pal.g2, pal.b2, 165);
                px = nx; py = ny; pz = nz;
            }
        }
    }

    /** Draws two perpendicular intersecting vertical diamond quads so a glowing 3D star looks bright from every angle. */
    private static void drawCrossDiamond(MatrixStack.Entry entry, VertexConsumer vc,
                                         float x, float y, float z, float size,
                                         int r, int g, int b, int a) {
        float h = size * 1.35F;
        // Plane X
        emitQuadDoubleSided(entry, vc,
                x, y + h, z, r, g, b, a,
                x + size, y, z, r, g, b, a,
                x, y - h, z, r, g, b, a,
                x - size, y, z, r, g, b, a);
        // Plane Z
        emitQuadDoubleSided(entry, vc,
                x, y + h, z, r, g, b, a,
                x, y, z + size, r, g, b, a,
                x, y - h, z, r, g, b, a,
                x, y, z - size, r, g, b, a);
    }

    private static void emitQuadDoubleSided(MatrixStack.Entry entry, VertexConsumer vc,
                                            float x0, float y0, float z0, int r0, int g0, int b0, int a0,
                                            float x1, float y1, float z1, int r1, int g1, int b1, int a1,
                                            float x2, float y2, float z2, int r2, int g2, int b2, int a2,
                                            float x3, float y3, float z3, int r3, int g3, int b3, int a3) {
        // Front face
        vc.vertex(entry, x0, y0, z0).color(r0, g0, b0, a0);
        vc.vertex(entry, x1, y1, z1).color(r1, g1, b1, a1);
        vc.vertex(entry, x2, y2, z2).color(r2, g2, b2, a2);
        vc.vertex(entry, x3, y3, z3).color(r3, g3, b3, a3);
        // Back face (prevents back-face culling from any camera orbit angle)
        vc.vertex(entry, x3, y3, z3).color(r3, g3, b3, a3);
        vc.vertex(entry, x2, y2, z2).color(r2, g2, b2, a2);
        vc.vertex(entry, x1, y1, z1).color(r1, g1, b1, a1);
        vc.vertex(entry, x0, y0, z0).color(r0, g0, b0, a0);
    }
}
