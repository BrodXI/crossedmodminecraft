package com.branrod.crossednomad.entity.ai;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.UUID;

import org.junit.jupiter.api.Test;

import net.minecraft.util.math.Vec3d;

final class CrossedPursuitStallWatchTest {
	private static final UUID PLAYER = UUID.fromString("00000000-0000-0000-0000-0000000000e1");
	private static final UUID OTHER = UUID.fromString("00000000-0000-0000-0000-0000000000e2");
	private static final Vec3d START = new Vec3d(3.5D, 2.0D, 7.5D);

	@Test
	void genuinelyImmobilePursuitGetsOneBoundedRecoveryRatherThanRepeatedReplans() {
		CrossedPursuitStallWatch watch = new CrossedPursuitStallWatch();
		for (int tick = 0; tick < 32; tick++) {
			assertFalse(watch.shouldRecover(PLAYER, START, tick, true), "turning and short pauses remain harmless");
		}
		assertTrue(watch.shouldRecover(PLAYER, START, 32L, true),
				"FIRST WRONG TRANSITION: a complete path cannot suppress recovery after physical movement stops");
		for (int tick = 33; tick < 72; tick++) {
			assertFalse(watch.shouldRecover(PLAYER, START, tick, true), "retry must be rate limited");
		}
		assertTrue(watch.shouldRecover(PLAYER, START, 72L, true), "persistent stalls get another bounded chance");
	}

	@Test
	void actualWalkingProgressResetsStallEvidence() {
		CrossedPursuitStallWatch watch = new CrossedPursuitStallWatch();
		assertFalse(watch.shouldRecover(PLAYER, START, 0L, true));
		for (int tick = 1; tick <= 90; tick++) {
			Vec3d advancing = START.add(tick * 0.06D, 0, 0);
			assertFalse(watch.shouldRecover(PLAYER, advancing, tick, true),
					"normal movement through a corridor must never trigger needless path replacement");
		}
	}

	@Test
	void targetChangeCombatArrivalAndInactiveRoutesDiscardOldStallEvidence() {
		CrossedPursuitStallWatch watch = new CrossedPursuitStallWatch();
		assertFalse(watch.shouldRecover(PLAYER, START, 0L, true));
		assertFalse(watch.shouldRecover(OTHER, START, 30L, true), "new target starts a new grace window");
		assertFalse(watch.shouldRecover(OTHER, START, 50L, false), "arrival or combat is not stalled navigation");
		assertFalse(watch.shouldRecover(OTHER, START, 70L, true), "renewed chase starts a fresh window");
		assertFalse(watch.shouldRecover(OTHER, START, 100L, true));
		assertTrue(watch.shouldRecover(OTHER, START, 102L, true));
		watch.clear();
		assertFalse(watch.shouldRecover(OTHER, START, 103L, true));
	}

	@Test
	void tinyCornerJitterDoesNotClaimRealTravel() {
		CrossedPursuitStallWatch watch = new CrossedPursuitStallWatch();
		for (int tick = 0; tick < 32; tick++) {
			Vec3d jitter = START.add(tick % 2 == 0 ? 0.06D : -0.06D, 0, 0);
			assertFalse(watch.shouldRecover(PLAYER, jitter, tick, true));
		}
		assertTrue(watch.shouldRecover(PLAYER, START, 32L, true),
				"sub-block oscillation around a wall must not reset immobility detection");
	}
}
