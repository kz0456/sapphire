package dev.sui.feature.tablist;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.sugar.ref.LocalIntRef;
import dev.sui.feature.EarlierSettings;
import dev.sui.feature.FeatureModule;
import dev.sui.hud.Setting;
import dev.sui.social.RankIcon;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.network.NetworkPlayerInfo;
import net.minecraft.client.renderer.GlStateManager;

/**
 * Changes the tab list: ping as a number, a highlight on the player's own row, a tint by ping, and switches for the
 * backgrounds.
 *
 * <p>The list draws its rows in the order it measured the names, so these are noted while it measures (see
 * {@link #record}) and the nth row box belongs to the nth noted player. Everything runs on the render thread.
 */
public final class TabListModule extends FeatureModule {
  /**
   * Vanilla's colors for the dark background (and the header and footer) and each row's light box.
   */
  public static final int VANILLA_BACKGROUND = 0x80000000, VANILLA_ROW = 0x20FFFFFF;
  private static final int MAX_ROWS = 80;
  private static final int GOOD = 0xFF55FF55, OK = 0xFFFFFF55, BAD = 0xFFFF5555, SEVERE = 0xFFAA0000, UNKNOWN = 0xFFAAAAAA;

  /**
   * The alpha of a row's tint by ping.
   */
  private static final int ROW_TINT = 0x20000000;
  private static volatile TabListModule instance;

  public final Setting.Toggle pingNumber = grouped("Ping", add(new Setting.Toggle(
      "Ping as number", false, "Show each player's ping in ms instead of the signal bars")));
  public final Setting.Color pingColor = grouped("Ping", add(new Setting.Color(
      "Ping number color", 0xFFFFFF55, "Colour of the ping number")));
  public final Setting.Toggle pingShadow = grouped("Ping", add(new Setting.Toggle(
      "Ping number shadow", false, "A dark shadow behind the ping number")));
  public final Setting.Toggle pingByValue = grouped("Ping", add(new Setting.Toggle(
      "Color ping by value", false, "Green, yellow, red or dark red by how high the ping is, instead of one colour")));
  public final Setting.Slider goodPing = grouped("Ping", add(new Setting.Slider(
      "Good ping", 65, 10, 300, 5, "Ping below this is green")));
  public final Setting.Slider badPing = grouped("Ping", add(new Setting.Slider(
      "Bad ping", 120, 50, 1000, 5, "Ping from this up is red; between good and bad it is yellow")));
  public final Setting.Slider severePing = grouped("Ping", add(new Setting.Slider(
      "Severe ping", 250, 100, 2000, 10, "Ping from this up is dark red")));
  public final Setting.Toggle hideHighPing = grouped("Ping", add(new Setting.Toggle(
      "Hide ping over 500 ms", true, "No bars or number for a ping above 500 ms")));
  public final Setting.Toggle hideMissingPing = grouped("Ping", add(new Setting.Toggle(
      "Hide missing ping", true, "No bars or number where the server reports no ping (zero or less)")));
  public final Setting.Toggle widenForNumbers = grouped("Ping", add(new Setting.Toggle(
      "Room for ping numbers", false, "Widen every column so a ping number never runs into a name")));
  public final Setting.Toggle tintRows = grouped("Rows", add(new Setting.Toggle(
      "Tint rows by ping", false, "Colour each row lightly green, yellow, red or dark red by its ping")));
  public final Setting.Toggle highlightMe = grouped("Rows", add(new Setting.Toggle(
      "Highlight my row", false, "Mark your own row in the list")));
  public final Setting.Color highlightColor = grouped("Rows", add(new Setting.Color(
      "Highlight color", 0x708942DA, "Colour of your own row")));
  public final Setting.Toggle background = grouped("Look", add(new Setting.Toggle(
      "List background", true, "The dark box around the whole list")));
  public final Setting.Toggle borders = grouped("Look", add(new Setting.Toggle(
      "Row borders", true, "The light box behind each row that draws the grid")));

