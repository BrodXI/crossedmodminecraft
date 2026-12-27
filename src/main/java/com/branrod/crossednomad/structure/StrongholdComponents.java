package com.branrod.crossednomad.structure;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.random.RandomGenerator;

import com.branrod.crossednomad.camp.CampPlan.Column;
import com.branrod.crossednomad.camp.CampPlan.Part;
import com.branrod.crossednomad.camp.CampPosture;
import com.branrod.crossednomad.structure.block.CotBlock;
import com.branrod.crossednomad.structure.block.LogBenchBlock;

import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;

import static com.branrod.crossednomad.camp.CampActivity.*;

/**
 * What a Named crew adds to a yard once it means to stay: a second wall, places to stand on it, a house for whoever leads
 * and another one to sleep in. Everything but the two gates has its back to a wall at -1, runs from the origin to the east
 * and is open to the south, so that it can be put wherever there is a stretch of wall left.
 */
public final class StrongholdComponents {
	/** What a crew is known for. It shows in what they put on display. */
	public enum Trade { BUTCHERS, JAILERS, PREACHERS, WRECKERS }

	private static final BlockSpec POST = BlockSpec.of("raider_log", "axis", "y");
	private static final BlockSpec LASHED = BlockSpec.of("raider_log", "axis", "y", "lashed", "true");
	private static final BlockSpec BEAM = BlockSpec.of("raider_log", "axis", "x");
	private static final BlockSpec JOIST = BlockSpec.of("raider_log", "axis", "z");
	private static final BlockSpec POINT = BlockSpec.of("palisade_point");
	private static final BlockSpec RAIL = BlockSpec.of("raider_fence");
	private static final BlockSpec CHARRED = BlockSpec.of("charred_log", "axis", "y");
	private static final BlockSpec CHAIN = BlockSpec.of("minecraft:chain", "axis", "y");
	private static final BlockSpec LANTERN = BlockSpec.of("minecraft:lantern", "hanging", "true");
	private static final BlockSpec BOOTS = BlockSpec.of("discarded_boots");
	/** Greyer than the first camp: this came from other houses, years later. */
	private static final String[] COLOURS = {"grey", "grey", "grey", "weathered", "weathered", "weathered", "red", "blue"};

	private StrongholdComponents() {
	}

	private static String colour(RandomGenerator dice) { return COLOURS[dice.nextInt(COLOURS.length)]; }
	private static BlockSpec boards(RandomGenerator dice) { return BlockSpec.of(colour(dice) + "_boards"); }
	private static BlockSpec slab(String colour, boolean upper) { return BlockSpec.of(colour + "_board_slab", "type", upper ? "top" : "bottom"); }
	private static BlockSpec stairs(RandomGenerator dice, Direction up) { return BlockSpec.of(colour(dice) + "_board_stairs", "facing", up.asString()); }
	private static BlockSpec stone(RandomGenerator dice) { return BlockSpec.of(dice.nextInt(3) == 0 ? "minecraft:mossy_cobblestone" : "minecraft:cobblestone"); }
	private static BlockSpec skull(RandomGenerator dice) { return BlockSpec.of(dice.nextInt(4) == 0 ? "minecraft:zombie_head" : "minecraft:skeleton_skull", "rotation", Integer.toString(dice.nextInt(16))); }

	private static void column(Canvas canvas, int x, int z, int from, int to, BlockSpec spec) { for (int y = from; y < to; y++) { canvas.block(x, y, z, spec); } }

	// ---------------------------------------------------------------- the outer wall

