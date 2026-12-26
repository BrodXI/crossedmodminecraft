package com.branrod.crossednomad.util;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import com.branrod.crossednomad.entity.Crossed;
import com.branrod.crossednomad.pressure.PressureSettings;

import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.ai.pathing.MobNavigation;
import net.minecraft.entity.ai.pathing.Path;
import net.minecraft.entity.ai.pathing.PathNode;
import net.minecraft.entity.ai.pathing.PathNodeType;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.registry.tag.FluidTags;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.state.property.Properties;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.RaycastContext;
import net.minecraft.world.World;

public final class CrossedNavigationHelper {
	private static final int MAX_NEAREST_REACHABLE_PATH_CHECKS = 16;
	private static final int MAX_SEARCH_PATH_CHECKS = 16;
	private static final int MAX_APPROACH_CANDIDATES = 16;
	static final int IMMEDIATE_PATH_SAFETY_LOOKAHEAD_NODES = 6;
	private static final int DYNAMIC_PATH_SAFETY_LOOKAHEAD_NODES = 2;
	private static final int MAX_POWDER_SNOW_ESCAPE_NODES = 16;
	private static final int MAX_RAYCAST_CHUNK_STEPS = 512;
	private static final double MAX_STEP_UP = 1.001D;
	private static final double BODY_APPROACH_STEP = 0.25D;
	private static final int MAX_BODY_APPROACH_STEPS = 12;
	private static final double BODY_APPROACH_EPSILON = 0.001D;

	private CrossedNavigationHelper() {
	}

	public static Optional<BlockPos> findNearestReachableGroundPos(MobEntity mob, BlockPos origin, int horizontalRadius, int verticalRadius) {
		World world = mob.getWorld();
		int radius = Math.max(0, horizontalRadius);
		int pathChecks = 0;

		for (int distance = 0; distance <= radius; distance++) {
			for (int dx = -distance; dx <= distance; dx++) {
				for (int dz = -distance; dz <= distance; dz++) {
					if (Math.abs(dx) != distance && Math.abs(dz) != distance) {
						continue;
					}

					Optional<BlockPos> candidate = findNearestGroundPos(world, origin.add(dx, 0, dz), verticalRadius);

					if (candidate.isPresent()) {
						if (mob.getBlockPos().equals(candidate.get())) {
							return candidate;
						}

						if (pathChecks >= MAX_NEAREST_REACHABLE_PATH_CHECKS) {
							return Optional.empty();
						}

						pathChecks++;

						if (canReach(mob, candidate.get())) {
							return candidate;
						}
					}
				}
			}
		}

		return Optional.empty();
	}

	public static Optional<BlockPos> pickSearchPosAround(MobEntity mob, BlockPos center, int radius, int verticalRadius, int attempts) {
		int[] pathChecksRemaining = {MAX_SEARCH_PATH_CHECKS};
		Optional<BlockPos> interesting = pickSearchPosAround(mob, center, radius, verticalRadius, attempts, true, pathChecksRemaining);
		return interesting.isPresent()
				? interesting
				: pickSearchPosAround(mob, center, radius, verticalRadius, attempts, false, pathChecksRemaining);
	}

	public static Optional<BlockPos> findNearestLoadedGroundPos(World world, BlockPos origin, int horizontalRadius, int verticalRadius) {
		int radius = Math.max(0, horizontalRadius);

		for (int distance = 0; distance <= radius; distance++) {
			for (int dx = -distance; dx <= distance; dx++) {
				for (int dz = -distance; dz <= distance; dz++) {
					if (Math.abs(dx) != distance && Math.abs(dz) != distance) {
						continue;
					}

					Optional<BlockPos> candidate = findNearestGroundPos(world, origin.add(dx, 0, dz), verticalRadius);

					if (candidate.isPresent()) {
						return candidate;
					}
				}
			}
		}

		return Optional.empty();
	}

	public static boolean isValidGroundPos(World world, BlockPos feetPos) {
		return isValidGroundPos(world, feetPos, 0.6D);
	}

	private static boolean isValidGroundPos(World world, BlockPos feetPos, double mobWidth) {
		return isValidGroundPos(world, feetPos, mobWidth, false);
	}

	/** Nothing in it, or only a piece of a camp that stands so far to the side that a body in the middle never touches it. */
	private static boolean leavesRoom(World world, BlockPos pos, BlockState state) {
		return state.getCollisionShape(world, pos).isEmpty()
				|| state.getBlock() instanceof com.branrod.crossednomad.camp.CampPieceBlock piece && piece.leavesRoom(state);
	}

	/**
	 * The top of a log or a stone of a camp that is no higher than a step and lies on solid ground. Whoever misses the
	 * middle of it only comes down on that ground, so it needs no full tread.
	 */
	private static double stepOver(World world, BlockPos feetPos) {
		BlockPos low = feetPos.down();
		if (!isLoadedStandColumn(world, feetPos) || !(world.getBlockState(low).getBlock() instanceof com.branrod.crossednomad.camp.CampPieceBlock)
				|| CrossedTerrainGeometry.isHazardous(world.getBlockState(low))) { return Double.NaN; }
		var shape = world.getBlockState(low).getCollisionShape(world, low);
		boolean step = !shape.isEmpty() && shape.getMax(net.minecraft.util.math.Direction.Axis.Y) <= 0.6D;
		return step && leavesRoom(world, feetPos, world.getBlockState(feetPos)) && leavesRoom(world, feetPos.up(), world.getBlockState(feetPos.up()))
				&& CrossedTerrainGeometry.hasUsableSupport(world, low.down(), 0.6D) ? low.getY() + shape.getMax(net.minecraft.util.math.Direction.Axis.Y) : Double.NaN;
	}

