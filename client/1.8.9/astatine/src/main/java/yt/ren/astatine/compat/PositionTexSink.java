package yt.ren.astatine.compat;

/**
 * Writes whole POSITION_TEX vertices straight into a vertex buffer.
 *
 * <p>Text writes four per glyph, and vertex().texture().nextVertex() looks up the offsets and types of the elements for
 * each. The bytes written are the same. Implemented on BufferBuilder by a mixin.
 */
public interface PositionTexSink {
	/**
	 * Whether the buffer is at the start of a vertex in DefaultVertexFormat.POSITION_TEX, so that the next call
	 * applies.
	 */
	boolean astatine$positionTexReady();

	/**
	 * Writes one vertex, like vertex(x, y, z).texture(u, v).nextVertex().
	 */
	void astatine$positionTex(float x, float y, float z, float u, float v);
}
