package com.branrod.crossednomad.entity.ai;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import com.branrod.crossednomad.entity.AbstractCrossedEntity;
import com.branrod.crossednomad.pressure.PressureSettings;
import com.branrod.crossednomad.util.CrossedBlockBreakHelper;
import com.branrod.crossednomad.util.CrossedBlockBreakHelper.BreakTier;
import com.branrod.crossednomad.util.CrossedBreachCoordinator;

import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.DoorBlock;
import net.minecraft.block.FallingBlock;
import net.minecraft.block.FenceGateBlock;
import net.minecraft.block.TrapdoorBlock;
import net.minecraft.block.enums.DoubleBlockHalf;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.World;

final class CrossedBreachPlanner {
	private static final double CLOSE_VERTICAL_TARGET_HORIZONTAL_DISTANCE_SQUARED = 16.0D;
	private static final double SUPPORT_BREAK_VERTICAL_DIFFERENCE = 1.50D;
	private static final float MEDIUM_SUPPORT_ATTACK_CHANCE = 0.22F;
	private static final int MAX_JOB_CANDIDATES = 90;

	private CrossedBreachPlanner() {
	}

	static Optional<BreachJob> findJob(
			AbstractCrossedEntity mob,
			BreachObjective objective,
			boolean canSeeTarget,
			boolean urgentBreak,
			BlockPos preferredBlock) {
		if (!PressureSettings.isBreachPlannerEnabled()) {
			return Optional.empty();
		}

		List<BreachJob> jobs = new ArrayList<>();
		Set<BlockPos> seenBlocks = new HashSet<>();

		if (preferredBlock != null) {
			addJobForBlock(
					jobs,
					seenBlocks,
					mob,
					objective,
					preferredBlock,
					BreachJobType.CLEAR_ROUTE_BLOCKER,
					-130,
					"finish previous breach job",
					canSeeTarget,
					true);
		}

		CrossedBreachCoordinator.findNearbyBreachJob(mob, objective.pos())
				.ifPresent(breach -> addJobForBlock(
						jobs,
						seenBlocks,
						mob,
						objective,
						breach.blockPos(),
						BreachJobType.JOIN_GROUP_BREACH,
						-105,
						"join nearby " + breach.jobType() + " breach",
						canSeeTarget,
						true));

		collectEntryJobs(jobs, seenBlocks, mob, objective, canSeeTarget, urgentBreak);
		collectViewJobs(jobs, seenBlocks, mob, objective, canSeeTarget);
		collectRouteBlockerJobs(jobs, seenBlocks, mob, objective, canSeeTarget, urgentBreak);

		Optional<BreachJob> bestJob = jobs.stream()
				.min(Comparator.comparingInt(BreachJob::score));

		if (bestJob.isPresent()) {
			return bestJob;
		}

		if (canUseSupportFallback(mob, objective.target())) {
			return findSupportFallback(mob, objective.target());
		}

		return Optional.empty();
	}

	static Optional<BreachJob> findFollowUpJob(AbstractCrossedEntity mob, BlockPos blockPos, BlockPos objectivePos) {
		if (blockPos == null || objectivePos == null) {
			return Optional.empty();
		}

		return findJob(
				mob,
				new BreachObjective(null, objectivePos),
				false,
				true,
				blockPos);
	}

	static boolean isJobStillValid(AbstractCrossedEntity mob, BreachJob job) {
		if (job == null) {
			return false;
		}

		if (job.type() == BreachJobType.OPEN_ENTRY) {
			return canSafelyOpenEntry(mob, job.blockPos());
		}

		World world = mob.getWorld();

		if (!isLoaded(world, job.blockPos())) {
			return false;
		}

		BlockState state = world.getBlockState(job.blockPos());

		return !state.isAir()
				&& !isOpenEntrance(state)
				&& state.getFluidState().isEmpty()
				&& CrossedBlockBreakHelper.getBreakTier(world, job.blockPos(), mob.canBreakMediumBlocks()) != BreakTier.NONE;
	}

