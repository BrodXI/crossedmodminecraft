package com.branrod.crossednomad.population;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.TreeMap;
import java.util.stream.IntStream;

import com.branrod.crossednomad.population.PopulationState.Flow;
import com.branrod.crossednomad.population.PopulationState.Metric;
import com.branrod.crossednomad.population.SurvivalSimulation.Survivor;

/**
 * Compares worlds with each of the survival systems alone, with all of them and with none, on the same seeds. It runs the
 * shipped engine through {@link SurvivalSimulation}; only the survivor is modelled. This is an accelerated simulation, not
 * gameplay: no chunk, entity or block is involved.
 *
 * <pre>java -cp &lt;test classpath&gt; com.branrod.crossednomad.population.EcosystemSimulation &lt;mode&gt; &lt;seeds&gt; &lt;days&gt; &lt;style&gt;</pre>
 */
final class EcosystemSimulation {
	enum Mode {
		BEFORE, ECONOMY, PROGRESSION, CREWS, ALL;

		void apply(com.branrod.crossednomad.config.CrossedNomadConfig config) {
			if (this == ALL) { return; }
			SurvivalSimulation.legacy(config);
			switch (this) {
				case ECONOMY -> config.economy.economyEnabled = true;
				case PROGRESSION -> config.progression.progressionEnabled = true;
				case CREWS -> config.namedCrews.rareCrewsEnabled = true;
				default -> { }
			}
		}
	}

	/** One world on one day. */
	record Sample(int population, int groups, int[] tiers, int large, int camps, double hungry, int crews, int encounters, double land) {
		static Sample of(SurvivalSimulation world) {
			PopulationState state = world.state;
			int[] tiers = new int[4];
			int large = 0;
			int hungry = 0;
			for (PopulationGroup group : state.groups()) {
				for (PopulationMember member : group.members()) { tiers[member.tier().ordinal()]++; }
				if (group.size() >= 10) { large++; }
				if (group.hunger() > 0.25D) { hungry++; }
			}
			int camps = (int) state.camps().stream().filter(camp -> !camp.abandoned()).count();
			int crews = (int) state.groups().stream().filter(group -> group.crew() && group.parent() == null).count();
			double missing = state.land.values().stream().mapToDouble(patch -> patch.food).sum();
			return new Sample(state.population(), state.groups().size(), tiers, large, camps, hungry / (double) Math.max(1, state.groups().size()), crews,
					state.metric(Metric.ENCOUNTER_INCIDENTAL) + state.metric(Metric.ENCOUNTER_PACK_ATTACK) + state.metric(Metric.ENCOUNTER_SCOUT), missing);
		}
	}

	record World(SurvivalSimulation simulation, SurvivalSimulation.Result result, TreeMap<Long, Sample> days) {
	}

	/** Settings to try, as {@code economy.landFood=20} after the other arguments. */
	private static final java.util.Map<String, String> OVERRIDES = new java.util.LinkedHashMap<>();

	private static void set(Object config, String path, String value) {
		try {
			String[] parts = path.split("\\.");
			Object section = config.getClass().getField(parts[0]).get(config);
			java.lang.reflect.Field field = section.getClass().getField(parts[1]);
			if (field.getType() == boolean.class) { field.setBoolean(section, Boolean.parseBoolean(value)); }
			else if (field.getType() == int.class) { field.setInt(section, Integer.parseInt(value)); }
			else { field.setDouble(section, Double.parseDouble(value)); }
		} catch (ReflectiveOperationException exception) {
			throw new IllegalArgumentException("no such setting: " + path, exception);
		}
	}

	private EcosystemSimulation() {
	}

	static World run(Mode mode, long seed, Survivor style, int days) {
		SurvivalSimulation simulation = new SurvivalSimulation(seed, style);
		mode.apply(simulation.config);
		OVERRIDES.forEach((path, value) -> set(simulation.config, path, value));
		TreeMap<Long, Sample> samples = new TreeMap<>();
		simulation.daily = day -> samples.put(day, Sample.of(simulation));
		SurvivalSimulation.Result result = simulation.run(days);
		samples.put((long) days, Sample.of(simulation));
		return new World(simulation, result, samples);
	}

	static List<World> play(Mode mode, int seeds, Survivor style, int days) {
		return IntStream.rangeClosed(1, seeds).parallel().mapToObj(seed -> run(mode, seed, style, days)).toList();
	}

