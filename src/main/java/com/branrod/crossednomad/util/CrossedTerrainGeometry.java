package com.branrod.crossednomad.util;

import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.entity.Entity;
import net.minecraft.entity.FallingBlockEntity;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.registry.tag.FluidTags;
import net.minecraft.state.property.Properties;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.world.World;

/** Shared collision-shape rules used by both terrain planning and execution. */
public final class CrossedTerrainGeometry {
	private static final double MAX_DISCRETE_SUPPORT_HEIGHT = 1.001D;
	private static final double MIN_SUPPORT_COVERAGE = 0.35D;
	private static final double SHAPE_EPSILON = 0.001D;
	private static final double ACTION_SOURCE_HORIZONTAL_DISTANCE_SQUARED = 0.64D;
	private static final double ACTION_SOURCE_VERTICAL_TOLERANCE = 0.75D;

	private CrossedTerrainGeometry() {
	}

	/**
	 * Returns the real Y coordinate of a usable support surface below a discrete
	 * feet cell, or {@link Double#NaN} when the centered mob footprint is not
	 * supported. This deliberately rejects narrow vertical collision panels such
	 * as doors, panes, and edge trapdoors while accepting slabs, carpets, snow,
	 * and the broad tread of a stair.
	 */
	public static double findStandY(World world, BlockPos feetPos, double mobWidth) {
		if (world == null || feetPos == null) {
			return Double.NaN;
		}

		BlockPos floorPos = feetPos.down();
		BlockState floorState = world.getBlockState(floorPos);
		if (floorState.isAir()
				|| !floorState.getFluidState().isEmpty()
						&& !floorState.getFluidState().isIn(FluidTags.WATER)) {
			return Double.NaN;
		}

		var shape = floorState.getCollisionShape(world, floorPos);
		if (shape.isEmpty()) {
			return Double.NaN;
		}

		double halfWidth = Math.max(0.1D, mobWidth * 0.5D - SHAPE_EPSILON);
		double minX = 0.5D - halfWidth;
		double maxX = 0.5D + halfWidth;
		double minZ = 0.5D - halfWidth;
		double maxZ = 0.5D + halfWidth;
		double requiredArea = (maxX - minX) * (maxZ - minZ) * MIN_SUPPORT_COVERAGE;
		// The canonical full cube is exactly one unit box. Preserve the same
		// footprint coverage rule, including unusually wide or nonfinite actors,
		// without decomposing the shape or allocating its box list.
		if (shape == net.minecraft.util.shape.VoxelShapes.fullCube()) {
			double overlapX = Math.max(0.0D, Math.min(maxX, 1.0D) - Math.max(minX, 0.0D));
			double overlapZ = Math.max(0.0D, Math.min(maxZ, 1.0D) - Math.max(minZ, 0.0D));
			return overlapX * overlapZ + SHAPE_EPSILON >= requiredArea
					? floorPos.getY() + 1.0D : Double.NaN;
		}
		var boxes = shape.getBoundingBoxes();
		double bestTop = Double.NaN;

		for (Box candidate : boxes) {
			double top = candidate.maxY;
			if (top <= SHAPE_EPSILON || top > MAX_DISCRETE_SUPPORT_HEIGHT) {
				continue;
			}

			double coveredArea = 0.0D;
			for (Box part : boxes) {
				if (Math.abs(part.maxY - top) > SHAPE_EPSILON) {
					continue;
				}

				double overlapX = Math.max(0.0D, Math.min(maxX, part.maxX) - Math.max(minX, part.minX));
				double overlapZ = Math.max(0.0D, Math.min(maxZ, part.maxZ) - Math.max(minZ, part.minZ));
				coveredArea += overlapX * overlapZ;
			}

			if (coveredArea + SHAPE_EPSILON >= requiredArea
					&& (!Double.isFinite(bestTop) || top > bestTop)) {
				bestTop = top;
			}
		}

		return Double.isFinite(bestTop) ? floorPos.getY() + bestTop : Double.NaN;
	}

	public static boolean hasUsableSupport(World world, BlockPos floorPos, double mobWidth) {
		return floorPos != null && Double.isFinite(findStandY(world, floorPos.up(), mobWidth));
	}

	/** Shared terrain danger classification for planning, execution, and searches. */
	public static boolean isHazardous(BlockState state) {
		if (state == null) {
			return true;
		}

		return state.isOf(Blocks.FIRE)
				|| state.isOf(Blocks.SOUL_FIRE)
				|| state.isOf(Blocks.MAGMA_BLOCK)
				|| state.isOf(Blocks.CACTUS)
				|| state.isOf(Blocks.SWEET_BERRY_BUSH)
				|| state.isOf(Blocks.WITHER_ROSE)
				|| state.isOf(Blocks.POWDER_SNOW)
				|| state.isIn(BlockTags.CAMPFIRES)
						&& state.contains(Properties.LIT)
						&& state.get(Properties.LIT);
	}

	/** Blocks that invalidate a deterministic, gravity-only hatch descent. */
	public static boolean altersUncontrolledFall(BlockState state) {
		return fallAlteringClassification(
				state == null,
				state != null && state.isOf(Blocks.COBWEB),
				state != null && (state.isOf(Blocks.NETHER_PORTAL)
						|| state.isOf(Blocks.END_PORTAL)
						|| state.isOf(Blocks.END_GATEWAY)),
				state != null && state.isIn(BlockTags.CLIMBABLE));
	}

	static boolean fallAlteringClassification(
			boolean missingState,
			boolean cobweb,
			boolean portal,
			boolean climbable) {
		return missingState || cobweb || portal || climbable;
	}

	/** Solid supports that restore upward velocity instead of ending a fall. */
	public static boolean bouncesOnLanding(BlockState state) {
		return bouncingLandingClassification(
				state != null && state.isOf(Blocks.SLIME_BLOCK),
				state != null && state.isIn(BlockTags.BEDS));
	}

	static boolean bouncingLandingClassification(boolean slimeBlock, boolean bed) {
		return slimeBlock || bed;
	}

	/**
	 * Shared planner/executor contract for the discrete stand from which a terrain
	 * action may begin. Keeping this in one place prevents a cliff-edge start from
	 * being accepted by the planner but rejected forever by the executor.
	 */
	public static boolean isWithinActionSourceTolerance(
			double actorX,
			double actorY,
			double actorZ,
			BlockPos source,
			double standY) {
		if (source == null || !Double.isFinite(standY)) {
			return false;
		}

		double dx = source.getX() + 0.5D - actorX;
		double dz = source.getZ() + 0.5D - actorZ;
		return Math.abs(actorY - standY) <= ACTION_SOURCE_VERTICAL_TOLERANCE
				&& dx * dx + dz * dz <= ACTION_SOURCE_HORIZONTAL_DISTANCE_SQUARED;
	}

	/** Falling blocks are non-collidable entities but still mutate their landing cell. */
	public static boolean isHardTransientTerrainObstacle(Entity entity) {
		return entity != null && isHardTransientTerrainObstacle(
				entity.isCollidable(),
				entity instanceof FallingBlockEntity,
				entity.isAlive());
	}

	/** Pure predicate used by the world-backed overload and focused regressions. */
	public static boolean isHardTransientTerrainObstacle(
			boolean collidable,
			boolean fallingBlock,
			boolean alive) {
		return collidable || fallingBlock && alive;
	}
}
