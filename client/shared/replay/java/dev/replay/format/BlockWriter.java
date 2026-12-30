package dev.replay.format;

import java.io.IOException;

final class BlockWriter implements LogWriter {
  private static final int TICKS = 100, BYTES = 256 * 1024, LARGEST = 32 << 20;

  private final SegmentStore target;
  private final ByteWriter block = new ByteWriter(BYTES + 32 * 1024);
  private final ByteReader advance = new ByteReader(new byte[0], 0, 0);
  private int first, tick;

  BlockWriter(SegmentStore target) {
    this.target = target;
  }

  @Override
  public void at(int tick) {
    flush();
    first = this.tick = tick;
  }

  @Override
  public void entry(int type, byte[] buf, int off, int len) {
    if (len > LARGEST) return;
    block.u8(type).varint(len).bytes(buf, off, len);
    if (type == LogType.TICK) {
      try {
        tick += advance.set(buf, off, len).svarint();
      } catch (IOException e) {
        throw new IllegalArgumentException("TICK without an advance", e);
      }
    }
    if (block.size >= BYTES || tick - first >= TICKS) flush();
  }

  @Override
  public void packet(int tick, int sub, boolean inTick, byte[] bytes) {
    if (bytes.length > LARGEST) return;
    block.u8(LogType.PACKET).varint(bytes.length + 3).u8(inTick ? 1 : 0).u16(sub).bytes(bytes, 0, bytes.length);
    if (block.size >= BYTES) flush();
  }

  @Override
  public void flush() {
    if (block.size > 0) {
      byte[] deflated = Format.deflate(block.data, block.size, 3);
      int raw = block.size;
      block.reset();
      if (block.data.length > 4 * BYTES) block.data = new byte[BYTES + 32 * 1024];
      target.block(first, tick, deflated, raw);
    }
    first = tick;
  }
}
