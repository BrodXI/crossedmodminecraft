package com.branrod.crossednomad.entity.ai;

import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

/**
 * Bounded state for replaying one recently observed player parkour link.
 * This class decides commitment/finish only; the traversal goal remains the sole MOVE owner.
 */
final class PlayerParkourReplay {
	static final long MAX_REPLAY_TICKS = 30L;
	private static final double LAUNCH_RADIUS_SQUARED = 0.85D * 0.85D;
	private static final double LANDING_RADIUS_SQUARED = 1.25D * 1.25D;
	private static final double MAX_VERTICAL_ERROR = 0.75D;
	private static final int MIN_VERTICAL_DELTA = -2;
	private static final int MAX_VERTICAL_DELTA = 1;

	/** A run-up crosses at most a few blocks of one crown top; it never becomes general navigation. */
	static final long MAX_RUN_UP_TICKS = 24L;
	private static final double MAX_RUN_UP_DISTANCE_SQUARED = 4.5D * 4.5D;
	/** Named jumps from the takeoff cell's forward edge, never from behind its center. */
	private static final double MAX_TAKEOFF_LAG = 0.1D;
	private static final double TAKEOFF_EDGE_OFFSET = 0.35D;
	/** Keep the run-up on the intended jump line instead of launching from a side corner. */
	private static final double MAX_TAKEOFF_CROSS_TRACK = MAX_TAKEOFF_LAG;
	private static final double TAKEOFF_EDGE_EPSILON = 0.000001D;
	/** Below the crown top by more than this, a run-up has become a fall. */
	private static final double RUN_UP_DROP_TOLERANCE = 0.25D;

	private PlayerParkourTrail.Link activeLink;
	private long expiresAt = Long.MIN_VALUE;
	/** Phase 3C: one explicit, mutually exclusive movement phase for the active physical link. */
	private Phase phase = Phase.IDLE;
	private double runUpFloorY = Double.NaN;
	private double launchStandY = Double.NaN;
	private double landingStandY = Double.NaN;

	Decision start(
			PlayerParkourTrail.Link link,
			long now,
			double actorX,
			double actorY,
			double actorZ,
			boolean onGround,
			boolean linkValid) {
		return start(link, now, actorX, actorY, actorZ, onGround, linkValid, false);
	}

	/**
	 * Commits one link. Without run-up support an actor at the launch takes off now. With a
	 * supported straight run-up it first runs to the launch cell's forward edge and jumps there,
	 * so the jump is never longer than planned.
	 */
	Decision start(
			PlayerParkourTrail.Link link,
			long now,
			double actorX,
			double actorY,
			double actorZ,
			boolean onGround,
			boolean linkValid,
			boolean runUpClear) {
		return start(link, now, actorX, actorY, actorZ, onGround, linkValid, runUpClear, false);
	}

	Decision start(
			PlayerParkourTrail.Link link,
			long now,
			double actorX,
			double actorY,
			double actorZ,
			boolean onGround,
			boolean linkValid,
			boolean runUpClear,
			boolean extendedRunUp) {
		return start(link, now, actorX, actorY, actorZ, onGround, linkValid, runUpClear, extendedRunUp,
				link == null ? Double.NaN : link.launch().getY(),
				link == null ? Double.NaN : link.landing().getY());
	}

	Decision start(
			PlayerParkourTrail.Link link,
			long now,
			double actorX,
			double actorY,
			double actorZ,
			boolean onGround,
			boolean linkValid,
			boolean runUpClear,
			boolean extendedRunUp,
			double launchStandY,
			double landingStandY) {
		if (this.activeLink != null) {
			return Decision.NONE;
		}
		if (!Double.isFinite(launchStandY) || !Double.isFinite(landingStandY)) {
			return Decision.NONE;
		}
		if (canStart(link, now, actorX, actorY, actorZ, onGround, linkValid, extendedRunUp, launchStandY)
				&& (!runUpClear || atTakeoffEdge(link, actorX, actorZ))) {
			this.activeLink = link;
			this.expiresAt = now + MAX_REPLAY_TICKS;
			this.phase = Phase.TAKEOFF;
			this.launchStandY = launchStandY;
			this.landingStandY = landingStandY;
			return Decision.TAKEOFF;
		}
		if (runUpClear
				&& canStart(link, now, link.launch().getX() + 0.5D, actorY, link.launch().getZ() + 0.5D,
						onGround, linkValid, extendedRunUp, launchStandY)
				// runUpClear is the world-backed support/body-path proof, including fractional
				// surface heights and reachable steps. This gate only keeps the approach local.
				&& horizontallyNear(link.launch(), actorX, actorZ, MAX_RUN_UP_DISTANCE_SQUARED)) {
			this.activeLink = link;
			this.expiresAt = now + MAX_RUN_UP_TICKS;
			this.phase = Phase.RUN_UP;
			this.runUpFloorY = actorY;
			this.launchStandY = launchStandY;
			this.landingStandY = landingStandY;
			return Decision.APPROACH;
		}
		return Decision.NONE;
	}

