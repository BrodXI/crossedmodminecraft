package com.branrod.crossednomad.entity.ai;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

import com.branrod.crossednomad.entity.CrossedArchetype;

final class CrossedTraversalGuidanceTest {
	@Test
	void lastKnownSearchRingsPreserveArchetypeOuterRadius() {
		assertArrayEquals(new int[]{2, 8, 16}, CrossedTraversalGuidance.boundedSearchRadii(16));
		assertArrayEquals(new int[]{2, 9, 18}, CrossedTraversalGuidance.boundedSearchRadii(18));
		assertArrayEquals(new int[]{2, 5, 10}, CrossedTraversalGuidance.boundedSearchRadii(10));
		assertArrayEquals(new int[]{2, 8, 16, 2, 8}, new int[]{
				CrossedTraversalGuidance.boundedSearchSampleRadius(16, 0),
				CrossedTraversalGuidance.boundedSearchSampleRadius(16, 1),
				CrossedTraversalGuidance.boundedSearchSampleRadius(16, 2),
				CrossedTraversalGuidance.boundedSearchSampleRadius(16, 3),
				CrossedTraversalGuidance.boundedSearchSampleRadius(16, 4)
		});
		assertArrayEquals(new int[]{2, 9, 18, 2, 9}, new int[]{
				CrossedTraversalGuidance.boundedSearchSampleRadius(18, 0),
				CrossedTraversalGuidance.boundedSearchSampleRadius(18, 1),
				CrossedTraversalGuidance.boundedSearchSampleRadius(18, 2),
				CrossedTraversalGuidance.boundedSearchSampleRadius(18, 3),
				CrossedTraversalGuidance.boundedSearchSampleRadius(18, 4)
		});
		assertArrayEquals(new int[]{2, 5, 10, 2, 5}, new int[]{
				CrossedTraversalGuidance.boundedSearchSampleRadius(10, 0),
				CrossedTraversalGuidance.boundedSearchSampleRadius(10, 1),
				CrossedTraversalGuidance.boundedSearchSampleRadius(10, 2),
				CrossedTraversalGuidance.boundedSearchSampleRadius(10, 3),
				CrossedTraversalGuidance.boundedSearchSampleRadius(10, 4)
		});
	}

	@Test
	void lastKnownSearchProbeBudgetUsesEffectiveFailureTuningButStaysBounded() {
		assertEquals(5, CrossedTraversalGuidance.boundedCandidateLimit(
				CrossedArchetype.HUNTER, TraversalObjective.Kind.SEARCH, 5));
		assertEquals(8, CrossedTraversalGuidance.boundedCandidateLimit(
				CrossedArchetype.NAMED_CREW, TraversalObjective.Kind.SEARCH, 8));
		assertEquals(5, CrossedTraversalGuidance.boundedCandidateLimit(
				CrossedArchetype.PACK, TraversalObjective.Kind.SEARCH, 5));
		assertEquals(TraversalSectors.LIMIT, CrossedTraversalGuidance.boundedCandidateLimit(
				CrossedArchetype.NAMED_CREW, TraversalObjective.Kind.SEARCH, 99));
		assertEquals(3, CrossedTraversalGuidance.boundedCandidateLimit(
				CrossedArchetype.HUNTER, TraversalObjective.Kind.INVESTIGATION, 8));
	}
}
