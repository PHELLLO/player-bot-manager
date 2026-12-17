package io.github.phelllo.botmanager.ai;

import io.github.phelllo.botmanager.entity.BotEntity;
import io.github.phelllo.botmanager.inventory.BotGear;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;

/** Bridges over gaps and pillars up with blocks from the bot's inventory when walking can't reach the destination. */
final class BotBuilder {
    private static final String[] TOO_VALUABLE = {"diamond", "gold", "iron", "emerald", "netherite", "tnt", "ancient", "lapis", "redstone", "_ore", "raw_"};

    private final BotEntity bot;
    private boolean building;
    private int recheck;
    private int cooldown;
    private BlockPos pillar;
    private int pillarTicks;

    BotBuilder(BotEntity bot) { this.bot = bot; }

    private void stop() {
        building = false;
        pillar = null;
    }

    private int findBlock() {
        for (int i = 0; i < BotEntity.INVENTORY_SIZE; i++) if (usable(bot.inventory.getItem(i))) return i;
        return -1;
    }

    private boolean usable(ItemStack s) {
        if (s.isEmpty() || !(s.getItem() instanceof BlockItem item)) return false;
        BlockState state = item.getBlock().defaultBlockState();
        if (item.getBlock() instanceof FallingBlock || item.getBlock() instanceof EntityBlock) return false;
        if (!state.isCollisionShapeFullBlock(bot.level(), BlockPos.ZERO)) return false;
        String path = BotGear.path(s);
        for (String v : TOO_VALUABLE) if (path.contains(v)) return false;
        return true;
    }

    private static boolean open(ServerLevel level, BlockPos p) {
        return level.getBlockState(p).getCollisionShape(level, p).isEmpty() && level.getFluidState(p).isEmpty();
    }

    private boolean place(ServerLevel level, BlockPos p) {
        int slot = findBlock();
        if (slot < 0 || !level.getBlockState(p).canBeReplaced() || !level.isInWorldBounds(p)) return false;
        ItemStack stack = bot.inventory.getItem(slot);
        BlockState state = ((BlockItem) stack.getItem()).getBlock().defaultBlockState();
        if (!level.setBlockAndUpdate(p, state)) return false;
        stack.shrink(1);
        bot.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
        level.playSound(null, p, SoundEvents.STONE_PLACE, SoundSource.BLOCKS, 0.8f, 1f);
        cooldown = 4;
        return true;
    }

    /** Returns true while the bot is building its way to {@code dest}; the caller should not steer it then. */
    boolean tick(ServerLevel level, LivingEntity dest, double closeEnough) {
        if (cooldown > 0) cooldown--;
        if (!bot.record().settings.bool("build") || bot.isPassenger() || bot.isInWater() || bot.viewers > 0) {
            stop();
            return false;
        }
        if (pillar != null) return pillarTick(level);

        double dx = dest.getX() - bot.getX(), dz = dest.getZ() - bot.getZ(), dy = dest.getY() - bot.getY();
        double flat = Math.sqrt(dx * dx + dz * dz);
        if (flat <= closeEnough && Math.abs(dy) < 1.6) {
            stop();
            return false;
        }
        if (--recheck <= 0) {
            recheck = 12;
            if (bot.onGround()) {
                if (findBlock() < 0) building = false;
                else {
                    Path path = bot.getNavigation().createPath(dest, 0);
                    if (path != null && path.canReach()) building = false;
                    else {
                        // If walking still gets us clearly closer, walk first and build from there.
                        BlockPos end = path == null || path.getEndNode() == null ? null : path.getEndNode().asBlockPos();
                        double now = bot.position().distanceTo(dest.position());
                        building = end == null || Vec3.atBottomCenterOf(end).distanceTo(dest.position()) > now - 1.5;
                    }
                }
            }
        }
        if (!building) return false;

        bot.getNavigation().stop();
        bot.setSprinting(false);
        bot.getLookControl().setLookAt(dest, 30, 30);
        if (!bot.onGround()) return true;

        BlockPos feet = BlockPos.containing(bot.getX(), bot.getY() + 0.01, bot.getZ());
        if (flat > 1.3) {
            Direction dir = Math.abs(dx) > Math.abs(dz) ? (dx > 0 ? Direction.EAST : Direction.WEST) : (dz > 0 ? Direction.SOUTH : Direction.NORTH);
            BlockPos next = feet.relative(dir);
            if (open(level, next) && open(level, next.above())) {
                if (open(level, next.below()) && open(level, next.below(2)) && open(level, next.below(3))) {
                    if (cooldown > 0 || !place(level, next.below())) return true;
                }
                bot.getMoveControl().setWantedPosition(next.getX() + 0.5, next.getY(), next.getZ() + 0.5, 0.75);
                return true;
            }
            if (open(level, next.above()) && open(level, next.above(2)) && open(level, feet.above(2))) {
                bot.getJumpControl().jump();
                bot.getMoveControl().setWantedPosition(next.getX() + 0.5, next.getY() + 1, next.getZ() + 0.5, 0.9);
                return true;
            }
        }
        if (dy >= 1.2 && open(level, feet.above(2)) && findBlock() >= 0) {
            pillar = feet;
            pillarTicks = 0;
            return true;
        }
        stop();
        recheck = 40;
        return false;
    }

    private boolean pillarTick(ServerLevel level) {
        bot.getNavigation().stop();
        if (++pillarTicks > 30) {
            pillar = null;
            return true;
        }
        double cx = pillar.getX() + 0.5, cz = pillar.getZ() + 0.5;
        bot.getMoveControl().setWantedPosition(cx, bot.getY(), cz, 0.5);
        if (bot.onGround() && bot.getY() < pillar.getY() + 0.5) bot.getJumpControl().jump();
        if (bot.getY() >= pillar.getY() + 1.0) {
            place(level, pillar);
            pillar = null;
        }
        return true;
    }
}
