package dev.replay.api;

/**
 * The state of the recorder at one moment.
 */
public final class RecorderStatus extends Value {
  /**
   * {@code WAITING} means the recorder is switched on, but the player is not on a server or in a world.
   */
  public enum State { OFF, WAITING, BUFFERING, RECORDING, PAUSED, ERROR }

  public final State state;

  /**
   * The length of the running recording, without pauses.
   */
  public final int recordedTicks;

  /**
   * How far back a clip can currently reach.
   */
  public final int bufferedTicks;
  public final long bufferBytes;
  public final long fileBytes;
  public final long freeDiskBytes;

  /**
   * The amount of clips which are still being saved.
   */
  public final int clipsWaiting;

  /**
   * The current problem, or null if there is none.
   *
   * <p>{@code DISK_LOW} and {@code MICROPHONE_FAILED} are warnings which do not change the state. {@code FORBIDDEN} comes
   * with {@code OFF} and lasts until the server is left.
   */
  public final ReplayError problem;

  public RecorderStatus(State state, int recordedTicks, int bufferedTicks, long bufferBytes, long fileBytes,
      long freeDiskBytes, int clipsWaiting, ReplayError problem) {
    this.state = state;
    this.recordedTicks = recordedTicks;
    this.bufferedTicks = bufferedTicks;
    this.bufferBytes = bufferBytes;
    this.fileBytes = fileBytes;
    this.freeDiskBytes = freeDiskBytes;
    this.clipsWaiting = clipsWaiting;
    this.problem = problem;
  }

  public static RecorderStatus off() {
    return new RecorderStatus(State.OFF, 0, 0, 0, 0, 0, 0, null);
  }

  @Override
  Object[] values() {
    return new Object[] {state, recordedTicks, bufferedTicks, bufferBytes, fileBytes, freeDiskBytes, clipsWaiting,
        problem};
  }
}
