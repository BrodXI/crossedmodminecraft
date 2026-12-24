package com.branrod.crossednomad.config;

public final class CrossedNomadConfig {
	public Spawning spawning = new Spawning();
	public Targeting targeting = new Targeting();
	public BlockBreaking blockBreaking = new BlockBreaking();
	public TerrainTraversal terrainTraversal = new TerrainTraversal();
	public Trace trace = new Trace();
	public Heat heat = new Heat();
	public Disturbance disturbance = new Disturbance();
	public Hud hud = new Hud();
	public HuntingParties huntingParties = new HuntingParties();
	public HunterTracking hunterTracking = new HunterTracking();
	public NamedCrews namedCrews = new NamedCrews();
	public Raids raids = new Raids();
	public Debug debug = new Debug();

	public static CrossedNomadConfig createDefault() {
		CrossedNomadConfig config = new CrossedNomadConfig();
		config.validate();
		return config;
	}

	public void validate() {
		if (this.spawning == null) {
			this.spawning = new Spawning();
		}

		if (this.targeting == null) {
			this.targeting = new Targeting();
		}

		if (this.blockBreaking == null) {
			this.blockBreaking = new BlockBreaking();
		}

		if (this.terrainTraversal == null) {
			this.terrainTraversal = new TerrainTraversal();
		}

		if (this.trace == null) {
			this.trace = new Trace();
		}

		if (this.heat == null) {
			this.heat = new Heat();
		}

		if (this.disturbance == null) {
			this.disturbance = new Disturbance();
		}

		if (this.hud == null) {
			this.hud = new Hud();
		}

		if (this.huntingParties == null) {
			this.huntingParties = new HuntingParties();
		}

		if (this.hunterTracking == null) {
			this.hunterTracking = new HunterTracking();
		}

		if (this.namedCrews == null) {
			this.namedCrews = new NamedCrews();
		}

		if (this.raids == null) {
			this.raids = new Raids();
		}

		if (this.debug == null) {
			this.debug = new Debug();
		}

		this.spawning.validate();
		this.targeting.validate();
		this.blockBreaking.validate();
		this.terrainTraversal.validate();
		this.trace.validate();
		this.heat.validate();
		this.disturbance.validate();
		this.hud.validate();
		this.huntingParties.validate();
		this.hunterTracking.validate();
		this.namedCrews.validate();
		this.raids.validate();
		this.targeting.normalizePriorities();
		this.raids.raidMinHeat = Math.min(this.raids.raidMinHeat, (int) Math.floor(this.heat.maxHeat));
		this.raids.raidMinDisturbance = Math.min(this.raids.raidMinDisturbance, (int) Math.floor(this.disturbance.maxDisturbance));
	}

	private static int clampInt(int value, int defaultValue, int minimum, int maximum) {
		if (value < minimum || value > maximum) {
			return Math.max(minimum, Math.min(maximum, defaultValue));
		}

		return value;
	}

	private static double clampDouble(double value, double defaultValue, double minimum, double maximum) {
		if (!Double.isFinite(value) || value < minimum || value > maximum) {
			return Math.max(minimum, Math.min(maximum, defaultValue));
		}

		return value;
	}

	public static final class Spawning {
		public boolean crossedSpawningEnabled = true;
		/** Total wilderness Crossed spawn weight, split 90% Scattered / 10% Pack. */
		public int wildCrossedSpawnWeight = 19;
		public int scatteredSpawnWeight = 42;
		public int packSpawnWeight = 24;
		public int hunterSpawnWeight = 7;
		public int namedCrewSpawnWeight = 1;
		public int maxScatteredGroupSize = 2;
		public int maxPackGroupSize = 4;
		public int maxHunterGroupSize = 5;
		public int maxNamedCrewGroupSize = 7;

