package dev.sui.hud.module;

import dev.sapphire.replay.HudValues;
import dev.sui.hud.Anchor;
import dev.sui.hud.HitCount;
import dev.sui.hud.Setting;
import java.lang.ref.WeakReference;
import net.minecraft.entity.Entity;
import net.minecraft.util.MovingObjectPosition;

/**
 * Shows how far away the last hit landed, from the player's eyes to where the crosshair met the entity.
 *
 * <p>Only a click that the server answers with damage within the hit window counts. The number returns to 0 a few seconds
 * after the last attack.
 */
public final class ReachModule extends ValueModule {
    private final Setting.Slider hitWindow = grouped("Behaviour", adv(new Setting.Slider(ComboModule.HIT_WINDOW, HitCount.CONFIRM_TICKS, 1, 20, 1, ComboModule.HIT_WINDOW_TIP)));
    private final HitCount hits = new HitCount();
    private WeakReference<Entity> target = new WeakReference<>(null);

    /**
     * The target's hurt animation counter in the last tick.
     */
    private int targetHurt;
    private double shown = -1;

    public ReachModule() { super("Reach", false, Anchor.TOP_CENTER, 0, 49, "blocks", "2.87", new Range(6, .1f, 2, RED, 3, GREEN)); }

    @Override protected boolean offInReplay() { return true; }
    @Override protected int recordedAs() { return HudValues.REACH; }
    @Override protected boolean alwaysRecorded() { return true; }
    @Override protected void record(boolean seen) { HudValues.show(HudValues.REACH, seen ? hits.reachText() : null); }
    @Override protected void replayJumped() { shown = -1; }

    @Override protected void showRecorded(String text) {
        double reach = Double.parseDouble(text);
        value(reach, HitCount.blocks(reach));
    }

    /**
     * Invoked for a left click in the world before the game handles it, which attacks the targeted entity.
     */
    public void click() {
        MovingObjectPosition mop = mc.objectMouseOver;
        if (mc.thePlayer == null || mop == null || mop.typeOfHit != net.minecraft.util.MovingObjectPosition$MovingObjectType.ENTITY
            || mop.entityHit == null || mop.hitVec == null) return;
        // the game picks its target at the start of the tick, from the player's current position
        double dx = mop.hitVec.xCoord - mc.thePlayer.posX;
        // in 1.7.10 the client player's posY is the eye position, where the game casts its pick ray from
        double dy = mop.hitVec.yCoord - mc.thePlayer.posY;
        double dz = mop.hitVec.zCoord - mc.thePlayer.posZ;
        if (mop.entityHit != target.get()) {
            target = new WeakReference<>(mop.entityHit);
            targetHurt = ComboModule.hurtTime(mop.entityHit);
        }
        hits.attack(Math.sqrt(dx * dx + dy * dy + dz * dz), Math.round(hitWindow.get()));
    }

    @Override public void enabled(boolean value) {
        super.enabled(value);
        if (!value) {
            hits.clear();
            target.clear();
        }
    }

    @Override public void tick() {
        Entity tracked = target.get();
        if (mc.thePlayer == null || mc.theWorld == null || (tracked != null && tracked.worldObj != mc.theWorld)) {
            hits.clear();
            target.clear();
        } else {
            int now = ComboModule.hurtTime(tracked);
            boolean targetHit = now > targetHurt;
            targetHurt = now;
            hits.tick(false, targetHit, Integer.MAX_VALUE);
        }
        double reach = hits.reach();
        if (reach == shown) return;
        shown = reach;
        value(reach, hits.reachText());
    }
}
