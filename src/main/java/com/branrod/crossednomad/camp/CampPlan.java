package com.branrod.crossednomad.camp;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.branrod.crossednomad.structure.Blueprint;
import com.branrod.crossednomad.structure.BuildPiece;
import com.branrod.crossednomad.structure.LegacyCamp;
import com.branrod.crossednomad.structure.Structures;

import net.minecraft.nbt.NbtCompound;
import net.minecraft.util.math.BlockPos;

/**
 * What one particular camp is going to be and in which order it is put up. The whole camp is cut into small steps, each
 * a few blocks or a patch of ground; a plan is a choice of parts and an order. Everything here follows from what is
 * saved, so a camp goes on tomorrow with the very step it stopped at today.
 *
 * <p>Work is counted in shares of the complete camp on open ground, which is 1.</p>
 *
 * <p>What the parts look like comes from the {@link Blueprint} of its design. The steps that are cut here, from the one
 * model there was at first, are what a plan without a design means.</p>
 */
public final class CampPlan {
	/** Ordinals are saved: add new ones at the end. */
	public enum Part {
		GROUND(0.18D),
		/** The fire and what there is to sit on around it. */
		HEARTH(0.07D),
		/** The lean-to and the bedrolls under it. */
		SHELTER(0.14D),
		STORES(0.05D),
		FENCE(0.26D),
		BOARD(0.05D),
		CROSS(0.10D),
		TOWER(0.15D),
		/** Brushwood in front of a camp that is not meant to be found. */
		SCREEN(0.08D),
		/** The outer wall of a stronghold with its gate and everything one can stand on to look over it. */
		RAMPART(0.36D),
		/** Where the one sleeps and sits whom the others are afraid of. */
		HALL(0.16D),
		/** A second place to sleep, for all those who came later. */
		QUARTERS(0.14D),
		/** Another lookout, on the other side. */
		WATCH(0.12D),
		/** What this one crew does to people, for everybody to see. */
		TROPHIES(0.07D);

		private final double share;

		Part(double share) { this.share = share; }

		public double share() { return this.share; }

		/** Goes up one stretch after another and not layer by layer. */
		public boolean wall() { return this == FENCE || this == RAMPART; }
	}

	public enum Shape {
		OPEN,
		/** Cut into a slope, low and without anything that sticks out. */
		HILLSIDE
	}

	/** A column of the ground, on the plan. */
	public record Column(int x, int z) {
	}

	/** A few blocks somebody can put up in one go. Either pieces or columns, never both. */
	public record Step(int id, Part part, List<BuildPiece> pieces, List<Column> columns, double share) {
		public int cells() { return this.pieces.size() + this.columns.size(); }

		/** Whether something in here hangs on something in there, so that there is nothing to hang it on before that stands. */
		public boolean hangsOn(Step other) {
			for (BuildPiece piece : this.pieces) {
				if (!piece.attached()) { continue; }
				for (BlockPos cell : piece.covers()) {
					for (BuildPiece support : other.pieces) { for (BlockPos beside : support.covers()) { if (cell.getManhattanDistance(beside) == 1) { return true; } } }
				}
			}
			return false;
		}

		/** The middle of it on the plan, in blocks. */
		public double middleX() {
			return this.pieces.isEmpty() ? this.columns.stream().mapToDouble(at -> at.x() + 0.5D).average().orElse(0.0D)
					: this.pieces.stream().mapToDouble(piece -> piece.at().getX() + 0.5D).average().orElse(0.0D);
		}

		public double middleY() { return this.pieces.stream().mapToDouble(piece -> piece.at().getY() + 0.5D).average().orElse(0.0D); }

		public double middleZ() {
			return this.pieces.isEmpty() ? this.columns.stream().mapToDouble(at -> at.z() + 0.5D).average().orElse(0.0D)
					: this.pieces.stream().mapToDouble(piece -> piece.at().getZ() + 0.5D).average().orElse(0.0D);
		}
	}

	/** What a band builds now. */
	private static final String OPEN_DESIGN = "raider_camp";
	private static final int TILE = 4;
	private static final int MOST_PIECES = 6;
	private static final Set<Part> SITE_ONLY = EnumSet.of(Part.GROUND, Part.HEARTH);
	/** Too tall or too plain to see for a place nobody is meant to find. */
	private static final Set<Part> CONSPICUOUS = EnumSet.of(Part.FENCE, Part.CROSS, Part.TOWER);
	private static final List<Step> STEPS = new ArrayList<>();
	private static final Map<Part, List<Step>> BY_PART = new EnumMap<>(Part.class);

	static { cut(); }

	private final int seed;
	private final Shape shape;
	private final EnumSet<Part> parts;
	/** Which kind of structure, or empty for the first camp there was. */
	private final String design;
	private List<Step> order;
	private double total;

