package dev.sui.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import dev.sui.feature.nickhider.NickHiderModule;
import net.minecraft.client.entity.AbstractClientPlayer;
import net.minecraft.util.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Applies the skin switches of Nick Hider.
 *
 * <p>The player model and the first-person arm take their skin from here. Steve is a classic 64x32 skin, so the 64x64 and
 * slim models are not used for a hidden skin.
 */
@Mixin(AbstractClientPlayer.class)
public abstract class NickHiderSkinMixin {
  @ModifyReturnValue(method = "getLocationSkin()Lnet/minecraft/util/ResourceLocation;", at = @At("RETURN"), require = 0)
  private ResourceLocation sui$defaultSkin(ResourceLocation skin) {
    java.util.UUID id = ((AbstractClientPlayer) (Object) this).getUniqueID();
    if (NickHiderModule.hideSkin(id)) return AbstractClientPlayer.locationStevePng;
    // the skin just applied with the Skin Changer, which servers only send after a rejoin
    return dev.sui.skinchanger.OwnSkin.skin(id, skin);
  }
}