	static boolean tryOpenEntry(AbstractCrossedEntity mob, BlockPos rawPos) {
		World world = mob.getWorld();

		if (!isLoaded(world, rawPos)) {
			return false;
		}

		BlockPos pos = normalizeDoorBase(rawPos, world.getBlockState(rawPos));

		if (!isLoaded(world, pos)) {
			return false;
		}

		BlockState state = world.getBlockState(pos);

		if (!canSafelyOpenEntry(mob, pos)) {
			return false;
		}

		if (state.getBlock() instanceof DoorBlock) {
			world.setBlockState(pos, state.with(DoorBlock.OPEN, true), Block.NOTIFY_ALL);
			BlockPos otherHalf = pos.up();
			BlockState otherState = world.getBlockState(otherHalf);

			if (otherState.getBlock() instanceof DoorBlock) {
				world.setBlockState(otherHalf, otherState.with(DoorBlock.OPEN, true), Block.NOTIFY_ALL);
			}

			return true;
		}

		if (state.getBlock() instanceof FenceGateBlock) {
			world.setBlockState(pos, state.with(FenceGateBlock.OPEN, true), Block.NOTIFY_ALL);
			return true;
		}

		if (state.getBlock() instanceof TrapdoorBlock) {
			world.setBlockState(pos, state.with(TrapdoorBlock.OPEN, true), Block.NOTIFY_ALL);
			return true;
		}

		return false;
	}

	static boolean isOpenEntrance(BlockState state) {
		return state.getBlock() instanceof DoorBlock && state.get(DoorBlock.OPEN)
				|| state.getBlock() instanceof FenceGateBlock && state.get(FenceGateBlock.OPEN)
				|| state.getBlock() instanceof TrapdoorBlock && state.get(TrapdoorBlock.OPEN);
	}

	private static void collectEntryJobs(
			List<BreachJob> jobs,
			Set<BlockPos> seenBlocks,
			AbstractCrossedEntity mob,
			BreachObjective objective,
			boolean canSeeTarget,
			boolean urgentBreak) {
		Direction targetDirection = getDirectionTo(mob, objective.pos());
		Direction facing = mob.getHorizontalFacing();
		BlockPos feet = mob.getBlockPos();

		for (Direction direction : orderedDirections(targetDirection, facing)) {
			Direction left = direction.rotateYCounterclockwise();
			Direction right = direction.rotateYClockwise();
			BlockPos front = feet.offset(direction);

			addJobForBlock(jobs, seenBlocks, mob, objective, front, null, -80, "direct entry obstacle", canSeeTarget, true);
			addJobForBlock(jobs, seenBlocks, mob, objective, front.up(), null, -72, "direct head-height entry obstacle", canSeeTarget, true);
			addJobForBlock(jobs, seenBlocks, mob, objective, front.offset(left), null, -45, "nearby entry obstacle", canSeeTarget, urgentBreak);
			addJobForBlock(jobs, seenBlocks, mob, objective, front.offset(right), null, -45, "nearby entry obstacle", canSeeTarget, urgentBreak);
		}
	}

	private static void collectViewJobs(
			List<BreachJob> jobs,
			Set<BlockPos> seenBlocks,
			AbstractCrossedEntity mob,
			BreachObjective objective,
			boolean canSeeTarget) {
		LivingEntity target = objective.target();

		if (target == null) {
			return;
		}

		double startX = mob.getX();
		double startY = mob.getEyeY();
		double startZ = mob.getZ();
		double endX = target.getX();
		double endY = target.getEyeY();
		double endZ = target.getZ();
		int steps = Math.min(12, Math.max(4, (int) Math.ceil(Math.sqrt(mob.squaredDistanceTo(target)))));

		for (int step = 1; step < steps; step++) {
			double fraction = step / (double) steps;
			BlockPos pos = new BlockPos(
					(int) Math.floor(startX + (endX - startX) * fraction),
					(int) Math.floor(startY + (endY - startY) * fraction),
					(int) Math.floor(startZ + (endZ - startZ) * fraction));
			World world = mob.getWorld();

			if (!isLoaded(world, pos)) {
				return;
			}

			BlockState state = world.getBlockState(pos);

			if (CrossedBlockBreakHelper.isGlassLike(state)) {
				addJobForBlock(
						jobs,
						seenBlocks,
						mob,
						objective,
						pos,
						BreachJobType.SMASH_VIEW_BLOCK,
						canSeeTarget ? -55 : -85,
						"smash glass between Crossed and target",
						canSeeTarget,
						true);
				return;
			}
		}
	}

