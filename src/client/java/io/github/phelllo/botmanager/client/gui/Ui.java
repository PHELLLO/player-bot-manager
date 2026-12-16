package io.github.phelllo.botmanager.client.gui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.world.entity.LivingEntity;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Colors and drawing helpers shared by the mod's screens. */
public final class Ui {
    public static final int BG = 0xF01B1C22;
    public static final int PANEL = 0xF00B0B0E;
    public static final int CARD = 0xFF17181E;
    public static final int FIELD = 0xFF24262F;
    public static final int FIELD_HOVER = 0xFF303341;
    public static final int PURPLE = 0xFF8B5CF6;
    public static final int BLUE = 0xFF3B82F6;
    public static final int GREEN = 0xFF22C55E;
    public static final int RED = 0xFFDC2626;
    public static final int RED_HOVER = 0xFFEF4444;
    public static final int TEXT = 0xFFE5E7EB;
    public static final int DIM = 0xFF9CA3AF;

    public static void rounded(GuiGraphicsExtractor g, int x, int y, int w, int h, int r, int color) {
        r = Math.min(r, Math.min(w, h) / 2);
        g.fill(x, y + r, x + w, y + h - r, color);
        for (int i = 0; i < r; i++) {
            double dy = r - i - 0.5;
            int inset = r - (int) Math.round(Math.sqrt(r * r - dy * dy));
            g.fill(x + inset, y + i, x + w - inset, y + i + 1, color);
            g.fill(x + inset, y + h - i - 1, x + w - inset, y + h - i, color);
        }
    }

    public static int mix(int a, int b, float t) {
        int out = 0;
        for (int shift = 0; shift < 32; shift += 8) {
            int x = (a >>> shift) & 255, y = (b >>> shift) & 255;
            out |= (int) (x + (y - x) * t) << shift;
        }
        return out;
    }

    /** Draws a living entity's 3D model inside the given box. */
    public static void model(GuiGraphicsExtractor g, LivingEntity entity, int x0, int y0, int x1, int y1, float yaw) {
        @SuppressWarnings("unchecked")
        EntityRenderer<LivingEntity, ?> renderer = (EntityRenderer<LivingEntity, ?>) (EntityRenderer<?, ?>) Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(entity);
        float body = entity.yBodyRot, bodyO = entity.yBodyRotO, head = entity.yHeadRot, headO = entity.yHeadRotO;
        float rot = 180 + yaw;
        entity.yBodyRot = entity.yBodyRotO = entity.yHeadRot = entity.yHeadRotO = rot;
        EntityRenderState state = renderer.createRenderState(entity, 1f);
        entity.yBodyRot = body;
        entity.yBodyRotO = bodyO;
        entity.yHeadRot = head;
        entity.yHeadRotO = headO;
        state.outlineColor = 0;
        state.nameTag = null;
        float scale = (y1 - y0) / 2.45f;
        g.entity(state, scale, new Vector3f(0, entity.getBbHeight() / 2 + 0.12f, 0), new Quaternionf().rotateZ((float) Math.PI), new Quaternionf(), x0, y0, x1, y1);
    }
}
