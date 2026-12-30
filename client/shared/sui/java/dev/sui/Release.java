package dev.sui;

/**
 * Describes what this build ships with.
 *
 * <p>Sapphire Online talks to Sapphire's own service (see {@code dev.sui.social.SapphireNet}).
 */
public final class Release {
  /**
   * The Discord application Rich Presence shows under ("Playing Sapphire").
   *
   * <p>This is Sapphire's own application (created by the owner 2026-12-02). {@code -Dsapphire.discordAppId} overrides it
   * for a test run. If empty there is no Discord status: the module is hidden and never opens Discord's IPC pipe.
   */
  public static final String DISCORD_APP_ID = "1577810460789440698";

  /**
   * Whether this is a development or test build.
   *
   * <p>The release build adds this marker. Test-only switches (another API server and its key) are ignored when it is
   * there.
   */
  public static final boolean DEV = Release.class.getResource("/META-INF/sapphire/release") == null;

  private Release() { }
}
