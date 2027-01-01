package com.branrod.crossednomad.population;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.function.IntBinaryOperator;

import org.junit.jupiter.api.Test;

/** Ways round what used to stop a raid. */
final class OverlandRouteTest {
	private record Drawn(IntBinaryOperator ground, java.util.function.BiPredicate<Integer, Integer> lake) implements OverlandRoute.Land {
		@Override
		public int height(int x, int z) { return Math.abs(x) > 150 || Math.abs(z) > 150 ? OverlandRoute.NOWHERE : this.ground.applyAsInt(x, z); }

		@Override
		public boolean water(int x, int z) { return this.lake.test(x, z); }
	}

	private static void walkable(OverlandRoute route, OverlandRoute.Land land) {
		OverlandRoute.Step last = null;
		for (OverlandRoute.Step step : route.steps) {
			assertEquals(land.height(step.x(), step.z()), step.y());
			if (last != null) {
				assertTrue(Math.abs(step.x() - last.x()) <= 1 && Math.abs(step.z() - last.z()) <= 1);
				assertTrue(step.y() - last.y() <= 1 && last.y() - step.y() <= 3);
			}
			last = step;
		}
	}

	@Test
	void roundALakeInsteadOfThroughIt() {
		Drawn land = new Drawn((x, z) -> 64, (x, z) -> x > 30 && x < 70 && Math.abs(z) < 25);
		OverlandRoute route = OverlandRoute.find(land, 0, 0, 100, 0);
		assertTrue(route.complete);
		walkable(route, land);
		assertTrue(route.steps.stream().noneMatch(step -> land.water(step.x(), step.z())));
	}

	@Test
	void acrossARiverWithNoWayRound() {
		Drawn land = new Drawn((x, z) -> 64, (x, z) -> x > 40 && x < 50);
		OverlandRoute route = OverlandRoute.find(land, 0, 0, 100, 0);
		assertTrue(route.complete);
		assertTrue(route.steps.stream().filter(step -> land.water(step.x(), step.z())).count() <= 10);
	}

	@Test
	void intoAndOutOfWaterOnlyWhereTheBankIsLow() {
		// Swimmers are at 62. The near bank is four above them but for one place, the far one two but for another.
		Drawn land = new Drawn((x, z) -> Math.abs(z) > 40 ? OverlandRoute.NOWHERE : x > 40 && x < 50 ? 62 : x <= 40 ? z == 20 ? 65 : 66 : z == -20 ? 63 : 64, (x, z) -> x > 40 && x < 50);
		OverlandRoute route = OverlandRoute.find(land, 0, 0, 100, 0);
		assertTrue(route.complete);
		walkable(route, land);
		assertTrue(route.steps.stream().anyMatch(step -> step.x() == 40 && step.z() == 20));
		assertTrue(route.steps.stream().anyMatch(step -> step.x() == 50 && step.z() == -20));
	}

	@Test
	void toTheOneCrossingOfARavine() {
		Drawn land = new Drawn((x, z) -> x > 40 && x < 48 && z != 60 && z != 61 && z != 62 ? 30 : 64, (x, z) -> false);
		OverlandRoute route = OverlandRoute.find(land, 0, 0, 100, 0);
		assertTrue(route.complete);
		walkable(route, land);
	}

	@Test
	void upWhereACliffCanBeClimbed() {
		Drawn land = new Drawn((x, z) -> x < 50 ? 64 : z < -40 ? 64 + Math.min(12, x - 50) : 76, (x, z) -> false);
		OverlandRoute route = OverlandRoute.find(land, 0, 0, 100, 0);
		assertTrue(route.complete);
		walkable(route, land);
	}

	@Test
	void downToThePlaceAndNotOnlyToTheCliffAboveIt() {
		Drawn land = new Drawn((x, z) -> x >= 90 ? 64 : z < -40 ? 64 + Math.min(24, 90 - x) : 88, (x, z) -> false);
		OverlandRoute route = OverlandRoute.find(land, 0, 0, 100, 0);
		assertTrue(route.complete);
		walkable(route, land);
		assertTrue(route.steps.getLast().y() <= 64 + OverlandRoute.LEVEL);
	}

	@Test
	void toTheFootOfATowerNobodyCanClimb() {
		Drawn land = new Drawn((x, z) -> x == 100 && z == 0 ? 84 : 64, (x, z) -> false);
		OverlandRoute route = OverlandRoute.find(land, 0, 0, 100, 0);
		assertTrue(route.complete);
		assertTrue(route.steps.getLast().distanceSquared(100.5D, 0.5D) <= 17.0D * 17.0D);
	}

