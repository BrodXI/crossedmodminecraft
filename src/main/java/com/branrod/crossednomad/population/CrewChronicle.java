package com.branrod.crossednomad.population;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.random.RandomGenerator;

import com.branrod.crossednomad.config.CrossedNomadConfig;
import com.branrod.crossednomad.entity.CrossedArchetype;
import com.branrod.crossednomad.entity.NamedCrewNames;
import com.branrod.crossednomad.population.NamedCrew.Lead;
import com.branrod.crossednomad.population.NamedCrew.Rider;
import com.branrod.crossednomad.population.NamedCrew.Status;
import com.branrod.crossednomad.population.NamedCrew.Temper;
import com.branrod.crossednomad.population.PopulationState.Metric;

/**
 * Founding, losing and remembering Named crews. A crew comes from a band that already exists, grows only by taking in
 * people who already exist, and once the last of them is dead it is over for good.
 *
 * <p>What it knows about survivors are {@link Lead}s: places where one of its own saw somebody, or where its own dead lie.
 * Nothing here ever asks where a player is.</p>
 */
final class CrewChronicle {
	private static final long DAY = PopulationEngine.DAY;
	/** Hard days behind whoever founds a crew, and behind whoever is taken into its inner circle later. */
	private static final double SEASONED = 12.0D;
	private static final double SERVICE_DAYS = 6.0D;
	private static final double LEADERLESS_DAYS = 5.0D;
	private static final int MAX_LEADS = 12;

	private final PopulationState state;
	private final Supplier<CrossedNomadConfig> config;
	private final PopulationEngine engine;
	private final WorldProgression progression;
	private final RandomGenerator random;

	CrewChronicle(PopulationState state, Supplier<CrossedNomadConfig> config, PopulationEngine engine, WorldProgression progression, RandomGenerator random) {
		this.state = state;
		this.config = config;
		this.engine = engine;
		this.progression = progression;
		this.random = random;
	}

	private CrossedNomadConfig.NamedCrews settings() { return this.config.get().namedCrews; }
	private long now() { return this.state.clock; }
	/** Whether crews are founded rather than placed. */
	boolean rare() { return settings().rareCrewsEnabled; }

	NamedCrew of(PopulationGroup group) { return group == null ? null : this.state.crew(group.crewId); }

	boolean has(PopulationGroup group, Temper temper) {
		NamedCrew crew = of(group);
		return crew != null && crew.temper == temper;
	}

	int maxSize() { return settings().maxCrewSize; }

	// ---------------------------------------------------------------- beginnings

	/** Whether the world has room for another crew now. */
	boolean mayFound() {
		if (!settings().namedCrewsEnabled || this.progression.age() < settings().firstCrewDay) { return false; }
		int lately = 0;
		int active = 0;
		for (NamedCrew crew : this.state.crews.values()) {
			if (now() - crew.founded < 100L * DAY) { lately++; }
			if (!crew.status.over()) { active++; }
		}
		return lately < settings().maxNewCrewsPer100Days && active < settings().maxActiveCrews;
	}

	/** Called now and then with the time since the last call. */
	void considerFounding(double days) {
		if (!rare() || !mayFound()) { return; }
		if (this.random.nextDouble() >= settings().crewsPer100Days * days / 100.0D * 100.0D / Math.max(10.0D, 100.0D - settings().firstCrewDay)) { return; }
		PopulationGroup best = null;
		for (PopulationGroup group : this.state.groups.values()) {
			PopulationMember leader = group.leader();
			if (leader == null || leader.tier() != CrossedArchetype.HUNTER || leader.experience() < SEASONED || group.crew || group.crewId != null
					|| group.size() < 5 || group.size() > settings().maxCrewSize * 2 / 3 || group.physical() || group.foraging || group.parent != null || group.raidId != null || group.warning != null
					|| group.hunger > 0.5D || !group.objective.idle() || this.engine.outside(group) > 0) { continue; }
			if (best == null || leader.experience() + group.strength() > best.leader().experience() + best.strength()) { best = group; }
		}
		if (best != null) { found(best); }
	}

