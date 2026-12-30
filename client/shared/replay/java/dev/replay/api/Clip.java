package dev.replay.api;

import java.util.List;
import java.util.Map;

/**
 * One piece of a recording or clip on the timeline.
 */
public final class Clip extends Value {
  /**
   * The id, which is unique in the project.
   */
  public final int id;
  public final SourceId source;

  /**
   * The playable range of the file when the clip was made.
   */
  public final int sourceStart;
  public final int sourceEnd;
  public final int start;

  /**
   * The end tick, which is at least one tick after the start.
   */
  public final int end;
  public final Speed speed;

  /**
   * The length of the fade in timeline ticks, from 0 to 100.
   */
  public final int fadeIn;
  public final int fadeOut;

  /**
   * The length of the crossfade into the next clip.
   */
  public final int crossfade;

  /**
   * The volume of the whole clip from 0 to 2, where 0 is muted.
   */
  public final float volume;

  /**
   * The volume of each group from 0 to 2, applied on top of {@link #volume}. A missing group has a volume of 1.
   */
  public final Map<SoundGroup, Float> volumes;

  /**
   * The camera keys, sorted by tick with at most one per tick.
   *
   * <p>These can also be outside the range of the clip.
   */
  public final List<CameraKey> keys;
  public final PathStyle path;
  public final boolean skipBlur;

  /**
   * The time of day from 0 to 23999, or null for the recorded one.
   */
  public final Integer timeOfDay;

  /**
   * The resource packs by the names the game saves them with, with the top one last.
   *
   * <p>Null uses the player's own packs. Empty uses none.
   */
  public final List<String> packs;

  public Clip(int id, SourceId source, int sourceStart, int sourceEnd, int start, int end, Speed speed, int fadeIn,
      int fadeOut, int crossfade, float volume, Map<SoundGroup, Float> volumes, List<CameraKey> keys, PathStyle path,
      boolean skipBlur, Integer timeOfDay, List<String> packs) {
    this.id = id;
    this.source = source;
    this.sourceStart = sourceStart;
    this.sourceEnd = Math.max(sourceStart + 1, sourceEnd);
    this.start = Limits.clamp(start, sourceStart, this.sourceEnd - 1);
    this.end = Limits.clamp(end, this.start + 1, this.sourceEnd);
    this.speed = speed == null ? Speed.NORMAL : speed;
    this.fadeIn = Limits.clamp(fadeIn, 0, 100);
    this.fadeOut = Limits.clamp(fadeOut, 0, 100);
    this.crossfade = Limits.clamp(crossfade, 0, 100);
    this.volume = Limits.clamp(volume, 0, 2, 1);
    this.volumes = Limits.volumes(volumes);
    this.keys = Limits.keys(keys);
    this.path = path == null ? PathStyle.SMOOTH : path;
    this.skipBlur = skipBlur;
    this.timeOfDay = timeOfDay == null ? null : Math.floorMod(timeOfDay, 24000);
    this.packs = Limits.packs(packs);
  }

  public Clip withId(int id) {
    return new Clip(id, source, sourceStart, sourceEnd, start, end, speed, fadeIn, fadeOut, crossfade, volume,
        volumes, keys, path, skipBlur, timeOfDay, packs);
  }

  public Clip withSource(SourceId source) {
    return new Clip(id, source, sourceStart, sourceEnd, start, end, speed, fadeIn, fadeOut, crossfade, volume,
        volumes, keys, path, skipBlur, timeOfDay, packs);
  }

  public Clip withSourceStart(int sourceStart) {
    return new Clip(id, source, sourceStart, sourceEnd, start, end, speed, fadeIn, fadeOut, crossfade, volume,
        volumes, keys, path, skipBlur, timeOfDay, packs);
  }

  public Clip withSourceEnd(int sourceEnd) {
    return new Clip(id, source, sourceStart, sourceEnd, start, end, speed, fadeIn, fadeOut, crossfade, volume,
        volumes, keys, path, skipBlur, timeOfDay, packs);
  }

