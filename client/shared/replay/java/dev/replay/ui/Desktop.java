package dev.replay.ui;

import com.sun.jna.Function;
import com.sun.jna.Platform;
import com.sun.jna.Pointer;
import com.sun.jna.WString;
import dev.sapphire.desktop.LinuxDialogs;
import dev.sapphire.text.T;
import dev.replay.engine.EngineContext;
import dev.replay.engine.EngineImpl;
import dev.sui.sapphire.SystemDialog;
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

  private static final String PICK_FILE = SystemDialog.OWNER + "$d=New-Object Windows.Forms.OpenFileDialog; $d.Title=$env:SAPPHIRE_TITLE; "
      + "$d.Filter=$env:SAPPHIRE_FILTER; if ($env:SAPPHIRE_FILE) {$d.InitialDirectory=$env:SAPPHIRE_FILE}; "
      + "if ($d.ShowDialog($o) -eq 'OK') {[Console]::Write($d.FileName)}; $o.Close()";

  /**
   * The window Explorer itself uses for folders.
   *
   * <p>Windows Forms only offers a small tree, but its dialog for files becomes this one with the right options (0x20 for
   * folders, 0x40 for real ones and 0x800 for ones that exist).
   */
  private static final String PICK_FOLDER = SystemDialog.OWNER + "$f=New-Object Windows.Forms.OpenFileDialog; $f.Title=$env:SAPPHIRE_TITLE; "
      + "if ($env:SAPPHIRE_FILE) {$f.InitialDirectory=$env:SAPPHIRE_FILE}; $n=[Reflection.BindingFlags]'Instance,Public,NonPublic'; "
      + "$t=[Windows.Forms.FileDialog]; $d=[Windows.Forms.OpenFileDialog].GetMethod('CreateVistaDialog',$n).Invoke($f,@()); "
      + "[void]$t.GetMethod('OnBeforeVistaDialog',$n).Invoke($f,@($d)); $i=$t.Assembly.GetType('System.Windows.Forms.FileDialogNative+IFileDialog'); "
      + "$s=$i.GetMethod('SetOptions'); $k=$s.GetParameters()[0].ParameterType; "
      + "$w=[Enum]::ToObject($k,0x860); [void]$s.Invoke($d,@($w)); "
      + "if ($i.GetMethod('Show').Invoke($d,@($o.Handle)) -eq 0) {$r=@($null); [void]$i.GetMethod('GetResult').Invoke($d,$r); "
      + "$m=$t.Assembly.GetType('System.Windows.Forms.FileDialogNative+IShellItem').GetMethod('GetDisplayName'); "
      + "$p=@([Enum]::ToObject($m.GetParameters()[0].ParameterType,0x80058000),$null); [void]$m.Invoke($r[0],$p); [Console]::Write($p[1])}; $o.Close()";

  private static EngineContext context;

  /**
   * Whether a dialog is open. A second one would only hide it.
   */
  private static volatile boolean picking;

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
        boolean windows = Platform.isWindows();
        if (there.isFile() && (windows ? selectWindows(there) : select(there))) return;
        while (there != null && !there.isDirectory()) there = there.getParentFile();
        if (there == null || windows && openWindows(there)) return;
        new ProcessBuilder(windows ? "explorer.exe" : "xdg-open", there.getPath()).start();
      } catch (IOException | RuntimeException | LinkageError e) {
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

  /**
   * Ask the player for a folder to save in.
   *
   * <p>A folder which cannot be written to is not accepted, and the player is asked for another one.
   *
   * @param done Receives the folder, or null if none was chosen.
   */
  public static void pickFolder(String title, File start, Consumer<File> done) {
    pick(PICK_FOLDER, title, "", start, done);
  }

  private static void pick(String script, String title, String filter, File start, Consumer<File> done) {
    if (picking) return;
    picking = true;
    boolean folder = PICK_FOLDER.equals(script);
    String again = T.t("Nothing can be saved in that folder, choose another one");
    later("dialog", () -> {
      File chosen = null;
      try {
        chosen = ask(script, title, filter, start);
        while (folder && chosen != null && !writable(chosen)) chosen = ask(script, again, filter, chosen);
      } finally {
        picking = false;
        File picked = chosen;
        context.post(() -> done.accept(picked));
      }
    });
  }

  private static File ask(String script, String title, String filter, File start) {
    // a folder that was never used does not exist yet
    File near = start == null ? null : start.getAbsoluteFile();
    while (near != null && !near.isDirectory()) near = near.getParentFile();
    String from = near == null ? "" : near.getPath();
    String path = Platform.isWindows() ? run(script, from, title, filter, 600) : LinuxDialogs.pick(PICK_FOLDER.equals(script), title, filter, from);
    return path == null || path.trim().isEmpty() ? null : new File(path.trim());
  }

  private static boolean writable(File folder) {
    try {
      Files.delete(Files.createTempFile(folder.toPath(), "Sapphire", ".part"));
      return true;
    } catch (IOException | RuntimeException e) {
      return false;
    }
  }

  /**
   * Ask Explorer to open the folder with the file selected.
   *
   * <p>Its command line cannot be used, as it opens Documents for a path with a space or a comma.
   */
  private static boolean selectWindows(File file) {
    Function.getFunction("ole32", "CoInitializeEx").invokeInt(new Object[] {null, 2});
    try {
      Pointer item = Function.getFunction("shell32", "ILCreateFromPathW").invokePointer(new Object[] {new WString(file.getPath())});
      if (item == null) return false;
      try {
        return Function.getFunction("shell32", "SHOpenFolderAndSelectItems").invokeInt(new Object[] {item, 0, null, 0}) == 0;
      } finally {
        Function.getFunction("shell32", "ILFree").invoke(new Object[] {item});
      }
    } finally {
      Function.getFunction("ole32", "CoUninitialize").invoke(new Object[0]);
    }
  }

  private static boolean openWindows(File folder) {
    // anything above 32 means that it worked
    Object[] arguments = {null, new WString("open"), new WString(folder.getPath()), null, null, 1};
    return Function.getFunction("shell32", "ShellExecuteW").invokeInt(arguments) > 32;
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
    if (script.startsWith(SystemDialog.OWNER)) SystemDialog.icon(builder.environment());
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
