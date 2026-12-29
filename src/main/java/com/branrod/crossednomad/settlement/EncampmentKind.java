package com.branrod.crossednomad.settlement;

import java.util.EnumSet;

import com.branrod.crossednomad.camp.CampActivity;
import com.branrod.crossednomad.camp.CampPlan;
import com.branrod.crossednomad.camp.CampPlan.Part;
import com.branrod.crossednomad.config.CrossedNomadConfig;
import com.branrod.crossednomad.entity.CrossedArchetype;
import com.branrod.crossednomad.population.CampRoutine;
import com.branrod.crossednomad.structure.design.Encampment;

/**
 * The lower tier: a fire and a few things to crawl under, for a few days. Nobody here plans anything, keeps anything up or
 * stands guard. What makes such a place dangerous is only how many there are and what they are like.
 */
final class EncampmentKind implements SettlementKind {
	/** So many Scattered are as good as a Pack. */
	private static final int CROWD = 10;

	/** Whether they ever stop at all. When, see {@link EncampmentStay}. */
	@Override
	public boolean settles(int size, CrossedArchetype leader, CrossedNomadConfig.Camps settings) {
		return settings.encampmentsEnabled && size >= settings.encampmentMinSize && size <= settings.encampmentMaxSize;
	}

	private static String design(int size, CrossedArchetype leader) { return leader == CrossedArchetype.PACK || size >= CROWD ? Encampment.PACK : Encampment.SCATTERED; }

	/** The fire and somewhere to sleep always, the rest as it comes. */
	@Override
	public CampPlan home(int seed, int size, CrossedArchetype leader) {
		EnumSet<Part> parts = EnumSet.of(Part.GROUND, Part.HEARTH, Part.SHELTER);
		if (size >= 5 || (seed & 1) == 0) { parts.add(Part.STORES); }
		if (size >= 5 || (seed & 2) == 0) { parts.add(Part.FENCE); }
		return new CampPlan(design(size, leader), seed, CampPlan.Shape.OPEN, parts);
	}

	@Override
	public CampPlan whole(int seed, int size, CrossedArchetype leader) { return CampPlan.whole(design(size, leader), seed); }

	/** On their feet, at each other's throats, or with their arms in somebody else's things. */
	@Override
	public double lean(CampActivity activity, CampRoutine.Situation now) {
		boolean pack = now.tier() != CrossedArchetype.SCATTERED;
		return switch (activity) {
			case WANDER -> pack ? 1.8D : 2.4D;
			case PACE -> 2.0D;
			case ARGUE -> pack ? 2.2D : 1.4D;
			case BRAWL -> pack ? 3.0D : 1.8D;
			case KICK, LAUGH -> 1.5D;
			case STARE -> pack ? 1.0D : 1.5D;
			case RUMMAGE, SORT -> 1.8D;
			case SHARPEN, CARVE -> 0.5D;
			case SIT, WARM -> 0.8D;
			// Nobody has told anybody to look out for anything.
			case WATCH, LOOKOUT, PATROL, PLAN, MARK, WORSHIP -> 0.0D;
			default -> 1.0D;
		};
	}
}
