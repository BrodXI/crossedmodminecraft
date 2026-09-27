package com.branrod.crossednomad.entity.ai;

import java.util.Map;
import java.util.Comparator;
import java.util.Optional;
import java.util.WeakHashMap;

import com.branrod.crossednomad.entity.AbstractCrossedEntity;
import com.branrod.crossednomad.pressure.DisturbanceManager;
import com.branrod.crossednomad.pressure.PressureSettings;
import com.branrod.crossednomad.util.CrossedBlockBreakHelper;
import com.branrod.crossednomad.util.CrossedBlockBreakHelper.BreakTier;
import com.branrod.crossednomad.village.VillagePressureManager;
import com.branrod.crossednomad.util.CrossedWorldModificationPolicy;

import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.Hand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.GameRules;

/** Bounded non-navigation executor for V2 village-disruption advisory work. */
final class CrossedVillageDisruptionService {
	private static final int SEARCH_RADIUS = 5;
	private static final int SEARCH_VERTICAL_RADIUS = 2;
	private static final int BLOCK_BREAK_WORLD_EVENT = 2001;
	private static final int BASE_BREAK_TICKS = 95;
	private static final int MEDIUM_BREAK_EXTRA_TICKS = 75;
	private static final double MAX_BREAK_DISTANCE_SQUARED = 12.0D;
	private static final Map<AbstractCrossedEntity, SuccessfulCompletion> SUCCESSFUL_COMPLETIONS = new WeakHashMap<>();

	private final AbstractCrossedEntity mob;
	private BlockPos target;
	private int breakTicks;
	private int requiredTicks;
	private int lastProgress = -1;

	CrossedVillageDisruptionService(AbstractCrossedEntity mob) {
		this.mob = mob;
	}

	boolean start(TraversalObjective objective) {
		if (objective == null || objective.kind() != TraversalObjective.Kind.VILLAGE_DISRUPTION
				|| objective.advisoryActionPos() == null || !(this.mob.getWorld() instanceof ServerWorld world)) {
			return false;
		}
		BlockPos pos = objective.advisoryActionPos();
		BlockState state = world.getBlockState(pos);
		BreakTier tier = getVillageBreakTier(this.mob, world, pos, state);
		int ticks = tier == BreakTier.NONE ? Integer.MAX_VALUE : PressureSettings.applyBreakMultiplier(
				tier, BASE_BREAK_TICKS + (tier == BreakTier.MEDIUM ? MEDIUM_BREAK_EXTRA_TICKS : 0));
		if (!contextValid(world, pos) || ticks == Integer.MAX_VALUE) {
			return false;
		}
		this.target = pos.toImmutable();
		this.breakTicks = 0;
		this.requiredTicks = ticks;
		this.lastProgress = -1;
		setBlockProgress(0);
		return true;
	}

	boolean isActive() {
		return this.target != null;
	}

	void tick() {
		if (this.target == null || !(this.mob.getWorld() instanceof ServerWorld world)
				|| !contextValid(world, this.target)) {
			cancel();
			return;
		}
		BlockState state = world.getBlockState(this.target);
		if (getVillageBreakTier(this.mob, world, this.target, state) == BreakTier.NONE) {
			cancel();
			return;
		}

		this.mob.getLookControl().lookAt(
				this.target.getX() + 0.5D, this.target.getY() + 0.5D, this.target.getZ() + 0.5D, 30.0F, 30.0F);
		this.breakTicks++;
		if (this.breakTicks % 18 == 0) {
			this.mob.swingHand(Hand.MAIN_HAND);
		}
		setBlockProgress(Math.min(9, (int) ((this.breakTicks / (float) this.requiredTicks) * 10.0F)));
		if (this.breakTicks < this.requiredTicks) {
			return;
		}

		boolean broken = CrossedWorldModificationPolicy.canBreak(world, this.target, state, this.mob)
				&& world.breakBlock(this.target, false, this.mob, 512);
		if (broken) {
			world.syncWorldEvent(null, BLOCK_BREAK_WORLD_EVENT, this.target, Block.getRawIdFromState(state));
			DisturbanceManager.recordCrossedBlockBreak(world, this.target, state);
			recordSuccessfulCompletion(this.mob, this.target, world.getTime());
		}
		cancel();
	}

	static SuccessfulCompletion consumeSuccessfulCompletion(AbstractCrossedEntity mob) {
		synchronized (SUCCESSFUL_COMPLETIONS) {
			return SUCCESSFUL_COMPLETIONS.remove(mob);
		}
	}

