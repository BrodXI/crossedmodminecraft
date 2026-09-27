package com.branrod.crossednomad.pressure;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.branrod.crossednomad.config.ConfigManager;
import com.branrod.crossednomad.config.CrossedNomadConfig;
import org.junit.jupiter.api.Test;

import net.minecraft.nbt.NbtCompound;

class ChunkPressureDataMutationTest {
	@Test
	void heatMetadataOnlyMutationsReportDirtyAndRoundTrip() {
		ChunkHeatData data = new ChunkHeatData();
		assertTrue(data.setHeat(PressureSettings.getMaxHeat(), 10L));
		assertTrue(data.addHeat(1.0D, 20L), "activity metadata changes even when heat is capped");
		NbtCompound afterCappedAdd = data.writeNbt();
		assertEquals(PressureSettings.getMaxHeat(), afterCappedAdd.getDouble("Heat"));
		assertEquals(20L, afterCappedAdd.getLong("LastActivityTick"));
		assertEquals(afterCappedAdd, ChunkHeatData.fromNbt(afterCappedAdd).writeNbt());
		assertFalse(data.addHeat(1.0D, 20L), "a positive capped update in the same tick is a real no-op");

		assertTrue(data.setHeat(PressureSettings.getMaxHeat(), 30L), "a same-value setter refreshes activity metadata");
		assertEquals(30L, data.writeNbt().getLong("LastActivityTick"));
		assertEquals(data.writeNbt(), ChunkHeatData.fromNbt(data.writeNbt()).writeNbt());
		assertFalse(data.setHeat(PressureSettings.getMaxHeat(), 30L), "unchanged serialized fields are a real no-op");
	}

	@Test
	void heatDecayInitializationReportsDirtyWhenOnlyDecayMetadataChanges() {
		ChunkHeatData data = ChunkHeatData.fromNbt(chunkNbt("Heat", 25.0D, 4L, -1L));

		assertTrue(data.decay(600L, false));
		NbtCompound afterDecay = data.writeNbt();
		assertEquals(25.0D, afterDecay.getDouble("Heat"));
		assertEquals(600L, afterDecay.getLong("LastDecayTick"));
		assertEquals(afterDecay, ChunkHeatData.fromNbt(afterDecay).writeNbt());
		assertFalse(data.decay(700L, false));
	}

	@Test
	void disturbanceMetadataOnlyMutationsIncludingDeathsReportDirtyAndRoundTrip() {
		ChunkDisturbanceData data = new ChunkDisturbanceData();
		assertTrue(data.setDisturbance(PressureSettings.getMaxDisturbance(), 10L));
		assertTrue(data.addDisturbance(1.0D, 20L), "activity metadata changes even when disturbance is capped");
		assertEquals(20L, data.writeNbt().getLong("LastActivityTick"));
		assertEquals(data.writeNbt(), ChunkDisturbanceData.fromNbt(data.writeNbt()).writeNbt());
		assertFalse(data.addDisturbance(1.0D, 20L), "a positive capped update in the same tick is a real no-op");

		assertTrue(data.setDisturbance(PressureSettings.getMaxDisturbance(), 30L), "a same-value setter refreshes activity metadata");
		assertEquals(30L, data.writeNbt().getLong("LastActivityTick"));
		assertEquals(data.writeNbt(), ChunkDisturbanceData.fromNbt(data.writeNbt()).writeNbt());
		assertFalse(data.setDisturbance(PressureSettings.getMaxDisturbance(), 30L));

		assertTrue(data.addDeathDisturbance(1.0D, 40L), "death metadata changes even when disturbance is capped");
		assertTrue(data.addDeathDisturbance(1.0D, 50L), "recent death count changes at the cap");
		NbtCompound afterDeaths = data.writeNbt();
		assertEquals(PressureSettings.getMaxDisturbance(), afterDeaths.getDouble("Disturbance"));
		assertEquals(50L, afterDeaths.getLong("LastDeathTick"));
		assertEquals(2, afterDeaths.getInt("RecentDeathCount"));
		assertEquals(afterDeaths, ChunkDisturbanceData.fromNbt(afterDeaths).writeNbt());
		assertFalse(data.addDeathDisturbance(0.0D, 50L), "a rejected death mutation is a real no-op");
	}

