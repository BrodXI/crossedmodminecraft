package com.branrod.crossednomad.entity;

import java.util.UUID;

/** Which Named crews are led by the Brute. */
final class BruteCrew {
	private BruteCrew() {
	}

	/** Decided by the crew's own identity, so it costs no random draw and repeats for the same crew. */
	static boolean rolls(UUID crewId, double chance) {
		return crewId != null && Math.floorMod(crewId.hashCode() * 0x9E3779B9, 10_000) < chance * 10_000.0D;
	}
}
