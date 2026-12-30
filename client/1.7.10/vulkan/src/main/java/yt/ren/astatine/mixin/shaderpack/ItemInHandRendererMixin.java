package yt.ren.astatine.mixin.shaderpack;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.irisshaders.iris.shaderpack.loading.ProgramId;
import net.minecraft.client.render.ItemInHandRenderer;
import net.minecraft.entity.living.LivingEntity;
import net.minecraft.item.ItemStack;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import yt.ren.astatine.shaderpack.DrawIds;
import yt.ren.astatine.shaderpack.Shaderpacks;










@Mixin(ItemInHandRenderer.class)
public abstract class ItemInHandRendererMixin {
	@Inject(method = "renderInWaterEffect", at = @At("HEAD"), cancellable = true)
	private void astatine$skipUnderwaterOverlay(float tickDelta, CallbackInfo callback) {
		if (Shaderpacks.isActive() && !Shaderpacks.shouldRenderUnderwaterOverlay()) {
			callback.cancel();
		}
	}

	@Inject(method = "render(Lnet/minecraft/entity/living/LivingEntity;Lnet/minecraft/item/ItemStack;I)V", at = @At("HEAD"))
	private void astatine$beginItem(LivingEntity entity, ItemStack stack, int pass, CallbackInfo callback) {
		if (Shaderpacks.isWorldActive()) {
			DrawIds.setItem(DrawIds.itemId(stack));
		}
	}

	@Inject(
		method = "render(Lnet/minecraft/entity/living/LivingEntity;Lnet/minecraft/item/ItemStack;I)V",
		at = @At(value = "FIELD", opcode = Opcodes.GETSTATIC,
			target = "Lnet/minecraft/client/render/ItemInHandRenderer;ENCHANTMENT_GLINT_LOCATION:Lnet/minecraft/client/resource/Identifier;")
	)
	private void astatine$beginGlint(LivingEntity entity, ItemStack stack, int pass, CallbackInfo callback) {
		Shaderpacks.beginGlint();
	}

	@WrapOperation(
		method = "render(Lnet/minecraft/entity/living/LivingEntity;Lnet/minecraft/item/ItemStack;I)V",
		at = @At(value = "INVOKE", target = "Lorg/lwjgl/opengl/GL11;glDepthFunc(I)V")
	)
	private void astatine$endGlint(int func, Operation<Void> original) {
		original.call(func);

		if (func == 515) {
			// GL_LEQUAL: the end of the glint block
			Shaderpacks.endSpecial(ProgramId.ArmorGlint);
		}
	}

	@Inject(method = "render(Lnet/minecraft/entity/living/LivingEntity;Lnet/minecraft/item/ItemStack;I)V", at = @At("RETURN"))
	private void astatine$endItem(LivingEntity entity, ItemStack stack, int pass, CallbackInfo callback) {
		Shaderpacks.endSpecial(ProgramId.ArmorGlint);

		if (Shaderpacks.isWorldActive()) {
			DrawIds.setItem(-1);
		}
	}
}
