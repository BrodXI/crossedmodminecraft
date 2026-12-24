package com.branrod.crossednomad.raid;

import net.minecraft.registry.RegistryKey;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

public record CrossedRaidTarget(
		RegistryKey<World> dimension,
		BlockPos center,
		Source source) {
	public CrossedRaidTarget {
		center = center.toImmutable();
	}

	public enum Source {
		VILLAGE("Village"),
		/** A place survivors were seen living in. */
		BASE("Survivor base"),
		DEBUG("Debug");

		private final String label;

		Source(String label) {
			this.label = label;
		}

		public String getLabel() {
			return this.label;
		}
	}
}
