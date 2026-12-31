package com.branrod.crossednomad;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.branrod.crossednomad.cohesion.CrewCohesionManager;
import com.branrod.crossednomad.command.CrossedNomadCommands;
import com.branrod.crossednomad.config.ConfigManager;
import com.branrod.crossednomad.debug.CrossedDebugManager;
import com.branrod.crossednomad.entity.ai.CrossedTraversalGoal;
import com.branrod.crossednomad.entity.ai.PlayerMovementRecorderService;
import com.branrod.crossednomad.marking.BaseMarkings;
import com.branrod.crossednomad.network.ModNetworking;
import com.branrod.crossednomad.population.PopulationDirector;
import com.branrod.crossednomad.pressure.ActivitySignManager;
import com.branrod.crossednomad.pressure.VillagerConversionManager;
import com.branrod.crossednomad.raid.CrossedRaidManager;
import com.branrod.crossednomad.registry.ModBlocks;
import com.branrod.crossednomad.registry.ModEntities;
import com.branrod.crossednomad.registry.ModItems;
import com.branrod.crossednomad.util.CrossedTerrainCoordinator;
import com.branrod.crossednomad.util.ParkourTerrainRevision;
import com.branrod.crossednomad.village.VillagePressureManager;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;

public final class CrossedNomad implements ModInitializer {
	public static final String MOD_ID = "crossed_nomad";
	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

	@Override
	public void onInitialize() {
		LOGGER.info("Initializing Crossed Nomad");
		ConfigManager.load();
		ModEntities.register();
		ModItems.register();
		ModBlocks.register();
		BaseMarkings.register();
		ModNetworking.registerCommon();
		ActivitySignManager.register();
		VillagerConversionManager.register();
		VillagePressureManager.register();
		CrewCohesionManager.register();
		CrossedRaidManager.register();
		com.branrod.crossednomad.raid.RaidDestruction.register();
		com.branrod.crossednomad.entity.BodyLanguage.register();
		PopulationDirector.register();
		com.branrod.crossednomad.boat.BoatCrossings.register();
		CrossedTerrainCoordinator.register();
		ParkourTerrainRevision.register();
		CrossedDebugManager.register();
		PlayerMovementRecorderService.register();
		CrossedNomadCommands.register();
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			CrossedTerrainCoordinator.clear(server);
			CrossedTraversalGoal.clearPlannerBudget();
		});
	}
}
