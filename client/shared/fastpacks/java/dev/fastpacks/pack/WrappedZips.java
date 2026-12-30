package dev.fastpacks.pack;

import java.util.Enumeration;
import java.util.zip.ZipEntry;

/**
 * Finds the folder many packs are wrapped in, such as "MyPack/assets/...", because the folder was zipped instead of its
 * content.
 *
 * <p>Vanilla only looks at the top of the zip, so these packs would have no textures. Uses no Minecraft classes.
 */
public final class WrappedZips {
    private WrappedZips() {}

    /**
     * Returns the folder that contains the pack with a slash at the end, or "" if the zip is normal or no pack was
     * found.
     *
     * <p>A zip only counts as wrapped if it has neither pack.mcmeta nor an assets folder at the top.
     */
    public static String findRoot(Enumeration<? extends ZipEntry> entries) {
        String best = null;
        int bestDepth = Integer.MAX_VALUE;
        while (entries.hasMoreElements()) {
            String name = entries.nextElement().getName();
            if (name.equals("pack.mcmeta") || name.startsWith("assets/")) return "";
            int at = name.indexOf("/assets/");
            String root = null;
            if (at > 0) root = name.substring(0, at + 1);
            else if (name.endsWith("/pack.mcmeta")) root = name.substring(0, name.length() - "pack.mcmeta".length());
            if (root == null || root.startsWith("__MACOSX/")) continue;
            int depth = 0;
            for (int i = 0; i < root.length(); i++) if (root.charAt(i) == '/') depth++;
            if (depth < bestDepth) { best = root; bestDepth = depth; }
        }
        return best == null ? "" : best;
    }
}
