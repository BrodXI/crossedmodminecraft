package com.branrod.crossednomad.entity.ai;

import java.util.EnumSet;
import java.util.Optional;

import com.branrod.crossednomad.entity.AbstractCrossedEntity;
import com.branrod.crossednomad.entity.HunterCrossedEntity;
import com.branrod.crossednomad.entity.NamedCrewCrossedEntity;
import com.branrod.crossednomad.util.CrossedBlockBreakHelper;
import com.branrod.crossednomad.util.CrossedNavigationHelper;
import com.branrod.crossednomad.village.VillagePressureManager;

import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.entity.ai.goal.Goal;
import net.minecraft.entity.ai.pathing.Path;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.random.Random;

public class VillagerFleeCrossedGoal extends Goal {
	private static final double NORMAL_NOTICE_RANGE = 24.0D;
	private static final double HUNTER_NOTICE_RANGE = 32.0D;
	private static final double LEADER_NOTICE_RANGE = 40.0D;
	private static final double PANIC_DISTANCE_SQUARED = 64.0D;
	private static final double WALL_AWARE_DISTANCE_SQUARED = 144.0D;
	private static final int SCAN_INTERVAL_TICKS = 20;
	private static final int SHELTER_RADIUS = 16;
	private static final int SHELTER_VERTICAL_RADIUS = 4;
	private static final int AWAY_SEARCH_ATTEMPTS = 32;
	private static final int CONTINUE_THREAT_SCAN_INTERVAL_TICKS = 40;
	private static final int MAX_SHELTER_ANCHORS_CHECKED = 96;
	private static final int MAX_SHELTER_PATH_CHECKS = 24;
	private static final int MAX_FLEE_TICKS = 160;
	private static final double FLEE_SPEED = 0.55D;
	private static final double PANIC_SPEED = 0.72D;
	private static final double ARRIVAL_DISTANCE_SQUARED = 4.0D;

	private final VillagerEntity villager;
	private AbstractCrossedEntity threat;
	private BlockPos fleeTarget;
	private long nextScanTick;
	private long nextContinueThreatScanTick;
	private int fleeTicks;
	private boolean panic;

	public VillagerFleeCrossedGoal(VillagerEntity villager) {
		this.villager = villager;
		this.setControls(EnumSet.of(Control.MOVE, Control.LOOK));
	}

	@Override
	public boolean canStart() {
		if (!(this.villager.getWorld() instanceof ServerWorld world) || this.villager.isBaby()) {
			return false;
		}

		long worldTime = world.getTime();

		if (worldTime < this.nextScanTick) {
			return false;
		}

		this.nextScanTick = worldTime + SCAN_INTERVAL_TICKS + this.villager.getRandom().nextInt(20);
		this.threat = findNearestThreat(world).orElse(null);

		if (this.threat == null) {
			return false;
		}

		this.panic = this.villager.squaredDistanceTo(this.threat) <= PANIC_DISTANCE_SQUARED;
		VillagePressureManager.tryWarnFromVillager(this.villager, this.threat);
		this.fleeTarget = findShelterTarget(world).orElseGet(() -> findAwayTarget(world).orElse(null));
		return this.fleeTarget != null;
	}

	@Override
	public boolean shouldContinue() {
		if (!(this.villager.getWorld() instanceof ServerWorld)
				|| this.fleeTarget == null
				|| this.fleeTicks > MAX_FLEE_TICKS) {
			return false;
		}

		if (this.villager.squaredDistanceTo(
				this.fleeTarget.getX() + 0.5D,
				this.fleeTarget.getY(),
				this.fleeTarget.getZ() + 0.5D) <= ARRIVAL_DISTANCE_SQUARED) {
			return false;
		}

		if (!this.villager.getNavigation().isIdle()) {
			return true;
		}

		if (this.threat != null && this.threat.isAlive()
				&& this.villager.squaredDistanceTo(this.threat) <= LEADER_NOTICE_RANGE * LEADER_NOTICE_RANGE) {
			return true;
		}

		ServerWorld world = (ServerWorld) this.villager.getWorld();
		long worldTime = world.getTime();

		if (worldTime < this.nextContinueThreatScanTick) {
			return false;
		}

		this.nextContinueThreatScanTick = worldTime + CONTINUE_THREAT_SCAN_INTERVAL_TICKS + this.villager.getRandom().nextInt(20);
		return findNearestThreat(world).isPresent();
	}

