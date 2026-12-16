package io.github.phelllo.botmanager.client.gui;

import io.github.phelllo.botmanager.inventory.BotMenu;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;

/** Inventory screen for one bot: model, armor, hands, 36 bot slots and the player's own inventory. */
public class BotInventoryScreen extends AbstractContainerScreen<BotMenu> {
    public BotInventoryScreen(BotMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, BotMenu.WIDTH, BotMenu.HEIGHT);
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g) {
        super.extractBackground(g);
        int x = leftPos, y = topPos;
        Ui.rounded(g, x - 1, y - 1, imageWidth + 2, imageHeight + 2, 7, Ui.PURPLE);
        Ui.rounded(g, x, y, imageWidth, imageHeight, 6, Ui.BG);
        Ui.rounded(g, x + 27, y + 17, 62, 90, 4, Ui.PANEL);
        for (Slot slot : menu.slots) {
            g.fill(x + slot.x - 1, y + slot.y - 1, x + slot.x + 17, y + slot.y + 17, 0xFF3A3D4A);
            g.fill(x + slot.x, y + slot.y, x + slot.x + 16, y + slot.y + 16, Ui.FIELD);
        }
        g.text(font, "Hands", x + 87, y + 43, Ui.DIM, false);
        var level = Minecraft.getInstance().level;
        if (level != null && level.getEntity(menu.entityId) instanceof LivingEntity bot) {
            Ui.model(g, bot, x + 27, y + 17, x + 89, y + 107, 20);
        }
    }

    @Override
    protected void extractLabels(GuiGraphicsExtractor g) {
        g.text(font, title, 8, 6, Ui.TEXT, false);
        g.text(font, "Bot inventory", 114, 6, Ui.DIM, false);
    }
}
