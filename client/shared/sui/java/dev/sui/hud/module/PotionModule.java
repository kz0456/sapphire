package dev.sui.hud.module;

import dev.sui.hud.AbstractHudModule;
import dev.sui.hud.Anchor;
import dev.sui.hud.Setting;
import dev.sui.sapphire.Gfx;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.gui.GuiChat;
import net.minecraft.client.resources.I18n;
import net.minecraft.potion.Potion;
import net.minecraft.potion.PotionEffect;
import net.minecraft.util.ResourceLocation;

/**
 * Shows the active effects, and controls whether the inventory shows them.
 */
public final class PotionModule extends AbstractHudModule {
  private static final ResourceLocation INVENTORY = new ResourceLocation("textures/gui/container/inventory.png");
  private static final int ICON = 18, ICON_GAP = 2, TAIL = 1;
  private static final int ROW_PITCH = 23, NORMAL_PADDING = 3;

  /**
   * The brightness from 0 to 255 up to which dark effect colors are raised, so that they can be read.
   */
  private static final float LEAST_BRIGHTNESS = 145;
  private static final int LEFT = -1, CENTER = 0, RIGHT = 1;
  private static final int PERMANENT_TICKS = 72000, ENDLESS_DISPLAY_TICKS = 144000;
  private static final String[] LEGACY_EFFECTS = {
      "", "Speed", "Slowness", "Haste", "Mining fatigue", "Strength", "Instant health", "Instant damage",
      "Jump boost", "Nausea", "Regeneration", "Resistance", "Fire resistance", "Water breathing", "Invisibility",
      "Blindness", "Night vision", "Hunger", "Weakness", "Poison", "Wither", "Health boost", "Absorption", "Saturation"
  };
  private static PotionModule instance;

  private final Setting.Toggle icons = grouped("Display", add(new Setting.Toggle("Show icons", true)));
  private final Setting.Toggle name = grouped("Display", add(new Setting.Toggle("Show effect names", true)));
  private final Setting.Toggle level = grouped("Display", add(new Setting.Toggle("Show effect levels", true)));
  private final Setting.Toggle effectColor = grouped("Display", add(new Setting.Toggle("Color by effect", false,
      "Give each name the color of its effect")));
  private final Setting.Toggle duration = grouped("Display", add(new Setting.Toggle("Show effect durations", true)));
  private final Setting.Toggle chat = grouped("Display", add(new Setting.Toggle("Show while typing", true)));
  private final Setting.Toggle inventory = grouped("Display", add(new Setting.Toggle("Show effects in inventory", true)));
  private final Setting.Toggle blink = grouped("Display", add(new Setting.Toggle("Blink when ending", true,
      "Blink the time of an effect that is about to end")));
  private final Setting.Toggle blinkIcons = grouped("Display", adv(new Setting.Toggle("Blink icons", false,
      "Also blink effect icons when the timer is blinking")));
  private final Setting.Slider blinkAt = grouped("Display", adv(new Setting.Slider("Blink at", 10, 1, 60, 1,
      "Blink when this many seconds are left or fewer")));
  private final Setting.Color timeColor = grouped("Text", add(new Setting.Color("Time color", 0xFFFFFFFF,
      "Color of the remaining time")));
  private final Setting.Toggle uppercase = grouped("Text", adv(new Setting.Toggle("Uppercase effect names", false)));
  private final Setting.Toggle compactTime = grouped("Text", adv(new Setting.Toggle("Compact durations", false,
      "Show times such as 45s or 1m 12s")));
  private final Setting.Toggle permanent = grouped("Hidden effects", add(new Setting.Toggle("Permanent effects", false)));
  private final Setting.Toggle[] excluded = new Setting.Toggle[LEGACY_EFFECTS.length];
  private final List<Entry> entries = new ArrayList<>();
  private boolean samples;
  private int blinkTick;

  @Override protected boolean pixelArt() { return true; }

