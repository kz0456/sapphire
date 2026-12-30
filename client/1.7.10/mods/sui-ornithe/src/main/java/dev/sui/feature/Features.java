package dev.sui.feature;

import dev.sui.hud.AbstractHudModule;
import dev.sui.feature.betterhurtcam.BetterHurtCamModule;
import dev.sui.feature.viewangle.ViewAngleModule;
import dev.sui.feature.lookaround.LookAroundModule;
import java.util.ArrayList;
import java.util.List;

/**
 * The feature modules, created once and registered with the HUD manager.
 *
 * <p>Mixins look their module up here.
 */
public final class Features {
  private static final List<AbstractHudModule> ALL = new ArrayList<>();

  /**
   * A module that has to run every tick, even while switched off.
   */
  public interface Synced {
    void sync();
  }

  private Features() {}

  /**
   * Invoked every client tick.
   */
  public static void syncAll() {
    try { dev.sui.social.ServerTable.tick(); } catch (Throwable ignored) { /* it reports its own errors */ }
    for (int i = 0, n = ALL.size(); i < n; i++) {
      AbstractHudModule m = ALL.get(i);
      if (m instanceof Synced) {
        try { ((Synced) m).sync(); } catch (Throwable ignored) { /* a module's own guard reports */ }
      }
    }
  }

  /**
   * Creates all feature modules, skipping any that fail.
   *
   * <p>Called once by the HUD manager.
   */
  public static synchronized List<AbstractHudModule> create() {
    if (!ALL.isEmpty()) return ALL;
    add(new dev.sui.feature.saturation.SaturationModule());
    add(new LookAroundModule());
    add(new ViewAngleModule());
    add(new dev.sui.feature.hotbarwheel.HotbarWheelModule());
    add(new BetterHurtCamModule());
    add(new dev.sui.feature.hurttint.HurtTintModule());
    add(new dev.sui.feature.particles.ParticleMultiplierModule());
    add(new dev.sui.feature.worldfx.WorldEffectsModule());
    add(new dev.sui.feature.viewoverlays.ViewOverlaysModule());
    add(new dev.sui.feature.leveldigits.LevelDigitsModule());
    add(new dev.sui.feature.blockoverlay.BlockOverlayModule());
    add(new dev.sui.feature.skyclock.SkyClockModule());
    add(new dev.sui.feature.soundmixer.SoundMixerModule());
    add(new dev.sui.feature.labels.LabelsModule());
    add(new dev.sui.feature.hitboxes.HitboxesModule());
    add(new dev.sui.feature.crosshair.CrosshairModule());
    add(new dev.sui.feature.oldanimations.OldAnimationsModule());
    add(new dev.sui.feature.noglint.NoGlintModule());
    add(new dev.sui.feature.rawinput.RawInputModule());
    add(new dev.sui.feature.hitfix.HitFixModule());
    add(new dev.sui.feature.shotchat.ShotChatModule());
    add(new dev.sui.feature.crashguard.CrashGuardModule());
    add(new dev.sui.feature.staff.StaffModeModule());
    dev.sui.feature.bridge.BridgeFeatures.addAll(ALL);
    add(new dev.sui.feature.leaveguard.LeaveGuardModule());
    add(new dev.sui.feature.centerinventory.CenterInventoryModule());
    add(new dev.sui.feature.zoom.ZoomModule());
    add(new dev.sui.feature.autoreconnect.AutoReconnectModule());
    add(new dev.sui.feature.profiler.FpsProfilerModule());
    add(new dev.sui.feature.fullbright.FullbrightModule());
    add(new dev.sui.feature.colorgrading.ColorGradingModule());
    add(new dev.sui.feature.chat.ChatModule());
    add(new dev.sui.feature.chatmacros.ChatMacrosModule());
    add(new dev.sui.feature.nickhider.NickHiderModule());
    add(new dev.sui.feature.tablist.TabListModule());
    add(new dev.sui.feature.online.SapphireOnlineModule());
    add(new dev.sui.feature.hideblocks.HideBlocksModule());
    if (!dev.sui.feature.discord.DiscordStatusModule.APP_ID.isEmpty()) add(new dev.sui.feature.discord.DiscordStatusModule());
    if (net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("replay")) add(new dev.sui.feature.clips.ClipsModule());
    try { dev.sui.feature.bridge.BridgeFeatures.merge(ALL); } catch (Throwable error) { dev.sui.Sui.reportOnce("merge nametag cards", error); }
    LOOKUP.clear();
    created = true;
    return ALL;
  }

  @SuppressWarnings("unused")
  private static void add(AbstractHudModule module) {
    ALL.add(module);
  }

  /**
   * The answers of {@link #get}, which runs from render and world hooks many times a frame.
   */
  private static final java.util.concurrent.ConcurrentHashMap<Class<?>, Object> LOOKUP = new java.util.concurrent.ConcurrentHashMap<Class<?>, Object>();
  private static final Object MISSING = new Object();
  private static volatile boolean created;

  /**
   * Returns the module of this class, or null when it is not registered.
   */
  @SuppressWarnings("unchecked")
  public static <T extends AbstractHudModule> T get(Class<T> type) {
    Object hit = LOOKUP.get(type);
    if (hit != null) return hit == MISSING ? null : (T) hit;
    return scan(type);
  }

  @SuppressWarnings("unchecked")
  private static synchronized <T extends AbstractHudModule> T scan(Class<T> type) {
    for (AbstractHudModule m : ALL) {
      if (type.isInstance(m)) {
        LOOKUP.put(type, m);
        return (T) m;
      }
    }
    // nothing will be added any more, so a missing module is final
    if (created) LOOKUP.put(type, MISSING);
    return null;
  }

  /**
   * Whether the module exists and is switched on.
   *
   * <p>Safe to call from any mixin.
   */
  public static boolean on(Class<? extends AbstractHudModule> type) {
    AbstractHudModule m = get(type);
    return m != null && m.enabled();
  }
}
