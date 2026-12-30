package dev.replay.export;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/**
 * An ffmpeg program and everything started from it.
 *
 * <p>Can be used from any thread.
 */
final class Ffmpeg {
  private static final int KEPT_OUTPUT = 64 * 1024;
  private static final Set<Process> RUNNING = ConcurrentHashMap.newKeySet();
  private static boolean hooked;

  static final class Result {
    int exit = -1;
    String out = "";
    String err = "";

    boolean ok() {
      return exit == 0;
    }
  }

  final File file;
  final String version;

  private Ffmpeg(File file, String version) {
    this.file = file;
    this.version = version;
  }

  /**
   * Returns an instance for this file, or null if it is not a working ffmpeg.
   */
  static Ffmpeg check(File file) {
    if (!file.isFile()) return null;
    try {
      Result result = execute(Arrays.asList(file.getPath(), "-version"), 5000, () -> false, null);
      String start = "ffmpeg version ";
      if (!result.ok() || !result.out.startsWith(start)) return null;
      String rest = result.out.substring(start.length());
      return new Ffmpeg(file, rest.substring(0, rest.indexOf(' ') < 0 ? rest.length() : rest.indexOf(' ')).trim());
    } catch (IOException e) {
      return null;
    }
  }

  List<String> command(List<String> arguments) {
    List<String> command = new ArrayList<>();
    command.add(file.getPath());
    command.add("-hide_banner");
    command.addAll(arguments);
    return command;
  }

  /**
   * Run ffmpeg until it ends, the time limit is reached or it should stop.
   *
   * @param limitMillis The time limit, or 0 for none.
   */
  Result run(List<String> arguments, long limitMillis, BooleanSupplier stop, Consumer<String> line) throws IOException {
    List<String> command = command(arguments);
    command.add(2, "-nostdin");
    return execute(command, limitMillis, stop, line);
  }

  private static Result execute(List<String> command, long limitMillis, BooleanSupplier stop, Consumer<String> line)
      throws IOException {
    Process process = start(command);
    Result result = new Result();
    Tail err = new Tail(process.getErrorStream(), null);
    Tail out = new Tail(process.getInputStream(), line);
    try {
      process.getOutputStream().close();
      long end = limitMillis == 0 ? Long.MAX_VALUE : System.currentTimeMillis() + limitMillis;
      while (!process.waitFor(20, TimeUnit.MILLISECONDS))
        if (stop.getAsBoolean() || System.currentTimeMillis() > end) kill(process);
      result.exit = process.exitValue();
    } catch (InterruptedException e) {
      kill(process);
      Thread.currentThread().interrupt();
    } finally {
      ended(process);
    }
    result.out = out.text();
    result.err = err.text();
    return result;
  }

  static Process start(List<String> command) throws IOException {
    ProcessBuilder builder = new ProcessBuilder(command);
    // these would write log files
    builder.environment().remove("FFREPORT");
    synchronized (Ffmpeg.class) {
      if (!hooked) Runtime.getRuntime().addShutdownHook(new Thread(() -> RUNNING.forEach(Process::destroyForcibly)));
      hooked = true;
    }
    Process process = builder.start();
    RUNNING.add(process);
    return process;
  }

  static void ended(Process process) {
    RUNNING.remove(process);
  }

  /**
   * End a process. Returns once it is gone, so its files can be deleted.
   */
  static void kill(Process process) {
    process.destroy();
    try {
      if (!process.waitFor(2, TimeUnit.SECONDS)) process.destroyForcibly().waitFor(2, TimeUnit.SECONDS);
    } catch (InterruptedException e) {
      process.destroyForcibly();
      Thread.currentThread().interrupt();
    }
    ended(process);
  }

  /**
   * Reads a stream of a process on its own thread and keeps the end of it.
   */
  static final class Tail {
    private final ByteArrayOutputStream kept = new ByteArrayOutputStream();
    private final Thread thread;

    Tail(InputStream in, Consumer<String> line) {
      thread = new Thread(() -> read(in, line), "Replay ffmpeg output");
      thread.setDaemon(true);
      thread.start();
    }

    private void read(InputStream in, Consumer<String> line) {
      byte[] buffer = new byte[4096];
      StringBuilder open = new StringBuilder();
      try {
        for (int n; (n = in.read(buffer)) > 0;) {
          synchronized (kept) {
            if (kept.size() + n > 2 * KEPT_OUTPUT) {
              byte[] all = kept.toByteArray();
              kept.reset();
              kept.write(all, all.length - KEPT_OUTPUT, KEPT_OUTPUT);
            }
            kept.write(buffer, 0, n);
          }
          if (line == null) continue;
          open.append(new String(buffer, 0, n, StandardCharsets.UTF_8));
          for (int end; (end = open.indexOf("\n")) >= 0; open.delete(0, end + 1)) line.accept(open.substring(0, end).trim());
        }
      } catch (IOException e) {
        // the process is gone
      }
    }

    String text() {
      try {
        thread.join(2000);
      } catch (InterruptedException e) {
        Thread.currentThread().interrupt();
      }
      synchronized (kept) {
        return new String(kept.toByteArray(), StandardCharsets.UTF_8).trim();
      }
    }
  }

  /**
   * Returns the end of an error text, without the name of the user's folder.
   */
  static String brief(String text) {
    String home = System.getProperty("user.home");
    String clean = home == null || home.isEmpty() ? text : text.replace(home, "~").replace(home.replace('\\', '/'), "~");
    return clean.length() > 1500 ? clean.substring(clean.length() - 1500) : clean;
  }
}
