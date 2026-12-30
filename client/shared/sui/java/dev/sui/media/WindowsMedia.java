package dev.sui.media;

import com.sun.jna.Function;
import com.sun.jna.Memory;
import com.sun.jna.Native;
import com.sun.jna.NativeLibrary;
import com.sun.jna.Pointer;
import com.sun.jna.WString;
import com.sun.jna.ptr.DoubleByReference;
import com.sun.jna.ptr.IntByReference;
import com.sun.jna.ptr.LongByReference;
import com.sun.jna.ptr.PointerByReference;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.Iterator;
import java.util.concurrent.locks.LockSupport;
import javax.imageio.ImageIO;
import javax.imageio.ImageReadParam;
import javax.imageio.ImageReader;
import javax.imageio.stream.MemoryCacheImageInputStream;

/**
 * Reads the Windows media session without changing it.
 *
 * <p>Must be created, polled and closed on the same worker thread.
 */
public final class WindowsMedia implements AutoCloseable {
  public static final class Track {
    public final String title, artist;
    public final long positionMs, durationMs;
    public final boolean playing;
    public final double playbackRate;
    public final BufferedImage artwork;

    public Track(String title, String artist, long positionMs, long durationMs, boolean playing) {
      this(title, artist, positionMs, durationMs, playing, null);
    }

    public Track(String title, String artist, long positionMs, long durationMs, boolean playing, BufferedImage artwork) {
      this(title, artist, positionMs, durationMs, playing, artwork, 1.0);
    }

    private Track(String title, String artist, long positionMs, long durationMs, boolean playing,
        BufferedImage artwork, double playbackRate) {
      this.artwork = artwork;
      this.playbackRate = playbackRate;
      this.title = title;
      this.artist = artist;
      this.positionMs = positionMs;
      this.durationMs = durationMs;
      this.playing = playing;
    }
  }

  /**
   * The positions of the methods in the tables.
   *
   * <p>The interfaces of Windows.Media.Control inherit six entries from IInspectable.
   */
  private static final int REQUEST_ASYNC = 6, CURRENT_SESSION = 6;
  private static final int MEDIA_ASYNC = 7, TIMELINE = 8, PLAYBACK = 9;
  private static final int TITLE = 6, ALBUM_ARTIST = 8, ARTIST = 9;
  private static final int STATUS = 7, RATE = 10, VALUE = 6;
  private static final int START = 6, END = 7, MAX_SEEK = 9, POSITION = 10, UPDATED = 11;
  private static final int PLAYING = 4, PAUSED = 5;
  private static final long UNIX_EPOCH_MS = 11644473600000L;
  private boolean initialized;
  private Com manager;
  private String coverTitle, coverArtist;
  private BufferedImage cover;
  private long retryCover;

  public WindowsMedia() {
    if (!System.getProperty("os.name", "").startsWith("Windows")) return;
    check(Api.INIT.invokeInt(new Object[] {1}));
    initialized = true;
  }

  public Track read() {
    return read(true);
  }

