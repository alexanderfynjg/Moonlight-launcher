package site.minevex.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ServerInfo;

import java.io.IOException;
import java.io.InputStreamReader;
import java.io.RandomAccessFile;
import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;

/**
 * Zero-dependency Discord Rich Presence client over Windows Named Pipes (\\.\pipe\discord-ipc-0..9).
 * Shows the active Minevex Client profile version, loader, and live in-game state
 * (Main Menu / Multiplayer server / Singleplayer), and continues running even when
 * Auto-Close Launcher on Start is enabled.
 */
public final class MinevexDiscordRpc {

    private static final boolean IS_WINDOWS = System.getProperty("os.name", "")
            .toLowerCase()
            .contains("win");
    private static final String FEED_URL = "https://minevex.site/api/client/feed";

    private static final long START_EPOCH_SEC = System.currentTimeMillis() / 1000L;
    private static final String PROFILE_NAME = cleanProp("minevex.profile.name", "Minevex Profile");
    private static final String MC_VERSION = cleanProp("minevex.profile.version", "1.21.11");
    private static final String LOADER_NAME = cleanProp("minevex.profile.loader", "Fabric");

    private static volatile boolean started = false;
    private static volatile boolean enabled = true;
    private static volatile String appId = digitsOnly(System.getProperty("minevex.discord.app_id", ""));
    private static volatile String currentDetails = clamp("Minecraft " + MC_VERSION + " · " + LOADER_NAME);
    private static volatile String currentState = clamp("In Main Menu · " + PROFILE_NAME);
    private static volatile int tickCounter = 0;

    private static final Object LOCK = new Object();
    private static volatile boolean shuttingDown = false;
    private static RandomAccessFile pipe = null;
    private static long nonce = 1L;

    private MinevexDiscordRpc() {}

