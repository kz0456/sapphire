package dev.replay.api;

import java.util.ArrayList;
import java.util.List;

/**
 * The undo history of immutable projects, with at most 200 steps.
 */
public final class History {
  private static final int STEPS = 200;
  private static final long MERGE_NANOS = 1_000_000_000L;

  private final List<Project> states = new ArrayList<>();
  private int at;
  private String topKey;
  private long topNanos;

  public History(Project start) {
    states.add(start);
  }

  public Project now() {
    return states.get(at);
  }

  /**
   * Add a step, unless the project did not change.
   *
   * @param mergeKey Replaces the top step if it has the same key and is less than a second old. Used while dragging.
   *     Can be null.
   */
  public void push(Project next, String mergeKey) {
    push(next, mergeKey, System.nanoTime());
  }

  void push(Project next, String mergeKey, long nanos) {
    boolean merge = mergeKey != null && mergeKey.equals(topKey) && nanos - topNanos <= MERGE_NANOS;
    if (merge) topNanos = nanos;
    if (next == null || next.equals(now())) return;
    states.subList(at + 1, states.size()).clear();
    if (merge) {
      states.set(at, next);
    } else {
      states.add(next);
      if (states.size() > STEPS + 1) states.remove(0);
      at = states.size() - 1;
    }
    topKey = mergeKey;
    topNanos = nanos;
  }

  /**
   * Rename the project.
   *
   * <p>This does not add a step, and undoing older steps does not bring the old name back.
   */
  public void rename(String name) {
    for (int i = 0; i < states.size(); i++) states.set(i, states.get(i).withName(name));
  }

  public boolean canUndo() {
    return at > 0;
  }

  public boolean canRedo() {
    return at < states.size() - 1;
  }

  /**
   * Returns the project before the last step, or the same one if there is none.
   */
  public Project undo() {
    if (canUndo()) at--;
    topKey = null;
    return now();
  }

  public Project redo() {
    if (canRedo()) at++;
    topKey = null;
    return now();
  }
}
