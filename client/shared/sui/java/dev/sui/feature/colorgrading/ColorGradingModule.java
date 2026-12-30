package dev.sui.feature.colorgrading;

import dev.sui.feature.FeatureModule;
import dev.sui.feature.Features;
import dev.sui.hud.Setting;

/**
 * Adjusts the colors of the game like the sliders of a graphics card's control panel.
 *
 * <p>The Vulkan renderer applies them to the finished picture ({@code FinalPicture}) and cannot see Sapphire's settings,
 * so it reads them from a system property. The card's page shows them on a sample picture
 * ({@link dev.sui.gui.ColorPreview}).
 */
public final class ColorGradingModule extends FeatureModule implements Features.Synced {
  /**
   * The ready-made looks, as a name followed by saturation, brightness, contrast, gamma, hue and temperature.
   */
  public static final Object[][] LOOKS = {
      {"Default", 100, 100, 100, 100, 0, 0}, {"Vivid", 145, 100, 108, 106, 0, 0}, {"Bright", 110, 104, 100, 145, 0, 0},
      {"Soft", 82, 104, 88, 110, 0, 6}, {"Warm", 112, 100, 102, 104, 0, 50}, {"Cold", 106, 100, 104, 104, 0, -50},
      {"Retro", 62, 100, 92, 118, 0, 40}, {"Mono", 0, 102, 118, 110, 0, 0}};

  private final Setting.Slider saturation = add(new Setting.Slider("Saturation (%)", 100, 0, 200, 1,
      "How strong colors are. 0 is black and white"));
  private final Setting.Slider brightness = add(new Setting.Slider("Brightness (%)", 100, 50, 150, 1,
      "Makes the whole picture lighter or darker"));
  private final Setting.Slider contrast = add(new Setting.Slider("Contrast (%)", 100, 50, 150, 1,
      "The difference between dark and light"));
  private final Setting.Slider gamma = add(new Setting.Slider("Gamma (%)", 100, 50, 200, 1,
      "Higher lifts dark areas and leaves black and white alone"));
  private final Setting.Slider hue = add(new Setting.Slider("Hue (degrees)", 0, -180, 180, 5,
      "Shifts every color around the color wheel"));
  private final Setting.Slider temperature = add(new Setting.Slider("Temperature", 0, -100, 100, 2,
      "Below 0 is colder and bluer, above 0 is warmer"));
  public final Setting.Toggle nametags = add(new Setting.Toggle("Keep nametag colors", false,
      "Names above players, their box and the Sapphire logo stay as they are"));
  public final Setting.Toggle hurt = add(new Setting.Toggle("Keep hurt color", false,
      "The flash on a player or mob you hit stays as it is"));
  private final Setting.Slider[] sliders = {saturation, brightness, contrast, gamma, hue, temperature};

  private String applied = "";

  public ColorGradingModule() {
    super("Color Grading", false);
  }

  @Override public String searchWords() { return "screen colors saturation vibrance brightness contrast gamma hue temperature nvidia filter nametag logo hit color"; }

  /**
   * Returns the values of the sliders in the order of {@link #LOOKS}.
   */
  public int[] values() {
    int[] out = new int[sliders.length];
    for (int i = 0; i < out.length; i++) out[i] = Math.round(sliders[i].get());
    return out;
  }

  public static int[] look(int index) {
    int[] out = new int[LOOKS[index].length - 1];
    for (int i = 0; i < out.length; i++) out[i] = (Integer) LOOKS[index][i + 1];
    return out;
  }

  /**
   * Applies a look. This also enables the module, as nothing would change otherwise.
   */
  public void choose(int index) {
    int[] look = look(index);
    for (int i = 0; i < sliders.length; i++) sliders[i].set((float) look[i]);
    enabled(true);
  }

