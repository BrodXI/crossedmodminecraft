package com.branrod.crossednomad.pressure;

import com.branrod.crossednomad.config.ConfigManager;
import com.branrod.crossednomad.config.CrossedNomadConfig;
import com.branrod.crossednomad.util.CrossedBlockBreakHelper.BreakTier;

public final class PressureSettings {
	private static final int MAX_SCALED_BREAK_TICKS = 2400;

	public static final int DEFAULT_AREA_DEBUG_RADIUS = 2;
	public static final int DEFAULT_RAID_MIN_SPAWN_DISTANCE = 72;
	public static final int DEFAULT_RAID_MAX_SPAWN_DISTANCE = 128;
	public static final int DEFAULT_RAID_TARGET_SCAN_CHUNK_RADIUS = 3;
	public static final int DEFAULT_RAID_VILLAGE_SCAN_RADIUS = 24;
	public static final int DEFAULT_RAID_INVESTIGATION_DURATION_TICKS = 9000;
	public static final int DEFAULT_RAID_MAX_DURATION_TICKS = 12000;

	private PressureSettings() {
	}

	public static boolean isCrossedSpawningEnabled() {
		return config().spawning.crossedSpawningEnabled;
	}

	public static int getWildCrossedSpawnWeight() {
		return isCrossedSpawningEnabled() ? config().spawning.wildCrossedSpawnWeight : 0;
	}

	public static int getScatteredSpawnWeight() {
		return isCrossedSpawningEnabled() ? config().spawning.scatteredSpawnWeight : 0;
	}

	public static int getPackSpawnWeight() {
		return isCrossedSpawningEnabled() ? config().spawning.packSpawnWeight : 0;
	}

	public static int getHunterSpawnWeight() {
		return isCrossedSpawningEnabled() ? config().spawning.hunterSpawnWeight : 0;
	}

	public static int getNamedCrewSpawnWeight() {
		return isCrossedSpawningEnabled() && isNamedCrewsEnabled() ? config().spawning.namedCrewSpawnWeight : 0;
	}

	public static int getMaxScatteredGroupSize() {
		return config().spawning.maxScatteredGroupSize;
	}

	public static int getMaxPackGroupSize() {
		return config().spawning.maxPackGroupSize;
	}

	public static int getMaxHunterGroupSize() {
		return config().spawning.maxHunterGroupSize;
	}

	public static int getMaxNamedCrewGroupSize() {
		return isNamedCrewsEnabled() ? config().spawning.maxNamedCrewGroupSize : 0;
	}

	public static int getPlayerTargetPriority() {
		return config().targeting.playerTargetPriority;
	}

	public static int getVillagerTargetPriority() {
		return config().targeting.villagerTargetPriority;
	}

	public static int getAnimalTargetPriority() {
		return config().targeting.animalTargetPriority;
	}

	public static boolean isVillagerConversionEnabled() {
		return config().targeting.villagerConversionEnabled;
	}

	public static double getVillagerConversionChanceScattered() {
		return conversionChance(config().targeting.villagerConversionChanceScattered);
	}

	public static double getVillagerConversionChancePack() {
		return conversionChance(config().targeting.villagerConversionChancePack);
	}

	public static double getVillagerConversionChanceHunter() {
		return conversionChance(config().targeting.villagerConversionChanceHunter);
	}

	public static double getVillagerConversionChanceNamedCrew() {
		return conversionChance(config().targeting.villagerConversionChanceNamedCrew);
	}

	public static double getVillagerConversionChanceHuntLeader() {
		return conversionChance(config().targeting.villagerConversionChanceHuntLeader);
	}

	public static boolean isBlockBreakingEnabled() {
		return config().blockBreaking.blockBreakingEnabled;
	}

	public static boolean isBreachPlannerEnabled() {
		return isBlockBreakingEnabled() && config().blockBreaking.breachPlannerEnabled;
	}

	public static boolean isGroupBreachAssistEnabled() {
		return isBlockBreakingEnabled() && config().blockBreaking.groupBreachAssistEnabled;
	}

	public static int getMaxBreachScanRadius() {
		return config().blockBreaking.maxBreachScanRadius;
	}

