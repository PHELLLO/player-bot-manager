package io.github.phelllo.botmanager.combat;

import io.github.phelllo.botmanager.entity.BotEntity;
import io.github.phelllo.botmanager.team.BotTeam;
import io.github.phelllo.botmanager.world.BotManager;
import io.github.phelllo.botmanager.world.BotRecord;
import io.github.phelllo.botmanager.world.BotWorldData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.phys.Vec3;

/** Decides whom a bot should fight, given its combat mode, anger switch, behavior and team. */
public final class BotTargeting {
    public static String combatMode(BotRecord r, BotWorldData data) {
        BotTeam team = data.teams.get(r.settings.str("team"));
        return team != null && !team.combat.isEmpty() ? team.combat : r.settings.str("combat");
    }

    public static boolean valid(BotEntity bot, LivingEntity e) {
        if (e == null || e == bot || !e.isAlive() || e.isRemoved() || e.level() != bot.level()) return false;
        if (BotManager.isFriendly(bot.record(), e)) return false;
        return bot.canAttack(e);
    }

    public static LivingEntity find(BotEntity bot, ServerLevel level) {
        BotRecord r = bot.record();
        BotWorldData data = BotWorldData.get(level.getServer());
        String mode = combatMode(r, data);
        double range = r.settings.num("range");
        ServerPlayer owner = level.getServer().getPlayerList().getPlayer(r.owner);
        if (owner == null && level.getPlayerByUUID(r.owner) instanceof ServerPlayer sp) owner = sp;
        if (owner != null && owner.level() != level) owner = null;
        boolean passive = mode.equals("PASSIVE");

        // PvP enemies hunt their owner; the owner's friendly bots hunt the enemies.
        if (r.settings.bool("pvpEnemy")) {
            if (owner != null && owner.isAlive() && owner.canBeSeenAsEnemy() && bot.distanceTo(owner) <= 96 && valid(bot, owner)) return owner;
            LivingEntity ally = nearestPvpBot(bot, data, true, 24);
            if (ally != null) return ally;
        } else if (!passive) {
            LivingEntity foe = nearestPvpBot(bot, data, false, range);
            if (foe != null) return foe;
        }

        // Players on the owner's hate list are attacked on sight, whatever the combat mode.
        var prefs = data.prefs(r.owner);
        java.util.List<LivingEntity> hated = new java.util.ArrayList<>();
        for (ServerPlayer p : level.players()) {
            if (prefs.is(p.getScoreboardName(), io.github.phelllo.botmanager.world.OwnerPrefs.HATE) && valid(bot, p)
                    && bot.distanceTo(p) <= range && bot.getSensing().hasLineOfSight(p)) hated.add(p);
        }
        if (!hated.isEmpty()) return spread(bot, data, hated);

        // Whoever hurt the owner. Covered by the Anger switch and by every non-passive mode.
        if (r.settings.bool("anger") || !passive) {
            double reach = Math.max(range * 2, 32);
            java.util.List<LivingEntity> threats = new java.util.ArrayList<>();
            for (LivingEntity a : BotManager.attackersOf(r.owner, level))
                if (valid(bot, a) && bot.distanceTo(a) <= reach) threats.add(a);
            if (!threats.isEmpty()) {
                // Once a fight has started, mobs that are still on their way count too.
                if (owner != null) for (Mob m : level.getEntitiesOfClass(Mob.class, owner.getBoundingBox().inflate(range),
                        m -> m.getTarget() != null && m.getTarget().getUUID().equals(r.owner) && valid(bot, m)))
                    if (!threats.contains(m)) threats.add(m);
                return spread(bot, data, threats);
            }
        }
        if (passive) return null;

        // Self defense.
        LivingEntity self = BotManager.attackerOf(r.id, level);
        if (valid(bot, self) && bot.distanceTo(self) <= range) return self;

        BotTeam team = data.teams.get(r.settings.str("team"));
        for (BotRecord other : data.bots.values()) {
            if (other == r || other.entity == null || other.dead || other.entity.level() != level) continue;
            boolean sameTeam = team != null && team.id.equals(other.settings.str("team"));
            boolean protect = mode.equals("BODYGUARD") && other.owner.equals(r.owner);
            if (protect || (sameTeam && team.cooperate)) {
                LivingEntity a = BotManager.attackerOf(other.id, level);
                if (valid(bot, a) && bot.distanceTo(a) <= range) return a;
            }
            if (sameTeam && team.cooperate) {
                LivingEntity t = other.entity.brain.target();
                if (valid(bot, t) && bot.distanceTo(t) <= range) return t;
            }
        }

        if (r.settings.behavior().equals("GUARD") && r.guard != null) {
            return nearestHostile(bot, level, Vec3.atCenterOf(r.guard), range);
        }
        if (mode.equals("AGGRESSIVE")) return nearestHostile(bot, level, bot.position(), range);
        if (mode.equals("BODYGUARD") && owner != null) {
            // Anything hostile that is hunting the owner, or has come close to them.
            java.util.List<LivingEntity> threats = new java.util.ArrayList<>();
            for (Mob m : level.getEntitiesOfClass(Mob.class, owner.getBoundingBox().inflate(range),
                    m -> m instanceof Enemy && valid(bot, m))) {
                if (m.getTarget() == owner || m.distanceTo(owner) <= 8) threats.add(m);
            }
            return threats.isEmpty() ? null : spread(bot, data, threats);
        }
        return null;
    }

    /** The nearest living bot on the other side of the PvP fight, or null. */
    private static LivingEntity nearestPvpBot(BotEntity bot, BotWorldData data, boolean seekFriends, double range) {
        BotRecord r = bot.record();
        LivingEntity best = null;
        double bestD = range;
        for (BotRecord o : data.bots.values()) {
            if (o == r || o.entity == null || o.dead || !o.owner.equals(r.owner)) continue;
            if (o.settings.bool("pvpEnemy") == r.settings.bool("pvpEnemy")) continue;
            if (!valid(bot, o.entity)) continue;
            double d = bot.distanceTo(o.entity);
            if (d < bestD) {
                bestD = d;
                best = o.entity;
            }
        }
        return best;
    }

    /** Picks the threat that the fewest of this owner's other bots are already fighting, so bots split up. */
    private static LivingEntity spread(BotEntity bot, BotWorldData data, java.util.List<LivingEntity> threats) {
        BotRecord r = bot.record();
        LivingEntity current = bot.brain.target(), best = null;
        int bestCount = Integer.MAX_VALUE;
        double bestScore = Double.MAX_VALUE;
        for (LivingEntity e : threats) {
            int count = 0;
            for (BotRecord o : data.bots.values())
                if (o != r && o.owner.equals(r.owner) && o.entity != null && !o.dead && o.entity.brain.target() == e) count++;
            double score = e == current ? -1 : bot.distanceTo(e);
            if (count < bestCount || (count == bestCount && score < bestScore)) {
                bestCount = count;
                bestScore = score;
                best = e;
            }
        }
        return best;
    }

    private static LivingEntity nearestHostile(BotEntity bot, ServerLevel level, Vec3 center, double range) {
        LivingEntity best = null;
        double bestDist = range * range;
        for (Mob m : level.getEntitiesOfClass(Mob.class, bot.getBoundingBox().inflate(range * 2),
                m -> m instanceof Enemy && valid(bot, m))) {
            double d = m.position().distanceToSqr(center);
            if (d <= bestDist) {
                bestDist = d;
                best = m;
            }
        }
        return best;
    }
}
