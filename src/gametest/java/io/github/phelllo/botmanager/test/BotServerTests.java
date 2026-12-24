package io.github.phelllo.botmanager.test;

import io.github.phelllo.botmanager.combat.BotTargeting;
import io.github.phelllo.botmanager.config.BotConfig;
import io.github.phelllo.botmanager.entity.BotEntity;
import io.github.phelllo.botmanager.inventory.BotGear;
import io.github.phelllo.botmanager.inventory.BotMenu;
import io.github.phelllo.botmanager.net.BotActions;
import io.github.phelllo.botmanager.preset.PresetManager;
import io.github.phelllo.botmanager.team.BotTeam;
import io.github.phelllo.botmanager.world.BotManager;
import io.github.phelllo.botmanager.world.BotRecord;
import io.github.phelllo.botmanager.world.BotWorldData;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

public class BotServerTests {
    // ---------- helpers
    private void floor(GameTestHelper h) {
        BotConfig.get().maxBots = 5000;
        BotConfig.get().respawnDelaySeconds = 1;
        for (int x = 0; x < 8; x++) for (int z = 0; z < 8; z++) h.setBlock(x, 1, z, Blocks.STONE);
    }

    private ServerPlayer owner(GameTestHelper h) {
        ServerPlayer p = h.makeMockServerPlayerInLevel();
        Vec3 at = h.absoluteVec(new Vec3(6.5, 2, 6.5));
        p.teleportTo(at.x, at.y, at.z);
        return p;
    }

    private BotEntity bot(GameTestHelper h, ServerPlayer owner, String behavior, String combat) {
        BotRecord r = BotManager.spawn(owner, null);
        check(h, r != null && r.entity != null, "spawn failed");
        r.settings.set("combat", combat);
        r.settings.set("range", "7");
        r.settings.set("anger", "false");
        BotManager.setBehavior(r, behavior);
        Vec3 at = h.absoluteVec(new Vec3(1.5, 2, 1.5));
        r.entity.snapTo(at.x, at.y, at.z);
        return r.entity;
    }

    private Mob dummy(GameTestHelper h, int x, int z) {
        Mob m = h.spawnWithNoFreeWill(EntityTypes.HUSK, new BlockPos(x, 2, z));
        m.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
        return m;
    }

    private void check(GameTestHelper h, boolean ok, String what) {
        if (!ok) h.fail(Component.literal(what));
    }

    private String act(ServerPlayer p, BotRecord r, String action, String value, String key) {
        CompoundTag t = new CompoundTag();
        t.putString("action", action);
        t.putString("value", value);
        t.putString("key", key);
        if (r != null) t.putString("bot", r.id.toString());
        return BotActions.run(p, t);
    }

    private String act(ServerPlayer p, BotRecord r, String action, String value) {
        CompoundTag t = new CompoundTag();
        t.putString("action", action);
        t.putString("value", value);
        if (r != null) t.putString("bot", r.id.toString());
        return BotActions.run(p, t);
    }

    private Item item(String id) {
        return BuiltInRegistries.ITEM.getValue(Identifier.withDefaultNamespace(id));
    }

    private int count(BotEntity b, Item i) {
        int n = 0;
        for (int s = 0; s < BotEntity.INVENTORY_SIZE; s++) if (b.inventory.getItem(s).is(i)) n += b.inventory.getItem(s).getCount();
        for (EquipmentSlot s : EquipmentSlot.values()) if (b.getItemBySlot(s).is(i)) n += b.getItemBySlot(s).getCount();
        return n;
    }

    // ---------- spawning and customization
    @GameTest(maxTicks = 300)
    public void spawnsRealEntitiesWithUniqueNames(GameTestHelper h) {
        floor(h);
        ServerPlayer p = owner(h);
        BotEntity a = bot(h, p, "STAY", "PASSIVE"), b = bot(h, p, "STAY", "PASSIVE"), c = bot(h, p, "STAY", "PASSIVE");
        check(h, a != b && b != c && h.getLevel().getEntity(a.getId()) == a, "not real independent entities");
        check(h, !a.record().settings.name().equals(b.record().settings.name()) && !b.record().settings.name().equals(c.record().settings.name()), "names not unique");
        h.succeed();
    }

    @GameTest(maxTicks = 300)
    public void botLimitIsEnforced(GameTestHelper h) {
        floor(h);
        ServerPlayer p = owner(h);
        int old = BotConfig.get().maxBots;
        BotConfig.get().maxBots = 1;
        bot0(p);
        BotRecord over = BotManager.spawn(p, null);
        BotConfig.get().maxBots = old;
        check(h, over == null, "limit ignored");
        h.succeed();
    }

    private void bot0(ServerPlayer p) {
        int old = BotConfig.get().maxBots;
        BotConfig.get().maxBots = 5000;
        BotManager.spawn(p, null);
        BotConfig.get().maxBots = old;
    }

    @GameTest(maxTicks = 300)
    public void customizationAppliesLive(GameTestHelper h) {
        floor(h);
        ServerPlayer p = owner(h);
        BotEntity b = bot(h, p, "STAY", "PASSIVE");
        BotRecord r = b.record();
        String[][] edits = {{"name", "Steve The Great"}, {"skin", "file:test.png"}, {"color", "65280"}, {"slim", "true"},
                {"highlight", "true"}, {"maxHealth", "60"}, {"speed", "0.45"}, {"damage", "9"}, {"range", "22"}};
        for (String[] e : edits) {
            CompoundTag t = new CompoundTag();
            t.putString("action", "set"); t.putString("bot", r.id.toString()); t.putString("key", e[0]); t.putString("value", e[1]);
            check(h, BotActions.run(p, t).isEmpty(), "edit rejected: " + e[0]);
        }
        check(h, b.getName().getString().equals("Steve The Great"), "name tag");
        check(h, b.skin().equals("file:test.png") && b.slim(), "skin");
        check(h, b.color() == 65280 && b.highlighted() && b.isCurrentlyGlowing(), "color/highlight");
        check(h, b.getMaxHealth() == 60 && b.getHealth() == 60, "health");
        check(h, b.getAttributeBaseValue(Attributes.MOVEMENT_SPEED) == 0.45, "speed");
        check(h, b.getAttributeBaseValue(Attributes.ATTACK_DAMAGE) == 9, "damage");
        check(h, !r.settings.set("team", "hax") && !r.settings.set("speed", "NaN"), "bad input accepted");
        r.settings.set("nametag", "false");
        b.applySettings();
        check(h, !b.isCustomNameVisible(), "name tag toggle");
        h.succeed();
    }

    @GameTest(maxTicks = 300)
    public void otherPlayersCannotControlMyBot(GameTestHelper h) {
        floor(h);
        ServerPlayer p = owner(h);
        BotEntity b = bot(h, p, "STAY", "PASSIVE");
        ServerPlayer stranger = owner(h);
        act(stranger, b.record(), "delete", "");
        check(h, BotManager.data(h.getLevel().getServer()).bots.containsKey(b.record().id), "stranger deleted the bot");
        h.succeed();
    }

    // ---------- armor, weapons, inventory
    @GameTest(maxTicks = 300)
    public void everyArmorTypeAutoEquips(GameTestHelper h) {
        floor(h);
        BotEntity b = bot(h, owner(h), "STAY", "PASSIVE");
        String[] parts = {"helmet", "chestplate", "leggings", "boots"};
        for (String mat : new String[]{"leather", "chainmail", "iron", "golden", "diamond", "netherite"}) {
            b.takeEverything();
            for (int i = 0; i < 4; i++) {
                Item it = item(mat + "_" + parts[i]);
                check(h, it != Items.AIR, "unknown " + mat + parts[i]);
                b.inventory.setItem(i, new ItemStack(it));
            }
            BotGear.autoEquip(b);
            for (int i = 0; i < 4; i++) check(h, b.getItemBySlot(BotMenu.EQUIPMENT[i]).is(item(mat + "_" + parts[i])), mat + " " + parts[i] + " not equipped");
        }
        b.takeEverything();
        b.inventory.setItem(0, new ItemStack(Items.TURTLE_HELMET));
        BotGear.autoEquip(b);
        check(h, b.getItemBySlot(EquipmentSlot.HEAD).is(Items.TURTLE_HELMET), "turtle shell not equipped");
        h.succeed();
    }

