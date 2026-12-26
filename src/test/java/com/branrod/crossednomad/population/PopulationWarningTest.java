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

/** A decided attack is announced on earlier nights, and nothing the survivor does to the marks calls it off. */
final class PopulationWarningTest {
	private static final long DAY = PopulationEngine.DAY;
	private static final UUID PLAYER = new UUID(7L, 7L);

	private static final class Land implements PopulationWorld {
		final CrossedNomadConfig config = CrossedNomadConfig.createDefault();
		final SplittableRandom random;
		PopulationState state = new PopulationState();
		PopulationEngine engine;
		PopulationGroup crew;
		final List<Long> visits = new ArrayList<>();
		final List<Long> raids = new ArrayList<>();
		final List<Integer> raiders = new ArrayList<>();
		final List<PopulationRaid.Outcome> outcomes = new ArrayList<>();
		long slept;
		boolean alwaysNoon;
		boolean sleeper;

		Land(long seed, CrossedArchetype tier, int size) {
			this.random = new SplittableRandom(seed);
			for (int x = -4; x <= 4; x++) {
				for (int z = -4; z <= 4; z++) { this.state.regions.put(PopulationState.regionKey(x, z), new PopulationState.Region()); }
			}
			this.crew = new PopulationGroup(PopulationSeeder.uuid(this.random), 500.0D, 0.0D, 0L);
			for (int i = 0; i < size; i++) { PopulationSeeder.add(this.crew, tier, this.random); }
			this.crew.crew = tier == CrossedArchetype.NAMED_CREW;
			this.crew.leader();
			this.state.add(this.crew);
			start();
			assertTrue(this.engine.sawBase(this.crew.leaderId(), PLAYER, 0, 64, 0));
		}

		void start() {
			this.engine = new PopulationEngine(this.state, () -> this.config, this, this.random);
			this.engine.setListener(new PopulationEngine.Listener() {
				@Override
				public void raidStarted(PopulationRaid raid, PopulationGroup group) {
					Land.this.raids.add(time());
					Land.this.raiders.add(group.size());
				}

				@Override
				public void raidFinished(PopulationRaid raid, PopulationRaid.Outcome outcome) { Land.this.outcomes.add(outcome); }
			});
		}

		void reload() {
			UUID id = this.crew.id();
			this.state = PopulationState.fromNbt(this.state.writeNbt(new net.minecraft.nbt.NbtCompound(), null), null);
			this.crew = this.state.group(id);
			start();
		}

		PopulationMemory base() {
			return this.crew.leader().memories().stream().filter(memory -> memory.kind() == PopulationMemory.Kind.BASE).findFirst().orElseThrow();
		}

		long time() { return timeOfDay(this.state.clock()); }

		@Override
		public long timeOfDay(long clock) { return this.alwaysNoon ? 6000L : clock + this.slept; }

		@Override
		public double suitability(int x, int z) { return 1.0D; }

		@Override
		public List<Survivor> survivors() { return List.of(); }

		@Override
		public boolean ticking(double x, double z) { return false; }

		void run(double days) {
			for (long tick = 0; tick < days * DAY; tick += 100L) {
				int before = this.state.metric(Metric.MARKING_VISITS);
				this.engine.step(100L);
				if (this.state.metric(Metric.MARKING_VISITS) > before) { this.visits.add(time()); }
				if (this.sleeper && Math.floorMod(time(), DAY) >= 12600L) { this.slept += DAY - Math.floorMod(time(), DAY); }
			}
			assertNull(this.engine.checkConsistency());
		}
	}

	private static long night(long time) { return Math.floorDiv(time, DAY); }

	@Test
	void theBaseIsMarkedOnThreeNightsAndRaidedOnTheNext() {
		for (int seed = 0; seed < 20; seed++) {
			Land land = new Land(seed, seed % 2 == 0 ? CrossedArchetype.NAMED_CREW : CrossedArchetype.HUNTER, 8);
			assertNotNull(land.engine.beginWarning(land.crew, land.base()));
			land.run(6.5D);

			assertEquals(3, land.visits.size(), "seed " + seed);
			assertEquals(1, land.raids.size(), "seed " + seed);
			for (int i = 0; i < 3; i++) {
				long hour = Math.floorMod(land.visits.get(i), DAY);
				assertTrue(hour >= 13000L && hour < 23000L, "visited at " + hour);
				assertEquals(night(land.visits.get(0)) + i, night(land.visits.get(i)), "one visit a night");
			}
			assertEquals(night(land.visits.get(2)) + 1L, night(land.raids.get(0)), "the raid follows on the next night");
			assertEquals(List.of(1, 2, 3), land.state.pendingMarks.stream().map(PendingMarks::stage).limit(3).toList(), "every visit left its marks");
			assertEquals(List.of(8), land.raiders, "everybody came back to the camp before the raid");
		}
	}

