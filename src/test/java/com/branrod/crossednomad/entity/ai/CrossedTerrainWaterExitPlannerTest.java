package com.branrod.crossednomad.entity.ai;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTimeout;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import org.junit.jupiter.api.Test;

import com.branrod.crossednomad.entity.ai.CrossedTerrainPlanner.ActionType;
import com.branrod.crossednomad.entity.ai.CrossedTerrainPlanner.Capabilities;
import com.branrod.crossednomad.entity.ai.CrossedTerrainPlanner.Cell;
import com.branrod.crossednomad.entity.ai.CrossedTerrainPlanner.TerrainAction;
import com.branrod.crossednomad.entity.ai.CrossedTerrainPlanner.TerrainPlan;
import com.branrod.crossednomad.entity.ai.CrossedTerrainPlanner.TerrainView;
import com.branrod.crossednomad.util.CrossedBlockBreakHelper.BreakTier;

import net.minecraft.util.math.BlockPos;

final class CrossedTerrainWaterExitPlannerTest {
	private static final Cell AIR = new Cell(true, true, false, false, false, false, BreakTier.NONE);
	private static final Cell FLOOR = new Cell(true, false, true, false, false, false, BreakTier.NONE);
	private static final Cell FLUID = new Cell(true, false, false, false, false, true, BreakTier.NONE);
	private static final Cell UNLOADED = new Cell(false, false, false, false, false, true, BreakTier.NONE);

	@Test
	void surfaceWaterExitsToDryShoreAndContinuesNaturally() {
		WaterTerrain terrain = new WaterTerrain();
		terrain.water(pos(0, 1, 0));
		terrain.dryLine(1, 4, 1, 0);

		TerrainPlan plan = requirePlan(terrain, pos(0, 1, 0), pos(4, 1, 0), movement(8, 128, 16));

		assertEquals(ActionType.WATER_EXIT, plan.actions().get(0).type());
		assertEquals(pos(1, 1, 0), plan.actions().get(0).standPos());
		assertTrue(plan.actions().stream().anyMatch(action -> action.type() == ActionType.MOVE));
		assertTrue(plan.actions().stream().noneMatch(TerrainAction::modifiesWorld));
		assertTrue(plan.reachesGoal());
	}

	@Test
	void symmetricEqualScoreShoresUseStableDeclaredDirectionOrder() {
		WaterTerrain terrain = new WaterTerrain();
		BlockPos start = pos(0, 1, 0);
		terrain.water(start);
		terrain.stand(pos(0, 1, -1));
		terrain.stand(pos(0, 1, 1));
		terrain.stand(pos(-1, 1, 0));
		terrain.stand(pos(1, 1, 0));

		for (int attempt = 0; attempt < 20; attempt++) {
			TerrainPlan plan = requirePlan(terrain, start, start, movement(8, 128, 8));
			assertEquals(pos(0, 1, -1), plan.actions().get(0).standPos());
		}
	}

	@Test
	void deepWaterClimbsBeforeTakingAHigherDryBank() {
		WaterTerrain terrain = new WaterTerrain();
		terrain.water(pos(0, 1, 0));
		terrain.water(pos(0, 2, 0));
		terrain.stand(pos(1, 3, 0));

		TerrainPlan plan = requirePlan(terrain, pos(0, 1, 0), pos(1, 3, 0), movement(8, 128, 12));

		assertEquals(
				List.of(pos(1, 3, 0)),
				plan.actions().stream().map(TerrainAction::standPos).toList());
		assertEquals(pos(0, 1, 0), plan.actions().get(0).sourcePos());
		assertTrue(plan.reachesGoal());
	}

	@Test
	void surfaceWaterCanUseAFullBlockRaisedBank() {
		WaterTerrain terrain = new WaterTerrain();
		terrain.water(pos(0, 1, 0));
		terrain.stand(pos(1, 2, 0));

		TerrainPlan plan = requirePlan(terrain, pos(0, 1, 0), pos(1, 2, 0), movement(8, 128, 8));

		assertEquals(List.of(ActionType.WATER_EXIT), plan.actions().stream().map(TerrainAction::type).toList());
		assertEquals(pos(1, 2, 0), plan.endpoint());
		assertTrue(plan.reachesGoal());
	}

