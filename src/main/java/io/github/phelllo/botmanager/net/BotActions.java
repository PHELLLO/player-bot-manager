package io.github.phelllo.botmanager.net;

import io.github.phelllo.botmanager.appearance.BotSettings;
import io.github.phelllo.botmanager.config.BotConfig;
import io.github.phelllo.botmanager.combat.BotTargeting;
import io.github.phelllo.botmanager.entity.BotEntity;
import io.github.phelllo.botmanager.inventory.BotMenu;
import io.github.phelllo.botmanager.preset.PresetManager;
import io.github.phelllo.botmanager.team.BotTeam;
import io.github.phelllo.botmanager.world.BotManager;
import io.github.phelllo.botmanager.world.BotRecord;
import io.github.phelllo.botmanager.world.BotWorldData;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.UUID;

/** Executes every GUI button on the server, then replies with fresh state. */
public final class BotActions {
    public static void handle(ServerPlayer player, CompoundTag in) {
        String message = run(player, in);
        // The command wheel has no screen to show its answer in, so it goes to chat.
        if (in.getStringOr("action", "").equals("all")) player.sendSystemMessage(net.minecraft.network.chat.Component.literal(message));
        if (ServerPlayNetworking.canSend(player, BotNet.State.TYPE)) {
            ServerPlayNetworking.send(player, new BotNet.State(state(player, message)));
        }
    }

