package dev.hcfopt.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.hcfopt.FrameWait;
import dev.hcfopt.HcfOptHooks;
import java.util.Queue;
import java.util.concurrent.FutureTask;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.WorldClient;
import net.minecraft.util.Util;
import org.apache.logging.log4j.Logger;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Minecraft.class)
abstract class MinecraftMixin {

    @Inject(method = "runTick", at = @At("HEAD"), require = 0)
    private void hcfopt$tickStart(CallbackInfo ci) {
        HcfOptHooks.onTickStart();
    }

    @Inject(method = "runGameLoop", at = @At("HEAD"), require = 0)
    private void hcfopt$frameStart(CallbackInfo ci) {
        HcfOptHooks.onFrameStart();
    }

    /**
     * Invoked for each packet task the client runs between frames, which can move or add entities (see
     * {@link HcfOptHooks#prepareItemAdmission}).
     */
    @Inject(method = "runGameLoop", at = @At(value = "INVOKE", target = "Lnet/minecraft/util/Util;runTask(Ljava/util/concurrent/FutureTask;Lorg/apache/logging/log4j/Logger;)Ljava/lang/Object;"), require = 0)
    private void hcfopt$clientTask(CallbackInfo ci) {
        HcfOptHooks.onClientTask();
    }

    @Shadow @Final private Queue<FutureTask<?>> scheduledTasks;
    @Shadow @Final private static Logger logger;
    @Shadow public WorldClient theWorld;

    /**
     * Runs packets as they arrive during the frame rate cap's wait (see {@link FrameWait}).
     */
    @WrapOperation(method = "runGameLoop", at = @At(value = "INVOKE", target = "Lorg/lwjgl/opengl/Display;sync(I)V", remap = false), require = 0)
    private void hcfopt$frameWait(int fps, Operation<Void> original) {
        if (fps <= 0 || theWorld == null) {
            original.call(fps);
            return;
        }
        FrameWait.sync(fps, this::hcfopt$runTasks);
    }

    /**
     * Runs the waiting tasks, like the start of runGameLoop does.
     */
    private void hcfopt$runTasks() {
        synchronized (scheduledTasks) {
            while (!scheduledTasks.isEmpty()) {
                HcfOptHooks.onClientTask();
                Util.runTask(scheduledTasks.poll(), logger);
            }
        }
    }

    @Inject(method = "addScheduledTask(Ljava/util/concurrent/Callable;)Lcom/google/common/util/concurrent/ListenableFuture;", at = @At("RETURN"), require = 0)
    private void hcfopt$taskQueued(CallbackInfoReturnable<?> cir) {
        FrameWait.queued();
    }
}
