package com.branrod.crossednomad.entity.ai;

import java.util.Objects;
import java.util.UUID;

import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

/**
 * Bounded, geometry-free target-course hysteresis for an already certified walking route.
 * This class does not certify paths or move entities: traversal must still prove the live
 * endpoint is usable by the current player and recheck the full path's terrain safety.
 */
final class CrossedPursuitWalkCommitment {
	private static final long MAX_AGE_TICKS = 40L;
	private static final double MAX_TARGET_DRIFT_SQUARED = 4.0D;
	private static final double MIN_HEADING_COSINE = 0.25881904510252074D; // 75 degrees
	private static final double MIN_COURSE_LENGTH_SQUARED = 0.0009D;
	private static final double MIN_FORWARD_HOLD_COSINE = 0.95D;
	private static final double MAX_FORWARD_HOLD_DRIFT_SQUARED = 16.0D;
	private static final double MIN_FORWARD_HOLD_REMAINING_DISTANCE_SQUARED = 16.0D;

	private UUID targetId;
	private BlockPos from;
	private BlockPos endpoint;
	private Vec3d course = Vec3d.ZERO;
	private long chosenAt;

	void commit(UUID targetId, BlockPos from, BlockPos endpoint, Vec3d course, long now) {
		if (targetId == null || from == null || endpoint == null) {
			clear();
			return;
		}
		this.targetId = targetId;
		this.from = from.toImmutable();
		this.endpoint = endpoint.toImmutable();
		this.course = horizontal(course);
		this.chosenAt = now;
	}

	boolean retain(UUID targetId, BlockPos liveTarget, Vec3d velocity, long now) {
		if (this.endpoint == null || liveTarget == null || !Objects.equals(this.targetId, targetId)
				|| now < this.chosenAt || now - this.chosenAt > MAX_AGE_TICKS
				|| Math.abs(liveTarget.getY() - this.endpoint.getY()) > 1
				|| horizontalDistanceSquared(liveTarget, this.endpoint) > MAX_TARGET_DRIFT_SQUARED) {
			return false;
		}
		Vec3d current = horizontal(velocity);
		if (this.course.horizontalLengthSquared() >= MIN_COURSE_LENGTH_SQUARED
				&& current.horizontalLengthSquared() >= MIN_COURSE_LENGTH_SQUARED
				&& cosine(this.course.x, this.course.z, current.x, current.z) < MIN_HEADING_COSINE) {
			return false;
		}
		// A sudden turn around the pursuer can invalidate an endpoint even before the
		// target's displacement grows. Keep the original origin, never slide the baseline.
		double originalX = this.endpoint.getX() - this.from.getX();
		double originalZ = this.endpoint.getZ() - this.from.getZ();
		double currentX = liveTarget.getX() - this.from.getX();
		double currentZ = liveTarget.getZ() - this.from.getZ();
		return originalX * originalX + originalZ * originalZ < 4.0D
				|| currentX * currentX + currentZ * currentZ < 4.0D
				|| cosine(originalX, originalZ, currentX, currentZ) >= MIN_HEADING_COSINE;
	}

	/**
	 * A stale endpoint is NOT a complete path to a moving player. It may, however,
	 * remain a safe, unfinished walking command for the few ticks before the ALREADY
	 * scheduled vanilla reprobe when the same player continues straight ahead.
	 * Callers must independently prove live path ownership and terrain safety.
	 */
	static boolean holdForwardUntilProbe(BlockPos actor, BlockPos endpoint,
			BlockPos previousTarget, BlockPos currentTarget,
			long now, long nextProbeAt, int remainingNodes) {
		if (actor == null || endpoint == null || previousTarget == null || currentTarget == null
				|| now >= nextProbeAt || remainingNodes < 3
				|| previousTarget.getY() != currentTarget.getY()
				|| endpoint.getY() != currentTarget.getY()
				|| horizontalDistanceSquared(currentTarget, endpoint) > MAX_FORWARD_HOLD_DRIFT_SQUARED
				|| horizontalDistanceSquared(actor, endpoint) < MIN_FORWARD_HOLD_REMAINING_DISTANCE_SQUARED) {
			return false;
		}
		double shiftX = (double) currentTarget.getX() - previousTarget.getX();
		double shiftZ = (double) currentTarget.getZ() - previousTarget.getZ();
		double shiftSquared = shiftX * shiftX + shiftZ * shiftZ;
		// Only a single forward target-block transition, never a lateral turn,
		// reversal, teleport or unknown course.
		if (shiftSquared < 1.0D || shiftSquared > 2.0D) {
			return false;
		}
		double aheadX = (double) endpoint.getX() - actor.getX();
		double aheadZ = (double) endpoint.getZ() - actor.getZ();
		return cosine(shiftX, shiftZ, aheadX, aheadZ) >= MIN_FORWARD_HOLD_COSINE;
	}

	void clear() {
		this.targetId = null;
		this.from = null;
		this.endpoint = null;
		this.course = Vec3d.ZERO;
		this.chosenAt = 0L;
	}

	private static double horizontalDistanceSquared(BlockPos a, BlockPos b) {
		double dx = a.getX() - b.getX();
		double dz = a.getZ() - b.getZ();
		return dx * dx + dz * dz;
	}

	private static Vec3d horizontal(Vec3d velocity) {
		return velocity == null ? Vec3d.ZERO : new Vec3d(velocity.x, 0.0D, velocity.z);
	}

	private static double cosine(double ax, double az, double bx, double bz) {
		return (ax * bx + az * bz) / Math.sqrt((ax * ax + az * az) * (bx * bx + bz * bz));
	}
}
