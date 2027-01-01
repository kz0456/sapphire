package dev.replay.play;

import dev.replay.adapter.Adapters;
import dev.replay.adapter.PackAdapter;
import dev.replay.api.ReplayError;
import dev.replay.api.ResourcePacks;
import dev.replay.api.Thumbnail;
import dev.replay.engine.EngineImpl;
import dev.replay.engine.PictureTexture;
import dev.replay.mixin.host.PackEntryAccessor;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.settings.GameSettings;

/**
 * The resource packs of the clips.
 *
 * <p>The game's list of used packs is changed while a clip needs others, but the options never are. The player's choice is
 * loaded again when the replay closes, and is still in options.txt if the game stops before that. Must be called on the
 * client thread.
 */
public final class Packs implements ResourcePacks {
  /**
   * The nanoseconds spent on new pictures per sixtieth of a second, which keeps a list of hundreds of packs smooth.
   */
  private static final long PICTURES = 4_000_000;

  private final Minecraft mc = Minecraft.getMinecraft();

  /**
   * The entries which are loaded for each value of {@code Clip.packs}.
   */
  private final Map<List<String>, List<Object>> found = new HashMap<>();

  /**
   * The packs which the game could not load.
   */
  private final Set<List<String>> broken = new HashSet<>();

  /**
   * The player's entries, or null if they are loaded.
   */
  private List<Object> own;

  /**
   * The entries loaded instead of the player's.
   */
  private List<Object> loaded;
  private List<String> names;
  private Map<String, Object> byName, byFile;

  private static final class Picture {
    /**
     * The entry, or null for the game's own pack.
     */
    final Object entry;
    final PictureTexture texture;
    final Thumbnail shown;

    Picture(Object entry, PictureTexture texture) {
      this.entry = entry;
      this.texture = texture;
      shown = new Thumbnail(true, texture.id(), texture.width, texture.height, 1, 1);
    }
  }

  private final Map<List<Object>, Picture> pictures = new HashMap<>();
  private long picturesFrom, picturesTook;

  @Override
  public void refresh() {
    if (Adapters.packs == null) return;
    try {
      mc.getResourcePackRepository().updateRepositoryEntriesAll();
    } catch (RuntimeException e) {
      EngineImpl.LOG.warn("The resource pack folder could not be read", e);
    }
    names = null;
    found.clear();
  }

  private void read() {
    if (names != null) return;
    PackAdapter adapter = Adapters.packs;
    List<String> all = new ArrayList<>();
    byName = new HashMap<>();
    byFile = new HashMap<>();
    if (adapter != null)
      for (Object entry : adapter.entries()) {
        String name = adapter.name(entry);
        if (byName.putIfAbsent(name, entry) == null) all.add(name);
        byFile.putIfAbsent(file(name), entry);
      }
    names = Collections.unmodifiableList(all);
    Set<Object> known = Collections.newSetFromMap(new IdentityHashMap<>());
    known.addAll(byName.values());
    pictures.values().removeIf(picture -> {
      if (picture.entry == null || known.contains(picture.entry)) return false;
      picture.texture.free();
      return true;
    });
  }

  private static String file(String name) {
    return name.substring(name.lastIndexOf('/') + 1);
  }

  private Object entry(String name) {
    read();
    Object entry = byName.get(name);
    return entry != null ? entry : byFile.get(file(name));
  }

  @Override
  public List<String> names() {
    read();
    return names;
  }

  @Override
  public String find(String name) {
    Object entry = entry(name);
    return entry == null ? null : Adapters.packs.name(entry);
  }

  @Override
  public Thumbnail icon(String name, int pixels) {
    Object entry = name == null ? null : entry(name);
    if (name != null && entry == null) return Thumbnail.NOT_READY;
    pixels = Math.max(4, Math.min(256, pixels));
    List<Object> key = Arrays.asList(entry == null ? "" : Adapters.packs.name(entry), pixels);
    Picture picture = pictures.get(key);
    if (picture != null) return picture.shown;
    long now = System.nanoTime();
    if (now - picturesFrom > 16_000_000) {
      picturesFrom = now;
      picturesTook = 0;
    }
    if (picturesTook > PICTURES) return Thumbnail.NOT_READY;
    BufferedImage image = null;
    try {
      if (entry instanceof PackEntryAccessor) image = ((PackEntryAccessor) entry).host$icon();
      if (image == null) image = mc.getResourcePackRepository().rprDefaultResourcePack.getPackImage();
    } catch (Exception e) {
      // this is an IOException, which 1.7.10 does not declare
      EngineImpl.LOG.debug("No picture for the resource pack {}", name, e);
    }
    PictureTexture texture = new PictureTexture(pixels, pixels);
    texture.set(image == null ? new int[pixels * pixels] : scaled(image, pixels));
    pictures.put(key, picture = new Picture(entry, texture));
    picturesTook += System.nanoTime() - now;
    return picture.shown;
  }