	static double mean(List<World> worlds, Metric metric) {
		return worlds.stream().mapToInt(world -> world.simulation().state.metric(metric)).average().orElse(0.0D);
	}

	private static double flow(List<World> worlds, Flow flow, boolean food) {
		return worlds.stream().mapToDouble(world -> world.simulation().state.flow(flow, food)).average().orElse(0.0D);
	}

	public static void main(String[] args) {
		Locale.setDefault(Locale.ROOT);
		Mode mode = args.length > 0 ? Mode.valueOf(args[0].toUpperCase(Locale.ROOT)) : Mode.ALL;
		int seeds = args.length > 1 ? Integer.parseInt(args[1]) : 16;
		int days = args.length > 2 ? Integer.parseInt(args[2]) : 100;
		Survivor style = args.length > 3 ? Survivor.valueOf(args[3].toUpperCase(Locale.ROOT)) : Survivor.ORDINARY;
		for (int i = 4; i < args.length; i++) { OVERRIDES.put(args[i].split("=")[0], args[i].split("=")[1]); }
		List<World> worlds = play(mode, seeds, style, days);
		System.out.printf("== %s, %s, %d matched seeds, %d days%n", mode, style, seeds, days);
		System.out.printf("%4s %6s %6s %5s %5s | %5s %5s %5s %5s | %5s %6s %5s %7s%n", "day", "heads", "groups", "size", "10+", "T1%", "T2%", "T3%", "T4%", "camps", "hungry", "crews", "enc/day");
		double[] before = new double[2];
		for (long day : new long[] {0, 1, 5, 10, 15, 20, 30, 40, 50, 60, 70, 80, 90, 100}) {
			if (day > days) { break; }
			List<Sample> samples = new ArrayList<>();
			for (World world : worlds) { samples.add(world.days().get(day)); }
			double heads = samples.stream().mapToInt(Sample::population).average().orElse(0.0D);
			double groups = samples.stream().mapToInt(Sample::groups).average().orElse(0.0D);
			double[] tiers = new double[4];
			for (Sample sample : samples) { for (int i = 0; i < 4; i++) { tiers[i] += 100.0D * sample.tiers()[i] / Math.max(1, sample.population()) / samples.size(); } }
			double met = samples.stream().mapToInt(Sample::encounters).average().orElse(0.0D);
			System.out.printf("%4d %6.0f %6.0f %5.1f %5.1f | %5.1f %5.1f %5.1f %5.2f | %5.1f %5.0f%% %5.2f %7.2f%n", day, heads, groups, heads / Math.max(1.0D, groups),
					samples.stream().mapToInt(Sample::large).average().orElse(0.0D), tiers[0], tiers[1], tiers[2], tiers[3],
					samples.stream().mapToInt(Sample::camps).average().orElse(0.0D), 100.0D * samples.stream().mapToDouble(Sample::hungry).average().orElse(0.0D),
					samples.stream().mapToInt(Sample::crews).average().orElse(0.0D), day == 0L ? 0.0D : (met - before[0]) / Math.max(1.0D, day - before[1]));
			before[0] = met;
			before[1] = day;
		}
		StringBuilder met = new StringBuilder("met, led by T1/T2/T3/T4 per ten days:");
		for (int decade = 0; decade * 10 < days; decade++) {
			int[] sum = new int[4];
			for (World world : worlds) { for (int i = 0; i < 4; i++) { sum[i] += world.simulation().metByTier[decade][i]; } }
			met.append(' ').append(Arrays.toString(sum));
		}
		System.out.println(met);
		System.out.printf("raids: launched %.2f (max %d) engaged %.2f repelled %.2f succeeded %.2f nobody found %.2f | worlds without %d of %d | bases found %.2f, survivor deaths %.2f, peak heads %d%n",
				mean(worlds, Metric.RAIDS_LAUNCHED), worlds.stream().mapToInt(world -> world.simulation().state.metric(Metric.RAIDS_LAUNCHED)).max().orElse(0), mean(worlds, Metric.RAIDS_ENGAGED),
				mean(worlds, Metric.RAIDS_REPELLED), mean(worlds, Metric.RAIDS_SUCCEEDED), mean(worlds, Metric.RAIDS_NOBODY_FOUND),
				worlds.stream().filter(world -> world.simulation().state.metric(Metric.RAIDS_LAUNCHED) == 0).count(), seeds, mean(worlds, Metric.BASES_DISCOVERED),
				worlds.stream().mapToInt(world -> world.result().playerDeaths()).average().orElse(0.0D), worlds.stream().mapToInt(world -> world.result().peakPopulation()).max().orElse(0));
		double sent = Math.max(1.0D, mean(worlds, Metric.PARTIES_SENT));
		System.out.printf("expeditions: sent %.1f returned %.1f (%.0f%%) worth it %.0f%% lost %.2f | starved %.1f splits %.1f hunger moves %.1f | camps pitched %.1f left hungry %.1f fallen apart %.1f%n",
				sent, mean(worlds, Metric.PARTIES_RETURNED), 100.0D * mean(worlds, Metric.PARTIES_RETURNED) / sent,
				100.0D * (mean(worlds, Metric.PARTIES_RETURNED) - mean(worlds, Metric.PARTIES_EMPTY)) / Math.max(1.0D, mean(worlds, Metric.PARTIES_RETURNED)), mean(worlds, Metric.PARTIES_LOST),
				mean(worlds, Metric.STARVED), mean(worlds, Metric.HUNGER_SPLITS), mean(worlds, Metric.HUNGER_MOVES), mean(worlds, Metric.CAMPS_PITCHED), mean(worlds, Metric.CAMPS_LEFT_HUNGRY), mean(worlds, Metric.CAMPS_FAILED));
		for (boolean food : new boolean[] {true, false}) {
			System.out.printf("%s: brought %.0f gathered %.0f plundered %.0f = eaten %.0f worn %.0f lost %.0f stashed %.0f + held; land regrew %.0f%n", food ? "food" : "supplies",
					flow(worlds, Flow.BROUGHT, food), flow(worlds, Flow.GATHERED, food), flow(worlds, Flow.PLUNDERED, food), flow(worlds, Flow.EATEN, food), flow(worlds, Flow.WORN, food), flow(worlds, Flow.LOST, food),
					flow(worlds, Flow.STASHED, food), flow(worlds, Flow.GROWN, food));
		}
		System.out.printf("hardened: to pack %.1f to hunter %.1f | replenished %.1f deaths %.1f%n", mean(worlds, Metric.HARDENED_PACK), mean(worlds, Metric.HARDENED_HUNTER),
				mean(worlds, Metric.REPLENISHED), mean(worlds, Metric.DEATHS));
		System.out.printf("crews: founded %.2f eliminated %.2f disbanded %.2f successions %.2f recruits %.2f casualties %.2f splinters %.2f | leads found %.2f followed %.2f lost %.2f regained %.2f%n",
				mean(worlds, Metric.CREWS_FOUNDED), mean(worlds, Metric.CREWS_ELIMINATED), mean(worlds, Metric.CREWS_DISBANDED), mean(worlds, Metric.CREW_SUCCESSIONS), mean(worlds, Metric.CREW_RECRUITS),
				mean(worlds, Metric.CREW_CASUALTIES), mean(worlds, Metric.CREW_SPLINTERS), mean(worlds, Metric.LEADS_FOUND), mean(worlds, Metric.LEADS_FOLLOWED), mean(worlds, Metric.TRAILS_LOST), mean(worlds, Metric.TRAILS_REGAINED));
		for (World world : worlds) {
			for (NamedCrew crew : world.simulation().state.crews()) {
				long end = crew.ended() < 0L ? world.simulation().state.clock() : crew.ended();
				if (mode != Mode.CREWS && mode != Mode.ALL || crew.founded() < PopulationEngine.DAY) { continue; }
				System.out.printf("  %-22s %-9s founded day %3d lived %3d days %-10s riding %2d (most %2d) recruited %2d lost %2d leaders %d raids %d searches %d trails lost %d regained %d%n", crew.name(), crew.temper(),
						crew.founded() / PopulationEngine.DAY, (end - crew.founded()) / PopulationEngine.DAY, crew.status(), crew.riding(), crew.largest(), crew.recruited(), crew.casualties(), crew.reigns().size(),
						crew.raids(), crew.searches(), crew.trailsLost(), crew.trailsRegained());
			}
		}
		System.out.printf("cost: %.0f us per step of 100 ticks%n", worlds.stream().mapToLong(world -> world.result().nanosPerStep()).average().orElse(0.0D) / 1000.0D);
	}
}
