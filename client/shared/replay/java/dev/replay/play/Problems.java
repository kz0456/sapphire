package dev.replay.play;

import dev.replay.api.ReplayError;
import dev.replay.engine.EngineImpl;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The things that were skipped.
 *
 * <p>Each kind is logged and listed once.
 */
public final class Problems {
  private static final int MOST = 50;

  private final List<ReplayError> list = new ArrayList<>();
  private final Set<String> seen = new HashSet<>();

  public void add(ReplayError.Code code, String what, Throwable why) {
    if (!seen.add(what + (why == null ? "" : why.getClass().getName()))) return;
    EngineImpl.LOG.warn("Replay: {}", what, why);
    if (list.size() >= MOST) list.remove(0);
    list.add(new ReplayError(code, why == null ? what : what + ": " + why, 0));
  }

  List<ReplayError> list() {
    return Collections.unmodifiableList(new ArrayList<>(list));
  }
}
