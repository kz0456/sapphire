package dev.sui.feature.oldanimations;

import dev.sapphire.replay.ReplayState;
import dev.sui.feature.Features;
import java.lang.ref.WeakReference;
import net.minecraft.block.Block;
import net.minecraft.block.BlockCarpet;
import net.minecraft.block.BlockChest;
import net.minecraft.block.BlockDaylightDetector;
import net.minecraft.block.BlockDispenser;
import net.minecraft.block.BlockEnderChest;
import net.minecraft.block.BlockFurnace;
import net.minecraft.block.BlockPumpkin;
import net.minecraft.block.BlockSnow;
import net.minecraft.block.BlockTrapDoor;
import net.minecraft.block.material.Material;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.resources.model.IBakedModel;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.monster.EntitySkeleton;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.init.Items;
import net.minecraft.item.EnumAction;
import net.minecraft.item.Item;
import net.minecraft.item.ItemBanner;
import net.minecraft.item.ItemBlock;
import net.minecraft.item.ItemSkull;
import net.minecraft.item.ItemStack;
import net.minecraft.util.MovingObjectPosition;

/**
 * The behavior of the Old Animations mixins.
 *
 * <p>Callers wrap these in try/catch, where a failure means vanilla's behavior.
 */
public final class OldAnimationsHooks {
  private OldAnimationsHooks() {}

  private static float lastEyeHeight, eyeHeight;
  private static WeakReference<Entity> lastCamera = new WeakReference<>(null);
  private static boolean lastSleeping;
  private static int replayGeneration;

  /**
   * Updates the eye height once per client tick.
   */
  public static void tickEyeHeight(Minecraft mc) {
    Entity camera = mc.getRenderViewEntity();
    if (camera == null) return;
    float target = camera.getEyeHeight();
    boolean sleeping = camera instanceof EntityPlayer && ((EntityPlayer) camera).isPlayerSleeping();
    if (unknown(camera) || sleeping != lastSleeping) {
      eyeHeight = target;
      lastCamera = new WeakReference<>(camera);
      lastSleeping = sleeping;
      replayGeneration = ReplayState.generation;
    }
    lastEyeHeight = eyeHeight;
    OldAnimationsModule m = OldAnimationsModule.active();
    if (m != null && m.smoothSneaking.get() && m.longerUnsneak.get() && target > eyeHeight) eyeHeight = eyeHeight + (target - eyeHeight) * 0.6f;
    else eyeHeight = target;
  }

  /**
   * Whether there has been no tick yet for this camera, or none since a replay jumped to another moment.
   */
  private static boolean unknown(Entity camera) {
    return camera != lastCamera.get() || replayGeneration != ReplayState.generation;
  }

  /**
   * Returns the interpolated camera height.
   */
  public static float eyeHeight(float partialTicks) {
    return lastEyeHeight + (eyeHeight - lastEyeHeight) * partialTicks;
  }

  /**
   * Replaces Entity.getEyeHeight() in the camera code.
   */
  public static float smoothEyeHeight(float original, float partialTicks) {
    OldAnimationsModule m = OldAnimationsModule.active();
    return m != null && m.smoothSneaking.get() && !unknown(Minecraft.getMinecraft().getRenderViewEntity()) ? eyeHeight(partialTicks) : original;
  }


  /**
   * Replaces the check of Minecraft.rightClickMouse for whether a block is being hit.
   */
  public static boolean hittingBlockForUse() {
    OldAnimationsModule m = OldAnimationsModule.active();
    if (m == null || !m.blockHitting.get()) return true;
    Minecraft mc = Minecraft.getMinecraft();
    EntityPlayerSP player = mc.thePlayer;
    ItemStack held = player == null ? null : player.getCurrentEquippedItem();
    if (held == null || mc.objectMouseOver == null || mc.theWorld == null
        || mc.objectMouseOver.typeOfHit != MovingObjectPosition.MovingObjectType.BLOCK
        || mc.theWorld.isAirBlock(mc.objectMouseOver.getBlockPos())) return true;
    Item item = held.getItem();
    if (item instanceof net.minecraft.item.ItemFood) {
      if (!player.canEat(((dev.sui.mixin.FoodAccess) item).sui$alwaysEdible())) return true;
    } else if (held.getItemUseAction() == EnumAction.NONE && item != Items.ender_pearl
        && item != Items.ender_eye && item != Items.snowball && item != Items.egg
        && item != Items.potionitem && item != Items.experience_bottle && item != Items.fishing_rod) {
      return true;
    }
    mc.playerController.resetBlockRemoving();
    dev.sui.mixin.MiningStateAccess mining = (dev.sui.mixin.MiningStateAccess) mc.playerController;
    mining.sui$setMiningDelay(5);
    mining.sui$setMiningItem(null);
    return false;
  }

