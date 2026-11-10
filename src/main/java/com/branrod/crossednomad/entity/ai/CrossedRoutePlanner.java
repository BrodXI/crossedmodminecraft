package com.branrod.crossednomad.entity.ai;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;

import net.minecraft.util.math.BlockPos;

/**
 * Phase 2's read-only, capped A* over supported positions and physically certified actions.
 * A planner result never moves the mob or mutates the world. A budget-limited or partial
 * search is not evidence that natural travel is impossible.
 */
final class CrossedRoutePlanner {
	private CrossedRoutePlanner() { }

	enum Action { WALK, SPRINT, TURN, JUMP, SPRINT_JUMP, CLIMB, TOP_OUT }
	enum Status { COMPLETE, PARTIAL, DEFERRED, FAILED_WITH_EVIDENCE }

	record Edge(BlockPos from, BlockPos to, Action action, double ticks, BlockPos takeoff) {
		Edge(BlockPos from, BlockPos to, Action action, double ticks) {
			this(from, to, action, ticks, null);
		}
		Edge {
			if (from == null || to == null || action == null || from.equals(to)
					|| !Double.isFinite(ticks) || ticks <= 0.0D) {
				throw new IllegalArgumentException("route edge needs distinct stands, action and finite positive time");
			}
			from = from.toImmutable();
			to = to.toImmutable();
			if (takeoff != null && action != Action.SPRINT_JUMP) {
				throw new IllegalArgumentException("only sprint-run-up jumps carry an alternate takeoff stand");
			}
			if (takeoff != null) { takeoff = takeoff.toImmutable(); }
		}
	}

	record Limits(int maxExpanded, int maxEdges, int horizontalRadius, int verticalRadius) {
		Limits {
			if (maxExpanded < 1 || maxEdges < 1 || horizontalRadius < 1 || verticalRadius < 1) {
				throw new IllegalArgumentException("all route limits must be positive");
			}
		}
	}

	interface View {
		boolean safeStand(BlockPos pos);
		List<Edge> neighbors(BlockPos pos);
		/** Return only a proven lower bound on remaining travel time. */
		default double heuristic(BlockPos from, BlockPos target) {
			return Math.hypot(from.getX() - target.getX(), from.getZ() - target.getZ()) * 0.1D;
		}
		/** World-probe exhaustion must never be confused with a geometric dead end. */
		default boolean budgetExhausted() { return false; }
	}

	record Result(Status status, List<Edge> edges, double ticks, int expanded, int checkedEdges) {
		Result {
			edges = List.copyOf(edges);
		}
		boolean complete() { return status == Status.COMPLETE; }
	}

	private record Node(BlockPos pos, double cost, double score) { }
	private record Parent(BlockPos prior, Edge edge) { }

	static Result plan(View view, BlockPos source, BlockPos target, Limits limits) {
		if (view == null || source == null || target == null || limits == null
				|| !view.safeStand(source) || !view.safeStand(target)) {
			return new Result(Status.DEFERRED, List.of(), Double.NaN, 0, 0);
		}
		if (source.equals(target)) {
			return new Result(Status.COMPLETE, List.of(), 0.0D, 0, 0);
		}
		Comparator<Node> order = Comparator.comparingDouble(Node::score)
				.thenComparingDouble(Node::cost)
				.thenComparingLong(node -> node.pos().asLong());
		PriorityQueue<Node> open = new PriorityQueue<>(order);
		Map<BlockPos, Double> costs = new HashMap<>();
		Map<BlockPos, Parent> parents = new HashMap<>();
		BlockPos bestFrontier = source.toImmutable();
		double bestHeuristic = lowerBound(view, source, target);
		open.add(new Node(source.toImmutable(), 0.0D, bestHeuristic));
		costs.put(source.toImmutable(), 0.0D);
		int expanded = 0;
		int checkedEdges = 0;
		while (!open.isEmpty()) {
			if (expanded >= limits.maxExpanded() || checkedEdges >= limits.maxEdges() || view.budgetExhausted()) {
				return outcome(Status.DEFERRED, bestFrontier, costs, parents, expanded, checkedEdges);
			}
			Node current = open.remove();
			if (current.cost() > costs.getOrDefault(current.pos(), Double.POSITIVE_INFINITY) + 1.0E-8D) {
				continue;
			}
			if (current.pos().equals(target)) {
				return outcome(Status.COMPLETE, target, costs, parents, expanded, checkedEdges);
			}
			expanded++;
			List<Edge> candidates = view.neighbors(current.pos());
			if (candidates == null || view.budgetExhausted()) {
				return outcome(Status.DEFERRED, bestFrontier, costs, parents, expanded, checkedEdges);
			}
			for (Edge edge : candidates) {
				checkedEdges++;
				if (checkedEdges > limits.maxEdges() || view.budgetExhausted()) {
					return outcome(Status.DEFERRED, bestFrontier, costs, parents, expanded, checkedEdges);
				}
				if (edge == null || !edge.from().equals(current.pos())
						|| Math.abs(edge.to().getX() - source.getX()) > limits.horizontalRadius()
						|| Math.abs(edge.to().getZ() - source.getZ()) > limits.horizontalRadius()
						|| Math.abs(edge.to().getY() - source.getY()) > limits.verticalRadius()
						|| !view.safeStand(edge.to())) {
					continue;
				}
				double newCost = current.cost() + edge.ticks();
				if (!Double.isFinite(newCost) || newCost >= costs.getOrDefault(edge.to(), Double.POSITIVE_INFINITY) - 1.0E-8D) {
					continue;
				}
				costs.put(edge.to(), newCost);
				parents.put(edge.to(), new Parent(current.pos(), edge));
				double heuristic = lowerBound(view, edge.to(), target);
				if (heuristic < bestHeuristic) {
					bestHeuristic = heuristic;
					bestFrontier = edge.to();
				}
				open.add(new Node(edge.to(), newCost, newCost + heuristic));
			}
		}
		// The bounded horizon cannot prove global unreachability. Return only a certified frontier.
		return outcome(Status.PARTIAL, bestFrontier, costs, parents, expanded, checkedEdges);
	}

	private static double lowerBound(View view, BlockPos from, BlockPos target) {
		double value = view.heuristic(from, target);
		return Double.isFinite(value) && value >= 0.0D ? value : 0.0D;
	}

	private static Result outcome(Status status, BlockPos end, Map<BlockPos, Double> costs,
			Map<BlockPos, Parent> parents, int expanded, int checkedEdges) {
		List<Edge> reversed = new ArrayList<>();
		BlockPos cursor = end;
		int safety = parents.size() + 1;
		while (parents.containsKey(cursor) && --safety >= 0) {
			Parent parent = parents.get(cursor);
			reversed.add(parent.edge());
			cursor = parent.prior();
		}
		java.util.Collections.reverse(reversed);
		return new Result(status, reversed, costs.getOrDefault(end, Double.NaN), expanded, checkedEdges);
	}
}
