package dev.sui.mixin;

import dev.sui.Sui;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.gui.GuiIngame;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GuiIngame.class)
public abstract class GuiIngameMixin {
    @Shadow public float prevVignetteBrightness;

    @Inject(method="renderGameOverlay", at=@At("HEAD"), require=0)
    private void sui$overlayBegin(float partialTicks, CallbackInfo ci) { dev.sui.Profiler.gpuBegin(dev.sui.Profiler.GpuPhase.HUD); Sui.guiBegin(); }

    @Inject(method = "renderGameOverlay", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/gui/GuiPlayerTabOverlay;renderPlayerlist(ILnet/minecraft/scoreboard/Scoreboard;Lnet/minecraft/scoreboard/ScoreObjective;)V",
        shift = At.Shift.AFTER))
    private void sui$tabBadges(float partialTicks, CallbackInfo ci) {
        dev.sui.feature.tablist.TabListModule.flushBadges();
    }

    // in bright light the vignette darkens nothing, but still costs the graphics card a whole screen
    // the red edge of the world border has a call of its own
    @Inject(method = "renderVignette", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/renderer/GlStateManager;color(FFFF)V", ordinal = 1), cancellable = true, require = 0)
    private void sui$brightVignette(CallbackInfo ci) {
        if (prevVignetteBrightness >= 1 / 512F) return;
        GlStateManager.depthMask(true);
        GlStateManager.enableDepth();
        GlStateManager.color(1, 1, 1, 1);
        GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
        ci.cancel();
    }

    // skipping the vignette can leave the held item's glint blend active for the hotbar
    @Inject(method = "renderTooltip", at = @At(value = "FIELD",
        target = "Lnet/minecraft/client/gui/GuiIngame;widgetsTexPath:Lnet/minecraft/util/ResourceLocation;"), require = 1)
    private void sui$hotbarBlend(CallbackInfo ci) {
        GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
    }

    @Inject(method="renderGameOverlay", at=@At("RETURN"), require=0)
    private void sui$overlay(float partialTicks, CallbackInfo ci) { Sui.guiEnd(); dev.sui.Profiler.gpuEnd(dev.sui.Profiler.GpuPhase.HUD); Sui.overlay(partialTicks); }

    @Inject(method="renderScoreboard", at=@At("HEAD"), cancellable=true, require=0)
    private void sui$scoreboard(net.minecraft.scoreboard.ScoreObjective objective, net.minecraft.client.gui.ScaledResolution resolution, CallbackInfo ci) {
        try { if (dev.sui.hud.module.ScoreboardModule.replacesVanilla()) ci.cancel(); }
        catch (Throwable error) { Sui.reportOnce("scoreboard hook", error); }
    }
}
