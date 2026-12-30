package dev.sui.mixin.skins;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.authlib.GameProfile;
import dev.sui.Sui;
import dev.sui.skins.PlayerHeadModel;
import dev.sui.skins.PlayerSkins;
import net.minecraft.client.model.ModelBase;
import net.minecraft.client.renderer.tileentity.TileEntitySkullRenderer;
import net.minecraft.entity.Entity;
import net.minecraft.util.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Draws a player head with a matching model when its skin is 64x64, as vanilla's is built for 64x32 textures.
 */
@Mixin(TileEntitySkullRenderer.class)
public abstract class SkinsSkullRendererMixin {
  private static final String DRAW_SKULL = "m_95502655(FFFIFILcom/mojang/authlib/GameProfile;)V";

  /**
   * The skin of the head being drawn, or null for mob skulls and heads without one.
   */
  @Unique private ResourceLocation sui$skin;
  @Unique private PlayerHeadModel sui$headModel;

  @Inject(method = DRAW_SKULL, at = @At("HEAD"), require = 0)
  private void sui$forgetSkin(float x, float y, float z, int side, float rotation, int type, GameProfile owner,
      CallbackInfo ci) {
    sui$skin = null;
  }

  @ModifyExpressionValue(method = DRAW_SKULL, at = @At(value = "INVOKE",
      target = "Lnet/minecraft/client/resources/SkinManager;loadSkin(Lcom/mojang/authlib/minecraft/MinecraftProfileTexture;"
          + "Lcom/mojang/authlib/minecraft/MinecraftProfileTexture$Type;)Lnet/minecraft/util/ResourceLocation;"),
      require = 0)
  private ResourceLocation sui$noteSkin(ResourceLocation skin) {
    sui$skin = skin;
    return skin;
  }

  @WrapOperation(method = DRAW_SKULL, at = @At(value = "INVOKE",
      target = "Lnet/minecraft/client/model/ModelBase;render(Lnet/minecraft/entity/Entity;FFFFFF)V"), require = 0)
  private void sui$tallHead(ModelBase model, Entity entity, float limbSwing, float limbSwingAmount, float age,
      float headYaw, float headPitch, float scale, Operation<Void> original) {
    ModelBase use = model;
    ResourceLocation skin = sui$skin;
    sui$skin = null;
    if (skin != null) {
      try {
        if (PlayerSkins.isModern(skin)) {
          if (sui$headModel == null) sui$headModel = new PlayerHeadModel();
          use = sui$headModel;
        }
      } catch (Throwable error) {
        Sui.reportOnce("player head skins", error);
      }
    }
    original.call(use, entity, limbSwing, limbSwingAmount, age, headYaw, headPitch, scale);
  }
}
