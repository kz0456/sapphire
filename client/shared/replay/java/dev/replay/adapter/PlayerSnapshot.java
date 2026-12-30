package dev.replay.adapter;

/**
 * The local player after a tick, with {@code y} at the feet.
 *
 * <p>Reused by its owner, so it has to be copied to be kept.
 */
public final class PlayerSnapshot {
  public static final int ON_GROUND = 1, SNEAK = 2, SPRINT = 4, FLY = 8, USING_ITEM = 16, SWINGING = 32,
      SHOWS_HELD_ITEM = 64, PAUSED = 128;

  public int tick, flags, heldSlot, itemUseLeft, swingTicks, hudTicks;
  public double x, y, z, capeX, capeY, capeZ;
  public float vx, vy, vz, yaw, pitch, bodyYaw, armYaw, armPitch, bob, tilt, walked, limbSwing, limbAmount,
      swing, equip, portal, fog, torch, handFov, bossTint;

  public void copyFrom(PlayerSnapshot o) {
    tick = o.tick; flags = o.flags; heldSlot = o.heldSlot; itemUseLeft = o.itemUseLeft;
    swingTicks = o.swingTicks; hudTicks = o.hudTicks;
    x = o.x; y = o.y; z = o.z; capeX = o.capeX; capeY = o.capeY; capeZ = o.capeZ;
    vx = o.vx; vy = o.vy; vz = o.vz; yaw = o.yaw; pitch = o.pitch;
    bodyYaw = o.bodyYaw; armYaw = o.armYaw; armPitch = o.armPitch; bob = o.bob; tilt = o.tilt; walked = o.walked;
    limbSwing = o.limbSwing; limbAmount = o.limbAmount; swing = o.swing; equip = o.equip; portal = o.portal;
    fog = o.fog; torch = o.torch; handFov = o.handFov; bossTint = o.bossTint;
  }
}
