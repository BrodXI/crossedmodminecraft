package com.branrod.crossednomad.structure;

import java.util.ArrayList;
import java.util.List;

import com.branrod.crossednomad.camp.CampPlan;
import com.branrod.crossednomad.camp.CampPlan.Column;
import com.branrod.crossednomad.camp.CampPlan.Part;
import com.branrod.crossednomad.camp.CampPlan.Step;
import com.branrod.crossednomad.camp.CampSpots;

import net.minecraft.block.Block;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

/**
 * The one round camp there was at first, cut out of a single model. Nobody starts another one. Those that stand, and those
 * that were half built when a world was saved, go on exactly as they were.
 */
public final class LegacyCamp implements Blueprint {
	public static final LegacyCamp OPEN = new LegacyCamp(CampPlan.Shape.OPEN);
	public static final LegacyCamp HILLSIDE = new LegacyCamp(CampPlan.Shape.HILLSIDE);
	private static final double LEVEL = 9.6D;
	private static final double EDGE = 13.0D;
	private static final double TERRACE = 8.2D;

	private final CampPlan.Shape shape;
	private final List<Step> steps = new ArrayList<>();
	private final List<ActivitySpot> spots = new ArrayList<>();
	private final List<Vec3d> fronts = new ArrayList<>();

	private LegacyCamp(CampPlan.Shape shape) {
		this.shape = shape;
		for (int id = 0; id < CampPlan.count(); id++) { this.steps.add(CampPlan.step(id)); }
		for (CampSpots.Spot spot : CampSpots.all()) {
			this.spots.add(new ActivitySpot(spot.x(), spot.y(), spot.z(), spot.lookX(), spot.lookY(), spot.lookZ(), spot.posture(), spot.uses(), spot.needs(), null, null));
		}
		for (double out : new double[] {12.0D, 11.0D, 10.0D}) { for (double side : new double[] {0.0D, 1.5D, -1.5D}) { this.fronts.add(new Vec3d(side, 0.0D, out)); } }
	}

	public static LegacyCamp of(CampPlan.Shape shape) { return shape == CampPlan.Shape.HILLSIDE ? HILLSIDE : OPEN; }

	@Override public String design() { return ""; }
	@Override public CampPlan.Shape shape() { return this.shape; }
	@Override public List<Step> steps() { return this.steps; }
	@Override public List<Step> steps(Part part) { return CampPlan.of(part); }
	@Override public List<ActivitySpot> spots() { return this.spots; }
	@Override public BlockPos fire() { return BlockPos.ORIGIN; }
	@Override public boolean inside(double x, double z) { return Math.hypot(x, z) < 7.5D; }
	@Override public boolean grounds(double x, double z) { return Math.hypot(x, z) < 9.0D; }
	@Override public boolean near(double x, double z) { return Math.hypot(x, z) < 11.0D; }
	@Override public List<Column> yard() { return List.of(); }
	@Override public List<Vec3d> fronts() { return this.fronts; }
	@Override public List<Vec3d> patrol() { return List.of(); }
	@Override public List<Column> stakes() { return List.of(new Column(-4, 8), new Column(3, 8)); }
	/** Its blocks know by themselves that they belong to it. */
	@Override public Block expected(BlockPos cell) { return null; }
	@Override public Vec3d around(double angle) { return new Vec3d(Math.cos(angle) * 11.0D, 0.0D, Math.sin(angle) * 11.0D); }
	/** Trodden by chance, see {@code CampSite}. */
	@Override public int worn(Column at) { return Math.hypot(at.x(), at.z()) > LEVEL ? 0 : 1; }

	@Override
	public int slope(Column at) {
		if (this.shape == CampPlan.Shape.HILLSIDE) { return Math.hypot(at.x() + 0.5D, at.z() + 0.5D) <= TERRACE ? 0 : NATURAL; }
		double out = Math.hypot(at.x(), at.z());
		return out > EDGE ? NATURAL : (int) Math.max(0.0D, Math.ceil(out - LEVEL));
	}
}
