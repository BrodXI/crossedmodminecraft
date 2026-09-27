package com.branrod.crossednomad.entity.ai;

import static org.junit.jupiter.api.Assertions.assertEquals;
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

/** A protected deck whose underside is open ground; only an exterior pillar reaches it. */
final class CrossedOpenDeckPlannerTest {
	private static final Cell AIR = new Cell(true, true, false, true, false, false, BreakTier.NONE);
	private static final Cell STONE = new Cell(true, false, true, false, false, false, BreakTier.MEDIUM);
	private static final Cell PROTECTED = new Cell(true, false, true, false, false, false, BreakTier.NONE);
	private static final Cell UNLOADED = new Cell(false, false, false, false, false, true, BreakTier.NONE);
	private static final int FLOOR_Y = 8;
	private static final int DECK_Y = 12;
	private static final BlockPos TARGET = new BlockPos(11, DECK_Y + 1, 7);
	private static final BlockPos BELOW_TARGET = new BlockPos(11, FLOOR_Y + 1, 7);
	private static final BlockPos OUTSIDE = new BlockPos(2, FLOOR_Y + 1, 7);

	@Test
	void groundBelowADeepDeckHasAnExteriorPillarRoute() {
		assertExteriorPillarRoute(BELOW_TARGET);
	}

	@Test
	void groundOutsideADeepDeckHasAnExteriorPillarRoute() {
		assertExteriorPillarRoute(OUTSIDE);
	}

	@Test
	void replanFromExistingPillarTopDoesNotDropToGroundAndRestartTheClimb() {
		OpenDeck terrain = new OpenDeck();
		BlockPos start = new BlockPos(7, FLOOR_Y + 3, 7);
		terrain.put(7, FLOOR_Y + 1, 7, STONE);
		terrain.put(7, FLOOR_Y + 2, 7, STONE);

		TerrainPlan plan = CrossedTerrainPlanner.findExactMutationPlan(
				terrain, start, TARGET, capabilities(true), Set.of()).orElseThrow(
						() -> new AssertionError("an already-started exterior pillar lacks a continuation to the deck"));
		assertTrue(plan.reachesGoal(), "the existing pillar top must still have a complete continuation: " + plan);

		int firstMutation = -1;
		for (int i = 0; i < plan.actions().size(); i++) {
			if (plan.actions().get(i).modifiesWorld()) {
				firstMutation = i;
				break;
			}
		}
		assertTrue(firstMutation >= 0, "continuing the exterior climb must require another mutation: " + plan);
		for (int i = 0; i < firstMutation; i++) {
			assertTrue(plan.actions().get(i).standPos().getY() >= start.getY(),
					"a replan from an existing pillar top must not descend before continuing construction: " + plan);
		}
	}

	private static void assertExteriorPillarRoute(BlockPos start) {
		OpenDeck terrain = new OpenDeck();
		assertTrue(CrossedTerrainPlanner.findPlan(terrain, start, TARGET, capabilities(false))
				.filter(TerrainPlan::reachesGoal).isEmpty(),
				"the protected deck must deny every complete natural route");
		TerrainPlan plan = CrossedTerrainPlanner.findExactMutationPlan(
				terrain, start, TARGET, capabilities(true), Set.of()).orElseThrow(
						() -> new AssertionError("an open walkable deck edge lacks an exterior pillar route from " + start));
		assertTrue(plan.reachesGoal(), "the exterior pillar route must reach the deck: " + plan);
		ActionType first = plan.actions().stream().filter(action -> action.modifiesWorld())
				.findFirst().orElseThrow().type();
		assertTrue(first == ActionType.PILLAR_UP || first == ActionType.PLACE_STEP,
				"the first mutation must build vertical access beside the deck: " + plan);
		assertEquals(0, plan.breaks(), "the protected deck is never broken");
	}

	private static Capabilities capabilities(boolean construction) {
		return new Capabilities(construction, construction, construction, false, BreakTier.NONE, false,
				construction ? 16 : 0, 0, 3, 20, 16, 768, 64, 2.25D, 1);
	}

	private static final class OpenDeck implements TerrainView {
		private final Map<BlockPos, Cell> cells = new HashMap<>();

		private OpenDeck() {
			for (int x = 0; x <= 19; x++) {
				for (int y = 0; y <= 20; y++) {
					for (int z = 0; z <= 14; z++) {
						boolean wall = x == 0 || x == 19 || z == 0 || z == 14;
						put(x, y, z, wall ? PROTECTED : y <= FLOOR_Y ? STONE : AIR);
					}
				}
			}
			for (int x = 8; x <= 14; x++) {
				for (int z = 4; z <= 10; z++) {
					put(x, DECK_Y, z, PROTECTED);
				}
			}
			for (int x : new int[]{8, 14}) {
				for (int z : new int[]{4, 10}) {
					for (int y = FLOOR_Y + 1; y < DECK_Y; y++) {
						put(x, y, z, PROTECTED);
					}
				}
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
}
