package com.branrod.crossednomad.entity.ai;

import java.util.UUID;

/**
 * Evidence that one particular pursuer personally witnessed a player's motion.
 *
 * <p>Shared server-side recording never grants observation rights. A Crossed may use a
 * demonstrated airborne movement only when it watched the launch, intervening ticks,
 * and landing continuously. This is intentionally independent of target assignment:
 * being told to pursue a player is not equivalent to seeing their movement.
 */
final class PlayerMovementObservation {
	private UUID playerId;
	private String dimensionKey;
	private long targetGeneration = Long.MIN_VALUE;
	private long visibleFrom = Long.MIN_VALUE;
	private long visibleUntil = Long.MIN_VALUE;

	void observe(UUID playerId, String dimensionKey, long tick, boolean visible) {
		observe(playerId, dimensionKey, tick, visible, Long.MIN_VALUE);
	}

	void observe(UUID playerId, String dimensionKey, long tick, boolean visible, long generation) {
		if (generation != this.targetGeneration) {
			reset();
			this.targetGeneration = generation;
		}
		if (playerId == null || dimensionKey == null || !visible || tick < 0L) {
			reset();
			return;
		}
		if (!playerId.equals(this.playerId) || !dimensionKey.equals(this.dimensionKey)
				|| tick < this.visibleUntil || tick > this.visibleUntil + 1L) {
			reset();
			this.targetGeneration = generation;
			this.playerId = playerId;
			this.dimensionKey = dimensionKey;
			this.visibleFrom = tick;
			this.visibleUntil = tick;
			return;
		}
		if (tick > this.visibleUntil) {
			this.visibleUntil = tick;
		}
	}

	boolean witnessed(UUID playerId, String dimensionKey, long launchTick, long landingTick) {
		return playerId != null && playerId.equals(this.playerId)
				&& dimensionKey != null && dimensionKey.equals(this.dimensionKey)
				&& launchTick >= this.visibleFrom
				&& landingTick <= this.visibleUntil
				&& landingTick >= launchTick;
	}

	boolean permitsFrame(UUID playerId, String dimensionKey, long tick) {
		return witnessed(playerId, dimensionKey, tick, tick);
	}

	long latestObservedTick() {
		return this.visibleUntil;
	}

	void reset() {
		this.playerId = null;
		this.dimensionKey = null;
		this.targetGeneration = Long.MIN_VALUE;
		this.visibleFrom = Long.MIN_VALUE;
		this.visibleUntil = Long.MIN_VALUE;
	}
}
