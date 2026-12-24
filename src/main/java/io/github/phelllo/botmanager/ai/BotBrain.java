package io.github.phelllo.botmanager.ai;

import io.github.phelllo.botmanager.combat.BotCombat;
import io.github.phelllo.botmanager.combat.BotTargeting;
import io.github.phelllo.botmanager.config.BotConfig;
import io.github.phelllo.botmanager.entity.BotEntity;
import io.github.phelllo.botmanager.inventory.BotGear;
import io.github.phelllo.botmanager.world.BotManager;
import io.github.phelllo.botmanager.world.BotRecord;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.Saddleable;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.throwableitemprojectile.ThrownSplashPotion;
import net.minecraft.world.entity.projectile.throwableitemprojectile.ThrownEnderpearl;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.world.phys.Vec3;

/** Per-bot behavior: movement modes, stuck handling, hazards, food, healing, sleeping, mounting. */
public final class BotBrain {
    private final BotEntity bot;
    private final BotCombat combat;
    private final BotBuilder builder;
    private int pearlCooldown;
    private LivingEntity target;
    private LivingEntity ordered;
    private ItemEntity drop;
    private int patrolIndex;
    private int eatTicks;
    private boolean eating;
    private ItemStack stashedOffhand = ItemStack.EMPTY;
    private int healCooldown;
    private int stuckTicks, stuckCount;
    private Vec3 lastPos = Vec3.ZERO;
    private int repath;
    private boolean configured;
    private Mob mountTarget;
    private int mountTicks;
    public int hunger = 20;
    private String status = "Idle";
    private final BotJobs jobs;
    private final BotDigger digger;
    private final BotElytra elytra;
    private final io.github.phelllo.botmanager.ai.mind.Mind mind;

    public io.github.phelllo.botmanager.ai.mind.Mind mind() { return mind; }

    public BotBrain(BotEntity bot) {
        this.bot = bot;
        this.combat = new BotCombat(bot);
        this.builder = new BotBuilder(bot);
        this.jobs = new BotJobs(bot);
        this.digger = new BotDigger(bot);
        this.elytra = new BotElytra(bot);
        this.mind = new io.github.phelllo.botmanager.ai.mind.Mind(bot);
    }

    public LivingEntity target() { return target; }
    public String status() { return status; }
    public boolean eating() { return eating; }

    /** Puts a half-eaten meal back in the inventory and the real off-hand item back in the hand. */
    public void cancelEating() {
        eatTicks = 0;
        if (!eating) return;
        eating = false;
        bot.stopUsingItem();
        ItemStack food = bot.getItemBySlot(EquipmentSlot.OFFHAND);
        bot.setItemSlot(EquipmentSlot.OFFHAND, stashedOffhand);
        stashedOffhand = ItemStack.EMPTY;
        if (!food.isEmpty()) {
            ItemStack overflow = bot.inventory.addItem(food);
            if (!overflow.isEmpty()) bot.spawnAtLocation((ServerLevel) bot.level(), overflow);
        }
    }

    public void orderAttack(LivingEntity victim) {
        ordered = victim;
        target = victim;
    }

    public void stopAttacking() {
        ordered = null;
        target = null;
        combat.reset();
        BotManager.forgetAttackers(bot.record());
    }

    public void orderMount(Mob mount) {
        mountTarget = mount;
        mountTicks = 200;
    }

    public void onBehaviorChanged() {
        stuckCount = 0;
        repath = 0;
        mind.resetExplore();
        bot.getNavigation().stop();
        if (bot.isSleeping()) bot.stopSleeping();
    }

