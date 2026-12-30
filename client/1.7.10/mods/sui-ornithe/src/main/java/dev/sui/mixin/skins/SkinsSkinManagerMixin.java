package dev.sui.mixin.skins;

import com.mojang.authlib.minecraft.MinecraftProfileTexture;
import dev.sui.skins.PlayerSkins;
import net.minecraft.client.entity.AbstractClientPlayer;
import net.minecraft.client.resources.SkinManager;
import net.minecraft.client.resources.SkinManager$SkinAvailableCallback;
import net.minecraft.util.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Stores the arm model from a skin's metadata before the skin can be shown.
 */
@Mixin(SkinManager.class)
public abstract class SkinsSkinManagerMixin {
  @Inject(method = "loadSkin(Lcom/mojang/authlib/minecraft/MinecraftProfileTexture;"
      + "Lcom/mojang/authlib/minecraft/MinecraftProfileTexture$Type;"
      + "Lnet/minecraft/client/resources/SkinManager$SkinAvailableCallback;)Lnet/minecraft/util/ResourceLocation;",
      at = @At("HEAD"), require = 0)
  private void sui$readArmModel(MinecraftProfileTexture texture, MinecraftProfileTexture.Type type,
      SkinManager$SkinAvailableCallback callback, CallbackInfoReturnable<ResourceLocation> cir) {
    if (type == MinecraftProfileTexture.Type.SKIN && callback instanceof AbstractClientPlayer) {
      PlayerSkins.remember(((AbstractClientPlayer) callback).getUniqueID(), texture);
    }
  }
}
