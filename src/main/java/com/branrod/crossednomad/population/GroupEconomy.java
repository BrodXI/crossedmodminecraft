package com.branrod.crossednomad.population;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

import com.branrod.crossednomad.config.CrossedNomadConfig;
import com.branrod.crossednomad.entity.CrossedArchetype;
import com.branrod.crossednomad.population.PopulationState.Flow;
import com.branrod.crossednomad.population.PopulationState.Patch;

/**
 * Food and supplies. Everything a group has was taken from somewhere: from land that then has less of it, from a village's
 * larder, or out of the hands of whoever they raided. Nothing appears because somebody went to look for it, and what a
 * party carries belongs to nobody at home before the party is back.
 *
 * <p>Only land somebody has touched is recorded, as what is missing from it, so untouched land costs nothing.</p>
 */
final class GroupEconomy {
	static final int PATCH = 128;
	private static final double DAY = PopulationEngine.DAY;
	/** Days of food somebody who lives at a camp keeps in their own pockets. */
	private static final double POCKETS = 1.5D;
	/** Below two days, food outranks supplies on a scavenging trip. */
	static final double LOW_FOOD_DAYS = 2.0D;
	/** One edible item, the same unit used when moving food into a camp crate. */
	static final double FOOD_PER_ITEM = 0.4D;
	private static final long BARREN_FOR = 4L * PopulationEngine.DAY;
	private static final double SUPPLIES_PER_HEAD = 2.0D;

	private final PopulationState state;
	private final Supplier<CrossedNomadConfig> config;
	private final PopulationWorld world;

	GroupEconomy(PopulationState state, Supplier<CrossedNomadConfig> config, PopulationWorld world) {
		this.state = state;
		this.config = config;
		this.world = world;
	}

	CrossedNomadConfig.Economy settings() { return this.config.get().economy; }
	boolean enabled() { return settings().economyEnabled; }

	// ---------------------------------------------------------------- the land

	static long patchAt(double x, double z) {
		return PopulationState.regionKey((int) Math.floor(x / PATCH), (int) Math.floor(z / PATCH));
	}

	/** What this patch carries when nobody has been there for a long time, against an ordinary one. Some places are simply better. */
	private double richness(long key) {
		double x = (PopulationState.regionX(key) + 0.5D) * PATCH;
		double z = (PopulationState.regionZ(key) + 0.5D) * PATCH;
		double luck = new java.util.SplittableRandom(key * 0x9E3779B97F4A7C15L ^ 0x5DEECE66DL).nextDouble();
		return Math.min(1.25D, this.world.suitability((int) x, (int) z)) * (0.4D + luck * 1.2D);
	}

	double foodIn(long key) { return Math.max(0.0D, richness(key) * settings().landFood - missing(key).food); }
	double suppliesIn(long key) { return Math.max(0.0D, richness(key) * settings().landSupplies - missing(key).supplies); }

	private static final Patch UNTOUCHED = new Patch();

	private Patch missing(long key) {
		Patch patch = this.state.land.get(key);
		if (patch == null) { return UNTOUCHED; }
		double days = (this.state.clock - patch.at) / DAY;
		if (days > 0.0D) {
			double richness = richness(key);
			double food = Math.min(patch.food, days * settings().landFoodRegrowthPerDay * richness);
			double supplies = Math.min(patch.supplies, days * settings().landSuppliesRegrowthPerDay * richness);
			patch.food -= food;
			patch.supplies -= supplies;
			patch.at = this.state.clock;
			this.state.book(Flow.GROWN, food, supplies);
		}
		return patch;
	}

	/** Moves up to this much from the land into the group's hands and returns how much of both together it was. */
	double take(PopulationGroup group, double x, double z, double food, double supplies) {
		long key = patchAt(x, z);
		food = Math.max(0.0D, Math.min(food, foodIn(key)));
		supplies = Math.max(0.0D, Math.min(supplies, suppliesIn(key)));
		if (food + supplies <= 0.0D) { return 0.0D; }
		Patch patch = this.state.land.computeIfAbsent(key, ignored -> {
			Patch fresh = new Patch();
			fresh.at = this.state.clock;
			return fresh;
		});
		patch.food += food;
		patch.supplies += supplies;
		receive(group, food, supplies, Flow.GATHERED);
		return food + supplies;
	}

