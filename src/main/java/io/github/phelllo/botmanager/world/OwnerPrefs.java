package io.github.phelllo.botmanager.world;

import net.minecraft.nbt.CompoundTag;

import java.util.Locale;
import java.util.Set;

/** Settings that belong to a bot owner rather than to one bot: formation, hate players, safe players. */
public final class OwnerPrefs {
    public static final Set<String> FORMATIONS = Set.of("NONE", "LINE", "CIRCLE", "V");
    public static final String HATE = "HATE", SAFE = "SAFE";

    public final CompoundTag tag;

    public OwnerPrefs(CompoundTag tag) { this.tag = tag; }

    public String formation() { return tag.getStringOr("formation", "NONE"); }

    public boolean setFormation(String f) {
        if (!FORMATIONS.contains(f)) return false;
        tag.putString("formation", f);
        return true;
    }

    public CompoundTag players() {
        if (!tag.contains("players")) tag.put("players", new CompoundTag());
        return tag.getCompoundOrEmpty("players");
    }

    /** Puts a player on one list, taking them off the other. */
    public boolean add(String name, String kind) {
        if (!name.matches("[A-Za-z0-9_.-]{1,32}") || !(kind.equals(HATE) || kind.equals(SAFE))) return false;
        CompoundTag e = new CompoundTag();
        e.putString("name", name);
        e.putString("kind", kind);
        e.putBoolean("on", true);
        players().put(name.toLowerCase(Locale.ROOT), e);
        return true;
    }

    public void toggle(String name) {
        String k = name.toLowerCase(Locale.ROOT);
        if (!players().contains(k)) return;
        CompoundTag e = players().getCompoundOrEmpty(k);
        e.putBoolean("on", !e.getBooleanOr("on", true));
    }

    public void remove(String name) { players().remove(name.toLowerCase(Locale.ROOT)); }

    public boolean is(String name, String kind) {
        CompoundTag e = players().getCompoundOrEmpty(name.toLowerCase(Locale.ROOT));
        return e.getStringOr("kind", "").equals(kind) && e.getBooleanOr("on", false);
    }
}
