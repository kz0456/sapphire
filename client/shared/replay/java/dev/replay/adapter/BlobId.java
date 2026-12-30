package dev.replay.adapter;

/**
 * The first 16 bytes of the SHA-256 of a chunk column, taken from its mask (4 bytes, big-endian) and then its raw body.
 */
public final class BlobId {
  public final long high, low;

  public BlobId(long high, long low) {
    this.high = high;
    this.low = low;
  }

  @Override
  public boolean equals(Object other) {
    return other instanceof BlobId && ((BlobId) other).high == high && ((BlobId) other).low == low;
  }

  @Override
  public int hashCode() {
    return (int) high;
  }
}
