package com.branrod.crossednomad.structure;

import java.util.random.RandomGenerator;

import com.branrod.crossednomad.camp.CampPlan.Part;
import com.branrod.crossednomad.camp.CampPosture;
import com.branrod.crossednomad.structure.block.CotBlock;
import com.branrod.crossednomad.structure.block.LogBenchBlock;

import net.minecraft.util.math.Direction;

import static com.branrod.crossednomad.camp.CampActivity.*;

/**
 * What people put up who mean to be gone again in a few days, out of whatever lay about. Like {@link Components}, each one
 * draws itself around the origin of its canvas and looks south. Nothing here is whole: walls have holes, roofs lack a
 * corner, and what was dragged here lies where it was dropped.
 */
public final class EncampmentComponents {
	private static final BlockSpec POST = BlockSpec.of("raider_log", "axis", "y");
	private static final BlockSpec LYING = BlockSpec.of("raider_log", "axis", "x");
	private static final BlockSpec POINT = BlockSpec.of("palisade_point");
	private static final BlockSpec RAIL = BlockSpec.of("raider_fence");
	private static final BlockSpec BOOTS = BlockSpec.of("discarded_boots");
	private static final String[] COLOURS = {"weathered", "weathered", "weathered", "grey", "grey", "red", "blue"};
	private static final String[] RAGS = {"brown", "brown", "gray", "light_gray", "green"};
	/** The top of a rag on the ground. */
	private static final double RAG = 0.0625D;

	private EncampmentComponents() {
	}

	/** This drawing does not work out; the next one may. */
	public static Canvas.Conflict noRoom(String what) { return new Canvas.Conflict(what); }

	private static BlockSpec boards(RandomGenerator dice) { return BlockSpec.of(COLOURS[dice.nextInt(COLOURS.length)] + "_boards"); }
	private static BlockSpec slab(RandomGenerator dice, boolean upper) { return BlockSpec.of(COLOURS[dice.nextInt(COLOURS.length)] + "_board_slab", "type", upper ? "top" : "bottom"); }
	private static BlockSpec rag(RandomGenerator dice) { return BlockSpec.of("minecraft:" + RAGS[dice.nextInt(RAGS.length)] + "_carpet"); }
	private static BlockSpec skull(RandomGenerator dice) { return BlockSpec.of("minecraft:skeleton_skull", "rotation", Integer.toString(dice.nextInt(16))); }
	private static void column(Canvas canvas, int x, int z, int height, BlockSpec spec) { for (int y = 0; y < height; y++) { canvas.block(x, y, z, spec); } }

	// ---------------------------------------------------------------- the fire

	/** A fire on the bare ground, sometimes with a pot on a single crooked stick, and a trunk or two rolled up to it. Needs four blocks around it. */
	public static void fire(Canvas canvas, int trunks, RandomGenerator dice) {
		Canvas fire = canvas.part(Part.HEARTH);
		fire.block(0, 0, 0, BlockSpec.of("minecraft:campfire", "facing", "south", "lit", "true"));
		fire.fire(0, 0, 0);
		boolean pot = dice.nextBoolean();
		if (pot) {
			column(fire, -1, 0, 3, RAIL);
			fire.block(0, 2, 0, RAIL);
			fire.attach(0, 1, 0, BlockSpec.of("cooking_pot"), true);
		}
		for (int x = -2; x <= 2; x++) { for (int z = -2; z <= 2; z++) { fire.worn(x, z, Math.abs(x) + Math.abs(z) < 3 ? 3 : 2); } }
		int first = dice.nextInt(4);
		for (int i = 0; i < trunks; i++) {
			Canvas side = fire.at(0, 0, first + i);
			int from = -2 + dice.nextInt(3);
			int seats = 1 + dice.nextInt(2);
			for (int x = from; x < from + seats; x++) {
				side.block(x, 0, 3, BlockSpec.of("log_bench", "axis", "x"));
				side.aisle(x, 2);
				side.spot(x + 0.5D, LogBenchBlock.SEAT, 3.45D).look(0.5D, 0.7D, 0.5D).posture(CampPosture.SEAT).of(x, 0, 3).use(SIT, EAT);
			}
		}
		for (int[] at : new int[][] {{-1, -1}, {1, -1}, {-1, 1}, {1, 1}}) {
			fire.aisle(at[0], at[1]);
			fire.spot(0.5D + at[0] * 1.45D, 0.0D, 0.5D + at[1] * 1.6D).look(0.5D, 0.7D, 0.5D).of(0, 0, 0).use(WARM, SIT, EAT, LAUGH, DANCE);
		}
		for (int z : new int[] {-1, 1}) {
			fire.aisle(0, z);
			fire.spot(0.5D, 0.0D, 0.5D + z * 1.3D).look(0.5D, 0.3D, 0.5D).posture(CampPosture.SQUAT).of(0, 0, 0).use(TEND_FIRE);
		}
	}

