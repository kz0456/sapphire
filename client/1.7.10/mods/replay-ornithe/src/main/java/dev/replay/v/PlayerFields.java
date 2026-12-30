package dev.replay.v;

import dev.replay.adapter.PlayerSnapshot;
import dev.replay.mixin.play.EntityRendererAccessor;
import dev.replay.mixin.play.GuiIngameAccessor;
import dev.replay.mixin.play.ItemRendererAccessor;
import dev.replay.mixin.play.PlayerAccessor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.item.ItemStack;

/**
 * Copies a PlayerSnapshot from and to the fields of the game.
 */
public final class PlayerFields {
  /**
   * The number of blocks in a tick beyond which a move is a teleport, which is not interpolated.
   */
  private static final double JUMP = 5;

  private PlayerFields() {}

  /**
   * Reads the player after a tick.
   */
  public static void read(EntityPlayerSP p, PlayerSnapshot s) {
    Minecraft mc = Minecraft.getMinecraft();
    EntityRendererAccessor renderer = (EntityRendererAccessor) mc.entityRenderer;
    ItemRendererAccessor hand = (ItemRendererAccessor) mc.entityRenderer.itemRenderer;
    int flags = 0;
    if (p.onGround) flags |= PlayerSnapshot.ON_GROUND;
    if (p.isSneaking()) flags |= PlayerSnapshot.SNEAK;
    if (p.isSprinting()) flags |= PlayerSnapshot.SPRINT;
    if (p.capabilities.isFlying) flags |= PlayerSnapshot.FLY;
    if (p.isUsingItem()) flags |= PlayerSnapshot.USING_ITEM;
    if (p.isSwingInProgress) flags |= PlayerSnapshot.SWINGING;
    if (hand.play$itemToRender() != null) flags |= PlayerSnapshot.SHOWS_HELD_ITEM;
    if (mc.isGamePaused()) flags |= PlayerSnapshot.PAUSED;
    s.flags = flags;
    s.heldSlot = p.inventory.currentItem;
    s.itemUseLeft = p.isUsingItem() ? p.getItemInUseCount() : 0;
    s.swingTicks = p.swingProgressInt;
    s.hudTicks = ((GuiIngameAccessor) mc.ingameGUI).play$updateCounter();
    s.x = p.posX;
    // the eyes are lower while sneaking and on a step
    s.y = p.posY - p.yOffset;
    s.z = p.posZ;
    s.vx = (float) p.motionX;
    s.vy = (float) p.motionY;
    s.vz = (float) p.motionZ;
    s.capeX = p.f_22466577;
    s.capeY = p.f_60272612;
    s.capeZ = p.f_22361063;
    s.yaw = p.rotationYaw;
    s.pitch = p.rotationPitch;
    s.bodyYaw = p.renderYawOffset;
    s.armYaw = p.renderArmYaw;
    s.armPitch = p.renderArmPitch;
    s.bob = p.cameraYaw;
    s.tilt = p.cameraPitch;
    s.walked = p.distanceWalkedModified;
    s.limbSwing = p.limbSwing;
    s.limbAmount = p.limbSwingAmount;
    s.swing = p.swingProgress;
    s.portal = p.timeInPortal;
    s.equip = hand.play$equippedProgress();
    s.fog = renderer.play$fogColor1();
    s.torch = renderer.play$torchFlickerX();
    s.handFov = renderer.play$fovModifierHand();
    s.bossTint = renderer.play$bossColorModifier();
  }

  private static boolean has(PlayerSnapshot s, int flag) {
    return (s.flags & flag) != 0;
  }

  private static boolean jumped(PlayerSnapshot a, PlayerSnapshot b) {
    double x = a.x - b.x, y = a.y - b.y, z = a.z - b.z;
    return x * x + y * y + z * z > JUMP * JUMP;
  }

  /**
   * Prepares the player for the tick that ends with {@code cur}.
   *
   * <p>They are already at the position it brings them to.
   */
  static void before(EntityPlayerSP p, PlayerSnapshot cur) {
    if (!(p.movementInput instanceof StillInput)) p.movementInput = new StillInput();
    p.movementInput.sneak = has(cur, PlayerSnapshot.SNEAK);
    p.inventory.currentItem = slot(cur);
    p.capabilities.isFlying = has(cur, PlayerSnapshot.FLY);
    stand(p, cur);
    p.motionX = p.motionY = p.motionZ = 0;
    p.fallDistance = 0;
    p.onGround = has(cur, PlayerSnapshot.ON_GROUND);
    p.rotationYaw = p.rotationYawHead = cur.yaw;
    p.rotationPitch = cur.pitch;
    sprint(p, has(cur, PlayerSnapshot.SPRINT));
  }

  private static void stand(EntityPlayerSP p, PlayerSnapshot at) {
    p.yOffset2 = 0;
    p.setPosition(at.x, at.y + p.yOffset, at.z);
  }

