package dev.sui.hud;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.ScaledResolution;

/**
 * The box of a module, placed by its own anchor and offset.
 */
final class NativeHudElement implements HudElement {
  private final AbstractHudModule module;

  /**
   * The pointer's position minus the box's offset when a drag started.
   */
  private float grabX, grabY;
  private boolean moved;
  private LayoutMath.Resize grab;
  private float pressX, pressY, originalX, originalY, originalScale;
  private boolean compact;

  private void rememberPlacement(float pixelX, float pixelY) {
    pressX = pixelX;
    pressY = pixelY;
    originalX = module.offsetX();
    originalY = module.offsetY();
    originalScale = module.scale();
  }

  NativeHudElement(AbstractHudModule module) {
    this.module = module;
  }

  private static HudSpace space() {
    return HudManager.space(new ScaledResolution(Minecraft.getMinecraft()));
  }

  private float[] b() {
    return module.editorBounds(space());
  }

  public String name() { return module.name(); }
  public boolean enabled() { return module.enabled(); }
  public void enabled(boolean on) { module.enabled(on); }
  public float x() { return b()[0]; }
  public float y() { return b()[1]; }
  public float width() { return b()[2]; }
  public float height() { return b()[3]; }

  public float scale() { return module.scale(); }
  public void scale(float value) { module.scale(value); }
  public void stepScale(boolean up) { module.stepScale(space(), up); }
  public float drawScale() { return module.scale(); }
  public boolean locked() { return module.layoutLocked(); }

  public void dragStart(float pixelX, float pixelY) {
    HudSpace space = space();
    rememberPlacement(pixelX, pixelY);
    LayoutMath.Box box = module.box(space);
    grabX = space.units(pixelX) - box.offsetX;
    grabY = space.units(pixelY) - box.offsetY;
    moved = false;
  }

  public void dragTo(float pixelX, float pixelY, boolean snap, List<HudElement> all) {
    HudSpace space = space();
    if (pixelX == pressX && pixelY == pressY) {
      if (moved) module.offset(originalX, originalY);
      return;
    }
    float x = space.units(pixelX), y = space.units(pixelY);
    LayoutMath.Box box = module.box(space);
    float wantX = x - grabX, wantY = y - grabY;
    if (!moved) {
      if (wantX == box.offsetX && wantY == box.offsetY) return;
      moved = true;
    }
    List<LayoutMath.Box> boxes = new ArrayList<LayoutMath.Box>();
    for (HudElement other : all) {
      AbstractHudModule m = other.module();
      if (m != null) boxes.add(m == module ? box : m.box(space));
    }
    LayoutMath.drag(box, wantX, wantY, space.editorWidth(), space.editorHeight(), snap ? LayoutMath.region(x, y, space.width, space.height) : null, boxes);
    module.offset(box.offsetX, box.offsetY);
  }

  public void dragEnd() {
    module.reanchor(space());
  }

  public boolean nudge(float dx, float dy) {
    HudSpace space = space();
    LayoutMath.Box box = module.box(space);
    if (!LayoutMath.nudge(box, dx, dy, space.editorWidth(), space.editorHeight())) return false;
    module.offset(box.offsetX, box.offsetY);
    return true;
  }

  public LayoutMath.Grips grips() {
    HudSpace space = space();
    return new LayoutMath.Grips(module.box(space), space);
  }

  public int activeGrip() { return grab == null ? -1 : grab.corner; }

  public boolean handleGrab(float pixelX, float pixelY) {
    HudSpace space = space();
    LayoutMath.Box box = module.box(space);
    if (box.w() <= 0 || box.h() <= 0) return false;
    int corner = new LayoutMath.Grips(box, space).hit(pixelX, pixelY);
    if (corner < 0) return false;
    rememberPlacement(pixelX, pixelY);
    compact = box.width != module.width();
    grab = new LayoutMath.Resize(box, space, corner, pixelX, pixelY, originalScale);
    return true;
  }

  public void handlePull(float pixelX, float pixelY) {
    if (grab == null) return;
    module.scale(grab.scaleAt(pixelX, pixelY));
    // a cropped compass must stay centered between its neighbors while its scale changes
    if (compact || module.scale() == originalScale) {
      module.offset(originalX, originalY);
      return;
    }
    LayoutMath.Box box = module.box(space());
    grab.place(box, module.scale());
    module.offset(box.offsetX, box.offsetY);
  }

  public void handleRelease() { grab = null; }

  public boolean hudVisible() { return module.hudVisible(); }
  public void hudVisible(boolean visible) { module.hudVisible(visible); }
  public void resetLayout() { module.resetLayout(); }
  public AbstractHudModule module() { return module; }
}
