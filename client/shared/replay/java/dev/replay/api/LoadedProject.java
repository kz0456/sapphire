package dev.replay.api;

import java.util.List;

public final class LoadedProject extends Value {
  public final Project project;

  /**
   * The ids of the clips whose file is gone.
   *
   * <p>These stay in the project, play as black and can be relinked.
   */
  public final List<Integer> missing;
  public final boolean fromBackup;

  public LoadedProject(Project project, List<Integer> missing, boolean fromBackup) {
    this.project = project;
    this.missing = Limits.list(missing);
    this.fromBackup = fromBackup;
  }

  @Override
  Object[] values() {
    return new Object[] {project, missing, fromBackup};
  }
}
