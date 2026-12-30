package dev.replay.format;

import dev.replay.adapter.PlayerIdentity;
import dev.replay.api.Highlight;
import dev.replay.api.Span;
import java.util.ArrayList;
import java.util.List;

/**
 * What is known about a file.
 *
 * <p>The writer fills the first part. The rest comes from the log.
 */
public final class FileInfo {
  public int protocol, startTick, endTick, entityId, width, height, guiScale, renderDistance;
  public float fovSetting;
  public boolean viewBob;
  public long createdMillis;

  /**
   * The server is empty in single-player.
   */
  public String gameVersion = "", server = "";
  public PlayerIdentity player = new PlayerIdentity();
  public List<Highlight> marks = new ArrayList<>();
  public List<Span> takes = new ArrayList<>(), screens = new ArrayList<>(), breaks = new ArrayList<>(),
      damaged = new ArrayList<>();

  /**
   * The ticks of the keyframes.
   */
  public int[] keyframes = {};

  /**
   * The activity from 0 to 1 for every 10 ticks since {@code startTick}.
   */
  public float[] activity = {};

  /**
   * Whether there are {@code VOICE} entries.
   */
  public boolean microphone;
}
