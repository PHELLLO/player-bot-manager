package io.github.phelllo.botmanager.preset;

import io.github.phelllo.botmanager.config.BotConfig;
import io.github.phelllo.botmanager.world.BotRecord;
import net.minecraft.nbt.CompoundTag;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

/** The fighter database: bots saved with their gear, to be spawned later as sparring partners or copies. */
public final class FighterStore {
    public static Path dir() { return BotConfig.dir().resolve("fighters"); }

    public static List<String> list() {
        if (!Files.isDirectory(dir())) return List.of();
        try (Stream<Path> s = Files.list(dir())) {
            return s.map(p -> p.getFileName().toString()).filter(f -> f.endsWith(".snbt"))
                    .map(f -> f.substring(0, f.length() - 5)).sorted(String.CASE_INSENSITIVE_ORDER).toList();
        } catch (IOException e) {
            return List.of();
        }
    }

    public static boolean save(String name, BotRecord r) {
        String n = PresetManager.clean(name);
        if (n.isEmpty()) return false;
        CompoundTag t = PresetManager.fromRecord(r, "");
        CompoundTag settings = t.getCompoundOrEmpty("settings");
        for (String k : new String[]{"pvpEnemy", "null", "president", "nullRole", "team"}) settings.remove(k);
        settings.putString("team", "");
        try {
            Files.createDirectories(dir());
            Files.writeString(dir().resolve(n + ".snbt"), t.toString());
            return true;
        } catch (IOException e) {
            return false;
        }
    }

    public static CompoundTag load(String name) {
        try {
            CompoundTag t = PresetManager.parse(Files.readString(dir().resolve(PresetManager.clean(name) + ".snbt")));
            if (t != null) t.putBoolean("keepItems", true);
            return t;
        } catch (IOException e) {
            return null;
        }
    }

    public static boolean delete(String name) {
        try {
            return Files.deleteIfExists(dir().resolve(PresetManager.clean(name) + ".snbt"));
        } catch (IOException e) {
            return false;
        }
    }
}
