package yt.ren.astatine.terrain.async;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.LongFunction;
import net.minecraft.block.Block;
import net.minecraft.block.Blocks;
import net.minecraft.block.StairsBlock;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.block.material.Material;
import net.minecraft.client.render.block.entity.BlockEntityRenderDispatcher;
import net.minecraft.world.LightType;
import net.minecraft.world.World;
import net.minecraft.world.WorldRegion;
import net.minecraft.world.WorldView;
import net.minecraft.world.biome.Biome;
import net.minecraft.world.chunk.ChunkNibbleStorage;
import net.minecraft.world.chunk.EmptyChunk;
import net.minecraft.world.chunk.WorldChunk;
import net.minecraft.world.chunk.WorldChunkSection;
import yt.ren.astatine.terrain.TerrainChunks;








public final class SectionSnapshot implements WorldView {
	private static final boolean STAIRS_SYNC = "1".equals(System.getenv("ASTATINE_STAIRS_SYNC"));

	public static final int BORDER = 2;
	private static final int SIZE = 16 + 2 * BORDER;
	private static final int VOLUME = SIZE * SIZE * SIZE;

	/**
	 * Thrown for a read outside the copied area.
	 *
	 * <p>Has no stack trace, as it is expected now and then.
	 */
	public static final class Outside extends RuntimeException {
		static final Outside INSTANCE = new Outside();

		private Outside() {
			super("outside the section snapshot", null, false, false);
		}
	}

	private final Block[] blocks = new Block[VOLUME];
	private final byte[] metadata = new byte[VOLUME];
	private final byte[] skyLight = new byte[VOLUME];
	private final byte[] blockLight = new byte[VOLUME];
	private final Biome[] biomes = new Biome[SIZE * SIZE];
	private final Map<Long, BlockEntity> entities = new HashMap<>();
	private int originX, originY, originZ;
	private boolean noSky;

	/**
	 * Fills the copy for the section at section coordinates (x, y, z).
	 *
	 * @param rendered Receives the section's block entities that have a renderer.
	 * @return False when the section has a block whose drawing changes shared state the copy cannot cover, in which
	 *     case it is built on the game thread.
	 */
	boolean fill(World world, WorldRegion region, int x, int y, int z, List<BlockEntity> rendered) {
		int minX = x << 4, minY = y << 4, minZ = z << 4;
		originX = minX - BORDER;
		originY = minY - BORDER;
		originZ = minZ - BORDER;
		noSky = world.dimension.noSky;
		entities.clear();
		copyCells(world, region);
		if (CHECK) check(region);
		boolean workerSafe = true;
		for (int dy = BORDER; dy < BORDER + 16; dy++) {
			int wy = originY + dy;
			for (int dz = BORDER; dz < BORDER + 16; dz++) {
				int wz = originZ + dz;
				int at = (dy * SIZE + dz) * SIZE + BORDER;
				for (int dx = BORDER; dx < BORDER + 16; dx++, at++) {
					Block block = blocks[at];
					if (block.getMaterial() == Material.AIR) continue;
					int wx = originX + dx;
					// stairs only read their two shared fields in updateShape, and their drawing sets the shape of
					// every part through the bounds of the thread
					// they can therefore mesh on workers, which ASTATINE_STAIRS_SYNC=1 turns off
					// piston heads have one shared field, their forced sprite, which workers never see
					// (PistonHeadBlockMixin)
					if (STAIRS_SYNC && block instanceof StairsBlock) workerSafe = false;
					if (block.hasBlockEntity()) {
						// the same call the game thread's meshing makes, which may create the block entity
						BlockEntity entity = region.getBlockEntity(wx, wy, wz);
						entities.put(key(wx, wy, wz), entity);
						if (entity != null && BlockEntityRenderDispatcher.INSTANCE.hasRenderer(entity)) rendered.add(entity);
					}
				}
			}
		}
		for (int dz = 0; dz < SIZE; dz++) {
			for (int dx = 0; dx < SIZE; dx++) biomes[dz * SIZE + dx] = region.getBiome(originX + dx, originZ + dz);
		}
		return workerSafe;
	}

