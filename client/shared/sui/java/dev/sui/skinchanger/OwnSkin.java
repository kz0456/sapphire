package dev.sui.skinchanger;

import com.mojang.authlib.minecraft.MinecraftProfileTexture;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.util.ResourceLocation;

/**
 * The skin just applied with the Skin Changer. Servers keep sending the old skin until the player rejoins, so the
 * player's own model, arm and tab entry show this one instead for the rest of the session.
 */
public final class OwnSkin {
  private static volatile UUID player;
  private static volatile String url;
  private static volatile boolean slim;
  private static final Map<String, ResourceLocation> LOADED = new HashMap<String, ResourceLocation>();

  private OwnSkin() {}

  static void set(UUID id, String skinUrl, boolean slimModel) {
    slim = slimModel;
    url = skinUrl;
    player = id;
  }

  public static boolean applies(UUID id) {
    UUID own = player;
    return own != null && own.equals(id) && url != null;
  }

  /**
   * Returns the applied skin for this player, or {@code fallback}.
   *
   * <p>Must be called on the render thread.
   */
  public static ResourceLocation skin(UUID id, ResourceLocation fallback) {
    if (!applies(id)) return fallback;
    ResourceLocation location = texture(url, slim);
    return location == null ? fallback : location;
  }

  public static boolean slim() { return slim; }

  /**
   * Returns the texture of a Mojang cape, using the same cache.
   */
  public static ResourceLocation cape(String url) {
    ResourceLocation location = LOADED.get(url);
    if (location != null) return location;
    try {
      location = Minecraft.getMinecraft().getSkinManager().loadSkin(
          new MinecraftProfileTexture(url, Collections.<String, String>emptyMap()), MinecraftProfileTexture.Type.CAPE);
    } catch (Throwable error) {
      dev.sui.Sui.reportOnce("cape texture", error);
      return null;
    }
    LOADED.put(url, location);
    return location;
  }

  /**
   * Returns the texture of a Mojang skin.
   *
   * <p>This uses the game's skin cache, so conversion and caching work as they do for players.
   */
  public static ResourceLocation texture(String skinUrl, boolean slimModel) {
    if (skinUrl == null) return null;
    String key = skinUrl + (slimModel ? "#slim" : "");
    ResourceLocation location = LOADED.get(key);
    if (location != null) return location;
    try {
      Map<String, String> metadata = slimModel ? Collections.singletonMap("model", "slim") : Collections.<String, String>emptyMap();
      location = Minecraft.getMinecraft().getSkinManager().loadSkin(
          new MinecraftProfileTexture(skinUrl, metadata), MinecraftProfileTexture.Type.SKIN);
    } catch (Throwable error) {
      dev.sui.Sui.reportOnce("skin changer texture", error);
      return null;
    }
    LOADED.put(key, location);
    return location;
  }
}