	/** Trunks on whatever stones they could carry, a block higher than the old fence. Goes wherever nothing else stands yet. */
	public static void rampart(Canvas canvas, Plot plot, RandomGenerator dice) {
		Canvas wall = canvas.part(Part.RAMPART);
		int patch = 0;
		int stones = 4 + dice.nextInt(6);
		boolean footed = dice.nextInt(4) > 0;
		for (Column at : plot.border()) {
			wall.footing(at.x(), at.z());
			if (--stones == 0) {
				footed = dice.nextInt(4) > 0;
				stones = 4 + dice.nextInt(6);
			}
			if (!wall.empty(at.x(), 0, at.z()) || !wall.free(at.x(), at.z())) { continue; }
			if (patch == 0 && dice.nextInt(16) == 0) { patch = 2 + dice.nextInt(2); }
			boolean mended = patch > 0;
			if (patch > 0) { patch--; }
			int height = mended ? 4 : 4 + (dice.nextInt(4) == 0 ? 1 : 0);
			for (int y = 0; y < height && wall.empty(at.x(), y, at.z()); y++) {
				wall.block(at.x(), y, at.z(), y == 0 && footed ? stone(dice) : mended ? boards(dice) : y == 2 ? LASHED : POST);
				if (y + 1 == height && !mended && wall.empty(at.x(), height, at.z()) && wall.empty(at.x(), height + 1, at.z())) { wall.block(at.x(), height, at.z(), POINT); }
			}
		}
	}

	/**
	 * The way in: three wide from the origin to the east in the line of the wall, between two walls that stick out of it, and
	 * then around a screen, so that nobody looks or runs straight in. Out is south.
	 *
	 * @param banner the one that hangs everywhere here
	 */
	public static void gatehouse(Canvas canvas, int banner, RandomGenerator dice) {
		Canvas gate = canvas.part(Part.RAMPART);
		for (int x = -1; x <= 3; x++) { for (int z = 0; z <= 3; z++) { gate.footing(x, z); } }
		for (int x = 0; x < 3; x++) {
			for (int z = -3; z <= 7; z++) { gate.aisle(x, z); }
			for (int z = 0; z <= 3; z++) { gate.keep(x, 2, z); }
			for (int z = -3; z <= 7; z++) { gate.worn(x, z, x == 1 ? 3 : 2); }
		}
		for (int x : new int[] {-1, 3}) {
			for (int z = 0; z <= 3; z++) {
				boolean end = z == 0 || z == 3;
				gate.block(x, 0, z, stone(dice));
				column(gate, x, z, 1, end ? 5 : 4, z % 3 == 0 ? POST : LASHED);
				if (!end) { gate.block(x, 4, z, POINT); }
			}
			gate.block(x, 5, 3, LASHED);
			gate.attach(x, 6, 3, skull(dice), true);
			gate.block(x, 5, 0, POINT);
		}
		for (int x = 0; x < 3; x++) {
			gate.block(x, 4, 0, BEAM);
			gate.block(x, 4, 3, BEAM);
			gate.block(x, 5, 3, boards(dice));
		}
		gate.attach(1, 6, 3, skull(dice), true);
		gate.panel(0, 4, 4, Direction.SOUTH, false, "raider_banner", "design", Integer.toString(banner));
		gate.attach(1, 3, 0, LANTERN, false);
		// The screen, with room to get around either end of it.
		for (int x = -1; x <= 3; x++) {
			boolean end = x == -1 || x == 3;
			gate.block(x, 0, -4, end ? stone(dice) : boards(dice));
			gate.block(x, 1, -4, end ? POST : boards(dice));
			gate.block(x, 2, -4, end ? LASHED : boards(dice));
			gate.block(x, 3, -4, end || dice.nextInt(3) == 0 ? POINT : slab(colour(dice), false));
			gate.aisle(x, -5);
		}
		gate.sign(0, 1, -4, Direction.SOUTH);
		gate.way(1.5D, -4.5D);
		for (int x : new int[] {-3, -2, 4, 5}) { for (int z = -5; z <= -2; z++) { gate.aisle(x, z); } }
		for (int x : new int[] {-2, -1, 3, 4}) { for (int z = -5; z <= -2; z++) { gate.worn(x, z, 2); } }
		for (int x : new int[] {-1, 3}) { for (int z = -3; z <= -1; z++) { gate.aisle(x, z); } }
		// Points in the ground on both sides, for whoever comes riding.
		for (int x : new int[] {-4, -3, 5, 6}) {
			gate.footing(x, 3);
			gate.block(x, 0, 3, POINT);
		}
		for (int[] at : new int[][] {{-2, 3}, {4, 3}, {-5, 2}, {7, 2}}) { gate.stake(at[0], at[1]); }
		for (double[] at : new double[][] {{1.5D, 10.5D}, {0.5D, 10.5D}, {2.5D, 10.5D}, {1.5D, 9.5D}, {1.5D, 11.5D}}) { gate.front(at[0], at[1]); }
		// One who looks out, one who hangs around, and what is to be had outside.
		gate.spot(0.4D, 0.0D, 1.5D).look(5.0D, 1.2D, 12.0D).posture(CampPosture.STAND).use(WATCH, SLOUCH);
		gate.spot(2.6D, 0.0D, -0.7D).look(0.0D, 1.2D, 9.0D).posture(CampPosture.STAND).use(WATCH, SLOUCH);
		gate.spot(-1.5D, 0.0D, -2.5D).look(3.0D, 1.0D, -2.0D).use(SLOUCH, STARE);
		gate.spot(-1.0D, 0.0D, 4.4D).look(-1.5D, 1.4D, 3.5D).posture(CampPosture.STAND).use(TORMENT, LAUGH, STARE);
		gate.spot(4.0D, 0.0D, 4.4D).look(4.5D, 1.4D, 3.5D).posture(CampPosture.STAND).use(TORMENT, STARE);
	}

