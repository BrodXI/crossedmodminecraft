package com.branrod.crossednomad.structure.design;

import java.util.random.RandomGenerator;

import com.branrod.crossednomad.camp.CampPlan;
import com.branrod.crossednomad.structure.Canvas;
import com.branrod.crossednomad.structure.Components;
import com.branrod.crossednomad.structure.Plot;
import com.branrod.crossednomad.structure.StructureDefinition;

/** A pocket cut into a slope, with a narrow way in behind some bushes. The hill is the wall, so nothing sticks out of it. */
public final class HillsideHideout implements StructureDefinition {
	@Override
	public String id() { return "hillside_hideout"; }

	@Override
	public CampPlan.Shape shape() { return CampPlan.Shape.HILLSIDE; }

	@Override
	public void draw(Canvas canvas, RandomGenerator dice) {
		int beds = 2;
		Plot plot = new Plot().add(-6, -4, 5, 3).add(-4, -6, 4, -5).add(-2, 4, 1, 7);
		if (dice.nextBoolean()) { plot.cut(4, -4, 5, -3); }
		if (dice.nextBoolean()) { plot.cut(-6, 2, -5, 3); }
		if (dice.nextBoolean()) { plot.add(2, 4, 3, 4); }
		plot.level(canvas);
		int from = -4 + dice.nextInt(4);
		Components.leanTo(canvas.at(from, -4, 0), beds, dice);
		Components.hearth(canvas.at(0, 1, 2 * dice.nextInt(2)), dice);
		Components.tallyBoard(canvas.at(-6, 1, 3));
		Components.stores(canvas.at(5, -1 + dice.nextInt(2), 1), dice);
		Components.path(canvas, -1, 7, 0, 1);
		Components.path(canvas, from + 2, -2, 0, 1);
		for (double z : new double[] {10.5D, 9.5D, 11.5D}) { for (double x : new double[] {0.0D, 1.0D, -1.0D}) { canvas.front(x, z); } }
		for (int x = -7; x <= 6; x++) {
			for (int z = 5; z <= 9; z++) {
				double out = Math.hypot(x + 0.5D, z + 0.5D);
				if (Math.abs(x + 0.5D) > 3.0D && out > 7.5D && out < 9.5D && dice.nextInt(5) > 0) { canvas.bush(x, z); }
			}
		}
		Components.alongTheWall(canvas, plot, dice);
	}
}
