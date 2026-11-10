package com.branrod.crossednomad.entity;

/**
 * Pure, allocation-free admission rules shared by the live entity and tests.
 * Kept independent of Minecraft classes so the logic can run in ordinary JUnit.
 */
final class CrossedPursuitSafetyPolicy {
	private static final double NAMED_RUNNING_PLAYER_HEARING_RANGE = 40.0D;
	/** Rustling under a nearby canopy is a *local* cue, not all-range wall vision. */
	private static final double NAMED_CANOPY_CUE_RANGE = 20.0D;

	private CrossedPursuitSafetyPolicy() { }

	static boolean shouldSuppressNamedAirborneParkourPush(boolean namedPair,
			boolean firstCommittedAirborne, boolean secondCommittedAirborne) {
		return namedPair && (firstCommittedAirborne || secondCommittedAirborne);
	}

	static boolean canHearHiddenNamedRunner(boolean sneaking, boolean sprinting,
			double distanceSquared, double noticeRange) {
		double audibleRange = Math.min(NAMED_RUNNING_PLAYER_HEARING_RANGE, noticeRange);
		return !sneaking && sprinting && audibleRange > 0.0D
				&& Double.isFinite(distanceSquared)
				&& distanceSquared <= audibleRange * audibleRange;
	}

	/** A Named standing below a nearby, foliage-supported player should not
	 * wander away just because leaf blocks occlude direct LOS. This is bounded
	 * to non-sneaking players physically standing on leaves, with a meaningful
	 * but finite vertical offset. Solid houses and other opaque cover do not
	 * confer this cue. The physical navigation still has to solve the climb. */
	static boolean canNoticeHiddenCanopyPlayer(boolean sneaking, boolean leafSupported,
				double upwardDifference, double distanceSquared, double noticeRange) {
		double cueRange = Math.min(NAMED_CANOPY_CUE_RANGE, noticeRange);
		return !sneaking && leafSupported && cueRange > 0.0D
				&& Double.isFinite(upwardDifference) && upwardDifference >= 2.5D
				&& upwardDifference <= 12.0D && Double.isFinite(distanceSquared)
				&& distanceSquared <= cueRange * cueRange;
	}
}
