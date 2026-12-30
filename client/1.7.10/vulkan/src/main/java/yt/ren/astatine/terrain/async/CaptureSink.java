package yt.ren.astatine.terrain.async;


public interface CaptureSink {
	void append(int[] vertices, int ints);

	/**
	 * The holder of a sink, implemented by the Tesselator.
	 *
	 * <p>Null, the default, is the game's normal behavior.
	 */
	interface Holder {
		void astatine$setSink(CaptureSink sink);


		int[] astatine$vertices();

		int astatine$index();


		void astatine$discard();


	}
}
