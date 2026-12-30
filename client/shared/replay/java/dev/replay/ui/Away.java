package dev.replay.ui;

import dev.sapphire.text.T;
import dev.replay.api.PlayerSession;
import dev.replay.api.Replays;
import dev.replay.ui.kit.ClipsScreen;
import dev.replay.ui.kit.Dialog;
import dev.replay.ui.kit.Ui;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiMainMenu;
import net.minecraft.client.multiplayer.GuiConnecting;
import net.minecraft.client.multiplayer.ServerData;

/**
 * Leaves a server to play a replay, and joins it again.
 *
 * <p>This never happens without asking.
 */
final class Away {
  private static ServerData left;

  private Away() {}

  static boolean inWorld() {
    Minecraft mc = Minecraft.getMinecraft();
    return mc.theWorld != null && Replays.engine().player().session() == null;
  }

  /**
   * Run {@code then}, asking to leave first if the player is in a world.
   *
   * @param what One of "edit", "play" and "export".
   */
  static void leaveTo(ClipsScreen screen, String what, Runnable then) {
    if (!inWorld()) {
      then.run();
      return;
    }
    Minecraft mc = Minecraft.getMinecraft();
    ServerData server = mc.getCurrentServerData();
    boolean alone = mc.isIntegratedServerRunning() || server == null;
    String name = alone ? T.t("this world") : Words.server(server.serverIP);
    screen.ask(new Dialog(screen, T.f(what.equals("edit") ? "Leave %s to edit?" : what.equals("play") ? "Leave %s to play?" : "Leave %s to export?", name),
        alone ? "Replays run in the game itself, so the world has to be closed first. It is saved."
            : "Replays run in the game itself, so you have to leave the server first. Clips keeps a button to join it again.")
        .answer("Stay", Ui.RAISED, null).answer("Leave", Ui.PRIMARY, () -> {
          left = alone ? null : server;
          leave(mc);
          mc.displayGuiScreen(screen);
          then.run();
        }));
  }

  private static void leave(Minecraft mc) {
    if (mc.theWorld != null) mc.theWorld.sendQuittingDisconnectingPacket();
    mc.loadWorld(null);
  }

  /**
   * Returns the server that was left for the editor, or null.
   */
  static String server() {
    return left == null || Minecraft.getMinecraft().theWorld != null ? null : Words.server(left.serverIP);
  }

  static void rejoin() {
    ServerData server = left;
    if (server == null) return;
    left = null;
    Minecraft mc = Minecraft.getMinecraft();
    Runnable join = () -> mc.displayGuiScreen(new GuiConnecting(new GuiMainMenu(), mc, server));
    PlayerSession session = Replays.engine().player().session();
    if (session == null) join.run();
    else session.close(join);
  }

  /**
   * Invoked when the player joined something by themselves, which ends the offer to go back.
   */
  static void joined() {
    left = null;
  }
}
