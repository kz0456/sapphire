package dev.replay.play;

import dev.replay.adapter.PlayerSnapshot;
import dev.replay.adapter.ViewSample;
import dev.replay.format.ByteReader;
import dev.replay.format.EntryCodec;
import dev.replay.format.LogCursor;
import dev.replay.format.LogType;
import dev.replay.format.ReplayFile;
import java.io.Closeable;
import java.io.IOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

/**
 * Reads the log tick by tick, slightly ahead of the replay because the camera needs samples from both sides.
 */
final class LogFeed implements Closeable {
  static final class Entry {
    /**
     * A {@code sub} of -1 means the entry was made inside a tick.
     */
    int type, sub;
    boolean inTick;
    byte[] data;
  }

  /**
   * Everything between the end of one tick and the end of the next.
   */
  static final class Step {
    /**
     * The tick which ends this step.
     */
    int tick;

    /**
     * Whether the log ends here, or the state is void until a later keyframe.
     *
     * <p>{@code tick} has no meaning in this case.
     */
    boolean last;
    final List<Entry> entries = new ArrayList<>();

    /**
     * The number of entries that arrived before the tick began.
     */
    int before;

    /**
     * The number of entries up to the last packet that was handled inside the tick.
     */
    int early;
    PlayerSnapshot player;
    int[] slots = {};
    byte[][] items = {};
  }

  private static final int MAX_SLOTS = 4096;

  /**
   * How many ticks are read before they are due.
   *
   * <p>Two are enough for a smooth camera, but repairing old recordings needs more.
   */
  private static final int AHEAD = 5;

  private final LogCursor cursor;
  private final ViewTrack track;
  private final PlayerSnapshot player = new PlayerSnapshot();
  private final ViewSample view = new ViewSample();
  private final ArrayDeque<Step> steps = new ArrayDeque<>();
  private boolean ended, broken;

  /**
   * Create a feed which starts right after the tick that the player and view belong to.
   */
  LogFeed(ReplayFile file, int tick, PlayerSnapshot player, ViewSample view, ViewTrack track) throws IOException {
    cursor = file.cursor(tick);
    this.track = track;
    this.player.copyFrom(player);
    this.player.tick = tick;
    this.view.copyFrom(view);
    track.clear();
    track.add(tick, view);
  }

  /**
   * Returns what leads to the next tick.
   *
   * <p>This is never null. Past the end, it is an empty last step.
   */
  Step next() throws IOException {
    while (steps.size() < AHEAD && !ended) steps.add(read());
    Step step = steps.peek();
    if (step != null) return step;
    step = new Step();
    step.last = true;
    steps.add(step);
    return step;
  }

  /**
   * Whether damage in the file ended the log.
   */
  boolean broken() {
    return broken;
  }

  /**
   * Invoked when the tick was run.
   */
  void pass() {
    if (!steps.peek().last) steps.poll();
  }

  private Step read() throws IOException {
    Step step = new Step();
    while (cursor.next()) {
      int type = cursor.type(), from = cursor.tick(), sub = cursor.sub();
      byte[] buffer = cursor.buffer();
      int offset = cursor.offset(), length = cursor.length();
      if (type == LogType.TICK) {
        ByteReader in = new ByteReader(buffer, offset, length);
        EntryCodec.readPlayer(in, player);
        player.tick = step.tick = from;
        step.player = new PlayerSnapshot();
        step.player.copyFrom(player);
        slots(in, step);
        return step;
      }
      if (type == LogType.BREAK) {
        broken = true;
        break;
      }
      if (type == LogType.VIEW) {
        EntryCodec.readView(new ByteReader(buffer, offset, length), view);
        track.add(from + sub / 1000.0, view);
        continue;
      }
      if (type == LogType.CURSOR) {
        ByteReader in = new ByteReader(buffer, offset, length);
        track.cursor(from + sub / 1000.0, in.f32(), in.f32(), in.u8());
        continue;
      }
      Entry entry = new Entry();
      entry.type = type;
      entry.sub = sub;
      entry.inTick = type == LogType.PACKET && cursor.inTick();
      entry.data = new byte[length];
      System.arraycopy(buffer, offset, entry.data, 0, length);
      step.entries.add(entry);
      if (entry.inTick) step.early = step.entries.size();
      else if (sub >= 0 && step.early == 0) step.before = step.entries.size();
    }
    ended = true;
    step.last = true;
    return step;
  }

  private static void slots(ByteReader in, Step step) throws IOException {
    if (in.remaining() == 0) return;
    int count = in.varint();
    if (count < 0 || count > MAX_SLOTS) throw new IOException(count + " slots");
    step.slots = new int[count];
    step.items = new byte[count][];
    for (int i = 0; i < count; i++) {
      step.slots[i] = in.svarint();
      step.items[i] = in.bytes(in.varint());
    }
  }

  @Override
  public void close() throws IOException {
    cursor.close();
  }
}
