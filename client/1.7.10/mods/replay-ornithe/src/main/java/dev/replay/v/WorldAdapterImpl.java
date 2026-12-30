package dev.replay.v;

import dev.replay.adapter.Adapters;
import dev.replay.adapter.Keys;
import dev.replay.adapter.OutboundSink;
import dev.replay.adapter.PlayerIdentity;
import dev.replay.adapter.PlayerSnapshot;
import dev.replay.adapter.ScreenState;
import dev.replay.adapter.ViewSample;
import dev.replay.api.CameraPose;
import dev.replay.api.ReplayError;
import dev.replay.format.StateCodec;
import dev.replay.format.StateData;
import dev.replay.mixin.play.EffectRendererAccessor;
import dev.replay.mixin.play.EntityAccessor;
import dev.replay.mixin.play.EntityRendererAccessor;
import dev.replay.mixin.play.GameAccessor;
import dev.replay.mixin.play.ItemRandomAccessor;
import dev.replay.mixin.play.NetHandlerAccessor;
import dev.replay.mixin.play.RenderGlobalAccessor;
import dev.replay.mixin.play.WorldClientAccessor;
import dev.replay.play.Game;
import dev.replay.record.Secrets;
import dev.replay.play.PlayHooks;
import dev.replay.play.PlayScene;
import dev.replay.play.Problems;
import com.mojang.authlib.GameProfile;
import com.mojang.authlib.properties.Property;
import io.netty.buffer.Unpooled;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Queue;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.FutureTask;
import net.minecraft.block.Block;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.AbstractClientPlayer;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.client.multiplayer.WorldClient;
import net.minecraft.client.network.NetHandlerPlayClient;
import net.minecraft.client.settings.GameSettings;
import net.minecraft.client.settings.KeyBinding;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.inventory.Container;
import net.minecraft.item.ItemStack;
import net.minecraft.network.EnumConnectionState;
import net.minecraft.network.Packet;
import net.minecraft.network.PacketBuffer;
import net.minecraft.potion.PotionEffect;
import net.minecraft.scoreboard.Scoreboard;
import net.minecraft.tileentity.TileEntityChest;
import net.minecraft.tileentity.TileEntityEnderChest;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.util.Timer;
import net.minecraft.util.Vec3;
import net.minecraft.util.MathHelper;
import net.minecraft.world.EnumSkyBlock;
import net.minecraft.world.chunk.NibbleArray;
import net.minecraft.world.chunk.storage.ExtendedBlockStorage;

/**
 * The replay world.
 */
@SuppressWarnings({"rawtypes", "unchecked"})
public final class WorldAdapterImpl implements Game {
  private static final int MAX_WINDOW_SLOTS = 0xFFF;

  private final Minecraft mc = Minecraft.getMinecraft();
  private Problems problems = new Problems();
  private ReplayConnection connection;
  private NetHandlerPlayClient handler;
  private boolean paused;

  @Override
  public void problems(Problems list) {
    problems = list;
  }

  private void problem(String what, Throwable why) {
    problems.add(ReplayError.Code.FILE_DAMAGED, what, why);
  }

  @Override
  public Timer timer(Timer next) {
    Timer old = ((GameAccessor) mc).play$timer();
    ((GameAccessor) mc).play$timer(next);
    return old;
  }

  @Override
  public Object saveHud() {
    return new HudFields(mc);
  }

  @Override
  public void restoreHud(Object saved) {
    ((HudFields) saved).restore(mc);
    KeyBinding.unPressAllKeys();
  }

  @Override
  public Object openConnection(PlayerIdentity who, OutboundSink sink) {
    closeConnection();
    mc.setServerData(null);
    UUID id = who.uuid == null ? new UUID(0, 0) : who.uuid;
    GameProfile profile = new GameProfile(id, who.name.isEmpty() ? "Player" : who.name);
    for (Map.Entry<String, String[]> skin : who.skin.entrySet()) {
      String[] value = skin.getValue();
      profile.getProperties().put(skin.getKey(), value.length > 1 && value[1] != null
          ? new Property(skin.getKey(), value[0], value[1]) : new Property(skin.getKey(), value[0]));
    }
    ReplaySession.current = new ReplaySession(profile);
    connection = new ReplayConnection(sink, this::handle);
    handler = new NetHandlerPlayClient(mc, null, connection);
    connection.setNetHandler(handler);
    return connection;
  }

  @Override
  public void feed(byte[] packet, boolean inTick) {
    if (inTick && connection != null) connection.hold(packet);
    else handle(packet);
  }

