package com.branrod.crossednomad.entity.ai;

import java.util.EnumSet;

import com.branrod.crossednomad.entity.CrewRole;
import com.branrod.crossednomad.entity.NamedCrewCrossedEntity;
import com.branrod.crossednomad.util.CrossedNavigationHelper;

import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.ai.goal.Goal;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

public class NamedCrewRangedKeepDistanceGoal extends Goal {
	private static final double TOO_CLOSE_DISTANCE_SQUARED = 25.0D;
	private static final double BLOCKED_REPOSITION_DISTANCE_SQUARED = 324.0D;
	private static final double MAX_LEADER_DISTANCE_SQUARED = 625.0D;
	private static final int PATH_RECHECK_TICKS = 18;
	private static final int MAX_FAILED_REPOSITIONS = 3;
	private static final int FAILED_REPOSITION_COOLDOWN_TICKS = 60;
	private static final double REPOSITION_PROGRESS_SQUARED = 0.25D;

	private final NamedCrewCrossedEntity mob;
	private int nextPathTick;
	private int failedRepositions;
	private long blockedUntil;
	private double lastX;
	private double lastZ;

	public NamedCrewRangedKeepDistanceGoal(NamedCrewCrossedEntity mob) {
		this.mob = mob;
		this.setControls(EnumSet.of(Control.MOVE));
	}

	@Override
	public boolean canStart() {
		return this.mob.getWorld().getTime() >= this.blockedUntil && shouldReposition();
	}

	@Override
	public boolean shouldContinue() {
		return this.mob.getWorld().getTime() >= this.blockedUntil && shouldReposition();
	}

	@Override
	public void start() {
		this.nextPathTick = 0;
		this.failedRepositions = 0;
		rememberPosition();
	}

	@Override
	public void tick() {
		LivingEntity target = this.mob.getTarget();

		if (target == null || this.nextPathTick-- > 0) {
			return;
		}

		this.nextPathTick = PATH_RECHECK_TICKS + this.mob.getRandom().nextInt(15);
		double dx = this.mob.getX() - this.lastX;
		double dz = this.mob.getZ() - this.lastZ;

		if (dx * dx + dz * dz >= REPOSITION_PROGRESS_SQUARED) {
			this.failedRepositions = 0;
			rememberPosition();
		} else if (this.mob.getNavigation().isIdle()) {
			this.failedRepositions++;
		}

		if (this.failedRepositions >= MAX_FAILED_REPOSITIONS) {
			this.blockedUntil = this.mob.getWorld().getTime() + FAILED_REPOSITION_COOLDOWN_TICKS;
			this.mob.getNavigation().stop();
			return;
		}

		Vec3d away = this.mob.getPos().subtract(target.getPos());

		if (away.horizontalLengthSquared() < 0.01D) {
			return;
		}

		Vec3d direction = away.normalize();

		if (this.mob.squaredDistanceTo(target) > TOO_CLOSE_DISTANCE_SQUARED && !this.mob.getVisibilityCache().canSee(target)) {
			double side = this.mob.getRandom().nextBoolean() ? 1.0D : -1.0D;
			direction = new Vec3d(-direction.z * side, 0.0D, direction.x * side).normalize().add(away.normalize().multiply(0.35D)).normalize();
		}

		Vec3d destination = this.mob.getPos().add(direction.multiply(6.0D));
		BlockPos rawDestination = BlockPos.ofFloored(destination.x, this.mob.getY(), destination.z);
		CrossedNavigationHelper.findNearestReachableGroundPos(this.mob, rawDestination, 3, 4)
				.ifPresentOrElse(
						pos -> this.mob.getNavigation().startMovingTo(
								pos.getX() + 0.5D,
								pos.getY(),
								pos.getZ() + 0.5D,
								1.08D),
						() -> this.failedRepositions++);
	}

	private boolean shouldReposition() {
		LivingEntity target = this.mob.getTarget();

		if (this.mob.getCrewRole() != CrewRole.RANGED
				|| this.mob.getCohesionState().isChaoticOrWorse()
				|| target == null
				|| !this.mob.canUseRangedAttack()
				|| !isCloseEnoughToLeader()) {
			return false;
		}

		double distanceSquared = this.mob.squaredDistanceTo(target);
		return distanceSquared <= TOO_CLOSE_DISTANCE_SQUARED * 1.8D
				|| distanceSquared <= BLOCKED_REPOSITION_DISTANCE_SQUARED && !this.mob.getVisibilityCache().canSee(target);
	}

	private boolean isCloseEnoughToLeader() {
		var leader = this.mob.getCrewLeader();
		return leader == null || this.mob.squaredDistanceTo(leader) <= MAX_LEADER_DISTANCE_SQUARED;
	}

	private void rememberPosition() {
		this.lastX = this.mob.getX();
		this.lastZ = this.mob.getZ();
	}
}
