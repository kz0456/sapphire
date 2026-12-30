package dev.customcolors.core;

/**
 * Resolves the shortcuts {@code ./} and {@code ~/} in the property files of packs.
 */
public final class PackPaths {
    private PackPaths() {
    }

    /**
     * Returns a path as {@code {namespace, path}}.
     *
     * <p>{@code ./x} is next to the file, {@code ~/x} is in its root folder and {@code ns:path} is used as written.
     * Anything else is a path in the {@code minecraft} namespace.
     * @param owner The path of the property file in the {@code minecraft} namespace, such as {@code
     *     mcpatcher/anim/sub/pig.properties}.
     */
    public static String[] resolve(String value, String owner) {
        String v = value.trim().replace('\\', '/');
        if (v.startsWith("./")) {
            int slash = owner.lastIndexOf('/');
            String dir = slash < 0 ? "" : owner.substring(0, slash + 1);
            return new String[] {"minecraft", dir + v.substring(2)};
        }
        if (v.startsWith("~/")) {
            int slash = owner.indexOf('/');
            String root = slash < 0 ? "" : owner.substring(0, slash + 1);
            return new String[] {"minecraft", root + v.substring(2)};
        }
        int colon = v.indexOf(':');
        if (colon > 0) {
            return new String[] {v.substring(0, colon), v.substring(colon + 1)};
        }
        while (v.startsWith("/")) {
            v = v.substring(1);
        }
        return new String[] {"minecraft", v};
    }
}
