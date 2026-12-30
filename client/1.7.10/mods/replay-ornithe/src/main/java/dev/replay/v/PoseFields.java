package dev.replay.v;

import dev.replay.format.StateData.EntityPose;
import dev.replay.mixin.play.ArrowAccessor;
import dev.replay.mixin.play.LivingAccessor;
import dev.replay.mixin.play.OtherPlayerAccessor;
import net.minecraft.client.entity.EntityOtherPlayerMP;
import net.minecraft.entity.EntityAgeable;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.projectile.EntityArrow;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.util.Vec3;

/**
 * The state of an entity that no packet tells.
 *
 * <p>The recorder reads it into a keyframe, and playback writes it back.
 */
public final class PoseFields {
  private PoseFields() {}

  public static void read(Entity e, EntityPose s) {
    s.id = e.getEntityId();
    s.flags = e.onGround ? EntityPose.ON_GROUND : 0;
    s.age = e.ticksExisted;
    s.x = e.posX;
    s.y = e.posY;
    s.z = e.posZ;
    s.prevX = e.prevPosX;
    s.prevY = e.prevPosY;
    s.prevZ = e.prevPosZ;
    s.yaw = e.rotationYaw;
    s.pitch = e.rotationPitch;
    s.prevYaw = e.prevRotationYaw;
    s.prevPitch = e.prevRotationPitch;
    s.motionX = e.motionX;
    s.motionY = e.motionY;
    s.motionZ = e.motionZ;
    if (e instanceof EntityArrow && ((ArrowAccessor) e).play$inGround()) s.flags |= EntityPose.STUCK;
    if (!(e instanceof EntityLivingBase)) return;
    EntityLivingBase l = (EntityLivingBase) e;
    s.flags |= EntityPose.LIVING | (l.isSwingInProgress ? EntityPose.SWINGING : 0);
    if (e instanceof EntityOtherPlayerMP) {
      OtherPlayerAccessor o = (OtherPlayerAccessor) e;
      s.toX = o.play$toX();
      s.toY = o.play$toY();
      s.toZ = o.play$toZ();
      s.toYaw = (float) o.play$toYaw();
      s.toPitch = (float) o.play$toPitch();
      s.glide = o.play$steps();
    } else {
      LivingAccessor o = (LivingAccessor) e;
      s.toX = o.play$newPosX();
      s.toY = o.play$newPosY();
      s.toZ = o.play$newPosZ();
      s.toYaw = (float) o.play$newRotationYaw();
      s.toPitch = (float) o.play$newRotationPitch();
      s.glide = o.play$newPosRotationIncrements();
    }
    s.limbSwing = l.limbSwing;
    s.limbAmount = l.limbSwingAmount;
    s.prevLimbAmount = l.prevLimbSwingAmount;
    s.body = l.renderYawOffset;
    s.prevBody = l.prevRenderYawOffset;
    s.head = l.rotationYawHead;
    s.prevHead = l.prevRotationYawHead;
    s.swing = l.swingProgress;
    s.prevSwing = l.prevSwingProgress;
    s.swingTicks = l.swingProgressInt;
    s.hurtTime = l.hurtTime;
    s.maxHurtTime = l.maxHurtTime;
    s.hurtYaw = l.attackedAtYaw;
    s.deathTime = l.deathTime;
  }

