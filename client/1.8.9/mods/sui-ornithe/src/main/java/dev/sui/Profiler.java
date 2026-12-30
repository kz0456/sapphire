package dev.sui;

import dev.sapphire.text.T;
import dev.sui.ProfilerReport.SceneSample;
import java.io.File;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.Map;
import net.minecraft.block.Block;
import net.minecraft.block.state.IBlockState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ChunkProviderClient;
import net.minecraft.client.multiplayer.WorldClient;
import net.minecraft.init.Blocks;
import net.minecraft.util.ChatComponentText;
import net.minecraft.world.WorldType;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.EmptyChunk;
import net.minecraft.world.chunk.IChunkProvider;
import net.minecraft.world.chunk.storage.ExtendedBlockStorage;

/**
 * Records where the game thread spends its time.
 *
 * <p>While on, a background thread samples the stack of the game thread every few milliseconds and the game loop records
 * frame times. Turning it off writes a report to config/sapphire-profile-*.txt.
 */
public final class Profiler {
  private static long lastFrame, lastScene;
  private static int renderedTilesSinceScene;

  public enum GpuPhase {
    FRAME("whole frame"), SKY("sky"), CLOUDS("clouds"), TERRAIN_SOLID("terrain solid"),
    TERRAIN_CUTOUT("terrain cutout"), TERRAIN_TRANSLUCENT("terrain translucent"), TILE_ENTITIES("tile entities"),
    ENTITIES("entities"), PARTICLES("particles"), WEATHER("weather"), HAND("hand / held item"),
    BLOCK_OUTLINE("block outline"), HUD("HUD"), SCREEN("GUI screen"), BLUR("motion blur"), POST("post-processing");
    final String label;
    GpuPhase(String label) { this.label = label; }
  }

  /**
   * Different phases can overlap, but a second begin for the same phase replaces an
   * abandoned span. One slot per phase is sufficient even for nested rendering.
   */
  private static final class ActiveGpu {
    boolean open;
    long cpu;
  }

  private static final ActiveGpu[] gpuActive = new ActiveGpu[GpuPhase.values().length];
  static {
    for (int i = 0; i < gpuActive.length; i++) gpuActive[i] = new ActiveGpu();
  }

  private static long gpuFrame;

  /**
   * The renderer's {@code Native.gpuTime()}, which is the total time the GPU spent on whole frames.
   *
   * <p>There are no GPU times for single phases.
   */
  private static java.lang.reflect.Method vulkanGpuTime;
  private static long lastGpuRead;

  private Profiler() {}

  public static boolean running() {
    return ProfilerReport.current() != null;
  }

  private static boolean wasDown;

  /**
   * Toggles the profiler when its key goes down.
   *
   * <p>Reads the keyboard directly, so it works whatever other binding shares the key. The keyboard cannot be asked for a
   * character key (code 256 and up), which uses {@code bindingDown} instead.
   */
  public static void poll(int keyCode, boolean bindingDown) {
    boolean down = keyCode != 0 && Minecraft.getMinecraft().currentScreen == null
        && (keyCode < 0 ? org.lwjgl.input.Mouse.isButtonDown(keyCode + 100) : keyCode < 256 ? org.lwjgl.input.Keyboard.isKeyDown(keyCode) : bindingDown);
    if (down && !wasDown) toggle();
    wasDown = down;
  }

  /**
   * Draws a small red label at the top of the screen while a profile is being recorded.
   */
  public static void indicator() {
    ProfilerReport report = ProfilerReport.current();
    if (report == null) return;
    Minecraft mc = Minecraft.getMinecraft();
    String text = T.f("PROFILING %ds - press the key again to save", (System.nanoTime() - report.startNanos) / 1_000_000_000L);
    net.minecraft.client.gui.ScaledResolution res = new net.minecraft.client.gui.ScaledResolution(mc);
    mc.fontRendererObj.drawStringWithShadow(text, (res.getScaledWidth() - mc.fontRendererObj.getStringWidth(text)) / 2f, 4, 0xFFFF4D6D);
  }

