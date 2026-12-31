package dev.envoy.gui;

import dev.sapphire.desktop.LinuxDialogs;
import dev.sapphire.text.T;
import dev.envoy.Envoy;
import dev.envoy.module.waypoint.LocalWaypoints;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;

import java.awt.FileDialog;
import java.awt.Frame;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;

final class GuiWaypointTransfer extends GuiScreen {
    private static final String EXTENSION = ".lcwaypointgroup";
    private static final int MAX_FILE_SIZE = 2 * 1024 * 1024;
    private final GuiWaypointGroups parent;
    private final LocalWaypoints.Group group;
    private GuiButton clipboard;
    private boolean include = true;
    private boolean busy;
    private String status = "";

    GuiWaypointTransfer(GuiWaypointGroups parent, LocalWaypoints.Group group) {
        this.parent = parent;
        this.group = group;
    }

    @Override
    public void initGui() {
        buttonList.clear();
        int left = width / 2 - 100;
        int top = height / 2 - 44;
        clipboard = addAction(1, left, top, group == null ? "Paste from clipboard" : "Copy to clipboard");
        addAction(2, left, top + 24, group == null ? "Open file" : "Save file");
        if (group != null) addAction(3, left, top + 48, include ? "Include waypoints: On" : "Include waypoints: Off");
        buttonList.add(new GuiButton(4, left, top + 72, 200, 20, T.t("Back")));
    }

    private GuiButton addAction(int id, int x, int y, String label) {
        GuiButton button = new GuiButton(id, x, y, 200, 20, T.t(label));
        button.enabled = !busy;
        buttonList.add(button);
        return button;
    }

    @Override
    public void drawScreen(int x, int y, float partialTicks) {
        drawDefaultBackground();
        drawCenteredString(fontRendererObj, group == null ? T.t("Import waypoint groups") : T.f("Share %s", group.name),
            width / 2, height / 2 - 68, 0xFFFFFF);
        drawCenteredString(fontRendererObj, T.t(status), width / 2, height / 2 + 56, 0xCCCCCC);
        super.drawScreen(x, y, partialTicks);
    }

    @Override
    protected void actionPerformed(GuiButton button) {
        if (!button.enabled) return;
        switch (button.id) {
            case 1:
                try {
                    if (group == null) imported(getClipboardString());
                    else {
                        setClipboardString(LocalWaypoints.exportGroup(group.id, include));
                        status = "Copied group";
                    }
                } catch (RuntimeException error) {
                    failed(error);
                }
                break;
            case 2:
                try {
                    chooseFile(group == null ? null : LocalWaypoints.exportGroup(group.id, include));
                } catch (RuntimeException error) {
                    failed(error);
                }
                break;
            case 3:
                include = !include;
                initGui();
                break;
            case 4:
                mc.displayGuiScreen(parent);
                break;
            default: break;
        }
    }

    @Override
    protected void keyTyped(char typedChar, int keyCode) {
        if (keyCode == 1) mc.displayGuiScreen(parent);
        else if (group == null && !busy && keyCode == org.lwjgl.input.Keyboard.KEY_V && isCtrlKeyDown()) {
            actionPerformed(clipboard);
        }
    }

    private void imported(String text) {
        int added = LocalWaypoints.importGroups(text);
        status = added == 0 ? "No new groups or waypoints" : "Imported waypoint data";
    }

    private void chooseFile(String export) {
        busy = true;
        status = "";
        initGui();
        CompletableFuture.supplyAsync(() -> {
            try {
                Path selected = choose(export != null);
                if (selected == null) return null;
                if (export == null) return readFile(selected);
                writeFile(selected, export);
                return "";
            } catch (IOException error) {
                throw new java.io.UncheckedIOException(error);
            }
        }).whenComplete((text, error) -> mc.addScheduledTask(() -> {
            if (mc.currentScreen != this) return;
            busy = false;
            if (error != null) failed(error);
            else if (text != null) {
                try {
                    if (export == null) imported(text);
                    else status = "Saved group";
                } catch (RuntimeException invalid) {
                    failed(invalid);
                }
            }
            initGui();
        }));
    }

    /**
     * Ask for the file. Returns null if none was chosen.
     */
    private static Path choose(boolean save) throws IOException {
        String title = T.t(save ? "Save waypoint group" : "Open waypoint group");
        String suggested = save ? "waypoint-group" + EXTENSION : "";
        if (System.getProperty("os.name", "").startsWith("Linux")) {
            String filter = "*" + EXTENSION + "|*" + EXTENSION;
            String path = save ? LinuxDialogs.save(title, filter, suggested) : LinuxDialogs.pick(false, title, filter, "");
            if (path == null) throw new IOException("Neither zenity nor kdialog is installed");
            return path.isEmpty() ? null : new File(path).toPath();
        }
        FileDialog dialog = new FileDialog((Frame) null, title, save ? FileDialog.SAVE : FileDialog.LOAD);
        dialog.setFilenameFilter((directory, name) -> name.toLowerCase(Locale.ROOT).endsWith(EXTENSION));
        if (save) dialog.setFile(suggested);
        try {
            dialog.setVisible(true);
            String filename = dialog.getFile();
            return filename == null ? null : new File(dialog.getDirectory(), filename).toPath();
        } finally {
            dialog.dispose();
        }
    }

    static String readFile(Path selected) throws IOException {
        try (InputStream file = Files.newInputStream(selected)) {
            ByteArrayOutputStream data = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            int count;
            while ((count = file.read(buffer)) != -1) {
                if (data.size() + count > MAX_FILE_SIZE) throw new IOException("Waypoint group file is too large");
                data.write(buffer, 0, count);
            }
            return new String(data.toByteArray(), StandardCharsets.UTF_8);
        }
    }

    static void writeFile(Path selected, String text) throws IOException {
        String name = selected.getFileName().toString();
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        if (name.toLowerCase(Locale.ROOT).endsWith(EXTENSION)) Files.write(selected, bytes);
        else Files.write(selected.resolveSibling(name + EXTENSION), bytes, StandardOpenOption.CREATE_NEW);
    }

    private void failed(Throwable error) {
        Envoy.LOGGER.warn("[Waypoints] Could not exchange waypoint groups", error);
        status = group == null ? "Could not import waypoint groups" : "Could not share waypoint group";
    }
}
