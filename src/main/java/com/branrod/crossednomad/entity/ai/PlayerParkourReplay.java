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

	private PlayerParkourTrail.Link activeLink;
	private long expiresAt = Long.MIN_VALUE;
	private boolean airborneSeen;

	Decision start(
			PlayerParkourTrail.Link link,
			long now,
			double actorX,
			double actorY,
			double actorZ,
			boolean onGround,
			boolean linkValid) {
		if (this.activeLink != null
				|| !canStart(link, now, actorX, actorY, actorZ, onGround, linkValid)) {
			return Decision.NONE;
		}
		this.activeLink = link;
		this.expiresAt = now + MAX_REPLAY_TICKS;
		this.airborneSeen = false;
		return Decision.TAKEOFF;
	}

	Decision tick(
			long now,
			double actorX,
			double actorY,
			double actorZ,
			boolean onGround,
			boolean linkValid) {
		PlayerParkourTrail.Link link = this.activeLink;
		if (link == null) {
			return Decision.NONE;
		}
		if (now > this.expiresAt || !linkValid) {
			reset();
			return Decision.ABORT;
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

	void reset() {
		this.activeLink = null;
		this.expiresAt = Long.MIN_VALUE;
		this.airborneSeen = false;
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
		double dx = link.landing().getX() - link.launch().getX();
		double dz = link.landing().getZ() - link.launch().getZ();
		double distance = Math.sqrt(dx * dx + dz * dz);
		if (distance < 0.0001D) {
			return new Vec3d(0.0D, verticalVelocity, 0.0D);
		}
		double speed = Math.max(
				MIN_TAKEOFF_HORIZONTAL_SPEED,
				Math.min(MAX_TAKEOFF_HORIZONTAL_SPEED, distance * TAKEOFF_SPEED_PER_BLOCK));
		return new Vec3d(dx / distance * speed, verticalVelocity, dz / distance * speed);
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
		TAKEOFF,
		STEER,
		COMPLETE,
		ABORT
	}
}
