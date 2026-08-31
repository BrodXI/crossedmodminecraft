package com.branrod.crossednomad.util;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

import com.branrod.crossednomad.util.CrossedBlockBreakHelper.BreakTier;

final class CrossedBlockBreakTierTest {
	@Test
	void aCapAdmitsEveryTierAtOrBelowIt() {
		assertEquals(BreakTier.WEAK, CrossedBlockBreakHelper.allows(BreakTier.WEAK, BreakTier.MEDIUM));
		assertEquals(BreakTier.MEDIUM, CrossedBlockBreakHelper.allows(BreakTier.MEDIUM, BreakTier.MEDIUM));
		assertEquals(BreakTier.STRONG, CrossedBlockBreakHelper.allows(BreakTier.STRONG, BreakTier.STRONG));
		assertEquals(BreakTier.MEDIUM, CrossedBlockBreakHelper.allows(BreakTier.MEDIUM, BreakTier.STRONG));
	}

	@Test
	void aCapRejectsEveryTierAboveIt() {
		assertEquals(BreakTier.NONE, CrossedBlockBreakHelper.allows(BreakTier.MEDIUM, BreakTier.WEAK));
		assertEquals(BreakTier.NONE, CrossedBlockBreakHelper.allows(BreakTier.STRONG, BreakTier.MEDIUM));
		assertEquals(BreakTier.NONE, CrossedBlockBreakHelper.allows(BreakTier.WEAK, BreakTier.NONE));
	}

	@Test
	void anUnclassifiedBlockIsNeverBreakable() {
		assertEquals(BreakTier.NONE, CrossedBlockBreakHelper.allows(BreakTier.NONE, BreakTier.STRONG));
		assertEquals(BreakTier.NONE, CrossedBlockBreakHelper.allows(BreakTier.STRONG, null));
	}
}
