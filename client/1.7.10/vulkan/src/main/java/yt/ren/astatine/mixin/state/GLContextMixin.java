package yt.ren.astatine.mixin.state;

import org.lwjgl.opengl.ContextCapabilities;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import yt.ren.astatine.render.GLCapabilities;

/**
 * Answers the game's checks for OpenGL capabilities with the renderer's own.
 *
 * <p>The game asks in several places (GLX, OpenGlCapabilities, the title and stream screens, GameRenderer), and there is
 * no OpenGL context to ask.
 */
@Mixin(targets = "org.lwjgl.opengl.GLContext", remap = false)
public abstract class GLContextMixin {
	/**
	 * @reason There is no OpenGL context under the Vulkan renderer.
	 */
	@Overwrite
	public static ContextCapabilities getCapabilities() {
		return GLCapabilities.getCapabilities();
	}
}
