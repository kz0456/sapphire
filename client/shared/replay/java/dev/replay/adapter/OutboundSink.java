package dev.replay.adapter;

/**
 * Receives the packets the game tried to send during a replay. They go nowhere.
 */
public interface OutboundSink {
  void dropped(Class<?> packetType);
}
