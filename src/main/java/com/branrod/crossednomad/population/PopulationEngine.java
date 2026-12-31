package com.branrod.crossednomad.population;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.random.RandomGenerator;

import com.branrod.crossednomad.camp.CampPlan;
import com.branrod.crossednomad.config.CrossedNomadConfig;
import com.branrod.crossednomad.entity.CrossedArchetype;
import com.branrod.crossednomad.population.PopulationState.Metric;
import com.branrod.crossednomad.population.PopulationState.Region;
import com.branrod.crossednomad.population.PopulationVillage.State;
import com.branrod.crossednomad.settlement.EncampmentStay;
import com.branrod.crossednomad.settlement.Settlement;

/**
 * The living world itself: who exists, where they go, what they know and what they decide. It never touches Minecraft's
 * world, so the 100-day balance simulations run exactly the code the game runs.
 *
 * <p>There is no score that rises with player activity. A raid starts only in {@link #considerIntelligence}, from a
 * memory held by that group's own leader.</p>
 */
public final class PopulationEngine {
	public static final int REGION_SIZE = 512;
	public static final long DAY = MemoryRules.DAY;
	private static final int SEED_REGIONS = 2;
	private static final int ACTIVE_REGIONS = 3;
	private static final long REGION_INTERVAL = 1200L;
	private static final long VILLAGE_INTERVAL = 600L;
	private static final double MEETING_DISTANCE = 72.0D;
	private static final double ARRIVAL_DISTANCE = 20.0D;
	private static final int MAX_GROUP = 50;
	/** Beyond the range at which groups become bodies around somebody at home. */
	static final double CAMP_DISTANCE = 240.0D;
	private static final long SPYING = 500L;
	private static final double SAME_BASE = 64.0D;
	private static final double HEARING = 48.0D;
	private static final long MARKS_REMEMBERED = 30L * DAY;
	/** Every sign a base has already had makes the wait for the next one this much longer, so dread does not become routine. */
	private static final double REPEATED_SIGNS = 0.35D;
	private static final long WATCH_LIFETIME = 45L * DAY;
	private static final long WARNING_LIFETIME = 14L * DAY;
	private static final long DUSK = 12000L;
	private static final long NIGHTFALL = 13000L;
	private static final long DAWN = 23000L;
	private static final double AT_CAMP = 40.0D;
	/** Two bands do not put up camps next door to each other. */
	private static final double NEIGHBOURS = 200.0D;
	/** Nobody settles this near to a camp with lava in it. */
	private static final double SCORCHED = 48.0D;
	private static final int MAX_CAMPS = 256;
	/** How far from the middle of their ground a band stops for a few days. */
	private static final double STOPPING_RANGE = 200.0D;
	/** As far as a band on the road goes from the ground it knows before the way bends back. */
	private static final double WANDER_RANGE = 240.0D;
	/** They stand about, wait for each other and look into things on the way, and with that get on this much slower than whoever means to arrive. */
	private static final double STROLLING = 0.55D;
	/** What used to lie between two decisions of a band without a camp, on average. The odds in {@link #wander} are per this much time. */
	private static final double WANDER_ROUTINE = 7300.0D;
	/** Work a camp can fall behind with while nobody has the material or a hand free. More than that is lost time. */
	private static final double MOST_LABOUR = 0.04D;
	private static final int MAX_PENDING_MARKS = 32;
	private static final int MAX_REMAINS = 256;
	private static final long REMAINS_LIFETIME = 4L * DAY;

	private final PopulationState state;
	private final Supplier<CrossedNomadConfig> config;
	private final PopulationWorld world;
	private final RandomGenerator random;
	private Listener listener = new Listener() { };
	private java.util.function.BiPredicate<PopulationGroup, PopulationCamp> cameIn = (party, camp) -> true;
	private java.util.function.BiPredicate<PopulationGroup, PopulationCamp> byHand = (group, camp) -> false;
	private long nextRegionPass;
	private long nextVillagePass;
	private int cursor;
	private long lastTimeOfDay = Long.MIN_VALUE;
	private boolean clockStopped;
	private final GroupEconomy economy;
	private final WorldProgression progression;
	private final CrewChronicle chronicle;
	private long lastSlowPass = -1L;

	/** Things the live side wants to hear about. */
	public interface Listener {
		default void warningStarted(PopulationWarning warning, PopulationGroup group) { }
		default void partyReturned(PopulationGroup party, PopulationGroup home) { }
		default void raidStarted(PopulationRaid raid, PopulationGroup group) { }
		default void raidFinished(PopulationRaid raid, PopulationRaid.Outcome outcome) { }
		default void villageChanged(PopulationVillage village, State previous) { }
	}

	public PopulationEngine(PopulationState state, Supplier<CrossedNomadConfig> config, PopulationWorld world, RandomGenerator random) {
		this.state = state;
		this.config = config;
		this.world = world;
		this.random = random;
		this.economy = new GroupEconomy(state, config, world);
		this.progression = new WorldProgression(state, config);
		this.chronicle = new CrewChronicle(state, config, this, this.progression, random);
	}

	GroupEconomy economy() { return this.economy; }
	WorldProgression progression() { return this.progression; }
	CrewChronicle chronicle() { return this.chronicle; }
	public PopulationState state() { return this.state; }
	public void setListener(Listener listener) { this.listener = listener; }
	/** Whether those of a party who have bodies have walked into the camp. Records need no gate. */
	void setCameIn(java.util.function.BiPredicate<PopulationGroup, PopulationCamp> cameIn) { this.cameIn = cameIn; }
	/** Whether those at a camp have bodies there that do the building themselves. */
	void setByHand(java.util.function.BiPredicate<PopulationGroup, PopulationCamp> byHand) { this.byHand = byHand; }
	private CrossedNomadConfig.Population settings() { return this.config.get().population; }
	private long now() { return this.state.clock; }

	// ---------------------------------------------------------------- time

	public void step(long elapsed) {
		this.state.clock += elapsed;
		if (now() >= this.nextRegionPass || somebodyIsNewHere()) {
			this.nextRegionPass = now() + REGION_INTERVAL;
			updateRegions();
			visitCamps();
			this.state.remains.removeIf(site -> now() - site.at() > REMAINS_LIFETIME);
			double days = this.lastSlowPass < 0L ? 0.0D : Math.min(1.0D, (now() - this.lastSlowPass) / (double) DAY);
			this.lastSlowPass = now();
			this.economy.sweep();
			this.progression.harden(days);
			this.chronicle.review();
			this.chronicle.considerFounding(days);
		}
		noticeSleep(elapsed);
		updateGroups();
		if (now() >= this.nextVillagePass) {
			this.nextVillagePass = now() + VILLAGE_INTERVAL;
			for (PopulationVillage village : new ArrayList<>(this.state.villages.values())) { updateVillage(village); }
		}
		this.state.markDirty();
	}

	/** Physical groups and groups near players every step; everyone else takes turns. */
	private void updateGroups() {
		List<PopulationGroup> all = new ArrayList<>(this.state.groups.values());
		int budget = settings().groupUpdatesPerStep;
		for (PopulationGroup group : all) {
			if (group.physical() || group.raidId != null || nearestSurvivorSquared(group.x, group.z) < 384.0D * 384.0D) {
				update(group);
			}
		}
		for (int i = 0; i < Math.min(budget, all.size()); i++) {
			this.cursor = (this.cursor + 1) % all.size();
			PopulationGroup group = all.get(this.cursor);
			if (group.lastUpdate < now()) { update(group); }
		}
	}

	private void update(PopulationGroup group) {
		if (this.state.groups.get(group.id()) != group) { return; }
		long elapsed = Math.min(DAY, now() - group.lastUpdate);
		if (elapsed <= 0L) { return; }
		group.lastUpdate = now();
		for (PopulationMember member : group.members()) {
			member.forgetExpired(now());
			// Lesser Crossed that have been out of sight for days are ordinary again; keep only what matters.
			if (!member.physical() && member.saved() != null && !MemoryRules.canCommunicate(member.tier())
					&& now() - member.foldedAt() > 3L * DAY) {
				member.dropSaved();
			}
		}
		boolean arrived = travel(group, elapsed);
		if (!group.physical()) { shareWithin(group, elapsed); }
		noticeSurroundings(group, elapsed);
		if (this.state.groups.get(group.id()) != group) { return; }
		this.chronicle.tend(group);
		keepCamp(group);
		PopulationCamp home = campOf(group);
		// Whoever stops for a few days goes on living off the land around, and keeps nothing up.
		this.economy.live(group, athome(group, home) && !temporary(home) ? home : null, arrived, elapsed);
		if (!this.economy.enabled()) { for (PopulationMember member : group.members()) { member.live(elapsed / (double) DAY); } }
		if (athome(group, home)) {
			if (temporary(home)) { turnOut(group, home); }
			construct(group, home, elapsed);
		}
		if (endure(group, temporary(home) ? null : home, elapsed)) { return; }
		act(group, arrived, elapsed);
		if (this.state.groups.get(group.id()) == group && !group.physical() && now() >= group.nextSocialAt) {
			group.nextSocialAt = now() + 2400L + this.random.nextInt(2400);
			socialise(group);
		}
	}

	/**
	 * What going hungry, or a camp falling to pieces, makes of them. Only for those nobody is looking at; bodies out in the
	 * world still go looking for food, but do not drop dead or vanish. Returns true if that settles what they do now.
	 */
	private boolean endure(PopulationGroup group, PopulationCamp camp, long elapsed) {
		if (!this.economy.enabled() || group.physical() || group.raidId != null || group.warning != null || group.foraging || group.parent != null) { return false; }
		double days = elapsed / (double) DAY;
		if (camp != null && !camp.siege && away(group) == 0 && group.objective.idle()) {
			boolean ruined = camp.neglect >= 5.0D;
			if (ruined || group.hunger >= 1.5D && this.random.nextDouble() < 0.6D * days) {
				if (moveOn(group, camp)) {
					this.state.count(ruined ? Metric.CAMPS_FAILED : Metric.CAMPS_LEFT_HUNGRY);
					return true;
				}
			}
		}
		if (group.hunger < 1.0D) { return false; }
		if (group.size() >= 6 && this.random.nextDouble() < 0.25D * days) {
			// Too many mouths. Some try their luck elsewhere.
			List<PopulationMember> leaving = GroupEconomy.deserters(group, group.size() / 3);
			NamedCrew crew = this.chronicle.of(group);
			PopulationGroup band = crew == null ? breakAway(group, leaving) : this.chronicle.walkOut(crew, group, leaving);
			this.state.count(Metric.HUNGER_SPLITS);
			migrate(band);
		}
		CrossedNomadConfig.Economy settings = this.economy.settings();
		if (group.hunger >= settings.starvationDays && this.random.nextDouble() < settings.starvationChancePerDay * Math.sqrt(group.size()) * days) {
			PopulationMember dead = GroupEconomy.weakest(group);
			this.state.count(Metric.STARVED);
			perish(group, dead, null);
			group.hunger = Math.max(0.0D, group.hunger - 0.5D);
			return this.state.groups.get(group.id()) != group;
		}
		return false;
	}

	/** Away from ground that no longer feeds them, with what they can carry. Returns false if there is nowhere to go. */
	private boolean moveOn(PopulationGroup group, PopulationCamp camp) {
		migrate(group);
		// Nowhere to go for now. They stay in what is left of it and try again.
		if (!group.objective.travels()) { return false; }
		this.economy.pack(group, camp);
		if (group.objective == GroupObjective.MIGRATE) { group.objective = GroupObjective.RELOCATE; }
		leave(camp);
		// Where they are is home until they get there, so nobody puts the same camp up again behind them.
		group.territoryX = group.targetX;
		group.territoryZ = group.targetZ;
		return true;
	}

	/** A survivor seen around their camp this lately is the one who poured the lava, as far as they are concerned. */
	private static final long BLAMED = 1200L;
	private static final double AROUND_CAMP = 64.0D;
	/** The timid ones, about every third band, only want to get away. */
	private static final double VENGEFUL = 0.35D;

	/**
	 * There is lava in the camp somebody lives in. They take what they can carry and never come back to it. If they have
	 * seen who was there, the bold go after them first; everybody else is on the road again until they find another place.
	 */
	public void lavaIn(PopulationCamp camp) {
		if (camp.abandoned) { return; }
		PopulationGroup group = this.state.group(camp.owner);
		if (group == null) { return; }
		camp.scorched = true;
		this.state.markDirty();
		if (camp.siege) {
			leave(camp);
			// The threat stands. They only camp somewhere else for it.
			if (group.warning != null && group.objective == GroupObjective.CAMP) {
				PopulationMemory base = group.warning.target();
				double angle = Math.atan2(camp.z - base.z(), camp.x - base.x());
				double away = Math.sqrt(camp.distanceSquared(base.x(), base.z()));
				for (double turn : new double[] {0.5D, -0.5D, 1.0D, -1.0D, 1.6D, -1.6D}) {
					double x = base.x() + Math.cos(angle + turn) * away, z = base.z() + Math.sin(angle + turn) * away;
					if (camp.distanceSquared(x, z) > square(SCORCHED) && this.world.suitability((int) x, (int) z) > 0.0D && peacefulVillageNear(x, z, 48) == null) {
						camp(group, x, z);
						break;
					}
				}
			}
			return;
		}
		// Out on a raid, a visit or an errand: that goes on, and there is no camp to come back to afterwards.
		boolean busy = group.raidId != null || group.warning != null || group.objective.evasive();
		GroupObjective before = group.objective;
		double toX = group.targetX, toZ = group.targetZ;
		long until = group.objectiveUntil;
		UUID about = group.subjectDiscovery;
		if (wanders(group) || busy || !moveOn(group, camp)) {
			this.economy.pack(group, camp);
			leave(camp);
			head(group, GroupObjective.ROAM, camp.x, camp.z, this.random.nextDouble() * Math.PI * 2.0D, 140.0D + this.random.nextInt(160), DAY);
			if (group.objective == GroupObjective.ROAM) {
				group.heading = Math.atan2(group.targetZ - group.z, group.targetX - group.x);
				if (!wanders(group)) {
					group.territoryX = group.targetX;
					group.territoryZ = group.targetZ;
				}
			}
		}
		if (busy) {
			group.assign(before, toX, toZ, until);
			group.subjectDiscovery = about;
			return;
		}
		PopulationMemory culprit = seenAround(group, camp);
		if (culprit != null && group.aggression() >= VENGEFUL) {
			group.assign(GroupObjective.INVESTIGATE, culprit.x(), culprit.z(), now() + 3000L);
		}
	}

	/** Whoever of them saw a survivor near the camp last, and where that was. */
	private PopulationMemory seenAround(PopulationGroup group, PopulationCamp camp) {
		PopulationMemory last = null;
		for (PopulationMember member : group.members()) {
			for (PopulationMemory memory : member.memories()) {
				if (memory.kind() == PopulationMemory.Kind.SURVIVOR && now() - memory.observedAt() <= BLAMED && camp.distanceSquared(memory.x(), memory.z()) <= AROUND_CAMP * AROUND_CAMP
						&& (last == null || memory.observedAt() > last.observedAt())) { last = memory; }
			}
		}
		return last;
	}

	/** The one way out of a group for whoever is dead. */
	private void perish(PopulationGroup group, PopulationMember dead, UUID killer) {
		boolean led = dead.id().equals(group.leader);
		boolean lastOfParty = group.foraging && group.size() == 1;
		this.state.loseMember(group, dead);
		if (lastOfParty) { this.state.count(Metric.PARTIES_LOST); }
		this.chronicle.died(group, dead.id(), dead.tier(), led, killer);
	}

	/** Some of them go their own way, with their share. */
	PopulationGroup breakAway(PopulationGroup group, List<PopulationMember> leaving) {
		PopulationGroup band = detach(group, leaving);
		chooseRoutine(band);
		return band;
	}

	// ---------------------------------------------------------------- regions

	private double nearestSurvivorSquared(double x, double z) {
		double best = Double.MAX_VALUE;
		for (PopulationWorld.Survivor survivor : this.world.survivors()) {
			double dx = survivor.x() - x;
			double dz = survivor.z() - z;
			best = Math.min(best, dx * dx + dz * dz);
		}
		return best;
	}

	/** After a teleport or a portal the land around a survivor may never have been peopled. */
	private boolean somebodyIsNewHere() {
		for (PopulationWorld.Survivor survivor : this.world.survivors()) {
			if (!this.state.regions.containsKey(PopulationState.regionAt(survivor.x(), survivor.z()))) { return true; }
		}
		return false;
	}

	private void updateRegions() {
		CrossedNomadConfig.Population settings = settings();
		List<Long> active = new ArrayList<>();
		for (PopulationWorld.Survivor survivor : this.world.survivors()) {
			int rx = (int) Math.floor(survivor.x() / REGION_SIZE);
			int rz = (int) Math.floor(survivor.z() / REGION_SIZE);
			for (int dx = -ACTIVE_REGIONS; dx <= ACTIVE_REGIONS; dx++) {
				for (int dz = -ACTIVE_REGIONS; dz <= ACTIVE_REGIONS; dz++) {
					long key = PopulationState.regionKey(rx + dx, rz + dz);
					if (Math.abs(dx) <= SEED_REGIONS && Math.abs(dz) <= SEED_REGIONS && !this.state.regions.containsKey(key)) {
						seedRegion(key, settings);
					}
					if (!active.contains(key) && this.state.regions.containsKey(key)) { active.add(key); }
				}
			}
		}
		for (long key : active) {
			Region region = this.state.regions.get(key);
			double days = Math.min(5.0D, (now() - region.updatedAt) / (double) DAY);
			region.updatedAt = now();
			region.recentLosses *= Math.pow(0.5D, days / settings.lossMemoryDays);
			replenish(key, region, days, settings);
		}
	}

	private double landQuality(long key) {
		int baseX = PopulationState.regionX(key) * REGION_SIZE;
		int baseZ = PopulationState.regionZ(key) * REGION_SIZE;
		double sum = 0.0D;
		for (int i = 0; i < 4; i++) {
			for (int j = 0; j < 4; j++) { sum += this.world.suitability(baseX + 64 + i * 128, baseZ + 64 + j * 128); }
		}
		return sum / 16.0D;
	}

