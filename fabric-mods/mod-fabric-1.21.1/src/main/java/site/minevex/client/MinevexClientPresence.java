package site.minevex.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.PlayerListEntry;
import net.minecraft.client.network.ServerInfo;

import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Lightweight multiplayer presence registry so players running Minevex Client (PC or Android)
 * see the Minevex TAB logo emblem and cosmetic tag on all other Minevex Client players in the same server.
 */
public final class MinevexClientPresence {

    private static final String PRESENCE_URL = "https://minevex.site/api/client/presence";
    private static final long HEARTBEAT_MS = 35_000L;

    private static final class PlayerPresence {
        final String tag;
        final String cape;
        final String aura;
        PlayerPresence(String tag, String cape, String aura) {
            this.tag = tag != null && !tag.isEmpty() ? tag : "none";
            this.cape = cape != null && !cape.isEmpty() ? cape : "none";
            this.aura = aura != null && !aura.isEmpty() ? aura : "none";
        }
    }

    private static final Map<String, PlayerPresence> ONLINE_PLAYERS = new ConcurrentHashMap<>();
    private static final Object LOCK = new Object();

    private static volatile boolean started = false;
    private static volatile boolean shuttingDown = false;
    private static volatile String activeUsername = "";
    private static volatile String activeServer = "";
    private static volatile String activeTag = "none";
    private static volatile String activeCape = "none";
    private static volatile String activeAura = "none";
    private static volatile int tickCounter = 0;

    private MinevexClientPresence() {}

