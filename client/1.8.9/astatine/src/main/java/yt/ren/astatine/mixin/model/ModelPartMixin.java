package yt.ren.astatine.mixin.model;

import net.minecraft.client.render.model.ModelPart;
import net.minecraft.client.render.platform.GlStateManager;
import org.lwjgl.opengl.GL11;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import yt.ren.astatine.extension.MeshHolder;
import yt.ren.astatine.render.GL;
import yt.ren.astatine.render.geometry.ModelBaker;
import yt.ren.astatine.shaderpack.WorldDraws;

@Mixin(ModelPart.class)
public abstract class ModelPartMixin implements MeshHolder {
	@Shadow
	private boolean compiled;

	@Unique
	private long astatine$mesh;

	@Override
	public long astatine$mesh() {
		return this.astatine$mesh;
	}

	@Override
	public void astatine$mesh(long mesh) {
		this.astatine$mesh = mesh;
	}


	/**
	 * @reason Bakes the model into a mesh.
	 */
	@Overwrite
	private void compile(float scale) {
		this.astatine$mesh = ModelBaker.bake((ModelPart) (Object) this, scale);
		this.compiled = true;
	}

	@Unique
	private static final boolean astatine$FAST = !"off".equalsIgnoreCase(System.getenv("ASTATINE_FAST_PARTS"));

	/**
	 * Draws a compiled part and then reuses render's next early return, which avoids allocating a callback for every
	 * limb and armor layer.
	 *
	 * <p>The check for invisible parts has already passed.
	 */
	@Redirect(method = "render", at = @At(value = "FIELD", target = "Lnet/minecraft/client/render/model/ModelPart;visible:Z"))
	private boolean astatine$needsVanillaRender(ModelPart part, float scale) {
		if (!astatine$FAST || !part.visible || !this.compiled) return part.visible;
		if (part.rotationX == 0.0F && part.rotationY == 0.0F && part.rotationZ == 0.0F) return true;
		boolean moved = part.translateX != 0.0F || part.translateY != 0.0F || part.translateZ != 0.0F;
		if (moved) GlStateManager.translatef(part.translateX, part.translateY, part.translateZ);
		GlStateManager.pushMatrix();
		GL.partTransform(part.x * scale, part.y * scale, part.z * scale, part.rotationZ, part.rotationY, part.rotationX);
		if (this.astatine$mesh != 0L) WorldDraws.drawMesh(this.astatine$mesh, GL11.GL_QUADS);
		if (part.children != null) for (int i = 0; i < part.children.size(); i++) part.children.get(i).render(scale);
		GlStateManager.popMatrix();
		if (moved) GlStateManager.translatef(-part.translateX, -part.translateY, -part.translateZ);
		return false;
	}

	@Redirect(method = {"render", "renderForceTransform"}, at = @At(value = "INVOKE", target = "Lnet/minecraft/client/render/platform/GlStateManager;callList(I)V"))
	private void astatine$draw(int list) {
		if (this.astatine$mesh != 0L) {
			WorldDraws.drawMesh(this.astatine$mesh, GL11.GL_QUADS);
		}
	}
}
