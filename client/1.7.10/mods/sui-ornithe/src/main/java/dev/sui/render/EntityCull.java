package dev.sui.render;

import dev.sapphire.replay.ReplayState;
import dev.sui.feature.hideblocks.HideBlocksModule;
import dev.sui.Sui;
import dev.sui.config.GlobalOptions;
import dev.sui.feature.staff.XRayState;
import java.util.Arrays;
import java.util.List;
import net.minecraft.block.Block;
import net.minecraft.block.BlockLeavesBase;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.item.EntityItem;
import net.minecraft.entity.item.EntityXPOrb;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.MathHelper;
import net.minecraft.world.World;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.NibbleArray;
import net.minecraft.world.chunk.storage.ExtendedBlockStorage;

/**
 * Finds living entities with solid blocks fully between them and the camera, whose bodies can be skipped.
 *
 * <p>Names are still drawn. The answers are about a tick old, so each box is tested larger than it is, or someone stepping
 * out from cover would appear late.
 *
 * <p>The rays are walked on a worker thread. The tick picks the entities worth testing and copies what the walk needs
 * (their boxes, the camera, the chunks in reach), and the worker reads nothing else. The answers replace the previous
 * ones on the first frame after it finishes, and the game never waits for it. If it is still walking at the next tick,
 * that tick starts no new walk.
 */
public final class EntityCull {
  /**
   * The culling state of an entity, implemented by a mixin.
   */
  public interface Flag {
    boolean sui$culled();

    void sui$culled(boolean culled);

    /**
     * Sets the answer for the entity as it was at x, y, z.
     */
    void sui$culledAt(boolean culled, double x, double y, double z);

    /**
     * Whether the entity has moved more than {@code limit} on any axis since it was last checked.
     */
    boolean sui$movedSinceCheck(double limit);
  }

  private static final double ALWAYS_DRAW_WITHIN_SQ = 6 * 6;
  private static final double RENDER_LIMIT_SQ = 128 * 128;
  private static final double MARGIN = 1.0;
  private static final int NX = 5, NY = 6, NZ = 5;

  /**
   * The size of the coarser test for items, which run every other tick as loot piles can be hundreds of entities.
   */
  private static final int LOOT_GRID = 3;

  /**
   * The distance moved since the last check beyond which an entity is drawn right away, as with a pearl or a teleport.
   */
  private static final double JUMP = 1.0;

  /**
   * The chunks a ray can reach from the camera.
   *
   * <p>Entities further than 128 blocks are never tested.
   */
  private static final int REACH_CHUNKS = 10, CHUNK_SPAN = REACH_CHUNKS * 2 + 1;

  /**
   * Whether every answer is worked out again on the game thread and mismatches are logged (-Dsapphire.cullcheck=true).
   */
  private static final boolean CHECK = Boolean.getBoolean("sapphire.cullcheck");

  /**
   * Whether culling is in effect.
   *
   * <p>False when hidden entities matter, as in third person or with X-Ray.
   */
  public static boolean active;

  /**
   * The player whose camera the current answers are for (see {@link #skip}).
   */
  private static EntityPlayerSP checkedFor;
  private static double checkedX, checkedY, checkedZ;

  /**
   * Whether the current answers are from the previous tick.
   */
  private static boolean answersCurrent;
  private static boolean oddTick;

  /**
   * The number of client ticks, and the last one whose answers are in effect.
   */
  private static long tickSeq, appliedSeq = -2;
  private static Thread gameThread;

  private static final Job job = new Job();
  private static Thread worker;
  private static long checkTicks, checkAnswers, checkWrong;

  private EntityCull() {}

  /**
   * Whether this entity's body can be skipped this frame.
   */
  public static boolean skip(Entity entity) {
    if (!active) return false;
    if (job.state == Job.DONE && Thread.currentThread() == gameThread) {
      try {
        apply();
      } catch (Throwable error) {
        fail(error);
        return false;
      }
    }
    if (!answersCurrent) return false;
    Flag flag = (Flag) entity;
    if (!flag.sui$culled() || flag.sui$movedSinceCheck(JUMP)) return false;
    EntityPlayerSP player = Minecraft.getMinecraft().thePlayer;
    return player == checkedFor && Math.abs(player.posX - checkedX) <= JUMP
        && Math.abs(player.posY - checkedY) <= JUMP && Math.abs(player.posZ - checkedZ) <= JUMP;
  }

