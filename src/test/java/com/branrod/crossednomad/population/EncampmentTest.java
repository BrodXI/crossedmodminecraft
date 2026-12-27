package com.branrod.crossednomad.population;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.SplittableRandom;
import java.util.TreeMap;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.branrod.crossednomad.camp.CampActivity;
import com.branrod.crossednomad.camp.CampPlan;
import com.branrod.crossednomad.camp.CampPlan.Column;
import com.branrod.crossednomad.camp.CampPlan.Part;
import com.branrod.crossednomad.camp.CampPosture;
import com.branrod.crossednomad.config.CrossedNomadConfig;
import com.branrod.crossednomad.entity.CrossedArchetype;
import com.branrod.crossednomad.population.PopulationState.Metric;
import com.branrod.crossednomad.population.SurvivalSimulation.Survivor;
import com.branrod.crossednomad.settlement.EncampmentStay;
import com.branrod.crossednomad.settlement.Settlement;
import com.branrod.crossednomad.structure.ActivitySpot;
import com.branrod.crossednomad.structure.BlueprintCheck;
import com.branrod.crossednomad.structure.DrawnBlueprint;
import com.branrod.crossednomad.structure.StructurePiece;
import com.branrod.crossednomad.structure.Structures;
import com.branrod.crossednomad.structure.design.Encampment;

import net.minecraft.nbt.NbtCompound;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;

/** The lower tier: what it looks like on paper, who stops where and for how long, and that nothing else changes over it. */
final class EncampmentTest {
	private static final long DAY = PopulationEngine.DAY;
	private static final int SEEDS = 250;
	private static final List<String> DESIGNS = List.of(Encampment.SCATTERED, Encampment.PACK);

	private static final class Land implements PopulationWorld {
		final CrossedNomadConfig config = CrossedNomadConfig.createDefault();
		final SplittableRandom random;
		PopulationState state = new PopulationState();
		PopulationEngine engine;

		Land(long seed) {
			this.random = new SplittableRandom(seed);
			for (int x = -4; x <= 4; x++) { for (int z = -4; z <= 4; z++) { this.state.regions.put(PopulationState.regionKey(x, z), new PopulationState.Region()); } }
			start();
		}

		void start() { this.engine = new PopulationEngine(this.state, () -> this.config, this, this.random); }

		void reload() {
			NbtCompound saved = this.state.writeNbt(new NbtCompound(), null);
			this.state = PopulationState.fromNbt(saved, null);
			assertEquals(saved, this.state.writeNbt(new NbtCompound(), null), "a save says the same after loading it");
			start();
		}

		PopulationGroup band(CrossedArchetype tier, int size) {
			PopulationGroup group = new PopulationGroup(PopulationSeeder.uuid(this.random), 0.0D, 0.0D, this.state.clock());
			for (int i = 0; i < size; i++) { PopulationSeeder.add(group, tier, this.random); }
			group.leader();
			this.state.add(group);
			return group;
		}

		void step() { this.engine.step(100L); }

		/** Until this band has a place to stop at. */
		PopulationCamp stops(PopulationGroup band) {
			for (int step = 0; step < 60 * DAY / 100L; step++) {
				step();
				PopulationCamp camp = this.engine.campOf(band);
				if (camp != null) { return camp; }
			}
			throw new AssertionError("they did not stop anywhere in 60 days");
		}

		@Override public double suitability(int x, int z) { return 1.0D; }
		@Override public List<Survivor> survivors() { return List.of(); }
		@Override public boolean ticking(double x, double z) { return false; }
	}

	// ---------------------------------------------------------------- on paper

	private static DrawnBlueprint draw(String design, int seed) { return Structures.draw(design, seed * 7919 - 300); }

	private static boolean open(DrawnBlueprint print, int x, int z) {
		for (int y = 0; y < 2; y++) {
			StructurePiece there = print.cells().get(new BlockPos(x, y, z));
			if (there != null && there.solid()) { return false; }
		}
		return true;
	}