	NamedCrew found(PopulationGroup group) {
		UUID id = freshName();
		if (id == null) { return null; }
		PopulationMember leader = group.leader();
		initiate(group, leader, 1.15F);
		int circle = 1;
		for (PopulationMember member : List.copyOf(group.members())) {
			if (circle < 3 && member != leader && member.tier() == CrossedArchetype.HUNTER) {
				initiate(group, member, 0.6F + this.random.nextFloat() * 0.4F);
				circle++;
			}
		}
		NamedCrew crew = new NamedCrew(id, group.id(), now());
		this.state.crews.put(id, crew);
		group.crew = true;
		group.crewId = id;
		crew.nextInitiationAt = now() + 4L * DAY;
		this.state.count(Metric.CREWS_FOUNDED);
		muster(crew, group);
		crew.recruited = 0;
		return crew;
	}

	/** An identity whose name no crew has ever had. Null once every name is taken. */
	private UUID freshName() {
		for (int attempt = 0; attempt < 400; attempt++) {
			UUID id = PopulationSeeder.uuid(this.random);
			String name = NamedCrewNames.crew(id);
			boolean taken = false;
			for (NamedCrew crew : this.state.crews.values()) { taken |= crew.name().equals(name); }
			if (!taken) { return id; }
		}
		return null;
	}

	private void initiate(PopulationGroup group, PopulationMember member, float intelligence) {
		member.harden(CrossedArchetype.NAMED_CREW);
		member.setIntelligence(intelligence);
		group.assignSquad(member);
	}

	// ---------------------------------------------------------------- everyday bookkeeping

	/** Crews from before anybody kept a chronicle, or put into the world by a command, get one the first time they are seen. */
	void tend(PopulationGroup group) {
		if (!rare()) { return; }
		if (group.crewId == null) {
			if (!group.crew || group.parent != null || group.highestTier() != CrossedArchetype.NAMED_CREW) { return; }
			NamedCrew crew = this.state.crews.computeIfAbsent(group.id(), id -> new NamedCrew(id, id, now()));
			if (crew.status.over()) { return; }
			group.crewId = crew.id();
			crew.group = group.id();
			crew.nextInitiationAt = now() + 4L * DAY;
		}
		NamedCrew crew = this.state.crew(group.crewId);
		if (crew == null || crew.status.over()) {
			group.crewId = null;
			return;
		}
		if (!group.id().equals(crew.group)) { return; }
		muster(crew, group);
		if (group.crew) { gatherLeads(crew, group); }
		if (now() >= crew.nextInitiationAt) {
			crew.nextInitiationAt = now() + 4L * DAY;
			widenTheCircle(crew, group);
		}
	}

	private void muster(NamedCrew crew, PopulationGroup group) {
		for (PopulationMember member : group.members()) {
			Rider rider = crew.roster.get(member.id());
			if (rider == null || rider.fate == Rider.Fate.LEFT) {
				rider = crew.enlist(member.id(), member.tier(), now());
				if (now() > crew.founded) {
					crew.recruited++;
					this.state.count(Metric.CREW_RECRUITS);
				}
			}
			rider.tier = member.tier();
		}
		crew.largest = Math.max(crew.largest, crew.riding());
		if (group.crew && group.leader() != null && !group.leader().id().equals(crew.leader())) {
			if (crew.leader() != null || !crew.reigns.isEmpty()) { this.state.count(Metric.CREW_SUCCESSIONS); }
			crew.crown(group.leader().id(), now());
			crew.status = Status.ACTIVE;
		}
	}

	private void widenTheCircle(NamedCrew crew, PopulationGroup group) {
		if (!group.crew || group.physical() || group.raidId != null || group.hunger > 0.0D) { return; }
		int named = 0;
		PopulationMember best = null;
		for (PopulationMember member : group.members()) {
			if (member.tier() == CrossedArchetype.NAMED_CREW) { named++; }
			Rider rider = crew.roster.get(member.id());
			if (member.tier() == CrossedArchetype.HUNTER && member.experience() >= SEASONED && rider != null && now() - rider.joined >= SERVICE_DAYS * DAY
					&& (best == null || member.experience() > best.experience())) { best = member; }
		}
		if (best != null && named < settings().maxNamedMembers) { initiate(group, best, 0.6F + this.random.nextFloat() * 0.4F); }
	}

	/** Whether these may take in strangers now. */
	boolean recruiting(PopulationGroup group) {
		NamedCrew crew = of(group);
		return crew == null || now() >= crew.nextRecruitAt;
	}

	void tookIn(PopulationGroup group) {
		NamedCrew crew = of(group);
		if (crew == null) { return; }
		crew.nextRecruitAt = now() + Math.round(settings().recruitIntervalDays * DAY);
		muster(crew, group);
	}

	void raided(PopulationGroup group) {
		NamedCrew crew = of(group);
		if (crew != null) { crew.raids++; }
	}

