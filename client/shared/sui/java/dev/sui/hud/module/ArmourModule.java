package dev.sui.hud.module;

import dev.sui.hud.AbstractHudModule;
import dev.sui.hud.Anchor;
import dev.sui.hud.HudSpace;
import dev.sui.hud.LayoutMath;
import dev.sui.hud.Setting;
import dev.sui.render.Draw;
import dev.sui.sapphire.Gfx;
import net.minecraft.client.gui.GuiChat;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import org.lwjgl.opengl.GL11;

/**
 * Shows the held item and worn armor in a list with optional names, durability and counts.
 */
public final class ArmourModule extends AbstractHudModule {
  private static final int ICON = 16, GAP = 2, EDGE = 2, TOP = 3, BOTTOM = 1;
  private static final String DISPLAY = "Display", DAMAGE = "Durability options", COLORS = "Durability colors";
  private static final String WARNING = "Break alert";
  private static final String HOTBAR = "Vanilla mode";
  private enum Side { LEFT, RIGHT, TOP, BOTTOM }

  private final Setting.Choice layout = grouped(DISPLAY, add(Setting.tip(new Setting.Choice("Layout", "Vertical", "Vertical", "Horizontal"),
      "Stack the pieces in a column or lay them in a row")));
  private final Setting.Toggle[] shownSlots = {
      grouped(DISPLAY, add(new Setting.Toggle("Held item", true, "Show the item in your hand before the armour"))),
      grouped("Armour pieces", adv(new Setting.Toggle("Helmet", true))),
      grouped("Armour pieces", adv(new Setting.Toggle("Chestplate", true))),
      grouped("Armour pieces", adv(new Setting.Toggle("Leggings", true))),
      grouped("Armour pieces", adv(new Setting.Toggle("Boots", true)))
  };
  private final Setting.Toggle itemNames = grouped(DISPLAY, adv(new Setting.Toggle("Item names", false)));
  private final Setting.Toggle count = grouped(DISPLAY, adv(new Setting.Toggle("Item count", true, "Show the number you carry, or how many arrows you have for a bow")));
  private final Setting.Toggle typing = grouped(DISPLAY, add(new Setting.Toggle("Show while typing", false, "Keep the box on screen while the chat is open")));
  private final Setting.Choice value = grouped(DAMAGE, add(Setting.tip(new Setting.Choice("Durability", "Remaining", "Percent", "Remaining", "Hidden"),
      "Show remaining uses or percentage")));
  private final Setting.Choice durabilitySide = grouped(DAMAGE, adv(new Setting.Choice("Durability position", "Auto", "Auto", "Left", "Right", "Top", "Bottom")));
  private final Setting.Toggle heldDurability = grouped(DAMAGE, adv(new Setting.Toggle("Held item durability", true)));
  private final Setting.Toggle armourDurability = grouped(DAMAGE, adv(new Setting.Toggle("Armour durability", true)));
  private final Setting.Toggle maximumDurability = grouped(DAMAGE, adv(new Setting.Toggle("Maximum durability", false, "Show maximum uses alongside uses left")));
  private final Setting.Toggle hideUnbreakable = grouped(DAMAGE, adv(new Setting.Toggle("Hide durability on unbreakable items", true)));
  private final Setting.Toggle bar = grouped(DAMAGE, adv(new Setting.Toggle("Durability bar", true, "Show the game's damage bar on a used piece")));
  private final Setting.Toggle tiers = grouped(COLORS, add(new Setting.Toggle("Color by durability", true, "Change the number's color as the item wears down")));
  private final Setting.Color lowestColor = grouped(COLORS, adv(new Setting.Color("Critical durability color", 0xFFAA0000)));
  private final Setting.Color lowColor = grouped(COLORS, adv(new Setting.Color("Low durability color", 0xFFFF5555)));
  private final Setting.Color mediumLowColor = grouped(COLORS, adv(new Setting.Color("Medium-low durability color", 0xFFFFAA00)));
  private final Setting.Color mediumColor = grouped(COLORS, adv(new Setting.Color("Medium durability color", 0xFFFFFF55)));
  private final Setting.Color highColor = grouped(COLORS, adv(new Setting.Color("High durability color", 0xFF55FF55)));
  private final Setting.Color itemNameColor = grouped(COLORS, adv(new Setting.Color("Item name color", 0xFFFFFFFF)));
  private final Setting.Slider borderThickness = grouped("Border", adv(new Setting.Slider("Border thickness", .5f, .5f, 3, .5f)));
  private final Setting.Toggle breakSound = grouped(WARNING, adv(new Setting.Toggle("Break alert sound", true)));
  private final Setting.Slider breakVolume = grouped(WARNING, adv(new Setting.Slider("Break alert volume", 80, 0, 100, 1)));
  private final Setting.Toggle breakArmourOnly = grouped(WARNING, adv(new Setting.Toggle("Only warn about armour", true)));
  private final Setting.Slider breakThreshold = grouped(WARNING, adv(new Setting.Slider("Break alert threshold", 10, 1, 100, 1)));
  private final Setting.Toggle vanilla = grouped(HOTBAR, add(new Setting.Toggle("Vanilla mode", false, "Draw Armour status as a panel of hotbar slots")));
  private final Setting.Toggle attachHotbar = grouped(HOTBAR, adv(new Setting.Toggle("Anchor to hotbar", true)));
  private final Setting.Choice hotbarSide = grouped(HOTBAR, adv(new Setting.Choice("Hotbar side", "Left", "Left", "Right")));
  private final Setting.Toggle hideEmpty = grouped(HOTBAR, adv(new Setting.Toggle("Hide empty slots", false)));
  private final Setting.Toggle roundedHotbar = grouped(HOTBAR, adv(new Setting.Toggle("Round hotbar corners", true)));
  private final Setting.Toggle lowIndicator = grouped(HOTBAR, adv(new Setting.Toggle("Low durability indicator", true)));
  private final Setting.Slider indicatorThreshold = grouped(HOTBAR, adv(new Setting.Slider("Low durability indicator threshold", 10, 1, 100, 1)));

