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
import net.minecraft.world.item.ItemStack;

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
            check(behavior.equals("IDLE"), "Follow button again turns following off, got " + behavior);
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

            // ---- 1.1: admin page, by clicking it
            ctx.getInput().pressKey(InputConstants.KEY_RSHIFT);
            ctx.waitForScreen(BotManagerScreen.class);
            ctx.runOnClient(mc -> BotManagerScreen.openTab(BotManagerScreen.Tab.ADMIN));
            ctx.waitTicks(20);
            ctx.runOnClient(mc -> ((BotManagerScreen) mc.gui.screen()).testTypePlayerName("Herobrine"));
            click(ctx, "addHate");
            check(world.getServer().computeOnServer(sv -> prefs(sv).is("Herobrine", "HATE")), "Add to hate button adds the player");
            ctx.runOnClient(mc -> ((BotManagerScreen) mc.gui.screen()).testTypePlayerName("BestFriend"));
            click(ctx, "addSafe");
            check(world.getServer().computeOnServer(sv -> prefs(sv).is("BestFriend", "SAFE")), "Add to safe button adds the player");
            ctx.waitTicks(80);
            ctx.takeScreenshot("12-admin");
            ctx.runOnClient(mc -> ((BotManagerScreen) mc.gui.screen()).testScroll(60));
            ctx.waitTicks(10);
            click(ctx, "pToggle:herobrine");
            check(world.getServer().computeOnServer(sv -> !prefs(sv).is("Herobrine", "HATE")), "ON/OFF switches a hate player off");
            click(ctx, "pToggle:herobrine");
            check(world.getServer().computeOnServer(sv -> prefs(sv).is("Herobrine", "HATE")), "ON/OFF switches a hate player back on");
            click(ctx, "pRemove:herobrine");
            check(world.getServer().computeOnServer(sv -> !prefs(sv).players().contains("herobrine")), "Remove takes the player off the list");

            // ---- retreat switch
            ctx.runOnClient(mc -> BotManagerScreen.openTab(BotManagerScreen.Tab.COMBAT));
            ctx.waitTicks(10);
            ctx.runOnClient(mc -> ((BotManagerScreen) mc.gui.screen()).testScroll(140));
            ctx.waitTicks(15);
            ctx.takeScreenshot("13-retreat-switch");
            check(world.getServer().computeOnServer(sv -> !named(sv, "Nova").settings.bool("retreat")), "Retreating is off by default");
            click(ctx, "retreat");
            check(world.getServer().computeOnServer(sv -> named(sv, "Nova").settings.bool("retreat")), "Retreat switch turns retreating on");
            click(ctx, "retreat");
            check(world.getServer().computeOnServer(sv -> !named(sv, "Nova").settings.bool("retreat")), "Retreat switch turns retreating back off");

            // ---- formation buttons
            ctx.runOnClient(mc -> BotManagerScreen.openTab(BotManagerScreen.Tab.AI));
            ctx.waitTicks(10);
            click(ctx, "natural:LIVELY");
            check(world.getServer().computeOnServer(sv -> named(sv, "Nova").settings.str("natural").equals("LIVELY")), "Natural behavior button sets Lively");
            ctx.waitTicks(15);
            ctx.takeScreenshot("ai-personality");
            click(ctx, "natural:CALM");
            check(world.getServer().computeOnServer(sv -> named(sv, "Nova").settings.str("natural").equals("CALM")), "Natural behavior button sets Calm");
            click(ctx, "aiPage1");
            ctx.waitTicks(10);
            ctx.takeScreenshot("ai-brain-top");
            ctx.runOnClient(mc -> ((BotManagerScreen) mc.gui.screen()).testScroll(420));
            ctx.waitTicks(15);
            click(ctx, "b_learn");
            check(world.getServer().computeOnServer(sv -> !named(sv, "Nova").settings.tag.getBooleanOr("learn", true)), "Brain page: the learning switch turns learning off");
            click(ctx, "b_learn");
            check(world.getServer().computeOnServer(sv -> named(sv, "Nova").settings.tag.getBooleanOr("learn", false)), "Brain page: the learning switch turns it back on");
            ctx.runOnClient(mc -> ((BotManagerScreen) mc.gui.screen()).testScroll(440));
            ctx.waitTicks(15);
            click(ctx, "b_style:GUARDED");
            check(world.getServer().computeOnServer(sv -> named(sv, "Nova").settings.str("fightStyle").equals("GUARDED")), "Brain page: fight style button");
            ctx.takeScreenshot("ai-brain-middle");
            ctx.runOnClient(mc -> ((BotManagerScreen) mc.gui.screen()).testScroll(2000));
            ctx.waitTicks(15);
            ctx.takeScreenshot("ai-brain-bottom");
            click(ctx, "brainReset");
            check(world.getServer().computeOnServer(sv -> named(sv, "Nova").settings.str("fightStyle").equals("AUTO")), "Brain page: reset restores defaults");
            ctx.runOnClient(mc -> ((BotManagerScreen) mc.gui.screen()).testScroll(0));
            ctx.waitTicks(10);
            click(ctx, "aiPage0");
            ctx.waitTicks(10);
            ctx.runOnClient(mc -> ((BotManagerScreen) mc.gui.screen()).testScroll(410));
            ctx.waitTicks(15);
            ctx.takeScreenshot("ai-commands-scrolled");
            click(ctx, "formation:V");
            check(world.getServer().computeOnServer(sv -> prefs(sv).formation().equals("V")), "Formation button selects V");
            ctx.runOnClient(mc -> mc.gui.setScreen(null));

            // Look at each formation from a camera above and in front of the player.
            double[] base = world.getServer().computeOnServer(sv -> {
                ServerPlayer p = sv.getPlayerList().getPlayers().get(0);
                for (BotRecord r : BotManager.ownedBy(sv, p.getUUID())) {
                    r.settings.set("sleep", "false");
                    BotManager.setBehavior(r, "FOLLOW");
                }
                return new double[]{p.getX(), p.getY(), p.getZ()};
            });
            for (String kind : new String[]{"V", "LINE", "CIRCLE"}) {
                world.getServer().runOnServer(sv -> prefs(sv).setFormation(kind));
                String at = base[0] + " " + base[1] + " ";
                world.getServer().runCommand("tp @p " + at + (base[2] + 10) + " 0 0");
                ctx.waitTicks(12);
                world.getServer().runCommand("tp @p " + at + (base[2] + 14) + " 0 0");
                ctx.waitTicks(260);
                double back = kind.equals("CIRCLE") ? 0 : 4;
                int[] cam = world.getServer().computeOnServer(sv -> {
                    var level = sv.overworld();
                    var stand = new net.minecraft.world.entity.decoration.ArmorStand(level, base[0] + 7, base[1] + 7, base[2] + 14 - back + 7);
                    stand.setNoGravity(true);
                    stand.setInvisible(true);
                    stand.snapTo(base[0] + 7, base[1] + 7, base[2] + 14 - back + 7, 135f, 33f);
                    stand.setYHeadRot(135f);
                    level.addFreshEntity(stand);
                    return new int[]{stand.getId()};
                });
                ctx.waitTicks(15);
                ctx.runOnClient(mc -> mc.setCameraEntity(mc.level.getEntity(cam[0])));
                ctx.waitTicks(10);
                ctx.takeScreenshot("14-formation-" + kind.toLowerCase());
                ctx.runOnClient(mc -> mc.setCameraEntity(mc.player));
                world.getServer().runOnServer(sv -> sv.overworld().getEntity(cam[0]).discard());
            }

            // ---- command wheel: hold R, point at Stay, let go
            ctx.getInput().holdKey(InputConstants.KEY_R);
            ctx.waitForScreen(io.github.phelllo.botmanager.client.gui.WheelScreen.class);
            ctx.waitTicks(10);
            double[] stay = ctx.computeOnClient(mc -> new double[]{mc.getWindow().getScreenWidth() / 2.0, mc.getWindow().getScreenHeight() * 0.78});
            ctx.getInput().setCursorPos(stay[0], stay[1] - 5);
            ctx.waitTicks(5);
            ctx.getInput().setCursorPos(stay[0], stay[1]);
            ctx.waitTicks(10);
            ctx.takeScreenshot("15-command-wheel");
            ctx.getInput().releaseKey(InputConstants.KEY_R);
            ctx.waitTicks(25);
            check(ctx.computeOnClient(mc -> mc.gui.screen() == null), "letting go of R closes the wheel");
            check(world.getServer().computeOnServer(sv -> BotManager.ownedBy(sv, sv.getPlayerList().getPlayers().get(0).getUUID())
                    .stream().allMatch(r -> r.settings.behavior().equals("STAY"))), "choosing Stay on the wheel makes every bot stay");

            // ---- 1.2: a bot bridging over a gap towards the player
            world.getServer().runCommand("time set noon");
            world.getServer().runOnServer(sv -> {
                var level = sv.overworld();
                ServerPlayer p = sv.getPlayerList().getPlayers().get(0);
                var o = p.blockPosition().offset(0, 40, -30);
                for (int x = -3; x <= 12; x++) for (int z = -2; z <= 2; z++) if (x < 2 || x > 8) level.setBlock(o.offset(x, 0, z), net.minecraft.world.level.block.Blocks.STONE.defaultBlockState(), 3);
                p.teleportTo(o.getX() + 11.5, o.getY() + 1, o.getZ() + 0.5);
                BotRecord r = named(sv, "Nova");
                BotManager.bringToOwner(r, p);
                r.entity.teleportTo(o.getX() - 1.5, o.getY() + 1, o.getZ() + 0.5);
                r.entity.inventory.setItem(0, new ItemStack(Items.COBBLESTONE, 64));
                r.settings.set("sleep", "false");
                BotManager.setBehavior(r, "FOLLOW");
            });
            ctx.waitTicks(70);
            int[] cam2 = world.getServer().computeOnServer(sv -> {
                ServerPlayer p = sv.getPlayerList().getPlayers().get(0);
                var stand = new net.minecraft.world.entity.decoration.ArmorStand(sv.overworld(), p.getX() - 5, p.getY() + 4, p.getZ() + 9);
                stand.setNoGravity(true);
                stand.setInvisible(true);
                stand.snapTo(p.getX() - 5, p.getY() + 4, p.getZ() + 9, 160f, 20f);
                stand.setYHeadRot(160f);
                sv.overworld().addFreshEntity(stand);
                return new int[]{stand.getId()};
            });
            ctx.waitTicks(10);
            ctx.runOnClient(mc -> mc.setCameraEntity(mc.level.getEntity(cam2[0])));
            ctx.waitTicks(10);
            ctx.takeScreenshot("16-bridging");
            ctx.runOnClient(mc -> mc.setCameraEntity(mc.player));

            // Rough load check: 50 bots following the player.
            world.getServer().runOnServer(sv -> {
                BotConfig.get().maxBots = 100;
                ServerPlayer p = sv.getPlayerList().getPlayers().get(0);
                while (count(sv) < 50) BotManager.setBehavior(BotManager.spawn(p, null), "FOLLOW");
            });
            ctx.waitTicks(300);
            world.getServer().runOnServer(sv -> System.out.println("CLIENTCHECK 50 bots, average server tick ms: " + sv.getAverageTickTimeNanos() / 1e6));

            ctx.runOnClient(mc -> BotManagerScreen.openTab(BotManagerScreen.Tab.HOME));
            ctx.getInput().pressKey(InputConstants.KEY_RSHIFT);
            ctx.waitForScreen(BotManagerScreen.class);
            ctx.waitTicks(30);
            click(ctx, "deleteAll");
            check(world.getServer().computeOnServer(sv -> count(sv)) == 50, "one click on Delete all deletes nothing");
            click(ctx, "deleteAll");
            check(world.getServer().computeOnServer(sv -> count(sv)) == 0, "second click on Delete all deletes the bots");

            ctx.runOnClient(mc -> BotManagerScreen.openTab(BotManagerScreen.Tab.HOME));
            ctx.waitTicks(15);
            ctx.takeScreenshot("16-welcome-empty-home");
            // ---- 1.3: NULL mode, by clicking, with a real totem pop
            world.getServer().runOnServer(sv -> {
                ServerPlayer p = sv.getPlayerList().getPlayers().get(0);
                var ground = p.level().getHeightmapPos(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, p.blockPosition());
                p.teleportTo(ground.getX() + 0.5, ground.getY(), ground.getZ() + 0.5);
                p.resetFallDistance();
                p.setHealth(p.getMaxHealth());
            });
            ctx.waitTicks(20);
            ctx.runOnClient(mc -> BotManagerScreen.openTab(BotManagerScreen.Tab.NULL));
            ctx.waitTicks(20);
            ctx.takeScreenshot("17-null-tab");
            click(ctx, "nullSpawn");
            ctx.waitTicks(10);
            check(world.getServer().computeOnServer(sv -> io.github.phelllo.botmanager.world.NullMode.soldiers(sv, sv.getPlayerList().getPlayers().get(0).getUUID()).size()) == 35, "clicking Spawn NULL army makes 35 soldiers");
            ctx.waitTicks(60);
            ctx.takeScreenshot("18-null-tab-spawned");
            ctx.getInput().pressKey(InputConstants.KEY_ESCAPE);
            ctx.waitTicks(100);
            ctx.takeScreenshot("19-null-army");
            world.getServer().runOnServer(sv -> {
                ServerPlayer p = sv.getPlayerList().getPlayers().get(0);
                p.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
                p.getInventory().clearContent();
                p.setItemInHand(net.minecraft.world.InteractionHand.OFF_HAND, io.github.phelllo.botmanager.world.NullMode.totem(p));
            });
            ctx.waitTicks(5);
            world.getServer().runOnServer(sv -> {
                ServerPlayer p = sv.getPlayerList().getPlayers().get(0);
                p.hurtServer(p.level(), p.level().damageSources().generic(), 1000f);
            });
            ctx.waitTicks(10);
            ctx.takeScreenshot("20-null-totem-popped");
            check(world.getServer().computeOnServer(sv -> io.github.phelllo.botmanager.world.NullMode.soldiers(sv, sv.getPlayerList().getPlayers().get(0).getUUID()).size()) == 0, "real totem pop kills every NULL soldier");
            check(world.getServer().computeOnServer(sv -> sv.getPlayerList().getPlayers().get(0).isAlive()), "the totem saved the leader");
            long items = world.getServer().computeOnServer(sv -> sv.getPlayerList().getPlayers().get(0).level().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,
                    sv.getPlayerList().getPlayers().get(0).getBoundingBox().inflate(60)).stream().filter(i -> i.getItem().is(net.minecraft.world.item.Items.NETHERITE_SWORD)).count());
            check(items >= 25, "soldier items are scattered on the ground: " + items);

            // ---- 1.6: appearance settings, by clicking
            ctx.getInput().pressKey(InputConstants.KEY_RSHIFT);
            ctx.waitForScreen(BotManagerScreen.class);
            ctx.runOnClient(mc -> BotManagerScreen.openTab(BotManagerScreen.Tab.SETTINGS));
            ctx.waitTicks(20);
            ctx.takeScreenshot("21-appearance-default");
            click(ctx, "theme:Ocean");
            check(ctx.computeOnClient(mc -> io.github.phelllo.botmanager.client.gui.Appearance.get().theme.equals("Ocean")), "clicking Ocean switches the theme");
            click(ctx, "style:Midnight");
            check(ctx.computeOnClient(mc -> io.github.phelllo.botmanager.client.gui.Appearance.get().style.equals("Midnight")), "clicking Midnight switches the style");
            ctx.waitTicks(10);
            ctx.takeScreenshot("22-appearance-ocean-midnight");
            click(ctx, "size:Large");
            ctx.waitTicks(10);
            ctx.takeScreenshot("23-appearance-large");
            click(ctx, "theme:Crimson");
            click(ctx, "style:Slate");
            click(ctx, "size:Small");
            ctx.waitTicks(10);
            ctx.takeScreenshot("24-appearance-crimson-slate-small");
            ctx.runOnClient(mc -> ((BotManagerScreen) mc.gui.screen()).testScroll(110));
            ctx.waitTicks(5);
            ctx.takeScreenshot("25-appearance-scrolled");
            click(ctx, "aReset");
            check(ctx.computeOnClient(mc -> io.github.phelllo.botmanager.client.gui.Appearance.get().theme.equals("Violet")
                    && io.github.phelllo.botmanager.client.gui.Appearance.get().size.equals("Normal")), "Reset appearance restores the defaults");

            // ---- 1.7: PvP tab, a real NULL raid against the player
            world.getServer().runOnServer(sv -> {
                ServerPlayer p = sv.getPlayerList().getPlayers().get(0);
                var ground = p.level().getHeightmapPos(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, p.blockPosition());
                p.teleportTo(ground.getX() + 0.5, ground.getY(), ground.getZ() + 0.5);
                p.resetFallDistance();
                p.setHealth(p.getMaxHealth());
                p.getAbilities().invulnerable = false;
                p.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.RESISTANCE, 20000, 4));
            });
            ctx.runOnClient(mc -> BotManagerScreen.openTab(BotManagerScreen.Tab.PVP));
            ctx.waitTicks(20);
            ctx.takeScreenshot("26-pvp-null-page");
            click(ctx, "pvpNull");
            ctx.waitTicks(10);
            check(world.getServer().computeOnServer(sv -> io.github.phelllo.botmanager.world.NullMode.enemies(sv, sv.getPlayerList().getPlayers().get(0).getUUID()).size()) == 35, "clicking Spawn NULL to fight me spawns 35 enemies");
            ctx.waitTicks(20);
            ctx.takeScreenshot("27-pvp-enemies-counted");
            ctx.getInput().pressKey(InputConstants.KEY_ESCAPE);
            double startDist = world.getServer().computeOnServer(sv -> {
                ServerPlayer p = sv.getPlayerList().getPlayers().get(0);
                return io.github.phelllo.botmanager.world.NullMode.enemies(sv, p.getUUID()).stream().mapToDouble(r -> r.entity.distanceTo(p)).min().orElse(999);
            });
            String startLine = world.getServer().computeOnServer(sv -> {
                ServerPlayer p = sv.getPlayerList().getPlayers().get(0);
                var list = io.github.phelllo.botmanager.world.NullMode.enemies(sv, p.getUUID());
                return "PVPCHECK start: avg=" + (int) list.stream().mapToDouble(r -> r.entity.distanceTo(p)).average().orElse(0)
                        + " within10=" + list.stream().filter(r -> r.entity.distanceTo(p) < 10).count();
            });
            System.out.println(startLine);
            for (int i = 0; i < 10; i++) {
                ctx.waitTicks(50);
                String line = world.getServer().computeOnServer(sv -> {
                    ServerPlayer p = sv.getPlayerList().getPlayers().get(0);
                    var list = io.github.phelllo.botmanager.world.NullMode.enemies(sv, p.getUUID());
                    double nearest = list.stream().mapToDouble(r -> r.entity.distanceTo(p)).min().orElse(999);
                    var cmd = list.stream().filter(r -> r.settings.str("nullRole").equals("COMMANDER")).findFirst().orElse(null);
                    return "PVPCHECK nearest=" + (int) nearest + " avg=" + (int) list.stream().mapToDouble(r -> r.entity.distanceTo(p)).average().orElse(0) + " alive=" + list.size() + (cmd == null || cmd.entity == null ? "" : " commanderY=" + (int) cmd.entity.getY() + " playerY=" + (int) p.getY()
                            + " flying=" + cmd.entity.isFallFlying() + " peak=" + (int) cmd.entity.brain.elytraPeak() + " dives=" + cmd.entity.brain.elytraDives() + " status=" + cmd.entity.brain.status());
                });
                System.out.println(line);
                if (i == 2) ctx.takeScreenshot("28-pvp-raid-approaching");
            }
            ctx.takeScreenshot("29-pvp-raid-arrived");
            double endDist = world.getServer().computeOnServer(sv -> {
                ServerPlayer p = sv.getPlayerList().getPlayers().get(0);
                return io.github.phelllo.botmanager.world.NullMode.enemies(sv, p.getUUID()).stream().mapToDouble(r -> r.entity.distanceTo(p)).min().orElse(999);
            });
            check(endDist < startDist - 8 || endDist < 6, "the raid closes in on the player: from " + startDist + " to " + endDist);
            world.getServer().runOnServer(sv -> io.github.phelllo.botmanager.net.BotActions.run(sv.getPlayerList().getPlayers().get(0), named("pvpClear")));
            ctx.waitTicks(10);
            check(world.getServer().computeOnServer(sv -> io.github.phelllo.botmanager.world.NullMode.enemies(sv, sv.getPlayerList().getPlayers().get(0).getUUID()).size()) == 0, "enemies removed");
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

    static io.github.phelllo.botmanager.world.OwnerPrefs prefs(MinecraftServer server) {
        return BotManager.data(server).prefs(server.getPlayerList().getPlayers().get(0).getUUID());
    }

    private static net.minecraft.nbt.CompoundTag named(String action) {
        net.minecraft.nbt.CompoundTag t = new net.minecraft.nbt.CompoundTag();
        t.putString("action", action);
        return t;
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
