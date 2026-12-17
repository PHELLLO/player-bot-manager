package io.github.phelllo.botmanager.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;

import java.nio.file.Files;
import java.nio.file.Path;

/** Global mod settings, stored in config/botmanager/config.json. */
public final class BotConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static BotConfig instance;

    public int maxBots = 20;
    public double detectionRange = 16;
    public double followDistance = 4;
    public double pickupRadius = 6;
    public int respawnDelaySeconds = 5;
    public boolean autoSave = true;
    public int autoSaveSeconds = 120;
    public int aiInterval = 10;
    public boolean aiCombat = true;
    public boolean aiMovement = true;
    public boolean aiPickup = true;
    public boolean aiFood = true;
    public boolean nameTags = true;
    public boolean highlights = true;
    public boolean allowTeleport = true;
    public boolean killMessages = true;

    public static Path dir() {
        return FabricLoader.getInstance().getConfigDir().resolve("botmanager");
    }

    public static BotConfig get() {
        if (instance == null) {
            Path file = dir().resolve("config.json");
            try {
                if (Files.exists(file)) instance = GSON.fromJson(Files.readString(file), BotConfig.class);
            } catch (Exception e) {
                e.printStackTrace();
            }
            if (instance == null) instance = new BotConfig();
            instance.clamp();
        }
        return instance;
    }

    public void clamp() {
        maxBots = Math.clamp(maxBots, 1, 200);
        detectionRange = Math.clamp(detectionRange, 4, 64);
        followDistance = Math.clamp(followDistance, 2, 32);
        pickupRadius = Math.clamp(pickupRadius, 1, 32);
        respawnDelaySeconds = Math.clamp(respawnDelaySeconds, 0, 600);
        autoSaveSeconds = Math.clamp(autoSaveSeconds, 15, 3600);
        aiInterval = Math.clamp(aiInterval, 2, 60);
    }

    public void save() {
        clamp();
        try {
            Files.createDirectories(dir());
            Files.writeString(dir().resolve("config.json"), GSON.toJson(this));
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    public String toJson() { return GSON.toJson(this); }

    public static void applyJson(String json) {
        BotConfig c = GSON.fromJson(json, BotConfig.class);
        if (c != null) {
            instance = c;
            c.save();
        }
    }
}
