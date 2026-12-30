package yt.ren.astatine.iris;

import net.minecraft.block.Block;
import net.minecraft.world.World;






public record BlockState(Block block, int meta) {
	public static BlockState of(Block block, int meta) {
		return new BlockState(block, meta & 15);
	}

	public static BlockState at(World world, int x, int y, int z) {
		return of(world.getBlock(x, y, z), world.getBlockMetadata(x, y, z));
	}

	public int stateId() {
		return Block.getId(this.block) << 4 | this.meta;
	}

	public Block getBlock() {
		return this.block;
	}
}