  /**
   * Applies the previous tick's answers when they are ready.
   *
   * <p>Must be called at the start of every client tick, before anything moves.
   */
  public static void beforeTick() {
    try {
      apply();
    } catch (Throwable error) {
      fail(error);
    }
  }

  /**
   * Invoked at the end of every client tick.
   */
  public static void tick() {
    try {
      apply();
      run();
    } catch (Throwable error) {
      fail(error);
    }
  }

  private static void fail(Throwable error) {
    active = false;
    Sui.reportOnce("entity culling", error);
  }

  private static void apply() {
    Job j = job;
    if (j.state != Job.DONE) return;
    if (j.error != null) {
      Throwable error = j.error;
      j.error = null;
      j.clearRefs();
      j.state = Job.IDLE;
      throw new RuntimeException("entity culling worker", error);
    }
    if (CHECK) verify(j);
    for (int i = 0; i < j.count; i++) ((Flag) j.entities[i]).sui$culledAt(j.hidden[i], j.pos[i * 3], j.pos[i * 3 + 1], j.pos[i * 3 + 2]);
    checkedFor = j.player;
    checkedX = j.playerX;
    checkedY = j.playerY;
    checkedZ = j.playerZ;
    appliedSeq = j.seq;
    answersCurrent = j.seq >= tickSeq - 1;
    j.clearRefs();
    j.state = Job.IDLE;
  }