	@Test
	void mostAttacksAreAnnouncedButNotAll() {
		for (CrossedArchetype tier : List.of(CrossedArchetype.HUNTER, CrossedArchetype.NAMED_CREW)) {
			int warned = 0;
			int sudden = 0;
			for (int seed = 0; seed < 400; seed++) {
				Land land = new Land(seed, tier, 8);
				land.crew.leader().setIntelligence(1.5F);
				for (int step = 0; step < 1200 && land.crew.warning() == null && land.raids.isEmpty(); step++) { land.engine.step(100L); }
				if (land.crew.warning() != null) { warned++; }
				if (!land.raids.isEmpty()) { sudden++; }
			}
			double share = sudden / (double) (warned + sudden);
			assertTrue(warned + sudden > 100, tier + " decided " + (warned + sudden));
			assertTrue(tier == CrossedArchetype.HUNTER ? share > 0.05D && share < 0.20D : share > 0.005D && share < 0.11D, tier + " without warning: " + share);
		}
	}

	@Test
	void aWarningSurvivesARestartOnAnyDay() {
		Land land = new Land(3L, CrossedArchetype.NAMED_CREW, 8);
		land.engine.beginWarning(land.crew, land.base());
		for (int restart = 0; restart < 26; restart++) {
			land.run(0.25D);
			land.reload();
		}
		assertEquals(3, land.visits.size());
		assertEquals(1, land.raids.size());
		assertEquals(8, land.state.population());
	}

	@Test
	void sleepingThroughTheNightsDoesNotStopThem() {
		Land land = new Land(4L, CrossedArchetype.NAMED_CREW, 8);
		land.sleeper = true;
		land.engine.beginWarning(land.crew, land.base());
		land.run(5.0D);
		assertEquals(3, land.visits.size());
		assertEquals(List.of(1, 2, 3), land.state.pendingMarks.stream().map(PendingMarks::stage).limit(3).toList());
		assertEquals(1, land.raids.size());
	}

	@Test
	void aWorldWithoutNightsStillGetsItsRaid() {
		Land land = new Land(4L, CrossedArchetype.NAMED_CREW, 8);
		land.alwaysNoon = true;
		land.engine.beginWarning(land.crew, land.base());
		land.run(9.0D);
		assertEquals(3, land.visits.size());
		assertEquals(1, land.raids.size());
	}

	@Test
	void killingTooManyOfThemEndsIt() {
		Land land = new Land(6L, CrossedArchetype.HUNTER, 6);
		land.engine.beginWarning(land.crew, land.base());
		while (land.visits.isEmpty()) { land.run(0.05D); }
		PopulationGroup detail = land.state.group(land.crew.warning().detail);
		assertEquals(GroupObjective.MARK, detail.objective());
		for (PopulationMember member : List.copyOf(detail.members())) { land.engine.memberDied(member.id(), 0, 64, 0); }
		land.engine.step(100L);
		assertNull(land.crew.warning(), "four are too few to raid");
		assertFalse(land.crew.objective() == GroupObjective.CAMP);
		assertTrue(land.raids.isEmpty());
	}

	@Test
	void anEmptyHouseIsSignedAndNobodyFollowsItsOwner() {
		Land land = new Land(5L, CrossedArchetype.NAMED_CREW, 8);
		assertNotNull(land.engine.startRaid(land.crew, land.base()));
		while (land.outcomes.isEmpty()) { land.run(0.1D); }
		assertEquals(List.of(PopulationRaid.Outcome.NOBODY_FOUND), land.outcomes);
		assertEquals(List.of(MarkingPlan.RAIDED), land.state.pendingMarks.stream().map(PendingMarks::stage).toList());
		assertEquals(GroupObjective.RETREAT, land.crew.objective());
	}

	@Test
	void onlyOneGroupAnnouncesItselfAtABase() {
		Land land = new Land(8L, CrossedArchetype.NAMED_CREW, 8);
		land.config.warnings.namedNoWarningChance = 0.0D;
		land.engine.beginWarning(land.crew, land.base());
		PopulationGroup rival = new PopulationGroup(new UUID(1L, 1L), -500.0D, 0.0D, 0L);
		for (int i = 0; i < 8; i++) { PopulationSeeder.add(rival, CrossedArchetype.NAMED_CREW, land.random); }
		rival.crew = true;
		land.state.add(rival);
		land.engine.sawBase(rival.leader().id(), PLAYER, 0, 64, 0);
		for (int step = 0; step < 480; step++) {
			land.engine.step(100L);
			assertTrue(rival.warning() == null && rival.raidId() == null, "two crews must not queue at one door");
		}
	}
}