	@Test
	void surfaceWaterCanClimbOntoAOneBlockBankWhoseFeetCellIsTwoLevelsHigher() {
		WaterTerrain terrain = new WaterTerrain();
		terrain.water(pos(0, 1, 0));
		terrain.stand(pos(1, 3, 0));

		TerrainPlan plan = requirePlan(terrain, pos(0, 1, 0), pos(1, 3, 0), movement(8, 128, 8));

		assertEquals(List.of(ActionType.WATER_EXIT), plan.actions().stream().map(TerrainAction::type).toList());
		assertEquals(pos(1, 3, 0), plan.endpoint());
		assertTrue(plan.reachesGoal());
	}

	@Test
	void waterExitFollowsABoundedZigzagChannel() {
		WaterTerrain terrain = new WaterTerrain();
		for (BlockPos water : List.of(
				pos(0, 1, 0),
				pos(0, 1, 1),
				pos(1, 1, 1),
				pos(1, 1, 2))) {
			terrain.water(water);
		}
		terrain.stand(pos(2, 1, 2));

		TerrainPlan plan = requirePlan(terrain, pos(0, 1, 0), pos(2, 1, 2), movement(8, 128, 12));

		assertEquals(
				List.of(pos(0, 1, 1), pos(1, 1, 1), pos(1, 1, 2), pos(2, 1, 2)),
				plan.actions().stream().map(TerrainAction::standPos).toList());
	}

	@Test
	void onlyShoreMayInitiallyLeadAwayFromTheObjective() {
		WaterTerrain terrain = new WaterTerrain();
		terrain.water(pos(0, 1, 0));
		terrain.water(pos(-1, 1, 0));
		terrain.water(pos(-2, 1, 0));
		terrain.stand(pos(-3, 1, 0));
		terrain.stand(pos(-3, 1, 1));
		terrain.dryLine(-3, 6, 1, 2);
		terrain.stand(pos(6, 1, 1));
		terrain.stand(pos(6, 1, 0));

		TerrainPlan plan = requirePlan(terrain, pos(0, 1, 0), pos(6, 1, 0), movement(12, 512, 32));

		assertTrue(plan.actions().stream()
				.filter(action -> action.type() == ActionType.WATER_EXIT)
				.anyMatch(action -> action.standPos().getX() < 0));
		assertTrue(plan.reachesGoal());
	}

	@Test
	void waterSearchContinuesPastSixteenSealedShoresToTheUsefulExit() {
		WaterTerrain terrain = new WaterTerrain();
		for (int x = 0; x <= 8; x++) {
			terrain.water(pos(x, 1, 0));
		}
		for (int x = 0; x <= 6; x += 2) {
			terrain.stand(pos(x, 1, -1));
			terrain.stand(pos(x, 1, 1));
		}
		for (int x = 1; x <= 7; x += 2) {
			terrain.water(pos(x, 1, -1));
			terrain.water(pos(x, 1, -2));
			terrain.water(pos(x, 1, 1));
			terrain.water(pos(x, 1, 2));
			terrain.stand(pos(x, 1, -3));
			terrain.stand(pos(x, 1, 3));
		}

		terrain.stand(pos(8, 1, 1));
		for (int x = 8; x <= 10; x++) {
			terrain.stand(pos(x, 1, 1));
		}
		for (int z = 1; z <= 5; z++) {
			terrain.stand(pos(10, 1, z));
		}
		for (int x = -2; x <= 10; x++) {
			terrain.stand(pos(x, 1, 5));
		}
		for (int z = 0; z <= 5; z++) {
			terrain.stand(pos(-2, 1, z));
		}

		TerrainPlan plan = requirePlan(
				terrain,
				pos(0, 1, 0),
				pos(-2, 1, 0),
				movement(20, 512, 64));

		assertTrue(plan.actions().stream()
				.anyMatch(action -> action.type() == ActionType.WATER_EXIT
						&& action.standPos().equals(pos(8, 1, 1))));
		assertTrue(plan.reachesGoal());
	}

	@Test
	void unloadedWaterBoundaryIsNeverProbedAsOccupancyOrAPath() {
		WaterTerrain terrain = new WaterTerrain();
		terrain.water(pos(0, 1, 0));
		terrain.declaredWaterButUnloaded(pos(1, 1, 0));
		terrain.throwOnUnloadedOccupancy = true;

		assertTrue(CrossedTerrainPlanner.findPlan(
				terrain,
				pos(0, 1, 0),
				pos(4, 1, 0),
				movement(8, 128, 16)).isEmpty());
	}