  private static void run() {
    Minecraft mc = Minecraft.getMinecraft();
    EntityPlayerSP player = mc.thePlayer;
    gameThread = Thread.currentThread();
    long seq = ++tickSeq;
    // a free camera sees what the player could not, and a video must not depend on when the worker is done
    active = GlobalOptions.entityCulling && !ReplayState.active && mc.theWorld != null && player != null
        && mc.renderViewEntity == player && mc.gameSettings.thirdPersonView == 0 && !XRayState.active
        && !player.noClip;
    if (!active) return;
    World world = mc.theWorld;
    double eyeX = player.posX, eyeY = player.posY + player.getEyeHeight(), eyeZ = player.posZ;
    // with the head inside a block the faces around it are not drawn, so that block hides nothing
    int headY = MathHelper.floor_double(eyeY);
    if (headY >= 0 && headY <= 255 && cover(world.getBlock(MathHelper.floor_double(eyeX), headY, MathHelper.floor_double(eyeZ)))) {
      active = false;
      return;
    }
    // answers older than the previous tick's are not used while this tick's are being worked out
    if (appliedSeq != seq - 1) answersCurrent = false;
    if (job.state != Job.IDLE) return;
    oddTick = !oddTick;
    // where the camera looks this tick, as entities fully behind it are not tested (see drawable)
    float yaw = player.rotationYaw * 0.017453292F, pitch = player.rotationPitch * 0.017453292F;
    double lookX = -MathHelper.sin(yaw) * MathHelper.cos(pitch), lookY = -MathHelper.sin(pitch), lookZ = MathHelper.cos(yaw) * MathHelper.cos(pitch);
    Job j = job;
    j.count = 0;
    j.minX = j.maxX = eyeX;
    j.minZ = j.maxZ = eyeZ;
    List<Entity> entities = world.loadedEntityList;
    for (int i = 0, n = entities.size(); i < n; i++) {
      Entity entity = entities.get(i);
      if (entity == player) continue;
      if (entity instanceof EntityLivingBase) {
        if (drawable((EntityLivingBase) entity, player, eyeX, eyeY, eyeZ, lookX, lookY, lookZ)) queue(j, entity, eyeX, eyeY, eyeZ, NX, NY, NZ);
        else ((Flag) entity).sui$culled(false);
      } else if ((entity instanceof EntityItem || entity instanceof EntityXPOrb) && (entity.getEntityId() & 1) == (oddTick ? 1 : 0)) {
        if (inVanillaRange(entity, eyeX, eyeY, eyeZ) && !behind(entity, eyeX, eyeY, eyeZ, lookX, lookY, lookZ)) queue(j, entity, eyeX, eyeY, eyeZ, LOOT_GRID, LOOT_GRID, LOOT_GRID);
        else ((Flag) entity).sui$culled(false);
      }
    }
    j.seq = seq;
    j.player = player;
    j.playerX = player.posX;
    j.playerY = player.posY;
    j.playerZ = player.posZ;
    j.eyeX = eyeX;
    j.eyeY = eyeY;
    j.eyeZ = eyeZ;
    if (j.count == 0) {
      j.state = Job.DONE;
      apply();
      return;
    }
    // the chunks the rays can cross, looked up here as the worker must never touch the world's chunk map
    int eyeChunkX = MathHelper.floor_double(eyeX) >> 4, eyeChunkZ = MathHelper.floor_double(eyeZ) >> 4;
    j.chunkX0 = Math.max(MathHelper.floor_double(j.minX) - 1 >> 4, eyeChunkX - REACH_CHUNKS);
    j.chunkZ0 = Math.max(MathHelper.floor_double(j.minZ) - 1 >> 4, eyeChunkZ - REACH_CHUNKS);
    j.chunksX = Math.min(MathHelper.floor_double(j.maxX) + 1 >> 4, eyeChunkX + REACH_CHUNKS) - j.chunkX0 + 1;
    j.chunksZ = Math.min(MathHelper.floor_double(j.maxZ) + 1 >> 4, eyeChunkZ + REACH_CHUNKS) - j.chunkZ0 + 1;
    for (int cz = 0; cz < j.chunksZ; cz++)
      for (int cx = 0; cx < j.chunksX; cx++) j.chunks[cz * CHUNK_SPAN + cx] = world.getChunkFromChunkCoords(j.chunkX0 + cx, j.chunkZ0 + cz);
    j.empty = world.getChunkFromChunkCoords(j.chunkX0 - 1000000, j.chunkZ0 - 1000000);
    start(j);
  }

  /**
   * Adds the entity to this tick's walk.
   *
   * <p>One that is too close or out of range is answered right away, and is never culled.
   */
  private static void queue(Job j, Entity entity, double eyeX, double eyeY, double eyeZ, int nx, int ny, int nz) {
    double distance = entity.getDistanceSq(eyeX, eyeY, eyeZ);
    if (distance < ALWAYS_DRAW_WITHIN_SQ || distance > RENDER_LIMIT_SQ) {
      ((Flag) entity).sui$culled(false);
      return;
    }
    AxisAlignedBB box = entity.boundingBox;
    double moved = Math.abs(entity.posX - entity.prevPosX) + Math.abs(entity.posY - entity.prevPosY) + Math.abs(entity.posZ - entity.prevPosZ);
    double grow = MARGIN + moved * 2;
    int i = j.add();
    j.entities[i] = entity;
    j.pos[i * 3] = entity.posX;
    j.pos[i * 3 + 1] = entity.posY;
    j.pos[i * 3 + 2] = entity.posZ;
    double[] b = j.boxes;
    b[i * 6] = box.minX - grow;
    b[i * 6 + 1] = box.minY - grow;
    b[i * 6 + 2] = box.minZ - grow;
    b[i * 6 + 3] = box.maxX - box.minX + grow * 2;
    b[i * 6 + 4] = box.maxY - box.minY + grow * 2;
    b[i * 6 + 5] = box.maxZ - box.minZ + grow * 2;
    j.grid[i] = (byte) (nx == LOOT_GRID ? 1 : 0);
    j.minX = Math.min(j.minX, b[i * 6]);
    j.minZ = Math.min(j.minZ, b[i * 6 + 2]);
    j.maxX = Math.max(j.maxX, b[i * 6] + b[i * 6 + 3]);
    j.maxZ = Math.max(j.maxZ, b[i * 6 + 2] + b[i * 6 + 5]);
  }