	private void seedRegion(long key, CrossedNomadConfig.Population settings) {
		Region region = new Region();
		region.capacity = settings.groupsPerRegion * landQuality(key);
		region.updatedAt = now();
		this.state.regions.put(key, region);
		double target = region.capacity * (0.6D + this.random.nextDouble() * 0.8D)
				* PopulationSeeder.bandsPerBand(settings, this.progression.maturity());
		int count = (int) target + (this.random.nextDouble() < target - Math.floor(target) ? 1 : 0);
		for (int i = 0; i < count; i++) { atHomeHere(place(key, settings.minStartDistance, settings)); }
	}

	/** They were here long before anybody came to look. Worked out from who they are, so that it takes nothing from the dice. */
	private void atHomeHere(PopulationGroup group) {
		if (group == null || !this.config.get().camps.constructionEnabled) { return; }
		group.settled = new java.util.SplittableRandom(group.id().getMostSignificantBits()).nextDouble() * this.config.get().camps.settledDays;
	}

	private PopulationGroup place(long key, int minimumPlayerDistance, CrossedNomadConfig.Population settings) {
		if (this.state.population() >= settings.maxPopulation) { return null; }
		for (int attempt = 0; attempt < 12; attempt++) {
			int x = PopulationState.regionX(key) * REGION_SIZE + this.random.nextInt(REGION_SIZE);
			int z = PopulationState.regionZ(key) * REGION_SIZE + this.random.nextInt(REGION_SIZE);
			if (this.world.suitability(x, z) <= 0.0D || this.world.ticking(x, z)
					|| nearestSurvivorSquared(x, z) < (double) minimumPlayerDistance * minimumPlayerDistance
					|| peacefulVillageNear(x, z, 96) != null) {
				continue;
			}
			double maturity = this.progression.maturity();
			PopulationSeeder.SizeClass size = PopulationSeeder.rollSize(settings, maturity, !this.chronicle.rare(), this.random);
			// Mountains, badlands and riverbanks do not feed a horde.
			if (this.world.suitability(x, z) < 0.55D && size.max > 9 && size != PopulationSeeder.SizeClass.CREW) { size = PopulationSeeder.SizeClass.PACK; }
			PopulationGroup group = PopulationSeeder.create(size, size.roll(this.random), x, z, now(), settings, maturity, !this.chronicle.rare(), this.random);
			// Nobody starts life at the same moment of the same errand.
			group.nextSocialAt = now() + this.random.nextInt(4800);
			chooseRoutine(group);
			this.state.add(group);
			return group;
		}
		return null;
	}

	/** Roaming Crossed in a region, measured in average-sized groups so that merging or splitting never looks like loss. */
	private double crowding(long key) {
		int heads = 0;
		for (PopulationGroup group : this.state.groups.values()) {
			if (group.homeVillage == null && PopulationState.regionAt(group.x, group.z) == key) { heads += group.size(); }
		}
		return heads / PopulationSeeder.averageSize(settings());
	}

	private void replenish(long key, Region region, double days, CrossedNomadConfig.Population settings) {
		double count = crowding(key);
		// Newcomers fill a neighbourhood that is short of people, not one region whose group is out for a walk.
		double nearbyCapacity = 0.0D;
		double nearbyCount = 0.0D;
		for (int dx = -1; dx <= 1; dx++) {
			for (int dz = -1; dz <= 1; dz++) {
				long near = PopulationState.regionKey(PopulationState.regionX(key) + dx, PopulationState.regionZ(key) + dz);
				Region neighbour = this.state.regions.get(near);
				if (neighbour != null) {
					nearbyCapacity += neighbour.capacity;
					nearbyCount += crowding(near);
				}
			}
		}
		if (count < region.capacity && nearbyCount < nearbyCapacity) {
			double centreX = (PopulationState.regionX(key) + 0.5D) * REGION_SIZE;
			double centreZ = (PopulationState.regionZ(key) + 0.5D) * REGION_SIZE;
			double chance = settings.replenishPerDay * days * (region.capacity - count) * Math.exp(-region.recentLosses / 9.0D);
			if (nearestSurvivorSquared(centreX, centreZ) >= (double) settings.replenishMinDistance * settings.replenishMinDistance
					&& this.random.nextDouble() < chance && place(key, settings.replenishMinDistance, settings) != null) {
				this.state.count(Metric.REPLENISHED);
			}
		} else if (count > region.capacity * 1.6D + 1.0D && nearbyCount > nearbyCapacity * 1.1D && this.random.nextDouble() < 0.5D * days) {
			// Overcrowded land starves its weakest band.
			PopulationGroup weakest = null;
			for (PopulationGroup group : this.state.groups.values()) {
				if (group.homeVillage == null && !group.crew && !group.foraging && !group.physical() && group.raidId == null
						&& group.warning == null && !group.objective.visits()
						&& PopulationState.regionAt(group.x, group.z) == key
						&& (weakest == null || group.size() < weakest.size())) {
					weakest = group;
				}
			}
			if (weakest != null) { this.state.loseMember(weakest, weakest.members().get(weakest.size() - 1)); }
		}
	}

	private double lossesAt(double x, double z) {
		Region region = this.state.regions.get(PopulationState.regionAt(x, z));
		if (region == null) { return 0.0D; }
		return region.recentLosses * Math.pow(0.5D, (now() - region.updatedAt) / (double) DAY / settings().lossMemoryDays);
	}

	// ---------------------------------------------------------------- movement

	/** Moves a simulated group along its errand and reports arrival. Physical groups are moved by their own legs. */
	private boolean travel(PopulationGroup group, long elapsed) {
		if (!group.objective.travels()) { return false; }
		double dx = group.targetX - group.x;
		double dz = group.targetZ - group.z;
		double distance = Math.sqrt(dx * dx + dz * dz);
		if (distance <= ARRIVAL_DISTANCE) { return true; }
		if (group.physical() || this.world.ticking(group.x, group.z)) { return false; }
		double pace = group.objective == GroupObjective.RAID || group.objective == GroupObjective.REPORT
				|| group.objective.visits() ? 1.7D : group.objective == GroupObjective.ROAM && wanders(group) ? STROLLING : 1.0D;
		double reach = Math.min(distance, settings().travelSpeed * pace * elapsed);
		for (double walked = 0.0D; walked < reach; ) {
			double stride = Math.min(24.0D, reach - walked);
			double nextX = group.x + dx / distance * stride;
			double nextZ = group.z + dz / distance * stride;
			if (this.world.ticking(nextX, nextZ)) {
				// The edge of somebody's loaded world. From here they walk in for real.
				return false;
			}
			if (this.world.suitability((int) nextX, (int) nextZ) <= 0.0D) {
				// Water ahead: narrow water is crossed, open sea ends the errand.
				double beyondX = group.x + dx / distance * 96.0D;
				double beyondZ = group.z + dz / distance * 96.0D;
				if (this.world.suitability((int) beyondX, (int) beyondZ) <= 0.0D && distance > 96.0D) {
					giveUpErrand(group);
					return false;
				}
			}
			group.x = nextX;
			group.z = nextZ;
			walked += stride;
		}
		return distance - reach <= ARRIVAL_DISTANCE;
	}

	/** The way is blocked for good. */
	void giveUpErrand(PopulationGroup group) {
		if (group.raidId != null) {
			finishRaid(group.raidId, PopulationRaid.Outcome.ABORTED);
			return;
		}
		if (group.warning != null && group.distanceSquared(group.warning.target().x(), group.warning.target().z()) < 600.0D * 600.0D) {
			camp(group, group.x, group.z);
			return;
		}
		PopulationGroup home = group.foraging ? this.state.group(group.parent) : null;
		if (home != null && group.objective == GroupObjective.SCAVENGE) {
			// There is something to be found elsewhere too, and otherwise at home.
			double[] next = this.random.nextDouble() < 0.75D ? placeAround(home, group.x, group.z, 30.0D + this.random.nextInt(50)) : null;
			if (next == null) { returnTo(group, home); } else { group.assign(GroupObjective.SCAVENGE, next[0], next[1], now() + DAY / 2L); }
			return;
		}
		group.warning = null;
		if (wanders(group) && !Double.isNaN(group.heading)) {
			// Not that way, then.
			group.heading += (this.random.nextBoolean() ? 1.0D : -1.0D) * (1.0D + this.random.nextDouble());
			group.assign(GroupObjective.REST, group.x, group.z, now() + 200L);
			return;
		}
		group.assign(GroupObjective.REST, group.x, group.z, now() + (home == null ? 1000L : 200L));
	}

	/** Called by the live side: where the physical part of a group really is. */
	public void setPhysicalPosition(PopulationGroup group, double x, double z) {
		group.x = x;
		group.z = z;
	}

	// ---------------------------------------------------------------- noticing and talking

	private void noticeSurroundings(PopulationGroup group, long elapsed) {
		PopulationMember leader = group.leader();
		if (leader == null) {
			this.state.groups.remove(group.id());
			return;
		}
		for (PopulationState.Remains site : this.state.remains) {
			if (group.distanceSquared(site.x(), site.z()) <= 32.0D * 32.0D) {
				rememberDanger(leader, site.x(), site.y(), site.z(), site.at(), Math.min(6, site.count()));
				this.chronicle.foundBodies(group, site);
			}
		}
		if (leader.tier() != CrossedArchetype.SCATTERED) {
			for (PopulationVillage village : this.state.villages.values()) {
				if (village.state.inhabited() && village.distanceSquared(group.x, group.z) <= 144.0D * 144.0D
						&& this.random.nextDouble() < elapsed / 6000.0D) {
					leader.learn(new PopulationMemory(village.id(), PopulationMemory.Kind.VILLAGE, leader.id(), null,
							village.x(), village.y(), village.z(), now(), 0, 1.0F, 0), now());
				}
			}
		}
	}

	private void rememberDanger(PopulationMember member, int x, int y, int z, long at, float weight) {
		PopulationMemory fresh = new PopulationMemory(PopulationSeeder.uuid(this.random), PopulationMemory.Kind.DANGER,
				member.id(), null, x, y, z, at, 0, weight, 0);
		PopulationMemory known = member.findSimilar(fresh);
		if (known == null) {
			member.learn(fresh, now());
		} else if (known.observedAt() < at) {
			known.refresh(x, y, z, at);
			known.addWeight(weight);
		}
	}

	private void shareWithin(PopulationGroup group, long elapsed) {
		if (this.random.nextDouble() >= elapsed / 4000.0D) { return; }
		PopulationMember leader = group.leader();
		for (PopulationMember speaker : group.members()) {
			if (speaker == leader || !MemoryRules.canCommunicate(speaker.tier())) { continue; }
			tell(speaker, leader);
		}
	}

	/**
	 * One Crossed tells another everything it can put into words. Returns how many things were new. Only Hunters and
	 * Named can tell, only first- or second-hand knowledge travels, and the listener keeps the original sighting time.
	 */
	public int tell(PopulationMember speaker, PopulationMember listener) {
		return tell(speaker, listener, true);
	}

	private int tell(PopulationMember speaker, PopulationMember listener, boolean shareTargets) {
		if (speaker == null || listener == null || speaker == listener || !MemoryRules.canCommunicate(speaker.tier())) { return 0; }
		int told = 0;
		for (PopulationMemory memory : new ArrayList<>(speaker.memories())) {
			if (memory.hops() >= 3 || memory.kind() == PopulationMemory.Kind.BASE && !shareTargets) { continue; }
			PopulationMemory known = listener.findSimilar(memory);
			if (known != null && known.observedAt() >= memory.observedAt()) { continue; }
			int error = memory.kind() == PopulationMemory.Kind.VILLAGE ? 0 : MemoryRules.retellingError(speaker.tier());
			PopulationMemory retold = memory.retold(this.random.nextInt(error * 2 + 1) - error, this.random.nextInt(error * 2 + 1) - error);
			if (listener.learn(retold, now()) == retold) {
				told++;
				this.state.count(Metric.DISCOVERIES_TOLD);
			}
		}
		return told;
	}

	/** Everyone in {@code from} who can talk tells {@code to}'s leader. */
	private int exchange(PopulationGroup from, PopulationGroup to) {
		// A band that could take a place itself seldom gives it away to strangers.
		boolean shareTargets = from.objective == GroupObjective.REPORT || to.id().equals(from.parent)
				|| this.random.nextDouble() < (from.size() < this.config.get().raids.minRaidMembers ? 0.7D : 0.2D);
		int told = 0;
		for (PopulationMember speaker : from.members()) { told += tell(speaker, to.leader(), shareTargets); }
		return told;
	}

	/** Carried off from a place they attacked. Whoever calls this has made sure that it is gone from there. */
	public void plundered(UUID memberId, double food, double supplies) {
		PopulationGroup group = this.state.groupOf(memberId);
		if (group == null || !this.economy.enabled()) { return; }
		this.economy.receive(group, food, supplies, PopulationState.Flow.PLUNDERED);
		this.state.markDirty();
	}

	private void socialise(PopulationGroup group) {
		PopulationGroup met = null;
		double nearest = MEETING_DISTANCE * MEETING_DISTANCE;
		for (PopulationGroup other : this.state.groups.values()) {
			if (other != group && !other.physical() && other.distanceSquared(group.x, group.z) < nearest) {
				met = other;
				nearest = other.distanceSquared(group.x, group.z);
			}
		}
		if (met != null) { meet(group, met); }
	}

	/** Two simulated groups cross paths. */
	void meet(PopulationGroup group, PopulationGroup other) {
		exchange(group, other);
		exchange(other, group);
		// On their way to the base, not back from it.
		if (group.objective.visits() || other.objective.visits()) { return; }
		// A party is home when it gets to the camp, not when it is within earshot of it.
		if (group.foraging || other.foraging) { return; }
		if (group.id().equals(other.parent)) { PopulationGroup swap = group; group = other; other = swap; }
		if (other.id().equals(group.parent)) {
			absorb(other, group);
			return;
		}
		if (group.raidId != null || other.raidId != null || group.warning != null || other.warning != null || group.parent != null || other.parent != null
				|| group.homeVillage != null && other.homeVillage != null) {
			return;
		}
		PopulationGroup stronger = rank(group) >= rank(other) ? group : other;
		PopulationGroup weaker = stronger == group ? other : group;
		if (this.chronicle.rivals(stronger, weaker) && weaker.homeVillage == null) {
			PopulationCamp camp = campOf(weaker);
			if (camp != null && !temporary(camp) && away(weaker) == 0) { moveOn(weaker, camp); }
		}
		if (weaker.crew || weaker.crewId != null && !weaker.crewId.equals(stronger.crewId) || !this.chronicle.recruiting(stronger) || weaker.homeVillage != null) { return; }
		// Whoever is out for them comes along when they get back.
		int combined = stronger.size() + weaker.size() + (stronger.crewId != null ? outside(weaker) : 0);
		double chance;
		if (stronger.crew || stronger.intelligent()) {
			boolean recruiting = stronger.objective == GroupObjective.RECRUIT;
			chance = combined > room(stronger) ? 0.0D : recruiting ? 0.75D : 0.03D;
		} else {
			chance = combined <= 4 ? 0.06D : combined <= 9 ? 0.03D : combined <= 20 ? 0.008D : combined <= MAX_GROUP ? 0.004D : 0.0D;
		}
		if (this.economy.enabled()) {
			// People go where there is something to eat, and nobody joins those who are starving themselves.
			if (this.economy.prosperous(stronger, storesOf(stronger))) { chance *= weaker.hunger > 0.5D ? 3.0D : 1.6D; } else if (stronger.hunger > 1.0D) { chance *= 0.3D; }
		}
		if (this.random.nextDouble() < chance) {
			absorb(stronger, weaker);
			this.chronicle.tookIn(stronger);
			if (stronger.objective == GroupObjective.RECRUIT) {
				stronger.nextIntelAt = now();
				stronger.assign(GroupObjective.REGROUP, stronger.x, stronger.z, now() + 1000L);
			}
		}
	}

	private static double rank(PopulationGroup group) {
		return group.highestTier().ordinal() * 100.0D + (group.crew ? 1000.0D : 0.0D) + group.strength();
	}

	private void absorb(PopulationGroup into, PopulationGroup from) {
		PopulationMember leader = into.leader();
		if (into.watch != null && from.id().equals(into.watch.scout)) {
			hearScout(into, from.foundOccupied);
		} else if (into.watch == null && from.watch != null && into.raidId == null) {
			into.watch = from.watch;
			PopulationGroup scout = this.state.group(into.watch.scout);
			if (scout != null) { scout.parent = into.id(); }
		}
		this.economy.merge(into, into.size(), from);
		for (PopulationMember member : new ArrayList<>(from.members())) {
			tell(member, leader);
			this.state.moveMember(from, into, member);
		}
		this.state.groups.remove(from.id());
		for (PopulationGroup party : this.state.groups.values()) {
			if (party.foraging && from.id().equals(party.parent)) { party.parent = into.id(); }
		}
	}

	private PopulationGroup detach(PopulationGroup group, List<PopulationMember> leaving) {
		PopulationGroup band = new PopulationGroup(PopulationSeeder.uuid(this.random), group.x, group.z, now());
		band.nextSocialAt = now() + 2400L + this.random.nextInt(2400);
		this.state.groups.put(band.id(), band);
		int before = group.size();
		band.crewId = group.crewId;
		for (PopulationMember member : leaving) { this.state.moveMember(group, band, member); }
		this.economy.divide(group, band, before);
		band.leader();
		return band;
	}

	// ---------------------------------------------------------------- deciding

