package com.branrod.crossednomad.entity.ai;

import java.util.AbstractSet;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.PriorityQueue;
import java.util.Set;

import com.branrod.crossednomad.CrossedNomad;
import com.branrod.crossednomad.entity.Crossed;
import com.branrod.crossednomad.entity.NamedCrewCrossedEntity;
import com.branrod.crossednomad.pressure.PressureSettings;
import com.branrod.crossednomad.util.CrossedBlockBreakHelper;
import com.branrod.crossednomad.util.CrossedBlockBreakHelper.BreakTier;
import com.branrod.crossednomad.util.CrossedTerrainCoordinator;
import com.branrod.crossednomad.util.CrossedTerrainGeometry;
import com.branrod.crossednomad.util.CrossedWorldModificationPolicy;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;

import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.DoorBlock;
import net.minecraft.block.TrapdoorBlock;
import net.minecraft.block.enums.DoubleBlockHalf;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.ai.pathing.NavigationType;
import net.minecraft.registry.tag.FluidTags;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.util.shape.VoxelShapes;
import net.minecraft.world.World;

/**
 * Bounded weighted-A* planner for local terrain access. Unlike the old bridge
 * and breach heuristics, one search can compose walking, opening, mining,
 * bridging, stepping up, and dropping down into a single verified route.
 *
 * <p>The planner never mutates the world. It searches a small loaded-only view
 * with a per-node virtual edit overlay, then the goal revalidates every action
 * against the live world immediately before execution.</p>
 */
final class CrossedTerrainPlanner {
	private static final String TERRAIN_DEBUG_COMMAND_TAG = "crossed_nomad.terrain_debug";
	private static final double WALK_COST = 1.0D;
	private static final double STEP_UP_COST = 1.25D;
	private static final double DROP_COST = 1.15D;
	private static final double OPEN_COST = 0.45D;
	private static final double PLACE_BRIDGE_COST = 4.5D;
	private static final double PLACE_STEP_COST = 5.25D;
	private static final double PILLAR_UP_COST = 6.75D;
	private static final double BREAK_WEAK_COST = 9.0D;
	private static final double BREAK_MEDIUM_COST = 17.0D;
	private static final double BREAK_STRONG_COST = 34.0D;
	private static final double VERTICAL_HEURISTIC_WEIGHT = 1.35D;
	private static final double MIN_FALLBACK_IMPROVEMENT = 1.25D;
	private static final int MAX_VERIFIED_VERTICAL_FRONTIER = 128;
	private static final int MAX_VERIFIED_HORIZONTAL_FRONTIER = 128;
	private static final int MAX_FALLBACK_CANDIDATES = 64;
	private static final int MAX_NATURAL_FRONTIER_CANDIDATES = 32;
	private static final int MAX_NATURAL_VERIFICATION_NODES = 512;
	private static final int MAX_EXCAVATION_VERIFICATION_CANDIDATES = 8;
	private static final int MIN_VERIFIED_STAGED_PLACEMENTS = 2;
	private static final int MAX_VERIFICATION_STEPS = 4096;
	private static final int CONSTRUCTED_VERIFICATION_GENERATED_MULTIPLIER = 4;
	private static final int MIN_NATURAL_CONTINUATION_RADIUS = 4;
	private static final int GENERATED_STATE_MULTIPLIER = 4;
	private static final int MAX_WATER_EXIT_RADIUS = 8;
	private static final int MAX_WATER_EXIT_NODES = 128;
	private static final int MAX_WATER_EXIT_ACTIONS = 128;
	private static final int MAX_WATER_EXIT_SHORE_CANDIDATES = 64;
	private static final Direction[] WATER_EXIT_DIRECTIONS = {
			Direction.UP,
			Direction.NORTH,
			Direction.SOUTH,
			Direction.WEST,
			Direction.EAST
	};
	private static final Direction[] HORIZONTAL_DIRECTIONS = {
			Direction.NORTH,
			Direction.SOUTH,
			Direction.WEST,
			Direction.EAST
	};

	private CrossedTerrainPlanner() {
	}

	static Optional<TerrainPlan> findPlan(Crossed mob, LivingEntity target) {
		if (target == null || !target.isAlive() || target.isRemoved() || target.getWorld() != mob.getWorld()) {
			return Optional.empty();
		}

		return findPlan(mob, target.getBlockPos());
	}

	static Optional<TerrainPlan> findPlan(Crossed mob, BlockPos objective) {
		return findPlan(mob, objective, true, true, true, Set.of());
	}

	static Optional<TerrainPlan> findPlan(
			Crossed mob,
			BlockPos objective,
			boolean allowConstruction,
			boolean allowDestruction) {
		return findPlan(mob, objective, allowConstruction, allowDestruction, allowDestruction, Set.of());
	}

	static Optional<TerrainPlan> findPlan(
			Crossed mob,
			BlockPos objective,
			boolean allowConstruction,
			boolean allowDestruction,
			Set<TerrainActionKey> forbiddenActions) {
		return findPlan(
				mob,
				objective,
				allowConstruction,
				allowDestruction,
				allowDestruction,
				forbiddenActions);
	}

	static Optional<TerrainPlan> findPlan(
			Crossed mob,
			BlockPos objective,
			boolean allowConstruction,
			boolean allowBreaking,
			boolean allowOpening,
			Set<TerrainActionKey> forbiddenActions) {
		return findPlan(
				mob,
				objective,
				allowConstruction,
				allowBreaking,
				allowOpening,
				forbiddenActions,
				2.25D,
				1);
	}

	static Optional<TerrainPlan> findPlan(
			Crossed mob,
			BlockPos objective,
			boolean allowConstruction,
			boolean allowBreaking,
			boolean allowOpening,
			Set<TerrainActionKey> forbiddenActions,
			double goalRangeSquared,
			int goalVerticalRange) {
		return findPlan(mob, objective, allowConstruction, allowBreaking, allowOpening,
				forbiddenActions, goalRangeSquared, goalVerticalRange, true);
	}

	/**
	 * Navigation V2 has already exhausted its fresh vanilla path probes before asking
	 * for exact terrain work. A partial MOVE-only planner stage cannot be delegated to
	 * construction/breach services, so this entry point skips the legacy natural-only
	 * staging prepass while preserving the ordinary planner API for its existing callers.
	 */
	static Optional<TerrainPlan> findExactMutationPlan(
			Crossed mob,
			BlockPos objective,
			boolean allowConstruction,
			boolean allowBreaking,
			boolean allowOpening,
			Set<TerrainActionKey> forbiddenActions,
			double goalRangeSquared,
			int goalVerticalRange) {
		return findExactMutationPlan(
				mob,
				objective,
				allowConstruction,
				allowBreaking,
				allowOpening,
				forbiddenActions,
				goalRangeSquared,
				goalVerticalRange,
				Integer.MIN_VALUE);
	}

	static Optional<TerrainPlan> findExactMutationPlan(
			Crossed mob,
			BlockPos objective,
			boolean allowConstruction,
			boolean allowBreaking,
			boolean allowOpening,
			Set<TerrainActionKey> forbiddenActions,
			double goalRangeSquared,
			int goalVerticalRange,
			int committedPillarBaseY) {
		return findPlan(mob, objective, allowConstruction, allowBreaking, allowOpening,
				forbiddenActions, goalRangeSquared, goalVerticalRange, false, committedPillarBaseY);
	}

	private static Optional<TerrainPlan> findPlan(
			Crossed mob,
			BlockPos objective,
			boolean allowConstruction,
			boolean allowBreaking,
			boolean allowOpening,
			Set<TerrainActionKey> forbiddenActions,
			double goalRangeSquared,
			int goalVerticalRange,
			boolean naturalFirst) {
		return findPlan(
				mob,
				objective,
				allowConstruction,
				allowBreaking,
				allowOpening,
				forbiddenActions,
				goalRangeSquared,
				goalVerticalRange,
				naturalFirst,
				Integer.MIN_VALUE);
	}

	private static Optional<TerrainPlan> findPlan(
			Crossed mob,
			BlockPos objective,
			boolean allowConstruction,
			boolean allowBreaking,
			boolean allowOpening,
			Set<TerrainActionKey> forbiddenActions,
			double goalRangeSquared,
			int goalVerticalRange,
			boolean naturalFirst,
			int committedPillarBaseY) {
		if (mob == null || objective == null || mob.getWorld().isClient()) {
			return Optional.empty();
		}

		World world = mob.getWorld();
		boolean mutationsAllowed = CrossedWorldModificationPolicy.isMobWorldModificationAllowed(world);
		int planningPlacementLimit = !allowConstruction || mob.getMaxBuildBlocks() <= 0
				? 0
				: PressureSettings.getTerrainMaxActionsPerPlan();
		Capabilities capabilities = new Capabilities(
				mutationsAllowed && allowConstruction && mob.canBridgeGaps(),
				mutationsAllowed && allowConstruction && mob.canBuildToReach(),
				mutationsAllowed && allowConstruction && mob.canPillarToReach(),
				mutationsAllowed && allowBreaking
						&& PressureSettings.isBreachPlannerEnabled()
						&& PressureSettings.getMaxBreachScanRadius() > 0,
				mutationsAllowed ? mob.getMaxBreakTier() : BreakTier.NONE,
				mutationsAllowed && allowOpening
						&& PressureSettings.isBreachPlannerEnabled()
						&& PressureSettings.getMaxBreachScanRadius() > 0
						&& mob.canOpenCrossedDoors(),
				planningPlacementLimit,
				PressureSettings.getTerrainMaxActionsPerPlan(),
				mob.getMaximumPlannedDrop(),
				PressureSettings.getTerrainHorizontalPlanRadius(),
				PressureSettings.getTerrainVerticalPlanRange(),
				PressureSettings.getTerrainMaxExpandedNodes(),
				PressureSettings.getTerrainMaxActionsPerPlan(),
				Math.max(0.25D, goalRangeSquared),
					Math.max(1, goalVerticalRange));

			WorldTerrainView terrain = new WorldTerrainView(mob, capabilities);
			int singlePassWorkLimit = plannerSinglePassWorkLimit(capabilities);
			PlannerWorkBudget outerWork = new PlannerWorkBudget(saturatingMultiply(singlePassWorkLimit, 2));
			return findPlan(
					terrain,
					terrain.normalizeStart(mob.getBlockPos(), !naturalFirst),
					objective,
				capabilities,
				forbiddenActions == null ? Set.of() : Set.copyOf(forbiddenActions),
				outerWork,
				naturalFirst,
				committedPillarBaseY);
	}

	static Optional<TerrainPlan> findPlan(
			TerrainView terrain,
			BlockPos start,
			BlockPos objective,
			Capabilities capabilities) {
		return findPlan(terrain, start, objective, capabilities, Set.of());
	}

	static Optional<TerrainPlan> findPlan(
			TerrainView terrain,
			BlockPos start,
			BlockPos objective,
			Capabilities capabilities,
			Set<TerrainActionKey> forbiddenActions) {
		Set<TerrainActionKey> forbidden = forbiddenActions == null ? Set.of() : forbiddenActions;
		int singlePassWorkLimit = plannerSinglePassWorkLimit(capabilities);
		PlannerWorkBudget outerWork = new PlannerWorkBudget(saturatingMultiply(singlePassWorkLimit, 2));
		return findPlan(terrain, start, objective, capabilities, forbidden, outerWork, true);
	}

	static Optional<TerrainPlan> findExactMutationPlan(
			TerrainView terrain,
			BlockPos start,
			BlockPos objective,
			Capabilities capabilities,
			Set<TerrainActionKey> forbiddenActions) {
		return findExactMutationPlan(
				terrain,
				start,
				objective,
				capabilities,
				forbiddenActions,
				Integer.MIN_VALUE);
	}

	static Optional<TerrainPlan> findExactMutationPlan(
			TerrainView terrain,
			BlockPos start,
			BlockPos objective,
			Capabilities capabilities,
			Set<TerrainActionKey> forbiddenActions,
			int committedPillarBaseY) {
		Set<TerrainActionKey> forbidden = forbiddenActions == null ? Set.of() : forbiddenActions;
		int singlePassWorkLimit = plannerSinglePassWorkLimit(capabilities);
		PlannerWorkBudget outerWork = new PlannerWorkBudget(saturatingMultiply(singlePassWorkLimit, 2));
		return findPlan(
				terrain,
				start,
				objective,
				capabilities,
				forbidden,
				outerWork,
				false,
				committedPillarBaseY);
	}

	private static Optional<TerrainPlan> findPlan(
			TerrainView terrain,
			BlockPos start,
			BlockPos objective,
			Capabilities capabilities,
			Set<TerrainActionKey> forbidden,
			PlannerWorkBudget outerWork,
			boolean naturalFirst) {
		return findPlan(
				terrain,
				start,
				objective,
				capabilities,
				forbidden,
				outerWork,
				naturalFirst,
				Integer.MIN_VALUE);
	}

	private static Optional<TerrainPlan> findPlan(
			TerrainView terrain,
			BlockPos start,
			BlockPos objective,
			Capabilities capabilities,
			Set<TerrainActionKey> forbidden,
			PlannerWorkBudget outerWork,
			boolean naturalFirst,
			int committedPillarBaseY) {
		if (terrain != null
				&& start != null
				&& objective != null
				&& capabilities != null
				&& terrain.isWater(start)
				&& !terrain.isLava(start)) {
			return findWaterExitPlan(terrain, start, objective, capabilities, forbidden, outerWork);
		}

		capabilities = relaxUnoccupiableExactGoal(terrain, objective, capabilities);
		// A nearby player behind a solid wall can exhaust the general 768-node
		// construction search on unrelated virtual overlays before it considers
		// a two-block doorway. Probe a bounded same-level BREAK-only route first.
		// A result is usable only if the normal planner proves the entire route to
		// a real approach stand; this never authorizes a speculative partial breach.
		int nearbyGoalDistance = start == null || objective == null ? Integer.MAX_VALUE
				: Math.max(Math.abs(start.getX() - objective.getX()),
						Math.abs(start.getZ() - objective.getZ()));
		if (!naturalFirst && capabilities != null && capabilities.canBreak()
				&& nearbyGoalDistance >= 1 && nearbyGoalDistance <= 3
				&& Math.abs(start.getY() - objective.getY()) <= 1) {
			Capabilities nearbyBreach = new Capabilities(
					false, false, false, true, capabilities.maxBreakTier(), false,
					0, Math.min(4, capabilities.maxBreaks()), 0,
					Math.min(capabilities.horizontalRadius(), nearbyGoalDistance + 1), 1,
					Math.min(capabilities.maxExpandedNodes(), 192),
					Math.min(capabilities.maxActions(), 12),
					capabilities.goalRangeSquared(), capabilities.goalVerticalRange());
			Optional<TerrainPlan> nearbyPlan = findPlanSinglePass(
					terrain, start, objective, nearbyBreach, forbidden,
					new PlannerWorkBudget(plannerSinglePassWorkLimit(nearbyBreach)),
					true, committedPillarBaseY);
			if (nearbyPlan.isPresent() && nearbyPlan.orElseThrow().reachesGoal()
					&& nearbyPlan.orElseThrow().actions().stream()
							.anyMatch(action -> action.type() == ActionType.BREAK)) {
				return nearbyPlan;
			}
		}
		int singlePassWorkLimit = plannerSinglePassWorkLimit(capabilities);

		if (naturalFirst
				&& terrain != null
				&& start != null
				&& objective != null
				&& capabilities != null
				&& hasMutationCapability(capabilities)) {
			// Search the position-only state space first. On irregular mountains a
			// capability-rich search can queue hundreds of virtual break/build overlays
			// before it reaches a longer safe contour. Natural traversal is both safer
			// and substantially cheaper to search, so terrain mutation is considered
			// only after this equally bounded pass fails.
			Capabilities naturalOnly = new Capabilities(
					false,
					false,
					false,
					false,
					BreakTier.NONE,
					false,
					0,
					0,
						capabilities.maxSafeDrop(),
						capabilities.horizontalRadius(),
						capabilities.verticalRange(),
						capabilities.maxExpandedNodes(),
						capabilities.maxActions(),
						capabilities.goalRangeSquared(),
						capabilities.goalVerticalRange());
				TerrainView naturalTerrain = terrain instanceof WorldTerrainView worldTerrain
						? new WorldTerrainView(worldTerrain.mob, naturalOnly, worldTerrain.targetSnapshot)
						: terrain;
			Optional<TerrainPlan> naturalPlan = findPlanSinglePass(
					naturalTerrain,
					start,
					objective,
					naturalOnly,
					forbidden,
					outerWork.slice(singlePassWorkLimit),
					false,
					committedPillarBaseY);
			if (naturalPlan.isPresent()) {
				return naturalPlan;
			}
		}

		if (terrain != null
				&& start != null
				&& objective != null
				&& capabilities != null
				&& objective.getY() <= start.getY()
				&& (capabilities.canBuildUp() || capabilities.canPillar())) {
			// Prefer the non-elevating state space when the objective is not above us.
			// Generating both a level bridge and an elevated step at every empty cell
			// creates 2^N virtual overlays on long winding gaps. If the flat pass cannot
			// produce a complete or independently verified staged route, the unchanged
			// full-capability pass below still handles climb-then-descend solutions.
			Capabilities levelFirst = new Capabilities(
					capabilities.canPlaceSupport(),
					false,
					false,
					capabilities.canBreak(),
					capabilities.maxBreakTier(),
					capabilities.canOpen(),
					capabilities.maxPlacements(),
					capabilities.maxBreaks(),
					capabilities.maxSafeDrop(),
					capabilities.horizontalRadius(),
					capabilities.verticalRange(),
					capabilities.maxExpandedNodes(),
					capabilities.maxActions(),
					capabilities.goalRangeSquared(),
					capabilities.goalVerticalRange());
			int levelWork = Math.max(0, outerWork.remaining() - singlePassWorkLimit);
			if (levelWork > 0) {
					Optional<TerrainPlan> levelPlan = findPlanSinglePass(
						terrain,
						start,
						objective,
						levelFirst,
							forbidden,
							outerWork.slice(Math.min(singlePassWorkLimit, levelWork)),
							!naturalFirst,
							committedPillarBaseY);
				if (levelPlan.isPresent()) {
					return levelPlan;
				}
			}
		}

		boolean[] foundNaturalGoal = new boolean[1];
		Optional<TerrainPlan> fullPlan = findPlanSinglePass(
				terrain,
				start,
				objective,
				capabilities,
				forbidden,
				outerWork.slice(Math.min(singlePassWorkLimit, outerWork.remaining())),
				!naturalFirst,
				foundNaturalGoal,
				committedPillarBaseY);
		if (fullPlan.isPresent() || foundNaturalGoal[0]
				|| terrain == null || start == null || objective == null || capabilities == null
				|| !capabilities.canPillar() || objective.getY() <= start.getY()
				|| !outerWork.hasRemaining()) {
			return fullPlan;
		}

		// A broad search can exhaust its state budget on cheaper horizontal
		// construction overlays before reaching a legal pillar. First spend a small
		// bounded slice on the actor's current column. This catches the live
		// directly-below-target dead zone (including breakable jungle clearance)
		// without letting cheap sideways nodes consume the retry.
		Capabilities directVertical = new Capabilities(
					false, false, true, capabilities.canBreak(), capabilities.maxBreakTier(), capabilities.canOpen(),
					capabilities.maxPlacements(), capabilities.maxBreaks(), capabilities.maxSafeDrop(),
					0, capabilities.verticalRange(),
					capabilities.maxExpandedNodes(), capabilities.maxActions(),
					capabilities.goalRangeSquared(), capabilities.goalVerticalRange());
		int directWorkLimit = Math.min(
				outerWork.remaining(),
				Math.max(32, saturatingMultiply(Math.max(1, capabilities.verticalRange()), 8)));
		if (directWorkLimit > 0) {
			Optional<TerrainPlan> directPlan = findPlanSinglePass(
					terrain, start, objective, directVertical, forbidden,
					outerWork.slice(directWorkLimit),
					!naturalFirst,
					committedPillarBaseY);
			if (directPlan.isPresent()) {
				return directPlan;
			}
		}

		if (!outerWork.hasRemaining()) {
			return Optional.empty();
		}

		// If the current column is blocked (for example, beneath the middle of an
		// open protected deck), preserve the historical wider exterior-pillar retry
		// using the rest of the same shared allowance. Clearance breaking remains
		// available here, but stairs/bridges stay disabled so this remains a focused
		// pillar fallback rather than a second general search.
		Capabilities verticalOnly = new Capabilities(
				false, false, true, capabilities.canBreak(), capabilities.maxBreakTier(), capabilities.canOpen(),
				capabilities.maxPlacements(), capabilities.maxBreaks(), capabilities.maxSafeDrop(),
				capabilities.horizontalRadius(), capabilities.verticalRange(),
				capabilities.maxExpandedNodes(), capabilities.maxActions(),
				capabilities.goalRangeSquared(), capabilities.goalVerticalRange());
		return findPlanSinglePass(
				terrain, start, objective, verticalOnly, forbidden,
				outerWork.slice(Math.min(singlePassWorkLimit, outerWork.remaining())),
				!naturalFirst,
				committedPillarBaseY);
	}

	/**
	 * A sub-block (exact-cell) goal is satisfiable only when a body can stand in the
	 * objective cell. A pursued player overhanging a canopy edge reports a block position
	 * whose floor may be neither solid nor constructible: a hanging vine cannot be replaced
	 * because removing it pops the vine suspended below it
	 * ({@link CrossedWorldModificationPolicy#canPlace} requires canBreak's attachment
	 * proof). Every pass then exhausts its budget without a goal or a provable staged
	 * continuation. Only in that structurally impossible case, also accept the four
	 * orthogonal stands at the objective's own height, which remain body-adjacent to it.
	 */
	private static Capabilities relaxUnoccupiableExactGoal(
			TerrainView terrain,
			BlockPos objective,
			Capabilities capabilities) {
		if (terrain == null || objective == null || capabilities == null
				|| capabilities.goalRangeSquared() >= 1.0D) {
			return capabilities;
		}
		BlockPos floorPos = objective.down();
		Cell floor = terrain.cell(floorPos);
		if (!floor.loaded() || floor.solid()) {
			return capabilities;
		}
		boolean construction = capabilities.canPlaceSupport()
				|| capabilities.canBuildUp()
				|| capabilities.canPillar();
		boolean constructible = construction
				&& !floor.hazardous()
				&& (floor.buildable() || capabilities.canPillar() && terrain.pillarBuildable(floorPos));
		if (constructible) {
			return capabilities;
		}
		return new Capabilities(
				capabilities.canPlaceSupport(),
				capabilities.canBuildUp(),
				capabilities.canPillar(),
				capabilities.canBreak(),
				capabilities.maxBreakTier(),
				capabilities.canOpen(),
				capabilities.maxPlacements(),
				capabilities.maxBreaks(),
				capabilities.maxSafeDrop(),
				capabilities.horizontalRadius(),
				capabilities.verticalRange(),
				capabilities.maxExpandedNodes(),
				capabilities.maxActions(),
				1.0D,
				0);
	}

	private static int plannerSinglePassWorkLimit(Capabilities capabilities) {
		if (capabilities == null) {
			return 0;
		}
		int search = Math.max(0, capabilities.maxExpandedNodes());
		int verification = Math.min(MAX_VERIFICATION_STEPS, Math.max(64, search));
		long total = (long) search + verification;
		return (int) Math.min(Integer.MAX_VALUE, Math.max(0L, total));
	}

	private static int saturatingMultiply(int value, int multiplier) {
		return (int) Math.min(Integer.MAX_VALUE, Math.max(0L, (long) value * multiplier));
	}

	/** Harder material costs more, so an equal route through softer material wins. */
	private static double breakCost(BreakTier tier) {
		return switch (tier) {
			case WEAK -> BREAK_WEAK_COST;
			case STRONG -> BREAK_STRONG_COST;
			default -> BREAK_MEDIUM_COST;
		};
	}

	private static boolean hasMutationCapability(Capabilities capabilities) {
		return capabilities.canPlaceSupport()
				|| capabilities.canBuildUp()
				|| capabilities.canPillar()
				|| capabilities.canBreak()
				|| capabilities.canOpen();
	}

	/**
	 * Finds a reversible route from a water origin to a verified dry stand. The
	 * search is deliberately independent of objective improvement: reaching the
	 * only shore can require swimming away from the target first.
	 */
	private static Optional<TerrainPlan> findWaterExitPlan(
			TerrainView terrain,
			BlockPos start,
			BlockPos objective,
			Capabilities capabilities,
			Set<TerrainActionKey> forbiddenActions,
			PlannerWorkBudget workBudget) {
		if (capabilities.maxExpandedNodes() <= 0
				|| capabilities.maxActions() <= 0
				|| workBudget == null
				|| !workBudget.hasRemaining()
				|| !isUsableWaterWaypoint(terrain, start)) {
			return Optional.empty();
		}

		// Escaping water is a bounded locomotion recovery, not a breach scan. Weak
		// archetypes must not become permanently stranded merely because their land
		// terrain radius is smaller than an otherwise safe nearby shore.
		int horizontalRadius = MAX_WATER_EXIT_RADIUS;
		int verticalRadius = MAX_WATER_EXIT_RADIUS;
		int nodeLimit = Math.min(
				MAX_WATER_EXIT_NODES,
				Math.max(1, capabilities.maxExpandedNodes() / 2));
		int actionLimit = Math.min(MAX_WATER_EXIT_ACTIONS, capabilities.maxActions());
		if (nodeLimit < 1 || actionLimit < 1) {
			return Optional.empty();
		}

		PriorityQueue<WaterSearchNode> open = new PriorityQueue<>(Comparator
				.comparingDouble((WaterSearchNode node) -> waterSearchPriority(node, start, objective))
				.thenComparingInt(WaterSearchNode::depth)
				// Preserve the declared UP/NORTH/SOUTH/WEST/EAST generation preference
				// while making equal-priority queue order explicit and JVM-independent.
				.thenComparingLong(WaterSearchNode::order)
				.thenComparingInt(node -> node.pos().getY())
				.thenComparingInt(node -> node.pos().getZ())
				.thenComparingInt(node -> node.pos().getX()));
		Map<Long, Integer> bestWaterDepth = new HashMap<>();
		long nextWaterOrder = 0L;
		WaterSearchNode root = new WaterSearchNode(start.toImmutable(), null, 0, nextWaterOrder++);
		open.add(root);
		bestWaterDepth.put(start.asLong(), 0);
		Map<Long, WaterExitCandidate> shoreCandidates = new HashMap<>();
		int expanded = 0;

		while (!open.isEmpty() && expanded < nodeLimit) {
			WaterSearchNode current = open.poll();
			if (current.depth() != bestWaterDepth.getOrDefault(current.pos().asLong(), Integer.MAX_VALUE)) {
				continue;
			}
			if (!workBudget.tryConsume()) {
				break;
			}
			expanded++;

			for (Direction horizontal : HORIZONTAL_DIRECTIONS) {
				for (int dy = -1; dy <= 2; dy++) {
					BlockPos shore = current.pos().offset(horizontal).add(0, dy, 0);
					if (!withinWaterExitBounds(start, shore, horizontalRadius, verticalRadius)
							|| current.depth() + 1 > actionLimit
							|| !isDryWaterExit(terrain, shore)
							|| !terrain.waterTransitionClear(current.pos(), shore)) {
						continue;
					}

					TerrainAction finalStep = waterExitAction(current.pos(), shore);
					if (forbiddenActions.contains(TerrainActionKey.of(finalStep))) {
						continue;
					}

					double shoreHeuristic = heuristic(shore, objective);
					double score = current.depth() + 1 + shoreHeuristic * 0.15D;
					WaterExitCandidate candidate = new WaterExitCandidate(
								current,
								shore.toImmutable(),
								score,
								shoreHeuristic);
					shoreCandidates.merge(
							shore.asLong(),
							candidate,
							(existing, replacement) -> replacement.score() < existing.score()
									? replacement
									: existing);
				}
			}
			if (current.depth() >= actionLimit) {
				continue;
			}

			for (Direction direction : WATER_EXIT_DIRECTIONS) {
				BlockPos next = current.pos().offset(direction);
				int nextDepth = current.depth() + 1;
				if (!withinWaterExitBounds(start, next, horizontalRadius, verticalRadius)
						|| nextDepth >= bestWaterDepth.getOrDefault(next.asLong(), Integer.MAX_VALUE)
						|| !isUsableWaterWaypoint(terrain, next)
						|| !terrain.waterTransitionClear(current.pos(), next)) {
					continue;
				}

				TerrainAction step = waterExitAction(current.pos(), next);
				if (forbiddenActions.contains(TerrainActionKey.of(step))) {
					continue;
				}

				bestWaterDepth.put(next.asLong(), nextDepth);
				open.add(new WaterSearchNode(next.toImmutable(), current, nextDepth, nextWaterOrder++));
			}
		}

		if (shoreCandidates.isEmpty()) {
			return Optional.empty();
		}

		List<WaterExitCandidate> rankedCandidates = shoreCandidates.values().stream()
				.sorted(Comparator.comparingDouble(WaterExitCandidate::score)
						.thenComparingDouble(WaterExitCandidate::shoreHeuristic)
						.thenComparingInt(CrossedTerrainPlanner::waterShoreDirectionRank)
						.thenComparingInt(CrossedTerrainPlanner::waterShoreRiseRank)
						.thenComparingInt(candidate -> candidate.shore().getY())
						.thenComparingInt(candidate -> candidate.shore().getZ())
						.thenComparingInt(candidate -> candidate.shore().getX()))
				.limit(MAX_WATER_EXIT_SHORE_CANDIDATES)
				.toList();
		int remainingNodes = capabilities.maxExpandedNodes() - expanded;
		int attempts = Math.min(rankedCandidates.size(), Math.max(0, remainingNodes));
		int nodesPerAttempt = attempts <= 0 ? 0 : Math.max(1, remainingNodes / attempts);
		TerrainPlan bestVerifiedContinuation = null;
		for (int index = 0; index < rankedCandidates.size(); index++) {
			WaterExitCandidate candidate = rankedCandidates.get(index);
			if (isDryGoal(terrain, candidate.shore(), objective, capabilities)) {
				return Optional.of(waterOnlyPlan(
						start,
						objective,
						candidate.shore(),
						buildWaterExitActions(start, candidate),
						workBudget.totalUsed(),
						true));
			}
			int remainingActions = capabilities.maxActions() - waterExitActionCount(candidate);
			if (index >= attempts || remainingActions <= 0) {
				continue;
			}

			Capabilities continuationCapabilities = new Capabilities(
					capabilities.canPlaceSupport(),
					capabilities.canBuildUp(),
					capabilities.canPillar(),
					capabilities.canBreak(),
					capabilities.maxBreakTier(),
					capabilities.canOpen(),
					capabilities.maxPlacements(),
					capabilities.maxBreaks(),
					capabilities.maxSafeDrop(),
					capabilities.horizontalRadius(),
					capabilities.verticalRange(),
					nodesPerAttempt,
					remainingActions,
					capabilities.goalRangeSquared(),
					capabilities.goalVerticalRange());
			int remainingAttemptSlots = Math.max(1, attempts - index);
			int fairSharedWork = Math.max(1, workBudget.remaining() / remainingAttemptSlots);
			int continuationWorkLimit = Math.min(
					saturatingMultiply(plannerSinglePassWorkLimit(continuationCapabilities), 2),
					fairSharedWork);
			PlannerWorkBudget continuationWork = workBudget.slice(continuationWorkLimit);
			if (!continuationWork.hasRemaining()) {
				break;
			}
			Optional<TerrainPlan> continuation = findPlan(
					terrain,
					candidate.shore(),
					objective,
					continuationCapabilities,
					forbiddenActions,
					continuationWork,
					true);
			if (continuation.isPresent()) {
				TerrainPlan dry = continuation.orElseThrow();
				List<TerrainAction> exitActions = buildWaterExitActions(start, candidate);
				List<TerrainAction> combined = new ArrayList<>(exitActions.size() + dry.actions().size());
				combined.addAll(exitActions);
				combined.addAll(dry.actions());
				TerrainPlan combinedPlan = new TerrainPlan(
						start.toImmutable(),
						objective.toImmutable(),
						dry.endpoint(),
						List.copyOf(combined),
						exitActions.size() + dry.cost(),
						workBudget.totalUsed(),
						dry.placements(),
						dry.breaks(),
						dry.reachesGoal());
				if (combinedPlan.reachesGoal()) {
					return Optional.of(combinedPlan);
				}
				if (bestVerifiedContinuation == null) {
					bestVerifiedContinuation = combinedPlan;
				}
			}
		}
		if (bestVerifiedContinuation != null) {
			return Optional.of(withReportedWork(bestVerifiedContinuation, workBudget.totalUsed()));
		}

		WaterExitCandidate fallback = rankedCandidates.get(0);
		return Optional.of(waterOnlyPlan(
				start,
				objective,
				fallback.shore(),
				buildWaterExitActions(start, fallback),
				workBudget.totalUsed(),
				false));
	}

