package com.branrod.crossednomad.pressure;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

final class PlayerProgressionManagerTest {
	@Test
	void equipmentMilestonesDelayIronThreatsUntilPlayerCanMakeIronArmor() {
		assertEquals(PlayerProgressionManager.Stage.EARLY, stage(0, 0, false, false, false, false, false, 0));
		assertEquals(PlayerProgressionManager.Stage.STONE, stage(0, 0, false, false, true, true, false, 4));
		assertEquals(PlayerProgressionManager.Stage.STONE, stage(1, 0, false, false, false, false, false, 0));
		assertEquals(PlayerProgressionManager.Stage.IRON, stage(2, 0, false, false, false, false, false, 0));
		assertEquals(PlayerProgressionManager.Stage.IRON, stage(1, 0, true, false, false, false, false, 0));
		assertEquals(PlayerProgressionManager.Stage.IRON, stage(0, 0, false, false, false, false, false, 12));
		assertEquals(PlayerProgressionManager.Stage.IRON, stage(0, 0, false, false, false, false, true, 0));
		assertEquals(PlayerProgressionManager.Stage.ADVANCED, stage(1, 2, false, false, false, false, false, 0));
		assertEquals(PlayerProgressionManager.Stage.ADVANCED, stage(3, 0, false, false, false, false, true, 0));
		assertEquals(PlayerProgressionManager.Stage.ADVANCED, stage(0, 1, false, true, false, false, false, 0));
	}

	@Test
	void stagesOnlyIncreaseAndIronRequirementIsExplicit() {
		assertTrue(PlayerProgressionManager.Stage.IRON.atLeast(PlayerProgressionManager.Stage.STONE));
		assertTrue(PlayerProgressionManager.Stage.ADVANCED.atLeast(PlayerProgressionManager.Stage.IRON));
		assertTrue(!PlayerProgressionManager.Stage.STONE.atLeast(PlayerProgressionManager.Stage.IRON));
	}

	private static PlayerProgressionManager.Stage stage(int ironArmor, int diamondArmor,
			boolean ironChest, boolean diamondChest, boolean ironTool,
			boolean stoneTool, boolean diamondTool, int ironIngots) {
		return PlayerProgressionManager.stageFor(ironArmor, diamondArmor,
				ironChest, diamondChest, ironTool, stoneTool, diamondTool, ironIngots);
	}
}
