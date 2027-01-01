package com.branrod.crossednomad.config;

public final class CrossedNomadConfig {
	public Spawning spawning = new Spawning();
	public Population population = new Population();
	public Villages villages = new Villages();
	public Targeting targeting = new Targeting();
	public BlockBreaking blockBreaking = new BlockBreaking();
	public TerrainTraversal terrainTraversal = new TerrainTraversal();
	public HunterTracking hunterTracking = new HunterTracking();
	public NamedCrews namedCrews = new NamedCrews();
	public Raids raids = new Raids();
	public Warnings warnings = new Warnings();
	public Watching watching = new Watching();
	public Camps camps = new Camps();
	public Heat heat = new Heat();
	public Economy economy = new Economy();
	public Progression progression = new Progression();
	public RaidDestruction raidDestruction = new RaidDestruction();
	public Menu menu = new Menu();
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

		if (this.population == null) {
			this.population = new Population();
		}

		if (this.villages == null) {
			this.villages = new Villages();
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

		if (this.hunterTracking == null) {
			this.hunterTracking = new HunterTracking();
		}

		if (this.namedCrews == null) {
			this.namedCrews = new NamedCrews();
		}

		if (this.raids == null) {
			this.raids = new Raids();
		}

		if (this.warnings == null) {
			this.warnings = new Warnings();
		}

		if (this.heat == null) {
			this.heat = new Heat();
		}
		if (this.watching == null) {
			this.watching = new Watching();
		}
		if (this.camps == null) {
			this.camps = new Camps();
		}

		if (this.menu == null) {
			this.menu = new Menu();
		}
		if (this.debug == null) {
			this.debug = new Debug();
		}

		if (this.economy == null) { this.economy = new Economy(); }
		if (this.progression == null) { this.progression = new Progression(); }
		if (this.raidDestruction == null) { this.raidDestruction = new RaidDestruction(); }

		this.spawning.validate();
		this.population.validate();
		this.villages.validate();
		this.targeting.validate();
		this.blockBreaking.validate();
		this.terrainTraversal.validate();
		this.hunterTracking.validate();
		this.namedCrews.validate();
		this.raids.validate();
		this.warnings.validate();
		this.watching.validate();
		this.camps.validate();
		this.heat.validate();
		this.economy.validate();
		this.progression.validate();
		this.raidDestruction.validate();
		this.targeting.normalizePriorities();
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
		/** Master switch for the living population. Existing Crossed stay; nobody new appears. */
		public boolean crossedSpawningEnabled = true;

		private void validate() {
		}
	}

	/** Who lives where, and how the world refills after losses. */
	public static final class Population {
		/** Groups an ordinary 512x512 region supports. Biomes scale it; oceans support none. */
		public double groupsPerRegion = 5.5D;
		/** Relative odds of each group size when a region is first populated. */
		public double loneWeight = 20.0D;
		public double smallGroupWeight = 40.0D;
		public double packWeight = 25.0D;
		public double largePackWeight = 10.0D;
		public double hordeWeight = 4.0D;
		public double crewWeight = 1.0D;
		/** Scales how often Hunters turn up in ordinary groups. */
		public double hunterChanceMultiplier = 1.0D;
		/** Nobody starts out closer than this to a player. */
		public int minStartDistance = 224;
		/** Groups per region per day that wander in from beyond the known world while a region is empty. */
		public double replenishPerDay = 0.10D;
		/** Newcomers never appear closer than this to a player. */
		public int replenishMinDistance = 800;
		/** Days until a cleared region stops scaring newcomers off by half. */
		public double lossMemoryDays = 5.0D;
		/** Average simulated walking speed in blocks per tick. */
		public double travelSpeed = 0.055D;
		/** Physical Crossed allowed around one player, and on the whole server. */
		public int maxPhysicalPerPlayer = 60;
		public int maxPhysicalTotal = 150;
		/** Groups never become physical closer to a player than this, seen or not. */
		public int minAppearDistance = 48;
		/** Simulated group updates per five seconds. */
		public int groupUpdatesPerStep = 64;
		public int maxPopulation = 12000;

