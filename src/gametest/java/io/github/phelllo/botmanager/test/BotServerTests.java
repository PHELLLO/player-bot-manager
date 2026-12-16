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
        BotConfig.get().maxBots = 200;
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
        BotConfig.get().maxBots = 200;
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
}
