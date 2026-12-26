package com.branrod.crossednomad.population;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.SplittableRandom;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.branrod.crossednomad.config.CrossedNomadConfig;
import com.branrod.crossednomad.entity.CrossedArchetype;
import com.branrod.crossednomad.population.NamedCrew.Status;
import com.branrod.crossednomad.population.PopulationState.Flow;
import com.branrod.crossednomad.population.PopulationState.Metric;

/** Food, world age and the history of Named crews, each on the shipped engine without a Minecraft world around it. */
final class EcosystemTest {
	private static final long DAY = PopulationEngine.DAY;
	private static final UUID PLAYER = new UUID(7L, 7L);

	private static final class Land implements PopulationWorld {
		final CrossedNomadConfig config = CrossedNomadConfig.createDefault();
		final SplittableRandom random;
		PopulationState state = new PopulationState();
		PopulationEngine engine;
		int raids;
		List<Survivor> survivors = List.of();

		Land(long seed) {
			this.random = new SplittableRandom(seed);
			start();
		}

		void start() {
			this.engine = new PopulationEngine(this.state, () -> this.config, this, this.random);
			this.engine.setListener(new PopulationEngine.Listener() {
				@Override
				public void raidStarted(PopulationRaid raid, PopulationGroup group) { Land.this.raids++; }
			});
		}

		void reload() {
			net.minecraft.nbt.NbtCompound saved = this.state.writeNbt(new net.minecraft.nbt.NbtCompound(), null);
			this.state = PopulationState.fromNbt(saved, null);
			assertEquals(saved, this.state.writeNbt(new net.minecraft.nbt.NbtCompound(), null), "a save says the same after loading it");
			start();
		}

		@Override
		public double suitability(int x, int z) { return 1.0D; }

		@Override
		public List<Survivor> survivors() { return this.survivors; }

		@Override
		public boolean ticking(double x, double z) { return false; }

		Land empty() {
			for (int x = -4; x <= 4; x++) {
				for (int z = -4; z <= 4; z++) { this.state.regions.put(PopulationState.regionKey(x, z), new PopulationState.Region()); }
			}
			return this;
		}

		PopulationGroup group(double x, double z, CrossedArchetype tier, int size) {
			PopulationGroup group = new PopulationGroup(PopulationSeeder.uuid(this.random), x, z, this.state.clock());
			for (int i = 0; i < size; i++) { PopulationSeeder.add(group, tier, this.random); }
			group.leader();
			this.state.add(group);
			return group;
		}

		/** A band under a Hunter who has seen enough to found a crew. */
		PopulationGroup seasoned(double x, double z, int size) {
			PopulationGroup group = group(x, z, CrossedArchetype.PACK, size - 1);
			PopulationMember hunter = new PopulationMember(PopulationSeeder.uuid(this.random), CrossedArchetype.HUNTER);
			this.state.addMember(group, hunter);
			group.leader = hunter.id();
			hunter.live(40.0D);
			return group;
		}

		void run(double days) {
			for (long tick = 0; tick < days * DAY; tick += 100L) { this.engine.step(100L); }
			assertNull(this.engine.checkConsistency());
		}

		void kill(PopulationGroup group, PopulationMember member) { this.engine.memberDied(member.id(), (int) group.x(), 64, (int) group.z(), PLAYER); }
	}

	@Test
	void landRunsOutAndComesBackSlowly() {
		Land land = new Land(1L).empty();
		PopulationGroup group = land.group(10.0D, 10.0D, CrossedArchetype.PACK, 4);
		GroupEconomy economy = land.engine.economy();
		long here = GroupEconomy.patchAt(10.0D, 10.0D);
		double full = economy.foodIn(here);
		assertTrue(full > 1.0D);

		assertEquals(full, economy.take(group, 10.0D, 10.0D, 1000.0D, 0.0D), 1.0E-9D);
		assertEquals(0.0D, economy.take(group, 10.0D, 10.0D, 1000.0D, 0.0D), 1.0E-9D, "there is nothing left to take");
		land.state.clock += 2L * DAY;
		double later = economy.foodIn(here);
		assertTrue(later > 0.0D && later < full * 0.5D, "after two days " + later + " of " + full);
		land.state.clock += 100L * DAY;
		assertEquals(full, economy.foodIn(here), 1.0E-9D);
		economy.sweep();
		assertTrue(land.state.land.isEmpty(), "recovered land costs nothing to remember");
	}