	@Test
	void lavaAndNonWaterFluidOriginsAreRejected() {
		WaterTerrain lava = new WaterTerrain();
		lava.lava(pos(0, 1, 0));
		lava.stand(pos(1, 1, 0));
		assertTrue(CrossedTerrainPlanner.findPlan(
				lava, pos(0, 1, 0), pos(1, 1, 0), movement(8, 128, 16)).isEmpty());

		WaterTerrain otherFluid = new WaterTerrain();
		otherFluid.otherFluid(pos(0, 1, 0));
		otherFluid.stand(pos(1, 1, 0));
		assertTrue(CrossedTerrainPlanner.findPlan(
				otherFluid, pos(0, 1, 0), pos(1, 1, 0), movement(8, 128, 16)).isEmpty());
	}

	@Test
	void hazardousOrCollisionBlockedWaterWaypointIsRejected() {
		WaterTerrain terrain = new WaterTerrain();
		terrain.water(pos(0, 1, 0));
		terrain.water(pos(1, 1, 0));
		terrain.unsafeWaterBodies.add(pos(1, 1, 0).asLong());
		terrain.stand(pos(2, 1, 0));

		assertTrue(CrossedTerrainPlanner.findPlan(
				terrain, pos(0, 1, 0), pos(2, 1, 0), movement(8, 128, 16)).isEmpty());
	}

	@Test
	void occupiedWaterOrOnlyShoreIsAPlanningBlocker() {
		WaterTerrain occupiedWater = new WaterTerrain();
		occupiedWater.water(pos(0, 1, 0));
		occupiedWater.water(pos(1, 1, 0));
		occupiedWater.occupied.add(pos(1, 1, 0).asLong());
		occupiedWater.stand(pos(2, 1, 0));
		assertTrue(CrossedTerrainPlanner.findPlan(
				occupiedWater, pos(0, 1, 0), pos(2, 1, 0), movement(8, 128, 16)).isEmpty());

		WaterTerrain occupiedShore = new WaterTerrain();
		occupiedShore.water(pos(0, 1, 0));
		occupiedShore.stand(pos(1, 1, 0));
		occupiedShore.occupied.add(pos(1, 1, 0).asLong());
		assertTrue(CrossedTerrainPlanner.findPlan(
				occupiedShore, pos(0, 1, 0), pos(1, 1, 0), movement(8, 128, 16)).isEmpty());
	}

	@Test
	void blockedSourceToShoreSweepIsRejected() {
		WaterTerrain terrain = new WaterTerrain();
		BlockPos start = pos(0, 1, 0);
		BlockPos shore = pos(1, 1, 0);
		terrain.water(start);
		terrain.stand(shore);
		terrain.blockTransition(start, shore);

		assertTrue(CrossedTerrainPlanner.findPlan(
				terrain, start, shore, movement(8, 128, 16)).isEmpty());
	}

	@Test
	void waterSearchHonorsRadiusNodeAndActionBudgets() {
		WaterTerrain terrain = new WaterTerrain();
		for (int x = 0; x <= 9; x++) {
			terrain.water(pos(x, 1, 0));
		}
		terrain.stand(pos(10, 1, 0));

		assertTimeout(Duration.ofMillis(250), () -> {
			assertTrue(CrossedTerrainPlanner.findPlan(
					terrain, pos(0, 1, 0), pos(10, 1, 0), movement(32, 1024, 64)).isEmpty());
			assertTrue(CrossedTerrainPlanner.findPlan(
					terrain, pos(0, 1, 0), pos(10, 1, 0), movement(8, 2, 64)).isEmpty());
			assertTrue(CrossedTerrainPlanner.findPlan(
					terrain, pos(0, 1, 0), pos(10, 1, 0), movement(8, 128, 2)).isEmpty());
		});
	}

	@Test
	void horizontalReachIsIndependentFromVerticalRange() {
		WaterTerrain terrain = new WaterTerrain();
		for (int x = 0; x < 6; x++) {
			terrain.water(pos(x, 1, 0));
		}
		terrain.stand(pos(6, 1, 0));

		TerrainPlan plan = requirePlan(
				terrain,
				pos(0, 1, 0),
				pos(6, 1, 0),
				movement(8, 1, 128, 16));
		assertEquals(pos(6, 1, 0), plan.endpoint());
	}

