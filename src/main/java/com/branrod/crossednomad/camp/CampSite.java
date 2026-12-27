package com.branrod.crossednomad.camp;

import java.util.List;

import com.branrod.crossednomad.CrossedNomad;
import com.branrod.crossednomad.marking.HeadStakeBlock;
import com.branrod.crossednomad.structure.Blueprint;
import com.branrod.crossednomad.structure.BuildPiece;
import com.branrod.crossednomad.util.CrossedWorldModificationPolicy;

import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.CampfireBlock;
import net.minecraft.block.Blocks;
import net.minecraft.block.FallingBlock;
import net.minecraft.block.LeavesBlock;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.loot.LootTable;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.state.property.Properties;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.world.Heightmap;
import net.minecraft.world.poi.PointOfInterestStorage;
import net.minecraft.world.poi.PointOfInterestTypes;

/**
 * Finds natural, fairly level ground for a camp and puts the camp there. Never touches anything a player could have made:
 * one block in the area that nature does not put there, and the place is not used.
 */
public final class CampSite {
	public static final RegistryKey<LootTable> LOOT = RegistryKey.of(RegistryKeys.LOOT_TABLE,
			Identifier.of(CrossedNomad.MOD_ID, "chests/raider_camp"));
	/** Everything up to here is level. */
	private static final double LEVEL = 9.6D;
	/** From there the ground runs into the land around it. */
	static final int EDGE = 13;
	private static final int UNEVEN = 4;
	private static final int NONE = Integer.MIN_VALUE;
	private static final double HOME_DISTANCE = 64.0D;
	/** Anywhere somebody has spent more than half an hour is somebody's. */
	private static final long LIVED_IN = 36000L;
	/** Lets leaves notice that their tree is gone, but drops nothing. */
	private static final int CLEARING = Block.NOTIFY_LISTENERS | Block.SKIP_DROPS;
	private static final int QUIET = Block.NOTIFY_LISTENERS | Block.FORCE_STATE;

	private CampSite() {
	}

	/** The levelest spot within {@code reach} blocks for the middle of a camp, on top of the ground; null if there is none. */
	public static BlockPos find(ServerWorld world, int x, int z, int reach) { return find(world, x, z, reach, EDGE); }

	/** @param edge how far out the camp itself goes, see {@link Blueprint#reach} */
	public static BlockPos find(ServerWorld world, int x, int z, int reach, int edge) {
		BlockPos best = null;
		int least = Integer.MAX_VALUE;
		for (int dx = -reach; dx <= reach; dx += 8) {
			for (int dz = -reach; dz <= reach; dz += 8) {
				if (!loaded(world, x + dx, z + dz, edge)) { continue; }
				int middle = ground(world, x + dx, z + dz);
				if (middle == NONE) { continue; }
				int rough = (Math.abs(dx) + Math.abs(dz)) / 8;
				for (int i = 0; i < 16 && rough < least; i++) {
					double angle = i * Math.PI / 8.0D;
					double out = (i % 2 == 0 ? 9.0D : 5.0D) * edge / EDGE;
					int there = ground(world, x + dx + (int) Math.round(Math.cos(angle) * out), z + dz + (int) Math.round(Math.sin(angle) * out));
					rough += there == NONE || Math.abs(there - middle) > UNEVEN ? 1000 : 3 * Math.abs(there - middle);
				}
				if (rough >= least || rough >= 1000) { continue; }
				BlockPos middleOfCamp = new BlockPos(x + dx, middle + 1, z + dz);
				if (!fits(world, middleOfCamp, edge)) { continue; }
				least = rough;
				best = middleOfCamp;
			}
		}
		return best;
	}

	private static boolean loaded(ServerWorld world, int x, int z, int edge) {
		for (int cx = x - edge - 1 >> 4; cx <= x + edge + 1 >> 4; cx++) {
			for (int cz = z - edge - 1 >> 4; cz <= z + edge + 1 >> 4; cz++) {
				if (!world.isChunkLoaded(ChunkPos.toLong(cx, cz)) || world.getChunk(cx, cz).getInhabitedTime() > LIVED_IN) { return false; }
			}
		}
		return true;
	}

