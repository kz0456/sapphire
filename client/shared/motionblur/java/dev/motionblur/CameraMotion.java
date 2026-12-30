package dev.motionblur;

/**
 * Measures how the camera moves for the Unity blur.
 *
 * <p>Turning, movement and zoom per second are taken from the matrices of each frame and smoothed over about ten
 * milliseconds. The blur covers a fixed exposure time, so it looks the same at any frame rate. View bobbing, the hurt
 * tilt and nausea never count as motion.
 *
 * <p>Uses no Minecraft classes and allocates nothing. Matrices are in OpenGL's order, with 16 numbers column by column.
 */
public final class CameraMotion {
    /**
     * The seconds the blur covers at a strength of 1 to 3. Higher strengths cover up to four times as many.
     */
    public static final double EXPOSURE = 1.0 / 240;

    /**
     * The longest gap between two frames before the blur starts anew.
     */
    public static final double LONGEST_GAP = 0.25;

    /**
     * The size of the result of {@link #write}.
     */
    public static final int SIZE = 21;

    /**
     * The share of the old speed that is left after 1/240 of a second.
     */
    private static final double KEEP = 0.65;

    /**
     * The most that counts as standing still per frame, in radians, blocks and growth of the view.
     */
    private static final double STILL_TURN = 1e-5, STILL_MOVE = 1e-5, STILL_ZOOM = 1e-6;

    /**
     * Below this, nothing of the blur can be seen after standing still. This takes about 40 ms.
     */
    private static final double FADED = 2.0 / 255;

    private boolean known;
    private double left;
    private double lastX, lastY, lastZ, lastWide, lastHigh;
    private final double[] lastLook = new double[9];

    /**
     * The speed as radians per second around the axes of the camera, blocks per second in the world and growth of the
     * view per second.
     */
    private double turnX, turnY, turnZ, moveX, moveY, moveZ, zoomX, zoomY;

    /**
     * The matrices of this frame, row by row. The ones for the direction are 3x3 and the others 4x4.
     */
    private final double[] clip = new double[16], unclip = new double[16];
    private final double[] look = new double[9];
    private final double[] a = new double[16], b = new double[16], c = new double[16], d = new double[16];

    /**
     * Returns the factor for the length of the blur, which is 1 up to a strength of 3 and then rises to 4 at 10.
     */
    public static double gain(double strength) {
        return 1 + 3 * Math.max(strength - 3, 0) / 7;
    }

    /**
     * Returns the longest blur as a share of the screen.
     */
    public static double longest(double strength) {
        return 0.15 * strength / 10;
    }

    /**
     * Copy what the next frame is measured against.
     */
    void copyFrom(CameraMotion other) {
        known = other.known;
        left = other.left;
        lastX = other.lastX;
        lastY = other.lastY;
        lastZ = other.lastZ;
        lastWide = other.lastWide;
        lastHigh = other.lastHigh;
        System.arraycopy(other.lastLook, 0, lastLook, 0, 9);
        turnX = other.turnX;
        turnY = other.turnY;
        turnZ = other.turnZ;
        moveX = other.moveX;
        moveY = other.moveY;
        moveZ = other.moveZ;
        zoomX = other.zoomX;
        zoomY = other.zoomY;
    }

    /**
     * Forget the camera, so that the next frame has no motion.
     */
    public void reset() {
        known = false;
        stop();
    }

    private void stop() {
        left = 0;
        turnX = turnY = turnZ = moveX = moveY = moveZ = zoomX = zoomY = 0;
    }

    /**
     * Update from the camera of a new frame.
     *
     * @param projection The projection matrix.
     * @param shake The view matrix before the game turns the camera, which has bobbing, the hurt tilt and nausea.
     * @param view The view matrix after that.
     * @param x The position in the world the view matrix is relative to, along with y and z.
     * @param seconds The time since the last frame.
     * @return Whether there is anything to blur.
     */
    public boolean frame(float[] projection, float[] shake, float[] view, double x, double y, double z, double seconds) {
        for (int row = 0; row < 4; row++)
            for (int column = 0; column < 4; column++) {
                a[row * 4 + column] = projection[column * 4 + row];
                b[row * 4 + column] = shake[column * 4 + row];
                c[row * 4 + column] = view[column * 4 + row];
            }
        multiply(a, b, clip);
        // unshake = shake^-1, and the camera alone is unshake * view
        if (!invert(clip, unclip) || !invert(b, d)) {
            reset();
            return false;
        }
        multiply(d, c, b);
        for (int row = 0; row < 3; row++) System.arraycopy(b, row * 4, look, row * 3, 3);
        // the position of the camera is -look^T * offset
        double atX = x - (look[0] * b[3] + look[3] * b[7] + look[6] * b[11]);
        double atY = y - (look[1] * b[3] + look[4] * b[7] + look[7] * b[11]);
        double atZ = z - (look[2] * b[3] + look[5] * b[7] + look[8] * b[11]);
        double wide = a[0], high = a[5];
        boolean first = !known || !step(atX, atY, atZ, wide, high, seconds);
        if (first) stop();
        System.arraycopy(look, 0, lastLook, 0, 9);
        lastX = atX;
        lastY = atY;
        lastZ = atZ;
        lastWide = wide;
        lastHigh = high;
        known = true;
        return left > 0;
    }

