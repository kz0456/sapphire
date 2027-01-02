package dev.sui.hud.module;

import dev.sui.Sui;
import dev.sui.hud.AbstractHudModule;
import dev.sui.hud.Anchor;
import dev.sui.hud.HoldKeys;
import dev.sui.hud.HudSpace;
import dev.sui.hud.LayoutMath;
import dev.sui.hud.Setting;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.Gui;
import net.minecraft.scoreboard.Score;
import net.minecraft.scoreboard.ScoreObjective;
import net.minecraft.scoreboard.ScorePlayerTeam;
import net.minecraft.scoreboard.Scoreboard;
import net.minecraft.util.EnumChatFormatting;

/**
 * The sidebar as a movable box.
 *
 * <p>Disabling the module returns it to Minecraft.
 */
public final class ScoreboardModule extends AbstractHudModule {
  /**
   * The color of the text.
   *
   * <p>Vanilla's 0x20FFFFFF is a tint with a low alpha, which dims the rows.
   */
  private static final int TEXT = 0xFFFFFFFF;
  private static volatile ScoreboardModule instance;

  /**
   * The name that the toggle key is saved under, next to the hold keys.
   */
  private static final String TOGGLE = "Scoreboard toggle";

  private final Setting.Key toggleKey =
      add(new Setting.Key("Show or hide scoreboard", 0, "Press this key in game to show or hide the scoreboard"));
  private int toggleCode = HoldKeys.get(TOGGLE);
  private final Setting.Toggle hideNumbers = grouped("Display", add(new Setting.Toggle("Hide red score numbers", false, "Remove the red numbers on the right of the scoreboard")));
  private final Setting.Toggle shadow = grouped("Text", adv(new Setting.Toggle("Text shadow", false, "A dark shadow behind the letters")));
  private final Setting.Toggle bg = grouped("Background", add(new Setting.Toggle("Background", true, "A dark box behind the scoreboard")));
  private final Setting.Color bgColor = grouped("Background", adv(new Setting.Color("Background color", 0x50000000, "Colour and see-through amount of the box")));
  private final Setting.Color headerColor = grouped("Background", adv(new Setting.Color("Header color", 0x50000000, "Background behind the scoreboard title")));

  private final List<Setting<?>> visible = new ArrayList<>();

  /**
   * The placeholder rows of the editor.
   */
  private static final String[] SAMPLE_ROWS = {"Villager", "Steve", "Enderman", "Alex"};
  private final String[] names = new String[15];
  private final String[] points = new String[15];
  private final int[] pointWidth = new int[15];
  private int count;
  private String title = "";
  private int titleWidth;
  private boolean built, sample;

  public ScoreboardModule() {
    super("Scoreboard", true, Anchor.CENTER_RIGHT, 0, 0, 60, 40);
    // the inherited text and background settings do not apply, as this module has its own
    background.set(false);
    toggleKey.bind(new Setting.Key.Binding() {
      @Override public int get() { return toggleCode; }
      @Override public void set(int key) {
        toggleCode = key;
        HoldKeys.set(TOGGLE, key);
      }
    });
    visible.add(toggleKey);
    visible.add(hideNumbers);
    visible.add(shadow);
    visible.add(bg);
    visible.add(bgColor);
    visible.add(headerColor);
    instance = this;
  }

  /**
   * Whether the server shows no sidebar.
   *
   * <p>The placeholder rows are only for the HUD editor.
   */
  @Override
  protected boolean nothingToShow() {
    return sample || count == 0;
  }

  @Override
  public int toggleKeyCode() {
    return toggleCode;
  }

  @Override
  protected boolean padded() {
    return false;
  }

  /**
   * Whether drawing or reading the scoreboard has failed, which returns the sidebar to vanilla until the next launch.
   */
  private volatile boolean broken;

  /**
   * Whether vanilla's sidebar is hidden.
   *
   * <p>A hidden box still replaces it while the module is enabled.
   */
  public static boolean replacesVanilla() {
    ScoreboardModule m = instance;
    return m != null && !m.broken && m.enabled() && !m.mc.gameSettings.showDebugInfo;
  }

  @Override
  public List<Setting<?>> settings() {
    return Collections.unmodifiableList(visible);
  }

  @Override
  public void resetSettings() {
    super.resetSettings();
    background.set(false);
  }

  @Override
  public void tick() {
    if (broken) return;
    try {
      rebuild();
    } catch (Throwable error) {
      broken = true;
      Sui.reportOnce("scoreboard module", error);
    }
  }