    /** Performs the action and returns a message for the player (empty if there is nothing to say). */
    public static String run(ServerPlayer player, CompoundTag in) {
        var server = player.level().getServer();
        BotWorldData data = BotManager.data(server);
        String action = in.getStringOr("action", "");
        String value = in.getStringOr("value", "");
        data.setDirty();

        switch (action) {
            case "refresh" -> { return ""; }
            case "spawn" -> {
                BotRecord r = BotManager.spawn(player, null);
                return r == null ? "Bot limit reached (" + BotConfig.get().maxBots + "). Raise it in Settings." : "Spawned " + r.settings.name();
            }
            case "nullSpawn" -> { return io.github.phelllo.botmanager.world.NullMode.spawn(player); }
            case "nullLead" -> { return io.github.phelllo.botmanager.world.NullMode.order(player, true); }
            case "nullHold" -> { return io.github.phelllo.botmanager.world.NullMode.order(player, false); }
            case "nullTotem" -> {
                if (io.github.phelllo.botmanager.world.NullMode.soldiers(server, player.getUUID()).isEmpty()) return "Spawn the NULL army first";
                if (io.github.phelllo.botmanager.world.NullMode.holdsTotem(player)) return "You already hold a Totem of NULL";
                io.github.phelllo.botmanager.world.NullMode.give(player);
                return "A new Totem of NULL was added to your inventory";
            }
            case "deleteAll" -> {
                var mine = BotManager.ownedBy(server, player.getUUID());
                mine.forEach(r -> BotManager.delete(player, r));
                return "Deleted " + mine.size() + " bot(s)";
            }
            case "config" -> {
                if (!server.isSingleplayer() && !server.getPlayerList().isOp(player.nameAndId())) return "Only operators can change settings";
                try {
                    BotConfig.applyJson(value);
                } catch (RuntimeException e) {
                    return "Invalid settings";
                }
                for (BotRecord r : data.bots.values()) if (r.entity != null) r.entity.applySettings();
                return "";
            }
            case "teamCreate" -> {
                String name = value.strip();
                if (name.isEmpty() || name.length() > 32) return "Enter a team name (1-32 characters)";
                BotTeam t = new BotTeam(UUID.randomUUID().toString(), player.getUUID().toString(), name, in.getIntOr("color", 0x3B82F6));
                data.teams.put(t.id, t);
                return "Created team " + name;
            }
            case "teamEdit", "teamDelete" -> {
                BotTeam t = data.teams.get(in.getStringOr("team", ""));
                if (t == null || !t.owner.equals(player.getUUID().toString())) return "Team not found";
                if (action.equals("teamDelete")) {
                    data.teams.remove(t.id);
                    for (BotRecord r : data.bots.values()) if (r.settings.str("team").equals(t.id)) r.settings.tag.putString("team", "");
                    return "Deleted team " + t.name;
                }
                switch (in.getStringOr("key", "")) {
                    case "name" -> { if (!value.isBlank() && value.length() <= 32) t.name = value.strip(); }
                    case "color" -> t.color = Integer.parseInt(value) & 0xFFFFFF;
                    case "friendlyFire" -> t.friendlyFire = Boolean.parseBoolean(value);
                    case "cooperate" -> t.cooperate = Boolean.parseBoolean(value);
                    case "combat" -> { if (value.isEmpty() || BotSettings.COMBAT_MODES.contains(value)) t.combat = value; }
                    default -> { }
                }
                return "";
            }
            case "presetSpawn" -> {
                CompoundTag preset = PresetManager.load(value);
                if (preset == null) return "Could not read preset " + value;
                BotRecord r = BotManager.spawn(player, preset);
                return r == null ? "Bot limit reached (" + BotConfig.get().maxBots + ")" : "Spawned " + r.settings.name() + " from " + value;
            }
            case "pvpNull" -> {
                int n = 35;
                try { n = Integer.parseInt(value.strip()); } catch (NumberFormatException ignored) { }
                return io.github.phelllo.botmanager.world.NullMode.spawn(player, n, true);
            }
            case "pref" -> {
                String k = in.getStringOr("key", "");
                if (!java.util.Set.of("noRespawn", "nullNoRespawn", "pvpNoRespawn").contains(k)) return "Unknown setting";
                data.prefs(player.getUUID()).tag.putBoolean(k, Boolean.parseBoolean(value));
                return "";
            }
            case "nullReach" -> { return io.github.phelllo.botmanager.world.NullMode.reach(player, Boolean.parseBoolean(value)); }
            case "nullClear" -> {
                var mine = io.github.phelllo.botmanager.world.NullMode.soldiers(server, player.getUUID());
                for (var r : new java.util.ArrayList<>(mine)) BotManager.delete(player, r);
                return mine.isEmpty() ? "No NULL soldiers to remove" : "Removed " + mine.size() + " NULL soldiers";
            }
            case "pvpClear" -> {
                int n = io.github.phelllo.botmanager.world.NullMode.clearEnemies(server, player.getUUID());
                return n == 0 ? "No PvP enemies to remove" : "Removed " + n + " PvP enemies";
            }
            case "fighterDelete" -> {
                return io.github.phelllo.botmanager.preset.FighterStore.delete(value) ? "Deleted fighter " + value : "Could not delete fighter";
            }
            case "fighterSpawn" -> {
                CompoundTag fighter = io.github.phelllo.botmanager.preset.FighterStore.load(value);
                if (fighter == null) return "Could not read fighter " + value;
                String[] parts = in.getStringOr("key", "1:fight").split(":");
                int n = 1;
                try { n = Math.clamp(Integer.parseInt(parts[0]), 1, 50); } catch (NumberFormatException ignored) { }
                boolean fight = parts.length < 2 || parts[1].equals("fight");
                int made = 0;
                for (int i = 0; i < n; i++) {
                    BotRecord copy = BotManager.spawn(player, fighter.copy(), false, st -> {
                        if (fight) {
                            st.tag.putBoolean("pvpEnemy", true);
                            st.tag.putString("behavior", "IDLE");
                            st.tag.putString("combat", "AGGRESSIVE");
                            st.tag.putBoolean("build", true);
                            st.tag.putBoolean("dig", true);
                            st.tag.putBoolean("retreat", false);
                        }
                    });
                    if (copy == null) break;
                    if (fight && copy.entity != null) io.github.phelllo.botmanager.world.NullMode.placeAround(player, copy, 14 + i % 6);
                    made++;
                }
                if (made == 0) return "Bot limit reached (" + BotConfig.get().maxBots + ")";
                return made + (fight ? " x " + value + " are coming to fight you" : " x " + value + " joined you as allies")
                        + (made < n ? " (stopped at the bot limit)" : "");
            }
            case "presetDelete" -> {
                return PresetManager.delete(value) ? "Deleted preset " + value : "Could not delete preset";
            }
            case "presetImport" -> {
                CompoundTag preset = PresetManager.parse(value);
                if (preset == null) return "The clipboard doesn't contain a valid preset";
                String name = preset.getCompoundOrEmpty("settings").getStringOr("name", "Imported");
                return PresetManager.save(name, preset) ? "Imported preset " + PresetManager.clean(name) : "Could not save preset";
            }
            case "formation" -> {
                return data.prefs(player.getUUID()).setFormation(value) ? "" : "Unknown formation";
            }
            case "playerAdd" -> {
                String who = value.strip(), kind = in.getStringOr("key", "");
                if (who.equalsIgnoreCase(player.getScoreboardName())) return "That's you!";
                if (!data.prefs(player.getUUID()).add(who, kind)) return "Type a player name (letters, numbers and _)";
                return "Added " + who + " to " + kind.toLowerCase(java.util.Locale.ROOT) + " players";
            }
            case "playerToggle" -> {
                data.prefs(player.getUUID()).toggle(value);
                return "";
            }
            case "playerRemove" -> {
                data.prefs(player.getUUID()).remove(value);
                return "Removed " + value;
            }
            case "all" -> { return all(player, value, in.getStringOr("key", "")); }
            default -> { }
        }

        BotRecord r;
        try {
            r = data.bots.get(UUID.fromString(in.getStringOr("bot", "")));
        } catch (IllegalArgumentException e) {
            return "Select a bot first";
        }
        if (r == null || !r.owner.equals(player.getUUID())) return "That bot no longer exists";
        BotEntity bot = r.entity;
        String name = r.settings.name();

        switch (action) {
            case "brainReset" -> {
                r.settings.resetBrain();
                if (bot != null) bot.applySettings();
                return "Brain settings reset to default";
            }
            case "brainCopyAll" -> {
                int n = 0;
                for (BotRecord o : BotManager.ownedBy(server, player.getUUID())) {
                    if (o == r) continue;
                    r.settings.copyBrainTo(o.settings);
                    n++;
                }
                return "Copied this bot's brain settings to " + n + " other bots";
            }
            case "set" -> {
                String key = in.getStringOr("key", "");
                if (BotSettings.TRAITS.contains(key) && r.settings.bool("traitsAuto")) {
                    // Editing one trait switches to a custom personality that starts from the automatic one.
                    var auto = io.github.phelllo.botmanager.ai.mind.Personality.of(r.id);
                    float[] v = {auto.bravery(), auto.aggression(), auto.curiosity(), auto.sociability(), auto.carefulness(), auto.alertness()};
                    for (int i = 0; i < 6; i++) r.settings.tag.putDouble(BotSettings.TRAITS.get(i), Math.round(v[i] * 100));
                    r.settings.tag.putBoolean("traitsAuto", false);
                }
                if (!r.settings.set(key, value)) return "Invalid value for " + key;
                if (bot != null) {
                    bot.applySettings();
                    if (key.equals("maxHealth")) bot.setHealth(bot.getMaxHealth());
                }
            }
            case "job" -> {
                if (!r.settings.set("job", value)) return "Unknown job";
                if (value.equals("NONE")) return "Job cleared";
                net.minecraft.core.BlockPos c = bot != null ? bot.blockPosition() : net.minecraft.core.BlockPos.containing(r.x, r.y, r.z);
                r.settings.tag.putInt("jobX", c.getX());
                r.settings.tag.putInt("jobY", c.getY());
                r.settings.tag.putInt("jobZ", c.getZ());
                BotManager.setBehavior(r, "IDLE");
                return name + " will work here. Give it " + (value.equals("WOOD") ? "an axe" : value.equals("MINE") ? "a pickaxe" : "seeds (optional)") + ".";
            }
            case "team" -> {
                if (!value.isEmpty()) {
                    BotTeam t = data.teams.get(value);
                    if (t == null || !t.owner.equals(player.getUUID().toString())) return "Team not found";
                }
                r.settings.tag.putString("team", value);
            }
            case "delete" -> {
                BotManager.delete(player, r);
                return "Deleted " + name;
            }
            case "respawn" -> {
                return BotManager.respawn(server, r) ? name + " is back" : name + " can't respawn right now";
            }
            case "follow" -> BotManager.setBehavior(r, "FOLLOW");
            case "stay" -> BotManager.setBehavior(r, "STAY");
            case "idle", "stand", "stopPatrol" -> BotManager.setBehavior(r, "IDLE");
            case "sit" -> BotManager.setBehavior(r, "SIT");
            case "come" -> BotManager.setBehavior(r, "COME");
            case "guard" -> {
                if (bot == null && !BotManager.bringToOwner(r, player)) return name + " isn't in the world right now";
                r.guard = player.blockPosition();
                BotManager.setBehavior(r, "GUARD");
                return name + " will guard " + r.guard.toShortString();
            }
            case "patrolAdd" -> {
                if (r.patrol.size() >= 32) return "Maximum 32 patrol points";
                r.patrol.add(player.blockPosition());
                return "Patrol point " + r.patrol.size() + " set at " + player.blockPosition().toShortString();
            }
            case "patrolClear" -> {
                r.patrol.clear();
                if (r.settings.behavior().equals("PATROL")) BotManager.setBehavior(r, "IDLE");
                return "Patrol points cleared";
            }
            case "patrol" -> {
                if (r.patrol.size() < 2) return "Add at least 2 patrol points first";
                BotManager.setBehavior(r, "PATROL");
            }
            case "setHome" -> {
                if (bot == null) return name + " isn't in the world right now";
                r.home = bot.blockPosition();
                return "Respawn location saved at " + r.home.toShortString();
            }
            case "teleport" -> {
                if (!BotConfig.get().allowTeleport) return "Teleporting is turned off in Settings";
                return BotManager.bringToOwner(r, player) ? "" : name + " can't teleport right now";
            }
            case "presetSave" -> {
                BotTeam t = data.teams.get(r.settings.str("team"));
                String presetName = value.isBlank() ? name : value;
                return PresetManager.save(presetName, PresetManager.fromRecord(r, t == null ? "" : t.name))
                        ? "Saved preset " + PresetManager.clean(presetName) : "Enter a valid preset name";
            }
            case "fighterSave" -> {
                String fname = value.isBlank() ? name : value;
                return io.github.phelllo.botmanager.preset.FighterStore.save(fname, r)
                        ? "Saved " + name + " to the fighter database as " + PresetManager.clean(fname) : "Enter a valid fighter name";
            }
            case "presetLoad" -> {
                CompoundTag preset = PresetManager.load(value);
                if (preset == null) return "Could not read preset " + value;
                if (bot == null) return name + " isn't in the world right now";
                boolean withItems = PresetManager.mayCopyItems(player);
                if (withItems) for (var stack : bot.takeEverything()) player.spawnAtLocation(player.level(), stack);
                CompoundTag saved = preset.getCompoundOrEmpty("settings");
                for (String key : saved.keySet()) {
                    if (key.equals("team") || key.equals("behavior")) continue;
                    r.settings.tag.put(key, saved.get(key).copy());
                }
                if (withItems) {
                    r.entityData = preset.getCompoundOrEmpty("entity").copy();
                    for (String k : new String[]{"Pos", "Motion", "Rotation", "UUID", "Passengers", "sleeping_pos"}) r.entityData.remove(k);
                    double x = bot.getX(), y = bot.getY(), z = bot.getZ();
                    bot.restoreFrom(r);
                    bot.snapTo(x, y, z);
                }
                bot.applySettings();
                return withItems ? "Loaded " + value + " onto " + r.settings.name() + ". Its previous items were dropped next to you."
                        : "Loaded the settings of " + value + " onto " + r.settings.name() + ". Items only copy in Creative mode.";
            }
            case "presetExport" -> {
                return "";
            }
            case "duplicate" -> {
                BotTeam t = data.teams.get(r.settings.str("team"));
                BotRecord copy = BotManager.spawn(player, PresetManager.fromRecord(r, t == null ? "" : t.name));
                return copy == null ? "Bot limit reached (" + BotConfig.get().maxBots + ")" : "Created " + copy.settings.name();
            }
            case "inventory" -> {
                if (bot == null || bot.level() != player.level()) return name + " isn't loaded near you. Use Teleport to me first.";
                BotMenu.open(player, bot);
            }
            case "hold" -> {
                if (bot == null) return name + " isn't in the world right now";
                int slot = in.getIntOr("slot", -1);
                if (slot < 0 || slot >= BotEntity.INVENTORY_SIZE) return "Invalid slot";
                var next = bot.inventory.getItem(slot);
                bot.inventory.setItem(slot, bot.getMainHandItem());
                bot.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, next);
                r.settings.tag.putString("weapon", "MANUAL");
            }
            case "attack" -> {
                if (bot == null) return name + " isn't in the world right now";
                LivingEntity victim = lookedAt(player, bot);
                if (victim == null) return "Look at a creature (within 48 blocks) and try again";
                if (r.settings.behavior().equals("SIT")) BotManager.setBehavior(r, "IDLE");
                bot.brain.orderAttack(victim);
                return name + " is attacking " + victim.getName().getString();
            }
            case "stopAttack" -> {
                if (bot != null) bot.brain.stopAttacking();
            }
            case "mount" -> {
                if (bot == null) return name + " isn't in the world right now";
                Mob best = null;
                for (Mob m : bot.level().getEntitiesOfClass(Mob.class, bot.getBoundingBox().inflate(12),
                        m -> m != bot && !(m instanceof BotEntity) && m.isAlive() && !m.isBaby() && !m.isVehicle() && m.isSaddled())) {
                    if (best == null || m.distanceToSqr(bot) < best.distanceToSqr(bot)) best = m;
                }
                if (best == null) return "No free saddled animal within 12 blocks of " + name;
                bot.brain.orderMount(best);
                return name + " is going to ride the " + best.getType().getDescription().getString();
            }
            case "dismount" -> {
                if (bot != null) bot.stopRiding();
            }
            default -> { return "Unknown action: " + action; }
        }
        return "";
    }

    /** One order for every bot the player owns. Used by the command wheel. */
    private static String all(ServerPlayer player, String order, String only) {
        var mine = BotManager.ownedBy(player.level().getServer(), player.getUUID());
        mine.removeIf(r -> r.dead);
        // An optional list of bot ids limits the order to the bots the player ticked.
        if (!only.isEmpty()) {
            java.util.Set<String> ids = java.util.Set.of(only.split(","));
            mine.removeIf(r -> !ids.contains(r.id.toString()));
        }
        if (mine.isEmpty()) return "You don't have any bots right now";
        String count = mine.size() + (mine.size() == 1 ? " bot" : " bots");
        switch (order) {
            case "pvpOn", "pvpOff" -> {
                boolean on = order.equals("pvpOn");
                for (BotRecord r : mine) {
                    r.settings.tag.putBoolean("pvpEnemy", on);
                    if (on) {
                        r.settings.tag.putString("combat", "AGGRESSIVE");
                        r.settings.tag.putBoolean("build", true);
                        r.settings.tag.putBoolean("dig", true);
                        r.settings.tag.putBoolean("retreat", false);
                        BotManager.setBehavior(r, "IDLE");
                    } else {
                        r.settings.tag.putBoolean("dig", false);
                        if (r.entity != null) r.entity.brain.stopAttacking();
                        BotManager.setBehavior(r, "FOLLOW");
                    }
                }
                return on ? count + " turned into enemies. They will hunt you." : count + " are friends again";
            }
            case "stuckHelpOn", "stuckHelpOff" -> {
                boolean on = order.equals("stuckHelpOn");
                for (BotRecord r : mine) r.settings.tag.putBoolean("stuckHelp", on);
                return count + (on ? ": stuck help is on. They pearl, dig, fly or build to get to you." : ": stuck help is off");
            }
            case "follow", "stay" -> {
                for (BotRecord r : mine) {
                    if (r.entity != null) r.entity.brain.stopAttacking();
                    BotManager.setBehavior(r, order.equals("follow") ? "FOLLOW" : "STAY");
                }
                return count + (order.equals("follow") ? " following you" : " staying");
            }
            case "guard" -> {
                for (BotRecord r : mine) {
                    if (r.entity == null && !BotManager.bringToOwner(r, player)) continue;
                    r.guard = player.blockPosition();
                    BotManager.setBehavior(r, "GUARD");
                }
                return count + " guarding this spot";
            }
            case "attack" -> {
                LivingEntity victim = null;
                for (BotRecord r : mine) if (victim == null && r.entity != null) victim = lookedAt(player, r.entity);
                if (victim == null) return "Look at the one they should attack, then try again";
                for (BotRecord r : mine) {
                    if (r.entity == null || !BotTargeting.valid(r.entity, victim)) continue;
                    if (r.settings.behavior().equals("SIT")) BotManager.setBehavior(r, "IDLE");
                    r.entity.brain.orderAttack(victim);
                }
                return count + " attacking " + victim.getName().getString();
            }
            default -> { return "Unknown order: " + order; }
        }
    }

    /** The living entity closest to the player's crosshair, ignoring the bot itself and friends. */
    private static LivingEntity lookedAt(ServerPlayer player, BotEntity bot) {
        Vec3 eye = player.getEyePosition();
        Vec3 end = eye.add(player.getViewVector(1).scale(48));
        LivingEntity best = null;
        double bestDist = Double.MAX_VALUE;
        for (LivingEntity e : player.level().getEntitiesOfClass(LivingEntity.class, new AABB(eye, end).inflate(2),
                e -> e != player && e != bot && e.isAlive() && !BotManager.isFriendly(bot.record(), e))) {
            var hit = e.getBoundingBox().inflate(0.4).clip(eye, end);
            if (hit.isEmpty() || !player.hasLineOfSight(e)) continue;
            double d = hit.get().distanceToSqr(eye);
            if (d < bestDist) {
                bestDist = d;
                best = e;
            }
        }
        return best;
    }

    public static CompoundTag state(ServerPlayer player, String message) {
        var server = player.level().getServer();
        BotWorldData data = BotManager.data(server);
        CompoundTag out = new CompoundTag();
        out.putString("message", message);
        out.putString("config", BotConfig.get().toJson());
        ListTag bots = new ListTag();
        for (BotRecord r : BotManager.ownedBy(server, player.getUUID())) {
            CompoundTag b = new CompoundTag();
            b.putString("id", r.id.toString());
            var synced = r.settings.tag.copy();
            synced.remove("mem");
            b.put("settings", synced);
            BotEntity e = r.entity;
            b.putInt("entity", e != null && e.level() == player.level() ? e.getId() : -1);
            b.putBoolean("dead", r.dead);
            b.putInt("respawnTicks", r.respawnTicks);
            double max = r.settings.num("maxHealth");
            b.putFloat("health", r.dead ? 0 : e != null ? e.getHealth() : r.entityData.getFloatOr("Health", (float) max));
            b.putFloat("maxHealth", e != null ? e.getMaxHealth() : (float) max);
            b.putString("status", r.dead ? "Dead" : e != null ? e.brain.status() : "Unloaded");
            if (e != null) {
                b.putString("personality", e.brain.mind().summary());
                var tr = e.brain.mind().personality();
                b.putIntArray("traits", new int[]{Math.round(tr.bravery() * 100), Math.round(tr.aggression() * 100), Math.round(tr.curiosity() * 100),
                        Math.round(tr.sociability() * 100), Math.round(tr.carefulness() * 100), Math.round(tr.alertness() * 100)});
                b.putString("experience", e.brain.mind().experienceLabel());
                b.putString("intent", e.brain.mind().intent().label);
                b.putInt("memDangers", e.brain.mind().memory().dangerCount());
                b.putInt("memFoes", e.brain.mind().memory().foeTypes());
                b.putInt("memPlaces", e.brain.mind().memory().visitedCount());
            }
            b.putInt("hunger", e != null ? e.brain.hunger : r.entityData.getIntOr("BotHunger", 20));
            b.putInt("patrolPoints", r.patrol.size());
            BlockPos g = r.guard;
            b.putString("guard", g == null ? "" : g.toShortString());
            b.putInt("kills", r.kills);
            b.putInt("deaths", r.deaths);
            b.putFloat("damageDealt", r.damageDealt);
            b.putFloat("damageReceived", r.damageReceived);
            b.putLong("aliveTicks", r.aliveTicks);
            bots.add(b);
        }
        out.put("bots", bots);
        ListTag teams = new ListTag();
        for (BotTeam t : data.teams.values()) if (t.owner.equals(player.getUUID().toString())) teams.add(t.save());
        out.put("teams", teams);
        ListTag presets = new ListTag();
        for (String p : PresetManager.list()) presets.add(StringTag.valueOf(p));
        out.put("presets", presets);
        ListTag fighters = new ListTag();
        for (String f : io.github.phelllo.botmanager.preset.FighterStore.list()) fighters.add(StringTag.valueOf(f));
        out.put("fighters", fighters);
        var prefs = data.prefs(player.getUUID());
        out.putString("formation", prefs.formation());
        out.putBoolean("noRespawn", prefs.tag.getBooleanOr("noRespawn", false));
        out.putBoolean("nullNoRespawn", prefs.tag.getBooleanOr("nullNoRespawn", true));
        out.putBoolean("pvpNoRespawn", prefs.tag.getBooleanOr("pvpNoRespawn", true));
        out.put("players", prefs.players().copy());
        return out;
    }
}
