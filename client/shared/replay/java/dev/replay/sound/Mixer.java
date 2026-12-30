package dev.replay.sound;

/**
 * Mixes sounds that play at the same time into 48 kHz stereo.
 *
 * <p>Must be used from a single thread.
 */
interface Mixer {
  int RATE = 48000;

  /**
   * Start a sound.
   *
   * <p>The gain and place are the ones {@link #set} takes.
   *
   * @param offsetSeconds How far into the sound it starts.
   * @return The source, or null if there is no room for it.
   */
  Object add(Pcm pcm, boolean loop, double offsetSeconds, float gain, float pitch, float[] place);

  /**
   * Change a sound.
   *
   * @param place The place relative to the ears, or null for the middle of the head.
   */
  void set(Object source, float gain, float pitch, float[] place);
  void remove(Object source);

  /**
   * Set the forward and up directions of the ears.
   */
  void turn(float[] forward, float[] up);

  /**
   * Fill the start of {@code out} with a number of sample pairs.
   */
  void render(float[] out, int frames);
  void close();
}
