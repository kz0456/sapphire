package dev.sui.mixin;

import dev.sui.Sui;
import dev.sui.gui.SapphireCosmetics;
import dev.sui.hud.InventoryModel;
import dev.sui.render.GuiBlur;
import dev.sui.social.RemoteCapes;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.inventory.GuiChest;
import net.minecraft.client.gui.inventory.GuiInventory;
import net.minecraft.inventory.ContainerChest;
import net.minecraft.util.ResourceLocation;
import org.lwjgl.opengl.GL11;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Loads the resources of common containers before the first inventory key or chest packet.
 */
@Mixin(Minecraft.class)
public abstract class ContainerResourcesMixin {
  @Inject(method = "startGame", at = @At("RETURN"))
  private void sui$prepareContainers(CallbackInfo ci) {
    Minecraft mc = (Minecraft) (Object) this;
    int texture = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
    try {
      // resolve the transformed classes without creating a screen or a dummy inventory
      for (Class<?> type : new Class<?>[] {
          GuiInventory.class, GuiChest.class, ContainerChest.class, InventoryModel.class, RemoteCapes.class}) {
        Class.forName(type.getName(), true, type.getClassLoader());
      }
      // drawing the player's model for the first time also reads the selected cape from disk
      SapphireCosmetics.load();
      // vanilla's texture manager owns both images, including any reload of the resource packs
      mc.getTextureManager().bindTexture(new ResourceLocation("textures/gui/container/inventory.png"));
      mc.getTextureManager().bindTexture(new ResourceLocation("textures/gui/container/generic_54.png"));
      GuiBlur.prepare(mc);
    } catch (Exception | LinkageError error) {
      Sui.reportOnce("container resources", error);
    } finally {
      GuiBlur.restoreBinding(mc, texture);
    }
  }
}
