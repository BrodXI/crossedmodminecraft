package com.branrod.crossednomad.pressure;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.LinkedList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import net.minecraft.world.Difficulty;
import net.minecraft.util.math.BlockPos;

final class VillagerConversionManagerTest {
	@Test
	void allowsDueConversionUnderOrdinaryMobSpawningRules() {
		assertFalse(VillagerConversionManager.shouldDiscardPendingConversion(
				200L,
				1200L,
				Difficulty.NORMAL,
				true));
	}

	@Test
	void discardsPendingConversionInPeaceful() {
		assertTrue(VillagerConversionManager.shouldDiscardPendingConversion(
				200L,
				1200L,
				Difficulty.PEACEFUL,
				true));
	}

	@Test
	void discardsPendingConversionWhenMobSpawningIsDisabled() {
		assertTrue(VillagerConversionManager.shouldDiscardPendingConversion(
				200L,
				1200L,
				Difficulty.HARD,
				false));
	}

	@Test
	void keepsExactExpiryTickButDiscardsAfterIt() {
		assertFalse(VillagerConversionManager.shouldDiscardPendingConversion(
				1200L,
				1200L,
				Difficulty.EASY,
				true));
		assertTrue(VillagerConversionManager.shouldDiscardPendingConversion(
				1201L,
				1200L,
				Difficulty.EASY,
				true));
	}

	@Test
	void deduplicatesOneVillagerAcrossRepeatedSchedulingOrNbtEntries() {
		List<VillagerConversionManager.PendingConversion> pending = new LinkedList<>();
		UUID villagerUuid = UUID.randomUUID();
		var first = new VillagerConversionManager.PendingConversion(
				"minecraft:overworld",
				villagerUuid,
				new BlockPos(1, 64, 1),
				100L,
				1200L);
		var duplicate = new VillagerConversionManager.PendingConversion(
				"minecraft:the_nether",
				villagerUuid,
				new BlockPos(9, 70, 9),
				200L,
				1300L);

		assertTrue(VillagerConversionManager.addPendingIfAbsent(pending, first));
		assertFalse(VillagerConversionManager.addPendingIfAbsent(pending, duplicate));
		assertTrue(pending.size() == 1);
		assertTrue(pending.getFirst() == first);
	}

	@Test
	void retainsDistinctVillagerConversions() {
		List<VillagerConversionManager.PendingConversion> pending = new LinkedList<>();
		var first = new VillagerConversionManager.PendingConversion(
				"minecraft:overworld",
				UUID.randomUUID(),
				BlockPos.ORIGIN,
				100L,
				1200L);
		var second = new VillagerConversionManager.PendingConversion(
				"minecraft:overworld",
				UUID.randomUUID(),
				BlockPos.ORIGIN.east(),
				110L,
				1210L);

		assertTrue(VillagerConversionManager.addPendingIfAbsent(pending, first));
		assertTrue(VillagerConversionManager.addPendingIfAbsent(pending, second));
		assertTrue(pending.size() == 2);
	}

	@Test
	void failedSpawnRetriesBackOffExponentiallyAndCap() {
		assertEquals(20, VillagerConversionManager.retryDelayTicks(1));
		assertEquals(40, VillagerConversionManager.retryDelayTicks(2));
		assertEquals(80, VillagerConversionManager.retryDelayTicks(3));
		assertEquals(160, VillagerConversionManager.retryDelayTicks(4));
		assertEquals(160, VillagerConversionManager.retryDelayTicks(5));
		assertEquals(160, VillagerConversionManager.retryDelayTicks(20));
		assertFalse(VillagerConversionManager.shouldAbandonAfterFailedAttempt(4, 900L, 1200L));
		assertTrue(VillagerConversionManager.shouldAbandonAfterFailedAttempt(5, 900L, 1200L));
		assertTrue(VillagerConversionManager.shouldAbandonAfterFailedAttempt(2, 1201L, 1200L));
	}

	@Test
	void rejectsPersistedSchedulesThatCanNeverReachTheBoundedConversionWindow() {
		assertFalse(VillagerConversionManager.hasInvalidPendingSchedule(0L, 200L, 1200L));
		assertTrue(VillagerConversionManager.hasInvalidPendingSchedule(1201L, 200L, 1200L),
				"expired work must be removed even when a persisted convert-at tick is malformed");
		assertTrue(VillagerConversionManager.hasInvalidPendingSchedule(0L, 1300L, 1400L),
				"persisted future work cannot outlive the manager's maximum pending lifetime");
		assertTrue(VillagerConversionManager.hasInvalidPendingSchedule(0L, 1000L, 900L),
				"a conversion cannot be scheduled after its own expiry");
		assertTrue(VillagerConversionManager.hasInvalidPendingSchedule(0L, Long.MAX_VALUE, Long.MAX_VALUE),
				"corrupt maximum deadlines cannot create an immortal pending conversion");
	}

	@Test
	void retryStateAdvancesAndPersistsWithoutBreakingLegacyNbt() {
		UUID villagerUuid = UUID.randomUUID();
		var original = new VillagerConversionManager.PendingConversion(
				"minecraft:overworld",
				villagerUuid,
				new BlockPos(4, 64, 9),
				200L,
				1200L);
		var retried = original.afterFailedAttempt(240L, 2);

		assertEquals(240L, retried.convertAtTick());
		assertEquals(2, retried.failedAttempts());
		assertEquals(retried, VillagerConversionManager.PendingConversion.fromNbt(retried.writeNbt()));

		var legacyNbt = original.writeNbt();
		legacyNbt.remove("ExpiresAt");
		legacyNbt.remove("FailedAttempts");
		var restoredLegacy = VillagerConversionManager.PendingConversion.fromNbt(legacyNbt);
		assertEquals(0, restoredLegacy.failedAttempts());
		assertEquals(villagerUuid, restoredLegacy.villagerUuid());
		assertEquals(1200L, restoredLegacy.expiresAtTick(),
				"a pre-ExpiresAt entry due at the maximum initial delay must retain the legal bounded lifetime");
		assertFalse(VillagerConversionManager.hasInvalidPendingSchedule(
				0L,
				restoredLegacy.convertAtTick(),
				restoredLegacy.expiresAtTick()),
				"normal legacy pending work must not be discarded before its due tick");

		var farFutureLegacyNbt = original.writeNbt();
		farFutureLegacyNbt.putLong("ConvertAt", 1300L);
		farFutureLegacyNbt.remove("ExpiresAt");
		farFutureLegacyNbt.remove("FailedAttempts");
		var restoredFarFutureLegacy = VillagerConversionManager.PendingConversion.fromNbt(farFutureLegacyNbt);
		assertTrue(VillagerConversionManager.hasInvalidPendingSchedule(
				0L,
				restoredFarFutureLegacy.convertAtTick(),
				restoredFarFutureLegacy.expiresAtTick()),
				"malformed far-future legacy work must remain rejected");

		var corruptRetryCount = original.writeNbt();
		corruptRetryCount.putInt("FailedAttempts", Integer.MAX_VALUE);
		var restoredCorrupt = VillagerConversionManager.PendingConversion.fromNbt(corruptRetryCount);
		assertEquals(4, restoredCorrupt.failedAttempts(),
				"persisted retry state must remain bounded so integer overflow cannot reopen unlimited attempts");
	}
}