	private static void collectRouteBlockerJobs(
			List<BreachJob> jobs,
			Set<BlockPos> seenBlocks,
			AbstractCrossedEntity mob,
			BreachObjective objective,
			boolean canSeeTarget,
			boolean urgentBreak) {
		collectDirectLineBlockers(jobs, seenBlocks, mob, objective, canSeeTarget, urgentBreak);

		if (jobs.size() >= MAX_JOB_CANDIDATES) {
			return;
		}

		BlockPos mobFeet = mob.getBlockPos();
		Direction targetDirection = getDirectionTo(mob, objective.pos());
		Direction facing = mob.getHorizontalFacing();

		for (Direction direction : orderedDirections(targetDirection, facing)) {
			Direction sideDirection = direction.rotateYClockwise();
			int sideRange = Math.min(mob.getBreachScanSideRange(), PressureSettings.getMaxBreachScanRadius());
			int forwardRange = Math.min(mob.getBreachScanForwardRange(), PressureSettings.getMaxBreachScanRadius());

			for (int forward = 1; forward <= forwardRange; forward++) {
				for (int side = -sideRange; side <= sideRange; side++) {
					int baseScore = 72 + forward * 11 + Math.abs(side) * 17;
					BlockPos feet = mobFeet.offset(direction, forward).offset(sideDirection, side);
					addJobForBlock(jobs, seenBlocks, mob, objective, feet, BreachJobType.CLEAR_ROUTE_BLOCKER, baseScore, "clear local route blocker", canSeeTarget, urgentBreak);
					addJobForBlock(jobs, seenBlocks, mob, objective, feet.up(), BreachJobType.CLEAR_ROUTE_BLOCKER, baseScore + 8, "clear head-height route blocker", canSeeTarget, urgentBreak);

					if (jobs.size() >= MAX_JOB_CANDIDATES) {
						return;
					}
				}
			}
		}
	}

	private static void collectDirectLineBlockers(
			List<BreachJob> jobs,
			Set<BlockPos> seenBlocks,
			AbstractCrossedEntity mob,
			BreachObjective objective,
			boolean canSeeTarget,
			boolean urgentBreak) {
		double startX = mob.getX();
		double startZ = mob.getZ();
		double deltaX = objective.pos().getX() + 0.5D - startX;
		double deltaZ = objective.pos().getZ() + 0.5D - startZ;
		int steps = Math.min(8, Math.max(3, Math.min(mob.getBreachScanForwardRange(), PressureSettings.getMaxBreachScanRadius()) + 3));

		for (int step = 1; step <= steps; step++) {
			double fraction = step / (double) (steps + 1);
			BlockPos feet = new BlockPos(
					(int) Math.floor(startX + deltaX * fraction),
					mob.getBlockY(),
					(int) Math.floor(startZ + deltaZ * fraction));
			int baseScore = 28 + step * 8;
			addJobForBlock(jobs, seenBlocks, mob, objective, feet, BreachJobType.CLEAR_ROUTE_BLOCKER, baseScore, "clear direct route blocker", canSeeTarget, urgentBreak);
			addJobForBlock(jobs, seenBlocks, mob, objective, feet.up(), BreachJobType.CLEAR_ROUTE_BLOCKER, baseScore + 5, "clear direct head blocker", canSeeTarget, urgentBreak);
		}
	}

