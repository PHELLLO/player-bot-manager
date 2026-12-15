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
        if (owner != null && owner.level() != level) owner = null;
        boolean passive = mode.equals("PASSIVE");

        // Whoever hurt the owner. Covered by the Anger switch and by every non-passive mode.
        if (r.settings.bool("anger") || !passive) {
            LivingEntity attacker = BotManager.attackerOf(r.owner, level);
            if (valid(bot, attacker) && bot.distanceTo(attacker) <= Math.max(range * 2, 32)) return attacker;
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
            LivingEntity best = null;
            double bestDist = Double.MAX_VALUE;
            for (Mob m : level.getEntitiesOfClass(Mob.class, owner.getBoundingBox().inflate(range),
                    m -> m instanceof Enemy && valid(bot, m))) {
                double d = m.distanceTo(owner);
                if ((m.getTarget() == owner || d <= 8) && d < bestDist) {
                    bestDist = d;
                    best = m;
                }
            }
            return best;
        }
        return null;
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
