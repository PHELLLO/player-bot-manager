package io.github.phelllo.botmanager.world;

import io.github.phelllo.botmanager.BotManagerMod;
import io.github.phelllo.botmanager.entity.BotEntity;
import io.github.phelllo.botmanager.team.BotTeam;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.item.equipment.trim.ArmorTrim;
import net.minecraft.world.item.equipment.trim.TrimMaterial;
import net.minecraft.world.item.equipment.trim.TrimMaterials;
import net.minecraft.world.item.equipment.trim.TrimPatterns;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;

/**
 * NULL mode: a black-skinned army of 35 soldiers with corrupted names, bound to one enchanted
 * Totem of NULL. When that totem pops, every soldier dies for good and all their gear scatters.
 */
public final class NullMode {
    public static final int SIZE = 35;
    public static final String TEAM = "NULL";
    public static final String RAIDERS = "NULL Raiders";
    public static final String SKIN = "builtin:null";
    public static final String PRESIDENT = "SpokeIsHere";
    /** Names that appear (blanked out) on the Unstable SMP wiki's NULL page. */
    public static final List<String> KNOWN = List.of("_________", "____X____", "____Y____", "____Z____");
    private static final String CHARS = "ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789";
    private static final Random RANDOM = new Random();
    private static final Map<UUID, Boolean> HAD_TOTEM = new HashMap<>();
    private static final Map<UUID, UUID> lastTotemOwner = new HashMap<>();

    private NullMode() {}

    public static void reset() { HAD_TOTEM.clear(); }

