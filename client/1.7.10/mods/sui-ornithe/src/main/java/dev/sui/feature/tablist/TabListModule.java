package dev.sui.feature.tablist;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.sui.feature.EarlierSettings;
import dev.sui.feature.FeatureModule;
import dev.sui.hud.Setting;
import dev.sui.social.RankIcon;
import dev.sapphire.compat.GlStateManager;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.GuiPlayerInfo;
import net.minecraft.scoreboard.ScoreObjective;

/**
 * Changes the tab list: ping as a number, a highlight on the player's own row, a tint by ping, and switches for the
 * backgrounds.
 *
 * <p>1.7.10 draws the list inside the in-game overlay with one row per entry of the connection's player list, so the nth
 * row box after the background belongs to the nth entry.
 */
public final class TabListModule extends FeatureModule {
  /**
   * Vanilla's colors for the dark background and each row's light box.
   */
  public static final int VANILLA_BACKGROUND = 0x80000000, VANILLA_ROW = 0x20FFFFFF;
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

  private static int row = -1;
  private static int scoreShift, scoreRoom;
  private static final int MARK_SPACE = 9;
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
  }

  @Override public String category() { return "VISUALS"; }

  private static TabListModule active() {
    TabListModule m = instance;
    return m != null && m.enabled() ? m : null;
  }

  /**
   * Draws a player's name.
   *
   * <p>Vanilla uses fixed columns and only draws scores if the unmodified name leaves room.
   */
  public static int drawName(FontRenderer font, String text, int x, int y, int color, Operation<Integer> original,
      GuiPlayerInfo player, int columnWidth, ScoreObjective objective) {
    scoreShift = 0;
    scoreRoom = Integer.MAX_VALUE;
    int rgb = player.name == null ? -1 : RankIcon.tabColor(player.name);
    if (rgb < 0) return original.call(font, text, x, y, color);
    int width = font.getStringWidth(text);
    TabListModule m = active();
    int ms = player.responseTime;
    if (m != null && m.pingNumber.get() && !(ms <= 0 && m.hideMissingPing.get() || ms > 500 && m.hideHighPing.get())) {
      scoreShift = Math.max(0, font.getStringWidth(ms < 0 ? "?" : pingText(ms)) - 10);
    }
    int room = columnWidth - 13 - scoreShift;
    if (objective != null && columnWidth - 17 - (width + 5) > 5) {
      int score = objective.getScoreboard().getValueFromObjective(player.name, objective).getScorePoints();
      scoreRoom = Math.max(0, Math.min(font.getStringWidth(Integer.toString(score)), room - 5 - MARK_SPACE - 6));
      room -= 5 + scoreRoom;
    }
    if (room > MARK_SPACE) {
      RankIcon.drawTab(x, y, rgb);
      x += MARK_SPACE;
      room -= MARK_SPACE;
    }
    return drawToFit(font, text, x, y, color, original, width, room);
  }

  public static int drawScore(FontRenderer font, String text, int x, int y, int color, Operation<Integer> original) {
    if (scoreRoom == Integer.MAX_VALUE) return original.call(font, text, x, y, color);
    int width = font.getStringWidth(text);
    x -= scoreShift;
    return drawToFit(font, text, x + Math.max(0, width - scoreRoom), y, color, original, width, scoreRoom);
  }

  private static int drawToFit(FontRenderer font, String text, int x, int y, int color,
      Operation<Integer> original, int width, int room) {
    if (width <= room) return original.call(font, text, x, y, color);
    if (room <= 0) return x;
    GlStateManager.pushMatrix();
    try {
      GlStateManager.translate(x, y, 0f);
      GlStateManager.scale((float) room / width, 1f, 1f);
      return original.call(font, text, 0, 0, color);
    } finally {
      GlStateManager.popMatrix();
    }
  }

  /**
   * Returns the color of one of the overlay's boxes, or 0 to draw nothing.
   *
   * <p>Other boxes keep their color.
   */
  public static int box(int color) {
    TabListModule m = active();
    if (m == null) return color;
    if (color == VANILLA_BACKGROUND) {
      // the background comes first, and the rows follow
      row = -1;
      return m.background.get() ? color : 0;
    }
    if (color != VANILLA_ROW) return color;
    row++;
    GuiPlayerInfo info = info(m, row);
    if (info != null) {
      if (m.highlightMe.get() && isMe(m, info)) return m.highlightColor.get();
      if (m.tintRows.get()) return (m.colorFor(info.responseTime) & 0xFFFFFF) | ROW_TINT;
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
    if (m == null) return width;
    GuiPlayerInfo info = info(m, row);
    if (info == null) return width;
    int ms = info.responseTime;
    if (ms <= 0 && m.hideMissingPing.get() || ms > 500 && m.hideHighPing.get()) return 0;
    if (!m.pingNumber.get()) return width;
    String text = ms < 0 ? "?" : pingText(ms);
    net.minecraft.client.gui.FontRenderer font = Minecraft.getMinecraft().fontRendererObj;
    font.drawString(text, x + 10 - font.getStringWidth(text), y, ms < 0 ? UNKNOWN : m.pingByValue.get() ? m.colorFor(ms) : m.pingColor.get(),
        m.pingShadow.get());
    return 0;
  }

  private static GuiPlayerInfo info(TabListModule m, int index) {
    if (index < 0 || m.mc.thePlayer == null || m.mc.thePlayer.sendQueue == null) return null;
    List<?> list = m.mc.thePlayer.sendQueue.playerInfoList;
    if (list == null || index >= list.size()) return null;
    Object entry = list.get(index);
    return entry instanceof GuiPlayerInfo ? (GuiPlayerInfo) entry : null;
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

  /**
   * Whether a row is the player's own, by its name, as the list of 1.7.10 only carries names.
   */
  private static boolean isMe(TabListModule m, GuiPlayerInfo info) {
    return info.name != null && m.mc.thePlayer != null && info.name.equals(m.mc.thePlayer.getCommandSenderName());
  }

  private static String pingText(int ms) {
    if (ms >= PING_TEXT.length) return ms > 9999 ? "9999" : Integer.toString(ms);
    String text = PING_TEXT[ms];
    if (text == null) PING_TEXT[ms] = text = Integer.toString(ms);
    return text;
  }
}
