package yt.ren.astatine.terrain;

import net.minecraft.block.Block;








public final class ShaderTags {
	private ShaderTags() {
	}

	public static int tag(Block block, int meta, int localX, int localY, int localZ) {
		return ((Block.getId(block) << 4 | meta & 15) & 0xFFFF) | (localX & 15) << 16 | (localY & 15) << 20 | (localZ & 15) << 24
			| (block.getLight() & 15) << 28;
	}

	/**
	 * Writes the tag into the vertices between two int offsets of a Tesselator buffer.
	 */
	public static void stamp(int[] vertices, int from, int to, int tag) {
		for (int i = from + 6; i < to; i += 8) {
			vertices[i] = tag;
		}
	}
}
