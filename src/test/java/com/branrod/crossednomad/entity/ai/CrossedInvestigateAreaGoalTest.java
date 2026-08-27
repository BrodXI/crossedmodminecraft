package com.branrod.crossednomad.entity.ai;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.api.Test;

import net.minecraft.util.math.BlockPos;

final class CrossedInvestigateAreaGoalTest {
	@Test
	void resolvedGroundRemainsPreferred() {
		BlockPos exact = new BlockPos(10, 64, 10);
		BlockPos ground = new BlockPos(9, 67, 10);

		assertEquals(
				ground,
				CrossedInvestigateAreaGoal.selectLoadedInvestigationTarget(exact, ground, true));
	}

	@Test
	void loadedEnclosedObjectiveSurvivesForTerrainAccess() {
		BlockPos exact = new BlockPos(10, 64, 10);

		assertEquals(
				exact,
				CrossedInvestigateAreaGoal.selectLoadedInvestigationTarget(exact, null, true));
	}

	@Test
	void unloadedObjectiveIsNotRetained() {
		BlockPos exact = new BlockPos(10, 64, 10);

		assertNull(CrossedInvestigateAreaGoal.selectLoadedInvestigationTarget(exact, null, false));
		assertNull(CrossedInvestigateAreaGoal.selectLoadedInvestigationTarget(null, null, true));
	}

	@Test
	void firstInactiveHandoffAfterTerrainReportsButNeverClearsTheObjective() {
		assertEquals(
				CrossedInvestigateAreaGoal.TravelWatchdogDecision.REPORT_STALLED,
				CrossedInvestigateAreaGoal.travelWatchdogDecision(
						false, 11, 1201L, 2041L, 0L));
		assertEquals(
				CrossedInvestigateAreaGoal.TravelWatchdogDecision.CONTINUE,
				CrossedInvestigateAreaGoal.travelWatchdogDecision(
						false, 11, 1201L, 2041L, 2200L));
	}

	@Test
	void validProgressOrArrivalStillDisarmsThePathWatchdog() {
		assertEquals(
				CrossedInvestigateAreaGoal.TravelWatchdogDecision.CONTINUE,
				CrossedInvestigateAreaGoal.travelWatchdogDecision(
						false, 10, 1200L, 5000L, 0L));
		assertEquals(
				CrossedInvestigateAreaGoal.TravelWatchdogDecision.CONTINUE,
				CrossedInvestigateAreaGoal.travelWatchdogDecision(
						true, 99, 9999L, 5000L, 0L));
	}
}