    public static String corruptedName() {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < 8; i++) b.append(CHARS.charAt(RANDOM.nextInt(CHARS.length())));
        return b.toString();
    }

    /** The player's own (friendly) NULL army. */
    public static List<BotRecord> soldiers(MinecraftServer server, UUID owner) {
        List<BotRecord> out = new ArrayList<>();
        for (BotRecord r : BotManager.ownedBy(server, owner)) if (r.settings.bool("null") && !r.settings.bool("pvpEnemy")) out.add(r);
        return out;
    }

    /** NULL soldiers (or any bots) that are fighting their owner in PvP. */
    public static List<BotRecord> enemies(MinecraftServer server, UUID owner) {
        List<BotRecord> out = new ArrayList<>();
        for (BotRecord r : BotManager.ownedBy(server, owner)) if (r.settings.bool("pvpEnemy")) out.add(r);
        return out;
    }

    /** Removes every PvP enemy without loot. Returns how many were removed. */
    public static int clearEnemies(MinecraftServer server, UUID owner) {
        BotWorldData data = BotManager.data(server);
        List<BotRecord> all = enemies(server, owner);
        for (BotRecord r : all) {
            if (r.entity != null) r.entity.discard();
            r.entity = null;
            data.bots.remove(r.id);
        }
        data.teams.values().removeIf(t -> t.owner.equals(owner.toString()) && t.name.equals(RAIDERS));
        data.setDirty();
        return all.size();
    }

    /** Spawns the player's own army, the NULL team and the Totem. */
    public static String spawn(ServerPlayer player) {
        return spawn(player, SIZE, false);
    }

    /**
     * Spawns NULL. Friendly: the player leads team NULL and gets the Totem. Hostile ("raid"): the soldiers
     * come from a distance and hunt the player, with Spoke as their leader.
     */
    public static String spawn(ServerPlayer player, int count, boolean hostile) {
        MinecraftServer server = player.level().getServer();
        BotWorldData data = BotManager.data(server);
        count = Math.clamp(count, 1, SIZE);
        if (hostile ? !enemies(server, player.getUUID()).isEmpty() : !soldiers(server, player.getUUID()).isEmpty())
            return hostile ? "A NULL raid is already hunting you. Remove the enemies first." : "Your NULL army is already out. Pop the Totem of NULL to end it.";
        String teamName = hostile ? RAIDERS : TEAM;
        BotTeam team = null;
        for (BotTeam t : data.teams.values()) if (t.owner.equals(player.getUUID().toString()) && t.name.equals(teamName)) team = t;
        if (team == null) {
            team = new BotTeam(UUID.randomUUID().toString(), player.getUUID().toString(), teamName, hostile ? 0x7F1D1D : 0x3A3A3A);
            data.teams.put(team.id, team);
        }
        team.cooperate = true;
        final String teamId = team.id;
        List<String> names = new ArrayList<>();
        names.add(PRESIDENT);
        names.addAll(KNOWN);
        while (names.size() < SIZE) {
            int i = names.size();
            // Every 10th soldier is a General with a longer name like _9eKbKoC7tiq_.
            String n = i % 10 == 0 ? generalName() : corruptedName();
            if (!names.contains(n)) names.add(n);
        }
        names = new ArrayList<>(names.subList(0, count));
        int made = 0;
        for (int i = 0; i < names.size(); i++) {
            String name = names.get(i);
            String role = name.equals(PRESIDENT) ? "PRESIDENT" : name.equals(KNOWN.get(0)) ? "COMMANDER"
                    : KNOWN.contains(name) ? "QUARTZ" : i % 10 == 0 ? "GENERAL" : "SOLDIER";
            BotRecord r = BotManager.spawn(player, null, true, st -> {
                st.tag.putString("name", BotManager.uniqueName(data, name));
                st.tag.putString("skin", SKIN);
                st.tag.putInt("color", 0x222222);
                st.tag.putString("team", teamId);
                st.tag.putBoolean("null", true);
                st.tag.putString("weapon", "SWORD");
                st.tag.putBoolean("president", role.equals("PRESIDENT"));
                st.tag.putString("nullRole", role);
                if (hostile) {
                    st.tag.putBoolean("pvpEnemy", true);
                    st.tag.putString("behavior", "IDLE");
                    st.tag.putString("combat", "AGGRESSIVE");
                    st.tag.putString("skill", "PRO");
                    st.tag.putBoolean("build", true);
                    st.tag.putBoolean("dig", true);
                    st.tag.putBoolean("retreat", false);
                    st.tag.putBoolean("elytra", role.equals("COMMANDER"));
                } else {
                    st.tag.putString("behavior", "FOLLOW");
                }
            });
            if (r == null || r.entity == null) continue;
            equip(r.entity, role, hostile);
            if (hostile) placeAround(player, r, 22 + RANDOM.nextInt(10));
            made++;
        }
        data.setDirty();
        if (made == 0) return "Could not spawn NULL soldiers here";
        if (hostile) return "NULL is coming for you: " + made + " soldiers, led by President " + PRESIDENT + ". Remove them any time in the PvP tab.";
        give(player);
        return "NULL rises: " + made + " soldiers under President " + PRESIDENT + ". You lead team NULL and hold the Totem.";
    }

    /** Puts a freshly spawned bot on solid ground about {@code distance} blocks from the player, in a random direction. */
    public static void placeAround(ServerPlayer player, BotRecord r, int distance) {
        double angle = RANDOM.nextDouble() * Math.PI * 2;
        ServerLevel level = player.level();
        net.minecraft.core.BlockPos want = net.minecraft.core.BlockPos.containing(player.getX() + Math.cos(angle) * distance, player.getY(), player.getZ() + Math.sin(angle) * distance);
        net.minecraft.core.BlockPos ground = level.getHeightmapPos(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, want);
        net.minecraft.core.BlockPos safe = BotManager.findSafeSpot(level, ground, 4);
        if (safe == null || Math.abs(safe.getY() - player.getY()) > 24) return;
        r.entity.snapTo(safe.getX() + 0.5, safe.getY(), safe.getZ() + 0.5);
        r.x = r.entity.getX();
        r.y = r.entity.getY();
        r.z = r.entity.getZ();
    }

    public static String generalName() {
        String mixed = CHARS + "abcdefghijklmnopqrstuvwxyz";
        StringBuilder b = new StringBuilder("_");
        for (int i = 0; i < 11; i++) b.append(mixed.charAt(RANDOM.nextInt(mixed.length())));
        return b.append('_').toString();
    }

    /** Roles: PRESIDENT (gold trim), COMMANDER and QUARTZ (quartz trim), GENERAL (redstone trim), SOLDIER (flow-pattern trim, no color change). */
    private static void equip(BotEntity bot, String role, boolean hostile) {
        var ra = bot.level().registryAccess();
        var reg = ra.lookupOrThrow(Registries.ENCHANTMENT);
        ItemStack weapon;
        if (role.equals("COMMANDER")) {
            weapon = new ItemStack(Items.MACE);
            enchant(reg, weapon, Enchantments.DENSITY, 5, Enchantments.WIND_BURST, 3, Enchantments.UNBREAKING, 3, Enchantments.MENDING, 1);
        } else {
            weapon = new ItemStack(Items.NETHERITE_SWORD);
            enchant(reg, weapon, Enchantments.SHARPNESS, 5, Enchantments.FIRE_ASPECT, 2, Enchantments.LOOTING, 3, Enchantments.SWEEPING_EDGE, 3, Enchantments.UNBREAKING, 3, Enchantments.MENDING, 1);
        }
        bot.setItemSlot(EquipmentSlot.MAINHAND, weapon);
        ItemStack head = new ItemStack(Items.NETHERITE_HELMET);
        enchant(reg, head, Enchantments.PROTECTION, 4, Enchantments.UNBREAKING, 3, Enchantments.MENDING, 1, Enchantments.RESPIRATION, 3, Enchantments.AQUA_AFFINITY, 1, Enchantments.THORNS, 3);
        ItemStack chest = new ItemStack(Items.NETHERITE_CHESTPLATE);
        enchant(reg, chest, Enchantments.PROTECTION, 4, Enchantments.UNBREAKING, 3, Enchantments.MENDING, 1, Enchantments.THORNS, 3);
        ItemStack legs = new ItemStack(Items.NETHERITE_LEGGINGS);
        enchant(reg, legs, Enchantments.PROTECTION, 4, Enchantments.UNBREAKING, 3, Enchantments.MENDING, 1, Enchantments.SWIFT_SNEAK, 3, Enchantments.THORNS, 3);
        ItemStack feet = new ItemStack(Items.NETHERITE_BOOTS);
        enchant(reg, feet, Enchantments.PROTECTION, 4, Enchantments.UNBREAKING, 3, Enchantments.MENDING, 1, Enchantments.FEATHER_FALLING, 4, Enchantments.DEPTH_STRIDER, 3, Enchantments.SOUL_SPEED, 3, Enchantments.THORNS, 3);
        var material = switch (role) {
            case "PRESIDENT" -> TrimMaterials.GOLD;
            case "COMMANDER", "QUARTZ" -> TrimMaterials.QUARTZ;
            case "GENERAL" -> TrimMaterials.REDSTONE;
            default -> TrimMaterials.NETHERITE;
        };
        for (ItemStack armor : List.of(head, chest, legs, feet)) trim(ra, armor, material);
        bot.setItemSlot(EquipmentSlot.OFFHAND, nullShield(bot, reg));
        bot.inventory.setItem(0, new ItemStack(Items.ENDER_PEARL, 16));
        bot.inventory.setItem(1, new ItemStack(Items.ENCHANTED_GOLDEN_APPLE, 16));
        ItemStack pick = new ItemStack(Items.NETHERITE_PICKAXE);
        enchant(reg, pick, Enchantments.EFFICIENCY, 5, Enchantments.UNBREAKING, 3, Enchantments.MENDING, 1);
        bot.inventory.setItem(4, pick);
        ItemStack axe = new ItemStack(Items.NETHERITE_AXE);
        enchant(reg, axe, Enchantments.EFFICIENCY, 5, Enchantments.UNBREAKING, 3, Enchantments.MENDING, 1);
        bot.inventory.setItem(7, axe);
        if (hostile) {
            // Raiders can climb with blocks, tunnel with a pickaxe, and the commander flies with an elytra.
            bot.inventory.setItem(2, new ItemStack(Items.COBBLESTONE, 64));
            bot.inventory.setItem(3, new ItemStack(Items.COBBLESTONE, 64));
            if (role.equals("COMMANDER")) {
                ItemStack rockets = new ItemStack(Items.FIREWORK_ROCKET, 64);
                rockets.set(DataComponents.FIREWORKS, new net.minecraft.world.item.component.Fireworks(3, List.of()));
                bot.inventory.setItem(5, rockets);
                bot.inventory.setItem(6, chest);
                ItemStack elytra = new ItemStack(Items.ELYTRA);
                enchant(reg, elytra, Enchantments.UNBREAKING, 3, Enchantments.MENDING, 1);
                chest = elytra;
            }
        }
        bot.setItemSlot(EquipmentSlot.HEAD, head);
        bot.setItemSlot(EquipmentSlot.CHEST, chest);
        bot.setItemSlot(EquipmentSlot.LEGS, legs);
        bot.setItemSlot(EquipmentSlot.FEET, feet);
    }

    private static void trim(net.minecraft.core.RegistryAccess ra, ItemStack armor, net.minecraft.resources.ResourceKey<TrimMaterial> material) {
        var m = ra.lookupOrThrow(Registries.TRIM_MATERIAL).getOrThrow(material);
        var pattern = ra.lookupOrThrow(Registries.TRIM_PATTERN).getOrThrow(TrimPatterns.FLOW);
        armor.set(DataComponents.TRIM, new ArmorTrim(m, pattern));
    }

    private static int count(BotEntity b, net.minecraft.world.item.Item item) {
        int n = 0;
        for (int i = 0; i < BotEntity.INVENTORY_SIZE; i++) if (b.inventory.getItem(i).is(item)) n += b.inventory.getItem(i).getCount();
        return n;
    }

    /** One switch for the whole army: tunnel, fly with elytra and pearl to reach the owner wherever they are. */
    public static String reach(ServerPlayer player, boolean on) {
        MinecraftServer server = player.level().getServer();
        List<BotRecord> all = soldiers(server, player.getUUID());
        if (all.isEmpty()) return "Spawn the NULL army first";
        for (BotRecord r : all) {
            r.settings.tag.putBoolean("reach", on);
            if (!on || r.entity == null) continue;
            r.settings.tag.putBoolean("dig", true);
            r.settings.tag.putBoolean("build", true);
            BotEntity b = r.entity;
            var reg = b.level().registryAccess().lookupOrThrow(Registries.ENCHANTMENT);
            if (count(b, Items.NETHERITE_PICKAXE) == 0) {
                ItemStack pick = new ItemStack(Items.NETHERITE_PICKAXE);
                enchant(reg, pick, Enchantments.EFFICIENCY, 5, Enchantments.UNBREAKING, 3, Enchantments.MENDING, 1);
                b.inventory.addItem(pick);
            }
            if (count(b, Items.COBBLESTONE) < 64) b.inventory.addItem(new ItemStack(Items.COBBLESTONE, 64));
            if ("COMMANDER".equals(r.settings.tag.getStringOr("nullRole", "")) && !b.getItemBySlot(EquipmentSlot.CHEST).is(Items.ELYTRA)) {
                ItemStack rockets = new ItemStack(Items.FIREWORK_ROCKET, 64);
                rockets.set(DataComponents.FIREWORKS, new net.minecraft.world.item.component.Fireworks(3, List.of()));
                b.inventory.addItem(rockets);
                ItemStack elytra = new ItemStack(Items.ELYTRA);
                enchant(reg, elytra, Enchantments.UNBREAKING, 3, Enchantments.MENDING, 1);
                ItemStack oldChest = b.getItemBySlot(EquipmentSlot.CHEST);
                b.setItemSlot(EquipmentSlot.CHEST, elytra);
                if (!oldChest.isEmpty()) b.inventory.addItem(oldChest);
                r.settings.tag.putBoolean("elytra", true);
            }
        }
        BotManager.data(server).setDirty();
        return on ? "NULL reaches you anywhere: they tunnel, pearl, and the Commander flies" : "NULL reach mode off";
    }

    /** Lead: soldiers follow in a V and fight everything. Hold: they come to you, ring around you and only defend. */
    public static String order(ServerPlayer player, boolean lead) {
        MinecraftServer server = player.level().getServer();
        List<BotRecord> all = soldiers(server, player.getUUID());
        if (all.isEmpty()) return "Spawn the NULL army first";
        BotManager.data(server).prefs(player.getUUID()).setFormation(lead ? "V" : "CIRCLE");
        for (BotRecord r : all) {
            r.settings.tag.putString("combat", lead ? "AGGRESSIVE" : "DEFENSIVE");
            if (!lead && r.entity != null && r.entity.distanceTo(player) > 20) BotManager.bringToOwner(r, player);
            BotManager.setBehavior(r, "FOLLOW");
        }
        BotManager.data(server).setDirty();
        return lead ? "NULL leads: " + all.size() + " soldiers follow in a V and attack" : "NULL holds: " + all.size() + " soldiers ring around you and defend";
    }

    /** The Null banner pattern (as listed on SkinMC's "Null (Unstable SMP)" banner) on a shield. */
    static ItemStack nullShield(BotEntity bot, net.minecraft.core.HolderLookup.RegistryLookup<net.minecraft.world.item.enchantment.Enchantment> ench) {
        ItemStack shield = new ItemStack(Items.SHIELD);
        var patterns = bot.level().registryAccess().lookupOrThrow(Registries.BANNER_PATTERN);
        shield.set(DataComponents.BASE_COLOR, net.minecraft.world.item.DyeColor.WHITE);
        shield.set(DataComponents.BANNER_PATTERNS, new net.minecraft.world.level.block.entity.BannerPatternLayers(List.of(
                layer(patterns, net.minecraft.world.level.block.entity.BannerPatterns.STRIPE_CENTER, net.minecraft.world.item.DyeColor.BLACK),
                layer(patterns, net.minecraft.world.level.block.entity.BannerPatterns.BRICKS, net.minecraft.world.item.DyeColor.GRAY),
                layer(patterns, net.minecraft.world.level.block.entity.BannerPatterns.GRADIENT_UP, net.minecraft.world.item.DyeColor.BLACK),
                layer(patterns, net.minecraft.world.level.block.entity.BannerPatterns.GRADIENT, net.minecraft.world.item.DyeColor.BLACK),
                layer(patterns, net.minecraft.world.level.block.entity.BannerPatterns.STRIPE_DOWNRIGHT, net.minecraft.world.item.DyeColor.BLACK),
                layer(patterns, net.minecraft.world.level.block.entity.BannerPatterns.RHOMBUS_MIDDLE, net.minecraft.world.item.DyeColor.BLACK),
                layer(patterns, net.minecraft.world.level.block.entity.BannerPatterns.CIRCLE_MIDDLE, net.minecraft.world.item.DyeColor.WHITE),
                layer(patterns, net.minecraft.world.level.block.entity.BannerPatterns.CURLY_BORDER, net.minecraft.world.item.DyeColor.BLACK))));
        enchant(ench, shield, Enchantments.UNBREAKING, 3, Enchantments.MENDING, 1);
        return shield;
    }

    private static net.minecraft.world.level.block.entity.BannerPatternLayers.Layer layer(
            net.minecraft.core.HolderLookup.RegistryLookup<net.minecraft.world.level.block.entity.BannerPattern> reg,
            net.minecraft.resources.ResourceKey<net.minecraft.world.level.block.entity.BannerPattern> key, net.minecraft.world.item.DyeColor color) {
        return new net.minecraft.world.level.block.entity.BannerPatternLayers.Layer(reg.getOrThrow(key), color);
    }

    @SuppressWarnings("unchecked")
    private static void enchant(net.minecraft.core.HolderLookup.RegistryLookup<net.minecraft.world.item.enchantment.Enchantment> reg, ItemStack stack, Object... pairs) {
        for (int i = 0; i < pairs.length; i += 2)
            stack.enchant(reg.getOrThrow((net.minecraft.resources.ResourceKey<net.minecraft.world.item.enchantment.Enchantment>) pairs[i]), (Integer) pairs[i + 1]);
    }

    public static ItemStack totem(ServerPlayer owner) {
        ItemStack stack = new ItemStack(Items.TOTEM_OF_UNDYING);
        stack.set(DataComponents.CUSTOM_NAME, Component.literal("Totem of NULL").withStyle(ChatFormatting.DARK_PURPLE, ChatFormatting.BOLD));
        stack.set(DataComponents.LORE, new ItemLore(List.of(
                Component.literal("Every NULL soldier is bound to this totem.").withStyle(ChatFormatting.GRAY),
                Component.literal("When it pops, they all fall.").withStyle(ChatFormatting.GRAY))));
        CompoundTag tag = new CompoundTag();
        tag.putString("botmanager_null_totem", owner.getUUID().toString());
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
        var enchants = owner.level().registryAccess().lookupOrThrow(Registries.ENCHANTMENT);
        stack.enchant(enchants.getOrThrow(Enchantments.VANISHING_CURSE), 1);
        return stack;
    }

    public static void give(ServerPlayer player) {
        ItemStack stack = totem(player);
        if (!player.getInventory().add(stack)) player.spawnAtLocation(player.level(), stack);
    }

    /** Returns the owner id written on a Totem of NULL, or null if the stack is not one. */
    public static UUID totemOwner(ItemStack stack) {
        if (stack.isEmpty() || !stack.is(Items.TOTEM_OF_UNDYING)) return null;
        CustomData d = stack.get(DataComponents.CUSTOM_DATA);
        if (d == null) return null;
        String s = d.copyTag().getStringOr("botmanager_null_totem", "");
        try { return s.isEmpty() ? null : UUID.fromString(s); } catch (IllegalArgumentException e) { return null; }
    }

    public static boolean holdsTotem(ServerPlayer p) {
        return totemOwner(p.getMainHandItem()) != null || totemOwner(p.getOffhandItem()) != null;
    }

    /** Detects a popped Totem of NULL: it was in a hand last tick, is gone now, and the pop effects were just applied. */
    public static void tick(MinecraftServer server) {
        for (ServerPlayer p : server.getPlayerList().getPlayers()) watch(server, p);
    }

    public static void watch(MinecraftServer server, ServerPlayer p) {
        boolean has = holdsTotem(p);
        UUID held = totemOwner(p.getMainHandItem()) != null ? totemOwner(p.getMainHandItem()) : totemOwner(p.getOffhandItem());
        if (held != null) lastTotemOwner.put(p.getUUID(), held);
        Boolean had = HAD_TOTEM.put(p.getUUID(), has);
        if (had != null && had && !has) {
            MobEffectInstance regen = p.getEffect(MobEffects.REGENERATION);
            MobEffectInstance absorb = p.getEffect(MobEffects.ABSORPTION);
            boolean popped = (regen != null && regen.getDuration() >= 800) || (absorb != null && absorb.getDuration() >= 700);
            if (popped) {
                UUID owner = lastTotemOwner.getOrDefault(p.getUUID(), p.getUUID());
                collapse(server, owner, p);
            }
        }
    }

    /** The totem popped: every soldier dies for good and their items scatter. Returns how many fell. */
    public static int collapse(MinecraftServer server, UUID owner, ServerPlayer notify) {
        BotWorldData data = BotManager.data(server);
        List<BotRecord> all = soldiers(server, owner);
        for (BotRecord r : all) {
            BotEntity bot = r.entity;
            ServerLevel level = bot != null ? (bot.level() instanceof ServerLevel sl ? sl : null) : BotManager.levelOf(server, r);
            if (bot == null && level != null) {
                bot = BotManagerMod.BOT.create(level, EntitySpawnReason.COMMAND);
                if (bot != null) { bot.restoreFrom(r); bot.setPos(r.x, r.y, r.z); }
            }
            if (bot != null && level != null) {
                level.sendParticles(ParticleTypes.SOUL, bot.getX(), bot.getY() + 1, bot.getZ(), 12, 0.3, 0.6, 0.3, 0.02);
                scatter(bot, level);
                bot.discard();
            }
            r.entity = null;
            data.bots.remove(r.id);
        }
        data.teams.values().removeIf(t -> t.owner.equals(owner.toString()) && t.name.equals(TEAM));
        data.setDirty();
        if (notify != null && !all.isEmpty()) {
            notify.level().playSound(null, notify.blockPosition(), SoundEvents.WITHER_DEATH, SoundSource.PLAYERS, 0.8f, 0.6f);
            notify.sendSystemMessage(Component.literal("The Totem of NULL shattered. " + all.size() + " NULL soldiers fell and their items are scattered.")
                    .withStyle(ChatFormatting.DARK_PURPLE));
        }
        return all.size();
    }

    /** Drops everything the bot carries, flung in random directions. */
    public static void scatter(BotEntity bot, ServerLevel level) {
        for (ItemStack stack : bot.takeEverything()) {
            ItemEntity item = bot.spawnAtLocation(level, stack);
            if (item != null) item.setDeltaMovement((RANDOM.nextDouble() - 0.5) * 0.5, 0.25 + RANDOM.nextDouble() * 0.2, (RANDOM.nextDouble() - 0.5) * 0.5);
        }
    }
}