	/** Every column is land, near enough to one height, with nothing but nature on it, and nobody sleeps nearby. */
	private static boolean fits(ServerWorld world, BlockPos middle, int edge) {
		for (int dx = -edge; dx <= edge; dx++) {
			for (int dz = -edge; dz <= edge; dz++) {
				if (dx * dx + dz * dz > edge * edge) { continue; }
				int height = ground(world, middle.getX() + dx, middle.getZ() + dz);
				if (height == NONE || Math.abs(height - middle.getY() + 1) > UNEVEN + 1) { return false; }
			}
		}
		return nobodySleepsNear(world, middle);
	}

	private static boolean nobodySleepsNear(ServerWorld world, BlockPos middle) {
		return world.getPointOfInterestStorage().getInCircle(type -> type.matchesKey(PointOfInterestTypes.HOME), middle, (int) HOME_DISTANCE,
				PointOfInterestStorage.OccupationStatus.ANY).findAny().isEmpty();
	}

	/** The top block of the land itself, below trees and plants, or {@link #NONE} for water and anything somebody built. */
	private static int ground(ServerWorld world, int x, int z) {
		BlockPos.Mutable pos = new BlockPos.Mutable(x, world.getTopY(Heightmap.Type.WORLD_SURFACE, x, z) - 1, z);
		while (pos.getY() > world.getBottomY() + 1) {
			BlockState state = world.getBlockState(pos);
			if (!state.getFluidState().isEmpty()) { return NONE; }
			if (land(state)) { return pos.getY(); }
			if (!growth(state)) { return NONE; }
			pos.move(Direction.DOWN);
		}
		return NONE;
	}

	private static boolean land(BlockState state) {
		return state.isIn(BlockTags.DIRT) || state.isIn(BlockTags.SAND) || state.isIn(BlockTags.BASE_STONE_OVERWORLD) || state.isIn(BlockTags.TERRACOTTA)
				|| state.isOf(Blocks.GRAVEL) || state.isOf(Blocks.SANDSTONE) || state.isOf(Blocks.RED_SANDSTONE) || state.isOf(Blocks.CLAY)
				|| state.isOf(Blocks.SNOW_BLOCK) || state.isOf(Blocks.MOSS_BLOCK);
	}

	private static boolean growth(BlockState state) {
		return state.isAir() || state.isIn(BlockTags.LEAVES) || state.isIn(BlockTags.LOGS) || state.isIn(BlockTags.FLOWERS)
				|| state.isIn(BlockTags.SAPLINGS) || state.isReplaceable() || state.isOf(Blocks.BROWN_MUSHROOM) || state.isOf(Blocks.RED_MUSHROOM)
				|| state.isOf(Blocks.BROWN_MUSHROOM_BLOCK) || state.isOf(Blocks.RED_MUSHROOM_BLOCK) || state.isOf(Blocks.MUSHROOM_STEM)
				|| state.isOf(Blocks.CACTUS) || state.isOf(Blocks.SUGAR_CANE) || state.isOf(Blocks.SWEET_BERRY_BUSH) || state.isOf(Blocks.BEE_NEST)
				|| state.isOf(Blocks.PUMPKIN) || state.isOf(Blocks.COCOA) || state.isOf(Blocks.BAMBOO) || state.isOf(Blocks.MANGROVE_ROOTS)
				|| state.isOf(Blocks.MOSS_CARPET) || state.isOf(Blocks.PINK_PETALS);
	}

	/** Clears and levels the ground and puts the first kind of camp up. {@code middle} comes from {@link #find}. */
	public static void build(ServerWorld world, BlockPos middle, Direction facing) {
		for (int dx = -EDGE; dx <= EDGE; dx++) {
			for (int dz = -EDGE; dz <= EDGE; dz++) {
				double out = Math.sqrt(dx * dx + dz * dz);
				if (out <= EDGE) { level(world, middle, dx, dz, out, facing); }
			}
		}
		for (CampLayout.Piece piece : CampLayout.pieces()) {
			BlockPos pos = middle.add(CampLayout.turn(piece.at(), facing));
			world.setBlockState(pos, CampPieceBlock.stateOf(piece, facing), QUIET);
			if (world.getBlockEntity(pos) instanceof CampCrateBlockEntity crate) { crate.setLootTable(LOOT, world.getRandom().nextLong()); }
		}
		HeadStakeBlock.plant(world, middle.add(CampLayout.turn(new BlockPos(-4, 0, 8), facing)), facing, HeadStakeBlock.Style.FRESH, null);
		HeadStakeBlock.plant(world, middle.add(CampLayout.turn(new BlockPos(3, 0, 8), facing)), facing, HeadStakeBlock.Style.OLD, null);
	}