	/** Whoever fought them off has bought some time. Attacking again at once is how crews end. */
	void beaten(PopulationGroup group, double lossShare) {
		NamedCrew crew = of(group);
		if (crew != null) { crew.nextRaidAt = now() + Math.round(settings().crewRegroupDays * (1.0D + Math.min(1.0D, lossShare * 2.0D)) * DAY); }
	}

	boolean regrouping(PopulationGroup group) {
		NamedCrew crew = of(group);
		return crew != null && now() < crew.nextRaidAt;
	}

	/** Two crews on the same ground. They do not join up; the weaker one thinks better of it. */
	boolean rivals(PopulationGroup one, PopulationGroup other) {
		NamedCrew first = of(one);
		NamedCrew second = of(other);
		if (first == null || second == null || first == second) { return false; }
		first.rivals.merge(second.id(), 1, Integer::sum);
		second.rivals.merge(first.id(), 1, Integer::sum);
		return true;
	}

	// ---------------------------------------------------------------- losses

	void died(PopulationGroup group, UUID member, CrossedArchetype tier, boolean led, UUID killer) {
		NamedCrew crew = of(group);
		if (crew == null) { return; }
		Rider rider = crew.roster.get(member);
		if (rider == null) { rider = crew.enlist(member, tier, now()); }
		rider.fate = Rider.Fate.DIED;
		rider.until = now();
		crew.casualties++;
		this.state.count(Metric.CREW_CASUALTIES);
		if (killer != null) { crew.grudges.merge(killer, 1, Integer::sum); }
		if (member.equals(crew.leader())) { crew.endReign(now(), true); }
		if (led && group.id().equals(crew.group)) { succeed(crew, group); }
		if (crew.riding() == 0 && !anybodyLeft(crew)) { end(crew, Status.ELIMINATED); }
	}

	/** Somebody of theirs is gone without having died. */
	void left(PopulationGroup group, UUID member) {
		NamedCrew crew = of(group);
		Rider rider = crew == null ? null : crew.roster.get(member);
		if (rider == null || rider.fate != Rider.Fate.RIDING) { return; }
		rider.fate = Rider.Fate.LEFT;
		rider.until = now();
		if (member.equals(crew.leader())) { crew.endReign(now(), false); }
		if (crew.riding() == 0 && !anybodyLeft(crew)) { end(crew, Status.DISBANDED); }
	}

	private void leave(NamedCrew crew, UUID member) {
		Rider rider = crew.roster.get(member);
		if (rider == null) { return; }
		rider.fate = Rider.Fate.LEFT;
		rider.until = now();
	}

	private boolean anybodyLeft(NamedCrew crew) {
		for (PopulationGroup group : this.state.groups.values()) {
			if (crew.id().equals(group.crewId) && !group.members().isEmpty()) { return true; }
		}
		return false;
	}

	/** The leader is dead. The next in the inner circle takes over, and now and then somebody else does not accept that. */
	private void succeed(NamedCrew crew, PopulationGroup group) {
		if (group.members().isEmpty() || group.highestTier() != CrossedArchetype.NAMED_CREW) { return; }
		muster(crew, group);
		if (group.physical() || group.raidId != null || group.size() < 7) { return; }
		PopulationMember rival = null;
		for (PopulationMember member : group.members()) {
			if (member != group.leader() && member.tier() == CrossedArchetype.NAMED_CREW && (rival == null || member.experience() > rival.experience())) { rival = member; }
		}
		if (rival == null || this.random.nextDouble() >= 0.35D) { return; }
		List<PopulationMember> faction = new ArrayList<>(GroupEconomy.deserters(group, group.size() / 3));
		faction.remove(rival);
		faction.add(rival);
		walkOut(crew, group, faction);
	}

	/** They leave the crew and its name behind. */
	PopulationGroup walkOut(NamedCrew crew, PopulationGroup group, List<PopulationMember> faction) {
		PopulationGroup band = this.engine.breakAway(group, faction);
		band.crewId = null;
		for (PopulationMember member : band.members()) {
			leave(crew, member.id());
		}
		band.crew = false;
		this.state.count(Metric.CREW_SPLINTERS);
		return band;
	}

