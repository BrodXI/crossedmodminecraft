package com.branrod.crossednomad.registry;

import com.branrod.crossednomad.CrossedNomad;
import com.branrod.crossednomad.structure.block.LogSeatEntity;
import com.branrod.crossednomad.entity.Crossed;
import com.branrod.crossednomad.entity.HunterCrossedEntity;
import com.branrod.crossednomad.entity.NamedCrewCrossedEntity;
import com.branrod.crossednomad.entity.PackCrossedEntity;
import com.branrod.crossednomad.entity.ScatteredCrossedEntity;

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

	public static final EntityType<LogSeatEntity> LOG_SEAT = Registry.register(Registries.ENTITY_TYPE, id("log_seat"),
			EntityType.Builder.<LogSeatEntity>create(LogSeatEntity::new, SpawnGroup.MISC)
					.dimensions(0.1F, 0.05F).passengerAttachments(0.0F).disableSaving().disableSummon().makeFireImmune()
					.maxTrackingRange(32).build(null));

	private ModEntities() {
	}

	public static void register() {
		// Nobody spawns through the biome lists: the population system decides who exists and where they are.
		registerArchetype(SCATTERED_CROSSED, ScatteredCrossedEntity.createAttributes());
		registerArchetype(PACK_CROSSED, PackCrossedEntity.createAttributes());
		registerArchetype(HUNTER_CROSSED, HunterCrossedEntity.createAttributes());
		registerArchetype(NAMED_CREW_CROSSED, NamedCrewCrossedEntity.createAttributes());
	}

	private static <T extends Crossed> EntityType<T> registerType(String name, EntityType.EntityFactory<T> factory) {
		return Registry.register(
				Registries.ENTITY_TYPE,
				id(name),
				EntityType.Builder.create(factory, SpawnGroup.MONSTER)
						.dimensions(0.6F, 1.95F)
						.eyeHeight(1.74F)
						// Without it they stand in a boat up to the ankles. A player sits this deep.
						.vehicleAttachment(-0.6F)
						.maxTrackingRange(8)
						.build(null));
	}

	private static <T extends Crossed> void registerArchetype(EntityType<T> entityType, DefaultAttributeContainer.Builder attributes) {
		FabricDefaultAttributeRegistry.register(entityType, attributes);
		// Day or night, lit or dark: Crossed are people and do not depend on darkness.
		SpawnRestriction.register(entityType, SpawnLocationTypes.ON_GROUND, Heightmap.Type.MOTION_BLOCKING_NO_LEAVES,
				HostileEntity::canSpawnIgnoreLightLevel);
	}

	private static Identifier id(String path) {
		return Identifier.of(CrossedNomad.MOD_ID, path);
	}
}