	private static Set<Column> walk(DrawnBlueprint print, Vec3d from) {
		Set<Column> reached = new HashSet<>();
		ArrayDeque<Column> open = new ArrayDeque<>();
		Column first = new Column(MathHelper.floor(from.x), MathHelper.floor(from.z));
		reached.add(first);
		open.add(first);
		while (!open.isEmpty()) {
			Column at = open.poll();
			for (Direction side : Direction.Type.HORIZONTAL) {
				Column next = new Column(at.x() + side.getOffsetX(), at.z() + side.getOffsetZ());
				if (Math.hypot(next.x(), next.z()) <= print.reach() + 6.0D && open(print, next.x(), next.z()) && reached.add(next)) { open.add(next); }
			}
		}
		return reached;
	}

	@Test
	void everyDrawingWorksFromWhicheverSideOneComes() {
		for (String design : DESIGNS) {
			Set<Set<BlockPos>> kinds = new HashSet<>();
			for (int seed = 0; seed < SEEDS; seed++) {
				DrawnBlueprint print = draw(design, seed);
				assertEquals(List.of(), BlueprintCheck.problems(print), design + " " + seed);
				kinds.add(new HashSet<>(print.cells().keySet()));
				assertTrue(print.fronts().size() >= 6, "more than one way in");
				for (Vec3d front : print.fronts()) {
					Set<Column> reached = walk(print, front);
					for (Column at : print.yard()) { assertTrue(!open(print, at.x(), at.z()) || reached.contains(at), design + " " + seed + ": nobody gets from " + front + " to " + at); }
				}
			}
			assertTrue(kinds.size() > SEEDS - 5, design + " comes in only " + kinds.size() + " kinds");
		}
	}

	/**
	 * Whoever leaves goes to the front first, for as long as they are on the ground of the camp. A front too close to it is
	 * reached while they still are, and there they stood for good.
	 */
	@Test
	void whoeverStandsInFrontIsOutside() {
		for (String design : DESIGNS) {
			for (int seed = 0; seed < SEEDS; seed++) {
				DrawnBlueprint print = draw(design, seed);
				for (Vec3d front : print.fronts()) {
					for (int i = 0; i < 16; i++) { for (double off : new double[] {0.0D, 1.5D, 3.0D}) {
						double x = front.x + Math.cos(i * Math.PI / 8.0D) * off;
						double z = front.z + Math.sin(i * Math.PI / 8.0D) * off;
						assertFalse(print.grounds(x, z), design + " " + seed + ": three steps from " + front + " one is still in the camp");
					} }
				}
			}
		}
	}

	/** Seen from the fire there is open land in most directions, and nothing is closed. */
	@Test
	void nothingAroundThemIsAWall() {
		for (String design : DESIGNS) {
			double open = 0.0D;
			for (int seed = 0; seed < SEEDS; seed++) {
				DrawnBlueprint print = draw(design, seed);
				int free = 0;
				for (int i = 0; i < 72; i++) {
					double angle = Math.toRadians(i * 5.0D);
					boolean clear = true;
					for (double out = 2.0D; out < 13.0D && clear; out += 0.5D) { clear = open(print, MathHelper.floor(print.fire().getX() + 0.5D + Math.cos(angle) * out), MathHelper.floor(print.fire().getZ() + 0.5D + Math.sin(angle) * out)); }
					if (clear) { free++; }
				}
				assertTrue(free >= 12, design + " " + seed + " is open in only " + free + " of 72 directions");
				open += free / 72.0D / SEEDS;
				assertTrue(print.patrol().isEmpty(), "there is no round to go");
			}
			assertTrue(open > 0.3D, design + " open " + open);
		}
	}

