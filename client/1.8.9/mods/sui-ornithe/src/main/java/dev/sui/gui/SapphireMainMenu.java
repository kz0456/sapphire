package dev.sui.gui;

import dev.sui.Sui;
import net.minecraft.client.gui.GuiMainMenu;
import net.minecraft.client.gui.GuiLanguage;
import net.minecraft.client.gui.GuiMultiplayer;
import net.minecraft.client.gui.GuiOptions;
import net.minecraft.client.gui.GuiSelectWorld;

/**
 * The title screen (see {@link dev.sui.sapphire.SapphireTitle}), drawn over the menu panorama.
 *
 * <p>Extends GuiMainMenu for the mods that look for it.
 */
public final class SapphireMainMenu extends GuiMainMenu {
    private final dev.sui.sapphire.SapphireTitle title = new dev.sui.sapphire.SapphireTitle(this::action);

    @Override public void initGui() {
        try {
            title.init(width, height);
            ScreenFade.enter(this);
        } catch (Throwable error) { fallback("initialization", error); }
    }

    private void action(int id) {
        switch (id) {
            case dev.sui.sapphire.SapphireTitle.SINGLEPLAYER: mc.displayGuiScreen(new GuiSelectWorld(this)); break;
            case dev.sui.sapphire.SapphireTitle.MULTIPLAYER: mc.displayGuiScreen(new GuiMultiplayer(this)); break;
            case dev.sui.sapphire.SapphireTitle.OPTIONS: mc.displayGuiScreen(new GuiOptions(this, mc.gameSettings)); break;
            case dev.sui.sapphire.SapphireTitle.MODS: mc.displayGuiScreen(new ModuleMenu(this, true)); break;
            case dev.sui.sapphire.SapphireTitle.WARDROBE: mc.displayGuiScreen(ModuleMenu.wardrobe(this)); break;
            case dev.sui.sapphire.SapphireTitle.LANGUAGE: mc.displayGuiScreen(new GuiLanguage(this, mc.gameSettings, mc.getLanguageManager())); break;
            case dev.sui.sapphire.SapphireTitle.QUIT: mc.shutdown(); break;
            case dev.sui.sapphire.SapphireTitle.SEND_LOGS: mc.displayGuiScreen(new SendLogsScreen(this)); break;
            default: break;
        }
    }

    @Override public void onGuiClosed() {
        super.onGuiClosed();
        dev.sui.sapphire.Opening.end();
        ScreenFade.left(null);
    }

    @Override public void updateScreen() { MenuPanorama.tick(); }

    @Override public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        try {
            MenuPanorama.draw(width, height, partialTicks);
            title.draw(mouseX, mouseY, mc.getSession().getUsername());
            ScreenFade.draw(this);
        } catch (Throwable error) { fallback("drawing", error); }
    }

    @Override public void handleMouseInput() {
        if (!title.scroll(org.lwjgl.input.Mouse.getEventDWheel())) super.handleMouseInput();
    }

    @Override protected void mouseClicked(int mouseX, int mouseY, int button) {
        try { title.press(mouseX, mouseY, button); } catch (Throwable error) { fallback("mouse input", error); }
    }

    @Override protected void mouseReleased(int mouseX, int mouseY, int button) {
        try { title.release(mouseX, mouseY, button); } catch (Throwable error) { fallback("mouse input", error); }
    }

    @Override protected void keyTyped(char typedChar, int keyCode) {
        // Escape does nothing on the title screen
        if (!dev.sui.feature.clips.ClipsModule.screenKey(this, MenuKey.codeOf(typedChar, keyCode))) title.key(keyCode);
    }

    private void fallback(String area, Throwable error) {
        Sui.reportOnce("main-menu " + area, error);
        dev.sui.sapphire.Gfx.veil = 1;
        Sui.openVanillaMenuOnce();
        mc.displayGuiScreen(new GuiMainMenu());
    }
}
