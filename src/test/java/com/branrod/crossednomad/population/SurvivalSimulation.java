package com.branrod.crossednomad.population;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

import com.branrod.crossednomad.config.CrossedNomadConfig;
import com.branrod.crossednomad.population.PopulationState.Metric;

/**
 * Runs the real {@link PopulationEngine} for many days against a modelled survivor. Everything about the Crossed is the
 * shipped code; how the survivor moves, how far away they are noticed and how fights end are assumptions, listed in
 * {@link Survivor}. Results therefore compare play styles and settings; they do not predict a particular player's world.
 */
final class SurvivalSimulation implements PopulationWorld {
	static final double TICKING_RADIUS = 160.0D;

	/** Assumptions about one way of playing. */
	enum Survivor {
		/** Hidden or underground nearly always, short careful trips, runs from everything. */
		CONCEALED(0.10D, 220, 12.0D, 0.3D, 26.0D, 0.05D, 0.10D, 0.08D),
		/** Works outside by day near home, defends themselves, usually catches a witness. */
		ORDINARY(0.45D, 380, 20.0D, 1.0D, 34.0D, 0.55D, 0.45D, 0.30D),
		/** Hunts Crossed far and wide and finishes fights. */
		AGGRESSIVE(0.70D, 900, 28.0D, 1.0D, 44.0D, 0.92D, 0.50D, 0.15D),
		/** Bright noisy surface base, fights at the door, lets the clever ones walk away. */
		EXPOSED(0.55D, 420, 40.0D, 1.0D, 44.0D, 0.55D, 0.95D, 0.80D),
		/** Plays like an ordinary survivor but moves camp every five days. */
		NOMADIC(0.45D, 380, 20.0D, 1.0D, 34.0D, 0.55D, 0.45D, 0.30D),
		/** Lives like an exposed survivor, and leaves for good at the first raid warning or raid. */
		EVACUATING(0.55D, 420, 40.0D, 1.0D, 44.0D, 0.55D, 0.95D, 0.80D);

		/** Share of the day spent away from home. */
		final double outside;
		final int range;
		/** Distances at which Crossed notice them at home and outside. */
		final double noticedAtHome;
		/** Chance that a group passing that close to home can see in at all; walls hide a shelter. */
		final double homeVisible;
		final double noticedOutside;
		/** Chance to stand and fight a group they can handle. */
		final double fights;
		/** Chance that an intelligent Crossed fighting near home recognises the home. */
		final double homeRecognised;
		/** Chance that such a witness gets away from a won fight. */
		final double witnessEscapes;

		Survivor(double outside, int range, double noticedAtHome, double homeVisible, double noticedOutside, double fights, double homeRecognised, double witnessEscapes) {
			this.outside = outside;
			this.range = range;
			this.noticedAtHome = noticedAtHome;
			this.homeVisible = homeVisible;
			this.noticedOutside = noticedOutside;
			this.fights = fights;
			this.homeRecognised = homeRecognised;
			this.witnessEscapes = witnessEscapes;
		}
	}

	record Result(PopulationState state, int startPopulation, int peakPopulation, int encounters, int kills, int playerDeaths,
			List<Long> raidDays, double hunterShare, double namedShare, int[] sizesMet, long nanosPerStep) {
	}

	final CrossedNomadConfig config = CrossedNomadConfig.createDefault();
	final PopulationState state = new PopulationState();
	final Random random;
	final PopulationEngine engine;
	private final long terrainSeed;
	private final Survivor style;
	private final UUID player = new UUID(7L, 7L);
	private double homeX = 8.0D;
	private double homeZ = 8.0D;
	double playerX = 8.0D;
	double playerZ = 8.0D;
	private double goalX = 8.0D;
	private double goalZ = 8.0D;
	private boolean away;
	private int kills;
	private int deaths;
	private final int[] sizesMet = new int[PopulationSeeder.SizeClass.values().length];
	private final List<Long> raidDays = new ArrayList<>();
	private final Set<Long> explored = new HashSet<>();
	/** Assumed chance that somebody at home notices a visitor outside before they are done. */
	private static final double VISITOR_SPOTTED = 0.3D;
	/** Kept apart, so that visitors do not change the survivor's own luck. */
	private final Random visitorLuck;
	/** Clock times of signs left by watchers, and of visits that announce a raid. */
	final List<Long> signs = new ArrayList<>();
	final List<Long> warnings = new ArrayList<>();
	/** Signs left where the survivor no longer lives. */
	int signsAtOldHome;
	int witnesses;
	int witnessesAway;
	private boolean evacuated;
	/** Set to make the survivor move house on that day. */
	long relocateOnDay = -1L;

