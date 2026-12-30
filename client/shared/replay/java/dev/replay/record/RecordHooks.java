package dev.replay.record;

import dev.replay.adapter.Keys;
import dev.replay.engine.EngineImpl;
import dev.sapphire.replay.ReplayState;
import io.netty.channel.Channel;
import java.util.Arrays;
import net.minecraft.client.Minecraft;
import net.minecraft.client.audio.ISound;
import net.minecraft.client.audio.SoundCategory;
import net.minecraft.client.audio.SoundEventAccessorComposite;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.IChatComponent;

/**
 * The entry points of the mixins.
 *
 * <p>There is no recorder while the module is off, and each of these is a single comparison.
 */
public final class RecordHooks {
  /**
   * The recorder, or null if recording is off.
   *
   * <p>Written by the client thread.
   */
  static volatile Recorder recorder;
  private static Thread client;

  /**
   * How deeply printing a chat line has called itself.
   *
   * <p>Other mods print a repeated line again with a count.
   */
  private static int printing;

  private RecordHooks() {}

  /**
   * Returns the recorder. This is also null on other threads.
   */
  private static Recorder here() {
    Recorder r = recorder;
    return r == null || Thread.currentThread() != client ? null : r;
  }

  /**
   * Invoked when recording fails.
   *
   * <p>A failure must not affect the game or the packet that is being applied.
   */
  private static void failed(Recorder r, Throwable why) {
    try {
      r.broken(why);
    } catch (RuntimeException | LinkageError e) {
      EngineImpl.LOG.error("The recorder is switched off", e);
      recorder = null;
    }
  }

  public static void connected(Channel channel) {
    Recorder r = recorder;
    if (r == null || channel == null) return;
    try {
      r.connected(channel);
    } catch (RuntimeException | LinkageError e) {
      EngineImpl.LOG.error("This connection is not recorded", e);
    }
  }

  public static void applying(Object packet) {
    Recorder r = here();
    if (r == null) return;
    try {
      r.applied(packet);
    } catch (RuntimeException | LinkageError e) {
      failed(r, e);
    }
    r.applying = true;
  }

  public static void applied() {
    Recorder r = here();
    if (r == null) return;
    r.applying = false;
    try {
      r.spawned();
    } catch (RuntimeException | LinkageError e) {
      failed(r, e);
    }
  }

  public static void worldLeft() {
    Recorder r = here();
    if (r != null) r.left();
  }

  public static void timer(int ticks, float partial) {
    Recorder r = recorder;
    if (r == null) return;
    client = Thread.currentThread();
    r.applying = false;
    r.timer(ticks, partial);
  }

  public static void tickStart() {
    Recorder r = recorder;
    if (r != null) r.tickStart();
  }

  public static void tickEnd() {
    Recorder r = recorder;
    if (r == null) return;
    try {
      r.tickEnd();
    } catch (RuntimeException | LinkageError e) {
      failed(r, e);
    }
  }

  public static void frame(float partial) {
    Recorder r = recorder;
    if (r != null && r.writes()) r.views.frame(partial);
  }

  public static void fov(float used) {
    Recorder r = recorder;
    if (r != null) r.views.fov(used);
  }

  public static void handFov(float used) {
    Recorder r = recorder;
    if (r != null) r.views.handFov(used);
  }

  public static void bob(float used) {
    Recorder r = recorder;
    if (r != null) r.views.bob(used);
  }

  public static void hud() {
    Recorder r = recorder;
    if (r != null) r.views.hud();
  }

  public static boolean cameraDue() {
    Recorder r = recorder;
    return r != null && r.writes() && r.views.due();
  }

  public static void camera(float partial, float distance) {
    Recorder r = recorder;
    if (r != null && r.writes()) r.views.camera(partial, distance);
  }