	private static void level(ServerWorld world, BlockPos middle, int dx, int dz, double out, Direction facing) {
		int x = middle.getX() + dx;
		int z = middle.getZ() + dz;
		int height = ground(world, x, z);
		if (height == NONE) { return; }
		int floor = middle.getY() - 1;
		int slope = (int) Math.max(0.0D, Math.ceil(out - LEVEL));
		int wanted = Math.max(floor - slope, Math.min(floor + slope, height));
		BlockState natural = world.getBlockState(new BlockPos(x, height, z));
		int top = world.getTopY(Heightmap.Type.WORLD_SURFACE, x, z);
		for (int y = top; y > wanted; y--) {
			BlockPos pos = new BlockPos(x, y, z);
			if (!world.getBlockState(pos).isAir()) { world.setBlockState(pos, Blocks.AIR.getDefaultState(), CLEARING); }
		}
		for (int y = height; y < wanted; y++) { world.setBlockState(new BlockPos(x, y, z), Blocks.DIRT.getDefaultState(), QUIET); }
		BlockState surface = out > LEVEL ? natural : trodden(world, dx, dz, out, natural, facing);
		world.setBlockState(new BlockPos(x, wanted, z), surface, QUIET);
	}

	/** Bare, trampled earth, muddier on the way in and by the fire, fraying out into whatever grows there. */
	private static BlockState trodden(ServerWorld world, int dx, int dz, double out, BlockState natural, Direction facing) {
		Vec3d in = CampLayout.turn(dx + 0.5D, 0.0D, dz + 0.5D, switch (facing) {
			case WEST -> Direction.EAST;
			case EAST -> Direction.WEST;
			default -> facing;
		});
		float roll = world.getRandom().nextFloat();
		if (Math.abs(in.x) < 1.4D && in.z > 1.0D) { return roll < 0.75F ? Blocks.PACKED_MUD.getDefaultState() : Blocks.COARSE_DIRT.getDefaultState(); }
		if (out > 8.6D && roll < 0.6F) { return natural; }
		return roll < 0.68F ? Blocks.COARSE_DIRT.getDefaultState() : roll < 0.88F ? Blocks.ROOTED_DIRT.getDefaultState() : Blocks.PACKED_MUD.getDefaultState();
	}

	// ---------------------------------------------------------------- piece by piece

	/** The middle of a camp, on top of its floor, and where its entrance looks. */
	public record Place(BlockPos middle, Direction facing) {
	}

	/** What came of putting something somewhere. */
	public enum Result {
		DONE,
		/** Not here, and not later either: something of somebody else's is in the way or right beside it. */
		LEFT_OUT,
		/** Somebody stands there. */
		OCCUPIED,
		/** More to dig or to fill in the same place. */
		MORE,
		/** Done, and hardly any work: the ground was level and only had to be trodden down. */
		TRODDEN
	}

	/** Nothing is remembered about this column, or nothing may be done to it. */
	private static final byte UNKNOWN = Byte.MIN_VALUE;
	/** The most earth anybody moves for a camp in a hillside, and the deepest cut. */
	public static final int MOST_DUG = 450;
	private static final int DEEPEST = 9;
	private static final int MOST_FILLED = 60;

	private static BlockPos at(BlockPos middle, Direction facing, int x, int y, int z) {
		return middle.add(CampLayout.turn(new BlockPos(x, y, z), facing));
	}

	private static int height(ServerWorld world, BlockPos around, Direction facing, int x, int z) {
		BlockPos at = at(around, facing, x, 0, z);
		return ground(world, at.getX(), at.getZ());
	}

	/** A slope to cut a camp into, with high ground behind it and an easy way in. Null if there is none within {@code reach} blocks. */
	public static Place findHillside(ServerWorld world, int x, int z, int reach) {
		Place best = null;
		int least = MOST_DUG + 1;
		for (int dx = -reach; dx <= reach; dx += 8) {
			for (int dz = -reach; dz <= reach; dz += 8) {
				if (!loaded(world, x + dx, z + dz, EDGE)) { continue; }
				for (Direction facing : Direction.Type.HORIZONTAL) {
					BlockPos around = new BlockPos(x + dx, 0, z + dz);
					int floor = height(world, around, facing, 0, 8);
					if (floor == NONE || !sheltered(world, around, facing, floor) || !wayUp(world, around, facing, floor)) { continue; }
					int dug = toDig(world, around, facing, floor);
					if (dug >= least || !nobodySleepsNear(world, around.withY(floor + 1))) { continue; }
					least = dug;
					best = new Place(around.withY(floor + 1), facing);
				}
			}
		}
		return best;
	}

