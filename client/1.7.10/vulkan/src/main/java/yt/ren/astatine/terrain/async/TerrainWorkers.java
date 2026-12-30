package yt.ren.astatine.terrain.async;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.LinkedBlockingDeque;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.locks.ReentrantReadWriteLock;
import net.minecraft.block.Blocks;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.util.math.MathHelper;
import net.minecraft.world.WorldRegion;
import yt.ren.astatine.Native;
import yt.ren.astatine.terrain.TerrainChunks;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import yt.ren.astatine.terrain.SectionCapture;












public final class TerrainWorkers {
	private static final Logger LOGGER = LogManager.getLogger("Astatine/AsyncTerrain");

	/**
	 * One section on its way to a worker.
	 */
	public static final class Job {
		final int x, y, z, version, epoch;
		final SectionSnapshot snapshot;

		final boolean tagged = yt.ren.astatine.shaderpack.Shaderpacks.isActive();
		int cameraX, cameraY, cameraZ;

		/**
		 * Whether this is the player's own block change, which is built before everything queued.
		 */
		boolean urgent;
		long sequence;

		int[][] expected;

		private volatile boolean delivered;

		/**
		 * Whether the native side has the mesh, which this frame's upload and everything drawn after it then use.
		 */
		public boolean delivered() {
			return delivered;
		}

		Job(int x, int y, int z, int version, int epoch, SectionSnapshot snapshot) {
			this.x = x;
			this.y = y;
			this.z = z;
			this.version = version;
			this.epoch = epoch;
			this.snapshot = snapshot;
		}
	}

	/**
	 * Builds a section on the game thread after its worker build failed, given x, y, z and the version.
	 */
	public interface Retry {
		void build(int x, int y, int z, int version, boolean urgent);
	}

	private static final LinkedBlockingDeque<Job> QUEUE = new LinkedBlockingDeque<>();
	private static final ConcurrentLinkedQueue<Job> FAILED = new ConcurrentLinkedQueue<>();
	private static final ConcurrentLinkedQueue<SectionSnapshot> SPARE = new ConcurrentLinkedQueue<>();
	private static final ReentrantReadWriteLock LOCK = new ReentrantReadWriteLock();
	private static final AtomicInteger IN_FLIGHT = new AtomicInteger();
	private static final AtomicLong VERIFIED = new AtomicLong();
	private static final AtomicLong MISMATCHED = new AtomicLong();
	private static final AtomicLong OUTSIDE = new AtomicLong();
	private static volatile int epoch;
	private static volatile boolean errorLogged;
	private static List<TerrainWorker> workers;
	private static boolean usable;
	private static boolean decided;
	private static int submitted;

	private TerrainWorkers() {
	}

	/**
	 * Whether sections can go to workers.
	 *
	 * <p>This must be switched on, and the rewrite of the block bounds in place.
	 */
	public static boolean active() {
		if (!decided) {
			decided = true;
			usable = AsyncSwitch.ENABLED && (Object) Blocks.STONE instanceof BoundsAccess;
			if (AsyncSwitch.ENABLED && !usable) LOGGER.warn("Async terrain off: the block bounds mixins did not apply");
			if (usable) start();
		}
		return usable;
	}

	private static void start() {
		int cores = Runtime.getRuntime().availableProcessors();
		int count = Math.max(1, Math.min(Math.min(3, cores - 2), BlockBounds.SLOTS));
		workers = new ArrayList<>(count);
		for (int i = 0; i < count; i++) {
			TerrainWorker worker = new TerrainWorker(i);
			workers.add(worker);
			worker.start();
		}
		LOGGER.info("Async terrain: {} mesh worker(s){}", count, AsyncSwitch.VERIFY ? ", verifying against the game thread" : "");
	}

	/**
	 * Returns how many more sections can be queued now.
	 */
	public static int room() {
		return Math.max(0, workers.size() * 3 - IN_FLIGHT.get());
	}

	/**
	 * Copies the section on the game thread and queues it for a worker.
	 *
	 * @param rendered Receives the section's block entities that have a renderer.
	 * @return The job, or null when the section is empty or has a block that must be drawn on the game thread. The
	 *     caller then builds it there.
	 */
	public static Job submit(ClientWorld world, int x, int y, int z, int version, boolean urgent, List<BlockEntity> rendered) {
		int minX = x << 4, minY = y << 4, minZ = z << 4;
		WorldRegion region = TerrainChunks.region(world, minX, minY, minZ);
		// nothing to mesh, so the game thread's build of it is nearly free
		if (region.isEmpty()) return null;
		SectionSnapshot snapshot = SPARE.poll();
		if (snapshot == null) snapshot = new SectionSnapshot();
		if (!snapshot.fill(world, region, x, y, z, rendered)) {
			rendered.clear();
			SPARE.offer(snapshot);
			return null;
		}
		Job job = new Job(x, y, z, version, epoch, snapshot);
		net.minecraft.entity.living.LivingEntity camera = Minecraft.getInstance().camera;
		job.cameraX = MathHelper.floor(camera.x);
		job.cameraY = MathHelper.floor(camera.y);
		job.cameraZ = MathHelper.floor(camera.z);
		if (AsyncSwitch.VERIFY && (AsyncSwitch.VERIFY_ALL || (submitted++ & 7) == 0)) job.expected = SectionCapture.expected(world, x, y, z);
		IN_FLIGHT.incrementAndGet();
		if (urgent) {
			job.urgent = true;
			job.sequence = Native.terrainDirtySequence();
			QUEUE.offerFirst(job);
		} else {
			QUEUE.offer(job);
		}
		return job;
	}