  /**
   * Whether this entity's body could be drawn before the next check, so that testing it can save something.
   *
   * <p>Entities that fail are drawn as in vanilla. These are beyond their own draw range, text holograms, invisible with
   * nothing worn or held, or fully behind the camera.
   */
  private static boolean drawable(EntityLivingBase entity, EntityPlayerSP player, double eyeX, double eyeY, double eyeZ, double lookX, double lookY, double lookZ) {
    if (!entity.isInRangeToRender3d(eyeX, eyeY, eyeZ)) return false;
    if (Holograms.piece(entity)) return false;
    if (entity.isInvisibleToPlayer(player) && !wearsAnything(entity)) return false;
    return !behind(entity, eyeX, eyeY, eyeZ, lookX, lookY, lookZ);
  }

  private static boolean wearsAnything(EntityLivingBase entity) {
    for (int slot = 0; slot <= 4; slot++) if (entity.getEquipmentInSlot(slot) != null) return true;
    return false;
  }

  /**
   * Whether an entity is within vanilla's draw range, for those that keep {@code Entity.isInRangeToRenderDist}.
   *
   * <p>Computed here as the item distance hook on that method reads this class's answer.
   */
  private static boolean inVanillaRange(Entity entity, double eyeX, double eyeY, double eyeZ) {
    double edge = entity.boundingBox.getAverageEdgeLength();
    if (Double.isNaN(edge)) edge = 1.0;
    double range = edge * 64.0 * entity.renderDistanceWeight + MARGIN + JUMP;
    return entity.getDistanceSq(eyeX, eyeY, eyeZ) < range * range;
  }

  /**
   * Whether the whole enlarged box is behind the camera.
   *
   * <p>Any field of view shows less than the half in front. An entity the camera turns to before the next check is drawn
   * until then.
   */
  private static boolean behind(Entity entity, double eyeX, double eyeY, double eyeZ, double lookX, double lookY, double lookZ) {
    AxisAlignedBB box = entity.boundingBox;
    double halfX = (box.maxX - box.minX) / 2 + MARGIN + JUMP, halfY = (box.maxY - box.minY) / 2 + MARGIN + JUMP, halfZ = (box.maxZ - box.minZ) / 2 + MARGIN + JUMP;
    double toX = (box.minX + box.maxX) / 2 - eyeX, toY = (box.minY + box.maxY) / 2 - eyeY, toZ = (box.minZ + box.maxZ) / 2 - eyeZ;
    // the corner of the box furthest along the look direction
    return toX * lookX + toY * lookY + toZ * lookZ + halfX * Math.abs(lookX) + halfY * Math.abs(lookY) + halfZ * Math.abs(lookZ) < 0;
  }

  static boolean cover(Block block) {
    // leaves are see-through on Fancy and can be hidden, and blocks the player chose to hide are not cover
    return block != null && block.isOpaqueCube() && !(block instanceof BlockLeavesBase) && !HideBlocksModule.hides(block);
  }

  private static void start(Job j) {
    if (worker == null) {
      Thread thread = new Thread(EntityCull::work, "Sapphire entity culling");
      thread.setDaemon(true);
      thread.start();
      worker = thread;
    }
    synchronized (j) {
      j.state = Job.RUNNING;
      j.notifyAll();
    }
  }

  private static void work() {
    Walker walker = new Walker(true);
    Job j = job;
    while (true) {
      synchronized (j) {
        while (j.state != Job.RUNNING) {
          try {
            j.wait();
          } catch (InterruptedException ignored) {
            // keep serving
          }
        }
      }
      try {
        walker.walk(j);
      } catch (Throwable error) {
        j.error = error;
      }
      synchronized (j) {
        j.state = Job.DONE;
        j.notifyAll();
      }
    }
  }

