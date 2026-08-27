package com.branrod.crossednomad.entity.ai;

import java.util.EnumSet;

import com.branrod.crossednomad.cohesion.CohesionState;
import com.branrod.crossednomad.entity.AbstractCrossedEntity;

import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.ai.goal.Goal;

public class CrossedHuntLeaderSupportGoal extends Goal {
	private static final double FOLLOW_DISTANCE_SQUARED = 100.0D;
	private static final double ASSIST_DISTANCE_SQUARED = 2304.0D;
	private static final double OBJECTIVE_HARD_RETURN_DISTANCE_SQUARED = 576.0D;
	private static final int PATH_RECHECK_TICKS = 30;

	private final AbstractCrossedEntity mob;
	private int nextPathTick;

	public CrossedHuntLeaderSupportGoal(AbstractCrossedEntity mob) {
		this.mob = mob;
		this.setControls(EnumSet.of(Control.MOVE, Control.LOOK));
	}

	@Override
	public boolean canStart() {
		if (this.mob.isHuntLeader() || this.mob.getTarget() != null || this.mob.hasBrokenCohesion()) {
			return false;
		}

		AbstractCrossedEntity leader = this.mob.getHuntingPartyLeader();

		if (leader == null || !leader.isAlive()) {
			this.mob.clearHuntingPartyLeader();
			return false;
		}

		LivingEntity leaderTarget = leader.getTarget();
		double distanceToLeader = this.mob.squaredDistanceTo(leader);

		if (this.mob.isTravelingToHuntingGoal() && !isLeaderTargetValid(leader, leaderTarget)) {
			return distanceToLeader > OBJECTIVE_HARD_RETURN_DISTANCE_SQUARED;
		}

		if (getState() == CohesionState.CHAOTIC && distanceToLeader <= getFollowDistanceSquared() * 4.0D) {
			return false;
		}

		return isLeaderTargetValid(leader, leaderTarget)
				|| distanceToLeader > getFollowDistanceSquared();
	}

	@Override
	public boolean shouldContinue() {
		if (this.mob.getTarget() != null || this.mob.isHuntLeader() || this.mob.hasBrokenCohesion()) {
			return false;
		}

		AbstractCrossedEntity leader = this.mob.getHuntingPartyLeader();

		if (leader == null || !leader.isAlive()) {
			this.mob.clearHuntingPartyLeader();
			return false;
		}

		LivingEntity leaderTarget = leader.getTarget();
		double distanceToLeader = this.mob.squaredDistanceTo(leader);

		if (this.mob.isTravelingToHuntingGoal() && !isLeaderTargetValid(leader, leaderTarget)) {
			return distanceToLeader > OBJECTIVE_HARD_RETURN_DISTANCE_SQUARED;
		}

		if (getState() == CohesionState.CHAOTIC && distanceToLeader <= getFollowDistanceSquared() * 4.0D) {
			return false;
		}

		return isLeaderTargetValid(leader, leaderTarget)
				|| distanceToLeader > getFollowDistanceSquared();
	}

	@Override
	public void start() {
		this.nextPathTick = 0;
	}

	@Override
	public void tick() {
		AbstractCrossedEntity leader = this.mob.getHuntingPartyLeader();

		if (leader == null || !leader.isAlive()) {
			this.mob.clearHuntingPartyLeader();
			return;
		}

		LivingEntity leaderTarget = leader.getTarget();

		if (getState() != CohesionState.CHAOTIC && isLeaderTargetValid(leader, leaderTarget)) {
			this.mob.setTarget(leaderTarget);
			return;
		}

		this.mob.getLookControl().lookAt(leader, 20.0F, 20.0F);

		if (this.mob.squaredDistanceTo(leader) <= getFollowDistanceSquared() || this.nextPathTick-- > 0) {
			return;
		}

		this.nextPathTick = getPathRecheckTicks() + this.mob.getRandom().nextInt(20);
		this.mob.getNavigation().startMovingTo(leader, this.mob.getEffectiveHuntingPartyInvestigateSpeed());
	}

	private boolean isLeaderTargetValid(AbstractCrossedEntity leader, LivingEntity leaderTarget) {
		return leaderTarget != null
				&& leaderTarget.isAlive()
				&& this.mob.squaredDistanceTo(leader) <= ASSIST_DISTANCE_SQUARED;
	}

	private double getFollowDistanceSquared() {
		return switch (getState()) {
			case STRAINED -> FOLLOW_DISTANCE_SQUARED * 1.75D;
			case CHAOTIC -> FOLLOW_DISTANCE_SQUARED * 4.0D;
			default -> FOLLOW_DISTANCE_SQUARED;
		};
	}

	private int getPathRecheckTicks() {
		return switch (getState()) {
			case STRAINED -> 45;
			case CHAOTIC -> 75;
			default -> PATH_RECHECK_TICKS;
		};
	}

	private CohesionState getState() {
		return this.mob.getCohesionState();
	}
}
