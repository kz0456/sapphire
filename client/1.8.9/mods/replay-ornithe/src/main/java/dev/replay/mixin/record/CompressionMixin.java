package dev.replay.mixin.record;

import dev.replay.record.Tap;
import io.netty.channel.Channel;
import net.minecraft.network.NetworkManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(NetworkManager.class)
public abstract class CompressionMixin {
  @Shadow private Channel channel;

  @Inject(method = "setCompressionTreshold", at = @At("RETURN"))
  private void record$compressed(int threshold, CallbackInfo ci) {
    Tap.compressed(this.channel.pipeline());
  }
}
