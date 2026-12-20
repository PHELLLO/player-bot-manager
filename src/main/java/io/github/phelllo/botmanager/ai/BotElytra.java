package io.github.phelllo.botmanager.ai;

import io.github.phelllo.botmanager.entity.BotEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.FireworkRocketEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

/**
 * The elytra and mace combo: rocket up on an elytra, glide over the target, stop gliding and
 * smash down with the mace. Only for bots whose "elytra" setting is on and that wear an elytra.
 */
final class BotElytra {
    private enum Phase { IDLE, CLIMB, GLIDE, DIVE }

    private static final double CLIMB_HEIGHT = 20;

    private final BotEntity bot;
    private Phase phase = Phase.IDLE;
    private int ticks, cooldown, rocketCooldown;
    /** For tests and the GUI: how many dives this bot has started. */
    int dives;
    double peakHeight;

    BotElytra(BotEntity bot) { this.bot = bot; }

    boolean active() { return phase != Phase.IDLE; }

    String label() {
        return switch (phase) {
            case CLIMB -> "Rocketing up";
            case GLIDE -> "Gliding over target";
            case DIVE -> "Mace dive";
            default -> "";
        };
    }

    private void abort(int cool) {
        if (bot.isFallFlying()) bot.glide(false);
        phase = Phase.IDLE;
        cooldown = cool;
        ticks = 0;
    }

    private int rockets() {
        int n = 0;
        for (int i = 0; i < BotEntity.INVENTORY_SIZE; i++) {
            ItemStack s = bot.inventory.getItem(i);
            if (s.is(Items.FIREWORK_ROCKET)) n += s.getCount();
        }
        return n;
    }

    private void fireRocket(ServerLevel level) {
        for (int i = 0; i < BotEntity.INVENTORY_SIZE; i++) {
            ItemStack s = bot.inventory.getItem(i);
            if (!s.is(Items.FIREWORK_ROCKET)) continue;
            ItemStack one = s.copyWithCount(1);
            s.shrink(1);
            level.addFreshEntity(new FireworkRocketEntity(level, one, bot));
            rocketCooldown = 16;
            return;
        }
    }

    private boolean skyClear(ServerLevel level) {
        BlockPos p = bot.blockPosition();
        for (int i = 2; i <= 24; i++) if (!level.getBlockState(p.above(i)).getCollisionShape(level, p.above(i)).isEmpty()) return false;
        return true;
    }

    /** Points the bot (and so its flight path) at {@code to}, or steeply upward toward it when {@code up}. */
    private void face(Vec3 to, boolean up) {
        Vec3 d = to.subtract(bot.position());
        double flat = Math.max(Math.sqrt(d.x * d.x + d.z * d.z), 0.1);
        Vec3 aim = up ? bot.position().add(d.x / flat * 6, 12, d.z / flat * 6) : to;
        float yaw = (float) (Math.toDegrees(Math.atan2(d.z, d.x)) - 90);
        bot.setYRot(yaw);
        bot.setYHeadRot(yaw);
        // The look control would otherwise level the pitch out every tick.
        bot.getLookControl().setLookAt(aim.x, aim.y, aim.z, 90f, 90f);
    }

    /** Returns true while the bot is flying; the caller should not steer it then. */
    boolean tick(ServerLevel level, LivingEntity target) {
        if (!bot.record().settings.bool("elytra") || !bot.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.CHEST).is(Items.ELYTRA)
                || bot.isInWater() || bot.isPassenger() || bot.viewers > 0) {
            if (phase != Phase.IDLE) abort(100);
            return false;
        }
        if (cooldown > 0) cooldown--;
        if (rocketCooldown > 0) rocketCooldown--;
        double d = bot.distanceTo(target);
        Vec3 over = new Vec3(target.getX(), target.getY(), target.getZ());

        switch (phase) {
            case IDLE -> {
                if (cooldown > 0 || d < 14 || d > 120 || !bot.onGround() || rockets() < 3 || !skyClear(level)) return false;
                phase = Phase.CLIMB;
                ticks = 0;
                peakHeight = 0;
                bot.getNavigation().stop();
                bot.getJumpControl().jump();
                return true;
            }
            case CLIMB -> {
                if (++ticks > 300) { abort(600); return false; }
                face(over, true);
                if (!bot.isFallFlying()) {
                    if (!bot.onGround()) bot.glide(true);
                    else bot.getJumpControl().jump();
                    return true;
                }
                if (rocketCooldown == 0 && bot.getDeltaMovement().y < 0.9) fireRocket(level);
                peakHeight = Math.max(peakHeight, bot.getY() - target.getY());
                if (bot.getY() >= target.getY() + CLIMB_HEIGHT || rockets() == 0) { phase = Phase.GLIDE; ticks = 0; }
                return true;
            }
            case GLIDE -> {
                if (++ticks > 260 || !bot.isFallFlying()) { abort(600); return false; }
                double flat = Math.hypot(target.getX() - bot.getX(), target.getZ() - bot.getZ());
                // Head for a point above the target, keeping height.
                face(new Vec3(target.getX(), Math.max(bot.getY() - 1, target.getY() + 12), target.getZ()), false);
                if (rocketCooldown == 0 && bot.getDeltaMovement().horizontalDistance() < 0.9 && rockets() > 0) fireRocket(level);
                if (flat < 6) { phase = Phase.DIVE; ticks = 0; dives++; bot.glide(false); bot.fallDistance = Math.max(bot.fallDistance, (float) (bot.getY() - target.getY())); }
                return true;
            }
            case DIVE -> {
                if (++ticks > 120 || bot.onGround()) { abort(300); return false; }
                Vec3 to = over.add(0, 0.5, 0).subtract(bot.position());
                Vec3 v = to.normalize().scale(1.1);
                bot.setDeltaMovement(new Vec3(v.x * 0.6, Math.min(v.y, -0.6), v.z * 0.6));
                bot.getLookControl().setLookAt(target, 60, 60);
                return false;
            }
        }
        return false;
    }
}
