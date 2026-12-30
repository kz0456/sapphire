package dev.sui.mixin;

import dev.sui.config.FontResources;
import java.util.Iterator;
import java.util.Map;
import net.minecraft.client.renderer.texture.ITextureObject;
import net.minecraft.client.renderer.texture.SimpleTexture;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.util.ResourceLocation;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Allows a missing font sheet to load after a reload.
 *
 * <p>{@code deleteTexture} leaves the key in the map, which would keep the missing sprite forever.
 */
@Mixin(value = TextureManager.class, priority = 900)
public abstract class FontTextureReloadMixin {
  @Shadow @Final private Map<ResourceLocation, ITextureObject> mapTextureObjects;

  @Inject(method = "onResourceManagerReload", at = @At("HEAD"))
  private void sui$forgetFonts(CallbackInfo ci) {
    Iterator<Map.Entry<ResourceLocation, ITextureObject>> entries = mapTextureObjects.entrySet().iterator();
    while (entries.hasNext()) {
      Map.Entry<ResourceLocation, ITextureObject> entry = entries.next();
      ResourceLocation key = entry.getKey();
      if (!"minecraft".equals(key.getResourceDomain()) || !FontResources.handles(key.getResourcePath())) continue;
      // the missing sprite is shared by other textures and must never be deleted here
      ITextureObject texture = entry.getValue();
      entries.remove();
      if (texture instanceof SimpleTexture) ((SimpleTexture) texture).deleteGlTexture();
    }
  }
}