	/** High ground behind it on most sides. */
	private static boolean sheltered(ServerWorld world, BlockPos around, Direction facing, int floor) {
		int high = 0;
		for (int[] behind : new int[][] {{0, -9}, {-4, -8}, {4, -8}, {-7, -5}, {7, -5}, {-9, -1}, {8, -1}}) {
			int there = height(world, around, facing, behind[0], behind[1]);
			if (there == NONE) { return false; }
			if (there >= floor + 3) { high++; }
		}
		return high >= 5;
	}

	/** One step at a time up to the entrance. */
	private static boolean wayUp(ServerWorld world, BlockPos around, Direction facing, int floor) {
		for (int x = -1; x <= 1; x++) {
			int last = floor;
			for (int z = 8; z <= 13; z++) {
				int there = height(world, around, facing, x, z);
				if (there == NONE || Math.abs(there - last) > 1) { return false; }
				last = there;
			}
		}
		return true;
	}

	/** How many blocks would have to go, or more than anybody would dig if this is no place for it. */
	private static int toDig(ServerWorld world, BlockPos around, Direction facing, int floor) {
		int dug = 0;
		int filled = 0;
		for (int x = -9; x <= 9; x++) {
			for (int z = -9; z <= 9; z++) {
				if (!CampPlan.inTerrace(new CampPlan.Column(x, z))) { continue; }
				BlockPos at = at(around, facing, x, 0, z);
				int height = ground(world, at.getX(), at.getZ());
				if (height == NONE || height > floor + DEEPEST || height < floor - 3) { return Integer.MAX_VALUE; }
				dug += Math.max(0, height - floor);
				filled += Math.max(0, floor - height);
				if (dug > MOST_DUG || filled > MOST_FILLED) { return Integer.MAX_VALUE; }
				for (int y = height; y >= floor; y--) {
					BlockPos pos = at.withY(y);
					BlockState state = world.getBlockState(pos);
					if (!earth(state) || state.getBlock() instanceof FallingBlock || wet(world, pos)) { return Integer.MAX_VALUE; }
				}
			}
		}
		return dug;
	}

	/** Anything the ground itself is made of. Blocks that only people make are not. */
	private static boolean earth(BlockState state) {
		return land(state) || state.isIn(BlockTags.COAL_ORES) || state.isIn(BlockTags.IRON_ORES) || state.isIn(BlockTags.COPPER_ORES)
				|| state.isOf(Blocks.CALCITE) || state.isOf(Blocks.DRIPSTONE_BLOCK) || state.isOf(Blocks.POWDER_SNOW) || state.isOf(Blocks.PACKED_ICE);
	}

	private static boolean wet(ServerWorld world, BlockPos pos) {
		for (Direction side : Direction.values()) {
			if (!world.getFluidState(pos.offset(side)).isEmpty()) { return true; }
		}
		return false;
	}

	/**
	 * Which way an entrance should look so that the least earth has to be moved for this camp, and that one can walk up to it.
	 *
	 * @param first where to start looking, so that not every camp on a plain looks the same way
	 */
	public static Direction facing(ServerWorld world, BlockPos middle, Blueprint print, int first) {
		Direction best = Direction.fromHorizontal(first);
		int least = Integer.MAX_VALUE;
		int floor = middle.getY() - 1;
		for (int i = 0; i < 4; i++) {
			Direction facing = Direction.fromHorizontal(first + i);
			int moved = 0;
			for (CampPlan.Step step : print.steps(CampPlan.Part.GROUND)) {
				for (CampPlan.Column column : step.columns()) {
					int off = Math.abs(height(world, middle, facing, column.x(), column.z()) - floor) - print.slope(column);
					moved += Math.max(0, off);
				}
			}
			for (Vec3d front : print.fronts()) {
				if (Math.abs(height(world, middle, facing, MathHelper.floor(front.x), MathHelper.floor(front.z)) - floor) > 2) { moved += 40; }
			}
			if (moved < least) {
				least = moved;
				best = facing;
			}
		}
		return best;
	}