	private static void addJobForBlock(
			List<BreachJob> jobs,
			Set<BlockPos> seenBlocks,
			AbstractCrossedEntity mob,
			BreachObjective objective,
			BlockPos rawPos,
			BreachJobType requestedType,
			int baseScore,
			String reason,
			boolean canSeeTarget,
			boolean urgentBreak) {
		World world = mob.getWorld();

		if (!isLoaded(world, rawPos)) {
			return;
		}

		BlockPos pos = normalizeDoorBase(rawPos, world.getBlockState(rawPos)).toImmutable();

		if (!isLoaded(world, pos)) {
			return;
		}

		if (!seenBlocks.add(pos)) {
			return;
		}

		BlockState state = world.getBlockState(pos);

		if (state.isAir() || state.getFluidState().isEmpty() == false || isOpenEntrance(state)) {
			return;
		}

		if (requestedType == BreachJobType.JOIN_GROUP_BREACH) {
			addBreakJob(jobs, mob, objective, pos, BreachJobType.JOIN_GROUP_BREACH, baseScore, reason, canSeeTarget, urgentBreak);
			return;
		}

		if (isClosedEntry(state)) {
			if (canSafelyOpenEntry(mob, pos)) {
				jobs.add(new BreachJob(
						BreachJobType.OPEN_ENTRY,
						pos,
						null,
						objective.pos(),
						BreakTier.NONE,
						scoreJob(mob, objective, pos, state, BreakTier.NONE, baseScore - 80, canSeeTarget, true),
						reason + ": open entry",
						18L));
				return;
			}

			addBreakJob(jobs, mob, objective, pos, BreachJobType.BREAK_ENTRY, baseScore - 65, reason + ": break closed entry", canSeeTarget, true);
			return;
		}

		if (CrossedBlockBreakHelper.isFenceLike(state)) {
			addBreakJob(jobs, mob, objective, pos, BreachJobType.BREAK_ENTRY, baseScore - 52, reason + ": clear fence barrier", canSeeTarget, true);
			return;
		}

		if (CrossedBlockBreakHelper.isGlassLike(state)) {
			addBreakJob(jobs, mob, objective, pos, BreachJobType.SMASH_VIEW_BLOCK, baseScore - 45, reason + ": smash glass", canSeeTarget, true);
			return;
		}

		if (requestedType == BreachJobType.CLEAR_ROUTE_BLOCKER || requestedType == null) {
			addBreakJob(jobs, mob, objective, pos, BreachJobType.CLEAR_ROUTE_BLOCKER, baseScore, reason, canSeeTarget, urgentBreak);
		}
	}

	private static void addBreakJob(
			List<BreachJob> jobs,
			AbstractCrossedEntity mob,
			BreachObjective objective,
			BlockPos pos,
			BreachJobType type,
			int baseScore,
			String reason,
			boolean canSeeTarget,
			boolean urgentBreak) {
		World world = mob.getWorld();
		BlockState state = world.getBlockState(pos);
		BreakTier tier = CrossedBlockBreakHelper.getBreakTier(world, pos, mob.canBreakMediumBlocks());

		if (tier == BreakTier.NONE || !isAllowedBreakJob(mob, objective, pos, type, canSeeTarget, urgentBreak)) {
			return;
		}

		int score = scoreJob(mob, objective, pos, state, tier, baseScore, canSeeTarget, urgentBreak);
		BlockPos followUp = findFollowUpBlock(mob, objective, pos, type).orElse(null);
		long timeout = tier == BreakTier.WEAK ? 180L : 280L;

		jobs.add(new BreachJob(type, pos, followUp, objective.pos(), tier, score, reason, timeout));
	}

	private static boolean isAllowedBreakJob(
			AbstractCrossedEntity mob,
			BreachObjective objective,
			BlockPos pos,
			BreachJobType type,
			boolean canSeeTarget,
			boolean urgentBreak) {
		if (type == BreachJobType.BREAK_ENTRY
				|| type == BreachJobType.SMASH_VIEW_BLOCK
				|| type == BreachJobType.JOIN_GROUP_BREACH) {
			return isNearBodyRoute(mob, pos) || isNearTargetSide(mob, objective, pos) || urgentBreak || canSeeTarget;
		}

		return isUsefulRouteBlocker(mob, objective, pos, canSeeTarget, urgentBreak);
	}

