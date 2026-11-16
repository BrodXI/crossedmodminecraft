package com.branrod.crossednomad.entity.ai;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTimeout;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.Set;

import org.junit.jupiter.api.Test;

import com.branrod.crossednomad.entity.ai.CrossedTerrainPlanner.ActionType;
import com.branrod.crossednomad.entity.ai.CrossedTerrainPlanner.Capabilities;
import com.branrod.crossednomad.entity.ai.CrossedTerrainPlanner.Cell;
import com.branrod.crossednomad.entity.ai.CrossedTerrainPlanner.TerrainAction;
import com.branrod.crossednomad.entity.ai.CrossedTerrainPlanner.TerrainActionKey;
import com.branrod.crossednomad.entity.ai.CrossedTerrainPlanner.TerrainPlan;
import com.branrod.crossednomad.entity.ai.CrossedTerrainPlanner.TerrainView;
import com.branrod.crossednomad.util.CrossedBlockBreakHelper.BreakTier;

import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;

final class CrossedTerrainPlannerTest {
	@Test
	void physicallyCompleteCrowdedSevenRiseStairMayOverrunThreeSideCellsOnly() {
		assertEquals(3L, CrossedTerrainPlanner.minimumSharedStairProgress(6));
		assertEquals(2L, CrossedTerrainPlanner.minimumSharedStairProgress(5));
		assertEquals(1L, CrossedTerrainPlanner.minimumSharedStairProgress(4));
		assertEquals(1L, CrossedTerrainPlanner.minimumSharedStairProgress(3));
		assertEquals(0L, CrossedTerrainPlanner.minimumSharedStairProgress(2));
		assertEquals(-1L, CrossedTerrainPlanner.minimumSharedStairProgress(1));
		// This is ONLY a necessary geometric bound. The real planner still
		// requires nearby original same-target Named bodies or existing paid
		// cobble, loaded physical support, free placement and a certified
		// upper approach before authorizing any terrain action.
		assertTrue(3 >= CrossedTerrainPlanner.minimumSharedStairProgress(6));
		assertFalse(2 >= CrossedTerrainPlanner.minimumSharedStairProgress(6));
	}

	@Test
	void immutableOverlayFastPathsPreserveMembershipAndSource() throws Exception {
		var add = CrossedTerrainPlanner.class.getDeclaredMethod("copyAndAdd", Set.class, long.class);
		add.setAccessible(true);
		Set<Long> empty = Set.of();
		@SuppressWarnings("unchecked")
		Set<Long> one = (Set<Long>) add.invoke(null, empty, 12345L);
		assertEquals(Set.of(12345L), one);
		assertTrue(empty.isEmpty());
		assertSame(one, add.invoke(null, one, 12345L));
		@SuppressWarnings("unchecked")
		Set<Long> two = (Set<Long>) add.invoke(null, one, -67890L);
		assertEquals(Set.of(12345L, -67890L), two);
		assertEquals(Set.of(12345L), one);
		assertEquals(Set.of(12345L, -67890L, 99L), add.invoke(null, two, 99L));
		org.junit.jupiter.api.Assertions.assertThrows(UnsupportedOperationException.class,
				() -> two.add(42L));
	}

	private static final Cell AIR = new Cell(true, true, false, true, false, false, BreakTier.NONE);
	private static final Cell FLOOR = new Cell(true, false, true, false, false, false, BreakTier.NONE);
	private static final Cell UNBREAKABLE = new Cell(true, false, true, false, false, false, BreakTier.NONE);
	private static final Cell WEAK = new Cell(true, false, true, false, false, false, BreakTier.WEAK);
	private static final Cell MEDIUM = new Cell(true, false, true, false, false, false, BreakTier.MEDIUM);
	private static final Cell CLOSED_ENTRY = new Cell(true, false, true, false, true, false, BreakTier.WEAK);
	private static final Cell WATER = new Cell(true, false, false, false, false, true, BreakTier.NONE);
	private static final Cell UNLOADED = new Cell(false, false, false, false, false, true, BreakTier.NONE);

	@Test
	void elevatedDirectPursuitCanCertifyRealPaidAscentWhenNoNaturalRouteExists() {
		GridTerrain terrain = new GridTerrain();
		terrain.flatArea(-2, 2, -2, 2, 1);
		for (int x = -2; x <= 2; x++) {
			for (int z = -2; z <= 2; z++) {
				for (int y = 4; y <= 9; y++) {
					terrain.put(pos(x, y, z), AIR);
				}
			}
		}
		BlockPos start = pos(0, 1, 0);
		BlockPos elevatedPlayer = pos(0, 7, 0);
		assertTrue(CrossedTerrainPlanner.findExactMutationPlan(
				terrain, start, elevatedPlayer, movementOnly(4, 512, 18), Set.of()).isEmpty(),
				"ordinary walking cannot claim a seven-high natural arrival");
		Capabilities paidPillar = pillarOnly(8, 8, 512, 18);
		TerrainPlan plan = CrossedTerrainPlanner.findExactMutationPlan(
				terrain, start, elevatedPlayer, paidPillar, Set.of()).orElseThrow();
		// The bounded search may return a physically verified first stage rather
		// than a complete seven-high ETA. Require actual upward geometry, not a
		// fabricated complete arrival, and replay all paid supports.
		assertTrue(plan.endpoint().getY() > start.getY(),
				"a staged exact plan must prove a real grounded upward stand");
		assertTrue(plan.actions().stream().anyMatch(a -> a.type() == ActionType.PILLAR_UP));
		assertReplayInvariants(terrain, plan, paidPillar);
	}

	@Test
	void movingPlayerPreservesOnlyLiveFailedPillarSites() {
		BlockPos stand = pos(0, 1, 0);
		TerrainAction blocked = new TerrainAction(ActionType.PILLAR_UP,
				stand, stand, stand.up(), BreakTier.NONE);
		TerrainAction expired = new TerrainAction(ActionType.PILLAR_UP,
				stand.east(), stand.east(), stand.east().up(), BreakTier.NONE);
		TerrainAction unrelated = new TerrainAction(ActionType.PLACE_STEP,
				stand.south(), stand, stand.south().up(), BreakTier.NONE);
		Map<TerrainActionKey, Long> remembered = new LinkedHashMap<>();
		remembered.put(TerrainActionKey.of(blocked), 1644L + 1200L);
		remembered.put(TerrainActionKey.of(expired), 1649L);
		remembered.put(TerrainActionKey.of(unrelated), 1644L + 1200L);
		CrossedTerrainActionExecutor.retainOnlyUnexpiredPillarFailures(remembered, 1649L);
		assertEquals(Set.of(TerrainActionKey.of(blocked)), remembered.keySet(),
				"a moving player cannot wipe a real blocked column or poison other mutations");
		CrossedTerrainActionExecutor.retainOnlyUnexpiredPillarFailures(remembered, 2844L);
		assertTrue(remembered.isEmpty(), "expired physical obstruction tickets must age out");
	}

	@Test
	void blockedPillarTicketMakesTerrainPlannerSeekDifferentSupportedColumn() {
		GridTerrain terrain = new GridTerrain();
		terrain.flatArea(-2, 2, -2, 2, 1);
		for (int x = -2; x <= 2; x++) {
			for (int z = -2; z <= 2; z++) {
				terrain.put(pos(x, 4, z), AIR);
				terrain.put(pos(x, 5, z), AIR);
			}
		}
		BlockPos start = pos(0, 1, 0);
		BlockPos objective = pos(0, 4, 0);
		Capabilities capabilities = pillarOnly(4, 4, 512, 12);
		TerrainPlan first = CrossedTerrainPlanner.findExactMutationPlan(
				terrain, start, objective, capabilities, Set.of()).orElseThrow();
		TerrainAction initialPillar = first.actions().stream()
				.filter(action -> action.type() == ActionType.PILLAR_UP)
				.findFirst().orElseThrow();
		assertEquals(start, initialPillar.blockPos());

		Map<TerrainActionKey, Long> remembered = new LinkedHashMap<>();
		remembered.put(TerrainActionKey.of(initialPillar), 2844L);
		CrossedTerrainActionExecutor.retainOnlyUnexpiredPillarFailures(remembered, 1649L);
		TerrainPlan alternate = CrossedTerrainPlanner.findExactMutationPlan(
				terrain, start, objective, capabilities, remembered.keySet()).orElseThrow();
		assertTrue(alternate.reachesGoal(), "an alternate must prove a complete ascent");
		assertTrue(alternate.actions().stream()
				.anyMatch(action -> action.type() == ActionType.PILLAR_UP
						&& !action.blockPos().equals(initialPillar.blockPos())),
				"the planner must actually change the pillar site, not repeat the failed cube");
		assertFalse(alternate.actions().stream().anyMatch(action ->
				TerrainActionKey.of(action).equals(TerrainActionKey.of(initialPillar))),
				"no route may silently reintroduce the forbidden first pillar");
		assertReplayInvariants(terrain, alternate, capabilities);
	}

	@Test
	void usesAnUnmodifiedWalkOnOpenGround() {
		GridTerrain terrain = new GridTerrain();
		terrain.flatArea(0, 4, 0, 0, 1);
		BlockPos start = pos(0, 1, 0);
		BlockPos objective = pos(4, 1, 0);

		TerrainPlan plan = requirePlan(terrain, start, objective, movementOnly(12, 320, 24));

		assertFalse(plan.actions().isEmpty());
		assertTrue(plan.actions().stream().allMatch(action -> action.type() == ActionType.MOVE));
		assertEquals(0, plan.placements());
		assertEquals(0, plan.breaks());
		assertGoalRange(plan.endpoint(), objective);
	}

	@Test
	void exactLandSweepCanRejectSafeEndpointsWithABlockedPassageBetweenThem() {
		GridTerrain terrain = new GridTerrain();
		terrain.flatArea(0, 2, 0, 0, 1);
		BlockPos start = pos(0, 1, 0);
		terrain.blockLandTransition(start, pos(1, 1, 0));

		assertTrue(CrossedTerrainPlanner.findPlan(
				terrain,
				start,
				pos(2, 1, 0),
				movementOnly(4, 64, 8)).isEmpty());
	}

	@Test
	void detoursAroundAnUnbreakableBarrierBeforeModifyingTerrain() {
		GridTerrain terrain = new GridTerrain();
		terrain.flatArea(0, 4, -1, 1, 1);
		terrain.wall(pos(1, 1, 0), UNBREAKABLE);
		terrain.put(pos(0, 3, 0), UNBREAKABLE);
		BlockPos start = pos(0, 1, 0);
		BlockPos objective = pos(4, 1, 0);

		TerrainPlan plan = requirePlan(terrain, start, objective, movementOnly(12, 320, 24));
		List<BlockPos> movement = movementStands(plan);

		assertTrue(movement.stream().anyMatch(stand -> stand.getZ() != 0), "route should leave the blocked center line");
		assertTrue(plan.actions().stream().noneMatch(TerrainAction::modifiesWorld));
		assertEquals(0, terrain.mutationEnvironmentSafetyChecks,
				"non-mutating traversal must reject blocked feet/head/overhead before mutation-safety probes");
		assertGoalRange(plan.endpoint(), objective);
	}

	@Test
	void movementOnlyRejectsImpossibleGeometryBeforeEntityOccupancyLookup() {
		GridTerrain terrain = new GridTerrain();
		BlockPos start = pos(0, 1, 0);
		terrain.put(start.down(), FLOOR);
		terrain.put(start, AIR);
		terrain.put(start.up(), AIR);

		BlockPos blocked = pos(1, 1, 0);
		terrain.put(blocked.down(), FLOOR);
		terrain.put(blocked, UNBREAKABLE);
		terrain.put(blocked.up(), AIR);
		assertTrue(CrossedTerrainPlanner.findPlan(
				terrain, start, pos(2, 1, 0), movementOnly(4, 64, 8)).isEmpty());
		assertEquals(0, terrain.occupancyChecks,
				"movement-only search must reject a solid destination body before querying entity occupancy");

		terrain = new GridTerrain();
		terrain.put(start.down(), FLOOR);
		terrain.put(start, AIR);
		terrain.put(start.up(), AIR);
		BlockPos unsupported = pos(1, 1, 0);
		terrain.put(unsupported.down(), AIR);
		terrain.put(unsupported, AIR);
		terrain.put(unsupported.up(), AIR);
		assertTrue(CrossedTerrainPlanner.findPlan(
				terrain, start, pos(2, 1, 0), movementOnly(4, 64, 8)).isEmpty());
		assertEquals(0, terrain.occupancyChecks,
				"movement-only search must reject an unsupported destination before querying entity occupancy");

		terrain = new GridTerrain();
		terrain.put(start.down(), FLOOR);
		terrain.put(start, AIR);
		terrain.put(start.up(), AIR);
		terrain.put(start.up(2), UNBREAKABLE);
		BlockPos raised = pos(1, 2, 0);
		terrain.put(raised.down(), FLOOR);
		terrain.put(raised, AIR);
		terrain.put(raised.up(), AIR);
		assertTrue(CrossedTerrainPlanner.findPlan(
				terrain, start, pos(2, 2, 0), movementOnly(4, 64, 8)).isEmpty());
		assertEquals(0, terrain.occupancyChecks,
				"movement-only step-up must reject blocked source overhead before querying destination occupancy");

		terrain = new GridTerrain();
		BlockPos highSource = pos(0, 4, 0);
		terrain.put(highSource.down(), FLOOR);
		terrain.put(highSource, AIR);
		terrain.put(highSource.up(), AIR);
		BlockPos deepLanding = pos(1, 1, 0);
		terrain.put(deepLanding.down(), FLOOR);
		terrain.put(deepLanding, AIR);
		terrain.put(deepLanding.up(), AIR);
		terrain.put(pos(1, 3, 0), AIR);
		terrain.put(pos(1, 4, 0), AIR);
		terrain.put(pos(1, 5, 0), UNBREAKABLE);
		assertTrue(CrossedTerrainPlanner.findPlan(
				terrain, highSource, pos(2, 1, 0), movementOnly(4, 64, 8)).isEmpty());
		assertEquals(0, terrain.occupancyChecks,
				"movement-only deep drop must reject a late blocked sweep before any entity occupancy lookup");
	}

	@Test
	void avoidsARecentlyFailedExactEdgeAndSelectsAnotherValidRoute() {
		GridTerrain terrain = new GridTerrain();
		terrain.flatArea(0, 4, -1, 1, 1);
		BlockPos start = pos(0, 1, 0);
		BlockPos objective = pos(4, 1, 0);
		TerrainActionKey failedEastEdge = new TerrainActionKey(
				ActionType.MOVE,
				pos(1, 1, 0),
				start,
				pos(1, 1, 0));

		TerrainPlan plan = CrossedTerrainPlanner.findPlan(
				terrain,
				start,
				objective,
				movementOnly(8, 320, 24),
				java.util.Set.of(failedEastEdge)).orElseThrow();

		assertFalse(plan.actions().stream().map(TerrainActionKey::of).anyMatch(failedEastEdge::equals));
		assertTrue(movementStands(plan).stream().anyMatch(stand -> stand.getZ() != 0));
		assertGoalRange(plan.endpoint(), objective);
	}

	@Test
	void diagonalCornerWithoutAnAttackApertureIsNotATerminalGoal() {
		GridTerrain terrain = new GridTerrain();
		terrain.flatArea(0, 2, 0, 2, 1);
		BlockPos start = pos(0, 1, 0);
		BlockPos objective = pos(2, 1, 2);
		terrain.wall(pos(2, 1, 1), UNBREAKABLE);
		terrain.wall(pos(1, 1, 2), UNBREAKABLE);

		Optional<TerrainPlan> candidate = CrossedTerrainPlanner.findPlan(
				terrain,
				start,
				objective,
				movementOnly(6, 256, 16));

		candidate.ifPresent(plan -> {
			assertFalse(plan.reachesGoal());
			assertFalse(plan.endpoint().equals(pos(1, 1, 1)), "blocked diagonal corner cannot be terminal");
		});
	}

	@Test
	void broadInvestigationGoalStopsAtItsConfiguredArrivalBoundary() {
		GridTerrain terrain = new GridTerrain();
		terrain.flatArea(0, 12, 0, 0, 1);
		BlockPos start = pos(0, 1, 0);
		BlockPos objective = pos(12, 1, 0);
		Capabilities investigation = new Capabilities(
				false, false, false, false, BreakTier.NONE, false,
				0, 0, 3, 16, 8, 256, 32, 100.0D, 5);

		TerrainPlan plan = requirePlan(terrain, start, objective, investigation);

		assertTrue(plan.endpoint().getSquaredDistance(objective) <= 100.0D);
		assertTrue(plan.endpoint().getX() <= 2, "area traversal should not force exact-center pursuit");
	}

	@Test
	void forbiddenBreachEdgeReroutesThroughASeparatePassage() {
		GridTerrain terrain = new GridTerrain();
		terrain.flatArea(0, 4, 0, 1, 1);
		terrain.wall(pos(1, 1, 0), WEAK);
		terrain.wall(pos(1, 1, 1), WEAK);
		terrain.put(pos(1, 3, 0), UNBREAKABLE);
		terrain.put(pos(1, 3, 1), UNBREAKABLE);
		BlockPos start = pos(0, 1, 0);
		BlockPos objective = pos(4, 1, 0);
		TerrainActionKey failedDirectBreach = new TerrainActionKey(
				ActionType.BREAK,
				pos(1, 2, 0),
				start,
				pos(1, 1, 0));

		TerrainPlan plan = CrossedTerrainPlanner.findPlan(
				terrain,
				start,
				objective,
				breachOnly(2, 8, 512, 24),
				Set.of(failedDirectBreach)).orElseThrow();

		assertActionSources(plan);
		assertFalse(plan.actions().stream().map(TerrainActionKey::of).anyMatch(failedDirectBreach::equals));
		assertEquals(List.of(pos(1, 2, 1), pos(1, 1, 1)), actionBlocks(plan, ActionType.BREAK));
		assertTrue(movementStands(plan).stream().anyMatch(stand -> stand.getZ() == 1));
		assertGoalRange(plan.endpoint(), objective);
	}

	@Test
	void buildsAStraightBridgeToAKnownLanding() {
		GridTerrain terrain = new GridTerrain();
		terrain.stand(pos(0, 1, 0));
		terrain.gapStand(pos(1, 1, 0));
		terrain.gapStand(pos(2, 1, 0));
		terrain.stand(pos(3, 1, 0));
		terrain.stand(pos(4, 1, 0));
		BlockPos start = pos(0, 1, 0);
		BlockPos objective = pos(4, 1, 0);

		TerrainPlan plan = requirePlan(terrain, start, objective, bridgeOnly(8, 12, 320, 24));

		assertEquals(2, plan.placements());
		assertEquals(List.of(pos(1, 0, 0), pos(2, 0, 0)), actionBlocks(plan, ActionType.PLACE_BRIDGE));
		assertGoalRange(plan.endpoint(), objective);
	}

	@Test
	void buildsARaisedBridgeAboveHazardousWaterWithoutReplacingIt() {
		GridTerrain terrain = new GridTerrain();
		terrain.stand(pos(0, 1, 0));
		for (int x = 1; x <= 3; x++) {
			terrain.put(pos(x, 0, 0), WATER);
			terrain.put(pos(x, 1, 0), AIR);
			terrain.put(pos(x, 2, 0), AIR);
			terrain.put(pos(x, 3, 0), AIR);
		}
		terrain.stand(pos(4, 1, 0));
		terrain.stand(pos(5, 1, 0));
		BlockPos start = pos(0, 1, 0);
		BlockPos objective = pos(5, 1, 0);

		Capabilities raisedBridge = new Capabilities(
				true, true, false, false, BreakTier.NONE, false,
				8, 0, 3, 12, 8, 512, 24, 2.25D, 1);
		TerrainPlan plan = requirePlan(terrain, start, objective, raisedBridge);

		assertTrue(plan.actions().stream().anyMatch(action -> action.type() == ActionType.PLACE_STEP));
		assertTrue(plan.actions().stream().anyMatch(action -> action.type() == ActionType.PLACE_BRIDGE));
		assertTrue(actionBlocks(plan, ActionType.PLACE_STEP).stream().allMatch(pos -> pos.getY() == 1));
		assertTrue(actionBlocks(plan, ActionType.PLACE_BRIDGE).stream().allMatch(pos -> pos.getY() == 1));
		assertGoalRange(plan.endpoint(), objective);
	}