	/**
	 * Marks out the site: fells what grows there and remembers how the land lies. A column that later looks different has
	 * been somebody else's business in the meantime, and nobody digs there any more.
	 */
	public static byte[] markOut(ServerWorld world, Place place, Blueprint print) {
		byte[] heights = new byte[(2 * print.reach() + 1) * (2 * print.reach() + 1)];
		java.util.Arrays.fill(heights, UNKNOWN);
		int floor = place.middle().getY() - 1;
		for (CampPlan.Step step : print.steps(CampPlan.Part.GROUND)) {
			for (CampPlan.Column column : step.columns()) {
				if (print.slope(column) == Blueprint.NATURAL) { continue; }
				BlockPos at = at(place.middle(), place.facing(), column.x(), 0, column.z());
				int height = ground(world, at.getX(), at.getZ());
				if (height == NONE || Math.abs(height - floor) > 100) { continue; }
				for (int y = world.getTopY(Heightmap.Type.WORLD_SURFACE, at.getX(), at.getZ()); y > height; y--) {
					BlockState state = world.getBlockState(at.withY(y));
					if (!state.isAir()) { world.setBlockState(at.withY(y), Blocks.AIR.getDefaultState(), CLEARING); }
				}
				heights[index(print, column)] = (byte) (height - floor);
			}
		}
		return heights;
	}

	private static int index(Blueprint print, CampPlan.Column at) { return (at.x() + print.reach()) * (2 * print.reach() + 1) + at.z() + print.reach(); }

	/** Grass and flowers, which nobody minds stepping on, or nothing at all. */
	private static boolean clear(BlockState state) {
		return state.getFluidState().isEmpty() && (state.isAir() || state.isReplaceable() || state.isIn(BlockTags.FLOWERS) || state.isIn(BlockTags.SAPLINGS));
	}

	/** Whether something neither nature nor these people put there is in one of the blocks around this one. */
	private static boolean besideSomebodysWork(ServerWorld world, BlockPos pos, Place place, Blueprint print) {
		for (BlockPos near : BlockPos.iterate(pos.add(-1, -1, -1), pos.add(1, 1, 1))) {
			BlockState state = world.getBlockState(near);
			if (!state.getFluidState().isEmpty() || state.getBlock() instanceof CampPieceBlock || state.getBlock() instanceof HeadStakeBlock
					|| state.isOf(Blocks.PACKED_MUD) || state.isOf(Blocks.BEDROCK)) { continue; }
			if (growth(state) || earth(state)) { continue; }
			// What belongs right there is theirs.
			if (print.expected(CampLayout.unturn(near.subtract(place.middle()), place.facing())) != state.getBlock()) { return true; }
		}
		return false;
	}

	private static void crumble(ServerWorld world, BlockPos pos, BlockState state, boolean seen) {
		if (seen) { world.syncWorldEvent(net.minecraft.world.WorldEvents.BLOCK_BROKEN, pos, Block.getRawIdFromState(state)); }
	}

