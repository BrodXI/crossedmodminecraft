package com.branrod.crossednomad.entity.ai;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Test;

import net.minecraft.util.math.BlockPos;

final class CrossedRoutePlannerTest {
	private static final CrossedRoutePlanner.Limits BUDGET =
			new CrossedRoutePlanner.Limits(64, 300, 16, 8);

	private static final class FakeView implements CrossedRoutePlanner.View {
		private final Map<BlockPos, List<CrossedRoutePlanner.Edge>> graph = new HashMap<>();
		private final java.util.Set<BlockPos> safe = new java.util.HashSet<>();
		private boolean deferred;

		FakeView connect(BlockPos start, BlockPos end, CrossedRoutePlanner.Action action, double cost) {
			safe.add(start);
			safe.add(end);
			graph.computeIfAbsent(start, ignored -> new ArrayList<>())
					.add(new CrossedRoutePlanner.Edge(start, end, action, cost));
			return this;
		}

		@Override public boolean safeStand(BlockPos pos) { return safe.contains(pos); }
		@Override public List<CrossedRoutePlanner.Edge> neighbors(BlockPos pos) {
			return graph.getOrDefault(pos, List.of());
		}
		@Override public boolean budgetExhausted() { return deferred; }
	}

	@Test
	void phase2AGroundAStarChoosesShorterRouteAroundWall() {
		BlockPos a = new BlockPos(0, 4, 0);
		BlockPos b = a.east();
		BlockPos c = b.east();
		BlockPos d = a.south();
		BlockPos e = d.east();
		FakeView graph = new FakeView()
				.connect(a, b, CrossedRoutePlanner.Action.WALK, 3.0D)
				.connect(b, c, CrossedRoutePlanner.Action.WALK, 3.0D)
				.connect(a, d, CrossedRoutePlanner.Action.WALK, 1.0D)
				.connect(d, e, CrossedRoutePlanner.Action.SPRINT, 1.0D)
				.connect(e, c, CrossedRoutePlanner.Action.WALK, 1.0D);
		CrossedRoutePlanner.Result route = CrossedRoutePlanner.plan(graph, a, c, BUDGET);
		assertTrue(route.complete());
		assertEquals(3.0D, route.ticks());
		assertEquals(List.of(d, e, c), route.edges().stream().map(CrossedRoutePlanner.Edge::to).toList());
	}

	@Test
	void phase2BWalkThenTwoJumpsInOneCompleteRoute() {
		BlockPos a = new BlockPos(0, 4, 0);
		BlockPos b = new BlockPos(1, 4, 0);
		BlockPos c = new BlockPos(4, 4, 0);
		BlockPos d = new BlockPos(5, 4, 0);
		BlockPos goal = new BlockPos(9, 4, 0);
		FakeView graph = new FakeView().connect(a, b, CrossedRoutePlanner.Action.WALK, 4)
				.connect(b, c, CrossedRoutePlanner.Action.JUMP, 9)
				.connect(c, d, CrossedRoutePlanner.Action.SPRINT, 3)
				.connect(d, goal, CrossedRoutePlanner.Action.SPRINT_JUMP, 12);
		CrossedRoutePlanner.Result route = CrossedRoutePlanner.plan(graph, a, goal, BUDGET);
		assertTrue(route.complete());
		assertEquals(List.of(CrossedRoutePlanner.Action.WALK,
				CrossedRoutePlanner.Action.JUMP, CrossedRoutePlanner.Action.SPRINT,
				CrossedRoutePlanner.Action.SPRINT_JUMP),
				route.edges().stream().map(CrossedRoutePlanner.Edge::action).toList());
	}

	@Test
	void phase2CJumpClimbAndTopoutContinuationShareOneRoute() {
		BlockPos a = new BlockPos(0, 4, 0);
		BlockPos edge = new BlockPos(1, 4, 0);
		BlockPos treeBase = new BlockPos(4, 4, 0);
		BlockPos crown = new BlockPos(4, 7, 0);
		BlockPos goal = new BlockPos(6, 7, 0);
		FakeView graph = new FakeView().connect(a, edge, CrossedRoutePlanner.Action.WALK, 3)
				.connect(edge, treeBase, CrossedRoutePlanner.Action.JUMP, 10)
				.connect(treeBase, crown, CrossedRoutePlanner.Action.CLIMB, 35)
				.connect(crown, goal, CrossedRoutePlanner.Action.WALK, 6);
		CrossedRoutePlanner.Result route = CrossedRoutePlanner.plan(graph, a, goal, BUDGET);
		assertTrue(route.complete());
		assertEquals(4, route.edges().size());
		assertEquals(CrossedRoutePlanner.Action.CLIMB, route.edges().get(2).action());
		assertEquals(goal, route.edges().getLast().to());
	}

	@Test
	void cappedSearchCannotProveUnreachableOrAuthorizeTerrainActions() {
		BlockPos a = new BlockPos(0, 4, 0);
		BlockPos b = a.east();
		BlockPos c = b.east();
		FakeView graph = new FakeView().connect(a, b, CrossedRoutePlanner.Action.WALK, 4)
				.connect(b, c, CrossedRoutePlanner.Action.WALK, 4);
		CrossedRoutePlanner.Result capped = CrossedRoutePlanner.plan(graph, a, c,
				new CrossedRoutePlanner.Limits(1, 3, 8, 4));
		assertEquals(CrossedRoutePlanner.Status.DEFERRED, capped.status());
		assertFalse(capped.complete());
		graph.deferred = true;
		assertEquals(CrossedRoutePlanner.Status.DEFERRED,
				CrossedRoutePlanner.plan(graph, a, c, BUDGET).status());
	}

	@Test
	void invalidEdgeCostsAndUnsafeEndpointsRejected() {
		BlockPos a = new BlockPos(0, 4, 0);
		BlockPos b = a.east();
		assertThrows(IllegalArgumentException.class,
				() -> new CrossedRoutePlanner.Edge(a, b, CrossedRoutePlanner.Action.WALK, Double.NaN));
		assertThrows(IllegalArgumentException.class,
				() -> new CrossedRoutePlanner.Edge(a, a, CrossedRoutePlanner.Action.WALK, 1.0D));
		assertEquals(CrossedRoutePlanner.Status.DEFERRED,
				CrossedRoutePlanner.plan(new FakeView(), a, b, BUDGET).status());
	}
}