	/** A camp of the first kind. */
	public CampPlan(int seed, Shape shape, Set<Part> parts) { this("", seed, shape, parts); }

	public CampPlan(String design, int seed, Shape shape, Set<Part> parts) {
		this.design = design;
		this.seed = seed;
		this.shape = shape;
		this.parts = EnumSet.copyOf(parts);
		this.parts.addAll(SITE_ONLY);
		if (shape == Shape.HILLSIDE) {
			this.parts.removeAll(CONSPICUOUS);
			this.parts.add(Part.SCREEN);
		} else {
			this.parts.remove(Part.SCREEN);
		}
		// What a design does not have, nobody can want.
		if (!design.isEmpty()) { this.parts.removeIf(part -> blueprint().steps(part).isEmpty()); }
	}

	/** What a band of this size sets out to build to live in. */
	public static CampPlan home(int seed, int size) {
		EnumSet<Part> parts = EnumSet.of(Part.GROUND, Part.HEARTH, Part.SHELTER, Part.STORES);
		if (size >= 6 || (seed & 1) == 0) { parts.add(Part.FENCE); }
		if ((seed & 2) == 0) { parts.add(Part.BOARD); }
		if (size >= 9) {
			parts.add((seed & 4) == 0 ? Part.TOWER : Part.CROSS);
			if ((seed & 8) == 0) { parts.addAll(EnumSet.of(Part.BOARD, Part.TOWER, Part.CROSS)); }
		}
		return new CampPlan(OPEN_DESIGN, seed, Shape.OPEN, parts);
	}

	/** Everything a structure of this kind can have, as if it had stood for a while. */
	public static CampPlan whole(String design, int seed) { return new CampPlan(design, seed, Structures.get(design).shape(), EnumSet.allOf(Part.class)); }

	/** Somewhere to sleep and to plan for the few nights before an attack. */
	public static CampPlan bivouac(int seed) { return new CampPlan(OPEN_DESIGN, seed, Shape.OPEN, EnumSet.of(Part.BOARD, Part.SHELTER)); }

	public int seed() { return this.seed; }
	public Shape shape() { return this.shape; }
	public Set<Part> parts() { return Collections.unmodifiableSet(this.parts); }

	public String design() { return this.design; }

	/** What it looks like. */
	public Blueprint blueprint() { return this.design.isEmpty() ? LegacyCamp.of(this.shape) : Structures.draw(this.design, this.seed); }

	/** Whether these people have a way to live in a slope. */
	public boolean hides() { return this.design.isEmpty() || this.shape == Shape.HILLSIDE || Structures.get(this.design).hillside() != null; }

	private String elsewhere(Shape shape) {
		if (this.design.isEmpty()) { return ""; }
		if (shape == Shape.HILLSIDE) { return Structures.get(this.design).hillside(); }
		for (var definition : Structures.all().values()) { if (this.design.equals(definition.hillside())) { return definition.id(); } }
		return OPEN_DESIGN;
	}

	/** The same people's camp on other ground, or this one if they have no other. */
	public CampPlan in(Shape shape) {
		return shape == this.shape || shape == Shape.HILLSIDE && !hides() ? this : new CampPlan(elsewhere(shape), this.seed, shape, this.parts);
	}

	/** The same camp with more to it. */
	public CampPlan with(Set<Part> more) {
		EnumSet<Part> all = EnumSet.copyOf(this.parts);
		all.addAll(more);
		return new CampPlan(this.design, this.seed, this.shape, all);
	}

	/** What the same people make do with where there is no room for this, or null if they need no less. */
	public CampPlan smaller() {
		String less = this.design.isEmpty() ? null : Structures.get(this.design).smaller();
		return less == null ? null : new CampPlan(less, this.seed, Structures.get(less).shape(), this.parts);
	}

	/** Something they could still add, or null when there is nothing left to want. */
	public Part next() {
		for (Part part : sequence()) {
			if (part != Part.SCREEN && !this.parts.contains(part) && !blueprint().steps(part).isEmpty() && !(this.shape == Shape.HILLSIDE && CONSPICUOUS.contains(part))) { return part; }
		}
		return null;
	}

	/** Ground, fire and somewhere to sleep first. What comes after that is a matter of taste. */
	private List<Part> sequence() {
		if (this.shape == Shape.OPEN && !this.design.isEmpty() && !blueprint().steps(Part.RAMPART).isEmpty()) { return grown(); }
		List<Part> late = new ArrayList<>(List.of(Part.BOARD, Part.CROSS, Part.TOWER));
		Collections.rotate(late, Math.floorMod(this.seed >> 4, late.size()));
		List<Part> all = new ArrayList<>(List.of(Part.GROUND, Part.HEARTH, Part.SHELTER, Part.STORES, Part.SCREEN, Part.FENCE));
		if ((this.seed >> 6 & 3) == 0) { Collections.swap(all, 2, 3); }
		if ((this.seed >> 8 & 3) == 0) { all.add(5, late.remove(0)); }
		all.addAll(late);
		return all;
	}

