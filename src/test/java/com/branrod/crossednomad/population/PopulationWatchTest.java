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

/** Whoever knows a base may keep an eye on it. That leaves signs, never a raid, and ends with the one who knew. */
final class PopulationWatchTest {
	private static final long DAY = PopulationEngine.DAY;
	private static final UUID PLAYER = new UUID(7L, 7L);

	private static final class Land implements PopulationWorld {
		final CrossedNomadConfig config = CrossedNomadConfig.createDefault();
		final SplittableRandom random;
		PopulationState state = new PopulationState();
		PopulationEngine engine;
		boolean lived = true;
		double shore = Double.MAX_VALUE;
		final List<PendingMarks> signs = new ArrayList<>();

		Land(long seed) {
			this.random = new SplittableRandom(seed);
			this.config.watching.hunterWatchChance = 1.0D;
			for (int x = -4; x <= 4; x++) {
				for (int z = -4; z <= 4; z++) { this.state.regions.put(PopulationState.regionKey(x, z), new PopulationState.Region()); }
			}
			start();
		}

		void start() { this.engine = new PopulationEngine(this.state, () -> this.config, this, this.random); }

		/** Too few to raid unless told otherwise. */
		PopulationGroup crew(double x, int size) {
			PopulationGroup crew = new PopulationGroup(PopulationSeeder.uuid(this.random), x, 0.0D, 0L);
			for (int i = 0; i < size; i++) { PopulationSeeder.add(crew, CrossedArchetype.HUNTER, this.random); }
			crew.leader();
			this.state.add(crew);
			return crew;
		}

		void discover(PopulationGroup crew) { assertTrue(this.engine.sawBase(crew.leaderId(), PLAYER, 0, 64, 0)); }

		@Override
		public double suitability(int x, int z) { return Math.hypot(x, z) < this.shore ? 1.0D : 0.0D; }

		@Override
		public List<Survivor> survivors() { return this.lived ? List.of(new Survivor(PLAYER, 0.0D, 64.0D, 0.0D)) : List.of(); }

		@Override
		public boolean ticking(double x, double z) { return false; }

		void run(double days) {
			for (long tick = 0; tick < days * DAY; tick += 100L) {
				this.engine.step(100L);
				this.state.pendingMarks.stream().filter(PendingMarks::watching).forEach(this.signs::add);
				this.state.pendingMarks.clear();
			}
			assertNull(this.engine.checkConsistency());
		}

		void runUntilScoutLeaves() {
			for (int step = 0; step < 4000 && scout() == null; step++) { this.engine.step(100L); }
			assertNotNull(scout(), "somebody must set out");
		}

		PopulationGroup scout() {
			return this.state.groups().stream().filter(group -> group.objective() == GroupObjective.STALK).findFirst().orElse(null);
		}
	}

	@Test
	void signsGrowMoreOpenWhileTheBaseIsLivedInAndNobodyRaids() {
		int followed = 0;
		for (int seed = 0; seed < 20; seed++) {
			Land land = new Land(seed);
			land.discover(land.crew(500.0D, 4));
			land.run(45.0D);
			for (int i = 0; i < land.signs.size(); i++) {
				PendingMarks sign = land.signs.get(i);
				long hour = Math.floorMod(sign.at(), DAY);
				assertTrue(hour >= 12500L && hour < 24000L, "they come at night, not at " + hour);
				if (i == 0) {
					assertEquals(1, sign.stage(), "the first sign is a faint one");
					continue;
				}
				assertTrue(sign.at() - land.signs.get(i - 1).at() >= 3L * DAY, "never two in quick succession");
				assertTrue(sign.stage() >= land.signs.get(i - 1).stage());
			}
			if (land.signs.size() >= 3 && land.signs.get(land.signs.size() - 1).stage() >= 3) { followed++; }
			assertEquals(0, land.state.metric(Metric.RAIDS_LAUNCHED) + land.state.metric(Metric.WARNINGS_BEGUN));
		}
		assertTrue(followed >= 14, "most watches must build up, only " + followed + " did");
	}

	@Test
	void nobodyWatchesABaseNobodyFound() {
		Land land = new Land(1L);
		land.crew(200.0D, 4);
		land.run(30.0D);
		assertEquals(0, land.state.metric(Metric.WATCHES_BEGUN));
		assertTrue(land.signs.isEmpty());
	}