  public Track read(boolean includeArtwork) {
    if (!initialized) return null;
    if (!includeArtwork) clearArtwork();
    if (manager == null) manager = Api.manager();
    if (manager == null) return null;
    try (Com session = manager.object(CURRENT_SESSION)) {
      if (session == null) {
        clearArtwork();
        return null;
      }
      try (Com operation = session.object(MEDIA_ASYNC);
           Com media = operation == null ? null : operation.await()) {
        if (media == null) return null;
        String title = media.text(TITLE);
        if (title.isEmpty()) return null;
        String artist = media.text(ARTIST);
        if (artist.isEmpty()) artist = media.text(ALBUM_ARTIST);
        try (Com playback = session.object(PLAYBACK); Com timeline = session.object(TIMELINE)) {
          if (playback == null) return null;
          int status = playback.number(STATUS);
          if (status != PLAYING && status != PAUSED) return null;
          boolean playing = status == PLAYING;
          double rate = playing ? playback.rate() : 1.0;
          BufferedImage artwork = includeArtwork ? artwork(media, title, artist) : null;
          if (timeline == null) return new Track(title, artist, 0, 0, playing, artwork, rate);
          long start = timeline.millis(START);
          long end = timeline.millis(END);
          if (end <= start) end = timeline.millis(MAX_SEEK);
          long duration = Math.max(0, end - start);
          long position = timeline.millis(POSITION) - start;
          // some players only update their timeline on a seek or when playback starts or stops
          if (playing) {
            long updated = timeline.millis(UPDATED) - UNIX_EPOCH_MS;
            long now = System.currentTimeMillis();
            if (updated > 0 && updated < now) {
              position = Math.round(position + (now - updated) * rate);
            }
          }
          if (duration > 0) position = Math.min(position, duration);
          return new Track(title, artist, Math.max(0, position), duration, playing, artwork, rate);
        }
      }
    } catch (RuntimeException error) {
      // the media service may have restarted, so request the manager again on the next poll
      releaseManager();
      throw error;
    }
  }

  private void clearArtwork() {
    coverTitle = coverArtist = null;
    cover = null;
  }

  private void releaseManager() {
    clearArtwork();
    Com old = manager;
    manager = null;
    if (old != null) old.close();
  }

  @Override public void close() {
    if (!initialized) return;
    initialized = false;
    try { releaseManager(); }
    finally { Api.UNINIT.invokeVoid(new Object[0]); }
  }

  private BufferedImage artwork(Com media, String title, String artist) {
    long now = System.nanoTime();
    if (title.equals(coverTitle) && artist.equals(coverArtist) && (cover != null || now - retryCover < 0)) {
      return cover;
    }
    coverTitle = title;
    coverArtist = artist;
    cover = null;
    retryCover = now + 15_000_000_000L;
    try {
      byte[] bytes = Thumbnail.read(media);
      if (bytes != null) cover = Thumbnail.decode(bytes);
    } catch (IOException | RuntimeException | LinkageError ignored) {
      // a missing or unsupported cover does not hide the track
    }
    return cover;
  }

  /**
   * Reads the cover from the session's {@code IRandomAccessStreamReference}.
   *
   * <p>Only one decoded picture is kept, and there is no file cache.
   */
  private static final class Thumbnail {
    private static final int LIMIT = 512 * 1024, EDGE = 52;
    private static final int THUMBNAIL = 15, OPEN_READ = 6, SIZE = 6, READ = 6, CREATE = 6, LENGTH = 7;
    private static final int READ_RESULTS = 10, OPEN_RESULTS = 8, BUFFER_BYTES = 3, CLOSE = 6;
    private static final Memory STREAM = Api.guid("{905A0FE1-BC53-11DF-8C49-001E4FC686DA}"),
        INPUT = Api.guid("{905A0FE2-BC53-11DF-8C49-001E4FC686DA}"),
        CLOSABLE = Api.guid("{30D5A829-7FA4-4026-83BB-D75BAE4EA99E}"),
        BUFFER_FACTORY = Api.guid("{71AF914D-C10F-484B-BC50-14BC623B3A27}"),
        BYTE_ACCESS = Api.guid("{905A0FEF-BC53-11DF-8C49-001E4FC686DA}");

    static byte[] read(Com media) {
      try (Com reference = media.object(THUMBNAIL);
           Com open = reference == null ? null : reference.object(OPEN_READ);
           Com stream = open == null ? null : open.await(OPEN_RESULTS, 250_000_000L)) {
        if (stream == null) return null;
        try (Com closer = stream.query(CLOSABLE)) {
          try (Com data = stream.query(STREAM); Com input = stream.query(INPUT)) {
            LongByReference size = new LongByReference();
            data.get(SIZE, size);
            if (size.getValue() <= 0 || size.getValue() > LIMIT) return null;
            return readBytes(input, (int) size.getValue());
          } finally {
            closer.method(CLOSE).invokeInt(new Object[] {closer.pointer});
          }
        }
      }
    }

