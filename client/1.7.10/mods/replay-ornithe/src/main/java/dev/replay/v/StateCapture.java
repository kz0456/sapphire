package dev.replay.v;

import dev.replay.format.StateCodec;
import dev.replay.format.StateData;
import dev.replay.format.StateData.EntityPose;
import dev.replay.mixin.play.ChatAccessor;
import dev.replay.mixin.play.GuiIngameAccessor;
import dev.replay.mixin.play.WorldClientAccessor;
import dev.replay.mixin.record.ControllerReader;
import dev.replay.mixin.record.SpawnReader;
import dev.replay.mixin.record.WorldReader;
import dev.replay.record.StateMemory;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityClientPlayerMP;
import net.minecraft.client.gui.ChatLine;
import net.minecraft.client.gui.GuiPlayerInfo;
import net.minecraft.client.multiplayer.WorldClient;
import net.minecraft.entity.DataWatcher;
import net.minecraft.entity.DataWatcher$WatchableObject;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityHanging;
import net.minecraft.entity.EntityLiving;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.EntityTrackerEntry;
import net.minecraft.entity.boss.BossStatus;
import net.minecraft.entity.item.EntityBoat;
import net.minecraft.entity.item.EntityMinecart;
import net.minecraft.entity.item.EntityPainting;
import net.minecraft.entity.item.EntityXPOrb;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.projectile.EntityFishHook;
import net.minecraft.item.ItemStack;
import net.minecraft.network.Packet;
import net.minecraft.network.play.server.S03PacketTimeUpdate;
import net.minecraft.network.play.server.S04PacketEntityEquipment;
import net.minecraft.network.play.server.S05PacketSpawnPosition;
import net.minecraft.network.play.server.S06PacketUpdateHealth;
import net.minecraft.network.play.server.S0APacketUseBed;
import net.minecraft.network.play.server.S0CPacketSpawnPlayer;
import net.minecraft.network.play.server.S0FPacketSpawnMob;
import net.minecraft.network.play.server.S10PacketSpawnPainting;
import net.minecraft.network.play.server.S11PacketSpawnExperienceOrb;
import net.minecraft.network.play.server.S12PacketEntityVelocity;
import net.minecraft.network.play.server.S18PacketEntityTeleport;
import net.minecraft.network.play.server.S1BPacketEntityAttach;
import net.minecraft.network.play.server.S1DPacketEntityEffect;
import net.minecraft.network.play.server.S1FPacketSetExperience;
import net.minecraft.network.play.server.S20PacketEntityProperties;
import net.minecraft.network.play.server.S24PacketBlockAction;
import net.minecraft.network.play.server.S2BPacketChangeGameState;
import net.minecraft.network.play.server.S38PacketPlayerListItem;
import net.minecraft.network.play.server.S39PacketPlayerAbilities;
import net.minecraft.network.play.server.S3BPacketScoreboardObjective;
import net.minecraft.network.play.server.S3CPacketUpdateScore;
import net.minecraft.network.play.server.S3DPacketDisplayScoreboard;
import net.minecraft.network.play.server.S3EPacketTeams;
import net.minecraft.potion.PotionEffect;
import net.minecraft.scoreboard.Score;
import net.minecraft.scoreboard.ScoreObjective;
import net.minecraft.scoreboard.ScorePlayerTeam;
import net.minecraft.scoreboard.Scoreboard;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.tileentity.TileEntityChest;
import net.minecraft.tileentity.TileEntityEnderChest;
import net.minecraft.util.ChunkCoordinates;
import net.minecraft.util.IChatComponent;
import net.minecraft.util.MathHelper;
import net.minecraft.util.IChatComponent$Serializer;

/**
 * One moment of the world.
 *
 * <p>Created on the client thread out of copies, while bytes() runs on a worker.
 */
final class StateCapture {
  private static final int METADATA = 0x1C;
  private static final int DISPLAY_SLOTS = 3, MOST_CHAT = 100;

  private static final class Body {
    int id, x, y, z;
    boolean own;