	private static boolean isValidGroundPos(World world, BlockPos feetPos, double mobWidth, boolean allowPowderSnow) {
		if (world == null
				|| feetPos == null
				|| feetPos.getY() <= world.getBottomY()
				|| feetPos.getY() >= world.getTopY() - 1
				|| !world.isInBuildLimit(feetPos)
				|| !world.isInBuildLimit(feetPos.up())
				|| !world.isInBuildLimit(feetPos.down())
				|| !world.getWorldBorder().contains(feetPos)
				|| world instanceof ServerWorld serverWorld
						&& !serverWorld.isChunkLoaded(new ChunkPos(feetPos).toLong())) {
			return false;
		}

		BlockPos headPos = feetPos.up();
		BlockPos floorPos = feetPos.down();
		BlockState feetState = world.getBlockState(feetPos);
		BlockState headState = world.getBlockState(headPos);
		BlockState floorState = world.getBlockState(floorPos);
		return leavesRoom(world, feetPos, feetState)
				&& leavesRoom(world, headPos, headState)
				&& feetState.getFluidState().isEmpty()
				&& headState.getFluidState().isEmpty()
				&& isSafeSupportFluid(floorState)
				&& (!CrossedTerrainGeometry.isHazardous(feetState) || allowPowderSnow && feetState.isOf(Blocks.POWDER_SNOW))
				&& (!CrossedTerrainGeometry.isHazardous(headState) || allowPowderSnow && headState.isOf(Blocks.POWDER_SNOW))
				&& !CrossedTerrainGeometry.isHazardous(floorState)
				&& CrossedTerrainGeometry.hasUsableSupport(world, floorPos, mobWidth);
	}

	public static boolean isPathUsableForMelee(MobEntity mob, Path path, LivingEntity target) {
		return isMeleeEndpointUsable(mob, path, target)
				&& isTerrainSafePath(mob, path, maximumPlannedDrop(mob));
	}

	/** V2 also accepts a vanilla swimming endpoint without requiring a dry stand beneath it. */
	public static boolean isPathUsableForTraversal(MobEntity mob, Path path, LivingEntity target) {
		if (isPathUsableForMelee(mob, path, target)) {
			return true;
		}
		return isSwimmingEndpointUsable(mob, path, target)
				&& isEntireTerrainSafePath(mob, path, maximumPlannedDrop(mob));
	}

	/**
	 * Endpoint-only counterpart for a caller that already certified the complete path terrain.
	 * This deliberately performs no terrain-path scan; {@link #isPathUsableForTraversal} remains
	 * the safe general-purpose entry point for callers without an existing certification.
	 */
	public static boolean isTraversalEndpointUsableAfterSafetyCheck(MobEntity mob, Path path, LivingEntity target) {
		return isMeleeEndpointUsable(mob, path, target) || isSwimmingEndpointUsable(mob, path, target);
	}

	private static boolean isMeleeEndpointUsable(MobEntity mob, Path path, LivingEntity target) {
		if (mob == null || path == null || path.getEnd() == null || target == null) {
			return false;
		}

		BlockPos end = path.getEnd().getBlockPos();
		// Path.reachesTarget() describes the navigation search result, not whether
		// the mob can actually attack from its final node. In particular, vanilla
		// can mark a route to the ground directly beneath an elevated entity as
		// reached. Always validate the endpoint geometry before allowing that flag
		// to suppress the terrain-access planner.
		return isWorldBackedMeleeEndpoint(mob, end, target)
				&& hasClearAttackLineFromEndpoint(mob, end, target)
				&& hasBodySizedApproachFromEndpoint(mob, end, target);
	}

	private static boolean isSwimmingEndpointUsable(MobEntity mob, Path path, LivingEntity target) {
		if (mob == null || path == null || path.getEnd() == null || target == null
				|| mob.getWorld() != target.getWorld() || !isSwimmableNodeType(path.getEnd().type)) {
			return false;
		}
		BlockPos end = path.getEnd().getBlockPos();
		double swimY = end.getY() + 0.5D;
		return isSafeSwimmableNode(mob, end)
				&& isMeleeEndpoint(end.getX() + 0.5D, swimY, end.getZ() + 0.5D, target.getY(), target.getBoundingBox())
				&& hasClearAttackLineFromEndpoint(mob, end, target)
				&& hasBodySizedApproach(mob, end.getX() + 0.5D, swimY, end.getZ() + 0.5D, target);
	}

	/**
	 * True when a mob-sized body can actually advance from {@code endpoint} to the
	 * target, rather than merely see it from there.
	 *
	 * <p>A collider raycast proves only that a line of sight exists. A
	 * one-block-high slit, a pane, a fence, or an arrow loop passes that ray while
	 * stopping a two-block body, so accepting an endpoint on visibility alone lets
	 * a Crossed settle outside an aperture it can never walk through and suppresses
	 * every terrain plan that would open one. The endpoint is therefore validated
	 * by sweeping the mob's own bounding box toward the target.</p>
	 *
	 * <p>The sweep is retried one block higher because a one-block rise is ordinary
	 * walking, not an obstacle. Terrain is intentionally the only thing that can
	 * reject it: other entities are transient and must not be mistaken for a wall.</p>
	 */
	public static boolean hasBodySizedApproachFromEndpoint(
			MobEntity mob,
			BlockPos endpoint,
			LivingEntity target) {
		if (mob == null || endpoint == null || target == null || mob.getWorld() != target.getWorld()) {
			return false;
		}

		double standY = CrossedTerrainGeometry.findStandY(mob.getWorld(), endpoint, mob.getWidth());
		return Double.isFinite(standY)
				&& hasBodySizedApproach(
						mob,
						endpoint.getX() + 0.5D,
						standY,
						endpoint.getZ() + 0.5D,
						target);
	}

	/** Navigation feasibility from the current position, including a possible one-block step. */
	public static boolean hasBodySizedApproach(MobEntity mob, LivingEntity target) {
		return mob != null
				&& target != null
				&& mob.getWorld() == target.getWorld()
				&& hasBodySizedApproach(mob, mob.getX(), mob.getY(), mob.getZ(), target);
	}

