package com.branrod.crossednomad.camp;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

import static com.branrod.crossednomad.camp.CampActivity.*;

/**
 * The good places in a raider camp, on its plan (see {@link CampLayout}). None of them is anybody's post: they are where
 * there is something to sit on, lean against, kick or dig through. Whether a place can be used is checked in the world,
 * so a camp somebody has taken an axe to still works.
 */
public final class CampSpots {
	/** The middle of the fire. */
	public static final double FIRE_X = 0.0D;
	public static final double FIRE_Z = 0.625D;
	/** Farthest a pace of the camp's own ground goes, inside the fence. */
	public static final double INSIDE = 7.0D;
	private static final double LOG = 0.5625D;

	/** @param posture how it is used, or null for whatever suits the activity */
	public record Spot(double x, double y, double z, double lookX, double lookY, double lookZ, CampPosture posture, Set<CampActivity> uses) {
		/** What has to stand before anybody can be here for this, or null for bare ground. */
		public CampPlan.Part needs() {
			if (this.posture == CampPosture.SEAT || this.uses.contains(TEND_FIRE)) { return CampPlan.Part.HEARTH; }
			if (this.uses.contains(SLEEP)) { return CampPlan.Part.SHELTER; }
			if (this.uses.contains(RUMMAGE) || this.uses.contains(STASH)) { return CampPlan.Part.STORES; }
			if (this.uses.contains(WORSHIP) || this.uses.contains(TORMENT) && this.z < 0.0D) { return CampPlan.Part.CROSS; }
			if (this.uses.contains(PLAN) || this.uses.contains(LISTEN)) { return CampPlan.Part.BOARD; }
			if (this.uses.contains(SORT)) { return this.x < 0.0D ? CampPlan.Part.TOWER : CampPlan.Part.SHELTER; }
			if (this.uses.contains(TORMENT) || this.uses.contains(CARVE) || this.uses.contains(SLOUCH) && this.posture == CampPosture.STAND && this.z > 5.0D) { return CampPlan.Part.FENCE; }
			return null;
		}
	}

	private static final List<Spot> ALL = new ArrayList<>();

