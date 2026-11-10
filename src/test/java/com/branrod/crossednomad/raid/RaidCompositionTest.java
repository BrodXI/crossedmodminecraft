package com.branrod.crossednomad.raid;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import com.branrod.crossednomad.entity.CrossedArchetype;
import com.branrod.crossednomad.pressure.PlayerProgressionManager.Stage;

import net.minecraft.util.math.random.Random;

final class RaidCompositionTest {
	@Test
	void startingPlayersFaceOnlyScatteredRaidsEvenWithMaxPressure() {
		for (CrossedRaid.Tier size : CrossedRaid.Tier.values()) {
			for (float roll : new float[] {0F, 0.15F, 0.5F, 0.99F}) {
				assertEquals(CrossedArchetype.SCATTERED,
						RaidComposition.choose(size, Stage.EARLY, true, roll));
			}
		}
	}

	@Test
	void stonePlayersOnlyGetScatteredOrPackRaids() {
		for (CrossedRaid.Tier size : CrossedRaid.Tier.values()) {
			for (int i = 0; i < 100; i++) {
				CrossedArchetype type = RaidComposition.choose(size, Stage.STONE, true, i / 100.0F);
				assertTrue(type == CrossedArchetype.SCATTERED || type == CrossedArchetype.PACK);
			}
		}
	}

	@Test
	void hunterAndNamedRaidsUnlockAtTheRightStageAndPressure() {
		assertEquals(CrossedArchetype.HUNTER,
				RaidComposition.choose(CrossedRaid.Tier.MEDIUM, Stage.IRON, true, 0.99F));
		assertEquals(CrossedArchetype.NAMED_CREW,
				RaidComposition.choose(CrossedRaid.Tier.LARGE, Stage.IRON, true, 0.01F));
		assertEquals(CrossedArchetype.NAMED_CREW,
				RaidComposition.choose(CrossedRaid.Tier.LARGE, Stage.ADVANCED, true, 0.20F));
		for (CrossedRaid.Tier size : CrossedRaid.Tier.values()) {
			for (int i = 0; i < 100; i++) {
				assertNotEquals(CrossedArchetype.NAMED_CREW,
						RaidComposition.choose(size, Stage.ADVANCED, false, i / 100.0F));
			}
		}
		assertNotEquals(CrossedArchetype.NAMED_CREW,
				RaidComposition.choose(CrossedRaid.Tier.MEDIUM, Stage.ADVANCED, true, 0.0F));
	}

	@Test
	void sizeRangesNeverProduceSingleRaiderOrMassScatteredMob() {
		Random random = Random.create(1123L);
		for (int i = 0; i < 100; i++) {
			for (CrossedArchetype faction : CrossedArchetype.values()) {
				int count = RaidComposition.groupSize(faction, random);
				assertTrue(count >= 2);
				assertTrue(count <= switch (faction) {
					case SCATTERED -> 4;
					case PACK, NAMED_CREW -> 6;
					case HUNTER -> 8;
				});
			}
		}
	}
}
