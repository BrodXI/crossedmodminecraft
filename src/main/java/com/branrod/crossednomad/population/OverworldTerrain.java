package com.branrod.crossednomad.population;

import java.util.ArrayList;
import java.util.List;

import it.unimi.dsi.fastutil.longs.Long2FloatOpenHashMap;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.registry.tag.BiomeTags;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.biome.Biome;
import net.minecraft.world.biome.BiomeKeys;

/** The engine's view of a real world. Biomes come from the generator's own noise, so no chunk is ever loaded to ask. */
final class OverworldTerrain implements PopulationWorld {
	/** Entities can tick much farther out than anybody can see; bodies are only kept within this of a player. */
	static final double PHYSICAL_RANGE = 176.0D;
	private static final int CELL = 64;
	private static final int MAX_CACHED_CELLS = 65536;

	private final ServerWorld world;
	private final Long2FloatOpenHashMap land = new Long2FloatOpenHashMap();
	private List<Survivor> survivors = List.of();

	OverworldTerrain(ServerWorld world) {
		this.world = world;
		this.land.defaultReturnValue(-1.0F);
	}

	void refreshSurvivors() {
		List<Survivor> present = new ArrayList<>();
		for (ServerPlayerEntity player : this.world.getPlayers()) {
			if (!player.isSpectator()) { present.add(new Survivor(player.getUuid(), player.getX(), player.getY(), player.getZ())); }
		}
		this.survivors = present;
	}

	@Override
	public List<Survivor> survivors() { return this.survivors; }

	@Override
	public boolean ticking(double x, double z) {
		return nearestSurvivorSquared(x, z) <= PHYSICAL_RANGE * PHYSICAL_RANGE && this.world.shouldTickEntity(BlockPos.ofFloored(x, 64.0D, z));
	}

	@Override
	public long timeOfDay(long populationClock) { return this.world.getTimeOfDay(); }

	double nearestSurvivorSquared(double x, double z) {
		double best = Double.MAX_VALUE;
		for (Survivor survivor : this.survivors) {
			double dx = survivor.x() - x;
			double dz = survivor.z() - z;
			best = Math.min(best, dx * dx + dz * dz);
		}
		return best;
	}

	@Override
	public double suitability(int x, int z) {
		int cellX = Math.floorDiv(x, CELL);
		int cellZ = Math.floorDiv(z, CELL);
		long key = cellX & 0xFFFFFFFFL | (long) cellZ << 32;
		float known = this.land.get(key);
		if (known >= 0.0F) { return known; }
		if (this.land.size() >= MAX_CACHED_CELLS) { this.land.clear(); }
		float value = suitability(this.world.getGeneratorStoredBiome(
				cellX * CELL + CELL / 2 >> 2, this.world.getSeaLevel() + 4 >> 2, cellZ * CELL + CELL / 2 >> 2));
		this.land.put(key, value);
		return value;
	}

	static float suitability(RegistryEntry<Biome> biome) {
		if (biome.isIn(BiomeTags.IS_OCEAN) || biome.isIn(BiomeTags.IS_DEEP_OCEAN) || biome.matchesKey(BiomeKeys.MUSHROOM_FIELDS)) { return 0.0F; }
		if (biome.isIn(BiomeTags.IS_RIVER)) { return 0.2F; }
		if (biome.isIn(BiomeTags.IS_BEACH)) { return 0.4F; }
		if (biome.isIn(BiomeTags.IS_MOUNTAIN) || biome.isIn(BiomeTags.IS_BADLANDS)) { return 0.5F; }
		if (biome.isIn(BiomeTags.VILLAGE_DESERT_HAS_STRUCTURE)) { return 0.6F; }
		if (biome.isIn(BiomeTags.VILLAGE_SNOWY_HAS_STRUCTURE)) { return 0.7F; }
		if (biome.isIn(BiomeTags.IS_JUNGLE)) { return 0.8F; }
		if (biome.isIn(BiomeTags.VILLAGE_PLAINS_HAS_STRUCTURE) || biome.isIn(BiomeTags.VILLAGE_SAVANNA_HAS_STRUCTURE)) { return 1.25F; }
		return 1.0F;
	}
}
