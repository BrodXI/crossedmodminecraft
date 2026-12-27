package com.branrod.crossednomad.settlement;

import com.branrod.crossednomad.camp.CampPlan;
import com.branrod.crossednomad.config.CrossedNomadConfig;
import com.branrod.crossednomad.entity.CrossedArchetype;

/** The upper tier. Until it has a design of its own, a Named crew lives as it always has. */
final class StrongholdKind implements SettlementKind {
	private final BaseKind base = new BaseKind();

	@Override
	public boolean settles(int size, CrossedArchetype leader, CrossedNomadConfig.Camps settings) { return this.base.settles(size, leader, settings); }

	@Override
	public CampPlan home(int seed, int size, CrossedArchetype leader) { return this.base.home(seed, size, leader); }

	@Override
	public CampPlan whole(int seed, int size, CrossedArchetype leader) { return this.base.whole(seed, size, leader); }
}
