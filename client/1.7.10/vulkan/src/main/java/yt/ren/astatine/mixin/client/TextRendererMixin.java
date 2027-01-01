package yt.ren.astatine.mixin.client;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import net.minecraft.client.render.TextRenderer;
import net.minecraft.client.render.texture.TextureManager;
import net.minecraft.client.resource.Identifier;
import org.lwjgl.opengl.GL11;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import yt.ren.astatine.compat.GLCompat;
import yt.ren.astatine.memory.Memory;

/**
 * Batches consecutive glyphs into one draw, as 1.7.10 draws every one with its own glBegin and glEnd.
 *
 * <p>The batch is flushed whenever the color, the texture or an untextured rectangle (underline, strikethrough) forces a
 * break.
 */
@Mixin(TextRenderer.class)
public abstract class TextRendererMixin {
	@Unique
	private static final int STRIDE = 20;

	@Unique
	private static final int CAPACITY = 4 * 256;

	/**
	 * The place of each corner, as a letter is drawn from left to right and a quad goes around.
	 */
	@Unique
	private static final int[] CORNERS = {0, STRIDE, 3 * STRIDE, 2 * STRIDE};

	@Unique
	private ByteBuffer astatine$batch;

	@Unique
	private long astatine$address;

	@Unique
	private int astatine$vertices;

	@Unique
	private int astatine$corner;

	@Unique
	private Identifier astatine$texture;

	@Unique
	private TextureManager astatine$textures;

	@Unique
	private void astatine$flush() {
		if (this.astatine$vertices > 0) {
			// bind the batch's own page again, as another mod may have bound a texture since
			if (this.astatine$texture != null && this.astatine$textures != null) {
				this.astatine$textures.bind(this.astatine$texture);
			}
			GLCompat.drawPositionTex(this.astatine$batch, this.astatine$vertices);
			this.astatine$vertices = 0;
		}
	}

	@Redirect(method = {"drawBasicGlyph", "bindFontPageTexture"}, at = @At(value = "INVOKE", target = "Lnet/minecraft/client/render/texture/TextureManager;bind(Lnet/minecraft/client/resource/Identifier;)V"))
	private void astatine$bindFont(TextureManager textureManager, Identifier texture) {
		if (texture != this.astatine$texture) {
			this.astatine$flush();
			textureManager.bind(texture);
			this.astatine$texture = texture;
			this.astatine$textures = textureManager;
		}
	}

	@Redirect(method = {"drawBasicGlyph", "drawUnicodeGlyph"}, at = @At(value = "INVOKE", target = "Lorg/lwjgl/opengl/GL11;glBegin(I)V"))
	private void astatine$begin(int mode) {
		if (this.astatine$batch == null) {
			this.astatine$batch = ByteBuffer.allocateDirect(STRIDE * CAPACITY).order(ByteOrder.nativeOrder());
			this.astatine$address = Memory.INSTANCE.address(this.astatine$batch);
		}
		if (this.astatine$vertices == CAPACITY) this.astatine$flush();
		this.astatine$corner = 0;
	}

	@Redirect(method = {"drawBasicGlyph", "drawUnicodeGlyph"}, at = @At(value = "INVOKE", target = "Lorg/lwjgl/opengl/GL11;glTexCoord2f(FF)V"))
	private void astatine$texCoord(float u, float v) {
		long at = this.astatine$address + this.astatine$vertices * STRIDE + CORNERS[this.astatine$corner];
		Memory.INSTANCE.putFloat(at + 12, u);
		Memory.INSTANCE.putFloat(at + 16, v);
	}

	@Redirect(method = {"drawBasicGlyph", "drawUnicodeGlyph"}, at = @At(value = "INVOKE", target = "Lorg/lwjgl/opengl/GL11;glVertex3f(FFF)V"))
	private void astatine$vertex(float x, float y, float z) {
		long at = this.astatine$address + this.astatine$vertices * STRIDE + CORNERS[this.astatine$corner++];
		Memory.INSTANCE.putFloat(at, x);
		Memory.INSTANCE.putFloat(at + 4, y);
		Memory.INSTANCE.putFloat(at + 8, z);
	}

	@Redirect(method = {"drawBasicGlyph", "drawUnicodeGlyph"}, at = @At(value = "INVOKE", target = "Lorg/lwjgl/opengl/GL11;glEnd()V"))
	private void astatine$end() {
		this.astatine$vertices += 4;
	}

	@Redirect(method = "drawLayer(Ljava/lang/String;Z)V", at = @At(value = "INVOKE", target = "Lorg/lwjgl/opengl/GL11;glColor4f(FFFF)V"))
	private void astatine$color(float r, float g, float b, float a) {
		this.astatine$flush();
		GL11.glColor4f(r, g, b, a);
	}

	@Redirect(method = "drawLayer(Ljava/lang/String;Z)V", at = @At(value = "INVOKE", target = "Lorg/lwjgl/opengl/GL11;glDisable(I)V"))
	private void astatine$disable(int capability) {
		this.astatine$flush();
		GL11.glDisable(capability);
	}

	/**
	 * Finds a glyph's cell. The game searches the whole sheet for every letter, but ASCII is in its own place there.
	 */
	@Redirect(method = {"drawGlyph", "drawLayer(Ljava/lang/String;Z)V"}, at = @At(value = "INVOKE", target = "Ljava/lang/String;indexOf(I)I"))
	private int astatine$cell(String sheet, int letter) {
		return letter >= ' ' && letter < 127 && sheet.length() > 127 ? letter : sheet.indexOf(letter);
	}

	@Inject(method = "drawLayer(Ljava/lang/String;Z)V", at = @At("RETURN"))
	private void astatine$finish(String text, boolean shadow, CallbackInfo callback) {
		this.astatine$flush();
		this.astatine$texture = null;
	}
}
