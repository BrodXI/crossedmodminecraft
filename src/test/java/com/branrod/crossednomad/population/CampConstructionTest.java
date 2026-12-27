package com.branrod.crossednomad.population;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.SplittableRandom;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.branrod.crossednomad.camp.CampLayout;
import com.branrod.crossednomad.camp.CampPlan;
import com.branrod.crossednomad.camp.CampPlan.Part;
import com.branrod.crossednomad.camp.CampPlan.Shape;
import com.branrod.crossednomad.config.CrossedNomadConfig;
import com.branrod.crossednomad.entity.CrossedArchetype;
import com.branrod.crossednomad.population.PopulationState.Flow;
import com.branrod.crossednomad.population.PopulationState.Metric;

/** Camps grow out of what is brought home, at a pace of their own, and remember how far they have got. */
final class CampConstructionTest {
	private static final long DAY = PopulationEngine.DAY;

	private static final class Land implements PopulationWorld {
		final CrossedNomadConfig config = CrossedNomadConfig.createDefault();
		final SplittableRandom random;
		PopulationState state = new PopulationState();
		PopulationEngine engine;
		PopulationGroup band;

		Land(long seed, int size) {
			this.random = new SplittableRandom(seed);
			for (int x = -4; x <= 4; x++) {
				for (int z = -4; z <= 4; z++) { this.state.regions.put(PopulationState.regionKey(x, z), new PopulationState.Region()); }
			}
			this.band = new PopulationGroup(PopulationSeeder.uuid(this.random), 0.0D, 0.0D, 0L);
			for (int i = 0; i < size; i++) { PopulationSeeder.add(this.band, CrossedArchetype.HUNTER, this.random); }
			this.band.leader();
			this.state.add(this.band);
			this.band.assign(GroupObjective.REST, 0.0D, 0.0D, Long.MAX_VALUE);
			// Nobody goes out, so that only what a test puts there is there.
			this.config.camps.scavengingEnabled = false;
			this.config.camps.expansionChancePerDay = 0.0D;
			start();
		}

		void start() { this.engine = new PopulationEngine(this.state, () -> this.config, this, this.random); }

		void pass(double days) { for (long tick = 0L; tick < days * DAY; tick += 100L) { this.engine.step(100L); } }

		/** Material from somewhere, and in the books, with enough to eat that nobody moves away meanwhile. */
		void deliver(double supplies) { this.engine.economy().receive(this.band, 60.0D, supplies, Flow.BROUGHT); }

		PopulationCamp camp() { return this.engine.campOf(this.band); }

		@Override
		public double suitability(int x, int z) { return 1.0D; }

		@Override
		public List<Survivor> survivors() { return List.of(); }

		@Override
		public boolean ticking(double x, double z) { return false; }
	}

	@Test
	void everyPieceOfTheCampBelongsToExactlyOneStep() {
		Set<Object> pieces = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
		double shares = 0.0D;
		for (int id = 0; id < CampPlan.count(); id++) {
			CampPlan.Step step = CampPlan.step(id);
			assertEquals(id, step.id());
			assertTrue(step.cells() > 0 && step.cells() <= 16, step.part() + " in bounded portions, not " + step.cells());
			for (var piece : step.pieces()) { assertTrue(pieces.add(piece), "twice: " + piece.at()); }
			if (step.part() != Part.SCREEN) { shares += step.share(); }
		}
		assertEquals(CampLayout.pieces().size(), pieces.size());
		assertEquals(1.0D, shares, 1.0E-9D);
		// The first camp there was has what there was then, and nothing of what strongholds have.
		for (Part part : Part.values()) { assertEquals(part.ordinal() > Part.SCREEN.ordinal(), CampPlan.of(part).isEmpty(), "in " + part); }
	}

	@Test
	void campsDifferButAlwaysBeginWithGroundAndFire() {
		Set<List<Part>> orders = new HashSet<>();
		for (int seed = 0; seed < 400; seed++) {
			CampPlan plan = CampPlan.home(seed * 7919, 5 + seed % 9);
			List<Part> order = plan.steps().stream().map(CampPlan.Step::part).distinct().toList();
			assertEquals(List.of(Part.GROUND, Part.HEARTH), order.subList(0, 2));
			assertTrue(order.containsAll(EnumSet.of(Part.SHELTER, Part.STORES)));
			orders.add(order);
			CampPlan hidden = plan.in(Shape.HILLSIDE);
			assertTrue(hidden.parts().contains(Part.SCREEN) && !hidden.parts().contains(Part.TOWER) && !hidden.parts().contains(Part.FENCE) && !hidden.parts().contains(Part.CROSS));
			assertTrue(hidden.total() < 0.6D);
		}
		assertTrue(orders.size() >= 12, "only " + orders.size() + " kinds of camp");
	}