	/** The gate of the first camp, now somewhere inside. Three wide from the origin to the east in the line of the fence. */
	public static void innerGate(Canvas canvas, RandomGenerator dice) {
		Canvas gate = canvas.part(Part.FENCE);
		for (int x = 0; x < 3; x++) {
			for (int z = -2; z <= 2; z++) {
				gate.aisle(x, z);
				gate.worn(x, z, x == 1 ? 3 : 2);
			}
			gate.keep(x, 2, 0);
			gate.block(x, 4, 0, BEAM);
		}
		for (int x : new int[] {-1, 3}) {
			column(gate, x, 0, 0, 4, POST);
			gate.block(x, 4, 0, LASHED);
			gate.attach(x, 5, 0, skull(dice), true);
		}
		gate.way(1.5D, 2.5D);
		gate.way(1.5D, -1.5D);
		int links = dice.nextInt(2);
		int side = 2 * dice.nextInt(2);
		for (int down = 0; down < links; down++) { gate.attach(side, 3 - down, 0, CHAIN, false); }
		gate.spot(2.6D, 0.0D, 0.9D).look(0.0D, 1.2D, 7.0D).posture(CampPosture.STAND).use(SLOUCH, WATCH, STARE);
	}

	/** With the stairs. */
	public static int stepWidth(int deck) { return deck + 2; }
	public static final int STEP_DEPTH = 2;

	/** Something to stand on behind the wall, two blocks up and so many long, with stairs at its east end. The wall in front of it has gaps to look through. */
	public static void wallStep(Canvas canvas, int deck, RandomGenerator dice) {
		Canvas step = canvas.part(Part.RAMPART);
		for (int x = 0; x < deck; x++) {
			boolean end = x == 0 || x == deck - 1;
			step.footing(x, -1);
			step.block(x, 0, -1, stone(dice));
			step.block(x, 1, -1, POST);
			step.block(x, 2, -1, LASHED);
			if (end) { step.block(x, 3, -1, POINT); }
			step.block(x, 0, 0, end ? POST : BEAM);
			step.block(x, 1, 0, boards(dice));
			step.keep(x, 2, 0);
			step.keep(x, 3, 0);
		}
		step.block(deck, 0, 0, POST);
		step.block(deck, 1, 0, stairs(dice, Direction.WEST));
		step.block(deck + 1, 0, 0, stairs(dice, Direction.WEST));
		for (int y = 2; y < 5; y++) { step.keep(deck, y, 0); }
		for (int y = 1; y < 4; y++) { step.keep(deck + 1, y, 0); }
		for (int x = 0; x < stepWidth(deck); x++) { step.aisle(x, 1); }
		step.worn(deck + 1, 1, 2);
		for (double x = deck == 2 ? 1.0D : 1.25D; x < deck - 0.5D; x += 1.5D) { step.spot(x, 2.0D, 0.45D).look(x, 3.0D, -14.0D).posture(CampPosture.STAND).of((int) x, 1, 0).use(WATCH); }
	}