	@Test
	void aVisitInPersonLetsTheBaseRestToo() {
		Land land = new Land(2L);
		land.discover(land.crew(500.0D, 4));
		land.runUntilScoutLeaves();
		land.engine.visitOver(land.scout(), 1);
		PopulationState.Marked site = land.state.marked.get(land.state.marked.size() - 1);
		assertEquals(List.of(0, 0), List.of(site.x(), site.z()), "it is the base that was marked, not the camp");
	}

	@Test
	void twoCrewsDoNotTakeTurnsAtOneDoor() {
		Land land = new Land(3L);
		land.discover(land.crew(500.0D, 4));
		land.discover(land.crew(-500.0D, 4));
		land.run(30.0D);
		assertTrue(land.signs.size() >= 2);
		for (int i = 1; i < land.signs.size(); i++) { assertTrue(land.signs.get(i).at() - land.signs.get(i - 1).at() >= 3L * DAY); }
	}

	@Test
	void theWatchDiesWithTheOnlyOneWhoKnew() {
		Land land = new Land(4L);
		PopulationGroup crew = land.crew(500.0D, 4);
		land.discover(crew);
		land.runUntilScoutLeaves();
		UUID knew = crew.watch().holder();
		PopulationGroup scout = land.scout();
		land.engine.memberDied(scout.members().iterator().next().id(), 0, 64, 0);
		land.engine.memberDied(knew, 500, 64, 0);
		land.run(20.0D);
		assertTrue(land.signs.isEmpty());
		assertNull(crew.watch());
	}

	@Test
	void losingTwoScoutsIsLessonEnough() {
		Land land = new Land(5L);
		PopulationGroup crew = land.crew(500.0D, 4);
		land.discover(crew);
		for (int lost = 0; lost < 2; lost++) {
			land.runUntilScoutLeaves();
			land.engine.memberDied(land.scout().members().iterator().next().id(), 0, 64, 0);
			land.engine.step(100L);
		}
		land.run(25.0D);
		assertNull(crew.watch());
		assertEquals(2, land.state.metric(Metric.WATCH_VISITS));
		assertTrue(land.signs.isEmpty());
	}

	@Test
	void anEmptyHouseIsForgotten() {
		Land land = new Land(6L);
		land.lived = false;
		PopulationGroup crew = land.crew(500.0D, 4);
		land.discover(crew);
		land.run(40.0D);
		assertNull(crew.watch());
		assertEquals(2, land.signs.size());
		assertEquals(List.of(1, 1), land.signs.stream().map(PendingMarks::stage).toList(), "nothing builds up where nobody lives");
	}

	@Test
	void whatAScoutSeesNeverCountsTowardsARaid() {
		Land land = new Land(7L);
		PopulationGroup crew = land.crew(500.0D, 4);
		land.discover(crew);
		land.runUntilScoutLeaves();
		PopulationGroup scout = land.scout();
		UUID member = scout.members().iterator().next().id();
		assertFalse(land.engine.sawBase(member, PLAYER, 0, 64, 0));
		land.engine.sawSurvivor(member, PLAYER, 0, 64, 0);
		assertTrue(scout.member(member).memories().stream().noneMatch(memory -> memory.kind() == PopulationMemory.Kind.SURVIVOR && memory.hops() == 0),
				"a sighting would send the whole group out searching");
		land.engine.visitOver(scout, 1);
		assertFalse(land.engine.sawBase(member, PLAYER, 0, 64, 0), "nor on the way back");
		PopulationMemory known = crew.leader().memories().stream().filter(memory -> memory.kind() == PopulationMemory.Kind.BASE).findFirst().orElseThrow();
		float before = known.weight();
		long seen = known.observedAt();
		land.run(3.0D);
		assertEquals(before, known.weight());
		assertEquals(seen, known.observedAt());
	}

	@Test
	void anAnnouncedRaidReplacesTheWatch() {
		Land land = new Land(8L);
		PopulationGroup crew = land.crew(500.0D, 8);
		land.discover(crew);
		land.run(0.1D);
		PopulationMemory base = crew.leader().memories().stream().filter(memory -> memory.kind() == PopulationMemory.Kind.BASE).findFirst().orElseThrow();
		land.engine.beginWarning(crew, base);
		PopulationGroup other = land.crew(-500.0D, 4);
		land.discover(other);
		int before = land.signs.size();
		land.run(3.0D);
		assertNull(crew.watch());
		assertEquals(before, land.signs.size(), "nobody whispers while somebody else is shouting");
	}

