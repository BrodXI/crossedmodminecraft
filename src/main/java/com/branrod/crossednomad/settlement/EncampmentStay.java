package com.branrod.crossednomad.settlement;

import java.util.SplittableRandom;
import java.util.UUID;

import com.branrod.crossednomad.camp.CampPlan;
import com.branrod.crossednomad.config.CrossedNomadConfig;
import com.branrod.crossednomad.structure.design.Encampment;

/**
 * When a band without a planner stops somewhere, and until when. Every band has stretches of its own in which it stays put
 * and longer ones in which it roams as it always has. They follow from who the band is and from the clock, so nothing has
 * to be remembered about a band that is not staying anywhere, and nothing is rolled because somebody came near.
 *
 * @param start clock time, may be before the world began
 * @param end   clock time they move on
 */
public record EncampmentStay(long start, long end) {
	private static final double DAY = 24000.0D;

	/** The stretch this band is in or has just been through. Whether it is over is for the caller to ask. */
	public static EncampmentStay of(UUID band, long clock, CrossedNomadConfig.Camps settings) {
		long round = Math.max(1L, Math.round(settings.encampmentDays / settings.encampmentShare * DAY));
		long key = band.getMostSignificantBits() ^ Long.rotateLeft(band.getLeastSignificantBits(), 23);
		long offset = (long) (new SplittableRandom(key).nextDouble() * round);
		long turn = Math.floorDiv(clock + offset, round);
		long start = turn * round - offset;
		// Half as long or half as long again. Together with the round that makes the share.
		double days = settings.encampmentDays * (0.5D + new SplittableRandom(key ^ turn * 0x9E3779B97F4A7C15L).nextDouble());
		return new EncampmentStay(start, start + Math.round(days * DAY));
	}

	public boolean has(long clock) { return clock >= this.start && clock < this.end; }

	/** Whether this is one of theirs: a place nobody means to keep, whoever they are. */
	public static boolean built(CampPlan plan) { return plan != null && (plan.design().equals(Encampment.SCATTERED) || plan.design().equals(Encampment.PACK)); }
}