	public static int getMaxConsecutiveBreachBlocks() {
		return config().blockBreaking.maxConsecutiveBreachBlocks;
	}

	public static int getBreachRecoveryTicks() {
		return config().blockBreaking.breachRecoveryTicks;
	}

	public static boolean canOpenWoodDoors() {
		return isBlockBreakingEnabled() && config().blockBreaking.allowWoodDoorOpening;
	}

	public static boolean canOpenCopperDoors() {
		return isBlockBreakingEnabled() && config().blockBreaking.allowCopperDoorOpening;
	}

	public static boolean canOpenIronDoors() {
		return isBlockBreakingEnabled() && config().blockBreaking.allowIronDoorOpening;
	}

	public static boolean isTerrainTraversalEnabled() {
		return config().terrainTraversal.enabled;
	}

	public static int getTerrainHorizontalPlanRadius() {
		return config().terrainTraversal.horizontalPlanRadius;
	}

	public static int getTerrainVerticalPlanRange() {
		return config().terrainTraversal.verticalPlanRange;
	}

	public static int getTerrainMaxExpandedNodes() {
		return config().terrainTraversal.maxExpandedNodes;
	}

	public static int getTerrainMaxActionsPerPlan() {
		return config().terrainTraversal.maxActionsPerPlan;
	}

	public static int getTerrainReplanCooldownTicks() {
		return config().terrainTraversal.replanCooldownTicks;
	}

	public static int getTerrainPlanTimeoutTicks() {
		return config().terrainTraversal.planTimeoutTicks;
	}

	public static int getTerrainMaxSafeDrop() {
		return config().terrainTraversal.maxSafeDrop;
	}

	public static int getTerrainBuildBudgetRecoveryTicks() {
		return config().terrainTraversal.buildBudgetRecoveryTicks;
	}

	public static int getScatteredBuildBudget() {
		return config().terrainTraversal.scatteredBuildBudget;
	}

	public static int getPackBuildBudget() {
		return config().terrainTraversal.packBuildBudget;
	}

	public static int getHunterBuildBudget() {
		return config().terrainTraversal.hunterBuildBudget;
	}

	public static int getNamedCrewBuildBudget() {
		return config().terrainTraversal.namedCrewBuildBudget;
	}

	public static int getNamedCrewBreacherBuildBudget() {
		return config().terrainTraversal.namedCrewBreacherBuildBudget;
	}

	public static int applyBreakMultiplier(BreakTier tier, int ticks) {
		if (!isBlockBreakingEnabled()) {
			return ticks;
		}

		double multiplier = switch (tier) {
			case WEAK -> config().blockBreaking.weakBlockBreakMultiplier;
			case MEDIUM -> config().blockBreaking.mediumBlockBreakMultiplier;
			case STRONG -> config().blockBreaking.strongBlockBreakMultiplier;
			default -> 1.0D;
		};

		if (multiplier <= 0.0D) {
			return Integer.MAX_VALUE;
		}

		return Math.max(1, Math.min(MAX_SCALED_BREAK_TICKS, (int) Math.round(ticks / multiplier)));
	}

	public static boolean isTraceEnabled() {
		return config().trace.traceEnabled;
	}

	public static double getMaxTrace() {
		return config().trace.maxTrace;
	}

	public static double getTraceSprintGain() {
		return config().trace.traceSprintGain;
	}

	public static double getTraceCombatGain() {
		return config().trace.traceCombatGain;
	}

	public static double getTraceDamageGain() {
		return config().trace.traceDamageGain;
	}

	public static double getTraceBlockBreakGain() {
		return config().trace.traceBlockBreakGain;
	}

	public static double getTraceDecayRate() {
		return config().trace.traceDecayRate;
	}

	public static double getTraceRainDecayMultiplier() {
		return config().trace.traceRainDecayMultiplier;
	}

	public static double getTraceWaterDecayMultiplier() {
		return config().trace.traceWaterDecayMultiplier;
	}

	public static int getTraceResidueSpreadRadius() {
		return isTraceEnabled() ? 1 : 0;
	}

	public static boolean isHeatEnabled() {
		return config().heat.heatEnabled;
	}

