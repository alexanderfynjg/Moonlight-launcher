package site.minevex.client;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.CameraType;
import net.minecraft.client.renderer.rendertype.RenderType;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.AABB;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import net.minecraft.util.Mth;
import org.joml.Vector3f;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

public class MinevexClientMod implements ClientModInitializer {
    public static final MinevexHudConfig CONFIG = new MinevexHudConfig();
    public static volatile boolean IN_LIGHTMAP_UPDATE = false;

    private static final KeyMapping.Category MINEVEX_CATEGORY =
            KeyMapping.Category.register(Identifier.fromNamespaceAndPath("minevex-client", "client"));

    private static final RenderType HITBOX_LAYER = RenderTypes.lines(); /*
            "minevex_hitbox",
            */

    private static final EquipmentSlot[] ARMOR_SLOTS = new EquipmentSlot[]{
            EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET
    };

    private static final EquipmentSlot[] INV_EQUIP_SLOTS = new EquipmentSlot[]{
            EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET, EquipmentSlot.OFFHAND
    };

    // Live PvP Combat & Optimization runtime trackers
    private static LivingEntity lastTargetEntity = null;
    private static long lastTargetSeenMs = 0L;
    private static float displayedTargetHp = 20.0F;
    private static double lastReachBlocks = 0.0;
    private static long lastReachMs = 0L;
    private static int comboCount = 0;
    private static long lastComboHitMs = 0L;
    private static int lastPlayerHurtTime = 0;
    private static double playerSpeedBps = 0.0;
    private static double prevSpeedX = Double.NaN;
    private static double prevSpeedZ = Double.NaN;
    private static long lastAutoGcMs = 0L;
    private static boolean sneakToggledOn = false;
    private static boolean prevSneakKeyDown = false;

    private static KeyMapping openHudKey;
    private static KeyMapping openSettingsKey;
    private static KeyMapping toggleSprintKey;
    private static KeyMapping fullbrightKey;
    private static KeyMapping zoomKey;
    private static KeyMapping freelookKey;
    private static KeyMapping stopwatchResetKey;

    private static final Deque<Long> leftClicks = new ArrayDeque<>();
    private static final Deque<Long> rightClicks = new ArrayDeque<>();
    private static boolean prevLeftDown = false;
    private static boolean prevRightDown = false;
    private static boolean prevOpenHudDown = false;

    private static final long SESSION_START = System.currentTimeMillis();
    private static long stopwatchStart = SESSION_START;
    private static double distanceTravelled = 0.0;
    private static Vec3 lastTrackedPos = null;
    private static boolean zoomHeld = false;

    // Freelook keeps a camera rotation that is completely detached from the player's yaw/pitch.
    private static float freelookYaw = 0.0F;
    private static float freelookPitch = 0.0F;
    private static boolean freelookRotationReady = false;
    private static CameraType perspectiveBeforeFreelook = null;

    // Shared between TitleScreen (drag start) and Screen (drag release). Screen-level injection is
    // required because TitleScreen does not declare mouseReleased itself on MC 26.3.
    public static volatile boolean titleSkinDragging = false;
    public static volatile long titleSkinLastMoveMs = 0L;

    public static boolean isZoomHeld() {
        return zoomHeld;
    }

    public static void sendClientNotice(Minecraft client, String msg) {
        if (client != null && client.player != null) {
            client.player.sendOverlayMessage(Component.literal("§d§lMinevex §8| §f" + msg));
        }
    }

    /**
     * Freelook is only meaningful while a world is loaded and the player exists. Every
     * consumer (mouse capture and camera override) goes through this guard so a stale
     * config value can never affect menus, panoramas or a dead/disconnected client.
     */
    public static boolean isFreelookActive() {
        Minecraft client = Minecraft.getInstance();
        return CONFIG.freelook && client != null && client.player != null
                && client.level != null && !client.player.isDeadOrDying();
    }

    /** Enables or disables detached-camera freelook, preserving the user's perspective choice. */
    public static void setFreelook(boolean enabled, Minecraft client) {
        CONFIG.freelook = enabled;
        if (enabled) {
            freelookRotationReady = false;
            if (client != null && client.player != null) {
                freelookYaw = client.player.getYRot();
                freelookPitch = client.player.getXRot();
                freelookRotationReady = true;
                if (client.options != null) {
                    if (perspectiveBeforeFreelook == null) {
                        perspectiveBeforeFreelook = client.options.getCameraType();
                    }
                    // Freelook is a third-person view: the camera sits behind the
                    // player while its rotation stays detached from the player.
                    client.options.setCameraType(CameraType.THIRD_PERSON_BACK);
                }
            }
        } else {
            freelookRotationReady = false;
            if (client != null && client.options != null && perspectiveBeforeFreelook != null) {
                client.options.setCameraType(perspectiveBeforeFreelook);
                perspectiveBeforeFreelook = null;
            }
        }
        CONFIG.save();
    }

    /** Applies already sensitivity-scaled mouse deltas to the detached camera only. */
    public static void rotateFreelook(double lookX, double lookY) {
        if (!isFreelookActive()) return;
        if (!freelookRotationReady) {
            Minecraft client = Minecraft.getInstance();
            if (client != null && client.player != null) {
                freelookYaw = client.player.getYRot();
                freelookPitch = client.player.getXRot();
            }
            freelookRotationReady = true;
        }
        // Matches ClientPlayer.changeLookDirection, scaled by the freelook tool's sensitivity.
        float sensitivity = Math.max(0.1F, Math.min(5.0F, CONFIG.toolSettings.freelookSensitivity));
        freelookPitch = Mth.clamp(freelookPitch + (float) lookY * 0.15F * sensitivity, -90.0F, 90.0F);
        freelookYaw = Mth.wrapDegrees(freelookYaw + (float) lookX * 0.15F * sensitivity);
    }

    /** Seeds the detached rotation from the camera vanilla just produced for the player. */
    public static void initFreelookRotation(float yaw, float pitch) {
        if (freelookRotationReady) return;
        freelookYaw = yaw;
        freelookPitch = pitch;
        freelookRotationReady = true;
    }

    /** Lazily seeds from the player when a saved config starts with Freelook already enabled. */
    private static void ensureFreelookRotation() {
        if (freelookRotationReady) return;
        Minecraft client = Minecraft.getInstance();
        if (client == null || client.player == null) return;
        freelookYaw = client.player.getYRot();
        freelookPitch = client.player.getXRot();
        freelookRotationReady = true;
    }

    public static float getFreelookYaw() {
        ensureFreelookRotation();
        return freelookYaw;
    }

    public static float getFreelookPitch() {
        ensureFreelookRotation();
        return freelookPitch;
    }

