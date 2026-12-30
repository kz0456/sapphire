package dev.replay.play;

/**
 * Rotations of a camera as unit quaternions {@code {x, y, z, w}}, from camera to world.
 *
 * <p>Yaw, pitch and roll are Minecraft's. The view is rotated by roll around z, then by pitch around x, then by yaw around
 * y.
 */
final class Turn {
  private Turn() {}

  /**
   * Returns the rotation of these angles in degrees.
   */
  static double[] of(double yaw, double pitch, double roll) {
    double y = -Math.toRadians(yaw) / 2, x = -Math.toRadians(pitch) / 2, z = -Math.toRadians(roll) / 2;
    double[] q = times(new double[] {0, Math.sin(y), 0, Math.cos(y)}, new double[] {Math.sin(x), 0, 0, Math.cos(x)});
    return times(q, new double[] {0, 0, Math.sin(z), Math.cos(z)});
  }

  /**
   * Returns the angles of a rotation in degrees.
   *
   * <p>Yaw and roll are from -180 to 180 and pitch is from -90 to 90. The roll is 0 when looking straight up or down.
   */
  static double[] angles(double[] q) {
    double x = q[0], y = q[1], z = q[2], w = q[3];
    double sin = Math.max(-1, Math.min(1, 2 * (w * x - y * z)));
    double yaw, roll;
    if (Math.abs(sin) > 1 - 1e-12) {
      yaw = 2 * Math.atan2(y, w);
      if (sin > 0) yaw = 2 * Math.atan2(y - z, w + x);
      else yaw = 2 * Math.atan2(y + z, w - x);
      roll = 0;
    } else {
      yaw = Math.atan2(2 * (x * z + w * y), 1 - 2 * (x * x + y * y));
      roll = Math.atan2(2 * (x * y + w * z), 1 - 2 * (x * x + z * z));
    }
    return new double[] {wrap(-Math.toDegrees(yaw)), -Math.toDegrees(Math.asin(sin)), wrap(-Math.toDegrees(roll))};
  }

  static double[] times(double[] a, double[] b) {
    return new double[] {
      a[3] * b[0] + a[0] * b[3] + a[1] * b[2] - a[2] * b[1],
      a[3] * b[1] - a[0] * b[2] + a[1] * b[3] + a[2] * b[0],
      a[3] * b[2] + a[0] * b[1] - a[1] * b[0] + a[2] * b[3],
      a[3] * b[3] - a[0] * b[0] - a[1] * b[1] - a[2] * b[2]};
  }

  /**
   * Returns the shortest turn from {@code a} to {@code b} as its axis times its angle in radians, seen from {@code a}.
   */
  static double[] log(double[] a, double[] b) {
    double[] d = times(new double[] {-a[0], -a[1], -a[2], a[3]}, b);
    if (d[3] < 0) for (int i = 0; i < 4; i++) d[i] = -d[i];
    double sin = Math.sqrt(d[0] * d[0] + d[1] * d[1] + d[2] * d[2]);
    double scale = sin < 1e-9 ? 2 : 2 * Math.atan2(sin, d[3]) / sin;
    return new double[] {d[0] * scale, d[1] * scale, d[2] * scale};
  }

  /**
   * Returns {@code a} turned by {@code v}, which is the reverse of {@link #log}.
   */
  static double[] exp(double[] a, double[] v) {
    double angle = Math.sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2]);
    double scale = angle < 1e-9 ? 0.5 : Math.sin(angle / 2) / angle;
    return times(a, new double[] {v[0] * scale, v[1] * scale, v[2] * scale, Math.cos(angle / 2)});
  }

  /**
   * Returns how {@code v} in {@code exp(a, v)} must change for the camera to turn at a speed, given in its own axes.
   */
  static double[] change(double[] v, double[] speed) {
    double angle = Math.sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2]);
    double k = angle < 1e-3 ? 1 / 12.0 : 1 / (angle * angle) - 1 / (2 * angle * Math.tan(angle / 2));
    double[] once = cross(v, speed), twice = cross(v, once);
    double[] out = new double[3];
    for (int i = 0; i < 3; i++) out[i] = speed[i] + once[i] / 2 + k * twice[i];
    return out;
  }

  private static double[] cross(double[] a, double[] b) {
    return new double[] {a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]};
  }

  static double wrap(double degrees) {
    return Math.IEEEremainder(degrees, 360);
  }
}