		private void validate() {
			this.wildCrossedSpawnWeight = clampInt(this.wildCrossedSpawnWeight, 19, 0, 100);
			this.scatteredSpawnWeight = clampInt(this.scatteredSpawnWeight, 42, 0, 200);
			this.packSpawnWeight = clampInt(this.packSpawnWeight, 24, 0, 200);
			this.hunterSpawnWeight = clampInt(this.hunterSpawnWeight, 7, 0, 100);
			this.namedCrewSpawnWeight = clampInt(this.namedCrewSpawnWeight, 1, 0, 50);
			this.maxScatteredGroupSize = clampInt(this.maxScatteredGroupSize, 2, 0, 8);
			this.maxPackGroupSize = clampInt(this.maxPackGroupSize, 4, 0, 10);
			this.maxHunterGroupSize = clampInt(this.maxHunterGroupSize, 5, 0, 12);
			this.maxNamedCrewGroupSize = clampInt(this.maxNamedCrewGroupSize, 7, 0, 12);
		}
	}

	public static final class Targeting {
		public int playerTargetPriority = 1;
		public int villagerTargetPriority = 3;
		public int animalTargetPriority = 6;
		public boolean villagerConversionEnabled = true;
		public double villagerConversionChanceScattered = 0.35D;
		public double villagerConversionChancePack = 0.45D;
		public double villagerConversionChanceHunter = 0.60D;
		public double villagerConversionChanceNamedCrew = 0.75D;
		public double villagerConversionChanceHuntLeader = 0.85D;

		private void validate() {
			this.playerTargetPriority = clampInt(this.playerTargetPriority, 1, 0, 16);
			this.villagerTargetPriority = clampInt(this.villagerTargetPriority, 3, 0, 20);
			this.animalTargetPriority = clampInt(this.animalTargetPriority, 6, 0, 24);
			this.villagerConversionChanceScattered = clampDouble(this.villagerConversionChanceScattered, 0.35D, 0.0D, 1.0D);
			this.villagerConversionChancePack = clampDouble(this.villagerConversionChancePack, 0.45D, 0.0D, 1.0D);
			this.villagerConversionChanceHunter = clampDouble(this.villagerConversionChanceHunter, 0.60D, 0.0D, 1.0D);
			this.villagerConversionChanceNamedCrew = clampDouble(this.villagerConversionChanceNamedCrew, 0.75D, 0.0D, 1.0D);
			this.villagerConversionChanceHuntLeader = clampDouble(this.villagerConversionChanceHuntLeader, 0.85D, 0.0D, 1.0D);
		}

		private void normalizePriorities() {
			this.villagerTargetPriority = Math.max(this.playerTargetPriority + 2, this.villagerTargetPriority);
			this.animalTargetPriority = Math.max(this.villagerTargetPriority + 2, this.animalTargetPriority);
		}
	}

	public static final class BlockBreaking {
		public boolean blockBreakingEnabled = true;
		public boolean breachPlannerEnabled = true;
		public double weakBlockBreakMultiplier = 1.0D;
		public double mediumBlockBreakMultiplier = 1.0D;
		public double strongBlockBreakMultiplier = 1.0D;
		public boolean groupBreachAssistEnabled = true;
		public int maxBreachScanRadius = 4;
		public int maxConsecutiveBreachBlocks = 3;
		public int breachRecoveryTicks = 100;
		public boolean allowWoodDoorOpening = true;
		public boolean allowCopperDoorOpening = true;
		public boolean allowIronDoorOpening = false;

		private void validate() {
			this.weakBlockBreakMultiplier = clampDouble(this.weakBlockBreakMultiplier, 1.0D, 0.0D, 8.0D);
			this.mediumBlockBreakMultiplier = clampDouble(this.mediumBlockBreakMultiplier, 1.0D, 0.0D, 8.0D);
			this.strongBlockBreakMultiplier = clampDouble(this.strongBlockBreakMultiplier, 1.0D, 0.0D, 8.0D);
			this.maxBreachScanRadius = clampInt(this.maxBreachScanRadius, 4, 0, 8);
			this.maxConsecutiveBreachBlocks = clampInt(this.maxConsecutiveBreachBlocks, 3, 1, 12);
			this.breachRecoveryTicks = clampInt(this.breachRecoveryTicks, 100, 20, 2400);
		}
	}

