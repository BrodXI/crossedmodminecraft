package com.branrod.crossednomad.population;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.SplittableRandom;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.branrod.crossednomad.camp.CampActivity;
import com.branrod.crossednomad.config.CrossedNomadConfig;
import com.branrod.crossednomad.entity.CrossedArchetype;
import com.branrod.crossednomad.population.PopulationState.Metric;

/** A camp is lived in whether or not anybody looks: people leave, come back, and are never counted twice. */
final class CampEngineTest {
	private static final long DAY = PopulationEngine.DAY;

	private static final class Land implements PopulationWorld {
		final CrossedNomadConfig config = CrossedNomadConfig.createDefault();
		final SplittableRandom random;
		PopulationState state = new PopulationState();
		PopulationEngine engine;
		int returned;

		Land(long seed) {
			this.random = new SplittableRandom(seed);
			for (int x = -4; x <= 4; x++) {
				for (int z = -4; z <= 4; z++) { this.state.regions.put(PopulationState.regionKey(x, z), new PopulationState.Region()); }
			}
			start();
		}

		void start() {
			this.engine = new PopulationEngine(this.state, () -> this.config, this, this.random);
			this.engine.setListener(new PopulationEngine.Listener() {
				@Override
				public void partyReturned(PopulationGroup party, PopulationGroup home) { Land.this.returned++; }
			});
		}

		PopulationGroup crew(int size) {
			PopulationGroup crew = new PopulationGroup(PopulationSeeder.uuid(this.random), 0.0D, 0.0D, 0L);
			for (int i = 0; i < size; i++) { PopulationSeeder.add(crew, i < size / 2 ? CrossedArchetype.NAMED_CREW : CrossedArchetype.HUNTER, this.random); }
			crew.crew = true;
			crew.leader();
			this.state.add(crew);
			return crew;
		}

		/** Scattered on the road, without anybody who plans. */
		PopulationGroup band(int size) {
			PopulationGroup band = new PopulationGroup(PopulationSeeder.uuid(this.random), 0.0D, 0.0D, 0L);
			for (int i = 0; i < size; i++) { PopulationSeeder.add(band, CrossedArchetype.PACK, this.random); }
			band.leader();
			this.state.add(band);
			return band;
		}

		/** Their camp, with a site out in the world and all of them there. */
		PopulationCamp lived(PopulationGroup group) {
			for (int step = 0; step < 60000; step++) {
				this.engine.step(100L);
				PopulationCamp camp = this.engine.campOf(group);
				if (camp != null && this.engine.athome(group, camp)) {
					camp.built = true;
					return camp;
				}
			}
			throw new AssertionError("no camp in all that time");
		}

		PopulationGroup party() {
			for (int step = 0; step < 6000; step++) {
				this.engine.step(100L);
				for (PopulationGroup group : this.state.groups()) {
					if (group.foraging() && group.objective() == GroupObjective.SCAVENGE) { return group; }
				}
			}
			throw new AssertionError("nobody went scavenging in 25 days");
		}

		@Override
		public double suitability(int x, int z) { return 1.0D; }

		@Override
		public List<Survivor> survivors() { return List.of(); }

		@Override
		public boolean ticking(double x, double z) { return false; }
	}

	@Test
	void theCampIsSometimesFullSometimesNearlyEmptyAndNobodyIsLost() {
		Set<Integer> occupancies = new HashSet<>();
		Set<Long> hours = new HashSet<>();
		int full = 0;
		int steps = 0;
		for (int seed = 0; seed < 12; seed++) {
			Land land = new Land(seed);
			PopulationGroup crew = land.crew(9);
			boolean[] was = {false};
			for (long tick = 0; tick < 10L * DAY; tick += 100L) {
				land.engine.step(100L);
				assertEquals(9, land.state.population(), "scavenging neither kills nor breeds");
				PopulationCamp camp = land.engine.campOf(crew);
				if (camp == null) { continue; }
				boolean out = land.engine.away(crew) > 0;
				if (out && !was[0]) { hours.add(Math.floorMod(land.state.clock(), DAY) / 2000L); }
				was[0] = out;
				int here = 0;
				for (PopulationGroup group : land.state.groups()) {
					if (land.engine.athome(group, camp)) { here += group.size(); }
				}
				occupancies.add(here);
				if (here == 9) { full++; }
				steps++;
			}
			assertNull(land.engine.checkConsistency());
			assertTrue(land.state.metric(Metric.PARTIES_SENT) >= 8, "parties leave every day, only " + land.state.metric(Metric.PARTIES_SENT));
			assertTrue(land.returned >= land.state.metric(Metric.PARTIES_SENT) - 3, "and they come home");
		}
		assertTrue(occupancies.contains(0) && occupancies.contains(9) && (occupancies.contains(1) || occupancies.contains(2)), "seen " + occupancies);
		assertTrue(full > steps / 6 && full < steps * 5 / 6, "everybody together " + full + " of " + steps);
		assertTrue(hours.size() >= 8, "no fixed hour for leaving, but only " + hours);
	}

