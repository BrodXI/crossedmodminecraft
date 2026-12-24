package com.branrod.crossednomad.pressure;

import com.branrod.crossednomad.config.ConfigManager;
import com.branrod.crossednomad.config.CrossedNomadConfig;
import com.branrod.crossednomad.util.CrossedBlockBreakHelper.BreakTier;

public final class PressureSettings {
	private static final int MAX_SCALED_BREAK_TICKS = 2400;

	public static final int DEFAULT_RAID_INVESTIGATION_DURATION_TICKS = 9000;
	public static final int DEFAULT_RAID_MAX_DURATION_TICKS = 12000;

	private PressureSettings() {
	}

	public static boolean isCrossedSpawningEnabled() {
		return config().spawning.crossedSpawningEnabled;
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

	public static int getRaidInvestigationDurationTicks() {
		return DEFAULT_RAID_INVESTIGATION_DURATION_TICKS;
	}

	public static int getRaidMaxDurationTicks() {
		return DEFAULT_RAID_MAX_DURATION_TICKS;
	}

	public static boolean isRaidBlockDamageEnabled() {
		return config().raids.raidBlockDamageEnabled;
	}

	public static boolean isDebugLoggingEnabled() {
		return config().debug.debugLoggingEnabled;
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

	private static double conversionChance(double chance) {
		return isVillagerConversionEnabled() ? chance : 0.0D;
	}

	private static CrossedNomadConfig config() {
		return ConfigManager.get();
	}
}
