package dev.replay.adapter;

/**
 * Drives a replay world.
 *
 * <p>Must be used from the client thread.
 */
public interface WorldAdapter {
  /**
   * Create the fake connection and the play handler, without loading a world.
   */
  Object openConnection(PlayerIdentity who, OutboundSink sink);

  /**
   * Decode and apply a packet. A bad packet is logged and skipped.
   */
  void feed(byte[] packet, boolean inTick);
  void closeConnection();
  boolean worldReady();

  void clearState();
  void restoreState(byte[] encodedState);
  void relight(int x, int y, int z);
  void prePlayer(PlayerSnapshot prev, PlayerSnapshot cur);
  void postPlayer(PlayerSnapshot prev, PlayerSnapshot cur);
  void applySlot(int slot, byte[] item);

  /**
   * Run {@code Minecraft.runTick} with the scene's screen and without input.
   */
  void runTick();

  /**
   * Set the state of the key bindings and send key events to Sui.
   */
  void keys(int held, int pressedKey);
  void setBlock(int x, int y, int z, int stateId, int flags);
  int blockState(int x, int y, int z);
  void effect(int type, int x, int y, int z, int data);
  void hitParticle(int x, int y, int z, int face);
  void crack(int x, int y, int z, int stage);
  void chatLine(int id, String json, int ageTicks);
  void actionBar(String text, boolean rainbow);
  void openScreen(int kind, ScreenState state);
  void screenState(ScreenState state);
  void closeScreen();

  /**
   * Replace the time of day. The day number stays the same.
   *
   * @param ticks The time to show, or -1 for the recorded one.
   */
  void timeOfDay(int ticks);

  /**
   * Seed the random generators of the world, its entities and its particles.
   */
  void seed(long seed);

  /**
   * Unload the world and clean up.
   */
  void leaveWorld();
}