  public static void toggle() {
    if (running()) stop();
    else start();
  }

  private static void start() {
    renderedTilesSinceScene = 0;
    lastScene = lastFrame = 0;
    for (ActiveGpu active : gpuActive) active.open = false;
    gpuFrame = 0;
    vulkanGpuTime = vulkanGpuClock();
    lastGpuRead = 0;
    ProfilerReport.start();
    say(T.t("Profiler ON - play normally, press the key again to stop and save the report."));
  }

  /**
   * Invoked at the next loop boundary, including menus and frames with a hidden HUD.
   */
  public static void frame() {
    ProfilerReport.Result result;
    while ((result = ProfilerReport.pollResult()) != null) {
      if (result.error == null) say(T.f("Profiler saved: config/%s", result.name));
      else saveError(result.error);
    }
    ProfilerReport report = ProfilerReport.current();
    if (report == null) return;
    gpuFrame++;
    long now = System.nanoTime();
    if (lastFrame != 0) {
      report.recordFrame(lastFrame, now);
    }
    lastFrame = now;
    if (now - lastScene >= 1_000_000_000L) {
      lastScene = now;
      SceneSample scene = readScene(now);
      if (scene != null) report.sceneSamples.add(scene);
    }
    if (vulkanGpuTime != null && now - lastGpuRead >= 100_000_000L) {
      lastGpuRead = now;
      try {
        long gpu = (Long) vulkanGpuTime.invoke(null);
        report.vulkanGpu.add(new long[] {now, gpu, report.frameCount()});
      } catch (Throwable error) {
        vulkanGpuTime = null;
      }
    }
  }

  /**
   * Returns the renderer's total GPU time, or null if the graphics card has no timestamps.
   */
  private static java.lang.reflect.Method vulkanGpuClock() {
    try {
      Class<?> natives = Class.forName("yt.ren.astatine.Native");
      if (!Boolean.TRUE.equals(natives.getMethod("gpuTimestamps").invoke(null))) return null;
      java.lang.reflect.Method time = natives.getMethod("gpuTime");
      time.invoke(null);
      return time;
    } catch (Throwable unavailable) {
      return null;
    }
  }

  /**
   * Starts timing a phase. Different phases can overlap.
   */
  public static void gpuBegin(GpuPhase phase) {
    if (!running() || phase == null) return;
    if (phase == GpuPhase.TILE_ENTITIES) renderedTilesSinceScene++;
    ActiveGpu active = gpuActive[phase.ordinal()];
    active.open = true;
    active.cpu = System.nanoTime();
  }

  /**
   * Starts a phase unless it is already open.
   *
   * <p>Many small calls, such as every block entity, then count as one span.
   */
  public static void gpuBeginOnce(GpuPhase phase) {
    if (!running() || phase == null) return;
    if (gpuActive[phase.ordinal()].open) {
      if (phase == GpuPhase.TILE_ENTITIES) renderedTilesSinceScene++;
      return;
    }
    gpuBegin(phase);
  }

  public static void gpuEnd(GpuPhase phase) {
    ProfilerReport report = ProfilerReport.current();
    if (report == null || phase == null) return;
    ActiveGpu active = gpuActive[phase.ordinal()];
    if (!active.open) return;
    active.open = false;
    long now = System.nanoTime();
    report.addPhase(phase, gpuFrame, now, now - active.cpu);
  }

  private static void stop() {
    ProfilerReport report = ProfilerReport.current();
    report.stop();
    try {
      if (report.sceneSamples.isEmpty()) report.fallbackScene = readScene(System.nanoTime());
      scene(report);
      report.save(new File(Minecraft.getMinecraft().mcDataDir, "config"));
    } catch (Throwable error) {
      saveError(error);
    }
  }

