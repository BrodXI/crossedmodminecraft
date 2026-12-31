package com.branrod.crossednomad.population;

import net.minecraft.registry.tag.FluidTags;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkSectionPos;
import net.minecraft.world.chunk.ChunkSection;
import net.minecraft.world.chunk.WorldChunk;

/** Whether there is lava on the ground of a camp. Only looks at what is loaded, and block by block only where a section holds any lava at all. */
final class CampLava {
	/** From the ground they walk on up to above their roofs. */
	private static final int BELOW = 1, ABOVE = 6;

	private CampLava() { }

	static boolean in(ServerWorld world, PopulationCamp camp) {
		if (!camp.built()) { return false; }
		int reach = camp.reach() + 1;
		BlockPos middle = camp.middle();
		int low = middle.getY() - BELOW, high = middle.getY() + ABOVE;
		for (int cx = middle.getX() - reach >> 4; cx <= middle.getX() + reach >> 4; cx++) {
			for (int cz = middle.getZ() - reach >> 4; cz <= middle.getZ() + reach >> 4; cz++) {
				WorldChunk chunk = world.getChunkManager().getWorldChunk(cx, cz);
				if (chunk == null) { continue; }
				for (int cy = ChunkSectionPos.getSectionCoord(low); cy <= ChunkSectionPos.getSectionCoord(high); cy++) {
					int index = world.sectionCoordToIndex(cy);
					if (index < 0 || index >= chunk.getSectionArray().length) { continue; }
					ChunkSection section = chunk.getSection(index);
					if (section.isEmpty() || !section.hasAny(state -> state.getFluidState().isIn(FluidTags.LAVA))) { continue; }
					if (in(section, camp, cx << 4, cy << 4, cz << 4, reach, low, high)) { return true; }
				}
			}
		}
		return false;
	}

	private static boolean in(ChunkSection section, PopulationCamp camp, int x0, int y0, int z0, int reach, int low, int high) {
		BlockPos middle = camp.middle();
		for (int x = Math.max(x0, middle.getX() - reach); x <= Math.min(x0 + 15, middle.getX() + reach); x++) {
			for (int z = Math.max(z0, middle.getZ() - reach); z <= Math.min(z0 + 15, middle.getZ() + reach); z++) {
				for (int y = Math.max(y0, low); y <= Math.min(y0 + 15, high); y++) {
					if (section.getFluidState(x & 15, y & 15, z & 15).isIn(FluidTags.LAVA) && camp.grounds(x + 0.5D, z + 0.5D)) { return true; }
				}
			}
		}
		return false;
	}
}
