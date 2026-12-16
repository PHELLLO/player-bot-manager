package io.github.phelllo.botmanager.client.render;

import net.minecraft.core.ClientAsset;
import net.minecraft.world.entity.player.PlayerModelType;
import net.minecraft.world.entity.player.PlayerSkin;
import io.github.phelllo.botmanager.client.skin.SkinManager;
import io.github.phelllo.botmanager.entity.BotEntity;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.entity.ArmorModelSet;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.HumanoidMobRenderer;
import net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.resources.Identifier;

/** Draws a bot with the real player model (wide or slim), armor, held items and its custom skin. */
public class BotRenderer extends HumanoidMobRenderer<BotEntity, AvatarRenderState, PlayerModel> {
    public BotRenderer(EntityRendererProvider.Context context) {
        super(context, new PlayerModel(context.bakeLayer(ModelLayers.PLAYER), false), 0.5f);
        addLayer(new HumanoidArmorLayer<AvatarRenderState, PlayerModel, HumanoidModel<AvatarRenderState>>(this,
                ArmorModelSet.bake(ModelLayers.PLAYER_ARMOR, context.getModelSet(), part -> new HumanoidModel<AvatarRenderState>(part)),
                context.getEquipmentRenderer()));
    }

    @Override
    public AvatarRenderState createRenderState() {
        return new BotRenderState();
    }

    @Override
    public void extractRenderState(BotEntity bot, AvatarRenderState state, float partialTick) {
        super.extractRenderState(bot, state, partialTick);
        BotRenderState s = (BotRenderState) state;
        s.texture = SkinManager.texture(bot.skin());
        s.slim = bot.slim();
        // Minecraft draws every AvatarRenderState with its own player renderer, so the skin travels in the state.
        ClientAsset.ResourceTexture body = new ClientAsset.ResourceTexture(s.texture, s.texture);
        s.skin = PlayerSkin.insecure(body, null, null, s.slim ? PlayerModelType.SLIM : PlayerModelType.WIDE);
        s.showHat = s.showJacket = s.showLeftPants = s.showRightPants = s.showLeftSleeve = s.showRightSleeve = true;
        if (bot.sitting()) {
            s.isPassenger = true;
            s.y -= 0.6;
        }
        if (bot.highlighted()) s.outlineColor = 0xFF000000 | bot.color();
    }

    @Override
    public Identifier getTextureLocation(AvatarRenderState state) {
        Identifier t = ((BotRenderState) state).texture;
        return t != null ? t : SkinManager.texture("");
    }
}
