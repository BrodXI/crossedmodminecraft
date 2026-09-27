package com.branrod.crossednomad.entity.ai;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Test;

import com.branrod.crossednomad.entity.ai.CrossedTerrainPlanner.ActionType;
import com.branrod.crossednomad.entity.ai.CrossedTerrainPlanner.Capabilities;
import com.branrod.crossednomad.entity.ai.CrossedTerrainPlanner.Cell;
import com.branrod.crossednomad.entity.ai.CrossedTerrainPlanner.TerrainPlan;
import com.branrod.crossednomad.entity.ai.CrossedTerrainPlanner.TerrainView;
import com.branrod.crossednomad.util.CrossedBlockBreakHelper.BreakTier;

import net.minecraft.util.math.BlockPos;

/** Real saved-tower geometry, with no fabricated movement or plan injection. */
final class CrossedSavedTowerPlannerTest {
	private static final Cell AIR = new Cell(true, true, false, true, false, false, BreakTier.NONE);
	private static final Cell OAK = new Cell(true, false, true, false, false, false, BreakTier.WEAK);
	private static final Cell COBBLE = new Cell(true, false, true, false, false, false, BreakTier.NONE);
	private static final Cell UNLOADED = new Cell(false, false, false, false, false, true, BreakTier.NONE);
	private static final BlockPos SOURCE = new BlockPos(8, 5, 13);
	private static final BlockPos TARGET = new BlockPos(8, 7, 9);
	private static final BlockPos LIVE_SOURCE = new BlockPos(10, 2, 9);
	private static final BlockPos LIVE_TARGET = new BlockPos(9, 7, 9);

	@Test
	void savedExteriorRimHasAProvenConstructionRouteToSupportedInteriorRoof() {
		SavedTower terrain = new SavedTower();
		assertTrue(terrain.cell(SOURCE.down()).solid(), "approach must have a physical foundation");
		for (int y = 5; y <= 10; y++) {
			assertTrue(terrain.cell(new BlockPos(8, y, 13)).passable(),
					"the south exterior pillar shaft has clear headroom at y=" + y);
		}
		assertTrue(terrain.cell(new BlockPos(8, 8, 12)).solid(), "outer rim admits a stand at y=9");
		assertTrue(terrain.cell(TARGET.down()).solid(), "target interior roof has a supporting floor");
		assertTrue(terrain.cell(new BlockPos(8, 8, 11)).passable(), "interior chute is free above roof");

		Capabilities natural = capabilities(false);
		assertTrue(CrossedTerrainPlanner.findPlan(terrain, SOURCE, TARGET, natural).isEmpty(),
				"oak perimeter must deny any natural ground route from the cobble approach");
		Capabilities named = capabilities(true);
		TerrainPlan plan = CrossedTerrainPlanner.findExactMutationPlan(
				terrain, SOURCE, TARGET, named, Set.of()).orElseThrow(
					() -> new AssertionError("valid south exterior pillar, rim step and safe roof descent lack a mutation route"));
		assertFalse(plan.actions().isEmpty(), "first exact mutation cannot be empty");
		ActionType firstMutation = plan.actions().stream().filter(action -> action.modifiesWorld())
				.findFirst().orElseThrow().type();
		assertTrue(firstMutation == ActionType.PLACE_STEP || firstMutation == ActionType.PILLAR_UP,
				"the first legal mutation must establish an exterior vertical support, not break the oak rim");
		assertTrue(plan.placements() > 0, "route must budget at least one real support block");
		assertEquals(0, plan.breaks(), "an exterior climb does not require cutting the oak perimeter");
	}

	@Test
	void replanFromPartiallyBuiltExteriorPillarKeepsTheHeightAlreadyEarned() {
		SavedTower terrain = new SavedTower();
		Capabilities named = capabilities(true);
		TerrainPlan initial = CrossedTerrainPlanner.findExactMutationPlan(
				terrain, SOURCE, TARGET, named, Set.of()).orElseThrow();

		BlockPos replanStart = SOURCE;
		int completedPillars = 0;
		for (var action : initial.actions()) {
			switch (action.type()) {
				case PLACE_BRIDGE, PLACE_STEP, PILLAR_UP -> terrain.cells.put(action.blockPos(), COBBLE);
				case BREAK -> terrain.cells.put(action.blockPos(), AIR);
				default -> { }
			}
			if (action.type() == ActionType.MOVE
					|| action.type() == ActionType.DROP_DOWN
					|| action.type() == ActionType.OPEN_AND_DROP
					|| action.type() == ActionType.PILLAR_UP) {
				replanStart = action.standPos();
			}
			if (action.type() == ActionType.PILLAR_UP && ++completedPillars == 2) {
				break;
			}
		}
		assertEquals(2, completedPillars, "saved-tower route must establish a two-support pillar before this replan");

		TerrainPlan replan = CrossedTerrainPlanner.findExactMutationPlan(
				terrain, replanStart, TARGET, named, Set.of()).orElseThrow(
						() -> new AssertionError("partially built saved-tower pillar lacks an exact continuation"));
		int firstMutation = -1;
		for (int i = 0; i < replan.actions().size(); i++) {
			if (replan.actions().get(i).modifiesWorld()) {
				firstMutation = i;
				break;
			}
		}
		assertTrue(firstMutation >= 0, "saved-tower continuation must still contain exact work: " + replan);
		for (int i = 0; i < firstMutation; i++) {
			assertTrue(replan.actions().get(i).standPos().getY() >= replanStart.getY(),
					"replanning after a completed pillar must not throw away achieved height before the next mutation: " + replan);
		}
		assertTrue(replan.actions().get(firstMutation).sourcePos().getY() >= replanStart.getY(),
				"next exact work must continue from the achieved tower height instead of restarting below it: " + replan);
	}

