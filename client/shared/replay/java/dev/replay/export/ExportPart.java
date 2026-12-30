package dev.replay.export;

import dev.replay.adapter.Adapters;
import dev.replay.adapter.RenderAdapter;
import dev.replay.api.EngineSettings;
import dev.replay.api.Exporter;
import dev.replay.api.FfmpegSetup;
import dev.replay.engine.EngineContext;
import dev.replay.engine.Part;
import dev.replay.render.PictureGrabber;
import dev.replay.render.PictureGrabberImpl;
import dev.replay.render.ScenePainter;
import dev.replay.render.ScenePainterImpl;
import java.util.concurrent.SynchronousQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

public final class ExportPart implements Part {
  private FfmpegSetupImpl setup;
  private ExporterImpl exporter;
  private ThreadPoolExecutor threads;

  @Override
  public void start(EngineContext context) {
    RenderAdapter render = Adapters.render;
    context.provide(ScenePainter.class, new ScenePainterImpl(render));
    context.provide(PictureGrabber.class, new PictureGrabberImpl(render, context::post));
    threads = new ThreadPoolExecutor(0, 64, 10, TimeUnit.SECONDS, new SynchronousQueue<>(), task -> {
      Thread thread = new Thread(task, "Replay export");
      thread.setDaemon(true);
      return thread;
    });
    setup = new FfmpegSetupImpl(context, threads);
    exporter = new ExporterImpl(context, render, setup, threads);
    context.provide(FfmpegSetup.class, setup);
    context.provide(Exporter.class, exporter);
  }

  @Override
  public void settingsChanged(EngineSettings before, EngineSettings now) {
    if (!before.ffmpegPath.equals(now.ffmpegPath)) setup.forget();
  }

  @Override
  public void shutdown() {
    exporter.shutdown();
    threads.shutdown();
    try {
      threads.awaitTermination(3, TimeUnit.SECONDS);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
    }
  }
}
