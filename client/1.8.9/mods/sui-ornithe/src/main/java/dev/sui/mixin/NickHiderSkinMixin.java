package dev.sui.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.mojang.authlib.GameProfile;
import dev.sui.feature.nickhider.NickHiderModule;
import java.util.UUID;
import net.minecraft.client.network.NetworkPlayerInfo;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.util.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Applies the skin switches of Nick Hider.
 *
 * <p>The player model, first-person arm and tab list heads all take their skin from the tab list entry.
 */
@Mixin(NetworkPlayerInfo.class)
public abstract class NickHiderSkinMixin {
  @Shadow public abstract GameProfile getGameProfile();

  @ModifyReturnValue(method = "getLocationSkin", at = @At("RETURN"), require = 0)
  private ResourceLocation sui$defaultSkin(ResourceLocation skin) {
    UUID id = getGameProfile() == null ? null : getGameProfile().getId();
    if (NickHiderModule.hideSkin(id)) return DefaultPlayerSkin.getDefaultSkin(id);
    // the skin just applied with the Skin Changer, which servers only send after a rejoin
    return dev.sui.skinchanger.OwnSkin.skin(id, skin);
  }

  @ModifyReturnValue(method = "getSkinType", at = @At("RETURN"), require = 0)
  private String sui$defaultModel(String type) {
    UUID id = getGameProfile() == null ? null : getGameProfile().getId();
    if (NickHiderModule.hideSkin(id)) return DefaultPlayerSkin.getSkinType(id);
    if (dev.sui.skinchanger.OwnSkin.applies(id)) return dev.sui.skinchanger.OwnSkin.slim() ? "slim" : "default";
    return type;
  }
}
