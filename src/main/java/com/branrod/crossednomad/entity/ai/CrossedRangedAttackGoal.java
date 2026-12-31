package com.branrod.crossednomad.entity.ai;

import java.util.EnumSet;

import com.branrod.crossednomad.entity.Crossed;

import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.ai.goal.Goal;
import net.minecraft.util.math.Vec3d;

public class CrossedRangedAttackGoal extends Goal {
	private static final int LOST_SIGHT_GRACE_TICKS = 16;
	/** So long they wait for their own target, or step aside, before they look for somebody else to shoot at. */
	private static final int HELP_OTHERS_AFTER_TICKS = 50;

	private final Crossed mob;
	private int warmupTicks;
	private int cooldownTicks;
	private int lostSightTicks;
	private LivingEntity continuedAssignedTarget;
	private Vec3d continuedAssignedTargetPos;
	private Vec3d continuedMobPos;
	private long continuedAssignedTargetTick = Long.MIN_VALUE;
	private long continuedAssignedTargetRevision = Long.MIN_VALUE;

	public CrossedRangedAttackGoal(Crossed mob) {
		this.mob = mob;
		this.setControls(EnumSet.of(Control.LOOK));
	}

	/** Or the game runs it every other tick, and drawing and reloading take twice as long as they say. */
	@Override
	public boolean shouldRunEveryTick() { return true; }

	@Override
	public boolean canStart() {
		LivingEntity target = this.mob.getTarget();
		return this.mob.shouldUseRangedAttack(target);
	}

	@Override
	public boolean shouldContinue() {
		LivingEntity target = this.mob.getTarget();
		boolean continuing = target != null
				&& target.isAlive()
				&& this.mob.canUseRangedAttack()
				// Close enough for the blade, this has to end, or it keeps the melee goal out and they do neither.
				&& this.mob.shouldUseRangedAttack(target, true)
				&& this.lostSightTicks <= LOST_SIGHT_GRACE_TICKS;
		if (continuing && this.mob.requiresFreshAssignedPlayerObservation(target)) {
			this.continuedAssignedTarget = target;
			this.continuedAssignedTargetPos = target.getPos();
			this.continuedMobPos = this.mob.getPos();
			this.continuedAssignedTargetTick = this.mob.getWorld().getTime();
			this.continuedAssignedTargetRevision = this.mob.getTraversalTargetRevision();
		} else {
			clearContinuedAssignedTarget();
		}
		return continuing;
	}

	@Override
	public void start() {
		clearContinuedAssignedTarget();
		this.warmupTicks = 0;
		this.cooldownTicks = this.mob.getRandom().nextInt(10);
		this.lostSightTicks = 0;
	}

	@Override
	public void stop() {
		clearContinuedAssignedTarget();
		this.mob.stopHoldingFire();
		this.mob.setWindingUp(false);
		this.warmupTicks = 0;
		this.cooldownTicks = 0;
		this.lostSightTicks = 0;
	}

	@Override
	public void tick() {
		LivingEntity target;
		boolean canSee;
		if (canReuseContinuedAssignedTarget()) {
			target = this.continuedAssignedTarget;
			// Reuse only the target admission. MOVE/terrain logic may run between selector
			// cleanup and this LOOK-goal tick, so firing visibility must still be fresh.
			canSee = this.mob.canShootRangedTarget(target);
		} else {
			target = this.mob.getTarget();
			canSee = target != null && target.isAlive() && this.mob.canShootRangedTarget(target);
		}
		clearContinuedAssignedTarget();

		if (target == null || !target.isAlive()) {
			return;
		}

		if (!canSee) {
			this.lostSightTicks++;
			this.mob.setWindingUp(false);
			this.warmupTicks = 0;
			return;
		}

		this.lostSightTicks = 0;
		this.mob.getLookControl().lookAt(target, 30.0F, 30.0F);

		if (!this.mob.shouldUseRangedAttack(target, canSee)) {
			this.mob.setWindingUp(false);
			this.warmupTicks = 0;
			return;
		}

		if (this.cooldownTicks > 0) {
			this.cooldownTicks--;
			return;
		}

		this.warmupTicks++;
		this.mob.setWindingUp(true);

		if (this.warmupTicks < this.mob.getRangedAttackWarmupTicks()) {
			return;
		}

		LivingEntity shotAt = target;
		if (CrossedFireLane.isClear(this.mob, target)) {
			this.mob.stopHoldingFire();
		} else {
			// Drawn and aimed until the teammate is out of the way; traversal looks for a better place meanwhile.
			this.warmupTicks = this.mob.getRangedAttackWarmupTicks();
			this.mob.holdFire(target);
			long held = this.mob.getHeldFireTicks(target);
			shotAt = held >= HELP_OTHERS_AFTER_TICKS && this.mob.age % 10 == 0 ? CrossedFireLane.findTeammatesFoe(this.mob, target) : null;
			if (shotAt == null) { return; }
			this.mob.getLookControl().lookAt(shotAt, 30.0F, 30.0F);
		}

		this.mob.shootAt(shotAt, 1.0F);
		this.mob.setWindingUp(false);
		this.warmupTicks = 0;
		this.cooldownTicks = this.mob.getRangedAttackCooldownTicks() + this.mob.getRandom().nextInt(12);
	}

	private boolean canReuseContinuedAssignedTarget() {
		return this.continuedAssignedTarget != null
				&& this.continuedAssignedTargetTick == this.mob.getWorld().getTime()
				&& this.continuedAssignedTargetRevision == this.mob.getTraversalTargetRevision()
				&& this.continuedAssignedTarget.isAlive()
				&& !this.continuedAssignedTarget.isRemoved()
					&& this.continuedAssignedTarget.getWorld() == this.mob.getWorld()
					&& this.continuedAssignedTarget.getPos().equals(this.continuedAssignedTargetPos)
					&& this.mob.getPos().equals(this.continuedMobPos)
				&& this.mob.isValidLiveTarget(this.continuedAssignedTarget)
				&& this.mob.canUseRangedAttack()
				&& this.mob.requiresFreshAssignedPlayerObservation(this.continuedAssignedTarget);
	}

	private void clearContinuedAssignedTarget() {
		this.continuedAssignedTarget = null;
		this.continuedAssignedTargetPos = null;
		this.continuedMobPos = null;
		this.continuedAssignedTargetTick = Long.MIN_VALUE;
		this.continuedAssignedTargetRevision = Long.MIN_VALUE;
	}
}
