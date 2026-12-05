package com.branrod.crossednomad.entity.ai;

import java.util.ArrayDeque;

import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;

/**
 * Bounded same-level search for a physically empty stand that lets an idle
 * follower leave a live claimed construction column (a PILLAR_UP base or a
 * rising PLACE_STEP support) when every adjacent cell is already occupied by
 * another body or a wall.
 *
 * <p>This is only a destination/waypoint choice. The search never moves an
 * entity: the follower's own {@link CrossedTraversalGoal} walks one certified
 * cardinal step at a time through its ordinary MoveControl, under gravity and
 * vanilla entity collision. Intermediate cells may contain other mobs (soft
 * vanilla push), but every step must pass the caller's block-geometry proof and
 * the chosen endpoint must be body-free, outside the claimed column, and not
 * reserved by another follower.
 */
final class CrossedPillarClearanceSearch {
	/** Cardinal steps; three keeps the walk short and inside the local crowd. */
	static final int MAX_STEPS = 3;
	/** Hard bound on expensive swept-step proofs per invocation, independent of crowd size. */
	static final int MAX_VISITED = 25;

	interface Grid {
		/** Block-only physical proof of one cardinal walk from {@code from} to {@code to}. */
		boolean canStep(BlockPos from, BlockPos to);

		/** {@code cell} is outside every live claimed column and body-free right now. */
		boolean isEmptyEndpoint(BlockPos cell);

		/** Cells inside the claimed pillar column may never be crossed or chosen. */
		boolean isClaimedColumn(BlockPos cell);
	}

	/** First waypoint plus the endpoint it leads to. */
	record Route(BlockPos firstStep, BlockPos destination, int steps) {}

	private CrossedPillarClearanceSearch() {
	}

	/**
	 * Breadth-first, so the shortest certified exit wins. {@code preferred}, when
	 * still a valid endpoint at the minimal depth found, keeps an earlier choice
	 * stable instead of oscillating between equally short exits.
	 */
	static Route find(Grid grid, BlockPos start, int directionOffset, BlockPos preferred) {
		if (grid == null || start == null) {
			return null;
		}
		Direction[] order = new Direction[4];
		Direction[] cardinal = {Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST};
		for (int i = 0; i < 4; i++) {
			order[i] = cardinal[Math.floorMod(directionOffset + i, 4)];
		}
		ArrayDeque<Node> queue = new ArrayDeque<>();
		java.util.HashSet<BlockPos> seen = new java.util.HashSet<>();
		queue.add(new Node(start.toImmutable(), null, 0));
		seen.add(start.toImmutable());
		Node best = null;
		int visited = 0;
		// Still evaluate endpoints already certified before the proof budget ran out.
		while (!queue.isEmpty()) {
			Node node = queue.poll();
			if (best != null && node.depth > best.depth) {
				break;
			}
			if (node.depth > 0 && grid.isEmptyEndpoint(node.cell)) {
				if (best == null || node.cell.equals(preferred)) {
					best = node;
				}
				if (preferred == null || node.cell.equals(preferred)) {
					break;
				}
				continue;
			}
			if (node.depth >= MAX_STEPS || visited >= MAX_VISITED) {
				continue;
			}
			for (Direction direction : order) {
				if (visited >= MAX_VISITED) { break; }
				BlockPos next = node.cell.offset(direction);
				if (seen.contains(next) || grid.isClaimedColumn(next)) {
					continue;
				}
				visited++;
				if (!grid.canStep(node.cell, next)) {
					continue;
				}
				seen.add(next);
				queue.add(new Node(next, node, node.depth + 1));
			}
		}
		if (best == null) {
			return null;
		}
		Node first = best;
		while (first.parent != null && first.parent.depth > 0) {
			first = first.parent;
		}
		return new Route(first.cell, best.cell, best.depth);
	}

	private record Node(BlockPos cell, Node parent, int depth) {}
}
