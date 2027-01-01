package dev.replay.engine.fake;

import dev.replay.api.Clip;
import dev.replay.api.Job;
import dev.replay.api.LibraryItem;
import dev.replay.api.Player;
import dev.replay.api.PlayerSession;
import dev.replay.api.Project;
import dev.replay.api.ReplayError;
import dev.replay.api.Speed;
import dev.replay.engine.EngineContext;
import dev.replay.engine.WorkJob;
import java.util.Collections;
import net.minecraft.client.Minecraft;

public final class FakePlayer implements Player {
  private final EngineContext context;
  private final FakeLibrary library;
  private FakeSession session;

  public FakePlayer(EngineContext context, FakeLibrary library) {
    this.context = context;
    this.library = library;
  }

  @Override
  public Job<PlayerSession> open(Project project, double timelineTick) {
    if (Minecraft.getMinecraft().theWorld != null) return context.failed(ReplayError.of(ReplayError.Code.IN_WORLD));
    if (project.clips.isEmpty()) return context.failed(ReplayError.of(ReplayError.Code.PROJECT_EMPTY));
    WorkJob<PlayerSession> job = context.job();
    Fake.run(context, job, 1.2, () -> {
      if (Fake.is("open", "fail")) {
        job.fail(ReplayError.of(ReplayError.Code.LOAD_TIMEOUT));
        return;
      }
      if (session != null) session.close(null);
      session = new FakeSession(context, project, timelineTick, () -> session = null);
      job.done(session);
    });
    return job;
  }

  @Override
  public Job<PlayerSession> open(LibraryItem item) {
    if (library.find(item.id) == null) return context.failed(ReplayError.of(ReplayError.Code.FILE_MISSING));
    if (!item.playable()) return context.failed(ReplayError.of(FakeLibrary.reason(item.health)));
    Clip clip = new Clip(1, item.id, item.startTick, item.endTick, item.startTick, item.endTick, Speed.NORMAL, 0, 0, 0, 1, null, null,
        null, false, null, null);
    return open(new Project(item.name, Collections.singletonList(clip), null, null, 2, null), 0);
  }

  @Override
  public PlayerSession session() {
    return session;
  }
}
