package com.branrod.crossednomad.util;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;

import com.branrod.crossednomad.entity.Crossed;
import com.branrod.crossednomad.entity.CrossedArchetype;
import com.branrod.crossednomad.pressure.PressureSettings;

import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.registry.RegistryKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.World;

/**
 * Short-lived, server-only reservations for terrain-plan actions. A reservation
 * owns both the block being modified and the stand cell the plan intends to
 * enter, preventing builders and breakers from trying to occupy or modify each
 * other's route at the same time.
 */
public final class CrossedTerrainCoordinator {
	// Only a FULL 90-tick, physically obstructed live pillar may produce a shared
	// site ticket. The bounded 180-tick memory is not a claim or MOVE order.
	static final long SHARED_BLOCKED_PILLAR_SITE_TICKS = 180L;
	static final int MAX_SHARED_BLOCKED_PILLAR_SITES = 12;
	private static final int CLAIM_TTL_TICKS = 60;
	private static final int ROUTE_TTL_TICKS = 100;
	private static final int MAX_RETAINED_ROUTE_CELLS = 128;
	// One owner can physically spend at most sixteen supports before its
	// bounded inventory is exhausted; do not extend prior completed handoffs.
	private static final int MAX_COMPLETED_HANDOFFS_PER_OWNER = 16;
	private static final int MAX_ACTIVE_ROUTE_CELLS = MAX_RETAINED_ROUTE_CELLS + 2;
	private static final int MIN_ROUTE_CORRIDOR_RADIUS = 6;
	/*
	 * Effective coordination range is capped at three times the configured breach
	 * scan radius (whose validated maximum is eight), then doubled for a route
	 * corridor. Querying this bounded maximum makes conflict detection symmetric:
	 * a small-range arrival must still discover an already-leased large corridor.
	 */
	private static final int MAX_ROUTE_CORRIDOR_RADIUS = 48;
	private static final int ROUTE_BUCKET_SIZE = 16;
	private static final double SHARED_OBJECTIVE_RADIUS_SQUARED = 64.0D;
	private static final String BREAK_ACTION = "BREAK";
	private static final String COMPLETED_ACTION = "COMPLETED";
	/*
	 * A weak server key keeps integrated-server restarts and test servers isolated
	 * without retaining a stopped server solely because a short lease remains.
	 */
	private static final Map<MinecraftServer, ServerState> SERVER_STATES = new WeakHashMap<>();
	private static boolean registered;

	private CrossedTerrainCoordinator() {
	}

	/** A specific live pillar lease, never a corridor-wide instruction to move. */
	public record PillarClearance(UUID owner, BlockPos base, long sequence) {}

	public static synchronized PillarClearance findPillarClearance(Crossed follower) {
		if (!(follower.getWorld() instanceof ServerWorld world) || follower.getTarget() == null) {
			return null;
		}
		ServerState server = SERVER_STATES.get(world.getServer());
		DimensionState state = server == null ? null : server.findDimension(world.getRegistryKey());
		if (state == null) { return null; }
		Box body = follower.getBoundingBox();
		BlockPos.Mutable cell = new BlockPos.Mutable();
		for (int x = MathHelper.floor(body.minX); x <= MathHelper.floor(body.maxX); x++) {
			for (int z = MathHelper.floor(body.minZ); z <= MathHelper.floor(body.maxZ); z++) {
				for (int y = MathHelper.floor(body.minY); y <= MathHelper.floor(body.maxY); y++) {
					cell.set(x, y, z);
					if (!body.intersects(new Box(cell))) { continue; }
					for (UUID owner : state.claimsByActionCell.ownersAt(cell)) {
						TerrainClaim claim = state.claim(owner);
						if (claim == null) { continue; }
						if (livePillarClearance(follower, world, claim)) {
							return new PillarClearance(claim.owner(), claim.actionBlock(), claim.sequence());
						}
					}
				}
			}
		}
		return null;
	}

	/** The same indexed, exact claim sequence used by a genuine blocked pillar. */
	public static synchronized PillarClearance liveExactPillarClaim(Crossed owner, BlockPos base) {
		if (owner == null || base == null || !(owner.getWorld() instanceof ServerWorld world)
				|| owner.getTarget() == null || !owner.isValidLiveTarget(owner.getTarget())) { return null; }
		ServerState server = SERVER_STATES.get(world.getServer());
		DimensionState state = server == null ? null : server.findDimension(world.getRegistryKey());
		TerrainClaim claim = state == null ? null : state.claim(owner.getUuid());
		if (claim == null || !claim.actionBlock().equals(base) || !"PILLAR_UP".equals(claim.actionType())
				|| claim.expiresAt() <= world.getTime() || !claim.standCell().equals(base.up())
				|| !owner.getTarget().getUuid().equals(claim.objectiveToken())
				|| !isReservationCellValid(world, base) || !isReservationCellValid(world, base.up())
				|| !owner.getTraversalGoal().ownsLivePillarClearance(base, claim.objectiveToken())) { return null; }
		return new PillarClearance(owner.getUuid(), base, claim.sequence());
	}

	/** Tagged GameTest failure diagnostics only. Never renews, acquires or
	 * changes a claim and does not run on the normal untagged pursuit path. */
	public static synchronized String debugExactPillarClaimLoss(Crossed owner, BlockPos base) {
		if (owner == null || base == null || !(owner.getWorld() instanceof ServerWorld world)) {
			return "owner-or-world-unavailable";
		}
		ServerState server = SERVER_STATES.get(world.getServer());
		DimensionState state = server == null ? null : server.findDimension(world.getRegistryKey());
		TerrainClaim claim = state == null ? null : state.claim(owner.getUuid());
		RouteLease route = state == null ? null : state.route(owner.getUuid());
		if (claim == null) { return "no-claim route=" + (route == null ? "none" : route.actionType()); }
		return "claimType=" + claim.actionType()
				+ " claimBaseMatch=" + claim.actionBlock().equals(base)
				+ " claimStandMatch=" + claim.standCell().equals(base.up())
				+ " claimTTL=" + (claim.expiresAt() - world.getTime())
				+ " targetTokenMatch=" + (owner.getTarget() != null
						&& owner.getTarget().getUuid().equals(claim.objectiveToken()))
				+ " groupMatch=" + claim.group().equals(groupIdentity(owner))
				+ " route=" + (route == null ? "none" : route.actionType())
				+ " routeTTL=" + (route == null ? -1L : route.expiresAt() - world.getTime())
				+ " actionActive=" + owner.getTraversalGoal().ownsLivePillarClearance(base, claim.objectiveToken());
	}

	public static synchronized boolean isLivePillarClearance(Crossed follower, PillarClearance clearance) {
		if (clearance == null || !(follower.getWorld() instanceof ServerWorld world)) { return false; }
		ServerState server = SERVER_STATES.get(world.getServer());
		DimensionState state = server == null ? null : server.findDimension(world.getRegistryKey());
		TerrainClaim claim = state == null ? null : state.claim(clearance.owner());
		return claim != null && claim.sequence() == clearance.sequence()
				&& claim.actionBlock().equals(clearance.base()) && livePillarClearance(follower, world, claim);
	}

	private static boolean livePillarClearance(Crossed follower, ServerWorld world, TerrainClaim claim) {
		if (!"PILLAR_UP".equals(claim.actionType()) || claim.expiresAt() <= world.getTime()
				|| claim.owner().equals(follower.getUuid())
				|| follower.getTarget() == null || !follower.isValidLiveTarget(follower.getTarget())
				|| !follower.getTarget().getUuid().equals(claim.objectiveToken())
				|| !claim.standCell().equals(claim.actionBlock().up())
				|| !isReservationCellValid(world, claim.actionBlock())
				|| !isReservationCellValid(world, claim.standCell())) { return false; }
		return world.getEntity(claim.owner()) instanceof Crossed owner
				&& owner.isAlive() && owner.getTarget() == follower.getTarget()
				&& owner.getTraversalGoal().ownsLivePillarClearance(claim.actionBlock(), claim.objectiveToken());
	}

	/**
	 * Share only an exact, source-verified pillar obstruction after the original
	 * 90-tick retirement. A second Named chasing the same live player must not
	 * burn another lease and material on that still-blocked cube immediately.
	 * No follower movement or construction claim is changed by this ticket.
	 */
	public static synchronized boolean rememberPhysicallyBlockedPillar(Crossed owner, BlockPos base) {
		if (owner == null || base == null || owner.getArchetype() != CrossedArchetype.NAMED_CREW
				|| !(owner.getWorld() instanceof ServerWorld world)
				|| !(owner.getTarget() instanceof PlayerEntity player)
				|| !owner.isValidLiveTarget(player)
				|| liveExactPillarClaim(owner, base) == null) { return false; }
		ServerState server = SERVER_STATES.get(world.getServer());
		DimensionState state = server == null ? null : server.findDimension(world.getRegistryKey());
		if (state == null) { return false; }
		state.rememberBlockedPillar(player.getUuid(), base, world.getTime());
		return true;
	}

	/** Source-local, capped failed-site hints for one live player, not global bans. */
	public static synchronized Set<BlockPos> recentPhysicallyBlockedPillars(
			Crossed follower, UUID targetToken, long now) {
		if (follower == null || targetToken == null
				|| follower.getArchetype() != CrossedArchetype.NAMED_CREW
				|| !(follower.getWorld() instanceof ServerWorld world)
				|| !(follower.getTarget() instanceof PlayerEntity player)
				|| !follower.isValidLiveTarget(player)
				|| !targetToken.equals(player.getUuid())) { return Set.of(); }
		ServerState server = SERVER_STATES.get(world.getServer());
		DimensionState state = server == null ? null : server.findDimension(world.getRegistryKey());
		return state == null ? Set.of() : state.recentBlockedPillars(targetToken, now);
	}

	/**
	 * A physically grounded Named must not step UP onto an isolated support
	 * occupied by another Named's actively executing exact PILLAR_UP column.
	 * The first paid perch becomes the next tier's action/base cell; both
	 * claimed cells are indexed. Completed/planned-only routes have no authority.
	 *
	 * This is only a veto of unsolicited ordinary ground entry: it never orders
	 * a follower to MOVE, touches an existing occupant, or changes exact claims.
	 * A real supported same-height/downward cardinal exit leaves the normal
	 * one-block step-up allowance intact.
	 */
	public static synchronized boolean isAnotherLiveNamedIsolatedPillarEntry(
			Crossed follower, BlockPos upperStand,
			java.util.function.Predicate<BlockPos> safeStand,
			java.util.function.Predicate<BlockPos> physicallyVacantStand) {
		if (follower == null || upperStand == null || safeStand == null
				|| physicallyVacantStand == null
				|| follower.getArchetype() != CrossedArchetype.NAMED_CREW
				|| !(follower.getWorld() instanceof ServerWorld world)
				|| !(follower.getTarget() instanceof PlayerEntity player)
				|| !follower.isValidLiveTarget(player)) {
			return false;
		}
		ServerState server = SERVER_STATES.get(world.getServer());
		DimensionState state = server == null ? null : server.findDimension(world.getRegistryKey());
		if (state == null) { return false; }
		boolean exactLive = false;
		for (UUID ownerId : state.claimsByStandCell.ownersAt(upperStand)) {
			TerrainClaim claim = state.claim(ownerId);
			if (isOtherActivePillarColumnClaim(claim, follower.getUuid(),
					player.getUuid(), upperStand, world.getTime())
					&& liveNamedPillarClaim(follower, world, claim)) {
				exactLive = true;
				break;
			}
		}
		if (!exactLive) {
			for (UUID ownerId : state.claimsByActionCell.ownersAt(upperStand)) {
				TerrainClaim claim = state.claim(ownerId);
				if (isOtherActivePillarColumnClaim(claim, follower.getUuid(),
						player.getUuid(), upperStand, world.getTime())
						&& liveNamedPillarClaim(follower, world, claim)) {
					exactLive = true;
					break;
				}
			}
		}
		if (!exactLive) { return false; }
		// A geometrically supported down-step occupied by another real body
		// is not an immediately usable cardinal exit. This is only evaluated
		// for an exact active foreign pillar claim (up to eight neighbors).
		return !hasVacantSupportedCardinalPillarExit(upperStand, safeStand, physicallyVacantStand);
	}