	/** Shared actual-position combat gate; proximity alone never proves an opening. */
	public static boolean isReadyForMelee(MobEntity mob, LivingEntity target) {
		return mob != null && target != null && target.isAlive() && !target.isRemoved()
				&& mob.getWorld() == target.getWorld() && mob.isInAttackRange(target)
				&& mob.canSee(target)
				&& hasBodySizedApproach(mob, mob.getX(), mob.getY(), mob.getZ(), target, false);
	}

	private static boolean hasBodySizedApproach(
			MobEntity mob,
			double startX,
			double startY,
			double startZ,
			LivingEntity target) {
		return hasBodySizedApproach(mob, startX, startY, startZ, target, true);
	}

	private static boolean hasBodySizedApproach(
			MobEntity mob, double startX, double startY, double startZ,
			LivingEntity target, boolean allowStepUp) {
		Box bounds = target.getBoundingBox();
		double deltaX = signedDistanceOutside(startX, bounds.minX, bounds.maxX);
		double deltaZ = signedDistanceOutside(startZ, bounds.minZ, bounds.maxZ);
		double distance = Math.sqrt(deltaX * deltaX + deltaZ * deltaZ);

		double halfWidth = Math.max(0.1D, mob.getWidth() * 0.5D - BODY_APPROACH_EPSILON);
		double height = Math.max(1.0D, mob.getHeight() - 2.0D * BODY_APPROACH_EPSILON);
		Box body = new Box(
				startX - halfWidth,
				startY + BODY_APPROACH_EPSILON,
				startZ - halfWidth,
				startX + halfWidth,
				startY + height,
				startZ + halfWidth);
		int steps = Math.min(
				MAX_BODY_APPROACH_STEPS,
				Math.max(1, (int) Math.ceil(distance / BODY_APPROACH_STEP)));

		return isSweptBodyClear(mob, body, deltaX, deltaZ, steps)
				// Navigation may plan a step; combat must wait until the body physically clears it.
				|| allowStepUp && isSweptBodyClear(mob, body.offset(0.0D, MAX_STEP_UP, 0.0D), deltaX, deltaZ, steps);
	}

	/** Short swept segments cover the full motion without enclosing unrelated diagonal corners. */
	public static boolean hasBodySizedCoordinateApproach(MobEntity mob, Vec3d end) {
		Vec3d delta = end.subtract(mob.getPos());
		int steps = Math.min(MAX_BODY_APPROACH_STEPS,
				Math.max(1, (int) Math.ceil(delta.length() / BODY_APPROACH_STEP)));
		Vec3d segment = delta.multiply(1.0D / steps);
		Box body = mob.getBoundingBox().contract(0.01D);
		for (int step = 0; step < steps; step++) {
			Box swept = body.offset(segment.multiply(step)).stretch(segment);
			if (mob.getWorld().getBlockCollisions(mob, swept).iterator().hasNext()) {
				return false;
			}
		}
		return true;
	}

	private static boolean isSweptBodyClear(
			MobEntity mob,
			Box body,
			double deltaX,
			double deltaZ,
			int steps) {
		for (int step = 1; step <= steps; step++) {
			double progress = (double) step / steps;
			Box swept = body.offset(deltaX * progress, 0.0D, deltaZ * progress);

			if (mob.getWorld().getBlockCollisions(mob, swept).iterator().hasNext()) {
				return false;
			}
		}

		return true;
	}

	/** Signed gap from {@code value} to the nearest edge of [minimum, maximum]. */
	private static double signedDistanceOutside(double value, double minimum, double maximum) {
		if (value < minimum) {
			return minimum - value;
		}

		return value > maximum ? maximum - value : 0.0D;
	}

	private static boolean isWorldBackedMeleeEndpoint(MobEntity mob, BlockPos endpoint, LivingEntity target) {
		if (mob.getWorld() != target.getWorld() || !isLoadedStandColumn(mob.getWorld(), endpoint)) {
			return false;
		}

		double standY = CrossedTerrainGeometry.findStandY(mob.getWorld(), endpoint, mob.getWidth());
		return isMeleeEndpoint(
				endpoint.getX() + 0.5D,
				standY,
				endpoint.getZ() + 0.5D,
				target.getY(),
				target.getBoundingBox());
	}

	/**
	 * Checks only the immediate navigation horizon for an unsafe cliff fall or an
	 * invalid loaded stand. A safe partial path is still useful: it should carry
	 * the mob toward a distant obstacle, then hand off near that obstacle rather
	 * than triggering terrain planning from dozens of blocks away.
	 */
	public static boolean isTerrainSafePath(MobEntity mob, Path path, int maximumSafeDrop) {
		return isTerrainSafePath(mob, path, maximumSafeDrop, IMMEDIATE_PATH_SAFETY_LOOKAHEAD_NODES);
	}

	/** V2 certifies the entire remaining route before treating it as a complete natural solution. */
	public static boolean isEntireTerrainSafePath(MobEntity mob, Path path, int maximumSafeDrop) {
		return path != null && isTerrainSafePath(mob, path, maximumSafeDrop, path.getLength());
	}

	/** Certify vanilla's target-reaching route for a Named player pursuit even
	 * if a BLOCKED node label is stale. Every such edge still needs live,
	 * body-wide collision clearance and grounded support. */
	public static boolean isEntireTerrainSafeNamedPursuitPath(MobEntity mob, Path path, int maximumSafeDrop) {
		return path != null && path.reachesTarget()
				&& isTerrainSafePath(mob, path, maximumSafeDrop, path.getLength(), true);
	}

	public static boolean isImmediateTerrainSafeNamedPursuitPath(MobEntity mob, Path path, int maximumSafeDrop) {
		return path != null && path.reachesTarget()
				&& isTerrainSafePath(mob, path, maximumSafeDrop, DYNAMIC_PATH_SAFETY_LOOKAHEAD_NODES, true);
	}

	/** Rechecks the physically immediate path cells even while the wider window is cached. */
	public static boolean isImmediateTerrainSafePath(MobEntity mob, Path path, int maximumSafeDrop) {
		return isTerrainSafePath(mob, path, maximumSafeDrop, DYNAMIC_PATH_SAFETY_LOOKAHEAD_NODES);
	}