    public void tick(ServerLevel level) {
        BotRecord r = bot.record();
        BotConfig cfg = BotConfig.get();
        if (!configured) {
            configured = true;
            for (PathType t : new PathType[]{PathType.LAVA, PathType.FIRE, PathType.DAMAGING, PathType.POWDER_SNOW}) bot.setPathfindingMalus(t, -1);
            bot.setPathfindingMalus(PathType.FIRE_IN_NEIGHBOR, 16);
            bot.setPathfindingMalus(PathType.DAMAGING_IN_NEIGHBOR, 16);
            bot.getNavigation().setCanFloat(true);
            if (bot.getNavigation() instanceof net.minecraft.world.entity.ai.navigation.GroundPathNavigation g) g.setCanOpenDoors(true);
        }
        r.aliveTicks++;
        if (pearlCooldown > 0) pearlCooldown--;
        if (bot.getHealth() < bot.getMaxHealth() * 0.5f) holdTotem();
        if (target == null && !eating && bot.isUsingItem() && bot.getUseItem().is(Items.SHIELD)) bot.stopUsingItem();
        if (bot.tickCount % 600 == 0 && hunger > 0) hunger--;
        if (bot.tickCount % 80 == 0 && hunger >= 14 && bot.getHealth() < bot.getMaxHealth()) bot.heal(1);
        if (r.settings.bool("particles") && bot.tickCount % 8 == 0)
            level.sendParticles(ParticleTypes.WITCH, bot.getX(), bot.getY() + 1, bot.getZ(), 2, 0.3, 0.6, 0.3, 0);

        String behavior = r.settings.behavior();
        if (bot.isSleeping()) {
            status = "Sleeping";
            if (level.isBrightOutside() || !r.settings.bool("sleep") || target != null || bot.hurtTime > 0) bot.stopSleeping();
            else {
                if (bot.tickCount % cfg.aiInterval == 0) acquire(level, cfg);
                return;
            }
        }

        if (bot.tickCount % cfg.aiInterval == 0) acquire(level, cfg);
        if (target != null && !BotTargeting.valid(bot, target)) {
            target = null;
            ordered = null;
            combat.reset();
            bot.getNavigation().stop();
        }

        ServerPlayer ownerNow = owner(level);
        mind.tick(level, ownerNow, target, behavior);
        if (target != null && !ordered_ok(ownerNow, behavior)) {
            mind.ignore(target, 120);
            target = null;
            combat.reset();
            bot.getNavigation().stop();
        }

        if (cfg.aiFood) food(level);
        else cancelEating();
        crouchLikeOwner(level, r);
        if (r.settings.bool("medic") && bot.tickCount % 10 == 0) medic(level);
        if (healCooldown > 0) healCooldown--;

        if (!cfg.aiMovement) {
            status = "AI paused";
            bot.getNavigation().stop();
            if (target != null && !eating && !behavior.equals("SIT")) combat.tick(level, target);
            return;
        }

        escapeHazards(level);

        if (behavior.equals("SIT")) {
            status = "Sitting";
            bot.getNavigation().stop();
            combat.reset();
            return;
        }

        if (mountTarget != null) {
            if (!mountTarget.isAlive() || --mountTicks <= 0 || bot.isPassenger()) mountTarget = null;
            else if (bot.distanceTo(mountTarget) < 2.5) {
                bot.startRiding(mountTarget, true, true);
                mountTarget = null;
            } else {
                status = "Going to mount";
                go(mountTarget.position(), 1.2);
                return;
            }
        }

        if (target != null) {
            fight(level, r, behavior);
            return;
        }

        if (cfg.aiPickup && bot.viewers == 0 && !eating && pickup(level, behavior)) return;
        if (!eating && bot.viewers == 0 && jobs.tick(level, r, behavior)) {
            status = jobs.status();
            return;
        }

        switch (behavior) {
            case "FOLLOW", "COME" -> {
                ServerPlayer owner = owner(level);
                if (owner == null) {
                    status = "Waiting for owner";
                    halt();
                } else {
                    // Far from the owner and not getting any closer for a few seconds also counts as stuck.
                    if (stuckHelpOn() && !stuckMode && bot.tickCount % 20 == 0) {
                        double dist = bot.distanceTo(owner);
                        if (dist <= r.settings.num("followDist") + 1.2) {
                            farStill = 0;
                            bestDist = dist;
                        } else if (dist < bestDist - 1.0) {
                            bestDist = dist;
                            farStill = 0;
                        } else farStill++;
                        if (farStill >= 4) {
                            stuckMode = true;
                            stuckSince = bot.tickCount;
                            farStill = 0;
                            bestDist = 1e9;
                            stuckKit(level);
                        }
                    }
                    if (stuckMode && (bot.distanceTo(owner) <= r.settings.num("followDist") + 2 || bot.tickCount - stuckSince > 1200)) stuckMode = false;
                    if ((r.settings.bool("reach") || stuckMode) && !eating && reach(level, owner)) break;
                    // Over a gap or up to a ledge: build the way there. Not while the owner is in the air.
                    if (owner.onGround() && builder.tick(level, owner, behavior.equals("COME") ? 2.5 : r.settings.num("followDist"))) {
                        status = "Building to you";
                        stuckTicks = 0;
                        stuckCount = 0;
                        break;
                    }
                    String formation = BotManager.data(level.getServer()).prefs(r.owner).formation();
                    if (behavior.equals("FOLLOW") && !formation.equals("NONE")) {
                        keepFormation(level, owner, formation);
                        break;
                    }
                    double keep = behavior.equals("COME") ? 2.5 : mind.keepJitter(r.settings.num("followDist"));
                    double d = bot.distanceTo(owner);
                    if (mind.natural().equals("OFF")) bot.getLookControl().setLookAt(owner, 10, 40);
                    if (d > keep && d < keep + 6 && mind.waitingToReact(owner)) {
                        status = "Noticing you move";
                        halt();
                        mind.natural(owner, false);
                        break;
                    }
                    mind.natural(owner, !bot.getNavigation().isDone());
                    boolean walking = !bot.getNavigation().isDone();
                    // Like a player: start walking when the owner is a little away, stop when close, and only run when far or when the owner runs.
                    if (d > keep + (walking ? 0 : 0.8)) {
                        boolean sprint = bot.isSprinting() ? (d > keep + 2 || (owner.isSprinting() && d > keep + 1)) : (d > keep + 5 || (owner.isSprinting() && d > keep + 2));
                        bot.setSprinting(sprint);
                        double walk = Math.clamp(r.settings.tag.getDoubleOr("walkSpeed", 70) / 100.0, 0.3, 1.0);
                        double pace = sprint ? 1.2 : (d > keep + 4 ? Math.min(1.0, walk + 0.15) : walk);
                        status = behavior.equals("COME") ? "Coming" : "Following";
                        go(owner.position(), pace);
                    } else {
                        halt();
                        status = "Following";
                        if (behavior.equals("COME")) BotManager.setBehavior(r, "IDLE");
                    }
                }
            }
            case "PATROL" -> {
                if (r.patrol.isEmpty()) {
                    status = "No patrol points";
                    halt();
                } else {
                    patrolIndex %= r.patrol.size();
                    Vec3 p = Vec3.atBottomCenterOf(r.patrol.get(patrolIndex));
                    status = "Patrolling " + (patrolIndex + 1) + "/" + r.patrol.size();
                    if (bot.position().distanceToSqr(p) < 2.6) {
                        patrolIndex = (patrolIndex + 1) % r.patrol.size();
                        repath = 0;
                    } else go(p, 1.0);
                }
            }
            case "GUARD" -> {
                status = "Guarding";
                if (r.guard != null && bot.position().distanceToSqr(Vec3.atBottomCenterOf(r.guard)) > 4) go(Vec3.atBottomCenterOf(r.guard), 1.1);
                else {
                    halt();
                    mind.natural(owner(level), false);
                }
                trySleep(level);
            }
            case "STAY" -> {
                status = "Staying";
                halt();
                mind.natural(owner(level), false);
                trySleep(level);
            }
            default -> {
                Vec3 spot = mind.exploreGoal(level, behavior);
                if (spot != null) {
                    status = "Exploring";
                    bot.setSprinting(false);
                    go(spot, 0.75);
                } else {
                    status = mind.natural().equals("LIVELY") ? "Looking around" : "Idle";
                    halt();
                    mind.natural(owner(level), false);
                    trySleep(level);
                }
            }
        }
    }