	@Override
	public void start() {
		this.fleeTicks = 0;
		this.nextContinueThreatScanTick = this.villager.getWorld().getTime() + CONTINUE_THREAT_SCAN_INTERVAL_TICKS;
		moveToTarget();
	}

	@Override
	public void stop() {
		this.threat = null;
		this.fleeTarget = null;
		this.nextContinueThreatScanTick = 0L;
		this.fleeTicks = 0;
		this.panic = false;
	}

	@Override
	public void tick() {
		this.fleeTicks++;

		if (this.threat != null && this.threat.isAlive()) {
			this.villager.getLookControl().lookAt(this.threat, 20.0F, 20.0F);
		}

		if (this.fleeTicks % 40 == 0 && this.villager.getWorld() instanceof ServerWorld world) {
			findNearestThreat(world).ifPresent(crossed -> {
				this.threat = crossed;
				this.panic = this.villager.squaredDistanceTo(crossed) <= PANIC_DISTANCE_SQUARED;
			});
		}

		if (this.villager.getNavigation().isIdle()) {
			moveToTarget();
		}
	}

	private Optional<AbstractCrossedEntity> findNearestThreat(ServerWorld world) {
		Box searchBox = this.villager.getBoundingBox().expand(LEADER_NOTICE_RANGE, 8.0D, LEADER_NOTICE_RANGE);
		AbstractCrossedEntity closest = null;
		double closestDistance = Double.MAX_VALUE;

		for (AbstractCrossedEntity crossed : world.getEntitiesByClass(AbstractCrossedEntity.class, searchBox, AbstractCrossedEntity::isAlive)) {
			double noticeRange = getNoticeRange(crossed);
			double distance = this.villager.squaredDistanceTo(crossed);

			if (distance > noticeRange * noticeRange || distance >= closestDistance) {
				continue;
			}

			if (!this.villager.getVisibilityCache().canSee(crossed) && distance > WALL_AWARE_DISTANCE_SQUARED) {
				continue;
			}

			closest = crossed;
			closestDistance = distance;
		}

		return Optional.ofNullable(closest);
	}

	private Optional<BlockPos> findShelterTarget(ServerWorld world) {
		BlockPos origin = this.villager.getBlockPos();
		BlockPos best = null;
		double bestScore = Double.MAX_VALUE;
		int anchorsChecked = 0;
		int[] pathChecks = {0};

		for (BlockPos anchor : BlockPos.iterate(
				origin.add(-SHELTER_RADIUS, -SHELTER_VERTICAL_RADIUS, -SHELTER_RADIUS),
				origin.add(SHELTER_RADIUS, SHELTER_VERTICAL_RADIUS, SHELTER_RADIUS))) {
			BlockState state = world.getBlockState(anchor);

			if (!isShelterAnchor(state)) {
				continue;
			}

			anchorsChecked++;

			if (anchorsChecked > MAX_SHELTER_ANCHORS_CHECKED || pathChecks[0] >= MAX_SHELTER_PATH_CHECKS) {
				break;
			}

			for (Direction direction : Direction.Type.HORIZONTAL) {
				for (int dy = -2; dy <= 1; dy++) {
					BlockPos candidate = anchor.offset(direction).add(0, dy, 0);

					if (!CrossedNavigationHelper.isValidGroundPos(world, candidate) || !canReach(candidate, pathChecks)) {
						continue;
					}

					double score = getShelterScore(world, candidate, anchor, state);

					if (score < bestScore) {
						best = candidate.toImmutable();
						bestScore = score;
					}
				}
			}
		}

		return Optional.ofNullable(best);
	}

