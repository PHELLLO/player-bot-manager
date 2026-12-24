package io.github.phelllo.botmanager.ai.mind;

import java.util.Random;
import java.util.UUID;

/**
 * A bot's character. It is derived from the bot's id, so every bot keeps the same personality for life
 * (no extra data to save) while different bots differ from each other. All traits are 0..1.
 */
public record Personality(float bravery, float aggression, float curiosity, float sociability, float carefulness, float alertness,
                          String archetype) {

    public static Personality of(UUID id) {
        Random rnd = new Random(id.getMostSignificantBits() * 31 + id.getLeastSignificantBits());
        return build(trait(rnd), trait(rnd), trait(rnd), trait(rnd), trait(rnd), trait(rnd));
    }

    /** Builds a personality from six traits (0..1); the archetype is the strongest combination. */
    public static Personality build(float bravery, float aggression, float curiosity, float sociability, float carefulness, float alertness) {
        float warrior = bravery + aggression, scout = curiosity + alertness, guardian = sociability + carefulness,
                tactician = carefulness + alertness - aggression * 0.5f, companion = sociability + curiosity * 0.5f - aggression * 0.3f;
        String name = "Warrior";
        float best = warrior;
        if (scout > best) { best = scout; name = "Scout"; }
        if (guardian > best) { best = guardian; name = "Guardian"; }
        if (tactician > best) { best = tactician; name = "Tactician"; }
        if (companion > best) name = "Companion";
        return new Personality(bravery, aggression, curiosity, sociability, carefulness, alertness, name);
    }

    private static float trait(Random r) {
        return 0.1f + r.nextFloat() * 0.85f;
    }

    /** A short human description of the two strongest traits, for the GUI. */
    public String describe() {
        String[] names = {"brave", "aggressive", "curious", "sociable", "careful", "alert"};
        float[] v = {bravery, aggression, curiosity, sociability, carefulness, alertness};
        int a = 0, b = -1;
        for (int i = 1; i < v.length; i++) if (v[i] > v[a]) a = i;
        for (int i = 0; i < v.length; i++) if (i != a && (b < 0 || v[i] > v[b])) b = i;
        return names[a] + ", " + names[b];
    }
}
