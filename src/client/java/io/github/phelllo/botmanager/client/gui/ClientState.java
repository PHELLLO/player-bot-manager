package io.github.phelllo.botmanager.client.gui;

import com.google.gson.Gson;
import io.github.phelllo.botmanager.config.BotConfig;
import io.github.phelllo.botmanager.net.BotNet;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;

import java.util.ArrayList;
import java.util.List;

/** The client's copy of the server's bot list, teams, presets and settings. */
public final class ClientState {
    public static List<CompoundTag> bots = List.of();
    public static List<CompoundTag> teams = List.of();
    public static List<String> presets = List.of();
    public static List<String> fighters = List.of();
    public static BotConfig config = new BotConfig();
    public static String message = "";
    public static long messageUntil;

    public static final java.util.Set<String> ticked = new java.util.LinkedHashSet<>();
    public static String formation = "NONE";
    public static boolean noRespawn, nullNoRespawn = true, pvpNoRespawn = true;
    public static net.minecraft.nbt.CompoundTag players = new net.minecraft.nbt.CompoundTag();

    public static void accept(CompoundTag data) {
        formation = data.getStringOr("formation", "NONE");
        noRespawn = data.getBooleanOr("noRespawn", false);
        nullNoRespawn = data.getBooleanOr("nullNoRespawn", true);
        pvpNoRespawn = data.getBooleanOr("pvpNoRespawn", true);
        players = data.getCompoundOrEmpty("players");
        bots = compounds(data.getListOrEmpty("bots"));
        teams = compounds(data.getListOrEmpty("teams"));
        ListTag p = data.getListOrEmpty("presets");
        List<String> names = new ArrayList<>();
        for (int i = 0; i < p.size(); i++) p.get(i).asString().ifPresent(names::add);
        presets = names;
        ListTag fl = data.getListOrEmpty("fighters");
        List<String> fnames = new ArrayList<>();
        for (int i = 0; i < fl.size(); i++) fl.get(i).asString().ifPresent(fnames::add);
        fighters = fnames;
        BotConfig c = new Gson().fromJson(data.getStringOr("config", "{}"), BotConfig.class);
        if (c != null) config = c;
        String m = data.getStringOr("message", "");
        if (!m.isEmpty()) show(m);
    }

    public static void show(String text) {
        message = text;
        messageUntil = System.currentTimeMillis() + 4500;
    }

    private static List<CompoundTag> compounds(ListTag list) {
        List<CompoundTag> out = new ArrayList<>();
        for (int i = 0; i < list.size(); i++) if (list.get(i) instanceof CompoundTag t) out.add(t);
        return out;
    }

    public static void send(String action, String bot, String key, String value) {
        CompoundTag t = new CompoundTag();
        t.putString("action", action);
        if (bot != null) t.putString("bot", bot);
        if (key != null) t.putString("key", key);
        if (value != null) t.putString("value", value);
        send(t);
    }

    /** Order for all bots, or only the ticked ones. */
    public static void sendAll(String order) {
        ticked.retainAll(bots.stream().map(b -> b.getStringOr("id", "")).collect(java.util.stream.Collectors.toSet()));
        send("all", null, String.join(",", ticked), order);
    }

    public static void send(CompoundTag t) {
        if (ClientPlayNetworking.canSend(BotNet.Action.TYPE)) ClientPlayNetworking.send(new BotNet.Action(t));
        else show("This server doesn't have Player Bot Manager installed");
    }
}