	static void loop(TerrainWorker worker) {
		while (true) {
			Job job;
			try {
				job = QUEUE.take();
			} catch (InterruptedException interrupted) {
				continue;
			}
			boolean failed = false;
			LOCK.readLock().lock();
			try {
				// the terrain was cleared since, so nothing waits for this section
				if (job.epoch != epoch) continue;
				try {
					int opaqueCount = worker.mesh(job);
					if (job.expected != null) check(worker, job);
					worker.deliver(job, opaqueCount);
					job.delivered = true;
				} catch (SectionSnapshot.Outside outside) {
					OUTSIDE.incrementAndGet();
					failed = true;
				} catch (Throwable error) {
					if (!errorLogged) {
						errorLogged = true;
						LOGGER.error("Async terrain: building section {} {} {} on a worker failed; it and any later failure are built on the game thread", job.x, job.y, job.z, error);
					}
					failed = true;
				}
			} finally {
				LOCK.readLock().unlock();
				// a failed job's snapshot goes back to the pool once the game thread has built the section
				// (retryFailed)
				if (failed) FAILED.offer(job);
				else SPARE.offer(job.snapshot);
				IN_FLIGHT.decrementAndGet();
			}
		}
	}

	private static final AtomicLong NORMAL_ONLY = new AtomicLong();
	private static final java.util.Set<String> REPORTED = java.util.concurrent.ConcurrentHashMap.newKeySet();

	private static void check(TerrainWorker worker, Job job) {
		String difference = worker.difference(job.expected, job);
		long verified = VERIFIED.incrementAndGet();
		if (difference != null) {
			MISMATCHED.incrementAndGet();
			// each kind (layer, field, block) once, and only the first 20
			String kind = worker.differenceKind;
			if (REPORTED.size() < 20 && REPORTED.add(kind)) {
				LOGGER.warn("Async terrain verify: section {} {} {}: {}", job.x, job.y, job.z, difference);
			}
		} else if (worker.normalOnly) {
			NORMAL_ONLY.incrementAndGet();
		}
		if ((verified & 63) == 0) {
			LOGGER.info("Async terrain verify: {} sections compared, {} differed, {} differed only in the unused normal int, {} fell back for reading outside the copy",
				verified, MISMATCHED.get(), NORMAL_ONLY.get(), OUTSIDE.get());
		}
	}

	/**
	 * Builds the sections whose worker build failed, if they still belong to this terrain.
	 *
	 * <p>Must be called on the game thread each frame.
	 */
	public static void retryFailed(Retry retry) {
		releaseStitchLock();
		Job job;
		while ((job = FAILED.poll()) != null) {
			if (job.epoch == epoch) retry.build(job.x, job.y, job.z, job.version, job.urgent);
			job.delivered = true;
			SPARE.offer(job.snapshot);
		}
	}

	/**
	 * Waits for running builds, then drops everything queued.
	 *
	 * <p>Must be called when the terrain is cleared or reloaded.
	 */
	public static void reset() {
		if (workers == null) return;
		LOCK.writeLock().lock();
		try {
			epoch++;
			Job job;
			while ((job = QUEUE.poll()) != null) {
				IN_FLIGHT.decrementAndGet();
				SPARE.offer(job.snapshot);
			}
			while ((job = FAILED.poll()) != null) SPARE.offer(job.snapshot);
		} finally {
			LOCK.writeLock().unlock();
		}
	}

	/**
	 * Stops the workers from reading sprites until the block atlas is stitched.
	 */
	public static void pauseForStitch() {
		if (workers == null || LOCK.isWriteLockedByCurrentThread()) return;
		try {
			if (!LOCK.writeLock().tryLock(2, TimeUnit.SECONDS)) LOGGER.warn("Async terrain: workers still busy at an atlas stitch");
		} catch (InterruptedException interrupted) {
			Thread.currentThread().interrupt();
		}
	}

	public static void resumeAfterStitch() {
		releaseStitchLock();
	}

	private static void releaseStitchLock() {
		while (LOCK.isWriteLockedByCurrentThread()) LOCK.writeLock().unlock();
	}
}
