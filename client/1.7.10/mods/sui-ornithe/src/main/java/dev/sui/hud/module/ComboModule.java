package dev.sui.hud.module;

import dev.sapphire.replay.HudValues;
import dev.sui.hud.Anchor;
import dev.sui.hud.HitCount;
import dev.sui.hud.Setting;
import java.lang.ref.WeakReference;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.util.MovingObjectPosition;

/**
 * Counts the hits landed in a row.
 *
 * <p>A click on the targeted entity counts once the server shows it taking damage within the hit window, so clicks that
 * miss or land during its invulnerable frames do not. The count resets when the player takes damage, or when the
 * timeout passes without another attack.
 */
public final class ComboModule extends ValueModule {
    /**
     * The hit window of both combat modules.
     *
     * <p>Four ticks suit a usual connection, and a slow one needs more.
     */
    static final String HIT_WINDOW = "Hit window (ticks)",
        HIT_WINDOW_TIP = "Damage on your target up to this many ticks after your click counts as your hit. Raise it on a slow connection";

    private final Setting.Slider timeout = grouped("Behaviour", add(new Setting.Slider("Timeout (s)", 5, 0.5f, 10, 0.5f, "The combo resets after this many seconds without attacking")));
    private final Setting.Slider hitWindow = grouped("Behaviour", adv(new Setting.Slider(HIT_WINDOW, HitCount.CONFIRM_TICKS, 1, 20, 1, HIT_WINDOW_TIP)));

    /**
     * The module's Format setting.
     *
     * <p>"No Combo" is only shown in the default format.
     */
    private final Setting<?> format = find("Format");

    private final HitCount hits = new HitCount();
    private int prevHurt, shown = -1;
    private Object shownFormat;
    private WeakReference<Entity> target = new WeakReference<>(null);

    /**
     * The target's hurt animation counter in the last tick.
     */
    private int targetHurt;

    public ComboModule() { super("Combo", false, Anchor.TOP_CENTER, 0, 27, "Combo", "3", new Range(50, 1, 0, RED, 3, GREEN)); }

    @Override protected boolean offInReplay() { return true; }
    @Override protected int recordedAs() { return HudValues.COMBO; }
    @Override protected boolean alwaysRecorded() { return true; }
    @Override protected void record(boolean seen) { recordWhole(seen); }
    @Override protected void showRecorded(String combo) { show(Integer.parseInt(combo)); }
    @Override protected void replayJumped() { shown = -1; }

    private Setting<?> find(String name) {
        for (Setting<?> setting : settings()) if (name.equals(setting.name())) return setting;
        return null;
    }

    @Override public void enabled(boolean value) {
        super.enabled(value);
        if (!value) {
            hits.clear();
            target.clear();
            prevHurt = 0;
        }
    }

    @Override public void tick() {
        Entity tracked = target.get();
        if (mc.thePlayer == null || mc.theWorld == null || (tracked != null && tracked.worldObj != mc.theWorld)) {
            hits.clear();
            target.clear();
            prevHurt = 0;
        } else {
            int hurt = mc.thePlayer.hurtTime;
            boolean ownHurt = hurt > prevHurt;
            prevHurt = hurt;
            // the hurt animation restarts when the server reports damage, which is when the hit lands
            int now = hurtTime(tracked);
            boolean targetHit = now > targetHurt;
            targetHurt = now;
            hits.tick(ownHurt, targetHit, Math.round(timeout.get() * 20));
        }
        show(hits.combo());
    }

    private void show(int combo) {
        Object written = format == null ? null : format.get();
        if (combo == shown && written == shownFormat) return;
        shown = combo;
        shownFormat = written;
        // zero reads "No Combo", but a format the player wrote keeps its number
        String word = HitCount.comboWord(combo, written instanceof String ? (String) written : null);
        if (word == null) value(combo);
        else value(combo, word);
    }

    /**
     * Invoked for a left click in the world before the game handles it, which attacks the targeted entity.
     */
    public void click() {
        MovingObjectPosition mop = mc.objectMouseOver;
        if (mop == null || mop.typeOfHit != net.minecraft.util.MovingObjectPosition$MovingObjectType.ENTITY || mop.entityHit == null) return;
        if (mop.entityHit != target.get()) {
            target = new WeakReference<>(mop.entityHit);
            targetHurt = hurtTime(mop.entityHit);
        }
        hits.attack(0, Math.round(hitWindow.get()));
    }

    static int hurtTime(Entity entity) {
        return entity instanceof EntityLivingBase ? ((EntityLivingBase) entity).hurtTime : 0;
    }
}
