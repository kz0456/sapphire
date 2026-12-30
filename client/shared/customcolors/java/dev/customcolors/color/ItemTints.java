package dev.customcolors.color;

import java.util.Collection;
import net.minecraft.entity.EntityList;

/**
 * The colors of potions, water bottles and spawn eggs from color.properties.
 *
 * <p>A value of -1 keeps vanilla's color.
 */
public final class ItemTints {
    private ItemTints() {
    }

    public static int potion(int potionId) {
        int[] table = ColorLoader.current().potions;
        return potionId >= 0 && potionId < table.length ? table[potionId] : -1;
    }

    /**
     * Returns the color of a bottle without effects, which is water, awkward, mundane or thick.
     */
    public static int noEffect(Collection<?> effects) {
        if (effects != null && !effects.isEmpty()) {
            return -1;
        }
        return ColorLoader.current().potionWater;
    }

    /**
     * Returns the color of a spawn egg.
     *
     * <p>Pass 0 is the shell, and any other pass is the spots.
     */
    public static int egg(int entityId, int pass) {
        ColorSet s = ColorLoader.current();
        if (s.eggs.isEmpty()) {
            return -1;
        }
        String name = EntityList.getStringFromID(entityId);
        if (name == null) {
            return -1;
        }
        int[] pair = s.eggs.get(name);
        if (pair == null) {
            return -1;
        }
        return pair[pass == 0 ? 0 : 1];
    }
}
