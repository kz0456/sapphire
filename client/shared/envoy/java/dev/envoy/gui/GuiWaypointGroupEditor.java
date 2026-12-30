package dev.envoy.gui;

import dev.sapphire.text.T;
import dev.envoy.module.waypoint.LocalWaypoints;
import dev.envoy.platform.WaypointPlatform;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiTextField;

final class GuiWaypointGroupEditor extends GuiScreen {
    private final GuiWaypointGroups parent;
    private final LocalWaypoints.Group draft;
    private GuiTextField name;
    private boolean confirming;
    private String error = "";

    GuiWaypointGroupEditor(GuiWaypointGroups parent, LocalWaypoints.Group draft) {
        this.parent = parent;
        this.draft = draft;
    }

    @Override
    public void initGui() {
        int left = width / 2 - 100;
        int top = height / 2 - 60;
        String text = name == null ? draft.name : name.getText();
        name = WaypointPlatform.textField(0, fontRendererObj, left, top, 200);
        name.setMaxStringLength(64);
        name.setText(text == null ? "" : text);
        name.setFocused(true);
        buttonList.clear();
        if (confirming) {
            buttonList.add(new GuiButton(5, left, top + 24, 98, 20, T.t("Keep waypoints")));
            buttonList.add(new GuiButton(6, left + 102, top + 24, 98, 20, T.t("Delete all")));
            buttonList.add(new GuiButton(7, left, top + 48, 200, 20, T.t("Cancel")));
            return;
        }
        buttonList.add(new GuiButton(1, left, top + 24, 200, 20, T.t("Appearance")));
        buttonList.add(new GuiButton(2, left, top + 48, 98, 20, T.t("Save")));
        buttonList.add(new GuiButton(3, left + 102, top + 48, 98, 20, T.t("Cancel")));
        if (draft.id != null) buttonList.add(new GuiButton(4, left, top + 72, 200, 20, T.t("Delete group")));
    }

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        drawDefaultBackground();
        int top = height / 2 - 60;
        String title = confirming ? "Delete group?" : draft.id == null ? "New waypoint group" : "Edit waypoint group";
        drawCenteredString(fontRendererObj, T.t(title), width / 2, top - 20, 0xFFFFFF);
        if (confirming) {
            drawCenteredString(fontRendererObj, fontRendererObj.trimStringToWidth(draft.name, 200), width / 2, top + 5, 0xAAAAAA);
        } else {
            name.drawTextBox();
            if (!error.isEmpty()) drawCenteredString(fontRendererObj, error, width / 2, top + 98, 0xFF5555);
        }
        super.drawScreen(mouseX, mouseY, partialTicks);
    }

    @Override
    protected void actionPerformed(GuiButton button) {
        switch (button.id) {
            case 1:
                mc.displayGuiScreen(new GuiWaypointAppearance(this, draft.appearance, appearance -> draft.appearance = appearance));
                break;
            case 2: save(); break;
            case 3: close(); break;
            case 4: confirming = true; initGui(); break;
            case 5:
            case 6: LocalWaypoints.removeGroup(draft.id, button.id == 6); close(); break;
            case 7: confirming = false; initGui(); break;
            default: break;
        }
    }

    @Override
    protected void keyTyped(char typedChar, int keyCode) {
        if (keyCode == 1) {
            if (confirming) { confirming = false; initGui(); }
            else close();
        } else if (!confirming) {
            if (keyCode == 28) save();
            else name.textboxKeyTyped(typedChar, keyCode);
        }
    }

    @Override
    protected void mouseClicked(int mouseX, int mouseY, int button) {
        super.mouseClicked(mouseX, mouseY, button);
        if (!confirming) name.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public void updateScreen() { name.updateCursorCounter(); }

    private void save() {
        draft.name = name.getText();
        try {
            LocalWaypoints.saveGroup(draft);
            close();
        } catch (IllegalArgumentException invalid) {
            error = invalid.getMessage();
        }
    }

    private void close() { mc.displayGuiScreen(parent); }
}