	@Test
	void aPackLivesCloserTogetherAndHasLessThanItNeeds() {
		double[] beds = new double[2];
		double[] pieces = new double[2];
		double[] apart = new double[2];
		for (int kind = 0; kind < 2; kind++) {
			for (int seed = 0; seed < SEEDS; seed++) {
				DrawnBlueprint print = draw(DESIGNS.get(kind), seed);
				List<ActivitySpot> sleep = print.spots().stream().filter(spot -> spot.uses().contains(CampActivity.SLEEP)).toList();
				assertTrue(sleep.size() >= 1 && sleep.size() <= 7, "beds " + sleep.size());
				assertTrue(sleep.stream().allMatch(spot -> spot.posture() == CampPosture.LIE));
				beds[kind] += sleep.size() / (double) SEEDS;
				pieces[kind] += print.cells().size() / (double) SEEDS;
				apart[kind] += sleep.stream().mapToDouble(spot -> Math.hypot(spot.x() - print.fire().getX(), spot.z() - print.fire().getZ())).average().orElseThrow() / SEEDS;
				Set<CampActivity> uses = EnumSet.noneOf(CampActivity.class);
				for (ActivitySpot spot : print.spots()) { uses.addAll(spot.uses()); }
				assertTrue(uses.containsAll(List.of(CampActivity.SLEEP, CampActivity.SIT, CampActivity.WARM, CampActivity.TEND_FIRE, CampActivity.KICK)), "seed " + seed + " has only " + uses);
				assertTrue(EnumSet.of(CampActivity.WATCH, CampActivity.LOOKOUT, CampActivity.PLAN, CampActivity.MARK).stream().noneMatch(uses::contains), "nobody stands guard or plans anything");
				for (Part none : List.of(Part.BOARD, Part.CROSS, Part.TOWER)) { assertTrue(print.steps(none).isEmpty()); }
			}
		}
		System.out.printf("encampments: beds %.1f and %.1f, blocks %.0f and %.0f, beds from the fire %.1f and %.1f%n", beds[0], beds[1], pieces[0], pieces[1], apart[0], apart[1]);
		assertTrue(beds[1] > 1.5D * beds[0] && pieces[1] > 1.4D * pieces[0] && apart[1] < apart[0]);
	}

	@Test
	void whoeverLeadsThemDecidesWhatItIs() {
		var kind = Settlement.ENCAMPMENT.kind();
		CrossedNomadConfig.Camps settings = CrossedNomadConfig.createDefault().camps;
		for (int seed = 0; seed < 40; seed++) {
			assertEquals(Encampment.SCATTERED, kind.home(seed, 3, CrossedArchetype.SCATTERED).design());
			assertEquals(Encampment.PACK, kind.home(seed, 14, CrossedArchetype.SCATTERED).design(), "enough of them are a crowd");
			assertEquals(Encampment.PACK, kind.home(seed, 6, CrossedArchetype.PACK).design());
			assertEquals("raider_camp", Settlement.BASE.kind().home(seed, 8, CrossedArchetype.HUNTER).design());
			assertTrue(kind.home(seed, 3, CrossedArchetype.SCATTERED).parts().containsAll(EnumSet.of(Part.GROUND, Part.HEARTH, Part.SHELTER)));
			assertTrue(kind.whole(seed, 6, CrossedArchetype.PACK).parts().containsAll(EnumSet.of(Part.STORES, Part.FENCE)));
		}
		assertFalse(kind.settles(2, CrossedArchetype.SCATTERED, settings));
		assertTrue(kind.settles(3, CrossedArchetype.SCATTERED, settings) && kind.settles(20, CrossedArchetype.PACK, settings));
		assertFalse(kind.settles(40, CrossedArchetype.PACK, settings), "a horde stops nowhere");
		settings.encampmentsEnabled = false;
		assertFalse(kind.settles(6, CrossedArchetype.PACK, settings));
	}

