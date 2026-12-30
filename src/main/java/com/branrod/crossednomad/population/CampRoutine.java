package com.branrod.crossednomad.population;

import java.util.random.RandomGenerator;

import com.branrod.crossednomad.camp.CampActivity;
import com.branrod.crossednomad.entity.CrossedArchetype;
import com.branrod.crossednomad.settlement.Settlement;

/**
 * What the people of a camp feel like doing. There is no timetable: the hour, the mood of the place and who somebody is
 * only make things more or less likely, and everybody decides on their own and for a time of their own.
 */
public final class CampRoutine {
	public static final long DAY = MemoryRules.DAY;

	/** A mood lasts a few minutes and touches everybody a little. */
	public enum Mood {
		EVERYDAY,
		/** Everybody drifts to the fire. */
		GATHERING,
		/** Something is in the air: pacing, quarrels, nobody sits for long. */
		RESTLESS,
		WILD,
		SLEEPY;

		static Mood read(int ordinal) { return ordinal >= 0 && ordinal < values().length ? values()[ordinal] : EVERYDAY; }
	}

	/**
	 * @param hour      time of day, 0 to 23999
	 * @param here      how many are in the camp right now
	 * @param planning  an attack is being prepared
	 * @param wary      something has just disturbed them
	 * @param fire      the fire burns
	 */
	public record Situation(long hour, Mood mood, CrossedArchetype tier, boolean leader, boolean brute, double aggression, int here,
			boolean planning, boolean wary, boolean fire, CampActivity last) {
	}

	private CampRoutine() {
	}

	static boolean night(long hour) { return hour >= 13000L && hour < 23000L; }

	private static boolean evening(long hour) { return hour >= 11500L && hour < 17500L; }

	public static CampActivity choose(Situation now, RandomGenerator random) { return choose(now, Settlement.BASE, random); }

	public static CampActivity choose(Situation now, Settlement settlement, RandomGenerator random) {
		CampActivity[] all = CampActivity.values();
		double total = 0.0D;
		double[] weights = new double[all.length];
		for (int i = 0; i < all.length; i++) {
			weights[i] = weight(all[i], now) * settlement.kind().lean(all[i], now);
			total += weights[i];
		}
		double roll = random.nextDouble() * total;
		for (int i = 0; i < all.length; i++) {
			roll -= weights[i];
			if (roll < 0.0D) { return all[i]; }
		}
		return CampActivity.WANDER;
	}

