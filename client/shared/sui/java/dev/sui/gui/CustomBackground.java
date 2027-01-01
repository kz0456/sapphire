package dev.sui.gui;

import dev.sapphire.desktop.LinuxDialogs;
import dev.sapphire.text.T;
import dev.sui.Sui;
import dev.sui.config.GlobalOptions;
import dev.sui.sapphire.SystemDialog;
import dev.sui.feature.clips.ClipsModule;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.function.Consumer;
import java.util.function.DoubleSupplier;
import net.minecraft.client.Minecraft;

/**
 * Manages the player's own menu background, which is a picture, GIF or video.
 *
 * <p>A file is tried first, then copied into Sapphire's folder. A file that cannot be shown changes nothing, and moving
 * the original does not matter.
 *
 * <p>Must be used from the client thread unless stated otherwise.
 */
public final class CustomBackground {
  private static final List<String> PICTURES = Arrays.asList("png", "jpg", "jpeg", "jfif", "bmp", "gif");
  private static final List<String> VIDEOS = Arrays.asList("mp4", "webm", "mov", "mkv", "avi", "m4v");
  private static final boolean LINUX = System.getProperty("os.name", "").startsWith("Linux");
  private static final String PREFIX = "custom-", STILL = ".still.png", PART = ".part";

  /**
   * How long a failure is shown, in nanoseconds.
   */
  private static final long FAILURE = 6_000_000_000L;

  private static final String PICK = SystemDialog.OWNER + "$d=New-Object Windows.Forms.OpenFileDialog; $d.Title=$env:SAPPHIRE_TITLE; "
      + "$d.Filter=$env:SAPPHIRE_FILTER; if ($d.ShowDialog($o) -eq 'OK') {[Console]::Write($d.FileName)}; $o.Close()";
  private static final String ASK = SystemDialog.OWNER + "[Console]::Write([Windows.Forms.MessageBox]::Show($o,$env:SAPPHIRE_TITLE,'Sapphire','YesNo','Question')); $o.Close()";

  private static final ConcurrentLinkedQueue<Runnable> LATER = new ConcurrentLinkedQueue<>();
  private static MenuMedia media;
  private static boolean searched, busy;
  private static String status;
  private static DoubleSupplier progress;

  /**
   * When the status is hidden, or 0 if it stays.
   */
  private static long until;
  private static int version;

  private CustomBackground() {}

  /**
   * Applies what the worker threads left for the client thread. Called once per game loop.
   */
  public static void frame() {
    if (until != 0 && System.nanoTime() - until > 0) say(null);
    for (Runnable task; (task = LATER.poll()) != null; ) {
      try { task.run(); } catch (Throwable error) {
        Sui.reportOnce("menu background", error);
        fail("Can't open that file");
      }
    }
  }

  /**
   * Returns the current status for the title screen, or null.
   */
  public static String status() {
    if (status == null || progress == null) return status;
    double done = progress.getAsDouble();
    return done < 0 ? status : T.t(status) + " " + (int) (done * 100) + "%";
  }

  /**
   * Returns the status without its progress, for a settings row.
   */
  public static String shortStatus() { return status; }

  /**
   * Returns a number which is incremented with every change a settings row shows.
   */
  public static int version() { return version; }

  /**
   * Whether the player has a background of their own to return to.
   */
  public static boolean stored() {
    if (!searched) {
      searched = true;
      String[] names = folder().list();
      String newest = null;
      if (names != null)
        for (String name : names)
          if (name.startsWith(PREFIX) && !name.endsWith(STILL) && !name.endsWith(PART) && (newest == null || name.compareTo(newest) > 0)) newest = name;
      if (newest != null) media = open(newest);
    }
    return media != null;
  }

  /**
   * Returns the background to draw, or null when there is none or it cannot be read.
   */
  static MenuMedia media() {
    if (!stored() || media.failed()) return null;
    if (media.freed()) media = open(media.file.getName());
    return media;
  }

  private static MenuMedia open(String name) {
    File still = new File(folder(), name + STILL);
    MenuMedia next = new MenuMedia(new File(folder(), name), VIDEOS.contains(MenuMedia.extension(new File(name))) ? still : null);
    next.place = BackgroundPlace.read(GlobalOptions.menuBackgroundPlace);
    return next;
  }

  /**
   * Saves where the player moved the background to.
   */
  static void keepPlace() {
    if (media == null) return;
    String place = media.place.write();
    if (place.equals(GlobalOptions.menuBackgroundPlace)) return;
    GlobalOptions.menuBackgroundPlace = place;
    MenuBackground.save();
  }

