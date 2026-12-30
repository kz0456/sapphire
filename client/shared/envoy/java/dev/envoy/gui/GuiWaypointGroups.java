package dev.envoy.gui;

import dev.sapphire.text.T;
import dev.envoy.module.waypoint.LocalWaypoints;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import org.lwjgl.input.Mouse;

import java.util.List;

final class GuiWaypointGroups extends GuiScreen {
    private static final int TOP = 42, ROW = 24, FIRST_GROUP = 10;
    private final GuiWaypointManager parent;
    private List<LocalWaypoints.Group> groups;
    private int firstRow;
    private int visibleRows;

    GuiWaypointGroups(GuiWaypointManager parent) {
        this.parent = parent;
    }

    @Override
    public void initGui() {
        groups = LocalWaypoints.groups();
        visibleRows = Math.max(1, (height - TOP - 30) / ROW);
        scrollTo(firstRow);
    }

    private void scrollTo(int row) {
        firstRow = Math.max(0, Math.min(row, groups.size() - visibleRows));
        buttonList.clear();
        buttonList.add(new GuiButton(1, width / 2 - 122, height - 26, 80, 20, T.t("New group")));
        buttonList.add(new GuiButton(3, width / 2 - 40, height - 26, 80, 20, T.t("Import")));
        buttonList.add(new GuiButton(2, width / 2 + 42, height - 26, 80, 20, T.t("Back")));
        int usable = Math.min(width - 16, 330);
        int left = (width - usable) / 2;
        for (int index = firstRow; index < Math.min(firstRow + visibleRows, groups.size()); index++) {
            LocalWaypoints.Group group = groups.get(index);
            int y = TOP + (index - firstRow) * ROW;
            int id = FIRST_GROUP + index * 4;
            buttonList.add(new GuiButton(id, left, y, usable - 146, 20,
                fontRendererObj.trimStringToWidth(group.name, Math.max(0, usable - 156))));
            buttonList.add(new GuiButton(id + 1, left + usable - 144, y, 46, 20, T.in("small", group.visible ? "Hide" : "Show")));
            buttonList.add(new GuiButton(id + 2, left + usable - 96, y, 46, 20, T.in("small", "Edit")));
            buttonList.add(new GuiButton(id + 3, left + usable - 48, y, 48, 20, T.in("small", "Share")));
        }
    }

    @Override
    public void handleMouseInput() {
        super.handleMouseInput();
        int wheel = Mouse.getEventDWheel();
        if (wheel != 0) scrollTo(firstRow + (wheel < 0 ? 1 : -1));
    }

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        drawDefaultBackground();
        drawCenteredString(fontRendererObj, T.t("Waypoint groups"), width / 2, 22, 0xFFFFFF);
        if (groups.isEmpty()) drawCenteredString(fontRendererObj, T.t("No groups yet"), width / 2, height / 2, 0xAAAAAA);
        super.drawScreen(mouseX, mouseY, partialTicks);
    }

    @Override
    protected void actionPerformed(GuiButton button) {
        if (button.id == 1) {
            mc.displayGuiScreen(new GuiWaypointGroupEditor(this, new LocalWaypoints.Group()));
        } else if (button.id == 2) {
            mc.displayGuiScreen(parent);
        } else if (button.id == 3) {
            mc.displayGuiScreen(new GuiWaypointTransfer(this, null));
        } else if (button.id >= FIRST_GROUP) {
            int action = button.id - FIRST_GROUP;
            int index = action / 4;
            if (index >= groups.size()) return;
            LocalWaypoints.Group group = LocalWaypoints.group(groups.get(index).id);
            if (group == null) { initGui(); return; }
            switch (action % 4) {
                case 0: parent.openGroup(group.id); break;
                case 1:
                    group.visible = !group.visible;
                    LocalWaypoints.saveGroup(group);
                    initGui();
                    break;
                case 2: mc.displayGuiScreen(new GuiWaypointGroupEditor(this, group)); break;
                default: mc.displayGuiScreen(new GuiWaypointTransfer(this, group)); break;
            }
        }
    }

    @Override
    protected void keyTyped(char typedChar, int keyCode) {
        if (keyCode == 1) mc.displayGuiScreen(parent);
        if (keyCode == 200 || keyCode == 208) scrollTo(firstRow + (keyCode == 200 ? -1 : 1));
    }
}
