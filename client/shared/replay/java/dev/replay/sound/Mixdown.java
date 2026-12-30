package dev.replay.sound;

import dev.replay.adapter.ResolvedSound;
import dev.replay.api.CameraPose;
import dev.replay.api.SoundGroup;
import dev.replay.api.Speed;
import dev.replay.engine.EngineImpl;
import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;
import java.util.function.DoubleConsumer;
import java.util.function.Supplier;

/**
 * Creates the sound of an export from its log.
 *
 * <p>Must be used from the worker thread.
 */
final class Mixdown {
  private static final int BLOCK = Mixer.RATE / 200;
  private static final int FRAME = ImaAdpcm.SAMPLES;
  private static final long LATE = Mixer.RATE / 2, JITTER = Mixer.RATE / 100;

  private final SoundLog log;
  private final Film film;
  private final Pcm.Files files;
  private final Supplier<Mixer> mixers;
  private final BooleanSupplier stop;

  Mixdown(SoundLog log, Film film, Pcm.Files files, Supplier<Mixer> mixers, BooleanSupplier stop) {
    this.log = log;
    this.film = film;
    this.files = files;
    this.mixers = mixers;
    this.stop = stop;
  }

  private static final class Playing {
    final SoundLog.Start start;

    /**
     * When the sound starts, and when the game stopped it.
     */
    final long from, end;
    final Pcm pcm;
    Object source;
    int state;
    float volume, x, y, z, pitch;

    /**
     * The seconds of the file that have been heard.
     */
    double fileAt;

    Playing(SoundLog.Start start, long from, long end, Pcm pcm) {
      this.start = start;
      this.from = from;
      this.end = end;
      this.pcm = pcm;
    }
  }

  /**
   * Mix the sound.
   *
   * @param voice The file for the voice, or null to mix it into the same file.
   */
  void run(File game, File voice, DoubleConsumer progress) throws IOException {
    boolean separate = voice != null && !log.voices.isEmpty();
    try (Track all = new Track(game); Track spoken = separate ? new Track(voice) : null) {
      int count = film.project.clips.size();
      for (int first = 0, last; first < count; first = last + 1) {
        last = first;
        while (Film.goesOn(film.project, last + 1)) last++;
        long from = Math.max(0, film.start(first)), to = Math.min(film.length, film.end(last));
        if (from >= to || stop.getAsBoolean()) continue;
        // both are needed where the next clip lies over this one
        long closed = last + 1 < count ? Math.min(to, film.start(last + 1)) : to;
        all.done(from);
        if (separate) spoken.done(from);
        Voices voices = new Voices(separate ? spoken : all, first, last, from, to);
        game(all, voices, first, last, from, to, closed, progress);
        for (long t = from; t < to; t += Mixer.RATE) {
          voices.until(t);
          voices.track.done(Math.min(t, closed));
        }
        voices.until(to);
      }
      if (stop.getAsBoolean()) return;
      all.finish(film.length);
      if (separate) spoken.finish(film.length);
    }
    cut(game);
    if (separate) cut(voice);
  }

  private void cut(File file) throws IOException {
    try (RandomAccessFile f = new RandomAccessFile(file, "rw")) {
      f.setLength(film.length * 8);
    }
  }