    /**
     * Add the change since the last frame to the speeds.
     *
     * @return False if it is a cut instead of motion.
     */
    private boolean step(double x, double y, double z, double wide, double high, double seconds) {
        if (!(seconds >= 0) || seconds > LONGEST_GAP) return false;
        double dt = Math.max(seconds, 1e-6);
        double dx = x - lastX, dy = y - lastY, dz = z - lastZ;
        // teleporting and respawning are faster than any movement in the game, where falling reaches 78 blocks per
        // second
        double furthest = 0.5 + 200 * dt;
        if (!(dx * dx + dy * dy + dz * dz <= furthest * furthest)) return false;
        double growX = Math.log(wide / lastWide), growY = Math.log(high / lastHigh);
        // the window has another shape, or the view jumps
        if (!(Math.abs(growX - growY) < 1e-3 && Math.abs(growX) < 0.5)) return false;
        // turned = look * lastLook^T, as an angle and axis
        double[] r = lastLook, l = look;
        double t00 = l[0] * r[0] + l[1] * r[1] + l[2] * r[2], t01 = l[0] * r[3] + l[1] * r[4] + l[2] * r[5], t02 = l[0] * r[6] + l[1] * r[7] + l[2] * r[8];
        double t10 = l[3] * r[0] + l[4] * r[1] + l[5] * r[2], t11 = l[3] * r[3] + l[4] * r[4] + l[5] * r[5], t12 = l[3] * r[6] + l[4] * r[7] + l[5] * r[8];
        double t20 = l[6] * r[0] + l[7] * r[1] + l[8] * r[2], t21 = l[6] * r[3] + l[7] * r[4] + l[8] * r[5], t22 = l[6] * r[6] + l[7] * r[7] + l[8] * r[8];
        double cosine = (t00 + t11 + t22 - 1) / 2;
        // more than a quarter turn in one frame is a new view instead of a movement
        if (!(cosine > 0)) return false;
        double ax = (t21 - t12) / 2, ay = (t02 - t20) / 2, az = (t10 - t01) / 2;
        double sine = Math.sqrt(ax * ax + ay * ay + az * az);
        double angle = Math.atan2(sine, cosine), scale = sine > 1e-9 ? angle / sine : 1;

        double keep = Math.pow(KEEP, 240 * dt), take = (1 - keep) / dt;
        boolean still = angle < STILL_TURN && Math.abs(dx) < STILL_MOVE && Math.abs(dy) < STILL_MOVE && Math.abs(dz) < STILL_MOVE
            && Math.abs(growX) < STILL_ZOOM;
        left = still ? left * keep : 0.5;
        if (left < FADED) {
            stop();
            return true;
        }
        turnX = turnX * keep + ax * scale * take;
        turnY = turnY * keep + ay * scale * take;
        turnZ = turnZ * keep + az * scale * take;
        moveX = moveX * keep + dx * take;
        moveY = moveY * keep + dy * take;
        moveZ = moveZ * keep + dz * take;
        zoomX = zoomX * keep + growX * take;
        zoomY = zoomY * keep + growY * take;
        return true;
    }