	private Optional<BlockPos> findAwayTarget(ServerWorld world) {
		if (this.threat == null) {
			return Optional.empty();
		}

		Random random = this.villager.getRandom();
		BlockPos origin = this.villager.getBlockPos();
		double currentThreatDistance = this.villager.squaredDistanceTo(this.threat);
		BlockPos best = null;
		double bestScore = Double.MAX_VALUE;

		for (int i = 0; i < AWAY_SEARCH_ATTEMPTS; i++) {
			BlockPos raw = origin.add(random.nextBetween(-14, 14), random.nextBetween(-3, 3), random.nextBetween(-14, 14));
			Optional<BlockPos> reachable = CrossedNavigationHelper.findNearestReachableGroundPos(this.villager, raw, 2, 3);

			if (reachable.isEmpty()) {
				continue;
			}

			BlockPos candidate = reachable.get();
			double threatDistance = squaredDistanceFromThreat(candidate);

			if (threatDistance <= currentThreatDistance + 16.0D) {
				continue;
			}

			double score = origin.getSquaredDistance(candidate) * 0.15D - threatDistance * 0.45D;

			if (hasRoof(world, candidate)) {
				score -= 20.0D;
			}

			if (score < bestScore) {
				best = candidate.toImmutable();
				bestScore = score;
			}
		}

		return Optional.ofNullable(best);
	}

	private void moveToTarget() {
		if (this.fleeTarget == null) {
			return;
		}

		this.villager.getNavigation().startMovingTo(
				this.fleeTarget.getX() + 0.5D,
				this.fleeTarget.getY(),
				this.fleeTarget.getZ() + 0.5D,
				this.panic ? PANIC_SPEED : FLEE_SPEED);
	}

	private boolean canReach(BlockPos pos) {
		if (this.villager.squaredDistanceTo(pos.getX() + 0.5D, pos.getY(), pos.getZ() + 0.5D) <= 6.25D) {
			return true;
		}

		Path path = this.villager.getNavigation().findPathTo(pos, 0);
		return path != null && path.reachesTarget();
	}

	private boolean canReach(BlockPos pos, int[] pathChecks) {
		if (this.villager.squaredDistanceTo(pos.getX() + 0.5D, pos.getY(), pos.getZ() + 0.5D) <= 6.25D) {
			return true;
		}

		if (pathChecks[0] >= MAX_SHELTER_PATH_CHECKS) {
			return false;
		}

		pathChecks[0]++;
		Path path = this.villager.getNavigation().findPathTo(pos, 0);
		return path != null && path.reachesTarget();
	}

	private double getShelterScore(ServerWorld world, BlockPos candidate, BlockPos anchor, BlockState anchorState) {
		double score = this.villager.getBlockPos().getSquaredDistance(candidate) * 0.12D - squaredDistanceFromThreat(candidate) * 0.38D;

		if (hasRoof(world, candidate)) {
			score -= 34.0D;
		}

		if (anchorState.isIn(BlockTags.BEDS) || CrossedBlockBreakHelper.isDoorLike(anchorState)) {
			score -= 24.0D;
		}

		if (anchorState.isOf(Blocks.BELL)) {
			score -= 16.0D;
		}

		if (VillagePressureManager.isVillageSignBlock(anchorState)) {
			score -= 8.0D;
		}

		return score;
	}

	private double squaredDistanceFromThreat(BlockPos pos) {
		if (this.threat == null) {
			return 0.0D;
		}

		double dx = this.threat.getX() - (pos.getX() + 0.5D);
		double dy = this.threat.getY() - pos.getY();
		double dz = this.threat.getZ() - (pos.getZ() + 0.5D);
		return dx * dx + dy * dy + dz * dz;
	}

	private static boolean hasRoof(ServerWorld world, BlockPos feetPos) {
		for (int y = 2; y <= 6; y++) {
			BlockPos pos = feetPos.up(y);
			BlockState state = world.getBlockState(pos);

			if (!state.getCollisionShape(world, pos).isEmpty()) {
				return true;
			}
		}

		return false;
	}

	private static boolean isShelterAnchor(BlockState state) {
		return state.isIn(BlockTags.BEDS)
				|| state.isOf(Blocks.BELL)
				|| CrossedBlockBreakHelper.isDoorLike(state)
				|| (VillagePressureManager.isVillageSignBlock(state) && !state.isIn(BlockTags.CROPS) && !state.isOf(Blocks.FARMLAND));
	}

	private static double getNoticeRange(AbstractCrossedEntity crossed) {
		if (crossed.isHuntLeader() || crossed instanceof NamedCrewCrossedEntity) {
			return LEADER_NOTICE_RANGE;
		}

		if (crossed instanceof HunterCrossedEntity) {
			return HUNTER_NOTICE_RANGE;
		}

		return NORMAL_NOTICE_RANGE;
	}
}
