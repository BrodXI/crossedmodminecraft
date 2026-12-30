package com.branrod.crossednomad.settlement;

import java.util.EnumSet;

import com.branrod.crossednomad.camp.CampActivity;
import com.branrod.crossednomad.camp.CampPlan;
import com.branrod.crossednomad.camp.CampPlan.Part;
import com.branrod.crossednomad.config.CrossedNomadConfig;
import com.branrod.crossednomad.entity.CrossedArchetype;
import com.branrod.crossednomad.population.CampRoutine;
import com.branrod.crossednomad.structure.Structures;

/** The upper tier: a Named crew behind two walls. It is home to them and a warning to everybody else, and never a barracks. */
final class StrongholdKind implements SettlementKind {
	/** From here on they fill the large one. A crew starts with five to nine. */
	private static final int MANY = 7;
	private static final EnumSet<Part> LATER = EnumSet.of(Part.BOARD, Part.WATCH, Part.TROPHIES, Part.CROSS);

	@Override
	public boolean settles(int size, CrossedArchetype leader, CrossedNomadConfig.Camps settings) { return size >= settings.minGroupSize && size <= settings.maxGroupSize; }

	private static String design(int size) { return size >= MANY ? "named_stronghold" : "named_holdfast"; }

	/** Both walls, a bed for nearly everybody and one lookout. What else they set out with is different every time; the rest may follow when they have plenty. */
	@Override
	public CampPlan home(int seed, int size, CrossedArchetype leader) {
		EnumSet<Part> parts = EnumSet.complementOf(LATER);
		parts.add((seed & 1) == 0 ? Part.TROPHIES : Part.CROSS);
		if ((seed & 2) == 0) { parts.add(Part.BOARD); }
		if (size >= MANY || (seed & 4) == 0) { parts.add(Part.WATCH); }
		return new CampPlan(design(size), seed, Structures.get(design(size)).shape(), parts);
	}

	@Override
	public CampPlan whole(int seed, int size, CrossedArchetype leader) { return CampPlan.whole(design(size), seed); }

	/** They have something to lose and know who would like to take it. That does not make them any more patient with each other. */
	@Override
	public double lean(CampActivity activity, CampRoutine.Situation now) {
		boolean night = now.hour() >= 13000L && now.hour() < 23000L;
		boolean uneasy = night || now.wary() || now.planning();
		return switch (activity) {
			case WATCH, LOOKOUT -> uneasy ? 2.4D : 1.7D;
			case PATROL -> uneasy ? 2.0D : 1.4D;
			case TORMENT, WORSHIP -> 1.4D;
			case ARGUE, BRAWL -> 1.25D;
			case WANDER -> 0.7D;
			default -> 1.0D;
		};
	}
}
