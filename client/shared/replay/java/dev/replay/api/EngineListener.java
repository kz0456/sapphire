package dev.replay.api;

public interface EngineListener {
  default void settingsChanged(EngineSettings settings) {}
  default void recorderChanged(RecorderStatus status) {}         // state or problem changed, not every tick
  default void clipSaved(LibraryItem clip) {}
  default void clipFailed(ReplayError error) {}
  default void recordingFinished(LibraryItem recording) {}
  default void highlight(Highlight highlight) {}
  default void offer(ClipOffer offer) {}                         // new, or the open one grew; same id
  default void offerClosed(ClipOffer offer, OfferEnd reason) {}
  default void libraryChanged() {}
  default void sessionClosed(ReplayError errorOrNull) {}
}
