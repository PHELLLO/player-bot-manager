package io.github.phelllo.botmanager.inventory;

import io.github.phelllo.botmanager.BotManagerMod;
import io.github.phelllo.botmanager.entity.BotEntity;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.equipment.Equippable;
import net.fabricmc.fabric.api.menu.v1.ExtendedMenuProvider;

/** Container menu for a bot: 6 equipment slots, 36 bot slots, then the player's inventory. */
public class BotMenu extends AbstractContainerMenu {
    public static final EquipmentSlot[] EQUIPMENT = {
            EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET,
            EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND};
    public static final int BOT_START = 6;
    public static final int PLAYER_START = BOT_START + BotEntity.INVENTORY_SIZE;
    public static final int WIDTH = 284, HEIGHT = 196;

    public final int entityId;
    private final BotEntity bot;

    /** Client constructor. */
    public BotMenu(int id, Inventory playerInventory, Integer entityId) {
        this(id, playerInventory, entityId, null, new SimpleContainer(6), new SimpleContainer(BotEntity.INVENTORY_SIZE));
    }

    public BotMenu(int id, Inventory playerInventory, BotEntity bot) {
        this(id, playerInventory, bot.getId(), bot, new EquipmentContainer(bot), bot.inventory);
        bot.viewers++;
    }

    private BotMenu(int id, Inventory playerInventory, int entityId, BotEntity bot, Container equipment, Container items) {
        super(BotManagerMod.MENU, id);
        this.entityId = entityId;
        this.bot = bot;
        for (int i = 0; i < 6; i++) {
            final EquipmentSlot slot = EQUIPMENT[i];
            int x = i < 4 ? 8 : 90;
            int y = i < 4 ? 18 + i * 18 : 54 + (i - 4) * 18;
            addSlot(new Slot(equipment, i, x, y, Slot.Section.values()[0]) {
                @Override
                public boolean mayPlace(ItemStack stack) {
                    if (slot == EquipmentSlot.MAINHAND || slot == EquipmentSlot.OFFHAND) return true;
                    Equippable e = stack.get(DataComponents.EQUIPPABLE);
                    return e != null && e.slot() == slot;
                }

                @Override
                public int getMaxStackSize() {
                    return slot == EquipmentSlot.MAINHAND || slot == EquipmentSlot.OFFHAND ? 99 : 1;
                }
            });
        }
        for (int row = 0; row < 4; row++)
            for (int col = 0; col < 9; col++)
                addSlot(new Slot(items, col + row * 9, 114 + col * 18, 18 + row * 18, Slot.Section.values()[0]));
        addStandardInventorySlots(playerInventory, 62, 114);
    }

    public static void open(ServerPlayer player, BotEntity bot) {
        bot.brain.cancelEating();
        player.openMenu(new ExtendedMenuProvider<Integer>() {
            @Override
            public Integer getScreenOpeningData(ServerPlayer p) {
                return bot.getId();
            }

            @Override
            public Component getDisplayName() {
                return Component.literal(bot.record().settings.name());
            }

            @Override
            public AbstractContainerMenu createMenu(int id, Inventory inv, Player p) {
                return new BotMenu(id, inv, bot);
            }
        });
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        Slot slot = slots.get(index);
        if (!slot.hasItem()) return ItemStack.EMPTY;
        ItemStack stack = slot.getItem();
        ItemStack original = stack.copy();
        if (index < PLAYER_START) {
            if (!moveItemStackTo(stack, PLAYER_START, slots.size(), true)) return ItemStack.EMPTY;
        } else {
            Equippable e = stack.get(DataComponents.EQUIPPABLE);
            boolean moved = false;
            if (e != null) {
                for (int i = 0; i < 4; i++) {
                    if (EQUIPMENT[i] == e.slot() && !slots.get(i).hasItem()) {
                        moved = moveItemStackTo(stack, i, i + 1, false);
                        break;
                    }
                }
            }
            if (!stack.isEmpty()) moved |= moveItemStackTo(stack, BOT_START, PLAYER_START, false);
            if (!moved) return ItemStack.EMPTY;
        }
        if (stack.isEmpty()) slot.setByPlayer(ItemStack.EMPTY);
        else slot.setChanged();
        return original;
    }

    @Override
    public boolean stillValid(Player player) {
        return bot == null || (bot.isAlive() && !bot.isRemoved() && bot.level() == player.level()
                && bot.record() != null && bot.record().owner.equals(player.getUUID()));
    }

    @Override
    public void removed(Player player) {
        super.removed(player);
        if (bot != null && bot.viewers > 0) bot.viewers--;
    }

    /** Live view of an entity's equipment slots as a Container. */
    private record EquipmentContainer(BotEntity bot) implements Container {
        @Override public int getContainerSize() { return 6; }
        @Override public boolean isEmpty() {
            for (EquipmentSlot s : EQUIPMENT) if (!bot.getItemBySlot(s).isEmpty()) return false;
            return true;
        }
        @Override public ItemStack getItem(int i) { return bot.getItemBySlot(EQUIPMENT[i]); }
        @Override public ItemStack removeItem(int i, int count) {
            ItemStack cur = getItem(i);
            if (cur.isEmpty() || count <= 0) return ItemStack.EMPTY;
            ItemStack rest = cur.copy();
            ItemStack out = rest.split(count);
            bot.setItemSlot(EQUIPMENT[i], rest);
            return out;
        }
        @Override public ItemStack removeItemNoUpdate(int i) {
            ItemStack out = getItem(i);
            bot.setItemSlot(EQUIPMENT[i], ItemStack.EMPTY);
            return out;
        }
        @Override public void setItem(int i, ItemStack stack) { bot.setItemSlot(EQUIPMENT[i], stack); }
        @Override public void setChanged() { }
        @Override public boolean stillValid(Player player) { return bot.isAlive(); }
        @Override public void clearContent() {
            for (EquipmentSlot s : EQUIPMENT) bot.setItemSlot(s, ItemStack.EMPTY);
        }
    }
}
