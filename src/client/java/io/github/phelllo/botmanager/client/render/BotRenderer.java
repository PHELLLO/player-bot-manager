package io.github.phelllo.botmanager.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import io.github.phelllo.botmanager.client.skin.SkinManager;
import io.github.phelllo.botmanager.entity.BotEntity;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.ArmorModelSet;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.HumanoidMobRenderer;
import net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.resources.Identifier;

/** Draws a bot with the real player model (wide or slim), armor, held items and its custom skin. */
public class BotRenderer extends HumanoidMobRenderer<BotEntity, AvatarRenderState, PlayerModel> {
    private static final java.util.Set<Identifier> DBG = new java.util.HashSet<>();
    private final PlayerModel wide;
    private final PlayerModel slim;

    public BotRenderer(EntityRendererProvider.Context context) {
        super(context, new PlayerModel(context.bakeLayer(ModelLayers.PLAYER), false), 0.5f);
        wide = model;
        slim = new PlayerModel(context.bakeLayer(ModelLayers.PLAYER_SLIM), true);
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
        if (bot.sitting()) s.isPassenger = true;
        if (bot.highlighted()) s.outlineColor = 0xFF000000 | bot.color();
    }

    @Override
    public void submit(AvatarRenderState state, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState camera) {
        model = ((BotRenderState) state).slim ? slim : wide;
        poseStack.pushPose();
        if (state.isPassenger) poseStack.translate(0, -0.6, 0);
        super.submit(state, poseStack, collector, camera);
        poseStack.popPose();
    }

    @Override
    public Identifier getTextureLocation(AvatarRenderState state) {
        Identifier t = ((BotRenderState) state).texture;
        if (DBG.add(t)) {
            System.out.println("BOTDEBUG getTextureLocation -> " + t + " handle=" + net.minecraft.client.Minecraft.getInstance().getTextureManager().getTexture(t));
            new Throwable("BOTDEBUG stack").printStackTrace(System.out);
        }
        return t != null ? t : SkinManager.texture("");
    }
}
