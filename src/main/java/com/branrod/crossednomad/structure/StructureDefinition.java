package com.branrod.crossednomad.structure;

import java.util.random.RandomGenerator;

import com.branrod.crossednomad.camp.CampPlan;

import net.minecraft.util.math.Vec3d;

/**
 * One kind of structure. It draws itself onto a {@link Canvas}, mostly by placing {@link Components}, with its entrance to
 * the south and its middle at the origin. The same dice always give the same drawing.
 *
 * <p>What is drawn for a seed is never saved, only the seed is. A definition that is already out in people's worlds must
 * therefore not change what it draws; give a changed one a new id.</p>
 */
public interface StructureDefinition {
	String id();

	/** Whether it is dug into a slope instead of standing on level ground. */
	default CampPlan.Shape shape() { return CampPlan.Shape.OPEN; }

	/** How far from the middle its walls may stand. Beyond that the site has never been looked at, and nothing is changed there. */
	default int reach() { return 13; }

	/** The design the same people use on a slope, or null if they do not hide like that. */
	default String hillside() { return null; }

	/** What the same people build where there is no room for this, or null if there is nothing smaller. */
	default String smaller() { return null; }

	/** Where their things lie on the plan before there are any crates: open ground near the way in. */
	default Vec3d heap() { return new Vec3d(1.5D, 0.0D, 5.5D); }

	void draw(Canvas canvas, RandomGenerator dice);
}