	@Test
	void breakableLandingWallCannotAuthorizeTheLongBridge() {
		GridTerrain terrain = new GridTerrain();
		BlockPos start = pos(0, 1, 0);
		BlockPos objective = pos(9, 1, 0);
		terrain.stand(start);
		for (int x = 1; x <= 5; x++) {
			terrain.gapStand(pos(x, 1, 0));
		}
		terrain.stand(pos(6, 1, 0));
		terrain.wall(pos(6, 1, 0), WEAK);
		terrain.put(pos(6, 3, 0), UNBREAKABLE);
		terrain.flatArea(7, 9, 0, 0, 1);

		assertTrue(CrossedTerrainPlanner.findPlan(
				terrain,
				start,
				objective,
				fullAccess(12, 8, 4, 512, 48)).isEmpty(),
				"a downstream breakable wall cannot certify committing an upstream bridge stage");
	}

	@Test
	void protectedLandingWallRejectsTheLongBridgeBeforeAnyPlacement() {
		GridTerrain terrain = new GridTerrain();
		BlockPos start = pos(0, 1, 0);
		BlockPos objective = pos(9, 1, 0);
		terrain.stand(start);
		for (int x = 1; x <= 5; x++) {
			terrain.gapStand(pos(x, 1, 0));
		}
		terrain.stand(pos(6, 1, 0));
		terrain.wall(pos(6, 1, 0), UNBREAKABLE);
		terrain.flatArea(7, 9, 0, 0, 1);

		assertTrue(CrossedTerrainPlanner.findPlan(
				terrain,
				start,
				objective,
				fullAccess(12, 8, 4, 512, 48)).isEmpty());
	}

	@Test
	void placementLimitCannotAuthorizeAnUnfinishedBridge() {
		GridTerrain terrain = new GridTerrain();
		terrain.stand(pos(0, 1, 0));
		terrain.gapStand(pos(1, 1, 0));
		terrain.gapStand(pos(2, 1, 0));
		terrain.stand(pos(3, 1, 0));
		terrain.stand(pos(4, 1, 0));
		BlockPos start = pos(0, 1, 0);
		BlockPos objective = pos(4, 1, 0);

		assertTrue(CrossedTerrainPlanner.findPlan(
				terrain,
				start,
				objective,
				bridgeOnly(1, 8, 320, 24)).isEmpty());

		TerrainPlan complete = requirePlan(terrain, start, objective, bridgeOnly(2, 8, 320, 24));
		assertEquals(2, complete.placements());
		assertEquals(List.of(pos(1, 0, 0), pos(2, 0, 0)), actionBlocks(complete, ActionType.PLACE_BRIDGE));
	}

	@Test
	void plansACompleteBridgeBeyondTheCurrentExecutionBudget() {
		GridTerrain terrain = new GridTerrain();
		BlockPos start = pos(0, 1, 0);
		BlockPos objective = pos(7, 1, 0);
		int currentExecutionBudget = 2;
		terrain.stand(start);

		for (int x = 1; x <= 5; x++) {
			terrain.gapStand(pos(x, 1, 0));
		}

		terrain.stand(pos(6, 1, 0));
		terrain.stand(objective);

		// Route feasibility is intentionally larger than the actor's current burst
		// budget. The executor can consume this verified route in recovered stages.
		TerrainPlan plan = requirePlan(terrain, start, objective, bridgeOnly(6, 8, 1024, 32));

		assertTrue(plan.placements() > currentExecutionBudget);
		assertEquals(
				List.of(pos(1, 0, 0), pos(2, 0, 0), pos(3, 0, 0), pos(4, 0, 0), pos(5, 0, 0)),
				actionBlocks(plan, ActionType.PLACE_BRIDGE));
		assertGoalRange(plan.endpoint(), objective);
	}

	@Test
	void replansOnlyTheMissingSuffixFromAPartiallyBuiltBridge() {
		GridTerrain terrain = new GridTerrain();
		BlockPos start = pos(3, 1, 0);
		BlockPos objective = pos(8, 1, 0);
		for (int x = 0; x <= 3; x++) {
			terrain.stand(pos(x, 1, 0));
		}
		terrain.gapStand(pos(4, 1, 0));
		terrain.gapStand(pos(5, 1, 0));
		terrain.stand(pos(6, 1, 0));
		terrain.stand(pos(7, 1, 0));
		terrain.stand(objective);

		TerrainPlan plan = requirePlan(terrain, start, objective, bridgeOnly(4, 8, 512, 24));

		assertEquals(2, plan.placements());
		assertEquals(
				List.of(pos(4, 0, 0), pos(5, 0, 0)),
				actionBlocks(plan, ActionType.PLACE_BRIDGE));
		assertGoalRange(plan.endpoint(), objective);
	}

	@Test
	void returnsAStagedBridgeOnlyAfterVerifyingADistantLoadedLanding() {
		GridTerrain terrain = new GridTerrain();
		BlockPos start = pos(0, 1, 0);
		BlockPos objective = pos(10, 1, 0);
		terrain.stand(start);

		for (int x = 1; x <= 8; x++) {
			terrain.gapStand(pos(x, 1, 0));
		}

		terrain.stand(pos(9, 1, 0));
		terrain.stand(objective);

		TerrainPlan stage = requirePlan(terrain, start, objective, bridgeOnly(4, 4, 512, 12));

		assertEquals(pos(4, 1, 0), stage.endpoint());
		assertEquals(4, stage.placements());
		assertTrue(stage.actions().stream().allMatch(action ->
				action.type() == ActionType.PLACE_BRIDGE || action.type() == ActionType.MOVE));
		assertFalse(isGoalRange(stage.endpoint(), objective));
	}

	@Test
	void verifiesALongBridgeThatMustDetourBeyondTheLocalPlanningWindow() {
		GridTerrain terrain = new GridTerrain();
		BlockPos start = pos(0, 1, 0);
		BlockPos objective = pos(10, 1, 0);

		for (int x = 0; x <= 10; x++) {
			for (int z = -4; z <= 4; z++) {
				terrain.gapStand(pos(x, 1, z));
			}
		}

		terrain.stand(start);
		terrain.stand(objective);
		for (int z = -3; z <= 3; z++) {
			terrain.wall(pos(5, 1, z), UNBREAKABLE);
		}

		TerrainPlan stage = requirePlan(terrain, start, objective, bridgeOnly(4, 4, 1024, 16));

		assertEquals(pos(4, 1, 0), stage.endpoint());
		assertEquals(4, stage.placements());
		assertFalse(stage.reachesGoal());
	}

	@Test
	void verifiesALongSShapedBridgeBeyondTheLocalPlanningWindow() {
		GridTerrain terrain = new GridTerrain();
		BlockPos start = pos(0, 1, 0);
		BlockPos objective = pos(12, 1, -1);
		terrain.stand(start);
		for (int x = 1; x <= 5; x++) {
			terrain.gapStand(pos(x, 1, 0));
		}
		terrain.gapStand(pos(5, 1, 1));
		terrain.gapStand(pos(5, 1, 2));
		for (int x = 6; x <= 8; x++) {
			terrain.gapStand(pos(x, 1, 2));
		}
		for (int z = 1; z >= -1; z--) {
			terrain.gapStand(pos(8, 1, z));
		}
		for (int x = 9; x < objective.getX(); x++) {
			terrain.gapStand(pos(x, 1, -1));
		}
		terrain.stand(objective);

		TerrainPlan stage = requirePlan(
				terrain,
				start,
				objective,
				bridgeOnly(4, 4, 2048, 16));

		assertEquals(pos(4, 1, 0), stage.endpoint());
		assertEquals(4, stage.placements());
		assertFalse(stage.reachesGoal());
	}

	@Test
	void verifiesAConstructedDetourWhoseEntireLocalStageMovesFartherFromTheTarget() {
		GridTerrain terrain = new GridTerrain();
		BlockPos start = pos(0, 1, 0);
		BlockPos objective = pos(8, 1, 0);
		terrain.stand(start);
		// The only loaded route first bridges five blocks south, then turns east
		// and finally comes back north. With a four-block local radius every
		// executable first-stage endpoint is farther from the objective than start.
		for (int z = 1; z <= 5; z++) {
			terrain.gapStand(pos(0, 1, z));
		}
		for (int x = 1; x <= 8; x++) {
			terrain.gapStand(pos(x, 1, 5));
		}
		for (int z = 1; z <= 4; z++) {
			terrain.gapStand(pos(8, 1, z));
		}
		terrain.stand(objective);

		TerrainPlan stage = requirePlan(
				terrain,
				start,
				objective,
				bridgeOnly(4, 4, 2048, 16));

		assertEquals(pos(0, 1, 4), stage.endpoint());
		assertEquals(4, stage.placements());
		assertTrue(stage.endpoint().getSquaredDistance(objective) > start.getSquaredDistance(objective));
		assertTrue(stage.actions().stream().allMatch(action ->
				action.type() == ActionType.PLACE_BRIDGE || action.type() == ActionType.MOVE));
		assertFalse(stage.reachesGoal());
	}

	@Test
	void verifiesAMeaningfulConstructedFrontierWithOnlySmallLocalProgress() {
		GridTerrain terrain = new GridTerrain();
		BlockPos start = pos(0, 1, 0);
		BlockPos objective = pos(8, 1, 0);
		terrain.stand(start);
		for (int z = 1; z <= 3; z++) {
			terrain.gapStand(pos(0, 1, z));
		}
		for (int x = 1; x <= 8; x++) {
			terrain.gapStand(pos(x, 1, 3));
		}
		for (int z = 1; z <= 2; z++) {
			terrain.gapStand(pos(8, 1, z));
		}
		terrain.stand(objective);

		TerrainPlan stage = requirePlan(
				terrain,
				start,
				objective,
				bridgeOnly(4, 4, 2048, 16));

		double improvement = Math.sqrt(start.getSquaredDistance(objective))
				- Math.sqrt(stage.endpoint().getSquaredDistance(objective));
		assertEquals(pos(1, 1, 3), stage.endpoint());
		assertEquals(4, stage.placements());
		assertTrue(improvement > 0.0D && improvement < 1.25D,
				"the local stage should make real but sub-threshold progress before its proven turn");
		assertFalse(stage.reachesGoal());
	}

	@Test
	void protectedFarBendRejectsEveryInitialSBridgePlacement() {
		GridTerrain terrain = new GridTerrain();
		BlockPos start = pos(0, 1, 0);
		BlockPos objective = pos(12, 1, -1);
		terrain.stand(start);
		for (int x = 1; x <= 5; x++) {
			terrain.gapStand(pos(x, 1, 0));
		}
		terrain.gapStand(pos(5, 1, 1));
		terrain.gapStand(pos(5, 1, 2));
		for (int x = 6; x <= 8; x++) {
			terrain.gapStand(pos(x, 1, 2));
		}
		for (int z = 1; z >= -1; z--) {
			terrain.gapStand(pos(8, 1, z));
		}
		for (int x = 9; x < objective.getX(); x++) {
			terrain.gapStand(pos(x, 1, -1));
		}
		terrain.wall(pos(7, 1, 2), UNBREAKABLE);
		terrain.stand(objective);

		assertTrue(CrossedTerrainPlanner.findPlan(
				terrain,
				start,
				objective,
				bridgeOnly(4, 4, 2048, 16)).isEmpty());
	}

	@Test
	void unloadedFarBendRejectsEveryInitialSBridgePlacement() {
		GridTerrain terrain = new GridTerrain();
		BlockPos start = pos(0, 1, 0);
		BlockPos objective = pos(12, 1, -1);
		terrain.stand(start);
		for (int x = 1; x <= 5; x++) {
			terrain.gapStand(pos(x, 1, 0));
		}
		terrain.gapStand(pos(5, 1, 1));
		terrain.gapStand(pos(5, 1, 2));
		terrain.gapStand(pos(6, 1, 2));
		terrain.gapStand(pos(8, 1, 2));
		for (int z = 1; z >= -1; z--) {
			terrain.gapStand(pos(8, 1, z));
		}
		for (int x = 9; x < objective.getX(); x++) {
			terrain.gapStand(pos(x, 1, -1));
		}
		// Only x=7,z=2 at the far bend is absent from the loaded synthetic view;
		// every cell after it remains a valid continuation.
		terrain.stand(objective);

		assertTrue(CrossedTerrainPlanner.findPlan(
				terrain,
				start,
				objective,
				bridgeOnly(4, 4, 2048, 16)).isEmpty());
	}

	@Test
	void verifiesAStagedBridgeThatClimbsTwiceThenDescendsTwice() {
		GridTerrain terrain = new GridTerrain();
		BlockPos start = pos(0, 1, 0);
		BlockPos objective = pos(10, 1, 0);
		terrain.stand(start);
		for (int x = 1; x <= 4; x++) {
			terrain.gapStand(pos(x, 1, 0));
		}
		terrain.gapStand(pos(5, 2, 0));
		terrain.gapStand(pos(6, 3, 0));
		terrain.gapStand(pos(7, 3, 0));
		terrain.gapStand(pos(8, 2, 0));
		terrain.gapStand(pos(9, 1, 0));
		terrain.stand(objective);
		Capabilities stagedBuilder = new Capabilities(
				true, true, false, false, BreakTier.NONE, false,
				4, 0, 3, 4, 8, 2048, 20, 2.25D, 1);

		TerrainPlan stage = requirePlan(terrain, start, objective, stagedBuilder);

		assertEquals(pos(4, 1, 0), stage.endpoint());
		assertEquals(4, stage.placements());
		assertFalse(stage.reachesGoal());
	}

	@Test
	void hazardousFutureDescentRejectsTheCurrentBridgeStage() {
		GridTerrain terrain = new GridTerrain();
		BlockPos start = pos(0, 1, 0);
		BlockPos objective = pos(10, 1, 0);
		terrain.stand(start);
		for (int x = 1; x <= 4; x++) {
			terrain.gapStand(pos(x, 1, 0));
		}
		terrain.gapStand(pos(5, 2, 0));
		terrain.gapStand(pos(6, 3, 0));
		terrain.gapStand(pos(7, 3, 0));
		terrain.gapStand(pos(8, 2, 0));
		terrain.put(pos(8, 1, 0), WATER);
		terrain.gapStand(pos(9, 1, 0));
		terrain.stand(objective);
		Capabilities stagedBuilder = new Capabilities(
				true, true, false, false, BreakTier.NONE, false,
				4, 0, 3, 4, 8, 2048, 20, 2.25D, 1);

		assertTrue(CrossedTerrainPlanner.findPlan(
				terrain, start, objective, stagedBuilder).isEmpty());
	}

	@Test
	void verticalPreproofCannotSpendTheNextBridgeCandidatesSlice() throws ReflectiveOperationException {
		Class<?> budgetType = Class.forName(CrossedTerrainPlanner.class.getName() + "$VerificationBudget");
		Class<?> attemptType = Class.forName(CrossedTerrainPlanner.class.getName() + "$VerificationAttemptBudget");
		Class<?> nodeType = Class.forName(CrossedTerrainPlanner.class.getName() + "$Node");
		var budgetCtor = budgetType.getDeclaredConstructor(int.class); budgetCtor.setAccessible(true);
		var attemptCtor = attemptType.getDeclaredConstructor(budgetType, int.class); attemptCtor.setAccessible(true);
		var startNode = nodeType.getDeclaredMethod("start", BlockPos.class, double.class); startNode.setAccessible(true);
		var vertical = CrossedTerrainPlanner.class.getDeclaredMethod("hasVerifiedVerticalContinuation",
				TerrainView.class, nodeType, BlockPos.class, Capabilities.class, Set.class, attemptType);
		vertical.setAccessible(true);
		Object shared = budgetCtor.newInstance(128);
		Object firstSlice = attemptCtor.newInstance(shared, 1);
		GridTerrain terrain = new GridTerrain(); terrain.stand(pos(0, 1, 0));
		for (int y=4; y<=11; y++) { terrain.put(pos(0,y,0), AIR); }
		assertEquals(false, vertical.invoke(null, terrain, startNode.invoke(null, pos(0,1,0), 9.0D),
				pos(0,10,0), pillarOnly(4,4,256,8), Set.of(), firstSlice),
				"a vertical proof cannot finish beyond its one-step slice");
		var remaining = budgetType.getDeclaredMethod("remaining"); remaining.setAccessible(true);
		assertEquals(127, remaining.invoke(shared), "vertical preproof must leave the other candidates' allowance intact");
		terrain.flatArea(10,14,0,0,1); terrain.gapStand(pos(11,1,0));
		var continuation = CrossedTerrainPlanner.class.getDeclaredMethod("hasVerifiedConstructedContinuation",
				TerrainView.class, nodeType, BlockPos.class, Capabilities.class, Set.class, attemptType);
		continuation.setAccessible(true);
		assertEquals(true, continuation.invoke(null, terrain, startNode.invoke(null, pos(10,1,0), 4.0D),
				pos(14,1,0), bridgeOnly(1,4,128,8), Set.of(), attemptCtor.newInstance(shared,127)),
				"later legal bridge retains enough shared budget to prove its continuation");
	}

	@Test
	void constructedContinuationChargesTheSharedVerificationBudget() {
		GridTerrain terrain = new GridTerrain();
		BlockPos start = pos(0, 1, 0);
		BlockPos objective = pos(10, 1, 0);
		terrain.stand(start);
		for (int x = 1; x < objective.getX(); x++) {
			terrain.gapStand(pos(x, 1, 0));
		}
		terrain.stand(objective);
		Capabilities boundedBuilder = bridgeOnly(4, 4, 128, 16);

		TerrainPlan stage = requirePlan(terrain, start, objective, boundedBuilder);

		assertTrue(stage.expandedNodes() <= 512,
				"reported outer work must stay within two 128-search + 128-verification pass allowances");
	}

	@Test
	void packedDirectionOrderingPreservesHeuristicAndStableTieOrder() throws ReflectiveOperationException {
		var order = CrossedTerrainPlanner.class.getDeclaredMethod(
				"orderedDirectionOrder", BlockPos.class, BlockPos.class);
		order.setAccessible(true);
		var directionAt = CrossedTerrainPlanner.class.getDeclaredMethod(
				"orderedDirectionAt", int.class, int.class);
		directionAt.setAccessible(true);

		BlockPos from = pos(0, 1, 0);
		int allTied = (int) order.invoke(null, from, pos(0, 9, 0));
		assertEquals(
				List.of(Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST),
				List.of(
						(Direction) directionAt.invoke(null, allTied, 0),
						(Direction) directionAt.invoke(null, allTied, 1),
						(Direction) directionAt.invoke(null, allTied, 2),
						(Direction) directionAt.invoke(null, allTied, 3)),
				"equal heuristics must retain NORTH,SOUTH,WEST,EAST declaration order");

		int biased = (int) order.invoke(null, from, pos(2, 1, 1));
		assertEquals(
				List.of(Direction.EAST, Direction.SOUTH, Direction.NORTH, Direction.WEST),
				List.of(
						(Direction) directionAt.invoke(null, biased, 0),
						(Direction) directionAt.invoke(null, biased, 1),
						(Direction) directionAt.invoke(null, biased, 2),
						(Direction) directionAt.invoke(null, biased, 3)),
				"non-tied neighbors must retain the exact heuristic ordering");

		int partialTie = (int) order.invoke(null, from, pos(0, 1, 2));
		assertEquals(
				List.of(Direction.SOUTH, Direction.WEST, Direction.EAST, Direction.NORTH),
				List.of(
						(Direction) directionAt.invoke(null, partialTie, 0),
						(Direction) directionAt.invoke(null, partialTie, 1),
						(Direction) directionAt.invoke(null, partialTie, 2),
						(Direction) directionAt.invoke(null, partialTie, 3)),
				"equal WEST/EAST scores must keep WEST before EAST");
	}

