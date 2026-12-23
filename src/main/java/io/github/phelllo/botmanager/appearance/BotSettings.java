package io.github.phelllo.botmanager.appearance;

import io.github.phelllo.botmanager.config.BotConfig;
import net.minecraft.nbt.CompoundTag;

import java.util.Set;

/** Per-bot configuration (identity, appearance, attributes, AI switches). Backed by NBT. */
public final class BotSettings {
    public static final Set<String> BEHAVIORS = Set.of("IDLE", "FOLLOW", "STAY", "COME", "PATROL", "GUARD", "SIT");
    public static final Set<String> COMBAT_MODES = Set.of("PASSIVE", "DEFENSIVE", "AGGRESSIVE", "BODYGUARD");
    public static final Set<String> WEAPON_PREFS = Set.of("AUTO", "MANUAL", "SWORD", "AXE", "BOW", "CROSSBOW", "TRIDENT");
    public static final Set<String> PICKUP_FILTERS = Set.of("ALL", "GEAR", "FOOD");

    public final CompoundTag tag;

    public BotSettings(CompoundTag tag) {
        this.tag = tag;
        // Added in 1.1: bots saved by 1.0 get the defaults.
        // Retreating is off unless the player turns it on (1.5: older bots are switched off once).
        if (!tag.contains("retreatV2")) {
            tag.putBoolean("retreat", false);
            tag.putBoolean("retreatV2", true);
        }
        if (!tag.contains("human")) tag.putBoolean("human", true);
        // Added in 1.2.
        if (!tag.contains("build")) tag.putBoolean("build", true);
        if (!tag.contains("shield")) tag.putBoolean("shield", true);
        if (!tag.contains("skill")) tag.putString("skill", "NORMAL");
    }

    public static BotSettings create(String name, int color) {
        BotSettings s = new BotSettings(new CompoundTag());
        BotConfig c = BotConfig.get();
        s.tag.putString("name", name);
        s.tag.putString("skin", "");
        s.tag.putBoolean("slim", false);
        s.tag.putInt("color", color);
        s.tag.putBoolean("nametag", true);
        s.tag.putBoolean("glow", false);
        s.tag.putBoolean("highlight", false);
        s.tag.putBoolean("particles", false);
        s.tag.putFloat("scale", 1f);
        s.tag.putDouble("maxHealth", 20);
        s.tag.putDouble("speed", 0.3);
        s.tag.putDouble("damage", 1);
        s.tag.putDouble("range", c.detectionRange);
        s.tag.putDouble("followDist", c.followDistance);
        s.tag.putString("behavior", "FOLLOW");
        s.tag.putBoolean("anger", true);
        s.tag.putString("combat", "DEFENSIVE");
        s.tag.putString("weapon", "AUTO");
        s.tag.putBoolean("autoArmor", true);
        s.tag.putBoolean("autoPickup", true);
        s.tag.putDouble("pickupRadius", c.pickupRadius);
        s.tag.putString("pickupFilter", "GEAR");
        s.tag.putBoolean("respawn", true);
        s.tag.putBoolean("respawnAtOwner", true);
        s.tag.putBoolean("keepItems", true);
        s.tag.putBoolean("medic", false);
        s.tag.putBoolean("loot", false);
        s.tag.putBoolean("smartFood", true);
        s.tag.putBoolean("sleep", false);
        s.tag.putString("natural", "CALM");
        s.tag.putString("team", "");
        return s;
    }

    public String str(String k) { return tag.getStringOr(k, ""); }
    public boolean bool(String k) { return tag.getBooleanOr(k, false); }
    public double num(String k) { return tag.getDoubleOr(k, 0); }
    public int color() { return tag.getIntOr("color", 0x8B5CF6); }
    public String name() { return str("name"); }
    public String behavior() { return str("behavior"); }

    /** Applies one edit coming from the GUI. Returns false if the key or value is not allowed. */
    public boolean set(String key, String value) {
        try {
            switch (key) {
                case "name" -> {
                    String v = value.strip();
                    if (v.isEmpty() || v.length() > 32) return false;
                    tag.putString(key, v);
                }
                case "skin" -> {
                    if (value.length() > 512) return false;
                    tag.putString(key, value.strip());
                }
                case "color" -> tag.putInt(key, Integer.parseInt(value) & 0xFFFFFF);
                case "slim", "nametag", "glow", "highlight", "particles", "anger", "autoArmor", "autoPickup", "respawn",
                     "respawnAtOwner", "keepItems", "medic", "loot", "smartFood", "sleep", "retreat", "human", "build", "shield" -> tag.putBoolean(key, Boolean.parseBoolean(value));
                case "natural" -> { if (!Set.of("OFF", "CALM", "LIVELY").contains(value)) return false; tag.putString(key, value); }
                case "job" -> { if (!io.github.phelllo.botmanager.ai.BotJobs.JOBS.contains(value)) return false; tag.putString(key, value); }
                case "jobRadius" -> tag.putDouble(key, clamp(value, 3, 24));
                case "skill" -> { if (!Set.of("EASY", "NORMAL", "PRO").contains(value)) return false; tag.putString(key, value); }
                case "scale" -> tag.putFloat(key, (float) clamp(value, 0.5, 2));
                case "maxHealth" -> tag.putDouble(key, clamp(value, 1, 1024));
                case "speed" -> tag.putDouble(key, clamp(value, 0.1, 1));
                case "damage" -> tag.putDouble(key, clamp(value, 0, 100));
                case "range" -> tag.putDouble(key, clamp(value, 4, 64));
                case "followDist" -> tag.putDouble(key, clamp(value, 2, 32));
                case "pickupRadius" -> tag.putDouble(key, clamp(value, 1, 32));
                case "combat" -> { if (!COMBAT_MODES.contains(value)) return false; tag.putString(key, value); }
                case "weapon" -> { if (!WEAPON_PREFS.contains(value)) return false; tag.putString(key, value); }
                case "pickupFilter" -> { if (!PICKUP_FILTERS.contains(value)) return false; tag.putString(key, value); }
                default -> { return false; }
            }
            return true;
        } catch (NumberFormatException e) {
            return false;
        }
    }

    private static double clamp(String v, double min, double max) {
        double d = Double.parseDouble(v);
        if (!Double.isFinite(d)) throw new NumberFormatException(v);
        return Math.clamp(d, min, max);
    }
}