    /**
     * The packets created for an entity whose spawn packet was never seen.
     */
    Packet made, turned, pushed;
    List<DataWatcher$WatchableObject> watched;
    EntityPose pose;
  }

  final StateData data = new StateData();
  private final List<Packet> people = new ArrayList<>();
  private final List<Body> bodies = new ArrayList<>();
  private final List<Packet> equipment = new ArrayList<>(), links = new ArrayList<>(), rest = new ArrayList<>();
  private final List<IChatComponent> lines = new ArrayList<>();
  private int window;

  /**
   * Read a file.
   *
   * <p>Must be called on the client thread.
   */
  StateCapture(Minecraft mc, StateMemory memory) {
    WorldClient world = mc.theWorld;
    EntityClientPlayerMP player = mc.thePlayer;
    for (Object info : player.sendQueue.playerInfoList)
      people.add(new S38PacketPlayerListItem(((GuiPlayerInfo) info).name, true, ((GuiPlayerInfo) info).responseTime));
    // vanilla puts players into this set before they get their id, so they are in it twice and stay when they are gone
    Set<Entity> seen = Collections.newSetFromMap(new IdentityHashMap<>());
    // first, in the order they arrived
    List<Entity> all = new ArrayList<Entity>(world.loadedEntityList);
    all.addAll(((WorldClientAccessor) world).play$entityList());
    for (Entity entity : all)
      if (entity != player && world.getEntityByID(entity.getEntityId()) == entity && seen.add(entity)) entity(entity, memory);
    Body own = new Body();
    own.own = true;
    own.watched = copy(player.getDataWatcher());
    own.id = player.getEntityId();
    own.pose = new EntityPose();
    PoseFields.read(player, own.pose);
    bodies.add(own);
    links(player);
    own(mc, player);
    board(world.getScoreboard());
    world(mc, world, player);
    hud(mc);
  }

  private void entity(Entity e, StateMemory memory) {
    Body body = new Body();
    body.id = e.getEntityId();
    // the memory may still be a few packets behind, so bytes() decides what is left out
    if (!memory.knows(body.id)) body.made = spawn(e);
    // set by the server
    boolean placed = (e.serverPosX | e.serverPosY | e.serverPosZ) != 0;
    body.x = placed ? e.serverPosX : MathHelper.floor_double(e.posX * 32);
    body.y = placed ? e.serverPosY : MathHelper.floor_double(e.posY * 32);
    body.z = placed ? e.serverPosZ : MathHelper.floor_double(e.posZ * 32);
    body.pose = new EntityPose();
    PoseFields.read(e, body.pose);
    boolean gliding = body.pose.glide > 0;
    if (!(e instanceof EntityHanging))
      body.turned = new S18PacketEntityTeleport(body.id, body.x, body.y, body.z,
          angle(gliding ? body.pose.toYaw : e.rotationYaw), angle(gliding ? body.pose.toPitch : e.rotationPitch));
    // keep it for later
    if (e instanceof EntityFishHook || e instanceof EntityBoat || e instanceof EntityMinecart)
      body.pushed = new S12PacketEntityVelocity(body.id, e.motionX, e.motionY, e.motionZ);
    body.watched = copy(e.getDataWatcher());
    bodies.add(body);

    if (e instanceof EntityPlayer) {
      EntityPlayer other = (EntityPlayer) e;
      if (other.isPlayerSleeping() && other.playerLocation != null) links.add(asleep(other));
    }
    if (e instanceof EntityLivingBase) {
      for (int slot = 0; slot < 5; slot++) {
        ItemStack item = ((EntityLivingBase) e).getEquipmentInSlot(slot);
        if (item != null || slot == 0) equipment.add(new S04PacketEntityEquipment(body.id, slot, item));
      }
    }
    links(e);
  }

  private void links(Entity e) {
    if (e.ridingEntity != null) links.add(new S1BPacketEntityAttach(0, e, e.ridingEntity));
    if (e instanceof EntityLiving && ((EntityLiving) e).getLeashed() && ((EntityLiving) e).getLeashedToEntity() != null)
      links.add(new S1BPacketEntityAttach(1, e, ((EntityLiving) e).getLeashedToEntity()));
  }