    /**
     * Write the numbers for the blur pass of the renderer (MotionBlur::Motion).
     *
     * <p>For a point n = (x, y, depth, 1) on the screen, {@code turn * n + travel * (depthScale * depth + depthOffset)} is
     * how far its clip position moves during the exposure.
     */
    public void write(double strength, int samples, float noise, boolean depth, float[] out) {
        double time = EXPOSURE * gain(strength);
        // a is the change of a point in front of the camera, which is turned and then moved against the camera
        java.util.Arrays.fill(a, 0);
        a[1] = -turnZ;
        a[2] = turnY;
        a[4] = turnZ;
        a[6] = -turnX;
        a[8] = -turnY;
        a[9] = turnX;
        for (int row = 0; row < 3; row++)
            a[row * 4 + 3] = -(look[row * 3] * moveX + look[row * 3 + 1] * moveY + look[row * 3 + 2] * moveZ);
        // the rows x, y and w of clip * a, once for the turn without the last column and once for the movement with
        // only that column
        for (int i = 0; i < 3; i++) {
            int row = i == 2 ? 12 : i * 4;
            double p0 = clip[row], p1 = clip[row + 1], p2 = clip[row + 2];
            double q0 = p1 * a[4] + p2 * a[8], q1 = p0 * a[1] + p2 * a[9], q2 = p0 * a[2] + p1 * a[6];
            double t0 = q0 * unclip[0] + q1 * unclip[4] + q2 * unclip[8];
            double t1 = q0 * unclip[1] + q1 * unclip[5] + q2 * unclip[9];
            double t2 = q0 * unclip[2] + q1 * unclip[6] + q2 * unclip[10];
            double t3 = q0 * unclip[3] + q1 * unclip[7] + q2 * unclip[11];
            if (i == 0) t0 += zoomX;
            if (i == 1) t1 += zoomY;
            // the depth buffer has 0 to 1 where OpenGL's clip space has -1 to 1
            out[i * 4] = (float) (t0 * time);
            out[i * 4 + 1] = (float) (t1 * time);
            out[i * 4 + 2] = (float) (t2 * 2 * time);
            out[i * 4 + 3] = (float) ((t3 - t2) * time);
            out[12 + i] = (float) ((p0 * a[3] + p1 * a[7] + p2 * a[11]) * time);
        }
        out[15] = (float) (unclip[14] * 2);
        out[16] = (float) (unclip[15] - unclip[14]);
        out[17] = (float) longest(strength);
        out[18] = samples;
        out[19] = noise;
        out[20] = depth ? 1 : 0;
    }

    private static void multiply(double[] left, double[] right, double[] out) {
        for (int row = 0; row < 16; row += 4)
            for (int column = 0; column < 4; column++)
                out[row + column] = left[row] * right[column] + left[row + 1] * right[column + 4]
                    + left[row + 2] * right[column + 8] + left[row + 3] * right[column + 12];
    }

    /**
     * Calculate the inverse by cofactors.
     *
     * @return False if there is none.
     */
    private static boolean invert(double[] m, double[] out) {
        double s0 = m[0] * m[5] - m[4] * m[1], s1 = m[0] * m[6] - m[4] * m[2], s2 = m[0] * m[7] - m[4] * m[3];
        double s3 = m[1] * m[6] - m[5] * m[2], s4 = m[1] * m[7] - m[5] * m[3], s5 = m[2] * m[7] - m[6] * m[3];
        double c0 = m[8] * m[13] - m[12] * m[9], c1 = m[8] * m[14] - m[12] * m[10], c2 = m[8] * m[15] - m[12] * m[11];
        double c3 = m[9] * m[14] - m[13] * m[10], c4 = m[9] * m[15] - m[13] * m[11], c5 = m[10] * m[15] - m[14] * m[11];
        double determinant = s0 * c5 - s1 * c4 + s2 * c3 + s3 * c2 - s4 * c1 + s5 * c0;
        if (!(Math.abs(determinant) > 1e-300) || Double.isInfinite(determinant)) return false;
        double f = 1 / determinant;
        out[0] = (m[5] * c5 - m[6] * c4 + m[7] * c3) * f;
        out[1] = (-m[1] * c5 + m[2] * c4 - m[3] * c3) * f;
        out[2] = (m[13] * s5 - m[14] * s4 + m[15] * s3) * f;
        out[3] = (-m[9] * s5 + m[10] * s4 - m[11] * s3) * f;
        out[4] = (-m[4] * c5 + m[6] * c2 - m[7] * c1) * f;
        out[5] = (m[0] * c5 - m[2] * c2 + m[3] * c1) * f;
        out[6] = (-m[12] * s5 + m[14] * s2 - m[15] * s1) * f;
        out[7] = (m[8] * s5 - m[10] * s2 + m[11] * s1) * f;
        out[8] = (m[4] * c4 - m[5] * c2 + m[7] * c0) * f;
        out[9] = (-m[0] * c4 + m[1] * c2 - m[3] * c0) * f;
        out[10] = (m[12] * s4 - m[13] * s2 + m[15] * s0) * f;
        out[11] = (-m[8] * s4 + m[9] * s2 - m[11] * s0) * f;
        out[12] = (-m[4] * c3 + m[5] * c1 - m[6] * c0) * f;
        out[13] = (m[0] * c3 - m[1] * c1 + m[2] * c0) * f;
        out[14] = (-m[12] * s3 + m[13] * s1 - m[14] * s0) * f;
        out[15] = (m[8] * s3 - m[9] * s1 + m[10] * s0) * f;
        return true;
    }
}
