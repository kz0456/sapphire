package yt.ren.astatine.mixin.terrain;

import java.util.Collections;
import java.util.List;
import net.minecraft.block.entity.SignBlockEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screen.game.SignEditScreen;
import net.minecraft.client.render.TextRenderer;
import net.minecraft.client.render.block.entity.SignRenderer;
import net.minecraft.client.render.model.block.entity.SignModel;
import net.minecraft.text.Text;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import yt.ren.astatine.extension.LidBaked;
import yt.ren.astatine.extension.SignLines;


@Mixin(SignRenderer.class)
public abstract class SignRendererMixin {
	@Unique private boolean astatine$boardInChunk;
	/**
	 * The line being drawn.
	 */
	@Unique private String astatine$drawn;

	@Inject(method = "render(Lnet/minecraft/block/entity/SignBlockEntity;DDDFI)V", at = @At("HEAD"), cancellable = true)
	private void astatine$skipEmpty(SignBlockEntity sign, double x, double y, double z, float tickDelta, int destroyStage, CallbackInfo callback) {
		this.astatine$boardInChunk = destroyStage < 0 && ((LidBaked) sign).astatine$baked()
			&& !(Minecraft.getInstance().screen instanceof SignEditScreen);
		if (!((SignLines) sign).astatine$update() && this.astatine$boardInChunk) callback.cancel();
	}

	@Redirect(method = "render(Lnet/minecraft/block/entity/SignBlockEntity;DDDFI)V", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/render/TextRenderUtils;wrapText(Lnet/minecraft/text/Text;ILnet/minecraft/client/render/TextRenderer;ZZ)Ljava/util/List;"))
	private List<Text> astatine$line(Text line, int width, TextRenderer font, boolean keepSpaces, boolean colors, SignBlockEntity sign) {
		this.astatine$drawn = ((SignLines) sign).astatine$drawn(line);
		return Collections.singletonList(line);
	}

	@Redirect(method = "render(Lnet/minecraft/block/entity/SignBlockEntity;DDDFI)V", at = @At(value = "INVOKE", target = "Lnet/minecraft/text/Text;getFormattedString()Ljava/lang/String;"))
	private String astatine$formatted(Text line) {
		return this.astatine$drawn;
	}

	@Redirect(method = "render(Lnet/minecraft/block/entity/SignBlockEntity;DDDFI)V", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/render/model/block/entity/SignModel;render()V"))
	private void astatine$board(SignModel model) {
		if (!this.astatine$boardInChunk) model.render();
	}
}
