package com.branrod.crossednomad.entity;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import net.minecraft.util.math.random.Random;
import org.junit.jupiter.api.Test;

final class CrewSkillTest {
	private static final List<CrewSkill> FOLLOWERS = List.of(CrewSkill.RECRUIT, CrewSkill.REGULAR, CrewSkill.VETERAN);

	@Test
	void everyGradeIsAtLeastAsGoodAsTheOneBelowAndNoneExceedsTheLeader() {
		CrewSkill below = null;
		for (CrewSkill skill : List.of(CrewSkill.RECRUIT, CrewSkill.REGULAR, CrewSkill.VETERAN, CrewSkill.LEADER)) {
			if (below != null) {
				assertTrue(skill.healthFactor() >= below.healthFactor() && skill.damageFactor() > below.damageFactor());
				assertTrue(skill.attackIntervalTicks() < below.attackIntervalTicks());
				assertTrue(skill.pursuitFactor() > below.pursuitFactor());
				assertTrue(skill.parkourHops() >= below.parkourHops());
				assertTrue(skill.parkourReplanTicks() < below.parkourReplanTicks());
				assertTrue(skill.searchFactor() >= below.searchFactor() && skill.rangedFactor() < below.rangedFactor());
			}
			below = skill;
		}
	}

	@Test
	void nobodyGainsSpeedAndUnrankedKeepsTheOldNumbers() {
		for (CrewSkill skill : CrewSkill.values()) {
			assertTrue(skill.pursuitFactor() <= 1.0D, "the leader wins by keeping pace, not by a speed boost");
		}
		assertEquals(20, CrewSkill.UNRANKED.attackIntervalTicks());
		assertEquals(1.0D, CrewSkill.UNRANKED.damageFactor());
		assertEquals(10, CrewSkill.UNRANKED.parkourReplanTicks());
	}

	@Test
	void rollsOnlyFollowerGradesAndFavouredTraitsLeanUpward() {
		Random random = Random.create(42L);
		Map<CrewSkill, Integer> plain = new EnumMap<>(CrewSkill.class);
		Map<CrewSkill, Integer> favoured = new EnumMap<>(CrewSkill.class);
		for (int index = 0; index < 4000; index++) {
			plain.merge(CrewSkill.roll(random, false), 1, Integer::sum);
			favoured.merge(CrewSkill.roll(random, true), 1, Integer::sum);
		}
		assertTrue(FOLLOWERS.containsAll(plain.keySet()) && plain.size() == 3);
		assertTrue(favoured.get(CrewSkill.VETERAN) > plain.get(CrewSkill.VETERAN));
		assertTrue(favoured.get(CrewSkill.RECRUIT) < plain.get(CrewSkill.RECRUIT));
	}

	@Test
	void unknownSavedGradeFallsBackToUnranked() {
		assertEquals(CrewSkill.VETERAN, CrewSkill.read("VETERAN"));
		assertEquals(CrewSkill.UNRANKED, CrewSkill.read(""));
		assertEquals(CrewSkill.UNRANKED, CrewSkill.read("GOD"));
	}
}
