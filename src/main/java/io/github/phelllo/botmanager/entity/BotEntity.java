package io.github.phelllo.botmanager.entity;

import io.github.phelllo.botmanager.ai.BotBrain;
import io.github.phelllo.botmanager.appearance.BotSettings;
import io.github.phelllo.botmanager.config.BotConfig;
import io.github.phelllo.botmanager.inventory.BotMenu;
import io.github.phelllo.botmanager.world.BotManager;
import io.github.phelllo.botmanager.world.BotRecord;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

import java.util.UUID;

/** The player-like bot itself. State lives in its {@link BotRecord}; decisions live in {@link BotBrain}. */
public class BotEntity extends PathfinderMob {
    private static final EntityDataAccessor<String> SKIN = SynchedEntityData.defineId(BotEntity.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<Integer> COLOR = SynchedEntityData.defineId(BotEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> SLIM = SynchedEntityData.defineId(BotEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> HIGHLIGHT = SynchedEntityData.defineId(BotEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> SITTING = SynchedEntityData.defineId(BotEntity.class, EntityDataSerializers.BOOLEAN);

    public static final int INVENTORY_SIZE = 36;
    public final SimpleContainer inventory = new SimpleContainer(INVENTORY_SIZE);
    public final BotBrain brain = new BotBrain(this);
    private BotRecord record;
    /** Number of open inventory screens. Automatic item shuffling pauses while this is above zero. */
    public int viewers;

    public BotEntity(EntityType<? extends BotEntity> type, Level level) {
        super(type, level);
        setPersistenceRequired();
        setCanPickUpLoot(false);
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Mob.createMobAttributes()
                .add(Attributes.MAX_HEALTH, 20)
                .add(Attributes.MOVEMENT_SPEED, 0.3)
                .add(Attributes.ATTACK_DAMAGE, 1)
                .add(Attributes.ATTACK_SPEED, 4)
                .add(Attributes.FOLLOW_RANGE, 48);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(SKIN, "");
        builder.define(COLOR, 0x8B5CF6);
        builder.define(SLIM, false);
        builder.define(HIGHLIGHT, false);
        builder.define(SITTING, false);
    }

    public String skin() { return entityData.get(SKIN); }
    public int color() { return entityData.get(COLOR); }
    public boolean slim() { return entityData.get(SLIM); }
    public boolean highlighted() { return entityData.get(HIGHLIGHT); }
    public boolean sitting() { return entityData.get(SITTING); }

    public BotRecord record() { return record; }

    public void bind(BotRecord record) {
        this.record = record;
        applySettings();
    }

    /** Pushes the record's settings onto the live entity. Cheap, safe to call repeatedly. */
    public void applySettings() {
        BotSettings s = record.settings;
        BotConfig c = BotConfig.get();
        entityData.set(SKIN, s.str("skin"));
        entityData.set(COLOR, s.color());
        entityData.set(SLIM, s.bool("slim"));
        entityData.set(HIGHLIGHT, s.bool("highlight") && c.highlights);
        entityData.set(SITTING, s.behavior().equals("SIT"));
        setCustomName(Component.literal(s.name()));
        setCustomNameVisible(s.bool("nametag") && c.nameTags);
        setGlowingTag((s.bool("glow") || s.bool("highlight")) && c.highlights);
        base(Attributes.MAX_HEALTH, s.num("maxHealth"));
        base(Attributes.MOVEMENT_SPEED, s.num("speed"));
        base(Attributes.ATTACK_DAMAGE, s.num("damage"));
        base(Attributes.SCALE, s.tag.getFloatOr("scale", 1f));
        if (getHealth() > getMaxHealth()) setHealth(getMaxHealth());
    }

    private void base(net.minecraft.core.Holder<net.minecraft.world.entity.ai.attributes.Attribute> attribute, double value) {
        var instance = getAttribute(attribute);
        if (instance != null && instance.getBaseValue() != value) instance.setBaseValue(value);
    }

    /** Writes the live state (position, health, effects, equipment, inventory) into the record. */
    public void captureInto(BotRecord r) {
        brain.cancelEating();
        TagValueOutput out = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, registryAccess());
        saveWithoutId(out);
        net.minecraft.nbt.CompoundTag t = out.buildResult();
        t.remove("UUID");
        t.remove("Passengers");
        r.entityData = t;
        r.x = getX();
        r.y = getY();
        r.z = getZ();
        r.dimension = level().dimension().identifier().toString();
    }

    public void restoreFrom(BotRecord r) {
        UUID keep = getUUID();
        if (!r.entityData.isEmpty()) load(TagValueInput.create(ProblemReporter.DISCARDING, registryAccess(), r.entityData.copy()));
        setUUID(keep);
    }

    @Override
    protected void addAdditionalSaveData(ValueOutput output) {
        super.addAdditionalSaveData(output);
        ValueOutput.ValueOutputList list = output.childrenList("BotItems");
        for (int i = 0; i < INVENTORY_SIZE; i++) {
            ItemStack stack = inventory.getItem(i);
            if (stack.isEmpty()) continue;
            ValueOutput entry = list.addChild();
            entry.putInt("Slot", i);
            entry.store("Item", ItemStack.CODEC, stack);
        }
        output.putInt("BotHunger", brain.hunger);
    }

    @Override
    protected void readAdditionalSaveData(ValueInput input) {
        super.readAdditionalSaveData(input);
        inventory.clearContent();
        for (ValueInput entry : input.childrenListOrEmpty("BotItems")) {
            int slot = entry.getIntOr("Slot", -1);
            if (slot >= 0 && slot < INVENTORY_SIZE) {
                entry.read("Item", ItemStack.CODEC).ifPresent(stack -> inventory.setItem(slot, stack));
            }
        }
        brain.hunger = input.getIntOr("BotHunger", 20);
    }

    @Override
    public boolean shouldBeSaved() {
        return false;
    }

    @Override
    public boolean removeWhenFarAway(double distance) {
        return false;
    }

    @Override
    public void checkDespawn() {
    }

    @Override
    public boolean canUsePortal(boolean ignorePassengers) {
        return false;
    }

    @Override
    public boolean canBeLeashed() {
        return false;
    }

    @Override
    protected void customServerAiStep(ServerLevel level) {
        super.customServerAiStep(level);
        if (record != null) brain.tick(level);
    }

    @Override
    public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
        // A blow that could be fatal: get the totem into the hand first, like a player would.
        if (record != null && amount >= getHealth()) {
            brain.cancelEating();
            brain.holdTotem();
        }
        return super.hurtServer(level, source, amount);
    }

    @Override
    public void hurtArmor(DamageSource source, float amount) {
        doHurtEquipment(source, amount, EquipmentSlot.FEET, EquipmentSlot.LEGS, EquipmentSlot.CHEST, EquipmentSlot.HEAD);
    }

    @Override
    protected void dropAllDeathLoot(ServerLevel level, DamageSource source) {
        // Drops are decided by the bot manager (keep items on respawn, or drop everything).
    }

    @Override
    public void die(DamageSource source) {
        boolean wasDead = isRemoved() || (record != null && record.dead);
        super.die(source);
        if (!wasDead && !level().isClientSide() && record != null) BotManager.onDeath(this);
    }

    /** Starts or stops gliding (needs an elytra; the game ends it again on landing). */
    public void glide(boolean on) {
        setSharedFlag(7, on);
    }

    public void dropEverything(ServerLevel level) {
        for (ItemStack stack : takeEverything()) spawnAtLocation(level, stack);
    }

    public java.util.List<ItemStack> takeEverything() {
        brain.cancelEating();
        java.util.List<ItemStack> out = new java.util.ArrayList<>();
        for (ItemStack stack : inventory.removeAllItems()) if (!stack.isEmpty()) out.add(stack);
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            ItemStack stack = getItemBySlot(slot);
            if (!stack.isEmpty()) {
                out.add(stack.copy());
                setItemSlot(slot, ItemStack.EMPTY);
            }
        }
        return out;
    }

    @Override
    protected InteractionResult mobInteract(Player player, InteractionHand hand) {
        if (hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
        if (record != null && record.settings.bool("pvpEnemy")) return InteractionResult.PASS;
        if (level().isClientSide()) return InteractionResult.SUCCESS;
        if (player instanceof ServerPlayer sp && record != null && record.owner.equals(player.getUUID()) && isAlive()) {
            BotMenu.open(sp, this);
            return InteractionResult.SUCCESS;
        }
        return InteractionResult.PASS;
    }

    @Override
    public boolean canAttack(LivingEntity target) {
        return super.canAttack(target) && (record == null || !BotManager.isFriendly(record, target));
    }
}