  private static void saveError(Throwable error) {
    Sui.reportOnce("profiler report", error);
    say(T.f("Profiler could not write the report: %s", error));
  }

  private static SceneSample readScene(long now) {
    try {
      Minecraft mc=Minecraft.getMinecraft(); SceneSample s=new SceneSample(); s.stamp=now; s.width=mc.displayWidth; s.height=mc.displayHeight;
      s.distance=mc.gameSettings.renderDistanceChunks; s.maxFps=mc.gameSettings.limitFramerate; s.particleSetting=mc.gameSettings.particleSetting;
      if(mc.theWorld!=null){s.entities=mc.theWorld.loadedEntityList.size();s.tiles=mc.theWorld.loadedTileEntityList.size();s.loadedChunks=mc.theWorld.getChunkProvider().getLoadedChunkCount();}
      if(mc.renderGlobal!=null){s.renderedEntities=number(mc.renderGlobal.getDebugInfoEntities(),0);s.chunks=number(mc.renderGlobal.getDebugInfoRenders(),0);}
      if(mc.effectRenderer!=null)s.particles=number(mc.effectRenderer.getStatistics(),0);
      try { Class<?> c=Class.forName("dev.motionblur.MotionBlurSettings"); s.blur=c.getField("enabled").getBoolean(null)+" / level "+c.getField("level").getInt(null); } catch(Throwable ignored){}
      s.renderedTiles=renderedTilesSinceScene; renderedTilesSinceScene=0;
      
      return s;
    } catch(Throwable ignored){return null;}
  }

  private static int number(String text,int fallback){ if(text==null)return fallback; java.util.regex.Matcher m=java.util.regex.Pattern.compile("[0-9]+").matcher(text); return m.find()?Integer.parseInt(m.group()):fallback; }

  /**
   * Reports what is around the player when the profile stops: entities, block entities and the most common blocks.
   */
  private static void scene(ProfilerReport report) {
    try {
      Minecraft mc = Minecraft.getMinecraft();
      if (mc.theWorld == null || mc.thePlayer == null) return;
      report.renderer = mc.renderGlobal.getDebugInfoRenders() + " | " + mc.renderGlobal.getDebugInfoEntities();
      report.entityCount = mc.theWorld.loadedEntityList.size();
      report.tileCount = mc.theWorld.loadedTileEntityList.size();
      for (net.minecraft.entity.Entity e : new ArrayList<>(mc.theWorld.loadedEntityList)) {
        String name = net.minecraft.entity.EntityList.getEntityString(e);
        ProfilerReport.addCount(report.entities, name == null ? e.getName() : name, 1);
      }
      for (net.minecraft.tileentity.TileEntity t : new ArrayList<>(mc.theWorld.loadedTileEntityList)) {
        Block block = t.getBlockType();
        ProfilerReport.addCount(report.tiles, block == null ? "?" : String.valueOf(Block.blockRegistry.getNameForObject(block)), 1);
      }
      Map<Block, int[]> counts = new IdentityHashMap<>();
      int px = (int) mc.thePlayer.posX, py = (int) mc.thePlayer.posY, pz = (int) mc.thePlayer.posZ;
      if (!countSections(mc.theWorld, px, py, pz, counts)) {
        net.minecraft.util.BlockPos.MutableBlockPos pos = new net.minecraft.util.BlockPos.MutableBlockPos();
        for (int x = px - 32; x <= px + 32; x++)
          for (int z = pz - 32; z <= pz + 32; z++)
            for (int y = Math.max(0, py - 24); y <= Math.min(255, py + 24); y++) {
              Block b = mc.theWorld.getBlockState(pos.set(x, y, z)).getBlock();
              if (b == Blocks.air) continue;
              counts.computeIfAbsent(b, ignored -> new int[1])[0]++;
            }
      }
      for (Map.Entry<Block, int[]> entry : counts.entrySet()) {
        String name = String.valueOf(Block.blockRegistry.getNameForObject(entry.getKey()));
        int count = entry.getValue()[0];
        report.scanned += count;
        ProfilerReport.addCount(report.blocks, name, count);
      }
    } catch (Throwable error) {
      report.sceneError = error.toString();
    }
  }

