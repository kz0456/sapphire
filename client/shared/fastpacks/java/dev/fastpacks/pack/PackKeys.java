package dev.fastpacks.pack;

import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Matches lists of packs while reading the key of each entry only once.
 *
 * <p>When scanning for packs, the game compares every file with every known pack by {@code toString}, which reads the
 * change time from the disk each time. This took 6 seconds with 250 packs. Uses no Minecraft classes.
 */
public final class PackKeys {
    private PackKeys() {}

    /**
     * Returns the key of each entry with its first position, like {@code indexOf}.
     */
    public static Map<String, Integer> index(List<?> entries) {
        Map<String, Integer> out = new HashMap<String, Integer>();
        for (int i = 0; i < entries.size(); i++) {
            String key = String.valueOf(entries.get(i));
            if (!out.containsKey(key)) out.put(key, i);
        }
        return out;
    }

    /**
     * Works like {@link List#removeAll} for entries that are equal if their keys are.
     */
    public static boolean removeAll(List<?> from, Collection<?> remove) {
        Set<String> keys = new HashSet<String>();
        for (Object o : remove) keys.add(String.valueOf(o));
        boolean changed = false;
        for (Iterator<?> it = from.iterator(); it.hasNext(); ) {
            if (keys.contains(String.valueOf(it.next()))) {
                it.remove();
                changed = true;
            }
        }
        return changed;
    }
}
