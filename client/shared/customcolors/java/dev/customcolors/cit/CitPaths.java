package dev.customcolors.cit;

/**
 * Resolves the files a custom item rule names to paths in the {@code minecraft} namespace.
 */
public final class CitPaths {
    private CitPaths() {
    }

    /**
     * Returns the image a rule names.
     *
     * <p>It is next to the rule unless the value starts at the root of a pack, and always ends in {@code .png}.
     */
    public static String texture(String value, String rule) {
        return withEnding(place(value, rule, true), ".png");
    }

    /**
     * Returns the model a rule names.
     *
     * <p>{@code item/x} and {@code block/x} are in the game's own model folders.
     */
    public static String model(String value, String rule) {
        String v = clean(value);
        if (v.startsWith("item/") || v.startsWith("block/")) {
            return withEnding("models/" + v, ".json");
        }
        return withEnding(place(value, rule, true), ".json");
    }

    /**
     * Returns the parent a model file names.
     *
     * <p>Built-in models keep their name.
     */
    public static String parent(String value, String model) {
        String v = clean(value);
        if (v.startsWith("builtin/")) {
            return v;
        }
        String path = place(v, model, false);
        return withEnding(path.equals(v) && !rooted(v) ? "models/" + v : path, ".json");
    }

    /**
     * Returns the sprite a model file names, such as {@code items/x}, {@code ./x} or {@code mcpatcher/cit/x}.
     *
     * <p>References such as {@code #layer0} are kept.
     */
    public static String modelSprite(String value, String model) {
        return value.startsWith("#") ? value : sprite(place(value, model, false));
    }

    /**
     * Returns the atlas name of an image file, which has no extension and no {@code textures/} at its start.
     */
    public static String sprite(String file) {
        String name = file.endsWith(".png") ? file.substring(0, file.length() - 4) : file;
        return name.startsWith("textures/") ? name.substring(9) : name;
    }

    /**
     * Returns the image file of an atlas name created by {@link #sprite}.
     */
    public static String spriteFile(String sprite) {
        return (rooted(sprite) ? sprite : "textures/" + sprite) + ".png";
    }

    /**
     * Returns the last part of a path without its extension.
     */
    public static String name(String path) {
        String name = path.substring(path.lastIndexOf('/') + 1);
        name = name.substring(name.indexOf(':') + 1);
        int dot = name.lastIndexOf('.');
        return dot < 0 ? name : name.substring(0, dot);
    }

    private static boolean rooted(String path) {
        return path.startsWith("mcpatcher/") || path.startsWith("optifine/");
    }

    private static String clean(String value) {
        String v = value.trim().replace('\\', '/');
        if (v.startsWith("minecraft:")) v = v.substring(10);
        return v.startsWith("assets/minecraft/") ? v.substring(17) : v;
    }

    private static String place(String value, String owner, boolean beside) {
        String v = clean(value);
        String folder = owner.substring(0, owner.lastIndexOf('/') + 1);
        if (v.startsWith("./")) {
            return folder + v.substring(2);
        }
        if (v.startsWith("~/") || v.startsWith("/")) {
            return owner.substring(0, owner.indexOf('/') + 1) + v.substring(v.indexOf('/') + 1);
        }
        if (!beside || rooted(v) || v.startsWith("textures/")) {
            return v;
        }
        return folder + v;
    }

    private static String withEnding(String path, String ending) {
        return path.endsWith(ending) ? path : path + ending;
    }
}