    private static byte[] readBytes(Com input, int length) {
      try (Com factory = Api.factory("Windows.Storage.Streams.Buffer", BUFFER_FACTORY)) {
        PointerByReference out = new PointerByReference();
        check(factory.method(CREATE).invokeInt(new Object[] {factory.pointer, length, out}));
        try (Com buffer = new Com(out.getValue())) {
          check(input.method(READ).invokeInt(new Object[] {input.pointer, buffer.pointer, length, 0, out}));
          try (Com operation = new Com(out.getValue()); Com result = operation.await(READ_RESULTS, 250_000_000L)) {
            if (result == null || result.number(LENGTH) != length) return null;
            try (Com bytes = result.query(BYTE_ACCESS)) {
              bytes.get(BUFFER_BYTES, out);
              return out.getValue().getByteArray(0, length);
            }
          }
        }
      }
    }

    static BufferedImage decode(byte[] bytes) throws IOException {
      if (bytes.length < 8 || bytes.length > LIMIT) return null;
      String format;
      if (bytes[0] == (byte) 0x89 && bytes[1] == 'P' && bytes[2] == 'N' && bytes[3] == 'G') format = "png";
      else if (bytes[0] == (byte) 0xff && bytes[1] == (byte) 0xd8 && bytes[2] == (byte) 0xff) format = "jpeg";
      else return null;
      Iterator<ImageReader> readers = ImageIO.getImageReadersByFormatName(format);
      if (!readers.hasNext()) return null;
      ImageReader reader = readers.next();
      try (MemoryCacheImageInputStream in = new MemoryCacheImageInputStream(new ByteArrayInputStream(bytes))) {
        reader.setInput(in, true, true);
        int width = reader.getWidth(0), height = reader.getHeight(0);
        if (width <= 0 || height <= 0 || width > 2048 || height > 2048) return null;
        int edge = Math.min(width, height);
        ImageReadParam options = reader.getDefaultReadParam();
        options.setSourceRegion(new java.awt.Rectangle((width - edge) / 2, (height - edge) / 2, edge, edge));
        int step = Math.max(1, edge / EDGE);
        options.setSourceSubsampling(step, step, 0, 0);
        BufferedImage sampled = reader.read(0, options);
        BufferedImage tile = new BufferedImage(EDGE, EDGE, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = tile.createGraphics();
        try {
          g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
          g.fillRoundRect(0, 0, EDGE, EDGE, 10, 10);
          g.setComposite(java.awt.AlphaComposite.SrcIn);
          g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
          g.drawImage(sampled, 0, 0, EDGE, EDGE, null);
        } finally {
          g.dispose();
        }
        return tile;
      } finally {
        reader.dispose();
      }
    }
  }

  private static void check(int hr) {
    if (hr < 0) throw new IllegalStateException("Windows media call failed (" + Integer.toHexString(hr) + ")");
  }

  private static final class Api {
    private static final String CLASS = "Windows.Media.Control.GlobalSystemMediaTransportControlsSessionManager";
    private static final NativeLibrary COM = NativeLibrary.getInstance("combase");
    private static final Function INIT = function("RoInitialize"), UNINIT = function("RoUninitialize"),
        FACTORY = function("RoGetActivationFactory"), CREATE = function("WindowsCreateString"),
        BUFFER = function("WindowsGetStringRawBuffer"), DELETE = function("WindowsDeleteString");
    private static final Memory STATICS = guid("{2050C4EE-11A0-57DE-AED7-C97C70338245}"),
        ASYNC_INFO = guid("{00000036-0000-0000-C000-000000000046}");