	/** Taken from the version before there were encampments: whatever stands in somebody's world has to stay what it is. */
	@Test
	void theCampsThatWereThereBeforeAreDrawnAsBefore() {
		for (var known : java.util.Map.of("raider_camp", -520096866249461583L, "hillside_hideout", -6859029487083315260L, "scout_post", 3690945715347895272L).entrySet()) {
			long hash = 1L;
			for (int seed = 0; seed < 40; seed++) {
				DrawnBlueprint print = Structures.draw(known.getKey(), seed);
				TreeMap<String, String> cells = new TreeMap<>();
				print.cells().forEach((at, piece) -> cells.put(at.toShortString(), piece.specs().toString().length() + piece.part().name() + piece.specs().get(0).id()));
				for (var cell : cells.entrySet()) { hash = hash * 31L + (cell.getKey() + cell.getValue()).hashCode(); }
				hash = hash * 31L + print.steps().size();
			}
			assertEquals(known.getValue(), hash, known.getKey());
		}
	}

	// ---------------------------------------------------------------- who stops, and for how long

	@Test
	void everyBandHasStretchesOfItsOwn() {
		CrossedNomadConfig.Camps settings = CrossedNomadConfig.createDefault().camps;
		SplittableRandom random = new SplittableRandom(5L);
		int staying = 0;
		int asked = 0;
		Set<Long> starts = new HashSet<>();
		for (int band = 0; band < 400; band++) {
			UUID id = PopulationSeeder.uuid(random);
			for (long clock = 0L; clock < 100L * DAY; clock += DAY / 4L) {
				EncampmentStay stay = EncampmentStay.of(id, clock, settings);
				assertEquals(stay, EncampmentStay.of(id, clock, settings));
				double days = (stay.end() - stay.start()) / (double) DAY;
				assertTrue(days >= 0.5D * settings.encampmentDays - 0.01D && days <= 1.5D * settings.encampmentDays + 0.01D, "stays " + days);
				assertTrue(stay.start() <= clock);
				starts.add(stay.start());
				asked++;
				if (stay.has(clock)) { staying++; }
			}
		}
		assertEquals(settings.encampmentShare, staying / (double) asked, 0.02D);
		assertTrue(starts.size() > 1500, "never all of them at once");
	}

	@Test
	void theyStopForAFewDaysRoamMeanwhileAndLeaveItBehind() {
		int away = 0;
		int there = 0;
		for (int seed = 0; seed < 10; seed++) {
			Land land = new Land(seed);
			PopulationGroup band = land.band(seed % 2 == 0 ? CrossedArchetype.SCATTERED : CrossedArchetype.PACK, 6);
			PopulationCamp camp = land.stops(band);
			assertTrue(EncampmentStay.built(camp.plan()));
			// Some of the Scattered have hardened by the time they stop.
			assertEquals(band.highestTier() == CrossedArchetype.SCATTERED ? Encampment.SCATTERED : Encampment.PACK, camp.plan().design());
			// Somebody has come near, so it stands out there.
			camp.built = true;
			long since = land.state.clock();
			double homeX = band.territoryX;
			while (!camp.abandoned() && land.state.clock() - since < 20L * DAY) {
				if (land.engine.athome(band, camp)) { there++; } else { away++; }
				if (band.territoryX == homeX) { assertEquals(0, land.engine.away(band), "nobody sends anybody out"); }
				land.step();
			}
			assertTrue(camp.abandoned(), "one day they do not come back");
			assertTrue(land.state.clock() - since <= 7L * DAY, "after " + (land.state.clock() - since) / (double) DAY + " days");
			assertTrue(land.state.camps().contains(camp), "and it stands there deserted");
			assertNotEquals(GroupObjective.REST, band.objective(), "gone, not sitting beside it");
			assertEquals(6, land.state.population());
			assertEquals(0, land.state.metric(Metric.PARTIES_SENT));
			assertNull(land.engine.checkConsistency());
		}
		double share = there / (double) (there + away);
		assertTrue(share > 0.35D && share < 0.85D, "at the fire " + share + " of the time");
	}