	@Test
		void liveTowerMutationByMutationReplanDoesNotRestartBelowCommittedPillarRun() {
		LiveCleanTower terrain = new LiveCleanTower();
		Capabilities named = capabilities(true);
		BlockPos current = LIVE_SOURCE;
		BlockPos originalPillarBase = null;

		for (int completed = 0; completed < 2; completed++) {
				int committedBaseY = originalPillarBase == null ? Integer.MIN_VALUE : originalPillarBase.getY();
				TerrainPlan plan = CrossedTerrainPlanner.findExactMutationPlan(
						terrain, current, LIVE_TARGET, named, Set.of(), committedBaseY).orElseThrow();
			var mutation = plan.actions().stream().filter(action -> action.modifiesWorld())
					.findFirst().orElseThrow(() -> new AssertionError("live clean tower plan lacks a mutation: " + plan));
			assertEquals(ActionType.PILLAR_UP, mutation.type(),
					"the clean tagged run begins with two exterior pillar commits: " + plan);
			if (originalPillarBase == null) {
				originalPillarBase = mutation.sourcePos();
			} else {
				assertEquals(current, mutation.sourcePos(),
						"the second fresh plan must continue the same physical pillar run before testing lost ancestry");
			}
			terrain.apply(mutation);
			current = mutation.standPos();
		}

		assertEquals(2, originalPillarBase.getY(), "clean live fixture must start its committed pillar run at ground y=2");
		assertEquals(4, current.getY(), "two consecutive committed pillars must earn two blocks of height");
			TerrainPlan replan = CrossedTerrainPlanner.findExactMutationPlan(
					terrain, current, LIVE_TARGET, named, Set.of(), originalPillarBase.getY()).orElseThrow(
							() -> new AssertionError("live two-pillar top lacks an exact continuation"));
		var nextMutation = replan.actions().stream().filter(action -> action.modifiesWorld())
				.findFirst().orElseThrow(() -> new AssertionError("live two-pillar continuation lacks exact work: " + replan));
			assertTrue(nextMutation.sourcePos().getY() > originalPillarBase.getY(),
					"fresh planning after two committed pillars must not restart exact work at/below the original pillar base: "
							+ "base=" + originalPillarBase + " current=" + current + " next=" + nextMutation + " plan=" + replan);
		}

		@Test
		void committedPillarBaseCannotBeEscapedByTwoSmallerDownSteps() {
			DescendingBridge terrain = new DescendingBridge();
			Capabilities bridgeOnly = new Capabilities(
					true, false, false, false, BreakTier.NONE, false,
					2, 0, 3, 8, 8, 128, 24, 0.25D, 1);
			BlockPos start = new BlockPos(0, 4, 0);
			BlockPos objective = new BlockPos(4, 2, 0);

			TerrainPlan unguarded = CrossedTerrainPlanner.findExactMutationPlan(
					terrain, start, objective, bridgeOnly, Set.of()).orElseThrow(
							() -> new AssertionError("control corridor must have a low bridge route without pillar history"));
			var lowMutation = unguarded.actions().stream().filter(action -> action.modifiesWorld())
					.findFirst().orElseThrow();
			assertEquals(ActionType.PLACE_BRIDGE, lowMutation.type());
			assertEquals(2, lowMutation.sourcePos().getY(),
					"control route must prove that the planner can descend back to the committed base");

			TerrainPlan guarded = CrossedTerrainPlanner.findExactMutationPlan(
					terrain, start, objective, bridgeOnly, Set.of(), 2).orElseThrow(
							() -> new AssertionError("guarded planner should still find the legitimate high alternative"));
			var guardedMutation = guarded.actions().stream().filter(action -> action.modifiesWorld())
					.findFirst().orElseThrow();
			assertTrue(guardedMutation.sourcePos().getY() > 2,
					"committed history must force exact work to stay above the original pillar base: " + guarded);
		}

