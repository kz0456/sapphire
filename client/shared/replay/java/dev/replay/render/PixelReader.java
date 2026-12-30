package dev.replay.render;

import java.nio.ByteBuffer;
import java.util.ArrayDeque;
import java.util.function.IntPredicate;
import net.fabricmc.loader.api.FabricLoader;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL30;

/**
 * Copies pictures from the graphics card without waiting for them.
 *
 * <p>Call {@link #start} now and {@link #finish} some pictures later. The renderer has 8 places for this for the whole
 * game, so nobody may use more than 3 at once. Must be called on the client thread.
 */
public final class PixelReader {
  /**
   * The value of {@code GL_PIXEL_PACK_BUFFER}.
   */
  private static final int PACK = 0x88EB;
  private static final int BGRA = 0x80E1;
  private static final int READ_WRITE = 0x88BA;
  private static final int STREAM_READ = 0x88E1;
  private static final int UNTOUCHED = 0x5A17C3E9;
  private static final int MOST = 3;
  private static final IntPredicate ARRIVED =
      (IntPredicate) FabricLoader.getInstance().getObjectShare().get("astatine:pixelsArrived");

  /**
   * A buffer that a picture is copied into.
   */
  public static final class Slot {
    private int buffer;

    /**
     * The finished picture.
     *
     * <p>Any thread can read this until the slot is given back.
     */
    public ByteBuffer pixels;
  }

  private final int width;
  private final int height;
  private final int bytes;
  private final Slot[] slots;
  private final ArrayDeque<Slot> idle = new ArrayDeque<>();
  private final ArrayDeque<Slot> started = new ArrayDeque<>();

  public PixelReader(int width, int height, int count) {
    this.width = width;
    this.height = height;
    bytes = width * height * 4;
    slots = new Slot[count];
    for (int i = 0; i < count; i++) {
      Slot slot = slots[i] = new Slot();
      slot.buffer = GL15.glGenBuffers();
      GL15.glBindBuffer(PACK, slot.buffer);
      GL15.glBufferData(PACK, (long) bytes, STREAM_READ);
      idle.add(slot);
    }
    GL15.glBindBuffer(PACK, 0);
  }

  /**
   * Returns the number of pictures that were started but not finished.
   */
  public int pending() {
    return started.size();
  }

  /**
   * Whether a buffer is free.
   */
  public boolean ready() {
    return !idle.isEmpty() && started.size() < MOST;
  }

  /**
   * Whether {@link #finish} can return the oldest started picture without waiting.
   *
   * <p>This is always true with a renderer that cannot tell.
   */
  public boolean arrived() {
    return ARRIVED == null || started.isEmpty() || ARRIVED.test(started.peek().buffer);
  }

  /**
   * Start reading the lower left part of a framebuffer.
   *
   * <p>May only be called when {@link #ready}.
   */
  public void start(int framebuffer) {
    if (!ready()) throw new IllegalStateException("No free slot");
    Slot slot = idle.remove();
    int before = GL11.glGetInteger(GL30.GL_FRAMEBUFFER_BINDING);
    GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, framebuffer);
    GL15.glBindBuffer(PACK, slot.buffer);
    // OpenGL errors are never reported here, so a mark shows whether pixels arrived
    ByteBuffer memory = GL15.glMapBuffer(PACK, READ_WRITE, bytes, null);
    if (memory != null) memory.putInt(0, UNTOUCHED).putInt(bytes - 4, UNTOUCHED);
    GL15.glUnmapBuffer(PACK);
    GL11.glPixelStorei(GL11.GL_PACK_ALIGNMENT, 4);
    GL11.glReadPixels(0, 0, width, height, BGRA, GL11.GL_UNSIGNED_BYTE, 0L);
    GL15.glBindBuffer(PACK, 0);
    GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, before);
    started.add(slot);
  }

  /**
   * Returns the oldest started picture, waiting for it if needed.
   *
   * <p>Its pixels are BGRA with the lowest row first, or null if they did not arrive.
   */
  public Slot finish() {
    Slot slot = started.remove();
    GL15.glBindBuffer(PACK, slot.buffer);
    ByteBuffer pixels = GL15.glMapBuffer(PACK, READ_WRITE, bytes, null);
    GL15.glBindBuffer(PACK, 0);
    boolean came = pixels != null && (pixels.getInt(0) != UNTOUCHED || pixels.getInt(bytes - 4) != UNTOUCHED);
    if (came) pixels.position(0).limit(bytes);
    slot.pixels = came ? pixels : null;
    return slot;
  }

  /**
   * Give back a finished slot whose pixels are no longer needed.
   */
  public void giveBack(Slot slot) {
    GL15.glBindBuffer(PACK, slot.buffer);
    GL15.glUnmapBuffer(PACK);
    GL15.glBindBuffer(PACK, 0);
    slot.pixels = null;
    idle.add(slot);
  }

  public void free() {
    // a picture on its way has to end before its buffer is deleted, or its place in the renderer is lost
    while (!started.isEmpty()) finish();
    for (Slot slot : slots) GL15.glDeleteBuffers(slot.buffer);
  }
}