	public static final class TerrainTraversal {
		public boolean enabled = true;
		public int horizontalPlanRadius = 20;
		public int verticalPlanRange = 16;
		public int maxExpandedNodes = 768;
		public int maxActionsPerPlan = 64;
		public int replanCooldownTicks = 12;
		public int planTimeoutTicks = 240;
		public int maxSafeDrop = 3;
		public int buildBudgetRecoveryTicks = 600;
		public int scatteredBuildBudget = 4;
		public int packBuildBudget = 8;
		public int hunterBuildBudget = 16;
		public int namedCrewBuildBudget = 16;
		public int namedCrewBreacherBuildBudget = 24;

		private void validate() {
			this.horizontalPlanRadius = clampInt(this.horizontalPlanRadius, 20, 4, 32);
			this.verticalPlanRange = clampInt(this.verticalPlanRange, 16, 2, 24);
			this.maxExpandedNodes = clampInt(this.maxExpandedNodes, 768, 64, 4096);
			this.maxActionsPerPlan = clampInt(this.maxActionsPerPlan, 64, 4, 128);
			this.replanCooldownTicks = clampInt(this.replanCooldownTicks, 12, 1, 200);
			this.planTimeoutTicks = clampInt(this.planTimeoutTicks, 240, 20, 2400);
			this.maxSafeDrop = clampInt(this.maxSafeDrop, 3, 0, 8);
			this.buildBudgetRecoveryTicks = clampInt(this.buildBudgetRecoveryTicks, 600, 20, 24000);
			this.scatteredBuildBudget = clampInt(this.scatteredBuildBudget, 4, 0, 32);
			this.packBuildBudget = clampInt(this.packBuildBudget, 8, 0, 48);
			this.hunterBuildBudget = clampInt(this.hunterBuildBudget, 16, 0, 64);
			this.namedCrewBuildBudget = clampInt(this.namedCrewBuildBudget, 16, 0, 64);
			this.namedCrewBreacherBuildBudget = clampInt(this.namedCrewBreacherBuildBudget, 24, 0, 64);
			this.packBuildBudget = Math.max(this.scatteredBuildBudget, this.packBuildBudget);
			this.hunterBuildBudget = Math.max(this.packBuildBudget, this.hunterBuildBudget);
			this.namedCrewBuildBudget = Math.max(this.packBuildBudget, this.namedCrewBuildBudget);
			this.namedCrewBreacherBuildBudget = Math.max(this.namedCrewBuildBudget, this.namedCrewBreacherBuildBudget);
			this.maxActionsPerPlan = Math.min(this.maxActionsPerPlan, this.maxExpandedNodes);
			this.planTimeoutTicks = Math.max(this.planTimeoutTicks, this.replanCooldownTicks * 2);
		}
	}

	public static final class Trace {
		public boolean traceEnabled = true;
		public double maxTrace = 100.0D;
		public double traceSprintGain = 0.35D;
		public double traceCombatGain = 1.25D;
		public double traceDamageGain = 2.50D;
		public double traceBlockBreakGain = 1.10D;
		public double traceDecayRate = 0.05D;
		public double traceRainDecayMultiplier = 4.40D;
		public double traceWaterDecayMultiplier = 6.00D;

