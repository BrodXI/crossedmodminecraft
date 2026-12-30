package com.branrod.crossednomad.structure.design;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.random.RandomGenerator;

import com.branrod.crossednomad.structure.Canvas;
import com.branrod.crossednomad.structure.Components;
import com.branrod.crossednomad.structure.Plot;
import com.branrod.crossednomad.structure.StrongholdComponents;
import com.branrod.crossednomad.structure.StrongholdComponents.Trade;
import com.branrod.crossednomad.structure.StructureDefinition;

import net.minecraft.util.math.Vec3d;

/**
 * Where a Named crew has settled for good. In the middle of it, or in a corner, is still the yard they began with: a fence, a
 * gate, a fire, a roof over a few beds. Around that they have put a wall of their own later on, and whatever came after went
 * wherever there was a stretch of wall left. No two of them are planned the same, because none of them was planned.
 *
 * <p>There are two sizes. A crew that has only just come together would get lost in the large one.</p>
 */
public final class NamedStronghold implements StructureDefinition {
	/** Where the first yard lies in the later one. */
	private enum Core { AT_THE_BACK, IN_THE_CORNER, BESIDE_THE_GATE }

	/** More than anything in here is away from the middle, with whatever sticks out of it. */
	private static final int SPAN = 32;

	private final boolean large;

	public NamedStronghold(boolean large) { this.large = large; }

	@Override
	public String id() { return this.large ? "named_stronghold" : "named_holdfast"; }

	@Override
	public int reach() { return this.large ? 19 : 17; }

	/** Where the land has no room for the large one it is the small one, and then a camp like that of others. */
	@Override
	public String smaller() { return this.large ? "named_holdfast" : "raider_camp"; }

	@Override
	public Vec3d heap() { return new Vec3d(0.5D, 0.0D, this.large ? 5.5D : 3.5D); }

