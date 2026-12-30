package dev.replay.engine;

import dev.replay.api.ExportEstimate;
import dev.replay.api.ExportJob;
import dev.replay.api.ExportProgress;
import dev.replay.api.FfmpegSetup;
import dev.replay.api.Job;
import dev.replay.api.RecorderStatus;
import dev.replay.api.ReplayError;
import dev.replay.api.SceneFrame;
import dev.replay.api.Thumbnail;
import java.io.File;
import java.lang.reflect.Proxy;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.Executor;

/**
 * Stands in for a service whose part is missing. Does nothing and reports this where a call can.
 */
final class Missing {
  private Missing() {}

  static <T> T service(Class<T> type, Executor loop, File folder) {
    ReplayError error = new ReplayError(ReplayError.Code.INTERNAL, type.getSimpleName() + " is missing", 0);
    return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] {type}, (self, method, args) -> {
      switch (method.getName()) {
        case "equals": return self == args[0];
        case "hashCode": return System.identityHashCode(self);
        case "toString": return error.detail;
        // Exporter returns no job here, rather than a failed one.
        case "running": return null;
        case "saveError": return null;
        default: return answer(method.getReturnType(), error, loop, folder);
      }
    }));
  }

  private static Object answer(Class<?> type, ReplayError error, Executor loop, File folder) {
    if (type == ReplayError.class) return error;
    if (type == ExportJob.class) return new FailedExport(loop, error);
    if (type == Job.class) {
      WorkJob<Object> job = new WorkJob<>(loop);
      job.fail(error);
      return job;
    }
    if (type == List.class) return Collections.emptyList();
    if (type == RecorderStatus.class) return RecorderStatus.off();
    if (type == Thumbnail.class) return Thumbnail.NOT_READY;
    if (type == FfmpegSetup.State.class) return FfmpegSetup.State.UNKNOWN;
    if (type == ExportEstimate.class) return new ExportEstimate(0, 0, 0, 0, -1, 0, error);
    if (type == File.class) return folder;
    if (type == long.class) return 0L;
    if (type == int.class) return 0;
    if (type == boolean.class) return false;
    return null;
  }

  private static final class FailedExport extends WorkJob<File> implements ExportJob {
    FailedExport(Executor loop, ReplayError error) {
      super(loop);
      fail(error);
    }

    @Override
    public ExportProgress status() {
      return new ExportProgress(ExportProgress.Phase.PREPARING, 0, 0, 0, 0, 0, 0, "", 0, null);
    }

    @Override
    public SceneFrame preview() {
      return SceneFrame.NONE;
    }
  }
}
