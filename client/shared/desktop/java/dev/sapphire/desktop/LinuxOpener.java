package dev.sapphire.desktop;

import java.io.File;
import java.io.IOException;

/**
 * Opens files, folders and web pages with the default programs of a Linux desktop.
 *
 * <p>Java's own {@code Desktop} needs an X server and loads GTK into the game, so it is not used here.
 */
public final class LinuxOpener {
  private LinuxOpener() {}

  /**
   * Open a path or an address.
   *
   * @return Whether this is a Linux system. The caller has to open it in another way if not.
   */
  public static boolean open(String target) throws IOException {
    if (!System.getProperty("os.name", "").startsWith("Linux")) return false;
    File nowhere = new File("/dev/null");
    new ProcessBuilder("xdg-open", target).redirectOutput(nowhere).redirectError(nowhere).start();
    return true;
  }
}
