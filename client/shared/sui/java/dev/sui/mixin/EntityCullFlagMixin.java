package dev.sui.mixin;

import dev.sui.render.EntityCull;
import net.minecraft.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

@Mixin(Entity.class)
public abstract class EntityCullFlagMixin implements EntityCull.Flag {
  @Shadow public double posX;
  @Shadow public double posY;
  @Shadow public double posZ;
  @Unique private boolean sui$culledFlag;
  @Unique private double sui$checkedX, sui$checkedY, sui$checkedZ;

  @Override public boolean sui$culled() { return sui$culledFlag; }

  @Override public void sui$culled(boolean culled) {
    sui$culledFlag = culled;
    sui$checkedX = posX;
    sui$checkedY = posY;
    sui$checkedZ = posZ;
  }

  @Override public void sui$culledAt(boolean culled, double x, double y, double z) {
    sui$culledFlag = culled;
    sui$checkedX = x;
    sui$checkedY = y;
    sui$checkedZ = z;
  }

  @Override public boolean sui$movedSinceCheck(double limit) {
    return Math.abs(posX - sui$checkedX) > limit || Math.abs(posY - sui$checkedY) > limit || Math.abs(posZ - sui$checkedZ) > limit;
  }
}