	private static int waterExitActionCount(WaterExitCandidate candidate) {
		return candidate.parent().depth() + 1;
	}

	private static TerrainPlan withReportedWork(TerrainPlan plan, int workUsed) {
		return new TerrainPlan(
				plan.start(),
				plan.objective(),
				plan.endpoint(),
				plan.actions(),
				plan.cost(),
				workUsed,
				plan.placements(),
				plan.breaks(),
				plan.reachesGoal());
	}

	private static double waterSearchPriority(WaterSearchNode node, BlockPos start, BlockPos objective) {
		int rise = Math.max(0, node.pos().getY() - start.getY());
		return node.depth() * 0.35D + heuristic(node.pos(), objective) * 0.65D - rise * 0.4D;
	}

	private static int waterShoreDirectionRank(WaterExitCandidate candidate) {
		BlockPos source = candidate.parent().pos();
		BlockPos shore = candidate.shore();
		int dx = shore.getX() - source.getX();
		int dz = shore.getZ() - source.getZ();
		if (dz < 0) {
			return 0;
		}
		if (dz > 0) {
			return 1;
		}
		return dx < 0 ? 2 : 3;
	}

	private static int waterShoreRiseRank(WaterExitCandidate candidate) {
		return candidate.shore().getY() - candidate.parent().pos().getY() + 1;
	}

	private static List<TerrainAction> buildWaterExitActions(BlockPos start, WaterExitCandidate candidate) {
		List<BlockPos> waterWaypoints = new ArrayList<>();
		for (WaterSearchNode cursor = candidate.parent(); cursor.parent() != null; cursor = cursor.parent()) {
			waterWaypoints.add(cursor.pos());
		}
		Collections.reverse(waterWaypoints);
		List<TerrainAction> actions = new ArrayList<>(waterWaypoints.size() + 1);
		BlockPos source = start.toImmutable();
		for (BlockPos waypoint : waterWaypoints) {
			actions.add(waterExitAction(source, waypoint));
			source = waypoint;
		}
		actions.add(waterExitAction(source, candidate.shore()));
		return List.copyOf(actions);
	}

	private static TerrainPlan waterOnlyPlan(
			BlockPos start,
			BlockPos objective,
			BlockPos shore,
			List<TerrainAction> actions,
			int expanded,
			boolean reachesGoal) {
		return new TerrainPlan(
				start.toImmutable(),
				objective.toImmutable(),
				shore.toImmutable(),
				actions,
				actions.size(),
				expanded,
				0,
				0,
				reachesGoal);
	}

	private static TerrainAction waterExitAction(BlockPos source, BlockPos destination) {
		return new TerrainAction(
				ActionType.WATER_EXIT,
				destination.toImmutable(),
				source.toImmutable(),
				destination.toImmutable(),
				BreakTier.NONE);
	}

	private static boolean isUsableWaterWaypoint(TerrainView terrain, BlockPos pos) {
		return terrain.isWater(pos)
				&& !terrain.isLava(pos)
				&& terrain.cell(pos).loaded()
				&& terrain.waterBodyClear(pos)
				&& !terrain.waterExitOccupied(pos);
	}

	private static boolean isDryWaterExit(TerrainView terrain, BlockPos feet) {
		Cell feetCell = terrain.cell(feet);
		Cell headCell = terrain.cell(feet.up());
		Cell floorCell = terrain.cell(feet.down());
		return feetCell.loaded()
				&& headCell.loaded()
				&& floorCell.loaded()
				&& !terrain.hasFluid(feet)
				&& !terrain.hasFluid(feet.up())
				&& feetCell.passable()
				&& !feetCell.hazardous()
				&& headCell.passable()
				&& !headCell.hazardous()
				&& floorCell.solid()
				&& !floorCell.hazardous()
				&& terrain.bodyClear(feet)
				&& !terrain.waterExitOccupied(feet)
				&& !terrain.targetOccupies(feet);
	}

	private static boolean withinWaterExitBounds(
			BlockPos start,
			BlockPos pos,
			int horizontalRadius,
			int verticalRadius) {
		return Math.abs(pos.getX() - start.getX()) <= horizontalRadius
				&& Math.abs(pos.getY() - start.getY()) <= verticalRadius
				&& Math.abs(pos.getZ() - start.getZ()) <= horizontalRadius;
	}

	private static boolean isDryGoal(
			TerrainView terrain,
			BlockPos shore,
			BlockPos objective,
			Capabilities capabilities) {
		return isGoal(terrain, Node.start(shore, heuristic(shore, objective)), objective, capabilities);
	}

	/** A narrow, monotonically rising staircase along a real exterior face.
	 * Each proposed support is a normal PLACE_STEP/MOVE transition, with the
	 * original virtual geometry, occupancy, material and forbidden-action checks.
	 * The last rise is a natural step onto the wall itself. No speculative
	 * placement is returned unless the entire upper approach is certified. */
	private static Optional<TerrainPlan> findReusableFrontWallStaircase(
			TerrainView terrain, BlockPos start, BlockPos objective, BlockPos detourEnd,
			Capabilities caps, Set<TerrainActionKey> forbidden, PlannerWorkBudget work,
			Direction requiredFace, Direction requiredSide, boolean recertifyRaisedSource, java.util.UUID objectiveToken) {
		int rise = objective.getY() - start.getY();
		int steps = rise - 1;
		int horizon = Math.min(MAX_VERIFIED_HORIZONTAL_FRONTIER, caps.horizontalRadius() * 4);
		long dx = (long) objective.getX() - start.getX(), dz = (long) objective.getZ() - start.getZ();
		if (!caps.canBuildUp() || steps < 1 || rise > caps.verticalRange()
				|| steps > caps.horizontalRadius() || steps > caps.maxPlacements()
				|| 2 * steps + 1 > caps.maxActions() || exceedsManhattanHorizon(dx, dz, horizon)) {
			return Optional.empty();
		}
		Capabilities stair = new Capabilities(false, true, false, false, BreakTier.NONE, false,
				caps.maxPlacements(), 0, caps.maxSafeDrop(), caps.horizontalRadius(), caps.verticalRange(),
				caps.maxExpandedNodes(), caps.maxActions(), caps.goalRangeSquared(), caps.goalVerticalRange());
		// Fresh-stair lateral ranking must not reject the already selected side
		// from a real paid landing. The pinned face/side and full live crown
		// certificate below still decide whether the continuation is feasible.
		boolean pinnedPaidContinuation = requiredFace != null && requiredSide != null
				&& terrain instanceof WorldTerrainView paidView
				&& terrain.cell(start.down()).loaded()
				&& paidView.world.getBlockState(start.down()).isOf(Blocks.COBBLESTONE);
		Boolean reusableCrowdDemand = null;
		TerrainPlan firstProof = null;
		for (Direction face : HORIZONTAL_DIRECTIONS) {
			if (requiredFace != null && face != requiredFace
					|| (long) face.getOffsetX() * dx + (long) face.getOffsetZ() * dz <= 0
					|| !crossesFrontWallPlane(start, detourEnd, face)) { continue; }
			BlockPos wall = start.offset(face);
			if (!solidWallCell(terrain.cell(wall)) || !solidWallCell(terrain.cell(wall.up()))) { continue; }
			for (Direction side : sidesByLateralProgress(dx, dz)) {
				// A paid, physically supported side staircase may safely overrun the
				// player's lateral cell by at most two blocks, then return across
				// the real upper crown. The complete prefix/upper route is certified
				// below; continue backward only from a genuine built cobble landing.
				long sideProgress = (long) side.getOffsetX() * dx + (long) side.getOffsetZ() * dz;
				// A crowd can reuse a full, body-certified seven-rise stair even
				// when its last support overshoots the moving runner laterally
				// by three cells. This extra overrun still needs live co-pursuit
				// demand (or a real existing cobble stair) and a *complete*
				// upper approach; it never authorizes a partial placement.
				long minimumProgress = minimumSharedStairProgress(steps);
				boolean crowdGroundStair = false;
				// A ground-level stair is the only shape every crowd member can
				// later walk with vanilla navigation. When the moving runner is
				// laterally level with the crowd, a pillar fallback would leave a
				// two-high, unshareable entry. Live co-pursuit demand may therefore
				// accept any non-negative lateral progress for a fresh stair from
				// natural ground; the complete crown route is still proven below.
				if (sideProgress >= 0 && sideProgress < minimumProgress
						&& (requiredSide == null || recertifyRaisedSource && requiredFace == face && requiredSide == side)
						&& side.getAxis() != face.getAxis()
						&& isNaturalGroundStairStart(terrain, start)) {
					if (reusableCrowdDemand == null) {
						reusableCrowdDemand = terrain instanceof WorldTerrainView worldView
								&& hasNearbyNamedCoPursuer(worldView);
					}
					if (reusableCrowdDemand) {
						minimumProgress = 0L;
						crowdGroundStair = true;
					}
				}
				if (requiredSide != null && side != requiredSide || side.getAxis() == face.getAxis()
						|| sideProgress < minimumProgress && !pinnedPaidContinuation
						|| sideProgress <= 0 && !crowdGroundStair
								&& (!(terrain instanceof WorldTerrainView worldView)
								|| !terrain.cell(start.down()).loaded()
								|| !worldView.world.getBlockState(start.down()).isOf(Blocks.COBBLESTONE))) { continue; }
				if (sideProgress < steps) {
					// A two-cell lateral overrun costs extra material and travel compared
					// with the ordinary first pillar. Admit it for genuinely shared
					// pursuit, not an isolated actor's original claimed pillar.
					// Once a real cobblestone stair is already underneath us, finish
					// its safe certificate even if crewmates have since moved away.
					boolean onBuiltStair = terrain instanceof WorldTerrainView worldView
							&& terrain.cell(start.down()).loaded()
							&& worldView.world.getBlockState(start.down()).isOf(Blocks.COBBLESTONE);
					if (!onBuiltStair) {
						if (reusableCrowdDemand == null) {
							reusableCrowdDemand = terrain instanceof WorldTerrainView worldView
									&& hasNearbyNamedCoPursuer(worldView);
						}
						if (!reusableCrowdDemand) { continue; }
					}
				}
				Node top = Node.start(start, heuristic(start, objective));
				PriorityQueue<Node> queue = new PriorityQueue<>(Comparator.comparingDouble(Node::estimatedTotalCost));
				Map<StateKey, List<SearchLabel>> labels = new HashMap<>();
				SearchBudget generated = new SearchBudget(rise);
				boolean valid = true;
				for (int i = 0; i < steps; i++) {
					BlockPos next = top.feet().offset(side).up();
					// A short top-out return must not place a new block in the
					// headroom of an already-built stair. The builder can reach the
					// crown before this closure, but followers would be trapped by
					// their former landing's newly solid head cell. Only real loaded
					// cobblestone two below the proposed support is relevant.
					boolean realPaidStep = terrain instanceof WorldTerrainView paidView
							&& terrain.cell(next.down()).loaded()
							&& paidView.world.getBlockState(next.down()).isOf(Blocks.COBBLESTONE);
					BlockPos formerSupport = next.down(3);
					if (!realPaidStep && terrain instanceof WorldTerrainView worldView
							&& terrain.cell(formerSupport).loaded()
							&& isClearLoadedCell(terrain.cell(next.down(2)))
							&& worldView.world.getBlockState(formerSupport).isOf(Blocks.COBBLESTONE)) {
						valid = false;
						break;
					}
					// Support is alongside a solid, real wall, not a free-standing
					// floating zigzag; the staircase never reverses or overhangs itself.
					if (!work.tryConsume() || !solidWallCell(terrain.cell(next.offset(face).down()))
							|| !solidWallCell(terrain.cell(next.offset(face)))) { valid = false; break; }
					if (!work.tryConsume() || !addTransition(terrain, queue, labels, top, next, MoveKind.UP,
							objective, start, stair, forbidden, generated, Integer.MIN_VALUE, i == 0)) { valid = false; break; }
					top = queue.poll();
					// addTransition has proved the body, support and movement geometry.
					// A MOVE-only segment is valid here only for real loaded cobble.
					if (top == null || !isCertifiedFrontWallStairStep(top.incomingActions(), realPaidStep)) {
						valid = false; break;
					}
				}
				if (!valid || top == null || top.placements() == 0) { continue; }
				BlockPos entry = top.feet().offset(face).up();
				if (!work.tryConsume() || !solidWallCell(terrain.cell(entry.down()))
						|| !addTransition(terrain, queue, labels, top, entry, MoveKind.UP,
								objective, start, stair, forbidden, generated, Integer.MIN_VALUE, false)) { continue; }
				Node landing = queue.poll();
				if (landing == null || landing.incomingActions().size() != 1
						|| landing.incomingActions().getFirst().type() != ActionType.MOVE) { continue; }
				long tx = (long) objective.getX() - entry.getX(), tz = (long) objective.getZ() - entry.getZ();
				if (exceedsManhattanHorizon(tx, tz, horizon)) { continue; }
				boolean crownReached = false;
				crown: for (boolean xFirst : new boolean[] {true, false}) {
					BlockPos cursor = entry;
					if (isVirtualGoal(terrain, cursor, objective, caps, landing.placed(), landing.broken(), landing.opened())) {
						crownReached = true;
						break crown;
					}
					for (Direction direction : axisOrderedRoute(tx, tz, xFirst, horizon)) {
						if (!work.tryConsume()) { return completedStairFallback(firstProof, work); }
						BlockPos next = cursor.offset(direction);
						Cell feet = terrain.cell(next), head = terrain.cell(next.up());
						if (!solidWallCell(terrain.cell(next.down())) || !isClearLoadedCell(feet)
								|| !isClearLoadedCell(head) || terrain.occupied(next)
								|| !terrain.bodyClear(next, landing.placed(), landing.broken(), landing.opened())
								|| !terrain.landTransitionClear(cursor, next, landing.placed(), landing.broken(), landing.opened())
								|| isForbiddenAction(forbidden, ActionType.MOVE, next, cursor, next)) { break; }
						cursor = next;
						if (isVirtualGoal(terrain, cursor, objective, caps, landing.placed(), landing.broken(), landing.opened())) {
							crownReached = true;
							break crown;
						}
					}
				}
				if (!crownReached) { continue; }
				TerrainPlan candidate = reconstruct(landing, start, objective, work.totalUsed(), false);
				// Keep ordinary first-proof ranking and pinned continuation unchanged.
				// Only a fresh direct staircase at a live shared-route wait may spend
				// the remaining original stair slice on a different complete shape.
				if (firstProof == null) {
					if (objectiveToken == null || !(terrain instanceof WorldTerrainView view)
							|| !isDirectFrontWallStep(candidate)
							|| !CrossedTerrainCoordinator.shouldYieldToSharedRoute(view.mob, objective, objectiveToken)) {
						return Optional.of(candidate);
					}
					firstProof = candidate;
				}
				if (terrain instanceof WorldTerrainView view && isDirectFrontWallStep(candidate)) {
					TerrainAction action = candidate.actions().getFirst();
					if (CrossedTerrainCoordinator.independentCertifiedStairStep(view.mob,
							action.sourcePos(), action.blockPos(), action.standPos(), objective, objectiveToken)) {
						return Optional.of(candidate);
					}
				}
			}
		}
		return completedStairFallback(firstProof, work);
	}

	private static boolean isDirectFrontWallStep(TerrainPlan plan) {
		return !plan.actions().isEmpty() && plan.actions().getFirst().type() == ActionType.PLACE_STEP
				&& plan.start().equals(plan.actions().getFirst().sourcePos());
	}

	/** Failed alternate work does not change the original proof or grant authority. */
	private static Optional<TerrainPlan> completedStairFallback(TerrainPlan plan, PlannerWorkBudget work) {
		return plan == null ? Optional.empty() : Optional.of(new TerrainPlan(plan.start(), plan.objective(),
				plan.endpoint(), plan.actions(), plan.cost(), work.totalUsed(), plan.placements(),
				plan.breaks(), plan.reachesGoal()));
	}

	/** Only a newly paid rise or a MOVE over real existing cobble can certify a stair step. */
	static boolean isCertifiedFrontWallStairStep(List<TerrainAction> actions, boolean realPaidStep) {
		return actions != null && (actions.size() == 2
				&& actions.getFirst().type() == ActionType.PLACE_STEP && actions.getLast().type() == ActionType.MOVE
				|| realPaidStep && actions.size() == 1 && actions.getFirst().type() == ActionType.MOVE);
	}

	/** Lateral stair directions, the one advancing furthest toward the runner first. */
	static Direction[] sidesByLateralProgress(long dx, long dz) {
		Direction[] sides = HORIZONTAL_DIRECTIONS.clone();
		java.util.Arrays.sort(sides, Comparator.comparingLong(
				(Direction side) -> -((long) side.getOffsetX() * dx + (long) side.getOffsetZ() * dz)));
		return sides;
	}

	/** Natural (non-cobblestone) full support: a fresh stair, not a continuation. */
	private static boolean isNaturalGroundStairStart(TerrainView terrain, BlockPos start) {
		return terrain instanceof WorldTerrainView worldView
				&& terrain.cell(start.down()).loaded() && terrain.cell(start.down()).solid()
				&& !worldView.world.getBlockState(start.down()).isOf(Blocks.COBBLESTONE);
	}

	static long minimumSharedStairProgress(int steps) {
		// Preserve established two-cell overrun for short ascents. The only
		// new case is a 4+ support wall staircase with a complete crown proof.
		return steps >= 4 ? steps - 3L : steps - 2L;
	}

	private static boolean hasNearbyNamedCoPursuer(WorldTerrainView terrain) {
		if (!(terrain.mob instanceof NamedCrewCrossedEntity)
				|| terrain.targetSnapshot == null
				|| !(terrain.world instanceof ServerWorld world)) {
			return false;
		}
		// No cached decision: exact live same-target participants are checked
		// only for the narrow optional overrun, once per admitted search.
		return !world.getEntitiesByClass(NamedCrewCrossedEntity.class,
				terrain.mob.getBoundingBox().expand(8.0D, 8.0D, 8.0D),
				other -> other != terrain.mob && other.isAlive()
						&& other.getTarget() == terrain.targetSnapshot).isEmpty();
	}
	private static boolean solidWallCell(Cell cell) {
		return cell.loaded() && cell.solid() && !cell.hazardous() && !cell.openable();
	}

	/** A live target can step down just beyond a solid wall crown. Require a real
	 * one-block-high, body-clear crown and an adjacent supported endpoint before
	 * considering one additional paid vertical step. This never grants MOVE. */
	private static boolean hasSupportedHigherFrontWallCrown(TerrainView terrain,
			BlockPos start, BlockPos objective, BlockPos detourEnd, Capabilities caps, int targetRise) {
		if (targetRise < 1 || caps.goalVerticalRange() < 1
				|| targetRise + 1 > caps.verticalRange()
				|| targetRise + 1 > caps.maxPlacements()
				|| targetRise + 1 > caps.maxActions()) { return false; }
		long dx = (long) objective.getX() - start.getX();
		long dz = (long) objective.getZ() - start.getZ();
		for (Direction face : HORIZONTAL_DIRECTIONS) {
			if ((long) face.getOffsetX() * dx + (long) face.getOffsetZ() * dz <= 0
					|| !crossesFrontWallPlane(start, detourEnd, face)) { continue; }
			BlockPos blockedTargetHeightStep = start.offset(face).up(targetRise);
			BlockPos firstCrownStand = blockedTargetHeightStep.up();
			BlockPos adjacentCrownStand = objective.offset(face.getOpposite()).up();
			if (adjacentCrownStand.getSquaredDistance(objective) > 2.25D
					|| !solidWallCell(terrain.cell(blockedTargetHeightStep))
					|| !solidWallCell(terrain.cell(adjacentCrownStand.down()))
					|| !isClearLoadedCell(terrain.cell(firstCrownStand))
					|| !isClearLoadedCell(terrain.cell(firstCrownStand.up()))
					|| !isClearLoadedCell(terrain.cell(adjacentCrownStand))
					|| !isClearLoadedCell(terrain.cell(adjacentCrownStand.up()))
					|| terrain.occupied(firstCrownStand) || terrain.occupied(adjacentCrownStand)
					|| !terrain.bodyClear(firstCrownStand) || !terrain.bodyClear(adjacentCrownStand)) {
				continue;
			}
			return true;
		}
		return false;
	}

	private static Optional<TerrainPlan> findFrontWallTopOut(
			TerrainView terrain, BlockPos start, BlockPos objective, BlockPos detourEnd, Capabilities caps,
			Set<TerrainActionKey> forbidden, PlannerWorkBudget outerWork) {
		long dx = (long) objective.getX() - start.getX();
		long dz = (long) objective.getZ() - start.getZ();
		int targetRise = objective.getY() - start.getY();
		boolean higherCrown = hasSupportedHigherFrontWallCrown(
				terrain, start, objective, detourEnd, caps, targetRise);
		int rise = targetRise + (higherCrown ? 1 : 0);
		int horizon = Math.min(MAX_VERIFIED_HORIZONTAL_FRONTIER, caps.horizontalRadius() * 4);
		if (rise < 1 || rise > caps.verticalRange() || rise > caps.maxPlacements()
				|| rise > caps.maxActions()
				|| exceedsManhattanHorizon(dx, dz, horizon)) {
			return Optional.empty();
		}
		// This shortcut is specifically an exterior wall ascent, not a free-standing
		// tower. Every pillar and the landing are checked by the existing geometry.
		boolean besideWall = false;
		for (Direction direction : HORIZONTAL_DIRECTIONS) {
			BlockPos wall = start.offset(direction);
			Cell low = terrain.cell(wall);
			Cell high = terrain.cell(wall.up());
			if ((long) direction.getOffsetX() * dx + (long) direction.getOffsetZ() * dz > 0
					&& low.loaded() && low.solid() && !low.hazardous()
					&& (rise == 1 || high.loaded() && high.solid() && !high.hazardous())) {
				besideWall = true;
				break;
			}
		}
		Cell floor = terrain.cell(start.down());
		Cell feet = terrain.cell(start);
		Cell head = terrain.cell(start.up());
		if (!besideWall || !floor.loaded() || !floor.solid() || floor.hazardous()
				|| !feet.loaded() || !feet.passable() || feet.hazardous()
				|| !head.loaded() || !head.passable() || head.hazardous() || !terrain.bodyClear(start)) {
			return Optional.empty();
		}
		// The same bounded direct-vertical allowance used by the existing retry.
		PlannerWorkBudget work = outerWork.slice(Math.min(outerWork.remaining(),
				Math.max(32, saturatingMultiply(Math.max(1, caps.verticalRange()), 8))));
		Capabilities pillar = new Capabilities(false, false, true, false, BreakTier.NONE, false,
				caps.maxPlacements(), 0, caps.maxSafeDrop(), 0, caps.verticalRange(),
				caps.maxExpandedNodes(), caps.maxActions(), caps.goalRangeSquared(), caps.goalVerticalRange());
		Capabilities proofGoal = higherCrown
				? new Capabilities(caps.canPlaceSupport(), caps.canBuildUp(), caps.canPillar(), caps.canBreak(),
						caps.maxBreakTier(), caps.canOpen(), caps.maxPlacements(), caps.maxBreaks(),
						caps.maxSafeDrop(), caps.horizontalRadius(), caps.verticalRange(),
						caps.maxExpandedNodes(), caps.maxActions(), Math.max(2.25D, caps.goalRangeSquared()),
						caps.goalVerticalRange())
				: caps;
		Node top = Node.start(start, heuristic(start, objective));
		PriorityQueue<Node> queue = new PriorityQueue<>(Comparator.comparingDouble(Node::estimatedTotalCost));
		Map<StateKey, List<SearchLabel>> labels = new HashMap<>();
		SearchBudget generated = new SearchBudget(rise);
		for (int step = 0; step < rise; step++) {
			if (!work.tryConsume() || !addPillarTransition(terrain, queue, labels, top,
					objective, start, pillar, forbidden, generated)) { return Optional.empty(); }
			top = queue.poll();
			if (top == null) { return Optional.empty(); }
		}
		// Both axis orderings are deterministic witnesses. A route must walk on
		// real solid support from the pillar top all the way to a valid goal stand.
		Set<List<Direction>> routes = new LinkedHashSet<>(2);
		routes.add(axisOrderedRoute(dx, dz, true, horizon));
		routes.add(axisOrderedRoute(dx, dz, false, horizon));
		for (List<Direction> route : routes) {
			BlockPos cursor = top.feet();
			if (route.isEmpty()) { continue; }
			Direction first = route.get(0);
			if (!crossesFrontWallPlane(start, detourEnd, first)) { continue; }
			BlockPos face = start.offset(first);
			boolean fullFace = true;
			for (int y = 0; y < rise; y++) {
				if (!work.tryConsume()) { return Optional.empty(); }
				Cell wall = terrain.cell(face.up(y));
				if (!wall.loaded() || !wall.solid() || wall.hazardous() || wall.openable()) {
					fullFace = false;
					break;
				}
			}
			if (!fullFace) { continue; }
			for (Direction direction : route) {
				if (!work.tryConsume()) { return Optional.empty(); }
				BlockPos next = cursor.offset(direction);
				Cell nextFloor = terrain.cell(next.down());
				Cell nextFeet = terrain.cell(next);
				Cell nextHead = terrain.cell(next.up());
				if (!nextFloor.loaded() || !nextFloor.solid() || nextFloor.hazardous() || nextFloor.openable()
						|| !nextFeet.loaded() || !nextFeet.passable() || nextFeet.hazardous()
						|| !nextHead.loaded() || !nextHead.passable() || nextHead.hazardous()
						|| terrain.occupied(next) || !terrain.bodyClear(next, top.placed(), top.broken(), top.opened())
						|| !terrain.landTransitionClear(cursor, next, top.placed(), top.broken(), top.opened())
						|| isForbiddenAction(forbidden, ActionType.MOVE, next, cursor, next)) { break; }
				cursor = next;
				if (isVirtualGoal(terrain, cursor, objective, proofGoal,
						top.placed(), top.broken(), top.opened())) {
					return Optional.of(reconstruct(top, start, objective, outerWork.totalUsed(), false));
				}
			}
		}
		return Optional.empty();
	}

	/** Read-only natural crown proof for one actual completed stair exit.
	 * The caller holds the normal planner slot; both deterministic axis
	 * orderings share the original single-pass allowance. No virtual blocks,
	 * generated paths, mutations, or additional native probes. */
	static boolean certifyCompletedStairCrown(Crossed mob, BlockPos stand, BlockPos objective,
			double goalRangeSquared) {
		if (stand == null || objective == null || stand.getY() != objective.getY()) { return false; }
		Capabilities caps = new Capabilities(false, false, false, false, BreakTier.NONE, false,
				0, 0, mob.getMaximumPlannedDrop(), PressureSettings.getTerrainHorizontalPlanRadius(),
				PressureSettings.getTerrainVerticalPlanRange(), PressureSettings.getTerrainMaxExpandedNodes(),
				PressureSettings.getTerrainMaxActionsPerPlan(), Math.max(1.0D, goalRangeSquared), 1);
		int horizon = Math.min(MAX_VERIFIED_HORIZONTAL_FRONTIER, caps.horizontalRadius() * 4);
		long dx = (long) objective.getX() - stand.getX(), dz = (long) objective.getZ() - stand.getZ();
		if (exceedsManhattanHorizon(dx, dz, horizon)) { return false; }
		WorldTerrainView terrain = new WorldTerrainView(mob, caps);
		if (!terrain.isDiscreteStandValid(stand) || terrain.occupied(stand)) { return false; }
		PlannerWorkBudget work = new PlannerWorkBudget(plannerSinglePassWorkLimit(caps));
		for (boolean xFirst : new boolean[] {true, false}) {
			BlockPos cursor = stand;
			if (isVirtualGoal(terrain, cursor, objective, caps, Set.of(), Set.of(), Set.of())) { return true; }
			for (Direction direction : axisOrderedRoute(dx, dz, xFirst, horizon)) {
				if (!work.tryConsume()) { return false; }
				BlockPos next = cursor.offset(direction);
				if (!terrain.isDiscreteStandValid(next) || !solidWallCell(terrain.cell(next.down()))
						|| terrain.occupied(next) || !terrain.landTransitionClear(cursor, next,
							Set.of(), Set.of(), Set.of())) { break; }
				cursor = next;
				if (isVirtualGoal(terrain, cursor, objective, caps, Set.of(), Set.of(), Set.of())) { return true; }
			}
		}
		return false;
	}

	/** Read-only proof. Caller must hold a planner slot and separately admit fresh natural probes. */
	static Optional<TerrainPlan> certifyFrontWallTopOut(
			Crossed mob, BlockPos objective, BlockPos detourEnd, Set<TerrainActionKey> forbidden, double goalRangeSquared) {
		return certifyFrontWallTopOut(mob, objective, detourEnd, forbidden, goalRangeSquared, null, null);
	}

	/** When a face and side are supplied, recertify only that staircase at the
	 * actor's actual source. Never substitute a pillar or another approach. */
	static Optional<TerrainPlan> certifyFrontWallTopOut(
			Crossed mob, BlockPos objective, BlockPos detourEnd, Set<TerrainActionKey> forbidden,
			double goalRangeSquared, Direction requiredFace, Direction requiredSide) {
		return certifyFrontWallTopOut(mob, objective, detourEnd, forbidden, goalRangeSquared,
				requiredFace, requiredSide, false);
	}

	/** Only the arrived raised natural source may renew its pinned aligned crowd shape. */
	static Optional<TerrainPlan> certifyFrontWallTopOut(
			Crossed mob, BlockPos objective, BlockPos detourEnd, Set<TerrainActionKey> forbidden,
			double goalRangeSquared, Direction requiredFace, Direction requiredSide,
			boolean recertifyRaisedSource) {
		return certifyFrontWallTopOut(mob, objective, detourEnd, forbidden, goalRangeSquared,
				requiredFace, requiredSide, recertifyRaisedSource, null);
	}

	static Optional<TerrainPlan> certifyFrontWallTopOut(
			Crossed mob, BlockPos objective, BlockPos detourEnd, Set<TerrainActionKey> forbidden,
			double goalRangeSquared, Direction requiredFace, Direction requiredSide,
			boolean recertifyRaisedSource, java.util.UUID objectiveToken) {
		if (mob == null || objective == null || detourEnd == null || detourEnd.getY() >= objective.getY()
				|| !mob.isOnGround() || mob.isInFluid()
				|| mob.hasVehicle() || mob.getWorld().isClient()
				|| !PressureSettings.isTerrainTraversalEnabled()
				|| !CrossedWorldModificationPolicy.isMobWorldModificationAllowed(mob.getWorld())
				|| !mob.canPillarToReach()) {
			return Optional.empty();
		}
		int materials = Math.min(mob.getBuildBlocksAvailable(), PressureSettings.getTerrainMaxActionsPerPlan());
		Capabilities caps = new Capabilities(false, mob.canBuildToReach(), true, false, BreakTier.NONE, false,
				materials, 0, mob.getMaximumPlannedDrop(), PressureSettings.getTerrainHorizontalPlanRadius(),
				PressureSettings.getTerrainVerticalPlanRange(), PressureSettings.getTerrainMaxExpandedNodes(),
				PressureSettings.getTerrainMaxActionsPerPlan(), Math.max(1.0D, goalRangeSquared), 1);
		WorldTerrainView terrain = new WorldTerrainView(mob, caps);
		BlockPos start = mob.getBlockPos();
		if (!terrain.isDiscreteStandValid(start)) { return Optional.empty(); }
		PlannerWorkBudget work = new PlannerWorkBudget(plannerSinglePassWorkLimit(caps));
		Set<TerrainActionKey> blocked = forbidden == null ? Set.of() : Set.copyOf(forbidden);
		// Both stair candidates share the original allowance and leave the existing
		// pillar proof's allowance intact.
		int pillarAllowance = Math.max(32, saturatingMultiply(Math.max(1, caps.verticalRange()), 8));
		PlannerWorkBudget stairWork = work.slice(Math.min(pillarAllowance,
				Math.max(0, work.remaining() - pillarAllowance)));
		Optional<TerrainPlan> staircase = findReusableFrontWallStaircase(terrain, start, objective,
				detourEnd, caps, blocked, stairWork, requiredFace, requiredSide, recertifyRaisedSource,
				requiredFace == null && requiredSide == null && !recertifyRaisedSource ? objectiveToken : null);
		if (staircase.isPresent()) { return staircase; }
		if (requiredFace != null || requiredSide != null) { return Optional.empty(); }
		staircase = findAdjacentFrontWallStaircase(terrain, start, objective, detourEnd, caps, blocked, stairWork);
		if (staircase.isPresent()) { return staircase; }
		staircase = findRaisedFrontWallStaircase(terrain, start, objective, detourEnd, caps, blocked, stairWork);
		if (staircase.isPresent()) { return staircase; }
		return findFrontWallTopOut(terrain, start, objective, detourEnd, caps,
				blocked, work);
	}