  private ScoreObjective objective() {
    if (mc.theWorld == null) return null;
    Scoreboard board = mc.theWorld.getScoreboard();
    ScoreObjective objective = null;
    if (mc.thePlayer != null) {
      ScorePlayerTeam team = board.getPlayersTeam(mc.thePlayer.getName());
      if (team != null) {
        int index = team.getChatFormat().getColorIndex();
        if (index >= 0) objective = board.getObjectiveInDisplaySlot(3 + index);
      }
    }
    return objective != null ? objective : board.getObjectiveInDisplaySlot(1);
  }

  private static final String[] RED = new String[256];

  /**
   * Returns the text of a red score, cached for small ones.
   */
  private static String red(int v) {
    if (v < 0 || v >= RED.length) return EnumChatFormatting.RED + String.valueOf(v);
    String s = RED[v];
    return s != null ? s : (RED[v] = EnumChatFormatting.RED + String.valueOf(v));
  }

  static int sidebarWidth(int title, int widest, boolean hideScores, boolean hasScores) {
    int width = widest + 4;
    if (!hideScores || !hasScores) return width;
    return widest > title ? width - Math.min(widest - title, 9) : width + 4;
  }

  private void rebuild() {
    FontRenderer font = mc.fontRendererObj;
    if (font == null) return;
    ScoreObjective objective = objective();
    int separator = font.getStringWidth(": ");
    boolean hasScores = false;
    int widest;
    if (objective == null) {
      sample = true;
      title = "Sapphire";
      count = SAMPLE_ROWS.length;
      widest = font.getStringWidth(title);
      for (int i = 0; i < count; i++) {
        names[i] = SAMPLE_ROWS[i];
        points[i] = red(0);
        pointWidth[i] = font.getStringWidth(points[i]);
        widest = Math.max(widest, font.getStringWidth(names[i]) + separator + pointWidth[i]);
      }
      hasScores = true;
    } else {
      sample = false;
      Scoreboard board = objective.getScoreboard();
      Collection<Score> all = board.getSortedScores(objective);
      int total = 0;
      for (Score s : all) {
        String name = s.getPlayerName();
        if (name != null && !name.startsWith("#")) total++;
      }
      int shown = Math.min(15, total), skip = total - shown, seen = 0, slot = shown;
      title = objective.getDisplayName();
      widest = font.getStringWidth(title);
      for (Score s : all) {
        String name = s.getPlayerName();
        if (name == null || name.startsWith("#")) continue;
        if (seen++ < skip) continue;
        // the list ascends, so the last entry is the top row
        slot--;
        names[slot] = ScorePlayerTeam.formatPlayerName(board.getPlayersTeam(name), name);
        points[slot] = red(s.getScorePoints());
        pointWidth[slot] = font.getStringWidth(points[slot]);
        hasScores |= pointWidth[slot] > 0;
        int numberWidth = pointWidth[slot] > 0 ? separator + pointWidth[slot] : 0;
        widest = Math.max(widest, font.getStringWidth(names[slot]) + numberWidth);
      }
      count = shown;
    }
    titleWidth = font.getStringWidth(title);
    size(sidebarWidth(titleWidth, widest, hideNumbers.get(), hasScores), count * font.FONT_HEIGHT + 10);
    built = true;
  }

  @Override
  public LayoutMath.Box box(HudSpace space) {
    if (!built) rebuild();
    return super.box(space);
  }

  @Override
  protected void draw(float partialTicks, boolean editor) {
    if (broken) return;
    try {
      if (!built) rebuild();
      if (!built || count == 0) return;
      FontRenderer font = mc.fontRendererObj;
      int fh = font.FONT_HEIGHT, w = (int) width();
      boolean numbers = !hideNumbers.get(), sh = shadow.get();
      if (bg.get()) {
        int body = bgColor.get();
        int head = headerColor.get();
        Gui.drawRect(0, 0, w, fh, head);
        // the divider line and every row share one color and touch each other, so they are one rectangle
        Gui.drawRect(0, fh, w, fh + 1 + count * fh, body);
      }
      for (int i = 0; i < count; i++) {
        int y = fh + 1 + i * fh;
        font.drawString(names[i], 2, y, TEXT, sh);
        if (numbers) font.drawString(points[i], w - pointWidth[i], y, TEXT, sh);
      }
      font.drawString(title, 2 + (w - 4) / 2 - titleWidth / 2, 1, TEXT, sh);
    } catch (Throwable error) {
      broken = true;
      Sui.reportOnce("scoreboard module", error);
    }
  }
}
