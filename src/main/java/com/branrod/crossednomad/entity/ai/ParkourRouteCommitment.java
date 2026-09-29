package com.branrod.crossednomad.entity.ai;

import java.util.List;

import net.minecraft.util.math.BlockPos;

/**
 * The autonomous parkour route Named is currently executing. It keeps route intent across
 * landings so the next planned hop continues without a fresh search, and names the reason
 * whenever the route should be replanned instead. It never moves anything and never
 * validates world geometry itself: traversal revalidates each retained hop live.
 */
final class ParkourRouteCommitment {
	/** A landing must lead into the next hop promptly; otherwise vanilla or recovery took over. */
	static final long ROUTE_IDLE_TICKS = 20L;
	/** Periodic reconsideration so a clearly better route can replace an old commitment. */
	static final long ROUTE_MAX_AGE_TICKS = 100L;
	/** cos(75 degrees): a larger swing in the pursuit heading means the player changed course. */
	private static final double MIN_HEADING_COSINE = 0.2588D;
	private static final double MIN_HEADING_LENGTH_SQUARED = 4.0D;

	private List<PlayerParkourTrail.Link> hops = List.of();
	private int next;
	private BlockPos plannedFrom;
	private BlockPos plannedTarget;
	private long createdAt;
	private long lastEventAt;

	void commit(AutonomousParkourPlanner.Route route, long now) {
		if (route == null || route.hops().isEmpty()) {
			clear();
			return;
		}
		this.hops = route.hops();
		this.next = 1;
		this.plannedFrom = route.first().launch();
		this.plannedTarget = route.target();
		this.createdAt = now;
		this.lastEventAt = now;
	}

	/** The first hop is committed together with the route; later hops advance on completion. */
	void onHopCompleted(BlockPos landing, long now) {
		if (!isActive() || this.next < 1 || landing == null
				|| !landing.equals(this.hops.get(this.next - 1).landing())) {
			clear();
			return;
		}
		this.lastEventAt = now;
	}

	/** A retained hop was committed to physical replay. */
	void onHopStarted(long now) {
		if (isActive()) {
			this.next++;
			this.lastEventAt = now;
		}
	}

	void clear() {
		this.hops = List.of();
		this.next = 0;
		this.plannedFrom = null;
		this.plannedTarget = null;
		this.createdAt = 0L;
		this.lastEventAt = 0L;
	}

	boolean isActive() {
		return !this.hops.isEmpty();
	}

	int remainingHops() {
		return isActive() ? Math.max(0, this.hops.size() - this.next) : 0;
	}

	Retention retain(BlockPos stand, BlockPos predictedTarget, long now) {
		if (!isActive()) {
			return Retention.NONE;
		}
		if (this.next >= this.hops.size()) {
			return Retention.replan("exhausted");
		}
		if (now - this.lastEventAt > ROUTE_IDLE_TICKS) {
			return Retention.replan("idle");
		}
		if (now - this.createdAt > ROUTE_MAX_AGE_TICKS) {
			return Retention.replan("age");
		}
		PlayerParkourTrail.Link hop = this.hops.get(this.next);
		// The next hop may begin with a run-up to its takeoff edge, so Named must be where the
		// previous hop put it; replay COMPLETE can fire one block short of the nominal cell.
		if (stand == null || !near(stand, this.hops.get(this.next - 1).landing())) {
			return Retention.replan("off-route");
		}
		if (predictedTarget == null) {
			return Retention.replan("target-unknown");
		}
		if (turned(stand, predictedTarget)) {
			return Retention.replan("target-turned");
		}
		BlockPos end = this.hops.get(this.hops.size() - 1).landing();
		if (AutonomousParkourPlanner.routeProgress(stand, end, predictedTarget, remainingHops()) <= 0.0D) {
			return Retention.replan("no-progress");
		}
		// Descending while the player is level or above is re-decided from here, where the
		// planner can check for an elevated continuation that did not exist at plan time.
		if (hop.landing().getY() < stand.getY() && predictedTarget.getY() >= stand.getY()) {
			return Retention.replan("elevation");
		}
		return new Retention(Kind.RETAIN, hop, "retained");
	}

	private boolean turned(BlockPos stand, BlockPos predictedTarget) {
		double plannedX = this.plannedTarget.getX() - this.plannedFrom.getX();
		double plannedZ = this.plannedTarget.getZ() - this.plannedFrom.getZ();
		double currentX = predictedTarget.getX() - stand.getX();
		double currentZ = predictedTarget.getZ() - stand.getZ();
		double plannedLength = plannedX * plannedX + plannedZ * plannedZ;
		double currentLength = currentX * currentX + currentZ * currentZ;
		if (plannedLength < MIN_HEADING_LENGTH_SQUARED || currentLength < MIN_HEADING_LENGTH_SQUARED) {
			return false;
		}
		double cosine = (plannedX * currentX + plannedZ * currentZ) / Math.sqrt(plannedLength * currentLength);
		return cosine < MIN_HEADING_COSINE;
	}

	private static boolean near(BlockPos first, BlockPos second) {
		return Math.abs(first.getX() - second.getX()) <= 1
				&& Math.abs(first.getY() - second.getY()) <= 1
				&& Math.abs(first.getZ() - second.getZ()) <= 1;
	}

	enum Kind {
		NONE,
		RETAIN,
		REPLAN
	}

	record Retention(Kind kind, PlayerParkourTrail.Link nextHop, String reason) {
		static final Retention NONE = new Retention(Kind.NONE, null, "none");

		static Retention replan(String reason) {
			return new Retention(Kind.REPLAN, null, reason);
		}

		BlockPos nextLanding() {
			return this.nextHop == null ? null : this.nextHop.landing();
		}
	}
}
