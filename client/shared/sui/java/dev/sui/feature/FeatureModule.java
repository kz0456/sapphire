package dev.sui.feature;

import dev.sui.hud.AbstractHudModule;
import dev.sui.hud.Anchor;

/**
 * A Sapphire feature that has no HUD box, such as freelook, FOV changer or scroll tweaks.
 *
 * <p>It appears as its own card in the mods menu with an on/off switch and its own settings, which are saved with the rest
 * of Sapphire's config. Subclasses add settings with {@code add(...)} (or {@code grouped("Heading", add(...))}) and
 * read them from mixins through {@link Features#get(Class)}.
 */
public abstract class FeatureModule extends AbstractHudModule {
  protected FeatureModule(String name, boolean enabledByDefault) {
    super(name, enabledByDefault, Anchor.TOP_LEFT, 0, 0, 0, 0);
  }

  @Override public final boolean hasHud() { return false; }

  @Override protected final void draw(float partialTicks, boolean editor) { }

  /**
   * Add a setting of another module to this card. This is used to merge cards.
   */
  public final void adopt(dev.sui.hud.Setting<?> setting) { add(setting); }

  /**
   * Whether the card is shown in the mods menu. A staff card is hidden while not in staff mode, for example.
   *
   * <p>The module keeps working while hidden.
   */
  public boolean visible() { return true; }

  /**
   * The menu tab the card is listed under. Either "UTILITY", "VISUALS" or "HUD".
   */
  public String category() { return "VISUALS"; }
}