	@Test
	void verificationHasRemainingHonorsAnExhaustedParentPlannerBudget() throws ReflectiveOperationException {
		Class<?> plannerBudgetType = Class.forName(CrossedTerrainPlanner.class.getName() + "$PlannerWorkBudget");
		Class<?> verificationBudgetType = Class.forName(CrossedTerrainPlanner.class.getName() + "$VerificationBudget");
		var plannerConstructor = plannerBudgetType.getDeclaredConstructor(int.class);
		plannerConstructor.setAccessible(true);
		Object plannerBudget = plannerConstructor.newInstance(1);
		var plannerConsume = plannerBudgetType.getDeclaredMethod("tryConsume");
		plannerConsume.setAccessible(true);
		assertEquals(true, plannerConsume.invoke(plannerBudget));

		var verificationConstructor = verificationBudgetType.getDeclaredConstructor(plannerBudgetType, int.class);
		verificationConstructor.setAccessible(true);
		Object verificationBudget = verificationConstructor.newInstance(plannerBudget, 64);
		var hasRemaining = verificationBudgetType.getDeclaredMethod("hasRemaining");
		hasRemaining.setAccessible(true);

		assertEquals(false, hasRemaining.invoke(verificationBudget),
				"verification setup must not advertise work after its shared parent is exhausted");
	}

	@Test
	void verifierOverlayCopiesOnlyAfterARealMutation() throws ReflectiveOperationException {
		Class<?> copyOnWriteType = Class.forName(CrossedTerrainPlanner.class.getName() + "$CopyOnWriteLongSet");
		var constructor = copyOnWriteType.getDeclaredConstructor(Set.class);
		constructor.setAccessible(true);
		var add = copyOnWriteType.getMethod("add", Object.class);
		add.setAccessible(true);
		var snapshot = copyOnWriteType.getDeclaredMethod("snapshot");
		snapshot.setAccessible(true);

		Set<Long> source = Set.of(11L, 22L);
		Object overlay = constructor.newInstance(source);

		assertEquals(false, add.invoke(overlay, 11L), "adding an existing overlay cell is not a mutation");
		assertSame(source, snapshot.invoke(overlay),
				"a rejected/read-only verifier branch must retain the original immutable state without cloning");

		assertEquals(true, add.invoke(overlay, 33L));
		Object mutated = snapshot.invoke(overlay);
		assertNotSame(source, mutated, "the first real verifier mutation must detach from its parent state");
		assertEquals(Set.of(11L, 22L, 33L), mutated);
	}

	@Test
	void returnedWorkIncludesTheFailedNaturalPassAndRemainsOuterBounded() {
		GridTerrain terrain = new GridTerrain();
		BlockPos start = pos(0, 1, 0);
		BlockPos objective = pos(3, 1, 0);
		terrain.flatArea(-5, 0, -5, 5, 1);
		for (int z = -5; z <= 5; z++) {
			terrain.put(pos(1, 0, z), FLOOR);
			terrain.wall(pos(1, 1, z), z == 0 ? WEAK : UNBREAKABLE);
		}
		terrain.flatArea(2, 3, 0, 0, 1);
		Capabilities boundedBreach = new Capabilities(
				false, false, false, true, BreakTier.WEAK, false,
				0, 2, 3, 5, 8, 64, 8, 2.25D, 1);

		TerrainPlan plan = requirePlan(terrain, start, objective, boundedBreach);

		assertTrue(plan.actions().stream().anyMatch(action -> action.type() == ActionType.BREAK));
		assertTrue(plan.expandedNodes() > boundedBreach.maxExpandedNodes(),
				"reported work must include the exhausted natural-only pass before the breach pass");
		assertTrue(plan.expandedNodes() <= 256,
				"outer work is bounded to two 64-search + 64-verification pass allowances");
	}

	@Test
	void impossibleDirectFrontiersCannotStarveALaterVerifiedConstructionDetour() {
		GridTerrain terrain = new GridTerrain();
		BlockPos start = pos(0, 1, 0);
		BlockPos objective = pos(12, 1, 0);
		terrain.stand(start);
		for (int x = 1; x <= 4; x++) {
			terrain.gapStand(pos(x, 1, 0));
		}
		// A branching direct basin looks attractive but terminates at a protected
		// wall. Its several prefix candidates used to consume the shared proof cap.
		for (int x = 5; x <= 9; x++) {
			for (int z = -2; z <= 2; z++) {
				terrain.gapStand(pos(x, 1, z));
			}
		}
		for (int z = -3; z <= 3; z++) {
			terrain.wall(pos(10, 1, z), UNBREAKABLE);
		}
		for (int x = 1; x <= 10; x++) {
			terrain.wall(pos(x, 1, 3), UNBREAKABLE);
		}

		// The valid route is a disjoint south fork. It receives its own fair proof
		// slice after the closer direct prefixes fail.
		for (int z = 1; z <= 4; z++) {
			terrain.gapStand(pos(0, 1, z));
		}
		for (int x = 1; x <= 12; x++) {
			terrain.gapStand(pos(x, 1, 4));
		}
		for (int z = 1; z <= 3; z++) {
			terrain.gapStand(pos(12, 1, z));
		}
		terrain.stand(objective);

		TerrainPlan stage = requirePlan(
				terrain,
				start,
				objective,
				bridgeOnly(4, 4, 128, 16));

		assertEquals(pos(0, 1, 4), stage.endpoint());
		assertEquals(4, stage.placements());
		assertFalse(stage.reachesGoal());
	}

	@Test
	void verifiesAStagedBridgeThatMustDelayItsRiseUntilAfterAnOverhang() {
		GridTerrain terrain = new GridTerrain();
		BlockPos start = pos(0, 1, 0);
		BlockPos objective = pos(10, 3, 0);
		terrain.stand(start);
		for (int x = 1; x < 10; x++) {
			terrain.gapStand(pos(x, 1, 0));
		}
		terrain.stand(objective);
		for (int x = 0; x <= 7; x++) {
			terrain.put(pos(x, 3, 0), UNBREAKABLE);
		}

		Capabilities stagedBuilder = new Capabilities(
				true, true, false, false, BreakTier.NONE, false,
				4, 0, 3, 4, 8, 1024, 16, 2.25D, 1);
		TerrainPlan stage = requirePlan(terrain, start, objective, stagedBuilder);

		assertEquals(pos(4, 1, 0), stage.endpoint());
		assertEquals(4, stage.placements());
		assertFalse(stage.reachesGoal());
	}

	@Test
	void verifiesAStagedBridgeThatDescendsBeyondTheLocalWindow() {
		GridTerrain terrain = new GridTerrain();
		BlockPos start = pos(0, 7, 0);
		BlockPos objective = pos(10, 0, 0);
		terrain.stand(start);
		int[] standHeights = {6, 5, 4, 3, 2, 1, 1, 1};
		for (int x = 1; x <= standHeights.length; x++) {
			terrain.gapStand(pos(x, standHeights[x - 1], 0));
		}
		terrain.stand(pos(9, 1, 0));
		terrain.stand(objective);

		TerrainPlan stage = requirePlan(
				terrain,
				start,
				objective,
				bridgeOnly(4, 4, 1024, 24));

		assertFalse(stage.reachesGoal());
		assertEquals(pos(4, 3, 0), stage.endpoint());
		assertEquals(4, stage.placements());
		assertTrue(stage.actions().stream().anyMatch(action ->
				action.type() == ActionType.PLACE_BRIDGE && action.standPos().getY() < action.sourcePos().getY()));
	}

	@Test
	void blockedFutureDescentEnvelopeRejectsCurrentBridgeStage() {
		GridTerrain terrain = new GridTerrain();
		BlockPos start = pos(0, 7, 0);
		BlockPos objective = pos(10, 0, 0);
		terrain.stand(start);
		int[] standHeights = {6, 5, 4, 3, 2, 1, 1, 1};
		for (int x = 1; x <= standHeights.length; x++) {
			terrain.gapStand(pos(x, standHeights[x - 1], 0));
		}
		terrain.stand(pos(9, 1, 0));
		terrain.stand(objective);
		for (int x = 5; x <= 9; x++) {
			terrain.put(pos(x, 3, 0), UNBREAKABLE);
			terrain.put(pos(x, 4, 0), UNBREAKABLE);
		}

		assertTrue(CrossedTerrainPlanner.findPlan(
				terrain,
				start,
				objective,
				bridgeOnly(4, 4, 1024, 24)).isEmpty());
	}

	@Test
	void verifiesALongBridgeThatMustPillarAfterTheLanding() {
		GridTerrain terrain = new GridTerrain();
		BlockPos start = pos(0, 1, 0);
		BlockPos objective = pos(8, 10, 0);
		terrain.stand(start);
		for (int x = 1; x <= 6; x++) {
			terrain.gapStand(pos(x, 1, 0));
		}
		terrain.stand(pos(7, 1, 0));
		terrain.stand(pos(8, 1, 0));
		for (int x = 0; x <= 6; x++) {
			terrain.put(pos(x, 3, 0), UNBREAKABLE);
		}
		for (int y = 4; y <= 11; y++) {
			terrain.put(pos(8, y, 0), AIR);
		}

		TerrainPlan stage = requirePlan(
				terrain,
				start,
				objective,
				fullAccess(4, 4, 4, 1536, 24));

		assertFalse(stage.reachesGoal());
		assertEquals(pos(4, 1, 0), stage.endpoint());
		assertEquals(4, stage.placements());
		assertTrue(stage.actions().stream().allMatch(action ->
				action.type() == ActionType.PLACE_BRIDGE || action.type() == ActionType.MOVE));
	}

	@Test
	void verifiesBridgePillarAndLateralStepOntoABroadPlatform() {
		GridTerrain terrain = new GridTerrain();
		BlockPos start = pos(0, 1, 0);
		BlockPos objective = pos(15, 10, 0);
		terrain.stand(start);
		for (int x = 1; x <= 10; x++) {
			terrain.gapStand(pos(x, 1, 0));
		}
		terrain.flatArea(11, 13, 0, 0, 1);
		for (int x = 0; x <= 10; x++) {
			terrain.put(pos(x, 3, 0), UNBREAKABLE);
		}
		for (int y = 4; y <= 11; y++) {
			terrain.put(pos(13, y, 0), AIR);
		}
		for (int x = 14; x <= 16; x++) {
			terrain.stand(pos(x, 10, 0));
		}

		TerrainPlan stage = requirePlan(
				terrain,
				start,
				objective,
				fullAccess(4, 8, 4, 2048, 24));

		assertFalse(stage.reachesGoal());
		assertEquals(pos(4, 1, 0), stage.endpoint());
		assertEquals(4, stage.placements());
		assertTrue(stage.actions().stream().allMatch(action ->
				action.type() == ActionType.PLACE_BRIDGE || action.type() == ActionType.MOVE));
	}

	@Test
	void distantBlockedBridgeFrontierRejectsAllPartialConstruction() {
		GridTerrain terrain = new GridTerrain();
		BlockPos start = pos(0, 1, 0);
		BlockPos objective = pos(10, 1, 0);
		terrain.stand(start);

		for (int x = 1; x <= 8; x++) {
			terrain.gapStand(pos(x, 1, 0));
		}

		terrain.wall(pos(7, 1, 0), UNBREAKABLE);
		terrain.stand(pos(9, 1, 0));
		terrain.stand(objective);

		assertTrue(CrossedTerrainPlanner.findPlan(
				terrain,
				start,
				objective,
				bridgeOnly(4, 4, 512, 12)).isEmpty());
	}

	@Test
	void aSmallNaturalIslandDoesNotProveADistantBridgeByItself() {
		GridTerrain terrain = new GridTerrain();
		BlockPos start = pos(0, 1, 0);
		BlockPos objective = pos(10, 1, 0);
		terrain.stand(start);
		for (int x = 1; x <= 3; x++) {
			terrain.gapStand(pos(x, 1, 0));
		}
		terrain.stand(pos(4, 1, 0));
		terrain.wall(pos(5, 1, 0), UNBREAKABLE);
		terrain.stand(objective);

		assertTrue(CrossedTerrainPlanner.findPlan(
				terrain,
				start,
				objective,
				bridgeOnly(3, 3, 512, 16)).isEmpty());
	}

	@Test
	void diagonalProtectedCornerCannotAuthorizeAStagedBridge() {
		GridTerrain terrain = new GridTerrain();
		BlockPos start = pos(0, 1, 0);
		BlockPos objective = pos(8, 1, 1);
		terrain.stand(start);
		for (int x = 1; x <= 6; x++) {
			terrain.gapStand(pos(x, 1, 0));
		}
		terrain.stand(pos(7, 1, 0));
		terrain.wall(pos(8, 1, 0), UNBREAKABLE);
		terrain.wall(pos(7, 1, 1), UNBREAKABLE);
		terrain.stand(objective);

		assertTrue(CrossedTerrainPlanner.findPlan(
				terrain,
				start,
				objective,
				bridgeOnly(4, 4, 768, 20)).isEmpty());
	}

	@Test
	void aKnownFailedFuturePlacementCannotJustifyCurrentBridgeWork() {
		GridTerrain terrain = new GridTerrain();
		BlockPos start = pos(0, 1, 0);
		BlockPos objective = pos(8, 1, 0);
		terrain.stand(start);
		for (int x = 1; x <= 6; x++) {
			terrain.gapStand(pos(x, 1, 0));
		}
		terrain.stand(pos(7, 1, 0));
		terrain.stand(objective);
		TerrainActionKey failedFuturePlacement = new TerrainActionKey(
				ActionType.PLACE_BRIDGE,
				pos(5, 0, 0),
				pos(4, 1, 0),
				pos(5, 1, 0));

		assertTrue(CrossedTerrainPlanner.findPlan(
				terrain,
				start,
				objective,
				bridgeOnly(4, 4, 768, 20),
				Set.of(failedFuturePlacement)).isEmpty());
	}

	@Test
	void aKnownFailedFutureDoorOpenCannotBeReprovedAsABreak() {
		GridTerrain terrain = new GridTerrain();
		BlockPos start = pos(0, 1, 0);
		BlockPos objective = pos(9, 1, 0);
		terrain.stand(start);
		for (int x = 1; x <= 5; x++) {
			terrain.gapStand(pos(x, 1, 0));
		}
		BlockPos doorway = pos(6, 1, 0);
		terrain.stand(doorway);
		terrain.wall(doorway, CLOSED_ENTRY);
		terrain.linkOpenCompanions(doorway, doorway.up());
		terrain.flatArea(7, 9, 0, 0, 1);
		TerrainActionKey failedOpen = new TerrainActionKey(
				ActionType.OPEN,
				doorway.up(),
				pos(5, 1, 0),
				doorway);

		Optional<TerrainPlan> failedOpenPlan = CrossedTerrainPlanner.findPlan(
				terrain,
				start,
				objective,
				fullAccess(4, 8, 4, 1024, 32),
				Set.of(failedOpen));
		assertTrue(failedOpenPlan.isEmpty(), () -> "unexpected fallback: " + failedOpenPlan.orElseThrow());
	}

	@Test
	void extremeDistantObjectiveCannotAllocateAnUnboundedProofRoute() {
		GridTerrain terrain = new GridTerrain();
		BlockPos start = pos(0, 1, 0);
		terrain.stand(start);
		for (int x = 1; x <= 4; x++) {
			terrain.gapStand(pos(x, 1, 0));
		}
		BlockPos extremeObjective = pos(Integer.MAX_VALUE - 1, 1, 0);

		assertTimeout(Duration.ofSeconds(2), () -> assertTrue(CrossedTerrainPlanner.findPlan(
				terrain,
				start,
				extremeObjective,
				bridgeOnly(4, 4, 256, 16)).isEmpty()));
	}

	@Test
	void bridgeCanTurnAcrossAnIrregularGap() {
		GridTerrain terrain = new GridTerrain();
		terrain.stand(pos(0, 1, 0));
		terrain.gapStand(pos(1, 1, 0));
		terrain.gapStand(pos(2, 1, 0));
		terrain.gapStand(pos(2, 1, 1));
		terrain.gapStand(pos(2, 1, 2));
		terrain.stand(pos(2, 1, 3));
		terrain.stand(pos(2, 1, 4));
		BlockPos start = pos(0, 1, 0);
		BlockPos objective = pos(2, 1, 4);

		TerrainPlan plan = requirePlan(terrain, start, objective, bridgeOnly(8, 12, 320, 24));
		List<BlockPos> bridgeStands = plan.actions().stream()
				.filter(action -> action.type() == ActionType.PLACE_BRIDGE)
				.map(TerrainAction::standPos)
				.toList();

		assertEquals(4, plan.placements());
		assertTrue(bridgeStands.stream().anyMatch(stand -> stand.getX() > 0 && stand.getZ() == 0));
		assertTrue(bridgeStands.stream().anyMatch(stand -> stand.getZ() > 0), "bridge should turn south after moving east");
		assertGoalRange(plan.endpoint(), objective);
	}

	@Test
	void fullAccessPlannerSolvesFourTurnBridgeWithoutElevationStateExplosion() {
		GridTerrain terrain = new GridTerrain();
		BlockPos start = pos(0, 1, 0);
		BlockPos objective = pos(18, 1, 0);
		terrain.stand(start);
		for (int z = 1; z <= 3; z++) {
			terrain.gapStand(pos(0, 1, z));
		}
		terrain.stand(pos(0, 1, 4));
		for (int x = 1; x <= 3; x++) {
			terrain.gapStand(pos(x, 1, 4));
		}
		terrain.stand(pos(4, 1, 4));
		for (int z = 1; z <= 3; z++) {
			terrain.gapStand(pos(4, 1, z));
		}
		terrain.stand(pos(4, 1, 0));
		for (int x = 5; x <= 7; x++) {
			terrain.gapStand(pos(x, 1, 0));
		}
		for (int x = 8; x <= 18; x++) {
			terrain.stand(pos(x, 1, 0));
		}
		Capabilities huntLike = new Capabilities(
				true, true, true, true, BreakTier.MEDIUM, true,
				64, 64, 3, 20, 16, 768, 64, 100.0D, 5);

		TerrainPlan plan = requirePlan(terrain, start, objective, huntLike);

		assertTrue(plan.reachesGoal());
		assertEquals(12, plan.placements());
		assertEquals(12, actionBlocks(plan, ActionType.PLACE_BRIDGE).size());
		assertTrue(plan.actions().stream().noneMatch(action -> action.type() == ActionType.PLACE_STEP));
		assertEquals(pos(8, 1, 0), plan.endpoint());
	}


	@Test
	void followsANaturalStepUp() {
		GridTerrain terrain = new GridTerrain();
		terrain.stand(pos(0, 1, 0));
		terrain.stand(pos(1, 2, 0));
		terrain.stand(pos(2, 2, 0));
		terrain.stand(pos(3, 2, 0));
		BlockPos start = pos(0, 1, 0);
		BlockPos objective = pos(3, 2, 0);

		TerrainPlan plan = requirePlan(terrain, start, objective, movementOnly(8, 320, 24));

		assertTrue(movementStands(plan).stream().anyMatch(stand -> stand.getY() == 2));
		assertTrue(plan.actions().stream().noneMatch(TerrainAction::modifiesWorld));
		assertGoalRange(plan.endpoint(), objective);
	}

