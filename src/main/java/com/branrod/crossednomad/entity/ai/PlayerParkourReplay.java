package com.branrod.crossednomad.entity.ai;

import net.minecraft.util.math.Vec3d;

/**
 * Bounded state for replaying one recently observed player parkour link.
 * This class decides commitment/finish only; the traversal goal remains the sole MOVE owner.
 */
final class PlayerParkourReplay {
	static final long MAX_REPLAY_TICKS = 30L;
	private static final double MAX_REPLAY_HORIZONTAL_DISTANCE_SQUARED = 3.5D * 3.5D;
	private static final double LAUNCH_RADIUS_SQUARED = 0.85D * 0.85D;
	private static final double LANDING_RADIUS_SQUARED = 1.25D * 1.25D;
	private static final double MAX_VERTICAL_ERROR = 0.75D;
	private static final int MIN_VERTICAL_DELTA = -2;
	private static final int MAX_VERTICAL_DELTA = 1;
	private static final double TAKEOFF_SPEED_PER_BLOCK = 0.155D;
	private static final double MIN_TAKEOFF_HORIZONTAL_SPEED = 0.20D;
	private static final double MAX_TAKEOFF_HORIZONTAL_SPEED = 0.48D;

	/** A run-up crosses at most a few blocks of one crown top; it never becomes general navigation. */
	static final long MAX_RUN_UP_TICKS = 24L;
	private static final double MAX_RUN_UP_DISTANCE_SQUARED = 4.5D * 4.5D;
	/** Named jumps from the takeoff cell's forward edge, never from behind its center. */
	private static final double MAX_TAKEOFF_LAG = 0.1D;
	/** Below the crown top by more than this, a run-up has become a fall. */
	private static final double RUN_UP_DROP_TOLERANCE = 0.25D;

