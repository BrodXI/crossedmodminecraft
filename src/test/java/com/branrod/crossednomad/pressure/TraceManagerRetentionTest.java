package com.branrod.crossednomad.pressure;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import net.minecraft.nbt.NbtCompound;

class TraceManagerRetentionTest {
	private static PlayerTraceData traceAt(long lastTick, double trace) {
		NbtCompound nbt = new NbtCompound();
		nbt.putLong("LastTickTime", lastTick);
		nbt.putDouble("Trace", trace);
		return PlayerTraceData.fromNbt(nbt);
	}

	@Test
	void offlineRetentionIsTimeBoundedAndCappedWithoutEvictingOnlinePlayers() {
		UUID online = UUID.randomUUID();
		UUID stale = UUID.randomUUID();
		UUID recentA = UUID.randomUUID();
		UUID recentB = UUID.randomUUID();
		Map<UUID, PlayerTraceData> records = new HashMap<>();
		records.put(online, traceAt(0L, 80.0D));
		records.put(stale, traceAt(0L, 80.0D));
		records.put(recentA, traceAt(719_998L, 20.0D));
		records.put(recentB, traceAt(719_999L, 20.0D));

		int removed = TraceManager.pruneOfflineTraceRecords(records, Set.of(online), 720_001L, 1);

		assertEquals(2, removed, "stale record plus oldest overflow record are removed");
		assertTrue(records.containsKey(online), "online records are never retention-pruned");
		assertTrue(records.containsKey(recentB), "the newest offline record is retained under the cap");
	}
}