  private void handle(byte[] packet) {
    String name = "A packet";
    try {
      PacketBuffer in = new PacketBuffer(Unpooled.wrappedBuffer(packet));
      int id = in.readVarIntFromBuffer();
      if (Adapters.wire != null && (!Adapters.wire.playable(id) || !Secrets.mayKeep(Adapters.wire, packet))) return;
      Packet decoded = Packet.generatePacket(EnumConnectionState.PLAY.m_82122287(true), id);
      if (decoded == null) throw new IOException("unknown packet " + id);
      name = decoded.getClass().getSimpleName();
      decoded.readPacketData(in);
      if (handler != null) decoded.processPacket(handler);
    } catch (IOException | RuntimeException | LinkageError e) {
      problem(name, e);
    }
  }

  @Override
  public void closeConnection() {
    if (connection != null) connection.close();
    connection = null;
    handler = null;
    ReplaySession.current = null;
  }

  @Override
  public boolean worldReady() {
    return mc.theWorld != null && mc.thePlayer != null;
  }

  @Override
  public void leaveWorld() {
    if (mc.currentScreen != null && mc.currentScreen == PlayScene.screen) mc.currentScreen = null;
    PlayScene.screen = null;
    mc.loadWorld(null);
    mc.renderViewEntity = null;
    HudFields.clear(mc);
    KeyBinding.unPressAllKeys();
    paused = false;
  }

  @Override
  public void clearState() {
    WorldClient world = mc.theWorld;
    EntityPlayerSP player = mc.thePlayer;
    if (mc.currentScreen != null) {
      mc.currentScreen.onGuiClosed();
      mc.currentScreen = null;
    }
    player.openContainer = player.inventoryContainer;
    player.inventory.setItemStack(null);
    if (player.isPlayerSleeping()) player.wakeUpPlayer(true, false, false);
    if (player.ridingEntity != null) player.mountEntity(null);
    player.riddenByEntity = null;
    player.fishEntity = null;
    for (PotionEffect effect : new ArrayList<PotionEffect>(player.getActivePotionEffects())) player.removePotionEffectClient(effect.getPotionID());
    // the dead are small
    player.preparePlayerToSpawn();
    player.hurtTime = player.hurtResistantTime = 0;
    player.isDead = false;

    WorldClientAccessor lists = (WorldClientAccessor) world;
    Set<Entity> all = new LinkedHashSet<Entity>(world.loadedEntityList);
    all.addAll(lists.play$entityList());
    all.addAll(lists.play$entitySpawnQueue());
    all.remove(player);
    for (Entity entity : all) {
      entity.ridingEntity = null;
      entity.riddenByEntity = null;
      world.removeEntityFromWorld(entity.getEntityId());
      world.removeEntity(entity);
    }
    lists.play$entityList().clear();
    lists.play$entitySpawnQueue().clear();
    lists.play$entityList().add(player);
    world.weatherEffects.clear();
    // dead entities leave their chunks at once
    world.removeAllEntities();

    ((NetHandlerAccessor) handler).play$playerInfoMap().clear();
    handler.playerInfoList.clear();
    world.setWorldScoreboard(new Scoreboard());
    world.getWorldInfo().setRaining(false);
    world.setRainStrength(0);
    world.setThunderStrength(0);
    world.lastLightningBolt = 0;
    for (Object tile : world.loadedTileEntityList) lid(tile, false);
    clearEffects();
    ((RenderGlobalAccessor) mc.renderGlobal).play$damagedBlocks().clear();
    mc.objectMouseOver = null;
    mc.pointedEntity = null;
    HudFields.clear(mc);
    // a chunk that unloads takes the player out of the world for a few ticks
    if (player.addedToChunk) world.getChunkFromChunkCoords(player.chunkCoordX, player.chunkCoordZ).removeEntity(player);
    player.addedToChunk = false;
  }

  @Override
  public void clearEffects() {
    mc.effectRenderer.clearEffects(mc.theWorld);
  }

  /**
   * Sets a lid to closed, or as open as its number of viewers says.
   */
  private static void lid(Object tile, boolean keep) {
    if (tile instanceof TileEntityChest) {
      TileEntityChest chest = (TileEntityChest) tile;
      if (!keep) chest.numPlayersUsing = 0;
      chest.lidAngle = chest.prevLidAngle = chest.numPlayersUsing > 0 ? 1 : 0;
    } else if (tile instanceof TileEntityEnderChest) {
      TileEntityEnderChest chest = (TileEntityEnderChest) tile;
      if (!keep) chest.f_00240958 = 0;
      chest.f_22238538 = chest.prevLidAngle = chest.f_00240958 > 0 ? 1 : 0;
    }
  }