	@Test
	void clearsABreakableSourceOverheadBeforeAscending() {
		GridTerrain terrain = new GridTerrain();
		BlockPos start = pos(0, 1, 0);
		BlockPos firstStep = pos(1, 2, 0);
		BlockPos objective = pos(3, 2, 0);
		terrain.stand(start);
		terrain.stand(firstStep);
		terrain.stand(pos(2, 2, 0));
		terrain.stand(objective);
		terrain.put(start.up(2), WEAK);
		Capabilities ascendingBreacher = new Capabilities(
				false, false, false, true, BreakTier.WEAK, false,
				0, 1, 3, 8, 8, 320, 8, 2.25D, 1);

		TerrainPlan plan = requirePlan(terrain, start, objective, ascendingBreacher);

		assertEquals(ActionType.BREAK, plan.actions().get(0).type());
		assertEquals(start.up(2), plan.actions().get(0).blockPos());
		assertEquals(ActionType.MOVE, plan.actions().get(1).type());
		assertEquals(firstStep, plan.actions().get(1).standPos());
		assertEquals(1, plan.breaks());
		assertReplayInvariants(terrain, plan, ascendingBreacher);
	}

	@Test
	void ordersSourceOverheadBeforeDestinationClearanceStepPlacementAndMove() {
		GridTerrain terrain = new GridTerrain();
		BlockPos start = pos(0, 1, 0);
		BlockPos firstStep = pos(1, 2, 0);
		BlockPos objective = pos(2, 2, 0);
		terrain.stand(start);
		terrain.put(start.up(2), CLOSED_ENTRY);
		terrain.gapStand(firstStep);
		terrain.wall(firstStep, WEAK);
		terrain.stand(objective);
		Capabilities exactAscendingBuilder = new Capabilities(
				false, true, false, true, BreakTier.WEAK, true,
				1, 2, 3, 4, 8, 320, 5, 2.25D, 1);

		TerrainPlan plan = requirePlan(terrain, start, objective, exactAscendingBuilder);

		assertEquals(
				List.of(
						ActionType.OPEN,
						ActionType.BREAK,
						ActionType.BREAK,
						ActionType.PLACE_STEP,
						ActionType.MOVE),
				plan.actions().stream().map(TerrainAction::type).toList());
		assertEquals(start.up(2), plan.actions().get(0).blockPos());
		assertEquals(firstStep.up(), plan.actions().get(1).blockPos());
		assertEquals(firstStep, plan.actions().get(2).blockPos());
		assertEquals(firstStep.down(), plan.actions().get(3).blockPos());
		assertReplayInvariants(terrain, plan, exactAscendingBuilder);
	}

	@Test
	void sourceOverheadClearanceHonorsExactActionAndBreakBudgets() {
		GridTerrain terrain = new GridTerrain();
		BlockPos start = pos(0, 1, 0);
		BlockPos firstStep = pos(1, 2, 0);
		BlockPos objective = pos(2, 2, 0);
		terrain.stand(start);
		terrain.put(start.up(2), WEAK);
		terrain.gapStand(firstStep);
		terrain.wall(firstStep, WEAK);
		terrain.stand(objective);
		Capabilities exactBudget = new Capabilities(
				false, true, false, true, BreakTier.WEAK, false,
				1, 3, 3, 4, 8, 320, 5, 2.25D, 1);

		TerrainPlan plan = requirePlan(terrain, start, objective, exactBudget);
		assertEquals(5, plan.actions().size());
		assertEquals(3, plan.breaks());
		assertReplayInvariants(terrain, plan, exactBudget);

		Capabilities shortOneAction = new Capabilities(
				false, true, false, true, BreakTier.WEAK, false,
				1, 3, 3, 4, 8, 320, 4, 2.25D, 1);
		Capabilities shortOneBreak = new Capabilities(
				false, true, false, true, BreakTier.WEAK, false,
				1, 2, 3, 4, 8, 320, 5, 2.25D, 1);
		assertTrue(CrossedTerrainPlanner.findPlan(terrain, start, objective, shortOneAction).isEmpty());
		assertTrue(CrossedTerrainPlanner.findPlan(terrain, start, objective, shortOneBreak).isEmpty());
	}

	@Test
	void protectedSourceOverheadRejectsTheAscentWithoutDamage() {
		GridTerrain terrain = new GridTerrain();
		BlockPos start = pos(0, 1, 0);
		BlockPos objective = pos(3, 2, 0);
		terrain.stand(start);
		terrain.stand(pos(1, 2, 0));
		terrain.stand(pos(2, 2, 0));
		terrain.stand(objective);
		terrain.put(start.up(2), UNBREAKABLE);

		assertTrue(CrossedTerrainPlanner.findPlan(
				terrain,
				start,
				objective,
				breachOnly(4, 8, 320, 12)).isEmpty());
	}

	@Test
	void fluidUnsafeSourceOverheadRejectsTheAscentWithoutDamage() {
		GridTerrain terrain = new GridTerrain();
		BlockPos start = pos(0, 1, 0);
		BlockPos objective = pos(3, 2, 0);
		terrain.stand(start);
		terrain.stand(pos(1, 2, 0));
		terrain.stand(pos(2, 2, 0));
		terrain.stand(objective);
		terrain.put(start.up(2), WEAK);
		terrain.rejectFluidExposingMutation(start.up(2));

		assertTrue(CrossedTerrainPlanner.findPlan(
				terrain,
				start,
				objective,
				breachOnly(4, 8, 320, 12)).isEmpty());
	}

	@Test
	void forbiddenSourceOverheadBreakRejectsTheExactAscentEdge() {
		GridTerrain terrain = new GridTerrain();
		BlockPos start = pos(0, 1, 0);
		BlockPos firstStep = pos(1, 2, 0);
		BlockPos objective = pos(3, 2, 0);
		terrain.stand(start);
		terrain.stand(firstStep);
		terrain.stand(pos(2, 2, 0));
		terrain.stand(objective);
		terrain.put(start.up(2), WEAK);
		TerrainActionKey failedOverhead = new TerrainActionKey(
				ActionType.BREAK,
				start.up(2),
				start,
				firstStep);

		assertTrue(CrossedTerrainPlanner.findPlan(
				terrain,
				start,
				objective,
				breachOnly(4, 8, 320, 12),
				Set.of(failedOverhead)).isEmpty());
	}

	@Test
	void followsBoundedNaturalStepsDown() {
		GridTerrain terrain = new GridTerrain();
		terrain.stand(pos(0, 3, 0));
		terrain.stand(pos(1, 2, 0));
		terrain.stand(pos(2, 1, 0));
		terrain.stand(pos(3, 1, 0));
		BlockPos start = pos(0, 3, 0);
		BlockPos objective = pos(3, 1, 0);

		TerrainPlan plan = requirePlan(terrain, start, objective, movementOnly(8, 320, 24));

		assertTrue(movementStands(plan).stream().anyMatch(stand -> stand.getY() < start.getY()));
		assertTrue(plan.actions().stream().noneMatch(TerrainAction::modifiesWorld));
		assertGoalRange(plan.endpoint(), objective);
	}

	@Test
	void serializesAnAdjacentOneByOneShaftAsOneAtomicDeepDrop() {
		GridTerrain terrain = deepDropTerrain();
		BlockPos source = pos(0, 4, 0);
		BlockPos entry = pos(1, 4, 0);
		BlockPos landing = pos(1, 1, 0);

		TerrainPlan plan = requirePlan(
				terrain,
				source,
				pos(2, 1, 0),
				movementOnly(4, 128, 12));

		assertEquals(List.of(ActionType.DROP_DOWN),
				plan.actions().stream().map(TerrainAction::type).toList());
		TerrainAction drop = plan.actions().get(0);
		assertEquals(entry, drop.blockPos());
		assertEquals(source, drop.sourcePos());
		assertEquals(landing, drop.standPos());
		assertEquals(1, plan.actions().size());
		assertReplayInvariants(terrain, plan, movementOnly(4, 128, 12));
	}

	@Test
	void failedAtomicDeepDropKeyRejectsTheExactShaft() {
		GridTerrain terrain = deepDropTerrain();
		BlockPos source = pos(0, 4, 0);
		BlockPos entry = pos(1, 4, 0);
		BlockPos landing = pos(1, 1, 0);
		TerrainActionKey failed = new TerrainActionKey(
				ActionType.DROP_DOWN,
				entry,
				source,
				landing);

		assertTrue(CrossedTerrainPlanner.findPlan(
				terrain,
				source,
				pos(2, 1, 0),
				movementOnly(4, 128, 12),
				Set.of(failed)).isEmpty());
	}

	@Test
	void activeTargetAtTheOnlyDeepLandingDoesNotHideTheChaseRoute() {
		GridTerrain terrain = deepDropTerrain();
		BlockPos landing = pos(1, 1, 0);
		terrain.occupiedFeet.add(landing.asLong());
		terrain.permittedDropEntityCells.add(landing.asLong());

		TerrainPlan plan = requirePlan(
				terrain,
				pos(0, 4, 0),
				pos(2, 1, 0),
				movementOnly(4, 128, 12));

		assertEquals(List.of(ActionType.DROP_DOWN),
				plan.actions().stream().map(TerrainAction::type).toList());
	}

	@Test
	void unsafeDeepDropShaftsAreRejectedBeforeAnAtomicActionIsReturned() {
		BlockPos source = pos(0, 4, 0);
		BlockPos objective = pos(2, 1, 0);
		BlockPos shaftMiddle = pos(1, 3, 0);

		GridTerrain fluid = deepDropTerrain();
		fluid.put(shaftMiddle, WATER);
		assertTrue(CrossedTerrainPlanner.findPlan(
				fluid, source, objective, movementOnly(4, 128, 12)).isEmpty());

		GridTerrain protectedObstruction = deepDropTerrain();
		protectedObstruction.put(shaftMiddle, UNBREAKABLE);
		assertTrue(CrossedTerrainPlanner.findPlan(
				protectedObstruction, source, objective, movementOnly(4, 128, 12)).isEmpty());

		GridTerrain unloaded = deepDropTerrain();
		unloaded.cells.remove(shaftMiddle.asLong());
		assertTrue(CrossedTerrainPlanner.findPlan(
				unloaded, source, objective, movementOnly(4, 128, 12)).isEmpty());

		GridTerrain unsafeLanding = deepDropTerrain();
		unsafeLanding.put(pos(1, 0, 0), WATER);
		assertTrue(CrossedTerrainPlanner.findPlan(
				unsafeLanding, source, objective, movementOnly(4, 128, 12)).isEmpty());

		GridTerrain occupied = deepDropTerrain();
		occupied.occupiedFeet.add(pos(1, 2, 0).asLong());
		assertTrue(CrossedTerrainPlanner.findPlan(
				occupied, source, objective, movementOnly(4, 128, 12)).isEmpty());

		GridTerrain exactSweepBlocked = deepDropTerrain();
		exactSweepBlocked.rejectDropSweep = true;
		assertTrue(CrossedTerrainPlanner.findPlan(
				exactSweepBlocked, source, objective, movementOnly(4, 128, 12)).isEmpty());
		assertTrue(exactSweepBlocked.dropSweepChecks > 0,
				"fall-altering blocks such as cobwebs must fail the exact body sweep");
	}

	@Test
	void floorHatchCanNeverBeReinterpretedAsAnOrdinaryDeepDrop() {
		GridTerrain terrain = deepDropTerrain();
		BlockPos hatch = pos(1, 3, 0);
		terrain.closedTrapdoor(hatch);

		Optional<TerrainPlan> candidate = CrossedTerrainPlanner.findPlan(
				terrain,
				pos(0, 4, 0),
				pos(2, 1, 0),
				movementOnly(4, 128, 12));

		assertTrue(candidate.isEmpty() || candidate.orElseThrow().actions().stream()
				.noneMatch(action -> action.type() == ActionType.DROP_DOWN));
	}

	@Test
	void buildsATurningTwoStepStaircase() {
		GridTerrain terrain = new GridTerrain();
		BlockPos start = pos(0, 1, 0);
		BlockPos objective = pos(1, 3, 2);
		terrain.stand(start);
		terrain.gapStand(pos(1, 2, 0));
		terrain.gapStand(pos(1, 3, 1));
		terrain.stand(objective);

		TerrainPlan plan = requirePlan(terrain, start, objective, stepOnly(4, 8, 320, 24));

		assertEquals(2, plan.placements());
		assertEquals(List.of(pos(1, 1, 0), pos(1, 2, 1)), actionBlocks(plan, ActionType.PLACE_STEP));
		assertGoalRange(plan.endpoint(), objective);
	}

	@Test
	void opensAnAllowedEntryInsteadOfBreakingIt() {
		GridTerrain terrain = new GridTerrain();
		terrain.flatArea(0, 3, 0, 0, 1);
		terrain.put(pos(1, 1, 0), CLOSED_ENTRY);
		BlockPos start = pos(0, 1, 0);
		BlockPos objective = pos(3, 1, 0);

		TerrainPlan plan = requirePlan(terrain, start, objective, openOnly(8, 128, 16));

		assertEquals(List.of(pos(1, 1, 0)), actionBlocks(plan, ActionType.OPEN));
		assertEquals(0, plan.breaks());
		assertGoalRange(plan.endpoint(), objective);
	}

	@Test
	void mediumBreacherClearsARequiredBodyPassage() {
		GridTerrain terrain = new GridTerrain();
		terrain.flatArea(0, 4, 0, 0, 1);
		terrain.wall(pos(1, 1, 0), MEDIUM);
		terrain.put(pos(1, 3, 0), UNBREAKABLE);
		BlockPos start = pos(0, 1, 0);
		BlockPos objective = pos(4, 1, 0);

		TerrainPlan plan = requirePlan(terrain, start, objective, mediumBreach(2, 8, 320, 24));

		assertEquals(2, plan.breaks());
		assertTrue(plan.actions().stream()
				.filter(action -> action.type() == ActionType.BREAK)
				.allMatch(action -> action.breakTier() == BreakTier.MEDIUM));
	}

	@Test
	void globalBreakLimitAppliesAcrossMultipleBreachColumns() {
		GridTerrain terrain = new GridTerrain();
		terrain.flatArea(0, 6, 0, 0, 1);
		terrain.wall(pos(1, 1, 0), WEAK);
		terrain.wall(pos(3, 1, 0), WEAK);
		terrain.put(pos(1, 3, 0), UNBREAKABLE);
		terrain.put(pos(3, 3, 0), UNBREAKABLE);
		BlockPos start = pos(0, 1, 0);
		BlockPos objective = pos(6, 1, 0);

		assertTrue(CrossedTerrainPlanner.findPlan(
				terrain,
				start,
				objective,
				breachOnly(3, 8, 512, 24)).isEmpty(),
				"three breaks must not partially excavate two required body columns");

		TerrainPlan complete = requirePlan(terrain, start, objective, breachOnly(4, 8, 512, 24));
		assertEquals(4, complete.breaks());
		assertEquals(
				List.of(pos(1, 2, 0), pos(1, 1, 0), pos(3, 2, 0), pos(3, 1, 0)),
				actionBlocks(complete, ActionType.BREAK));
		assertGoalRange(complete.endpoint(), objective);
	}

	@Test
	void exactActionBudgetCountsClearanceAndMovementActions() {
		GridTerrain terrain = new GridTerrain();
		terrain.flatArea(0, 3, 0, 0, 1);
		terrain.wall(pos(1, 1, 0), WEAK);
		terrain.put(pos(1, 3, 0), UNBREAKABLE);
		BlockPos start = pos(0, 1, 0);
		BlockPos objective = pos(3, 1, 0);

		assertTrue(CrossedTerrainPlanner.findPlan(
				terrain,
				start,
				objective,
				breachOnly(2, 8, 128, 3)).isEmpty(),
				"two breaks plus entry movement exhaust three actions before melee range");

		TerrainPlan exactFit = requirePlan(terrain, start, objective, breachOnly(2, 8, 128, 4));
		assertEquals(4, exactFit.actions().size());
		assertEquals(
				List.of(ActionType.BREAK, ActionType.BREAK, ActionType.MOVE, ActionType.MOVE),
				exactFit.actions().stream().map(TerrainAction::type).toList());
		assertGoalRange(exactFit.endpoint(), objective);
	}

	@Test
	void takesACheapNaturalDetourAroundABreakableShortcut() {
		GridTerrain terrain = new GridTerrain();
		terrain.flatArea(0, 4, -1, 1, 1);
		terrain.wall(pos(1, 1, 0), WEAK);
		BlockPos start = pos(0, 1, 0);
		BlockPos objective = pos(4, 1, 0);

		TerrainPlan plan = requirePlan(terrain, start, objective, fullAccess(8, 8, 8, 320, 24));

		assertEquals(0, plan.breaks());
		assertTrue(movementStands(plan).stream().anyMatch(pos -> pos.getZ() != 0));
	}

	@Test
	void walksAroundARavineBeforeSpendingAnAvailableBridgeBudget() {
		GridTerrain terrain = new GridTerrain();
		terrain.flatArea(0, 8, -3, 3, 1);
		for (int x = 1; x <= 5; x++) {
			for (int z = -2; z <= 2; z++) {
				terrain.gapStand(pos(x, 1, z));
			}
		}
		BlockPos start = pos(0, 1, 0);
		BlockPos objective = pos(8, 1, 0);

		TerrainPlan plan = requirePlan(terrain, start, objective, fullAccess(16, 16, 12, 320, 24));

		assertTrue(plan.reachesGoal());
		assertEquals(0, plan.placements(), "a loaded natural bank route must outrank the shorter bridge");
		assertEquals(0, plan.breaks());
		assertTrue(plan.actions().stream().noneMatch(TerrainAction::modifiesWorld));
		assertTrue(
				movementStands(plan).stream().anyMatch(stand -> Math.abs(stand.getZ()) == 3),
				"the route must walk around one end of the five-by-five ravine");
		assertReplayInvariants(terrain, plan, fullAccess(16, 16, 12, 320, 24));
	}

	@Test
	void provesALoadedNaturalDetourThatInitiallyMovesFartherFromTheTarget() {
		GridTerrain terrain = new GridTerrain();
		terrain.flatArea(0, 40, -5, 5, 1);
		for (int z = -4; z <= 4; z++) {
			terrain.wall(pos(1, 1, z), UNBREAKABLE);
		}
		BlockPos start = pos(0, 1, 0);
		BlockPos objective = pos(40, 1, 0);

		TerrainPlan plan = requirePlan(terrain, start, objective, movementOnly(4, 1024, 16));
		List<BlockPos> movement = movementStands(plan);

		assertFalse(plan.reachesGoal());
		assertTrue(plan.actions().stream().noneMatch(TerrainAction::modifiesWorld));
		assertTrue(
				movement.get(0).getSquaredDistance(objective) > start.getSquaredDistance(objective),
				"the only valid route must begin with a heuristic-worsening sideways step");
		assertTrue(
				movement.stream().anyMatch(stand -> Math.abs(stand.getZ()) == 5),
				"the proven route must continue beyond the four-block local window");
		assertTrue(
				Math.sqrt(plan.endpoint().getSquaredDistance(objective))
						<= Math.sqrt(start.getSquaredDistance(objective)) - 1.25D,
				"a natural continuation is executable only after proving meaningful progress");
	}

	@Test
	void stagesAContinuousNaturalClimbEvenWhileAltitudeWorsensTheWeightedHeuristic() {
		GridTerrain terrain = new GridTerrain();
		BlockPos start = pos(0, 1, 0);
		BlockPos objective = pos(40, 1, 0);
		terrain.stand(start);
		for (int x = 1; x <= 8; x++) {
			terrain.stand(pos(x, x + 1, 0));
		}

		TerrainPlan stage = requirePlan(terrain, start, objective, movementOnly(12, 320, 24));

		assertFalse(stage.reachesGoal());
		assertEquals(pos(8, 9, 0), stage.endpoint());
		assertTrue(stage.actions().stream().noneMatch(TerrainAction::modifiesWorld));
		assertTrue(
				stage.endpoint().getSquaredDistance(objective.getX(), stage.endpoint().getY(), objective.getZ())
						< start.getSquaredDistance(objective.getX(), start.getY(), objective.getZ()),
				"the bounded natural stage must make horizontal progress toward the objective");
		assertTrue(
				Math.hypot(
						stage.endpoint().getX() - objective.getX(),
						stage.endpoint().getZ() - objective.getZ())
						+ Math.abs(stage.endpoint().getY() - objective.getY()) * 1.35D
						> Math.hypot(start.getX() - objective.getX(), start.getZ() - objective.getZ()),
				"the regression requires vertical distance to make the ordinary weighted heuristic look worse");
	}