	private static Optional<BlockPos> findFollowUpBlock(
			AbstractCrossedEntity mob,
			BreachObjective objective,
			BlockPos primary,
			BreachJobType type) {
		if (type == BreachJobType.RARE_SUPPORT_ATTACK) {
			return Optional.empty();
		}

		World world = mob.getWorld();
		BlockPos feet = primary.getY() == mob.getBlockY() + 1 ? primary.down() : primary;
		BlockPos head = feet.up();

		if (!hasSafeRouteFloor(world, feet) || hasFluidColumn(world, feet)) {
			return Optional.empty();
		}

		if (primary.equals(feet)
				&& !isOpenRouteSpace(world, head)
				&& CrossedBlockBreakHelper.getBreakTier(world, head, mob.canBreakMediumBlocks()) != BreakTier.NONE) {
			return Optional.of(head.toImmutable());
		}

		if (primary.equals(head)
				&& !isOpenRouteSpace(world, feet)
				&& CrossedBlockBreakHelper.getBreakTier(world, feet, mob.canBreakMediumBlocks()) != BreakTier.NONE
				&& isUsefulRouteBlocker(mob, objective, feet, false, true)) {
			return Optional.of(feet.toImmutable());
		}

		return Optional.empty();
	}

	private static Optional<BreachJob> findSupportFallback(AbstractCrossedEntity mob, LivingEntity target) {
		if (target == null
				|| !target.isAlive()
				|| target.getY() - mob.getY() <= SUPPORT_BREAK_VERTICAL_DIFFERENCE
				|| horizontalSquaredDistance(mob, target) > CLOSE_VERTICAL_TARGET_HORIZONTAL_DISTANCE_SQUARED) {
			return Optional.empty();
		}

		World world = mob.getWorld();
		BlockPos targetSupport = target.getBlockPos().down();
		BlockPos mobLevelSupport = new BlockPos(targetSupport.getX(), mob.getBlockY(), targetSupport.getZ());
		List<BlockPos> supports = List.of(targetSupport, mobLevelSupport, mobLevelSupport.up());

		for (BlockPos pos : supports) {
			BlockState state = world.getBlockState(pos);
			BreakTier tier = CrossedBlockBreakHelper.getBreakTier(world, pos, mob.canBreakMediumBlocks());

			// When this mob can build up to reach a towered player, only collapse supports that will
			// actually fall (sand/gravel/anvil/etc.). Breaking the base of a dirt/wood/stone pillar does
			// nothing — the player stays up — so it only wastes effort and, because CrossedBreakBlockGoal
			// is registered before CrossedBuildUpGoal in the same slot, starves the build goal of its turn.
			// Declining here lets the break goal's canStart() fail and yields the slot to the build goal.
			if (tier != BreakTier.NONE
					&& (!mob.canBuildToReach() || state.getBlock() instanceof FallingBlock)
					&& (tier != BreakTier.MEDIUM || mob.getRandom().nextFloat() <= MEDIUM_SUPPORT_ATTACK_CHANCE)
					&& state.getFluidState().isEmpty()
					&& mob.squaredDistanceTo(pos.getX() + 0.5D, pos.getY() + 0.5D, pos.getZ() + 0.5D) <= 12.25D) {
				return Optional.of(new BreachJob(
						BreachJobType.RARE_SUPPORT_ATTACK,
						pos.toImmutable(),
						null,
						target.getBlockPos(),
						tier,
						155 + distanceScore(mob, pos),
						"rare support attack against towered player",
						260L));
			}
		}

		return Optional.empty();
	}

	private static int scoreJob(
			AbstractCrossedEntity mob,
			BreachObjective objective,
			BlockPos pos,
			BlockState state,
			BreakTier tier,
			int baseScore,
			boolean canSeeTarget,
			boolean urgentBreak) {
		int score = baseScore
				+ distanceScore(mob, pos)
				+ targetLinePenalty(mob, objective.pos(), pos)
				+ routeBehindScore(mob, objective, pos)
				+ blockPreferenceScore(state, objective.target(), canSeeTarget)
				+ (tier == BreakTier.MEDIUM ? 22 : 0);

		if (urgentBreak) {
			score -= 16;
		}

		return score;
	}