  @Override
  public void restoreState(byte[] encoded) {
    StateData s;
    try {
      s = StateCodec.read(encoded);
    } catch (IOException e) {
      problem("A stored state", e);
      return;
    }
    for (byte[] packet : s.packets) feed(packet, false);
    if (!worldReady()) return;
    PlayerFields.before(mc.thePlayer, s.player);
    for (int i = 0; i < s.slots.length && i < s.items.length; i++) applySlot(s.slots[i], s.items[i]);
    PlayerFields.after(mc.thePlayer, s.player, s.player);
    home(mc.theWorld, mc.thePlayer);
    for (StateData.EntityPose pose : s.entities) {
      Entity entity = mc.theWorld.getEntityByID(pose.id);
      if (entity == mc.thePlayer) PoseFields.own(mc.thePlayer, pose);
      else if (entity != null) PoseFields.write(entity, pose);
    }
    for (int[] block : s.predicted) setBlock(block[0], block[1], block[2], block[3], 3);
    for (Object tile : mc.theWorld.loadedTileEntityList) lid(tile, true);
    HudFields.write(mc, s);
    openScreen(s.screen.kind, s.screen);
  }

  /**
   * Puts the own player back into the world and its chunk, as they would otherwise miss some ticks.
   */
  private static void home(WorldClient world, EntityPlayerSP player) {
    // also takes out the ones of unloaded chunks, which would otherwise happen in the next tick
    world.removeAllEntities();
    ((WorldClientAccessor) world).play$entitySpawnQueue().remove(player);
    if (!world.loadedEntityList.contains(player)) {
      world.playerEntities.remove(player);
      world.spawnEntityInWorld(player);
    }
    if (!player.addedToChunk) world.getChunkFromChunkCoords(MathHelper.floor_double(player.posX / 16), MathHelper.floor_double(player.posZ / 16)).addEntity(player);
  }

  @Override
  public void relight(int x, int y, int z) {
    if (!worldReady()) return;
    // down to the ground, as a changed block moves the shadow on everything below it
    for (int at = y; at >= 0; at--) {
      if (!mc.theWorld.provider.hasNoSky) mc.theWorld.updateLightByType(EnumSkyBlock.Sky, x, at, z);
      mc.theWorld.updateLightByType(EnumSkyBlock.Block, x, at, z);
      if (at < y && mc.theWorld.getBlock(x, at, z).getLightOpacity() >= 255) return;
    }
  }

  /**
   * Creates the block entities of a chunk.
   *
   * <p>Vanilla creates them when their section is built, which would leave them out of the first picture.
   */
  @Override
  public void tiles(int chunkX, int chunkZ) {
    if (!worldReady()) return;
    for (ExtendedBlockStorage section : mc.theWorld.getChunkFromChunkCoords(chunkX, chunkZ).getBlockStorageArray()) {
      if (section == null || section.isEmpty()) continue;
      byte[] low = section.getBlockLSBArray();
      NibbleArray high = section.getBlockMSBArray();
      int last = 0;
      boolean tile = false;
      for (int i = 0; i < low.length; i++) {
        int x = i & 15, y = i >> 8, z = i >> 4 & 15, id = low[i] & 255 | (high == null ? 0 : high.get(x, y, z) << 8);
        if (id != last) {
          last = id;
          tile = Block.getBlockById(id).hasTileEntity();
        }
        if (tile) mc.theWorld.getTileEntity(chunkX << 4 | x, section.getYLocation() | y, chunkZ << 4 | z);
      }
    }
  }

  @Override
  public void prePlayer(PlayerSnapshot prev, PlayerSnapshot cur) {
    if (worldReady()) PlayerFields.before(mc.thePlayer, cur);
    paused = (cur.flags & PlayerSnapshot.PAUSED) != 0;
  }

  @Override
  public void postPlayer(PlayerSnapshot prev, PlayerSnapshot cur) {
    if (worldReady()) PlayerFields.after(mc.thePlayer, prev, cur);
  }

  @Override
  public void runTick() {
    if (!worldReady()) return;
    ((GameAccessor) mc).play$paused(paused);
    try {
      mc.runTick();
    } finally {
      // a paused game did not ask for them
      connection.processReceivedPackets();
      ((GameAccessor) mc).play$paused(false);
    }
  }

