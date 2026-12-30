package dev.replay.api;

import java.util.EnumSet;
import java.util.Set;

/**
 * The settings of the engine. Values which are out of range are clamped.
 */
public final class EngineSettings extends Value {
  private static final EngineSettings DEFAULTS = new EngineSettings(false, true, 600, 2400, 48, 240, true, true,
      false, true, 60, 5, EnumSet.of(HighlightKind.COMBO, HighlightKind.KILL, HighlightKind.FINAL_KILL), false, "", 0,
      64, false, "", "");

  /**
   * Whether the module is enabled.
   *
   * <p>If not, nothing is recorded and no packets are read or threads started. The library, the player and the exporter
   * still work.
   */
  public final boolean enabled;

  /**
   * Whether to keep the last minutes in memory, so a clip can be saved.
   */
  public final boolean instantReplay;

  /**
   * The length of a clip, from 100 to 2400 in steps of 20.
   */
  public final int clipTicks;

  /**
   * The length of the buffer, up to 12000 and at least twice {@link #clipTicks}.
   */
  public final int bufferTicks;

  /**
   * The size of the buffer in megabytes, from 16 to 256.
   */
  public final int bufferMegabytes;

  /**
   * How often the camera is sampled per second, from 60 to 480.
   */
  public final int samplesPerSecond;
  public final boolean clipThumbnails;
  public final boolean keepRecordingAcrossServers;
  public final boolean microphone;

  /**
   * Whether to notify when a clip is saved. Only read by the UI.
   */
  public final boolean notifyClipSaved;

  /**
   * How long to record after a highlight, from 0 to 300 in steps of 20.
   */
  public final int highlightTailTicks;

  /**
   * The amount of hits that make a combo, from 3 to 20.
   */
  public final int comboHits;

  /**
   * The kinds of highlights which offer a clip. {@code MARKER} never does.
   */
  public final Set<HighlightKind> offers;
  public final boolean autoSaveHighlights;

  /**
   * The folder for clips, either absolute or inside the game folder. Empty uses the default.
   */
  public final String clipFolder;

  /**
   * The size limit of the folder in bytes, or 0 for no limit.
   */
  public final long clipFolderLimitBytes;

  /**
   * The memory for checkpoints in megabytes, from 32 to 256.
   */
  public final int checkpointMegabytes;

  /**
   * Whether collision is enabled for the free camera when a session starts.
   */
  public final boolean freeCameraCollision;

  /**
   * The folder for clips, either absolute or inside the game folder. Empty uses the default.
   */
  public final String exportFolder;

  /**
   * The path to ffmpeg. Empty searches for it.
   */
  public final String ffmpegPath;

  public EngineSettings(boolean enabled, boolean instantReplay, int clipTicks, int bufferTicks, int bufferMegabytes,
      int samplesPerSecond, boolean clipThumbnails, boolean keepRecordingAcrossServers, boolean microphone,
      boolean notifyClipSaved, int highlightTailTicks, int comboHits, Set<HighlightKind> offers,
      boolean autoSaveHighlights, String clipFolder, long clipFolderLimitBytes, int checkpointMegabytes,
      boolean freeCameraCollision, String exportFolder, String ffmpegPath) {
    this.enabled = enabled;
    this.instantReplay = instantReplay;
    this.clipTicks = Limits.step(clipTicks, 100, 2400, 20);
    this.bufferTicks = Limits.clamp(bufferTicks, 2 * this.clipTicks, 12000);
    this.bufferMegabytes = Limits.clamp(bufferMegabytes, 16, 256);
    this.samplesPerSecond = Limits.clamp(samplesPerSecond, 60, 480);
    this.clipThumbnails = clipThumbnails;
    this.keepRecordingAcrossServers = keepRecordingAcrossServers;
    this.microphone = microphone;
    this.notifyClipSaved = notifyClipSaved;
    this.highlightTailTicks = Limits.step(highlightTailTicks, 0, 300, 20);
    this.comboHits = Limits.clamp(comboHits, 3, 20);
    this.offers = Limits.enums(HighlightKind.class, offers);
    this.autoSaveHighlights = autoSaveHighlights;
    this.clipFolder = Limits.text(clipFolder, 1024);
    this.clipFolderLimitBytes = Math.max(0, clipFolderLimitBytes);
    this.checkpointMegabytes = Limits.clamp(checkpointMegabytes, 32, 256);
    this.freeCameraCollision = freeCameraCollision;
    this.exportFolder = Limits.text(exportFolder, 1024);
    this.ffmpegPath = Limits.text(ffmpegPath, 1024);
  }

  public EngineSettings withEnabled(boolean enabled) {
    return new EngineSettings(enabled, instantReplay, clipTicks, bufferTicks, bufferMegabytes, samplesPerSecond,
        clipThumbnails, keepRecordingAcrossServers, microphone, notifyClipSaved, highlightTailTicks, comboHits,
        offers, autoSaveHighlights, clipFolder, clipFolderLimitBytes, checkpointMegabytes, freeCameraCollision,
        exportFolder, ffmpegPath);
  }

