package com.branrod.crossednomad.entity.ai;

/** A side-effect-free comparison of routes that actually reach the pursuit objective. */
final class CrossedPursuitRouteChoice {
	/** Avoid switching away from a safe walk for a marginal or noisy ETA improvement. */
	static final double PARKOUR_REQUIRED_WALK_TIME_RATIO = 0.85D;

	enum Mode { WALK, PARKOUR, UNKNOWN }

	record Candidate(Mode mode, double expectedTicks, boolean certifiedComplete) {
	}

	private CrossedPursuitRouteChoice() {
	}

	static boolean comparable(Candidate candidate) {
		return candidate != null && candidate.mode() != Mode.UNKNOWN && candidate.certifiedComplete()
				&& Double.isFinite(candidate.expectedTicks()) && candidate.expectedTicks() > 0.0D;
	}

	static Mode choose(Candidate walk, Candidate parkour) {
		boolean w = comparable(walk) && walk.mode() == Mode.WALK;
		boolean p = comparable(parkour) && parkour.mode() == Mode.PARKOUR;
		if (!w && !p) {
			return Mode.UNKNOWN;
		}
		if (!w) {
			return Mode.PARKOUR;
		}
		if (!p) {
			return Mode.WALK;
		}
		return parkour.expectedTicks() < walk.expectedTicks() * PARKOUR_REQUIRED_WALK_TIME_RATIO
				? Mode.PARKOUR : Mode.WALK;
	}
}