	private PlayerParkourTrail.Link activeLink;
	private long expiresAt = Long.MIN_VALUE;
	private boolean airborneSeen;
	private boolean runningUp;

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
		if (this.activeLink != null) {
			return Decision.NONE;
		}
		if (canStart(link, now, actorX, actorY, actorZ, onGround, linkValid)
				&& (!runUpClear || atTakeoffEdge(link, actorX, actorZ))) {
			this.activeLink = link;
			this.expiresAt = now + MAX_REPLAY_TICKS;
			this.airborneSeen = false;
			this.runningUp = false;
			return Decision.TAKEOFF;
		}
		if (runUpClear
				&& canStart(link, now, link.launch().getX() + 0.5D, actorY, link.launch().getZ() + 0.5D, onGround, linkValid)
				&& near(link.launch(), actorX, actorY, actorZ, MAX_RUN_UP_DISTANCE_SQUARED)) {
			this.activeLink = link;
			this.expiresAt = now + MAX_RUN_UP_TICKS;
			this.airborneSeen = false;
			this.runningUp = true;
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
		PlayerParkourTrail.Link link = this.activeLink;
		if (link == null) {
			return Decision.NONE;
		}
		if (now > this.expiresAt || !linkValid) {
			reset();
			return Decision.ABORT;
		}

		if (this.runningUp) {
			if (actorY < link.launch().getY() - RUN_UP_DROP_TOLERANCE) {
				reset();
				return Decision.ABORT;
			}
			if (onGround
					&& near(link.launch(), actorX, actorY, actorZ, LAUNCH_RADIUS_SQUARED)
					&& atTakeoffEdge(link, actorX, actorZ)) {
				this.runningUp = false;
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
			this.airborneSeen = true;
			return Decision.STEER;
		}

		if (!this.airborneSeen) {
			if (!near(link.launch(), actorX, actorY, actorZ, LAUNCH_RADIUS_SQUARED)) {
				reset();
				return Decision.ABORT;
			}
			return Decision.TAKEOFF;
		}

		Decision landed = near(link.landing(), actorX, actorY, actorZ, LANDING_RADIUS_SQUARED)
				? Decision.COMPLETE : Decision.ABORT;
		reset();
		return landed;
	}

	boolean isActive() {
		return this.activeLink != null;
	}

	PlayerParkourTrail.Link activeLink() {
		return this.activeLink;
	}

	boolean isRunningUp() {
		return this.runningUp;
	}

	void reset() {
		this.activeLink = null;
		this.expiresAt = Long.MIN_VALUE;
		this.airborneSeen = false;
		this.runningUp = false;
	}

	static boolean canStart(
			PlayerParkourTrail.Link link,
			long now,
			double actorX,
			double actorY,
			double actorZ,
			boolean onGround,
			boolean linkValid) {
		return link != null
				&& onGround
				&& linkValid
				&& now >= link.landingTick()
				&& now - link.landingTick() <= PlayerParkourTrail.LINK_TTL_TICKS
				&& link.horizontalDistanceSquared() <= MAX_REPLAY_HORIZONTAL_DISTANCE_SQUARED
				&& link.verticalDelta() >= MIN_VERTICAL_DELTA
				&& link.verticalDelta() <= MAX_VERTICAL_DELTA
				&& near(link.launch(), actorX, actorY, actorZ, LAUNCH_RADIUS_SQUARED);
	}

	static Vec3d takeoffVelocity(PlayerParkourTrail.Link link, double verticalVelocity) {
		if (link == null) {
			return new Vec3d(0.0D, verticalVelocity, 0.0D);
		}
		return takeoffVelocity(link, link.launch().getX() + 0.5D, link.launch().getZ() + 0.5D, verticalVelocity);
	}

	/**
	 * Aims from where the actor actually stands to the landing center. An off-center takeoff
	 * (anywhere inside the launch radius) otherwise flies parallel to the planned line and lands
	 * off-center, which compounds across consecutive hops.
	 */
	static Vec3d takeoffVelocity(PlayerParkourTrail.Link link, double actorX, double actorZ, double verticalVelocity) {
		if (link == null) {
			return new Vec3d(0.0D, verticalVelocity, 0.0D);
		}
		double dx = link.landing().getX() + 0.5D - actorX;
		double dz = link.landing().getZ() + 0.5D - actorZ;
		double distance = Math.sqrt(dx * dx + dz * dz);
		if (distance < 0.0001D) {
			return new Vec3d(0.0D, verticalVelocity, 0.0D);
		}
		double speed = Math.max(
				MIN_TAKEOFF_HORIZONTAL_SPEED,
				Math.min(MAX_TAKEOFF_HORIZONTAL_SPEED, distance * TAKEOFF_SPEED_PER_BLOCK));
		return new Vec3d(dx / distance * speed, verticalVelocity, dz / distance * speed);
	}

	/** At, or at most a hair behind, the launch center measured along the jump direction. */
	private static boolean atTakeoffEdge(PlayerParkourTrail.Link link, double actorX, double actorZ) {
		double jumpX = link.landing().getX() - link.launch().getX();
		double jumpZ = link.landing().getZ() - link.launch().getZ();
		double length = Math.sqrt(jumpX * jumpX + jumpZ * jumpZ);
		if (length < 0.0001D) {
			return true;
		}
		double offsetX = actorX - (link.launch().getX() + 0.5D);
		double offsetZ = actorZ - (link.launch().getZ() + 0.5D);
		return (offsetX * jumpX + offsetZ * jumpZ) / length >= -MAX_TAKEOFF_LAG;
	}

	/** Where a run-up aims: just past the launch center toward the landing, still on the cell. */
	static Vec3d takeoffEdge(PlayerParkourTrail.Link link) {
		double jumpX = link.landing().getX() - link.launch().getX();
		double jumpZ = link.landing().getZ() - link.launch().getZ();
		double length = Math.max(0.0001D, Math.sqrt(jumpX * jumpX + jumpZ * jumpZ));
		return new Vec3d(
				link.launch().getX() + 0.5D + jumpX / length * 0.35D,
				link.launch().getY(),
				link.launch().getZ() + 0.5D + jumpZ / length * 0.35D);
	}

	private static boolean near(
			net.minecraft.util.math.BlockPos feet,
			double actorX,
			double actorY,
			double actorZ,
			double horizontalRadiusSquared) {
		double dx = actorX - (feet.getX() + 0.5D);
		double dz = actorZ - (feet.getZ() + 0.5D);
		return dx * dx + dz * dz <= horizontalRadiusSquared
				&& Math.abs(actorY - feet.getY()) <= MAX_VERTICAL_ERROR;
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
