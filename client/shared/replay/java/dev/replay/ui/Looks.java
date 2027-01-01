package dev.replay.ui;

import dev.replay.api.Replays;
import dev.replay.api.SourceId;
import dev.replay.api.Thumbnail;
import dev.replay.engine.PictureTexture;
import dev.replay.ui.kit.Ui;
import dev.sui.feature.colorgrading.ColorGradingModule;

/**
 * A moment of a clip in the colors of each look.
 */
final class Looks {
  private final PictureTexture[] textures = new PictureTexture[ColorGradingModule.LOOKS.length];
  private final int[] graded = new int[textures.length];
  private SourceId source;
  private int tick, width, height, version;
  private int[] plain;

  /**
   * Choose the moment.
   *
   * <p>The last one stays until this is read.
   */
  void of(SourceId id, int at) {
    if (id == null || id.equals(source) && at == tick && plain != null) return;
    Thumbnail now = Replays.engine().thumbnails().get(id, at);
    int[] pixels = now.ready ? Replays.engine().thumbnails().pixels(id, at) : null;
    if (pixels == null) return;
    if (now.width != width || now.height != height) free();
    source = id;
    tick = at;
    width = now.width;
    height = now.height;
    plain = pixels;
    version++;
  }

  /**
   * Draw the moment over a box, cut off at the sides where it does not fit.
   *
   * @return Whether it was read.
   */
  boolean draw(Ui ui, int look, float x, float y, float w, float h, float r) {
    if (plain == null) return false;
    if (textures[look] == null) textures[look] = new PictureTexture(width, height);
    if (graded[look] != version) {
      int[] out = new int[width * height];
      ColorGradingModule.grade(plain, out, ColorGradingModule.look(look));
      textures[look].set(out);
      graded[look] = version;
    }
    float have = (float) width / height, want = w / h, cutU = 0, cutV = 0;
    if (have > want) cutU = (1 - want / have) / 2;
    else cutV = (1 - have / want) / 2;
    ui.image(textures[look].id(), x, y, w, h, r, cutU, cutV, 1 - cutU, 1 - cutV, -1);
    return true;
  }

  void free() {
    for (int i = 0; i < textures.length; i++) {
      if (textures[i] != null) textures[i].free();
      textures[i] = null;
      graded[i] = 0;
    }
    plain = null;
    source = null;
  }
}
