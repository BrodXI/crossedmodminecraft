package com.branrod.crossednomad.population;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.branrod.crossednomad.config.CrossedNomadConfig;
import com.branrod.crossednomad.entity.CrossedArchetype;
import com.branrod.crossednomad.population.PopulationState.Metric;

/** The more of them a survivor kills, the harder they come back; after two raids survived the strongest take it over. */
final class PopulationHeatTest {
	private static final long DAY = PopulationEngine.DAY;
	private static final UUID PLAYER = new UUID(7L, 7L);

	private static final class Land implements PopulationWorld {
		final CrossedNomadConfig config = CrossedNomadConfig.createDefault();
		final SplittableRandom random;
		PopulationState state = new PopulationState();
		PopulationEngine engine;

		Land(long seed) {
			this.random = new SplittableRandom(seed);
			for (int x = -4; x <= 4; x++) {
				for (int z = -4; z <= 4; z++) { this.state.regions.put(PopulationState.regionKey(x, z), new PopulationState.Region()); }
			}
			start();
		}

		void start() { this.engine = new PopulationEngine(this.state, () -> this.config, this, this.random); }

		PopulationGroup group(double x, CrossedArchetype tier, int size) {
			PopulationGroup group = new PopulationGroup(PopulationSeeder.uuid(this.random), x, 0.0D, this.state.clock());
			for (int i = 0; i < size; i++) { PopulationSeeder.add(group, tier, this.random); }
			group.crew = tier == CrossedArchetype.NAMED_CREW;
			group.leader();
			this.state.add(group);
			return group;
		}

		void kill(PopulationGroup group, int count, UUID killer) {
			for (PopulationMember member : new ArrayList<>(group.members()).subList(0, count)) { this.engine.memberDied(member.id(), 0, 64, 0, killer); }
		}

		/** A raid that reaches the survivor and is beaten off. */
		void beaten(PopulationGroup group) {
			PopulationRaid raid = this.engine.orderRaid(group, PLAYER, 0, 64, 0);
			assertNotNull(raid);
			this.engine.encounterStarted(group.leaderId());
			this.engine.finishRaid(raid.id(), PopulationRaid.Outcome.REPELLED);
		}

		void run(double days) {
			for (long tick = 0; tick < days * DAY; tick += 100L) { this.engine.step(100L); }
			assertEquals(null, this.engine.checkConsistency());
		}

		@Override
		public long timeOfDay(long clock) { return clock; }

		@Override
		public double suitability(int x, int z) { return 1.0D; }

		@Override
		public List<Survivor> survivors() { return List.of(); }

		@Override
		public boolean ticking(double x, double z) { return false; }
	}

	private static PopulationMemory base(int failed) {
		return new PopulationMemory(new UUID(1L, 1L), PopulationMemory.Kind.BASE, new UUID(2L, 2L), PLAYER, 0, 64, 0, 0L, 0, 1.0F, failed);
	}

	private static RaidJudgement judge(double heat, boolean takenOver, int failed, int members, double danger, int recruited) {
		CrossedNomadConfig config = CrossedNomadConfig.createDefault();
		return RaidJudgement.judge(base(failed), DAY, 14.0D, members, 600.0D, danger, 0.4D, 2, recruited, false, config.raids, config.heat, heat, takenOver);
	}

	@Test
	void everyKillRaisesTheHeatAndTimeCoolsIt() {
		Land land = new Land(1L);
		PopulationGroup pack = land.group(3000.0D, CrossedArchetype.PACK, 20);
		assertEquals(0.0D, land.engine.heat(PLAYER));
		land.kill(pack, 3, PLAYER);
		double few = land.engine.heat(PLAYER);
		land.kill(pack, 9, PLAYER);
		double many = land.engine.heat(PLAYER);
		assertTrue(few > 0.1D && many > 2.0D * few && many < 1.0D, few + " then " + many);
		land.kill(pack, 4, null);
		assertEquals(many, land.engine.heat(PLAYER), "nobody blames the player for what a fall did");
		assertEquals(0.0D, land.engine.heat(new UUID(8L, 8L)), "nor one player for another");
		land.state.clock += 40L * DAY;
		assertTrue(land.engine.heat(PLAYER) < 0.05D, "still " + land.engine.heat(PLAYER));
	}

	@Test
	void raidersWhoDieAnyhowCountAgainstTheOneTheyCameFor() {
		Land land = new Land(2L);
		PopulationGroup crew = land.group(500.0D, CrossedArchetype.HUNTER, 10);
		assertNotNull(land.engine.orderRaid(crew, PLAYER, 0, 64, 0));
		land.kill(crew, 2, null);
		assertEquals(2.0D, land.engine.lostTo(PLAYER), 0.01D);
	}

	@Test
	void theDeadFrightenACalmLeaderAndDriveAnAngryOne() {
		assertEquals(RaidJudgement.Decision.POSTPONE, judge(0.0D, false, 0, 14, 6.0D, 2).decision());
		assertEquals(RaidJudgement.Decision.ATTACK, judge(0.8D, false, 0, 14, 6.0D, 2).decision());
		assertEquals(RaidJudgement.Decision.RECRUIT, judge(0.8D, false, 0, 7, 0.0D, 0).decision(), "they come with more");
		assertEquals(RaidJudgement.Decision.ATTACK, judge(0.8D, false, 0, 7, 0.0D, 2).decision(), "but do not wait for ever");
	}