	/** Settles what has become of each crew. The rest of one that lost everybody at home may still be out there. */
	void review() {
		for (PopulationGroup group : this.state.groups.values()) {
			NamedCrew crew = this.state.crew(group.crewId);
			// Parties, scouts and runners on their way home are the crew. Whoever has nobody to go back to, or no mind to, is not.
			if (crew == null || crew.status.over() || group.id().equals(crew.group) || this.state.group(crew.group) == null
					|| this.state.group(group.parent) != null || group.objective == GroupObjective.REPORT || group.raidId != null) { continue; }
			group.crewId = null;
			group.crew = false;
			for (PopulationMember member : group.members()) { leave(crew, member.id()); }
		}
		for (NamedCrew crew : this.state.crews.values()) {
			if (crew.status.over()) { continue; }
			PopulationGroup main = null;
			boolean anybody = false;
			for (PopulationGroup group : this.state.groups.values()) {
				if (!crew.id().equals(group.crewId)) { continue; }
				anybody = true;
				if (group.id().equals(crew.group)) {
					main = group;
				} else if (this.state.group(crew.group) == null && this.state.group(group.parent) == null && (main == null || group.strength() > main.strength())) {
					main = group;
				}
			}
			if (!anybody) {
				end(crew, crew.casualties > 0 ? Status.ELIMINATED : Status.DISBANDED);
				continue;
			}
			if (main == null) { continue; }
			if (!main.id().equals(crew.group)) {
				crew.group = main.id();
				main.parent = null;
			}
			if (main.highestTier() == CrossedArchetype.NAMED_CREW) {
				main.crew = true;
				crew.status = Status.ACTIVE;
				muster(crew, main);
				continue;
			}
			if (crew.status != Status.LEADERLESS) {
				crew.status = Status.LEADERLESS;
				crew.leaderlessSince = now();
				crew.endReign(now(), true);
				main.crew = false;
			}
			PopulationMember heir = main.leader();
			Rider rider = heir == null ? null : crew.roster.get(heir.id());
			boolean fit = heir != null && heir.tier() == CrossedArchetype.HUNTER && main.size() >= 3 && !main.physical() && main.raidId == null
					&& rider != null && now() - rider.joined >= SERVICE_DAYS * DAY;
			if (fit && now() - crew.leaderlessSince >= DAY) {
				initiate(main, heir, 0.9F);
				main.leader = heir.id();
				main.crew = true;
				muster(crew, main);
			} else if (now() - crew.leaderlessSince >= LEADERLESS_DAYS * DAY) {
				end(crew, Status.DISBANDED);
			}
		}
	}

	private void end(NamedCrew crew, Status how) {
		crew.status = how;
		crew.ended = now();
		crew.endReign(now(), how == Status.ELIMINATED);
		crew.leads.clear();
		this.state.count(how == Status.ELIMINATED ? Metric.CREWS_ELIMINATED : Metric.CREWS_DISBANDED);
		for (Rider rider : crew.roster.values()) {
			if (rider.fate == Rider.Fate.RIDING) {
				rider.fate = Rider.Fate.LEFT;
				rider.until = now();
			}
		}
		for (PopulationGroup group : this.state.groups.values()) {
			if (crew.id().equals(group.crewId)) {
				group.crewId = null;
				group.crew = false;
			}
		}
	}

	// ---------------------------------------------------------------- the hunt

	private long memory(NamedCrew crew) { return Math.round(settings().leadMemoryDays * (crew.temper == Temper.PATIENT ? 2.0D : 1.0D) * DAY); }

	/** What the leader has been told or has seen becomes what the crew knows. */
	private void gatherLeads(NamedCrew crew, PopulationGroup group) {
		for (PopulationMemory memory : group.leader().memories()) {
			if (memory.subject() == null || memory.kind() != PopulationMemory.Kind.SURVIVOR && memory.kind() != PopulationMemory.Kind.BASE) { continue; }
			note(crew, memory.subject(), memory.kind() == PopulationMemory.Kind.BASE ? Lead.Source.HOME : Lead.Source.SEEN,
					memory.x(), memory.y(), memory.z(), memory.observedAt());
		}
		crew.leads.removeIf(lead -> now() - lead.at > memory(crew));
	}

	/** Bodies of their own kind, and whoever did that was here. */
	void foundBodies(PopulationGroup group, PopulationState.Remains site) {
		NamedCrew crew = of(group);
		if (crew == null || !group.crew || site.killer() == null) { return; }
		note(crew, site.killer(), Lead.Source.EVIDENCE, site.x(), site.y(), site.z(), site.killedAt());
	}

