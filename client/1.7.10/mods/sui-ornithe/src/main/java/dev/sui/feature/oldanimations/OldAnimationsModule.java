package dev.sui.feature.oldanimations;

import dev.sui.feature.FeatureModule;
import dev.sui.hud.Setting;

/**
 * The settings of the 1.7 style animations.
 *
 * <p>1.7.10 already has all of them, so this module does nothing here. It is hidden from the menu and only kept for its
 * saved settings.
 */
public final class OldAnimationsModule extends FeatureModule {
  public final Setting.Toggle glintRendering = grouped("Animations",
      add(new Setting.Toggle("Glint Rendering", true, "Enchanted items use the 1.7 glint.")));
  public final Setting.Toggle smoothSneaking = grouped("Animations",
      add(new Setting.Toggle("Smooth Sneaking", true, "Your camera lowers gradually when you sneak, and sneaking players use their 1.7 pose.")));
  public final Setting.Toggle longerUnsneak = grouped("Animations",
      add(new Setting.Toggle("Longer Unsneak", true, "When you stop sneaking, your camera takes a few ticks to rise back to standing height (needs Smooth Sneaking).")));
  public final Setting.Toggle blockHitting = grouped("Items",
      add(new Setting.Toggle("Block Hitting", true, "Swings your arm even if you're using an item.")));
  public final Setting.Toggle firstPersonTransforms = grouped("Items",
      add(new Setting.Toggle("Item Transforms", true, "Held items use their 1.7 angle and size in first person.")));
  public final Setting.Toggle thirdPersonTransforms = grouped("Items",
      add(new Setting.Toggle("Third Person Item Transforms", true, "Players and mobs hold items the way they did in 1.7.")));
  public final Setting.Toggle alwaysSwing = grouped("Miscellaneous",
      add(new Setting.Toggle("Always Swing", true, "Your arm swings on every left click, even when vanilla 1.8 would skip the swing.")));

  private static volatile OldAnimationsModule instance;

  public OldAnimationsModule() {
    super("Old Animations", true);
    instance = this;
  }

  @Override public String category() { return "VISUALS"; }

  /**
   * Hidden, as everything this card offers is how 1.7.10 behaves anyway.
   */
  @Override public boolean visible() { return false; }

  /**
   * Returns the module when it exists and is switched on, or null.
   *
   * <p>Cheap enough to be called every frame.
   */
  public static OldAnimationsModule active() {
    OldAnimationsModule m = instance;
    return m != null && m.enabled() ? m : null;
  }

  /**
   * Returns the module when both it and the given option are on, or null.
   */
  public static OldAnimationsModule active(Setting.Toggle option) {
    OldAnimationsModule m = active();
    return m != null && option.get() ? m : null;
  }
}
