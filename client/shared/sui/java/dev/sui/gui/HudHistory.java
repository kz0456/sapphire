package dev.sui.gui;

import dev.sui.hud.AbstractHudModule;
import dev.sui.hud.Anchor;
import dev.sui.hud.HudElement;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

/**
 * Handles undo and redo for the HUD editor.
 *
 * <p>Snapshots of the whole layout (anchor, offset, scale, on/off, visible) are taken before each change.
 */
final class HudHistory {
  static final class Entry {
    final AbstractHudModule module;
    final Anchor anchor;
    final float x, y, scale;
    final boolean enabled, visible;

    Entry(AbstractHudModule m) {
      module = m;
      anchor = m.anchor();
      x = m.offsetX();
      y = m.offsetY();
      scale = m.scale();
      enabled = m.userEnabled();
      visible = m.hudVisible();
    }

    void restore() {
      module.anchor(anchor);
      module.offset(x, y);
      module.scale(scale);
      module.enabled(enabled);
      module.hudVisible(visible);
    }
  }

  private static final int LIMIT = 60;
  private final ArrayDeque<List<Entry>> undo = new ArrayDeque<>();
  private final ArrayDeque<List<Entry>> redo = new ArrayDeque<>();

  boolean canUndo() {
    return !undo.isEmpty();
  }

  boolean canRedo() {
    return !redo.isEmpty();
  }

  static List<Entry> take(List<AbstractHudModule> modules) {
    List<Entry> out = new ArrayList<>(modules.size());
    for (AbstractHudModule m : modules) if (m.placeable() && m.rememberEnabled()) out.add(new Entry(m));
    return out;
  }

  /**
   * Stores the current layout. Must be called before a change.
   */
  void push(List<AbstractHudModule> modules) {
    pushSnapshot(take(modules));
  }

  void pushSnapshot(List<Entry> snapshot) {
    undo.push(snapshot);
    if (undo.size() > LIMIT) undo.removeLast();
    redo.clear();
  }

  /**
   * Finishes a drag.
   *
   * <p>A click or a drag back to the starting point must preserve the saved anchor and redo stack.
   */
  boolean finishDrag(List<Entry> before, HudElement dragging, HudElement resizing) {
    if (resizing != null) resizing.handleRelease();
    if (before == null) return false;
    AbstractHudModule target = (dragging != null ? dragging : resizing).module();
    for (Entry e : before) {
      if (e.module != target) continue;
      if (e.x == target.offsetX() && e.y == target.offsetY() && e.scale == target.scale()) return false;
      if (dragging != null) dragging.dragEnd();
      pushSnapshot(before);
      return true;
    }
    return false;
  }

  boolean undo(List<AbstractHudModule> modules) {
    if (undo.isEmpty()) return false;
    redo.push(take(modules));
    for (Entry e : undo.pop()) e.restore();
    return true;
  }

  boolean redo(List<AbstractHudModule> modules) {
    if (redo.isEmpty()) return false;
    undo.push(take(modules));
    for (Entry e : redo.pop()) e.restore();
    return true;
  }

  void clear() {
    undo.clear();
    redo.clear();
  }
}