	private void act(PopulationGroup group, boolean arrived, long elapsed) {
		if (group.objective == GroupObjective.RAID) {
			actRaid(group, arrived);
			return;
		}
		if (group.warning != null) {
			actWarning(group, arrived);
			return;
		}
		if (group.objective == GroupObjective.MARK) {
			// With nobody around to see it the marks simply turn up; near a player they have to be made by hand.
			if (arrived && !group.physical()) {
				finishMarking(group, true);
			} else if (now() >= group.objectiveUntil) {
				finishMarking(group, false);
			}
			return;
		}
		if (group.objective == GroupObjective.STALK) {
			if (arrived && !group.physical()) {
				finishStalking(group, true, true);
			} else if (now() >= group.objectiveUntil) {
				finishStalking(group, false, false);
			}
			return;
		}
		if (group.objective == GroupObjective.SPY) {
			if (!group.physical() || now() >= group.objectiveUntil) { slipAway(group); }
			return;
		}
		if (group.objective == GroupObjective.INVADE_VILLAGE && arrived) {
			invadeOffscreen(group, elapsed);
			return;
		}
		if (group.foraging && forage(group, arrived)) { return; }
		if (arrived && group.arrivedAt < 0L) {
			group.arrivedAt = now();
			arrive(group);
			return;
		}
		if (arrived && group.objective == GroupObjective.REPORT && deliverReport(group)) { return; }
		if (!group.foraging && now() >= group.nextIntelAt && considerIntelligence(group)) { return; }
		if (considerWatching(group)) { return; }
		considerParty(group);
		if (now() >= group.objectiveUntil) {
			if (group.physical() && group.arrivedAt >= 0L && group.lastEncounterAt < group.arrivedAt
					&& (group.objective == GroupObjective.INVESTIGATE || group.objective == GroupObjective.SCOUT)) {
				foundNobody(group);
				if (group.objective == GroupObjective.REPORT) { return; }
			}
			splitIfUnwieldy(group, Math.max(elapsed, 1000L));
			chooseRoutine(group);
		}
	}

	private void arrive(PopulationGroup group) {
		switch (group.objective) {
			case INVESTIGATE, SCOUT -> {
				// If a survivor were here this place would be loaded and the group physical. They look around and find it empty.
				if (!group.physical()) { foundNobody(group); }
				group.objectiveUntil = now() + 1200L + this.random.nextInt(1200);
			}
			case RECRUIT -> {
				group.nextSocialAt = now();
				group.objectiveUntil = now() + 6000L;
			}
			case SCAVENGE -> group.objectiveUntil = now() + 600L + this.random.nextInt(1800);
			// The others may be out. A messenger waits at their camp for a day.
			case REPORT -> group.objectiveUntil = now() + DAY;
			case OCCUPY, RELOCATE, MIGRATE -> {
				settle(group);
				group.objectiveUntil = now() + Math.round((0.5D + this.random.nextDouble() * 1.5D) * DAY);
			}
			case RETREAT -> group.assign(GroupObjective.REGROUP, group.x, group.z,
					Math.max(now() + 2000L, Math.min(group.recoveringUntil, now() + DAY)));
			case ROAM -> {
				group.objectiveUntil = now() + 400L + this.random.nextInt(2400);
				PopulationCamp camp = campOf(group);
				if (camp == null && wanders(group)) {
					// They go through the place, and on.
					group.beenTo(GroupEconomy.patchAt(group.x, group.z));
					group.objectiveUntil = now() + 400L + this.random.nextInt(900);
				}
				if (temporary(camp) && athome(group, camp)) { cameBack(group, camp); }
			}
			default -> group.objectiveUntil = now() + 400L + this.random.nextInt(2400);
		}
	}

	private boolean deliverReport(PopulationGroup group) {
		if (group.physical()) { return false; }
		for (PopulationGroup other : this.state.groups.values()) {
			if (other != group && !other.physical() && other.intelligent() && other.raidId == null
					&& (other.id().equals(group.parent) || other.size() >= this.config.get().raids.minRaidMembers)
					&& other.distanceSquared(group.x, group.z) < 100.0D * 100.0D) {
				if (exchange(group, other) > 0) { this.state.count(Metric.REPORTS_DELIVERED); }
				other.nextIntelAt = Math.min(other.nextIntelAt, now() + 3000L);
				meet(other, group);
				if (this.state.groups.get(group.id()) == group) { chooseRoutine(group); }
				return true;
			}
		}
		return false;
	}

	/** Looked where a survivor was supposed to be, saw nothing: that lead is worth much less now. */
	private void foundNobody(PopulationGroup group) {
		UUID discovery = group.subjectDiscovery;
		this.chronicle.searchedInVain(group);
		for (PopulationMember member : group.members()) {
			member.memories().removeIf(memory -> memory.kind() == PopulationMemory.Kind.SURVIVOR
					&& memory.distanceSquared(group.x, group.z) < 96.0D * 96.0D
					|| memory.discovery().equals(discovery) && this.random.nextDouble() < 0.6D);
		}
		PopulationGroup parent = this.state.group(group.parent);
		if (parent != null) { returnTo(group, parent); }
	}

	private void returnTo(PopulationGroup scout, PopulationGroup parent) {
		if (scout.foraging) {
			PopulationCamp camp = campOf(parent);
			scout.assign(GroupObjective.HAUL, camp == null ? parent.territoryX : camp.x, camp == null ? parent.territoryZ : camp.z, now() + DAY);
			return;
		}
		boolean camped = parent.warning != null;
		scout.assign(GroupObjective.REPORT, camped ? parent.x : parent.territoryX, camped ? parent.z : parent.territoryZ, now() + 2L * DAY);
	}

	private void settle(PopulationGroup group) {
		group.territoryX = group.x;
		group.territoryZ = group.z;
		for (PopulationVillage village : this.state.villages.values()) {
			if (village.state == State.OVERRUN && village.contains(group.x, group.z, 24)
					&& (group.objective == GroupObjective.OCCUPY || village.id().equals(group.homeVillage))) {
				group.homeVillage = village.id();
				return;
			}
			if (village.state == State.CLEARED && village.contains(group.x, group.z, 24) && !this.world.ticking(village.x(), village.z())
					&& nearestSurvivorSquared(village.x(), village.z()) > 256.0D * 256.0D) {
				group.homeVillage = village.id();
				village.lastCrossedSeen = now();
				change(village, State.OVERRUN);
				return;
			}
		}
		group.homeVillage = null;
	}

	/**
	 * The only place a raid can begin. The leader reviews what it personally knows; no other group's knowledge, no player
	 * position and no elapsed-time rule takes part.
	 */
	private boolean considerIntelligence(PopulationGroup group) {
		group.nextIntelAt = now() + 5000L + this.random.nextInt(9000);
		if (now() < group.recoveringUntil || group.objective == GroupObjective.RETREAT
				|| group.objective == GroupObjective.SCOUT || group.objective == GroupObjective.REPORT) {
			return false;
		}
		PopulationMember leader = group.leader();
		if (leader == null) { return false; }
		CrossedNomadConfig.Raids raids = this.config.get().raids;
		PopulationMemory base = best(leader, PopulationMemory.Kind.BASE);
		if (base != null && !this.chronicle.regrouping(group) && MemoryRules.canCommunicate(leader.tier()) && raids.raidsEnabled && raids.raidBaseTargetingEnabled) {
			int out = away(group);
			if (group.size() + out < raids.minRaidMembers && !group.crew) { return report(group); }
			if (out > 0) {
				// Nothing is decided before everybody is back, and until then nobody else goes.
				PopulationCamp camp = campOf(group);
				if (camp != null) { camp.nextPartyAt = Math.max(camp.nextPartyAt, now() + 6000L); }
				group.nextIntelAt = now() + 1200L;
				return false;
			}
			double distance = Math.sqrt(base.distanceSquared(group.x, group.z));
			double danger = 0.0D;
			for (PopulationMemory memory : leader.memories()) {
				if (memory.kind() == PopulationMemory.Kind.DANGER && memory.distanceSquared(base.x(), base.z()) < 128.0D * 128.0D) {
					danger += memory.weight() * MemoryRules.confidence(memory, now());
				}
			}
			PopulationMember scout = spareScout(group);
			RaidJudgement judgement = RaidJudgement.judge(base, now(), group.strength(), group.size(), distance, danger,
					aggression(group), group.scoutAttempts, group.recruitAttempts, scout != null && !group.physical(), raids,
					this.config.get().heat, heat(base.subject()), takenOver(base.x(), base.z()), hungerResolve(group));
			switch (judgement.decision()) {
				case ATTACK -> {
					// A plan that looks good is still not carried out the moment it is made.
					if (this.random.nextDouble() < 0.5D) { return attack(group, base); }
					return false;
				}
				case SCOUT -> {
					group.scoutAttempts++;
					PopulationGroup detail = detach(group, List.of(scout));
					detail.parent = group.id();
					detail.assign(GroupObjective.SCOUT, base.x(), base.z(), now() + 2L * DAY);
					detail.subjectDiscovery = base.discovery();
					this.state.count(Metric.SCOUTS_SENT);
					return false;
				}
				case RECRUIT -> {
					group.recruitAttempts++;
					return recruit(group);
				}
				case ABANDON -> {
					leader.memories().remove(base);
					group.scoutAttempts = 0;
					group.recruitAttempts = 0;
				}
				case POSTPONE -> { }
			}
		}
		PopulationMemory sighting = best(leader, PopulationMemory.Kind.SURVIVOR);
		if (sighting != null && leader.tier() != CrossedArchetype.SCATTERED
				&& MemoryRules.confidence(sighting, now()) > 0.35D
				&& sighting.distanceSquared(group.x, group.z) < 700.0D * 700.0D
				&& this.random.nextDouble() < 0.25D + group.aggression() * 0.4D) {
			group.assign(GroupObjective.INVESTIGATE, sighting.x(), sighting.z(), now() + 12000L);
			group.subjectDiscovery = sighting.discovery();
			return true;
		}
		PopulationMemory settlement = best(leader, PopulationMemory.Kind.VILLAGE);
		if (settlement != null && this.config.get().villages.invasionsEnabled && group.size() >= 4) {
			PopulationVillage village = this.state.village(settlement.discovery());
			double defence = village == null ? 0.0D : 2.0D + village.golems * 2.5D + village.villagers * 0.1D;
			if (village == null || !village.state.inhabited() || settlement.failedAttacks() > 1) {
				leader.memories().remove(settlement);
			} else if (group.strength() > defence && this.random.nextDouble() < 0.10D + 0.25D * group.aggression()) {
				group.assign(GroupObjective.INVADE_VILLAGE, village.x(), village.z(), now() + 2L * DAY);
				group.subjectDiscovery = village.id();
				return true;
			}
		}
		return this.chronicle.follow(group);
	}

	/** Empty stomachs make up a leader's mind about a place they know. They never tell anybody of one. */
	private double hungerResolve(PopulationGroup group) {
		if (!this.economy.enabled()) { return 0.0D; }
		double want = Math.max(group.hunger / 2.0D, 1.0D - this.economy.daysLeft(group, campOf(group)) / 3.0D);
		return this.economy.settings().hungerRaidResolve * Math.max(0.0D, Math.min(1.0D, want));
	}

	private double aggression(PopulationGroup group) {
		return Math.min(1.0D, group.aggression() + (this.chronicle.has(group, NamedCrew.Temper.RUTHLESS) ? 0.25D : 0.0D));
	}

	private PopulationMemory best(PopulationMember member, PopulationMemory.Kind kind) {
		PopulationMemory best = null;
		for (PopulationMemory memory : member.memories()) {
			if (memory.kind() == kind && (best == null
					|| MemoryRules.confidence(memory, now()) > MemoryRules.confidence(best, now()))) {
				best = memory;
			}
		}
		return best;
	}

	private static PopulationMember spareScout(PopulationGroup group) {
		if (group.size() < 6) { return null; }
		PopulationMember leader = group.leader();
		for (PopulationMember member : group.members()) {
			if (member != leader && MemoryRules.canCommunicate(member.tier())) { return member; }
		}
		return null;
	}

	/** Too few to act alone: take the news to a crew whose ground this group knows about. */
	private boolean report(PopulationGroup group) {
		if (group.foraging) {
			PopulationGroup home = this.state.group(group.parent);
			if (home != null) {
				returnTo(group, home);
				// Quietly, and without stopping for anything.
				group.objective = GroupObjective.REPORT;
				return true;
			}
		}
		PopulationGroup best = null;
		double nearest = 1500.0D * 1500.0D;
		for (PopulationGroup other : this.state.groups.values()) {
			if (other == group || !other.intelligent() || other.size() < this.config.get().raids.minRaidMembers || other.raidId != null) { continue; }
			double dx = other.territoryX - group.x;
			double dz = other.territoryZ - group.z;
			if (dx * dx + dz * dz < nearest) {
				nearest = dx * dx + dz * dz;
				best = other;
			}
		}
		if (best == null) { return false; }
		group.assign(GroupObjective.REPORT, best.territoryX, best.territoryZ, now() + 3L * DAY);
		return true;
	}

	private boolean recruit(PopulationGroup group) {
		// Who cannot feed their own does not look for more, and a crew does not take in just anybody all the time.
		if (group.hunger > 1.0D || !this.chronicle.recruiting(group)) { return false; }
		PopulationGroup best = null;
		double nearest = 900.0D * 900.0D;
		for (PopulationGroup other : this.state.groups.values()) {
			if (other == group || other.crew || other.homeVillage != null || other.raidId != null || other.parent != null
					|| rank(other) >= rank(group) || other.crewId != null
					|| other.size() + group.size() + (group.crewId != null ? outside(other) : 0) > room(group)) { continue; }
			double distance = other.distanceSquared(group.x, group.z);
			if (distance < nearest) {
				nearest = distance;
				best = other;
			}
		}
		if (best == null) { return false; }
		group.assign(GroupObjective.RECRUIT, best.x, best.z, now() + 18000L);
		return true;
	}

	/** Large bands without a planner fall apart over time, which keeps group sizes where they started. */
	private void splitIfUnwieldy(PopulationGroup group, long elapsed) {
		if (group.crew || group.physical() || group.raidId != null || group.parent != null || group.size() < 5) { return; }
		double perDay = group.homeVillage != null ? 0.02D : group.size() > 20 ? 0.12D : group.size() > 9 ? 0.09D : 0.05D;
		if (this.random.nextDouble() >= perDay * Math.min(1.5D, elapsed / (double) DAY + 0.25D)) { return; }
		int leaving = Math.max(1, Math.min(group.size() / 2, 1 + this.random.nextInt(Math.max(2, group.size() / 3))));
		List<PopulationMember> band = new ArrayList<>();
		PopulationMember leader = group.leader();
		for (int i = group.size() - 1; i >= 0 && band.size() < leaving; i--) {
			if (group.members().get(i) != leader) { band.add(group.members().get(i)); }
		}
		chooseRoutine(detach(group, band));
	}

	/** Everyday life. Nothing here depends on players. */
	void chooseRoutine(PopulationGroup group) {
		if (group.parent == null) { group.foundOccupied = null; }
		PopulationGroup parent = this.state.group(group.parent);
		if (parent != null) {
			returnTo(group, parent);
			return;
		}
		if (group.foraging && group.parent != null) {
			inherit(group);
			return;
		}
		group.parent = null;
		double roll = this.random.nextDouble();
		PopulationMember leader = group.leader();
		PopulationMemory danger = leader == null ? null : best(leader, PopulationMemory.Kind.DANGER);
		if (danger != null && group.homeVillage == null && now() - danger.observedAt() < DAY
				&& danger.distanceSquared(group.x, group.z) < 200.0D * 200.0D && roll < 0.6D) {
			double angle = Math.atan2(group.z - danger.z(), group.x - danger.x()) + (this.random.nextDouble() - 0.5D);
			head(group, GroupObjective.RELOCATE, group.x, group.z, angle, 250.0D + this.random.nextInt(350), DAY);
			return;
		}
		PopulationVillage home = this.state.village(group.homeVillage);
		if (home != null) {
			if (roll < 0.003D && !group.crew) {
				group.homeVillage = null;
				migrate(group);
			} else if (roll < 0.25D && group.crew) {
				head(group, GroupObjective.PATROL, home.x(), home.z(), this.random.nextDouble() * Math.PI * 2.0D, 60.0D + this.random.nextInt(140), 9000L);
			} else {
				group.assign(GroupObjective.OCCUPY, home.x(), home.z(), now() + DAY / 2L);
			}
			return;
		}
		PopulationCamp camp = campOf(group);
		if (camp != null && !temporary(camp)) {
			liveAt(group, camp, roll);
			return;
		}
		if (camp == null && wanders(group)) {
			wander(group);
			return;
		}
		if (group.hunger > 0.5D && now() >= group.recoveringUntil && this.random.nextDouble() < 0.5D && huntElsewhere(group)) { return; }
		if (camp != null) {
			stopAt(group, camp, roll);
			return;
		}
		if (group.crew) {
			if (now() < group.recoveringUntil || roll < 0.30D) {
				if (group.distanceSquared(group.territoryX, group.territoryZ) > 64.0D * 64.0D) {
					group.assign(GroupObjective.PATROL, group.territoryX, group.territoryZ, now() + DAY);
				} else {
					group.assign(GroupObjective.REST, group.x, group.z, now() + 4000L + this.random.nextInt(8000));
				}
			} else if (group.size() < 8 && roll < 0.42D && recruit(group)) {
				return;
			} else if (roll < 0.46D) {
				migrate(group);
				if (group.objective == GroupObjective.MIGRATE) { group.objective = GroupObjective.RELOCATE; }
			} else {
				head(group, GroupObjective.PATROL, group.territoryX, group.territoryZ, this.random.nextDouble() * Math.PI * 2.0D,
						80.0D + this.random.nextInt(260), DAY);
			}
			return;
		}
		if (now() < group.recoveringUntil || roll < 0.45D) {
			group.assign(GroupObjective.REST, group.x, group.z, now() + 3000L + this.random.nextInt(12000));
		} else if (roll < (crowding(PopulationState.regionAt(group.x, group.z)) > settings().groupsPerRegion * 1.5D ? 0.94D : 0.975D)) {
			// Around the ground they know. Only a migration moves that ground, so emptied land does not refill by drift.
			head(group, GroupObjective.ROAM, group.territoryX, group.territoryZ, this.random.nextDouble() * Math.PI * 2.0D,
					60.0D + this.random.nextInt(340), DAY);
		} else if (roll < 0.99D || !occupyRuin(group)) {
			migrate(group);
		}
	}