    @GameTest(maxTicks = 300)
    public void replacesWeakerArmorOnly(GameTestHelper h) {
        floor(h);
        BotEntity b = bot(h, owner(h), "STAY", "PASSIVE");
        b.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.LEATHER_CHESTPLATE));
        b.inventory.setItem(0, new ItemStack(Items.DIAMOND_CHESTPLATE));
        BotGear.autoEquip(b);
        check(h, b.getItemBySlot(EquipmentSlot.CHEST).is(Items.DIAMOND_CHESTPLATE), "did not upgrade");
        check(h, b.inventory.getItem(0).is(Items.LEATHER_CHESTPLATE), "old armor lost");
        BotGear.autoEquip(b);
        check(h, b.getItemBySlot(EquipmentSlot.CHEST).is(Items.DIAMOND_CHESTPLATE) && count(b, Items.LEATHER_CHESTPLATE) == 1, "downgraded or duplicated");
        h.succeed();
    }

    @GameTest(maxTicks = 300)
    public void armorProtectsAndWearsOut(GameTestHelper h) {
        floor(h);
        BotEntity b = bot(h, owner(h), "STAY", "PASSIVE");
        Mob attacker = dummy(h, 6, 1);
        b.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.DIAMOND_CHESTPLATE));
        h.runAfterDelay(5, () -> {
            b.hurtServer(h.getLevel(), h.getLevel().damageSources().mobAttack(attacker), 10);
            float lost = b.getMaxHealth() - b.getHealth();
            check(h, lost > 0 && lost < 9.5f, "armor gave no protection, lost " + lost);
            check(h, b.getItemBySlot(EquipmentSlot.CHEST).getDamageValue() > 0, "armor took no durability damage");
            h.succeed();
        });
    }

    @GameTest(maxTicks = 200)
    public void picksUpGear(GameTestHelper h) {
        floor(h);
        BotEntity b = bot(h, owner(h), "IDLE", "PASSIVE");
        ItemEntity drop = h.spawnItem(Items.IRON_SWORD, new Vec3(4.5, 2, 1.5));
        drop.setNoPickUpDelay();
        h.succeedWhen(() -> check(h, count(b, Items.IRON_SWORD) == 1 && !drop.isAlive(), "sword not collected"));
    }

    @GameTest(maxTicks = 300)
    public void pickupOffLeavesItems(GameTestHelper h) {
        floor(h);
        BotEntity b = bot(h, owner(h), "IDLE", "PASSIVE");
        b.record().settings.set("autoPickup", "false");
        ItemEntity drop = h.spawnItem(Items.IRON_SWORD, new Vec3(2.0, 2, 1.5));
        drop.setNoPickUpDelay();
        h.runAfterDelay(60, () -> {
            check(h, count(b, Items.IRON_SWORD) == 0, "picked up while disabled");
            drop.discard();
            h.succeed();
        });
    }

    @GameTest(maxTicks = 200)
    public void lootCollectorTakesAnything(GameTestHelper h) {
        floor(h);
        BotEntity b = bot(h, owner(h), "IDLE", "PASSIVE");
        b.record().settings.set("loot", "true");
        h.spawnItem(Items.DIRT, new Vec3(3.5, 2, 1.5)).setNoPickUpDelay();
        h.succeedWhen(() -> check(h, count(b, Items.DIRT) == 1, "dirt not collected"));
    }

    @GameTest(maxTicks = 300)
    public void menuTransfersWithoutLoss(GameTestHelper h) {
        floor(h);
        ServerPlayer p = owner(h);
        p.getInventory().clearContent();
        BotEntity b = bot(h, p, "STAY", "PASSIVE");
        BotMenu menu = new BotMenu(77, p.getInventory(), b);
        int hotbar0 = menu.slots.size() - 9;
        p.getInventory().setItem(0, new ItemStack(Items.BREAD, 40));
        menu.clicked(hotbar0, 0, ContainerInput.QUICK_MOVE, p);
        check(h, count(b, Items.BREAD) == 40 && p.getInventory().getItem(0).isEmpty(), "shift-click into bot");
        menu.clicked(BotMenu.BOT_START, 1, ContainerInput.PICKUP, p);
        check(h, menu.getCarried().getCount() == 20 && count(b, Items.BREAD) == 20, "split stack");
        menu.clicked(BotMenu.BOT_START, 0, ContainerInput.PICKUP, p);
        check(h, menu.getCarried().isEmpty() && count(b, Items.BREAD) == 40, "re-stack");
        p.getInventory().setItem(0, new ItemStack(Items.IRON_HELMET));
        menu.clicked(hotbar0, 0, ContainerInput.QUICK_MOVE, p);
        check(h, b.getItemBySlot(EquipmentSlot.HEAD).is(Items.IRON_HELMET), "shift-click armor to slot");
        check(h, !menu.getSlot(0).mayPlace(new ItemStack(Items.IRON_BOOTS)), "boots allowed in helmet slot");
        menu.clicked(0, 0, ContainerInput.QUICK_MOVE, p);
        check(h, b.getItemBySlot(EquipmentSlot.HEAD).isEmpty() && p.getInventory().countItem(Items.IRON_HELMET) == 1, "take armor back");
        menu.removed(p);
        check(h, b.viewers == 0, "viewer count leaked");
        h.succeed();
    }

    @GameTest(maxTicks = 300)
    public void manualHoldSwitchesWeapon(GameTestHelper h) {
        floor(h);
        ServerPlayer p = owner(h);
        BotEntity b = bot(h, p, "STAY", "PASSIVE");
        b.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.WOODEN_SWORD));
        b.inventory.setItem(3, new ItemStack(Items.DIAMOND_AXE));
        CompoundTag t = new CompoundTag();
        t.putString("action", "hold"); t.putString("bot", b.record().id.toString()); t.putInt("slot", 3);
        BotActions.run(p, t);
        check(h, b.getMainHandItem().is(Items.DIAMOND_AXE) && b.inventory.getItem(3).is(Items.WOODEN_SWORD), "weapon not switched");
        check(h, b.record().settings.str("weapon").equals("MANUAL"), "not set to manual");
        h.succeed();
    }

    // ---------- combat
    private void fightWith(GameTestHelper h, ItemStack weapon, String pref, int x, int z, Item mustKeep) {
        floor(h);
        BotEntity b = bot(h, owner(h), "STAY", "AGGRESSIVE");
        b.record().settings.set("weapon", pref);
        b.record().settings.set("range", "12");
        b.inventory.setItem(5, weapon);
        b.inventory.setItem(6, new ItemStack(Items.ARROW, 32));
        Mob m = dummy(h, x, z);
        float start = m.getHealth();
        h.succeedWhen(() -> {
            check(h, m.getHealth() < start || !m.isAlive(), "target unharmed");
            check(h, b.getMainHandItem().is(mustKeep), "expected weapon not in hand: " + b.getMainHandItem());
            m.discard();
        });
    }

    @GameTest(maxTicks = 300)
    public void swordCombat(GameTestHelper h) { fightWith(h, new ItemStack(Items.DIAMOND_SWORD), "AUTO", 2, 2, Items.DIAMOND_SWORD); }

    @GameTest(maxTicks = 300)
    public void axeCombat(GameTestHelper h) { fightWith(h, new ItemStack(Items.IRON_AXE), "AXE", 2, 2, Items.IRON_AXE); }

    @GameTest(maxTicks = 400)
    public void bowCombat(GameTestHelper h) { fightWith(h, new ItemStack(Items.BOW), "BOW", 7, 3, Items.BOW); }

    @GameTest(maxTicks = 400)
    public void crossbowCombat(GameTestHelper h) { fightWith(h, new ItemStack(Items.CROSSBOW), "CROSSBOW", 7, 3, Items.CROSSBOW); }

    @GameTest(maxTicks = 400)
    public void tridentCombat(GameTestHelper h) { fightWith(h, new ItemStack(Items.TRIDENT), "TRIDENT", 7, 3, Items.TRIDENT); }

    @GameTest(maxTicks = 300)
    public void shieldGoesToOffhand(GameTestHelper h) {
        floor(h);
        BotEntity b = bot(h, owner(h), "STAY", "PASSIVE");
        b.inventory.setItem(0, new ItemStack(Items.SHIELD));
        BotGear.autoEquip(b);
        check(h, b.getOffhandItem().is(Items.SHIELD), "shield not equipped");
        h.succeed();
    }

    @GameTest(maxTicks = 300)
    public void raisesShieldInMelee(GameTestHelper h) {
        floor(h);
        BotEntity b = bot(h, owner(h), "STAY", "AGGRESSIVE");
        b.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.SHIELD));
        b.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_AXE));
        Mob m = dummy(h, 2, 2);
        m.getAttribute(Attributes.MAX_HEALTH).setBaseValue(500);
        m.setHealth(500);
        m.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1);
        h.succeedWhen(() -> {
            check(h, b.isUsingItem() && b.getUseItem().is(Items.SHIELD), "shield never raised");
            m.discard();
        });
    }

    @GameTest(maxTicks = 300)
    public void passiveDoesNotAttack(GameTestHelper h) {
        floor(h);
        BotEntity b = bot(h, owner(h), "STAY", "PASSIVE");
        Mob m = dummy(h, 2, 2);
        h.runAfterDelay(80, () -> {
            check(h, m.getHealth() == m.getMaxHealth() && b.brain.target() == null, "passive bot attacked");
            m.discard();
            h.succeed();
        });
    }

    @GameTest(maxTicks = 300)
    public void defensiveAttacksOwnersAttacker(GameTestHelper h) {
        floor(h);
        ServerPlayer p = owner(h);
        BotEntity b = bot(h, p, "STAY", "DEFENSIVE");
        Mob bystander = dummy(h, 6, 1);
        Mob culprit = dummy(h, 2, 2);
        BotManager.onDamage(p, culprit, 2);
        h.succeedWhen(() -> {
            check(h, b.brain.target() == culprit || !culprit.isAlive(), "attacker of owner not targeted");
            check(h, bystander.getHealth() == bystander.getMaxHealth(), "attacked a bystander");
            culprit.discard();
            bystander.discard();
        });
    }

    @GameTest(maxTicks = 300)
    public void angerWorksEvenWhenPassive(GameTestHelper h) {
        floor(h);
        ServerPlayer p = owner(h);
        BotEntity b = bot(h, p, "STAY", "PASSIVE");
        b.record().settings.set("anger", "true");
        Mob culprit = dummy(h, 2, 2);
        BotManager.onDamage(p, culprit, 2);
        h.succeedWhen(() -> {
            check(h, b.brain.target() == culprit, "anger did not trigger");
            culprit.discard();
        });
    }

    @GameTest(maxTicks = 300)
    public void damageEventIdentifiesAttacker(GameTestHelper h) {
        floor(h);
        BotEntity b = bot(h, owner(h), "STAY", "PASSIVE");
        Mob culprit = dummy(h, 6, 1);
        h.runAfterDelay(5, () -> {
            b.hurtServer(h.getLevel(), h.getLevel().damageSources().mobAttack(culprit), 3);
            check(h, BotManager.attackerOf(b.record().id, h.getLevel()) == culprit, "attacker not recorded");
            check(h, b.record().damageReceived > 0, "damage received not counted");
            culprit.discard();
            h.succeed();
        });
    }

    @GameTest(maxTicks = 300)
    public void bodyguardEngagesThreatNearOwner(GameTestHelper h) {
        floor(h);
        BotEntity b = bot(h, owner(h), "STAY", "BODYGUARD");
        Mob m = dummy(h, 5, 5);
        h.succeedWhen(() -> {
            check(h, b.brain.target() == m, "bodyguard ignored threat");
            m.discard();
        });
    }

    @GameTest(maxTicks = 300)
    public void neverTargetsOwnerOrFriendlyBots(GameTestHelper h) {
        floor(h);
        ServerPlayer p = owner(h);
        p.setGameMode(GameType.SURVIVAL);
        BotEntity a = bot(h, p, "STAY", "AGGRESSIVE"), b = bot(h, p, "STAY", "AGGRESSIVE");
        check(h, !BotTargeting.valid(a, p), "owner is a valid target");
        check(h, !BotTargeting.valid(a, b), "friendly bot is a valid target");
        check(h, !BotManager.allowDamage(b, a) && !BotManager.allowDamage(p, a), "friendly damage not blocked");
        h.succeed();
    }

    @GameTest(maxTicks = 300)
    public void retreatsWhenCritical(GameTestHelper h) {
        floor(h);
        BotEntity b = bot(h, owner(h), "IDLE", "AGGRESSIVE");
        b.record().settings.set("retreat", "true");
        Mob m = dummy(h, 3, 3);
        h.runAfterDelay(5, () -> b.setHealth(3));
        h.succeedWhen(() -> {
            check(h, b.brain.status().equals("Retreating"), "status was " + b.brain.status());
            m.discard();
        });
    }

    @GameTest(maxTicks = 300)
    public void killsAreCounted(GameTestHelper h) {
        floor(h);
        BotEntity b = bot(h, owner(h), "STAY", "AGGRESSIVE");
        b.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.NETHERITE_SWORD));
        Mob m = dummy(h, 2, 2);
        m.setHealth(2);
        h.succeedWhen(() -> check(h, b.record().kills == 1 && b.record().damageDealt > 0, "kill not counted"));
    }

    // ---------- commands and movement
    @GameTest(maxTicks = 300)
    public void followsOwner(GameTestHelper h) {
        floor(h);
        ServerPlayer p = owner(h);
        BotEntity b = bot(h, p, "FOLLOW", "PASSIVE");
        b.record().settings.set("followDist", "3");
        check(h, b.distanceTo(p) > 5, "test setup");
        h.succeedWhen(() -> check(h, b.distanceTo(p) < 4, "did not reach owner, dist " + b.distanceTo(p)));
    }

    @GameTest(maxTicks = 400)
    public void navigatesAroundWall(GameTestHelper h) {
        floor(h);
        for (int z = 0; z < 6; z++) for (int y = 2; y < 5; y++) h.setBlock(4, y, z, Blocks.STONE);
        ServerPlayer p = owner(h);
        Vec3 at = h.absoluteVec(new Vec3(7.5, 2, 1.5));
        p.teleportTo(at.x, at.y, at.z);
        BotEntity b = bot(h, p, "FOLLOW", "PASSIVE");
        b.record().settings.set("followDist", "2");
        h.succeedWhen(() -> check(h, b.position().distanceTo(at) < 3, "stuck behind wall, dist " + b.position().distanceTo(at)));
    }

    @GameTest(maxTicks = 500)
    public void climbsStairsAndSlabs(GameTestHelper h) {
        floor(h);
        h.setBlock(3, 2, 3, Blocks.OAK_SLAB);
        for (int z = 0; z < 8; z++) {
            h.setBlock(4, 2, z, Blocks.STONE_STAIRS.defaultBlockState().setValue(net.minecraft.world.level.block.StairBlock.FACING, net.minecraft.core.Direction.EAST));
            h.setBlock(5, 2, z, Blocks.STONE);
            h.setBlock(5, 3, z, Blocks.STONE_STAIRS.defaultBlockState().setValue(net.minecraft.world.level.block.StairBlock.FACING, net.minecraft.core.Direction.EAST));
            h.setBlock(6, 2, z, Blocks.STONE);
            h.setBlock(6, 3, z, Blocks.STONE);
        }
        ServerPlayer p = owner(h);
        Vec3 at = h.absoluteVec(new Vec3(6.5, 4, 3.5));
        p.teleportTo(at.x, at.y, at.z);
        BotEntity b = bot(h, p, "FOLLOW", "PASSIVE");
        b.record().settings.set("followDist", "2");
        h.succeedWhen(() -> check(h, b.position().distanceTo(at) < 3, "did not climb stairs, dist " + b.position().distanceTo(at)));
    }

    @GameTest(maxTicks = 500)
    public void getsAroundFence(GameTestHelper h) {
        floor(h);
        for (int z = 0; z < 8; z++) h.setBlock(4, 2, z, Blocks.OAK_FENCE);
        h.setBlock(4, 2, 7, Blocks.AIR);
        h.setBlock(4, 2, 6, Blocks.AIR);
        ServerPlayer p = owner(h);
        Vec3 at = h.absoluteVec(new Vec3(7.5, 2, 1.5));
        p.teleportTo(at.x, at.y, at.z);
        BotEntity b = bot(h, p, "FOLLOW", "PASSIVE");
        b.record().settings.set("followDist", "2");
        h.succeedWhen(() -> check(h, b.position().distanceTo(at) < 3, "stuck at fence, dist " + b.position().distanceTo(at)));
    }

    @GameTest(maxTicks = 100)
    public void shieldToggleRespected(GameTestHelper h) {
        floor(h);
        ServerPlayer p = owner(h);
        BotEntity b = bot(h, p, "STAY", "AGGRESSIVE");
        check(h, b.record().settings.bool("shield"), "shield should default on");
        b.record().settings.set("shield", "false");
        b.setItemSlot(net.minecraft.world.entity.EquipmentSlot.OFFHAND, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.SHIELD));
        check(h, !b.record().settings.bool("shield"), "toggle not stored");
        h.succeed();
    }

    @GameTest(maxTicks = 400)
    public void jumpsUpOneBlock(GameTestHelper h) {
        floor(h);
        for (int x = 4; x < 8; x++) for (int z = 0; z < 8; z++) h.setBlock(x, 2, z, Blocks.STONE);
        ServerPlayer p = owner(h);
        Vec3 at = h.absoluteVec(new Vec3(7.5, 3, 1.5));
        p.teleportTo(at.x, at.y, at.z);
        BotEntity b = bot(h, p, "FOLLOW", "PASSIVE");
        b.record().settings.set("followDist", "2");
        double top = h.absoluteVec(new Vec3(0, 3, 0)).y;
        h.succeedWhen(() -> check(h, b.getY() >= top - 0.05 && b.onGround(), "did not get up the step, y " + b.getY()));
    }

    @GameTest(maxTicks = 300)
    public void sprintsWhenFarBehind(GameTestHelper h) {
        floor(h);
        ServerPlayer p = owner(h);
        Vec3 at = h.absoluteVec(new Vec3(7.5, 2, 7.5));
        p.teleportTo(at.x, at.y, at.z);
        BotEntity b = bot(h, p, "FOLLOW", "PASSIVE");
        b.record().settings.set("followDist", "2");
        h.succeedWhen(() -> check(h, b.isSprinting(), "not sprinting"));
    }

    // ---------- 1.1
    private void tough(Mob m) {
        m.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1000);
        m.setHealth(1000);
    }

    private ServerPlayer other(GameTestHelper h, int x, int z) {
        ServerPlayer e = h.makeMockServerPlayerInLevel();
        e.setGameMode(GameType.SURVIVAL);
        Vec3 at = h.absoluteVec(new Vec3(x + 0.5, 2, z + 0.5));
        e.teleportTo(at.x, at.y, at.z);
        return e;
    }

    @GameTest(maxTicks = 300)
    public void retreatSwitchControlsRetreating(GameTestHelper h) {
        floor(h);
        BotEntity b = bot(h, owner(h), "IDLE", "PASSIVE");
        check(h, !b.record().settings.bool("retreat"), "retreating must be off by default");
        b.record().settings.set("retreat", "true");
        BotConfig.get().aiInterval = 10;
        Mob m = dummy(h, 6, 1);
        tough(m);
        b.brain.orderAttack(m);
        b.setHealth(2);
        h.runAfterDelay(5, () -> {
            check(h, b.brain.status().equals("Retreating"), "should retreat when switched on, was " + b.brain.status());
            b.record().settings.set("retreat", "false");
        });
        h.runAfterDelay(10, () -> {
            check(h, b.brain.status().startsWith("Fighting"), "should keep fighting with retreat off, was " + b.brain.status());
            h.succeed();
        });
    }

    @GameTest(maxTicks = 300)
    public void botsSplitBetweenAttackers(GameTestHelper h) {
        floor(h);
        ServerPlayer p = owner(h);
        BotEntity a = bot(h, p, "STAY", "DEFENSIVE"), b = bot(h, p, "STAY", "DEFENSIVE");
        Mob one = dummy(h, 5, 2), two = dummy(h, 2, 5);
        tough(one);
        tough(two);
        BotManager.onDamage(p, one, 1);
        BotManager.onDamage(p, two, 1);
        h.succeedWhen(() -> {
            LivingEntity ta = a.brain.target(), tb = b.brain.target();
            check(h, (ta == one && tb == two) || (ta == two && tb == one), "not split: " + ta + " / " + tb);
        });
    }

    @GameTest(maxTicks = 300)
    public void allBotsShareASingleAttacker(GameTestHelper h) {
        floor(h);
        ServerPlayer p = owner(h);
        BotEntity a = bot(h, p, "STAY", "DEFENSIVE"), b = bot(h, p, "STAY", "DEFENSIVE");
        Mob one = dummy(h, 5, 2);
        tough(one);
        BotManager.onDamage(p, one, 1);
        h.succeedWhen(() -> check(h, a.brain.target() == one && b.brain.target() == one, "both should fight the only attacker"));
    }

    @GameTest(maxTicks = 300)
    public void hatedPlayerIsAttackedOnSight(GameTestHelper h) {
        floor(h);
        ServerPlayer p = owner(h);
        ServerPlayer enemy = other(h, 4, 1);
        BotEntity b = bot(h, p, "STAY", "PASSIVE");
        h.runAfterDelay(25, () -> {
            check(h, b.brain.target() == null, "attacked a player who is not on any list");
            BotManager.data(h.getLevel().getServer()).prefs(p.getUUID()).add(enemy.getScoreboardName(), "HATE");
        });
        h.runAfterDelay(70, () -> {
            check(h, b.brain.target() == enemy, "did not attack the hated player, target " + b.brain.target());
            BotManager.data(h.getLevel().getServer()).prefs(p.getUUID()).toggle(enemy.getScoreboardName());
        });
        h.runAfterDelay(110, () -> {
            check(h, b.brain.target() != enemy, "still attacking after the entry was switched off");
            enemy.discard();
            h.succeed();
        });
    }

    @GameTest(maxTicks = 300)
    public void safePlayerGetsThreeHits(GameTestHelper h) {
        floor(h);
        ServerPlayer p = owner(h);
        ServerPlayer friend = other(h, 4, 1);
        BotManager.data(h.getLevel().getServer()).prefs(p.getUUID()).add(friend.getScoreboardName(), "SAFE");
        BotManager.onDamage(p, friend, 1);
        check(h, BotManager.attackerOf(p.getUUID(), h.getLevel()) == null, "retaliated on the first hit");
        BotManager.onDamage(p, friend, 1);
        check(h, BotManager.attackerOf(p.getUUID(), h.getLevel()) == null, "retaliated on the second hit");
        BotManager.onDamage(p, friend, 1);
        check(h, BotManager.attackerOf(p.getUUID(), h.getLevel()) == friend, "did not retaliate on the third hit");
        friend.discard();
        h.succeed();
    }

    @GameTest(maxTicks = 300)
    public void unlistedPlayerIsTargetedOnFirstHit(GameTestHelper h) {
        floor(h);
        ServerPlayer p = owner(h);
        ServerPlayer stranger = other(h, 4, 1);
        BotManager.onDamage(p, stranger, 1);
        check(h, BotManager.attackerOf(p.getUUID(), h.getLevel()) == stranger, "no retaliation against an unlisted player");
        stranger.discard();
        h.succeed();
    }

    @GameTest(maxTicks = 300)
    public void listsAndFormationSurviveSaving(GameTestHelper h) {
        BotWorldData d = new BotWorldData();
        java.util.UUID id = java.util.UUID.randomUUID();
        d.prefs(id).add("Steve", "HATE");
        d.prefs(id).add("Alex", "SAFE");
        d.prefs(id).setFormation("V");
        BotWorldData back = BotWorldData.load(d.save());
        check(h, back.prefs(id).is("steve", "HATE") && back.prefs(id).is("Alex", "SAFE") && back.prefs(id).formation().equals("V"), "owner data lost");
        h.succeed();
    }

    @GameTest(maxTicks = 300)
    public void eatsWithFoodInHandAndKeepsShield(GameTestHelper h) {
        floor(h);
        BotEntity b = bot(h, owner(h), "STAY", "PASSIVE");
        b.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.SHIELD));
        b.inventory.setItem(0, new ItemStack(Items.COOKED_BEEF, 5));
        b.brain.hunger = 4;
        h.runAfterDelay(12, () -> {
            check(h, b.getOffhandItem().is(Items.COOKED_BEEF) && b.isUsingItem(), "not holding and eating the food: " + b.getOffhandItem());
            b.brain.cancelEating();
            check(h, b.getOffhandItem().is(Items.SHIELD) && count(b, Items.COOKED_BEEF) == 5, "cancelling lost the food or the shield");
        });
        h.runAfterDelay(120, () -> {
            b.brain.cancelEating();
            check(h, count(b, Items.COOKED_BEEF) < 5 && b.brain.hunger > 4, "never finished a meal");
            check(h, b.getOffhandItem().is(Items.SHIELD), "shield not back in the off hand");
            h.succeed();
        });
    }

    @GameTest(maxTicks = 300)
    public void sprintJumps(GameTestHelper h) {
        floor(h);
        ServerPlayer p = owner(h);
        Vec3 at = h.absoluteVec(new Vec3(7.5, 2, 7.5));
        p.teleportTo(at.x, at.y, at.z);
        BotEntity b = bot(h, p, "FOLLOW", "PASSIVE");
        b.record().settings.set("followDist", "2");
        b.record().settings.set("speed", "0.1");
        b.applySettings();
        double ground = h.absoluteVec(new Vec3(0, 2, 0)).y;
        h.succeedWhen(() -> check(h, b.isSprinting() && b.getY() > ground + 0.3, "no sprint-jump seen"));
    }

    @GameTest(maxTicks = 300)
    public void crouchesWithOwner(GameTestHelper h) {
        floor(h);
        ServerPlayer p = owner(h);
        BotEntity b = bot(h, p, "STAY", "PASSIVE");
        p.setShiftKeyDown(true);
        h.runAfterDelay(15, () -> {
            check(h, b.isCrouching(), "did not crouch with owner");
            p.setShiftKeyDown(false);
        });
        h.runAfterDelay(30, () -> {
            check(h, !b.isCrouching(), "did not stand up again");
            h.succeed();
        });
    }

    private void formation(GameTestHelper h, String kind, Vec3 ownerAt, double[][] expected) {
        floor(h);
        ServerPlayer p = owner(h);
        Vec3 at = h.absoluteVec(ownerAt);
        p.teleportTo(at.x, at.y, at.z);
        p.setYRot(0);
        BotManager.data(h.getLevel().getServer()).prefs(p.getUUID()).setFormation(kind);
        BotManager.heading(p);
        java.util.List<BotEntity> bots = new java.util.ArrayList<>();
        for (int i = 0; i < expected.length; i++) {
            BotEntity b = bot(h, p, "FOLLOW", "PASSIVE");
            b.record().settings.set("human", "false");
            bots.add(b);
        }
        float yaw = BotManager.heading(p);
        double rad = Math.toRadians(yaw), fx = -Math.sin(rad), fz = Math.cos(rad);
        h.succeedWhen(() -> {
            for (int i = 0; i < expected.length; i++) {
                double side = expected[i][0], back = expected[i][1];
                Vec3 slot = p.position().add(-fx * back - fz * side, 0, -fz * back + fx * side);
                double d = bots.get(i).position().subtract(slot).horizontalDistance();
                check(h, d < 1.3, kind + ": bot " + i + " is " + d + " from its place");
            }
        });
    }

    @GameTest(maxTicks = 400)
    public void lineFormation(GameTestHelper h) {
        formation(h, "LINE", new Vec3(4.5, 2, 4.5), new double[][]{{0, 1.8}, {0, 3.6}});
    }

    @GameTest(maxTicks = 400)
    public void circleFormation(GameTestHelper h) {
        formation(h, "CIRCLE", new Vec3(4, 2, 4), new double[][]{{0, 2.6}, {2.6, 0}, {0, -2.6}, {-2.6, 0}});
    }

    @GameTest(maxTicks = 400)
    public void vFormation(GameTestHelper h) {
        formation(h, "V", new Vec3(4.5, 2, 4.5), new double[][]{{-1.5, 1.5}, {1.5, 1.5}});
    }

    @GameTest(maxTicks = 300)
    public void commandWheelOrdersReachEveryBot(GameTestHelper h) {
        floor(h);
        ServerPlayer p = owner(h);
        BotEntity a = bot(h, p, "IDLE", "PASSIVE"), b = bot(h, p, "IDLE", "PASSIVE");
        for (String[] order : new String[][]{{"follow", "FOLLOW"}, {"stay", "STAY"}, {"guard", "GUARD"}}) {
            act(p, null, "all", order[0]);
            check(h, a.record().settings.behavior().equals(order[1]) && b.record().settings.behavior().equals(order[1]), order[0] + " did not reach both bots");
        }
        h.succeed();
    }

    // ---------- 1.2
    /** Two platforms high in the air with a four block gap between them. */
    private void islands(GameTestHelper h) {
        for (int x = 0; x < 8; x++) for (int z = 0; z < 4; z++) if (x < 2 || x > 5) h.setBlock(x, 3, z, Blocks.STONE);
    }

    private String slice(GameTestHelper h) {
        StringBuilder sb = new StringBuilder();
        for (int y = 7; y >= 1; y--) {
            sb.append("\ny").append(y).append(' ');
            for (int x = 0; x < 9; x++) sb.append(h.getBlockState(new net.minecraft.core.BlockPos(x, y, 1)).isAir() ? '.' : '#');
        }
        return sb.toString();
    }

    private BotEntity botAt(GameTestHelper h, ServerPlayer p, String behavior, String mode, Vec3 rel) {
        BotEntity b = bot(h, p, behavior, mode);
        Vec3 at = h.absoluteVec(rel);
        b.snapTo(at.x, at.y, at.z, 0, 0);
        return b;
    }

    @GameTest(maxTicks = 600)
    public void bridgesToOwnerOverAGap(GameTestHelper h) {
        islands(h);
        ServerPlayer p = owner(h);
        Vec3 at = h.absoluteVec(new Vec3(7.5, 4, 1.5));
        p.teleportTo(at.x, at.y, at.z);
        p.setOnGround(true);
        BotEntity b = botAt(h, p, "FOLLOW", "PASSIVE", new Vec3(0.5, 4, 1.5));
        BotConfig.get().allowTeleport = true;
        b.record().settings.set("followDist", "2");
        b.inventory.setItem(0, new ItemStack(Items.COBBLESTONE, 64));
        double edge = h.absoluteVec(new Vec3(5, 0, 0)).x, floor = h.absoluteVec(new Vec3(0, 4, 0)).y;
        h.onEachTick(() -> p.setOnGround(true));
        h.succeedWhen(() -> {
            check(h, count(b, Items.COBBLESTONE) < 64, "placed no blocks, status " + b.brain.status() + " ownerGround " + p.onGround() + " bot " + h.relativeVec(b.position()) + slice(h));
            check(h, b.getX() > edge && b.getY() > floor - 0.2, "did not get across, at " + h.relativeVec(b.position()) + " " + b.brain.status());
        });
    }

    @GameTest(maxTicks = 600)
    public void bridgesToEnemyWithFollowOff(GameTestHelper h) {
        islands(h);
        ServerPlayer p = owner(h);
        BotEntity b = botAt(h, p, "IDLE", "PASSIVE", new Vec3(0.5, 4, 1.5));
        b.inventory.setItem(0, new ItemStack(Items.COBBLESTONE, 64));
        Mob m = dummy(h, 7, 1);
        Vec3 at = h.absoluteVec(new Vec3(7.5, 4, 1.5));
        m.snapTo(at.x, at.y, at.z, 0, 0);
        tough(m);
        b.brain.orderAttack(m);
        h.succeedWhen(() -> check(h, count(b, Items.COBBLESTONE) < 64 && m.getHealth() < 1000, "never bridged over and hit it, at " + h.relativeVec(b.position()) + " " + b.brain.status() + " blocks " + count(b, Items.COBBLESTONE) + " hp " + m.getHealth() + " dist " + b.distanceTo(m) + slice(h)));
    }

    @GameTest(maxTicks = 600)
    public void buildsUpToAHighEnemy(GameTestHelper h) {
        floor(h);
        for (int y = 2; y < 7; y++) h.setBlock(6, y, 4, Blocks.STONE);
        ServerPlayer p = owner(h);
        BotEntity b = botAt(h, p, "IDLE", "PASSIVE", new Vec3(2.5, 2, 4.5));
        b.inventory.setItem(0, new ItemStack(Items.COBBLESTONE, 64));
        Mob m = dummy(h, 6, 4);
        Vec3 at = h.absoluteVec(new Vec3(6.5, 7, 4.5));
        m.snapTo(at.x, at.y, at.z, 0, 0);
        tough(m);
        b.brain.orderAttack(m);
        double high = h.absoluteVec(new Vec3(0, 4.9, 0)).y;
        h.succeedWhen(() -> check(h, b.getY() > high && count(b, Items.COBBLESTONE) <= 61, "did not build up, at " + h.relativeVec(b.position()) + " " + b.brain.status()));
    }

    @GameTest(maxTicks = 300)
    public void buildSwitchOffPlacesNothing(GameTestHelper h) {
        islands(h);
        ServerPlayer p = owner(h);
        BotEntity b = botAt(h, p, "IDLE", "PASSIVE", new Vec3(0.5, 4, 1.5));
        b.record().settings.set("build", "false");
        b.inventory.setItem(0, new ItemStack(Items.COBBLESTONE, 64));
        Mob m = dummy(h, 7, 1);
        Vec3 at = h.absoluteVec(new Vec3(7.5, 4, 1.5));
        m.snapTo(at.x, at.y, at.z, 0, 0);
        b.brain.orderAttack(m);
        h.runAfterDelay(120, () -> {
            check(h, count(b, Items.COBBLESTONE) == 64, "placed blocks with building switched off");
            h.succeed();
        });
    }

    @GameTest(maxTicks = 400)
    public void usesBowOnAFlyingEnemy(GameTestHelper h) {
        floor(h);
        ServerPlayer p = owner(h);
        BotEntity b = bot(h, p, "IDLE", "PASSIVE");
        b.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.DIAMOND_SWORD));
        b.inventory.setItem(0, new ItemStack(Items.BOW));
        b.inventory.setItem(1, new ItemStack(Items.ARROW, 64));
        Mob m = dummy(h, 5, 5);
        m.setNoGravity(true);
        Vec3 at = h.absoluteVec(new Vec3(5.5, 5.5, 5.5));
        m.snapTo(at.x, at.y, at.z, 0, 0);
        m.setOnGround(false);
        tough(m);
        b.brain.orderAttack(m);
        h.succeedWhen(() -> check(h, b.getMainHandItem().is(Items.BOW) && count(b, Items.ARROW) < 64, "did not shoot at the flying mob: " + b.getMainHandItem() + " " + b.brain.status() + " arrows " + count(b, Items.ARROW) + " los " + b.getSensing().hasLineOfSight(m) + " d " + b.distanceTo(m) + " using " + b.isUsingItem() + " mobY " + m.getY() + " botY " + b.getY()));
    }

    @GameTest(maxTicks = 100)
    public void totemSavesABot(GameTestHelper h) {
        floor(h);
        BotEntity b = bot(h, owner(h), "STAY", "PASSIVE");
        b.inventory.setItem(0, new ItemStack(Items.TOTEM_OF_UNDYING));
        h.runAfterDelay(5, () -> {
            b.hurtServer(h.getLevel(), h.getLevel().damageSources().generic(), 500);
            check(h, b.isAlive() && !b.record().dead, "bot died while carrying a totem");
            check(h, count(b, Items.TOTEM_OF_UNDYING) == 0 && !b.getOffhandItem().is(Items.TOTEM_OF_UNDYING), "totem was not used up");
            h.succeed();
        });
    }

    @GameTest(maxTicks = 100)
    public void holdsTotemWhenLow(GameTestHelper h) {
        floor(h);
        BotEntity b = bot(h, owner(h), "STAY", "PASSIVE");
        b.inventory.setItem(0, new ItemStack(Items.TOTEM_OF_UNDYING));
        b.setHealth(6);
        h.succeedWhen(() -> check(h, b.getOffhandItem().is(Items.TOTEM_OF_UNDYING), "did not hold the totem"));
    }

    @GameTest(maxTicks = 300)
    public void pearlsToARunawayEnemy(GameTestHelper h) {
        for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++) h.setBlock(x, 1, z, Blocks.STONE);
        ServerPlayer p = owner(h);
        BotEntity b = botAt(h, p, "IDLE", "PASSIVE", new Vec3(0.5, 2, 0.5));
        b.record().settings.set("speed", "0.1");
        b.applySettings();
        b.inventory.setItem(0, new ItemStack(Items.ENDER_PEARL, 4));
        Mob m = dummy(h, 7, 7);
        Vec3 at = h.absoluteVec(new Vec3(7.5, 2, 7.5));
        m.snapTo(at.x, at.y, at.z, 0, 0);
        tough(m);
        h.runAfterDelay(15, () -> b.brain.orderAttack(m));
        h.succeedWhen(() -> check(h, count(b, Items.ENDER_PEARL) < 4 && b.distanceTo(m) < 5, "no pearl chase, los " + b.getSensing().hasLineOfSight(m) + " status " + b.brain.status() + " mobY " + m.getY() + " botY " + b.getY() + " distance " + b.distanceTo(m) + " pearls " + count(b, Items.ENDER_PEARL)));
    }

    @GameTest(maxTicks = 500)
    public void proBotJumpsForCrits(GameTestHelper h) {
        floor(h);
        ServerPlayer p = owner(h);
        BotEntity b = bot(h, p, "IDLE", "PASSIVE");
        b.record().settings.set("skill", "PRO");
        b.record().settings.set("human", "false");
        Mob m = dummy(h, 2, 2);
        tough(m);
        b.brain.orderAttack(m);
        double ground = h.absoluteVec(new Vec3(0, 2, 0)).y;
        boolean[] jumped = {false};
        h.onEachTick(() -> { if (b.getY() > ground + 0.4 && b.distanceTo(m) < 4) jumped[0] = true; });
        h.succeedWhen(() -> check(h, jumped[0] && m.getHealth() < 1000, "pro bot never jumped while fighting"));
    }

    @GameTest(maxTicks = 100)
    public void skillSettingIsValidated(GameTestHelper h) {
        BotEntity b = bot(h, owner(h), "STAY", "PASSIVE");
        check(h, b.record().settings.str("skill").equals("NORMAL"), "default skill");
        check(h, b.record().settings.set("skill", "EASY") && !b.record().settings.set("skill", "GODMODE"), "skill validation");
        h.succeed();
    }

    @GameTest(maxTicks = 300)
    public void ordersOnlyReachTickedBots(GameTestHelper h) {
        floor(h);
        ServerPlayer p = owner(h);
        BotEntity a = bot(h, p, "IDLE", "PASSIVE"), b = bot(h, p, "IDLE", "PASSIVE");
        net.minecraft.nbt.CompoundTag t = new net.minecraft.nbt.CompoundTag();
        t.putString("action", "all");
        t.putString("value", "stay");
        t.putString("key", a.record().id.toString());
        io.github.phelllo.botmanager.net.BotActions.handle(p, t);
        check(h, a.record().settings.behavior().equals("STAY"), "ticked bot did not get the order");
        check(h, b.record().settings.behavior().equals("IDLE"), "unticked bot got the order");
        h.succeed();
    }

    @GameTest(maxTicks = 300)
    public void pathsAvoidLava(GameTestHelper h) {
        floor(h);
        for (int z = 0; z < 6; z++) h.setBlock(4, 1, z, Blocks.LAVA);
        BotEntity b = bot(h, owner(h), "IDLE", "PASSIVE");
        h.runAfterDelay(15, () -> {
            var path = b.getNavigation().createPath(h.absolutePos(new BlockPos(7, 2, 1)), 0);
            check(h, path != null, "no path at all");
            for (int i = 0; i < path.getNodeCount(); i++) {
                BlockPos n = path.getNodePos(i);
                check(h, !h.getLevel().getBlockState(n.below()).is(Blocks.LAVA) && !h.getLevel().getBlockState(n).is(Blocks.LAVA), "path crosses lava at " + n);
            }
            h.succeed();
        });
    }

    @GameTest(maxTicks = 300)
    public void stayHoldsPosition(GameTestHelper h) {
        floor(h);
        ServerPlayer p = owner(h);
        BotEntity b = bot(h, p, "FOLLOW", "PASSIVE");
        act(p, b.record(), "stay", "");
        Vec3 before = b.position();
        h.runAfterDelay(80, () -> {
            check(h, b.position().multiply(1, 0, 1).distanceTo(before.multiply(1, 0, 1)) < 0.8, "bot moved while staying");
            h.succeed();
        });
    }

    @GameTest(maxTicks = 300)
    public void comeReturnsThenIdles(GameTestHelper h) {
        floor(h);
        ServerPlayer p = owner(h);
        BotEntity b = bot(h, p, "STAY", "PASSIVE");
        act(p, b.record(), "come", "");
        h.succeedWhen(() -> check(h, b.distanceTo(p) < 3.2 && b.record().settings.behavior().equals("IDLE"), "did not come"));
    }

    @GameTest(maxTicks = 600)
    public void patrolVisitsPoints(GameTestHelper h) {
        floor(h);
        ServerPlayer p = owner(h);
        BotEntity b = bot(h, p, "STAY", "PASSIVE");
        BlockPos one = h.absolutePos(new BlockPos(1, 2, 6)), two = h.absolutePos(new BlockPos(6, 2, 1));
        b.record().patrol.add(one);
        b.record().patrol.add(two);
        act(p, b.record(), "patrol", "");
        boolean[] seen = {false, false};
        h.succeedWhen(() -> {
            if (b.position().distanceTo(Vec3.atBottomCenterOf(one)) < 2) seen[0] = true;
            if (seen[0] && b.position().distanceTo(Vec3.atBottomCenterOf(two)) < 2) seen[1] = true;
            check(h, seen[0] && seen[1], "patrol points not visited: " + seen[0] + " " + seen[1]);
        });
    }

    @GameTest(maxTicks = 300)
    public void guardAttacksIntruder(GameTestHelper h) {
        floor(h);
        ServerPlayer p = owner(h);
        BotEntity b = bot(h, p, "STAY", "DEFENSIVE");
        act(p, b.record(), "guard", "");
        check(h, b.record().guard != null && b.record().settings.behavior().equals("GUARD"), "guard not set");
        Mob m = dummy(h, 4, 4);
        h.succeedWhen(() -> {
            check(h, b.brain.target() == m, "intruder ignored");
            m.discard();
        });
    }

    @GameTest(maxTicks = 300)
    public void sitAndStand(GameTestHelper h) {
        floor(h);
        ServerPlayer p = owner(h);
        BotEntity b = bot(h, p, "STAY", "PASSIVE");
        act(p, b.record(), "sit", "");
        check(h, b.sitting(), "not sitting");
        act(p, b.record(), "stand", "");
        check(h, !b.sitting(), "did not stand");
        h.succeed();
    }

    @GameTest(maxTicks = 300)
    public void attackAndStopOrders(GameTestHelper h) {
        floor(h);
        BotEntity b = bot(h, owner(h), "STAY", "PASSIVE");
        Mob m = dummy(h, 6, 1);
        b.brain.orderAttack(m);
        h.runAfterDelay(25, () -> {
            check(h, b.brain.target() == m, "ordered target dropped");
            b.brain.stopAttacking();
            check(h, b.brain.target() == null, "stop attacking ignored");
            m.discard();
            h.succeed();
        });
    }

    @GameTest(maxTicks = 300)
    public void teleportToMe(GameTestHelper h) {
        floor(h);
        ServerPlayer p = owner(h);
        BotEntity b = bot(h, p, "STAY", "PASSIVE");
        act(p, b.record(), "teleport", "");
        check(h, b.distanceTo(p) < 7 && b.record().entity == b, "teleport failed");
        h.succeed();
    }

    @GameTest(maxTicks = 300)
    public void mountsSaddledAnimal(GameTestHelper h) {
        floor(h);
        ServerPlayer p = owner(h);
        BotEntity b = bot(h, p, "STAY", "PASSIVE");
        Mob pig = h.spawnWithNoFreeWill(EntityTypes.PIG, new BlockPos(4, 2, 4));
        pig.setItemSlot(EquipmentSlot.SADDLE, new ItemStack(Items.SADDLE));
        act(p, b.record(), "mount", "");
        h.succeedWhen(() -> {
            check(h, b.getVehicle() == pig, "not riding");
            act(p, b.record(), "dismount", "");
            check(h, !b.isPassenger(), "did not dismount");
            pig.discard();
        });
    }

    // ---------- abilities
    @GameTest(maxTicks = 400)
    public void eatsWhenHurt(GameTestHelper h) {
        floor(h);
        BotEntity b = bot(h, owner(h), "STAY", "PASSIVE");
        b.inventory.setItem(0, new ItemStack(Items.BREAD, 3));
        b.brain.hunger = 4;
        h.runAfterDelay(2, () -> b.setHealth(5));
        h.succeedWhen(() -> check(h, count(b, Items.BREAD) < 3 && b.getHealth() > 5, "did not eat"));
    }

    @GameTest(maxTicks = 300)
    public void doesNotWasteFoodWhenHealthy(GameTestHelper h) {
        floor(h);
        BotEntity b = bot(h, owner(h), "STAY", "PASSIVE");
        b.inventory.setItem(0, new ItemStack(Items.BREAD, 3));
        h.runAfterDelay(120, () -> {
            check(h, count(b, Items.BREAD) == 3, "ate while full and healthy");
            h.succeed();
        });
    }

    @GameTest(maxTicks = 300)
    public void medicHealsOwner(GameTestHelper h) {
        floor(h);
        ServerPlayer p = owner(h);
        p.setGameMode(GameType.SURVIVAL);
        BotEntity b = bot(h, p, "STAY", "PASSIVE");
        Vec3 near = h.absoluteVec(new Vec3(4.5, 2, 4.5));
        b.snapTo(near.x, near.y, near.z);
        b.record().settings.set("medic", "true");
        b.inventory.setItem(0, new ItemStack(Items.GOLDEN_APPLE));
        p.setHealth(5);
        h.succeedWhen(() -> check(h, count(b, Items.GOLDEN_APPLE) == 0 && !p.getActiveEffects().isEmpty(), "owner not healed"));
    }

    // ---------- death, respawn, persistence
    @GameTest(maxTicks = 300)
    public void diesAndRespawnsWithItems(GameTestHelper h) {
        floor(h);
        BotEntity b = bot(h, owner(h), "STAY", "PASSIVE");
        BotRecord r = b.record();
        b.inventory.setItem(0, new ItemStack(Items.DIAMOND, 7));
        h.runAfterDelay(5, () -> {
            b.kill(h.getLevel());
            check(h, r.dead && r.deaths == 1, "death not recorded");
        });
        h.succeedWhen(() -> {
            check(h, r.deaths == 1 && !r.dead && r.entity != null && r.entity != b && r.entity.isAlive(), "did not respawn");
            check(h, count(r.entity, Items.DIAMOND) == 7, "items not preserved");
        });
    }

    @GameTest(maxTicks = 300)
    public void diesAndDropsItemsWhenConfigured(GameTestHelper h) {
        floor(h);
        BotEntity b = bot(h, owner(h), "STAY", "PASSIVE");
        BotRecord r = b.record();
        r.settings.set("keepItems", "false");
        r.settings.set("respawn", "false");
        r.settings.set("autoPickup", "false");
        b.inventory.setItem(0, new ItemStack(Items.EMERALD, 5));
        h.runAfterDelay(5, () -> b.kill(h.getLevel()));
        h.runAfterDelay(100, () -> {
            check(h, r.dead && r.entity == null, "respawned although disabled");
            int dropped = 0;
            for (ItemEntity e : h.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(b.position(), b.position()).inflate(6)))
                if (e.getItem().is(Items.EMERALD)) { dropped += e.getItem().getCount(); e.discard(); }
            check(h, dropped == 5, "expected 5 emeralds dropped, found " + dropped);
            h.succeed();
        });
    }

    @GameTest(maxTicks = 300)
    public void saveAndLoadKeepsEverything(GameTestHelper h) {
        floor(h);
        BotEntity b = bot(h, owner(h), "GUARD", "BODYGUARD");
        BotRecord r = b.record();
        r.settings.set("name", "Keeper");
        r.settings.set("skin", "url:https://example.com/a.png");
        r.guard = new BlockPos(1, 2, 3);
        r.patrol.add(new BlockPos(4, 5, 6));
        r.kills = 9;
        ItemStack sword = new ItemStack(Items.DIAMOND_SWORD);
        sword.set(DataComponents.CUSTOM_NAME, Component.literal("Excalibur"));
        sword.setDamageValue(123);
        sword.enchant(h.getLevel().registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.SHARPNESS), 4);
        b.inventory.setItem(17, sword.copy());
        b.setItemSlot(EquipmentSlot.FEET, new ItemStack(Items.NETHERITE_BOOTS));
        b.setHealth(11);

        BotWorldData data = BotManager.data(h.getLevel().getServer());
        var ops = h.getLevel().registryAccess().createSerializationContext(net.minecraft.nbt.NbtOps.INSTANCE);
        var encoded = BotWorldData.TYPE.codec().encodeStart(ops, data).getOrThrow();
        BotWorldData loaded = BotWorldData.TYPE.codec().parse(ops, encoded).getOrThrow();
        BotRecord copy = loaded.bots.get(r.id);
        check(h, copy != null && loaded.bots.size() == data.bots.size(), "record count changed");
        check(h, copy.settings.name().equals("Keeper") && copy.settings.str("skin").startsWith("url:") && copy.settings.behavior().equals("GUARD"), "settings lost");
        check(h, r.guard.equals(copy.guard) && copy.patrol.equals(r.patrol) && copy.kills == 9, "positions or stats lost");

        BotEntity fresh = io.github.phelllo.botmanager.BotManagerMod.BOT.create(h.getLevel(), net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        fresh.restoreFrom(copy);
        check(h, ItemStack.isSameItemSameComponents(fresh.inventory.getItem(17), sword), "enchanted/named/damaged sword changed: " + fresh.inventory.getItem(17));
        check(h, fresh.getItemBySlot(EquipmentSlot.FEET).is(Items.NETHERITE_BOOTS), "armor lost");
        check(h, fresh.getHealth() == 11, "health lost: " + fresh.getHealth());
        h.succeed();
    }

    @GameTest(maxTicks = 300)
    public void unloadThenReloadMakesExactlyOne(GameTestHelper h) {
        floor(h);
        BotEntity b = bot(h, owner(h), "STAY", "PASSIVE");
        BotRecord r = b.record();
        b.inventory.setItem(0, new ItemStack(Items.GOLD_INGOT, 12));
        h.runAfterDelay(5, b::discard);
        h.runAfterDelay(80, () -> {
            var same = h.getLevel().getEntitiesOfClass(BotEntity.class, new AABB(b.position(), b.position()).inflate(12), e -> e.record() == r);
            check(h, same.size() == 1 && same.get(0) != b, "expected exactly one restored entity, found " + same.size());
            check(h, count(same.get(0), Items.GOLD_INGOT) == 12, "items changed across unload");
            h.succeed();
        });
    }

    @GameTest(maxTicks = 300)
    public void deleteReturnsItems(GameTestHelper h) {
        floor(h);
        ServerPlayer p = owner(h);
        BotEntity b = bot(h, p, "STAY", "PASSIVE");
        b.inventory.setItem(0, new ItemStack(Items.LAPIS_LAZULI, 9));
        act(p, b.record(), "delete", "");
        check(h, b.isRemoved() && !BotManager.data(h.getLevel().getServer()).bots.containsKey(b.record().id), "bot not deleted");
        int dropped = 0;
        for (ItemEntity e : h.getLevel().getEntitiesOfClass(ItemEntity.class, p.getBoundingBox().inflate(4)))
            if (e.getItem().is(Items.LAPIS_LAZULI)) { dropped += e.getItem().getCount(); e.discard(); }
        check(h, dropped == 9, "items lost on delete: " + dropped);
        h.succeed();
    }

    @GameTest(maxTicks = 300)
    public void deleteAllOnlyRemovesMine(GameTestHelper h) {
        floor(h);
        ServerPlayer p = owner(h), q = owner(h);
        bot(h, p, "STAY", "PASSIVE");
        bot(h, p, "STAY", "PASSIVE");
        bot(h, q, "STAY", "PASSIVE");
        act(p, null, "deleteAll", "");
        var server = h.getLevel().getServer();
        check(h, BotManager.ownedBy(server, p.getUUID()).isEmpty() && BotManager.ownedBy(server, q.getUUID()).size() == 1, "wrong bots deleted");
        h.succeed();
    }

    // ---------- teams and presets
    @GameTest(maxTicks = 300)
    public void teamsAndFriendlyFire(GameTestHelper h) {
        floor(h);
        ServerPlayer p = owner(h);
        BotEntity a = bot(h, p, "STAY", "PASSIVE"), b = bot(h, p, "STAY", "PASSIVE");
        String name = "Red " + p.getUUID();
        act(p, null, "teamCreate", name.substring(0, 20));
        BotWorldData data = BotManager.data(h.getLevel().getServer());
        BotTeam team = data.teams.values().stream().filter(t -> t.owner.equals(p.getUUID().toString())).findFirst().orElse(null);
        check(h, team != null, "team not created");
        act(p, a.record(), "team", team.id);
        act(p, b.record(), "team", team.id);
        check(h, BotManager.isFriendly(a.record(), b), "teammates not friendly");
        team.friendlyFire = true;
        check(h, !BotManager.isFriendly(a.record(), b) && BotManager.allowDamage(b, a), "friendly fire toggle ignored");
        team.combat = "AGGRESSIVE";
        check(h, BotTargeting.combatMode(a.record(), data).equals("AGGRESSIVE"), "team behavior not applied");
        CompoundTag del = new CompoundTag();
        del.putString("action", "teamDelete"); del.putString("team", team.id);
        BotActions.run(p, del);
        check(h, a.record().settings.str("team").isEmpty() && !data.teams.containsKey(team.id), "team delete");
        h.succeed();
    }

    @GameTest(maxTicks = 300)
    public void presetsRecreateBots(GameTestHelper h) {
        floor(h);
        ServerPlayer p = owner(h);
        p.setGameMode(GameType.CREATIVE);
        BotEntity b = bot(h, p, "STAY", "AGGRESSIVE");
        b.record().settings.set("color", "12345");
        b.record().settings.set("maxHealth", "44");
        b.applySettings();
        b.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.GOLDEN_HELMET));
        b.inventory.setItem(9, new ItemStack(Items.COOKED_BEEF, 21));
        act(p, b.record(), "presetSave", "Test Preset");
        check(h, PresetManager.list().contains("Test Preset"), "preset file missing");
        CompoundTag stored = PresetManager.load("Test Preset");
        check(h, stored != null && PresetManager.parse(stored.toString()) != null, "preset doesn't round-trip as text");
        BotRecord copy = BotManager.spawn(p, stored);
        check(h, copy != null && copy.entity != null, "preset spawn failed");
        check(h, copy.settings.color() == 12345 && copy.entity.getMaxHealth() == 44 && copy.settings.str("combat").equals("AGGRESSIVE"), "preset settings lost");
        check(h, copy.entity.getItemBySlot(EquipmentSlot.HEAD).is(Items.GOLDEN_HELMET) && count(copy.entity, Items.COOKED_BEEF) == 21, "preset items lost");

        BotEntity other = bot(h, p, "STAY", "PASSIVE");
        act(p, other.record(), "presetLoad", "Test Preset");
        check(h, other.record().settings.color() == 12345 && count(other, Items.COOKED_BEEF) == 21, "loading onto existing bot failed");

        int before = BotManager.ownedBy(h.getLevel().getServer(), p.getUUID()).size();
        act(p, b.record(), "duplicate", "");
        check(h, BotManager.ownedBy(h.getLevel().getServer(), p.getUUID()).size() == before + 1, "duplicate failed");
        act(p, null, "presetDelete", "Test Preset");
        check(h, !PresetManager.list().contains("Test Preset"), "preset not deleted");
        h.succeed();
    }

    @GameTest(maxTicks = 300)
    public void presetNamesCannotEscapeFolder(GameTestHelper h) {
        check(h, !PresetManager.clean("../../evil").contains(".") && !PresetManager.clean("a/b\\c").matches(".*[/\\\\].*"), "unsafe preset name");
        h.succeed();
    }

    @GameTest(maxTicks = 400)
    public void nullModeSpawnsArmyAndTeam(GameTestHelper h) {
        floor(h);
        ServerPlayer p = owner(h);
        var server = h.getLevel().getServer();
        String msg = act(p, null, "nullSpawn", "");
        var soldiers = io.github.phelllo.botmanager.world.NullMode.soldiers(server, p.getUUID());
        check(h, soldiers.size() == 35, "expected 35 NULL soldiers, got " + soldiers.size() + " (" + msg + ")");
        check(h, soldiers.stream().allMatch(r -> r.settings.str("skin").equals("builtin:null") && r.entity != null), "soldiers need the black skin and an entity");
        long corrupted = soldiers.stream().filter(r -> r.settings.name().matches("[A-Z0-9]{8}")).count();
        check(h, corrupted >= 25, "most names should look like 21AXN2KD, got " + corrupted);
        check(h, soldiers.stream().anyMatch(r -> r.settings.name().startsWith("SpokeIsHere")), "president Spoke missing");
        check(h, soldiers.stream().allMatch(r -> r.entity.getItemBySlot(EquipmentSlot.CHEST).is(Items.NETHERITE_CHESTPLATE)
                && r.entity.getItemBySlot(EquipmentSlot.FEET).is(Items.NETHERITE_BOOTS) && (r.entity.getItemBySlot(EquipmentSlot.MAINHAND).is(Items.NETHERITE_SWORD) || r.entity.getItemBySlot(EquipmentSlot.MAINHAND).is(Items.MACE))
                && r.entity.getItemBySlot(EquipmentSlot.CHEST).isEnchanted()), "every soldier wears enchanted netherite");
        check(h, soldiers.stream().allMatch(r -> r.entity.getItemBySlot(EquipmentSlot.OFFHAND).is(Items.SHIELD) && count(r.entity, Items.ENDER_PEARL) == 16
                && count(r.entity, Items.ENCHANTED_GOLDEN_APPLE) == 16), "every soldier has the Null shield, 16 ender pearls and 16 enchanted golden apples");
        BotTeam team = BotManager.data(server).teams.values().stream().filter(t -> t.name.equals("NULL") && t.owner.equals(p.getUUID().toString())).findFirst().orElse(null);
        check(h, team != null, "team NULL missing");
        check(h, soldiers.stream().allMatch(r -> r.settings.str("team").equals(team.id)), "all soldiers must be in team NULL");
        boolean totem = false;
        for (ItemStack st : p.getInventory().getNonEquipmentItems()) if (io.github.phelllo.botmanager.world.NullMode.totemOwner(st) != null) totem = true;
        check(h, totem, "leader did not get the Totem of NULL");
        check(h, act(p, null, "nullSpawn", "").contains("already"), "second spawn must be refused");
        h.succeed();
    }

    @GameTest(maxTicks = 400)
    public void nullTotemPopKillsAllAndScattersItems(GameTestHelper h) {
        floor(h);
        ServerPlayer p = owner(h);
        var server = h.getLevel().getServer();
        act(p, null, "nullSpawn", "");
        int n = io.github.phelllo.botmanager.world.NullMode.soldiers(server, p.getUUID()).size();
        check(h, n == 35, "need 35 soldiers first, got " + n);
        p.getInventory().clearContent();
        p.setGameMode(GameType.SURVIVAL);
        p.setItemInHand(net.minecraft.world.InteractionHand.OFF_HAND, io.github.phelllo.botmanager.world.NullMode.totem(p));
        h.runAfterDelay(3, () -> {
            check(h, !io.github.phelllo.botmanager.world.NullMode.soldiers(server, p.getUUID()).isEmpty(), "soldiers must survive until the pop");
            io.github.phelllo.botmanager.world.NullMode.watch(server, p);
            // Same result as a real pop (the real hit is covered by the in-game client test): totem used up, regeneration applied.
            p.setItemInHand(net.minecraft.world.InteractionHand.OFF_HAND, ItemStack.EMPTY);
            p.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.REGENERATION, 900, 1));
            io.github.phelllo.botmanager.world.NullMode.watch(server, p);
        });
        h.runAfterDelay(8, () -> {
            check(h, io.github.phelllo.botmanager.world.NullMode.soldiers(server, p.getUUID()).isEmpty(), "all NULL soldiers must be gone after the pop");
            check(h, BotManager.ownedBy(server, p.getUUID()).isEmpty(), "no bot records may remain");
            check(h, BotManager.data(server).teams.values().stream().noneMatch(t -> t.name.equals("NULL") && t.owner.equals(p.getUUID().toString())), "team NULL should be gone");
            long swords = h.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(h.absolutePos(BlockPos.ZERO)).inflate(40)).stream()
                    .filter(i -> i.getItem().is(Items.IRON_SWORD) || i.getItem().is(Items.NETHERITE_SWORD)).count();
            check(h, swords >= 30, "soldier items should be scattered, found swords: " + swords);
            h.succeed();
        });
    }

    @GameTest(maxTicks = 300)
    public void noRespawnButtonRemovesDeadBots(GameTestHelper h) {
        floor(h);
        ServerPlayer p = owner(h);
        BotEntity b = bot(h, p, "STAY", "PASSIVE");
        BotRecord r = b.record();
        act(p, null, "pref", "true", "noRespawn");
        h.runAfterDelay(5, () -> b.kill(h.getLevel()));
        h.runAfterDelay(60, () -> {
            check(h, !io.github.phelllo.botmanager.world.BotManager.ownedBy(h.getLevel().getServer(), p.getUUID()).contains(r), "bot should be gone for good");
            h.succeed();
        });
    }

    @GameTest(maxTicks = 400)
    public void nullRespawnsWhenButtonTurnedOff(GameTestHelper h) {
        floor(h);
        ServerPlayer p = owner(h);
        var server = h.getLevel().getServer();
        act(p, null, "pref", "false", "nullNoRespawn");
        act(p, null, "nullSpawn", "");
        BotRecord r = io.github.phelllo.botmanager.world.NullMode.soldiers(server, p.getUUID()).get(0);
        r.entity.kill(h.getLevel());
        h.succeedWhen(() -> check(h, r.deaths == 1 && !r.dead && r.entity != null && r.entity.isAlive(), "NULL soldier did not respawn"));
    }

    @GameTest(maxTicks = 300)
    public void removeAllNullButton(GameTestHelper h) {
        floor(h);
        ServerPlayer p = owner(h);
        var server = h.getLevel().getServer();
        act(p, null, "nullSpawn", "");
        check(h, !io.github.phelllo.botmanager.world.NullMode.soldiers(server, p.getUUID()).isEmpty(), "no army");
        act(p, null, "nullClear", "");
        check(h, io.github.phelllo.botmanager.world.NullMode.soldiers(server, p.getUUID()).isEmpty(), "army not removed");
        h.succeed();
    }

    @GameTest(maxTicks = 300)
    public void nullSoldierStaysDeadWhenKilled(GameTestHelper h) {
        floor(h);
        ServerPlayer p = owner(h);
        var server = h.getLevel().getServer();
        act(p, null, "nullSpawn", "");
        BotRecord r = io.github.phelllo.botmanager.world.NullMode.soldiers(server, p.getUUID()).get(0);
        r.entity.kill(h.getLevel());
        h.runAfterDelay(40, () -> {
            check(h, io.github.phelllo.botmanager.world.NullMode.soldiers(server, p.getUUID()).size() == 34, "a killed NULL soldier must not respawn");
            h.succeed();
        });
    }

    @GameTest(maxTicks = 400)
    public void nullRanksAndTrims(GameTestHelper h) {
        floor(h);
        ServerPlayer p = owner(h);
        act(p, null, "nullSpawn", "");
        var soldiers = io.github.phelllo.botmanager.world.NullMode.soldiers(h.getLevel().getServer(), p.getUUID());
        BotRecord commander = soldiers.stream().filter(r -> r.settings.str("nullRole").equals("COMMANDER")).findFirst().orElse(null);
        check(h, commander != null && commander.entity.getMainHandItem().is(Items.MACE), "the commander wields a mace");
        var generals = soldiers.stream().filter(r -> r.settings.str("nullRole").equals("GENERAL")).toList();
        check(h, generals.size() == 3 && generals.stream().allMatch(r -> r.settings.name().matches("_[A-Za-z0-9]{11}_")), "every 10th soldier is a general with a long name, got " + generals.size());
        check(h, soldiers.stream().allMatch(r -> r.entity.getItemBySlot(EquipmentSlot.CHEST).has(DataComponents.TRIM)), "every soldier's armor has a trim");
        check(h, soldiers.stream().filter(r -> r.settings.str("nullRole").equals("QUARTZ")).count() == 3, "three quartz-rank members");
        h.succeed();
    }

    @GameTest(maxTicks = 400)
    public void nullLeadAndHold(GameTestHelper h) {
        floor(h);
        ServerPlayer p = owner(h);
        var server = h.getLevel().getServer();
        act(p, null, "nullSpawn", "");
        act(p, null, "nullLead", "");
        var soldiers = io.github.phelllo.botmanager.world.NullMode.soldiers(server, p.getUUID());
        check(h, soldiers.stream().allMatch(r -> r.settings.str("combat").equals("AGGRESSIVE") && r.settings.behavior().equals("FOLLOW")) && BotManager.data(server).prefs(p.getUUID()).formation().equals("V"), "Lead = follow, aggressive, V formation");
        act(p, null, "nullHold", "");
        check(h, soldiers.stream().allMatch(r -> r.settings.str("combat").equals("DEFENSIVE")) && BotManager.data(server).prefs(p.getUUID()).formation().equals("CIRCLE"), "Hold = defensive, circle formation");
        h.succeed();
    }

    @GameTest(maxTicks = 400)
    public void nullSoldierRaisesShieldAndEatsGapple(GameTestHelper h) {
        floor(h);
        ServerPlayer p = owner(h);
        act(p, null, "nullSpawn", "");
        var server = h.getLevel().getServer();
        var all = io.github.phelllo.botmanager.world.NullMode.soldiers(server, p.getUUID());
        // Keep one soldier, put it beside a harmless target, remove the rest.
        BotRecord keep = all.stream().filter(r -> r.settings.str("nullRole").equals("SOLDIER")).findFirst().orElseThrow();
        for (BotRecord r : all) if (r != keep) { r.entity.discard(); BotManager.data(server).bots.remove(r.id); }
        BotEntity b = keep.entity;
        keep.settings.set("combat", "AGGRESSIVE");
        keep.settings.set("range", "7");
        Vec3 at = h.absoluteVec(new Vec3(3.5, 2, 3.5));
        b.snapTo(at.x, at.y, at.z);
        Mob husk = dummy(h, 3, 4);
        husk.snapTo(h.absoluteVec(new Vec3(3.5, 2, 5.0)).x, at.y, h.absoluteVec(new Vec3(3.5, 2, 5.0)).z);
        b.brain.orderAttack(husk);
        boolean[] blocked = {false};
        h.runAfterDelay(10, () -> blocked[0] = b.isBlocking() || (b.isUsingItem() && b.getUseItem().is(Items.SHIELD)));
        h.runAfterDelay(15, () -> { b.setHealth(4f); });
        h.runAfterDelay(120, () -> {
            check(h, blocked[0], "a soldier close to an enemy raises its shield");
            check(h, count(b, Items.ENCHANTED_GOLDEN_APPLE) < 16 || b.getHealth() > 10f, "a badly hurt soldier eats an enchanted golden apple in melee");
            h.succeed();
        });
    }

    @GameTest(maxTicks = 400)
    public void nullArmiesOfTwoPlayersAreIndependent(GameTestHelper h) {
        floor(h);
        ServerPlayer a = owner(h);
        ServerPlayer b = owner(h);
        var server = h.getLevel().getServer();
        act(a, null, "nullSpawn", "");
        act(b, null, "nullSpawn", "");
        check(h, io.github.phelllo.botmanager.world.NullMode.soldiers(server, a.getUUID()).size() == 35 && io.github.phelllo.botmanager.world.NullMode.soldiers(server, b.getUUID()).size() == 35, "each player gets their own 35");
        // B pops their totem: only B's army falls.
        io.github.phelllo.botmanager.world.NullMode.collapse(server, b.getUUID(), b);
        check(h, io.github.phelllo.botmanager.world.NullMode.soldiers(server, a.getUUID()).size() == 35, "A's army must survive B's totem");
        check(h, io.github.phelllo.botmanager.world.NullMode.soldiers(server, b.getUUID()).isEmpty(), "B's army is gone");
        check(h, BotManager.data(server).teams.values().stream().anyMatch(t -> t.name.equals("NULL") && t.owner.equals(a.getUUID().toString())), "A keeps team NULL");
        h.succeed();
    }

    private BotEntity worker(GameTestHelper h, ServerPlayer p, ItemStack tool, String job) {
        BotEntity b = bot(h, p, "IDLE", "PASSIVE");
        if (!tool.isEmpty()) b.inventory.setItem(0, tool);
        act(p, b.record(), "job", job);
        check(h, b.record().settings.behavior().equals("IDLE") && b.record().settings.str("job").equals(job), "job action sets the job");
        return b;
    }

    @GameTest(maxTicks = 700)
    public void jobChopsWood(GameTestHelper h) {
        floor(h);
        ServerPlayer p = owner(h);
        BotEntity b = worker(h, p, new ItemStack(Items.IRON_AXE), "WOOD");
        h.setBlock(4, 2, 4, Blocks.OAK_LOG);
        h.setBlock(4, 3, 4, Blocks.OAK_LOG);
        h.succeedWhen(() -> {
            check(h, h.getBlockState(new BlockPos(4, 2, 4)).isAir() && h.getBlockState(new BlockPos(4, 3, 4)).isAir(), "both logs should be chopped, status " + b.brain.status());
            check(h, count(b, Items.OAK_LOG) >= 2, "the bot keeps the logs");
        });
    }

    @GameTest(maxTicks = 700)
    public void jobMinesOre(GameTestHelper h) {
        floor(h);
        ServerPlayer p = owner(h);
        BotEntity b = worker(h, p, new ItemStack(Items.IRON_PICKAXE), "MINE");
        h.setBlock(4, 2, 4, Blocks.IRON_ORE);
        h.succeedWhen(() -> {
            check(h, h.getBlockState(new BlockPos(4, 2, 4)).isAir(), "ore should be mined, status " + b.brain.status());
            check(h, count(b, Items.RAW_IRON) >= 1, "the bot keeps the raw iron");
        });
    }

    @GameTest(maxTicks = 700)
    public void jobWithoutPickaxeMinesNothing(GameTestHelper h) {
        floor(h);
        ServerPlayer p = owner(h);
        io.github.phelllo.botmanager.preset.PresetManager.SURVIVAL_FOR_TESTS.add(p.getUUID());
        BotEntity b = worker(h, p, ItemStack.EMPTY, "MINE");
        h.setBlock(4, 2, 4, Blocks.IRON_ORE);
        h.runAfterDelay(300, () -> {
            check(h, !h.getBlockState(new BlockPos(4, 2, 4)).isAir(), "iron ore can't be mined by hand");
            h.succeed();
        });
    }

    @GameTest(maxTicks = 700)
    public void jobHarvestsAndReplants(GameTestHelper h) {
        floor(h);
        ServerPlayer p = owner(h);
        BotEntity b = worker(h, p, new ItemStack(Items.WHEAT_SEEDS, 2), "FARM");
        h.setBlock(4, 1, 4, Blocks.FARMLAND);
        h.getLevel().setBlock(h.absolutePos(new BlockPos(4, 2, 4)), Blocks.WHEAT.defaultBlockState().setValue(net.minecraft.world.level.block.CropBlock.AGE, 7), 3);
        h.succeedWhen(() -> {
            var state = h.getBlockState(new BlockPos(4, 2, 4));
            check(h, state.is(Blocks.WHEAT) && state.getValue(net.minecraft.world.level.block.CropBlock.AGE) == 0, "wheat should be replanted, status " + b.brain.status());
            check(h, count(b, Items.WHEAT) >= 1, "the bot keeps the wheat");
        });
    }

    @GameTest(maxTicks = 300)
    public void survivalPresetsDoNotCopyItems(GameTestHelper h) {
        floor(h);
        ServerPlayer p = owner(h);
        PresetManager.SURVIVAL_FOR_TESTS.add(p.getUUID());
        BotEntity b = bot(h, p, "STAY", "PASSIVE");
        b.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.NETHERITE_SWORD));
        b.inventory.setItem(9, new ItemStack(Items.DIAMOND, 30));
        act(p, b.record(), "duplicate", "");
        var mine = BotManager.ownedBy(h.getLevel().getServer(), p.getUUID());
        BotRecord copy = mine.stream().filter(r -> r != b.record()).findFirst().orElse(null);
        check(h, copy != null && copy.entity != null, "duplicate exists");
        check(h, count(copy.entity, Items.DIAMOND) == 0, "survival duplicate copied the diamonds (creative=" + p.isCreative() + ", mode=" + p.gameMode() + ")");
        check(h, !copy.entity.getMainHandItem().is(Items.NETHERITE_SWORD), "survival duplicate copied the sword");
        check(h, count(b, Items.DIAMOND) == 30, "the original keeps its items");
        h.succeed();
    }

    @GameTest(maxTicks = 300)
    public void clipboardPresetRoundTrip(GameTestHelper h) {
        floor(h);
        ServerPlayer p = owner(h);
        BotEntity b = bot(h, p, "STAY", "PASSIVE");
        b.record().settings.set("name", "ClipBot");
        String text = PresetManager.fromRecord(b.record(), "").toString();
        PresetManager.delete("ClipBot");
        check(h, act(p, null, "presetImport", text).startsWith("Imported"), "import from clipboard text");
        check(h, PresetManager.list().contains("ClipBot"), "imported preset is saved");
        check(h, act(p, null, "presetImport", "not a preset").contains("doesn't contain"), "garbage is refused");
        PresetManager.delete("ClipBot");
        h.succeed();
    }

    @GameTest(maxTicks = 400)
    public void pvpNullRaidHuntsTheOwner(GameTestHelper h) {
        floor(h);
        ServerPlayer p = owner(h);
        p.getAbilities().invulnerable = false;
        var server = h.getLevel().getServer();
        String msg = act(p, null, "pvpNull", "6");
        var enemies = io.github.phelllo.botmanager.world.NullMode.enemies(server, p.getUUID());
        check(h, enemies.size() == 6, "6 raiders expected, got " + enemies.size() + " (" + msg + ")");
        check(h, io.github.phelllo.botmanager.world.NullMode.soldiers(server, p.getUUID()).isEmpty(), "a raid is not the friendly army");
        check(h, enemies.stream().anyMatch(r -> r.settings.name().startsWith("SpokeIsHere")), "Spoke leads the raid");
        BotRecord commander = enemies.stream().filter(r -> r.settings.str("nullRole").equals("COMMANDER")).findFirst().orElse(null);
        check(h, commander != null && commander.entity.getItemBySlot(EquipmentSlot.CHEST).is(Items.ELYTRA) && commander.entity.getMainHandItem().is(Items.MACE), "the commander has an elytra and a mace");
        check(h, count(commander.entity, Items.FIREWORK_ROCKET) >= 3, "the commander carries rockets");
        check(h, enemies.stream().allMatch(r -> count(r.entity, Items.COBBLESTONE) >= 64 && count(r.entity, Items.NETHERITE_PICKAXE) == 1), "raiders carry blocks and a pickaxe");
        check(h, enemies.stream().allMatch(r -> !BotManager.isFriendly(r, p)), "raiders are not friendly to their owner");
        check(h, enemies.stream().allMatch(r -> BotTargeting.find(r.entity, h.getLevel()) == p), "raiders pick their owner as the target");
        check(h, enemies.stream().allMatch(r -> r.entity.distanceTo(p) > 12), "raiders start far away, nearest " + enemies.stream().mapToDouble(r -> r.entity.distanceTo(p)).min().orElse(0));
        check(h, act(p, null, "pvpNull", "6").contains("already"), "only one raid at a time");
        check(h, act(p, null, "pvpClear", "").contains("Removed 6"), "remove all enemies");
        check(h, io.github.phelllo.botmanager.world.NullMode.enemies(server, p.getUUID()).isEmpty(), "no enemies left");
        h.succeed();
    }

    @GameTest(maxTicks = 400)
    public void pvpOnAndOffSwitchSides(GameTestHelper h) {
        floor(h);
        ServerPlayer p = owner(h);
        p.getAbilities().invulnerable = false;
        BotEntity b = bot(h, p, "FOLLOW", "PASSIVE");
        check(h, BotManager.isFriendly(b.record(), p), "friends by default");
        act(p, null, "all", "pvpOn");
        check(h, b.record().settings.bool("pvpEnemy") && !BotManager.isFriendly(b.record(), p), "pvpOn makes the bot an enemy");
        check(h, BotTargeting.find(b, h.getLevel()) == p, "the enemy targets its owner");
        act(p, null, "all", "pvpOff");
        check(h, !b.record().settings.bool("pvpEnemy") && BotManager.isFriendly(b.record(), p), "pvpOff makes it a friend again");
        h.succeed();
    }

    @GameTest(maxTicks = 400)
    public void pvpFriendsFightEnemies(GameTestHelper h) {
        floor(h);
        ServerPlayer p = owner(h);
        BotEntity ally = bot(h, p, "FOLLOW", "AGGRESSIVE");
        BotEntity foe = bot(h, p, "IDLE", "AGGRESSIVE");
        foe.record().settings.tag.putBoolean("pvpEnemy", true);
        foe.snapTo(ally.getX() + 3, ally.getY(), ally.getZ());
        check(h, BotTargeting.find(ally, h.getLevel()) == foe, "a friendly bot fights the enemy bot");
        check(h, !BotManager.isFriendly(ally.record(), foe) && !BotManager.isFriendly(foe.record(), ally), "sides are not friendly to each other");
        h.succeed();
    }

    @GameTest(maxTicks = 400)
    public void pvpFighterDatabase(GameTestHelper h) {
        floor(h);
        ServerPlayer p = owner(h);
        PresetManager.SURVIVAL_FOR_TESTS.add(p.getUUID());
        var server = h.getLevel().getServer();
        BotEntity b = bot(h, p, "STAY", "PASSIVE");
        b.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.DIAMOND_SWORD));
        b.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.NETHERITE_CHESTPLATE));
        String fname = "Fighter" + (System.nanoTime() % 100000);
        check(h, act(p, b.record(), "fighterSave", fname).startsWith("Saved"), "save the fighter");
        check(h, io.github.phelllo.botmanager.preset.FighterStore.list().contains(fname), "fighter is in the database");
        int before = BotManager.ownedBy(server, p.getUUID()).size();
        check(h, act(p, null, "fighterSpawn", fname, "3:fight").contains("3 x"), "spawn 3 enemy copies");
        var all = BotManager.ownedBy(server, p.getUUID());
        var copies = all.stream().filter(r -> r.settings.bool("pvpEnemy")).toList();
        check(h, all.size() == before + 3 && copies.size() == 3, "three enemy copies, got " + copies.size());
        check(h, copies.stream().allMatch(r -> r.entity.getMainHandItem().is(Items.DIAMOND_SWORD) && r.entity.getItemBySlot(EquipmentSlot.CHEST).is(Items.NETHERITE_CHESTPLATE)), "copies keep the saved gear even in survival");
        check(h, act(p, null, "fighterSpawn", fname, "2:ally").contains("2 x"), "spawn 2 allies");
        long allies = BotManager.ownedBy(server, p.getUUID()).stream().filter(r -> !r.settings.bool("pvpEnemy") && r.entity != null && r.entity.getMainHandItem().is(Items.DIAMOND_SWORD) && r != b.record()).count();
        check(h, allies == 2, "two ally copies, got " + allies);
        io.github.phelllo.botmanager.preset.FighterStore.delete(fname);
        check(h, !io.github.phelllo.botmanager.preset.FighterStore.list().contains(fname), "fighter deleted");
        act(p, null, "pvpClear", "");
        h.succeed();
    }

    @GameTest(maxTicks = 600)
    public void pvpEnemyDiesForGood(GameTestHelper h) {
        floor(h);
        ServerPlayer p = owner(h);
        var server = h.getLevel().getServer();
        BotEntity b = bot(h, p, "IDLE", "AGGRESSIVE");
        b.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.DIAMOND_SWORD));
        b.record().settings.tag.putBoolean("pvpEnemy", true);
        java.util.UUID id = b.record().id;
        b.kill(h.getLevel());
        h.runAfterDelay(40, () -> {
            check(h, !BotManager.data(server).bots.containsKey(id), "a dead enemy does not respawn");
            check(h, h.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(h.absolutePos(BlockPos.ZERO)).inflate(20)).stream().anyMatch(i -> i.getItem().is(Items.DIAMOND_SWORD)), "its gear drops");
            h.succeed();
        });
    }

    @GameTest(maxTicks = 900)
    public void pvpEnemyDigsThroughRock(GameTestHelper h) {
        floor(h);
        ServerPlayer p = owner(h);
        BotEntity b = bot(h, p, "IDLE", "AGGRESSIVE");
        b.inventory.setItem(0, new ItemStack(Items.IRON_PICKAXE));
        b.record().settings.tag.putBoolean("dig", true);
        b.record().settings.tag.putBoolean("build", false);
        // A full wall of stone between the bot (x=1) and the target (x=6).
        for (int z = 0; z < 8; z++) for (int y = 2; y <= 7; y++) h.setBlock(4, y, z, Blocks.STONE);
        Mob target = dummy(h, 6, 2);
        tough(target);
        b.snapTo(h.absoluteVec(new Vec3(1.5, 2, 2.5)).x, h.absoluteVec(new Vec3(1.5, 2, 2.5)).y, h.absoluteVec(new Vec3(1.5, 2, 2.5)).z);
        b.brain.orderAttack(target);
        h.succeedWhen(() -> {
            boolean open = false;
            for (int z = 0; z < 8; z++) if (h.getBlockState(new BlockPos(4, 2, z)).isAir()) open = true;
            check(h, open, "the bot should dig into the wall, status " + b.brain.status());
            check(h, b.getX() > h.absoluteVec(new Vec3(4.5, 2, 2)).x - 0.5, "the bot should be through the wall, x=" + b.getX() + ", status " + b.brain.status());
        });
    }

    @GameTest(maxTicks = 900)
    public void reachModeDigsToOwnerBehindRock(GameTestHelper h) {
        floor(h);
        ServerPlayer p = owner(h);
        for (int z = 0; z < 8; z++) for (int y = 2; y <= 7; y++) h.setBlock(4, y, z, Blocks.STONE);
        Vec3 at = h.absoluteVec(new Vec3(6.5, 2, 2.5));
        p.teleportTo(at.x, at.y, at.z);
        BotEntity b = bot(h, p, "FOLLOW", "PASSIVE");
        b.record().settings.set("followDist", "2");
        b.inventory.setItem(0, new ItemStack(Items.IRON_PICKAXE));
        b.record().settings.tag.putBoolean("dig", true);
        b.record().settings.tag.putBoolean("build", false);
        b.record().settings.tag.putBoolean("reach", true);
        Vec3 from = h.absoluteVec(new Vec3(1.5, 2, 2.5));
        b.snapTo(from.x, from.y, from.z);
        h.succeedWhen(() -> check(h, b.getX() > h.absoluteVec(new Vec3(4.5, 2, 2)).x - 0.5, "did not tunnel to owner, x=" + b.getX() + " " + b.brain.status()));
    }

    @GameTest(maxTicks = 100)
    public void enemyCannotBeOpenedLikeAChest(GameTestHelper h) {
        floor(h);
        ServerPlayer p = owner(h);
        io.github.phelllo.botmanager.world.NullMode.spawn(p, 1, true);
        BotRecord r = BotManager.ownedBy(h.getLevel().getServer(), p.getUUID()).get(0);
        check(h, r.settings.bool("pvpEnemy"), "setup");
        check(h, r.entity.interact(p, net.minecraft.world.InteractionHand.MAIN_HAND, net.minecraft.world.phys.Vec3.ZERO) != net.minecraft.world.InteractionResult.SUCCESS, "enemy inventory must not open");
        h.succeed();
    }

    @GameTest(maxTicks = 100)
    public void everyNullSoldierHasPickaxeAndAxe(GameTestHelper h) {
        floor(h);
        ServerPlayer p = owner(h);
        act(p, null, "nullSpawn", "");
        for (BotRecord r : io.github.phelllo.botmanager.world.NullMode.soldiers(h.getLevel().getServer(), p.getUUID())) {
            check(h, count(r.entity, Items.NETHERITE_PICKAXE) == 1 && count(r.entity, Items.NETHERITE_AXE) == 1, r.settings.name() + " lacks pickaxe or axe");
        }
        h.succeed();
    }

    // ---------- 1.11 intelligence layer
    private Mob mob(GameTestHelper h, net.minecraft.world.entity.EntityType<? extends Mob> type, double x, double z) {
        return h.spawnWithNoFreeWill(type, new BlockPos((int) x, 2, (int) z));
    }

    @GameTest(maxTicks = 40)
    public void personalitiesAreStableAndDifferent(GameTestHelper h) {
        floor(h);
        ServerPlayer p = owner(h);
        java.util.Set<String> seen = new java.util.HashSet<>();
        for (int i = 0; i < 8; i++) {
            BotEntity b = bot(h, p, "IDLE", "PASSIVE");
            var a = b.brain.mind().personality();
            check(h, a.equals(b.brain.mind().personality()), "personality changed between calls");
            check(h, a.equals(io.github.phelllo.botmanager.ai.mind.Personality.of(b.record().id)), "personality is not derived from the record id");
            for (float v : new float[]{a.bravery(), a.aggression(), a.curiosity(), a.sociability(), a.carefulness(), a.alertness()})
                check(h, v >= 0.1f && v <= 0.95f, "trait out of range " + v);
            seen.add(a.bravery() + ":" + a.curiosity());
        }
        check(h, seen.size() >= 6, "bots should differ from each other, got " + seen.size() + " different");
        h.succeed();
    }

    @GameTest(maxTicks = 40)
    public void memoryIsSavedAndLoaded(GameTestHelper h) {
        floor(h);
        ServerPlayer p = owner(h);
        BotEntity b = bot(h, p, "IDLE", "PASSIVE");
        var mem = b.record().memory();
        java.util.UUID villain = java.util.UUID.randomUUID();
        mem.addDanger(new BlockPos(10, 64, 10), "lava", 2f);
        mem.addDanger(new BlockPos(11, 64, 11), "lava", 1f);
        mem.foe("creeper").hurt += 14;
        mem.foe("zombie").kills += 5;
        mem.addGrudge(villain, 6f);
        mem.markVisited(new BlockPos(100, 64, 100));
        CompoundTag tag = new CompoundTag();
        mem.write(tag);
        var back = io.github.phelllo.botmanager.ai.mind.BotMemory.read(tag);
        check(h, back.dangerCount() == 1 && back.dangerNear(new Vec3(10, 64, 10), 5, "lava") >= 3f, "nearby dangers should merge and survive saving");
        check(h, back.threatFactor("creeper") > 1.2f && back.threatFactor("zombie") < 1f, "foe experience lost");
        check(h, back.grudge(villain) == 6f, "grudge lost");
        check(h, back.wasVisited(new BlockPos(101, 64, 99)) && !back.wasVisited(new BlockPos(400, 64, 400)), "visited cells lost");
        // And it goes through the real record save/load too.
        BotRecord loaded = BotRecord.load(b.record().save());
        check(h, loaded.memory().dangerCount() == 1, "memory must survive BotRecord save and load");
        h.succeed();
    }

    @GameTest(maxTicks = 120)
    public void botLearnsFromDamage(GameTestHelper h) {
        floor(h);
        ServerPlayer p = owner(h);
        BotEntity b = bot(h, p, "STAY", "PASSIVE");
        Mob zombie = mob(h, EntityTypes.ZOMBIE, 5, 5);
        h.runAfterDelay(5, () -> b.hurtServer(h.getLevel(), h.getLevel().damageSources().mobAttack(zombie), 4f));
        h.runAfterDelay(40, () -> b.hurtServer(h.getLevel(), h.getLevel().damageSources().fall(), 3f));
        h.runAfterDelay(90, () -> {
            var mem = b.record().memory();
            check(h, mem.peekFoe("zombie") != null && mem.peekFoe("zombie").hurt >= 3.9f, "bot did not remember the zombie that hurt it");
            check(h, mem.dangerNear(b.position(), 3, "fall") > 0, "bot did not remember where it took fall damage");
            check(h, mem.threatFactor("zombie") > 1f, "a mob that hurt it should now count as more dangerous");
            h.succeed();
        });
    }

    @GameTest(maxTicks = 120)
    public void botRemembersWhereItDied(GameTestHelper h) {
        floor(h);
        ServerPlayer p = owner(h);
        BotEntity b = bot(h, p, "STAY", "PASSIVE");
        BotRecord r = b.record();
        Vec3[] where = new Vec3[1];
        h.runAfterDelay(5, () -> {
            where[0] = b.position();
            b.kill(h.getLevel());
        });
        h.runAfterDelay(30, () -> {
            check(h, r.memory().dangerCount() >= 1, "death spot not remembered");
            check(h, r.memory().dangerNear(where[0], 3, "death") >= 3f, "death spot should be a strong memory");
            h.succeed();
        });
    }

    @GameTest(maxTicks = 160)
    public void awarenessJudgesThreat(GameTestHelper h) {
        floor(h);
        ServerPlayer p = owner(h);
        BotEntity b = bot(h, p, "STAY", "AGGRESSIVE");
        b.record().settings.set("anger", "true");
        for (int i = 0; i < 6; i++) mob(h, EntityTypes.ZOMBIE, 3 + i % 4, 3 + i / 2);
        mob(h, EntityTypes.CREEPER, 2, 3);
        h.succeedWhen(() -> {
            var aw = b.brain.mind().aw;
            check(h, aw.hostiles.size() >= 6, "bot sees only " + aw.hostiles.size() + " enemies");
            check(h, aw.creeperNear, "bot did not notice the creeper");
            check(h, aw.ratio > 1f, "six zombies and a creeper should look dangerous, ratio " + aw.ratio);
            check(h, b.brain.mind().style() == io.github.phelllo.botmanager.ai.mind.Mind.Style.GUARDED || b.brain.mind().guarded() || b.brain.mind().aw.ratio > 1f, "should not stay careless");
        });
    }

    @GameTest(maxTicks = 100)
    public void urgentEnemyWinsOverFarOne(GameTestHelper h) {
        floor(h);
        ServerPlayer p = owner(h);
        BotEntity b = bot(h, p, "STAY", "AGGRESSIVE");
        b.record().settings.set("range", "12");
        Mob far = mob(h, EntityTypes.ZOMBIE, 7, 1);
        Mob creeper = mob(h, EntityTypes.CREEPER, 3, 2);
        h.runAfterDelay(30, () -> {
            var pick = b.brain.mind().prioritize(far);
            check(h, pick == creeper, "a creeper next to the bot should come first, got " + pick);
            h.succeed();
        });
    }

    @GameTest(maxTicks = 60)
    public void botDoesNotChaseFarFromOwner(GameTestHelper h) {
        floor(h);
        ServerPlayer p = owner(h);
        BotEntity b = bot(h, p, "FOLLOW", "AGGRESSIVE");
        Mob near = mob(h, EntityTypes.ZOMBIE, 5, 5);
        var level = h.getLevel();
        Mob far = EntityTypes.ZOMBIE.create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        Vec3 at = p.position().add(80, 0, 0);
        far.setPos(at.x, at.y, at.z);
        far.setNoAi(true);
        level.addFreshEntity(far);
        var mind = b.brain.mind();
        check(h, mind.allowChase(near, p, false, "FOLLOW"), "a mob next to the owner should be fought");
        check(h, !mind.allowChase(far, p, false, "FOLLOW"), "a mob 80 blocks from the owner should not be chased");
        check(h, mind.allowChase(far, p, true, "FOLLOW"), "an explicit attack order always counts");
        far.discard();
        h.succeed();
    }

    @GameTest(maxTicks = 200)
    public void botNoticesEnemyBeforeReacting(GameTestHelper h) {
        floor(h);
        ServerPlayer p = owner(h);
        BotEntity b = bot(h, p, "STAY", "AGGRESSIVE");
        mob(h, EntityTypes.ZOMBIE, 4, 4);
        boolean[] seen = {false};
        h.onEachTick(() -> {
            if (b.brain.mind().reacting() && b.brain.target() != null) seen[0] = true;
        });
        h.runAfterDelay(120, () -> {
            check(h, seen[0], "bot should spend a few ticks noticing a new enemy");
            check(h, b.brain.target() != null, "but it should engage afterwards");
            h.succeed();
        });
    }

    @GameTest(maxTicks = 60)
    public void experienceMakesBotsFasterAndSteadier(GameTestHelper h) {
        floor(h);
        ServerPlayer p = owner(h);
        BotEntity b = bot(h, p, "IDLE", "PASSIVE");
        var mind = b.brain.mind();
        int rookie = 0, elite = 0;
        for (int i = 0; i < 40; i++) rookie += mind.reactionTicks();
        check(h, mind.experienceLabel().equals("Rookie"), "new bots are rookies");
        b.record().kills = 200;
        check(h, mind.experienceLabel().equals("Elite"), "200 kills should be elite");
        for (int i = 0; i < 40; i++) elite += mind.reactionTicks();
        check(h, elite < rookie, "elite bots must react faster: " + elite + " vs " + rookie);
        h.succeed();
    }

    @GameTest(maxTicks = 60)
    public void repeatedStuckSpotsAreLearned(GameTestHelper h) {
        floor(h);
        ServerPlayer p = owner(h);
        BotEntity b = bot(h, p, "IDLE", "PASSIVE");
        var mind = b.brain.mind();
        check(h, !mind.stuckBefore(), "no history yet");
        mind.onStuck();
        mind.onStuck();
        check(h, mind.stuckBefore(), "after getting stuck twice here the bot should react sooner next time");
        h.succeed();
    }

    @GameTest(maxTicks = 300)
    public void calmBotsLookAroundWithoutWandering(GameTestHelper h) {
        floor(h);
        ServerPlayer p = owner(h);
        BotEntity b = bot(h, p, "STAY", "PASSIVE");
        Vec3 start = b.position();
        float[] turned = {0};
        float[] last = {b.getYHeadRot()};
        h.onEachTick(() -> {
            turned[0] += Math.abs(net.minecraft.util.Mth.wrapDegrees(b.getYHeadRot() - last[0]));
            last[0] = b.getYHeadRot();
        });
        h.runAfterDelay(250, () -> {
            check(h, turned[0] > 40, "a bot standing around should look about, turned only " + turned[0]);
            check(h, b.position().distanceTo(start) < 1.5, "calm bots do not wander");
            h.succeed();
        });
    }

    @GameTest(maxTicks = 700)
    public void livelyIdleBotsExploreAndRememberPlaces(GameTestHelper h) {
        floor(h);
        ServerPlayer p = owner(h);
        BotEntity b = bot(h, p, "IDLE", "PASSIVE");
        b.record().settings.set("natural", "LIVELY");
        Vec3 start = b.position();
        double[] far = {0};
        h.onEachTick(() -> far[0] = Math.max(far[0], b.position().distanceTo(start)));
        h.runAfterDelay(650, () -> {
            check(h, far[0] > 2.5, "a lively idle bot should wander, moved only " + far[0]);
            check(h, b.record().memory().visitedCount() >= 1, "it should remember the places it visited");
            h.succeed();
        });
    }

    @GameTest(maxTicks = 300)
    public void offModeKeepsOldRoboticBehaviour(GameTestHelper h) {
        floor(h);
        ServerPlayer p = owner(h);
        BotEntity b = bot(h, p, "IDLE", "PASSIVE");
        b.record().settings.set("natural", "OFF");
        Vec3 start = b.position();
        h.runAfterDelay(200, () -> {
            check(h, b.position().distanceTo(start) < 1.0, "OFF must not move idle bots");
            h.succeed();
        });
    }

    @GameTest(maxTicks = 300)
    public void manyBotsStayCheap(GameTestHelper h) {
        floor(h);
        ServerPlayer p = owner(h);
        java.util.List<BotEntity> bots = new java.util.ArrayList<>();
        for (int i = 0; i < 100; i++) {
            BotEntity b = bot(h, p, "IDLE", "PASSIVE");
            Vec3 spot = h.absoluteVec(new Vec3(0.5 + i % 8, 2, 0.5 + (i / 8) % 8));
            b.snapTo(spot.x, spot.y, spot.z);
            bots.add(b);
        }
        int[] before = new int[1];
        h.runAfterDelay(20, () -> before[0] = io.github.phelllo.botmanager.ai.mind.Mind.SCANS.get());
        h.runAfterDelay(220, () -> {
            int scans = io.github.phelllo.botmanager.ai.mind.Mind.SCANS.get() - before[0];
            // 200 ticks, interval is at least 10 + bots/12, so each bot scans at most ~10 times.
            check(h, scans <= 100 * 12 + 300, "too many awareness scans: " + scans);
            check(h, scans >= 100 * 3, "the bots stopped thinking: " + scans);
            for (BotEntity b : bots) BotManager.delete(p, b.record());
            h.succeed();
        });
    }

    // ---------- 1.12 everything is a setting
    @GameTest(maxTicks = 40)
    public void brainSettingsHaveDefaultsAndLimits(GameTestHelper h) {
        floor(h);
        ServerPlayer p = owner(h);
        BotEntity b = bot(h, p, "IDLE", "PASSIVE");
        var st = b.record().settings;
        for (String f : io.github.phelllo.botmanager.appearance.BotSettings.BRAIN_FLAGS) check(h, st.tag.getBooleanOr(f, false), f + " should default to on");
        check(h, st.num("reaction") == 100 && st.num("leash") == 0 && st.str("fightStyle").equals("AUTO"), "numeric defaults");
        check(h, !st.set("fightStyle", "NONSENSE"), "bad fight style rejected");
        st.set("leash", "999");
        check(h, st.num("leash") == 80, "leash is limited to 80");
        st.set("reaction", "-5");
        check(h, st.num("reaction") == 0, "reaction is limited to 0");
        check(h, !st.set("tBravery", "abc"), "garbage rejected");
        h.succeed();
    }

    @GameTest(maxTicks = 40)
    public void customPersonalityOverridesAutomatic(GameTestHelper h) {
        floor(h);
        ServerPlayer p = owner(h);
        BotEntity b = bot(h, p, "IDLE", "PASSIVE");
        var mind = b.brain.mind();
        var auto = mind.personality();
        act(p, b.record(), "set", "95", "tBravery");
        check(h, !b.record().settings.bool("traitsAuto"), "editing a trait switches to a custom personality");
        var custom = mind.personality();
        check(h, Math.abs(custom.bravery() - 0.95f) < 0.01f, "bravery not applied: " + custom.bravery());
        check(h, Math.abs(custom.curiosity() - auto.curiosity()) < 0.02f, "the other traits should start from the automatic ones");
        act(p, b.record(), "set", "true", "traitsAuto");
        check(h, Math.abs(mind.personality().bravery() - auto.bravery()) < 0.001f, "turning automatic back on restores the original personality");
        h.succeed();
    }

    @GameTest(maxTicks = 200)
    public void mindSwitchOffDisablesDecisions(GameTestHelper h) {
        floor(h);
        ServerPlayer p = owner(h);
        BotEntity b = bot(h, p, "STAY", "AGGRESSIVE");
        act(p, b.record(), "set", "false", "mindSmart");
        for (int i = 0; i < 6; i++) mob(h, EntityTypes.ZOMBIE, 3 + i % 4, 3 + i / 2);
        Mob far = mob(h, EntityTypes.ZOMBIE, 7, 1);
        h.runAfterDelay(80, () -> {
            var mind = b.brain.mind();
            check(h, mind.style() == io.github.phelllo.botmanager.ai.mind.Mind.Style.STANDARD, "no style decisions when the mind is off");
            check(h, !mind.reacting(), "no reaction delay when the mind is off");
            check(h, mind.prioritize(far) == far, "no target switching when the mind is off");
            check(h, mind.allowChase(far, p, false, "FOLLOW"), "no leash when the mind is off");
            h.succeed();
        });
    }

    @GameTest(maxTicks = 120)
    public void learningCanBeSwitchedOff(GameTestHelper h) {
        floor(h);
        ServerPlayer p = owner(h);
        BotEntity b = bot(h, p, "STAY", "PASSIVE");
        act(p, b.record(), "set", "false", "learn");
        Mob zombie = mob(h, EntityTypes.ZOMBIE, 5, 5);
        h.runAfterDelay(5, () -> b.hurtServer(h.getLevel(), h.getLevel().damageSources().mobAttack(zombie), 4f));
        h.runAfterDelay(30, () -> b.hurtServer(h.getLevel(), h.getLevel().damageSources().fall(), 3f));
        h.runAfterDelay(70, () -> {
            var mem = b.record().memory();
            check(h, mem.peekFoe("zombie") == null && mem.dangerCount() == 0, "with learning off the bot must remember nothing");
            h.succeed();
        });
    }

    @GameTest(maxTicks = 80)
    public void brainNumbersAreUsed(GameTestHelper h) {
        floor(h);
        ServerPlayer p = owner(h);
        BotEntity b = bot(h, p, "FOLLOW", "AGGRESSIVE");
        var mind = b.brain.mind();
        act(p, b.record(), "set", "0", "reaction");
        check(h, mind.reactionTicks() == 0, "reaction 0 means instant");
        act(p, b.record(), "set", "300", "reaction");
        int slow = 0;
        for (int i = 0; i < 20; i++) slow += mind.reactionTicks();
        act(p, b.record(), "set", "100", "reaction");
        int normal = 0;
        for (int i = 0; i < 20; i++) normal += mind.reactionTicks();
        check(h, slow > normal * 2, "300% should be much slower than 100%: " + slow + " vs " + normal);
        act(p, b.record(), "set", "80", "eatAt");
        check(h, Math.abs(mind.eatThreshold() - 0.8f) < 0.001f, "eat threshold from setting");
        act(p, b.record(), "set", "6", "leash");
        check(h, mind.leash() == 6, "custom leash");
        Mob nearOwner = mob(h, EntityTypes.ZOMBIE, 7, 7);
        Vec3 o = p.position();
        nearOwner.setPos(o.x + 9, o.y, o.z);
        check(h, !mind.allowChase(nearOwner, p, false, "FOLLOW"), "an enemy 9 blocks from me is beyond a 6 block leash");
        act(p, b.record(), "set", "false", "chaseLeash");
        check(h, mind.allowChase(nearOwner, p, false, "FOLLOW"), "leash off allows the chase");
        h.succeed();
    }

    @GameTest(maxTicks = 200)
    public void fightStyleCanBeForced(GameTestHelper h) {
        floor(h);
        ServerPlayer p = owner(h);
        BotEntity b = bot(h, p, "STAY", "AGGRESSIVE");
        act(p, b.record(), "set", "GUARDED", "fightStyle");
        mob(h, EntityTypes.ZOMBIE, 4, 4);
        h.succeedWhen(() -> check(h, b.brain.mind().style() == io.github.phelllo.botmanager.ai.mind.Mind.Style.GUARDED, "forced style not used: " + b.brain.mind().style()));
    }

    @GameTest(maxTicks = 300)
    public void lookAroundSwitchStopsHeadMovement(GameTestHelper h) {
        floor(h);
        ServerPlayer p = owner(h);
        BotEntity b = bot(h, p, "STAY", "PASSIVE");
        act(p, b.record(), "set", "false", "lookAround");
        float[] turned = {0};
        float[] last = {b.getYHeadRot()};
        h.onEachTick(() -> {
            if (b.tickCount > 40) turned[0] += Math.abs(net.minecraft.util.Mth.wrapDegrees(b.getYHeadRot() - last[0]));
            last[0] = b.getYHeadRot();
        });
        h.runAfterDelay(250, () -> {
            check(h, turned[0] < 15, "with look-around off the head should stay still, turned " + turned[0]);
            h.succeed();
        });
    }

    @GameTest(maxTicks = 60)
    public void brainCanBeResetAndCopied(GameTestHelper h) {
        floor(h);
        ServerPlayer p = owner(h);
        BotEntity a = bot(h, p, "IDLE", "PASSIVE");
        BotEntity c = bot(h, p, "IDLE", "PASSIVE");
        act(p, a.record(), "set", "false", "learn");
        act(p, a.record(), "set", "40", "leash");
        act(p, a.record(), "set", "LIVELY", "natural");
        act(p, a.record(), "set", "90", "tCuriosity");
        act(p, a.record(), "brainCopyAll", "");
        var cs = c.record().settings;
        check(h, !cs.tag.getBooleanOr("learn", true) && cs.num("leash") == 40 && cs.str("natural").equals("LIVELY") && cs.num("tCuriosity") == 90 && !cs.bool("traitsAuto"), "settings were not copied to the other bot");
        act(p, a.record(), "brainReset", "");
        var as = a.record().settings;
        check(h, as.tag.getBooleanOr("learn", false) && as.num("leash") == 0 && as.str("natural").equals("CALM") && as.bool("traitsAuto") && !as.tag.contains("tCuriosity"), "reset did not restore defaults");
        h.succeed();
    }

    @GameTest(maxTicks = 1200)
    public void stuckHelpTunnelsToOwnerBehindRock(GameTestHelper h) {
        floor(h);
        ServerPlayer p = owner(h);
        for (int z = 0; z < 8; z++) for (int y = 2; y <= 7; y++) h.setBlock(4, y, z, Blocks.STONE);
        Vec3 at = h.absoluteVec(new Vec3(7.5, 2, 2.5));
        p.teleportTo(at.x, at.y, at.z);
        BotEntity b = bot(h, p, "FOLLOW", "PASSIVE");
        b.record().settings.set("followDist", "2");
        b.record().settings.tag.putBoolean("dig", false);
        b.record().settings.tag.putBoolean("build", false);
        b.record().settings.tag.putBoolean("stuckHelp", true);
        b.record().settings.tag.putBoolean("teleport", false);
        b.inventory.setItem(0, new ItemStack(Items.IRON_PICKAXE));
        Vec3 from = h.absoluteVec(new Vec3(1.5, 2, 2.5));
        b.snapTo(from.x, from.y, from.z);
        h.succeedWhen(() -> check(h, h.relativeVec(b.position()).x > 4.0, "stuck help did not get the bot through, relative x=" + h.relativeVec(b.position()).x + " " + b.brain.status()));
    }

    @GameTest(maxTicks = 900)
    public void withoutStuckHelpBotStaysBehindRock(GameTestHelper h) {
        floor(h);
        ServerPlayer p = owner(h);
        for (int z = 0; z < 8; z++) for (int y = 2; y <= 7; y++) h.setBlock(4, y, z, Blocks.STONE);
        Vec3 at = h.absoluteVec(new Vec3(7.5, 2, 2.5));
        p.teleportTo(at.x, at.y, at.z);
        BotEntity b = bot(h, p, "FOLLOW", "PASSIVE");
        b.record().settings.set("followDist", "2");
        b.record().settings.tag.putBoolean("dig", false);
        b.record().settings.tag.putBoolean("build", false);
        b.record().settings.tag.putBoolean("stuckHelp", false);
        b.inventory.setItem(0, new ItemStack(Items.IRON_PICKAXE));
        Vec3 from = h.absoluteVec(new Vec3(1.5, 2, 2.5));
        b.snapTo(from.x, from.y, from.z);
        b.record().settings.tag.putBoolean("teleport", false);
        h.runAfterDelay(500, () -> {
            check(h, h.relativeVec(b.position()).x < 4.0, "the switch is off, so the bot must not dig through, relative x=" + h.relativeVec(b.position()).x);
            h.succeed();
        });
    }

    @GameTest(maxTicks = 700)
    public void stuckHelpPearlsToOwner(GameTestHelper h) {
        floor(h);
        ServerPlayer p = owner(h);
        for (int z = 0; z < 8; z++) for (int y = 2; y <= 7; y++) h.setBlock(4, y, z, Blocks.STONE);
        Vec3 at = h.absoluteVec(new Vec3(7.5, 2, 2.5));
        p.teleportTo(at.x, at.y, at.z);
        BotEntity b = bot(h, p, "FOLLOW", "PASSIVE");
        b.record().settings.set("followDist", "2");
        b.record().settings.tag.putBoolean("stuckHelp", true);
        b.record().settings.tag.putBoolean("build", false);
        b.inventory.setItem(0, new ItemStack(Items.ENDER_PEARL, 4));
        Vec3 from = h.absoluteVec(new Vec3(0.5, 2, 2.5));
        b.snapTo(from.x, from.y, from.z);
        b.record().settings.tag.putBoolean("teleport", false);
        h.succeedWhen(() -> check(h, h.relativeVec(b.position()).x > 4.5, "pearl did not carry the bot past the wall, relative x=" + h.relativeVec(b.position()).x + " " + b.brain.status()));
    }

    @GameTest(maxTicks = 200)
    public void followerWalksWhenCloseAndRunsWhenFar(GameTestHelper h) {
        floor(h);
        ServerPlayer p = owner(h);
        BotEntity near = bot(h, p, "FOLLOW", "PASSIVE");
        near.record().settings.set("followDist", "2");
        Vec3 n0 = h.absoluteVec(new Vec3(1.5, 2, 3.5));
        near.snapTo(n0.x, n0.y, n0.z);
        Vec3 at = h.absoluteVec(new Vec3(6.5, 2, 3.5));
        p.teleportTo(at.x, at.y, at.z);
        boolean[] sprinted = {false};
        h.onEachTick(() -> {
            if (near.distanceTo(p) > 2.5 && near.isSprinting()) sprinted[0] = true;
        });
        h.runAfterDelay(120, () -> {
            check(h, !sprinted[0], "a follower 5 blocks away should walk, not sprint");
            check(h, near.distanceTo(p) < 3.5, "but it must still arrive, dist " + near.distanceTo(p));
            h.succeed();
        });
    }

    @GameTest(maxTicks = 200)
    public void followerRunsWhenFarBehind(GameTestHelper h) {
        floor(h);
        ServerPlayer p = owner(h);
        BotEntity far = bot(h, p, "FOLLOW", "PASSIVE");
        far.record().settings.set("followDist", "2");
        Vec3 f0 = h.absoluteVec(new Vec3(0.5, 2, 0.5));
        far.snapTo(f0.x, f0.y, f0.z);
        Vec3 at = h.absoluteVec(new Vec3(7.5, 2, 7.5));
        p.teleportTo(at.x, at.y, at.z);
        boolean[] sprinted = {false};
        h.onEachTick(() -> {
            if (far.isSprinting()) sprinted[0] = true;
        });
        h.runAfterDelay(80, () -> {
            check(h, sprinted[0], "a follower 10 blocks behind should run to catch up");
            h.succeed();
        });
    }

    @GameTest(maxTicks = 300)
    public void runningBotsHopRarelyNotConstantly(GameTestHelper h) {
        floor(h);
        ServerPlayer p = owner(h);
        BotEntity b = bot(h, p, "PATROL", "PASSIVE");
        // Run back and forth over a long distance and count jumps.
        Vec3 a = h.absoluteVec(new Vec3(0.5, 2, 0.5)), c = h.absoluteVec(new Vec3(7.5, 2, 7.5));
        b.snapTo(a.x, a.y, a.z);
        b.record().patrol.add(net.minecraft.core.BlockPos.containing(c));
        b.record().patrol.add(net.minecraft.core.BlockPos.containing(a));
        int[] jumps = {0};
        boolean[] wasGround = {true};
        h.onEachTick(() -> {
            if (wasGround[0] && !b.onGround() && b.getDeltaMovement().y > 0.3) jumps[0]++;
            wasGround[0] = b.onGround();
        });
        h.runAfterDelay(250, () -> {
            check(h, jumps[0] <= 6, "bot hopped " + jumps[0] + " times in 250 ticks, that is bunny-hopping");
            h.succeed();
        });
    }
}
