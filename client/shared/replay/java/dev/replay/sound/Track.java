package dev.replay.sound;

import java.io.BufferedOutputStream;
import java.io.Closeable;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.util.Arrays;

/**
 * One sound file in stereo 32-bit float, written from its start to its end.
 *
 * <p>The end of a clip and the start of the next may overlap, so the newest part stays open. Loud places are turned down
 * softly instead of being cut off.
 */
final class Track implements Closeable {
  private static final int BLOCK = Mixer.RATE / 100;

  /**
   * The loudest sample that is written, which is -1 dB.
   */
  private static final float MOST = 0.891F;

  /**
   * How much louder the sound may get again from one block to the next.
   */
  private static final float RISE = 1.02F;

  private static final float[] SILENCE = new float[BLOCK * 2];

  private final OutputStream out;
  private float[] open = new float[1 << 16];

  /**
   * The sample at the start of {@code open}.
   */
  private long openStart;

  private int openLength;
  private final float[] held = new float[BLOCK * 2];
  private boolean holds;

  /**
   * The gain of the block before, and at the start of the held one.
   */
  private float before = 1, gain = 1;
  private final byte[] bytes = new byte[BLOCK * 8];
  private long written;

  Track(File file) throws IOException {
    out = new BufferedOutputStream(new FileOutputStream(file), 1 << 18);
  }

  /**
   * Add samples to what is there.
   *
   * <p>This must not start before a sample that {@link #done} has closed.
   */
  void add(long at, float[] samples, int frames) {
    int offset = (int) (at - openStart), end = offset + frames;
    if (end * 2 > open.length) open = Arrays.copyOf(open, Math.max(open.length * 2, end * 2));
    for (int i = 0; i < frames * 2; i++) open[offset * 2 + i] += samples[i];
    openLength = Math.max(openLength, end);
  }

  /**
   * Invoked when nothing is added before this sample any more.
   */
  void done(long sample) throws IOException {
    int ready = 0;
    while (openStart + ready + BLOCK <= sample) {
      if (ready < openLength) {
        if ((ready + BLOCK) * 2 > open.length) open = Arrays.copyOf(open, open.length + BLOCK * 2);
        block(open, ready * 2);
      } else {
        block(SILENCE, 0);
      }
      ready += BLOCK;
    }
    if (ready == 0) return;
    int left = Math.max(0, openLength - ready);
    if (left > 0) System.arraycopy(open, ready * 2, open, 0, left * 2);
    Arrays.fill(open, left * 2, openLength * 2, 0);
    openStart += ready;
    openLength = left;
  }

  /**
   * Write a block.
   *
   * <p>Its gain moves from one border to the next, and suits both blocks at a border.
   */
  private void block(float[] from, int at) throws IOException {
    float peak = 0;
    for (int i = 0; i < BLOCK * 2; i++) peak = Math.max(peak, Math.abs(from[at + i]));
    float wanted = peak > MOST ? MOST / peak : 1;
    if (holds) write(Math.min(Math.min(before, wanted), gain * RISE));
    System.arraycopy(from, at, held, 0, BLOCK * 2);
    if (!holds) gain = wanted;
    before = wanted;
    holds = true;
  }

  private void write(float next) throws IOException {
    for (int i = 0; i < BLOCK * 2; i++) {
      float value = held[i] * (gain + (next - gain) * (i / 2) / BLOCK);
      int bits = Float.floatToRawIntBits(value);
      for (int b = 0; b < 4; b++) bytes[i * 4 + b] = (byte) (bits >> 8 * b);
    }
    out.write(bytes);
    written += BLOCK;
    gain = next;
  }

  /**
   * End the file at exactly this length.
   */
  void finish(long length) throws IOException {
    done((length + BLOCK - 1) / BLOCK * BLOCK);
    if (holds) write(Math.min(before, gain));
    out.flush();
    if (written < length) throw new IOException("The sound is too short");
  }

  @Override
  public void close() throws IOException {
    out.close();
  }
}