  private static Packet asleep(EntityPlayer player) {
    ChunkCoordinates bed = player.playerLocation;
    return new S0APacketUseBed(player, bed.posX, bed.posY, bed.posZ);
  }

  private static byte angle(float degrees) {
    return (byte) (int) (degrees * 256 / 360);
  }

  /**
   * Creates the spawn packet of an entity.
   *
   * <p>The entity must not change, as the next relative move counts from its server position.
   */
  private static Packet spawn(Entity e) {
    if (e instanceof EntityPlayer) return new S0CPacketSpawnPlayer((EntityPlayer) e);
    if (e instanceof EntityPainting) return new S10PacketSpawnPainting((EntityPainting) e);
    if (e instanceof EntityXPOrb) return new S11PacketSpawnExperienceOrb((EntityXPOrb) e);
    if (e instanceof EntityLivingBase && net.minecraft.entity.EntityList.getEntityID(e) > 0) return new S0FPacketSpawnMob((EntityLivingBase) e);
    try {
      return ((SpawnReader) new EntityTrackerEntry(e, 0, 0, false)).record$spawnPacket();
    } catch (RuntimeException unknown) {
      // lightning, or an entity of another mod
      return null;
    }
  }

  /**
   * Copies the watched values, which change in place.
   */
  private static List<DataWatcher$WatchableObject> copy(DataWatcher watcher) {
    List<DataWatcher$WatchableObject> all = watcher.getAllWatched();
    if (all == null) return new ArrayList<>();
    for (int i = 0; i < all.size(); i++) {
      DataWatcher$WatchableObject o = all.get(i);
      Object value = o.getObject();
      all.set(i, new DataWatcher$WatchableObject(o.getObjectType(), o.getDataValueId(), value instanceof ItemStack ? ((ItemStack) value).copy() : value));
    }
    return all;
  }

  private void own(Minecraft mc, EntityClientPlayerMP player) {
    links.add(new S20PacketEntityProperties(player.getEntityId(), player.getAttributeMap().getAllAttributes()));
    // its hearts are on the screen
    if (player.ridingEntity instanceof EntityLivingBase)
      links.add(new S20PacketEntityProperties(player.ridingEntity.getEntityId(), ((EntityLivingBase) player.ridingEntity).getAttributeMap().getAllAttributes()));
    if (player.isPlayerSleeping() && player.playerLocation != null) links.add(asleep(player));
    for (Object effect : player.getActivePotionEffects()) links.add(new S1DPacketEntityEffect(player.getEntityId(), (PotionEffect) effect));
    rest.add(new S2BPacketChangeGameState(3, ((ControllerReader) mc.playerController).record$currentGameType().getID()));
    rest.add(new S39PacketPlayerAbilities(player.capabilities));
    rest.add(new S06PacketUpdateHealth(player.getHealth(), player.getFoodStats().getFoodLevel(), player.getFoodStats().getSaturationLevel()));
    rest.add(new S1FPacketSetExperience(player.experience, player.experienceTotal, player.experienceLevel));
    window = player.openContainer == player.inventoryContainer ? 0 : player.openContainer.windowId;
  }

  private void board(Scoreboard board) {
    for (Object objective : board.getScoreObjectives()) links.add(new S3BPacketScoreboardObjective((ScoreObjective) objective, 0));
    for (Object score : board.m_66036315()) links.add(new S3CPacketUpdateScore((Score) score, 0));
    for (int slot = 0; slot < DISPLAY_SLOTS; slot++) {
      ScoreObjective shown = board.getObjectiveInDisplaySlot(slot);
      if (shown != null) links.add(new S3DPacketDisplayScoreboard(slot, shown));
    }
    for (Object team : board.getTeams()) links.add(new S3EPacketTeams((ScorePlayerTeam) team, 0));
  }

