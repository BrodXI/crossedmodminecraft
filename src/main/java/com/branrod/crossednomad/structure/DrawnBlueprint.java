package com.branrod.crossednomad.structure;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.branrod.crossednomad.camp.CampPlan;
import com.branrod.crossednomad.camp.CampPlan.Column;
import com.branrod.crossednomad.camp.CampPlan.Part;
import com.branrod.crossednomad.camp.CampPlan.Step;

import net.minecraft.block.Block;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;

/** What came of a {@link StructureDefinition} and one roll of the dice, cut into portions of work. */
public final class DrawnBlueprint implements Blueprint {
	/** From the wall outwards: one block of level ground, and then a step at a time into the land as it is. */
	private static final int SLOPE = 4;
	private static final int TILE = 4;
	private static final int MOST_PIECES = 8;

	private final String design;
	private final CampPlan.Shape shape;
	private final int reach;
	private final Vec3d heap;
	private final Canvas.Sheet sheet;
	private final List<Step> steps = new ArrayList<>();
	private final Map<Part, List<Step>> byPart = new EnumMap<>(Part.class);
	private final Map<Column, Integer> slopes = new HashMap<>();
	private final List<Column> yard;

	DrawnBlueprint(StructureDefinition definition, Canvas canvas) {
		this.design = definition.id();
		this.shape = definition.shape();
		this.reach = definition.reach();
		this.heap = definition.heap();
		this.sheet = canvas.sheet;
		this.yard = List.copyOf(this.sheet.yard);
		slopes();
		cut();
	}

	private void slopes() {
		int out = this.shape == CampPlan.Shape.HILLSIDE ? 0 : SLOPE;
		for (Column at : this.sheet.footprint) {
			for (int dx = -out; dx <= out; dx++) {
				for (int dz = -out; dz <= out; dz++) {
					Column near = new Column(at.x() + dx, at.z() + dz);
					int away = Math.max(Math.abs(dx), Math.abs(dz));
					if (away == 0 || Math.hypot(near.x(), near.z()) <= this.reach) { this.slopes.merge(near, Math.max(0, away - 1), Math::min); }
				}
			}
		}
	}

	private void cut() {
		for (Part part : Part.values()) { this.byPart.put(part, new ArrayList<>()); }
		Map<Part, List<StructurePiece>> pieces = new EnumMap<>(Part.class);
		for (StructurePiece piece : this.sheet.pieces) { pieces.computeIfAbsent(piece.part(), ignored -> new ArrayList<>()).add(piece); }
		ground();
		for (Part part : Part.values()) {
			// From the ground up, a wall one stretch after another, and what hangs on it in the end.
			Comparator<StructurePiece> along = Comparator.comparing(StructurePiece::attached).thenComparingInt(piece -> part.wall() ? stretch(piece.at()) : piece.at().getY());
			List<StructurePiece> sorted = new ArrayList<>(pieces.getOrDefault(part, List.of()));
			sorted.sort(along.thenComparingInt(piece -> piece.at().getY()).thenComparingInt(piece -> piece.at().getX()).thenComparingInt(piece -> piece.at().getZ()));
			List<BuildPiece> some = new ArrayList<>();
			for (int i = 0; i < sorted.size(); i++) {
				some.add(sorted.get(i));
				if (some.size() == MOST_PIECES || i + 1 == sorted.size() || along.compare(sorted.get(i), sorted.get(i + 1)) != 0) {
					add(part, List.copyOf(some), List.of(), part.share() * some.size() / sorted.size());
					some.clear();
				}
			}
		}
		List<Column> bushes = new ArrayList<>(this.sheet.screen);
		bushes.sort(Comparator.comparingInt(Column::x).thenComparingInt(Column::z));
		for (int i = 0; i < bushes.size(); i += TILE) {
			List<Column> some = List.copyOf(bushes.subList(i, Math.min(bushes.size(), i + TILE)));
			add(Part.SCREEN, List.of(), some, Part.SCREEN.share() * some.size() / bushes.size());
		}
	}

	private void add(Part part, List<BuildPiece> pieces, List<Column> columns, double share) {
		Step step = new Step(this.steps.size(), part, pieces, columns, share);
		this.steps.add(step);
		this.byPart.get(part).add(step);
	}

