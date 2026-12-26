package com.branrod.crossednomad.population;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.branrod.crossednomad.config.CrossedNomadConfig;
import com.branrod.crossednomad.entity.CrossedArchetype;
import com.branrod.crossednomad.population.PopulationState.Metric;
import com.branrod.crossednomad.population.PopulationVillage.State;

final class PopulationEngineTest {
	private static final long DAY = PopulationEngine.DAY;
	private static final UUID PLAYER = new UUID(7L, 7L);

	/** Endless even land. Nothing is loaded unless a test says so. */
	private static final class Fixture implements PopulationWorld {
		final CrossedNomadConfig config = CrossedNomadConfig.createDefault();
		final PopulationState state = new PopulationState();
		final SplittableRandom random;
		final PopulationEngine engine;
		final List<PopulationRaid> started = new ArrayList<>();
		final List<PopulationRaid.Outcome> finished = new ArrayList<>();
		List<Survivor> survivors = List.of();

		Fixture(long seed) {
			this.random = new SplittableRandom(seed);
			this.engine = new PopulationEngine(this.state, () -> this.config, this, this.random);
			this.engine.setListener(new PopulationEngine.Listener() {
				@Override
				public void raidStarted(PopulationRaid raid, PopulationGroup group) { Fixture.this.started.add(raid); }

				@Override
				public void raidFinished(PopulationRaid raid, PopulationRaid.Outcome outcome) { Fixture.this.finished.add(outcome); }
			});
		}

		@Override
		public double suitability(int x, int z) { return 1.0D; }

		@Override
		public List<Survivor> survivors() { return this.survivors; }

		@Override
		public boolean ticking(double x, double z) {
			return this.survivors.stream().anyMatch(survivor -> Math.hypot(survivor.x() - x, survivor.z() - z) < 160.0D);
		}

		/** An explored neighbourhood with nobody in it. */
		void emptyLand() {
			for (int x = -4; x <= 4; x++) {
				for (int z = -4; z <= 4; z++) { this.state.regions.put(PopulationState.regionKey(x, z), new PopulationState.Region()); }
			}
		}

		PopulationGroup group(double x, double z, CrossedArchetype tier, int size) {
			PopulationGroup group = new PopulationGroup(PopulationSeeder.uuid(this.random), x, z, this.state.clock());
			for (int i = 0; i < size; i++) { PopulationSeeder.add(group, tier, this.random); }
			group.crew = tier == CrossedArchetype.NAMED_CREW;
			group.leader();
			this.state.add(group);
			return group;
		}

		void run(double days) {
			for (long tick = 0; tick < days * DAY; tick += 100L) { this.engine.step(100L); }
			assertNull(this.engine.checkConsistency());
		}

		boolean anybodyKnowsABase() {
			return this.state.groups().stream().flatMap(group -> group.members().stream()).flatMap(member -> member.memories().stream())
					.anyMatch(memory -> memory.kind() == PopulationMemory.Kind.BASE);
		}
	}

	@Test
	void killingTheOnlyWitnessEndsTheDiscovery() {
		for (int seed = 0; seed < 30; seed++) {
			Fixture world = new Fixture(seed);
			world.emptyLand();
			world.group(500.0D, 0.0D, CrossedArchetype.NAMED_CREW, 8);
			UUID witness = world.group(0.0D, 0.0D, CrossedArchetype.HUNTER, 1).leader().id();
			assertTrue(world.engine.sawBase(witness, PLAYER, 0, 64, 0));
			world.engine.breakOffToReport(witness);
			world.engine.memberDied(witness, 10, 64, 0);

			world.run(30.0D);

			assertFalse(world.anybodyKnowsABase(), "seed " + seed);
			assertEquals(0, world.started.size(), "seed " + seed);
		}
	}