	/**
	 * Scattered and Packs without a place of their own: on the road, all of them together and nobody in front. Whoever is
	 * after a sighting, a raid or a village is not wandering.
	 */
	public boolean wanders(PopulationGroup group) {
		return !group.crew && group.crewId == null && !group.foraging && group.parent == null && group.homeVillage == null && group.raidId == null && group.warning == null
				&& group.settlement() == Settlement.ENCAMPMENT;
	}

	/**
	 * What comes next for a band on the road. Mostly the next stretch, roughly the way they were going, and now and then a
	 * break. They think about it far more often than they used to, so whatever changes the world for good (moving away,
	 * taking over a ruin, following the food) goes by the time that has passed and not by how often they are asked.
	 */
	private void wander(PopulationGroup group) {
		double passed = group.wanderedAt <= 0L ? 1.0D : Math.min(1.5D, (now() - group.wanderedAt) / WANDER_ROUTINE);
		group.wanderedAt = now();
		boolean rested = group.objective == GroupObjective.REST || group.objective == GroupObjective.REGROUP;
		if (now() < group.recoveringUntil) {
			group.assign(GroupObjective.REST, group.x, group.z, now() + 2000L + this.random.nextInt(4000));
			return;
		}
		if (group.hunger > 0.5D && this.random.nextDouble() < 0.5D * passed && huntElsewhere(group)) { return; }
		if (this.random.nextDouble() < 0.01D * passed && occupyRuin(group)) { return; }
		boolean crowded = crowding(PopulationState.regionAt(group.x, group.z)) > settings().groupsPerRegion * 1.5D;
		if (this.random.nextDouble() < (crowded ? 0.055D : 0.02D) * passed) {
			migrate(group);
			return;
		}
		boolean hungry = lowOnFood(group);
		if (!rested && this.random.nextDouble() < (hungry ? 0.2D : 0.55D)) {
			group.assign(GroupObjective.REST, group.x, group.z, now() + 1200L + this.random.nextInt(hungry ? 1200 : 3600));
			return;
		}
		pressOn(group, hungry);
	}

	/**
	 * The next stretch of the way. Straight on is best, unless something worth a look lies to one side, the food is
	 * elsewhere, or they are getting too far from the ground they know: then the way bends round, so a band goes in wide
	 * circles and nobody's land empties by drift.
	 */
	private void pressOn(PopulationGroup group, boolean hungry) {
		double heading = Double.isNaN(group.heading) ? this.random.nextDouble() * Math.PI * 2.0D : group.heading;
		double best = -Double.MAX_VALUE;
		double[] to = null;
		for (int look = 0; look < 12; look++) {
			double turn = (look < 8 ? 1.1D : Math.PI) * (this.random.nextDouble() * 2.0D - 1.0D);
			double distance = 130.0D + this.random.nextInt(170);
			double x = group.x + Math.cos(heading + turn) * distance;
			double z = group.z + Math.sin(heading + turn) * distance;
			if (!open(x, z) || this.world.suitability((int) (group.x + x) / 2, (int) (group.z + z) / 2) <= 0.0D
					|| lossesAt(x, z) > 9.0D && this.random.nextDouble() < 0.85D) { continue; }
			double worth = worth(group, x, z, heading, hungry) + 0.35D * this.random.nextDouble();
			if (worth > best) {
				best = worth;
				to = new double[] {x, z};
			}
		}
		for (double[] sight : sights(group)) {
			if (!open(sight[0], sight[1])) { continue; }
			double worth = worth(group, sight[0], sight[1], heading, hungry) + 0.7D;
			if (worth > best) {
				best = worth;
				to = sight;
			}
		}
		if (to == null) {
			// Hemmed in. Any way out will do.
			head(group, GroupObjective.ROAM, group.territoryX, group.territoryZ, this.random.nextDouble() * Math.PI * 2.0D, 60.0D + this.random.nextInt(340), DAY);
			return;
		}
		setOut(group, to[0], to[1]);
	}

	private double worth(PopulationGroup group, double x, double z, double heading, boolean hungry) {
		double onward = Math.cos(Math.atan2(z - group.z, x - group.x) - heading);
		// The pull back begins early and grows slowly, so the way bends and does not break off.
		double far = Math.sqrt(square(x - group.territoryX) + square(z - group.territoryZ)) / WANDER_RANGE;
		long patch = GroupEconomy.patchAt(x, z);
		double food = this.economy.enabled() ? this.economy.foodIn(patch) / Math.max(1.0D, this.economy.settings().landFood) : 0.0D;
		return 1.2D * onward - square(Math.max(0.0D, far - 0.3D)) * 1.3D + (hungry ? 1.8D : 0.3D) * food - (group.knows(patch) ? 0.8D : 0.0D);
	}

	/**
	 * Places nearby worth going to see: villages nobody lives in and camps somebody has left. Not where people have died:
	 * that is mostly round a survivor's door, and would bring band after band there without any of them having found it.
	 */
	private List<double[]> sights(PopulationGroup group) {
		List<double[]> sights = new ArrayList<>();
		for (PopulationVillage village : this.state.villages.values()) { if (village.state == State.CLEARED) { sight(sights, group, village.x(), village.z()); } }
		for (PopulationCamp camp : this.state.camps) { if (camp.abandoned && !camp.scorched) { sight(sights, group, camp.x, camp.z); } }
		return sights;
	}

	private static void sight(List<double[]> sights, PopulationGroup group, double x, double z) {
		double distance = group.distanceSquared(x, z);
		if (distance > square(64.0D) && distance < square(320.0D) && !group.knows(GroupEconomy.patchAt(x, z))) { sights.add(new double[] {x, z}); }
	}

	private void setOut(PopulationGroup group, double x, double z) {
		group.heading = Math.atan2(z - group.z, x - group.x);
		group.assign(GroupObjective.ROAM, x, z, now() + DAY);
	}

	/** Ground a band would walk to by itself. Nobody sets out for a living village by accident. */
	private boolean open(double x, double z) {
		return this.state.regions.containsKey(PopulationState.regionAt(x, z)) && this.world.suitability((int) x, (int) z) > 0.0D && peacefulVillageNear(x, z, 48) == null;
	}

	/** Less than they like to have on them. */
	private boolean lowOnFood(PopulationGroup group) {
		return this.economy.enabled() && group.food >= 0.0D && group.food < this.economy.needPerDay(group) * GroupEconomy.LOW_FOOD_DAYS;
	}

	private static double square(double value) { return value * value; }

	/** Something to eat has come into sight. The break is over. */
	void cutShort(PopulationGroup group) {
		if (group.objective == GroupObjective.REST) { group.objectiveUntil = Math.min(group.objectiveUntil, now()); }
	}

	/** The ground here is picked clean. They look around and go where there are more tracks. */
	private boolean huntElsewhere(PopulationGroup group) {
		double[] best = null;
		double most = this.economy.foodIn(GroupEconomy.patchAt(group.x, group.z)) + 2.0D;
		double angle = this.random.nextDouble() * Math.PI * 2.0D;
		for (int look = 0; look < 6; look++, angle += Math.PI / 3.0D) {
			double distance = 110.0D + this.random.nextInt(230);
			double x = group.x + Math.cos(angle) * distance;
			double z = group.z + Math.sin(angle) * distance;
			if (!this.state.regions.containsKey(PopulationState.regionAt(x, z)) || this.world.suitability((int) x, (int) z) <= 0.0D
					|| lossesAt(x, z) > 9.0D || peacefulVillageNear(x, z, 48) != null) { continue; }
			double food = this.economy.foodIn(GroupEconomy.patchAt(x, z));
			if (food > most) {
				most = food;
				best = new double[] {x, z};
			}
		}
		if (best == null) { return false; }
		group.assign(GroupObjective.RELOCATE, best[0], best[1], now() + DAY);
		this.state.count(Metric.HUNGER_MOVES);
		return true;
	}

	private void head(PopulationGroup group, GroupObjective objective, double fromX, double fromZ, double angle, double distance, long duration) {
		for (int attempt = 0; attempt < 8; attempt++) {
			double x = fromX + Math.cos(angle) * distance;
			double z = fromZ + Math.sin(angle) * distance;
			// Nobody sets out for a living village by accident; finding one is a discovery of its own.
			// Ground that reeks of dead Crossed is mostly left alone.
			boolean shunned = objective != GroupObjective.RETREAT && lossesAt(x, z) > 9.0D && this.random.nextDouble() < 0.85D;
			if (!shunned && this.state.regions.containsKey(PopulationState.regionAt(x, z))
					&& this.world.suitability((int) x, (int) z) > 0.0D && peacefulVillageNear(x, z, 48) == null) {
				group.assign(objective, x, z, now() + duration);
				return;
			}
			angle += 0.8D;
		}
		group.assign(GroupObjective.REST, group.x, group.z, now() + 4000L);
	}

	/** Toward the neighbouring region with the most room, avoiding where many recently died. */
	private void migrate(PopulationGroup group) {
		int rx = (int) Math.floor(group.x / REGION_SIZE);
		int rz = (int) Math.floor(group.z / REGION_SIZE);
		double bestRoom = -Double.MAX_VALUE;
		int bestX = 0;
		int bestZ = 0;
		for (int dx = -1; dx <= 1; dx++) {
			for (int dz = -1; dz <= 1; dz++) {
				long key = PopulationState.regionKey(rx + dx, rz + dz);
				Region region = this.state.regions.get(key);
				if (dx == 0 && dz == 0 || region == null || region.capacity < 0.3D) { continue; }
				double room = (region.capacity - crowding(key)) / region.capacity
						- lossesAt((rx + dx + 0.5D) * REGION_SIZE, (rz + dz + 0.5D) * REGION_SIZE) / 9.0D + this.random.nextDouble() * 0.7D;
				if (room > bestRoom) {
					bestRoom = room;
					bestX = rx + dx;
					bestZ = rz + dz;
				}
			}
		}
		if (bestRoom < 0.0D) {
			head(group, GroupObjective.ROAM, group.x, group.z, this.random.nextDouble() * Math.PI * 2.0D, 200.0D, DAY);
			return;
		}
		double targetX = (bestX + 0.15D + this.random.nextDouble() * 0.7D) * REGION_SIZE;
		double targetZ = (bestZ + 0.15D + this.random.nextDouble() * 0.7D) * REGION_SIZE;
		if (this.world.suitability((int) targetX, (int) targetZ) <= 0.0D || peacefulVillageNear(targetX, targetZ, 48) != null) {
			group.assign(GroupObjective.REST, group.x, group.z, now() + 3000L);
			return;
		}
		group.assign(GroupObjective.MIGRATE, targetX, targetZ, now() + 2L * DAY);
	}

	private boolean occupyRuin(PopulationGroup group) {
		if (group.size() < 3) { return false; }
		for (PopulationVillage village : this.state.villages.values()) {
			if (village.state == State.CLEARED && village.distanceSquared(group.x, group.z) < 700.0D * 700.0D
					&& lossesAt(village.x(), village.z()) < 3.0D) {
				group.assign(GroupObjective.OCCUPY, village.x(), village.z(), now() + 2L * DAY);
				return true;
			}
		}
		return false;
	}

	// ---------------------------------------------------------------- warnings

	/** The decision has been made. What is left open is whether the survivor gets to know. */
	private boolean attack(PopulationGroup group, PopulationMemory base) {
		for (PopulationGroup other : this.state.groups.values()) {
			// Somebody else is already at that door.
			if (other != group && other.warning != null
					&& base.distanceSquared(other.warning.target().x(), other.warning.target().z()) < 256.0D * 256.0D) { return false; }
		}
		CrossedNomadConfig.Warnings warnings = this.config.get().warnings;
		boolean named = group.highestTier() == CrossedArchetype.NAMED_CREW;
		if (!warnings.warningsEnabled || this.random.nextDouble() < (named ? warnings.namedNoWarningChance : warnings.hunterNoWarningChance)) {
			return startRaid(group, base) != null;
		}
		return beginWarning(group, base) != null;
	}

	PopulationWarning beginWarning(PopulationGroup group, PopulationMemory base) {
		CrossedNomadConfig.Warnings warnings = this.config.get().warnings;
		return beginWarning(group, base, group.highestTier() == CrossedArchetype.NAMED_CREW ? warnings.namedMarkingNights : warnings.hunterMarkingNights);
	}

	PopulationWarning beginWarning(PopulationGroup group, PopulationMemory base, int nights) {
		if (group.raidId != null || group.warning != null || group.size() + away(group) < this.config.get().raids.minRaidMembers) { return null; }
		for (PopulationRaid raid : this.state.raids.values()) {
			if (base.distanceSquared(raid.x(), raid.z()) < 256.0D * 256.0D) { return null; }
		}
		PopulationCamp home = campOf(group);
		if (!athome(group, home)) { home = null; }
		group.warning = new PopulationWarning(base.copy(), nights, now());
		group.watch = null;
		group.scoutAttempts = 0;
		group.recruitAttempts = 0;
		if (this.config.get().camps.constructionEnabled && home != null) { this.economy.takeMaterial(group, home, CampPlan.bivouac(0).total()); }
		double angle = Math.atan2(group.z - base.z(), group.x - base.x());
		double x = group.x;
		double z = group.z;
		for (int attempt = 0; attempt < 12; attempt++) {
			double turned = angle + (attempt % 2 == 0 ? 1 : -1) * (attempt + 1) / 2 * 0.5D;
			double campX = base.x() + Math.cos(turned) * CAMP_DISTANCE;
			double campZ = base.z() + Math.sin(turned) * CAMP_DISTANCE;
			if (this.world.suitability((int) campX, (int) campZ) > 0.0D && peacefulVillageNear(campX, campZ, 48) == null) {
				x = campX;
				z = campZ;
				break;
			}
		}
		// Somebody has camped near here before.
		for (PopulationCamp left : this.state.camps) {
			double away = Math.sqrt(left.distanceSquared(base.x(), base.z()));
			if (left.abandoned && !left.scorched && left.built && away >= CAMP_DISTANCE - 40.0D && away <= CAMP_DISTANCE + 80.0D) {
				x = left.x;
				z = left.z;
				break;
			}
		}
		camp(group, x, z);
		this.state.count(Metric.WARNINGS_BEGUN);
		this.listener.warningStarted(group.warning, group);
		return group.warning;
	}

	/** Debug entry: like {@link #orderRaid}, but announced. */
	public PopulationWarning orderWarning(PopulationGroup group, UUID subject, int x, int y, int z) {
		PopulationMember leader = group.leader();
		if (leader == null || !MemoryRules.canCommunicate(leader.tier())) { return null; }
		return beginWarning(group, new PopulationMemory(PopulationSeeder.uuid(this.random), PopulationMemory.Kind.BASE, leader.id(),
				subject, x, y, z, now(), 0, 1.0F, 0));
	}

	private void camp(PopulationGroup group, double x, double z) {
		group.assign(GroupObjective.CAMP, x, z, now() + WARNING_LIFETIME);
	}

	private void dropWarning(PopulationGroup group) {
		group.warning = null;
		chooseRoutine(group);
	}

	/** Washing or breaking the marks changes nothing here. Only the crew itself can fall short. */
	private void actWarning(PopulationGroup group, boolean arrived) {
		PopulationWarning warning = group.warning;
		PopulationGroup detail = this.state.group(warning.detail);
		if (detail == null) { warning.detail = null; }
		int able = group.size() + (detail == null ? 0 : detail.size()) + away(group);
		if (!group.intelligent() || able < this.config.get().raids.minRaidMembers || !this.config.get().raids.raidsEnabled
				|| now() - warning.startedAt() > WARNING_LIFETIME) {
			dropWarning(group);
			return;
		}
		if (group.objective != GroupObjective.CAMP) {
			camp(group, group.x, group.z);
			return;
		}
		if (!arrived) { return; }
		if (group.arrivedAt < 0L) {
			group.arrivedAt = now();
			warning.lastActAt = now();
		}
		long time = this.world.timeOfDay(now());
		long night = Math.floorDiv(time, DAY);
		long hour = Math.floorMod(time, DAY);
		boolean marking = warning.visits < warning.nights();
		boolean dark = night != warning.lastNight && hour >= (marking ? NIGHTFALL : DUSK) && hour < DAWN;
		considerParty(group);
		// Where the sun never sets they do not wait for ever.
		if (!dark && now() - warning.lastActAt <= DAY + DAY / 2L) { return; }
		if (marking) { sendMarkers(group, night); } else { launch(group, detail, night); }
	}

	private PopulationGroup sendMarkers(PopulationGroup group, long night) {
		PopulationWarning warning = group.warning;
		warning.visits++;
		warning.lastNight = night;
		warning.lastActAt = now();
		List<PopulationMember> sent = new ArrayList<>();
		PopulationMember leader = group.leader();
		int wanted = group.size() >= 10 ? 3 : group.size() >= 6 ? 2 : 1;
		for (PopulationMember member : group.members()) {
			if (member != leader && sent.size() < wanted) { sent.add(member); }
		}
		if (sent.isEmpty()) { return null; }
		PopulationGroup detail = detach(group, sent);
		detail.parent = group.id();
		detail.markStage = warning.visits >= warning.nights() ? MarkingPlan.LAST_VISIT : Math.min(warning.visits, MarkingPlan.LAST_VISIT - 1);
		detail.assign(GroupObjective.MARK, warning.target().x(), warning.target().z(), now() + 9000L);
		detail.subjectDiscovery = warning.target().discovery();
		warning.detail = detail.id();
		this.state.count(Metric.MARKING_VISITS);
		return detail;
	}

	/** They have done what they came for, or given up on it, and go back to the camp. */
	void finishMarking(PopulationGroup detail, boolean leaveMarks) {
		PopulationGroup parent = this.state.group(detail.parent);
		if (leaveMarks && parent != null && parent.warning != null) {
			PopulationMemory target = parent.warning.target();
			leaveMarks(parent, target.x(), target.y(), target.z(), target.subject(), detail.markStage);
		}
		detail.nextSocialAt = now();
		if (parent != null && parent.warning != null) { markBase(parent.warning.target().x(), parent.warning.target().z()); }
		if (parent == null) { chooseRoutine(detail); } else { returnTo(detail, parent); }
	}

