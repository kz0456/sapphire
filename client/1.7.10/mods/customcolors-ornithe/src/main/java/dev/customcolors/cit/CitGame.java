package dev.customcolors.cit;

import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;

/**
 * What is different on 1.7.10.
 */
final class CitGame {
    private CitGame() {
    }

    /**
     * Returns the item with this full name, or null.
     */
    static Item item(String name) {
        return (Item) Item.itemRegistry.getObject(name);
    }

    static int maxDamage(ItemStack stack) {
        return stack.getMaxDurability();
    }
}
