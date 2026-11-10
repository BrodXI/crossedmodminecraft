package com.branrod.crossednomad.raid;

import com.branrod.crossednomad.entity.CrossedArchetype;
import com.branrod.crossednomad.pressure.PlayerProgressionManager;

import net.minecraft.util.math.random.Random;

/** Raids use one archetype, independently of their pressure/size tier. */
final class RaidComposition {
	private RaidComposition() {
	}

	static CrossedArchetype choose(CrossedRaid.Tier size, PlayerProgressionManager.Stage stage,
			boolean namedEnabled, float roll) {
		if (stage == PlayerProgressionManager.Stage.EARLY) {
			return CrossedArchetype.SCATTERED;
		}
		return switch (size) {
			case SMALL -> roll < 0.75F ? CrossedArchetype.SCATTERED : CrossedArchetype.PACK;
			case MEDIUM -> {
				if (stage == PlayerProgressionManager.Stage.STONE) {
					yield roll < 0.30F ? CrossedArchetype.SCATTERED : CrossedArchetype.PACK;
				}
				yield roll < 0.15F ? CrossedArchetype.SCATTERED
						: roll < 0.75F ? CrossedArchetype.PACK : CrossedArchetype.HUNTER;
			}
			case LARGE -> {
				if (stage == PlayerProgressionManager.Stage.STONE) {
					yield CrossedArchetype.PACK;
				}
				float namedChance = namedEnabled
						? (stage == PlayerProgressionManager.Stage.ADVANCED ? 0.22F : 0.10F) : 0.0F;
				yield roll < namedChance ? CrossedArchetype.NAMED_CREW
						: roll < namedChance + 0.16F ? CrossedArchetype.PACK : CrossedArchetype.HUNTER;
			}
		};
	}

	static int groupSize(CrossedArchetype faction, Random random) {
		return switch (faction) {
			case SCATTERED -> random.nextBetween(2, 4);
			case PACK -> random.nextBetween(4, 6);
			case HUNTER -> random.nextBetween(5, 8);
			case NAMED_CREW -> random.nextBetween(4, 6);
		};
	}
}