  private final Row[] rows = {new Row(), new Row(), new Row(), new Row(), new Row()};
  private final ArmourBreakAlert breakAlert = new ArmourBreakAlert(rows.length);
  private final ArmourHotbar panel = new ArmourHotbar();
  private int rowCount, widest;
  private Side side = Side.LEFT;
  private ItemStack[] samples;
  private boolean forEditor;
  private boolean preparedVanilla;
  private int ticks, editorTick = -100;

  @Override protected boolean pixelArt() { return true; }

  public ArmourModule() {
    super("Armour status", true, Anchor.BOTTOM_RIGHT, 0, 0, ICON + 2 * EDGE, ICON + TOP + BOTTOM);
    background.makeDefault(false);
    borderColor.makeDefault(0x9F000000);
  }

  @Override protected boolean padded() { return false; }

  @Override protected boolean frameBackground() {
    return !vanilla.get() && super.frameBackground();
  }

  @Override protected float frameBorderThickness() {
    return frameBackground() ? borderThickness.get() : 0;
  }

  @Override protected boolean layoutLocked() { return vanilla.get() && attachHotbar.get(); }

  @Override public LayoutMath.Box box(HudSpace space) {
    if (!layoutLocked()) return super.box(space);
    return panel.attachedBox(space, width(), height(), hotbarLeft());
  }

  /**
   * Builds the list without waiting for the next tick, as the replay may be paused.
   */
  @Override protected void replayJumped() { build(false); }

  @Override public void tick() {
    ticks++;
    playWarnings();
    build(ticks - editorTick <= 2);
  }

  private void playWarnings() {
    if (mc.thePlayer == null) {
      breakAlert.reset(null);
      return;
    }
    if (breakAlert.player != mc.thePlayer) breakAlert.reset(mc.thePlayer);
    int selected = mc.thePlayer.inventory.currentItem;
    for (int slot = 0; slot < rows.length; slot++) {
      boolean crossed = breakAlert.crossed(slot, stackAt(slot), selected, breakThreshold.get() / 100f);
      if (crossed && (slot != 0 || !breakArmourOnly.get()) && breakSound.get() && breakVolume.get() > 0
          && mc.getSoundHandler() != null) {
        ArmourPlatform.playWarning(mc, breakVolume.get() / 100f);
      }
    }
  }

