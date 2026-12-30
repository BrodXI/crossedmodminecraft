package com.branrod.crossednomad.settlement;

import com.branrod.crossednomad.entity.CrossedArchetype;

/** The three ways Crossed live together, from the weakest to the strongest. Follows from who leads a group, and is not saved. */
public enum Settlement {
	/** Scattered and Pack: something thrown together. */
	ENCAMPMENT(new EncampmentKind()),
	/** A band behind a Hunter, and whoever else can plan: a walled camp. */
	BASE(new BaseKind()),
	/** A Named crew at home. */
	STRONGHOLD(new StrongholdKind());

	private final SettlementKind kind;

	Settlement(SettlementKind kind) { this.kind = kind; }

	public SettlementKind kind() { return this.kind; }

	/** @param crew whether this is a Named crew with a name of its own, and not just somebody Named with a band */
	public static Settlement of(CrossedArchetype leader, boolean crew) {
		return switch (leader) {
			case SCATTERED, PACK -> ENCAMPMENT;
			case HUNTER -> BASE;
			case NAMED_CREW -> crew ? STRONGHOLD : BASE;
		};
	}
}
