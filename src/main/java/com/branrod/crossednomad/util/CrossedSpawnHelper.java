package com.branrod.crossednomad.util;

import java.util.Optional;

import com.branrod.crossednomad.entity.AbstractCrossedEntity;
import com.branrod.crossednomad.pressure.PressureSettings;

import net.minecraft.block.BlockState;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.SpawnReason;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.Heightmap;

public final class CrossedSpawnHelper {
	private static final int SPAWN_SEARCH_ATTEMPTS = 48;
	private static final int MEMBER_SEARCH_ATTEMPTS = 12;
	private static final double FRONT_VIEW_DOT_LIMIT = 0.25D;

	private CrossedSpawnHelper() {
	}

	public static Optional<BlockPos> findHuntingPartySpawn(ServerWorld world, ServerPlayerEntity player, BlockPos targetPos, Random random) {
		return findEventSpawn(
				world,
				player,
				targetPos,
				random,
				PressureSettings.getHuntingPartyMinSpawnDistance(),
				PressureSettings.getHuntingPartyMaxSpawnDistance());
	}

	public static Optional<BlockPos> findRaidSpawn(ServerWorld world, ServerPlayerEntity player, BlockPos targetPos, Random random) {
		return findEventSpawn(
				world,
				player,
				targetPos,
				random,
				PressureSettings.getRaidMinSpawnDistance(),
				PressureSettings.getRaidMaxSpawnDistance());
	}

	private static Optional<BlockPos> findEventSpawn(
			ServerWorld world,
			ServerPlayerEntity player,
			BlockPos targetPos,
			Random random,
			int minDistance,
			int maxDistance) {
		BlockPos bestPos = null;
		int bestScore = Integer.MIN_VALUE;

		for (int attempt = 0; attempt < SPAWN_SEARCH_ATTEMPTS; attempt++) {
			double angle = random.nextDouble() * MathHelper.TAU;
			int distance = random.nextBetween(minDistance, maxDistance);
			int x = targetPos.getX() + MathHelper.floor(Math.cos(angle) * distance);
			int z = targetPos.getZ() + MathHelper.floor(Math.sin(angle) * distance);

			if (!isChunkLoadedAt(world, x, z)) {
				continue;
			}

			BlockPos candidate = getSurfacePos(world, x, z);

			if (!isValidHuntingSpawn(world, candidate) || isTooCloseToAnyPlayer(world, candidate, minDistance)) {
				continue;
			}

			if (isInFrontOfPlayer(player, candidate)) {
				continue;
			}

			int score = scoreCandidate(world, candidate, player, targetPos, maxDistance);

			if (score > bestScore) {
				bestScore = score;
				bestPos = candidate;
			}
		}

		return Optional.ofNullable(bestPos);
	}

	public static Optional<BlockPos> findNearbyMemberSpawn(ServerWorld world, BlockPos origin, Random random) {
		for (int attempt = 0; attempt < MEMBER_SEARCH_ATTEMPTS; attempt++) {
			int x = origin.getX() + random.nextBetween(-5, 5);
			int z = origin.getZ() + random.nextBetween(-5, 5);

			if (!isChunkLoadedAt(world, x, z)) {
				continue;
			}

			BlockPos candidate = getSurfacePos(world, x, z);

			if (isValidHuntingSpawn(world, candidate)) {
				return Optional.of(candidate);
			}
		}

		return isValidHuntingSpawn(world, origin) ? Optional.of(origin) : Optional.empty();
	}

	public static AbstractCrossedEntity spawnCrossed(
			ServerWorld world,
			EntityType<? extends AbstractCrossedEntity> entityType,
			BlockPos pos,
			BlockPos investigationTarget,
			Random random) {
		return spawnCrossed(world, entityType, pos, investigationTarget, random, 3600L + random.nextInt(2400));
	}

