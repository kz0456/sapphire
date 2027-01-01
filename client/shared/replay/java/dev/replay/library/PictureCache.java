package dev.replay.library;

import dev.replay.api.SourceId;
import dev.replay.api.Thumbnail;
import dev.replay.api.Thumbnails;
import dev.replay.engine.EngineContext;
import dev.replay.engine.EngineImpl;
import dev.replay.engine.PictureTexture;
import dev.replay.format.ReplayReader;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.MemoryCacheImageInputStream;

/**
 * The pictures of the files as textures.
 *
 * <p>The least recently used ones are released when there are too many.
 */
final class PictureCache implements Thumbnails {
  private static final int MAX_PIXELS = 256 * 160 * 90;

  /**
   * How many textures may be uploaded per game loop.
   */
  private static final int UPLOADS = 4;
  private static final int MAX_FILES = 512;
  private static final long IN_VIEW = 250_000_000L;

  private final EngineContext context;
  private final Function<SourceId, File> files;
  private final Map<SourceId, Source> sources = new LinkedHashMap<>(16, 0.75F, true);
  private final LinkedHashMap<Picture, Boolean> textures = new LinkedHashMap<>(16, 0.75F, true);

  /**
   * Where the pictures come from. Must be used from the client thread.
   */
  private final ArrayDeque<Runnable> uploads = new ArrayDeque<>();

  /**
   * The pictures to load, with the newest first.
   *
   * <p>Guarded by itself.
   */
  private final ArrayDeque<Picture> wanted = new ArrayDeque<>();
  private boolean uploading;
  private int pixels;

  private static final class Source {
    final SourceId id;

    /**
     * The ticks which have a picture, or null if they were not read yet.
     */
    volatile int[] ticks;
    final Map<Integer, Picture> pictures = new HashMap<>();

    Source(SourceId id) {
      this.id = id;
    }
  }

  private static final class Picture {
    final Source source;
    final int tick;
    PictureTexture texture;
    boolean loading, failed;
    long used;

    Picture(Source source, int tick) {
      this.source = source;
      this.tick = tick;
    }
  }

  PictureCache(EngineContext context, Function<SourceId, File> files) {
    this.context = context;
    this.files = files;
  }

  @Override
  public Thumbnail get(SourceId id, int tick) {
    PictureTexture t = find(id, tick);
    return t == null ? Thumbnail.NOT_READY : new Thumbnail(true, t.id(), t.width, t.height, 1, 1);
  }

  @Override
  public int[] pixels(SourceId id, int tick) {
    PictureTexture t = find(id, tick);
    return t == null ? null : t.pixels();
  }

  private PictureTexture find(SourceId id, int tick) {
    if (id == null) return null;
    Source source = sources.get(id);
    if (source == null) {
      sources.put(id, source = new Source(id));
      if (sources.size() > MAX_FILES) forgetOldest();
      Source reading = source;
      context.files().execute(() -> readTicks(reading));
    }
    int[] ticks = source.ticks;
    if (ticks == null || ticks.length == 0) return null;
    Source from = source;
    Picture best = source.pictures.computeIfAbsent(nearest(ticks, tick), t -> new Picture(from, t));
    if (best.texture == null) {
      load(best);
      // better than nothing while the right one loads
      Picture other = null;
      for (Picture p : source.pictures.values())
        if (p.texture != null && (other == null || Math.abs(p.tick - tick) < Math.abs(other.tick - tick))) other = p;
      if (other == null) return null;
      best = other;
    }
    best.used = System.nanoTime();
    // this makes it the most recently used
    textures.get(best);
    return best.texture;
  }

  static int nearest(int[] ticks, int tick) {
    int at = Arrays.binarySearch(ticks, tick);
    if (at >= 0) return tick;
    at = -at - 1;
    if (at == 0) return ticks[0];
    if (at == ticks.length) return ticks[at - 1];
    return (long) tick - ticks[at - 1] <= (long) ticks[at] - tick ? ticks[at - 1] : ticks[at];
  }

  private void readTicks(Source source) {
    int[] ticks = {};
    File file = files.apply(source.id);
    if (file != null) {
      try (ReplayReader reader = new ReplayReader(file)) {
        ticks = reader.pictureTicks();
        Arrays.sort(ticks);
      } catch (IOException | RuntimeException e) {
        // the file has no pictures
      }
    }
    source.ticks = ticks;
  }

