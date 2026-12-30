package dev.hcfopt.mixin;

import net.minecraft.client.renderer.entity.RendererLivingEntity;
import net.minecraft.util.EnumChatFormatting;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Compares names without a section sign directly when looking for "Dinnerbone" and "Grumm".
 *
 * <p>The game removes formatting codes with a regular expression for every living entity in every frame, although most
 * names have none.
 */
@Mixin(RendererLivingEntity.class)
abstract class CorpseNameMixin {
    @Redirect(method = "rotateCorpse", at = @At(value = "INVOKE", target = "Lnet/minecraft/util/EnumChatFormatting;getTextWithoutFormattingCodes(Ljava/lang/String;)Ljava/lang/String;"), require = 0)
    private String hcfopt$plainName(String name) {
        return hcfopt$hasCodes(name) ? EnumChatFormatting.getTextWithoutFormattingCodes(name) : name;
    }

    @Unique
    private static boolean hcfopt$hasCodes(String name) {
        return name != null && name.indexOf('?') >= 0;
    }
}
