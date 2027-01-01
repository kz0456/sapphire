package dev.replay.sound;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * A simple mixer without OpenAL.
 *
 * <p>It has the same volumes and directions, but a plainer sound.
 */
final class JavaMixer implements Mixer {
  private static final class Source {
    Pcm pcm;
    boolean loop;

    /**
     * The position in frames of the file.
     */
    double at;
    double step;

    /**
     * The current volume of each side.
     */
    float left, right;

    /**
     * The volume of each side at the end of the next {@code render}.
     */
    float nextLeft, nextRight;
    boolean ended;
  }

  /**
   * How far to a side a sound can go, where 1 makes it silent in the other ear.
   *
   * <p>This leaves it 10 dB quieter there, about as much as OpenAL does for headphones.
   */
  private static final double WIDTH = 0.61;

  private final List<Source> sources = new ArrayList<>();
  private float[] rightHand = {-1, 0, 0};

  @Override
  public Object add(Pcm pcm, boolean loop, double offsetSeconds, float gain, float pitch, float[] place) {
    if (pcm.frames() == 0) return null;
    Source s = new Source();
    s.pcm = pcm;
    s.loop = loop;
    s.at = offsetSeconds * pcm.rate;
    if (loop) s.at %= pcm.frames();
    set(s, gain, pitch, place);
    s.left = s.nextLeft;
    s.right = s.nextRight;
    sources.add(s);
    return s;
  }

  @Override
  public void set(Object source, float gain, float pitch, float[] place) {
    Source s = (Source) source;
    s.step = (double) s.pcm.rate / RATE * pitch;
    double side = 0;
    if (place != null && s.pcm.channels == 1) {
      double length = Math.sqrt(place[0] * place[0] + place[1] * place[1] + place[2] * place[2]);
      if (length > 1e-4) side = (place[0] * rightHand[0] + place[1] * rightHand[1] + place[2] * rightHand[2]) / length;
    }
    double angle = (Math.max(-1, Math.min(1, side)) * WIDTH + 1) * Math.PI / 4;
    float both = s.pcm.channels == 2 ? (float) Math.sqrt(2) : 1;
    s.nextLeft = (float) (gain * Math.cos(angle) * both);
    s.nextRight = (float) (gain * Math.sin(angle) * both);
  }

  @Override
  public void remove(Object source) {
    sources.remove(source);
  }

  @Override
  public void turn(float[] f, float[] u) {
    rightHand = new float[] {f[1] * u[2] - f[2] * u[1], f[2] * u[0] - f[0] * u[2], f[0] * u[1] - f[1] * u[0]};
  }

  @Override
  public void render(float[] out, int frames) {
    Arrays.fill(out, 0, frames * 2, 0);
    for (Source s : sources) {
      short[] data = s.pcm.data;
      int n = s.pcm.frames(), channels = s.pcm.channels;
      for (int i = 0; i < frames && !s.ended; i++) {
        if (s.at >= n) {
          if (!s.loop) {
            s.ended = true;
            break;
          }
          s.at %= n;
        }
        int a = (int) s.at, b = a + 1 < n ? a + 1 : s.loop ? 0 : a;
        float part = (float) (s.at - a), share = (i + 1F) / frames / 32768F, rest = 1 / 32768F - share;
        float left = data[a * channels] * (1 - part) + data[b * channels] * part;
        float right = channels == 1 ? left : data[a * 2 + 1] * (1 - part) + data[b * 2 + 1] * part;
        out[i * 2] += left * (s.left * rest + s.nextLeft * share);
        out[i * 2 + 1] += right * (s.right * rest + s.nextRight * share);
        s.at += s.step;
      }
      s.left = s.nextLeft;
      s.right = s.nextRight;
    }
  }

  @Override
  public void close() {
    sources.clear();
  }
}