  public Clip withStart(int start) {
    return new Clip(id, source, sourceStart, sourceEnd, start, end, speed, fadeIn, fadeOut, crossfade, volume,
        volumes, keys, path, skipBlur, timeOfDay, packs);
  }

  public Clip withEnd(int end) {
    return new Clip(id, source, sourceStart, sourceEnd, start, end, speed, fadeIn, fadeOut, crossfade, volume,
        volumes, keys, path, skipBlur, timeOfDay, packs);
  }

  public Clip withSpeed(Speed speed) {
    return new Clip(id, source, sourceStart, sourceEnd, start, end, speed, fadeIn, fadeOut, crossfade, volume,
        volumes, keys, path, skipBlur, timeOfDay, packs);
  }

  public Clip withFadeIn(int fadeIn) {
    return new Clip(id, source, sourceStart, sourceEnd, start, end, speed, fadeIn, fadeOut, crossfade, volume,
        volumes, keys, path, skipBlur, timeOfDay, packs);
  }

  public Clip withFadeOut(int fadeOut) {
    return new Clip(id, source, sourceStart, sourceEnd, start, end, speed, fadeIn, fadeOut, crossfade, volume,
        volumes, keys, path, skipBlur, timeOfDay, packs);
  }

  public Clip withCrossfade(int crossfade) {
    return new Clip(id, source, sourceStart, sourceEnd, start, end, speed, fadeIn, fadeOut, crossfade, volume,
        volumes, keys, path, skipBlur, timeOfDay, packs);
  }

  public Clip withVolume(float volume) {
    return new Clip(id, source, sourceStart, sourceEnd, start, end, speed, fadeIn, fadeOut, crossfade, volume,
        volumes, keys, path, skipBlur, timeOfDay, packs);
  }

  public Clip withVolumes(Map<SoundGroup, Float> volumes) {
    return new Clip(id, source, sourceStart, sourceEnd, start, end, speed, fadeIn, fadeOut, crossfade, volume,
        volumes, keys, path, skipBlur, timeOfDay, packs);
  }

  public Clip withKeys(List<CameraKey> keys) {
    return new Clip(id, source, sourceStart, sourceEnd, start, end, speed, fadeIn, fadeOut, crossfade, volume,
        volumes, keys, path, skipBlur, timeOfDay, packs);
  }

  public Clip withPath(PathStyle path) {
    return new Clip(id, source, sourceStart, sourceEnd, start, end, speed, fadeIn, fadeOut, crossfade, volume,
        volumes, keys, path, skipBlur, timeOfDay, packs);
  }

  public Clip withSkipBlur(boolean skipBlur) {
    return new Clip(id, source, sourceStart, sourceEnd, start, end, speed, fadeIn, fadeOut, crossfade, volume,
        volumes, keys, path, skipBlur, timeOfDay, packs);
  }

  public Clip withTimeOfDay(Integer timeOfDay) {
    return new Clip(id, source, sourceStart, sourceEnd, start, end, speed, fadeIn, fadeOut, crossfade, volume,
        volumes, keys, path, skipBlur, timeOfDay, packs);
  }

  public Clip withPacks(List<String> packs) {
    return new Clip(id, source, sourceStart, sourceEnd, start, end, speed, fadeIn, fadeOut, crossfade, volume,
        volumes, keys, path, skipBlur, timeOfDay, packs);
  }

  /**
   * Returns the length on the timeline, which is the length divided by the speed, rounded up.
   */
  public int duration() {
    return (int) (((long) (end - start) * speed.den + speed.num - 1) / speed.num);
  }

  /**
   * Returns the last source tick which can be played.
   */
  public int lastTick() {
    return end - 1;
  }

  /**
   * Returns the volume of one group, without the clip's own.
   */
  public float volume(SoundGroup group) {
    Float v = volumes.get(group);
    return v == null ? 1 : v;
  }

  @Override
  Object[] values() {
    return new Object[] {id, source, sourceStart, sourceEnd, start, end, speed, fadeIn, fadeOut, crossfade, volume,
        volumes, keys, path, skipBlur, timeOfDay, packs};
  }
}
