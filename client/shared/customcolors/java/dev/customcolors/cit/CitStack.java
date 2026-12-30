package dev.customcolors.cit;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTBase;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.nbt.NBTTagString;

/**
 * Reads what custom item rules ask for from a real stack.
 */
final class CitStack implements CitFacts {
    private static final int COMPOUND = 10;

    private final ItemStack stack;
    private int[][] enchantments;

    CitStack(ItemStack stack) {
        this.stack = stack;
    }

    @Override
    public int damage() {
        return stack.getMetadata();
    }

    @Override
    public int maxDamage() {
        return CitGame.maxDamage(stack);
    }

    @Override
    public int stackSize() {
        return stack.stackSize;
    }

    @Override
    public int[][] enchantments() {
        if (enchantments == null) {
            List<int[]> out = new ArrayList<int[]>();
            NBTTagCompound tag = stack.getTagCompound();
            if (tag != null) {
                addEnchantments(tag.getTagList("ench", COMPOUND), out);
                addEnchantments(tag.getTagList("StoredEnchantments", COMPOUND), out);
            }
            enchantments = out.toArray(new int[0][]);
        }
        return enchantments;
    }

    private static void addEnchantments(NBTTagList list, List<int[]> out) {
        for (int i = 0; i < list.tagCount(); i++) {
            NBTTagCompound one = list.getCompoundTagAt(i);
            out.add(new int[] {one.getShort("id"), one.getShort("lvl")});
        }
    }

    @Override
    public List<String> nbt(String[] path) {
        List<String> out = new ArrayList<String>(2);
        NBTTagCompound tag = stack.getTagCompound();
        if (tag != null) {
            walk(tag, path, 0, out);
        }
        return out;
    }

    private static void walk(NBTBase tag, String[] path, int at, List<String> out) {
        if (tag == null) {
            return;
        }
        if (at == path.length) {
            out.add(text(tag));
            return;
        }
        String step = path[at];
        if (tag instanceof NBTTagCompound) {
            NBTTagCompound compound = (NBTTagCompound) tag;
            if ("*".equals(step)) {
                for (Object key : compound.getKeySet()) {
                    walk(compound.getTag((String) key), path, at + 1, out);
                }
            } else {
                walk(compound.getTag(step), path, at + 1, out);
            }
        } else if (tag instanceof NBTTagList) {
            NBTTagList list = (NBTTagList) tag;
            if ("count".equals(step) && at + 1 == path.length) {
                out.add(Integer.toString(list.tagCount()));
            } else if ("*".equals(step)) {
                for (int i = 0; i < list.tagCount(); i++) {
                    walk(element(list, i), path, at + 1, out);
                }
            } else {
                int index = index(step);
                if (index >= 0 && index < list.tagCount()) {
                    walk(element(list, index), path, at + 1, out);
                }
            }
        }
    }

    /**
     * Returns an element of a list.
     *
     * <p>Item data only has lists of compounds and of texts.
     */
    private static NBTBase element(NBTTagList list, int index) {
        return list.getTagType() == COMPOUND ? list.getCompoundTagAt(index) : new NBTTagString(list.getStringTagAt(index));
    }

    private static int index(String step) {
        try {
            return Integer.parseInt(step);
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    /**
     * Returns the value of a tag as text.
     *
     * <p>Numbers leave out the letter for their type.
     */
    private static String text(NBTBase tag) {
        if (tag instanceof NBTTagString) {
            return ((NBTTagString) tag).getString();
        }
        String value = tag.toString();
        int type = tag.getId();
        boolean lettered = type == 1 || type == 2 || type == 4 || type == 5 || type == 6;
        return lettered && !Character.isDigit(value.charAt(value.length() - 1)) ? value.substring(0, value.length() - 1) : value;
    }
}
