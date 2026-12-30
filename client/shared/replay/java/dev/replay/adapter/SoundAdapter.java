package dev.replay.adapter;

import dev.replay.api.CameraPose;
import java.io.IOException;
import java.io.InputStream;
import net.minecraft.client.audio.ISound;
import net.minecraft.util.ResourceLocation;

/**
 * Looks up sounds.
 *
 * <p>Must be used from the client thread.
 */
public interface SoundAdapter {
  /**
   * Pick the variant of a sound and resolve its file, volume without the master volume, pitch and attenuation.
   *
   * <p>The same seed gives the same variant. Returns null if there is nothing to play.
   */
  ResolvedSound resolve(ISound sound, long seed);

  /**
   * Tick a moving sound and store where it is now.
   *
   * @return Whether the sound is still playing.
   */
  boolean update(ISound sound, ResolvedSound now);

  /**
   * Open a file from the resource packs which are loaded.
   */
  InputStream open(ResourceLocation file) throws IOException;
  void play(String name, float x, float y, float z, float volume, float pitch, boolean ui);
  void stopAll();

  /**
   * Whether the sound system is running.
   *
   * <p>It restarts after other resource packs were loaded, and nothing can be heard until then.
   */
  boolean ready();
  void pause(boolean paused);
  void listener(CameraPose pose);
}
