package com.branrod.crossednomad.structure;

import java.util.Set;

import com.branrod.crossednomad.camp.CampActivity;
import com.branrod.crossednomad.camp.CampPlan;
import com.branrod.crossednomad.camp.CampPosture;

import net.minecraft.util.math.BlockPos;

/**
 * A good place for something, on the plan of a structure. It is one person's at a time and nobody's post. Whether it can be
 * used is always asked of the world, so a structure somebody has taken an axe to still works.
 *
 * @param posture how it is used, or null for whatever suits the activity
 * @param part    what has to stand before anybody can be here for this, or null for bare ground
 * @param anchor  the piece of furniture it belongs to, or null; without that the place is gone
 * @param climb   the only way there, or null for an ordinary walk
 */
public record ActivitySpot(double x, double y, double z, double lookX, double lookY, double lookZ, CampPosture posture, Set<CampActivity> uses,
		CampPlan.Part part, BlockPos anchor, Climb climb) {
	/**
	 * A ladder.
	 *
	 * @param foot   where one stands before it
	 * @param rungs  its lowest block
	 * @param height how many blocks of ladder there are; feet end up this far above its foot
	 * @param off    the block on top one steps off to
	 */
	public record Climb(BlockPos foot, BlockPos rungs, int height, BlockPos off) {
	}
}