	@Test
	void objectiveBiasedSearchFindsARadiusEightShoreInDenseWater() {
		WaterTerrain terrain = new WaterTerrain();
		for (int x = 0; x < 8; x++) {
			for (int z = -7; z <= 7; z++) {
				terrain.water(pos(x, 1, z));
			}
		}
		terrain.stand(pos(8, 1, 0));

		TerrainPlan plan = requirePlan(
				terrain,
				pos(0, 1, 0),
				pos(8, 1, 0),
				movement(8, 2, 128, 16));
		assertEquals(pos(8, 1, 0), plan.endpoint());
		assertTrue(plan.expandedNodes() <= 64, "water search must preserve dry continuation budget");
	}

	@Test
	void downwardWaterEdgeIsNotAdvertisedWithoutASinkingExecutor() {
		WaterTerrain terrain = new WaterTerrain();
		terrain.water(pos(0, 2, 0));
		terrain.water(pos(0, 1, 0));
		terrain.stand(pos(1, 0, 0));

		assertTrue(CrossedTerrainPlanner.findPlan(
				terrain,
				pos(0, 2, 0),
				pos(1, 0, 0),
				movement(8, 8, 128, 16)).isEmpty());
	}

	@Test
	void verifiedSecondShoreBeatsACloserSealedAlcove() {
		WaterTerrain terrain = new WaterTerrain();
		BlockPos start = pos(0, 1, 0);
		terrain.water(start);
		terrain.stand(pos(1, 1, 0));
		terrain.stand(pos(-1, 1, 0));
		terrain.stand(pos(-1, 1, 1));
		terrain.dryLine(-1, 5, 1, 2);
		terrain.stand(pos(5, 1, 1));
		terrain.stand(pos(5, 1, 0));

		TerrainPlan plan = requirePlan(terrain, start, pos(5, 1, 0), movement(8, 8, 512, 32));

		assertEquals(pos(-1, 1, 0), plan.actions().get(0).standPos());
		assertTrue(plan.reachesGoal());
	}

	@Test
	void dryContinuationConsumesTheSameOuterWorkBudgetAsWaterSearch() throws ReflectiveOperationException {
		WaterTerrain terrain = new WaterTerrain();
		BlockPos start = pos(0, 1, 0);
		BlockPos objective = pos(6, 1, 0);
		terrain.water(start);
		terrain.dryLine(1, 6, 1, 0);
		Capabilities capabilities = movement(8, 64, 16);

		Class<?> budgetType = Class.forName(CrossedTerrainPlanner.class.getName() + "$PlannerWorkBudget");
		var budgetConstructor = budgetType.getDeclaredConstructor(int.class);
		budgetConstructor.setAccessible(true);
		Object budget = budgetConstructor.newInstance(2);
		var findWaterExitPlan = CrossedTerrainPlanner.class.getDeclaredMethod(
				"findWaterExitPlan",
				TerrainView.class,
				BlockPos.class,
				BlockPos.class,
				Capabilities.class,
				Set.class,
				budgetType);
		findWaterExitPlan.setAccessible(true);

		@SuppressWarnings("unchecked")
		Optional<TerrainPlan> result = (Optional<TerrainPlan>) findWaterExitPlan.invoke(
				null,
				terrain,
				start,
				objective,
				capabilities,
				Set.of(),
				budget);
		TerrainPlan plan = result.orElseThrow();

		assertFalse(plan.reachesGoal(),
				"one remaining shared work unit cannot become a fresh full dry-planner allowance");
		assertEquals(2, plan.expandedNodes(),
				"reported work includes the water expansion and the failed dry continuation attempt");
		var remaining = budgetType.getDeclaredMethod("remaining");
		remaining.setAccessible(true);
		assertEquals(0, remaining.invoke(budget), "failed dry continuation must debit the shared outer budget");
	}

	@Test
	void waterExitActionCountMatchesDeferredChainReconstruction() throws ReflectiveOperationException {
		Class<?> nodeType = Class.forName(CrossedTerrainPlanner.class.getName() + "$WaterSearchNode");
		Class<?> candidateType = Class.forName(CrossedTerrainPlanner.class.getName() + "$WaterExitCandidate");
		var nodeConstructor = nodeType.getDeclaredConstructor(BlockPos.class, nodeType, int.class, long.class);
		nodeConstructor.setAccessible(true);
		BlockPos start = pos(0, 1, 0);
		Object root = nodeConstructor.newInstance(start, null, 0, 0L);
		Object parent = nodeConstructor.newInstance(pos(0, 1, 1), root, 1, 1L);
		var candidateConstructor = candidateType.getDeclaredConstructor(nodeType, BlockPos.class, double.class, double.class);
		candidateConstructor.setAccessible(true);
		Object candidate = candidateConstructor.newInstance(parent, pos(1, 1, 1), 0.0D, 0.0D);

		var count = CrossedTerrainPlanner.class.getDeclaredMethod("waterExitActionCount", candidateType);
		count.setAccessible(true);
		var build = CrossedTerrainPlanner.class.getDeclaredMethod("buildWaterExitActions", BlockPos.class, candidateType);
		build.setAccessible(true);
		@SuppressWarnings("unchecked")
		List<TerrainAction> actions = (List<TerrainAction>) build.invoke(null, start, candidate);

		assertEquals(actions.size(), count.invoke(null, candidate),
				"allocation-free action counting must preserve the exact chain length used by the action limit");
	}

