package com.branrod.crossednomad.settlement;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import com.branrod.crossednomad.camp.CampPlan;
import com.branrod.crossednomad.config.CrossedNomadConfig;
import com.branrod.crossednomad.entity.CrossedArchetype;

final class SettlementTest {
	@Test
	void whoLeadsThemDecidesHowTheyLive() {
		assertSame(Settlement.ENCAMPMENT, Settlement.of(CrossedArchetype.SCATTERED, false));
		assertSame(Settlement.ENCAMPMENT, Settlement.of(CrossedArchetype.PACK, false));
		assertSame(Settlement.BASE, Settlement.of(CrossedArchetype.HUNTER, false));
		assertSame(Settlement.BASE, Settlement.of(CrossedArchetype.NAMED_CREW, false));
		assertSame(Settlement.STRONGHOLD, Settlement.of(CrossedArchetype.NAMED_CREW, true));
	}

	@Test
	void theMiddleTierIsWhatItAlwaysWas() {
		CrossedNomadConfig.Camps settings = new CrossedNomadConfig.Camps();
		SettlementKind base = Settlement.BASE.kind();
		for (int size = 1; size < 20; size++) { assertEquals(size >= settings.minGroupSize && size <= settings.maxGroupSize, base.settles(size, CrossedArchetype.HUNTER, settings)); }
		for (int seed = 0; seed < 100; seed++) { assertEquals(CampPlan.home(seed, 9).writeNbt(), base.home(seed, 9, CrossedArchetype.HUNTER).writeNbt()); }
	}

	@Test
	void everyKindBuildsSomethingThatCanBeSavedAndRead() {
		for (Settlement settlement : Settlement.values()) {
			for (CrossedArchetype leader : CrossedArchetype.values()) {
				for (int seed = 0; seed < 40; seed++) {
					for (int size = 2; size <= 16; size += 7) {
						CampPlan plan = settlement.kind().home(seed * 7919, size, leader);
						assertNotNull(plan.blueprint().fire(), settlement + " " + seed);
						assertEquals(plan.steps(), CampPlan.fromNbt(plan.writeNbt()).steps());
						assertTrue(settlement.kind().whole(seed * 7919, size, leader).total() >= plan.total() - 1.0E-9D);
					}
				}
			}
		}
	}

	/** On a slope they use what they have for it, and come back to their own design. */
	@Test
	void otherGroundOtherDesignAndBack() {
		CampPlan plan = CampPlan.home(5, 9);
		assertTrue(plan.hides());
		CampPlan hidden = plan.in(CampPlan.Shape.HILLSIDE);
		assertEquals("hillside_hideout", hidden.design());
		assertEquals("raider_camp", hidden.in(CampPlan.Shape.OPEN).design());
		CampPlan post = CampPlan.whole("scout_post", 3);
		assertSame(post, post.in(CampPlan.Shape.HILLSIDE), "nothing to hide in");
	}
}