  /**
   * Scale a picture to a size.
   *
   * <p>Each pixel is the mean of what it covers, so that small versions of large pictures stay clean and pixel art stays
   * sharp.
   */
  static int[] scaled(BufferedImage image, int size) {
    int w = image.getWidth(), h = image.getHeight(), side = Math.max(w, h);
    int[] from = image.getRGB(0, 0, w, h, null, 0, w), to = new int[size * size];
    double step = (double) side / size, left = (side - w) / 2.0, top = (side - h) / 2.0;
    for (int y = 0; y < size; y++) {
      double y1 = y * step - top, y2 = y1 + step;
      for (int x = 0; x < size; x++) {
        double x1 = x * step - left, x2 = x1 + step, a = 0, r = 0, g = 0, b = 0;
        for (int j = Math.max(0, (int) Math.floor(y1)); j < h && j < y2; j++)
          for (int i = Math.max(0, (int) Math.floor(x1)); i < w && i < x2; i++) {
            double part = (Math.min(j + 1, y2) - Math.max(j, y1)) * (Math.min(i + 1, x2) - Math.max(i, x1));
            int argb = from[j * w + i];
            part *= argb >>> 24;
            a += part;
            r += part * (argb >> 16 & 255);
            g += part * (argb >> 8 & 255);
            b += part * (argb & 255);
          }
        if (a <= 0) continue;
        int alpha = (int) Math.min(255, Math.round(a / (step * step)));
        to[y * size + x] = alpha << 24 | (int) Math.round(r / a) << 16 | (int) Math.round(g / a) << 8 | (int) Math.round(b / a);
      }
    }
    return to;
  }

  @Override
  public void release() {
    for (Picture picture : pictures.values()) picture.texture.free();
    pictures.clear();
  }

  private List<Object> entries(List<String> packs) {
    if (packs == null || broken.contains(packs)) return own();
    List<Object> entries = found.get(packs);
    if (entries == null) {
      entries = new ArrayList<>();
      for (String name : packs) {
        Object entry = entry(name);
        if (entry != null && !entries.contains(entry)) entries.add(entry);
      }
      found.put(packs, entries);
    }
    return entries.isEmpty() && !packs.isEmpty() ? own() : entries;
  }

  private List<Object> own() {
    return own == null ? current() : own;
  }

  private static List<Object> current() {
    return new ArrayList<>(Adapters.packs.chosen());
  }

  /**
   * Whether both lists hold the very same entries.
   *
   * <p>A pack that was changed on disk has a new entry, so it is loaded again.
   */
  private static boolean same(List<?> a, List<?> b) {
    if (a.size() != b.size()) return false;
    for (int i = 0; i < a.size(); i++) if (a.get(i) != b.get(i)) return false;
    return true;
  }

  /**
   * Whether the packs a clip asks for are loaded.
   *
   * <p>This is cheap enough to call every frame.
   */
  boolean fit(List<String> packs) {
    if (Adapters.packs == null) return true;
    if (own == null) return packs == null || same(entries(packs), own());
    return same(entries(packs), loaded);
  }

  /**
   * Load the packs a clip asks for.
   *
   * <p>This takes half a second or more.
   */
  void load(List<String> packs, Problems problems) {
    List<Object> wanted = entries(packs);
    if (own == null) own = current();
    if (use(wanted)) {
      loaded = wanted;
      if (same(loaded, own)) own = loaded = null;
      return;
    }
    // the game fell back to no pack at all
    loaded = Collections.emptyList();
    if (packs == null || !broken.add(packs)) throw new IllegalStateException("The resource packs could not be loaded");
    problems.add(ReplayError.Code.PACK_BROKEN, String.join(", ", packs), null);
  }

  /**
   * Whether other packs than the player's own are loaded.
   */
  boolean changed() {
    return own != null;
  }

  /**
   * Load the player's own packs, unless they already are.
   */
  void restore() {
    broken.clear();
    found.clear();
    if (own == null) return;
    List<Object> back = own;
    own = loaded = null;
    if (!use(back)) EngineImpl.LOG.warn("The player's resource packs could not be loaded again");
  }

  /**
   * Make the game use these entries.
   *
   * <p>The game also forgets the player's choice if it fails.
   *
   * @return Whether the game could load them.
   */
  private boolean use(List<Object> entries) {
    GameSettings options = mc.gameSettings;
    List<List<String>> lists = Adapters.packs.saved(options), kept = new ArrayList<>();
    for (List<String> list : lists) kept.add(new ArrayList<>(list));
    long start = System.nanoTime();
    List<Object> before = current();
    Adapters.packs.choose(entries);
    try {
      mc.refreshResources();
    } finally {
      for (int i = 0; i < lists.size(); i++)
        if (!lists.get(i).equals(kept.get(i))) {
          lists.get(i).clear();
          lists.get(i).addAll(kept.get(i));
        }
    }
    List<Object> now = current();
    for (Object entry : before) if (!now.contains(entry)) Adapters.packs.close(entry);
    EngineImpl.LOG.info("Loaded {} resource packs in {} ms", entries.size(), (System.nanoTime() - start) / 1_000_000);
    return same(now, entries);
  }
}
