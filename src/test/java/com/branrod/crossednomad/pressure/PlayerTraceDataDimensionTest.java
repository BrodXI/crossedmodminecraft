package com.branrod.crossednomad.pressure;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import net.minecraft.nbt.NbtCompound;

class PlayerTraceDataDimensionTest {
	@Test
	void dimensionMismatchDropsSpatialActivityLocalityButPreservesTraceAndRetentionTime() {
		NbtCompound nbt = populatedTraceNbt();
		nbt.putString("Dimension", "minecraft:overworld");
		PlayerTraceData data = PlayerTraceData.fromNbt(nbt);

		assertTrue(data.ensureDimension("minecraft:the_nether"));

		NbtCompound written = data.writeNbt();
		assertEquals("minecraft:the_nether", written.getString("Dimension"));
		assertEquals(42.0D, written.getDouble("Trace"));
		assertEquals(1234L, written.getLong("LastTickTime"));
		assertEquals(Long.MIN_VALUE, written.getLong("LastChunk"));
		assertEquals(Long.MIN_VALUE, written.getLong("LastActivityChunk"));
		assertEquals(-1L, written.getLong("LastActivityTick"));
		assertEquals(-1L, written.getLong("LastCombatTick"));
		assertEquals(-1L, written.getLong("LastMiningTick"));
		assertEquals(0, written.getInt("SameAreaTicks"));
		assertEquals(0, written.getInt("RepeatedActivityCount"));
	}

	@Test
	void legacyNbtWithoutDimensionLoadsAndEstablishesFreshLocality() {
		PlayerTraceData data = PlayerTraceData.fromNbt(populatedTraceNbt());

		assertTrue(data.ensureDimension("minecraft:overworld"));
		assertFalse(data.ensureDimension("minecraft:overworld"));

		NbtCompound written = data.writeNbt();
		assertEquals("minecraft:overworld", written.getString("Dimension"));
		assertEquals(Long.MIN_VALUE, written.getLong("LastChunk"));
		assertEquals(Long.MIN_VALUE, written.getLong("LastActivityChunk"));
		assertEquals(42.0D, written.getDouble("Trace"));
	}

	@Test
	void matchingDimensionRetainsExistingLocality() {
		NbtCompound nbt = populatedTraceNbt();
		nbt.putString("Dimension", "minecraft:overworld");
		PlayerTraceData data = PlayerTraceData.fromNbt(nbt);

		assertFalse(data.ensureDimension("minecraft:overworld"));

		NbtCompound written = data.writeNbt();
		assertEquals(111L, written.getLong("LastChunk"));
		assertEquals(222L, written.getLong("LastActivityChunk"));
		assertEquals(1200L, written.getLong("LastActivityTick"));
		assertEquals(9, written.getInt("RepeatedActivityCount"));
	}

	private static NbtCompound populatedTraceNbt() {
		NbtCompound nbt = new NbtCompound();
		nbt.putDouble("Trace", 42.0D);
		nbt.putLong("LastTickTime", 1234L);
		nbt.putLong("LastChunk", 111L);
		nbt.putLong("LastActivityChunk", 222L);
		nbt.putLong("LastActivityTick", 1200L);
		nbt.putLong("LastCombatTick", 1190L);
		nbt.putLong("LastMiningTick", 1180L);
		nbt.putInt("SameAreaTicks", 240);
		nbt.putInt("RepeatedActivityCount", 9);
		return nbt;
	}
}
