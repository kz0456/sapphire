package dev.replay.play;

import dev.replay.api.Player;
import dev.replay.api.ResourcePacks;
import dev.replay.engine.EngineContext;
import dev.replay.engine.Part;

/**
 * The part for playback, which is the replay world, the playhead and the cameras.
 */
public final class PlayPart implements Part {
  private PlayerImpl player;

  @Override
  public void start(EngineContext context) {
    Packs packs = new Packs();
    player = new PlayerImpl(context, packs);
    context.provide(ResourcePacks.class, packs);
    context.provide(Player.class, player);
    context.provide(FrameSource.class, player);
  }

  @Override
  public void shutdown() {
    player.shutdown();
  }
}