  private void load(Picture picture) {
    if (picture.loading || picture.failed) return;
    picture.loading = true;
    synchronized (wanted) {
      // what was asked for last is on the screen now
      wanted.addFirst(picture);
      if (wanted.size() > 1) return;
    }
    context.files().execute(this::readPictures);
  }

  private void readPictures() {
    ReplayReader reader = null;
    SourceId open = null;
    while (true) {
      Picture next;
      synchronized (wanted) {
        next = wanted.peekFirst();
      }
      if (next == null) break;
      int[] pixels = null;
      int width = 0, height = 0;
      try {
        if (!next.source.id.equals(open)) {
          if (reader != null) reader.close();
          reader = null;
          File file = files.apply(open = next.source.id);
          if (file != null) reader = new ReplayReader(file);
        }
        ReplayReader.Picture stored = reader == null ? null : reader.picture(next.tick);
        BufferedImage image = stored == null ? null : image(stored);
        if (image != null) {
          width = image.getWidth();
          height = image.getHeight();
          pixels = image.getRGB(0, 0, width, height, null, 0, width);
        }
      } catch (IOException | RuntimeException e) {
        EngineImpl.LOG.warn("Picture of {} at {}: {}", next.source.id, next.tick, e.toString());
      }
      int[] argb = pixels;
      int w = width, h = height;
      context.post(() -> loaded(next, argb, w, h));
      synchronized (wanted) {
        wanted.remove(next);
        if (wanted.isEmpty()) break;
      }
    }
    try {
      if (reader != null) reader.close();
    } catch (IOException e) {
    }
  }

  /**
   * Decode a stored picture.
   *
   * <p>Returns null if it does not have the expected size, as a foreign file could ask for gigabytes.
   */
  static BufferedImage image(ReplayReader.Picture stored) throws IOException {
    ImageReader reader = ImageIO.getImageReadersByFormatName("jpeg").next();
    try {
      reader.setInput(new MemoryCacheImageInputStream(new ByteArrayInputStream(stored.jpeg)), true);
      return reader.getWidth(0) == stored.width && reader.getHeight(0) == stored.height ? reader.read(0) : null;
    } finally {
      reader.dispose();
    }
  }

  private void loaded(Picture picture, int[] argb, int width, int height) {
    picture.loading = false;
    picture.failed = argb == null;
    if (argb == null || sources.get(picture.source.id) != picture.source) return;
    uploads.add(() -> upload(picture, argb, width, height));
    if (uploading) return;
    uploading = true;
    uploadSome();
  }

  private void uploadSome() {
    for (int i = 0; i < UPLOADS && !uploads.isEmpty(); i++) uploads.poll().run();
    uploading = !uploads.isEmpty();
    if (uploading) context.post(this::uploadSome);
  }

  private void upload(Picture picture, int[] argb, int width, int height) {
    if (picture.texture != null || sources.get(picture.source.id) != picture.source) return;
    PictureTexture texture = new PictureTexture(width, height);
    texture.set(argb);
    picture.texture = texture;
    picture.used = System.nanoTime();
    textures.put(picture, true);
    pixels += width * height;
    List<Picture> old = new ArrayList<>();
    int left = pixels;
    for (Picture p : textures.keySet()) {
      // what is on the screen stays, no matter how much it is
      if (left <= MAX_PIXELS || picture.used - p.used < IN_VIEW) break;
      old.add(p);
      left -= p.texture.width * p.texture.height;
    }
    old.forEach(this::free);
  }

  private void free(Picture picture) {
    if (picture.texture == null) return;
    pixels -= picture.texture.width * picture.texture.height;
    picture.texture.free();
    picture.texture = null;
    textures.remove(picture);
  }

  private void forgetOldest() {
    drop(sources.keySet().iterator().next());
  }

  private void drop(SourceId id) {
    Source source = sources.remove(id);
    if (source != null) source.pictures.values().forEach(this::free);
  }

  /**
   * Forget the pictures of a file that changed or is gone.
   *
   * <p>Can be called on any thread.
   */
  void forget(SourceId id) {
    context.post(() -> drop(id));
  }
}
