package dev.replay.format;

import dev.replay.adapter.PlayerSnapshot;
import dev.replay.adapter.ScreenState;
import dev.replay.adapter.ViewSample;
import java.io.IOException;

/**
 * Reads and writes the payloads which are not simple. The others are described in {@link LogType}.
 *
 * <p>Writers append to the output. Readers only change the fields they find.
 */
public final class EntryCodec {
  private static final int ALL_PLAYER = 0x7FFFFFFF;
  private static final int MAX_ITEMS = 4096;
  private static final int MAX_TEXT = 32 * 1024;

  private EntryCodec() {}

  /**
   * Write a {@code TICK} without the slots, as a varint mask and the marked fields.
   *
   * <p>{@code PlayerSnapshot.tick} is not stored, as it is the tick of the entry.
   *
   * @param p The previous player, or null to write every field.
   */
  public static void writePlayer(ByteWriter out, PlayerSnapshot p, PlayerSnapshot n) {
    int mask = p == null ? ALL_PLAYER : changes(p, n);
    out.varint(mask);
    if ((mask & 1) != 0) out.varint(n.flags);
    if ((mask & 1 << 1) != 0) out.svarint(n.heldSlot);
    if ((mask & 1 << 2) != 0) out.svarint(n.itemUseLeft);
    if ((mask & 1 << 3) != 0) out.svarint(n.swingTicks);
    if ((mask & 1 << 4) != 0) out.svarint(n.hudTicks);
    if ((mask & 1 << 5) != 0) out.f64(n.x);
    if ((mask & 1 << 6) != 0) out.f64(n.y);
    if ((mask & 1 << 7) != 0) out.f64(n.z);
    if ((mask & 1 << 8) != 0) out.f64(n.capeX);
    if ((mask & 1 << 9) != 0) out.f64(n.capeY);
    if ((mask & 1 << 10) != 0) out.f64(n.capeZ);
    if ((mask & 1 << 11) != 0) out.f32(n.vx);
    if ((mask & 1 << 12) != 0) out.f32(n.vy);
    if ((mask & 1 << 13) != 0) out.f32(n.vz);
    if ((mask & 1 << 14) != 0) out.f32(n.yaw);
    if ((mask & 1 << 15) != 0) out.f32(n.pitch);
    if ((mask & 1 << 16) != 0) out.f32(n.bodyYaw);
    if ((mask & 1 << 17) != 0) out.f32(n.armYaw);
    if ((mask & 1 << 18) != 0) out.f32(n.armPitch);
    if ((mask & 1 << 19) != 0) out.f32(n.bob);
    if ((mask & 1 << 20) != 0) out.f32(n.tilt);
    if ((mask & 1 << 21) != 0) out.f32(n.walked);
    if ((mask & 1 << 22) != 0) out.f32(n.limbSwing);
    if ((mask & 1 << 23) != 0) out.f32(n.limbAmount);
    if ((mask & 1 << 24) != 0) out.f32(n.swing);
    if ((mask & 1 << 25) != 0) out.f32(n.equip);
    if ((mask & 1 << 26) != 0) out.f32(n.portal);
    if ((mask & 1 << 27) != 0) out.f32(n.fog);
    if ((mask & 1 << 28) != 0) out.f32(n.torch);
    if ((mask & 1 << 29) != 0) out.f32(n.handFov);
    if ((mask & 1 << 30) != 0) out.f32(n.bossTint);
  }

  private static int changes(PlayerSnapshot p, PlayerSnapshot n) {
    int mask = p.flags != n.flags ? 1 : 0;
    if (p.heldSlot != n.heldSlot) mask |= 1 << 1;
    if (p.itemUseLeft != n.itemUseLeft) mask |= 1 << 2;
    if (p.swingTicks != n.swingTicks) mask |= 1 << 3;
    if (p.hudTicks != n.hudTicks) mask |= 1 << 4;
    if (p.x != n.x) mask |= 1 << 5;
    if (p.y != n.y) mask |= 1 << 6;
    if (p.z != n.z) mask |= 1 << 7;
    if (p.capeX != n.capeX) mask |= 1 << 8;
    if (p.capeY != n.capeY) mask |= 1 << 9;
    if (p.capeZ != n.capeZ) mask |= 1 << 10;
    if (p.vx != n.vx) mask |= 1 << 11;
    if (p.vy != n.vy) mask |= 1 << 12;
    if (p.vz != n.vz) mask |= 1 << 13;
    if (p.yaw != n.yaw) mask |= 1 << 14;
    if (p.pitch != n.pitch) mask |= 1 << 15;
    if (p.bodyYaw != n.bodyYaw) mask |= 1 << 16;
    if (p.armYaw != n.armYaw) mask |= 1 << 17;
    if (p.armPitch != n.armPitch) mask |= 1 << 18;
    if (p.bob != n.bob) mask |= 1 << 19;
    if (p.tilt != n.tilt) mask |= 1 << 20;
    if (p.walked != n.walked) mask |= 1 << 21;
    if (p.limbSwing != n.limbSwing) mask |= 1 << 22;
    if (p.limbAmount != n.limbAmount) mask |= 1 << 23;
    if (p.swing != n.swing) mask |= 1 << 24;
    if (p.equip != n.equip) mask |= 1 << 25;
    if (p.portal != n.portal) mask |= 1 << 26;
    if (p.fog != n.fog) mask |= 1 << 27;
    if (p.torch != n.torch) mask |= 1 << 28;
    if (p.handFov != n.handFov) mask |= 1 << 29;
    if (p.bossTint != n.bossTint) mask |= 1 << 30;
    return mask;
  }

