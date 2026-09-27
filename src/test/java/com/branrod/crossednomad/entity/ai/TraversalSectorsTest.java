package com.branrod.crossednomad.entity.ai;

import static org.junit.jupiter.api.Assertions.*;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class TraversalSectorsTest {
	private final UUID first = UUID.randomUUID();
	private final UUID second = UUID.randomUUID();

	@Test void distinctMembersGetDistinctSectors() {
		TraversalSectors sectors = new TraversalSectors(200);
		assertTrue(sectors.claim(0, first, 0, id -> true));
		assertFalse(sectors.claim(0, second, 0, id -> true));
		assertTrue(sectors.claim(1, second, 0, id -> true));
		assertFalse(sectors.claim(2, first, 0, id -> true));
	}
	@Test void fixedCapacityRejectsOutOfRangeAndOverflow() {
		TraversalSectors sectors = new TraversalSectors(200);
		for (int i = 0; i < 8; i++) { assertTrue(sectors.claim(i, UUID.randomUUID(), 0, id -> true)); }
		assertFalse(sectors.claim(8, first, 0, id -> true));
		assertFalse(sectors.claim(-1, first, 0, id -> true));
		assertEquals(8, sectors.retained());
	}
	@Test void completedSectorCannotBeRecycled() {
		TraversalSectors sectors = new TraversalSectors(200);
		sectors.claim(0, first, 0, id -> true);
		sectors.release(first, true);
		assertEquals(0, sectors.retained());
		assertTrue(sectors.isCompleted(0));
		assertFalse(sectors.claim(0, second, 10, id -> true));
		assertTrue(sectors.claim(1, first, 10, id -> true));
		assertFalse(sectors.isCompleted(1));
	}
	@Test void removedMemberReleasesUnfinishedSector() {
		TraversalSectors sectors = new TraversalSectors(200);
		sectors.claim(0, first, 0, id -> true);
		assertTrue(sectors.claim(0, second, 1, id -> !id.equals(first)));
	}
	@Test void expiryIsNotExtendedByReads() {
		TraversalSectors sectors = new TraversalSectors(200);
		sectors.claim(0, first, 0, id -> true);
		assertTrue(sectors.owns(0, first, 39, id -> true));
		assertFalse(sectors.owns(0, first, 40, id -> true));
		assertTrue(sectors.claim(0, second, 40, id -> true));
	}
	@Test void absoluteDeadlineCannotBeRenewed() {
		TraversalSectors sectors = new TraversalSectors(20);
		assertTrue(sectors.claim(0, first, 19, id -> true));
		assertFalse(sectors.owns(0, first, 20, id -> true));
		assertFalse(sectors.claim(0, second, 20, id -> true));
		assertEquals(0, sectors.retained());
	}
	@Test void cancellationReleasesWithoutMarkingExplored() {
		TraversalSectors sectors = new TraversalSectors(200);
		sectors.claim(0, first, 0, id -> true);
		sectors.release(first, false);
		assertTrue(sectors.claim(0, second, 1, id -> true));
	}
}
