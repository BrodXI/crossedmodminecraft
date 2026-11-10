package com.branrod.crossednomad.entity.ai;

import java.util.ArrayDeque;
import java.util.UUID;

import net.minecraft.util.math.BlockPos;

/**
 * Per-pursuer short-lived evidence of *completed* autonomous travel.
 *
 * <p>A fresh planner search evaluates gain from today's stand, so without this bounded
 * memory several individually promising partial routes can form A-B-C-A forever.
 * Only the exact observed completed stands are remembered: failed proposals never
 * blacklist terrain, and a moved/replaced player creates a different problem.
 *
 * <p>Never owns movement or geometry, and never prevents safe vanilla descent/build
 * fallback when no new parkour route is acceptable.
 */
final class ParkourCycleGuard {
	static final long HISTORY_TICKS = 80L;
	static final int MAX_VISITED_STANDS = 18;
	static final double TARGET_RESET_DISTANCE_SQUARED = 36.0D;
	static final double NEW_BEST_PROGRESS_BLOCKS = 0.5D;

	private record Visit(BlockPos stand, long tick) { }

	private final ArrayDeque<Visit> visits = new ArrayDeque<>();
	private UUID playerId;
	private BlockPos targetAnchor;
	private long latestTick = Long.MIN_VALUE;

	void completed(PlayerParkourTrail.Link hop, BlockPos actualStand, UUID playerId,
			BlockPos target, long now) {
		if (hop == null || actualStand == null || target == null || playerId == null) {
			return;
		}
		updateContext(playerId, target, now);
		add(hop.launch(), now);
		add(hop.landing(), now);
		add(actualStand, now);
	}

	boolean rejects(PlayerParkourTrail.Link proposed, UUID playerId, BlockPos target, long now) {
		if (proposed == null || playerId == null || target == null) {
			return false;
		}
		updateContext(playerId, target, now);
		if (this.visits.isEmpty()) {
			return false;
		}
		double closestPreviouslyReached = Double.POSITIVE_INFINITY;
		boolean repeatsEarlierStand = false;
		for (Visit visit : this.visits) {
			closestPreviouslyReached = Math.min(closestPreviouslyReached, distance(visit.stand(), target));
			if (near(visit.stand(), proposed.landing())) {
				repeatsEarlierStand = true;
			}
		}
		// A physically different height/route is still allowed when it achieves a
		// genuinely new best approach. Reject the known A-B-C-A oscillation when it
		// returns to an old stand without surpassing any recently reached stand.
		return repeatsEarlierStand
				&& distance(proposed.landing(), target) + NEW_BEST_PROGRESS_BLOCKS
						>= closestPreviouslyReached;
	}

	void clear() {
		this.visits.clear();
		this.playerId = null;
		this.targetAnchor = null;
		this.latestTick = Long.MIN_VALUE;
	}

	private void updateContext(UUID playerId, BlockPos target, long now) {
		if (!playerId.equals(this.playerId)
				|| this.targetAnchor == null
				|| this.targetAnchor.getSquaredDistance(target) > TARGET_RESET_DISTANCE_SQUARED
				|| (this.latestTick != Long.MIN_VALUE && now < this.latestTick)) {
			clear();
		}
		this.playerId = playerId;
		if (this.targetAnchor == null) {
			this.targetAnchor = target.toImmutable();
		}
		this.latestTick = now;
		while (!this.visits.isEmpty()
				&& now - this.visits.peekFirst().tick() > HISTORY_TICKS) {
			this.visits.removeFirst();
		}
	}

	private void add(BlockPos pos, long now) {
		this.visits.addLast(new Visit(pos.toImmutable(), now));
		while (this.visits.size() > MAX_VISITED_STANDS) {
			this.visits.removeFirst();
		}
	}

	private static boolean near(BlockPos a, BlockPos b) {
		return Math.abs(a.getX() - b.getX()) <= 1
				&& Math.abs(a.getY() - b.getY()) <= 1
				&& Math.abs(a.getZ() - b.getZ()) <= 1;
	}

	private static double distance(BlockPos a, BlockPos b) {
		return Math.sqrt(a.getSquaredDistance(b));
	}
}
