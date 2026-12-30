package dev.replay.engine.fake;

import dev.replay.api.CameraPose;
import dev.replay.api.SourceId;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;

/**
 * Paints the made-up replay.
 *
 * <p>Shows a floor grid with a few posts from the camera, so a camera path drawn over the picture can be checked, and the
 * time in large digits.
 */
final class FakePicture {
  private static final double FLOOR = 62;

  private final BufferedImage image;
  final int[] pixels;

  FakePicture(int width, int height) {
    image = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
    pixels = ((DataBufferInt) image.getRaster().getDataBuffer()).getData();
  }

  /**
   * Returns the pose of the recorded player, who walks in a circle around the origin.
   */
  static CameraPose player(double tick) {
    double a = tick / 80;
    return new CameraPose(Math.cos(a) * 12, FLOOR + 1.62, Math.sin(a) * 12, (float) Math.toDegrees(a) + 90 + 40 * (float) Math.sin(tick / 23),
        10 + 8 * (float) Math.sin(tick / 31), 0, 70);
  }

  /**
   * Paint a picture.
   *
   * @param text The digits to show, or null for thumbnails.
   */
  int[] paint(SourceId source, double tick, CameraPose camera, String text, String note) {
    int w = image.getWidth(), h = image.getHeight();
    Graphics2D g = image.createGraphics();
    g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
    float hue = (source.hashCode() * 31 >>> 8 & 255) / 255F;
    double sky = h / 2.0 - Math.tan(Math.toRadians(camera.pitch)) * scale(camera, h);
    g.setPaint(new GradientPaint(0, (float) sky - h, Color.getHSBColor(hue, 0.55F, 0.35F), 0, (float) sky, Color.getHSBColor(hue, 0.35F, 0.75F)));
    g.fillRect(0, 0, w, h);
    g.setColor(Color.getHSBColor(hue + 0.35F, 0.35F, 0.25F));
    if (Math.abs(camera.roll) < 0.01F) g.fillRect(0, (int) Math.max(0, sky), w, h);
    g.setStroke(new BasicStroke(Math.max(1, h / 360F)));
    g.setColor(new Color(255, 255, 255, 70));
    for (int i = -32; i <= 32; i += 4) {
      for (int j = -32; j < 32; j += 4) {
        line(g, camera, w, h, i, FLOOR, j, i, FLOOR, j + 4);
        line(g, camera, w, h, j, FLOOR, i, j + 4, FLOOR, i);
      }
    }
    g.setStroke(new BasicStroke(Math.max(1, h / 90F)));
    for (int i = 0; i < 8; i++) {
      double a = i * Math.PI / 4;
      g.setColor(Color.getHSBColor(i / 8F, 0.6F, 0.95F));
      line(g, camera, w, h, Math.cos(a) * 20, FLOOR, Math.sin(a) * 20, Math.cos(a) * 20, FLOOR + 5, Math.sin(a) * 20);
    }
    CameraPose player = player(tick);
    g.setColor(Color.WHITE);
    line(g, camera, w, h, player.x, FLOOR, player.z, player.x, FLOOR + 1.8, player.z);
    if (text != null) {
      g.setFont(new Font(Font.MONOSPACED, Font.BOLD, h / 7));
      int x = (w - g.getFontMetrics().stringWidth(text)) / 2;
      g.setColor(new Color(0, 0, 0, 150));
      g.fillRect(x - h / 30, h / 3 - h / 7, w - 2 * x + h / 15, h / 7 + h / 24);
      g.setColor(Color.WHITE);
      g.drawString(text, x, h / 3);
      g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, h / 22));
      g.drawString(note, h / 40, h - h / 40);
    }
    g.dispose();
    return pixels;
  }

  private static double scale(CameraPose camera, int h) {
    return h / 2.0 / Math.tan(Math.toRadians(camera.fov) / 2);
  }

  private static void line(Graphics2D g, CameraPose c, int w, int h, double x1, double y1, double z1, double x2, double y2, double z2) {
    double[] a = view(c, x1, y1, z1), b = view(c, x2, y2, z2);
    double near = 0.1;
    if (a[2] < near && b[2] < near) return;
    if (a[2] < near) cut(a, b, near);
    else if (b[2] < near) cut(b, a, near);
    double s = scale(c, h);
    double ax = w / 2.0 + a[0] / a[2] * s, ay = h / 2.0 - a[1] / a[2] * s, bx = w / 2.0 + b[0] / b[2] * s, by = h / 2.0 - b[1] / b[2] * s;
    if (Math.max(Math.abs(ax) + Math.abs(ay), Math.abs(bx) + Math.abs(by)) > 20_000) return;
    g.drawLine((int) ax, (int) ay, (int) bx, (int) by);
  }

  private static void cut(double[] behind, double[] front, double near) {
    double t = (near - behind[2]) / (front[2] - behind[2]);
    for (int i = 0; i < 3; i++) behind[i] += (front[i] - behind[i]) * t;
  }

  /**
   * Returns a position as right, up and forward of the camera.
   *
   * <p>Uses Minecraft's yaw, which is 0 towards +z and grows clockwise from above, and its pitch.
   */
  private static double[] view(CameraPose c, double x, double y, double z) {
    double dx = x - c.x, dy = y - c.y, dz = z - c.z;
    double yaw = Math.toRadians(c.yaw), pitch = Math.toRadians(c.pitch), roll = Math.toRadians(c.roll);
    double right = -dx * Math.cos(yaw) - dz * Math.sin(yaw);
    double ahead = -dx * Math.sin(yaw) + dz * Math.cos(yaw);
    double forward = ahead * Math.cos(pitch) - dy * Math.sin(pitch);
    double up = dy * Math.cos(pitch) + ahead * Math.sin(pitch);
    return new double[] {right * Math.cos(roll) + up * Math.sin(roll), up * Math.cos(roll) - right * Math.sin(roll), forward};
  }

  /**
   * Flip a picture vertically, as the ones from the game's framebuffers are.
   */
  static void flip(int[] from, int[] to, int width, int height) {
    for (int y = 0; y < height; y++) System.arraycopy(from, y * width, to, (height - 1 - y) * width, width);
  }
}