		private void validate() {
			this.groupsPerRegion = clampDouble(this.groupsPerRegion, 5.5D, 0.0D, 12.0D);
			this.loneWeight = clampDouble(this.loneWeight, 20.0D, 0.0D, 1000.0D);
			this.smallGroupWeight = clampDouble(this.smallGroupWeight, 40.0D, 0.0D, 1000.0D);
			this.packWeight = clampDouble(this.packWeight, 25.0D, 0.0D, 1000.0D);
			this.largePackWeight = clampDouble(this.largePackWeight, 10.0D, 0.0D, 1000.0D);
			this.hordeWeight = clampDouble(this.hordeWeight, 4.0D, 0.0D, 1000.0D);
			this.crewWeight = clampDouble(this.crewWeight, 1.0D, 0.0D, 1000.0D);
			this.hunterChanceMultiplier = clampDouble(this.hunterChanceMultiplier, 1.0D, 0.0D, 5.0D);
			this.minStartDistance = clampInt(this.minStartDistance, 224, 96, 1024);
			this.replenishPerDay = clampDouble(this.replenishPerDay, 0.10D, 0.0D, 10.0D);
			this.replenishMinDistance = clampInt(this.replenishMinDistance, 800, 256, 4096);
			this.lossMemoryDays = clampDouble(this.lossMemoryDays, 5.0D, 0.1D, 100.0D);
			this.travelSpeed = clampDouble(this.travelSpeed, 0.055D, 0.005D, 0.25D);
			this.maxPhysicalPerPlayer = clampInt(this.maxPhysicalPerPlayer, 60, 0, 300);
			this.maxPhysicalTotal = clampInt(this.maxPhysicalTotal, 150, 0, 1000);
			this.minAppearDistance = clampInt(this.minAppearDistance, 48, 24, 160);
			this.groupUpdatesPerStep = clampInt(this.groupUpdatesPerStep, 64, 8, 2000);
			this.maxPopulation = clampInt(this.maxPopulation, 12000, 0, 100000);
		}
	}

	/** Newly generated villages and what happens to them afterwards. */
	public static final class Villages {
		/** Share of newly generated villages that are abandoned and occupied. */
		public double overrunChance = 0.90D;
		public boolean replaceZombieVillagers = true;
		public double occupantsPerHouse = 0.9D;
		public int minOccupants = 4;
		public int maxOccupants = 40;
		/** Share of larger overrun villages that a Named crew runs. */
		public double headquartersChance = 0.15D;
		public boolean invasionsEnabled = true;
		/** Whether villages can fall while nobody is there. Never applies to villages older than this system. */
		public boolean offscreenInvasions = true;
		/** Daily chance that new settlers move into a cleared, quiet village. */
		public double resettleChancePerDay = 0.03D;

		private void validate() {
			this.overrunChance = clampDouble(this.overrunChance, 0.90D, 0.0D, 1.0D);
			this.occupantsPerHouse = clampDouble(this.occupantsPerHouse, 0.9D, 0.0D, 5.0D);
			this.minOccupants = clampInt(this.minOccupants, 4, 0, 60);
			this.maxOccupants = clampInt(this.maxOccupants, 40, this.minOccupants, 100);
			this.headquartersChance = clampDouble(this.headquartersChance, 0.15D, 0.0D, 1.0D);
			this.resettleChancePerDay = clampDouble(this.resettleChancePerDay, 0.03D, 0.0D, 1.0D);
		}
	}

