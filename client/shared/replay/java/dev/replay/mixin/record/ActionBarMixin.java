package dev.replay.mixin.record;

import dev.replay.record.RecordHooks;
import net.minecraft.client.gui.GuiIngame;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GuiIngame.class)
public abstract class ActionBarMixin {
  @Inject(method = "setRecordPlaying(Ljava/lang/String;Z)V", at = @At("HEAD"))
  private void record$actionBar(String text, boolean rainbow, CallbackInfo ci) {
    RecordHooks.actionBar(text, rainbow);
  }

  @Inject(method = "renderGameOverlay", at = @At("HEAD"))
  private void record$hud(CallbackInfo ci) {
    RecordHooks.hud();
  }
}
