package com.branrod.crossednomad.structure.design;

import java.util.random.RandomGenerator;

import com.branrod.crossednomad.structure.Canvas;
import com.branrod.crossednomad.structure.Components;
import com.branrod.crossednomad.structure.Plot;
import com.branrod.crossednomad.structure.StructureDefinition;

/**
 * The smallest structure that is still a place: a wall, a gate, a fire and two beds. Nobody builds it by themselves yet; it
 * is here to show what another kind of base takes, and {@code /crossednomad structure place scout_post} puts one up.
 */
public final class ScoutPost implements StructureDefinition {
	@Override
	public String id() { return "scout_post"; }

	@Override
	public void draw(Canvas canvas, RandomGenerator dice) {
		// 1. The ground: rectangles, with a corner missing.
		Plot plot = new Plot().add(-5, -5, 4, 5).cut(3, -5, 4, -4 + dice.nextInt(2));
		plot.level(canvas);
		// 2. What stands on it. at(x, z, quarter turns) puts a component somewhere; the gate is always to the south.
		Components.gate(canvas.at(-2, 6, 0), dice);
		Components.leanTo(canvas.at(-4, -3, 0), 2, dice);
		Components.hearth(canvas.at(0, 1, 2 * dice.nextInt(2)), dice);
		Components.path(canvas, -1, 5, 0, 1);
		// 3. The wall goes wherever is still room, and what there is to do along it comes last.
		Components.palisade(canvas, plot, dice);
		Components.alongTheWall(canvas, plot, dice);
	}
}