  public PotionModule() {
    super("Potion status", false, Anchor.BOTTOM_RIGHT, -5, -84, 80, 16);
    padding.makeDefault((float) NORMAL_PADDING);
    for (int id = 1; id < LEGACY_EFFECTS.length; id++) {
      excluded[id] = grouped("Hidden effects", adv(new Setting.Toggle(LEGACY_EFFECTS[id], false)));
    }
    instance = this;
  }

  public static boolean showInventoryEffects() {
    PotionModule module = instance;
    return module == null || !module.enabled() || module.inventory.get();
  }

  /**
   * Builds the list without waiting for the next tick, as the replay may be paused.
   */
  @Override protected void replayJumped() { collect(); }

  @Override public void tick() {
    if (++blinkTick > 20) blinkTick = 0;
    collect();
  }

  private void collect() {
    entries.clear();
    if (mc.thePlayer != null) {
      for (Object active : mc.thePlayer.getActivePotionEffects()) {
        PotionEffect effect = (PotionEffect) active;
        int id = effect.getPotionID();
        if (id < 0 || id >= Potion.potionTypes.length) continue;
        Potion potion = Potion.potionTypes[id];
        if (potion == null || id > 0 && id < excluded.length && excluded[id].get()) continue;
        int ticks = effect.getDuration();
        boolean unlimited = effect.getIsPotionDurationMax() || ticks < 0;
        if (permanent.get() && (unlimited || ticks > PERMANENT_TICKS)) continue;
        addEntry(potion, effect.getAmplifier(), ticks, unlimited, effect.getIsAmbient(), Potion.getDurationString(effect));
      }
    }
    samples = entries.isEmpty();
    if (samples) {
      addEntry(Potion.moveSpeed, 3, 1200, false, false, "1:00");
      addEntry(Potion.damageBoost, 3, 30, false, false, "0:01");
    }

    float widest = 0;
    int iconColumn = iconColumn();
    for (Entry entry : entries) {
      entry.nameWidth = textWidth(entry.name);
      entry.timeWidth = textWidth(entry.time);
      entry.width = Math.max(entry.nameWidth, entry.timeWidth) + iconColumn;
      widest = Math.max(widest, entry.width);
    }
    // the Normal layout uses fixed rows with 22 pixels in the last row, including its default padding
    size(entries.isEmpty() ? 0 : widest + TAIL, Math.max(0, entries.size() * ROW_PITCH - 1 - 2 * NORMAL_PADDING));
  }

  private void addEntry(Potion potion, int amplifier, int ticks, boolean unlimited, boolean ambient, String vanillaTime) {
    String label = name.get() ? I18n.format(potion.getName()) : "";
    if (uppercase.get()) label = label.toUpperCase(Locale.ROOT);
    if (level.get()) {
      if (!label.isEmpty()) label += " ";
      if (amplifier > 0) {
        int rank = amplifier + 1;
        String key = "enchantment.level." + rank;
        String displayRank = I18n.format(key);
        label += displayRank.equals(key) ? Integer.toString(rank) : displayRank;
      }
    }
    String time = "";
    if (duration.get()) {
      if (unlimited || ticks > (compactTime.get() ? PERMANENT_TICKS : ENDLESS_DISPLAY_TICKS)) time = "**:**";
      else time = compactTime.get() ? compactDuration(ticks) : vanillaTime;
    }
    int icon = icons.get() && potion.hasStatusIcon() ? potion.getStatusIconIndex() : -1;
    if (icon < 0 && label.isEmpty() && time.isEmpty()) return;
    entries.add(new Entry(label, time, icon, readable(potion.getLiquidColor()), !ambient && !unlimited && ticks <= blinkAt.get() * 20f));
  }