	@Override
	public void draw(Canvas canvas, RandomGenerator dice) {
		int west = (this.large ? -13 : -11) + dice.nextInt(2);
		int east = (this.large ? 12 : 10) - dice.nextInt(2);
		int north = (this.large ? -12 : -10) + dice.nextInt(2);
		int south = this.large ? 11 : 9;
		Core at = Core.values()[dice.nextInt(3)];
		if (at == Core.IN_THE_CORNER) { west = this.large ? -12 : -10; }
		int wide = this.large ? 11 + dice.nextInt(2) : 9;
		int deep = this.large ? 10 + dice.nextInt(2) : 8;
		int x0 = switch (at) {
			case AT_THE_BACK -> (this.large ? -6 : -5) + dice.nextInt(3);
			case IN_THE_CORNER, BESIDE_THE_GATE -> west;
		};
		int z0 = at == Core.BESIDE_THE_GATE ? north + (this.large ? 6 : 4) + dice.nextInt(2) : north;
		int gate = at == Core.BESIDE_THE_GATE ? (this.large ? 4 : 3) : (this.large ? -5 : -4) + dice.nextInt(this.large ? 8 : 6);

		Plot plot = new Plot().add(west, north, east, south);
		// Nobody has measured the corners. Where the first yard stands there is nothing to cut off.
		if (at != Core.IN_THE_CORNER) { corner(plot, west, north, 1, 1, 1 + dice.nextInt(3)); }
		corner(plot, east, north, -1, 1, 1 + dice.nextInt(4));
		corner(plot, east, south, -1, -1, 1 + dice.nextInt(Math.min(4, east - gate - 4)));
		corner(plot, west, south, 1, -1, 1 + dice.nextInt(4));
		// And here the wall falls back for no reason anybody remembers.
		if (dice.nextBoolean()) {
			int from = -4 + dice.nextInt(5);
			plot.cut(east, from, east, from + 3 + dice.nextInt(3));
		}
		Plot core = new Plot().add(x0, z0, x0 + wide - 1, z0 + deep - 1);
		plot.level(canvas);
		core.cells().forEach(cell -> canvas.core(cell.x(), cell.z()));
		int banner = dice.nextInt(3);
		Trade trade = Trade.values()[dice.nextInt(4)];
		StrongholdComponents.gatehouse(canvas.at(gate, south + 1, 0), banner, dice);

		// ------------------------------------------------ what was there first
		int beds = this.large ? 3 : 2;
		int roof = Components.leanToWidth(beds);
		int fireX = x0 + wide / 2;
		int fireZ = z0 + (this.large ? 6 : 5);
		innerGate(canvas, plot, at == Core.BESIDE_THE_GATE, x0, z0, wide, deep, dice);
		Components.palisade(canvas, core, dice);
		Components.leanTo(canvas.at(x0 + 2 * dice.nextInt((wide - roof) / 2 + 1), z0 + 2, 0), beds, dice);
		Components.hearth(canvas.at(fireX, fireZ, 2 * dice.nextInt(2)), dice);
		Components.path(canvas, gate + 1, south, fireX, fireZ);

		// ------------------------------------------------ and what came later, wherever there was room for it
		Plot ward = new Plot();
		for (var column : plot.cells()) { ward.add(column.x(), column.z(), column.x(), column.z()); }
		ward.cut(x0 - 1, z0 - 1, x0 + wide, z0 + deep);
		must(canvas, plot, ward, StrongholdComponents.HALL_WIDTH, StrongholdComponents.HALL_DEPTH, false, dice, on -> StrongholdComponents.hall(on, banner, dice));
		must(canvas, plot, ward, StrongholdComponents.TOWER_WIDTH, StrongholdComponents.TOWER_DEPTH, true, dice, on -> StrongholdComponents.tower(on, banner, dice));
		// The board may hang in the old yard as well, only not where people sit.
		Plot around = new Plot();
		for (var column : plot.cells()) { if (Math.abs(column.x() - fireX) > 3 || Math.abs(column.z() - fireZ) > 3) { around.add(column.x(), column.z(), column.x(), column.z()); } }
		int rows = this.large ? 2 : 1;
		must(canvas, plot, ward, StrongholdComponents.BARRACKS_WIDTH, StrongholdComponents.barracksDepth(rows), false, dice, on -> StrongholdComponents.barracks(on, rows, dice));
		// Those who preach put up the cross first. In a small place there may be room for only one of the two.
		boolean preach = trade == Trade.PREACHERS;
		int shown = 0;
		for (int i = 0; i < 2; i++) {
			boolean cross = preach == (i == 0);
			boolean stands = cross ? may(canvas, plot, ward, 5, 3, false, dice, on -> Components.greatCross(on.at(2, 0, 0), dice))
					: may(canvas, plot, ward, StrongholdComponents.TROPHY_WIDTH, StrongholdComponents.TROPHY_DEPTH, false, dice, on -> StrongholdComponents.trophies(on, trade, dice));
			if (stands) { shown++; }
		}
		if (shown < (this.large ? 2 : 1)) { throw new Canvas.Conflict("nothing to show for it"); }
		if (!wallStep(canvas, plot, ward, dice)) { throw new Canvas.Conflict("nowhere to stand on the wall"); }
		if (!may(canvas, plot, ward, StrongholdComponents.STOREHOUSE_WIDTH, StrongholdComponents.STOREHOUSE_DEPTH, false, dice, on -> StrongholdComponents.storehouse(on, dice))) {
			must(canvas, plot, ward, 2, 2, false, dice, on -> Components.stores(on, dice));
		}
		if (!may(canvas, plot, ward, StrongholdComponents.NEST_WIDTH, StrongholdComponents.NEST_DEPTH, true, dice, on -> StrongholdComponents.nest(on, banner, dice)) && this.large) { throw new Canvas.Conflict("no second lookout"); }
		must(canvas, plot, around, 2, 3, false, dice, on -> Components.tallyBoard(on));
		may(canvas, plot, ward, 3, 2, false, dice, on -> StrongholdComponents.guardBench(on, dice));
		for (int i = 0; i < (this.large ? 2 : 1); i++) { wallStep(canvas, plot, ward, dice); }
		StrongholdComponents.rampart(canvas, plot, dice);
		StrongholdComponents.nooks(canvas, plot, gate + 1, south, dice);
		Components.alongTheWall(canvas, plot, dice);
	}

	/** Cuts a corner off in steps, which is as near to a slanting wall as blocks get. */
	private static void corner(Plot plot, int x, int z, int dx, int dz, int size) {
		for (int i = 0; i < size; i++) {
			int to = x + dx * (size - 1 - i);
			plot.cut(Math.min(x, to), z + dz * i, Math.max(x, to), z + dz * i);
		}
	}

