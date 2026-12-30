package dev.sui.social;

import dev.sui.Sui;
import java.awt.Graphics;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import javax.imageio.ImageIO;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.util.ResourceLocation;

/**
 * The OptiFine capes, loaded as OptiFine's CapeUtils does: {@code s.optifine.net/capes/<name>.png} for every player
 * whose name is letters, digits and underscores, drawn onto a 64 x 32 canvas (doubled until the image fits, so HD capes
 * keep their pixels) and shown once the download succeeded. A player without one gets no cape from here.
 */
public final class OptifineCapes {
  private static final int LIMIT = 1 << 20, MAX_PLAYERS = 512;

  private static final class Cape {
    volatile BufferedImage image;
    ResourceLocation location;
  }

  private static final Map<String, Cape> capes = new ConcurrentHashMap<String, Cape>();
  private static final ExecutorService DOWNLOADS = Executors.newFixedThreadPool(2, task -> {
    Thread thread = new Thread(task, "Sapphire OptiFine capes");
    thread.setDaemon(true);
    return thread;
  });

  private OptifineCapes() {}

  /**
   * Returns the OptiFine cape of a player.
   *
   * <p>This is null if there is none, it is not loaded yet or OptiFine does not look up the name. Must be called on the
   * render thread.
   */
  public static ResourceLocation textureFor(String name) {
    try {
      if (!validName(name)) return null;
      String key = name.toLowerCase(Locale.ROOT);
      Cape cape = capes.get(key);
      if (cape == null) {
        if (capes.size() >= MAX_PLAYERS) return null;
        cape = new Cape();
        capes.put(key, cape);
        load(name, cape);
        return null;
      }
      if (cape.location != null) return cape.location;
      BufferedImage image = cape.image;
      if (image == null) return null;
      cape.image = null;
      cape.location = new ResourceLocation("sapphire", "capeof/" + key);
      Minecraft.getMinecraft().getTextureManager().loadTexture(cape.location, new DynamicTexture(image));
      return cape.location;
    } catch (Throwable error) {
      Sui.reportOnce("optifine cape", error);
      return null;
    }
  }

  /**
   * Whether a name has only letters, digits and underscores, which is OptiFine's own check.
   *
   * <p>This is a loop because it runs for every player in every frame.
   */
  private static boolean validName(String name) {
    int n = name == null ? 0 : name.length();
    if (n == 0 || n > 16) return false;
    for (int i = 0; i < n; i++) {
      char c = name.charAt(i);
      if (!(c >= 'a' && c <= 'z' || c >= 'A' && c <= 'Z' || c >= '0' && c <= '9' || c == '_')) return false;
    }
    return true;
  }

  private static void load(String name, Cape cape) {
    DOWNLOADS.execute(() -> {
      try {
        HttpURLConnection connection = (HttpURLConnection) new URL("http://s.optifine.net/capes/" + name + ".png").openConnection();
        connection.setConnectTimeout(10_000);
        connection.setReadTimeout(15_000);
        connection.setInstanceFollowRedirects(true);
        connection.setRequestProperty("User-Agent", "Sapphire");
        if (connection.getResponseCode() / 100 != 2) return;
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (InputStream in = connection.getInputStream()) {
          byte[] buffer = new byte[8192];
          for (int read; (read = in.read(buffer)) != -1; ) {
            bytes.write(buffer, 0, read);
            if (bytes.size() > LIMIT) return;
          }
        }
        BufferedImage raw = ImageIO.read(new java.io.ByteArrayInputStream(bytes.toByteArray()));
        if (raw == null || raw.getWidth() > 2048 || raw.getHeight() > 1024) return;
        cape.image = parse(raw);
      } catch (Throwable ignored) {
        // there is no cape, OptiFine's server cannot be reached or the image is broken. the player shows no OptiFine
        // cape
      }
    });
  }

  /**
   * Returns the image at the top left of the smallest multiple of 64 x 32 that holds it, like OptiFine's
   * {@code CapeUtils.parseCape}.
   */
  static BufferedImage parse(BufferedImage image) {
    int width = 64, height = 32;
    while (width < image.getWidth() || height < image.getHeight()) {
      width *= 2;
      height *= 2;
    }
    BufferedImage canvas = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
    Graphics g = canvas.getGraphics();
    g.drawImage(image, 0, 0, null);
    g.dispose();
    return canvas;
  }
}