  public EngineSettings withInstantReplay(boolean instantReplay) {
    return new EngineSettings(enabled, instantReplay, clipTicks, bufferTicks, bufferMegabytes, samplesPerSecond,
        clipThumbnails, keepRecordingAcrossServers, microphone, notifyClipSaved, highlightTailTicks, comboHits,
        offers, autoSaveHighlights, clipFolder, clipFolderLimitBytes, checkpointMegabytes, freeCameraCollision,
        exportFolder, ffmpegPath);
  }

  public EngineSettings withClipTicks(int clipTicks) {
    return new EngineSettings(enabled, instantReplay, clipTicks, bufferTicks, bufferMegabytes, samplesPerSecond,
        clipThumbnails, keepRecordingAcrossServers, microphone, notifyClipSaved, highlightTailTicks, comboHits,
        offers, autoSaveHighlights, clipFolder, clipFolderLimitBytes, checkpointMegabytes, freeCameraCollision,
        exportFolder, ffmpegPath);
  }

  public EngineSettings withBufferTicks(int bufferTicks) {
    return new EngineSettings(enabled, instantReplay, clipTicks, bufferTicks, bufferMegabytes, samplesPerSecond,
        clipThumbnails, keepRecordingAcrossServers, microphone, notifyClipSaved, highlightTailTicks, comboHits,
        offers, autoSaveHighlights, clipFolder, clipFolderLimitBytes, checkpointMegabytes, freeCameraCollision,
        exportFolder, ffmpegPath);
  }

  public EngineSettings withBufferMegabytes(int bufferMegabytes) {
    return new EngineSettings(enabled, instantReplay, clipTicks, bufferTicks, bufferMegabytes, samplesPerSecond,
        clipThumbnails, keepRecordingAcrossServers, microphone, notifyClipSaved, highlightTailTicks, comboHits,
        offers, autoSaveHighlights, clipFolder, clipFolderLimitBytes, checkpointMegabytes, freeCameraCollision,
        exportFolder, ffmpegPath);
  }

  public EngineSettings withSamplesPerSecond(int samplesPerSecond) {
    return new EngineSettings(enabled, instantReplay, clipTicks, bufferTicks, bufferMegabytes, samplesPerSecond,
        clipThumbnails, keepRecordingAcrossServers, microphone, notifyClipSaved, highlightTailTicks, comboHits,
        offers, autoSaveHighlights, clipFolder, clipFolderLimitBytes, checkpointMegabytes, freeCameraCollision,
        exportFolder, ffmpegPath);
  }

  public EngineSettings withClipThumbnails(boolean clipThumbnails) {
    return new EngineSettings(enabled, instantReplay, clipTicks, bufferTicks, bufferMegabytes, samplesPerSecond,
        clipThumbnails, keepRecordingAcrossServers, microphone, notifyClipSaved, highlightTailTicks, comboHits,
        offers, autoSaveHighlights, clipFolder, clipFolderLimitBytes, checkpointMegabytes, freeCameraCollision,
        exportFolder, ffmpegPath);
  }

  public EngineSettings withKeepRecordingAcrossServers(boolean keepRecordingAcrossServers) {
    return new EngineSettings(enabled, instantReplay, clipTicks, bufferTicks, bufferMegabytes, samplesPerSecond,
        clipThumbnails, keepRecordingAcrossServers, microphone, notifyClipSaved, highlightTailTicks, comboHits,
        offers, autoSaveHighlights, clipFolder, clipFolderLimitBytes, checkpointMegabytes, freeCameraCollision,
        exportFolder, ffmpegPath);
  }

  public EngineSettings withMicrophone(boolean microphone) {
    return new EngineSettings(enabled, instantReplay, clipTicks, bufferTicks, bufferMegabytes, samplesPerSecond,
        clipThumbnails, keepRecordingAcrossServers, microphone, notifyClipSaved, highlightTailTicks, comboHits,
        offers, autoSaveHighlights, clipFolder, clipFolderLimitBytes, checkpointMegabytes, freeCameraCollision,
        exportFolder, ffmpegPath);
  }

  public EngineSettings withNotifyClipSaved(boolean notifyClipSaved) {
    return new EngineSettings(enabled, instantReplay, clipTicks, bufferTicks, bufferMegabytes, samplesPerSecond,
        clipThumbnails, keepRecordingAcrossServers, microphone, notifyClipSaved, highlightTailTicks, comboHits,
        offers, autoSaveHighlights, clipFolder, clipFolderLimitBytes, checkpointMegabytes, freeCameraCollision,
        exportFolder, ffmpegPath);
  }

  public EngineSettings withHighlightTailTicks(int highlightTailTicks) {
    return new EngineSettings(enabled, instantReplay, clipTicks, bufferTicks, bufferMegabytes, samplesPerSecond,
        clipThumbnails, keepRecordingAcrossServers, microphone, notifyClipSaved, highlightTailTicks, comboHits,
        offers, autoSaveHighlights, clipFolder, clipFolderLimitBytes, checkpointMegabytes, freeCameraCollision,
        exportFolder, ffmpegPath);
  }

