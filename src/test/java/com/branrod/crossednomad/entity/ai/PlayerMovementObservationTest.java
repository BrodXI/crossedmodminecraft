package com.branrod.crossednomad.entity.ai;

import static org.junit.jupiter.api.Assertions.*;

import java.util.UUID;

import org.junit.jupiter.api.Test;

final class PlayerMovementObservationTest {
	private static final String OVERWORLD = "minecraft:overworld";

	@Test
	void witnessedOnlyAcrossContiguousVisibleFullFlight() {
		PlayerMovementObservation observer = new PlayerMovementObservation();
		UUID target = UUID.randomUUID();
		for (long tick = 10; tick <= 16; tick++) {
			observer.observe(target, OVERWORLD, tick, true);
		}
		assertTrue(observer.witnessed(target, OVERWORLD, 11, 15));
		assertFalse(observer.witnessed(target, OVERWORLD, 9, 15));
		assertFalse(observer.witnessed(target, OVERWORLD, 11, 17));
		assertFalse(observer.witnessed(UUID.randomUUID(), OVERWORLD, 11, 15));
		assertFalse(observer.witnessed(target, "minecraft:the_nether", 11, 15));
	}

	@Test
	void deniedIfObserverArrivesMidairOrAfterLanding() {
		UUID target = UUID.randomUUID();
		PlayerMovementObservation midair = new PlayerMovementObservation();
		midair.observe(target, OVERWORLD, 13, true);
		midair.observe(target, OVERWORLD, 14, true);
		assertFalse(midair.witnessed(target, OVERWORLD, 10, 14));

		PlayerMovementObservation late = new PlayerMovementObservation();
		late.observe(target, OVERWORLD, 20, true);
		assertFalse(late.witnessed(target, OVERWORLD, 10, 14));
	}

	@Test
	void lossOfSightTickGapAndTargetSwitchRevokeOldEvidence() {
		PlayerMovementObservation observer = new PlayerMovementObservation();
		UUID first = UUID.randomUUID();
		UUID second = UUID.randomUUID();
		for (long tick = 10; tick <= 13; tick++) {
			observer.observe(first, OVERWORLD, tick, true);
		}
		observer.observe(first, OVERWORLD, 14, false);
		observer.observe(first, OVERWORLD, 15, true);
		assertFalse(observer.witnessed(first, OVERWORLD, 10, 15));
		observer.observe(first, OVERWORLD, 17, true);
		assertFalse(observer.witnessed(first, OVERWORLD, 15, 17));
		observer.observe(second, OVERWORLD, 18, true);
		observer.observe(first, OVERWORLD, 19, true);
		assertFalse(observer.witnessed(first, OVERWORLD, 10, 13));
	}

	@Test
	void duplicationDoesNotAdvanceOrInvalidateWindowAndResetRevokes() {
		UUID target = UUID.randomUUID();
		PlayerMovementObservation observer = new PlayerMovementObservation();
		observer.observe(target, OVERWORLD, 20, true);
		observer.observe(target, OVERWORLD, 20, true);
		observer.observe(target, OVERWORLD, 21, true);
		assertTrue(observer.witnessed(target, OVERWORLD, 20, 21));
		assertEquals(21, observer.latestObservedTick());
		observer.reset();
		assertFalse(observer.witnessed(target, OVERWORLD, 20, 21));
	}

	@Test
	void samePlayerNewTargetGenerationNeverInheritsPreviouslyObservedJump() {
		UUID player = UUID.randomUUID();
		PlayerMovementObservation observation = new PlayerMovementObservation();
		for (int tick = 10; tick <= 13; tick++) {
			observation.observe(player, OVERWORLD, tick, true, 7L);
		}
		assertTrue(observation.witnessed(player, OVERWORLD, 10, 13));
		observation.observe(player, OVERWORLD, 14, true, 9L);
		assertFalse(observation.witnessed(player, OVERWORLD, 10, 13));
		assertFalse(observation.witnessed(player, OVERWORLD, 10, 14));
	}
}