	/** Whom the survivor met, by ten days of the world's age and by who led them. */
	final int[][] metByTier = new int[11][4];

	/** Called once a day with the day that has just begun, for measuring over time. */
	java.util.function.LongConsumer daily = day -> { };
	/** Called after every step. */
	Runnable often = () -> { };

	/** The world as it was before food, world age and founded crews. Runs of this must equal those of the version before them. */
	SurvivalSimulation legacy() {
		legacy(this.config);
		return this;
	}

	static void legacy(CrossedNomadConfig config) {
		config.economy.economyEnabled = false;
		config.progression.progressionEnabled = false;
		config.namedCrews.rareCrewsEnabled = false;
	}

	SurvivalSimulation(long seed, Survivor style) {
		this.random = new Random(seed);
		this.terrainSeed = new Random(seed * 31L).nextLong();
		this.style = style;
		this.visitorLuck = new Random(seed * 17L + 5L);
		this.engine = new PopulationEngine(this.state, () -> this.config, this, this.random);
		this.engine.setListener(new PopulationEngine.Listener() {
			@Override
			public void raidStarted(PopulationRaid raid, PopulationGroup group) {
				SurvivalSimulation.this.raidDays.add(SurvivalSimulation.this.state.clock() / PopulationEngine.DAY);
			}
		});
	}

	@Override
	public double suitability(int x, int z) {
		double phase = (this.terrainSeed & 1023L) / 100.0D;
		double height = Math.sin(x / 610.0D + phase) + Math.cos(z / 730.0D + phase * 1.7D) + 0.6D * Math.sin((x + z) / 290.0D);
		return height < -1.25D && Math.hypot(x - this.homeX, z - this.homeZ) > 200.0D ? 0.0D : height > 1.2D ? 1.2D : height < -0.5D ? 0.7D : 1.0D;
	}

	@Override
	public List<PopulationWorld.Survivor> survivors() {
		return List.of(new PopulationWorld.Survivor(this.player, this.playerX, 64.0D, this.playerZ));
	}

	@Override
	public boolean ticking(double x, double z) {
		return Math.abs(x - this.playerX) < TICKING_RADIUS && Math.abs(z - this.playerZ) < TICKING_RADIUS;
	}

	Result run(int days) {
		int start = 0;
		int peak = 0;
		long steps = days * PopulationEngine.DAY / 100L;
		long nanos = 0L;
		double hunters = 0.0D;
		double named = 0.0D;
		for (long step = 0; step < steps; step++) {
			long before = System.nanoTime();
			int signsBefore = this.state.metric(Metric.WATCH_SIGNS);
			int visitsBefore = this.state.metric(Metric.MARKING_VISITS);
			this.engine.step(100L);
			nanos += System.nanoTime() - before;
			if (step == 0) { start = this.state.population(); }
			peak = Math.max(peak, this.state.population());
			movePlayer(100);
			explore();
			for (PopulationGroup group : new ArrayList<>(this.state.groups())) { liveGroup(group, 100); }
			this.often.run();
			for (int i = signsBefore; i < this.state.metric(Metric.WATCH_SIGNS); i++) {
				this.signs.add(this.state.clock());
				PopulationState.Marked site = this.state.marked.get(this.state.marked.size() - 1);
				if (Math.hypot(site.x() - this.homeX, site.z() - this.homeZ) > 200.0D) { this.signsAtOldHome++; }
			}
			for (int i = visitsBefore; i < this.state.metric(Metric.MARKING_VISITS); i++) { this.warnings.add(this.state.clock()); }
			if (step % 240 == 0) {
				String problem = this.engine.checkConsistency();
				if (problem != null) { throw new AssertionError("day " + this.state.clock() / PopulationEngine.DAY + ": " + problem); }
				this.daily.accept(this.state.clock() / PopulationEngine.DAY);
			}
		}
		for (PopulationGroup group : this.state.groups()) {
			for (PopulationMember member : group.members()) {
				switch (member.tier()) {
					case HUNTER -> hunters++;
					case NAMED_CREW -> named++;
					default -> { }
				}
			}
		}
		double population = Math.max(1, this.state.population());
		int encounters = this.state.metric(Metric.ENCOUNTER_INCIDENTAL) + this.state.metric(Metric.ENCOUNTER_PACK_ATTACK)
				+ this.state.metric(Metric.ENCOUNTER_SCOUT);
		return new Result(this.state, start, peak, encounters, this.kills, this.deaths, this.raidDays, hunters / population,
				named / population, this.sizesMet, nanos / steps);
	}