	@Test
	void aWatchSurvivesARestartOnAnyDay() {
		Land land = new Land(9L);
		land.discover(land.crew(500.0D, 4));
		for (int restart = 0; restart < 60; restart++) {
			land.run(0.3D);
			land.state = PopulationState.fromNbt(land.state.writeNbt(new net.minecraft.nbt.NbtCompound(), null), null);
			land.start();
		}
		assertTrue(land.signs.size() >= 2, "only " + land.signs.size());
		for (int i = 1; i < land.signs.size(); i++) { assertTrue(land.signs.get(i).at() - land.signs.get(i - 1).at() >= 3L * DAY); }
	}

	@Test
	void aSilentLookIsNoPlanForARaid() {
		Land land = new Land(10L);
		land.config.watching.hunterSilentChance = 1.0D;
		PopulationGroup crew = land.crew(40.0D, 8);
		assertTrue(land.engine.spyOn(crew.leaderId(), PLAYER, 0, 64, 0));
		assertEquals(GroupObjective.SPY, crew.objective());
		assertEquals(1, land.state.metric(Metric.SILENT_DISCOVERIES));
		PopulationMemory home = crew.leader().memories().stream().filter(memory -> memory.kind() == PopulationMemory.Kind.BASE).findFirst().orElseThrow();
		assertEquals(PopulationMemory.GLIMPSE, home.weight());
		land.run(0.1D);
		assertFalse(crew.objective() == GroupObjective.SPY, "nobody stays for ever");

		long seen = home.observedAt();
		crew.assign(GroupObjective.ROAM, 40.0D, 0.0D, Long.MAX_VALUE);
		assertTrue(land.engine.spyOn(crew.leaderId(), PLAYER, 0, 64, 0));
		assertEquals(PopulationMemory.GLIMPSE, home.weight(), "looking twice from the same bushes proves nothing more");
		assertEquals(seen, home.observedAt());

		crew.assign(GroupObjective.ROAM, 40.0D, 0.0D, Long.MAX_VALUE);
		land.config.watching.hunterSilentChance = 0.0D;
		assertFalse(land.engine.spyOn(crew.leaderId(), PLAYER, 0, 64, 0), "some are too hot-headed");
		assertEquals(GroupObjective.ROAM, crew.objective());
	}

	@Test
	void whoeverSlipsAwayReallyLeaves() {
		java.util.Map<GroupObjective, Integer> after = new java.util.EnumMap<>(GroupObjective.class);
		for (long seed = 1L; seed <= 200L; seed++) {
			Land land = new Land(seed);
			land.config.watching.hunterSilentChance = 1.0D;
			PopulationGroup lone = land.crew(40.0D, 1);
			assertTrue(land.engine.spyOn(lone.leaderId(), PLAYER, 0, 64, 0));
			land.engine.slipAway(lone);
			after.merge(lone.objective(), 1, Integer::sum);
		}
		assertEquals(java.util.Map.of(GroupObjective.RETREAT, 200), after);

		// On a small island there is no going far, but nobody settles down in front of the house either.
		Land island = new Land(1L);
		island.shore = 220.0D;
		island.config.watching.hunterSilentChance = 1.0D;
		PopulationGroup lone = island.crew(40.0D, 1);
		assertTrue(island.engine.spyOn(lone.leaderId(), PLAYER, 0, 64, 0));
		island.engine.slipAway(lone);
		assertEquals(GroupObjective.RETREAT, lone.objective());
		assertTrue(Math.hypot(lone.targetX(), lone.targetZ()) > 100.0D, "away from the house");
	}

	/** Somebody who has just been teleported far away must not find a land without people or places to go. */
	@Test
	void landIsPeopledAsSoonAsSomebodyArrives() {
		Land land = new Land(3L);
		land.config.watching.hunterSilentChance = 1.0D;
		land.engine.step(100L);
		land.state.groups.clear();
		land.state.regions.clear();
		PopulationGroup lone = land.crew(40.0D, 1);
		assertTrue(land.engine.spyOn(lone.leaderId(), PLAYER, 0, 64, 0));
		land.engine.step(100L);
		assertTrue(land.state.regions.containsKey(PopulationState.regionAt(0.0D, 0.0D)), "nobody waits a minute for that");
		if (lone.objective() == GroupObjective.SPY) { land.engine.slipAway(lone); }
		assertTrue(lone.objective() == GroupObjective.REPORT || lone.objective() == GroupObjective.RETREAT, "but it is " + lone.objective());
	}
}
