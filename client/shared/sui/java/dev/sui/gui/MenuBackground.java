package dev.sui.gui;

import dev.sui.Sui;
import dev.sui.config.GlobalOptions;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import net.minecraft.util.ResourceLocation;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;

/**
 * The scenery behind the title screen and Sapphire's menus while no world is loaded.
 *
 * <p>This is either the player's own picture or video ({@link CustomBackground}), the cherry blossoms, the dusk mountains,
 * or Minecraft's panorama, which a resource pack can replace. The title screen's picture button opens the player's own,
 * and the Style tab lists all of them. The choice is saved by name with the client-wide options.
 */
public final class MenuBackground {
  private static final String[] NAMES = {"cherry", "dusk", "minecraft"};
  private static final String[] LABELS = {"Cherry blossoms", "Dusk mountains", "Minecraft"};
  private static final String CUSTOM = "custom", CUSTOM_LABEL = "Your own";
  private static final int MINECRAFT = 2;
  private static final ResourceLocation[][] FACES = new ResourceLocation[NAMES.length][6];

  static {
    for (int i = 0; i < 6; i++) {
      FACES[0][i] = new ResourceLocation("sapphire", "ui/panorama/" + i + ".png");
      FACES[1][i] = new ResourceLocation("sapphire", "ui/panorama-dusk/" + i + ".png");
      FACES[MINECRAFT][i] = new ResourceLocation("minecraft", "textures/gui/title/background/panorama_" + i + ".png");
    }
  }

  private MenuBackground() {}

  /**
   * Returns {@code name} when it is a background, or else the first one.
   */
  public static String known(String name) {
    return CUSTOM.equals(name) || Arrays.asList(NAMES).contains(name) ? name : NAMES[0];
  }

  /**
   * Returns the names players see. Their own background is only included once they have one.
   */
  public static String[] labels() {
    List<String> labels = new ArrayList<>(Arrays.asList(LABELS));
    if (CustomBackground.stored()) labels.add(CUSTOM_LABEL);
    return labels.toArray(new String[0]);
  }

  private static int index() {
    if (CUSTOM.equals(GlobalOptions.menuBackground)) return CustomBackground.stored() ? NAMES.length : 0;
    return Math.max(0, Arrays.asList(NAMES).indexOf(GlobalOptions.menuBackground));
  }

  public static String label() { return labels()[index()]; }

  /**
   * Returns what to draw, which is a {@link MenuMedia} or the six pictures of a panorama. The same object is returned
   * as long as nothing changed.
   */
  static Object scene() {
    int index = index();
    if (index < NAMES.length) return FACES[index];
    MenuMedia media = CustomBackground.media();
    return media == null ? FACES[0] : media;
  }

  /**
   * Whether the pictures still have to be smoothed and clamped where they are drawn. Minecraft's come without
   * Sapphire's texture settings.
   */
  static boolean needsFilter(ResourceLocation[] faces) { return faces == FACES[MINECRAFT]; }

  /**
   * Sets smooth, clamped sampling for the bound texture.
   */
  static void smooth() {
    GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
    GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
    GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
    GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
  }

  /**
   * Switches to the next background and saves it.
   */
  public static void step() {
    String[] labels = labels();
    chooseLabel(labels[(index() + 1) % labels.length]);
    save();
  }

  /**
   * Selects a background by the name players see (the row of the Style tab). The caller is responsible for saving.
   */
  public static void chooseLabel(String label) {
    int index = Arrays.asList(LABELS).indexOf(label);
    if (index >= 0) GlobalOptions.menuBackground = NAMES[index];
    else if (CUSTOM_LABEL.equals(label)) GlobalOptions.menuBackground = CUSTOM;
  }

  /**
   * Selects the player's own background, which was just stored, and saves it.
   */
  static void chooseCustom() {
    GlobalOptions.menuBackground = CUSTOM;
    save();
  }

  /**
   * Goes back to the background everyone starts with. The player's own stays in the list.
   */
  static void reset() {
    GlobalOptions.menuBackground = NAMES[0];
    save();
  }

  static void save() {
    if (Sui.config() != null && Sui.hud() != null) Sui.config().save(Sui.hud());
  }
}
