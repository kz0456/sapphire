package dev.sui.hud.module;

import dev.sui.hud.Anchor;
import dev.sui.hud.HudSpace;
import dev.sui.hud.LayoutMath;
import dev.sui.render.Draw;
import dev.sui.sapphire.Gfx;
import net.minecraft.client.Minecraft;
import net.minecraft.util.ResourceLocation;
import org.lwjgl.opengl.GL11;

final class ArmourHotbar {
  static final int SLOT = 20, INSET = 3;
  private static final int BORDER = 2, GAP_FROM_HOTBAR = 7;
  private static final int HOTBAR_WIDTH = 182, HOTBAR_HEIGHT = 22, TEXTURE_SIZE = 256;
  private static final ResourceLocation WIDGETS = new ResourceLocation("textures/gui/widgets.png");
  private static final ResourceLocation[] EMPTY = {
      null, empty("helmet"), empty("chestplate"), empty("leggings"), empty("boots")
  };
  private int panelWidth, panelHeight;
  private boolean vertical;
  float labelScale;
  int labelSpace;

  void measure(ArmourModule.Row[] rows, int count, boolean vertical, int lineHeight) {
    this.vertical = vertical;
    int maxLabel = 0, maxSide = 0;
    boolean warning = false;
    for (int i = 0; i < count; i++) {
      ArmourModule.Row row = rows[i];
      maxLabel = Math.max(maxLabel, row.labelWidth);
      int side = row.labelWidth + (row.labelWidth > 0 ? 2 : 0) + (row.warning ? 10 : 0);
      maxSide = Math.max(maxSide, side);
      warning |= row.warning;
    }
    panelWidth = count == 0 ? 0 : (vertical ? 1 : count) * SLOT + BORDER;
    panelHeight = count == 0 ? 0 : (vertical ? count : 1) * SLOT + BORDER;
    if (vertical) {
      labelScale = 1;
      labelSpace = maxSide;
    } else {
      labelScale = maxLabel <= SLOT ? 1 : maxLabel * .75f <= SLOT ? .75f : .5f;
      labelSpace = (maxLabel == 0 ? 0 : Math.round(lineHeight * labelScale)) + (warning ? 8 : 0);
    }
  }

  int width() { return panelWidth + (vertical ? labelSpace : 0); }
  int height() { return panelHeight + (vertical ? 0 : labelSpace); }

  LayoutMath.Box attachedBox(HudSpace space, float width, float height, boolean left) {
    double areaWidth = space.areaWidth(true), areaHeight = space.areaHeight(true);
    float center = (int) (Math.round(areaWidth * space.ratio) / 2);
    float margin = HOTBAR_WIDTH / 2f + GAP_FROM_HOTBAR;
    float x = left ? center - margin - width : center + margin;
    float y = (float) Math.round(areaHeight * space.ratio) - height;
    LayoutMath.Box box = new LayoutMath.Box(Anchor.TOP_LEFT, (x - LayoutMath.EDGE) / space.ratio,
        (y - LayoutMath.EDGE) / space.ratio, width, height, 1f / space.ratio, areaWidth, areaHeight);
    box.whole = true;
    return box;
  }

  void drawBackground(int x, int y, int count, boolean vertical, boolean rounded) {
    Minecraft.getMinecraft().getTextureManager().bindTexture(WIDGETS);
    Gfx.push();
    try {
      Gfx.translate(x + (vertical ? HOTBAR_HEIGHT : 0), y);
      if (vertical) GL11.glRotatef(90, 0, 0, 1);
      int last = (count - 1) * SLOT + 1;
      int right = last + SLOT;
      if (rounded) {
        slice(0, 1, 0, 1, last, HOTBAR_HEIGHT - 2);
        slice(last, 1, HOTBAR_WIDTH - 21, 1, 21, HOTBAR_HEIGHT - 2);
        if (last > 1) {
          slice(1, 0, 1, 0, last - 1, 1);
          slice(1, HOTBAR_HEIGHT - 1, 1, HOTBAR_HEIGHT - 1, last - 1, 1);
        }
        slice(last, 0, HOTBAR_WIDTH - 21, 0, SLOT, 1);
        slice(last, HOTBAR_HEIGHT - 1, HOTBAR_WIDTH - 21, HOTBAR_HEIGHT - 1, SLOT, 1);
        slice(1, 1, 0, 0, 1, 1);
        slice(right - 1, 1, HOTBAR_WIDTH - 1, 0, 1, 1);
        slice(1, HOTBAR_HEIGHT - 2, 0, HOTBAR_HEIGHT - 1, 1, 1);
        slice(right - 1, HOTBAR_HEIGHT - 2, HOTBAR_WIDTH - 1, HOTBAR_HEIGHT - 1, 1, 1);
      } else {
        slice(0, 0, 0, 0, last, HOTBAR_HEIGHT);
        slice(last, 0, HOTBAR_WIDTH - 21, 0, 21, HOTBAR_HEIGHT);
      }
    } finally {
      Gfx.pop();
    }
  }

  private static void slice(int x, int y, int u, int v, int w, int h) {
    Gfx.texturedQuad(x, y, w, h, u / (float) TEXTURE_SIZE, v / (float) TEXTURE_SIZE,
        (u + w) / (float) TEXTURE_SIZE, (v + h) / (float) TEXTURE_SIZE, 0xFFFFFFFF);
  }

  void drawEmpty(int slot, int x, int y) {
    if (slot > 0) Gfx.texture(EMPTY[slot], x, y, 16, 16, 0xFFFFFFFF);
  }

  void drawWarning(float x, float y) {
    for (int row = 0; row < 6; row++) {
      int width = 3 + row / 2 * 2;
      float start = x + (7 - width) / 2f;
      Draw.rect(start + 1, y + row + 1, start + width + 1, y + row + 2, 0xFF3F1A1A);
      Draw.rect(start, y + row, start + width, y + row + 1, 0xFFFF6B6B);
    }
    Draw.rect(x + 3, y + 1, x + 4, y + 3, 0xFF3F1A1A);
    Draw.rect(x + 3, y + 4, x + 4, y + 5, 0xFF3F1A1A);
  }

  private static ResourceLocation empty(String slot) {
    return new ResourceLocation("textures/items/empty_armor_slot_" + slot + ".png");
  }
}
