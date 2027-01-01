package dev.replay.library;

import dev.replay.api.LibraryItem.Kind;
import dev.replay.api.SourceId;
import dev.replay.engine.EngineContext;
import dev.replay.engine.EngineImpl;
import dev.replay.format.ReplayReader;
import java.io.File;
import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * The folders of recordings and clips.
 *
 * <p>New files go to the chosen folder, but files which were saved before it was chosen are still found.
 */
final class LibraryFolders {
  static final String END = ".srpl", KEPT = ".bak";

  private final EngineContext context;
  private final LibraryState state;

  LibraryFolders(EngineContext context, LibraryState state) {
    this.context = context;
    this.state = state;
  }

  /**
   * Returns the folder for new files.
   */
  File folder(Kind kind) {
    return places(kind).iterator().next().toFile();
  }

  /**
   * Returns every folder that can have files of this kind, with the one for new files first.
   */
  Set<Path> places(Kind kind) {
    Set<Path> places = new LinkedHashSet<>();
    List<String> chosen = new ArrayList<>();
    chosen.add(context.settings().clipFolder);
    // the usual folder
    chosen.add("");
    chosen.addAll(state.folders());
    for (String one : chosen) {
      Path place = place(kind, one.trim());
      if (place != null) places.add(place);
    }
    return places;
  }

  private Path place(Kind kind, String chosen) {
    File usual = context.folder().getAbsoluteFile();
    try {
      File folder = chosen.isEmpty() ? new File(usual, "clips") : new File(chosen);
      if (!folder.isAbsolute()) folder = new File(usual.getParentFile(), chosen);
      if (kind == Kind.RECORDING) folder = new File(chosen.isEmpty() ? usual : folder, "recordings");
      return folder.toPath().normalize();
    } catch (InvalidPathException e) {
      return null;
    }
  }

  /**
   * Returns what kind of file is saved there, or null if it is not in any of the folders.
   */
  Kind kind(Path file) {
    Path folder = file.toAbsolutePath().normalize().getParent();
    for (Kind kind : Kind.values()) if (places(kind).contains(folder)) return kind;
    return null;
  }

  private List<File> all() {
    List<File> all = new ArrayList<>();
    for (Kind kind : Kind.values()) for (Path place : places(kind)) all.add(place.toFile());
    return all;
  }

  /**
   * Returns the file, or null if it does not exist.
   *
   * <p>Ids also come from projects, so only plain names are accepted.
   */
  File find(SourceId id) {
    if (!plain(id.value)) return null;
    for (File folder : all()) {
      File file = new File(folder, id.value);
      if (file.isFile()) return file;
    }
    return null;
  }

  static boolean plain(String name) {
    if (!name.toLowerCase(Locale.ROOT).endsWith(END)) return false;
    for (char c : name.toCharArray()) if (c < 32 || "<>:\"/\\|?*".indexOf(c) >= 0) return false;
    return true;
  }

  List<Path> files(Kind kind) throws IOException {
    List<Path> found = new ArrayList<>();
    for (Path folder : places(kind)) {
      if (!Files.isDirectory(folder)) continue;
      try (DirectoryStream<Path> files = Files.newDirectoryStream(folder)) {
        for (Path file : files) if (plain(file.getFileName().toString()) && Files.isRegularFile(file)) found.add(file);
      } catch (java.nio.file.DirectoryIteratorException e) {
        throw e.getCause();
      }
    }
    return found;
  }

  /**
   * Returns the originals which repairs of this file left next to it, with the newest last.
   */
  List<Path> kept(Path file) {
    List<Path> found = new ArrayList<>();
    for (int i = 1; ; i++) {
      Path one = file.resolveSibling(file.getFileName() + KEPT + (i == 1 ? "" : String.valueOf(i)));
      if (!Files.exists(one)) return found;
      found.add(one);
    }
  }

  /**
   * Restore originals under their old names.
   *
   * <p>A game that crashed while repairing a file can have left only the original.
   */
  void restore() {
    for (File place : all()) {
      File[] files = place.listFiles((folder, name) -> name.endsWith(END + KEPT));
      if (files != null) for (File file : files) {
        Path real = file.toPath().resolveSibling(file.getName().substring(0, file.getName().length() - KEPT.length()));
        if (Files.exists(real)) continue;
        List<Path> kept = kept(real);
        try {
          Files.move(kept.get(kept.size() - 1), real);
        } catch (IOException | IndexOutOfBoundsException e) {
          EngineImpl.LOG.warn("{} was not put back: {}", real, e.toString());
        }
      }
    }
  }

  /**
   * Delete files which were not finished because the game crashed.
   */
  void dropLeftovers() {
    long old = System.currentTimeMillis() - 3_600_000;
    for (File place : all()) {
      File[] files = place.listFiles((folder, name) -> name.endsWith(END + ".tmp"));
      if (files != null) for (File file : files) if (file.lastModified() < old && !ReplayReader.inUse(file.toPath())) file.delete();
    }
  }

  /**
   * Whether another game is writing a clip with this name.
   */
  private boolean started(String name) {
    for (File folder : all()) if (new File(folder, name + ".tmp").exists()) return true;
    return false;
  }

  /**
   * Returns an unused name from the local time, with a number if the second is taken.
   */
  String unused() {
    String time = new SimpleDateFormat("yyyy-MM-dd_HH.mm.ss", Locale.ROOT).format(new Date());
    String name = time + END;
    for (int i = 2; find(new SourceId(name)) != null || started(name); i++) name = time + "_" + i + END;
    return name;
  }
}