	/** Lava in the camp: they take what they can carry, never come back to it and settle somewhere else in time. */
	@Test
	void aCampWithLavaInItIsLeftForGood() {
		int settled = 0;
		for (int seed = 0; seed < 8; seed++) {
			for (boolean simple : new boolean[] {false, true}) {
				Land land = new Land(seed);
				PopulationGroup crew = simple ? land.band(6) : land.crew(9);
				PopulationCamp camp = land.lived(crew);
				double x = camp.x(), z = camp.z();
				land.engine.lavaIn(camp);
				assertTrue(camp.abandoned() && camp.scorched() && land.engine.campOf(crew) == null, "nobody lives there any more");
				assertTrue(crew.objective().travels() && Math.hypot(crew.targetX() - x, crew.targetZ() - z) > 64.0D, "on their way to somewhere else, not " + crew.objective());
				land.state = PopulationState.fromNbt(land.state.writeNbt(new net.minecraft.nbt.NbtCompound(), null), null);
				land.start();
				crew = land.state.group(crew.id());
				assertTrue(land.state.camps().stream().anyMatch(PopulationCamp::scorched), "a save remembers");
				PopulationCamp next = null;
				for (long tick = 0; tick < 40L * DAY && next == null; tick += 100L) {
					land.engine.step(100L);
					for (PopulationCamp other : land.state.camps()) {
						if (other.scorched()) { assertTrue(other.abandoned(), "nobody moves back in"); continue; }
						assertTrue(Math.hypot(other.x() - x, other.z() - z) > 48.0D, "right next to the lava");
						if (land.state.group(crew.id()) == crew && land.engine.campOf(crew) == other) { next = other; }
					}
				}
				if (next != null) { settled++; }
				assertNull(land.engine.checkConsistency());
			}
		}
		assertTrue(settled >= 12, "only " + settled + " of 16 found another place in 40 days");
	}

	/** The bold go after whoever they saw there, the others only leave. Without having seen anybody nobody knows whom to go after. */
	@Test
	void whoeverWasSeenPouringItIsHuntedByTheBold() {
		int hunting = 0;
		for (int seed = 0; seed < 30; seed++) {
			Land land = new Land(seed);
			PopulationGroup crew = land.crew(9);
			PopulationCamp camp = land.lived(crew);
			UUID player = UUID.randomUUID();
			int x = (int) camp.x() + 12, z = (int) camp.z() - 9;
			// Seen long ago is no reason to blame anybody.
			boolean lately = seed % 3 != 0;
			land.engine.sawSurvivor(crew.leader().id(), player, x, 64, z);
			if (!lately) { land.state.clock += 5000L; }
			land.engine.lavaIn(camp);
			assertTrue(camp.abandoned());
			if (crew.objective() == GroupObjective.INVESTIGATE) {
				assertTrue(lately, "nobody was there");
				assertTrue(crew.targetX() == x && crew.targetZ() == z, "to where they saw them");
				hunting++;
			}
		}
		assertTrue(hunting >= 6 && hunting <= 19, hunting + " of 20 went after the player");
	}

	@Test
	void aPartyOnItsWaySurvivesARestart() {
		Land land = new Land(3L);
		PopulationGroup crew = land.crew(8);
		PopulationGroup party = land.party();
		int size = party.size();
		land.state = PopulationState.fromNbt(land.state.writeNbt(new net.minecraft.nbt.NbtCompound(), null), null);
		land.start();
		PopulationGroup same = land.state.group(party.id());
		assertTrue(same.foraging() && same.size() == size && crew.id().equals(same.parent()));
		assertNotNull(land.engine.campOf(land.state.group(crew.id())));
		for (int step = 0; step < 600 && land.returned == 0; step++) { land.engine.step(100L); }
		assertTrue(land.returned > 0, "they must still find their way home");
		assertEquals(8, land.state.population());
	}

	@Test
	void whoeverComesHomeToNobodyInheritsTheCamp() {
		Land land = new Land(4L);
		PopulationGroup crew = land.crew(8);
		PopulationGroup party = land.party();
		PopulationCamp camp = land.engine.campOf(crew);
		for (PopulationMember member : List.copyOf(crew.members())) { land.engine.memberDied(member.id(), 0, 64, 0); }
		for (int step = 0; step < 40; step++) { land.engine.step(100L); }
		PopulationGroup heirs = land.state.groupOf(party.members().get(0).id());
		assertFalse(heirs.foraging());
		assertEquals(heirs.id(), camp.owner());
	}