  private void game(Track track, Voices voices, int first, int last, long from, long to, long closed,
      DoubleConsumer progress) throws IOException {
    List<Playing> waiting = new ArrayList<>();
    for (SoundLog.Start s : log.starts) {
      if (s.clip < first || s.clip > last) continue;
      long at = film.at(s.clip, s.tick), end = s.endClip < 0 ? Long.MAX_VALUE : film.at(s.endClip, s.endTick);
      if (at >= to || end <= from) continue;
      double needed = (double) (to - at) / Mixer.RATE * Math.max(0.1, s.sound.pitch);
      Pcm pcm;
      try {
        pcm = files.get(s.file, needed);
      } catch (IOException e) {
        EngineImpl.LOG.warn("A sound is missing in the export: {}", e.toString());
        continue;
      }
      if (pcm.frames() > 0) waiting.add(new Playing(s, at, end, pcm));
    }
    waiting.sort((a, b) -> Long.compare(a.from, b.from));
    List<SoundLog.Ear> ears = new ArrayList<>();
    for (SoundLog.Ear ear : log.ears) if (ear.clip >= first && ear.clip <= last) ears.add(ear);
    if (waiting.isEmpty() || ears.isEmpty()) return;

    Mixer mixer = mixers.get();
    try {
      List<Playing> playing = new ArrayList<>();
      float[] block = new float[BLOCK * 2];
      int next = 0, ear = 0;
      for (long t = from; t < to && !stop.getAsBoolean();) {
        while (ear + 1 < ears.size() && ears.get(ear + 1).sample <= t) ear++;
        CameraPose pose = ears.get(ear).pose;
        turn(mixer, pose);
        int clip = film.clipAt(first, last, t);
        for (int i = playing.size() - 1; i >= 0; i--) {
          Playing p = playing.get(i);
          if (t >= p.end || !p.start.sound.loop && p.fileAt >= p.pcm.seconds()) {
            mixer.remove(p.source);
            playing.remove(i);
          } else {
            follow(p, t);
            mixer.set(p.source, gain(p, clip, pose), p.pitch, place(p, pose));
          }
        }
        for (; next < waiting.size() && waiting.get(next).from <= t; next++) {
          Playing p = waiting.get(next);
          follow(p, t);
          p.fileAt = (double) (t - p.from) / Mixer.RATE * p.pitch;
          if (!p.start.sound.loop && p.fileAt >= p.pcm.seconds()) continue;
          p.source = mixer.add(p.pcm, p.start.sound.loop, p.fileAt, gain(p, clip, pose), p.pitch, place(p, pose));
          if (p.source != null) playing.add(p);
        }
        long end = Math.min(to, from + ((t - from) / BLOCK + 1) * BLOCK);
        if (next < waiting.size()) end = Math.min(end, waiting.get(next).from);
        int frames = (int) (end - t);
        if (playing.isEmpty()) {
          t = end;
          continue;
        }
        mixer.render(block, frames);
        for (Playing p : playing) p.fileAt += (double) frames / Mixer.RATE * p.pitch;
        for (int i = 0; i < frames; i++) {
          float volume = film.volume(first, last, t + i);
          block[i * 2] *= volume;
          block[i * 2 + 1] *= volume;
        }
        track.add(t, block, frames);
        t = end;
        if (voices.track == track) voices.until(t);
        track.done(Math.min(t, closed));
        progress.accept((double) t / film.length);
      }
    } finally {
      mixer.close();
    }
  }

  /**
   * Apply the newest state of a moving sound.
   */
  private void follow(Playing p, long t) {
    List<SoundLog.State> states = p.start.states;
    while (p.state + 1 < states.size() && at(p, states.get(p.state + 1).tick) <= t) p.state++;
    SoundLog.State now = states.get(p.state);
    p.volume = now.volume;
    p.pitch = Math.max(0.05F, now.pitch);
    p.x = now.x;
    p.y = now.y;
    p.z = now.z;
  }

  private long at(Playing p, double tick) {
    int clip = p.start.clip;
    while (Film.goesOn(film.project, clip + 1) && tick >= film.project.clips.get(clip).end) clip++;
    return film.at(clip, tick);
  }

  private float gain(Playing p, int clip, CameraPose ear) {
    ResolvedSound r = p.start.sound;
    float gain = p.volume * film.project.clips.get(clip).volume(r.group);
    if (!r.attenuated) return gain;
    double x = p.x - ear.x, y = p.y - ear.y, z = p.z - ear.z;
    return gain * (float) Math.max(0, 1 - Math.sqrt(x * x + y * y + z * z) / r.range);
  }

