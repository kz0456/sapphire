package dev.replay.mixin.record;

import net.minecraft.client.gui.GuiPlayerTabOverlay;
import net.minecraft.util.IChatComponent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(GuiPlayerTabOverlay.class)
public interface TabOverlayReader {
  @Accessor("header")
  IChatComponent record$header();

  @Accessor("footer")
  IChatComponent record$footer();
}
