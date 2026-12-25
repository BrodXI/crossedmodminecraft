package com.branrod.crossednomad.entity.ai;

import java.util.Map;
import java.util.Comparator;
import java.util.Optional;
import java.util.WeakHashMap;

import com.branrod.crossednomad.entity.Crossed;
import com.branrod.crossednomad.pressure.ActivitySignManager;
import com.branrod.crossednomad.pressure.PressureSettings;
import com.branrod.crossednomad.raid.RaidDestruction;
import com.branrod.crossednomad.raid.RaidOperation;
import com.branrod.crossednomad.util.CrossedBlockBreakHelper;
import com.branrod.crossednomad.util.CrossedBlockBreakHelper.BreakTier;
import com.branrod.crossednomad.village.VillagePressureManager;
import com.branrod.crossednomad.util.CrossedWorldModificationPolicy;

import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.sound.SoundCategory;
import net.minecraft.util.Hand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.GameRules;
import net.minecraft.world.WorldEvents;

/** Bounded non-navigation executor for V2 village-disruption advisory work. */
final class CrossedVillageDisruptionService {
	private static final int SEARCH_RADIUS = 5;
	private static final int SEARCH_VERTICAL_RADIUS = 2;
	private static final int BLOCK_BREAK_WORLD_EVENT = 2001;
	private static final int BASE_BREAK_TICKS = 95;
	private static final int MEDIUM_BREAK_EXTRA_TICKS = 75;
	private static final double MAX_BREAK_DISTANCE_SQUARED = 12.0D;
	private static final Map<Crossed, SuccessfulCompletion> SUCCESSFUL_COMPLETIONS = new WeakHashMap<>();

	private final Crossed mob;
	private BlockPos target;
	private int breakTicks;
	private int requiredTicks;
	private int lastProgress = -1;

	CrossedVillageDisruptionService(Crossed mob) {
		this.mob = mob;
	}

	boolean start(TraversalObjective objective) {
		if (objective == null || objective.kind() != TraversalObjective.Kind.VILLAGE_DISRUPTION
				|| objective.advisoryActionPos() == null || !(this.mob.getWorld() instanceof ServerWorld world)) {
			return false;
		}
		BlockPos pos = objective.advisoryActionPos();
		BlockState state = world.getBlockState(pos);
		BreakTier tier = tier(world, pos, state);
		this.target = pos.toImmutable();
		int ticks = tier == BreakTier.NONE ? Integer.MAX_VALUE : PressureSettings.applyBreakMultiplier(
				tier, BASE_BREAK_TICKS + (tier == BreakTier.MEDIUM ? MEDIUM_BREAK_EXTRA_TICKS : 0));
		if (!contextValid(world, pos) || ticks == Integer.MAX_VALUE) {
			this.target = null;
			return false;
		}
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
		RaidDestruction.Errand errand = errand(this.target);
		if (tier(world, this.target, state) == BreakTier.NONE) {
			cancel();
			return;
		}

		this.mob.getLookControl().lookAt(
				this.target.getX() + 0.5D, this.target.getY() + 0.5D, this.target.getZ() + 0.5D, 30.0F, 30.0F);
		this.breakTicks++;
		if (this.breakTicks % 18 == 0) {
			this.mob.swingHand(Hand.MAIN_HAND);
			if (errand != null && !errand.torch()) {
				if (CrossedBlockBreakHelper.isDoorLike(state)) {
					world.syncWorldEvent(WorldEvents.ZOMBIE_ATTACKS_WOODEN_DOOR, this.target, 0);
				} else {
					var sounds = state.getSoundGroup();
					world.playSound(null, this.target, sounds.getHitSound(), SoundCategory.HOSTILE, 0.9F * sounds.getVolume(), 0.8F * sounds.getPitch());
				}
			}
		}
		if (errand != null && errand.torch()) {
			// Held to it for a moment, and then it burns or it does not.
			if (this.breakTicks % 6 == 0) {
				world.spawnParticles(ParticleTypes.FLAME, this.target.getX() + 0.5D, this.target.getY() + 0.6D, this.target.getZ() + 0.5D, 2, 0.3D, 0.2D, 0.3D, 0.01D);
			}
			if (this.breakTicks >= 45) {
				RaidDestruction.ignite(this.mob);
				cancel();
			}
			return;
		}
		setBlockProgress(Math.min(9, (int) ((this.breakTicks / (float) this.requiredTicks) * 10.0F)));
		if (this.breakTicks < this.requiredTicks) {
			return;
		}

		// What a raid leaves lying about can be put back up.
		boolean broken = CrossedWorldModificationPolicy.canBreak(world, this.target, state, this.mob)
				&& (errand == null ? !RaidDestruction.limited(this.mob) : RaidDestruction.mayBreak(this.mob, this.target))
				&& world.breakBlock(this.target, errand != null && errand.want() != RaidOperation.Want.CROPS, this.mob, 512);
		if (broken) {
			world.syncWorldEvent(null, BLOCK_BREAK_WORLD_EVENT, this.target, Block.getRawIdFromState(state));
			ActivitySignManager.recordCrossedBlockBreak(world, this.target, state);
			if (errand != null) { RaidDestruction.wrecked(this.mob, this.target, state); } else { recordSuccessfulCompletion(this.mob, this.target, world.getTime()); }
		}
		cancel();
	}

	static SuccessfulCompletion consumeSuccessfulCompletion(Crossed mob) {
		synchronized (SUCCESSFUL_COMPLETIONS) {
			return SUCCESSFUL_COMPLETIONS.remove(mob);
		}
	}

	private static void recordSuccessfulCompletion(Crossed mob, BlockPos target, long completedAt) {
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

	/** What an ongoing raid sent them for, if this is it. */
	private RaidDestruction.Errand errand(BlockPos pos) {
		RaidDestruction.Errand errand = RaidDestruction.current(this.mob);
		return errand != null && errand.target().equals(pos) ? errand : null;
	}

	private BreakTier tier(ServerWorld world, BlockPos pos, BlockState state) {
		return errand(pos) != null ? RaidDestruction.effort(this.mob, world, pos, state) : getVillageBreakTier(this.mob, world, pos, state);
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
		return this.target != null && errand(this.target) != null || this.mob.hasActiveVillageWarningInvestigation()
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
	static Optional<DisruptionTarget> findBestTarget(Crossed mob, ServerWorld world) {
		BlockPos origin = mob.getBlockPos();
		return BlockPos.stream(
							origin.add(-SEARCH_RADIUS, -SEARCH_VERTICAL_RADIUS, -SEARCH_RADIUS),
							origin.add(SEARCH_RADIUS, SEARCH_VERTICAL_RADIUS, SEARCH_RADIUS))
					.map(pos -> scoreTarget(mob, world, pos))
				.filter(Optional::isPresent)
				.map(Optional::get)
				.min(Comparator.comparingInt(DisruptionTarget::score));
	}

	private static Optional<DisruptionTarget> scoreTarget(Crossed mob, ServerWorld world, BlockPos pos) {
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

	static BreakTier getVillageBreakTier(Crossed mob, ServerWorld world, BlockPos pos, BlockState state) {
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
