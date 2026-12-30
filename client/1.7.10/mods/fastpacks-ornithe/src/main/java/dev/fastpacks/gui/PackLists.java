package dev.fastpacks.gui;

import java.util.List;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.GuiScreenResourcePacks;
import net.minecraft.client.gui.GuiTextField;
import net.minecraft.client.resources.ResourcePackListEntry;

@SuppressWarnings("unchecked")
final class PackLists {
    /**
     * The selected list ends and its option rows start 93 above the bottom.
     */
    static final int SELECTED_GAP = 42, OPTIONS_TOP = 93;

    /**
     * Whether packs carry a format, which "Show Incompatible Packs" depends on.
     */
    static final boolean HAS_FORMATS = false;

    private PackLists() {}

    static GuiTextField searchField(FontRenderer font, int x, int y, int width, int height) {
        return new GuiTextField(font, x, y, width, height);
    }

    static List<ResourcePackListEntry> available(GuiScreenResourcePacks screen) {
        return screen.m_58993800();
    }

    static List<ResourcePackListEntry> selected(GuiScreenResourcePacks screen) {
        return screen.m_29464347();
    }

    static void changed(GuiScreenResourcePacks screen) {
        // 1.7.10 always applies the selected list on Done
    }

    static ResourcePackListEntry folderRow(GuiScreenResourcePacks screen, String title, String detail, boolean back, Runnable open) {
        return new FolderRow(screen, title, detail, back, open);
    }

    /**
     * Returns the pack format of a row, where 1 is the one this game version reads.
     */
    static int format(ResourcePackListEntry row) {
        return 1;
    }
}