	/** Cheap shape gate only: an existing one-rise apron may hide the real
	 * wall from a lower stand. The actual lower path must cross its plane. */
	static boolean hasRaisedFrontWallFace(ServerWorld world, BlockPos start, BlockPos objective,
			BlockPos detourEnd, Direction face) {
		if (objective.getY() - start.getY() < 3 || !crossesFrontWallPlane(start, objective, face)) {
			return false;
		}
		BlockPos source = start.offset(face).up();
		BlockPos wall = source.offset(face);
		if (!crossesFrontWallPlane(source, detourEnd, face)
				|| !crossesFrontWallPlane(source, objective, face)
				|| !world.isChunkLoaded(new ChunkPos(source).toLong())
				|| !world.isChunkLoaded(new ChunkPos(wall).toLong())) {
			return false;
		}
		return world.getBlockState(source.down()).isSolidBlock(world, source.down())
				&& !world.getBlockState(source.down()).isOf(Blocks.COBBLESTONE)
				&& world.getBlockState(source).isAir() && world.getBlockState(source.up()).isAir()
				&& world.getBlockState(wall).isSolidBlock(world, wall)
				&& world.getBlockState(wall.up()).isSolidBlock(world, wall.up());
	}

	/** Only a real cardinal natural rise, with no mutation during approach.
	 * All candidate and crown proof work shares the original stair allowance.
	 * The Goal independently admits a native source approach and recertifies
	 * the exact same action after real grounded arrival. */
	private static Optional<TerrainPlan> findRaisedFrontWallStaircase(
			WorldTerrainView terrain, BlockPos start, BlockPos objective, BlockPos detourEnd,
			Capabilities caps, Set<TerrainActionKey> forbidden, PlannerWorkBudget work) {
		if (!caps.canBuildUp() || !(terrain.world instanceof ServerWorld world)
				|| terrain.mob.hasPassengers() || objective.getY() - start.getY() > caps.verticalRange()
				|| !isNaturalGroundStairStart(terrain, start)) {
			return Optional.empty();
		}
		for (Direction face : HORIZONTAL_DIRECTIONS) {
			if (!hasRaisedFrontWallFace(world, start, objective, detourEnd, face)) { continue; }
			if (!work.tryConsume()) { return Optional.empty(); }
			BlockPos source = start.offset(face).up();
			if (!insideBounds(source, start, caps) || !terrain.isDiscreteStandValid(source)
					|| !isNaturalGroundStairStart(terrain, source) || terrain.occupied(source)
					|| !terrain.bodyClear(source)
					|| !terrain.landTransitionClear(start, source, Set.of(), Set.of(), Set.of())
					|| isForbiddenAction(forbidden, ActionType.MOVE, source, start, source)) { continue; }
			Optional<TerrainPlan> candidate = findReusableFrontWallStaircase(terrain, source, objective,
					detourEnd, caps, forbidden, work, face, null, false, null);
			if (candidate.isEmpty()) { continue; }
			TerrainPlan stair = candidate.get();
			if (stair.actions().size() + 1 > caps.maxActions()
					|| stair.actions().stream().anyMatch(action -> !insideBounds(action.sourcePos(), start, caps)
							|| !insideBounds(action.standPos(), start, caps))) { continue; }
			List<TerrainAction> actions = new ArrayList<>(stair.actions().size() + 1);
			actions.add(new TerrainAction(ActionType.MOVE, source, start, source, BreakTier.NONE));
			actions.addAll(stair.actions());
			return Optional.of(new TerrainPlan(start, objective, stair.endpoint(), List.copyOf(actions),
					stair.cost() + STEP_UP_COST, work.totalUsed(), stair.placements(), stair.breaks(), stair.reachesGoal()));
		}
		return Optional.empty();
	}

	/** One upstream floor cell only, when another real body obstructs the
	 * second support of the otherwise relevant direct wall staircase. */
	private static Optional<TerrainPlan> findAdjacentFrontWallStaircase(
			WorldTerrainView terrain, BlockPos start, BlockPos objective, BlockPos detourEnd,
			Capabilities caps, Set<TerrainActionKey> forbidden, PlannerWorkBudget work) {
		int steps = objective.getY() - start.getY() - 1;
		if (!caps.canBuildUp() || steps < 2 || 2 * steps + 2 > caps.maxActions()
				|| !(terrain.world instanceof ServerWorld world) || terrain.mob.hasPassengers()) {
			return Optional.empty();
		}
		long dx = (long) objective.getX() - start.getX(), dz = (long) objective.getZ() - start.getZ();
		for (Direction face : HORIZONTAL_DIRECTIONS) {
			if ((long) face.getOffsetX() * dx + (long) face.getOffsetZ() * dz <= 0
					|| !crossesFrontWallPlane(start, detourEnd, face)
					|| !solidWallCell(terrain.cell(start.offset(face)))
					|| !solidWallCell(terrain.cell(start.offset(face).up()))) { continue; }
			for (Direction side : HORIZONTAL_DIRECTIONS) {
				if (side.getAxis() == face.getAxis()
						|| (long) side.getOffsetX() * dx + (long) side.getOffsetZ() * dz < steps) { continue; }
				if (!work.tryConsume()) { return Optional.empty(); }
				BlockPos second = start.offset(side, 2).up();
				if (!terrain.isLoaded(second) || !CrossedWorldModificationPolicy.canPlaceAfterActorMoves(
						world, second, Blocks.COBBLESTONE.getDefaultState(), terrain.mob)
						|| world.doesNotIntersectEntities(terrain.mob, VoxelShapes.cuboid(new Box(second)))) { continue; }
				BlockPos source = start.offset(side.getOpposite());
				if (!terrain.isDiscreteStandValid(source) || terrain.occupied(source)
						|| !terrain.landTransitionClear(start, source, Set.of(), Set.of(), Set.of())
						|| isForbiddenAction(forbidden, ActionType.MOVE, source, start, source)
						|| !canApproachAdjacentStairSource(terrain.mob, source)) { continue; }
				Optional<TerrainPlan> candidate = findReusableFrontWallStaircase(terrain, source, objective,
						detourEnd, caps, forbidden, work, face, side, false, null);
				if (candidate.isEmpty()) { continue; }
				TerrainPlan stair = candidate.get();
				List<TerrainAction> actions = new ArrayList<>(stair.actions().size() + 1);
				actions.add(new TerrainAction(ActionType.MOVE, source, start, source, BreakTier.NONE));
				actions.addAll(stair.actions());
				return Optional.of(new TerrainPlan(start, objective, stair.endpoint(), List.copyOf(actions),
						stair.cost() + WALK_COST, work.totalUsed(), stair.placements(), stair.breaks(), stair.reachesGoal()));
			}
		}
		return Optional.empty();
	}

	private static boolean canApproachAdjacentStairSource(Crossed mob, BlockPos source) {
		BlockPos current = mob.getBlockPos();
		if (!(mob.getWorld() instanceof ServerWorld world) || !mob.isOnGround() || mob.isInFluid()
				|| mob.hasVehicle() || mob.hasPassengers() || current.getY() != source.getY()
				|| Math.abs(current.getX() - source.getX()) + Math.abs(current.getZ() - source.getZ()) != 1
				|| !world.isChunkLoaded(new ChunkPos(current).toLong())
				|| !world.isChunkLoaded(new ChunkPos(source).toLong())
				|| Math.abs(mob.getY() - current.getY()) > 0.05D
				|| CrossedTerrainGeometry.findStandY(world, current, mob.getWidth()) != current.getY()
				|| CrossedTerrainGeometry.findStandY(world, source, mob.getWidth()) != source.getY()) { return false; }
		Box body = mob.getBoundingBox();
		double dx = source.getX() + 0.5D - mob.getX(), dz = source.getZ() + 0.5D - mob.getZ();
		return !world.getBlockCollisions(mob, body.contract(0.01D).stretch(dx, 0.0D, dz)).iterator().hasNext();
	}

	/** A lower detour must actually go past the face, not just end along it. */
	static boolean crossesFrontWallPlane(BlockPos source, BlockPos end, Direction face) {
		return source != null && end != null && face.getAxis().isHorizontal()
				&& ((long) end.getX() - source.getX()) * face.getOffsetX()
					+ ((long) end.getZ() - source.getZ()) * face.getOffsetZ() > 0;
	}

	/** Live proof that an adjacent full support is blocked only by the builder,
	 * and that the builder can physically center on its original grounded stand. */
	static boolean canCenterForAdjacentStepSupport(Crossed mob, BlockPos source, BlockPos support) {
		if (!(mob.getWorld() instanceof ServerWorld world)
				|| !mob.isOnGround() || mob.isInFluid() || mob.hasVehicle() || mob.hasPassengers()
				|| !source.equals(mob.getBlockPos()) || source.getY() != support.getY()
				|| Math.abs(source.getX() - support.getX()) + Math.abs(source.getZ() - support.getZ()) != 1
				|| !world.isChunkLoaded(new ChunkPos(source).toLong())
				|| !world.isChunkLoaded(new ChunkPos(support).toLong())
				|| Math.abs(mob.getY() - source.getY()) > 0.05D
				|| CrossedTerrainGeometry.findStandY(world, source, mob.getWidth()) != source.getY()) {
			return false;
		}
		Box block = new Box(support);
		Box body = mob.getBoundingBox();
		double dx = source.getX() + 0.5D - mob.getX();
		double dz = source.getZ() + 0.5D - mob.getZ();
		if (!body.intersects(block) || body.offset(dx, 0.0D, dz).intersects(block)
				|| world.getBlockCollisions(mob, body.contract(0.01D).stretch(dx, 0.0D, dz)).iterator().hasNext()) {
			return false;
		}
		// The ordinary full placement check still runs after the actor moves.
		// This collision proof excludes only the builder, never another Named.
		return world.doesNotIntersectEntities(mob, VoxelShapes.cuboid(block))
				&& CrossedWorldModificationPolicy.canPlaceAfterActorMoves(
						world, support, Blocks.COBBLESTONE.getDefaultState(), mob);
	}

	private static Optional<TerrainPlan> findPlanSinglePass(
			TerrainView terrain,
			BlockPos start,
			BlockPos objective,
			Capabilities capabilities,
			Set<TerrainActionKey> forbiddenActions,
			PlannerWorkBudget workBudget,
			boolean requireMutation) {
		return findPlanSinglePass(terrain, start, objective, capabilities, forbiddenActions,
				workBudget, requireMutation, null, Integer.MIN_VALUE);
	}

	private static Optional<TerrainPlan> findPlanSinglePass(
			TerrainView terrain,
			BlockPos start,
			BlockPos objective,
			Capabilities capabilities,
			Set<TerrainActionKey> forbiddenActions,
			PlannerWorkBudget workBudget,
			boolean requireMutation,
			int committedPillarBaseY) {
		return findPlanSinglePass(terrain, start, objective, capabilities, forbiddenActions,
				workBudget, requireMutation, null, committedPillarBaseY);
	}

	private static Optional<TerrainPlan> findPlanSinglePass(
			TerrainView terrain,
			BlockPos start,
			BlockPos objective,
			Capabilities capabilities,
			Set<TerrainActionKey> forbiddenActions,
			PlannerWorkBudget workBudget,
			boolean requireMutation,
			boolean[] foundNaturalGoal) {
		return findPlanSinglePass(
				terrain,
				start,
				objective,
				capabilities,
				forbiddenActions,
				workBudget,
				requireMutation,
				foundNaturalGoal,
				Integer.MIN_VALUE);
	}

	private static Optional<TerrainPlan> findPlanSinglePass(
			TerrainView terrain,
			BlockPos start,
			BlockPos objective,
			Capabilities capabilities,
			Set<TerrainActionKey> forbiddenActions,
			PlannerWorkBudget workBudget,
			boolean requireMutation,
			boolean[] foundNaturalGoal,
			int committedPillarBaseY) {
		if (terrain == null || start == null || objective == null || capabilities == null
				|| capabilities.maxExpandedNodes() <= 0 || capabilities.maxActions() <= 0
				|| workBudget == null || !workBudget.hasRemaining()) {
		debugSearchFailure(terrain, "invalid-input start={} objective={}", start, objective);
			return Optional.empty();
		}

		Cell startFeet = terrain.cell(start);
		Cell startHead = terrain.cell(start.up());
		Cell startFloor = terrain.cell(start.down());

		if (!startFeet.loaded() || !startHead.loaded() || !startFloor.loaded()
				|| !startFeet.passable() || startFeet.hazardous()
				|| !startHead.passable() || startHead.hazardous()
				|| !startFloor.solid() || startFloor.hazardous()
				|| !terrain.bodyClear(start)) {
			debugSearchFailure(
					terrain,
					"invalid-start start={} feet={} head={} floor={} bodyClear={}",
					start,
					startFeet,
					startHead,
					startFloor,
					terrain.bodyClear(start));
			return Optional.empty();
		}

		int inheritedPillarBaseY = committedPillarBaseY < start.getY()
				? committedPillarBaseY
				: Integer.MIN_VALUE;
		double initialHeuristic = heuristic(start, objective);
		Node startNode = Node.start(start, initialHeuristic);
		PriorityQueue<Node> open = new PriorityQueue<>(Comparator
				.comparingDouble(Node::estimatedTotalCost)
				.thenComparingDouble(Node::heuristic)
				.thenComparingInt(Node::depth));
		Map<StateKey, List<SearchLabel>> bestLabels = new HashMap<>();
		open.add(startNode);
		bestLabels.put(stateKey(startNode), new ArrayList<>(List.of(new SearchLabel(0.0D, 0))));
		PriorityQueue<Node> fallbackCandidates = new PriorityQueue<>(
				MAX_FALLBACK_CANDIDATES + 1,
				Comparator.comparingDouble(Node::heuristic)
						.thenComparingDouble(Node::cost)
						.reversed());
		PriorityQueue<Node> naturalFrontierCandidates = new PriorityQueue<>(
				MAX_NATURAL_FRONTIER_CANDIDATES + 1,
				Comparator.comparingDouble(Node::estimatedTotalCost)
						.thenComparingDouble(Node::cost)
						.reversed());
		int generatedLimit = (int) Math.min(
				Integer.MAX_VALUE,
				Math.max(1L, (long) capabilities.maxExpandedNodes() * GENERATED_STATE_MULTIPLIER));
		SearchBudget generationBudget = new SearchBudget(Math.max(0, generatedLimit - 1));
		int expanded = 0;

		while (!open.isEmpty() && expanded < capabilities.maxExpandedNodes()) {
			Node current = open.poll();
			List<SearchLabel> currentLabels = bestLabels.get(stateKey(current));

			if (!containsLabel(currentLabels, current.cost(), current.depth())) {
				continue;
			}
			if (!workBudget.tryConsume()) {
				break;
			}

			expanded++;

				if (current.depth() > 0 && isGoal(terrain, current, objective, capabilities)) {
					if (requireMutation && !nodeModifiesWorld(current)) {
					// Exact V2 planning must not turn a complete natural route into an
					// excuse to search for an unnecessary mutation. Traversal/vanilla
						// retains ordinary MOVE authority, so a natural goal retires this
						// exact terrain request instead.
						if (foundNaturalGoal != null) {
							foundNaturalGoal[0] = true;
						}
						return Optional.empty();
				}
				TerrainPlan plan = reconstruct(current, start, objective, workBudget.totalUsed(), true);

				if (!plan.actions().isEmpty() && plan.actions().size() <= capabilities.maxActions()) {
					return Optional.of(plan);
				}
			}

			rememberFallbackCandidate(
					fallbackCandidates,
					current,
					initialHeuristic,
					start,
					objective,
					capabilities);
			rememberNaturalFrontierCandidate(
					naturalFrontierCandidates,
					current,
					start,
					capabilities);

			if (current.depth() >= capabilities.maxActions()) {
				continue;
			}

				int directionOrder = orderedDirectionOrder(current.feet(), objective);
				for (int directionIndex = 0; directionIndex < HORIZONTAL_DIRECTIONS.length; directionIndex++) {
					Direction direction = orderedDirectionAt(directionOrder, directionIndex);
					BlockPos horizontal = current.feet().offset(direction);
					addTransition(terrain, open, bestLabels, current, horizontal, MoveKind.LEVEL, objective, start, capabilities, forbiddenActions, generationBudget, inheritedPillarBaseY, false);
					addTransition(terrain, open, bestLabels, current, horizontal.up(), MoveKind.UP, objective, start, capabilities, forbiddenActions, generationBudget, inheritedPillarBaseY, false);

				int maximumDrop = Math.min(Math.max(0, capabilities.maxSafeDrop()), Math.max(0, capabilities.verticalRange()));

				for (int drop = 1; drop <= maximumDrop; drop++) {
					BlockPos lower = horizontal.down(drop);
					// Consider every safe landing. Stopping at the first syntactically valid
					// drop made builders place an unnecessary one-block-lower ledge instead
					// of noticing natural ground two or three blocks below it.
						addTransition(terrain, open, bestLabels, current, lower, MoveKind.DOWN, objective, start, capabilities, forbiddenActions, generationBudget, inheritedPillarBaseY, false);
				}
			}

			addOpenAndDropTransitions(
					terrain,
					open,
					bestLabels,
					current,
					objective,
					start,
					capabilities,
					forbiddenActions,
					generationBudget);
			addPillarTransition(terrain, open, bestLabels, current, objective, start, capabilities, forbiddenActions, generationBudget);
		}

		Node bestFallback = null;
		VerificationBudget verificationBudget = new VerificationBudget(workBudget, Math.min(
				MAX_VERIFICATION_STEPS,
				Math.max(64, capabilities.maxExpandedNodes())));
		List<FallbackMetadata> orderedFallbacks = new ArrayList<>(fallbackCandidates.size());
		for (Node candidate : fallbackCandidates) {
			orderedFallbacks.add(fallbackMetadata(candidate));
		}
		orderedFallbacks.sort(Comparator
				.comparingDouble((FallbackMetadata candidate) -> candidate.node().heuristic())
				.thenComparingDouble(candidate -> candidate.node().cost())
				.thenComparingLong(candidate -> candidate.node().feet().asLong()));
		orderedFallbacks = fairFallbackVerificationOrder(orderedFallbacks);
		int excavationVerificationAttempts = 0;
		int constructedVerificationCandidates = 0;
		Set<ConstructionBranchKey> unseenConstructionBranches = new HashSet<>();
		for (FallbackMetadata metadata : orderedFallbacks) {
			Node candidate = metadata.node();
			if (requireMutation && !nodeModifiesWorld(candidate)) {
				continue;
			}
			if (!candidate.placed().isEmpty()) {
				constructedVerificationCandidates++;
			}
			ConstructionBranchKey branch = metadata.branch();
			if (branch != null) {
				unseenConstructionBranches.add(branch);
			}
		}
			for (FallbackMetadata metadata : orderedFallbacks) {
				Node candidate = metadata.node();
				if (requireMutation && !nodeModifiesWorld(candidate)) {
					continue;
				}
				boolean mayNeedExcavationProof = candidate.placed().isEmpty()
					&& (!candidate.broken().isEmpty() || !candidate.opened().isEmpty());
			boolean allowExcavationProof = mayNeedExcavationProof
					&& excavationVerificationAttempts++ < MAX_EXCAVATION_VERIFICATION_CANDIDATES;
			ConstructionBranchKey branch = metadata.branch();
			boolean firstCandidateForBranch = branch != null
					&& unseenConstructionBranches.contains(branch);
			int constructedAttemptLimit = fairConstructedVerificationAttemptLimit(
					verificationBudget,
					firstCandidateForBranch
							? unseenConstructionBranches.size()
							: constructedVerificationCandidates);
			boolean usefulFallback = isUsefulFallback(
					terrain,
					metadata,
					initialHeuristic,
					objective,
					capabilities,
					allowExcavationProof,
					forbiddenActions,
					verificationBudget,
					constructedAttemptLimit);
			if (usefulFallback
					&& (bestFallback == null || isBetterFallback(candidate, bestFallback, objective))) {
				bestFallback = candidate;
			}
			if (!candidate.placed().isEmpty()) {
				constructedVerificationCandidates--;
				if (firstCandidateForBranch) {
					unseenConstructionBranches.remove(branch);
				}
			}
		}

		if (!requireMutation && bestFallback == null && verificationBudget.hasRemaining()) {
			Optional<VerifiedNaturalFallback> verifiedNaturalFallback = findVerifiedNaturalFallback(
					terrain,
					start,
					objective,
					initialHeuristic,
					capabilities,
					forbiddenActions,
					naturalFrontierCandidates,
					verificationBudget);
			if (verifiedNaturalFallback.isPresent()) {
				VerifiedNaturalFallback verified = verifiedNaturalFallback.orElseThrow();
				bestFallback = verified.node();
			}
		}

		if (bestFallback == null) {
			debugSearchFailure(
					terrain,
					"no-fallback start={} objective={} expanded={}/{} open={} candidates={} naturalFrontiers={} verified={}",
					start,
					objective,
					expanded,
					capabilities.maxExpandedNodes(),
					open.size(),
					fallbackCandidates.size(),
					naturalFrontierCandidates.size(),
					verificationBudget.used());
			return Optional.empty();
		}

		TerrainPlan fallback = reconstruct(
				bestFallback,
				start,
				objective,
				workBudget.totalUsed(),
				isGoal(terrain, bestFallback, objective, capabilities));
		return fallback.actions().isEmpty() || fallback.actions().size() > capabilities.maxActions()
				? Optional.empty()
				: Optional.of(fallback);
	}

	/** Feet Y where the node's run of consecutive PILLAR_UP supports began; MIN_VALUE if none. */
		private static int pillarBaseY(Node node, int inheritedPillarBaseY) {
			int base = Integer.MIN_VALUE;
			Node cursor = node;
			for (; cursor != null && cursor.parent() != null; cursor = cursor.parent()) {
				if (!cursor.incomingActions().isEmpty()
						&& cursor.incomingActions().get(cursor.incomingActions().size() - 1).type() == ActionType.PILLAR_UP) {
					base = cursor.parent().feet().getY();
					continue;
				}
				if (inheritedPillarBaseY != Integer.MIN_VALUE
						&& cursor.feet().getY() < cursor.parent().feet().getY()) {
					// A downward step from the committed top has not established a new
					// route yet. Keep the inherited floor through consecutive descent so
					// two smaller drops cannot bypass the single-drop base guard.
					continue;
				}
				break;
			}
			// A fresh exact replan after a real completed pillar has no virtual parent
			// chain. While the new branch remains a consecutive pillar/down run, inherit
			// the committed base supplied by traversal. A level or upward departure leaves
			// cursor above the root, so ordinary up-over/down routes immediately regain
			// normal descent freedom.
		if (cursor != null && cursor.parent() == null && inheritedPillarBaseY != Integer.MIN_VALUE) {
			return base == Integer.MIN_VALUE ? inheritedPillarBaseY : Math.min(base, inheritedPillarBaseY);
		}
		return base;
	}

	private static boolean nodeModifiesWorld(Node node) {
		return node != null
				&& (!node.placed().isEmpty() || !node.broken().isEmpty() || !node.opened().isEmpty());
	}

	private static void debugSearchFailure(TerrainView terrain, String message, Object... args) {
		if (!(terrain instanceof WorldTerrainView worldTerrain)
				|| !PressureSettings.isDebugLoggingEnabled()
				|| !worldTerrain.mob.getCommandTags().contains(TERRAIN_DEBUG_COMMAND_TAG)) {
			return;
		}

		CrossedNomad.LOGGER.info("[TerrainPlannerDebug] mob={} id={} uuid={} tags={} " + message,
					prependDebugArguments(worldTerrain.mob, args));
	}

	private static Object[] prependDebugArguments(Crossed mob, Object[] args) {
		Object[] result = new Object[4 + args.length];
		result[0] = mob.getType().getUntranslatedName();
		result[1] = mob.getId();
		result[2] = mob.getUuid();
		result[3] = mob.getCommandTags().stream().sorted().toList();
		System.arraycopy(args, 0, result, 4, args.length);
		return result;
	}

	private static int fairConstructedVerificationAttemptLimit(
			VerificationBudget shared,
			int candidatesRemaining) {
		if (shared == null || !shared.hasRemaining() || candidatesRemaining <= 0) {
			return 0;
		}

		// Reserve a real slice for every remaining construction frontier. A minimum
		// of sixteen expansions still proves ordinary narrow bridges/stairs, while a
		// smaller candidate set automatically receives a larger share. Unused steps
		// remain in the shared allowance for the next candidate.
		int fairShare = (shared.remaining() + candidatesRemaining - 1) / candidatesRemaining;
		return Math.min(shared.remaining(), Math.max(16, fairShare));
	}

	private static List<FallbackMetadata> fairFallbackVerificationOrder(List<FallbackMetadata> ordered) {
		Map<ConstructionBranchKey, List<FallbackMetadata>> constructedByBranch = new LinkedHashMap<>();
		List<FallbackMetadata> nonConstructed = new ArrayList<>();
		for (FallbackMetadata candidate : ordered) {
			ConstructionBranchKey branch = candidate.branch();
			if (branch == null) {
				nonConstructed.add(candidate);
			} else {
				constructedByBranch.computeIfAbsent(branch, ignored -> new ArrayList<>()).add(candidate);
			}
		}
		for (Map.Entry<ConstructionBranchKey, List<FallbackMetadata>> entry : constructedByBranch.entrySet()) {
			entry.getValue().sort(Comparator
					.comparingInt(CrossedTerrainPlanner::constructionBranchProgress)
					.reversed()
					.thenComparingDouble(candidate -> candidate.node().heuristic())
					.thenComparingDouble(candidate -> candidate.node().cost()));
		}

		List<FallbackMetadata> result = new ArrayList<>(ordered.size());
		int round = 0;
		boolean added;
		do {
			added = false;
			for (List<FallbackMetadata> branch : constructedByBranch.values()) {
				if (round < branch.size()) {
					result.add(branch.get(round));
					added = true;
				}
			}
			round++;
		} while (added);
		result.addAll(nonConstructed);
		return result;
	}

	private static int constructionBranchProgress(FallbackMetadata candidate) {
		ConstructionBranchKey branch = candidate.branch();
		BlockPos root = candidate.rootFeet();
		BlockPos feet = candidate.node().feet();
		int directionX = Integer.signum(branch.firstStand().getX() - root.getX());
		int directionY = Integer.signum(branch.firstStand().getY() - root.getY());
		int directionZ = Integer.signum(branch.firstStand().getZ() - root.getZ());
		return (feet.getX() - root.getX()) * directionX
				+ (feet.getY() - root.getY()) * directionY
				+ (feet.getZ() - root.getZ()) * directionZ;
	}

	private static FallbackMetadata fallbackMetadata(Node node) {
		ActionType branchType = null;
		BlockPos branchStand = null;
		boolean containsPillar = false;
		boolean containsBridge = false;
		boolean containsStep = false;
		boolean staticTerrainChange = false;
		boolean staticDestructiveWork = false;
		List<BlockPos> conditionalOpenAndDropBlocks = null;
		Node cursor = node;
		while (cursor.parent() != null) {
			List<TerrainAction> incoming = cursor.incomingActions();
			for (int index = incoming.size() - 1; index >= 0; index--) {
				TerrainAction action = incoming.get(index);
				switch (action.type()) {
					case PLACE_BRIDGE -> {
						containsBridge = true;
						staticTerrainChange = true;
						branchType = action.type();
						branchStand = action.standPos();
					}
					case PLACE_STEP -> {
						containsStep = true;
						staticTerrainChange = true;
						branchType = action.type();
						branchStand = action.standPos();
					}
					case PILLAR_UP -> {
						containsPillar = true;
						staticTerrainChange = true;
						branchType = action.type();
						branchStand = action.standPos();
					}
					case BREAK, OPEN -> {
						staticTerrainChange = true;
						staticDestructiveWork = true;
					}
					case OPEN_AND_DROP -> {
						if (conditionalOpenAndDropBlocks == null) {
							conditionalOpenAndDropBlocks = new ArrayList<>();
						}
						conditionalOpenAndDropBlocks.add(action.blockPos());
					}
					default -> { }
				}
			}
			cursor = cursor.parent();
		}
		// BREAK/OPEN already make both old anyMatch predicates true, so conditional
		// OPEN_AND_DROP block-state checks cannot affect either result in that case.
		List<BlockPos> conditionalOpenAndDrops = staticDestructiveWork || conditionalOpenAndDropBlocks == null
				? List.of()
				: List.copyOf(conditionalOpenAndDropBlocks);
		ConstructionBranchKey branch = branchType == null ? null : new ConstructionBranchKey(branchType, branchStand);
		return new FallbackMetadata(
				node,
				branch,
				cursor.feet(),
				containsPillar,
				containsBridge,
				containsStep,
				staticTerrainChange,
				staticDestructiveWork,
				conditionalOpenAndDrops);
	}