	public static AbstractCrossedEntity spawnCrossed(
			ServerWorld world,
			EntityType<? extends AbstractCrossedEntity> entityType,
			BlockPos pos,
			BlockPos investigationTarget,
			Random random,
			long investigationDurationTicks) {
		AbstractCrossedEntity entity = entityType.create(world);

		if (entity == null) {
			return null;
		}

		entity.refreshPositionAndAngles(pos.getX() + 0.5D, pos.getY(), pos.getZ() + 0.5D, random.nextFloat() * 360.0F, 0.0F);
		entity.initialize(world, world.getLocalDifficulty(pos), SpawnReason.EVENT, null);
		entity.setHuntingPartyInvestigationTarget(investigationTarget, Math.max(200L, investigationDurationTicks));
		entity.setPersistent();

		return world.spawnEntity(entity) ? entity : null;
	}

	public static BlockPos getSurfacePos(ServerWorld world, int x, int z) {
		int y = world.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, x, z);
		return new BlockPos(x, y, z);
	}

	private static boolean isValidHuntingSpawn(ServerWorld world, BlockPos feet) {
		ChunkPos chunk = new ChunkPos(feet);

		if (!world.isChunkLoaded(chunk.toLong()) || !world.getWorldBorder().contains(feet)) {
			return false;
		}

		if (isInsideGeneratedStructure(world, feet) || hasSolidRoof(world, feet)) {
			return false;
		}

		BlockState feetState = world.getBlockState(feet);
		BlockState headState = world.getBlockState(feet.up());
		BlockState floorState = world.getBlockState(feet.down());

		return feet.getY() > world.getBottomY()
				&& feetState.getCollisionShape(world, feet).isEmpty()
				&& headState.getCollisionShape(world, feet.up()).isEmpty()
				&& feetState.getFluidState().isEmpty()
				&& headState.getFluidState().isEmpty()
				&& floorState.getFluidState().isEmpty()
				&& !floorState.getCollisionShape(world, feet.down()).isEmpty();
	}

	private static boolean isInsideGeneratedStructure(ServerWorld world, BlockPos pos) {
		return world.getStructureAccessor().getStructureContaining(pos, entry -> true).hasChildren();
	}

	private static boolean hasSolidRoof(ServerWorld world, BlockPos feet) {
		for (int offset = 2; offset <= 8; offset++) {
			BlockPos pos = feet.up(offset);
			BlockState state = world.getBlockState(pos);

			if (!state.getCollisionShape(world, pos).isEmpty() && !state.isIn(BlockTags.LEAVES)) {
				return true;
			}
		}

		return false;
	}

	private static boolean isChunkLoadedAt(ServerWorld world, int x, int z) {
		return world.isChunkLoaded(new ChunkPos(x >> 4, z >> 4).toLong());
	}

	private static boolean isTooCloseToAnyPlayer(ServerWorld world, BlockPos pos, int minDistance) {
		double minDistanceSquared = minDistance * minDistance;

		for (ServerPlayerEntity player : world.getPlayers()) {
			if (!player.isSpectator() && player.squaredDistanceTo(pos.getX() + 0.5D, pos.getY(), pos.getZ() + 0.5D) < minDistanceSquared) {
				return true;
			}
		}

		return false;
	}

	private static boolean isInFrontOfPlayer(ServerPlayerEntity player, BlockPos pos) {
		Vec3d look = player.getRotationVec(1.0F).normalize();
		Vec3d toCandidate = Vec3d.ofCenter(pos).subtract(player.getEyePos()).normalize();
		return look.dotProduct(toCandidate) > FRONT_VIEW_DOT_LIMIT;
	}

	private static int scoreCandidate(ServerWorld world, BlockPos pos, ServerPlayerEntity player, BlockPos targetPos, int maxTargetDistance) {
		int score = 0;
		int light = world.getLightLevel(pos);

		score += Math.max(0, 15 - light) * 2;

		if (!world.isSkyVisibleAllowingSea(pos)) {
			score += 20;
		}

		double playerDistanceSquared = player.squaredDistanceTo(pos.getX() + 0.5D, pos.getY(), pos.getZ() + 0.5D);
		double targetDistanceSquared = pos.getSquaredDistance(targetPos);
		score += Math.min(20, (int) (Math.sqrt(playerDistanceSquared) / 4.0D));
		score -= Math.max(0, (int) ((Math.sqrt(targetDistanceSquared) - maxTargetDistance) / 8.0D));

		return score;
	}
}
