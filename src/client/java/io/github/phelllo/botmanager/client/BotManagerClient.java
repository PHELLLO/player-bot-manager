package io.github.phelllo.botmanager.client;

import io.github.phelllo.botmanager.BotManagerMod;
import io.github.phelllo.botmanager.client.render.BotRenderer;
import net.fabricmc.api.ClientModInitializer;
import net.minecraft.client.core.registries.BuiltInClientRegistries;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.core.Registry;
import net.minecraft.resources.Identifier;

public class BotManagerClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        EntityRendererProvider<?> renderer = (EntityRendererProvider<io.github.phelllo.botmanager.entity.BotEntity>) BotRenderer::new;
        Registry.register(BuiltInClientRegistries.ENTITY_RENDERER, Identifier.fromNamespaceAndPath(BotManagerMod.ID, "bot"), renderer);
    }
}
