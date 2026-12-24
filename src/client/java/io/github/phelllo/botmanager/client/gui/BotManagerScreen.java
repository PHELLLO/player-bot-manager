package io.github.phelllo.botmanager.client.gui;

import io.github.phelllo.botmanager.client.BotManagerClient;
import io.github.phelllo.botmanager.client.skin.SkinManager;
import io.github.phelllo.botmanager.config.BotConfig;
import io.github.phelllo.botmanager.preset.PresetManager;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.PlayerFaceExtractor;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.LivingEntity;

import java.nio.file.Files;
import java.util.*;
import java.util.function.Consumer;

/** The Player Manager (Right Shift). Nine tabs, drawn by hand in a dark client-style theme. */
public class BotManagerScreen extends net.minecraft.client.gui.screens.Screen {
    public enum Tab {
        HOME("Home", "⌂"), CUSTOMIZE("Customize", "✎"), INVENTORY("Inventory", "▣"), AI("AI", "⚙"),
        COMBAT("Combat", "⚔"), PVP("PvP", "◆"), ADMIN("Admin", "☠"), NULL("NULL", "◼"), TEAMS("Teams", "⚑"), PRESETS("Presets", "★"), SETTINGS("Settings", "☰");
        final String label, icon;
        Tab(String label, String icon) { this.label = label; this.icon = icon; }
    }

    private static Tab tab = Tab.HOME;
    private static String selected = "";
    private static String selectedTeam = "";

    private int px, py, pw, ph;           // panel
    private int cx, cy, cw, ch;           // scrollable content area
    private int scroll, contentHeight;
    private int mouseX, mouseY;
    private int ticks;
    private final long openedAt = System.currentTimeMillis();
    private final List<Hit> hits = new ArrayList<>();
    private final Map<String, Float> hover = new HashMap<>();
    private Hit dragging;
    private double dragValue;
    private String armed = "";            // id of a destructive button waiting for its confirming click
    private long armedUntil;
    private EditBox search, name, url, teamName, presetName, playerName, fighterName;
    private static int aiPage = 0;
    private static int pvpPage = 0, pvpNullCount = 35, pvpFighterCount = 1;
    private String boundBot = "";
    private int fileIndex;

    private record Hit(String id, int x, int y, int w, int h, Runnable click, double min, double max, Consumer<Double> slide) {
        boolean contains(double mx, double my) { return mx >= x && mx < x + w && my >= y && my < y + h; }
    }

