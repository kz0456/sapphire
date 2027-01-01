package yt.ren.astatine.mixin.model;

import net.minecraft.client.render.model.ModelPart;
import org.lwjgl.opengl.GL11;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import yt.ren.astatine.render.GL;

@Mixin(ModelPart.class)
public abstract class ModelPartMixin {
	@Shadow
	private boolean compiled;

	@Shadow
	private int glList;

	/**
	 * Draws a turned part with one matrix instead of a move and up to three rotations.
	 *
	 * <p>It is drawn here, and render then takes its own early return.
	 */
	@Redirect(method = "render", at = @At(value = "FIELD", target = "Lnet/minecraft/client/render/model/ModelPart;visible:Z"))
	private boolean astatine$needsVanillaRender(ModelPart part, float scale) {
		if (!part.visible || !this.compiled) return part.visible;
		if (part.rotationX == 0.0F && part.rotationY == 0.0F && part.rotationZ == 0.0F) return true;
		boolean moved = part.translateX != 0.0F || part.translateY != 0.0F || part.translateZ != 0.0F;
		if (moved) GL11.glTranslatef(part.translateX, part.translateY, part.translateZ);
		GL11.glPushMatrix();
		GL.partTransform(part.x * scale, part.y * scale, part.z * scale, part.rotationZ, part.rotationY, part.rotationX);
		GL11.glCallList(this.glList);
		if (part.children != null) for (int i = 0; i < part.children.size(); i++) ((ModelPart) part.children.get(i)).render(scale);
		GL11.glPopMatrix();
		if (moved) GL11.glTranslatef(-part.translateX, -part.translateY, -part.translateZ);
		return false;
	}
}
