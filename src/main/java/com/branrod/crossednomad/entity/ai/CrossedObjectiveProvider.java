package com.branrod.crossednomad.entity.ai;

import com.branrod.crossednomad.entity.AbstractCrossedEntity;

/** Describes current intent only. Implementations must not steer navigation or edit terrain. */
@FunctionalInterface
public interface CrossedObjectiveProvider {
	/** Return null on loss, expiry, invalidation or completion; callers must not retain a stale answer. */
	TraversalObjective currentObjective(AbstractCrossedEntity mob);

	/** V2 resolution may supply one already-validated live-target snapshot for this resolution pass. */
	default TraversalObjective currentObjective(AbstractCrossedEntity mob, CrossedObjectiveProviders.TargetSnapshot targetSnapshot) {
		return currentObjective(mob);
	}
}
