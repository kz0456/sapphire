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

  @Override
  public void sui$replaceSession(Session replacement) {
    session = replacement;
  }
}
