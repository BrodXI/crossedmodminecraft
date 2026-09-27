package com.branrod.crossednomad.entity;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import net.minecraft.nbt.NbtCompound;

final class TerrainObjectiveWatchdogTest {
	@Test
	void activeTerrainWorkExtendsAnExpiredObjective() {
		TerrainObjectiveWatchdog watchdog = watchdogAt(0L, 100L);

		TerrainObjectiveWatchdog.Decision decision = watchdog.update(
				101L, 100L, true, 0.0D, 0.0D, 0.0D, 900L, 600L, 10000L);

		assertFalse(decision.expired());
		assertTrue(decision.extended());
		assertEquals(701L, decision.deadline());
	}

	@Test
	void terrainWorkGetsItsOwnWindowAfterLongOrdinaryTravel() {
		TerrainObjectiveWatchdog watchdog = watchdogAt(0L, 100L);

		TerrainObjectiveWatchdog.Decision decision = watchdog.update(
				5000L, 100L, true, 0.0D, 0.0D, 0.0D, 900L, 600L, 10000L);

		assertFalse(decision.expired());
		assertEquals(5600L, decision.deadline());
	}

	@Test
	void meaningfulPlannedMovementRefreshesTheNoProgressWindow() {
		TerrainObjectiveWatchdog watchdog = watchdogAt(0L, 100L);
		watchdog.update(101L, 100L, true, 0.0D, 0.0D, 0.0D, 100L, 40L, 1000L);

		TerrainObjectiveWatchdog.Decision moved = watchdog.update(
				190L, 100L, true, 0.6D, 0.0D, 0.0D, 100L, 40L, 1000L);
		TerrainObjectiveWatchdog.Decision stillValid = watchdog.update(
				280L, 100L, true, 0.6D, 0.0D, 0.0D, 100L, 40L, 1000L);

		assertFalse(stillValid.expired());
		assertEquals(320L, stillValid.deadline());
	}

	@Test
	void stationaryTerrainWorkCannotKeepADeadObjectiveForever() {
		TerrainObjectiveWatchdog watchdog = watchdogAt(0L, 100L);
		TerrainObjectiveWatchdog.Decision extended = watchdog.update(
				101L, 100L, true, 0.0D, 0.0D, 0.0D, 100L, 600L, 1000L);

		TerrainObjectiveWatchdog.Decision timedOut = watchdog.update(
				202L, 100L, true, 0.0D, 0.0D, 0.0D, 100L, 600L, 1000L);

		assertTrue(timedOut.expired());
		assertFalse(timedOut.extended());
	}

	@Test
	void inactiveContinuationIsFinite() {
		TerrainObjectiveWatchdog watchdog = watchdogAt(0L, 100L);
		TerrainObjectiveWatchdog.Decision active = watchdog.update(
				101L, 100L, true, 0.0D, 0.0D, 0.0D, 900L, 60L, 1000L);

		assertFalse(watchdog.update(
				141L, 100L, false, 0.0D, 0.0D, 0.0D, 900L, 60L, 1000L).expired());
		assertTrue(watchdog.update(
				142L, 100L, false, 0.0D, 0.0D, 0.0D, 900L, 60L, 1000L).expired());
	}

	@Test
	void movementAndOscillationCannotExceedTheHardTerrainLifetime() {
		TerrainObjectiveWatchdog watchdog = watchdogAt(0L, 100L);
		TerrainObjectiveWatchdog.Decision decision = watchdog.update(
				101L, 100L, true, 0.0D, 0.0D, 0.0D, 200L, 80L, 1000L);

		for (long tick = 200L; tick <= 1000L; tick += 100L) {
			double x = tick % 200L == 0L ? 0.6D : 0.0D;
			decision = watchdog.update(
					tick, 100L, true, x, 0.0D, 0.0D, 200L, 80L, 1000L);
			assertFalse(decision.expired());
		}

		decision = watchdog.update(
				1102L, 100L, true, 0.6D, 0.0D, 0.0D, 200L, 80L, 1000L);
		assertTrue(decision.expired());
	}

