package dev.sui.hud.module;

import java.util.Arrays;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;

final class ArmourBreakAlert {
  private final int[] remaining, maximum;
  private int selected;
  EntityPlayer player;

  ArmourBreakAlert(int slots) {
    remaining = new int[slots];
    maximum = new int[slots];
    reset(null);
  }

  void reset(EntityPlayer player) {
    this.player = player;
    Arrays.fill(remaining, -1);
    selected = -1;
  }

  boolean crossed(int slot, ItemStack stack, int selectedSlot, float threshold) {
    if (stack == null || stack.stackSize <= 0 || !stack.isItemStackDamageable()) {
      remaining[slot] = -1;
      return false;
    }
    int max = ArmourPlatform.maxDamage(stack);
    int left = max - Math.max(0, ArmourPlatform.damage(stack));
    int previous = remaining[slot];
    int previousMaximum = maximum[slot];
    remaining[slot] = left;
    maximum[slot] = max;
    if (slot == 0 && selected != selectedSlot) {
      selected = selectedSlot;
      return false;
    }
    return previous != -1 && previousMaximum == max && previous / (float) max >= threshold && left / (float) max < threshold;
  }
}
