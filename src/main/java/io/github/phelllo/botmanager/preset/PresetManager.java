package io.github.phelllo.botmanager.preset;

import io.github.phelllo.botmanager.config.BotConfig;
import io.github.phelllo.botmanager.world.BotRecord;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.TagParser;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

/** Presets are plain SNBT files in config/botmanager/presets, shared by all worlds. */
public final class PresetManager {
    public static Path dir() { return BotConfig.dir().resolve("presets"); }

    public static String clean(String name) {
        String n = name.strip().replaceAll("[^\\p{L}\\p{N} _-]", "");
        if (n.length() > 48) n = n.substring(0, 48);
        if (n.matches("(?i)con|prn|aux|nul|com\\d|lpt\\d")) n = n + "_";
        return n;
    }

    public static List<String> list() {
        if (!Files.isDirectory(dir())) return List.of();
        try (Stream<Path> s = Files.list(dir())) {
            return s.map(p -> p.getFileName().toString()).filter(f -> f.endsWith(".snbt"))
                    .map(f -> f.substring(0, f.length() - 5)).sorted(String.CASE_INSENSITIVE_ORDER).toList();
        } catch (IOException e) {
            return List.of();
        }
    }

    public static CompoundTag fromRecord(BotRecord r, String teamName) {
        r.capture();
        CompoundTag t = new CompoundTag();
        var st = r.settings.tag.copy();
        st.remove("mem");
        t.put("settings", st);
        t.put("entity", r.entityData.copy());
        t.putString("teamName", teamName);
        return t;
    }

    public static boolean save(String name, CompoundTag preset) {
        String n = clean(name);
        if (n.isEmpty()) return false;
        try {
            Files.createDirectories(dir());
            Files.writeString(dir().resolve(n + ".snbt"), preset.toString());
            return true;
        } catch (IOException e) {
            return false;
        }
    }

    public static CompoundTag load(String name) {
        try {
            return parse(Files.readString(dir().resolve(clean(name) + ".snbt")));
        } catch (IOException e) {
            return null;
        }
    }

    public static CompoundTag parse(String snbt) {
        try {
            CompoundTag t = TagParser.parseCompoundFully(snbt);
            return t.getCompound("settings").isPresent() ? t : null;
        } catch (Exception e) {
            return null;
        }
    }

    public static boolean delete(String name) {
        try {
            return Files.deleteIfExists(dir().resolve(clean(name) + ".snbt"));
        } catch (IOException e) {
            return false;
        }
    }

    /** Test hook: players listed here are treated as being in survival mode. */
    public static final java.util.Set<java.util.UUID> SURVIVAL_FOR_TESTS = java.util.concurrent.ConcurrentHashMap.newKeySet();

    public static boolean mayCopyItems(net.minecraft.server.level.ServerPlayer p) {
        return p.isCreative() && !SURVIVAL_FOR_TESTS.contains(p.getUUID());
    }

    /** Items only travel with a preset or duplicate in Creative mode, so survival players can't copy gear for free. */
    public static void stripItems(CompoundTag entity) {
        for (String k : new String[]{"BotItems", "equipment", "ArmorItems", "HandItems"}) entity.remove(k);
    }
}