	@Test
	void deadlineExtensionSaturatesInsteadOfOverflowing() {
		TerrainObjectiveWatchdog watchdog = watchdogAt(Long.MAX_VALUE - 10L, Long.MAX_VALUE - 5L);

		TerrainObjectiveWatchdog.Decision decision = watchdog.update(
				Long.MAX_VALUE - 2L,
				Long.MAX_VALUE - 5L,
				true,
				0.0D,
				0.0D,
				0.0D,
				100L,
				100L,
				100L);

		assertEquals(Long.MAX_VALUE, decision.deadline());
		assertFalse(decision.expired());
	}

	@Test
	void saveReloadPreservesTheEffectiveAndHardDeadlines() {
		TerrainObjectiveWatchdog original = watchdogAt(0L, 100L);
		original.update(101L, 100L, true, 0.0D, 0.0D, 0.0D, 900L, 600L, 1000L);
		NbtCompound nbt = new NbtCompound();
		original.writeNbt(nbt, "Watchdog");

		TerrainObjectiveWatchdog restored = new TerrainObjectiveWatchdog();
		restored.readNbt(nbt, "Watchdog", 200L, 100L, 0.0D, 0.0D, 0.0D, 1000L);

		TerrainObjectiveWatchdog.Decision continuation = restored.update(
				200L, 100L, true, 0.0D, 0.0D, 0.0D, 900L, 600L, 1000L);
		assertEquals(800L, continuation.deadline());
		assertFalse(continuation.expired());

		TerrainObjectiveWatchdog idleRestored = new TerrainObjectiveWatchdog();
		idleRestored.readNbt(nbt, "Watchdog", 200L, 100L, 0.0D, 0.0D, 0.0D, 1000L);
		TerrainObjectiveWatchdog.Decision idle = idleRestored.update(
				200L, 100L, false, 0.0D, 0.0D, 0.0D, 900L, 600L, 1000L);
		assertEquals(141L, idle.deadline());
		assertTrue(idle.expired());

		TerrainObjectiveWatchdog.Decision hardExpired = restored.update(
				1102L, 100L, true, 0.6D, 0.0D, 0.0D, 900L, 600L, 1000L);
		assertTrue(hardExpired.expired());
	}

	@Test
	void missingOlderWatchdogDataUsesTheNaturalDeadline() {
		TerrainObjectiveWatchdog restored = new TerrainObjectiveWatchdog();
		restored.readNbt(
				new NbtCompound(),
				"Watchdog",
				101L,
				100L,
				0.0D,
				0.0D,
				0.0D,
				1000L);

		assertTrue(restored.update(
				101L, 100L, false, 0.0D, 0.0D, 0.0D, 900L, 600L, 1000L).expired());
	}

	@Test
	void partialWatchdogDataCannotInventAContinuation() {
		NbtCompound partial = new NbtCompound();
		NbtCompound state = new NbtCompound();
		state.putLong("NaturalDeadline", 100L);
		state.putLong("ProtectedDeadline", Long.MAX_VALUE);
		partial.put("Watchdog", state);
		TerrainObjectiveWatchdog restored = new TerrainObjectiveWatchdog();

		restored.readNbt(partial, "Watchdog", 101L, 100L, 0.0D, 0.0D, 0.0D, 1000L);

		assertTrue(restored.update(
				101L, 100L, false, 0.0D, 0.0D, 0.0D, 900L, 600L, 1000L).expired());
	}

	@Test
	void idleLongProtectionExpiresAtTheShortGraceBoundary() {
		TerrainObjectiveWatchdog watchdog = watchdogAt(0L, 100L);
		assertEquals(1005L, watchdog.update(
				101L, 100L, true, 0D, 0D, 0D, 1800L, 904L, 10000L).deadline());
		TerrainObjectiveWatchdog.Decision boundary = watchdog.update(
				141L, 100L, false, 10D, 0D, 0D, 1800L, 904L, 10000L);
		assertEquals(141L, boundary.deadline());
		assertFalse(boundary.expired());
		assertFalse(boundary.extended());
		assertTrue(watchdog.update(
				142L, 100L, false, 20D, 0D, 0D, 1800L, 904L, 10000L).expired());
	}

	@Test
	void inactiveGraceNeverShortensTheNaturalDeadline() {
		TerrainObjectiveWatchdog watchdog = watchdogAt(0L, 500L);
		watchdog.update(1L, 500L, true, 0D, 0D, 0D, 1000L, 904L, 10000L);
		TerrainObjectiveWatchdog.Decision natural = watchdog.update(
				500L, 500L, false, 0D, 0D, 0D, 1000L, 904L, 10000L);
		assertEquals(500L, natural.deadline());
		assertFalse(natural.expired());
		assertTrue(watchdog.update(
				501L, 500L, false, 0D, 0D, 0D, 1000L, 904L, 10000L).expired());
	}