  public static void pressed(int keyCode) {
    Recorder r = here();
    if (r == null || ReplayState.active || keyCode == 0) return;
    Minecraft mc = Minecraft.getMinecraft();
    if (keyCode == mc.gameSettings.keyBindAttack.getKeyCode()) r.press(Keys.PRESSED_ATTACK);
    if (keyCode == mc.gameSettings.keyBindUseItem.getKeyCode()) r.press(Keys.PRESSED_USE);
  }

  /**
   * Record a sound in the world that only this client makes.
   */
  public static void ownSound(String name, double x, double y, double z, float volume, float pitch) {
    Recorder r = here();
    if (r != null) r.sound(true, name, x, y, z, volume, pitch);
  }

  public static void ownSound(ISound sound) {
    if (sound != null) ownSound(sound.getSoundLocation().toString(), sound.getXPosF(), sound.getYPosF(), sound.getZPosF(),
        sound.getVolume(), sound.getPitch());
  }

  /**
   * Record any sound.
   *
   * <p>Sounds without a place, such as clicks in menus, are only seen here.
   */
  public static void sound(ISound sound) {
    Recorder r = here();
    if (r == null || r.applying || sound == null || !sound.getAttenuationType().name().equals("NONE")
        || sound.canRepeat() || !r.writes()) return;
    SoundEventAccessorComposite event = Minecraft.getMinecraft().getSoundHandler().getSound(sound.getSoundLocation());
    if (event == null || event.getSoundCategory() == SoundCategory.MUSIC) return;
    r.sound(false, sound.getSoundLocation().toString(), 0, 0, 0, sound.getVolume(), sound.getPitch());
  }

  public static void effect(int type, int x, int y, int z, int data) {
    Recorder r = here();
    if (r != null) r.effect(type, x, y, z, data);
  }

  public static void hitParticle(int x, int y, int z, int face) {
    Recorder r = here();
    if (r != null) r.hit(x, y, z, face);
  }

  public static void crack(int breaker, int x, int y, int z, int stage) {
    Recorder r = here();
    if (r == null) return;
    Minecraft mc = Minecraft.getMinecraft();
    if (mc.thePlayer != null && breaker == mc.thePlayer.getEntityId()) r.crack(x, y, z, stage);
  }

  /**
   * Record that a block of the client's world was set.
   */
  public static void block(int x, int y, int z, int state, int flags) {
    Recorder r = here();
    if (r != null) r.block(x, y, z, state, flags);
  }

  /**
   * Record that the player closed a window.
   */
  public static void closed(int window) {
    Recorder r = here();
    if (r != null && window != 0) r.asPacket(0x2E, window);
  }

  /**
   * Record the particles of a critical (4) or enchanted (5) hit by the player.
   */
  public static void critical(int entity, int kind) {
    Recorder r = here();
    if (r == null) return;
    int[] bytes = new int[7];
    int n = 0;
    bytes[n++] = 0x0B;
    for (; (entity & ~0x7F) != 0; entity >>>= 7) bytes[n++] = entity & 0x7F | 0x80;
    bytes[n++] = entity;
    bytes[n++] = kind;
    r.asPacket(Arrays.copyOf(bytes, n));
  }

  /**
   * Record that the player hits another player.
   */
  public static void attack(Entity target) {
    Recorder r = here();
    if (r != null && target instanceof EntityPlayer) r.attack(target.getEntityId());
  }

  /**
   * Invoked when a line is about to be printed.
   *
   * <p>This has to be followed by {@code printed}.
   */
  public static void printing(IChatComponent text) {
    if (printing++ > 0 || text == null) return;
    Recorder r = here();
    if (r != null) r.chatText(text.getUnformattedText());
  }

  public static void printed() {
    printing--;
  }

  /**
   * Record a line on its way into the chat, as it is shown there.
   */
  public static void chatLine(int id, String json) {
    Recorder r = here();
    if (r != null) r.chat(id, json, printing > 1);
  }

  public static boolean on() {
    return recorder != null;
  }

  public static void actionBar(String text, boolean rainbow) {
    Recorder r = here();
    if (r != null) r.actionBar(text, rainbow);
  }
}