	/** Forgets land that has recovered completely. */
	void sweep() {
		for (Long key : new ArrayList<>(this.state.land.keySet())) { missing(key); }
		this.state.land.values().removeIf(patch -> patch.food <= 0.0D && patch.supplies <= 0.0D);
	}

	// ---------------------------------------------------------------- having and using

	void receive(PopulationGroup group, double food, double supplies, Flow from) {
		provision(group);
		group.food += food;
		group.supplies += supplies;
		this.state.book(from, food, supplies);
	}

	/** Whoever is counted for the first time has something on them, as anybody on the road does. */
	void provision(PopulationGroup group) {
		if (group.food >= 0.0D) { return; }
		group.food = needPerDay(group) * 3.0D;
		double supplies = group.size() * 0.5D;
		group.supplies += supplies;
		this.state.book(Flow.BROUGHT, group.food, supplies);
	}

	double needPerDay(PopulationGroup group) {
		double need = 0.0D;
		for (PopulationMember member : group.members()) { need += need(member.tier()); }
		return need * settings().foodPerMemberPerDay;
	}

	private static double need(CrossedArchetype tier) {
		return switch (tier) {
			case SCATTERED -> 0.7D;
			case PACK -> 0.9D;
			case HUNTER, NAMED_CREW -> 1.0D;
		};
	}

	/** Days of food these have, with what lies at the camp they are at. */
	double daysLeft(PopulationGroup group, PopulationCamp home) {
		double need = needPerDay(group);
		return need <= 0.0D ? 100.0D : (group.food() + (home == null ? 0.0D : home.food)) / need;
	}

	/** Well fed for days to come: others want to belong to them. */
	boolean prosperous(PopulationGroup group, PopulationCamp home) {
		return enabled() && group.hunger <= 0.0D && daysLeft(group, home) >= (home == null ? 2.5D : 5.0D);
	}

	/** One stretch of time in the life of a group. {@code home} is their camp if that is where they are. */
	void live(PopulationGroup group, PopulationCamp home, boolean arrived, long elapsed) {
		if (!enabled()) {
			group.hunger = 0.0D;
			if (home != null) { home.neglect = 0.0D; }
			return;
		}
		provision(group);
		double days = elapsed / DAY;
		if (home == null && !group.foraging) { gather(group, arrived, days); }
		eat(group, home, days);
		if (home != null && !group.foraging) {
			settleIn(group, home);
			if (!home.siege) { upkeep(group, home, days); }
		}
	}

	/** Without a camp they live from hand to mouth, off whatever land they happen to be on. */
	private void gather(PopulationGroup group, boolean arrived, double days) {
		if (group.raidId != null || group.objective.evasive() || group.objective == GroupObjective.CAMP) { return; }
		double room = needPerDay(group) * settings().carryDays - group.food;
		double pace = settings().gatherPerMemberPerDay * group.size() * days * (group.objective.travels() && !arrived ? 0.5D : 1.0D);
		double food = Math.min(room, pace);
		if (food > 0.0D) {
			PopulationVillage village = this.state.village(group.homeVillage);
			if (village != null && !village.state.inhabited() && village.larder > 0.0D && village.contains(group.x, group.z, 24)) {
				double found = Math.min(food, village.larder);
				village.larder -= found;
				receive(group, found, 0.0D, Flow.PLUNDERED);
				food -= found;
			}
		}
		take(group, group.x, group.z, food, Math.min(pace * 0.2D, group.size() * SUPPLIES_PER_HEAD - group.supplies));
	}

	private void eat(PopulationGroup group, PopulationCamp home, double days) {
		double need = needPerDay(group) * days;
		if (need <= 0.0D) { return; }
		double store = home == null ? 0.0D : Math.min(need, home.food);
		if (home != null) { home.food -= store; }
		double own = Math.min(need - store, group.food);
		group.food -= own;
		this.state.book(Flow.EATEN, store + own, 0.0D);
		double missing = 1.0D - (store + own) / need;
		group.hunger = missing > 1.0E-6D ? group.hunger + missing * days : Math.max(0.0D, group.hunger - 2.0D * days);
		for (PopulationMember member : group.members()) { member.live(days * (missing > 0.25D ? 0.25D : 1.0D)); }
	}

