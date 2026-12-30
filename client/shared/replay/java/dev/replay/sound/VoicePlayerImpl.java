package dev.replay.sound;

import dev.replay.engine.EngineImpl;
import dev.replay.format.ByteReader;
import java.io.IOException;
import java.util.concurrent.LinkedBlockingQueue;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.LineUnavailableException;
import javax.sound.sampled.SourceDataLine;

/**
 * Plays the microphone track in the preview through a line of its own.
 *
 * <p>Nothing is created until somebody speaks.
 */
final class VoicePlayerImpl implements VoicePlayer {
  private static final AudioFormat FORMAT = new AudioFormat(48000, 16, 1, true, false);

  /**
   * How many frames may wait. The rest is left out in fast playback.
   */
  private static final int WAITING = 15;
  private static final byte[] END = {};

  private LinkedBlockingQueue<byte[]> queue;
  private volatile boolean broken;

  @Override
  public void play(byte[] buf, int off, int len, float volume, double rate) {
    if (broken || volume <= 0 || rate <= 0) return;
    short[] pcm = new short[ImaAdpcm.SAMPLES];
    try {
      ByteReader in = new ByteReader(buf, off, len);
      in.varint();
      in.string(1024);
      if (in.u8() != 1 || !new ImaAdpcm().decode(in.data, in.position, in.remaining(), pcm, 0)) return;
    } catch (IOException e) {
      return;
    }
    byte[] out = new byte[pcm.length * 2];
    for (int i = 0; i < pcm.length; i++) {
      int value = Math.max(-32768, Math.min(32767, Math.round(pcm[i] * volume)));
      out[i * 2] = (byte) value;
      out[i * 2 + 1] = (byte) (value >> 8);
    }
    if (queue == null) start();
    if (queue.size() < WAITING) queue.add(out);
  }

  private void start() {
    LinkedBlockingQueue<byte[]> mine = queue = new LinkedBlockingQueue<>();
    Thread thread = new Thread(() -> run(mine), "Replay voice");
    thread.setDaemon(true);
    thread.start();
  }

  private void run(LinkedBlockingQueue<byte[]> mine) {
    try (SourceDataLine line = AudioSystem.getSourceDataLine(FORMAT)) {
      line.open(FORMAT, 48000 / 5 * 2);
      line.start();
      for (byte[] next; (next = mine.take()) != END;) line.write(next, 0, next.length);
      line.flush();
    } catch (LineUnavailableException | IllegalArgumentException | SecurityException e) {
      broken = true;
      EngineImpl.LOG.info("The microphone track cannot be played: {}", e.toString());
    } catch (InterruptedException e) {
    }
  }

  @Override
  public void stop() {
    if (queue == null) return;
    queue.clear();
    queue.add(END);
    queue = null;
  }
}