	/**
	 * Digs or fills one column of the ground, at most {@code most} blocks at a time.
	 *
	 * @param heights what {@link #markOut} remembered; kept up to date
	 */
	public static Result level(ServerWorld world, Place place, Blueprint print, CampPlan.Column column, byte[] heights, int most, boolean seen) {
		int index = index(print, column);
		int slope = print.slope(column);
		if (slope == Blueprint.NATURAL || index >= heights.length || heights[index] == UNKNOWN) { return Result.LEFT_OUT; }
		BlockPos at = at(place.middle(), place.facing(), column.x(), 0, column.z());
		int floor = place.middle().getY() - 1;
		int height = floor + heights[index];
		BlockPos top = at.withY(height);
		BlockState natural = world.getBlockState(top);
		if (!earth(natural) || !clear(world.getBlockState(top.up())) || !clear(world.getBlockState(top.up(2))) || besideSomebodysWork(world, top.up(), place, print)
				|| !CrossedWorldModificationPolicy.canModifyAt(world, top, null) && seen) {
			heights[index] = UNKNOWN;
			return Result.LEFT_OUT;
		}
		int worn = print.worn(column);
		int wanted = Math.max(floor - slope, Math.min(floor + slope, height));
		boolean level = height == wanted;
		// Nothing to do here at all.
		if (level && worn == 0) { return Result.LEFT_OUT; }
		for (int moved = 0; height != wanted; moved++) {
			if (moved == most) { return Result.MORE; }
			BlockPos pos = at.withY(height > wanted ? height : height + 1);
			if (height > wanted) {
				BlockState state = world.getBlockState(pos);
				if (!earth(state) || wet(world, pos)) {
					heights[index] = UNKNOWN;
					return Result.LEFT_OUT;
				}
				for (int up = 2; up > 0; up--) { if (!world.getBlockState(pos.up(up)).isAir()) { world.setBlockState(pos.up(up), Blocks.AIR.getDefaultState(), CLEARING); } }
				world.setBlockState(pos, Blocks.AIR.getDefaultState(), CLEARING);
				crumble(world, pos, state, seen);
				height--;
			} else {
				if (seen && !world.getOtherEntities(null, new Box(pos), entity -> entity instanceof LivingEntity).isEmpty()) { return Result.OCCUPIED; }
				world.setBlockState(pos, Blocks.DIRT.getDefaultState(), QUIET);
				crumble(world, pos, Blocks.DIRT.getDefaultState(), seen);
				height++;
			}
			heights[index] = (byte) (height - floor);
		}
		BlockState surface = worn == 0 ? natural : print.design().isEmpty() ? trodden(world, column, Math.hypot(column.x(), column.z()), natural) : trodden(at, worn, natural);
		if (!surface.isAir()) { world.setBlockState(at.withY(wanted), surface, QUIET); }
		if (seen) { crumble(world, at.withY(wanted), surface, true); }
		return level ? Result.TRODDEN : Result.DONE;
	}

	/** On the plan the way in is to the south. */
	private static BlockState trodden(ServerWorld world, CampPlan.Column at, double out, BlockState natural) {
		return trodden(world, at.x(), at.z(), out, natural, Direction.SOUTH);
	}

	/** What feet have made of the ground: hardly anything, a path, or mud. Always the same in the same place. */
	private static BlockState trodden(BlockPos at, int worn, BlockState natural) {
		int roll = Math.floorMod((int) (MathHelper.hashCode(at.getX(), 7, at.getZ()) >> 8), 100);
		if (!natural.isIn(BlockTags.DIRT)) { return worn == 3 && roll < 45 || worn == 2 && roll < 25 ? Blocks.PACKED_MUD.getDefaultState() : natural; }
		return switch (worn) {
			case 1 -> roll < 40 ? natural : roll < 82 ? Blocks.COARSE_DIRT.getDefaultState() : Blocks.ROOTED_DIRT.getDefaultState();
			case 2 -> roll < 72 ? Blocks.COARSE_DIRT.getDefaultState() : roll < 86 ? Blocks.ROOTED_DIRT.getDefaultState() : Blocks.PACKED_MUD.getDefaultState();
			default -> roll < 62 ? Blocks.PACKED_MUD.getDefaultState() : Blocks.COARSE_DIRT.getDefaultState();
		};
	}

	/** Whether that piece stands there, whatever has become of it: a door may be open and a fire out. */
	private static boolean stands(ServerWorld world, Place place, BuildPiece piece) {
		if (piece instanceof CampLayout.Piece part) {
			BlockPos pos = place.middle().add(CampLayout.turn(piece.at(), place.facing()));
			BlockState there = world.getBlockState(pos);
			return there.getBlock() instanceof CampPieceBlock block && block.piece(there) == part && block.origin(pos, there).equals(place.middle());
		}
		for (BuildPiece.Cell cell : piece.cells(place.facing())) {
			if (!world.getBlockState(place.middle().add(CampLayout.turn(cell.at(), place.facing()))).isOf(cell.state().getBlock())) { return false; }
		}
		return true;
	}

	/** Puts up a whole structure at once, with nobody living in it. Returns how many steps could not be done here. */
	public static int raise(ServerWorld world, Place place, Blueprint print) {
		byte[] heights = markOut(world, place, print);
		int missing = 0;
		for (CampPlan.Step step : print.steps()) {
			boolean done = true;
			for (int cell = 0; cell < step.cells(); cell++) {
				Result result;
				do {
					result = switch (step.part()) {
						case GROUND -> level(world, place, print, step.columns().get(cell), heights, 64, false);
						case SCREEN -> plantScreen(world, place, print, step.columns().get(cell), false);
						default -> put(world, place, print, step.pieces().get(cell), false);
					};
				} while (result == Result.MORE);
				done &= !step.pieces().isEmpty() ? result == Result.DONE : result != Result.OCCUPIED;
			}
			if (!done) { missing++; }
		}
		plantStakes(world, place, print);
		lightFire(world, place, print, true);
		return missing;
	}

