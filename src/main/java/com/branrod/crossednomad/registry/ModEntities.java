package com.branrod.crossednomad.registry;

import com.branrod.crossednomad.CrossedNomad;
import com.branrod.crossednomad.entity.Crossed;
import com.branrod.crossednomad.entity.HunterCrossedEntity;
import com.branrod.crossednomad.entity.NamedCrewCrossedEntity;
import com.branrod.crossednomad.entity.PackCrossedEntity;
import com.branrod.crossednomad.entity.ScatteredCrossedEntity;
import com.branrod.crossednomad.pressure.PressureSettings;

import net.fabricmc.fabric.api.biome.v1.BiomeModifications;
import net.fabricmc.fabric.api.biome.v1.BiomeSelectors;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.SpawnGroup;
import net.minecraft.entity.SpawnLocationTypes;
import net.minecraft.entity.SpawnRestriction;
import net.minecraft.entity.mob.HostileEntity;
import net.minecraft.entity.attribute.DefaultAttributeContainer;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.util.Identifier;
import net.minecraft.world.Heightmap;

public final class ModEntities {
	public static final EntityType<ScatteredCrossedEntity> SCATTERED_CROSSED = registerType("scattered_crossed", ScatteredCrossedEntity::new);
	public static final EntityType<PackCrossedEntity> PACK_CROSSED = registerType("pack_crossed", PackCrossedEntity::new);
	public static final EntityType<HunterCrossedEntity> HUNTER_CROSSED = registerType("hunter_crossed", HunterCrossedEntity::new);
	public static final EntityType<NamedCrewCrossedEntity> NAMED_CREW_CROSSED = registerType("named_crew_crossed", NamedCrewCrossedEntity::new);

	private ModEntities() {
	}

	public static void register() {
		// Wilderness encounters stay rare relative to vanilla monsters. Default
		// group-size-adjusted weights yield about 90% Scattered individual mobs.
		int wildWeight = PressureSettings.getWildCrossedSpawnWeight();
		int packWeight = wildWeight == 0 ? 0 : Math.max(1, Math.round(wildWeight / 19.0F));
		int scatteredWeight = Math.max(0, wildWeight - packWeight);
		registerArchetype(SCATTERED_CROSSED, ScatteredCrossedEntity.createAttributes(), scatteredWeight, 1, PressureSettings.getMaxScatteredGroupSize());
		registerArchetype(PACK_CROSSED, PackCrossedEntity.createAttributes(), packWeight, 2, PressureSettings.getMaxPackGroupSize());
		registerArchetype(HUNTER_CROSSED, HunterCrossedEntity.createAttributes(), 0, 3, PressureSettings.getMaxHunterGroupSize());
		registerArchetype(NAMED_CREW_CROSSED, NamedCrewCrossedEntity.createAttributes(), 0, 4, PressureSettings.getMaxNamedCrewGroupSize());
	}

	private static <T extends Crossed> EntityType<T> registerType(String name, EntityType.EntityFactory<T> factory) {
		return Registry.register(
				Registries.ENTITY_TYPE,
				id(name),
				EntityType.Builder.create(factory, SpawnGroup.MONSTER)
						.dimensions(0.6F, 1.95F)
						.eyeHeight(1.74F)
						.maxTrackingRange(8)
						.build(null));
	}

	private static <T extends Crossed> void registerArchetype(
			EntityType<T> entityType,
			DefaultAttributeContainer.Builder attributes,
			int spawnWeight,
			int minGroupSize,
			int maxGroupSize) {
		FabricDefaultAttributeRegistry.register(entityType, attributes);
		SpawnRestriction.register(
				entityType,
				SpawnLocationTypes.ON_GROUND,
				Heightmap.Type.MOTION_BLOCKING_NO_LEAVES,
					HostileEntity::canSpawnInDark);
		if (spawnWeight <= 0 || maxGroupSize <= 0) {
			return;
		}

		minGroupSize = Math.max(1, Math.min(minGroupSize, maxGroupSize));
		BiomeModifications.addSpawn(
				BiomeSelectors.foundInOverworld(),
				SpawnGroup.MONSTER,
				entityType,
				spawnWeight,
				minGroupSize,
				maxGroupSize);
	}

	private static Identifier id(String path) {
		return Identifier.of(CrossedNomad.MOD_ID, path);
	}
}
