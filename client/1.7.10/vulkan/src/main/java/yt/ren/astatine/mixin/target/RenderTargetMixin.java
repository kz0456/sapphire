package yt.ren.astatine.mixin.target;

import net.minecraft.client.render.pipeline.RenderTarget;
import net.minecraft.client.render.vertex.Tesselator;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import yt.ren.astatine.Native;
import yt.ren.astatine.compat.DeferredScreenshot;
import yt.ren.astatine.compat.GLCompat;
import yt.ren.astatine.render.FinalPicture;

/**
 * Copies the game's picture to the window with {@link Native#framebufferBlit} rather than with vanilla's textured quad.
 *
 * <p>Applies when the picture's size is its view size and its framebuffer is known. The copy happens at the
 * {@code bindRead()} call, and the quad is skipped. Otherwise vanilla's quad runs.
 */
@Mixin(RenderTarget.class)
public abstract class RenderTargetMixin {
	@Shadow public int width;
	@Shadow public int height;
	@Shadow public int viewWidth;
	@Shadow public int viewHeight;
	@Shadow public int frameBufferId;


	@Unique private boolean astatine$blitted;
	@Unique private boolean astatine$shaded;
	@Unique private int astatine$drawWidth;
	@Unique private int astatine$drawHeight;

	@Inject(method = "draw(II)V", at = @At("HEAD"))
	private void astatine$beginDraw(int width, int height, CallbackInfo callback) {
		this.astatine$blitted = false;
		this.astatine$drawWidth = width;
		this.astatine$drawHeight = height;
		if (this.viewWidth == this.width && this.viewHeight == this.height) DeferredScreenshot.frameDrawn((RenderTarget) (Object) this);
	}

	@Inject(method = "draw(II)V", at = @At("RETURN"))
	private void astatine$endDraw(int width, int height, CallbackInfo callback) {
		this.astatine$blitted = false;
	}

	@Redirect(method = "draw(II)V", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/render/pipeline/RenderTarget;bindRead()V"))
	private void astatine$bindRead(RenderTarget target) {
		long framebuffer = GLCompat.framebufferHandle(this.frameBufferId);
		boolean whole = framebuffer != 0L && this.viewWidth == this.width && this.viewHeight == this.height;
		// the plain copy cannot change colors, so such a frame goes to the screen through the shader
		this.astatine$shaded = whole && FinalPicture.needed(framebuffer,
			net.minecraft.client.Minecraft.getInstance().getRenderTarget() == (Object) this);
		if (whole && !this.astatine$shaded
			&& Native.framebufferBlit(framebuffer, this.astatine$drawWidth, this.astatine$drawHeight)) {
			this.astatine$blitted = true;
			return;
		}
		target.bindRead();
	}

	@Redirect(method = "draw(II)V", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/render/pipeline/RenderTarget;unbindRead()V"))
	private void astatine$unbindRead(RenderTarget target) {
		if (!this.astatine$blitted) target.unbindRead();
	}

	@Redirect(method = "draw(II)V", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/render/vertex/Tesselator;begin()V"))
	private void astatine$begin(Tesselator tesselator) {
		if (!this.astatine$blitted) tesselator.begin();
	}

	@Redirect(method = "draw(II)V", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/render/vertex/Tesselator;color(I)V"))
	private void astatine$color(Tesselator tesselator, int color) {
		if (!this.astatine$blitted) tesselator.color(color);
	}

	@Redirect(method = "draw(II)V", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/render/vertex/Tesselator;vertex(DDDDD)V"))
	private void astatine$vertex(Tesselator tesselator, double x, double y, double z, double u, double v) {
		if (!this.astatine$blitted) tesselator.vertex(x, y, z, u, v);
	}

	@Redirect(method = "draw(II)V", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/render/vertex/Tesselator;end()I"))
	private int astatine$end(Tesselator tesselator) {
		if (this.astatine$blitted) return 0;
		if (!this.astatine$shaded) return tesselator.end();
		FinalPicture.begin();
		int drawn = tesselator.end();
		FinalPicture.end();
		return drawn;
	}
}
