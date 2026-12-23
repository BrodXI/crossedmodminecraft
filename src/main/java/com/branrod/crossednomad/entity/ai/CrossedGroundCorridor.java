package com.branrod.crossednomad.entity.ai;

import com.branrod.crossednomad.util.CrossedTerrainGeometry;

import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.ChunkStatus;

/**
 * Certifies that a body can travel one straight horizontal line over real collision geometry.
 *
 * <p>The sweep walks the full body footprint along the line, following the ground it would stand on:
 * it steps up at most one jumpable block, runs off drops no deeper than the caller allows, and stops
 * at walls, low ceilings, fluids, hazards, unloaded chunks and unsupported gaps. It never moves the
 * actor and reads each column at most once per standing height.</p>
 */
final class CrossedGroundCorridor {
	/** Highest surface a 0.42 jump reliably clears; the apex is 1.252. */
	static final double MAX_RISE = 1.15D;
	/** LivingEntity's default step height: anything taller needs a jump. */
	static final double STEP_HEIGHT = 0.6D;
	static final double BODY_HEIGHT = 1.95D;
	private static final double SAMPLE_STEP = 0.35D;
	/** A body already hanging over a lip may take this long to bring its centre back over the floor. */
	private static final double MAX_OVERHANG_EXIT = 0.36D;

	private CrossedGroundCorridor() { }

	/** Collision summary of one block column under one footprint. */
	static final class Column {
		/** Highest surface the body could stand on, or negative infinity when nothing carries it. */
		double surface;
		/** Underside of the first collision above {@link #surface}, or positive infinity. */
		double ceiling;
	}

	interface Terrain {
		/**
		 * @param feet standing height the body arrives with
		 * @return false when the column may not be entered at all
		 */
		boolean read(int x, int z, Box footprint, double feet, int maxDrop, Column out);
	}

	/**
	 * @param clear     certified travel distance; equals the request when {@code complete}
	 * @param riseAt    distance at which the body first touches a ledge needing a jump, or infinity
	 * @param nextRiseAt distance of the second such ledge, or infinity
	 * @param endFeet   ground height at the end of the certified travel
	 * @param noFloor   the travel ended at missing floor rather than at an obstacle
	 * @param overhangAt distance at which part of the body itself first hangs over nothing, or infinity; a body
	 *                   that starts over a lip is given {@link #MAX_OVERHANG_EXIT} to get back on
	 */
	record Result(double clear, boolean complete, double riseAt, double nextRiseAt, double endFeet, boolean noFloor,
			double overhangAt) { }

	static Result sweep(Terrain terrain, double x, double feet, double z, double targetX, double targetZ,
			double maxDistance, int maxDrop, double halfWidth) {
		return sweep(terrain, x, feet, z, targetX, targetZ, maxDistance, maxDrop, halfWidth, halfWidth);
	}

