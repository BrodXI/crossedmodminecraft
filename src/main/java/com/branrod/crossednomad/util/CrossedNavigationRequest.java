package com.branrod.crossednomad.util;

import net.minecraft.entity.ai.pathing.Path;

/** Identity of a navigation command, preserved by vanilla's internal recalculation. */
public interface CrossedNavigationRequest {
	long crossedNomad$getRequestRevision();
	/** The actual previous/current Path objects from vanilla's last same-command recalculation. */
	boolean crossedNomad$isNativeRecalculationOf(Path previous, Path current, long requestRevision);
	/** Observe villager commands only while a fear goal needs provenance. */
	void crossedNomad$trackFleeRequests(boolean enabled);
}