	/** Pockets full, the rest into the store. Never more than a store holds; what does not fit they go on carrying. */
	private void settleIn(PopulationGroup group, PopulationCamp home) {
		double pockets = needPerDay(group) * POCKETS;
		double capacity = needPerDay(group) * settings().campStoreDays;
		if (group.food > pockets) {
			double stored = Math.min(group.food - pockets, Math.max(0.0D, capacity - home.food));
			group.food -= stored;
			home.food += stored;
		} else {
			double taken = Math.min(pockets - group.food, home.food);
			group.food += taken;
			home.food -= taken;
		}
		home.supplies += group.supplies;
		group.supplies = 0.0D;
	}

	private void upkeep(PopulationGroup group, PopulationCamp home, double days) {
		double need = upkeepPerDay(group, home) * days;
		double used = Math.min(need, home.supplies);
		home.supplies -= used;
		this.state.book(Flow.WORN, 0.0D, used);
		home.neglect = used + 1.0E-9D < need ? home.neglect + (1.0D - used / need) * days : Math.max(0.0D, home.neglect - 2.0D * days);
	}

	double upkeepPerDay(PopulationGroup group) {
		return settings().campUpkeepPerDay + settings().campUpkeepPerMember * group.size();
	}

	/** Half a camp wears out half as fast. */
	private double upkeepPerDay(PopulationGroup group, PopulationCamp camp) {
		return upkeepPerDay(group) * (camp.plan == null ? 1.0D : Math.max(0.2D, Math.min(1.0D, camp.work)));
	}

	private CrossedNomadConfig.Camps camps() { return this.config.get().camps; }

	/** What may go into building without the rest of the camp falling apart over it. Nobody keeps up a camp for a few nights. */
	double spare(PopulationGroup group, PopulationCamp camp) {
		return Math.max(0.0D, camp.supplies - (camp.siege ? 0.0D : upkeepPerDay(group, camp) * camps().constructionReserveDays));
	}

	/** Sees to it that there is material for the phase that so much work leads into, all of it or none. */
	private boolean stock(PopulationGroup group, PopulationCamp camp, double work) {
		// Whatever has been worked for was there.
		camp.stocked = Math.max(camp.stocked, camp.work);
		if (camp.stocked > work + 1.0E-9D) { return true; }
		double cost = price(camp, work);
		if (cost > spare(group, camp)) { return false; }
		camp.supplies = Math.max(0.0D, camp.supplies - cost);
		this.state.book(Flow.BUILT, 0.0D, cost);
		camp.stocked = camp.phaseEnd(work);
		return true;
	}

	/** Supplies still to be found before the phase after that much work can be begun. */
	private double price(PopulationCamp camp, double work) {
		return enabled() ? Math.max(0.0D, camp.phaseEnd(work) - Math.max(camp.stocked, camp.work)) * camps().constructionSupplies : 0.0D;
	}

	/** Whether that much more could be put up with what lies here. */
	boolean affords(PopulationGroup group, PopulationCamp camp, double work) {
		double stocked = Math.max(camp.stocked, camp.work);
		double wanted = camp.work + work;
		// To the end of a phase and not a splinter further.
		return stocked >= wanted - 1.0E-9D || price(camp, wanted - 1.0E-6D) <= spare(group, camp);
	}

	/** Puts up to {@code work} worth of labour into the camp. Returns how much of it there was material for. */
	double build(PopulationGroup group, PopulationCamp camp, double work) {
		double before = camp.work;
		double goal = before + work;
		while (camp.work < goal - 1.0E-9D && stock(group, camp, camp.work)) { camp.work = Math.min(goal, camp.stocked); }
		return camp.work - before;
	}