	private static boolean isUsefulRouteBlocker(AbstractCrossedEntity mob, BreachObjective objective, BlockPos pos, boolean canSeeTarget, boolean urgentBreak) {
		World world = mob.getWorld();

		if (!isLoaded(world, pos)) {
			return false;
		}

		BlockState state = world.getBlockState(pos);

		if (!isNearBodyRoute(mob, pos) || state.isAir() || state.getFluidState().isEmpty() == false) {
			return false;
		}

		BlockPos feet = pos.getY() == mob.getBlockY() + 1 ? pos.down() : pos;

		if (!hasSafeRouteFloor(world, feet) || hasFluidColumn(world, feet)) {
			return false;
		}

		if (!urgentBreak
				&& canSeeTarget
				&& pos.equals(feet)
				&& isSimpleStepUp(world, feet, state)) {
			return false;
		}

		if (urgentBreak && isCommittedRouteBlocker(world, mob, pos, state)) {
			return true;
		}

		Direction direction = getDirectionTo(feet, objective.pos());
		BlockPos behind = feet.offset(direction);

		if (hasFluidColumn(world, behind)) {
			return false;
		}

		return hasSafeRouteFloor(world, behind) || canBecomePassable(world, mob, behind);
	}

	private static boolean canBecomePassable(World world, AbstractCrossedEntity mob, BlockPos feet) {
		if (!hasSafeRouteFloor(world, feet) || hasFluidColumn(world, feet)) {
			return false;
		}

		BlockPos head = feet.up();
		return (isOpenRouteSpace(world, feet) || CrossedBlockBreakHelper.getBreakTier(world, feet, mob.canBreakMediumBlocks()) != BreakTier.NONE)
				&& (isOpenRouteSpace(world, head) || CrossedBlockBreakHelper.getBreakTier(world, head, mob.canBreakMediumBlocks()) != BreakTier.NONE);
	}

	private static int routeBehindScore(AbstractCrossedEntity mob, BreachObjective objective, BlockPos pos) {
		if (!isNearBodyRoute(mob, pos)) {
			return 0;
		}

		World world = mob.getWorld();
		BlockPos feet = pos.getY() == mob.getBlockY() + 1 ? pos.down() : pos;
		BlockPos behind = feet.offset(getDirectionTo(feet, objective.pos()));

		if (isOpenColumn(world, behind)) {
			return -35;
		}

		if (canBecomePassable(world, mob, behind)) {
			return 8;
		}

		return 65;
	}

	private static int blockPreferenceScore(BlockState state, LivingEntity target, boolean canSeeTarget) {
		if (isClosedEntry(state)) {
			return -95;
		}

		if (CrossedBlockBreakHelper.isFenceLike(state)) {
			return -72;
		}

		if (CrossedBlockBreakHelper.isGlassLike(state)) {
			return target != null && !canSeeTarget ? -90 : -55;
		}

		if (CrossedBlockBreakHelper.isDoorLike(state)) {
			return -64;
		}

		return 0;
	}

	private static int targetLinePenalty(AbstractCrossedEntity mob, BlockPos objectivePos, BlockPos pos) {
		double startX = mob.getX();
		double startZ = mob.getZ();
		double endX = objectivePos.getX() + 0.5D;
		double endZ = objectivePos.getZ() + 0.5D;
		double lineX = endX - startX;
		double lineZ = endZ - startZ;
		double lengthSquared = lineX * lineX + lineZ * lineZ;

		if (lengthSquared < 0.001D) {
			return 0;
		}

		double pointX = pos.getX() + 0.5D - startX;
		double pointZ = pos.getZ() + 0.5D - startZ;
		double projection = Math.max(0.0D, Math.min(1.0D, (pointX * lineX + pointZ * lineZ) / lengthSquared));
		double closestX = startX + lineX * projection;
		double closestZ = startZ + lineZ * projection;
		double offLineX = pos.getX() + 0.5D - closestX;
		double offLineZ = pos.getZ() + 0.5D - closestZ;
		return Math.min(100, (int) ((offLineX * offLineX + offLineZ * offLineZ) * 18.0D));
	}