	/** Deliberate attacks. There is no timer: a leader needs a witness, people and a reason. {@link Heat} only sways one who has them. */
	public static final class Raids {
		public boolean raidsEnabled = true;
		public int minRaidMembers = 5;
		public int maxRaidSize = 16;
		public int maxActiveRaids = 2;
		/** How sure a leader has to be. Higher means fewer raids. */
		public double raidCaution = 1.0D;
		/** How far a leader trusts a home that was only watched from hiding, 0 to 1. Meeting its owner counts 0.8. */
		public double silentGlimpseTrust = 0.55D;
		/** How far a leader will march for a target, in blocks. */
		public int maxRaidDistance = 1800;
		/** A crew rests at least and at most this many days after an attack, longer after losses. */
		public double minRecoveryDays = 6.0D;
		public double maxRecoveryDays = 14.0D;
		public boolean raidBlockDamageEnabled = true;
		public boolean raidBaseTargetingEnabled = true;

		private void validate() {
			this.minRaidMembers = clampInt(this.minRaidMembers, 5, 2, 24);
			this.maxRaidSize = clampInt(this.maxRaidSize, 16, this.minRaidMembers, 50);
			this.maxActiveRaids = clampInt(this.maxActiveRaids, 2, 1, 8);
			this.raidCaution = clampDouble(this.raidCaution, 1.0D, 0.25D, 10.0D);
			this.silentGlimpseTrust = clampDouble(this.silentGlimpseTrust, 0.55D, 0.0D, 1.0D);
			this.maxRaidDistance = clampInt(this.maxRaidDistance, 1800, 128, 10000);
			this.minRecoveryDays = clampDouble(this.minRecoveryDays, 6.0D, 0.0D, 100.0D);
			this.maxRecoveryDays = clampDouble(this.maxRecoveryDays, 14.0D, this.minRecoveryDays, 200.0D);
		}
	}

	/** How a leader announces an attack by marking the base first. */
	public static final class Warnings {
		public boolean warningsEnabled = true;
		/** Chance that the raid comes without any warning. */
		public double hunterNoWarningChance = 0.12D;
		public double namedNoWarningChance = 0.05D;
		/** Nights on which the base is marked. The raid follows on the night after. */
		public int hunterMarkingNights = 3;
		public int namedMarkingNights = 3;
		/** Chance that the last visit leaves a head on a stake. */
		public double hunterStakeChance = 0.15D;
		public double namedStakeChance = 0.40D;

		private void validate() {
			this.hunterNoWarningChance = clampDouble(this.hunterNoWarningChance, 0.12D, 0.0D, 1.0D);
			this.namedNoWarningChance = clampDouble(this.namedNoWarningChance, 0.05D, 0.0D, 1.0D);
			this.hunterMarkingNights = clampInt(this.hunterMarkingNights, 3, 1, 7);
			this.namedMarkingNights = clampInt(this.namedMarkingNights, 3, 1, 7);
			this.hunterStakeChance = clampDouble(this.hunterStakeChance, 0.15D, 0.0D, 1.0D);
			this.namedStakeChance = clampDouble(this.namedStakeChance, 0.40D, 0.0D, 1.0D);
		}
	}

	/** What the Crossed hold against a survivor for the people they lost to them. Only a leader who already knows
	 * that survivor's base acts on it, so it never finds anybody. */
	public static final class Heat {
		public boolean heatEnabled = true;
		/** Days after which half of the dead are forgotten. */
		public double memoryDays = 8.0D;
		/** Recent dead at which heat reaches about 63%. It nears 100% at three times as many. */
		public double lossScale = 20.0D;
		/** How much full heat adds to a leader's resolve, which has to reach 1.2 for an attack. */
		public double resolveBonus = 0.35D;
		/** Raiders beyond maxRaidSize, and people a leader first tries to gather beyond minRaidMembers, at full heat. */
		public int extraRaiders = 8;
		/** Share of the rest between attacks that full heat takes away. */
		public double recoveryCut = 0.5D;
		/** Raids survived at one base before a beaten crew hands it to a stronger one. */
		public int takeoverRaids = 2;