  @Override
  public void applySlot(int slot, byte[] item) {
    if (!worldReady()) return;
    ItemStack stack = null;
    try {
      if (item.length > 0) stack = new PacketBuffer(Unpooled.wrappedBuffer(item)).readItemStackFromBuffer();
    } catch (Exception e) {
      problem("An item", e);
      return;
    }
    EntityPlayerSP player = mc.thePlayer;
    if (slot == -1) {
      player.inventory.setItemStack(stack);
    } else if (slot >= 0 && slot < player.inventoryContainer.inventorySlots.size()) {
      player.inventoryContainer.putStackInSlot(slot, stack);
    } else if (slot >>> 24 == 1) {
      Container open = player.openContainer;
      int index = slot & MAX_WINDOW_SLOTS;
      if (open.windowId == (slot >>> 12 & 0xFF) && index < open.inventorySlots.size()) open.putStackInSlot(index, stack);
    }
  }

  @Override
  public void keys(int held, int pressed) {
    GameSettings s = mc.gameSettings;
    key(s.keyBindForward, held, Keys.FORWARD);
    key(s.keyBindBack, held, Keys.BACK);
    key(s.keyBindLeft, held, Keys.LEFT);
    key(s.keyBindRight, held, Keys.RIGHT);
    key(s.keyBindJump, held, Keys.JUMP);
    key(s.keyBindSneak, held, Keys.SNEAK);
    key(s.keyBindSprint, held, Keys.SPRINT);
    key(s.keyBindAttack, held, Keys.ATTACK);
    key(s.keyBindUseItem, held, Keys.USE);
    KeyBinding press = pressed == Keys.PRESSED_ATTACK ? s.keyBindAttack : pressed == Keys.PRESSED_USE ? s.keyBindUseItem : null;
    if (press == null) return;
    // click counters listen here
    KeyBinding.onTick(press.getKeyCode());
    while (press.isPressed()) {
      // the click itself is not repeated, as its effects are in the recording
    }
  }

  private static void key(KeyBinding key, int held, int bit) {
    KeyBinding.setKeyBindState(key.getKeyCode(), (held & bit) != 0);
  }

  @Override
  public void seed(long seed) {
    if (!worldReady()) return;
    PlayHooks.seed(seed);
    mc.theWorld.rand.setSeed(seed);
    for (Object entity : mc.theWorld.loadedEntityList)
      ((EntityAccessor) entity).play$rand().setSeed(seed + ((Entity) entity).getEntityId() * 0x9E3779B97F4A7C15L);
    ((EntityRendererAccessor) mc.entityRenderer).play$random().setSeed(seed);
    ((EffectRendererAccessor) mc.effectRenderer).play$rand().setSeed(seed);
    if (handler != null) ((NetHandlerAccessor) handler).play$random().setSeed(seed);
    ItemRandomAccessor.play$random().setSeed(seed);
  }

  @Override
  public void setBlock(int x, int y, int z, int stateId, int flags) {
    if (worldReady()) mc.theWorld.setBlock(x, y, z, Block.getBlockById(stateId >> 4), stateId & 15, flags);
  }

  @Override
  public int blockState(int x, int y, int z) {
    return worldReady() ? Block.getIdFromBlock(mc.theWorld.getBlock(x, y, z)) << 4 | mc.theWorld.getBlockMetadata(x, y, z) : 0;
  }

  @Override
  public void effect(int type, int x, int y, int z, int data) {
    if (worldReady()) mc.theWorld.playAuxSFX(type, x, y, z, data);
  }

  @Override
  public void hitParticle(int x, int y, int z, int face) {
    if (worldReady() && face >= 0 && face < 6) mc.effectRenderer.addBlockHitEffects(x, y, z, face);
  }

  @Override
  public void crack(int x, int y, int z, int stage) {
    if (worldReady()) mc.renderGlobal.destroyBlockPartially(Integer.MIN_VALUE, x, y, z, stage);
  }

  @Override
  public void chatLine(int id, String json, int ageTicks) {
    HudFields.line(mc, id, json, mc.ingameGUI.getUpdateCounter() - ageTicks);
  }

  @Override
  public void actionBar(String text, boolean rainbow) {
    mc.ingameGUI.setRecordPlaying(text, rainbow);
  }

  @Override
  public void openScreen(int kind, ScreenState state) {
    if (worldReady()) screen(() -> ReplayScreens.open(kind, state));
  }

  @Override
  public void screenState(ScreenState state) {
    if (worldReady()) screen(() -> ReplayScreens.apply(state));
  }

  @Override
  public void closeScreen() {
    if (worldReady()) screen(ReplayScreens::close);
  }