	/** Wood for the next thing they have in mind, in every nook nobody could get to anyway. What is too large for that is a mistake. */
	public static void nooks(Canvas canvas, Plot plot, int fromX, int fromZ, RandomGenerator dice) {
		Canvas pile = canvas.part(Part.RAMPART);
		Set<Column> reached = new HashSet<>();
		ArrayDeque<Column> open = new ArrayDeque<>(List.of(new Column(fromX, fromZ)));
		while (!open.isEmpty()) {
			Column at = open.poll();
			if (!plot.has(at.x(), at.z()) || !canvas.open(at.x(), at.z()) || !reached.add(at)) { continue; }
			for (Direction side : Direction.Type.HORIZONTAL) { open.add(new Column(at.x() + side.getOffsetX(), at.z() + side.getOffsetZ())); }
		}
		List<Column> nooks = new ArrayList<>();
		for (Column at : plot.cells()) { if (canvas.open(at.x(), at.z()) && !reached.contains(at)) { nooks.add(at); } }
		if (nooks.size() > 12) { throw new Canvas.Conflict("a large part of it is shut in"); }
		String axis = dice.nextBoolean() ? "x" : "z";
		for (Column at : nooks) {
			if (!pile.empty(at.x(), 0, at.z())) { throw new Canvas.Conflict("something lies in a nook"); }
			pile.block(at.x(), 0, at.z(), dice.nextInt(4) == 0 ? boards(dice) : BlockSpec.of("raider_log", "axis", axis));
			if (dice.nextInt(3) == 0 && pile.empty(at.x(), 1, at.z())) { pile.block(at.x(), 1, at.z(), BlockSpec.of("raider_log", "axis", axis)); }
		}
	}

	/** Somewhere to sit for whoever ought to be at the gate. */
	public static void guardBench(Canvas canvas, RandomGenerator dice) {
		Canvas bench = canvas.part(Part.RAMPART);
		for (int x = 0; x < 2; x++) {
			bench.block(x, 0, 0, BlockSpec.of("log_bench", "axis", "x"));
			bench.aisle(x, 1);
			bench.spot(x + 0.5D, LogBenchBlock.SEAT, 0.55D).look(x + 0.5D, 0.8D, 6.0D).posture(CampPosture.SEAT).of(x, 0, 0).use(SHARPEN, EAT, SLOUCH);
		}
		if (dice.nextBoolean()) { bench.attach(2, 0, 0, BOOTS, false); }
	}

	// ---------------------------------------------------------------- lookouts

	public static final int TOWER_WIDTH = 5;
	public static final int TOWER_DEPTH = 6;

	/** Five by five blocks with one side on the wall, half boarded up, a lamp under the roof. The ladder is on the inside. */
	public static void tower(Canvas canvas, int banner, RandomGenerator dice) {
		Canvas tower = canvas.part(Part.TOWER);
		Canvas wall = canvas.part(Part.RAMPART);
		ladder(tower, 2, 3);
		String roof = colour(dice);
		for (int x : new int[] {0, 4}) {
			wall.footing(x, -1);
			wall.block(x, 0, -1, stone(dice));
			column(wall, x, -1, 1, 4, POST);
			column(tower, x, 3, 0, 4, POST);
			for (int z : new int[] {-1, 3}) { column(tower, x, z, 5, 8, POST); }
		}
		for (int x = 0; x < 5; x++) {
			for (int z = -1; z <= 3; z++) {
				boolean edge = x == 0 || x == 4 || z == -1 || z == 3;
				boolean corner = (x == 0 || x == 4) && (z == -1 || z == 3);
				tower.block(x, 4, z, corner ? LASHED : boards(dice));
				if (edge && !corner && !(x == 2 && z == 3)) { tower.block(x, 5, z, z == -1 || dice.nextInt(3) == 0 ? slab(colour(dice), false) : RAIL); }
				// The lamp needs something to hang on.
				tower.block(x, 8, z, slab(roof, !edge && !(x == 1 && z == 0)));
			}
		}
		for (int x = 1; x < 4; x++) { for (int z = 0; z < 3; z++) { tower.block(x, 9, z, x == 2 && z == 1 ? POINT : slab(roof, false)); } }
		for (int x : new int[] {1, 3}) { tower.block(x, 3, 3, BEAM); }
		tower.attach(1, 7, 0, LANTERN, false);
		tower.panel(3, 3, -2, Direction.NORTH, false, "raider_banner", "design", Integer.toString(banner));
		BlockPos foot = new BlockPos(2, 0, 5);
		BlockPos rungs = new BlockPos(2, 0, 4);
		BlockPos off = new BlockPos(2, 5, 3);
		double[][] views = {{2.5D, 0.5D, 2.5D, -16.0D}, {1.5D, 1.5D, -14.0D, 0.5D}, {3.5D, 1.5D, 18.0D, 0.5D}};
		for (double[] at : views) { tower.spot(at[0], 5.0D, at[1]).look(at[2], 4.0D, at[3]).posture(CampPosture.STAND).of(2, 4, 4).up(foot, rungs, 5, off).use(LOOKOUT); }
	}

