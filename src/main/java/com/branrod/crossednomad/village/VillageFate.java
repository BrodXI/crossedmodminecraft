package com.branrod.crossednomad.village;

import com.branrod.crossednomad.config.ConfigManager;
import com.branrod.crossednomad.config.CrossedNomadConfig;
import com.branrod.crossednomad.mixin.SinglePoolElementAccessor;

import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.structure.pool.SinglePoolElement;
import net.minecraft.structure.pool.StructurePool;
import net.minecraft.structure.pool.StructurePoolElement;
import net.minecraft.util.math.random.Random;

/**
 * Most villages fell before anybody came. Uses vanilla's own abandoned variants, so every village biome keeps its look,
 * and the generator's own random, so a seed always gives the same villages.
 */
public final class VillageFate {
	private VillageFate() {
	}

	public static StructurePoolElement chooseCentre(RegistryEntry<StructurePool> startPool, StructurePool pool, Random random,
			StructurePoolElement vanillaChoice) {
		CrossedNomadConfig config = ConfigManager.get();
		if (!config.spawning.crossedSpawningEnabled || startPool.getKey().map(key -> !isTownCentrePool(key.getValue().getPath())).orElse(true)) {
			return vanillaChoice;
		}
		return chooseCentre(pool, random, vanillaChoice, config.villages.overrunChance);
	}

	static StructurePoolElement chooseCentre(StructurePool pool, Random random, StructurePoolElement vanillaChoice, double overrunChance) {
		boolean abandoned = random.nextDouble() < overrunChance;
		if (isAbandoned(vanillaChoice) == abandoned) { return vanillaChoice; }
		for (StructurePoolElement element : pool.getElementIndicesInRandomOrder(random)) {
			if (element instanceof SinglePoolElement && isAbandoned(element) == abandoned) { return element; }
		}
		return vanillaChoice;
	}

	public static boolean isTownCentrePool(String path) {
		return path.startsWith("village/") && path.endsWith("/town_centers");
	}

	public static boolean isAbandoned(StructurePoolElement element) {
		return path(element).contains("/zombie/");
	}

	public static boolean isZombieVillagerPiece(SinglePoolElement element) {
		String path = path(element);
		if (!path.startsWith("village/") || !path.contains("/zombie/villagers/")) { return false; }
		CrossedNomadConfig config = ConfigManager.get();
		return config.spawning.crossedSpawningEnabled && config.villages.replaceZombieVillagers;
	}

	private static String path(StructurePoolElement element) {
		return element instanceof SinglePoolElement
				? ((SinglePoolElementAccessor) element).crossednomad$getLocation().left().map(id -> id.getPath()).orElse("") : "";
	}
}