  /**
   * Let the player pick a file and use it as the background.
   */
  public static void pick() {
    if (busy) return;
    busy = true;
    say(null);
    StringBuilder filter = new StringBuilder(T.t("Pictures, GIFs and videos")).append('|');
    for (String type : PICTURES) filter.append("*.").append(type).append(';');
    if (ClipsModule.host() != null) for (String type : VIDEOS) filter.append("*.").append(type).append(';');
    filter.setLength(filter.length() - 1);
    String title = T.t("Choose a background");
    work(() -> {
      String path = LINUX ? LinuxDialogs.pick(false, title, filter.toString(), "") : windows(PICK, title, filter.toString());
      LATER.add(() -> {
        if (path == null) fail("The file picker didn't open");
        else if (path.trim().isEmpty()) busy = false;
        else chosen(new File(path.trim()));
      });
    });
  }

  private static void chosen(File file) {
    String type = MenuMedia.extension(file);
    say("Loading background");
    if (PICTURES.contains(type)) bring(file, null);
    else if (VIDEOS.contains(type) && ClipsModule.host() != null) ffmpeg(found -> {
      if (found != null) bring(file, found);
      else offer(file);
    });
    else fail("Can't open that file");
  }

  /**
   * Provides the player's ffmpeg, or null.
   */
  static void ffmpeg(Consumer<File> done) {
    ClipsModule.Host host = ClipsModule.host();
    if (host == null) done.accept(null);
    else host.findFfmpeg(done);
  }

  /**
   * Asks once before fetching the ffmpeg Clips uses, as videos are played with it.
   */
  private static void offer(File file) {
    String offer = ClipsModule.host().ffmpegOffer();
    if (offer == null) {
      fail("Videos need ffmpeg");
      return;
    }
    String question = T.f("Videos need ffmpeg, a free program (%s). Download it once?", offer);
    work(() -> {
      boolean agreed = LINUX ? Boolean.TRUE.equals(LinuxDialogs.ask("Sapphire", question)) : String.valueOf(windows(ASK, question, "")).contains("Yes");
      LATER.add(() -> {
        if (!agreed) {
          say(null);
          busy = false;
          return;
        }
        say("Downloading ffmpeg");
        progress = ClipsModule.host().downloadFfmpeg(found -> {
          if (found == null) fail("ffmpeg could not be downloaded");
          else {
            say("Loading background");
            bring(file, found);
          }
        });
      });
    });
  }

  /**
   * Tries a file, copies it and shows it. The current background stays until all of that worked.
   */
  private static void bring(File file, File ffmpeg) {
    File folder = folder();
    String name = PREFIX + System.currentTimeMillis() + "." + MenuMedia.extension(file);
    work(() -> {
      File part = new File(folder, name + PART), to = new File(folder, name), still = new File(folder, name + STILL);
      try {
        Files.createDirectories(folder.toPath());
        if (ffmpeg != null) MenuMedia.still(ffmpeg, file, still);
        MenuMedia next = new MenuMedia(to, ffmpeg == null ? null : still);
        Files.copy(file.toPath(), part.toPath(), StandardCopyOption.REPLACE_EXISTING);
        Files.move(part.toPath(), to.toPath(), StandardCopyOption.REPLACE_EXISTING);
        next.load();
        LATER.add(() -> {
          media = next;
          searched = true;
          busy = false;
          GlobalOptions.menuBackgroundPlace = next.place.write();
          MenuBackground.chooseCustom();
          say(null);
          work(() -> clean(folder, name));
        });
      } catch (Throwable error) {
        part.delete();
        to.delete();
        still.delete();
        LATER.add(() -> fail("Can't open that file"));
      }
    });
  }

  /**
   * Removes earlier backgrounds. One which is still playing is in use and will be removed next time.
   */
  private static void clean(File folder, String keep) {
    File[] files = folder.listFiles();
    if (files != null) for (File file : files) if (file.getName().startsWith(PREFIX) && !file.getName().startsWith(keep)) file.delete();
  }

  private static void say(String text) {
    status = text;
    progress = null;
    until = 0;
    version++;
  }

  private static void fail(String text) {
    busy = false;
    say(text);
    until = System.nanoTime() + FAILURE;
  }

  private static File folder() {
    String home = System.getProperty("sapphire.home");
    return new File(home == null || home.isEmpty() ? new File(Minecraft.getMinecraft().mcDataDir, "config/sui") : new File(home), "background");
  }

  private static void work(Runnable work) {
    Thread thread = new Thread(work, "Sapphire background");
    thread.setDaemon(true);
    thread.start();
  }

  /**
   * Runs a Windows dialog and returns its output, or null when it did not open. Must be called on a worker thread.
   */
  private static String windows(String script, String title, String filter) {
    try {
      ProcessBuilder builder = new ProcessBuilder("powershell.exe", "-NoProfile", "-NonInteractive", "-STA", "-WindowStyle", "Hidden", "-Command", script);
      SystemDialog.icon(builder.environment());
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
      return process.waitFor() == 0 ? new String(out.toByteArray(), StandardCharsets.UTF_8) : null;
    } catch (IOException refused) {
      return null;
    } catch (InterruptedException stopped) {
      Thread.currentThread().interrupt();
      return null;
    }
  }
}
