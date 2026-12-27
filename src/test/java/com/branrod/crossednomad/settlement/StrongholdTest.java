package com.branrod.crossednomad.settlement;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;

import com.branrod.crossednomad.camp.CampActivity;
import com.branrod.crossednomad.camp.CampPlan;
import com.branrod.crossednomad.camp.CampPlan.Column;
import com.branrod.crossednomad.camp.CampPlan.Part;
import com.branrod.crossednomad.camp.CampPosture;
import com.branrod.crossednomad.config.CrossedNomadConfig;
import com.branrod.crossednomad.entity.CrossedArchetype;
import com.branrod.crossednomad.population.CampRoutine;
import com.branrod.crossednomad.structure.ActivitySpot;
import com.branrod.crossednomad.structure.Blueprint;
import com.branrod.crossednomad.structure.Structures;

/** The upper tier on paper: who builds it, what there is in it and that no two are the same. */
final class StrongholdTest {
	private static final List<String> BOTH = List.of("named_stronghold", "named_holdfast");
	private static final SettlementKind KIND = Settlement.STRONGHOLD.kind();

	private static long count(Blueprint print, java.util.function.Predicate<ActivitySpot> what) { return print.spots().stream().filter(what).count(); }

	@Test
	void onlyACrewBuildsOneAndASmallCrewASmallOne() {
		for (int seed = 0; seed < 60; seed++) {
			for (int size = 5; size <= 9; size++) { assertEquals(size < 7 ? "named_holdfast" : "named_stronghold", KIND.home(seed, size, CrossedArchetype.NAMED_CREW).design()); }
			for (CrossedArchetype leader : CrossedArchetype.values()) {
				assertFalse(BOTH.contains(Settlement.BASE.kind().home(seed, 9, leader).design()));
				assertFalse(BOTH.contains(Settlement.ENCAMPMENT.kind().home(seed, 9, leader).design()));
			}
		}
	}

	/** They settle exactly as they did before, so there are neither more nor fewer crews with a home. */
	@Test
	void asManySettleAsBefore() {
		CrossedNomadConfig.Camps settings = new CrossedNomadConfig.Camps();
		for (int size = 1; size < 24; size++) { assertEquals(Settlement.BASE.kind().settles(size, CrossedArchetype.NAMED_CREW, settings), KIND.settles(size, CrossedArchetype.NAMED_CREW, settings)); }
	}

	@Test
	void everyOneHasLayersLookoutsAndRoomToLive() {
		for (String design : BOTH) {
			boolean large = design.equals("named_stronghold");
			for (int seed = 0; seed < 250; seed++) {
				Blueprint print = Structures.draw(design, seed * 7919 - 300);
				String which = design + " " + seed;
				for (Part part : List.of(Part.GROUND, Part.HEARTH, Part.SHELTER, Part.STORES, Part.FENCE, Part.BOARD, Part.TOWER, Part.RAMPART, Part.HALL, Part.QUARTERS)) { assertFalse(print.steps(part).isEmpty(), which + " has no " + part); }
				assertFalse(print.steps(Part.TROPHIES).isEmpty() && print.steps(Part.CROSS).isEmpty(), which);
				if (large) { assertFalse(print.steps(Part.WATCH).isEmpty() || print.steps(Part.TROPHIES).isEmpty() || print.steps(Part.CROSS).isEmpty(), which); }
				assertTrue(count(print, spot -> spot.uses().contains(CampActivity.SLEEP)) >= (large ? 8 : 5), which + " has too few beds");
				assertTrue(count(print, spot -> spot.uses().contains(CampActivity.WATCH) && spot.y() == 2.0D) >= 1, which + " has nobody on the wall");
				assertEquals(1, count(print, spot -> spot.part() == Part.HALL && spot.posture() == CampPosture.LIE), which);
				assertTrue(print.patrol().size() >= 3, which);
				assertNotNull(print.sign(), which);
				assertTrue(print.steps().stream().flatMap(step -> step.pieces().stream()).noneMatch(piece -> piece.at().getY() == 0 && !print.grounds(piece.at().getX(), piece.at().getZ())), which);
				// Out of sight of the fire from the gate: two turns at least.
				assertTrue(print.inside(print.fire().getX(), print.fire().getZ()) && !print.inside(print.fronts().get(0).x, print.fronts().get(0).z), which);
			}
		}
	}

	/** Whoever leaves goes to the front first. If that were still ground of the camp, they would stand there for good. */
	@Test
	void whoeverStandsInFrontIsOutside() {
		for (String design : BOTH) {
			for (int seed = 0; seed < 100; seed++) {
				Blueprint print = Structures.draw(design, seed);
				for (net.minecraft.util.math.Vec3d front : print.fronts()) {
					for (int i = 0; i < 16; i++) {
						for (double off : new double[] {0.0D, 1.5D, 3.0D}) { assertFalse(print.grounds(front.x + Math.cos(i * Math.PI / 8.0D) * off, front.z + Math.sin(i * Math.PI / 8.0D) * off), design + " " + seed + ": three steps from " + front); }
					}
				}
			}
		}
	}