	/**
	 * Same checks for an actor steering in a straight, separately certified corridor to the path's
	 * current node: the chain is verified from that node instead of from the actor's distant cell.
	 */
	public static boolean isTerrainSafePathFromCertifiedNode(
			MobEntity mob, Path path, int maximumSafeDrop, boolean entirePath, boolean verifyBlocked) {
		if (mob == null || path == null || path.isFinished()) {
			return false;
		}
		double standY = getSafePathNodeStandY(mob, path.getNode(path.getCurrentNodeIndex()), false, verifyBlocked);
		return Double.isFinite(standY) && isTerrainSafePath(mob, path, maximumSafeDrop,
				entirePath ? path.getLength() : DYNAMIC_PATH_SAFETY_LOOKAHEAD_NODES,
				verifyBlocked, path.getCurrentNodePos(), standY);
	}

	private static boolean isTerrainSafePath(
			MobEntity mob,
			Path path,
			int maximumSafeDrop,
			int lookaheadNodes) {
		return isTerrainSafePath(mob, path, maximumSafeDrop, lookaheadNodes, false);
	}

	private static boolean isTerrainSafePath(MobEntity mob, Path path,
			int maximumSafeDrop, int lookaheadNodes, boolean verifyBlocked) {
		return mob != null && isTerrainSafePath(mob, path, maximumSafeDrop, lookaheadNodes,
				verifyBlocked, mob.getBlockPos(), mob.getY());
	}

	private static boolean isTerrainSafePath(
			MobEntity mob,
			Path path,
			int maximumSafeDrop,
			int lookaheadNodes,
			boolean verifyBlocked,
			BlockPos origin,
			double originY) {
		if (mob == null || path == null || path.getLength() <= 0) {
			return false;
		}

		int firstNode = Math.max(0, Math.min(path.getCurrentNodeIndex(), path.getLength() - 1));
		int lastNodeExclusive = Math.min(path.getLength(), firstNode + Math.max(1, lookaheadNodes));
		double previousStandY = originY;
		// The current index can already point at a jump landing. Seed the transition
		// check from the actor's authoritative cell so the first remaining node cannot
		// hide an unsupported cell that vanilla omitted or already advanced past.
		BlockPos previousNodePos = origin;
		World world = mob.getWorld();
		boolean escapingPowderSnow = isPowderSnowStand(world, previousNodePos);
		if (escapingPowderSnow && !isValidGroundPos(world, previousNodePos, mob.getWidth(), true)) {
			return false;
		}
		int powderSnowEndExclusive = Math.min(path.getLength(), firstNode + MAX_POWDER_SNOW_ESCAPE_NODES);

		// Extend a short horizon only until dry support is proved. Full-route checks
		// continue normally afterwards, with the powder exception permanently closed.
		for (int index = firstNode; index < lastNodeExclusive
				|| escapingPowderSnow && index < powderSnowEndExclusive; index++) {
			if (escapingPowderSnow && index >= powderSnowEndExclusive) {
				return false;
			}
			PathNode node = path.getNode(index);
			BlockPos nodePos = node == null ? null : node.getBlockPos();
			// On top of a fence vanilla begins the path in the cell above the one they stand in.
			if (index == 0 && node != null && standsJustBelow(mob, origin, originY, node)) { continue; }
			boolean powderSnowNode = isPowderSnowStand(world, nodePos);
			if (powderSnowNode && !escapingPowderSnow) {
				return false;
			}
			double nodeStandY = getSafePathNodeStandY(mob, node, escapingPowderSnow, verifyBlocked);
			if (nodePos == null
					|| !isSafeHorizontalNodeTransition(previousNodePos, nodePos)
					|| !Double.isFinite(nodeStandY)
					|| !isSafeVerticalTransition(previousStandY, nodeStandY, maximumSafeDrop)) {
				return false;
			}
			// Vanilla can include BLOCKED-typed waypoints on real dry treads.
			// A full collision sweep rules out walls and diagonal corner cuts.
			if (verifyBlocked && (node.type == PathNodeType.BLOCKED
					|| index > 0 && path.getNode(index - 1).type == PathNodeType.BLOCKED)
					&& !isPhysicallyClearDryEdge(mob, previousNodePos, previousStandY, nodePos, nodeStandY)) {
				return false;
			}
			previousNodePos = nodePos;
			previousStandY = nodeStandY;
			escapingPowderSnow &= powderSnowNode;
		}

		return !escapingPowderSnow;
	}

	/** Whether this first node is only where they are already, rounded up because what holds them is taller than a block. */
	private static boolean standsJustBelow(MobEntity mob, BlockPos origin, double originY, PathNode node) {
		return node.type == PathNodeType.OPEN && mob.isOnGround() && originY == mob.getY() && originY - origin.getY() >= 0.5D
				&& node.getBlockPos().equals(origin.up()) && !Double.isFinite(CrossedTerrainGeometry.findStandY(mob.getWorld(), origin, mob.getWidth()));
	}

	private static boolean isPowderSnowStand(World world, BlockPos feetPos) {
		return isLoadedStandColumn(world, feetPos)
				&& (world.getBlockState(feetPos).isOf(Blocks.POWDER_SNOW)
						|| world.getBlockState(feetPos.up()).isOf(Blocks.POWDER_SNOW));
	}

	static boolean isSafeHorizontalNodeTransition(BlockPos previous, BlockPos current) {
		if (current == null) {
			return false;
		}
		if (previous == null) {
			return true;
		}

		// Vanilla may represent a one-block-gap jump by linking the two supported
		// landing nodes directly. Checking only those endpoints calls the route safe
		// even though a crowded mob can miss the jump and fall. Terrain access must
		// see that skipped land cell and bridge it; ordinary adjacent/diagonal steps
		// remain valid and vertical transitions are bounded separately below.
		return Math.abs(current.getX() - previous.getX()) <= 1
				&& Math.abs(current.getZ() - previous.getZ()) <= 1;
	}

