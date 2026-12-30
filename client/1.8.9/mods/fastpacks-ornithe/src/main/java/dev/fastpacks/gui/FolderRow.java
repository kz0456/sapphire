package dev.fastpacks.gui;

import net.minecraft.client.gui.GuiScreenResourcePacks;
import net.minecraft.client.resources.ResourcePackListEntry;

/**
 * A folder or the back row in the Vanilla pack list, which Minecraft draws like a pack.
 *
 * <p>Only added to the visible list, never to Minecraft's own.
 */
final class FolderRow extends ResourcePackListEntry {
    private final String title, detail;
    private final boolean back;
    private final Runnable open;

    FolderRow(GuiScreenResourcePacks screen, String title, String detail, boolean back, Runnable open) {
        super(screen);
        this.title = title;
        this.detail = detail;
        this.back = back;
        this.open = open;
    }

    @Override
    public boolean mousePressed(int slot, int x, int y, int button, int relativeX, int relativeY) {
        open.run();
        return true;
    }

    @Override protected int m_17363313() { return 1; }
    @Override protected String m_71422486() { return detail; }
    @Override protected String m_03187012() { return title; }
    @Override protected void m_11324864() { FolderIcons.bind(back); }
}
