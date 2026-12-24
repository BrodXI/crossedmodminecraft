package com.branrod.crossednomad.population;

import java.util.List;
import java.util.UUID;

/**
 * Everything the population engine may ask about the outside world. It deliberately offers no way to learn what a
 * player is doing: survivor positions are only for choosing which regions to simulate and where nobody may appear.
 */
public interface PopulationWorld {
	/** How well this spot supports a group, around 1 for ordinary land; 0 for water and other unlivable places. */
	double suitability(int x, int z);

	List<Survivor> survivors();

	/** True where entities really tick. Simulated groups stop at the edge of such an area and become physical. */
	boolean ticking(double x, double z);

	/** The world's own time of day, counting days. A slept-through night makes it jump. */
	default long timeOfDay(long populationClock) { return populationClock; }

	record Survivor(UUID id, double x, double y, double z) {
	}
}
