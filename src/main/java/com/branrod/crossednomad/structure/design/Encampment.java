package com.branrod.crossednomad.structure.design;

import java.util.random.RandomGenerator;

import com.branrod.crossednomad.structure.Canvas;
import com.branrod.crossednomad.structure.EncampmentComponents;
import com.branrod.crossednomad.structure.Plot;
import com.branrod.crossednomad.structure.StructureDefinition;

import net.minecraft.util.math.Vec3d;

/**
 * Where a band without anybody who plans stops for a few days. There is no wall and no gate and nothing is lined up: a
 * fire, and everything else wherever somebody dropped it. One class for two kinds that differ only in how much of it there
 * is and how close together.
 */
public final class Encampment implements StructureDefinition {
	/** @param reach how far out the ground is touched; a small camp fits where a large one does not */
	private record Density(int reach, int trunks, int beds, int moreBeds, int heaps, int crates, int scraps, int moreScraps, int stakes, double near, double far, double rim, int apart, boolean coldFire) {
	}

	/** Few of them, far apart, each on their own. */
	public static final String SCATTERED = "encampment_scattered";
	/** Too many of them on top of each other. */
	public static final String PACK = "encampment_pack";

	private final String id;
	private final Density density;

	private Encampment(String id, Density density) {
		this.id = id;
		this.density = density;
	}

	public static Encampment scattered() { return new Encampment(SCATTERED, new Density(13, 1, 2, 2, 1, 1, 1, 2, 1, 5.5D, 8.5D, 9.0D, 2, false)); }
	public static Encampment pack() { return new Encampment(PACK, new Density(13, 2, 5, 2, 2, 1, 3, 2, 2, 4.5D, 7.5D, 9.0D, 1, true)); }

	@Override
	public String id() { return this.id; }

	@Override
	public int reach() { return this.density.reach(); }

	/** On the way in from the south, which is always kept open. */
	@Override
	public Vec3d heap() { return new Vec3d(0.5D, 0.0D, 6.5D); }

	/** Something that draws itself, looking south. */
	private interface Thing { void draw(Canvas canvas); }

	@Override
	public void draw(Canvas canvas, RandomGenerator dice) {
		Density all = this.density;
		Plot plot = new Plot();
		int fireX = -1 + dice.nextInt(3);
		int fireZ = -1 + dice.nextInt(3);
		blot(plot, fireX, fireZ, 4, dice);
		plot.level(canvas);
		// Open to the south and to at least one more side, and trodden there.
		int[] ways = {0, 1 + dice.nextInt(3), dice.nextInt(4)};
		int[] ends = new int[ways.length];
		for (int i = 0; i < ways.length; i++) { ends[i] = wayOut(canvas, plot, fireX, fireZ, ways[i], dice); }
		EncampmentComponents.fire(canvas.at(fireX, fireZ, dice.nextInt(4)), all.trunks() + dice.nextInt(2), dice);

		int beds = all.beds() + dice.nextInt(all.moreBeds() + 1);
		int roofs = all.coldFire() ? 2 + dice.nextInt(2) : 1 + dice.nextInt(2);
		for (int i = 0; i < beds; i++) {
			if (i < roofs) {
				int kind = dice.nextInt(3);
				boolean placed = place(canvas, plot, fireX, fireZ, all.near(), all.far(), new int[] {0, -2, 2, 0}, all.apart(), false, dice, at -> {
					switch (kind) {
						case 0 -> EncampmentComponents.scrapRoof(at, dice);
						case 1 -> EncampmentComponents.hovel(at, dice);
						default -> EncampmentComponents.windbreak(at, dice);
					}
				});
				if (!placed) { throw EncampmentComponents.noRoom("no room to sleep"); }
			} else {
				place(canvas, plot, fireX, fireZ, all.near() - 0.5D, all.far() + 1.0D, new int[] {-1, -1, 1, 0}, all.apart() - 1, false, dice, at -> EncampmentComponents.bedding(at, dice));
			}
		}
		for (int i = 0; i < all.crates(); i++) { place(canvas, plot, fireX, fireZ, 3.5D, all.far(), new int[] {-1, 0, 1, 0}, 1, false, dice, at -> EncampmentComponents.crate(at, dice)); }
		for (int i = 0; i < all.heaps(); i++) { place(canvas, plot, fireX, fireZ, all.near(), all.far() + 0.5D, new int[] {0, -1, 2, 0}, 1, false, dice, at -> EncampmentComponents.heap(at, dice)); }
		if (all.coldFire()) { place(canvas, plot, fireX, fireZ, 5.0D, all.far() + 1.0D, new int[] {0, 0, 2, 2}, 0, false, dice, at -> EncampmentComponents.coldFire(at, dice)); }
		int scraps = all.scraps() + dice.nextInt(all.moreScraps() + 1);
		for (int i = 0; i < scraps; i++) {
			int length = 2 + dice.nextInt(4);
			boolean placed = place(canvas, plot, fireX, fireZ, all.rim() - 1.0D, all.rim() + 1.0D, new int[] {0, -1, length - 1, 0}, 1, true, dice, at -> EncampmentComponents.barricade(at, length, dice));
			if (!placed && i == 0) { throw EncampmentComponents.noRoom("no room for a barricade"); }
		}
		for (int i = 0; i < all.stakes(); i++) { place(canvas, plot, fireX, fireZ, all.rim() - 1.0D, all.rim() + 0.5D, new int[] {0, -1, 0, 0}, 0, true, dice, at -> EncampmentComponents.stake(at, dice)); }
		plot.level(canvas);
		for (int i = 0; i < ways.length; i++) { front(canvas, plot, ends[i], ways[i]); }
	}

