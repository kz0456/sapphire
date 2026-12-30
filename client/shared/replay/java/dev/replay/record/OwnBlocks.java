package dev.replay.record;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The places where the client changed a block by itself.
 *
 * <p>The recorder's copy of the chunks only knows what the server sent. Must be called on the client thread.
 */
public final class OwnBlocks {
  private static final int MOST = 4096;
  private static final Map<List<Integer>, int[]> changed = new LinkedHashMap<List<Integer>, int[]>() {
    @Override
    protected boolean removeEldestEntry(Map.Entry<List<Integer>, int[]> eldest) {
      return size() > MOST;
    }
  };

  private OwnBlocks() {}

  static void add(int x, int y, int z) {
    changed.put(Arrays.asList(x, y, z), new int[] {x, y, z});
  }

  static void clear() {
    changed.clear();
  }

  public static Iterable<int[]> all() {
    return changed.values();
  }
}