	static int safetyLookaheadEnd(int firstNode, int pathLength) {
		int safeFirst = Math.max(0, Math.min(firstNode, Math.max(0, pathLength)));
		return Math.min(pathLength, safeFirst + IMMEDIATE_PATH_SAFETY_LOOKAHEAD_NODES);
	}

	private static double getSafePathNodeStandY(
			MobEntity mob, PathNode node, boolean allowPowderSnow, boolean verifyBlocked) {
		if (node == null) {
			return Double.NaN;
		}

		// Respect the entity's live node penalties rather than accepting a node only
		// because its block geometry happens to be traversable. This keeps the safety
		// handoff aligned with vanilla navigation and lets archetypes/configuration
		// deliberately forbid a node type without the melee goal repeatedly restarting
		// that same path.
		World world = mob.getWorld();
		BlockPos pos = node.getBlockPos();
		boolean liveDryBlocked = verifyBlocked && !allowPowderSnow
				&& node.type == PathNodeType.BLOCKED
				&& isValidGroundPos(world, pos, mob.getWidth());
		if (node.type != null && mob.getPathfindingPenalty(node.type) < 0.0F
				&& !liveDryBlocked) {
			return Double.NaN;
		}
		if (isValidGroundPos(world, pos, mob.getWidth(), allowPowderSnow)) {
			return CrossedTerrainGeometry.findStandY(world, pos, mob.getWidth());
		}
		double over = stepOver(world, pos);
		if (Double.isFinite(over)) { return over; }
		// The escape prefix must end on dry supported ground, never on a swimming
		// or door fallback. Powder is allowed only in the body, never in its floor.
		if (allowPowderSnow) {
			return Double.NaN;
		}

		if (isSwimmableNodeType(node.type) && isSafeSwimmableNode(mob, pos)) {
			return pos.getY() + 0.5D;
		}

		if (isPermittedDoorNodeType(node.type) && isSafeDoorStand(mob, pos)) {
			return CrossedTerrainGeometry.findStandY(world, pos, mob.getWidth());
		}

		return Double.NaN;
	}

	private static boolean isPhysicallyClearDryEdge(
			MobEntity mob, BlockPos from, double fromY, BlockPos to, double toY) {
		if (from == null || to == null || !Double.isFinite(fromY) || !Double.isFinite(toY)
				|| !isValidGroundPos(mob.getWorld(), from, mob.getWidth())
				|| !isValidGroundPos(mob.getWorld(), to, mob.getWidth())
				|| !isSafeHorizontalNodeTransition(from, to)) {
			return false;
		}
		// A high horizontal sweep can pass over the lower orthogonal corners of a
		// descending diagonal, then incorrectly certify a body that must enter
		// those corners as gravity lowers it. A stale BLOCKED label is forgiven
		// only when both lower corner columns are genuinely dry and clear.
		if (fromY > toY + BODY_APPROACH_EPSILON
				&& from.getX() != to.getX() && from.getZ() != to.getZ()
				&& (!isClearDescendingDiagonalCorner(mob.getWorld(),
						new BlockPos(from.getX(), to.getY(), to.getZ()), fromY, mob.getHeight())
						|| !isClearDescendingDiagonalCorner(mob.getWorld(),
								new BlockPos(to.getX(), to.getY(), from.getZ()), fromY, mob.getHeight()))) {
			return false;
		}
		double half = Math.max(0.1D, mob.getWidth() * 0.5D - BODY_APPROACH_EPSILON);
		double height = Math.max(1.0D, mob.getHeight() - 2.0D * BODY_APPROACH_EPSILON);
		double y = Math.max(fromY, toY) + BODY_APPROACH_EPSILON;
		double x = from.getX() + 0.5D, z = from.getZ() + 0.5D;
		Box body = new Box(x - half, y, z - half, x + half, y + height, z + half);
		return !mob.getWorld().getBlockCollisions(mob, body.stretch(
				to.getX() - from.getX(), 0.0D, to.getZ() - from.getZ()))
				.iterator().hasNext();
	}

	/**
	 * Requires the real lower diagonal shoulder to be clear through the
	 * descending body's height, not just at the higher sweep altitude.
	 * Checking only off-axis cells avoids mistaking the source support floor
	 * for an obstruction during an otherwise valid downward step.
	 */
	private static boolean isClearDescendingDiagonalCorner(World world, BlockPos corner,
			double higherStandY, double bodyHeight) {
		if (!isLoadedStandColumn(world, corner)) {
			return false;
		}
		int upperExclusive = Math.min(world.getTopY(),
				(int) Math.ceil(higherStandY + bodyHeight - BODY_APPROACH_EPSILON));
		for (int y = corner.getY(); y < upperExclusive; y++) {
			BlockPos pos = new BlockPos(corner.getX(), y, corner.getZ());
			BlockState state = world.getBlockState(pos);
			if (!state.getCollisionShape(world, pos).isEmpty()
					|| !state.getFluidState().isEmpty()
					|| CrossedTerrainGeometry.isHazardous(state)) {
				return false;
			}
		}
		return true;
	}

	static boolean isSwimmableNodeType(PathNodeType type) {
		return type == PathNodeType.WATER || type == PathNodeType.WATER_BORDER;
	}

	static boolean isPermittedDoorNodeType(PathNodeType type) {
		return type == PathNodeType.WALKABLE_DOOR
				|| type == PathNodeType.DOOR_OPEN
				|| type == PathNodeType.DOOR_WOOD_CLOSED;
	}

