package yt.ren.astatine.compat;

/**
 * Maps OpenGL-style texture names to the renderer's texture objects.
 *
 * <p>Every texture bind looks a name up here, so the map takes plain ints, as a {@code Map<Integer, Long>} would box the
 * name on every lookup.
 */
public final class TextureNames {
	private static final int EMPTY = 0;

	/**
	 * The keys, with open addressing and linear probing.
	 *
	 * <p>0 marks a free slot, so name 0 is kept separately.
	 */
	private static int[] keys = new int[256];
	private static long[] values = new long[256];
	private static int size;
	private static boolean hasZero;
	private static long zeroValue;
	private static final int[] bound = new int[8];

	/**
	 * The next name to give out, above the ones of vanilla's texture code.
	 */
	private static int nextName = 1 << 24;

	private TextureNames() {
	}

	private static int slot(int name, int[] table) {
		int mask = table.length - 1;
		int index = (name * 0x9E3779B9) >>> 7 & mask;
		while (table[index] != EMPTY && table[index] != name) index = index + 1 & mask;
		return index;
	}

	public static void put(int name, long texture) {
		if (name == EMPTY) {
			hasZero = true;
			zeroValue = texture;
			return;
		}
		if ((size + 1) * 2 > keys.length) grow();
		int index = slot(name, keys);
		if (keys[index] == EMPTY) {
			keys[index] = name;
			size++;
		}
		values[index] = texture;
	}

	private static void grow() {
		int[] oldKeys = keys;
		long[] oldValues = values;
		keys = new int[oldKeys.length * 2];
		values = new long[oldKeys.length * 2];
		for (int i = 0; i < oldKeys.length; i++) {
			if (oldKeys[i] == EMPTY) continue;
			int index = slot(oldKeys[i], keys);
			keys[index] = oldKeys[i];
			values[index] = oldValues[i];
		}
	}

	public static int allocate() {
		return nextName++;
	}

	public static boolean has(int name) {
		return name == EMPTY ? hasZero : keys[slot(name, keys)] == name;
	}

	public static void remove(int name) {
		if (name == EMPTY) {
			hasZero = false;
			zeroValue = 0L;
			return;
		}
		int mask = keys.length - 1;
		int index = slot(name, keys);
		if (keys[index] != name) return;
		keys[index] = EMPTY;
		values[index] = 0L;
		size--;
		// place the entries after it in the same run again, so that later lookups still find them
		for (int next = index + 1 & mask; keys[next] != EMPTY; next = next + 1 & mask) {
			int moving = keys[next];
			long value = values[next];
			keys[next] = EMPTY;
			values[next] = 0L;
			int target = slot(moving, keys);
			keys[target] = moving;
			values[target] = value;
		}
	}

	public static long bind(int unit, int name) {
		bound[unit] = name;
		return peek(name);
	}

	public static int current() {
		return bound[yt.ren.astatine.render.GL.activeUnit()];
	}

	static int bound(int unit) { return bound[unit]; }

	static int units() { return bound.length; }

	public static long peek(int name) {
		if (name == EMPTY) return zeroValue;
		int index = slot(name, keys);
		return keys[index] == name ? values[index] : 0L;
	}
}
