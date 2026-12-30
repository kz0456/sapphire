package dev.customcolors.cit;

import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ResourceLocation;

/**
 * The game calls that 1.8.9 names differently.
 */
final class CitGame {
    private CitGame() {
    }

    /**
     * Returns the item with this full name, or null.
     */
    static Item item(String name) {
        return Item.itemRegistry.getObject(new ResourceLocation(name));
    }

    static int maxDamage(ItemStack stack) {
        return stack.getMaxDamage();
    }
}