	@Test
	void aPartyThatHasToThinkAgainAfterItsHomeIsGoneInheritsTheCampToo() {
		Land land = new Land(31L);
		PopulationGroup crew = land.crew(9);
		PopulationGroup party = land.party();
		land.state.groups.remove(crew.id());
		land.engine.chooseRoutine(party);
		assertFalse(party.foraging(), "nobody is left to forage for");
		assertEquals(party.id(), land.engine.campOf(party).owner);
		land.engine.step(100L);
	}

	@Test
	void anAttackWaitsForThoseWhoAreOut() {
		Land land = new Land(5L);
		PopulationGroup crew = land.crew(9);
		PopulationGroup party = land.party();
		UUID survivor = new UUID(1L, 1L);
		land.engine.sawBase(crew.leaderId(), survivor, 700, 64, 0);
		while (land.state.groups.get(party.id()) == party) {
			assertEquals(0, land.state.metric(Metric.RAIDS_LAUNCHED) + land.state.metric(Metric.WARNINGS_BEGUN), "not while somebody is still out");
			land.engine.step(100L);
		}
	}

	@Test
	void withoutCampsNothingChanges() {
		Land land = new Land(6L);
		land.config.camps.campsEnabled = false;
		land.crew(9);
		for (long tick = 0; tick < 10L * DAY; tick += 100L) { land.engine.step(100L); }
		assertTrue(land.state.camps().isEmpty());
		assertEquals(0, land.state.metric(Metric.PARTIES_SENT));
	}

	private static CampRoutine.Situation at(long hour, CampRoutine.Mood mood, CrossedArchetype tier, boolean wary) {
		return new CampRoutine.Situation(hour, mood, tier, false, false, 0.5D, 7, false, wary, true, CampActivity.NONE);
	}

	private static Map<CampActivity, Integer> draw(CampRoutine.Situation now) {
		SplittableRandom random = new SplittableRandom(9L);
		Map<CampActivity, Integer> counts = new EnumMap<>(CampActivity.class);
		for (int i = 0; i < 4000; i++) { counts.merge(CampRoutine.choose(now, random), 1, Integer::sum); }
		return counts;
	}

	@Test
	void whatTheyDoFollowsTheHourAndTheMoodWithoutATimetable() {
		Map<CampActivity, Integer> noon = draw(at(6000L, CampRoutine.Mood.EVERYDAY, CrossedArchetype.HUNTER, false));
		Map<CampActivity, Integer> late = draw(at(19000L, CampRoutine.Mood.EVERYDAY, CrossedArchetype.HUNTER, false));
		Map<CampActivity, Integer> feast = draw(at(13500L, CampRoutine.Mood.GATHERING, CrossedArchetype.HUNTER, false));
		Map<CampActivity, Integer> wary = draw(at(13500L, CampRoutine.Mood.EVERYDAY, CrossedArchetype.HUNTER, true));
		assertTrue(noon.size() >= 14 && late.size() >= 14, "always a mixture: " + noon.keySet());
		noon.values().forEach(count -> assertTrue(count < 1000, "nothing dominates an ordinary day: " + noon));
		assertTrue(late.get(CampActivity.SLEEP) > 1.5D * noon.get(CampActivity.SLEEP));
		assertTrue(feast.get(CampActivity.SIT) + feast.get(CampActivity.EAT) > 2200, "everybody round the fire: " + feast);
		assertTrue(wary.getOrDefault(CampActivity.SLEEP, 0) + wary.getOrDefault(CampActivity.WORSHIP, 0) < 60);
		assertEquals(null, draw(at(6000L, CampRoutine.Mood.EVERYDAY, CrossedArchetype.SCATTERED, false)).get(CampActivity.PLAN));
		assertEquals(EnumSet.allOf(CampActivity.class).size(), CampActivity.values().length);
	}

	@Test
	void whoCannotGetThereLooksElsewhereOrGoesHomeAndDoesNotStandAbout() {
		int elsewhere = 0;
		for (int seed = 0; seed < 40; seed++) {
			Land land = new Land(seed);
			land.crew(11);
			PopulationGroup party = land.party();
			double x = party.targetX();
			double z = party.targetZ();
			land.engine.giveUpErrand(party);
			assertTrue(party.objective() == GroupObjective.SCAVENGE || party.objective() == GroupObjective.HAUL, "not " + party.objective());
			if (party.objective() == GroupObjective.SCAVENGE) {
				elsewhere++;
				assertTrue(x != party.targetX() || z != party.targetZ(), "the same place again");
			}
			for (int tries = 0; tries < 60 && party.objective() == GroupObjective.SCAVENGE; tries++) { land.engine.giveUpErrand(party); }
			assertTrue(party.objective() == GroupObjective.HAUL, "in the end they go home");
		}
		assertTrue(elsewhere > 15 && elsewhere < 40, elsewhere + " of 40 tried elsewhere");
	}
}
