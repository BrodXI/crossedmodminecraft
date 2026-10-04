package com.branrod.crossednomad.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import org.junit.jupiter.api.Test;

import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;

final class ParkourTerrainRevisionTest {
	private static final BlockPos MIN = new BlockPos(-4, 60, -4);
	private static final BlockPos MAX = new BlockPos(20, 72, 20);

	@Test
	void blockChangeInsideTheProbedRegionChangesItsRevision() {
		ParkourTerrainRevision.Sections sections = new ParkourTerrainRevision.Sections();
		sections.record(new BlockPos(40, 64, 40), 1L);
		long before = sections.revision(MIN, MAX);

		sections.record(new BlockPos(10, 66, 3), 2L);

		assertNotEquals(before, sections.revision(MIN, MAX),
				"a new leaf or bridge block where the failed search looked must invalidate that negative result");
	}

	@Test
	void blockChangeOutsideTheProbedRegionKeepsItsRevision() {
		ParkourTerrainRevision.Sections sections = new ParkourTerrainRevision.Sections();
		sections.record(new BlockPos(5, 64, 5), 3L);
		long before = sections.revision(MIN, MAX);

		sections.record(new BlockPos(5, 120, 5), 4L);
		sections.record(new BlockPos(70, 64, 5), 5L);

		assertEquals(before, sections.revision(MIN, MAX),
				"unrelated terrain elsewhere must not force a repeated bounded search");
	}

	@Test
	void unloadingAChangedChunkInvalidatesByEquality() {
		ParkourTerrainRevision.Sections sections = new ParkourTerrainRevision.Sections();
		sections.record(new BlockPos(3, 64, 3), 6L);
		long before = sections.revision(MIN, MAX);

		sections.forget(new ChunkPos(0, 0));

		assertNotEquals(before, sections.revision(MIN, MAX),
				"forgetting a chunk can only make a remembered revision differ, never silently match");
	}
}