	private static boolean addTransition(
			TerrainView terrain,
			PriorityQueue<Node> open,
			Map<StateKey, List<SearchLabel>> bestLabels,
			Node current,
			BlockPos stand,
			MoveKind moveKind,
			BlockPos objective,
			BlockPos searchStart,
			Capabilities capabilities,
			Set<TerrainActionKey> forbiddenActions,
			SearchBudget generationBudget,
			int inheritedPillarBaseY,
			boolean firstFrontWallStairStep) {
		if (!insideBounds(stand, searchStart, capabilities) || current.feet().equals(stand)) {
			return false;
		}
		if (moveKind == MoveKind.DOWN && stand.getY() <= pillarBaseY(current, inheritedPillarBaseY)) {
			// Dropping from a virtual pillar back to its own base level (or lower) is
			// dominated: that adjacent landing was already reachable from the pillar's
			// base with a strictly smaller drop and without the wasted supports. In open
			// ground each such branch is a new placed-set state, multiplying pillar sites
			// by ground cells until the node budget is gone before any real exterior climb.
			return false;
		}
		if (moveKind == MoveKind.DOWN) {
			BlockPos entryHatch = new BlockPos(
					stand.getX(),
					current.feet().getY() - 1,
					stand.getZ());
			if (terrain.isDropTrapdoor(entryHatch)) {
				// Every hatch state uses OPEN_AND_DROP so the hatch and landing remain
				// one serialized corridor instead of becoming an ordinary unclaimed drop.
				return false;
			}
		}

		int verticalDescent = current.feet().getY() - stand.getY();
		boolean deepDrop = moveKind == MoveKind.DOWN && verticalDescent >= 2;

		// Check the complete destination column before querying entity occupancy.
		// World-backed TerrainView implementations can then reject an unloaded
		// boundary without asking the entity index about that chunk.
			Cell destinationFeet = virtualCell(terrain, current, stand);
			Cell destinationHead = virtualCell(terrain, current, stand.up());
			Cell floor = virtualCell(terrain, current, stand.down());
			if (!destinationFeet.loaded() || !destinationHead.loaded() || !floor.loaded()) {
				return false;
			}
			boolean canMutate = hasMutationCapability(capabilities);
			if (!canMutate
					&& (destinationFeet.hazardous() || !destinationFeet.passable()
							|| destinationHead.hazardous() || !destinationHead.passable()
							|| floor.hazardous() || !floor.solid() || floor.openable())) {
				return false;
			}
			if ((moveKind != MoveKind.UP || !canMutate)
					&& !hasClearTransitionEnvelope(terrain, current, stand, moveKind)) {
				return false;
			}
			if (!deepDrop && terrain.occupied(stand)) {
				return false;
			}

			if (!floor.loaded()
				|| floor.hazardous()
				|| !hasMutationCapability(capabilities) && floor.openable()) {
			return false;
		}

		if (moveKind == MoveKind.DOWN
				&& verticalDescent > 1
				&& (!virtualCell(terrain, current, stand).passable()
						|| !virtualCell(terrain, current, stand.up()).passable())) {
			// A deep drop can only land in an already-clear column. Opening or mining
			// its destination from the upper ledge would exceed interaction reach.
			return false;
		}

		TerrainAction overheadAction = null;
		Set<Long> placed = current.placed();
		Set<Long> broken = current.broken();
		Set<Long> opened = current.opened();
		int placements = current.placements();
		int breaks = current.breaks();
		TerrainAction placementAction = null;
		double transitionCost = switch (moveKind) {
			case LEVEL -> WALK_COST;
			case UP -> STEP_UP_COST;
			case DOWN -> DROP_COST + Math.max(0, current.feet().getY() - stand.getY()) * 0.20D;
		};

		if (moveKind == MoveKind.UP) {
			BlockPos sourceOverhead = current.feet().up(2);
			Cell overhead = virtualCell(terrain, placed, broken, opened, sourceOverhead);
			if (!overhead.loaded() || overhead.hazardous()) {
				return false;
			}

			if (!overhead.passable()) {
				boolean canOpenOverhead = overhead.openable() && capabilities.canOpen();
				boolean canBreakOverhead = capabilities.canBreak()
						&& overhead.breakTier() != BreakTier.NONE
						&& capabilities.allowsTier(overhead.breakTier())
						&& breaks < capabilities.maxBreaks();
				if (!canOpenOverhead && !canBreakOverhead) {
					return false;
				}
				if (!isMutationEnvironmentSafe(terrain, sourceOverhead)) {
					return false;
				}

				if (canOpenOverhead) {
					opened = copyAndAdd(opened, sourceOverhead.asLong());
					BlockPos companion = terrain.openCompanion(sourceOverhead);
					if (companion != null) {
						opened = copyAndAdd(opened, companion.asLong());
					}
					overheadAction = new TerrainAction(
							ActionType.OPEN,
							sourceOverhead.toImmutable(),
							current.feet().toImmutable(),
							stand.toImmutable(),
							BreakTier.NONE);
					transitionCost += OPEN_COST;
				} else {
					broken = copyAndBreak(terrain, broken, sourceOverhead);
					breaks++;
					overheadAction = new TerrainAction(
							ActionType.BREAK,
							sourceOverhead.toImmutable(),
							current.feet().toImmutable(),
							stand.toImmutable(),
							overhead.breakTier());
					transitionCost += breakCost(overhead.breakTier());
				}
			}
		}

		if (!floor.solid()) {
			boolean canPlace = moveKind == MoveKind.UP ? capabilities.canBuildUp() : capabilities.canPlaceSupport();
			int descent = verticalDescent;

			if (!canPlace
					|| placements >= capabilities.maxPlacements()
					|| (!floor.buildable() && !(firstFrontWallStairStep
							&& terrain.centeredFirstStairBuildable(current.feet(), stand.down()))
							&& !(moveKind == MoveKind.UP && terrain.crowdClearableStep(stand.down())))
					|| terrain.blockOccupied(stand.down())
							&& !(moveKind == MoveKind.UP && terrain.crowdClearableStep(stand.down()))
					// A lower ledge is reachable one block below the current edge. Deeper
					// placements would let the search place blocks several metres away and
					// then teleport the route down onto them.
					|| moveKind == MoveKind.DOWN && descent > 1) {
				return false;
			}

			BlockPos placementPos = stand.down();

			// The actor's own immediate support must not fill a paid stair
			// stand's head cell; deeper virtual nodes keep the ordinary search.
			if (current.feet().equals(searchStart) && terrain.sealsSharedStairHeadroom(placementPos)) {
				return false;
			}
			if (placementPos.getX() == objective.getX() && placementPos.getZ() == objective.getZ()) {
				return false;
			}

			placed = copyAndAdd(placed, placementPos.asLong());
			placements++;
			ActionType placementType = moveKind == MoveKind.UP ? ActionType.PLACE_STEP : ActionType.PLACE_BRIDGE;
			placementAction = new TerrainAction(
					placementType,
					placementPos.toImmutable(),
					current.feet().toImmutable(),
					stand.toImmutable(),
					BreakTier.NONE);
			transitionCost += moveKind == MoveKind.UP ? PLACE_STEP_COST : PLACE_BRIDGE_COST;
		}

		ColumnResolution column = resolveColumn(
				terrain,
				current,
				stand,
				placed,
				broken,
				opened,
				breaks,
				capabilities);

		if (column == null) {
			return false;
		}

		transitionCost += column.cost();
		broken = column.broken();
		opened = column.opened();
		breaks = column.breaks();
		if (deepDrop && !terrain.dropBodyClear(
				current.feet(), stand, placed, broken, opened, capabilities.maxSafeDrop())) {
			return false;
		}
		if (!terrain.bodyClear(stand, placed, broken, opened)) {
			return false;
		}
		if (!deepDrop && !terrain.landTransitionClear(
				current.feet(), stand, placed, broken, opened)) {
			return false;
		}

		BlockPos movementBlock = deepDrop
				? new BlockPos(stand.getX(), current.feet().getY(), stand.getZ())
				: stand;
		TerrainAction movementAction = new TerrainAction(
				deepDrop ? ActionType.DROP_DOWN : ActionType.MOVE,
				movementBlock.toImmutable(),
				current.feet().toImmutable(),
				stand.toImmutable(),
				BreakTier.NONE);
		// The column's actions are already immutable. Do not allocate a mutable
		// list for rejected clearance checks or the ordinary single-move edge.
		// Retain exact overhead, head/feet clearance, support, movement order.
		List<TerrainAction> actions;
		if (overheadAction == null && column.actions().isEmpty() && placementAction == null) {
			actions = List.of(movementAction);
		} else {
			List<TerrainAction> combined = new ArrayList<>(6);
			if (overheadAction != null) {
				combined.add(overheadAction);
			}
			combined.addAll(column.actions());
			if (placementAction != null) {
				combined.add(placementAction);
			}
			combined.add(movementAction);
			actions = List.copyOf(combined);
		}

		if (containsForbiddenAction(actions, forbiddenActions)) {
			return false;
		}

		int nextDepth = current.depth() + actions.size();

		if (nextDepth > capabilities.maxActions()) {
			return false;
		}

		double nextCost = current.cost() + transitionCost;
		double nextHeuristic = heuristic(stand, objective);
		Node next = new Node(
				stand.toImmutable(),
				current,
				actions,
				placed,
				broken,
				opened,
				placements,
				breaks,
				nextDepth,
				nextCost,
				nextHeuristic);
		return enqueueNode(open, bestLabels, next, generationBudget);
	}

	/**
	 * Opens a closed trapdoor directly underneath the actor, or enters an already
	 * open adjacent hatch, then follows that hatch's column to the first verified
	 * safe landing. This is one action because releasing the hatch claim between
	 * opening/entry and landing lets another group member enter the occupied shaft.
	 */
	private static boolean addOpenAndDropTransitions(
			TerrainView terrain,
			PriorityQueue<Node> open,
			Map<StateKey, List<SearchLabel>> bestLabels,
			Node current,
			BlockPos objective,
			BlockPos searchStart,
			Capabilities capabilities,
			Set<TerrainActionKey> forbiddenActions,
			SearchBudget generationBudget) {
		if (capabilities.maxSafeDrop() <= 0) {
			return false;
		}

			BlockPos actionSource = current.feet();
			int entryDirectionOrder = orderedDirectionOrder(actionSource, objective);
			int maximumDrop = Math.min(
					Math.max(0, capabilities.maxSafeDrop()),
					Math.max(0, capabilities.verticalRange()));
			boolean addedTransition = false;
			for (int entryIndex = 0; entryIndex <= HORIZONTAL_DIRECTIONS.length; entryIndex++) {
				BlockPos entry = entryIndex == 0
						? actionSource
						: actionSource.offset(orderedDirectionAt(entryDirectionOrder, entryIndex - 1));
			BlockPos hatch = entry.down();
			long hatchKey = hatch.asLong();
			Cell hatchCell = virtualCell(terrain, current, hatch);
			boolean alreadyOpen = hatchCell.passable() && !hatchCell.solid() && !hatchCell.openable();
			if (current.placed().contains(hatchKey)
					|| current.broken().contains(hatchKey)
					|| !terrain.isDropTrapdoor(hatch)
					|| !hatchCell.loaded()
					|| !hatchCell.solid() && !hatchCell.passable()
					|| hatchCell.hazardous()
					|| !alreadyOpen && (!capabilities.canOpen() || !hatchCell.openable())
					|| !entry.equals(actionSource) && !alreadyOpen
					|| hatchCell.openable() && !isMutationEnvironmentSafe(terrain, hatch)) {
				continue;
			}

			Cell entryFeet = virtualCell(terrain, current, entry);
			Cell entryHead = virtualCell(terrain, current, entry.up());
			if (!isClearLoadedCell(entryFeet)
					|| !isClearLoadedCell(entryHead)) {
				continue;
			}

			Set<Long> opened = copyAndAdd(current.opened(), hatchKey);
			for (int drop = 1; drop <= maximumDrop; drop++) {
				BlockPos landing = entry.down(drop);
				if (!insideBounds(landing, searchStart, capabilities)) {
					continue;
				}

				Cell landingFloor = virtualCell(
						terrain,
						current.placed(),
						current.broken(),
						opened,
						landing.down());
				if (!landingFloor.loaded() || !landingFloor.solid() || landingFloor.hazardous()) {
					continue;
				}

				boolean clearColumn = true;
				for (int y = landing.getY(); y < entry.getY(); y++) {
					BlockPos sweptCell = new BlockPos(entry.getX(), y, entry.getZ());
					Cell cell = virtualCell(
							terrain,
							current.placed(),
							current.broken(),
							opened,
							sweptCell);
					if (!isClearLoadedCell(cell)) {
						clearColumn = false;
						break;
					}
				}

				if (!clearColumn
						|| !terrain.openDropEntryClear(
								actionSource,
								entry,
								current.placed(),
								current.broken(),
								opened)
						|| !terrain.bodyClear(
								landing,
								current.placed(),
								current.broken(),
								opened)
						|| !terrain.openDropBodyClear(
								entry,
								landing,
								current.placed(),
								current.broken(),
								opened)) {
					continue;
				}

				TerrainAction action = new TerrainAction(
						ActionType.OPEN_AND_DROP,
						hatch.toImmutable(),
						actionSource.toImmutable(),
						landing.toImmutable(),
						BreakTier.NONE);
				if (containsForbiddenAction(List.of(action), forbiddenActions)) {
					continue;
				}

				int nextDepth = current.depth() + 1;
				if (nextDepth > capabilities.maxActions()) {
					return addedTransition;
				}

				double transitionCost = OPEN_COST
						+ DROP_COST
						+ drop * 0.20D
						+ (entry.equals(actionSource) ? 0.0D : WALK_COST);
				Node next = new Node(
						landing.toImmutable(),
						current,
						List.of(action),
						current.placed(),
						current.broken(),
						opened,
						current.placements(),
						current.breaks(),
						nextDepth,
						current.cost() + transitionCost,
						heuristic(landing, objective));
				addedTransition |= enqueueNode(open, bestLabels, next, generationBudget);
				break;
			}
		}

		return addedTransition;
	}

	/**
	 * Adds the one genuinely vertical construction move. The placed block is the
	 * mob's old feet cell and the resulting stand is exactly one block above it.
	 * Execution therefore requires a jump/clear/place/land sequence and must not
	 * be treated as an ordinary adjacent stair placement.
	 */
	private static boolean addPillarTransition(
			TerrainView terrain,
			PriorityQueue<Node> open,
			Map<StateKey, List<SearchLabel>> bestLabels,
			Node current,
			BlockPos objective,
			BlockPos searchStart,
			Capabilities capabilities,
			Set<TerrainActionKey> forbiddenActions,
			SearchBudget generationBudget) {
		if (!capabilities.canPillar()
				|| current.placements() >= capabilities.maxPlacements()
				|| current.depth() >= capabilities.maxActions()) {
			return false;
		}

		BlockPos placementPos = current.feet();
		BlockPos stand = placementPos.up();
		BlockPos head = stand.up();
		Cell placementCell = virtualCell(terrain, current, placementPos);
		Cell standCell = virtualCell(terrain, current, stand);
		Cell headCell = virtualCell(terrain, current, head);
		boolean placementWasOpened = current.opened().contains(placementPos.asLong())
				&& !current.broken().contains(placementPos.asLong());

		if (!insideBounds(stand, searchStart, capabilities)
				|| !placementCell.loaded()
				|| !placementCell.passable()
				|| placementCell.hazardous()
				|| !standCell.loaded()
				|| standCell.hazardous()
				|| !headCell.loaded()
				|| headCell.hazardous()
				|| terrain.occupied(stand)
				|| terrain.blockOccupied(placementPos)
				|| !placementWasOpened && !isPillarPlacementBuildable(terrain, current, placementPos)
				// Only the actor's own immediate pillar on a real paid step can seal
				// the shared stair it stands on. Deeper virtual nodes keep the
				// ordinary search shape and bounded cost.
				|| current.feet().equals(searchStart) && terrain.sealsSharedStairStep(placementPos)) {
			return false;
		}

		List<TerrainAction> actions = new ArrayList<>(4);
		Set<Long> broken = current.broken();
		Set<Long> opened = current.opened();
		int breaks = current.breaks();
		double cost = current.cost();

		// Opening a door is enough to walk through it, but an opened door still
		// occupies the old feet cell and cannot become a pillar support. If a route
		// later needs to rise from that doorway, explicitly remove the already-opened
		// block first instead of rejecting the otherwise complete route forever.
		if (placementWasOpened) {
			Cell realPlacement = terrain.cell(placementPos);
			if (!capabilities.canBreak()
					|| !isMutationEnvironmentSafe(terrain, placementPos)
					|| realPlacement.breakTier() == BreakTier.NONE
					|| !capabilities.allowsTier(realPlacement.breakTier())
					|| breaks >= capabilities.maxBreaks()) {
				return false;
			}

			broken = copyAndBreak(terrain, broken, placementPos);
			breaks++;
			actions.add(new TerrainAction(
					ActionType.BREAK,
					placementPos.toImmutable(),
					current.feet().toImmutable(),
					stand.toImmutable(),
					realPlacement.breakTier()));
			cost += breakCost(realPlacement.breakTier());
		}

		// A low ceiling should not permanently disable vertical pursuit. Clear only
		// the two future body cells, from the current safe stand, before jumping.
		// This remains part of a complete route, so a blocked shaft never receives
		// cosmetic partial damage through fallback planning.
		for (BlockPos clearance : List.of(head, stand)) {
			Cell cell = virtualCell(terrain, current.placed(), broken, opened, clearance);

			if (cell.passable()) {
				continue;
			}
			if (!isMutationEnvironmentSafe(terrain, clearance)) {
				return false;
			}

			boolean mustRemoveForHigherPillar = objective.getY() > clearance.getY() + 1;

			if (cell.openable() && capabilities.canOpen() && !mustRemoveForHigherPillar) {
				opened = copyAndAdd(opened, clearance.asLong());
				BlockPos companion = terrain.openCompanion(clearance);
				if (companion != null) {
					opened = copyAndAdd(opened, companion.asLong());
				}
				actions.add(new TerrainAction(
						ActionType.OPEN,
						clearance.toImmutable(),
						current.feet().toImmutable(),
						stand.toImmutable(),
						BreakTier.NONE));
				cost += OPEN_COST;
				continue;
			}

			if (!capabilities.canBreak()
					|| cell.breakTier() == BreakTier.NONE
					|| !capabilities.allowsTier(cell.breakTier())
					|| breaks >= capabilities.maxBreaks()) {
				return false;
			}

			broken = copyAndBreak(terrain, broken, clearance);
			breaks++;
			actions.add(new TerrainAction(
					ActionType.BREAK,
					clearance.toImmutable(),
					current.feet().toImmutable(),
					stand.toImmutable(),
					cell.breakTier()));
			cost += breakCost(cell.breakTier());
		}

		Set<Long> placed = copyAndAdd(current.placed(), placementPos.asLong());
		if (!terrain.bodyClear(stand, placed, broken, opened)) {
			return false;
		}

		actions.add(new TerrainAction(
				ActionType.PILLAR_UP,
				placementPos.toImmutable(),
				current.feet().toImmutable(),
				stand.toImmutable(),
				BreakTier.NONE));

		if (containsForbiddenAction(actions, forbiddenActions)) {
			return false;
		}

		int nextDepth = current.depth() + actions.size();

		if (nextDepth > capabilities.maxActions()) {
			return false;
		}

		Node next = new Node(
				stand.toImmutable(),
				current,
				List.copyOf(actions),
				placed,
				broken,
				opened,
				current.placements() + 1,
				breaks,
				nextDepth,
				cost + PILLAR_UP_COST,
				heuristic(stand, objective));
		return enqueueNode(open, bestLabels, next, generationBudget);
	}

	private static boolean isPillarPlacementBuildable(TerrainView terrain, Node current, BlockPos pos) {
		long key = pos.asLong();

		if (current.placed().contains(key)) {
			return false;
		}

		if (current.broken().contains(key)) {
			return !terrain.blockOccupied(pos);
		}
		if (current.opened().contains(key)) {
			return false;
		}

		return terrain.pillarBuildable(pos);
	}

	private static boolean enqueueNode(
			PriorityQueue<Node> open,
			Map<StateKey, List<SearchLabel>> bestLabels,
			Node next,
			SearchBudget generationBudget) {
		StateKey key = stateKey(next);
		List<SearchLabel> labels = bestLabels.computeIfAbsent(key, ignored -> new ArrayList<>());

		if (isDominated(labels, next.cost(), next.depth())) {
			return false;
		}

		if (!generationBudget.tryConsume()) {
			if (labels.isEmpty()) {
				bestLabels.remove(key);
			}
			return false;
		}

		labels.removeIf(label -> dominates(next.cost(), next.depth(), label));
		labels.add(new SearchLabel(next.cost(), next.depth()));
		open.add(next);
		return true;
	}

	private static void rememberFallbackCandidate(
			PriorityQueue<Node> candidates,
			Node node,
			double initialHeuristic,
			BlockPos searchStart,
			BlockPos objective,
			Capabilities capabilities) {
		double improvement = initialHeuristic - node.heuristic();
		boolean locallyExcavated = !node.broken().isEmpty() || !node.opened().isEmpty();
		boolean locallyConstructed = !node.placed().isEmpty();
		boolean naturalHorizontalProgress = !locallyExcavated
				&& !locallyConstructed
				&& horizontalProgress(searchStart, node.feet(), objective) >= MIN_FALLBACK_IMPROVEMENT;
		boolean constructedFrontier = locallyConstructed
				&& node.placements() >= MIN_VERIFIED_STAGED_PLACEMENTS
				&& (
				node.placements() >= capabilities.maxPlacements()
						|| node.depth() >= capabilities.maxActions()
						|| Math.max(
								Math.abs(node.feet().getX() - searchStart.getX()),
								Math.abs(node.feet().getZ() - searchStart.getZ()))
								>= capabilities.horizontalRadius()
						|| Math.abs(node.feet().getY() - searchStart.getY())
								>= capabilities.verticalRange());
		if (node.depth() <= 0
				|| improvement < MIN_FALLBACK_IMPROVEMENT
						&& (!locallyExcavated || improvement < 0.5D)
						&& !constructedFrontier
						&& !naturalHorizontalProgress) {
			return;
		}

		candidates.offer(node);
		if (candidates.size() > MAX_FALLBACK_CANDIDATES) {
			candidates.poll();
		}
	}

	private static void rememberNaturalFrontierCandidate(
			PriorityQueue<Node> candidates,
			Node node,
			BlockPos searchStart,
			Capabilities capabilities) {
		if (capabilities.horizontalRadius() < MIN_NATURAL_CONTINUATION_RADIUS
				|| capabilities.maxActions() <= capabilities.horizontalRadius()
				|| node.depth() <= 0
				|| node.depth() >= capabilities.maxActions()
				|| !node.placed().isEmpty()
				|| !node.broken().isEmpty()
				|| !node.opened().isEmpty()) {
			return;
		}

		int dx = Math.abs(node.feet().getX() - searchStart.getX());
		int dz = Math.abs(node.feet().getZ() - searchStart.getZ());
		if (Math.max(dx, dz) != capabilities.horizontalRadius()) {
			return;
		}

		candidates.offer(node);
		if (candidates.size() > MAX_NATURAL_FRONTIER_CANDIDATES) {
			candidates.poll();
		}
	}

	/**
	 * Proves a pure-natural continuation beyond the ordinary local planning
	 * window. The returned node includes the complete MOVE chain through the
	 * temporarily sideways or heuristic-worsening section and is accepted only
	 * after that chain reaches meaningful objective progress within the existing
	 * action budget. This avoids both blind frontier wandering and oscillating
	 * one-stage detours.
	 */
	private static Optional<VerifiedNaturalFallback> findVerifiedNaturalFallback(
			TerrainView terrain,
			BlockPos searchStart,
			BlockPos objective,
			double initialHeuristic,
			Capabilities capabilities,
			Set<TerrainActionKey> forbiddenActions,
			PriorityQueue<Node> frontierCandidates,
			VerificationBudget verificationBudget) {
		int proofRadius = naturalContinuationRadius(capabilities);
		if (proofRadius <= capabilities.horizontalRadius()) {
			return Optional.empty();
		}

		PriorityQueue<Node> open = new PriorityQueue<>(Comparator
				.comparingDouble(Node::estimatedTotalCost)
				.thenComparingDouble(Node::heuristic)
				.thenComparingInt(Node::depth));
		Map<StateKey, List<SearchLabel>> bestLabels = new HashMap<>();
		List<Node> orderedFrontiers = new ArrayList<>(frontierCandidates);
		if (orderedFrontiers.isEmpty()) {
			if (capabilities.horizontalRadius() < MIN_NATURAL_CONTINUATION_RADIUS) {
				return Optional.empty();
			}
			// The capability-rich search can exhaust its overlay-state budget before
			// reaching a natural frontier. A position-only recovery seeded at the real
			// start preserves the same loaded/action/vertical bounds without letting
			// speculative mining and construction crowd out a valid contour route.
			orderedFrontiers.add(Node.start(searchStart, initialHeuristic));
		}
		orderedFrontiers.sort(Comparator
				.comparingDouble(Node::estimatedTotalCost)
				.thenComparingDouble(Node::cost)
				.thenComparingLong(node -> node.feet().asLong()));

		for (Node frontier : orderedFrontiers) {
			StateKey key = stateKey(frontier);
			List<SearchLabel> labels = bestLabels.computeIfAbsent(key, ignored -> new ArrayList<>());
			if (isDominated(labels, frontier.cost(), frontier.depth())) {
				continue;
			}

			labels.removeIf(label -> dominates(frontier.cost(), frontier.depth(), label));
			labels.add(new SearchLabel(frontier.cost(), frontier.depth()));
			open.add(frontier);
		}

		int expansionLimit = Math.min(
				MAX_NATURAL_VERIFICATION_NODES,
				Math.max(1, capabilities.maxExpandedNodes()));
		int generatedLimit = (int) Math.min(
				Integer.MAX_VALUE,
				Math.max(1L, (long) expansionLimit * GENERATED_STATE_MULTIPLIER));
		SearchBudget generationBudget = new SearchBudget(generatedLimit);
		int expanded = 0;

		while (!open.isEmpty() && expanded < expansionLimit && verificationBudget.tryConsume()) {
			Node current = open.poll();
			List<SearchLabel> labels = bestLabels.get(stateKey(current));
			if (!containsLabel(labels, current.cost(), current.depth())) {
				continue;
			}

			expanded++;
			boolean meaningfulProgress = initialHeuristic - current.heuristic() >= MIN_FALLBACK_IMPROVEMENT
					|| horizontalProgress(searchStart, current.feet(), objective) >= MIN_FALLBACK_IMPROVEMENT;
			if (current.depth() > 0
					&& meaningfulProgress
					&& (!isWithinGoalRange(current.feet(), objective, capabilities)
							|| isGoal(terrain, current, objective, capabilities))) {
				return Optional.of(new VerifiedNaturalFallback(current, expanded));
			}

			if (current.depth() >= capabilities.maxActions()) {
				continue;
			}

				int directionOrder = orderedDirectionOrder(current.feet(), objective);
				for (int directionIndex = 0; directionIndex < HORIZONTAL_DIRECTIONS.length; directionIndex++) {
					Direction direction = orderedDirectionAt(directionOrder, directionIndex);
					BlockPos horizontal = current.feet().offset(direction);
				addNaturalVerificationTransition(
						terrain, open, bestLabels, current, horizontal, MoveKind.LEVEL,
						objective, searchStart, proofRadius, capabilities, forbiddenActions, generationBudget);
				addNaturalVerificationTransition(
						terrain, open, bestLabels, current, horizontal.up(), MoveKind.UP,
						objective, searchStart, proofRadius, capabilities, forbiddenActions, generationBudget);

				int maximumDrop = Math.min(
						Math.max(0, capabilities.maxSafeDrop()),
						Math.max(0, capabilities.verticalRange()));
				for (int drop = 1; drop <= maximumDrop; drop++) {
					addNaturalVerificationTransition(
							terrain, open, bestLabels, current, horizontal.down(drop), MoveKind.DOWN,
							objective, searchStart, proofRadius, capabilities, forbiddenActions, generationBudget);
				}
			}
		}

		return Optional.empty();
	}

	private static void addNaturalVerificationTransition(
			TerrainView terrain,
			PriorityQueue<Node> open,
			Map<StateKey, List<SearchLabel>> bestLabels,
			Node current,
			BlockPos stand,
			MoveKind moveKind,
			BlockPos objective,
			BlockPos searchStart,
			int proofRadius,
			Capabilities capabilities,
			Set<TerrainActionKey> forbiddenActions,
			SearchBudget generationBudget) {
		if (current.feet().equals(stand)
				|| !insideNaturalContinuationBounds(stand, searchStart, proofRadius, capabilities)) {
			return;
		}
		int verticalDescent = current.feet().getY() - stand.getY();
		boolean deepDrop = moveKind == MoveKind.DOWN && verticalDescent >= 2;
		if (moveKind == MoveKind.DOWN) {
			BlockPos entryHatch = new BlockPos(
					stand.getX(), current.feet().getY() - 1, stand.getZ());
			if (terrain.isDropTrapdoor(entryHatch)) {
				return;
			}
		}

		Cell feet = terrain.cell(stand);
		Cell head = terrain.cell(stand.up());
		Cell floor = terrain.cell(stand.down());
		if (!isClearLoadedCell(feet)
				|| !isClearLoadedCell(head)
				|| !floor.loaded()
				|| !floor.solid()
				|| floor.hazardous()
				|| floor.openable()
				|| !hasClearTransitionEnvelope(terrain, current, stand, moveKind)
				|| !deepDrop && terrain.occupied(stand)
				|| deepDrop && !terrain.dropBodyClear(
						current.feet(), stand, current.placed(), current.broken(), current.opened(),
						capabilities.maxSafeDrop())
				|| !terrain.bodyClear(stand)
				|| !deepDrop && !terrain.landTransitionClear(
						current.feet(), stand, current.placed(), current.broken(), current.opened())) {
			return;
		}

		BlockPos movementBlock = deepDrop
				? new BlockPos(stand.getX(), current.feet().getY(), stand.getZ())
				: stand;
		TerrainAction move = new TerrainAction(
				deepDrop ? ActionType.DROP_DOWN : ActionType.MOVE,
				movementBlock.toImmutable(),
				current.feet().toImmutable(),
				stand.toImmutable(),
				BreakTier.NONE);
		if (containsForbiddenAction(List.of(move), forbiddenActions)) {
			return;
		}

		double transitionCost = switch (moveKind) {
			case LEVEL -> WALK_COST;
			case UP -> STEP_UP_COST;
			case DOWN -> DROP_COST + Math.max(0, current.feet().getY() - stand.getY()) * 0.20D;
		};
		Node next = new Node(
				stand.toImmutable(),
				current,
				List.of(move),
				current.placed(),
				current.broken(),
				current.opened(),
				current.placements(),
				current.breaks(),
				current.depth() + 1,
				current.cost() + transitionCost,
				heuristic(stand, objective));
		enqueueNode(open, bestLabels, next, generationBudget);
	}

	private static int naturalContinuationRadius(Capabilities capabilities) {
		long scaledRadius = Math.max(
				(long) capabilities.horizontalRadius() + 1L,
				(long) capabilities.horizontalRadius() * 4L);
		return (int) Math.min(
				MAX_VERIFIED_HORIZONTAL_FRONTIER,
				Math.min((long) capabilities.maxActions(), scaledRadius));
	}

	private static boolean insideNaturalContinuationBounds(
			BlockPos pos,
			BlockPos start,
			int proofRadius,
			Capabilities capabilities) {
		int dx = Math.abs(pos.getX() - start.getX());
		int dz = Math.abs(pos.getZ() - start.getZ());
		int dy = Math.abs(pos.getY() - start.getY());
		return Math.max(dx, dz) <= proofRadius && dy <= capabilities.verticalRange();
	}

	private static ColumnResolution resolveColumn(
			TerrainView terrain,
			Node current,
			BlockPos stand,
			Set<Long> placed,
			Set<Long> broken,
			Set<Long> opened,
			int currentBreaks,
			Capabilities capabilities) {
		List<TerrainAction> actions = new ArrayList<>(3);
		Set<Long> nextBroken = broken;
		Set<Long> nextOpened = opened;
		int breaks = currentBreaks;
		double cost = 0.0D;

		// Clear head space before feet space. This prevents a falling upper block
		// from replacing a freshly cleared lower corridor cell.
		for (BlockPos pos : List.of(stand.up(), stand)) {
			Cell cell = virtualCell(terrain, placed, nextBroken, nextOpened, pos);

			if (!cell.loaded() || cell.hazardous()) {
				return null;
			}

				if (cell.passable()) {
					continue;
				}
				boolean canOpenCell = cell.openable() && capabilities.canOpen();
				boolean canBreakCell = capabilities.canBreak()
						&& cell.breakTier() != BreakTier.NONE
						&& capabilities.allowsTier(cell.breakTier())
						&& breaks < capabilities.maxBreaks();
				if (!canOpenCell && !canBreakCell) {
					return null;
				}
				if (!isMutationEnvironmentSafe(terrain, pos)) {
					return null;
				}

				if (canOpenCell) {
				nextOpened = copyAndAdd(nextOpened, pos.asLong());
				BlockPos companion = terrain.openCompanion(pos);
				if (companion != null) {
					nextOpened = copyAndAdd(nextOpened, companion.asLong());
				}
				actions.add(new TerrainAction(
						ActionType.OPEN,
						pos.toImmutable(),
						current.feet().toImmutable(),
						stand.toImmutable(),
						BreakTier.NONE));
				cost += OPEN_COST;
				continue;
			}

				nextBroken = copyAndBreak(terrain, nextBroken, pos);
			breaks++;
			actions.add(new TerrainAction(
					ActionType.BREAK,
					pos.toImmutable(),
					current.feet().toImmutable(),
					stand.toImmutable(),
					cell.breakTier()));
			cost += breakCost(cell.breakTier());
		}

		return new ColumnResolution(List.copyOf(actions), nextBroken, nextOpened, breaks, cost);
	}

	private static VerificationClearance resolveVerificationClearance(
			TerrainView terrain,
			Set<Long> placed,
			Set<Long> broken,
			Set<Long> opened,
			BlockPos pos,
			BlockPos source,
			BlockPos stand,
			int currentBreaks,
			Capabilities capabilities,
			Set<TerrainActionKey> forbiddenActions) {
		Cell cell = virtualCell(terrain, placed, broken, opened, pos);
		if (!cell.loaded() || cell.hazardous()) {
			return null;
		}
		if (cell.passable()) {
			return new VerificationClearance(currentBreaks, 0);
		}
		if (containsPacked(placed, pos.asLong()) || !isMutationEnvironmentSafe(terrain, pos)) {
			return null;
		}

		if (capabilities.canOpen() && terrain.verificationOpenable(pos)) {
			if (isForbiddenAction(
					forbiddenActions,
					ActionType.OPEN,
					pos,
					source,
					stand)) {
				return null;
			}

			opened.add(pos.asLong());
			BlockPos companion = terrain.openCompanion(pos);
			if (companion != null) {
				opened.add(companion.asLong());
			}
			return new VerificationClearance(currentBreaks, 1);
		}

		BreakTier tier = terrain.verificationBreakTier(pos, capabilities.maxBreakTier());
		if (!capabilities.canBreak()
				|| tier == BreakTier.NONE
				|| currentBreaks >= capabilities.maxBreaks()
				|| isForbiddenAction(
						forbiddenActions,
						ActionType.BREAK,
						pos,
						source,
						stand)) {
			return null;
		}

		addBrokenWithCompanion(terrain, broken, pos);
		return new VerificationClearance(currentBreaks + 1, 1);
	}

	private static boolean isMutationEnvironmentSafe(TerrainView terrain, BlockPos pos) {
		if (!terrain.mutationEnvironmentSafe(pos)) {
			return false;
		}

		BlockPos companion = terrain.openCompanion(pos);
		return companion == null || terrain.mutationEnvironmentSafe(companion);
	}

	private static Cell virtualCell(TerrainView terrain, Node node, BlockPos pos) {
		return virtualCell(terrain, node.placed(), node.broken(), node.opened(), pos);
	}

	private static Cell virtualCell(
			TerrainView terrain,
			Set<Long> placed,
			Set<Long> broken,
			Set<Long> opened,
			BlockPos pos) {
		long key = pos.asLong();

		if (containsPacked(placed, key)) {
			return Cell.virtualSolid();
		}

		if (containsPacked(broken, key)) {
			return Cell.virtualAir();
		}

		if (containsPacked(opened, key)) {
			return Cell.virtualOpened();
		}

		return terrain.cell(pos);
	}