  private static int slot(PlayerSnapshot s) {
    return Math.max(0, Math.min(8, s.heldSlot));
  }

  private static void sprint(EntityPlayerSP p, boolean on) {
    if (p.isSprinting() != on) p.setSprinting(on);
  }

  /**
   * Replaces what the game worked out in a tick with what was recorded, at both ends of the tick.
   */
  static void after(EntityPlayerSP p, PlayerSnapshot prev, PlayerSnapshot cur) {
    Minecraft mc = Minecraft.getMinecraft();
    PlayerSnapshot from = jumped(prev, cur) ? cur : prev;
    stand(p, cur);
    p.prevPosX = p.lastTickPosX = from.x;
    p.prevPosY = p.lastTickPosY = from.y + p.yOffset;
    p.prevPosZ = p.lastTickPosZ = from.z;
    p.motionX = cur.vx;
    p.motionY = cur.vy;
    p.motionZ = cur.vz;
    p.onGround = has(cur, PlayerSnapshot.ON_GROUND);
    p.capabilities.isFlying = has(cur, PlayerSnapshot.FLY);
    p.inventory.currentItem = slot(cur);
    sprint(p, has(cur, PlayerSnapshot.SPRINT));
    p.setSneaking(has(cur, PlayerSnapshot.SNEAK));
    p.rotationYaw = p.rotationYawHead = cur.yaw;
    p.prevRotationYaw = p.prevRotationYawHead = from.yaw;
    p.rotationPitch = cur.pitch;
    p.prevRotationPitch = from.pitch;
    p.renderYawOffset = cur.bodyYaw;
    p.prevRenderYawOffset = cur.bodyYaw - turn(cur.bodyYaw - from.bodyYaw);
    p.renderArmYaw = cur.armYaw;
    p.prevRenderArmYaw = from.armYaw;
    p.renderArmPitch = cur.armPitch;
    p.prevRenderArmPitch = from.armPitch;
    p.cameraYaw = cur.bob;
    p.prevCameraYaw = prev.bob;
    p.cameraPitch = cur.tilt;
    p.prevCameraPitch = prev.tilt;
    p.distanceWalkedModified = cur.walked;
    p.prevDistanceWalkedModified = prev.walked;
    p.limbSwing = cur.limbSwing;
    p.limbSwingAmount = cur.limbAmount;
    p.prevLimbSwingAmount = prev.limbAmount;
    p.swingProgress = cur.swing;
    p.prevSwingProgress = prev.swing;
    p.swingProgressInt = cur.swingTicks;
    p.isSwingInProgress = has(cur, PlayerSnapshot.SWINGING);
    p.f_22466577 = cur.capeX;
    p.f_60272612 = cur.capeY;
    p.f_22361063 = cur.capeZ;
    p.f_99890177 = from.capeX;
    p.f_62909408 = from.capeY;
    p.f_49011524 = from.capeZ;
    p.timeInPortal = cur.portal;
    p.prevTimeInPortal = prev.portal;

    ItemStack held = p.inventory.getCurrentItem();
    if (held == null || !has(cur, PlayerSnapshot.USING_ITEM)) {
      if (p.isUsingItem()) p.clearItemInUse();
    } else {
      p.setItemInUse(held, cur.itemUseLeft);
      ((PlayerAccessor) p).play$itemInUseCount(cur.itemUseLeft);
    }

    ItemRendererAccessor hand = (ItemRendererAccessor) mc.entityRenderer.itemRenderer;
    hand.play$equippedProgress(cur.equip);
    hand.play$prevEquippedProgress(prev.equip);
    if (!has(cur, PlayerSnapshot.SHOWS_HELD_ITEM)) {
      hand.play$itemToRender(null);
    } else if (cur.equip >= 1 || cur.equip > prev.equip || hand.play$itemToRender() == null) {
      // on its way up it is the new item
      hand.play$itemToRender(held);
      hand.play$equippedItemSlot(slot(cur));
    }

    EntityRendererAccessor renderer = (EntityRendererAccessor) mc.entityRenderer;
    renderer.play$fogColor1(cur.fog);
    renderer.play$fogColor2(prev.fog);
    renderer.play$torchFlickerX(cur.torch);
    renderer.play$torchFlickerDX(0);
    // the picture may come before the next tick
    renderer.play$lightmapUpdateNeeded(true);
    renderer.play$fovModifierHand(cur.handFov);
    renderer.play$fovModifierHandPrev(prev.handFov);
    renderer.play$bossColorModifier(cur.bossTint);
    renderer.play$bossColorModifierPrev(prev.bossTint);
    ((GuiIngameAccessor) mc.ingameGUI).play$updateCounter(cur.hudTicks);
  }

  private static float turn(float degrees) {
    return (float) Math.IEEEremainder(degrees, 360);
  }
}