    /** Puts a totem of undying from the inventory into the off hand. */
    public void holdTotem() {
        if (eating || bot.viewers > 0 || bot.getOffhandItem().is(Items.TOTEM_OF_UNDYING)) return;
        for (int i = 0; i < BotEntity.INVENTORY_SIZE; i++) {
            if (!bot.inventory.getItem(i).is(Items.TOTEM_OF_UNDYING)) continue;
            ItemStack totem = bot.inventory.getItem(i);
            bot.stopUsingItem();
            ItemStack old = bot.getItemBySlot(EquipmentSlot.OFFHAND);
            bot.inventory.setItem(i, old);
            bot.setItemSlot(EquipmentSlot.OFFHAND, totem);
            return;
        }
    }

    /** Raises the off-hand shield against close enemies and archers, lowering it now and then so the bot can swing. */
    private void guardWithShield(LivingEntity t) {
        if (!bot.record().settings.bool("shield")) {
            if (bot.isUsingItem() && bot.getUseItem().is(Items.SHIELD)) bot.stopUsingItem();
            return;
        }
        if (!bot.getOffhandItem().is(Items.SHIELD) || bot.viewers > 0) return;
        ItemStack main = bot.getMainHandItem();
        if (main.is(Items.BOW) || main.is(Items.CROSSBOW) || main.is(Items.TRIDENT)) return;
        double d = bot.distanceTo(t);
        boolean archer = d < 40 && (t.getMainHandItem().is(Items.BOW) || t.getMainHandItem().is(Items.CROSSBOW)) && t.isUsingItem();
        boolean threat = d < (bot.brain.mind().guarded() ? 8 : 5) || archer;
        boolean raised = bot.isUsingItem() && bot.getUseItem().is(Items.SHIELD);
        boolean want = threat && (archer || bot.tickCount % 30 < 22);
        if (want && !raised && !bot.isUsingItem()) bot.startUsingItem(InteractionHand.OFF_HAND);
        else if (!want && raised) bot.stopUsingItem();
    }