		private void validate() {
			this.memoryDays = clampDouble(this.memoryDays, 8.0D, 0.5D, 200.0D);
			this.lossScale = clampDouble(this.lossScale, 20.0D, 1.0D, 1000.0D);
			this.resolveBonus = clampDouble(this.resolveBonus, 0.35D, 0.0D, 2.0D);
			this.extraRaiders = clampInt(this.extraRaiders, 8, 0, 20);
			this.recoveryCut = clampDouble(this.recoveryCut, 0.5D, 0.0D, 0.9D);
			this.takeoverRaids = clampInt(this.takeoverRaids, 2, 1, 20);
		}
	}

	/** Signs left by somebody who knows a base and keeps coming back to look. They never cause a raid. */
	public static final class Watching {
		public boolean watchingEnabled = true;
		/** Chance that somebody who knows a base starts to watch it. */
		public double hunterWatchChance = 0.90D;
		public double namedWatchChance = 1.0D;
		/** Chance that a group which comes upon somebody at home keeps quiet and only looks, rather than attacking. */
		public double hunterSilentChance = 0.90D;
		public double namedSilentChance = 0.95D;
		/** No base gets another sign, from anybody, sooner than this after the last mark of any kind. Every
		 * sign it has already had makes that a third longer. */
		public double baseCooldownDays = 3.0D;
		/** How long one crew waits between its own visits, give or take a quarter. */
		public double crewCooldownDays = 4.0D;
		/** A watch ends after this many visits. */
		public int maxVisits = 6;
		public int maxDistance = 1000;

		private void validate() {
			this.hunterWatchChance = clampDouble(this.hunterWatchChance, 0.90D, 0.0D, 1.0D);
			this.namedWatchChance = clampDouble(this.namedWatchChance, 1.0D, 0.0D, 1.0D);
			this.hunterSilentChance = clampDouble(this.hunterSilentChance, 0.90D, 0.0D, 1.0D);
			this.namedSilentChance = clampDouble(this.namedSilentChance, 0.95D, 0.0D, 1.0D);
			this.baseCooldownDays = clampDouble(this.baseCooldownDays, 3.0D, 0.5D, 100.0D);
			this.crewCooldownDays = clampDouble(this.crewCooldownDays, 4.0D, 0.5D, 100.0D);
			this.maxVisits = clampInt(this.maxVisits, 6, 1, 50);
			this.maxDistance = clampInt(this.maxDistance, 1000, 64, 10000);
		}
	}

	/** Where bands with somebody clever enough to lead them live, and what they do there all day. */
	public static final class Camps {
		public boolean campsEnabled = true;
		/** Put up real camps on natural ground. Off: they still live in one place, but around nothing. */
		public boolean structuresEnabled = true;
		/** Send small parties out to scavenge. */
		public boolean scavengingEnabled = true;
		public int minGroupSize = 5;
		public int maxGroupSize = 16;
		/** They put their camps up themselves, bit by bit. Off: a camp stands complete as soon as it stands. */
		public boolean constructionEnabled = true;
		/** Days eight people need for a complete camp (it was constructionDays before they built in phases) if they never run short of anything. The main say in how many are unfinished. */
		public double buildingDays = 0.25D;
		/** Supplies a complete camp takes, out of what is stored there. */
		public double constructionSupplies = 10.0D;
		/** Days of upkeep nobody builds with. */
		public double constructionReserveDays = 1.0D;
		/** Bands in land nobody has seen before have lived there for up to this many days already. */
		public double settledDays = 12.0D;
		/** How many work on it at the same time. */
		public int builders = 5;
		/** Share of the camps that are cut into a hillside, if there is one. */
		public double hiddenShare = 0.25D;
		/** Chance per day that a band with plenty adds something to a camp that was finished. */
		public double expansionChancePerDay = 0.15D;
		/** Bands led by a Scattered or a Pack stop somewhere for a few days now and then. Off: they roam all the time, as they used to. */
		public boolean encampmentsEnabled = true;
		public int encampmentMinSize = 3;
		public int encampmentMaxSize = 24;
		/** Days they stay on average. Any one time it is between half and half as much again. */
		public double encampmentDays = 4.0D;
		/** Share of their life that these bands spend like that, and so about the share of them that does at any time. */
		public double encampmentShare = 0.2D;

