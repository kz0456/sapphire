package dev.replay.engine;

import java.io.File;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.loader.api.FabricLoader;

public final class ReplayMod implements ClientModInitializer {
  /**
   * Whether made-up data is used.
   *
   * <p>Never the case in a release, as the classes are not in the jar (see build.gradle).
   */
  public static boolean fake;

  @Override
  public void onInitializeClient() {
    fake = Boolean.getBoolean("sapphire.replayFake") && FabricLoader.getInstance().getModContainer("replay").get()
        .findPath("dev/replay/engine/FakeEngine.class").isPresent();
    File game = FabricLoader.getInstance().getGameDir().toFile();
    EngineImpl.start(new File(game, fake ? "replays-fake" : "replays"), fake ? EngineImpl.FAKE_PARTS : EngineImpl.PARTS);
    if (fake) EngineImpl.LOG.info("Clips run on made-up data");
  }
}
