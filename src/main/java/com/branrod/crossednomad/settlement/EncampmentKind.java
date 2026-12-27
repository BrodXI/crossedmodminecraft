package com.branrod.crossednomad.settlement;

import com.branrod.crossednomad.camp.CampPlan;
import com.branrod.crossednomad.config.CrossedNomadConfig;
import com.branrod.crossednomad.entity.CrossedArchetype;

/** The lower tier. Until it has a design of its own, these bands settle nowhere. */
final class EncampmentKind implements SettlementKind {
	private final BaseKind base = new BaseKind();

	@Override
	public boolean settles(int size, CrossedArchetype leader, CrossedNomadConfig.Camps settings) { return false; }

	@Override
	public CampPlan home(int seed, int size, CrossedArchetype leader) { return this.base.home(seed, size, leader); }

	@Override
	public CampPlan whole(int seed, int size, CrossedArchetype leader) { return this.base.whole(seed, size, leader); }
}