    private boolean throwPearl(ServerLevel level) { return throwPearl(level, target, 3); }

    private boolean throwPearl(ServerLevel level, LivingEntity target, double maxDy) {
        if (pearlCooldown > 0 || bot.viewers > 0 || bot.isPassenger() || Math.abs(target.getY() - bot.getY()) > maxDy || !bot.getSensing().hasLineOfSight(target)) return false;
        for (int i = 0; i < BotEntity.INVENTORY_SIZE; i++) {
            ItemStack s = bot.inventory.getItem(i);
            if (!s.is(Items.ENDER_PEARL)) continue;
            ItemStack one = s.split(1);
            ThrownEnderpearl pearl = new ThrownEnderpearl(level, bot, one.copy());
            double dx = target.getX() - bot.getX(), dz = target.getZ() - bot.getZ();
            double dy = target.getY() - pearl.getY();
            float velocity = 1.5f;
            double flight = Math.sqrt(dx * dx + dz * dz) / velocity;
            bot.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
            Projectile.spawnProjectileUsingShoot(pearl, level, one, dx, dy + 0.5 * 0.03 * flight * flight * 1.1, dz, velocity, 0.5f);
            bot.playSound(SoundEvents.ENDER_PEARL_THROW, 1f, 1f);
            pearlCooldown = 120;
            return true;
        }
        return false;
    }

    private boolean unreachable;
    private boolean stuckMode;
    private int farStill;
    private double bestDist = 1e9;
    private long stuckSince;

    private boolean stuckHelpOn() { return bot.record().settings.tag.getBooleanOr("stuckHelp", false); }

    private int countOf(net.minecraft.world.item.Item item) {
        int n = 0;
        for (int i = 0; i < BotEntity.INVENTORY_SIZE; i++) if (bot.inventory.getItem(i).is(item)) n += bot.inventory.getItem(i).getCount();
        return n;
    }

    /** A Creative owner gets the bot a free pickaxe, pearls and blocks for getting out, like presets and duplicates do. */
    private void stuckKit(ServerLevel level) {
        if (!(level.getPlayerByUUID(bot.record().owner) instanceof ServerPlayer sp) || !io.github.phelllo.botmanager.preset.PresetManager.mayCopyItems(sp)) return;
        if (countOf(Items.DIAMOND_PICKAXE) + countOf(Items.NETHERITE_PICKAXE) + countOf(Items.IRON_PICKAXE) == 0) bot.inventory.addItem(new ItemStack(Items.DIAMOND_PICKAXE));
        if (countOf(Items.ENDER_PEARL) == 0) bot.inventory.addItem(new ItemStack(Items.ENDER_PEARL, 8));
        if (countOf(Items.COBBLESTONE) < 16) bot.inventory.addItem(new ItemStack(Items.COBBLESTONE, 32));
    }
    private int reachCheck;

    /** "Reach me anywhere": when the owner cannot be walked to, fly, pearl or tunnel instead. */
    private boolean reach(ServerLevel level, ServerPlayer owner) {
        if (bot.isPassenger() || bot.viewers > 0) return false;
        if (--reachCheck <= 0) {
            reachCheck = 20;
            var path = bot.getNavigation().createPath(owner, 1);
            unreachable = path == null || !path.canReach();
        }
        double d = bot.distanceTo(owner), dy = owner.getY() - bot.getY();
        boolean needs = unreachable || dy > 8 || stuckMode;
        if (elytra.active() || (needs && d > 14)) {
            if (elytra.tick(level, owner) && elytra.active()) {
                status = "Flying to you";
                return true;
            }
        }
        if (!needs) return false;
        if (d > (stuckMode ? 6 : 10) && throwPearl(level, owner, 40)) {
            status = "Pearling to you";
            return true;
        }
        if (digger.tick(level, owner, stuckMode)) {
            status = "Digging to you";
            stuckTicks = 0;
            return true;
        }
        return false;
    }

