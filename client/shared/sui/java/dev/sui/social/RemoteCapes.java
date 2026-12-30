package dev.sui.social;

import dev.sapphire.replay.ReplayState;
import dev.sui.Sui;
import dev.sui.feature.Features;
import dev.sui.feature.online.SapphireOnlineModule;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import javax.imageio.ImageIO;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.util.ResourceLocation;

/**
 * The capes of Sapphire's own catalog, which are the ones players chose in Cosmetics or were given.
 *
 * <p>The picture is downloaded once per ID on a background thread. The render thread only turns it into a texture and
 * steps through the frames of an animated cape. The Cosmetics page uses the same textures for its cards, see
 * {@link #location}.
 */
public final class RemoteCapes {
  private static final class Sheet {
    volatile int[] pixels;
    volatile int width, frameHeight, frames, frameTime;
    volatile boolean failed;
    DynamicTexture texture, placeholder;
    ResourceLocation location;
    int shown = -1;
  }

  private static final Map<String, Sheet> sheets = new ConcurrentHashMap<String, Sheet>();

  private RemoteCapes() {}

  /**
   * Returns the texture of a player's Sapphire cape.
   *
   * <p>This is null if they do not use Sapphire or have no cape, capes are switched off, or it is still downloading. Must
   * be called on the render thread.
   */
  public static ResourceLocation textureFor(UUID player) {
    try {
      SapphireOnlineModule module = Features.get(SapphireOnlineModule.class);
      if (module == null || !module.enabled() || !module.showCapes()) return null;
      SapphireNet.Info info = SapphireNet.info(player);
      if (info == null || !validId(info.cape)) return null;
      Sheet sheet = sheet(info.cape);
      if (sheet == null || sheet.failed || sheet.pixels == null) return null;
      show(sheet, info.cape);
      return sheet.location;
    } catch (Throwable error) {
      Sui.reportOnce("remote cape", error);
      return null;
    }
  }

  /**
   * Returns a texture location that stays the same for a cape of the catalog, or null if the ID is not valid.
   *
   * <p>It is transparent until the picture has arrived. An animated cape steps through its frames while drawn. Must be
   * called on the render thread.
   */
  public static ResourceLocation location(String id) {
    try {
      if (!validId(id)) return null;
      Sheet sheet = sheet(id);
      if (sheet == null) return null;
      if (sheet.location == null) {
        sheet.placeholder = new DynamicTexture(64, 32);
        sheet.location = new ResourceLocation("sapphire", "remote_capes/" + id.toLowerCase(Locale.ROOT));
        Minecraft.getMinecraft().getTextureManager().loadTexture(sheet.location, sheet.placeholder);
      }
      if (!sheet.failed && sheet.pixels != null) show(sheet, id);
      return sheet.location;
    } catch (Throwable error) {
      Sui.reportOnce("remote cape", error);
      return null;
    }
  }

  private static Sheet sheet(String id) {
    Sheet sheet = sheets.get(id);
    if (sheet == null) {
      if (sheets.size() > 40) return null;
      sheet = new Sheet();
      sheets.put(id, sheet);
      load(id, sheet);
    }
    return sheet;
  }

  /**
   * Put the current frame into the texture of the sheet, which is created on first use.
   */
  private static void show(Sheet sheet, String id) {
    if (sheet.texture == null) {
      sheet.texture = new DynamicTexture(sheet.width, sheet.frameHeight);
      if (sheet.location == null) sheet.location = new ResourceLocation("sapphire", "remote_capes/" + id.toLowerCase(Locale.ROOT));
      Minecraft.getMinecraft().getTextureManager().loadTexture(sheet.location, sheet.texture);
      if (sheet.placeholder != null) {
        sheet.placeholder.deleteGlTexture();
        sheet.placeholder = null;
      }
    }
    int frame = sheet.frames <= 1 ? 0 : (int) ((ReplayState.millis() / (50L * sheet.frameTime)) % sheet.frames);
    if (frame != sheet.shown) {
      sheet.shown = frame;
      System.arraycopy(sheet.pixels, frame * sheet.frameHeight * sheet.width, sheet.texture.getTextureData(), 0, sheet.width * sheet.frameHeight);
      sheet.texture.updateDynamicTexture();
    }
  }

  /**
   * Whether an ID has 1 to 32 letters, digits or underscores.
   *
   * <p>This is a loop instead of a regex because it runs for every player in every frame.
   */
  private static boolean validId(String id) {
    int n = id == null ? 0 : id.length();
    if (n == 0 || n > 32) return false;
    for (int i = 0; i < n; i++) {
      char c = id.charAt(i);
      if (!(c >= 'a' && c <= 'z' || c >= 'A' && c <= 'Z' || c >= '0' && c <= '9' || c == '_')) return false;
    }
    return true;
  }

  private static void load(final String id, final Sheet sheet) {
    Thread thread = new Thread(new Runnable() {
      @Override public void run() {
        try {
          byte[] png = SapphireNet.fetch("/cdn/capes/" + id + "/cape.png");
          JsonObject meta = new JsonParser().parse(new String(SapphireNet.fetch("/cdn/capes/" + id + "/cape.json"), StandardCharsets.UTF_8)).getAsJsonObject();
          int fh = meta.get("fh").getAsInt(), frames = meta.get("frames").getAsInt(), time = Math.max(1, meta.get("frametime").getAsInt());
          BufferedImage image = ImageIO.read(new ByteArrayInputStream(png));
          int w = image.getWidth();
          if (w < 22 || w > 1024 || fh < 17 || frames < 1 || frames > 64 || image.getHeight() < fh * frames) throw new IllegalStateException("bad cape sheet");
          sheet.pixels = image.getRGB(0, 0, w, fh * frames, null, 0, w);
          sheet.width = w;
          sheet.frameHeight = fh;
          sheet.frames = frames;
          sheet.frameTime = time;
        } catch (Throwable error) {
          sheet.failed = true;
        }
      }
    }, "sapphire-cape-download");
    thread.setDaemon(true);
    thread.start();
  }
}