	/** A patch of trampled ground without any straight edge. */
	private static void blot(Plot plot, int x, int z, int wide, RandomGenerator dice) {
		double phase = dice.nextDouble() * Math.PI * 2.0D;
		for (int dx = -wide - 1; dx <= wide + 1; dx++) {
			for (int dz = -wide - 1; dz <= wide + 1; dz++) {
				double angle = Math.atan2(dz, dx);
				if (Math.hypot(dx, dz) <= wide + 0.3D + 0.8D * Math.sin(3.0D * angle + phase)) { plot.add(x + dx, z + dz, x + dx, z + dz); }
			}
		}
	}

	/**
	 * Trodden from the fire out into the land, with nothing in the way. South is where the plan says the way in is.
	 *
	 * @return how far to the side it ends, seen from there
	 */
	private static int wayOut(Canvas canvas, Plot plot, int fireX, int fireZ, int quarter, RandomGenerator dice) {
		Canvas out = canvas.at(0, 0, quarter);
		// As far to either side as the fire is, seen from there.
		int from = switch (quarter) { case 1 -> fireZ; case 2 -> -fireX; case 3 -> -fireZ; default -> fireX; };
		int end = quarter == 0 ? 0 : -2 + dice.nextInt(4);
		for (int z = 3; z <= 10; z++) {
			int x = Math.round(from + (end - from) * (z - 3) / 7.0F);
			for (int side = 0; side < 2; side++) {
				if (z > 3) { out.aisle(x + side, z); }
				out.worn(x + side, z, side == 0 ? 3 : 2);
				if (z < 9) { level(plot, x + side, z, quarter); }
			}
		}
		return end;
	}

	/** Far enough out that whoever has got there has left, whatever lies beside the way: until then everybody is sent there. */
	private static void front(Canvas canvas, Plot plot, int end, int quarter) {
		for (double x : new double[] {0.5D, 1.5D, -0.5D}) {
			double z = 11.5D;
			while (near(plot, end + x, z, quarter)) { z++; }
			canvas.at(0, 0, quarter).front(end + x, z);
		}
	}

	private static boolean near(Plot plot, double x, double z, int quarter) {
		for (int dx = -4; dx <= 4; dx++) {
			for (int dz = -4; dz <= 4; dz++) {
				int[] at = turn((int) Math.floor(x) + dx, (int) Math.floor(z) + dz, quarter);
				if (Math.hypot(dx, dz) < 4.2D && plot.has(at[0], at[1])) { return true; }
			}
		}
		return false;
	}

