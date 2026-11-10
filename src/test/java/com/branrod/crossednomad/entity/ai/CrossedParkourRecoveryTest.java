package com.branrod.crossednomad.entity.ai;

import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;
import net.minecraft.util.math.BlockPos;

final class CrossedParkourRecoveryTest {
	private static BlockPos p(int x) { return new BlockPos(x, 8, 0); }

	@Test
	void phase4CRemembersMultipleDistinctFailedHopsWithoutAlternatingThem() {
		CrossedParkourRecovery memory = new CrossedParkourRecovery();
		memory.note(p(0), p(3), 100, 99L);
		memory.note(p(0), p(-3), 101, 99L);
		assertTrue(memory.rejects(p(0), p(3), 102, 99L));
		assertTrue(memory.rejects(p(0), p(-3), 102, 99L),
				"FIRST WRONG TRANSITION: trying a second unsafe landing must not forget the first failed hop");
		assertFalse(memory.rejects(p(0), p(4), 102, 99L),
				"a third genuinely distinct safe route remains eligible");
	}

	@Test
	void phase4CTerrainRepairReenablesOnlyTheAffectedPhysicalJump() {
		CrossedParkourRecovery memory = new CrossedParkourRecovery();
		memory.note(p(0), p(3), 100, 99L);
		memory.note(p(0), p(-3), 101, 29L);
		assertFalse(memory.rejects(p(0), p(3), 102, 100L),
				"FIRST WRONG TRANSITION: removing/replacing a relevant block must invalidate its stale failure record");
		assertTrue(memory.rejects(p(0), p(-3), 102, 29L));
		assertEquals(1, memory.size(102));
	}

	@Test
	void phase4CMemoryIsBoundedExpiresAndNeverBlocksARepairedRouteForever() {
		CrossedParkourRecovery memory = new CrossedParkourRecovery();
		for (int i = 0; i < 12; i++) {
			memory.note(p(i), p(i + 3), 100L + i, 7L);
		}
		assertEquals(CrossedParkourRecovery.MAX_FAILURES, memory.size(112));
		assertFalse(memory.rejects(p(0), p(3), 112, 7L),
				"oldest failure is evicted from a fixed-size bounded cache");
		assertEquals(0, memory.size(200));
	}
}