	@Test
	void awayFromTheEdgeOfADrop() {
		Drawn land = new Drawn((x, z) -> z < 0 ? 40 : 64, (x, z) -> false);
		OverlandRoute route = OverlandRoute.find(land, 0, 0, 100, 0);
		assertTrue(route.complete);
		assertTrue(route.steps.stream().filter(step -> step.z() == 0).count() < 10);
	}

	@Test
	void upToAHouseNobodyCanWalkInto() {
		Drawn land = new Drawn((x, z) -> Math.abs(x - 100) <= 5 && Math.abs(z) <= 5 ? 69 : 64, (x, z) -> false);
		assertTrue(OverlandRoute.find(land, 0, 0, 100, 0).complete);
	}

	@Test
	void noPretendingWhereThereIsNoWay() {
		Drawn walled = new Drawn((x, z) -> Math.max(Math.abs(x), Math.abs(z)) == 8 ? 80 : 64, (x, z) -> false);
		assertNull(OverlandRoute.find(walled, 0, 0, 100, 0));
		Drawn gorge = new Drawn((x, z) -> x > 60 && x < 70 ? 20 : 64, (x, z) -> false);
		OverlandRoute route = OverlandRoute.find(gorge, 0, 0, 100, 0);
		assertNotNull(route);
		assertTrue(!route.complete && route.steps.get(route.steps.size() - 1).x() >= 55);
	}

	@Test
	void shutInIsWhoeverCannotWalkAway() {
		java.util.function.BiPredicate<Integer, Integer> dry = (x, z) -> false;
		Drawn pit = new Drawn((x, z) -> Math.max(Math.abs(x), Math.abs(z)) <= 12 ? 62 : 64, dry);
		assertTrue(OverlandRoute.shutIn(pit, 3, -5));
		assertFalse(OverlandRoute.shutIn(pit, 14, 0));
		Drawn rock = new Drawn((x, z) -> Math.max(Math.abs(x), Math.abs(z)) <= 6 ? 70 : 64, dry);
		assertTrue(OverlandRoute.shutIn(rock, 0, 0));
		Drawn pitWithARamp = new Drawn((x, z) -> Math.max(Math.abs(x), Math.abs(z)) <= 12 ? 62 : x == 13 && z == 0 ? 63 : 64, dry);
		assertFalse(OverlandRoute.shutIn(pitWithARamp, 3, -5));
		Drawn hillside = new Drawn((x, z) -> 64 + x, dry);
		assertFalse(OverlandRoute.shutIn(hillside, 0, 0));
	}

	@Test
	void followedFromWhereTheyStandNow() {
		OverlandRoute route = OverlandRoute.find(new Drawn((x, z) -> 64, (x, z) -> false), 0, 0, 100, 0);
		assertTrue(route.next(0.5D, 0.5D, 16).x() >= 15);
		assertTrue(route.next(40.5D, 0.5D, 16).x() >= 55);
		assertTrue(!route.lost(40.5D, 5.0D) && route.lost(40.5D, 30.0D));
	}

	/** A side that goes down three blocks at a time can be walked, one step after the other, all the way to the bottom. */
	@Test
	void keepsAwayFromAChasmWithSteppedSides() {
		OverlandRoute.Land land = new OverlandRoute.Land() {
			@Override
			public int height(int x, int z) { return x < 20 || x > 60 || z < 1 ? 64 : Math.max(-10, 64 - 3 * z); }

			@Override
			public boolean water(int x, int z) { return height(x, z) == -10; }
		};
		OverlandRoute route = OverlandRoute.find(land, 0, 2, 90, 2);
		for (OverlandRoute.Step step : route.steps) {
			if (step.x() >= 20 && step.x() <= 60) { assertTrue(step.z() <= -1, "at the edge at " + step); }
		}
	}

	/** An ordinary hillside is nothing to be afraid of. */
	@Test
	void walksStraightAcrossAHillside() {
		OverlandRoute.Land land = new OverlandRoute.Land() {
			@Override
			public int height(int x, int z) { return 64 - z; }

			@Override
			public boolean water(int x, int z) { return false; }
		};
		for (OverlandRoute.Step step : OverlandRoute.find(land, 0, 0, 90, 0).steps) { assertTrue(Math.abs(step.z()) <= 2, "aside at " + step); }
	}
}
