package dev.replay.export;

import dev.replay.render.PixelReader;
import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

/**
 * Passes finished pictures to ffmpeg, or to a file for a crossfade, on its own thread.
 */
final class VideoSink {
  private static final class Item {
    final PixelReader.Slot slot;

    /**
     * The file to write to, or null for ffmpeg.
     */
    final File file;
    final int index;

    Item(PixelReader.Slot slot, File file, int index) {
      this.slot = slot;
      this.file = file;
      this.index = index;
    }
  }

  private static final Item END = new Item(null, null, 0);

  private final Process process;
  private final Ffmpeg.Tail err;
  private final BlockingQueue<Item> queue = new LinkedBlockingQueue<>();
  private final BlockingQueue<PixelReader.Slot> written = new LinkedBlockingQueue<>();
  private final byte[] piece = new byte[1 << 20];
  private final Thread thread;
  private RandomAccessFile file;
  private File fileName;

  /**
   * The amount of pictures in the files for crossfades so far.
   */
  private volatile int kept;
  private volatile String error;
  private volatile boolean ended;

  VideoSink(List<String> command) throws IOException {
    process = Ffmpeg.start(command);
    err = new Ffmpeg.Tail(process.getErrorStream(), null);
    new Ffmpeg.Tail(process.getInputStream(), null);
    thread = new Thread(this::write, "Replay video writer");
    thread.setDaemon(true);
    thread.start();
  }

  /**
   * Queue a picture. The slot is given back through {@link #returned}.
   *
   * @param file The file to write to, or null for the next picture of the video.
   */
  void add(PixelReader.Slot slot, File file, int index) {
    queue.add(new Item(slot, file, index));
  }

  /**
   * Returns a slot that was written, or null after this time.
   */
  PixelReader.Slot returned(long waitMillis) throws InterruptedException {
    return written.poll(waitMillis, TimeUnit.MILLISECONDS);
  }

  int kept() {
    return kept;
  }

  /**
   * Finish the file, as there are no more pictures.
   */
  void end() {
    queue.add(END);
  }

  /**
   * Whether ffmpeg has finished the file or failed.
   */
  boolean ended() {
    return ended;
  }

  /**
   * Returns what went wrong, or null.
   */
  String failed() {
    return error;
  }

  /**
   * End ffmpeg.
   *
   * <p>Can be called on any thread.
   */
  void kill() {
    error = error == null ? "stopped" : error;
    thread.interrupt();
    Ffmpeg.kill(process);
    try {
      thread.join(2000);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
    }
  }

  private void write() {
    try (OutputStream out = process.getOutputStream()) {
      for (Item item; (item = queue.take()) != END;) {
        ByteBuffer pixels = item.slot.pixels;
        if (item.file != null) open(item.file, (long) item.index * pixels.remaining());
        while (pixels.hasRemaining()) {
          int n = Math.min(piece.length, pixels.remaining());
          pixels.get(piece, 0, n);
          if (item.file == null) out.write(piece, 0, n);
          else file.write(piece, 0, n);
        }
        if (item.file != null) kept++;
        written.add(item.slot);
      }
    } catch (InterruptedException e) {
      // it was killed
    } catch (IOException e) {
      if (error == null) error = e.toString();
    }
    try {
      if (file != null) file.close();
      // the pipe breaks before the reason is known, as ffmpeg only prints it at its end
      if (error != null && !process.waitFor(5, TimeUnit.SECONDS)) process.destroyForcibly();
      int exit = process.waitFor();
      String text = err.text();
      if (exit != 0 || error != null) error = "exit code " + exit + (text.isEmpty() ? ", " + error : ": " + text);
    } catch (InterruptedException | IOException e) {
      if (error == null) error = e.toString();
    }
    Ffmpeg.ended(process);
    ended = true;
  }

  private void open(File wanted, long at) throws IOException {
    if (!wanted.equals(fileName)) {
      if (file != null) file.close();
      file = new RandomAccessFile(wanted, "rw");
      fileName = wanted;
    }
    file.seek(at);
  }
}
