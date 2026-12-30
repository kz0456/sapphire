package dev.replay.format;

import dev.replay.adapter.BlobId;

/**
 * Provides the bodies of chunk columns by their id.
 */
public interface ColumnSource {
  /**
   * Returns the deflated mask (4 bytes, big-endian) and raw body which {@link BlobId} is made from, or null if the id
   * is unknown.
   */
  byte[] deflated(BlobId id);

  /**
   * Returns the length {@link #deflated} inflates to.
   */
  int rawLength(BlobId id);
}