  /**
   * Runs work on a screen.
   *
   * <p>A screen that throws is hidden, and the replay goes on.
   */
  private void screen(Runnable work) {
    try {
      work.run();
    } catch (RuntimeException | LinkageError e) {
      problem("A screen", e);
      mc.currentScreen = null;
    }
  }

  @Override
  public void timeOfDay(int ticks) {
    PlayHooks.timeOfDay = ticks;
  }

  @Override
  public void look(ViewSample view) {
    if (!worldReady()) return;
    EntityPlayerSP player = mc.thePlayer;
    player.rotationYaw = player.prevRotationYaw = view.yaw;
    player.rotationYawHead = player.prevRotationYawHead = player.rotationYaw;
    player.rotationPitch = player.prevRotationPitch = view.pitch;
    mc.gameSettings.thirdPersonView = Math.max(0, Math.min(2, view.perspective));
  }

  /**
   * Returns the camera as EntityRenderer.orientCamera places it.
   */
  @Override
  public CameraPose eye(ViewSample view, float partial) {
    EntityLivingBase player = mc.thePlayer;
    double x = player.prevPosX + (player.posX - player.prevPosX) * partial;
    double y = player.prevPosY + (player.posY - player.prevPosY) * partial + 1.62F - player.yOffset;
    double z = player.prevPosZ + (player.posZ - player.prevPosZ) * partial;
    float fov = view.fov > 0 ? view.fov : PlayScene.fovSetting;
    float lookYaw = view.yaw + view.yawOffset, lookPitch = view.pitch + view.pitchOffset;
    if (view.perspective == 0) return new CameraPose(x, y, z, lookYaw, lookPitch, 0, fov);
    boolean front = view.perspective == 2;
    float yaw = front ? lookYaw + 180 : lookYaw, pitch = front ? -lookPitch : lookPitch;
    double turn = Math.toRadians(yaw), tilt = Math.toRadians(pitch), far = view.orbit > 0 ? view.orbit : 4;
    double dx = -Math.sin(turn) * Math.cos(tilt), dy = -Math.sin(tilt), dz = Math.cos(turn) * Math.cos(tilt);
    Vec3 eye = Vec3.createVectorHelper(x, y, z);
    for (int corner = 0; corner < 8; corner++) {
      double a = ((corner & 1) * 2 - 1) * 0.1, b = ((corner >> 1 & 1) * 2 - 1) * 0.1, c = ((corner >> 2 & 1) * 2 - 1) * 0.1;
      MovingObjectPosition hit = mc.theWorld.rayTraceBlocks(Vec3.createVectorHelper(x + a, y + b, z + c),
          Vec3.createVectorHelper(x - dx * far + a + c, y - dy * far + b, z - dz * far + c));
      if (hit != null) far = Math.min(far, hit.hitVec.distanceTo(eye));
    }
    return new CameraPose(x - dx * far, y - dy * far, z - dz * far, yaw, pitch, 0, fov);
  }

  @Override
  public double move(double x, double y, double z, double radius, int axis, double distance) {
    if (!worldReady()) return distance;
    AxisAlignedBB box = AxisAlignedBB.getBoundingBox(x - radius, y - radius, z - radius, x + radius, y + radius, z + radius);
    AxisAlignedBB way = box.addCoord(axis == 0 ? distance : 0, axis == 1 ? distance : 0, axis == 2 ? distance : 0);
    double free = distance;
    for (Object found : mc.theWorld.m_85066240(way)) {
      AxisAlignedBB block = (AxisAlignedBB) found;
      if (axis == 0) free = block.calculateXOffset(box, free);
      else if (axis == 1) free = block.calculateYOffset(box, free);
      else free = block.calculateZOffset(box, free);
    }
    return free;
  }

  @Override
  public boolean skinsPending() {
    if (!worldReady()) return false;
    for (Object found : mc.theWorld.playerEntities) {
      AbstractClientPlayer player = (AbstractClientPlayer) found;
      if (player.getGameProfile().getProperties().containsKey("textures") && !player.hasSkin()) return true;
    }
    return false;
  }

  @Override
  public void runScheduled() {
    Queue<FutureTask<?>> tasks = ((GameAccessor) mc).play$scheduledTasks();
    synchronized (tasks) {
      while (!tasks.isEmpty()) tasks.poll().run();
    }
  }

  @Override
  public void animations(int tick) {
    ((RenderGlobalAccessor) mc.renderGlobal).play$cloudTickCounter(tick);
    ((EntityRendererAccessor) mc.entityRenderer).play$rendererUpdateCount(tick);
    AnimatedTextures.at(tick);
  }
}
