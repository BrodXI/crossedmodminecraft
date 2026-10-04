package com.branrod.crossednomad.entity.ai;

import java.util.ArrayDeque;
import java.util.Iterator;
import java.util.UUID;

import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;

/**
 * Cheap motion model of the pursued player: a short position history, a windowed horizontal
 * velocity, and an intercept point led along that velocity. It only informs parkour route
 * scoring; vanilla navigation and arrival keep using the live target.
 */
final class PursuitTargetPredictor {
	static final long MAX_SAMPLE_AGE_TICKS = 5L;
	static final double MAX_LEAD = 4.0D;
	private static final int MAX_SAMPLES = 16;
	private static final long VELOCITY_WINDOW_TICKS = 10L;
	private static final long MIN_VELOCITY_WINDOW_TICKS = 3L;
	/** Rough Named chase speed; converts the gap to an intercept horizon. */
	private static final double PURSUER_SPEED = 0.25D;
	private static final double MAX_HORIZON_TICKS = 15.0D;
	private static final double MIN_SPEED = 0.03D;
	private static final double MAX_SPEED = 0.6D;
	private static final double MIN_HEADING_COSINE = 0.25881904510252074D; // cos(75 degrees)
	/** Faster than any sprint-jump: a teleport, respawn or vehicle jump, not running motion. */
	private static final double TELEPORT_BLOCKS_PER_TICK = 1.5D;

	private final ArrayDeque<Sample> samples = new ArrayDeque<>(MAX_SAMPLES);
	private UUID targetId;
	private int lastGroundedY = Integer.MIN_VALUE;

	void observe(UUID id, Vec3d pos, boolean onGround, long tick) {
		observe(id, pos, onGround, tick, Integer.MIN_VALUE);
	}

	void observe(UUID id, Vec3d pos, boolean onGround, long tick, int groundedFeetY) {
		if (id == null || pos == null) {
			reset();
			return;
		}
		if (!id.equals(this.targetId)) {
			reset();
			this.targetId = id;
		}
		Sample latest = this.samples.peekLast();
		if (latest != null) {
			if (tick <= latest.tick()) {
				return;
			}
			double allowed = TELEPORT_BLOCKS_PER_TICK * (tick - latest.tick()) + 1.0D;
			if (horizontalDistanceSquared(latest.pos(), pos) > allowed * allowed
					|| Math.abs(pos.y - latest.pos().y) > allowed) {
				this.samples.clear();
				this.lastGroundedY = Integer.MIN_VALUE;
			}
		}
		if (this.samples.size() >= MAX_SAMPLES) {
			this.samples.removeFirst();
		}
		this.samples.addLast(new Sample(pos, tick));
		if (onGround) {
			this.lastGroundedY = groundedFeetY != Integer.MIN_VALUE
					? groundedFeetY
					: MathHelper.floor(pos.y + 1.0E-4D);
		}
	}

	void reset() {
		this.samples.clear();
		this.targetId = null;
		this.lastGroundedY = Integer.MIN_VALUE;
	}

	/** Horizontal blocks/tick over the recent window; zero when motion is unknown or negligible. */
	Vec3d velocity(long now) {
		Sample latest = this.samples.peekLast();
		if (latest == null || now - latest.tick() > MAX_SAMPLE_AGE_TICKS) {
			return Vec3d.ZERO;
		}
		Sample oldest = null;
		for (Iterator<Sample> it = this.samples.iterator(); it.hasNext(); ) {
			Sample sample = it.next();
			if (latest.tick() - sample.tick() <= VELOCITY_WINDOW_TICKS) {
				oldest = sample;
				break;
			}
		}
		long span = oldest == null ? 0L : latest.tick() - oldest.tick();
		if (span < MIN_VELOCITY_WINDOW_TICKS) {
			return Vec3d.ZERO;
		}
		Vec3d longVelocity = velocityBetween(oldest, latest);
		Sample recentOldest = recentOldest(latest);
		Vec3d recentVelocity = recentOldest == null ? Vec3d.ZERO : velocityBetween(recentOldest, latest);
		double longSpeed = longVelocity.horizontalLength();
		double recentSpeed = recentVelocity.horizontalLength();
		Vec3d olderVelocity = recentOldest != null
				&& recentOldest.tick() - oldest.tick() >= MIN_VELOCITY_WINDOW_TICKS
				? velocityBetween(oldest, recentOldest)
				: Vec3d.ZERO;
		double olderSpeed = olderVelocity.horizontalLength();
		// A sustained cutback can cancel the ten-tick average to zero for several ticks. During
		// that dead zone the grounded run-up is still reversible. The same is true for a sharp
		// sideways cut: compare the minimum reliable recent window with the uncontaminated older
		// course rather than the blended long window, which can hide a 90-degree turn.
		if (recentSpeed >= MIN_SPEED
				&& (longSpeed < MIN_SPEED
						|| longVelocity.x * recentVelocity.x + longVelocity.z * recentVelocity.z < 0.0D
						|| courseTurned(olderVelocity, olderSpeed, recentVelocity, recentSpeed))) {
			return clampVelocity(recentVelocity, recentSpeed);
		}
		double speed = longSpeed;
		if (speed < MIN_SPEED) {
			return Vec3d.ZERO;
		}
		return clampVelocity(longVelocity, speed);
	}

