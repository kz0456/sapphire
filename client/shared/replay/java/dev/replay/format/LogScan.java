package dev.replay.format;

import dev.replay.api.Highlight;
import dev.replay.api.HighlightKind;
import dev.replay.api.Span;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Reads the blocks of a log once in order, to find what the index says about them.
 */
final class LogScan {
  private static final int BUCKET = 10;
  private static final HighlightKind[] KINDS = HighlightKind.values();

  private final List<Highlight> marks = new ArrayList<>();
  private final List<Span> takes = new ArrayList<>(), screens = new ArrayList<>(), breaks = new ArrayList<>();
  private final int base;
  private int[] packets = new int[256];
  private int takeStart = -1, screenStart = -1, breakStart = -1;
  private boolean voice;
  int last;

  /**
   * Create a scan.
   *
   * @param base The lowest possible tick in the log.
   */
  LogScan(int base) {
    this.base = base;
    last = base;
  }

  void keyframe(int tick) {
    if (breakStart >= 0) add(breaks, breakStart, Math.max(tick, breakStart + 1));
    breakStart = -1;
    last = Math.max(last, tick);
  }

  void block(byte[] raw, int firstTick) throws IOException {
    ByteReader in = new ByteReader(raw, 0, raw.length), entry = new ByteReader(raw, 0, 0);
    int tick = firstTick;
    while (in.remaining() > 0) {
      int type = in.u8(), length = in.varint();
      if (length < 0 || length > in.remaining()) throw Format.damaged("log entry of " + length + " bytes");
      entry.set(raw, in.position, length);
      in.position += length;
      switch (type) {
        case LogType.TICK:
          tick += entry.svarint();
          break;
        case LogType.PACKET:
          count(tick);
          break;
        case LogType.SCREEN:
          boolean open = entry.u8() != 0;
          if (open && screenStart < 0) screenStart = tick;
          if (!open) closeScreen(tick);
          break;
        case LogType.MARK:
          int kind = entry.u8(), argb = entry.i32(), count = entry.varint();
          if (kind < KINDS.length && marks.size() < Format.MAX_SPANS)
            marks.add(new Highlight(KINDS[kind], tick, argb, entry.string(1024), count));
          break;
        case LogType.TAKE:
          int what = entry.u8();
          if (what == 0 || what == 3) takeStart = tick;
          else closeTake(tick);
          break;
        case LogType.BREAK:
          closeScreen(tick);
          if (breakStart < 0) breakStart = tick;
          break;
        case LogType.VOICE:
          voice = true;
          break;
        default:
      }
      last = Math.max(last, tick);
    }
  }

  private void count(int tick) {
    int bucket = (tick - base) / BUCKET;
    if (bucket < 0 || bucket >= 1 << 20) return;
    if (bucket >= packets.length) packets = Arrays.copyOf(packets, Math.max(bucket + 1, packets.length * 2));
    packets[bucket]++;
  }

  private void closeScreen(int tick) {
    if (screenStart >= 0) add(screens, screenStart, tick);
    screenStart = -1;
  }

  private void closeTake(int tick) {
    if (takeStart >= 0) add(takes, takeStart, tick);
    takeStart = -1;
  }

  private static void add(List<Span> spans, int start, int end) {
    if (end > start && spans.size() < Format.MAX_SPANS) spans.add(new Span(start, end));
  }

  /**
   * Fill the second part of the info, cut to its playable range. This ends the scan.
   */
  void finish(FileInfo info) {
    closeScreen(last);
    closeTake(last);
    if (breakStart >= 0) add(breaks, breakStart, last);
    info.marks = new ArrayList<>();
    for (Highlight mark : marks) if (mark.tick >= info.startTick && mark.tick < Math.max(info.endTick, info.startTick + 1)) info.marks.add(mark);
    info.takes = inside(takes, info);
    info.screens = inside(screens, info);
    info.breaks = inside(breaks, info);
    info.microphone = voice;
    // a file that lies about its length must not request that much memory
    long length = Math.min((long) info.endTick - info.startTick, (long) BUCKET << 20);
    float[] activity = new float[(int) Math.max(0, (length + BUCKET - 1) / BUCKET)];
    int peak = 1;
    for (int i = 0; i < activity.length; i++) peak = Math.max(peak, packetsAt(info.startTick + i * BUCKET));
    for (int i = 0; i < activity.length; i++)
      activity[i] = (float) Math.sqrt((double) packetsAt(info.startTick + i * BUCKET) / peak);
    info.activity = activity;
  }

  private int packetsAt(int tick) {
    int bucket = (tick - base) / BUCKET;
    return bucket >= 0 && bucket < packets.length ? packets[bucket] : 0;
  }

  private static List<Span> inside(List<Span> spans, FileInfo info) {
    List<Span> cut = new ArrayList<>();
    for (Span s : spans) add(cut, Math.max(s.start, info.startTick), Math.min(s.end, info.endTick));
    return cut;
  }
}