  /**
   * Swings while attack is held on a block with an item in use.
   *
   * <p>Invoked at the head of Minecraft.sendClickBlockToController.
   */
  public static void blockHitSwing(Minecraft mc, boolean holdingAttack, int leftClickCounter, int armSwingEnd) {
    OldAnimationsModule m = OldAnimationsModule.active();
    if (m == null || !m.blockHitting.get() || !holdingAttack || leftClickCounter > 0) return;
    EntityPlayerSP player = mc.thePlayer;
    if (player == null || !player.isUsingItem() || mc.objectMouseOver == null || mc.theWorld == null) return;
    if (mc.objectMouseOver.typeOfHit != MovingObjectPosition.MovingObjectType.BLOCK) return;
    Block block = mc.theWorld.getBlockState(mc.objectMouseOver.getBlockPos()).getBlock();
    if (block.getMaterial() != Material.air) swing(mc, armSwingEnd);
  }

  public static void alwaysSwing(Minecraft mc, int armSwingEnd) {
    OldAnimationsModule m = OldAnimationsModule.active();
    if (m != null && m.alwaysSwing.get()) swing(mc, armSwingEnd);
  }

  private static void swing(Minecraft mc, int armSwingEnd) {
    EntityPlayerSP player = mc.thePlayer;
    if (player == null) return;
    if (!player.isSwingInProgress || player.swingProgressInt >= armSwingEnd / 2 || player.swingProgressInt < 0) {
      player.swingProgressInt = -1;
      player.isSwingInProgress = true;
    }
  }

  /**
   * Returns the swing argument of ItemRenderer.transformFirstPersonItem.
   */
  public static float firstPersonSwing(float original, float partialTicks) {
    OldAnimationsModule m = OldAnimationsModule.active();
    if (m == null || !m.blockHitting.get()) return original;
    EntityPlayerSP player = Minecraft.getMinecraft().thePlayer;
    return player != null && player.getItemInUseCount() > 0 ? player.getSwingProgress(partialTicks) : original;
  }


  /**
   * Applies the 1.7 item placement shared by first and third person.
   */
  public static void legacyItemTransform() {
    GlStateManager.translate(0.0f, -0.3f, 0.0f);
    GlStateManager.scale(1.5f, 1.5f, 1.5f);
    GlStateManager.rotate(50.0f, 0.0f, 1.0f, 0.0f);
    GlStateManager.rotate(335.0f, 0.0f, 0.0f, 1.0f);
    GlStateManager.translate(-0.9375f, -0.0625f, 0.0f);
    GlStateManager.translate(0.5f, 0.5f, -0.03125f);
    GlStateManager.rotate(180.0f, 0.0f, 1.0f, 0.0f);
  }

  private static Block blockOf(Item item) {
    return item instanceof ItemBlock ? ((ItemBlock) item).getBlock() : null;
  }

  /**
   * Applies the first-person placement.
   *
   * @return Whether it replaced vanilla's, which must then be skipped.
   */
  public static boolean applyFirstPerson(ItemStack stack, IBakedModel model) {
    OldAnimationsModule m = OldAnimationsModule.active();
    if (m == null || stack == null || model == null) return false;
    boolean fpt = m.firstPersonTransforms.get();
    Item item = stack.getItem();
    if (item == null) return false;
    Block block = blockOf(item);
    if (model.isBuiltInRenderer()) {
      if (fpt && (block instanceof BlockChest || block instanceof BlockEnderChest)) GlStateManager.rotate(-90.0f, 0.0f, 1.0f, 0.0f);
      return false;
    }
    if (model.isGui3d()) {
      if (block == null || !fpt) return false;
      boolean odd = block instanceof BlockFurnace || block instanceof BlockDispenser || block instanceof BlockPumpkin;
      GlStateManager.rotate(odd ? 270.0f : 90.0f, 0.0f, 1.0f, 0.0f);
      if (block instanceof BlockTrapDoor) GlStateManager.translate(0.0f, 0.203125f, 0.0f);
      return block instanceof BlockCarpet || block instanceof BlockSnow || block instanceof BlockDaylightDetector || block instanceof BlockTrapDoor;
    }
    if (item.shouldRotateAroundWhenRendering()) {
      if (!fpt) return false;
      GlStateManager.rotate(180.0f, 0.0f, 1.0f, 0.0f);
    } else {
      EntityPlayerSP player = Minecraft.getMinecraft().thePlayer;
      boolean blocking = player != null && player.getItemInUseCount() > 0 && stack.getItemUseAction() == EnumAction.BLOCK;
      if (!(blocking ? m.blockHitting.get() : fpt)) return false;
    }
    GlStateManager.scale(0.5f, 0.5f, 0.5f);
    legacyItemTransform();
    GlStateManager.scale(2.0f, 2.0f, 2.0f);
    return true;
  }

