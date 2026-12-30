package dev.sui.social;

import java.io.IOException;
import java.math.BigInteger;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Arrays;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * Sealed calls to Sapphire's service on top of HTTPS, so that a proxy on the player's own PC sees neither the call nor
 * the reply.
 *
 * <p>This is the same protocol as {@code sealed()} in the service (sapphire_api.py), byte for byte:
 *
 * <pre>
 * request = 0x01 | client public key (32) | nonce (16) | ciphertext | tag (32)
 * reply   = nonce (16) | ciphertext | tag (32)
 * keys    = HMAC-SHA256 expand of X25519(client, server), salted with both public keys:
 * request cipher, request tag, reply cipher, reply tag
 * cipher  = XOR with HMAC-SHA256(cipher key, nonce | block counter)
 * tag     = HMAC-SHA256(tag key, everything before the tag)
 * </pre>
 *
 * <p>Every call uses a new key pair, so only the service whose public key is pinned below can open or answer it. X25519 is
 * written out here because the mods are compiled for Java 8, which has no API for it.
 */
public final class Sealed {
  /**
   * The public key of the service, printed by "sapphire_api.py admin sealed-key" on the server.
   */
  static final String PINNED = "c372ddd1d9b52f6a7e2ac2a434c2398c9517e5f21416160709df740d4e4d5f33";

  private static final int VERSION = 1;
  private static final BigInteger P = BigInteger.ONE.shiftLeft(255).subtract(BigInteger.valueOf(19));
  private static final BigInteger A24 = BigInteger.valueOf(121665);
  private static final byte[] LABEL = "sapphire sealed v1".getBytes(java.nio.charset.StandardCharsets.US_ASCII);
  private static final SecureRandom RANDOM = new SecureRandom();

  private Sealed() {}

  /**
   * One call, with the bytes to send and the keys to open the reply.
   */
  public static final class Call {
    public final byte[] request;
    private final byte[] replyCipher, replyTag;

    private Call(byte[] request, byte[] replyCipher, byte[] replyTag) {
      this.request = request;
      this.replyCipher = replyCipher;
      this.replyTag = replyTag;
    }

    /**
     * Returns the plain bytes of the reply.
     *
     * <p>Throws if it was not sealed by the service for this call.
     */
    public byte[] open(byte[] reply) throws IOException {
      return unseal(replyCipher, replyTag, reply, 0);
    }
  }

  /**
   * Returns the pinned key as bytes, or null if this build has none, which turns sealed calls off.
   */
  static byte[] key(String hex) {
    if (hex == null || hex.length() != 64) return null;
    byte[] key = new byte[32];
    for (int i = 0; i < 32; i++) {
      int hi = Character.digit(hex.charAt(2 * i), 16), lo = Character.digit(hex.charAt(2 * i + 1), 16);
      if (hi < 0 || lo < 0) return null;
      key[i] = (byte) (hi << 4 | lo);
    }
    for (byte b : key) if (b != 0) return key;
    return null;
  }

  public static Call seal(byte[] serverPublic, byte[] plain) throws IOException {
    byte[] secret = new byte[32];
    RANDOM.nextBytes(secret);
    byte[] clientPublic = publicKey(secret);
    byte[] shared = x25519(secret, serverPublic);
    Arrays.fill(secret, (byte) 0);
    boolean zero = true;
    for (byte b : shared) zero &= b == 0;
    if (zero) throw new IOException("bad service key");
    byte[][] keys = keys(shared, clientPublic, serverPublic);
    byte[] prefix = new byte[33];
    prefix[0] = VERSION;
    System.arraycopy(clientPublic, 0, prefix, 1, 32);
    return new Call(seal(keys[0], keys[1], plain, prefix), keys[2], keys[3]);
  }

  static byte[][] keys(byte[] shared, byte[] clientPublic, byte[] serverPublic) {
    byte[] prk = hmac(concat(clientPublic, serverPublic), shared);
    byte[][] out = new byte[4][];
    byte[] block = new byte[0];
    for (int i = 0; i < 4; i++) {
      block = hmac(prk, concat(block, LABEL, new byte[] {(byte) (i + 1)}));
      out[i] = block;
    }
    return out;
  }

  static byte[] seal(byte[] cipherKey, byte[] tagKey, byte[] plain, byte[] prefix) {
    byte[] nonce = new byte[16];
    RANDOM.nextBytes(nonce);
    byte[] body = concat(prefix, nonce, stream(cipherKey, nonce, plain));
    return concat(body, hmac(tagKey, body));
  }

