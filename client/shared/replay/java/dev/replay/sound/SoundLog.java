package dev.replay.sound;

import dev.replay.adapter.Adapters;
import dev.replay.adapter.ResolvedSound;
import dev.replay.api.CameraPose;
import dev.replay.api.Clip;
import dev.replay.api.Project;
import dev.replay.engine.EngineImpl;
import dev.replay.format.ByteReader;
import dev.replay.play.PlayHooks;
import dev.replay.play.PlayScene;
import dev.sapphire.replay.ReplayState;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import net.minecraft.client.audio.ISound;

/**
 * What is heard in an export, by the source ticks of its clips.
 *
 * <p>Filled on the client thread and read once it is complete.
 */
public final class SoundLog {
  /**
   * How a sound changes while it plays.
   */
  static final class State {
    final double tick;
    final float volume, pitch, x, y, z;

    State(double tick, ResolvedSound r) {
      this.tick = tick;
      volume = r.volume;
      pitch = r.pitch;
      x = r.x;
      y = r.y;
      z = r.z;
    }
  }

  static final class Start {
    final int clip;
    final double tick;
    final ResolvedSound sound;
    final SoundFile file;

    /**
     * The states of the sound, starting with its first.
     */
    final List<State> states = new ArrayList<>(1);

    /**
     * The clip the sound ends in, or -1 if it plays to its end.
     */
    int endClip = -1;
    double endTick;

    Start(int clip, double tick, ResolvedSound sound, SoundFile file) {
      this.clip = clip;
      this.tick = tick;
      this.sound = sound;
      this.file = file;
      states.add(new State(tick, sound));
    }
  }

  static final class Voice {
    final int clip, stream;
    final double tick;
    final byte[] data;

    Voice(int clip, int stream, double tick, byte[] data) {
      this.clip = clip;
      this.stream = stream;
      this.tick = tick;
      this.data = data;
    }
  }

  static final class Ear {
    final int clip;
    final long sample;
    final CameraPose pose;

    Ear(int clip, long sample, CameraPose pose) {
      this.clip = clip;
      this.sample = sample;
      this.pose = pose;
    }
  }

  private static SoundLog current;

  final List<Start> starts = new ArrayList<>();
  final List<Voice> voices = new ArrayList<>();
  final List<Ear> ears = new ArrayList<>();
  private final Map<ISound, Start> open = new IdentityHashMap<>();
  private final Map<List<Object>, SoundFile> files = new HashMap<>();
  private final Project project;
  private long lastSeed;
  private int inTick;
  private boolean complained;

  SoundLog(Project project) {
    this.project = project;
  }

  static void use(SoundLog log) {
    current = log;
  }

  /**
   * Add a sound.
   *
   * @return False if nothing is exported or the sound belongs to the screen around the replay.
   */
  public static boolean take(ISound sound, int delay) {
    if (!ReplayState.exporting || !ReplayState.scene) return false;
    SoundLog log = current;
    if (log != null && sound != null && !Double.isNaN(PlayHooks.moment)) log.start(sound, delay);
    return true;
  }

  private void start(ISound sound, int delay) {
    // a minecart that has been rolling for long is still heard, but all others only when they are fresh
    if (PlayScene.rolling && !PlayHooks.near && !sound.canRepeat()) return;
    int clip = clip();
    if (clip < 0) return;
    if (lastSeed != PlayHooks.seed) {
      lastSeed = PlayHooks.seed;
      inTick = 0;
    }
    ResolvedSound r;
    SoundFile file;
    try {
      r = Adapters.sound.resolve(sound, PlayHooks.seed + ++inTick * 0x9E3779B97F4A7C15L);
      if (r == null || r.volume <= 0 && !sound.canRepeat()) return;
      file = file(clip, r);
    } catch (RuntimeException e) {
      if (!complained) EngineImpl.LOG.warn("A sound is missing in the export: {}", sound.getSoundLocation(), e);
      complained = true;
      return;
    }
    Start start = new Start(clip, PlayHooks.moment + delay, r, file);
    starts.add(start);
    open.put(sound, start);
  }

  /**
   * Returns a sound file.
   *
   * <p>Each one is read once for every choice of resource packs.
   */
  private SoundFile file(int clip, ResolvedSound r) {
    return files.computeIfAbsent(Arrays.asList(project.clips.get(clip).packs, r.file.toString()), key -> new SoundFile(Adapters.sound, r.file));
  }

  private int clip() {
    Clip clip = PlayScene.clip;
    return clip == null ? -1 : project.clips.indexOf(clip);
  }

  public static void stop(ISound sound) {
    SoundLog log = current;
    if (log == null || !ReplayState.exporting || !ReplayState.scene || Double.isNaN(PlayHooks.moment)) return;
    if (sound != null) {
      log.end(log.open.remove(sound));
      return;
    }
    for (Start start : log.open.values()) log.end(start);
    log.open.clear();
  }

  private void end(Start start) {
    if (start == null) return;
    start.endClip = clip();
    start.endTick = PlayHooks.moment;
  }

  /**
   * Update where moving sounds are.
   *
   * <p>Called every replay tick.
   */
  public static void tick() {
    SoundLog log = current;
    if (log == null || !ReplayState.exporting || !ReplayState.scene || Double.isNaN(PlayHooks.moment)) return;
    for (Iterator<Map.Entry<ISound, Start>> all = log.open.entrySet().iterator(); all.hasNext();) {
      Map.Entry<ISound, Start> entry = all.next();
      ISound sound = entry.getKey();
      Start start = entry.getValue();
      if (!(sound instanceof net.minecraft.client.audio.ITickableSound)) {
        // this is only kept to be stopped, which matters for a record at most
        if (PlayHooks.moment - start.tick > 20 * 600) all.remove();
        continue;
      }
      if (Adapters.sound.update(sound, start.sound)) {
        start.states.add(new State(PlayHooks.moment, start.sound));
      } else {
        log.end(start);
        all.remove();
      }
    }
  }

  void voice(byte[] payload) {
    if (Double.isNaN(PlayHooks.moment)) return;
    int clip = clip();
    if (clip < 0) return;
    try {
      ByteReader in = new ByteReader(payload, 0, payload.length);
      int stream = in.varint();
      in.string(1024);
      // this codec is from a later version
      if (in.u8() != 1) return;
      voices.add(new Voice(clip, stream, PlayHooks.moment, Arrays.copyOfRange(payload, in.position, in.end)));
    } catch (IOException e) {
      // a damaged frame is silent
    }
  }

  /**
   * Invoked when the world of another moment starts.
   *
   * <p>No sound goes on into it.
   */
  void jump() {
    open.clear();
  }

  void ear(int clip, long sample, CameraPose pose) {
    ears.add(new Ear(clip, sample, pose));
  }
}
