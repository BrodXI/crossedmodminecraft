package com.branrod.crossednomad.entity.ai;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

final class VillageDisruptionCooldownTest {
	@Test
	void successfulDisruptionRestartsLegacyNinetyTickScanCooldownFromCompletion() {
		assertEquals(1090L, CrossedObjectiveProviders.villageDisruptionScanDeadline(1000L));
	}
}