	/** Water a swimming Crossed may occupy: loaded, unobstructed and free of hazards. */
	public static boolean isSafeSwimmableNode(MobEntity mob, BlockPos feetPos) {
		if (!(mob.getNavigation() instanceof MobNavigation navigation)
				|| !navigation.canSwim()
				|| !isLoadedStandColumn(mob.getWorld(), feetPos)) {
			return false;
		}

		World world = mob.getWorld();
		BlockState feetState = world.getBlockState(feetPos);
		BlockState headState = world.getBlockState(feetPos.up());
		boolean feetWater = feetState.getFluidState().isIn(FluidTags.WATER);
		boolean headWater = headState.getFluidState().isIn(FluidTags.WATER);
		return (feetWater || headWater)
				&& feetState.getCollisionShape(world, feetPos).isEmpty()
				&& headState.getCollisionShape(world, feetPos.up()).isEmpty()
				&& !CrossedTerrainGeometry.isHazardous(feetState)
				&& !CrossedTerrainGeometry.isHazardous(headState);
	}

	private static boolean isSafeDoorStand(MobEntity mob, BlockPos feetPos) {
		World world = mob.getWorld();
		if (!isLoadedStandColumn(world, feetPos)) {
			return false;
		}

		BlockState feetState = world.getBlockState(feetPos);
		BlockState headState = world.getBlockState(feetPos.up());
		BlockState floorState = world.getBlockState(feetPos.down());
		return isPassableOrPermittedDoorState(mob, feetPos, feetState)
				&& isPassableOrPermittedDoorState(mob, feetPos.up(), headState)
				&& feetState.getFluidState().isEmpty()
				&& headState.getFluidState().isEmpty()
				&& isSafeSupportFluid(floorState)
				&& !CrossedTerrainGeometry.isHazardous(feetState)
				&& !CrossedTerrainGeometry.isHazardous(headState)
				&& !CrossedTerrainGeometry.isHazardous(floorState)
				&& CrossedTerrainGeometry.hasUsableSupport(world, feetPos.down(), mob.getWidth());
	}

	private static boolean isPassableOrPermittedDoorState(MobEntity mob, BlockPos pos, BlockState state) {
		World world = mob.getWorld();
		if (state.getCollisionShape(world, pos).isEmpty()) {
			return true;
		}

		if (!state.contains(Properties.OPEN)) {
			return false;
		}

		if (state.get(Properties.OPEN)) {
			return true;
		}

		return mob instanceof Crossed crossed
				&& CrossedWorldModificationPolicy.canOpen(world, pos, state, mob)
				&& CrossedBlockBreakHelper.canCrossedOpen(
						state,
						crossed.getArchetype(),
						crossed.isHuntLeader());
	}

	private static boolean isSafeSupportFluid(BlockState state) {
		return state.getFluidState().isEmpty() || state.getFluidState().isIn(FluidTags.WATER);
	}

	private static boolean isLoadedStandColumn(World world, BlockPos feetPos) {
		return world != null
				&& feetPos != null
				&& feetPos.getY() > world.getBottomY()
				&& feetPos.getY() < world.getTopY() - 1
				&& world.isInBuildLimit(feetPos)
				&& world.isInBuildLimit(feetPos.up())
				&& world.isInBuildLimit(feetPos.down())
				&& world.getWorldBorder().contains(feetPos)
				&& (!(world instanceof ServerWorld serverWorld)
						|| serverWorld.isChunkLoaded(new ChunkPos(feetPos).toLong()));
	}

	private static boolean hasClearAttackLineFromEndpoint(MobEntity mob, BlockPos endpoint, LivingEntity target) {
		if (mob.getWorld() != target.getWorld() || !isLoadedStandColumn(mob.getWorld(), endpoint)) {
			return false;
		}

		double standY = CrossedTerrainGeometry.findStandY(mob.getWorld(), endpoint, mob.getWidth());
		if (!Double.isFinite(standY)) {
			standY = endpoint.getY();
		}

		Vec3d origin = new Vec3d(
				endpoint.getX() + 0.5D,
				standY + mob.getHeight() * 0.85D,
				endpoint.getZ() + 0.5D);
		if (!areRayChunksLoaded(mob.getWorld(), origin, target.getEyePos())) {
			return false;
		}

		return mob.getWorld().raycast(new RaycastContext(
				origin,
				target.getEyePos(),
				RaycastContext.ShapeType.COLLIDER,
				RaycastContext.FluidHandling.NONE,
				mob)).getType() == HitResult.Type.MISS;
	}

	private static boolean areRayChunksLoaded(World world, Vec3d start, Vec3d end) {
		if (!(world instanceof ServerWorld serverWorld)) {
			return true;
		}

		int chunkX = BlockPos.ofFloored(start).getX() >> 4;
		int chunkZ = BlockPos.ofFloored(start).getZ() >> 4;
		int endChunkX = BlockPos.ofFloored(end).getX() >> 4;
		int endChunkZ = BlockPos.ofFloored(end).getZ() >> 4;
		long chunkSteps = Math.abs((long) endChunkX - chunkX) + Math.abs((long) endChunkZ - chunkZ) + 1L;
		if (chunkSteps > MAX_RAYCAST_CHUNK_STEPS) {
			return false;
		}

		double dx = end.x - start.x;
		double dz = end.z - start.z;
		int stepX = Integer.compare(endChunkX, chunkX);
		int stepZ = Integer.compare(endChunkZ, chunkZ);
		double tDeltaX = stepX == 0 ? Double.POSITIVE_INFINITY : 16.0D / Math.abs(dx);
		double tDeltaZ = stepZ == 0 ? Double.POSITIVE_INFINITY : 16.0D / Math.abs(dz);
		double nextBoundaryX = stepX > 0 ? (chunkX + 1) * 16.0D : chunkX * 16.0D;
		double nextBoundaryZ = stepZ > 0 ? (chunkZ + 1) * 16.0D : chunkZ * 16.0D;
		double tMaxX = stepX == 0 ? Double.POSITIVE_INFINITY : (nextBoundaryX - start.x) / dx;
		double tMaxZ = stepZ == 0 ? Double.POSITIVE_INFINITY : (nextBoundaryZ - start.z) / dz;

		for (long checked = 0; checked < chunkSteps; checked++) {
			if (!serverWorld.isChunkLoaded(new ChunkPos(chunkX, chunkZ).toLong())) {
				return false;
			}

			if (chunkX == endChunkX && chunkZ == endChunkZ) {
				return true;
			}

			if (tMaxX < tMaxZ) {
				chunkX += stepX;
				tMaxX += tDeltaX;
			} else if (tMaxZ < tMaxX) {
				chunkZ += stepZ;
				tMaxZ += tDeltaZ;
			} else {
				chunkX += stepX;
				chunkZ += stepZ;
				tMaxX += tDeltaX;
				tMaxZ += tDeltaZ;
			}
		}

		return false;
	}

