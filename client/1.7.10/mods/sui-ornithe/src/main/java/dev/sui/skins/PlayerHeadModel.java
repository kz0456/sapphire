package dev.sui.skins;

import net.minecraft.client.model.ModelRenderer;
import net.minecraft.client.model.ModelSkeletonHead;
import net.minecraft.entity.Entity;

/**
 * The model of a player head with a 64x64 skin.
 *
 * <p>The game's own assumes a 64x32 texture and would stretch the face over twice the rows. This one also adds the hat
 * layer.
 */
public class PlayerHeadModel extends ModelSkeletonHead {
  private final ModelRenderer hat;

  public PlayerHeadModel() {
    super(0, 0, 64, 64);
    hat = new ModelRenderer(this, 32, 0);
    hat.addBox(-4.0F, -8.0F, -4.0F, 8, 8, 8, 0.25F);
  }

  @Override
  public void render(Entity entity, float limbSwing, float limbSwingAmount, float age, float headYaw, float headPitch,
      float scale) {
    super.render(entity, limbSwing, limbSwingAmount, age, headYaw, headPitch, scale);
    hat.rotateAngleX = skeletonHead.rotateAngleX;
    hat.rotateAngleY = skeletonHead.rotateAngleY;
    hat.rotateAngleZ = skeletonHead.rotateAngleZ;
    hat.rotationPointX = skeletonHead.rotationPointX;
    hat.rotationPointY = skeletonHead.rotationPointY;
    hat.rotationPointZ = skeletonHead.rotationPointZ;
    hat.render(scale);
  }
}
