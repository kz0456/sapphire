package dev.sui.feature.hideblocks;

import dev.sui.Sui;
import dev.sui.feature.FeatureModule;
import dev.sui.feature.Features;
import net.minecraft.block.Block;
import net.minecraft.block.BlockLiquid;

/**
 * Hides blocks for the "Hide foliage" setting.
 *
 * <p>The blocks can still be stood on, bumped into and broken. Only blocks that can be walked through are ever hidden, so
 * this cannot be used to look through walls.
 *
 * <p>Has no card. The name stays for the mixins and old configs.
 */
public final class HideBlocksModule extends FeatureModule implements Features.Synced {
  /**
   * The blocks hidden by the "Hide foliage" setting.
   */
  private static final String[] FOLIAGE = {"tallgrass", "deadbush", "yellow_flower", "red_flower", "double_plant", "brown_mushroom", "red_mushroom", "vine"};

  private static volatile boolean[] hidden = new boolean[4096];
  private String applied = "";

  public HideBlocksModule() {
    super("Hide Blocks", false);
  }

  @Override public String category() { return "VISUALS"; }

  @Override public boolean visible() { return false; }

  public static boolean hides(Block block) {
    int id = Block.getIdFromBlock(block);
    return id >= 0 && id < 4096 && hidden[id];
  }

  /**
   * Whether a full block may be hidden, in which case the faces next to it have to be drawn.
   */
  public static boolean anySolid() { return false; }

  /**
   * Applies a changed setting.
   *
   * <p>Invoked every tick.
   */
  @Override public void sync() {
    try {
      // the Vulkan renderer has its own chunk scheduling and reads Sapphire's settings from these
      System.setProperty("sapphire.chunkPace", Integer.toString(dev.sui.config.GlobalOptions.chunkPace));
      System.setProperty("sapphire.recording", Boolean.toString(dev.sui.config.GlobalOptions.highFpsRecording));
      boolean foliage = dev.sui.config.GlobalOptions.hideFoliage;
      String signature = String.valueOf(foliage);
      if (signature.equals(applied)) return;
      boolean first = applied.isEmpty();
      applied = signature;
      boolean[] table = new boolean[4096];
      if (foliage) for (String name : FOLIAGE) mark(table, Block.getBlockFromName("minecraft:" + name));
      boolean any = false;
      for (boolean value : table) any |= value;
      boolean wasAny = false;
      for (boolean value : hidden) wasAny |= value;
      hidden = table;
      if (!(first && !any) && (any || wasAny) && mc.renderGlobal != null && mc.theWorld != null) mc.renderGlobal.loadRenderers();
    } catch (Throwable error) {
      Sui.reportOnce("hide blocks", error);
    }
  }

  private static void mark(boolean[] table, Block block) {
    if (block == null || block instanceof BlockLiquid) return;
    int id = Block.getIdFromBlock(block);
    if (id > 0 && id < 4096) table[id] = true;
  }

  public static HideBlocksModule get() { return Features.get(HideBlocksModule.class); }
}
