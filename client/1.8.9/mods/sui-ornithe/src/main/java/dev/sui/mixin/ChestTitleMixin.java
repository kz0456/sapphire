package dev.sui.mixin;

import dev.sui.input.ChestTitle;
import net.minecraft.inventory.InventoryBasic;
import net.minecraft.util.ChatComponentTranslation;
import net.minecraft.util.IChatComponent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(InventoryBasic.class)
public abstract class ChestTitleMixin implements ChestTitle {
  @Unique private boolean sui$storage;

  // 1.8.9 flattens every network title to a custom string, even for a vanilla chest
  @Inject(method = "<init>(Lnet/minecraft/util/IChatComponent;I)V", at = @At("RETURN"))
  private void sui$checkTitle(IChatComponent title, int size, CallbackInfo ci) {
    if (!(title instanceof ChatComponentTranslation) || !title.getSiblings().isEmpty()) return;
    String key = ((ChatComponentTranslation) title).getKey();
    sui$storage = (size == 27 && ("container.chest".equals(key) || "container.enderchest".equals(key)))
        || (size == 54 && "container.chestDouble".equals(key));
  }

  @Override public boolean sui$storageTitle() { return sui$storage; }
}
