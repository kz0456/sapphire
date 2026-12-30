package dev.replay.adapter;

import java.io.IOException;

/**
 * Reads and writes the wire format, where a packet is its id as a varint and its body.
 *
 * <p>No Minecraft state is read, so this can be used from any thread.
 */
public interface WireAdapter {
  /**
   * Returns the protocol version, either 5 or 47.
   */
  int protocol();

  /**
   * Returns the game version, either "1.7.10" or "1.8.9".
   */
  String gameVersion();

  /**
   * Look up the kind of a packet. Unknown packets are {@code OTHER}.
   */
  PacketKind kind(int packetId);

  /**
   * Apply one packet to the recorder's copy of the chunks. Kinds that do not touch chunks are ignored.
   */
  void applyToChunks(byte[] packet, int off, int len, ChunkStore store) throws IOException;

  /**
   * Create a full-chunk packet for a column.
   *
   * <p>On 1.8.9 this is a bulk packet with one chunk if the column has no sections.
   */
  byte[] chunkPacket(int x, int z, ColumnData data, boolean sky) throws IOException;
  byte[] unloadPacket(int x, int z);

  /**
   * Returns the id of the entity this packet creates, or -1 if there is none. Used for the spawn cache.
   */
  int spawnedEntity(byte[] packet, int off, int len);

  /**
   * Returns the ids of the entities this packet removes. Empty if there are none.
   */
  int[] removedEntities(byte[] packet, int off, int len);

  /**
   * Whether playback may feed this packet to the client.
   *
   * <p>This is not the case for disconnect, compression, resource pack request, keep alive and chat packets.
   */
  boolean playable(int packetId);
}
