package dev.sui.gui;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.io.BufferedInputStream;
import java.io.Closeable;
import java.io.DataInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayDeque;
import java.util.Iterator;
import java.util.Locale;
import java.util.concurrent.TimeUnit;
import javax.imageio.IIOException;
import javax.imageio.ImageIO;
import javax.imageio.ImageReadParam;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.client.renderer.texture.TextureUtil;
import net.minecraft.util.ResourceLocation;
import org.w3c.dom.Node;

/**
 * A picture, GIF or video of the player's own behind the menus.
 *
 * <p>It is read and played on threads of its own, while the client thread only takes the newest frame. A video plays
 * through ffmpeg while menus draw it, over a still of its first frame that is also used when there is no ffmpeg.
 */
final class MenuMedia {
  /**
   * The longest side of a picture, and the size of the box a video has to fit in.
   */
  private static final int LONGEST = 3840;
  private static final String FIT = "scale=w='min(1920,iw)':h='min(1080,ih)':force_original_aspect_ratio=decrease";

  /**
   * How long until a moving background nobody has drawn stops, such as in a world.
   */
  private static final long IDLE = 2_000_000_000L;

  final File file;

  /**
   * Where it is on the screen. Only accessed from the client thread.
   */
  BackgroundPlace place = new BackgroundPlace();

  /**
   * The first frame of a video as a picture. This is null for pictures and GIFs.
   */
  private final File still;
  private volatile File ffmpeg;
  private volatile int width, height;

  /**
   * The brightness multiplier. Bright pictures are dimmed so that menu text stays readable on them.
   */
  private volatile float light = 1;
  private volatile boolean ready, failed, freed;

  /**
   * Whether it moves, and whether playing it went wrong. In the latter case the current frame stays.
   */
  private volatile boolean moving, broken;
  private volatile long drawnAt;

  /**
   * Only accessed from the client thread.
   */
  private boolean opened, asked, played, sized;
  private Thread player;
  private ResourceLocation texture;

  /**
   * The newest frame not shown yet and the buffers free to be filled. Guarded by this object.
   */
  private int[] fresh;
  private final ArrayDeque<int[]> spare = new ArrayDeque<>();

  MenuMedia(File file, File still) {
    this.file = file;
    this.still = still;
  }

  static String extension(File file) {
    String name = file.getName();
    return name.substring(name.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT);
  }

  private boolean gif() { return still == null && "gif".equals(extension(file)); }

  /**
   * Whether it can be drawn. Starts reading it when called for the first time.
   */
  boolean ready() {
    if (!opened) {
      opened = true;
      if (!ready) start("read", () -> {
        try { load(); } catch (Throwable unreadable) { failed = true; }
      });
    }
    return ready;
  }

  boolean failed() { return failed; }
  boolean freed() { return freed; }
  float light() { return light; }
  float aspect() { return (float) width / Math.max(1, height); }

  /**
   * Binds its texture with the newest frame.
   *
   * @return Whether there is a frame.
   */
  boolean bind() {
    drawnAt = System.nanoTime();
    play();
    int[] next;
    synchronized (this) {
      next = fresh;
      fresh = null;
    }
    TextureManager textures = Minecraft.getMinecraft().getTextureManager();
    if (texture == null) {
      if (next == null) return false;
      texture = textures.getDynamicTextureLocation("sapphire_background", new DynamicTexture(1, 1));
    }
    if (next != null) {
      // upload through Minecraft's own method, as the Vulkan renderer leaves out other ways to fill a texture
      int id = textures.getTexture(texture).getGlTextureId();
      if (!sized) TextureUtil.allocateTexture(id, width, height);
      TextureUtil.uploadTexture(id, next, width, height);
      sized = true;
      synchronized (this) { if (moving) spare.add(next); }
    }
    textures.bindTexture(texture);
    MenuBackground.smooth();
    return true;
  }

  /**
   * Frees its resources. Must be called when it is not shown any more. A new instance is needed to show the file again.
   */
  void free() {
    freed = true;
    if (texture != null) Minecraft.getMinecraft().getTextureManager().deleteTexture(texture);
    texture = null;
    synchronized (this) {
      fresh = null;
      spare.clear();
    }
  }

