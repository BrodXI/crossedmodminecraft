package com.branrod.crossednomad.entity.ai;

import java.util.EnumSet;

import com.branrod.crossednomad.entity.AbstractCrossedEntity;

import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.ai.goal.Goal;

public class CrossedRangedAttackGoal extends Goal {
	private static final int LOST_SIGHT_GRACE_TICKS = 8;

	private final AbstractCrossedEntity mob;
	private int warmupTicks;
	private int cooldownTicks;
	private int lostSightTicks;

	public CrossedRangedAttackGoal(AbstractCrossedEntity mob) {
		this.mob = mob;
		this.setControls(EnumSet.of(Control.LOOK));
	}

	@Override
	public boolean canStart() {
		LivingEntity target = this.mob.getTarget();
		return this.mob.shouldUseRangedAttack(target);
	}

	@Override
	public boolean shouldContinue() {
		LivingEntity target = this.mob.getTarget();
		return target != null
				&& target.isAlive()
				&& this.mob.canUseRangedAttack()
				&& this.mob.squaredDistanceTo(target) <= this.mob.getRangedAttackRangeSquared()
				&& this.lostSightTicks <= LOST_SIGHT_GRACE_TICKS;
	}

	@Override
	public void start() {
		this.warmupTicks = 0;
		this.cooldownTicks = this.mob.getRandom().nextInt(10);
		this.lostSightTicks = 0;
	}

	@Override
	public void stop() {
		this.warmupTicks = 0;
		this.cooldownTicks = 0;
		this.lostSightTicks = 0;
	}

	@Override
	public void tick() {
		LivingEntity target = this.mob.getTarget();

		if (target == null || !target.isAlive()) {
			return;
		}

		boolean canSee = this.mob.canShootRangedTarget(target);

		if (!canSee) {
			this.lostSightTicks++;
			this.warmupTicks = 0;
			return;
		}

		this.lostSightTicks = 0;
		this.mob.getLookControl().lookAt(target, 30.0F, 30.0F);

		if (!this.mob.shouldUseRangedAttack(target)) {
			this.warmupTicks = 0;
			return;
		}

		if (this.cooldownTicks > 0) {
			this.cooldownTicks--;
			return;
		}

		this.warmupTicks++;

		if (this.warmupTicks < this.mob.getRangedAttackWarmupTicks()) {
			return;
		}

		this.mob.shootAt(target, 1.0F);
		this.warmupTicks = 0;
		this.cooldownTicks = this.mob.getRangedAttackCooldownTicks() + this.mob.getRandom().nextInt(12);
	}
}