	@Test
	void disturbanceDecayInitializationReportsDirtyWhenOnlyDecayMetadataChanges() {
		ChunkDisturbanceData data = ChunkDisturbanceData.fromNbt(disturbanceNbt(25.0D, 4L, -1L, -1L, 0));

		assertTrue(data.decay(200L, false));
		NbtCompound afterDecay = data.writeNbt();
		assertEquals(25.0D, afterDecay.getDouble("Disturbance"));
		assertEquals(200L, afterDecay.getLong("LastDecayTick"));
		assertEquals(afterDecay, ChunkDisturbanceData.fromNbt(afterDecay).writeNbt());
		assertFalse(data.decay(300L, false));
	}

	@Test
	void residueMetadataOnlyMutationsReportDirtyAndRoundTrip() {
		ChunkTraceResidueData data = new ChunkTraceResidueData();
		assertTrue(data.addResidue(ChunkTraceResidueData.MAX_RESIDUE, 10L));
		assertTrue(data.addResidue(1.0D, 20L), "activity metadata changes even when residue is capped");
		NbtCompound afterCappedAdd = data.writeNbt();
		assertEquals(ChunkTraceResidueData.MAX_RESIDUE, afterCappedAdd.getDouble("Residue"));
		assertEquals(20L, afterCappedAdd.getLong("LastActivityTick"));
		assertEquals(afterCappedAdd, ChunkTraceResidueData.fromNbt(afterCappedAdd).writeNbt());
		assertFalse(data.addResidue(1.0D, 20L), "a positive capped update in the same tick is a real no-op");
		assertFalse(data.addResidue(0.0D, 20L), "unchanged serialized fields are a real no-op");

		ChunkTraceResidueData decayData = ChunkTraceResidueData.fromNbt(chunkNbt("Residue", 25.0D, 4L, -1L));
		assertTrue(decayData.decay(200L, false));
		NbtCompound afterDecay = decayData.writeNbt();
		assertEquals(25.0D, afterDecay.getDouble("Residue"));
		assertEquals(200L, afterDecay.getLong("LastDecayTick"));
		assertEquals(afterDecay, ChunkTraceResidueData.fromNbt(afterDecay).writeNbt());
		assertFalse(decayData.decay(300L, false));
	}

	@Test
	void zeroRateDecayReportsDirtyWhenOnlyTheSerializedDecayTimestampChanges() {
		CrossedNomadConfig config = ConfigManager.get();
		double originalHeatRate = config.heat.heatDecayRate;
		double originalDisturbanceRate = config.disturbance.disturbanceDecayRate;

		try {
			config.heat.heatDecayRate = 0.0D;
			config.disturbance.disturbanceDecayRate = 0.0D;

			ChunkHeatData heat = ChunkHeatData.fromNbt(chunkNbt("Heat", 25.0D, 4L, 0L));
			assertTrue(heat.decay(600L, false));
			NbtCompound afterHeatDecay = heat.writeNbt();
			assertEquals(25.0D, afterHeatDecay.getDouble("Heat"));
			assertEquals(600L, afterHeatDecay.getLong("LastDecayTick"));
			assertEquals(afterHeatDecay, ChunkHeatData.fromNbt(afterHeatDecay).writeNbt());
			assertFalse(heat.decay(600L, false));

			ChunkDisturbanceData disturbance = ChunkDisturbanceData.fromNbt(disturbanceNbt(25.0D, 4L, 0L, -1L, 0));
			assertTrue(disturbance.decay(200L, false));
			NbtCompound afterDisturbanceDecay = disturbance.writeNbt();
			assertEquals(25.0D, afterDisturbanceDecay.getDouble("Disturbance"));
			assertEquals(200L, afterDisturbanceDecay.getLong("LastDecayTick"));
			assertEquals(afterDisturbanceDecay, ChunkDisturbanceData.fromNbt(afterDisturbanceDecay).writeNbt());
			assertFalse(disturbance.decay(200L, false));
		} finally {
			config.heat.heatDecayRate = originalHeatRate;
			config.disturbance.disturbanceDecayRate = originalDisturbanceRate;
		}
	}

	private static NbtCompound chunkNbt(String scalarKey, double scalarValue, long lastActivityTick, long lastDecayTick) {
		NbtCompound nbt = new NbtCompound();
		nbt.putDouble(scalarKey, scalarValue);
		nbt.putLong("LastActivityTick", lastActivityTick);
		nbt.putLong("LastDecayTick", lastDecayTick);
		return nbt;
	}

	private static NbtCompound disturbanceNbt(double disturbance, long lastActivityTick, long lastDecayTick,
			long lastDeathTick, int recentDeathCount) {
		NbtCompound nbt = chunkNbt("Disturbance", disturbance, lastActivityTick, lastDecayTick);
		nbt.putLong("LastDeathTick", lastDeathTick);
		nbt.putInt("RecentDeathCount", recentDeathCount);
		return nbt;
	}
}