	/** Called by the live side when somebody has been at the base in person. */
	public void visitOver(PopulationGroup visitors, int marksMade) {
		if (visitors.objective == GroupObjective.STALK) {
			// Before they are given their way home, while the base is still where they are headed.
			if (marksMade > 0) { signLeft(visitors.targetX, visitors.targetZ); }
			finishStalking(visitors, false, true);
		} else {
			finishMarking(visitors, false);
		}
	}

	private void leaveMarks(PopulationGroup crew, int x, int y, int z, UUID subject, int stage) {
		markBase(x, z);
		if (this.state.pendingMarks.size() >= MAX_PENDING_MARKS) { this.state.pendingMarks.remove(0); }
		this.state.pendingMarks.add(new PendingMarks(x, y, z, stage, crew.highestTier() == CrossedArchetype.NAMED_CREW,
				crew.ledByBrute(), subject, now(), false, crew.signature()));
	}

	private void launch(PopulationGroup group, PopulationGroup detail, long night) {
		PopulationWarning warning = group.warning;
		// The last ones out are still on their way back.
		if (group.size() < this.config.get().raids.minRaidMembers && detail != null) { return; }
		if (away(group) > 0 && now() - warning.lastActAt < 2L * DAY) { return; }
		if (startRaid(group, warning.target()) != null) {
			group.warning = null;
		} else {
			warning.lastNight = night;
			warning.lastActAt = now();
		}
	}

	/** Players slept a night away. Whoever was waiting for that night, or already out in it, has used it. */
	private void noticeSleep(long elapsed) {
		long before = this.lastTimeOfDay;
		long time = this.world.timeOfDay(now());
		this.lastTimeOfDay = time;
		this.clockStopped = time == before;
		if (before == Long.MIN_VALUE || time - before < elapsed + 1000L || Math.floorMod(before, DAY) < DUSK
				|| Math.floorDiv(before, DAY) == Math.floorDiv(time, DAY)) { return; }
		long night = Math.floorDiv(before, DAY);
		for (PopulationGroup group : new ArrayList<>(this.state.groups.values())) {
			if (group.objective == GroupObjective.MARK) {
				finishMarking(group, true);
			} else if (group.objective == GroupObjective.STALK) {
				// They walked on while everybody slept, but no farther than a night allows.
				if (Math.sqrt(group.distanceSquared(group.targetX, group.targetZ)) <= settings().travelSpeed * 1.7D * (time - before)) {
					finishStalking(group, true, true);
				}
			} else if (group.warning != null && group.objective == GroupObjective.CAMP && group.arrivedAt >= 0L && group.warning.lastNight != night) {
				if (group.warning.visits < group.warning.nights()) {
					PopulationGroup detail = sendMarkers(group, night);
					if (detail != null) { finishMarking(detail, true); }
				} else {
					launch(group, this.state.group(group.warning.detail), night);
				}
			}
		}
	}

	// ---------------------------------------------------------------- watching

	/** Kept apart from the world's own chance, so that merely thinking about a base changes nothing else. */
	private double watchChance(UUID who) {
		return new java.util.SplittableRandom(who.getLeastSignificantBits() ^ who.getMostSignificantBits() * 31L ^ now()).nextDouble();
	}

	private void markBase(int x, int z) { markBase(x, z, 0); }

	private void markBase(int x, int z, int newSigns) {
		int signs = newSigns;
		for (PopulationState.Marked site : this.state.marked) {
			if (near(site.x(), site.z(), x, z, SAME_BASE) && now() - site.at() <= MARKS_REMEMBERED) { signs = Math.max(signs, site.signs() + newSigns); }
		}
		this.state.marked.removeIf(site -> near(site.x(), site.z(), x, z, SAME_BASE) || now() - site.at() > MARKS_REMEMBERED);
		this.state.marked.add(new PopulationState.Marked(x, z, now(), signs));
	}

	private static boolean near(double x, double z, double otherX, double otherZ, double distance) {
		double dx = x - otherX;
		double dz = z - otherZ;
		return dx * dx + dz * dz <= distance * distance;
	}

	/** Raids and announced raids are louder than any sign, and a base has only just been marked. */
	private boolean leftInPeace(PopulationMemory base) {
		for (PopulationRaid raid : this.state.raids.values()) {
			if (near(raid.x(), raid.z(), base.x(), base.z(), 256.0D)) { return false; }
		}
		for (PopulationGroup group : this.state.groups.values()) {
			if (group.warning != null && near(group.warning.target().x(), group.warning.target().z(), base.x(), base.z(), 256.0D)
					|| group.objective == GroupObjective.STALK && near(group.targetX, group.targetZ, base.x(), base.z(), SAME_BASE)) { return false; }
		}
		double cooldown = this.config.get().watching.baseCooldownDays * DAY;
		for (PopulationState.Marked site : this.state.marked) {
			if (near(site.x(), site.z(), base.x(), base.z(), SAME_BASE)
					&& now() - site.at() < cooldown * (1.0D + site.signs() * REPEATED_SIGNS)) { return false; }
		}
		return true;
	}

	/** In idle hours, somebody who knows a base may go and look at it again. Returns true if this group itself set out. */
	private boolean considerWatching(PopulationGroup group) {
		CrossedNomadConfig.Watching settings = this.config.get().watching;
		if (!settings.watchingEnabled || group.raidId != null || group.parent != null) { return false; }
		PopulationWatch watch = group.watch;
		if (watch == null) {
			PopulationMember leader = group.leader();
			if (leader == null || !MemoryRules.canCommunicate(leader.tier())) { return false; }
			PopulationMemory base = best(leader, PopulationMemory.Kind.BASE);
			if (base == null || base.discovery().equals(group.weighed)) { return false; }
			group.weighed = base.discovery();
			double chance = leader.tier() == CrossedArchetype.NAMED_CREW ? settings.namedWatchChance : settings.hunterWatchChance;
			if (this.chronicle.has(group, NamedCrew.Temper.PATIENT)) { chance = Math.min(1.0D, chance * 1.5D); }
			if (watchChance(leader.id()) >= chance) { return false; }
			watch = group.watch = new PopulationWatch(base.copy(), leader.id(), now());
			this.state.count(Metric.WATCHES_BEGUN);
		}
		PopulationGroup keeper = this.state.groupOf(watch.holder());
		if (keeper != group) {
			// Dead, and what they knew with them, or gone off with somebody else.
			group.watch = null;
			if (keeper != null && keeper.watch == null) { keeper.watch = watch; }
			return false;
		}
		if (watch.scout != null) {
			if (this.state.group(watch.scout) == null && now() >= watch.dueBack) {
				watch.scout = null;
				watch.lost++;
				this.state.count(Metric.WATCH_SCOUTS_LOST);
				restBetweenVisits(watch);
			}
			return false;
		}
		if (watch.lost >= 2 || watch.empty >= 2 || watch.sent >= settings.maxVisits || now() - watch.startedAt() > WATCH_LIFETIME) {
			group.watch = null;
			return false;
		}
		if (now() < watch.nextVisitAt || now() < group.recoveringUntil || !group.objective.idle()
				|| group.physical() && now() - group.lastEncounterAt < 2400L || !leftInPeace(watch.base())) { return false; }
		double distance = Math.sqrt(watch.base().distanceSquared(group.x, group.z));
		if (distance > settings.maxDistance) { return false; }
		long arrival = this.world.timeOfDay(now()) + Math.round(distance / (settings().travelSpeed * 1.7D));
		long hour = Math.floorMod(arrival, DAY);
		if (!this.clockStopped && (hour < NIGHTFALL || hour > DAWN - 2000L)) { return false; }
		return sendScout(group, watch, distance);
	}

	private boolean sendScout(PopulationGroup group, PopulationWatch watch, double distance) {
		PopulationMember scout = null;
		for (PopulationMember member : group.members()) {
			if (!member.id().equals(watch.holder()) && (scout == null || member.tier().ordinal() > scout.tier().ordinal())) { scout = member; }
		}
		// A crew that is only just strong enough to raid keeps everybody together.
		if (scout != null && group.size() == this.config.get().raids.minRaidMembers) { return false; }
		PopulationGroup out = group;
		if (scout != null) {
			out = detach(group, List.of(scout));
			out.parent = group.id();
		}
		int level = watch.level();
		out.assign(GroupObjective.STALK, watch.base().x(), watch.base().z(),
				now() + 2L * Math.round(distance / (settings().travelSpeed * 1.7D)) + 8000L);
		out.subjectDiscovery = watch.base().discovery();
		out.markStage = level;
		out.foundOccupied = null;
		watch.sent++;
		watch.scout = out.id();
		watch.dueBack = now() + 3L * DAY;
		this.state.count(Metric.WATCH_VISITS);
		return out == group;
	}

	/** @param there false when they gave up on the way */
	private void finishStalking(PopulationGroup scout, boolean leaveMarks, boolean there) {
		PopulationGroup keeper = scout.parent == null ? scout : this.state.group(scout.parent);
		PopulationWatch watch = keeper == null ? null : keeper.watch;
		if (there) {
			// What somebody standing there cannot miss: whether anybody is home.
			scout.foundOccupied = nearestSurvivorSquared(scout.targetX, scout.targetZ) <= HEARING * HEARING;
			if (leaveMarks && watch != null) {
				PopulationMemory base = watch.base();
				if (this.state.pendingMarks.size() >= MAX_PENDING_MARKS) { this.state.pendingMarks.remove(0); }
				this.state.pendingMarks.add(new PendingMarks(base.x(), base.y(), base.z(), scout.markStage,
						keeper.highestTier() == CrossedArchetype.NAMED_CREW, keeper.ledByBrute(), base.subject(), now(), true, keeper.signature()));
				signLeft(base.x(), base.z());
			}
		}
		scout.nextSocialAt = now();
		if (keeper == null || keeper == scout) {
			if (watch != null) { hearScout(scout, scout.foundOccupied); }
			// Gone before anybody looks out, rather than idling next to the house and finding it all over again.
			head(scout, GroupObjective.RETREAT, scout.targetX, scout.targetZ, watchChance(scout.id()) * Math.PI * 2.0D, 400.0D, DAY);
		} else {
			returnTo(scout, keeper);
		}
	}

	private void signLeft(double x, double z) {
		markBase((int) x, (int) z, 1);
		this.state.count(Metric.WATCH_SIGNS);
	}

	private void hearScout(PopulationGroup keeper, Boolean occupied) {
		PopulationWatch watch = keeper.watch;
		watch.scout = null;
		if (occupied != null && occupied) {
			watch.confirmed++;
			watch.empty = 0;
		} else if (occupied != null) {
			watch.empty++;
		}
		restBetweenVisits(watch);
	}

	private void restBetweenVisits(PopulationWatch watch) {
		watch.nextVisitAt = now() + Math.round(this.config.get().watching.crewCooldownDays * (0.75D + watchChance(watch.holder()) * 0.5D) * DAY);
	}

	// ---------------------------------------------------------------- camps

	/** The camp this group lives at now: before an attack the one near the base, otherwise its home. Null if it has none. */
	public PopulationCamp campOf(PopulationGroup group) {
		if (group == null) { return null; }
		UUID owner = group.foraging ? group.parent : group.id();
		PopulationGroup household = this.state.group(owner);
		if (household == null) { return null; }
		for (PopulationCamp camp : this.state.camps) {
			if (!camp.abandoned && camp.owner.equals(owner) && camp.siege == (household.warning != null)) { return camp; }
		}
		return null;
	}

	/** Physical hunters share the same budget as the rest of their living group. Querying it never provisions a new member. */
	boolean needsMeat(PopulationGroup group) {
		if (group == null || group.food < 0.0D || !this.economy.enabled() || group.raidId != null || group.objective.evasive()) { return false; }
		// The heaviest tier eats one unit per member-day. Most targeting queries can skip even walking the roster.
		if (group.food >= group.size() * this.economy.settings().foodPerMemberPerDay * GroupEconomy.LOW_FOOD_DAYS) { return false; }
		double daily = this.economy.needPerDay(group);
		double reserve = daily * GroupEconomy.LOW_FOOD_DAYS;
		// Skip the camp lookup when their pockets alone suffice. Don't hunt if even one food item won't fit.
		if (group.food >= reserve || daily * this.economy.settings().carryDays - group.food + 1.0E-9D < GroupEconomy.FOOD_PER_ITEM) { return false; }
		PopulationCamp home = campOf(group);
		return !athome(group, home) || temporary(home) || group.food + home.food < reserve;
	}

	/** Has nothing to do but live here. */
	public boolean athome(PopulationGroup group, PopulationCamp camp) {
		return camp != null && group.raidId == null && camp.distanceSquared(group.x, group.z) <= AT_CAMP * AT_CAMP
				// Out for a while, all of them, and only just on their way.
				&& !(temporary(camp) && group.objective == GroupObjective.ROAM && camp.distanceSquared(group.targetX, group.targetZ) > AT_CAMP * AT_CAMP)
				&& (group.objective.idle() || group.objective == GroupObjective.CAMP || group.objective == GroupObjective.HAUL);
	}

	/** Stays at home for now, wherever its leader has run off to. */
	boolean staying(PopulationGroup group, PopulationCamp camp) {
		return camp != null && group.raidId == null && !group.foraging && group.objective == GroupObjective.REST
				&& camp.distanceSquared(group.targetX, group.targetZ) <= AT_CAMP * AT_CAMP;
	}

	/** At home, with a camp that is not finished and something to go on with. */
	boolean hasWork(PopulationGroup group, PopulationCamp camp) {
		return camp != null && camp.plan != null && !camp.finished() && this.config.get().camps.structuresEnabled && athome(group, camp)
				&& affordable(group, camp, 0.01D);
	}

	/** How many a band that takes in others may number. A crew counts those who are out as well. */
	private int room(PopulationGroup group) {
		return group.crewId != null ? this.chronicle.maxSize() - outside(group) : group.crew ? this.chronicle.maxSize() : 24;
	}

	/** Everybody of theirs who is elsewhere, whatever for. */
	int outside(PopulationGroup group) {
		int out = 0;
		for (PopulationGroup other : this.state.groups.values()) { if (group.id().equals(other.parent)) { out += other.size(); } }
		return out;
	}

	/** How many are out scavenging. */
	int away(PopulationGroup group) {
		int out = 0;
		for (PopulationGroup party : this.state.groups.values()) {
			if (party.foraging && group.id().equals(party.parent)) { out += party.size(); }
		}
		return out;
	}

	/** A place nobody means to keep, see {@link EncampmentStay}. */
	private static boolean temporary(PopulationCamp camp) { return camp != null && !camp.siege && EncampmentStay.built(camp.plan); }

	/** What they have lying at home, or null if they live from hand to mouth, with or without a fire of their own. */
	private PopulationCamp storesOf(PopulationGroup group) {
		PopulationCamp camp = campOf(group);
		return temporary(camp) ? null : camp;
	}

	/** Whether they would live in this one. Those who can plan do not move into a heap of rags, and nobody else knows what to do with walls. */
	private static boolean suits(PopulationGroup group, PopulationCamp camp) { return temporary(camp) == (group.settlement() == Settlement.ENCAMPMENT); }

	/** Whether they stop where they are now. */
	private boolean stopping(PopulationGroup group) {
		EncampmentStay stay = EncampmentStay.of(group.id(), now(), this.config.get().camps);
		return group.objective == GroupObjective.REST && stay.has(now()) && stay.end() - now() > DAY / 2L && now() >= group.recoveringUntil
				&& group.distanceSquared(group.territoryX, group.territoryZ) <= STOPPING_RANGE * STOPPING_RANGE;
	}

	/** What they have picked up out there goes on the heap, but only as much as anybody needs for a few days. */
	private void turnOut(PopulationGroup group, PopulationCamp camp) {
		if (!this.economy.enabled()) { return; }
		if (!camp.finished() || camp.supplies < group.size()) {
			camp.supplies += group.supplies;
			group.supplies = 0.0D;
		}
		if (group.hunger > 0.0D && camp.food > 0.0D) {
			group.food = group.food() + camp.food;
			camp.food = 0.0D;
		}
	}

	private void keepCamp(PopulationGroup group) {
		CrossedNomadConfig.Camps settings = this.config.get().camps;
		if (group.foraging || group.raidId != null || group.parent != null && group.warning == null) { return; }
		PopulationCamp camp = campOf(group);
		if (group.warning != null) {
			if (camp == null && settings.campsEnabled && group.objective == GroupObjective.CAMP && group.arrivedAt >= 0L) { camp = pitch(group, true, group.x, group.z); }
		} else {
			boolean leaves = !settings.campsEnabled || group.homeVillage != null;
			boolean simple = group.settlement() == Settlement.ENCAMPMENT;
			for (PopulationCamp own : new ArrayList<>(this.state.camps)) {
				if (own.abandoned || !own.owner.equals(group.id())) { continue; }
				boolean temporary = temporary(own);
				double range = temporary ? 1.5D * STOPPING_RANGE : 64.0D;
				// Somebody among them has begun to think. That is no place for them any more, but nobody packs up before somebody's eyes.
				boolean outgrown = temporary && (!settings.encampmentsEnabled || !simple && !group.physical());
				if (own.siege || leaves || outgrown || own.distanceSquared(group.territoryX, group.territoryZ) > range * range) {
					if (temporary) { this.economy.pack(group, own); }
					leave(own);
				}
			}
			camp = campOf(group);
			if (camp == null && !leaves && group.settlement().kind().settles(group.size(), group.highestTier(), settings)) {
				if (simple) {
					if (stopping(group)) { camp = pitch(group, false, group.x, group.z); }
				} else if (group.objective.idle() && group.distanceSquared(group.territoryX, group.territoryZ) <= 64.0D * 64.0D) {
					camp = pitch(group, false, group.territoryX, group.territoryZ);
				}
			}
			if (temporary(camp) && camp.until == 0L) { camp.until = now() + Math.round(settings.encampmentDays * DAY); }
		}
		if (camp != null && now() >= camp.moodUntil) {
			boolean loss = group.leader() != null && best(group.leader(), PopulationMemory.Kind.DANGER) != null;
			camp.mood = CampRoutine.mood(Math.floorMod(this.world.timeOfDay(now()), DAY), group.aggression(), loss, this.random);
			camp.moodUntil = now() + 1600L + this.random.nextInt(7000);
		}
	}

