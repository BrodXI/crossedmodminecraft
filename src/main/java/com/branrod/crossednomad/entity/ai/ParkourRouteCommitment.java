package com.branrod.crossednomad.entity.ai;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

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
	private static final double MIN_COURSE_LENGTH_SQUARED = 0.000001D;

	private List<PlayerParkourTrail.Link> hops = List.of();
	private int next;
	private BlockPos plannedFrom;
	private BlockPos plannedTarget;
	private UUID targetId;
	private Vec3d plannedTargetCourse = Vec3d.ZERO;
	/** Target height when the active hop was decided: at route commit, then at each retained start. */
	private int activeHopDecisionTargetY = Integer.MIN_VALUE;
	private long createdAt;
	private long lastEventAt;

	void commit(AutonomousParkourPlanner.Route route, long now) {
		commit(route, null, Vec3d.ZERO, now);
	}

	void commit(AutonomousParkourPlanner.Route route, UUID targetId, long now) {
		commit(route, targetId, Vec3d.ZERO, now);
	}

	void commit(AutonomousParkourPlanner.Route route, UUID targetId, Vec3d targetVelocity, long now) {
		if (route == null || route.hops().isEmpty()) {
			clear();
			return;
		}
		this.hops = route.hops();
		this.next = 1;
		this.plannedFrom = route.first().launch();
		this.plannedTarget = route.target();
		this.targetId = targetId;
		this.plannedTargetCourse = plannedCourse(targetVelocity);
		this.activeHopDecisionTargetY = route.target() == null ? Integer.MIN_VALUE : route.target().getY();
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

	/** A retained hop was committed to physical replay while pursuing {@code decisionTarget}. */
	void onHopStarted(long now, BlockPos decisionTarget) {
		if (isActive() && decisionTarget != null) {
			this.activeHopDecisionTargetY = decisionTarget.getY();
		}
		onHopStarted(now);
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
		this.targetId = null;
		this.plannedTargetCourse = Vec3d.ZERO;
		this.activeHopDecisionTargetY = Integer.MIN_VALUE;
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
		return retain(stand, predictedTarget, null, Vec3d.ZERO, now);
	}

	Retention retain(BlockPos stand, BlockPos predictedTarget, UUID targetId, long now) {
		return retain(stand, predictedTarget, targetId, Vec3d.ZERO, now);
	}

	Retention retain(BlockPos stand, BlockPos predictedTarget, UUID targetId, Vec3d targetVelocity, long now) {
		if (!isActive()) {
			return Retention.NONE;
		}
		if (!Objects.equals(this.targetId, targetId)) {
			return Retention.replan("target-changed");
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
		if (turned(predictedTarget, targetVelocity)) {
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

	/**
	 * Reconsiders only the still-reversible grounded run-up. Once takeoff happens, the physical
	 * jump remains atomic and traversal lets replay finish or abort from live geometry instead.
	 */
	Retention reconsiderActiveRunUp(
			BlockPos stand,
			BlockPos predictedTarget,
			UUID targetId,
			PlayerParkourTrail.Link active,
			long now) {
		return reconsiderActiveRunUp(stand, predictedTarget, targetId, Vec3d.ZERO, active, now);
	}

	Retention reconsiderActiveRunUp(
			BlockPos stand,
			BlockPos predictedTarget,
			UUID targetId,
			Vec3d targetVelocity,
			PlayerParkourTrail.Link active,
			long now) {
		if (!isActive()) {
			return Retention.NONE;
		}
		if (!Objects.equals(this.targetId, targetId)) {
			return Retention.replan("target-changed");
		}
		if (predictedTarget == null) {
			return Retention.replan("target-unknown");
		}
		if (now - this.createdAt > ROUTE_MAX_AGE_TICKS) {
			return Retention.replan("age");
		}
		if (this.next < 1 || this.next > this.hops.size()
				|| active == null || !active.landing().equals(this.hops.get(this.next - 1).landing())) {
			return Retention.replan("active-hop-changed");
		}
		if (turned(predictedTarget, targetVelocity)) {
			return Retention.replan("target-turned");
		}
		BlockPos end = this.hops.get(this.hops.size() - 1).landing();
		int activeAndRemainingHops = this.hops.size() - this.next + 1;
		if (stand == null || AutonomousParkourPlanner.routeProgress(
				stand, end, predictedTarget, activeAndRemainingHops) <= 0.0D) {
			return Retention.replan("no-progress");
		}
		// The grounded approach is still reversible. If the player has risen to this crown's
		// height (or above) since this hop was decided, do not commit to an old descending hop;
		// let the planner look again for an elevated continuation before takeoff. A descent that
		// was decided while the target was already level is a deliberate fallback; replanning on
		// that unchanged evidence only re-selects the same hop and restarts the run-up.
		if (active.landing().getY() < stand.getY() && predictedTarget.getY() >= stand.getY()
				&& this.activeHopDecisionTargetY < stand.getY()) {
			return Retention.replan("elevation");
		}
		return new Retention(Kind.RETAIN, active, "retained-run-up");
	}

	private Vec3d plannedCourse(Vec3d targetVelocity) {
		Vec3d course = horizontal(targetVelocity);
		return course.horizontalLengthSquared() >= MIN_COURSE_LENGTH_SQUARED ? course : Vec3d.ZERO;
	}

	private boolean turned(BlockPos predictedTarget, Vec3d targetVelocity) {
		if (courseTurned(targetVelocity)) {
			return true;
		}
		return positionTurned(predictedTarget);
	}

	private boolean courseTurned(Vec3d targetVelocity) {
		Vec3d current = horizontal(targetVelocity);
		double currentLength = current.horizontalLengthSquared();
		if (currentLength < MIN_COURSE_LENGTH_SQUARED) {
			return false;
		}
		double plannedLength = this.plannedTargetCourse.horizontalLengthSquared();
		if (plannedLength < MIN_COURSE_LENGTH_SQUARED) {
			// The predictor needs a few observations before velocity is reliable. Learning that
			// first real course establishes the baseline; it is not itself a player turn.
			this.plannedTargetCourse = current;
			return false;
		}
		double cosine = (this.plannedTargetCourse.x * current.x + this.plannedTargetCourse.z * current.z)
				/ Math.sqrt(plannedLength * currentLength);
		return cosine < MIN_HEADING_COSINE;
	}

	private boolean positionTurned(BlockPos predictedTarget) {
		double plannedX = this.plannedTarget.getX() - this.plannedFrom.getX();
		double plannedZ = this.plannedTarget.getZ() - this.plannedFrom.getZ();
		// Keep one immutable origin for both rays. Using Named's current stand makes a curved
		// route look like a player turn, while using target-to-target displacement mistakes the
		// predictor shortening its lead horizon for a reversal as Named closes the gap.
		double currentX = predictedTarget.getX() - this.plannedFrom.getX();
		double currentZ = predictedTarget.getZ() - this.plannedFrom.getZ();
		double plannedLength = plannedX * plannedX + plannedZ * plannedZ;
		double currentLength = currentX * currentX + currentZ * currentZ;
		if (plannedLength < MIN_HEADING_LENGTH_SQUARED || currentLength < MIN_HEADING_LENGTH_SQUARED) {
			return false;
		}
		double cosine = (plannedX * currentX + plannedZ * currentZ) / Math.sqrt(plannedLength * currentLength);
		return cosine < MIN_HEADING_COSINE;
	}

	private static Vec3d horizontal(Vec3d velocity) {
		return velocity == null ? Vec3d.ZERO : new Vec3d(velocity.x, 0.0D, velocity.z);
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
