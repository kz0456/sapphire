package dev.replay.v;

import com.mojang.authlib.GameProfile;
import net.minecraft.util.Session;

/**
 * The session of the recorded player, which this version asks for the name.
 *
 * <p>Cannot log in anywhere.
 */
public final class ReplaySession extends Session {
  public static ReplaySession current;

  private final GameProfile profile;

  ReplaySession(GameProfile profile) {
    super(profile.getName(), "0", "0", "legacy");
    this.profile = profile;
  }

  @Override
  public GameProfile getProfile() {
    return profile;
  }
}
