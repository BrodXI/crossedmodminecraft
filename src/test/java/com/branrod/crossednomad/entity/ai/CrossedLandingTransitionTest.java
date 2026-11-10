package com.branrod.crossednomad.entity.ai;

import static org.junit.jupiter.api.Assertions.assertEquals;
import org.junit.jupiter.api.Test;
import net.minecraft.util.math.BlockPos;

final class CrossedLandingTransitionTest {
	private static final BlockPos TARGET = new BlockPos(8, 12, 4);

	@Test
	void groundedExactLandingCanContinueNextPlannedEdge() {
		assertEquals(CrossedLandingTransition.Outcome.ADVANCE,
				CrossedLandingTransition.decide(TARGET, TARGET, true, true, 8.5D, 4.5D));
	}

	@Test
	void neighboringStandResolverCanRetainRouteOnlyFromRealNominalFootprint() {
		assertEquals(CrossedLandingTransition.Outcome.ADVANCE,
				CrossedLandingTransition.decide(TARGET, TARGET.east(), true, true, 8.95D, 4.5D),
				"FIRST WRONG TRANSITION: a support-overlap resolver must not discard a fully safe route whose"
						+ " actual body center is already over the planned stand");
		assertEquals(CrossedLandingTransition.Outcome.SAFE_REPLAN,
				CrossedLandingTransition.decide(TARGET, TARGET.east(), true, true, 9.15D, 4.5D),
				"FIRST WRONG TRANSITION: a genuine neighboring touchdown must not execute the next edge from a fake stand");
	}

	@Test
	void changedSupportFarFallAndAirborneContactNeverAdvanceOldRoute() {
		assertEquals(CrossedLandingTransition.Outcome.UNSAFE_ABORT,
				CrossedLandingTransition.decide(TARGET, TARGET, true, false, 8.5D, 4.5D));
		assertEquals(CrossedLandingTransition.Outcome.UNSAFE_ABORT,
				CrossedLandingTransition.decide(TARGET, TARGET.down(4), true, true, 8.5D, 4.5D));
		assertEquals(CrossedLandingTransition.Outcome.UNSAFE_ABORT,
				CrossedLandingTransition.decide(TARGET, TARGET, false, true, 8.5D, 4.5D));
	}
}
