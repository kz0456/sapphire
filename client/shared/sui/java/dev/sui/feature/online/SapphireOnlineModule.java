package dev.sui.feature.online;

import dev.sui.feature.FeatureModule;
import dev.sui.feature.Features;
import dev.sui.hud.Setting;
import dev.sui.social.SapphireNet;

/**
 * Controls whether the player's presence is shown. This is independent of the player's badge and cape display
 * preferences.
 */
public final class SapphireOnlineModule extends FeatureModule implements Features.Synced {
  private final Setting.Toggle icons = add(new Setting.Toggle("Show Sapphire icon on nametags", true,
      "Show the Sapphire logo beside each active player."));
  private final Setting.Toggle tab = add(new Setting.Toggle("Show Sapphire icon in Tab", true,
      "Show the Sapphire logo in the player list."));
  private final Setting.Toggle capes = add(new Setting.Toggle("Show Sapphire capes", true,
      "Show capes selected in Cosmetics."));
  private final Setting.Toggle streamer = add(new Setting.Toggle("Streamer mode", false,
      "Hide the server address on the HUD and in Discord status."));

  public SapphireOnlineModule() { super("Sapphire Online", true); }

  @Override public String category() { return "UTILITY"; }
  @Override public boolean visible() { return false; }
  @Override public void enabled(boolean ignored) { super.enabled(true); }
  public boolean showIcons() { return icons.get(); }
  public boolean showTab() { return tab.get(); }
  public boolean showCapes() { return capes.get(); }

  public static boolean streamerMode() {
    SapphireOnlineModule module = Features.get(SapphireOnlineModule.class);
    return module != null && module.streamer.get();
  }

  @Override public void sync() { SapphireNet.tick(); }
}
