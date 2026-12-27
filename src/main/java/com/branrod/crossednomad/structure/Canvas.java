package com.branrod.crossednomad.structure;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.branrod.crossednomad.camp.CampActivity;
import com.branrod.crossednomad.camp.CampPlan.Column;
import com.branrod.crossednomad.camp.CampPlan.Part;
import com.branrod.crossednomad.camp.CampPosture;

import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;

/**
 * Where a structure is drawn. Every component gets a canvas of its own, moved and turned to where it belongs, and draws as
 * if it stood at the origin and looked south. Drawing over something else is an error, not a matter of who comes last.
 */
public final class Canvas {
	/** Two things in one place, or something where people have to get through. */
	public static final class Conflict extends RuntimeException {
		public Conflict(String message) { super(message, null, false, false); }
	}

	/** All that is drawn, shared by all canvases of one structure. */
	static final class Sheet {
		final Map<BlockPos, StructurePiece> cells = new LinkedHashMap<>();
		final List<StructurePiece> pieces = new ArrayList<>();
		final Set<BlockPos> clear = new HashSet<>();
		final List<ActivitySpot> spots = new ArrayList<>();
		/** The ground inside, and with the walls around it. */
		final Set<Column> yard = new LinkedHashSet<>();
		final Set<Column> footprint = new LinkedHashSet<>();
		final Map<Column, Integer> worn = new HashMap<>();
		final List<Column> screen = new ArrayList<>();
		final List<Column> stakes = new ArrayList<>();
		final List<Vec3d> fronts = new ArrayList<>();
		final List<Vec3d> patrol = new ArrayList<>();
		BlockPos fire;
		Blueprint.Sign sign;
		/** The yard within the yard, and the way there. */
		final Set<Column> core = new HashSet<>();
		final List<Vec3d> ways = new ArrayList<>();
	}

	final Sheet sheet;
	private final int dx;
	private final int dz;
	private final int quarters;
	private final boolean mirrored;
	private final Part part;

	Canvas(boolean mirrored) { this(new Sheet(), 0, 0, 0, mirrored, Part.FENCE); }

	private Canvas(Sheet sheet, int dx, int dz, int quarters, boolean mirrored, Part part) {
		this.sheet = sheet;
		this.dx = dx;
		this.dz = dz;
		this.quarters = quarters & 3;
		this.mirrored = mirrored;
		this.part = part;
	}

	/** A canvas whose origin lies in that column, with its south turned clockwise by so many quarters. */
	public Canvas at(int x, int z, int quarters) {
		int[] turned = turn(x, z);
		return new Canvas(this.sheet, this.dx + turned[0], this.dz + turned[1], this.quarters + quarters, this.mirrored, this.part);
	}

	/** The same one, drawing something that belongs to this part of the camp. */
	public Canvas part(Part part) { return new Canvas(this.sheet, this.dx, this.dz, this.quarters, this.mirrored, part); }

	// ---------------------------------------------------------------- from here to the plan

	private int[] turn(int x, int z) {
		return switch (this.quarters) {
			case 1 -> new int[] {-z, x};
			case 2 -> new int[] {-x, -z};
			case 3 -> new int[] {z, -x};
			default -> new int[] {x, z};
		};
	}

	public BlockPos cell(int x, int y, int z) {
		int[] turned = turn(x, z);
		int px = this.dx + turned[0];
		return new BlockPos(this.mirrored ? -px - 1 : px, y, this.dz + turned[1]);
	}

	private Column column(int x, int z) {
		BlockPos at = cell(x, 0, z);
		return new Column(at.getX(), at.getZ());
	}

	/** Turned about the middle of the block at the origin, like {@link #cell}. */
	Vec3d point(double x, double y, double z) {
		double ax = x - 0.5D;
		double az = z - 0.5D;
		double bx = switch (this.quarters) { case 1 -> -az; case 2 -> -ax; case 3 -> az; default -> ax; };
		double bz = switch (this.quarters) { case 1 -> ax; case 2 -> -az; case 3 -> -ax; default -> az; };
		double px = this.dx + bx + 0.5D;
		return new Vec3d(this.mirrored ? -px : px, y, this.dz + bz + 0.5D);
	}

	private Direction direction(Direction local) {
		Direction turned = local;
		for (int i = 0; i < this.quarters; i++) { turned = turned.rotateYClockwise(); }
		return this.mirrored && turned.getAxis() == Direction.Axis.X ? turned.getOpposite() : turned;
	}