	/**
	 * Whether every copy is compared with the reads of WorldRegion for each block (-Dastatine.snapshotCheck=true), for
	 * tests.
	 */
	private static final boolean CHECK = Boolean.getBoolean("astatine.snapshotCheck");
	private static final java.util.concurrent.atomic.AtomicLong CHECKED = new java.util.concurrent.atomic.AtomicLong();
	private static final java.util.concurrent.atomic.AtomicLong DIFFERED = new java.util.concurrent.atomic.AtomicLong();

	/**
	 * The result of Block.byId for each id, which avoids a registry lookup per block.
	 *
	 * <p>The registry is complete before any world loads.
	 */
	private static final Block[] BY_ID = new Block[4096];

	private static Block byId(int id) {
		Block block = BY_ID[id];
		if (block == null) {
			block = Block.byId(id);
			BY_ID[id] = block;
		}
		return block;
	}

	/**
	 * Copies blocks, metadata and both lights of the 20^3 cells straight from the chunk sections, column by column.
	 *
	 * <p>The values are those of WorldRegion's getBlock, getBlockMetadata and getLight for each cell: air and 0 metadata
	 * outside the world, light reads limited to its height, and sky or no light by the height map for a missing
	 * section. This avoids 32,000 lookups per section. A chunk of another class, or a section near the world border, is
	 * read cell by cell.
	 */
	private void copyCells(World world, WorldRegion region) {
		if (originX < -29_999_000 || originX > 29_999_000 || originZ < -29_999_000 || originZ > 29_999_000) {
			copyCellsSlowly(region, originX, originX + SIZE, originZ, originZ + SIZE);
			return;
		}
		LongFunction<WorldChunk> cache = TerrainChunks.cache(world);
		for (int cz = originZ >> 4; cz <= (originZ + SIZE - 1) >> 4; cz++) {
			int fromZ = Math.max(originZ, cz << 4), toZ = Math.min(originZ + SIZE, (cz << 4) + 16);
			for (int cx = originX >> 4; cx <= (originX + SIZE - 1) >> 4; cx++) {
				int fromX = Math.max(originX, cx << 4), toX = Math.min(originX + SIZE, (cx << 4) + 16);
				// the call WorldRegion's constructor made for this chunk a moment ago on this thread
				WorldChunk chunk = world.getChunkAt(cx, cz);
				Class<?> type = chunk == null ? null : chunk.getClass();
				if (type == EmptyChunk.class) {
					WorldChunk saved = TerrainChunks.saved(cache, cx, cz);
					if (saved == null) copyEmpty(fromX, toX, fromZ, toZ);
					else copyChunk(saved, fromX, toX, fromZ, toZ);
				} else if (type == WorldChunk.class) {
					copyChunk(chunk, fromX, toX, fromZ, toZ);
				} else {
					copyCellsSlowly(region, fromX, toX, fromZ, toZ);
				}
			}
		}
	}

	private void copyEmpty(int fromX, int toX, int fromZ, int toZ) {
		for (int dy = 0; dy < SIZE; dy++) {
			for (int wz = fromZ; wz < toZ; wz++) {
				int at = (dy * SIZE + wz - originZ) * SIZE + fromX - originX;
				for (int wx = fromX; wx < toX; wx++, at++) {
					blocks[at] = Blocks.AIR;
					metadata[at] = 0;
					skyLight[at] = 0;
					blockLight[at] = 0;
				}
			}
		}
	}