	private static boolean liveNamedPillarClaim(
			Crossed follower, ServerWorld world, TerrainClaim claim) {
		return world.getEntity(claim.owner()) instanceof Crossed owner
				&& owner.getArchetype() == CrossedArchetype.NAMED_CREW
				&& livePillarClearance(follower, world, claim);
	}

	static boolean hasSupportedCardinalPillarExit(BlockPos stand,
			java.util.function.Predicate<BlockPos> safeStand) {
		return hasVacantSupportedCardinalPillarExit(stand, safeStand, ignored -> true);
	}

	/** A real safe exit needs geometry AND an unoccupied landing; a crowded
	 * lower floor is not an available escape from a claimed paid pillar perch. */
	static boolean hasVacantSupportedCardinalPillarExit(BlockPos stand,
			java.util.function.Predicate<BlockPos> safeStand,
			java.util.function.Predicate<BlockPos> physicallyVacantStand) {
		if (stand == null || safeStand == null || physicallyVacantStand == null) { return false; }
		for (net.minecraft.util.math.Direction direction : net.minecraft.util.math.Direction.Type.HORIZONTAL) {
			BlockPos adjacent = stand.offset(direction);
			if (safeStand.test(adjacent) && physicallyVacantStand.test(adjacent)) { return true; }
			BlockPos lower = adjacent.down();
			if (safeStand.test(lower) && physicallyVacantStand.test(lower)) { return true; }
		}
		return false;
	}

	static boolean isOtherActivePillarColumnClaim(TerrainClaim claim,
			UUID follower, UUID target, BlockPos upperStand, long now) {
		return claim != null && follower != null && target != null && upperStand != null
				&& "PILLAR_UP".equals(claim.actionType()) && claim.expiresAt() > now
				&& !claim.owner().equals(follower) && target.equals(claim.objectiveToken())
				&& (upperStand.equals(claim.standCell()) || upperStand.equals(claim.actionBlock()))
				&& claim.standCell().equals(claim.actionBlock().up());
	}