	/**
	 * Packed block overlays are empty for the normal-route pass and for most
	 * explored nodes. Avoiding {@link Long} boxing on that overwhelmingly common
	 * path keeps read-only navigation from allocating three wrapper objects per
	 * virtual cell lookup.
	 */
	private static boolean containsPacked(Set<Long> positions, long packedPos) {
		return positions instanceof SmallPackedOverlay overlay
				? overlay.containsPacked(packedPos)
				: positions instanceof CopyOnWriteLongSet copy
						? containsPacked(copy.delegate(), packedPos)
						: !positions.isEmpty() && positions.contains(packedPos);
	}

	/**
	 * Exact equivalent of intersecting each translated collision-shape box.
	 * Air and canonical full cubes avoid materializing the bounding-box list;
	 * noncanonical and multipart shapes keep the original decomposition.
	 */
	static boolean intersectsTerrainShape(Box sweep, VoxelShape shape, BlockPos pos) {
		if (shape.isEmpty()) { return false; }
		int x = pos.getX(), y = pos.getY(), z = pos.getZ();
		if (shape == VoxelShapes.fullCube()) {
			return sweep.intersects(x, y, z, x + 1.0D, y + 1.0D, z + 1.0D);
		}
		for (Box local : shape.getBoundingBoxes()) {
			if (sweep.intersects(local.minX + x, local.minY + y, local.minZ + z,
					local.maxX + x, local.maxY + y, local.maxZ + z)) { return true; }
		}
		return false;
	}

	private static TerrainPlan reconstruct(
			Node goal,
			BlockPos start,
			BlockPos objective,
			int expandedNodes,
			boolean reachesGoal) {
		List<List<TerrainAction>> reversedSegments = new ArrayList<>();
		Node cursor = goal;

		while (cursor != null && cursor.parent() != null) {
			reversedSegments.add(cursor.incomingActions());
			cursor = cursor.parent();
		}

		Collections.reverse(reversedSegments);
		List<TerrainAction> actions = new ArrayList<>();

		for (List<TerrainAction> segment : reversedSegments) {
			actions.addAll(segment);
		}

		return new TerrainPlan(
				start.toImmutable(),
				objective.toImmutable(),
				goal.feet().toImmutable(),
				List.copyOf(actions),
				goal.cost(),
				expandedNodes,
				goal.placements(),
				goal.breaks(),
				reachesGoal);
	}

	private static boolean isUsefulFallback(
			TerrainView terrain,
			FallbackMetadata metadata,
			double initialHeuristic,
			BlockPos objective,
			Capabilities capabilities,
			boolean allowExcavationProof,
			Set<TerrainActionKey> forbiddenActions,
			VerificationBudget verificationBudget,
			int constructedAttemptLimit) {
		Node node = metadata.node();
		BlockPos rootFeet = metadata.rootFeet();
		double improvement = initialHeuristic - node.heuristic();
		boolean locallyExcavated = !node.broken().isEmpty() || !node.opened().isEmpty();
		boolean locallyConstructed = !node.placed().isEmpty();
		boolean naturalHorizontalProgress = !locallyExcavated
				&& !locallyConstructed
				&& horizontalProgress(rootFeet, node.feet(), objective) >= MIN_FALLBACK_IMPROVEMENT;
		if (node.depth() <= 0) {
			return false;
		}

		boolean containsUnsupportedExtension = metadata.containsPillar()
				|| metadata.containsBridge()
				|| metadata.containsStep();
		boolean locallyUseful = improvement >= MIN_FALLBACK_IMPROVEMENT
				|| locallyExcavated && improvement >= 0.5D;
		// Construction sometimes has to move sideways, climb away from a same-height
		// objective, or otherwise become temporarily farther before the route turns.
		// Such a stage is safe to execute only after the rolling verifier proves the
		// complete loaded continuation; ordinary movement and excavation retain the
		// stricter local-progress requirement.
		if (!locallyUseful && !containsUnsupportedExtension && !naturalHorizontalProgress) {
			return false;
		}
		if (isWithinGoalRange(node.feet(), objective, capabilities)
				&& !isGoal(terrain, node, objective, capabilities)) {
			return false;
		}
		boolean conditionalOpenAndDropModifiesWorld = false;
		if (!metadata.staticDestructiveWork()) {
			for (BlockPos blockPos : metadata.conditionalOpenAndDropBlocks()) {
				if (terrain.cell(blockPos).openable()) {
					conditionalOpenAndDropModifiesWorld = true;
					break;
				}
			}
		}
		boolean changedTerrain = metadata.staticTerrainChange() || conditionalOpenAndDropModifiesWorld;

		if (!changedTerrain) {
			return terrain.cell(node.feet().down()).solid();
		}

		boolean containsDestructiveWork = metadata.staticDestructiveWork() || conditionalOpenAndDropModifiesWorld;
		Cell realEndpointFloor = terrain.cell(node.feet().down());
		boolean reconnectedToNaturalFloor = realEndpointFloor.loaded()
				&& realEndpointFloor.solid()
				&& !realEndpointFloor.hazardous();

		// Natural floor proves only a landing, not a usable route beyond it. Every
		// partial construction stage needs a complete loaded continuation, including
		// locally improving bridges/steps that end before a rejected breach.
		boolean containsPillar = metadata.containsPillar();
		boolean containsBridge = metadata.containsBridge();
		boolean containsStep = metadata.containsStep();
		boolean needsVerifiedFrontier = containsUnsupportedExtension;
		VerificationAttemptBudget constructedAttemptBudget = new VerificationAttemptBudget(
				verificationBudget,
				constructedAttemptLimit);
		boolean verifiedFrontier = needsVerifiedFrontier && (containsPillar
				&& hasVerifiedVerticalContinuation(
						terrain,
						node,
						objective,
						capabilities,
						forbiddenActions,
						constructedAttemptBudget)
				|| (containsPillar || containsBridge || containsStep)
						&& hasVerifiedConstructedContinuation(
								terrain,
								node,
								objective,
								capabilities,
								forbiddenActions,
								constructedAttemptBudget));
		if (!locallyUseful) {
			// Merely reaching a natural island or ledge does not make an initially
			// worsening construction stage useful. Only a complete loaded continuation
			// may authorize committing those blocks.
			return verifiedFrontier;
		}

		if (containsDestructiveWork) {
			// Never authorize cosmetic facade damage. A partial tunnel is returned
			// only when either construction already proves the rest of the route or a
			// separate loaded-only proof verifies a bounded breakable continuation to
			// the objective. The executor still performs only this local stage and
			// enforces the configured consecutive-break recovery between stages.
			return containsUnsupportedExtension
					? verifiedFrontier
					: allowExcavationProof
							&& reconnectedToNaturalFloor
							&& hasVerifiedExcavationContinuation(
									terrain,
									node,
									objective,
									capabilities,
									forbiddenActions,
									verificationBudget);
		}

		return containsUnsupportedExtension
				? verifiedFrontier
				: reconnectedToNaturalFloor;
	}

	/**
	 * Proves that a locally staged tunnel is useful before any partial facade is
	 * damaged. The proof is read-only, loaded-only, horizontally bounded by the
	 * existing plan/action limits, and permits only walking plus blocks the same
	 * actor is already allowed to mine. It deliberately does not place supports,
	 * remove floors, or return blind intermediate work.
	 */
	private static boolean hasVerifiedExcavationContinuation(
			TerrainView terrain,
			Node node,
			BlockPos objective,
			Capabilities capabilities,
			Set<TerrainActionKey> forbiddenActions,
			VerificationBudget verificationBudget) {
		if (!capabilities.canBreak()
				|| capabilities.maxActions() < 4
				|| !verificationBudget.hasRemaining()) {
			return false;
		}

		int horizon = Math.min(
				MAX_VERIFIED_HORIZONTAL_FRONTIER,
				Math.max(capabilities.horizontalRadius() * 4, capabilities.horizontalRadius() + 1));
		if (horizon <= 0) {
			return false;
		}

		// Axis-ordered proofs retain priority. A bounded same-level monotonic turn
		// may then prove a necessary tunnel, never an unrelated longer detour.
		long dx = (long) objective.getX() - node.feet().getX();
		long dz = (long) objective.getZ() - node.feet().getZ();
		if (exceedsManhattanHorizon(dx, dz, horizon)) {
			return false;
		}

		int allowedVertical = Math.min(
				capabilities.goalVerticalRange(),
				(int) Math.floor(Math.sqrt(capabilities.goalRangeSquared())));
		int requiredRise = Math.max(
				0,
				objective.getY() - node.feet().getY() - allowedVertical);
		int maximumUsefulRise = Math.max(
				0,
				objective.getY() + allowedVertical - node.feet().getY());
		int requiredDrop = Math.max(
				0,
				node.feet().getY() - objective.getY() - allowedVertical);
		int maximumDropPerStep = Math.max(0, capabilities.maxSafeDrop());
		if (requiredRise > MAX_VERIFIED_VERTICAL_FRONTIER
				|| requiredDrop > MAX_VERIFIED_VERTICAL_FRONTIER
				|| requiredDrop > 0 && maximumDropPerStep <= 0) {
			return false;
		}

		// A one-axis objective produces the same route for both axis orderings. Do
		// not spend the shared rolling-proof allowance twice on that duplicate.
		Set<List<Direction>> routes = new LinkedHashSet<>(2);
		routes.add(axisOrderedRoute(dx, dz, true, horizon));
		routes.add(axisOrderedRoute(dx, dz, false, horizon));
		int routeIndex = 0;

		for (List<Direction> route : routes) {
			routeIndex++;
			if (route.isEmpty() || route.size() > horizon) {
				continue;
			}

			if (requiredRise > route.size()) {
				// Excavation can climb at most one block per horizontal transition.
				// A steeper ascent requires pillar/build-up capabilities instead.
				continue;
			}

			long maximumRouteDrop = (long) route.size() * maximumDropPerStep;
			if (requiredDrop > maximumRouteDrop) {
				continue;
			}

			if (requiredRise > 0) {
				int routesRemainingIncludingCurrent = routes.size() - routeIndex + 1;
				int remainingBudget = verificationBudget.remaining();
				int minimumCompleteProbe = route.size();
				if (remainingBudget < minimumCompleteProbe) {
					continue;
				}

				// Keep enough of the shared cap for another distinct axis ordering when
				// both can receive at least one complete pass. Within this slice the
				// dynamic proof explores near-feasible level/rise choices, rather than
				// letting one impossible early/late schedule consume the whole budget.
				int fairShare = (long) remainingBudget
						>= (long) minimumCompleteProbe * routesRemainingIncludingCurrent
						? remainingBudget / routesRemainingIncludingCurrent
						: remainingBudget;
				int attemptLimit = Math.min(
						fairShare,
						Math.max(minimumCompleteProbe, minimumCompleteProbe * 4));
				VerificationAttemptBudget attemptBudget = new VerificationAttemptBudget(
						verificationBudget,
						attemptLimit);
				if (probeAscendingExcavationContinuation(
						terrain,
						node,
						objective,
						capabilities,
						route,
						requiredRise,
						Math.min(maximumUsefulRise, route.size()),
						forbiddenActions,
						attemptBudget)) {
					return true;
				}
				continue;
			}

			if (probeExcavationContinuation(
					terrain,
					node,
					objective,
					capabilities,
					route,
					requiredDrop,
					true,
					forbiddenActions,
					verificationBudget)
					|| probeExcavationContinuation(
							terrain,
							node,
							objective,
							capabilities,
							route,
							requiredDrop,
							false,
							forbiddenActions,
							verificationBudget)) {
				return true;
			}
		}

        // The local stage need not reach a bend beyond its search radius. Prove
        // the entire remaining same-level monotonic route before any excavation.
        // Each split uses precisely the original Manhattan length; each cell is
        // charged by the existing verifier to the same shared work allowance.
        // No turn proof grants a new mutation, reach, drop or construction.
        if (requiredRise == 0 && requiredDrop == 0
                && node.feet().getY() == objective.getY()
                && dx != 0L && dz != 0L && verificationBudget.hasRemaining()) {
            for (boolean splitX : new boolean[]{true, false}) {
                long length = Math.abs(splitX ? dx : dz);
                long other = Math.abs(splitX ? dz : dx);
                Direction axis = splitX ? (dx > 0 ? Direction.EAST : Direction.WEST)
                        : (dz > 0 ? Direction.SOUTH : Direction.NORTH);
                Direction cross = splitX ? (dz > 0 ? Direction.SOUTH : Direction.NORTH)
                        : (dx > 0 ? Direction.EAST : Direction.WEST);
                for (long split = length - 1; split > 0 && verificationBudget.hasRemaining(); split--) {
                    List<Direction> route = new ArrayList<>((int) (length + other));
                    appendSteps(route, axis, split, horizon);
                    appendSteps(route, cross, other, horizon);
                    appendSteps(route, axis, length - split, horizon);
                    if (probeExcavationContinuation(terrain, node, objective, capabilities, route,
                            0, false, forbiddenActions, verificationBudget)) {
                        return true;
                    }
                }
            }
        }

		return false;
	}

	/**
	 * Proves a staged ascending tunnel without granting any reach the local
	 * planner does not have. Each transition moves exactly one horizontal block
	 * and climbs by zero or one. A climb requires the source's swept overhead
	 * cell to be clear before the move; only the destination feet/head column may
	 * be opened or mined from that source.
	 *
	 * <p>The frontier is a bounded dynamic program over the number of rises used.
	 * This covers mixed/irregular stair profiles that neither an all-early nor an
	 * all-late schedule can solve, while the per-route slice and shared verification
	 * budget keep the proof finite.</p>
	 */
	private static boolean probeAscendingExcavationContinuation(
			TerrainView terrain,
			Node node,
			BlockPos objective,
			Capabilities capabilities,
			List<Direction> route,
			int requiredRise,
			int maximumUsefulRise,
			Set<TerrainActionKey> forbiddenActions,
			VerificationAttemptBudget attemptBudget) {
		int verificationActionLimit = (int) Math.min(
				MAX_VERIFICATION_STEPS,
				(long) node.depth() + (long) capabilities.maxActions() * 4L);
		List<ExcavationProofState> frontier = new ArrayList<>();
		frontier.add(new ExcavationProofState(
				node.feet().toImmutable(),
				immutableOverlay(node.broken()),
				immutableOverlay(node.opened()),
				node.depth(),
				node.breaks(),
				0));

		for (int step = 0; step < route.size(); step++) {
			int stepsRemainingIncludingCurrent = route.size() - step;
			Map<Integer, List<ExcavationProofState>> nextByRise = new HashMap<>();
			frontier.sort(Comparator
					.comparingInt((ExcavationProofState state) ->
							Math.abs(objective.getY() - state.feet().getY()))
					.thenComparingInt(ExcavationProofState::usedBreaks)
					.thenComparingInt(ExcavationProofState::usedActions));

			for (ExcavationProofState state : frontier) {
				if (!attemptBudget.tryConsume()) {
					return false;
				}

				int remainingRequiredRise = Math.max(0, requiredRise - state.rises());
				boolean preferRise = remainingRequiredRise > 0
						&& (long) remainingRequiredRise * 2L >= stepsRemainingIncludingCurrent;

				for (int choice = 0; choice < 2; choice++) {
					boolean rising = choice == 0 ? preferRise : !preferRise;
					int stepsAfterCurrent = stepsRemainingIncludingCurrent - 1;
					if (rising) {
						if (state.rises() >= maximumUsefulRise
								|| Math.max(0, requiredRise - state.rises() - 1) > stepsAfterCurrent) {
							continue;
						}
					} else if (remainingRequiredRise > stepsAfterCurrent) {
						continue;
					}

					ExcavationProofState advanced = advanceAscendingExcavationProof(
							terrain,
							node,
							capabilities,
							state,
							route.get(step),
							rising,
							verificationActionLimit,
							forbiddenActions);
					if (advanced == null) {
						continue;
					}

					if (advanced.rises() >= requiredRise
							&& isVirtualGoal(
									terrain,
									advanced.feet(),
									objective,
									capabilities,
									node.placed(),
									advanced.broken(),
									advanced.opened())) {
						return true;
					}

					rememberExcavationProofState(nextByRise, advanced);
				}
			}

			if (nextByRise.isEmpty()) {
				return false;
			}

			frontier = nextByRise.values().stream()
					.flatMap(List::stream)
					.collect(java.util.stream.Collectors.toCollection(ArrayList::new));
		}

		return frontier.stream().anyMatch(state -> state.rises() >= requiredRise
				&& isVirtualGoal(
						terrain,
						state.feet(),
						objective,
						capabilities,
						node.placed(),
						state.broken(),
						state.opened()));
	}

	private static ExcavationProofState advanceAscendingExcavationProof(
			TerrainView terrain,
			Node node,
			Capabilities capabilities,
			ExcavationProofState state,
			Direction direction,
			boolean rising,
			int verificationActionLimit,
			Set<TerrainActionKey> forbiddenActions) {
		BlockPos source = state.feet();
		BlockPos stand = source.offset(direction).up(rising ? 1 : 0);
		CopyOnWriteLongSet broken = new CopyOnWriteLongSet(state.broken());
		CopyOnWriteLongSet opened = new CopyOnWriteLongSet(state.opened());
		int usedActions = state.usedActions();
		int usedBreaks = state.usedBreaks();
		if (rising) {
			VerificationClearance overhead = resolveVerificationClearance(
					terrain,
					node.placed(),
					broken,
					opened,
					source.up(2),
					source,
					stand,
					usedBreaks,
					capabilities,
					forbiddenActions);
			if (overhead == null) {
				return null;
			}
			usedBreaks = overhead.breaks();
			usedActions += overhead.actions();
		}

		Cell floor = virtualCell(
				terrain,
				node.placed(),
				broken,
				opened,
				stand.down());
		if (!floor.loaded()
				|| !floor.solid()
				|| floor.hazardous()
				|| terrain.occupied(stand)) {
			return null;
		}

		for (BlockPos clearance : List.of(stand.up(), stand)) {
			Cell cell = virtualCell(terrain, node.placed(), broken, opened, clearance);
			if (!cell.loaded() || cell.hazardous()) {
				return null;
			}
			if (cell.passable()) {
				continue;
			}
			if (node.placed().contains(clearance.asLong())) {
				return null;
			}

			if (capabilities.canOpen() && terrain.verificationOpenable(clearance)) {
				if (isForbiddenAction(
						forbiddenActions,
						ActionType.OPEN,
						clearance,
						source,
						stand)) {
					return null;
				}

				opened.add(clearance.asLong());
				BlockPos companion = terrain.openCompanion(clearance);
				if (companion != null) {
					opened.add(companion.asLong());
				}
				usedActions++;
			} else {
				BreakTier tier = terrain.verificationBreakTier(
						clearance,
						capabilities.maxBreakTier());
				if (!capabilities.canBreak()
						|| tier == BreakTier.NONE
						|| usedBreaks >= capabilities.maxBreaks()
						|| isForbiddenAction(
								forbiddenActions,
								ActionType.BREAK,
								clearance,
								source,
								stand)) {
					return null;
				}

				addBrokenWithCompanion(terrain, broken, clearance);
				usedActions++;
				usedBreaks++;
			}
		}

		if (isForbiddenAction(
				forbiddenActions,
				ActionType.MOVE,
				stand,
				source,
				stand)) {
			return null;
		}

		usedActions++;
		if (usedActions > verificationActionLimit
				|| usedBreaks > capabilities.maxBreaks()
				|| !terrain.bodyClear(stand, node.placed(), broken, opened)) {
			return null;
		}

		return new ExcavationProofState(
				stand.toImmutable(),
				broken.snapshot(),
				opened.snapshot(),
				usedActions,
				usedBreaks,
				state.rises() + (rising ? 1 : 0));
	}

	private static void rememberExcavationProofState(
			Map<Integer, List<ExcavationProofState>> statesByRise,
			ExcavationProofState candidate) {
		List<ExcavationProofState> states = statesByRise.computeIfAbsent(
				candidate.rises(),
				ignored -> new ArrayList<>());
		for (ExcavationProofState state : states) {
			if (state.usedActions() <= candidate.usedActions()
					&& state.usedBreaks() <= candidate.usedBreaks()) {
				return;
			}
		}

		states.removeIf(state -> candidate.usedActions() <= state.usedActions()
				&& candidate.usedBreaks() <= state.usedBreaks());
		states.add(candidate);
	}

	private static boolean probeExcavationContinuation(
			TerrainView terrain,
			Node node,
			BlockPos objective,
			Capabilities capabilities,
			List<Direction> route,
			int requiredDrop,
			boolean dropEarly,
			Set<TerrainActionKey> forbiddenActions,
			VerificationBudget verificationBudget) {
		BlockPos.Mutable cursor = node.feet().mutableCopy();
		CopyOnWriteLongSet broken = new CopyOnWriteLongSet(node.broken());
		CopyOnWriteLongSet opened = new CopyOnWriteLongSet(node.opened());
		int usedActions = node.depth();
		int usedBreaks = node.breaks();
		int verificationActionLimit = (int) Math.min(
				MAX_VERIFICATION_STEPS,
				(long) node.depth() + (long) capabilities.maxActions() * 4L);
		int remainingDrop = requiredDrop;
		int maximumDropPerStep = Math.max(0, capabilities.maxSafeDrop());

		for (int step = 0; step < route.size(); step++) {
			if (!verificationBudget.tryConsume()) {
				return false;
			}

			BlockPos source = cursor.toImmutable();
			cursor.move(route.get(step));
			int stepsRemainingIncludingCurrent = route.size() - step;
			int scheduledDrop = dropEarly
					? Math.min(maximumDropPerStep, remainingDrop)
					: Math.max(
							0,
							remainingDrop - (stepsRemainingIncludingCurrent - 1) * maximumDropPerStep);
			if (scheduledDrop > 0) {
				cursor.move(Direction.DOWN, scheduledDrop);
				remainingDrop -= scheduledDrop;
			}

			BlockPos stand = cursor.toImmutable();
			if (scheduledDrop > 0) {
				BlockPos entryHatch = new BlockPos(
						stand.getX(), source.getY() - 1, stand.getZ());
				if (terrain.isDropTrapdoor(entryHatch)) {
					return false;
				}
			}
			if (scheduledDrop > 0
					&& !hasClearVerifiedDropEnvelope(
							terrain,
							node.placed(),
							broken,
							opened,
							source,
							stand)) {
				return false;
			}

			if (scheduledDrop > 1
					&& (!isClearLoadedCell(virtualCell(terrain, node.placed(), broken, opened, stand))
							|| !isClearLoadedCell(virtualCell(
									terrain,
									node.placed(),
									broken,
									opened,
									stand.up())))) {
				// The live planner cannot reach into a deep landing column to clear it
				// from the upper ledge. Only an already-open destination can justify a
				// two-or-more-block drop in a rolling excavation proof.
				return false;
			}

			Cell floor = virtualCell(terrain, node.placed(), broken, opened, stand.down());
			if (!floor.loaded()
					|| !floor.solid()
					|| floor.hazardous()
					|| scheduledDrop < 2 && terrain.occupied(stand)) {
				return false;
			}

			for (BlockPos clearance : List.of(stand.up(), stand)) {
				Cell cell = virtualCell(terrain, node.placed(), broken, opened, clearance);
				if (!cell.loaded() || cell.hazardous()) {
					return false;
				}

				if (cell.passable()) {
					continue;
				}
				if (node.placed().contains(clearance.asLong())) {
					return false;
				}

				if (capabilities.canOpen() && terrain.verificationOpenable(clearance)) {
					if (isForbiddenAction(
							forbiddenActions,
							ActionType.OPEN,
							clearance,
							source,
							stand)) {
						return false;
					}

					opened.add(clearance.asLong());
					BlockPos companion = terrain.openCompanion(clearance);
					if (companion != null) {
						opened.add(companion.asLong());
					}
					usedActions++;
				} else {
					BreakTier tier = terrain.verificationBreakTier(clearance, capabilities.maxBreakTier());
					if (tier == BreakTier.NONE
							|| isForbiddenAction(
									forbiddenActions,
									ActionType.BREAK,
									clearance,
									source,
									stand)) {
						return false;
					}

					addBrokenWithCompanion(terrain, broken, clearance);
					usedActions++;
					usedBreaks++;
				}
			}

			BlockPos movementBlock = scheduledDrop >= 2
					? new BlockPos(stand.getX(), source.getY(), stand.getZ())
					: stand;
			if (isForbiddenAction(
					forbiddenActions,
					scheduledDrop >= 2 ? ActionType.DROP_DOWN : ActionType.MOVE,
					movementBlock,
					source,
					stand)) {
				return false;
			}

			usedActions++;
			if (scheduledDrop >= 2
					&& !terrain.dropBodyClear(
							source, stand, node.placed(), broken, opened, capabilities.maxSafeDrop())) {
				return false;
			}
			if (usedActions > verificationActionLimit
					|| usedBreaks > capabilities.maxBreaks()
					|| !terrain.bodyClear(stand, node.placed(), broken, opened)) {
				return false;
			}

			if (remainingDrop == 0
					&& isVirtualGoal(
							terrain,
							stand,
							objective,
							capabilities,
							node.placed(),
							broken,
							opened)) {
				return true;
			}
		}

		return remainingDrop == 0
				&& isVirtualGoal(
						terrain,
						cursor.toImmutable(),
						objective,
						capabilities,
						node.placed(),
						broken,
						opened);
	}

	private static boolean hasClearVerifiedDropEnvelope(
			TerrainView terrain,
			Set<Long> placed,
			Set<Long> broken,
			Set<Long> opened,
			BlockPos source,
			BlockPos stand) {
		for (int y = stand.getY() + 2; y <= source.getY() + 1; y++) {
			if (!isClearLoadedCell(virtualCell(
					terrain,
					placed,
					broken,
					opened,
					new BlockPos(stand.getX(), y, stand.getZ())))) {
				return false;
			}
		}

		return true;
	}

	private static boolean hasVerifiedConstructedContinuation(
			TerrainView terrain,
			Node node,
			BlockPos objective,
			Capabilities capabilities,
			Set<TerrainActionKey> forbiddenActions,
			VerificationBudget verificationBudget) {
		return hasVerifiedConstructedContinuation(
				terrain,
				node,
				objective,
				capabilities,
				forbiddenActions,
				new VerificationAttemptBudget(
						verificationBudget,
						verificationBudget == null ? 0 : verificationBudget.remaining()));
	}

	private static boolean hasVerifiedConstructedContinuation(
			TerrainView terrain,
			Node node,
			BlockPos objective,
			Capabilities capabilities,
			Set<TerrainActionKey> forbiddenActions,
			VerificationAttemptBudget verificationBudget) {
		if ((!capabilities.canPlaceSupport() && !capabilities.canBuildUp() && !capabilities.canPillar())
				|| !verificationBudget.hasRemaining()) {
			return false;
		}
		// Construction may prove its remaining route through ordinary OPEN actions,
		// but a later BREAK must never authorize placing an earlier bridge/step/pillar.
		// Breaching is selected separately and is executable only when BREAK is the
		// first mutation, so keep the rolling construction proof non-destructive.
		Capabilities continuationCapabilities = new Capabilities(
				capabilities.canPlaceSupport(),
				capabilities.canBuildUp(),
				capabilities.canPillar(),
				false,
				BreakTier.NONE,
				capabilities.canOpen(),
				capabilities.maxPlacements(),
				capabilities.maxBreaks(),
				capabilities.maxSafeDrop(),
				capabilities.horizontalRadius(),
				capabilities.verticalRange(),
				capabilities.maxExpandedNodes(),
				capabilities.maxActions(),
				capabilities.goalRangeSquared(),
				capabilities.goalVerticalRange());

		int horizontalHorizon = Math.min(
				MAX_VERIFIED_HORIZONTAL_FRONTIER,
				Math.max(capabilities.horizontalRadius(), capabilities.horizontalRadius() * 4));
		int verticalHorizon = Math.min(
				MAX_VERIFIED_VERTICAL_FRONTIER,
				Math.max(capabilities.verticalRange(), capabilities.verticalRange() * 4));
		if (horizontalHorizon <= 0 || verticalHorizon <= 0) {
			return false;
		}
		int verificationPlacementLimit = (int) Math.min(
				MAX_VERIFICATION_STEPS,
				(long) node.placements() + (long) capabilities.maxPlacements() * 4L);
		int verificationActionLimit = (int) Math.min(
				MAX_VERIFICATION_STEPS,
				(long) node.depth() + (long) capabilities.maxActions() * 4L);

		ConstructedProofState start = new ConstructedProofState(
				node.feet(),
				node.placed(),
				node.broken(),
				node.opened(),
				node.placements(),
				node.breaks(),
				node.depth());
		Comparator<ConstructedProofState> order = Comparator
				.comparingDouble((ConstructedProofState state) ->
						state.actions() + heuristic(state.feet(), objective) * 3.0D)
				.thenComparingDouble(state -> heuristic(state.feet(), objective))
				.thenComparingInt(ConstructedProofState::actions)
				.thenComparingLong(state -> state.feet().asLong());
		PriorityQueue<ConstructedProofState> open = new PriorityQueue<>(order);
		Map<ConstructedProofKey, Integer> bestActions = new HashMap<>();
		open.add(start);
		bestActions.put(constructedProofKey(start), start.actions());
		int generatedLimit = Math.max(
				1,
				Math.min(
						MAX_VERIFICATION_STEPS * CONSTRUCTED_VERIFICATION_GENERATED_MULTIPLIER,
						verificationBudget.remaining() * CONSTRUCTED_VERIFICATION_GENERATED_MULTIPLIER));
		SearchBudget generationBudget = new SearchBudget(generatedLimit);

		while (!open.isEmpty() && verificationBudget.tryConsume()) {
			ConstructedProofState current = open.poll();
			Integer knownActions = bestActions.get(constructedProofKey(current));
			if (knownActions == null || knownActions != current.actions()) {
				continue;
			}

			if (isVirtualGoal(
					terrain,
					current.feet(),
					objective,
					capabilities,
					current.placed(),
					current.broken(),
					current.opened())) {
				return true;
			}
			if (current.actions() >= verificationActionLimit) {
				continue;
			}

				int directionOrder = orderedDirectionOrder(current.feet(), objective);
				for (int directionIndex = 0; directionIndex < HORIZONTAL_DIRECTIONS.length; directionIndex++) {
					Direction direction = orderedDirectionAt(directionOrder, directionIndex);
					BlockPos horizontal = current.feet().offset(direction);
					enqueueConstructedVerificationTransition(
							terrain, open, bestActions, generationBudget, current,
							horizontal, MoveKind.LEVEL, node.feet(), objective,
							horizontalHorizon, verticalHorizon, verificationPlacementLimit,
							verificationActionLimit, continuationCapabilities, forbiddenActions);
					enqueueConstructedVerificationTransition(
							terrain, open, bestActions, generationBudget, current,
							horizontal.up(), MoveKind.UP, node.feet(), objective,
							horizontalHorizon, verticalHorizon, verificationPlacementLimit,
							verificationActionLimit, continuationCapabilities, forbiddenActions);

				int maximumDrop = Math.min(
						Math.max(0, capabilities.maxSafeDrop()),
						verticalHorizon);
				for (int drop = 1; drop <= maximumDrop; drop++) {
						enqueueConstructedVerificationTransition(
								terrain, open, bestActions, generationBudget, current,
								horizontal.down(drop), MoveKind.DOWN, node.feet(), objective,
								horizontalHorizon, verticalHorizon, verificationPlacementLimit,
								verificationActionLimit, continuationCapabilities, forbiddenActions);
					}
				}

				enqueueConstructedOpenAndDropTransitions(
						terrain, open, bestActions, generationBudget, current,
						node.feet(), objective, horizontalHorizon, verticalHorizon,
						verificationActionLimit, continuationCapabilities, forbiddenActions);
				enqueueConstructedPillarTransition(
						terrain, open, bestActions, generationBudget, current,
						node.feet(), objective, horizontalHorizon, verticalHorizon,
						verificationPlacementLimit, verificationActionLimit,
						continuationCapabilities, forbiddenActions);
		}

		return false;
	}