  public EngineSettings withComboHits(int comboHits) {
    return new EngineSettings(enabled, instantReplay, clipTicks, bufferTicks, bufferMegabytes, samplesPerSecond,
        clipThumbnails, keepRecordingAcrossServers, microphone, notifyClipSaved, highlightTailTicks, comboHits,
        offers, autoSaveHighlights, clipFolder, clipFolderLimitBytes, checkpointMegabytes, freeCameraCollision,
        exportFolder, ffmpegPath);
  }

  public EngineSettings withOffers(Set<HighlightKind> offers) {
    return new EngineSettings(enabled, instantReplay, clipTicks, bufferTicks, bufferMegabytes, samplesPerSecond,
        clipThumbnails, keepRecordingAcrossServers, microphone, notifyClipSaved, highlightTailTicks, comboHits,
        offers, autoSaveHighlights, clipFolder, clipFolderLimitBytes, checkpointMegabytes, freeCameraCollision,
        exportFolder, ffmpegPath);
  }

  public EngineSettings withAutoSaveHighlights(boolean autoSaveHighlights) {
    return new EngineSettings(enabled, instantReplay, clipTicks, bufferTicks, bufferMegabytes, samplesPerSecond,
        clipThumbnails, keepRecordingAcrossServers, microphone, notifyClipSaved, highlightTailTicks, comboHits,
        offers, autoSaveHighlights, clipFolder, clipFolderLimitBytes, checkpointMegabytes, freeCameraCollision,
        exportFolder, ffmpegPath);
  }

  public EngineSettings withClipFolder(String clipFolder) {
    return new EngineSettings(enabled, instantReplay, clipTicks, bufferTicks, bufferMegabytes, samplesPerSecond,
        clipThumbnails, keepRecordingAcrossServers, microphone, notifyClipSaved, highlightTailTicks, comboHits,
        offers, autoSaveHighlights, clipFolder, clipFolderLimitBytes, checkpointMegabytes, freeCameraCollision,
        exportFolder, ffmpegPath);
  }

  public EngineSettings withClipFolderLimitBytes(long clipFolderLimitBytes) {
    return new EngineSettings(enabled, instantReplay, clipTicks, bufferTicks, bufferMegabytes, samplesPerSecond,
        clipThumbnails, keepRecordingAcrossServers, microphone, notifyClipSaved, highlightTailTicks, comboHits,
        offers, autoSaveHighlights, clipFolder, clipFolderLimitBytes, checkpointMegabytes, freeCameraCollision,
        exportFolder, ffmpegPath);
  }

  public EngineSettings withCheckpointMegabytes(int checkpointMegabytes) {
    return new EngineSettings(enabled, instantReplay, clipTicks, bufferTicks, bufferMegabytes, samplesPerSecond,
        clipThumbnails, keepRecordingAcrossServers, microphone, notifyClipSaved, highlightTailTicks, comboHits,
        offers, autoSaveHighlights, clipFolder, clipFolderLimitBytes, checkpointMegabytes, freeCameraCollision,
        exportFolder, ffmpegPath);
  }

  public EngineSettings withFreeCameraCollision(boolean freeCameraCollision) {
    return new EngineSettings(enabled, instantReplay, clipTicks, bufferTicks, bufferMegabytes, samplesPerSecond,
        clipThumbnails, keepRecordingAcrossServers, microphone, notifyClipSaved, highlightTailTicks, comboHits,
        offers, autoSaveHighlights, clipFolder, clipFolderLimitBytes, checkpointMegabytes, freeCameraCollision,
        exportFolder, ffmpegPath);
  }

  public EngineSettings withExportFolder(String exportFolder) {
    return new EngineSettings(enabled, instantReplay, clipTicks, bufferTicks, bufferMegabytes, samplesPerSecond,
        clipThumbnails, keepRecordingAcrossServers, microphone, notifyClipSaved, highlightTailTicks, comboHits,
        offers, autoSaveHighlights, clipFolder, clipFolderLimitBytes, checkpointMegabytes, freeCameraCollision,
        exportFolder, ffmpegPath);
  }

  public EngineSettings withFfmpegPath(String ffmpegPath) {
    return new EngineSettings(enabled, instantReplay, clipTicks, bufferTicks, bufferMegabytes, samplesPerSecond,
        clipThumbnails, keepRecordingAcrossServers, microphone, notifyClipSaved, highlightTailTicks, comboHits,
        offers, autoSaveHighlights, clipFolder, clipFolderLimitBytes, checkpointMegabytes, freeCameraCollision,
        exportFolder, ffmpegPath);
  }

  public static EngineSettings defaults() {
    return DEFAULTS;
  }

  @Override
  Object[] values() {
    return new Object[] {enabled, instantReplay, clipTicks, bufferTicks, bufferMegabytes, samplesPerSecond,
        clipThumbnails, keepRecordingAcrossServers, microphone, notifyClipSaved, highlightTailTicks, comboHits,
        offers, autoSaveHighlights, clipFolder, clipFolderLimitBytes, checkpointMegabytes, freeCameraCollision,
        exportFolder, ffmpegPath};
  }
}
