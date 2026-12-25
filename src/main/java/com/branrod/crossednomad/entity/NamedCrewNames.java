package com.branrod.crossednomad.entity;

import java.util.UUID;

/** Stable, human-readable names derived from the crew's already-persisted identity. */
public final class NamedCrewNames {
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

	/** The Brute is one character, whichever crew he leads, so his plate leaves the crew out. */
	static final String BRUTE = "Horsecock";

	private NamedCrewNames() {
	}

	/** The part of the name a crew signs with, such as "crows". */
	public static String family(UUID crewId) {
		return LAST[Math.floorMod(crewId.getLeastSignificantBits(), LAST.length)].toLowerCase(java.util.Locale.ROOT);
	}

	public static String crew(UUID crewId) {
		if (crewId == null) {
			return "";
		}
		return "The " + FIRST[Math.floorMod(crewId.getMostSignificantBits(), FIRST.length)] + " "
				+ LAST[Math.floorMod(crewId.getLeastSignificantBits(), LAST.length)];
	}

	static String leader(UUID crewId, UUID leaderId) {
		if (crewId == null || leaderId == null) {
			return "";
		}
		long seed = leaderId.getMostSignificantBits() ^ leaderId.getLeastSignificantBits();
		return LEADERS[Math.floorMod(seed, LEADERS.length)] + " | " + crew(crewId);
	}
}