		private void validate() {
			this.minGroupSize = clampInt(this.minGroupSize, 5, 2, 30);
			this.maxGroupSize = Math.max(this.minGroupSize, clampInt(this.maxGroupSize, 16, 2, 50));
			this.buildingDays = clampDouble(this.buildingDays, 0.25D, 0.05D, 365.0D);
			this.constructionSupplies = clampDouble(this.constructionSupplies, 10.0D, 0.0D, 1000.0D);
			this.constructionReserveDays = clampDouble(this.constructionReserveDays, 1.0D, 0.0D, 100.0D);
			this.settledDays = clampDouble(this.settledDays, 12.0D, 0.0D, 365.0D);
			this.builders = clampInt(this.builders, 5, 1, 8);
			this.hiddenShare = clampDouble(this.hiddenShare, 0.25D, 0.0D, 1.0D);
			this.expansionChancePerDay = clampDouble(this.expansionChancePerDay, 0.15D, 0.0D, 1.0D);
			this.encampmentMinSize = clampInt(this.encampmentMinSize, 3, 1, 30);
			this.encampmentMaxSize = Math.max(this.encampmentMinSize, clampInt(this.encampmentMaxSize, 24, 1, 50));
			this.encampmentDays = clampDouble(this.encampmentDays, 4.0D, 0.5D, 100.0D);
			// Never so much that one stay runs into the next.
			this.encampmentShare = clampDouble(this.encampmentShare, 0.2D, 0.01D, 0.6D);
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
		/**
		 * Crews are not placed in the world but founded by a seasoned Hunter and the band behind them. Off: they are seeded as
		 * before, by {@code population.crewWeight} and {@code villages.headquartersChance}.
		 */
		public boolean rareCrewsEnabled = true;
		/** How many are founded in 100 days, on average, in the whole world, while there is a band fit to do it. */
		public double crewsPer100Days = 3.5D;
		/** Never more than this many new ones in any 100 days, and never more than this many at once. */
		public int maxNewCrewsPer100Days = 4;
		public int maxActiveCrews = 3;
		/** No crew is founded before this day. */
		public double firstCrewDay = 12.0D;
		public int maxCrewSize = 18;
		/** Seasoned Hunters of a crew are taken into its inner circle one by one, up to this many. */
		public int maxNamedMembers = 6;
		/** A crew takes in strangers at most this often. */
		public double recruitIntervalDays = 2.0D;
		/** How long a crew keeps an old trail, and how often it searches in vain before giving it up. */
		public double leadMemoryDays = 30.0D;
		public int searchesPerLead = 3;
		/** Days a crew whose attack was beaten off leaves the survivors alone at the least; twice that if half of them died. */
		public double crewRegroupDays = 8.0D;

		private void validate() {
			this.bruteLeaderChance = clampDouble(this.bruteLeaderChance, 0.25D, 0.0D, 1.0D);
			this.crewsPer100Days = clampDouble(this.crewsPer100Days, 3.5D, 0.0D, 100.0D);
			this.maxNewCrewsPer100Days = clampInt(this.maxNewCrewsPer100Days, 4, 0, 100);
			this.maxActiveCrews = clampInt(this.maxActiveCrews, 3, 0, 50);
			this.firstCrewDay = clampDouble(this.firstCrewDay, 12.0D, 0.0D, 1000.0D);
			this.maxCrewSize = clampInt(this.maxCrewSize, 18, 5, 50);
			this.maxNamedMembers = clampInt(this.maxNamedMembers, 6, 1, 20);
			this.recruitIntervalDays = clampDouble(this.recruitIntervalDays, 2.0D, 0.0D, 100.0D);
			this.leadMemoryDays = clampDouble(this.leadMemoryDays, 30.0D, 1.0D, 365.0D);
			this.searchesPerLead = clampInt(this.searchesPerLead, 3, 1, 20);
			this.crewRegroupDays = clampDouble(this.crewRegroupDays, 8.0D, 0.0D, 1000.0D);
		}
	}