	@Test
	void whatAPartyCarriesIsTheCampsOnlyOnceItIsBackAndLostIfItIsNot() {
		Land land = new Land(2L).empty();
		PopulationGroup home = land.group(0.0D, 0.0D, CrossedArchetype.HUNTER, 6);
		PopulationCamp camp = new PopulationCamp(home.id(), false, 0.0D, 0.0D);
		land.state.camps.add(camp);
		land.engine.economy().provision(home);
		PopulationGroup party = land.engine.breakAway(home, List.copyOf(home.members().subList(2, 5)));
		party.parent = home.id();
		party.foraging = true;
		GroupEconomy economy = land.engine.economy();
		economy.outfit(party, home, camp);
		double store = camp.food;

		party.x = 400.0D;
		assertTrue(economy.collect(party, home, camp));
		assertEquals(store, camp.food, 0.0D, "it is still out there with them");
		double carried = party.food();
		assertTrue(carried > 0.0D && carried + party.supplies() <= land.config.economy.partyLoad * 3 + 1.0E-9D);
		assertNull(economy.audit());

		double lost = land.state.flow(Flow.LOST, true);
		for (PopulationMember member : List.copyOf(party.members())) { land.kill(party, member); }
		assertEquals(store, camp.food, 0.0D);
		assertEquals(carried, land.state.flow(Flow.LOST, true) - lost, 1.0E-6D);
		assertEquals(1, land.state.metric(Metric.PARTIES_LOST));
		assertNull(economy.audit());
	}

	@Test
	void nothingIsMadeOrLostByLivingSavingAndLoading() {
		Land land = new Land(3L);
		land.survivors = List.of(new PopulationWorld.Survivor(PLAYER, 0.0D, 64.0D, 0.0D));
		land.config.progression.worldAgeOffsetDays = 60;
		for (int stretch = 0; stretch < 12; stretch++) {
			land.run(2.0D);
			land.reload();
			assertNull(land.engine.checkConsistency());
		}
		assertTrue(land.state.flow(Flow.EATEN, true) > 0.0D);
		assertTrue(land.state.metric(Metric.PARTIES_RETURNED) > 0);
	}

	@Test
	void starvingGroupsWeakenAndNeverLearnOfABaseFromIt() {
		int starved = 0;
		for (int seed = 0; seed < 12; seed++) {
			Land land = new Land(seed).empty();
			land.config.economy.landFood = 0.0D;
			land.survivors = List.of(new PopulationWorld.Survivor(PLAYER, 0.0D, 64.0D, 0.0D));
			land.group(700.0D, 0.0D, CrossedArchetype.HUNTER, 10);
			land.run(40.0D);
			starved += land.state.metric(Metric.STARVED);
			assertEquals(0, land.raids, "hunger alone sends nobody to a base");
			assertFalse(land.state.groups().stream().flatMap(group -> group.members().stream()).flatMap(member -> member.memories().stream())
					.anyMatch(memory -> memory.kind() == PopulationMemory.Kind.BASE));
		}
		assertTrue(starved > 12, "starved " + starved);
	}

	@Test
	void aWorldAgesWithoutAnyJump() {
		CrossedNomadConfig.Progression settings = new CrossedNomadConfig.Progression();
		double last = WorldProgression.maturity(settings, 0.0D);
		assertEquals(0.0D, last);
		for (double day = 0.5D; day <= 120.0D; day += 0.5D) {
			double now = WorldProgression.maturity(settings, day);
			assertTrue(now >= last && now - last < 0.012D, "day " + day);
			last = now;
		}
		assertEquals(1.0D, last);
		assertTrue(WorldProgression.maturity(settings, 10.0D) < 0.05D);
	}

