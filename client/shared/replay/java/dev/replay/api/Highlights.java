package dev.replay.api;

public interface Highlights {
  /**
   * Returns the open offer, or null if there is none.
   */
  ClipOffer offer();
  void accept();
  void decline();
}
