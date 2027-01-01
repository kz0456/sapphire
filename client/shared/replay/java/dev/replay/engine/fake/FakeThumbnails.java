package dev.replay.engine.fake;

import dev.replay.api.SourceId;
import dev.replay.api.Thumbnail;
import dev.replay.api.Thumbnails;
import dev.replay.engine.PictureTexture;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Creates a picture every 100 ticks. Each takes a moment to load.
 */
public final class FakeThumbnails implements Thumbnails {
  private static final int WIDTH = 160, HEIGHT = 90, KEPT = 256;

  /**
   * The texture of each picture, or the time in seconds at which it is ready.
   */
  private final Map<String, Object> loaded = new LinkedHashMap<>(16, 0.75F, true);
  private final FakePicture picture = new FakePicture(WIDTH, HEIGHT);

  @Override
  public Thumbnail get(SourceId source, int tick) {
    int shown = Math.max(0, tick) / 100 * 100;
    String key = source.value + "@" + shown;
    Object found = loaded.get(key);
    if (found == null) loaded.put(key, Fake.seconds() + 0.1 + (key.hashCode() & 255) / 600.0);
    else if (found instanceof PictureTexture) return thumbnail((PictureTexture) found);
    else if (Fake.seconds() > (Double) found) {
      PictureTexture texture = new PictureTexture(WIDTH, HEIGHT);
      texture.set(picture.paint(source, shown, FakePicture.player(shown), null, null));
      loaded.put(key, texture);
      if (loaded.size() > KEPT) {
        Object oldest = loaded.remove(loaded.keySet().iterator().next());
        if (oldest instanceof PictureTexture) ((PictureTexture) oldest).free();
      }
      return thumbnail(texture);
    }
    return Thumbnail.NOT_READY;
  }

  @Override
  public int[] pixels(SourceId source, int tick) {
    Object found = loaded.get(source.value + "@" + Math.max(0, tick) / 100 * 100);
    return found instanceof PictureTexture ? ((PictureTexture) found).pixels() : null;
  }

  private static Thumbnail thumbnail(PictureTexture t) {
    return new Thumbnail(true, t.id(), WIDTH, HEIGHT, 1, 1);
  }
}
