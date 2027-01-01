package dev.replay.play;

import dev.replay.adapter.Adapters;
import dev.replay.api.CameraPose;
import dev.replay.api.Clip;
import dev.replay.api.Job;
import dev.replay.api.LibraryItem;
import dev.replay.api.Player;
import dev.replay.api.PlayerSession;
import dev.replay.api.Project;
import dev.replay.api.ReplayError;
import dev.replay.api.Speed;
import dev.replay.engine.EngineContext;
import dev.replay.engine.EngineImpl;
import dev.replay.engine.WorkJob;
import dev.sapphire.replay.ReplayState;
import java.util.Collections;
import net.minecraft.client.Minecraft;

/**
 * Opens projects and gives the open session to the exporter.
 */
final class PlayerImpl implements Player, FrameSource {
  private static final double TIMEOUT = 60;

  private final EngineContext context;
  private final Packs packs;
  private Session session;
  private WorkJob<PlayerSession> opening;

  PlayerImpl(EngineContext context, Packs packs) {
    this.context = context;
    this.packs = packs;
  }

  /**
   * Whether the player is in a world.
   *
   * <p>A replay would disconnect them from their server.
   */
  private static boolean inWorld() {
    return Minecraft.getMinecraft().theWorld != null && !ReplayState.active;
  }

  @Override
  public Job<PlayerSession> open(Project project, double timelineTick) {
    if (inWorld()) return context.failed(ReplayError.of(ReplayError.Code.IN_WORLD));
    if (project == null || project.clips.isEmpty()) return context.failed(ReplayError.of(ReplayError.Code.PROJECT_EMPTY));
    if (!(Adapters.world instanceof Game)) return context.failed(new ReplayError(ReplayError.Code.INTERNAL, "no world adapter", 0));
    if (opening != null) opening.cancel();
    WorkJob<PlayerSession> job = context.job();
    opening = job;
    Sources sources = new Sources(context);
    sources.load(project);
    job.onCancel(sources::close);
    context.post(() -> read(job, sources, project, timelineTick));
    return job;
  }

  /**
   * Wait for the files.
   *
   * <p>Nothing in the game has changed yet at this point.
   */
  private void read(WorkJob<PlayerSession> job, Sources sources, Project project, double time) {
    if (job.state() != Job.State.RUNNING) return;
    if (sources.loading()) {
      context.post(() -> read(job, sources, project, time));
      return;
    }
    ReplayError error = sources.nothing();
    if (error == null && inWorld()) error = ReplayError.of(ReplayError.Code.IN_WORLD);
    if (error != null) {
      sources.close();
      job.fail(error);
      return;
    }
    if (session() != null) {
      session.close(() -> read(job, sources, project, time));
      return;
    }
    Session next;
    try {
      next = new Session(context, (Game) Adapters.world, packs, sources, project, time);
    } catch (RuntimeException | LinkageError e) {
      EngineImpl.LOG.error("The replay did not open", e);
      sources.close();
      job.fail(ReplayError.of(ReplayError.Code.INTERNAL, e));
      return;
    }
    session = next;
    job.onCancel(() -> context.post(() -> next.close(null)));
    wait(job, next, System.nanoTime(), 0);
  }

  /**
   * Wait until there is a picture to show.
   */
  private void wait(WorkJob<PlayerSession> job, Session next, long since, double progress) {
    if (job.state() != Job.State.RUNNING) return;
    if (next.closed()) {
      job.fail(next.reason() == null ? ReplayError.of(ReplayError.Code.INTERNAL) : next.reason());
      return;
    }
    if (next.begun()) {
      job.done(next);
      return;
    }
    double reached = next.seekProgress();
    job.progress(reached);
    long start = reached > progress ? System.nanoTime() : since;
    if (System.nanoTime() - start > TIMEOUT * 1e9) {
      next.fail(ReplayError.of(ReplayError.Code.LOAD_TIMEOUT));
    }
    context.post(() -> wait(job, next, start, Math.max(progress, reached)));
  }

  @Override
  public Job<PlayerSession> open(LibraryItem item) {
    if (item == null) return context.failed(ReplayError.of(ReplayError.Code.FILE_MISSING));
    if (!item.playable()) return context.failed(refusal(item));
    Clip clip = new Clip(1, item.id, item.startTick, item.endTick, item.startTick, item.endTick, Speed.NORMAL, 0, 0, 0, 1, null, null,
        null, false, null, null);
    return open(new Project(item.name, Collections.singletonList(clip), null, null, 2, null), 0);
  }

  private static ReplayError refusal(LibraryItem item) {
    switch (item.health) {
      case WRONG_VERSION: return new ReplayError(ReplayError.Code.WRONG_VERSION, item.gameVersion, 0);
      case NEWER_FORMAT: return ReplayError.of(ReplayError.Code.NEWER_FORMAT);
      case UNREADABLE: return ReplayError.of(ReplayError.Code.FILE_DAMAGED);
      default: return ReplayError.of(ReplayError.Code.FILE_EMPTY);
    }
  }

  @Override
  public Session session() {
    if (session != null && session.closed()) session = null;
    return session;
  }

  void shutdown() {
    if (session() != null) session.shutdown();
  }

  private Session open() {
    Session now = session();
    if (now == null) throw new IllegalStateException("no replay is open");
    return now;
  }

  @Override
  public void begin(Project project, Runnable eachLoop) {
    open().begin(project, eachLoop);
  }

  @Override
  public void prepare(int clipIndex, int sourceTick, boolean fresh) {
    open().prepare(clipIndex, sourceTick, fresh);
  }

  @Override
  public boolean ready() {
    return open().ready();
  }

  @Override
  public void advanceTo(double sourceTick) {
    open().advanceTo(sourceTick);
  }

  @Override
  public float partial() {
    return open().partial();
  }

  @Override
  public CameraPose pose() {
    return open().pose();
  }

  @Override
  public CameraPose ears() {
    return open().ears();
  }

  @Override
  public void end() {
    if (session() != null) session.end();
  }
}
