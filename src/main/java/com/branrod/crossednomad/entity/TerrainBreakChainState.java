package com.branrod.crossednomad.entity;

/**
 * Pure state transitions for the bounded consecutive terrain-break limiter.
 *
 * <p>A partial chain lives long enough for the slowest configured break action
 * to finish, rather than expiring during that action. The configured recovery
 * period begins only when the consecutive-break cap is reached.</p>
 */
final class TerrainBreakChainState {
	private TerrainBreakChainState() {
	}

	static State update(
			State previous,
			long now,
			int maximumBreaks,
			int recoveryTicks,
			int idleAllowanceTicks) {
		int maximum = Math.max(1, maximumBreaks);
		int recovery = Math.max(1, recoveryTicks);
		int idleAllowance = Math.max(1, idleAllowanceTicks);
		int breaks = Math.max(0, Math.min(maximum, previous.consecutiveBreaks()));
		if (breaks <= 0) {
			return State.EMPTY;
		}

		if (breaks >= maximum) {
			long recoveryUntil = previous.recoveryUntil();
			if (recoveryUntil < 0L) {
				recoveryUntil = boundedFuture(now, recovery);
			}
			if (now >= recoveryUntil) {
				return State.EMPTY;
			}
			return new State(maximum, recoveryUntil, recoveryUntil);
		}

		long chainExpiresAt = previous.chainExpiresAt();
		if (chainExpiresAt < 0L) {
			chainExpiresAt = boundedFuture(now, idleAllowance);
		}
		if (now >= chainExpiresAt) {
			return State.EMPTY;
		}

		// A former cooldown can become a partial chain after a live config increase.
		// It no longer blocks work, but its idle lifetime remains strictly bounded.
		return new State(
				breaks,
				-1L,
				Math.min(chainExpiresAt, boundedFuture(now, idleAllowance)));
	}

	static State recordBreak(
			State previous,
			long now,
			int maximumBreaks,
			int recoveryTicks,
			int idleAllowanceTicks) {
		State current = update(
				previous,
				now,
				maximumBreaks,
				recoveryTicks,
				idleAllowanceTicks);
		int maximum = Math.max(1, maximumBreaks);
		int nextBreaks = Math.min(maximum, current.consecutiveBreaks() + 1);
		if (nextBreaks >= maximum) {
			long recoveryUntil = boundedFuture(now, Math.max(1, recoveryTicks));
			return new State(maximum, recoveryUntil, recoveryUntil);
		}

		return new State(
				nextBreaks,
				-1L,
				boundedFuture(now, Math.max(1, idleAllowanceTicks)));
	}

	static State retainThroughActiveTerrainWork(
			State previous,
			long now,
			int maximumBreaks,
			int idleAllowanceTicks) {
		int maximum = Math.max(1, maximumBreaks);
		if (previous.consecutiveBreaks() <= 0
				|| previous.consecutiveBreaks() >= maximum) {
			return previous;
		}

		return new State(
				previous.consecutiveBreaks(),
				-1L,
				boundedFuture(now, Math.max(1, idleAllowanceTicks)));
	}

	static long boundedFuture(long now, int ticks) {
		long delta = Math.max(1, ticks);
		return now > Long.MAX_VALUE - delta ? Long.MAX_VALUE : now + delta;
	}

	record State(int consecutiveBreaks, long recoveryUntil, long chainExpiresAt) {
		static final State EMPTY = new State(0, -1L, -1L);

		boolean recoveryActive(long now, int maximumBreaks) {
			return this.consecutiveBreaks >= Math.max(1, maximumBreaks)
					&& this.recoveryUntil >= 0L
					&& now < this.recoveryUntil;
		}
	}
}
