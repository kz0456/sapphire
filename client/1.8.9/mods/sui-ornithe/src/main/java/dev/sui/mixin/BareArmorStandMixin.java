package dev.sui.mixin;

import dev.sui.render.BareStands;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.Render;
import net.minecraft.client.renderer.entity.RenderManager;
import net.minecraft.client.renderer.entity.RendererLivingEntity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.item.EntityArmorStand;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Skips the living entity render of hologram lines, which are invisible armor stands that carry nothing (see
 * {@link BareStands}).
 *
 * <p>Only their name is drawn, which looks the same.
 *
 * <p>Priority 900 runs this before other mods' hooks on the same method.
 */
@Mixin(value = RendererLivingEntity.class, priority = 900)
public abstract class BareArmorStandMixin extends Render<EntityLivingBase> {
  protected BareArmorStandMixin(RenderManager manager) {
    super(manager);
  }

  @Shadow protected boolean renderOutlines;

  @Shadow public abstract void renderName(EntityLivingBase entity, double x, double y, double z);

  @Inject(method = "doRender(Lnet/minecraft/entity/EntityLivingBase;DDDFF)V", at = @At("HEAD"), cancellable = true, require = 0)
  private void sui$bareStand(EntityLivingBase entity, double x, double y, double z, float yaw, float partialTicks, CallbackInfo ci) {
    if (!BareStands.enabled || !(entity instanceof EntityArmorStand)) return;
    EntityArmorStand stand = (EntityArmorStand) entity;
    Minecraft mc = Minecraft.getMinecraft();
    if (mc.thePlayer == null) return;
    if (!BareStands.nameOnly(stand.isInvisible(), stand.isInvisibleToPlayer(mc.thePlayer), stand.getInventory())) return;
    // the game draws names after the body, and not at all in the outline pass
    if (!this.renderOutlines) renderName(entity, x, y, z);
    ci.cancel();
  }
}
