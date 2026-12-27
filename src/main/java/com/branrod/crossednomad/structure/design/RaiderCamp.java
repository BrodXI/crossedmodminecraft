package com.branrod.crossednomad.structure.design;

import java.util.random.RandomGenerator;

import com.branrod.crossednomad.structure.Canvas;
import com.branrod.crossednomad.structure.Components;
import com.branrod.crossednomad.structure.Plot;
import com.branrod.crossednomad.structure.StructureDefinition;

/**
 * Where a band of raiders lives: a yard with corners, not a ring. The gate and the tower beside it look the same way, the
 * fire is where everybody passes, they sleep against a wall, and whatever they worship has a corner of its own.
 */
public final class RaiderCamp implements StructureDefinition {
	/** Where the shelter is; what they pray to is always somewhere else. */
	private enum Arrangement { SLEEP_BEHIND, SLEEP_ASIDE, SLEEP_IN_A_WING }

	@Override
	public String id() { return "raider_camp"; }

	@Override
	public String hillside() { return "hillside_hideout"; }

	@Override
	public void draw(Canvas canvas, RandomGenerator dice) {
		Arrangement arrangement = Arrangement.values()[dice.nextInt(3)];
		int west = -7 + dice.nextInt(2);
		int east = 6;
		int north = -6 + dice.nextInt(2);
		int south = 6;
		int beds = 2 + dice.nextInt(2);
		Plot plot = new Plot().add(west, north, east, south);
		int gate = -2 - dice.nextInt(2);
		// Beside the gate the wall falls back.
		int step = 2 + dice.nextInt(2);
		if (gate - 2 > west) { plot.cut(west, south - step + 1, gate - 3, south); }

		int wide = Components.leanToWidth(beds);
		int fireX = -1;
		int fireZ = 1;
		switch (arrangement) {
			case SLEEP_BEHIND -> {
				int from = dice.nextBoolean() ? west + 1 : east - wide;
				Components.leanTo(canvas.at(from, north + 2, 0), beds, dice);
				int at = -4 + dice.nextInt(3);
				plot.add(west - 3, at, west - 1, at + 4);
				Components.greatCross(canvas.at(west - 3, at + 2, 3), dice);
				Components.path(canvas, west - 1, at + 2, fireX, fireZ);
				Components.path(canvas, from + 2, north + 4, fireX, fireZ);
				Components.stores(canvas.at(east, dice.nextInt(2) - 2, 1), dice);
			}
			case SLEEP_ASIDE -> {
				int from = north + wide + dice.nextInt(2);
				Components.leanTo(canvas.at(west + 2, from, 3), beds, dice);
				int at = -1 + dice.nextInt(3);
				plot.add(at, north - 3, at + 4, north - 1);
				Components.greatCross(canvas.at(at + 2, north - 3, 0), dice);
				Components.path(canvas, at + 2, north - 1, fireX, fireZ);
				Components.stores(canvas.at(east, -2, 1), dice);
				plot.cut(east - 1, north, east, north + 1);
			}
			case SLEEP_IN_A_WING -> {
				int from = -1 - wide + 1 + dice.nextInt(2);
				plot.add(east + 1, from - 1, east + 3, from + wide);
				Components.leanTo(canvas.at(east + 1, from, 1), beds, dice);
				int at = west + 3 + dice.nextInt(2);
				Components.greatCross(canvas.at(at, north, 0), dice);
				Components.path(canvas, at, north + 2, fireX, fireZ);
				Components.path(canvas, east - 2, from + 2, fireX, fireZ);
				Components.stores(canvas.at(west, -1 + dice.nextInt(2), 3), dice);
				if (at > west + 3) { plot.cut(west, north, west + 1, north + 1); }
			}
		}
		plot.level(canvas);
		Components.gate(canvas.at(gate, south + 1, 0), dice);
		Components.watchtower(canvas.at(5, south - 1, 0), dice);
		Components.path(canvas, gate + 1, south, fireX, fireZ);
		// On the way from the gate to the fire, so that everybody comes past it.
		Components.tallyBoard(canvas.at(west, arrangement == Arrangement.SLEEP_ASIDE ? 3 : 4 - dice.nextInt(2), 3));
		Components.hearth(canvas.at(fireX, fireZ, 2 * dice.nextInt(2)), dice);
		if (dice.nextInt(3) > 0) { lookout(canvas, plot, dice); }
		{ postern(canvas, plot, dice); }
		Components.palisade(canvas, plot, dice);
		Components.alongTheWall(canvas, plot, dice);
	}

	/** Somewhere along the back or the east side, where three blocks are free. */
	private static void lookout(Canvas canvas, Plot plot, RandomGenerator dice) {
		int first = dice.nextInt(12);
		for (int i = 0; i < 12; i++) {
			int along = -6 + (first + i) % 12;
			for (int quarter : new int[] {2, 3}) {
				// Turned by two quarters it looks north and runs west, by three it looks east and runs north.
				int x = quarter == 2 ? along : 7;
				int z = quarter == 2 ? edge(plot, along) - 1 : along;
				boolean room = true;
				for (int beside = 0; beside < 2; beside++) {
					int bx = quarter == 2 ? x - beside : x;
					int bz = quarter == 2 ? z : z - beside;
					int in = quarter == 2 ? 1 : 0;
					int over = quarter == 2 ? 0 : -1;
					room &= !plot.has(bx, bz) && canvas.free(bx, bz);
					for (int deep = 1; deep <= 2; deep++) { room &= plot.has(bx + over * deep, bz + in * deep) && canvas.free(bx + over * deep, bz + in * deep); }
				}
				if (room) {
					Components.lookoutStep(canvas.at(x, z, quarter), dice);
					return;
				}
			}
		}
	}

	private static int edge(Plot plot, int x) {
		int z = 6;
		while (plot.has(x, z - 1) || z > 0) { z--; }
		return z;
	}

	/** On the west side, away from the gate. */
	private static void postern(Canvas canvas, Plot plot, RandomGenerator dice) {
		int first = dice.nextInt(8);
		for (int i = 0; i < 8; i++) {
			int z = -5 + (first + i) % 8;
			int x = 0;
			while (plot.has(x - 1, z)) { x--; }
			if (plot.has(x - 1, z + 1) || plot.has(x - 1, z - 1) || !canvas.free(x, z) || !canvas.free(x - 1, z) || !canvas.free(x + 1, z)) { continue; }
			Components.postern(canvas.at(x - 1, z, 1));
			return;
		}
	}
}
