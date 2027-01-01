package dev.sui.gui;

import dev.sapphire.text.T;
import dev.sui.Sui;
import dev.sui.feature.clips.ClipsModule;
import java.util.List;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiIngameMenu;
import net.minecraft.client.gui.GuiScreen;

/**
 * The pause menu. Multiplayer or Open to LAN uses the free row above Options and Mods & HUD.
 */
public final class SapphirePauseMenu extends GuiIngameMenu {
    static final int HUD_BUTTON = 9101, SERVERS_BUTTON = 9103;

    /**
     * The id of vanilla's Open to LAN button.
     */
    static final int LAN_BUTTON = 7;

    /**
     * Returns the screen to show instead of a pause screen made by the game. Anything else (already ours, or a subclass
     * from another mod) is left alone.
     */
    public static GuiScreen swap(GuiScreen screen) {
        if (screen == null || screen.getClass() != GuiIngameMenu.class) return screen;
        try { return new SapphirePauseMenu(); }
        catch (Throwable error) { Sui.reportOnce("pause menu construction", error); return screen; }
    }

    // vanilla rows are at height/4 + 8 (back to game), + 32 (achievements / statistics), + 80 (options / LAN), + 104
    // (leave). + 56 is free.

    static int[] playSlot(int width, int height) {
        return new int[] {width / 2 - 100, height / 4 + 56, 200, 20};
    }

    /**
     * Returns the x, y, width and height of Mods & HUD. This is beside Options, where vanilla has Open to LAN.
     */
    static int[] modsSlot(int width, int height) {
        return new int[] {width / 2 + 2, height / 4 + 80, 98, 20};
    }

    @Override public void initGui() {
        super.initGui();
        ScreenFade.enter(this);
        try { arrange(!this.mc.isIntegratedServerRunning()); }
        catch (Throwable error) { Sui.reportOnce("pause menu buttons", error); }
    }

    private void arrange(boolean onServer) {
        GuiButton lan = null;
        for (Object entry : this.buttonList) {
            if (entry instanceof GuiButton && ((GuiButton) entry).id == LAN_BUTTON) { lan = (GuiButton) entry; break; }
        }
        int[] play = playSlot(this.width, this.height);
        if (onServer) {
            // a server cannot be opened to LAN (vanilla grays the button out), so its place goes to Mods & HUD
            if (lan != null) this.buttonList.remove(lan);
            this.buttonList.add(button(SERVERS_BUTTON, play, T.t("Multiplayer")));
        } else if (lan != null) {
            // use the same id, so vanilla still opens its LAN screen. this has to be a new button because a button's
            // width cannot be changed.
            GuiButton moved = button(LAN_BUTTON, play, lan.displayString);
            moved.enabled = lan.enabled;
            moved.visible = lan.visible;
            this.buttonList.set(this.buttonList.indexOf(lan), moved);
        }
        this.buttonList.add(button(HUD_BUTTON, modsSlot(this.width, this.height), T.t("Mods & HUD")));
        clips = ClipsModule.pauseMenu(this, buttons());
    }

    /**
     * The parts added by the Clips module, or null while it is off.
     */
    private ClipsModule.PauseMenu clips;

    @SuppressWarnings("unchecked")
    private List<GuiButton> buttons() { return (List<GuiButton>) (List<?>) this.buttonList; }

    @Override public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        super.drawScreen(mouseX, mouseY, partialTicks);
        if (clips != null) clips.draw(mouseX, mouseY);
        logo();
        ScreenFade.draw(this);
    }

    /**
     * The button the logo goes back into, as x, y, width and height, or null before the first frame.
     */
    private int[] target;

    private void logo() {
        boolean camera = Emblem.kind() == Emblem.Kind.CAMERA && clips != null;
        if (target == null) target = camera ? clips.libraryButton() : modsSlot(this.width, this.height);
        int dots = dev.sui.sapphire.Gfx.guiScale();
        Emblem.at("pause", Emblem.Kind.NONE, (target[0] + target[2] / 2.0) * dots, (target[1] + target[3] / 2.0) * dots, 0, false);
    }

    @Override protected void mouseClicked(int mouseX, int mouseY, int button) {
        if (clips != null && clips.clicked(mouseX, mouseY, button)) return;
        try { super.mouseClicked(mouseX, mouseY, button); }
        catch (Exception error) { Sui.reportOnce("pause menu click", error); }
    }

    @Override protected void keyTyped(char typed, int key) {
        if (clips != null && clips.typed(typed, key) || ClipsModule.screenKey(this, MenuKey.codeOf(typed, key))) return;
        try { super.keyTyped(typed, key); }
        catch (Exception error) { Sui.reportOnce("pause menu key", error); }
    }

    @Override public void onGuiClosed() {
        super.onGuiClosed();
        ScreenFade.left(null);
        target = null;
        if (clips != null) clips.closed();
        clips = null;
    }

    private static GuiButton button(int id, int[] slot, String text) {
        return new GuiButton(id, slot[0], slot[1], slot[2], slot[3], text);
    }

    @Override protected void actionPerformed(GuiButton button) {
        if (clips != null && clips.pressed(button)) return;
        if (button.id == SERVERS_BUTTON) {
            try {
                // you stay connected while browsing, so there is nothing to confirm. leaving
                // happens on a pick.
                this.mc.displayGuiScreen(new ServerSwitchScreen(this));
            } catch (Throwable error) { Sui.reportOnce("pause menu server list", error); }
            return;
        }
        if (button.id == HUD_BUTTON) {
            try { this.mc.displayGuiScreen(new ModuleMenu(this)); }
            catch (Throwable error) { Sui.reportOnce("pause menu HUD screen", error); }
            return;
        }
        super.actionPerformed(button);
    }
}
