package dev.hcfopt.mixin;

import dev.hcfopt.PlayerLabel;
import net.minecraft.client.entity.EntityOtherPlayerMP;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

/**
 * Keeps the label's text component with its player, so that it leaves with the entity.
 */
@Mixin(EntityOtherPlayerMP.class)
abstract class RemotePlayerLabelMixin implements PlayerLabel.Owner {
    @Unique private PlayerLabel hcfopt$label;

    @Override
    public PlayerLabel hcfopt$playerLabel() {
        if (hcfopt$label == null) hcfopt$label = new PlayerLabel();
        return hcfopt$label;
    }
}