	private PopulationCamp pitch(PopulationGroup group, boolean siege, double x, double z) {
		if (villageAt(x, z, 96) != null) { return null; }
		boolean simple = !siege && group.settlement() == Settlement.ENCAMPMENT;
		for (PopulationCamp camp : this.state.camps) {
			double distance = camp.distanceSquared(x, z);
			// Rags and a fire are in nobody's way who can plan.
			if (temporary(camp) && !simple) { continue; }
			if (camp.scorched) {
				if (distance <= SCORCHED * SCORCHED) { return null; }
				continue;
			}
			if (camp.abandoned && distance <= 64.0D * 64.0D) {
				if (!siege && !suits(group, camp)) { return null; }
				// Whoever finds a deserted camp moves in.
				camp.abandoned = false;
				camp.owner = group.id();
				camp.siege = siege;
				if (camp.plan != null && !siege) { camp.plan = camp.plan.with(group.settlement().kind().home(camp.plan.seed(), group.size(), group.highestTier()).parts()); }
				camp.until = simple ? EncampmentStay.of(group.id(), now(), this.config.get().camps).end() : 0L;
				moveIn(group, camp);
				return camp;
			}
			if (!camp.abandoned && !siege && distance <= NEIGHBOURS * NEIGHBOURS) { return null; }
		}
		if (this.state.camps.size() >= MAX_CAMPS) {
			PopulationCamp oldest = null;
			// Rather forget about some rags than about a place that somebody may move into again.
			for (PopulationCamp camp : this.state.camps) { if (camp.abandoned && (oldest == null || temporary(camp) && !temporary(oldest))) { oldest = camp; } }
			if (oldest == null && simple) { return null; }
			if (oldest != null) {
				this.economy.destroyed(oldest);
				this.state.camps.remove(oldest);
			}
		}
		PopulationCamp camp = new PopulationCamp(group.id(), siege, x, z);
		camp.nextPartyAt = now() + this.random.nextInt(5000);
		draft(camp, group);
		this.state.camps.add(camp);
		this.state.count(Metric.CAMPS_PITCHED);
		return camp;
	}

	/** Decides what the camp is to be. Those who have lived here for a while already have something to show for it. */
	private void draft(PopulationCamp camp, PopulationGroup group) {
		CrossedNomadConfig.Camps settings = this.config.get().camps;
		if (!camp.siege && group.settlement() == Settlement.ENCAMPMENT) {
			throwTogether(camp, group);
			return;
		}
		if (!settings.constructionEnabled) { return; }
		long seed = group.id().getLeastSignificantBits() * 31L + Math.round(camp.x) * 8191L + Math.round(camp.z);
		var dice = new java.util.SplittableRandom(seed);
		camp.plan = camp.siege ? CampPlan.bivouac(dice.nextInt()) : group.settlement().kind().home(dice.nextInt(), group.size(), group.highestTier());
		if (camp.siege) { return; }
		// Nobody works all day every day.
		camp.work = Math.min(camp.plan.total(), group.settled / settings.buildingDays * pace(group) * (0.35D + 0.45D * dice.nextDouble()));
		// Whoever comes across it finds something that is done, however much more there is to come.
		camp.roundToPhase();
		group.settled = 0.0D;
	}

	/**
	 * What it is to be and until when. Those who were here before anybody saw this land have been at it since their stay
	 * began; everybody else starts with nothing. It leaves alone what they have lived here for otherwise.
	 */
	private void throwTogether(PopulationCamp camp, PopulationGroup group) {
		CrossedNomadConfig.Camps settings = this.config.get().camps;
		EncampmentStay stay = EncampmentStay.of(group.id(), now(), settings);
		camp.until = stay.end();
		var dice = new java.util.SplittableRandom(group.id().getLeastSignificantBits() * 31L + Math.round(camp.x) * 8191L + Math.round(camp.z));
		camp.plan = group.settlement().kind().home(dice.nextInt(), group.size(), group.highestTier());
		double days = group.settled > 0.0D ? (now() - stay.start()) / (double) DAY : 0.0D;
		camp.work = settings.constructionEnabled ? Math.min(camp.plan.total(), days / settings.buildingDays * pace(group)) : camp.plan.total();
		camp.roundToPhase();
	}

	/** How fast this many get on, against eight. Beyond a dozen they are in each other's way. */
	private static double pace(PopulationGroup group) { return Math.min(1.5D, group.size() / 8.0D); }

	/** Whether this camp would rather not be found. */
	boolean secretive(PopulationCamp camp) {
		return camp.plan != null && new java.util.SplittableRandom(camp.plan.seed() * 0x9E3779B97F4A7C15L).nextDouble() < this.config.get().camps.hiddenShare * (camp.siege ? 2.0D : 1.0D);
	}

	/**
	 * Time passes at a camp that is not finished. It goes on at the same pace whether anybody looks or not, and only for
	 * as long as there is something to build with; with bodies at the camp the time is left for their hands to use.
	 */
	private void construct(PopulationGroup group, PopulationCamp camp, long elapsed) {
		if (camp.plan == null || group.foraging) { return; }
		CrossedNomadConfig.Camps settings = this.config.get().camps;
		if (!camp.finished()) {
			double done = elapsed / (double) DAY / settings.buildingDays * pace(group);
			// Never less than the next thing takes, or it could never be begun.
			double most = Math.max(MOST_LABOUR, camp.nextShare());
			camp.labour = Math.min(most + done, camp.labour + done);
			if (!this.byHand.test(group, camp)) {
				boolean before = camp.finished();
				camp.labour -= this.economy.build(group, camp, Math.min(camp.labour, camp.plan.total() - camp.work));
				finishedNow(camp, before);
			}
			camp.labour = Math.min(most, camp.labour);
			return;
		}
		if (camp.siege || temporary(camp) || !settings.constructionEnabled || group.size() < 7 || !this.economy.prosperous(group, camp) || this.economy.spare(group, camp) < 1.0D
				|| this.random.nextDouble() >= settings.expansionChancePerDay * elapsed / (double) DAY) { return; }
		CampPlan.Part more = camp.plan.next();
		if (more == null) { return; }
		camp.plan = camp.plan.with(java.util.Set.of(more));
		this.state.count(Metric.CAMPS_EXTENDED);
	}

	/** Somebody means to do this step with their own hands now. Returns false if it has to wait for time or material. */
	boolean begin(PopulationGroup group, PopulationCamp camp, CampPlan.Step step) {
		if (camp.placed.get(step.id())) { return false; }
		if (camp.begun.containsKey(step.id())) { return true; }
		double missing = step.share() - Math.max(0.0D, camp.credit());
		if (missing > 1.0E-9D) {
			if (camp.labour < missing || !affordable(group, camp, missing)) { return false; }
			boolean before = camp.finished();
			camp.labour -= this.economy.build(group, camp, missing);
			finishedNow(camp, before);
		}
		camp.begun.put(step.id(), 0);
		this.state.markDirty();
		return true;
	}

	/** Whether that step could be begun now, without beginning it. */
	boolean ready(PopulationGroup group, PopulationCamp camp, CampPlan.Step step) {
		if (camp.begun.containsKey(step.id())) { return true; }
		double missing = step.share() - Math.max(0.0D, camp.credit());
		return missing <= 1.0E-9D || camp.labour >= missing && affordable(group, camp, missing);
	}

	private boolean affordable(PopulationGroup group, PopulationCamp camp, double work) {
		return this.economy.affords(group, camp, work);
	}

	private void finishedNow(PopulationCamp camp, boolean before) {
		if (!before && camp.finished()) { this.state.count(Metric.CAMPS_FINISHED); }
	}

	/** The camp stands, or has been found standing. This is where they are from now on. */
	void moveIn(PopulationGroup group, PopulationCamp camp) {
		if (camp.siege) {
			group.targetX = camp.x;
			group.targetZ = camp.z;
		} else if (!temporary(camp)) {
			// Where they stop for a few days changes nothing about where they belong.
			group.territoryX = camp.x;
			group.territoryZ = camp.z;
		}
	}

	private void leave(PopulationCamp camp) {
		camp.abandoned = true;
		// Whoever moves in later has to do the repairs.
		camp.neglect = Math.min(4.0D, camp.neglect);
		if (!camp.built) {
			this.economy.destroyed(camp);
			this.state.camps.remove(camp);
		}
	}

	private void visitCamps() {
		for (PopulationCamp camp : new ArrayList<>(this.state.camps)) {
			if (camp.abandoned || this.state.group(camp.owner) != null) { continue; }
			PopulationGroup heir = null;
			for (PopulationGroup party : this.state.groups.values()) {
				if (party.foraging && camp.owner.equals(party.parent)) { heir = party; }
			}
			if (heir == null) { leave(camp); } else { inherit(heir); }
		}
	}

	/** Those they went out for are gone. What is left of the camp is theirs. */
	private void inherit(PopulationGroup group) {
		UUID gone = group.parent;
		group.parent = null;
		group.foraging = false;
		group.crew = group.highestTier() == CrossedArchetype.NAMED_CREW;
		NamedCrew crew = this.chronicle.of(group);
		if (crew != null && this.state.group(crew.group()) == null) { crew.group = group.id(); }
		for (PopulationCamp camp : this.state.camps) {
			if (camp.abandoned || !camp.owner.equals(gone)) { continue; }
			camp.owner = group.id();
			if (!camp.siege) { moveIn(group, camp); }
		}
		for (PopulationGroup party : this.state.groups.values()) {
			if (party.foraging && gone.equals(party.parent)) { party.parent = group.id(); }
		}
		chooseRoutine(group);
	}

	/** Everyday life of those who have a camp. The parties do the walking. */
	private void liveAt(PopulationGroup group, PopulationCamp camp, double roll) {
		if (camp.distanceSquared(group.x, group.z) > AT_CAMP * AT_CAMP) {
			group.assign(GroupObjective.PATROL, camp.x, camp.z, now() + DAY);
			return;
		}
		// Nobody walks away from a camp they are putting up, as long as there is something to put up.
		if (now() >= group.recoveringUntil && away(group) == 0 && !hasWork(group, camp)) {
			boolean thriving = this.economy.prosperous(group, camp);
			if (group.size() < (thriving ? 12 : 8) && roll < 0.12D && recruit(group)) { return; }
			if (roll < (this.chronicle.has(group, NamedCrew.Temper.RESTLESS) ? 0.17D : 0.14D)) {
				this.economy.pack(group, camp);
				migrate(group);
				if (group.objective == GroupObjective.MIGRATE) { group.objective = GroupObjective.RELOCATE; }
				return;
			}
			if (roll < 0.42D) {
				// All of them at once. Nobody minds the fire.
				head(group, GroupObjective.PATROL, camp.x, camp.z, this.random.nextDouble() * Math.PI * 2.0D, 80.0D + this.random.nextInt(220), DAY);
				return;
			}
		}
		group.assign(GroupObjective.REST, group.x, group.z, now() + 3000L + this.random.nextInt(7000));
	}

	/**
	 * A few days in the life of those who only stop somewhere. They roam nearly as much as without a camp, all of them at
	 * once since nobody could tell the others where to wait, but come back to sleep. Then one day they do not.
	 */
	private void stopAt(PopulationGroup group, PopulationCamp camp, double roll) {
		boolean there = camp.distanceSquared(group.x, group.z) <= AT_CAMP * AT_CAMP;
		if (now() >= camp.until) {
			if (there) { this.economy.pack(group, camp); }
			leave(camp);
			// As many go for good as would have in all this time.
			if (roll < 0.25D) { migrate(group); } else { roam(group); }
			return;
		}
		if (now() >= group.recoveringUntil && roll >= (there ? 0.5D : 0.75D) && !(there && hasWork(group, camp))) {
			roam(group);
		} else if (there) {
			group.assign(GroupObjective.REST, group.x, group.z, now() + 3000L + this.random.nextInt(12000));
		} else {
			group.assign(GroupObjective.ROAM, camp.x, camp.z, now() + DAY);
		}
	}

	/** Around the ground they know. */
	private void roam(PopulationGroup group) {
		head(group, GroupObjective.ROAM, group.territoryX, group.territoryZ, this.random.nextDouble() * Math.PI * 2.0D, 60.0D + this.random.nextInt(340), DAY);
	}

	/** Back at the fire, with something in their hands. */
	private void cameBack(PopulationGroup group, PopulationCamp camp) {
		double spare = this.economy.enabled() ? Math.min(0.25D * group.size(), group.food() - 1.5D * this.economy.needPerDay(group)) : 0.0D;
		if (spare > 0.0D && camp.food < 0.5D * group.size()) {
			group.food -= spare;
			camp.food += spare;
		}
		camp.hauls = Math.min(4, camp.hauls + 1);
	}

	/** Now and then a few of them get up and go. When, how many and where to is never quite the same. */
	private void considerParty(PopulationGroup group) {
		PopulationCamp camp = this.config.get().camps.scavengingEnabled && group.size() >= 3 ? storesOf(group) : null;
		if (camp == null || now() < camp.nextPartyAt || group.foraging || !athome(group, camp)
				|| group.physical() && now() - group.lastEncounterAt < 2400L) { return; }
		boolean greedy = this.chronicle.has(group, NamedCrew.Temper.GREEDY);
		camp.nextPartyAt = now() + Math.round(CampRoutine.untilNextParty(this.random) * this.economy.restlessness(group, camp) * (greedy ? 0.7D : 1.0D));
		long hour = Math.floorMod(this.world.timeOfDay(now()), DAY);
		// Before an attack everybody has to be back by dusk.
		if (camp.siege && (hour < 500L || hour > 6000L)) { return; }
		int parties = 0;
		for (PopulationGroup party : this.state.groups.values()) {
			if (party.foraging && group.id().equals(party.parent)) { parties++; }
		}
		int size = CampRoutine.partySize(group.size(), parties, hour, this.random);
		if (size > 0 && (greedy || group.hunger > 0.0D)) { size = Math.min(group.size() - 1, size + 1); }
		// Half of them stay and build.
		if (hasWork(group, camp)) { size = Math.min(size, (group.size() + away(group)) / 2 - away(group)); }
		if (size > 0) { sendParty(group, camp, size); }
	}

	PopulationGroup sendParty(PopulationGroup group, PopulationCamp camp, int size) {
		double distance = now() < group.recoveringUntil ? 32.0D + this.random.nextInt(40) : 50.0D + this.random.nextInt(110)
				+ (!camp.siege && this.random.nextDouble() < 0.4D ? this.random.nextInt(200) : 0);
		// The nearest ground is picked clean first. Hungry people go farther.
		if (!camp.siege && now() >= group.recoveringUntil && group.hunger > 0.5D) { distance += 120.0D; }
		double[] place = placeAround(group, camp.x, camp.z, distance);
		for (int again = 0; again < 4 && place != null && this.economy.knownBarren(camp, place[0], place[1]); again++) {
			place = placeAround(group, camp.x, camp.z, distance + again * 40.0D);
		}
		if (place == null) { return null; }
		List<PopulationMember> able = new ArrayList<>();
		PopulationMember leader = group.leader();
		for (PopulationMember member : group.members()) {
			if (member != leader && (group.watch == null || !member.id().equals(group.watch.holder()))) { able.add(member); }
		}
		while (able.size() > size) { able.remove(this.random.nextInt(able.size())); }
		if (able.isEmpty()) { return null; }
		PopulationGroup party = detach(group, able);
		party.parent = group.id();
		party.foraging = true;
		party.territoryX = camp.x;
		party.territoryZ = camp.z;
		party.recoveringUntil = group.recoveringUntil;
		this.economy.outfit(party, group, camp);
		party.assign(GroupObjective.SCAVENGE, place[0], place[1], now() + DAY / 2L);
		this.state.count(Metric.PARTIES_SENT);
		return party;
	}

	private double[] placeAround(PopulationGroup group, double fromX, double fromZ, double distance) {
		double angle = this.random.nextDouble() * Math.PI * 2.0D;
		for (int attempt = 0; attempt < 8; attempt++, angle += 0.8D) {
			double x = fromX + Math.cos(angle) * distance;
			double z = fromZ + Math.sin(angle) * distance;
			// They do not go and rummage in front of the very base they mean to surprise.
			boolean spoils = group.warning != null && near(x, z, group.warning.target().x(), group.warning.target().z(), 160.0D);
			if (!spoils && this.state.regions.containsKey(PopulationState.regionAt(x, z)) && this.world.suitability((int) x, (int) z) > 0.0D
					&& peacefulVillageNear(x, z, 48) == null) { return new double[] {x, z}; }
		}
		return null;
	}

