package com.branrod.crossednomad.entity.ai;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

final class CrossedTraversalCrowdTest {
	@Test
	void passagePriorityDrainsFrontToBackThenUsesEntityIdAsATieBreaker() {
		assertTrue(CrossedTraversalGoal.shouldYieldPassage(10, 100.0D, 20, 25.0D, false));
		assertFalse(CrossedTraversalGoal.shouldYieldPassage(10, 25.0D, 20, 100.0D, false));
		assertTrue(CrossedTraversalGoal.shouldYieldPassage(20, 25.0D, 10, 25.0D, false));
		assertFalse(CrossedTraversalGoal.shouldYieldPassage(10, 25.0D, 20, 25.0D, false));
	}

	@Test
	void activeTerrainWorkerGetsPriorityRegardlessOfEntityId() {
		assertTrue(CrossedTraversalGoal.shouldYieldPassage(10, 25.0D, 20, 100.0D, true));
	}
}