		private void validate() {
			this.maxTrace = clampDouble(this.maxTrace, 100.0D, 1.0D, 1000.0D);
			this.traceSprintGain = clampDouble(this.traceSprintGain, 0.35D, 0.0D, 25.0D);
			this.traceCombatGain = clampDouble(this.traceCombatGain, 1.25D, 0.0D, 50.0D);
			this.traceDamageGain = clampDouble(this.traceDamageGain, 2.50D, 0.0D, 50.0D);
			this.traceBlockBreakGain = clampDouble(this.traceBlockBreakGain, 1.10D, 0.0D, 50.0D);
			this.traceDecayRate = clampDouble(this.traceDecayRate, 0.05D, 0.0D, 10.0D);
			this.traceRainDecayMultiplier = clampDouble(this.traceRainDecayMultiplier, 4.40D, 0.0D, 20.0D);
			this.traceWaterDecayMultiplier = clampDouble(this.traceWaterDecayMultiplier, 6.00D, 0.0D, 20.0D);
		}
	}

	public static final class Heat {
		public boolean heatEnabled = true;
		public double maxHeat = 1000.0D;
		public double heatBlockPlaceGain = 1.50D;
		public double heatBlockBreakGain = 0.35D;
		public double heatTorchGain = 8.00D;
		public double heatChestGain = 14.00D;
		public double heatBedGain = 24.00D;
		public double heatFurnaceGain = 10.00D;
		public double heatKillGain = 8.00D;
		public double heatDecayRate = 1.00D;
		public int heatSpreadRadius = 2;

		private void validate() {
			this.maxHeat = clampDouble(this.maxHeat, 1000.0D, 1.0D, 1000.0D);
			this.heatBlockPlaceGain = clampDouble(this.heatBlockPlaceGain, 1.50D, 0.0D, 100.0D);
			this.heatBlockBreakGain = clampDouble(this.heatBlockBreakGain, 0.35D, 0.0D, 20.0D);
			this.heatTorchGain = clampDouble(this.heatTorchGain, 8.00D, 0.0D, 200.0D);
			this.heatChestGain = clampDouble(this.heatChestGain, 14.00D, 0.0D, 200.0D);
			this.heatBedGain = clampDouble(this.heatBedGain, 24.00D, 0.0D, 200.0D);
			this.heatFurnaceGain = clampDouble(this.heatFurnaceGain, 10.00D, 0.0D, 200.0D);
			this.heatKillGain = clampDouble(this.heatKillGain, 8.00D, 0.0D, 200.0D);
			this.heatDecayRate = clampDouble(this.heatDecayRate, 1.00D, 0.0D, 20.0D);
			this.heatSpreadRadius = clampInt(this.heatSpreadRadius, 2, 0, 6);
		}
	}

	public static final class Disturbance {
		public boolean disturbanceEnabled = true;
		public double maxDisturbance = 1000.0D;
		public double disturbanceDeathGain = 12.00D;
		public double disturbanceExplosionGain = 90.00D;
		public double disturbanceBellGain = 22.00D;
		public double disturbanceCrossedBreakingGain = 14.00D;
		public double disturbanceDecayRate = 1.00D;
		public int disturbanceSpreadRadius = 3;

		private void validate() {
			this.maxDisturbance = clampDouble(this.maxDisturbance, 1000.0D, 1.0D, 1000.0D);
			this.disturbanceDeathGain = clampDouble(this.disturbanceDeathGain, 12.00D, 0.0D, 200.0D);
			this.disturbanceExplosionGain = clampDouble(this.disturbanceExplosionGain, 90.00D, 0.0D, 500.0D);
			this.disturbanceBellGain = clampDouble(this.disturbanceBellGain, 22.00D, 0.0D, 200.0D);
			this.disturbanceCrossedBreakingGain = clampDouble(this.disturbanceCrossedBreakingGain, 14.00D, 0.0D, 200.0D);
			this.disturbanceDecayRate = clampDouble(this.disturbanceDecayRate, 1.00D, 0.0D, 20.0D);
			this.disturbanceSpreadRadius = clampInt(this.disturbanceSpreadRadius, 3, 0, 6);
		}
	}

	public static final class Hud {
		public boolean hudEnabled = true;
		public boolean showTraceHud = true;
		public boolean showHeatHud = true;
		public boolean showDisturbanceHud = true;
		public int hudX = 8;
		public int hudY = -72;

