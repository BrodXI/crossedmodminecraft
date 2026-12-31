package com.branrod.crossednomad.entity.ai;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.UUID;
import java.util.WeakHashMap;

import com.branrod.crossednomad.entity.Crossed;
import com.branrod.crossednomad.util.CrossedTerrainGeometry;

import net.minecraft.block.BlockState;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.registry.tag.FluidTags;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.Heightmap;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.ChunkStatus;

/**
 * Coarse answer to "swim across, or walk round?" for a chase that involves water.
 *
 * <p>Vanilla A* stops at the follow range, so across a wide lake it only sees whichever partial route ends
 * a little nearer the player. This class surveys the surface around the player once, on two-block cells,
 * and records from every cell the quickest way to them in travel time. All pursuers of one player share the
 * survey. It only supplies a waypoint: vanilla still finds, and the traversal goal still certifies, each path.</p>
 */
public final class CrossedShoreRoute {
	static final int CELL = 2;
	static final int RADIUS = 28;
	static final int SIZE = RADIUS * 2 + 1;
	/** Ticks per block, measured: a chase covers about 0.25 blocks a tick on land and 0.035 swimming. */
	static final float RUN_TICKS = 4.0F;
	static final float SWIM_TICKS = 29.0F;
	/** Hunter tier and above swim at 0.7 of their running pace. */
	static final float STRONG_SWIM_TICKS = 5.7F;
	private static final int WAYPOINT_CELLS = 6;
	private static final int MAX_SURFACE_OFFSET = 4;
	private static final int REFRESH_TICKS = 40;
	private static final int MAX_AGE_TICKS = 160;
	private static final int BLOCKED = Integer.MIN_VALUE;
	private static final Map<ServerWorld, Surveys> SURVEYS = new WeakHashMap<>();

	private static final class Surveys {
		private final Map<UUID, Survey> byPlayer = new HashMap<>();
		private final Map<UUID, Survey> byPlayerForSwimmers = new HashMap<>();
		private long lastBuild = Long.MIN_VALUE;
	}

	record Waypoint(BlockPos pos, float ticks, boolean crossesWater) { }

	private CrossedShoreRoute() { }

	/** The quickest they could get to that player on foot and swimming, or infinitely long if this survey does not reach that far. */
	public static double ticksTo(Crossed mob, PlayerEntity player) {
		ServerWorld world = (ServerWorld) mob.getWorld();
		Survey survey = survey(world, player, world.getTime(), mob.isStrongSwimmer());
		Waypoint way = survey == null ? null : survey.from(mob.getPos());
		return way == null ? Double.POSITIVE_INFINITY : way.ticks();
	}

	static float swimTicks(boolean strongSwimmer) { return strongSwimmer ? STRONG_SWIM_TICKS : SWIM_TICKS; }

	/** Latest usable survey around this player; at most one is built per world and tick. */
	static Survey survey(ServerWorld world, PlayerEntity player, long now, boolean strongSwimmer) {
		Surveys surveys = SURVEYS.computeIfAbsent(world, ignored -> new Surveys());
		Map<UUID, Survey> byPlayer = strongSwimmer ? surveys.byPlayerForSwimmers : surveys.byPlayer;
		Survey current = byPlayer.get(player.getUuid());
		if (current != null) {
			long age = now - current.builtAt;
			double moved = current.origin.squaredDistanceTo(player.getPos());
			if (age >= 0L && (age < REFRESH_TICKS || age < MAX_AGE_TICKS && moved < 4.0D)) { return current; }
			if (age < 0L || age > MAX_AGE_TICKS) { current = null; }
		}
		if (surveys.lastBuild == now) { return current; }
		surveys.lastBuild = now;
		byPlayer.values().removeIf(old -> now - old.builtAt > MAX_AGE_TICKS || now < old.builtAt);
		Survey fresh = build(world, player, now, strongSwimmer);
		byPlayer.put(player.getUuid(), fresh);
		return fresh;
	}

	private static Survey build(ServerWorld world, PlayerEntity player, long now, boolean strongSwimmer) {
		int[] surface = new int[SIZE * SIZE];
		boolean[] wet = new boolean[SIZE * SIZE];
		int baseX = MathHelper.floor(player.getX() / CELL) - RADIUS;
		int baseZ = MathHelper.floor(player.getZ() / CELL) - RADIUS;
		BlockPos.Mutable pos = new BlockPos.Mutable();
		Chunk chunk = null;
		for (int cx = 0; cx < SIZE; cx++) {
			for (int cz = 0; cz < SIZE; cz++) {
				int x = (baseX + cx) * CELL + 1;
				int z = (baseZ + cz) * CELL + 1;
				int index = cx * SIZE + cz;
				if (chunk == null || chunk.getPos().x != x >> 4 || chunk.getPos().z != z >> 4) {
					chunk = world.getChunk(x >> 4, z >> 4, ChunkStatus.FULL, false);
				}
				surface[index] = BLOCKED;
				if (chunk == null) { continue; }
				int top = chunk.sampleHeightmap(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, x, z);
				BlockState state = chunk.getBlockState(pos.set(x, top, z));
				if (state.getFluidState().isEmpty()) {
					surface[index] = CrossedTerrainGeometry.isHazardous(state) ? BLOCKED : top + 1;
				} else if (state.getFluidState().isIn(FluidTags.WATER)) {
					surface[index] = top + 1;
					wet[index] = true;
				}
			}
		}
		Vec3d origin = player.getPos();
		int centre = RADIUS * SIZE + RADIUS;
		if (strongSwimmer && wet[centre] && player.isTouchingWater()) {
			// A diver is reached by swimming to the water above them and going down.
			origin = new Vec3d(origin.x, surface[centre], origin.z);
		}
		return solve(surface, wet, baseX, baseZ, origin, now, swimTicks(strongSwimmer));
	}

