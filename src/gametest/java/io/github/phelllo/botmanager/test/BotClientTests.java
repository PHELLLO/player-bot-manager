package io.github.phelllo.botmanager.test;

import io.github.phelllo.botmanager.config.BotConfig;
import io.github.phelllo.botmanager.world.BotManager;
import io.github.phelllo.botmanager.world.BotRecord;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.world.TestWorldSave;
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

        TestWorldSave save;
        try (TestSingleplayerContext world = ctx.worldBuilder().create()) {
            save = world.getWorldSave();
            ctx.waitTicks(40);
            world.getServer().runCommand("time set noon");
            world.getServer().runCommand("tp @a ~ ~ ~ 0 12");
            ctx.waitTicks(10);
            world.getServer().runOnServer(BotClientTests::lineup);
            ctx.waitTicks(100);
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
            // Press the real buttons with the mouse and check what the server did.
            String nova = world.getServer().computeOnServer(sv -> named(sv, "Nova").id.toString());
            ctx.runOnClient(mc -> BotManagerScreen.openTab(BotManagerScreen.Tab.HOME));
            ctx.waitTicks(10);
            click(ctx, "anger:" + nova);
            boolean angerAfter = world.getServer().computeOnServer(sv -> named(sv, "Nova").settings.bool("anger"));
            check(!angerAfter, "Anger button turns anger off");
            click(ctx, "follow:" + nova);
            String behavior = world.getServer().computeOnServer(sv -> named(sv, "Nova").settings.str("behavior"));
            check(behavior.equals("FOLLOW"), "Follow button sets FOLLOW, got " + behavior);
            click(ctx, "follow:" + nova);
            behavior = world.getServer().computeOnServer(sv -> named(sv, "Nova").settings.str("behavior"));
            check(behavior.equals("STAY"), "Follow button again sets STAY, got " + behavior);
            click(ctx, "spawn");
            check(world.getServer().computeOnServer(sv -> count(sv)) == 5, "Spawn button adds a bot");
            click(ctx, "inv:" + nova);
            ctx.waitForScreen(BotInventoryScreen.class);
            ctx.runOnClient(mc -> mc.player.closeContainer());
            ctx.waitTicks(10);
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
            ctx.runOnClient(mc -> mc.player.closeContainer());
            ctx.waitTicks(20);
        }

        // Leave the world completely, then open the same save again.
        try (TestSingleplayerContext world = save.open()) {
            ctx.waitTicks(120);
            world.getServer().runOnServer(sv -> {
                check(count(sv) == 5, "5 bot records after reopening, got " + count(sv));
                int entities = 0;
                for (net.minecraft.world.entity.Entity e : sv.overworld().getAllEntities())
                    if (e instanceof io.github.phelllo.botmanager.entity.BotEntity) entities++;
                check(entities == 5, "exactly 5 bot entities after reopening, got " + entities);
                BotRecord r = named(sv, "Nova");
                check(r.entity != null, "Nova is back in the world");
                check(r.entity.getItemBySlot(EquipmentSlot.HEAD).is(Items.DIAMOND_HELMET), "Nova kept her helmet");
                check(r.settings.str("skin").equals("file:purple.png"), "Nova kept her skin");
                check(!r.settings.bool("anger"), "Nova kept anger off");
            });
            System.out.println("CLIENTCHECK ok: bots survived closing and reopening the world");
            ctx.takeScreenshot("11-after-reopen");

            // Sleeping: a bed next to Nova, at night.
            world.getServer().runOnServer(sv -> {
                BotRecord r = named(sv, "Nova");
                var level = sv.overworld();
                var foot = r.entity.blockPosition().east();
                var bed = net.minecraft.world.level.block.Blocks.BED.red().defaultBlockState()
                        .setValue(net.minecraft.world.level.block.BedBlock.FACING, net.minecraft.core.Direction.EAST);
                level.setBlock(foot, bed, 18);
                level.setBlock(foot.east(), bed.setValue(net.minecraft.world.level.block.BedBlock.PART, net.minecraft.world.level.block.state.properties.BedPart.HEAD), 18);
                r.settings.set("sleep", "true");
            });
            world.getServer().runCommand("time set midnight");
            ctx.waitTicks(400);
            world.getServer().runOnServer(sv -> check(named(sv, "Nova").entity.isSleeping(), "Nova sleeps in a bed at night"));
            world.getServer().runCommand("time set noon");
            ctx.waitTicks(80);
            world.getServer().runOnServer(sv -> check(!named(sv, "Nova").entity.isSleeping(), "Nova gets up in the morning"));

            // A skin downloaded from a URL.
            String url = "url:https://raw.githubusercontent.com/PHELLLO/player-bot-manager/dev/src/gametest/resources/red.png";
            ctx.runOnClient(mc -> io.github.phelllo.botmanager.client.skin.SkinManager.texture(url));
            ctx.waitTicks(200);
            String skinStatus = ctx.computeOnClient(mc -> io.github.phelllo.botmanager.client.skin.SkinManager.status(url));
            check(skinStatus.equals("Skin loaded"), "skin from a URL loads, got: " + skinStatus);

            // Rough load check: 50 bots following the player.
            world.getServer().runOnServer(sv -> {
                BotConfig.get().maxBots = 100;
                ServerPlayer p = sv.getPlayerList().getPlayers().get(0);
                while (count(sv) < 50) BotManager.setBehavior(BotManager.spawn(p, null), "FOLLOW");
            });
            ctx.waitTicks(300);
            world.getServer().runOnServer(sv -> System.out.println("CLIENTCHECK 50 bots, average server tick ms: " + sv.getAverageTickTimeNanos() / 1e6));

            ctx.getInput().pressKey(InputConstants.KEY_RSHIFT);
            ctx.waitForScreen(BotManagerScreen.class);
            ctx.waitTicks(30);
            click(ctx, "deleteAll");
            check(world.getServer().computeOnServer(sv -> count(sv)) == 50, "one click on Delete all deletes nothing");
            click(ctx, "deleteAll");
            check(world.getServer().computeOnServer(sv -> count(sv)) == 0, "second click on Delete all deletes the bots");
        }
    }

    static void click(ClientGameTestContext ctx, String id) {
        double[] at = ctx.computeOnClient(mc -> {
            int[] c = mc.gui.screen() instanceof BotManagerScreen s ? s.controlCenter(id) : null;
            if (c == null) throw new AssertionError("no visible button " + id);
            var w = mc.getWindow();
            System.out.println("CLIENTCHECK " + id + " at " + c[0] + "," + c[1] + " screen " + w.getScreenWidth() + "x" + w.getScreenHeight() + " scaled " + w.getGuiScaledWidth() + "x" + w.getGuiScaledHeight() + " scale " + w.getGuiScale());
            return new double[]{c[0] * (double) w.getScreenWidth() / w.getGuiScaledWidth(), c[1] * (double) w.getScreenHeight() / w.getGuiScaledHeight()};
        });
        ctx.getInput().setCursorPos(at[0], at[1]);
        ctx.waitTicks(3);
        ctx.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
        ctx.waitTicks(15);
        System.out.println("CLIENTCHECK clicked " + id);
    }

    static void check(boolean ok, String what) {
        if (!ok) throw new AssertionError(what);
        System.out.println("CLIENTCHECK ok: " + what);
    }

    static BotRecord named(MinecraftServer server, String name) {
        ServerPlayer p = server.getPlayerList().getPlayers().get(0);
        for (BotRecord r : BotManager.ownedBy(server, p.getUUID()))
            if (r.settings.str("name").equals(name)) return r;
        throw new AssertionError("no bot named " + name);
    }

    static int count(MinecraftServer server) {
        return BotManager.ownedBy(server, server.getPlayerList().getPlayers().get(0).getUUID()).size();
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