	private void movePlayer(int ticks) {
		long day = this.state.clock() / PopulationEngine.DAY;
		if (this.style == Survivor.NOMADIC && this.relocateOnDay < 0L) { this.relocateOnDay = day + 5L; }
		if (this.style == Survivor.EVACUATING && !this.evacuated && (!this.warnings.isEmpty() || !this.raidDays.isEmpty())) {
			this.evacuated = true;
			this.relocateOnDay = day;
		}
		if (this.relocateOnDay >= 0L && day >= this.relocateOnDay) {
			this.relocateOnDay = -1L;
			this.homeX += 1400.0D;
			this.goalX = this.homeX;
			this.goalZ = this.homeZ;
			this.away = true;
		}
		double time = this.state.clock() % PopulationEngine.DAY / (double) PopulationEngine.DAY;
		double distance = Math.hypot(this.goalX - this.playerX, this.goalZ - this.playerZ);
		if (distance > 4.0D) {
			double pace = Math.min(distance, 0.12D * ticks);
			this.playerX += (this.goalX - this.playerX) / distance * pace;
			this.playerZ += (this.goalZ - this.playerZ) / distance * pace;
		} else if (time < this.style.outside && this.random.nextInt(8) == 0) {
			double angle = this.random.nextDouble() * Math.PI * 2.0D;
			double reach = this.random.nextDouble() * this.style.range;
			this.goalX = this.homeX + Math.cos(angle) * reach;
			this.goalZ = this.homeZ + Math.sin(angle) * reach;
			this.away = true;
		}
		if (time >= this.style.outside && this.away) {
			this.goalX = this.homeX;
			this.goalZ = this.homeZ;
			if (Math.hypot(this.playerX - this.homeX, this.playerZ - this.homeZ) < 6.0D) { this.away = false; }
		}
	}

	/** Villages at roughly the vanilla spacing, generated as the survivor's view reaches them. */
	private void explore() {
		int cx = (int) Math.floor(this.playerX / 544.0D);
		int cz = (int) Math.floor(this.playerZ / 544.0D);
		for (int dx = -1; dx <= 1; dx++) {
			for (int dz = -1; dz <= 1; dz++) {
				long key = (long) (cx + dx) << 32 ^ cz + dz & 0xFFFFFFFFL;
				Random cell = new Random(key * 7919L ^ this.terrainSeed);
				int x = (cx + dx) * 544 + cell.nextInt(400);
				int z = (cz + dz) * 544 + cell.nextInt(400);
				if (Math.hypot(x - this.playerX, z - this.playerZ) > 200.0D || !this.explored.add(key)) { continue; }
				if (cell.nextDouble() < 0.4D && suitability(x, z) > 0.0D && Math.hypot(x - 8, z - 8) > 160.0D) {
					this.engine.registerVillage(new UUID(1L, key), x, 64, z, 48, 6 + cell.nextInt(20),
							cell.nextDouble() < this.config.villages.overrunChance, false);
				}
			}
		}
	}