	private static int distanceScore(AbstractCrossedEntity mob, BlockPos pos) {
		return Math.min(95, (int) (mob.squaredDistanceTo(pos.getX() + 0.5D, pos.getY() + 0.5D, pos.getZ() + 0.5D) * 4.0D));
	}

	private static boolean canUseSupportFallback(AbstractCrossedEntity mob, LivingEntity target) {
		return target instanceof PlayerEntity;
	}

	private static boolean isNearBodyRoute(AbstractCrossedEntity mob, BlockPos pos) {
		return pos.getY() == mob.getBlockY() || pos.getY() == mob.getBlockY() + 1;
	}

	private static boolean isNearTargetSide(AbstractCrossedEntity mob, BreachObjective objective, BlockPos pos) {
		LivingEntity target = objective.target();

		if (target == null) {
			return false;
		}

		return pos.isWithinDistance(target.getBlockPos(), 2.25D)
				&& Math.abs(pos.getY() - mob.getBlockY()) <= 1;
	}

	private static boolean isSimpleStepUp(World world, BlockPos feet, BlockState selectedState) {
		return !CrossedBlockBreakHelper.isDoorOrTrapdoorLike(selectedState)
				&& !CrossedBlockBreakHelper.isFenceLike(selectedState)
				&& !CrossedBlockBreakHelper.isGlassLike(selectedState)
				&& !world.getBlockState(feet).getCollisionShape(world, feet).isEmpty()
				&& isOpenColumn(world, feet.up());
	}

	private static boolean isCommittedRouteBlocker(World world, AbstractCrossedEntity mob, BlockPos pos, BlockState state) {
		if (state.isAir()
				|| state.getFluidState().isEmpty() == false
				|| CrossedBlockBreakHelper.getBreakTier(world, pos, mob.canBreakMediumBlocks()) == BreakTier.NONE) {
			return false;
		}

		return CrossedBlockBreakHelper.isDoorOrTrapdoorLike(state)
				|| CrossedBlockBreakHelper.isFenceLike(state)
				|| CrossedBlockBreakHelper.isGlassLike(state)
				|| !state.getCollisionShape(world, pos).isEmpty();
	}

	static boolean hasSafeRouteFloor(World world, BlockPos feetPos) {
		if (feetPos.getY() <= world.getBottomY() || feetPos.getY() >= world.getTopY() - 1) {
			return false;
		}

		BlockPos floorPos = feetPos.down();

		if (!isLoaded(world, feetPos) || !isLoaded(world, floorPos)) {
			return false;
		}

		BlockState floor = world.getBlockState(floorPos);
		return floor.getHardness(world, floorPos) >= 0.0F
				&& floor.getFluidState().isEmpty()
				&& !floor.getCollisionShape(world, floorPos).isEmpty();
	}

	static boolean isOpenColumn(World world, BlockPos feetPos) {
		return isOpenRouteSpace(world, feetPos) && isOpenRouteSpace(world, feetPos.up());
	}

	static boolean isOpenRouteSpace(World world, BlockPos pos) {
		if (!isLoaded(world, pos)) {
			return false;
		}

		BlockState state = world.getBlockState(pos);
		return state.getCollisionShape(world, pos).isEmpty() || isOpenEntrance(state);
	}

	static boolean hasFluidColumn(World world, BlockPos feetPos) {
		if (!isLoaded(world, feetPos) || !isLoaded(world, feetPos.up())) {
			return true;
		}

		return !world.getBlockState(feetPos).getFluidState().isEmpty()
				|| !world.getBlockState(feetPos.up()).getFluidState().isEmpty();
	}