	private static void recordSuccessfulCompletion(AbstractCrossedEntity mob, BlockPos target, long completedAt) {
		synchronized (SUCCESSFUL_COMPLETIONS) {
			SUCCESSFUL_COMPLETIONS.put(mob, new SuccessfulCompletion(target.toImmutable(), completedAt));
		}
	}

	void cancel() {
		setBlockProgress(-1);
		this.target = null;
		this.breakTicks = 0;
		this.requiredTicks = 0;
		this.lastProgress = -1;
	}

	private boolean contextValid(ServerWorld world, BlockPos pos) {
		return this.mob.isAlive() && this.mob.getTarget() == null
				&& PressureSettings.isBlockBreakingEnabled() && PressureSettings.isRaidBlockDamageEnabled()
				&& world.getGameRules().getBoolean(GameRules.DO_MOB_GRIEFING)
				&& hasActiveContext()
				&& this.mob.squaredDistanceTo(pos.getX() + 0.5D, pos.getY() + 0.5D, pos.getZ() + 0.5D)
						<= MAX_BREAK_DISTANCE_SQUARED
				&& CrossedWorldModificationPolicy.canBreak(world, pos, this.mob);
	}

	private boolean hasActiveContext() {
		return this.mob.hasActiveVillageWarningInvestigation()
				|| this.mob.hasActiveLastKnownTargetSearch()
				|| this.mob.hasActiveHuntingPartyInvestigation() && this.mob.hasReachedHuntingPartyInvestigation();
	}

	private void setBlockProgress(int progress) {
		if (this.target != null && progress != this.lastProgress) {
			this.mob.getWorld().setBlockBreakingInfo(this.mob.getId(), this.target, progress);
			this.lastProgress = progress;
		}
	}

	record SuccessfulCompletion(BlockPos target, long completedAt) {
	}
	static Optional<DisruptionTarget> findBestTarget(AbstractCrossedEntity mob, ServerWorld world) {
		BlockPos origin = mob.getBlockPos();
		return BlockPos.stream(
							origin.add(-SEARCH_RADIUS, -SEARCH_VERTICAL_RADIUS, -SEARCH_RADIUS),
							origin.add(SEARCH_RADIUS, SEARCH_VERTICAL_RADIUS, SEARCH_RADIUS))
					.map(pos -> scoreTarget(mob, world, pos))
				.filter(Optional::isPresent)
				.map(Optional::get)
				.min(Comparator.comparingInt(DisruptionTarget::score));
	}

	private static Optional<DisruptionTarget> scoreTarget(AbstractCrossedEntity mob, ServerWorld world, BlockPos pos) {
		if (!CrossedWorldModificationPolicy.canBreak(world, pos, mob)) {
			return Optional.empty();
		}

		BlockState state = world.getBlockState(pos);
		BreakTier tier = getVillageBreakTier(mob, world, pos, state);

		if (tier == BreakTier.NONE || mob.squaredDistanceTo(pos.getX() + 0.5D, pos.getY() + 0.5D, pos.getZ() + 0.5D) > MAX_BREAK_DISTANCE_SQUARED) {
			return Optional.empty();
		}

		int score = (int) (mob.squaredDistanceTo(pos.getX() + 0.5D, pos.getY() + 0.5D, pos.getZ() + 0.5D) * 4.0D);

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

	static BreakTier getVillageBreakTier(AbstractCrossedEntity mob, ServerWorld world, BlockPos pos, BlockState state) {
		if (!CrossedWorldModificationPolicy.canBreak(world, pos, state, mob)) {
			return BreakTier.NONE;
		}

		if (!VillagePressureManager.isVillageDisruptionTarget(state)) {
			return BreakTier.NONE;
		}

		BreakTier classified = CrossedBlockBreakHelper.classify(world, pos, state);
		BreakTier allowed = CrossedBlockBreakHelper.allows(classified, mob.getMaxBreakTier());
		return resolveVillageBreakTier(classified, allowed, isWeakVillageTarget(state));
	}

	static BreakTier resolveVillageBreakTier(BreakTier classified, BreakTier allowed, boolean weakVillageTarget) {
		if (classified == BreakTier.NONE || allowed == BreakTier.NONE) {
			return BreakTier.NONE;
		}

		return weakVillageTarget ? BreakTier.WEAK : allowed;
	}

	static boolean isWeakVillageTarget(BlockState state) {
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

	static record DisruptionTarget(BlockPos pos, BreakTier tier, int score) {
	}
}