		private void validate() {
			this.hudX = clampInt(this.hudX, 8, -512, 512);
			this.hudY = clampInt(this.hudY, -72, -512, 512);
		}
	}

	public static final class HuntingParties {
		public boolean huntingPartiesEnabled = true;
		public int huntingPartyCooldownTicks = 24000;
		public int huntingPartyMinSpawnDistance = 56;
		public int huntingPartyMaxSpawnDistance = 96;
		public int maxHuntingPartySize = 12;
		public int maxActiveHuntingParties = 3;
		public boolean huntingPartyLeaderEnabled = true;
		public boolean huntingPartyAutoTriggerEnabled = true;

		private void validate() {
			this.huntingPartyCooldownTicks = clampInt(this.huntingPartyCooldownTicks, 24000, 1200, 96000);
			this.huntingPartyMinSpawnDistance = clampInt(this.huntingPartyMinSpawnDistance, 56, 32, 160);
			this.huntingPartyMaxSpawnDistance = clampInt(this.huntingPartyMaxSpawnDistance, 96, this.huntingPartyMinSpawnDistance + 8, 224);
			this.maxHuntingPartySize = clampInt(this.maxHuntingPartySize, 12, 1, 24);
			this.maxActiveHuntingParties = clampInt(this.maxActiveHuntingParties, 3, 1, 12);
		}
	}

	public static final class HunterTracking {
		public boolean hunterTrackingEnabled = true;
		public boolean activitySignsEnabled = true;
		public int activitySignMaxAgeTicks = 14000;
		public int hunterSearchDurationTicks = 520;
		public int hunterActivityScanIntervalTicks = 80;

		private void validate() {
			this.activitySignMaxAgeTicks = clampInt(this.activitySignMaxAgeTicks, 14000, 200, 24000);
			this.hunterSearchDurationTicks = clampInt(this.hunterSearchDurationTicks, 520, 100, 6000);
			this.hunterActivityScanIntervalTicks = clampInt(this.hunterActivityScanIntervalTicks, 80, 20, 1200);
		}
	}

	public static final class NamedCrews {
		public boolean namedCrewsEnabled = true;
		public boolean crewRolesEnabled = true;
		public boolean crewLeaderEnabled = true;
		public boolean crewHierarchyEnabled = true;
		/** Share of Named crews led by the Brute. */
		public double bruteLeaderChance = 0.25D;
		public boolean rangedCrossedEnabled = true;
		public boolean rangedAmmoLimitEnabled = true;
		public boolean leaderRangedSupportEnabled = false;

		private void validate() {
			this.bruteLeaderChance = clampDouble(this.bruteLeaderChance, 0.25D, 0.0D, 1.0D);
		}
	}

	public static final class Raids {
		public boolean raidsEnabled = true;
		public int raidCooldownTicks = 48000;
		public int raidMinHeat = 300;
		public int raidMinDisturbance = 300;
		public int maxRaidSize = 16;
		public int maxActiveRaids = 2;
		public boolean raidBlockDamageEnabled = true;
		public boolean raidVillageTargetingEnabled = true;
		public boolean raidBaseTargetingEnabled = true;

		private void validate() {
			this.raidCooldownTicks = clampInt(this.raidCooldownTicks, 48000, 2400, 144000);
			this.raidMinHeat = clampInt(this.raidMinHeat, 300, 0, 1000);
			this.raidMinDisturbance = clampInt(this.raidMinDisturbance, 300, 0, 1000);
			this.maxRaidSize = clampInt(this.maxRaidSize, 16, 3, 24);
			this.maxActiveRaids = clampInt(this.maxActiveRaids, 2, 1, 8);
		}
	}

	public static final class Debug {
		public boolean debugLoggingEnabled = false;
		public boolean debugPressureCommandsEnabled = true;
		public boolean debugRaidCommandsEnabled = true;
		public boolean debugHuntCommandsEnabled = true;
		public boolean debugActivityCommandsEnabled = true;

		private void validate() {
		}
	}
}
