package com.branrod.crossednomad.population;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;

import com.branrod.crossednomad.population.PopulationState.Metric;
import com.branrod.crossednomad.population.SurvivalSimulation.Result;
import com.branrod.crossednomad.population.SurvivalSimulation.Survivor;

/** Keeps the balance found with {@link SurvivalSimulation} from drifting. Bounds are loose; the seeds are fixed. */
final class SurvivalBalanceTest {
	private static final int SEEDS = 16;
	private static final int DAYS = 100;

	private static List<Result> play(Survivor style) {
		return IntStream.rangeClosed(1, SEEDS).parallel().mapToObj(seed -> new SurvivalSimulation(seed, style).run(DAYS)).toList();
	}

	private static double average(List<Result> results, Metric metric) {
		return results.stream().mapToInt(result -> result.state().metric(metric)).average().orElse(0.0D);
	}

	@Test
	void hidingIsSafeAndLettingWitnessesGoIsNot() {
		List<Result> concealed = play(Survivor.CONCEALED);
		List<Result> ordinary = play(Survivor.ORDINARY);
		List<Result> exposed = play(Survivor.EXPOSED);

		long quiet = concealed.stream().filter(result -> result.state().metric(Metric.RAIDS_LAUNCHED) == 0).count();
		assertTrue(quiet >= SEEDS * 3 / 4, "concealed worlds without any raid: " + quiet);
		assertTrue(average(ordinary, Metric.RAIDS_LAUNCHED) <= 1.0D, "ordinary raids " + average(ordinary, Metric.RAIDS_LAUNCHED));
		double danger = average(exposed, Metric.RAIDS_LAUNCHED);
		assertTrue(danger >= 3.0D * Math.max(0.1D, average(concealed, Metric.RAIDS_LAUNCHED)) && danger <= 4.0D, "exposed raids " + danger);

		double met = ordinary.stream().mapToInt(Result::encounters).average().orElse(0.0D) / DAYS;
		assertTrue(met >= 0.4D && met <= 2.0D, "ordinary encounters per day " + met);
		for (Result result : ordinary) {
			assertTrue(result.peakPopulation() < 1500, "population " + result.peakPopulation());
		}
	}
}
