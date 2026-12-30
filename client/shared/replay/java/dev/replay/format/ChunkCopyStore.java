package dev.replay.format;

import dev.replay.adapter.BlobId;
import dev.replay.adapter.ColumnData;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Keeps columns deflated. The last ones used are kept inflated too.
 */
final class ChunkCopyStore implements ChunkCopy {
  private static final int OPEN = 64, FEW_OPEN = 8;
  private static final long PLENTY = 16L << 20;

  private static final class Column {
    int x, z, rawLength;

    /**
     * The id of the body, or null if it changed since it was packed.
     */
    BlobId id;
    byte[] deflated;
    ColumnData open;

    /**
     * The bytes of the inflated body which were counted.
     */
    int openBytes;
    int changes;
    int[] changed = {};
  }

  private final Map<Long, Column> columns = new LinkedHashMap<>();
  private final Map<Long, Column> open = new LinkedHashMap<>(OPEN * 2, 0.75F, true);
  private final Map<BlobId, Column> byId = new HashMap<>();
  private final Set<Long> unknown = new HashSet<>();
  private int dimension;
  private volatile long bytes;
  private volatile int unknownCount;

  private static long key(int x, int z) {
    return (long) x << 32 | z & 0xFFFFFFFFL;
  }

  @Override
  public void put(int x, int z, int mask, byte[] raw) {
    drop(key(x, z));
    Column c = new Column();
    c.x = x;
    c.z = z;
    c.open = new ColumnData();
    c.open.mask = mask;
    c.open.raw = raw;
    columns.put(key(x, z), c);
    count(c);
    unknown.remove(key(x, z));
    unknownCount = unknown.size();
    used(c);
  }

  private void count(Column c) {
    int now = c.open == null ? 0 : c.open.raw.length;
    bytes += now - c.openBytes;
    c.openBytes = now;
  }

  private void used(Column c) {
    open.put(key(c.x, c.z), c);
    while (open.size() > (bytes > PLENTY ? FEW_OPEN : OPEN)) {
      Column eldest = open.values().iterator().next();
      if (eldest == c) return;
      close(eldest);
    }
  }

  private void close(Column c) {
    pack(c);
    open.remove(key(c.x, c.z));
    c.open = null;
    count(c);
  }

  private void pack(Column c) {
    if (c.id != null) return;
    byte[] body = Blobs.join(c.open.mask, c.open.raw);
    c.id = Blobs.id(body);
    c.rawLength = body.length;
    Column same = byId.get(c.id);
    c.deflated = same != null ? same.deflated : Format.deflate(body, body.length, 3);
    bytes += c.deflated.length;
    if (same == null) byId.put(c.id, c);
  }

  private void unpacked(Column c) {
    if (c.id == null) return;
    bytes -= c.deflated.length;
    if (byId.get(c.id) == c) {
      byId.remove(c.id);
      // another column with the same body takes over
      for (Column other : columns.values()) {
        if (other == c || !c.id.equals(other.id)) continue;
        byId.put(other.id, other);
        break;
      }
    }
    c.id = null;
    c.deflated = null;
  }

  private void drop(long key) {
    Column c = columns.remove(key);
    if (c == null) return;
    unpacked(c);
    open.remove(key);
    bytes -= c.openBytes;
  }

  @Override
  public void remove(int x, int z) {
    drop(key(x, z));
    unknown.remove(key(x, z));
    unknownCount = unknown.size();
  }

  @Override
  public void clear(int dimension) {
    this.dimension = dimension;
    columns.clear();
    open.clear();
    byId.clear();
    unknown.clear();
    unknownCount = 0;
    bytes = 0;
  }

  @Override
  public int dimension() {
    return dimension;
  }

  @Override
  public boolean sky() {
    return dimension == 0;
  }

  @Override
  public ColumnData edit(int x, int z) {
    Column c = columns.get(key(x, z));
    if (c == null) return null;
    if (c.open == null) {
      try {
        c.open = Blobs.open(c.deflated, 0, c.deflated.length, c.rawLength, null);
      } catch (IOException e) {
        throw new IllegalStateException("a packed column cannot be opened", e);
      }
      count(c);
    }
    used(c);
    // the caller may replace the array before it calls edited
    ColumnData view = c.open;
    view.changed = c.changed;
    return view;
  }

  @Override
  public void edited(int x, int z, int packedPosition) {
    Column c = columns.get(key(x, z));
    if (c == null || c.open == null) return;
    count(c);
    unpacked(c);
    for (int i = 0; i < c.changes; i++) if (c.changed[i] == packedPosition) return;
    if (c.changes >= Format.MAX_CHANGED) return;
    if (c.changes == c.changed.length) c.changed = Arrays.copyOf(c.changed, Math.max(8, c.changes * 2));
    c.changed[c.changes++] = packedPosition;
  }

  @Override
  public void unknown(int x, int z) {
    drop(key(x, z));
    unknown.add(key(x, z));
    unknownCount = unknown.size();
  }

  @Override
  public ColumnTable table() {
    List<Column> all = new ArrayList<>(columns.values());
    for (Column c : all) if (c.id == null) pack(c);
    ColumnTable t = new ColumnTable();
    int n = Math.min(all.size(), Format.MAX_COLUMNS);
    t.sky = sky();
    t.x = new int[n];
    t.z = new int[n];
    t.blob = new BlobId[n];
    t.changed = new int[n][];
    for (int i = 0; i < n; i++) {
      Column c = all.get(i);
      t.x[i] = c.x;
      t.z[i] = c.z;
      t.blob[i] = c.id;
      t.changed[i] = Arrays.copyOf(c.changed, c.changes);
    }
    return t;
  }

  @Override
  public byte[] deflated(BlobId id) {
    Column c = byId.get(id);
    return c == null ? null : c.deflated;
  }

  @Override
  public int rawLength(BlobId id) {
    Column c = byId.get(id);
    return c == null ? 0 : c.rawLength;
  }

  @Override
  public int unknownColumns() {
    return unknownCount;
  }

  @Override
  public long bytes() {
    return bytes;
  }
}
