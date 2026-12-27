package com.branrod.crossednomad.structure;

import java.util.random.RandomGenerator;

import com.branrod.crossednomad.camp.CampPlan;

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

	void draw(Canvas canvas, RandomGenerator dice);
}
