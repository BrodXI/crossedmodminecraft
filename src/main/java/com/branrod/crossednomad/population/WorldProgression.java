package com.branrod.crossednomad.population;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Supplier;

import com.branrod.crossednomad.config.CrossedNomadConfig;
import com.branrod.crossednomad.entity.CrossedArchetype;
import com.branrod.crossednomad.population.PopulationState.Metric;

/**
 * How the world grows up. Age decides two things only: what kind of people newcomers are, and how many of those already
 * there can have hardened by now. Nobody is added because of it, and there is no day on which anything jumps.
 */
final class WorldProgression {
	/** Of everybody, at most this share per day becomes something worse. */
	private static final double HARDENING_PER_DAY = 0.02D;
	private static final double FIRST_PACK_SHARE = 0.06D;

	private final PopulationState state;
	private final Supplier<CrossedNomadConfig> config;

	WorldProgression(PopulationState state, Supplier<CrossedNomadConfig> config) {
		this.state = state;
		this.config = config;
	}

	private CrossedNomadConfig.Progression settings() { return this.config.get().progression; }

	/** Age in days, as the game counts it. */
	double age() { return this.state.clock / (double) PopulationEngine.DAY + settings().worldAgeOffsetDays; }

	/** 0 in a new world, 1 in one that has seen everything. Flat at both ends. */
	double maturity() { return maturity(settings(), age()); }

	static double maturity(CrossedNomadConfig.Progression settings, double age) {
		if (!settings.progressionEnabled) { return 1.0D; }
		double start = settings.earlyDays * 0.5D;
		double t = Math.max(0.0D, Math.min(1.0D, (age - start) / (settings.matureDays - start)));
		return t * t * (3.0D - 2.0D * t);
	}

	double packTarget() { return FIRST_PACK_SHARE + Math.max(0.0D, settings().maturePackShare - FIRST_PACK_SHARE) * maturity(); }
	double hunterTarget() { return settings().matureHunterShare * maturity(); }

	/** Called now and then with the time since the last call. The longest-lived go first, a few at a time. */
	void harden(double days) {
		if (!settings().progressionEnabled || !settings().hardeningEnabled) { return; }
		int all = 0;
		int pack = 0;
		int hunters = 0;
		List<PopulationMember> scattered = new ArrayList<>();
		List<PopulationMember> tough = new ArrayList<>();
		for (PopulationGroup group : this.state.groups.values()) {
			boolean free = !group.physical() && group.raidId == null && group.warning == null && group.hunger < 1.0D && !group.objective.visits();
			for (PopulationMember member : group.members()) {
				all++;
				if (member.tier() == CrossedArchetype.PACK) {
					pack++;
					if (free && member.experience() >= settings().daysToHunter) { tough.add(member); }
				} else if (member.tier() == CrossedArchetype.HUNTER) {
					hunters++;
				} else if (free && member.tier() == CrossedArchetype.SCATTERED && member.experience() >= settings().daysToPack) {
					scattered.add(member);
				}
			}
		}
		this.state.hardeningOwed = Math.min(this.state.hardeningOwed + all * HARDENING_PER_DAY * days, 1.0D + all * HARDENING_PER_DAY);
		Comparator<PopulationMember> longest = Comparator.comparingDouble(PopulationMember::experience).reversed();
		scattered.sort(longest);
		tough.sort(longest);
		int moreHunters = (int) Math.min(tough.size(), hunterTarget() * all - hunters);
		for (int i = 0; i < moreHunters && this.state.hardeningOwed >= 1.0D; i++, this.state.hardeningOwed--, pack--) { become(tough.get(i), CrossedArchetype.HUNTER, Metric.HARDENED_HUNTER); }
		int morePack = (int) Math.min(scattered.size(), packTarget() * all - pack);
		for (int i = 0; i < morePack && this.state.hardeningOwed >= 1.0D; i++, this.state.hardeningOwed--) { become(scattered.get(i), CrossedArchetype.PACK, Metric.HARDENED_PACK); }
	}

	private void become(PopulationMember member, CrossedArchetype next, Metric metric) {
		PopulationGroup group = this.state.groupOf(member.id());
		member.harden(next);
		group.assignSquad(member);
		this.state.count(metric);
	}
}
