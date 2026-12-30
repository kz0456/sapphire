package dev.replay.record;

import dev.replay.adapter.ColumnData;
import dev.replay.format.FileInfo;
import io.netty.channel.Channel;
import java.io.IOException;
import java.util.List;
import java.util.function.Consumer;

/**
 * Reads the state of the game for the recorder.
 *
 * <p>Also implemented by the version's {@code CaptureAdapter}. Must be called on the client thread.
 */
public interface GameInfo {
  /**
   * Add the player and the server, as far as they exist.
   */
  void describe(FileInfo info);

  /**
   * Add the size of the window, the GUI scale and the settings that change the picture.
   */
  void window(FileInfo info);

  /**
   * Returns the ID of the player's own entity, or -1 without one.
   */
  int playerId();
  int blockId(int x, int y, int z);

  /**
   * Returns the connection to the server, or null without one.
   */
  Channel channel();

  /**
   * Create the packets a recorder that starts late has missed, for state that only packets can tell.
   *
   * <p>The first one is the packet that created the world.
   */
  void missed(Consumer<byte[]> packets) throws IOException;

  /**
   * Returns the columns the game has loaded, each as {@code {x, z}}.
   */
  List<int[]> columns();

  /**
   * Returns the current state of a column, or null if it is gone.
   */
  ColumnData column(int x, int z);
}
