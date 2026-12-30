package dev.replay.engine;

import dev.replay.api.ClipOffer;
import dev.replay.api.EngineListener;
import dev.replay.api.EngineSettings;
import dev.replay.api.Highlight;
import dev.replay.api.LibraryItem;
import dev.replay.api.OfferEnd;
import dev.replay.api.RecorderStatus;
import dev.replay.api.ReplayError;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executor;
import java.util.function.Consumer;

/**
 * Passes each event to every listener in the next game loop.
 */
final class Events implements EngineListener {
  private final List<EngineListener> listeners = new CopyOnWriteArrayList<>();
  private final Executor loop;

  Events(Executor loop) {
    this.loop = loop;
  }

  void add(EngineListener listener) {
    if (listener != null && !listeners.contains(listener)) listeners.add(listener);
  }

  void remove(EngineListener listener) {
    listeners.remove(listener);
  }

  /**
   * Send an event with one task per listener, so one that throws does not keep it from the others.
   */
  private void send(Consumer<EngineListener> event) {
    for (EngineListener l : listeners)
      loop.execute(() -> {
        if (listeners.contains(l)) event.accept(l);
      });
  }

  @Override
  public void settingsChanged(EngineSettings settings) {
    send(l -> l.settingsChanged(settings));
  }

  @Override
  public void recorderChanged(RecorderStatus status) {
    send(l -> l.recorderChanged(status));
  }

  @Override
  public void clipSaved(LibraryItem clip) {
    send(l -> l.clipSaved(clip));
  }

  @Override
  public void clipFailed(ReplayError error) {
    send(l -> l.clipFailed(error));
  }

  @Override
  public void recordingFinished(LibraryItem recording) {
    send(l -> l.recordingFinished(recording));
  }

  @Override
  public void highlight(Highlight highlight) {
    send(l -> l.highlight(highlight));
  }

  @Override
  public void offer(ClipOffer offer) {
    send(l -> l.offer(offer));
  }

  @Override
  public void offerClosed(ClipOffer offer, OfferEnd reason) {
    send(l -> l.offerClosed(offer, reason));
  }

  @Override
  public void libraryChanged() {
    send(EngineListener::libraryChanged);
  }

  @Override
  public void sessionClosed(ReplayError errorOrNull) {
    send(l -> l.sessionClosed(errorOrNull));
  }
}