	/**
	 * Minimum reliable recent course for decisions that are still reversible this tick. Route
	 * scoring keeps the smoother velocity(), while grounded run-up commitment must compare this
	 * course with the route's frozen heading so a gradual turn cannot move its own baseline.
	 */
	Vec3d recentVelocity(long now) {
		Sample latest = this.samples.peekLast();
		if (latest == null || now - latest.tick() > MAX_SAMPLE_AGE_TICKS) {
			return Vec3d.ZERO;
		}
		Iterator<Sample> recent = this.samples.descendingIterator();
		Sample newest = recent.hasNext() ? recent.next() : null;
		Sample previous = recent.hasNext() ? recent.next() : null;
		Sample prior = recent.hasNext() ? recent.next() : null;
		if (newest == null || previous == null || prior == null) {
			return Vec3d.ZERO;
		}
		Vec3d first = velocityBetween(prior, previous);
		Vec3d second = velocityBetween(previous, newest);
		double firstSpeed = first.horizontalLength();
		double secondSpeed = second.horizontalLength();
		if (firstSpeed < MIN_SPEED || secondSpeed < MIN_SPEED
				|| courseTurned(first, firstSpeed, second, secondSpeed)) {
			return Vec3d.ZERO;
		}
		Vec3d persistent = velocityBetween(prior, newest);
		double speed = persistent.horizontalLength();
		return speed >= MIN_SPEED ? clampVelocity(persistent, speed) : Vec3d.ZERO;
	}

	private static boolean courseTurned(Vec3d older, double olderSpeed, Vec3d recent, double recentSpeed) {
		if (olderSpeed < MIN_SPEED || recentSpeed < MIN_SPEED) {
			return false;
		}
		double cosine = (older.x * recent.x + older.z * recent.z) / (olderSpeed * recentSpeed);
		return cosine < MIN_HEADING_COSINE;
	}

	private Sample recentOldest(Sample latest) {
		for (Iterator<Sample> it = this.samples.descendingIterator(); it.hasNext(); ) {
			Sample sample = it.next();
			if (latest.tick() - sample.tick() >= MIN_VELOCITY_WINDOW_TICKS) {
				return sample;
			}
		}
		return null;
	}

	private static Vec3d velocityBetween(Sample oldest, Sample latest) {
		double span = latest.tick() - oldest.tick();
		return new Vec3d((latest.pos().x - oldest.pos().x) / span, 0.0D,
				(latest.pos().z - oldest.pos().z) / span);
	}

	private static Vec3d clampVelocity(Vec3d velocity, double speed) {
		double scale = speed > MAX_SPEED ? MAX_SPEED / speed : 1.0D;
		return new Vec3d(velocity.x * scale, 0.0D, velocity.z * scale);
	}

	/**
	 * Feet block where the pursuit should aim: the latest position led by the observed velocity
	 * for roughly the time Named needs to close the gap, at the target's last grounded height.
	 * Returns null when the target has not been observed recently.
	 */
	BlockPos predict(Vec3d pursuer, long now) {
		Sample latest = this.samples.peekLast();
		if (latest == null || now - latest.tick() > MAX_SAMPLE_AGE_TICKS) {
			return null;
		}
		Vec3d velocity = velocity(now);
		double leadX = 0.0D;
		double leadZ = 0.0D;
		double speed = velocity.horizontalLength();
		if (speed > 0.0D && pursuer != null) {
			double gap = Math.sqrt(horizontalDistanceSquared(pursuer, latest.pos()));
			double horizon = Math.min(MAX_HORIZON_TICKS, gap / PURSUER_SPEED);
			double lead = Math.min(MAX_LEAD, speed * horizon);
			leadX = velocity.x / speed * lead;
			leadZ = velocity.z / speed * lead;
		}
		int y = this.lastGroundedY != Integer.MIN_VALUE ? this.lastGroundedY : MathHelper.floor(latest.pos().y);
		return BlockPos.ofFloored(latest.pos().x + leadX, y, latest.pos().z + leadZ);
	}

	private static double horizontalDistanceSquared(Vec3d first, Vec3d second) {
		double dx = first.x - second.x;
		double dz = first.z - second.z;
		return dx * dx + dz * dz;
	}

	private record Sample(Vec3d pos, long tick) {
	}
}
