package dev.replay.adapter;

import java.util.ArrayList;
import java.util.List;

/**
 * The state of the world, captured on the client thread and encoded on a worker.
 *
 * <p>The parts belong to the version's {@link CaptureAdapter}.
 */
public final class WorldState {
  public int tick;
  public Object parts;

  /**
   * The blocks the client changed before the server did, as {x, y, z, state id}.
   */
  public List<int[]> predicted = new ArrayList<>();
}
