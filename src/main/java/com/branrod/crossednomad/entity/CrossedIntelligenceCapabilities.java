package com.branrod.crossednomad.entity;

import java.util.Objects;

/**
 * Cognitive capabilities of a Crossed archetype. Physical breaking strength,
 * placement budgets, world-modification permission and crew roles are separate
 * gates and must still be checked by the caller.
 */
public final class CrossedIntelligenceCapabilities {
	private static final CrossedIntelligenceCapabilities SCATTERED =
			new CrossedIntelligenceCapabilities(false, false, false, false, false, true);
	private static final CrossedIntelligenceCapabilities PACK =
			new CrossedIntelligenceCapabilities(true, false, false, false, false, true);
	private static final CrossedIntelligenceCapabilities HUNTER =
			new CrossedIntelligenceCapabilities(true, true, false, true, true, false);
	private static final CrossedIntelligenceCapabilities NAMED_CREW =
			new CrossedIntelligenceCapabilities(true, true, true, true, true, false);

	private final boolean canReuseLeaderRoutes;
	private final boolean canInspectAdvancedAlternatives;
	private final boolean canCoordinateSearchSectors;
	private final boolean canTrackActivityEvidence;
	private final boolean canPillar;
	private final boolean recklessFalls;

	private CrossedIntelligenceCapabilities(
			boolean canReuseLeaderRoutes,
			boolean canInspectAdvancedAlternatives,
			boolean canCoordinateSearchSectors,
			boolean canTrackActivityEvidence,
			boolean canPillar,
			boolean recklessFalls) {
		this.canReuseLeaderRoutes = canReuseLeaderRoutes;
		this.canInspectAdvancedAlternatives = canInspectAdvancedAlternatives;
		this.canCoordinateSearchSectors = canCoordinateSearchSectors;
		this.canTrackActivityEvidence = canTrackActivityEvidence;
		this.canPillar = canPillar;
		this.recklessFalls = recklessFalls;
	}

	public static CrossedIntelligenceCapabilities forArchetype(CrossedArchetype archetype) {
		return switch (Objects.requireNonNull(archetype, "archetype")) {
			case SCATTERED -> SCATTERED;
			case PACK -> PACK;
			case HUNTER -> HUNTER;
			case NAMED_CREW -> NAMED_CREW;
		};
	}

	public static CrossedIntelligenceCapabilities forMob(AbstractCrossedEntity mob) {
		return forArchetype(Objects.requireNonNull(mob, "mob").getArchetype());
	}

	public boolean canReuseLeaderRoutes() {
		return this.canReuseLeaderRoutes;
	}

	/** Packs and more organized Crossed can investigate the last known location. */
	public boolean canSearchLastKnown() {
		return this.canReuseLeaderRoutes;
	}

	/** Pack members can search last-known positions; advanced inspections start at Hunter. */
	public boolean canInspectAdvancedAlternatives() {
		return this.canInspectAdvancedAlternatives;
	}

	/** Search sectors require organized Named Crew and a valid leader/crew context. */
	public boolean canCoordinateSearchSectors() {
		return this.canCoordinateSearchSectors;
	}

	/** Named Crew still require the SCOUT role and cohesion checks to track signs. */
	public boolean canTrackActivityEvidence() {
		return this.canTrackActivityEvidence;
	}

	public boolean canPillar() {
		return this.canPillar;
	}

	public boolean canTakeRecklessFalls() {
		return this.recklessFalls;
	}

	/**
	 * A zero global drop disables planned falls. Reckless Scattered and Pack can
	 * take damaging falls up to the configured vertical planning range (bounded
	 * by the existing configuration maximum of 24 blocks); Hunter and Named Crew
	 * preserve the configured safe-drop limit. Every tier still needs a loaded,
	 * clear fall corridor and a valid landing through the existing safety checks.
	 */
	public int maxSafeDrop(int configuredMaximum, int configuredVerticalRange) {
		if (configuredMaximum <= 0) {
			return 0;
		}
		return this.recklessFalls
				? Math.min(24, Math.max(0, configuredVerticalRange))
				: configuredMaximum;
	}
}
