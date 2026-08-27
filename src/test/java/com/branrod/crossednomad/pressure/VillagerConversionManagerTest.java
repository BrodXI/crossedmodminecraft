package com.branrod.crossednomad.pressure;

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
}