	/** Not one place with another coat of paint: walls, yards and where things are differ. */
	@Test
	void noTwoAreAlike() {
		for (String design : BOTH) {
			Set<Set<Column>> grounds = new HashSet<>();
			Set<Object> fires = new HashSet<>();
			Set<Object> halls = new HashSet<>();
			Set<Object> towers = new HashSet<>();
			for (int seed = 0; seed < 100; seed++) {
				Blueprint print = Structures.draw(design, seed);
				grounds.add(new HashSet<>(print.yard()));
				fires.add(print.fire());
				halls.add(print.steps(Part.HALL).get(0).pieces().get(0).at());
				towers.add(print.steps(Part.TOWER).get(0).pieces().get(0).at());
			}
			assertTrue(grounds.size() > 60 && fires.size() > 6 && halls.size() > 40 && towers.size() > 40, design + ": " + grounds.size() + " yards, " + fires.size() + " fires, " + halls.size() + " halls, " + towers.size() + " towers");
		}
	}

	/** First a yard like anybody's, and only then the rest of it. */
	@Test
	void theyFortifyWhatTheyAlreadyLiveIn() {
		for (int seed = 0; seed < 500; seed += 7) {
			CampPlan plan = KIND.home(seed, 9, CrossedArchetype.NAMED_CREW);
			List<Part> order = plan.steps().stream().map(CampPlan.Step::part).distinct().toList();
			assertEquals(plan.parts(), EnumSet.copyOf(order));
			assertEquals(List.of(Part.GROUND, Part.HEARTH, Part.SHELTER, Part.STORES, Part.FENCE), order.subList(0, 5));
			assertTrue(order.indexOf(Part.RAMPART) < order.indexOf(Part.TOWER));
			assertTrue(plan.total() > CampPlan.whole("raider_camp", seed).total() && plan.total() < 2.0D, "work " + plan.total());
			while (plan.next() != null) { plan = plan.with(Set.of(plan.next())); }
			assertEquals(KIND.whole(seed, 9, CrossedArchetype.NAMED_CREW).parts(), plan.parts(), "in the end they have everything");
		}
	}

	@Test
	void whereThereIsNoRoomTheyMakeDo() {
		CampPlan plan = KIND.home(5, 9, CrossedArchetype.NAMED_CREW);
		CampPlan less = plan.smaller();
		assertEquals("named_holdfast", less.design());
		assertTrue(less.blueprint().reach() < plan.blueprint().reach());
		CampPlan least = less.smaller();
		assertEquals("raider_camp", least.design());
		assertTrue(least.parts().contains(Part.FENCE) && !least.parts().contains(Part.RAMPART));
		assertNull(least.smaller());
		assertFalse(plan.hides(), "nobody hides behind two walls");
	}

	/** What stands stays. Its parts are the first nine bits, as they always were. */
	@Test
	void campsOfTheMiddleTierStayWhatTheyAre() {
		for (int seed = 0; seed < 100; seed++) {
			CampPlan old = CampPlan.whole("raider_camp", seed);
			assertEquals(0, old.writeNbt().getInt("Parts") >> 9);
			assertEquals(old.steps(), CampPlan.fromNbt(old.writeNbt()).steps());
			assertEquals(old.parts(), old.with(KIND.home(seed, 9, CrossedArchetype.NAMED_CREW).parts()).parts(), "a crew that moves in finds nothing to add");
			assertEquals(1.0D, old.total(), 1.0E-9D);
		}
	}

	@Test
	void theyKeepABetterWatchAboveAllByNight() {
		CampRoutine.Situation day = new CampRoutine.Situation(6000L, CampRoutine.Mood.EVERYDAY, CrossedArchetype.NAMED_CREW, false, false, 0.5D, 8, false, false, true, null);
		CampRoutine.Situation night = new CampRoutine.Situation(18000L, CampRoutine.Mood.EVERYDAY, CrossedArchetype.NAMED_CREW, false, false, 0.5D, 8, false, false, true, null);
		double[] share = new double[4];
		int rolls = 40000;
		var dice = new java.util.SplittableRandom(3L);
		for (int i = 0; i < rolls; i++) {
			int at = 0;
			for (CampRoutine.Situation now : List.of(day, night)) {
				for (Settlement tier : List.of(Settlement.BASE, Settlement.STRONGHOLD)) {
					if (EnumSet.of(CampActivity.WATCH, CampActivity.LOOKOUT, CampActivity.PATROL).contains(CampRoutine.choose(now, tier, dice))) { share[at] += 1.0D / rolls; }
					at++;
				}
			}
		}
		assertTrue(share[1] > 1.3D * share[0] && share[3] > 1.5D * share[2] && share[3] < 0.5D, "on guard by day " + share[0] + " and " + share[1] + ", by night " + share[2] + " and " + share[3]);
	}
}
