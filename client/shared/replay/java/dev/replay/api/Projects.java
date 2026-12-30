package dev.replay.api;

import java.util.List;

public interface Projects {
  /**
   * Returns the projects with the newest first.
   */
  List<ProjectInfo> list();
  Job<LoadedProject> load(String name);

  /**
   * Queue the project to be saved.
   *
   * <p>Saving happens off the client thread and is atomic. Only the newest version is written.
   */
  void save(Project project);

  /**
   * Returns the error of the last save, or null if it succeeded.
   */
  ReplayError saveError();

  /**
   * Create a project. A number is added if the name is taken.
   */
  Job<Project> create(String wishedName);
  ReplayError rename(String from, String to);
  ReplayError delete(String name);

  /**
   * Delete a project which was never used, without moving it to the recycle bin.
   */
  void discard(String name);
  Job<Project> copy(String from, String wishedName);

  /**
   * Returns the running export, or null if there is none.
   */
  String last();
  void last(String name);
}
