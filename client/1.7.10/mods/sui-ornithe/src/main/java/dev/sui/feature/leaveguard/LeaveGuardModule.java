package dev.sui.feature.leaveguard;

import dev.sapphire.text.T;
import dev.sui.feature.FeatureModule;
import dev.sui.feature.Features;
import dev.sui.hud.Setting;
import dev.sui.mixin.LeaveGuardMenuInvoker;
import java.util.List;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiMainMenu;
import net.minecraft.client.gui.GuiMultiplayer;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.util.EnumChatFormatting;

/**
 * Asks before the pause menu's leave button acts, on a screen of its own or by turning the button into a question that
 * needs a second press.
 *
 * <p>Only the button with id 1 is touched. On 1.7.10 vanilla always ends on the title screen, so after leaving a server
 * this module opens the server list instead.
 */
public final class LeaveGuardModule extends FeatureModule {
  /**
   * Vanilla's id of the leave button in the pause menu.
   */
  public static final int LEAVE_ID = 1;

  private final Setting.Toggle onButton = add(new Setting.Toggle(
      "Ask on the button itself", false,
      "Turn the leave button into a second-click question instead of opening a screen"));
  private final Setting.Toggle inWorlds = add(new Setting.Toggle(
      "Ask in singleplayer", true, "Confirm before leaving a local world"));
  private final Setting.Toggle onServers = add(new Setting.Toggle(
      "Ask on servers", true, "Confirm before disconnecting from a server"));
  private final Setting.Slider delay = add(new Setting.Slider(
      "Confirm delay", 0, 0, 10, 0.1f, "Seconds before the confirm button can be pressed"));
  private final Setting.Toggle leaveFirst = add(new Setting.Toggle(
      "Leave button first", false, "Put the leave button on the left and the back button on the right"));

  /**
   * The pause menu whose leave button currently shows the question, or null.
   */
  private GuiScreen questionMenu;
  private GuiButton questionButton;
  private int questionWait;

  /**
   * Whether vanilla's own leave action is running after the player confirmed.
   */
  private boolean confirmed;

  public LeaveGuardModule() { super("Confirm Disconnect", true); }

  @Override protected boolean offInReplay() { return true; }

  @Override public String category() { return "UTILITY"; }

  /**
   * Returns the module when it exists and is switched on, or null.
   */
  public static LeaveGuardModule active() {
    try {
      LeaveGuardModule module = Features.get(LeaveGuardModule.class);
      return module != null && (module.enabled() || dev.sui.server.ServerRulesBridge.competitiveGame()) ? module : null;
    } catch (Throwable failure) {
      return null;
    }
  }

  /**
   * Returns the module even while switched off, or null.
   */
  public static LeaveGuardModule any() {
    try {
      return Features.get(LeaveGuardModule.class);
    } catch (Throwable failure) {
      return null;
    }
  }

  private boolean inLocalWorld() { return mc.isIntegratedServerRunning(); }

  int waitTicks() { return Math.max(0, Math.round(delay.get() * 20f)); }

  boolean leaveOnLeft() { return leaveFirst.get(); }

  /**
   * Invoked when the leave button was pressed on a pause menu.
   *
   * @return Whether vanilla must not act now, as a question is shown instead.
   */
  public boolean holdBack(GuiScreen menu, GuiButton button, List<?> buttons) {
    if (confirmed) return false;
    boolean local = inLocalWorld();
    boolean required = !local && dev.sui.server.ServerRulesBridge.competitiveGame();
    if (!required && (local ? !inWorlds.get() : !onServers.get())) return false;
    if (!required && onButton.get() && buttons != null && !buttons.isEmpty()) {
      if (questionMenu == menu && questionButton == button) {
        if (questionWait > 0) return true;
        leaveNow(menu, button);
        return true;
      }
      ask(menu, button, local);
      return true;
    }
    mc.displayGuiScreen(new LeaveGuardScreen(this, menu, button, local));
    return true;
  }

  private void ask(GuiScreen menu, GuiButton button, boolean local) {
    questionMenu = menu;
    questionButton = button;
    questionWait = waitTicks();
    button.displayString = EnumChatFormatting.RED + T.t(local ? "Really save and quit?" : "Really disconnect?");
    button.enabled = questionWait <= 0;
  }

  /**
   * Invoked when the pause menu was built again, which removes any question on the old button.
   */
  public void menuRebuilt(GuiScreen menu) {
    questionMenu = null;
    questionButton = null;
    questionWait = 0;
  }

  /**
   * Invoked on each client tick of the pause menu, to count down the inline delay.
   */
  public void menuTick(GuiScreen menu) {
    if (questionMenu != menu || questionButton == null || questionWait <= 0) return;
    questionWait--;
    if (questionWait <= 0) questionButton.enabled = true;
  }

  /**
   * Runs vanilla's own leave action of the pause menu without asking again.
   */
  void leaveNow(GuiScreen menu, GuiButton button) {
    boolean fromServer = !inLocalWorld();
    questionMenu = null;
    questionButton = null;
    confirmed = true;
    try {
      ((LeaveGuardMenuInvoker) menu).sui$press(button);
    } finally {
      confirmed = false;
    }
    if (fromServer && mc.theWorld == null) mc.displayGuiScreen(new GuiMultiplayer(new GuiMainMenu()));
  }
}
