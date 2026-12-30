package dev.envoy.gui;

import dev.sapphire.text.T;
import dev.envoy.EnvoySettings;
import dev.envoy.module.waypoint.LocalWaypoints;
import dev.envoy.module.waypoint.WaypointState;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiYesNo;
import net.minecraft.client.gui.GuiYesNoCallback;
import org.lwjgl.input.Mouse;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class GuiWaypointManager extends GuiScreen implements GuiYesNoCallback {
    private static final int TOP = 55, ROW_HEIGHT = 28, ACTION_BASE = 100;
    private static final int EDIT = 0, VISIBILITY = 1, DELETE = 2;
    private final GuiScreen parent;
    private final List<ManagedPoint> points = new ArrayList<ManagedPoint>();
    private final Map<String, LocalWaypoints.Group> customGroups = new HashMap<String, LocalWaypoints.Group>();
    private int scrollOffset;
    private Group group = Group.ALL;
    private String groupId;

    private enum Group {
        ALL("All waypoints"), PERSONAL("Saved waypoints"), QUICK("Quick waypoints"), DEATH("Death waypoints"), SERVER("Server waypoints");

        final String label;
        Group(String label) { this.label = label; }
    }

    private static final class ManagedPoint {
        final LocalWaypoints.Waypoint local;
        final WaypointState.Waypoint server;

        ManagedPoint(LocalWaypoints.Waypoint local, WaypointState.Waypoint server) {
            this.local = local;
            this.server = server;
        }
        boolean isServer() { return server != null; }
        boolean canDelete() { return !isServer() || !server.preventRemoval; }
        String name() { return isServer() ? server.name : local.name; }
        int x() { return isServer() ? server.x : local.x; }
        int y() { return isServer() ? server.y : local.y; }
        int z() { return isServer() ? server.z : local.z; }
        int color() { return isServer() ? server.colorArgb : local.colorArgb; }
        boolean visible() { return isServer() ? !server.hidden : local.visible; }
    }

    public GuiWaypointManager(GuiScreen parent) { this.parent = parent; }

    @Override
    public void initGui() { reload(); }

    void openGroup(String id) {
        groupId = id;
        scrollOffset = 0;
        mc.displayGuiScreen(this);
    }

    private void reload() {
        points.clear();
        customGroups.clear();
        for (LocalWaypoints.Group custom : LocalWaypoints.groups()) customGroups.put(custom.id, custom);
        if (groupId != null && !customGroups.containsKey(groupId)) groupId = null;
        for (LocalWaypoints.Waypoint local : LocalWaypoints.current()) {
            if (groupId == null ? group == Group.ALL || group.name().equals(local.kind().name()) : groupId.equals(local.groupId())) {
                points.add(new ManagedPoint(local, null));
            }
        }
        for (WaypointState.Waypoint server : WaypointState.all())
            if (groupId == null && (group == Group.ALL || group == Group.SERVER) && WaypointState.inCurrentWorld(server)) {
                points.add(new ManagedPoint(null, server));
            }
        scrollOffset = constrainScroll(scrollOffset);
        layoutButtons();
    }

    private void layoutButtons() {
        buttonList.clear();
        String filter = groupId == null ? T.t(group.label) : customGroups.get(groupId).name;
        buttonList.add(new GuiButton(3, width / 2 - 100, 34, 124, 18, fontRendererObj.trimStringToWidth(filter, 114)));
        buttonList.add(new GuiButton(4, width / 2 + 28, 34, 72, 18, T.t("Groups")));
        buttonList.add(new GuiButton(1, width / 2 - 102, height - 26, 100, 20, T.t("New waypoint")));
        buttonList.add(new GuiButton(2, width / 2 + 2, height - 26, 100, 20, T.t("Back")));
        for (int index = 0; index < points.size(); index++) {
            int y = rowY(index);
            if (y < TOP || y > height - 52) continue;
            ManagedPoint point = points.get(index);
            int id = ACTION_BASE + index * 3;
            buttonList.add(actionButton(id + EDIT, width - 166, y, 48, T.in("small", "Edit"), !point.isServer()));
            buttonList.add(actionButton(id + VISIBILITY, width - 114, y, 54, T.in("small", point.visible() ? "Hide" : "Show"), true));
            buttonList.add(actionButton(id + DELETE, width - 56, y, 50, T.in("small", "Delete"), point.canDelete()));
        }
    }

    private static GuiButton actionButton(int id, int x, int rowY, int width, String text, boolean enabled) {
        GuiButton button = new GuiButton(id, x, rowY + 4, width, 20, text);
        button.enabled = enabled;
        return button;
    }

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        drawDefaultBackground();
        drawCenteredString(fontRendererObj, T.t("Waypoints"), width / 2, 22, 0xFFFFFF);
        for (int index = 0; index < points.size(); index++) {
            int y = rowY(index);
            if (y >= TOP && y <= height - 52) paint(points.get(index), y);
        }
        super.drawScreen(mouseX, mouseY, partialTicks);
    }

    private void paint(ManagedPoint point, int y) {
        drawRect(6, y, width - 6, y + 26, 0x50000000);
        drawRect(8, y + 4, 12, y + 22, point.color());
        double distance = mc.thePlayer == null ? 0.0D
            : mc.thePlayer.getDistance(point.x() + 0.5D, point.y(), point.z() + 0.5D);
        LocalWaypoints.Group custom = point.isServer() ? null : customGroups.get(point.local.groupId());
        String suffix = point.isServer() ? " [" + T.t("Server") + "]" : custom != null && groupId == null ? " [" + custom.name + "]" : "";
        String label = fontRendererObj.trimStringToWidth(LocalWaypoints.shown(point.name()) + suffix, Math.max(0, width - 190));
        fontRendererObj.drawStringWithShadow(label, 17, y + 4, point.visible() && (custom == null || custom.visible) ? 0xFFFFFF : 0x888888);
        fontRendererObj.drawString(point.x() + ", " + point.y() + ", " + point.z() + "  " + Math.round(distance) + "m",
            17, y + 15, 0xAAAAAA);
    }

    private int rowY(int index) { return TOP + index * ROW_HEIGHT - scrollOffset; }

    @Override
    public void handleMouseInput() {
        super.handleMouseInput();
        int wheel = Mouse.getEventDWheel();
        if (wheel == 0) return;
        scrollOffset = constrainScroll(scrollOffset + (wheel < 0 ? ROW_HEIGHT : -ROW_HEIGHT));
        layoutButtons();
    }

    private int constrainScroll(int value) {
        int shown = Math.max(1, 1 + (height - 52 - TOP) / ROW_HEIGHT);
        int maximum = Math.max(0, points.size() - shown) * ROW_HEIGHT;
        return Math.max(0, Math.min(maximum, value));
    }

    @Override
    protected void actionPerformed(GuiButton button) {
        if (button.id == 1) { mc.displayGuiScreen(new GuiCreateWaypoint(this, null, groupId)); return; }
        if (button.id == 2) { mc.displayGuiScreen(parent); return; }
        if (button.id == 3) {
            if (groupId != null) {
                groupId = null;
                group = Group.ALL;
            } else {
                Group[] groups = Group.values();
                group = groups[(group.ordinal() + 1) % groups.length];
            }
            scrollOffset = 0;
            reload();
            return;
        }
        if (button.id == 4) { mc.displayGuiScreen(new GuiWaypointGroups(this)); return; }
        int encoded = button.id - ACTION_BASE;
        int index = encoded / 3;
        if (encoded < 0 || index >= points.size()) return;
        perform(points.get(index), encoded % 3, index);
    }

    private void perform(ManagedPoint point, int action, int index) {
        if (action == EDIT && !point.isServer()) {
            mc.displayGuiScreen(new GuiCreateWaypoint(this, point.local));
        } else if (action == VISIBILITY) {
            if (point.isServer()) WaypointState.setHidden(point.server, !point.server.hidden);
            else LocalWaypoints.setVisible(point.local.id, !point.local.visible);
            reload();
        } else if (action == DELETE && point.canDelete()) {
            if (EnvoySettings.confirmWaypointDelete) mc.displayGuiScreen(new GuiYesNo(this, T.t("Delete waypoint?"), LocalWaypoints.shown(point.name()), index));
            else {
                delete(point);
                reload();
            }
        }
    }

    @Override
    public void confirmClicked(boolean accepted, int id) {
        if (accepted && id >= 0 && id < points.size()) {
            ManagedPoint point = points.get(id);
            delete(point);
        }
        mc.displayGuiScreen(this);
        reload();
    }

    private static void delete(ManagedPoint point) {
        if (!point.canDelete()) return;
        if (point.isServer()) WaypointState.remove(point.server);
        else LocalWaypoints.remove(point.local.id);
    }
}