	private static int[] turn(int x, int z, int quarter) {
		return switch (quarter & 3) {
			case 1 -> new int[] {-z, x};
			case 2 -> new int[] {-x, -z};
			case 3 -> new int[] {z, -x};
			default -> new int[] {x, z};
		};
	}

	private static void level(Plot plot, int x, int z, int quarter) {
		int[] at = turn(x, z, quarter);
		plot.add(at[0], at[1], at[0], at[1]);
	}

	/**
	 * Somewhere between these distances from the fire where there is room for it, or nowhere. Mostly it looks at the fire, but
	 * nobody has measured anything.
	 *
	 * @param box   the ground it takes up, as if it stood at the origin and looked south: west, north, east, south
	 * @param apart how much room is left around it
	 * @param away  whether it looks away from the fire instead
	 */
	private boolean place(Canvas canvas, Plot plot, int fireX, int fireZ, double near, double far, int[] box, int apart, boolean away, RandomGenerator dice, Thing thing) {
		for (int attempt = 0; attempt < 60; attempt++) {
			double angle = dice.nextDouble() * Math.PI * 2.0D;
			double out = near + (far - near) * dice.nextDouble();
			double toX = Math.cos(angle);
			double toZ = Math.sin(angle);
			// South of the thing points at the fire if it stands to the north of it, and so on.
			int quarter = Math.abs(toZ) >= Math.abs(toX) ? toZ < 0.0D ? 0 : 2 : toX > 0.0D ? 1 : 3;
			if (away) { quarter += 2; } else if (dice.nextInt(5) == 0) { quarter += dice.nextBoolean() ? 1 : 3; }
			int[] middle = turn((box[0] + box[2]) / 2, (box[1] + box[3]) / 2, quarter);
			int x = fireX + (int) Math.round(toX * out) - middle[0];
			int z = fireZ + (int) Math.round(toZ * out) - middle[1];
			Canvas at = canvas.at(x, z, quarter);
			boolean room = true;
			for (int bx = box[0] - apart; bx <= box[2] + apart && room; bx++) {
				for (int bz = box[1] - apart; bz <= box[3] + Math.max(1, apart) && room; bz++) {
					int[] cell = turn(bx, bz, quarter);
					boolean own = bx >= box[0] && bx <= box[2] && bz >= box[1] && bz <= box[3];
					// The trodden ways may run right past it, but not through it.
					room = (own ? at.free(bx, bz) : at.open(bx, bz) && at.empty(bx, 0, bz)) && Math.hypot(x + cell[0], z + cell[1]) <= this.density.reach() - 1.5D;
				}
			}
			if (!room) { continue; }
			thing.draw(at);
			for (int bx = box[0] - 1; bx <= box[2] + 1; bx++) {
				for (int bz = box[1] - 1; bz <= box[3] + 1; bz++) {
					boolean corner = (bx < box[0] || bx > box[2]) && (bz < box[1] || bz > box[3]);
					if (!corner || dice.nextInt(3) == 0) { level(plot, x + turn(bx, bz, quarter)[0], z + turn(bx, bz, quarter)[1], 0); }
				}
			}
			track(canvas, plot, x + middle[0], z + middle[1], fireX, fireZ, dice);
			return true;
		}
		return false;
	}

	/** Their way to the fire: one block wide, and here and there two. */
	private static void track(Canvas canvas, Plot plot, int x0, int z0, int x1, int z1, RandomGenerator dice) {
		int steps = Math.max(1, 2 * Math.max(Math.abs(x1 - x0), Math.abs(z1 - z0)));
		for (int i = 0; i <= steps; i++) {
			int x = Math.round(x0 + (x1 - x0) * (float) i / steps);
			int z = Math.round(z0 + (z1 - z0) * (float) i / steps);
			plot.add(x, z, x + 1, z + dice.nextInt(2));
			canvas.worn(x, z, 2);
		}
	}
}
