package io.github.phelllo.botmanager.client.skin;

import com.mojang.blaze3d.platform.NativeImage;
import io.github.phelllo.botmanager.BotManagerMod;
import io.github.phelllo.botmanager.config.BotConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.Base64TextureProvider2d;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.resources.Identifier;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.URLConnection;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Stream;

/**
 * Resolves a bot's skin setting ("", "file:name.png" or "url:https://...") to a texture.
 * Loading happens once per skin; URL downloads run off the render thread.
 */
public final class SkinManager {
    private static final int MAX_BYTES = 1024 * 1024;
    private static final Map<String, Identifier> loaded = new HashMap<>();
    private static final Map<String, String> errors = new HashMap<>();
    private static final Set<String> loading = new HashSet<>();
    private static int counter;

    public static Path dir() {
        return BotConfig.dir().resolve("skins").toAbsolutePath().normalize();
    }

    public static List<String> files() {
        try {
            Files.createDirectories(dir());
            try (Stream<Path> s = Files.list(dir())) {
                return s.map(p -> p.getFileName().toString()).filter(f -> f.toLowerCase(Locale.ROOT).endsWith(".png"))
                        .sorted(String.CASE_INSENSITIVE_ORDER).toList();
            }
        } catch (IOException e) {
            return List.of();
        }
    }

    public static Identifier texture(String skin) {
        if (skin == null || skin.isEmpty()) return DefaultPlayerSkin.getDefaultTexture();
        Identifier id = loaded.get(skin);
        if (id != null) return id;
        if (!errors.containsKey(skin) && loading.add(skin)) {
            CompletableFuture.supplyAsync(() -> {
                try {
                    return read(skin);
                } catch (Exception e) {
                    throw new RuntimeException(e.getMessage() == null ? e.toString() : e.getMessage(), e);
                }
            }).whenComplete((bytes, error) -> Minecraft.getInstance().execute(() -> finish(skin, bytes, error)));
        }
        return DefaultPlayerSkin.getDefaultTexture();
    }

    public static String status(String skin) {
        if (skin == null || skin.isEmpty()) return "Default skin";
        if (loaded.containsKey(skin)) return "Skin loaded";
        if (errors.containsKey(skin)) return "Could not load: " + errors.get(skin);
        return "Loading...";
    }

    /** Forgets cached results so changed files and failed downloads are tried again. */
    public static void reload() {
        loaded.values().forEach(id -> Minecraft.getInstance().getTextureManager().release(id));
        loaded.clear();
        errors.clear();
    }

    private static byte[] read(String skin) throws IOException {
        if (skin.startsWith("file:")) {
            Path file = dir().resolve(skin.substring(5)).normalize();
            if (!file.startsWith(dir())) throw new IOException("file must be inside the skins folder");
            if (!Files.exists(file)) throw new IOException("file not found");
            if (Files.size(file) > MAX_BYTES) throw new IOException("file is larger than 1 MB");
            return Files.readAllBytes(file);
        }
        if (skin.equals("builtin:null")) {
            try (var in = SkinManager.class.getResourceAsStream("/assets/botmanager/null_skin.png")) {
                if (in == null) throw new IOException("built-in NULL skin missing");
                return in.readAllBytes();
            }
        }
        if (skin.startsWith("url:")) {
            URI uri = URI.create(skin.substring(4));
            if (!"https".equalsIgnoreCase(uri.getScheme()) && !"http".equalsIgnoreCase(uri.getScheme())) throw new IOException("URL must start with https://");
            URLConnection c = uri.toURL().openConnection();
            c.setConnectTimeout(8000);
            c.setReadTimeout(8000);
            c.setRequestProperty("User-Agent", "PlayerBotManager/1.0");
            try (InputStream in = c.getInputStream()) {
                byte[] data = in.readNBytes(MAX_BYTES + 1);
                if (data.length > MAX_BYTES) throw new IOException("image is larger than 1 MB");
                return data;
            }
        }
        throw new IOException("unknown skin type");
    }

    private static void finish(String skin, byte[] bytes, Throwable error) {
        loading.remove(skin);
        if (error != null) {
            Throwable t = error;
            while (t.getCause() != null) t = t.getCause();
            errors.put(skin, t.getMessage() == null ? t.getClass().getSimpleName() : t.getMessage());
            return;
        }
        try (NativeImage image = NativeImage.read(bytes)) {
            if (image.getWidth() != 64 || image.getHeight() != 64) {
                errors.put(skin, "skin must be a 64x64 PNG (this is " + image.getWidth() + "x" + image.getHeight() + ")");
                return;
            }
        } catch (IOException e) {
            errors.put(skin, "not a valid PNG image");
            return;
        }
        Identifier id = Identifier.fromNamespaceAndPath(BotManagerMod.ID, "skins/dynamic_" + (counter++));
        Minecraft.getInstance().getTextureManager().registerProvider(id, new Base64TextureProvider2d(Base64.getEncoder().encodeToString(bytes)));
        loaded.put(skin, id);
    }
}