	public static double getMaxHeat() {
		return config().heat.maxHeat;
	}

	public static double getHeatBlockPlaceGain() {
		return config().heat.heatBlockPlaceGain;
	}

	public static double getHeatBlockBreakGain() {
		return config().heat.heatBlockBreakGain;
	}

	public static double getHeatTorchGain() {
		return config().heat.heatTorchGain;
	}

	public static double getHeatChestGain() {
		return config().heat.heatChestGain;
	}

	public static double getHeatBedGain() {
		return config().heat.heatBedGain;
	}

	public static double getHeatFurnaceGain() {
		return config().heat.heatFurnaceGain;
	}

	public static double getHeatKillGain() {
		return config().heat.heatKillGain;
	}

	public static double getHeatDecayRate() {
		return config().heat.heatDecayRate;
	}

	public static int getHeatSpreadRadius() {
		return isHeatEnabled() ? config().heat.heatSpreadRadius : 0;
	}

	public static boolean isDisturbanceEnabled() {
		return config().disturbance.disturbanceEnabled;
	}

	public static double getMaxDisturbance() {
		return config().disturbance.maxDisturbance;
	}

	public static double getDisturbanceDeathGain() {
		return config().disturbance.disturbanceDeathGain;
	}

	public static double getDisturbanceExplosionGain() {
		return config().disturbance.disturbanceExplosionGain;
	}

	public static double getDisturbanceBellGain() {
		return config().disturbance.disturbanceBellGain;
	}

	public static double getDisturbanceCrossedBreakingGain() {
		return config().disturbance.disturbanceCrossedBreakingGain;
	}

	public static double getDisturbanceDecayRate() {
		return config().disturbance.disturbanceDecayRate;
	}

	public static int getDisturbanceSpreadRadius() {
		return isDisturbanceEnabled() ? config().disturbance.disturbanceSpreadRadius : 0;
	}

	public static boolean isHudEnabled() {
		return config().hud.hudEnabled;
	}

	public static boolean shouldShowTraceHud() {
		return config().hud.showTraceHud;
	}

	public static boolean shouldShowHeatHud() {
		return config().hud.showHeatHud;
	}

	public static boolean shouldShowDisturbanceHud() {
		return config().hud.showDisturbanceHud;
	}

	public static int getHudX() {
		return config().hud.hudX;
	}

	public static int getHudY() {
		return config().hud.hudY;
	}

	public static boolean areHuntingPartiesEnabled() {
		return config().huntingParties.huntingPartiesEnabled;
	}

	public static boolean isHuntingPartyAutoTriggerEnabled() {
		return areHuntingPartiesEnabled() && config().huntingParties.huntingPartyAutoTriggerEnabled;
	}

	public static int getHuntingPartyMinCooldownTicks() {
		return Math.max(1200, getHuntingPartyMaxCooldownTicks() / 2);
	}

	public static int getHuntingPartyMaxCooldownTicks() {
		return config().huntingParties.huntingPartyCooldownTicks;
	}

	public static int getHuntingPartyMinSpawnDistance() {
		return config().huntingParties.huntingPartyMinSpawnDistance;
	}

	public static int getHuntingPartyMaxSpawnDistance() {
		return config().huntingParties.huntingPartyMaxSpawnDistance;
	}

	public static int getHuntingPartyMaxGroupSize() {
		return config().huntingParties.maxHuntingPartySize;
	}

	public static int getHuntingPartyMaxActive() {
		return config().huntingParties.maxActiveHuntingParties;
	}

	public static boolean isHuntingPartyLeaderEnabled() {
		return areHuntingPartiesEnabled() && config().huntingParties.huntingPartyLeaderEnabled;
	}

	public static boolean isHunterTrackingEnabled() {
		return config().hunterTracking.hunterTrackingEnabled;
	}

	public static boolean isActivitySignsEnabled() {
		return isHunterTrackingEnabled() && config().hunterTracking.activitySignsEnabled;
	}

	public static int getActivitySignMaxAgeTicks() {
		return config().hunterTracking.activitySignMaxAgeTicks;
	}

	public static int getHunterSearchDurationTicks() {
		return config().hunterTracking.hunterSearchDurationTicks;
	}

