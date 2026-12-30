package yt.ren.astatine.render;

import yt.ren.astatine.shaderpack.ShaderpackApi;

/**
 * Applies FXAA and Color Grading while the finished picture is copied to the window (program 3 in program.frag).
 *
 * <p>Without them, the picture is copied or drawn directly into the window, which is faster.
 *
 * <p>At that point, a nametag is only pixels. If something has to keep its own colors, everything else is drawn with
 * graded colors to begin with (grade.glsl), and only the gamma is left for the end.
 */
public final class FinalPicture {
	/**
	 * The saturation, brightness, contrast, gamma, hue and temperature that change nothing, with nothing keeping its
	 * colors.
	 */
	private static final int[] NEUTRAL = {100, 100, 100, 100, 0, 0, 0};
	private static final int NAMETAGS = 1, HURT = 2;

	/**
	 * The time a closing menu can still fade after grading was turned off, as its last picture is already graded.
	 */
	private static final long LINGER = 1_000_000_000L;

	private static String read;
	private static int[] colors = NEUTRAL;

	/**
	 * What the shader does in this frame.
	 */
	private static int[] end = NEUTRAL;

	/**
	 * The size and opacity of Sapphire's menu while it is open, or null.
	 */
	private static String menu;

	/**
	 * The framebuffer that is drawn with graded colors in this frame, or 0. The fields below are its colors and what is
	 * left out.
	 */
	private static long painted;
	private static int[] paint = NEUTRAL;
	private static int keep;
	private static int kept, raw;
	private static long wantedAt;
	private static boolean pause;

	private FinalPicture() {}

	/**
	 * Whether the picture that is about to be shown has to go through the shader.
	 *
	 * <p>Called once per frame.
	 * @param game Whether it is the game's own picture and not that of a loading screen.
	 */
	public static boolean needed(long picture, boolean game) {
		read(System.getProperty("sapphire.colors"));
		end = colors;
		if (game) {
			if (painted == picture) end = new int[] {100, 100, 100, paint[3], 0, 0, 0};
			next(picture);
		}
		menu = null;
		if (neutral(end)) return fxaa();
		// the menu sets this again for every frame it draws
		menu = System.clearProperty("sapphire.colorsMenu");
		return true;
	}

	/**
	 * Decide how the next frame is drawn.
	 *
	 * <p>A frame is either graded as a whole or not at all.
	 */
	private static void next(long picture) {
		if (kept != 0) GL.keepColors(false, false);
		if (raw != 0) GL.keepColors(true, false);
		kept = raw = 0;
		long now = System.nanoTime();
		if (colors[6] != 0) wantedAt = now;
		boolean on = !pause && !neutral(colors) && wantedAt != 0 && now - wantedAt < LINGER && !ShaderpackApi.active();
		if (!on && !pause) wantedAt = 0;
		pause = false;
		long target = on ? picture : 0;
		if (target == painted && (!on || java.util.Arrays.equals(paint, colors))) return;
		painted = target;
		paint = colors;
		keep = on ? colors[6] : 0;
		GL.grade(target, grade(colors), (keep & HURT) != 0);
	}

	/**
	 * Draw into the bound framebuffer with these colors until {@link #unpaint}, for the picture of a clip.
	 *
	 * <p>The gamma is up to the caller.
	 * @return False if this is not possible right now, in which case the picture stays plain.
	 */
	public static boolean paint(int[] values) {
		if (ShaderpackApi.active()) return false;
		unpaint();
		painted = GL.framebufferValue();
		paint = values;
		keep = values[6];
		GL.grade(painted, grade(values), (keep & HURT) != 0);
		return true;
	}

	public static void unpaint() {
		if (kept != 0) GL.keepColors(false, false);
		if (raw != 0) GL.keepColors(true, false);
		kept = raw = keep = 0;
		painted = 0;
		paint = NEUTRAL;
		GL.grade(0, grade(NEUTRAL), false);
	}

	/**
	 * Whether graded colors are being drawn right now.
	 */
	public static boolean painted() {
		return painted != 0;
	}

	/**
	 * Draw the next frame without grading.
	 */
	public static void pause() {
		pause = true;
	}

