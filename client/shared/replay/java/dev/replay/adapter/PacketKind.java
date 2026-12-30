package dev.replay.adapter;

public enum PacketKind {
  JOIN, RESPAWN, CHUNK, CHUNK_BULK, BLOCK, MULTI_BLOCK, EXPLOSION, SPAWN, DESTROY, MAP, CHAT, POSITION, PAYLOAD,

  /**
   * A packet handled on the network thread, which never reaches the client thread's queue.
   */
  NETTY_ONLY,
  OTHER
}