	public static final int NEST_WIDTH = 3;
	public static final int NEST_DEPTH = 4;

	/** Room for one, in the wind, on four trunks: whatever was left of the wood. */
	public static void nest(Canvas canvas, int banner, RandomGenerator dice) {
		Canvas nest = canvas.part(Part.WATCH);
		Canvas wall = canvas.part(Part.RAMPART);
		ladder(nest, 1, 1);
		for (int x : new int[] {0, 2}) {
			wall.footing(x, -1);
			wall.block(x, 0, -1, stone(dice));
			column(wall, x, -1, 1, 4, POST);
			column(nest, x, 1, 0, 4, POST);
		}
		for (int x = 0; x < 3; x++) {
			for (int z = -1; z <= 1; z++) {
				nest.block(x, 4, z, boards(dice));
				if (x == 1 && z > -1) { continue; }
				boolean corner = x != 1 && z != 0;
				nest.block(x, 5, z, corner ? LASHED : RAIL);
				if (corner) { nest.block(x, 6, z, POINT); }
			}
		}
		nest.panel(1, 3, -2, Direction.NORTH, false, "raider_banner", "design", Integer.toString(banner));
		nest.spot(1.5D, 5.0D, 0.5D).look(1.5D, 4.0D, -16.0D).posture(CampPosture.STAND).of(1, 4, 2).up(new BlockPos(1, 0, 3), new BlockPos(1, 0, 2), 5, new BlockPos(1, 5, 1)).use(LOOKOUT);
	}

	/**
	 * Five rungs against a trunk, with nothing in the way of whoever climbs. The posts beside it are there so that the shortest way from
	 * one end of the yard to the other never goes past behind them: nobody may walk through a ladder, and they would stand still.
	 */
	private static void ladder(Canvas canvas, int x, int trunk) {
		for (int up = 0; up < 7; up++) {
			canvas.keep(x, up, trunk + 1);
			canvas.keep(x, up, trunk + 2);
		}
		for (int up = 5; up < 7; up++) { canvas.keep(x, up, trunk); }
		column(canvas, x, trunk, 0, 4, POST);
		for (int y = 0; y < 5; y++) { canvas.attach(x, y, trunk + 1, BlockSpec.of("minecraft:ladder", "facing", "south"), false); }
		for (int side : new int[] {-1, 1}) {
			canvas.block(x + side, 0, trunk + 1, POST);
			canvas.block(x + side, 1, trunk + 1, POINT);
		}
		canvas.worn(x, trunk + 1, 2);
		canvas.worn(x, trunk + 2, 2);
	}

	// ---------------------------------------------------------------- living there

	public static final int HALL_WIDTH = 7;
	public static final int HALL_DEPTH = 6;

