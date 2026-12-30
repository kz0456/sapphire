package dev.sui.feature.hitboxes;

import dev.sui.Sui;
import dev.sui.feature.EarlierSettings;
import dev.sui.feature.FeatureModule;
import dev.sui.feature.Features;
import dev.sui.hud.Setting;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import net.minecraft.client.settings.KeyBinding;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityHanging;
import net.minecraft.entity.EntityLiving;
import net.minecraft.entity.IProjectile;
import net.minecraft.entity.item.EntityArmorStand;
import net.minecraft.entity.item.EntityItem;
import net.minecraft.entity.item.EntityXPOrb;
import net.minecraft.entity.monster.IMob;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.projectile.EntityArrow;
import net.minecraft.entity.projectile.EntityFishHook;
import net.minecraft.entity.projectile.EntityLargeFireball;
import net.minecraft.entity.projectile.EntitySmallFireball;
import net.minecraft.entity.projectile.EntityThrowable;
import net.minecraft.entity.projectile.EntityWitherSkull;
import org.lwjgl.input.Keyboard;

/**
 * Draws configurable hitboxes instead of the game's F3+B boxes.
 *
 * <p>F3+B switches the card, or with that turned off flips a "toggle state" while the card is on. A key flips the same
 * state, which categories can follow.
 */
public final class HitboxesModule extends FeatureModule implements Features.Synced {
  /**
   * The category indices, in menu order.
   */
  static final int DEFAULT = 0;
  static final int OTHER_PLAYERS = 1;
  static final int YOU = 2;
  static final int CREATURES = 3;
  static final int HOSTILE = 4;
  static final int THROWN = 5;
  static final int ARROWS = 6;
  static final int FIREBALLS = 7;
  static final int WITHER_SKULLS = 8;
  static final int HANGING = 9;
  static final int ARMOUR_STANDS = 10;
  static final int DROPPED_ITEMS = 11;
  static final int XP_ORBS = 12;

  private static final String ALL = "All entities";
  private static final String KEY_NAME = "Flip hitboxes";

  public final Setting.Toggle hideWithHud = grouped(ALL, add(new Setting.Toggle("Hide when HUD is hidden", false,
      "No hitboxes while F1 hides the HUD")));
  public final Setting.Toggle shrinkFar = grouped(ALL, add(new Setting.Toggle("Shrink lines far away", false,
      "Lines further than about 4 blocks get thinner with distance, down to 1 pixel; off keeps one width everywhere")));
  public final Setting.Toggle reachMargin = grouped(ALL, add(new Setting.Toggle("Include reach margin", false,
      "Grow boxes to the area attacks really hit")));
  public final Setting.Toggle rememberToggle = grouped(ALL, add(new Setting.Toggle("Remember toggle after restart", true,
      "Keep the toggle state between sessions")));
  public final Setting.Toggle toggled = grouped(ALL, add(new Setting.Toggle("Toggle state", false,
      "Flipped by the hitbox key (and by F3+B while that does not switch the card); drives \"When toggled\"")));
  public final Setting.Toggle debugKeySwitches = grouped(ALL, add(new Setting.Toggle("F3+B switches hitboxes", true,
      "F3+B turns this card on and off. Off: while the card is on, F3+B flips the toggle state instead")));

  final HitboxGroup[] groups = {
      group("Default", true, false),
      group("Other players", false, false),
      group("You", false, false),
      group("Creatures", false, false),
      group("Hostile mobs", false, false),
      group("Thrown items", false, false),
      group("Arrows", false, true),
      group("Fireballs", false, false),
      group("Wither skulls", false, false),
      group("Hanging entities", false, false),
      group("Armour stands", false, false),
      group("Dropped items", false, false),
      group("Experience orbs", false, false),
  };

  private KeyBinding flipKey;
  private boolean keyFailed;
  private boolean sessionStarted;

  public HitboxesModule() {
    super("Hitboxes", false);
    EarlierSettings.keep("Hitboxes", debugKeySwitches, false);
  }

  @Override
  public String category() {
    return "VISUALS";
  }

  public static HitboxesModule active() {
    HitboxesModule module = Features.get(HitboxesModule.class);
    return module != null && module.enabled() ? module : null;
  }

