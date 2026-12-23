package io.github.phelllo.botmanager.world;

import io.github.phelllo.botmanager.BotManagerMod;
import io.github.phelllo.botmanager.appearance.BotSettings;
import io.github.phelllo.botmanager.config.BotConfig;
import io.github.phelllo.botmanager.entity.BotEntity;
import io.github.phelllo.botmanager.team.BotTeam;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

import java.util.*;

/** Lifecycle of all bots: spawning, loading, death and respawn, deletion, friend/foe rules. */
public final class BotManager {
    private static final String[] NAMES = {"Alex", "Blaze", "Cobalt", "Drake", "Echo", "Flint", "Ghost", "Hunter", "Iris", "Jax",
            "Kai", "Luna", "Milo", "Nova", "Onyx", "Pixel", "Quinn", "Raven", "Sage", "Titan", "Vex", "Wolf", "Xander", "Yuki", "Zane"};
    private static final int[] COLORS = {0x8B5CF6, 0x3B82F6, 0x22C55E, 0xEF4444, 0xF59E0B, 0xEC4899, 0x06B6D4, 0x84CC16, 0xF97316, 0xA855F7};
    private static final Random RANDOM = new Random();

    /** victim id (player uuid or bot record id) -> who hurt them last. */
    private static final Map<UUID, LinkedHashMap<UUID, Long>> grudges = new HashMap<>();
    /** Recent hits by safe players, keyed by owner + attacker. */
    private static final Map<String, List<Long>> safeHits = new HashMap<>();
    public static final int SAFE_HITS = 3;
    private static final int SAFE_WINDOW = 200;

    /** Direction each owner last walked in; formations line up behind it. */
    private static final Map<UUID, Heading> headings = new HashMap<>();
    private record Heading(double x, double z, float yaw) { }

    public static void reset() {
        grudges.clear();
        safeHits.clear();
        headings.clear();
    }

    public static float heading(ServerPlayer owner) {
        Heading h = headings.get(owner.getUUID());
        if (h == null) {
            h = new Heading(owner.getX(), owner.getZ(), owner.getYRot());
            headings.put(owner.getUUID(), h);
        }
        double dx = owner.getX() - h.x, dz = owner.getZ() - h.z;
        if (dx * dx + dz * dz > 0.64) {
            h = new Heading(owner.getX(), owner.getZ(), (float) Math.toDegrees(Math.atan2(-dx, dz)));
            headings.put(owner.getUUID(), h);
        }
        return h.yaw;
    }

    public static BotWorldData data(MinecraftServer server) {
        return BotWorldData.get(server);
    }

    public static List<BotRecord> ownedBy(MinecraftServer server, UUID owner) {
        List<BotRecord> out = new ArrayList<>();
        for (BotRecord r : data(server).bots.values()) if (r.owner.equals(owner)) out.add(r);
        return out;
    }

    public static BotRecord spawn(ServerPlayer owner, CompoundTag preset) {
        return spawn(owner, preset, false, null);
    }