  /**
   * Works out every answer again on this thread without the layer shortcut, for the cull check.
   */
  private static Walker checker;

  private static void verify(Job j) {
    if (j.error != null) return;
    boolean[] fast = Arrays.copyOf(j.hidden, j.count);
    if (checker == null) checker = new Walker(false);
    checker.walk(j);
    int wrong = 0;
    for (int i = 0; i < j.count; i++) if (fast[i] != j.hidden[i]) wrong++;
    System.arraycopy(fast, 0, j.hidden, 0, j.count);
    checkTicks++;
    checkAnswers += j.count;
    checkWrong += wrong;
    if (wrong > 0 || checkTicks % 200 == 0) {
      int culled = 0;
      for (int i = 0; i < j.count; i++) if (fast[i]) culled++;
      System.out.println("[cullcheck] ticks " + checkTicks + " answers " + checkAnswers + " wrong " + checkWrong + " (this tick " + j.count + " tested, " + culled + " culled, " + wrong + " wrong)");
    }
  }

  /**
   * The walk of one tick.
   *
   * <p>The game thread writes the inputs before RUNNING, and the worker the answers before DONE.
   */
  private static final class Job {
    static final int IDLE = 0, RUNNING = 1, DONE = 2;
    volatile int state = IDLE;
    Throwable error;
    long seq;
    EntityPlayerSP player;
    double playerX, playerY, playerZ, eyeX, eyeY, eyeZ;
    int count;
    Entity[] entities = new Entity[256];
    double[] pos = new double[256 * 3], boxes = new double[256 * 6];
    byte[] grid = new byte[256];
    boolean[] hidden = new boolean[256];
    final Chunk[] chunks = new Chunk[CHUNK_SPAN * CHUNK_SPAN];
    Chunk empty;
    int chunkX0, chunkZ0, chunksX, chunksZ;
    double minX, minZ, maxX, maxZ;

    int add() {
      int i = count++;
      if (i == entities.length) {
        int size = i * 2;
        entities = Arrays.copyOf(entities, size);
        pos = Arrays.copyOf(pos, size * 3);
        boxes = Arrays.copyOf(boxes, size * 6);
        grid = Arrays.copyOf(grid, size);
        hidden = Arrays.copyOf(hidden, size);
      }
      return i;
    }

    /**
     * Drops the references to entities, chunks and the player, which the last walk would otherwise keep alive.
     */
    void clearRefs() {
      Arrays.fill(entities, 0, count, null);
      Arrays.fill(chunks, null);
      empty = null;
      player = null;
      count = 0;
    }
  }

  /**
   * Walks the rays.
   *
   * <p>Only reads the job and the block arrays of the chunks.
   */
  private static final class Walker {
    private final boolean layers;
    private Job job;
    private Chunk chunk, farChunk;
    private int chunkX, chunkZ, farChunkX, farChunkZ;

    /**
     * The result for each block id: 0 until it turns up in this tick's walk, then COVER or OPEN.
     */
    private final byte[] coverById = new byte[4096];
    private static final byte COVER = 1, OPEN = 2;

    /**
     * Which end of the ray found the last cover and after how many steps (see {@link #clear}).
     */
    private int hint;
    private static final int LEAD_LIMIT = 12;

    Walker(boolean layers) {
      this.layers = layers;
    }

    void walk(Job j) {
      job = j;
      chunk = null;
      farChunk = null;
      Arrays.fill(coverById, (byte) 0);
      try {
        double[] b = j.boxes;
        for (int i = 0; i < j.count; i++) {
          int n = j.grid[i] == 1 ? LOOT_GRID : 0;
          j.hidden[i] = hidden(j.eyeX, j.eyeY, j.eyeZ, b[i * 6], b[i * 6 + 1], b[i * 6 + 2], b[i * 6 + 3], b[i * 6 + 4], b[i * 6 + 5],
              n == 0 ? NX : n, n == 0 ? NY : n, n == 0 ? NZ : n);
        }
      } finally {
        job = null;
        chunk = null;
        farChunk = null;
      }
    }

