package dev.replay.v;

import dev.replay.adapter.SlotSink;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.entity.player.InventoryPlayer;
import net.minecraft.inventory.Container;
import net.minecraft.inventory.Slot;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.network.PacketBuffer;

/**
 * Finds the slots that changed since the last look.
 */
final class SlotReader {
  private static final int CURSOR = -1;

  private static final class Seen {
    ItemStack stack, copy;
    NBTTagCompound tag;
    int count, damage;

    boolean changed(ItemStack now) {
      if (now == stack && (now == null || now.stackSize == count && now.getItemDamage() == damage && now.getTagCompound() == tag)) return false;
      stack = now;
      count = now == null ? 0 : now.stackSize;
      damage = now == null ? 0 : now.getItemDamage();
      tag = now == null ? null : now.getTagCompound();
      if (ItemStack.areItemStacksEqual(copy, now)) return false;
      copy = ItemStack.copyItemStack(now);
      return true;
    }
  }

  private final Seen cursor = new Seen();
  private final List<Seen> own = new ArrayList<>(), window = new ArrayList<>();
  private Container open;

  void read(EntityPlayerSP player, boolean all, SlotSink out) {
    look(cursor, player.inventory.getItemStack(), CURSOR, all, out);
    Container inventory = player.inventoryContainer;
    for (int i = 0; i < inventory.inventorySlots.size(); i++) look(at(own, i), inventory.getSlot(i).getStack(), i, all, out);
    Container now = player.openContainer;
    if (now == inventory || now == null || now.windowId == 0) {
      // 0 = the creative list
      open = null;
      return;
    }
    if (now != open) window.clear();
    boolean fresh = all || now != open;
    open = now;
    for (int i = 0; i < now.inventorySlots.size(); i++) {
      Slot slot = now.getSlot(i);
      // one of the own slots
      if (slot.inventory instanceof InventoryPlayer) continue;
      look(at(window, i), slot.getStack(), SlotSink.container(now.windowId, i), fresh, out);
    }
  }

  private static Seen at(List<Seen> list, int index) {
    while (list.size() <= index) list.add(new Seen());
    return list.get(index);
  }

  private static void look(Seen seen, ItemStack stack, int slot, boolean all, SlotSink out) {
    if (seen.changed(stack) || all) out.slot(slot, bytes(stack));
  }

  static byte[] bytes(ItemStack stack) {
    if (stack == null) return new byte[0];
    ByteBuf buffer = Unpooled.buffer(32);
    new PacketBuffer(buffer).writeItemStackToBuffer(stack);
    byte[] bytes = new byte[buffer.readableBytes()];
    buffer.readBytes(bytes);
    return bytes;
  }
}