  static void write(Entity e, EntityPose s) {
    e.ticksExisted = s.age;
    // a baby shrinks in its first tick, which would move it
    if (e instanceof EntityAgeable) ((EntityAgeable) e).setScaleForAge(((EntityAgeable) e).isChild());
    e.setPosition(s.x, s.y, s.z);
    e.prevPosX = e.lastTickPosX = s.prevX;
    e.prevPosY = e.lastTickPosY = s.prevY;
    e.prevPosZ = e.lastTickPosZ = s.prevZ;
    e.rotationYaw = s.yaw;
    e.rotationPitch = s.pitch;
    e.prevRotationYaw = s.prevYaw;
    e.prevRotationPitch = s.prevPitch;
    e.motionX = s.motionX;
    e.motionY = s.motionY;
    e.motionZ = s.motionZ;
    e.onGround = (s.flags & EntityPose.ON_GROUND) != 0;
    if (e instanceof EntityArrow && (s.flags & EntityPose.STUCK) != 0) stick((EntityArrow) e);
    if (!(e instanceof EntityLivingBase) || (s.flags & EntityPose.LIVING) == 0) return;
    EntityLivingBase l = (EntityLivingBase) e;
    if (e instanceof EntityOtherPlayerMP) {
      OtherPlayerAccessor o = (OtherPlayerAccessor) e;
      o.play$toX(s.toX);
      o.play$toY(s.toY);
      o.play$toZ(s.toZ);
      o.play$toYaw(s.toYaw);
      o.play$toPitch(s.toPitch);
      o.play$steps(s.glide);
    } else {
      LivingAccessor o = (LivingAccessor) e;
      o.play$newPosX(s.toX);
      o.play$newPosY(s.toY);
      o.play$newPosZ(s.toZ);
      o.play$newRotationYaw(s.toYaw);
      o.play$newRotationPitch(s.toPitch);
      o.play$newPosRotationIncrements(s.glide);
    }
    l.isSwingInProgress = (s.flags & EntityPose.SWINGING) != 0;
    l.limbSwing = s.limbSwing;
    l.limbSwingAmount = s.limbAmount;
    l.prevLimbSwingAmount = s.prevLimbAmount;
    l.renderYawOffset = s.body;
    l.prevRenderYawOffset = s.prevBody;
    l.rotationYawHead = s.head;
    l.prevRotationYawHead = s.prevHead;
    l.swingProgress = s.swing;
    l.prevSwingProgress = s.prevSwing;
    l.swingProgressInt = s.swingTicks;
    hurt(l, s);
  }

  /**
   * Puts an arrow back into the block in front of its tip.
   *
   * <p>Without one it would start to fall again.
   */
  private static void stick(EntityArrow arrow) {
    double yaw = Math.toRadians(arrow.rotationYaw), pitch = Math.toRadians(arrow.rotationPitch), reach = 0.6;
    double x = Math.sin(yaw) * Math.cos(pitch) * reach, y = Math.sin(pitch) * reach, z = Math.cos(yaw) * Math.cos(pitch) * reach;
    MovingObjectPosition hit = arrow.worldObj.rayTraceBlocks(Vec3.createVectorHelper(arrow.posX, arrow.posY, arrow.posZ),
        Vec3.createVectorHelper(arrow.posX + x, arrow.posY + y, arrow.posZ + z));
    if (hit == null) return;
    ArrowAccessor a = (ArrowAccessor) arrow;
    a.play$blockX(hit.blockX);
    a.play$blockY(hit.blockY);
    a.play$blockZ(hit.blockZ);
    a.play$block(arrow.worldObj.getBlock(hit.blockX, hit.blockY, hit.blockZ));
    a.play$blockData(arrow.worldObj.getBlockMetadata(hit.blockX, hit.blockY, hit.blockZ));
    a.play$inGround(true);
  }

  /**
   * Writes what the local player's snapshot does not cover.
   */
  static void own(EntityLivingBase l, EntityPose s) {
    l.ticksExisted = s.age;
    l.prevPosX = l.lastTickPosX = s.prevX;
    l.prevPosY = l.lastTickPosY = s.prevY;
    l.prevPosZ = l.lastTickPosZ = s.prevZ;
    l.prevLimbSwingAmount = s.prevLimbAmount;
    l.prevRenderYawOffset = s.prevBody;
    l.prevSwingProgress = s.prevSwing;
    hurt(l, s);
  }

  private static void hurt(EntityLivingBase l, EntityPose s) {
    l.hurtTime = s.hurtTime;
    l.maxHurtTime = s.maxHurtTime;
    l.attackedAtYaw = s.hurtYaw;
    l.deathTime = s.deathTime;
  }
}
