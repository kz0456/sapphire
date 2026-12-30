package dev.sui.hud.module;

import dev.sapphire.text.T;
import dev.sui.hud.AbstractHudModule;
import dev.sui.hud.Anchor;
import dev.sui.hud.Setting;
import net.minecraft.util.BlockPos;
import net.minecraft.util.MathHelper;
import net.minecraft.world.biome.BiomeGenBase;

/**
 * Shows the player's position.
 *
 * <p>Vertical stacks X, Y and Z, the rendered chunk count and the biome, with the compass facing on the Y row and a + or -
 * on the X and Z rows for how that number changes when walking forward. Horizontal is a single line, in brackets
 * without a box. On a server that hides positions only the chunk count stays.
 */
public final class CoordinatesModule extends AbstractHudModule {
  private static final String[] COMPASS = {"N", "NE", "E", "SE", "S", "SW", "W", "NW"};

  /**
   * The left margin, the first row, the room for the compass and the column it is centered in.
   */
  private static final int LEFT = 5, FIRST = 5, COMPASS_ROOM = 20, COMPASS_COLUMN = 12;

  /**
   * The names that later game versions gave the biomes, by id.
   */
  private static final String[] BIOME_NAMES = new String[168];
  private static final int[] BIOME_COLORS = new int[168];

  static {
    biomes(0xFF005FEF, 0, "Ocean", 7, "River", 24, "Deep Ocean");
    biomes(0xFF5F9F35, 1, "Plains");
    biomes(0xFFE8DCB1, 2, "Desert", 16, "Beach", 17, "Desert Hills", 130, "Desert Lakes");
    biomes(0xFF4E8C25, 3, "Mountains", 4, "Forest", 18, "Wooded Hills", 34, "Wooded Mountains", 131, "Gravelly Mountains");
    biomes(0xFF4E6B4D, 5, "Taiga", 19, "Taiga Hills", 32, "Giant Tree Taiga", 33, "Giant Tree Taiga Hills", 133, "Taiga Mountains",
        160, "Giant Spruce Taiga", 161, "Giant Spruce Taiga Hills");
    biomes(0xFF446124, 6, "Swamp", 134, "Swamp Hills");
    biomes(0xFF8A0F0F, 8, "Nether Wastes");
    biomes(0xFF6E00A5, 9, "The End");
    biomes(0xFF9FBEF3, 10, "Frozen Ocean", 11, "Frozen River", 12, "Snowy Tundra", 13, "Snowy Mountains", 26, "Snowy Beach", 30, "Snowy Taiga",
        31, "Snowy Taiga Hills", 140, "Ice Spikes", 158, "Snowy Taiga Mountains");
    biomes(0xFF757084, 14, "Mushroom Fields", 15, "Mushroom Field Shore");
    biomes(0xFF8F8F8F, 20, "Mountain Edge", 25, "Stone Shore", 162, "Modified Gravelly Mountains");
    biomes(0xFF1C6F06, 21, "Jungle", 22, "Jungle Hills", 23, "Jungle Edge", 149, "Modified Jungle", 151, "Modified Jungle Edge");
    biomes(0xFFCECECE, 27, "Birch Forest", 28, "Birch Forest Hills", 155, "Tall Birch Forest", 156, "Tall Birch Hills");
    biomes(0xFF376921, 29, "Dark Forest", 157, "Dark Forest Hills");
    biomes(0xFF827C3A, 35, "Savanna", 36, "Savanna Plateau", 163, "Shattered Savanna", 164, "Shattered Savanna Plateau");
    biomes(0xFFB35C25, 37, "Badlands", 38, "Wooded Badlands Plateau", 39, "Badlands Plateau", 165, "Eroded Badlands",
        166, "Modified Wooded Badlands Plateau", 167, "Modified Badlands Plateau");
    biomes(0xFFFFD800, 129, "Sunflower Plains");
    biomes(0xFFFF7FED, 132, "Flower Forest");
  }

  private static void biomes(int color, Object... idsAndNames) {
    for (int i = 0; i < idsAndNames.length; i += 2) {
      int id = (Integer) idsAndNames[i];
      BIOME_NAMES[id] = (String) idsAndNames[i + 1];
      BIOME_COLORS[id] = color;
    }
  }