	@Test
	void anEscapedWitnessTellsACrewAndThatCrewMayAttack() {
		int told = 0;
		int raids = 0;
		for (int seed = 0; seed < 40; seed++) {
			Fixture world = new Fixture(seed);
			world.emptyLand();
			PopulationGroup crew = world.group(500.0D, 0.0D, CrossedArchetype.NAMED_CREW, 8);
			List<UUID> sent = crew.members().stream().map(PopulationMember::id).toList();
			UUID witness = world.group(0.0D, 0.0D, CrossedArchetype.HUNTER, 1).leader().id();
			world.engine.sawBase(witness, PLAYER, 0, 64, 0);
			assertTrue(world.engine.breakOffToReport(witness));
			assertEquals(GroupObjective.REPORT, world.state.groupOf(witness).objective());
			assertTrue(crew.leader().memories().isEmpty(), "nobody knows anything before the witness arrives");

			for (int step = 0; step < 12 * 240; step++) {
				world.engine.step(100L);
				// The survivor still lives there, so whoever comes to look sees the same thing again.
				for (PopulationGroup group : List.copyOf(world.state.groups())) {
					if (group.objective() == GroupObjective.SCOUT && group.distanceSquared(0.0D, 0.0D) < 60.0D * 60.0D) {
						world.engine.sawBase(group.leaderId(), PLAYER, 0, 64, 0);
						world.engine.chooseRoutine(group);
					}
				}
			}

			if (world.state.metric(Metric.DISCOVERIES_TOLD) > 0) { told++; }
			for (PopulationRaid raid : world.started) {
				raids++;
				assertTrue(raid.witness().equals(witness) || sent.contains(raid.witness()),
						"a raid names the one who saw it, or the crew's own scout who went to look");
				assertTrue(Math.hypot(raid.x(), raid.z()) < 40.0D);
			}
		}
		assertTrue(told >= 34, "reports that arrived: " + told + "/40");
		assertTrue(raids >= 12, "raids after a report: " + raids + "/40");
	}

	@Test
	void nobodyRaidsWithoutADiscovery() {
		for (int seed = 0; seed < 8; seed++) {
			Fixture world = new Fixture(seed);
			world.survivors = List.of(new PopulationWorld.Survivor(PLAYER, 0.0D, 64.0D, 0.0D));
			world.run(100.0D);
			assertEquals(0, world.state.metric(Metric.RAIDS_LAUNCHED), "seed " + seed);
			assertFalse(world.anybodyKnowsABase());
			assertTrue(world.state.population() > 100, "the world is alive all the same: " + world.state.population());
		}
	}

	@Test
	void aRaidOnAnAbandonedHomeFindsNobodyAndForgetsIt() {
		Fixture world = new Fixture(5L);
		world.emptyLand();
		PopulationGroup crew = world.group(500.0D, 0.0D, CrossedArchetype.NAMED_CREW, 8);
		world.engine.sawBase(crew.leader().id(), PLAYER, 0, 64, 0);
		assertNotNull(world.engine.startRaid(crew, crew.leader().memories().get(0)));
		assertEquals(500.0D, crew.x(), "a raid starts where its raiders already are");

		world.run(3.0D);

		assertEquals(List.of(PopulationRaid.Outcome.NOBODY_FOUND), world.finished);
		assertFalse(world.anybodyKnowsABase());
		assertTrue(crew.recoveringUntil() > world.state.clock());
	}

	@Test
	void aRaidThatIsFightingIsNotCalledOffAsNobodyFound() {
		Fixture world = new Fixture(5L);
		world.emptyLand();
		PopulationGroup crew = world.group(10.0D, 0.0D, CrossedArchetype.NAMED_CREW, 8);
		world.engine.sawBase(crew.leader().id(), PLAYER, 0, 64, 0);
		assertNotNull(world.engine.startRaid(crew, crew.leader().memories().get(0)));
		crew.members().forEach(PopulationMember::markPhysical);
		world.engine.encounterStarted(crew.leader().id());

		world.run(0.5D);

		assertEquals(List.of(), world.finished);
	}

	@Test
	void oldNewsIsNotWorthAnAttack() {
		CrossedNomadConfig.Raids raids = CrossedNomadConfig.createDefault().raids;
		PopulationMemory base = new PopulationMemory(PLAYER, PopulationMemory.Kind.BASE, PLAYER, PLAYER, 0, 64, 0, 0L, 1, 2.0F, 0);
		assertEquals(RaidJudgement.Decision.ATTACK, RaidJudgement.judge(base, DAY, 12.0D, 8, 300.0D, 0.0D, 0.5D, 0, 0, false, raids).decision());
		assertEquals(RaidJudgement.Decision.POSTPONE, RaidJudgement.judge(base, 6L * DAY, 12.0D, 8, 300.0D, 0.0D, 0.5D, 2, 0, false, raids).decision());
		assertEquals(RaidJudgement.Decision.ABANDON, RaidJudgement.judge(base, 12L * DAY, 12.0D, 8, 300.0D, 0.0D, 0.5D, 0, 0, false, raids).decision());
	}