  private ItemStack stackAt(int slot) {
    return slot == 0 ? mc.thePlayer.getHeldItem() : mc.thePlayer.inventory.armorInventory[4 - slot];
  }

  private void build(boolean editor) {
    forEditor = editor;
    rowCount = widest = 0;
    int width = 0, height = 0;
    boolean vertical = vertical();
    boolean vanillaPanel = preparedVanilla = vanilla.get();
    side = durabilitySide(vertical);
    for (int slot = 0; slot < rows.length; slot++) {
      if (!shownSlots[slot].get()) continue;
      ItemStack stack = null;
      if (mc.thePlayer != null && (slot == 0 || !editor))
        stack = stackAt(slot);
      if ((stack == null || stack.stackSize <= 0) && editor) stack = sample(slot);
      if (stack != null && stack.stackSize <= 0) stack = null;
      if (stack == null && (!vanillaPanel || hideEmpty.get())) continue;

      Row row = rows[rowCount];
      row.slot = slot;
      row.stack = stack;
      row.name = !vanillaPanel && stack != null && itemNames.get() ? stack.getDisplayName() : "";
      row.durability = stack == null ? "" : label(stack, slot == 0, !vanillaPanel && maximumDurability.get());
      row.color = row.durability.isEmpty() ? textColor.get() : color(stack);
      row.count = stack != null && count.get() ? carried(stack) : null;
      rowCount++;
      if (vanillaPanel) {
        row.warning = stack != null && lowIndicator.get() && stack.isItemStackDamageable()
            && remainingPercent(stack) <= indicatorThreshold.get();
        row.labelWidth = row.durability.isEmpty() ? 0 : textWidth(row.durability);
        continue;
      }
      row.measure(side, row.name.isEmpty() ? 0 : textWidth(row.name),
          row.durability.isEmpty() ? 0 : textWidth(row.durability), lineHeight());
      widest = Math.max(widest, row.width);
      if (vertical) {
        height += row.height + (rowCount == 1 ? 0 : GAP);
      } else {
        width += row.width + (rowCount == 1 ? 0 : GAP);
        height = Math.max(height, row.height);
      }
    }
    if (vanillaPanel) {
      panel.measure(rows, rowCount, vertical, lineHeight());
      size(panel.width(), panel.height());
      return;
    }
    size(Math.max(ICON, vertical ? widest : width) + 2 * EDGE, Math.max(ICON, height) + TOP + BOTTOM);
  }

  private boolean vertical() { return "Vertical".equals(layout.get()); }

  private boolean hotbarLeft() {
    return layoutLocked() ? "Left".equals(hotbarSide.get()) : durabilitySide(false) == Side.LEFT;
  }

  private Side durabilitySide(boolean vertical) {
    if (vertical) {
      switch (durabilitySide.get()) {
        case "Left": return Side.LEFT;
        case "Right": return Side.RIGHT;
        case "Top": return Side.TOP;
        case "Bottom": return Side.BOTTOM;
        default: break;
      }
    }
    switch (anchor()) {
      case TOP_RIGHT: case CENTER_RIGHT: case BOTTOM_RIGHT: case BOTTOM_CENTER_LEFT: return Side.LEFT;
      default: return Side.RIGHT;
    }
  }

  private String label(ItemStack stack, boolean held, boolean showMaximum) {
    int max = ArmourPlatform.maxDamage(stack);
    if (max <= 0 || stack.getMaxStackSize() != 1
        || hideUnbreakable.get() && !stack.isItemStackDamageable()
        || !(held ? heldDurability.get() : armourDurability.get())) return "";
    int left = max - ArmourPlatform.damage(stack);
    switch (value.get()) {
      case "Remaining": return showMaximum ? left + "/" + max : Integer.toString(left);
      case "Percent": return left * 100 / max + "%";
      default: return "";
    }
  }

