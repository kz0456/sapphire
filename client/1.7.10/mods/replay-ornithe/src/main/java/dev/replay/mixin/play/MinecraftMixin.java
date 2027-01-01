package dev.replay.mixin.play;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.replay.play.PlayHooks;
import dev.replay.v.ReplayScreens;
import dev.sapphire.replay.ReplayState;
import java.util.Queue;
import net.minecraft.client.Minecraft;
import net.minecraft.client.audio.MusicTicker;
import net.minecraft.client.audio.SoundHandler;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.renderer.EntityRenderer;
import net.minecraft.client.shader.Framebuffer;
import net.minecraft.entity.player.EntityPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Lets the session of an open replay decide when the game ticks and what it draws.
 */
@Mixin(value = Minecraft.class, priority = 2000)
public abstract class MinecraftMixin {
  @Shadow private Framebuffer framebufferMc;

  @WrapOperation(method = "runGameLoop", at = @At(value = "INVOKE", target = "Lorg/lwjgl/opengl/GL11;glClear(I)V", remap = false))
  private void play$betweenFrames(int mask, Operation<Void> original) {
    if (ReplayState.active) {
      // clicks and keys come before the clear like in vanilla, as a screen they close keeps its last picture
      PlayHooks.frame();
      framebufferMc.unbindFramebuffer();
    }
    original.call(mask);
  }

  @WrapOperation(method = "runGameLoop", at = @At(value = "INVOKE",
      target = "Lnet/minecraft/client/renderer/EntityRenderer;updateCameraAndRender(F)V"))
  private void play$frame(EntityRenderer renderer, float partialTicks, Operation<Void> original) {
    if (!ReplayState.active) {
      original.call(renderer, partialTicks);
      return;
    }
    PlayHooks.uiPass = true;
    try {
      original.call(renderer, PlayHooks.uiPartial());
    } finally {
      PlayHooks.uiPass = false;
    }
  }

  @WrapOperation(method = "runGameLoop", at = @At(value = "INVOKE",
      target = "Lnet/minecraft/client/audio/SoundHandler;setListener(Lnet/minecraft/entity/player/EntityPlayer;F)V"))
  private void play$listener(SoundHandler sounds, EntityPlayer player, float partialTicks, Operation<Void> original) {
    if (!ReplayState.active || !PlayHooks.ownListener) original.call(sounds, player, partialTicks);
  }

  @WrapOperation(method = "runTick", at = @At(value = "INVOKE", remap = false, target = "Lorg/lwjgl/input/Mouse;next()Z"))
  private boolean play$mouse(Operation<Boolean> original) {
    return !ReplayState.scene && original.call();
  }

  @WrapOperation(method = "runTick", at = @At(value = "INVOKE", remap = false, target = "Lorg/lwjgl/input/Keyboard;next()Z"))
  private boolean play$keyboard(Operation<Boolean> original) {
    return !ReplayState.scene && original.call();
  }

  @WrapOperation(method = "runTick", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/GuiScreen;handleInput()V"))
  private void play$screenInput(GuiScreen screen, Operation<Void> original) {
    if (!ReplayState.scene) original.call(screen);
  }

  /**
   * Skips the work scheduled for the client thread during a replay tick.
   *
   * <p>PlayHooks runs it instead.
   */
  @WrapOperation(method = "runTick", at = @At(value = "INVOKE", remap = false, target = "Ljava/util/Queue;isEmpty()Z"))
  private boolean play$scheduled(Queue<?> tasks, Operation<Boolean> original) {
    return ReplayState.scene || original.call(tasks);
  }

  @WrapOperation(method = "runTick", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/audio/MusicTicker;update()V"))
  private void play$music(MusicTicker music, Operation<Void> original) {
    if (!ReplayState.scene) original.call(music);
  }

  @WrapMethod(method = {"clickMouse", "rightClickMouse", "middleClickMouse"})
  private void play$click(Operation<Void> original) {
    if (!ReplayState.scene) original.call();
  }

  @WrapMethod(method = "sendClickBlockToController")
  private void play$dig(boolean leftClick, Operation<Void> original) {
    if (!ReplayState.scene) original.call(leftClick);
  }

  @WrapMethod(method = {"setIngameFocus", "setIngameNotInFocus"})
  private void play$focus(Operation<Void> original) {
    if (!ReplayState.scene) original.call();
  }

  /**
   * Stops the pause menu from opening when the window loses focus.
   */
  @WrapMethod(method = "displayInGameMenu")
  private void play$menu(Operation<Void> original) {
    if (!ReplayState.active) original.call();
  }

  @WrapMethod(method = "displayGuiScreen")
  private void play$screen(GuiScreen screen, Operation<Void> original) {
    if (ReplayState.scene) ReplayScreens.show(screen);
    else original.call(screen);
  }

  @WrapMethod(method = "getSystemTime")
  private static long play$time(Operation<Long> original) {
    return ReplayState.scene ? PlayHooks.systemTime() : original.call();
  }

  /**
   * Skips a garbage collection that can take up to 200 ms.
   */
  @WrapOperation(method = "loadWorld(Lnet/minecraft/client/multiplayer/WorldClient;Ljava/lang/String;)V",
      at = @At(value = "INVOKE", remap = false, target = "Ljava/lang/System;gc()V"), require = 0)
  private void play$collect(Operation<Void> original) {
    if (!ReplayState.active) original.call();
  }
}
