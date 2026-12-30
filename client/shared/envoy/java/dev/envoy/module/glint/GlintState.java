package dev.envoy.module.glint;

import dev.envoy.SapphireHost;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;

public final class GlintState {
    public static final String SAPPHIRE_TAG = "sapphire";
    public static final String GLINT_KEY = "glint";

    private GlintState() { }

    public static boolean hasGlint(ItemStack stack) {
        NBTTagCompound sapphire = customData(stack);
        return !SapphireHost.isSapphire() && sapphire != null && sapphire.hasKey(GLINT_KEY);
    }

    public static int glintArgb(ItemStack stack) {
        NBTTagCompound sapphire = customData(stack);
        return sapphire == null ? 0 : sapphire.getInteger(GLINT_KEY);
    }

    private static NBTTagCompound customData(ItemStack stack) {
        if (stack == null || !stack.hasTagCompound()) return null;
        NBTTagCompound root = stack.getTagCompound();
        return root.hasKey(SAPPHIRE_TAG) ? root.getCompoundTag(SAPPHIRE_TAG) : null;
    }
}