  private final Setting.Choice layout = grouped("Display", add(Setting.tip(new Setting.Choice("Layout", "Horizontal", "Horizontal", "Vertical"), "One line, or stacked lines with the compass beside them")));
  private final Setting.Toggle facing = grouped("Display", add(new Setting.Toggle("Show facing", true, "The compass letter for the way you face")));
  private final Setting.Toggle trend = grouped("Display", add(new Setting.Toggle("Show +/- trend", true, "A + or - by X and Z: does that number go up or down if you walk the way you are facing")));
  private final Setting.Toggle chunks = grouped("Display", add(new Setting.Toggle("Show chunk count", true, "C: chunk sections drawn out of those loaded")));
  private final Setting.Toggle biome = grouped("Display", add(new Setting.Toggle("Show biome", true, "The biome you stand in (vertical layout)")));
  private final Setting.Toggle biomeColor = grouped("Display", adv(new Setting.Toggle("Biome color", true, "Colour the biome name by the kind of biome")));

  private int x, y, z, compass;
  private boolean located;

  /**
   * The chunk count as "drawn/loaded", or null when the game does not report one.
   */
  private String chunkText;
  private String biomeName = "Plains";
  private int biomeTint = BIOME_COLORS[1];
  private int biomeX = Integer.MIN_VALUE, biomeZ;

  /**
   * The texts of the rows, measured once per change.
   */
  private String xText = "", yText = "", zText = "", cText, biomeLabel, line = "";
  private float right;

  /**
   * Whether the position is shown, which is false while the server hides it.
   */
  private boolean positionShown = true;
  private boolean forEditor;
  private int ticks, editorTick = -100;

  public CoordinatesModule() { super("Coordinates", false, Anchor.TOP_LEFT, 5, 27, 90, 11); }

  /**
   * The rows have their own padding: 5 from the left and the top, and 2 from the bottom.
   */
  @Override protected boolean padded() { return false; }

  private boolean vertical() { return "Vertical".equals(layout.get()); }

  /**
   * Builds the list without waiting for the next tick, as the replay may be paused.
   */
  @Override protected void replayJumped() { tick(); }

  @Override public void tick() {
    ticks++;
    if (mc.thePlayer != null) {
      located = true;
      x = MathHelper.floor_double(mc.thePlayer.posX);
      y = MathHelper.floor_double(mc.thePlayer.getEntityBoundingBox().minY);
      z = MathHelper.floor_double(mc.thePlayer.posZ);
      double deg = (MathHelper.wrapAngleTo180_double(mc.thePlayer.rotationYaw) + 180 + 22.5) % 360;
      compass = (int) (deg / 45) % 8;
      chunkText = chunks.get() ? chunkCount() : null;
      if (biome.get() && (x != biomeX || z != biomeZ)) readBiome();
    }
    // the editor keeps its example numbers while it is open, so the box does not flip between two sizes
    build(ticks - editorTick <= 2);
  }

  /**
   * Returns the two numbers of "C: 92/4269 ..." from the game's debug text, or null when it reads differently.
   */
  private String chunkCount() {
    try {
      String debug = mc.renderGlobal == null ? null : mc.renderGlobal.getDebugInfoRenders();
      if (debug == null || !debug.startsWith("C: ")) return null;
      int end = 3;
      while (end < debug.length() && (Character.isDigit(debug.charAt(end)) || debug.charAt(end) == '/')) end++;
      String count = debug.substring(3, end);
      return count.indexOf('/') > 0 && count.indexOf('/') < count.length() - 1 ? count : null;
    } catch (RuntimeException unavailable) {
      return null;
    }
  }

  private void readBiome() {
    try {
      BlockPos pos = new BlockPos(x, y, z);
      if (mc.theWorld == null || !mc.theWorld.isBlockLoaded(pos)) return;
      BiomeGenBase here = mc.theWorld.getBiomeGenForCoords(pos);
      if (here == null) return;
      biomeX = x;
      biomeZ = z;
      int id = here.biomeID;
      boolean known = id >= 0 && id < BIOME_NAMES.length && BIOME_NAMES[id] != null;
      biomeName = known ? BIOME_NAMES[id] : here.biomeName;
      biomeTint = known ? BIOME_COLORS[id] : 0xFFFFFFFF;
    } catch (RuntimeException unavailable) {
      // keep the last biome
    }
  }

