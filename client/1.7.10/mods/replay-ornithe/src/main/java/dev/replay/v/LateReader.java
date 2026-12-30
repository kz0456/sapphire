package dev.replay.v;

import dev.replay.adapter.ColumnData;
import dev.replay.mixin.record.ChannelReader;
import dev.replay.mixin.record.ColumnsReader;
import dev.replay.mixin.record.ControllerReader;
import io.netty.channel.Channel;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityClientPlayerMP;
import net.minecraft.client.multiplayer.WorldClient;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.item.EntityItemFrame;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.network.play.server.S01PacketJoinGame;
import net.minecraft.network.play.server.S34PacketMaps;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.storage.ExtendedBlockStorage;
import net.minecraft.world.storage.MapData;

/**
 * Reads the state that a recorder started in the middle of a game cannot get from packets.
 */
final class LateReader {
  private static final int BLOCKS = 4096, HALF = 2048, SIDE = 128;

  private LateReader() {}

  static Channel channel() {
    EntityClientPlayerMP player = Minecraft.getMinecraft().thePlayer;
    return player == null ? null : ((ChannelReader) player.sendQueue.getNetworkManager()).record$channel();
  }

  static void missed(Consumer<byte[]> packets) throws IOException {
    Minecraft mc = Minecraft.getMinecraft();
    WorldClient world = mc.theWorld;
    EntityClientPlayerMP player = mc.thePlayer;
    packets.accept(PacketBytes.of(new S01PacketJoinGame(player.getEntityId(),
        ((ControllerReader) mc.playerController).record$currentGameType(), world.getWorldInfo().isHardcoreModeEnabled(),
        world.provider.dimensionId, world.difficultySetting, player.sendQueue.currentServerMaxPlayers,
        world.getWorldInfo().getTerrainType())));
    for (int id : maps(world, player)) {
      MapData map = (MapData) world.loadItemData(MapData.class, "map_" + id);
      if (map == null) continue;
      for (int x = 0; x < SIDE; x++) {
        byte[] column = new byte[SIDE + 3];
        column[1] = (byte) x;
        for (int y = 0; y < SIDE; y++) column[y + 3] = map.colors[y * SIDE + x];
        packets.accept(PacketBytes.of(new S34PacketMaps(id, column)));
      }
      packets.accept(PacketBytes.of(new S34PacketMaps(id, new byte[] {2, map.scale})));
    }
  }

  /**
   * Returns the ids of the maps that can be seen, or may be soon.
   */
  private static Set<Integer> maps(WorldClient world, EntityClientPlayerMP player) {
    List<ItemStack> items = new ArrayList<>();
    for (ItemStack item : player.inventory.mainInventory) items.add(item);
    for (Object e : world.loadedEntityList) {
      if (e instanceof EntityItemFrame) items.add(((EntityItemFrame) e).getDisplayedItem());
      else if (e instanceof EntityLivingBase) items.add(((EntityLivingBase) e).getHeldItem());
    }
    Set<Integer> ids = new HashSet<>();
    for (ItemStack item : items) if (item != null && item.getItem() == Items.filled_map) ids.add(item.getMetadata());
    return ids;
  }

  static List<int[]> columns() {
    List<int[]> all = new ArrayList<>();
    for (Chunk chunk : ((ColumnsReader) Minecraft.getMinecraft().theWorld.getChunkProvider()).record$chunks())
      all.add(new int[] {chunk.xPosition, chunk.zPosition});
    return all;
  }

  static ColumnData column(int x, int z) {
    WorldClient world = Minecraft.getMinecraft().theWorld;
    if (world == null) return null;
    Chunk chunk = world.getChunkProvider().provideChunk(x, z);
    if (chunk == null || chunk.isEmpty()) return null;
    int light = world.provider.dimensionId == 0 ? 2 : 1, add = 0;
    ColumnData column = new ColumnData();
    ExtendedBlockStorage[] sections = chunk.getBlockStorageArray();
    for (int i = 0; i < sections.length; i++) {
      if (sections[i] == null) continue;
      column.mask |= 1 << i;
      if (sections[i].getBlockMSBArray() != null) add |= 1 << i;
    }
    int count = Integer.bitCount(column.mask), n = 0, upper = count * (BLOCKS + HALF + light * HALF);
    column.mask |= add << 16;
    column.raw = new byte[upper + Integer.bitCount(add) * HALF + 256];
    for (ExtendedBlockStorage section : sections) {
      if (section == null) continue;
      System.arraycopy(section.getBlockLSBArray(), 0, column.raw, n * BLOCKS, BLOCKS);
      int at = count * BLOCKS + n * HALF;
      System.arraycopy(section.getMetadataArray().data, 0, column.raw, at, HALF);
      System.arraycopy(section.getBlocklightArray().data, 0, column.raw, at += count * HALF, HALF);
      if (light == 2 && section.getSkylightArray() != null)
        System.arraycopy(section.getSkylightArray().data, 0, column.raw, at + count * HALF, HALF);
      if (section.getBlockMSBArray() != null) {
        System.arraycopy(section.getBlockMSBArray().data, 0, column.raw, upper, HALF);
        upper += HALF;
      }
      n++;
    }
    System.arraycopy(chunk.getBiomeArray(), 0, column.raw, column.raw.length - 256, 256);
    return column;
  }
}
