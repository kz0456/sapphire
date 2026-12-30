package dev.replay.adapter;

import dev.replay.api.SoundGroup;
import net.minecraft.util.ResourceLocation;

public final class ResolvedSound {
  public ResourceLocation file;

  /**
   * The volume includes the player's settings but not the master volume. The sound is silent from {@code range} blocks
   * on.
   */
  public float volume, pitch, x, y, z, range;
  public boolean attenuated, loop, streamed;
  public SoundGroup group;

  /**
   * The entry which was chosen. Only used by the adapter.
   */
  public Object entry;
}
