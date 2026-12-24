package com.branrod.crossednomad.entity;

import java.util.UUID;

/** Stable, human-readable names derived from the crew's already-persisted identity. */
final class NamedCrewNames {
	private static final String[] FIRST = {
			"Ash", "Black", "Broken", "Cold", "Crimson", "Dead", "Grim", "Hollow",
			"Iron", "Last", "Night", "Rusted", "Silent", "Thorn", "Wicked", "Wolf"
	};
	private static final String[] LAST = {
			"Hounds", "Vultures", "Jackals", "Reapers", "Wolves", "Crows", "Raiders", "Scars",
			"Ghosts", "Serpents", "Butchers", "Watchers", "Outcasts", "Knives", "Fangs", "Marauders"
	};
	private static final String[] LEADERS = {
			"Rook", "Mara", "Vex", "Silas", "Dagger", "Harker", "Crow", "Mace",
			"Raven", "Graves", "Knox", "Sable", "Talon", "Vera", "Wraith", "Cass",
			"Bishop", "Reed", "Frost", "Nox", "Flint", "Havoc", "Raze", "Kade"
	};

	static final String BRUTE = "Horsecock";

	private NamedCrewNames() {
	}

	static String crew(UUID crewId) {
		if (crewId == null) {
			return "";
		}
		return "The " + FIRST[Math.floorMod(crewId.getMostSignificantBits(), FIRST.length)] + " "
				+ LAST[Math.floorMod(crewId.getLeastSignificantBits(), LAST.length)];
	}

	/** The Brute is one character, whichever crew he leads. */
	static String brute(UUID crewId) {
		return crewId == null ? BRUTE : BRUTE + " | " + crew(crewId);
	}

	static String leader(UUID crewId, UUID leaderId) {
		if (crewId == null || leaderId == null) {
			return "";
		}
		long seed = leaderId.getMostSignificantBits() ^ leaderId.getLeastSignificantBits();
		return LEADERS[Math.floorMod(seed, LEADERS.length)] + " | " + crew(crewId);
	}
}