	/** A floor a block above everybody else's, with a bed, a seat under the banner and the plans for the next one. */
	public static void hall(Canvas canvas, int banner, RandomGenerator dice) {
		Canvas hall = canvas.part(Part.HALL);
		String walls = dice.nextBoolean() ? "red" : "blue";
		String roof = dice.nextBoolean() ? "grey" : "weathered";
		for (int x = 0; x < 7; x++) {
			for (int z = 0; z < 4; z++) {
				boolean end = x == 0 || x == 6;
				hall.block(x, 0, z, end ? JOIST : z == 3 ? BEAM : BlockSpec.of("weathered_boards"));
				hall.block(x, 4, z, z == 3 ? BEAM : slab(roof, false));
			}
			boolean post = x == 0 || x == 6;
			for (int y = 1; y < 4; y++) { hall.block(x, y, 0, post ? POST : BlockSpec.of((dice.nextInt(4) == 0 ? colour(dice) : walls) + "_boards")); }
		}
		for (int x : new int[] {0, 6}) {
			hall.block(x, 1, 1, BlockSpec.of(walls + "_boards"));
			hall.block(x, 2, 1, RAIL);
			hall.block(x, 3, 1, BlockSpec.of(walls + "_boards"));
			// Two of them, or the shortest way out leads from the bed over the top.
			for (int y = 1; y < 3; y++) { hall.block(x, y, 2, RAIL); }
			column(hall, x, 3, 1, 4, LASHED);
			hall.attach(x, 5, 3, skull(dice), true);
		}
		hall.block(2, 5, 3, POINT);
		hall.attach(3, 5, 3, skull(dice), true);
		hall.block(4, 5, 3, POINT);
		for (int x = 2; x < 5; x++) {
			hall.block(x, 0, 4, stairs(dice, Direction.NORTH));
			for (int y = 1; y < 4; y++) { hall.keep(x, y, 4); }
			for (int y = 1; y < 3; y++) { hall.keep(x, y, 3); }
			for (int y = 1; y < 3; y++) { hall.keep(x, y, 2); }
			hall.worn(x, 5, 2);
		}
		for (int x = 0; x < 7; x++) { hall.aisle(x, 5); }
		hall.bed(1, 1, 2, Direction.NORTH, "canvas_cot");
		hall.spot(1.5D, 1.0D + CotBlock.TOP, 2.0D).look(1.5D, 1.0D + CotBlock.TOP, 8.0D).posture(CampPosture.LIE).of(1, 1, 2).use(SLEEP);
		hall.block(3, 1, 1, BlockSpec.of("log_bench", "axis", "x"));
		hall.panel(2, 2, 1, Direction.SOUTH, false, "raider_banner", "design", Integer.toString(banner));
		hall.spot(3.5D, 1.0D + LogBenchBlock.SEAT, 1.55D).look(3.5D, 1.5D, 9.0D).posture(CampPosture.SEAT).of(3, 1, 1).use(SIT, EAT, SHARPEN, SLOUCH);
		hall.panel(4, 1, 1, Direction.SOUTH, true, "tally_board");
		hall.spot(5.2D, 1.0D, 2.5D).look(5.2D, 2.3D, 1.5D).posture(CampPosture.STAND).of(4, 1, 1).use(PLAN, MARK);
		hall.attach(3, 3, 2, LANTERN, false);
		// Whoever has been sent for stands below.
		for (double x : new double[] {1.5D, 3.6D, 5.4D}) { hall.spot(x, 0.0D, 5.5D).look(3.5D, 2.2D, 1.5D).of(4, 1, 1).use(LISTEN, SLOUCH); }
	}

	public static final int BARRACKS_WIDTH = 7;

	public static int barracksDepth(int rows) { return 2 * rows + 2; }

