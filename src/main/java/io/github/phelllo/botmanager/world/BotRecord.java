package io.github.phelllo.botmanager.world;

import io.github.phelllo.botmanager.appearance.BotSettings;
import io.github.phelllo.botmanager.entity.BotEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Everything known about one bot. This is the single source of truth: bot entities are never
 * written to chunks, they are recreated from their record, which is what prevents duplicates.
 */
public final class BotRecord {
    public final UUID id;
    public final UUID owner;
    public final BotSettings settings;
    public String dimension;
    public double x, y, z;
    public CompoundTag entityData = new CompoundTag();
    public boolean dead;
    public int respawnTicks;
    public final List<BlockPos> patrol = new ArrayList<>();
    public BlockPos guard;
    public BlockPos home;
    public int kills, deaths;
    public float damageDealt, damageReceived;
    public long aliveTicks;

    /** The entity currently representing this bot, or null while unloaded or dead. */
    public transient BotEntity entity;
    private transient io.github.phelllo.botmanager.ai.mind.BotMemory memory;

    /** What this bot has learned. Kept with the record, so it survives restarts and respawns. */
    public io.github.phelllo.botmanager.ai.mind.BotMemory memory() {
        if (memory == null) memory = io.github.phelllo.botmanager.ai.mind.BotMemory.read(settings.tag);
        return memory;
    }

    public BotRecord(UUID id, UUID owner, BotSettings settings) {
        this.id = id;
        this.owner = owner;
        this.settings = settings;
    }

    public void capture() {
        if (entity != null && !dead) entity.captureInto(this);
    }

    public CompoundTag save() {
        capture();
        CompoundTag t = new CompoundTag();
        t.putString("id", id.toString());
        t.putString("owner", owner.toString());
        if (memory != null) memory.write(settings.tag);
        t.put("settings", settings.tag.copy());
        t.putString("dimension", dimension);
        t.putDouble("x", x);
        t.putDouble("y", y);
        t.putDouble("z", z);
        t.put("entity", entityData.copy());
        t.putBoolean("dead", dead);
        t.putInt("respawnTicks", respawnTicks);
        ListTag points = new ListTag();
        for (BlockPos p : patrol) points.add(pos(p));
        t.put("patrol", points);
        if (guard != null) t.put("guard", pos(guard));
        if (home != null) t.put("home", pos(home));
        t.putInt("kills", kills);
        t.putInt("deaths", deaths);
        t.putFloat("damageDealt", damageDealt);
        t.putFloat("damageReceived", damageReceived);
        t.putLong("aliveTicks", aliveTicks);
        return t;
    }

    public static BotRecord load(CompoundTag t) {
        BotRecord r = new BotRecord(UUID.fromString(t.getStringOr("id", "")), UUID.fromString(t.getStringOr("owner", "")),
                new BotSettings(t.getCompoundOrEmpty("settings")));
        r.dimension = t.getStringOr("dimension", "minecraft:overworld");
        r.x = t.getDoubleOr("x", 0);
        r.y = t.getDoubleOr("y", 0);
        r.z = t.getDoubleOr("z", 0);
        r.entityData = t.getCompoundOrEmpty("entity");
        r.dead = t.getBooleanOr("dead", false);
        r.respawnTicks = t.getIntOr("respawnTicks", 0);
        ListTag points = t.getListOrEmpty("patrol");
        for (int i = 0; i < points.size(); i++) r.patrol.add(pos((CompoundTag) points.get(i)));
        t.getCompound("guard").ifPresent(c -> r.guard = pos(c));
        t.getCompound("home").ifPresent(c -> r.home = pos(c));
        r.kills = t.getIntOr("kills", 0);
        r.deaths = t.getIntOr("deaths", 0);
        r.damageDealt = t.getFloatOr("damageDealt", 0);
        r.damageReceived = t.getFloatOr("damageReceived", 0);
        r.aliveTicks = t.getLongOr("aliveTicks", 0);
        return r;
    }

    private static CompoundTag pos(BlockPos p) {
        CompoundTag t = new CompoundTag();
        t.putInt("x", p.getX());
        t.putInt("y", p.getY());
        t.putInt("z", p.getZ());
        return t;
    }

    private static BlockPos pos(CompoundTag t) {
        return new BlockPos(t.getIntOr("x", 0), t.getIntOr("y", 0), t.getIntOr("z", 0));
    }
}
