package dev.replay.record;

import dev.replay.adapter.PacketKind;
import dev.replay.adapter.WireAdapter;
import dev.replay.format.PacketReader;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * Keeps passwords and tokens out of recordings, as people share them.
 *
 * <p>Only the name is kept of commands that take a password, and nothing of what servers send to mods. No replay reads
 * that anyway.
 */
public final class Secrets {
  private static final Set<String> COMMANDS = new HashSet<>(Arrays.asList("login", "l", "log", "register", "reg",
      "changepassword", "changepass", "changepw", "cp", "unregister", "unreg", "premium", "auth", "authme", "2fa", "totp",
      "pin", "password", "email"));

  /**
   * The game's own channels whose messages a replay needs.
   */
  private static final Set<String> CHANNELS = new HashSet<>(Arrays.asList("MC|TrList", "MC|Brand", "MC|BOpen"));

  private Secrets() {}

  /**
   * Whether a packet may be kept.
   *
   * <p>Files from other people are not trusted either, as some of these channels make the game download things.
   */
  public static boolean mayKeep(WireAdapter wire, byte[] packet) {
    try {
      PacketReader in = new PacketReader(packet, 0, packet.length);
      if (wire.kind(in.varint()) != PacketKind.PAYLOAD) return true;
      int length = in.varint(), at = in.skip(length);
      return CHANNELS.contains(new String(packet, at, length, StandardCharsets.UTF_8));
    } catch (IOException e) {
      return false;
    }
  }

  public static String redact(String typed) {
    int start = 0;
    while (start < typed.length() && typed.charAt(start) == ' ') start++;
    if (start == typed.length() || typed.charAt(start) != '/') return typed;
    int space = typed.indexOf(' ', start);
    if (space < 0) return typed;
    String name = typed.substring(start + 1, space).toLowerCase(Locale.ROOT);
    return COMMANDS.contains(name.substring(name.indexOf(':') + 1)) ? typed.substring(0, space + 1) : typed;
  }
}
