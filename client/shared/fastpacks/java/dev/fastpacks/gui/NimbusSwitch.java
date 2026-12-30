package dev.fastpacks.gui;

import dev.sapphire.text.T;
import java.util.function.BooleanSupplier;
import net.minecraft.client.Minecraft;

/**
 * A row of options on the Vanilla pack screen with Sapphire's switch, where a gray square rolls across the track and
 * lands as a lit gem.
 *
 * <p>The label uses Roboto Light. The row is 190 wide and 14 high.
 */
final class NimbusSwitch {
    static final int HEIGHT = 14, WIDTH = 190;
    private static final long ROLL_MS = 360;

    private final String label;
    private final BooleanSupplier on;
    private final Runnable toggle;
    private int x, y;
    private long rollStart;

    NimbusSwitch(String label, BooleanSupplier on, Runnable toggle) {
        this.label = label;
        this.on = on;
        this.toggle = toggle;
    }

    void place(int x, int y) { this.x = x; this.y = y; }

    boolean hovered(int mouseX, int mouseY) {
        return mouseX >= x && mouseX <= x + WIDTH && mouseY >= y && mouseY <= y + HEIGHT;
    }

    boolean click(int mouseX, int mouseY, int button) {
        if (button != 0 || !hovered(mouseX, mouseY)) return false;
        rollStart = System.currentTimeMillis();
        toggle.run();
        return true;
    }

    void draw(int mouseX, int mouseY) {
        boolean state = on.getAsBoolean(), hover = hovered(mouseX, mouseY);
        float t = Math.min(1f, Math.max(0f, (System.currentTimeMillis() - rollStart) / (float) ROLL_MS));
        // this rolls slightly past its place and settles back
        float back = 1f - t, eased = 1f - back * back * back + 0.9f * t * back * back;
        float at = state ? eased : 1f - eased, light = Math.max(0f, Math.min(1f, at));
        SmoothDraw.text(SmoothDraw.light(), 9f, T.t(label), x + 34f, y + 1.5f, 0xFFC1C0BE, false);
        // whole device pixels and one size of gem keep the gaps around it even in both states
        Minecraft mc = Minecraft.getMinecraft();
        float px = 1f / Gl.scale(mc), height = 2 * Math.round(6 / px) * px, wide = 2 * Math.round(13 / px) * px;
        float line = Math.max(1, Math.round(height / px / 13)) * px, half = Math.round(height / px * 0.235f) * px;
        float top = Math.round((y + 7 - height / 2) / px) * px;
        SmoothDraw.roundRect(x, top, wide, height, height * 0.3f, 0f, mix(hover ? 0xFF566176 : 0xFF3A4353, hover ? 0xFF4F8DFF : 0xFF2F5FB8, light));
        SmoothDraw.roundRect(x + line, top + line, wide - 2 * line, height - 2 * line, height * 0.3f - line, 0f, mix(0xFF0D1118, 0xFF132A57, light));
        SmoothDraw.gem(x + height / 2 + (wide - height) * at, top + height / 2, half, Math.round(27f * (at - 1f)) * 5,
                mix(hover ? 0xFFA3ADC0 : 0xFF7F8A9E, hover ? 0xFF9CC1FF : 0xFF6FA3FF, light));
    }

    private static int mix(int from, int to, float t) {
        int out = 0;
        for (int shift = 0; shift <= 24; shift += 8) {
            int f = from >>> shift & 255, s = to >>> shift & 255;
            out |= Math.round(f + (s - f) * t) << shift;
        }
        return out;
    }
}