	private void note(NamedCrew crew, UUID subject, Lead.Source source, int x, int y, int z, long at) {
		Long lostAt = crew.lost.get(subject);
		if (lostAt != null && at <= lostAt) { return; }
		Lead known = crew.lead(subject);
		if (known != null && known.at >= at) { return; }
		if (lostAt != null) {
			crew.lost.remove(subject);
			crew.trailsRegained++;
			this.state.count(Metric.TRAILS_REGAINED);
		}
		if (known != null) { crew.leads.remove(known); }
		Lead lead = new Lead(subject, source, x, y, z, at);
		// A home stays the better place to begin with when they are only seen near it again.
		if (known != null && known.source == Lead.Source.HOME && source != Lead.Source.HOME && Math.hypot(known.x - x, known.z - z) < 200.0D) {
			lead.source = Lead.Source.HOME;
			lead.x = known.x;
			lead.y = known.y;
			lead.z = known.z;
		}
		if (known == null) { this.state.count(Metric.LEADS_FOUND); }
		crew.leads.add(lead);
		while (crew.leads.size() > MAX_LEADS) { crew.leads.removeFirst(); }
	}

	/** With nothing better to do they go and look where a trail ended. Wider each time, and only so often. */
	boolean follow(PopulationGroup group) {
		NamedCrew crew = of(group);
		if (crew == null || !group.crew || group.warning != null || group.hunger > 0.5D || this.engine.away(group) > 0) { return false; }
		Lead best = null;
		double value = 0.0D;
		double reach = this.config.get().raids.maxRaidDistance;
		for (Lead lead : crew.leads) {
			double distance = Math.sqrt(group.distanceSquared(lead.x, lead.z));
			if (now() < lead.nextSearchAt || now() - lead.at < DAY / 2L || distance > reach) { continue; }
			double worth = (1.0D + 0.25D * Math.min(8, crew.grudges.getOrDefault(lead.subject, 0))) * (1.0D - (now() - lead.at) / (double) memory(crew))
					* (lead.source == Lead.Source.HOME ? 1.4D : 1.0D) / (1.0D + lead.tries) / (1.0D + distance / 1000.0D);
			if (worth > value) {
				value = worth;
				best = lead;
			}
		}
		if (best == null || this.random.nextDouble() >= Math.min(0.6D, 0.1D + value * 0.3D)) { return false; }
		double angle = this.random.nextDouble() * Math.PI * 2.0D;
		double wider = best.tries == 0 ? 0.0D : 60.0D + best.tries * 70.0D * this.random.nextDouble();
		group.assign(GroupObjective.INVESTIGATE, best.x + Math.cos(angle) * wider, best.z + Math.sin(angle) * wider, now() + 2L * DAY);
		group.subjectDiscovery = best.subject;
		best.nextSearchAt = now() + 2L * DAY + this.random.nextInt((int) (3L * DAY));
		crew.searches++;
		this.state.count(Metric.LEADS_FOLLOWED);
		return true;
	}

	/** They have looked there and found nobody. Too often, and they let it go until somebody sees that survivor again. */
	void searchedInVain(PopulationGroup group) {
		NamedCrew crew = of(group);
		Lead lead = crew == null || group.subjectDiscovery == null ? null : crew.lead(group.subjectDiscovery);
		if (lead == null || ++lead.tries < settings().searchesPerLead) { return; }
		crew.leads.remove(lead);
		crew.lost.put(lead.subject, now());
		crew.trailsLost++;
		this.state.count(Metric.TRAILS_LOST);
	}

	// ---------------------------------------------------------------- invariants

	/** Null while there is one of everything: one main group per crew, one name per crew, and nobody in two of them. */
	String audit() {
		List<String> names = new ArrayList<>();
		for (NamedCrew crew : this.state.crews.values()) {
			if (!crew.status.over() && names.contains(crew.name()) && rare()) { return "two crews called " + crew.name(); }
			if (!crew.status.over()) { names.add(crew.name()); }
		}
		java.util.Set<UUID> main = new java.util.HashSet<>();
		for (PopulationGroup group : this.state.groups.values()) {
			if (group.crewId == null) { continue; }
			NamedCrew crew = this.state.crew(group.crewId);
			if (crew == null) { return "a crew nobody has heard of " + group.crewId; }
			if (rare() && group.crew && group.size() > settings().maxCrewSize && !group.physical()) { return crew.name() + " outgrew itself: " + group.size(); }
			if (group.crew && group.parent == null && !main.add(crew.id())) { return crew.name() + " exists twice"; }
		}
		return null;
	}
}
