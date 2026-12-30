package dev.sui.hud.module;

import dev.sui.hud.AbstractHudModule;
import dev.sui.hud.Anchor;
import dev.sui.hud.Setting;

/**
 * Controls the blur behind menus opened in a world.
 */
public final class GuiBlurModule extends AbstractHudModule {
    public final Setting.Slider strength = add(new Setting.Slider("Blur strength", 4, 0, 20, 1, "How much the world blurs behind the menu"));
    public final Setting.Toggle clientMenus = add(new Setting.Toggle("Client menus", true, "Blur the world behind Sapphire menus"));
    public final Setting.Toggle inventory = add(new Setting.Toggle("Inventory", true, "Blur the world behind containers and inventories"));
    public final Setting.Toggle pause = add(new Setting.Toggle("Pause menu", true, "Blur the world behind the pause menu"));

    public GuiBlurModule() {
        super("Menu Blur", true, Anchor.TOP_LEFT, 0, 0, 0, 0);
        background.makeDefault(false);
    }

    @Override public boolean hasHud() { return false; }

    @Override protected void draw(float partialTicks, boolean editor) { }
}
