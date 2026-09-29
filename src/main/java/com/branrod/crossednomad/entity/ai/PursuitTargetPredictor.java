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
	/** Faster than any sprint-jump: a teleport, respawn or vehicle jump, not running motion. */
	private static final double TELEPORT_BLOCKS_PER_TICK = 1.5D;

	private final ArrayDeque<Sample> samples = new ArrayDeque<>(MAX_SAMPLES);
	private UUID targetId;
	private int lastGroundedY = Integer.MIN_VALUE;

	void observe(UUID id, Vec3d pos, boolean onGround, long tick) {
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
			this.lastGroundedY = MathHelper.floor(pos.y + 1.0E-4D);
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
		double vx = (latest.pos().x - oldest.pos().x) / span;
		double vz = (latest.pos().z - oldest.pos().z) / span;
		double speed = Math.sqrt(vx * vx + vz * vz);
		if (speed < MIN_SPEED) {
			return Vec3d.ZERO;
		}
		double scale = speed > MAX_SPEED ? MAX_SPEED / speed : 1.0D;
		return new Vec3d(vx * scale, 0.0D, vz * scale);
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