	/** Puts up one piece, all of it or nothing. {@code seen} is somebody's handiwork in front of everybody; otherwise it was done some time ago. */
	public static Result put(ServerWorld world, Place place, Blueprint print, BuildPiece piece, boolean seen) {
		BlockPos pos = place.middle().add(CampLayout.turn(piece.at(), place.facing()));
		if (stands(world, place, piece)) { return Result.DONE; }
		List<BuildPiece.Cell> cells = piece.cells(place.facing());
		boolean linked = !(piece instanceof CampLayout.Piece);
		for (int i = 0; i < cells.size(); i++) {
			BlockPos at = place.middle().add(CampLayout.turn(cells.get(i).at(), place.facing()));
			if (!clear(world.getBlockState(at)) || besideSomebodysWork(world, at, place, print) || seen && !CrossedWorldModificationPolicy.canModifyAt(world, at, null)) { return Result.LEFT_OUT; }
			// The other half of a door or a bed only has to fit the first one.
			if (linked && i == 0 && !cells.get(i).state().canPlaceAt(world, at)) { return Result.LEFT_OUT; }
		}
		for (BuildPiece.Cell cell : cells) {
			BlockPos at = place.middle().add(CampLayout.turn(cell.at(), place.facing()));
			VoxelShape shape = cell.state().getCollisionShape(world, at);
			if (!shape.isEmpty() && !world.doesNotIntersectEntities(null, shape.offset(at.getX(), at.getY(), at.getZ()))) { return Result.OCCUPIED; }
		}
		for (BuildPiece.Cell cell : cells) {
			BlockPos at = place.middle().add(CampLayout.turn(cell.at(), place.facing()));
			BlockState state = seen && cell.state().contains(Properties.LIT) ? cell.state().with(Properties.LIT, false) : cell.state();
			world.setBlockState(at, state, QUIET);
			// What is put up before somebody's eyes is empty until somebody puts something into it.
			if (!seen && world.getBlockEntity(at) instanceof CampCrateBlockEntity crate) { crate.setLootTable(LOOT, world.getRandom().nextLong()); }
		}
		if (linked) {
			// Fences reach for each other once all of it is there.
			for (BuildPiece.Cell cell : cells) {
				BlockPos at = place.middle().add(CampLayout.turn(cell.at(), place.facing()));
				BlockState state = world.getBlockState(at);
				world.setBlockState(at, Block.postProcessState(state, world, at), QUIET);
				world.getBlockState(at).updateNeighbors(world, at, Block.NOTIFY_LISTENERS);
			}
		}
		BlockState wanted = world.getBlockState(pos);
		if (seen) {
			var sound = wanted.getSoundGroup();
			world.playSound(null, pos, sound.getPlaceSound(), net.minecraft.sound.SoundCategory.BLOCKS, 0.7F, sound.getPitch() * (0.75F + world.getRandom().nextFloat() * 0.2F));
			world.spawnParticles(new net.minecraft.particle.BlockStateParticleEffect(net.minecraft.particle.ParticleTypes.BLOCK, Blocks.OAK_PLANKS.getDefaultState()),
					pos.getX() + 0.5D, pos.getY() + 0.5D, pos.getZ() + 0.5D, 5, 0.3D, 0.3D, 0.3D, 0.0D);
		}
		return Result.DONE;
	}

	/** Whoever stands where this is to go. */
	public static List<Entity> inTheWay(ServerWorld world, Place place, BuildPiece piece) {
		Box all = null;
		for (BlockPos cell : piece.covers()) {
			Box box = new Box(place.middle().add(CampLayout.turn(cell, place.facing())));
			all = all == null ? box : all.union(box);
		}
		return world.getOtherEntities(null, all, entity -> entity instanceof LivingEntity);
	}

