package com.branrod.crossednomad.entity.ai;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import org.junit.jupiter.api.Test;

import com.branrod.crossednomad.entity.CrossedArchetype;
import com.branrod.crossednomad.entity.CrossedIntelligenceCapabilities;
import com.branrod.crossednomad.entity.ai.CrossedTerrainPlanner.ActionType;
import com.branrod.crossednomad.entity.ai.CrossedTerrainPlanner.Capabilities;
import com.branrod.crossednomad.entity.ai.CrossedTerrainPlanner.Cell;
import com.branrod.crossednomad.entity.ai.CrossedTerrainPlanner.TerrainPlan;
import com.branrod.crossednomad.entity.ai.CrossedTerrainPlanner.TerrainView;
import com.branrod.crossednomad.util.CrossedBlockBreakHelper.BreakTier;

import net.minecraft.util.math.BlockPos;

final class CrossedTierFallPlannerTest {
	private static final Cell AIR = new Cell(true, true, false, true, false, false, BreakTier.NONE);
	private static final Cell FLOOR = new Cell(true, false, true, false, false, false, BreakTier.NONE);
	private static final Cell UNLOADED = new Cell(false, false, false, false, false, true, BreakTier.NONE);
	private static final BlockPos SOURCE = new BlockPos(0, 10, 0);
	private static final BlockPos ENTRY = new BlockPos(1, 10, 0);
	private static final BlockPos LANDING = new BlockPos(1, 2, 0);
	private static final BlockPos OBJECTIVE = new BlockPos(2, 2, 0);

	@Test
	void eightBlockNaturalDropIsAvailableOnlyToRecklessArchetypes() {
		Shaft terrain = new Shaft();
		for (CrossedArchetype archetype : CrossedArchetype.values()) {
			Optional<TerrainPlan> result = CrossedTerrainPlanner.findPlan(
					terrain, SOURCE, OBJECTIVE, capabilities(archetype, false));
			if (archetype == CrossedArchetype.SCATTERED || archetype == CrossedArchetype.PACK) {
				assertTrue(result.isPresent(), () -> archetype + " should find a complete physical drop");
				TerrainPlan plan = result.orElseThrow();
				assertEquals(1, plan.actions().size());
				assertEquals(ActionType.DROP_DOWN, plan.actions().get(0).type());
				assertEquals(SOURCE, plan.actions().get(0).sourcePos());
				assertEquals(ENTRY, plan.actions().get(0).blockPos());
				assertEquals(LANDING, plan.actions().get(0).standPos());
				assertEquals(0, plan.placements());
				assertEquals(0, plan.breaks());
			} else {
				assertTrue(result.isEmpty(), () -> archetype + " must reject an eight-block fall");
			}
		}
		assertTrue(terrain.validatedPhysicalChutes > 0, "the test must exercise a swept fall corridor");
	}

	@Test
	void existingNaturalDropOutranksEvenAvailableConstruction() {
		Shaft terrain = new Shaft();
		TerrainPlan plan = CrossedTerrainPlanner.findPlan(
				terrain, SOURCE, OBJECTIVE, capabilities(CrossedArchetype.PACK, true)).orElseThrow();
		assertTrue(plan.reachesGoal());
		assertEquals(ActionType.DROP_DOWN, plan.actions().get(0).type());
		assertEquals(0, plan.placements());
		assertTrue(plan.actions().stream().noneMatch(CrossedTerrainPlanner.TerrainAction::modifiesWorld));
	}

	@Test
	void recklessFallStillRequiresLoadedUnobstructedChuteAndEnabledGlobalDrop() {
		Shaft blocked = new Shaft();
		blocked.put(ENTRY.down(3), FLOOR);
		assertTrue(CrossedTerrainPlanner.findPlan(
				blocked, SOURCE, OBJECTIVE, capabilities(CrossedArchetype.SCATTERED, false)).isEmpty());

		Shaft unloaded = new Shaft();
		unloaded.cells.remove(ENTRY.down(3));
		assertTrue(CrossedTerrainPlanner.findPlan(
				unloaded, SOURCE, OBJECTIVE, capabilities(CrossedArchetype.PACK, false)).isEmpty());

		Shaft disabled = new Shaft();
		assertFalse(CrossedTerrainPlanner.findPlan(
				disabled, SOURCE, OBJECTIVE, capabilities(CrossedArchetype.SCATTERED, false, 0)).isPresent());
	}

	private static Capabilities capabilities(CrossedArchetype archetype, boolean canBuild) {
		return capabilities(archetype, canBuild, 3);
	}

	private static Capabilities capabilities(CrossedArchetype archetype, boolean canBuild, int globalDrop) {
		int drop = CrossedIntelligenceCapabilities.forArchetype(archetype).maxSafeDrop(globalDrop, 16);
		return new Capabilities(canBuild, canBuild, false, false, BreakTier.NONE, false,
				canBuild ? 4 : 0, 0, drop, 3, 16, 768, 24, 2.25D, 1);
	}

	/** Two grounded stands with an actual eight-block loaded, empty vertical corridor. */
	private static final class Shaft implements TerrainView {
		private final Map<BlockPos, Cell> cells = new HashMap<>();
		private int validatedPhysicalChutes;

		private Shaft() {
			put(SOURCE.down(), FLOOR);
			for (int y = SOURCE.getY(); y <= SOURCE.getY() + 2; y++) {
				put(new BlockPos(0, y, 0), AIR);
			}
			put(LANDING.down(), FLOOR);
			for (int y = LANDING.getY(); y <= SOURCE.getY() + 1; y++) {
				put(new BlockPos(1, y, 0), AIR);
			}
			put(OBJECTIVE.down(), FLOOR);
			put(OBJECTIVE, AIR);
			put(OBJECTIVE.up(), AIR);
			put(OBJECTIVE.up(2), AIR);
		}

		private void put(BlockPos pos, Cell cell) {
			this.cells.put(pos.toImmutable(), cell);
		}

		@Override
		public Cell cell(BlockPos pos) {
			return this.cells.getOrDefault(pos, UNLOADED);
		}

		@Override
		public boolean occupied(BlockPos feetPos) {
			return false;
		}

		@Override
		public boolean dropBodyClear(BlockPos source, BlockPos landing,
				Set<Long> placed, Set<Long> broken, Set<Long> opened, int maximumSafeDrop) {
			this.validatedPhysicalChutes++;
			if (!SOURCE.equals(source) || !LANDING.equals(landing)
					|| source.getY() - landing.getY() > maximumSafeDrop
					|| !cell(landing.down()).solid()) {
				return false;
			}
			for (int y = landing.getY(); y <= source.getY() + 1; y++) {
				Cell swept = cell(new BlockPos(landing.getX(), y, landing.getZ()));
				if (!swept.loaded() || !swept.passable() || swept.hazardous()) {
					return false;
				}
			}
			return true;
		}
	}
}
