package com.branrod.crossednomad.settlement;

import com.branrod.crossednomad.camp.CampActivity;
import com.branrod.crossednomad.camp.CampPlan;
import com.branrod.crossednomad.config.CrossedNomadConfig;
import com.branrod.crossednomad.entity.CrossedArchetype;
import com.branrod.crossednomad.population.CampRoutine;

/**
 * What one tier of settlement is: who lives like this, what they build and what they rather do there. Who somebody is
 * comes from the group and never from the walls, so whoever moves into somebody else's place goes on being themselves.
 */
public interface SettlementKind {
	/** Whether a band of this size stays in one place. */
	boolean settles(int size, CrossedArchetype leader, CrossedNomadConfig.Camps settings);

	/** What a band of this size sets out to build to live in. The same for the same seed. */
	CampPlan home(int seed, int size, CrossedArchetype leader);

	/** Everything such a place can have, as if it had stood for a while. */
	CampPlan whole(int seed, int size, CrossedArchetype leader);

	/** How much more or less than elsewhere they feel like doing this. What is out of the question stays so. */
	default double lean(CampActivity activity, CampRoutine.Situation now) { return 1.0D; }
}