	/** A bush, or whatever passes for one here. */
	public static Result plantScreen(ServerWorld world, Place place, Blueprint print, CampPlan.Column column, boolean seen) {
		BlockPos at = at(place.middle(), place.facing(), column.x(), 0, column.z());
		int height = ground(world, at.getX(), at.getZ());
		if (height == NONE || Math.abs(height - place.middle().getY()) > 6) { return Result.LEFT_OUT; }
		BlockPos foot = at.withY(height + 1);
		boolean dry = !world.getBlockState(foot.down()).isIn(BlockTags.DIRT);
		BlockState bush = Blocks.OAK_LEAVES.getDefaultState().with(LeavesBlock.PERSISTENT, true);
		for (int up = 0; up < (Math.floorMod(column.x() * 5 + column.z(), 4) == 0 ? 1 : 2); up++) {
			BlockPos pos = foot.up(up);
			if (!clear(world.getBlockState(pos)) || besideSomebodysWork(world, pos, place, print) || seen && !CrossedWorldModificationPolicy.canModifyAt(world, pos, null)) { return Result.LEFT_OUT; }
			if (!world.getOtherEntities(null, new Box(pos), entity -> entity instanceof LivingEntity).isEmpty()) { return Result.OCCUPIED; }
			if (dry && !Blocks.DEAD_BUSH.getDefaultState().canPlaceAt(world, pos)) { return up == 0 ? Result.LEFT_OUT : Result.DONE; }
			world.setBlockState(pos, dry ? Blocks.DEAD_BUSH.getDefaultState() : bush, QUIET);
			if (seen) { world.playSound(null, pos, net.minecraft.sound.SoundEvents.BLOCK_GRASS_PLACE, net.minecraft.sound.SoundCategory.BLOCKS, 0.7F, 0.8F); }
		}
		return Result.DONE;
	}

	/** The stakes at the way in, once the fence is up. */
	public static void plantStakes(ServerWorld world, Place place, Blueprint print) {
		for (int i = 0; i < print.stakes().size(); i++) {
			BlockPos pos = at(place.middle(), place.facing(), print.stakes().get(i).x(), 0, print.stakes().get(i).z());
			if (!besideSomebodysWork(world, pos, place, print)) {
				HeadStakeBlock.plant(world, pos, place.facing(), i % 2 == 0 ? HeadStakeBlock.Style.FRESH : HeadStakeBlock.Style.OLD, null);
			}
		}
	}

	/** Lights or puts out the fire of any camp. Returns false when there is nothing to do, or nothing left to do it with. */
	public static boolean lightFire(ServerWorld world, Place place, Blueprint print, boolean lit) {
		if (print.design().isEmpty()) { return lightFire(world, place.middle(), place.facing(), lit); }
		if (print.fire() == null) { return false; }
		BlockPos pos = place.middle().add(CampLayout.turn(print.fire(), place.facing()));
		BlockState state = world.getBlockState(pos);
		if (!(state.getBlock() instanceof CampfireBlock) || state.get(CampfireBlock.LIT) == lit || lit && !CampfireBlock.canBeLit(state)) { return false; }
		if (!lit) { CampfireBlock.extinguish(null, world, pos, state); }
		return world.setBlockState(pos, state.with(CampfireBlock.LIT, lit));
	}

	public static boolean burning(ServerWorld world, Place place, Blueprint print) {
		if (print.design().isEmpty()) { return burning(world, place.middle(), place.facing()); }
		return print.fire() != null && CampfireBlock.isLitCampfire(world.getBlockState(place.middle().add(CampLayout.turn(print.fire(), place.facing()))));
	}

	/** Lights the fire if it is out. Returns false when it burns already or somebody has torn it down. */
	public static boolean lightFire(ServerWorld world, BlockPos middle, Direction facing, boolean lit) {
		for (int part = 0; part < CampLayout.count(CampLayout.Kind.FIRE); part++) {
			BlockPos pos = middle.add(CampLayout.turn(CampLayout.piece(CampLayout.Kind.FIRE, part).at(), facing));
			BlockState state = world.getBlockState(pos);
			if (state.getBlock() instanceof CampPieceBlock.Fire fire && state.get(CampPieceBlock.Fire.LIT) != lit) {
				fire.setLit(world, pos, state, lit);
				return true;
			}
		}
		return false;
	}

	public static boolean burning(ServerWorld world, BlockPos middle, Direction facing) {
		BlockState state = world.getBlockState(middle.add(CampLayout.turn(BlockPos.ORIGIN, facing)));
		return state.getBlock() instanceof CampPieceBlock.Fire && state.get(CampPieceBlock.Fire.LIT);
	}
}