  public static void readPlayer(ByteReader in, PlayerSnapshot s) throws IOException {
    int mask = in.varint();
    if ((mask & 1) != 0) s.flags = in.varint();
    if ((mask & 1 << 1) != 0) s.heldSlot = in.svarint();
    if ((mask & 1 << 2) != 0) s.itemUseLeft = in.svarint();
    if ((mask & 1 << 3) != 0) s.swingTicks = in.svarint();
    if ((mask & 1 << 4) != 0) s.hudTicks = in.svarint();
    if ((mask & 1 << 5) != 0) s.x = coordinate(in);
    if ((mask & 1 << 6) != 0) s.y = coordinate(in);
    if ((mask & 1 << 7) != 0) s.z = coordinate(in);
    if ((mask & 1 << 8) != 0) s.capeX = coordinate(in);
    if ((mask & 1 << 9) != 0) s.capeY = coordinate(in);
    if ((mask & 1 << 10) != 0) s.capeZ = coordinate(in);
    if ((mask & 1 << 11) != 0) s.vx = number(in);
    if ((mask & 1 << 12) != 0) s.vy = number(in);
    if ((mask & 1 << 13) != 0) s.vz = number(in);
    if ((mask & 1 << 14) != 0) s.yaw = number(in);
    if ((mask & 1 << 15) != 0) s.pitch = number(in);
    if ((mask & 1 << 16) != 0) s.bodyYaw = number(in);
    if ((mask & 1 << 17) != 0) s.armYaw = number(in);
    if ((mask & 1 << 18) != 0) s.armPitch = number(in);
    if ((mask & 1 << 19) != 0) s.bob = number(in);
    if ((mask & 1 << 20) != 0) s.tilt = number(in);
    if ((mask & 1 << 21) != 0) s.walked = number(in);
    if ((mask & 1 << 22) != 0) s.limbSwing = number(in);
    if ((mask & 1 << 23) != 0) s.limbAmount = number(in);
    if ((mask & 1 << 24) != 0) s.swing = number(in);
    if ((mask & 1 << 25) != 0) s.equip = number(in);
    if ((mask & 1 << 26) != 0) s.portal = number(in);
    if ((mask & 1 << 27) != 0) s.fog = number(in);
    if ((mask & 1 << 28) != 0) s.torch = number(in);
    if ((mask & 1 << 29) != 0) s.handFov = number(in);
    if ((mask & 1 << 30) != 0) s.bossTint = number(in);
  }

  /**
   * Write the slots after the player, as the varint count and then the slot (svarint), the length (varint) and the item
   * of each.
   */
  public static void writeSlot(ByteWriter out, int slot, byte[] item) {
    out.svarint(slot).varint(item.length).bytes(item, 0, item.length);
  }

  /**
   * Marks fields written after everything else. Versions before 2026.12.25 read the rest and ignore these.
   */
  private static final int MORE = 64;