    public static BotRecord spawn(ServerPlayer owner, CompoundTag preset, boolean ignoreLimit, java.util.function.Consumer<BotSettings> customize) {
        MinecraftServer server = owner.level().getServer();
        BotWorldData data = data(server);
        if (!ignoreLimit && data.bots.size() >= BotConfig.get().maxBots) return null;
        int color = COLORS[RANDOM.nextInt(COLORS.length)];
        BotSettings settings = BotSettings.create(uniqueName(data), color);
        if (preset != null) {
            CompoundTag saved = preset.getCompoundOrEmpty("settings");
            for (String key : saved.keySet()) if (!key.equals("mem")) settings.tag.put(key, saved.get(key).copy());
            settings.tag.putString("team", "");
            String teamName = preset.getStringOr("teamName", "");
            for (BotTeam team : data.teams.values())
                if (team.owner.equals(owner.getUUID().toString()) && team.name.equals(teamName)) settings.tag.putString("team", team.id);
            settings.tag.putString("name", uniqueName(data, settings.name()));
            String b = settings.behavior();
            if (b.equals("PATROL") || b.equals("GUARD") || !BotSettings.BEHAVIORS.contains(b)) settings.tag.putString("behavior", "FOLLOW");
        }
        if (customize != null) customize.accept(settings);
        BotRecord r = new BotRecord(UUID.randomUUID(), owner.getUUID(), settings);
        ServerLevel level = owner.level();
        if (preset != null) {
            r.entityData = preset.getCompoundOrEmpty("entity").copy();
            for (String k : List.of("Pos", "Motion", "Rotation", "UUID", "Passengers", "sleeping_pos")) r.entityData.remove(k);
            if (!preset.getBooleanOr("keepItems", false) && !io.github.phelllo.botmanager.preset.PresetManager.mayCopyItems(owner)) io.github.phelllo.botmanager.preset.PresetManager.stripItems(r.entityData);
        }
        BlockPos at = spotNear(owner);
        place(r, level, at);
        r.home = at;
        data.bots.put(r.id, r);
        BotEntity bot = materialize(r, level, at);
        if (bot == null) {
            data.bots.remove(r.id);
            return null;
        }
        if (preset == null) bot.setHealth(bot.getMaxHealth());
        data.setDirty();
        return r;
    }

    private static String uniqueName(BotWorldData data) {
        for (int i = 0; i < 100; i++) {
            String n = NAMES[RANDOM.nextInt(NAMES.length)] + "_" + (100 + RANDOM.nextInt(900));
            if (data.bots.values().stream().noneMatch(r -> r.settings.name().equalsIgnoreCase(n))) return n;
        }
        return "Bot_" + UUID.randomUUID().toString().substring(0, 8);
    }

    static String uniqueName(BotWorldData data, String wanted) {
        String n = wanted;
        for (int i = 2; ; i++) {
            final String c = n;
            if (data.bots.values().stream().noneMatch(r -> r.settings.name().equalsIgnoreCase(c))) return n;
            String suffix = "_" + i;
            n = wanted.substring(0, Math.min(wanted.length(), 32 - suffix.length())) + suffix;
        }
    }

    private static void place(BotRecord r, ServerLevel level, BlockPos at) {
        r.dimension = level.dimension().identifier().toString();
        r.x = at.getX() + 0.5;
        r.y = at.getY();
        r.z = at.getZ() + 0.5;
    }

    private static BlockPos spotNear(ServerPlayer player) {
        BlockPos base = player.blockPosition();
        for (int attempt = 0; attempt < 16; attempt++) {
            BlockPos candidate = base.offset(RANDOM.nextInt(7) - 3, 0, RANDOM.nextInt(7) - 3);
            BlockPos safe = findSafeSpot(player.level(), candidate, 2);
            if (safe != null) return safe;
        }
        return base;
    }

