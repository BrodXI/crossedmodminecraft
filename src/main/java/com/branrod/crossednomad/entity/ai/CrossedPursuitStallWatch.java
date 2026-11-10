package com.branrod.crossednomad.entity.ai;

import java.util.UUID;

import net.minecraft.util.math.Vec3d;

/**
 * Detects a pursuit that has a certified complete walking route but no real ground
 * travel. Vanilla may keep reporting the route as complete even when the actor is
 * physically blocked. Reconsider it only after a sustained stall and at a bounded rate.
 * This class never commands movement or certifies the replacement route.
 */
final class CrossedPursuitStallWatch {
	private static final long STALL_TICKS = 32L;
	private static final long RETRY_TICKS = 40L;
	private static final double TRAVEL_SQUARED = 0.25D;

	private UUID targetId;
	private Vec3d progressAnchor;
	private long lastProgressAt;
	private long nextRecoveryAt;

	boolean shouldRecover(UUID liveTargetId, Vec3d position, long now, boolean completeWalkingPursuit) {
		if (!completeWalkingPursuit || liveTargetId == null || position == null) {
			clear();
			return false;
		}
		if (!liveTargetId.equals(this.targetId) || this.progressAnchor == null
				|| now < this.lastProgressAt) {
			this.targetId = liveTargetId;
			this.progressAnchor = position;
			this.lastProgressAt = now;
			this.nextRecoveryAt = now + STALL_TICKS;
			return false;
		}
		double dx = position.x - this.progressAnchor.x;
		double dz = position.z - this.progressAnchor.z;
		if (dx * dx + dz * dz >= TRAVEL_SQUARED) {
			this.progressAnchor = position;
			this.lastProgressAt = now;
			this.nextRecoveryAt = now + STALL_TICKS;
			return false;
		}
		if (now - this.lastProgressAt >= STALL_TICKS && now >= this.nextRecoveryAt) {
			this.nextRecoveryAt = now + RETRY_TICKS;
			return true;
		}
		return false;
	}

	void clear() {
		this.targetId = null;
		this.progressAnchor = null;
		this.lastProgressAt = 0L;
		this.nextRecoveryAt = 0L;
	}
}
