package com.branrod.crossednomad.entity.ai;

import com.branrod.crossednomad.entity.AbstractCrossedEntity;

import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.ai.goal.ActiveTargetGoal;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.player.PlayerEntity;

public class CrossedPlayerTargetGoal extends ActiveTargetGoal<PlayerEntity> {
	private static final double SNEAKING_NOTICE_MULTIPLIER = 0.55D;
	private static final double HUNTING_TRAVEL_PLAYER_NOTICE_RANGE = 18.0D;
	private static final double HUNTING_LEADER_TRAVEL_PLAYER_NOTICE_RANGE = 24.0D;
	private static final int MAX_TICKS_WITHOUT_VISIBILITY = 200;
	private final AbstractCrossedEntity crossed;
	private PlayerEntity startedTarget;

	public CrossedPlayerTargetGoal(AbstractCrossedEntity mob, int reciprocalChance) {
		super(mob, PlayerEntity.class, reciprocalChance, true, false, target -> canNoticePlayer(mob, target));
		this.crossed = mob;
		this.setMaxTimeWithoutVisibility(MAX_TICKS_WITHOUT_VISIBILITY);
	}

	@Override
	public void start() {
		super.start();
		this.startedTarget = this.crossed.getTarget() instanceof PlayerEntity player ? player : null;
	}

	@Override
	public boolean shouldContinue() {
		return (this.startedTarget != null
				&& this.crossed.getTarget() == this.startedTarget
				&& this.crossed.isTerrainAccessActiveFor(this.startedTarget))
				|| super.shouldContinue();
	}

	@Override
	public void stop() {
		this.startedTarget = null;
		super.stop();
	}

	private static boolean canNoticePlayer(MobEntity mob, LivingEntity target) {
		if (!(target instanceof PlayerEntity player)) {
			return false;
		}

		if (mob instanceof AbstractCrossedEntity crossed && !crossed.canTargetPlayerDuringRaidApproach(player)) {
			return false;
		}

		double noticeRange = mob.getAttributeValue(EntityAttributes.GENERIC_FOLLOW_RANGE);

		if (player.isSneaking()) {
			noticeRange *= SNEAKING_NOTICE_MULTIPLIER;
		}

		if (mob instanceof AbstractCrossedEntity crossed && crossed.isTravelingToHuntingGoal()) {
			double huntingTravelRange = crossed.isHuntLeader() ? HUNTING_LEADER_TRAVEL_PLAYER_NOTICE_RANGE : HUNTING_TRAVEL_PLAYER_NOTICE_RANGE;
			noticeRange = Math.min(noticeRange, huntingTravelRange);
		}

		return mob.squaredDistanceTo(player) <= noticeRange * noticeRange;
	}
}