	private void setPhysical(PopulationGroup group, boolean physical) {
		for (PopulationMember member : group.members()) {
			if (physical && !member.physical()) { member.markPhysical(); }
			if (!physical && member.physical()) { member.fold(null, this.state.clock()); }
		}
	}

	/** Stand-in for real entities near the survivor. */
	private void liveGroup(PopulationGroup group, int ticks) {
		double edge = Math.max(Math.abs(group.x() - this.playerX), Math.abs(group.z() - this.playerZ));
		boolean near = edge < TICKING_RADIUS + 14.0D;
		if (!near) {
			if (group.physical()) { setPhysical(group, false); }
			return;
		}
		if (!group.physical() && !ticking(group.x(), group.z())) {
			// Waiting at the edge only counts as entering when the errand leads inside.
			double dx = group.targetX() - group.x();
			double dz = group.targetZ() - group.z();
			double length = Math.hypot(dx, dz);
			if (!group.objective().travels() || length < 20.0D || !ticking(group.x() + dx / length * 24.0D, group.z() + dz / length * 24.0D)) { return; }
		}
		setPhysical(group, true);
		double dx = group.targetX() - group.x();
		double dz = group.targetZ() - group.z();
		double length = Math.hypot(dx, dz);
		if (length > 6.0D && group.objective().travels()) {
			double pace = Math.min(length, 0.09D * ticks);
			this.engine.setPhysicalPosition(group, group.x() + dx / length * pace, group.z() + dz / length * pace);
		}
		if (group.objective() == GroupObjective.STALK) {
			if (length < 20.0D) { visitor(group); }
			return;
		}
		double distance = Math.hypot(group.x() - this.playerX, group.z() - this.playerZ);
		boolean home = Math.hypot(this.playerX - this.homeX, this.playerZ - this.homeZ) < 32.0D;
		double noticed = home ? this.style.noticedAtHome : this.style.noticedOutside;
		if (group.objective() == GroupObjective.RAID || group.objective() == GroupObjective.SCOUT || group.objective() == GroupObjective.INVESTIGATE) {
			noticed *= 1.5D;
		}
		// Decided once per group and hour-ish, so waiting outside does not eventually see through a wall.
		boolean hidden = home && group.raidId() == null && new Random(group.id().hashCode() * 31L
				+ this.state.clock() / 2000L).nextDouble() >= this.style.homeVisible;
		if (distance <= noticed && !hidden && home && comesUponHome(group)) { return; }
		if (distance <= noticed && !hidden) {
			fight(group, home);
		} else if (group.raidId() != null && length < 20.0D && this.random.nextInt(12) == 0) {
			this.engine.finishRaid(group.raidId(), PopulationRaid.Outcome.NOBODY_FOUND);
		}
	}

	/** Somebody clever who recognises the home keeps quiet, unless the survivor spots them first and goes for them. */
	private boolean comesUponHome(PopulationGroup group) {
		if (this.config.watching.hunterSilentChance <= 0.0D) { return false; }
		if (group.objective() == GroupObjective.SPY || group.objective() == GroupObjective.RETREAT) { return true; }
		if (!this.engine.canSpy(group) || this.visitorLuck.nextDouble() >= this.style.homeRecognised
				|| this.visitorLuck.nextDouble() < VISITOR_SPOTTED && this.visitorLuck.nextDouble() < this.style.fights
				|| !this.engine.spyOn(group.leaderId(), this.player, (int) this.homeX, 64, (int) this.homeZ)) { return false; }
		this.witnesses++;
		this.witnessesAway++;
		return true;
	}

