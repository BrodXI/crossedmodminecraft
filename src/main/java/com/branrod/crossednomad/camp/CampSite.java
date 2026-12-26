package com.branrod.crossednomad.camp;

import com.branrod.crossednomad.CrossedNomad;
import com.branrod.crossednomad.marking.HeadStakeBlock;

import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.loot.LootTable;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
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
	private static final int EDGE = 13;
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
	public static BlockPos find(ServerWorld world, int x, int z, int reach) {
		BlockPos best = null;
		int least = Integer.MAX_VALUE;
		for (int dx = -reach; dx <= reach; dx += 8) {
			for (int dz = -reach; dz <= reach; dz += 8) {
				if (!loaded(world, x + dx, z + dz)) { continue; }
				int middle = ground(world, x + dx, z + dz);
				if (middle == NONE) { continue; }
				int rough = (Math.abs(dx) + Math.abs(dz)) / 8;
				for (int i = 0; i < 16 && rough < least; i++) {
					double angle = i * Math.PI / 8.0D;
					double out = i % 2 == 0 ? 9.0D : 5.0D;
					int there = ground(world, x + dx + (int) Math.round(Math.cos(angle) * out), z + dz + (int) Math.round(Math.sin(angle) * out));
					rough += there == NONE || Math.abs(there - middle) > UNEVEN ? 1000 : 3 * Math.abs(there - middle);
				}
				if (rough >= least || rough >= 1000) { continue; }
				BlockPos middleOfCamp = new BlockPos(x + dx, middle + 1, z + dz);
				if (!fits(world, middleOfCamp)) { continue; }
				least = rough;
				best = middleOfCamp;
			}
		}
		return best;
	}

	private static boolean loaded(ServerWorld world, int x, int z) {
		for (int cx = x - EDGE - 1 >> 4; cx <= x + EDGE + 1 >> 4; cx++) {
			for (int cz = z - EDGE - 1 >> 4; cz <= z + EDGE + 1 >> 4; cz++) {
				if (!world.isChunkLoaded(ChunkPos.toLong(cx, cz)) || world.getChunk(cx, cz).getInhabitedTime() > LIVED_IN) { return false; }
			}
		}
		return true;
	}

	/** Every column is land, near enough to one height, with nothing but nature on it, and nobody sleeps nearby. */
	private static boolean fits(ServerWorld world, BlockPos middle) {
		for (int dx = -EDGE; dx <= EDGE; dx++) {
			for (int dz = -EDGE; dz <= EDGE; dz++) {
				if (dx * dx + dz * dz > EDGE * EDGE) { continue; }
				int height = ground(world, middle.getX() + dx, middle.getZ() + dz);
				if (height == NONE || Math.abs(height - middle.getY() + 1) > UNEVEN + 1) { return false; }
			}
		}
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

	/** Clears and levels the ground and puts the camp up. {@code middle} comes from {@link #find}. */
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