	/** Out for the camp. Returns true if that settles what they do now. */
	private boolean forage(PopulationGroup party, boolean arrived) {
		PopulationGroup home = this.state.group(party.parent);
		if (home == null) {
			inherit(party);
			return true;
		}
		if (party.objective == GroupObjective.SCAVENGE) {
			// Whoever has found somebody's home has better things to carry back than bones.
			if (MemoryRules.canCommunicate(party.leader().tier()) && best(party.leader(), PopulationMemory.Kind.BASE) != null) {
				returnTo(party, home);
				return true;
			}
			if (party.arrivedAt >= 0L && now() >= party.objectiveUntil) {
				boolean found = this.economy.collect(party, home, campOf(home));
				double onward = found && this.economy.loaded(party) ? 0.1D : 0.75D;
				if (!this.economy.enabled()) { onward = 0.3D; }
				double[] next = this.random.nextDouble() < onward && (!this.economy.enabled() || party.stops++ < 3) && home.warning == null
						? placeAround(home, party.x, party.z, 30.0D + this.random.nextInt(50)) : null;
				if (next == null) { returnTo(party, home); } else { party.assign(GroupObjective.SCAVENGE, next[0], next[1], now() + DAY / 2L); }
				return true;
			}
			return false;
		}
		if (party.objective != GroupObjective.HAUL && party.objective != GroupObjective.REPORT) { return false; }
		PopulationCamp camp = campOf(home);
		double x = camp == null ? home.territoryX : camp.x;
		double z = camp == null ? home.territoryZ : camp.z;
		if (!near(x, z, party.targetX, party.targetZ, 1.0D)) {
			// They have moved while these were out.
			GroupObjective errand = party.objective;
			returnTo(party, home);
			party.objective = errand;
			return true;
		}
		if (arrived && home.distanceSquared(party.x, party.z) <= AT_CAMP * AT_CAMP && home.raidId == null
				&& (camp == null || this.cameIn.test(party, camp))) {
			boolean worthIt = camp == null || this.economy.unload(party, camp);
			if (!worthIt) { this.state.count(Metric.PARTIES_EMPTY); }
			if (camp != null && worthIt) { camp.hauls = Math.min(12, camp.hauls + 1); }
			for (PopulationMember member : party.members()) { member.live(0.25D); }
			this.state.count(Metric.PARTIES_RETURNED);
			this.listener.partyReturned(party, home);
			absorb(home, party);
			return true;
		}
		// Nobody home. They wait by the fire, unless it is the way there that never ends.
		if (arrived) { party.objectiveUntil = now() + DAY; }
		return arrived || now() < party.objectiveUntil;
	}

	// ---------------------------------------------------------------- raids

	PopulationRaid startRaid(PopulationGroup group, PopulationMemory target) {
		CrossedNomadConfig.Raids raids = this.config.get().raids;
		if (group.raidId != null || this.state.raids.size() >= raids.maxActiveRaids || group.size() < raids.minRaidMembers) { return null; }
		for (PopulationRaid other : this.state.raids.values()) {
			if (target.distanceSquared(other.x(), other.z()) < 256.0D * 256.0D) { return null; }
		}
		int most = raids.maxRaidSize + (int) Math.round(heat(target.subject()) * this.config.get().heat.extraRaiders);
		if (group.size() > most) {
			List<PopulationMember> staying = new ArrayList<>();
			PopulationMember leader = group.leader();
			for (int i = group.size() - 1; i >= 0 && group.size() - staying.size() > most; i--) {
				if (group.members().get(i) != leader) { staying.add(group.members().get(i)); }
			}
			PopulationGroup garrison = detach(group, staying);
			garrison.homeVillage = group.homeVillage;
			chooseRoutine(garrison);
		}
		PopulationRaid raid = new PopulationRaid(PopulationSeeder.uuid(this.random), group.id(), target.discovery(),
				target.witness(), target.subject(), target.x(), target.y(), target.z(), now(), group.size());
		this.state.raids.put(raid.id(), raid);
		group.assign(GroupObjective.RAID, raid.x(), raid.z(), now() + 4L * DAY);
		group.subjectDiscovery = target.discovery();
		group.raidId = raid.id();
		group.watch = null;
		group.scoutAttempts = 0;
		group.recruitAttempts = 0;
		this.state.count(Metric.RAIDS_LAUNCHED);
		this.chronicle.raided(group);
		this.listener.raidStarted(raid, group);
		return raid;
	}

	/** Debug entry: sends the nearest capable group, if any exists, after a place it is told about. */
	public PopulationRaid orderRaid(PopulationGroup group, UUID subject, int x, int y, int z) {
		PopulationMember leader = group.leader();
		if (leader == null || !MemoryRules.canCommunicate(leader.tier())) { return null; }
		return startRaid(group, new PopulationMemory(PopulationSeeder.uuid(this.random), PopulationMemory.Kind.BASE, leader.id(),
				subject, x, y, z, now(), 0, 1.0F, 0));
	}

	private void actRaid(PopulationGroup group, boolean arrived) {
		PopulationRaid raid = this.state.raid(group.raidId);
		if (raid == null) {
			group.raidId = null;
			chooseRoutine(group);
			return;
		}
		if (raid.broken()) {
			finishRaid(raid.id(), PopulationRaid.Outcome.REPELLED);
		} else if (now() >= group.objectiveUntil) {
			finishRaid(raid.id(), PopulationRaid.Outcome.ABORTED);
		} else if (arrived) {
			if (group.arrivedAt < 0L) {
				group.arrivedAt = now();
			} else if (!(group.physical() && raid.engaged()) && now() - group.arrivedAt > (group.physical() ? 6000L : 1500L)) {
				finishRaid(raid.id(), PopulationRaid.Outcome.NOBODY_FOUND);
			}
		}
	}

	/** Ends a raid and turns its result into what the attackers now know, how long they rest and where they go. */
	public void finishRaid(UUID raidId, PopulationRaid.Outcome outcome) {
		PopulationRaid raid = this.state.raids.remove(raidId);
		if (raid == null) { return; }
		this.state.count(switch (outcome) {
			case SUCCEEDED -> Metric.RAIDS_SUCCEEDED;
			case REPELLED -> Metric.RAIDS_REPELLED;
			case NOBODY_FOUND -> Metric.RAIDS_NOBODY_FOUND;
			case ABORTED -> Metric.RAIDS_ABORTED;
		});
		settleScore(raid, outcome);
		PopulationGroup group = this.state.group(raid.group());
		if (group != null) {
			// An empty house is searched and left with a sign that they came. They do not go looking for its owner.
			if (outcome == PopulationRaid.Outcome.NOBODY_FOUND && this.config.get().warnings.warningsEnabled) {
				leaveMarks(group, raid.x(), raid.y(), raid.z(), raid.subject(), MarkingPlan.RAIDED);
			}
			CrossedNomadConfig.Raids raids = this.config.get().raids;
			double lossShare = raid.deaths / (double) Math.max(1, raid.initialMembers());
			double days = raids.minRecoveryDays + this.random.nextDouble() * (raids.maxRecoveryDays - raids.minRecoveryDays);
			group.raidId = null;
			if (outcome == PopulationRaid.Outcome.REPELLED) { this.chronicle.beaten(group, lossShare); }
			if (raid.engaged()) { for (PopulationMember member : group.members()) { member.live(2.0D); } }
			group.recoveringUntil = now() + Math.round(days * (0.7D + lossShare) * (1.0D - this.config.get().heat.recoveryCut * heat(raid.subject())) * DAY);
			for (PopulationMember member : group.members()) {
				Iterator<PopulationMemory> iterator = member.memories().iterator();
				while (iterator.hasNext()) {
					PopulationMemory memory = iterator.next();
					boolean aboutThis = memory.discovery().equals(raid.discovery())
							|| memory.kind() == PopulationMemory.Kind.BASE && memory.distanceSquared(raid.x(), raid.z()) < 64.0D * 64.0D;
					if (!aboutThis) { continue; }
					switch (outcome) {
						// Nothing left worth taking, or nobody there at all.
						case SUCCEEDED, NOBODY_FOUND -> iterator.remove();
						case REPELLED, ABORTED -> {
							memory.recordFailedAttack();
							// They stood in front of it. Nobody has to wonder whether the place is real.
							if (raid.engaged() && this.config.get().heat.heatEnabled) { memory.refresh(memory.x(), memory.y(), memory.z(), now()); }
						}
					}
				}
			}
			PopulationMember leader = group.leader();
			if (leader != null && raid.deaths > 0) {
				rememberDanger(leader, raid.x(), raid.y(), raid.z(), now(), raid.deaths);
			}
			if (outcome != PopulationRaid.Outcome.SUCCEEDED && outcome != PopulationRaid.Outcome.NOBODY_FOUND
					&& takenOver(raid.x(), raid.z()) && handOver(group)) {
				this.listener.raidFinished(raid, outcome);
				return;
			}
			double angle = Math.atan2(group.territoryZ - raid.z(), group.territoryX - raid.x());
			double away = Math.hypot(group.territoryX - raid.x(), group.territoryZ - raid.z());
			if (away > 256.0D) {
				group.assign(GroupObjective.RETREAT, group.territoryX, group.territoryZ, now() + 2L * DAY);
			} else {
				head(group, GroupObjective.RETREAT, raid.x(), raid.z(), angle, 400.0D, 2L * DAY);
			}
		}
		this.listener.raidFinished(raid, outcome);
	}

	// ---------------------------------------------------------------- heat

	/** How much the Crossed hold against this survivor, 0 to 1, for those they lost to them lately. */
	public double heat(UUID survivor) {
		CrossedNomadConfig.Heat settings = this.config.get().heat;
		return settings.heatEnabled ? 1.0D - Math.exp(-lostTo(survivor) / settings.lossScale) : 0.0D;
	}

	/** Recent dead, the older ones counting less. */
	public double lostTo(UUID survivor) {
		PopulationState.Losses losses = survivor == null ? null : this.state.lostTo.get(survivor);
		return losses == null ? 0.0D : losses.count * Math.pow(0.5D, (now() - losses.at) / (double) DAY / this.config.get().heat.memoryDays);
	}

	private void setLostTo(UUID survivor, double count) {
		PopulationState.Losses losses = this.state.lostTo.computeIfAbsent(survivor, ignored -> new PopulationState.Losses());
		losses.count = count;
		losses.at = now();
	}

	/** Raids this place has lived through. */
	public int raidsWithstood(double x, double z) {
		PopulationState.Withstood base = withstood(x, z);
		return base == null ? 0 : base.raids();
	}

	private PopulationState.Withstood withstood(double x, double z) {
		for (PopulationState.Withstood base : this.state.withstood) {
			double dx = base.x() - x;
			double dz = base.z() - z;
			if (dx * dx + dz * dz < 128.0D * 128.0D && now() - base.at() < 60L * DAY) { return base; }
		}
		return null;
	}

	private boolean takenOver(double x, double z) {
		CrossedNomadConfig.Heat settings = this.config.get().heat;
		return settings.heatEnabled && raidsWithstood(x, z) >= settings.takeoverRaids;
	}

	private void settleScore(PopulationRaid raid, PopulationRaid.Outcome outcome) {
		this.state.withstood.removeIf(base -> now() - base.at() >= 60L * DAY);
		PopulationState.Withstood before = withstood(raid.x(), raid.z());
		if (outcome == PopulationRaid.Outcome.SUCCEEDED) {
			// They had their revenge.
			this.state.withstood.remove(before);
			if (raid.subject() != null) { setLostTo(raid.subject(), lostTo(raid.subject()) * 0.5D); }
		} else if (raid.engaged() && outcome != PopulationRaid.Outcome.NOBODY_FOUND) {
			this.state.withstood.remove(before);
			this.state.withstood.add(new PopulationState.Withstood(before == null ? raid.x() : before.x(), before == null ? raid.z() : before.z(),
					before == null ? 1 : before.raids() + 1, now()));
		}
	}

	/** Beaten here once too often: they walk to a Named crew, or to stronger Hunters, and tell them. */
	private boolean handOver(PopulationGroup group) {
		if (!group.intelligent()) { return false; }
		PopulationGroup best = null;
		double reach = this.config.get().raids.maxRaidDistance;
		for (PopulationGroup other : this.state.groups.values()) {
			boolean named = other.highestTier() == CrossedArchetype.NAMED_CREW;
			if (other == group || !other.intelligent() || other.raidId != null || other.warning != null || now() < other.recoveringUntil
					|| other.size() < this.config.get().raids.minRaidMembers || !named && other.strength() <= group.strength()
					|| Math.hypot(other.territoryX - group.x, other.territoryZ - group.z) > reach) { continue; }
			boolean bestNamed = best != null && best.highestTier() == CrossedArchetype.NAMED_CREW;
			if (best == null || named && !bestNamed || named == bestNamed && other.strength() > best.strength()) { best = other; }
		}
		if (best == null) { return false; }
		group.assign(GroupObjective.REPORT, best.territoryX, best.territoryZ, now() + 3L * DAY);
		this.state.count(Metric.TAKEOVERS);
		return true;
	}

	// ---------------------------------------------------------------- live events

	/** A Crossed died for good. Its record, and everything only it knew, is gone. */
	public void memberDied(UUID memberId, int x, int y, int z) { memberDied(memberId, x, y, z, null); }

	/** @param killer the survivor who did it, or null. Whoever dies on a raid is held against the one it was for. */
	public void memberDied(UUID memberId, int x, int y, int z, UUID killer) {
		PopulationGroup group = this.state.groupOf(memberId);
		if (group == null) { return; }
		PopulationMember dead = group.member(memberId);
		boolean wasLeader = memberId.equals(group.leader);
		perish(group, dead, killer);
		this.state.count(Metric.DEATHS);
		recordLoss(x, y, z, 1, killer);
		PopulationRaid raid = this.state.raid(group.raidId);
		if (raid != null) {
			raid.deaths++;
			if (killer == null) { killer = raid.subject(); }
		}
		if (killer != null) { setLostTo(killer, lostTo(killer) + 1.0D); }
		if (raid != null) {
			if (group.members().isEmpty() || raid.broken()) { finishRaid(raid.id(), PopulationRaid.Outcome.REPELLED); }
		}
		if (wasLeader && !group.members().isEmpty() && group.objective != GroupObjective.RETREAT) {
			group.nextIntelAt = Math.max(group.nextIntelAt, now() + 3000L);
		}
		if (group.crew && group.highestTier() != CrossedArchetype.NAMED_CREW) { group.crew = false; }
		this.state.markDirty();
	}

	private void recordLoss(int x, int y, int z, int count, UUID killer) {
		Region region = this.state.regions.get(PopulationState.regionAt(x, z));
		if (region != null) { region.recentLosses += count; }
		for (int i = 0; i < this.state.remains.size(); i++) {
			PopulationState.Remains site = this.state.remains.get(i);
			double dx = site.x() - x;
			double dz = site.z() - z;
			if (dx * dx + dz * dz < 24.0D * 24.0D) {
				this.state.remains.set(i, new PopulationState.Remains(site.x(), site.y(), site.z(), now(), site.count() + count, killer == null ? site.killer() : killer,
						killer == null ? site.killedAt() : now()));
				return;
			}
		}
		if (this.state.remains.size() >= MAX_REMAINS) { this.state.remains.remove(0); }
		this.state.remains.add(new PopulationState.Remains(x, y, z, now(), count, killer, now()));
	}

	/** Takes somebody out of the population without a death, for example into another dimension. */
	public void memberLeft(UUID memberId) {
		PopulationGroup group = this.state.groupOf(memberId);
		if (group == null) { return; }
		this.state.loseMember(group, group.member(memberId));
		this.chronicle.left(group, memberId);
		if (group.members().isEmpty() && group.raidId != null) { finishRaid(group.raidId, PopulationRaid.Outcome.ABORTED); }
		this.state.markDirty();
	}

	/** This member personally watched a comrade die here. */
	public void witnessedDeath(UUID memberId, int x, int y, int z) {
		PopulationMember member = memberOf(memberId);
		if (member != null) { rememberDanger(member, x, y, z, now(), 1.0F); }
	}

	/** This member can see that survivor right now. */
	public void sawSurvivor(UUID memberId, UUID survivor, int x, int y, int z) {
		PopulationMember member = memberOf(memberId);
		// Nor does a watcher who meets the survivor send everybody out searching next to the base.
		if (member == null || visiting(this.state.groupOf(memberId))) { return; }
		PopulationMemory seen = new PopulationMemory(PopulationSeeder.uuid(this.random), PopulationMemory.Kind.SURVIVOR, memberId,
				survivor, x, y, z, now(), 0, 1.0F, 0);
		PopulationMemory known = member.findSimilar(seen);
		if (known != null) { known.refresh(x, y, z, now()); } else { member.learn(seen, now()); }
	}

	/** This member watched a survivor use a place they evidently live in. Returns true if that was news to it. */
	public boolean sawBase(UUID memberId, UUID survivor, int x, int y, int z) {
		PopulationMember member = memberOf(memberId);
		if (member == null || !MemoryRules.canRemember(member.tier(), PopulationMemory.Kind.BASE)) { return false; }
		// Whoever was sent to watch brings back what they were sent for. Their visits must not add up to a raid.
		if (visiting(this.state.groupOf(memberId))) { return false; }
		PopulationMemory seen = new PopulationMemory(PopulationSeeder.uuid(this.random), PopulationMemory.Kind.BASE, memberId,
				survivor, x, y, z, now(), 0, 1.0F, 0);
		PopulationMemory known = member.findSimilar(seen);
		if (known != null) {
			// Seen again on another occasion, not just for another second.
			if (now() - known.observedAt() > 2400L) { known.addWeight(1.0F); }
			known.refresh(known.x(), known.y(), known.z(), now());
			return false;
		}
		if (member.learn(seen, now()) != seen) { return false; }
		this.state.count(Metric.BASES_DISCOVERED);
		PopulationGroup group = this.state.groupOf(memberId);
		group.nextIntelAt = Math.min(group.nextIntelAt, now() + 2000L);
		return true;
	}

	/** Watching a base, or on the way back from it. */
	private static boolean visiting(PopulationGroup group) { return group.objective == GroupObjective.STALK || group.foundOccupied != null; }

	/** A group has started fighting a player. Counted once per fight, by why the group was there. */
	public void encounterStarted(UUID memberId) {
		PopulationGroup group = this.state.groupOf(memberId);
		if (group == null) { return; }
		boolean fresh = now() - group.lastEncounterAt > 1200L;
		group.lastEncounterAt = now();
		if (fresh) { for (PopulationMember member : group.members()) { member.live(0.5D); } }
		PopulationRaid raid = this.state.raid(group.raidId);
		if (raid != null && !raid.engaged) {
			raid.engaged = true;
			this.state.count(Metric.RAIDS_ENGAGED);
			this.state.count(Metric.ENCOUNTER_RAID);
		} else if (fresh && raid == null) {
			this.state.count(group.objective == GroupObjective.SCOUT || group.objective == GroupObjective.REPORT || group.objective == GroupObjective.STALK ? Metric.ENCOUNTER_SCOUT
					: group.size() >= 5 ? Metric.ENCOUNTER_PACK_ATTACK : Metric.ENCOUNTER_INCIDENTAL);
		}
	}

