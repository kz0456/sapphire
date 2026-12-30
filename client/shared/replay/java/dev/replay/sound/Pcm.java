package dev.replay.sound;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.net.URLConnection;
import java.net.URLStreamHandler;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import paulscode.sound.SoundBuffer;
import paulscode.sound.codecs.CodecJOrbis;

/**
 * A decoded sound file in 16 bit, with one channel or two interleaved ones.
 */
final class Pcm {
  private static final long CACHE = 64L << 20;

  final short[] data;
  final int channels;
  final int rate;

  Pcm(short[] data, int channels, int rate) {
    this.data = data;
    this.channels = channels;
    this.rate = rate;
  }

  int frames() {
    return data.length / channels;
  }

  double seconds() {
    return (double) frames() / rate;
  }

  /**
   * Decodes the files of one export.
   *
   * <p>The most recently used ones stay in memory.
   */
  static final class Files {
    private long size;
    private final LinkedHashMap<SoundFile, Pcm> kept = new LinkedHashMap<>(16, 0.75F, true);
    private final Map<SoundFile, IOException> broken = new HashMap<>();

    /**
     * Returns at least the first seconds of a file.
     */
    Pcm get(SoundFile file, double seconds) throws IOException {
      if (broken.containsKey(file)) throw broken.get(file);
      Pcm known = kept.get(file);
      if (known != null) return known;
      Pcm pcm;
      try {
        pcm = decode(file, seconds);
      } catch (IOException e) {
        broken.put(file, e);
        throw e;
      }
      // this may only be a part of it
      if (pcm.seconds() >= seconds) return pcm;
      kept.put(file, pcm);
      size += pcm.data.length * 2L;
      while (size > CACHE && kept.size() > 1) {
        SoundFile oldest = kept.keySet().iterator().next();
        size -= kept.remove(oldest).data.length * 2L;
      }
      return pcm;
    }

    private Pcm decode(SoundFile file, double seconds) throws IOException {
      byte[] data = file.data();
      URL url = new URL(null, "clips:" + file.name.substring(file.name.indexOf(':') + 1), new URLStreamHandler() {
        @Override
        protected URLConnection openConnection(URL u) {
          return new URLConnection(u) {
            @Override
            public void connect() {}

            @Override
            public InputStream getInputStream() {
              return new ByteArrayInputStream(data);
            }
          };
        }
      });
      CodecJOrbis codec = new CodecJOrbis();
      try {
        if (!codec.initialize(url)) throw new IOException("Not an Ogg Vorbis file: " + file.name);
        int channels = codec.getAudioFormat().getChannels(), rate = (int) codec.getAudioFormat().getSampleRate();
        if (channels < 1 || channels > 2 || rate <= 0) throw new IOException(channels + " channels: " + file.name);
        short[] all = new short[1 << 15];
        int n = 0;
        while (!codec.endOfStream() && n < (seconds + 0.1) * rate * channels) {
          SoundBuffer part = codec.read();
          if (part == null || part.audioData == null) break;
          byte[] b = part.audioData;
          if (n + b.length / 2 > all.length) all = Arrays.copyOf(all, Math.max(all.length * 2, n + b.length / 2));
          for (int i = 0; i + 1 < b.length; i += 2) all[n++] = (short) (b[i] & 255 | b[i + 1] << 8);
        }
        return new Pcm(Arrays.copyOf(all, n - n % channels), channels, rate);
      } catch (RuntimeException e) {
        throw new IOException("Damaged sound: " + file.name, e);
      } finally {
        codec.cleanup();
      }
    }
  }
}
