package dev.sui.mixin.skins;

import dev.sui.Sui;
import dev.sui.skins.PlayerSkinModel;
import dev.sui.skins.PlayerSkins;
import net.minecraft.client.entity.AbstractClientPlayer;
import net.minecraft.client.model.ModelBiped;
import net.minecraft.client.renderer.entity.RenderPlayer;
import net.minecraft.client.renderer.entity.RendererLivingEntity;
import net.minecraft.entity.player.EntityPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Chooses the model per player for the length of each draw: slim or classic for a 64x64 skin, and the game's own for a
 * 64x32 one.
 *
 * <p>One RenderPlayer draws every player. Both the body pass (mainModel) and the extras that read modelBipedMain see the
 * choice, while armor keeps its own models.
 */
@Mixin(RenderPlayer.class)
public abstract class SkinsRenderPlayerMixin extends RendererLivingEntity {
  @Shadow private ModelBiped modelBipedMain;

  @Unique private ModelBiped sui$vanillaModel;
  @Unique private PlayerSkinModel sui$classicModel;
  @Unique private PlayerSkinModel sui$slimModel;
  @Unique private boolean sui$failed;

  private SkinsRenderPlayerMixin() {
    super(null, 0.0F);
  }

  @Inject(method = "doRender(Lnet/minecraft/client/entity/AbstractClientPlayer;DDDFF)V", at = @At("HEAD"), require = 0)
  private void sui$pickModel(AbstractClientPlayer player, double x, double y, double z, float yaw, float partialTicks,
      CallbackInfo ci) {
    sui$use(player);
  }

  @Inject(method = "doRender(Lnet/minecraft/client/entity/AbstractClientPlayer;DDDFF)V", at = @At("RETURN"), require = 0)
  private void sui$restoreModel(AbstractClientPlayer player, double x, double y, double z, float yaw, float partialTicks,
      CallbackInfo ci) {
    sui$restore();
  }

  @Inject(method = "renderFirstPersonArm(Lnet/minecraft/entity/player/EntityPlayer;)V", at = @At("HEAD"), require = 0)
  private void sui$pickArmModel(EntityPlayer player, CallbackInfo ci) {
    sui$use(player);
  }

  /**
   * Draws the sleeve right after the bare first-person arm, already posed by the model.
   */
  @Inject(method = "renderFirstPersonArm(Lnet/minecraft/entity/player/EntityPlayer;)V",
      at = @At(value = "INVOKE", target = "Lnet/minecraft/client/model/ModelRenderer;render(F)V", shift = At.Shift.AFTER),
      require = 0)
  private void sui$drawSleeve(EntityPlayer player, CallbackInfo ci) {
    if (modelBipedMain instanceof PlayerSkinModel) ((PlayerSkinModel) modelBipedMain).bipedRightArmWear.render(0.0625F);
  }

  @Inject(method = "renderFirstPersonArm(Lnet/minecraft/entity/player/EntityPlayer;)V", at = @At("RETURN"), require = 0)
  private void sui$restoreArmModel(EntityPlayer player, CallbackInfo ci) {
    sui$restore();
  }

  @Unique
  private void sui$use(EntityPlayer player) {
    if (sui$vanillaModel == null) sui$vanillaModel = modelBipedMain;
    ModelBiped chosen = sui$vanillaModel;
    if (!sui$failed && player instanceof AbstractClientPlayer) {
      try {
        AbstractClientPlayer clientPlayer = (AbstractClientPlayer) player;
        if (PlayerSkins.isModern(clientPlayer.getLocationSkin())) {
          if (PlayerSkins.isSlim(clientPlayer.getUniqueID())) {
            if (sui$slimModel == null) sui$slimModel = new PlayerSkinModel(true);
            chosen = sui$slimModel;
          } else {
            if (sui$classicModel == null) sui$classicModel = new PlayerSkinModel(false);
            chosen = sui$classicModel;
          }
        }
      } catch (Throwable error) {
        sui$failed = true;
        Sui.reportOnce("player skin models", error);
      }
    }
    sui$set(chosen);
  }

  @Unique
  private void sui$restore() {
    if (sui$vanillaModel != null && modelBipedMain != sui$vanillaModel) sui$set(sui$vanillaModel);
  }

  @Unique
  private void sui$set(ModelBiped model) {
    modelBipedMain = model;
    mainModel = model;
  }
}
