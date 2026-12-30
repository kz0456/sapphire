package dev.customcolors.color;

import dev.customcolors.core.Palette;
import java.util.Collections;
import java.util.Map;

/**
 * The colors provided by the current packs.
 *
 * <p>This is replaced as a whole with every resource reload.
 */
public final class ColorSet {
    public static final ColorSet NONE = new ColorSet();

    Palette water;
    Palette swampGrass;
    Palette swampFoliage;
    Palette pine;
    Palette birch;
    Palette lavaDrop;
    Palette mycelium;
    Palette xpOrb;
    Palette sky;
    Palette fog;
    Palette underwater;
    Palette underlava;

    /**
     * The color of redstone wire per power level from 0 to 15.
     */
    int[] redstone;

    /**
     * The color of a stem per growth stage from 0 to 7.
     */
    int[] pumpkinStem;
    int[] melonStem;

    /**
     * The color of the liquid per potion ID, where -1 means vanilla.
     */
    int[] potions = new int[0];
    int potionWater = -1;
    Map<String, int[]> eggs = Collections.emptyMap();
    int lilyPad = -1;

    /**
     * Returns the number of colormaps, for the summary.
     */
    int colormapCount() {
        Object[] all = {water, swampGrass, swampFoliage, pine, birch, lavaDrop, mycelium, xpOrb, sky, fog,
            underwater, underlava, redstone, pumpkinStem, melonStem};
        int n = 0;
        for (Object o : all) {
            if (o != null) {
                n++;
            }
        }
        return n;
    }

    int propertyCount() {
        int n = eggs.size() + (potionWater >= 0 ? 1 : 0) + (lilyPad >= 0 ? 1 : 0);
        for (int p : potions) {
            if (p >= 0) {
                n++;
            }
        }
        return n;
    }
}
