package com.branrod.crossednomad.population;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Consumer;
import java.util.function.ToDoubleFunction;
import java.util.stream.IntStream;

import com.branrod.crossednomad.config.CrossedNomadConfig;
import com.branrod.crossednomad.population.PopulationState.Metric;
import com.branrod.crossednomad.population.SurvivalSimulation.Survivor;
import com.branrod.crossednomad.settlement.Settlement;

/**
 * How many encampments there are, what a survivor sees of them, and what they change about everything else. The shipped
 * engine and a modelled survivor, no blocks: an accelerated simulation, not gameplay.
 *
 * <pre>java -cp &lt;test classpath&gt; com.branrod.crossednomad.population.EncampmentSimulation &lt;seeds&gt; &lt;days&gt; &lt;style&gt; [camps.encampmentsEnabled=false ...]</pre>
 */
final class EncampmentSimulation {
	private static final double IN_SIGHT = 96.0D;

	/** One world on one day. {@code land} is in squares of 1000 blocks. */
	record Sample(double land, int population, int groups, int simple, int stopping, int home, int deserted, int bases, int moving, int hungry, int encounters, int seen, int seenDeserted) {
	}

	record World(SurvivalSimulation simulation, SurvivalSimulation.Result result, TreeMap<Long, Sample> days) {
		int metric(Metric metric) { return this.simulation.state.metric(metric); }
	}

	private EncampmentSimulation() {
	}

	static World run(long seed, int days, Survivor style, Consumer<CrossedNomadConfig> settings) {
		SurvivalSimulation simulation = new SurvivalSimulation(seed, style);
		settings.accept(simulation.config);
		simulation.config.validate();
		Set<PopulationCamp> known = Collections.newSetFromMap(new IdentityHashMap<>());
		int[] seen = new int[2];
		simulation.often = () -> {
			for (PopulationCamp camp : simulation.state.camps) {
				if (!camp.built && camp.distanceSquared(simulation.playerX, simulation.playerZ) < 160.0D * 160.0D) { camp.built = true; }
				if (camp.siege || !encampment(camp) || camp.distanceSquared(simulation.playerX, simulation.playerZ) > IN_SIGHT * IN_SIGHT || !known.add(camp)) { continue; }
				seen[camp.abandoned ? 1 : 0]++;
			}
		};
		TreeMap<Long, Sample> samples = new TreeMap<>();
		simulation.daily = day -> samples.put(day, sample(simulation, seen));
		SurvivalSimulation.Result result = simulation.run(days);
		samples.put((long) days, sample(simulation, seen));
		return new World(simulation, result, samples);
	}

	private static boolean encampment(PopulationCamp camp) { return com.branrod.crossednomad.settlement.EncampmentStay.built(camp.plan); }

	private static Sample sample(SurvivalSimulation world, int[] seen) {
		PopulationState state = world.state;
		int simple = 0;
		int stopping = 0;
		int home = 0;
		int moving = 0;
		int hungry = 0;
		for (PopulationGroup group : state.groups()) {
			if (group.objective().travels() && group.objective() != GroupObjective.OCCUPY) { moving++; }
			if (group.hunger() > 0.25D) { hungry++; }
			if (group.settlement() != Settlement.ENCAMPMENT || group.foraging()) { continue; }
			simple++;
			PopulationCamp camp = world.engine.campOf(group);
			if (camp == null || !encampment(camp)) { continue; }
			stopping++;
			if (world.engine.athome(group, camp)) { home++; }
		}
		int deserted = (int) state.camps().stream().filter(camp -> encampment(camp) && camp.abandoned).count();
		int bases = (int) state.camps().stream().filter(camp -> !encampment(camp) && !camp.abandoned && !camp.siege).count();
		return new Sample(state.regions.size() * 0.512D * 0.512D, state.population(), state.groups().size(), simple, stopping, home, deserted, bases, moving, hungry,
				state.metric(Metric.ENCOUNTER_INCIDENTAL) + state.metric(Metric.ENCOUNTER_PACK_ATTACK) + state.metric(Metric.ENCOUNTER_SCOUT), seen[0], seen[1]);
	}

	static List<World> play(int seeds, int days, Survivor style, Consumer<CrossedNomadConfig> settings) {
		return IntStream.rangeClosed(1, seeds).parallel().mapToObj(seed -> run(seed, days, style, settings)).toList();
	}

	static double mean(List<World> worlds, ToDoubleFunction<World> value) { return worlds.stream().mapToDouble(value).average().orElse(0.0D); }

	private static double on(List<World> worlds, long day, ToDoubleFunction<Sample> value) { return mean(worlds, world -> value.applyAsDouble(world.days().get(day))); }

