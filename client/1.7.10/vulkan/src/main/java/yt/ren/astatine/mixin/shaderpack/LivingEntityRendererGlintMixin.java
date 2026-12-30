package yt.ren.astatine.mixin.shaderpack;

import net.irisshaders.iris.shaderpack.loading.ProgramId;
import net.minecraft.client.render.entity.LivingEntityRenderer;
import org.lwjgl.opengl.GL11;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import yt.ren.astatine.render.FinalPicture;
import yt.ren.astatine.shaderpack.Shaderpacks;







@Mixin(LivingEntityRenderer.class)
public abstract class LivingEntityRendererGlintMixin {
	private static final String RENDER = "render(Lnet/minecraft/entity/living/LivingEntity;DDDFF)V";

	@Inject(
		method = RENDER,
		at = @At(value = "FIELD", opcode = Opcodes.GETSTATIC,
			target = "Lnet/minecraft/client/render/entity/LivingEntityRenderer;ENCHANTMENT_GLINT_LOCATION:Lnet/minecraft/client/resource/Identifier;")
	)
	private void astatine$beginGlint(CallbackInfo callback) {
		Shaderpacks.beginGlint();
	}

	// keep the depth function primitive on every armor and hurt pass
	@Redirect(method = RENDER, at = @At(value = "INVOKE", target = "Lorg/lwjgl/opengl/GL11;glDepthFunc(I)V"))
	private void astatine$endGlint(int func) {
		GL11.glDepthFunc(func);
		// the flash of a hurt entity has no texture, unlike the glint
		if (func == GL11.GL_EQUAL && !GL11.glIsEnabled(GL11.GL_TEXTURE_2D)) FinalPicture.hurtFlash(true);
		if (func == GL11.GL_LEQUAL) {
			FinalPicture.hurtFlash(false);
			Shaderpacks.endSpecial(ProgramId.ArmorGlint);
		}
	}

	@Inject(
		method = RENDER,
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/render/entity/LivingEntityRenderer;bindTexture(Lnet/minecraft/entity/living/LivingEntity;IF)I")
	)
	private void astatine$endBeforePiece(CallbackInfo callback) {
		Shaderpacks.endSpecial(ProgramId.ArmorGlint);
	}

	@Inject(method = RENDER, at = @At("RETURN"))
	private void astatine$endEntity(CallbackInfo callback) {
		Shaderpacks.endSpecial(ProgramId.ArmorGlint);
	}
}