	@Test
	void findsABoundedNaturalContourClimbAfterAnInitiallyWorseningDetour() {
		GridTerrain terrain = new GridTerrain();
		BlockPos start = pos(0, 1, 0);
		BlockPos objective = pos(40, 1, 0);
		terrain.flatArea(-12, 0, -12, 12, 1);
		for (int z = -10; z <= 10; z++) {
			terrain.wall(pos(1, 1, z), UNBREAKABLE);
		}
		for (int x = 1; x <= 8; x++) {
			terrain.stand(pos(x, x + 1, -11));
		}

		TerrainPlan stage = requirePlan(terrain, start, objective, movementOnly(12, 320, 24));

		assertFalse(stage.reachesGoal());
		assertEquals(pos(8, 9, -11), stage.endpoint());
		assertTrue(stage.actions().stream().noneMatch(TerrainAction::modifiesWorld));
		assertTrue(
				movementStands(stage).stream().anyMatch(stand -> stand.getZ() == -11),
				"the route must prove the loaded contour around the barrier before climbing");
	}

	@Test
	void prefersTheLongNaturalContourWhenDirectTerrainWorkCreatesSearchBranches() {
		GridTerrain terrain = new GridTerrain();
		BlockPos start = pos(0, 1, 0);
		BlockPos objective = pos(40, 1, 0);
		terrain.flatArea(-12, 0, -12, 12, 1);
		for (int z = -10; z <= 10; z++) {
			terrain.wall(pos(1, 1, z), WEAK);
			terrain.put(pos(1, 3, z), UNBREAKABLE);
		}
		for (int x = 1; x <= 8; x++) {
			terrain.stand(pos(x, x + 1, -11));
		}

		TerrainPlan stage = requirePlan(terrain, start, objective, fullAccess(16, 16, 12, 320, 24));

		assertFalse(stage.reachesGoal());
		assertEquals(pos(8, 9, -11), stage.endpoint());
		assertTrue(stage.actions().stream().noneMatch(TerrainAction::modifiesWorld));
	}

	@Test
	void naturalRecoveryIgnoresUnverifiedConstructionBranchesWhileFindingAContour() {
		GridTerrain terrain = new GridTerrain();
		BlockPos start = pos(0, 1, 0);
		BlockPos objective = pos(40, 1, 0);
		terrain.flatArea(-12, 0, -12, 12, 1);
		for (int x = 1; x <= 12; x++) {
			for (int z = -10; z <= 10; z++) {
				terrain.gapStand(pos(x, 1, z));
			}
		}
		for (int x = 1; x <= 8; x++) {
			terrain.stand(pos(x, x + 1, -11));
		}

		TerrainPlan stage = requirePlan(terrain, start, objective, fullAccess(16, 16, 12, 320, 24));

		assertFalse(stage.reachesGoal());
		assertEquals(pos(8, 9, -11), stage.endpoint());
		assertTrue(stage.actions().stream().noneMatch(TerrainAction::modifiesWorld));
	}

	@Test
	void rejectsASidewaysNaturalFrontierWhenContinuationIsUnloaded() {
		GridTerrain terrain = new GridTerrain();
		terrain.flatArea(0, 40, -4, 4, 1);
		for (int z = -4; z <= 4; z++) {
			terrain.wall(pos(1, 1, z), UNBREAKABLE);
		}

		assertTrue(CrossedTerrainPlanner.findPlan(
				terrain,
				pos(0, 1, 0),
				pos(40, 1, 0),
				movementOnly(4, 1024, 16)).isEmpty(),
				"the planner must not execute a sideways stage without loaded proof ahead");
	}

	@Test
	void pillarsVerticallyWhenACompactTowerHasNoStairFootprint() {
		GridTerrain terrain = new GridTerrain();
		BlockPos start = pos(0, 1, 0);
		BlockPos objective = pos(0, 4, 0);
		terrain.stand(start);
		terrain.put(pos(0, 4, 0), AIR);
		terrain.put(pos(0, 5, 0), AIR);

		TerrainPlan plan = requirePlan(terrain, start, objective, pillarOnly(4, 4, 128, 8));

		assertEquals(2, plan.placements());
		assertEquals(List.of(pos(0, 1, 0), pos(0, 2, 0)), actionBlocks(plan, ActionType.PILLAR_UP));
		assertTrue(plan.actions().stream().allMatch(action -> action.type() == ActionType.PILLAR_UP));
		assertGoalRange(plan.endpoint(), objective);
	}

	@Test
	void clearsSuccessiveLowCeilingsBeforeEachVerticalPillarStep() {
		GridTerrain terrain = new GridTerrain();
		BlockPos start = pos(0, 1, 0);
		BlockPos objective = pos(0, 5, 0);
		terrain.stand(start);
		terrain.put(pos(0, 3, 0), WEAK);
		terrain.put(pos(0, 4, 0), WEAK);
		terrain.put(pos(0, 5, 0), AIR);
		terrain.put(pos(0, 6, 0), AIR);

		TerrainPlan plan = requirePlan(
				terrain,
				start,
				objective,
				new Capabilities(false, true, true, true, BreakTier.WEAK, false, 4, 2, 3, 4, 6, 256, 12, 2.25D, 1));

		assertEquals(List.of(pos(0, 3, 0), pos(0, 4, 0)), actionBlocks(plan, ActionType.BREAK));
		assertEquals(
				List.of(pos(0, 1, 0), pos(0, 2, 0), pos(0, 3, 0)),
				actionBlocks(plan, ActionType.PILLAR_UP));
		assertEquals(
				List.of(
						ActionType.BREAK,
						ActionType.PILLAR_UP,
						ActionType.BREAK,
						ActionType.PILLAR_UP,
						ActionType.PILLAR_UP),
				plan.actions().stream().map(TerrainAction::type).toList());
		assertEquals(start, plan.actions().get(0).sourcePos());
		assertEquals(pos(0, 2, 0), plan.actions().get(2).sourcePos());
		assertGoalRange(plan.endpoint(), objective);
	}

	@Test
	void verticalRetryKeepsClearanceBreakingInsteadOfExhaustingSidewaysRoutes() {
		GridTerrain terrain = new GridTerrain();
		BlockPos start = pos(0, 1, 0);
		BlockPos objective = pos(0, 4, 0);
		terrain.flatArea(-4, 4, -4, 4, 1);
		terrain.put(pos(0, 3, 0), WEAK);
		terrain.put(objective, AIR);
		terrain.put(objective.up(), AIR);

		TerrainPlan plan = CrossedTerrainPlanner.findExactMutationPlan(
				terrain,
				start,
				objective,
				new Capabilities(false, true, true, true, BreakTier.WEAK, false,
						4, 2, 3, 4, 4, 3, 8, 2.25D, 1),
				Set.of()).orElseThrow(() -> new AssertionError(
						"a directly overhead target must retain a bounded break+pillar retry instead of spending the whole search sideways"));

		assertTrue(plan.reachesGoal(), "the focused vertical retry must prove the complete climb");
		assertEquals(List.of(pos(0, 3, 0)), actionBlocks(plan, ActionType.BREAK));
		assertEquals(List.of(pos(0, 1, 0), pos(0, 2, 0)), actionBlocks(plan, ActionType.PILLAR_UP));
	}

	@Test
	void canRemoveAnOpenedDoorThenPillarFromItsFormerCell() {
		GridTerrain terrain = new GridTerrain();
		BlockPos start = pos(0, 1, 0);
		BlockPos doorway = pos(1, 1, 0);
		BlockPos objective = pos(1, 5, 0);
		terrain.stand(start);
		terrain.put(start.up(2), UNBREAKABLE);
		terrain.stand(doorway);
		terrain.wall(doorway, CLOSED_ENTRY);
		terrain.linkOpenCompanions(doorway, doorway.up());
		for (int y = 3; y <= 6; y++) {
			terrain.put(pos(1, y, 0), AIR);
		}

		TerrainPlan plan = requirePlan(
				terrain,
				start,
				objective,
				fullAccess(8, 8, 5, 1024, 40));

		assertTrue(plan.actions().stream().anyMatch(action -> action.type() == ActionType.OPEN));
		assertTrue(actionBlocks(plan, ActionType.BREAK).contains(doorway));
		assertEquals(1, plan.actions().stream()
				.filter(action -> action.type() == ActionType.BREAK)
				.filter(action -> action.blockPos().equals(doorway)
						|| action.blockPos().equals(doorway.up()))
				.count(), "breaking either door half must remove both in the virtual overlay: " + plan.actions());
		assertTrue(plan.actions().stream().anyMatch(action -> action.type() == ActionType.PILLAR_UP));
		assertReplayInvariants(terrain, plan, fullAccess(8, 8, 5, 1024, 40));
		assertGoalRange(plan.endpoint(), objective);
	}

	@Test
	void clearsAndPillarsThroughAOneBlockShaftToAnOffsetTarget() {
		GridTerrain terrain = new GridTerrain();
		BlockPos start = pos(0, 1, 0);
		BlockPos objective = pos(1, 8, 0);
		terrain.stand(start);

		for (int y = 1; y <= 8; y++) {
			terrain.put(pos(0, y, 0), AIR);
		}

		for (int y = 1; y <= 6; y++) {
			for (int x = -1; x <= 1; x++) {
				for (int z = -1; z <= 1; z++) {
					if (x != 0 || z != 0) {
						terrain.put(pos(x, y, z), UNBREAKABLE);
					}
				}
			}
		}

		terrain.put(pos(0, 3, 0), WEAK);
		terrain.put(pos(1, 7, 0), FLOOR);
		terrain.put(objective, AIR);
		terrain.put(objective.up(), AIR);

		TerrainPlan plan = requirePlan(
				terrain,
				start,
				objective,
				new Capabilities(false, true, true, true, BreakTier.MEDIUM, false, 16, 16, 3, 4, 16, 768, 64, 2.25D, 1));

		assertEquals(List.of(pos(0, 3, 0)), actionBlocks(plan, ActionType.BREAK));
		assertEquals(6, actionBlocks(plan, ActionType.PILLAR_UP).size());
		assertEquals(pos(0, 7, 0), plan.endpoint());
		assertTrue(plan.reachesGoal());
	}

	@Test
	void refusesABlindPillarThatCannotReachOrReconnect() {
		GridTerrain terrain = new GridTerrain();
		BlockPos start = pos(0, 1, 0);
		terrain.stand(start);
		for (int y = 4; y <= 7; y++) {
			terrain.put(pos(0, y, 0), AIR);
		}

		assertTrue(CrossedTerrainPlanner.findPlan(
				terrain,
				start,
				pos(0, 10, 0),
				pillarOnly(4, 4, 128, 8)).isEmpty());
	}

	@Test
	void returnsAStagedPillarOnlyAfterVerifyingTheLoadedColumnBeyondItsPlanRange() {
		GridTerrain terrain = new GridTerrain();
		BlockPos start = pos(0, 1, 0);
		BlockPos objective = pos(0, 10, 0);
		terrain.stand(start);

		for (int y = 4; y <= 10; y++) {
			terrain.put(pos(0, y, 0), AIR);
		}

		TerrainPlan stage = requirePlan(terrain, start, objective, pillarOnly(4, 4, 256, 8));

		assertEquals(pos(0, 5, 0), stage.endpoint());
		assertEquals(4, stage.placements());
		assertEquals(
				List.of(pos(0, 1, 0), pos(0, 2, 0), pos(0, 3, 0), pos(0, 4, 0)),
				actionBlocks(stage, ActionType.PILLAR_UP));
		assertTrue(stage.actions().stream().allMatch(action -> action.type() == ActionType.PILLAR_UP));
		assertFalse(isGoalRange(stage.endpoint(), objective), "the executor should replan this verified route in stages");
	}

	@Test
	void verifiesPurePillarStageBeforeCrossingAndDescendingToASameHeightTarget() {
		GridTerrain terrain = new GridTerrain();
		BlockPos start = pos(0, 1, 0);
		BlockPos objective = pos(4, 1, 0);
		terrain.stand(start);
		// A tight four-block-high obstruction leaves no staircase footprint. The
		// route must pillar away from the same-height objective, cross its top, then
		// use two safe drops to return to ground level.
		for (int y = 1; y <= 4; y++) {
			for (int x = -1; x <= 1; x++) {
				for (int z = -1; z <= 1; z++) {
					if (x != 0 || z != 0) {
						terrain.put(pos(x, y, z), UNBREAKABLE);
					}
				}
			}
			terrain.put(pos(0, y, 0), AIR);
		}
		terrain.put(pos(0, 5, 0), AIR);
		terrain.put(pos(0, 6, 0), AIR);
		terrain.stand(pos(1, 5, 0));
		terrain.stand(pos(2, 2, 0));
		terrain.put(pos(2, 5, 0), AIR);
		terrain.put(pos(2, 6, 0), AIR);
		terrain.stand(pos(3, 1, 0));
		terrain.stand(objective);
		Capabilities stagedClimber = new Capabilities(
				true, true, true, false, BreakTier.NONE, false,
				2, 0, 3, 4, 8, 1024, 12, 2.25D, 1);

		TerrainPlan stage = requirePlan(terrain, start, objective, stagedClimber);

		assertEquals(pos(0, 3, 0), stage.endpoint());
		assertEquals(2, stage.placements());
		assertTrue(stage.actions().stream().allMatch(action -> action.type() == ActionType.PILLAR_UP));
		assertTrue(stage.endpoint().getSquaredDistance(objective) > start.getSquaredDistance(objective));
		assertFalse(stage.reachesGoal());
	}

	@Test
	void constructedPillarProofNeverQueriesEntityOccupancyAcrossAnUnloadedFrontier() {
		GridTerrain terrain = new GridTerrain();
		BlockPos start = pos(0, 1, 0);
		BlockPos objective = pos(4, 1, 0);
		terrain.stand(start);
		terrain.stand(objective);
		terrain.throwOnUnloadedOccupancy = true;
		Capabilities stagedClimber = new Capabilities(
				true, true, true, false, BreakTier.NONE, false,
				2, 0, 3, 4, 8, 256, 12, 2.25D, 1);

		assertTrue(CrossedTerrainPlanner.findPlan(
				terrain,
				start,
				objective,
				stagedClimber).isEmpty());
	}

	@Test
	void verifiesAStagedPillarThatMustExitLaterallyAtTheTop() {
		GridTerrain terrain = new GridTerrain();
		BlockPos start = pos(0, 1, 0);
		BlockPos objective = pos(3, 10, 0);
		terrain.stand(start);
		for (int y = 1; y <= 11; y++) {
			terrain.put(pos(0, y, 0), AIR);
		}
		for (int y = 1; y <= 8; y++) {
			for (int x = -1; x <= 1; x++) {
				for (int z = -1; z <= 1; z++) {
					if (x != 0 || z != 0) {
						terrain.put(pos(x, y, z), UNBREAKABLE);
					}
				}
			}
		}
		terrain.gapStand(pos(1, 10, 0));
		terrain.gapStand(pos(2, 10, 0));
		terrain.stand(objective);

		Capabilities stagedTower = new Capabilities(
				true, true, true, false, BreakTier.NONE, false,
				4, 0, 3, 4, 4, 512, 12, 2.25D, 1);
		TerrainPlan stage = requirePlan(terrain, start, objective, stagedTower);

		assertEquals(pos(0, 5, 0), stage.endpoint());
		assertEquals(4, stage.placements());
		assertTrue(stage.actions().stream().allMatch(action -> action.type() == ActionType.PILLAR_UP));
		assertFalse(stage.reachesGoal());
	}

	@Test
	void protectedFutureCeilingRejectsAStagedPillarBeforeAnyConstruction() {
		GridTerrain terrain = new GridTerrain();
		BlockPos start = pos(0, 1, 0);
		BlockPos objective = pos(0, 10, 0);
		terrain.stand(start);

		for (int y = 4; y <= 10; y++) {
			terrain.put(pos(0, y, 0), AIR);
		}

		terrain.put(pos(0, 8, 0), UNBREAKABLE);

		assertTrue(CrossedTerrainPlanner.findPlan(
				terrain,
				start,
				objective,
				pillarOnly(4, 4, 256, 8)).isEmpty());
	}

	@Test
	void minesExactlyAOneByTwoPassage() {
		GridTerrain terrain = new GridTerrain();
		terrain.flatArea(0, 4, 0, 0, 1);
		terrain.wall(pos(1, 1, 0), WEAK);
		terrain.put(pos(1, 3, 0), UNBREAKABLE);
		BlockPos start = pos(0, 1, 0);
		BlockPos objective = pos(4, 1, 0);

		TerrainPlan plan = requirePlan(terrain, start, objective, breachOnly(2, 8, 320, 24));

		assertEquals(2, plan.breaks());
		assertEquals(List.of(pos(1, 2, 0), pos(1, 1, 0)), actionBlocks(plan, ActionType.BREAK));
		assertEquals(0, plan.placements());
		assertGoalRange(plan.endpoint(), objective);
	}

	@Test
	void excavatesABoundedDescendingStaircaseOneReachableStepAtATime() {
		GridTerrain terrain = new GridTerrain();
		BlockPos start = pos(0, 3, 0);
		BlockPos objective = pos(3, 1, 0);
		terrain.stand(start);
		terrain.stand(pos(1, 2, 0));
		terrain.wall(pos(1, 2, 0), WEAK);
		terrain.stand(pos(2, 1, 0));
		terrain.wall(pos(2, 1, 0), WEAK);
		terrain.stand(objective);

		TerrainPlan plan = requirePlan(terrain, start, objective, breachOnly(4, 6, 512, 16));

		// The cheapest safe route cuts the first full body column, then removes
		// only the second overhang and deliberately keeps its lower block as a
		// ledge before dropping to natural ground. It must not over-mine the stair.
		assertEquals(
				List.of(pos(1, 3, 0), pos(1, 2, 0), pos(2, 2, 0)),
				actionBlocks(plan, ActionType.BREAK));
		assertTrue(movementStands(plan).stream().anyMatch(stand -> stand.equals(pos(1, 2, 0))));
		assertTrue(movementStands(plan).stream().anyMatch(stand -> stand.getY() < start.getY()));
		assertGoalRange(plan.endpoint(), objective);
	}

	@Test
	void provesADeepDescendingTunnelAcrossMultipleLocalStages() {
		GridTerrain terrain = new GridTerrain();
		BlockPos start = pos(0, 7, 0);
		BlockPos objective = pos(10, 0, 0);
		terrain.stand(start);
		int[] standHeights = {6, 5, 4, 3, 2, 1, 1, 1, 1};
		for (int x = 1; x <= standHeights.length; x++) {
			BlockPos stand = pos(x, standHeights[x - 1], 0);
			terrain.stand(stand);
			terrain.wall(stand, WEAK);
		}
		terrain.stand(objective);
		Capabilities stagedDescendingBreacher = new Capabilities(
				false, false, false, true, BreakTier.WEAK, false,
				0, 32, 1, 3, 12, 1024, 12, 2.25D, 1);

		TerrainPlan stage = requirePlan(terrain, start, objective, stagedDescendingBreacher);

		assertFalse(stage.reachesGoal());
		assertTrue(stage.endpoint().getY() < start.getY());
		assertTrue(stage.breaks() >= 2);
		assertTrue(stage.actions().size() <= stagedDescendingBreacher.maxActions());
	}