	/** Not in line with the other one: whoever gets through that has to look for this first. */
	private static void innerGate(Canvas canvas, Plot plot, boolean beside, int x0, int z0, int wide, int deep, RandomGenerator dice) {
		boolean aside = beside || plot.has(x0 + wide + 3, z0 + deep - 4) && dice.nextBoolean();
		if (aside) { StrongholdComponents.innerGate(canvas.at(x0 + wide, z0 + deep - 2 - dice.nextInt(deep - 7), 3), dice); }
		else { StrongholdComponents.innerGate(canvas.at(x0 + 1 + dice.nextInt(wide - 4), z0 + deep, 0), dice); }
	}

	/** As long as there is room for. */
	private static boolean wallStep(Canvas canvas, Plot plot, Plot ground, RandomGenerator dice) {
		for (int deck = 4; deck > 1; deck--) {
			int length = deck;
			if (may(canvas, plot, ground, StrongholdComponents.stepWidth(deck), StrongholdComponents.STEP_DEPTH, true, dice, on -> StrongholdComponents.wallStep(on, length, dice))) { return true; }
		}
		return false;
	}

	private static void must(Canvas canvas, Plot plot, Plot ground, int wide, int deep, boolean wall, RandomGenerator dice, Consumer<Canvas> what) {
		if (!may(canvas, plot, ground, wide, deep, wall, dice, what)) { throw new Canvas.Conflict("no room for something of " + wide + " by " + deep); }
	}

	/** Somewhere on this ground with its back to a wall: the outer one if it has to be that, or else whatever stands there. */
	private static boolean may(Canvas canvas, Plot plot, Plot ground, int wide, int deep, boolean wall, RandomGenerator dice, Consumer<Canvas> what) {
		List<Canvas> places = new ArrayList<>();
		// Asked a few thousand times, so written down first. Nor may there be anything overhead, such as a tower.
		boolean[][] room = new boolean[2 * SPAN][2 * SPAN];
		for (var column : ground.cells()) {
			boolean free = canvas.free(column.x(), column.z());
			for (int y = 2; free && y < 9; y++) { free = canvas.empty(column.x(), y, column.z()); }
			room[column.x() + SPAN][column.z() + SPAN] = free;
		}
		for (var column : ground.cells()) {
			if (!room[column.x() + SPAN][column.z() + SPAN]) { continue; }
			for (int quarter = 0; quarter < 4; quarter++) { if (fits(canvas, plot, room, column.x(), column.z(), quarter, wide, deep, wall)) { places.add(canvas.at(column.x(), column.z(), quarter)); } }
		}
		if (places.isEmpty()) { return false; }
		// Out of a few that come to mind the one that is best tucked away, or there would soon be no room for anything.
		Canvas best = null;
		int most = -1;
		for (int i = 0; i < 4; i++) {
			Canvas place = places.get(dice.nextInt(places.size()));
			int tucked = 0;
			for (int out = 0; out < deep; out++) { for (int side : new int[] {-1, wide}) { if (!place.free(side, out)) { tucked++; } } }
			if (tucked > most) {
				most = tucked;
				best = place;
			}
		}
		what.accept(best);
		return true;
	}

	private static boolean fits(Canvas canvas, Plot plot, boolean[][] room, int x, int z, int quarter, int wide, int deep, boolean wall) {
		for (int out = 0; out < deep; out++) {
			for (int across = 0; across < wide; across++) { if (!room[x + turnedX(quarter, across, out) + SPAN][z + turnedZ(quarter, across, out) + SPAN]) { return false; } }
		}
		for (int across = 0; across < wide; across++) {
			int bx = x + turnedX(quarter, across, -1);
			int bz = z + turnedZ(quarter, across, -1);
			if (plot.has(bx, bz) ? wall || canvas.open(bx, bz) : wall && !canvas.free(bx, bz)) { return false; }
		}
		return true;
	}

	private static int turnedX(int quarter, int x, int z) { return switch (quarter) { case 1 -> -z; case 2 -> -x; case 3 -> z; default -> x; }; }
	private static int turnedZ(int quarter, int x, int z) { return switch (quarter) { case 1 -> x; case 2 -> -z; case 3 -> -x; default -> z; }; }
}
