package dev.replay.engine.fake;

import dev.replay.engine.EngineContext;
import dev.replay.engine.WorkJob;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import net.fabricmc.loader.api.FabricLoader;

final class Fake {
  private Fake() {}

  static String option(String name, String normal) {
    return System.getProperty("sapphire.replayFake." + name, normal);
  }

  static boolean is(String name, String value) {
    return option(name, "").equals(value);
  }

  static double seconds() {
    return System.nanoTime() / 1e9;
  }

  /**
   * Run a step once per game loop until it returns false.
   */
  static void each(EngineContext context, BooleanSupplier step) {
    context.post(() -> {
      if (step.getAsBoolean()) each(context, step);
    });
  }

  /**
   * Create a job which progresses by itself and ends with a result, or with what the supplier did to the job.
   */
  static <T> WorkJob<T> timed(EngineContext context, double seconds, Supplier<T> result) {
    WorkJob<T> job = context.job();
    run(context, job, seconds, () -> job.done(result.get()));
    return job;
  }

  static void run(EngineContext context, WorkJob<?> job, double seconds, Runnable atEnd) {
    double start = seconds();
    each(context, () -> {
      if (job.state() != dev.replay.api.Job.State.RUNNING) return false;
      double part = (seconds() - start) / seconds;
      job.progress(Math.min(0.99, part));
      job.eta((long) (Math.max(0, 1 - part) * seconds * 1000));
      if (part < 1) return true;
      atEnd.run();
      return false;
    });
  }

  static String gameVersion() {
    return FabricLoader.getInstance().getModContainer("minecraft")
        .map(m -> m.getMetadata().getVersion().getFriendlyString()).orElse("1.8.9");
  }
}
