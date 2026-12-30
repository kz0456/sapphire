package dev.customcolors.cit;

import java.util.List;

/**
 * What a custom item rule can ask about an item stack.
 */
public interface CitFacts {
    int damage();

    /**
     * Returns the durability of the item, or 0 if it has none.
     */
    int maxDamage();

    int stackSize();

    /**
     * Returns every enchantment as {@code {id, level}}, including those stored in an enchanted book.
     */
    int[][] enchantments();

    /**
     * Returns every NBT value a path leads to as text.
     *
     * <p>{@code *} stands for all children of a compound or list.
     */
    List<String> nbt(String[] path);
}