    private boolean hidden(double eyeX, double eyeY, double eyeZ, double minX, double minY, double minZ, double spanX, double spanY, double spanZ, int nx, int ny, int nz) {
      if (clear(eyeX, eyeY, eyeZ, minX + spanX / 2, minY + spanY / 2, minZ + spanZ / 2)) return false;
      // a whole layer of cover between the camera and the box blocks every ray at once
      if (layers && layerCovers(eyeX, eyeY, eyeZ, minX, minY, minZ, minX + spanX, minY + spanY, minZ + spanZ)) return true;
      // only the surface of the box, as a ray that reaches inside must have crossed it
      for (int ix = 0; ix < nx; ix++) {
        double x = minX + spanX * ix / (nx - 1);
        for (int iy = 0; iy < ny; iy++) {
          double y = minY + spanY * iy / (ny - 1);
          for (int iz = 0; iz < nz; iz++) {
            if (ix > 0 && ix < nx - 1 && iy > 0 && iy < ny - 1 && iz > 0 && iz < nz - 1) continue;
            if (clear(eyeX, eyeY, eyeZ, x, y, minZ + spanZ * iz / (nz - 1))) return false;
          }
        }
      }
      return true;
    }

    /**
     * The number of layers tried on each axis, nearest the entity first, and the most blocks in one layer's patch.
     */
    private static final int LAYERS = 4, PATCH = 128;

    /**
     * How much each patch is enlarged for rounding in the ray walk, so that it has every block the walk could touch.
     */
    private static final double EDGE = 1e-6;
    private final double[] eye = new double[3], low = new double[3], high = new double[3];
    private final int[] block = new int[3];

    /**
     * Whether a layer of blocks between the camera and the box covers everything the rays pass through on some axis.
     *
     * <p>Every ray that {@link #clear} would walk steps through that layer, so this gives the same answer for the cost of
     * one patch of block lookups. Mobs under a floor or behind a wall would otherwise need all of their ~115 rays.
     */
    private boolean layerCovers(double eyeX, double eyeY, double eyeZ, double minX, double minY, double minZ, double maxX, double maxY, double maxZ) {
      eye[0] = eyeX; eye[1] = eyeY; eye[2] = eyeZ;
      low[0] = minX; low[1] = minY; low[2] = minZ;
      high[0] = maxX; high[1] = maxY; high[2] = maxZ;
      return layerCovers(1) || layerCovers(0) || layerCovers(2);
    }

    private boolean layerCovers(int axis) {
      int eyeBlock = MathHelper.floor_double(eye[axis]);
      int from, step, count;
      if (eyeBlock > MathHelper.floor_double(high[axis]) + 1) {
        // the camera is past the box's high side, so use the layers above the box's top block and below the camera's
        from = MathHelper.floor_double(high[axis]) + 1;
        step = 1;
        count = eyeBlock - from;
      } else if (eyeBlock < MathHelper.floor_double(low[axis]) - 1) {
        from = MathHelper.floor_double(low[axis]) - 1;
        step = -1;
        count = from - eyeBlock;
      } else {
        return false;
      }
      int b = axis == 0 ? 1 : 0, c = axis == 2 ? 1 : 2;
      for (int layer = from, n = 0; n < Math.min(count, LAYERS); layer += step, n++) {
        // where the rays to the box's corners cross both faces of the layer
        // the rays to every other point cross inside that outline, as a central projection keeps the box convex
        double minB = Double.POSITIVE_INFINITY, maxB = Double.NEGATIVE_INFINITY, minC = Double.POSITIVE_INFINITY, maxC = Double.NEGATIVE_INFINITY;
        for (int face = layer; face <= layer + 1; face++) {
          for (int corner = 0; corner < 8; corner++) {
            double ta = (corner & 1) == 0 ? low[axis] : high[axis];
            double tb = (corner & 2) == 0 ? low[b] : high[b];
            double tc = (corner & 4) == 0 ? low[c] : high[c];
            double s = (face - eye[axis]) / (ta - eye[axis]);
            double pb = eye[b] + (tb - eye[b]) * s, pc = eye[c] + (tc - eye[c]) * s;
            if (pb < minB) minB = pb;
            if (pb > maxB) maxB = pb;
            if (pc < minC) minC = pc;
            if (pc > maxC) maxC = pc;
          }
        }
        int b0 = MathHelper.floor_double(minB - EDGE), b1 = MathHelper.floor_double(maxB + EDGE);
        int c0 = MathHelper.floor_double(minC - EDGE), c1 = MathHelper.floor_double(maxC + EDGE);
        // layers nearer the camera see the box smaller, so a patch that is too large here can still fit there
        if ((long) (b1 - b0 + 1) * (c1 - c0 + 1) <= PATCH && patchCovers(axis, layer, b, b0, b1, c, c0, c1)) return true;
      }
      return false;
    }

