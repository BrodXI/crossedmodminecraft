package com.branrod.crossednomad.entity.ai;

import com.branrod.crossednomad.entity.Crossed;

/** Describes current intent only. Implementations must not steer navigation or edit terrain. */
@FunctionalInterface
public interface CrossedObjectiveProvider {
	/** Return null on loss, expiry, invalidation or completion; callers must not retain a stale answer. */
	TraversalObjective currentObjective(Crossed mob);

	/** V2 resolution may supply one already-validated live-target snapshot for this resolution pass. */
	default TraversalObjective currentObjective(Crossed mob, CrossedObjectiveProviders.TargetSnapshot targetSnapshot) {
		return currentObjective(mob);
	}
}