    private void keepFormation(ServerLevel level, ServerPlayer owner, String formation) {
        int index = 0, total = 0;
        for (BotRecord o : BotManager.data(level.getServer()).bots.values()) {
            if (!o.owner.equals(owner.getUUID()) || o.dead || o.entity == null || o.entity.level() != level || !o.settings.behavior().equals("FOLLOW")) continue;
            if (o == bot.record()) index = total;
            total++;
        }
        double side, back;
        switch (formation) {
            case "LINE" -> { side = 0; back = 1.8 * (index + 1); }
            case "V" -> {
                int row = index / 2 + 1;
                side = (index % 2 == 0 ? -1.5 : 1.5) * row;
                back = 1.5 * row;
            }
            default -> {
                double radius = Math.max(2.6, total * 1.5 / (2 * Math.PI));
                double a = 2 * Math.PI * index / Math.max(1, total);
                side = Math.sin(a) * radius;
                back = Math.cos(a) * radius;
            }
        }
        double yaw = Math.toRadians(BotManager.heading(owner));
        double fx = -Math.sin(yaw), fz = Math.cos(yaw);
        Vec3 slot = owner.position().add(-fx * back - fz * side, 0, -fz * back + fx * side);
        double d = bot.position().subtract(slot).horizontalDistance();
        status = "Following in formation";
        if (d > 0.7) {
            boolean sprint = d > 3.5 || owner.isSprinting();
            bot.setSprinting(sprint);
            go(slot, sprint ? 1.35 : 1.0);
        } else {
            halt();
            bot.getLookControl().setLookAt(owner, 10, 40);
        }
    }

    private void crouchLikeOwner(ServerLevel level, BotRecord r) {
        if (bot.isSleeping()) return;
        ServerPlayer owner = owner(level);
        boolean crouch = (r.settings.bool("human") && target == null && owner != null && owner.isShiftKeyDown()
                && bot.distanceToSqr(owner) < 100 && !r.settings.behavior().equals("SIT"))
                || (target == null && !eating && mind.edgeCrouch(bot.getNavigation().isDone()));
        if (crouch != (bot.getPose() == Pose.CROUCHING)) {
            bot.setShiftKeyDown(crouch);
            bot.setPose(crouch ? Pose.CROUCHING : Pose.STANDING);
        }
    }

    private long nextSprintHop;

    /** An occasional hop while running, like a player. Not constant bunny-hopping. */
    private void sprintJump() {
        if (bot.isSprinting() && bot.onGround() && !bot.isPassenger() && !bot.isInWater() && bot.tickCount >= nextSprintHop
                && !bot.getNavigation().isDone() && bot.record().settings.bool("human") && bot.record().settings.tag.getBooleanOr("sprintHop", true)) {
            bot.getJumpControl().jump();
            nextSprintHop = bot.tickCount + 40 + bot.getRandom().nextInt(100);
        }
    }

    /** False when the target has led the bot too far from its owner: it gives up the chase instead of running off alone. */
    private boolean ordered_ok(ServerPlayer owner, String behavior) {
        return mind.allowChase(target, owner, ordered != null && ordered == target, behavior);
    }

    private void acquire(ServerLevel level, BotConfig cfg) {
        if (!cfg.aiCombat) {
            target = null;
            return;
        }
        if (ordered != null && BotTargeting.valid(bot, ordered)) {
            target = ordered;
            if (bot.tickCount % 20 == 0) combat.selectWeapon(target);
            return;
        }
        ordered = null;
        LivingEntity next = BotTargeting.find(bot, level);
        if (next != null && mind.ignored(next)) next = null;
        if (next != null && !bot.record().settings.bool("pvpEnemy")) next = mind.prioritize(next);
        if (next == null && target != null) {
            combat.reset();
            bot.getNavigation().stop();
        }
        target = next;
        if (target != null) combat.selectWeapon(target);
    }

    private void fight(ServerLevel level, BotRecord r, String behavior) {
        boolean critical = r.settings.bool("retreat") && bot.getHealth() < bot.getMaxHealth() * 0.25f;
        if (critical) {
            status = "Retreating";
            combat.reset();
            bot.setSprinting(true);
            if (!behavior.equals("STAY") && --repath <= 0) {
                repath = 10;
                Vec3 away = bot.position().subtract(target.position()).multiply(1, 0, 1);
                if (away.lengthSqr() < 0.01) away = new Vec3(1, 0, 0);
                Vec3 to = bot.position().add(away.normalize().scale(8));
                bot.getNavigation().moveTo(to.x, to.y, to.z, 1.4);
            }
            return;
        }
        status = "Fighting " + target.getName().getString();
        if (mind.reacting() && !eating) {
            // Noticing the enemy takes a moment, like for a real player.
            status = "Fighting " + target.getName().getString() + " (noticing it)";
            bot.getLookControl().setLookAt(target, 30, 30);
            halt();
            guardWithShield(target);
            return;
        }
        if (!eating && elytra.tick(level, target) && elytra.active()) {
            status = elytra.label() + ": " + target.getName().getString();
            return;
        }
        if (!eating) combat.tick(level, target);
        if (!eating) guardWithShield(target);
        boolean ranged = combat.usingRanged(target);
        double d = bot.distanceTo(target);
        boolean flying = !target.onGround() && target.getY() - bot.getY() > 2.5;
        if (behavior.equals("STAY") || (ranged && d < (flying ? 40 : 14) && bot.getSensing().hasLineOfSight(target))) {
            halt();
        } else if (mind.holdGround(d, ranged, owner(level))) {
            status = "Fighting " + target.getName().getString() + " (holding position)";
            bot.getLookControl().setLookAt(target, 30, 30);
            halt();
        } else if (!ranged && d > (r.settings.bool("null") ? 6 : 8) && d < 40 && throwPearl(level)) {
            halt();
        } else if (!ranged && builder.tick(level, target, 2.2)) {
            status = "Building to " + target.getName().getString();
            stuckTicks = 0;
            return;
        } else if (!ranged && !eating && digger.tick(level, target)) {
            status = "Digging to " + target.getName().getString();
            stuckTicks = 0;
            return;
        } else if (!ranged && d < 3.6 && r.settings.str("skill").equals("PRO") && r.settings.tag.getBooleanOr("circle", true)) {
            // Circle the opponent instead of standing still.
            bot.getNavigation().stop();
            float side = (bot.tickCount / 25 + bot.getId()) % 2 == 0 ? 0.55f : -0.55f;
            bot.getMoveControl().strafe(d > 2.3 ? 0.45f : -0.2f, side);
            return;
        } else if (--repath <= 0) {
            repath = 8;
            bot.setSprinting(d > 6);
            bot.getNavigation().moveTo(target, 1.25);
        }
        if (d > 6) sprintJump();
        jumpIfStuck();
    }

