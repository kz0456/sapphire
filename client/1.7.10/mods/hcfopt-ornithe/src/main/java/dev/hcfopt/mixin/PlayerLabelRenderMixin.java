package dev.hcfopt.mixin;

import dev.hcfopt.PlayerLabel;
import net.minecraft.client.renderer.entity.RendererLivingEntity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.util.IChatComponent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(RendererLivingEntity.class)
abstract class PlayerLabelRenderMixin {
    // this call is after vanilla's visibility and distance checks and is only used for getFormattedText()
    @Redirect(method = "passSpecialRender(Lnet/minecraft/entity/EntityLivingBase;DDD)V", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/entity/EntityLivingBase;getFormattedCommandSenderName()Lnet/minecraft/util/IChatComponent;"),
            require = 0)
    private IChatComponent hcfopt$playerLabelText(EntityLivingBase entity) {
        return PlayerLabel.forRender(entity);
    }
}
