package com.branrod.crossednomad.entity.ai;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

final class CrossedMeleeAttackGoalTest {
	@Test
	void physicalProgressRequiresAccumulatedBodyMovement() {
		assertFalse(CrossedMeleeAttackGoal.hasPhysicalProgress(10.0D, 20.0D, 10.19D, 20.0D));
		assertTrue(CrossedMeleeAttackGoal.hasPhysicalProgress(10.0D, 20.0D, 10.21D, 20.0D));
		assertTrue(CrossedMeleeAttackGoal.hasPhysicalProgress(10.0D, 20.0D, 10.15D, 20.15D));
	}

	@Test
	void physicalProgressRejectsBackwardAndLateralCollisionOscillation() {
		assertTrue(CrossedMeleeAttackGoal.hasUsefulPhysicalProgress(
				10.0D, 20.0D, 10.21D, 20.0D, 30.0D, 20.0D));
		assertFalse(CrossedMeleeAttackGoal.hasUsefulPhysicalProgress(
				10.0D, 20.0D, 10.0D, 20.21D, 30.0D, 20.0D));
		assertFalse(CrossedMeleeAttackGoal.hasUsefulPhysicalProgress(
				10.0D, 20.0D, 9.79D, 20.0D, 30.0D, 20.0D));
		assertFalse(CrossedMeleeAttackGoal.hasUsefulPhysicalProgress(
				10.0D, 20.0D, 10.19D, 20.0D, 30.0D, 20.0D));
	}

	@Test
	void adjacentStepJumpIsBoundedToSafeGroundLevelHandoffs() {
		assertTrue(CrossedMeleeAttackGoal.shouldPulseAdjacentStepJump(true, 0.0D, 1.0D));
		assertFalse(CrossedMeleeAttackGoal.shouldPulseAdjacentStepJump(false, 0.0D, 1.0D));
		assertFalse(CrossedMeleeAttackGoal.shouldPulseAdjacentStepJump(true, 0.251D, 1.0D));
		assertFalse(CrossedMeleeAttackGoal.shouldPulseAdjacentStepJump(true, 0.0D, 0.64D));
		assertFalse(CrossedMeleeAttackGoal.shouldPulseAdjacentStepJump(true, 0.0D, 2.251D));
	}

	@Test
	void passagePriorityDrainsFrontToBackThenUsesEntityIdAsATieBreaker() {
		assertTrue(CrossedMeleeAttackGoal.shouldYieldPassage(10, 100.0D, 20, 25.0D, false));
		assertFalse(CrossedMeleeAttackGoal.shouldYieldPassage(10, 25.0D, 20, 100.0D, false));
		assertTrue(CrossedMeleeAttackGoal.shouldYieldPassage(20, 25.0D, 10, 25.0D, false));
		assertFalse(CrossedMeleeAttackGoal.shouldYieldPassage(10, 25.0D, 20, 25.0D, false));
	}

	@Test
	void activeTerrainWorkerGetsPriorityRegardlessOfEntityId() {
		assertTrue(CrossedMeleeAttackGoal.shouldYieldPassage(10, 25.0D, 20, 100.0D, true));
	}

	@Test
	void constrictedNoProgressSeeksRightOfWayWithoutWallCollisionEvidence() {
		assertTrue(CrossedMeleeAttackGoal.shouldSeekCrowdPassageBlocker(
				true,
				false,
				true,
				10,
				100L,
				100L));
		assertFalse(CrossedMeleeAttackGoal.shouldSeekCrowdPassageBlocker(
				true,
				false,
				false,
				100,
				100L,
				0L));
		assertFalse(CrossedMeleeAttackGoal.shouldSeekCrowdPassageBlocker(
				true,
				false,
				true,
				9,
				100L,
				0L));
	}

	@Test
	void crowdYieldAcceptsOnlyAChaseableTargetInTheSameWorld() {
		assertTrue(CrossedMeleeAttackGoal.isCrowdYieldTargetValid(true, false, true, false, false));
		assertFalse(CrossedMeleeAttackGoal.isCrowdYieldTargetValid(false, false, true, false, false));
		assertFalse(CrossedMeleeAttackGoal.isCrowdYieldTargetValid(true, true, true, false, false));
		assertFalse(CrossedMeleeAttackGoal.isCrowdYieldTargetValid(true, false, false, false, false));
	}

	@Test
	void crowdYieldEndsForSpectatorOrCreativePlayers() {
		assertFalse(CrossedMeleeAttackGoal.isCrowdYieldTargetValid(true, false, true, true, false));
		assertFalse(CrossedMeleeAttackGoal.isCrowdYieldTargetValid(true, false, true, false, true));
	}

	@Test
	void stalledUnsafeChaseExplicitlyHandsControlToTerrainAccess() {
		assertTrue(CrossedMeleeAttackGoal.shouldRequestTerrainHandoff(
				true, true, false, false, 24));
		assertFalse(CrossedMeleeAttackGoal.shouldRequestTerrainHandoff(
				true, true, false, false, 23));
		assertFalse(CrossedMeleeAttackGoal.shouldRequestTerrainHandoff(
				false, true, false, false, 24));
		assertFalse(CrossedMeleeAttackGoal.shouldRequestTerrainHandoff(
				true, true, true, false, 24));
		assertFalse(CrossedMeleeAttackGoal.shouldRequestTerrainHandoff(
				true, true, false, true, 100));
	}
}