	/** Dijkstra outward from the centre cell over the travel time of the reversed step. */
	static Survey solve(int[] surface, boolean[] wet, int baseX, int baseZ, Vec3d origin, long now) {
		return solve(surface, wet, baseX, baseZ, origin, now, SWIM_TICKS);
	}

	static Survey solve(int[] surface, boolean[] wet, int baseX, int baseZ, Vec3d origin, long now, float swimTicks) {
		float[] ticks = new float[SIZE * SIZE];
		int[] next = new int[SIZE * SIZE];
		Arrays.fill(ticks, Float.POSITIVE_INFINITY);
		Arrays.fill(next, -1);
		int centre = RADIUS * SIZE + RADIUS;
		PriorityQueue<long[]> queue = new PriorityQueue<>((a, b) -> Long.compare(a[0], b[0]));
		if (surface[centre] != BLOCKED && Math.abs(origin.y - surface[centre]) <= MAX_SURFACE_OFFSET) {
			ticks[centre] = 0.0F;
			queue.add(new long[] {0L, centre});
		}
		while (!queue.isEmpty()) {
			long[] entry = queue.poll();
			int to = (int) entry[1];
			if (entry[0] > (long) (ticks[to] * 16.0F)) { continue; }
			int tx = to / SIZE;
			int tz = to % SIZE;
			for (int dx = -1; dx <= 1; dx++) {
				for (int dz = -1; dz <= 1; dz++) {
					int fx = tx + dx;
					int fz = tz + dz;
					if (dx == 0 && dz == 0 || fx < 0 || fz < 0 || fx >= SIZE || fz >= SIZE) { continue; }
					int from = fx * SIZE + fz;
					if (!passable(surface, wet, from, to)
							|| dx != 0 && dz != 0 && (!passable(surface, wet, from, fx * SIZE + tz)
									|| !passable(surface, wet, from, tx * SIZE + fz))) {
						continue;
					}
					float length = CELL * (dx != 0 && dz != 0 ? 1.4142F : 1.0F);
					float cost = ticks[to] + length * 0.5F
							* ((wet[from] ? swimTicks : RUN_TICKS) + (wet[to] ? swimTicks : RUN_TICKS));
					if (cost < ticks[from]) {
						ticks[from] = cost;
						next[from] = to;
						queue.add(new long[] {(long) (cost * 16.0F), from});
					}
				}
			}
		}
		return new Survey(surface, wet, ticks, next, baseX, baseZ, origin, now);
	}

	/** One block per block walking, one block out of the water, and only ordinary drops. */
	private static boolean passable(int[] surface, boolean[] wet, int from, int to) {
		if (surface[from] == BLOCKED || surface[to] == BLOCKED) { return false; }
		int rise = surface[to] - surface[from];
		return rise <= (wet[from] ? 1 : CELL) && rise >= -3;
	}

	static final class Survey {
		private final int[] surface;
		private final boolean[] wet;
		private final float[] ticks;
		private final int[] next;
		private final int baseX;
		private final int baseZ;
		private final Vec3d origin;
		private final long builtAt;

		private Survey(int[] surface, boolean[] wet, float[] ticks, int[] next, int baseX, int baseZ,
				Vec3d origin, long builtAt) {
			this.surface = surface;
			this.wet = wet;
			this.ticks = ticks;
			this.next = next;
			this.baseX = baseX;
			this.baseZ = baseZ;
			this.origin = origin;
			this.builtAt = builtAt;
		}

		/** Point some way along the quickest route from here, or null when the survey cannot vouch for one. */
		Waypoint from(Vec3d position) {
			int cx = MathHelper.floor(position.x / CELL) - this.baseX;
			int cz = MathHelper.floor(position.z / CELL) - this.baseZ;
			int at = -1;
			float best = Float.POSITIVE_INFINITY;
			// A trunk or a bank can fill the pursuer's own sample, so its neighbours may answer for it.
			for (int radius = 0; radius <= 1 && at < 0; radius++) {
				for (int x = Math.max(0, cx - radius); x <= Math.min(SIZE - 1, cx + radius); x++) {
					for (int z = Math.max(0, cz - radius); z <= Math.min(SIZE - 1, cz + radius); z++) {
						int index = x * SIZE + z;
						if (this.ticks[index] < best && Math.abs(position.y - this.surface[index]) <= MAX_SURFACE_OFFSET) {
							best = this.ticks[index];
							at = index;
						}
					}
				}
			}
			if (at < 0 || this.next[at] < 0) { return null; }
			boolean crosses = false;
			for (int index = at; index >= 0; index = this.next[index]) { crosses |= this.wet[index]; }
			int stop = at;
			for (int step = 0; step < WAYPOINT_CELLS && this.next[stop] >= 0; step++) { stop = this.next[stop]; }
			return new Waypoint(new BlockPos((this.baseX + stop / SIZE) * CELL + 1,
					this.surface[stop] - (this.wet[stop] ? 1 : 0), (this.baseZ + stop % SIZE) * CELL + 1), best, crosses);
		}
	}
}