	@Test
	void theFirstDaysBelongToTheWeakAndTheWeakNeverDisappear() {
		int[] early = new int[4];
		int[] late = new int[4];
		for (int seed = 0; seed < 8; seed++) {
			Land land = new Land(seed);
			land.survivors = List.of(new PopulationWorld.Survivor(PLAYER, 0.0D, 64.0D, 0.0D));
			land.run(8.0D);
			count(land, early);
			land.run(92.0D);
			count(land, late);
		}
		int before = early[0] + early[1] + early[2] + early[3];
		int after = late[0] + late[1] + late[2] + late[3];
		assertTrue(early[0] > before * 0.85D, "tier 1 on day 8: " + early[0] + " of " + before);
		assertEquals(0, early[3]);
		assertTrue(late[2] + late[3] > 4 * (early[2] + early[3]) + after / 50, "tier 3 and 4 on day 100: " + (late[2] + late[3]) + " of " + after);
		assertTrue(late[0] > after * 0.4D, "tier 1 on day 100: " + late[0] + " of " + after);
		assertTrue(after < before * 1.4D, "age adds nobody: " + before + " to " + after);
	}

	private static void count(Land land, int[] tiers) {
		for (PopulationGroup group : land.state.groups()) { for (PopulationMember member : group.members()) { tiers[member.tier().ordinal()]++; } }
	}

	@Test
	void hardeningChangesPeopleWhoAreThereAndNobodyInFrontOfAPlayer() {
		Land land = new Land(5L).empty();
		land.config.progression.worldAgeOffsetDays = 100;
		PopulationGroup far = land.group(500.0D, 0.0D, CrossedArchetype.SCATTERED, 20);
		PopulationGroup seen = land.group(0.0D, 0.0D, CrossedArchetype.SCATTERED, 20);
		for (PopulationGroup group : List.of(far, seen)) { for (PopulationMember member : group.members()) { member.live(30.0D); } }
		for (PopulationMember member : seen.members()) { member.markPhysical(); }
		for (int day = 0; day < 30; day++) {
			int before = (int) far.members().stream().filter(member -> member.tier() == CrossedArchetype.SCATTERED).count();
			land.engine.progression().harden(1.0D);
			int now = (int) far.members().stream().filter(member -> member.tier() == CrossedArchetype.SCATTERED).count();
			assertTrue(before - now <= 2, "a few at a time, not " + (before - now));
		}
		assertEquals(40, land.state.population());
		assertTrue(far.members().stream().anyMatch(member -> member.tier() == CrossedArchetype.PACK));
		assertTrue(seen.members().stream().allMatch(member -> member.tier() == CrossedArchetype.SCATTERED));
	}

	@Test
	void aCrewIsFoundedByPeopleWhoAlreadyExistAndOnlySoOften() {
		Set<String> names = new HashSet<>();
		Land land = new Land(6L).empty();
		land.config.progression.worldAgeOffsetDays = 50;
		for (int i = 0; i < 12; i++) { land.seasoned(i * 150.0D - 900.0D, 0.0D, 8); }
		int heads = land.state.population();
		for (int i = 0; i < 4000; i++) { land.engine.chronicle().considerFounding(1.0D); }
		assertEquals(heads, land.state.population());
		assertEquals(Math.min(land.config.namedCrews.maxActiveCrews, land.config.namedCrews.maxNewCrewsPer100Days), land.state.crews().size());
		for (NamedCrew crew : land.state.crews()) {
			assertTrue(names.add(crew.name()));
			assertEquals(8, crew.riding());
			assertEquals(CrossedArchetype.NAMED_CREW, land.state.group(crew.group()).leader().tier());
			assertEquals(crew.leader(), land.state.group(crew.group()).leaderId());
		}
		assertNull(land.engine.checkConsistency());
	}

