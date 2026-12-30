package dev.replay.record;

import dev.replay.adapter.Adapters;
import dev.replay.api.ClipOffer;
import dev.replay.api.EngineSettings;
import dev.replay.api.Highlights;
import dev.replay.api.RecorderStatus;
import dev.replay.api.RecordingControl;
import dev.replay.api.ReplayError;
import dev.replay.engine.EngineContext;
import dev.replay.engine.Part;

/**
 * The part for recording.
 *
 * <p>The recorder only exists while the module is switched on.
 */
public final class RecordPart implements Part, RecordingControl, Highlights {
  private EngineContext context;
  private Recorder recorder;

  @Override
  public void start(EngineContext context) {
    this.context = context;
    if (Adapters.capture == null || Adapters.wire == null) throw new IllegalStateException("No adapter for this version");
    context.provide(RecordingControl.class, this);
    context.provide(Highlights.class, this);
    if (context.settings().enabled) open();
  }

  private void open() {
    recorder = new Recorder(context, Adapters.capture, Adapters.wire);
    RecordHooks.recorder = recorder;
  }

  @Override
  public void settingsChanged(EngineSettings before, EngineSettings now) {
    if (recorder != null && !now.enabled) {
      RecordHooks.recorder = null;
      recorder.close(false);
      recorder = null;
    } else if (recorder == null && now.enabled) {
      open();
    } else if (recorder != null) {
      recorder.changed(before, now);
    }
  }

  @Override
  public void shutdown() {
    if (recorder == null) return;
    RecordHooks.recorder = null;
    recorder.close(true);
  }

  private static ReplayError off() {
    return ReplayError.of(ReplayError.Code.NOT_IN_WORLD);
  }

  @Override
  public RecorderStatus status() {
    return recorder == null ? RecorderStatus.off() : recorder.status();
  }

  @Override
  public ReplayError start() {
    return recorder == null ? off() : recorder.start();
  }

  @Override
  public ReplayError stop() {
    return recorder == null ? ReplayError.of(ReplayError.Code.NOTHING_BUFFERED) : recorder.stop();
  }

  @Override
  public void pause() {
    if (recorder != null) recorder.pause();
  }

  @Override
  public void resume() {
    if (recorder != null) recorder.resume();
  }

  @Override
  public void cancel() {
    if (recorder != null) recorder.cancel();
  }

  @Override
  public ReplayError clip() {
    return recorder == null ? off() : recorder.clip();
  }

  @Override
  public ReplayError clip(int lengthTicks) {
    return recorder == null ? off() : recorder.clip(lengthTicks);
  }

  @Override
  public ReplayError mark(String label) {
    return recorder == null ? off() : recorder.mark(label);
  }

  @Override
  public ClipOffer offer() {
    return recorder == null ? null : recorder.offer();
  }

  @Override
  public void accept() {
    if (recorder != null) recorder.accept();
  }

  @Override
  public void decline() {
    if (recorder != null) recorder.decline();
  }
}
