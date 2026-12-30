package dev.fastpacks.pack;

import java.io.File;
import java.io.IOException;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Finds folders of packs on disk.
 *
 * <p>Vanilla only lists the packs at the top of resourcepacks. Here, any other directory is a folder, and the packs in it
 * are listed at any depth. As in vanilla, a pack is a file ending in ".zip" or a directory with a pack.mcmeta file.
 * Uses no Minecraft classes.
 */
public final class NestedPacks {
    /**
     * The depth up to which folders are followed.
     *
     * <p>This only stops a link that points back up the tree.
     */
    public static final int MAX_DEPTH = 64;

    /**
     * The order in which Windows lists files, which keeps it the same on every system.
     */
    public static final Comparator<String> NAME_ORDER = new Comparator<String>() {
        @Override public int compare(String a, String b) {
            int n = Math.min(a.length(), b.length());
            for (int i = 0; i < n; i++) {
                char x = Character.toUpperCase(a.charAt(i)), y = Character.toUpperCase(b.charAt(i));
                if (x != y) return x - y;
            }
            return a.length() - b.length();
        }
    };

    private NestedPacks() {}

    public static boolean isPackDirectory(File dir) {
        return new File(dir, "pack.mcmeta").isFile();
    }

    /**
     * Whether this is a pack by vanilla's rule, which is a ".zip" file or a directory with a pack.mcmeta file.
     */
    public static boolean isPack(File f) {
        return f.isFile() ? f.getName().endsWith(".zip") : f.isDirectory() && isPackDirectory(f);
    }

    /**
     * Whether this is a directory that is not a pack.
     */
    public static boolean isFolder(File f) {
        return f.isDirectory() && !isPackDirectory(f);
    }

    /**
     * Returns the children of a directory in the order they are listed. Empty if it cannot be read.
     */
    public static File[] children(File dir) {
        File[] files = dir == null ? null : dir.listFiles();
        if (files == null) return new File[0];
        Arrays.sort(files, new Comparator<File>() {
            @Override public int compare(File a, File b) { return NAME_ORDER.compare(a.getName(), b.getName()); }
        });
        return files;
    }

    /**
     * Add every pack inside the folders of {@code root} to {@code out}.
     *
     * <p>The caller handles the packs at the top.
     */
    public static void collect(File root, List<File> out) {
        Set<String> seen = new HashSet<String>();
        enter(root, seen);
        for (File child : children(root)) {
            if (isFolder(child)) collectFolder(child, out, 1, seen);
        }
    }

    private static void collectFolder(File folder, List<File> out, int depth, Set<String> seen) {
        if (depth > MAX_DEPTH || !enter(folder, seen)) return;
        File[] children = children(folder);
        for (File child : children) if (isPack(child)) out.add(child);
        for (File child : children) if (isFolder(child)) collectFolder(child, out, depth + 1, seen);
    }

    /**
     * Returns false if this directory was already visited through a link back up the tree.
     */
    public static boolean enter(File dir, Set<String> seen) {
        // toRealPath follows links and junctions on Windows too, unlike getCanonicalPath
        String key;
        try { key = dir.toPath().toRealPath().toString(); } catch (IOException | RuntimeException e) { key = dir.getAbsolutePath(); }
        return seen.add(key);
    }

    /**
     * Returns "folder/Pack.zip" for a pack in a folder, or null for one at the top or outside the root.
     */
    public static String nestedName(File root, File pack) {
        try {
            Path rel = root.toPath().relativize(pack.toPath());
            if (rel.getNameCount() > 1 && !rel.startsWith("..")) return rel.toString().replace('\\', '/');
        } catch (Exception ignored) {
        }
        return null;
    }

    /**
     * Returns the name a pack is saved under in options.txt, which is its path below the root.
     */
    public static String savedName(File root, File pack) {
        String nested = nestedName(root, pack);
        return nested != null ? nested : pack.getName();
    }

    /**
     * Finds a saved pack by its file name when it is no longer where its name says.
     *
     * <p>This happens when a pack was moved to another folder, or if the name was saved by a client that only keeps the
     * file name. The packs of each folder are checked before its subfolders, and the first match is used. A "file/" at
     * the start is ignored. Returns null if no pack has that name.
     */
    public static File find(File root, String saved) {
        if (root == null || saved == null) return null;
        String name = saved.startsWith("file/") ? saved.substring(5) : saved;
        int slash = name.lastIndexOf('/');
        if (slash >= 0) name = name.substring(slash + 1);
        if (name.isEmpty()) return null;
        return findIn(root, name, 0, new HashSet<String>());
    }

    private static File findIn(File dir, String name, int depth, Set<String> seen) {
        if (depth > MAX_DEPTH || !enter(dir, seen)) return null;
        File[] children = children(dir);
        for (File child : children) if (child.getName().equals(name) && isPack(child)) return child;
        for (File child : children) {
            if (!isFolder(child)) continue;
            File found = findIn(child, name, depth + 1, seen);
            if (found != null) return found;
        }
        return null;
    }
}