  private void play() {
    if (!moving || broken || player != null && player.isAlive()) return;
    if (still != null && ffmpeg == null) {
      if (!asked) {
        asked = true;
        CustomBackground.ffmpeg(found -> {
          ffmpeg = found;
          if (found == null) broken = true;
        });
      }
      return;
    }
    boolean again = played;
    played = true;
    player = start("play", () -> {
      try {
        if (still == null) playGif();
        else {
          // back from a world. the video starts over, so its first frame comes before the last one shown.
          if (again) show(picture(still));
          playVideo();
        }
        // it ended by itself although menus still draw it
        if (wanted()) broken = true;
      } catch (Throwable error) {
        broken = true;
      } finally {
        synchronized (this) { spare.clear(); }
      }
    });
  }

  private static Thread start(String name, Runnable work) {
    Thread thread = new Thread(work, "Sapphire background " + name);
    thread.setDaemon(true);
    thread.setPriority(Thread.NORM_PRIORITY - 1);
    thread.start();
    return thread;
  }

  private boolean wanted() { return !freed && System.nanoTime() - drawnAt < IDLE; }

  /**
   * Read the picture, or the first frame of a GIF or video.
   */
  void load() throws IOException {
    BufferedImage first;
    if (gif()) {
      try (Gif gif = new Gif(file)) {
        if (!gif.next()) throw new IOException("An empty GIF");
        first = gif.canvas;
      }
    } else first = picture(still == null ? file : still);
    width = first.getWidth();
    height = first.getHeight();
    light = 1 - Math.max(0, Math.min(.35F, (brightness(first) - .3F) * .7F));
    show(first);
    moving = still != null || gif();
    ready = true;
  }

  /**
   * Returns the average brightness from 0 to 1, using a sample of the pixels.
   */
  private static float brightness(BufferedImage rgb) {
    int[] pixels = ((DataBufferInt) rgb.getRaster().getDataBuffer()).getData();
    long sum = 0;
    int step = Math.max(1, pixels.length / 40_000), count = 0;
    for (int i = 0; i < pixels.length; i += step, count++)
      sum += 3 * (pixels[i] >> 16 & 255) + 6 * (pixels[i] >> 8 & 255) + (pixels[i] & 255);
    return sum / (2550F * count);
  }

  /**
   * Returns a buffer for one frame.
   *
   * <p>At most three are in use: one being filled, the newest one, and one on its way to the screen.
   */
  private synchronized int[] empty() {
    int[] pixels = spare.poll();
    return pixels == null ? new int[width * height] : pixels;
  }

  private synchronized void show(int[] frame) {
    if (freed) return;
    if (fresh != null) spare.add(fresh);
    fresh = frame;
  }

  private void show(BufferedImage rgb) {
    if (rgb.getWidth() != width || rgb.getHeight() != height) return;
    int[] from = ((DataBufferInt) rgb.getRaster().getDataBuffer()).getData(), frame = empty();
    for (int i = 0; i < frame.length; i++) frame[i] = from[i] | 0xFF000000;
    show(frame);
  }

  private void playGif() throws IOException, InterruptedException {
    long due = System.nanoTime();
    while (wanted()) {
      int frames = 0;
      try (Gif gif = new Gif(file)) {
        while (wanted() && gif.next()) {
          frames++;
          show(gif.canvas);
          due = Math.max(due + gif.delay * 10_000_000L, System.nanoTime() - 100_000_000L);
          long wait = due - System.nanoTime();
          if (wait > 0) TimeUnit.NANOSECONDS.sleep(wait);
        }
      }
      if (frames < 2 && wanted()) {
        moving = false;
        return;
      }
    }
  }

