package com.omegacape.cape;

import com.google.gson.JsonParser;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.util.AssetInfo;
import net.minecraft.util.Identifier;

import java.io.ByteArrayInputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Cape file format: PNG, width = 64*N, each frame is (64*N) x (32*N). Animated capes stack frames vertically
 * (height = frames * 32*N). A static cape is simply 1 frame.
 */
public final class CapeManager {
    private static final MinecraftClient mc = MinecraftClient.getInstance();
    private static final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    private static final long RECHECK_MS = 120_000;
    private static final int MAX_BYTES = 4 * 1024 * 1024;
    private static final int MAX_FRAMES = 120;

    /** frames == null means "no cape". */
    public record Cape(List<AssetInfo.TextureAssetInfo> frames, int frameMs) {
        public AssetInfo.TextureAssetInfo current() {
            if (frames.size() == 1 || frameMs <= 0) return frames.get(0);
            return frames.get((int) ((System.currentTimeMillis() / frameMs) % frames.size()));
        }
    }
    private record Entry(Cape cape, long checkedAt) {}

    private static final Map<UUID, Entry> cache = new ConcurrentHashMap<>();
    private static final Set<UUID> inflight = ConcurrentHashMap.newKeySet();
    private static volatile Cape own;
    private static volatile int ownCount = 0;

    private CapeManager() {}

    // ---------- lookup (render thread) ----------

    public static Cape getOwn() { return own; }

    public static Cape getFor(UUID uuid, String serverUrl) {
        Entry e = cache.get(uuid);
        long now = System.currentTimeMillis();
        if ((e == null || now - e.checkedAt > RECHECK_MS) && inflight.add(uuid)) {
            Thread.startVirtualThread(() -> fetch(uuid, serverUrl));
        }
        return e == null ? null : e.cape;
    }

    // ---------- own cape ----------

    public static boolean setOwn(byte[] png, int frameMs) throws Exception {
        if (!valid(png)) return false;
        int old = ownCount;
        Cape c = load("own", png, frameMs);
        own = c; ownCount = c.frames.size();
        // free textures left over from a previous, longer animation
        for (int i = ownCount; i < old; i++) {
            Identifier id = Identifier.of("omegacape", "own/" + i);
            mc.execute(() -> mc.getTextureManager().destroyTexture(id));
        }
        return true;
    }

    private static boolean valid(byte[] png) {
        if (png == null || png.length > MAX_BYTES) return false;
        try (NativeImage img = NativeImage.read(new ByteArrayInputStream(png))) {
            int w = img.getWidth(), fh = w / 2;
            return w % 64 == 0 && w <= 1024 && img.getHeight() % fh == 0 && img.getHeight() / fh <= MAX_FRAMES;
        } catch (Exception e) { return false; }
    }

    /** Splits the strip into frames and registers one texture per frame. */
    private static Cape load(String key, byte[] png, int frameMs) throws Exception {
        List<AssetInfo.TextureAssetInfo> out = new ArrayList<>();
        try (NativeImage strip = NativeImage.read(new ByteArrayInputStream(png))) {
            int w = strip.getWidth(), fh = w / 2, n = strip.getHeight() / fh;
            for (int i = 0; i < n; i++) {
                NativeImage frame = new NativeImage(NativeImage.Format.RGBA, w, fh, false);
                for (int y = 0; y < fh; y++)
                    for (int x = 0; x < w; x++)
                        frame.setColorArgb(x, y, strip.getColorArgb(x, y + i * fh));
                Identifier id = Identifier.of("omegacape", key + "/" + i);
                // NOTE: constructor signature changed across 1.21.x; adjust if your IDE complains.
                mc.execute(() -> mc.getTextureManager().registerTexture(id, new NativeImageBackedTexture(id::toString, frame)));
                out.add(new AssetInfo.TextureAssetInfo(id, id));
            }
        }
        return new Cape(out, out.size() > 1 ? Math.max(30, frameMs) : 0);
    }

    // ---------- fetch other players ----------

    private static void fetch(UUID uuid, String server) {
        try {
            HttpRequest req = HttpRequest.newBuilder(URI.create(server + "/cape/" + uuid))
                .timeout(Duration.ofSeconds(10)).GET().build();
            HttpResponse<byte[]> res = http.send(req, HttpResponse.BodyHandlers.ofByteArray());
            long now = System.currentTimeMillis();
            if (res.statusCode() == 200 && valid(res.body())) {
                int ms = res.headers().firstValue("X-Frame-Ms").map(Integer::parseInt).orElse(0);
                cache.put(uuid, new Entry(load("p" + uuid.toString().replace("-", ""), res.body(), ms), now));
            } else {
                cache.put(uuid, new Entry(null, now));
            }
        } catch (Exception ignored) {
            cache.put(uuid, new Entry(null, System.currentTimeMillis()));
        } finally {
            inflight.remove(uuid);
        }
    }

    // ---------- upload / delete (Mojang-verified) ----------

    public static void uploadShared(byte[] png, int frameMs, String server) { Thread.startVirtualThread(() -> authed("PUT", png, frameMs, server)); }
    public static void deleteShared(String server) { Thread.startVirtualThread(() -> authed("DELETE", new byte[0], 0, server)); }

    private static void authed(String method, byte[] body, int frameMs, String server) {
        try {
            var session = mc.getSession();
            HttpResponse<String> ch = http.send(HttpRequest.newBuilder(URI.create(server + "/challenge"))
                .POST(HttpRequest.BodyPublishers.noBody()).build(), HttpResponse.BodyHandlers.ofString());
            String serverId = JsonParser.parseString(ch.body()).getAsJsonObject().get("serverId").getAsString();

            mc.getApiServices().sessionService().joinServer(session.getUuidOrNull(), session.getAccessToken(), serverId);

            HttpRequest req = HttpRequest.newBuilder(URI.create(server + "/cape"))
                .header("X-Username", session.getUsername())
                .header("X-Server-Id", serverId)
                .header("X-Frame-Ms", Integer.toString(frameMs))
                .header("Content-Type", "image/png")
                .method(method, body.length == 0 ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofByteArray(body))
                .build();
            http.send(req, HttpResponse.BodyHandlers.discarding());
        } catch (Exception e) {
            System.err.println("[OmegaCape] cape sync failed: " + e.getMessage());
        }
    }
}