	private static TerrainPlan requirePlan(
			WaterTerrain terrain,
			BlockPos start,
			BlockPos objective,
			Capabilities capabilities) {
		TerrainPlan plan = CrossedTerrainPlanner.findPlan(terrain, start, objective, capabilities)
				.orElseThrow(() -> new AssertionError("expected water exit from " + start + " to " + objective));
		assertTrue(plan.actions().size() <= capabilities.maxActions());
		assertTrue(plan.expandedNodes() <= maximumOuterWork(capabilities),
				"reported water+continuation work must stay inside one planner outer budget");
		assertActionSources(plan);
		return plan;
	}

	private static int maximumOuterWork(Capabilities capabilities) {
		long search = Math.max(0L, capabilities.maxExpandedNodes());
		long verification = Math.min(4096L, Math.max(64L, search));
		return (int) Math.min(Integer.MAX_VALUE, (search + verification) * 2L);
	}

	private static void assertActionSources(TerrainPlan plan) {
		BlockPos current = plan.start();
		for (TerrainAction action : plan.actions()) {
			assertEquals(current, action.sourcePos());
			if (action.type() == ActionType.MOVE
					|| action.type() == ActionType.WATER_EXIT
					|| action.type() == ActionType.DROP_DOWN
					|| action.type() == ActionType.PILLAR_UP
					|| action.type() == ActionType.OPEN_AND_DROP) {
				current = action.standPos();
			}
		}
		assertEquals(plan.endpoint(), current);
	}

	@Test
	void raisedBankExitSkipsTheCellTheTargetIsStandingIn() {
		WaterTerrain terrain = new WaterTerrain();
		terrain.water(pos(0, 1, -1));
		terrain.water(pos(0, 1, 0));
		terrain.water(pos(0, 1, 1));
		terrain.stand(pos(1, 3, -1));
		terrain.stand(pos(1, 3, 0));
		terrain.stand(pos(1, 3, 1));
		terrain.targetStandsOn(pos(1, 3, 0));

		TerrainPlan plan = requirePlan(terrain, pos(0, 1, 0), pos(1, 3, 0), movement(8, 128, 16));

		List<BlockPos> exits = plan.actions().stream()
				.filter(action -> action.type() == ActionType.WATER_EXIT)
				.map(TerrainAction::standPos)
				.toList();
		BlockPos shore = exits.get(exits.size() - 1);
		assertFalse(exits.contains(pos(1, 3, 0)),
				"the exit must not terminate in the cell the target already fills");
		assertTrue(shore.equals(pos(1, 3, -1)) || shore.equals(pos(1, 3, 1)),
				"the exit must take an adjacent free bank cell, got " + shore);
	}

	@Test
	void aBankWhollyFilledByTheTargetYieldsNoWaterExit() {
		WaterTerrain terrain = new WaterTerrain();
		terrain.water(pos(0, 1, 0));
		terrain.stand(pos(1, 3, 0));
		terrain.targetStandsOn(pos(1, 3, 0));

		assertTrue(CrossedTerrainPlanner.findPlan(
				terrain,
				pos(0, 1, 0),
				pos(1, 3, 0),
				movement(8, 128, 16)).isEmpty(),
				"a single bank cell occupied by the target is not a usable exit");
	}

	private static Capabilities movement(int radius, int nodes, int actions) {
		return movement(radius, 8, nodes, actions);
	}

	private static Capabilities movement(int radius, int verticalRange, int nodes, int actions) {
		return new Capabilities(
				false, false, false, false, BreakTier.NONE, false,
				0, 0, 3, radius, verticalRange, nodes, actions, 2.25D, 1);
	}

	private static BlockPos pos(int x, int y, int z) {
		return new BlockPos(x, y, z);
	}