	private void copyChunk(WorldChunk chunk, int fromX, int toX, int fromZ, int toZ) {
		WorldChunkSection[] sections = chunk.getSections();
		int[] heightMap = chunk.heightMap;
		boolean chunkNoSky = chunk.world.dimension.noSky;
		for (int dy = 0; dy < SIZE; dy++) {
			int wy = originY + dy;
			boolean inWorld = wy >= 0 && wy < 256;
			int ly = wy < 0 ? 0 : Math.min(wy, 255);
			WorldChunkSection blockSection = inWorld ? sections[wy >> 4] : null;
			WorldChunkSection lightSection = sections[ly >> 4];
			byte[] lower = blockSection == null ? null : blockSection.getBlockIdsLower();
			ChunkNibbleStorage upper = blockSection == null ? null : blockSection.getBlockIdsUpperStorage();
			ChunkNibbleStorage meta = blockSection == null ? null : blockSection.getBlockMetadataStorage();
			ChunkNibbleStorage sky = lightSection == null || chunkNoSky ? null : lightSection.getSkyLightStorage();
			ChunkNibbleStorage light = lightSection == null ? null : lightSection.getBlockLightStorage();
			int by = wy & 15, lyInSection = ly & 15;
			for (int wz = fromZ; wz < toZ; wz++) {
				int lz = wz & 15;
				int at = (dy * SIZE + wz - originZ) * SIZE + fromX - originX;
				for (int wx = fromX; wx < toX; wx++, at++) {
					int lx = wx & 15;
					if (lower != null) {
						int id = lower[by << 8 | lz << 4 | lx] & 0xFF;
						if (upper != null) id = upper.get(lx, by, lz) << 8 | id;
						blocks[at] = byId(id);
						metadata[at] = (byte) meta.get(lx, by, lz);
					} else {
						blocks[at] = Blocks.AIR;
						metadata[at] = 0;
					}
					if (lightSection == null) {
						boolean open = ly >= heightMap[lz << 4 | lx];
						skyLight[at] = (byte) (open ? LightType.SKY.defaultValue : 0);
						blockLight[at] = (byte) (open ? LightType.BLOCK.defaultValue : 0);
					} else {
						skyLight[at] = (byte) (chunkNoSky ? 0 : sky.get(lx, lyInSection, lz));
						blockLight[at] = (byte) light.get(lx, lyInSection, lz);
					}
				}
			}
		}
	}

	/**
	 * Copies cell by cell, for x in [fromX, toX) and z in [fromZ, toZ).
	 */
	private void copyCellsSlowly(WorldRegion region, int fromX, int toX, int fromZ, int toZ) {
		for (int dy = 0; dy < SIZE; dy++) {
			int wy = originY + dy;
			for (int wz = fromZ; wz < toZ; wz++) {
				int at = (dy * SIZE + wz - originZ) * SIZE + fromX - originX;
				for (int wx = fromX; wx < toX; wx++, at++) {
					blocks[at] = region.getBlock(wx, wy, wz);
					metadata[at] = (byte) region.getBlockMetadata(wx, wy, wz);
					skyLight[at] = (byte) region.getLight(LightType.SKY, wx, wy, wz);
					blockLight[at] = (byte) region.getLight(LightType.BLOCK, wx, wy, wz);
				}
			}
		}
	}

	private void check(WorldRegion region) {
		int differed = 0;
		for (int dy = 0, at = 0; dy < SIZE; dy++) {
			int wy = originY + dy;
			for (int dz = 0; dz < SIZE; dz++) {
				int wz = originZ + dz;
				for (int dx = 0; dx < SIZE; dx++, at++) {
					int wx = originX + dx;
					if (blocks[at] != region.getBlock(wx, wy, wz)
						|| metadata[at] != (byte) region.getBlockMetadata(wx, wy, wz)
						|| skyLight[at] != (byte) region.getLight(LightType.SKY, wx, wy, wz)
						|| blockLight[at] != (byte) region.getLight(LightType.BLOCK, wx, wy, wz)) differed++;
				}
			}
		}
		long checked = CHECKED.incrementAndGet();
		long total = differed > 0 ? DIFFERED.incrementAndGet() : DIFFERED.get();
		if (differed > 0 && total <= 5) {
			org.apache.logging.log4j.LogManager.getLogger("Astatine/AsyncTerrain").warn("Snapshot check: section at {} {} {} differs in {} cells", originX + BORDER, originY + BORDER, originZ + BORDER, differed);
		}
		if ((checked & 1023) == 0) {
			org.apache.logging.log4j.LogManager.getLogger("Astatine/AsyncTerrain").info("Snapshot check: {} sections compared, {} differed", checked, total);
		}
	}

