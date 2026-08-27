package com.branrod.crossednomad.entity.ai;

import java.util.Comparator;
import java.util.EnumSet;
import java.util.Optional;

import com.branrod.crossednomad.entity.AbstractCrossedEntity;
import com.branrod.crossednomad.pressure.DisturbanceManager;
import com.branrod.crossednomad.pressure.PressureSettings;
import com.branrod.crossednomad.util.CrossedBlockBreakHelper;
import com.branrod.crossednomad.util.CrossedBlockBreakHelper.BreakTier;
import com.branrod.crossednomad.util.CrossedWorldModificationPolicy;
import com.branrod.crossednomad.village.VillagePressureManager;

import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.entity.ai.goal.Goal;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.Hand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.GameRules;

public class CrossedVillageDisruptionGoal extends Goal {
	private static final int BLOCK_BREAK_WORLD_EVENT = 2001;
	private static final int SCAN_INTERVAL_TICKS = 90;
	private static final int MAX_BREAK_DISTANCE_SQUARED = 12;
	private static final int BASE_BREAK_TICKS = 95;
	private static final int MEDIUM_BREAK_EXTRA_TICKS = 75;
	private static final int SEARCH_RADIUS = 5;
	private static final int SEARCH_VERTICAL_RADIUS = 2;

	private final AbstractCrossedEntity mob;
	private BlockPos targetBlock;
	private BreakTier targetTier;
	private long nextScanTick;
	private int breakTicks;
	private int requiredTicks;
	private int lastProgress = -1;

	public CrossedVillageDisruptionGoal(AbstractCrossedEntity mob) {
		this.mob = mob;
		this.setControls(EnumSet.of(Control.MOVE, Control.LOOK));
	}

	@Override
	public boolean canStart() {
		if (!(this.mob.getWorld() instanceof ServerWorld world)
				|| this.mob.getTarget() != null
				|| !PressureSettings.isBlockBreakingEnabled()
				|| !PressureSettings.isRaidBlockDamageEnabled()
				|| !world.getGameRules().getBoolean(GameRules.DO_MOB_GRIEFING)
				|| !hasActiveVillageDisruptionContext()) {
			return false;
		}

		long worldTime = world.getTime();

		if (worldTime < this.nextScanTick) {
			return false;
		}

		this.nextScanTick = worldTime + SCAN_INTERVAL_TICKS + this.mob.getRandom().nextInt(70);
		Optional<DisruptionTarget> target = findBestTarget(world);

		if (target.isEmpty()) {
			return false;
		}

		this.targetBlock = target.get().pos();
		this.targetTier = target.get().tier();
		this.requiredTicks = PressureSettings.applyBreakMultiplier(this.targetTier, BASE_BREAK_TICKS + (this.targetTier == BreakTier.MEDIUM ? MEDIUM_BREAK_EXTRA_TICKS : 0));

		if (this.requiredTicks == Integer.MAX_VALUE) {
			this.targetBlock = null;
			this.targetTier = null;
			this.requiredTicks = 0;
			return false;
		}

		return true;
	}

	@Override
	public boolean shouldContinue() {
		if (!(this.mob.getWorld() instanceof ServerWorld world)
				|| this.mob.getTarget() != null
				|| this.targetBlock == null
				|| this.targetTier == null
				|| !PressureSettings.isBlockBreakingEnabled()
				|| !PressureSettings.isRaidBlockDamageEnabled()
				|| !world.getGameRules().getBoolean(GameRules.DO_MOB_GRIEFING)
				|| !hasActiveVillageDisruptionContext()
				|| isTooFarFromTarget()) {
			return false;
		}

		if (!CrossedWorldModificationPolicy.canBreak(world, this.targetBlock, this.mob)) {
			return false;
		}

		BlockState state = world.getBlockState(this.targetBlock);
		return getVillageBreakTier(world, this.targetBlock, state) != BreakTier.NONE;
	}

	@Override
	public boolean shouldRunEveryTick() {
		return true;
	}

	@Override
	public void start() {
		this.breakTicks = 0;
		this.lastProgress = -1;
		this.mob.getNavigation().stop();
		setBlockProgress(0);
	}

	@Override
	public void stop() {
		setBlockProgress(-1);
		this.targetBlock = null;
		this.targetTier = null;
		this.breakTicks = 0;
		this.requiredTicks = 0;
		this.lastProgress = -1;
	}

	@Override
	public void tick() {
		if (this.targetBlock == null || !(this.mob.getWorld() instanceof ServerWorld world)) {
			return;
		}

		if (!CrossedWorldModificationPolicy.canBreak(world, this.targetBlock, this.mob)) {
			this.stop();
			return;
		}

		BlockState state = world.getBlockState(this.targetBlock);
		BreakTier tier = getVillageBreakTier(world, this.targetBlock, state);

		if (tier == BreakTier.NONE || isTooFarFromTarget()) {
			this.stop();
			return;
		}

		this.mob.getNavigation().stop();
		this.mob.getLookControl().lookAt(
				this.targetBlock.getX() + 0.5D,
				this.targetBlock.getY() + 0.5D,
				this.targetBlock.getZ() + 0.5D,
				30.0F,
				30.0F);

		this.breakTicks++;

		if (this.breakTicks % 18 == 0) {
			this.mob.swingHand(Hand.MAIN_HAND);
		}

		setBlockProgress(Math.min(9, (int) ((this.breakTicks / (float) this.requiredTicks) * 10.0F)));

		if (this.breakTicks >= this.requiredTicks) {
			boolean broken = CrossedWorldModificationPolicy.canBreak(world, this.targetBlock, state, this.mob)
					&& world.breakBlock(this.targetBlock, false, this.mob, 512);

			if (broken) {
				world.syncWorldEvent(null, BLOCK_BREAK_WORLD_EVENT, this.targetBlock, Block.getRawIdFromState(state));
				DisturbanceManager.recordCrossedBlockBreak(world, this.targetBlock, state);
			}

			this.nextScanTick = world.getTime() + SCAN_INTERVAL_TICKS;
			this.stop();
		}
	}

