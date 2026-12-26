package com.branrod.crossednomad.population;

import java.util.List;
import java.util.stream.IntStream;

import com.branrod.crossednomad.population.PopulationState.Metric;

/** Plays the same worlds with and without watchers: {@code WatchBalance [seeds] [first seed] [style] [on|off]}. */
final class WatchBalance {
	private WatchBalance() {
	}

	record Life(SurvivalSimulation world, PopulationState state) {
		int count(Metric metric) { return this.state.metric(metric); }
	}

	static List<Life> play(SurvivalSimulation.Survivor style, int first, int seeds, boolean watching) {
		return IntStream.range(first, first + seeds).parallel().mapToObj(seed -> {
			SurvivalSimulation world = new SurvivalSimulation(seed, style);
			world.config.watching.watchingEnabled = watching;
			if (!watching) { world.config.watching.hunterSilentChance = world.config.watching.namedSilentChance = 0.0D; }
			world.config.raids.silentGlimpseTrust = Double.parseDouble(System.getProperty("trust", Double.toString(world.config.raids.silentGlimpseTrust)));
			world.config.camps.campsEnabled = !Boolean.getBoolean("nocamps");
			world.config.heat.heatEnabled = !Boolean.getBoolean("noheat");
			world.config.heat.resolveBonus = Double.parseDouble(System.getProperty("bonus", Double.toString(world.config.heat.resolveBonus)));
			world.run(100);
			return new Life(world, world.state);
		}).toList();
	}

	static double mean(List<Life> lives, java.util.function.ToDoubleFunction<Life> value) {
		return lives.stream().mapToDouble(value).average().orElse(0.0D);
	}

	public static void main(String[] args) {
		int seeds = args.length > 0 ? Integer.parseInt(args[0]) : 24;
		int first = args.length > 1 ? Integer.parseInt(args[1]) : 1;
		System.out.printf("%-11s %-6s %6s %6s %6s %6s %6s %6s | %6s %6s %6s %6s %6s | %6s %6s %6s %6s%n", "style", "watch", "found", "any%", "witn", "away%", "watchs",
				"visits", "signs", "any%", "most", "gap", "oldhom", "warned", "raids", "±se", "engage");
		for (SurvivalSimulation.Survivor style : SurvivalSimulation.Survivor.values()) {
			if (args.length > 2 && !args[2].equals("all") && !args[2].equals(style.name())) { continue; }
			for (boolean watching : new boolean[] {false, true}) {
				if (args.length > 3 && watching != args[3].equals("on")) { continue; }
				List<Life> lives = play(style, first, seeds, watching);
				List<Double> gaps = lives.stream().flatMap(life -> IntStream.range(1, life.world().signs.size())
						.mapToObj(i -> (life.world().signs.get(i) - life.world().signs.get(i - 1)) / 24000.0D)).sorted().toList();
				double raids = mean(lives, life -> life.count(Metric.RAIDS_LAUNCHED));
				double spread = Math.sqrt(mean(lives, life -> Math.pow(life.count(Metric.RAIDS_LAUNCHED) - raids, 2)) / seeds);
				double witnesses = mean(lives, life -> life.world().witnesses);
				System.out.printf("%-11s %-6s %6.2f %5.0f%% %6.2f %5.0f%% %6.2f %6.2f | %6.2f %5.0f%% %6d %6s %6.2f | %6.2f %6.2f %6.2f %6.2f%n", style, watching ? "on" : "off",
						mean(lives, life -> life.count(Metric.BASES_DISCOVERED)),
						100.0D * mean(lives, life -> life.count(Metric.BASES_DISCOVERED) > 0 ? 1 : 0), witnesses,
						100.0D * mean(lives, life -> life.world().witnessesAway) / Math.max(1.0E-9D, witnesses),
						mean(lives, life -> life.count(Metric.WATCHES_BEGUN)), mean(lives, life -> life.count(Metric.WATCH_VISITS)),
						mean(lives, life -> life.count(Metric.WATCH_SIGNS)), 100.0D * mean(lives, life -> life.world().signs.isEmpty() ? 0 : 1),
						lives.stream().mapToInt(life -> life.world().signs.size()).max().orElse(0),
						gaps.isEmpty() ? "-" : String.format("%.1f", gaps.get(gaps.size() / 2)), mean(lives, life -> life.world().signsAtOldHome),
						mean(lives, life -> life.count(Metric.WARNINGS_BEGUN)), raids, spread, mean(lives, life -> life.count(Metric.RAIDS_ENGAGED)));
				System.out.printf("            raids survived %.2f won by them %.2f takeovers %.2f heat at the end %.2f kills %.0f, crossed left %.0f%n",
						mean(lives, life -> life.count(Metric.RAIDS_REPELLED)), mean(lives, life -> life.count(Metric.RAIDS_SUCCEEDED)),
						mean(lives, life -> life.count(Metric.TAKEOVERS)), mean(lives, life -> life.world().heat()),
						mean(lives, life -> life.count(Metric.DEATHS)), mean(lives, life -> life.state().population()));
				System.out.println("            raids per world " + lives.stream().map(life -> Integer.toString(life.count(Metric.RAIDS_LAUNCHED))).collect(java.util.stream.Collectors.joining(" ")));
				if (watching) {
					long besieged = lives.stream().filter(life -> !life.world().warnings.isEmpty()).count();
					long foreseen = lives.stream().filter(life -> !life.world().warnings.isEmpty() && !life.world().signs.isEmpty()
							&& life.world().signs.get(0) < life.world().warnings.get(0)).count();
					System.out.printf("            signs came before the first warning in %d of %d warned worlds%n", foreseen, besieged);
				}
			}
		}
	}
}