    public static void start(boolean initialEnabled) {
        if (!IS_WINDOWS || started) return;
        started = true;
        enabled = initialEnabled;

        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            shuttingDown = true;
            closePipeQuietly();
        }, "Minevex-DiscordRPC-Shutdown"));

        Thread worker = new Thread(MinevexDiscordRpc::workerLoop, "Minevex-DiscordRPC");
        worker.setDaemon(true);
        worker.start();
    }

    public static void setEnabled(boolean value) {
        if (enabled == value) return;
        enabled = value;
        synchronized (LOCK) {
            LOCK.notifyAll();
        }
    }

    /** Called cheaply on client tick; refreshes live activity snapshot every ~2 seconds. */
    public static void onClientTick(MinecraftClient client) {
        if (!IS_WINDOWS || !started || client == null) return;
        if (++tickCounter < 40) return;
        tickCounter = 0;

        String nextDetails = clamp("Minecraft " + MC_VERSION + " · " + LOADER_NAME);
        String nextState;
        ServerInfo srv = client.getCurrentServerEntry();
        if (srv != null && srv.address != null && !srv.address.isBlank()) {
            String host = srv.address.trim();
            if (host.endsWith(":25565")) {
                host = host.substring(0, host.length() - 6);
            }
            nextState = clamp("Playing " + host);
        } else if (client.isInSingleplayer()) {
            nextState = clamp("Playing Singleplayer · " + PROFILE_NAME);
        } else if (client.world != null) {
            nextState = clamp("In Game · " + PROFILE_NAME);
        } else {
            nextState = clamp("In Main Menu · " + PROFILE_NAME);
        }

        if (!nextDetails.equals(currentDetails) || !nextState.equals(currentState)) {
            currentDetails = nextDetails;
            currentState = nextState;
            synchronized (LOCK) {
                LOCK.notifyAll();
            }
        }
    }

    private static void workerLoop() {
        boolean fetchedRemote = false;
        String lastSentKey = null;

        while (!shuttingDown) {
            try {
                if (!enabled) {
                    if (pipe != null) {
                        clearActivityAndClose();
                        lastSentKey = null;
                    }
                    waitSignal(5000L);
                    continue;
                }

                if (appId.length() < 16 && !fetchedRemote) {
                    fetchedRemote = true;
                    String remote = fetchRemoteAppId();
                    if (remote.length() >= 16) {
                        appId = remote;
                    }
                }
                if (appId.length() < 16) {
                    waitSignal(15000L);
                    continue;
                }

                if (pipe == null) {
                    if (connectPipe(appId)) {
                        lastSentKey = null;
                    } else {
                        waitSignal(12000L);
                        continue;
                    }
                }

                String det = currentDetails;
                String st = currentState;
                String key = det + "\n" + st;
                if (!key.equals(lastSentKey)) {
                    if (sendActivity(det, st)) {
                        lastSentKey = key;
                    } else {
                        closePipeQuietly();
                        lastSentKey = null;
                    }
                }

                waitSignal(5000L);
            } catch (Throwable ignored) {
                closePipeQuietly();
                lastSentKey = null;
                waitSignal(10000L);
            }
        }
        closePipeQuietly();
    }

    private static boolean connectPipe(String clientId) {
        for (int i = 0; i < 10; i++) {
            RandomAccessFile candidate = null;
            try {
                candidate = new RandomAccessFile("\\\\.\\pipe\\discord-ipc-" + i, "rw");
                JsonObject handshake = new JsonObject();
                handshake.addProperty("v", 1);
                handshake.addProperty("client_id", clientId);
                writeFrame(candidate, 0, handshake.toString());
                readFrame(candidate);
                pipe = candidate;
                return true;
            } catch (Throwable ignored) {
                if (candidate != null) {
                    try { candidate.close(); } catch (IOException ignored2) {}
                }
            }
        }
        return false;
    }

    private static boolean sendActivity(String details, String state) {
        if (pipe == null) return false;
        try {
            JsonObject timestamps = new JsonObject();
            timestamps.addProperty("start", START_EPOCH_SEC);

            JsonObject assets = new JsonObject();
            assets.addProperty("large_image", "minevex_logo");
            assets.addProperty("large_text", clamp("Minevex Client · " + PROFILE_NAME));

            JsonArray buttons = new JsonArray();
            JsonObject btn1 = new JsonObject();
            btn1.addProperty("label", "Get Minevex Client");
            btn1.addProperty("url", "https://minevex.site/client/download");
            buttons.add(btn1);
            JsonObject btn2 = new JsonObject();
            btn2.addProperty("label", "Minevex Website");
            btn2.addProperty("url", "https://minevex.site");
            buttons.add(btn2);

            JsonObject activity = new JsonObject();
            activity.addProperty("details", details);
            activity.addProperty("state", state);
            activity.add("timestamps", timestamps);
            activity.add("assets", assets);
            activity.add("buttons", buttons);

            JsonObject args = new JsonObject();
            args.addProperty("pid", ProcessHandle.current().pid());
            args.add("activity", activity);

            JsonObject frame = new JsonObject();
            frame.addProperty("cmd", "SET_ACTIVITY");
            frame.add("args", args);
            frame.addProperty("nonce", "mvx-mod-" + (++nonce));

            writeFrame(pipe, 1, frame.toString());
            readFrame(pipe);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static void clearActivityAndClose() {
        if (pipe == null) return;
        try {
            JsonObject args = new JsonObject();
            args.addProperty("pid", ProcessHandle.current().pid());
            JsonObject frame = new JsonObject();
            frame.addProperty("cmd", "SET_ACTIVITY");
            frame.add("args", args);
            frame.addProperty("nonce", "mvx-clear-" + (++nonce));
            writeFrame(pipe, 1, frame.toString());
            readFrame(pipe);
        } catch (Throwable ignored) {
        } finally {
            closePipeQuietly();
        }
    }

    private static void closePipeQuietly() {
        RandomAccessFile p = pipe;
        pipe = null;
        if (p != null) {
            try { writeFrame(p, 2, "{}"); } catch (Throwable ignored) {}
            try { p.close(); } catch (Throwable ignored) {}
        }
    }

    private static void writeFrame(RandomAccessFile f, int opcode, String json) throws IOException {
        byte[] payload = json.getBytes(StandardCharsets.UTF_8);
        ByteBuffer hdr = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN);
        hdr.putInt(opcode);
        hdr.putInt(payload.length);
        f.write(hdr.array());
        f.write(payload);
    }

    private static String readFrame(RandomAccessFile f) throws IOException {
        byte[] hdr = new byte[8];
        f.readFully(hdr);
        ByteBuffer bb = ByteBuffer.wrap(hdr).order(ByteOrder.LITTLE_ENDIAN);
        bb.getInt(); // opcode
        int len = bb.getInt();
        if (len < 0 || len > 1_048_576) {
            throw new IOException("Invalid Discord RPC frame length: " + len);
        }
        byte[] body = new byte[len];
        f.readFully(body);
        return new String(body, StandardCharsets.UTF_8);
    }

    private static String fetchRemoteAppId() {
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) URI.create(FEED_URL).toURL().openConnection();
            conn.setConnectTimeout(4000);
            conn.setReadTimeout(4000);
            conn.setRequestProperty("User-Agent", "Minevex-Client-Mod/1.0");
            if (conn.getResponseCode() != 200) return "";
            try (InputStreamReader r = new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8)) {
                JsonObject root = JsonParser.parseReader(r).getAsJsonObject();
                if (root.has("client") && root.get("client").isJsonObject()) {
                    JsonObject c = root.getAsJsonObject("client");
                    if (c.has("discordRpcAppId") && !c.get("discordRpcAppId").isJsonNull()) {
                        return digitsOnly(c.get("discordRpcAppId").getAsString());
                    }
                }
            }
        } catch (Throwable ignored) {
        } finally {
            if (conn != null) conn.disconnect();
        }
        return "";
    }

    private static void waitSignal(long ms) {
        synchronized (LOCK) {
            try {
                LOCK.wait(ms);
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
            }
        }
    }

    private static String cleanProp(String key, String fallback) {
        String v = System.getProperty(key, "").trim();
        return v.isEmpty() ? fallback : v;
    }

    private static String digitsOnly(String raw) {
        if (raw == null || raw.isEmpty()) return "";
        StringBuilder sb = new StringBuilder(raw.length());
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            if (c >= '0' && c <= '9') sb.append(c);
        }
        return sb.toString();
    }

    private static String clamp(String s) {
        String trimmed = s == null ? "" : s.trim();
        if (trimmed.length() < 2) return trimmed + " ";
        return trimmed.length() > 126 ? trimmed.substring(0, 126) : trimmed;
    }
}
