package com.branrod.crossednomad.population;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.SplittableRandom;

import com.branrod.crossednomad.config.CrossedNomadConfig;
import com.branrod.crossednomad.entity.CrossedArchetype;

import net.minecraft.nbt.NbtCompound;
import org.junit.jupiter.api.Test;

/** Bands without a camp, as records: they are on the move, they know where they are going, and their land stays theirs. */
final class WanderingTest {
	private static final long DAY = PopulationEngine.DAY;

	private static final class Land implements PopulationWorld {
		final CrossedNomadConfig config = CrossedNomadConfig.createDefault();
		final SplittableRandom random;
		final PopulationState state = new PopulationState();
		final PopulationEngine engine;

		Land(long seed) {
			this.random = new SplittableRandom(seed);
			this.config.camps.campsEnabled = false;
			for (int x = -6; x <= 6; x++) { for (int z = -6; z <= 6; z++) { this.state.regions.put(PopulationState.regionKey(x, z), new PopulationState.Region()); } }
			this.engine = new PopulationEngine(this.state, () -> this.config, this, this.random);
		}

		PopulationGroup band(CrossedArchetype tier, int size) {
			PopulationGroup group = new PopulationGroup(PopulationSeeder.uuid(this.random), 0.0D, 0.0D, this.state.clock());
			for (int i = 0; i < size; i++) { PopulationSeeder.add(group, tier, this.random); }
			group.leader();
			this.state.add(group);
			return group;
		}

		@Override public double suitability(int x, int z) { return 1.0D; }
		@Override public List<Survivor> survivors() { return List.of(); }
		@Override public boolean ticking(double x, double z) { return false; }
	}

	@Test
	void theyAreMostlyOnTheirWayAndKeepTheirDirection() {
		long moving = 0;
		long steps = 0;
		int turns = 0;
		int back = 0;
		long longestRest = 0;
		for (int seed = 0; seed < 12; seed++) {
			Land land = new Land(seed);
			PopulationGroup band = land.band(seed % 2 == 0 ? CrossedArchetype.SCATTERED : CrossedArchetype.PACK, 4);
			double heading = Double.NaN;
			double goalX = 0.0D;
			double goalZ = 0.0D;
			long rest = 0;
			for (int step = 0; step < 6 * DAY / 100L; step++) {
				land.engine.step(100L);
				if (land.state.group(band.id()) != band || !land.engine.wanders(band)) { break; }
				steps++;
				boolean on = band.objective().travels() && band.distanceSquared(band.targetX, band.targetZ) > 20.0D * 20.0D;
				if (on) { moving++; }
				rest = band.objective() == GroupObjective.REST ? rest + 100L : 0L;
				longestRest = Math.max(longestRest, rest);
				if (band.objective() == GroupObjective.ROAM && (band.targetX != goalX || band.targetZ != goalZ)) {
					goalX = band.targetX;
					goalZ = band.targetZ;
					double next = Math.atan2(goalZ - band.z, goalX - band.x);
					if (!Double.isNaN(heading)) {
						turns++;
						if (Math.cos(next - heading) < 0.0D) { back++; }
					}
					heading = next;
				}
			}
		}
		assertTrue(moving > 0.6D * steps, "on the move " + moving + " of " + steps);
		assertTrue(longestRest <= 9000L, "no break takes half a day: " + longestRest);
		assertTrue(turns > 50 && back < 0.2D * turns, "they do not turn back on themselves: " + back + " of " + turns);
	}

	/** Wide circles round the ground they know. Only a move for good, which counts as one, takes that ground elsewhere. */
	@Test
	void theirLandDoesNotDriftAway() {
		for (int seed = 0; seed < 12; seed++) {
			Land land = new Land(100L + seed);
			PopulationGroup band = land.band(CrossedArchetype.SCATTERED, 3);
			for (int step = 0; step < 10 * DAY / 100L; step++) {
				boolean leaving = band.objective() == GroupObjective.MIGRATE || band.objective() == GroupObjective.RELOCATE || band.objective() == GroupObjective.OCCUPY;
				double x = band.territoryX;
				double z = band.territoryZ;
				land.engine.step(100L);
				if (land.state.group(band.id()) != band) { break; }
				if (!leaving) { assertTrue(x == band.territoryX && z == band.territoryZ, "their land stays where it was"); }
				if (band.objective() == GroupObjective.ROAM) {
					assertTrue(Math.hypot(band.targetX - band.territoryX, band.targetZ - band.territoryZ) < 900.0D, "and they stay about it");
				}
			}
		}
	}

	@Test
	void theyRememberTheirWayOverASave() {
		Land land = new Land(5L);
		PopulationGroup band = land.band(CrossedArchetype.PACK, 4);
		for (int step = 0; step < 2 * DAY / 100L; step++) { land.engine.step(100L); }
		assertTrue(!Double.isNaN(band.heading), "they have set out");
		NbtCompound saved = band.writeNbt();
		PopulationGroup loaded = PopulationGroup.fromNbt(saved);
		assertEquals(band.heading, loaded.heading);
		assertEquals(saved, loaded.writeNbt());
		for (String key : List.of("Heading", "Wandered", "Trail")) { saved.remove(key); }
		assertTrue(Double.isNaN(PopulationGroup.fromNbt(saved).heading), "a band from an older world has not decided yet");
	}

	/** With nothing to eat they go where there is something. */
	@Test
	void hungryOnesHeadForFood() {
		double hungry = 0.0D;
		double fed = 0.0D;
		for (int seed = 0; seed < 60; seed++) {
			for (boolean empty : new boolean[] {true, false}) {
				Land land = new Land(500L + seed);
				PopulationGroup band = land.band(CrossedArchetype.SCATTERED, 5);
				band.food = empty ? 0.0D : 14.0D;
				band.wanderedAt = land.state.clock() + 1L;
				for (int tries = 0; tries < 20 && band.objective() != GroupObjective.ROAM; tries++) { land.engine.chooseRoutine(band); }
				double food = land.engine.economy().foodIn(GroupEconomy.patchAt(band.targetX, band.targetZ));
				if (empty) { hungry += food; } else { fed += food; }
			}
		}
		assertTrue(hungry > 1.1D * fed, hungry + " against " + fed);
	}
}