	public static synchronized void register() {
		if (registered) {
			return;
		}

		registered = true;
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (entity instanceof Crossed crossed) {
				release(crossed);
				releaseActiveRoute(crossed);
			}
		});
		ServerEntityEvents.ENTITY_UNLOAD.register((entity, world) -> {
			if (entity instanceof Crossed crossed) {
				release(crossed);
				releaseActiveRoute(crossed);
			}
		});
	}

	/**
	 * Attempts to reserve an action. Passing the planner action enum directly is
	 * supported without coupling this utility to the package-private planner.
	 */
	public static boolean tryClaim(
			Crossed mob,
			BlockPos actionBlock,
			BlockPos standCell,
			BlockPos objective,
			Enum<?> actionType) {
		return tryClaim(mob, actionBlock, standCell, objective, null, actionType);
	}

	/**
	 * Objective-aware overload. A stable token (for example a live target UUID)
	 * keeps different groups serialized even when that moving objective travels
	 * beyond the positional fallback radius during a committed action.
	 */
	public static boolean tryClaim(
			Crossed mob,
			BlockPos actionBlock,
			BlockPos standCell,
			BlockPos objective,
			UUID objectiveToken,
			Enum<?> actionType) {
		return actionType != null
				&& tryClaim(mob, actionBlock, standCell, objective, objectiveToken, actionType.name());
	}

	public static boolean tryClaim(
			Crossed mob,
			BlockPos actionBlock,
			BlockPos standCell,
			BlockPos objective,
			String actionType) {
		return tryClaim(mob, actionBlock, standCell, objective, null, actionType);
	}

	public static synchronized boolean tryClaim(
			Crossed mob,
			BlockPos actionBlock,
			BlockPos standCell,
			BlockPos objective,
			UUID objectiveToken,
			String actionType) {
		if (mob == null
				|| actionBlock == null
				|| standCell == null
				|| objective == null
				|| actionType == null
				|| actionType.isBlank()
				|| !(mob.getWorld() instanceof ServerWorld world)) {
			return false;
		}

		if (!isReservationCellValid(world, actionBlock) || !isReservationCellValid(world, standCell)) {
			release(mob);
			releaseActiveRoute(mob);
			return false;
		}

		cleanup(world);
		UUID owner = mob.getUuid();
		RegistryKey<World> dimension = world.getRegistryKey();
		String normalizedAction = normalizeActionType(actionType);
		GroupIdentity group = groupIdentity(mob);
		ServerState serverState = serverState(world);
		DimensionState dimensionState = serverState.dimension(dimension);
		RouteLease ownerRoute = dimensionState.route(owner);

		for (TerrainClaim claim : dimensionState.claimsTouching(actionBlock, standCell)) {
			if (claim.owner().equals(owner)) {
				continue;
			}
			if (claimsConflict(claim, actionBlock, standCell)
					&& shouldActiveRoutePreemptMoveClaim(
							ownerRoute,
							owner,
							objective,
							objectiveToken,
							claim)) {
				// The follower has already yielded to this unfinished route. Leaving its
				// old walking-cell claim behind can pin the elected builder indefinitely,
				// even though no follower is still allowed to execute that move.
				dimensionState.removeClaim(claim.owner());
				continue;
			}

			if (isExactCooperativeBreak(claim, actionBlock, normalizedAction)
					&& canCooperateOnBreak(mob, claim, standCell, actionBlock, group)) {
				// Several members may work the exact same block, but they still need
				// distinct approach cells. Without this check every helper reserves the
				// same square and physically shoves the active breacher away.
				if (claim.standCell().equals(standCell)
						|| claim.standCell().equals(actionBlock)
						|| standCell.equals(claim.actionBlock())) {
					return false;
				}

				continue;
			}

			if (claimsConflict(claim, actionBlock, standCell)) {
				return false;
			}
		}

		// Ordinary MOVE reservations prevent physical crowding, but must never
		// elect a route owner for an entire crew/party/raid. Otherwise the first
		// follower to take a harmless walking step can starve the actual builder or
		// breacher at an unrelated obstacle. Acquire a group route only after all
		// cell conflicts have been ruled out, so failed claims cannot leave a ghost
		// lease behind either.
		if (isRouteModification(normalizedAction)
				&& !acquireRouteLease(
						mob,
						dimensionState,
						dimension,
						group,
						actionBlock,
						standCell,
						objective,
						objectiveToken,
						normalizedAction,
						world.getTime())) {
			return false;
		}

		// An entity can only own one live terrain action. Remove a stale claim in
		// another dimension only after the new reservation is known to be valid.
		serverState.removeClaims(owner);
		dimensionState.putClaim(new TerrainClaim(
				dimension,
				actionBlock.toImmutable(),
				standCell.toImmutable(),
				objective.toImmutable(),
				objectiveToken,
				normalizedAction,
				group,
				owner,
				world.getTime() + CLAIM_TTL_TICKS,
				dimensionState.nextClaimSequence()));
		// The claim is now committed, so leases from the owner's former dimension
		// or former crew/hunt/raid identity can no longer represent active work.
		// Delaying this until after validation means a failed replan leaves the old
		// in-progress lease intact.
		serverState.reconcileRoutes(owner, dimension, group);
		return true;
	}

	/**
	 * Elects the executor of a verified plan before its non-mutating approach
	 * prefix begins. This reserves only route ownership, not the future action
	 * cells as an active claim; the executor must still acquire and revalidate the
	 * exact action claim at the frontier. MOVE-only plans are deliberately refused.
	 */
	public static synchronized boolean tryReservePlannedRoute(
			Crossed mob,
			BlockPos actionBlock,
			BlockPos standCell,
			BlockPos objective,
			UUID objectiveToken,
			Enum<?> actionType) {
		if (mob == null
				|| actionBlock == null
				|| standCell == null
				|| objective == null
				|| actionType == null
				|| !(mob.getWorld() instanceof ServerWorld world)) {
			return false;
		}

		String normalizedAction = normalizeActionType(actionType.name());
		if (!isRouteModification(normalizedAction)
				|| !isReservationCellValid(world, actionBlock)
				|| !isReservationCellValid(world, standCell)) {
			return false;
		}

		cleanup(world);
		RegistryKey<World> dimension = world.getRegistryKey();
		GroupIdentity group = groupIdentity(mob);
		ServerState serverState = serverState(world);
		DimensionState dimensionState = serverState.dimension(dimension);
		if (!acquireRouteLease(
				mob,
				dimensionState,
				dimension,
				group,
				actionBlock,
				standCell,
				objective,
				objectiveToken,
				normalizedAction,
				world.getTime())) {
			return false;
		}

		serverState.reconcileRoutes(mob.getUuid(), dimension, group);
		return true;
	}

	/**
	 * Returns whether this group member should wait for another member that owns
	 * the currently useful terrain route to the same objective. Modification
	 * claims already serialize individual blocks, but that alone is too late for a
	 * long bridge: followers can pack onto its unfinished frontier and physically
	 * pin the executor before the next planning stage. A completed stage remains a
	 * handoff lease for its bounded TTL so the same owner can extend the route; once
	 * the route expires, is released, or belongs to this mob, traversal resumes.
	 */
	public static synchronized boolean shouldYieldToSharedRoute(
			Crossed mob,
			BlockPos objective,
			UUID objectiveToken) {
		return shouldYieldToSharedRoute(mob, objective, objectiveToken, null);
	}

	/** A certified natural partial may bypass a remote construction lease. */
	public static synchronized boolean shouldYieldToSharedRoute(
			Crossed mob,
			BlockPos objective,
			UUID objectiveToken,
			List<BlockPos> remainingNaturalPath) {
		if (mob == null
				|| objective == null
				|| !(mob.getWorld() instanceof ServerWorld world)) {
			return false;
		}

		cleanup(world);
		ServerState serverState = SERVER_STATES.get(world.getServer());
		DimensionState dimensionState = serverState == null
				? null
				: serverState.findDimension(world.getRegistryKey());
		return dimensionState != null && shouldYieldToSharedRoute(
				dimensionState,
				mob.getUuid(),
				mob.getBlockPos(),
				objective,
				objectiveToken,
				remainingNaturalPath);
	}

	/** Bounded server-side route state for diagnostics and regression failures. */
	public static synchronized String getSharedRouteDebugSummary(
			Crossed mob,
			BlockPos objective,
			UUID objectiveToken) {
		if (mob == null
				|| objective == null
				|| !(mob.getWorld() instanceof ServerWorld world)) {
			return "route unavailable";
		}

		cleanup(world);
		ServerState serverState = SERVER_STATES.get(world.getServer());
		DimensionState state = serverState == null
				? null
				: serverState.findDimension(world.getRegistryKey());
		if (state == null) {
			return "route none";
		}

		StringBuilder result = new StringBuilder("route[");
		int included = 0;
		for (RouteLease route : state.routesNearAny(
				mob.getUuid(),
				mob.getBlockPos(),
				objective,
				MAX_ROUTE_CORRIDOR_RADIUS)) {
			if (!routesShareObjective(route, objective, objectiveToken)) {
				continue;
			}
			if (included++ > 0) {
				result.append(" | ");
			}
			result.append(route.owner().equals(mob.getUuid()) ? "self" : "other")
					.append(':').append(route.actionType())
					.append('@').append(route.actionBlock().toShortString())
					.append(" ttl=").append(Math.max(0L, route.expiresAt() - world.getTime()))
					.append(" cells=").append(route.committedCells().size());
			if (included >= 3) {
				break;
			}
		}
		return result.append(']').toString();
	}

	/** Package-visible core for deterministic ownership and handoff tests. */
	static boolean shouldYieldToSharedRoute(
			DimensionState dimensionState,
			UUID owner,
			BlockPos actorPos,
			BlockPos objective,
			UUID objectiveToken) {
		return shouldYieldToSharedRoute(
				dimensionState, owner, actorPos, objective, objectiveToken, null);
	}

	static boolean shouldYieldToSharedRoute(
			DimensionState dimensionState,
			UUID owner,
			BlockPos actorPos,
			BlockPos objective,
			UUID objectiveToken,
			List<BlockPos> remainingNaturalPath) {
		Objects.requireNonNull(dimensionState, "dimensionState");
		Objects.requireNonNull(owner, "owner");
		Objects.requireNonNull(actorPos, "actorPos");
		Objects.requireNonNull(objective, "objective");

		// Missing path evidence retains the conservative original ownership check.
		if (remainingNaturalPath != null && remainingNaturalPath.isEmpty()) {
			return true;
		}
		for (RouteLease route : dimensionState.routesNearAny(
				owner, actorPos, objective, MAX_ROUTE_CORRIDOR_RADIUS)) {
			if (route.owner().equals(owner)
					|| !routesShareObjective(route, objective, objectiveToken)) {
				continue;
			}
			// A completed paid support is traversable terrain, not an ongoing
			// construction traffic monopoly. This opt-out requires the caller's
			// separately certified, non-empty safe natural route; null or empty
			// evidence and every LIVE modification lease retain strict exclusion.
			TerrainClaim ownerClaim = dimensionState.claim(route.owner());
			if (route.actionType().equals(COMPLETED_ACTION)
					&& remainingNaturalPath != null && !remainingNaturalPath.isEmpty()
					&& (ownerClaim == null || !isRouteModification(ownerClaim.actionType()))) {
				continue;
			}
			if (remainingNaturalPath == null
					? routesShareCorridor(route, actorPos, actorPos, route.corridorRadius())
					: remainingPathSharesRouteCorridor(route, remainingNaturalPath)
						|| activeApproachLaneConflict(route, actorPos, remainingNaturalPath)) {
				return true;
			}
		}
		return false;
	}

	private static boolean remainingPathSharesRouteCorridor(
			RouteLease route,
			List<BlockPos> remainingNaturalPath) {
		// Check actual path nodes against the protected construction footprint.
		// Broad coordination radii protect builders claiming terrain, not
		// independently certified natural walking around the other side.
		for (BlockPos node : remainingNaturalPath) {
			if (node == null) { return true; }
			for (BlockPos reserved : route.corridorCells()) {
				if (Math.abs(node.getX() - reserved.getX()) <= 1
						&& Math.abs(node.getY() - reserved.getY()) <= 2
						&& Math.abs(node.getZ() - reserved.getZ()) <= 1) {
					return true;
				}
			}
		}
		return false;
	}

	/**
	 * A planned builder may still be walking toward its reserved action. Even
	 * before its first mutation, followers must avoid a narrow shared approach
	 * lane directly behind that site. A side detour stays independent.
	 */
	private static boolean activeApproachLaneConflict(
			RouteLease route, BlockPos actorPos, List<BlockPos> remainingNaturalPath) {
		if (route.actionType().equals(COMPLETED_ACTION)
				|| remainingNaturalPath.isEmpty()) {
			return false;
		}
		BlockPos action = route.actionBlock();
		BlockPos first = remainingNaturalPath.get(0);
		if (first == null) { return true; }
		for (BlockPos node : remainingNaturalPath) {
			if (node == null) { return true; }
			int dx = Math.abs(node.getX() - action.getX());
			int dz = Math.abs(node.getZ() - action.getZ());
			int dy = Math.abs(node.getY() - action.getY());
			// Only serialize a same-axis approach that advances toward the
			// frontier. A safe detour heading away down the flank stays valid.
			if (dy <= 2 && dx <= 1 && dz >= 3 && dz <= 7
					&& Math.abs(first.getX() - action.getX()) <= 1
					&& Math.abs(first.getZ() - action.getZ()) > dz) {
				return true;
			}
			if (dy <= 2 && dz <= 1 && dx >= 3 && dx <= 7
					&& Math.abs(first.getZ() - action.getZ()) <= 1
					&& Math.abs(first.getX() - action.getX()) > dx) {
				return true;
			}
		}
		return false;
	}

	/** Refreshes this entity's active claim while its reserved cells stay loaded. */
	public static boolean refresh(Crossed mob) {
		return refresh(mob, null, null);
	}

	/**
	 * Refreshes the claim and its route metadata with the objective's current
	 * position/token. A null position preserves the objective recorded at claim
	 * time, which keeps the original overload backward-compatible.
	 */
	public static synchronized boolean refresh(
			Crossed mob,
			BlockPos currentObjective,
			UUID objectiveToken) {
		if (mob == null || !(mob.getWorld() instanceof ServerWorld world)) {
			return false;
		}

		cleanup(world);
		UUID owner = mob.getUuid();
		RegistryKey<World> dimension = world.getRegistryKey();
		long now = world.getTime();
		long expiresAt = now + CLAIM_TTL_TICKS;
		GroupIdentity currentGroup = groupIdentity(mob);
		ServerState serverState = SERVER_STATES.get(world.getServer());
		DimensionState dimensionState = serverState == null ? null : serverState.findDimension(dimension);
		TerrainClaim claim = dimensionState == null ? null : dimensionState.claim(owner);

		if (claim == null) {
			if (serverState != null) {
				// The owner may have crossed dimensions or been recreated during a
				// teleport. A current-dimension miss must not leave its former cells
				// reserved until TTL cleanup.
				serverState.removeClaims(owner);
				serverState.removeActiveRoutes(owner);
			}
			return false;
		}

		if (!claim.group().equals(currentGroup)
				|| !isReservationCellValid(world, claim.actionBlock())
				|| !isReservationCellValid(world, claim.standCell())) {
			dimensionState.removeClaim(owner);
			serverState.removeActiveRoutes(owner);
			return false;
		}

		TerrainClaim refreshedClaim = claim.withRefresh(currentObjective, objectiveToken, expiresAt);
		if (!refreshRouteLease(
				dimensionState,
				refreshedClaim,
				currentGroup,
				now + ROUTE_TTL_TICKS)) {
				dimensionState.removeClaim(owner);
				serverState.removeActiveRoutes(owner);
			return false;
		}
		dimensionState.replaceClaim(refreshedClaim);
		return true;
	}

	/**
	 * Renews an in-progress route after its last exact action claim was released.
	 * This is used while the same executor is waiting on its renewable build budget
	 * or traversing between staged mutations in one verified plan. Completed
	 * corridors keep their fixed TTL and are never renewed here.
	 */
	public static synchronized boolean refreshActiveCommittedRoute(
			Crossed mob,
			BlockPos currentObjective,
			UUID objectiveToken) {
		if (mob == null
				|| currentObjective == null
				|| !(mob.getWorld() instanceof ServerWorld world)) {
			return false;
		}

		return refreshActiveRoute(mob, currentObjective, objectiveToken, true);
	}

	/** Renews a verified future-mutation route while its executor approaches. */
	public static synchronized boolean refreshActivePlannedRoute(
			Crossed mob,
			BlockPos currentObjective,
			UUID objectiveToken) {
		return refreshActiveRoute(mob, currentObjective, objectiveToken, false);
	}

	private static boolean refreshActiveRoute(
			Crossed mob,
			BlockPos currentObjective,
			UUID objectiveToken,
			boolean requireCommittedCells) {
		if (mob == null
				|| currentObjective == null
				|| !(mob.getWorld() instanceof ServerWorld world)) {
			return false;
		}

		cleanup(world);
		ServerState serverState = SERVER_STATES.get(world.getServer());
		DimensionState dimensionState = serverState == null
				? null
				: serverState.findDimension(world.getRegistryKey());
		RouteLease route = dimensionState == null ? null : dimensionState.route(mob.getUuid());
		if (route == null
				|| route.actionType().equals(COMPLETED_ACTION)
				|| requireCommittedCells && route.committedCells().isEmpty()
				|| !route.group().equals(groupIdentity(mob))) {
			return false;
		}
		if (!isReservationCellValid(world, route.actionBlock())
				|| !isReservationCellValid(world, route.standCell())) {
			dimensionState.removeRoute(mob.getUuid());
			return false;
		}
		for (BlockPos cell : route.committedCells()) {
			if (!isReservationCellValid(world, cell)) {
				dimensionState.removeRoute(mob.getUuid());
				return false;
			}
		}

		return refreshRouteLease(
				dimensionState,
				mob.getUuid(),
				groupIdentity(mob),
				currentObjective,
				objectiveToken,
				true,
				world.getTime() + ROUTE_TTL_TICKS);
	}

	/**
	 * Refreshes an irreversible terrain action against the exact lease that was
	 * captured before commitment. Unlike {@link #refresh}, this deliberately
	 * preserves the claim's original group and route sequence when a crew, hunt,
	 * or raid identity changes while sand is settling or an actor is already in a
	 * fall. The exact action cells and type must still match, and unloaded cells
	 * are never renewed.
	 */
	public static boolean refreshCommitted(
			Crossed mob,
			BlockPos actionBlock,
			BlockPos standCell,
			Enum<?> actionType) {
		return actionType != null
				&& refreshCommitted(mob, actionBlock, standCell, actionType.name());
	}

	public static synchronized boolean refreshCommitted(
			Crossed mob,
			BlockPos actionBlock,
			BlockPos standCell,
			String actionType) {
		if (mob == null
				|| actionBlock == null
				|| standCell == null
				|| actionType == null
				|| actionType.isBlank()
				|| !(mob.getWorld() instanceof ServerWorld world)) {
			return false;
		}

		cleanup(world);
		if (!isReservationCellValid(world, actionBlock)
				|| !isReservationCellValid(world, standCell)) {
			return false;
		}

		ServerState serverState = SERVER_STATES.get(world.getServer());
		DimensionState dimensionState = serverState == null
				? null
				: serverState.findDimension(world.getRegistryKey());
		if (dimensionState == null) {
			return false;
		}

		long now = world.getTime();
		return refreshExactCommittedLease(
				dimensionState,
				mob.getUuid(),
				actionBlock,
				standCell,
				normalizeActionType(actionType),
				now + CLAIM_TTL_TICKS,
				now + ROUTE_TTL_TICKS);
	}

	/**
	 * Constant-time ownership proof used between scheduled committed refreshes.
	 * This intentionally does not run cleanup, query chunks, allocate replacement
	 * leases, or compare the mob's current group/objective identity. It only accepts
	 * the still-live exact claim captured before the irreversible action; mutation
	 * actions additionally require their matching captured route to remain live.
	 */
	public static boolean ownsCommitted(
			Crossed mob,
			BlockPos actionBlock,
			BlockPos standCell,
			Enum<?> actionType) {
		return actionType != null
				&& ownsCommitted(mob, actionBlock, standCell, actionType.name());
	}

	public static synchronized boolean ownsCommitted(
			Crossed mob,
			BlockPos actionBlock,
			BlockPos standCell,
			String actionType) {
		if (mob == null
				|| actionBlock == null
				|| standCell == null
				|| actionType == null
				|| actionType.isBlank()
				|| !(mob.getWorld() instanceof ServerWorld world)) {
			return false;
		}

		ServerState serverState = SERVER_STATES.get(world.getServer());
		DimensionState dimensionState = serverState == null
				? null
				: serverState.findDimension(world.getRegistryKey());
		return ownsExactCommittedLease(
				dimensionState,
				mob.getUuid(),
				actionBlock,
				standCell,
				normalizeActionType(actionType),
				world.getTime());
	}

	/** Package-visible constant-time core for exact-lease expiry tests. */
	static boolean ownsExactCommittedLease(
			DimensionState dimensionState,
			UUID owner,
			BlockPos actionBlock,
			BlockPos standCell,
			String normalizedActionType,
			long now) {
		if (dimensionState == null
				|| owner == null
				|| actionBlock == null
				|| standCell == null
				|| normalizedActionType == null) {
			return false;
		}

		TerrainClaim claim = dimensionState.claim(owner);
		if (claim == null
				|| claim.expiresAt() <= now
				|| !claim.actionBlock().equals(actionBlock)
				|| !claim.standCell().equals(standCell)
				|| !claim.actionType().equals(normalizedActionType)) {
			return false;
		}

		if (!isRouteModification(normalizedActionType)) {
			return true;
		}

		RouteLease route = dimensionState.route(owner);
		return route != null
				&& route.expiresAt() > now
				&& route.group().equals(claim.group())
				&& route.actionBlock().equals(actionBlock)
				&& route.standCell().equals(standCell)
				&& route.actionType().equals(normalizedActionType);
	}

	/** Package-visible core for identity-drift and exact-lease tests. */
	static boolean refreshExactCommittedLease(
			DimensionState dimensionState,
			UUID owner,
			BlockPos actionBlock,
			BlockPos standCell,
			String normalizedActionType,
			long claimExpiresAt,
			long routeExpiresAt) {
		if (dimensionState == null
				|| owner == null
				|| actionBlock == null
				|| standCell == null
				|| normalizedActionType == null) {
			return false;
		}

		TerrainClaim claim = dimensionState.claim(owner);
		if (claim == null
				|| !claim.actionBlock().equals(actionBlock)
				|| !claim.standCell().equals(standCell)
				|| !claim.actionType().equals(normalizedActionType)) {
			return false;
		}

		TerrainClaim refreshedClaim = claim.withRefresh(null, null, claimExpiresAt);
		if (!refreshRouteLease(
				dimensionState,
				refreshedClaim,
				claim.group(),
				routeExpiresAt)) {
			return false;
		}

		dimensionState.replaceClaim(refreshedClaim);
		return true;
	}

	public static synchronized void release(Crossed mob) {
		if (mob == null) {
			return;
		}

		UUID owner = mob.getUuid();
		if (mob.getWorld() instanceof ServerWorld world) {
			ServerState serverState = SERVER_STATES.get(world.getServer());
			if (serverState != null) {
				serverState.removeClaims(owner);
			}
			return;
		}

		// Defensive compatibility for an unusual release after the entity has lost
		// its server-world reference. Normal gameplay takes the constant-time path.
		for (ServerState serverState : SERVER_STATES.values()) {
			serverState.removeClaims(owner);
		}
	}

	/** A real change from player A to player B invalidates A's old exact
	 * coordination metadata, including previously paid fixed-expiry handoffs.
	 * The placed world blocks are never undone. Same-player drift is unaffected. */
	public static synchronized void releasePriorTargetRoutes(Crossed mob, UUID previousPlayer) {
		if (mob == null || previousPlayer == null || !(mob.getWorld() instanceof ServerWorld world)) {
			return;
		}
		ServerState state = SERVER_STATES.get(world.getServer());
		if (state == null) { return; }
		for (DimensionState dimension : state.dimensions.values()) {
			dimension.removeOwnerRoutesForTarget(mob.getUuid(), previousPlayer);
		}
	}

	/** Releases in-progress work without shortening a completed corridor lease. */
	public static synchronized void releaseActiveRoute(Crossed mob) {
		if (mob == null) {
			return;
		}

		UUID owner = mob.getUuid();
		if (mob.getWorld() instanceof ServerWorld world) {
			ServerState serverState = SERVER_STATES.get(world.getServer());
			if (serverState != null) {
				// The entity may already be in a new dimension when its old plan is
				// cancelled. Scan this server's few dimension maps, preserving only
				// completed fixed-TTL corridors.
				serverState.removeActiveRoutes(owner);
			}
			return;
		}

		for (ServerState serverState : SERVER_STATES.values()) {
			serverState.removeActiveRoutes(owner);
		}
	}

	/** Adds a successfully changed cell to the currently owned active route. */
	public static synchronized void recordCommittedCell(Crossed mob, BlockPos cell) {
		if (mob == null || cell == null || !(mob.getWorld() instanceof ServerWorld world)) {
			return;
		}

		cleanup(world);
		ServerState serverState = SERVER_STATES.get(world.getServer());
		DimensionState dimensionState = serverState == null
				? null
				: serverState.findDimension(world.getRegistryKey());
		RouteLease route = dimensionState == null ? null : dimensionState.route(mob.getUuid());
		TerrainClaim claim = dimensionState == null ? null : dimensionState.claim(mob.getUuid());
		if (route == null
				|| claim == null
				|| route.actionType().equals(COMPLETED_ACTION)
				|| !isRouteModification(claim.actionType())
				|| !claim.actionBlock().equals(cell)) {
			return;
		}

		dimensionState.putRoute(route.withCommittedCell(cell));
	}

	/** Cached ownership proof used before a world mutation is committed. */
	public static synchronized boolean ownsClaim(
			Crossed mob,
			BlockPos actionBlock,
			BlockPos standCell) {
		return ownsClaim(mob, actionBlock, standCell, null, null);
	}

	/**
	 * Objective-aware ownership proof. Besides checking the exact claim, it
	 * deterministically resolves routes whose moving objectives converged since
	 * their last scheduled refresh, before either executor can commit a mutation.
	 */
	public static synchronized boolean ownsClaim(
			Crossed mob,
			BlockPos actionBlock,
			BlockPos standCell,
			BlockPos currentObjective,
			UUID objectiveToken) {
		if (mob == null
				|| actionBlock == null
				|| standCell == null
				|| !(mob.getWorld() instanceof ServerWorld world)) {
			return false;
		}

		cleanup(world);
		ServerState serverState = SERVER_STATES.get(world.getServer());
		DimensionState dimensionState = serverState == null
				? null
				: serverState.findDimension(world.getRegistryKey());
		UUID owner = mob.getUuid();
		TerrainClaim claim = dimensionState == null ? null : dimensionState.claim(owner);
		if (claim == null
				|| !claim.actionBlock().equals(actionBlock)
				|| !claim.standCell().equals(standCell)) {
			return false;
		}

		if (!isRouteModification(claim.actionType())) {
			return true;
		}

		RouteLease ownedRoute = dimensionState.route(owner);
		if (ownedRoute == null || !ownedRoute.group().equals(groupIdentity(mob))) {
			dimensionState.removeClaim(owner);
			dimensionState.removeRoute(owner);
			return false;
		}

		BlockPos liveObjective = currentObjective == null ? claim.objective() : currentObjective;
		UUID liveToken = currentObjective == null ? claim.objectiveToken() : objectiveToken;
		OwnershipProof cachedProof = dimensionState.ownershipProof(owner);
		if (cachedProof != null && cachedProof.matches(
				dimensionState.routeGeneration(),
				claim.sequence(),
				claim.actionBlock(),
				claim.standCell(),
				liveObjective,
				liveToken)) {
			return true;
		}

		for (RouteLease route : dimensionState.routesNearAny(
				owner,
				claim.actionBlock(),
				claim.standCell(),
				MAX_ROUTE_CORRIDOR_RADIUS)) {
			if (route.owner().equals(owner)
					|| !routesShareCorridor(
							route,
							claim.actionBlock(),
							claim.standCell(),
							ownedRoute.corridorRadius())
					|| !route.group().equals(ownedRoute.group())
							&& !routesShareObjective(route, liveObjective, liveToken)) {
				continue;
			}

			TerrainClaim otherClaim = dimensionState.claim(route.owner());
			if (isExactCooperativeBreak(claim, otherClaim)) {
				continue;
			}

			if (route.sequence() <= ownedRoute.sequence()) {
				dimensionState.removeClaim(owner);
				dimensionState.removeRoute(owner);
				return false;
			}
			dimensionState.removeClaim(route.owner());
			dimensionState.removeRoute(route.owner());
		}
		dimensionState.rememberOwnershipProof(owner, new OwnershipProof(
				dimensionState.routeGeneration(),
				claim.sequence(),
				claim.actionBlock(),
				claim.standCell(),
				liveObjective.toImmutable(),
				liveToken));
		return true;
	}

	/**
	 * Replaces an owner's in-progress action lease with the bounded set of cells
	 * that the just-completed plan actually changed. Keeping the complete modified
	 * corridor for one short lease prevents delayed followers from starting a
	 * parallel bridge or breach near the beginning of a long route. No block or
	 * chunk lookup is performed here; the cells were validated at commit time and
	 * the lease is only coordination metadata.
	 */
	public static synchronized boolean retainCompletedRoute(
			Crossed mob,
			Collection<BlockPos> committedCells,
			BlockPos objective,
			UUID objectiveToken) {
		if (mob == null
				|| committedCells == null
				|| committedCells.isEmpty()
				|| objective == null
				|| !(mob.getWorld() instanceof ServerWorld world)) {
			return false;
		}

		List<BlockPos> originalCommittedCells = immutableBoundedCells(committedCells);
		if (originalCommittedCells.isEmpty()) {
			return false;
		}

		cleanup(world);
		UUID owner = mob.getUuid();
		RegistryKey<World> dimension = world.getRegistryKey();
		GroupIdentity group = groupIdentity(mob);
		ServerState serverState = serverState(world);
		DimensionState dimensionState = serverState.dimension(dimension);
		RouteLease ownerRoute = dimensionState.route(owner);
		long sequence = ownerRoute == null
				? dimensionState.nextRouteSequence()
				: ownerRoute.sequence();
		ArrayList<RouteLease> exactCooperativeRoutes = new ArrayList<>();
		for (RouteLease route : dimensionState.routesNearAny(
				owner,
				originalCommittedCells,
				MAX_ROUTE_CORRIDOR_RADIUS)) {
			TerrainClaim otherClaim = dimensionState.claim(route.owner());
			if (!route.owner().equals(owner)
					&& route.actionType().equals(BREAK_ACTION)
					&& originalCommittedCells.contains(route.actionBlock())
					&& otherClaim != null
					&& otherClaim.actionType().equals(BREAK_ACTION)
					&& otherClaim.actionBlock().equals(route.actionBlock())) {
				exactCooperativeRoutes.add(route);
				sequence = Math.min(sequence, route.sequence());
			}
		}
		List<BlockPos> corridorCells = mergeCompletedCells(
				originalCommittedCells,
				exactCooperativeRoutes);
		BlockPos first = corridorCells.get(0);
		BlockPos last = corridorCells.get(corridorCells.size() - 1);
		// A finished route owns only its actually modified cells and their immediate
		// shared construction area. Its former wide builder approach is now free
		// for independent fresh-probed routes to the same moving player.
		double completedRadius = MIN_ROUTE_CORRIDOR_RADIUS;

		// Routes can have been acquired while their objectives were still apart.
		// Resolve any conflict that converged during execution before publishing the
		// completed footprint. The older route wins deterministically. Revoked claims
		// are observed immediately by the executor's per-tick ownership check.
		for (RouteLease route : dimensionState.routesNearAny(
				owner,
				corridorCells,
				MAX_ROUTE_CORRIDOR_RADIUS)) {
			if (route.owner().equals(owner)
					|| !routesShareCorridor(route, corridorCells, completedRadius)
					|| !route.group().equals(group)
							&& !routesShareObjective(route, objective, objectiveToken)) {
				continue;
			}

			TerrainClaim otherClaim = dimensionState.claim(route.owner());
			if (route.actionType().equals(BREAK_ACTION)
					&& corridorCells.contains(route.actionBlock())
					&& otherClaim != null
					&& otherClaim.actionType().equals(BREAK_ACTION)
					&& otherClaim.actionBlock().equals(route.actionBlock())) {
				// A newer helper may physically finish a shared block first. The
				// successful completed footprint supersedes an older helper still
				// winding up on the now-air cell, otherwise neither would retain it.
				dimensionState.removeClaim(route.owner());
				dimensionState.removeRoute(route.owner());
				continue;
			}

			if (route.sequence() <= sequence) {
				return false;
			}
			dimensionState.removeClaim(route.owner());
			dimensionState.removeRoute(route.owner());
		}

		dimensionState.putRoute(new RouteLease(
				dimension,
				group,
				owner,
				objective.toImmutable(),
				objectiveToken,
				last,
				first,
				COMPLETED_ACTION,
				completedRadius,
				corridorCells,
				corridorCells,
				world.getTime() + ROUTE_TTL_TICKS,
				sequence));
		serverState.reconcileRoutes(owner, dimension, group);
		return true;
	}

	static List<BlockPos> mergeCompletedCells(
			Collection<BlockPos> ownerCommittedCells,
			Collection<RouteLease> exactCooperativeRoutes) {
		ArrayList<RouteLease> orderedRoutes = new ArrayList<>(exactCooperativeRoutes);
		orderedRoutes.sort(Comparator.comparingLong(RouteLease::sequence));
		LinkedHashSet<BlockPos> merged = new LinkedHashSet<>();
		// The successful finisher's complete route is authoritative. Helper
		// prefixes fill only spare capacity so a 128-action owner can never lose its
		// far endpoint or the block that actually completed the shared breach.
		merged.addAll(ownerCommittedCells);
		for (RouteLease route : orderedRoutes) {
			for (BlockPos cell : route.committedCells()) {
				if (merged.size() >= MAX_RETAINED_ROUTE_CELLS) {
					break;
				}
				merged.add(cell);
			}
		}
		return immutableBoundedCells(merged);
	}

	/**
	 * Counts only active BREAK reservations for this exact block and dimension.
	 * Nearby or different-height breach claims never accelerate this action.
	 */
	public static synchronized int countExactBreakers(Crossed mob, BlockPos actionBlock) {
		if (!PressureSettings.isGroupBreachAssistEnabled()
				|| mob == null
				|| actionBlock == null
				|| !(mob.getWorld() instanceof ServerWorld world)
				|| !isReservationCellValid(world, actionBlock)) {
			return 0;
		}

		cleanup(world);
		ServerState serverState = SERVER_STATES.get(world.getServer());
		DimensionState dimensionState = serverState == null
				? null
				: serverState.findDimension(world.getRegistryKey());
		if (dimensionState == null) {
			return 0;
		}

		double maximumDistanceSquared = square(mob.getEffectiveBreachCoordinationRange());
		int count = 0;
		for (TerrainClaim claim : dimensionState.actionClaimsAt(actionBlock)) {
			if (claim.actionType().equals(BREAK_ACTION)
					&& claim.standCell().getSquaredDistance(mob.getBlockPos()) <= maximumDistanceSquared) {
				count++;
			}
		}

		return count;
	}

	public static synchronized void clear() {
		SERVER_STATES.clear();
	}

	/** Clears only the stopped server while preserving any other in-process server. */
	public static synchronized void clear(MinecraftServer server) {
		if (server != null) {
			SERVER_STATES.remove(server);
		}
	}

	public static boolean shouldSuppressOrganizedTerrainPush(
			UUID firstRaid,
			UUID firstParty,
			UUID firstCrew,
			boolean firstTerrainActive,
			UUID secondRaid,
			UUID secondParty,
			UUID secondCrew,
			boolean secondTerrainActive) {
		if (!firstTerrainActive && !secondTerrainActive) {
			return false;
		}

		if (firstRaid != null || secondRaid != null) {
			return firstRaid != null && firstRaid.equals(secondRaid);
		}

		if (firstParty != null || secondParty != null) {
			return firstParty != null && firstParty.equals(secondParty);
		}

		return firstCrew != null && firstCrew.equals(secondCrew);
	}

	/**
	 * Protects the current world-action executor from entities in another party
	 * that are pursuing the exact same live objective. Party identity alone is too
	 * narrow once independent hunts converge on one bridge or breach: their normal
	 * collision pushes can displace the claimed builder from its placement center.
	 * The suppression exists only while one participant is actively modifying the
	 * world; completed-route traversal immediately returns to vanilla separation.
	 */
	public static boolean shouldSuppressSharedObjectiveTerrainPush(
			UUID firstObjectiveToken,
			boolean firstTerrainActive,
			UUID secondObjectiveToken,
			boolean secondTerrainActive) {
		return (firstTerrainActive || secondTerrainActive)
				&& firstObjectiveToken != null
				&& firstObjectiveToken.equals(secondObjectiveToken);
	}

	/** Geometry-free necessary condition before querying expensive neighboring terrain. */
	public static boolean couldSuppressCrowdPassagePush(
			UUID firstObjectiveToken,
			boolean firstYielding,
			UUID secondObjectiveToken,
			boolean secondYielding) {
		return (firstYielding || secondYielding)
				&& firstObjectiveToken != null
				&& firstObjectiveToken.equals(secondObjectiveToken);
	}

	/**
	 * Makes a deterministic narrow-passage yield safe beside an unsupported edge.
	 * Solid-walled corridors deliberately keep ordinary separation: suppressing it
	 * there lets paused followers overlap into an immovable stack. The exception is
	 * therefore limited to the same target, the same constriction, and a real unsafe
	 * terrain edge where lateral collision response could push an actor into a fall.
	 */
	public static boolean shouldSuppressCrowdPassagePush(
			UUID firstObjectiveToken,
			boolean firstConstricted,
			boolean firstYielding,
			boolean firstUnsafeEdge,
			UUID secondObjectiveToken,
			boolean secondConstricted,
			boolean secondYielding,
			boolean secondUnsafeEdge) {
		return couldSuppressCrowdPassagePush(firstObjectiveToken, firstYielding,
				secondObjectiveToken, secondYielding)
				&& firstConstricted && secondConstricted
				&& (firstUnsafeEdge || secondUnsafeEdge);
	}

	private static boolean acquireRouteLease(
			Crossed mob,
			DimensionState dimensionState,
			RegistryKey<World> dimension,
			GroupIdentity group,
			BlockPos actionBlock,
			BlockPos standCell,
			BlockPos objective,
			UUID objectiveToken,
			String actionType,
			long now) {
		int cooperationRange = mob.getEffectiveBreachCoordinationRange();
		float cooperationChance = mob.getEffectiveBreachCoordinationChance();
		boolean cooperationAllowed = cooperationChance > 0.0F
				&& deterministicCooperationRoll(mob, actionBlock) <= cooperationChance;
		return acquireRouteLease(
				dimensionState,
				dimension,
				group,
				mob.getUuid(),
				actionBlock,
				standCell,
				objective,
				objectiveToken,
				actionType,
				corridorRadius(mob),
				square(cooperationRange),
				cooperationAllowed,
				now);
	}

	/** Package-visible core so lease ordering and symmetry can be unit-tested. */
	static boolean acquireRouteLease(
			DimensionState dimensionState,
			RegistryKey<World> dimension,
			GroupIdentity group,
			UUID owner,
			BlockPos actionBlock,
			BlockPos standCell,
			BlockPos objective,
			UUID objectiveToken,
			String actionType,
			double corridorRadius,
			double cooperationRangeSquared,
			boolean cooperationAllowed,
			long now) {
		Objects.requireNonNull(dimensionState, "dimensionState");
		Objects.requireNonNull(dimension, "dimension");
		Objects.requireNonNull(group, "group");
		Objects.requireNonNull(owner, "owner");
		Objects.requireNonNull(actionBlock, "actionBlock");
		Objects.requireNonNull(standCell, "standCell");
		Objects.requireNonNull(objective, "objective");
		Objects.requireNonNull(actionType, "actionType");
		double boundedCorridorRadius = Math.max(
				MIN_ROUTE_CORRIDOR_RADIUS,
				Math.min(MAX_ROUTE_CORRIDOR_RADIUS, corridorRadius));
		// A mob can transition from crew -> hunt -> raid while a plan is active.
		// Keep exactly one owner lease in this dimension so a stale, broader or
		// narrower identity cannot be refreshed ahead of the current one.
		RouteLease ownerRoute = dimensionState.route(owner);
		if (ownerRoute != null && !ownerRoute.group().equals(group)) {
			dimensionState.removeRoute(owner);
			ownerRoute = null;
		}

		// Different crews and ungrouped Crossed can converge on the same wall or
		// bridge. Serialize nearby modification corridors for the same moving
		// objective so they use the first useful opening instead of carving parallel
		// holes. Same-group cooperation is handled below and remains able to assist
		// an exact BREAK claim.
		for (RouteLease route : dimensionState.routesNearAny(
				owner,
				actionBlock,
				standCell,
				MAX_ROUTE_CORRIDOR_RADIUS)) {
			if (route.owner().equals(owner) || route.group().equals(group)) {
				continue;
			}

			if (routesShareObjective(route, objective, objectiveToken)
					&& routesShareCorridor(route, actionBlock, standCell, boundedCorridorRadius)) {
				return false;
			}
		}

		// Do not update the owner's route until every other same-group lease has
		// been checked. Returning when the (older) owner entry appeared first made
		// the result sequence-order dependent and allowed overlapping corridors.
		for (RouteLease route : dimensionState.routesNear(
				group,
				owner,
				actionBlock,
				standCell,
				MAX_ROUTE_CORRIDOR_RADIUS)) {
			if (route.owner().equals(owner)) {
				ownerRoute = route;
				continue;
			}

			if (!routesShareCorridor(route, actionBlock, standCell, boundedCorridorRadius)) {
				// Buckets are deliberately a coarse prefilter. Preserve the exact
				// three-dimensional corridor rule before rejecting a route.
				continue;
			}

			boolean cooperativeBreak = cooperationAllowed
					&& actionType.equals(BREAK_ACTION)
					&& route.actionType().equals(BREAK_ACTION)
					&& route.actionBlock().equals(actionBlock)
					&& route.standCell().getSquaredDistance(standCell) <= cooperationRangeSquared;
			if (!cooperativeBreak) {
				return false;
			}
		}

		List<BlockPos> carriedCommittedCells = ownerRoute != null
				&& !ownerRoute.actionType().equals(COMPLETED_ACTION)
				&& routesShareObjective(ownerRoute, objective, objectiveToken)
				? ownerRoute.committedCells()
				: List.of();
		ArrayList<BlockPos> activeCorridor = new ArrayList<>(carriedCommittedCells.size() + 2);
		activeCorridor.addAll(carriedCommittedCells);
		activeCorridor.add(actionBlock);
		activeCorridor.add(standCell);
		long activeSequence = ownerRoute == null || ownerRoute.actionType().equals(COMPLETED_ACTION)
				? dimensionState.nextRouteSequence()
				: ownerRoute.sequence();
		dimensionState.putRoute(new RouteLease(
				dimension,
				group,
				owner,
				objective.toImmutable(),
				objectiveToken,
				actionBlock.toImmutable(),
				standCell.toImmutable(),
				actionType,
				boundedCorridorRadius,
				activeCorridor,
				carriedCommittedCells,
				now + ROUTE_TTL_TICKS,
				activeSequence));
		return true;
	}

	private static boolean refreshRouteLease(
			DimensionState dimensionState,
			TerrainClaim claim,
			GroupIdentity currentGroup,
			long expiresAt) {
		return refreshRouteLease(
				dimensionState,
				claim.owner(),
				currentGroup,
				claim.objective(),
				claim.objectiveToken(),
				isRouteModification(claim.actionType()),
				expiresAt);
	}

	/** Package-visible refresh core for focused lease convergence tests. */
	static boolean refreshRouteLease(
			DimensionState dimensionState,
			UUID owner,
			GroupIdentity currentGroup,
			BlockPos currentObjective,
			UUID objectiveToken,
			boolean routeRequired,
			long expiresAt) {
		RouteLease route = dimensionState.route(owner);
		if (route == null) {
			return !routeRequired;
		}

		// A later ordinary MOVE claim may coexist with a completed route, but it
		// must neither renew the fixed 100-tick lease nor rewrite the objective that
		// the completed corridor was established for.
		if (!routeRequired && route.actionType().equals(COMPLETED_ACTION)) {
			return true;
		}

		if (!route.group().equals(currentGroup)) {
			dimensionState.removeRoute(owner);
			return false;
		}

		// Objective positions can converge after two unrelated routes were validly
		// acquired. Re-run the indexed global conflict rule before renewing so both
		// leases cannot silently remain active in the same modification corridor.
		// Releasing only the refresher avoids revoking another mob's claim between
		// its scheduled claim-refresh checks.
		if (hasDifferentGroupRefreshConflict(
				dimensionState,
				route,
				currentObjective,
				objectiveToken)) {
			dimensionState.removeRoute(owner);
			return false;
		}

		dimensionState.putRoute(route.withObjectiveAndExpiration(
				currentObjective,
				objectiveToken,
				expiresAt));
		return true;
	}

	private static boolean hasDifferentGroupRefreshConflict(
			DimensionState dimensionState,
			RouteLease currentRoute,
			BlockPos currentObjective,
			UUID objectiveToken) {
		for (RouteLease route : dimensionState.routesNearAny(
				currentRoute.owner(),
				currentRoute.actionBlock(),
				currentRoute.standCell(),
				MAX_ROUTE_CORRIDOR_RADIUS)) {
			if (route.owner().equals(currentRoute.owner())
					|| route.group().equals(currentRoute.group())) {
				continue;
			}

			if (routesShareObjective(route, currentObjective, objectiveToken)
					&& routesShareCorridor(
							route,
							currentRoute.actionBlock(),
							currentRoute.standCell(),
							currentRoute.corridorRadius())) {
				return true;
			}
		}

		return false;
	}

	static boolean routesShareObjective(RouteLease route, BlockPos objective, UUID objectiveToken) {
		UUID routeToken = route.objectiveToken();
		if (routeToken != null || objectiveToken != null) {
			return objectiveToken != null && objectiveToken.equals(routeToken);
		}
		return route.objective().getSquaredDistance(objective) <= SHARED_OBJECTIVE_RADIUS_SQUARED;
	}

	static boolean shouldActiveRoutePreemptMoveClaim(
			RouteLease ownerRoute,
			UUID owner,
			BlockPos objective,
			UUID objectiveToken,
			TerrainClaim claim) {
		if (ownerRoute == null
				|| owner == null
				|| objective == null
				|| claim == null
				|| !owner.equals(ownerRoute.owner())
				|| ownerRoute.actionType().equals(COMPLETED_ACTION)
				|| !"MOVE".equals(claim.actionType())
				|| !routesShareObjective(ownerRoute, objective, objectiveToken)) {
			return false;
		}

		UUID claimObjectiveToken = claim.objectiveToken();
		if (objectiveToken != null || claimObjectiveToken != null) {
			return objectiveToken != null && objectiveToken.equals(claimObjectiveToken);
		}
		return claim.objective().getSquaredDistance(objective) <= SHARED_OBJECTIVE_RADIUS_SQUARED;
	}

	/**
	 * An active builder needs a wide protected approach corridor; after its
	 * physical mutation completes, only the committed footprint needs a short
	 * cooperative handoff. A new actor's wide candidate radius cannot expand
	 * the completed lease back across an unrelated cliff flank.
	 */
	private static double conflictCorridorRadius(RouteLease route, double candidateRadius) {
		return route.actionType().equals(COMPLETED_ACTION)
				? Math.min(MIN_ROUTE_CORRIDOR_RADIUS, route.corridorRadius())
				: Math.max(route.corridorRadius(), candidateRadius);
	}

	static boolean routesShareCorridor(
			RouteLease route,
			BlockPos actionBlock,
			BlockPos standCell,
			double candidateRadius) {
		double symmetricRadius = conflictCorridorRadius(route, candidateRadius);
		double radiusSquared = symmetricRadius * symmetricRadius;
		for (BlockPos routeCell : route.corridorCells()) {
			if (routeCell.getSquaredDistance(actionBlock) <= radiusSquared
					|| routeCell.getSquaredDistance(standCell) <= radiusSquared) {
				return true;
			}
		}
		return false;
	}

	private static boolean routesShareCorridor(
			RouteLease route,
			Collection<BlockPos> candidateCells,
			double candidateRadius) {
		double symmetricRadius = conflictCorridorRadius(route, candidateRadius);
		double radiusSquared = symmetricRadius * symmetricRadius;
		for (BlockPos routeCell : route.corridorCells()) {
			for (BlockPos candidateCell : candidateCells) {
				if (routeCell.getSquaredDistance(candidateCell) <= radiusSquared) {
					return true;
				}
			}
		}
		return false;
	}

	private static boolean claimsConflict(TerrainClaim existing, BlockPos actionBlock, BlockPos standCell) {
		return existing.actionBlock().equals(actionBlock)
				|| existing.standCell().equals(standCell)
				|| existing.actionBlock().equals(standCell)
				|| existing.standCell().equals(actionBlock);
	}

	private static boolean isExactCooperativeBreak(
			TerrainClaim existing,
			BlockPos actionBlock,
			String actionType) {
		return actionType.equals(BREAK_ACTION)
				&& existing.actionType().equals(BREAK_ACTION)
				&& existing.actionBlock().equals(actionBlock);
	}

	private static boolean isExactCooperativeBreak(TerrainClaim first, TerrainClaim second) {
		return first != null
				&& second != null
				&& first.actionType().equals(BREAK_ACTION)
				&& second.actionType().equals(BREAK_ACTION)
				&& first.actionBlock().equals(second.actionBlock());
	}

	private static boolean canCooperateOnBreak(
			Crossed mob,
			TerrainClaim existing,
			BlockPos standCell,
			BlockPos actionBlock,
			GroupIdentity group) {
		if (!PressureSettings.isGroupBreachAssistEnabled()
				|| existing.standCell().getSquaredDistance(standCell) > square(mob.getEffectiveBreachCoordinationRange())) {
			return false;
		}

		float chance = mob.getEffectiveBreachCoordinationChance();

		if (!existing.group().equals(group)) {
			chance *= 0.5F;
		}

		if (chance <= 0.0F) {
			return false;
		}

		return deterministicCooperationRoll(mob, actionBlock) <= chance;
	}

	private static float deterministicCooperationRoll(Crossed mob, BlockPos actionBlock) {
		long mixed = mob.getUuid().getMostSignificantBits()
				^ mob.getUuid().getLeastSignificantBits()
				^ actionBlock.asLong();
		return (Long.hashCode(mixed) & 0xFFFF) / 65535.0F;
	}

	private static double square(int value) {
		return (double) value * value;
	}

	private static double corridorRadius(Crossed mob) {
		return Math.max(
				MIN_ROUTE_CORRIDOR_RADIUS,
				Math.min(
						MAX_ROUTE_CORRIDOR_RADIUS,
						mob.getEffectiveBreachCoordinationRange() * 2.0D));
	}

	private static GroupIdentity groupIdentity(Crossed mob) {
		// The currently active operation is the broadest useful coordination scope.
		// A Named Crew inside a raid or hunt must cooperate with the rest of that
		// operation instead of reserving the same route as an unrelated subgroup.
		if (mob.getActiveRaidId() != null) {
			return new GroupIdentity(GroupKind.RAID, mob.getActiveRaidId());
		}

		if (mob.getHuntingPartyId() != null) {
			return new GroupIdentity(GroupKind.HUNTING_PARTY, mob.getHuntingPartyId());
		}

		if (mob.getCrewId() != null) {
			return new GroupIdentity(GroupKind.CREW, mob.getCrewId());
		}

		return new GroupIdentity(GroupKind.OWNER, mob.getUuid());
	}

	private static String normalizeActionType(String actionType) {
		return actionType.trim().toUpperCase(Locale.ROOT);
	}

	static boolean isRouteModification(String actionType) {
		if (actionType == null) {
			return false;
		}

		return switch (normalizeActionType(actionType)) {
			case "OPEN", "OPEN_AND_DROP", "BREAK", "PLACE_BRIDGE", "PLACE_STEP", "PILLAR_UP" -> true;
			default -> false;
		};
	}

	private static List<BlockPos> immutableBoundedCells(Collection<BlockPos> cells) {
		return immutableBoundedCells(cells, MAX_RETAINED_ROUTE_CELLS);
	}

	private static List<BlockPos> immutableBoundedCells(Collection<BlockPos> cells, int maximumCells) {
		LinkedHashSet<BlockPos> unique = new LinkedHashSet<>();
		for (BlockPos cell : cells) {
			if (cell != null) {
				unique.add(cell.toImmutable());
				if (unique.size() >= maximumCells) {
					break;
				}
			}
		}
		return List.copyOf(unique);
	}

	private static ServerState serverState(ServerWorld world) {
		return SERVER_STATES.computeIfAbsent(world.getServer(), ignored -> new ServerState());
	}

	private static void cleanup(ServerWorld world) {
		ServerState serverState = SERVER_STATES.get(world.getServer());
		if (serverState != null) {
			serverState.cleanup(world.getTime());
		}
	}

	private static boolean isReservationCellValid(ServerWorld world, BlockPos pos) {
		return world.isChunkLoaded(new ChunkPos(pos).toLong())
				&& world.getWorldBorder().contains(pos)
				&& world.isInBuildLimit(pos);
	}

	enum GroupKind {
		CREW,
		HUNTING_PARTY,
		RAID,
		OWNER
	}

	record GroupIdentity(GroupKind kind, UUID id) {
	}

	private record RouteBucket(int x, int z) {
		private static RouteBucket of(BlockPos pos) {
			return new RouteBucket(
					Math.floorDiv(pos.getX(), ROUTE_BUCKET_SIZE),
					Math.floorDiv(pos.getZ(), ROUTE_BUCKET_SIZE));
		}
	}

	/** Exact block-cell membership used by the action and stand claim indexes. */
	static final class CellOwnerIndex {
		private final Map<BlockPos, LinkedHashSet<UUID>> ownersByCell = new HashMap<>();

		void add(BlockPos pos, UUID owner) {
			this.ownersByCell.computeIfAbsent(pos.toImmutable(), ignored -> new LinkedHashSet<>()).add(owner);
		}

		void remove(BlockPos pos, UUID owner) {
			Set<UUID> owners = this.ownersByCell.get(pos);
			if (owners == null) {
				return;
			}

			owners.remove(owner);
			if (owners.isEmpty()) {
				this.ownersByCell.remove(pos);
			}
		}

		Set<UUID> ownersAt(BlockPos pos) {
			Set<UUID> owners = this.ownersByCell.get(pos);
			return owners == null ? Set.of() : Set.copyOf(owners);
		}
	}

	/**
	 * Coarse horizontal route index. Exact three-dimensional corridor distance is
	 * still checked by the caller, so a bucket may safely return false positives.
	 */
	static final class RouteOwnerIndex {
		/*
		 * Counts are required because a completed route can contribute many cells to
		 * the same bucket. Removing one cell must not erase the owner's membership
		 * while another cell in that bucket still belongs to the lease.
		 */
		private final Map<RouteBucket, Map<UUID, Integer>> routeBuckets = new HashMap<>();

		void add(UUID owner, BlockPos actionBlock, BlockPos standCell) {
			this.add(owner, List.of(actionBlock, standCell));
		}

		void add(UUID owner, Collection<BlockPos> routeCells) {
			for (BlockPos routeCell : routeCells) {
				this.add(routeCell, owner);
			}
		}

		void remove(UUID owner, BlockPos actionBlock, BlockPos standCell) {
			this.remove(owner, List.of(actionBlock, standCell));
		}

		void remove(UUID owner, Collection<BlockPos> routeCells) {
			for (BlockPos routeCell : routeCells) {
				this.remove(routeCell, owner);
			}
		}

		Set<UUID> nearbyOwners(BlockPos actionBlock, BlockPos standCell, int radius) {
			LinkedHashSet<UUID> owners = new LinkedHashSet<>();
			this.addNearbyOwners(owners, actionBlock, radius);
			this.addNearbyOwners(owners, standCell, radius);
			return Set.copyOf(owners);
		}

		Set<UUID> nearbyOwners(Collection<BlockPos> routeCells, int radius) {
			LinkedHashSet<UUID> owners = new LinkedHashSet<>();
			for (BlockPos routeCell : routeCells) {
				this.addNearbyOwners(owners, routeCell, radius);
			}
			return Set.copyOf(owners);
		}

		boolean isEmpty() {
			return this.routeBuckets.isEmpty();
		}

		private void add(BlockPos pos, UUID owner) {
			this.routeBuckets
					.computeIfAbsent(RouteBucket.of(pos), ignored -> new HashMap<>())
					.merge(owner, 1, Integer::sum);
		}

		private void remove(BlockPos pos, UUID owner) {
			RouteBucket bucket = RouteBucket.of(pos);
			Map<UUID, Integer> owners = this.routeBuckets.get(bucket);
			if (owners == null) {
				return;
			}

			Integer count = owners.get(owner);
			if (count == null) {
				return;
			}
			if (count <= 1) {
				owners.remove(owner);
			} else {
				owners.put(owner, count - 1);
			}
			if (owners.isEmpty()) {
				this.routeBuckets.remove(bucket);
			}
		}

		private void addNearbyOwners(
				Set<UUID> owners,
				BlockPos center,
				int radius) {
			int minBucketX = Math.floorDiv(center.getX() - radius, ROUTE_BUCKET_SIZE);
			int maxBucketX = Math.floorDiv(center.getX() + radius, ROUTE_BUCKET_SIZE);
			int minBucketZ = Math.floorDiv(center.getZ() - radius, ROUTE_BUCKET_SIZE);
			int maxBucketZ = Math.floorDiv(center.getZ() + radius, ROUTE_BUCKET_SIZE);

			for (int bucketX = minBucketX; bucketX <= maxBucketX; bucketX++) {
				for (int bucketZ = minBucketZ; bucketZ <= maxBucketZ; bucketZ++) {
					Map<UUID, Integer> bucketOwners = this.routeBuckets.get(new RouteBucket(bucketX, bucketZ));
					if (bucketOwners != null) {
						owners.addAll(bucketOwners.keySet());
					}
				}
			}
		}
	}

	static final class ServerState {
		private final Map<RegistryKey<World>, DimensionState> dimensions = new HashMap<>();
		private long lastCleanupTick = Long.MIN_VALUE;

		DimensionState dimension(RegistryKey<World> dimension) {
			return this.dimensions.computeIfAbsent(dimension, ignored -> new DimensionState());
		}

		private DimensionState findDimension(RegistryKey<World> dimension) {
			return this.dimensions.get(dimension);
		}

		private void removeClaims(UUID owner) {
			for (DimensionState dimensionState : this.dimensions.values()) {
				dimensionState.removeClaim(owner);
			}
		}

		private void removeRoutes(UUID owner) {
			for (DimensionState dimensionState : this.dimensions.values()) {
				dimensionState.removeRoute(owner);
			}
		}

		void removeActiveRoutes(UUID owner) {
			for (DimensionState dimensionState : this.dimensions.values()) {
				RouteLease route = dimensionState.route(owner);
				if (route != null && !route.actionType().equals(COMPLETED_ACTION)) {
					dimensionState.removeRoute(owner);
				}
			}
		}

		void reconcileRoutes(
				UUID owner,
				RegistryKey<World> currentDimension,
				GroupIdentity currentGroup) {
			for (Map.Entry<RegistryKey<World>, DimensionState> entry : this.dimensions.entrySet()) {
				DimensionState dimensionState = entry.getValue();
				RouteLease route = dimensionState.route(owner);
				if (route == null) {
					continue;
				}

				if (!route.actionType().equals(COMPLETED_ACTION)
						&& (!entry.getKey().equals(currentDimension)
								|| !route.group().equals(currentGroup))) {
					dimensionState.removeRoute(owner);
				}
			}
		}

		private void cleanup(long now) {
			if (this.lastCleanupTick == now) {
				return;
			}
			this.lastCleanupTick = now;

			Iterator<DimensionState> iterator = this.dimensions.values().iterator();
			while (iterator.hasNext()) {
				DimensionState dimensionState = iterator.next();
				dimensionState.cleanup(now);
				if (dimensionState.isEmpty()) {
					iterator.remove();
				}
			}
		}
	}

	static final class DimensionState {
		private record FailedPillarSite(UUID target, BlockPos base) {}
		private final LinkedHashMap<FailedPillarSite, Long> blockedPillarSites = new LinkedHashMap<>();
		private final Map<UUID, TerrainClaim> claimsByOwner = new HashMap<>();
		private final CellOwnerIndex claimsByActionCell = new CellOwnerIndex();
		private final CellOwnerIndex claimsByStandCell = new CellOwnerIndex();
		private final Map<UUID, RouteLease> routesByOwner = new HashMap<>();
		private final Map<UUID, ArrayList<RouteLease>> completedHandoffsByOwner = new HashMap<>();
		private final Map<GroupIdentity, RouteGroupIndex> routesByGroup = new HashMap<>();
		private final RouteOwnerIndex allRoutes = new RouteOwnerIndex();
		private final Map<UUID, OwnershipProof> ownershipProofsByOwner = new HashMap<>();
		private long claimSequence;
		private long routeSequence;
		private long routeGeneration;

		void rememberBlockedPillar(UUID target, BlockPos base, long now) {
			if (target == null || base == null) { return; }
			this.expireBlockedPillars(now);
			FailedPillarSite site = new FailedPillarSite(target, base.toImmutable());
			this.blockedPillarSites.remove(site);
			while (this.blockedPillarSites.size() >= MAX_SHARED_BLOCKED_PILLAR_SITES) {
				Iterator<FailedPillarSite> oldest = this.blockedPillarSites.keySet().iterator();
				oldest.next();
				oldest.remove();
			}
			this.blockedPillarSites.put(site, now + SHARED_BLOCKED_PILLAR_SITE_TICKS);
		}

		Set<BlockPos> recentBlockedPillars(UUID target, long now) {
			this.expireBlockedPillars(now);
			if (target == null) { return Set.of(); }
			Set<BlockPos> result = new LinkedHashSet<>();
			for (FailedPillarSite site : this.blockedPillarSites.keySet()) {
				if (site.target().equals(target)) { result.add(site.base()); }
			}
			return result.isEmpty() ? Set.of() : Set.copyOf(result);
		}

		private void expireBlockedPillars(long now) {
			this.blockedPillarSites.entrySet().removeIf(entry -> entry.getValue() <= now);
		}

		long nextClaimSequence() {
			return this.claimSequence++;
		}

		long nextRouteSequence() {
			return this.routeSequence++;
		}

		TerrainClaim claim(UUID owner) {
			return this.claimsByOwner.get(owner);
		}

		void putClaim(TerrainClaim claim) {
			this.removeClaim(claim.owner());
			this.claimsByOwner.put(claim.owner(), claim);
			this.claimsByActionCell.add(claim.actionBlock(), claim.owner());
			this.claimsByStandCell.add(claim.standCell(), claim.owner());
			this.ownershipProofsByOwner.remove(claim.owner());
			if (isRouteModification(claim.actionType())) {
				this.routeGeneration++;
			}
		}

		private void replaceClaim(TerrainClaim claim) {
			TerrainClaim existing = this.claimsByOwner.get(claim.owner());
			if (existing != null
					&& existing.actionBlock().equals(claim.actionBlock())
					&& existing.standCell().equals(claim.standCell())) {
				this.claimsByOwner.put(claim.owner(), claim);
				return;
			}
			this.putClaim(claim);
		}

		void removeClaim(UUID owner) {
			TerrainClaim claim = this.claimsByOwner.remove(owner);
			if (claim != null) {
				this.removeClaimFromIndexes(claim);
				if (isRouteModification(claim.actionType())) {
					this.routeGeneration++;
				}
			}
			this.ownershipProofsByOwner.remove(owner);
		}

		private void removeClaimFromIndexes(TerrainClaim claim) {
			this.claimsByActionCell.remove(claim.actionBlock(), claim.owner());
			this.claimsByStandCell.remove(claim.standCell(), claim.owner());
		}

		private ArrayList<TerrainClaim> claimsTouching(BlockPos actionBlock, BlockPos standCell) {
			LinkedHashSet<UUID> candidates = new LinkedHashSet<>();
			candidates.addAll(this.claimsByActionCell.ownersAt(actionBlock));
			candidates.addAll(this.claimsByStandCell.ownersAt(actionBlock));
			candidates.addAll(this.claimsByActionCell.ownersAt(standCell));
			candidates.addAll(this.claimsByStandCell.ownersAt(standCell));
			return this.claimsFor(candidates);
		}

		private ArrayList<TerrainClaim> actionClaimsAt(BlockPos actionBlock) {
			return this.claimsFor(this.claimsByActionCell.ownersAt(actionBlock));
		}

		private ArrayList<TerrainClaim> claimsFor(Set<UUID> owners) {
			ArrayList<TerrainClaim> claims = new ArrayList<>(owners.size());
			for (UUID owner : owners) {
				TerrainClaim claim = this.claimsByOwner.get(owner);
				if (claim != null) {
					claims.add(claim);
				}
			}
			claims.sort(Comparator.comparingLong(TerrainClaim::sequence));
			return claims;
		}

		RouteLease route(UUID owner) {
			return this.routesByOwner.get(owner);
		}

		long routeGeneration() {
			return this.routeGeneration;
		}

		private OwnershipProof ownershipProof(UUID owner) {
			return this.ownershipProofsByOwner.get(owner);
		}

		private void rememberOwnershipProof(UUID owner, OwnershipProof proof) {
			this.ownershipProofsByOwner.put(owner, proof);
		}

		void putRoute(RouteLease route) {
			RouteLease existing = this.routesByOwner.get(route.owner());
			if (existing != null && existing.actionType().equals(COMPLETED_ACTION)
					&& (!route.actionType().equals(COMPLETED_ACTION)
							|| !existing.corridorCells().equals(route.corridorCells()))) {
				this.archiveCompletedHandoff(existing);
			}
			if (existing != null
					&& existing.group().equals(route.group())
					&& existing.corridorCells().equals(route.corridorCells())) {
				this.routesByOwner.put(route.owner(), route);
				if (routeConflictMetadataChanged(existing, route)) {
					this.routeGeneration++;
					this.ownershipProofsByOwner.remove(route.owner());
				}
				return;
			}

			this.removeRoute(route.owner());
			this.routesByOwner.put(route.owner(), route);
			this.routesByGroup.computeIfAbsent(route.group(), ignored -> new RouteGroupIndex()).add(route);
			this.allRoutes.add(route.owner(), route.corridorCells());
			this.routeGeneration++;
			this.ownershipProofsByOwner.remove(route.owner());
		}

		/** Physically paid completed route is a separate fixed-expiry coordination
		 * lane, never a second active mutation or a renewed owner's claim. */
		private void archiveCompletedHandoff(RouteLease completed) {
			// After the executor has advanced, protect its *actual* already-paid
			// cells without continuing to monopolize a six-block construction area.
			// An active completed route still uses the original six-block radius.
			RouteLease footprint = new RouteLease(completed.dimension(), completed.group(),
					completed.owner(), completed.objective(), completed.objectiveToken(),
					completed.actionBlock(), completed.standCell(), COMPLETED_ACTION,
					0.5D, completed.corridorCells(), completed.committedCells(),
					completed.expiresAt(), completed.sequence());
			ArrayList<RouteLease> history = this.completedHandoffsByOwner.computeIfAbsent(
					completed.owner(), ignored -> new ArrayList<>());
			history.add(footprint);
			this.routesByGroup.computeIfAbsent(footprint.group(), ignored -> new RouteGroupIndex()).add(footprint);
			this.allRoutes.add(footprint.owner(), footprint.corridorCells());
			this.routeGeneration++;
			while (history.size() > MAX_COMPLETED_HANDOFFS_PER_OWNER) {
				this.removeHistoricalRouteFromIndexes(history.remove(0));
			}
		}

		private void removeHistoricalRouteFromIndexes(RouteLease route) {
			this.allRoutes.remove(route.owner(), route.corridorCells());
			RouteGroupIndex groupIndex = this.routesByGroup.get(route.group());
			if (groupIndex != null) {
				groupIndex.remove(route);
				if (groupIndex.isEmpty()) { this.routesByGroup.remove(route.group()); }
			}
			this.routeGeneration++;
			this.ownershipProofsByOwner.remove(route.owner());
		}

		private static boolean routeConflictMetadataChanged(RouteLease first, RouteLease second) {
			return !first.objective().equals(second.objective())
					|| !Objects.equals(first.objectiveToken(), second.objectiveToken())
					|| !first.actionBlock().equals(second.actionBlock())
					|| !first.standCell().equals(second.standCell())
					|| !first.actionType().equals(second.actionType())
					|| Double.compare(first.corridorRadius(), second.corridorRadius()) != 0
					|| first.sequence() != second.sequence();
		}

		void removeRoute(UUID owner) {
			RouteLease route = this.routesByOwner.remove(owner);
			if (route == null) {
				return;
			}

			RouteGroupIndex groupIndex = this.routesByGroup.get(route.group());
			if (groupIndex != null) {
				groupIndex.remove(route);
				if (groupIndex.isEmpty()) {
					this.routesByGroup.remove(route.group());
				}
			}
			this.allRoutes.remove(route.owner(), route.corridorCells());
			this.routeGeneration++;
			this.ownershipProofsByOwner.remove(owner);
		}

		/** Bounded exact owner+player cleanup on a genuine target UUID change.
		 * Do not renew, transfer or drop routes belonging to another player. */
		void removeOwnerRoutesForTarget(UUID owner, UUID previousPlayer) {
			TerrainClaim claim = this.claim(owner);
			if (claim != null && previousPlayer.equals(claim.objectiveToken())) {
				this.removeClaim(owner);
			}
			RouteLease route = this.route(owner);
			if (route != null && previousPlayer.equals(route.objectiveToken())) {
				this.removeRoute(owner);
			}
			ArrayList<RouteLease> history = this.completedHandoffsByOwner.get(owner);
			if (history == null) { return; }
			Iterator<RouteLease> entries = history.iterator();
			while (entries.hasNext()) {
				RouteLease completed = entries.next();
				if (previousPlayer.equals(completed.objectiveToken())) {
					entries.remove();
					this.removeHistoricalRouteFromIndexes(completed);
				}
			}
			if (history.isEmpty()) { this.completedHandoffsByOwner.remove(owner); }
		}

		private void addOwnerRoutes(ArrayList<RouteLease> routes, UUID candidate) {
			RouteLease active = this.routesByOwner.get(candidate);
			if (active != null) { routes.add(active); }
			List<RouteLease> completed = this.completedHandoffsByOwner.get(candidate);
			if (completed != null) { routes.addAll(completed); }
		}

		ArrayList<RouteLease> routesNearAny(
				UUID owner,
				BlockPos actionBlock,
				BlockPos standCell,
				int radius) {
			LinkedHashSet<UUID> candidates = new LinkedHashSet<>(
					this.allRoutes.nearbyOwners(actionBlock, standCell, radius));
			if (this.routesByOwner.containsKey(owner)) {
				candidates.add(owner);
			}

			ArrayList<RouteLease> routes = new ArrayList<>(candidates.size());
			for (UUID candidate : candidates) {
				this.addOwnerRoutes(routes, candidate);
			}
			routes.sort(Comparator.comparingLong(RouteLease::sequence));
			return routes;
		}

		ArrayList<RouteLease> routesNearAny(
				UUID owner,
				Collection<BlockPos> routeCells,
				int radius) {
			LinkedHashSet<UUID> candidates = new LinkedHashSet<>(
					this.allRoutes.nearbyOwners(routeCells, radius));
			if (this.routesByOwner.containsKey(owner)) {
				candidates.add(owner);
			}

			ArrayList<RouteLease> routes = new ArrayList<>(candidates.size());
			for (UUID candidate : candidates) {
				this.addOwnerRoutes(routes, candidate);
			}
			routes.sort(Comparator.comparingLong(RouteLease::sequence));
			return routes;
		}

		private ArrayList<RouteLease> routesNear(
				GroupIdentity group,
				UUID owner,
				BlockPos actionBlock,
				BlockPos standCell,
				int radius) {
			LinkedHashSet<UUID> candidates = new LinkedHashSet<>();
			RouteGroupIndex groupIndex = this.routesByGroup.get(group);
			if (groupIndex != null) {
				groupIndex.addNearbyOwners(candidates, actionBlock, standCell, radius);
			}
			if (this.routesByOwner.containsKey(owner)) {
				candidates.add(owner);
			}

			ArrayList<RouteLease> routes = new ArrayList<>(candidates.size());
			for (UUID candidate : candidates) {
				ArrayList<RouteLease> ownerRoutes = new ArrayList<>();
				this.addOwnerRoutes(ownerRoutes, candidate);
				for (RouteLease route : ownerRoutes) {
					if (route.group().equals(group)) { routes.add(route); }
				}
			}
			routes.sort(Comparator.comparingLong(RouteLease::sequence));
			return routes;
		}

		void cleanup(long now) {
			this.expireBlockedPillars(now);
			this.expireCompletedHandoffs(now);
			Iterator<Map.Entry<UUID, TerrainClaim>> claimIterator = this.claimsByOwner.entrySet().iterator();
			while (claimIterator.hasNext()) {
				TerrainClaim claim = claimIterator.next().getValue();
				if (claim.expiresAt() <= now) {
					claimIterator.remove();
					this.removeClaimFromIndexes(claim);
					this.ownershipProofsByOwner.remove(claim.owner());
					if (isRouteModification(claim.actionType())) {
						this.routeGeneration++;
					}
				}
			}

			Iterator<Map.Entry<UUID, RouteLease>> routeIterator = this.routesByOwner.entrySet().iterator();
			while (routeIterator.hasNext()) {
				RouteLease route = routeIterator.next().getValue();
				if (route.expiresAt() <= now) {
					routeIterator.remove();
					this.allRoutes.remove(route.owner(), route.corridorCells());
					RouteGroupIndex groupIndex = this.routesByGroup.get(route.group());
					if (groupIndex != null) {
						groupIndex.remove(route);
						if (groupIndex.isEmpty()) {
							this.routesByGroup.remove(route.group());
						}
					}
					this.routeGeneration++;
					this.ownershipProofsByOwner.remove(route.owner());
				}
			}
		}

		private void expireCompletedHandoffs(long now) {
			Iterator<Map.Entry<UUID, ArrayList<RouteLease>>> owners =
					this.completedHandoffsByOwner.entrySet().iterator();
			while (owners.hasNext()) {
				ArrayList<RouteLease> history = owners.next().getValue();
				Iterator<RouteLease> entries = history.iterator();
				while (entries.hasNext()) {
					RouteLease prior = entries.next();
					if (prior.expiresAt() <= now) {
						entries.remove();
						this.removeHistoricalRouteFromIndexes(prior);
					}
				}
				if (history.isEmpty()) { owners.remove(); }
			}
		}

		private boolean isEmpty() {
			return this.claimsByOwner.isEmpty() && this.routesByOwner.isEmpty()
					&& this.completedHandoffsByOwner.isEmpty() && this.blockedPillarSites.isEmpty();
		}
	}

	private static final class RouteGroupIndex {
		private final RouteOwnerIndex routes = new RouteOwnerIndex();

		private void add(RouteLease route) {
			this.routes.add(route.owner(), route.corridorCells());
		}

		private void remove(RouteLease route) {
			this.routes.remove(route.owner(), route.corridorCells());
		}

		private void addNearbyOwners(
				Set<UUID> owners,
				BlockPos actionBlock,
				BlockPos standCell,
				int radius) {
			owners.addAll(this.routes.nearbyOwners(actionBlock, standCell, radius));
		}

		private boolean isEmpty() {
			return this.routes.isEmpty();
		}
	}

	private record OwnershipProof(
			long routeGeneration,
			long claimSequence,
			BlockPos actionBlock,
			BlockPos standCell,
			BlockPos objective,
			UUID objectiveToken) {
		private boolean matches(
				long currentRouteGeneration,
				long currentClaimSequence,
				BlockPos currentActionBlock,
				BlockPos currentStandCell,
				BlockPos currentObjective,
				UUID currentObjectiveToken) {
			return this.routeGeneration == currentRouteGeneration
					&& this.claimSequence == currentClaimSequence
					&& this.actionBlock.equals(currentActionBlock)
					&& this.standCell.equals(currentStandCell)
					&& this.objective.equals(currentObjective)
					&& Objects.equals(this.objectiveToken, currentObjectiveToken);
		}
	}

	record TerrainClaim(
			RegistryKey<World> dimension,
			BlockPos actionBlock,
			BlockPos standCell,
			BlockPos objective,
			UUID objectiveToken,
			String actionType,
			GroupIdentity group,
			UUID owner,
			long expiresAt,
			long sequence) {
		private TerrainClaim withRefresh(
				BlockPos currentObjective,
				UUID currentObjectiveToken,
				long newExpiration) {
			BlockPos refreshedObjective = currentObjective == null
					? this.objective
					: currentObjective.toImmutable();
			UUID refreshedToken = currentObjective == null
					? this.objectiveToken
					: currentObjectiveToken;
			return new TerrainClaim(
					this.dimension,
					this.actionBlock,
					this.standCell,
					refreshedObjective,
					refreshedToken,
					this.actionType,
					this.group,
					this.owner,
					newExpiration,
					this.sequence);
		}
	}

	record RouteLease(
			RegistryKey<World> dimension,
			GroupIdentity group,
			UUID owner,
			BlockPos objective,
			UUID objectiveToken,
			BlockPos actionBlock,
			BlockPos standCell,
			String actionType,
			double corridorRadius,
			List<BlockPos> corridorCells,
			List<BlockPos> committedCells,
			long expiresAt,
			long sequence) {
		RouteLease {
			dimension = Objects.requireNonNull(dimension, "dimension");
			group = Objects.requireNonNull(group, "group");
			owner = Objects.requireNonNull(owner, "owner");
			objective = Objects.requireNonNull(objective, "objective").toImmutable();
			actionBlock = Objects.requireNonNull(actionBlock, "actionBlock").toImmutable();
			standCell = Objects.requireNonNull(standCell, "standCell").toImmutable();
			actionType = Objects.requireNonNull(actionType, "actionType");
			int corridorCellLimit = actionType.equalsIgnoreCase(COMPLETED_ACTION)
					? MAX_RETAINED_ROUTE_CELLS
					: MAX_ACTIVE_ROUTE_CELLS;
			List<BlockPos> normalized = immutableBoundedCells(corridorCells == null
					? List.of(actionBlock, standCell)
					: corridorCells, corridorCellLimit);
			corridorCells = normalized.isEmpty()
					? List.of(actionBlock, standCell)
					: normalized;
			committedCells = immutableBoundedCells(
					committedCells == null ? List.of() : committedCells,
					MAX_RETAINED_ROUTE_CELLS);
		}

		/** Backward-compatible constructor for active action leases. */
		RouteLease(
				RegistryKey<World> dimension,
				GroupIdentity group,
				UUID owner,
				BlockPos objective,
				UUID objectiveToken,
				BlockPos actionBlock,
				BlockPos standCell,
				String actionType,
				double corridorRadius,
				long expiresAt,
				long sequence) {
			this(
					dimension,
					group,
					owner,
					objective,
					objectiveToken,
					actionBlock,
					standCell,
					actionType,
					corridorRadius,
					List.of(actionBlock, standCell),
					List.of(),
					expiresAt,
					sequence);
		}

		/** Backward-compatible constructor for index-only callers and tests. */
		RouteLease(
				RegistryKey<World> dimension,
				GroupIdentity group,
				UUID owner,
				BlockPos objective,
				BlockPos actionBlock,
				BlockPos standCell,
				String actionType,
				long expiresAt,
				long sequence) {
			this(
					dimension,
					group,
					owner,
					objective,
					null,
					actionBlock,
					standCell,
					actionType,
					MIN_ROUTE_CORRIDOR_RADIUS,
					expiresAt,
					sequence);
		}

		private RouteLease withObjectiveAndExpiration(
				BlockPos newObjective,
				UUID newObjectiveToken,
				long newExpiration) {
			return new RouteLease(
					this.dimension,
					this.group,
					this.owner,
					newObjective.toImmutable(),
					newObjectiveToken,
					this.actionBlock,
					this.standCell,
					this.actionType,
					this.corridorRadius,
					this.corridorCells,
					this.committedCells,
					newExpiration,
					this.sequence);
		}

		private RouteLease withCommittedCell(BlockPos cell) {
			ArrayList<BlockPos> committed = new ArrayList<>(this.committedCells.size() + 1);
			committed.addAll(this.committedCells);
			committed.add(cell);
			List<BlockPos> normalizedCommitted = immutableBoundedCells(
					committed,
					MAX_RETAINED_ROUTE_CELLS);
			ArrayList<BlockPos> activeCorridor = new ArrayList<>(normalizedCommitted.size() + 2);
			activeCorridor.addAll(normalizedCommitted);
			activeCorridor.add(this.actionBlock);
			activeCorridor.add(this.standCell);
			return new RouteLease(
					this.dimension,
					this.group,
					this.owner,
					this.objective,
					this.objectiveToken,
					this.actionBlock,
					this.standCell,
					this.actionType,
					this.corridorRadius,
					activeCorridor,
					normalizedCommitted,
					this.expiresAt,
					this.sequence);
		}
	}
}