    /** For tests: how many mace dives this bot has started. */
    public int elytraDives() { return elytra.dives; }

    public double elytraPeak() { return elytra.peakHeight; }

    private void halt() {
        bot.setSprinting(false);
        if (!bot.getNavigation().isDone()) bot.getNavigation().stop();
        Entity vehicle = bot.getVehicle();
        if (vehicle instanceof Mob m) m.getNavigation().stop();
        stuckTicks = 0;
    }

    private Vec3 lastGoal;

    private void go(Vec3 to, double speed) {
        if (repath > 0) repath--;
        boolean goalMoved = lastGoal == null || to.distanceToSqr(lastGoal) > 2.25;
        if (bot.getNavigation().isDone() || (repath <= 0 && goalMoved)) {
            repath = 12;
            lastGoal = to;
            if (bot.getVehicle() instanceof Mob m) m.getNavigation().moveTo(to.x, to.y, to.z, speed * 1.2);
            else bot.getNavigation().moveTo(to.x, to.y, to.z, speed);
        }
        sprintJump();
        if (bot.record().settings.tag.getBooleanOr("autoStep", true)) stepUp();
        jumpIfStuck();
    }

    /** Like a player: look one block ahead and hop up a step / ladder before running into it. */
    private void stepUp() {
        if (bot.isPassenger() || bot.isInWater() || !bot.getNavigation().isDone() && bot.getNavigation().getPath() == null) return;
        Vec3 mv = bot.getDeltaMovement();
        double hx = mv.x, hz = mv.z;
        double len = Math.sqrt(hx * hx + hz * hz);
        if (len < 0.01) return;
        net.minecraft.world.level.Level lv = bot.level();
        BlockPos feet = BlockPos.containing(bot.getX() + hx / len * 0.9, bot.getY() + 0.1, bot.getZ() + hz / len * 0.9);
        if (bot.onGround() && !lv.getBlockState(feet).getCollisionShape(lv, feet).isEmpty()
                && lv.getBlockState(feet.above()).getCollisionShape(lv, feet.above()).isEmpty()
                && lv.getBlockState(feet.above(2)).getCollisionShape(lv, feet.above(2)).isEmpty()
                && lv.getBlockState(bot.blockPosition().above(2)).getCollisionShape(lv, bot.blockPosition().above(2)).isEmpty()) {
            double top = lv.getBlockState(feet).getCollisionShape(lv, feet).max(net.minecraft.core.Direction.Axis.Y) + feet.getY();
            if (top - bot.getY() > 0.55 && top - bot.getY() <= 1.3) bot.getJumpControl().jump();
        }
        if (bot.onClimbable() && bot.getNavigation().getPath() != null) {
            var path = bot.getNavigation().getPath();
            if (path.getNextNodePos().getY() > bot.getY() + 0.3) bot.setDeltaMovement(bot.getDeltaMovement().x, 0.2, bot.getDeltaMovement().z);
        }
    }

    /** Stuck recovery: step sideways then hop, so the bot slides round fences, corners and pillars. */
    private void sidestep() {
        Vec3 f = bot.getLookAngle();
        double sx = -f.z, sz = f.x;
        if (stuckCount % 2 == 0) { sx = -sx; sz = -sz; }
        Vec3 t = bot.position().add(sx * 2.5, 0, sz * 2.5);
        bot.getNavigation().moveTo(t.x, t.y, t.z, 1.2);
        bot.getJumpControl().jump();
        repath = 25;
    }

