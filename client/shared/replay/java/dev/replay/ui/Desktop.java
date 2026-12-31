package dev.replay.ui;

import com.sun.jna.Platform;
import dev.sapphire.desktop.LinuxDialogs;
import dev.replay.engine.EngineContext;
import dev.replay.engine.EngineImpl;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/**
 * What the system does for the screens.
 *
 * <p>Nothing here blocks the game. Answers arrive on the client thread.
 */
public final class Desktop {
  private static final String COPY = "Set-Clipboard -LiteralPath $env:SAPPHIRE_FILE";

  /**
   * A window without a size which owns the dialog, so that it opens in front of the game.
   */
  private static final String OWNER = "[Console]::OutputEncoding=[Text.Encoding]::UTF8; Add-Type -AssemblyName System.Windows.Forms; "
      + "$o=New-Object Windows.Forms.Form -Property @{TopMost=$true;ShowInTaskbar=$false;Opacity=0;WindowState='Minimized'}; $o.Show(); $o.Activate(); ";
  private static final String PICK_FILE = OWNER + "$d=New-Object Windows.Forms.OpenFileDialog; $d.Title=$env:SAPPHIRE_TITLE; "
      + "$d.Filter=$env:SAPPHIRE_FILTER; if ($env:SAPPHIRE_FILE) {$d.InitialDirectory=$env:SAPPHIRE_FILE}; "
      + "if ($d.ShowDialog($o) -eq 'OK') {[Console]::Write($d.FileName)}; $o.Close()";
  private static final String PICK_FOLDER = OWNER + "$d=New-Object Windows.Forms.FolderBrowserDialog; $d.Description=$env:SAPPHIRE_TITLE; "
      + "if ($env:SAPPHIRE_FILE) {$d.SelectedPath=$env:SAPPHIRE_FILE}; if ($d.ShowDialog($o) -eq 'OK') {[Console]::Write($d.SelectedPath)}; $o.Close()";

  private static EngineContext context;

  private Desktop() {}

  static void use(EngineContext engine) {
    context = engine;
  }

  private static void later(String name, Runnable work) {
    Thread thread = new Thread(work, "Clips " + name);
    thread.setDaemon(true);
    thread.start();
  }

  /**
   * Open the folder with the file selected, or the nearest folder that exists.
   */
  public static void show(File file) {
    if (file == null) return;
    later("folder", () -> {
      try {
        File there = file.getAbsoluteFile();
        if (there.isFile() && !Platform.isWindows()) {
          if (!select(there)) new ProcessBuilder("xdg-open", there.getParent()).start();
          return;
        }
        if (there.isFile()) {
          // Explorer splits its own command line, so the quotes belong around the path only
          new ProcessBuilder("explorer.exe", "/select,\"" + there.getPath() + "\"").start();
          return;
        }
        while (there != null && !there.isDirectory()) there = there.getParentFile();
        if (there != null) new ProcessBuilder(Platform.isWindows() ? "explorer.exe" : "xdg-open", there.getPath()).start();
      } catch (IOException e) {
        EngineImpl.LOG.warn("Could not open the folder", e);
      }
    });
  }

  /**
   * Open a folder, creating it if it does not exist yet.
   */
  static void open(File folder) {
    folder.mkdirs();
    show(folder);
  }

  /**
   * Put the file itself on the clipboard, to paste it into a chat or a folder.
   */
  public static void copy(File file, Consumer<Boolean> done) {
    later("copy", () -> {
      boolean copied = file.isFile() && (Platform.isWindows() ? run(COPY, file.getAbsolutePath(), "", "", 20) != null : copyLinux(file));
      context.post(() -> done.accept(copied));
    });
  }

  /**
   * Ask the player for a file.
   *
   * @param done Receives the file, or null if none was chosen.
   */
  public static void pickFile(String title, String filter, File start, Consumer<File> done) {
    pick(PICK_FILE, title, filter, start, done);
  }

  public static void pickFolder(String title, File start, Consumer<File> done) {
    pick(PICK_FOLDER, title, "", start, done);
  }

