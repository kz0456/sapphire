package dev.sui.config;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.ornithemc.osl.core.api.util.NamespacedIdentifier;
import net.ornithemc.osl.core.api.util.NamespacedIdentifiers;
import net.ornithemc.osl.core.api.util.function.IOSupplier;
import net.ornithemc.osl.resource.loader.api.resource.ResourceType;
import net.ornithemc.osl.resource.loader.api.resource.pack.ResourcePack;

/**
 * Reads fonts from one pack stack, shared by the width readers and the texture uploader for the duration of a reload.
 */
public final class FontResources {
  private static final String SIZES = "font/glyph_sizes.bin";
  private static final String NORMAL = "textures/font/";
  private static final String[] HD = {"mcpatcher/font/", "optifine/font/"};
  private final List<ResourcePack> packs;
  private final Map<String, File> sheets = new HashMap<>();

  public FontResources(List<ResourcePack> packs) {
    this.packs = packs;
  }

  public static boolean handles(String path) {
    if (SIZES.equals(path)) return true;
    if (!path.startsWith(NORMAL) && !path.startsWith(HD[0]) && !path.startsWith(HD[1])) return false;
    String name = path.substring(path.indexOf("/font/") + 6);
    return name.equals("ascii.png") || name.equals("ascii.properties") || name.equals("ascii_sga.png")
        || name.equals("ascii_sga.properties") || (name.startsWith("unicode_page_") && name.endsWith(".png"));
  }

  public static final class File {
    public final NamespacedIdentifier location;
    public final int index;
    public final IOSupplier<InputStream> open;

    File(String path, int index, IOSupplier<InputStream> open) {
      this.location = NamespacedIdentifiers.from("minecraft", path);
      this.index = index;
      this.open = open;
    }
  }

  public synchronized File resolve(String path) {
    boolean properties = path.endsWith(".properties");
    String image = properties ? path.substring(0, path.length() - ".properties".length()) + ".png" : path;
    if (image.startsWith(HD[1])) image = HD[0] + image.substring(HD[1].length());
    if (!sheets.containsKey(image)) {
      File match = find(image);
      // unicode pages can be numerous and large, so only cache the ASCII sheets and sizes, which are read often
      if (image.contains("/unicode_page_")) return match;
      sheets.put(image, match);
    }
    File sheet = sheets.get(image);
    if (!properties || sheet == null) return sheet;
    String source = sheet.location.identifier();
    String widths = source.substring(0, source.length() - 4) + ".properties";
    // a pack above the image may adjust its spacing on purpose, but a pack below it belongs to a different font
    for (int i = packs.size() - 1; i >= sheet.index; i--) {
      IOSupplier<InputStream> stream = stream(i, widths);
      // if the image of this pack was rejected, its own measurements are unusable too
      if (stream != null && i > sheet.index && stream(i, source) != null) continue;
      if (stream != null) return new File(widths, i, stream);
    }
    return null;
  }

  private File find(String path) {
    boolean alternate = path.startsWith(HD[0]);
    String name = path.substring(path.lastIndexOf('/') + 1);
    for (int i = packs.size() - 1; i >= 0; i--) {
      if (alternate) {
        for (String root : HD) {
          File sheet = read(i, root + name);
          if (sheet != null) return sheet;
        }
        // a regular sheet in a higher pack takes precedence over both HD folders in lower packs
        if (stream(i, NORMAL + name) != null) {
          File regular = resolve(NORMAL + name);
          if (regular != null && regular.index == i) return null;
        }
      } else {
        File file = read(i, path);
        if (file != null) return file;
      }
    }
    return null;
  }

  private IOSupplier<InputStream> stream(int index, String path) {
    return packs.get(index).getResource(ResourceType.CLIENT_ASSETS, NamespacedIdentifiers.from("minecraft", path));
  }

  private File read(int index, String path) {
    IOSupplier<InputStream> stream = stream(index, path);
    if (stream == null) return null;
    try (InputStream in = stream.get()) {
      byte[] bytes = SIZES.equals(path) ? FontData.sizes(in) : FontData.sheet(in, path.endsWith("/ascii.png"));
      return bytes == null ? null : new File(path, index, () -> new ByteArrayInputStream(bytes));
    } catch (IOException | RuntimeException corrupt) {
      // continue down the stack, including the game's built-in assets
      return null;
    }
  }
}