	/** @param bodyHalfWidth the real body, which must be carried; {@code halfWidth} may add clearance from walls */
	static Result sweep(Terrain terrain, double x, double feet, double z, double targetX, double targetZ,
			double maxDistance, int maxDrop, double halfWidth, double bodyHalfWidth) {
		double dx = targetX - x;
		double dz = targetZ - z;
		double length = Math.hypot(dx, dz);
		if (!Double.isFinite(length) || !Double.isFinite(feet) || length < 1.0E-4D) {
			return new Result(0.0D, Double.isFinite(length) && Double.isFinite(feet),
					Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY, feet, false, Double.POSITIVE_INFINITY);
		}
		dx /= length;
		dz /= length;
		double distance = Math.min(length, maxDistance);
		int samples = (int) Math.ceil(distance / SAMPLE_STEP);
		Column column = new Column();
		double ground = feet;
		double headroom = Double.POSITIVE_INFINITY;
		double riseAt = Double.POSITIVE_INFINITY;
		double nextRiseAt = Double.POSITIVE_INFINITY;
		boolean carried = false;
		boolean settled = false;
		double overhangAt = Double.POSITIVE_INFINITY;
		// A ledge jumped for but not yet under the body's centre.
		double climbing = Double.NEGATIVE_INFINITY;
		double climbContact = 0.0D;
		double previous = 0.0D;
		for (int sample = 0; sample <= samples; sample++) {
			double travelled = Math.min(distance, sample * SAMPLE_STEP);
			double px = x + dx * travelled;
			double pz = z + dz * travelled;
			Box footprint = new Box(px - halfWidth, 0.0D, pz - halfWidth, px + halfWidth, 1.0D, pz + halfWidth);
			int minX = MathHelper.floor(px - halfWidth);
			int maxX = MathHelper.floor(px + halfWidth);
			int minZ = MathHelper.floor(pz - halfWidth);
			int maxZ = MathHelper.floor(pz + halfWidth);
			int centreX = MathHelper.floor(px);
			int centreZ = MathHelper.floor(pz);
			double support = Double.NEGATIVE_INFINITY;
			double lowestCeiling = Double.POSITIVE_INFINITY;
			double contact = previous;
			boolean centreCarried = false;
			boolean fullyCarried = true;
			double centreSurface = Double.NEGATIVE_INFINITY;
			for (int cx = minX; cx <= maxX; cx++) {
				for (int cz = minZ; cz <= maxZ; cz++) {
					if (!terrain.read(cx, cz, footprint, ground, maxDrop, column)) {
						return blocked(previous, riseAt, nextRiseAt, ground);
					}
					lowestCeiling = Math.min(lowestCeiling, column.ceiling);
					fullyCarried &= column.surface != Double.NEGATIVE_INFINITY
							|| cx + 1.0D <= px - bodyHalfWidth || cx >= px + bodyHalfWidth
							|| cz + 1.0D <= pz - bodyHalfWidth || cz >= pz + bodyHalfWidth;
					if (cx == centreX && cz == centreZ) {
						centreSurface = column.surface;
						centreCarried = column.surface != Double.NEGATIVE_INFINITY;
					}
					if (column.surface > support) {
						support = column.surface;
						contact = Math.max(0.0D, Math.max(faceDistance(cx, x, dx, halfWidth),
								faceDistance(cz, z, dz, halfWidth)));
					}
				}
			}
			// The launch cell only has to be survivable: a body already overhanging a lip may still leave it.
			if (sample > 0 || support != Double.NEGATIVE_INFINITY) {
				carried |= centreCarried;
				settled |= fullyCarried;
				if (!fullyCarried && (settled || travelled > MAX_OVERHANG_EXIT)) {
					overhangAt = Math.min(overhangAt, travelled);
				}
				if (centreSurface >= climbing - STEP_HEIGHT) {
					climbing = Double.NEGATIVE_INFINITY;
				} else if (support < climbing - STEP_HEIGHT) {
					// Only the body's side ever met that ledge: a corner to go round, not a step to jump onto.
					return blocked(climbContact, Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY, ground);
				}
				if (support == Double.NEGATIVE_INFINITY
						|| !centreCarried && (carried || travelled > MAX_OVERHANG_EXIT)) {
					return new Result(previous, false, riseAt, nextRiseAt, ground, true, Math.min(overhangAt, previous));
				}
				if (lowestCeiling < support + BODY_HEIGHT) {
					return blocked(previous, riseAt, nextRiseAt, ground);
				}
				if (support - ground > STEP_HEIGHT) {
					// The body must fit above its launch column at the height that clears the ledge.
					if (headroom < support + BODY_HEIGHT || lowestCeiling < support + BODY_HEIGHT) {
						return blocked(previous, riseAt, nextRiseAt, ground);
					}
					climbing = centreSurface >= support - STEP_HEIGHT ? Double.NEGATIVE_INFINITY : support;
					climbContact = previous;
					if (riseAt == Double.POSITIVE_INFINITY) {
						riseAt = contact;
					} else if (nextRiseAt == Double.POSITIVE_INFINITY) {
						nextRiseAt = contact;
					}
				}
				ground = support;
			}
			headroom = lowestCeiling;
			previous = travelled;
		}
		return new Result(distance, true, riseAt, nextRiseAt, ground, false, overhangAt);
	}

	private static Result blocked(double clear, double riseAt, double nextRiseAt, double ground) {
		return new Result(clear, false, riseAt, nextRiseAt, ground, false, clear);
	}

	/** Travel until a body edge reaches this cell on one axis; negative when it already overlaps. */
	private static double faceDistance(int cell, double origin, double direction, double halfWidth) {
		if (Math.abs(direction) < 1.0E-6D) {
			return Double.NEGATIVE_INFINITY;
		}
		return direction > 0.0D ? (cell - halfWidth - origin) / direction
				: (cell + 1.0D + halfWidth - origin) / direction;
	}

	/** Live world reader with a small per-sweep memo; full cubes and air dominate real terrain. */
	static final class WorldTerrain implements Terrain {
		private static final int MEMO = 32;
		private final ServerWorld world;
		private final BlockPos.Mutable pos = new BlockPos.Mutable();
		private final long[] keys = new long[MEMO];
		private final double[] feetKeys = new double[MEMO];
		private final double[] surfaces = new double[MEMO];
		private final double[] ceilings = new double[MEMO];
		/** 0 empty, 1 allowed, 2 forbidden. */
		private final byte[] states = new byte[MEMO];
		private Chunk chunk;
		private int chunkX = Integer.MIN_VALUE;
		private int chunkZ;
		private boolean footprintDependent;