	// ---------------------------------------------------------------- blocks

	/** One block of the structure itself. */
	public void block(int x, int y, int z, BlockSpec spec) { put(List.of(cell(x, y, z)), List.of(spec.turn(this.quarters, this.mirrored)), false, true); }

	/** Something that hangs on, or lies on, something else. */
	public void attach(int x, int y, int z, BlockSpec spec, boolean solid) { put(List.of(cell(x, y, z)), List.of(spec.turn(this.quarters, this.mirrored)), true, solid); }

	/** A bed whose head lies in that direction from its foot. */
	public void bed(int x, int z, Direction head, String id) { bed(x, 0, z, head, id); }

	/** The same on a raised floor. */
	public void bed(int x, int y, int z, Direction head, String id) {
		String facing = head.asString();
		put(List.of(cell(x + head.getOffsetX(), y, z + head.getOffsetZ()), cell(x, y, z)), List.of(BlockSpec.of(id, "facing", facing, "part", "head").turn(this.quarters, this.mirrored),
				BlockSpec.of(id, "facing", facing, "part", "foot").turn(this.quarters, this.mirrored)), false, true);
	}

	/** A closed door that is entered in this direction. */
	public void door(int x, int y, int z, Direction in, String id) {
		String facing = in.asString();
		put(List.of(cell(x, y, z), cell(x, y + 1, z)), List.of(BlockSpec.of(id, "facing", facing, "half", "lower").turn(this.quarters, this.mirrored),
				BlockSpec.of(id, "facing", facing, "half", "upper").turn(this.quarters, this.mirrored)), true, false);
	}

	/** Something of two by two blocks. {@code x} is its left edge for whoever stands in front of it. */
	public void panel(int x, int y, int z, Direction front, boolean solid, String id, String... properties) {
		Direction right = front.rotateYCounterclockwise();
		BlockPos one = cell(x, y, z);
		BlockPos two = cell(x + right.getOffsetX(), y, z + right.getOffsetZ());
		Direction looks = direction(front);
		// What is left on a drawing is right in its mirror image.
		BlockPos first = one.offset(looks.rotateYCounterclockwise()).equals(two) ? one : two;
		BlockPos second = first == one ? two : one;
		List<BlockSpec> specs = new ArrayList<>();
		for (int quarter = 0; quarter < 4; quarter++) {
			String[] all = java.util.Arrays.copyOf(properties, properties.length + 4);
			all[properties.length] = "facing";
			all[properties.length + 1] = looks.asString();
			all[properties.length + 2] = "quarter";
			all[properties.length + 3] = Integer.toString(quarter);
			specs.add(BlockSpec.of(id, all));
		}
		put(List.of(first, second, first.up(), second.up()), specs, true, solid);
	}

	private void put(List<BlockPos> cells, List<BlockSpec> specs, boolean attached, boolean solid) {
		StructurePiece piece = new StructurePiece(this.part, cells, specs, attached, solid);
		for (BlockPos at : cells) {
			if (this.sheet.cells.containsKey(at)) { throw new Conflict("two things at " + at.toShortString() + ": " + this.sheet.cells.get(at).specs().get(0).id() + ", " + specs.get(0).id()); }
			if (solid && this.sheet.clear.contains(at)) { throw new Conflict(specs.get(0).id() + " in the way at " + at.toShortString()); }
		}
		for (BlockPos at : cells) { this.sheet.cells.put(at, piece); }
		this.sheet.pieces.add(piece);
	}

	/** Nothing anybody would bump into may ever go here. */
	public void keep(int x, int y, int z) {
		BlockPos at = cell(x, y, z);
		StructurePiece there = this.sheet.cells.get(at);
		if (there != null && there.solid()) { throw new Conflict("no way through at " + at.toShortString()); }
		this.sheet.clear.add(at);
	}

	/** Room to walk. */
	public void aisle(int x, int z) {
		keep(x, 0, z);
		keep(x, 1, z);
	}

	/** Whether nothing stands there and nothing has to stay out. */
	public boolean free(int x, int z) {
		for (int y = 0; y < 2; y++) { if (this.sheet.cells.containsKey(cell(x, y, z)) || this.sheet.clear.contains(cell(x, y, z))) { return false; } }
		return true;
	}