  /**
   * Builds the texts and sizes the box.
   *
   * <p>The editor shows fixed example numbers.
   */
  private void build(boolean editor) {
    forEditor = editor;
    positionShown = editor || !reducedDebug();
    boolean sample = editor || !located;
    int px = sample ? 500 : x, py = sample ? 62 : y, pz = sample ? 250 : z;
    String count = !chunks.get() ? null : sample ? "92/4269" : chunkText;
    String dir = COMPASS[sample ? 0 : compass];
    boolean east = dir.contains("E"), west = dir.contains("W"), north = dir.contains("N"), south = dir.contains("S");
    if (!vertical()) {
      StringBuilder text = new StringBuilder();
      if (positionShown) {
        text.append("X: ").append(px);
        if (trend.get() && (east || west)) text.append(west ? " (-)" : " (+)");
        text.append(", Y: ").append(py).append(", Z: ").append(pz);
        if (trend.get() && (north || south)) text.append(north ? " (-)" : " (+)");
      }
      if (count != null) text.append(text.length() == 0 ? "C: " : ", C: ").append(count);
      line = text.toString();
      if (line.isEmpty()) { size(0, 0); return; }
      // without a box the numbers go in brackets
      if (!background.get()) text.insert(0, '(').append(')');
      if (facing.get() && positionShown) text.append(' ').append(T.in("compass", dir));
      line = text.toString();
      size(LEFT + textWidth(line) + 5, background.get() ? lineHeight() + 4 : lineHeight());
      return;
    }
    xText = "X: " + px;
    yText = "Y: " + py;
    zText = "Z: " + pz;
    cText = count == null ? null : "C: " + count;
    biomeLabel = biome.get() && positionShown ? T.t("Biome:") + " " : null;
    int rows = (positionShown ? 3 : 0) + (cText == null ? 0 : 1) + (biomeLabel == null ? 0 : 1);
    if (rows == 0) { size(0, 0); return; }
    right = positionShown ? LEFT + Math.max(textWidth(xText), Math.max(textWidth(yText), textWidth(zText))) : 0;
    if (cText != null) right = Math.max(right, LEFT + textWidth(cText));
    if (biomeLabel != null) right = Math.max(right, LEFT + textWidth(biomeLabel) + textWidth(T.t(biomeName)));
    if (positionShown && (facing.get() || trend.get())) right += COMPASS_ROOM;
    size(right + 5, FIRST + rows * rowStep() + (background.get() ? 2 : 8));
  }

  /**
   * Whether the server hides positions from the debug screen, in which case they are not shown here either.
   */
  private boolean reducedDebug() {
    return mc.thePlayer != null && mc.thePlayer.hasReducedDebug() || mc.gameSettings != null && mc.gameSettings.reducedDebugInfo;
  }

  /**
   * Returns the distance between the tops of two rows.
   */
  private int rowStep() { return lineHeight() + 2; }

  /**
   * Returns the width.
   *
   * <p>A module that is off is not ticked, so its box is measured when the editor or the menu asks for it.
   */
  @Override public float width() {
    if (!enabled()) build(true);
    return super.width();
  }

  @Override public float height() {
    if (!enabled()) build(true);
    return super.height();
  }

  @Override protected void draw(float partialTicks, boolean editor) {
    if (editor) editorTick = ticks;
    if (editor != forEditor) build(editor);
    int color = textColor.get();
    if (!vertical()) {
      if (!line.isEmpty()) text(line, LEFT, background.get() ? 3 : 0, color);
      return;
    }
    int step = rowStep();
    float rowY = FIRST, xRow = rowY, yRow = rowY + step, zRow = rowY + 2 * step;
    if (positionShown) {
      text(xText, LEFT, xRow, color);
      text(yText, LEFT, yRow, color);
      text(zText, LEFT, zRow, color);
      rowY += 3 * step;
    }
    if (cText != null) {
      text(cText, LEFT, rowY, color);
      rowY += step;
    }
    if (biomeLabel != null) {
      text(biomeLabel, LEFT, rowY, color);
      text(T.t(biomeName), LEFT + textWidth(biomeLabel), rowY, biomeColor.get() ? biomeTint : color);
    }
    if (!positionShown) return;
    String dir = COMPASS[editor || !located ? 0 : compass];
    // the compass is centered in a column 12 wide that starts 9 before the right end of the rows
    if (facing.get()) {
      String shown = T.in("compass", dir);
      text(shown, right - COMPASS_COLUMN + 3 + (COMPASS_COLUMN - textWidth(shown)) / 2f, yRow, color);
    }
    if (!trend.get()) return;
    float signX = right - textWidth("-");
    if (dir.contains("W") || dir.contains("E")) text(dir.contains("W") ? "-" : "+", signX, xRow, color);
    if (dir.contains("N") || dir.contains("S")) text(dir.contains("N") ? "-" : "+", signX, zRow, color);
  }
}
