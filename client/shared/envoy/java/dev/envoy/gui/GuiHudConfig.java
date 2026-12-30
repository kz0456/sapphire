package dev.envoy.gui;

import dev.envoy.EnvoyConfig;
import dev.envoy.render.CooldownRenderer;
import dev.envoy.render.HudUnits;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.resources.I18n;

import java.util.Collections;
import java.util.List;

public final class GuiHudConfig extends GuiScreen {
    private static final int DONE = 0, RESET = 1, DIRECTION = 2;
    private final GuiScreen parent;
    private final List<HudElement> elements;
    private HudElement grabbed;
    private boolean layoutEdited;

    /**
     * The state of a drag, which is where the pointer was pressed, whether it has moved away and how far it was from
     * the handle in HUD units.
     */
    private int pressX, pressY;
    private boolean moved;
    private float grabX, grabY;
    private GuiButton direction;

    public GuiHudConfig(GuiScreen parent) {
        this.parent = parent;
        this.elements = Collections.<HudElement>singletonList(new CooldownElement());
    }

    @Override
    public void initGui() {
        buttonList.clear();
        direction = new GuiButton(DIRECTION, width / 2 - 100, height - 52, 200, 20, directionText());
        buttonList.add(direction);
        buttonList.add(new GuiButton(DONE, width / 2 - 152, height - 28, 150, 20, I18n.format("envoy.config.done")));
        buttonList.add(new GuiButton(RESET, width / 2 + 2, height - 28, 150, 20, I18n.format("envoy.config.reset")));
    }

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        drawDefaultBackground();
        drawCenteredString(fontRendererObj, I18n.format("envoy.config.title"), width / 2, 12, 0xFFFFFF);
        drawCenteredString(fontRendererObj, I18n.format("envoy.config.hint"), width / 2, 24, 0xFFAAAAAA);
        HudUnits units = CooldownRenderer.units(mc);
        for (HudElement element : elements) paintElement(element, units);
        super.drawScreen(mouseX, mouseY, partialTicks);
    }

    /**
     * Draw the element like the HUD does, in the units of the HUD at any GUI scale.
     */
    private void paintElement(HudElement element, HudUnits units) {
        int tint = element == grabbed ? 0x804CAF50 : 0x40FFFFFF;
        CooldownRenderer.begin(units);
        for (float[] square : element.bounds(units)) CooldownRenderer.fillRect(square[0], square[1], square[2], square[3], tint);
        element.renderPreview(units);
        CooldownRenderer.end();
    }

    @Override
    protected void mouseClicked(int mouseX, int mouseY, int mouseButton) {
        if (mouseButton == 0) {
            HudUnits units = CooldownRenderer.units(mc);
            float x = units.fromGui(mouseX), y = units.fromGui(mouseY);
            for (HudElement candidate : elements) {
                if (!candidate.contains(x, y, units)) continue;
                grabbed = candidate;
                float[] handle = candidate.handle(units);
                grabX = x - handle[0];
                grabY = y - handle[1];
                pressX = mouseX;
                pressY = mouseY;
                moved = false;
                // the usual place is above the buttons, so a press that grabs a ring must not press what is below it
                return;
            }
        }
        super.mouseClicked(mouseX, mouseY, mouseButton);
    }

    @Override
    protected void mouseClickMove(int mouseX, int mouseY, int button, long elapsed) {
        if (grabbed == null) return;
        if (!moved) {
            if (mouseX == pressX && mouseY == pressY) return;
            moved = true;
        }
        HudUnits units = CooldownRenderer.units(mc);
        // the pointer moves by one GUI unit at a time
        float step = units.fromGui(1);
        layoutEdited = true;
        EnvoyConfig.cooldownPlacement = EnvoyConfig.CooldownPlacement.CUSTOM;
        grabbed.setX(screenFraction(units.fromGui(mouseX) - grabX, units.width, step));
        grabbed.setY(screenFraction(units.fromGui(mouseY) - grabY, units.height, step));
    }

    @Override
    protected void mouseReleased(int mouseX, int mouseY, int state) {
        grabbed = null;
        super.mouseReleased(mouseX, mouseY, state);
    }

    @Override
    protected void actionPerformed(GuiButton button) {
        if (button.id == DONE) mc.displayGuiScreen(parent);
        else if (button.id == RESET) {
            restoreDefaults();
            layoutEdited = true;
            direction.displayString = directionText();
        } else if (button.id == DIRECTION) {
            EnvoyConfig.cooldownDirection = EnvoyConfig.cooldownDirection.next();
            layoutEdited = true;
            direction.displayString = directionText();
        }
    }

    @Override
    public void onGuiClosed() {
        EnvoyConfig.save();
        if (layoutEdited && EnvoyConfig.cooldownLayoutSaved != null) EnvoyConfig.cooldownLayoutSaved.run();
    }

    private static void restoreDefaults() {
        EnvoyConfig.cooldownPlacement = EnvoyConfig.CooldownPlacement.ANCHORED;
        EnvoyConfig.cooldownX = EnvoyConfig.DEFAULT_COOLDOWN_X;
        EnvoyConfig.cooldownY = EnvoyConfig.DEFAULT_COOLDOWN_Y;
        EnvoyConfig.cooldownDirection = EnvoyConfig.DEFAULT_COOLDOWN_DIRECTION;
    }

    /**
     * Returns a place as a share of the screen.
     *
     * <p>The steps of the pointer may not land on the middle of the screen, so the nearest one counts as the middle.
     */
    private static float screenFraction(float place, double extent, float step) {
        if (Math.abs(place - extent / 2.0) <= step / 2.0) return 0.5F;
        float fraction = (float) (place / extent);
        if (fraction < 0.02F) return 0.02F;
        return fraction > 0.98F ? 0.98F : fraction;
    }

    private static String directionText() {
        String directionName = I18n.format(EnvoyConfig.cooldownDirection.translationKey());
        return I18n.format("envoy.config.direction", directionName);
    }

    /**
     * Shows three example cooldowns, which are marked and grabbed by the squares of their rings.
     */
    private static final class CooldownElement extends HudElement {
        private static final int EXAMPLES = 3;

        @Override public String name() { return "cooldown"; }
        @Override public float getX() { return EnvoyConfig.cooldownX; }
        @Override public void setX(float value) { EnvoyConfig.cooldownX = value; }
        @Override public float getY() { return EnvoyConfig.cooldownY; }
        @Override public void setY(float value) { EnvoyConfig.cooldownY = value; }

        /**
         * Returns the center of the first ring.
         *
         * <p>The fractions do not contain this in the usual place.
         */
        @Override public float[] handle(HudUnits units) {
            return CooldownRenderer.ringCenter(0, EXAMPLES, units);
        }

        @Override public float[][] bounds(HudUnits units) {
            return CooldownRenderer.ringBounds(EXAMPLES, units);
        }

        @Override public void renderPreview(HudUnits units) {
            for (int slot = 0; slot < EXAMPLES; slot++) {
                float[] point = CooldownRenderer.ringCenter(slot, EXAMPLES, units);
                CooldownRenderer.renderPreview(point[0], point[1]);
            }
        }
    }
}
