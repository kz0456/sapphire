package dev.envoy.gui;

import dev.sapphire.text.T;
import dev.envoy.module.waypoint.WaypointAppearance;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;

import java.util.function.Consumer;

final class GuiWaypointAppearance extends GuiScreen {
    private static final String[] OPTIONS = {"Beams", "Names", "Distances", "Icons"};
    private final GuiScreen parent;
    private final Consumer<WaypointAppearance> apply;
    private final WaypointAppearance draft;
    private boolean custom;

    GuiWaypointAppearance(GuiScreen parent, WaypointAppearance appearance, Consumer<WaypointAppearance> apply) {
        this.parent = parent;
        this.apply = apply;
        this.custom = appearance != null;
        this.draft = custom ? appearance.copy() : new WaypointAppearance();
    }

    @Override
    public void initGui() {
        buttonList.clear();
        int left = width / 2 - 100;
        int top = height / 2 - 68;
        buttonList.add(new GuiButton(0, left, top, 200, 20, T.t(custom ? "Use custom appearance" : "Use default appearance")));
        boolean[] states = {draft.beam, draft.name, draft.distance, draft.icon};
        for (int index = 0; index < OPTIONS.length; index++) {
            GuiButton option = new GuiButton(index + 1, left, top + (index + 1) * 22, 200, 20,
                T.f(states[index] ? "%s on" : "%s off", T.t(OPTIONS[index])));
            option.enabled = custom;
            buttonList.add(option);
        }
        buttonList.add(new GuiButton(6, left, top + 114, 98, 20, T.t("Save")));
        buttonList.add(new GuiButton(7, left + 102, top + 114, 98, 20, T.t("Cancel")));
    }

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        drawDefaultBackground();
        drawCenteredString(fontRendererObj, T.t("Appearance"), width / 2, height / 2 - 82, 0xFFFFFF);
        super.drawScreen(mouseX, mouseY, partialTicks);
    }

    @Override
    protected void actionPerformed(GuiButton button) {
        switch (button.id) {
            case 0: custom = !custom; break;
            case 1: draft.beam = !draft.beam; break;
            case 2: draft.name = !draft.name; break;
            case 3: draft.distance = !draft.distance; break;
            case 4: draft.icon = !draft.icon; break;
            case 6: apply.accept(custom ? draft : null); close(); return;
            case 7: close(); return;
            default: return;
        }
        initGui();
    }

    @Override
    protected void keyTyped(char typedChar, int keyCode) {
        if (keyCode == 1) close();
    }

    private void close() { mc.displayGuiScreen(parent); }
}
