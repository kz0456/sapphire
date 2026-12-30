package dev.replay.sound;

/**
 * Encodes and decodes 20 ms frames of 48 kHz mono speech as IMA ADPCM with 4 bits per sample.
 *
 * <p>Every frame starts with its own predictor (2 bytes, little-endian) and step index (1 byte), so frames can be left out
 * or decoded alone.
 */
public final class ImaAdpcm {
  public static final int SAMPLES = 960;
  public static final int BYTES = 3 + SAMPLES / 2;

  private static final int[] INDEX = {-1, -1, -1, -1, 2, 4, 6, 8};
  private static final int[] STEP = {
    7, 8, 9, 10, 11, 12, 13, 14, 16, 17, 19, 21, 23, 25, 28, 31, 34, 37, 41, 45, 50, 55, 60, 66, 73, 80, 88, 97, 107,
    118, 130, 143, 157, 173, 190, 209, 230, 253, 279, 307, 337, 371, 408, 449, 494, 544, 598, 658, 724, 796, 876, 963,
    1060, 1166, 1282, 1411, 1552, 1707, 1878, 2066, 2272, 2499, 2749, 3024, 3327, 3660, 4026, 4428, 4871, 5358, 5894,
    6484, 7132, 7845, 8630, 9493, 10442, 11487, 12635, 13899, 15289, 16818, 18500, 20350, 22385, 24623, 27086, 29794,
    32767
  };

  private int predictor;
  private int index;

  /**
   * Create an encoder or decoder. Each stream needs its own.
   */
  public ImaAdpcm() {}

  public byte[] encode(short[] pcm, int off) {
    byte[] out = new byte[BYTES];
    out[0] = (byte) predictor;
    out[1] = (byte) (predictor >> 8);
    out[2] = (byte) index;
    for (int i = 0; i < SAMPLES; i++) {
      int diff = pcm[off + i] - predictor;
      int code = diff < 0 ? 8 : 0;
      diff = Math.abs(diff);
      int step = STEP[index];
      for (int bit = 4; bit != 0; bit >>= 1, step >>= 1) {
        if (diff >= step) {
          code |= bit;
          diff -= step;
        }
      }
      step(code);
      out[3 + i / 2] |= (byte) (code << (i & 1) * 4);
    }
    return out;
  }

  /**
   * Decode a frame.
   *
   * @return False if the frame is not valid, in which case nothing is written.
   */
  public boolean decode(byte[] in, int off, int len, short[] pcm, int at) {
    if (len != BYTES || in[off + 2] < 0 || in[off + 2] >= STEP.length) return false;
    predictor = (short) (in[off] & 0xFF | in[off + 1] << 8);
    index = in[off + 2];
    for (int i = 0; i < SAMPLES; i++) {
      step(in[off + 3 + i / 2] >> (i & 1) * 4 & 15);
      pcm[at + i] = (short) predictor;
    }
    return true;
  }

  private void step(int code) {
    int step = STEP[index];
    int diff = step >> 3;
    if ((code & 4) != 0) diff += step;
    if ((code & 2) != 0) diff += step >> 1;
    if ((code & 1) != 0) diff += step >> 2;
    predictor = Math.max(-32768, Math.min(32767, predictor + ((code & 8) != 0 ? -diff : diff)));
    index = Math.max(0, Math.min(STEP.length - 1, index + INDEX[code & 7]));
  }
}
