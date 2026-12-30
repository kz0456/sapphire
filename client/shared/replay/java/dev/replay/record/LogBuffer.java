package dev.replay.record;

import dev.replay.format.ByteReader;
import dev.replay.format.ByteWriter;
import dev.replay.format.LogType;
import java.io.IOException;
import java.util.Arrays;

/**
 * What happened, on its way in order from the client thread to the worker.
 */
final class LogBuffer {
  private static final int SIZE = 64 * 1024, CALL = 255, TIME = 254;

  interface Reader {
    void entry(int type, byte[] data, int off, int len);
    void packet(int sub, boolean inTick, byte[] bytes);
    void call(Runnable work);
    void time(long nanos);
  }

  private final ByteWriter data = new ByteWriter(SIZE + 4096);

  /**
   * The packets. These are handed over rather than copied.
   */
  private Object[] refs = new Object[256];
  private int count, held;

  boolean full() {
    return data.size >= SIZE || held >= 4 * SIZE || count >= 2048;
  }

  boolean isEmpty() {
    return data.size == 0;
  }

  void entry(int type, ByteWriter payload) {
    data.u8(type).varint(payload.size).bytes(payload.data, 0, payload.size);
  }

  void packet(int sub, boolean inTick, byte[] bytes) {
    data.u8(LogType.PACKET).u8(inTick ? 1 : 0).u16(sub);
    hold(bytes);
    held += bytes.length;
  }

  /**
   * Run work on the worker when everything before it is done.
   */
  void call(Runnable work) {
    data.u8(CALL);
    hold(work);
  }

  /**
   * Set the moment the next tick entry stands for.
   */
  void time(long nanos) {
    data.u8(TIME).i64(nanos);
  }

  private void hold(Object ref) {
    if (count == refs.length) refs = Arrays.copyOf(refs, count * 2);
    refs[count++] = ref;
  }

  void read(Reader to) throws IOException {
    ByteReader in = new ByteReader(data.data, 0, data.size);
    int next = 0;
    while (in.remaining() > 0) {
      int type = in.u8();
      if (type == CALL) {
        to.call((Runnable) refs[next++]);
      } else if (type == TIME) {
        to.time(in.i64());
      } else if (type == LogType.PACKET) {
        boolean inTick = in.u8() != 0;
        to.packet(in.u16(), inTick, (byte[]) refs[next++]);
      } else {
        int length = in.varint();
        to.entry(type, in.data, in.position, length);
        in.position += length;
      }
    }
  }

  void reset() {
    data.reset();
    Arrays.fill(refs, 0, count, null);
    count = held = 0;
  }
}
