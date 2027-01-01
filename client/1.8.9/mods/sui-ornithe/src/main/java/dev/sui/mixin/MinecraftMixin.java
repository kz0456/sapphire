package dev.sui.mixin;

import dev.sapphire.replay.ReplayState;
import dev.sui.Sui;
import dev.sui.config.Borderless;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(Minecraft.class)
public abstract class MinecraftMixin {
    @ModifyVariable(method = "displayGuiScreen", at = @At("HEAD"), argsOnly = true, ordinal = 0, require = 0)
    private GuiScreen sui$replaceMainMenu(GuiScreen screen) {
        try { GuiScreen replaced = dev.sui.gui.SapphirePauseMenu.swap(Sui.replaceScreen(screen)); dev.sui.render.GuiBlur.onScreen(replaced); return replaced; }
        catch (Throwable error) { Sui.reportOnce("main-menu hook", error); return screen; }
    }

    /**
     * Invoked for every left click in the world, as vanilla calls this once per button press.
     */
    @org.spongepowered.asm.mixin.injection.Inject(method="clickMouse", at=@At("HEAD"), require=0)
    private void sui$countClick(org.spongepowered.asm.mixin.injection.callback.CallbackInfo ci) { Sui.leftClick(); }


    /**
     * Sets the window's title and icon.
     */
    @org.spongepowered.asm.mixin.injection.Inject(method="createDisplay", at=@At("RETURN"), require=0)
    private void sui$title(org.spongepowered.asm.mixin.injection.callback.CallbackInfo ci) {
        org.lwjgl.opengl.Display.setTitle("Sapphire 1.8.9");
        dev.sui.sapphire.WindowIcon.apply();
        dev.sui.config.Borderless.apply(dev.sui.config.GlobalOptions.borderless);
    }

    /**
     * Applies the Resolution setting once per frame.
     */
    @org.spongepowered.asm.mixin.injection.Inject(method="runGameLoop", at=@At("HEAD"), require=0)
    private void sui$resolution(org.spongepowered.asm.mixin.injection.callback.CallbackInfo ci) {
        // also from here, so that borderless is applied in the main menu too, as the HUD tick only runs in a world
        if (dev.sui.config.GlobalOptions.borderless) dev.sui.config.Borderless.tick();
        dev.sui.config.Resolution.frame();
        dev.sui.feature.rawinput.RawInputModule.sync();
        if (ReplayState.active) Sui.duringReplay();
    }

    /**
     * Applies the entity culling answers worked out since the last tick, before this one moves anything.
     */
    @org.spongepowered.asm.mixin.injection.Inject(method="runTick", at=@At("HEAD"), require=0)
    private void sui$cullBeforeTick(org.spongepowered.asm.mixin.injection.callback.CallbackInfo ci) { dev.sui.render.EntityCull.beforeTick(); }

    @org.spongepowered.asm.mixin.injection.Inject(method="runTick", at=@At("RETURN"), require=0)
    private void sui$tick(org.spongepowered.asm.mixin.injection.callback.CallbackInfo ci) { Sui.tick(); }

    /**
     * Records one line per second of how the game is doing, in debug mode (-Dsapphire.debug=true).
     */
    @org.spongepowered.asm.mixin.injection.Inject(method="runGameLoop", at=@At("HEAD"), require=0)
    private void sui$debugFrame(org.spongepowered.asm.mixin.injection.callback.CallbackInfo ci) { dev.sui.report.DebugRecorder.frame(); }

    /**
     * Keeps Sapphire's opening on screen instead of the game's white picture.
     */
    @org.spongepowered.asm.mixin.injection.Inject(method="drawSplashScreen", at=@org.spongepowered.asm.mixin.injection.At("HEAD"), cancellable=true, require=0)
    private void sui$keepOpening(org.spongepowered.asm.mixin.injection.callback.CallbackInfo ci) {
        if (dev.sui.sapphire.Opening.shown()) ci.cancel();
    }
}
