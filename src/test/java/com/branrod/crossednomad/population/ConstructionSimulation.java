package com.branrod.crossednomad.population;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.IntStream;

import com.branrod.crossednomad.population.PopulationState.Flow;
import com.branrod.crossednomad.population.PopulationState.Metric;
import com.branrod.crossednomad.population.SurvivalSimulation.Survivor;

/**
 * How finished the camps are that a survivor comes across for the first time. The shipped engine, a modelled survivor, no
 * blocks: an accelerated simulation, not gameplay.
 *
 * <pre>java -cp &lt;test classpath&gt; com.branrod.crossednomad.population.ConstructionSimulation &lt;seeds&gt; &lt;days&gt; &lt;style&gt; [camps.constructionDays=4 ...]</pre>
 */
final class ConstructionSimulation {
	private static final double IN_SIGHT = 128.0D;

	/** @param progress of the camp when it first came into sight */
	record Encounter(long day, double progress, boolean finished, boolean siege, boolean deserted) {
	}

	record World(SurvivalSimulation simulation, SurvivalSimulation.Result result, List<Encounter> met, double finishedShare) {
	}

	private ConstructionSimulation() {
	}

	static World run(long seed, int days, Survivor style, java.util.function.Consumer<com.branrod.crossednomad.config.CrossedNomadConfig> settings) {
		SurvivalSimulation simulation = new SurvivalSimulation(seed, style);
		settings.accept(simulation.config);
		simulation.config.validate();
		List<Encounter> met = new ArrayList<>();
		Set<PopulationCamp> known = Collections.newSetFromMap(new IdentityHashMap<>());
		double[] share = new double[2];
		simulation.often = () -> {
			for (PopulationCamp camp : simulation.state.camps) {
				if (camp.distanceSquared(simulation.playerX, simulation.playerZ) > IN_SIGHT * IN_SIGHT || !known.add(camp)) { continue; }
				// What the live side would do as soon as the land is loaded.
				camp.built = true;
				met.add(new Encounter(simulation.state.clock() / PopulationEngine.DAY, camp.progress(), camp.finished(), camp.siege, camp.abandoned));
			}
		};
		simulation.daily = day -> {
			for (PopulationCamp camp : simulation.state.camps) {
				if (camp.abandoned || camp.siege) { continue; }
				share[0]++;
				if (camp.finished()) { share[1]++; }
			}
		};
		SurvivalSimulation.Result result = simulation.run(days);
		return new World(simulation, result, met, share[1] / Math.max(1.0D, share[0]));
	}

	static List<World> play(int seeds, int days, Survivor style, java.util.function.Consumer<com.branrod.crossednomad.config.CrossedNomadConfig> settings) {
		return IntStream.rangeClosed(1, seeds).parallel().mapToObj(seed -> run(seed, days, style, settings)).toList();
	}

	/** Of the camps somebody lives in, how many were finished when they were first seen. */
	static double established(List<World> worlds) {
		return worlds.stream().flatMap(world -> world.met().stream()).filter(met -> !met.deserted()).mapToDouble(met -> met.finished() ? 1.0D : 0.0D).average().orElse(Double.NaN);
	}

	private static double mean(List<World> worlds, java.util.function.ToDoubleFunction<World> value) { return worlds.stream().mapToDouble(value).average().orElse(0.0D); }

	public static void main(String[] args) {
		Locale.setDefault(Locale.ROOT);
		int seeds = args.length > 0 ? Integer.parseInt(args[0]) : 16;
		int days = args.length > 1 ? Integer.parseInt(args[1]) : 100;
		Survivor style = args.length > 2 ? Survivor.valueOf(args[2].toUpperCase(Locale.ROOT)) : Survivor.EXPOSED;
		List<World> worlds = play(seeds, days, style, config -> {
			for (int i = 3; i < args.length; i++) { EcosystemSimulation.set(config, args[i].split("=")[0], args[i].split("=")[1]); }
		});
		List<Encounter> met = worlds.stream().flatMap(world -> world.met().stream()).toList();
		List<Encounter> lived = met.stream().filter(one -> !one.deserted()).toList();
		int[] tenths = new int[11];
		for (Encounter one : lived) { tenths[one.finished() ? 10 : (int) Math.min(9.0D, one.progress() * 10.0D)]++; }
		System.out.printf("%s, %d seeds, %d days: first seen %d lived in (%d before an attack), %d deserted | finished %.1f%% | progress by tenths, last is finished %s%n", style, seeds, days, lived.size(),
				lived.stream().filter(Encounter::siege).count(), met.size() - lived.size(), 100.0D * established(worlds), java.util.Arrays.toString(tenths));
		for (int from = 0; from < days; from += 25) {
			int start = from;
			List<Encounter> then = lived.stream().filter(one -> one.day() >= start && one.day() < start + 25).toList();
			System.out.printf("  day %d to %d: %d seen, %.0f%% finished%n", from, from + 25, then.size(), 100.0D * then.stream().mapToInt(one -> one.finished() ? 1 : 0).average().orElse(0.0D));
		}
		System.out.printf("all homes on any day finished %.1f%% | pitched %.1f finished %.1f extended %.1f fallen apart %.1f left hungry %.1f%n", 100.0D * mean(worlds, World::finishedShare),
				mean(worlds, world -> world.simulation().state.metric(Metric.CAMPS_PITCHED)), mean(worlds, world -> world.simulation().state.metric(Metric.CAMPS_FINISHED)),
				mean(worlds, world -> world.simulation().state.metric(Metric.CAMPS_EXTENDED)), mean(worlds, world -> world.simulation().state.metric(Metric.CAMPS_FAILED)),
				mean(worlds, world -> world.simulation().state.metric(Metric.CAMPS_LEFT_HUNGRY)));
		System.out.printf("supplies: gathered %.0f brought %.0f worn %.0f built %.0f lost %.0f | heads %.0f, starved %.1f, raids %.2f, engine %.0f us a step%n",
				mean(worlds, world -> world.simulation().state.flow(Flow.GATHERED, false)), mean(worlds, world -> world.simulation().state.flow(Flow.BROUGHT, false)),
				mean(worlds, world -> world.simulation().state.flow(Flow.WORN, false)), mean(worlds, world -> world.simulation().state.flow(Flow.BUILT, false)),
				mean(worlds, world -> world.simulation().state.flow(Flow.LOST, false)), mean(worlds, world -> world.simulation().state.population()),
				mean(worlds, world -> world.simulation().state.metric(Metric.STARVED)), mean(worlds, world -> world.simulation().state.metric(Metric.RAIDS_LAUNCHED)),
				mean(worlds, world -> world.result().nanosPerStep()) / 1000.0D);
	}
}