    private void jumpIfStuck() {
        if (bot.horizontalCollision && bot.onGround()) bot.getJumpControl().jump();
        if (++stuckTicks < (mind.stuckBefore() ? 15 : 30)) return;
        stuckTicks = 0;
        if (bot.position().distanceToSqr(lastPos) < 0.6) {
            stuckCount++;
            mind.onStuck();
            bot.getJumpControl().jump();
            bot.getNavigation().stop();
            repath = 0;
            if (stuckCount <= 2 && bot.record().settings.tag.getBooleanOr("autoStep", true)) sidestep();
            String b = bot.record().settings.behavior();
            if (stuckHelpOn() && stuckCount >= 2 && target == null && (b.equals("FOLLOW") || b.equals("COME")) && !stuckMode) {
                // Bot stuck help: from now on it tries everything it has to get to its owner.
                stuckMode = true;
                stuckSince = bot.tickCount;
                if (bot.level() instanceof ServerLevel sl) stuckKit(sl);
            }
            boolean mayTeleport = !bot.record().settings.tag.getBooleanOr("teleport", true) ? false : !stuckHelpOn() || (stuckMode && bot.tickCount - stuckSince > 200);
            if (stuckCount >= 3 && mayTeleport && (b.equals("FOLLOW") || b.equals("COME")) && target == null && BotConfig.get().allowTeleport) {
                stuckCount = 0;
                BotManager.bringToOwner(bot.record());
            }
        } else stuckCount = 0;
        lastPos = bot.position();
    }

    private void escapeHazards(ServerLevel level) {
        if ((bot.isInLava() || bot.isOnFire()) && bot.tickCount % 10 == 0 && bot.getNavigation().isDone()) {
            BlockPos safe = BotManager.findSafeSpot(level, bot.blockPosition(), 6);
            if (safe != null) bot.getMoveControl().setWantedPosition(safe.getX() + 0.5, safe.getY(), safe.getZ() + 0.5, 1.4);
            if (bot.isInLava()) bot.getJumpControl().jump();
        }
    }

    private boolean pickup(ServerLevel level, String behavior) {
        if (bot.tickCount % 5 == 0) drop = BotGear.findDrop(bot, level);
        if (drop == null || !drop.isAlive()) {
            drop = null;
            return false;
        }
        if (bot.distanceToSqr(drop) < 2.6) {
            BotGear.collect(bot, drop);
            drop = null;
            return false;
        }
        boolean mayWalk = !behavior.equals("STAY") && !behavior.equals("COME");
        if (!mayWalk) return false;
        status = "Collecting items";
        go(drop.position(), 1.15);
        return true;
    }

    private void food(ServerLevel level) {
        if (bot.viewers > 0) {
            cancelEating();
            return;
        }
        boolean hurt = bot.getHealth() < bot.getMaxHealth() * mind.eatThreshold();
        boolean hungry = hunger <= 6;
        boolean desperate = (bot.record().settings.bool("null") || bot.record().settings.bool("pvpEnemy")) && bot.getHealth() < bot.getMaxHealth() * 0.7f;
        if ((!hurt && !hungry) || (target != null && bot.distanceTo(target) < 4 && !desperate)) {
            cancelEating();
            return;
        }
        boolean smart = bot.record().settings.bool("smartFood");
        boolean critical = bot.getHealth() < bot.getMaxHealth() * 0.35f;
        // A full bot that is only lightly hurt heals naturally, so smart bots save their food.
        if (smart && hunger >= 18 && !critical && !desperate) {
            cancelEating();
            return;
        }
        if (eating) {
            chew(level);
            return;
        }
        int best = -1;
        int bestScore = Integer.MAX_VALUE;
        for (int i = 0; i < BotEntity.INVENTORY_SIZE; i++) {
            ItemStack s = bot.inventory.getItem(i);
            if (!BotGear.isFood(s) || !s.has(DataComponents.CONSUMABLE)) continue;
            if (desperate && s.is(Items.ENCHANTED_GOLDEN_APPLE)) {
                best = i;
                break;
            }
            boolean precious = s.is(Items.GOLDEN_APPLE) || s.is(Items.ENCHANTED_GOLDEN_APPLE);
            if (smart && precious && !critical) continue;
            int n = s.get(DataComponents.FOOD).nutrition();
            int score = smart ? Math.abs(20 - hunger - n) : -n;
            if (score < bestScore) {
                bestScore = score;
                best = i;
            }
        }
        if (best < 0) return;
        // Hold the food in the off hand and use it, like a player does.
        bot.stopUsingItem();
        stashedOffhand = bot.getItemBySlot(EquipmentSlot.OFFHAND);
        bot.setItemSlot(EquipmentSlot.OFFHAND, bot.inventory.getItem(best).split(1));
        bot.startUsingItem(InteractionHand.OFF_HAND);
        eating = true;
        eatTicks = 0;
    }