	/** Visitors keep away from people, so there is only a fight if the survivor spots one and goes for them. */
	private void visitor(PopulationGroup group) {
		boolean occupied = Math.hypot(this.playerX - this.homeX, this.playerZ - this.homeZ) < 32.0D
				&& Math.hypot(group.targetX() - this.homeX, group.targetZ() - this.homeZ) < 200.0D;
		if (occupied && this.visitorLuck.nextDouble() < VISITOR_SPOTTED) {
			if (this.visitorLuck.nextDouble() < this.style.fights) {
				PopulationMember caught = group.members().iterator().next();
				this.engine.memberDied(caught.id(), (int) group.x(), 64, (int) group.z(), this.player);
				this.kills++;
				return;
			}
			this.engine.visitOver(group, 0);
			return;
		}
		this.engine.visitOver(group, 1);
	}

	private void fight(PopulationGroup group, boolean home) {
		PopulationMember leader = group.leader();
		boolean fresh = this.state.clock() - group.lastEncounterAt > 1200L;
		if (fresh) {
			this.metByTier[(int) Math.min(10L, this.state.clock() / PopulationEngine.DAY / 10L)][leader.tier().ordinal()]++;
			if (group.raidId() == null && group.homeVillage() == null) { this.sizesMet[PopulationSeeder.SizeClass.of(group).ordinal()]++; }
		} else if (this.random.nextInt(3) != 0) {
			return;
		}
		this.engine.encounterStarted(leader.id());
		boolean raid = group.raidId() != null;
		int x = (int) this.playerX;
		int z = (int) this.playerZ;
		List<PopulationMember> members = new ArrayList<>(group.members());
		for (PopulationMember member : members) {
			this.engine.sawSurvivor(member.id(), this.player, x, 64, z);
		}
		List<UUID> witnesses = new ArrayList<>();
		if (home && !raid && fresh) {
			for (PopulationMember member : members) {
				if (MemoryRules.canCommunicate(member.tier()) && this.random.nextDouble() < this.style.homeRecognised) {
					this.engine.sawBase(member.id(), this.player, (int) this.homeX, 64, (int) this.homeZ);
					witnesses.add(member.id());
				}
			}
		}
		double strength = group.strength();
		double capacity = home ? 9.0D : 6.0D;
		boolean stands = raid || this.random.nextDouble() < this.style.fights && strength < capacity * 1.6D;
		if (stands) {
			double losing = strength / (strength + capacity) * 0.35D;
			if (this.random.nextDouble() < losing) {
				this.deaths++;
				if (raid) { this.engine.finishRaid(group.raidId(), PopulationRaid.Outcome.SUCCEEDED); }
				this.playerX = this.goalX = this.homeX;
				this.playerZ = this.goalZ = this.homeZ;
			} else {
				for (PopulationMember member : members) {
					boolean slips = witnesses.contains(member.id()) && this.random.nextDouble() < this.style.witnessEscapes;
					if (!slips && this.random.nextDouble() < 0.6D && this.state.groupOf(member.id()) != null) {
						this.engine.memberDied(member.id(), (int) group.x(), 64, (int) group.z(), this.player);
						this.kills++;
					}
				}
			}
		}
		for (UUID witness : witnesses) {
			this.witnesses++;
			if (this.state.groupOf(witness) != null) {
				this.witnessesAway++;
				this.engine.breakOffToReport(witness);
			}
		}
		if (!stands) {
			// They run and lose the group.
			this.goalX = this.homeX;
			this.goalZ = this.homeZ;
			if (this.state.group(group.id()) != null && group.raidId() == null) {
				this.engine.chooseRoutine(group);
			}
		}
	}

	double heat() { return this.engine.heat(this.player); }

	private static String percent(int[] counts) {
		double total = Math.max(1, java.util.Arrays.stream(counts).sum());
		StringBuilder text = new StringBuilder("[");
		for (int count : counts) { text.append(Math.round(100 * count / total)).append(' '); }
		return text.append("] of ").append((int) total).toString();
	}