  private static final NetworkPlayerInfo[] rows = new NetworkPlayerInfo[MAX_ROWS];
  private static final int[] badgeColors = new int[MAX_ROWS];
  private static final float[] badgeX = new float[MAX_ROWS], badgeY = new float[MAX_ROWS];
  private static final int[] queuedColors = new int[MAX_ROWS];
  private static int queued;
  private static final int[] widths = new int[MAX_ROWS];
  private static final int MARK_SPACE = 9;
  private static boolean hasMarks;
  private static int nameRoom;
  private static int recorded, row = -1;
  private static final String[] PING_TEXT = new String[1000];

  public TabListModule() {
    super("Tab List", false);
    instance = this;
    // before these settings existed, numbers were colored by value with a shadow and no ping was ever left blank
    EarlierSettings.keep("Tab List", pingByValue, true);
    EarlierSettings.keep("Tab List", pingShadow, true);
    EarlierSettings.keep("Tab List", severePing, severePing.max());
    EarlierSettings.keep("Tab List", hideHighPing, false);
    EarlierSettings.keep("Tab List", hideMissingPing, false);
    EarlierSettings.keep("Tab List", widenForNumbers, true);
  }

  @Override public String category() { return "VISUALS"; }

  private static TabListModule active() {
    TabListModule m = instance;
    return m != null && m.enabled() ? m : null;
  }

  /**
   * Forgets the rows of the last frame.
   *
   * <p>Invoked before the list is drawn.
   */
  public static void begin() {
    recorded = 0;
    queued = 0;
    row = -1;
    hasMarks = false;
    nameRoom = Integer.MAX_VALUE;
  }

  /**
   * Notes a player.
   *
   * <p>The list measures the names in the order it will draw the rows.
   */
  public static void record(NetworkPlayerInfo info) {
    if (recorded < MAX_ROWS) {
      UUID id = info.getGameProfile() == null ? null : info.getGameProfile().getId();
      rows[recorded] = info;
      badgeColors[recorded] = id == null ? -1 : RankIcon.tabColor(id);
      hasMarks |= badgeColors[recorded] >= 0;
    }
    recorded++;
  }

  public static int nameWidth(int width) {
    if (recorded <= 0 || recorded > MAX_ROWS) return width;
    widths[recorded - 1] = width;
    return width + (badgeColors[recorded - 1] >= 0 ? MARK_SPACE : 0);
  }

  /**
   * Fits the columns into a narrow grid.
   *
   * <p>This may need vanilla's compact heart display, while numeric scores are kept when possible.
   */
  public static void fitColumns(int overflow, LocalIntRef name, LocalIntRef score) {
    if (!hasMarks || overflow <= 0) return;
    int available = name.get() + score.get() - overflow;
    int minName = Math.min(name.get(), Math.max(MARK_SPACE + 6, available / 2));
    if (score.get() > available - minName) score.set(Math.max(0, available - minName));
    nameRoom = Math.max(0, available - score.get());
    name.set(nameRoom);
  }

  public static int drawName(FontRenderer font, String text, float x, float y, int color, Operation<Integer> original) {
    if (!hasMarks || row < 0 || row >= MAX_ROWS) return original.call(font, text, x, y, color);
    int room = nameRoom;
    if (badgeColors[row] >= 0 && room > MARK_SPACE) {
      // the spectator fade belongs to the name, and the logo keeps its own opaque tint
      badgeX[queued] = x;
      badgeY[queued] = y;
      queuedColors[queued++] = badgeColors[row];
      x += MARK_SPACE;
      room -= MARK_SPACE;
    }
    return drawToFit(font, text, x, y, color, original, widths[row], room);
  }

  /**
   * Draws the badges after the backgrounds of the rows.
   */
  public static void flushBadges() {
    if (queued == 0) return;
    int count = queued;
    queued = 0;
    RankIcon.drawTab(badgeX, badgeY, queuedColors, count);
  }

  public static int drawScore(FontRenderer font, String text, float x, float y, int color,
      Operation<Integer> original, int left, int right) {
    if (!hasMarks || x >= left) return original.call(font, text, x, y, color);
    return drawToFit(font, text, left, y, color, original, font.getStringWidth(text), right - left);
  }

