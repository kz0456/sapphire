package dev.sapphire.desktop;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;

/**
 * Describes a Linux system for the logs players send.
 */
public final class LinuxSystem {
  private LinuxSystem() {}

  /**
   * Whether the game runs on Linux.
   */
  public static boolean current() {
    return System.getProperty("os.name", "").startsWith("Linux");
  }

  /**
   * Returns the distribution, desktop and display server, such as {@code CachyOS Linux, KDE, wayland}.
   */
  public static String describe() {
    String name = value("/etc/os-release", "PRETTY_NAME", '=');
    if (name.isEmpty()) name = value("/usr/lib/os-release", "PRETTY_NAME", '=');
    return name + ", " + variable("XDG_CURRENT_DESKTOP") + ", " + variable("XDG_SESSION_TYPE");
  }

  /**
   * Returns the name of the processor, or an empty string if it is unknown.
   */
  public static String processor() {
    return value("/proc/cpuinfo", "model name", ':');
  }

  private static String variable(String name) {
    String value = System.getenv(name);
    return value == null || value.isEmpty() ? "unknown" : value;
  }

  private static String value(String file, String key, char separator) {
    try {
      for (String line : Files.readAllLines(Paths.get(file), StandardCharsets.UTF_8)) {
        int split = line.indexOf(separator);
        if (split > 0 && line.substring(0, split).trim().equals(key)) return line.substring(split + 1).replace("\"", "").trim();
      }
    } catch (IOException missing) {
      // containers and small distributions can lack these files
    }
    return "";
  }
}
