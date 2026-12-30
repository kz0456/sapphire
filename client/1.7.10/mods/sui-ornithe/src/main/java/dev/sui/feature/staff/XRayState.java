package dev.sui.feature.staff;

import net.minecraft.block.Block;
import net.minecraft.init.Blocks;

/**
 * The shared state of the X-Ray staff mod.
 *
 * <p>Read by the mixins on the terrain renderer, and kept up to date by StaffModeModule. While {@link #active} is false
 * nothing changes.
 */
public final class XRayState {
  /**
   * The ore categories, in the order of the "X-Ray blocks" toggles on the Staff Mode card.
   */
  public static final String[] NAMES = {"Diamond", "Emerald", "Gold", "Iron", "Lapis", "Redstone", "Coal", "Quartz", "Spawners", "Chests", "Lava"};
  public static final int LAVA = 10;

  /**
   * Whether X-Ray may run.
   */
  public static volatile boolean active;

  /**
   * The opacity of the ordinary terrain, 0.03 to 0.6.
   */
  public static volatile float opacity = 0.15f;

  /**
   * The categories that stay visible, one bit each.
   */
  public static volatile int mask = (1 << NAMES.length) - 1;

  private static volatile byte[] categoryOf;

  /**
   * Whether the block a meshing thread is working on is an ore forced into the translucent pass.
   */
  private static final ThreadLocal<boolean[]> FORCED = new ThreadLocal<boolean[]>() {
    @Override protected boolean[] initialValue() { return new boolean[1]; }
  };

  public static void setForced(boolean forced) {
    FORCED.get()[0] = forced;
  }

  public static boolean isForced() {
    return FORCED.get()[0];
  }

  private XRayState() {}

  /**
   * Returns the category of a block as an index into {@link #NAMES}, or -1.
   *
   * <p>Can be called from any thread.
   */
  public static int category(Block block) {
    if (block == null) return -1;
    byte[] table = categoryOf;
    if (table == null) table = build();
    int id = Block.getIdFromBlock(block);
    return id >= 0 && id < table.length ? table[id] : -1;
  }

  /**
   * Whether the block is an ore whose category is switched on.
   */
  public static boolean isOre(Block block) {
    int c = category(block);
    return c >= 0 && (mask & (1 << c)) != 0;
  }

  /**
   * Whether X-Ray is active and the block is an ore.
   *
   * <p>This is the cheap check used by the mesher.
   */
  public static boolean forced(Block block) {
    return active && isOre(block);
  }

  private static synchronized byte[] build() {
    byte[] table = categoryOf;
    if (table != null) return table;
    table = new byte[4096];
    for (int i = 0; i < table.length; i++) table[i] = -1;
    mark(table, Blocks.diamond_ore, 0);
    mark(table, Blocks.emerald_ore, 1);
    mark(table, Blocks.gold_ore, 2);
    mark(table, Blocks.iron_ore, 3);
    mark(table, Blocks.lapis_ore, 4);
    mark(table, Blocks.redstone_ore, 5);
    mark(table, Blocks.lit_redstone_ore, 5);
    mark(table, Blocks.coal_ore, 6);
    mark(table, Blocks.quartz_ore, 7);
    mark(table, Blocks.mob_spawner, 8);
    mark(table, Blocks.chest, 9);
    mark(table, Blocks.trapped_chest, 9);
    mark(table, Blocks.ender_chest, 9);
    mark(table, Blocks.lava, LAVA);
    mark(table, Blocks.flowing_lava, LAVA);
    categoryOf = table;
    return table;
  }

  private static void mark(byte[] table, Block block, int category) {
    int id = Block.getIdFromBlock(block);
    if (id >= 0 && id < table.length) table[id] = (byte) category;
  }
}