	private static int stretch(BlockPos at) {
		double turned = Math.toDegrees(Math.atan2(at.getZ() + 0.5D, at.getX() + 0.5D)) - 90.0D;
		return (int) Math.floor((turned + 720.0D) % 360.0D / 15.0D);
	}

	private void ground() {
		Map<Long, List<Column>> tiles = new HashMap<>();
		for (Column at : this.slopes.keySet()) { tiles.computeIfAbsent((long) Math.floorDiv(at.x() + 2, TILE) << 32 | Math.floorDiv(at.z() + 2, TILE) & 0xFFFFFFFFL, ignored -> new ArrayList<>()).add(at); }
		List<List<Column>> sorted = new ArrayList<>(tiles.values());
		sorted.forEach(tile -> tile.sort(Comparator.comparingInt((Column at) -> -at.z()).thenComparingInt(Column::x)));
		sorted.sort(Comparator.comparingDouble((List<Column> tile) -> tile.stream().mapToDouble(at -> Math.hypot(at.x(), at.z())).average().orElse(0.0D))
				.thenComparingInt(tile -> tile.get(0).x()).thenComparingInt(tile -> tile.get(0).z()));
		for (List<Column> tile : sorted) { add(Part.GROUND, List.of(), List.copyOf(tile), Part.GROUND.share() * tile.size() / this.slopes.size()); }
	}

	private static Column column(double x, double z) { return new Column(MathHelper.floor(x), MathHelper.floor(z)); }

	@Override public String design() { return this.design; }
	@Override public CampPlan.Shape shape() { return this.shape; }
	@Override public int reach() { return this.reach; }
	@Override public Vec3d heap() { return this.heap; }
	@Override public List<Step> steps() { return this.steps; }
	@Override public List<Step> steps(Part part) { return this.byPart.get(part); }
	@Override public List<ActivitySpot> spots() { return this.sheet.spots; }
	@Override public BlockPos fire() { return this.sheet.fire; }
	@Override public boolean inside(double x, double z) { return this.sheet.yard.contains(column(x, z)); }
	@Override public boolean grounds(double x, double z) { return this.sheet.footprint.contains(column(x, z)); }
	@Override public int slope(Column at) { return this.slopes.getOrDefault(at, NATURAL); }
	@Override public int worn(Column at) { return this.sheet.worn.getOrDefault(at, this.sheet.yard.contains(at) ? 1 : 0); }
	@Override public List<Column> yard() { return this.yard; }
	@Override public List<Vec3d> fronts() { return this.sheet.fronts; }
	@Override public List<Vec3d> patrol() { return this.sheet.patrol; }
	@Override public int depth(double x, double z) { return this.sheet.core.contains(column(x, z)) ? 2 : inside(x, z) ? 1 : 0; }
	@Override public List<Vec3d> ways() { return this.sheet.ways; }
	@Override public Sign sign() { return this.sheet.sign; }
	@Override public List<Column> stakes() { return this.sheet.stakes; }

	@Override
	public boolean near(double x, double z) {
		Column at = column(x, z);
		for (int dx = -2; dx <= 2; dx++) { for (int dz = -2; dz <= 2; dz++) { if (this.sheet.footprint.contains(new Column(at.x() + dx, at.z() + dz))) { return true; } } }
		return false;
	}

	@Override
	public Block expected(BlockPos cell) {
		StructurePiece piece = this.sheet.cells.get(cell);
		return piece == null ? null : piece.specs().get(piece.covers().indexOf(cell)).block();
	}

	@Override
	public Vec3d around(double angle) {
		double x = Math.cos(angle);
		double z = Math.sin(angle);
		double out = 3.0D;
		for (double far = 3.0D; far < this.reach + 3.0D; far += 0.5D) { if (this.sheet.footprint.contains(column(x * far, z * far))) { out = far; } }
		return new Vec3d(x * (out + 2.5D), 0.0D, z * (out + 2.5D));
	}

	/** For checking and for looking at it. */
	public Map<BlockPos, StructurePiece> cells() { return this.sheet.cells; }
	public Set<Column> footprint() { return this.sheet.footprint; }
}
