package dev.replay.ui;

import dev.replay.engine.EngineContext;
import dev.replay.engine.EngineImpl;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/**
 * What Windows does for the screens.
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
        if (there.isFile()) {
          // Explorer splits its own command line, so the quotes belong around the path only
          new ProcessBuilder("explorer.exe", "/select,\"" + there.getPath() + "\"").start();
          return;
        }
        while (there != null && !there.isDirectory()) there = there.getParentFile();
        if (there != null) new ProcessBuilder("explorer.exe", there.getPath()).start();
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
      String out = file.isFile() ? run(COPY, file.getAbsolutePath(), "", "", 20) : null;
      context.post(() -> done.accept(out != null));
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
      String path = run(script, start != null && start.isDirectory() ? start.getAbsolutePath() : "", title, filter, 600);
      context.post(() -> done.accept(path == null || path.trim().isEmpty() ? null : new File(path.trim())));
    });
  }

  /**
   * Run a script.
   *
   * @return What it wrote, or null if it failed.
   */
  private static String run(String script, String file, String title, String filter, int seconds) {
    try {
      ProcessBuilder builder = new ProcessBuilder("powershell.exe", "-NoProfile", "-NonInteractive", "-STA", "-WindowStyle", "Hidden", "-Command",
          "$ErrorActionPreference='Stop'; " + script);
      builder.environment().put("SAPPHIRE_FILE", file);
      builder.environment().put("SAPPHIRE_TITLE", title);
      builder.environment().put("SAPPHIRE_FILTER", filter);
      builder.redirectErrorStream(true);
      Process process = builder.start();
      process.getOutputStream().close();
      ByteArrayOutputStream out = new ByteArrayOutputStream();
      byte[] buffer = new byte[1024];
      try (InputStream in = process.getInputStream()) {
        for (int n; (n = in.read(buffer)) > 0; ) out.write(buffer, 0, n);
      }
      if (!process.waitFor(seconds, TimeUnit.SECONDS)) {
        process.destroy();
        return null;
      }
      String text = new String(out.toByteArray(), StandardCharsets.UTF_8);
      if (process.exitValue() == 0) return text;
      EngineImpl.LOG.warn("Windows refused: {}", text.trim());
    } catch (IOException e) {
      EngineImpl.LOG.warn("Windows refused", e);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
    }
    return null;
  }
}
