package yt.ren.astatine.terrain.async;






public final class AsyncSwitch {
	public static final boolean ENABLED = !"false".equalsIgnoreCase(System.getProperty("sapphire.asyncTerrain"))
		&& !"0".equals(System.getenv("ASTATINE_ASYNC_TERRAIN"));

	/**
	 * Whether to also build some of the async sections on the game thread and log any difference in the vertices, for
	 * debugging.
	 */
	public static final boolean VERIFY = ENABLED && "true".equalsIgnoreCase(System.getProperty("sapphire.asyncTerrain.verify"));

	/**
	 * Whether {@link #VERIFY} compares every section instead of one in eight
	 * ({@code -Dsapphire.asyncTerrain.verifyAll=true}).
	 */
	public static final boolean VERIFY_ALL = VERIFY && "true".equalsIgnoreCase(System.getProperty("sapphire.asyncTerrain.verifyAll"));

	private AsyncSwitch() {
	}
}