  private int color(ItemStack stack) {
    if (!tiers.get()) return textColor.get();
    int percent = remainingPercent(stack);
    if (percent <= 10) return lowestColor.get();
    if (percent <= 25) return lowColor.get();
    if (percent <= 40) return mediumLowColor.get();
    if (percent <= 60) return mediumColor.get();
    if (percent <= 80) return highColor.get();
    return textColor.get();
  }

  private static int remainingPercent(ItemStack stack) {
    int max = ArmourPlatform.maxDamage(stack);
    return max <= 0 ? 100 : (max - ArmourPlatform.damage(stack)) * 100 / max;
  }

  private String carried(ItemStack stack) {
    if (mc.thePlayer == null) return null;
    boolean bow = stack.getItem() == Items.bow;
    if (!bow && stack.getMaxStackSize() <= 1) return null;
    int total = 0;
    for (ItemStack other : mc.thePlayer.inventory.mainInventory) {
      if (other == null) continue;
      if (bow ? other.getItem() == Items.arrow
          : other.getItem() == stack.getItem() && ArmourPlatform.damage(other) == ArmourPlatform.damage(stack))
        total += other.stackSize;
    }
    return total > 1 ? Integer.toString(total) : null;
  }

  private ItemStack sample(int slot) {
    if (samples == null)
      samples = new ItemStack[] {new ItemStack(Items.diamond_sword), new ItemStack(Items.diamond_helmet), new ItemStack(Items.diamond_chestplate),
          new ItemStack(Items.diamond_leggings), new ItemStack(Items.diamond_boots)};
    return samples[slot];
  }

  @Override protected boolean nothingToShow() { return rowCount == 0 || !typing.get() && mc.currentScreen instanceof GuiChat; }

  @Override public float width() {
    if (preparedVanilla != vanilla.get()) build(forEditor);
    if (!enabled() && !forEditor) build(true);
    return super.width();
  }

  @Override public float height() {
    if (preparedVanilla != vanilla.get()) build(forEditor);
    if (!enabled() && !forEditor) build(true);
    return super.height();
  }

  @Override protected void draw(float partialTicks, boolean editor) {
    if (editor) editorTick = ticks;
    if (editor != forEditor || editor && !enabled()) build(editor);
    if (vanilla.get()) {
      drawHotbar();
      return;
    }
    boolean vertical = vertical();
    int x = EDGE, y = TOP;
    for (int i = 0; i < rowCount; i++) {
      Row row = rows[i];
      int rowX = x;
      if (vertical && side == Side.LEFT) rowX += widest - row.width;
      if (vertical && (side == Side.TOP || side == Side.BOTTOM) && !itemNames.get()) rowX += (widest - row.width) / 2;
      int iconX = rowX + row.iconX, iconY = y + row.iconY;
      ArmourPlatform.drawItem(mc, row.stack, iconX, iconY);
      overlay(row.stack, row.count, iconX, iconY);
      if (!row.name.isEmpty()) text(row.name, rowX + row.nameX, y + row.nameY, itemNameColor.get());
      if (!row.durability.isEmpty()) text(row.durability, rowX + row.durabilityX, y + row.durabilityY, row.color);
      if (vertical) y += row.height + GAP;
      else x += row.width + GAP;
    }
  }

  private void drawHotbar() {
    if (rowCount == 0) return;
    boolean vertical = vertical();
    boolean left = hotbarLeft();
    int panelX = left && vertical ? panel.labelSpace : 0;
    int panelY = vertical ? 0 : panel.labelSpace;
    panel.drawBackground(panelX, panelY, rowCount, vertical, roundedHotbar.get());
    for (int i = 0; i < rowCount; i++) {
      Row row = rows[i];
      int x = panelX + ArmourHotbar.INSET + (vertical ? 0 : i * ArmourHotbar.SLOT);
      int y = panelY + ArmourHotbar.INSET + (vertical ? i * ArmourHotbar.SLOT : 0);
      if (row.stack == null) {
        panel.drawEmpty(row.slot, x, y);
        continue;
      }
      ArmourPlatform.drawItem(mc, row.stack, x, y);
      overlay(row.stack, row.count, x, y);
      drawHotbarLabel(row, x, y, vertical, left, panelX, panelY);
    }
  }

