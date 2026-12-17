package io.github.phelllo.botmanager;

import io.github.phelllo.botmanager.entity.BotEntity;
import io.github.phelllo.botmanager.inventory.BotMenu;
import io.github.phelllo.botmanager.net.BotActions;
import io.github.phelllo.botmanager.net.BotNet;
import io.github.phelllo.botmanager.world.BotManager;
import io.github.phelllo.botmanager.world.BotRecord;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.menu.v1.ExtendedMenuType;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;

public class BotManagerMod implements ModInitializer {
    public static final String ID = "botmanager";

    public static EntityType<BotEntity> BOT;
    public static ExtendedMenuType<BotMenu, Integer> MENU;

    @Override
    public void onInitialize() {
        ResourceKey<EntityType<?>> key = ResourceKey.create(Registries.ENTITY_TYPE, Identifier.fromNamespaceAndPath(ID, "bot"));
        BOT = Registry.register(BuiltInRegistries.ENTITY_TYPE, key, EntityType.Builder.<BotEntity>of(BotEntity::new, MobCategory.MISC)
                .sized(0.6f, 1.8f).eyeHeight(1.62f).clientTrackingRange(10).updateInterval(2).noSave().noSummon().noLootTable().build(key));
        FabricDefaultAttributeRegistry.register(BOT, BotEntity.createAttributes());
        MENU = Registry.register(BuiltInRegistries.MENU, Identifier.fromNamespaceAndPath(ID, "bot"),
                new ExtendedMenuType<>(BotMenu::new, ByteBufCodecs.VAR_INT.cast()));

        PayloadTypeRegistry.serverboundPlay().registerLarge(BotNet.Action.TYPE, BotNet.Action.CODEC, 2 * 1024 * 1024);
        PayloadTypeRegistry.clientboundPlay().registerLarge(BotNet.State.TYPE, BotNet.State.CODEC, 8 * 1024 * 1024);
        ServerPlayNetworking.registerGlobalReceiver(BotNet.Action.TYPE,
                (payload, context) -> BotActions.handle(context.player(), payload.data()));

        ServerTickEvents.END_SERVER_TICK.register(BotManager::tick);
        ServerTickEvents.END_SERVER_TICK.register(io.github.phelllo.botmanager.world.NullMode::tick);
        ServerEntityEvents.ENTITY_UNLOAD.register((entity, level) -> {
            if (entity instanceof BotEntity bot) BotManager.onUnload(bot);
        });
        ServerLifecycleEvents.SERVER_STARTING.register(server -> { BotManager.reset(); io.github.phelllo.botmanager.world.NullMode.reset(); });
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
            var data = BotManager.data(server);
            data.bots.values().forEach(BotRecord::capture);
            data.setDirty();
        });
        ServerLivingEntityEvents.ALLOW_DAMAGE.register((victim, source, amount) -> BotManager.allowDamage(victim, source.getEntity()));
        ServerLivingEntityEvents.AFTER_DAMAGE.register((victim, source, base, taken, blocked) -> BotManager.onDamage(victim, source.getEntity(), taken));
        ServerLivingEntityEvents.AFTER_DEATH.register((victim, source) -> {
            BotManager.onKillingBlow(victim, source.getEntity());
            BotManager.onKill(source.getEntity(), victim);
        });
    }
}