    private static Function function(String name) {
      return COM.getFunction(name, Function.ALT_CONVENTION);
    }

    private static Memory guid(String value) {
      Memory id = new Memory(16);
      Function parse = NativeLibrary.getInstance("ole32").getFunction("CLSIDFromString", Function.ALT_CONVENTION);
      check(parse.invokeInt(new Object[] {new WString(value), id}));
      return id;
    }

    static Com factory(String name, Memory iid) {
      PointerByReference id = new PointerByReference(), result = new PointerByReference();
      check(CREATE.invokeInt(new Object[] {new WString(name), name.length(), id}));
      try { check(FACTORY.invokeInt(new Object[] {id.getValue(), iid, result})); }
      finally { DELETE.invokeInt(new Object[] {id.getValue()}); }
      return new Com(result.getValue());
    }

    static Com manager() {
      try (Com factory = factory(CLASS, STATICS); Com request = factory.object(REQUEST_ASYNC)) {
        return request == null ? null : request.await();
      }
    }
  }

  /**
   * Owns one interface reference returned by a WinRT call.
   */
  private static final class Com implements AutoCloseable {
    private static final int QUERY = 0, RELEASE = 2;
    private static final int ASYNC_STATUS = 7, CANCEL = 9, CLOSE = 10, GET_RESULTS = 8;
    private final Pointer pointer;

    Com(Pointer pointer) { this.pointer = pointer; }

    private Function method(int index) {
      Pointer table = pointer.getPointer(0);
      return Function.getFunction(table.getPointer((long) index * Native.POINTER_SIZE), Function.ALT_CONVENTION);
    }

    private void get(int index, Object result) {
      check(method(index).invokeInt(new Object[] {pointer, result}));
    }

    Com object(int index) {
      PointerByReference result = new PointerByReference();
      get(index, result);
      Pointer p = result.getValue();
      return p == null ? null : new Com(p);
    }

    Com query(Memory iid) {
      PointerByReference result = new PointerByReference();
      check(method(QUERY).invokeInt(new Object[] {pointer, iid, result}));
      return new Com(result.getValue());
    }

    Com await() { return await(GET_RESULTS, 750_000_000L); }

    Com await(int results, long timeout) {
      try (Com info = query(Api.ASYNC_INFO)) {
        long deadline = System.nanoTime() + timeout;
        int status;
        while ((status = info.number(ASYNC_STATUS)) == 0) {
          if (Thread.currentThread().isInterrupted() || System.nanoTime() - deadline >= 0) {
            info.method(CANCEL).invokeInt(new Object[] {info.pointer});
            return null;
          }
          LockSupport.parkNanos(10_000_000L);
        }
        try { return status == 1 ? object(results) : null; }
        finally { info.method(CLOSE).invokeInt(new Object[] {info.pointer}); }
      }
    }

    int number(int index) {
      IntByReference value = new IntByReference();
      get(index, value);
      return value.getValue();
    }

    long millis(int index) {
      LongByReference value = new LongByReference();
      get(index, value);
      return value.getValue() / 10_000L;
    }

    double rate() {
      try (Com reference = object(RATE)) {
        if (reference == null) return 1;
        DoubleByReference value = new DoubleByReference();
        reference.get(VALUE, value);
        return Double.isFinite(value.getValue()) ? value.getValue() : 1;
      }
    }

    String text(int index) {
      PointerByReference value = new PointerByReference();
      get(index, value);
      Pointer string = value.getValue();
      if (string == null) return "";
      try {
        IntByReference length = new IntByReference();
        Pointer data = Api.BUFFER.invokePointer(new Object[] {string, length});
        return data == null ? "" : new String(data.getCharArray(0, Math.min(1024, length.getValue()))).trim();
      } finally {
        Api.DELETE.invokeInt(new Object[] {string});
      }
    }

    @Override public void close() {
      method(RELEASE).invokeInt(new Object[] {pointer});
    }
  }
}