	@Test
	void provesALongAscendingTunnelAcrossMultipleLocalStages() {
		GridTerrain terrain = new GridTerrain();
		BlockPos start = pos(0, 1, 0);
		BlockPos objective = pos(10, 7, 0);
		terrain.stand(start);
		// The future climb is deliberately irregular: after the local stage it
		// alternates level/rise and then rises twice. Neither an all-early nor an
		// all-late rise schedule can prove this tunnel.
		int[] standHeights = {2, 2, 3, 3, 4, 4, 5, 6, 6};
		for (int x = 1; x <= standHeights.length; x++) {
			BlockPos stand = pos(x, standHeights[x - 1], 0);
			terrain.stand(stand);
			terrain.wall(stand, WEAK);
		}
		terrain.stand(objective);
		Capabilities stagedAscendingBreacher = new Capabilities(
				false, false, false, true, BreakTier.WEAK, false,
				0, 32, 1, 3, 12, 1024, 12, 2.25D, 1);

		TerrainPlan stage = requirePlan(terrain, start, objective, stagedAscendingBreacher);

		assertFalse(stage.reachesGoal());
		assertEquals(pos(3, 3, 0), stage.endpoint());
		assertTrue(stage.endpoint().getY() > start.getY());
		assertTrue(stage.breaks() >= 4);
		assertTrue(stage.actions().size() <= stagedAscendingBreacher.maxActions());
		assertReplayInvariants(terrain, stage, stagedAscendingBreacher);
	}

	@Test
	void breakableFutureSourceOverheadCanProveAnAscendingTunnelStage() {
		GridTerrain terrain = new GridTerrain();
		BlockPos start = pos(0, 1, 0);
		BlockPos objective = pos(10, 7, 0);
		terrain.stand(start);
		int[] standHeights = {2, 2, 3, 3, 4, 4, 5, 6, 6};
		for (int x = 1; x <= standHeights.length; x++) {
			BlockPos stand = pos(x, standHeights[x - 1], 0);
			terrain.stand(stand);
			terrain.wall(stand, WEAK);
		}
		terrain.stand(objective);
		terrain.put(pos(6, 6, 0), WEAK);
		Capabilities stagedAscendingBreacher = new Capabilities(
				false, false, false, true, BreakTier.WEAK, false,
				0, 32, 1, 3, 12, 1024, 12, 2.25D, 1);

		TerrainPlan stage = requirePlan(terrain, start, objective, stagedAscendingBreacher);

		assertFalse(stage.reachesGoal());
		assertEquals(pos(3, 3, 0), stage.endpoint());
		assertFalse(actionBlocks(stage, ActionType.BREAK).contains(pos(6, 6, 0)),
				"rolling proof must not execute the future overhead in the current stage");
		assertReplayInvariants(terrain, stage, stagedAscendingBreacher);
	}

	@Test
	void protectedFutureSourceOverheadRejectsAnAscendingTunnelBeforeFacadeDamage() {
		GridTerrain terrain = new GridTerrain();
		BlockPos start = pos(0, 1, 0);
		BlockPos objective = pos(10, 7, 0);
		terrain.stand(start);
		int[] standHeights = {2, 2, 3, 3, 4, 4, 5, 6, 6};
		for (int x = 1; x <= standHeights.length; x++) {
			BlockPos stand = pos(x, standHeights[x - 1], 0);
			terrain.stand(stand);
			terrain.wall(stand, WEAK);
		}
		terrain.stand(objective);
		// Rising from (6,4,0) to the next stair sweeps (6,6,0). The
		// local planner cannot clear that non-destination cell during the move.
		terrain.put(pos(6, 6, 0), UNBREAKABLE);
		Capabilities stagedAscendingBreacher = new Capabilities(
				false, false, false, true, BreakTier.WEAK, false,
				0, 32, 1, 3, 12, 1024, 12, 2.25D, 1);

		Optional<TerrainPlan> plan = CrossedTerrainPlanner.findPlan(
				terrain,
				start,
				objective,
				stagedAscendingBreacher);

		assertTrue(plan.isEmpty(), "future protected sweep clearance must reject all local facade damage");
	}

	@Test
	void composesBridgeAndBreachInOnePlan() {
		GridTerrain terrain = new GridTerrain();
		terrain.stand(pos(0, 1, 0));
		terrain.gapStand(pos(1, 1, 0));
		terrain.stand(pos(2, 1, 0));
		terrain.wall(pos(2, 1, 0), WEAK);
		terrain.put(pos(2, 3, 0), UNBREAKABLE);
		terrain.stand(pos(3, 1, 0));
		terrain.stand(pos(4, 1, 0));
		BlockPos start = pos(0, 1, 0);
		BlockPos objective = pos(4, 1, 0);

		TerrainPlan plan = requirePlan(terrain, start, objective, fullAccess(4, 4, 8, 320, 24));

		assertEquals(1, plan.placements());
		assertEquals(2, plan.breaks());
		assertEquals(List.of(pos(1, 0, 0)), actionBlocks(plan, ActionType.PLACE_BRIDGE));
		assertEquals(List.of(pos(2, 2, 0), pos(2, 1, 0)), actionBlocks(plan, ActionType.BREAK));
		assertGoalRange(plan.endpoint(), objective);
	}

	@Test
	void clearsABlockedBridgeDestinationBeforePlacingItsSupport() {
		GridTerrain terrain = new GridTerrain();
		BlockPos start = pos(0, 1, 0);
		BlockPos blockedStand = pos(1, 1, 0);
		BlockPos objective = pos(3, 1, 0);
		terrain.stand(start);
		terrain.gapStand(blockedStand);
		terrain.wall(blockedStand, WEAK);
		terrain.put(pos(1, 3, 0), UNBREAKABLE);
		terrain.stand(pos(2, 1, 0));
		terrain.stand(objective);

		TerrainPlan plan = requirePlan(terrain, start, objective, fullAccess(4, 4, 6, 320, 20));
		int lastBreak = -1;
		int placement = -1;
		int movement = -1;
		for (int index = 0; index < plan.actions().size(); index++) {
			TerrainAction action = plan.actions().get(index);
			if (action.blockPos().getX() != 1) {
				continue;
			}
			if (action.type() == ActionType.BREAK) {
				lastBreak = index;
			} else if (action.type() == ActionType.PLACE_BRIDGE) {
				placement = index;
			} else if (action.type() == ActionType.MOVE) {
				movement = index;
			}
		}

		assertTrue(lastBreak >= 0 && placement > lastBreak && movement > placement);
		assertGoalRange(plan.endpoint(), objective);
	}

	@Test
	void protectedUnbreakableBarrierProducesNoPlan() {
		GridTerrain terrain = new GridTerrain();
		terrain.flatArea(0, 3, 0, 0, 1);
		terrain.wall(pos(1, 1, 0), UNBREAKABLE);

		Optional<TerrainPlan> plan = CrossedTerrainPlanner.findPlan(
				terrain,
				pos(0, 1, 0),
				pos(3, 1, 0),
				fullAccess(8, 8, 8, 320, 24));

		assertTrue(plan.isEmpty());
	}

	@Test
	void weakFacadeBackedByProtectionDoesNotReturnDestructiveFallback() {
		GridTerrain terrain = new GridTerrain();
		BlockPos start = pos(0, 1, 0);
		BlockPos objective = pos(4, 1, 0);
		terrain.flatArea(0, 4, 0, 0, 1);
		terrain.wall(pos(1, 1, 0), WEAK);
		terrain.wall(pos(2, 1, 0), UNBREAKABLE);

		Optional<TerrainPlan> plan = CrossedTerrainPlanner.findPlan(
				terrain,
				start,
				objective,
				breachOnly(4, 8, 320, 24));

		assertTrue(plan.isEmpty(), "a blocked route must not justify cosmetic facade damage");
	}

	@Test
	void adjacentLavaRejectsALocalBreachBeforeDamagingTheDam() {
		GridTerrain terrain = new GridTerrain();
		BlockPos start = pos(0, 1, 0);
		BlockPos objective = pos(3, 1, 0);
		terrain.flatArea(0, 3, 0, 0, 1);
		terrain.wall(pos(1, 1, 0), WEAK);
		terrain.rejectFluidExposingMutation(pos(1, 1, 0));
		terrain.rejectFluidExposingMutation(pos(1, 2, 0));

		Optional<TerrainPlan> plan = CrossedTerrainPlanner.findPlan(
				terrain,
				start,
				objective,
				breachOnly(4, 8, 320, 24));

		assertTrue(plan.isEmpty(), "a lava-backed wall must not authorize the first break");
	}

	@Test
	void adjacentWaterRejectsOpeningAClosedDam() {
		GridTerrain terrain = new GridTerrain();
		BlockPos start = pos(0, 1, 0);
		BlockPos objective = pos(3, 1, 0);
		terrain.flatArea(0, 3, 0, 0, 1);
		terrain.put(pos(1, 1, 0), CLOSED_ENTRY);
		terrain.put(start.up(2), UNBREAKABLE);
		terrain.rejectFluidExposingMutation(pos(1, 1, 0));

		Optional<TerrainPlan> plan = CrossedTerrainPlanner.findPlan(
				terrain,
				start,
				objective,
				openOnly(8, 320, 24));

		assertTrue(plan.isEmpty(), "opening a water-backed entrance must not flood the planned stand");
	}

	@Test
	void fluidUnsafeDoorCompanionRejectsTheOtherwiseSafeSelectedHalf() {
		GridTerrain terrain = new GridTerrain();
		BlockPos start = pos(0, 1, 0);
		BlockPos lower = pos(1, 1, 0);
		BlockPos upper = lower.up();
		BlockPos objective = pos(3, 1, 0);
		terrain.flatArea(0, 3, 0, 0, 1);
		terrain.put(start.up(2), UNBREAKABLE);
		terrain.put(lower, CLOSED_ENTRY);
		terrain.put(upper, CLOSED_ENTRY);
		terrain.linkOpenCompanions(lower, upper);
		terrain.rejectFluidExposingMutation(lower);
		assertFalse(terrain.verificationOpenable(upper));
		assertEquals(BreakTier.NONE, terrain.verificationBreakTier(upper, BreakTier.MEDIUM));

		Optional<TerrainPlan> plan = CrossedTerrainPlanner.findPlan(
				terrain,
				start,
				objective,
				openOnly(8, 320, 24));

		assertTrue(plan.isEmpty(), "the safe-looking upper half must inherit its lower half's fluid risk");
	}

	@Test
	void dryTwoBlockDoorStillOpensAsOnePlannerAction() {
		GridTerrain terrain = new GridTerrain();
		BlockPos start = pos(0, 1, 0);
		BlockPos lower = pos(1, 1, 0);
		BlockPos upper = lower.up();
		BlockPos objective = pos(3, 1, 0);
		terrain.flatArea(0, 3, 0, 0, 1);
		terrain.put(start.up(2), UNBREAKABLE);
		terrain.put(lower, CLOSED_ENTRY);
		terrain.put(upper, CLOSED_ENTRY);
		terrain.linkOpenCompanions(lower, upper);
		assertTrue(terrain.verificationOpenable(upper));
		assertEquals(BreakTier.WEAK, terrain.verificationBreakTier(upper, BreakTier.MEDIUM));

		TerrainPlan plan = requirePlan(terrain, start, objective, openOnly(8, 320, 24));

		assertEquals(List.of(upper), actionBlocks(plan, ActionType.OPEN));
		assertGoalRange(plan.endpoint(), objective);
	}

	@Test
	void opensOnlyAClosedTrapdoorUnderfootAndDropsToTheSafeLanding() {
		GridTerrain terrain = trapdoorDropTerrain();
		BlockPos source = pos(0, 4, 0);
		BlockPos hatch = source.down();
		BlockPos landing = pos(0, 1, 0);
		BlockPos objective = pos(1, 1, 0);

		TerrainPlan plan = requirePlan(terrain, source, objective, openOnly(4, 128, 12));

		assertEquals(List.of(ActionType.OPEN_AND_DROP), plan.actions().stream().map(TerrainAction::type).toList());
		TerrainAction action = plan.actions().get(0);
		assertEquals(hatch, action.blockPos());
		assertEquals(source, action.sourcePos());
		assertEquals(landing, action.standPos());
		assertTrue(plan.actions().stream().noneMatch(candidate -> candidate.type() == ActionType.BREAK));
		assertReplayInvariants(terrain, plan, openOnly(4, 128, 12));
	}

	@Test
	void activeTargetAtTheOnlyHatchLandingDoesNotBlockTheAtomicEntry() {
		GridTerrain terrain = trapdoorDropTerrain();
		BlockPos landing = pos(0, 1, 0);
		terrain.occupiedFeet.add(landing.asLong());
		terrain.permittedDropEntityCells.add(landing.asLong());

		TerrainPlan plan = requirePlan(
				terrain,
				pos(0, 4, 0),
				pos(1, 1, 0),
				openOnly(4, 128, 12));

		assertEquals(List.of(ActionType.OPEN_AND_DROP),
				plan.actions().stream().map(TerrainAction::type).toList());
	}

	@Test
	void composesBridgeThenSameColumnTrapdoorDropWithoutBreakingSupport() {
		GridTerrain terrain = new GridTerrain();
		BlockPos start = pos(0, 4, 0);
		BlockPos upperHatchStand = pos(2, 4, 0);
		BlockPos hatch = upperHatchStand.down();
		BlockPos landing = pos(2, 1, 0);
		BlockPos objective = pos(3, 1, 0);
		terrain.stand(start);
		terrain.gapStand(pos(1, 4, 0));
		terrain.put(upperHatchStand, AIR);
		terrain.put(upperHatchStand.up(), AIR);
		terrain.put(pos(2, 2, 0), AIR);
		terrain.put(landing, AIR);
		terrain.put(landing.down(), FLOOR);
		terrain.closedTrapdoor(hatch);
		terrain.stand(objective);

		TerrainPlan plan = requirePlan(terrain, start, objective, fullAccess(8, 8, 8, 512, 32));

		assertTrue(plan.actions().stream().anyMatch(action -> action.type() == ActionType.PLACE_BRIDGE));
		assertTrue(plan.actions().stream().anyMatch(action -> action.type() == ActionType.OPEN_AND_DROP));
		assertEquals(List.of(hatch), actionBlocks(plan, ActionType.OPEN_AND_DROP));
		assertTrue(plan.actions().stream().noneMatch(action -> action.type() == ActionType.BREAK));
		assertEquals(landing, plan.endpoint());
		assertReplayInvariants(terrain, plan, fullAccess(8, 8, 8, 512, 32));
	}

	@Test
	void verifiesAClosedTrapdoorDropBeyondTheCurrentBridgeStage() {
		GridTerrain terrain = stagedTrapdoorBridgeTerrain(false);
		BlockPos start = pos(0, 4, 0);
		BlockPos objective = pos(8, 1, 0);
		Capabilities stagedBuilder = new Capabilities(
				true, false, false, false, BreakTier.NONE, true,
				4, 0, 3, 4, 8, 2048, 16, 2.25D, 1);

		TerrainPlan stage = requirePlan(terrain, start, objective, stagedBuilder);

		assertEquals(pos(4, 4, 0), stage.endpoint());
		assertEquals(4, stage.placements());
		assertTrue(terrain.openDropChecks > 0,
				"the rolling proof must validate the future hatch's complete fall sweep");
		assertTrue(stage.actions().stream().noneMatch(action -> action.type() == ActionType.OPEN_AND_DROP));
		assertFalse(stage.reachesGoal());
	}

	@Test
	void protectedFutureTrapdoorRejectsTheCurrentBridgeStage() {
		GridTerrain terrain = stagedTrapdoorBridgeTerrain(false);
		BlockPos hatch = pos(6, 3, 0);
		terrain.rejectFluidExposingMutation(hatch);
		Capabilities stagedBuilder = new Capabilities(
				true, false, false, false, BreakTier.NONE, true,
				4, 0, 3, 4, 8, 2048, 16, 2.25D, 1);

		assertTrue(CrossedTerrainPlanner.findPlan(
				terrain,
				pos(0, 4, 0),
				pos(8, 1, 0),
				stagedBuilder).isEmpty());
	}

	@Test
	void closedFutureTrapdoorCannotProveABridgeWithoutOpeningCapability() {
		GridTerrain terrain = stagedTrapdoorBridgeTerrain(false);

		assertTrue(CrossedTerrainPlanner.findPlan(
				terrain,
				pos(0, 4, 0),
				pos(8, 1, 0),
				bridgeOnly(4, 4, 2048, 16)).isEmpty());
	}

	@Test
	void alreadyOpenFutureTrapdoorCanProveABridgeWithoutOpeningCapability() {
		GridTerrain terrain = stagedTrapdoorBridgeTerrain(true);
		TerrainPlan stage = requirePlan(
				terrain,
				pos(0, 4, 0),
				pos(8, 1, 0),
				bridgeOnly(4, 4, 2048, 16));

		assertEquals(pos(4, 4, 0), stage.endpoint());
		assertEquals(4, stage.placements());
		assertTrue(terrain.openDropChecks > 0);
		assertFalse(stage.reachesGoal());
	}

	@Test
	void ordinaryOpenableFloorNeverBecomesATrapdoorDrop() {
		GridTerrain terrain = trapdoorDropTerrain();
		BlockPos source = pos(0, 4, 0);
		terrain.dropTrapdoors.clear();

		assertTrue(CrossedTerrainPlanner.findPlan(
				terrain,
				source,
				pos(1, 1, 0),
				openOnly(4, 128, 12)).isEmpty());
	}

	@Test
	void newlyPlannedFollowerUsesTheSerializedDropThroughAnAlreadyOpenHatch() {
		GridTerrain terrain = new GridTerrain();
		BlockPos source = pos(0, 4, 0);
		BlockPos entry = pos(1, 4, 0);
		BlockPos hatch = entry.down();
		BlockPos landing = pos(1, 1, 0);
		BlockPos objective = pos(2, 1, 0);
		terrain.stand(source);
		terrain.put(entry, AIR);
		terrain.put(entry.up(), AIR);
		terrain.put(pos(1, 2, 0), AIR);
		terrain.put(landing, AIR);
		terrain.put(landing.down(), FLOOR);
		terrain.put(hatch, Cell.virtualOpened());
		terrain.dropTrapdoors.add(hatch.asLong());
		terrain.stand(objective);

		TerrainPlan plan = requirePlan(terrain, source, objective, openOnly(4, 128, 12));

		assertEquals(List.of(ActionType.OPEN_AND_DROP), plan.actions().stream().map(TerrainAction::type).toList());
		TerrainAction action = plan.actions().get(0);
		assertEquals(source, action.sourcePos());
		assertEquals(hatch, action.blockPos());
		assertEquals(landing, action.standPos());
		assertReplayInvariants(terrain, plan, openOnly(4, 128, 12));
	}

	@Test
	void alreadyOpenHatchRemainsUsableWithoutDoorOpeningCapability() {
		GridTerrain terrain = new GridTerrain();
		BlockPos source = pos(0, 4, 0);
		BlockPos entry = pos(1, 4, 0);
		BlockPos hatch = entry.down();
		BlockPos landing = pos(1, 1, 0);
		BlockPos objective = pos(2, 1, 0);
		terrain.stand(source);
		terrain.put(entry, AIR);
		terrain.put(entry.up(), AIR);
		terrain.put(pos(1, 2, 0), AIR);
		terrain.put(landing, AIR);
		terrain.put(landing.down(), FLOOR);
		terrain.put(hatch, Cell.virtualOpened());
		terrain.dropTrapdoors.add(hatch.asLong());
		terrain.stand(objective);

		TerrainPlan plan = requirePlan(terrain, source, objective, movementOnly(4, 128, 12));

		assertEquals(List.of(ActionType.OPEN_AND_DROP), plan.actions().stream().map(TerrainAction::type).toList());
		assertEquals(landing, plan.endpoint());
	}

