package dev.fastpacks.pack;

import dev.sapphire.text.T;
import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * The text rules for folders on the pack screen, which are matching a search, the counts and the row to go back.
 *
 * <p>Uses no Minecraft classes.
 */
public final class FolderView {
    /**
     * The name of the row that returns to the parent folder.
     */
    public static final String BACK_NAME = "..";

    private static final Pattern FORMATTING = Pattern.compile("(?i)§[0-9A-FK-OR]");
    private static final Pattern NOT_KEPT = Pattern.compile("[^A-Za-z0-9.]");

    private FolderView() {}

    /**
     * Returns text in lower case without accents and with only letters, digits and dots.
     */
    public static String normalize(String s) {
        return NOT_KEPT.matcher(Normalizer.normalize(s, Normalizer.Form.NFD)).replaceAll("").toLowerCase(Locale.ROOT);
    }

    /**
     * Whether a word of the name of a row starts with the query.
     *
     * <p>Formatting codes are removed and both sides are normalized, so "faith" finds "! Faithful 32x.zip" and "fé" finds
     * "Fede". The caller shows every row if the box is empty.
     */
    public static boolean matches(String name, String query) {
        String q = normalize(query);
        for (String word : FORMATTING.matcher(name == null ? "" : name).replaceAll("").split(" ")) {
            if (normalize(word).startsWith(q)) return true;
        }
        return false;
    }

    /**
     * "1 Folder / 3 Packs": everything below the folder, plural for zero.
     */
    public static String countLabel(int folders, int packs) {
        return T.n(folders, "%d Folder / %d Folders") + " / " + T.n(packs, "%d Pack / %d Packs");
    }

    /**
     * Returns "Back to resourcepacks" for a folder at the top, or the name of the parent folder.
     */
    public static String backLabel(String folderPath) {
        int slash = folderPath.lastIndexOf('/');
        if (slash < 0) return T.f("Back to %s", "resourcepacks");
        String parent = folderPath.substring(0, slash);
        return T.f("Back to %s", parent.substring(parent.lastIndexOf('/') + 1));
    }
}