	@Test
	void itIsBuiltInUnderADayOutOfWhatTheyFind() {
		int finished = 0;
		for (int seed = 0; seed < 12; seed++) {
			Land land = new Land(100L + seed);
			PopulationGroup band = land.band(CrossedArchetype.PACK, 7);
			PopulationCamp camp = land.stops(band);
			assertTrue(camp.progress() < 0.05D, "nothing much stands before anybody has done anything: " + camp.progress());
			long since = land.state.clock();
			while (!camp.finished() && !camp.abandoned() && land.state.clock() - since < 3L * DAY) { land.step(); }
			if (camp.finished()) { finished++; }
			assertTrue(camp.supplies() <= 2.0D * 7 + 1.0D, "they hoard nothing to speak of: " + camp.supplies());
			assertNull(land.engine.checkConsistency());
		}
		assertTrue(finished >= 9, "finished " + finished + " of 12");
	}

	@Test
	void savingInTheMiddleOfItChangesNothing() {
		Land land = new Land(21L);
		UUID id = land.band(CrossedArchetype.PACK, 6).id();
		long until = land.stops(land.state.group(id)).until;
		for (int step = 0; step < 100; step++) { land.step(); }
		land.reload();
		PopulationCamp camp = land.engine.campOf(land.state.group(id));
		assertNotNull(camp);
		assertEquals(until, camp.until);
		assertTrue(EncampmentStay.built(camp.plan()));
		while (land.state.clock() < until + DAY) { land.step(); }
		assertTrue(land.engine.campOf(land.state.group(id)) != camp, "they still know when to go");
	}

	@Test
	void somebodyElseTakesWhatTheyLeftButNobodyWhoCanPlan() {
		Land land = new Land(3L);
		PopulationGroup band = land.band(CrossedArchetype.PACK, 6);
		PopulationCamp camp = land.stops(band);
		camp.built = true;
		camp.abandoned = true;
		land.state.groups.remove(band.id());
		PopulationGroup hunters = land.band(CrossedArchetype.HUNTER, 7);
		hunters.x = hunters.territoryX = camp.x;
		hunters.z = hunters.territoryZ = camp.z;
		hunters.assign(GroupObjective.REST, camp.x, camp.z, land.state.clock() + DAY);
		land.step();
		PopulationCamp own = land.engine.campOf(hunters);
		assertNotNull(own, "rags are in nobody's way");
		assertEquals("raider_camp", own.plan().design());
		assertTrue(camp.abandoned());

		land.state.groups.remove(hunters.id());
		land.state.camps.remove(own);
		boolean taken = false;
		for (int i = 0; i < 40 && !taken; i++) {
			PopulationGroup others = land.band(CrossedArchetype.SCATTERED, 4);
			others.x = others.territoryX = camp.x + 20.0D;
			others.z = others.territoryZ = camp.z;
			others.assign(GroupObjective.REST, others.x, others.z, land.state.clock() + DAY);
			land.step();
			taken = land.engine.campOf(others) == camp;
			assertTrue(!taken || camp.until > land.state.clock());
			land.state.groups.remove(others.id());
		}
		assertTrue(taken, "in the end somebody stops there again");
	}

	/** Their Hunter is dead and they go on living behind their wall, as they did before there were encampments. */
	@Test
	void aBaseWhoseLeaderDiesIsNoEncampment() {
		Land land = new Land(4L);
		PopulationGroup band = land.band(CrossedArchetype.PACK, 7);
		PopulationMember hunter = new PopulationMember(PopulationSeeder.uuid(land.random), CrossedArchetype.HUNTER);
		land.state.addMember(band, hunter);
		band.leader = hunter.id();
		PopulationCamp camp = land.stops(band);
		String before = camp.plan().writeNbt().toString();
		camp.built = true;
		land.engine.memberDied(hunter.id(), 0, 64, 0);
		assertEquals(Settlement.ENCAMPMENT, band.settlement());
		for (int step = 0; step < 2 * DAY / 100L && !camp.abandoned(); step++) { land.step(); }
		assertEquals("raider_camp", camp.plan().design());
		assertEquals(before, camp.plan().writeNbt().toString());
		assertEquals(0L, camp.until);
		assertTrue(land.state.camps().contains(camp));
	}

