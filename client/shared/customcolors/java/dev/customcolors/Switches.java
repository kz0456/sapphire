package dev.customcolors;

/**
 * The resource pack features controlled by Sapphire's video settings.
 */
public final class Switches {
    private Switches() {
    }

    /**
     * Whether to use colormaps, color.properties, sky and fog colors and light maps.
     */
    public static boolean colours() {
        return on("sapphire.customColors");
    }

    public static boolean randomMobs() {
        return on("sapphire.randomMobs");
    }

    public static boolean hdFonts() {
        return on("sapphire.hdFonts");
    }

    /**
     * Whether to use the looks of items and armor from the cit folder of a pack.
     */
    public static boolean customItems() {
        return on("sapphire.customItems");
    }

    private static boolean on(String property) {
        return !"false".equals(System.getProperty(property));
    }
}