	@Test
	void blockedHorizontalApproachRejectsAnAdjacentOpenHatch() {
		GridTerrain terrain = new GridTerrain();
		BlockPos source = pos(0, 4, 0);
		BlockPos entry = pos(1, 4, 0);
		BlockPos hatch = entry.down();
		BlockPos landing = pos(1, 1, 0);
		terrain.stand(source);
		terrain.put(entry, AIR);
		terrain.put(entry.up(), AIR);
		terrain.put(pos(1, 2, 0), AIR);
		terrain.put(landing, AIR);
		terrain.put(landing.down(), FLOOR);
		terrain.put(hatch, Cell.virtualOpened());
		terrain.dropTrapdoors.add(hatch.asLong());
		terrain.stand(pos(2, 1, 0));
		terrain.rejectOpenDropApproach = true;

		assertTrue(CrossedTerrainPlanner.findPlan(
				terrain,
				source,
				pos(2, 1, 0),
				movementOnly(4, 128, 12)).isEmpty());
		assertTrue(terrain.openDropApproachChecks > 0);
	}

	@Test
	void closedHatchStillRequiresDoorOpeningCapability() {
		GridTerrain terrain = trapdoorDropTerrain();

		Optional<TerrainPlan> plan = CrossedTerrainPlanner.findPlan(
				terrain,
				pos(0, 4, 0),
				pos(1, 1, 0),
				movementOnly(4, 128, 12));

		assertTrue(plan.isEmpty() || plan.orElseThrow().actions().stream()
				.noneMatch(action -> action.type() == ActionType.OPEN_AND_DROP));
	}

	@Test
	void forbiddenOrOccupiedTrapdoorDropDoesNotBreakTheActorsFloorInstead() {
		GridTerrain terrain = trapdoorDropTerrain();
		BlockPos source = pos(0, 4, 0);
		BlockPos hatch = source.down();
		BlockPos landing = pos(0, 1, 0);
		TerrainActionKey forbidden = new TerrainActionKey(
				ActionType.OPEN_AND_DROP,
				hatch,
				source,
				landing);

		assertTrue(CrossedTerrainPlanner.findPlan(
				terrain,
				source,
				pos(1, 1, 0),
				openOnly(4, 128, 12),
				Set.of(forbidden)).isEmpty());

		terrain.occupiedBlocks.add(hatch.asLong());
		assertTrue(CrossedTerrainPlanner.findPlan(
				terrain,
				source,
				pos(1, 1, 0),
				fullAccess(8, 8, 4, 128, 12)).isEmpty());
	}

	@Test
	void stagesADeepTunnelOnlyAfterProvingTheLoadedBreakableContinuation() {
		GridTerrain terrain = new GridTerrain();
		BlockPos start = pos(0, 1, 0);
		BlockPos objective = pos(8, 1, 0);
		terrain.flatArea(0, 8, 0, 0, 1);
		for (int x = 1; x <= 5; x++) {
			terrain.wall(pos(x, 1, 0), WEAK);
			terrain.put(pos(x, 3, 0), UNBREAKABLE);
		}

		TerrainPlan stage = requirePlan(
				terrain,
				start,
				objective,
				breachOnly(16, 3, 512, 48));

		assertEquals(pos(3, 1, 0), stage.endpoint());
		assertEquals(6, stage.breaks());
		assertTrue(stage.actions().stream().noneMatch(action ->
				action.type() == ActionType.PLACE_BRIDGE
						|| action.type() == ActionType.PLACE_STEP
						|| action.type() == ActionType.PILLAR_UP));
		assertFalse(stage.reachesGoal(), "deep excavation should execute in locally bounded stages");
	}

	@Test
	void oneBlockExcavationStageSurvivesATightExpansionBudgetWhenTheRestIsProven() {
		GridTerrain terrain = new GridTerrain();
		BlockPos start = pos(0, 1, 0);
		BlockPos objective = pos(8, 1, 0);
		terrain.flatArea(0, 8, 0, 0, 1);
		for (int x = 1; x <= 5; x++) {
			terrain.wall(pos(x, 1, 0), WEAK);
			terrain.put(pos(x, 3, 0), UNBREAKABLE);
		}

		TerrainPlan stage = requirePlan(
				terrain,
				start,
				objective,
				breachOnly(16, 3, 2, 48));

		assertEquals(pos(1, 1, 0), stage.endpoint());
		assertEquals(2, stage.breaks());
		assertFalse(stage.reachesGoal());
	}

	@Test
	void protectedBlockBeyondTheLocalTunnelStageRejectsAllFacadeDamage() {
		GridTerrain terrain = new GridTerrain();
		BlockPos start = pos(0, 1, 0);
		BlockPos objective = pos(8, 1, 0);
		terrain.flatArea(0, 8, 0, 0, 1);
		for (int x = 1; x <= 5; x++) {
			terrain.wall(pos(x, 1, 0), WEAK);
			terrain.put(pos(x, 3, 0), UNBREAKABLE);
		}
		terrain.wall(pos(4, 1, 0), UNBREAKABLE);

		Optional<TerrainPlan> plan = CrossedTerrainPlanner.findPlan(
				terrain,
				start,
				objective,
				breachOnly(16, 3, 512, 48));

		assertTrue(plan.isEmpty(), "future protection must reject the locally tempting tunnel stage");
	}

	@Test
	void unloadedFluidNeighborBeyondTheLocalStageRejectsAllFacadeDamage() {
		GridTerrain terrain = new GridTerrain();
		BlockPos start = pos(0, 1, 0);
		BlockPos objective = pos(8, 1, 0);
		terrain.flatArea(0, 8, 0, 0, 1);
		for (int x = 1; x <= 5; x++) {
			terrain.wall(pos(x, 1, 0), WEAK);
			terrain.put(pos(x, 3, 0), UNBREAKABLE);
		}
		terrain.rejectFluidExposingMutation(pos(4, 1, 0));
		terrain.rejectFluidExposingMutation(pos(4, 2, 0));

		Optional<TerrainPlan> plan = CrossedTerrainPlanner.findPlan(
				terrain,
				start,
				objective,
				breachOnly(16, 3, 512, 48));

		assertTrue(plan.isEmpty(), "an unknown chunk-edge neighbor must invalidate the rolling proof");
	}

	@Test
	void protectedDeadEndRejectsTheBridgeToNaturalFloorBeforeAnyMutation() {
		GridTerrain terrain = new GridTerrain();
		BlockPos start = pos(0, 1, 0);
		BlockPos objective = pos(6, 1, 0);
		terrain.stand(start);
		terrain.gapStand(pos(1, 1, 0));
		terrain.stand(pos(2, 1, 0));
		terrain.stand(pos(3, 1, 0));
		terrain.wall(pos(3, 1, 0), WEAK);
		terrain.stand(pos(4, 1, 0));
		terrain.wall(pos(4, 1, 0), UNBREAKABLE);
		terrain.stand(pos(5, 1, 0));
		terrain.stand(objective);

		Optional<TerrainPlan> fallback = CrossedTerrainPlanner.findPlan(
				terrain,
				start,
				objective,
				fullAccess(4, 4, 8, 512, 24));

		assertTrue(fallback.isEmpty(), "natural floor before a protected dead end cannot justify construction");
	}

	@Test
	void unsafeDownstreamBreachCannotAuthorizeABridgeToNaturalFloor() {
		GridTerrain terrain = new GridTerrain();
		BlockPos start = pos(0, 1, 0);
		BlockPos objective = pos(6, 1, 0);
		terrain.flatArea(0, 6, 0, 0, 1);
		terrain.gapStand(pos(1, 1, 0));
		terrain.wall(pos(3, 1, 0), WEAK);
		terrain.rejectFluidExposingMutation(pos(3, 2, 0));

		assertTrue(CrossedTerrainPlanner.findPlan(
				terrain, start, objective, fullAccess(4, 4, 8, 512, 24)).isEmpty(),
				"an unsafe body aperture must reject the upstream construction as well as the break");
	}

	@Test
	void stagedBridgeOutranksAnAvailableSolidBreachRoute() {
		GridTerrain terrain = new GridTerrain();
		BlockPos start = pos(0,1,0), objective = pos(10,1,0);
		terrain.flatArea(0,10,0,1,1); terrain.gapStand(pos(1,1,0));
		terrain.wall(pos(1,1,1), WEAK);
		TerrainPlan construction = requirePlan(terrain, start, objective, bridgeOnly(1,3,512,3));
		TerrainPlan mining = requirePlan(terrain, start, objective, breachOnly(4,12,512,24));
		assertFalse(construction.reachesGoal());
		assertEquals(1, construction.placements());
		assertEquals(0, construction.breaks());
		assertTrue(mining.breaks() > 0, "fixture must offer a solid breach alternative");
		assertFalse(CrossedTraversalGoal.shouldRetryWithBreaking(construction, false),
				"bounded staged construction must not be replaced by the available mining route");
	}

	@Test
	void unsupportedOpeningCannotProveAnUpstreamBridge() {
		GridTerrain terrain = new GridTerrain();
		BlockPos start = pos(0, 1, 0);
		BlockPos objective = pos(10, 1, 0);
		terrain.flatArea(0, 10, 0, 0, 1);
		terrain.gapStand(pos(1, 1, 0));
		terrain.wall(pos(5, 1, 0), CLOSED_ENTRY);
		Capabilities noOpening = bridgeOnly(1, 3, 512, 3);
		assertTrue(CrossedTerrainPlanner.findPlan(terrain, start, objective, noOpening).isEmpty(),
				"unsupported opening cannot authorize upstream placement");
		Capabilities legacyOpening = new Capabilities(true, false, false, false, BreakTier.NONE, true,
				1, 0, 3, 3, 4, 512, 3, 2.25D, 1);
		assertEquals(1, requirePlan(terrain, start, objective, legacyOpening).placements(),
				"legacy opening capability retains its legitimate constructed continuation");
	}

	@Test
	void futureBreakCannotProveAnUpstreamBridge() {
		GridTerrain terrain = new GridTerrain();
		BlockPos start = pos(0, 1, 0);
		BlockPos objective = pos(10, 1, 0);
		terrain.flatArea(0, 10, 0, 0, 1);
		terrain.gapStand(pos(1, 1, 0));
		terrain.wall(pos(5, 1, 0), WEAK);

		Capabilities constructionAndBreach = fullAccess(1, 4, 4, 512, 3);
		Optional<TerrainPlan> plan = CrossedTerrainPlanner.findPlan(
				terrain, start, objective, constructionAndBreach);

		assertTrue(plan.isEmpty(),
				"a future BREAK cannot certify an earlier bridge when the local stage cannot reach the breach itself");
	}

	@Test
	void breakingAlternativeIsUsableOnlyWhenBreakIsTheFirstMutation() {
		GridTerrain terrain = new GridTerrain();
		BlockPos start = pos(0, 1, 0);
		BlockPos objective = pos(4, 1, 0);
		terrain.stand(start);
		terrain.gapStand(pos(1, 1, 0));
		terrain.stand(pos(2, 1, 0));
		terrain.wall(pos(2, 1, 0), WEAK);
		terrain.put(pos(2, 3, 0), UNBREAKABLE);
		terrain.stand(pos(3, 1, 0));
		terrain.stand(objective);

		TerrainPlan mixed = CrossedTerrainPlanner.findPlan(
				terrain, start, objective, fullAccess(4, 4, 8, 320, 24)).orElseThrow();

		assertTrue(mixed.actions().stream().anyMatch(action -> action.type() == ActionType.BREAK),
				"fixture must contain a downstream breach");
		assertFalse(CrossedTraversalGoal.shouldUseBreakingAlternative(mixed),
				"a breaking-enabled retry cannot replace construction when its first mutation is not BREAK");
	}

	@Test
	void mixedBridgeThenBreakIsUsableWhenConstructionOnlyHasNoRoute() {
		GridTerrain terrain = new GridTerrain();
		BlockPos start = pos(2, 1, 0);
		BlockPos objective = pos(13, 1, 0);
		terrain.flatArea(0, 13, 0, 0, 1);
		for (int x = 4; x <= 7; x++) {
			terrain.gapStand(pos(x, 1, 0));
		}
		terrain.wall(pos(10, 1, 0), WEAK);
		terrain.put(pos(10, 3, 0), UNBREAKABLE);

		TerrainPlan constructionOnly = CrossedTerrainPlanner.findExactMutationPlan(
				terrain, start, objective, bridgeOnly(4, 12, 1024, 32), Set.of()).orElse(null);
		TerrainPlan mixed = CrossedTerrainPlanner.findExactMutationPlan(
				terrain, start, objective, fullAccess(4, 4, 12, 1024, 32), Set.of()).orElseThrow();

		assertTrue(constructionOnly == null,
				"construction-only planning must fail when the downstream wall cannot be crossed");
		TerrainAction firstMutation = mixed.actions().stream().filter(TerrainAction::modifiesWorld).findFirst().orElseThrow();
		assertEquals(ActionType.PLACE_BRIDGE, firstMutation.type(),
				"the only complete mixed route must begin by bridging the gap");
		assertTrue(mixed.actions().stream().anyMatch(action -> action.type() == ActionType.BREAK),
				"the mixed route must still require the downstream exact breach");
		assertTrue(CrossedTraversalGoal.shouldUseBreakingAlternative(null, mixed),
				"when construction-only planning has no route, traversal must accept the mixed route's first exact construction task");
	}

	@Test
	void incompleteNaturalMoveFallbackDoesNotShortCircuitConstructionPass() {
		GridTerrain terrain = new GridTerrain();
		BlockPos start = pos(0, 1, 0);
		BlockPos objective = pos(10, 1, 0);
		terrain.flatArea(0, 10, -5, 5, 1);
		for (int z = -4; z <= 4; z++) {
			terrain.gapStand(pos(1, 1, z));
		}

		Capabilities builder = bridgeOnly(1, 10, 1024, 14);
		TerrainPlan natural = requirePlan(terrain, start, objective, builder);
		assertFalse(natural.reachesGoal(), "fixture must produce an incomplete natural fallback");
		assertTrue(natural.actions().stream().allMatch(action -> action.type() == ActionType.MOVE),
				"the natural fallback must contain only MOVE actions");

		TerrainPlan construction = CrossedTerrainPlanner.findExactMutationPlan(
				terrain, start, objective, builder, Set.of()).orElseThrow();
		assertActionSources(construction);
		assertTrue(construction.reachesGoal(), "the bridge route must reach the objective within the same action budget");
		TerrainAction firstMutation = construction.actions().stream()
				.filter(TerrainAction::modifiesWorld)
				.findFirst()
				.orElseThrow();

		assertEquals(ActionType.PLACE_BRIDGE, firstMutation.type());
	}

	@Test
	void exactMutationPlanningNeverReturnsAPureNaturalRoute() {
		GridTerrain terrain = new GridTerrain();
		BlockPos start = pos(0, 1, 0);
		BlockPos objective = pos(4, 1, 0);
		terrain.flatArea(0, 4, 0, 0, 1);

		assertTrue(CrossedTerrainPlanner.findExactMutationPlan(
				terrain, start, objective, bridgeOnly(4, 8, 256, 16), Set.of()).isEmpty(),
				"after V2 has escalated past vanilla navigation, exact terrain planning must not become a second MOVE pathfinder");
	}

	@Test
	void bridgeToNaturalFloorRetainsFallbackWhenDownstreamRouteIsUsable() {
		GridTerrain terrain = new GridTerrain();
		BlockPos start = pos(0, 1, 0);
		BlockPos objective = pos(10, 1, 0);
		terrain.flatArea(0, 10, 0, 0, 1);
		terrain.gapStand(pos(1, 1, 0));

		TerrainPlan stage = CrossedTerrainPlanner.findPlan(
				terrain, start, objective, bridgeOnly(1, 3, 512, 3)).orElseThrow();
		assertActionSources(stage);
		assertFalse(stage.reachesGoal(), "the local stage must rely on downstream verification");
		assertFalse(CrossedTraversalGoal.shouldRetryWithBreaking(stage, false), "verified construction outranks a mining retry");
		assertTrue(CrossedTraversalGoal.shouldRetryWithBreaking(stage, true), "real vertical invalidation still permits retry");
		assertEquals(1, stage.placements());
		assertEquals(0, stage.breaks());
		assertTrue(terrain.cell(stage.endpoint().down()).solid(), "the stage reconnects to natural floor");
		assertEquals(pos(2, 1, 0), stage.endpoint());
		assertFalse(start.equals(stage.endpoint()));
		assertTrue(stage.endpoint().getSquaredDistance(objective) < start.getSquaredDistance(objective));
		assertEquals(pos(1, 0, 0), stage.actions().stream()
				.filter(a -> a.type() == ActionType.PLACE_BRIDGE).findFirst().orElseThrow().blockPos());
	}

	@Test
	void tightRadiusAndExpansionBoundsStopTheSearchDeterministically() {
		GridTerrain terrain = new GridTerrain();
		terrain.flatArea(0, 3, -2, 2, 1);
		for (int z = -1; z <= 1; z++) {
			terrain.wall(pos(1, 1, z), UNBREAKABLE);
		}
		BlockPos start = pos(0, 1, 0);
		BlockPos objective = pos(3, 1, 0);

		assertTrue(CrossedTerrainPlanner.findPlan(terrain, start, objective, movementOnly(1, 320, 24)).isEmpty());
		assertTrue(CrossedTerrainPlanner.findPlan(terrain, start, objective, movementOnly(12, 1, 24)).isEmpty());
	}

	@Test
	void seededMixedTerrainPlansReplayWithinEveryDeclaredBound() {
		Random random = new Random(0x5EEDC0DEL);
		Capabilities capabilities = new Capabilities(
				true, true, false, true, BreakTier.WEAK, true,
				6, 4, 2, 8, 4, 512, 18, 2.25D, 1);
		int plansFound = 0;

		for (int scenario = 0; scenario < 40; scenario++) {
			GridTerrain terrain = new GridTerrain();
			terrain.flatArea(0, 7, -2, 2, 1);

			for (int x = 1; x < 7; x++) {
				for (int z = -2; z <= 2; z++) {
					int roll = random.nextInt(100);
					BlockPos feet = pos(x, 1, z);

					if (roll < 18) {
						terrain.put(feet.down(), AIR);
					} else if (roll < 34) {
						terrain.wall(feet, WEAK);
					} else if (roll < 40) {
						terrain.wall(feet, CLOSED_ENTRY);
					} else if (roll < 46) {
						terrain.wall(feet, UNBREAKABLE);
					}
				}
			}

			BlockPos start = pos(0, 1, 0);
			BlockPos objective = pos(7, 1, 0);
			terrain.stand(start);
			terrain.stand(objective);
			Optional<TerrainPlan> candidate = CrossedTerrainPlanner.findPlan(
					terrain,
					start,
					objective,
					capabilities);

			if (candidate.isPresent()) {
				plansFound++;
				assertReplayInvariants(terrain, candidate.orElseThrow(), capabilities);
			}
		}

		assertTrue(plansFound >= 20, "seeded suite unexpectedly produced only " + plansFound + " plans");
	}

	private static TerrainPlan requirePlan(GridTerrain terrain, BlockPos start, BlockPos objective, Capabilities capabilities) {
		TerrainPlan plan = CrossedTerrainPlanner.findPlan(terrain, start, objective, capabilities)
				.orElseThrow(() -> new AssertionError("expected a plan from " + start + " to " + objective));
		assertActionSources(plan);
		return plan;
	}