	@Test
	void onlyAGrudgeBringsThemBackToABaseThatBeatThemTwice() {
		assertEquals(RaidJudgement.Decision.ABANDON, judge(0.8D, false, 2, 14, 0.0D, 2).decision());
		assertEquals(RaidJudgement.Decision.ABANDON, judge(0.0D, true, 2, 14, 0.0D, 2).decision());
		assertEquals(RaidJudgement.Decision.ATTACK, judge(0.8D, true, 2, 14, 0.0D, 2).decision());
	}

	@Test
	void anAngryCrewRestsLessAndComesInGreaterNumbers() {
		long[] rest = new long[2];
		int[] raiders = new int[2];
		for (int angry = 0; angry < 2; angry++) {
			Land land = new Land(3L);
			if (angry == 1) { land.kill(land.group(3000.0D, CrossedArchetype.PACK, 40), 40, PLAYER); }
			PopulationGroup crew = land.group(500.0D, CrossedArchetype.HUNTER, 30);
			PopulationRaid raid = land.engine.orderRaid(crew, PLAYER, 0, 64, 0);
			raiders[angry] = raid.initialMembers();
			land.random.split();
			land.engine.finishRaid(raid.id(), PopulationRaid.Outcome.ABORTED);
			rest[angry] = crew.recoveringUntil() - land.state.clock();
		}
		assertEquals(16, raiders[0]);
		assertTrue(raiders[1] >= 22 && raiders[1] <= 24, "came with " + raiders[1]);
		assertTrue(rest[1] <= 14.0D * 0.7D * 0.6D * DAY, "rests " + rest[1] / (double) DAY);
	}

	@Test
	void afterTwoSurvivedRaidsTheNamedCrewTakesOver() {
		int raided = 0;
		for (int seed = 0; seed < 20; seed++) {
			Land land = new Land(seed);
			land.config.population.replenishPerDay = 0.0D;
			PopulationGroup hunters = land.group(300.0D, CrossedArchetype.HUNTER, 8);
			PopulationGroup named = land.group(900.0D, CrossedArchetype.NAMED_CREW, 10);
			land.kill(land.group(3000.0D, CrossedArchetype.PACK, 25), 25, PLAYER);
			assertTrue(land.engine.sawBase(hunters.leaderId(), PLAYER, 0, 64, 0));

			land.beaten(hunters);
			assertEquals(1, land.engine.raidsWithstood(0, 0));
			assertFalse(hunters.objective() == GroupObjective.REPORT, "once is not enough");
			land.beaten(hunters);
			assertEquals(2, land.engine.raidsWithstood(0, 0));
			assertEquals(GroupObjective.REPORT, hunters.objective());
			assertEquals(named.territoryX, hunters.targetX(), 1.0D, "they go to the named crew");
			assertTrue(named.leader().memories().stream().noneMatch(memory -> memory.kind() == PopulationMemory.Kind.BASE), "which knows nothing yet");

			land.state.metrics.clear();
			land.run(12.0D);
			if (land.state.metric(Metric.WARNINGS_BEGUN) + land.state.metric(Metric.RAIDS_LAUNCHED) > 0) { raided++; }
		}
		assertTrue(raided >= 14, "the named crew went after the base in " + raided + " of 20");
	}

	@Test
	void anUntouchedOrLostBaseIsNotTakenOver() {
		Land land = new Land(4L);
		PopulationGroup hunters = land.group(300.0D, CrossedArchetype.HUNTER, 8);
		land.group(900.0D, CrossedArchetype.NAMED_CREW, 10);
		land.beaten(hunters);
		land.kill(land.group(3000.0D, CrossedArchetype.PACK, 10), 10, PLAYER);
		double before = land.engine.lostTo(PLAYER);
		PopulationRaid raid = land.engine.orderRaid(hunters, PLAYER, 0, 64, 0);
		land.engine.finishRaid(raid.id(), PopulationRaid.Outcome.ABORTED);
		assertEquals(1, land.engine.raidsWithstood(0, 0), "a raid that never arrived was not survived");
		raid = land.engine.orderRaid(hunters, PLAYER, 0, 64, 0);
		land.engine.encounterStarted(hunters.leaderId());
		land.engine.finishRaid(raid.id(), PopulationRaid.Outcome.SUCCEEDED);
		assertEquals(0, land.engine.raidsWithstood(0, 0), "they had their revenge");
		assertEquals(before / 2.0D, land.engine.lostTo(PLAYER), 0.01D);
	}

	@Test
	void theGrudgeSurvivesARestart() {
		Land land = new Land(5L);
		land.kill(land.group(3000.0D, CrossedArchetype.PACK, 8), 8, PLAYER);
		PopulationGroup hunters = land.group(300.0D, CrossedArchetype.HUNTER, 8);
		land.beaten(hunters);
		double heat = land.engine.heat(PLAYER);
		land.state = PopulationState.fromNbt(land.state.writeNbt(new net.minecraft.nbt.NbtCompound(), null), null);
		land.start();
		assertEquals(heat, land.engine.heat(PLAYER), 1.0E-9D);
		assertEquals(1, land.engine.raidsWithstood(20, 20));
	}

	@Test
	void howeverAngryNobodyRaidsABaseNobodyKnows() {
		for (int seed = 0; seed < 4; seed++) {
			Land land = new Land(seed);
			land.kill(land.group(3000.0D, CrossedArchetype.PACK, 60), 60, PLAYER);
			land.group(500.0D, CrossedArchetype.NAMED_CREW, 12);
			land.group(-500.0D, CrossedArchetype.HUNTER, 12);
			land.run(40.0D);
			assertEquals(0, land.state.metric(Metric.RAIDS_LAUNCHED) + land.state.metric(Metric.WARNINGS_BEGUN));
		}
	}
}
