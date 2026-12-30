package dev.replay.sound;

import dev.replay.adapter.Adapters;
import dev.replay.api.CameraPose;
import dev.replay.api.ExportSettings;
import dev.replay.api.Job;
import dev.replay.api.Project;
import dev.replay.api.ReplayError;
import dev.replay.api.ReplayError.Code;
import dev.replay.engine.EngineContext;
import dev.replay.engine.EngineImpl;
import dev.replay.engine.WorkJob;
import java.io.File;
import java.io.IOException;

/**
 * Notes the sounds while the pictures are made and mixes them afterwards, which takes a second for ten minutes.
 */
final class SoundRecorderImpl implements SoundRecorder {
  private final EngineContext context;
  private SoundLog log;
  private Project project;
  private long samples;
  private File game;
  private File voice;
  private volatile boolean simple;

  SoundRecorderImpl(EngineContext context) {
    this.context = context;
  }

  @Override
  public void begin(Project project, ExportSettings settings, long samples, File pcm, File microphone) {
    this.project = project;
    this.samples = samples;
    game = pcm;
    voice = microphone;
    log = new SoundLog(project);
    SoundLog.use(log);
  }

  @Override
  public void frame(long samplePosition, int clipIndex, CameraPose listener) {
    log.ear(clipIndex, samplePosition, listener);
  }

  @Override
  public void voice(byte[] payload) {
    if (log != null) log.voice(payload);
  }

  @Override
  public void jump() {
    log.jump();
  }

  @Override
  public Job<Long> finish() {
    SoundLog done = log;
    abort();
    WorkJob<Long> job = context.job();
    Film film = new Film(project, samples);
    File pcm = game, spoken = voice;
    Thread thread = new Thread(() -> {
      try {
        new Mixdown(done, film, new Pcm.Files(), this::mixer, () -> job.state() != Job.State.RUNNING)
            .run(pcm, spoken, job::progress);
        if (job.state() == Job.State.RUNNING) job.done(film.length);
      } catch (IOException e) {
        job.fail(new ReplayError(Code.IO, e.toString(), 0));
      } catch (RuntimeException | LinkageError | OutOfMemoryError e) {
        EngineImpl.LOG.error("Mixing the sound of an export", e);
        job.fail(new ReplayError(Code.INTERNAL, e.toString(), 0));
      }
    }, "Replay sound");
    thread.setDaemon(true);
    thread.start();
    return job;
  }

  private Mixer mixer() {
    if (!simple) {
      try {
        return new LoopbackMixer();
      } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
        EngineImpl.LOG.info("Exports get a simple sound mix: {}", e.toString());
        simple = true;
      }
    }
    return new JavaMixer();
  }

  @Override
  public boolean simple() {
    return simple;
  }

  @Override
  public void abort() {
    log = null;
    SoundLog.use(null);
  }
}
