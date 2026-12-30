package dev.replay.api;

import java.util.Set;

/**
 * The state of an export at one moment. The progress covers the whole job.
 */
public final class ExportProgress extends Value {
  public enum Phase { PREPARING, PROBING, RENDERING, FINISHING }

  public enum Warning { BLUR_UNAVAILABLE, ENCODER_FELL_BACK, SIMPLE_AUDIO, TERRAIN_INCOMPLETE, CLIPS_MISSING }

  public final Phase phase;
  public final int frame;
  public final int frames;

  /**
   * The index of the current clip, starting at 0.
   */
  public final int clip;
  public final int clips;
  public final double framesPerSecond;
  public final long bytesWritten;

  public final String encoder;
  public final int terrainTimeouts;
  public final Set<Warning> warnings;

  public ExportProgress(Phase phase, int frame, int frames, int clip, int clips, double framesPerSecond,
      long bytesWritten, String encoder, int terrainTimeouts, Set<Warning> warnings) {
    this.phase = phase;
    this.frame = frame;
    this.frames = frames;
    this.clip = clip;
    this.clips = clips;
    this.framesPerSecond = framesPerSecond;
    this.bytesWritten = bytesWritten;
    this.encoder = encoder;
    this.terrainTimeouts = terrainTimeouts;
    this.warnings = Limits.enums(Warning.class, warnings);
  }

  @Override
  Object[] values() {
    return new Object[] {phase, frame, frames, clip, clips, framesPerSecond, bytesWritten, encoder, terrainTimeouts,
        warnings};
  }
}