    public BotManagerScreen() {
        super(Component.literal("Player Bot Manager"));
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    public static void openTab(Tab t) {
        tab = t;
        if (net.minecraft.client.Minecraft.getInstance().gui.screen() instanceof BotManagerScreen s) s.scroll = 0;
    }

    @Override
    protected void init() {
        layout();
        search = box(search, "Search bots...", 64);
        name = box(name, "Bot name", 32);
        url = box(url, "https://.../skin.png", 500);
        teamName = box(teamName, "Team name", 32);
        presetName = box(presetName, "Preset name", 48);
        fighterName = box(fighterName, "Fighter name", 48);
        playerName = box(playerName, "Player name", 32);
        ClientState.send("refresh", null, null, null);
    }

    private void layout() {
        Appearance look = Appearance.get();
        pw = Math.min(width - 12, look.panelWidth());
        ph = Math.min(height - 12, look.panelHeight());
        px = (width - pw) / 2;
        py = (height - ph) / 2;
        cx = px + 98;
        cy = py + 28;
        cw = pw - 104;
        ch = ph - 46;
    }

    private EditBox box(EditBox old, String hint, int max) {
        EditBox b = new EditBox(font, 0, 0, 100, 16, Component.literal(hint));
        b.setMaxLength(max);
        b.setHint(Component.literal(hint));
        if (old != null) b.setValue(old.getValue());
        b.setVisible(false);
        return addRenderableWidget(b);
    }

    @Override
    public void tick() {
        if (++ticks % 10 == 0) ClientState.send("refresh", null, null, null);
    }

    private CompoundTag bot() {
        for (CompoundTag b : ClientState.bots) if (b.getStringOr("id", "").equals(selected)) return b;
        if (ClientState.bots.isEmpty()) return null;
        selected = ClientState.bots.get(0).getStringOr("id", "");
        return ClientState.bots.get(0);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g) {
        hits.clear();
        for (EditBox b : List.of(search, name, url, teamName, presetName, playerName, fighterName)) b.setVisible(false);
        float open = Appearance.get().animations ? Math.min(1f, (System.currentTimeMillis() - openedAt) / 180f) : 1f;
        open = 1 - (1 - open) * (1 - open);
        g.fill(0, 0, width, height, Ui.mix(0x00000000, Appearance.get().dimColor(), open));
        int slide = (int) ((1 - open) * 10);
        Ui.rounded(g, px - 1, py - 1 + slide, pw + 2, ph + 2, 7, Ui.mix(Ui.PURPLE, Ui.BLUE, 0.5f));
        Ui.rounded(g, px, py + slide, pw, ph, 6, Ui.BG);
        Ui.rounded(g, px + 4, py + 4 + slide, 90, ph - 8, 5, Ui.PANEL);

        g.text(font, "PLAYER BOT", px + 14, py + 12 + slide, Ui.PURPLE, false);
        g.text(font, "MANAGER", px + 14, py + 22 + slide, Ui.BLUE, false);
        int ty = py + 40;
        int th = Math.min(25, (ph - 48) / Tab.values().length);
        for (Tab t : Tab.values()) {
            String id = "tab:" + t;
            float h = anim(id, px + 8, ty, 82, th - 3);
            boolean on = t == tab;
            Ui.rounded(g, px + 8, ty, 82, th - 3, 4, on ? Ui.PURPLE : Ui.mix(Ui.PANEL, Ui.FIELD_HOVER, h));
            if (on) g.fill(px + 8, ty + 4, px + 10, ty + th - 7, Ui.BLUE);
            g.text(font, t.icon, px + 15, ty + (th - 11) / 2, on ? 0xFFFFFFFF : Ui.BLUE, false);
            g.text(font, t.label, px + 28, ty + (th - 11) / 2, on ? 0xFFFFFFFF : Ui.mix(Ui.DIM, Ui.TEXT, h), false);
            hits.add(new Hit(id, px + 8, ty, 82, th - 3, () -> { tab = t; scroll = 0; armed = ""; setFocused(null); }, 0, 0, null));
            ty += th;
        }

        g.text(font, tab.label.toUpperCase(Locale.ROOT), cx + 2, py + 11 + slide, Ui.TEXT, false);
        button(g, "close", "✕", px + pw - 24, py + 6, 18, 17, Ui.RED, this::onClose);

        int firstContentHit = hits.size();
        g.enableScissor(cx, cy, cx + cw, cy + ch);
        int y = cy - scroll;
        int end = switch (tab) {
            case HOME -> home(g, y);
            case CUSTOMIZE -> customize(g, y);
            case INVENTORY -> inventory(g, y);
            case AI -> ai(g, y);
            case COMBAT -> combat(g, y);
            case ADMIN -> admin(g, y);
            case NULL -> nullTab(g, y);
            case PVP -> pvp(g, y);
            case TEAMS -> teams(g, y);
            case PRESETS -> presets(g, y);
            case SETTINGS -> settings(g, y);
        };
        g.disableScissor();
        contentHeight = end - y;
        scroll = Math.clamp(scroll, 0, Math.max(0, contentHeight - ch));
        // Controls scrolled out of view must not react to clicks.
        hits.subList(firstContentHit, hits.size()).removeIf(hit -> hit.y + hit.h <= cy || hit.y >= cy + ch);
        if (contentHeight > ch) {
            int bar = Math.max(16, ch * ch / contentHeight);
            int by = cy + (ch - bar) * scroll / (contentHeight - ch);
            Ui.rounded(g, px + pw - 5, by, 3, bar, 1, Ui.PURPLE);
        }
        if (System.currentTimeMillis() < ClientState.messageUntil) {
            String m = font.width(ClientState.message) > cw ? font.plainSubstrByWidth(ClientState.message, cw - 10) + "..." : ClientState.message;
            g.text(font, m, cx + 2, py + ph - 13, Ui.GREEN, false);
        }
        super.extractRenderState(g);
    }

    // ------------------------------------------------------------ widgets

    private float anim(String id, int x, int y, int w, int h) {
        boolean over = mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + h;
        float v = hover.getOrDefault(id, 0f);
        v = Appearance.get().animations ? v + ((over ? 1f : 0f) - v) * 0.35f : (over ? 1f : 0f);
        hover.put(id, v);
        return v;
    }

    private void button(GuiGraphicsExtractor g, String id, String label, int x, int y, int w, int h, int color, Runnable click) {
        float t = anim(id, x, y, w, h);
        int grow = t > 0.6f ? 1 : 0;
        Ui.rounded(g, x - grow, y - grow, w + grow * 2, h + grow * 2, 4, Ui.mix(color, 0xFFFFFFFF, t * 0.18f));
        String s = font.width(label) > w - 4 ? font.plainSubstrByWidth(label, w - 4) : label;
        g.text(font, s, x + (w - font.width(s)) / 2, y + (h - 8) / 2, 0xFFFFFFFF, false);
        hits.add(new Hit(id, x, y, w, h, click, 0, 0, null));
    }

    /** A red button that must be clicked twice within three seconds. */
    private void danger(GuiGraphicsExtractor g, String id, String label, int x, int y, int w, int h, Runnable confirmed) {
        boolean waiting = armed.equals(id) && System.currentTimeMillis() < armedUntil;
        button(g, id, waiting ? "Sure?" : label, x, y, w, h, waiting ? Ui.RED_HOVER : Ui.RED, () -> {
            if (waiting) {
                armed = "";
                confirmed.run();
            } else {
                armed = id;
                armedUntil = System.currentTimeMillis() + 3000;
            }
        });
    }

    private int toggle(GuiGraphicsExtractor g, String id, String label, boolean on, int y, Consumer<Boolean> change) {
        float t = anim(id, cx, y, cw - 8, 20);
        Ui.rounded(g, cx, y, cw - 8, 20, 4, Ui.mix(Ui.CARD, Ui.FIELD, t));
        g.text(font, label, cx + 8, y + 6, Ui.TEXT, false);
        int sx = cx + cw - 8 - 34;
        Ui.rounded(g, sx, y + 4, 26, 12, 6, on ? Ui.GREEN : 0xFF4B5563);
        Ui.rounded(g, sx + (on ? 15 : 1), y + 5, 10, 10, 5, 0xFFFFFFFF);
        hits.add(new Hit(id, cx, y, cw - 8, 20, () -> change.accept(!on), 0, 0, null));
        return y + 24;
    }

    private int slider(GuiGraphicsExtractor g, String id, String label, double value, double min, double max, String format, int color, int y, Consumer<Double> commit) {
        double shown = dragging != null && dragging.id.equals(id) ? dragValue : value;
        Ui.rounded(g, cx, y, cw - 8, 30, 4, Ui.CARD);
        g.text(font, label, cx + 8, y + 5, Ui.TEXT, false);
        String text = String.format(Locale.ROOT, format, shown);
        g.text(font, text, cx + cw - 16 - font.width(text), y + 5, Ui.DIM, false);
        int tx = cx + 8, tw = cw - 24, tyy = y + 19;
        Ui.rounded(g, tx, tyy, tw, 4, 2, Ui.FIELD);
        double f = Math.clamp((shown - min) / (max - min), 0, 1);
        Ui.rounded(g, tx, tyy, Math.max(4, (int) (tw * f)), 4, 2, color);
        float t = anim(id, cx, y, cw - 8, 30);
        int knob = 8 + (t > 0.5f ? 2 : 0);
        Ui.rounded(g, tx + (int) ((tw - 8) * f) - (knob - 8) / 2, tyy + 2 - knob / 2, knob, knob, knob / 2, 0xFFFFFFFF);
        hits.add(new Hit(id, tx, y + 13, tw, 16, null, min, max, commit));
        return y + 34;
    }

    private int heading(GuiGraphicsExtractor g, String text, int y) {
        g.text(font, text, cx + 2, y + 5, Ui.BLUE, false);
        g.fill(cx + 8 + font.width(text), y + 9, cx + cw - 8, y + 10, Ui.FIELD);
        return y + 19;
    }

    private int note(GuiGraphicsExtractor g, String text, int y) {
        for (var line : font.split(Component.literal(text), cw - 12)) {
            g.text(font, line, cx + 3, y + 1, Ui.DIM, false);
            y += 10;
        }
        return y + 4;
    }

    private void place(EditBox b, int x, int y, int w) {
        b.setX(x);
        b.setY(y);
        b.setWidth(w);
        b.setVisible(y >= cy - 2 && y + 16 <= cy + ch + 2);
    }

    private void set(CompoundTag b, String key, Object value) {
        ClientState.send("set", b.getStringOr("id", ""), key, String.valueOf(value));
        CompoundTag s = b.getCompoundOrEmpty("settings");
        // Show the change immediately; the server's reply confirms it a moment later.
        if (value instanceof Boolean v) s.putBoolean(key, v);
    }

    private static String fmt(double v) {
        return String.format(Locale.ROOT, "%.2f", v);
    }

    /** Row for choosing which bot the current tab edits. Returns null (and explains) if there are none. */
    private CompoundTag picker(GuiGraphicsExtractor g, int y) {
        CompoundTag b = bot();
        if (b == null) {
            note(g, "You don't have any bots yet. Go to Home and press + to spawn one.", y + 6);
            return null;
        }
        Ui.rounded(g, cx, y, cw - 8, 22, 4, Ui.CARD);
        String n = b.getCompoundOrEmpty("settings").getStringOr("name", "?");
        face(g, b, cx + 30, y + 3, 16);
        g.text(font, n, cx + 52, y + 7, Ui.TEXT, false);
        button(g, "prevBot", "<", cx + 3, y + 3, 20, 16, Ui.FIELD_HOVER, () -> cycleBot(-1));
        button(g, "nextBot", ">", cx + cw - 31, y + 3, 20, 16, Ui.FIELD_HOVER, () -> cycleBot(1));
        return b;
    }

    private void cycleBot(int step) {
        List<CompoundTag> list = ClientState.bots;
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).getStringOr("id", "").equals(selected)) {
                selected = list.get(Math.floorMod(i + step, list.size())).getStringOr("id", "");
                return;
            }
        }
    }

    private void face(GuiGraphicsExtractor g, CompoundTag b, int x, int y, int size) {
        String skin = b.getCompoundOrEmpty("settings").getStringOr("skin", "");
        PlayerFaceExtractor.extractRenderState(g, SkinManager.texture(skin), x, y, size, true, false, -1);
    }

    private LivingEntity entityOf(CompoundTag b) {
        int id = b.getIntOr("entity", -1);
        Minecraft mc = Minecraft.getInstance();
        if (id < 0 || mc.level == null) return null;
        return mc.level.getEntity(id) instanceof LivingEntity e ? e : null;
    }

    private CompoundTag team(String id) {
        for (CompoundTag t : ClientState.teams) if (t.getStringOr("id", "").equals(id)) return t;
        return null;
    }

    // ------------------------------------------------------------ tabs

    private int home(GuiGraphicsExtractor g, int y) {
        place(search, cx, y + 3, cw - 176);
        button(g, "spawn", "+  Spawn bot", cx + cw - 170, y, 96, 22, Ui.PURPLE, () -> ClientState.send("spawn", null, null, null));
        danger(g, "deleteAll", "Delete all", cx + cw - 70, y, 62, 22, () -> ClientState.send("deleteAll", null, null, null));
        y += 28;
        boolean allHelp = !ClientState.bots.isEmpty() && ClientState.bots.stream().allMatch(b -> b.getCompoundOrEmpty("settings").getBooleanOr("stuckHelp", false));
        y = toggle(g, "allStuckHelp", "Bot stuck help for all bots (pearl, dig, fly, build)", allHelp, y, v -> ClientState.send("all", null, "", v ? "stuckHelpOn" : "stuckHelpOff"));
        y = toggle(g, "prefNoRespawn", "No bot respawn at all (dead bots are gone)", ClientState.noRespawn, y, v -> ClientState.send("pref", null, "noRespawn", String.valueOf(v)));
        ClientState.ticked.retainAll(ClientState.bots.stream().map(b -> b.getStringOr("id", "")).collect(java.util.stream.Collectors.toSet()));
        int ticked = ClientState.ticked.size();
        g.text(font, ticked == 0 ? "Tick boxes, then order:" : ticked + " ticked, order them:", cx + 2, y + 6, ticked == 0 ? Ui.DIM : Ui.TEXT, false);
        if (ticked > 0 || ClientState.bots.size() > 1) {
            int ox = cx + cw - 8 - 5 * 41 - 4;
            String[][] orders = {{"follow", "Follow"}, {"stay", "Stay"}, {"guard", "Guard"}, {"attack", "Attack"}};
            for (int i = 0; i < 4; i++) {
                String[] o = orders[i];
                button(g, "sel:" + o[0], o[1], ox + i * 41, y, 38, 18, Ui.BLUE, () -> ClientState.sendAll(o[0]));
            }
            boolean all = ticked == ClientState.bots.size();
            button(g, "sel:all", all ? "None" : "All", ox + 4 * 41, y, 38, 18, Ui.FIELD_HOVER, () -> {
                ClientState.ticked.clear();
                if (!all) for (CompoundTag b : ClientState.bots) ClientState.ticked.add(b.getStringOr("id", ""));
            });
        }
        y += 24;
        String q = search.getValue().toLowerCase(Locale.ROOT);
        int shown = 0;
        for (CompoundTag b : ClientState.bots) {
            CompoundTag s = b.getCompoundOrEmpty("settings");
            String n = s.getStringOr("name", "?");
            if (!q.isEmpty() && !n.toLowerCase(Locale.ROOT).contains(q)) continue;
            shown++;
            String id = b.getStringOr("id", "");
            float t = anim("card:" + id, cx, y, cw - 8, 58);
            Ui.rounded(g, cx, y, cw - 8, 58, 6, Ui.mix(Ui.CARD, Ui.FIELD, t));
            CompoundTag team = team(s.getStringOr("team", ""));
            int teamColor = 0xFF000000 | (team != null ? team.getIntOr("color", 0) : s.getIntOr("color", 0x8B5CF6));
            Ui.rounded(g, cx + 2, y + 6, 3, 46, 1, teamColor);
            face(g, b, cx + 11, y + 8, 28);
            g.text(font, n, cx + 47, y + 7, Ui.TEXT, false);
            boolean on = ClientState.ticked.contains(id);
            button(g, "tick:" + id, on ? "x" : "", cx + cw - 8 - 20, y + 6, 14, 14, on ? Ui.PURPLE : Ui.FIELD_HOVER, () -> {
                if (!ClientState.ticked.remove(id)) ClientState.ticked.add(id);
            });
            String sub = b.getStringOr("status", "") + (team != null ? "  •  " + team.getStringOr("name", "") : "");
            g.text(font, font.plainSubstrByWidth(sub, cw - 62), cx + 47, y + 19, Ui.DIM, false);
            float hp = b.getFloatOr("health", 0), max = Math.max(1, b.getFloatOr("maxHealth", 20));
            Ui.rounded(g, cx + 11, y + 40, 28, 5, 2, 0xFF450A0A);
            if (hp > 0) Ui.rounded(g, cx + 11, y + 40, Math.max(3, (int) (28 * Math.min(1, hp / max))), 5, 2, hp / max > 0.35 ? Ui.GREEN : Ui.RED_HOVER);
            String health = (int) Math.ceil(hp) + "/" + (int) max;
            g.text(font, health, cx + 25 - font.width(health) / 2, y + 47, Ui.DIM, false);
            int room = cw - 8 - 47 - 6;
            int bw = (room - 12) / 5;
            int bx = cx + 47, by = y + 33;
            boolean follow = s.getStringOr("behavior", "").equals("FOLLOW");
            boolean anger = s.getBooleanOr("anger", false);
            button(g, "follow:" + id, follow ? "Follow ON" : "Follow OFF", bx, by, bw + 15, 19, follow ? 0xFF15803D : Ui.FIELD_HOVER,
                    () -> ClientState.send(follow ? "idle" : "follow", id, null, null));
            bx += bw + 18;
            button(g, "anger:" + id, anger ? "Fights back" : "Passive hits", bx, by, bw + 13, 19, anger ? 0xFF15803D : Ui.FIELD_HOVER,
                    () -> set(b, "anger", !anger));
            bx += bw + 16;
            if (b.getBooleanOr("dead", false)) {
                button(g, "revive:" + id, "Revive", bx, by, bw - 6, 19, Ui.BLUE, () -> ClientState.send("respawn", id, null, null));
            } else {
                button(g, "inv:" + id, "Gear", bx, by, bw - 6, 19, Ui.BLUE, () -> ClientState.send("inventory", id, null, null));
            }
            bx += bw - 3;
            button(g, "edit:" + id, "Edit", bx, by, bw - 10, 19, Ui.PURPLE, () -> { selected = id; tab = Tab.CUSTOMIZE; scroll = 0; });
            bx += bw - 7;
            danger(g, "del:" + id, "Delete", bx, by, cx + cw - 12 - bx, 19, () -> ClientState.send("delete", id, null, null));
            y += 63;
        }
        if (ClientState.bots.isEmpty()) {
            y = heading(g, "Welcome! Getting started", y + 4);
            y = note(g, "1. Press \"+ Spawn bot\" above. A bot appears next to you.", y);
            y = note(g, "2. Follow ON makes it walk with you. Edit changes its name, skin and colors. Gear opens its inventory so you can give it armor and weapons.", y);
            y = note(g, "3. Hold " + BotManagerClient.WHEEL_KEY.getTranslatedKeyMessage().getString() + " in the game for the quick command wheel. Press " + BotManagerClient.OPEN_KEY.getTranslatedKeyMessage().getString() + " to open or close this menu.", y);
            y = note(g, "More: Teams for groups, PvP to fight bots or NULL, NULL for the army with its totem, Settings for looks and rules.", y);
        } else if (shown == 0) y = note(g, "No bot matches your search.", y + 12);
        return y;
    }

    private int customize(GuiGraphicsExtractor g, int y) {
        CompoundTag b = picker(g, y);
        if (b == null) return y + 40;
        y += 27;
        CompoundTag s = b.getCompoundOrEmpty("settings");
        String id = b.getStringOr("id", "");
        if (!boundBot.equals(id)) {
            boundBot = id;
            name.setValue(s.getStringOr("name", ""));
            String skin = s.getStringOr("skin", "");
            url.setValue(skin.startsWith("url:") ? skin.substring(4) : "");
        }
        LivingEntity e = entityOf(b);
        if (e != null) {
            Ui.rounded(g, cx, y, cw - 8, 104, 6, Ui.PANEL);
            if (y > cy - 90) Ui.model(g, e, cx + (cw - 8) / 2 - 50, y + 2, cx + (cw - 8) / 2 + 50, y + 102, 25);
            y += 109;
        }
        y = heading(g, "Username", y);
        place(name, cx, y + 1, cw - 78);
        button(g, "saveName", "Rename", cx + cw - 72, y, 64, 18, Ui.PURPLE, () -> set(b, "name", name.getValue()));
        y += 24;
        y = heading(g, "Skin", y);
        place(url, cx, y + 1, cw - 78);
        button(g, "useUrl", "Use URL", cx + cw - 72, y, 64, 18, Ui.PURPLE, () -> {
            SkinManager.reload();
            set(b, "skin", url.getValue().isBlank() ? "" : "url:" + url.getValue().strip());
        });
        y += 23;
        List<String> files = SkinManager.files();
        if (files.isEmpty()) {
            y = note(g, "To use a skin file, put a 64x64 .png in: config/botmanager/skins", y);
        } else {
            fileIndex = Math.floorMod(fileIndex, files.size());
            String file = files.get(fileIndex);
            button(g, "prevFile", "<", cx, y, 20, 18, Ui.FIELD_HOVER, () -> fileIndex--);
            Ui.rounded(g, cx + 23, y, cw - 8 - 46 - 70, 18, 4, Ui.FIELD);
            g.text(font, font.plainSubstrByWidth(file, cw - 130), cx + 28, y + 5, Ui.TEXT, false);
            button(g, "nextFile", ">", cx + cw - 98, y, 20, 18, Ui.FIELD_HOVER, () -> fileIndex++);
            button(g, "useFile", "Use file", cx + cw - 72, y, 64, 18, Ui.PURPLE, () -> {
                SkinManager.reload();
                set(b, "skin", "file:" + file);
            });
            y += 23;
        }
        button(g, "defaultSkin", "Default skin", cx, y, 90, 18, Ui.FIELD_HOVER, () -> set(b, "skin", ""));
        g.text(font, font.plainSubstrByWidth(SkinManager.status(s.getStringOr("skin", "")), cw - 108), cx + 98, y + 5, Ui.DIM, false);
        y += 23;
        y = toggle(g, "slim", "Slim arms (Alex model)", s.getBooleanOr("slim", false), y, v -> set(b, "slim", v));

        y = heading(g, "Color", y);
        int color = s.getIntOr("color", 0x8B5CF6);
        int r = color >> 16 & 255, gr = color >> 8 & 255, bl = color & 255;
        Ui.rounded(g, cx, y, cw - 8, 18, 4, 0xFF000000 | color);
        String hex = String.format("#%06X", color);
        g.text(font, hex, cx + (cw - 8 - font.width(hex)) / 2, y + 5, 0xFFFFFFFF, true);
        y += 22;
        y = slider(g, "red", "Red", r, 0, 255, "%.0f", 0xFFEF4444, y, v -> set(b, "color", (int) Math.round(v) << 16 | gr << 8 | bl));
        y = slider(g, "green", "Green", gr, 0, 255, "%.0f", 0xFF22C55E, y, v -> set(b, "color", r << 16 | (int) Math.round(v) << 8 | bl));
        y = slider(g, "blue", "Blue", bl, 0, 255, "%.0f", 0xFF3B82F6, y, v -> set(b, "color", r << 16 | gr << 8 | (int) Math.round(v)));

        y = heading(g, "Appearance", y);
        y = toggle(g, "nametag", "Name tag", s.getBooleanOr("nametag", true), y, v -> set(b, "nametag", v));
        y = toggle(g, "highlight", "Colored outline", s.getBooleanOr("highlight", false), y, v -> set(b, "highlight", v));
        y = toggle(g, "glow", "Glowing effect", s.getBooleanOr("glow", false), y, v -> set(b, "glow", v));
        y = toggle(g, "particles", "Magic particles", s.getBooleanOr("particles", false), y, v -> set(b, "particles", v));
        y = slider(g, "scale", "Size", s.getFloatOr("scale", 1f), 0.5, 2, "%.2fx", Ui.PURPLE, y, v -> set(b, "scale", fmt(v)));

        y = heading(g, "Attributes", y);
        y = slider(g, "maxHealth", "Maximum health", s.getDoubleOr("maxHealth", 20), 1, 200, "%.0f", Ui.RED_HOVER, y, v -> set(b, "maxHealth", Math.round(v)));
        y = slider(g, "speed", "Movement speed", s.getDoubleOr("speed", 0.3), 0.1, 1, "%.2f", Ui.BLUE, y, v -> set(b, "speed", fmt(v)));
        y = slider(g, "damage", "Base damage", s.getDoubleOr("damage", 1), 0, 40, "%.1f", Ui.PURPLE, y, v -> set(b, "damage", fmt(v)));
        y = slider(g, "range", "Detection range", s.getDoubleOr("range", 16), 4, 64, "%.0f blocks", Ui.GREEN, y, v -> set(b, "range", Math.round(v)));
        return y;
    }

    private int inventory(GuiGraphicsExtractor g, int y) {
        CompoundTag b = picker(g, y);
        if (b == null) return y + 40;
        y += 27;
        CompoundTag s = b.getCompoundOrEmpty("settings");
        String id = b.getStringOr("id", "");
        LivingEntity e = entityOf(b);
        if (e != null) {
            Ui.rounded(g, cx, y, cw - 8, 104, 6, Ui.PANEL);
            if (y > cy - 90) {
                Ui.model(g, e, cx + 12, y + 2, cx + 100, y + 102, 25);
                int ix = cx + 115;
                g.text(font, "Wearing", ix, y + 14, Ui.DIM, false);
                var slots = io.github.phelllo.botmanager.inventory.BotMenu.EQUIPMENT;
                for (int i = 0; i < 6; i++) {
                    if (i == 4) g.text(font, "Holding", ix, y + 59, Ui.DIM, false);
                    int sx = ix + (i < 4 ? i : i - 4) * 24, sy = y + (i < 4 ? 26 : 71);
                    Ui.rounded(g, sx, sy, 20, 20, 3, Ui.FIELD);
                    if (!e.getItemBySlot(slots[i]).isEmpty()) g.item(e.getItemBySlot(slots[i]), sx + 2, sy + 2);
                }
            }
            y += 109;
        }
        button(g, "openInv", "Open inventory  (move items in and out)", cx, y, cw - 8, 22, Ui.BLUE, () -> ClientState.send("inventory", id, null, null));
        y += 28;
        y = heading(g, "Weapon", y);
        String[] prefs = {"AUTO", "MANUAL", "SWORD", "AXE", "BOW", "CROSSBOW", "TRIDENT"};
        String cur = s.getStringOr("weapon", "AUTO");
        int w = (cw - 8 - 9) / 4;
        for (int i = 0; i < prefs.length; i++) {
            String p = prefs[i];
            button(g, "weapon:" + p, p.charAt(0) + p.substring(1).toLowerCase(Locale.ROOT), cx + (i % 4) * (w + 3), y + (i / 4) * 22, w, 19,
                    p.equals(cur) ? Ui.PURPLE : Ui.FIELD_HOVER, () -> { set(b, "weapon", p); s.putString("weapon", p); });
        }
        y += 48;
        y = note(g, "Auto picks the best weapon for the distance. Manual keeps whatever you put in the bot's hand. The others prefer that weapon type.", y);
        y = heading(g, "Armor and pickup", y);
        y = toggle(g, "autoArmor", "Put on better armor automatically", s.getBooleanOr("autoArmor", true), y, v -> set(b, "autoArmor", v));
        y = toggle(g, "autoPickup", "Auto pickup", s.getBooleanOr("autoPickup", true), y, v -> set(b, "autoPickup", v));
        String filter = s.getStringOr("pickupFilter", "GEAR");
        int fw = (cw - 8 - 6) / 3;
        String[][] filters = {{"GEAR", "Gear + food"}, {"FOOD", "Food only"}, {"ALL", "Everything"}};
        for (int i = 0; i < 3; i++) {
            String[] f = filters[i];
            button(g, "filter:" + f[0], f[1], cx + i * (fw + 3), y, fw, 19, f[0].equals(filter) ? Ui.PURPLE : Ui.FIELD_HOVER,
                    () -> { set(b, "pickupFilter", f[0]); s.putString("pickupFilter", f[0]); });
        }
        y += 23;
        y = slider(g, "pickupRadius", "Pickup radius", s.getDoubleOr("pickupRadius", 6), 1, 32, "%.0f blocks", Ui.GREEN, y, v -> set(b, "pickupRadius", Math.round(v)));
        return y;
    }

    /** Every part of the bot's thinking as a setting. */
    private int brain(GuiGraphicsExtractor g, int y, CompoundTag b, CompoundTag s) {
        y = note(g, "Every part of how this bot thinks is a setting. The defaults are how bots behave out of the box, and presets save these too.", y);
        y = heading(g, "Personality", y);
        y = toggle(g, "b_traitsAuto", "Automatic personality (from the bot's id)", s.getBooleanOr("traitsAuto", true), y, v -> set(b, "traitsAuto", v));
        int[] tr = b.getIntArray("traits").orElse(new int[]{50, 50, 50, 50, 50, 50});
        String[] names = {"Bravery", "Aggression", "Curiosity", "Sociability", "Carefulness", "Alertness"};
        String[] keys = {"tBravery", "tAggression", "tCuriosity", "tSociability", "tCarefulness", "tAlertness"};
        for (int i = 0; i < 6; i++) {
            String key = keys[i];
            y = slider(g, "b_" + key, names[i], tr.length > i ? tr[i] : 50, 0, 100, "%.0f", Ui.PURPLE, y, v -> set(b, key, fmt(v)));
        }
        y = heading(g, "Decisions", y);
        y = toggle(g, "b_mindSmart", "Think about the situation (master switch)", s.getBooleanOr("mindSmart", true), y, v -> set(b, "mindSmart", v));
        y = toggle(g, "b_prioritize", "Switch to the most urgent enemy", s.getBooleanOr("prioritize", true), y, v -> set(b, "prioritize", v));
        y = toggle(g, "b_holdGround", "Hold position next to me when outnumbered", s.getBooleanOr("holdGround", true), y, v -> set(b, "holdGround", v));
        y = toggle(g, "b_chaseLeash", "Do not chase enemies far away from me", s.getBooleanOr("chaseLeash", true), y, v -> set(b, "chaseLeash", v));
        y = toggle(g, "b_learn", "Remember and learn (dangers, mobs, mistakes)", s.getBooleanOr("learn", true), y, v -> set(b, "learn", v));
        y = toggle(g, "b_shield", "Raise shield when in danger", s.getBooleanOr("shield", true), y, v -> set(b, "shield", v));
        y = heading(g, "Fighting style", y);
        String[][] styles = {{"AUTO", "Auto"}, {"PRESSURE", "Pressure"}, {"STANDARD", "Standard"}, {"GUARDED", "Guarded"}};
        int sw = (cw - 8 - 9) / 4;
        for (int i = 0; i < 4; i++) {
            String[] k = styles[i];
            button(g, "b_style:" + k[0], k[1], cx + i * (sw + 3), y, sw, 20, k[0].equals(s.getStringOr("fightStyle", "AUTO")) ? Ui.PURPLE : Ui.FIELD_HOVER, () -> set(b, "fightStyle", k[0]));
        }
        y += 25;
        y = slider(g, "b_leash", "Chase limit from me (0 = automatic)", s.getDoubleOr("leash", 0), 0, 80, "%.0f blocks", Ui.PURPLE, y, v -> set(b, "leash", fmt(v)));
        y = slider(g, "b_reaction", "Reaction time (0 = instant)", s.getDoubleOr("reaction", 100), 0, 300, "%.0f%%", Ui.PURPLE, y, v -> set(b, "reaction", fmt(v)));
        y = slider(g, "b_eatAt", "Eat when health is below (0 = automatic)", s.getDoubleOr("eatAt", 0), 0, 95, "%.0f%%", Ui.PURPLE, y, v -> set(b, "eatAt", fmt(v)));
        y = heading(g, "Natural behavior", y);
        y = toggle(g, "b_lookAround", "Look around", s.getBooleanOr("lookAround", true), y, v -> set(b, "lookAround", v));
        y = toggle(g, "b_followJitter", "Vary follow distance", s.getBooleanOr("followJitter", true), y, v -> set(b, "followJitter", v));
        y = toggle(g, "b_reactToMove", "Notice when I start moving", s.getBooleanOr("reactToMove", true), y, v -> set(b, "reactToMove", v));
        y = toggle(g, "b_edgeCrouch", "Crouch at ledges", s.getBooleanOr("edgeCrouch", true), y, v -> set(b, "edgeCrouch", v));
        y = toggle(g, "b_idleHops", "Hop and fidget when idle (Lively only)", s.getBooleanOr("idleHops", true), y, v -> set(b, "idleHops", v));
        y = slider(g, "b_wanderRadius", "Wander radius when exploring (0 = automatic)", s.getDoubleOr("wanderRadius", 0), 0, 40, "%.0f blocks", Ui.PURPLE, y, v -> set(b, "wanderRadius", fmt(v)));
        y = heading(g, "Tactics and movement", y);
        y = toggle(g, "b_circle", "Circle the enemy (Pro skill)", s.getBooleanOr("circle", true), y, v -> set(b, "circle", v));
        y = toggle(g, "b_crits", "Jump for critical hits (Pro skill)", s.getBooleanOr("crits", true), y, v -> set(b, "crits", v));
        y = toggle(g, "b_aimAhead", "Aim arrows ahead of moving targets", s.getBooleanOr("aimAhead", true), y, v -> set(b, "aimAhead", v));
        y = toggle(g, "b_sprintHop", "Occasionally hop while running", s.getBooleanOr("sprintHop", true), y, v -> set(b, "sprintHop", v));
        y = toggle(g, "b_assistOwner", "Help with what I am fighting", s.getBooleanOr("assistOwner", true), y, v -> set(b, "assistOwner", v));
        y = slider(g, "b_walkSpeed", "Walking pace when close to me", s.getDoubleOr("walkSpeed", 70), 30, 100, "%.0f%%", Ui.PURPLE, y, v -> set(b, "walkSpeed", fmt(v)));
        y = toggle(g, "b_teleport", "Teleport to me as a last resort when stuck", s.getBooleanOr("teleport", true), y, v -> set(b, "teleport", v));
        y = toggle(g, "b_autoStep", "Hop up steps and sidestep when stuck", s.getBooleanOr("autoStep", true), y, v -> set(b, "autoStep", v));
        y += 4;
        int pw2 = (cw - 8 - 4) / 2;
        String id = b.getStringOr("id", "");
        button(g, "brainReset", "Reset to defaults", cx, y, pw2, 20, Ui.FIELD_HOVER, () -> ClientState.send("brainReset", id, null, null));
        button(g, "brainCopyAll", "Copy to all my bots", cx + pw2 + 4, y, pw2, 20, Ui.FIELD_HOVER, () -> ClientState.send("brainCopyAll", id, null, null));
        return y + 28;
    }

    private int ai(GuiGraphicsExtractor g, int y) {
        CompoundTag b = picker(g, y);
        if (b == null) return y + 40;
        y += 27;
        CompoundTag s = b.getCompoundOrEmpty("settings");
        String id = b.getStringOr("id", "");
        String behavior = s.getStringOr("behavior", "");
        g.text(font, "Now: " + b.getStringOr("status", ""), cx + 3, y + 2, Ui.GREEN, false);
        y += 14;
        if (!b.getStringOr("personality", "").isEmpty()) {
            g.text(font, b.getStringOr("personality", ""), cx + 3, y + 1, Ui.TEXT, false);
            y += 12;
            g.text(font, b.getStringOr("experience", "") + "  |  " + b.getStringOr("intent", "") + "  |  knows "
                    + b.getIntOr("memFoes", 0) + " mobs, " + b.getIntOr("memDangers", 0) + " dangers, " + b.getIntOr("memPlaces", 0) + " places",
                    cx + 3, y + 1, Ui.DIM, false);
            y += 14;
        }
        int pageW = (cw - 8 - 4) / 2;
        button(g, "aiPage0", "Commands", cx, y, pageW, 20, aiPage == 0 ? Ui.PURPLE : Ui.FIELD_HOVER, () -> aiPage = 0);
        button(g, "aiPage1", "Brain settings", cx + pageW + 4, y, pageW, 20, aiPage == 1 ? Ui.PURPLE : Ui.FIELD_HOVER, () -> aiPage = 1);
        y += 26;
        if (aiPage == 1) return brain(g, y, b, s);
        y = heading(g, "Natural behavior", y);
        String[][] naturals = {{"OFF", "Off"}, {"CALM", "Calm"}, {"LIVELY", "Lively"}};
        int nw = (cw - 8 - 6) / 3;
        for (int i = 0; i < 3; i++) {
            String[] k = naturals[i];
            String cur = s.getStringOr("natural", "CALM");
            button(g, "natural:" + k[0], k[1], cx + i * (nw + 3), y, nw, 20, k[0].equals(cur) ? Ui.PURPLE : Ui.FIELD_HOVER, () -> set(b, "natural", k[0]));
        }
        y += 25;
        y = note(g, "Calm: looks around, notices you, keeps a loose distance. Lively: also wanders around when idle, hops and fidgets. Off: robotic like before.", y);
        y = toggle(g, "stuckHelp", "Bot stuck help (pearl, dig, fly, build)", s.getBooleanOr("stuckHelp", false), y, v -> set(b, "stuckHelp", v));
        y = note(g, "When this bot follows you and gets stuck it tries, in order: a sidestep, an ender pearl to you, tunnelling, elytra, building, and teleporting only as the last resort. It uses what it carries (a Creative owner gives it a pickaxe, pearls and blocks).", y);
        y = toggle(g, "followMe", "Follow me", behavior.equals("FOLLOW"), y, v -> ClientState.send(v ? "follow" : "idle", id, null, null));
        y = toggle(g, "build", "Bridge and build up with blocks", s.getBooleanOr("build", true), y, v -> set(b, "build", v));
        y = toggle(g, "shield", "Raise shield when in danger", s.getBooleanOr("shield", true), y, v -> set(b, "shield", v));
        y = note(g, "Put blocks like cobblestone in the bot's inventory. With Follow me on it builds its way to you, with it off it builds its way to enemies.", y);
        y = heading(g, "Commands", y);
        String[][] commands = {
                {"follow", "Follow me", "FOLLOW"}, {"stay", "Stay here", "STAY"}, {"come", "Come to me", "COME"},
                {"guard", "Guard location", "GUARD"}, {"patrol", "Start patrol", "PATROL"}, {"stopPatrol", "Stop patrol", ""},
                {"attack", "Attack target", ""}, {"stopAttack", "Stop attacking", ""}, {"teleport", "Teleport to me", ""},
                {"sit", "Sit", "SIT"}, {"stand", "Stand", ""}, {"patrolAdd", "Add patrol point", ""},
                {"mount", "Ride animal", ""}, {"dismount", "Get off", ""}, {"patrolClear", "Clear points", ""}};
        int w = (cw - 8 - 6) / 3;
        for (int i = 0; i < commands.length; i++) {
            String[] c = commands[i];
            if (c[0].equals("teleport") && !ClientState.config.allowTeleport) continue;
            button(g, "cmd:" + c[0], c[1], cx + (i % 3) * (w + 3), y + (i / 3) * 23, w, 20,
                    c[2].equals(behavior) ? Ui.PURPLE : Ui.FIELD_HOVER, () -> ClientState.send(c[0], id, null, null));
        }
        y += 5 * 23 + 2;
        String guard = b.getStringOr("guard", "");
        y = note(g, "Patrol points: " + b.getIntOr("patrolPoints", 0) + (guard.isEmpty() ? "" : "   Guard post: " + guard)
                + "\nGuard and Add patrol point use the spot you are standing on. Attack target uses whatever you are looking at.", y);
        y = heading(g, "Formation (all your following bots)", y);
        String[][] formations = {{"NONE", "None"}, {"LINE", "Line"}, {"CIRCLE", "Circle"}, {"V", "V shape"}};
        int fw = (cw - 8 - 9) / 4;
        for (int i = 0; i < 4; i++) {
            String[] f = formations[i];
            button(g, "formation:" + f[0], f[1], cx + i * (fw + 3), y, fw, 20, f[0].equals(ClientState.formation) ? Ui.PURPLE : Ui.FIELD_HOVER,
                    () -> { ClientState.formation = f[0]; ClientState.send("formation", null, null, f[0]); });
        }
        y += 25;
        y = slider(g, "followDist", "Following distance", s.getDoubleOr("followDist", 4), 2, 32, "%.0f blocks", Ui.BLUE, y, v -> set(b, "followDist", Math.round(v)));
        y = heading(g, "Job (works around where you pick it)", y);
        String job = s.getStringOr("job", "NONE");
        String[][] jobList = {{"NONE", "No job"}, {"WOOD", "Chop wood"}, {"MINE", "Mine"}, {"FARM", "Farm"}};
        int jw = (cw - 8 - 9) / 4;
        for (int i = 0; i < 4; i++) {
            String[] j = jobList[i];
            button(g, "job:" + j[0], j[1], cx + i * (jw + 3), y, jw, 20, j[0].equals(job) ? Ui.PURPLE : Ui.FIELD_HOVER, () -> ClientState.send("job", id, null, j[0]));
        }
        y += 25;
        y = slider(g, "jobRadius", "Work radius", s.getDoubleOr("jobRadius", 10), 3, 24, "%.0f blocks", Ui.BLUE, y, v -> set(b, "jobRadius", Math.round(v)));
        y = note(g, "Chop wood needs an axe, Mine needs a pickaxe (it digs ores and stone it can reach), Farm harvests ripe wheat, carrots, potatoes and beetroot and replants. The bot keeps what it collects and stands still when nothing is left.", y);
        y = heading(g, "Abilities", y);
        y = toggle(g, "medic", "Medic (heals you with potions / golden apples)", s.getBooleanOr("medic", false), y, v -> set(b, "medic", v));
        y = toggle(g, "loot", "Loot collector (picks up everything)", s.getBooleanOr("loot", false), y, v -> set(b, "loot", v));
        y = toggle(g, "smartFood", "Smart food (doesn't waste food)", s.getBooleanOr("smartFood", true), y, v -> set(b, "smartFood", v));
        y = toggle(g, "sleep", "Sleep in a nearby bed at night", s.getBooleanOr("sleep", false), y, v -> set(b, "sleep", v));
        y = toggle(g, "human", "Act like a player (sprint-jump, crouch with me)", s.getBooleanOr("human", true), y, v -> set(b, "human", v));
        y = heading(g, "Death and respawn", y);
        y = toggle(g, "respawn", "Respawn after death", s.getBooleanOr("respawn", true), y, v -> set(b, "respawn", v));
        y = toggle(g, "respawnAtOwner", "Respawn next to me (off: at saved location)", s.getBooleanOr("respawnAtOwner", true), y, v -> set(b, "respawnAtOwner", v));
        y = toggle(g, "keepItems", "Keep items on death", s.getBooleanOr("keepItems", true), y, v -> set(b, "keepItems", v));
        button(g, "setHome", "Save bot's current spot as respawn location", cx, y, cw - 8, 20, Ui.BLUE, () -> ClientState.send("setHome", id, null, null));
        y += 25;
        y = heading(g, "Statistics", y);
        long sec = b.getLongOr("aliveTicks", 0) / 20;
        String[] stats = {
                "Health: " + (int) Math.ceil(b.getFloatOr("health", 0)) + " / " + (int) b.getFloatOr("maxHealth", 20),
                "Hunger: " + b.getIntOr("hunger", 20) + " / 20",
                "Kills: " + b.getIntOr("kills", 0), "Deaths: " + b.getIntOr("deaths", 0),
                String.format(Locale.ROOT, "Damage dealt: %.1f", b.getFloatOr("damageDealt", 0)),
                String.format(Locale.ROOT, "Damage received: %.1f", b.getFloatOr("damageReceived", 0)),
                String.format(Locale.ROOT, "Time alive: %dh %02dm %02ds", sec / 3600, sec / 60 % 60, sec % 60)};
        Ui.rounded(g, cx, y, cw - 8, stats.length * 12 + 8, 5, Ui.CARD);
        for (int i = 0; i < stats.length; i++) g.text(font, stats[i], cx + 8, y + 6 + i * 12, Ui.TEXT, false);
        return y + stats.length * 12 + 12;
    }

    private int combat(GuiGraphicsExtractor g, int y) {
        CompoundTag b = picker(g, y);
        if (b == null) return y + 40;
        y += 27;
        CompoundTag s = b.getCompoundOrEmpty("settings");
        y = heading(g, "Combat mode", y);
        String mode = s.getStringOr("combat", "DEFENSIVE");
        String[][] modes = {
                {"PASSIVE", "Passive", "Does not look for fights."},
                {"DEFENSIVE", "Defensive", "Attacks whatever attacks you or the bot."},
                {"AGGRESSIVE", "Aggressive", "Attacks hostile mobs inside its detection range."},
                {"BODYGUARD", "Bodyguard", "Protects you and your other bots first."}};
        for (String[] m : modes) {
            boolean on = m[0].equals(mode);
            float t = anim("mode:" + m[0], cx, y, cw - 8, 32);
            Ui.rounded(g, cx, y, cw - 8, 32, 5, on ? Ui.PURPLE : Ui.mix(Ui.CARD, Ui.FIELD_HOVER, t));
            g.text(font, m[1], cx + 9, y + 6, 0xFFFFFFFF, false);
            g.text(font, font.plainSubstrByWidth(m[2], cw - 26), cx + 9, y + 18, on ? Ui.TEXT : Ui.DIM, false);
            hits.add(new Hit("mode:" + m[0], cx, y, cw - 8, 32, () -> { set(b, "combat", m[0]); s.putString("combat", m[0]); }, 0, 0, null));
            y += 35;
        }
        CompoundTag team = team(s.getStringOr("team", ""));
        if (team != null && !team.getStringOr("combat", "").isEmpty())
            y = note(g, "This bot's team \"" + team.getStringOr("name", "") + "\" forces " + team.getStringOr("combat", "") + " mode. Change that in Teams.", y);
        y = toggle(g, "angerC", "Fight back: go after anyone who hurts me, in any mode", s.getBooleanOr("anger", true), y, v -> set(b, "anger", v));
        y = heading(g, "PvP skill", y);
        String[][] skills = {{"EASY", "Easy"}, {"NORMAL", "Normal"}, {"PRO", "Pro"}};
        int sw = (cw - 8 - 6) / 3;
        for (int i = 0; i < 3; i++) {
            String[] k = skills[i];
            button(g, "skill:" + k[0], k[1], cx + i * (sw + 3), y, sw, 20, k[0].equals(s.getStringOr("skill", "NORMAL")) ? Ui.PURPLE : Ui.FIELD_HOVER,
                    () -> set(b, "skill", k[0]));
        }
        y += 25;
        y = note(g, "Easy bots swing slowly. Pro bots circle you, jump for crits and hit harder. Give a bot a totem or ender pearls and it uses them.", y);
        y = toggle(g, "retreat", "Retreat when health is below 25% (off by default)", s.getBooleanOr("retreat", false), y, v -> set(b, "retreat", v));
        y = slider(g, "rangeC", "Detection range", s.getDoubleOr("range", 16), 4, 64, "%.0f blocks", Ui.GREEN, y, v -> set(b, "range", Math.round(v)));
        y = slider(g, "damageC", "Base damage", s.getDoubleOr("damage", 1), 0, 40, "%.1f", Ui.PURPLE, y, v -> set(b, "damage", fmt(v)));
        y = note(g, "In a fight bots switch weapons, shoot from range if they have a bow and arrows, raise a shield between swings, eat when hurt, and split up when several enemies attack you.", y);
        return y;
    }

    private int admin(GuiGraphicsExtractor g, int y) {
        place(playerName, cx, y + 2, cw - 8);
        y += 23;
        int half = (cw - 8 - 4) / 2;
        button(g, "addHate", "Add to hate", cx, y, half, 20, Ui.RED, () -> addPlayer("HATE"));
        button(g, "addSafe", "Add to safe", cx + half + 4, y, half, 20, 0xFF15803D, () -> addPlayer("SAFE"));
        y += 25;
        y = heading(g, "Hate players", y);
        y = note(g, "Your bots attack these players as soon as they see them.", y);
        y = playerRows(g, "HATE", y);
        y = heading(g, "Safe players", y);
        y = note(g, "If one of these players hits you, your bots hold back. They only fight back after 3 hits within 10 seconds.", y);
        return playerRows(g, "SAFE", y);
    }

    public void testTypeFighterName(String text) {
        fighterName.setValue(text);
    }

    public static void testPvpPage(int page) {
        pvpPage = page;
    }

    private int pvp(GuiGraphicsExtractor g, int y) {
        long enemies = ClientState.bots.stream().filter(b -> b.getCompoundOrEmpty("settings").getBooleanOr("pvpEnemy", false)).count();
        int half = (cw - 8 - 4) / 2;
        button(g, "pvpPage0", "NULL raid", cx, y, half, 20, pvpPage == 0 ? Ui.PURPLE : Ui.FIELD_HOVER, () -> pvpPage = 0);
        button(g, "pvpPage1", "Single bot PvP", cx + half + 4, y, half, 20, pvpPage == 1 ? Ui.PURPLE : Ui.FIELD_HOVER, () -> pvpPage = 1);
        y += 26;
        g.text(font, enemies == 0 ? "No enemies hunting you right now" : "Enemies hunting you: " + enemies, cx + 2, y, enemies == 0 ? Ui.DIM : Ui.RED_HOVER, false);
        y += 14;
        y = toggle(g, "prefPvpNoRespawn", "No respawn for enemies", ClientState.pvpNoRespawn, y, v -> ClientState.send("pref", null, "pvpNoRespawn", String.valueOf(v)));
        if (pvpPage == 0) {
            y = slider(g, "pvpNullCount", "NULL soldiers", pvpNullCount, 1, 35, "%.0f", Ui.PURPLE, y, v -> pvpNullCount = (int) Math.round(v));
            button(g, "pvpNull", "Spawn NULL to fight me", cx, y, half, 22, Ui.RED, () -> ClientState.send("pvpNull", null, null, String.valueOf(pvpNullCount)));
            button(g, "pvpClear", "Remove all enemies", cx + half + 4, y, half, 22, Ui.FIELD_HOVER, () -> ClientState.send("pvpClear", null, null, null));
            y += 30;
            y = heading(g, "What NULL does", y);
            y = note(g, "They appear 20 to 30 blocks away with netherite gear, shield, pearls and golden apples, and hunt you. Spoke leads them.", y);
            y = note(g, "If you are high up they build blocks to reach you. If you are underground they dig down or through rock with a pickaxe.", y);
            y = note(g, "The commander flies on an elytra, dives from above and smashes with a mace. Soldiers killed here stay dead and drop their gear.", y);
            return note(g, "Your own bots will fight them for you. Players in Creative can't be hurt, so test in Survival.", y);
        }
        y = slider(g, "pvpFighterCount", "How many bots", pvpFighterCount, 1, 20, "%.0f", Ui.PURPLE, y, v -> pvpFighterCount = (int) Math.round(v));
        y = heading(g, "Turn your bots into enemies", y);
        int third = (cw - 8 - 4) / 2;
        button(g, "pvpOn", "Ticked bots fight me", cx, y, third, 20, Ui.RED, () -> ClientState.sendAll("pvpOn"));
        button(g, "pvpOff", "Make them friends again", cx + third + 4, y, third, 20, Ui.FIELD_HOVER, () -> ClientState.sendAll("pvpOff"));
        y += 24;
        y = note(g, "Tick bots on the Home tab (or none to use all), give them armor and tools in the Inventory tab, then press the red button.", y);
        y = heading(g, "Fighter database", y);
        CompoundTag b = picker(g, y);
        if (b != null) {
            String id = b.getStringOr("id", "");
            y += 27;
            place(fighterName, cx, y + 2, cw - 124);
            button(g, "fighterSave", "Save as fighter", cx + cw - 118, y, 110, 20, Ui.PURPLE, () -> {
                ClientState.send("fighterSave", id, null, fighterName.getValue());
                fighterName.setValue("");
            });
            y += 26;
        } else y += 34;
        if (ClientState.fighters.isEmpty()) return note(g, "No fighters yet. Gear up a bot, pick it above and save it. Its armor, tools and settings are kept.", y);
        for (String f : ClientState.fighters) {
            Ui.rounded(g, cx, y, cw - 8, 40, 5, Ui.CARD);
            g.text(font, f + "  x" + pvpFighterCount, cx + 8, y + 5, Ui.TEXT, false);
            int w = (cw - 8 - 8 - 6) / 3;
            int bx = cx + 4, by = y + 17;
            button(g, "fFight:" + f, "Fight me", bx, by, w, 19, Ui.RED, () -> ClientState.send("fighterSpawn", null, pvpFighterCount + ":fight", f));
            bx += w + 3;
            button(g, "fAlly:" + f, "Dupe (ally)", bx, by, w, 19, Ui.BLUE, () -> ClientState.send("fighterSpawn", null, pvpFighterCount + ":ally", f));
            bx += w + 3;
            danger(g, "fDelete:" + f, "Delete", bx, by, w, 19, () -> ClientState.send("fighterDelete", null, null, f));
            y += 45;
        }
        return note(g, "Fighters keep their items. Spawning copies creates those items again.", y);
    }

    private int nullTab(GuiGraphicsExtractor g, int y) {
        long alive = ClientState.bots.stream().filter(b -> b.getCompoundOrEmpty("settings").getBooleanOr("null", false)).count();
        int half = (cw - 8 - 4) / 2;
        button(g, "nullSpawn", "Spawn NULL army (35)", cx, y, half, 22, 0xFF3A1A5C, () -> ClientState.send("nullSpawn", null, null, null));
        button(g, "nullTotem", "Get another Totem", cx + half + 4, y, half, 22, Ui.FIELD_HOVER, () -> ClientState.send("nullTotem", null, null, null));
        y += 26;
        button(g, "nullLead", "Lead (follow + attack)", cx, y, half, 20, 0xFF7F1D1D, () -> ClientState.send("nullLead", null, null, null));
        button(g, "nullHold", "Hold (ring + defend)", cx + half + 4, y, half, 20, 0xFF1E3A5F, () -> ClientState.send("nullHold", null, null, null));
        y += 26;
        button(g, "nullClear", "Remove all NULL", cx, y, half, 20, Ui.FIELD_HOVER, () -> ClientState.send("nullClear", null, null, null));
        y += 24;
        boolean reachOn = ClientState.bots.stream().anyMatch(b -> b.getCompoundOrEmpty("settings").getBooleanOr("null", false) && b.getCompoundOrEmpty("settings").getBooleanOr("reach", false));
        y = toggle(g, "nullReach", "Reach me anywhere (tunnel, pearls, elytra)", reachOn, y, v -> ClientState.send("nullReach", null, null, String.valueOf(v)));
        y = toggle(g, "prefNullNoRespawn", "No respawn for NULL team", ClientState.nullNoRespawn, y, v -> ClientState.send("pref", null, "nullNoRespawn", String.valueOf(v)));
        g.text(font, alive == 0 ? "No NULL soldiers out right now" : "NULL soldiers alive: " + alive + " / 35", cx + 2, y + 2, alive == 0 ? Ui.DIM : Ui.TEXT, false);
        y += 16;
        y = heading(g, "How it works", y);
        y = note(g, "Spawning makes 35 black-skinned soldiers with corrupted names, creates the team NULL with you as its leader, and gives you the enchanted Totem of NULL (vanishing curse). Hold the totem in a hand.", y);
        y = note(g, "When the Totem of NULL pops, every NULL soldier dies for good (no respawn) and all their gear scatters on the ground. Soldiers that are killed one by one also stay dead. Lead sends them after enemies in a V behind you, Hold rings them around you and they only defend.", y);
        y = note(g, "Ranks: President Spoke (gold trim), the commander _________ with a mace and quartz-rank members ____X____, ____Y____, ____Z____ (quartz trim), Generals with long names like _9eKbKoC7tiq_ (redstone trim, every 10th soldier), then the soldiers.", y);
        y = heading(g, "About NULL (Unstable SMP)", y);
        y = note(g, "NULL is a faction on the Unstable SMP, also called the NULL Hunters. Its leader was JamatoP and is now SpokeIsHere (Spoke), who carries the Totem of NULL.", y);
        y = note(g, "Its members are written with blanked-out or corrupted names. The wiki lists a commander and three quartz-rank members as _________, ____X____, ____Y____ and ____Z____. NULL attacked the End Temple in Cindercrest territory.", y);
        y = heading(g, "What is real and what is made up", y);
        y = note(g, "From the wiki: the faction, its leaders, the blanked names and the Totem of NULL. Made up for this mod: exactly 35 soldiers, the random names like 21AXN2KD, the pitch-black skin, the fully enchanted netherite gear, and what they carry (16 ender pearls, 16 enchanted golden apples, a shield with the Null banner pattern from SkinMC).", y);
        return y;
    }

    private void addPlayer(String kind) {
        ClientState.send("playerAdd", null, kind, playerName.getValue());
        playerName.setValue("");
    }

    private int playerRows(GuiGraphicsExtractor g, String kind, int y) {
        boolean any = false;
        for (String key : new TreeSet<>(ClientState.players.keySet())) {
            CompoundTag e = ClientState.players.getCompoundOrEmpty(key);
            if (!e.getStringOr("kind", "").equals(kind)) continue;
            any = true;
            boolean on = e.getBooleanOr("on", true);
            Ui.rounded(g, cx, y, cw - 8, 24, 5, Ui.CARD);
            g.text(font, font.plainSubstrByWidth(e.getStringOr("name", key), cw - 130), cx + 9, y + 8, on ? Ui.TEXT : Ui.DIM, false);
            button(g, "pToggle:" + key, on ? "ON" : "OFF", cx + cw - 112, y + 3, 38, 18, on ? 0xFF15803D : Ui.FIELD_HOVER,
                    () -> ClientState.send("playerToggle", null, null, key));
            button(g, "pRemove:" + key, "Remove", cx + cw - 70, y + 3, 58, 18, Ui.RED,
                    () -> ClientState.send("playerRemove", null, null, key));
            y += 27;
        }
        if (!any) y = note(g, "Nobody yet.", y);
        return y;
    }

    private void team(String action, String id, String key, String value) {
        CompoundTag t = new CompoundTag();
        t.putString("action", action);
        t.putString("team", id);
        if (key != null) t.putString("key", key);
        if (value != null) t.putString("value", value);
        ClientState.send(t);
    }

    private static final int[] TEAM_COLORS = {0x3B82F6, 0xEF4444, 0x22C55E, 0xF59E0B, 0x8B5CF6, 0xEC4899, 0x06B6D4, 0xF97316};

    private int teams(GuiGraphicsExtractor g, int y) {
        place(teamName, cx, y + 2, cw - 104);
        button(g, "teamCreate", "Create team", cx + cw - 98, y, 90, 20, Ui.PURPLE, () -> {
            CompoundTag t = new CompoundTag();
            t.putString("action", "teamCreate");
            t.putString("value", teamName.getValue());
            t.putInt("color", TEAM_COLORS[ClientState.teams.size() % TEAM_COLORS.length]);
            ClientState.send(t);
            teamName.setValue("");
        });
        y += 26;
        if (ClientState.teams.isEmpty()) return note(g, "No teams yet. Type a name and press Create team.", y + 6);
        if (team(selectedTeam) == null) selectedTeam = ClientState.teams.get(0).getStringOr("id", "");
        y = heading(g, "Your teams", y);
        for (CompoundTag t : ClientState.teams) {
            String id = t.getStringOr("id", "");
            boolean on = id.equals(selectedTeam);
            float h = anim("team:" + id, cx, y, cw - 8, 22);
            Ui.rounded(g, cx, y, cw - 8, 22, 5, on ? Ui.FIELD_HOVER : Ui.mix(Ui.CARD, Ui.FIELD, h));
            Ui.rounded(g, cx + 6, y + 6, 10, 10, 5, 0xFF000000 | t.getIntOr("color", 0));
            long members = ClientState.bots.stream().filter(b -> b.getCompoundOrEmpty("settings").getStringOr("team", "").equals(id)).count();
            g.text(font, t.getStringOr("name", "") + "  (" + members + (members == 1 ? " bot)" : " bots)"), cx + 23, y + 7, Ui.TEXT, false);
            hits.add(new Hit("team:" + id, cx, y, cw - 8, 22, () -> selectedTeam = id, 0, 0, null));
            y += 25;
        }
        CompoundTag t = team(selectedTeam);
        if (t == null) return y;
        String id = selectedTeam;
        y = heading(g, t.getStringOr("name", ""), y);
        int sw = (cw - 8) / TEAM_COLORS.length;
        for (int i = 0; i < TEAM_COLORS.length; i++) {
            int c = TEAM_COLORS[i];
            if (c == t.getIntOr("color", 0)) Ui.rounded(g, cx + i * sw, y, sw - 3, 18, 5, 0xFFFFFFFF);
            Ui.rounded(g, cx + i * sw + 2, y + 2, sw - 7, 14, 4, 0xFF000000 | c);
            hits.add(new Hit("teamColor:" + i, cx + i * sw, y, sw - 3, 18, () -> team("teamEdit", id, "color", String.valueOf(c)), 0, 0, null));
        }
        y += 23;
        y = toggle(g, "ff", "Friendly fire", t.getBooleanOr("friendlyFire", false), y, v -> team("teamEdit", id, "friendlyFire", String.valueOf(v)));
        y = toggle(g, "coop", "Cooperate (help teammates in fights)", t.getBooleanOr("cooperate", true), y, v -> team("teamEdit", id, "cooperate", String.valueOf(v)));
        g.text(font, "Team AI behavior", cx + 3, y + 3, Ui.DIM, false);
        y += 15;
        String[] modes = {"", "PASSIVE", "DEFENSIVE", "AGGRESSIVE", "BODYGUARD"};
        String[] labels = {"Each bot's own", "Passive", "Defensive", "Aggressive", "Bodyguard"};
        int w = (cw - 8 - 6) / 3;
        for (int i = 0; i < modes.length; i++) {
            String m = modes[i];
            button(g, "teamMode:" + i, labels[i], cx + (i % 3) * (w + 3), y + (i / 3) * 22, w, 19,
                    m.equals(t.getStringOr("combat", "")) ? Ui.PURPLE : Ui.FIELD_HOVER, () -> team("teamEdit", id, "combat", m));
        }
        y += 47;
        button(g, "teamRename", "Rename to the name typed above", cx, y, cw - 78, 19, Ui.BLUE, () -> {
            team("teamEdit", id, "name", teamName.getValue());
            teamName.setValue("");
        });
        danger(g, "teamDelete", "Delete", cx + cw - 72, y, 64, 19, () -> team("teamDelete", id, null, null));
        y += 25;
        y = heading(g, "Members", y);
        if (ClientState.bots.isEmpty()) return note(g, "Spawn some bots first.", y);
        for (CompoundTag b : ClientState.bots) {
            String bid = b.getStringOr("id", "");
            boolean in = b.getCompoundOrEmpty("settings").getStringOr("team", "").equals(id);
            y = toggle(g, "member:" + bid, b.getCompoundOrEmpty("settings").getStringOr("name", "?"), in, y,
                    v -> ClientState.send("team", bid, null, v ? id : ""));
        }
        return y;
    }

    private int presets(GuiGraphicsExtractor g, int y) {
        CompoundTag b = picker(g, y);
        if (b != null) {
            String id = b.getStringOr("id", "");
            y += 27;
            place(presetName, cx, y + 2, cw - 104);
            button(g, "presetSave", "Save preset", cx + cw - 98, y, 90, 20, Ui.PURPLE, () -> {
                ClientState.send("presetSave", id, null, presetName.getValue());
                presetName.setValue("");
            });
            y += 24;
            button(g, "duplicate", "Duplicate this bot", cx, y, cw - 8, 20, Ui.BLUE, () -> ClientState.send("duplicate", id, null, null));
            y += 25;
        } else y += 34;
        button(g, "import", "Import preset from clipboard", cx, y, cw - 8, 20, Ui.FIELD_HOVER,
                () -> ClientState.send("presetImport", null, null, minecraft.keyboardHandler.getClipboard()));
        y += 25;
        y = heading(g, "Saved presets", y);
        if (ClientState.presets.isEmpty()) return note(g, "Nothing saved yet. A preset stores a bot's name, skin, color, stats, AI settings, armor, weapons and items.", y);
        for (String p : ClientState.presets) {
            Ui.rounded(g, cx, y, cw - 8, 40, 5, Ui.CARD);
            g.text(font, p, cx + 8, y + 5, Ui.TEXT, false);
            int w = (cw - 8 - 8 - 9) / 4;
            int bx = cx + 4, by = y + 17;
            button(g, "pSpawn:" + p, "Spawn", bx, by, w, 19, Ui.PURPLE, () -> ClientState.send("presetSpawn", null, null, p));
            bx += w + 3;
            if (b != null) {
                String id = b.getStringOr("id", "");
                danger(g, "pLoad:" + p, "Load", bx, by, w, 19, () -> ClientState.send("presetLoad", id, null, p));
            }
            bx += w + 3;
            button(g, "pExport:" + p, "Export", bx, by, w, 19, Ui.BLUE, () -> {
                try {
                    minecraft.keyboardHandler.setClipboard(Files.readString(PresetManager.dir().resolve(PresetManager.clean(p) + ".snbt")));
                    ClientState.show("Copied \"" + p + "\" to your clipboard");
                } catch (Exception ex) {
                    ClientState.show("Could not read that preset file");
                }
            });
            bx += w + 3;
            danger(g, "pDelete:" + p, "Delete", bx, by, w, 19, () -> ClientState.send("presetDelete", null, null, p));
            y += 45;
        }
        return note(g, "Load replaces the selected bot's setup. Items it was carrying are dropped next to you.", y);
    }

    private void config(Consumer<BotConfig> change) {
        BotConfig c = ClientState.config;
        change.accept(c);
        c.clamp();
        ClientState.send("config", null, null, c.toJson());
    }

    private int appearance(GuiGraphicsExtractor g, int y) {
        Appearance look = Appearance.get();
        y = heading(g, "Appearance (only changes how this menu looks)", y);
        int n = Appearance.THEMES.length;
        int tw = (cw - 8 - (n - 1) * 3) / n;
        for (int i = 0; i < n; i++) {
            Appearance.Theme t = Appearance.THEMES[i];
            int x = cx + i * (tw + 3);
            if (t.name().equals(look.theme)) Ui.rounded(g, x - 2, y - 2, tw + 4, 24, 5, 0xFFFFFFFF);
            button(g, "theme:" + t.name(), t.name(), x, y, tw, 20, t.accent(), () -> { look.theme = t.name(); look.changed(); });
        }
        y += 28;
        y = choice(g, "style", Appearance.STYLES, look.style, y, v -> { look.style = v; look.changed(); });
        y = choice(g, "size", Appearance.SIZES, look.size, y, v -> { look.size = v; look.changed(); layout(); });
        y = slider(g, "aOpacity", "Panel opacity", look.opacity * 100, 50, 100, "%.0f%%", Ui.PURPLE, y, v -> { look.opacity = (float) (v / 100); look.changed(); });
        y = slider(g, "aDim", "Darken the game behind the menu", look.dim * 100, 0, 80, "%.0f%%", Ui.BLUE, y, v -> { look.dim = (float) (v / 100); look.changed(); });
        y = slider(g, "aRound", "Corner roundness", look.round * 100, 0, 200, "%.0f%%", Ui.PURPLE, y, v -> { look.round = (float) (v / 100); look.changed(); });
        y = toggle(g, "aAnim", "Animations", look.animations, y, v -> { look.animations = v; look.changed(); });
        button(g, "aReset", "Reset appearance", cx, y, 110, 20, Ui.FIELD_HOVER, look::reset);
        return y + 28;
    }

    /** A row of equal buttons where one is selected. */
    private int choice(GuiGraphicsExtractor g, String id, String[] options, String current, int y, Consumer<String> pick) {
        int w = (cw - 8 - (options.length - 1) * 3) / options.length;
        for (int i = 0; i < options.length; i++) {
            String o = options[i];
            button(g, id + ":" + o, o, cx + i * (w + 3), y, w, 20, o.equals(current) ? Ui.PURPLE : Ui.FIELD_HOVER, () -> pick.accept(o));
        }
        return y + 25;
    }

    private int settings(GuiGraphicsExtractor g, int y) {
        y = heading(g, "Controls", y);
        y = note(g, "Open or close this menu: " + BotManagerClient.OPEN_KEY.getTranslatedKeyMessage().getString() + ". Hold for the command wheel: " + BotManagerClient.WHEEL_KEY.getTranslatedKeyMessage().getString() + ". Change both in Options > Controls > Player Bot Manager.", y);
        y = appearance(g, y);
        BotConfig c = ClientState.config;
        y = heading(g, "Limits and defaults", y);
        y = slider(g, "cMax", "Maximum number of bots", c.maxBots, 1, 100, "%.0f", Ui.PURPLE, y, v -> config(k -> k.maxBots = (int) Math.round(v)));
        y = slider(g, "cRange", "Detection range for new bots", c.detectionRange, 4, 64, "%.0f blocks", Ui.GREEN, y, v -> config(k -> k.detectionRange = Math.round(v)));
        y = slider(g, "cFollow", "Following distance for new bots", c.followDistance, 2, 32, "%.0f blocks", Ui.BLUE, y, v -> config(k -> k.followDistance = Math.round(v)));
        y = slider(g, "cPickup", "Pickup radius for new bots", c.pickupRadius, 1, 32, "%.0f blocks", Ui.GREEN, y, v -> config(k -> k.pickupRadius = Math.round(v)));
        y = slider(g, "cRespawn", "Respawn delay", c.respawnDelaySeconds, 0, 120, "%.0f s", Ui.RED_HOVER, y, v -> config(k -> k.respawnDelaySeconds = (int) Math.round(v)));
        y = heading(g, "Saving", y);
        y = toggle(g, "cAutoSave", "Automatic saving", c.autoSave, y, v -> config(k -> k.autoSave = v));
        y = slider(g, "cSaveEvery", "Save every", c.autoSaveSeconds, 15, 600, "%.0f s", Ui.BLUE, y, v -> config(k -> k.autoSaveSeconds = (int) Math.round(v)));
        y = heading(g, "Performance", y);
        y = slider(g, "cInterval", "AI thinks every (higher = less lag)", c.aiInterval, 2, 60, "%.0f ticks", Ui.PURPLE, y, v -> config(k -> k.aiInterval = (int) Math.round(v)));
        y = heading(g, "AI systems", y);
        y = toggle(g, "cCombat", "Combat AI", c.aiCombat, y, v -> config(k -> k.aiCombat = v));
        y = toggle(g, "cMove", "Movement AI", c.aiMovement, y, v -> config(k -> k.aiMovement = v));
        y = toggle(g, "cItems", "Item pickup", c.aiPickup, y, v -> config(k -> k.aiPickup = v));
        y = toggle(g, "cFood", "Eating", c.aiFood, y, v -> config(k -> k.aiFood = v));
        y = toggle(g, "cTp", "Allow teleporting to me", c.allowTeleport, y, v -> config(k -> k.allowTeleport = v));
        y = heading(g, "Visuals", y);
        y = toggle(g, "cKillMsgs", "Chat messages when a bot kills or dies", c.killMessages, y, v -> config(k -> k.killMessages = v));
        y = toggle(g, "cTags", "Bot name tags", c.nameTags, y, v -> config(k -> k.nameTags = v));
        y = toggle(g, "cHighlight", "Outlines and glowing", c.highlights, y, v -> config(k -> k.highlights = v));
        return y;
    }

    // ------------------------------------------------------------ input

    @Override
    public void mouseMoved(double x, double y) {
        mouseX = (int) x;
        mouseY = (int) y;
        super.mouseMoved(x, y);
    }

    /** Screen position of a visible control, used by the automated client tests to click it for real. */
    public int[] controlCenter(String id) {
        for (Hit h : hits) if (h.id.equals(id)) return new int[]{h.x + h.w / 2, h.y + h.h / 2};
        return null;
    }

    /** Test helpers: fill in the player-name box and scroll the current tab. */
    public void testTypePlayerName(String text) {
        playerName.setValue(text);
    }

    public void testScroll(int to) {
        scroll = to;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (super.mouseClicked(event, doubleClick)) return true;
        setFocused(null);
        if (!event.isLeftMouse()) return false;
        for (int i = hits.size() - 1; i >= 0; i--) {
            Hit h = hits.get(i);
            if (!h.contains(event.x(), event.y())) continue;
            if (h.slide != null) {
                dragging = h;
                dragTo(event.x());
            } else h.click.run();
            return true;
        }
        return false;
    }

    private void dragTo(double x) {
        double f = Math.clamp((x - dragging.x - 4) / (dragging.w - 8), 0, 1);
        dragValue = dragging.min + (dragging.max - dragging.min) * f;
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        mouseX = (int) event.x();
        mouseY = (int) event.y();
        if (dragging != null) {
            dragTo(event.x());
            return true;
        }
        return super.mouseDragged(event, dx, dy);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (dragging != null) {
            Hit h = dragging;
            dragging = null;
            h.slide.accept(dragValue);
            return true;
        }
        return super.mouseReleased(event);
    }

    @Override
    public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
        scroll = Math.clamp(scroll - (int) (vertical * 24), 0, Math.max(0, contentHeight - ch));
        return true;
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        boolean typing = getFocused() instanceof EditBox box && box.isFocused() && box.isVisible();
        if (!typing && BotManagerClient.OPEN_KEY.matches(event)) {
            onClose();
            return true;
        }
        return super.keyPressed(event);
    }
}
