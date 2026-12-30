package dev.replay.format;

import dev.replay.adapter.BlobId;
import dev.replay.adapter.ColumnData;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

/**
 * The stored form of chunk column bodies, which is the section mask (big-endian) and then the raw body.
 */
final class Blobs {
  private Blobs() {}

  static byte[] join(int mask, byte[] raw) {
    byte[] body = new byte[raw.length + 4];
    ByteBuffer.wrap(body).putInt(mask).put(raw);
    return body;
  }

  static BlobId id(byte[] body) {
    try {
      ByteBuffer hash = ByteBuffer.wrap(MessageDigest.getInstance("SHA-256").digest(body));
      return new BlobId(hash.getLong(), hash.getLong());
    } catch (NoSuchAlgorithmException e) {
      // every version of Java has this
      throw new IllegalStateException(e);
    }
  }

  static ColumnData open(byte[] deflated, int off, int len, int rawLength, BlobId expected) throws IOException {
    if (rawLength < 4 || rawLength > Format.MAX_BODY) throw Format.damaged("column of " + rawLength + " bytes");
    byte[] body = Format.inflate(deflated, off, len, rawLength);
    if (expected != null && !expected.equals(id(body))) throw Format.damaged("column does not match its id");
    ColumnData data = new ColumnData();
    data.mask = ByteBuffer.wrap(body).getInt();
    data.raw = java.util.Arrays.copyOfRange(body, 4, body.length);
    return data;
  }
}