	/** A house with a door too wide for one, two beds to a row and a way between them. */
	public static void barracks(Canvas canvas, int rows, RandomGenerator dice) {
		Canvas house = canvas.part(Part.QUARTERS);
		int front = 2 * rows;
		String roof = colour(dice);
		for (int z = 0; z <= front; z++) {
			for (int x = 0; x < 7; x++) {
				boolean outer = x == 0 || x == 6;
				boolean end = z == 0 || z == front;
				if (outer || z == 0 || z == front && (x == 1 || x == 5)) {
					house.block(x, 0, z, outer && end || dice.nextInt(3) > 0 ? stone(dice) : boards(dice));
					for (int y = 1; y < 3; y++) { house.block(x, y, z, outer && end ? POST : y == 2 && outer && z % 2 == 1 ? RAIL : boards(dice)); }
				} else {
					house.keep(x, 1, z);
					house.keep(x, 2, z);
				}
				house.block(x, 3, z, z == front && !outer ? BEAM : outer ? slab(roof, false) : BlockSpec.of(roof + "_boards"));
				if (x > 1 && x < 5) { house.block(x, 4, z, slab(roof, false)); }
			}
			house.worn(3, z, 2);
			if (z > 0) { house.keep(3, 0, z); }
		}
		for (int row = 0; row < rows; row++) {
			int z = 1 + 2 * row;
			house.bed(2, z, Direction.WEST, dice.nextInt(3) == 0 ? "canvas_cot" : "burlap_cot");
			house.spot(2.0D, CotBlock.TOP, z + 0.5D).look(8.0D, CotBlock.TOP, z + 0.5D).posture(CampPosture.LIE).of(2, 0, z).use(SLEEP);
			house.bed(4, z, Direction.EAST, dice.nextInt(3) == 0 ? "canvas_cot" : "burlap_cot");
			house.spot(5.0D, CotBlock.TOP, z + 0.5D).look(-1.0D, CotBlock.TOP, z + 0.5D).posture(CampPosture.LIE).of(4, 0, z).use(SLEEP);
			if (row + 1 < rows && dice.nextInt(3) > 0) { house.attach(dice.nextBoolean() ? 1 : 5, 0, z + 1, BOOTS, false); }
		}
		house.attach(3, 2, 1, LANTERN, false);
		for (int x = 0; x < 7; x++) { house.aisle(x, front + 1); }
		house.attach(1, 2, front + 1, BlockSpec.of("minecraft:skeleton_wall_skull", "facing", "south"), false);
		house.spot(0.7D, 0.0D, front + 1.5D).look(6.0D, 1.0D, front + 5.0D).use(SLOUCH, STARE, LAUGH);
		house.spot(5.4D, 0.0D, front + 1.6D).look(5.0D, 0.2D, front + 2.8D).posture(CampPosture.KNEEL).use(SORT);
	}

	public static final int STOREHOUSE_WIDTH = 5;
	public static final int STOREHOUSE_DEPTH = 3;

	/** What they have taken, under a roof of its own. */
	public static void storehouse(Canvas canvas, RandomGenerator dice) {
		Canvas stores = canvas.part(Part.STORES);
		BlockSpec crate = BlockSpec.of("supply_crate");
		String roof = colour(dice);
		for (int x : new int[] {0, 4}) {
			column(stores, x, 0, 0, 3, POST);
			column(stores, x, 1, 0, 3, RAIL);
		}
		for (int x = 0; x < 5; x++) { for (int z = 0; z < 2; z++) { stores.block(x, 3, z, slab(roof, z == 1)); } }
		int high = 1 + dice.nextInt(3);
		for (int x = 1; x < 4; x++) {
			stores.block(x, 0, 0, crate);
			if (x != high) { stores.block(x, 1, 0, crate); }
			stores.aisle(x, 1);
			stores.aisle(x, 2);
			stores.worn(x, 1, 2);
			stores.spot(x + 0.5D, 0.0D, 1.45D).look(x + 0.5D, 0.6D, 0.5D).posture(x == 2 ? CampPosture.SQUAT : CampPosture.KNEEL).of(x, 0, 0).use(RUMMAGE, STASH);
		}
	}

	// ---------------------------------------------------------------- whose place this is

	public static final int TROPHY_WIDTH = 5;
	public static final int TROPHY_DEPTH = 4;