  private static float[] place(Playing p, CameraPose ear) {
    if (!p.start.sound.attenuated) return null;
    return new float[] {(float) (p.x - ear.x), (float) (p.y - ear.y), (float) (p.z - ear.z)};
  }

  private static void turn(Mixer mixer, CameraPose pose) {
    double yaw = Math.toRadians(pose.yaw), pitch = Math.toRadians(pose.pitch);
    float sin = (float) Math.sin(yaw), cos = (float) Math.cos(yaw);
    float down = (float) Math.sin(pitch), flat = (float) Math.cos(pitch);
    mixer.turn(new float[] {-sin * flat, -down, cos * flat}, new float[] {-sin * down, flat, cos * down});
  }

  /**
   * The recorded voice.
   *
   * <p>Frames follow each other. After a gap, or if they are too far behind, they start again at their own time. Slow
   * motion makes them longer and deeper like a tape would, which keeps them whole and in step.
   */
  private final class Voices {
    final Track track;
    private final int first, last;
    private final long from, to;
    private final Map<Integer, Long> ends = new HashMap<>();
    private final Map<Integer, Short> lasts = new HashMap<>();
    private final short[] pcm = new short[FRAME];

    /**
     * The frame, with the last sample of the one it follows before it.
     */
    private final float[] in = new float[FRAME + 1];
    private float[] out = new float[FRAME * 2];
    private final ImaAdpcm decoder = new ImaAdpcm();
    private int next;

    Voices(Track track, int first, int last, long from, long to) {
      this.track = track;
      this.first = first;
      this.last = last;
      this.from = from;
      this.to = to;
    }

    /**
     * Returns a sample of the frame at a speed.
     *
     * <p>This is either between two samples or the mean of those that fall together.
     */
    private float at(int i, Speed speed) {
      if (speed.num == speed.den) return in[i + 1];
      if (speed.num > speed.den) {
        int a = i * speed.num / speed.den, b = Math.max(a + 1, Math.min(FRAME, (i + 1) * speed.num / speed.den));
        float sum = 0;
        for (int k = a; k < b; k++) sum += in[k + 1];
        return sum / (b - a);
      }
      double x = (i + 1.0) * speed.num / speed.den;
      int k = Math.min(FRAME - 1, (int) x);
      return in[k] + (in[k + 1] - in[k]) * (float) (x - k);
    }

    /**
     * Start everything that begins before a sample.
     */
    void until(long sample) {
      for (; next < log.voices.size(); next++) {
        SoundLog.Voice voice = log.voices.get(next);
        if (voice.clip < first) continue;
        if (voice.clip > last) return;
        long wanted = film.at(voice.clip, voice.tick);
        if (wanted > sample) return;
        long at = ends.getOrDefault(voice.stream, Long.MIN_VALUE / 2);
        if (at - wanted > LATE) continue;
        boolean anew = wanted - at > JITTER;
        if (anew) at = wanted;
        Speed speed = film.project.clips.get(voice.clip).speed;
        int length = FRAME * speed.den / speed.num;
        if (at + length <= from || at >= to || !decoder.decode(voice.data, 0, voice.data.length, pcm, 0)) continue;
        ends.put(voice.stream, at + length);
        in[0] = (anew ? pcm[0] : lasts.getOrDefault(voice.stream, pcm[0])) / 32768F;
        for (int i = 0; i < FRAME; i++) in[i + 1] = pcm[i] / 32768F;
        lasts.put(voice.stream, pcm[FRAME - 1]);
        if (out.length < length * 2) out = new float[length * 2];
        int skip = (int) Math.max(0, from - at), end = (int) Math.min(length, to - at);
        for (int i = skip; i < end; i++) {
          float own = film.project.clips.get(film.clipAt(first, last, at + i)).volume(SoundGroup.MICROPHONE);
          out[(i - skip) * 2] = out[(i - skip) * 2 + 1] = at(i, speed) * own * film.volume(first, last, at + i);
        }
        track.add(at + skip, out, end - skip);
      }
    }
  }
}
