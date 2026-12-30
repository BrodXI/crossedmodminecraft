package com.branrod.crossednomad.structure;

import java.util.List;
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
 * What raider structures are put together from. Each one draws itself around the origin of the canvas it is given and looks
 * south; {@link Canvas#at} puts it where it belongs. Each also says what there is to do at it.
 */
public final class Components {
	private static final BlockSpec POST = BlockSpec.of("raider_log", "axis", "y");
	private static final BlockSpec LASHED = BlockSpec.of("raider_log", "axis", "y", "lashed", "true");
	private static final BlockSpec BEAM = BlockSpec.of("raider_log", "axis", "x");
	private static final BlockSpec POINT = BlockSpec.of("palisade_point");
	private static final BlockSpec RAIL = BlockSpec.of("raider_fence");
	private static final BlockSpec CHARRED = BlockSpec.of("charred_log", "axis", "y");
	private static final String[] COLOURS = {"weathered", "weathered", "weathered", "weathered", "weathered", "grey", "grey", "red", "blue"};

	private Components() {
	}

	/** Planks from wherever they found some. */
	private static String colour(RandomGenerator dice) { return COLOURS[dice.nextInt(COLOURS.length)]; }

	private static BlockSpec boards(RandomGenerator dice) { return BlockSpec.of(colour(dice) + "_boards"); }
	private static BlockSpec slab(RandomGenerator dice, boolean upper) { return BlockSpec.of(colour(dice) + "_board_slab", "type", upper ? "top" : "bottom"); }

	private static BlockSpec skull(RandomGenerator dice) { return BlockSpec.of("minecraft:skeleton_skull", "rotation", Integer.toString((14 + dice.nextInt(5)) % 16)); }

	private static void column(Canvas canvas, int x, int z, int height, BlockSpec spec) { for (int y = 0; y < height; y++) { canvas.block(x, y, z, spec); } }

	// ---------------------------------------------------------------- the wall

	/**
	 * Sharpened trunks all around, wherever nothing else stands yet, so everything that is part of the wall comes first.
	 * Here and there somebody has mended it with planks.
	 */
	public static void palisade(Canvas canvas, Plot plot, RandomGenerator dice) {
		Canvas wall = canvas.part(Part.FENCE);
		int patch = 0;
		for (Column at : plot.border()) {
			wall.footing(at.x(), at.z());
			if (!wall.empty(at.x(), 0, at.z()) || !wall.free(at.x(), at.z())) { continue; }
			boolean corner = !plot.has(at.x() - 1, at.z()) && !plot.has(at.x() + 1, at.z()) && !plot.has(at.x(), at.z() - 1) && !plot.has(at.x(), at.z() + 1);
			if (patch == 0 && !corner && dice.nextInt(14) == 0) { patch = 2; }
			boolean mended = patch > 0 && !corner;
			if (patch > 0) { patch--; }
			int height = corner ? 4 : 3 + (dice.nextInt(3) == 0 ? 1 : 0);
			for (int y = 0; y < height && wall.empty(at.x(), y, at.z()); y++) {
				wall.block(at.x(), y, at.z(), mended && y < 3 ? boards(dice) : y == 2 ? LASHED : POST);
				// Below a platform it goes right up to it, otherwise it ends in a point.
				if (y + 1 == height && wall.empty(at.x(), height, at.z()) && wall.empty(at.x(), height + 1, at.z())) { wall.block(at.x(), height, at.z(), POINT); }
			}
		}
	}

	/** The way in, four blocks wide from the origin to the east, in the line of the wall. */
	public static void gate(Canvas canvas, RandomGenerator dice) {
		Canvas gate = canvas.part(Part.FENCE);
		for (int x = 0; x < 4; x++) {
			for (int z = -2; z <= 3; z++) { gate.aisle(x, z); }
			gate.keep(x, 2, 0);
			gate.footing(x, 0);
		}
		for (int x : new int[] {-1, 4}) {
			gate.footing(x, 0);
			column(gate, x, 0, 4, POST);
			gate.block(x, 4, 0, LASHED);
			gate.attach(x, 5, 0, skull(dice), true);
		}
		for (int x = 0; x < 4; x++) { gate.block(x, 4, 0, BEAM); }
		gate.panel(1, 3, 1, Direction.SOUTH, false, "raider_banner", "design", Integer.toString(dice.nextInt(3)));
		gate.stake(-2, 1);
		gate.stake(5, 1);
		for (double[] at : new double[][] {{2.0D, 4.5D}, {0.5D, 4.5D}, {3.5D, 4.5D}, {2.0D, 3.5D}, {2.0D, 5.5D}}) { gate.front(at[0], at[1]); }
		for (int x = 0; x < 4; x++) { for (int z = -3; z <= 3; z++) { gate.worn(x, z, x == 0 || x == 3 ? 2 : 3); } }
		// Loafing around the way in, and one who really looks.
		gate.spot(0.4D, 0.0D, -0.6D).look(6.0D, 1.2D, 8.0D).posture(CampPosture.STAND).use(SLOUCH, WATCH);
		gate.spot(3.6D, 0.0D, -0.7D).look(-2.0D, 1.2D, 8.0D).posture(CampPosture.STAND).use(SLOUCH, WATCH);
		gate.spot(-1.0D, 0.0D, 2.4D).look(-1.5D, 1.4D, 1.4D).posture(CampPosture.STAND).use(TORMENT, LAUGH, STARE);
		gate.spot(5.0D, 0.0D, 2.4D).look(5.5D, 1.4D, 1.4D).posture(CampPosture.STAND).use(TORMENT, STARE);
	}

	/** A door in the wall for one at a time. The way out is south. */
	public static void postern(Canvas canvas) {
		Canvas wall = canvas.part(Part.FENCE);
		wall.footing(0, 0);
		wall.aisle(0, -1);
		wall.aisle(0, 1);
		wall.door(0, 0, 0, Direction.NORTH, "raider_door");
		wall.block(0, 2, 0, BEAM);
		wall.block(0, 3, 0, POINT);
		wall.worn(0, -1, 2);
	}

	/** Two blocks of wall one can look over, with something to stand on behind them. Out is south. */
	public static void lookoutStep(Canvas canvas, RandomGenerator dice) {
		Canvas wall = canvas.part(Part.FENCE);
		for (int x = 0; x < 2; x++) {
			wall.footing(x, 0);
			wall.block(x, 0, 0, POST);
			wall.block(x, 1, 0, LASHED);
			wall.block(x, 0, -1, slab(dice, false));
			wall.aisle(x, -2);
		}
		wall.spot(1.0D, 0.5D, -0.55D).look(1.0D, 1.6D, 12.0D).posture(CampPosture.STAND).of(0, 0, -1).use(WATCH);
	}

	/**
	 * A tower on five by five blocks. The ladder goes up the middle of its north side in the open, against a trunk, and ends
	 * level with the platform, so that one simply walks on. The banner hangs on the other side.
	 */
	public static void watchtower(Canvas canvas, RandomGenerator dice) {
		Canvas tower = canvas.part(Part.TOWER);
		for (int x = -2; x <= 2; x++) { for (int z = -2; z <= 2; z++) { tower.footing(x, z); } }
		for (int up = 0; up < 7; up++) { tower.keep(0, up, -3); }
		for (int up = 0; up < 7; up++) { tower.keep(0, up, -4); }
		for (int x : new int[] {-2, 2}) {
			for (int z : new int[] {-2, 2}) {
				column(tower, x, z, 4, POST);
				for (int y = 5; y < 8; y++) { tower.block(x, y, z, y == 5 ? LASHED : POST); }
			}
		}
		column(tower, 0, -2, 4, POST);
		for (int x = -2; x <= 2; x++) {
			for (int z = -2; z <= 2; z++) {
				boolean edge = Math.abs(x) == 2 || Math.abs(z) == 2;
				boolean corner = Math.abs(x) == 2 && Math.abs(z) == 2;
				tower.block(x, 4, z, boards(dice));
				if (edge && !corner && !(x == 0 && z == -2)) { tower.block(x, 5, z, RAIL); }
				tower.block(x, 8, z, slab(dice, !edge));
			}
		}
		// Braces below the platform, out of the way of heads and of the wall.
		for (int x : new int[] {-1, 1}) { tower.block(x, 3, -2, BEAM); }
		for (int y = 0; y < 5; y++) { tower.attach(0, y, -3, BlockSpec.of("minecraft:ladder", "facing", "north"), false); }
		tower.panel(-1, 3, 3, Direction.SOUTH, false, "raider_banner", "design", Integer.toString(dice.nextInt(3)));
		for (int up = 5; up < 7; up++) { tower.keep(0, up, -2); }
		BlockPos foot = new BlockPos(0, 0, -4);
		BlockPos rungs = new BlockPos(0, 0, -3);
		BlockPos off = new BlockPos(0, 5, -2);
		double[][] views = {{0.5D, 1.5D, 0.5D, 16.0D}, {1.5D, 0.5D, 16.0D, 0.5D}, {-0.5D, 0.5D, -15.0D, 0.5D}};
		for (double[] at : views) { tower.spot(at[0], 5.0D, at[1]).look(at[2], 4.0D, at[3]).posture(CampPosture.STAND).of(0, 4, -3).up(foot, rungs, 5, off).use(LOOKOUT); }
		for (int z = -5; z <= -3; z++) { tower.worn(0, z, 2); }
	}

	// ---------------------------------------------------------------- living there

	/** The width of a {@link #leanTo} for so many. */
	public static int leanToWidth(int beds) { return 2 * beds + 1; }

	/**
	 * A roof that rises towards the open side, over beds with an aisle beside each. It runs from the origin to the east, with
	 * its back wall at -2 and its front posts at 1.
	 */
	public static void leanTo(Canvas canvas, int beds, RandomGenerator dice) {
		Canvas roof = canvas.part(Part.SHELTER);
		int last = 2 * beds;
		for (int x = 0; x <= last; x++) {
			boolean side = x == 0 || x == last;
			for (int y = 0; y < 3; y++) { roof.block(x, y, -2, side ? POST : boards(dice)); }
			if (side) {
				for (int y = 0; y < 3; y++) { roof.block(x, y, -1, boards(dice)); }
				column(roof, x, 1, 4, POST);
			} else {
				roof.aisle(x, 1);
				roof.worn(x, 1, 2);
			}
			roof.block(x, 3, -2, slab(dice, false));
			roof.block(x, 3, -1, slab(dice, true));
			roof.block(x, 4, 0, slab(dice, false));
			roof.block(x, 4, 1, slab(dice, true));
		}
		for (int bed = 0; bed < beds; bed++) {
			int x = 1 + 2 * bed;
			roof.bed(x, 0, Direction.NORTH, dice.nextInt(3) == 0 ? "canvas_cot" : "burlap_cot");
			roof.spot(x + 0.5D, CotBlock.TOP, 0.0D).look(x + 0.5D, CotBlock.TOP, 6.0D).posture(CampPosture.LIE).of(x, 0, 0).use(SLEEP);
			if (bed + 1 < beds) {
				roof.aisle(x + 1, 0);
				roof.keep(x + 1, 1, -1);
				if (dice.nextBoolean()) { roof.attach(x + 1, 0, -1, BlockSpec.of("discarded_boots"), false); }
			}
		}
		roof.spot(last - 0.5D, 0.0D, 2.4D).look(last - 1.5D, 0.3D, 0.5D).posture(CampPosture.KNEEL).use(SORT);
	}

	/** The fire, a pot over it, and trunks to sit on wherever there is room for them. */
	public static void hearth(Canvas canvas, RandomGenerator dice) {
		Canvas hearth = canvas.part(Part.HEARTH);
		hearth.block(0, 0, 0, BlockSpec.of("minecraft:campfire", "facing", "south", "lit", "true"));
		hearth.fire(0, 0, 0);
		for (int x : new int[] {-1, 1}) {
			hearth.block(x, 0, 0, RAIL);
			hearth.block(x, 1, 0, RAIL);
		}
		for (int x = -1; x <= 1; x++) { hearth.block(x, 2, 0, RAIL); }
		hearth.attach(0, 1, 0, BlockSpec.of("cooking_pot"), true);
		for (int x = -2; x <= 2; x++) { for (int z = -2; z <= 2; z++) { hearth.worn(x, z, Math.abs(x) + Math.abs(z) < 3 ? 3 : 2); } }
		int first = dice.nextInt(4);
		int benches = 0;
		int wanted = 2 + dice.nextInt(2);
		for (int i = 0; i < 4 && benches < wanted; i++) {
			// Two seats at a time, three blocks from the flames, and a step between them and the next thing.
			Canvas side = hearth.at(0, 0, first + i);
			int from = -1 + dice.nextInt(2);
			boolean room = true;
			for (int x = from - 1; x <= from + 2; x++) { room &= side.free(x, 3) && side.free(x, 4) && side.inYard(x, 3); }
			if (!room) { continue; }
			for (int x = from; x < from + 2; x++) {
				side.block(x, 0, 3, BlockSpec.of("log_bench", "axis", "x"));
				side.aisle(x, 2);
				side.spot(x + 0.5D, LogBenchBlock.SEAT, 3.45D).look(0.5D, 0.7D, 0.5D).posture(CampPosture.SEAT).of(x, 0, 3).use(SIT, EAT, SHARPEN);
			}
			benches++;
		}
		if (benches == 0) { throw new Canvas.Conflict("nowhere to sit"); }
		for (int[] at : new int[][] {{-1, -1}, {1, -1}, {-1, 1}, {1, 1}}) {
			hearth.aisle(at[0], at[1]);
			hearth.spot(0.5D + at[0] * 1.45D, 0.0D, 0.5D + at[1] * 1.6D).look(0.5D, 0.7D, 0.5D).of(0, 0, 0).use(WARM, SIT, EAT, LAUGH, DANCE, SHARPEN);
		}
		for (int z : new int[] {-1, 1}) {
			hearth.aisle(0, z);
			hearth.spot(0.5D, 0.0D, 0.5D + z * 1.3D).look(0.5D, 0.3D, 0.5D).posture(CampPosture.SQUAT).of(0, 0, 0).use(TEND_FIRE);
		}
	}

	/** Two crates from the origin to the east, and more on top of them. They are opened from the south. */
	public static void stores(Canvas canvas, RandomGenerator dice) {
		Canvas stores = canvas.part(Part.STORES);
		BlockSpec crate = BlockSpec.of("supply_crate");
		stores.block(0, 0, 0, crate);
		stores.block(1, 0, 0, crate);
		if (dice.nextBoolean()) { stores.block(dice.nextInt(2), 1, 0, crate); }
		for (int x = 0; x < 2; x++) {
			stores.aisle(x, 1);
			stores.worn(x, 1, 2);
			stores.spot(x + 0.5D, 0.0D, 1.45D).look(x + 0.5D, 0.6D, 0.5D).posture(x == 0 ? CampPosture.SQUAT : CampPosture.KNEEL).of(x, 0, 0).use(RUMMAGE, STASH);
		}
	}

	/** The board with the plan of a house, from the origin to the east. */
	public static void tallyBoard(Canvas canvas) {
		Canvas board = canvas.part(Part.BOARD);
		board.panel(0, 0, 0, Direction.SOUTH, true, "tally_board");
		for (int x = 0; x < 2; x++) {
			for (int z = 1; z < 3; z++) {
				board.aisle(x, z);
				board.worn(x, z, 2);
			}
		}
		board.spot(1.35D, 0.0D, 1.4D).look(1.45D, 1.3D, 0.5D).posture(CampPosture.STAND).of(0, 0, 0).use(PLAN, MARK);
		board.spot(0.3D, 0.0D, 2.4D).look(1.0D, 1.2D, 0.5D).of(0, 0, 0).use(LISTEN, STARE);
		board.spot(1.9D, 0.0D, 2.6D).look(1.0D, 1.2D, 0.5D).of(0, 0, 0).use(LISTEN);
	}

	/** Two charred beams and what is left of a few people. */
	public static void greatCross(Canvas canvas, RandomGenerator dice) {
		Canvas cross = canvas.part(Part.CROSS);
		column(cross, 0, 0, 7, CHARRED);
		for (int x : new int[] {-2, -1, 1, 2}) { cross.block(x, 5, 0, BlockSpec.of("charred_log", "axis", "x")); }
		cross.attach(0, 7, 0, skull(dice), true);
		for (int x : new int[] {-2, 2}) {
			cross.attach(x, 6, 0, skull(dice), true);
			int links = 1 + dice.nextInt(2);
			for (int down = 1; down <= links; down++) { cross.attach(x, 5 - down, 0, BlockSpec.of("minecraft:chain", "axis", "y"), true); }
		}
		for (int x = -1; x <= 1; x++) { cross.aisle(x, 1); }
		for (int x = -1; x <= 1; x++) { for (int z = 1; z <= 2; z++) { cross.worn(x, z, 1); } }
		for (double x : new double[] {-0.6D, 1.5D}) { cross.spot(x, 0.0D, 2.2D).look(0.5D, 5.5D, 0.5D).posture(CampPosture.KNEEL).of(0, 0, 0).use(WORSHIP); }
		cross.spot(0.5D, 0.0D, 1.6D).look(0.5D, 6.5D, 0.5D).posture(CampPosture.STAND).of(0, 0, 0).use(WORSHIP, TORMENT, STARE);
	}

	// ---------------------------------------------------------------- the ground, and nothing in particular

	/** Trodden from here to there, two blocks wide. */
	public static void path(Canvas canvas, int x0, int z0, int x1, int z1) {
		int steps = Math.max(1, 2 * Math.max(Math.abs(x1 - x0), Math.abs(z1 - z0)));
		for (int i = 0; i <= steps; i++) {
			int x = Math.round(x0 + (x1 - x0) * (float) i / steps);
			int z = Math.round(z0 + (z1 - z0) * (float) i / steps);
			canvas.worn(x, z, 2);
			canvas.worn(x + 1, z, 2);
		}
	}

	/** Something to scratch, kick or lean on all along the wall, and the way round it. Comes last. */
	public static void alongTheWall(Canvas canvas, Plot plot, RandomGenerator dice) {
		Canvas wall = canvas.part(Part.FENCE);
		int next = 2;
		for (Column at : plot.cells()) {
			if (!wall.free(at.x(), at.z())) { continue; }
			for (Direction side : List.of(Direction.NORTH, Direction.WEST, Direction.SOUTH, Direction.EAST)) {
				int ox = side.getOffsetX();
				int oz = side.getOffsetZ();
				if (plot.has(at.x() + ox, at.z() + oz) || wall.open(at.x() + ox, at.z() + oz)) { continue; }
				if (--next > 0) { break; }
				next = 3 + dice.nextInt(3);
				double x = at.x() + 0.5D;
				double z = at.z() + 0.5D;
				if (dice.nextBoolean()) { wall.spot(x + 0.1D * ox, 0.0D, z + 0.1D * oz).look(x + ox, 1.2D, z + oz).posture(CampPosture.STAND).of(at.x() + ox, 0, at.z() + oz).use(CARVE, KICK); }
				else { wall.spot(x, 0.0D, z).look(x - 3 * ox + dice.nextInt(5) - 2, 1.0D, z - 3 * oz + dice.nextInt(5) - 2).anywhere().use(SLOUCH, STARE); }
				break;
			}
		}
		round(wall, plot);
	}

	/** In eight directions as far out as there is room on all sides. */
	private static void round(Canvas canvas, Plot plot) {
		double x = plot.cells().stream().mapToDouble(at -> at.x() + 0.5D).average().orElse(0.0D);
		double z = plot.cells().stream().mapToDouble(at -> at.z() + 0.5D).average().orElse(0.0D);
		for (int i = 0; i < 8; i++) {
			double angle = i * Math.PI / 4.0D;
			for (double out = 24.0D; out > 3.0D; out -= 0.5D) {
				int px = (int) Math.floor(x + Math.cos(angle) * out);
				int pz = (int) Math.floor(z + Math.sin(angle) * out);
				if (!plot.has(px, pz) || !canvas.open(px, pz)) { continue; }
				boolean room = true;
				for (Direction side : Direction.Type.HORIZONTAL) { room &= plot.has(px + side.getOffsetX(), pz + side.getOffsetZ()) && canvas.open(px + side.getOffsetX(), pz + side.getOffsetZ()); }
				if (!room) { continue; }
				canvas.patrol(px + 0.5D, pz + 0.5D);
				break;
			}
		}
	}
}
