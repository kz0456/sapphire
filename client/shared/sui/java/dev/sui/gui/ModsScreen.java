package dev.sui.gui;

import net.minecraft.client.gui.GuiScreen;

/**
 * Opens the unified GUI on its Mods filter when the title screen's MODS button is pressed. Kept for compatibility.
 */
public final class ModsScreen extends ModuleMenu {
    public ModsScreen() {
        this(null);
    }

    public ModsScreen(GuiScreen parent) {
        super(parent, true);
    }
}
