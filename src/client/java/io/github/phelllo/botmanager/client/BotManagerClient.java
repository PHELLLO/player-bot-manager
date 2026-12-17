package io.github.phelllo.botmanager.client;

import com.mojang.blaze3d.platform.InputConstants;
import io.github.phelllo.botmanager.BotManagerMod;
import io.github.phelllo.botmanager.client.gui.BotInventoryScreen;
import io.github.phelllo.botmanager.client.gui.BotManagerScreen;
import io.github.phelllo.botmanager.client.gui.ClientState;
import io.github.phelllo.botmanager.client.gui.WheelScreen;
import io.github.phelllo.botmanager.client.render.BotRenderer;
import io.github.phelllo.botmanager.entity.BotEntity;
import io.github.phelllo.botmanager.inventory.BotMenu;
import io.github.phelllo.botmanager.net.BotNet;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.core.registries.BuiltInClientRegistries;
import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.core.Registry;
import net.minecraft.resources.Identifier;

public class BotManagerClient implements ClientModInitializer {
    public static KeyMapping OPEN_KEY;
    public static KeyMapping WHEEL_KEY;

    @Override
    public void onInitializeClient() {
        Identifier id = Identifier.fromNamespaceAndPath(BotManagerMod.ID, "bot");
        EntityRendererProvider<?> renderer = (EntityRendererProvider<BotEntity>) BotRenderer::new;
        Registry.register(BuiltInClientRegistries.ENTITY_RENDERER, id, renderer);
        MenuScreens.ScreenConstructor<BotMenu, BotInventoryScreen> screen = BotInventoryScreen::new;
        Registry.register(BuiltInClientRegistries.MENU_SCREEN, id, screen);

        KeyMapping.Category category = KeyMapping.Category.register(Identifier.fromNamespaceAndPath(BotManagerMod.ID, "main"));
        OPEN_KEY = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.botmanager.open", InputConstants.Type.KEYBOARD, InputConstants.KEY_RSHIFT, category));
        WHEEL_KEY = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.botmanager.wheel", InputConstants.Type.KEYBOARD, InputConstants.KEY_R, category));
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (WHEEL_KEY.consumeClick()) {
                if (client.player != null && client.gui.screen() == null) client.gui.setScreen(new WheelScreen());
            }
            while (OPEN_KEY.consumeClick()) {
                if (client.player != null && client.gui.screen() == null) client.gui.setScreen(new BotManagerScreen());
            }
        });
        ClientPlayNetworking.registerGlobalReceiver(BotNet.State.TYPE,
                (payload, context) -> context.client().execute(() -> ClientState.accept(payload.data())));
    }
}
