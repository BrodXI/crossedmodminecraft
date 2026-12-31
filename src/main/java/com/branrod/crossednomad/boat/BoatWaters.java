package com.branrod.crossednomad.boat;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.PriorityQueue;

import it.unimi.dsi.fastutil.longs.Long2ByteOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2DoubleOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap;

import net.minecraft.block.LilyPadBlock;
import net.minecraft.registry.tag.FluidTags;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;

/** One sheet of water as a boat sees it: where it floats, and the way from one place to another. Good for one tick, since it remembers what it has looked at. */
final class BoatWaters {
	/** Whether the surface at x, z is water with room above it. */
	interface Surface { boolean open(int x, int z); }

	/** shortcut: a way that needs more places than this ends at the nearest one found so far; raise it if they get lost among islands. */
	private static final int MOST_PLACES = 5000;
	private static final double GREED = 1.4D;

	private final Surface surface;
	private final Long2ByteOpenHashMap seen = new Long2ByteOpenHashMap();

	BoatWaters(Surface surface) { this.surface = surface; }

	static BoatWaters of(ServerWorld world, int level) {
		BlockPos.Mutable at = new BlockPos.Mutable();
		return new BoatWaters((x, z) -> {
			if (!world.isChunkLoaded(ChunkPos.toLong(x >> 4, z >> 4)) || !world.getFluidState(at.set(x, level, z)).isIn(FluidTags.WATER)
					|| !world.getBlockState(at).getCollisionShape(world, at).isEmpty()) { return false; }
			for (int up = 1; up <= 2; up++) {
				var state = world.getBlockState(at.set(x, level + up, z));
				if (!state.getFluidState().isEmpty() || !(state.getBlock() instanceof LilyPadBlock) && !state.getCollisionShape(world, at).isEmpty()) { return false; }
			}
			return true;
		});
	}

	boolean open(int x, int z) {
		long key = ChunkPos.toLong(x, z);
		byte known = this.seen.get(key);
		if (known == 0) { this.seen.put(key, known = (byte) (this.surface.open(x, z) ? 1 : 2)); }
		return known == 1;
	}

	/** Room for a whole boat, whichever way it points. */
	boolean floats(int x, int z) {
		for (int dx = -1; dx <= 1; dx++) {
			for (int dz = -1; dz <= 1; dz++) { if (!open(x + dx, z + dz)) { return false; } }
		}
		return true;
	}

	boolean floats(Vec3d at) { return floats(MathHelper.floor(at.x), MathHelper.floor(at.z)); }

	/** Open water all the way. Where the boat is now does not count: it may lie against the bank. */
	boolean clear(Vec3d from, Vec3d to) {
		double length = to.subtract(from).horizontalLength();
		int steps = (int) Math.ceil(length);
		for (int i = Math.min(steps, 2); i <= steps; i++) { if (!floats(steps == 0 ? to : from.lerp(to, i / (double) steps))) { return false; } }
		return true;
	}

	/** The nearest place to {@code at} where a boat floats, looking back towards {@code from}. */
	Vec3d landing(Vec3d at, Vec3d from) {
		Vec3d back = new Vec3d(from.x - at.x, 0.0D, from.z - at.z);
		double length = back.length();
		for (double step = 0.0D; step < length; step++) {
			Vec3d here = at.add(back.multiply(step / length));
			if (floats(here)) { return here; }
		}
		return null;
	}

	/** Turning points from here to there, the last one as near as a boat gets. Empty if there is no way on from here at all. */
	List<Vec3d> route(Vec3d from, Vec3d to) {
		if (floats(to) && clear(from, to)) { return List.of(to); }
		int toX = MathHelper.floor(to.x), toZ = MathHelper.floor(to.z);
		long start = start(from);
		if (start == ChunkPos.MARKER) { return List.of(); }
		Long2DoubleOpenHashMap cost = new Long2DoubleOpenHashMap();
		Long2LongOpenHashMap before = new Long2LongOpenHashMap();
		cost.defaultReturnValue(Double.MAX_VALUE);
		PriorityQueue<Place> queue = new PriorityQueue<>();
		cost.put(start, 0.0D);
		queue.add(new Place(start, 0.0D, 0.0D));
		long best = start;
		double nearest = away(start, toX, toZ);
		for (int looked = 0; !queue.isEmpty() && looked < MOST_PLACES; looked++) {
			Place place = queue.poll();
			double so = cost.get(place.at);
			if (place.cost > so) { continue; }
			double left = away(place.at, toX, toZ);
			if (left < nearest) {
				nearest = left;
				best = place.at;
			}
			if (left < 1.0D) { break; }
			int x = ChunkPos.getPackedX(place.at), z = ChunkPos.getPackedZ(place.at);
			for (int dx = -1; dx <= 1; dx++) {
				for (int dz = -1; dz <= 1; dz++) {
					if (dx == 0 && dz == 0 || !floats(x + dx, z + dz)) { continue; }
					long next = ChunkPos.toLong(x + dx, z + dz);
					double there = so + (dx != 0 && dz != 0 ? MathHelper.SQUARE_ROOT_OF_TWO : 1.0D);
					if (there >= cost.get(next)) { continue; }
					cost.put(next, there);
					before.put(next, place.at);
					queue.add(new Place(next, there, there + GREED * away(next, toX, toZ)));
				}
			}
		}
		List<Vec3d> way = new ArrayList<>();
		for (long at = best; ; at = before.get(at)) {
			way.add(new Vec3d(ChunkPos.getPackedX(at) + 0.5D, to.y, ChunkPos.getPackedZ(at) + 0.5D));
			if (at == start) { break; }
		}
		Collections.reverse(way);
		return straightened(way);
	}

	private long start(Vec3d from) {
		int x = MathHelper.floor(from.x), z = MathHelper.floor(from.z);
		long best = ChunkPos.MARKER;
		double least = Double.MAX_VALUE;
		for (int dx = -2; dx <= 2; dx++) {
			for (int dz = -2; dz <= 2; dz++) {
				double off = Math.hypot(x + dx + 0.5D - from.x, z + dz + 0.5D - from.z);
				if (off < least && floats(x + dx, z + dz)) {
					least = off;
					best = ChunkPos.toLong(x + dx, z + dz);
				}
			}
		}
		return best;
	}

	private List<Vec3d> straightened(List<Vec3d> way) {
		List<Vec3d> turns = new ArrayList<>();
		int at = 0;
		while (at < way.size() - 1) {
			int next = at + 1;
			while (next + 1 < way.size() && clear(way.get(at), way.get(next + 1))) { next++; }
			turns.add(way.get(next));
			at = next;
		}
		return turns.isEmpty() ? way : turns;
	}

	private static double away(long at, int x, int z) { return Math.hypot(ChunkPos.getPackedX(at) - x, ChunkPos.getPackedZ(at) - z); }

	private record Place(long at, double cost, double guess) implements Comparable<Place> {
		@Override
		public int compareTo(Place other) { return Double.compare(this.guess, other.guess); }
	}
}