    private void chew(ServerLevel level) {
        ItemStack held = bot.getItemBySlot(EquipmentSlot.OFFHAND);
        if (!BotGear.isFood(held) || !held.has(DataComponents.FOOD)) {
            cancelEating();
            return;
        }
        if (!bot.isUsingItem()) bot.startUsingItem(InteractionHand.OFF_HAND);
        if (++eatTicks % 6 == 0) bot.playSound(SoundEvents.GENERIC_EAT.value(), 0.6f, 1f);
        // Finish a little before vanilla's own 32-tick timer would.
        if (eatTicks < 28) return;
        eatTicks = 0;
        eating = false;
        bot.stopUsingItem();
        ItemStack one = held.copy();
        bot.setItemSlot(EquipmentSlot.OFFHAND, stashedOffhand);
        stashedOffhand = ItemStack.EMPTY;
        int nutrition = one.get(DataComponents.FOOD).nutrition();
        ItemStack rest = one.finishUsingItem(level, bot);
        if (!rest.isEmpty()) {
            ItemStack overflow = bot.inventory.addItem(rest);
            if (!overflow.isEmpty()) bot.spawnAtLocation(level, overflow);
        }
        hunger = Math.min(20, hunger + nutrition);
        bot.heal(nutrition);
    }

    private void medic(ServerLevel level) {
        if (healCooldown > 0 || bot.viewers > 0 || eating) return;
        ServerPlayer owner = owner(level);
        if (owner == null || !owner.isAlive() || owner.getHealth() > owner.getMaxHealth() * 0.6f || bot.distanceTo(owner) > 12) return;
        for (int i = 0; i < BotEntity.INVENTORY_SIZE; i++) {
            ItemStack s = bot.inventory.getItem(i);
            if (s.isEmpty()) continue;
            PotionContents potion = s.get(DataComponents.POTION_CONTENTS);
            boolean healing = false, harmful = false;
            if (potion != null) {
                for (var effect : potion.getAllEffects()) {
                    if (effect.getEffect().equals(MobEffects.INSTANT_HEALTH) || effect.getEffect().equals(MobEffects.REGENERATION)) healing = true;
                    else if (!effect.getEffect().value().isBeneficial()) harmful = true;
                }
            }
            if (s.is(Items.SPLASH_POTION) && healing && !harmful) {
                ItemStack one = s.split(1);
                ThrownSplashPotion thrown = new ThrownSplashPotion(level, bot, one.copy());
                Vec3 to = owner.position().subtract(bot.position());
                Projectile.spawnProjectileUsingShoot(thrown, level, one, to.x, to.y + to.horizontalDistance() * 0.2, to.z,
                        (float) Math.clamp(to.length() * 0.12, 0.25, 0.9), 1f);
                healCooldown = 100;
                return;
            }
            if ((s.is(Items.GOLDEN_APPLE) || s.is(Items.ENCHANTED_GOLDEN_APPLE)) && bot.distanceTo(owner) < 5) {
                ItemStack one = s.split(1);
                one.finishUsingItem(level, owner);
                bot.playSound(SoundEvents.GENERIC_EAT.value(), 0.8f, 1f);
                healCooldown = 200;
                return;
            }
        }
    }

    private void trySleep(ServerLevel level) {
        if (!bot.record().settings.bool("sleep") || level.isBrightOutside() || bot.tickCount % 40 != 0 || bot.isPassenger()) return;
        BlockPos at = bot.blockPosition();
        for (BlockPos p : BlockPos.betweenClosed(at.offset(-8, -2, -8), at.offset(8, 2, 8))) {
            BlockState state = level.getBlockState(p);
            if (!state.is(BlockTags.BEDS) || state.getValue(BedBlock.PART) != BedPart.HEAD || state.getValue(BedBlock.OCCUPIED)) continue;
            if (bot.position().distanceToSqr(Vec3.atCenterOf(p)) < 6) {
                halt();
                bot.startSleeping(p.immutable());
            } else {
                bot.getNavigation().moveTo(p.getX() + 0.5, p.getY(), p.getZ() + 0.5, 1.0);
            }
            return;
        }
    }

    private ServerPlayer owner(ServerLevel level) {
        ServerPlayer p = level.getServer().getPlayerList().getPlayer(bot.record().owner);
        return p != null && p.level() == level && !p.isSpectator() ? p : null;
    }
}
