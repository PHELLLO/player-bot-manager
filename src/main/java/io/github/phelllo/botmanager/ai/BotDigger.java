package io.github.phelllo.botmanager.ai;

import io.github.phelllo.botmanager.entity.BotEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/**
 * Tunnels toward a target that can't be walked to (underground, behind rock). Only for bots whose
 * "dig" setting is on (PvP enemies); it never breaks containers, never digs into liquid, and keeps what it mines.
 */
final class BotDigger {
    private final BotEntity bot;
    private BlockPos digging;
    private int progress, needed, recheck;
    private boolean active;

    BotDigger(BotEntity bot) { this.bot = bot; }

    boolean active() { return active; }

    private void stop() {
        digging = null;
        progress = 0;
        active = false;
    }

    private static boolean open(ServerLevel level, BlockPos p) {
        return level.getBlockState(p).getCollisionShape(level, p).isEmpty() && level.getFluidState(p).isEmpty();
    }

    private static boolean breakable(ServerLevel level, BlockPos p) {
        BlockState s = level.getBlockState(p);
        if (s.isAir() || s.getBlock() instanceof EntityBlock || !level.getFluidState(p).isEmpty()) return false;
        if (s.getDestroySpeed(level, p) < 0) return false;
        // Never open a wall into lava or water.
        for (Direction d : Direction.values()) {
            if (!level.getFluidState(p.relative(d)).isEmpty() && level.getFluidState(p.relative(d)).getType() != Fluids.EMPTY) return false;
        }
        return true;
    }

    /** Returns true while the bot is digging or stepping into its tunnel; the caller should not steer then. */
    boolean tick(ServerLevel level, LivingEntity dest) { return tick(level, dest, false); }

    /** {@code force} is used by "Bot stuck help": dig even if the dig setting is off, and even if a walking path exists. */
    boolean tick(ServerLevel level, LivingEntity dest, boolean force) {
        if ((!force && !bot.record().settings.bool("dig")) || bot.isPassenger() || bot.isInWater() || bot.viewers > 0) {
            stop();
            return false;
        }
        if (digging != null) return digTick(level);

        double dx = dest.getX() - bot.getX(), dz = dest.getZ() - bot.getZ(), dy = dest.getY() - bot.getY();
        double flat = Math.sqrt(dx * dx + dz * dz);
        if (flat + Math.abs(dy) < 3.2 || !bot.onGround()) {
            active = false;
            return false;
        }
        if (--recheck > 0) return active;
        recheck = 10;
        Path path = bot.getNavigation().createPath(dest, 0);
        if (!force && path != null && path.canReach()) {
            active = false;
            return false;
        }
        active = true;
        bot.getNavigation().stop();
        bot.setSprinting(false);
        bot.getLookControl().setLookAt(dest, 30, 30);
        BlockPos feet = bot.blockPosition();

        if (dy < -2 && flat < 3.5) {
            // Straight down.
            BlockPos below = feet.below();
            if (breakable(level, below)) return begin(level, below);
        }
        if (dy > 2 && flat < 3.5 && !open(level, feet.above(2)) && breakable(level, feet.above(2))) return begin(level, feet.above(2));

        Direction dir = Math.abs(dx) > Math.abs(dz) ? (dx > 0 ? Direction.EAST : Direction.WEST) : (dz > 0 ? Direction.SOUTH : Direction.NORTH);
        BlockPos next = feet.relative(dir);
        if (!open(level, next)) return breakable(level, next) ? begin(level, next) : giveUp();
        if (!open(level, next.above())) return breakable(level, next.above()) ? begin(level, next.above()) : giveUp();
        // The tunnel is open: step into it, going down a step when the target is far below.
        if (dy < -2 && !open(level, next.below()) && breakable(level, next.below())) return begin(level, next.below());
        bot.getMoveControl().setWantedPosition(next.getX() + 0.5, next.getY(), next.getZ() + 0.5, 0.9);
        return true;
    }

    private boolean giveUp() {
        active = false;
        recheck = 40;
        return false;
    }

    private boolean begin(ServerLevel level, BlockPos p) {
        digging = p;
        progress = 0;
        ItemStack held = bot.getMainHandItem();
        BlockState state = level.getBlockState(p);
        float best = held.getDestroySpeed(state);
        int slot = -1;
        for (int i = 0; i < BotEntity.INVENTORY_SIZE; i++) {
            ItemStack s = bot.inventory.getItem(i);
            if (s.isEmpty()) continue;
            float v = s.getDestroySpeed(state);
            if (v > best + 0.01f) {
                best = v;
                slot = i;
            }
        }
        if (slot >= 0) {
            ItemStack next = bot.inventory.getItem(slot);
            bot.inventory.setItem(slot, held);
            bot.setItemSlot(EquipmentSlot.MAINHAND, next);
        }
        needed = Math.clamp((int) (state.getDestroySpeed(level, p) * 1.5f / Math.max(1f, best) * 20f) + 4, 4, 160);
        return true;
    }

    private boolean digTick(ServerLevel level) {
        BlockState state = level.getBlockState(digging);
        if (state.isAir() || !breakable(level, digging) || bot.position().distanceTo(Vec3.atCenterOf(digging)) > 5) {
            digging = null;
            progress = 0;
            return true;
        }
        bot.getNavigation().stop();
        bot.getLookControl().setLookAt(digging.getX() + 0.5, digging.getY() + 0.5, digging.getZ() + 0.5);
        if (progress % 5 == 0) bot.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
        if (++progress < needed) return true;
        ItemStack tool = bot.getMainHandItem();
        List<ItemStack> drops = Block.getDrops(state, level, digging, null, bot, tool);
        level.levelEvent(2001, digging, Block.getId(state));
        level.removeBlock(digging, false);
        if (!tool.isEmpty() && tool.isDamageableItem()) tool.hurtAndBreak(1, bot, EquipmentSlot.MAINHAND);
        for (ItemStack drop : drops) {
            ItemStack rest = bot.inventory.addItem(drop);
            if (!rest.isEmpty()) bot.spawnAtLocation(level, rest);
        }
        digging = null;
        progress = 0;
        recheck = 0;
        return true;
    }
}