	/** Where the first ones here had their fire. Nobody lights it again, but one can still sit around it. Three by three. */
	public static void coldFire(Canvas canvas, RandomGenerator dice) {
		Canvas fire = canvas.part(Part.HEARTH);
		fire.block(1, 0, 1, BlockSpec.of("minecraft:campfire", "facing", "south", "lit", "false"));
		for (int x = 0; x < 3; x++) { for (int z = 0; z < 3; z++) { fire.worn(x, z, 3); } }
		fire.spot(1.5D, 0.0D, 2.6D).look(1.5D, 0.4D, 1.5D).of(1, 0, 1).use(SIT, EAT, STARE);
		fire.spot(dice.nextBoolean() ? 0.3D : 2.7D, 0.0D, 1.5D).look(1.5D, 0.4D, 1.5D).of(1, 0, 1).use(SIT, EAT, KICK);
	}

	// ---------------------------------------------------------------- somewhere to sleep

	/** A few boards on three posts. The fourth corner was never there, nor the side next to it. Three wide, from -2 to 0. */
	public static void scrapRoof(Canvas canvas, RandomGenerator dice) {
		Canvas roof = canvas.part(Part.SHELTER);
		for (int x : new int[] {0, 2}) { column(roof, x, -2, 3, POST); }
		column(roof, 0, 0, 3, dice.nextBoolean() ? POST : RAIL);
		// The back is as high as the boards lasted, the west side hardly there.
		int back = 1 + dice.nextInt(3);
		for (int y = 0; y < back; y++) { roof.block(1, y, -2, boards(dice)); }
		if (dice.nextBoolean()) { roof.block(0, 0, -1, boards(dice)); }
		for (int x = 0; x < 3; x++) {
			roof.block(x, 3, -2, slab(dice, false));
			roof.block(x, 3, -1, slab(dice, false));
		}
		roof.block(0, 3, 0, slab(dice, true));
		if (dice.nextBoolean()) { roof.block(1, 3, 0, slab(dice, true)); }
		cot(roof, 1, dice);
		roof.aisle(2, -1);
		roof.aisle(2, 0);
		roof.worn(2, 0, 2);
		roof.worn(1, 1, 2);
	}

	/** Low, dark and just long enough to lie in: rags and boards over two walls, open in front. Three wide, from -2 to 0. */
	public static void hovel(Canvas canvas, RandomGenerator dice) {
		Canvas hovel = canvas.part(Part.SHELTER);
		BlockSpec cloth = BlockSpec.of("minecraft:" + RAGS[dice.nextInt(RAGS.length)] + "_wool");
		int torn = dice.nextInt(2) * 2;
		for (int x : new int[] {0, 2}) {
			for (int z = -2; z <= 0; z++) {
				boolean hole = x == torn && z == 0;
				for (int y = 0; y < 2; y++) { if (!(hole && y == 1)) { hovel.block(x, y, z, z == 0 && !hole ? POST : dice.nextInt(3) == 0 ? boards(dice) : cloth); } }
				if (!hole) { hovel.block(x, 2, z, slab(dice, false)); }
			}
		}
		for (int y = 0; y < 2; y++) { hovel.block(1, y, -2, y == 0 ? boards(dice) : cloth); }
		for (int z = -2; z <= 0; z++) { hovel.block(1, 2, z, slab(dice, true)); }
		rags(hovel, 1, dice);
		hovel.aisle(1, 1);
		hovel.worn(1, 1, 2);
	}

	/** A cot that somebody dragged this far, behind a bit of wall against the wind. Three wide, from -2 to 0. */
	public static void windbreak(Canvas canvas, RandomGenerator dice) {
		Canvas wall = canvas.part(Part.SHELTER);
		for (int x = 0; x < 3; x++) {
			int high = 1 + dice.nextInt(2);
			for (int y = 0; y < high; y++) { wall.block(x, y, -2, x == 1 ? boards(dice) : y == 0 ? LYING : boards(dice)); }
		}
		int side = dice.nextInt(2) * 2;
		wall.block(side, 0, -1, dice.nextBoolean() ? RAIL : boards(dice));
		cot(wall, 1, dice);
		if (dice.nextBoolean()) { wall.attach(2 - side, 0, 0, BOOTS, false); }
	}

	/** Rags on the bare ground, no roof, no wall. One wide, from -1 to 0. */
	public static void bedding(Canvas canvas, RandomGenerator dice) {
		Canvas ground = canvas.part(Part.SHELTER);
		rags(ground, 0, dice);
		if (dice.nextInt(3) > 0) { ground.attach(dice.nextBoolean() ? 1 : -1, 0, -1, dice.nextInt(3) == 0 ? skull(dice) : BOOTS, false); }
		for (int x = -1; x <= 1; x++) { ground.worn(x, 0, 1); }
	}

	private static void cot(Canvas canvas, int x, RandomGenerator dice) {
		canvas.bed(x, 0, Direction.NORTH, dice.nextInt(3) == 0 ? "canvas_cot" : "burlap_cot");
		canvas.aisle(x, 1);
		canvas.spot(x + 0.5D, CotBlock.TOP, 0.0D).look(x + 0.5D, CotBlock.TOP, 6.0D).posture(CampPosture.LIE).of(x, 0, 0).use(SLEEP);
	}

