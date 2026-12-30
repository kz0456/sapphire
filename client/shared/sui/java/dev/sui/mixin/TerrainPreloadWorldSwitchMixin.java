package dev.sui.mixin;

import dev.sui.terrain.TerrainPreload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.WorldClient;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Minecraft.class)
abstract class TerrainPreloadWorldSwitchMixin {
  @Shadow public WorldClient theWorld;

  @Inject(method = "loadWorld(Lnet/minecraft/client/multiplayer/WorldClient;Ljava/lang/String;)V", at = @At("HEAD"))
  private void sui$dropSavedTerrain(WorldClient next, String message, CallbackInfo ci) {
    if (next == theWorld) return;
    TerrainPreload.Provider provider = TerrainPreload.provider(theWorld);
    if (provider != null) provider.sui$clearCachedChunks();
  }
}