	/** A witness alone with a discovery worth more than the fight: break off and take it to somebody. */
	public boolean breakOffToReport(UUID memberId) {
		PopulationGroup group = this.state.groupOf(memberId);
		PopulationMember member = group == null ? null : group.member(memberId);
		if (member == null || !MemoryRules.canCommunicate(member.tier()) || group.raidId != null
				|| best(member, PopulationMemory.Kind.BASE) == null || group.objective == GroupObjective.REPORT || visiting(group)) {
			return false;
		}
		if (group.size() >= this.config.get().raids.minRaidMembers) {
			if (member == group.leader()) { return false; }
			PopulationGroup runner = detach(group, List.of(member));
			runner.parent = group.id();
			returnTo(runner, group);
			return true;
		}
		if (group.size() > 1) {
			PopulationGroup runner = detach(group, List.of(member));
			runner.foraging = group.foraging;
			runner.parent = group.foraging ? group.parent : null;
			if (report(runner)) { return true; }
			fleeFrom(runner);
			return true;
		}
		if (!report(group)) { fleeFrom(group); }
		return true;
	}

	/** Whether this group, out on its own business, keeps quiet when it comes upon somebody's home. */
	public boolean canSpy(PopulationGroup group) {
		PopulationMember leader = group.leader();
		return leader != null && MemoryRules.canCommunicate(leader.tier()) && group.raidId == null && group.warning == null
				&& !group.objective.evasive() && group.objective != GroupObjective.CAMP && group.objective != GroupObjective.INVADE_VILLAGE
				&& group.foundOccupied == null;
	}

	/**
	 * Somebody sees a survivor at home and nobody has been noticed yet. They stay out of it and only look. Returns false if
	 * this lot is too hot-headed for that; the same group always decides the same way about the same survivor.
	 */
	public boolean spyOn(UUID memberId, UUID survivor, int x, int y, int z) {
		PopulationGroup group = this.state.groupOf(memberId);
		PopulationMember member = group == null ? null : group.member(memberId);
		if (member == null || !MemoryRules.canCommunicate(member.tier()) || !canSpy(group)) { return false; }
		CrossedNomadConfig.Watching settings = this.config.get().watching;
		double chance = group.leader().tier() == CrossedArchetype.NAMED_CREW ? settings.namedSilentChance : settings.hunterSilentChance;
		if (new java.util.SplittableRandom(group.id().hashCode() * 31L + survivor.hashCode()).nextDouble() >= chance) { return false; }
		PopulationMemory glimpse = new PopulationMemory(PopulationSeeder.uuid(this.random), PopulationMemory.Kind.BASE, memberId,
				survivor, x, y, z, now(), 0, PopulationMemory.GLIMPSE, 0);
		// Looking again from the same bushes tells them nothing new.
		if (member.findSimilar(glimpse) == null) {
			member.learn(glimpse, now());
			this.state.count(Metric.BASES_DISCOVERED);
			this.state.count(Metric.SILENT_DISCOVERIES);
		}
		if (member != group.leader()) { tell(member, group.leader()); }
		group.assign(GroupObjective.SPY, x, z, now() + SPYING);
		return true;
	}

	/** They have seen enough, or have been seen. */
	public void slipAway(PopulationGroup group) {
		if (group.size() < this.config.get().raids.minRaidMembers && report(group)) { return; }
		if (best(group.leader(), PopulationMemory.Kind.BASE) == null) { chooseRoutine(group); } else { fleeFrom(group); }
	}

	private void fleeFrom(PopulationGroup group) {
		PopulationMemory base = best(group.leader(), PopulationMemory.Kind.BASE);
		double angle = Math.atan2(group.z - base.z(), group.x - base.x()) + (this.random.nextDouble() - 0.5D) * 0.6D;
		head(group, GroupObjective.RETREAT, group.x, group.z, angle, 260.0D + this.random.nextInt(200), DAY);
		// Hemmed in by the sea or by villages, some distance is still better than none.
		if (group.objective != GroupObjective.RETREAT) { head(group, GroupObjective.RETREAT, group.x, group.z, angle, 120.0D, DAY); }
		// Nowhere good to go at all. Still nobody lies down where they have just been shot at.
		if (group.objective != GroupObjective.RETREAT) {
			group.assign(GroupObjective.RETREAT, group.x + Math.cos(angle) * 64.0D, group.z + Math.sin(angle) * 64.0D, now() + 2400L);
		}
	}

	private PopulationMember memberOf(UUID memberId) {
		PopulationGroup group = this.state.groupOf(memberId);
		return group == null ? null : group.member(memberId);
	}

	/** Brings an individual that exists outside the population into it, joining {@code preferred} when that has room. */
	public PopulationMember adopt(UUID memberId, CrossedArchetype tier, UUID preferred, double x, double y, double z) {
		PopulationMember existing = memberOf(memberId);
		if (existing != null) { return existing; }
		PopulationGroup group = this.state.group(preferred);
		if (group == null && this.state.crew(preferred) != null) { group = this.state.group(this.state.crew(preferred).group()); }
		if (group == null && preferred == null) {
			for (PopulationGroup other : this.state.groups.values()) {
				if (other.size() < 9 && !other.crew && other.raidId == null && other.parent == null
						&& other.distanceSquared(x, z) < 40.0D * 40.0D) {
					group = other;
					break;
				}
			}
		}
		if (group == null || group.size() >= MAX_GROUP) {
			group = new PopulationGroup(preferred != null && group == null ? preferred : PopulationSeeder.uuid(this.random), x, z, now());
			group.crew = tier == CrossedArchetype.NAMED_CREW && preferred != null;
			this.state.groups.put(group.id(), group);
			chooseRoutine(group);
		}
		PopulationMember member = new PopulationMember(memberId, tier);
		member.setPosition(x, y, z);
		this.state.addMember(group, member);
		this.state.markDirty();
		return member;
	}

	// ---------------------------------------------------------------- villages

	private PopulationVillage peacefulVillageNear(double x, double z, int margin) {
		for (PopulationVillage village : this.state.villages.values()) {
			if ((village.state == State.PEACEFUL || village.state == State.RESETTLED) && village.contains(x, z, margin)) { return village; }
		}
		return null;
	}

	public PopulationVillage villageAt(double x, double z, int margin) {
		for (PopulationVillage village : this.state.villages.values()) {
			if (village.contains(x, z, margin)) { return village; }
		}
		return null;
	}

	/**
	 * Records a village the first time its centre exists. A new abandoned one gets its occupants here, once; one that
	 * predates the system is only noted.
	 */
	public PopulationVillage registerVillage(UUID id, int x, int y, int z, int radius, int houses, boolean abandoned, boolean predates) {
		PopulationVillage known = this.state.villages.get(id);
		if (known != null) { return known; }
		CrossedNomadConfig.Villages settings = this.config.get().villages;
		PopulationVillage village = new PopulationVillage(id, x, y, z, radius, houses, predates,
				abandoned ? predates ? State.CLEARED : State.OVERRUN : State.PEACEFUL, now());
		this.state.villages.put(id, village);
		if (!abandoned) {
			village.villagers = Math.max(1, houses);
			village.golems = houses >= 6 ? 1 : 0;
			// Groups placed before anyone knew a village stood here make room for it.
			for (PopulationGroup group : this.state.groups.values()) {
				if (!group.physical() && village.contains(group.x, group.z, 64)) {
					double angle = Math.atan2(group.z - z, group.x - x);
					group.x = x + Math.cos(angle) * (radius + 128.0D);
					group.z = z + Math.sin(angle) * (radius + 128.0D);
					chooseRoutine(group);
				}
			}
		} else if (!predates) {
			int residents = (int) Math.round(houses * settings.occupantsPerHouse) + this.random.nextInt(4);
			residents = Math.max(settings.minOccupants, Math.min(settings.maxOccupants, residents));
			village.headquarters = residents >= 8 && this.random.nextDouble() < settings.headquartersChance;
			if (village.headquarters) {
				int crewSize = Math.min(9, Math.max(5, residents / 3));
				occupy(village, PopulationSeeder.SizeClass.CREW, crewSize);
				residents -= crewSize;
			}
			if (residents > 0) {
				occupy(village, residents <= 4 ? PopulationSeeder.SizeClass.SMALL : residents <= 9 ? PopulationSeeder.SizeClass.PACK
						: residents <= 20 ? PopulationSeeder.SizeClass.LARGE : PopulationSeeder.SizeClass.HORDE, residents);
			}
			village.lastCrossedSeen = now();
		}
		this.state.markDirty();
		return village;
	}

	private void occupy(PopulationVillage village, PopulationSeeder.SizeClass size, int count) {
		PopulationGroup group = PopulationSeeder.create(size, count, village.x(), village.z(), now(), settings(), this.progression.maturity(), !this.chronicle.rare(), this.random);
		group.homeVillage = village.id();
		group.assign(GroupObjective.OCCUPY, village.x(), village.z(), now() + DAY);
		group.arrivedAt = now();
		this.state.add(group);
	}

	private int crossedAt(PopulationVillage village) {
		int count = 0;
		for (PopulationGroup group : this.state.groups.values()) {
			if (village.id().equals(group.homeVillage) || village.contains(group.x, group.z, 16)) { count += group.size(); }
		}
		return count;
	}

	/** What somebody standing there can count. Only this, never a timer, changes a loaded village. */
	public void census(PopulationVillage village, int villagers, int golems, int crossed) {
		village.villagers = villagers;
		village.golems = golems;
		if (crossed > 0) { village.lastCrossedSeen = now(); }
		State next = village.state;
		if (villagers > 0) {
			if (crossed > 0) {
				next = village.state == State.OVERRUN && crossed > villagers * 4 ? State.OVERRUN : State.UNDER_INVASION;
			} else if (now() - village.lastCrossedSeen > 600L) {
				if (village.state == State.UNDER_INVASION) {
					this.state.count(Metric.VILLAGES_DEFENDED);
					next = State.PEACEFUL;
				} else if (village.state == State.OVERRUN || village.state == State.CLEARED) {
					next = State.RESETTLED;
				}
			}
		} else if (crossed > 0) {
			if (village.state.inhabited()) {
				this.state.count(Metric.VILLAGES_FALLEN);
				for (PopulationGroup group : this.state.groups.values()) {
					if (group.homeVillage == null && group.raidId == null && village.contains(group.x, group.z, 16)) {
						group.homeVillage = village.id();
						group.assign(GroupObjective.OCCUPY, village.x(), village.z(), now() + DAY);
					}
				}
			}
			next = State.OVERRUN;
		} else if (now() - village.lastCrossedSeen > 600L && crossedAt(village) == 0) {
			next = State.CLEARED;
		}
		change(village, next);
	}

	private void change(PopulationVillage village, State next) {
		State previous = village.state;
		if (village.become(next, now())) {
			this.state.markDirty();
			this.listener.villageChanged(village, previous);
		}
	}

	private void updateVillage(PopulationVillage village) {
		if (this.world.ticking(village.x(), village.z())) { return; }
		int crossed = crossedAt(village);
		if (crossed > 0) { village.lastCrossedSeen = now(); }
		boolean quiet = now() - village.lastCrossedSeen > 2400L;
		if (village.state == State.OVERRUN && quiet) {
			change(village, State.CLEARED);
		} else if (village.state == State.UNDER_INVASION && quiet) {
			this.state.count(Metric.VILLAGES_DEFENDED);
			change(village, State.PEACEFUL);
		} else if (village.state == State.CLEARED && now() - village.stateSince > 5L * DAY
				&& this.random.nextDouble() < this.config.get().villages.resettleChancePerDay * VILLAGE_INTERVAL / DAY
				&& lossesAt(village.x(), village.z()) < 12.0D && !crossedWithin(village, 256.0D)) {
			village.settlersPending = 2 + this.random.nextInt(3);
			village.villagers = village.settlersPending;
			this.state.count(Metric.VILLAGES_RESETTLED);
			change(village, State.RESETTLED);
		} else if ((village.state == State.PEACEFUL || village.state == State.RESETTLED) && village.villagers > 0
				&& village.villagers < village.houses() && this.random.nextDouble() < 0.4D * VILLAGE_INTERVAL / DAY) {
			// Bookkeeping estimate only; the villagers a player meets are always the real ones.
			village.villagers++;
		}
		if (village.state == State.PEACEFUL || village.state == State.RESETTLED) {
			// Those who live there farm.
			village.larder = Math.min(village.houses() * PopulationVillage.LARDER_PER_HOUSE, village.larder + village.villagers * 0.5D * VILLAGE_INTERVAL / DAY);
		}
	}

	private boolean crossedWithin(PopulationVillage village, double distance) {
		for (PopulationGroup group : this.state.groups.values()) {
			if (village.distanceSquared(group.x, group.z) < distance * distance) { return true; }
		}
		return false;
	}

	/** An attack on a village nobody is watching, resolved by strength instead of by a countdown. */
	private void invadeOffscreen(PopulationGroup group, long elapsed) {
		PopulationVillage village = this.state.village(group.subjectDiscovery);
		if (village == null || group.physical() || this.world.ticking(village.x(), village.z())) {
			if (now() >= group.objectiveUntil) { chooseRoutine(group); }
			return;
		}
		if (!this.config.get().villages.offscreenInvasions || village.predatesUpdate() || !village.state.inhabited()) {
			group.leader().memories().removeIf(memory -> memory.discovery().equals(village.id()));
			chooseRoutine(group);
			return;
		}
		change(village, State.UNDER_INVASION);
		village.lastCrossedSeen = now();
		if (group.arrivedAt < 0L) {
			group.arrivedAt = now();
			group.objectiveUntil = now() + DAY;
			group.invadersAtStart = group.size();
		}
		int startedWith = Math.max(1, group.invadersAtStart);
		int rounds = (int) Math.min(40L, Math.max(1L, elapsed / 200L));
		int turned = 0;
		for (int i = 0; i < rounds && village.villagers > 0 && !group.members().isEmpty(); i++) {
			if (village.golems > 0) {
				if (this.random.nextDouble() < 0.16D * village.golems) {
					PopulationMember victim = group.members().get(this.random.nextInt(group.size()));
					perish(group, victim, null);
					this.state.count(Metric.DEATHS);
					recordLoss(village.x(), village.y(), village.z(), 1, null);
				}
				if (this.random.nextDouble() < group.strength() * 0.012D) { village.golems--; }
			}
			if (this.random.nextDouble() < group.strength() * 0.02D / (1.0D + village.golems)) {
				village.villagers--;
				if (this.random.nextDouble() < 0.35D) { turned++; }
			}
		}
		if (group.members().isEmpty()) {
			this.state.count(Metric.VILLAGES_DEFENDED);
			change(village, State.PEACEFUL);
			return;
		}
		int room = group.crewId == null ? 30 : Math.min(30, this.chronicle.maxSize() - outside(group));
		for (int i = 0; i < turned && group.size() < room; i++) {
			this.state.addMember(group, new PopulationMember(PopulationSeeder.uuid(this.random), CrossedArchetype.SCATTERED));
		}
		if (village.villagers <= 0) {
			village.villagers = 0;
			village.golems = 0;
			village.settlersPending = 0;
			for (int cx = village.x() - village.radius() >> 4; cx <= village.x() + village.radius() >> 4; cx++) {
				for (int cz = village.z() - village.radius() >> 4; cz <= village.z() + village.radius() >> 4; cz++) {
					village.fallenChunks.add(cx & 0xFFFFFFFFL | (cz & 0xFFFFFFFFL) << 32);
				}
			}
			this.state.count(Metric.VILLAGES_FALLEN);
			change(village, State.OVERRUN);
			if (this.economy.enabled()) {
				double spoils = Math.min(village.larder, group.size() * this.economy.settings().carryDays);
				village.larder -= spoils;
				this.economy.receive(group, spoils, 0.0D, PopulationState.Flow.PLUNDERED);
			}
			group.homeVillage = village.id();
			group.assign(GroupObjective.OCCUPY, village.x(), village.z(), now() + DAY);
		} else if (group.size() * 5 < startedWith * 3 || now() >= group.objectiveUntil) {
			leaveVillage(group, village);
		}
	}

	/** They have done what they could and it still stands. */
	public void leaveVillage(PopulationGroup group, PopulationVillage village) {
		PopulationMember leader = group.leader();
		if (leader != null) {
			for (PopulationMemory memory : leader.memories()) {
				if (memory.discovery().equals(village.id())) { memory.recordFailedAttack(); }
			}
		}
		group.recoveringUntil = now() + 3L * DAY;
		head(group, GroupObjective.RETREAT, village.x(), village.z(), this.random.nextDouble() * Math.PI * 2.0D, 320.0D, DAY);
		// Hemmed in or not, nobody lies down in the middle of the village while somebody is watching.
		if (group.physical() && group.objective != GroupObjective.RETREAT) {
			double angle = this.random.nextDouble() * Math.PI * 2.0D;
			group.assign(GroupObjective.RETREAT, village.x() + Math.cos(angle) * 96.0D, village.z() + Math.sin(angle) * 96.0D, now() + 2400L);
		}
	}

	public void settlersArrived(PopulationVillage village) {
		village.settlersPending = 0;
		this.state.markDirty();
	}

	// ---------------------------------------------------------------- invariants

	/** Every individual belongs to exactly one group, and every index entry is real. For tests and the debug command. */
	public String checkConsistency() {
		int counted = 0;
		for (PopulationGroup group : this.state.groups.values()) {
			if (group.members().isEmpty()) { return "empty group " + group.id(); }
			for (PopulationMember member : group.members()) {
				counted++;
				if (this.state.memberIndex.get(member.id()) != group) { return "member " + member.id() + " indexed elsewhere"; }
			}
			if (group.raidId != null && !this.state.raids.containsKey(group.raidId)) { return "group in a finished raid"; }
		}
		if (this.economy.enabled()) {
			String books = this.economy.audit();
			if (books != null) { return books; }
		}
		String crews = this.chronicle.audit();
		if (crews != null) { return crews; }
		return counted == this.state.memberIndex.size() ? null : "index has " + this.state.memberIndex.size() + " entries for " + counted;
	}
}
