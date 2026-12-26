package com.branrod.crossednomad.entity;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Random;
import java.util.UUID;

import org.junit.jupiter.api.Test;

class BruteCrewTest {
	@Test
	void chanceDecidesHowManyCrewsHaveABrute() {
		Random random = new Random(7L);
		int brutes = 0;
		for (int i = 0; i < 20_000; i++) {
			UUID crew = new UUID(random.nextLong(), random.nextLong());
			assertFalse(BruteCrew.rolls(crew, 0.0D));
			assertTrue(BruteCrew.rolls(crew, 1.0D));
			brutes += BruteCrew.rolls(crew, 0.25D) ? 1 : 0;
		}
		assertEquals(0.25D, brutes / 20_000.0D, 0.02D);
	}
}