  static byte[] unseal(byte[] cipherKey, byte[] tagKey, byte[] sealed, int prefixLength) throws IOException {
    if (sealed.length < prefixLength + 16 + 32) throw new IOException("bad reply from Sapphire");
    byte[] body = Arrays.copyOf(sealed, sealed.length - 32);
    byte[] tag = Arrays.copyOfRange(sealed, sealed.length - 32, sealed.length);
    if (!MessageDigest.isEqual(hmac(tagKey, body), tag)) throw new IOException("bad reply from Sapphire");
    byte[] nonce = Arrays.copyOfRange(body, prefixLength, prefixLength + 16);
    return stream(cipherKey, nonce, Arrays.copyOfRange(body, prefixLength + 16, body.length));
  }

  private static byte[] stream(byte[] key, byte[] nonce, byte[] data) {
    byte[] out = new byte[data.length];
    byte[] counter = new byte[20];
    System.arraycopy(nonce, 0, counter, 0, 16);
    try {
      Mac mac = Mac.getInstance("HmacSHA256");
      mac.init(new SecretKeySpec(key, "HmacSHA256"));
      for (int i = 0, block = 0; i < data.length; i += 32, block++) {
        counter[16] = (byte) (block >>> 24);
        counter[17] = (byte) (block >>> 16);
        counter[18] = (byte) (block >>> 8);
        counter[19] = (byte) block;
        byte[] pad = mac.doFinal(counter);
        for (int j = 0; j < 32 && i + j < data.length; j++) out[i + j] = (byte) (data[i + j] ^ pad[j]);
      }
    } catch (GeneralSecurityException e) {
      throw new IllegalStateException(e);
    }
    return out;
  }

  private static byte[] hmac(byte[] key, byte[] data) {
    try {
      Mac mac = Mac.getInstance("HmacSHA256");
      mac.init(new SecretKeySpec(key, "HmacSHA256"));
      return mac.doFinal(data);
    } catch (GeneralSecurityException e) {
      throw new IllegalStateException(e);
    }
  }

  private static byte[] concat(byte[]... parts) {
    int n = 0;
    for (byte[] p : parts) n += p.length;
    byte[] out = new byte[n];
    int at = 0;
    for (byte[] p : parts) {
      System.arraycopy(p, 0, out, at, p.length);
      at += p.length;
    }
    return out;
  }

  static byte[] publicKey(byte[] secret) {
    byte[] nine = new byte[32];
    nine[0] = 9;
    return x25519(secret, nine);
  }

  static byte[] x25519(byte[] scalar, byte[] u) {
    byte[] k = scalar.clone();
    k[0] &= (byte) 248;
    k[31] &= 127;
    k[31] |= 64;
    BigInteger n = littleEndian(k);
    byte[] uu = u.clone();
    uu[31] &= 127;
    BigInteger x1 = littleEndian(uu);
    BigInteger x2 = BigInteger.ONE, z2 = BigInteger.ZERO, x3 = x1, z3 = BigInteger.ONE;
    boolean swap = false;
    for (int t = 254; t >= 0; t--) {
      boolean bit = n.testBit(t);
      if (swap ^ bit) {
        BigInteger x = x2; x2 = x3; x3 = x;
        BigInteger z = z2; z2 = z3; z3 = z;
      }
      swap = bit;
      BigInteger a = x2.add(z2).mod(P), b = x2.subtract(z2).mod(P);
      BigInteger aa = a.multiply(a).mod(P), bb = b.multiply(b).mod(P);
      BigInteger e = aa.subtract(bb).mod(P);
      BigInteger c = x3.add(z3).mod(P), d = x3.subtract(z3).mod(P);
      BigInteger da = d.multiply(a).mod(P), cb = c.multiply(b).mod(P);
      BigInteger sum = da.add(cb), diff = da.subtract(cb);
      x3 = sum.multiply(sum).mod(P);
      z3 = x1.multiply(diff.multiply(diff)).mod(P);
      x2 = aa.multiply(bb).mod(P);
      z2 = e.multiply(aa.add(A24.multiply(e))).mod(P);
    }
    if (swap) {
      x2 = x3;
      z2 = z3;
    }
    BigInteger result = x2.multiply(z2.modPow(P.subtract(BigInteger.valueOf(2)), P)).mod(P);
    byte[] big = result.toByteArray();
    byte[] out = new byte[32];
    for (int i = 0; i < 32 && i < big.length; i++) out[i] = big[big.length - 1 - i];
    return out;
  }

  private static BigInteger littleEndian(byte[] bytes) {
    byte[] big = new byte[bytes.length + 1];
    for (int i = 0; i < bytes.length; i++) big[bytes.length - i] = bytes[i];
    return new BigInteger(big);
  }
}
