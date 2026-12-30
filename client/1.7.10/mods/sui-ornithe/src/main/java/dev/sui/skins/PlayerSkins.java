package dev.sui.skins;

import com.mojang.authlib.minecraft.MinecraftProfileTexture;
import dev.sui.Sui;
import dev.sui.mixin.skins.SkinsDownloadedImageAccessor;
import java.awt.image.BufferedImage;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.ITextureObject;
import net.minecraft.util.ResourceLocation;

/**
 * Stores which players have a slim ("Alex") skin, and checks whether a skin texture is in the 64x64 layout.
 */
public final class PlayerSkins {
  /**
   * Whether each player's skin is slim.
   *
   * <p>Written by the skin loader and read by the renderer. Players without an entry use the classic model.
   */
  private static final Map<UUID, Boolean> SLIM = new ConcurrentHashMap<UUID, Boolean>();

  private PlayerSkins() {
  }

  /**
   * Reads the arm model from the skin's metadata, where Mojang marks slim skins with {@code "model": "slim"}.
   */
  public static void remember(UUID player, MinecraftProfileTexture skin) {
    if (player == null || skin == null) return;
    boolean slim = false;
    try {
      slim = "slim".equals(skin.getMetadata("model"));
    } catch (Throwable error) {
      // an authlib without texture metadata leaves everyone on the classic model
      Sui.reportOnce("slim skin metadata", error);
    }
    SLIM.put(player, slim);
  }

  public static boolean isSlim(UUID player) {
    if (dev.sui.skinchanger.OwnSkin.applies(player)) return dev.sui.skinchanger.OwnSkin.slim();
    return player != null && Boolean.TRUE.equals(SLIM.get(player));
  }

  /**
   * Whether the downloaded image behind {@code skin} is 64x64.
   *
   * <p>Until it is loaded, or when the conversion failed, the texture is 64x32 and only the vanilla model maps it
   * correctly.
   */
  public static boolean isModern(ResourceLocation skin) {
    if (skin == null) return false;
    ITextureObject texture = Minecraft.getMinecraft().getTextureManager().getTexture(skin);
    if (!(texture instanceof SkinsDownloadedImageAccessor)) return false;
    BufferedImage image = ((SkinsDownloadedImageAccessor) texture).sui$image();
    return image != null && image.getWidth() == SkinImage.SIZE && image.getHeight() == SkinImage.SIZE;
  }
}