  /**
   * Applies the third-person placement.
   *
   * @return Whether it was applied, in which case the caller asks vanilla for no transform of its own.
   */
  public static boolean applyThirdPerson(EntityLivingBase entity, ItemStack stack) {
    OldAnimationsModule m = OldAnimationsModule.active();
    if (m == null || !m.thirdPersonTransforms.get() || stack == null) return false;
    Item item = stack.getItem();
    if (item == null || item instanceof ItemSkull || item instanceof ItemBanner) return false;
    Block block = blockOf(item);
    if (block != null && block.getRenderType() == 2) {
      GlStateManager.rotate(-90.0f, 0.0f, 1.0f, 0.0f);
      return true;
    }
    if (block != null && Minecraft.getMinecraft().getRenderItem().shouldRenderItemIn3D(stack)) {
      GlStateManager.translate(0.0f, 0.1875f, -0.3125f);
      GlStateManager.rotate(20.0f, 1.0f, 0.0f, 0.0f);
      GlStateManager.rotate(45.0f, 0.0f, 1.0f, 0.0f);
      GlStateManager.scale(-0.375f, -0.375f, 0.375f);
      boolean odd = block instanceof BlockFurnace || block instanceof BlockDispenser || block instanceof BlockPumpkin;
      GlStateManager.rotate(odd ? 270.0f : 90.0f, 0.0f, 1.0f, 0.0f);
      if (block instanceof BlockTrapDoor) GlStateManager.translate(0.0f, 0.40625f, 0.0f);
      return true;
    }
    boolean flip = true;
    if (item == Items.bow) {
      GlStateManager.translate(0.0f, 0.125f, 0.3125f);
      GlStateManager.rotate(-20.0f, 0.0f, 1.0f, 0.0f);
      GlStateManager.scale(0.625f, -0.625f, 0.625f);
      GlStateManager.rotate(-100.0f, 1.0f, 0.0f, 0.0f);
      GlStateManager.rotate(45.0f, 0.0f, 1.0f, 0.0f);
    } else if (item.isFull3D()) {
      if (item.shouldRotateAroundWhenRendering()) {
        GlStateManager.rotate(180.0f, 0.0f, 0.0f, 1.0f);
        GlStateManager.translate(0.0f, -0.125f, 0.0f);
      }
      if (entity instanceof EntityPlayer && ((EntityPlayer) entity).getItemInUseCount() > 0 && stack.getItemUseAction() == EnumAction.BLOCK) {
        GlStateManager.translate(0.05f, 0.0f, -0.1f);
        GlStateManager.rotate(-50.0f, 0.0f, 1.0f, 0.0f);
        GlStateManager.rotate(-10.0f, 1.0f, 0.0f, 0.0f);
        GlStateManager.rotate(-60.0f, 0.0f, 0.0f, 1.0f);
      }
      GlStateManager.translate(entity instanceof EntitySkeleton ? 0.09375f : 0.0f, 0.1875f, 0.0f);
      GlStateManager.scale(0.625f, -0.625f, 0.625f);
      GlStateManager.rotate(-100.0f, 1.0f, 0.0f, 0.0f);
      GlStateManager.rotate(45.0f, 0.0f, 1.0f, 0.0f);
    } else {
      flip = false;
      GlStateManager.translate(0.25f, 0.1875f, -0.1875f);
      GlStateManager.scale(0.375f, 0.375f, 0.375f);
      GlStateManager.rotate(60.0f, 0.0f, 0.0f, 1.0f);
      GlStateManager.rotate(-90.0f, 1.0f, 0.0f, 0.0f);
      GlStateManager.rotate(20.0f, 0.0f, 0.0f, 1.0f);
    }
    legacyItemTransform();
    if (flip) GlStateManager.scale(1.0f, 1.0f, -1.0f);
    return true;
  }
}