	private Optional<DisruptionTarget> findBestTarget(ServerWorld world) {
		BlockPos origin = this.mob.getBlockPos();
		return BlockPos.stream(
						origin.add(-SEARCH_RADIUS, -SEARCH_VERTICAL_RADIUS, -SEARCH_RADIUS),
						origin.add(SEARCH_RADIUS, SEARCH_VERTICAL_RADIUS, SEARCH_RADIUS))
				.map(pos -> scoreTarget(world, pos))
				.filter(Optional::isPresent)
				.map(Optional::get)
				.min(Comparator.comparingInt(DisruptionTarget::score));
	}

	private Optional<DisruptionTarget> scoreTarget(ServerWorld world, BlockPos pos) {
		if (!CrossedWorldModificationPolicy.canBreak(world, pos, this.mob)) {
			return Optional.empty();
		}

		BlockState state = world.getBlockState(pos);
		BreakTier tier = getVillageBreakTier(world, pos, state);

		if (tier == BreakTier.NONE || this.mob.squaredDistanceTo(pos.getX() + 0.5D, pos.getY() + 0.5D, pos.getZ() + 0.5D) > MAX_BREAK_DISTANCE_SQUARED) {
			return Optional.empty();
		}

		int score = (int) (this.mob.squaredDistanceTo(pos.getX() + 0.5D, pos.getY() + 0.5D, pos.getZ() + 0.5D) * 4.0D);

		if (CrossedBlockBreakHelper.isDoorLike(state)) {
			score -= 45;
		} else if (state.isOf(Blocks.BELL)) {
			score -= 40;
		} else if (state.isIn(BlockTags.BEDS)) {
			score -= 30;
		} else if (isVillageLight(state)) {
			score -= 20;
		} else if (state.isIn(BlockTags.CROPS) || state.isOf(Blocks.FARMLAND)) {
			score -= 8;
		}

		if (tier == BreakTier.MEDIUM) {
			score += 35;
		}

		return Optional.of(new DisruptionTarget(pos.toImmutable(), tier, score));
	}

	private BreakTier getVillageBreakTier(ServerWorld world, BlockPos pos, BlockState state) {
		if (!CrossedWorldModificationPolicy.canBreak(world, pos, state, this.mob)) {
			return BreakTier.NONE;
		}

		BreakTier tier = CrossedBlockBreakHelper.getBreakTier(world, pos, this.mob.canBreakMediumBlocks(), this.mob);

		if (tier != BreakTier.NONE) {
			return VillagePressureManager.isVillageDisruptionTarget(state) ? tier : BreakTier.NONE;
		}

		if (!VillagePressureManager.isVillageDisruptionTarget(state)) {
			return BreakTier.NONE;
		}

		if (isWeakVillageTarget(state)) {
			return BreakTier.WEAK;
		}

		return this.mob.canBreakMediumBlocks() ? BreakTier.MEDIUM : BreakTier.NONE;
	}

	private boolean hasActiveVillageDisruptionContext() {
		return this.mob.hasActiveVillageWarningInvestigation()
				|| this.mob.hasActiveLastKnownTargetSearch()
				|| (this.mob.hasActiveHuntingPartyInvestigation() && this.mob.hasReachedHuntingPartyInvestigation());
	}

	private boolean isTooFarFromTarget() {
		return this.mob.squaredDistanceTo(
				this.targetBlock.getX() + 0.5D,
				this.targetBlock.getY() + 0.5D,
				this.targetBlock.getZ() + 0.5D) > MAX_BREAK_DISTANCE_SQUARED;
	}

	private void setBlockProgress(int progress) {
		if (this.targetBlock != null && progress != this.lastProgress) {
			this.mob.getWorld().setBlockBreakingInfo(this.mob.getId(), this.targetBlock, progress);
			this.lastProgress = progress;
		}
	}

	private static boolean isWeakVillageTarget(BlockState state) {
		return state.isIn(BlockTags.BEDS)
				|| state.isOf(Blocks.BELL)
				|| state.isIn(BlockTags.CROPS)
				|| state.isOf(Blocks.FARMLAND)
				|| CrossedBlockBreakHelper.isDoorLike(state)
				|| isVillageLight(state);
	}

	private static boolean isVillageLight(BlockState state) {
		return state.isIn(BlockTags.CAMPFIRES)
				|| state.isOf(Blocks.TORCH)
				|| state.isOf(Blocks.WALL_TORCH)
				|| state.isOf(Blocks.SOUL_TORCH)
				|| state.isOf(Blocks.SOUL_WALL_TORCH)
				|| state.isOf(Blocks.LANTERN)
				|| state.isOf(Blocks.SOUL_LANTERN)
				|| state.isOf(Blocks.JACK_O_LANTERN)
				|| state.getLuminance() >= 8;
	}

	private record DisruptionTarget(BlockPos pos, BreakTier tier, int score) {
	}
}