	Decision tick(
			long now,
			double actorX,
			double actorY,
			double actorZ,
			boolean onGround,
			boolean linkValid) {
		return tick(now, actorX, actorY, actorZ, onGround, linkValid, false);
	}

	Decision tick(
			long now,
			double actorX,
			double actorY,
			double actorZ,
			boolean onGround,
			boolean linkValid,
			boolean runUpClear) {
		return tick(now, actorX, actorY, actorZ, onGround, linkValid, runUpClear,
				this.launchStandY, this.landingStandY);
	}

	Decision tick(
			long now,
			double actorX,
			double actorY,
			double actorZ,
			boolean onGround,
			boolean linkValid,
			boolean runUpClear,
			double liveLaunchStandY,
			double liveLandingStandY) {
		return tick(now, actorX, actorY, actorZ, onGround, linkValid, runUpClear,
				liveLaunchStandY, liveLandingStandY, Double.NaN);
	}

	Decision tick(
			long now,
			double actorX,
			double actorY,
			double actorZ,
			boolean onGround,
			boolean linkValid,
			boolean runUpClear,
			double liveLaunchStandY,
			double liveLandingStandY,
			double actualGroundedStandY) {
		return tick(now, actorX, actorY, actorZ, onGround, linkValid, runUpClear,
				liveLaunchStandY, liveLandingStandY, null, actualGroundedStandY);
	}

	Decision tick(
			long now,
			double actorX,
			double actorY,
			double actorZ,
			boolean onGround,
			boolean linkValid,
			boolean runUpClear,
			double liveLaunchStandY,
			double liveLandingStandY,
			BlockPos actualGroundedStand,
			double actualGroundedStandY) {
		return tick(now, actorX, actorY, actorZ, onGround, linkValid, runUpClear,
				liveLaunchStandY, liveLandingStandY, actualGroundedStand, actualGroundedStandY, Double.NaN);
	}

	/**
	 * @param runUpSupportFloorY lowest world-proven support surface on the remaining clear run-up, or
	 *        NaN when unknown. Stepping down onto that support is approach, not a fall off the crown.
	 */
	Decision tick(
			long now,
			double actorX,
			double actorY,
			double actorZ,
			boolean onGround,
			boolean linkValid,
			boolean runUpClear,
			double liveLaunchStandY,
			double liveLandingStandY,
			BlockPos actualGroundedStand,
			double actualGroundedStandY,
			double runUpSupportFloorY) {
		PlayerParkourTrail.Link link = this.activeLink;
		if (link == null) {
			return Decision.NONE;
		}
		if (now > this.expiresAt) {
			reset();
			return Decision.ABORT;
		}
		boolean safeGroundedTouchdown = this.phase == Phase.AIRBORNE
				&& onGround
				&& Double.isFinite(actualGroundedStandY)
				&& logicallyAdjacent(actualGroundedStand, link.landing());
		if (!linkValid && !safeGroundedTouchdown) {
			reset();
			return Decision.ABORT;
		}
		if (Double.isFinite(liveLaunchStandY)) {
			this.launchStandY = liveLaunchStandY;
		}
		if (Double.isFinite(liveLandingStandY)) {
			this.landingStandY = liveLandingStandY;
		}

		if (this.phase == Phase.RUN_UP) {
			if (onGround && runUpClear) {
				this.runUpFloorY = actorY;
			}
			double floorY = this.runUpFloorY;
			if (runUpClear && Double.isFinite(runUpSupportFloorY)) {
				floorY = Double.isFinite(floorY) ? Math.min(floorY, runUpSupportFloorY) : runUpSupportFloorY;
			}
			if (Double.isFinite(floorY) && actorY < floorY - RUN_UP_DROP_TOLERANCE) {
				reset();
				return Decision.ABORT;
			}
			if (onGround
					&& near(link.launch(), this.launchStandY, actorX, actorY, actorZ, LAUNCH_RADIUS_SQUARED)
					&& atTakeoffEdge(link, actorX, actorZ)) {
				this.phase = Phase.TAKEOFF;
				this.expiresAt = now + MAX_REPLAY_TICKS;
				return Decision.TAKEOFF;
			}
			if (!runUpClear) {
				reset();
				return Decision.ABORT;
			}
			return Decision.APPROACH;
		}

		if (!onGround) {
			this.phase = Phase.AIRBORNE;
			return Decision.STEER;
		}

		if (this.phase == Phase.TAKEOFF) {
			if (!near(link.launch(), this.launchStandY, actorX, actorY, actorZ, LAUNCH_RADIUS_SQUARED)) {
				reset();
				return Decision.ABORT;
			}
			return Decision.TAKEOFF;
		}

		double landingY = safeGroundedTouchdown ? actualGroundedStandY : this.landingStandY;
		Decision landed = near(link.landing(), landingY, actorX, actorY, actorZ, LANDING_RADIUS_SQUARED)
				? Decision.COMPLETE : Decision.ABORT;
		reset();
		return landed;
	}

