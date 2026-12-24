package io.github.phelllo.botmanager.combat;

import io.github.phelllo.botmanager.entity.BotEntity;
import io.github.phelllo.botmanager.inventory.BotGear;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.entity.projectile.arrow.ThrownTrident;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import io.github.phelllo.botmanager.world.BotManager;

/** Weapon selection and the act of fighting: melee, bow, crossbow, trident, shield. */
public final class BotCombat {
    private final BotEntity bot;
    private int cooldown;
    private int charge;
    private int shieldTicks;
    private static final Identifier CRIT = Identifier.fromNamespaceAndPath("botmanager", "crit");

    public BotCombat(BotEntity bot) { this.bot = bot; }

    public void reset() {
        charge = 0;
        if (bot.isUsingItem()) bot.stopUsingItem();
    }

    private int findArrow() {
        for (int i = 0; i < BotEntity.INVENTORY_SIZE; i++) if (BotGear.isArrow(bot.inventory.getItem(i))) return i;
        return -1;
    }

    private boolean hasArrows() {
        return findArrow() >= 0 || BotGear.isArrow(bot.getOffhandItem());
    }

    private double score(ItemStack s, LivingEntity target, boolean wantRanged, String pref) {
        if (!BotGear.isWeapon(s)) return -1e9;
        boolean ranged = BotGear.isRanged(s);
        if ((s.is(Items.BOW) || s.is(Items.CROSSBOW)) && !hasArrows()) return -1e8;
        double v = ranged ? 5 : BotGear.attackDamage(s);
        if (ranged == wantRanged) v += 1000;
        String path = BotGear.path(s);
        boolean preferred = switch (pref) {
            case "SWORD" -> path.endsWith("_sword");
            case "AXE" -> path.endsWith("_axe") && !path.endsWith("pickaxe");
            case "BOW" -> s.is(Items.BOW);
            case "CROSSBOW" -> s.is(Items.CROSSBOW);
            case "TRIDENT" -> s.is(Items.TRIDENT);
            default -> false;
        };
        if (preferred) v += 100000;
        // Axes disable shields.
        if (target != null && target.isBlocking() && path.endsWith("_axe")) v += 500;
        return v;
    }

    /** Moves the most suitable weapon into the main hand, unless the player chose MANUAL. */
    public void selectWeapon(LivingEntity target) {
        String pref = bot.record().settings.str("weapon");
        if (pref.equals("MANUAL") || bot.viewers > 0 || charge > 0) return;
        double dist = bot.distanceTo(target);
        boolean flying = !target.onGround() && target.getY() - bot.getY() > 2.5;
        boolean wantRanged = dist > 7 || flying || (target instanceof Creeper && dist > 3);
        ItemStack held = bot.getMainHandItem();
        double best = score(held, target, wantRanged, pref);
        int bestSlot = -1;
        for (int i = 0; i < BotEntity.INVENTORY_SIZE; i++) {
            double v = score(bot.inventory.getItem(i), target, wantRanged, pref);
            if (v > best + 0.01) {
                best = v;
                bestSlot = i;
            }
        }
        if (bestSlot >= 0) {
            ItemStack next = bot.inventory.getItem(bestSlot);
            bot.inventory.setItem(bestSlot, held);
            bot.setItemSlot(EquipmentSlot.MAINHAND, next);
        }
    }

    /** True if the held weapon should be used from a distance. */
    public boolean usingRanged(LivingEntity target) {
        ItemStack held = bot.getMainHandItem();
        if (held.is(Items.TRIDENT)) return bot.distanceTo(target) > 5;
        return (held.is(Items.BOW) || held.is(Items.CROSSBOW)) && hasArrows();
    }

    public void tick(ServerLevel level, LivingEntity target) {
        if (cooldown > 0) cooldown--;
        bot.getLookControl().setLookAt(target, 30, 30);
        boolean canSee = bot.getSensing().hasLineOfSight(target);
        if (usingRanged(target)) {
            dropShield();
            ranged(level, target, canSee);
        } else {
            charge = 0;
            melee(level, target, canSee);
        }
    }