	public static int getHunterActivityScanIntervalTicks() {
		return config().hunterTracking.hunterActivityScanIntervalTicks;
	}

	public static boolean isNamedCrewsEnabled() {
		return config().namedCrews.namedCrewsEnabled;
	}

	public static boolean areCrewRolesEnabled() {
		return config().namedCrews.crewRolesEnabled;
	}

	public static boolean isCrewLeaderEnabled() {
		return areCrewRolesEnabled() && config().namedCrews.crewLeaderEnabled;
	}

	/** Individual crew grades, leader orders and succession. Off restores the older flat crews. */
	public static boolean isCrewHierarchyEnabled() {
		return isCrewLeaderEnabled() && config().namedCrews.crewHierarchyEnabled;
	}

	public static double getBruteLeaderChance() {
		return config().namedCrews.bruteLeaderChance;
	}

	public static boolean isRangedCrossedEnabled() {
		return areCrewRolesEnabled() && config().namedCrews.rangedCrossedEnabled;
	}

	public static boolean isRangedAmmoLimitEnabled() {
		return config().namedCrews.rangedAmmoLimitEnabled;
	}

	public static boolean isLeaderRangedSupportEnabled() {
		return config().namedCrews.leaderRangedSupportEnabled;
	}

	public static boolean areRaidsEnabled() {
		return config().raids.raidsEnabled;
	}

	public static int getRaidMinCooldownTicks() {
		return Math.max(2400, getRaidMaxCooldownTicks() / 2);
	}

	public static int getRaidMaxCooldownTicks() {
		return config().raids.raidCooldownTicks;
	}

	public static int getRaidMinHeat() {
		return config().raids.raidMinHeat;
	}

	public static int getRaidMinDisturbance() {
		return config().raids.raidMinDisturbance;
	}

	public static int getRaidMinSpawnDistance() {
		return DEFAULT_RAID_MIN_SPAWN_DISTANCE;
	}

	public static int getRaidMaxSpawnDistance() {
		return DEFAULT_RAID_MAX_SPAWN_DISTANCE;
	}

	public static int getRaidMaxGroupSize() {
		return config().raids.maxRaidSize;
	}

	public static int getRaidMaxActive() {
		return config().raids.maxActiveRaids;
	}

	public static int getRaidTargetScanChunkRadius() {
		return DEFAULT_RAID_TARGET_SCAN_CHUNK_RADIUS;
	}

	public static int getRaidVillageScanRadius() {
		return DEFAULT_RAID_VILLAGE_SCAN_RADIUS;
	}

	public static int getRaidInvestigationDurationTicks() {
		return DEFAULT_RAID_INVESTIGATION_DURATION_TICKS;
	}

	public static int getRaidMaxDurationTicks() {
		return DEFAULT_RAID_MAX_DURATION_TICKS;
	}

	public static boolean isRaidBlockDamageEnabled() {
		return config().raids.raidBlockDamageEnabled;
	}

	public static boolean isRaidVillageTargetingEnabled() {
		return areRaidsEnabled() && config().raids.raidVillageTargetingEnabled;
	}

	public static boolean isRaidBaseTargetingEnabled() {
		return areRaidsEnabled() && config().raids.raidBaseTargetingEnabled;
	}

	public static boolean isDebugLoggingEnabled() {
		return config().debug.debugLoggingEnabled;
	}

	public static boolean areDebugPressureCommandsEnabled() {
		return config().debug.debugPressureCommandsEnabled;
	}

	public static boolean areDebugRaidCommandsEnabled() {
		return config().debug.debugRaidCommandsEnabled;
	}

	public static boolean areDebugHuntCommandsEnabled() {
		return config().debug.debugHuntCommandsEnabled;
	}

	public static boolean areDebugActivityCommandsEnabled() {
		return config().debug.debugActivityCommandsEnabled;
	}

	public static int getAreaDebugRadius() {
		return DEFAULT_AREA_DEBUG_RADIUS;
	}

	private static double conversionChance(double chance) {
		return isVillagerConversionEnabled() ? chance : 0.0D;
	}

	private static CrossedNomadConfig config() {
		return ConfigManager.get();
	}
}