	private static void enqueueConstructedVerificationTransition(
			TerrainView terrain,
			PriorityQueue<ConstructedProofState> open,
			Map<ConstructedProofKey, Integer> bestActions,
			SearchBudget generationBudget,
			ConstructedProofState current,
			BlockPos stand,
			MoveKind moveKind,
			BlockPos proofStart,
			BlockPos objective,
			int horizontalHorizon,
			int verticalHorizon,
			int verificationPlacementLimit,
			int verificationActionLimit,
			Capabilities capabilities,
			Set<TerrainActionKey> forbiddenActions) {
		if (current.feet().equals(stand)
				|| !insideConstructedVerificationBounds(
						stand, proofStart, horizontalHorizon, verticalHorizon)) {
			return;
		}

		BlockPos source = current.feet();
		if (moveKind == MoveKind.DOWN) {
			BlockPos entryHatch = new BlockPos(
					stand.getX(),
					source.getY() - 1,
					stand.getZ());
			if (terrain.isDropTrapdoor(entryHatch)) {
				// Keep every hatch traversal represented by the atomic serialized action,
				// including already-open follower entries. Ordinary DOWN would bypass its
				// failed-action key and undercount the verified action budget.
				return;
			}
		}
		int verticalDescent = source.getY() - stand.getY();
		boolean deepDrop = moveKind == MoveKind.DOWN && verticalDescent >= 2;
		if (moveKind == MoveKind.DOWN
				&& !hasClearVerifiedDropEnvelope(
						terrain,
						current.placed(),
						current.broken(),
						current.opened(),
						source,
						stand)) {
			return;
		}

		Set<Long> placed = current.placed();
		Set<Long> broken = current.broken();
		Set<Long> opened = current.opened();
		int placements = current.placements();
		int breaks = current.breaks();
		int actions = current.actions();

		if (moveKind == MoveKind.UP) {
			ConstructedClearance overhead = clearConstructedVerificationCell(
					terrain, placed, broken, opened, source.up(2), source, stand,
					breaks, actions, capabilities, forbiddenActions, false);
			if (overhead == null) {
				return;
			}
			broken = overhead.broken();
			opened = overhead.opened();
			breaks = overhead.breaks();
			actions = overhead.actions();
		}

		Cell feetCell = virtualCell(terrain, placed, broken, opened, stand);
		Cell headCell = virtualCell(terrain, placed, broken, opened, stand.up());
		if (!feetCell.loaded()
				|| !headCell.loaded()
				|| feetCell.hazardous()
				|| headCell.hazardous()
				|| !deepDrop && terrain.occupied(stand)) {
			return;
		}
		if (verticalDescent > 1 && (!feetCell.passable() || !headCell.passable())) {
			return;
		}

		Cell floor = virtualCell(terrain, placed, broken, opened, stand.down());
		if (!floor.loaded() || floor.hazardous()) {
			return;
		}
		if (containsPacked(placed, stand.down().asLong())) {
			// Every constructed proof is a simple continuation. Walking back onto an
			// earlier virtual support only creates exponentially many loop-shaped
			// overlays and can never be required to reach a new loaded frontier.
			return;
		}
		if (!floor.solid()) {
			boolean canPlace = moveKind == MoveKind.UP
					? capabilities.canBuildUp()
					: capabilities.canPlaceSupport();
			BlockPos placement = stand.down();
			ActionType placementType = moveKind == MoveKind.UP
					? ActionType.PLACE_STEP
					: ActionType.PLACE_BRIDGE;
			if (!canPlace
					|| placements >= verificationPlacementLimit
					|| !floor.buildable()
					|| terrain.blockOccupied(placement)
					|| moveKind == MoveKind.DOWN && verticalDescent > 1
					|| placement.getX() == objective.getX()
							&& placement.getZ() == objective.getZ()
					|| isForbiddenAction(
							forbiddenActions,
							placementType,
							placement,
							source,
							stand)) {
				return;
			}
			placed = copyAndAdd(placed, placement.asLong());
			placements++;
			actions++;
		}

		for (BlockPos clearance : List.of(stand.up(), stand)) {
			ConstructedClearance result = clearConstructedVerificationCell(
					terrain, placed, broken, opened, clearance, source, stand,
					breaks, actions, capabilities, forbiddenActions, false);
			if (result == null) {
				return;
			}
			broken = result.broken();
			opened = result.opened();
			breaks = result.breaks();
			actions = result.actions();
		}

		if (deepDrop && !terrain.dropBodyClear(
				source, stand, placed, broken, opened, capabilities.maxSafeDrop())) {
			return;
		}
		BlockPos movementBlock = deepDrop
				? new BlockPos(stand.getX(), source.getY(), stand.getZ())
				: stand;
		if (isForbiddenAction(
				forbiddenActions,
				deepDrop ? ActionType.DROP_DOWN : ActionType.MOVE,
				movementBlock,
				source,
				stand)
				|| ++actions > verificationActionLimit
				|| placements > verificationPlacementLimit
				|| breaks > capabilities.maxBreaks()
				|| !terrain.bodyClear(stand, placed, broken, opened)) {
			return;
		}

		enqueueConstructedProofState(
				open,
				bestActions,
				generationBudget,
				new ConstructedProofState(
						stand.toImmutable(),
						placed,
						broken,
						opened,
						placements,
						breaks,
						actions));
	}

	/**
	 * Mirrors the live planner's serialized hatch descent in rolling proof. A
	 * closed hatch may only be opened directly underfoot and must pass the
	 * loaded/protection/fluid-aware verification policy; an adjacent hatch is
	 * usable only when it is already open. Opening (when needed), entering the
	 * shaft, and landing remain one action so proof cannot bypass claim or action
	 * limits that the executor must obey later.
	 */
	private static void enqueueConstructedOpenAndDropTransitions(
			TerrainView terrain,
			PriorityQueue<ConstructedProofState> open,
			Map<ConstructedProofKey, Integer> bestActions,
			SearchBudget generationBudget,
			ConstructedProofState current,
			BlockPos proofStart,
			BlockPos objective,
			int horizontalHorizon,
			int verticalHorizon,
			int verificationActionLimit,
			Capabilities capabilities,
			Set<TerrainActionKey> forbiddenActions) {
		int maximumDrop = Math.min(
				Math.max(0, capabilities.maxSafeDrop()),
				Math.max(0, verticalHorizon));
		if (maximumDrop <= 0 || current.actions() >= verificationActionLimit) {
			return;
		}

			BlockPos actionSource = current.feet();
			int entryDirectionOrder = orderedDirectionOrder(actionSource, objective);

			for (int entryIndex = 0; entryIndex <= HORIZONTAL_DIRECTIONS.length; entryIndex++) {
				BlockPos entry = entryIndex == 0
						? actionSource
						: actionSource.offset(orderedDirectionAt(entryDirectionOrder, entryIndex - 1));
			BlockPos hatch = entry.down();
			long hatchKey = hatch.asLong();
			Cell hatchCell = virtualCell(
					terrain,
					current.placed(),
					current.broken(),
					current.opened(),
					hatch);
			boolean alreadyOpen = hatchCell.loaded()
					&& hatchCell.passable()
					&& !hatchCell.solid()
					&& !hatchCell.openable();
			boolean mayOpen = !alreadyOpen
					&& entry.equals(actionSource)
					&& capabilities.canOpen()
					&& terrain.verificationOpenable(hatch);
			if (current.placed().contains(hatchKey)
					|| current.broken().contains(hatchKey)
					|| !terrain.isDropTrapdoor(hatch)
					|| !hatchCell.loaded()
					|| hatchCell.hazardous()
					|| !alreadyOpen && !mayOpen
					|| !entry.equals(actionSource) && !alreadyOpen) {
				continue;
			}

			Cell entryFeet = virtualCell(
					terrain,
					current.placed(),
					current.broken(),
					current.opened(),
					entry);
			Cell entryHead = virtualCell(
					terrain,
					current.placed(),
					current.broken(),
					current.opened(),
					entry.up());
			if (!isClearLoadedCell(entryFeet)
					|| !isClearLoadedCell(entryHead)
					|| terrain.blockOccupied(entry)) {
				continue;
			}

			Set<Long> immutableOpened = copyAndAdd(current.opened(), hatchKey);
			for (int drop = 1; drop <= maximumDrop; drop++) {
				BlockPos landing = entry.down(drop);
				if (!insideConstructedVerificationBounds(
						landing, proofStart, horizontalHorizon, verticalHorizon)) {
					continue;
				}

				Cell landingFloor = virtualCell(
						terrain,
						current.placed(),
						current.broken(),
						immutableOpened,
						landing.down());
				if (!landingFloor.loaded() || !landingFloor.solid() || landingFloor.hazardous()) {
					continue;
				}

				boolean clearColumn = true;
				for (int y = landing.getY(); y < entry.getY(); y++) {
					BlockPos sweptCell = new BlockPos(entry.getX(), y, entry.getZ());
					Cell cell = virtualCell(
							terrain,
							current.placed(),
							current.broken(),
							immutableOpened,
							sweptCell);
					if (!isClearLoadedCell(cell) || terrain.blockOccupied(sweptCell)) {
						clearColumn = false;
						break;
					}
				}

				if (!clearColumn
						|| !terrain.openDropEntryClear(
								actionSource,
								entry,
								current.placed(),
								current.broken(),
								immutableOpened)
						|| !terrain.bodyClear(
								landing,
								current.placed(),
								current.broken(),
								immutableOpened)
						|| !terrain.openDropBodyClear(
								entry,
								landing,
								current.placed(),
								current.broken(),
								immutableOpened)
						|| isForbiddenAction(
								forbiddenActions,
								ActionType.OPEN_AND_DROP,
								hatch,
								actionSource,
								landing)) {
					continue;
				}

				int actions = current.actions() + 1;
				if (actions > verificationActionLimit) {
					return;
				}
				enqueueConstructedProofState(
						open,
						bestActions,
						generationBudget,
						new ConstructedProofState(
								landing.toImmutable(),
								current.placed(),
								current.broken(),
								immutableOpened,
								current.placements(),
								current.breaks(),
								actions));
				break;
			}
		}
	}

	private static void enqueueConstructedPillarTransition(
			TerrainView terrain,
			PriorityQueue<ConstructedProofState> open,
			Map<ConstructedProofKey, Integer> bestActions,
			SearchBudget generationBudget,
			ConstructedProofState current,
			BlockPos proofStart,
			BlockPos objective,
			int horizontalHorizon,
			int verticalHorizon,
			int verificationPlacementLimit,
			int verificationActionLimit,
			Capabilities capabilities,
			Set<TerrainActionKey> forbiddenActions) {
		if (!capabilities.canPillar()
				|| current.placements() >= verificationPlacementLimit
				|| current.actions() >= verificationActionLimit) {
			return;
		}

		BlockPos source = current.feet();
		BlockPos stand = source.up();
		if (!insideConstructedVerificationBounds(
				stand, proofStart, horizontalHorizon, verticalHorizon)) {
			return;
		}

		Set<Long> placed = current.placed();
		Set<Long> broken = current.broken();
		Set<Long> opened = current.opened();
		int breaks = current.breaks();
		int actions = current.actions();
		Cell placementCell = virtualCell(terrain, placed, broken, opened, source);
		Cell standCell = virtualCell(terrain, placed, broken, opened, stand);
		Cell headCell = virtualCell(terrain, placed, broken, opened, stand.up());
		if (!placementCell.loaded()
				|| !standCell.loaded()
				|| !headCell.loaded()
				|| placementCell.hazardous()
				|| !placementCell.passable()
				|| terrain.occupied(stand)
				|| terrain.blockOccupied(source)) {
			return;
		}

		if (containsPacked(opened, source.asLong()) && !containsPacked(broken, source.asLong())) {
			ConstructedClearance removedDoor = clearConstructedVerificationCell(
					terrain, placed, broken, opened, source, source, stand,
					breaks, actions, capabilities, forbiddenActions, true);
			if (removedDoor == null || !removedDoor.broken().contains(source.asLong())) {
				return;
			}
			broken = removedDoor.broken();
			opened = removedDoor.opened();
			breaks = removedDoor.breaks();
			actions = removedDoor.actions();
		} else if (!containsPacked(broken, source.asLong()) && !terrain.pillarBuildable(source)) {
			return;
		}

		for (BlockPos clearance : List.of(stand.up(), stand)) {
			ConstructedClearance result = clearConstructedVerificationCell(
					terrain, placed, broken, opened, clearance, source, stand,
					breaks, actions, capabilities, forbiddenActions, false);
			if (result == null) {
				return;
			}
			broken = result.broken();
			opened = result.opened();
			breaks = result.breaks();
			actions = result.actions();
		}

		if (isForbiddenAction(
				forbiddenActions,
				ActionType.PILLAR_UP,
				source,
				source,
				stand)
				|| ++actions > verificationActionLimit
				|| breaks > capabilities.maxBreaks()) {
			return;
		}

		placed = copyAndAdd(placed, source.asLong());
		if (!terrain.bodyClear(stand, placed, broken, opened)) {
			return;
		}
		enqueueConstructedProofState(
				open,
				bestActions,
				generationBudget,
				new ConstructedProofState(
						stand.toImmutable(),
						placed,
						broken,
						opened,
						current.placements() + 1,
						breaks,
						actions));
	}

	private static ConstructedClearance clearConstructedVerificationCell(
			TerrainView terrain,
			Set<Long> placed,
			Set<Long> broken,
			Set<Long> opened,
			BlockPos pos,
			BlockPos source,
			BlockPos stand,
			int currentBreaks,
			int currentActions,
			Capabilities capabilities,
			Set<TerrainActionKey> forbiddenActions,
			boolean forceBreakOpened) {
		Cell cell = virtualCell(terrain, placed, broken, opened, pos);
		if (!cell.loaded() || cell.hazardous()) {
			return null;
		}
		if (cell.passable() && !(forceBreakOpened && containsPacked(opened, pos.asLong()))) {
			return new ConstructedClearance(broken, opened, currentBreaks, currentActions);
		}
		if (containsPacked(placed, pos.asLong())) {
			return null;
		}

		if (!forceBreakOpened
				&& capabilities.canOpen()
				&& terrain.verificationOpenable(pos)) {
			if (hasForbiddenActionForBlock(forbiddenActions, ActionType.OPEN, pos)) {
				return null;
			}
			Set<Long> nextOpened = copyAndAdd(opened, pos.asLong());
			BlockPos companion = terrain.openCompanion(pos);
			if (companion != null) {
				nextOpened = copyAndAdd(nextOpened, companion.asLong());
			}
			return new ConstructedClearance(
					broken, nextOpened, currentBreaks, currentActions + 1);
		}

		BreakTier tier = terrain.verificationBreakTier(pos, capabilities.maxBreakTier());
		if (!capabilities.canBreak()
				|| tier == BreakTier.NONE
				|| currentBreaks >= capabilities.maxBreaks()
				|| isForbiddenAction(
						forbiddenActions, ActionType.BREAK, pos, source, stand)) {
			return null;
		}
		Set<Long> nextBroken = copyAndBreak(terrain, broken, pos);
		return new ConstructedClearance(
				nextBroken, opened, currentBreaks + 1, currentActions + 1);
	}

	private static void enqueueConstructedProofState(
			PriorityQueue<ConstructedProofState> open,
			Map<ConstructedProofKey, Integer> bestActions,
			SearchBudget generationBudget,
			ConstructedProofState candidate) {
		ConstructedProofKey key = constructedProofKey(candidate);
		Integer knownActions = bestActions.get(key);
		if (knownActions != null && knownActions <= candidate.actions()) {
			return;
		}
		if (!generationBudget.tryConsume()) {
			return;
		}
		bestActions.put(key, candidate.actions());
		open.add(candidate);
	}

	private static ConstructedProofKey constructedProofKey(ConstructedProofState state) {
		return new ConstructedProofKey(
				state.feet(), state.placed(), state.broken(), state.opened());
	}

	private static boolean insideConstructedVerificationBounds(
			BlockPos pos,
			BlockPos start,
			int horizontalHorizon,
			int verticalHorizon) {
		return Math.max(
				Math.abs(pos.getX() - start.getX()),
				Math.abs(pos.getZ() - start.getZ())) <= horizontalHorizon
				&& Math.abs(pos.getY() - start.getY()) <= verticalHorizon;
	}

	private static List<Direction> axisOrderedRoute(long dx, long dz, boolean xFirst, int maximumSteps) {
		int limit = Math.max(0, Math.min(MAX_VERIFIED_HORIZONTAL_FRONTIER, maximumSteps));
		List<Direction> route = new ArrayList<>(limit);
		if (xFirst) {
			appendSteps(route, dx > 0 ? Direction.EAST : Direction.WEST, Math.abs(dx), limit);
			appendSteps(route, dz > 0 ? Direction.SOUTH : Direction.NORTH, Math.abs(dz), limit);
		} else {
			appendSteps(route, dz > 0 ? Direction.SOUTH : Direction.NORTH, Math.abs(dz), limit);
			appendSteps(route, dx > 0 ? Direction.EAST : Direction.WEST, Math.abs(dx), limit);
		}
		return List.copyOf(route);
	}

	private static void appendSteps(
			List<Direction> route,
			Direction direction,
			long count,
			int maximumSteps) {
		long remaining = Math.max(0L, (long) maximumSteps - route.size());
		int boundedCount = (int) Math.min(Math.max(0L, count), remaining);
		for (int index = 0; index < boundedCount; index++) {
			route.add(direction);
		}
	}

	private static boolean exceedsManhattanHorizon(long dx, long dz, int horizon) {
		long safeHorizon = Math.max(0, horizon);
		long absoluteX = Math.abs(dx);
		long absoluteZ = Math.abs(dz);
		return absoluteX > safeHorizon || absoluteZ > safeHorizon - absoluteX;
	}

	private static boolean hasVerifiedVerticalContinuation(
			TerrainView terrain,
			Node node,
			BlockPos objective,
			Capabilities capabilities,
			Set<TerrainActionKey> forbiddenActions,
			VerificationAttemptBudget constructedAttemptBudget) {
		if (!capabilities.canPillar()
				|| !constructedAttemptBudget.hasRemaining()
				|| objective.getY() <= node.feet().getY() + 1) {
			return false;
		}

		double dx = (double) node.feet().getX() - objective.getX();
		double dz = (double) node.feet().getZ() - objective.getZ();
		double horizontalSquared = dx * dx + dz * dz;

		int allowedVertical = Math.min(
				capabilities.goalVerticalRange(),
				(int) Math.floor(Math.sqrt(Math.max(0.0D, capabilities.goalRangeSquared() - horizontalSquared))));
		int requiredRise = objective.getY() - node.feet().getY() - allowedVertical;
		int horizon = Math.min(
				MAX_VERIFIED_VERTICAL_FRONTIER,
				Math.max(capabilities.verticalRange(), capabilities.verticalRange() * 4));
		if (requiredRise <= 0 || requiredRise > horizon) {
			return false;
		}

		BlockPos.Mutable cursor = node.feet().mutableCopy();
		CopyOnWriteLongSet placed = new CopyOnWriteLongSet(node.placed());
		CopyOnWriteLongSet broken = new CopyOnWriteLongSet(node.broken());
		CopyOnWriteLongSet opened = new CopyOnWriteLongSet(node.opened());
		int breaks = node.breaks();
		for (int step = 0; step < requiredRise; step++) {
			if (!constructedAttemptBudget.tryConsume()) {
				return false;
			}

			BlockPos placement = cursor.toImmutable();
			BlockPos stand = placement.up();
			BlockPos head = stand.up();
			Cell placementCell = virtualCell(terrain, placed, broken, opened, placement);

			if (!placementCell.loaded()
					|| placementCell.hazardous()
					|| !placementCell.passable()
					|| terrain.blockOccupied(placement)) {
				return false;
			}

			if (containsPacked(opened, placement.asLong())) {
				BreakTier placementTier = terrain.verificationBreakTier(
						placement,
						capabilities.maxBreakTier());
				if (!capabilities.canBreak()
						|| placementTier == BreakTier.NONE
						|| breaks >= capabilities.maxBreaks()
						|| isForbiddenAction(
								forbiddenActions,
								ActionType.BREAK,
								placement,
								placement,
								stand)) {
					return false;
				}

				addBrokenWithCompanion(terrain, broken, placement);
				breaks++;
			} else if (!containsPacked(broken, placement.asLong()) && !terrain.pillarBuildable(placement)) {
				return false;
			}

			for (BlockPos clearance : List.of(head, stand)) {
				Cell cell = virtualCell(terrain, placed, broken, opened, clearance);
				if (!cell.loaded() || cell.hazardous()) {
					return false;
				}

				if (cell.passable()) {
					continue;
				}
				if (containsPacked(placed, clearance.asLong())) {
					return false;
				}

				BreakTier verificationTier = terrain.verificationBreakTier(
						clearance,
						capabilities.maxBreakTier());
				boolean canBreak = capabilities.canBreak()
						&& verificationTier != BreakTier.NONE
						&& breaks < capabilities.maxBreaks();
				boolean mustRemoveForHigherPillar = objective.getY() > clearance.getY() + 1;
				boolean canOpen = capabilities.canOpen() && !mustRemoveForHigherPillar
						&& terrain.verificationOpenable(clearance);
				boolean canClear = canBreak || canOpen;
				if (!canClear) {
					return false;
				}

				if (canOpen) {
					if (isForbiddenAction(
							forbiddenActions,
							ActionType.OPEN,
							clearance,
							placement,
							stand)) {
						return false;
					}
					opened.add(clearance.asLong());
					BlockPos companion = terrain.openCompanion(clearance);
					if (companion != null) {
						opened.add(companion.asLong());
					}
				} else {
					if (isForbiddenAction(
							forbiddenActions,
							ActionType.BREAK,
							clearance,
							placement,
							stand)) {
						return false;
					}
					addBrokenWithCompanion(terrain, broken, clearance);
					breaks++;
				}
			}

			if (isForbiddenAction(
					forbiddenActions,
					ActionType.PILLAR_UP,
					placement,
					placement,
					stand)) {
				return false;
			}

			placed.add(placement.asLong());
			if (!terrain.bodyClear(stand, placed, broken, opened)) {
				return false;
			}

			cursor.move(Direction.UP);
		}

		BlockPos verifiedTop = cursor.toImmutable();
		if (isVirtualGoal(terrain, verifiedTop, objective, capabilities, placed, broken, opened)) {
			return true;
		}

		Node verifiedTopNode = new Node(
				verifiedTop,
				node,
				List.of(),
				placed.snapshot(),
				broken.snapshot(),
				opened.snapshot(),
				node.placements() + requiredRise,
				breaks,
				node.depth(),
				node.cost(),
				heuristic(verifiedTop, objective));
		return hasVerifiedConstructedContinuation(
				terrain,
				verifiedTopNode,
				objective,
				capabilities,
				forbiddenActions,
				constructedAttemptBudget);
	}

	private static boolean isBetterFallback(Node candidate, Node currentBest, BlockPos objective) {
		boolean candidateNatural = isPureNatural(candidate);
		boolean currentNatural = isPureNatural(currentBest);
		if (candidateNatural && currentNatural) {
			double candidateHorizontal = horizontalDistance(candidate.feet(), objective);
			double currentHorizontal = horizontalDistance(currentBest.feet(), objective);
			if (candidateHorizontal + 0.01D < currentHorizontal) {
				return true;
			}
			if (currentHorizontal + 0.01D < candidateHorizontal) {
				return false;
			}
		}

		if (candidate.heuristic() + 0.01D < currentBest.heuristic()) {
			return true;
		}

		return Math.abs(candidate.heuristic() - currentBest.heuristic()) <= 0.01D
				&& candidate.cost() < currentBest.cost();
	}

	private static boolean isPureNatural(Node node) {
		return node != null
				&& node.placed().isEmpty()
				&& node.broken().isEmpty()
				&& node.opened().isEmpty();
	}

	private static double horizontalProgress(BlockPos start, BlockPos end, BlockPos objective) {
		return horizontalDistance(start, objective) - horizontalDistance(end, objective);
	}

	private static double horizontalDistance(BlockPos pos, BlockPos objective) {
		double dx = (double) pos.getX() - objective.getX();
		double dz = (double) pos.getZ() - objective.getZ();
		return Math.sqrt(dx * dx + dz * dz);
	}

	private static boolean isWithinGoalRange(BlockPos feet, BlockPos objective, Capabilities capabilities) {
		double dx = (double) feet.getX() - objective.getX();
		double dy = (double) feet.getY() - objective.getY();
		double dz = (double) feet.getZ() - objective.getZ();
		return Math.abs(dy) <= capabilities.goalVerticalRange()
				&& dx * dx + dy * dy + dz * dz <= capabilities.goalRangeSquared();
	}

	private static boolean isGoal(
			TerrainView terrain,
			Node node,
			BlockPos objective,
			Capabilities capabilities) {
		if (!isWithinGoalRange(node.feet(), objective, capabilities)) {
			return false;
		}

		if (capabilities.goalRangeSquared() > 2.2501D || capabilities.goalVerticalRange() > 1) {
			return true;
		}

		long dx = (long) objective.getX() - node.feet().getX();
		long dz = (long) objective.getZ() - node.feet().getZ();
		if (Math.abs(dx) != 1 || Math.abs(dz) != 1) {
			return true;
		}

		// Diagonal melee range is not actionable when two orthogonal wall columns
		// pinch the corner. Require at least one body-width aperture in the virtual
		// world so a coordinate-close endpoint cannot make the mob stare forever.
		BlockPos sideX = new BlockPos(objective.getX(), node.feet().getY(), node.feet().getZ());
		BlockPos sideZ = new BlockPos(node.feet().getX(), node.feet().getY(), objective.getZ());
		return isVirtualColumnClear(terrain, node, sideX) || isVirtualColumnClear(terrain, node, sideZ);
	}

	private static boolean isVirtualGoal(
			TerrainView terrain,
			BlockPos feet,
			BlockPos objective,
			Capabilities capabilities,
			Set<Long> placed,
			Set<Long> broken,
			Set<Long> opened) {
		if (!isWithinGoalRange(feet, objective, capabilities)) {
			return false;
		}

		if (capabilities.goalRangeSquared() > 2.2501D || capabilities.goalVerticalRange() > 1) {
			return true;
		}

		long dx = (long) objective.getX() - feet.getX();
		long dz = (long) objective.getZ() - feet.getZ();
		if (Math.abs(dx) != 1 || Math.abs(dz) != 1) {
			return true;
		}

		BlockPos sideX = new BlockPos(objective.getX(), feet.getY(), feet.getZ());
		BlockPos sideZ = new BlockPos(feet.getX(), feet.getY(), objective.getZ());
		return isVirtualColumnClear(terrain, placed, broken, opened, sideX)
				|| isVirtualColumnClear(terrain, placed, broken, opened, sideZ);
	}

	private static boolean isVirtualColumnClear(TerrainView terrain, Node node, BlockPos feet) {
		return isClearLoadedCell(virtualCell(terrain, node, feet))
				&& isClearLoadedCell(virtualCell(terrain, node, feet.up()));
	}

	private static boolean isVirtualColumnClear(
			TerrainView terrain,
			Set<Long> placed,
			Set<Long> broken,
			Set<Long> opened,
			BlockPos feet) {
		return isClearLoadedCell(virtualCell(terrain, placed, broken, opened, feet))
				&& isClearLoadedCell(virtualCell(terrain, placed, broken, opened, feet.up()));
	}

	private static boolean insideBounds(BlockPos pos, BlockPos start, Capabilities capabilities) {
		int dx = Math.abs(pos.getX() - start.getX());
		int dz = Math.abs(pos.getZ() - start.getZ());
		int dy = Math.abs(pos.getY() - start.getY());
		return Math.max(dx, dz) <= capabilities.horizontalRadius() && dy <= capabilities.verticalRange();
	}

	/**
	 * Validates cells swept by a one-block ascent or bounded descent that are not
	 * part of the destination's feet/head column. Destination cells may be
	 * opened or mined by {@link #resolveColumn}; the remaining sweep must already
	 * be clear so the returned plan never implies walking through an overhang or
	 * dropping through a wall.
	 */
	private static boolean hasClearTransitionEnvelope(
			TerrainView terrain,
			Node current,
			BlockPos stand,
			MoveKind moveKind) {
		if (moveKind == MoveKind.LEVEL) {
			return true;
		}

		if (moveKind == MoveKind.UP) {
			Cell overhead = virtualCell(terrain, current, current.feet().up(2));
			return isClearLoadedCell(overhead);
		}

			int currentY = current.feet().getY();

			for (int y = stand.getY() + 2; y <= currentY + 1; y++) {
				BlockPos sweptPos = new BlockPos(stand.getX(), y, stand.getZ());
				Cell swept = virtualCell(terrain, current, sweptPos);
				if (!isClearLoadedCell(swept)) {
					return false;
				}
			}
			for (int y = stand.getY() + 2; y <= currentY + 1; y++) {
				if (terrain.occupied(new BlockPos(stand.getX(), Math.max(stand.getY(), y - 1), stand.getZ()))) {
					return false;
				}
			}

		return true;
	}

	private static boolean isClearLoadedCell(Cell cell) {
		return cell.loaded() && cell.passable() && !cell.hazardous();
	}

		private static int orderedDirectionOrder(BlockPos from, BlockPos objective) {
			double north = directionHeuristic(from, objective, Direction.NORTH);
			double south = directionHeuristic(from, objective, Direction.SOUTH);
			double west = directionHeuristic(from, objective, Direction.WEST);
			double east = directionHeuristic(from, objective, Direction.EAST);
			int usedMask = 0;
			int packed = 0;
			for (int rank = 0; rank < HORIZONTAL_DIRECTIONS.length; rank++) {
				int index = bestDirectionIndex(north, south, west, east, usedMask);
				packed |= index << (rank * 2);
				usedMask |= 1 << index;
			}
			return packed;
		}

		private static Direction orderedDirectionAt(int packedOrder, int rank) {
			return HORIZONTAL_DIRECTIONS[(packedOrder >>> (rank * 2)) & 0b11];
		}

		private static int bestDirectionIndex(
				double north,
				double south,
				double west,
				double east,
				int usedMask) {
			int bestIndex = -1;
			double bestScore = Double.POSITIVE_INFINITY;
			if ((usedMask & 0b0001) == 0 && north < bestScore) {
				bestIndex = 0;
				bestScore = north;
			}
			if ((usedMask & 0b0010) == 0 && south < bestScore) {
				bestIndex = 1;
				bestScore = south;
			}
			if ((usedMask & 0b0100) == 0 && west < bestScore) {
				bestIndex = 2;
				bestScore = west;
			}
			if ((usedMask & 0b1000) == 0 && east < bestScore) {
				bestIndex = 3;
			}
			return bestIndex;
		}

		private static double directionHeuristic(BlockPos from, BlockPos objective, Direction direction) {
			double dx = (double) from.getX() + direction.getOffsetX() - objective.getX();
			double dz = (double) from.getZ() + direction.getOffsetZ() - objective.getZ();
			double horizontal = Math.sqrt(dx * dx + dz * dz);
			return horizontal + Math.abs(from.getY() - objective.getY()) * VERTICAL_HEURISTIC_WEIGHT;
		}

	private static double heuristic(BlockPos pos, BlockPos objective) {
		double horizontal = horizontalDistance(pos, objective);
		return horizontal + Math.abs(pos.getY() - objective.getY()) * VERTICAL_HEURISTIC_WEIGHT;
	}

	private static StateKey stateKey(Node node) {
		return new StateKey(node.feet(), node.placed(), node.broken(), node.opened());
	}

	private static boolean containsLabel(List<SearchLabel> labels, double cost, int depth) {
		if (labels == null) {
			return false;
		}

		for (SearchLabel label : labels) {
			if (Math.abs(label.cost() - cost) <= 0.0001D && label.depth() == depth) {
				return true;
			}
		}

		return false;
	}

	private static boolean isDominated(List<SearchLabel> labels, double cost, int depth) {
		for (SearchLabel label : labels) {
			if (label.cost() <= cost + 0.01D && label.depth() <= depth) {
				return true;
			}
		}

		return false;
	}

	private static boolean dominates(double cost, int depth, SearchLabel other) {
		return cost <= other.cost() + 0.01D
				&& depth <= other.depth()
				&& (cost + 0.01D < other.cost() || depth < other.depth());
	}

	/** Compact immutable representation for the small overlays produced by bounded search. */
	private static final class SmallPackedOverlay extends AbstractSet<Long> {
		private static final int LIMIT = 16;
		private final long[] values;
		private final int hash;

		private SmallPackedOverlay(long[] ownedSortedValues) {
			this.values = ownedSortedValues;
			int sum = 0;
			for (long value : ownedSortedValues) { sum += Long.hashCode(value); }
			this.hash = sum;
		}

		private boolean containsPacked(long value) {
			return java.util.Arrays.binarySearch(this.values, value) >= 0;
		}

		@Override public boolean contains(Object value) {
			return value instanceof Long boxed && containsPacked(boxed.longValue());
		}
		@Override public int size() { return this.values.length; }
		@Override public int hashCode() { return this.hash; }
		@Override public boolean equals(Object other) {
			if (this == other) { return true; }
			return other instanceof SmallPackedOverlay overlay
					? java.util.Arrays.equals(this.values, overlay.values)
					: super.equals(other);
		}
		@Override public Iterator<Long> iterator() {
			return new Iterator<>() {
				private int index;
				@Override public boolean hasNext() { return this.index < values.length; }
				@Override public Long next() {
					if (!hasNext()) { throw new java.util.NoSuchElementException(); }
					return values[this.index++];
				}
			};
		}
		@Override public boolean add(Long value) { throw new UnsupportedOperationException(); }
		@Override public boolean remove(Object value) { throw new UnsupportedOperationException(); }
		@Override public void clear() { throw new UnsupportedOperationException(); }
		@Override public boolean addAll(java.util.Collection<? extends Long> values) { throw new UnsupportedOperationException(); }
		@Override public boolean removeAll(java.util.Collection<?> values) { throw new UnsupportedOperationException(); }
		@Override public boolean retainAll(java.util.Collection<?> values) { throw new UnsupportedOperationException(); }
		@Override public boolean removeIf(java.util.function.Predicate<? super Long> filter) { throw new UnsupportedOperationException(); }
	}