	/**
	 * The touchdown test replay COMPLETE applies once Named is grounded after real airtime: within the
	 * landing radius of the planned landing, at the height of the planned support or of the safe
	 * neighbouring stand actually carrying Named.
	 */
	static boolean touchdownCompletes(
			PlayerParkourTrail.Link link,
			double landingStandY,
			BlockPos actualStand,
			double actualStandY,
			double actorX,
			double actorY,
			double actorZ) {
		return link != null && touchdownCompletes(
				link.landing(), landingStandY, actualStand, actualStandY, actorX, actorY, actorZ);
	}

	static boolean touchdownCompletes(
			BlockPos landing,
			double landingStandY,
			BlockPos actualStand,
			double actualStandY,
			double actorX,
			double actorY,
			double actorZ) {
		if (landing == null) {
			return false;
		}
		double landingY = Double.isFinite(actualStandY) && logicallyAdjacent(actualStand, landing)
				? actualStandY : landingStandY;
		return Double.isFinite(landingY) && near(landing, landingY, actorX, actorY, actorZ, LANDING_RADIUS_SQUARED);
	}

	private static boolean logicallyAdjacent(BlockPos first, BlockPos second) {
		return first != null && second != null
				&& Math.abs(first.getX() - second.getX()) <= 1
				&& Math.abs(first.getY() - second.getY()) <= 1
				&& Math.abs(first.getZ() - second.getZ()) <= 1;
	}

	boolean isActive() {
		return this.activeLink != null;
	}

	PlayerParkourTrail.Link activeLink() {
		return this.activeLink;
	}

	boolean isRunningUp() {
		return this.phase == Phase.RUN_UP;
	}

	Phase phase() {
		return this.phase;
	}

	void reset() {
		this.activeLink = null;
		this.expiresAt = Long.MIN_VALUE;
		this.phase = Phase.IDLE;
		this.runUpFloorY = Double.NaN;
		this.launchStandY = Double.NaN;
		this.landingStandY = Double.NaN;
	}

	private static boolean canStart(
			PlayerParkourTrail.Link link,
			long now,
			double actorX,
			double actorY,
			double actorZ,
			boolean onGround,
			boolean linkValid,
			boolean extendedRunUp,
			double launchStandY) {
		// Only a SPRINT-band link behind a proven extended run-up may borrow the sprint envelope.
		double maxHorizontalDistanceSquared = maxHorizontalDistanceSquared(
				link == null ? 0 : link.verticalDelta(), extendedRunUp,
				link != null && CrossedMotionModel.jumpKind(link.launch(), link.landing())
						== CrossedMotionModel.JumpKind.SPRINT);
		return link != null
				&& onGround
				&& linkValid
					&& now >= link.landingTick()
					&& now - link.landingTick() <= PlayerParkourTrail.LINK_TTL_TICKS
						&& link.horizontalDistanceSquared() <= maxHorizontalDistanceSquared
						&& cellHorizontalDistanceSquared(link) <= maxHorizontalDistanceSquared
						&& actorToLandingHorizontalDistanceSquared(link, actorX, actorZ) <= maxHorizontalDistanceSquared
					&& link.verticalDelta() >= MIN_VERTICAL_DELTA
				&& link.verticalDelta() <= MAX_VERTICAL_DELTA
						&& near(link.launch(), launchStandY, actorX, actorY, actorZ, LAUNCH_RADIUS_SQUARED);
	}