	private static void rags(Canvas canvas, int x, RandomGenerator dice) {
		for (int z = -1; z <= 0; z++) { canvas.attach(x, 0, z, rag(dice), false); }
		canvas.spot(x + 0.5D, RAG, 0.0D).look(x + 0.5D, RAG, 6.0D).posture(CampPosture.LIE).of(x, 0, 0).use(SLEEP);
	}

	// ---------------------------------------------------------------- what they have

	/** One crate, if that. Opened from the south and from one side. */
	public static void crate(Canvas canvas, RandomGenerator dice) {
		Canvas stores = canvas.part(Part.STORES);
		stores.block(0, 0, 0, BlockSpec.of("supply_crate"));
		stores.aisle(0, 1);
		stores.worn(0, 1, 2);
		stores.spot(0.5D, 0.0D, 1.45D).look(0.5D, 0.6D, 0.5D).posture(CampPosture.SQUAT).of(0, 0, 0).use(RUMMAGE, STASH);
		int side = dice.nextBoolean() ? 1 : -1;
		stores.aisle(side, 0);
		stores.spot(0.5D + side * 0.95D, 0.0D, 0.5D).look(0.5D, 0.6D, 0.5D).posture(CampPosture.KNEEL).of(0, 0, 0).use(RUMMAGE, STASH);
	}

	/** Whatever they dragged here from wherever they were last, dropped in a heap. Three by two, from -1 to 0. */
	public static void heap(Canvas canvas, RandomGenerator dice) {
		Canvas heap = canvas.part(Part.STORES);
		heap.block(1, 0, -1, dice.nextBoolean() ? LYING : boards(dice));
		heap.block(1, 1, -1, dice.nextInt(3) == 0 ? BlockSpec.of("minecraft:hay_block", "axis", "x") : dice.nextBoolean() ? LYING : slab(dice, false));
		int side = dice.nextInt(2) * 2;
		heap.block(side, 0, -1, switch (dice.nextInt(4)) {
			case 0 -> BlockSpec.of("minecraft:hay_block", "axis", "z");
			case 1 -> BlockSpec.of("minecraft:bone_block", "axis", "x");
			case 2 -> LYING;
			default -> boards(dice);
		});
		if (dice.nextBoolean()) { heap.attach(2 - side, 0, -1, dice.nextBoolean() ? BOOTS : skull(dice), false); }
		heap.block(1, 0, 0, slab(dice, false));
		if (dice.nextBoolean()) { heap.attach(side, 0, 0, BOOTS, false); }
		for (int x = 0; x < 3; x++) { heap.worn(x, 1, 2); }
		heap.aisle(1, 1);
		heap.spot(1.5D, 0.0D, 1.5D).look(1.5D, 0.3D, 0.0D).posture(CampPosture.KNEEL).of(1, 0, -1).use(SORT, RUMMAGE);
		heap.spot(side == 0 ? 2.6D : 0.4D, 0.0D, 1.5D).look(1.5D, 0.4D, 0.0D).of(1, 0, -1).use(SORT, KICK);
	}

	// ---------------------------------------------------------------- against the world

	/**
	 * A stretch of barricade from the origin to the east that nobody finished: posts, boards, a trunk that was only rolled
	 * there, and gaps one can walk through. Out is south. Never shuts anything in, because it is never more than one stretch.
	 */
	public static void barricade(Canvas canvas, int length, RandomGenerator dice) {
		Canvas wall = canvas.part(Part.FENCE);
		boolean gap = false;
		for (int x = 0; x < length; x++) {
			wall.footing(x, 0);
			gap = !gap && x > 0 && x + 1 < length && dice.nextInt(4) == 0;
			if (gap) {
				wall.worn(x, 0, 2);
				continue;
			}
			switch (dice.nextInt(6)) {
				case 0, 1, 2 -> {
					int high = 1 + dice.nextInt(3);
					column(wall, x, 0, high, POST);
					if (dice.nextInt(3) > 0) { wall.block(x, high, 0, POINT); }
				}
				case 3 -> column(wall, x, 0, 1 + dice.nextInt(2), RAIL);
				case 4 -> column(wall, x, 0, 1 + dice.nextInt(2), boards(dice));
				default -> wall.block(x, 0, 0, LYING);
			}
		}
		// The ends are always there, so there is something to lean on.
		wall.spot(0.5D, 0.0D, -0.55D).look(0.5D, 1.0D, 0.5D).posture(CampPosture.STAND).of(0, 0, 0).use(KICK, CARVE);
		wall.spot(length - 0.5D, 0.0D, -0.6D).look(length + 2.0D - dice.nextInt(6), 1.2D, dice.nextBoolean() ? 7.0D : -6.0D).posture(CampPosture.STAND).of(length - 1, 0, 0).use(SLOUCH, STARE);
	}

	/** Somebody who did not want to share. Outside, so that everybody sees it. */
	public static void stake(Canvas canvas) {
		Canvas ground = canvas.part(Part.FENCE);
		ground.stake(0, 0);
		ground.footing(0, 0);
		ground.spot(0.5D, 0.0D, -0.7D).look(0.5D, 1.4D, 0.5D).posture(CampPosture.STAND).use(TORMENT, LAUGH, STARE);
	}
}