	static double weight(CampActivity activity, Situation now) {
		boolean night = night(now.hour());
		boolean evening = evening(now.hour());
		boolean late = now.hour() >= 17500L && now.hour() < 23500L;
		boolean noon = now.hour() >= 5000L && now.hour() < 9000L;
		boolean simple = now.tier() == CrossedArchetype.SCATTERED;
		double temper = 0.5D + now.aggression();
		double weight = switch (activity) {
			case SIT -> now.fire() ? evening ? 5.0D : night ? 3.0D : 1.6D : 0.5D;
			case EAT -> evening ? 2.2D : 1.0D;
			case SHARPEN -> simple ? 0.3D : now.planning() ? 2.6D : 1.3D;
			case RUMMAGE -> night ? 0.6D : 1.3D;
			case SORT -> night ? 0.4D : 1.4D;
			case SLEEP -> late ? 4.0D : noon ? 1.3D : evening ? 0.1D : 0.5D;
			case SLOUCH -> 2.0D;
			case STARE -> simple ? 1.6D : 0.7D;
			case PACE -> 0.8D * temper;
			case WANDER -> 1.6D;
			case ARGUE -> now.here() >= 2 ? 1.1D * temper : 0.0D;
			case BRAWL -> now.here() >= 3 ? 0.35D * temper : 0.0D;
			case LAUGH -> 0.6D;
			case WORSHIP -> night ? 1.1D : 0.6D;
			case CARVE -> 0.8D;
			case KICK -> 0.6D * temper;
			case TORMENT -> 0.7D * temper;
			case DANCE -> now.fire() && night && now.here() >= 3 ? 0.6D : 0.0D;
			case PLAN -> now.tier() == CrossedArchetype.HUNTER || now.tier() == CrossedArchetype.NAMED_CREW
					? (now.planning() ? 1.6D : 0.25D) * (now.leader() ? 3.0D : 0.6D) : 0.0D;
			case WARM -> now.fire() ? evening ? 2.4D : night ? 2.0D : 0.8D : 0.0D;
			case MARK -> now.planning() ? 1.6D : 0.9D;
			case WATCH -> (simple ? 0.5D : 1.2D) * (night ? 1.3D : 1.0D);
			case LOOKOUT -> simple ? 0.4D : now.planning() ? 2.6D : 1.8D;
			case PATROL -> simple ? 0.4D : night ? 1.4D : 0.9D;
			case CLIMB -> 0.0D;
			case LISTEN, TEND_FIRE, STASH, BUILD, DIG, FETCH, NONE -> 0.0D;
		};
		weight *= switch (now.mood()) {
			case EVERYDAY -> 1.0D;
			case GATHERING -> switch (activity) {
				case SIT, EAT -> 6.0D;
				case WARM -> 4.0D;
				case LAUGH, DANCE, SHARPEN -> 2.5D;
				case SLEEP -> 0.2D;
				default -> 0.35D;
			};
			case RESTLESS -> switch (activity) {
				case PACE, ARGUE, KICK, STARE -> 3.0D;
				case SHARPEN, SLOUCH, WANDER, WATCH, PATROL -> 1.5D;
				case SLEEP, SIT, WARM -> 0.35D;
				default -> 1.0D;
			};
			case WILD -> switch (activity) {
				case BRAWL, DANCE, TORMENT -> 4.0D;
				case LAUGH, KICK, ARGUE -> 2.5D;
				case SLEEP, SORT, STARE -> 0.3D;
				default -> 0.8D;
			};
			case SLEEPY -> switch (activity) {
				case SLEEP -> 4.0D;
				case SIT, STARE, SLOUCH -> 1.6D;
				case BRAWL, DANCE, KICK -> 0.2D;
				default -> 0.7D;
			};
		};
		if (now.wary()) {
			weight *= switch (activity) {
				case PACE, SLOUCH, WANDER, STARE, WATCH, LOOKOUT, PATROL -> 3.0D;
				case SLEEP, WORSHIP, DANCE, LAUGH, SIT, WARM, MARK -> 0.1D;
				default -> 0.6D;
			};
		}
		// The big man does not fit up a ladder either.
		if (now.brute() && activity == CampActivity.LOOKOUT) { return 0.0D; }
		// The big man does not dig through boxes. He takes the best place and picks fights.
		if (now.brute()) {
			weight *= switch (activity) {
				case BRAWL, ARGUE, EAT -> 2.0D;
				case SORT, RUMMAGE, CARVE -> 0.3D;
				default -> 1.0D;
			};
		}
		return activity == now.last() ? weight * 0.25D : weight;
	}

	/** Mostly short, now and then much longer, and never the same twice. */
	public static int duration(CampActivity activity, RandomGenerator random) {
		double share = random.nextDouble();
		return activity.shortest() + (int) (share * share * (activity.longest() - activity.shortest()));
	}

	static Mood mood(long hour, double aggression, boolean recentLoss, RandomGenerator random) {
		double[] weights = {3.0D, evening(hour) ? 3.5D : night(hour) ? 1.2D : 0.8D, recentLoss ? 4.0D : 0.8D + aggression,
				night(hour) ? 0.6D + aggression * 1.4D : 0.4D, hour >= 18000L && hour < 23500L ? 3.0D : hour >= 5000L && hour < 9000L ? 0.9D : 0.2D};
		double total = 0.0D;
		for (double weight : weights) { total += weight; }
		double roll = random.nextDouble() * total;
		for (int i = 0; i < weights.length; i++) {
			roll -= weights[i];
			if (roll < 0.0D) { return Mood.values()[i]; }
		}
		return Mood.EVERYDAY;
	}

	/**
	 * How many go out now, 0 for nobody. Usually two to four; now and then nearly everybody, with somebody left to mind
	 * the fire.
	 */
	static int partySize(int here, int parties, long hour, RandomGenerator random) {
		int free = here - 1;
		if (free < 2 || parties >= 2) { return 0; }
		if (random.nextDouble() > (night(hour) ? 0.25D : evening(hour) ? 0.4D : 0.8D)) { return 0; }
		if (parties == 0 && here >= 4 && random.nextDouble() < 0.22D) { return Math.max(2, free - random.nextInt(2)); }
		return Math.min(free, 2 + random.nextInt(Math.max(1, Math.min(3, free / 2))));
	}

	static long untilNextParty(RandomGenerator random) { return 1500L + random.nextInt(6500); }
}
