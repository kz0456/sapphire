package dev.replay.v;

import dev.replay.adapter.ColumnData;
import dev.replay.mixin.record.ChannelReader;
import dev.replay.mixin.record.ColumnsReader;
import io.netty.channel.Channel;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.client.multiplayer.WorldClient;
import net.minecraft.entity.Entity;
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
  private static final int BLOCKS = 8192, LIGHT = 2048, SIDE = 128;

  private LateReader() {}

  static Channel channel() {
    EntityPlayerSP player = Minecraft.getMinecraft().thePlayer;
    return player == null ? null : ((ChannelReader) player.sendQueue.getNetworkManager()).record$channel();
  }

  static void missed(Consumer<byte[]> packets) throws IOException {
    Minecraft mc = Minecraft.getMinecraft();
    WorldClient world = mc.theWorld;
    EntityPlayerSP player = mc.thePlayer;
    packets.accept(PacketBytes.of(new S01PacketJoinGame(player.getEntityId(), mc.playerController.getCurrentGameType(),
        world.getWorldInfo().isHardcoreModeEnabled(), world.provider.getDimensionId(), world.getDifficulty(),
        player.sendQueue.currentServerMaxPlayers, world.getWorldInfo().getTerrainType(), player.hasReducedDebug())));
    for (int id : maps(world, player)) {
      MapData map = (MapData) world.loadItemData(MapData.class, "map_" + id);
      if (map != null)
        packets.accept(PacketBytes.of(new S34PacketMaps(id, map.scale, map.mapDecorations.values(), map.colors, 0, 0, SIDE, SIDE)));
    }
  }

  /**
   * Returns the ids of the maps that can be seen, or may be soon.
   */
  private static Set<Integer> maps(WorldClient world, EntityPlayerSP player) {
    List<ItemStack> items = new ArrayList<>();
    for (ItemStack item : player.inventory.mainInventory) items.add(item);
    for (Entity e : world.loadedEntityList) {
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
    boolean sky = world.provider.getDimensionId() == 0;
    ColumnData column = new ColumnData();
    ExtendedBlockStorage[] sections = chunk.getBlockStorageArray();
    for (int i = 0; i < sections.length; i++) if (sections[i] != null) column.mask |= 1 << i;
    int count = Integer.bitCount(column.mask), n = 0;
    column.raw = new byte[count * (BLOCKS + (sky ? 2 : 1) * LIGHT) + 256];
    ByteBuffer blocks = ByteBuffer.wrap(column.raw).order(ByteOrder.LITTLE_ENDIAN);
    for (ExtendedBlockStorage section : sections) {
      if (section == null) continue;
      blocks.position(n * BLOCKS);
      blocks.asCharBuffer().put(section.getData());
      System.arraycopy(section.getBlocklightArray().getData(), 0, column.raw, count * BLOCKS + n * LIGHT, LIGHT);
      if (sky && section.getSkylightArray() != null)
        System.arraycopy(section.getSkylightArray().getData(), 0, column.raw, count * (BLOCKS + LIGHT) + n * LIGHT, LIGHT);
      n++;
    }
    System.arraycopy(chunk.getBiomeArray(), 0, column.raw, column.raw.length - 256, 256);
    return column;
  }
}
