package yt.ren.astatine.terrain.async;





public interface MeshThread {
	/**
	 * Returns this worker's slot in BlockBounds.
	 */
	int astatine$slot();

	/**
	 * Returns this worker's own Tesselator.
	 *
	 * <p>An Object, to keep this interface free of game classes.
	 */
	Object astatine$tesselator();
}
