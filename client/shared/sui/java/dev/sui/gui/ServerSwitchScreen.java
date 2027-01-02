package dev.sui.gui;

import dev.sui.Sui;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiMultiplayer;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.network.NetHandlerPlayClient;
import net.minecraft.network.NetworkManager;
import net.minecraft.util.ChatComponentText;

/**
 * The server list of the game, opened from the pause menu while still on a server.
 *
 * <p>Nothing is left until a server is picked. The game then drops the world as it starts the new connection, and this
 * screen closes the old one like the Disconnect button does, so that the old server sees a normal quit instead of a
 * timeout. Cancel returns to the pause menu and Escape to the game. A join that fails returns here through the
 * disconnect screen, where Cancel goes to the title screen because no world is left.
 */
public final class ServerSwitchScreen extends GuiMultiplayer {
    /**
     * The ID of vanilla's Cancel button on the server list.
     */
    static final int CANCEL_BUTTON = 0;

    /**
     * The connection of the server being left, until it is closed.
     */
    private NetworkManager leaving;
    private final ServerData from;

    public ServerSwitchScreen(GuiScreen pauseMenu) {
        super(pauseMenu);
        Minecraft game = Minecraft.getMinecraft();
        NetHandlerPlayClient handler = game.getNetHandler();
        this.leaving = handler != null ? handler.getNetworkManager() : null;
        this.from = game.getCurrentServerData();
    }

    /**
     * Whether the old connection must be closed now, which is the case if it is still open while its world is gone.
     */
    static boolean closeOld(boolean hadConnection, boolean worldGone, boolean stillOpen) {
        return hadConnection && worldGone && stillOpen;
    }

    /**
     * Whether Cancel must go to the title screen because the world of the pause menu is gone.
     */
    static boolean cancelToTitle(int buttonId, boolean worldGone) {
        return buttonId == CANCEL_BUTTON && worldGone;
    }

    @Override protected void actionPerformed(GuiButton button) {
        if (button != null && button.enabled && cancelToTitle(button.id, this.mc.theWorld == null)) {
            this.mc.displayGuiScreen(null);
            return;
        }
        super.actionPerformed(button);
    }

    @Override public void onGuiClosed() {
        super.onGuiClosed();
        leaveOld();
    }

    /**
     * Direct Connect joins from a screen of its own, so the join does not close this one.
     */
    @Override public void confirmClicked(boolean result, int id) {
        super.confirmClicked(result, id);
        leaveOld();
    }

    /**
     * Closes the connection of the server being left, once its world is gone.
     */
    private void leaveOld() {
        try {
            NetworkManager old = this.leaving;
            boolean worldGone = this.mc.theWorld == null;
            if (worldGone) this.leaving = null;
            if (!closeOld(old != null, worldGone, old != null && old.isChannelOpen())) return;
            old.closeChannel(new ChatComponentText("Quitting"));
            ServerData to = this.mc.getCurrentServerData();
            if (to != null && to != this.from) dev.sui.feature.autoreconnect.AutoReconnectModule.switchedTo(to);
        } catch (Throwable error) {
            Sui.reportOnce("server switch", error);
        }
    }
}