    private void melee(ServerLevel level, LivingEntity target, boolean canSee) {
        double dist = bot.distanceTo(target);
        String skill = bot.record().settings.str("skill");
        boolean pro = skill.equals("PRO") && bot.record().settings.tag.getBooleanOr("crits", true), easy = skill.equals("EASY");
        boolean shield = !easy && BotGear.isShield(bot.getOffhandItem());
        boolean inRange = canSee && bot.isWithinMeleeAttackRange(target);
        // Pro bots jump first and swing on the way down, which is a critical hit.
        boolean waitForFall = false;
        if (pro && inRange && cooldown <= 0) {
            if (bot.onGround()) {
                bot.getJumpControl().jump();
                waitForFall = true;
            } else if (bot.getDeltaMovement().y >= 0) waitForFall = true;
        }
        if (inRange && cooldown <= 0 && !waitForFall) {
            dropShield();
            bot.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
            boolean crit = pro && !bot.onGround() && bot.getDeltaMovement().y < 0;
            var damage = bot.getAttribute(Attributes.ATTACK_DAMAGE);
            if (crit) {
                damage.addTransientModifier(new AttributeModifier(CRIT, 0.5, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
                level.sendParticles(ParticleTypes.CRIT, target.getX(), target.getY(0.6), target.getZ(), 12, 0.3, 0.4, 0.3, 0.2);
            }
            bot.doHurtTarget(level, target);
            if (crit) damage.removeModifier(CRIT);
            ItemStack held = bot.getMainHandItem();
            if (held.isDamageableItem()) held.hurtAndBreak(1, bot, EquipmentSlot.MAINHAND);
            double speed = Math.max(0.5, bot.getAttributeValue(Attributes.ATTACK_SPEED));
            cooldown = (int) Math.ceil(20 / speed * (easy ? 1.8 : 1));
            shieldTicks = 0;
        } else if (shield && dist < 6 && cooldown > 3) {
            if (!bot.isUsingItem()) bot.startUsingItem(InteractionHand.OFF_HAND);
            shieldTicks++;
        } else {
            dropShield();
        }
    }

    private void dropShield() {
        if (bot.isUsingItem() && bot.getUsedItemHand() == InteractionHand.OFF_HAND) bot.stopUsingItem();
    }

    private boolean friendInTheWay(ServerLevel level, LivingEntity target) {
        Vec3 from = bot.getEyePosition();
        Vec3 to = target.getBoundingBox().getCenter();
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(from, to).inflate(1),
                e -> e != bot && e != target && e.isAlive() && !e.isSpectator() && BotManager.isFriendly(bot.record(), e))) {
            if (e.getBoundingBox().inflate(0.3).clip(from, to).isPresent()) return true;
        }
        return false;
    }

    private void ranged(ServerLevel level, LivingEntity target, boolean canSee) {
        if (!canSee) {
            charge = 0;
            if (bot.isUsingItem()) bot.stopUsingItem();
            return;
        }
        if (cooldown > 0) return;
        if (friendInTheWay(level, target)) {
            // Hold fire and step sideways until there is a clear shot.
            charge = 0;
            if (bot.isUsingItem()) bot.stopUsingItem();
            bot.getMoveControl().strafe(0, bot.getId() % 2 == 0 ? 0.5f : -0.5f);
            return;
        }
        ItemStack weapon = bot.getMainHandItem();
        if (charge == 0 && !weapon.is(Items.CROSSBOW)) bot.startUsingItem(InteractionHand.MAIN_HAND);
        charge++;
        int needed = weapon.is(Items.CROSSBOW) ? 25 : weapon.is(Items.TRIDENT) ? 15 : 20;
        if (charge < needed) return;
        charge = 0;
        if (bot.isUsingItem()) bot.stopUsingItem();

        Projectile projectile;
        float velocity;
        if (weapon.is(Items.TRIDENT)) {
            // The bot keeps its trident; the thrown copy cannot be picked up, so nothing is duplicated.
            ThrownTrident trident = new ThrownTrident(level, bot, weapon.copy());
            trident.pickup = AbstractArrow.Pickup.DISALLOWED;
            projectile = trident;
            velocity = 1.8f;
            weapon.hurtAndBreak(1, bot, EquipmentSlot.MAINHAND);
            cooldown = 25;
        } else {
            int slot = findArrow();
            ItemStack ammo = slot >= 0 ? bot.inventory.getItem(slot) : bot.getOffhandItem();
            if (!BotGear.isArrow(ammo)) return;
            AbstractArrow arrow = ProjectileUtil.getMobArrow(bot, ammo.copyWithCount(1), 1f, weapon);
            arrow.pickup = AbstractArrow.Pickup.ALLOWED;
            ammo.shrink(1);
            projectile = arrow;
            velocity = weapon.is(Items.CROSSBOW) ? 2.8f : 2.0f;
            weapon.hurtAndBreak(1, bot, EquipmentSlot.MAINHAND);
            cooldown = 8;
        }
        // Lead the target: aim where it will be when the projectile arrives.
        Vec3 tv = target.getDeltaMovement();
        double lead = Math.min(25, bot.distanceTo(target) / velocity);
        boolean easyAim = bot.record().settings.str("skill").equals("EASY");
        double k = easyAim || !bot.record().settings.tag.getBooleanOr("aimAhead", true) ? 0 : 1;
        double dx = target.getX() + tv.x * lead * k - bot.getX();
        double dz = target.getZ() + tv.z * lead * k - bot.getZ();
        double dy = target.getY(0.4) - projectile.getY();
        // Aim above the target by roughly the amount gravity will pull the projectile down.
        double flight = Math.sqrt(dx * dx + dz * dz) / velocity;
        float spread = (easyAim ? 6f : bot.record().settings.str("skill").equals("PRO") ? 0.6f : 1.6f) * (1 - 0.35f * bot.brain.mind().experience());
        double arc = 0.5 * 0.05 * flight * flight * 1.15;
        Projectile.spawnProjectileUsingShoot(projectile, level, weapon, dx, dy + arc, dz, velocity, spread);
        bot.playSound(weapon.is(Items.TRIDENT) ? SoundEvents.TRIDENT_THROW.value() : SoundEvents.ARROW_SHOOT, 1f, 1f);
    }
}