  /**
   * Counts the blocks around the player directly in the client sections.
   *
   * <p>World reads are used when any chunk is overridden, so no partial counts are published.
   */
  private static boolean countSections(WorldClient world, int px, int py, int pz, Map<Block, int[]> counts) {
    if (world.getClass() != WorldClient.class || world.getWorldType() == WorldType.DEBUG_WORLD) return false;
    IChunkProvider provider = world.getChunkProvider();
    if (provider == null || provider.getClass() != ChunkProviderClient.class) return false;
    // vanilla treats positions outside [-30M, 30M) as air
    if (px < -30_000_000 + 32 || px >= 30_000_000 - 32 ||
        pz < -30_000_000 + 32 || pz >= 30_000_000 - 32) return false;
    int minY = Math.max(0, py - 24), maxY = Math.min(255, py + 24);
    if (minY > maxY) return true;
    // unsigned state ids
    int[] histogram = new int[65536];
    int maxId = 0;
    for (int cx = (px - 32) >> 4; cx <= (px + 32) >> 4; cx++) {
      int x0 = Math.max(0, px - 32 - (cx << 4)), x1 = Math.min(15, px + 32 - (cx << 4));
      for (int cz = (pz - 32) >> 4; cz <= (pz + 32) >> 4; cz++) {
        Chunk chunk = world.getChunkFromChunkCoords(cx, cz);
        if (chunk == null) return false;
        if (chunk.getClass() != Chunk.class && chunk.getClass() != EmptyChunk.class) return false;
        ExtendedBlockStorage[] sections = chunk.getBlockStorageArray();
        if (sections == null) return false;
        int z0 = Math.max(0, pz - 32 - (cz << 4)), z1 = Math.min(15, pz + 32 - (cz << 4));
        for (int sy = minY >> 4; sy <= (maxY >> 4) && sy < sections.length; sy++) {
          ExtendedBlockStorage section = sections[sy];
          if (section == null) continue;
          if (section.getClass() != ExtendedBlockStorage.class) return false;
          char[] data = section.getData();
          if (data == null || data.length != 4096) return false;
          int y0 = Math.max(0, minY - (sy << 4)), y1 = Math.min(15, maxY - (sy << 4));
          for (int y = y0; y <= y1; y++) {
            for (int z = z0; z <= z1; z++) {
              int row = (y << 8) | (z << 4);
              maxId = countRow(histogram, data, row + x0, row + x1, maxId);
            }
          }
        }
      }
    }
    for (int id = 0; id <= maxId; id++) {
      if (histogram[id] == 0) continue;
      IBlockState state = Block.BLOCK_STATE_IDS.getByValue(id);
      // ExtendedBlockStorage.get returns air for an unmapped state
      if (state == null) continue;
      Block block = state.getBlock();
      if (block == Blocks.air) continue;
      int[] prior = counts.get(block);
      if (prior == null) counts.put(block, new int[] {histogram[id]});
      else prior[0] += histogram[id];
    }
    return true;
  }

  private static int countRow(int[] histogram, char[] data, int first, int last, int maxId) {
    for (int i = first; i <= last; i++) {
      int id = data[i];
      histogram[id]++;
      if (id > maxId) maxId = id;
    }
    return maxId;
  }

  private static void say(String message) {
    try {
      Minecraft mc = Minecraft.getMinecraft();
      if (mc.thePlayer != null) mc.thePlayer.addChatMessage(new ChatComponentText(String.valueOf((char) 167) + "9[Sapphire] " + (char) 167 + "f" + message));
      System.out.println("[Sapphire] " + message);
    } catch (Throwable ignored) {
      // no chat available
    }
  }
}