  private HitboxGroup group(String title, boolean base, boolean arrows) {
    HitboxGroup g = new HitboxGroup(title);
    String x = base ? "" : title + " - ";
    if (!base) {
      g.ownVisibility = main(title, new Setting.Toggle(x + "Use own visibility", false,
          "Ignore Default's visibility for this category"));
    }
    g.visibility = main(title, Setting.tip(new Setting.Choice(x + "Visibility", HitboxGroup.ALWAYS, HitboxGroup.VISIBILITY),
        "When boxes of this kind are drawn"));
    if (arrows) {
      g.stuckArrows = main(title, new Setting.Toggle(x + "Arrows stuck in blocks", true, "Also draw arrows that have landed"));
    }
    if (!base) {
      g.ownLook = main(title, new Setting.Toggle(x + "Use own look", false,
          "Ignore Default's colours and lines for this category"));
    }
    g.pattern = more(title, Setting.tip(new Setting.Choice(x + "Line pattern", HitboxGroup.SOLID, HitboxGroup.PATTERNS),
        "Solid or dashed lines"));
    g.dash = more(title, new Setting.Slider(x + "Dash length", 10F, 1F, 20F, 1F, "Length of dashes and gaps"));
    g.throughModel = more(title, new Setting.Toggle(x + "Show through own model", false,
        "Draw in front of the entity's model; blocks still cover it"));
    g.aimedColours = more(title, new Setting.Toggle(x + "Aimed-at colours", false,
        "Use the aimed-at colours for the entity under the crosshair"));
    g.hitColours = more(title, new Setting.Toggle(x + "Hit-cooldown colours", false,
        "Use the hit-cooldown colours while it flashes after a hit"));
    g.fill = more(title, new Setting.Toggle(x + "Fill faces", false, "Fill the box sides"));
    g.fillColour = more(title, new Setting.Color(x + "Fill colour", 0x3FFFFFFF, "Colour of the box sides"));
    g.fillAimed = more(title, new Setting.Color(x + "Fill colour, aimed at", 0x3FFFFFFF,
        "Side colour while it is under the crosshair"));
    g.fillHit = more(title, new Setting.Color(x + "Fill colour, hit cooldown", 0x3FFF5555,
        "Side colour while it recovers from a hit"));
    g.edges = more(title, new Setting.Toggle(x + "Box edges", true, "Draw the box edges"));
    g.edgeColour = more(title, new Setting.Color(x + "Edge colour", 0xFFFFFFFF, "Colour of the box edges"));
    g.edgeAimed = more(title, new Setting.Color(x + "Edge colour, aimed at", 0xFF00FF00,
        "Edge colour while it is under the crosshair"));
    g.edgeHit = more(title, new Setting.Color(x + "Edge colour, hit cooldown", 0xFFFF0000,
        "Edge colour while it recovers from a hit"));
    g.edgeWidth = more(title, new Setting.Slider(x + "Edge width", 1F, .5F, 3F, .25F, "1 is about vanilla's line width"));
    g.eye = (base ? main(title, new Setting.Toggle(x + "Eye line", false, "The red line at eye height")) : more(title, new Setting.Toggle(x + "Eye line", false, "Mark the eye height")));
    g.eyeColour = more(title, new Setting.Color(x + "Eye line colour", 0xFFFF0000, "Colour of the eye-height mark"));
    g.eyeAimed = more(title, new Setting.Color(x + "Eye line colour, aimed at", 0xFFFF0000,
        "Eye line colour while it is under the crosshair"));
    g.eyeHit = more(title, new Setting.Color(x + "Eye line colour, hit cooldown", 0xFFFF5555,
        "Eye line colour while it recovers from a hit"));
    g.eyeWidth = more(title, new Setting.Slider(x + "Eye line width", 1F, .5F, 3F, .25F, "Thickness of the eye-height mark"));
    g.look = (base ? main(title, new Setting.Toggle(x + "Look direction", false, "The blue line showing where it faces")) : more(title, new Setting.Toggle(x + "Look direction", false, "Line showing where it faces")));
    g.lookColour = more(title, new Setting.Color(x + "Look line colour", 0xFF0000FF, "Colour of the facing line"));
    g.lookAimed = more(title, new Setting.Color(x + "Look line colour, aimed at", 0xFF0000FF,
        "Facing line colour while it is under the crosshair"));
    g.lookHit = more(title, new Setting.Color(x + "Look line colour, hit cooldown", 0xFFFF5555,
        "Facing line colour while it recovers from a hit"));
    g.lookWidth = more(title, new Setting.Slider(x + "Look line width", 1F, .5F, 3F, .25F, "Thickness of the facing line"));
    return g;
  }

  private <S extends Setting<?>> S main(String group, S setting) {
    return grouped(group, add(setting));
  }

  private <S extends Setting<?>> S more(String group, S setting) {
    return grouped(group, adv(setting));
  }

  /**
   * Returns the group whose visibility a category follows.
   */
  HitboxGroup visibilityOf(int category) {
    HitboxGroup g = groups[category];
    return g.ownVisibility != null && g.ownVisibility.get() ? g : groups[DEFAULT];
  }