	/** Whether somebody could stand there. */
	public boolean open(int x, int z) {
		for (int y = 0; y < 2; y++) {
			StructurePiece there = this.sheet.cells.get(cell(x, y, z));
			if (there != null && there.solid()) { return false; }
		}
		return true;
	}

	public boolean empty(int x, int y, int z) { return !this.sheet.cells.containsKey(cell(x, y, z)); }

	// ---------------------------------------------------------------- the ground

	/** Level ground inside. */
	public void yard(int x, int z) {
		this.sheet.yard.add(column(x, z));
		this.sheet.footprint.add(column(x, z));
	}

	/** Ground that has a wall of its own within the outer one. */
	public void core(int x, int z) { this.sheet.core.add(column(x, z)); }

	/** One more place on the way in, coming from the {@link #front}. */
	public void way(double x, double z) { this.sheet.ways.add(point(x, 0.0D, z)); }

	/** Level ground that something stands on. */
	public void footing(int x, int z) { this.sheet.footprint.add(column(x, z)); }

	public boolean inYard(int x, int z) { return this.sheet.yard.contains(column(x, z)); }

	/** How much this ground is walked on: 1 trodden, 2 a path, 3 mud. */
	public void worn(int x, int z, int how) { this.sheet.worn.merge(column(x, z), how, Math::max); }

	/** A bush in front of a place that is not meant to be found. */
	public void bush(int x, int z) { this.sheet.screen.add(column(x, z)); }

	/** Somebody's head on a stake. */
	public void stake(int x, int z) {
		aisleOnly(x, z);
		this.sheet.stakes.add(column(x, z));
	}

	private void aisleOnly(int x, int z) { if (!open(x, z)) { throw new Conflict("a stake inside something"); } }

	/** Ground in front of the entrance, the best first. */
	public void front(double x, double z) { this.sheet.fronts.add(point(x, 0.0D, z)); }

	/** One corner of the round somebody goes. */
	public void patrol(double x, double z) { this.sheet.patrol.add(point(x, 0.0D, z)); }

	public void fire(int x, int y, int z) { this.sheet.fire = cell(x, y, z); }

	/** Two by two full blocks with nothing in front of them, for whoever builds this to put their name to. {@code x} is the left edge for whoever looks at it. */
	public void sign(int x, int y, int z, Direction front) {
		Direction right = front.rotateYCounterclockwise();
		BlockPos one = cell(x, y, z);
		BlockPos two = cell(x + right.getOffsetX(), y, z + right.getOffsetZ());
		Direction looks = direction(front);
		this.sheet.sign = new Blueprint.Sign(one.offset(looks.rotateYCounterclockwise()).equals(two) ? one : two, looks);
	}

	// ---------------------------------------------------------------- what to do there

	/** Describes one {@link ActivitySpot}. Nothing happens until {@link #use}. */
	public final class Spot {
		private final double x;
		private final double y;
		private final double z;
		private Vec3d look = Vec3d.ZERO;
		private CampPosture posture;
		private Part needs = Canvas.this.part;
		private BlockPos anchor;
		private ActivitySpot.Climb climb;

		private Spot(double x, double y, double z) {
			this.x = x;
			this.y = y;
			this.z = z;
		}

		public Spot look(double x, double y, double z) {
			this.look = point(x, y, z);
			return this;
		}

		public Spot posture(CampPosture posture) {
			this.posture = posture;
			return this;
		}

		/** The block this is about. */
		public Spot of(int x, int y, int z) {
			this.anchor = cell(x, y, z);
			return this;
		}

		public Spot anywhere() {
			this.needs = null;
			return this;
		}

		public Spot up(BlockPos foot, BlockPos rungs, int height, BlockPos off) {
			this.climb = new ActivitySpot.Climb(cell(foot.getX(), foot.getY(), foot.getZ()), cell(rungs.getX(), rungs.getY(), rungs.getZ()), height, cell(off.getX(), off.getY(), off.getZ()));
			return this;
		}

		public void use(CampActivity first, CampActivity... more) {
			Vec3d at = point(this.x, this.y, this.z);
			Canvas.this.sheet.spots.add(new ActivitySpot(at.x, at.y, at.z, this.look.x, this.look.y, this.look.z, this.posture, EnumSet.of(first, more), this.needs, this.anchor, this.climb));
		}
	}

	/** A place to be, in blocks from the corner of the origin; the middle of a block is at a half. */
	public Spot spot(double x, double y, double z) { return new Spot(x, y, z); }
}
