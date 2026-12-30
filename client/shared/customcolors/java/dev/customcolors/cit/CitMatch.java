package dev.customcolors.cit;

import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;

/**
 * The rules a stack matched, and what it looked like at the time.
 */
public final class CitMatch {
    /**
     * The ticks after which data that changed inside the same tag is noticed.
     */
    private static final int RECHECK_TICKS = 20;

    CitLook item;
    CitLook worn;
    private int load = -1;
    private int tick;
    private Item type;
    private NBTTagCompound tag;
    private int damage;
    private int size;

    boolean stillFits(ItemStack stack) {
        return load == Cit.loads && Cit.ticks - tick < RECHECK_TICKS && type == stack.getItem()
            && tag == stack.getTagCompound() && damage == stack.getMetadata() && size == stack.stackSize;
    }

    void remember(ItemStack stack) {
        load = Cit.loads;
        tick = Cit.ticks;
        type = stack.getItem();
        tag = stack.getTagCompound();
        damage = stack.getMetadata();
        size = stack.stackSize;
    }
}