  /**
   * Returns the group whose colors and lines a category follows.
   */
  HitboxGroup lookOf(int category) {
    HitboxGroup g = groups[category];
    return g.ownLook != null && g.ownLook.get() ? g : groups[DEFAULT];
  }

  /**
   * Whether any category could draw something right now.
   */
  boolean anythingToDraw() {
    for (int i = 0; i < groups.length; i++) {
      String mode = visibilityOf(i).visibility.get();
      if (HitboxGroup.NEVER.equals(mode)) continue;
      if (HitboxGroup.WHEN_TOGGLED.equals(mode) && !toggled.get()) continue;
      if (lookOf(i).anyPart()) return true;
    }
    return false;
  }

  /**
   * Returns the category of an entity, where the first matching rule wins.
   */
  static int categoryOf(Entity entity, EntityPlayer you) {
    if (entity == you) return YOU;
    if (entity instanceof IMob) return HOSTILE;
    if (entity instanceof EntityArrow) return ARROWS;
    if (entity instanceof EntityLargeFireball || entity instanceof EntitySmallFireball) return FIREBALLS;
    if (entity instanceof EntityWitherSkull) return WITHER_SKULLS;
    if (entity instanceof EntityPlayer) return OTHER_PLAYERS;
    if (entity instanceof EntityLiving) return CREATURES;
    if (entity instanceof IProjectile || entity instanceof EntityThrowable || entity instanceof EntityFishHook) return THROWN;
    if (entity instanceof EntityHanging) return HANGING;
    if (entity instanceof EntityArmorStand) return ARMOUR_STANDS;
    if (entity instanceof EntityItem) return DROPPED_ITEMS;
    if (entity instanceof EntityXPOrb) return XP_ORBS;
    return DEFAULT;
  }

  void flip() {
    toggled.set(!toggled.get());
  }

  /**
   * Handles F3+B.
   *
   * <p>By default the key switches the card itself, and with that off it flips the toggle state while the card is on.
   *
   * @return Whether the key press was taken from the game.
   */
  public static boolean takeDebugKey() {
    try {
      HitboxesModule module = Features.get(HitboxesModule.class);
      if (module == null || module.serverBlocked() || !module.debugKey()) return false;
      if (Sui.config() != null && Sui.hud() != null) Sui.config().save(Sui.hud());
      return true;
    } catch (Throwable error) {
      Sui.reportOnce("hitbox F3+B", error);
      return false;
    }
  }

  /**
   * Applies F3+B to this card.
   *
   * @return False when the press is not the card's to take.
   */
  public boolean debugKey() {
    if (debugKeySwitches.get()) {
      enabled(!userEnabled());
      return true;
    }
    if (!userEnabled()) return false;
    flip();
    return true;
  }

  /**
   * Whether the game's own debug boxes must stay hidden.
   */
  public static boolean hidesGameBoxes() {
    try {
      return active() != null;
    } catch (Throwable error) {
      return false;
    }
  }

  @Override
  public void sync() {
    ensureKey();
    if (flipKey != null && !enabled()) {
      while (flipKey.isPressed()) {
        // presses made while the module is off are dropped
      }
    }
  }

  @Override
  public void tick() {
    if (!sessionStarted) {
      sessionStarted = true;
      if (!rememberToggle.get()) toggled.set(false);
    }
    ensureKey();
    if (flipKey != null) {
      while (flipKey.isPressed()) flip();
    }
  }

  private void ensureKey() {
    if (flipKey != null || keyFailed || mc.gameSettings == null) return;
    try {
      KeyBinding key = new KeyBinding(KEY_NAME, Keyboard.KEY_NONE, "Sapphire");
      File options = new File(mc.mcDataDir, "options.txt");
      if (options.isFile()) {
        // also finds the key saved under its name before the card was renamed
        Integer code = dev.sui.config.CardRenames.savedKeyCode(
            Files.readAllLines(options.toPath(), StandardCharsets.UTF_8), key.getKeyDescription());
        // a missing or damaged line keeps it unbound
        if (code != null) key.setKeyCode(code);
      }
      KeyBinding[] old = mc.gameSettings.keyBindings;
      KeyBinding[] all = Arrays.copyOf(old, old.length + 1);
      all[old.length] = key;
      mc.gameSettings.keyBindings = all;
      KeyBinding.resetKeyBindingArrayAndHash();
      flipKey = key;
    } catch (Throwable error) {
      keyFailed = true;
      Sui.reportOnce("hitbox key", error);
    }
  }
}
