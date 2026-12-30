package yt.ren.astatine.terrain.async;





public interface BoundsAccess {
	/**
	 * Reads the game's field: 0 minX, 1 minY, 2 minZ, 3 maxX, 4 maxY, 5 maxZ.
	 */
	double astatine$rawGet(int index);

	void astatine$rawSet(int index, double value);

	/**
	 * Returns {@link BlockBounds#SLOTS} blocks of 7 doubles: six bounds, and a marker that is 1 once the slot holds a
	 * copy.
	 */
	double[] astatine$slots();
}
