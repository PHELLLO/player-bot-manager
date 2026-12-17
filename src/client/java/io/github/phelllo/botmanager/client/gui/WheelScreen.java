package io.github.phelllo.botmanager.client.gui;

import io.github.phelllo.botmanager.client.BotManagerClient;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/** Hold the wheel key, point at an order, let go: the order goes to all of the player's bots. */
public class WheelScreen extends Screen {
    private static final String[] ORDERS = {"follow", "attack", "stay", "guard"};
    private static final String[] LABELS = {"Follow", "Attack", "Stay", "Guard"};
    private static final int[] COLORS = {0xE015803D, 0xE0DC2626, 0xE02563EB, 0xE07C3AED};
    private static final int[] DX = {0, 1, 0, -1}, DY = {-1, 0, 1, 0};
    private static final int INNER = 26, OUTER = 104;

    private int selected = -1;

    public WheelScreen() {
        super(Component.literal("Bot command wheel"));
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private int at(double x, double y) {
        double dx = x - width / 2.0, dy = y - height / 2.0;
        if (dx * dx + dy * dy < INNER * INNER) return -1;
        if (Math.abs(dx) > Math.abs(dy)) return dx > 0 ? 1 : 3;
        return dy > 0 ? 2 : 0;
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g) {
        selected = underMouse();
        int mx = width / 2, my = height / 2;
        for (int row = -OUTER; row < OUTER; row += 2) {
            int start = 0, run = -2;
            for (int col = -OUTER; col <= OUTER; col += 2) {
                int d = col * col + row * row;
                int s = col < OUTER && d < OUTER * OUTER && d >= INNER * INNER ? at(mx + col + 1, my + row + 1) : -2;
                if (s != run) {
                    if (run >= 0) g.fill(mx + start, my + row, mx + col, my + row + 2, run == selected ? COLORS[run] : 0xB0111118);
                    run = s;
                    start = col;
                }
            }
        }
        for (int i = 0; i < 4; i++) {
            int x = mx + DX[i] * 68, y = my + DY[i] * 68;
            g.text(font, LABELS[i], x - font.width(LABELS[i]) / 2, y - 4, 0xFFFFFFFF, true);
        }
        g.text(font, "Bots", mx - font.width("Bots") / 2, my - 4, 0xFFA78BFA, true);
        super.extractRenderState(g);
    }

    private int underMouse() {
        var window = minecraft.getWindow();
        return at(minecraft.mouseHandler.getScaledXPos(window), minecraft.mouseHandler.getScaledYPos(window));
    }

    private void finish() {
        if (selected >= 0) ClientState.send("all", null, null, ORDERS[selected]);
        onClose();
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        selected = at(event.x(), event.y());
        finish();
        return true;
    }

    @Override
    public boolean keyReleased(KeyEvent event) {
        if (BotManagerClient.WHEEL_KEY.matches(event)) {
            selected = underMouse();
            finish();
            return true;
        }
        return super.keyReleased(event);
    }
}
