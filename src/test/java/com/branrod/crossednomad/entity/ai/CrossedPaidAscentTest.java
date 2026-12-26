package com.branrod.crossednomad.entity.ai;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.UUID;

import org.junit.jupiter.api.Test;

import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.World;

class CrossedPaidAscentTest {
	private static TraversalObjective pursuit(UUID token, BlockPos at) {
		return new TraversalObjective(TraversalObjective.Kind.PURSUIT, token, World.OVERWORLD, at, null, 1.0D, 4.0D, false);
	}

	@Test
	void ownRecentSupportHoldsOnlyForTheSameObjectiveAndBoundedTime() {
		UUID token = UUID.randomUUID();
		TraversalObjective chase = pursuit(token, new BlockPos(16, 9, 7));
		CrossedPaidAscent ascent = new CrossedPaidAscent();
		BlockPos support = new BlockPos(17, 3, 3);
		ascent.recordSupport(support, chase, 100L);
		assertTrue(ascent.holds(support, chase, 150L), "own paid step is real ascent progress");
		assertFalse(ascent.holds(support.east(), chase, 150L), "someone else's or natural ground never holds");
		assertFalse(ascent.holds(support, pursuit(UUID.randomUUID(), new BlockPos(16, 9, 7)), 150L),
				"a different pursuit never inherits the hold");
		assertFalse(ascent.holds(support, chase, 100L + CrossedPaidAscent.HOLD_TICKS + 1L),
				"without new construction the hold expires and ordinary pursuit resumes");
		assertFalse(ascent.holds(support, chase, 99L), "time running backwards is never trusted");
	}

	@Test
	void changingObjectiveForgetsEarlierSupportsAndMemoryIsBounded() {
		CrossedPaidAscent ascent = new CrossedPaidAscent();
		TraversalObjective first = pursuit(UUID.randomUUID(), new BlockPos(0, 9, 0));
		TraversalObjective second = pursuit(UUID.randomUUID(), new BlockPos(0, 9, 0));
		ascent.recordSupport(new BlockPos(1, 2, 1), first, 10L);
		ascent.recordSupport(new BlockPos(2, 3, 1), second, 11L);
		assertFalse(ascent.holds(new BlockPos(1, 2, 1), second, 12L));
		assertTrue(ascent.holds(new BlockPos(2, 3, 1), second, 12L));
		for (int i = 0; i < CrossedPaidAscent.MAX_SUPPORTS + 4; i++) {
			ascent.recordSupport(new BlockPos(i, 40, 0), second, 20L + i);
		}
		assertTrue(ascent.holds(new BlockPos(CrossedPaidAscent.MAX_SUPPORTS + 3, 40, 0), second, 50L));
		assertFalse(ascent.holds(new BlockPos(0, 40, 0), second, 50L), "oldest supports roll off a fixed ring");
	}

	@Test
	void stairSidesAreOrderedByLateralProgressTowardTheRunner() {
		Direction[] east = CrossedTerrainPlanner.sidesByLateralProgress(5L, 0L);
		assertTrue(east[0] == Direction.EAST && east[3] == Direction.WEST);
		Direction[] north = CrossedTerrainPlanner.sidesByLateralProgress(0L, -3L);
		assertTrue(north[0] == Direction.NORTH && north[3] == Direction.SOUTH);
		assertArrayEquals(CrossedTerrainPlanner.sidesByLateralProgress(0L, 0L),
				CrossedTerrainPlanner.sidesByLateralProgress(0L, 0L), "deterministic when level");
	}
}