	/** What a band eats and needs, where it comes from, and what happens when there is none. One unit of food feeds one Hunter for a day. */
	public static final class Economy {
		public boolean economyEnabled = true;
		public double foodPerMemberPerDay = 1.0D;
		/** Food and useful things an ordinary 128x128 patch of land holds, and how much of it comes back per day. */
		public double landFood = 18.0D;
		public double landFoodRegrowthPerDay = 1.8D;
		public double landSupplies = 10.0D;
		public double landSuppliesRegrowthPerDay = 0.5D;
		/** What one Crossed without a camp finds in a day of living off the land. */
		public double gatherPerMemberPerDay = 2.0D;
		/** Days of food they can carry, and days of food a camp can store for those who live there. */
		public double carryDays = 4.0D;
		public double campStoreDays = 14.0D;
		/** What one scavenger can bring home. */
		public double partyLoad = 5.0D;
		/** Supplies a camp uses up per day, and for everybody who lives there. */
		public double campUpkeepPerDay = 0.30D;
		public double campUpkeepPerMember = 0.05D;
		/** Days without food before they begin to die, and the chance per day that one does. */
		public double starvationDays = 5.0D;
		public double starvationChancePerDay = 0.35D;
		/** How much hunger can add to a leader's resolve to attack a base they already know. It never tells them of one. */
		public double hungerRaidResolve = 0.08D;

		private void validate() {
			this.foodPerMemberPerDay = clampDouble(this.foodPerMemberPerDay, 1.0D, 0.0D, 20.0D);
			this.landFood = clampDouble(this.landFood, 18.0D, 0.0D, 10000.0D);
			this.landFoodRegrowthPerDay = clampDouble(this.landFoodRegrowthPerDay, 1.8D, 0.0D, 10000.0D);
			this.landSupplies = clampDouble(this.landSupplies, 10.0D, 0.0D, 10000.0D);
			this.landSuppliesRegrowthPerDay = clampDouble(this.landSuppliesRegrowthPerDay, 0.5D, 0.0D, 10000.0D);
			this.gatherPerMemberPerDay = clampDouble(this.gatherPerMemberPerDay, 2.0D, 0.0D, 100.0D);
			this.carryDays = clampDouble(this.carryDays, 4.0D, 0.5D, 100.0D);
			this.campStoreDays = clampDouble(this.campStoreDays, 14.0D, 1.0D, 365.0D);
			this.partyLoad = clampDouble(this.partyLoad, 5.0D, 0.5D, 100.0D);
			this.campUpkeepPerDay = clampDouble(this.campUpkeepPerDay, 0.30D, 0.0D, 100.0D);
			this.campUpkeepPerMember = clampDouble(this.campUpkeepPerMember, 0.05D, 0.0D, 100.0D);
			this.starvationDays = clampDouble(this.starvationDays, 5.0D, 0.5D, 100.0D);
			this.starvationChancePerDay = clampDouble(this.starvationChancePerDay, 0.35D, 0.0D, 1.0D);
			this.hungerRaidResolve = clampDouble(this.hungerRaidResolve, 0.08D, 0.0D, 1.0D);
		}
	}

