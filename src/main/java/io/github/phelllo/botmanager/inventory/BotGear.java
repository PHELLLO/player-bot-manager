package io.github.phelllo.botmanager.inventory;

import io.github.phelllo.botmanager.entity.BotEntity;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.equipment.Equippable;

/** Classifies items, auto-equips armor and collects dropped items. */
public final class BotGear {
    private static final EquipmentSlot[] ARMOR = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};

    public static String path(ItemStack s) {
        return BuiltInRegistries.ITEM.getKey(s.getItem()).getPath();
    }

    public static double attackDamage(ItemStack s) {
        double[] d = {0};
        s.forEachModifier(EquipmentSlot.MAINHAND, (attr, mod) -> {
            if (attr.equals(Attributes.ATTACK_DAMAGE) && mod.operation() == AttributeModifier.Operation.ADD_VALUE) d[0] += mod.amount();
        });
        return d[0];
    }

    public static boolean isRanged(ItemStack s) {
        return s.is(Items.BOW) || s.is(Items.CROSSBOW) || s.is(Items.TRIDENT);
    }

    public static boolean isWeapon(ItemStack s) {
        return !s.isEmpty() && (isRanged(s) || attackDamage(s) > 0);
    }

    public static boolean isShield(ItemStack s) {
        return !s.isEmpty() && s.has(DataComponents.BLOCKS_ATTACKS);
    }

    public static boolean isArrow(ItemStack s) {
        return s.is(Items.ARROW) || s.is(Items.SPECTRAL_ARROW) || s.is(Items.TIPPED_ARROW);
    }

    public static boolean isFood(ItemStack s) {
        return !s.isEmpty() && s.has(DataComponents.FOOD);
    }

    public static EquipmentSlot armorSlot(ItemStack s) {
        Equippable e = s.get(DataComponents.EQUIPPABLE);
        if (e == null) return null;
        for (EquipmentSlot a : ARMOR) if (a == e.slot()) return a;
        return null;
    }

    public static double armorScore(ItemStack s, EquipmentSlot slot) {
        if (s.isEmpty()) return -1;
        double[] v = {0};
        s.forEachModifier(slot, (attr, mod) -> {
            if (attr.equals(Attributes.ARMOR)) v[0] += mod.amount() * 10;
            else if (attr.equals(Attributes.ARMOR_TOUGHNESS)) v[0] += mod.amount() * 2;
            else if (attr.equals(Attributes.KNOCKBACK_RESISTANCE)) v[0] += mod.amount() * 5;
        });
        var enchants = s.get(DataComponents.ENCHANTMENTS);
        if (enchants != null) v[0] += enchants.size();
        return v[0];
    }

    /** Equips the best armor and a shield from the bot's inventory, swapping worse pieces back in. */
    public static void autoEquip(BotEntity bot) {
        if (bot.brain.eating()) return;
        for (int i = 0; i < BotEntity.INVENTORY_SIZE; i++) {
            ItemStack s = bot.inventory.getItem(i);
            if (s.isEmpty()) continue;
            EquipmentSlot slot = armorSlot(s);
            if (slot != null && s.getCount() == 1) {
                ItemStack worn = bot.getItemBySlot(slot);
                if (path(s).equals("elytra") || path(worn).equals("elytra")) continue;
                if (armorScore(s, slot) > armorScore(worn, slot) && !cursed(worn)) {
                    bot.inventory.setItem(i, worn);
                    bot.setItemSlot(slot, s);
                }
            } else if (isShield(s) && bot.getItemBySlot(EquipmentSlot.OFFHAND).isEmpty()) {
                bot.inventory.setItem(i, ItemStack.EMPTY);
                bot.setItemSlot(EquipmentSlot.OFFHAND, s);
            }
        }
    }

    private static boolean cursed(ItemStack s) {
        var enchants = s.get(DataComponents.ENCHANTMENTS);
        return enchants != null && enchants.keySet().stream().anyMatch(h -> h.getRegisteredName().equals("minecraft:binding_curse"));
    }

    public static boolean wants(BotEntity bot, ItemStack s) {
        if (s.isEmpty() || !bot.inventory.canAddItem(s)) return false;
        var settings = bot.record().settings;
        if (settings.bool("loot")) return true;
        if (!settings.bool("autoPickup")) return false;
        boolean gear = isWeapon(s) || isShield(s) || isArrow(s) || armorSlot(s) != null;
        return switch (settings.str("pickupFilter")) {
            case "FOOD" -> isFood(s);
            case "GEAR" -> gear || isFood(s);
            default -> true;
        };
    }

    public static ItemEntity findDrop(BotEntity bot, ServerLevel level) {
        double r = bot.record().settings.num("pickupRadius");
        ItemEntity best = null;
        double bestDist = r * r;
        for (ItemEntity item : level.getEntitiesOfClass(ItemEntity.class, bot.getBoundingBox().inflate(r),
                e -> e.isAlive() && !e.hasPickUpDelay() && wants(bot, e.getItem()))) {
            double d = item.distanceToSqr(bot);
            if (d <= bestDist) {
                bestDist = d;
                best = item;
            }
        }
        return best;
    }

    public static void collect(BotEntity bot, ItemEntity drop) {
        ItemStack stack = drop.getItem();
        int before = stack.getCount();
        ItemStack left = bot.inventory.addItem(stack.copy());
        int taken = before - left.getCount();
        if (taken <= 0) return;
        bot.take(drop, taken);
        if (left.isEmpty()) {
            drop.setItem(ItemStack.EMPTY);
            drop.discard();
        } else {
            drop.setItem(left);
        }
        if (bot.record().settings.bool("autoArmor")) autoEquip(bot);
    }
}