	private static Set<Long> immutableOverlay(Set<Long> source) {
		if (source.isEmpty()) { return Set.of(); }
		if (source instanceof SmallPackedOverlay) { return source; }
		if (source.size() > SmallPackedOverlay.LIMIT) { return Set.copyOf(source); }
		long[] values = new long[source.size()];
		int i = 0;
		for (long value : source) { values[i++] = value; }
		java.util.Arrays.sort(values);
		return new SmallPackedOverlay(values);
	}

	private static Set<Long> copyAndAdd(Set<Long> source, long value) {
		if (containsPacked(source, value)) { return source; }
		if (source.size() < SmallPackedOverlay.LIMIT) {
			long[] values = new long[source.size() + 1];
			if (source instanceof SmallPackedOverlay overlay) {
				int insertion = -java.util.Arrays.binarySearch(overlay.values, value) - 1;
				System.arraycopy(overlay.values, 0, values, 0, insertion);
				values[insertion] = value;
				System.arraycopy(overlay.values, insertion, values, insertion + 1, overlay.values.length - insertion);
			} else {
				int i = 0;
				for (long existing : source) { values[i++] = existing; }
				values[i] = value;
				java.util.Arrays.sort(values);
			}
			return new SmallPackedOverlay(values);
		}
		Set<Long> copy = new HashSet<>(source);
		copy.add(value);
		return Set.copyOf(copy);
	}

	private static Set<Long> copyAndBreak(TerrainView terrain, Set<Long> source, BlockPos pos) {
		Set<Long> result = copyAndAdd(source, pos.asLong());
		BlockPos companion = terrain.openCompanion(pos);
		return companion == null ? result : copyAndAdd(result, companion.asLong());
	}

	private static void addBrokenWithCompanion(
			TerrainView terrain,
			Set<Long> broken,
			BlockPos pos) {
		broken.add(pos.asLong());
		BlockPos companion = terrain.openCompanion(pos);
		if (companion != null) {
			// Vanilla removes both halves of a door when either half breaks. Mirror
			// that atomic world result so a later pillar step never schedules a
			// redundant break against the companion that will already be air.
			broken.add(companion.asLong());
		}
	}

	private static boolean containsForbiddenAction(
			List<TerrainAction> actions,
			Set<TerrainActionKey> forbiddenActions) {
		if (forbiddenActions == null || forbiddenActions.isEmpty()) {
			return false;
		}

		for (TerrainAction action : actions) {
			if (forbiddenActions.contains(TerrainActionKey.of(action))) {
				return true;
			}
		}

		return false;
	}

	private static boolean isForbiddenAction(
			Set<TerrainActionKey> forbiddenActions,
			ActionType type,
			BlockPos blockPos,
			BlockPos sourcePos,
			BlockPos standPos) {
		return forbiddenActions != null
				&& !forbiddenActions.isEmpty()
				&& forbiddenActions.contains(new TerrainActionKey(type, blockPos, sourcePos, standPos));
	}

	private static boolean hasForbiddenActionForBlock(
			Set<TerrainActionKey> forbiddenActions,
			ActionType type,
			BlockPos blockPos) {
		if (forbiddenActions == null || forbiddenActions.isEmpty()) {
			return false;
		}

		for (TerrainActionKey action : forbiddenActions) {
			if (action.type() == type && action.blockPos().equals(blockPos)) {
				return true;
			}
		}
		return false;
	}

	enum ActionType {
		MOVE,
		WATER_EXIT,
		DROP_DOWN,
		OPEN,
		OPEN_AND_DROP,
		BREAK,
		PLACE_BRIDGE,
		PLACE_STEP,
		PILLAR_UP
	}

	record TerrainAction(
			ActionType type,
			BlockPos blockPos,
			BlockPos sourcePos,
			BlockPos standPos,
			BreakTier breakTier) {
		boolean modifiesWorld() {
			return this.type == ActionType.OPEN
					|| this.type == ActionType.OPEN_AND_DROP
					|| this.type == ActionType.BREAK
					|| this.type == ActionType.PLACE_BRIDGE
					|| this.type == ActionType.PLACE_STEP
					|| this.type == ActionType.PILLAR_UP;
		}
	}

	record TerrainActionKey(ActionType type, BlockPos blockPos, BlockPos sourcePos, BlockPos standPos) {
		TerrainActionKey {
			blockPos = blockPos.toImmutable();
			sourcePos = sourcePos.toImmutable();
			standPos = (type == ActionType.BREAK || type == ActionType.OPEN)
					? sourcePos
					: standPos.toImmutable();
		}

		static TerrainActionKey of(TerrainAction action) {
			return new TerrainActionKey(
					action.type(),
					action.blockPos().toImmutable(),
					action.sourcePos().toImmutable(),
					action.standPos().toImmutable());
		}
	}

	record TerrainPlan(
			BlockPos start,
			BlockPos objective,
			BlockPos endpoint,
			List<TerrainAction> actions,
			double cost,
			int expandedNodes,
			int placements,
			int breaks,
			boolean reachesGoal) {
	}

	record Capabilities(
			boolean canPlaceSupport,
			boolean canBuildUp,
			boolean canPillar,
			boolean canBreak,
			BreakTier maxBreakTier,
			boolean canOpen,
			int maxPlacements,
			int maxBreaks,
			int maxSafeDrop,
			int horizontalRadius,
			int verticalRange,
			int maxExpandedNodes,
			int maxActions,
			double goalRangeSquared,
			int goalVerticalRange) {
		/** True when this actor may remove a block classified at {@code tier}. */
		boolean allowsTier(BreakTier tier) {
			return CrossedBlockBreakHelper.allows(tier, this.maxBreakTier) != BreakTier.NONE;
		}
	}

	interface TerrainView {
		Cell cell(BlockPos pos);

		/** True only for a loaded water cell; other fluids, including lava, are false. */
		default boolean isWater(BlockPos pos) {
			return false;
		}

		default boolean isLava(BlockPos pos) {
			return false;
		}

		default boolean hasFluid(BlockPos pos) {
			return isWater(pos) || isLava(pos);
		}

		/** Exact collision check for a body centered at a water waypoint. */
		default boolean waterBodyClear(BlockPos feetPos) {
			return isWater(feetPos) && !isLava(feetPos);
		}

		/** Exact swept-body check between adjacent water/shore waypoints. */
		default boolean waterTransitionClear(BlockPos source, BlockPos destination) {
			return source != null
					&& destination != null
					&& Math.abs(source.getX() - destination.getX())
							+ Math.abs(source.getY() - destination.getY())
							+ Math.abs(source.getZ() - destination.getZ()) == 1;
		}

		/** Dynamic hard blocker for a water route; organized Crossed remain soft. */
		default boolean waterExitOccupied(BlockPos feetPos) {
			return occupied(feetPos);
		}

		/**
		 * True when the pursued target's body already fills this feet cell.
		 *
		 * <p>The occupancy predicates only reject entities that are collision
		 * obstacles, and a player is not one: entities overlap and push each other
		 * apart instead. That is harmless for a cell the actor merely passes through,
		 * but a water exit's shore cell is where the swimmer must come to rest. If the
		 * target stands exactly there, every arrival is immediately pushed back off
		 * the bank, and the executor reports a valid in-progress WATER_EXIT forever
		 * while the actor bobs at the waterline.</p>
		 */
		default boolean targetOccupies(BlockPos feetPos) {
			return false;
		}

		/** Returns whether another entity intersects a mob-sized body at this feet position. */
		boolean occupied(BlockPos feetPos);

		/** Returns whether another entity intersects this exact block volume. */
		default boolean blockOccupied(BlockPos blockPos) {
			return occupied(blockPos);
		}

		/** Planning check for a pillar cell after the actor jumps clear. */
		default boolean pillarBuildable(BlockPos blockPos) {
			return cell(blockPos).buildable();
		}

		/** Exact first front-wall step after the actor physically centers on its current source. */
		default boolean centeredFirstStairBuildable(BlockPos source, BlockPos support) {
			return false;
		}

		/**
		 * The rising support cell is blocked only by idle same-target Named bodies
		 * that the claimed executor will have physically cleared before placement.
		 */
		default boolean crowdClearableStep(BlockPos support) {
			return false;
		}

		/** A shared crowd stair step must not be sealed by stacking a pillar on it. */
		default boolean sealsSharedStairStep(BlockPos pillarBase) {
			return false;
		}

		/** A new support must not fill the head cell of a stand on a paid stair step. */
		default boolean sealsSharedStairHeadroom(BlockPos support) {
			return false;
		}

		/**
		 * Validates a mob-sized body against real collision geometry at a stable
		 * standing height. Synthetic test views and virtual edits use the discrete
		 * cell model; world-backed views override this for slabs, stairs, snow,
		 * doors, fences, walls, and other partial shapes.
		 */
		default boolean bodyClear(BlockPos feetPos) {
			return true;
		}

		default boolean bodyClear(
				BlockPos feetPos,
				Set<Long> placed,
				Set<Long> broken,
				Set<Long> opened) {
			return bodyClear(feetPos);
		}

		/**
		 * Exact swept-body check between adjacent stable land stands after applying
		 * the route's virtual placements, breaks, and openings.
		 */
		default boolean landTransitionClear(
				BlockPos source,
				BlockPos destination,
				Set<Long> placed,
				Set<Long> broken,
				Set<Long> opened) {
			return source != null && destination != null;
		}

		/** Distinguishes an open or closed floor hatch from doors and fence gates. */
		default boolean isDropTrapdoor(BlockPos blockPos) {
			return false;
		}

		/**
		 * Validates the continuous body volume swept while falling through a virtually
		 * opened hatch. Discrete synthetic views may rely on the explicit chute checks
		 * performed by the planner; world views provide exact collision geometry.
		 */
		default boolean openDropBodyClear(
				BlockPos source,
				BlockPos landing,
				Set<Long> placed,
				Set<Long> broken,
				Set<Long> opened) {
			return true;
		}

		/**
		 * Validates the horizontal body sweep from a stable source into an adjacent
		 * already-open hatch before the vertical fall begins. Same-column hatch
		 * openings have no horizontal approach and return true.
		 */
		default boolean openDropEntryClear(
				BlockPos source,
				BlockPos entry,
				Set<Long> placed,
				Set<Long> broken,
				Set<Long> opened) {
			return true;
		}

		/**
		 * Validates the complete horizontal-entry and vertical body sweep of an
		 * ordinary multi-block ledge drop. Implementations must reject fluids,
		 * hazards, fall-altering blocks, collisions, and collidable entities.
		 */
		default boolean dropBodyClear(
				BlockPos source,
				BlockPos landing,
				Set<Long> placed,
				Set<Long> broken,
				Set<Long> opened,
				int maximumSafeDrop) {
			return true;
		}

		/** Returns the other half of a door that opens atomically, if present. */
		default BlockPos openCompanion(BlockPos blockPos) {
			return null;
		}

		/**
		 * Loaded-neighbor safety gate for an edit that would open this cell. World
		 * views reject adjacent fluid or an unknown neighboring chunk; synthetic
		 * views may override it to exercise the same proof rule.
		 */
		default boolean mutationEnvironmentSafe(BlockPos blockPos) {
			return true;
		}

		/** Loaded-only feasibility classification used by rolling-horizon proof. */
		default BreakTier verificationBreakTier(BlockPos blockPos, BreakTier maxTier) {
			if (!CrossedTerrainPlanner.isMutationEnvironmentSafe(this, blockPos)) {
				return BreakTier.NONE;
			}
			Cell cell = cell(blockPos);
			return CrossedBlockBreakHelper.allows(cell.breakTier(), maxTier);
		}

		/** Loaded/protection-aware door feasibility for rolling proofs beyond the local scan radius. */
		default boolean verificationOpenable(BlockPos blockPos) {
			return CrossedTerrainPlanner.isMutationEnvironmentSafe(this, blockPos)
					&& cell(blockPos).openable();
		}
	}

	record Cell(
			boolean loaded,
			boolean passable,
			boolean solid,
			boolean buildable,
			boolean openable,
			boolean hazardous,
			BreakTier breakTier) {
		static Cell virtualAir() {
			return new Cell(true, true, false, true, false, false, BreakTier.NONE);
		}

		static Cell virtualSolid() {
			return new Cell(true, false, true, false, false, false, BreakTier.NONE);
		}

		static Cell virtualOpened() {
			// Opening changes collision but does not replace the block with air. In
			// particular, it must never become a virtual cobblestone placement cell.
			return new Cell(true, true, false, false, false, false, BreakTier.NONE);
		}
	}

	private enum MoveKind {
		LEVEL,
		UP,
		DOWN
	}

	private record ColumnResolution(
			List<TerrainAction> actions,
			Set<Long> broken,
			Set<Long> opened,
			int breaks,
			double cost) {
	}

	private record VerificationClearance(int breaks, int actions) {
	}

	/**
	 * Exact virtual-world search identity. Java maps still tolerate ordinary hash
	 * collisions by checking record equality; unlike the previous XOR key, two
	 * different edit overlays can never be treated as the same state.
	 */
	private record StateKey(BlockPos feet, Set<Long> placed, Set<Long> broken, Set<Long> opened) {
	}

	private record ConstructionBranchKey(ActionType type, BlockPos firstStand) {
		private ConstructionBranchKey {
			firstStand = firstStand.toImmutable();
		}
	}

	private record FallbackMetadata(
			Node node,
			ConstructionBranchKey branch,
			BlockPos rootFeet,
			boolean containsPillar,
			boolean containsBridge,
			boolean containsStep,
			boolean staticTerrainChange,
			boolean staticDestructiveWork,
			List<BlockPos> conditionalOpenAndDropBlocks) {
	}

	/** A Pareto label keeps both cost and remaining action capacity significant. */
	private record SearchLabel(double cost, int depth) {
	}

	private record VerifiedNaturalFallback(Node node, int expandedNodes) {
	}

	private record WaterSearchNode(BlockPos pos, WaterSearchNode parent, int depth, long order) {
	}

	private record WaterExitCandidate(
			WaterSearchNode parent,
			BlockPos shore,
			double score,
			double shoreHeuristic) {
	}

	private record ExcavationProofState(
			BlockPos feet,
			Set<Long> broken,
			Set<Long> opened,
			int usedActions,
			int usedBreaks,
			int rises) {
	}

	private record ConstructedProofState(
			BlockPos feet,
			Set<Long> placed,
			Set<Long> broken,
			Set<Long> opened,
			int placements,
			int breaks,
			int actions) {
	}

	private record ConstructedProofKey(
			BlockPos feet,
			Set<Long> placed,
			Set<Long> broken,
			Set<Long> opened) {
	}

	private record ConstructedClearance(
			Set<Long> broken,
			Set<Long> opened,
			int breaks,
			int actions) {
	}

	private static final class SearchBudget {
		private int remaining;

		private SearchBudget(int remaining) {
			this.remaining = Math.max(0, remaining);
		}

		private boolean tryConsume() {
			if (this.remaining <= 0) {
				return false;
			}

			this.remaining--;
			return true;
		}
	}

	/**
	 * Read-through set that allocates a mutable copy only on the first real change.
	 * Verification rejects many candidate transitions before any overlay mutation;
	 * keeping those reads on the immutable parent state avoids three HashSet clones
	 * per rejected branch without changing the virtual terrain semantics.
	 */
	private static final class CopyOnWriteLongSet extends AbstractSet<Long> {
		private final Set<Long> source;
		private Set<Long> mutable;

		private CopyOnWriteLongSet(Set<Long> source) {
			this.source = source == null ? Set.of() : source;
		}

		private Set<Long> delegate() {
			return this.mutable == null ? this.source : this.mutable;
		}

		@Override
		public Iterator<Long> iterator() {
			return delegate().iterator();
		}

		@Override
		public int size() {
			return delegate().size();
		}

		@Override
		public boolean contains(Object value) {
			return delegate().contains(value);
		}

		@Override
		public boolean add(Long value) {
			if (delegate().contains(value)) {
				return false;
			}
			if (this.mutable == null) {
				this.mutable = new HashSet<>(this.source);
			}
			return this.mutable.add(value);
		}

		private Set<Long> snapshot() {
			return this.mutable == null ? this.source : immutableOverlay(this.mutable);
		}
	}

	/**
	 * Shared outer-call work allowance. Child slices preserve each pass's old local
	 * search/verification ceiling while debiting the same root counter, so a cheap
	 * preliminary pass cannot silently multiply the server-side planner budget.
	 */
	private static final class PlannerWorkBudget {
		private final PlannerWorkBudget parent;
		private int remaining;
		private int used;

		private PlannerWorkBudget(int maximumWork) {
			this(null, maximumWork);
		}

		private PlannerWorkBudget(PlannerWorkBudget parent, int maximumWork) {
			this.parent = parent;
			this.remaining = Math.max(0, maximumWork);
		}

		private PlannerWorkBudget slice(int maximumWork) {
			return new PlannerWorkBudget(this, Math.min(Math.max(0, maximumWork), remaining()));
		}

		private boolean tryConsume() {
			if (this.remaining <= 0 || this.parent != null && !this.parent.tryConsume()) {
				return false;
			}
			this.remaining--;
			this.used++;
			return true;
		}

		private int remaining() {
			return this.parent == null
					? this.remaining
					: Math.min(this.remaining, this.parent.remaining());
		}

		private int totalUsed() {
			return this.parent == null ? this.used : this.parent.totalUsed();
		}

		private boolean hasRemaining() {
			return remaining() > 0;
		}
	}

	/**
	 * One shared allowance for every rolling-horizon proof attempted by a single
	 * planner call. The old independent per-candidate horizons could multiply into
	 * hundreds of thousands of cell probes after the bounded A* had already ended.
	 */
	private static final class VerificationBudget {
		private final PlannerWorkBudget workBudget;
		private int remaining;
		private int used;

		private VerificationBudget(int maximumSteps) {
			this(new PlannerWorkBudget(maximumSteps), maximumSteps);
		}

		private VerificationBudget(PlannerWorkBudget workBudget, int maximumSteps) {
			this.workBudget = workBudget;
			this.remaining = Math.max(0, maximumSteps);
		}

		private boolean tryConsume() {
			if (this.remaining <= 0 || this.workBudget == null || !this.workBudget.tryConsume()) {
				return false;
			}

			this.remaining--;
			this.used++;
			return true;
		}

		private int used() {
			return this.used;
		}

		private int remaining() {
			return this.workBudget == null ? 0 : Math.min(this.remaining, this.workBudget.remaining());
		}

		private boolean hasRemaining() {
			return remaining() > 0;
		}
	}

	/** A fair per-route slice that still charges every probe to the global cap. */
	private static final class VerificationAttemptBudget {
		private final VerificationBudget shared;
		private int remaining;

		private VerificationAttemptBudget(VerificationBudget shared, int maximumSteps) {
			this.shared = shared;
			this.remaining = Math.max(0, maximumSteps);
		}

		private boolean tryConsume() {
			if (this.remaining <= 0 || !this.shared.tryConsume()) {
				return false;
			}

			this.remaining--;
			return true;
		}

		private int remaining() {
			return this.shared == null ? 0 : Math.min(this.remaining, this.shared.remaining());
		}

		private boolean hasRemaining() {
			return remaining() > 0;
		}
	}

	private record Node(
			BlockPos feet,
			Node parent,
			List<TerrainAction> incomingActions,
			Set<Long> placed,
			Set<Long> broken,
			Set<Long> opened,
			int placements,
			int breaks,
			int depth,
			double cost,
			double heuristic) {
		static Node start(BlockPos feet, double heuristic) {
			return new Node(
					feet.toImmutable(),
					null,
					List.of(),
					Set.of(),
					Set.of(),
					Set.of(),
					0,
					0,
					0,
					0.0D,
					heuristic);
		}

		double estimatedTotalCost() {
			return this.cost + this.heuristic;
		}
	}

	private static final class WorldTerrainView implements TerrainView {
		private final Crossed mob;
		private final World world;
		private final Capabilities capabilities;
		// Target admission can perform an assigned-player LOS raycast. Planner work is
		// synchronous, so capture that admitted reference once and reuse it through all
		// bounded occupancy/drop checks and any capability-only child view.
		private final LivingEntity targetSnapshot;
		private final Long2ObjectOpenHashMap<Cell> cache = new Long2ObjectOpenHashMap<>();
		private final Long2ObjectOpenHashMap<Boolean> bodyClearCache = new Long2ObjectOpenHashMap<>();
		private final Long2ObjectOpenHashMap<Boolean> waterBodyClearCache = new Long2ObjectOpenHashMap<>();
		private final Long2ObjectOpenHashMap<Boolean> waterCache = new Long2ObjectOpenHashMap<>();
		private final Long2ObjectOpenHashMap<Boolean> lavaCache = new Long2ObjectOpenHashMap<>();
		private final Long2ObjectOpenHashMap<Boolean> fluidCache = new Long2ObjectOpenHashMap<>();
		private final Long2ObjectOpenHashMap<Boolean> waterOccupancyCache = new Long2ObjectOpenHashMap<>();
		private final Long2ObjectOpenHashMap<Boolean> targetOccupancyCache = new Long2ObjectOpenHashMap<>();
		private final Map<WaterTransitionKey, Boolean> waterTransitionCache = new HashMap<>();
		private final Long2ObjectOpenHashMap<Boolean> occupancyCache = new Long2ObjectOpenHashMap<>();
		private final Long2ObjectOpenHashMap<Boolean> blockOccupancyCache = new Long2ObjectOpenHashMap<>();
		private final Long2ObjectOpenHashMap<Double> standYCache = new Long2ObjectOpenHashMap<>();
		private final Long2ObjectOpenHashMap<Boolean> mutationSafetyCache = new Long2ObjectOpenHashMap<>();
		private final EnumMap<BreakTier, Long2ObjectOpenHashMap<BreakTier>> verificationBreakCaches =
				new EnumMap<>(BreakTier.class);
		private final Long2ObjectOpenHashMap<Boolean> verificationOpenableCache = new Long2ObjectOpenHashMap<>();

		private WorldTerrainView(Crossed mob, Capabilities capabilities) {
			this(mob, capabilities, mob.getTarget());
		}

		private WorldTerrainView(
				Crossed mob,
				Capabilities capabilities,
				LivingEntity targetSnapshot) {
			this.mob = mob;
			this.world = mob.getWorld();
			this.capabilities = capabilities;
			this.targetSnapshot = targetSnapshot;
		}

		@Override
		public Cell cell(BlockPos pos) {
			// The view is local to one synchronous planning search. Avoid allocating
			// a capturing callback on each of its heavily repeated cache lookups.
			long key = pos.asLong();
			Cell cached = this.cache.get(key);
			if (cached != null) {
				return cached;
			}
			Cell result = classify(pos);
			this.cache.put(key, result);
			return result;
		}

		@Override
		public boolean isWater(BlockPos pos) {
			return this.waterCache.computeIfAbsent(
					pos.asLong(),
					ignored -> isLoaded(pos) && this.world.getFluidState(pos).isIn(FluidTags.WATER));
		}

		@Override
		public boolean isLava(BlockPos pos) {
			return this.lavaCache.computeIfAbsent(
					pos.asLong(),
					ignored -> isLoaded(pos) && this.world.getFluidState(pos).isIn(FluidTags.LAVA));
		}

		@Override
		public boolean hasFluid(BlockPos pos) {
			return this.fluidCache.computeIfAbsent(
					pos.asLong(),
					ignored -> !isLoaded(pos) || !this.world.getFluidState(pos).isEmpty());
		}

		@Override
		public boolean waterBodyClear(BlockPos feetPos) {
			return this.waterBodyClearCache.computeIfAbsent(
					feetPos.asLong(),
					ignored -> computeWaterBodyClear(feetPos));
		}

		private boolean computeWaterBodyClear(BlockPos feetPos) {
			if (!isWater(feetPos) || isLava(feetPos)) {
				return false;
			}
			BlockPos below = feetPos.down();
			if (!isLoaded(below)
					|| !this.world.isInBuildLimit(below)
					|| !this.world.getWorldBorder().contains(below)
					|| this.world.getBlockState(feetPos).isOf(Blocks.BUBBLE_COLUMN)
					|| this.world.getBlockState(below).isOf(Blocks.MAGMA_BLOCK)
					|| CrossedTerrainGeometry.isHazardous(this.world.getBlockState(below))) {
				return false;
			}

			double centerX = feetPos.getX() + 0.5D;
			double centerZ = feetPos.getZ() + 0.5D;
			double halfWidth = Math.max(0.1D, this.mob.getWidth() * 0.5D - 0.001D);
			double height = Math.max(1.0D, this.mob.getHeight() - 0.002D);
			Box body = new Box(
					centerX - halfWidth,
					feetPos.getY() + 0.001D,
					centerZ - halfWidth,
					centerX + halfWidth,
					feetPos.getY() + height,
					centerZ + halfWidth);
			return waterSweepClear(body);
		}

		@Override
		public boolean waterTransitionClear(BlockPos source, BlockPos destination) {
			if (source == null || destination == null) {
				return false;
			}
			return this.waterTransitionCache.computeIfAbsent(
					new WaterTransitionKey(source.asLong(), destination.asLong()),
					ignored -> computeWaterTransitionClear(source, destination));
		}

		private boolean computeWaterTransitionClear(BlockPos source, BlockPos destination) {
			if (source == null || destination == null || !waterBodyClear(source)) {
				return false;
			}

			int dx = Math.abs(source.getX() - destination.getX());
			int dy = Math.abs(source.getY() - destination.getY());
			int dz = Math.abs(source.getZ() - destination.getZ());
			boolean adjacentWater = dx + dy + dz == 1 && isWater(destination);
			boolean adjacentShore = dx + dz == 1 && dy <= 2 && !hasFluid(destination);
			if (!adjacentWater && !adjacentShore) {
				return false;
			}

			double destinationY;
			if (adjacentWater) {
				if (!waterBodyClear(destination)) {
					return false;
				}
				destinationY = destination.getY();
			} else {
				if (!bodyClear(destination)) {
					return false;
				}
				destinationY = standY(destination);
				if (!Double.isFinite(destinationY)) {
					return false;
				}
			}

			double halfWidth = Math.max(0.1D, this.mob.getWidth() * 0.5D - 0.001D);
			double height = Math.max(1.0D, this.mob.getHeight() - 0.002D);
			if (adjacentWater && source.getY() != destination.getY()) {
				return waterSweepClear(verticalWaterSweep(
						source,
						source.getY(),
						destinationY,
						halfWidth,
						height));
			}
			if (adjacentWater || Math.abs(destinationY - source.getY()) < 1.0E-6D) {
				return waterSweepClear(horizontalWaterSweep(
						source,
						destination,
						destinationY,
						halfWidth,
						height));
			}

			// A raised full-block bank must not fail because one large rectangular
			// envelope includes the riser beneath the destination stand. Swim vertically
			// in the water column, then translate at the safe dry stand height. Descending
			// uses the inverse order for the same reason.
			if (destinationY > source.getY()) {
				return waterSweepClear(verticalWaterSweep(
						source,
						source.getY(),
						destinationY,
						halfWidth,
						height))
						&& waterSweepClear(horizontalWaterSweep(
								source,
								destination,
								destinationY,
								halfWidth,
								height));
			}

			return waterSweepClear(horizontalWaterSweep(
					source,
					destination,
					source.getY(),
					halfWidth,
					height))
					&& waterSweepClear(verticalWaterSweep(
							destination,
							destinationY,
							source.getY(),
							halfWidth,
							height));
		}

		private static Box horizontalWaterSweep(
				BlockPos source,
				BlockPos destination,
				double y,
				double halfWidth,
				double height) {
			double sourceX = source.getX() + 0.5D;
			double sourceZ = source.getZ() + 0.5D;
			double destinationX = destination.getX() + 0.5D;
			double destinationZ = destination.getZ() + 0.5D;
			return new Box(
					Math.min(sourceX, destinationX) - halfWidth,
					y + 0.001D,
					Math.min(sourceZ, destinationZ) - halfWidth,
					Math.max(sourceX, destinationX) + halfWidth,
					y + height,
					Math.max(sourceZ, destinationZ) + halfWidth);
		}

		private static Box verticalWaterSweep(
				BlockPos column,
				double lowY,
				double highY,
				double halfWidth,
				double height) {
			double centerX = column.getX() + 0.5D;
			double centerZ = column.getZ() + 0.5D;
			return new Box(
					centerX - halfWidth,
					Math.min(lowY, highY) + 0.001D,
					centerZ - halfWidth,
					centerX + halfWidth,
					Math.max(lowY, highY) + height,
					centerZ + halfWidth);
		}

		private record WaterTransitionKey(long source, long destination) {
		}

		private boolean waterSweepClear(Box sweep) {
			BlockPos minimum = BlockPos.ofFloored(sweep.minX, sweep.minY, sweep.minZ);
			BlockPos maximum = BlockPos.ofFloored(
					sweep.maxX - 0.0001D,
					sweep.maxY - 0.0001D,
					sweep.maxZ - 0.0001D);
			for (BlockPos pos : BlockPos.iterate(minimum, maximum)) {
				if (!isLoaded(pos)
						|| !this.world.isInBuildLimit(pos)
						|| !this.world.getWorldBorder().contains(pos)) {
					return false;
				}

				BlockState state = this.world.getBlockState(pos);
				if (!state.getFluidState().isEmpty() && !state.getFluidState().isIn(FluidTags.WATER)) {
					return false;
				}
				if (state.isOf(Blocks.BUBBLE_COLUMN)
						|| CrossedTerrainGeometry.isHazardous(state) && !state.isOf(Blocks.WATER)) {
					return false;
				}
				if (intersectsTerrainShape(sweep, state.getCollisionShape(this.world, pos), pos)) { return false; }
			}

			return true;
		}

		@Override
		public boolean occupied(BlockPos feetPos) {
			Long key = feetPos.asLong();
			Boolean cached = this.occupancyCache.get(key);
			if (cached != null) {
				return cached;
			}
			boolean occupied = computeOccupied(feetPos);
			this.occupancyCache.put(key.longValue(), Boolean.valueOf(occupied));
			return occupied;
		}

		@Override
		public boolean targetOccupies(BlockPos feetPos) {
			return feetPos != null && this.targetOccupancyCache.computeIfAbsent(
					feetPos.asLong(),
					ignored -> computeTargetOccupies(feetPos));
		}

		private boolean computeTargetOccupies(BlockPos feetPos) {
			LivingEntity target = this.targetSnapshot;
			if (target == null
					|| !target.isAlive()
					|| target.isRemoved()
					|| target.getWorld() != this.world) {
				return false;
			}

			double centerX = feetPos.getX() + 0.5D;
			double centerZ = feetPos.getZ() + 0.5D;
			double halfWidth = Math.max(0.1D, this.mob.getWidth() * 0.5D - 0.001D);
			double height = Math.max(1.0D, this.mob.getHeight() - 0.001D);
			Box body = new Box(
					centerX - halfWidth,
					feetPos.getY() + 0.001D,
					centerZ - halfWidth,
					centerX + halfWidth,
					feetPos.getY() + height,
					centerZ + halfWidth);
			return body.intersects(target.getBoundingBox());
		}

		@Override
		public boolean waterExitOccupied(BlockPos feetPos) {
			return this.waterOccupancyCache.computeIfAbsent(
					feetPos.asLong(),
					ignored -> computeWaterExitOccupied(feetPos));
		}

		private boolean computeWaterExitOccupied(BlockPos feetPos) {
			double centerX = feetPos.getX() + 0.5D;
			double centerZ = feetPos.getZ() + 0.5D;
			double halfWidth = Math.max(0.1D, this.mob.getWidth() * 0.5D - 0.001D);
			double height = Math.max(1.0D, this.mob.getHeight() - 0.001D);
			Box body = new Box(
					centerX - halfWidth,
					feetPos.getY() + 0.001D,
					centerZ - halfWidth,
					centerX + halfWidth,
					feetPos.getY() + height,
					centerZ + halfWidth);
			return !this.world.getOtherEntities(
					this.mob,
					body,
					entity -> CrossedTerrainGeometry.isHardTransientTerrainObstacle(entity)
							&& !isLiveTargetSnapshot(entity)
							&& !(entity instanceof Crossed)).isEmpty();
		}

