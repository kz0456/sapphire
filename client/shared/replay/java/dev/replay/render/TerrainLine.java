package dev.replay.render;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Finds out how much terrain in view is not finished.
 *
 * <p>Newer renderers can answer this directly. Otherwise, its F3 line is read, which says how many sections are done and
 * being built. The queue shown there is ignored, as it also counts sections out of view.
 */
public final class TerrainLine {
  private static final Pattern LINE = Pattern.compile("C: \\d+/\\d+,(\\d+) D: -?\\d+, B: (\\d+)");

  private final MethodHandle direct = direct();
  private int compiled = -1;

  private static MethodHandle direct() {
    try {
      return MethodHandles.publicLookup().findStatic(Class.forName("yt.ren.astatine.Native"), "terrainPending",
          MethodType.methodType(int.class));
    } catch (ReflectiveOperationException | LinkageError e) {
      return null;
    }
  }

  /**
   * Returns the number of unfinished sections, or -1 if unknown.
   *
   * <p>Sections finished since the last call count as one, as others may come into view behind them.
   */
  public int pending(String line) {
    if (line == null) return 0;
    if (direct != null) {
      try {
        return (int) direct.invokeExact();
      } catch (Throwable e) {
        // this is an older native library, but the line still answers
      }
    }
    Matcher found = LINE.matcher(line);
    if (!found.find()) return -1;
    int done = Integer.parseInt(found.group(1));
    int building = Integer.parseInt(found.group(2));
    boolean changed = done != compiled;
    compiled = done;
    return building + (changed ? 1 : 0);
  }
}