    public static void start() {
        if (started) return;
        started = true;
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            shuttingDown = true;
            String u = activeUsername;
            if (u != null && !u.isEmpty() && !activeServer.isEmpty()) {
                postPresence(u, "", "none", "none", "none");
            }
        }, "Minevex-Presence-Shutdown"));

        Thread worker = new Thread(MinevexClientPresence::workerLoop, "Minevex-Presence");
        worker.setDaemon(true);
        worker.start();
    }

    public static void onClientTick(MinecraftClient client) {
        if (!started || client == null) return;
        if (++tickCounter < 20) return;
        tickCounter = 0;

        String user = "";
        if (client.player != null && client.player.getGameProfile() != null) {
            user = client.player.getGameProfile().getName();
        } else if (client.getSession() != null) {
            user = client.getSession().getUsername();
        }
        if (user == null) user = "";

        String srv = "";
        ServerInfo info = client.getCurrentServerEntry();
        if (info != null && info.address != null) {
            srv = normalizeServer(info.address);
        }

        String tag = MinevexClientMod.CONFIG.equippedTag != null ? MinevexClientMod.CONFIG.equippedTag : "none";
        String cape = MinevexClientMod.CONFIG.equippedCape != null ? MinevexClientMod.CONFIG.equippedCape : "none";
        if (cape.isEmpty()) cape = "none";
        String aura = MinevexClientMod.CONFIG.equippedAura != null ? MinevexClientMod.CONFIG.equippedAura : "none";
        if (aura.isEmpty()) aura = "none";

        boolean changed = !user.equals(activeUsername) || !srv.equals(activeServer)
                || !tag.equals(activeTag) || !cape.equals(activeCape) || !aura.equals(activeAura);
        if (changed) {
            String prevSrv = activeServer;
            activeUsername = user;
            activeServer = srv;
            activeTag = tag;
            activeCape = cape;
            activeAura = aura;
            if (srv.isEmpty() && !prevSrv.isEmpty()) {
                ONLINE_PLAYERS.clear();
            }
            synchronized (LOCK) {
                LOCK.notifyAll();
            }
        }
    }

    public static boolean isLocalPlayer(PlayerListEntry entry) {
        if (entry == null || entry.getProfile() == null) return false;
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc == null) return false;
        if (mc.player != null && mc.player.getUuid().equals(entry.getProfile().getId())) {
            return true;
        }
        String sessionName = mc.getSession() != null ? mc.getSession().getUsername() : null;
        return sessionName != null && sessionName.equalsIgnoreCase(entry.getProfile().getName());
    }

    public static boolean isMinevexPlayer(PlayerListEntry entry) {
        if (entry == null || entry.getProfile() == null) return false;
        if (isLocalPlayer(entry)) return true;
        String name = entry.getProfile().getName();
        return name != null && ONLINE_PLAYERS.containsKey(name.toLowerCase(Locale.ROOT));
    }

    public static String getEquippedTag(PlayerListEntry entry) {
        if (entry == null || entry.getProfile() == null) return "none";
        if (isLocalPlayer(entry)) {
            return MinevexClientMod.CONFIG.equippedTag != null ? MinevexClientMod.CONFIG.equippedTag : "none";
        }
        String name = entry.getProfile().getName();
        if (name == null) return "none";
        PlayerPresence pp = ONLINE_PLAYERS.get(name.toLowerCase(Locale.ROOT));
        return pp != null ? pp.tag : "none";
    }

    /** Returns the live equipped Minevex cape ID for another Minevex Client player, or "none". */
    public static String getEquippedCape(String playerName) {
        if (playerName == null || playerName.isEmpty()) return "none";
        PlayerPresence pp = ONLINE_PLAYERS.get(playerName.toLowerCase(Locale.ROOT));
        return pp != null ? pp.cape : "none";
    }

    /** Returns the live equipped Minevex aura ID for another Minevex Client player (PC or Mobile), or "none". */
    public static String getEquippedAura(String playerName) {
        if (playerName == null || playerName.isEmpty()) return "none";
        PlayerPresence pp = ONLINE_PLAYERS.get(playerName.toLowerCase(Locale.ROOT));
        return pp != null ? pp.aura : "none";
    }

    private static void workerLoop() {
        String lastServerSent = "";
        String lastTagSent = "";
        String lastCapeSent = "";
        String lastAuraSent = "";
        long lastSentAt = 0L;

        while (!shuttingDown) {
            try {
                String u = activeUsername;
                String s = activeServer;
                String t = activeTag;
                String c = activeCape;
                String a = activeAura;
                long now = System.currentTimeMillis();
                boolean stateChanged = !s.equals(lastServerSent)
                        || (!s.isEmpty() && (!t.equals(lastTagSent) || !c.equals(lastCapeSent) || !a.equals(lastAuraSent)));
                boolean due = !s.isEmpty() && (now - lastSentAt >= HEARTBEAT_MS);

                if (!u.isEmpty() && (stateChanged || due)) {
                    postPresence(u, s, t, c, a);
                    lastServerSent = s;
                    lastTagSent = t;
                    lastCapeSent = c;
                    lastAuraSent = a;
                    lastSentAt = System.currentTimeMillis();
                }

                synchronized (LOCK) {
                    LOCK.wait(3000L);
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            } catch (Throwable ignored) {
                try {
                    synchronized (LOCK) { LOCK.wait(10_000L); }
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    return;
                }
            }
        }
    }

    private static void postPresence(String username, String server, String tag, String cape, String aura) {
        HttpURLConnection conn = null;
        try {
            JsonObject payload = new JsonObject();
            payload.addProperty("username", username);
            payload.addProperty("server", server);
            payload.addProperty("tag", tag);
            payload.addProperty("cape", cape != null && !cape.isEmpty() ? cape : "none");
            payload.addProperty("aura", aura != null && !aura.isEmpty() ? aura : "none");
            byte[] bytes = payload.toString().getBytes(StandardCharsets.UTF_8);

            conn = (HttpURLConnection) URI.create(PRESENCE_URL).toURL().openConnection();
            conn.setRequestMethod("POST");
            conn.setDoOutput(true);
            conn.setConnectTimeout(4500);
            conn.setReadTimeout(4500);
            conn.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            conn.setRequestProperty("User-Agent", "Minevex-Client-Mod/1.0.56");
            try (OutputStream os = conn.getOutputStream()) {
                os.write(bytes);
            }
            if (conn.getResponseCode() != 200) return;

            try (InputStreamReader r = new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8)) {
                JsonObject root = JsonParser.parseReader(r).getAsJsonObject();
                if (root.has("players") && root.get("players").isJsonArray()) {
                    JsonArray arr = root.getAsJsonArray("players");
                    Map<String, PlayerPresence> next = new ConcurrentHashMap<>();
                    for (JsonElement el : arr) {
                        if (!el.isJsonObject()) continue;
                        JsonObject po = el.getAsJsonObject();
                        String pn = po.has("username") ? po.get("username").getAsString() : "";
                        String pt = po.has("tag") ? po.get("tag").getAsString() : "none";
                        String pc = po.has("cape") ? po.get("cape").getAsString() : "none";
                        String pa = po.has("aura") ? po.get("aura").getAsString() : "none";
                        if (!pn.isEmpty()) {
                            next.put(pn.toLowerCase(Locale.ROOT), new PlayerPresence(pt, pc, pa));
                        }
                    }
                    ONLINE_PLAYERS.clear();
                    ONLINE_PLAYERS.putAll(next);
                }
            }
        } catch (Throwable ignored) {
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    private static String normalizeServer(String raw) {
        String s = raw.trim().toLowerCase(Locale.ROOT);
        if (s.endsWith(":25565")) {
            s = s.substring(0, s.length() - 6);
        }
        return s;
    }
}
