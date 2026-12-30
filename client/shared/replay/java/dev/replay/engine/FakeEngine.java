package dev.replay.engine;

import dev.replay.api.Exporter;
import dev.replay.api.FfmpegSetup;
import dev.replay.api.Highlights;
import dev.replay.api.Library;
import dev.replay.api.Player;
import dev.replay.api.Projects;
import dev.replay.api.RecordingControl;
import dev.replay.api.ResourcePacks;
import dev.replay.api.Thumbnails;
import dev.replay.engine.fake.FakeExporter;
import dev.replay.engine.fake.FakeFfmpeg;
import dev.replay.engine.fake.FakeLibrary;
import dev.replay.engine.fake.FakePlayer;
import dev.replay.engine.fake.FakeProjects;
import dev.replay.engine.fake.FakeRecorder;
import dev.replay.engine.fake.FakeThumbnails;
import dev.replay.play.Packs;

/**
 * The whole API with made-up data, for building the UI.
 * Enabled with {@code -Dsapphire.replayFake=true}. More properties exist, each with the prefix sapphire.replayFake.
 * and listed with its default first:
 *
 * <pre>
 * library       normal, empty, many (500 items), slow (3 s until the first scan ends)
 * recorder      live, error (stops with a full disk), diskLow, microphone (its warning)
 * clip          ok, fail
 * offers        seconds between two offers, 0 means none
 * project       normal, damaged (the project "Broken" fails to load; others are fine anyway)
 * open          ok, fail
 * export        ok, fail, disk, noencoder, fallback, warnings
 * exportSeconds 20
 * ffmpeg        found, missing, slow (search takes 4 s)
 * download      ok, fail, hash
 * </pre>
 *
 * <p>Its files are in replays-fake in the game folder: the settings, and a small dummy for each finished export.
 */
public final class FakeEngine implements Part {
  @Override
  public void start(EngineContext context) {
    FakeProjects projects = new FakeProjects(context);
    FakeLibrary library = new FakeLibrary(context, projects);
    projects.fill(library.items());
    FakeRecorder recorder = new FakeRecorder(context, library);
    FakePlayer player = new FakePlayer(context, library);
    FakeFfmpeg ffmpeg = new FakeFfmpeg(context);
    context.provide(Library.class, library);
    context.provide(Projects.class, projects);
    context.provide(RecordingControl.class, recorder);
    context.provide(Highlights.class, recorder);
    context.provide(Player.class, player);
    context.provide(FfmpegSetup.class, ffmpeg);
    context.provide(Exporter.class, new FakeExporter(context, ffmpeg));
    context.provide(Thumbnails.class, new FakeThumbnails());
    context.provide(ResourcePacks.class, new Packs());
  }
}