    public static BlockPos findSafeSpot(ServerLevel level, BlockPos around, int radius) {
        for (int r = 0; r <= radius; r++)
            for (int dx = -r; dx <= r; dx++)
                for (int dz = -r; dz <= r; dz++) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) != r) continue;
                    for (int dy : new int[]{0, 1, -1, 2, -2}) {
                        BlockPos p = around.offset(dx, dy, dz);
                        if (safe(level, p)) return p;
                    }
                }
        return null;
    }

    private static boolean safe(ServerLevel level, BlockPos p) {
        BlockState below = level.getBlockState(p.below());
        BlockState feet = level.getBlockState(p);
        BlockState head = level.getBlockState(p.above());
        return !below.getCollisionShape(level, p.below()).isEmpty()
                && feet.getCollisionShape(level, p).isEmpty() && head.getCollisionShape(level, p.above()).isEmpty()
                && feet.getFluidState().isEmpty() && head.getFluidState().isEmpty() && below.getFluidState().isEmpty();
    }

    private static BotEntity materialize(BotRecord r, ServerLevel level, BlockPos overridePos) {
        BotEntity bot = BotManagerMod.BOT.create(level, EntitySpawnReason.COMMAND);
        if (bot == null) return null;
        bot.restoreFrom(r);
        if (overridePos != null) bot.snapTo(overridePos.getX() + 0.5, overridePos.getY(), overridePos.getZ() + 0.5, 0, 0);
        else bot.snapTo(r.x, r.y, r.z, bot.getYRot(), bot.getXRot());
        bot.bind(r);
        if (bot.getHealth() <= 0) bot.setHealth(bot.getMaxHealth());
        r.entity = bot;
        if (!level.addFreshEntity(bot)) {
            r.entity = null;
            return null;
        }
        return bot;
    }

    public static ServerLevel levelOf(MinecraftServer server, BotRecord r) {
        return server.getLevel(ResourceKey.create(Registries.DIMENSION, Identifier.parse(r.dimension)));
    }

    public static void tick(MinecraftServer server) {
        BotWorldData data = data(server);
        if (data.bots.isEmpty()) return;
        data.setDirty();
        int ticks = server.getTickCount();
        for (BotRecord r : data.bots.values()) {
            if (r.entity != null && r.entity.isRemoved()) r.entity = null;
            if (r.dead) {
                if ((r.settings.bool("respawn") || r.settings.bool("null") || r.settings.bool("pvpEnemy")) && --r.respawnTicks <= 0) respawn(server, r);
                continue;
            }
            if (ticks % 10 != 0) continue;
            String b = r.settings.behavior();
            ServerPlayer owner = server.getPlayerList().getPlayer(r.owner);
            boolean tethered = (b.equals("FOLLOW") || b.equals("COME")) && owner != null && owner.isAlive() && !owner.isSpectator()
                    && BotConfig.get().allowTeleport;
            if (tethered) {
                if (r.entity == null || r.entity.level() != owner.level()
                        || (r.entity.distanceToSqr(owner) > 40 * 40 && r.entity.brain.target() == null && !r.entity.brain.status().startsWith("Building"))) {
                    if (owner.onGround() || r.entity == null) bringToOwner(r, owner);
                }
            } else if (r.entity == null) {
                ServerLevel level = levelOf(server, r);
                if (level != null && level.isPositionEntityTicking(BlockPos.containing(r.x, r.y, r.z))) materialize(r, level, null);
            }
        }
        BotConfig cfg = BotConfig.get();
        if (cfg.autoSave && ticks % (cfg.autoSaveSeconds * 20) == 0) server.overworld().getDataStorage().scheduleSave();
        if (ticks % 200 == 0) {
            grudges.values().forEach(m -> m.values().removeIf(until -> until < ticks));
            grudges.values().removeIf(Map::isEmpty);
            safeHits.values().removeIf(l -> l.isEmpty() || l.getLast() + SAFE_WINDOW < ticks);
        }
    }

    public static void bringToOwner(BotRecord r) {
        if (r.entity == null) return;
        ServerPlayer owner = r.entity.level().getServer().getPlayerList().getPlayer(r.owner);
        if (owner != null) bringToOwner(r, owner);
    }

    public static boolean bringToOwner(BotRecord r, ServerPlayer owner) {
        if (r.dead) return false;
        ServerLevel level = owner.level();
        BlockPos at = spotNear(owner);
        BotEntity old = r.entity;
        if (old != null && old.level() == level && !old.isRemoved()) {
            old.stopRiding();
            old.teleportTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
            old.getNavigation().stop();
            return true;
        }
        if (old != null) {
            r.capture();
            r.entity = null;
            old.discard();
        }
        place(r, level, at);
        return materialize(r, level, at) != null;
    }

    /** Called before the server saves and shuts down, and when a bot entity leaves the world. */
    public static void onUnload(BotEntity bot) {
        BotRecord r = bot.record();
        if (r == null || r.entity != bot) return;
        r.capture();
        r.entity = null;
    }

    public static void onDeath(BotEntity bot) {
        BotRecord r = bot.record();
        if (r.entity != bot) return;
        r.deaths++;
        bot.brain.mind().onDeath();
        tell(r, r.settings.name() + " died");
        boolean isNull = r.settings.bool("null"), isPvp = r.settings.bool("pvpEnemy");
        var prefs = data(bot.level().getServer()).prefs(r.owner).tag;
        boolean permanent = isPvp ? prefs.getBooleanOr("pvpNoRespawn", true)
                : isNull ? prefs.getBooleanOr("nullNoRespawn", true) : prefs.getBooleanOr("noRespawn", false);
        if (permanent) {
            // No-respawn bots drop everything and are gone for good.
            if (isNull || isPvp) NullMode.scatter(bot, (ServerLevel) bot.level());
            else bot.dropEverything((ServerLevel) bot.level());
            r.entity = null;
            data(bot.level().getServer()).bots.remove(r.id);
            data(bot.level().getServer()).setDirty();
            return;
        }
        if (!r.settings.bool("keepItems") && !isNull && !isPvp) bot.dropEverything((ServerLevel) bot.level());
        bot.captureInto(r);
        for (String k : List.of("Health", "DeathTime", "HurtTime", "active_effects", "Fire", "fall_distance", "Motion", "sleeping_pos", "Air")) r.entityData.remove(k);
        r.dead = true;
        r.respawnTicks = BotConfig.get().respawnDelaySeconds * 20;
        r.entity = null;
        data(bot.level().getServer()).setDirty();
    }

    public static boolean respawn(MinecraftServer server, BotRecord r) {
        if (!r.dead) return false;
        ServerPlayer owner = server.getPlayerList().getPlayer(r.owner);
        ServerLevel level;
        BlockPos at;
        if (r.settings.bool("respawnAtOwner") || r.home == null) {
            if (owner == null || !owner.isAlive()) return false;
            level = owner.level();
            at = spotNear(owner);
        } else {
            level = levelOf(server, r);
            at = r.home;
            if (level == null || !level.isPositionEntityTicking(at)) return false;
        }
        place(r, level, at);
        r.dead = false;
        BotEntity bot = materialize(r, level, at);
        if (bot == null) {
            r.dead = true;
            return false;
        }
        bot.setHealth(bot.getMaxHealth());
        bot.clearFire();
        return true;
    }

    /** Removes the bot for good. Whatever it was carrying is dropped at the owner's feet. */
    public static void delete(ServerPlayer owner, BotRecord r) {
        BotEntity bot = r.entity;
        if (bot == null) {
            bot = BotManagerMod.BOT.create(owner.level(), EntitySpawnReason.COMMAND);
            if (bot != null) bot.restoreFrom(r);
        }
        if (bot != null) {
            for (ItemStack stack : bot.takeEverything()) owner.spawnAtLocation(owner.level(), stack);
            bot.discard();
        }
        r.entity = null;
        data(owner.level().getServer()).bots.remove(r.id);
        data(owner.level().getServer()).setDirty();
    }

    public static void setBehavior(BotRecord r, String behavior) {
        r.settings.tag.putString("behavior", behavior);
        if (r.entity != null) {
            r.entity.applySettings();
            r.entity.brain.onBehaviorChanged();
        }
    }

    public static boolean isFriendly(BotRecord r, Entity other) {
        if (other instanceof Player p) return p.getUUID().equals(r.owner) && !r.settings.bool("pvpEnemy");
        if (other instanceof OwnableEntity pet && pet.getOwnerReference() != null && r.owner.equals(pet.getOwnerReference().getUUID())) return true;
        if (other instanceof BotEntity b && b.record() != null) {
            BotRecord o = b.record();
            if (o.settings.bool("pvpEnemy") != r.settings.bool("pvpEnemy")) return false;
            BotWorldData data = data(b.level().getServer());
            BotTeam mine = data.teams.get(r.settings.str("team"));
            BotTeam theirs = data.teams.get(o.settings.str("team"));
            if (mine != null && mine == theirs) return !mine.friendlyFire;
            return o.owner.equals(r.owner);
        }
        return false;
    }

    /** Health of bot-hit victims just before the hit, so a killing blow can be counted as damage dealt. */
    private static final Map<LivingEntity, Float> healthBefore = new WeakHashMap<>();

    public static boolean allowDamage(LivingEntity victim, Entity attacker) {
        if (!victim.level().isClientSide() && (attacker instanceof BotEntity || victim instanceof BotEntity)) {
            healthBefore.put(victim, victim.getHealth());
        }
        if (attacker instanceof BotEntity bot && bot.record() != null && !victim.level().isClientSide()) {
            return !isFriendly(bot.record(), victim);
        }
        return true;
    }

    public static void onDamage(LivingEntity victim, Entity attacker, float amount) {
        if (victim.level().isClientSide()) return;
        if (attacker instanceof BotEntity bot && bot.record() != null) bot.record().damageDealt += amount;
        UUID key = null, owner = null;
        if (victim instanceof BotEntity bot && bot.record() != null) {
            bot.record().damageReceived += amount;
            key = bot.record().id;
            owner = bot.record().owner;
        } else if (victim instanceof ServerPlayer p) key = owner = p.getUUID();
        if (key == null || !(attacker instanceof LivingEntity) || attacker == victim) return;
        MinecraftServer server = victim.level().getServer();
        long now = server.getTickCount();
        if (attacker instanceof Player p && data(server).prefs(owner).is(p.getScoreboardName(), OwnerPrefs.SAFE)) {
            List<Long> hits = safeHits.computeIfAbsent(owner + ":" + p.getUUID(), k -> new ArrayList<>());
            hits.removeIf(t -> t + SAFE_WINDOW < now);
            hits.add(now);
            if (hits.size() < SAFE_HITS) return;
        }
        LinkedHashMap<UUID, Long> by = grudges.computeIfAbsent(key, k -> new LinkedHashMap<>());
        by.remove(attacker.getUUID());
        by.put(attacker.getUUID(), now + 600);
    }

    public static void onKillingBlow(LivingEntity victim, Entity attacker) {
        Float before = healthBefore.remove(victim);
        onDamage(victim, attacker, before == null ? 0 : before);
    }

    public static void onKill(Entity killer, LivingEntity victim) {
        if (killer instanceof BotEntity bot && bot.record() != null) {
            bot.record().kills++;
            bot.brain.mind().onKill(victim);
            if (!(victim instanceof BotEntity)) tell(bot.record(), bot.record().settings.name() + " killed " + victim.getName().getString());
        }
    }

    /** Sends a short note to the bot's owner, if kill messages are switched on. */
    public static void tell(BotRecord r, String text) {
        if (!BotConfig.get().killMessages || r.entity == null) return;
        ServerPlayer owner = r.entity.level().getServer().getPlayerList().getPlayer(r.owner);
        if (owner != null) owner.sendSystemMessage(net.minecraft.network.chat.Component.literal("[Bots] " + text));
    }

    /** Everyone who hurt this victim recently and is still alive, oldest first. */
    public static List<LivingEntity> attackersOf(UUID victim, ServerLevel level) {
        Map<UUID, Long> by = grudges.get(victim);
        if (by == null) return List.of();
        List<LivingEntity> out = new ArrayList<>();
        long now = level.getServer().getTickCount();
        by.forEach((id, until) -> {
            if (until >= now && level.getEntity(id) instanceof LivingEntity e && e.isAlive()) out.add(e);
        });
        return out;
    }

    public static LivingEntity attackerOf(UUID victim, ServerLevel level) {
        List<LivingEntity> all = attackersOf(victim, level);
        return all.isEmpty() ? null : all.getLast();
    }

    public static void forgetAttackers(BotRecord r) {
        grudges.remove(r.id);
        grudges.remove(r.owner);
    }
}
