package dev.replay.format;

import dev.replay.format.StateData.ChatLine;
import dev.replay.format.StateData.EntityPose;
import dev.replay.format.StateData.HudValue;
import java.io.IOException;

/**
 * Reads and writes {@link StateData} as sections with an id (u8), a length (i32) and content. Unknown sections are
 * skipped.
 */
public final class StateCodec {
  private static final int BASE = 1, PACKETS = 3, PLAYER = 4, HUD = 5, ENTITIES = 6, MISC = 7, VALUES = 8;

  /**
   * The limits against hostile files.
   */
  static final int MAX_PACKETS = 65_536, MAX_PACKET = 2 << 20, MAX_SLOTS = 4096, MAX_ITEM = 32_768, MAX_TEXT = 32_768,
      MAX_CHAT = 100, MAX_ENTITIES = 4096, MAX_PREDICTED = 4096, MAX_VALUES = 256;

  private StateCodec() {}

  public static byte[] write(StateData s) {
    ByteWriter out = new ByteWriter(16_384);
    int at = begin(out, BASE);
    bytes(out, s.join);
    bytes(out, s.respawn);
    end(out, at);

    at = begin(out, PACKETS);
    out.varint(s.packets.size());
    for (byte[] packet : s.packets) bytes(out, packet);
    end(out, at);

    at = begin(out, PLAYER);
    EntryCodec.writePlayer(out, null, s.player);
    out.varint(s.slots.length);
    for (int i = 0; i < s.slots.length; i++) EntryCodec.writeSlot(out, s.slots[i], s.items[i]);
    EntryCodec.writeView(out, null, s.view);
    end(out, at);

    at = begin(out, HUD);
    out.string(s.bossName).f32(s.bossHealth).varint(s.bossTime).u8(s.bossDarkSky ? 1 : 0);
    out.string(s.title).string(s.subtitle).string(s.tabHeader).string(s.tabFooter);
    out.svarint(s.titleLeft).svarint(s.titleFadeIn).svarint(s.titleStay).svarint(s.titleFadeOut);
    out.string(s.actionBar).svarint(s.actionBarLeft).u8(s.actionBarRainbow ? 1 : 0);
    int lines = Math.min(MAX_CHAT, s.chat.size());
    out.varint(lines);
    for (ChatLine line : s.chat.subList(0, lines)) out.svarint(line.id).varint(line.age).string(line.json);
    end(out, at);

    at = begin(out, ENTITIES);
    int entities = Math.min(MAX_ENTITIES, s.entities.size());
    out.varint(entities);
    for (EntityPose e : s.entities.subList(0, entities)) pose(out, e);
    end(out, at);

    at = begin(out, MISC);
    EntryCodec.writeScreen(out, s.screen);
    bytes(out, s.window);
    bytes(out, s.pack);
    out.varint(s.heldKeys).varint(s.clicks.length);
    for (int click : s.clicks) out.varint(click);
    int predicted = Math.min(MAX_PREDICTED, s.predicted.size());
    out.varint(predicted);
    for (int[] p : s.predicted.subList(0, predicted)) out.svarint(p[0]).svarint(p[1]).svarint(p[2]).varint(p[3]);
    end(out, at);

    if (!s.hud.isEmpty()) {
      at = begin(out, VALUES);
      out.varint(s.hud.size());
      for (HudValue v : s.hud) out.varint(v.id).varint(v.age).string(v.text);
      end(out, at);
    }
    return out.toByteArray();
  }

  public static StateData read(byte[] data) throws IOException {
    StateData s = new StateData();
    ByteReader all = new ByteReader(data, 0, data.length);
    while (all.remaining() > 0) {
      int id = all.u8();
      int length = all.i32();
      if (length < 0 || length > all.remaining()) throw new IOException("state section " + id + " of " + length + " bytes");
      section(s, id, new ByteReader(data, all.position, length));
      all.position += length;
    }
    return s;
  }

