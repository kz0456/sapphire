package dev.envoy.net;

import java.lang.reflect.Method;

/**
 * Reads Sapphire's server table ({@code dev.sui.social.ServerTable}) without depending on that mod when building.
 *
 * <p>Without it, every lookup says no and every value is missing.
 */
public final class Remote {
    private static volatile Method tagged, value;
    private static volatile boolean tried;

    private Remote() { }

    /**
     * Whether Sapphire's service gives this server address or one of its parent domains a tag.
     */
    public static boolean tagged(String address, String tag) {
        Method m = method(true);
        try {
            return m != null && Boolean.TRUE.equals(m.invoke(null, address, tag));
        } catch (ReflectiveOperationException | RuntimeException e) {
            return false;
        }
    }

    /**
     * Returns a value Sapphire's service sends with its server table, or null.
     */
    public static String value(String key) {
        Method m = method(false);
        try {
            return m == null ? null : (String) m.invoke(null, key);
        } catch (ReflectiveOperationException | RuntimeException e) {
            return null;
        }
    }

    /**
     * Returns a value from the service, or {@code fallback} while it has sent none.
     */
    public static String value(String key, String fallback) {
        String v = value(key);
        return v == null || v.isEmpty() ? fallback : v;
    }

    private static Method method(boolean forTag) {
        if (!tried) {
            synchronized (Remote.class) {
                if (!tried) {
                    try {
                        Class<?> table = Class.forName("dev.sui.social.ServerTable");
                        tagged = table.getMethod("tagged", String.class, String.class);
                        value = table.getMethod("value", String.class);
                    } catch (ReflectiveOperationException | LinkageError e) {
                        tagged = value = null;
                    }
                    tried = true;
                }
            }
        }
        return forTag ? tagged : value;
    }
}
