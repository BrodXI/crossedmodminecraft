package com.branrod.crossednomad.entity.ai;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import com.branrod.crossednomad.cohesion.CohesionState;
import com.branrod.crossednomad.entity.CrewRole;

import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

final class CrossedTraversalParityTest {
	@Test
	void namedFormationKeepsLegacyRoleSpacingAndStrainedMultiplier() {
		assertEquals(64.0D, CrossedObjectiveProviders.namedFormationStartDistanceSquared(
				CrewRole.GUARD, CohesionState.ORGANIZED));
		assertEquals(196.0D, CrossedObjectiveProviders.namedFormationStartDistanceSquared(
				CrewRole.BREACHER, CohesionState.ORGANIZED));
		assertEquals(484.0D, CrossedObjectiveProviders.namedFormationStartDistanceSquared(
				CrewRole.SCOUT, CohesionState.ORGANIZED));
		assertEquals(36.0D, CrossedObjectiveProviders.namedFormationStopDistanceSquared(
				CrewRole.GUARD, CohesionState.ORGANIZED));
		assertEquals(64.0D * 1.70D, CrossedObjectiveProviders.namedFormationStartDistanceSquared(
				CrewRole.GUARD, CohesionState.STRAINED));
		assertEquals(1024.0D * 3.0D, CrossedObjectiveProviders.namedIdleFormationStartDistanceSquared(
				CrewRole.GUARD, CohesionState.CHAOTIC));
	}

	@Test
	void namedHardReturnReleaseMatchesLegacyBranchSpecificContinuation() {
		assertEquals(1024.0D * 1.70D, CrossedObjectiveProviders.namedRejoinArrivalDistanceSquared(
				CrewRole.GUARD, CohesionState.STRAINED, true, false));
		assertEquals(1024.0D * 3.0D, CrossedObjectiveProviders.namedRejoinArrivalDistanceSquared(
				CrewRole.GUARD, CohesionState.CHAOTIC, false, false));
		assertEquals(576.0D * 3.0D, CrossedObjectiveProviders.namedRejoinArrivalDistanceSquared(
				CrewRole.GUARD, CohesionState.CHAOTIC, false, true));
		assertEquals(1024.0D, CrossedObjectiveProviders.namedRejoinArrivalDistanceSquared(
				CrewRole.GUARD, CohesionState.ORGANIZED, true, true),
				"legacy checks the live-player hard return before operation travel");
		assertEquals(36.0D, CrossedObjectiveProviders.namedRejoinArrivalDistanceSquared(
				CrewRole.GUARD, CohesionState.ORGANIZED, false, false));
	}

	@Test
	void genericChaoticFollowerUsesLegacyHardReturnBoundary() {
		assertEquals(100.0D, CrossedObjectiveProviders.genericRejoinStartDistanceSquared(CohesionState.ORGANIZED));
		assertEquals(175.0D, CrossedObjectiveProviders.genericRejoinStartDistanceSquared(CohesionState.STRAINED));
		assertEquals(1600.0D, CrossedObjectiveProviders.genericRejoinStartDistanceSquared(CohesionState.CHAOTIC));
		assertEquals(1600.0D, CrossedObjectiveProviders.genericRejoinDistanceSquared(CohesionState.CHAOTIC));
	}

	@Test
	void v2CrowdYieldRequiresBoundedStallAndRetryWindow() {
		assertFalse(CrossedTraversalGoal.shouldSeekCrowdPassageBlocker(true, 9, 100L, 0L));
		assertFalse(CrossedTraversalGoal.shouldSeekCrowdPassageBlocker(false, 10, 100L, 0L));
		assertFalse(CrossedTraversalGoal.shouldSeekCrowdPassageBlocker(true, 10, 99L, 100L));
		assertTrue(CrossedTraversalGoal.shouldSeekCrowdPassageBlocker(true, 10, 100L, 100L));
	}

	@Test
	void villageAdvisoryTargetParticipatesInObjectiveInvalidation() {
		TraversalObjective first = new TraversalObjective(TraversalObjective.Kind.VILLAGE_DISRUPTION,
				null, World.OVERWORLD, BlockPos.ORIGIN, null, 1.0D, 0.64D, false, new BlockPos(1, 0, 0));
		TraversalObjective changedAction = new TraversalObjective(TraversalObjective.Kind.VILLAGE_DISRUPTION,
				null, World.OVERWORLD, BlockPos.ORIGIN, null, 1.0D, 0.64D, false, new BlockPos(0, 0, 1));
		assertFalse(first.sameDestination(changedAction));
	}
}