	static {
		// Two on either log.
		for (double[] seat : new double[][] {{-1.97D, 0.12D}, {-2.09D, 1.05D}, {1.52D, 1.55D}, {2.22D, 2.44D}}) {
			fire(seat[0], LOG, seat[1], CampPosture.SEAT, EnumSet.of(SIT, EAT, SHARPEN));
		}
		for (int angle = 0; angle < 360; angle += 30) {
			double out = angle % 60 == 0 ? 2.3D : 2.75D;
			double x = FIRE_X + Math.cos(Math.toRadians(angle)) * out;
			double z = FIRE_Z + Math.sin(Math.toRadians(angle)) * out;
			fire(x, 0.0D, z, null, EnumSet.of(SIT, EAT, LAUGH, DANCE, SHARPEN));
			if (angle % 60 == 0) { fire(x * 0.92D, 0.0D, FIRE_Z + (z - FIRE_Z) * 0.92D, CampPosture.SQUAT, EnumSet.of(TEND_FIRE)); }
		}
		// The bedrolls, feet towards the fire.
		spot(3.62D, 0.28D, -1.3D, 3.62D, 0.2D, 6.0D, CampPosture.LIE, EnumSet.of(SLEEP));
		spot(4.8D, 0.28D, -1.3D, 4.8D, 0.2D, 6.0D, CampPosture.LIE, EnumSet.of(SLEEP));
		// The crates, from the sides one can get at them.
		spot(4.95D, 0.28D, -0.75D, 5.75D, 0.5D, -0.93D, CampPosture.SQUAT, EnumSet.of(RUMMAGE, STASH));
		spot(5.6D, 0.0D, 0.1D, 5.75D, 0.5D, -0.93D, CampPosture.KNEEL, EnumSet.of(RUMMAGE, STASH));
		spot(4.9D, 0.28D, -1.68D, 5.72D, 1.2D, -2.1D, CampPosture.STAND, EnumSet.of(RUMMAGE, STASH));
		// The heap in front of the shelter, and the boots nobody needs any more.
		spot(3.7D, 0.0D, 1.35D, 4.9D, 0.2D, 1.25D, CampPosture.KNEEL, EnumSet.of(SORT));
		spot(5.2D, 0.0D, 2.4D, 5.1D, 0.2D, 1.3D, CampPosture.SQUAT, EnumSet.of(SORT, KICK));
		spot(-3.4D, 0.0D, -3.2D, -4.0D, 0.0D, -4.2D, CampPosture.KNEEL, EnumSet.of(SORT));
		// The great cross.
		for (double x : new double[] {0.35D, 1.35D, 2.05D}) {
			spot(x, 0.0D, -2.35D, 2.09D, 4.6D, -4.4D, CampPosture.KNEEL, EnumSet.of(WORSHIP));
		}
		spot(1.0D, 0.0D, -2.6D, 2.09D, 5.2D, -4.4D, CampPosture.STAND, EnumSet.of(WORSHIP));
		// What hangs from it, and what stands at the entrance.
		spot(-0.6D, 0.0D, -3.3D, -0.15D, 3.8D, -4.37D, CampPosture.STAND, EnumSet.of(TORMENT, STARE));
		spot(-2.6D, 0.0D, 9.3D, -3.5D, 1.4D, 8.5D, CampPosture.STAND, EnumSet.of(TORMENT, LAUGH, STARE));
		spot(2.6D, 0.0D, 9.4D, 3.5D, 1.2D, 8.5D, CampPosture.STAND, EnumSet.of(TORMENT, STARE));
		// The board with the plan of a house.
		spot(-3.35D, 0.0D, 3.35D, -4.0D, 1.9D, 2.2D, CampPosture.STAND, EnumSet.of(PLAN));
		spot(-2.2D, 0.0D, 3.6D, -4.0D, 1.6D, 2.2D, null, EnumSet.of(LISTEN, STARE));
		spot(-3.0D, 0.0D, 4.7D, -4.0D, 1.6D, 2.2D, null, EnumSet.of(LISTEN));
		spot(-4.5D, 0.0D, 4.4D, -4.0D, 1.6D, 2.2D, null, EnumSet.of(LISTEN));
		// Loafing around the way in: against a gate post, out in the road, on the ground beside it.
		spot(-1.6D, 0.0D, 7.3D, 1.5D, 1.0D, 13.0D, CampPosture.STAND, EnumSet.of(SLOUCH));
		spot(1.6D, 0.0D, 7.35D, -3.0D, 1.0D, 12.0D, CampPosture.STAND, EnumSet.of(SLOUCH));
		spot(1.2D, 0.0D, 9.9D, 4.0D, 1.0D, 15.0D, null, EnumSet.of(SLOUCH, STARE));
		spot(-1.3D, 0.0D, 10.6D, -6.0D, 1.4D, 13.0D, null, EnumSet.of(SLOUCH, STARE));
		spot(2.45D, 0.0D, 0.75D, 0.0D, 1.0D, 0.6D, CampPosture.STAND, EnumSet.of(SLOUCH));
		// All along the fence, always at an angle of its own.
		for (int angle = 10; angle < 360; angle += 20) {
			if (angle > 65 && angle < 115) { continue; }
			double cos = Math.cos(Math.toRadians(angle));
			double sin = Math.sin(Math.toRadians(angle));
			double skew = (angle * 37 % 70 - 35) / 10.0D;
			spot(cos * 7.1D, 0.0D, sin * 7.1D, cos * 8.4D, 1.2D, sin * 8.4D, CampPosture.STAND, EnumSet.of(CARVE, KICK));
			spot(cos * 7.25D, 0.0D, sin * 7.25D, skew, 1.0D, 0.6D - skew, null, EnumSet.of(SLOUCH, STARE));
		}
	}

	private CampSpots() {
	}

	private static void fire(double x, double y, double z, CampPosture posture, Set<CampActivity> uses) {
		spot(x, y, z, FIRE_X, 0.7D, FIRE_Z, posture, uses);
	}

	private static void spot(double x, double y, double z, double lookX, double lookY, double lookZ, CampPosture posture, Set<CampActivity> uses) {
		ALL.add(new Spot(x, y, z, lookX, lookY, lookZ, posture, uses));
	}

	public static List<Spot> all() { return ALL; }

	public static List<Spot> of(CampActivity activity) {
		List<Spot> fitting = new ArrayList<>();
		for (Spot spot : ALL) {
			if (spot.uses().contains(activity)) { fitting.add(spot); }
		}
		return fitting;
	}
}
