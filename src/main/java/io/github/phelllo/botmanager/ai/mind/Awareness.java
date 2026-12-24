package io.github.phelllo.botmanager.ai.mind;

import io.github.phelllo.botmanager.combat.BotTargeting;
import io.github.phelllo.botmanager.entity.BotEntity;
import io.github.phelllo.botmanager.world.BotManager;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.List;

/** A cheap snapshot of the area around one bot. It is refreshed every few ticks, never every tick. */
public final class Awareness {
    public final List<LivingEntity> hostiles = new ArrayList<>();
    public final List<LivingEntity> interesting = new ArrayList<>();
    public LivingEntity nearest;
    public double nearestDist = 99;
    public float threat, ratio;
    public int allies;
    public boolean rangedThreat, creeperNear, ownerUnderAttack, night, nearEdge, inLiquid;
    public double ownerDist = -1;
    public float ownerHealth = 1;
    public long scannedAt = -1000;

    public static String typeOf(LivingEntity e) {
        return BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).getPath();
    }

    /** How dangerous one kind of mob is by itself: a creeper's blast, an archer's reach, a zombie's plain melee. */
    public static float baseThreat(String type, double dist) {
        return switch (type) {
            case "creeper" -> dist < 7 ? 3.2f : 1.2f;
            case "skeleton", "stray", "bogged", "pillager", "blaze", "ghast" -> 2f;
            case "wither_skeleton", "vindicator", "evoker", "ravager", "warden" -> 3f;
            case "witch" -> 1.8f;
            case "enderman" -> 2f;
            case "zombie", "husk", "drowned", "zombie_villager" -> 1.2f;
            case "spider", "cave_spider", "silverfish" -> 1f;
            default -> 1.5f;
        };
    }

    private boolean learn = true;

    public void scan(BotEntity bot, ServerLevel level, ServerPlayer owner, BotMemory mem, double range, boolean learn) {
        this.learn = learn;
        scannedAt = level.getServer().getTickCount();
        hostiles.clear();
        interesting.clear();
        nearest = null;
        nearestDist = 99;
        threat = 0;
        allies = 0;
        rangedThreat = creeperNear = false;
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, bot.getBoundingBox().inflate(range), x -> x != bot && x.isAlive())) {
            double d = bot.distanceTo(e);
            if (e instanceof BotEntity other && other.record() != null) {
                if (BotManager.isFriendly(bot.record(), other)) allies++;
                else if (BotTargeting.valid(bot, other)) addHostile(bot, e, d, mem, range);
                continue;
            }
            if (e instanceof Player p) {
                if (p == owner) allies++;
                else if (interesting.size() < 6 && d < 14) interesting.add(e);
                continue;
            }
            if (e instanceof Enemy && BotTargeting.valid(bot, e)) {
                addHostile(bot, e, d, mem, range);
            } else if (interesting.size() < 6 && d < 12) interesting.add(e);
        }
        float hpRatio = bot.getHealth() / bot.getMaxHealth();
        float power = bot.getHealth() + bot.getArmorValue() * 1.2f + (bot.getOffhandItem().is(Items.SHIELD) ? 3 : 0);
        ratio = threat / (Math.max(4f, power) / 8f * (1 + 0.35f * allies)) * (hpRatio < 0.5f ? 1.3f : 1f);
        night = !level.isBrightOutside();
        inLiquid = bot.isInWater() || bot.isInLava();
        ownerDist = owner != null && owner.level() == level ? bot.distanceTo(owner) : -1;
        ownerHealth = owner != null ? owner.getHealth() / owner.getMaxHealth() : 1;
        ownerUnderAttack = owner != null && owner.level() == level && (owner.getLastHurtByMob() != null && owner.tickCount - owner.getLastHurtByMobTimestamp() < 100);
        nearEdge = edgeAround(level, bot.blockPosition());
    }

    private void addHostile(BotEntity bot, LivingEntity e, double d, BotMemory mem, double range) {
        hostiles.add(e);
        String type = typeOf(e);
        float t = baseThreat(type, d) * (learn ? mem.threatFactor(type) : 1f) * (float) (0.4 + 0.6 * Math.max(0, 1 - d / range));
        t *= 0.5f + 0.5f * (e.getHealth() / Math.max(1f, e.getMaxHealth()));
        threat += t;
        if (d < nearestDist) {
            nearestDist = d;
            nearest = e;
        }
        if (type.equals("creeper") && d < 8) creeperNear = true;
        if (e.getMainHandItem().is(Items.BOW) || e.getMainHandItem().is(Items.CROSSBOW) || type.equals("blaze") || type.equals("ghast")) rangedThreat = true;
    }

    /** True when there is a drop of three blocks or more right next to the bot. */
    private static boolean edgeAround(ServerLevel level, BlockPos p) {
        for (Direction dir : Direction.Plane.HORIZONTAL) {
            BlockPos side = p.relative(dir);
            boolean solid = false;
            for (int k = 0; k <= 3; k++) {
                BlockPos q = side.below(k);
                if (!level.getBlockState(q).getCollisionShape(level, q).isEmpty() || !level.getFluidState(q).isEmpty()) {
                    solid = true;
                    break;
                }
            }
            if (!solid) return true;
        }
        return false;
    }
}
