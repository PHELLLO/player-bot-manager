package io.github.phelllo.botmanager.world;

import io.github.phelllo.botmanager.BotManagerMod;
import io.github.phelllo.botmanager.team.BotTeam;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/** Bots and teams of one world save. */
public final class BotWorldData extends SavedData {
    public final Map<UUID, BotRecord> bots = new LinkedHashMap<>();
    public final Map<String, BotTeam> teams = new LinkedHashMap<>();

    public static final SavedDataType<BotWorldData> TYPE = new SavedDataType<>(
            Identifier.fromNamespaceAndPath(BotManagerMod.ID, "bots"),
            BotWorldData::new,
            CompoundTag.CODEC.xmap(BotWorldData::load, BotWorldData::save),
            DataFixTypes.SAVED_DATA_COMMAND_STORAGE);

    public static BotWorldData get(MinecraftServer server) {
        return server.getDataStorage().computeIfAbsent(TYPE);
    }

    public CompoundTag save() {
        CompoundTag t = new CompoundTag();
        ListTag b = new ListTag();
        for (BotRecord r : bots.values()) b.add(r.save());
        t.put("bots", b);
        ListTag tm = new ListTag();
        for (BotTeam team : teams.values()) tm.add(team.save());
        t.put("teams", tm);
        return t;
    }

    public static BotWorldData load(CompoundTag t) {
        BotWorldData d = new BotWorldData();
        ListTag b = t.getListOrEmpty("bots");
        for (int i = 0; i < b.size(); i++) {
            try {
                BotRecord r = BotRecord.load((CompoundTag) b.get(i));
                d.bots.put(r.id, r);
            } catch (RuntimeException e) {
                e.printStackTrace();
            }
        }
        ListTag tm = t.getListOrEmpty("teams");
        for (int i = 0; i < tm.size(); i++) {
            BotTeam team = BotTeam.load((CompoundTag) tm.get(i));
            d.teams.put(team.id, team);
        }
        return d;
    }
}
