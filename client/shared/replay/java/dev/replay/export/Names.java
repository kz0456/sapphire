package dev.replay.export;

import com.sun.jna.Function;
import com.sun.jna.Native;
import com.sun.jna.Platform;
import dev.replay.api.ExportSettings;
import dev.replay.api.Project;
import dev.replay.engine.EngineContext;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.FileSystemException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Decides where a finished video goes. Nothing is ever overwritten.
 */
final class Names {
  private static final String RESERVED = "(?i)(con|prn|aux|nul|com[0-9]|lpt[0-9])(\\..*)?";

  private Names() {}

  private static File own;
  private static boolean asked;

  /**
   * Returns Sapphire's folder among the player's videos, or null if there is none or the system protects it from the game.
   */
  private static synchronized File videos() {
    if (asked) return own;
    asked = true;
    try {
      File all = Platform.isWindows() ? windowsVideos() : linuxVideos();
      if (all == null) return null;
      File folder = new File(all, "Sapphire");
      Files.createDirectories(folder.toPath());
      Files.delete(Files.createTempFile(folder.toPath(), "Sapphire", ".part"));
      own = folder;
    } catch (IOException | RuntimeException | LinkageError e) {
      // not allowed
    }
    return own;
  }

  private static File windowsVideos() {
    char[] path = new char[260];
    int none = Function.getFunction("shell32", "SHGetFolderPathW").invokeInt(new Object[] {null, 0x0E, null, 0, path});
    return none != 0 || path[0] == 0 ? null : new File(Native.toString(path));
  }

  /**
   * Returns the videos folder of a Linux desktop, which has a translated name on most systems.
   */
  private static File linuxVideos() throws IOException {
    String home = System.getProperty("user.home");
    String config = System.getenv("XDG_CONFIG_HOME");
    Path names = Paths.get(config != null && config.startsWith("/") ? config : home + "/.config", "user-dirs.dirs");
    if (Files.isRegularFile(names)) {
      Matcher line = Pattern.compile("(?m)^\\s*XDG_VIDEOS_DIR=\"(.+?)/?\"").matcher(new String(Files.readAllBytes(names), StandardCharsets.UTF_8));
      if (line.find()) {
        String path = line.group(1).replace("$HOME", home);
        // a desktop without a videos folder points this at the home folder itself
        if (path.startsWith("/") && !path.equals(home)) return new File(path);
      }
    }
    return new File(home, "Videos");
  }

  static File folder(EngineContext context) {
    String chosen = context.settings().exportFolder.trim();
    if (chosen.isEmpty()) {
      File videos = videos();
      return videos != null ? videos : new File(context.folder(), "videos");
    }
    File folder = new File(chosen);
    return folder.isAbsolute() ? folder : new File(context.folder().getAbsoluteFile().getParentFile(), chosen);
  }

  static File target(EngineContext context, Project project, ExportSettings settings) throws IOException {
    String suffix = "." + settings.container.name().toLowerCase(Locale.ROOT);
    File file = settings.file;
    if (file == null) file = new File(folder(context), clean(project.name) + suffix);
    else if (!file.getName().toLowerCase(Locale.ROOT).endsWith(suffix)) file = new File(file.getPath() + suffix);
    file = file.getAbsoluteFile();
    Files.createDirectories(file.getParentFile().toPath());
    return file;
  }

  static String clean(String name) {
    String clean = name.replaceAll("[<>:\"/\\\\|?*\\x00-\\x1f\\x7f]", "").trim().replaceAll("[. ]+$", "");
    if (clean.isEmpty()) return "Clip";
    return clean.matches(RESERVED) ? "_" + clean : clean;
  }

  /**
   * Give a finished file its name, adding a number if it is taken.
   */
  static File move(File part, File target) throws IOException {
    String name = target.getName();
    int dot = name.lastIndexOf('.');
    int tries = 0;
    for (int i = 1;; i++) {
      File free = i == 1 ? target : new File(target.getParentFile(), name.substring(0, dot) + " " + i + name.substring(dot));
      if (free.exists()) continue;
      try {
        Files.move(part.toPath(), free.toPath());
        return free;
      } catch (FileAlreadyExistsException e) {
        // another game was faster
      } catch (FileSystemException e) {
        // a virus scanner can hold a new file for a moment
        if (++tries > 40 || !part.exists()) throw e;
        i--;
        try {
          Thread.sleep(50);
        } catch (InterruptedException stop) {
          throw e;
        }
      }
    }
  }
}