  private void drawHotbarLabel(Row row, int x, int y, boolean vertical, boolean left, int panelX, int panelY) {
    int scaledHeight = row.durability.isEmpty() ? 0 : Math.round(lineHeight() * panel.labelScale);
    float labelX, labelY;
    if (vertical) {
      labelX = left ? panelX - row.labelWidth - 1 : panelX + ArmourHotbar.SLOT + 4;
      labelY = y + Math.round((ICON - scaledHeight) / 2f);
    } else {
      labelX = x + Math.round((ICON - row.labelWidth * panel.labelScale) / 2f);
      labelY = panelY - scaledHeight;
    }
    if (!row.durability.isEmpty()) {
      Gfx.push();
      try {
        Gfx.translate(labelX, labelY);
        Gfx.scale(panel.labelScale);
        text(row.durability, 0, 0, row.color);
      } finally {
        Gfx.pop();
      }
    }
    if (row.warning) {
      float warningX = x + 4;
      if (vertical) warningX = left ? labelX - 9 : labelX + row.labelWidth + 1;
      float warningY = vertical ? y + 4 : labelY - 8;
      panel.drawWarning(warningX, warningY);
    }
  }

  private void overlay(ItemStack stack, String carried, int x, int y) {
    int maximum = ArmourPlatform.maxDamage(stack);
    boolean damaged = bar.get() && stack.isItemDamaged() && maximum > 0;
    if (!damaged && carried == null) return;
    GL11.glPushMatrix();
    try {
      GL11.glTranslatef(0, 0, 500);
      if (damaged) {
        double used = ArmourPlatform.damage(stack) / (double) maximum;
        int filled = (int) Math.round(13.0 - used * 13.0), green = (int) Math.round(255.0 - used * 255.0);
        Draw.rect(x + 2, y + 14, x + 15, y + 16, 0xFF000000);
        Draw.rect(x + 2, y + 14, x + 14, y + 15, 0xFF000000 | (255 - green) / 4 << 16 | 0x3F00);
        Draw.rect(x + 2, y + 14, x + 2 + filled, y + 15, 0xFF000000 | 255 - green << 16 | green << 8);
      }
      if (carried != null) text(carried, x + 17 - textWidth(carried), y + 9, 0xFFFFFFFF);
    } finally {
      GL11.glPopMatrix();
    }
  }

  static final class Row {
    ItemStack stack;
    String name, durability, count;
    int slot, labelWidth, color, width, height, iconX, iconY, nameX, nameY, durabilityX, durabilityY;
    boolean warning;

    void measure(Side side, int nameWidth, int durabilityWidth, int lineHeight) {
      if (side == Side.TOP || side == Side.BOTTOM) {
        int iconRowWidth = ICON + (nameWidth == 0 ? 0 : GAP + nameWidth);
        int extra = durabilityWidth == 0 ? 0 : GAP + lineHeight;
        width = Math.max(iconRowWidth, durabilityWidth);
        height = ICON + extra;
        iconX = center(width, iconRowWidth);
        iconY = side == Side.TOP ? extra : 0;
        nameX = iconX + ICON + GAP;
        nameY = iconY + center(ICON, lineHeight);
        durabilityX = 0;
        durabilityY = side == Side.TOP ? TOP : ICON;
        return;
      }
      int labelWidth = Math.max(nameWidth, durabilityWidth);
      int labelHeight = (nameWidth == 0 ? 0 : lineHeight) + (durabilityWidth == 0 ? 0 : lineHeight);
      width = ICON + (labelWidth == 0 ? 0 : GAP + labelWidth);
      height = Math.max(ICON, labelHeight);
      iconX = side == Side.LEFT ? width - ICON : 0;
      iconY = 0;
      nameX = side == Side.LEFT ? labelWidth - nameWidth : ICON + GAP;
      nameY = center(height, labelHeight);
      durabilityX = side == Side.LEFT ? labelWidth - durabilityWidth : ICON + GAP;
      durabilityY = nameY + (nameWidth == 0 ? 0 : lineHeight);
    }

    private static int center(int available, int used) { return Math.round((available - used) / 2f); }
  }
}
