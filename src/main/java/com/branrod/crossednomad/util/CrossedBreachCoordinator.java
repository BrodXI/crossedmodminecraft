package com.branrod.crossednomad.util;

import java.util.ArrayList;
import java.util.Optional;
import java.util.UUID;

import com.branrod.crossednomad.entity.AbstractCrossedEntity;
import com.branrod.crossednomad.pressure.PressureSettings;

import net.minecraft.entity.LivingEntity;
import net.minecraft.registry.RegistryKey;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.World;

public final class CrossedBreachCoordinator {
	private static final int CLAIM_TTL_TICKS = 45;
	private static final double MAX_OBJECTIVE_DISTANCE_SQUARED = 64.0D;
	private static final ArrayList<BreachClaim> CLAIMS = new ArrayList<>();

	private CrossedBreachCoordinator() {
	}

	public static Optional<BlockPos> findNearbyBreach(AbstractCrossedEntity mob, LivingEntity target) {
		return findNearbyBreach(mob, target.getBlockPos());
	}

	public static Optional<BlockPos> findNearbyBreach(AbstractCrossedEntity mob, BlockPos objectivePos) {
		return findNearbyBreachJob(mob, objectivePos).map(NearbyBreach::blockPos);
	}

	public static Optional<NearbyBreach> findNearbyBreachJob(AbstractCrossedEntity mob, BlockPos objectivePos) {
		if (!PressureSettings.isGroupBreachAssistEnabled()) {
			return Optional.empty();
		}

		cleanup(mob.getWorld());

		if (mob.getRandom().nextFloat() > mob.getEffectiveBreachCoordinationChance()) {
			return Optional.empty();
		}

		World world = mob.getWorld();
		RegistryKey<World> dimension = world.getRegistryKey();
		double maxMobDistance = mob.getEffectiveBreachCoordinationRange() * mob.getEffectiveBreachCoordinationRange();
		BreachClaim bestClaim = null;
		double bestScore = Double.MAX_VALUE;

		for (BreachClaim claim : CLAIMS) {
			if (!claim.dimension().equals(dimension) || claim.owner().equals(mob.getUuid())) {
				continue;
			}

			if (!isLoaded(world, claim.pos())) {
				continue;
			}

			double mobDistance = claim.pos().getSquaredDistance(mob.getBlockPos());
			double objectiveDistance = claim.objectivePos().getSquaredDistance(objectivePos);

			if (mobDistance > maxMobDistance || objectiveDistance > MAX_OBJECTIVE_DISTANCE_SQUARED) {
				continue;
			}

			if (CrossedBlockBreakHelper.getBreakTier(world, claim.pos(), mob.canBreakMediumBlocks()) == CrossedBlockBreakHelper.BreakTier.NONE) {
				continue;
			}

			double score = mobDistance + objectiveDistance * 0.6D;

			if (score < bestScore) {
				bestScore = score;
				bestClaim = claim;
			}
		}

		return bestClaim == null
				? Optional.empty()
				: Optional.of(new NearbyBreach(bestClaim.pos(), bestClaim.objectivePos(), bestClaim.jobType()));
	}

	public static void claim(AbstractCrossedEntity mob, BlockPos pos) {
		claim(mob, pos, pos, "legacy");
	}

	public static void claim(AbstractCrossedEntity mob, BlockPos pos, BlockPos routeFoot, BlockPos objectivePos) {
		claim(mob, pos, objectivePos, "route_blocker");
	}

	public static void claim(AbstractCrossedEntity mob, BlockPos pos, BlockPos objectivePos, String jobType) {
		if (!PressureSettings.isGroupBreachAssistEnabled()) {
			return;
		}

		World world = mob.getWorld();
		UUID owner = mob.getUuid();
		RegistryKey<World> dimension = world.getRegistryKey();
		long expiresAt = world.getTime() + CLAIM_TTL_TICKS;

		CLAIMS.removeIf(claim -> claim.owner().equals(owner));
		CLAIMS.add(new BreachClaim(
				dimension,
				pos.toImmutable(),
				objectivePos.toImmutable(),
				jobType == null ? "unknown" : jobType,
				owner,
				expiresAt));
	}

	public static void release(AbstractCrossedEntity mob) {
		UUID owner = mob.getUuid();
		CLAIMS.removeIf(claim -> claim.owner().equals(owner));
	}

	public static void clear() {
		CLAIMS.clear();
	}

	public static int countNearbyBreakers(World world, BlockPos pos, int radius) {
		if (!PressureSettings.isGroupBreachAssistEnabled()) {
			return 1;
		}

		cleanup(world);

		RegistryKey<World> dimension = world.getRegistryKey();
		double maxDistance = radius * radius;
		int count = 0;

		for (BreachClaim claim : CLAIMS) {
			if (claim.dimension().equals(dimension) && claim.pos().getSquaredDistance(pos) <= maxDistance) {
				count++;
			}
		}

		return count;
	}

	private static void cleanup(World world) {
		long time = world.getTime();
		CLAIMS.removeIf(claim -> claim.expiresAt() <= time);
	}

	private static boolean isLoaded(World world, BlockPos pos) {
		return !(world instanceof ServerWorld serverWorld) || serverWorld.isChunkLoaded(new ChunkPos(pos).toLong());
	}

	public record NearbyBreach(BlockPos blockPos, BlockPos objectivePos, String jobType) {
	}

	private record BreachClaim(RegistryKey<World> dimension, BlockPos pos, BlockPos objectivePos, String jobType, UUID owner, long expiresAt) {
	}
}