    private boolean patchCovers(int axis, int layer, int b, int b0, int b1, int c, int c0, int c1) {
      block[axis] = layer;
      for (int i = b0; i <= b1; i++) {
        block[b] = i;
        for (int k = c0; k <= c1; k++) {
          block[c] = k;
          if (!solidFar(block[0], block[1], block[2])) return false;
        }
      }
      return true;
    }

    /**
     * Whether a ray reaches its end point without crossing cover.
     *
     * <p>The camera's own block and the end point's never count.
     *
     * <p>The walk comes from both ends and stops at the first cover, as most hidden entities are hidden by blocks right
     * next to them or to the camera. The end that found the cover for the last ray goes first for the next one, as far
     * as it had to go then.
     */
    private boolean clear(double fromX, double fromY, double fromZ, double toX, double toY, double toZ) {
      int x = MathHelper.floor_double(fromX), y = MathHelper.floor_double(fromY), z = MathHelper.floor_double(fromZ);
      int farX = MathHelper.floor_double(toX), farY = MathHelper.floor_double(toY), farZ = MathHelper.floor_double(toZ);
      // blocks strictly between the two end blocks
      int left = Math.abs(farX - x) + Math.abs(farY - y) + Math.abs(farZ - z) - 1;
      if (left <= 0) return true;
      double dx = toX - fromX, dy = toY - fromY, dz = toZ - fromZ;
      int stepX = dx > 0 ? 1 : -1, stepY = dy > 0 ? 1 : -1, stepZ = dz > 0 ? 1 : -1;
      double deltaX = dx == 0 ? Double.POSITIVE_INFINITY : Math.abs(1 / dx);
      double deltaY = dy == 0 ? Double.POSITIVE_INFINITY : Math.abs(1 / dy);
      double deltaZ = dz == 0 ? Double.POSITIVE_INFINITY : Math.abs(1 / dz);
      double nextX = dx == 0 ? Double.POSITIVE_INFINITY : (dx > 0 ? x + 1 - fromX : fromX - x) * deltaX;
      double nextY = dy == 0 ? Double.POSITIVE_INFINITY : (dy > 0 ? y + 1 - fromY : fromY - y) * deltaY;
      double nextZ = dz == 0 ? Double.POSITIVE_INFINITY : (dz > 0 ? z + 1 - fromZ : fromZ - z) * deltaZ;
      // the same ray walked backwards from the end point
      double farNextX = dx == 0 ? Double.POSITIVE_INFINITY : (dx > 0 ? toX - farX : farX + 1 - toX) * deltaX;
      double farNextY = dy == 0 ? Double.POSITIVE_INFINITY : (dy > 0 ? toY - farY : farY + 1 - toY) * deltaY;
      double farNextZ = dz == 0 ? Double.POSITIVE_INFINITY : (dz > 0 ? toZ - farZ : farZ + 1 - toZ) * deltaZ;
      // lead > 0 is that many steps from the entity's end before the camera's end joins in, and lead < 0 the other way
      // round
      int lead = hint, farSteps = 0, nearSteps = 0;
      while (true) {
        if (lead >= 0) {
          // ties are in the reverse order of the camera's end (x, then y, then z), so both ends walk the same blocks
          if (farNextZ <= farNextY && farNextZ <= farNextX) {
            farZ -= stepZ;
            farNextZ += deltaZ;
          } else if (farNextY <= farNextX) {
            farY -= stepY;
            farNextY += deltaY;
          } else {
            farX -= stepX;
            farNextX += deltaX;
          }
          farSteps++;
          if (solidFar(farX, farY, farZ)) {
            hint = Math.min(farSteps - 1, LEAD_LIMIT);
            return false;
          }
          if (--left == 0) return true;
        }
        if (lead <= 0) {
          if (nextX <= nextY && nextX <= nextZ) {
            x += stepX;
            nextX += deltaX;
          } else if (nextY <= nextZ) {
            y += stepY;
            nextY += deltaY;
          } else {
            z += stepZ;
            nextZ += deltaZ;
          }
          nearSteps++;
          if (solid(x, y, z)) {
            hint = -Math.min(nearSteps, LEAD_LIMIT);
            return false;
          }
          if (--left == 0) return true;
        }
        if (lead > 0) lead--;
        else if (lead < 0) lead++;
      }
    }

