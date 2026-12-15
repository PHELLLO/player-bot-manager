package io.github.phelllo.botmanager.team;

import net.minecraft.nbt.CompoundTag;

/** A named, colored group of bots. Stored in the world's bot data. */
public final class BotTeam {
    public final String id;
    public String name;
    public int color;
    public boolean friendlyFire;
    public boolean cooperate = true;
    /** Empty means every bot keeps its own combat mode. */
    public String combat = "";
    public final String owner;

    public BotTeam(String id, String owner, String name, int color) {
        this.id = id;
        this.owner = owner;
        this.name = name;
        this.color = color;
    }

    public CompoundTag save() {
        CompoundTag t = new CompoundTag();
        t.putString("id", id);
        t.putString("owner", owner);
        t.putString("name", name);
        t.putInt("color", color);
        t.putBoolean("friendlyFire", friendlyFire);
        t.putBoolean("cooperate", cooperate);
        t.putString("combat", combat);
        return t;
    }

    public static BotTeam load(CompoundTag t) {
        BotTeam team = new BotTeam(t.getStringOr("id", ""), t.getStringOr("owner", ""), t.getStringOr("name", "Team"), t.getIntOr("color", 0x3B82F6));
        team.friendlyFire = t.getBooleanOr("friendlyFire", false);
        team.cooperate = t.getBooleanOr("cooperate", true);
        team.combat = t.getStringOr("combat", "");
        return team;
    }
}