	static boolean hasSafeVerticalTransitions(List<BlockPos> nodes, int maximumSafeDrop) {
		if (nodes == null || nodes.isEmpty()) {
			return false;
		}

		int safeDrop = Math.max(0, maximumSafeDrop);
		BlockPos previous = nodes.get(0);
		for (int index = 1; index < nodes.size(); index++) {
			BlockPos current = nodes.get(index);
			if (previous == null || current == null
					|| !isSafeVerticalTransition(previous.getY(), current.getY(), safeDrop)) {
				return false;
			}
			previous = current;
		}

		return true;
	}

	static boolean isSafeVerticalTransition(double previousY, double currentY, int maximumSafeDrop) {
		int safeDrop = Math.max(0, maximumSafeDrop);
		return Double.isFinite(previousY)
				&& Double.isFinite(currentY)
				&& previousY - currentY <= safeDrop + 0.001D
				&& currentY - previousY <= MAX_STEP_UP;
	}

	static boolean isMeleeEndpoint(BlockPos end, BlockPos targetPos) {
		if (end == null || targetPos == null) {
			return false;
		}

		double deltaX = end.getX() - targetPos.getX();
		double deltaY = end.getY() - targetPos.getY();
		double deltaZ = end.getZ() - targetPos.getZ();
		return Math.abs(deltaY) <= 1.0D
				&& deltaX * deltaX + deltaY * deltaY + deltaZ * deltaZ <= 2.25D;
	}

	static boolean isMeleeEndpoint(
			double endpointX,
			double endpointStandY,
			double endpointZ,
			double targetY,
			Box targetBounds) {
		if (!Double.isFinite(endpointX)
				|| !Double.isFinite(endpointStandY)
				|| !Double.isFinite(endpointZ)
				|| !Double.isFinite(targetY)
				|| targetBounds == null) {
			return false;
		}

		double deltaX = distanceOutside(endpointX, targetBounds.minX, targetBounds.maxX);
		double deltaY = endpointStandY - targetY;
		double deltaZ = distanceOutside(endpointZ, targetBounds.minZ, targetBounds.maxZ);
		return Math.abs(deltaY) <= 1.0D
				&& deltaX * deltaX + deltaY * deltaY + deltaZ * deltaZ <= 2.25D;
	}

	private static double distanceOutside(double value, double minimum, double maximum) {
		if (value < minimum) {
			return minimum - value;
		}
		if (value > maximum) {
			return value - maximum;
		}
		return 0.0D;
	}

	public static Optional<ApproachPath> findBestReachableApproachPath(
			MobEntity mob,
			BlockPos objective,
			int horizontalRadius,
			int verticalRadius) {
		return findBestReachableApproachPath(mob, objective, 1, horizontalRadius, verticalRadius);
	}

	public static Optional<ApproachPath> findBestReachableApproachPath(
			MobEntity mob,
			BlockPos objective,
			int minimumHorizontalRadius,
			int maximumHorizontalRadius,
			int verticalRadius) {
		if (objective == null || maximumHorizontalRadius <= 0) {
			return Optional.empty();
		}

		World world = mob.getWorld();
		ApproachPath best = null;
		Set<BlockPos> seen = new HashSet<>();
		int radius = Math.max(1, maximumHorizontalRadius);
		int firstRadius = Math.max(1, Math.min(radius, minimumHorizontalRadius));

		for (BlockPos offset : sampleApproachOffsets(firstRadius, radius)) {
			Optional<BlockPos> grounded = findNearestGroundPos(world, objective.add(offset), verticalRadius);

			if (grounded.isEmpty() || !seen.add(grounded.get())) {
				continue;
			}

			BlockPos candidate = grounded.get();

			if (mob.getBlockPos().equals(candidate)) {
				continue;
			}

			Path path = mob.getNavigation().findPathTo(candidate, 0);

			if (path == null
					|| !path.reachesTarget()
					|| !isTerrainSafePath(mob, path, maximumPlannedDrop(mob))) {
				continue;
			}

			double objectiveDistance = candidate.getSquaredDistance(objective);
			double mobDistance = candidate.getSquaredDistance(mob.getBlockPos());
			double score = objectiveDistance * 2.0D
					+ path.getLength() * 4.0D
					+ Math.abs(candidate.getY() - objective.getY()) * 6.0D
					+ mobDistance * 0.08D;

			if (best == null || score < best.score()) {
				best = new ApproachPath(candidate.toImmutable(), path, score);
			}
		}

		return Optional.ofNullable(best);
	}

	private static Optional<BlockPos> pickSearchPosAround(
			MobEntity mob,
			BlockPos center,
			int radius,
			int verticalRadius,
			int attempts,
			boolean requireInterestingNeighbor,
			int[] pathChecksRemaining) {
		Random random = mob.getRandom();
		World world = mob.getWorld();

		for (int i = 0; i < attempts; i++) {
			BlockPos raw = center.add(
					random.nextBetween(-radius, radius),
					random.nextBetween(-verticalRadius, verticalRadius),
					random.nextBetween(-radius, radius));
			Optional<BlockPos> candidate = findNearestGroundPos(world, raw, verticalRadius);

			if (candidate.isEmpty() || (requireInterestingNeighbor && !hasInterestingNeighbor(world, candidate.get()))) {
				continue;
			}

			if (mob.getBlockPos().equals(candidate.get())) {
				return candidate;
			}

			if (pathChecksRemaining[0] <= 0) {
				return Optional.empty();
			}

			pathChecksRemaining[0]--;

			if (canReach(mob, candidate.get())) {
				return candidate;
			}
		}

		return Optional.empty();
	}