	private static boolean canSafelyOpenEntry(AbstractCrossedEntity mob, BlockPos rawPos) {
		World world = mob.getWorld();

		if (!isLoaded(world, rawPos)) {
			return false;
		}

		BlockPos pos = normalizeDoorBase(rawPos, world.getBlockState(rawPos));

		if (!isLoaded(world, pos)) {
			return false;
		}

		BlockState state = world.getBlockState(pos);

		if (!isClosedEntry(state)) {
			return false;
		}

		if (!CrossedBlockBreakHelper.canCrossedOpen(state, mob.getArchetype(), mob.isHuntLeader())) {
			return false;
		}

		if (state.getBlock() instanceof DoorBlock || state.getBlock() instanceof FenceGateBlock) {
			return true;
		}

		BlockPos feet = pos.getY() == mob.getBlockY() + 1 ? pos.down() : pos;
		return state.getBlock() instanceof TrapdoorBlock && hasSafeRouteFloor(world, feet);
	}

	private static boolean isClosedEntry(BlockState state) {
		return state.getBlock() instanceof DoorBlock && !state.get(DoorBlock.OPEN)
				|| state.getBlock() instanceof FenceGateBlock && !state.get(FenceGateBlock.OPEN)
				|| state.getBlock() instanceof TrapdoorBlock && !state.get(TrapdoorBlock.OPEN);
	}

	private static BlockPos normalizeDoorBase(BlockPos pos, BlockState state) {
		if (state.getBlock() instanceof DoorBlock && state.get(DoorBlock.HALF) == DoubleBlockHalf.UPPER) {
			return pos.down();
		}

		return pos;
	}

	private static List<Direction> orderedDirections(Direction targetDirection, Direction facing) {
		List<Direction> directions = new ArrayList<>(4);
		addDirection(directions, targetDirection);
		addDirection(directions, facing);
		addDirection(directions, targetDirection.rotateYClockwise());
		addDirection(directions, targetDirection.rotateYCounterclockwise());
		return directions;
	}

	private static void addDirection(List<Direction> directions, Direction direction) {
		if (!directions.contains(direction)) {
			directions.add(direction);
		}
	}

	private static Direction getDirectionTo(AbstractCrossedEntity mob, BlockPos objectivePos) {
		return getDirectionTo(mob.getX(), mob.getZ(), objectivePos.getX() + 0.5D, objectivePos.getZ() + 0.5D);
	}

	private static Direction getDirectionTo(BlockPos from, BlockPos to) {
		return getDirectionTo(from.getX() + 0.5D, from.getZ() + 0.5D, to.getX() + 0.5D, to.getZ() + 0.5D);
	}

	private static Direction getDirectionTo(double fromX, double fromZ, double toX, double toZ) {
		double deltaX = toX - fromX;
		double deltaZ = toZ - fromZ;

		if (Math.abs(deltaX) > Math.abs(deltaZ)) {
			return deltaX > 0.0D ? Direction.EAST : Direction.WEST;
		}

		return deltaZ > 0.0D ? Direction.SOUTH : Direction.NORTH;
	}

	private static double horizontalSquaredDistance(AbstractCrossedEntity mob, LivingEntity target) {
		double dx = target.getX() - mob.getX();
		double dz = target.getZ() - mob.getZ();
		return dx * dx + dz * dz;
	}

	private static boolean isLoaded(World world, BlockPos pos) {
		return !(world instanceof ServerWorld serverWorld) || serverWorld.isChunkLoaded(new ChunkPos(pos).toLong());
	}

	enum BreachJobType {
		OPEN_ENTRY,
		BREAK_ENTRY,
		SMASH_VIEW_BLOCK,
		CLEAR_ROUTE_BLOCKER,
		JOIN_GROUP_BREACH,
		RARE_SUPPORT_ATTACK
	}

	record BreachObjective(LivingEntity target, BlockPos pos) {
	}

	record BreachJob(BreachJobType type, BlockPos blockPos, BlockPos followUpBlockPos, BlockPos objectivePos, BreakTier tier, int score, String reason, long timeoutTicks) {
	}
}