	@Test
	void aCampGrowsAtABoundedPaceAndStopsWithoutMaterial() {
		Land land = new Land(1L, 8);
		land.pass(0.1D);
		PopulationCamp camp = land.camp();
		assertTrue(camp.plan != null && !camp.finished(), "it has only just been begun");
		land.pass(1.0D);
		double poor = camp.work;
		land.pass(2.0D);
		assertEquals(poor, camp.work, 0.02D, "nothing to build with, nothing built");
		assertTrue(camp.supplies >= 0.0D);
		assertNull(land.engine.checkConsistency());

		land.deliver(5.0D);
		double days = 0.25D;
		land.pass(days);
		double gained = camp.work - poor;
		assertTrue(gained > 0.05D, "it goes on once there is wood again, not " + gained);
		assertTrue(gained <= days / land.config.camps.buildingDays + 0.05D, "but time does not pile up while they wait: " + gained);

		land.deliver(40.0D);
		land.pass(4.0D);
		assertTrue(camp.finished());
		assertEquals(1, land.state.metric(Metric.CAMPS_FINISHED));
		assertEquals(camp.plan.total() * land.config.camps.constructionSupplies, land.state.flow(Flow.BUILT, false), 1.0E-6D, "every piece was paid for, once");
		assertNull(land.engine.checkConsistency());
	}

	/** A native test found camps deserted soon after they were begun, with plenty of material lying there. */
	@Test
	void withMaterialThereHalfOfThemStayAndBuild() {
		int parties = 0;
		for (int seed = 0; seed < 40; seed++) {
			Land land = new Land(100L + seed, 8);
			land.config.camps.scavengingEnabled = true;
			land.config.camps.buildingDays = 6.0D;
			land.pass(0.1D);
			land.deliver(60.0D);
			PopulationCamp camp = land.camp();
			// Their first rest is over, and they think about what to do next.
			land.band.assign(GroupObjective.REST, camp.x, camp.z, 0L);
			for (int i = 0; i < 480; i++) {
				land.engine.step(100L);
				int away = land.engine.away(land.band);
				if (away > 0) { parties++; }
				assertTrue(land.engine.athome(land.band, camp), "seed " + seed + ": all of them left for " + land.band.objective());
				assertTrue(land.band.size() >= away, "seed " + seed + ": " + away + " out and only " + land.band.size() + " left to build");
			}
			assertFalse(camp.finished());
		}
		assertTrue(parties > 0, "some do go out");
	}

	@Test
	void workInHandsIsPaidForOnceAndOnlyWhenThereIsTimeAndMaterial() {
		Land land = new Land(2L, 8);
		land.pass(0.1D);
		PopulationCamp camp = land.camp();
		land.engine.setByHand((group, there) -> true);
		land.deliver(30.0D);
		double before = camp.work;
		land.pass(1.0D);
		assertEquals(before, camp.work, 1.0E-9D, "with bodies there nothing builds itself");
		CampPlan.Step first = camp.plan.steps().stream().filter(step -> !camp.placed.get(step.id())).findFirst().orElseThrow();
		// Nothing is paid for yet, but half of the first step was worked for before anybody was there to see it.
		camp.work = first.share() / 2.0D;
		camp.stocked = 0.0D;
		double supplies = camp.supplies;
		assertTrue(land.engine.begin(land.band, camp, first));
		double paid = supplies - camp.supplies;
		assertEquals((camp.share(first.part()) - first.share() / 2.0D) * land.config.camps.constructionSupplies, paid, 1.0E-9D, "the material for all of the phase is laid out at once");
		assertTrue(land.engine.begin(land.band, camp, first), "whoever takes over goes on");
		assertEquals(supplies - paid, camp.supplies, 1.0E-9D, "without paying again");
		int more = 0;
		for (CampPlan.Step step : camp.plan.steps()) { if (step != first && land.engine.begin(land.band, camp, step)) { more++; } }
		assertTrue(more < 12, "a day does not hold more hours because somebody watches: " + more);
		assertNull(land.engine.checkConsistency());
	}

	/** What a player saw: a fire and two beds without a roof, for days, because the wood had run out in the middle of it. */
	@Test
	void whoeverRunsShortStopsBetweenTwoPhasesAndNeverInOne() {
		int stopped = 0;
		for (int seed = 0; seed < 60; seed++) {
			Land land = new Land(500L + seed, 5 + seed % 8);
			land.pass(0.1D);
			land.deliver(seed * 0.17D);
			PopulationCamp camp = land.camp();
			// Those who starve move away in the end. What they leave behind is no ruin either.
			land.pass(6.0D);
			double done = 0.0D;
			boolean between = camp.work < 1.0E-6D;
			for (Part part : camp.plan.steps().stream().map(CampPlan.Step::part).distinct().toList()) {
				done += camp.share(part);
				between |= Math.abs(done - camp.work) < 1.0E-6D;
			}
			assertTrue(between, "seed " + seed + " stands still in the middle of a phase, at " + camp.work);
			if (!camp.finished()) { stopped++; }
			assertNull(land.engine.checkConsistency());
		}
		assertTrue(stopped > 10, "some of them do run short: " + stopped);
	}

