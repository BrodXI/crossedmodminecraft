package com.branrod.crossednomad.population;

import com.branrod.crossednomad.entity.CrossedArchetype;

/** How much each tier remembers, for how long, and who can pass it on. */
public final class MemoryRules {
	public static final long DAY = 24000L;

	private MemoryRules() {
	}

	public static int capacity(CrossedArchetype tier) {
		return switch (tier) {
			case SCATTERED -> 1;
			case PACK -> 3;
			case HUNTER -> 8;
			case NAMED_CREW -> 16;
		};
	}

	/** Ticks until a memory is forgotten entirely. */
	public static long retention(CrossedArchetype tier, double intelligence) {
		double days = switch (tier) {
			case SCATTERED -> 0.25D;
			case PACK -> 2.0D;
			case HUNTER -> 8.0D;
			case NAMED_CREW -> 16.0D * intelligence;
		};
		return Math.round(days * DAY);
	}

	/** Only Hunters and Named can describe a discovery to somebody who was not there. */
	public static boolean canCommunicate(CrossedArchetype tier) {
		return tier == CrossedArchetype.HUNTER || tier == CrossedArchetype.NAMED_CREW;
	}

	/** Which kinds a tier can hold at all. */
	public static boolean canRemember(CrossedArchetype tier, PopulationMemory.Kind kind) {
		return switch (tier) {
			case SCATTERED -> kind == PopulationMemory.Kind.SURVIVOR;
			case PACK -> kind != PopulationMemory.Kind.BASE;
			case HUNTER, NAMED_CREW -> true;
		};
	}

	/** Blocks of error in a retold position: Hunters are vaguer than Named. */
	static int retellingError(CrossedArchetype speaker) {
		return speaker == CrossedArchetype.NAMED_CREW ? 6 : 12;
	}

	/**
	 * How far a leader trusts a memory right now, 0..1. A survivor sighting goes stale within a day; a building does
	 * not move, but nobody knows whether anyone still lives there.
	 */
	public static double confidence(PopulationMemory memory, long now) {
		double ageDays = Math.max(0L, now - memory.observedAt()) / (double) DAY;
		double halfLifeDays = memory.kind() == PopulationMemory.Kind.SURVIVOR ? 0.4D : 3.5D;
		return Math.pow(0.5D, ageDays / halfLifeDays) * Math.pow(0.88D, memory.hops());
	}
}