	public static void main(String[] args) {
		Locale.setDefault(Locale.ROOT);
		int seeds = args.length > 0 ? Integer.parseInt(args[0]) : 32;
		int days = args.length > 1 ? Integer.parseInt(args[1]) : 100;
		Survivor style = args.length > 2 ? Survivor.valueOf(args[2].toUpperCase(Locale.ROOT)) : Survivor.ORDINARY;
		List<World> worlds = play(seeds, days, style, config -> {
			for (int i = 3; i < args.length; i++) { EcosystemSimulation.set(config, args[i].split("=")[0], args[i].split("=")[1]); }
		});
		System.out.printf("== %s, %d seeds, %d days %s%n", style, seeds, days, List.of(args).subList(Math.min(3, args.length), args.length));
		System.out.printf("%4s %6s %6s | %6s %6s %7s | %9s %9s %9s | %6s %6s | %7s %7s %7s%n", "day", "heads", "groups", "simple", "stop%", "at fire", "lived/km2", "empty/km2", "bases/km2", "move%", "hungr%", "enc/day", "seen/d", "empty/d");
		double[] before = new double[4];
		for (long day : new long[] {1, 3, 5, 10, 20, 30, 50, 70, 100}) {
			if (day > days) { break; }
			double met = on(worlds, day, Sample::encounters);
			double seen = on(worlds, day, Sample::seen);
			double empty = on(worlds, day, Sample::seenDeserted);
			double since = day - before[0];
			System.out.printf("%4d %6.0f %6.0f | %6.0f %5.0f%% %6.0f%% | %9.2f %9.2f %9.2f | %5.0f%% %5.0f%% | %7.2f %7.2f %7.2f%n", day, on(worlds, day, Sample::population), on(worlds, day, Sample::groups), on(worlds, day, Sample::simple),
					100.0D * on(worlds, day, one -> one.stopping() / (double) Math.max(1, one.simple())), 100.0D * on(worlds, day, one -> one.home() / (double) Math.max(1, one.stopping())),
					on(worlds, day, one -> one.stopping() / one.land()), on(worlds, day, one -> one.deserted() / one.land()), on(worlds, day, one -> one.bases() / one.land()),
					100.0D * on(worlds, day, one -> one.moving() / (double) Math.max(1, one.groups())), 100.0D * on(worlds, day, one -> one.hungry() / (double) Math.max(1, one.groups())),
					(met - before[1]) / since, (seen - before[2]) / since, (empty - before[3]) / since);
			before = new double[] {day, met, seen, empty};
		}
		double[] each = worlds.stream().mapToDouble(world -> world.result().encounters() / (double) days).sorted().toArray();
		double met = mean(worlds, world -> world.result().encounters() / (double) days);
		double error = Math.sqrt(java.util.Arrays.stream(each).map(one -> (one - met) * (one - met)).sum() / Math.max(1, each.length - 1) / each.length);
		System.out.printf("encounters a day %.3f +- %.3f | raids %.2f, bases found %.2f, warnings %.2f | starved %.1f, hunger moves %.0f, splits %.1f | replenished %.0f, deaths %.0f, survivor deaths %.2f%n", met, error,
				mean(worlds, world -> world.metric(Metric.RAIDS_LAUNCHED)), mean(worlds, world -> world.metric(Metric.BASES_DISCOVERED)), mean(worlds, world -> world.metric(Metric.WARNINGS_BEGUN)),
				mean(worlds, world -> world.metric(Metric.STARVED)), mean(worlds, world -> world.metric(Metric.HUNGER_MOVES)), mean(worlds, world -> world.metric(Metric.HUNGER_SPLITS)),
				mean(worlds, world -> world.metric(Metric.REPLENISHED)), mean(worlds, world -> world.metric(Metric.DEATHS)), mean(worlds, world -> world.result().playerDeaths()));
		System.out.printf("villages fallen %.2f, crews founded %.2f, parties %.0f, camps pitched %.0f, most camps at once %d, engine %.0f us a step%n", mean(worlds, world -> world.metric(Metric.VILLAGES_FALLEN)),
				mean(worlds, world -> world.metric(Metric.CREWS_FOUNDED)), mean(worlds, world -> world.metric(Metric.PARTIES_SENT)), mean(worlds, world -> world.metric(Metric.CAMPS_PITCHED)),
				worlds.stream().mapToInt(world -> world.simulation().state.camps.size()).max().orElse(0), mean(worlds, world -> world.result().nanosPerStep()) / 1000.0D);
		List<Double> spread = new ArrayList<>();
		for (World world : worlds) { spread.add(world.days().lastEntry().getValue().stopping() / world.days().lastEntry().getValue().land()); }
		Collections.sort(spread);
		System.out.printf("lived in on the last day, per square of 1000 blocks: least %.2f, middle %.2f, most %.2f%n", spread.get(0), spread.get(spread.size() / 2), spread.get(spread.size() - 1));
	}
}