	/** How the population changes as the world grows older. Everything between the first days and maturity is gradual. */
	public static final class Progression {
		public boolean progressionEnabled = true;
		/** Until this day nearly everybody out there is an ordinary Scattered. */
		public double earlyDays = 10.0D;
		/** From this day on the world is as dangerous as it gets. */
		public double matureDays = 80.0D;
		/** Added to the age of the world, for those who want to start later or have more time. */
		public double worldAgeOffsetDays = 0.0D;
		/** Those who live long enough harden: Scattered become Pack, Pack become Hunters. Nobody is added. */
		public boolean hardeningEnabled = true;
		/** Fed days it takes at least. */
		public double daysToPack = 6.0D;
		public double daysToHunter = 22.0D;
		/** Shares of a mature population beyond which nobody else hardens. The rest stays Scattered. */
		public double maturePackShare = 0.42D;
		public double matureHunterShare = 0.035D;

		private void validate() {
			this.earlyDays = clampDouble(this.earlyDays, 10.0D, 0.0D, 1000.0D);
			this.matureDays = Math.max(this.earlyDays + 1.0D, clampDouble(this.matureDays, 80.0D, 1.0D, 10000.0D));
			this.worldAgeOffsetDays = clampDouble(this.worldAgeOffsetDays, 0.0D, -10000.0D, 10000.0D);
			this.daysToPack = clampDouble(this.daysToPack, 6.0D, 0.0D, 1000.0D);
			this.daysToHunter = clampDouble(this.daysToHunter, 22.0D, 0.0D, 1000.0D);
			this.maturePackShare = clampDouble(this.maturePackShare, 0.42D, 0.0D, 0.7D);
			this.matureHunterShare = clampDouble(this.matureHunterShare, 0.035D, 0.0D, 0.25D);
		}
	}

	/** What raiders do to the place they attack. Needs {@code raids.raidBlockDamageEnabled} and the mobGriefing game rule. */
	public static final class RaidDestruction {
		public boolean destructionEnabled = true;
		/** Whether bands that attack a village do it there too. */
		public boolean villagesEnabled = true;
		/** Blocks a raid may destroy altogether: a base amount, more for every raider, never more than the maximum. */
		public int baseBlocks = 12;
		public double blocksPerRaider = 2.5D;
		public int maxBlocks = 56;
		/** The place under attack. Nothing outside is wrecked or burned; on the way there everybody is bound by the usual rules for breaking through. */
		public int boundaryRadius = 24;
		/** Share of the raiders that wreck things at the same time. The others go on hunting. */
		public double wreckerShare = 0.6D;
		public boolean arsonEnabled = true;
		/** Chance that a raid of average temper brings fire at all. */
		public double arsonChance = 0.30D;
		/** Fires a raid may light, and blocks they may burn down altogether. */
		public int maxFires = 5;
		public int maxBurnedBlocks = 12;
		/** Chance that a fire, each time it eats something, moves on to one neighbouring block. */
		public double fireSpreadChance = 0.35D;

		private void validate() {
			this.baseBlocks = clampInt(this.baseBlocks, 12, 0, 500);
			this.blocksPerRaider = clampDouble(this.blocksPerRaider, 2.5D, 0.0D, 50.0D);
			this.maxBlocks = clampInt(this.maxBlocks, 56, 0, 1000);
			this.boundaryRadius = clampInt(this.boundaryRadius, 24, 6, 48);
			this.wreckerShare = clampDouble(this.wreckerShare, 0.6D, 0.0D, 1.0D);
			this.arsonChance = clampDouble(this.arsonChance, 0.30D, 0.0D, 1.0D);
			this.maxFires = clampInt(this.maxFires, 5, 0, 64);
			this.maxBurnedBlocks = clampInt(this.maxBurnedBlocks, 12, 0, 256);
			this.fireSpreadChance = clampDouble(this.fireSpreadChance, 0.35D, 0.0D, 1.0D);
		}
	}

	/** Only for the game it is read in, not for a server. */
	public static final class Menu {
		/** Whether the scene menu opens with its key. The command {@code /scenes} opens it either way. */
		public boolean sceneMenuKeyEnabled = true;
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