    /**
     * Returns the chunk from the job's snapshot, or the world's empty chunk outside it.
     */
    private Chunk chunkAt(int cx, int cz) {
      int ix = cx - job.chunkX0, iz = cz - job.chunkZ0;
      if (ix < 0 || iz < 0 || ix >= job.chunksX || iz >= job.chunksZ) return job.empty;
      return job.chunks[iz * CHUNK_SPAN + ix];
    }

    /**
     * Whether a block at the camera's end of a ray is cover.
     *
     * <p>Each end keeps its own chunk, or the two would evict each other every step.
     */
    private boolean solid(int x, int y, int z) {
      if (y < 0 || y > 255) return false;
      int cx = x >> 4, cz = z >> 4;
      if (chunk == null || cx != chunkX || cz != chunkZ) {
        chunk = chunkAt(cx, cz);
        chunkX = cx;
        chunkZ = cz;
      }
      return cover(chunk, x & 15, y, z & 15);
    }

    /**
     * Whether a block at the entity's end of a ray is cover.
     */
    private boolean solidFar(int x, int y, int z) {
      if (y < 0 || y > 255) return false;
      int cx = x >> 4, cz = z >> 4;
      if (farChunk == null || cx != farChunkX || cz != farChunkZ) {
        farChunk = chunkAt(cx, cz);
        farChunkX = cx;
        farChunkZ = cz;
      }
      return cover(farChunk, x & 15, y, z & 15);
    }

    /**
     * Whether the block at chunk-local x and z is cover.
     *
     * <p>Reads the id straight from the chunk section and judges each id once per tick.
     */
    private boolean cover(Chunk chunk, int x, int y, int z) {
      if (chunk == null) return false;
      ExtendedBlockStorage section = chunk.getBlockStorageArray()[y >> 4];
      if (section == null) return false;
      // the same lookup as ExtendedBlockStorage.getBlockByExtId
      int id = section.getBlockLSBArray()[(y & 15) << 8 | z << 4 | x] & 255;
      NibbleArray high = section.getBlockMSBArray();
      if (high != null) id |= high.get(x, y & 15, z) << 8;
      byte known = coverById[id];
      if (known == 0) coverById[id] = known = EntityCull.cover(Block.getBlockById(id)) ? COVER : OPEN;
      return known == COVER;
    }
  }

  /**
   * Whether this entity is drawn without its armor, held items and other extras, for "Entity detail distance".
   */
  public static boolean farLayers(net.minecraft.entity.EntityLivingBase entity) {
    int blocks = dev.sui.config.GlobalOptions.layerDistance;
    if (blocks <= 0 || blocks >= 128) return false;
    net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getMinecraft();
    if (mc.thePlayer == null || entity == mc.thePlayer || entity == mc.renderViewEntity) return false;
    return entity.getDistanceSqToEntity(mc.thePlayer) > (double) blocks * blocks;
  }
}
