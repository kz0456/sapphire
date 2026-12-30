package dev.replay.v;

import dev.replay.adapter.CaptureAdapter;
import dev.replay.adapter.ColumnData;
import dev.replay.adapter.Keys;
import dev.replay.adapter.PlayerSnapshot;
import dev.replay.adapter.ScreenState;
import dev.replay.adapter.SlotSink;
import dev.replay.adapter.ViewSample;
import dev.replay.adapter.WorldState;
import dev.replay.format.FileInfo;
import dev.replay.record.GameInfo;
import dev.replay.record.OwnBlocks;
import dev.replay.record.StateMemory;
import com.mojang.authlib.GameProfile;
import com.mojang.authlib.properties.Property;
import io.netty.channel.Channel;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.block.Block;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.settings.GameSettings;
import net.minecraft.entity.Entity;
import net.minecraft.network.Packet;
import org.lwjgl.input.Mouse;

public final class CaptureAdapterImpl implements CaptureAdapter, GameInfo {
  private final StateMemory memory = new StateMemory(new WireAdapterImpl());
  private final SlotReader slots = new SlotReader();

  @Override
  public byte[] encode(Object packet) throws IOException {
    return PacketBytes.of((Packet) packet);
  }

  @Override
  public boolean player(PlayerSnapshot s) {
    Minecraft mc = Minecraft.getMinecraft();
    if (mc.thePlayer == null || mc.theWorld == null) return false;
    PlayerFields.read(mc.thePlayer, s);
    return true;
  }

  @Override
  public void slots(boolean all, SlotSink out) {
    slots.read(Minecraft.getMinecraft().thePlayer, all, out);
  }

  @Override
  public WorldState captureState() {
    Minecraft mc = Minecraft.getMinecraft();
    StateCapture capture = new StateCapture(mc, memory);
    PlayerFields.read(mc.thePlayer, capture.data.player);
    screen(capture.data.screen);
    capture.data.heldKeys = heldKeys();
    view(capture.data.view, 1);
    List<Integer> numbers = new ArrayList<>();
    List<byte[]> items = new ArrayList<>();
    new SlotReader().read(mc.thePlayer, true, (slot, item) -> {
      numbers.add(slot);
      items.add(item);
    });
    capture.data.slots = new int[numbers.size()];
    for (int i = 0; i < capture.data.slots.length; i++) capture.data.slots[i] = numbers.get(i);
    capture.data.items = items.toArray(new byte[0][]);
    WorldState state = new WorldState();
    state.parts = capture;
    for (int[] at : OwnBlocks.all())
      state.predicted.add(new int[] {at[0], at[1], at[2], Block.getIdFromBlock(mc.theWorld.getBlock(at[0], at[1], at[2])) << 4 | mc.theWorld.getBlockMetadata(at[0], at[1], at[2])});
    return state;
  }

  @Override
  public byte[] encodeState(WorldState state) throws IOException {
    StateCapture capture = (StateCapture) state.parts;
    capture.data.predicted = state.predicted;
    return capture.bytes(memory);
  }

  @Override
  public void applied(byte[] packet, int off, int len) {
    memory.applied(packet, off, len);
  }

  @Override
  public void forgetApplied() {
    memory.forget();
  }

  @Override
  public void view(ViewSample out, float partial) {
    Minecraft mc = Minecraft.getMinecraft();
    Entity eyes = mc.renderViewEntity;
    if (eyes == null) return;
    out.yaw = eyes.prevRotationYaw + (eyes.rotationYaw - eyes.prevRotationYaw) * partial;
    out.pitch = eyes.prevRotationPitch + (eyes.rotationPitch - eyes.prevRotationPitch) * partial;
    out.yawOffset = out.pitchOffset = 0;
    out.fov = mc.gameSettings.fovSetting;
    out.perspective = mc.gameSettings.thirdPersonView;
    ScaledResolution size = new ScaledResolution(mc, mc.displayWidth, mc.displayHeight);
    out.guiScale = size.getScaleFactor();
    out.cursor = mc.currentScreen != null;
    out.cursorX = (float) (Mouse.getX() * size.getScaledWidth_double() / mc.displayWidth - size.getScaledWidth_double() / 2);
    out.cursorY = (float) (size.getScaledHeight_double() / 2 - Mouse.getY() * size.getScaledHeight_double() / mc.displayHeight);
  }

  @Override
  public void screen(ScreenState out) {
    ScreenReader.read(Minecraft.getMinecraft(), out);
  }

  @Override
  public int heldKeys() {
    GameSettings s = Minecraft.getMinecraft().gameSettings;
    return (s.keyBindForward.getIsKeyPressed() ? Keys.FORWARD : 0) | (s.keyBindBack.getIsKeyPressed() ? Keys.BACK : 0)
        | (s.keyBindLeft.getIsKeyPressed() ? Keys.LEFT : 0) | (s.keyBindRight.getIsKeyPressed() ? Keys.RIGHT : 0)
        | (s.keyBindJump.getIsKeyPressed() ? Keys.JUMP : 0) | (s.keyBindSneak.getIsKeyPressed() ? Keys.SNEAK : 0)
        | (s.keyBindSprint.getIsKeyPressed() ? Keys.SPRINT : 0) | (s.keyBindAttack.getIsKeyPressed() ? Keys.ATTACK : 0)
        | (s.keyBindUseItem.getIsKeyPressed() ? Keys.USE : 0);
  }

  @Override
  public void describe(FileInfo info) {
    Minecraft mc = Minecraft.getMinecraft();
    if (mc.thePlayer == null) return;
    info.entityId = mc.thePlayer.getEntityId();
    GameProfile profile = mc.thePlayer.getGameProfile();
    info.player.name = profile.getName();
    info.player.uuid = profile.getId();
    GameProfile full = mc.getSession().getProfile();
    for (Property property : (profile.getProperties().isEmpty() ? full : profile).getProperties().values())
      info.player.skin.put(property.getName(), new String[] {property.getValue(), property.getSignature()});
    ServerData server = mc.getCurrentServerData();
    info.server = mc.isIntegratedServerRunning() ? "" : server == null ? "?" : server.serverIP;
  }

  @Override
  public void window(FileInfo info) {
    Minecraft mc = Minecraft.getMinecraft();
    info.width = mc.displayWidth;
    info.height = mc.displayHeight;
    info.guiScale = new ScaledResolution(mc, mc.displayWidth, mc.displayHeight).getScaleFactor();
    info.fovSetting = mc.gameSettings.fovSetting;
    info.viewBob = mc.gameSettings.viewBobbing;
    info.renderDistance = mc.gameSettings.renderDistanceChunks;
  }

  @Override
  public int playerId() {
    Minecraft mc = Minecraft.getMinecraft();
    return mc.thePlayer == null ? -1 : mc.thePlayer.getEntityId();
  }

  @Override
  public int blockId(int x, int y, int z) {
    return Block.getIdFromBlock(Minecraft.getMinecraft().theWorld.getBlock(x, y, z));
  }

  @Override
  public Channel channel() {
    return LateReader.channel();
  }

  @Override
  public void missed(Consumer<byte[]> packets) throws IOException {
    LateReader.missed(packets);
  }

  @Override
  public List<int[]> columns() {
    return LateReader.columns();
  }

  @Override
  public ColumnData column(int x, int z) {
    return LateReader.column(x, z);
  }
}
