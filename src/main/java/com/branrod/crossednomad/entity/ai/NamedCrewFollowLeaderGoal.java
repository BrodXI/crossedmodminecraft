package com.branrod.crossednomad.entity.ai;

import java.util.EnumSet;

import com.branrod.crossednomad.cohesion.CohesionState;
import com.branrod.crossednomad.entity.AbstractCrossedEntity;
import com.branrod.crossednomad.entity.CrewRole;

import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.ai.goal.Goal;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.math.BlockPos;

public class NamedCrewFollowLeaderGoal extends Goal {
	private static final double ASSIST_DISTANCE_SQUARED = 2304.0D;
	private static final double HARD_RETURN_DISTANCE_SQUARED = 1024.0D;
	private static final double OBJECTIVE_HARD_RETURN_DISTANCE_SQUARED = 576.0D;
	private static final int PATH_RECHECK_TICKS = 30;
	private static final long COPIED_OBJECTIVE_TICKS = 1200L;

	private final AbstractCrossedEntity mob;
	private int nextPathTick;

	public NamedCrewFollowLeaderGoal(AbstractCrossedEntity mob) {
		this.mob = mob;
		this.setControls(EnumSet.of(Control.MOVE, Control.LOOK));
	}

	@Override
	public boolean canStart() {
		if (!isCrewFollower() || this.mob.hasBrokenCohesion()) {
			return false;
		}

		AbstractCrossedEntity leader = this.mob.getCrewLeader();

		if (leader == null || !leader.isAlive()) {
			return false;
		}

		LivingEntity currentTarget = this.mob.getTarget();
		double distanceToLeader = this.mob.squaredDistanceTo(leader);

		if (currentTarget instanceof PlayerEntity && currentTarget.isAlive()) {
			return distanceToLeader > getHardReturnDistanceSquared();
		}

		if (this.mob.isTravelingToHuntingGoal() && !shouldAssistLeader(leader)) {
			return distanceToLeader > getObjectiveHardReturnDistanceSquared();
		}

		if (getState() == CohesionState.CHAOTIC && distanceToLeader <= getHardReturnDistanceSquared() && !shouldAssistLeader(leader)) {
			return false;
		}

		return shouldAssistLeader(leader)
				|| shouldCopyLeaderObjective(leader)
				|| distanceToLeader > getFollowStartDistanceSquared();
	}

	@Override
	public boolean shouldContinue() {
		if (!isCrewFollower() || this.mob.hasBrokenCohesion()) {
			return false;
		}

		AbstractCrossedEntity leader = this.mob.getCrewLeader();

		if (leader == null || !leader.isAlive()) {
			return false;
		}

		LivingEntity currentTarget = this.mob.getTarget();
		double distanceToLeader = this.mob.squaredDistanceTo(leader);

		if (currentTarget instanceof PlayerEntity && currentTarget.isAlive()) {
			return distanceToLeader > getHardReturnDistanceSquared();
		}

		if (this.mob.isTravelingToHuntingGoal() && !shouldAssistLeader(leader)) {
			return distanceToLeader > getObjectiveHardReturnDistanceSquared();
		}

		if (getState() == CohesionState.CHAOTIC && distanceToLeader <= getHardReturnDistanceSquared() && !shouldAssistLeader(leader)) {
			return false;
		}

		return shouldAssistLeader(leader)
				|| shouldCopyLeaderObjective(leader)
				|| distanceToLeader > getFollowStopDistanceSquared();
	}

	@Override
	public void start() {
		this.nextPathTick = 0;
	}

	@Override
	public void tick() {
		AbstractCrossedEntity leader = this.mob.getCrewLeader();

		if (leader == null || !leader.isAlive()) {
			return;
		}

		copyLeaderFocus(leader);
		this.mob.getLookControl().lookAt(leader, 20.0F, 20.0F);

		if (this.mob.squaredDistanceTo(leader) <= getFollowStopDistanceSquared() || this.nextPathTick-- > 0) {
			return;
		}

		this.nextPathTick = getPathRecheckTicks() + this.mob.getRandom().nextInt(20);
		this.mob.getNavigation().startMovingTo(leader, getFollowSpeed());
	}

	private boolean isCrewFollower() {
		return this.mob.isNamedCrewMember() && !this.mob.isCrewLeader();
	}

