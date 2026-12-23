package io.github.phelllo.botmanager.ai.mind;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * What a bot has learned. It is small and bounded on purpose, and it is saved with the bot's record,
 * so bots remember across restarts: where they got hurt or died, which kinds of mobs are dangerous,
 * which players attacked them, where they got stuck, and which parts of the area they have already seen.
 */
public final class BotMemory {
    public static final class Danger {
        public int x, y, z;
        public String kind;
        public float weight;
    }

    public static final class Foe {
        public float hurt;
        public int kills, losses, seen;
    }

    private static final int MAX_DANGERS = 24, MAX_FOES = 24, MAX_GRUDGES = 8, MAX_VISITED = 96;

    private final List<Danger> dangers = new ArrayList<>();
    private final Map<String, Foe> foes = new LinkedHashMap<>();
    private final Map<UUID, Float> grudges = new LinkedHashMap<>();
    private final ArrayDeque<Long> visited = new ArrayDeque<>();
    public boolean dirty;

    public static BotMemory read(CompoundTag settings) {
        BotMemory m = new BotMemory();
        CompoundTag t = settings.getCompoundOrEmpty("mem");
        ListTag ds = t.getListOrEmpty("dangers");
        for (int i = 0; i < ds.size(); i++) {
            CompoundTag c = ds.getCompoundOrEmpty(i);
            Danger d = new Danger();
            d.x = c.getIntOr("x", 0);
            d.y = c.getIntOr("y", 0);
            d.z = c.getIntOr("z", 0);
            d.kind = c.getStringOr("k", "?");
            d.weight = c.getFloatOr("w", 1);
            m.dangers.add(d);
        }
        CompoundTag fs = t.getCompoundOrEmpty("foes");
        for (String k : fs.keySet()) {
            CompoundTag c = fs.getCompoundOrEmpty(k);
            Foe f = new Foe();
            f.hurt = c.getFloatOr("hurt", 0);
            f.kills = c.getIntOr("kills", 0);
            f.losses = c.getIntOr("losses", 0);
            f.seen = c.getIntOr("seen", 0);
            m.foes.put(k, f);
        }
        CompoundTag gs = t.getCompoundOrEmpty("grudges");
        for (String k : gs.keySet()) {
            try {
                m.grudges.put(UUID.fromString(k), gs.getFloatOr(k, 0));
            } catch (IllegalArgumentException ignored) {
            }
        }
        ListTag vs = t.getListOrEmpty("visited");
        for (int i = 0; i < vs.size(); i++) m.visited.add(vs.getCompoundOrEmpty(i).getLongOr("c", 0));
        return m;
    }

    public void write(CompoundTag settings) {
        CompoundTag t = new CompoundTag();
        ListTag ds = new ListTag();
        for (Danger d : dangers) {
            CompoundTag c = new CompoundTag();
            c.putInt("x", d.x);
            c.putInt("y", d.y);
            c.putInt("z", d.z);
            c.putString("k", d.kind);
            c.putFloat("w", d.weight);
            ds.add(c);
        }
        t.put("dangers", ds);
        CompoundTag fs = new CompoundTag();
        for (var e : foes.entrySet()) {
            CompoundTag c = new CompoundTag();
            c.putFloat("hurt", e.getValue().hurt);
            c.putInt("kills", e.getValue().kills);
            c.putInt("losses", e.getValue().losses);
            c.putInt("seen", e.getValue().seen);
            fs.put(e.getKey(), c);
        }
        t.put("foes", fs);
        CompoundTag gs = new CompoundTag();
        for (var e : grudges.entrySet()) gs.putFloat(e.getKey().toString(), e.getValue());
        t.put("grudges", gs);
        ListTag vs = new ListTag();
        for (long v : visited) {
            CompoundTag c = new CompoundTag();
            c.putLong("c", v);
            vs.add(c);
        }
        t.put("visited", vs);
        settings.put("mem", t);
        dirty = false;
    }

    // ---- dangerous places ------------------------------------------------------------------

    /** Remembers a place that hurt or killed the bot. Repeats near the same spot make it count for more. */
    public void addDanger(BlockPos p, String kind, float weight) {
        for (Danger d : dangers) {
            if (d.kind.equals(kind) && Math.abs(d.x - p.getX()) <= 4 && Math.abs(d.y - p.getY()) <= 4 && Math.abs(d.z - p.getZ()) <= 4) {
                d.weight = Math.min(10, d.weight + weight);
                dirty = true;
                return;
            }
        }
        Danger d = new Danger();
        d.x = p.getX();
        d.y = p.getY();
        d.z = p.getZ();
        d.kind = kind;
        d.weight = weight;
        dangers.add(d);
        if (dangers.size() > MAX_DANGERS) {
            Danger weakest = dangers.get(0);
            for (Danger o : dangers) if (o.weight < weakest.weight) weakest = o;
            dangers.remove(weakest);
        }
        dirty = true;
    }

    /** Total weight of remembered dangers within {@code radius} blocks of a point. */
    public float dangerNear(Vec3 p, double radius, String kind) {
        float sum = 0;
        double r2 = radius * radius;
        for (Danger d : dangers) {
            if (kind != null && !d.kind.equals(kind)) continue;
            double dx = d.x + 0.5 - p.x, dy = d.y - p.y, dz = d.z + 0.5 - p.z;
            if (dx * dx + dy * dy + dz * dz <= r2) sum += d.weight;
        }
        return sum;
    }

    public float dangerNear(Vec3 p, double radius) { return dangerNear(p, radius, null); }

    public int dangerCount() { return dangers.size(); }

    // ---- foes ----------------------------------------------------------------------------

    public Foe foe(String type) {
        Foe f = foes.get(type);
        if (f == null) {
            f = new Foe();
            foes.put(type, f);
            if (foes.size() > MAX_FOES) foes.remove(foes.keySet().iterator().next());
        }
        return f;
    }

    public Foe peekFoe(String type) { return foes.get(type); }

    /** 1 = no experience. Above 1 means this kind of mob has hurt or beaten the bot before. Below 1 means it is an old victim. */
    public float threatFactor(String type) {
        Foe f = foes.get(type);
        if (f == null) return 1f;
        float v = 1f + Math.min(1.2f, f.hurt / 40f) + Math.min(1f, f.losses * 0.4f) - Math.min(0.35f, f.kills * 0.03f);
        return Math.max(0.65f, v);
    }

    public int foeTypes() { return foes.size(); }

    // ---- players -------------------------------------------------------------------------

    public void addGrudge(UUID player, float amount) {
        grudges.merge(player, amount, Float::sum);
        if (grudges.size() > MAX_GRUDGES) grudges.remove(grudges.keySet().iterator().next());
        dirty = true;
    }

    public float grudge(UUID player) { return grudges.getOrDefault(player, 0f); }

    public void forgive(UUID player) {
        if (grudges.remove(player) != null) dirty = true;
    }

    // ---- exploration ---------------------------------------------------------------------

    private static long cell(BlockPos p) {
        return (((long) Math.floorDiv(p.getX(), 6)) << 32) ^ (Math.floorDiv(p.getZ(), 6) & 0xFFFFFFFFL);
    }

    public void markVisited(BlockPos p) {
        long c = cell(p);
        if (visited.contains(c)) return;
        visited.addLast(c);
        if (visited.size() > MAX_VISITED) visited.removeFirst();
        dirty = true;
    }

    public boolean wasVisited(BlockPos p) { return visited.contains(cell(p)); }

    public int visitedCount() { return visited.size(); }
}
