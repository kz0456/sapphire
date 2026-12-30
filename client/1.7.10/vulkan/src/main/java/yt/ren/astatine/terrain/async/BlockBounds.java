package yt.ren.astatine.terrain.async;












public final class BlockBounds {
	/**
	 * The number of mesh workers that can hold their own bounds, where worker n uses slot n.
	 */
	public static final int SLOTS = 4;

	private BlockBounds() {
	}

	private static double get(Object block, int index) {
		Thread thread = Thread.currentThread();
		if (thread instanceof MeshThread) {
			double[] slots = ((BoundsAccess) block).astatine$slots();
			int base = ((MeshThread) thread).astatine$slot() * 7;
			if (slots[base + 6] == 0.0) fill((BoundsAccess) block, slots, base);
			return slots[base + index];
		}
		return ((BoundsAccess) block).astatine$rawGet(index);
	}

	private static void set(Object block, int index, double value) {
		Thread thread = Thread.currentThread();
		if (thread instanceof MeshThread) {
			double[] slots = ((BoundsAccess) block).astatine$slots();
			int base = ((MeshThread) thread).astatine$slot() * 7;
			if (slots[base + 6] == 0.0) fill((BoundsAccess) block, slots, base);
			slots[base + index] = value;
			return;
		}
		((BoundsAccess) block).astatine$rawSet(index, value);
	}

	private static void fill(BoundsAccess block, double[] slots, int base) {
		for (int i = 0; i < 6; i++) slots[base + i] = block.astatine$rawGet(i);
		slots[base + 6] = 1.0;
	}

	/**
	 * Called from the rewritten bytecode, where getN replaces GETFIELD of bound N and setN replaces PUTFIELD.
	 */
	public static double get0(Object block) { return get(block, 0); }
	public static double get1(Object block) { return get(block, 1); }
	public static double get2(Object block) { return get(block, 2); }
	public static double get3(Object block) { return get(block, 3); }
	public static double get4(Object block) { return get(block, 4); }
	public static double get5(Object block) { return get(block, 5); }
	public static void set0(Object block, double value) { set(block, 0, value); }
	public static void set1(Object block, double value) { set(block, 1, value); }
	public static void set2(Object block, double value) { set(block, 2, value); }
	public static void set3(Object block, double value) { set(block, 3, value); }
	public static void set4(Object block, double value) { set(block, 4, value); }
	public static void set5(Object block, double value) { set(block, 5, value); }
}