	@Test
	void breaksOnlyTheSillUnderAVisibleOneBlockSlit() {
		GridTerrain terrain = slitShelterTerrain(MEDIUM);
		BlockPos start = pos(0, 1, 0);
		BlockPos objective = pos(4, 1, 0);

		TerrainPlan plan = requirePlan(terrain, start, objective, mediumBreach(4, 8, 6000, 24));

		assertEquals(List.of(pos(2, 1, 0)), actionBlocks(plan, ActionType.BREAK),
				"the sill under the aperture is the only block a mob-sized body is stopped by");
		assertEquals(1, plan.breaks());
		assertReplayInvariants(terrain, plan, mediumBreach(4, 8, 6000, 24));
		assertGoalRange(plan.endpoint(), objective);
	}

	@Test
	void aVisibleOneBlockSlitIsNotTraversableWithoutRemovingItsSill() {
		GridTerrain terrain = slitShelterTerrain(UNBREAKABLE);

		assertTrue(CrossedTerrainPlanner.findPlan(
				terrain,
				pos(0, 1, 0),
				pos(4, 1, 0),
				mediumBreach(4, 8, 6000, 24)).isEmpty(),
				"a one-block aperture the body cannot fit through is not a route");
	}

	@Test
	void aBreakerCappedBelowTheSillTierCannotEnterTheSlit() {
		GridTerrain terrain = slitShelterTerrain(MEDIUM);

		assertTrue(CrossedTerrainPlanner.findPlan(
				terrain,
				pos(0, 1, 0),
				pos(4, 1, 0),
				breachOnly(4, 8, 6000, 24)).isEmpty(),
				"a weak-only breaker must not plan through a medium sill");
	}

	@Test
	void anAlreadyWalkableApertureIsCrossedWithoutBreakingAnything() {
		GridTerrain terrain = slitShelterTerrain(MEDIUM);
		terrain.put(pos(2, 1, 0), AIR);
		BlockPos objective = pos(4, 1, 0);

		TerrainPlan plan = requirePlan(terrain, pos(0, 1, 0), objective, mediumBreach(4, 8, 6000, 24));

		assertEquals(0, plan.breaks(), "an open two-block passage must not be widened");
		assertTrue(plan.actions().stream().noneMatch(TerrainAction::modifiesWorld));
		assertGoalRange(plan.endpoint(), objective);
	}

	/**
	 * A sealed shelter whose only aperture is one block high at head height, with a
	 * sill directly beneath it. The target is visible straight through the slit
	 * while no mob-sized body fits until the sill is removed.
	 */
	private static GridTerrain slitShelterTerrain(Cell sill) {
		GridTerrain terrain = new GridTerrain();
		terrain.flatArea(0, 1, 0, 0, 1);
		terrain.put(pos(2, 0, 0), FLOOR);
		terrain.put(pos(2, 1, 0), sill);
		terrain.put(pos(2, 2, 0), AIR);
		terrain.put(pos(2, 3, 0), UNBREAKABLE);
		terrain.flatArea(3, 4, 0, 0, 1);
		return terrain;
	}

	private static Capabilities movementOnly(int radius, int expandedNodes, int actions) {
		return new Capabilities(false, false, false, false, BreakTier.NONE, false, 0, 0, 3, radius, 8, expandedNodes, actions, 2.25D, 1);
	}

	private static Capabilities bridgeOnly(int placements, int radius, int expandedNodes, int actions) {
		return new Capabilities(true, false, false, false, BreakTier.NONE, false, placements, 0, 3, radius, 8, expandedNodes, actions, 2.25D, 1);
	}

	private static Capabilities pillarOnly(int placements, int verticalRange, int expandedNodes, int actions) {
		return new Capabilities(false, true, true, false, BreakTier.NONE, false, placements, 0, 3, 4, verticalRange, expandedNodes, actions, 2.25D, 1);
	}

	private static Capabilities stepOnly(int placements, int radius, int expandedNodes, int actions) {
		return new Capabilities(false, true, false, false, BreakTier.NONE, false, placements, 0, 3, radius, 8, expandedNodes, actions, 2.25D, 1);
	}

	private static Capabilities openOnly(int radius, int expandedNodes, int actions) {
		return new Capabilities(false, false, false, false, BreakTier.NONE, true, 0, 0, 3, radius, 8, expandedNodes, actions, 2.25D, 1);
	}

	private static Capabilities breachOnly(int breaks, int radius, int expandedNodes, int actions) {
		return new Capabilities(false, false, false, true, BreakTier.WEAK, false, 0, breaks, 3, radius, 8, expandedNodes, actions, 2.25D, 1);
	}

	private static Capabilities mediumBreach(int breaks, int radius, int expandedNodes, int actions) {
		return new Capabilities(false, false, false, true, BreakTier.MEDIUM, false, 0, breaks, 3, radius, 8, expandedNodes, actions, 2.25D, 1);
	}

	private static Capabilities fullAccess(int placements, int breaks, int radius, int expandedNodes, int actions) {
		return new Capabilities(true, true, true, true, BreakTier.MEDIUM, true, placements, breaks, 3, radius, 8, expandedNodes, actions, 2.25D, 1);
	}

	private static GridTerrain trapdoorDropTerrain() {
		GridTerrain terrain = new GridTerrain();
		BlockPos source = pos(0, 4, 0);
		BlockPos landing = pos(0, 1, 0);
		terrain.put(source, AIR);
		terrain.put(source.up(), AIR);
		terrain.put(source.up(2), AIR);
		terrain.put(pos(0, 2, 0), AIR);
		terrain.put(landing, AIR);
		terrain.put(landing.down(), FLOOR);
		terrain.closedTrapdoor(source.down());
		terrain.stand(pos(1, 1, 0));
		return terrain;
	}

	private static GridTerrain stagedTrapdoorBridgeTerrain(boolean hatchAlreadyOpen) {
		GridTerrain terrain = new GridTerrain();
		BlockPos start = pos(0, 4, 0);
		BlockPos upperHatchStand = pos(6, 4, 0);
		BlockPos hatch = upperHatchStand.down();
		BlockPos landing = pos(6, 1, 0);
		terrain.stand(start);
		for (int x = 1; x <= 5; x++) {
			terrain.gapStand(pos(x, 4, 0));
		}
		terrain.put(upperHatchStand, AIR);
		terrain.put(upperHatchStand.up(), AIR);
		terrain.put(pos(6, 2, 0), AIR);
		terrain.put(landing, AIR);
		terrain.put(landing.down(), FLOOR);
		if (hatchAlreadyOpen) {
			terrain.put(hatch, Cell.virtualOpened());
			terrain.dropTrapdoors.add(hatch.asLong());
		} else {
			terrain.closedTrapdoor(hatch);
		}
		terrain.stand(pos(7, 1, 0));
		terrain.stand(pos(8, 1, 0));
		return terrain;
	}

	private static GridTerrain deepDropTerrain() {
		GridTerrain terrain = new GridTerrain();
		terrain.stand(pos(0, 4, 0));
		terrain.stand(pos(1, 1, 0));
		terrain.put(pos(1, 4, 0), AIR);
		terrain.put(pos(1, 5, 0), AIR);
		terrain.stand(pos(2, 1, 0));
		return terrain;
	}

	private static List<BlockPos> actionBlocks(TerrainPlan plan, ActionType type) {
		return plan.actions().stream()
				.filter(action -> action.type() == type)
				.map(TerrainAction::blockPos)
				.toList();
	}

	private static List<BlockPos> movementStands(TerrainPlan plan) {
		return plan.actions().stream()
				.filter(action -> action.type() == ActionType.MOVE
						|| action.type() == ActionType.DROP_DOWN)
				.map(TerrainAction::standPos)
				.toList();
	}

	private static void assertActionSources(TerrainPlan plan) {
		BlockPos current = plan.start();

		for (TerrainAction action : plan.actions()) {
			assertEquals(current, action.sourcePos(), () -> "wrong source for " + action);

			if (action.type() == ActionType.MOVE
					|| action.type() == ActionType.DROP_DOWN
					|| action.type() == ActionType.PILLAR_UP
					|| action.type() == ActionType.OPEN_AND_DROP) {
				current = action.standPos();
			}
		}

		assertEquals(plan.endpoint(), current, "action source chain must terminate at the planned endpoint");
	}

	private static void assertReplayInvariants(
			GridTerrain terrain,
			TerrainPlan plan,
			Capabilities capabilities) {
		assertActionSources(plan);
		assertTrue(plan.actions().size() <= capabilities.maxActions());
		assertTrue(plan.placements() <= capabilities.maxPlacements());
		assertTrue(plan.breaks() <= capabilities.maxBreaks());
		assertEquals(
				plan.placements(),
				plan.actions().stream().filter(action -> action.type() == ActionType.PLACE_BRIDGE
						|| action.type() == ActionType.PLACE_STEP
						|| action.type() == ActionType.PILLAR_UP).count());
		assertEquals(
				plan.breaks(),
				plan.actions().stream().filter(action -> action.type() == ActionType.BREAK).count());

		Set<Long> placed = new HashSet<>();
		Set<Long> broken = new HashSet<>();
		Set<Long> opened = new HashSet<>();
		BlockPos current = plan.start();

		for (TerrainAction action : plan.actions()) {
			assertEquals(current, action.sourcePos());

			switch (action.type()) {
			case BREAK -> {
					Cell before = replayCell(terrain, placed, broken, opened, action.blockPos());
					boolean wasOpened = opened.contains(action.blockPos().asLong());
					assertTrue(!before.passable() || wasOpened);
					assertTrue(before.breakTier() != BreakTier.NONE
							|| wasOpened && terrain.cell(action.blockPos()).breakTier() != BreakTier.NONE);
					assertTrue(broken.add(action.blockPos().asLong()), "the same block must not be broken twice");
					BlockPos companion = terrain.openCompanion(action.blockPos());
					if (companion != null) {
						broken.add(companion.asLong());
					}
				}
				case OPEN -> {
					Cell before = replayCell(terrain, placed, broken, opened, action.blockPos());
					assertTrue(before.openable());
					assertTrue(opened.add(action.blockPos().asLong()), "the same entry must not be opened twice");
					BlockPos companion = terrain.openCompanion(action.blockPos());
					if (companion != null) {
						opened.add(companion.asLong());
					}
				}
				case OPEN_AND_DROP -> {
					Cell before = replayCell(terrain, placed, broken, opened, action.blockPos());
					assertTrue(before.openable() || before.passable());
					assertTrue(terrain.isDropTrapdoor(action.blockPos()));
					assertTrue(opened.add(action.blockPos().asLong()), "the same hatch must not be opened twice");
					current = action.standPos();
					assertValidReplayStand(terrain, placed, broken, opened, current);
				}
				case PLACE_BRIDGE, PLACE_STEP -> {
					Cell before = replayCell(terrain, placed, broken, opened, action.blockPos());
					assertTrue(before.buildable());
					assertTrue(placed.add(action.blockPos().asLong()), "the same support must not be placed twice");
				}
				case PILLAR_UP -> {
					Cell before = replayCell(terrain, placed, broken, opened, action.blockPos());
					assertTrue(before.buildable());
					assertTrue(placed.add(action.blockPos().asLong()), "the same pillar block must not be placed twice");
					current = action.standPos();
					assertValidReplayStand(terrain, placed, broken, opened, current);
				}
				case DROP_DOWN -> {
					assertEquals(action.sourcePos().getY(), action.blockPos().getY());
					assertEquals(action.standPos().getX(), action.blockPos().getX());
					assertEquals(action.standPos().getZ(), action.blockPos().getZ());
					assertTrue(action.sourcePos().getY() - action.standPos().getY() >= 2);
					assertFalse(terrain.isDropTrapdoor(action.blockPos().down()));
					current = action.standPos();
					assertValidReplayStand(terrain, placed, broken, opened, current);
				}
				case MOVE -> {
					current = action.standPos();
					assertValidReplayStand(terrain, placed, broken, opened, current);
				}
			}
		}

		assertEquals(plan.endpoint(), current);
	}

	private static void assertValidReplayStand(
			GridTerrain terrain,
			Set<Long> placed,
			Set<Long> broken,
			Set<Long> opened,
			BlockPos stand) {
		Cell feet = replayCell(terrain, placed, broken, opened, stand);
		Cell head = replayCell(terrain, placed, broken, opened, stand.up());
		Cell floor = replayCell(terrain, placed, broken, opened, stand.down());
		assertTrue(feet.loaded() && feet.passable() && !feet.hazardous(),
				() -> "invalid replay feet at " + stand + ": " + feet);
		assertTrue(head.loaded() && head.passable() && !head.hazardous(),
				() -> "invalid replay head at " + stand + ": " + head);
		assertTrue(floor.loaded() && floor.solid() && !floor.hazardous(),
				() -> "invalid replay floor at " + stand + ": " + floor);
	}

	private static Cell replayCell(
			GridTerrain terrain,
			Set<Long> placed,
			Set<Long> broken,
			Set<Long> opened,
			BlockPos pos) {
		long key = pos.asLong();

		if (placed.contains(key)) {
			return Cell.virtualSolid();
		}

		if (broken.contains(key)) {
			return Cell.virtualAir();
		}

		if (opened.contains(key)) {
			return Cell.virtualOpened();
		}

		return terrain.cell(pos);
	}

	private static void assertGoalRange(BlockPos endpoint, BlockPos objective) {
		assertTrue(isGoalRange(endpoint, objective), () -> endpoint + " is not in melee range of " + objective);
	}

	private static boolean isGoalRange(BlockPos endpoint, BlockPos objective) {
		double dx = endpoint.getX() - objective.getX();
		double dz = endpoint.getZ() - objective.getZ();
		return Math.abs(endpoint.getY() - objective.getY()) <= 1 && dx * dx + dz * dz <= 2.25D;
	}

	private static BlockPos pos(int x, int y, int z) {
		return new BlockPos(x, y, z);
	}

	private static final class GridTerrain implements TerrainView {
		private final Map<Long, Cell> cells = new HashMap<>();
		private final Set<Long> unsafeMutationCells = new HashSet<>();
		private final Set<Long> dropTrapdoors = new HashSet<>();
		private final Set<Long> occupiedBlocks = new HashSet<>();
		private final Set<Long> occupiedFeet = new HashSet<>();
		private final Set<Long> permittedDropEntityCells = new HashSet<>();
		private final Map<Long, BlockPos> openCompanions = new HashMap<>();
		private final Set<LandTransition> blockedLandTransitions = new HashSet<>();
		private int openDropChecks;
		private int openDropApproachChecks;
		private boolean rejectOpenDropApproach;
		private int dropSweepChecks;
		private int mutationEnvironmentSafetyChecks;
		private int occupancyChecks;
		private boolean rejectDropSweep;
		private boolean throwOnUnloadedOccupancy;

		@Override
		public Cell cell(BlockPos pos) {
			return this.cells.getOrDefault(pos.asLong(), UNLOADED);
		}

		@Override
		public boolean occupied(BlockPos feetPos) {
			this.occupancyChecks++;
			if (this.throwOnUnloadedOccupancy
					&& (!cell(feetPos).loaded() || !cell(feetPos.up()).loaded())) {
				throw new AssertionError("occupancy queried outside loaded body column at " + feetPos);
			}
			return this.occupiedFeet.contains(feetPos.asLong());
		}

		@Override
		public boolean blockOccupied(BlockPos blockPos) {
			if (this.throwOnUnloadedOccupancy && !cell(blockPos).loaded()) {
				throw new AssertionError("block occupancy queried outside loaded cell at " + blockPos);
			}
			return this.occupiedBlocks.contains(blockPos.asLong());
		}

		@Override
		public boolean landTransitionClear(
				BlockPos source,
				BlockPos destination,
				Set<Long> placed,
				Set<Long> broken,
				Set<Long> opened) {
			return !this.blockedLandTransitions.contains(
					new LandTransition(source.asLong(), destination.asLong()));
		}

		@Override
		public boolean isDropTrapdoor(BlockPos blockPos) {
			return this.dropTrapdoors.contains(blockPos.asLong());
		}

		@Override
		public boolean openDropBodyClear(
				BlockPos source,
				BlockPos landing,
				Set<Long> placed,
				Set<Long> broken,
				Set<Long> opened) {
			this.openDropChecks++;
			return !hasBlockingDropOccupancy(source, landing);
		}

		@Override
		public boolean openDropEntryClear(
				BlockPos source,
				BlockPos entry,
				Set<Long> placed,
				Set<Long> broken,
				Set<Long> opened) {
			this.openDropApproachChecks++;
			return (!this.rejectOpenDropApproach || source.equals(entry))
					&& !hasBlockingDropOccupancy(source, entry);
		}

		@Override
		public boolean dropBodyClear(
				BlockPos source,
				BlockPos landing,
				Set<Long> placed,
				Set<Long> broken,
				Set<Long> opened,
				int maximumSafeDrop) {
			this.dropSweepChecks++;
			return !this.rejectDropSweep
					&& source.getY() - landing.getY() <= maximumSafeDrop
					&& !hasBlockingDropOccupancy(source, landing);
		}

		@Override
		public boolean mutationEnvironmentSafe(BlockPos blockPos) {
			this.mutationEnvironmentSafetyChecks++;
			return !this.unsafeMutationCells.contains(blockPos.asLong());
		}

		private boolean hasBlockingDropOccupancy(BlockPos source, BlockPos landing) {
			for (long packed : this.occupiedBlocks) {
				if (isBlockingDropCell(BlockPos.fromLong(packed), source, landing)) {
					return true;
				}
			}
			for (long packed : this.occupiedFeet) {
				if (isBlockingDropCell(BlockPos.fromLong(packed), source, landing)) {
					return true;
				}
			}
			return false;
		}

		private boolean isBlockingDropCell(BlockPos occupied, BlockPos source, BlockPos landing) {
			if (this.permittedDropEntityCells.contains(occupied.asLong())) {
				return false;
			}
			int minimumY = Math.min(source.getY(), landing.getY());
			int maximumY = Math.max(source.getY(), landing.getY()) + 1;
			boolean inLandingColumn = occupied.getX() == landing.getX()
					&& occupied.getZ() == landing.getZ()
					&& occupied.getY() >= minimumY
					&& occupied.getY() <= maximumY;
			boolean inSourceBody = occupied.getX() == source.getX()
					&& occupied.getZ() == source.getZ()
					&& occupied.getY() >= source.getY()
					&& occupied.getY() <= source.getY() + 1;
			return inLandingColumn || inSourceBody;
		}

		@Override
		public BlockPos openCompanion(BlockPos blockPos) {
			return this.openCompanions.get(blockPos.asLong());
		}

		private void flatArea(int minX, int maxX, int minZ, int maxZ, int feetY) {
			for (int x = minX; x <= maxX; x++) {
				for (int z = minZ; z <= maxZ; z++) {
					stand(pos(x, feetY, z));
				}
			}
		}

		private void stand(BlockPos feet) {
			put(feet.down(), FLOOR);
			put(feet, AIR);
			put(feet.up(), AIR);
			put(feet.up(2), AIR);
		}

		private void gapStand(BlockPos feet) {
			put(feet.down(), AIR);
			put(feet, AIR);
			put(feet.up(), AIR);
			put(feet.up(2), AIR);
		}

		private void wall(BlockPos feet, Cell material) {
			put(feet, material);
			put(feet.up(), material);
		}

		private void rejectFluidExposingMutation(BlockPos pos) {
			this.unsafeMutationCells.add(pos.asLong());
		}

		private void blockLandTransition(BlockPos source, BlockPos destination) {
			this.blockedLandTransitions.add(new LandTransition(source.asLong(), destination.asLong()));
		}

		private void linkOpenCompanions(BlockPos first, BlockPos second) {
			this.openCompanions.put(first.asLong(), second.toImmutable());
			this.openCompanions.put(second.asLong(), first.toImmutable());
		}

		private void closedTrapdoor(BlockPos pos) {
			put(pos, CLOSED_ENTRY);
			this.dropTrapdoors.add(pos.asLong());
		}

		private void put(BlockPos pos, Cell cell) {
			this.cells.put(pos.asLong(), cell);
		}
	}

	private record LandTransition(long source, long destination) {
	}
}
