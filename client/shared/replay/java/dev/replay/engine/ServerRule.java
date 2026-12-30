package dev.replay.engine;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;

/**
 * Sapphire's list of what the current server does not allow.
 *
 * <p>Accessed by name, as this mod also starts without Sapphire.
 */
final class ServerRule {
  /**
   * The name of the card. Sapphire knows under which names servers forbid it.
   */
  private static final String CARD = "Clips";
  private static final MethodHandle VERSION, BLOCKED;

  static {
    MethodHandle version = null, blocked = null;
    try {
      Class<?> rules = Class.forName("dev.sui.server.ServerRulesBridge");
      MethodHandles.Lookup lookup = MethodHandles.publicLookup();
      version = lookup.findStatic(rules, "cachedVersion", MethodType.methodType(long.class));
      blocked = lookup.findStatic(rules, "moduleBlocked", MethodType.methodType(boolean.class, String.class));
    } catch (ClassNotFoundException withoutSapphire) {
      // without Sapphire there are no rules
    } catch (ReflectiveOperationException | LinkageError e) {
      EngineImpl.LOG.error("Server rules cannot be read", e);
    }
    VERSION = blocked == null ? null : version;
    BLOCKED = blocked;
  }

  private static long seen = Long.MIN_VALUE;
  private static boolean forbidden;

  private ServerRule() {}

  static boolean forbidsRecording() {
    if (VERSION == null) return false;
    try {
      long now = (long) VERSION.invokeExact();
      if (now != seen) {
        seen = now;
        forbidden = (boolean) BLOCKED.invokeExact(CARD);
      }
    } catch (Throwable e) {
      throw new IllegalStateException(e);
    }
    return forbidden;
  }
}