	@Test
	void aCampFoundInOldLandIsBetweenTwoPhases() {
		int begun = 0;
		for (int seed = 0; seed < 80; seed++) {
			Land land = new Land(900L + seed, 8);
			land.band.settled = seed * 0.02D;
			land.engine.step(100L);
			PopulationCamp camp = land.camp();
			camp.built = true;
			double work = camp.work;
			camp.roundToPhase();
			assertEquals(work, camp.work, 0.02D);
			if (camp.work > 0.0D && !camp.finished()) { begun++; }
		}
		assertTrue(begun > 5, "not all or nothing: " + begun);
	}

	@Test
	void aSiteIsRememberedInTheMiddleOfAStep() {
		Land land = new Land(3L, 9);
		land.config.camps.buildingDays = 2.0D;
		land.deliver(12.0D);
		land.pass(0.8D);
		PopulationCamp camp = land.camp();
		camp.built = true;
		camp.placed.set(camp.plan.steps().get(0).id());
		camp.begun.put(camp.plan.steps().get(1).id(), 3);
		camp.ground = new byte[] {1, -2, 3};
		PopulationCamp same = PopulationCamp.fromNbt(camp.writeNbt());
		assertEquals(camp.work, same.work);
		assertEquals(camp.labour, same.labour);
		assertEquals(camp.placed, same.placed);
		assertEquals(camp.begun, same.begun);
		org.junit.jupiter.api.Assertions.assertArrayEquals(camp.ground, same.ground);
		assertEquals(camp.plan.steps(), same.plan.steps());
		assertEquals(camp.credit(), same.credit(), 1.0E-12D);

		land.state = PopulationState.fromNbt(land.state.writeNbt(new net.minecraft.nbt.NbtCompound(), null), null);
		land.start();
		land.band = land.state.group(land.band.id());
		assertNull(land.engine.checkConsistency());
		double before = land.camp().work;
		land.deliver(5.0D);
		land.pass(0.3D);
		assertTrue(land.camp().work > before, "and they go on after a restart");
	}

	@Test
	void campsFromBeforeStayWhatTheyWere() {
		PopulationCamp old = new PopulationCamp(new UUID(1L, 2L), false, 10.0D, 20.0D);
		old.built = true;
		assertFalse(old.writeNbt().contains("Plan"));
		PopulationCamp loaded = PopulationCamp.fromNbt(old.writeNbt());
		assertTrue(loaded.built() && loaded.finished() && loaded.progress() == 1.0D && loaded.stage() == null);
		for (Part part : Part.values()) { assertTrue(loaded.has(part)); }
	}

	@Test
	void switchedOffACampIsNeverHalfBuilt() {
		Land land = new Land(4L, 8);
		land.config.camps.constructionEnabled = false;
		land.pass(0.5D);
		assertNull(land.camp().plan);
		assertTrue(land.camp().finished());
		assertEquals(0.0D, land.state.flow(Flow.BUILT, false));
	}

	@Test
	void aBandWithPlentyAddsToWhatWasFinished() {
		Land land = new Land(5L, 8);
		land.config.camps.expansionChancePerDay = 1.0D;
		land.pass(0.1D);
		PopulationCamp camp = land.camp();
		camp.plan = new CampPlan(3, Shape.OPEN, EnumSet.of(Part.SHELTER));
		land.engine.economy().receive(land.band, 200.0D, 60.0D, Flow.BROUGHT);
		int before = camp.plan.parts().size();
		land.pass(8.0D);
		assertTrue(land.state.metric(Metric.CAMPS_EXTENDED) > 0 && camp.plan.parts().size() > before);
		assertNull(land.engine.checkConsistency());
	}

	@Test
	void mostCampsAreFinishedAndSomeAreNot() {
		var worlds = ConstructionSimulation.play(6, 60, SurvivalSimulation.Survivor.ORDINARY, config -> { });
		double finished = worlds.stream().mapToDouble(ConstructionSimulation.World::finishedShare).average().orElse(0.0D);
		assertTrue(finished > 0.85D && finished < 0.99D, "of all homes " + finished + " stand complete");
		for (var world : worlds) { assertNull(world.simulation().engine.checkConsistency()); }
	}
}