	@Test
	void aCrewOutlivesItsLeaderAndTheServerAndEndsWithItsLastMember() {
		Land land = new Land(8L).empty();
		PopulationGroup group = land.seasoned(0.0D, 0.0D, 6);
		PopulationMember second = group.members().getFirst();
		second.harden(CrossedArchetype.HUNTER);
		NamedCrew crew = land.engine.chronicle().found(group);
		assertNotNull(crew);
		UUID id = crew.id();
		String name = crew.name();
		UUID first = crew.leader();
		land.kill(group, group.member(first));
		land.engine.chronicle().review();
		assertEquals(Status.ACTIVE, crew.status());
		assertEquals(second.id(), crew.leader());
		assertEquals(2, crew.reigns().size());
		assertTrue(crew.reigns().getFirst().died());
		assertEquals(1, crew.grudges().get(PLAYER));

		land.reload();
		crew = land.state.crew(id);
		assertEquals(name, crew.name());
		assertEquals(second.id(), crew.leader());
		assertEquals(6, crew.roster().size());

		group = land.state.group(crew.group());
		for (PopulationMember member : List.copyOf(group.members())) { land.kill(group, member); }
		assertEquals(Status.ELIMINATED, crew.status());
		land.group(0.0D, 0.0D, CrossedArchetype.HUNTER, 8);
		land.run(20.0D);
		assertEquals(Status.ELIMINATED, land.state.crew(id).status());
		assertTrue(land.state.groups().stream().noneMatch(other -> id.equals(other.crewId)));
	}

	@Test
	void aTrailGoesColdAndOnlyANewSightingWarmsItUp() {
		Land land = new Land(9L).empty();
		PopulationGroup group = land.seasoned(0.0D, 0.0D, 6);
		NamedCrew crew = land.engine.chronicle().found(group);
		PopulationMember leader = group.leader();
		assertTrue(crew.leads().isEmpty(), "they know of nobody until somebody has seen somebody");
		sighting(leader, 300, land.state.clock);
		land.engine.chronicle().tend(group);
		assertEquals(1, crew.leads().size());
		assertEquals(300, crew.leads().getFirst().x());

		for (int search = 0; search < land.config.namedCrews.searchesPerLead; search++) {
			group.subjectDiscovery = PLAYER;
			land.engine.chronicle().searchedInVain(group);
		}
		assertTrue(crew.leads().isEmpty());
		assertEquals(1, crew.trailsLost());
		land.state.clock += 100L;
		land.engine.chronicle().tend(group);
		assertTrue(crew.leads().isEmpty(), "what they already looked into is no news");

		leader.memories().clear();
		sighting(leader, -200, land.state.clock);
		land.engine.chronicle().tend(group);
		assertEquals(1, crew.trailsRegained());
		assertEquals(-200, crew.leads().getFirst().x());
		land.state.clock += 40L * DAY;
		leader.memories().clear();
		crew.temper = NamedCrew.Temper.GREEDY;
		land.engine.chronicle().tend(group);
		assertTrue(crew.leads().isEmpty(), "and after a month nobody remembers");
	}

	private static void sighting(PopulationMember member, int x, long at) {
		member.memories().add(new PopulationMemory(UUID.randomUUID(), PopulationMemory.Kind.SURVIVOR, member.id(), PLAYER, x, 64, 0, at, 0, 1.0F, 0));
	}

	@Test
	void aBeatenCrewTakesItsTime() {
		Land land = new Land(10L).empty();
		PopulationGroup group = land.seasoned(0.0D, 0.0D, 8);
		land.engine.chronicle().found(group);
		assertFalse(land.engine.chronicle().regrouping(group));
		land.engine.chronicle().beaten(group, 0.5D);
		land.state.clock += 15L * DAY;
		assertTrue(land.engine.chronicle().regrouping(group));
		land.state.clock += 2L * DAY;
		assertFalse(land.engine.chronicle().regrouping(group));
	}
}