	private static Optional<BlockPos> findNearestGroundPos(World world, BlockPos origin, int verticalRadius) {
		if (!isChunkLoaded(world, origin)) {
			return Optional.empty();
		}

		int centerY = clamp(origin.getY(), world.getBottomY() + 1, world.getTopY() - 2);
		int radius = Math.max(1, verticalRadius);

		for (int dy = 0; dy <= radius; dy++) {
			Optional<BlockPos> up = testGroundPos(world, new BlockPos(origin.getX(), centerY + dy, origin.getZ()));

			if (up.isPresent()) {
				return up;
			}

			if (dy > 0) {
				Optional<BlockPos> down = testGroundPos(world, new BlockPos(origin.getX(), centerY - dy, origin.getZ()));

				if (down.isPresent()) {
					return down;
				}
			}
		}

		return Optional.empty();
	}

	private static List<BlockPos> sampleApproachOffsets(int minimumRadius, int maximumRadius) {
		int radiusCount = maximumRadius - minimumRadius + 1;
		int sampledRings = Math.min(radiusCount, MAX_APPROACH_CANDIDATES);
		List<BlockPos> offsets = new ArrayList<>(MAX_APPROACH_CANDIDATES);

		for (int ringIndex = 0; ringIndex < sampledRings && offsets.size() < MAX_APPROACH_CANDIDATES; ringIndex++) {
			int radius = sampleRadius(minimumRadius, maximumRadius, ringIndex, sampledRings);
			int remainingRings = sampledRings - ringIndex;
			int samplesForRing = Math.max(1, (MAX_APPROACH_CANDIDATES - offsets.size()) / remainingRings);
			int perimeter = radius * 8;
			int phase = Math.floorMod(radius * 3 + ringIndex * 5, perimeter);

			for (int sampleIndex = 0; sampleIndex < samplesForRing; sampleIndex++) {
				int perimeterIndex = Math.floorMod(phase + sampleIndex * perimeter / samplesForRing, perimeter);
				offsets.add(offsetOnSquareRing(radius, perimeterIndex));
			}
		}

		return offsets;
	}

	private static int sampleRadius(int minimumRadius, int maximumRadius, int ringIndex, int sampledRings) {
		if (sampledRings <= 1) {
			return minimumRadius;
		}

		return minimumRadius + Math.round((maximumRadius - minimumRadius) * (ringIndex / (float) (sampledRings - 1)));
	}

	private static BlockPos offsetOnSquareRing(int radius, int perimeterIndex) {
		int side = perimeterIndex / (radius * 2);
		int offset = perimeterIndex % (radius * 2);

		return switch (side) {
			case 0 -> new BlockPos(-radius + offset, 0, -radius);
			case 1 -> new BlockPos(radius, 0, -radius + offset);
			case 2 -> new BlockPos(radius - offset, 0, radius);
			default -> new BlockPos(-radius, 0, radius - offset);
		};
	}

	private static Optional<BlockPos> testGroundPos(World world, BlockPos feetPos) {
		if (!isChunkLoaded(world, feetPos)) {
			return Optional.empty();
		}

		return isValidGroundPos(world, feetPos) ? Optional.of(feetPos.toImmutable()) : Optional.empty();
	}

	private static boolean canReach(MobEntity mob, BlockPos pos) {
		if (mob.getBlockPos().equals(pos)) {
			return true;
		}

		Path path = CrossedNaturalPathProbe.findFreshPathTo(mob, pos, 0);
		return path != null
				&& path.reachesTarget()
				&& isTerrainSafePath(mob, path, maximumPlannedDrop(mob));
	}

	private static int maximumPlannedDrop(MobEntity mob) {
		return mob instanceof Crossed crossed
				? crossed.getMaximumPlannedDrop()
				: PressureSettings.getTerrainMaxSafeDrop();
	}

	private static boolean isOpenForMob(World world, BlockPos pos) {
		return world.getBlockState(pos).getCollisionShape(world, pos).isEmpty();
	}

	/**
	 * Whether a chunk's blocks can be read now, without loading anything. {@code ServerWorld.isChunkLoaded(long)}
	 * asks instead whether its saved entities have been read from disk, which comes ticks after the blocks.
	 */
	public static boolean isTerrainLoaded(ServerWorld world, int chunkX, int chunkZ) {
		return world.getChunkManager().getWorldChunk(chunkX, chunkZ) != null;
	}

	private static boolean isChunkLoaded(World world, BlockPos pos) {
		if (world instanceof ServerWorld serverWorld) {
			return serverWorld.isChunkLoaded(new ChunkPos(pos).toLong());
		}

		return true;
	}

	private static boolean hasInterestingNeighbor(World world, BlockPos feetPos) {
		for (int dx = -1; dx <= 1; dx++) {
			for (int dy = 0; dy <= 2; dy++) {
				for (int dz = -1; dz <= 1; dz++) {
					if (dx == 0 && dy == 0 && dz == 0) {
						continue;
					}

					BlockPos pos = feetPos.add(dx, dy, dz);

					if (!isChunkLoaded(world, pos)) {
						continue;
					}

					BlockState state = world.getBlockState(pos);

					if (CrossedBlockBreakHelper.isDoorOrTrapdoorLike(state)
							|| CrossedBlockBreakHelper.isFenceLike(state)
							|| CrossedBlockBreakHelper.isGlassLike(state)
							|| state.isIn(BlockTags.CLIMBABLE)) {
						return true;
					}

					if (!state.getCollisionShape(world, pos).isEmpty() && isOpenForMob(world, pos.up())) {
						return true;
					}
				}
			}
		}

		return false;
	}

	private static int clamp(int value, int min, int max) {
		return Math.max(min, Math.min(max, value));
	}

	public record ApproachPath(BlockPos targetPos, Path path, double score) {
	}
}