	/**
	 * A two-block supported run-up has been proven in-world across a four-cell level gap. Keep the
	 * harder rising case and short/standing/demonstrated takeoffs at the established 3.5-block envelope.
	 */
	static double maxHorizontalDistanceSquared(int verticalDelta, boolean extendedRunUp) {
		return CrossedMotionModel.maxHorizontalDistanceSquared(verticalDelta, extendedRunUp);
	}

	static double maxHorizontalDistanceSquared(int verticalDelta, boolean extendedRunUp, boolean sprintJumps) {
		return CrossedMotionModel.maxHorizontalDistanceSquared(verticalDelta, extendedRunUp, sprintJumps);
	}

	/** At the forward-edge target, with only small longitudinal and cross-track error. */
	static boolean atTakeoffEdge(PlayerParkourTrail.Link link, double actorX, double actorZ) {
		double jumpX = link.landing().getX() - link.launch().getX();
		double jumpZ = link.landing().getZ() - link.launch().getZ();
		double length = Math.sqrt(jumpX * jumpX + jumpZ * jumpZ);
		if (length < 0.0001D) {
			return true;
		}
		Vec3d edge = takeoffEdge(link);
		double offsetX = actorX - edge.x;
		double offsetZ = actorZ - edge.z;
		double along = (offsetX * jumpX + offsetZ * jumpZ) / length;
		double crossTrack = Math.abs(offsetX * jumpZ - offsetZ * jumpX) / length;
		return along + TAKEOFF_EDGE_EPSILON >= -MAX_TAKEOFF_LAG
				&& crossTrack <= MAX_TAKEOFF_CROSS_TRACK + TAKEOFF_EDGE_EPSILON;
	}

	/** Where a run-up aims: just past the launch center toward the landing, still on the cell. */
	static Vec3d takeoffEdge(PlayerParkourTrail.Link link) {
		double jumpX = link.landing().getX() - link.launch().getX();
		double jumpZ = link.landing().getZ() - link.launch().getZ();
		double length = Math.max(0.0001D, Math.sqrt(jumpX * jumpX + jumpZ * jumpZ));
		return new Vec3d(
				link.launch().getX() + 0.5D + jumpX / length * TAKEOFF_EDGE_OFFSET,
				link.launch().getY(),
				link.launch().getZ() + 0.5D + jumpZ / length * TAKEOFF_EDGE_OFFSET);
	}

	private static double cellHorizontalDistanceSquared(PlayerParkourTrail.Link link) {
		double dx = link.landing().getX() - link.launch().getX();
		double dz = link.landing().getZ() - link.launch().getZ();
		return dx * dx + dz * dz;
	}

	private static double actorToLandingHorizontalDistanceSquared(
			PlayerParkourTrail.Link link, double actorX, double actorZ) {
		double dx = link.landing().getX() + 0.5D - actorX;
		double dz = link.landing().getZ() + 0.5D - actorZ;
		return dx * dx + dz * dz;
	}

	private static boolean near(
				net.minecraft.util.math.BlockPos feet,
				double standY,
				double actorX,
			double actorY,
			double actorZ,
			double horizontalRadiusSquared) {
		double dx = actorX - (feet.getX() + 0.5D);
		double dz = actorZ - (feet.getZ() + 0.5D);
		return dx * dx + dz * dz <= horizontalRadiusSquared
				&& Math.abs(actorY - standY) <= MAX_VERTICAL_ERROR;
	}

	private static boolean horizontallyNear(
			net.minecraft.util.math.BlockPos feet, double actorX, double actorZ, double horizontalRadiusSquared) {
		double dx = actorX - (feet.getX() + 0.5D);
		double dz = actorZ - (feet.getZ() + 0.5D);
		return dx * dx + dz * dz <= horizontalRadiusSquared;
	}

	private static boolean near(
			net.minecraft.util.math.BlockPos feet,
			double actorX,
			double actorY,
			double actorZ,
			double horizontalRadiusSquared) {
		return near(feet, feet.getY(), actorX, actorY, actorZ, horizontalRadiusSquared);
	}

	enum Phase {
		IDLE, RUN_UP, TAKEOFF, AIRBORNE
	}

	enum Decision {
		NONE,
		APPROACH,
		TAKEOFF,
		STEER,
		COMPLETE,
		ABORT
	}
}
