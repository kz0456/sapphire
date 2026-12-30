package dev.replay.project;

import dev.replay.api.Project;
import dev.replay.api.ReplayError;
import dev.replay.format.FormatException;
import dev.replay.format.SafeFiles;
import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;

/**
 * The projects folder. It holds one JSON file per project and the version before it as .bak.
 */
final class ProjectFiles {
  private static final String END = ".json", BACKUP = ".json.bak";
  private static final Pattern RESERVED = Pattern.compile("(con|prn|aux|nul|conin\\$|conout\\$|com[0-9]|lpt[0-9])(\\..*)?");

  final Path folder;

  ProjectFiles(Path folder) {
    this.folder = folder;
  }

  static final class Read {
    Project project;
    boolean fromBackup;
  }

  /**
   * Returns the name as Windows accepts it for a file, or an empty string if nothing is left.
   */
  static String clean(String wished) {
    StringBuilder name = new StringBuilder();
    for (char c : (wished == null ? "" : wished).toCharArray()) {
      if (c < 32 || c == 127) name.append(' ');
      else if ("<>:\"/\\|?*".indexOf(c) >= 0) name.append('-');
      else name.append(c);
    }
    String text = name.toString().trim();
    if (text.length() > 64) text = text.substring(0, Character.isHighSurrogate(text.charAt(63)) ? 63 : 64);
    while (text.endsWith(".") || text.endsWith(" ")) text = text.substring(0, text.length() - 1);
    return RESERVED.matcher(text.toLowerCase(Locale.ROOT)).matches() ? "_" + text : text;
  }

  Path file(String name) {
    return folder.resolve(name + END);
  }

  Path backup(String name) {
    return folder.resolve(name + BACKUP);
  }

  /**
   * Returns the names of all projects, including those that only have a backup.
   */
  Set<String> names() throws IOException {
    Set<String> names = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
    if (!Files.isDirectory(folder)) return names;
    try (DirectoryStream<Path> files = Files.newDirectoryStream(folder)) {
      for (Path file : files) {
        String name = file.getFileName().toString();
        for (String end : new String[] {END, BACKUP})
          if (name.length() > end.length() && name.toLowerCase(Locale.ROOT).endsWith(end)) names.add(name.substring(0, name.length() - end.length()));
      }
    } catch (java.nio.file.DirectoryIteratorException e) {
      throw e.getCause();
    }
    return names;
  }

  long changed(String name) {
    try {
      Path file = file(name);
      return Files.getLastModifiedTime(Files.exists(file) ? file : backup(name)).toMillis();
    } catch (IOException e) {
      return 0;
    }
  }

  /**
   * Read a file.
   *
   * <p>Its size is checked first, as there is no memory for a file of gigabytes.
   */
  private static byte[] bytes(Path file) throws IOException {
    if (Files.size(file) > ProjectCodec.MAX_BYTES) throw new FormatException(ReplayError.Code.PROJECT_DAMAGED, "too large", 0);
    return Files.readAllBytes(file);
  }

  Read read(String name) throws IOException {
    boolean main = Files.exists(file(name)), backup = Files.exists(backup(name));
    if (!main && !backup) throw new FormatException(ReplayError.Code.FILE_MISSING, name, 0);
    Read read = new Read();
    IOException why = null;
    if (main) {
      try {
        read.project = ProjectCodec.read(name, bytes(file(name)));
        return read;
      } catch (FormatException e) {
        if (e.code == ReplayError.Code.NEWER_FORMAT) throw e;
        why = e;
      }
    }
    try {
      read.project = ProjectCodec.read(name, bytes(backup(name)));
      read.fromBackup = true;
      return read;
    } catch (FormatException | java.nio.file.NoSuchFileException e) {
      throw new FormatException(ReplayError.Code.PROJECT_DAMAGED, String.valueOf(why == null ? e : why), 0);
    }
  }

  void write(Project project) throws IOException {
    String name = project.name;
    byte[] json = ProjectCodec.write(project);
    if (Files.exists(file(name)) && good(name)) SafeFiles.move(file(name), backup(name));
    SafeFiles.write(file(name), json);
  }

  /**
   * Whether the file is intact.
   *
   * <p>A damaged file must not replace a good backup.
   */
  private boolean good(String name) throws IOException {
    try {
      ProjectCodec.read(name, bytes(file(name)));
      return true;
    } catch (FormatException e) {
      return false;
    }
  }

  /**
   * Rename a project.
   *
   * <p>A newer save may already exist under the new name, in which case the old files are only deleted.
   */
  void rename(String from, String to) throws IOException {
    boolean newer = !from.equalsIgnoreCase(to) && Files.exists(file(to));
    move(file(from), file(to), newer);
    move(backup(from), backup(to), newer && Files.exists(backup(to)));
  }

  private static void move(Path from, Path to, boolean drop) throws IOException {
    if (drop) Files.deleteIfExists(from);
    else if (Files.exists(from)) SafeFiles.move(from, to);
  }
}