	private boolean shouldAssistLeader(AbstractCrossedEntity leader) {
		LivingEntity leaderTarget = leader.getTarget();
		LivingEntity currentTarget = this.mob.getTarget();

		return isLeaderTargetValid(leader, leaderTarget)
				&& currentTarget != leaderTarget
				&& !(currentTarget instanceof PlayerEntity && currentTarget.isAlive());
	}

	private boolean shouldCopyLeaderObjective(AbstractCrossedEntity leader) {
		return !getState().isChaoticOrWorse()
				&& this.mob.getTarget() == null
				&& (leader.hasActiveHuntingPartyInvestigation()
						|| leader.hasActiveLastKnownTargetSearch()
						|| leader.hasActiveVillageWarningInvestigation());
	}

	private void copyLeaderFocus(AbstractCrossedEntity leader) {
		LivingEntity leaderTarget = leader.getTarget();
		LivingEntity currentTarget = this.mob.getTarget();

		if (isLeaderTargetValid(leader, leaderTarget)
				&& !(currentTarget instanceof PlayerEntity && currentTarget.isAlive())) {
			this.mob.setTarget(leaderTarget);
			return;
		}

		if (getState().isChaoticOrWorse()) {
			return;
		}

		if (leader.hasActiveHuntingPartyInvestigation() && leader.getHuntingPartyInvestigationTarget() != null) {
			this.mob.setHuntingPartyInvestigationTarget(leader.getHuntingPartyInvestigationTarget(), COPIED_OBJECTIVE_TICKS);
		}

		if (leader.hasActiveLastKnownTargetSearch() && leader.getLastKnownTargetPos() != null) {
			this.mob.startLastKnownTargetSearch(leader.getLastKnownTargetPos());
		}

		if (leader.hasActiveVillageWarningInvestigation()) {
			BlockPos warning = leader.getVillageWarningInvestigationTarget();

			if (warning != null) {
				this.mob.setVillageWarningInvestigationTarget(warning, COPIED_OBJECTIVE_TICKS);
			}
		}
	}

	private boolean isLeaderTargetValid(AbstractCrossedEntity leader, LivingEntity leaderTarget) {
		return leaderTarget != null
				&& leaderTarget.isAlive()
				&& !(leaderTarget instanceof AbstractCrossedEntity)
				&& this.mob.squaredDistanceTo(leader) <= ASSIST_DISTANCE_SQUARED;
	}

	private double getFollowStartDistanceSquared() {
		return applyDistanceMultiplier(switch (this.mob.getCrewRole()) {
			case GUARD -> 64.0D;
			case RANGED, BREACHER -> 196.0D;
			case SCOUT -> 484.0D;
			default -> 144.0D;
		});
	}

	private double getFollowStopDistanceSquared() {
		return applyDistanceMultiplier(switch (this.mob.getCrewRole()) {
			case GUARD -> 36.0D;
			case RANGED, BREACHER -> 100.0D;
			case SCOUT -> 256.0D;
			default -> 81.0D;
		});
	}

	private double getFollowSpeed() {
		double speed = this.mob.getCrewRole() == CrewRole.SCOUT ? 1.12D : this.mob.getEffectiveHuntingPartyInvestigateSpeed();

		return switch (getState()) {
			case STRAINED -> speed * 0.94D;
			case CHAOTIC -> speed * 0.82D;
			default -> speed;
		};
	}

	private double getHardReturnDistanceSquared() {
		return applyDistanceMultiplier(HARD_RETURN_DISTANCE_SQUARED);
	}

	private double getObjectiveHardReturnDistanceSquared() {
		return applyDistanceMultiplier(OBJECTIVE_HARD_RETURN_DISTANCE_SQUARED);
	}

	private double applyDistanceMultiplier(double distanceSquared) {
		return switch (getState()) {
			case STRAINED -> distanceSquared * 1.70D;
			case CHAOTIC -> distanceSquared * 3.0D;
			default -> distanceSquared;
		};
	}

	private int getPathRecheckTicks() {
		return switch (getState()) {
			case STRAINED -> 45;
			case CHAOTIC -> 70;
			default -> PATH_RECHECK_TICKS;
		};
	}

	private CohesionState getState() {
		return this.mob.getCohesionState();
	}
}
