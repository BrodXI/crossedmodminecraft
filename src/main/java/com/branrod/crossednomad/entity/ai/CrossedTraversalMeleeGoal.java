package com.branrod.crossednomad.entity.ai;

import java.util.EnumSet;

import com.branrod.crossednomad.entity.Crossed;
import com.branrod.crossednomad.util.CrossedNavigationHelper;

import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.ai.goal.Goal;
import net.minecraft.util.Hand;
import net.minecraft.util.math.Vec3d;

/** Attack-only V2 combat. No path requests, navigation stops, or independent stall detector. */
public final class CrossedTraversalMeleeGoal extends Goal {
	/** How long before a blow, and how near, clients get to see it coming. Neither has a say in when it lands. */
	private static final int WIND_UP_TICKS = 6;
	private static final double WIND_UP_RANGE_SQUARED = 3.4D * 3.4D;
	private final Crossed mob;
	private long nextAttackAt;
	private LivingEntity continuedAssignedTarget;
	private Vec3d continuedAssignedTargetPos;
	private Vec3d continuedMobPos;
	private long continuedAssignedTargetTick = Long.MIN_VALUE;
	private long continuedAssignedTargetRevision = Long.MIN_VALUE;

	public CrossedTraversalMeleeGoal(Crossed mob) {
		this.mob = mob;
		setControls(EnumSet.of(Control.LOOK));
	}

	@Override
	public boolean canStart() {
		return admitCurrentTarget();
	}

	@Override
	public boolean shouldContinue() {
		return admitCurrentTarget();
	}

	@Override
	public boolean shouldRunEveryTick() { return true; }

	@Override
	public void start() { this.mob.setAttacking(true); }

	@Override
	public void stop() {
		clearContinuedAssignedTarget();
		this.mob.setAttacking(false);
		this.mob.setWindingUp(false);
	}

	@Override
	public void tick() {
		LivingEntity target;
		if (canReuseContinuedAssignedTarget()) {
			target = this.continuedAssignedTarget;
		} else {
			target = this.mob.getTarget();
		}
		clearContinuedAssignedTarget();
		// Target admission may be reused from the selector's same-tick continuation check,
		// but ranged preference stays fresh in case combat visibility changed meanwhile.
		if (!canUseMeleeAgainstAdmittedTarget(target, false)) {
			this.mob.setWindingUp(false);
			return;
		}
		this.mob.getLookControl().lookAt(target, 30.0F, 30.0F);
		long now = this.mob.getWorld().getTime();
		if (now >= this.nextAttackAt && CrossedNavigationHelper.isReadyForMelee(this.mob, target)
				&& !this.mob.shouldHoldStrike(target)) {
			this.nextAttackAt = now + this.mob.getMeleeIntervalTicks();
			this.mob.noteStrike(this.nextAttackAt);
			this.mob.swingHand(Hand.MAIN_HAND);
			this.mob.tryAttack(target);
		}
		this.mob.setWindingUp(now >= this.nextAttackAt - WIND_UP_TICKS
				&& this.mob.squaredDistanceTo(target) < WIND_UP_RANGE_SQUARED);
	}

	private boolean admitCurrentTarget() {
		LivingEntity target = this.mob.getTarget();
		boolean assignedObservationFresh = target != null && this.mob.requiresFreshAssignedPlayerObservation(target);
		boolean admitted = canUseMeleeAgainstAdmittedTarget(target, assignedObservationFresh);
		if (admitted && assignedObservationFresh) {
			this.continuedAssignedTarget = target;
			this.continuedAssignedTargetPos = target.getPos();
			this.continuedMobPos = this.mob.getPos();
			this.continuedAssignedTargetTick = this.mob.getWorld().getTime();
			this.continuedAssignedTargetRevision = this.mob.getTraversalTargetRevision();
		} else {
			clearContinuedAssignedTarget();
		}
		return admitted;
	}

	private boolean canUseMeleeAgainstAdmittedTarget(LivingEntity target, boolean assignedObservationFresh) {
		if (!this.mob.isValidLiveTarget(target)) {
			return false;
		}
		boolean useRanged = assignedObservationFresh
				? this.mob.shouldUseRangedAttack(target, this.mob.canUseRangedAttack())
				: this.mob.shouldUseRangedAttack(target);
		return !useRanged;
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