	private static final class WaterTerrain implements TerrainView {
		private final Map<Long, Cell> cells = new HashMap<>();
		private final Set<Long> water = new HashSet<>();
		private final Set<Long> lava = new HashSet<>();
		private final Set<Long> fluids = new HashSet<>();
		private final Set<Long> dryStands = new HashSet<>();
		private final Set<Long> unsafeWaterBodies = new HashSet<>();
		private final Set<Long> occupied = new HashSet<>();
		private final Set<Long> targetCells = new HashSet<>();
		private final Set<Transition> blockedTransitions = new HashSet<>();
		private boolean throwOnUnloadedOccupancy;

		@Override
		public Cell cell(BlockPos pos) {
			return this.cells.getOrDefault(pos.asLong(), UNLOADED);
		}

		@Override
		public boolean occupied(BlockPos feetPos) {
			return waterExitOccupied(feetPos);
		}

		@Override
		public boolean targetOccupies(BlockPos feetPos) {
			return this.targetCells.contains(feetPos.asLong());
		}

		@Override
		public boolean waterExitOccupied(BlockPos feetPos) {
			if (this.throwOnUnloadedOccupancy && !cell(feetPos).loaded()) {
				throw new AssertionError("occupancy queried in unloaded water at " + feetPos);
			}
			return this.occupied.contains(feetPos.asLong());
		}

		@Override
		public boolean isWater(BlockPos pos) {
			return this.water.contains(pos.asLong()) && cell(pos).loaded();
		}

		@Override
		public boolean isLava(BlockPos pos) {
			return this.lava.contains(pos.asLong()) && cell(pos).loaded();
		}

		@Override
		public boolean hasFluid(BlockPos pos) {
			return this.fluids.contains(pos.asLong()) || !cell(pos).loaded();
		}

		@Override
		public boolean waterBodyClear(BlockPos feetPos) {
			return isWater(feetPos)
					&& cell(feetPos.up()).loaded()
					&& !this.unsafeWaterBodies.contains(feetPos.asLong());
		}

		@Override
		public boolean waterTransitionClear(BlockPos source, BlockPos destination) {
			if (this.blockedTransitions.contains(new Transition(source.asLong(), destination.asLong()))
					|| !waterBodyClear(source)) {
				return false;
			}

			int dx = Math.abs(source.getX() - destination.getX());
			int dy = Math.abs(source.getY() - destination.getY());
			int dz = Math.abs(source.getZ() - destination.getZ());
			if (isWater(destination)) {
				return dx + dy + dz == 1 && waterBodyClear(destination);
			}
			return this.dryStands.contains(destination.asLong())
					&& dx + dz == 1
					&& dy <= 2
					&& bodyClear(destination);
		}

		@Override
		public boolean bodyClear(BlockPos feetPos) {
			return this.dryStands.contains(feetPos.asLong());
		}

		private void water(BlockPos pos) {
			this.water.add(pos.asLong());
			this.fluids.add(pos.asLong());
			this.cells.put(pos.asLong(), FLUID);
			this.cells.putIfAbsent(pos.up().asLong(), AIR);
		}

		private void declaredWaterButUnloaded(BlockPos pos) {
			this.water.add(pos.asLong());
			this.fluids.add(pos.asLong());
		}

		private void lava(BlockPos pos) {
			this.lava.add(pos.asLong());
			this.fluids.add(pos.asLong());
			this.cells.put(pos.asLong(), FLUID);
			this.cells.putIfAbsent(pos.up().asLong(), AIR);
		}

		private void otherFluid(BlockPos pos) {
			this.fluids.add(pos.asLong());
			this.cells.put(pos.asLong(), FLUID);
			this.cells.putIfAbsent(pos.up().asLong(), AIR);
		}

		private void stand(BlockPos feet) {
			this.dryStands.add(feet.asLong());
			this.cells.put(feet.asLong(), AIR);
			this.cells.put(feet.up().asLong(), AIR);
			this.cells.put(feet.down().asLong(), FLOOR);
		}

		private void dryLine(int minX, int maxX, int y, int z) {
			for (int x = minX; x <= maxX; x++) {
				stand(pos(x, y, z));
			}
		}

		private void targetStandsOn(BlockPos feet) {
			this.targetCells.add(feet.asLong());
		}

		private void blockTransition(BlockPos source, BlockPos destination) {
			this.blockedTransitions.add(new Transition(source.asLong(), destination.asLong()));
		}
	}

	private record Transition(long source, long destination) {
	}
}
