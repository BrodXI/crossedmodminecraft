package com.branrod.crossednomad.settlement;

import com.branrod.crossednomad.camp.CampPlan;
import com.branrod.crossednomad.config.CrossedNomadConfig;
import com.branrod.crossednomad.entity.CrossedArchetype;

/** The middle tier: a yard behind a palisade with one gate and at most one tower. What the other two are measured against. */
final class BaseKind implements SettlementKind {
	@Override
	public boolean settles(int size, CrossedArchetype leader, CrossedNomadConfig.Camps settings) { return size >= settings.minGroupSize && size <= settings.maxGroupSize; }

	@Override
	public CampPlan home(int seed, int size, CrossedArchetype leader) { return CampPlan.home(seed, size); }

	@Override
	public CampPlan whole(int seed, int size, CrossedArchetype leader) { return CampPlan.whole("raider_camp", seed); }
}
