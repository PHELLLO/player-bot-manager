package io.github.phelllo.botmanager.ai;

import io.github.phelllo.botmanager.entity.BotEntity;
import io.github.phelllo.botmanager.world.BotRecord;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Jobs a bot does on its own while idle: chop trees, mine ores and stone, harvest and replant crops.
 * It works inside a radius around the spot where the job was chosen and keeps what it collects.
 */
public final class BotJobs {
    public static final Set<String> JOBS = Set.of("NONE", "WOOD", "MINE", "FARM");

    private final BotEntity bot;
    private BlockPos target;
    private int progress, needed, stuck, cooldown;
    private final Set<BlockPos> skip = new HashSet<>();
    private String status = "";

    public BotJobs(BotEntity bot) {
        this.bot = bot;
    }

    public String status() { return status; }

    private void reset() {
        target = null;
        progress = 0;
        stuck = 0;
    }

    /** Returns true while the bot is busy with its job. */
    public boolean tick(ServerLevel level, BotRecord r, String behavior) {
        String job = r.settings.str("job");
        if (job.isEmpty() || job.equals("NONE") || !behavior.equals("IDLE")) {
            if (target != null) reset();
            return false;
        }
        var tag = r.settings.tag;
        BlockPos center = new BlockPos(tag.getIntOr("jobX", bot.getBlockX()), tag.getIntOr("jobY", bot.getBlockY()), tag.getIntOr("jobZ", bot.getBlockZ()));
        int radius = (int) Math.clamp(tag.getDoubleOr("jobRadius", 10), 3, 24);
        if (target != null && !valid(level, job, target)) reset();
        if (target == null) {
            if (--cooldown > 0) return false;
            cooldown = 20;
            target = find(level, job, center, radius);
            if (target == null) {
                status = "Job: nothing to " + verb(job) + " nearby";
                return false;
            }
            progress = 0;
            stuck = 0;
        }
        Vec3 c = Vec3.atCenterOf(target);
        if (bot.getEyePosition().distanceTo(c) > 3.8) {
            status = "Job: walking to " + verb(job) + " (" + target.getX() + " " + target.getY() + " " + target.getZ() + ")";
            if (bot.tickCount % 10 == 0) bot.getNavigation().moveTo(c.x, c.y, c.z, 1.0);
            if (++stuck > 300) {
                skip.add(target);
                reset();
            }
            return true;
        }
        bot.getNavigation().stop();
        bot.getLookControl().setLookAt(c.x, c.y, c.z);
        BlockState state = level.getBlockState(target);
        if (progress == 0) {
            pickTool(state);
            ItemStack tool = bot.getMainHandItem();
            float hardness = state.getDestroySpeed(level, target);
            if (state.requiresCorrectToolForDrops() && !tool.isCorrectToolForDrops(state) && hardness >= 0) {
                // A Creative owner gets their bot a free pickaxe, like presets and duplicates do.
                var op = level.getPlayerByUUID(bot.record().owner);
                if (op instanceof net.minecraft.server.level.ServerPlayer sp && io.github.phelllo.botmanager.preset.PresetManager.mayCopyItems(sp)) {
                    bot.inventory.addItem(new ItemStack(Items.DIAMOND_PICKAXE));
                    pickTool(state);
                    tool = bot.getMainHandItem();
                }
            }
            if (hardness < 0 || (state.requiresCorrectToolForDrops() && !tool.isCorrectToolForDrops(state))) {
                status = "Job: needs a better tool";
                skip.add(target);
                reset();
                return true;
            }
            float speed = Math.max(1f, tool.getDestroySpeed(state));
            needed = Math.clamp((int) (hardness * 1.5f / speed * 20f) + 4, 6, 200);
        }
        status = "Job: " + verb(job) + "ing";
        if (progress % 6 == 0) bot.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
        if (++progress >= needed) finish(level, job, state);
        return true;
    }

    private static String verb(String job) {
        return switch (job) {
            case "WOOD" -> "chop";
            case "MINE" -> "mine";
            default -> "harvest";
        };
    }

    private boolean valid(ServerLevel level, String job, BlockPos pos) {
        BlockState s = level.getBlockState(pos);
        return switch (job) {
            case "WOOD" -> s.is(BlockTags.LOGS);
            case "MINE" -> isOre(s) || s.is(BlockTags.BASE_STONE_OVERWORLD);
            case "FARM" -> s.getBlock() instanceof CropBlock crop && crop.isMaxAge(s);
            default -> false;
        };
    }

    private static boolean isOre(BlockState s) {
        Block b = s.getBlock();
        return b == Blocks.COAL_ORE || b == Blocks.DEEPSLATE_COAL_ORE || b == Blocks.IRON_ORE || b == Blocks.DEEPSLATE_IRON_ORE
                || b == Blocks.COPPER_ORE || b == Blocks.DEEPSLATE_COPPER_ORE || b == Blocks.GOLD_ORE || b == Blocks.DEEPSLATE_GOLD_ORE || b == Blocks.REDSTONE_ORE || b == Blocks.DEEPSLATE_REDSTONE_ORE
                || b == Blocks.LAPIS_ORE || b == Blocks.DEEPSLATE_LAPIS_ORE || b == Blocks.DIAMOND_ORE || b == Blocks.DEEPSLATE_DIAMOND_ORE
                || b == Blocks.EMERALD_ORE || b == Blocks.DEEPSLATE_EMERALD_ORE;
    }

    private static boolean exposed(ServerLevel level, BlockPos pos) {
        for (Direction d : Direction.values()) {
            BlockPos n = pos.relative(d);
            if (level.getBlockState(n).getCollisionShape(level, n).isEmpty()) return true;
        }
        return false;
    }

    private BlockPos find(ServerLevel level, String job, BlockPos center, int radius) {
        BlockPos best = null;
        double bestScore = Double.MAX_VALUE;
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                for (int dy = -4; dy <= 6; dy++) {
                    p.set(center.getX() + dx, center.getY() + dy, center.getZ() + dz);
                    if (skip.contains(p) || !valid(level, job, p)) continue;
                    if (!job.equals("FARM") && !exposed(level, p)) continue;
                    double score = p.distToCenterSqr(bot.position());
                    if (job.equals("MINE") && isOre(level.getBlockState(p))) score -= 10000;
                    if (score < bestScore) {
                        bestScore = score;
                        best = p.immutable();
                    }
                }
            }
        }
        return best;
    }

    /** Puts the quickest tool for this block into the main hand. */
    private void pickTool(BlockState state) {
        ItemStack held = bot.getMainHandItem();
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
    }

    private void finish(ServerLevel level, String job, BlockState state) {
        ItemStack tool = bot.getMainHandItem();
        List<ItemStack> drops = Block.getDrops(state, level, target, level.getBlockEntity(target), bot, tool);
        level.levelEvent(2001, target, Block.getId(state));
        level.removeBlock(target, false);
        if (!tool.isEmpty() && tool.isDamageableItem()) tool.hurtAndBreak(1, bot, EquipmentSlot.MAINHAND);
        for (ItemStack drop : drops) {
            ItemStack rest = bot.inventory.addItem(drop);
            if (!rest.isEmpty()) bot.spawnAtLocation(level, rest);
        }
        if (job.equals("FARM")) {
            // Replant with one of the seeds it just collected (or already carried).
            var seed = state.getBlock().asItem();
            if (!bot.inventory.removeItemType(seed, 1).isEmpty()) level.setBlock(target, state.getBlock().defaultBlockState(), 3);
        }
        reset();
        cooldown = 0;
    }
}
