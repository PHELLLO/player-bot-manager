package io.github.phelllo.botmanager.test;

import io.github.phelllo.botmanager.config.BotConfig;
import io.github.phelllo.botmanager.world.BotManager;
import io.github.phelllo.botmanager.world.BotRecord;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.server.MinecraftServer;
import com.mojang.blaze3d.platform.InputConstants;
import io.github.phelllo.botmanager.client.gui.BotInventoryScreen;
import io.github.phelllo.botmanager.client.gui.BotManagerScreen;
import io.github.phelllo.botmanager.inventory.BotMenu;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/** Boots the real client, spawns bots and takes screenshots of them. */
@SuppressWarnings("UnstableApiUsage")
public class BotClientTests implements FabricClientGameTest {
    @Override
    public void runTest(ClientGameTestContext ctx) {
        try {
            Path skins = BotConfig.dir().resolve("skins");
            Files.createDirectories(skins);
            for (String f : new String[]{"purple.png", "red.png"}) {
                try (InputStream in = getClass().getResourceAsStream("/" + f)) {
                    Files.copy(in, skins.resolve(f), StandardCopyOption.REPLACE_EXISTING);
                }
            }
        } catch (Exception e) {
            throw new RuntimeException(e);
        }

        try (TestSingleplayerContext world = ctx.worldBuilder().create()) {
            ctx.waitTicks(40);
            world.getServer().runCommand("time set noon");
            world.getServer().runCommand("tp @a ~ ~ ~ 0 12");
            ctx.waitTicks(10);
            world.getServer().runOnServer(BotClientTests::lineup);
            ctx.waitTicks(100);
            ctx.runOnClient(mc -> {
                for (net.minecraft.world.entity.Entity e : mc.level.entitiesForRendering()) {
                    if (e instanceof io.github.phelllo.botmanager.entity.BotEntity b) {
                        var r = mc.getEntityRenderDispatcher().getRenderer(b);
                        @SuppressWarnings({"unchecked", "rawtypes"})
                        Object st = ((net.minecraft.client.renderer.entity.EntityRenderer) r).createRenderState(b, 1f);
                        System.out.println("BOTDEBUG skin=[" + b.skin() + "] tex=" + io.github.phelllo.botmanager.client.skin.SkinManager.texture(b.skin())
                                + " status=" + io.github.phelllo.botmanager.client.skin.SkinManager.status(b.skin()) + " renderer=" + r + " state=" + st
                                + (st instanceof io.github.phelllo.botmanager.client.render.BotRenderState bs ? " stateTex=" + bs.texture + " slim=" + bs.slim : ""));
                    }
                }
            });
            ctx.takeScreenshot("01-bots");

            // Open the manager with the real Right Shift key and visit every tab.
            ctx.getInput().pressKey(InputConstants.KEY_RSHIFT);
            ctx.waitForScreen(BotManagerScreen.class);
            ctx.waitTicks(30);
            ctx.takeScreenshot("02-home");
            int n = 3;
            for (BotManagerScreen.Tab tab : BotManagerScreen.Tab.values()) {
                if (tab == BotManagerScreen.Tab.HOME) continue;
                ctx.runOnClient(mc -> BotManagerScreen.openTab(tab));
                ctx.waitTicks(25);
                ctx.takeScreenshot(String.format("%02d-%s", n++, tab.name().toLowerCase()));
            }
            ctx.runOnClient(mc -> mc.gui.setScreen(null));
            ctx.waitTicks(5);
            world.getServer().runOnServer(server -> {
                ServerPlayer p = server.getPlayerList().getPlayers().get(0);
                p.getInventory().setItem(0, new ItemStack(Items.GOLDEN_APPLE, 8));
                p.getInventory().setItem(1, new ItemStack(Items.IRON_SWORD));
                BotRecord r = BotManager.ownedBy(server, p.getUUID()).get(0);
                r.entity.inventory.setItem(0, new ItemStack(Items.COOKED_BEEF, 32));
                r.entity.inventory.setItem(1, new ItemStack(Items.ARROW, 64));
                r.entity.inventory.setItem(2, new ItemStack(Items.BOW));
                BotMenu.open(p, r.entity);
            });
            ctx.waitForScreen(BotInventoryScreen.class);
            ctx.waitTicks(30);
            ctx.takeScreenshot("10-bot-inventory");
        }
    }

    static void lineup(MinecraftServer server) {
        ServerPlayer p = server.getPlayerList().getPlayers().get(0);
        String[] names = {"Nova", "Blaze", "Titan", "Luna"};
        String[] skins = {"file:purple.png", "file:red.png", "", "file:purple.png"};
        ItemStack[][] gear = {
                {new ItemStack(Items.DIAMOND_HELMET), new ItemStack(Items.DIAMOND_CHESTPLATE), new ItemStack(Items.DIAMOND_LEGGINGS), new ItemStack(Items.DIAMOND_BOOTS), new ItemStack(Items.DIAMOND_SWORD), new ItemStack(Items.SHIELD)},
                {ItemStack.EMPTY, new ItemStack(Items.GOLDEN_CHESTPLATE), ItemStack.EMPTY, new ItemStack(Items.GOLDEN_BOOTS), new ItemStack(Items.BOW), ItemStack.EMPTY},
                {new ItemStack(Items.NETHERITE_HELMET), new ItemStack(Items.NETHERITE_CHESTPLATE), new ItemStack(Items.NETHERITE_LEGGINGS), new ItemStack(Items.NETHERITE_BOOTS), new ItemStack(Items.IRON_AXE), ItemStack.EMPTY},
                {ItemStack.EMPTY, ItemStack.EMPTY, ItemStack.EMPTY, ItemStack.EMPTY, new ItemStack(Items.TRIDENT), ItemStack.EMPTY}};
        EquipmentSlot[] slots = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET, EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND};
        for (int i = 0; i < 4; i++) {
            BotRecord r = BotManager.spawn(p, null);
            r.settings.set("name", names[i]);
            r.settings.set("skin", skins[i]);
            r.settings.set("combat", "PASSIVE");
            r.settings.set("autoPickup", "false");
            r.settings.set("slim", String.valueOf(i == 3));
            if (i == 3) { r.settings.set("highlight", "true"); r.settings.set("color", String.valueOf(0xEC4899)); }
            BotManager.setBehavior(r, "STAY");
            for (int s = 0; s < 6; s++) r.entity.setItemSlot(slots[s], gear[i][s].copy());
            r.entity.snapTo(p.getX() + 2.7 - i * 1.8, p.getY(), p.getZ() + 4.2, 180, 0);
            r.entity.setYHeadRot(180);
            r.entity.setYBodyRot(180);
            r.entity.applySettings();
        }
    }
}