		WorldTerrain(ServerWorld world) {
			this.world = world;
		}

		@Override
		public boolean read(int x, int z, Box footprint, double feet, int maxDrop, Column out) {
			long key = (long) x << 32 ^ z & 0xFFFFFFFFL;
			int slot = (x * 31 + z) & MEMO - 1;
			if (this.states[slot] != 0 && this.keys[slot] == key && this.feetKeys[slot] == feet) {
				out.surface = this.surfaces[slot];
				out.ceiling = this.ceilings[slot];
				return this.states[slot] == 1;
			}
			this.footprintDependent = false;
			boolean allowed = scan(x, z, footprint, feet, maxDrop, out);
			if (!this.footprintDependent) {
				this.keys[slot] = key;
				this.feetKeys[slot] = feet;
				this.surfaces[slot] = out.surface;
				this.ceilings[slot] = out.ceiling;
				this.states[slot] = (byte) (allowed ? 1 : 2);
			}
			return allowed;
		}

		private boolean scan(int x, int z, Box footprint, double feet, int maxDrop, Column out) {
			out.surface = Double.NEGATIVE_INFINITY;
			out.ceiling = Double.POSITIVE_INFINITY;
			if (this.chunkX != x >> 4 || this.chunkZ != z >> 4 || this.chunk == null) {
				this.chunkX = x >> 4;
				this.chunkZ = z >> 4;
				this.chunk = this.world.getChunk(this.chunkX, this.chunkZ, ChunkStatus.FULL, false);
			}
			if (this.chunk == null) {
				return false;
			}
			int feetBlock = MathHelper.floor(feet + 1.0E-4D);
			int top = MathHelper.floor(feet + MAX_RISE + BODY_HEIGHT);
			// One below the feet first: that is the ordinary floor, and tall fences reach up from there.
			for (int y = feetBlock - 1; y <= top; y++) {
				BlockState state = this.chunk.getBlockState(this.pos.set(x, y, z));
				if (state.isAir()) {
					continue;
				}
				if (y <= feetBlock + 2 && forbidden(state)) {
					return false;
				}
				if (state.isFullCube(this.world, this.pos)) {
					if (y + 1.0D <= feet + MAX_RISE) {
						out.surface = y + 1.0D;
						continue;
					}
					out.ceiling = y;
					break;
				}
				if (addPartialShape(state, x, y, z, footprint, feet + MAX_RISE, out)) {
					break;
				}
			}
			// An overhead block never hides the floor below: branches hang over most forest step-downs.
			for (int y = feetBlock - 2; out.surface == Double.NEGATIVE_INFINITY && y >= feetBlock - 1 - maxDrop; y--) {
				BlockState state = this.chunk.getBlockState(this.pos.set(x, y, z));
				if (state.isAir()) {
					continue;
				}
				if (forbidden(state)) {
					return false;
				}
				if (state.isFullCube(this.world, this.pos)) {
					out.surface = y + 1.0D;
				} else {
					addPartialShape(state, x, y, z, footprint, Double.POSITIVE_INFINITY, out);
				}
			}
			return true;
		}

		/** @return true when this shape is an overhead or wall collision that ends the column. */
		private boolean addPartialShape(BlockState state, int x, int y, int z, Box footprint, double limit, Column out) {
			VoxelShape shape = state.getCollisionShape(this.world, this.pos);
			if (shape.isEmpty()) {
				return false;
			}
			this.footprintDependent = true;
			double highest = Double.NEGATIVE_INFINITY;
			double obstruction = Double.POSITIVE_INFINITY;
			for (Box box : shape.getBoundingBoxes()) {
				if (box.maxX + x <= footprint.minX || box.minX + x >= footprint.maxX
						|| box.maxZ + z <= footprint.minZ || box.minZ + z >= footprint.maxZ) {
					continue;
				}
				if (box.maxY + y <= limit) {
					highest = Math.max(highest, box.maxY + y);
				} else {
					obstruction = Math.min(obstruction, box.minY + y);
				}
			}
			out.surface = Math.max(out.surface, highest);
			if (obstruction != Double.POSITIVE_INFINITY) {
				out.ceiling = Math.min(out.ceiling, obstruction);
				return true;
			}
			return false;
		}

		private static boolean forbidden(BlockState state) {
			return !state.getFluidState().isEmpty() || state.isOf(Blocks.COBWEB)
					|| CrossedTerrainGeometry.isHazardous(state);
		}
	}
}
