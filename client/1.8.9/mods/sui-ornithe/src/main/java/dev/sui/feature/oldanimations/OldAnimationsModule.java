package dev.sui.feature.oldanimations;

import dev.sui.feature.FeatureModule;
import dev.sui.hud.Setting;

/**
 * Brings back the animations of 1.7: the enchantment glint, the hit color, smooth sneaking, block hitting, the
 * item angles in first and third person and "always swing".
 *
 * <p>Ported from the Old Animations mod, whose options each have their own switch. The mixins call
 * {@link OldAnimationsHooks}.
 */
public final class OldAnimationsModule extends FeatureModule {
  public final Setting.Toggle glintRendering = grouped("Animations",
      add(new Setting.Toggle("Glint Rendering", true, "Enchanted items use the 1.7 glint.")));
  public final Setting.Toggle hitColor = grouped("Animations",
      add(new Setting.Toggle("Hit Color", true, "Hits use the stronger red of 1.7, which colors armor too.")));
  public final Setting.Toggle hurtCameraShake = grouped("Animations",
      add(new Setting.Toggle("Hurt camera shake", true, "Use the 1.7 timing for camera tilt after damage.")));
  public final Setting.Toggle smoothSneaking = grouped("Animations",
      add(new Setting.Toggle("Smooth Sneaking", true, "Your camera lowers gradually when you sneak.")));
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