		private static Capabilities capabilities(boolean construction) {
		return new Capabilities(construction, construction, construction, false, BreakTier.NONE, false,
				construction ? 16 : 0, 0, 3, 20, 16, 768, 64, 0.25D, 1);
	}

	private static final class SavedTower implements TerrainView {
		private final Map<BlockPos, Cell> cells = new HashMap<>();

		private SavedTower() {
			for (int x = 3; x <= 12; x++) {
				for (int y = 0; y <= 15; y++) {
					for (int z = 2; z <= 15; z++) {
						put(x, y, z, AIR);
					}
				}
			}
			for (int y : new int[]{2, 4}) {
				for (int x = 6; x <= 9; x++) {
					for (int z = 7; z <= 10; z++) {
						if (x == 6 || x == 9 || z == 7 || z == 10) {
							put(x, y, z, OAK);
						}
					}
				}
			}
			for (int x = 5; x <= 10; x++) {
				for (int z = 6; z <= 11; z++) {
					put(x, 6, z, OAK);
				}
			}
			for (int y : new int[]{7, 8}) {
				for (int x = 4; x <= 11; x++) {
					for (int z = 5; z <= 12; z++) {
						if (x == 4 || x == 11 || z == 5 || z == 12) {
							if (y == 7 && x == 7 && z == 12) { continue; }
							put(x, y, z, OAK);
						}
					}
				}
			}
			for (BlockPos support : new BlockPos[]{new BlockPos(8, 2, 11), new BlockPos(8, 3, 12),
					new BlockPos(8, 4, 12), new BlockPos(8, 4, 13), new BlockPos(8, 5, 14)}) {
				this.cells.put(support, COBBLE);
			}
			put(8, 5, 15, COBBLE);
		}

			private void put(int x, int y, int z, Cell cell) {
			this.cells.put(new BlockPos(x, y, z), cell);
		}

		@Override
		public Cell cell(BlockPos pos) {
			return this.cells.getOrDefault(pos, UNLOADED);
		}

		@Override
		public boolean occupied(BlockPos feetPos) {
			return false;
		}
	}

		private static final class LiveCleanTower implements TerrainView {
		private final Map<BlockPos, Cell> cells = new HashMap<>();

		private LiveCleanTower() {
			for (int x = 1; x <= 30; x++) {
				for (int y = 0; y <= 15; y++) {
					for (int z = 1; z <= 14; z++) {
						put(x, y, z, AIR);
					}
				}
			}
			for (int x = 1; x <= 30; x++) {
				for (int z = 1; z <= 14; z++) {
					put(x, 1, z, COBBLE);
				}
			}
			for (int y : new int[]{2, 4}) {
				for (int x = 6; x <= 9; x++) {
					for (int z = 7; z <= 10; z++) {
						if (x == 6 || x == 9 || z == 7 || z == 10) {
							put(x, y, z, OAK);
						}
					}
				}
			}
			for (int x = 5; x <= 10; x++) {
				for (int z = 6; z <= 10; z++) {
					put(x, 6, z, OAK);
				}
			}
			for (int y : new int[]{7, 8}) {
				for (int x = 5; x <= 10; x++) {
					put(x, y, 5, OAK);
					put(x, y, 11, OAK);
				}
				for (int z = 6; z <= 10; z++) {
					put(4, y, z, OAK);
					put(11, y, z, OAK);
				}
			}
		}

		private void apply(CrossedTerrainPlanner.TerrainAction action) {
			switch (action.type()) {
				case PLACE_BRIDGE, PLACE_STEP, PILLAR_UP -> this.cells.put(action.blockPos(), COBBLE);
				case BREAK -> this.cells.put(action.blockPos(), AIR);
				default -> { }
			}
		}

		private void put(int x, int y, int z, Cell cell) {
			this.cells.put(new BlockPos(x, y, z), cell);
		}

		@Override
		public Cell cell(BlockPos pos) {
			return this.cells.getOrDefault(pos, UNLOADED);
		}

			@Override
			public boolean occupied(BlockPos feetPos) {
				return false;
			}
		}

		private static final class DescendingBridge implements TerrainView {
			private final Map<BlockPos, Cell> cells = new HashMap<>();

			private DescendingBridge() {
				for (int x = 0; x <= 4; x++) {
					for (int y = 1; y <= 6; y++) {
						this.cells.put(new BlockPos(x, y, 0), AIR);
					}
				}
				this.cells.put(new BlockPos(0, 3, 0), COBBLE);
				this.cells.put(new BlockPos(1, 2, 0), COBBLE);
				this.cells.put(new BlockPos(2, 1, 0), COBBLE);
				this.cells.put(new BlockPos(3, 1, 0), AIR);
				this.cells.put(new BlockPos(4, 1, 0), COBBLE);
			}

			@Override
			public Cell cell(BlockPos pos) {
				return this.cells.getOrDefault(pos, UNLOADED);
			}

			@Override
			public boolean occupied(BlockPos feetPos) {
				return false;
			}
	}
}