  /**
   * Write a {@code VIEW} without its {@code sub}, as a mask (u8) and the marked fields.
   *
   * @param p The previous sample, or null to write every field.
   */
  public static void writeView(ByteWriter out, ViewSample p, ViewSample n) {
    int mask = 0;
    if (p == null || p.yaw != n.yaw) mask |= 1;
    if (p == null || p.pitch != n.pitch) mask |= 2;
    if (p == null || p.yawOffset != n.yawOffset) mask |= 4;
    if (p == null || p.pitchOffset != n.pitchOffset) mask |= 8;
    if (p == null || p.fov != n.fov) mask |= 16;
    if (p == null || p.perspective != n.perspective) mask |= 32;
    int more = 0;
    if (p == null || p.handFov != n.handFov) more |= 1;
    if (p == null || p.orbit != n.orbit) more |= 2;
    if (p == null || p.bob != n.bob) more |= 4;
    if (p == null || p.handBob != n.handBob) more |= 8;
    if (p == null || p.hudHidden != n.hudHidden) more |= 16;
    if (more != 0) mask |= MORE;
    out.u8(mask);
    if ((mask & 1) != 0) out.f32(n.yaw);
    if ((mask & 2) != 0) out.f32(n.pitch);
    if ((mask & 4) != 0) out.f32(n.yawOffset);
    if ((mask & 8) != 0) out.f32(n.pitchOffset);
    if ((mask & 16) != 0) out.f32(n.fov);
    if ((mask & 32) != 0) out.u8(n.perspective);
    if (more == 0) return;
    out.u8(more);
    if ((more & 1) != 0) out.f32(n.handFov);
    if ((more & 2) != 0) out.f32(n.orbit);
    if ((more & 4) != 0) out.f32(n.bob);
    if ((more & 8) != 0) out.f32(n.handBob);
    if ((more & 16) != 0) out.u8(n.hudHidden ? 1 : 0);
  }

  public static void readView(ByteReader in, ViewSample s) throws IOException {
    int mask = in.u8();
    if ((mask & 1) != 0) s.yaw = number(in);
    if ((mask & 2) != 0) s.pitch = number(in);
    if ((mask & 4) != 0) s.yawOffset = number(in);
    if ((mask & 8) != 0) s.pitchOffset = number(in);
    if ((mask & 16) != 0) s.fov = number(in);
    if ((mask & 32) != 0) s.perspective = in.u8();
    if ((mask & MORE) == 0) return;
    int more = in.u8();
    if ((more & 1) != 0) s.handFov = number(in);
    if ((more & 2) != 0) s.orbit = number(in);
    if ((more & 4) != 0) s.bob = number(in);
    if ((more & 8) != 0) s.handBob = number(in);
    if ((more & 16) != 0) s.hudHidden = in.u8() != 0;
  }

  public static void writeScreen(ByteWriter out, ScreenState s) {
    out.u8(s.kind).string(s.type);
    out.u8((s.debug ? 1 : 0) | (s.hudHidden ? 2 : 0) | (s.tabList ? 4 : 0) | (s.sapphireHudHidden ? 8 : 0));
    out.svarint(s.creativeTab).svarint(s.chatScroll).svarint(s.dragMode).f32(s.creativeScroll);
    out.varint(s.dragSlots.length);
    for (int slot : s.dragSlots) out.svarint(slot);
    out.varint(s.texts.length);
    for (String text : s.texts) out.string(text);
    out.varint(s.scrolls.length);
    for (int scroll : s.scrolls) out.svarint(scroll);
  }

  public static void readScreen(ByteReader in, ScreenState s) throws IOException {
    s.kind = in.u8();
    s.type = in.string(MAX_TEXT);
    int flags = in.u8();
    s.debug = (flags & 1) != 0;
    s.hudHidden = (flags & 2) != 0;
    s.tabList = (flags & 4) != 0;
    s.sapphireHudHidden = (flags & 8) != 0;
    s.creativeTab = in.svarint();
    s.chatScroll = in.svarint();
    s.dragMode = in.svarint();
    s.creativeScroll = number(in);
    s.dragSlots = numbers(in);
    String[] texts = new String[count(in)];
    for (int i = 0; i < texts.length; i++) texts[i] = in.string(MAX_TEXT);
    s.texts = texts;
    s.scrolls = numbers(in);
  }

  private static int count(ByteReader in) throws IOException {
    int count = in.varint();
    if (count < 0 || count > MAX_ITEMS || count > in.remaining()) throw new IOException(count + " entries");
    return count;
  }

  private static int[] numbers(ByteReader in) throws IOException {
    int[] values = new int[count(in)];
    for (int i = 0; i < values.length; i++) values[i] = in.svarint();
    return values;
  }

  private static double coordinate(ByteReader in) throws IOException {
    double v = in.f64();
    if (!(Math.abs(v) <= 3.2e7)) throw new IOException("coordinate " + v);
    return v;
  }

  private static float number(ByteReader in) throws IOException {
    float v = in.f32();
    if (Float.isNaN(v) || Float.isInfinite(v)) throw new IOException("number " + v);
    return v;
  }
}
