package com.branrod.crossednomad.structure;

import java.util.List;

import com.branrod.crossednomad.camp.CampPlan;
import com.branrod.crossednomad.camp.CampPlan.Column;
import com.branrod.crossednomad.camp.CampPlan.Part;
import com.branrod.crossednomad.camp.CampPlan.Step;

import net.minecraft.block.Block;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

/**
 * One particular structure on paper: what goes where and in which order, which ground belongs to it and what there is to do
 * in it. All of it is in plan coordinates, with the origin in the middle on top of the ground and the entrance to the
 * south; {@link com.branrod.crossednomad.camp.CampLayout#turn} takes them into the world. Never changes once it is there.
 */
public interface Blueprint {
	/** No earth is moved in this column. */
	int NATURAL = -1;

	String design();

	/** All steps there could be. Their ids are saved, and are the places in this list. */
	List<Step> steps();

	default Step step(int id) { return steps().get(id); }

	List<Step> steps(Part part);

	List<ActivitySpot> spots();

	/** The block that burns, or null. */
	BlockPos fire();

	/** Behind the wall. */
	boolean inside(double x, double z);

	/** On the ground that has been levelled, walls included. */
	boolean grounds(double x, double z);

	/** So close that it is in the way of whoever passes. */
	boolean near(double x, double z);

	/** How much higher or lower than the floor the ground may stay here, or {@link #NATURAL}. */
	int slope(Column at);

	/** How much this ground is walked on: 0 not at all, 1 trodden, 2 a path, 3 mud. */
	int worn(Column at);

	/** Open ground inside. Empty if it is simply everything around the middle. */
	List<Column> yard();

	/** Places in front of the entrance, the best first. */
	List<Vec3d> fronts();

	/** The round somebody goes along the inside, or empty. */
	List<Vec3d> patrol();

	List<Column> stakes();

	/** The block that belongs into this cell, or null. */
	Block expected(BlockPos cell);

	/** Which way to walk around it: a point outside in this direction from the middle, in radians. */
	Vec3d around(double angle);

	/** How far from the middle the site goes. */
	default int reach() { return 13; }

	/** Where their things lie before there are any crates. */
	default Vec3d heap() { return new Vec3d(4.5D, 0.0D, 5.5D); }

	/** The shape this was drawn for. */
	CampPlan.Shape shape();
}
