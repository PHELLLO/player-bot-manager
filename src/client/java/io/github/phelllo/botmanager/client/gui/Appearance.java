package io.github.phelllo.botmanager.client.gui;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import io.github.phelllo.botmanager.config.BotConfig;

import java.nio.file.Files;
import java.nio.file.Path;

/** How the mod's screens look. Client only, saved in config/botmanager/appearance.json. */
public final class Appearance {
    public record Theme(String name, int accent, int accent2) {}

    public static final Theme[] THEMES = {
            new Theme("Violet", 0xFF8B5CF6, 0xFF3B82F6), new Theme("Ocean", 0xFF0EA5E9, 0xFF22D3EE),
            new Theme("Emerald", 0xFF10B981, 0xFF84CC16), new Theme("Crimson", 0xFFEF4444, 0xFFF97316),
            new Theme("Sunset", 0xFFF97316, 0xFFEC4899), new Theme("Mono", 0xFF9CA3AF, 0xFFD1D5DB)};
    public static final String[] STYLES = {"Dark", "Midnight", "Slate"};
    public static final String[] SIZES = {"Small", "Normal", "Large"};

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static Appearance instance;

    public String theme = "Violet";
    public String style = "Dark";
    public String size = "Normal";
    /** 0.5 to 1: how solid the panels are. */
    public float opacity = 0.94f;
    /** 0 to 0.8: how much the game behind the menu is darkened. */
    public float dim = 0.56f;
    /** 0 to 2: multiplier for corner rounding (1 = default, 0 = square). */
    public float round = 1f;
    public boolean animations = true;

    public static Appearance get() {
        if (instance == null) {
            try {
                Path file = path();
                if (Files.exists(file)) instance = GSON.fromJson(Files.readString(file), Appearance.class);
            } catch (Exception e) {
                e.printStackTrace();
            }
            if (instance == null) instance = new Appearance();
            instance.clamp();
            instance.apply();
        }
        return instance;
    }

    private static Path path() {
        return BotConfig.dir().resolve("appearance.json");
    }

    public void clamp() {
        opacity = Math.clamp(opacity, 0.5f, 1f);
        dim = Math.clamp(dim, 0f, 0.8f);
        round = Math.clamp(round, 0f, 2f);
        if (theme(theme) == null) theme = "Violet";
        if (!java.util.List.of(STYLES).contains(style)) style = "Dark";
        if (!java.util.List.of(SIZES).contains(size)) size = "Normal";
    }

    public static Theme theme(String name) {
        for (Theme t : THEMES) if (t.name.equals(name)) return t;
        return null;
    }

    public void reset() {
        Appearance d = new Appearance();
        theme = d.theme;
        style = d.style;
        size = d.size;
        opacity = d.opacity;
        dim = d.dim;
        round = d.round;
        animations = d.animations;
        changed();
    }

    /** Applies the colors and saves. Call after changing anything. */
    public void changed() {
        clamp();
        apply();
        try {
            Files.createDirectories(path().getParent());
            Files.writeString(path(), GSON.toJson(this));
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    public int panelWidth() { return switch (size) { case "Small" -> 440; case "Large" -> 640; default -> 520; }; }
    public int panelHeight() { return switch (size) { case "Small" -> 270; case "Large" -> 380; default -> 310; }; }
    public int dimColor() { return ((int) (dim * 255)) << 24; }

    public void apply() {
        Theme t = theme(theme);
        Ui.PURPLE = t.accent;
        Ui.BLUE = t.accent2;
        int a = (int) (opacity * 255) << 24;
        switch (style) {
            case "Midnight" -> set(a, 0x08080A, 0x000000, 0x101014, 0x1A1B21, 0x25272F);
            case "Slate" -> set(a, 0x262933, 0x171921, 0x20232D, 0x2E323E, 0x3B4050);
            default -> set(a, 0x1B1C22, 0x0B0B0E, 0x17181E, 0x24262F, 0x303341);
        }
    }

    private static void set(int alpha, int bg, int panel, int card, int field, int hover) {
        Ui.BG = alpha | bg;
        Ui.PANEL = alpha | panel;
        Ui.CARD = 0xFF000000 | card;
        Ui.FIELD = 0xFF000000 | field;
        Ui.FIELD_HOVER = 0xFF000000 | hover;
    }
}
