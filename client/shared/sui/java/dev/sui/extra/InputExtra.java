package dev.sui.extra;

import dev.sui.feature.FeatureModule;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.inventory.Slot;

/**
 * A module the service hands to some players while the game runs, which follows the player's clicks.
 *
 * <p>Everything here is called on the client thread.
 */
public abstract class InputExtra extends FeatureModule {
  protected InputExtra(String name) {
    super(name, false);
  }

  /**
   * The name the module goes by in the settings reported to a server, or null when it is not reported.
   */
  public String reportKey() { return null; }

  /**
   * The rows of the module's page: a {@link String} is a heading, the others are {@link dev.sui.hud.Setting}s and
   * {@link Choices}.
   */
  public abstract List<Object> rows();

  /**
   * Invoked at the start of each frame.
   */
  public void frame() {}

  /**
   * Invoked at the start of each game tick.
   *
   * @return Whether to end the wait the game puts on attacks after a screen closes.
   */
  public boolean tick(Minecraft mc) { return false; }

  /**
   * Invoked when the open screen changes.
   */
  public void release() {}

  /**
   * Invoked when the game asks for the next attack press.
   *
   * @param pressed Whether the player pressed the button.
   * @return Whether the game should attack.
   */
  public boolean attack(Minecraft mc, boolean pressed) { return pressed; }

  /**
   * Invoked when the player moves a stack with Shift and the left button.
   */
  public void quickMoved(Minecraft mc, GuiContainer gui, Slot slot) {}

  /**
   * Whether the stack under the cursor should be moved again this tick.
   */
  public boolean repeatQuickMove(Minecraft mc, GuiContainer gui, Slot slot) { return false; }

  /**
   * The clicks of the last second while the button is held, or -1 to count the presses.
   */
  public int clicksHeld() { return -1; }
}
