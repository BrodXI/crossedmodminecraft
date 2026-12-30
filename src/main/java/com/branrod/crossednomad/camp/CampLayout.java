package com.branrod.crossednomad.camp;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import com.branrod.crossednomad.structure.BuildPiece;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import net.minecraft.block.Block;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.util.shape.VoxelShapes;

/**
 * The raider camp cut into blocks by {@code research/models/raider_camp/tools/bake_camp.py}. Camp coordinates have their
 * origin in the middle of the camp on top of the ground, with the entrance to the south; {@code facing} is where the
 * entrance of a camp in the world looks.
 */
public final class CampLayout {
	public enum Kind { PART, CRATE, LADDER, FIRE }

	/** One block of the camp. */
	public record Piece(BlockPos at, Kind kind, int part, List<double[]> boxes, double[] outline, String material, String drop,
			boolean marked, boolean board, BlockPos opens) implements BuildPiece {
		@Override
		public List<Cell> cells(Direction facing) { return List.of(new Cell(this.at, CampPieceBlock.stateOf(this, facing))); }

		@Override
		public List<BlockPos> covers() { return List.of(this.at); }
	}

	private static final Map<Kind, List<Piece>> BY_KIND = new EnumMap<>(Kind.class);
	private static final List<Piece> PIECES = new ArrayList<>();
	private static final Map<BlockPos, Piece> BY_CELL = new HashMap<>();

	static { load(); }

	private CampLayout() {
	}

	public static List<Piece> pieces() { return PIECES; }

	public static Piece piece(Kind kind, int part) { return BY_KIND.get(kind).get(part); }

	static int count(Kind kind) { return BY_KIND.get(kind).size(); }

	static Piece at(BlockPos cell) { return BY_CELL.get(cell); }

	/** A cell of the camp, turned from its plan into the world. */
	public static BlockPos turn(BlockPos cell, Direction facing) {
		return switch (facing) {
			case WEST -> new BlockPos(-cell.getZ() - 1, cell.getY(), cell.getX());
			case NORTH -> new BlockPos(-cell.getX() - 1, cell.getY(), -cell.getZ() - 1);
			case EAST -> new BlockPos(cell.getZ(), cell.getY(), -cell.getX() - 1);
			default -> cell;
		};
	}

	/** The way back: which cell of the plan lies there in the world. */
	public static BlockPos unturn(BlockPos offset, Direction facing) { return turn(offset, facing.getAxis() == Direction.Axis.X ? facing.getOpposite() : facing); }

	/** The way back for a point. */
	public static Vec3d unturn(double x, double z, Direction facing) { return turn(x, 0.0D, z, facing.getAxis() == Direction.Axis.X ? facing.getOpposite() : facing); }

	/** A point of the camp, turned from its plan into the world. */
	public static Vec3d turn(double x, double y, double z, Direction facing) {
		return switch (facing) {
			case WEST -> new Vec3d(-z, y, x);
			case NORTH -> new Vec3d(-x, y, -z);
			case EAST -> new Vec3d(z, y, -x);
			default -> new Vec3d(x, y, z);
		};
	}

	static VoxelShape shape(List<double[]> boxes, Direction facing) {
		VoxelShape shape = VoxelShapes.empty();
		for (double[] box : boxes) {
			Vec3d one = turn(box[0] - 8.0D, box[1], box[2] - 8.0D, facing);
			Vec3d other = turn(box[3] - 8.0D, box[4], box[5] - 8.0D, facing);
			shape = VoxelShapes.union(shape, Block.createCuboidShape(Math.min(one.x, other.x) + 8.0D, one.y, Math.min(one.z, other.z) + 8.0D,
					Math.max(one.x, other.x) + 8.0D, other.y, Math.max(one.z, other.z) + 8.0D));
		}
		return shape.simplify();
	}

	private static void load() {
		for (Kind kind : Kind.values()) { BY_KIND.put(kind, new ArrayList<>()); }
		try (InputStream stream = CampLayout.class.getResourceAsStream("/assets/crossed_nomad/camp/layout.json")) {
			JsonObject root = JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8)).getAsJsonObject();
			for (JsonElement element : root.getAsJsonArray("pieces")) {
				JsonObject json = element.getAsJsonObject();
				List<double[]> boxes = new ArrayList<>();
				for (JsonElement box : json.getAsJsonArray("boxes")) { boxes.add(numbers(box.getAsJsonArray())); }
				Piece piece = new Piece(cell(json.getAsJsonArray("at")), Kind.valueOf(json.get("kind").getAsString().toUpperCase(Locale.ROOT)),
						json.get("part").getAsInt(), List.copyOf(boxes), json.has("outline") ? numbers(json.getAsJsonArray("outline")) : null,
						json.get("material").getAsString(), json.get("drop").getAsString(), json.get("marked").getAsBoolean(),
						json.get("board").getAsBoolean(), json.has("opens") ? cell(json.getAsJsonArray("opens")) : null);
				if (BY_KIND.get(piece.kind()).size() != piece.part()) { throw new IllegalStateException("camp pieces out of order"); }
				BY_KIND.get(piece.kind()).add(piece);
				PIECES.add(piece);
				BY_CELL.put(piece.at(), piece);
			}
		} catch (IOException exception) {
			throw new IllegalStateException("The camp layout is missing from this build", exception);
		}
	}

	private static double[] numbers(JsonArray array) {
		double[] values = new double[array.size()];
		for (int i = 0; i < values.length; i++) { values[i] = array.get(i).getAsDouble(); }
		return values;
	}

	private static BlockPos cell(JsonArray array) {
		return new BlockPos(array.get(0).getAsInt(), array.get(1).getAsInt(), array.get(2).getAsInt());
	}
}
