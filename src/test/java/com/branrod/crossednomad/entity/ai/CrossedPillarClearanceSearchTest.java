package com.branrod.crossednomad.entity.ai;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashSet;
import java.util.Set;

import org.junit.jupiter.api.Test;

import net.minecraft.util.math.BlockPos;

class CrossedPillarClearanceSearchTest {
	/** A flat floor with explicit walls, occupied bodies and one claimed column. */
	private static final class FakeGrid implements CrossedPillarClearanceSearch.Grid {
		final Set<BlockPos> walls = new HashSet<>();
		final Set<BlockPos> bodies = new HashSet<>();
		final BlockPos claimed;
		int endpointQueries;
		int stepQueries;

		FakeGrid(BlockPos claimed) {
			this.claimed = claimed;
		}

		@Override
		public boolean canStep(BlockPos from, BlockPos to) {
			this.stepQueries++;
			return from.getY() == to.getY() && !this.walls.contains(to);
		}

		@Override
		public boolean isEmptyEndpoint(BlockPos cell) {
			this.endpointQueries++;
			return !this.bodies.contains(cell) && !this.walls.contains(cell) && !isClaimedColumn(cell);
		}

		@Override
		public boolean isClaimedColumn(BlockPos cell) {
			return cell.getX() == this.claimed.getX() && cell.getZ() == this.claimed.getZ();
		}
	}

	@Test
	void firstWrongTransitionAllCardinalExitsOccupiedStillFindsTwoStepEmptyStand() {
		// The idle follower stands in the claimed base, beside a wall, and every
		// other adjacent cell already holds another crowd body (W11 lane).
		BlockPos base = new BlockPos(0, 2, 0);
		FakeGrid grid = new FakeGrid(base);
		grid.walls.add(base.north());
		grid.bodies.add(base.east());
		grid.bodies.add(base.west());
		grid.bodies.add(base.south());
		var route = CrossedPillarClearanceSearch.find(grid, base, 0, null);
		assertNotNull(route, "a crowded single-cell exit must not strand the builder's base forever");
		assertEquals(2, route.steps(), "the shortest genuinely empty stand is two cardinal steps away");
		assertTrue(grid.isEmptyEndpoint(route.destination()), "endpoint must be physically empty");
		assertEquals(1, Math.abs(route.firstStep().getX() - base.getX()) + Math.abs(route.firstStep().getZ() - base.getZ()),
				"the first waypoint is one cardinal step, walked by the follower's own MoveControl");
	}

	@Test
	void neverRoutesThroughOrEndsInsideTheClaimedColumn() {
		BlockPos base = new BlockPos(0, 2, 0);
		FakeGrid grid = new FakeGrid(base);
		BlockPos start = base.east();
		grid.bodies.add(start.east());
		grid.bodies.add(start.north());
		grid.bodies.add(start.south());
		var route = CrossedPillarClearanceSearch.find(grid, start, 0, null);
		assertNotNull(route);
		assertTrue(!grid.isClaimedColumn(route.destination()) && !grid.isClaimedColumn(route.firstStep()),
				"clearance can never walk into the claimed column it is vacating");
	}

	@Test
	void sealedOrFullyOccupiedNeighbourhoodReturnsNoRoute() {
		BlockPos base = new BlockPos(0, 2, 0);
		FakeGrid grid = new FakeGrid(base);
		for (int x = -4; x <= 4; x++) {
			for (int z = -4; z <= 4; z++) {
				BlockPos cell = new BlockPos(x, 2, z);
				if (!cell.equals(base)) { grid.bodies.add(cell); }
			}
		}
		assertNull(CrossedPillarClearanceSearch.find(grid, base, 0, null),
				"no empty stand within the bounded radius: hold, never cheat through bodies");
		FakeGrid walled = new FakeGrid(base);
		walled.walls.add(base.north());
		walled.walls.add(base.south());
		walled.walls.add(base.east());
		walled.walls.add(base.west());
		assertNull(CrossedPillarClearanceSearch.find(walled, base, 0, null), "walls are never crossed");
	}

	@Test
	void searchIsBoundedIndependentOfCrowdSize() {
		BlockPos base = new BlockPos(0, 2, 0);
		FakeGrid grid = new FakeGrid(base);
		for (int x = -40; x <= 40; x++) {
			for (int z = -40; z <= 40; z++) {
				BlockPos cell = new BlockPos(x, 2, z);
				if (!cell.equals(base)) { grid.bodies.add(cell); }
			}
		}
		CrossedPillarClearanceSearch.find(grid, base, 0, null);
		assertTrue(grid.endpointQueries <= CrossedPillarClearanceSearch.MAX_VISITED,
				"per-call endpoint checks are capped regardless of crowd size");
		assertTrue(grid.stepQueries <= CrossedPillarClearanceSearch.MAX_VISITED,
				"the expensive swept-step checks must not exceed the declared cap");
	}

	@Test
	void certifiedExitAtProofBudgetBoundaryIsStillConsidered() {
		BlockPos base = new BlockPos(0, 2, 0);
		BlockPos exit = base.add(-2, 0, 1);
		FakeGrid grid = new FakeGrid(base);
		grid.walls.add(base.add(-3, 0, 0));
		grid.walls.add(base.add(-2, 0, -1));
		for (int x = -3; x <= 3; x++) {
			for (int z = -3; z <= 3; z++) {
				BlockPos cell = base.add(x, 0, z);
				if (!cell.equals(base) && !cell.equals(exit)) { grid.bodies.add(cell); }
			}
		}
		var route = CrossedPillarClearanceSearch.find(grid, base, 0, null);
		assertNotNull(route, "spending the proof budget cannot discard an already certified queued exit");
		assertEquals(exit, route.destination());
		assertEquals(3, route.steps());
		assertEquals(CrossedPillarClearanceSearch.MAX_VISITED, grid.stepQueries);
	}

	@Test
	void keepsAnEarlierEqualDepthEndpointInsteadOfOscillating() {
		BlockPos base = new BlockPos(0, 2, 0);
		FakeGrid grid = new FakeGrid(base);
		grid.walls.add(base.north());
		grid.bodies.add(base.south());
		var first = CrossedPillarClearanceSearch.find(grid, base, 1, null);
		assertNotNull(first);
		for (int offset = 0; offset < 4; offset++) {
			var again = CrossedPillarClearanceSearch.find(grid, base, offset, first.destination());
			assertNotNull(again);
			assertEquals(first.destination(), again.destination(), "a still-valid reserved endpoint stays stable");
		}
	}
}
