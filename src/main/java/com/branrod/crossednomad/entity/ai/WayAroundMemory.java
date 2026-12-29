package com.branrod.crossednomad.entity.ai;

import com.branrod.crossednomad.entity.Crossed;
import com.branrod.crossednomad.population.PopulationDirector;

import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.attribute.EntityAttributes;

/**
 * Whoever has lost sight of somebody gives up after ten seconds. The way out of a camp and around its wall takes longer than
 * that, so they used to forget on the way whom they were after. As long as they are on such a way they keep at it, but not
 * for good, and not after somebody who has got away in the meantime.
 */
public final class WayAroundMemory {
	/** After they would have given up. */
	static final long LONGEST = 600L;
	/** The gate may be on the far side, and then the way to them leads away from them first: about once across the largest camp. */
	static final double DETOUR = 24.0D;
	private long since = -1L;

	/** Has seen them, or has only just lost sight of them. */
	public void seen() { this.since = -1L; }

	/** Whether to go on after somebody they have not seen for too long. Asked only then. */
	public boolean goesOn(Crossed mob, LivingEntity target) {
		if (target == null || mob.getTarget() != target || !PopulationDirector.isGoingAround(mob, target)) { return false; }
		double range = mob.getAttributeValue(EntityAttributes.GENERIC_FOLLOW_RANGE) + DETOUR;
		if (mob.squaredDistanceTo(target) > range * range) { return false; }
		long now = mob.getWorld().getTime();
		if (this.since < 0L) { this.since = now; }
		return now - this.since < LONGEST;
	}
}