	/** What they do to people, or with what those had. */
	public static void trophies(Canvas canvas, Trade trade, RandomGenerator dice) {
		Canvas show = canvas.part(Part.TROPHIES);
		for (int x = 0; x < TROPHY_WIDTH; x++) {
			show.aisle(x, 3);
			for (int z = 0; z < 4; z++) { show.worn(x, z, trade == Trade.BUTCHERS ? 3 : 2); }
		}
		switch (trade) {
			case BUTCHERS -> {
				for (int x : new int[] {0, 4}) { column(show, x, 0, 0, 3, POST); }
				for (int x = 0; x < 5; x++) { show.block(x, 3, 0, BEAM); }
				for (int x = 1; x < 4; x++) {
					// One link and no more: what hangs down to their heads is in the way of a walk.
					if (dice.nextInt(3) > 0) { show.attach(x, 2, 0, CHAIN, true); }
				}
				show.block(1, 0, 2, BlockSpec.of("minecraft:cauldron"));
				show.block(3, 0, 2, BlockSpec.of("charred_log", "axis", "x"));
				show.attach(3, 1, 2, skull(dice), true);
				show.attach(4, 0, 2, BOOTS, false);
				show.attach(dice.nextInt(2), 4, 0, skull(dice), true);
				show.spot(3.5D, 0.0D, 3.4D).look(3.5D, 0.9D, 2.5D).posture(CampPosture.STAND).of(3, 0, 2).use(TORMENT, SHARPEN);
			}
			case JAILERS -> {
				for (int x = 1; x < 4; x++) {
					for (int z = 0; z < 3; z++) {
						show.block(x, 2, z, x == 2 && z == 1 ? boards(dice) : BlockSpec.of("raider_log", "axis", z == 1 ? "z" : "x"));
						if (x == 2 && z == 1) { continue; }
						for (int y = 0; y < 2; y++) { show.block(x, y, z, x != 2 && z != 1 ? POST : BlockSpec.of("minecraft:iron_bars")); }
					}
				}
				// Nobody has let them out in time.
				show.attach(2, 0, 1, skull(dice), true);
				show.attach(4, 0, 2, BOOTS, false);
				show.attach(1 + dice.nextInt(3), 3, 1, skull(dice), true);
				show.spot(2.5D, 0.0D, 3.5D).look(2.5D, 0.5D, 1.5D).of(2, 0, 2).use(TORMENT, LAUGH, STARE);
			}
			case PREACHERS -> {
				for (int x = 0; x < 5; x += 2) {
					int height = x == 2 ? 3 : 1 + dice.nextInt(2);
					column(show, x, x == 2 ? 0 : 1, 0, height, CHARRED);
					show.attach(x, height, x == 2 ? 0 : 1, skull(dice), true);
				}
				show.block(1, 2, 0, BlockSpec.of("charred_log", "axis", "x"));
				show.block(3, 2, 0, BlockSpec.of("charred_log", "axis", "x"));
				// Not on the ground: nobody finds a walk through a candle.
				for (int x : new int[] {1, 3}) { show.attach(x, 3, 0, BlockSpec.of("minecraft:red_candle", "candles", "3", "lit", "true"), true); }
				for (double x : new double[] {1.4D, 3.6D}) { show.spot(x, 0.0D, 3.0D).look(2.5D, 2.5D, 0.5D).posture(CampPosture.KNEEL).of(2, 0, 0).use(WORSHIP); }
			}
			case WRECKERS -> {
				BlockSpec[] heap = {boards(dice), BlockSpec.of("minecraft:bookshelf"), BlockSpec.of("minecraft:barrel", "facing", "up"), BlockSpec.of("minecraft:brown_wool"), boards(dice), BlockSpec.of("minecraft:cracked_stone_bricks")};
				for (int x = 1; x < 4; x++) {
					show.block(x, 0, 0, heap[dice.nextInt(heap.length)]);
					if (x == 2 || dice.nextBoolean()) { show.block(x, 1, 0, heap[dice.nextInt(heap.length)]); }
				}
				show.block(2, 0, 1, heap[dice.nextInt(heap.length)]);
				show.attach(2, 2, 0, skull(dice), true);
				show.attach(1, 0, 1, BOOTS, false);
				show.block(0, 0, 0, stairs(dice, Direction.EAST));
				show.spot(3.5D, 0.0D, 1.9D).look(2.5D, 0.5D, 0.9D).posture(CampPosture.KNEEL).of(2, 0, 1).use(SORT);
				show.spot(1.5D, 0.0D, 2.4D).look(2.5D, 0.6D, 1.5D).posture(CampPosture.STAND).of(2, 0, 1).use(KICK);
			}
		}
		show.spot(1.0D, 0.0D, 3.5D).look(2.0D, 0.9D, 0.5D).use(STARE, LAUGH, SLOUCH);
	}
}
