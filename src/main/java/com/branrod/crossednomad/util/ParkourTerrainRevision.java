package com.branrod.crossednomad.util;

import java.util.Map;
import java.util.WeakHashMap;

import it.unimi.dsi.fastutil.ints.Int2LongMap;
import it.unimi.dsi.fastutil.ints.Int2LongOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerChunkEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.World;

/**
 * Monotonic per-chunk-section record of block changes on loaded server worlds. A failed parkour
 * search remembers the highest revision over the region it actually probed; that negative result
 * stays valid only while nothing in that region has changed. It never decides movement itself.
 */
public final class ParkourTerrainRevision {
	private static final Map<World, Sections> WORLDS = new WeakHashMap<>();
	private static long counter;

	private ParkourTerrainRevision() {
	}

	public static void register() {
		ServerChunkEvents.CHUNK_LOAD.register((world, chunk) -> noteChunkLifecycle(world));
		ServerChunkEvents.CHUNK_UNLOAD.register((world, chunk) -> forgetChunk(world, chunk.getPos()));
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> clear());
	}

	public static synchronized void onBlockChanged(World world, BlockPos pos) {
		if (world == null || pos == null) {
			return;
		}
		WORLDS.computeIfAbsent(world, ignored -> new Sections()).record(pos, ++counter);
	}

	/** Highest revision of any section the inclusive box touches; 0 when none changed while loaded. */
	public static synchronized long revision(World world, BlockPos min, BlockPos max) {
		Sections sections = world == null ? null : WORLDS.get(world);
		return sections == null || min == null || max == null ? 0L : sections.revision(min, max);
	}

	/** A conservative world-local invalidator for bounded waits, including non-max section unloads. */
	public static synchronized long chunkLifecycleRevision(World world) {
		Sections sections = WORLDS.get(world);
		return sections == null ? 0L : sections.lifecycleRevision;
	}

	private static synchronized void noteChunkLifecycle(World world) {
		if (world != null) {
			WORLDS.computeIfAbsent(world, ignored -> new Sections()).lifecycleRevision = ++counter;
		}
	}

	static synchronized void forgetChunk(World world, ChunkPos chunk) {
		if (world != null && chunk != null) {
			Sections sections = WORLDS.computeIfAbsent(world, ignored -> new Sections());
			sections.forget(chunk);
			sections.lifecycleRevision = ++counter;
		}
	}

	static synchronized void clear() {
		WORLDS.clear();
	}

	/**
	 * Unloading drops a chunk's entries, so a later query can only differ from a remembered value:
	 * remembered results are compared for equality, never ordered.
	 */
	static final class Sections {
		private long lifecycleRevision;
		private final Long2ObjectOpenHashMap<Int2LongOpenHashMap> chunks = new Long2ObjectOpenHashMap<>();

		void record(BlockPos pos, long revision) {
			this.chunks.computeIfAbsent(ChunkPos.toLong(pos.getX() >> 4, pos.getZ() >> 4), ignored -> new Int2LongOpenHashMap())
					.put(pos.getY() >> 4, revision);
		}

		void forget(ChunkPos chunk) {
			this.chunks.remove(chunk.toLong());
		}

		long revision(BlockPos min, BlockPos max) {
			long highest = 0L;
			int minSectionY = Math.min(min.getY(), max.getY()) >> 4;
			int maxSectionY = Math.max(min.getY(), max.getY()) >> 4;
			for (int chunkX = Math.min(min.getX(), max.getX()) >> 4; chunkX <= Math.max(min.getX(), max.getX()) >> 4; chunkX++) {
				for (int chunkZ = Math.min(min.getZ(), max.getZ()) >> 4; chunkZ <= Math.max(min.getZ(), max.getZ()) >> 4; chunkZ++) {
					Int2LongOpenHashMap sections = this.chunks.get(ChunkPos.toLong(chunkX, chunkZ));
					if (sections == null) {
						continue;
					}
					for (Int2LongMap.Entry entry : sections.int2LongEntrySet()) {
						if (entry.getIntKey() >= minSectionY && entry.getIntKey() <= maxSectionY) {
							highest = Math.max(highest, entry.getLongValue());
						}
					}
				}
			}
			return highest;
		}
	}
}
