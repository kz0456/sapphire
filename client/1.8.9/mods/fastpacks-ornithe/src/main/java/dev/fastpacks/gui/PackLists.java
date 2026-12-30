package dev.fastpacks.gui;

import java.util.List;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.GuiScreenResourcePacks;
import net.minecraft.client.gui.GuiTextField;
import net.minecraft.client.resources.ResourcePackListEntry;
import net.minecraft.client.resources.ResourcePackListEntryFound;

final class PackLists {
    /**
     * The selected list ends 113 above the bottom and its option rows start 111 above it.
     */
    static final int SELECTED_GAP = 62, OPTIONS_TOP = 111;

    /**
     * Whether packs carry a format, which "Show Incompatible Packs" depends on.
     */
    static final boolean HAS_FORMATS = true;

    private PackLists() {}

    static GuiTextField searchField(FontRenderer font, int x, int y, int width, int height) {
        return new GuiTextField(0, font, x, y, width, height);
    }

    static List<ResourcePackListEntry> available(GuiScreenResourcePacks screen) {
        return screen.getAvailableResourcePacks();
    }

    static List<ResourcePackListEntry> selected(GuiScreenResourcePacks screen) {
        return screen.getSelectedResourcePacks();
    }

    static void changed(GuiScreenResourcePacks screen) {
        screen.markChanged();
    }

    static ResourcePackListEntry folderRow(GuiScreenResourcePacks screen, String title, String detail, boolean back, Runnable open) {
        return new FolderRow(screen, title, detail, back, open);
    }

    /**
     * Returns the pack format of a row, where 1 is the one this game version reads.
     */
    static int format(ResourcePackListEntry row) {
        return ((ResourcePackListEntryFound) row).m_87276799().m_91401341();
    }
}