	/**
	 * Invoked before (true) and after (false) a nametag is drawn, along with its box and the Sapphire logo.
	 */
	public static void nametag(boolean begin) {
		if ((keep & NAMETAGS) != 0) keep(begin);
	}

	/**
	 * Invoked before and after the flash of a hurt entity, which is drawn separately on 1.7.10.
	 */
	public static void hurtFlash(boolean begin) {
		if ((keep & HURT) != 0 && (begin || kept > 0)) keep(begin);
	}

	/**
	 * Invoked before and after Sapphire's menu, which the shader leaves out by its shape.
	 */
	public static void menuPanel(boolean begin) {
		if (painted == 0) return;
		raw = Math.max(0, raw + (begin ? 1 : -1));
		GL.keepColors(true, raw > 0);
	}

	private static void keep(boolean begin) {
		kept = Math.max(0, kept + (begin ? 1 : -1));
		GL.keepColors(false, kept > 0);
	}

	/**
	 * Returns the calculation of adjust() in program.frag without its gamma, as three weights and an offset per color.
	 * The gamma comes last.
	 */
	private static float[] grade(int[] v) {
		float saturation = v[0] / 100f, gain = v[1] / 100f * (v[2] / 100f);
		double angle = Math.toRadians(v[4] / 5 * 5);
		float warm = v[5] / 2 / 50f;
		float cos = (float) Math.cos(angle), part = (1 - cos) / 3, turn = (float) (Math.sin(angle) * 0.57735027);
		float[] luma = {0.2126f, 0.7152f, 0.0722f}, tint = {1 + 0.25f * warm, 1, 1 - 0.25f * warm};
		float[][] spin = {{cos + part, part - turn, part + turn}, {part + turn, cos + part, part - turn}, {part - turn, part + turn, cos + part}};
		float[] out = new float[13];
		for (int column = 0; column < 3; column++) {
			float grey = 0;
			for (int row = 0; row < 3; row++) grey += luma[row] * spin[row][column];
			for (int row = 0; row < 3; row++) out[row * 4 + column] = (grey + (spin[row][column] - grey) * saturation) * tint[row] * gain;
		}
		for (int row = 0; row < 3; row++) out[row * 4 + 3] = (0.5f - 0.5f * v[2] / 100f) * (v[1] / 100f);
		out[12] = v[3] / 100f;
		return out;
	}

	private static boolean neutral(int[] v) {
		for (int i = 0; i < 6; i++) if (v[i] != NEUTRAL[i]) return false;
		return true;
	}

	/**
	 * Select the shader for the next draw.
	 *
	 * <p>The values are whole numbers below 2^24, which fit into a float exactly.
	 */
	public static void begin() {
		int light = end[1] - 50 | end[2] - 50 << 7 | end[3] << 14;
		int color = end[0] | end[4] / 5 + 36 << 8 | end[5] / 2 + 50 << 15 | (fxaa() ? 1 << 22 : 0);
		int panel = 7;
		if (menu != null) {
			try {
				String[] part = menu.split(",");
				panel = 8 + (share(part[0], 2047) | share(part[1], 2047) << 11);
				light |= share(part[2], 3) << 22;
			} catch (RuntimeException ignored) {
				panel = 7;
			}
		}
		GL.program(3);
		GL.programParameters(panel, light, color);
	}

	public static void end() {
		GL.program(0);
	}

	private static boolean fxaa() {
		return "true".equals(System.getProperty("sapphire.fxaa"));
	}

	private static void read(String text) {
		if (text == null ? read == null : text.equals(read)) return;
		read = text;
		colors = NEUTRAL;
		if (text == null || text.isEmpty()) return;
		try {
			String[] part = text.split(",");
			colors = new int[] {value(part[0], 0, 200), value(part[1], 50, 150), value(part[2], 50, 150), value(part[3], 50, 200),
				value(part[4], -180, 180), value(part[5], -100, 100), part.length > 6 ? value(part[6], 0, 3) : 0};
		} catch (RuntimeException ignored) {
			// an invalid value keeps the normal colors
		}
	}

	private static int value(String text, int min, int max) {
		return Math.max(min, Math.min(max, Integer.parseInt(text)));
	}

	private static int share(String text, int whole) {
		return Math.round(Math.max(0, Math.min(1, Float.parseFloat(text))) * whole);
	}
}