    @Override
    public void onInitializeClient() {
        CONFIG.load();

        openHudKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.minevex.hud",
                InputConstants.Type.KEYBOARD,
                InputConstants.KEY_RSHIFT,
                MINEVEX_CATEGORY
        ));

        openSettingsKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.minevex.settings",
                InputConstants.Type.KEYBOARD,
                InputConstants.KEY_RCONTROL,
                MINEVEX_CATEGORY
        ));

        toggleSprintKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.minevex.togglesprint",
                InputConstants.Type.KEYBOARD,
                InputConstants.KEY_I,
                MINEVEX_CATEGORY
        ));

        fullbrightKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.minevex.fullbright",
                InputConstants.Type.KEYBOARD,
                InputConstants.KEY_G,
                MINEVEX_CATEGORY
        ));

        zoomKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.minevex.zoom",
                InputConstants.Type.KEYBOARD,
                InputConstants.KEY_Z,
                MINEVEX_CATEGORY
        ));

        freelookKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.minevex.perspective",
                InputConstants.Type.KEYBOARD,
                InputConstants.KEY_F6,
                MINEVEX_CATEGORY
        ));

        stopwatchResetKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.minevex.stopwatchreset",
                InputConstants.Type.KEYBOARD,
                InputConstants.KEY_F7,
                MINEVEX_CATEGORY
        ));

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            boolean rShiftDown = InputConstants.isKeyDown(InputConstants.KEY_RSHIFT);
            boolean rShiftJustPressed = rShiftDown && !prevOpenHudDown;
            prevOpenHudDown = rShiftDown;

            if ((openHudKey.consumeClick() || rShiftJustPressed) && client.gui.screen() == null) {
                client.gui.setScreen(new MinevexHudScreen(CONFIG, null, true));
            }
            if (openSettingsKey.consumeClick() && client.gui.screen() == null) {
                client.gui.setScreen(new MinevexToolsScreen(CONFIG, null));
            }
            if (toggleSprintKey.consumeClick()) {
                CONFIG.toggleSprint = !CONFIG.toggleSprint;
                MinevexHudConfig.HudModule ts = CONFIG.modules.get("toggle-sprint");
                if (ts != null) ts.enabled = CONFIG.toggleSprint;
                CONFIG.save();
                sendClientNotice(client, "Toggle Sprint " + (CONFIG.toggleSprint ? "§aON" : "§7OFF"));
            }
            if (fullbrightKey.consumeClick()) {
                CONFIG.fullbright = !CONFIG.fullbright;
                CONFIG.save();
                sendClientNotice(client, "Fullbright " + (CONFIG.fullbright ? "§aON" : "§7OFF"));
            }
            if (CONFIG.freelookHold) {
                // Hold mode: Freelook is active only while the bound key is held.
                boolean wantFreelook = freelookKey.isDown();
                if (CONFIG.freelook != wantFreelook) {
                    setFreelook(wantFreelook, client);
                    sendClientNotice(client, "Freelook " + (CONFIG.freelook ? "§aON" : "§7OFF"));
                }
            } else if (freelookKey.consumeClick()) {
                // Toggle mode: one key press turns Freelook on, another turns it off.
                setFreelook(!CONFIG.freelook, client);
                sendClientNotice(client, "Freelook " + (CONFIG.freelook ? "§aON" : "§7OFF"));
            }
            if (stopwatchResetKey.consumeClick()) {
                stopwatchStart = System.currentTimeMillis();
                sendClientNotice(client, "Stopwatch reset.");
            }

            zoomHeld = CONFIG.zoom && zoomKey.isDown();

            if (isFreelookActive() && client.options != null) {
                // A config restored as enabled never went through setFreelook, so
                // capture its perspective here before forcing third person.
                if (perspectiveBeforeFreelook == null) {
                    perspectiveBeforeFreelook = client.options.getCameraType();
                }
                if (client.options.getCameraType() != CameraType.THIRD_PERSON_BACK) {
                    client.options.setCameraType(CameraType.THIRD_PERSON_BACK);
                }
            }

            if (CONFIG.toggleSprint && client.player != null && client.options.keyUp.isDown() && !client.player.isShiftKeyDown()) {
                client.player.setSprinting(true);
            }
            if (CONFIG.toggleSneak && client.player != null && client.gui.screen() == null) {
                boolean rawSneak = client.options.keyShift.isDown();
                if (rawSneak && !prevSneakKeyDown) {
                    sneakToggledOn = !sneakToggledOn;
                }
                prevSneakKeyDown = rawSneak;
                if (sneakToggledOn) {
                    client.options.keyShift.setDown(true);
                }
            } else {
                sneakToggledOn = false;
                prevSneakKeyDown = false;
            }

            trackSession(client);
            trackCombatAndPerf(client);
            MinevexAuraRenderer.tickAuraParticles(client);
            MinevexDiscordRpc.onClientTick(client);
            MinevexClientPresence.onClientTick(client);

            long now = System.currentTimeMillis();
            if (client.mouseHandler != null) {
                boolean lDown = client.mouseHandler.isLeftPressed();
                boolean rDown = client.mouseHandler.isRightPressed();
                if (lDown && !prevLeftDown) leftClicks.addLast(now);
                if (rDown && !prevRightDown) rightClicks.addLast(now);
                prevLeftDown = lDown;
                prevRightDown = rDown;
            }
            long cpsWindow = Math.max(250L, Math.min(5000L, (long) CONFIG.toolSettings.cpsWindowMs));
            while (!leftClicks.isEmpty() && now - leftClicks.peekFirst() > cpsWindow) leftClicks.removeFirst();
            while (!rightClicks.isEmpty() && now - rightClicks.peekFirst() > cpsWindow) rightClicks.removeFirst();
        });

        MinevexNativeEngine.initAndApply(CONFIG.rustNativeBoost);
        MinevexDiscordRpc.start(CONFIG.discordRpc);
        MinevexClientPresence.start();
        LevelRenderEvents.COLLECT_SUBMITS.register(MinevexClientMod::renderHitboxes);
        LevelRenderEvents.COLLECT_SUBMITS.register(MinevexAuraRenderer::render);

        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("minevex-client", "hud"), (drawContext, tickCounter) -> {
            Minecraft client = Minecraft.getInstance();
            recordMobileDisplayAndFrameDiagnostics(client);
            if (client.gui.screen() instanceof MinevexHudScreen
                    || client.gui.screen() instanceof MinevexToolsScreen) {
                return;
            }
            renderHudModules(drawContext, client, false);
        });
    }

    private static boolean mobileRefreshPatched = false;
    private static long diagLastFrameNs = 0L;
    private static long diagWindowStartNs = 0L;
    private static int diagFrames = 0;
    private static long diagSumFrameNs = 0L;
    private static long diagMinFrameNs = Long.MAX_VALUE;
    private static long diagMaxFrameNs = 0L;

    /**
     * Emits genuine System.nanoTime() frame-time diagnostics on mobile (MC 26.3 uses SDL3 directly).
     */
    private static void recordMobileDisplayAndFrameDiagnostics(Minecraft client) {
        String hzProp = System.getProperty("minevex.display.refreshRate");
        if (hzProp == null || hzProp.isEmpty() || client == null || client.options == null) return;
        int targetHz = 60;
        try { targetHz = Math.max(60, Integer.parseInt(hzProp.trim())); } catch (Throwable ignored) {}

        if (!mobileRefreshPatched) {
            mobileRefreshPatched = true;
            boolean vsyncOn = Boolean.TRUE.equals(client.options.enableVsync().get());
            System.out.println("[FPS_DIAG] SDL3 display sync: displayHz=" + targetHz
                    + " vsync=" + vsyncOn
                    + " maxFps=" + client.options.framerateLimit().get()
                    + " renderer=" + System.getProperty("minevex.renderer.resolved", "auto")
                    + " surface=" + System.getProperty("minevex.surface.mode", "surfaceview"));
        }

        long nowNs = System.nanoTime();
        if (diagWindowStartNs == 0L) {
            diagWindowStartNs = nowNs;
            diagLastFrameNs = nowNs;
            return;
        }
        long dtNs = nowNs - diagLastFrameNs;
        diagLastFrameNs = nowNs;
        if (dtNs > 0L && dtNs < 2_000_000_000L) {
            diagFrames++;
            diagSumFrameNs += dtNs;
            if (dtNs < diagMinFrameNs) diagMinFrameNs = dtNs;
            if (dtNs > diagMaxFrameNs) diagMaxFrameNs = dtNs;
        }
        long elapsedNs = nowNs - diagWindowStartNs;
        if (elapsedNs >= 10_000_000_000L && diagFrames > 0) {
            double measuredFps = (diagFrames * 1_000_000_000.0) / elapsedNs;
            double avgMs = (diagSumFrameNs / (double) diagFrames) / 1_000_000.0;
            double minMs = diagMinFrameNs / 1_000_000.0;
            double maxMs = diagMaxFrameNs / 1_000_000.0;
            boolean vsyncOn = Boolean.TRUE.equals(client.options.enableVsync().get());
            System.out.printf(java.util.Locale.US,
                    "[FPS_DIAG] measuredFps=%.1f mcFps=%d avgFrameMs=%.2f minFrameMs=%.2f maxFrameMs=%.2f displayHz=%d vsync=%s maxFps=%d renderer=%s surface=%s%n",
                    measuredFps, client.getFps(), avgMs, minMs, maxMs, targetHz,
                    vsyncOn, client.options.framerateLimit().get(),
                    System.getProperty("minevex.renderer.resolved", "auto"),
                    System.getProperty("minevex.surface.mode", "surfaceview"));
            diagWindowStartNs = nowNs;
            diagFrames = 0;
            diagSumFrameNs = 0L;
            diagMinFrameNs = Long.MAX_VALUE;
            diagMaxFrameNs = 0L;
        }
    }

    private static int savedFocusedMaxFps = -1;

    private static void applyDynamicFps(Minecraft client) {
        if (client == null || client.options == null) return;
        if (!CONFIG.dynamicFps) {
            if (savedFocusedMaxFps > 0) {
                client.options.framerateLimit().set(savedFocusedMaxFps);
                savedFocusedMaxFps = -1;
            }
            return;
        }
        boolean focused = client.isWindowActive();
        if (!focused) {
            int current = client.options.framerateLimit().get();
            if (savedFocusedMaxFps < 0 && current > 20) {
                savedFocusedMaxFps = current;
                client.options.framerateLimit().set(20);
            }
        } else if (savedFocusedMaxFps > 0) {
            client.options.framerateLimit().set(savedFocusedMaxFps);
            savedFocusedMaxFps = -1;
        }
    }

    private static void trackSession(Minecraft client) {
        applyDynamicFps(client);
        if (client.player == null || client.level == null) {
            lastTrackedPos = null;
            return;
        }
        Vec3 pos = client.player.position();
        if (lastTrackedPos != null && !client.player.isDeadOrDying()) {
            double dx = pos.x - lastTrackedPos.x;
            double dy = pos.y - lastTrackedPos.y;
            double dz = pos.z - lastTrackedPos.z;
            double d = Math.sqrt(dx * dx + dy * dy + dz * dz);
            if (d > 0.0 && d < 20.0) distanceTravelled += d;
        }
        lastTrackedPos = pos;
    }

    // Cosmetic aura rendering moved to MinevexAuraRenderer (Lunar-style glowing side particles + emissive ribbons).

    private static void renderHitboxes(LevelRenderContext context) {
        if (!CONFIG.hitboxes) return;
        Minecraft client = Minecraft.getInstance();
        if (client.level == null || client.player == null) return;
        Vec3 cam = client.gameRenderer.mainCamera().position();
        PoseStack matrices = new PoseStack();
        matrices.translate(-cam.x, -cam.y, -cam.z);
        int maxDistance = Math.max(0, Math.min(256, CONFIG.toolSettings.hitboxMaxDistance));
        double maxDistSq = maxDistance > 0 ? (double) maxDistance * maxDistance : -1.0;
        Vec3 origin = client.player.position();
        context.submitNodeCollector().submitCustomGeometry(matrices, HITBOX_LAYER, (entry, consumer) -> {
            for (Entity entity : client.level.entitiesForRendering()) {
                if (entity == client.player) continue;
                if (maxDistSq > 0.0) {
                    Vec3 at = entity.position();
                    double dx = at.x - origin.x, dy = at.y - origin.y, dz = at.z - origin.z;
                    if (dx * dx + dy * dy + dz * dz > maxDistSq) continue;
                }
                boolean isPlayer = entity instanceof net.minecraft.world.entity.player.Player;
                boolean isLiving = entity instanceof net.minecraft.world.entity.LivingEntity;
                int r = isPlayer ? 0xC0 : (isLiving ? 0x22 : 0xFB);
                int g = isPlayer ? 0x84 : (isLiving ? 0xE5 : 0xBF);
                int b = isPlayer ? 0xFC : (isLiving ? 0xFF : 0x24);
                AABB box = entity.getBoundingBox();
                drawBoxColored(entry, consumer, box, r, g, b, 0xFF);
                if (CONFIG.hitboxEyeLevel && isLiving) {
                    float eyeY = (float) (box.minY + entity.getEyeHeight());
                    float x0 = (float) box.minX, x1 = (float) box.maxX;
                    float z0 = (float) box.minZ, z1 = (float) box.maxZ;
                    line(entry, consumer, x0, eyeY, z0, x1, eyeY, z0, 0xFB, 0x71, 0x85, 0xFF);
                    line(entry, consumer, x1, eyeY, z0, x1, eyeY, z1, 0xFB, 0x71, 0x85, 0xFF);
                    line(entry, consumer, x1, eyeY, z1, x0, eyeY, z1, 0xFB, 0x71, 0x85, 0xFF);
                    line(entry, consumer, x0, eyeY, z1, x0, eyeY, z0, 0xFB, 0x71, 0x85, 0xFF);
                }
                if (CONFIG.hitboxLookVector && isLiving) {
                    Vec3 look = entity.getViewVector(1.0F);
                    float cx = (float) ((box.minX + box.maxX) * 0.5);
                    float cy = (float) (box.minY + entity.getEyeHeight());
                    float cz = (float) ((box.minZ + box.maxZ) * 0.5);
                    line(entry, consumer, cx, cy, cz,
                            cx + (float) look.x * 2.0F,
                            cy + (float) look.y * 2.0F,
                            cz + (float) look.z * 2.0F,
                            0x38, 0xBD, 0xF8, 0xFF);
                }
            }
        });
    }

    private static void drawBoxColored(PoseStack.Pose entry, VertexConsumer consumer, AABB box, int r, int g, int b, int a) {
        float x0 = (float) box.minX, y0 = (float) box.minY, z0 = (float) box.minZ;
        float x1 = (float) box.maxX, y1 = (float) box.maxY, z1 = (float) box.maxZ;
        line(entry, consumer, x0, y0, z0, x1, y0, z0, r, g, b, a);
        line(entry, consumer, x1, y0, z0, x1, y0, z1, r, g, b, a);
        line(entry, consumer, x1, y0, z1, x0, y0, z1, r, g, b, a);
        line(entry, consumer, x0, y0, z1, x0, y0, z0, r, g, b, a);
        line(entry, consumer, x0, y1, z0, x1, y1, z0, r, g, b, a);
        line(entry, consumer, x1, y1, z0, x1, y1, z1, r, g, b, a);
        line(entry, consumer, x1, y1, z1, x0, y1, z1, r, g, b, a);
        line(entry, consumer, x0, y1, z1, x0, y1, z0, r, g, b, a);
        line(entry, consumer, x0, y0, z0, x0, y1, z0, r, g, b, a);
        line(entry, consumer, x1, y0, z0, x1, y1, z0, r, g, b, a);
        line(entry, consumer, x1, y0, z1, x1, y1, z1, r, g, b, a);
        line(entry, consumer, x0, y0, z1, x0, y1, z1, r, g, b, a);
    }

    private static void line(PoseStack.Pose entry, VertexConsumer consumer,
                             float x0, float y0, float z0, float x1, float y1, float z1,
                             int r, int g, int b, int a) {
        // RenderPipelines.LINES uses POSITION_COLOR_NORMAL_LINE_WIDTH. Vanilla's
        // VertexRendering.drawOutline supplies all four elements per vertex; do the same
        // here instead of writing only position + color (which throws on draw).
        Vector3f direction = new Vector3f(x1 - x0, y1 - y0, z1 - z0).normalize();
        consumer.addVertex(entry, x0, y0, z0).setColor(r, g, b, a)
                .setNormal(entry, direction).setLineWidth(1.0F);
        consumer.addVertex(entry, x1, y1, z1).setColor(r, g, b, a)
                .setNormal(entry, direction).setLineWidth(1.0F);
    }

    /** Soft 2px-rounded border so panels and cards do not have sharp corners. */
    public static void drawRectBorder(GuiGraphicsExtractor ctx, int x, int y, int w, int h, int color) {
        ctx.fill(x + 2, y, x + w - 2, y + 1, color);
        ctx.fill(x + 2, y + h - 1, x + w - 2, y + h, color);
        ctx.fill(x, y + 2, x + 1, y + h - 2, color);
        ctx.fill(x + w - 1, y + 2, x + w, y + h - 2, color);
        ctx.fill(x + 1, y + 1, x + 2, y + 2, color);
        ctx.fill(x + w - 2, y + 1, x + w - 1, y + 2, color);
        ctx.fill(x + 1, y + h - 2, x + 2, y + h - 1, color);
        ctx.fill(x + w - 2, y + h - 2, x + w - 1, y + h - 1, color);
    }

    /** Exact scaled pixel [width, height] for a HUD widget, used by drag outlines and editor hitboxes. */
    public static int[] getWidgetSize(Minecraft client, String id, boolean preview) {
        int[] base = getBaseWidgetSize(client, id, preview);
        MinevexHudConfig.HudModule m = CONFIG.modules.get(id);
        float scale = m == null ? 1.0f : m.scale;
        return new int[]{
                Math.max(1, Math.round(base[0] * scale)),
                Math.max(1, Math.round(base[1] * scale))
        };
    }

    private static int[] getBaseWidgetSize(Minecraft client, String id, boolean preview) {
        if (client == null || client.font == null) return new int[]{80, 15};
        switch (id) {
            case "fps": {
                String v = String.valueOf(client.getFps());
                int labelW = CONFIG.toolSettings.fpsShowLabel ? client.font.width("FPS") : 0;
                return new int[]{labelW + client.font.width(v) + 16, 15};
            }
            case "cps": {
                String v = leftClicks.size() + " | " + rightClicks.size();
                return new int[]{client.font.width("CPS") + client.font.width(v) + 16, 15};
            }
            case "server": {
                ServerData info = client.getCurrentServer();
                String rawAddr = (info != null && info.ip != null && !info.ip.isEmpty()) ? info.ip : "mc.minevex.site";
                String host = rawAddr;
                String port = "25565";
                int colon = rawAddr.lastIndexOf(':');
                if (colon > 0 && colon < rawAddr.length() - 1) {
                    host = rawAddr.substring(0, colon);
                    port = rawAddr.substring(colon + 1);
                }
                String l1 = info != null ? host : (preview ? "mc.minevex.site" : "Singleplayer");
                String l2 = serverLine2(client, port, preview);
                int w = Math.max(client.font.width(l1), client.font.width(l2)) + 34;
                return new int[]{w, 28};
            }
            case "coords": {
                String val = getCoordsText(client);
                return new int[]{client.font.width("XYZ") + client.font.width(val) + 16, 15};
            }
            case "keystrokes":
                return new int[]{72, CONFIG.toolSettings.keystrokesShowMouse ? 68 : 52};
            case "armor": {
                int count = 0;
                if (client.player != null) {
                    for (EquipmentSlot s : ARMOR_SLOTS) {
                        if (!client.player.getItemBySlot(s).isEmpty()) count++;
                    }
                }
                if (count == 0 && preview) return new int[]{64, 15};
                return new int[]{54, Math.max(15, count * 19)};
            }
            case "inventory": {
                int w = 172;
                int h = CONFIG.inventoryShowArmor ? 104 : 74;
                return new int[]{w, h};
            }
            case "toggle-sprint":
                return new int[]{client.font.width("SPRINT") + client.font.width("Toggled") + 16, 15};
            case "potions": {
                int rows = preview ? 2 : getActiveEffects(client).size();
                rows = Math.max(1, Math.min(potionsRowLimit(), rows));
                return new int[]{132, rows * 15};
            }
            case "stopwatch":
                return new int[]{client.font.width("TIME") + client.font.width(formatStopwatch(0)) + 16, 15};
            case "session-stats": {
                String longest = "DIST  0m";
                return new int[]{client.font.width(longest) + 34, sessionPanelHeight()};
            }
            case "crosshair": {
                int size = Math.max(20, crosshairLength() * 2 + 2);
                return new int[]{size, size};
            }
            case "health-indicator":
                return new int[]{156, 36};
            case "compass":
                return new int[]{126, 16};
            default:
                return new int[]{80, 15};
        }
    }

    private static int potionsRowLimit() {
        return Math.max(1, Math.min(12, CONFIG.toolSettings.potionsMaxRows));
    }

    private static int crosshairLength() {
        return Math.max(2, Math.min(12, CONFIG.toolSettings.crosshairLength));
    }

    private static int sessionPanelHeight() {
        return CONFIG.toolSettings.sessionShowDistance ? 42 : 30;
    }

    /** Second server-panel line. The ping value is omitted when its tool setting is off. */
    private static String serverLine2(Minecraft client, String port, boolean preview) {
        ServerData info = client.getCurrentServer();
        if (!CONFIG.toolSettings.serverShowPing) {
            return info != null ? "Port " + port : (preview ? "Port 25565" : "Local World");
        }
        int ping = getPing(client);
        return info != null ? "Port " + port + " | " + ping + "ms"
                : (preview ? "Port 25565 | 24ms" : "Local World");
    }

    private static int getPing(Minecraft client) {
        if (client.getConnection() != null && client.player != null) {
            PlayerInfo entry = client.getConnection().getPlayerInfo(client.player.getUUID());
            if (entry != null) return entry.getLatency();
        }
        return 0;
    }

    // Zero-allocation HUD string caches (avoids String.format GC pressure at 240+ FPS)
    private static int cachedCoordX = Integer.MIN_VALUE;
    private static int cachedCoordY = Integer.MIN_VALUE;
    private static int cachedCoordZ = Integer.MIN_VALUE;
    private static Direction cachedCoordDir = null;
    private static boolean cachedCoordFacing = true;
    private static String cachedCoordStr = "124 64 -88 (N)";
    private static long cachedTimeSec = -1L;
    private static String cachedTimeStr = "00:00";
    private static long cachedSwSec = -1L;
    private static boolean cachedSwHours = false;
    private static String cachedSwStr = "00:00";

    private static String getCoordsText(Minecraft client) {
        if (client.player != null) {
            int px = (int) client.player.getX();
            int py = (int) client.player.getY();
            int pz = (int) client.player.getZ();
            boolean showFacing = CONFIG.toolSettings.coordsShowFacing;
            Direction dir = showFacing ? client.player.getDirection() : null;
            if (px != cachedCoordX || py != cachedCoordY || pz != cachedCoordZ
                    || dir != cachedCoordDir || showFacing != cachedCoordFacing) {
                cachedCoordX = px;
                cachedCoordY = py;
                cachedCoordZ = pz;
                cachedCoordDir = dir;
                cachedCoordFacing = showFacing;
                StringBuilder sb = new StringBuilder(24);
                sb.append(px).append(' ').append(py).append(' ').append(pz);
                if (showFacing && dir != null) {
                    sb.append(" (").append(Character.toUpperCase(dir.getSerializedName().charAt(0))).append(')');
                }
                cachedCoordStr = sb.toString();
            }
            return cachedCoordStr;
        }
        return CONFIG.toolSettings.coordsShowFacing ? "124 64 -88 (N)" : "124 64 -88";
    }

    private static void appendTwoDigits(StringBuilder sb, long val) {
        if (val < 10) sb.append('0');
        sb.append(val);
    }

    private static String formatTime(long millis) {
        long seconds = Math.max(0L, millis / 1000L);
        if (seconds != cachedTimeSec) {
            cachedTimeSec = seconds;
            StringBuilder sb = new StringBuilder(8);
            appendTwoDigits(sb, seconds / 60L);
            sb.append(':');
            appendTwoDigits(sb, seconds % 60L);
            cachedTimeStr = sb.toString();
        }
        return cachedTimeStr;
    }

    /** Stopwatch can optionally show an hours field; session time keeps its compact form. */
    private static String formatStopwatch(long millis) {
        long seconds = Math.max(0L, millis / 1000L);
        boolean showHours = CONFIG.toolSettings.stopwatchShowHours;
        if (seconds != cachedSwSec || showHours != cachedSwHours) {
            cachedSwSec = seconds;
            cachedSwHours = showHours;
            long mins = seconds / 60L;
            long secs = seconds % 60L;
            StringBuilder sb = new StringBuilder(10);
            if (showHours) {
                appendTwoDigits(sb, mins / 60L);
                sb.append(':');
                appendTwoDigits(sb, mins % 60L);
                sb.append(':');
                appendTwoDigits(sb, secs);
            } else {
                appendTwoDigits(sb, mins);
                sb.append(':');
                appendTwoDigits(sb, secs);
            }
            cachedSwStr = sb.toString();
        }
        return cachedSwStr;
    }

    private static String formatDistance(double metres) {
        if (metres >= 1000.0) {
            long hundredths = Math.round(metres / 10.0);
            return (hundredths / 100L) + "." + (hundredths % 100L < 10 ? "0" : "") + (hundredths % 100L) + "km";
        }
        return Math.round(metres) + "m";
    }

    private static List<MobEffectInstance> getActiveEffects(Minecraft client) {
        List<MobEffectInstance> out = new ArrayList<>();
        if (client.player != null) {
            out.addAll(client.player.getActiveEffects());
        }
        return out;
    }

    /** Module currently being drawn, used by the launcher style helpers below. */
    private static MinevexHudConfig.HudModule styledModule;

    private static void drawScaled(GuiGraphicsExtractor ctx, MinevexHudConfig.HudModule m, int x, int y, Runnable draw) {
        MinevexHudConfig.HudModule previous = styledModule;
        styledModule = m;
        ctx.pose().pushMatrix();
        ctx.pose().translate(x, y);
        ctx.pose().scale(m.scale, m.scale);
        try {
            draw.run();
        } finally {
            ctx.pose().popMatrix();
            styledModule = previous;
        }
    }

    private static int styledAlpha() {
        float opacity = styledModule == null ? 1.0f : styledModule.opacity;
        if (Float.isNaN(opacity)) opacity = 1.0f;
        return Math.max(0, Math.min(255, Math.round(opacity * 255f)));
    }

    /** Main text color chosen in the launcher HUD editor. */
    private static int styledText(int fallback) {
        int rgb = styledModule == null ? fallback : styledModule.color;
        return (styledAlpha() << 24) | (rgb & 0x00FFFFFF);
    }

    /** Keeps a widget's own color (ping, durability, badges) but applies its opacity. */
    private static int styledColor(int fallback) {
        return (styledAlpha() << 24) | (fallback & 0x00FFFFFF);
    }

    /** Optional launcher background box; original fills stay untouched when absent. */
    private static int styledBg(int fallback) {
        if (styledModule != null && styledModule.boxed && styledModule.bgColor != 0) {
            return (styledAlpha() << 24) | (styledModule.bgColor & 0x00FFFFFF);
        }
        return fallback;
    }

    public static void renderHudModules(GuiGraphicsExtractor ctx, Minecraft client, boolean preview) {
        if (client.font == null) return;
        int sw = client.getWindow().getGuiScaledWidth();
        int sh = client.getWindow().getGuiScaledHeight();

        MinevexHudConfig.HudModule fpsM = CONFIG.modules.get("fps");
        if (fpsM != null && fpsM.enabled) {
            drawScaled(ctx, fpsM, Math.round((fpsM.x / 100f) * sw), Math.round((fpsM.y / 100f) * sh),
                    () -> drawMetricChip(ctx, client, 0, 0, "FPS", String.valueOf(client.getFps()),
                            0xFFA855F7, CONFIG.toolSettings.fpsShowLabel));
        }

        MinevexHudConfig.HudModule cpsM = CONFIG.modules.get("cps");
        if (cpsM != null && cpsM.enabled) {
            drawScaled(ctx, cpsM, Math.round((cpsM.x / 100f) * sw), Math.round((cpsM.y / 100f) * sh),
                    () -> drawMetricChip(ctx, client, 0, 0, "CPS", leftClicks.size() + " | " + rightClicks.size(), 0xFF34D399, true));
        }

        MinevexHudConfig.HudModule srvM = CONFIG.modules.get("server");
        if (srvM != null && srvM.enabled) {
            drawScaled(ctx, srvM, Math.round((srvM.x / 100f) * sw), Math.round((srvM.y / 100f) * sh),
                    () -> drawServerPanel(ctx, client, preview));
        }

        MinevexHudConfig.HudModule coordM = CONFIG.modules.get("coords");
        if (coordM != null && coordM.enabled && (client.player != null || preview)) {
            drawScaled(ctx, coordM, Math.round((coordM.x / 100f) * sw), Math.round((coordM.y / 100f) * sh),
                    () -> drawMetricChip(ctx, client, 0, 0, "XYZ", getCoordsText(client), 0xFF38BDF8, true));
        }

        MinevexHudConfig.HudModule ksM = CONFIG.modules.get("keystrokes");
        if (ksM != null && ksM.enabled) {
            drawScaled(ctx, ksM, Math.round((ksM.x / 100f) * sw), Math.round((ksM.y / 100f) * sh),
                    () -> drawKeystrokes(ctx, client));
        }

        MinevexHudConfig.HudModule armorM = CONFIG.modules.get("armor");
        if (armorM != null && armorM.enabled) {
            drawScaled(ctx, armorM, Math.round((armorM.x / 100f) * sw), Math.round((armorM.y / 100f) * sh),
                    () -> drawArmor(ctx, client, preview));
        }

        MinevexHudConfig.HudModule invM = CONFIG.modules.get("inventory");
        if (invM != null && invM.enabled && (client.player != null || preview)) {
            drawScaled(ctx, invM, Math.round((invM.x / 100f) * sw), Math.round((invM.y / 100f) * sh),
                    () -> renderInventoryViewer(ctx, client, 0, 0, preview));
        }

        MinevexHudConfig.HudModule tsM = CONFIG.modules.get("toggle-sprint");
        if (tsM != null && tsM.enabled && CONFIG.toolSettings.sprintShowChip && (CONFIG.toggleSprint || preview)) {
            drawScaled(ctx, tsM, Math.round((tsM.x / 100f) * sw), Math.round((tsM.y / 100f) * sh),
                    () -> drawMetricChip(ctx, client, 0, 0, "SPRINT", "Toggled", 0xFF34D399, true));
        }

        MinevexHudConfig.HudModule potM = CONFIG.modules.get("potions");
        if (potM != null && potM.enabled && (client.player != null || preview)) {
            drawScaled(ctx, potM, Math.round((potM.x / 100f) * sw), Math.round((potM.y / 100f) * sh),
                    () -> drawPotions(ctx, client, preview));
        }

        MinevexHudConfig.HudModule swM = CONFIG.modules.get("stopwatch");
        if (swM != null && swM.enabled) {
            drawScaled(ctx, swM, Math.round((swM.x / 100f) * sw), Math.round((swM.y / 100f) * sh),
                    () -> drawMetricChip(ctx, client, 0, 0, "TIME",
                            formatStopwatch(System.currentTimeMillis() - stopwatchStart), 0xFF38BDF8, true));
        }

        MinevexHudConfig.HudModule ssM = CONFIG.modules.get("session-stats");
        if (ssM != null && ssM.enabled) {
            drawScaled(ctx, ssM, Math.round((ssM.x / 100f) * sw), Math.round((ssM.y / 100f) * sh),
                    () -> drawSessionStats(ctx, client));
        }

        MinevexHudConfig.HudModule chM = CONFIG.modules.get("crosshair");
        if (chM != null && chM.enabled) {
            // The crosshair is always anchored to the screen center, independent of editor coordinates.
            drawScaled(ctx, chM, sw / 2 - 10, sh / 2 - 10, () -> drawCustomCrosshair(ctx));
        }

        MinevexHudConfig.HudModule hiM = CONFIG.modules.get("health-indicator");
        if (hiM != null && hiM.enabled) {
            drawScaled(ctx, hiM, Math.round((hiM.x / 100f) * sw), Math.round((hiM.y / 100f) * sh),
                    () -> drawHealthIndicator(ctx, client, preview));
        }

        MinevexHudConfig.HudModule reachM = CONFIG.modules.get("reach");
        if (reachM != null && reachM.enabled) {
            long age = System.currentTimeMillis() - lastReachMs;
            String reachTxt = (age < 5000L && lastReachBlocks > 0.01)
                    ? String.format(java.util.Locale.ROOT, "%.2f b", lastReachBlocks)
                    : (preview ? "2.84 b" : "0.00 b");
            drawScaled(ctx, reachM, Math.round((reachM.x / 100f) * sw), Math.round((reachM.y / 100f) * sh),
                    () -> drawMetricChip(ctx, client, 0, 0, "REACH", reachTxt, 0xFFFBBF24, true));
        }

        MinevexHudConfig.HudModule comboM = CONFIG.modules.get("combo");
        if (comboM != null && comboM.enabled) {
            int shownCombo = (System.currentTimeMillis() - lastComboHitMs < 4000L) ? comboCount : 0;
            String comboTxt = preview ? "4 Hits" : (shownCombo == 1 ? "1 Hit" : shownCombo + " Hits");
            drawScaled(ctx, comboM, Math.round((comboM.x / 100f) * sw), Math.round((comboM.y / 100f) * sh),
                    () -> drawMetricChip(ctx, client, 0, 0, "COMBO", comboTxt, 0xFFFB7185, true));
        }

        MinevexHudConfig.HudModule totemM = CONFIG.modules.get("totems");
        if (totemM != null && totemM.enabled && (client.player != null || preview)) {
            int count = preview ? 3 : countPlayerItem(client, Items.TOTEM_OF_UNDYING);
            int acc = count > 0 ? 0xFFFBBF24 : 0xFFFB7185;
            String cntStr = "x" + count;
            drawScaled(ctx, totemM, Math.round((totemM.x / 100f) * sw), Math.round((totemM.y / 100f) * sh),
                    () -> {
                        int tw = client.font.width(cntStr);
                        int w = 24 + tw + 6;
                        int h = 20;
                        int bg = 0xCC0D1220;
                        ctx.fill(0, 0, w, h, bg);
                        ctx.fill(0, 0, 2, h, acc);
                        ctx.fill(0, 0, w, 1, 0x33FFFFFF);
                        ctx.fill(0, h - 1, w, h, 0x33000000);
                        ItemStack totemIcon = safePreviewStack(Items.TOTEM_OF_UNDYING, 1);
                        if (!totemIcon.isEmpty()) {
                            ctx.item(totemIcon, 4, 2);
                        } else {
                            ctx.text(client.font, "T", 8, 6, acc);
                        }
                        ctx.text(client.font, cntStr, 22, 6, acc);
                    });
        }

        MinevexHudConfig.HudModule arrowM = CONFIG.modules.get("arrows");
        if (arrowM != null && arrowM.enabled && (client.player != null || preview)) {
            int count = preview ? 64 : (countPlayerItem(client, Items.ARROW)
                    + countPlayerItem(client, Items.SPECTRAL_ARROW)
                    + countPlayerItem(client, Items.TIPPED_ARROW));
            drawScaled(ctx, arrowM, Math.round((arrowM.x / 100f) * sw), Math.round((arrowM.y / 100f) * sh),
                    () -> drawMetricChip(ctx, client, 0, 0, "ARROWS", String.valueOf(count), 0xFFE2E8F0, true));
        }

        MinevexHudConfig.HudModule pearlM = CONFIG.modules.get("pearls");
        if (pearlM != null && pearlM.enabled && (client.player != null || preview)) {
            int pCnt = preview ? 16 : countPlayerItem(client, Items.ENDER_PEARL);
            int gCnt = preview ? 8 : (countPlayerItem(client, Items.GOLDEN_APPLE)
                    + countPlayerItem(client, Items.ENCHANTED_GOLDEN_APPLE));
            drawScaled(ctx, pearlM, Math.round((pearlM.x / 100f) * sw), Math.round((pearlM.y / 100f) * sh),
                    () -> drawMetricChip(ctx, client, 0, 0, "PVP", pCnt + "P | " + gCnt + "G", 0xFFA855F7, true));
        }

        MinevexHudConfig.HudModule compM = CONFIG.modules.get("compass");
        if (compM != null && compM.enabled && (client.player != null || preview)) {
            drawScaled(ctx, compM, Math.round((compM.x / 100f) * sw), Math.round((compM.y / 100f) * sh),
                    () -> drawCompassBar(ctx, client, preview));
        }

        MinevexHudConfig.HudModule spdM = CONFIG.modules.get("speed");
        if (spdM != null && spdM.enabled && (client.player != null || preview)) {
            String spdTxt = preview ? "5.61 b/s" : String.format(java.util.Locale.ROOT, "%.2f b/s", playerSpeedBps);
            drawScaled(ctx, spdM, Math.round((spdM.x / 100f) * sw), Math.round((spdM.y / 100f) * sh),
                    () -> drawMetricChip(ctx, client, 0, 0, "SPEED", spdTxt, 0xFF38BDF8, true));
        }

        MinevexHudConfig.HudModule ramM = CONFIG.modules.get("ram");
        if (ramM != null && ramM.enabled) {
            Runtime rt = Runtime.getRuntime();
            long usedMb = Math.max(1L, (rt.totalMemory() - rt.freeMemory()) / (1024L * 1024L));
            long maxMb = Math.max(usedMb, rt.maxMemory() / (1024L * 1024L));
            int pct = (int) Math.min(100L, (usedMb * 100L) / Math.max(1L, maxMb));
            int acc = pct < 65 ? 0xFF34D399 : pct < 82 ? 0xFFFBBF24 : 0xFFFB7185;
            drawScaled(ctx, ramM, Math.round((ramM.x / 100f) * sw), Math.round((ramM.y / 100f) * sh),
                    () -> drawMetricChip(ctx, client, 0, 0, "RAM", pct + "% (" + usedMb + "MB)", acc, true));
        }

        MinevexHudConfig.HudModule acM = CONFIG.modules.get("attack-cooldown");
        if (acM != null && acM.enabled && (client.player != null || preview)) {
            drawScaled(ctx, acM, Math.round((acM.x / 100f) * sw), Math.round((acM.y / 100f) * sh),
                    () -> drawAttackCooldownBar(ctx, client, preview));
        }

        MinevexHudConfig.HudModule cryM = CONFIG.modules.get("crystals");
        if (cryM != null && cryM.enabled && (client.player != null || preview)) {
            int cCnt = preview ? 32 : countPlayerItem(client, Items.END_CRYSTAL);
            int oCnt = preview ? 64 : countPlayerItem(client, Items.OBSIDIAN);
            drawScaled(ctx, cryM, Math.round((cryM.x / 100f) * sw), Math.round((cryM.y / 100f) * sh),
                    () -> drawMetricChip(ctx, client, 0, 0, "CPVP", cCnt + "C | " + oCnt + "O", 0xFFC084FC, true));
        }

        MinevexHudConfig.HudModule bioM = CONFIG.modules.get("biome");
        if (bioM != null && bioM.enabled && (client.player != null || preview)) {
            String bioTxt = preview ? "Plains" : getCurrentBiomeName(client);
            drawScaled(ctx, bioM, Math.round((bioM.x / 100f) * sw), Math.round((bioM.y / 100f) * sh),
                    () -> drawMetricChip(ctx, client, 0, 0, "BIOME", bioTxt, 0xFF38BDF8, true));
        }

        MinevexHudConfig.HudModule clkM = CONFIG.modules.get("clock");
        if (clkM != null && clkM.enabled) {
            String timeTxt = new java.text.SimpleDateFormat("hh:mm a", java.util.Locale.US).format(new java.util.Date());
            drawScaled(ctx, clkM, Math.round((clkM.x / 100f) * sw), Math.round((clkM.y / 100f) * sh),
                    () -> drawMetricChip(ctx, client, 0, 0, "CLOCK", timeTxt, 0xFFA855F7, true));
        }

        MinevexHudConfig.HudModule ncM = CONFIG.modules.get("nether-coords");
        if (ncM != null && ncM.enabled && (client.player != null || preview)) {
            boolean inNether = !preview && client.level != null
                    && client.level.dimension().identifier().getPath().contains("nether");
            int nx = preview ? 15 : (inNether ? (int) Math.floor(client.player.getX() * 8.0) : (int) Math.floor(client.player.getX() / 8.0));
            int nz = preview ? -11 : (inNether ? (int) Math.floor(client.player.getZ() * 8.0) : (int) Math.floor(client.player.getZ() / 8.0));
            String lbl = inNether ? "OVERWORLD" : "NETHER";
            int acc = inNether ? 0xFF34D399 : 0xFFFB7185;
            drawScaled(ctx, ncM, Math.round((ncM.x / 100f) * sw), Math.round((ncM.y / 100f) * sh),
                    () -> drawMetricChip(ctx, client, 0, 0, lbl, nx + ", " + nz, acc, true));
        }
    }

    private static void drawAttackCooldownBar(GuiGraphicsExtractor ctx, Minecraft client, boolean preview) {
        float charge = preview ? 1.0F : (client.player != null ? client.player.getAttackStrengthScale(0.0F) : 1.0F);
        int pct = Math.round(Math.max(0.0F, Math.min(1.0F, charge)) * 100.0F);
        boolean ready = pct >= 99;
        int col = ready ? 0xFF34D399 : pct >= 60 ? 0xFFFBBF24 : 0xFFFB7185;
        int w = 74;
        int h = 16;
        ctx.fill(0, 0, w, h, styledBg(0xCC090B10));
        ctx.fill(0, 0, 2, h, styledColor(col));
        drawRectBorder(ctx, 0, 0, w, h, 0x26FFFFFF);
        ctx.text(client.font, ready ? "CRIT READY" : "CHARGE " + pct + "%", 6, 3, styledColor(col));
        ctx.fill(6, 12, w - 5, 14, 0xFF1E293B);
        int fw = Math.round((w - 11) * Math.max(0.0F, Math.min(1.0F, charge)));
        if (fw > 0) ctx.fill(6, 12, 6 + fw, 14, styledColor(col));
    }

    private static String getCurrentBiomeName(Minecraft client) {
        try {
            if (client.player == null || client.level == null) return "Unknown";
            var entry = client.level.getBiome(client.player.blockPosition());
            var keyOpt = entry.unwrapKey();
            if (keyOpt.isPresent()) {
                String path = keyOpt.get().identifier().getPath().replace('_', ' ');
                StringBuilder sb = new StringBuilder();
                boolean cap = true;
                for (int i = 0; i < path.length(); i++) {
                    char ch = path.charAt(i);
                    sb.append(cap ? Character.toUpperCase(ch) : ch);
                    cap = (ch == ' ');
                }
                return sb.toString();
            }
        } catch (Throwable ignored) {}
        return "Plains";
    }

    private static void trackCombatAndPerf(Minecraft client) {
        long now = System.currentTimeMillis();
        if (client.player == null || client.level == null) {
            lastTargetEntity = null;
            prevSpeedX = Double.NaN;
            prevSpeedZ = Double.NaN;
            return;
        }
        // Horizontal speed in blocks/sec (20 ticks/sec)
        double px = client.player.getX();
        double pz = client.player.getZ();
        if (!Double.isNaN(prevSpeedX)) {
            double dx = px - prevSpeedX;
            double dz = pz - prevSpeedZ;
            double instant = Math.sqrt(dx * dx + dz * dz) * 20.0;
            playerSpeedBps = playerSpeedBps * 0.65 + instant * 0.35;
        }
        prevSpeedX = px;
        prevSpeedZ = pz;

        // Reset combo if player took damage or timed out
        int hurt = client.player.hurtTime;
        if (hurt > lastPlayerHurtTime && hurt > 0) {
            comboCount = 0;
        }
        lastPlayerHurtTime = hurt;
        if (now - lastComboHitMs > 4000L) {
            comboCount = 0;
        }

        // Track aimed LivingEntity for Health Indicator
        HitResult hr = client.hitResult;
        LivingEntity aimed = null;
        if (hr != null && hr.getType() == HitResult.Type.ENTITY) {
            Entity ent = ((EntityHitResult) hr).getEntity();
            if (ent instanceof LivingEntity le && le != client.player && le.isAlive()) {
                aimed = le;
                lastTargetEntity = le;
                lastTargetSeenMs = now;
            }
        }
        if (lastTargetEntity != null && (!lastTargetEntity.isAlive() || lastTargetEntity.isRemoved() || now - lastTargetSeenMs > 4000L)) {
            lastTargetEntity = null;
        }

        // Detect melee attack hit on aimed entity for Reach & Combo tracking
        if (aimed != null && client.player.isSwinging() && now - lastReachMs > 200L) {
            Vec3 eye = client.player.getEyePosition();
            AABB b = aimed.getBoundingBox();
            double cx = Math.max(b.minX, Math.min(eye.x, b.maxX));
            double cy = Math.max(b.minY, Math.min(eye.y, b.maxY));
            double cz = Math.max(b.minZ, Math.min(eye.z, b.maxZ));
            double dist = eye.distanceTo(new Vec3(cx, cy, cz));
            if (dist <= 6.5) {
                lastReachBlocks = dist;
                lastReachMs = now;
                if (now - lastComboHitMs > 250L) {
                    comboCount++;
                    lastComboHitMs = now;
                }
            }
        }

        // Auto RAM Cleaner (only hints GC when heap > 86% and not mid-combat, max once per 20s)
        if (CONFIG.autoMemoryTrim && now - lastAutoGcMs > 20_000L && now - lastComboHitMs > 3000L) {
            Runtime rt = Runtime.getRuntime();
            long used = rt.totalMemory() - rt.freeMemory();
            long max = rt.maxMemory();
            if (max > 0 && (used * 100L) / max >= 86L) {
                lastAutoGcMs = now;
                System.gc();
            }
        }
    }

    private static int countPlayerItem(Minecraft client, Item item) {
        if (client.player == null) return 0;
        int total = 0;
        var inv = client.player.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack st = inv.getItem(i);
            if (!st.isEmpty() && st.is(item)) total += st.getCount();
        }
        ItemStack off = client.player.getOffhandItem();
        if (!off.isEmpty() && off.is(item)) total += off.getCount();
        return total;
    }

    private static void drawPixelHeart(GuiGraphicsExtractor ctx, int x, int y, int col) {
        ctx.fill(x + 1, y, x + 3, y + 1, col);
        ctx.fill(x + 4, y, x + 6, y + 1, col);
        ctx.fill(x, y + 1, x + 7, y + 3, col);
        ctx.fill(x + 1, y + 3, x + 6, y + 4, col);
        ctx.fill(x + 2, y + 4, x + 5, y + 5, col);
        ctx.fill(x + 3, y + 5, x + 4, y + 6, col);
    }

    private static void drawHealthIndicator(GuiGraphicsExtractor ctx, Minecraft client, boolean preview) {
        LivingEntity target = lastTargetEntity;
        if (target == null && !preview) return;
        String name = preview ? "Steve" : target.getName().getString();
        if (name.length() > 14) name = name.substring(0, 14);
        float hp = preview ? 15.5F : Math.max(0.0F, target.getHealth());
        float maxHp = preview ? 20.0F : Math.max(1.0F, target.getMaxHealth());
        float abs = preview ? 4.0F : Math.max(0.0F, target.getAbsorptionAmount());
        if (preview) {
            displayedTargetHp = hp;
        } else {
            displayedTargetHp += (hp - displayedTargetHp) * 0.25F;
            if (Math.abs(hp - displayedTargetHp) < 0.05F) displayedTargetHp = hp;
        }
        float ratio = Math.max(0.0F, Math.min(1.0F, displayedTargetHp / maxHp));
        int hpCol = ratio > 0.60F ? 0xFF34D399 : ratio > 0.30F ? 0xFFFBBF24 : 0xFFFB7185;
        String distStr = "";
        if (!preview && client.player != null) {
            distStr = String.format(java.util.Locale.ROOT, "%.1fm", client.player.distanceTo(target));
        } else if (preview) {
            distStr = "2.8m";
        }
        String hpText = String.format(java.util.Locale.ROOT, "%.1f / %.0f", hp, maxHp)
                + (abs > 0.05F ? String.format(java.util.Locale.ROOT, " +%.0f", abs) : "");

        int w = 156;
        int h = 36;
        ctx.fill(0, 0, w, h, styledBg(0xE00C0C10));
        ctx.fill(0, 0, 2, h, styledColor(hpCol));
        drawRectBorder(ctx, 0, 0, w, h, 0x26FFFFFF);

        // Enemy player head avatar on the left (24x24 face + hat overlay inside framed 26x26 box)
        int ax = 6;
        int ay = 5;
        ctx.fill(ax, ay, ax + 26, ay + 26, 0xFF17171D);
        drawRectBorder(ctx, ax, ay, 26, 26, 0x30FFFFFF);
        AbstractClientPlayer headPlayer = null;
        if (!preview && target instanceof AbstractClientPlayer) {
            headPlayer = (AbstractClientPlayer) target;
        } else if (preview && client.player instanceof AbstractClientPlayer) {
            headPlayer = client.player;
        }
        boolean drewHead = false;
        if (headPlayer != null && headPlayer.getSkin() != null && headPlayer.getSkin().body() != null) {
            try {
                Identifier skinTex = headPlayer.getSkin().body().texturePath();
                if (skinTex != null) {
                    ctx.blit(RenderPipelines.GUI_TEXTURED, skinTex, ax + 1, ay + 1, 8.0f, 8.0f, 24, 24, 8, 8, 64, 64, 0xFFFFFFFF);
                    ctx.blit(RenderPipelines.GUI_TEXTURED, skinTex, ax + 1, ay + 1, 40.0f, 8.0f, 24, 24, 8, 8, 64, 64, 0xFFFFFFFF);
                    drewHead = true;
                }
            } catch (Throwable ignored) {}
        }
        if (!drewHead) {
            ctx.fill(ax + 1, ay + 1, ax + 25, ay + 25, 0xFF23232D);
            String initial = name.isEmpty() ? "?" : name.substring(0, 1).toUpperCase(java.util.Locale.ROOT);
            int iw = client.font.width(initial);
            ctx.text(client.font, initial, ax + 13 - iw / 2, ay + 9, styledColor(hpCol));
        }

        int tx = 37;
        ctx.text(client.font, name, tx, 5, styledText(0xFFF8FAFC));
        int dw = client.font.width(distStr);
        ctx.text(client.font, distStr, w - dw - 6, 5, 0xFFA1A1AA);

        ctx.text(client.font, hpText, tx, 15, styledColor(hpCol));
        int hpW = client.font.width(hpText);
        drawPixelHeart(ctx, tx + hpW + 4, 16, styledColor(hpCol));

        int bx = tx;
        int by = 27;
        int bw = w - tx - 6;
        ctx.fill(bx, by, bx + bw, by + 4, 0xFF1F2430);
        int fillW = Math.max(0, Math.round(bw * ratio));
        if (fillW > 0) ctx.fill(bx, by, bx + fillW, by + 4, styledColor(hpCol));
        if (abs > 0.05F) {
            int absW = Math.min(bw, Math.round(bw * Math.min(1.0F, abs / maxHp)));
            ctx.fill(bx, by, bx + absW, by + 1, 0xFFFBBF24);
        }
    }

    private static void drawCompassBar(GuiGraphicsExtractor ctx, Minecraft client, boolean preview) {
        float yaw = preview ? 178.0F : (client.player != null ? Mth.wrapDegrees(client.player.getYRot()) : 0.0F);
        int deg = ((Math.round(yaw) % 360) + 360) % 360;
        String[] dirs = new String[]{"S", "SW", "W", "NW", "N", "NE", "E", "SE"};
        int idx = ((deg + 22) / 45) % 8;
        String left = dirs[(idx + 7) % 8];
        String mid = dirs[idx];
        String right = dirs[(idx + 1) % 8];
        String label = left + "   \u00B7   " + mid + " " + deg + "\u00B0   \u00B7   " + right;
        int w = Math.max(108, client.font.width(label) + 18);
        int h = 16;
        ctx.fill(0, 0, w, h, styledBg(0xCC090B10));
        ctx.fill(0, 0, w, 2, styledColor(0xFFA855F7));
        drawRectBorder(ctx, 0, 0, w, h, 0x28FFFFFF);
        ctx.centeredText(client.font, label, w / 2, 5, styledText(0xFFF8FAFC));
    }

    private static void drawServerPanel(GuiGraphicsExtractor ctx, Minecraft client, boolean preview) {
        ServerData info = client.getCurrentServer();
        String rawAddr = (info != null && info.ip != null && !info.ip.isEmpty())
                ? info.ip : "mc.minevex.site";
        String host = rawAddr;
        String port = "25565";
        int colon = rawAddr.lastIndexOf(':');
        if (colon > 0 && colon < rawAddr.length() - 1) {
            host = rawAddr.substring(0, colon);
            port = rawAddr.substring(colon + 1);
        }
        String line1 = info != null ? host : (preview ? "mc.minevex.site" : "Singleplayer");
        String line2 = serverLine2(client, port, preview);
        int ping = getPing(client);
        int pingCol = !CONFIG.toolSettings.serverShowPing ? 0xFFF8FAFC
                : ping < 90 ? 0xFF34D399 : ping < 180 ? 0xFFFBBF24 : 0xFFFB7185;

        int w = Math.max(client.font.width(line1), client.font.width(line2)) + 34;
        ctx.fill(0, 0, w, 28, styledBg(0xCC090B10));
        ctx.fill(0, 0, 2, 28, styledColor(0xFFA855F7));
        drawRectBorder(ctx, 0, 0, w, 28, 0x28FFFFFF);

        ctx.fill(6, 5, 24, 23, 0xFF131722);
        ctx.fill(8, 7, 11, 13, 0xFFA855F7);
        ctx.fill(10, 13, 13, 17, 0xFFA855F7);
        ctx.fill(19, 7, 22, 13, 0xFF34D399);
        ctx.fill(17, 13, 20, 17, 0xFF34D399);
        ctx.fill(13, 17, 17, 20, 0xFFECFDF5);

        ctx.text(client.font, line1, 29, 5, styledColor(0xFFFFFFFF));
        ctx.text(client.font, line2, 29, 16, styledColor(pingCol));
    }

    private static void drawKeystrokes(GuiGraphicsExtractor ctx, Minecraft client) {
        boolean wDown = client.options.keyUp.isDown();
        boolean aDown = client.options.keyLeft.isDown();
        boolean sDown = client.options.keyDown.isDown();
        boolean dDown = client.options.keyRight.isDown();
        boolean spDown = client.options.keyJump.isDown();

        drawKey(ctx, client, 25, 0, 22, 18, "W", wDown);
        drawKey(ctx, client, 0, 20, 22, 18, "A", aDown);
        drawKey(ctx, client, 25, 20, 22, 18, "S", sDown);
        drawKey(ctx, client, 50, 20, 22, 18, "D", dDown);
        boolean showMouse = CONFIG.toolSettings.keystrokesShowMouse;
        if (showMouse) {
            drawKey(ctx, client, 0, 40, 35, 14, "LMB", prevLeftDown);
            drawKey(ctx, client, 37, 40, 35, 14, "RMB", prevRightDown);
        }
        drawKey(ctx, client, 0, showMouse ? 56 : 40, 72, 12, "SPACE", spDown);
    }

    private static void drawArmor(GuiGraphicsExtractor ctx, Minecraft client, boolean preview) {
        int offset = 0;
        if (client.player != null) {
            for (EquipmentSlot slot : ARMOR_SLOTS) {
                ItemStack stack = client.player.getItemBySlot(slot);
                if (!stack.isEmpty()) {
                    ctx.fill(0, offset, 54, offset + 17, styledBg(0xCC090B10));
                    drawRectBorder(ctx, 0, offset, 54, 17, 0x24FFFFFF);
                    ctx.item(stack, 2, offset);
                    if (stack.isDamageableItem()) {
                        int rem = stack.getMaxDamage() - stack.getDamageValue();
                        int pct = Math.max(0, Math.round((rem * 100f) / stack.getMaxDamage()));
                        int col = pct < 25 ? 0xFFF43F5E : pct < 55 ? 0xFFFBBF24 : 0xFF34D399;
                        if (CONFIG.toolSettings.armorShowDurability) {
                            ctx.text(client.font, pct + "%", 22, offset + 4, styledColor(col));
                        }
                    }
                    offset += 19;
                }
            }
        }
        if (offset == 0 && preview) {
            drawMetricChip(ctx, client, 0, 0, "ARMOR", "HUD", 0xFFFBBF24, true);
        }
    }

    private static void drawPotions(GuiGraphicsExtractor ctx, Minecraft client, boolean preview) {
        List<MobEffectInstance> effects = getActiveEffects(client);
        if (effects.isEmpty() && !preview) return;
        int y = 0;
        if (effects.isEmpty()) {
            drawEffectChip(ctx, client, 0, y, "Speed", 45, false);
            drawEffectChip(ctx, client, 0, y + 15, "Regeneration", 12, false);
            return;
        }
        int limit = potionsRowLimit();
        int shown = 0;
        for (MobEffectInstance inst : effects) {
            if (shown >= limit) break;
            String name = inst.getEffect().value().getDisplayName().getString();
            int seconds = Math.max(0, inst.getDuration() / 20);
            drawEffectChip(ctx, client, 0, y, name, seconds, seconds <= 10);
            y += 15;
            shown++;
        }
    }

    private static void drawEffectChip(GuiGraphicsExtractor ctx, Minecraft client, int x, int y,
                                       String name, int seconds, boolean expiring) {
        int maxName = 86;
        String label = name;
        while (label.length() > 1 && client.font.width(label) > maxName) {
            label = label.substring(0, label.length() - 1);
        }
        String dur = seconds + "s";
        ctx.fill(x, y, x + 132, y + 14, styledBg(0xD4090D18));
        ctx.fill(x, y, x + 2, y + 14, styledColor(expiring ? 0xFFF43F5E : 0xFFC084FC));
        drawRectBorder(ctx, x, y, 132, 14, 0x2AFFFFFF);
        ctx.text(client.font, label, x + 6, y + 3, styledText(0xFFF8FAFC));
        ctx.text(client.font, dur, x + 132 - client.font.width(dur) - 5, y + 3,
                styledColor(expiring ? 0xFFF43F5E : 0xFF94A3B8));
    }

    private static void drawSessionStats(GuiGraphicsExtractor ctx, Minecraft client) {
        int h = sessionPanelHeight();
        ctx.fill(0, 0, 150, h, styledBg(0xD4090D18));
        ctx.fill(0, 0, 2, h, styledColor(0xFF34D399));
        drawRectBorder(ctx, 0, 0, 150, h, 0x2AFFFFFF);
        ctx.text(client.font, "Session", 7, 4, styledColor(0xFF94A3B8));
        ctx.text(client.font, formatTime(System.currentTimeMillis() - SESSION_START), 7, 15, styledText(0xFFF8FAFC));
        if (CONFIG.toolSettings.sessionShowDistance) {
            ctx.text(client.font, "DIST", 7, 28, styledColor(0xFF94A3B8));
            ctx.text(client.font, formatDistance(distanceTravelled), 42, 28, styledColor(0xFF34D399));
        }
    }

    private static void drawCustomCrosshair(GuiGraphicsExtractor ctx) {
        int cx = 10, cy = 10;
        int len = crosshairLength();
        int col = styledText(0xFFF8FAFC);
        ctx.fill(cx - len, cy, cx - 2, cy + 1, col);
        ctx.fill(cx + 2, cy, cx + len, cy + 1, col);
        ctx.fill(cx, cy - len, cx + 1, cy - 2, col);
        ctx.fill(cx, cy + 2, cx + 1, cy + len, col);
        ctx.fill(cx, cy, cx + 1, cy + 1, styledColor(0xFFA855F7));
    }

    private static void renderInventoryViewer(GuiGraphicsExtractor ctx, Minecraft client, int x, int y, boolean preview) {
        int[] sz = getBaseWidgetSize(client, "inventory", preview);
        int w = sz[0];
        int h = sz[1];

        ctx.fill(x - 2, y - 1, x + w + 2, y + h + 2, 0x55000000);
        ctx.fill(x, y, x + w, y + h, styledBg(0xDE0B1020));
        ctx.fill(x, y, x + w, y + 14, 0xF011182B);
        ctx.fill(x, y, x + w, y + 2, 0xFF8B5CF6);
        ctx.fill(x, y + 14, x + w, y + 15, 0xFF1E293B);
        drawRectBorder(ctx, x, y, w, h, 0xFF28344E);

        int used = 0;
        if (client.player != null) {
            for (int i = 9; i < 36; i++) {
                if (!client.player.getInventory().getItem(i).isEmpty()) used++;
            }
        } else if (preview) {
            used = 6;
        }

        ctx.text(client.font, "Inventory", x + 8, y + 4, styledText(0xFFF8FAFC));
        if (CONFIG.toolSettings.inventoryShowCount) {
            String countTxt = used + "/27";
            int cw = client.font.width(countTxt);
            int badgeCol = used >= 25 ? 0xFFF43F5E : used >= 20 ? 0xFFFBBF24 : 0xFF34D399;
            ctx.fill(x + w - cw - 10, y + 3, x + w - 4, y + 12, 0x33FFFFFF);
            ctx.text(client.font, countTxt, x + w - cw - 7, y + 4, styledColor(badgeCol));
        }

        int gridX = x + 5;
        int gridY = y + 17;
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                int sx = gridX + col * 18;
                int sy = gridY + row * 18;
                ctx.fill(sx, sy, sx + 17, sy + 17, 0xD8080C17);
                ctx.fill(sx, sy, sx + 17, sy + 1, 0xFF141C30);
                ctx.fill(sx, sy, sx + 1, sy + 17, 0xFF141C30);
                ctx.fill(sx, sy + 16, sx + 17, sy + 17, 0xFF26334D);
                ctx.fill(sx + 16, sy, sx + 17, sy + 17, 0xFF26334D);

                int slotIdx = 9 + row * 9 + col;
                ItemStack stack = ItemStack.EMPTY;
                if (client.player != null) {
                    stack = client.player.getInventory().getItem(slotIdx);
                } else if (preview) {
                    stack = getPreviewInvStack(row * 9 + col);
                }
                if (!stack.isEmpty()) {
                    ctx.item(stack, sx + 1, sy + 1);
                    ctx.itemDecorations(client.font, stack, sx + 1, sy + 1);
                }
            }
        }

        if (CONFIG.inventoryShowArmor) {
            int stripY = gridY + 56;
            ctx.fill(x + 4, stripY, x + w - 4, stripY + 1, 0xFF26334D);
            int cellW = (w - 10) / 5;
            for (int i = 0; i < INV_EQUIP_SLOTS.length; i++) {
                EquipmentSlot eq = INV_EQUIP_SLOTS[i];
                int cx = x + 5 + i * cellW;
                int cy = stripY + 3;

                ItemStack st = ItemStack.EMPTY;
                if (client.player != null) {
                    st = client.player.getItemBySlot(eq);
                } else if (preview) {
                    st = getPreviewEquipStack(i);
                }

                int cardBorder = 0xFF1E293B;
                int cardBg = 0xD40A0F1D;
                int pct = 100;
                int barCol = 0xFF22C55E;
                boolean damaged = !st.isEmpty() && st.isDamageableItem();
                if (damaged) {
                    int max = Math.max(1, st.getMaxDamage());
                    int rem = Math.max(0, max - st.getDamageValue());
                    pct = Math.round((rem * 100f) / max);
                    barCol = pct < 20 ? 0xFFF43F5E : pct < 50 ? 0xFFFBBF24 : 0xFF22C55E;
                    if (pct < 20) {
                        cardBg = 0xD4250F18;
                        cardBorder = 0x88F43F5E;
                    } else {
                        cardBorder = 0x558B5CF6;
                    }
                } else if (!st.isEmpty()) {
                    cardBorder = 0x448B5CF6;
                }

                ctx.fill(cx, cy, cx + cellW - 2, cy + 26, cardBg);
                drawRectBorder(ctx, cx, cy, cellW - 2, 26, cardBorder);

                if (!st.isEmpty()) {
                    int iconX = cx + (cellW - 2 - 16) / 2;
                    ctx.item(st, iconX, cy + 1);
                    if (damaged) {
                        int barW = cellW - 8;
                        int bx = cx + 3;
                        int by = cy + 23;
                        ctx.fill(bx, by, bx + barW, by + 2, 0xFF1E293B);
                        int fillW = Math.max(1, Math.round((pct / 100f) * barW));
                        ctx.fill(bx, by, bx + fillW, by + 2, barCol);

                        if (CONFIG.inventoryShowDurabilityNumbers) {
                            String txt = pct + "%";
                            int tw2 = client.font.width(txt);
                            ctx.text(client.font, txt, cx + (cellW - 2 - tw2) / 2, cy + 14, barCol);
                        }
                    } else if (st.getCount() > 1) {
                        String cnt = String.valueOf(st.getCount());
                        int tw2 = client.font.width(cnt);
                        ctx.text(client.font, cnt, cx + (cellW - 2 - tw2) / 2, cy + 14, 0xFFF8FAFC);
                    }
                } else {
                    String tag = i == 0 ? "Helm" : i == 1 ? "Chest" : i == 2 ? "Legs" : i == 3 ? "Boots" : "Off";
                    ctx.centeredText(client.font, tag, cx + (cellW - 2) / 2, cy + 9, 0xFF475569);
                }
            }
        }
    }

    private static ItemStack safePreviewStack(net.minecraft.world.item.Item item, int count) {
        try {
            return new ItemStack(item, count);
        } catch (Throwable ignored) {
            return ItemStack.EMPTY;
        }
    }

    private static ItemStack getPreviewInvStack(int idx) {
        switch (idx) {
            case 0: return safePreviewStack(Items.GOLDEN_APPLE, 16);
            case 1: return safePreviewStack(Items.ENDER_PEARL, 12);
            case 2: return safePreviewStack(Items.OBSIDIAN, 64);
            case 3: return safePreviewStack(Items.END_CRYSTAL, 32);
            case 4: return safePreviewStack(Items.TOTEM_OF_UNDYING, 1);
            case 5: return safePreviewStack(Items.COOKED_BEEF, 48);
            default: return ItemStack.EMPTY;
        }
    }

    private static ItemStack getPreviewEquipStack(int idx) {
        switch (idx) {
            case 0: return safePreviewStack(Items.NETHERITE_HELMET, 1);
            case 1: return safePreviewStack(Items.NETHERITE_CHESTPLATE, 1);
            case 2: return safePreviewStack(Items.NETHERITE_LEGGINGS, 1);
            case 3: return safePreviewStack(Items.NETHERITE_BOOTS, 1);
            case 4: return safePreviewStack(Items.TOTEM_OF_UNDYING, 1);
            default: return ItemStack.EMPTY;
        }
    }

    private static void drawMetricChip(GuiGraphicsExtractor ctx, Minecraft client, int x, int y, String label,
                                       String value, int accent, boolean showLabel) {
        int lw = showLabel ? client.font.width(label) : 0;
        int vw = client.font.width(value);
        int w = lw + vw + 16;
        ctx.fill(x, y, x + w, y + 15, styledBg(0xCC090B10));
        ctx.fill(x, y, x + 2, y + 15, styledColor(accent));
        drawRectBorder(ctx, x, y, w, 15, 0x24FFFFFF);
        if (showLabel) {
            ctx.text(client.font, label, x + 6, y + 4, styledColor(0xFF94A3B8));
        }
        ctx.text(client.font, value, x + 10 + lw, y + 4, styledText(0xFFF8FAFC));
    }

    private static void drawKey(GuiGraphicsExtractor ctx, Minecraft client, int x, int y, int w, int h, String label, boolean pressed) {
        int bg = pressed ? 0xE68B5CF6 : styledBg(0xCC090B10);
        int fg = pressed ? styledColor(0xFFFFFFFF) : styledText(0xFFCBD5E1);
        ctx.fill(x, y, x + w, y + h, bg);
        drawRectBorder(ctx, x, y, w, h, pressed ? 0xFFC084FC : 0x26FFFFFF);
        ctx.centeredText(client.font, label, x + w / 2, y + (h - 8) / 2, fg);
    }
}