  /**
   * Returns the colors a slider's track runs through from left to right, or null for another mod's slider.
   */
  public static int[] track(Setting<?> setting) {
    ColorGradingModule m = Features.get(ColorGradingModule.class);
    if (m == null) return null;
    if (setting == m.saturation) return new int[] {0xFF7D7D7D, 0xFF7C6FA8, 0xFF7A3DFF};
    if (setting == m.brightness) return new int[] {0xFF1C2028, 0xFFFFFFFF};
    if (setting == m.contrast) return new int[] {0xFF6E7480, 0xFF6E7480, 0xFFFFFFFF};
    if (setting == m.gamma) return new int[] {0xFF1C2028, 0xFF8792A6, 0xFFD5DCE8};
    if (setting == m.hue) return new int[] {0xFF22D3D3, 0xFF3B62FF, 0xFFE23BE2, 0xFFFF4444, 0xFFE8D834, 0xFF35D04A, 0xFF22D3D3};
    if (setting == m.temperature) return new int[] {0xFF4F9BFF, 0xFFE6E9EF, 0xFFFF9A3D};
    return null;
  }

  /**
   * Called every tick, even while the card is off.
   *
   * <p>A clip is graded by the editor and its export, not by the window around it.
   */
  @Override public void sync() {
    String colors = "";
    if (enabled() && !dev.sapphire.replay.ReplayState.active) {
      StringBuilder out = new StringBuilder();
      for (int value : values()) out.append(value).append(',');
      out.append((nametags.get() ? 1 : 0) + (hurt.get() ? 2 : 0));
      colors = out.toString();
    }
    if (colors.equals(applied)) return;
    applied = colors;
    System.setProperty("sapphire.colors", colors);
  }

  private static java.lang.invoke.MethodHandle panel;
  private static boolean looked;

  /**
   * Invoked before and after Sapphire's menu panel is drawn, as it keeps its colors (see
   * {@code FinalPicture.menuPanel} in the renderer).
   */
  public static void menuPanel(boolean begin) {
    try {
      if (!looked) {
        looked = true;
        panel = java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("yt.ren.astatine.render.FinalPicture"),
            "menuPanel", java.lang.invoke.MethodType.methodType(void.class, boolean.class));
      }
      if (panel != null) panel.invokeExact(begin);
    } catch (Throwable error) {
      panel = null;
      dev.sui.Sui.reportOnce("menu colors", error);
    }
  }

  /**
   * Returns three weights and an offset for each of red, green and blue.
   *
   * <p>This matches {@code adjust()} in program.frag without its gamma.
   */
  public static float[] matrix(int[] v) {
    float saturation = v[0] / 100f, gain = v[1] / 100f * (v[2] / 100f), lift = (0.5f - 0.5f * v[2] / 100f) * (v[1] / 100f);
    double angle = Math.toRadians(v[4]);
    float cos = (float) Math.cos(angle), part = (1 - cos) / 3, turn = (float) (Math.sin(angle) * 0.57735027);
    float[] luma = {0.2126f, 0.7152f, 0.0722f}, tint = {1 + v[5] * 0.0025f, 1, 1 - v[5] * 0.0025f};
    float[][] spin = {{cos + part, part - turn, part + turn}, {part + turn, cos + part, part - turn}, {part - turn, part + turn, cos + part}};
    float[] m = new float[12];
    for (int column = 0; column < 3; column++) {
      float grey = 0;
      for (int row = 0; row < 3; row++) grey += luma[row] * spin[row][column];
      for (int row = 0; row < 3; row++)
        m[row * 4 + column] = (grey + (spin[row][column] - grey) * saturation) * tint[row] * gain;
    }
    m[3] = m[7] = m[11] = lift;
    return m;
  }

  /**
   * Applies the same adjustment to a picture stored row by row.
   */
  public static void grade(int[] from, int[] to, int[] v) {
    float[] m = matrix(v);
    int[] curve = new int[1024];
    for (int i = 0; i < curve.length; i++) curve[i] = (int) Math.round(255 * Math.pow(i / 1023.0, 100.0 / v[3]));
    float unit = 1023 / 255f, base = m[3] * 1023 + 0.5f;
    for (int i = 0; i < from.length; i++) {
      int p = from[i];
      float r = (p >> 16 & 255) * unit, g = (p >> 8 & 255) * unit, b = (p & 255) * unit;
      to[i] = p & 0xFF000000 | curve[slot(m[0] * r + m[1] * g + m[2] * b + base)] << 16
          | curve[slot(m[4] * r + m[5] * g + m[6] * b + base)] << 8 | curve[slot(m[8] * r + m[9] * g + m[10] * b + base)];
    }
  }

  private static int slot(float value) {
    return value <= 0 ? 0 : value >= 1023 ? 1023 : (int) value;
  }
}