	@Test
	void aBandThatHasOutgrownItLeavesAndBuildsProperly() {
		Land land = new Land(6L);
		PopulationGroup band = land.band(CrossedArchetype.PACK, 7);
		PopulationCamp camp = land.stops(band);
		band.leader().harden(CrossedArchetype.HUNTER);
		for (int step = 0; step < 10 * DAY / 100L && (land.engine.campOf(band) == null || land.engine.campOf(band) == camp); step++) { land.step(); }
		assertEquals("raider_camp", land.engine.campOf(band).plan().design());
	}

	@Test
	void switchedOffTheyRoamAsTheyUsedTo() {
		Land land = new Land(7L);
		land.config.camps.encampmentsEnabled = false;
		for (int i = 0; i < 12; i++) { land.band(CrossedArchetype.PACK, 6).x = i * 150.0D; }
		for (int step = 0; step < 20 * DAY / 100L; step++) { land.step(); }
		assertTrue(land.state.camps().isEmpty());
	}

	@Test
	void switchingItOffLaterEndsWhatThereIs() {
		Land land = new Land(8L);
		PopulationGroup band = land.band(CrossedArchetype.PACK, 6);
		land.stops(band);
		land.config.camps.encampmentsEnabled = false;
		land.step();
		land.step();
		assertNull(land.engine.campOf(band));
	}

	@Test
	void withoutConstructionItSimplyStandsThere() {
		Land land = new Land(9L);
		land.config.camps.constructionEnabled = false;
		PopulationCamp camp = land.stops(land.band(CrossedArchetype.PACK, 6));
		assertTrue(camp.finished() && EncampmentStay.built(camp.plan()));
	}

	@Test
	void foolishSettingsAreMadeSense() {
		CrossedNomadConfig config = CrossedNomadConfig.createDefault();
		config.camps.encampmentShare = 5.0D;
		config.camps.encampmentDays = Double.NaN;
		config.camps.encampmentMinSize = 12;
		config.camps.encampmentMaxSize = 4;
		config.validate();
		assertTrue(config.camps.encampmentShare <= 0.6D && config.camps.encampmentShare > 0.0D);
		assertEquals(4.0D, config.camps.encampmentDays);
		assertTrue(config.camps.encampmentMaxSize >= config.camps.encampmentMinSize);
	}

	// ---------------------------------------------------------------- a whole world of them

	/** Loose bounds, fixed seeds: something one comes across, from the first days on, and never a settled world. */
	@Test
	void mostOfThemAreStillOutThereRoaming() {
		List<EncampmentSimulation.World> worlds = EncampmentSimulation.play(12, 40, Survivor.ORDINARY, config -> { });
		for (long day : new long[] {3L, 10L, 40L}) {
			double lived = EncampmentSimulation.mean(worlds, world -> world.days().get(day).stopping() / world.days().get(day).land());
			double share = EncampmentSimulation.mean(worlds, world -> world.days().get(day).stopping() / (double) world.days().get(day).simple());
			double moving = EncampmentSimulation.mean(worlds, world -> world.days().get(day).moving() / (double) world.days().get(day).groups());
			assertTrue(lived > 0.6D && lived < 4.0D, "day " + day + ": " + lived + " for every 1000 by 1000 blocks");
			assertTrue(share < 0.3D, "day " + day + ": " + share + " of them stop somewhere");
			assertTrue(moving > 0.4D, "day " + day + ": " + moving + " on their feet");
		}
		for (EncampmentSimulation.World world : worlds) { assertTrue(world.simulation().state.camps.size() < 150, "room for everybody else's camps"); }
		List<String> none = new ArrayList<>();
		for (EncampmentSimulation.World world : worlds) { if (world.simulation().engine.checkConsistency() != null) { none.add(world.simulation().engine.checkConsistency()); } }
		assertTrue(none.isEmpty(), "" + none);
	}
}
