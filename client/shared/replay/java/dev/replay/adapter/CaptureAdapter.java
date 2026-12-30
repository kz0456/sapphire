package dev.replay.adapter;

import java.io.IOException;

/**
 * Reads the live game.
 *
 * <p>Must be used from the client thread unless stated otherwise.
 */
public interface CaptureAdapter {
  /**
   * Returns a {@code net.minecraft.network.Packet} as its id as a varint and its body.
   *
   * <p>The parameter is an {@link Object} because packets are only generic on 1.8.9. Must be called on the netty thread.
   */
  byte[] encode(Object packet) throws IOException;

  /**
   * Fill a snapshot from the live player, without allocating.
   *
   * @return Whether there is a player.
   */
  boolean player(PlayerSnapshot s);

  /**
   * Report the slots of the inventory, the cursor and the open container that changed since the last call.
   *
   * @param all Whether to report every slot instead.
   */
  void slots(boolean all, SlotSink out);

  /**
   * Capture everything except chunks, as packets that recreate it and state that is stored directly.
   *
   * <p>This takes less than a millisecond.
   */
  WorldState captureState();

  /**
   * Turn the captured state into the bytes of {@code StateCodec}.
   *
   * <p>Must be called on the worker thread that calls {@link #applied}.
   */
  byte[] encodeState(WorldState s) throws IOException;

  /**
   * Invoked for each packet the client applied, by the recorder and by playback, in order with {@link #encodeState}.
   *
   * <p>Remembers what cannot be read back from the game, such as join, respawn and spawn packets.
   */
  void applied(byte[] packet, int off, int len);

  /**
   * Forget what {@link #applied} remembered.
   *
   * <p>Used for a new connection and after playback jumped.
   */
  void forgetApplied();

  /**
   * Read the camera, its offsets, the perspective and the FOV used.
   */
  void view(ViewSample out, float partial);

  /**
   * Read the open screen with its text fields, scroll positions and cursor stack mode, and whether F1, F3 and the tab
   * list are active.
   */
  void screen(ScreenState out);

  /**
   * Returns the held keys as bits of {@link Keys}.
   */
  int heldKeys();
}
