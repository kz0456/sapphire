package dev.bakeplus;

/**
 * The settings of BakePlus.
 *
 * <p>This is intentionally tiny, as another mod on the client can also change these fields while the game runs.
 */
public final class BakePlusConfig {
    public static boolean staticEndPortals = true;
    public static boolean staticBeacons = true;
    public static boolean staticEnchantingTables = true;
    public static boolean staticMobSpawners = true;

    private BakePlusConfig() {
    }
}
