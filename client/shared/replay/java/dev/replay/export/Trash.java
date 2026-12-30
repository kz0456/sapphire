package dev.replay.export;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.channels.FileLock;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.function.ToLongFunction;

/**
 * The working folder of one export.
 *
 * <p>It is removed with the job. If the game crashed, it is removed before the next one.
 */
final class Trash {
  private static final String PREFIX = "export-";

  /**
   * Returns the free space around a file. Replaced by tests to simulate a small disk.
   */
  static ToLongFunction<File> free = File::getUsableSpace;

  final File folder;
  private final RandomAccessFile lockFile;

  /**
   * Create a folder.
   *
   * <p>It is locked while this game uses it, as two games can export at once.
   */
  Trash(File replays) throws IOException {
    File parent = parent(replays);
    Files.createDirectories(parent.toPath());
    folder = Files.createTempDirectory(parent.toPath(), PREFIX).toFile();
    lockFile = new RandomAccessFile(new File(folder, "lock"), "rw");
    lockFile.getChannel().tryLock();
  }

  private static File parent(File replays) {
    return new File(replays, "tmp");
  }

  /**
   * Remember an unfinished file elsewhere which has to be deleted too.
   */
  void also(File part) throws IOException {
    Files.write(new File(folder, "part").toPath(), part.getAbsolutePath().getBytes(StandardCharsets.UTF_8));
  }

  void delete() {
    try {
      lockFile.close();
    } catch (IOException e) {
      // the folder is deleted anyway
    }
    delete(folder);
  }

  /**
   * Remove what is left of exports whose game is gone.
   */
  static void sweep(File replays) {
    File[] folders = parent(replays).listFiles((dir, name) -> name.startsWith(PREFIX));
    if (folders == null) return;
    for (File folder : folders) {
      File lock = new File(folder, "lock");
      // it is being created
      if (!lock.exists() && System.currentTimeMillis() - folder.lastModified() < 60_000) continue;
      if (lock.exists()) {
        try (RandomAccessFile file = new RandomAccessFile(lock, "rw"); FileLock held = file.getChannel().tryLock()) {
          if (held == null) continue;
        } catch (IOException | RuntimeException e) {
          // it is in use
          continue;
        }
      }
      try {
        File part = new File(folder, "part");
        if (part.exists()) {
          File file = new File(new String(Files.readAllBytes(part.toPath()), StandardCharsets.UTF_8));
          if (file.getName().endsWith(".part")) file.delete();
        }
      } catch (IOException e) {
        // only delete the folder in this case
      }
      delete(folder);
    }
  }

  /**
   * Delete a file.
   *
   * <p>This is tried again, as a program that just ended can hold its files for a moment.
   */
  static void delete(File file) {
    File[] inside = Files.isSymbolicLink(file.toPath()) ? null : file.listFiles();
    if (inside != null) for (File f : inside) delete(f);
    for (int i = 0; i < 20 && file.exists() && !file.delete(); i++) {
      try {
        Thread.sleep(25);
      } catch (InterruptedException e) {
        Thread.currentThread().interrupt();
        return;
      }
    }
  }
}