	/** What a band takes along from home to put up a camp for a few nights, as far as they can carry it. */
	void takeMaterial(PopulationGroup group, PopulationCamp home, double work) {
		if (!enabled()) { return; }
		double wanted = Math.min(work * camps().constructionSupplies, group.size() * SUPPLIES_PER_HEAD) - group.supplies;
		double taken = Math.max(0.0D, Math.min(wanted, spare(group, home)));
		home.supplies -= taken;
		group.supplies += taken;
	}

	/** They are leaving for good, with as much as they can carry. The rest stays behind for whoever finds it. */
	void pack(PopulationGroup group, PopulationCamp home) {
		if (!enabled()) { return; }
		provision(group);
		double food = Math.min(home.food, Math.max(0.0D, needPerDay(group) * settings().carryDays - group.food));
		double supplies = Math.min(home.supplies, Math.max(0.0D, group.size() * SUPPLIES_PER_HEAD - group.supplies));
		group.food += food;
		group.supplies += supplies;
		home.food -= food;
		home.supplies -= supplies;
	}

	/** Nothing is left of the place, nor of what lay there. */
	void destroyed(PopulationCamp camp) {
		this.state.book(Flow.LOST, camp.food, camp.supplies);
		camp.food = 0.0D;
		camp.supplies = 0.0D;
	}

	// ---------------------------------------------------------------- dividing

	/** {@code leaving} of what were {@code before} heads have gone their own way with their share. */
	void divide(PopulationGroup from, PopulationGroup band, int before) {
		if (from.food < 0.0D) { return; }
		double share = band.size() / (double) Math.max(1, before);
		band.food = from.food * share;
		band.supplies = from.supplies * share;
		band.hunger = from.hunger;
		from.food -= band.food;
		from.supplies -= band.supplies;
	}

	void merge(PopulationGroup into, int size, PopulationGroup from) {
		if (into.food < 0.0D && from.food < 0.0D) { return; }
		provision(from);
		if (into.food < 0.0D) { provision(into); }
		into.food += from.food;
		into.supplies += from.supplies;
		into.hunger = (into.hunger * size + from.hunger * from.size()) / Math.max(1, size + from.size());
		from.food = 0.0D;
		from.supplies = 0.0D;
	}

	// ---------------------------------------------------------------- expeditions

	/** One meal each. The point of going is to come back with more than they left with. */
	void outfit(PopulationGroup party, PopulationGroup home, PopulationCamp camp) {
		if (!enabled()) { return; }
		double wanted = needPerDay(party) * 0.75D;
		if (party.food > wanted) {
			home.food += party.food - wanted;
			party.food = wanted;
		} else {
			double from = Math.min(wanted - party.food, camp.food);
			camp.food -= from;
			party.food += from;
		}
		camp.supplies += party.supplies;
		party.supplies = 0.0D;
	}

	/** What the camp is short of decides whether they hunt and gather food or look for things to use. */
	double foodShare(PopulationGroup home, PopulationCamp camp) {
		double food = daysLeft(home, camp);
		double supplies = camp.supplies / Math.max(0.01D, upkeepPerDay(home, camp));
		// Whoever is building brings back wood and rope whenever they are not hungry.
		return food < LOW_FOOD_DAYS ? 0.95D : supplies < 3.0D || !camp.finished() ? 0.4D : 0.8D;
	}

	/** The work of an outing, done at the place itself. Returns false if there was next to nothing. */
	boolean collect(PopulationGroup party, PopulationGroup home, PopulationCamp camp) {
		if (!enabled()) { return true; }
		double load = settings().partyLoad * party.size();
		double room = Math.max(0.0D, load - party.food - party.supplies);
		double share = camp == null ? 0.8D : foodShare(home, camp);
		double found = take(party, party.x, party.z, room * share, room * (1.0D - share));
		if (found < room * 0.3D) {
			party.barren = patchAt(party.x, party.z);
			return false;
		}
		return true;
	}

	boolean loaded(PopulationGroup party) {
		return !enabled() || party.food() + party.supplies >= settings().partyLoad * party.size() * 0.5D;
	}