	@Test
	void defeatIsRememberedAndTheDeadStayDead() {
		Fixture world = new Fixture(9L);
		world.emptyLand();
		PopulationGroup crew = world.group(300.0D, 0.0D, CrossedArchetype.NAMED_CREW, 10);
		world.engine.sawBase(crew.leader().id(), PLAYER, 0, 64, 0);
		world.engine.startRaid(crew, crew.leader().memories().get(0));
		for (int i = 0; i < 9 && world.finished.isEmpty(); i++) {
			world.engine.memberDied(crew.members().get(crew.size() - 1).id(), 0, 64, 0);
		}
		assertEquals(List.of(PopulationRaid.Outcome.REPELLED), world.finished);
		int survivors = crew.size();
		assertTrue(survivors < 8);
		assertTrue(crew.recoveringUntil() >= world.state.clock() + 4L * DAY);
		assertEquals(GroupObjective.RETREAT, crew.objective());

		world.run(4.0D);

		assertEquals(survivors, world.state.population(), "losses are not refunded");
		assertEquals(1, world.started.size());
	}

	private static int headsNear(Fixture world, double radius) {
		return world.state.groups().stream().filter(group -> group.distanceSquared(0.0D, 0.0D) < radius * radius)
				.mapToInt(PopulationGroup::size).sum();
	}

	@Test
	void clearedLandStaysSaferUntilNeighboursDriftIn() {
		int before = 0;
		int soon = 0;
		int later = 0;
		for (int seed = 0; seed < 30; seed++) {
			Fixture world = new Fixture(seed);
			world.survivors = List.of(new PopulationWorld.Survivor(PLAYER, 0.0D, 64.0D, 0.0D));
			world.run(3.0D);
			before += headsNear(world, 400.0D);
			for (PopulationGroup group : List.copyOf(world.state.groups())) {
				if (group.distanceSquared(0.0D, 0.0D) >= 700.0D * 700.0D) { continue; }
				for (PopulationMember member : List.copyOf(group.members())) {
					world.engine.memberDied(member.id(), (int) group.x(), 64, (int) group.z());
				}
			}
			assertEquals(0, headsNear(world, 700.0D));
			world.run(3.0D);
			soon += headsNear(world, 400.0D);
			world.run(57.0D);
			later += headsNear(world, 400.0D);
		}
		assertTrue(soon < before * 0.25D, "three days after: " + soon + " of " + before);
		assertTrue(later > soon, "two months after: " + later + " against " + soon);
		assertTrue(later < before * 1.6D, "and never more than the land carries: " + later + " of " + before);
	}

	@Test
	void villagesCanStandFallAndBeReclaimed() {
		int fallen = 0;
		int defended = 0;
		int resettled = 0;
		for (int seed = 0; seed < 40; seed++) {
			Fixture world = new Fixture(seed);
			world.emptyLand();
			PopulationVillage village = world.engine.registerVillage(new UUID(1L, seed), 0, 64, 0, 48, 10, false, false);
			assertEquals(State.PEACEFUL, village.state());
			PopulationGroup band = world.group(200.0D, 0.0D, CrossedArchetype.PACK, seed % 2 == 0 ? 25 : 5);
			int attackers = band.size();
			band.assign(GroupObjective.INVADE_VILLAGE, 0.0D, 0.0D, 2L * DAY);
			band.subjectDiscovery = village.id();
			world.run(3.0D);
			if (village.state() == State.OVERRUN) {
				fallen++;
				assertFalse(village.fallenChunks().isEmpty(), "its villagers must not come back with their chunks");
				for (PopulationGroup group : List.copyOf(world.state.groups())) {
					for (PopulationMember member : List.copyOf(group.members())) { world.engine.memberDied(member.id(), 2000, 64, 2000); }
				}
				world.run(2.0D);
				assertEquals(State.CLEARED, village.state());
				world.run(60.0D);
				if (village.state() == State.RESETTLED) { resettled++; }
			} else {
				assertEquals(State.PEACEFUL, village.state());
				if (world.state.population() < attackers) { defended++; }
			}
		}
		assertTrue(fallen >= 8, "fallen " + fallen);
		assertTrue(defended >= 5, "stood after costing the attackers lives " + defended);
		assertTrue(resettled >= fallen / 3, "resettled " + resettled + " of " + fallen);
	}

