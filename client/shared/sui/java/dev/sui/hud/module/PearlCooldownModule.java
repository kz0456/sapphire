package dev.sui.hud.module;

import dev.sapphire.replay.HudValues;
import dev.sapphire.text.T;
import dev.sui.hud.AbstractHudModule;
import dev.sui.hud.Anchor;
import dev.sui.hud.GameClock;
import dev.sui.hud.Setting;
import net.minecraft.entity.item.EntityEnderPearl;

/**
 * Counts down the server's ender pearl cooldown from the moment the player's own pearl appears.
 *
 * <p>Used for servers that send no cooldown themselves.
 */
public final class PearlCooldownModule extends AbstractHudModule {
  private final Setting.Slider seconds = grouped("Cooldown", add(new Setting.Slider("Cooldown", 16, 1, 60, 1, "How long the server makes you wait between pearls, in seconds")));
  private final Setting.Toggle hideWhenReady = grouped("Cooldown", add(new Setting.Toggle("Hide when ready", true, "Show nothing while you can throw")));

  private int knownPearl = Integer.MIN_VALUE;
  private long readyAt;
  private String text = "Pearl: ready";

  public PearlCooldownModule() { super("Pearl cooldown", false, Anchor.CENTER, 0, 40, 70, 11); }

  @Override protected void replayJumped() {
    readyAt = 0;
    knownPearl = Integer.MIN_VALUE;
  }

  /**
   * Returns the value to record.
   *
   * <p>A replay sees the pearl again, but not after a jump past the throw.
   */
  @Override protected int recordedAs() { return HudValues.PEARL; }

  private long told;

  /**
   * Records the milliseconds left when a cooldown begins. They run on by themselves.
   */
  @Override protected void record(boolean shown) {
    if (!shown) {
      HudValues.show(HudValues.PEARL, null);
    } else if (told != readyAt || HudValues.shown(HudValues.PEARL) == null) {
      told = readyAt;
      HudValues.begin(HudValues.PEARL, Long.toString(Math.max(0, readyAt - GameClock.millis())));
    }
  }

  @Override protected void showRecorded(String left) {
    int millis = Integer.parseInt(left);
    readyAt = millis <= 0 ? 0 : GameClock.millis() + millis - HudValues.age(HudValues.PEARL) * 50L;
    countDown();
  }

  @Override public void tick() {
    size(Math.max(textWidth(left(16.0)), textWidth(T.t("Pearl: ready"))), linesHeight(1));
    if (mc.theWorld == null || mc.thePlayer == null) { readyAt = 0; knownPearl = Integer.MIN_VALUE; return; }
    for (int i = 0, n = mc.theWorld.loadedEntityList.size(); i < n; i++) {
      Object o = mc.theWorld.loadedEntityList.get(i);
      if (!(o instanceof EntityEnderPearl)) continue;
      EntityEnderPearl pearl = (EntityEnderPearl) o;
      if (pearl.getEntityId() == knownPearl) continue;
      // the client is not told who threw a pearl, so one that first appears right next to the player's head is taken as
      // their own
      double dx = pearl.posX - mc.thePlayer.posX, dy = pearl.posY - (mc.thePlayer.posY + mc.thePlayer.getEyeHeight()), dz = pearl.posZ - mc.thePlayer.posZ;
      if (dx * dx + dy * dy + dz * dz > 9.0) { knownPearl = pearl.getEntityId(); continue; }
      knownPearl = pearl.getEntityId();
      readyAt = GameClock.millis() + (long) (seconds.get() * 1000L);
    }
    countDown();
  }

  private void countDown() {
    long left = readyAt - GameClock.millis();
    text = left > 0 ? left((left / 100) / 10.0) : T.t("Pearl: ready");
  }

  private static String left(double seconds) {
    return T.f("Pearl: %ss", T.number(Double.toString(seconds)));
  }

  @Override protected boolean nothingToShow() { return hideWhenReady.get() && readyAt <= GameClock.millis(); }

  @Override protected void draw(float partialTicks, boolean editor) {
    boolean active = readyAt > GameClock.millis();
    if (!editor && !active && hideWhenReady.get()) return;
    String shown = editor ? left(12.3) : text;
    text(shown, contentWidth() / 2 - textMiddle(shown), middleRow(contentHeight()), active ? 0xFFFFAA00 : 0xFF55FF55);
  }
}
