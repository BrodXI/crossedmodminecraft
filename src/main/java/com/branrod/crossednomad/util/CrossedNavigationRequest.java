package com.branrod.crossednomad.util;

/** Identity of a navigation command, preserved by vanilla's internal recalculation. */
public interface CrossedNavigationRequest {
	long crossedNomad$getRequestRevision();
	/** Observe villager commands only while a fear goal needs provenance. */
	void crossedNomad$trackFleeRequests(boolean enabled);
}