	public static void main(String[] args) {
		int seeds = args.length > 0 ? Integer.parseInt(args[0]) : 20;
		int days = args.length > 1 ? Integer.parseInt(args[1]) : 100;
		boolean legacy = args.length > 2 && args[2].equals("legacy");
		System.out.printf("%-11s %6s %6s %6s %7s %7s %6s %6s %6s %6s %6s %6s %6s %6s %6s %6s%n", "style", "launch", "engage", "noRaid", "enc/day", "pack/d",
				"scout", "bases", "kills", "pdeath", "pop0", "pop1", "peak", "hunt%", "named%", "us/st");
		for (Survivor style : Survivor.values()) {
			double launched = 0, engaged = 0, quiet = 0, encounters = 0, packs = 0, scouts = 0, bases = 0, kills = 0, deaths = 0,
					start = 0, end = 0, peak = 0, hunter = 0, named = 0, nanos = 0;
			int maxRaids = 0;
			double fallen = 0, defended = 0, resettled = 0, replenished = 0, told = 0, reports = 0;
			int[] sizes = new int[6];
			List<Integer> perSeed = new ArrayList<>();
			List<Long> gaps = new ArrayList<>();
			int[] roaming = new int[6];
			List<Result> results = java.util.stream.IntStream.rangeClosed(1, seeds).parallel()
					.mapToObj(seed -> legacy ? new SurvivalSimulation(seed, style).legacy().run(days) : new SurvivalSimulation(seed, style).run(days)).toList();
			for (Result result : results) {
				for (PopulationGroup group : result.state().groups()) {
					if (group.homeVillage() == null) { roaming[PopulationSeeder.SizeClass.of(group).ordinal()]++; }
				}
				PopulationState state = result.state();
				int raids = state.metric(Metric.RAIDS_LAUNCHED);
				perSeed.add(state.metric(Metric.RAIDS_ENGAGED));
				launched += raids;
				engaged += state.metric(Metric.RAIDS_ENGAGED);
				if (raids == 0) { quiet++; }
				maxRaids = Math.max(maxRaids, raids);
				encounters += result.encounters();
				packs += state.metric(Metric.ENCOUNTER_PACK_ATTACK);
				scouts += state.metric(Metric.SCOUTS_SENT);
				bases += state.metric(Metric.BASES_DISCOVERED);
				kills += result.kills();
				deaths += result.playerDeaths();
				start += result.startPopulation();
				end += state.population();
				peak += result.peakPopulation();
				hunter += result.hunterShare();
				named += result.namedShare();
				nanos += result.nanosPerStep();
				fallen += state.metric(Metric.VILLAGES_FALLEN);
				defended += state.metric(Metric.VILLAGES_DEFENDED);
				resettled += state.metric(Metric.VILLAGES_RESETTLED);
				replenished += state.metric(Metric.REPLENISHED);
				told += state.metric(Metric.DISCOVERIES_TOLD);
				reports += state.metric(Metric.REPORTS_DELIVERED);
				for (int i = 0; i < 6; i++) { sizes[i] += result.sizesMet()[i]; }
				for (int i = 1; i < result.raidDays().size(); i++) { gaps.add(result.raidDays().get(i) - result.raidDays().get(i - 1)); }
			}
			double n = seeds;
			System.out.printf("%-11s %6.2f %6.2f %5.0f%% %7.2f %7.2f %6.1f %6.1f %6.0f %6.1f %6.0f %6.0f %6.0f %5.1f%% %5.1f%% %6.0f%n", style, launched / n, engaged / n,
					100 * quiet / n, encounters / n / days, packs / n / days, scouts / n, bases / n, kills / n, deaths / n, start / n, end / n, peak / n,
					100 * hunter / n, 100 * named / n, nanos / n / 1000.0D);
			gaps.sort(null);
			System.out.println("   sizes met " + percent(sizes) + " roaming at end " + percent(roaming) + " maxRaids " + maxRaids + " engaged/seed " + perSeed
					+ " gap median " + (gaps.isEmpty() ? "-" : gaps.get(gaps.size() / 2)) + " min " + (gaps.isEmpty() ? "-" : gaps.get(0))
					+ String.format(" | villages fallen %.1f defended %.1f resettled %.1f | replenished %.1f told %.1f reports %.1f",
					fallen / n, defended / n, resettled / n, replenished / n, told / n, reports / n));
		}
	}
}