  private static void section(StateData s, int id, ByteReader in) throws IOException {
    switch (id) {
      case BASE:
        s.join = bytes(in, MAX_PACKET);
        s.respawn = bytes(in, MAX_PACKET);
        break;
      case PACKETS:
        for (int left = count(in, MAX_PACKETS); left > 0; left--) {
          byte[] packet = bytes(in, MAX_PACKET);
          if (packet != null) s.packets.add(packet);
        }
        break;
      case PLAYER:
        EntryCodec.readPlayer(in, s.player);
        int slots = count(in, MAX_SLOTS);
        s.slots = new int[slots];
        s.items = new byte[slots][];
        for (int i = 0; i < slots; i++) {
          s.slots[i] = in.svarint();
          s.items[i] = in.bytes(count(in, MAX_ITEM));
        }
        EntryCodec.readView(in, s.view);
        break;
      case HUD:
        s.bossName = in.string(MAX_TEXT);
        s.bossHealth = in.f32();
        s.bossTime = in.varint();
        s.bossDarkSky = in.u8() != 0;
        s.title = in.string(MAX_TEXT);
        s.subtitle = in.string(MAX_TEXT);
        s.tabHeader = in.string(MAX_TEXT);
        s.tabFooter = in.string(MAX_TEXT);
        s.titleLeft = in.svarint();
        s.titleFadeIn = in.svarint();
        s.titleStay = in.svarint();
        s.titleFadeOut = in.svarint();
        s.actionBar = in.string(MAX_TEXT);
        s.actionBarLeft = in.svarint();
        s.actionBarRainbow = in.u8() != 0;
        for (int left = count(in, MAX_CHAT); left > 0; left--) {
          ChatLine line = new ChatLine();
          line.id = in.svarint();
          line.age = in.varint();
          line.json = in.string(MAX_TEXT);
          s.chat.add(line);
        }
        break;
      case ENTITIES:
        for (int left = count(in, MAX_ENTITIES); left > 0; left--) s.entities.add(pose(in));
        break;
      case MISC:
        EntryCodec.readScreen(in, s.screen);
        s.window = orEmpty(bytes(in, 64));
        s.pack = orEmpty(bytes(in, 64));
        s.heldKeys = in.varint();
        s.clicks = new int[count(in, 1024)];
        for (int i = 0; i < s.clicks.length; i++) s.clicks[i] = in.varint();
        for (int left = count(in, MAX_PREDICTED); left > 0; left--)
          s.predicted.add(new int[] {in.svarint(), in.svarint(), in.svarint(), in.varint()});
        break;
      case VALUES:
        for (int left = count(in, MAX_VALUES); left > 0; left--)
          s.hud.add(new HudValue(in.varint(), in.varint(), in.string(MAX_TEXT)));
        break;
      default:                                   // from a newer version
    }
  }

  private static void pose(ByteWriter out, EntityPose e) {
    out.svarint(e.id).varint(e.flags).varint(e.age);
    out.f64(e.x).f64(e.y).f64(e.z).f64(e.prevX).f64(e.prevY).f64(e.prevZ);
    out.f32(e.yaw).f32(e.pitch).f32(e.prevYaw).f32(e.prevPitch).f64(e.motionX).f64(e.motionY).f64(e.motionZ);
    if ((e.flags & EntityPose.LIVING) == 0) return;
    out.varint(e.glide);
    if (e.glide > 0) out.f64(e.toX).f64(e.toY).f64(e.toZ).f32(e.toYaw).f32(e.toPitch);
    out.f32(e.limbSwing).f32(e.limbAmount).f32(e.prevLimbAmount).f32(e.body).f32(e.prevBody).f32(e.head).f32(e.prevHead);
    out.f32(e.swing).f32(e.prevSwing).svarint(e.swingTicks);
    out.varint(e.hurtTime).varint(e.maxHurtTime).varint(e.deathTime).f32(e.hurtYaw);
  }

  private static EntityPose pose(ByteReader in) throws IOException {
    EntityPose e = new EntityPose();
    e.id = in.svarint();
    e.flags = in.varint();
    e.age = in.varint();
    e.x = in.f64(); e.y = in.f64(); e.z = in.f64();
    e.prevX = in.f64(); e.prevY = in.f64(); e.prevZ = in.f64();
    e.yaw = in.f32(); e.pitch = in.f32(); e.prevYaw = in.f32(); e.prevPitch = in.f32();
    e.motionX = in.f64(); e.motionY = in.f64(); e.motionZ = in.f64();
    if ((e.flags & EntityPose.LIVING) == 0) return e;
    e.glide = in.varint();
    if (e.glide > 0) {
      e.toX = in.f64(); e.toY = in.f64(); e.toZ = in.f64();
      e.toYaw = in.f32(); e.toPitch = in.f32();
    }
    e.limbSwing = in.f32(); e.limbAmount = in.f32(); e.prevLimbAmount = in.f32();
    e.body = in.f32(); e.prevBody = in.f32(); e.head = in.f32(); e.prevHead = in.f32();
    e.swing = in.f32(); e.prevSwing = in.f32(); e.swingTicks = in.svarint();
    e.hurtTime = in.varint(); e.maxHurtTime = in.varint(); e.deathTime = in.varint(); e.hurtYaw = in.f32();
    return e;
  }

  private static int begin(ByteWriter out, int id) {
    out.u8(id).i32(0);
    return out.size;
  }

  private static void end(ByteWriter out, int start) {
    int end = out.size;
    out.size = start - 4;
    out.i32(end - start);
    out.size = end;
  }

  /**
   * Write the length plus one as a varint, or 0 for null.
   */
  private static void bytes(ByteWriter out, byte[] v) {
    if (v == null) out.varint(0);
    else out.varint(v.length + 1).bytes(v, 0, v.length);
  }

  private static byte[] bytes(ByteReader in, int max) throws IOException {
    int length = in.varint() - 1;
    if (length == -1) return null;
    if (length < 0 || length > max) throw new IOException(length + " bytes in a state");
    return in.bytes(length);
  }

  private static byte[] orEmpty(byte[] v) {
    return v == null ? new byte[0] : v;
  }

  private static int count(ByteReader in, int max) throws IOException {
    int count = in.varint();
    if (count < 0 || count > max) throw new IOException(count + " items in a state");
    return count;
  }
}
