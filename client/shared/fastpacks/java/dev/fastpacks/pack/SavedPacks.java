package dev.fastpacks.pack;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Chooses the selected packs at startup.
 *
 * <p>Vanilla only finds a saved pack by its exact name. A pack that was moved to another folder, or was saved by another
 * client under its file name, is searched by its file name in every folder instead. Uses no Minecraft classes.
 */
public final class SavedPacks {
    public interface Names<E> { String of(E entry); }
    public interface Compatible { boolean allows(String saved, File pack, String name); }

    private SavedPacks() {}

    /**
     * @param saved The names from options.txt, with the highest priority last as in vanilla.
     * @param all Every pack the game found, named by {@code names}.
     * @param chosen The packs vanilla found by exact name, with its own rules already applied.
     * @return The packs to use in the saved order.
     */
    public static <E> List<E> select(File root, List<String> saved, List<E> all, Names<E> names, List<E> chosen, Compatible compatible) {
        Map<String, E> byName = new HashMap<String, E>();
        for (E e : all) { String n = names.of(e); if (n != null && !byName.containsKey(n)) byName.put(n, e); }
        List<E> out = new ArrayList<E>();
        for (String s : saved) {
            E exact = byName.get(s);
            if (exact != null) {
                if (chosen.contains(exact) && !out.contains(exact)) out.add(exact);
                continue;
            }
            File moved = NestedPacks.find(root, s);
            if (moved == null) continue;
            String name = NestedPacks.savedName(root, moved);
            E e = byName.get(name);
            if (e != null && !out.contains(e) && compatible.allows(s, moved, name)) out.add(e);
        }
        return out;
    }
}