  private static int drawToFit(FontRenderer font, String text, float x, float y, int color,
      Operation<Integer> original, int width, int room) {
    if (width <= room) return original.call(font, text, x, y, color);
    if (room <= 0) return (int) x;
    GlStateManager.pushMatrix();
    try {
      GlStateManager.translate(x, y, 0f);
      GlStateManager.scale((float) room / width, 1f, 1f);
      return original.call(font, text, 0f, 0f, color);
    } finally {
      GlStateManager.popMatrix();
    }
  }

  /**
   * Returns the width of the ping column: the bars' own, or room for a whole number.
   */
  public static int pingColumn(int vanilla) {
    TabListModule m = active();
    if (m == null || !m.pingNumber.get()) return vanilla;
    int room = m.widenForNumbers.get() ? vanilla + 12 : vanilla;
    if (hasMarks) {
      FontRenderer font = Minecraft.getMinecraft().fontRendererObj;
      for (int i = 0; i < Math.min(recorded, MAX_ROWS); i++) {
        int ms = rows[i].getResponseTime();
        if (ms <= 0 && m.hideMissingPing.get() || ms > 500 && m.hideHighPing.get()) continue;
        room = Math.max(room, font.getStringWidth(ms < 0 ? "?" : pingText(ms)) + (m.widenForNumbers.get() ? 3 : 4));
      }
    }
    return room;
  }

  /**
   * Returns the color of one of the list's boxes, or 0 to draw nothing.
   */
  public static int box(int color) {
    if (color == VANILLA_ROW) row++;
    TabListModule m = active();
    if (m == null) return color;
    if (color == VANILLA_BACKGROUND) return m.background.get() ? color : 0;
    if (color != VANILLA_ROW) return color;
    NetworkPlayerInfo info = row < recorded && row < MAX_ROWS ? rows[row] : null;
    if (info != null) {
      if (m.highlightMe.get() && isMe(m, info)) return m.highlightColor.get();
      if (m.tintRows.get()) return (m.colorFor(info.getResponseTime()) & 0xFFFFFF) | ROW_TINT;
    }
    return m.borders.get() ? color : 0;
  }

  /**
   * Invoked before the ping bars of the current row are drawn, 10 wide.
   *
   * <p>With numbers on, the number is drawn there instead. A ping the server never reported and one above 500 ms are left
   * blank while their switches say so.
   *
   * @return The width of the bars, or 0 to draw nothing.
   */
  public static int ping(int x, int y, int width) {
    TabListModule m = active();
    if (m == null || row < 0 || row >= recorded || row >= MAX_ROWS || rows[row] == null) return width;
    int ms = rows[row].getResponseTime();
    if (ms <= 0 && m.hideMissingPing.get() || ms > 500 && m.hideHighPing.get()) return 0;
    if (!m.pingNumber.get()) return width;
    String text = ms < 0 ? "?" : pingText(ms);
    net.minecraft.client.gui.FontRenderer font = Minecraft.getMinecraft().fontRendererObj;
    // the number ends one pixel before the end of the bars, or with them in a widened column
    font.drawString(text, x + (m.widenForNumbers.get() ? 10 : 9) - font.getStringWidth(text), y, ms < 0 ? UNKNOWN : m.pingByValue.get() ? m.colorFor(ms) : m.pingColor.get(),
        m.pingShadow.get());
    return 0;
  }

  /**
   * Returns the color of a ping by its value, or the plain number color when the server never reported one.
   */
  private int colorFor(int ms) {
    if (ms < 0) return pingColor.get();
    if (ms < goodPing.get()) return GOOD;
    if (ms < badPing.get()) return OK;
    return ms < severePing.get() ? BAD : SEVERE;
  }

  private static boolean isMe(TabListModule m, NetworkPlayerInfo info) {
    if (m.mc.thePlayer == null || info.getGameProfile() == null) return false;
    UUID id = info.getGameProfile().getId();
    return id != null && id.equals(m.mc.thePlayer.getUniqueID());
  }

  private static String pingText(int ms) {
    if (ms >= PING_TEXT.length) return ms > 9999 ? "9999" : Integer.toString(ms);
    String text = PING_TEXT[ms];
    if (text == null) PING_TEXT[ms] = text = Integer.toString(ms);
    return text;
  }
}