	/**
	 * First a yard like anybody's, with a fence and a gate. Only when that stands do they take the ground around it as well, and
	 * a place that is not finished looks like what it is: a camp somebody has begun to fortify.
	 */
	private List<Part> grown() {
		List<Part> all = new ArrayList<>(List.of(Part.GROUND, Part.HEARTH, Part.SHELTER, Part.STORES, Part.FENCE, Part.HALL, Part.RAMPART, Part.TOWER, Part.QUARTERS));
		if ((this.seed >> 6 & 3) == 0) { Collections.swap(all, 5, 6); }
		if ((this.seed >> 8 & 1) == 0) { Collections.swap(all, 7, 8); }
		List<Part> late = new ArrayList<>(List.of(Part.BOARD, Part.WATCH, Part.TROPHIES, Part.CROSS));
		Collections.rotate(late, Math.floorMod(this.seed >> 4, late.size()));
		all.addAll(late);
		return all;
	}

	/** Every step of this camp, in the order they go about it. */
	public List<Step> steps() {
		if (this.order == null) {
			List<Step> all = new ArrayList<>();
			for (Part part : sequence()) {
				if (!this.parts.contains(part)) { continue; }
				List<Step> steps = new ArrayList<>(blueprint().steps(part));
				if (part == Part.GROUND && this.shape == Shape.HILLSIDE) {
					if (this.design.isEmpty()) { steps.removeIf(step -> step.columns().stream().noneMatch(CampPlan::inTerrace)); }
					// Into the hill from the front, so that nobody ever stands in a hole.
					steps.sort(Comparator.comparingDouble((Step step) -> -step.middleZ()).thenComparingInt(Step::id));
				}
				if (part == Part.FENCE && (this.seed & 32) != 0) {
					Collections.reverse(steps);
					// Either way round, what hangs on the fence comes after what it hangs on.
					steps.sort(Comparator.comparing(step -> step.pieces().get(0).attached()));
				}
				all.addAll(steps);
			}
			this.order = List.copyOf(all);
			this.total = all.stream().mapToDouble(Step::share).sum();
		}
		return this.order;
	}

	/** All the work there is in it. */
	public double total() {
		steps();
		return this.total;
	}

	/** The level floor of a camp in a hillside. */
	static final double TERRACE = 8.2D;

	static boolean inTerrace(Column at) { return Math.hypot(at.x() + 0.5D, at.z() + 0.5D) <= TERRACE; }

	public static Step step(int id) { return STEPS.get(id); }
	public static int count() { return STEPS.size(); }
	public static List<Step> of(Part part) { return BY_PART.get(part); }

	/** Where on the plan a piece belongs. The model knows no parts, but nothing in it overlaps. */
	static Part partOf(CampLayout.Piece piece) {
		int x = piece.at().getX();
		int y = piece.at().getY();
		int z = piece.at().getZ();
		if (piece.kind() == CampLayout.Kind.FIRE) { return Part.HEARTH; }
		if (piece.kind() == CampLayout.Kind.LADDER || x <= -2 && y >= 4 && z <= 0 || y >= 5 && x < 0 || x <= -2 && x >= -6 && z >= -6 && z <= -1) { return Part.TOWER; }
		if (piece.kind() == CampLayout.Kind.CRATE || piece.opens() != null) { return Part.STORES; }
		if (Math.hypot(x + 0.5D, z + 0.5D) > 7.4D || z <= -7) { return Part.FENCE; }
		if (z <= -4 && !(x >= 3 && y <= 3 && z == -4)) { return Part.CROSS; }
		if (piece.board() || x <= -3 && z >= 1) { return Part.BOARD; }
		if (x >= 2 && z <= 1 && !(x == 2 && z == 1)) { return Part.SHELTER; }
		return Part.HEARTH;
	}