	/** They are back. Only now is it the camp's. Returns whether it was worth going. */
	boolean unload(PopulationGroup party, PopulationCamp camp) {
		if (!enabled()) { return true; }
		boolean worthIt = loaded(party);
		if (party.barren != null) {
			camp.barren.put(party.barren, this.state.clock + BARREN_FOR);
			if (camp.barren.size() > 12) { camp.barren.remove(camp.barren.keySet().iterator().next()); }
		}
		camp.food += party.food();
		camp.supplies += party.supplies;
		party.food = 0.0D;
		party.supplies = 0.0D;
		return worthIt;
	}

	/** Whether the last party to go there told them not to bother. */
	boolean knownBarren(PopulationCamp camp, double x, double z) {
		camp.barren.values().removeIf(until -> until < this.state.clock);
		return enabled() && camp.barren.containsKey(patchAt(x, z));
	}

	/** Hungry camps send people out sooner. 1 is as usual. */
	double restlessness(PopulationGroup group, PopulationCamp camp) {
		if (!enabled()) { return 1.0D; }
		double supplies = camp.supplies / Math.max(0.01D, upkeepPerDay(group, camp));
		return Math.max(0.45D, Math.min(1.7D, Math.min(daysLeft(group, camp) / 5.0D, 0.4D + supplies / 6.0D)));
	}

	/** Things put into a real crate, where a player can find them, are no longer theirs. Returns whether there was that much. */
	boolean stash(PopulationCamp camp, double food, double supplies) {
		if (!enabled()) { return true; }
		if (camp.food < food || camp.supplies < supplies) { return false; }
		camp.food -= food;
		camp.supplies -= supplies;
		this.state.book(Flow.STASHED, food, supplies);
		return true;
	}

	// ---------------------------------------------------------------- the books

	/** Null while everything can be accounted for: what they have is what came in less what went out, and so is the land. */
	String audit() {
		for (boolean food : new boolean[] {true, false}) {
			double held = 0.0D;
			for (PopulationGroup group : this.state.groups.values()) { held += food ? group.food() : group.supplies; }
			for (PopulationCamp camp : this.state.camps) { held += food ? camp.food : camp.supplies; }
			double booked = 0.0D;
			for (Flow flow : Flow.values()) { booked += flow.sign * this.state.flow(flow, food); }
			double tolerance = 1.0E-6D * (1.0D + Math.abs(this.state.flow(Flow.GATHERED, food)) + this.state.flow(Flow.BROUGHT, food));
			if (Math.abs(held - booked) > tolerance) { return (food ? "food" : "supplies") + " held " + held + ", accounted for " + booked; }
			double missing = 0.0D;
			for (Patch patch : this.state.land.values()) { missing += food ? patch.food : patch.supplies; }
			double taken = this.state.flow(Flow.GATHERED, food) - this.state.flow(Flow.GROWN, food);
			if (Math.abs(missing - taken) > tolerance) { return (food ? "food" : "supplies") + " missing from the land " + missing + ", taken " + taken; }
			for (PopulationGroup group : this.state.groups.values()) {
				if ((food ? group.food() : group.supplies) < -1.0E-6D) { return "a group owes the world " + (food ? "food" : "supplies"); }
			}
		}
		return null;
	}

	/** The weakest first: whoever has the least standing and the least behind them. */
	static PopulationMember weakest(PopulationGroup group) {
		PopulationMember weakest = null;
		for (PopulationMember member : group.members()) {
			if (weakest == null || member.tier().ordinal() < weakest.tier().ordinal()
					|| member.tier() == weakest.tier() && member.experience() < weakest.experience()) { weakest = member; }
		}
		return weakest;
	}

	/** Those who leave a starving band: the lower half of it, never its leader. */
	static List<PopulationMember> deserters(PopulationGroup group, int count) {
		List<PopulationMember> list = new ArrayList<>(group.members());
		list.remove(group.leader());
		list.sort(java.util.Comparator.comparingInt((PopulationMember member) -> member.tier().ordinal()).thenComparingDouble(PopulationMember::experience));
		return new ArrayList<>(list.subList(0, Math.min(count, list.size())));
	}
}