		private boolean computeOccupied(BlockPos feetPos) {
			double centerX = feetPos.getX() + 0.5D;
			double centerZ = feetPos.getZ() + 0.5D;
			double halfWidth = Math.max(0.1D, this.mob.getWidth() * 0.5D - 0.001D);
			double height = Math.max(1.0D, this.mob.getHeight() - 0.001D);
			Box body = new Box(
					centerX - halfWidth,
					feetPos.getY() + 0.001D,
					centerZ - halfWidth,
					centerX + halfWidth,
					feetPos.getY() + height,
					centerZ + halfWidth);
			// Other Crossed are dynamic route users, not terrain. Execution claims and
			// live no-progress handling serialize them without making a crowded pack
			// conclude that the only corridor is permanently unreachable.
			return !this.world.getOtherEntities(
					this.mob,
					body,
					entity -> CrossedTerrainGeometry.isHardTransientTerrainObstacle(entity)
							&& !(entity instanceof Crossed)).isEmpty();
		}

		private boolean isHardDropPlanningObstacle(Entity entity) {
			if (!CrossedTerrainGeometry.isHardTransientTerrainObstacle(entity)
					|| isLiveTargetSnapshot(entity)) {
				return false;
			}
			if (!(entity instanceof Crossed other)) {
				return true;
			}

			return !CrossedTerrainCoordinator.shouldSuppressOrganizedTerrainPush(
					this.mob.getActiveRaidId(),
					this.mob.getHuntingPartyId(),
					this.mob.getCrewId(),
					true,
					other.getActiveRaidId(),
					other.getHuntingPartyId(),
						other.getCrewId(),
						true);
		}

		private boolean isLiveTargetSnapshot(Entity entity) {
			LivingEntity target = this.targetSnapshot;
			return target != null
					&& entity == target
					&& target.isAlive()
					&& !target.isRemoved()
					&& target.getWorld() == this.world;
		}

		@Override
		public boolean blockOccupied(BlockPos blockPos) {
			return this.blockOccupancyCache.computeIfAbsent(blockPos.asLong(), ignored ->
					!this.world.getOtherEntities(
							this.mob,
							new Box(blockPos).contract(0.001D),
							CrossedTerrainGeometry::isHardTransientTerrainObstacle).isEmpty());
		}

			private BlockPos normalizeStart(BlockPos rawStart, boolean allowApproachableRecovery) {
			if (isWater(rawStart) && waterBodyClear(rawStart)) {
				return rawStart.toImmutable();
			}

			if (isDiscreteStandValid(rawStart)) {
				return rawStart.toImmutable();
			}

			// At the water surface, vanilla buoyancy places the floored entity feet in
			// the air cell immediately above the fluid. Normalize back to the verified
			// water column so a long swim keeps using one bounded WATER_EXIT route instead
			// of dropping the plan and rescanning after every block.
			BlockPos waterBelow = rawStart.down();
			if (this.mob.getY() <= rawStart.getY() + 0.35D
					&& isWater(waterBelow)
					&& waterBodyClear(waterBelow)) {
				return waterBelow.toImmutable();
			}

			// BlockPos floors the entity's actual Y. On a bottom slab, carpet, or
			// snow layer that position names the support block itself rather than the
			// path node above it. Normalize upward while keeping executor tolerances
			// close enough to the actor's real feet position.
			BlockPos above = rawStart.up();
			if (isDiscreteStandValid(above)) {
				return above.toImmutable();
			}

			// At a cliff edge the entity center can cross a block boundary while its
			// collision footprint is still safely resting on the previous support.
			// Choose the closest valid neighboring stand within that footprint so the
			// planner can bridge from the real ledge instead of rejecting the raw,
			// unsupported center coordinate. Executor centering/reach checks still
			// revalidate this source before any world edit.
				BlockPos best = null;
				BlockPos recovery = null;
				double bestDistanceSquared = Double.POSITIVE_INFINITY;
				double recoveryDistanceSquared = Double.POSITIVE_INFINITY;
				for (int dy = 0; dy <= 1; dy++) {
				for (int dx = -1; dx <= 1; dx++) {
					for (int dz = -1; dz <= 1; dz++) {
						if (dx == 0 && dz == 0) {
							continue;
						}

						BlockPos candidate = rawStart.add(dx, dy, dz);
						if (!isDiscreteStandValid(candidate)) {
							continue;
						}

							double standY = standY(candidate);
							double deltaX = candidate.getX() + 0.5D - this.mob.getX();
							double deltaY = standY - this.mob.getY();
							double deltaZ = candidate.getZ() + 0.5D - this.mob.getZ();
							double distanceSquared = deltaX * deltaX + deltaY * deltaY + deltaZ * deltaZ;
							if (allowApproachableRecovery && distanceSquared < recoveryDistanceSquared) {
								recovery = candidate.toImmutable();
								recoveryDistanceSquared = distanceSquared;
							}
							if (!CrossedTerrainGeometry.isWithinActionSourceTolerance(
									this.mob.getX(),
								this.mob.getY(),
								this.mob.getZ(),
								candidate,
								standY)) {
							continue;
						}

							if (distanceSquared < bestDistanceSquared) {
							best = candidate.toImmutable();
							bestDistanceSquared = distanceSquared;
						}
					}
				}
			}

				if (best != null) {
					return best;
				}
				// Exact-mutation planning has a second safety gate before any edit:
				// CrossedTraversalGoal must obtain a complete fresh vanilla path to the
				// returned action source. When the actor's floored cell is collision-invalid
				// (for example bamboo/partial jungle geometry), allow that exact planner to
				// reason from the nearest adjacent valid stand. It cannot mutate from there
				// until the source-approach probe proves the actor can actually reach it.
				return recovery == null ? rawStart.toImmutable() : recovery;
			}

		@Override
		public boolean bodyClear(BlockPos feetPos) {
			long key = feetPos.asLong();
			Boolean cached = this.bodyClearCache.get(key);
			if (cached != null) {
				return cached;
			}
			boolean result = computeBodyClear(feetPos);
			this.bodyClearCache.put(key, Boolean.valueOf(result));
			return result;
		}

		@Override
		public boolean bodyClear(
				BlockPos feetPos,
				Set<Long> placed,
				Set<Long> broken,
				Set<Long> opened) {
			if ((placed == null || placed.isEmpty())
					&& (broken == null || broken.isEmpty())
					&& (opened == null || opened.isEmpty())) {
				return bodyClear(feetPos);
			}

			return computeBodyClear(feetPos, placed, broken, opened);
		}

		@Override
		public boolean landTransitionClear(
				BlockPos source,
				BlockPos destination,
				Set<Long> placed,
				Set<Long> broken,
				Set<Long> opened) {
			if (source == null || destination == null) {
				return false;
			}
			int dx = Math.abs(source.getX() - destination.getX());
			int dz = Math.abs(source.getZ() - destination.getZ());
			if (dx + dz != 1) {
				return false;
			}

			double sourceY = virtualStandY(source, placed, broken, opened);
			double destinationY = virtualStandY(destination, placed, broken, opened);
			if (!Double.isFinite(sourceY) || !Double.isFinite(destinationY)) {
				return false;
			}

			double halfWidth = Math.max(0.1D, this.mob.getWidth() * 0.5D - 0.001D);
			double height = Math.max(1.0D, this.mob.getHeight() - 0.002D);
			if (destinationY > sourceY + 1.0E-6D) {
				return virtualLandSweepClear(
						verticalWaterSweep(source, sourceY, destinationY, halfWidth, height),
						placed, broken, opened)
						&& virtualLandSweepClear(
								horizontalWaterSweep(source, destination, destinationY, halfWidth, height),
								placed, broken, opened);
			}
			if (destinationY < sourceY - 1.0E-6D) {
				return virtualLandSweepClear(
						horizontalWaterSweep(source, destination, sourceY, halfWidth, height),
						placed, broken, opened)
						&& virtualLandSweepClear(
								verticalWaterSweep(destination, destinationY, sourceY, halfWidth, height),
								placed, broken, opened);
			}
			return virtualLandSweepClear(
					horizontalWaterSweep(source, destination, sourceY, halfWidth, height),
					placed, broken, opened);
		}

		private double virtualStandY(
				BlockPos feetPos,
				Set<Long> placed,
				Set<Long> broken,
				Set<Long> opened) {
			long floorKey = feetPos.down().asLong();
			if (containsPacked(placed, floorKey)) {
				return feetPos.getY();
			}
			if (containsPacked(broken, floorKey) || containsPacked(opened, floorKey)) {
				return Double.NaN;
			}
			return standY(feetPos);
		}

		private boolean virtualLandSweepClear(
				Box sweep,
				Set<Long> placed,
				Set<Long> broken,
				Set<Long> opened) {
			BlockPos minimum = BlockPos.ofFloored(sweep.minX, sweep.minY, sweep.minZ);
			BlockPos maximum = BlockPos.ofFloored(
					sweep.maxX - 0.0001D,
					sweep.maxY - 0.0001D,
					sweep.maxZ - 0.0001D);
			for (BlockPos pos : BlockPos.iterate(minimum, maximum)) {
				if (!isLoaded(pos)) {
					return false;
				}
				long key = pos.asLong();
				if (containsPacked(broken, key)) {
					continue;
				}

				VoxelShape shape;
				if (containsPacked(placed, key)) {
					shape = VoxelShapes.fullCube();
				} else {
					BlockState state = this.world.getBlockState(pos);
					if (!state.getFluidState().isEmpty() || CrossedTerrainGeometry.isHazardous(state)) {
						return false;
					}
					if (containsPacked(opened, key)
							&& state.contains(net.minecraft.state.property.Properties.OPEN)) {
						state = state.with(net.minecraft.state.property.Properties.OPEN, true);
					}
					shape = state.getCollisionShape(this.world, pos);
				}

				if (intersectsTerrainShape(sweep, shape, pos)) { return false; }
			}
			return true;
		}

		@Override
		public BlockPos openCompanion(BlockPos blockPos) {
			if (!isLoaded(blockPos)) {
				return null;
			}

			BlockState state = this.world.getBlockState(blockPos);
			if (!(state.getBlock() instanceof DoorBlock)
					|| !state.contains(net.minecraft.state.property.Properties.DOUBLE_BLOCK_HALF)) {
				return null;
			}

			return state.get(net.minecraft.state.property.Properties.DOUBLE_BLOCK_HALF) == DoubleBlockHalf.LOWER
					? blockPos.up()
					: blockPos.down();
		}

		@Override
		public boolean isDropTrapdoor(BlockPos blockPos) {
			if (!isLoaded(blockPos)) {
				return false;
			}

			BlockState state = this.world.getBlockState(blockPos);
			return state.getBlock() instanceof TrapdoorBlock
					&& state.contains(TrapdoorBlock.OPEN);
		}

		@Override
		public boolean openDropEntryClear(
				BlockPos source,
				BlockPos entry,
				Set<Long> placed,
				Set<Long> broken,
				Set<Long> opened) {
			if (source == null || entry == null || source.getY() != entry.getY()) {
				return false;
			}
			if (source.equals(entry)) {
				return true;
			}

			int dx = Math.abs(source.getX() - entry.getX());
			int dz = Math.abs(source.getZ() - entry.getZ());
			if (dx + dz != 1) {
				return false;
			}

			double sourceY = containsPacked(placed, source.down().asLong())
					? source.getY()
					: containsPacked(broken, source.down().asLong()) || containsPacked(opened, source.down().asLong())
							? Double.NaN
							: standY(source);
			if (!Double.isFinite(sourceY)) {
				return false;
			}

			double sourceX = source.getX() + 0.5D;
			double sourceZ = source.getZ() + 0.5D;
			double entryX = entry.getX() + 0.5D;
			double entryZ = entry.getZ() + 0.5D;
			double halfWidth = Math.max(0.1D, this.mob.getWidth() * 0.5D - 0.001D);
			double height = Math.max(1.0D, this.mob.getHeight() - 0.002D);
			Box sweep = new Box(
					Math.min(sourceX, entryX) - halfWidth,
					sourceY + 0.001D,
					Math.min(sourceZ, entryZ) - halfWidth,
					Math.max(sourceX, entryX) + halfWidth,
					sourceY + height,
					Math.max(sourceZ, entryZ) + halfWidth);
			BlockPos minimum = BlockPos.ofFloored(sweep.minX, sweep.minY, sweep.minZ);
			BlockPos maximum = BlockPos.ofFloored(
					sweep.maxX - 0.0001D,
					sweep.maxY - 0.0001D,
					sweep.maxZ - 0.0001D);
			for (BlockPos pos : BlockPos.iterate(minimum, maximum)) {
				if (!isLoaded(pos)) {
					return false;
				}

				long key = pos.asLong();
				if (containsPacked(broken, key)) {
					continue;
				}

				VoxelShape shape;
				if (containsPacked(placed, key)) {
					shape = VoxelShapes.fullCube();
				} else {
					BlockState state = this.world.getBlockState(pos);
					if (!state.getFluidState().isEmpty()
							|| CrossedTerrainGeometry.isHazardous(state)
							|| CrossedTerrainGeometry.altersUncontrolledFall(state)) {
						return false;
					}
					if (containsPacked(opened, key)
							&& state.contains(net.minecraft.state.property.Properties.OPEN)) {
						state = state.with(net.minecraft.state.property.Properties.OPEN, true);
					}
					shape = state.getCollisionShape(this.world, pos);
				}

				if (intersectsTerrainShape(sweep, shape, pos)) { return false; }
			}

			return this.world.getOtherEntities(
					this.mob,
					sweep,
					this::isHardDropPlanningObstacle).isEmpty();
		}

		@Override
		public boolean dropBodyClear(
				BlockPos source,
				BlockPos landing,
				Set<Long> placed,
				Set<Long> broken,
				Set<Long> opened,
				int maximumSafeDrop) {
			if (source == null
					|| landing == null
					|| maximumSafeDrop <= 0
					|| landing.getY() >= source.getY()
					|| Math.abs(source.getX() - landing.getX())
							+ Math.abs(source.getZ() - landing.getZ()) != 1) {
				return false;
			}

			BlockPos entry = new BlockPos(landing.getX(), source.getY(), landing.getZ());
			if (!openDropEntryClear(source, entry, placed, broken, opened)) {
				return false;
			}

			BlockState landingFloor = containsPacked(placed, landing.down().asLong())
					? Blocks.COBBLESTONE.getDefaultState()
					: this.world.getBlockState(landing.down());
			if (CrossedTerrainGeometry.bouncesOnLanding(landingFloor)) {
				return false;
			}

			double sourceY = containsPacked(placed, source.down().asLong())
					? source.getY()
					: containsPacked(broken, source.down().asLong()) || containsPacked(opened, source.down().asLong())
							? Double.NaN
							: standY(source);
			double landingY = containsPacked(placed, landing.down().asLong())
					? landing.getY()
					: standY(landing);
			if (!Double.isFinite(sourceY)
					|| !Double.isFinite(landingY)
					|| landingY >= sourceY
					|| sourceY - landingY > maximumSafeDrop + 0.001D) {
				return false;
			}

			double centerX = landing.getX() + 0.5D;
			double centerZ = landing.getZ() + 0.5D;
			double halfWidth = Math.max(0.1D, this.mob.getWidth() * 0.5D - 0.001D);
			double height = Math.max(1.0D, this.mob.getHeight() - 0.002D);
			Box sweep = new Box(
					centerX - halfWidth,
					landingY + 0.001D,
					centerZ - halfWidth,
					centerX + halfWidth,
					sourceY + height,
					centerZ + halfWidth);
			BlockPos minimum = BlockPos.ofFloored(sweep.minX, sweep.minY, sweep.minZ);
			BlockPos maximum = BlockPos.ofFloored(
					sweep.maxX - 0.0001D,
					sweep.maxY - 0.0001D,
					sweep.maxZ - 0.0001D);
			for (BlockPos pos : BlockPos.iterate(minimum, maximum)) {
				if (!isLoaded(pos)) {
					return false;
				}

				long key = pos.asLong();
				if (containsPacked(broken, key)) {
					continue;
				}

				VoxelShape shape;
				if (containsPacked(placed, key)) {
					shape = VoxelShapes.fullCube();
				} else {
					BlockState state = this.world.getBlockState(pos);
					if (!state.getFluidState().isEmpty()
							|| CrossedTerrainGeometry.isHazardous(state)
							|| CrossedTerrainGeometry.altersUncontrolledFall(state)) {
						return false;
					}
					if (containsPacked(opened, key)
							&& state.contains(net.minecraft.state.property.Properties.OPEN)) {
						state = state.with(net.minecraft.state.property.Properties.OPEN, true);
					}
					shape = state.getCollisionShape(this.world, pos);
				}

				if (intersectsTerrainShape(sweep, shape, pos)) { return false; }
			}

			return this.world.getOtherEntities(
					this.mob,
					sweep,
					this::isHardDropPlanningObstacle).isEmpty();
		}

		@Override
		public boolean openDropBodyClear(
				BlockPos source,
				BlockPos landing,
				Set<Long> placed,
				Set<Long> broken,
				Set<Long> opened) {
			if (source == null
					|| landing == null
					|| source.getX() != landing.getX()
					|| source.getZ() != landing.getZ()
					|| landing.getY() >= source.getY()) {
				return false;
			}

			BlockState landingFloor = containsPacked(placed, landing.down().asLong())
					? Blocks.COBBLESTONE.getDefaultState()
					: this.world.getBlockState(landing.down());
			if (CrossedTerrainGeometry.bouncesOnLanding(landingFloor)) {
				return false;
			}

			double sourceY = standY(source);
			if (!Double.isFinite(sourceY)
					&& isDropTrapdoor(source.down())
					&& cell(source.down()).passable()) {
				sourceY = source.getY();
			}
			double landingY = containsPacked(placed, landing.down().asLong())
					? landing.getY()
					: standY(landing);
			if (!Double.isFinite(sourceY) || !Double.isFinite(landingY) || landingY >= sourceY) {
				return false;
			}

			double centerX = source.getX() + 0.5D;
			double centerZ = source.getZ() + 0.5D;
			double halfWidth = Math.max(0.1D, this.mob.getWidth() * 0.5D - 0.001D);
			double height = Math.max(1.0D, this.mob.getHeight() - 0.002D);
			Box sweep = new Box(
					centerX - halfWidth,
					landingY + 0.001D,
					centerZ - halfWidth,
					centerX + halfWidth,
					sourceY + height,
					centerZ + halfWidth);
			BlockPos minimum = BlockPos.ofFloored(sweep.minX, sweep.minY, sweep.minZ);
			BlockPos maximum = BlockPos.ofFloored(
					sweep.maxX - 0.0001D,
					sweep.maxY - 0.0001D,
					sweep.maxZ - 0.0001D);
			for (BlockPos pos : BlockPos.iterate(minimum, maximum)) {
				if (!isLoaded(pos)) {
					return false;
				}

				long key = pos.asLong();
				if (containsPacked(broken, key)) {
					continue;
				}

				VoxelShape shape;
				if (containsPacked(placed, key)) {
					shape = VoxelShapes.fullCube();
				} else {
					BlockState state = this.world.getBlockState(pos);
					if (!state.getFluidState().isEmpty()
							|| CrossedTerrainGeometry.isHazardous(state)
							|| CrossedTerrainGeometry.altersUncontrolledFall(state)) {
						return false;
					}
					if (containsPacked(opened, key) && state.contains(TrapdoorBlock.OPEN)) {
						state = state.with(TrapdoorBlock.OPEN, true);
					}
					shape = state.getCollisionShape(this.world, pos);
				}

				if (intersectsTerrainShape(sweep, shape, pos)) { return false; }
			}

			return this.world.getOtherEntities(
					this.mob,
					sweep,
					this::isHardDropPlanningObstacle).isEmpty();
		}

		@Override
		public boolean mutationEnvironmentSafe(BlockPos blockPos) {
			return blockPos != null && this.mutationSafetyCache.computeIfAbsent(
					blockPos.asLong(),
					ignored -> CrossedWorldModificationPolicy.hasLoadedFluidSafeNeighborhood(
							this.world,
							blockPos));
		}

		@Override
		public BreakTier verificationBreakTier(BlockPos blockPos, BreakTier maxTier) {
			if (blockPos == null) {
				return BreakTier.NONE;
			}
			return this.verificationBreakCaches
					.computeIfAbsent(maxTier, ignored -> new Long2ObjectOpenHashMap<>())
					.computeIfAbsent(
							blockPos.asLong(),
							ignored -> computeVerificationBreakTier(blockPos, maxTier));
		}

		private BreakTier computeVerificationBreakTier(BlockPos blockPos, BreakTier maxTier) {
			if (!this.capabilities.canBreak()
					|| !isLoaded(blockPos)
					|| !mutationEnvironmentSafe(blockPos)) {
				return BreakTier.NONE;
			}

			return usableBreakTier(blockPos, maxTier);
		}

		@Override
		public boolean verificationOpenable(BlockPos blockPos) {
			return blockPos != null && this.verificationOpenableCache.computeIfAbsent(
					blockPos.asLong(),
					ignored -> computeVerificationOpenable(blockPos));
		}

		private boolean computeVerificationOpenable(BlockPos blockPos) {
			if (!this.capabilities.canOpen()
					|| !isLoaded(blockPos)
					|| !mutationEnvironmentSafe(blockPos)) {
				return false;
			}

			BlockState state = this.world.getBlockState(blockPos);
			return state.contains(net.minecraft.state.property.Properties.OPEN)
					&& !state.get(net.minecraft.state.property.Properties.OPEN)
					&& CrossedWorldModificationPolicy.canOpen(this.world, blockPos, state, this.mob)
					&& CrossedBlockBreakHelper.canCrossedOpen(
							state,
							this.mob.getArchetype(),
							this.mob.isHuntLeader());
		}

		private boolean computeBodyClear(BlockPos feetPos) {
			return computeBodyClear(feetPos, Set.of(), Set.of(), Set.of());
		}

		private boolean computeBodyClear(
				BlockPos feetPos,
				Set<Long> placed,
				Set<Long> broken,
				Set<Long> opened) {
			if (!isLoaded(feetPos) || !isLoaded(feetPos.up()) || !isLoaded(feetPos.down())) {
				return false;
			}

			long floorKey = feetPos.down().asLong();
			double feetY = containsPacked(placed, floorKey)
					? feetPos.getY()
					: containsPacked(broken, floorKey) || containsPacked(opened, floorKey)
							? Double.NaN
							: standY(feetPos);

			if (!Double.isFinite(feetY)
					|| feetY < feetPos.getY() - 1.001D
					|| feetY > feetPos.getY() + 0.001D) {
				return false;
			}

			double centerX = feetPos.getX() + 0.5D;
			double centerZ = feetPos.getZ() + 0.5D;
			double halfWidth = Math.max(0.1D, this.mob.getWidth() * 0.5D - 0.001D);
			double height = Math.max(1.0D, this.mob.getHeight() - 0.002D);
			Box body = new Box(
					centerX - halfWidth,
					feetY + 0.001D,
					centerZ - halfWidth,
					centerX + halfWidth,
					feetY + height,
					centerZ + halfWidth);
			BlockPos minimum = BlockPos.ofFloored(body.minX, body.minY, body.minZ);
			BlockPos maximum = BlockPos.ofFloored(
					body.maxX - 0.0001D,
					body.maxY - 0.0001D,
					body.maxZ - 0.0001D);
			for (BlockPos pos : BlockPos.iterate(minimum, maximum)) {
				long key = pos.asLong();
				if (containsPacked(broken, key)) {
					continue;
				}

				VoxelShape shape;
				if (containsPacked(placed, key)) {
					shape = VoxelShapes.fullCube();
				} else {
					BlockState state = this.world.getBlockState(pos);
					if (containsPacked(opened, key) && state.contains(net.minecraft.state.property.Properties.OPEN)) {
						state = state.with(net.minecraft.state.property.Properties.OPEN, true);
					}
					shape = state.getCollisionShape(this.world, pos);
				}

				if (intersectsTerrainShape(body, shape, pos)) { return false; }
			}

			return true;
		}

		@Override
		public boolean pillarBuildable(BlockPos blockPos) {
			if (!this.capabilities.canPillar()
					|| !isLoaded(blockPos)
					|| !this.world.getWorldBorder().contains(blockPos)
					|| !this.world.isInBuildLimit(blockPos)
					|| blockOccupied(blockPos)) {
				return false;
			}

			return CrossedWorldModificationPolicy.canPlaceAfterActorMoves(
					this.world,
					blockPos,
					Blocks.COBBLESTONE.getDefaultState(),
					this.mob);
		}

		@Override
		public boolean centeredFirstStairBuildable(BlockPos source, BlockPos support) {
			if (!isDiscreteStandValid(source)) { return false; }
			if (canCenterForAdjacentStepSupport(this.mob, source, support)) { return true; }
			// Only the alternate staircase's first support can be the actor's
			// current cell. The exact approach and live recertification precede work.
			return support.equals(this.mob.getBlockPos())
					&& canApproachAdjacentStairSource(this.mob, source)
					&& this.world.doesNotIntersectEntities(this.mob, VoxelShapes.cuboid(new Box(support)))
					&& CrossedWorldModificationPolicy.canPlaceAfterActorMoves(
							this.world, support, Blocks.COBBLESTONE.getDefaultState(), this.mob);
		}

		private Boolean crowdDemand;

		private boolean crowdDemand() {
			if (this.crowdDemand == null) {
				this.crowdDemand = hasNearbyNamedCoPursuer(this);
			}
			return this.crowdDemand;
		}

		@Override
		public boolean sealsSharedStairStep(BlockPos pillarBase) {
			BlockPos below = pillarBase.down();
			if (!isLoaded(below) || !this.world.getBlockState(below).isOf(Blocks.COBBLESTONE)
					|| !crowdDemand()) {
				return false;
			}
			// The base is the stand of a paid step. If a neighbouring stand one
			// block lower can walk up onto it, a stacked support would turn that
			// shared +1 rise into an unwalkable +2 for every follower.
			for (Direction direction : HORIZONTAL_DIRECTIONS) {
				BlockPos lowerFeet = below.offset(direction);
				BlockPos lowerFloor = lowerFeet.down();
				if (!isLoaded(lowerFeet) || !isLoaded(lowerFloor) || !isLoaded(lowerFeet.up(2))) { continue; }
				Cell floor = cell(lowerFloor), feet = cell(lowerFeet), head = cell(lowerFeet.up()),
						clearance = cell(lowerFeet.up(2));
				if (floor.solid() && !floor.hazardous() && feet.passable() && !feet.hazardous()
						&& head.passable() && !head.hazardous() && clearance.passable() && !clearance.hazardous()) {
					return true;
				}
			}
			return false;
		}

		@Override
		public boolean sealsSharedStairHeadroom(BlockPos support) {
			BlockPos feet = support.down();
			BlockPos step = feet.down();
			return isLoaded(step) && isLoaded(feet)
					&& this.world.getBlockState(step).isOf(Blocks.COBBLESTONE)
					&& cell(feet).passable() && !cell(feet).hazardous()
					&& crowdDemand();
		}

		@Override
		public boolean crowdClearableStep(BlockPos support) {
			if (!isLoaded(support) || this.targetSnapshot == null || !crowdDemand()
					|| !CrossedWorldModificationPolicy.canPlaceAfterActorMoves(
							this.world, support, Blocks.COBBLESTONE.getDefaultState(), this.mob)) {
				return false;
			}
			Box block = new Box(support);
			if (this.mob.getBoundingBox().intersects(block)) {
				return false;
			}
			// The same bodies vanilla World#canPlace rejects: every live
			// intersection-checked entity, not only hard collidable vehicles.
			java.util.List<net.minecraft.entity.Entity> bodies = this.world.getOtherEntities(this.mob, block,
					entity -> !entity.isRemoved() && entity.intersectionChecked);
			if (bodies.isEmpty()) {
				return false;
			}
			for (net.minecraft.entity.Entity body : bodies) {
				// Clearance is performed by the occupant's own live AI; a body that
				// cannot move itself is a real obstruction, never a cleared cell.
				if (!(body instanceof NamedCrewCrossedEntity other) || !other.isAlive() || other.isAiDisabled()
						|| other.getTarget() != this.targetSnapshot || !other.isOnGround()
						|| other.hasVehicle() || other.isInFluid()
						|| other.getTraversalGoal().hasPendingConstruction()
						|| other.getBlockY() < support.getY() - 1 || other.getBlockY() > support.getY()) {
					return false;
				}
			}
			return true;
		}

		private Cell classify(BlockPos pos) {
			if (!isLoaded(pos)
					|| !this.world.getWorldBorder().contains(pos)
					|| !this.world.isInBuildLimit(pos)) {
				return new Cell(false, false, false, false, false, true, BreakTier.NONE);
			}

			BlockState state = this.world.getBlockState(pos);
			boolean fluid = !state.getFluidState().isEmpty();
			boolean waterloggedSupport = fluid
					&& state.getFluidState().isIn(FluidTags.WATER)
					&& hasUsableSupportSurface(state, pos);
			boolean hazardous = fluid && !waterloggedSupport || CrossedTerrainGeometry.isHazardous(state);
			boolean openEntrance = CrossedBlockBreakHelper.isOpenEntrance(state);
			boolean passable = !hazardous
					&& (state.getCollisionShape(this.world, pos).isEmpty()
							|| state.canPathfindThrough(NavigationType.LAND));
			boolean solid = (!fluid || waterloggedSupport)
					&& !openEntrance
					&& !hazardous
					&& hasUsableSupportSurface(state, pos);
			boolean constructionEnabled = this.capabilities.canPlaceSupport()
					|| this.capabilities.canBuildUp()
					|| this.capabilities.canPillar();
			boolean buildable = constructionEnabled && CrossedWorldModificationPolicy.canPlace(
					this.world,
					pos,
					Blocks.COBBLESTONE.getDefaultState(),
					this.mob);
			boolean withinBreachRadius = (this.capabilities.canBreak() || this.capabilities.canOpen())
					&& isWithinLocalBreachRadius(pos);
			boolean openable = this.capabilities.canOpen()
					&& withinBreachRadius
					&& !openEntrance
					&& state.contains(net.minecraft.state.property.Properties.OPEN)
					&& !state.get(net.minecraft.state.property.Properties.OPEN)
					&& CrossedWorldModificationPolicy.canOpen(this.world, pos, state, this.mob)
					&& CrossedBlockBreakHelper.canCrossedOpen(
					state,
					this.mob.getArchetype(),
					this.mob.isHuntLeader());
			BreakTier breakTier = this.capabilities.canBreak() && withinBreachRadius
					? usableBreakTier(pos, this.capabilities.maxBreakTier())
					: BreakTier.NONE;
			return new Cell(true, passable, solid, buildable, openable, hazardous, breakTier);
		}

		private BreakTier usableBreakTier(BlockPos pos, BreakTier maxTier) {
			BreakTier tier = CrossedBlockBreakHelper.getBreakTier(
					this.world,
					pos,
					maxTier,
					this.mob);
			return tier != BreakTier.NONE && this.mob.getEffectiveBlockBreakTicks(tier) != Integer.MAX_VALUE
					&& CrossedTerrainActionExecutor.hasSafePlannedGravityEnvelope(this.mob, pos)
					? tier
					: BreakTier.NONE;
		}

		private boolean isDiscreteStandValid(BlockPos feetPos) {
			Cell feet = cell(feetPos);
			Cell head = cell(feetPos.up());
			Cell floor = cell(feetPos.down());
			return feet.loaded()
					&& head.loaded()
					&& floor.loaded()
					&& feet.passable()
					&& !feet.hazardous()
					&& head.passable()
					&& !head.hazardous()
					&& floor.solid()
					&& !floor.hazardous()
					&& bodyClear(feetPos);
		}

		private boolean hasUsableSupportSurface(BlockState state, BlockPos pos) {
			return Double.isFinite(standY(pos.up()));
		}

		private double standY(BlockPos feetPos) {
			if (feetPos == null) {
				return Double.NaN;
			}
			long key = feetPos.asLong();
			Double cached = this.standYCache.get(key);
			if (cached != null) {
				return cached;
			}
			double result = CrossedTerrainGeometry.findStandY(this.world, feetPos, this.mob.getWidth());
			this.standYCache.put(key, Double.valueOf(result));
			return result;
		}

		private boolean isWithinLocalBreachRadius(BlockPos pos) {
			int radius = Math.max(0, PressureSettings.getMaxBreachScanRadius());
			BlockPos origin = this.mob.getBlockPos();
			return Math.abs(pos.getX() - origin.getX()) <= radius
					&& Math.abs(pos.getY() - origin.getY()) <= radius
					&& Math.abs(pos.getZ() - origin.getZ()) <= radius;
		}

		private boolean isLoaded(BlockPos pos) {
			return !(this.world instanceof ServerWorld serverWorld)
					|| serverWorld.isChunkLoaded(new ChunkPos(pos).toLong());
		}

	}
}