	private static long key(int x, int y, int z) {
		return ((long) x & 0x3FFFFFFL) << 38 | ((long) z & 0x3FFFFFFL) << 12 | (y & 0xFFFL);
	}

	private int index(int x, int y, int z) {
		int dx = x - originX, dy = y - originY, dz = z - originZ;
		if (dx < 0 || dx >= SIZE || dy < 0 || dy >= SIZE || dz < 0 || dz >= SIZE) throw Outside.INSTANCE;
		return (dy * SIZE + dz) * SIZE + dx;
	}

	@Override
	public Block getBlock(int x, int y, int z) {
		if (y < 0 || y >= 256) return Blocks.AIR;
		return blocks[index(x, y, z)];
	}

	@Override
	public BlockEntity getBlockEntity(int x, int y, int z) {
		long key = key(x, y, z);
		BlockEntity entity = entities.get(key);
		if (entity != null || entities.containsKey(key)) return entity;
		// not copied, which is fine when the block has none, while otherwise only the game thread can answer
		if (y < 0 || y >= 256 || !getBlock(x, y, z).hasBlockEntity()) return null;
		throw Outside.INSTANCE;
	}

	/**
	 * Returns WorldRegion.getLight: the stored light of a position, with y limited to the world.
	 */
	private int light(LightType type, int x, int y, int z) {
		if (y < 0) y = 0;
		if (y >= 256) y = 255;
		int i = index(x, y, z);
		return type == LightType.SKY ? skyLight[i] : blockLight[i];
	}

	/**
	 * Returns WorldRegion.getBrightness: no sky light without a sky, and the brightest neighbor for some blocks.
	 */
	private int brightness(LightType type, int x, int y, int z) {
		if (y < 0) y = 0;
		if (y >= 256) y = 255;
		if (type == LightType.SKY && noSky) return 0;
		if (getBlock(x, y, z).usesNeighborLight()) {
			int best = light(type, x, y + 1, z);
			best = Math.max(best, light(type, x + 1, y, z));
			best = Math.max(best, light(type, x - 1, y, z));
			best = Math.max(best, light(type, x, y, z + 1));
			best = Math.max(best, light(type, x, y, z - 1));
			return best;
		}
		return light(type, x, y, z);
	}

	@Override
	public int getLightColor(int x, int y, int z, int emitted) {
		int sky = brightness(LightType.SKY, x, y, z);
		int block = brightness(LightType.BLOCK, x, y, z);
		if (block < emitted) block = emitted;
		return sky << 20 | block << 4;
	}

	@Override
	public int getBlockMetadata(int x, int y, int z) {
		if (y < 0 || y >= 256) return 0;
		return metadata[index(x, y, z)];
	}

	@Override
	public boolean isAir(int x, int y, int z) {
		return getBlock(x, y, z).getMaterial() == Material.AIR;
	}

	@Override
	public Biome getBiome(int x, int z) {
		int dx = x - originX, dz = z - originZ;
		if (dx < 0 || dx >= SIZE || dz < 0 || dz >= SIZE) throw Outside.INSTANCE;
		return biomes[dz * SIZE + dx];
	}

	@Override
	public int getHeight() {
		return 256;
	}

	@Override
	public boolean isEmpty() {
		return false;
	}

	@Override
	public int getDirectSignal(int x, int y, int z, int side) {
		return getBlock(x, y, z).getDirectSignal(this, x, y, z, side);
	}
}