  private void world(Minecraft mc, WorldClient world, EntityClientPlayerMP player) {
    rest.add(new S03PacketTimeUpdate(world.getTotalWorldTime(), world.getWorldTime(), world.getGameRules().getGameRuleBooleanValue("doDaylightCycle")));
    ChunkCoordinates spawn = world.getSpawnPoint();
    rest.add(new S05PacketSpawnPosition(spawn.posX, spawn.posY, spawn.posZ));
    rest.add(new S2BPacketChangeGameState(world.getWorldInfo().isRaining() ? 1 : 2, 0));
    rest.add(new S2BPacketChangeGameState(7, ((WorldReader) world).record$rainingStrength()));
    rest.add(new S2BPacketChangeGameState(8, ((WorldReader) world).record$thunderingStrength()));
    for (Object each : world.loadedTileEntityList) {
      TileEntity tile = (TileEntity) each;
      Packet packet = tile.getDescriptionPacket();
      if (packet != null) rest.add(packet);
      int viewers = tile instanceof TileEntityChest ? ((TileEntityChest) tile).numPlayersUsing
          : tile instanceof TileEntityEnderChest ? ((TileEntityEnderChest) tile).f_00240958 : 0;
      if (viewers > 0) rest.add(new S24PacketBlockAction(tile.xCoord, tile.yCoord, tile.zCoord, tile.getBlockType(), 1, viewers));
    }
  }

  private void hud(Minecraft mc) {
    GuiIngameAccessor hud = (GuiIngameAccessor) mc.ingameGUI;
    if (BossStatus.bossName != null && BossStatus.statusBarTime > 0) {
      data.bossName = BossStatus.bossName;
      data.bossHealth = BossStatus.healthScale;
      data.bossTime = BossStatus.statusBarTime;
      data.bossDarkSky = BossStatus.hasColorModifier;
    }
    data.actionBarLeft = Math.max(0, hud.play$recordPlayingUpFor());
    if (data.actionBarLeft > 0) data.actionBar = hud.play$recordPlaying();
    data.actionBarRainbow = hud.play$recordIsPlaying();
    List<ChatLine> chat = ((ChatAccessor) mc.ingameGUI.getChatGUI()).play$chatLines();
    for (ChatLine line : chat.subList(0, Math.min(MOST_CHAT, chat.size()))) {
      StateData.ChatLine copy = new StateData.ChatLine();
      copy.id = line.getChatLineID();
      copy.age = Math.max(0, mc.ingameGUI.getUpdateCounter() - line.getUpdatedCounter());
      data.chat.add(copy);
      lines.add(line.getChatComponent());
    }
  }

  static String json(IChatComponent text) {
    return text == null ? "" : IChatComponent$Serializer.componentToJson(text);
  }

  byte[] bytes(StateMemory memory) throws IOException {
    data.join = memory.join();
    data.respawn = memory.respawn();
    for (int i = 0; i < lines.size(); i++) data.chat.get(i).json = json(lines.get(i));
    List<byte[]> out = data.packets;
    List<Body> known = new ArrayList<>();
    for (Body body : bodies) {
      if (body.own || body.made != null || memory.knows(body.id)) known.add(body);
    }
    for (Packet person : people) out.add(PacketBytes.of(person));
    for (Body body : known) {
      if (body.own) continue;
      byte[] seen = memory.spawn(body.id, body.x, body.y, body.z);
      out.add(seen != null ? seen : PacketBytes.of(body.made));
    }
    for (Body body : known) {
      if (body.turned != null) out.add(PacketBytes.of(body.turned));
      if (body.pushed != null) out.add(PacketBytes.of(body.pushed));
      out.add(PacketBytes.of(METADATA, to -> {
        to.writeInt(body.id);
        DataWatcher.writeWatchedListToPacketBuffer(body.watched, to);
      }));
      data.entities.add(body.pose);
    }
    for (Packet packet : equipment) out.add(PacketBytes.of(packet));
    for (Packet packet : links) out.add(PacketBytes.of(packet));
    for (Packet packet : rest) out.add(PacketBytes.of(packet));
    memory.maps(out);
    if (window != 0) memory.window(window, out);
    return StateCodec.write(data);
  }
}
