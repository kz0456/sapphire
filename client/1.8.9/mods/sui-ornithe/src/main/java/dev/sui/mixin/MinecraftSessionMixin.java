package dev.sui.mixin;

import dev.sui.sapphire.SessionTarget;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Session;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(Minecraft.class)
abstract class MinecraftSessionMixin implements SessionTarget {
  @Shadow @Final @Mutable private Session session;
  @Shadow @Final private com.mojang.authlib.properties.PropertyMap profileProperties;

  @Override
  public void sui$replaceSession(Session replacement) {
    profileProperties.clear();
    session = replacement;
  }
}
