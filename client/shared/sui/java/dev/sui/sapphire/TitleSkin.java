package dev.sui.sapphire;

import com.mojang.authlib.GameProfile;
import com.mojang.authlib.minecraft.MinecraftProfileTexture;
import net.minecraft.client.Minecraft;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.Session;

/**
 * The skin on the title screen.
 *
 * <p>Each request for a skin belongs to the account that started it.
 */
final class TitleSkin {
  final Session session;
  private volatile MinecraftProfileTexture skin;
  private ResourceLocation texture;

  TitleSkin(Minecraft mc) {
    session = mc.getSession();
    GameProfile player = session.getProfile();
    if (player == null || player.getId() == null) return;
    Thread lookup = new Thread(() -> {
      try {
        GameProfile profile = mc.getSessionService().fillProfileProperties(
            new GameProfile(player.getId(), player.getName()), false);
        skin = mc.getSessionService().getTextures(profile, false).get(MinecraftProfileTexture.Type.SKIN);
      } catch (Throwable error) {
        dev.sui.Sui.reportOnce("title screen skin", error);
      }
    }, "Sapphire skin lookup");
    lookup.setDaemon(true);
    lookup.start();
  }

  ResourceLocation texture(Minecraft mc) {
    if (texture == null && skin != null)
      texture = mc.getSkinManager().loadSkin(skin, MinecraftProfileTexture.Type.SKIN);
    GameProfile player = session.getProfile();
    ResourceLocation shown = texture == null ? Gfx.STEVE : texture;
    // a skin that was just applied with the Skin Changer, which the session server may not have yet
    return player == null ? shown : dev.sui.skinchanger.OwnSkin.skin(player.getId(), shown);
  }
}
