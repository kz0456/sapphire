package dev.replay.api;

public interface Player {
  /**
   * Open a project at a timeline tick.
   *
   * <p>Fails with {@code IN_WORLD} while connected.
   */
  Job<PlayerSession> open(Project project, double timelineTick);

  /**
   * Open a whole file as a project with one clip.
   */
  Job<PlayerSession> open(LibraryItem item);

  /**
   * Returns the running export, or null if there is none.
   */
  PlayerSession session();
}