	@Test
	void anOldVillageIsNeverDestroyedUnseen() {
		Fixture world = new Fixture(3L);
		world.emptyLand();
		PopulationVillage village = world.engine.registerVillage(new UUID(1L, 1L), 0, 64, 0, 48, 10, false, true);
		PopulationGroup horde = world.group(100.0D, 0.0D, CrossedArchetype.PACK, 40);
		horde.assign(GroupObjective.INVADE_VILLAGE, 0.0D, 0.0D, 2L * DAY);
		horde.subjectDiscovery = village.id();
		world.run(10.0D);
		assertEquals(State.PEACEFUL, village.state());
		assertTrue(village.fallenChunks().isEmpty());
	}

	@Test
	void overrunVillagesHoldMoreTheLargerTheyAre() {
		int small = 0;
		int large = 0;
		int headquarters = 0;
		for (int seed = 0; seed < 60; seed++) {
			Fixture world = new Fixture(seed);
			world.engine.registerVillage(new UUID(1L, 1L), 0, 64, 0, 48, 4, true, false);
			small += world.state.population();
			int before = world.state.population();
			if (world.engine.registerVillage(new UUID(1L, 2L), 900, 64, 0, 80, 24, true, false).headquarters()) { headquarters++; }
			large += world.state.population() - before;
			int total = world.state.population();
			world.engine.registerVillage(new UUID(1L, 2L), 900, 64, 0, 80, 24, true, false);
			assertEquals(total, world.state.population(), "seeing a village again must not populate it again");
		}
		assertTrue(large > small * 2, small + " against " + large);
		assertTrue(headquarters > 3 && headquarters < 40, "headquarters " + headquarters);
	}

	@Test
	void savingAndLoadingKeepsEverybody() {
		SurvivalSimulation simulation = new SurvivalSimulation(4L, SurvivalSimulation.Survivor.EXPOSED);
		simulation.run(20);
		var first = simulation.state.writeNbt(new net.minecraft.nbt.NbtCompound(), null);
		PopulationState loaded = PopulationState.fromNbt(first.copy(), null);
		assertEquals(simulation.state.population(), loaded.population());
		assertEquals(simulation.state.groups().size(), loaded.groups().size());
		assertEquals(first, loaded.writeNbt(new net.minecraft.nbt.NbtCompound(), null));
	}

	@Test
	void aFoldedBodyMakesEveryOlderCopyStale() {
		PopulationMember member = new PopulationMember(PLAYER, CrossedArchetype.PACK);
		int generation = member.generation();
		member.markPhysical();
		assertEquals(generation, member.generation());
		member.fold(null, 10L);
		assertFalse(member.physical());
		assertEquals(generation + 1, member.generation());
	}

	@Test
	void groupSizesFollowTheConfiguredOdds() {
		CrossedNomadConfig.Population config = CrossedNomadConfig.createDefault().population;
		SplittableRandom random = new SplittableRandom(11L);
		int[] counts = new int[6];
		int members = 0;
		int clever = 0;
		for (int i = 0; i < 20000; i++) {
			PopulationSeeder.SizeClass size = PopulationSeeder.rollSize(config, random);
			PopulationGroup group = PopulationSeeder.create(size, 0.0D, 0.0D, 0L, config, random);
			assertEquals(size, PopulationSeeder.SizeClass.of(group));
			counts[size.ordinal()]++;
			members += group.size();
			clever += (int) group.members().stream().filter(member -> MemoryRules.canCommunicate(member.tier())).count();
		}
		double[] wanted = {20, 40, 25, 10, 4, 1};
		for (int i = 0; i < 6; i++) { assertEquals(wanted[i], counts[i] / 200.0D, 1.2D); }
		assertTrue(clever < members * 0.10D, "clever ones stay uncommon: " + clever + " of " + members);
	}
}