  /**
   * Returns a color that can be read on any background, with the hue of the given one.
   */
  private static int readable(int color) {
    float r = color >> 16 & 255, g = color >> 8 & 255, b = color & 255;
    float bright = brightness(r, g, b);
    if (bright < LEAST_BRIGHTNESS) {
      // brighten as far as the strongest channel allows, then mix in white
      float more = Math.min(LEAST_BRIGHTNESS / Math.max(1, bright), 255 / Math.max(1, Math.max(r, Math.max(g, b))));
      r *= more;
      g *= more;
      b *= more;
      float white = Math.max(0, (LEAST_BRIGHTNESS - brightness(r, g, b)) / (255 - brightness(r, g, b)));
      r += (255 - r) * white;
      g += (255 - g) * white;
      b += (255 - b) * white;
    }
    return Math.round(r) << 16 | Math.round(g) << 8 | Math.round(b);
  }

  private static float brightness(float r, float g, float b) { return .2126f * r + .7152f * g + .0722f * b; }

  private static String compactDuration(int ticks) {
    int seconds = Math.max(0, ticks / 20);
    return seconds < 60 ? seconds + "s" : seconds / 60 + "m " + seconds % 60 + "s";
  }

  @Override protected boolean nothingToShow() {
    return samples || !chat.get() && mc.currentScreen instanceof GuiChat;
  }

  /**
   * Returns the width.
   *
   * <p>A disabled module is not ticked, so its sample is prepared when the editor measures it.
   */
  @Override public float width() {
    if (!enabled()) collect();
    return super.width();
  }

  @Override public float height() {
    if (!enabled()) collect();
    return super.height();
  }

  @Override protected void draw(float partialTicks, boolean editor) {
    boolean lit = !blink.get() || blinkTick <= 10;
    int side = side();
    int iconSpace = iconColumn();
    float y = 0;
    for (Entry entry : entries) {
      float left = side == RIGHT ? contentWidth() - TAIL - entry.width
          : side == CENTER ? (contentWidth() - entry.width) / 2f : 0;
      if (entry.icon >= 0 && (!entry.ending || lit || !blinkIcons.get())) {
        drawIcon(entry.icon, side == RIGHT ? left + entry.width - ICON : left, y);
      }
      float textLeft = side == RIGHT ? left : left + iconSpace;
      float textWidth = entry.width - iconSpace;
      if (!entry.name.isEmpty()) {
        text(entry.name, textLeft + alignment(side, textWidth - entry.nameWidth), y,
            effectColor.get() ? textColor.get() & 0xFF000000 | entry.color : textColor.get());
      }
      if (!entry.time.isEmpty() && (!entry.ending || lit)) {
        float timerY = y + (entry.name.isEmpty() ? 5 : 10);
        text(entry.time, textLeft + alignment(side, textWidth - entry.timeWidth), timerY, timeColor.get());
      }
      y += ROW_PITCH;
    }
  }

  private int iconColumn() { return icons.get() ? ICON + ICON_GAP : 0; }

  private int side() {
    switch (anchor()) {
      case TOP_LEFT: case CENTER_LEFT: case BOTTOM_LEFT: case BOTTOM_CENTER_RIGHT: return LEFT;
      case TOP_RIGHT: case CENTER_RIGHT: case BOTTOM_RIGHT: case BOTTOM_CENTER_LEFT: return RIGHT;
      default: return CENTER;
    }
  }

  private static float alignment(int side, float freeWidth) {
    return side == RIGHT ? freeWidth : side == CENTER ? freeWidth / 2f : 0;
  }

  private void drawIcon(int index, float x, float y) {
    mc.getTextureManager().bindTexture(INVENTORY);
    int u = (index % 8) * ICON, v = 198 + (index / 8) * ICON;
    Gfx.texturedQuad(x, y, ICON, ICON, u / 256f, v / 256f, (u + ICON) / 256f, (v + ICON) / 256f, -1);
  }

  private static final class Entry {
    final String name, time;
    final int icon, color;
    final boolean ending;
    int nameWidth, timeWidth;
    float width;

    Entry(String name, String time, int icon, int color, boolean ending) {
      this.name = name;
      this.time = time;
      this.icon = icon;
      this.color = color;
      this.ending = ending;
    }
  }
}