  private static void pick(String script, String title, String filter, File start, Consumer<File> done) {
    later("dialog", () -> {
      String folder = start != null && start.isDirectory() ? start.getAbsolutePath() : "";
      String path = Platform.isWindows() ? run(script, folder, title, filter, 600) : LinuxDialogs.pick(PICK_FOLDER.equals(script), title, filter, folder);
      context.post(() -> done.accept(path == null || path.trim().isEmpty() ? null : new File(path.trim())));
    });
  }

  /**
   * Ask the file manager of a Linux desktop to open the folder with the file selected.
   */
  private static boolean select(File file) {
    // gdbus reads this as an array written in its own notation
    String uri = file.toPath().toUri().toString().replace("\\", "\\\\").replace("'", "\\'");
    return execute(Arrays.asList("gdbus", "call", "--session", "--dest", "org.freedesktop.FileManager1", "--object-path", "/org/freedesktop/FileManager1",
        "--method", "org.freedesktop.FileManager1.ShowItems", "['" + uri + "']", ""), 10) != null;
  }

  /**
   * Copy a file with wl-copy on Wayland or xclip on X11, trying the other when one is missing.
   */
  private static boolean copyLinux(File file) {
    boolean wayland = System.getenv("WAYLAND_DISPLAY") != null;
    File list = null;
    try {
      list = File.createTempFile("sapphire-copy-", ".txt");
      Files.write(list.toPath(), (file.toPath().toUri() + "\r\n").getBytes(StandardCharsets.UTF_8));
      for (int attempt = 0; attempt < 2; attempt++) {
        ProcessBuilder builder = (attempt == 0) == wayland
            ? new ProcessBuilder("wl-copy", "--type", "text/uri-list")
            : new ProcessBuilder("xclip", "-selection", "clipboard", "-t", "text/uri-list", "-i");
        // the tool keeps running to serve the clipboard, so it must not hold a pipe of the game
        File nowhere = new File("/dev/null");
        builder.redirectInput(list).redirectOutput(nowhere).redirectError(nowhere);
        try {
          Process process = builder.start();
          if (!process.waitFor(10, TimeUnit.SECONDS) || process.exitValue() == 0) return true;
        } catch (IOException missing) {
          // this tool is not installed, try the other one
        }
      }
    } catch (IOException e) {
      EngineImpl.LOG.warn("Could not copy the file", e);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
    } finally {
      if (list != null) list.delete();
    }
    return false;
  }

  private static String read(InputStream from) throws IOException {
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    byte[] buffer = new byte[1024];
    try (InputStream in = from) {
      for (int n; (n = in.read(buffer)) > 0; ) out.write(buffer, 0, n);
    }
    return new String(out.toByteArray(), StandardCharsets.UTF_8);
  }

  /**
   * Run a PowerShell script.
   *
   * @return What it wrote, or null if it failed.
   */
  private static String run(String script, String file, String title, String filter, int seconds) {
    ProcessBuilder builder = new ProcessBuilder("powershell.exe", "-NoProfile", "-NonInteractive", "-STA", "-WindowStyle", "Hidden", "-Command",
        "$ErrorActionPreference='Stop'; " + script);
    builder.environment().put("SAPPHIRE_FILE", file);
    builder.environment().put("SAPPHIRE_TITLE", title);
    builder.environment().put("SAPPHIRE_FILTER", filter);
    return execute(builder, seconds);
  }

  private static String execute(List<String> command, int seconds) {
    return execute(new ProcessBuilder(command), seconds);
  }

  /**
   * Run a program.
   *
   * @return What it wrote, or null if it failed.
   */
  private static String execute(ProcessBuilder builder, int seconds) {
    try {
      builder.redirectErrorStream(true);
      Process process = builder.start();
      process.getOutputStream().close();
      String text = read(process.getInputStream());
      if (!process.waitFor(seconds, TimeUnit.SECONDS)) {
        process.destroy();
        return null;
      }
      if (process.exitValue() == 0) return text;
      EngineImpl.LOG.warn("The system refused: {}", text.trim());
    } catch (IOException e) {
      EngineImpl.LOG.warn("The system refused", e);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
    }
    return null;
  }
}
