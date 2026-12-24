package com.branrod.crossednomad.population;

import com.branrod.crossednomad.util.CrossedNavigationHelper;

import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.Heightmap;
import net.minecraft.world.LightType;
import net.minecraft.world.RaycastContext;
import net.minecraft.world.poi.PointOfInterestStorage;
import net.minecraft.world.poi.PointOfInterestTypes;

/** Where somebody can come into view without ever having popped into existence in front of a player or in their home. */
final class HiddenGround {
	/** An entity farther away than this is not even sent to the client. */
	private static final double TRACKED_RANGE = 128.0D;
	private static final double ALWAYS_COVERED = 80.0D;
	private static final int BED_DISTANCE = 48;

	private HiddenGround() {
	}

	/** Open natural ground at this column, or null. Floors, roofs and platforms are never natural ground. */
	static BlockPos at(ServerWorld world, int x, int z) {
		if (!world.isChunkLoaded(ChunkPos.toLong(x >> 4, z >> 4))) { return null; }
		BlockPos feet = new BlockPos(x, world.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, x, z), z);
		return natural(world.getBlockState(feet.down())) && CrossedNavigationHelper.isValidGroundPos(world, feet)
				&& world.shouldTickEntity(feet) ? feet : null;
	}

	private static boolean natural(BlockState floor) {
		return floor.isIn(BlockTags.DIRT) || floor.isIn(BlockTags.SAND) || floor.isIn(BlockTags.BASE_STONE_OVERWORLD)
				|| floor.isIn(BlockTags.TERRACOTTA) || floor.isIn(BlockTags.SNOW) || floor.isOf(Blocks.GRAVEL) || floor.isOf(Blocks.DIRT_PATH)
				|| floor.isOf(Blocks.SANDSTONE) || floor.isOf(Blocks.RED_SANDSTONE) || floor.isOf(Blocks.CLAY);
	}

	/** Somebody's lit, slept-in place. */
	static boolean nearHome(ServerWorld world, BlockPos pos) {
		return world.getLightLevel(LightType.BLOCK, pos) > 7
				|| world.getPointOfInterestStorage().getInCircle(type -> type.matchesKey(PointOfInterestTypes.HOME), pos, BED_DISTANCE,
						PointOfInterestStorage.OccupationStatus.ANY).findAny().isPresent();
	}

	static boolean unseen(ServerWorld world, BlockPos feet, double minimumDistance) {
		for (ServerPlayerEntity player : world.getPlayers()) {
			if (player.isSpectator()) { continue; }
			double distance = Math.sqrt(player.squaredDistanceTo(feet.getX() + 0.5D, feet.getY(), feet.getZ() + 0.5D));
			if (distance < minimumDistance) { return false; }
			if (distance >= TRACKED_RANGE) { continue; }
			Vec3d eyes = player.getEyePos();
			Vec3d head = new Vec3d(feet.getX() + 0.5D, feet.getY() + 1.95D, feet.getZ() + 0.5D);
			// Close by they must be behind something; farther out it is enough that nobody is looking that way.
			boolean looking = distance < ALWAYS_COVERED || player.getRotationVec(1.0F).dotProduct(head.subtract(eyes).normalize()) > 0.2D;
			if (looking && (clear(world, player, eyes, head) || clear(world, player, eyes, head.subtract(0.0D, 0.3D, 0.0D))
					|| clear(world, player, eyes, head.subtract(0.0D, 1.0D, 0.0D)))) {
				return false;
			}
		}
		return true;
	}

	private static boolean clear(ServerWorld world, ServerPlayerEntity player, Vec3d from, Vec3d to) {
		return world.raycast(new RaycastContext(from, to, RaycastContext.ShapeType.VISUAL,
				RaycastContext.FluidHandling.NONE, player)).getType() == HitResult.Type.MISS;
	}
}