	private static void cut() {
		Map<Part, List<CampLayout.Piece>> pieces = new EnumMap<>(Part.class);
		for (Part part : Part.values()) {
			pieces.put(part, new ArrayList<>());
			BY_PART.put(part, new ArrayList<>());
		}
		for (CampLayout.Piece piece : CampLayout.pieces()) { pieces.get(partOf(piece)).add(piece); }
		ground();
		for (Part part : Part.values()) {
			if (part == Part.GROUND || part == Part.SCREEN) { continue; }
			// One stretch of the fence after another; everything else grows from the ground up.
			Comparator<CampLayout.Piece> along = Comparator.comparingInt(piece -> part == Part.FENCE ? stretch(piece.at()) : piece.at().getY());
			List<CampLayout.Piece> sorted = new ArrayList<>(pieces.get(part));
			sorted.sort(along.thenComparingInt(piece -> piece.at().getY()).thenComparingInt(piece -> piece.at().getX()).thenComparingInt(piece -> piece.at().getZ()));
			List<CampLayout.Piece> some = new ArrayList<>();
			for (int i = 0; i < sorted.size(); i++) {
				some.add(sorted.get(i));
				if (some.size() == MOST_PIECES || i + 1 == sorted.size() || along.compare(sorted.get(i), sorted.get(i + 1)) != 0) {
					add(part, List.copyOf(some), List.of(), part.share() * some.size() / sorted.size());
					some.clear();
				}
			}
		}
		screen();
	}

	private static int stretch(BlockPos at) {
		double turned = Math.toDegrees(Math.atan2(at.getZ() + 0.5D, at.getX() + 0.5D)) - 90.0D;
		return (int) Math.floor((turned + 720.0D) % 360.0D / 20.0D);
	}

	private static void ground() {
		Map<Integer, List<Column>> tiles = new HashMap<>();
		int columns = 0;
		for (int x = -CampSite.EDGE; x <= CampSite.EDGE; x++) {
			for (int z = -CampSite.EDGE; z <= CampSite.EDGE; z++) {
				if (Math.hypot(x, z) > CampSite.EDGE) { continue; }
				tiles.computeIfAbsent(Math.floorDiv(x + 2, TILE) * 64 + Math.floorDiv(z + 2, TILE), ignored -> new ArrayList<>()).add(new Column(x, z));
				columns++;
			}
		}
		List<List<Column>> sorted = new ArrayList<>(tiles.values());
		sorted.forEach(tile -> tile.sort(Comparator.comparingInt((Column at) -> -at.z()).thenComparingInt(Column::x)));
		sorted.sort(Comparator.comparingDouble((List<Column> tile) -> tile.stream().mapToDouble(at -> Math.hypot(at.x(), at.z())).average().orElse(0.0D))
				.thenComparingInt(tile -> tile.get(0).x()).thenComparingInt(tile -> tile.get(0).z()));
		for (List<Column> tile : sorted) { add(Part.GROUND, List.of(), List.copyOf(tile), Part.GROUND.share() * tile.size() / columns); }
	}

	/** Bushes in a broken arc across the front, with the way in left open. */
	private static void screen() {
		List<Column> all = new ArrayList<>();
		for (int x = -8; x <= 7; x++) {
			for (int z = 2; z <= 10; z++) {
				double out = Math.hypot(x + 0.5D, z + 0.5D);
				if (out > TERRACE + 0.4D && out <= TERRACE + 1.6D && Math.abs(x + 0.5D) > 2.0D && Math.floorMod(x * 7 + z * 3, 5) != 0) { all.add(new Column(x, z)); }
			}
		}
		all.sort(Comparator.comparingInt(Column::x).thenComparingInt(Column::z));
		for (int i = 0; i < all.size(); i += TILE) {
			List<Column> some = List.copyOf(all.subList(i, Math.min(all.size(), i + TILE)));
			add(Part.SCREEN, List.of(), some, Part.SCREEN.share() * some.size() / all.size());
		}
	}

	private static void add(Part part, List<? extends BuildPiece> pieces, List<Column> columns, double share) {
		Step step = new Step(STEPS.size(), part, List.copyOf(pieces), columns, share);
		STEPS.add(step);
		BY_PART.get(part).add(step);
	}

	public NbtCompound writeNbt() {
		NbtCompound nbt = new NbtCompound();
		nbt.putInt("Seed", this.seed);
		nbt.putByte("Shape", (byte) this.shape.ordinal());
		int mask = 0;
		for (Part part : this.parts) { mask |= 1 << part.ordinal(); }
		nbt.putInt("Parts", mask);
		if (!this.design.isEmpty()) { nbt.putString("Design", this.design); }
		return nbt;
	}

	/** Whether this is something that can still be drawn. Another mod's design is gone when that mod is. */
	public static boolean known(NbtCompound nbt) { return nbt.getString("Design").isEmpty() || Structures.get(nbt.getString("Design")) != null; }

	public static CampPlan fromNbt(NbtCompound nbt) {
		EnumSet<Part> parts = EnumSet.noneOf(Part.class);
		for (Part part : Part.values()) { if ((nbt.getInt("Parts") >> part.ordinal() & 1) != 0) { parts.add(part); } }
		return new CampPlan(nbt.getString("Design"), nbt.getInt("Seed"), nbt.getByte("Shape") == 1 ? Shape.HILLSIDE : Shape.OPEN, parts.isEmpty() ? SITE_ONLY : parts);
	}
}