  private void playVideo() throws IOException {
    Process process = new ProcessBuilder(ffmpeg.getPath(), "-nostdin", "-loglevel", "quiet", "-re", "-stream_loop", "-1",
        "-i", file.getPath(), "-map", "0:v:0", "-vf", FIT + ",fps='min(source_fps,60)'", "-f", "rawvideo", "-pix_fmt", "bgra", "pipe:1")
        .redirectError(ProcessBuilder.Redirect.to(nowhere())).start();
    try (InputStream in = process.getInputStream()) {
      byte[] bytes = new byte[width * height * 4];
      while (wanted()) {
        for (int at = 0, n; at < bytes.length; at += n) if ((n = in.read(bytes, at, Math.min(1 << 18, bytes.length - at))) < 0) return;
        int[] frame = empty();
        ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asIntBuffer().get(frame);
        for (int i = 0; i < frame.length; i++) frame[i] |= 0xFF000000;
        show(frame);
      }
    } finally {
      process.destroy();
    }
  }

  /**
   * Saves the first frame of a video, in the size it plays in.
   */
  static void still(File ffmpeg, File video, File to) throws IOException, InterruptedException {
    Process process = new ProcessBuilder(ffmpeg.getPath(), "-nostdin", "-loglevel", "quiet", "-y", "-i", video.getPath(),
        "-map", "0:v:0", "-frames:v", "1", "-vf", FIT, to.getPath())
        .redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.to(nowhere())).start();
    if (!process.waitFor(60, TimeUnit.SECONDS)) process.destroy();
    if (to.length() == 0) throw new IOException("ffmpeg cannot read this video");
  }

  private static File nowhere() { return new File(File.separatorChar == '\\' ? "NUL" : "/dev/null"); }

  /**
   * Reads a picture without transparency, limiting its longest side to {@link #LONGEST}.
   */
  static BufferedImage picture(File file) throws IOException {
    try (ImageInputStream in = ImageIO.createImageInputStream(file)) {
      Iterator<ImageReader> readers = in == null ? null : ImageIO.getImageReaders(in);
      if (readers == null || !readers.hasNext()) throw new IOException("Not a picture");
      ImageReader reader = readers.next();
      try {
        reader.setInput(in, true, true);
        // a huge photo is read with pixels left out, or it would not fit in memory
        int step = Math.max(1, Math.max(reader.getWidth(0), reader.getHeight(0)) / LONGEST);
        ImageReadParam param = reader.getDefaultReadParam();
        param.setSourceSubsampling(step, step, 0, 0);
        BufferedImage read = reader.read(0, param);
        float fit = Math.min(1, (float) LONGEST / Math.max(read.getWidth(), read.getHeight()));
        int w = Math.max(1, Math.round(read.getWidth() * fit)), h = Math.max(1, Math.round(read.getHeight() * fit));
        int turn = turn(file);
        BufferedImage out = new BufferedImage(turn < 5 ? w : h, turn < 5 ? h : w, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = out.createGraphics();
        g.transform(upright(turn, w, h));
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.drawImage(read, 0, 0, w, h, null);
        g.dispose();
        return out;
      } finally {
        reader.dispose();
      }
    }
  }

  /**
   * Returns how a phone held the photo, as its EXIF orientation from 1 (upright) to 8. ImageIO leaves this to the
   * caller.
   */
  static int turn(File file) {
    try (DataInputStream in = new DataInputStream(new BufferedInputStream(new FileInputStream(file)))) {
      if (in.readUnsignedShort() != 0xFFD8) return 1;
      for (int marker; (marker = in.readUnsignedShort()) >= 0xFFC0 && marker != 0xFFDA; ) {
        byte[] part = new byte[Math.max(0, in.readUnsignedShort() - 2)];
        in.readFully(part);
        if (marker != 0xFFE1 || part.length < 14 || part[0] != 'E' || part[1] != 'x' || part[2] != 'i' || part[3] != 'f') continue;
        ByteBuffer tiff = ByteBuffer.wrap(part, 6, part.length - 6).slice();
        tiff.order(tiff.get(0) == 'I' ? ByteOrder.LITTLE_ENDIAN : ByteOrder.BIG_ENDIAN);
        int at = tiff.getInt(4);
        for (int i = 0, count = tiff.getShort(at); i < count; i++) {
          int entry = at + 2 + 12 * i, turn = tiff.getShort(entry + 8);
          if (tiff.getShort(entry) == 0x112) return turn >= 1 && turn <= 8 ? turn : 1;
        }
      }
    } catch (IOException | RuntimeException damaged) {
      // shown as it is stored
    }
    return 1;
  }

  /**
   * Returns the transform that turns a picture stored in {@code w} by {@code h} upright.
   */
  static AffineTransform upright(int turn, int w, int h) {
    switch (turn) {
      case 2: return new AffineTransform(-1, 0, 0, 1, w, 0);
      case 3: return new AffineTransform(-1, 0, 0, -1, w, h);
      case 4: return new AffineTransform(1, 0, 0, -1, 0, h);
      case 5: return new AffineTransform(0, 1, 1, 0, 0, 0);
      case 6: return new AffineTransform(0, 1, -1, 0, h, 0);
      case 7: return new AffineTransform(0, -1, -1, 0, h, w);
      case 8: return new AffineTransform(0, -1, 1, 0, 0, w);
      default: return new AffineTransform();
    }
  }

  /**
   * Reads a GIF's frames one after the other. Each is drawn over the ones before as specified by the file.
   */
  private static final class Gif implements Closeable {
    private final ImageInputStream in;
    private final ImageReader reader;
    BufferedImage canvas;

    /**
     * How long the frame stays, in hundredths of a second.
     */
    int delay;
    private int index;
    private Rectangle clear;
    private BufferedImage before;

    Gif(File file) throws IOException {
      in = ImageIO.createImageInputStream(file);
      reader = ImageIO.getImageReadersByFormatName("gif").next();
      reader.setInput(in, true, false);
    }

    boolean next() throws IOException {
      BufferedImage frame;
      Node tree;
      try {
        if (index == 0) {
          Node screen = child(reader.getStreamMetadata().getAsTree("javax_imageio_gif_stream_1.0"), "LogicalScreenDescriptor");
          int w = number(screen, "logicalScreenWidth"), h = number(screen, "logicalScreenHeight");
          if (w > 0 && h > 0) canvas = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        }
        tree = reader.getImageMetadata(index).getAsTree("javax_imageio_gif_image_1.0");
        frame = reader.read(index);
      } catch (IndexOutOfBoundsException end) {
        return false;
      } catch (IIOException cut) {
        // a file that is cut short, or without its end mark, starts over after its last whole frame
        if (index == 0) throw cut;
        return false;
      }
      index++;
      if (canvas == null) canvas = new BufferedImage(frame.getWidth(), frame.getHeight(), BufferedImage.TYPE_INT_RGB);
      Node place = child(tree, "ImageDescriptor"), control = child(tree, "GraphicControlExtension");
      int x = number(place, "imageLeftPosition"), y = number(place, "imageTopPosition");
      Graphics2D g = canvas.createGraphics();
      if (before != null) g.drawImage(before, 0, 0, null);
      else if (clear != null) {
        g.setColor(Color.BLACK);
        g.fill(clear);
      }
      before = null;
      clear = null;
      String after = text(control, "disposalMethod");
      if ("restoreToPrevious".equals(after)) {
        before = new BufferedImage(canvas.getWidth(), canvas.getHeight(), BufferedImage.TYPE_INT_RGB);
        Graphics2D copy = before.createGraphics();
        copy.drawImage(canvas, 0, 0, null);
        copy.dispose();
      } else if ("restoreToBackgroundColor".equals(after)) clear = new Rectangle(x, y, frame.getWidth(), frame.getHeight());
      g.drawImage(frame, x, y, null);
      g.dispose();
      // browsers show frames without a time, or with next to none, for a tenth of a second
      delay = number(control, "delayTime");
      if (delay < 2) delay = 10;
      return true;
    }

    private static Node child(Node tree, String name) {
      for (Node node = tree.getFirstChild(); node != null; node = node.getNextSibling()) if (name.equals(node.getNodeName())) return node;
      return null;
    }

    private static String text(Node node, String name) {
      Node value = node == null ? null : node.getAttributes().getNamedItem(name);
      return value == null ? "" : value.getNodeValue();
    }

    private static int number(Node node, String name) {
      try { return Integer.parseInt(text(node, name)); } catch (NumberFormatException none) { return 0; }
    }

    @Override
    public void close() throws IOException {
      reader.dispose();
      in.close();
    }
  }
}