	@Test
	void stationaryActiveWorkKeepsItsFullNoProgressAllowance() {
		TerrainObjectiveWatchdog watchdog = watchdogAt(0L, 100L);
		for (long tick = 101L; tick <= 1001L; tick++) {
			assertFalse(watchdog.update(
					tick, 100L, true, 0D, 0D, 0D, 900L, 904L, 10000L).expired());
		}
		assertTrue(watchdog.update(
				1002L, 100L, true, 0D, 0D, 0D, 900L, 904L, 10000L).expired());
	}

	@Test
	void resumingWithinGraceRetainsWorkWithoutCreditingIdleMovement() {
		TerrainObjectiveWatchdog watchdog = watchdogAt(0L, 100L);
		watchdog.update(101L, 100L, true, 0D, 0D, 0D, 100L, 904L, 10000L);
		watchdog.update(120L, 100L, false, 10D, 0D, 0D, 100L, 904L, 10000L);
		assertFalse(watchdog.update(
				140L, 100L, true, 20D, 0D, 0D, 100L, 904L, 10000L).expired());
		assertFalse(watchdog.update(
				201L, 100L, true, 20D, 0D, 0D, 100L, 904L, 10000L).expired());
		assertTrue(watchdog.update(
				202L, 100L, true, 20D, 0D, 0D, 100L, 904L, 10000L).expired());
	}

	@Test
	void inactiveMovementAndResumptionCannotResetTheHardBound() {
		TerrainObjectiveWatchdog watchdog = watchdogAt(0L, 100L);
		watchdog.update(101L, 100L, true, 0D, 0D, 0D, 5000L, 100L, 1000L);
		for (long tick = 120L; tick <= 1100L; tick += 20L) {
			assertFalse(watchdog.update(
					tick, 100L, tick % 40L == 0L, tick, 0D, 0D, 5000L, 100L, 1000L).expired());
		}
		assertTrue(watchdog.update(
				1102L, 100L, true, 2000D, 0D, 0D, 5000L, 100L, 1000L).expired());
	}

	@Test
	void saveReloadRetainsLastActiveWorkSeparatelyFromStationaryProgress() {
		TerrainObjectiveWatchdog original = watchdogAt(0L, 100L);
		original.update(101L, 100L, true, 0D, 0D, 0D, 900L, 904L, 10000L);
		original.update(500L, 100L, true, 0D, 0D, 0D, 900L, 904L, 10000L);
		original.update(510L, 100L, false, 10D, 0D, 0D, 900L, 904L, 10000L);
		NbtCompound nbt = new NbtCompound();
		original.writeNbt(nbt, "Watchdog");
		assertEquals(101L, nbt.getCompound("Watchdog").getLong("LastProgressTick"));
		assertEquals(500L, nbt.getCompound("Watchdog").getLong("LastActiveWorkTick"));
		TerrainObjectiveWatchdog restored = new TerrainObjectiveWatchdog();
		restored.readNbt(nbt, "Watchdog", 520L, 100L, 10D, 0D, 0D, 10000L);
		assertFalse(restored.update(
				540L, 100L, false, 20D, 0D, 0D, 900L, 904L, 10000L).expired());
		assertTrue(restored.update(
				541L, 100L, false, 30D, 0D, 0D, 900L, 904L, 10000L).expired());

		// Old complete records use old progress time, never reload time, for grace.
		nbt.getCompound("Watchdog").remove("LastActiveWorkTick");
		restored.readNbt(nbt, "Watchdog", 520L, 100L, 10D, 0D, 0D, 10000L);
		TerrainObjectiveWatchdog.Decision oldSave = restored.update(
				520L, 100L, false, 10D, 0D, 0D, 900L, 904L, 10000L);
		assertEquals(141L, oldSave.deadline());
		assertTrue(oldSave.expired());
	}

	private static TerrainObjectiveWatchdog watchdogAt(long now, long deadline) {
		TerrainObjectiveWatchdog watchdog = new TerrainObjectiveWatchdog();
		watchdog.reset(now, deadline, 0.0D, 0.0D, 0.0D);
		return watchdog;
	}
}
