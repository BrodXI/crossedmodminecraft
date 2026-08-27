package com.branrod.crossednomad.entity.ai;

import com.branrod.crossednomad.entity.AbstractCrossedEntity;
import com.branrod.crossednomad.pressure.PressureSettings;
import com.branrod.crossednomad.util.CrossedNavigationHelper;
import com.branrod.crossednomad.util.CrossedTerrainCoordinator;
import com.branrod.crossednomad.util.CrossedTerrainGeometry;

import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.entity.ai.pathing.Path;
import net.minecraft.entity.ai.pathing.PathNode;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.GameRules;

/**
 * Keeps vanilla melee behavior, but adds a bounded recovery path when a chase
 * has stopped making progress and neither the build nor breach goal has taken over.
 */
public final class CrossedMeleeAttackGoal extends MeleeAttackGoal {
	private static final int STALLED_CHASE_TICKS = 24;
	private static final int RECOVERY_COOLDOWN_TICKS = 20;
	private static final double OBJECTIVE_PROGRESS_DELTA_SQUARED = 0.35D;
	private static final double BUILDER_HANDOFF_VERTICAL_DIFFERENCE = 0.5D;
	private static final double BUILDER_HANDOFF_HORIZONTAL_DISTANCE_SQUARED = 36.0D;
	private static final int PATH_SAFETY_CACHE_TICKS = 10;
	private static final int CROWD_PASSAGE_STALL_TICKS = 10;
	private static final int CROWD_PASSAGE_YIELD_TICKS = 24;
	private static final int CROWD_PASSAGE_RETRY_TICKS = 8;
	private static final int CROWD_PASSAGE_COOLDOWN_TICKS = 50;
	private static final double CROWD_BLOCKER_RADIUS_SQUARED = 2.25D;
	private static final double PHYSICAL_PROGRESS_DISTANCE_SQUARED = 0.04D;

	private final AbstractCrossedEntity crossed;
	private final double speed;
	private LivingEntity trackedTarget;
	private double bestObjectiveDistanceSquared;
	private Vec3d lastPhysicalProgressPos;
	private int stalledTicks;
	private long nextRecoveryTime;
	private Path validatedTerrainPath;
	private int validatedTerrainPathNodeIndex = -1;
	private long terrainPathValidationExpiresAt;
	private boolean validatedTerrainPathSafe;
	private long crowdYieldUntil;
	private long nextCrowdPassageAttemptAt;
	private long nextTerrainHandoffAttemptAt;

	public CrossedMeleeAttackGoal(AbstractCrossedEntity mob, double speed, boolean pauseWhenMobIdle) {
		super(mob, speed, pauseWhenMobIdle);
		this.crossed = mob;
		this.speed = speed;
	}

	public boolean isCrowdPassageYielding() {
		return this.crowdYieldUntil > this.crossed.getWorld().getTime();
	}

	/**
	 * Bounded server-side state for failed-runtime diagnostics. This deliberately
	 * exposes decisions rather than dumping path internals every tick, so GameTests
	 * can identify the first stalled chase transition without producing log spam.
	 */
	public String getDebugSummary() {
		long now = this.crossed.getWorld().getTime();
		Path path = this.crossed.getNavigation().getCurrentPath();
		String pathState;
		if (path == null) {
			pathState = "none";
		} else {
			int index = path.getCurrentNodeIndex();
			PathNode node = index >= 0 && index < path.getLength() ? path.getNode(index) : null;
			pathState = index + "/" + path.getLength()
					+ (node == null ? "" : "@" + node.x + "," + node.y + "," + node.z)
					+ (path.isFinished() ? ":done" : "");
		}
		return "melee tracked=" + (this.trackedTarget != null && this.trackedTarget == this.crossed.getTarget())
				+ " stall=" + this.stalledTicks
				+ " yield=" + Math.max(0L, this.crowdYieldUntil - now)
				+ " crowdWait=" + Math.max(0L, this.nextCrowdPassageAttemptAt - now)
				+ " recoverWait=" + Math.max(0L, this.nextRecoveryTime - now)
				+ " handoffWait=" + Math.max(0L, this.nextTerrainHandoffAttemptAt - now)
				+ " nav=" + (this.crossed.getNavigation().isIdle() ? "idle" : pathState);
	}

	@Override
	public void start() {
		super.start();
		resetProgress(this.crossed.getTarget());
		stopUnsafeNavigation(this.crossed.getTarget());
	}

	@Override
	public void stop() {
		super.stop();
		resetProgress(null);
	}

	@Override
	public boolean shouldContinue() {
		LivingEntity target = this.crossed.getTarget();
		if (this.crowdYieldUntil > 0L) {
			if (this.crowdYieldUntil > this.crossed.getWorld().getTime()
					&& target == this.trackedTarget
					&& isCrowdYieldTargetValid(target)) {
				return true;
			}
			clearCrowdPassageYield();
		}
		return super.shouldContinue();
	}

	@Override
	public void tick() {
		LivingEntity activeTarget = this.crossed.getTarget();
		long now = this.crossed.getWorld().getTime();
		if (isCrowdYieldTargetValid(activeTarget)
				&& CrossedTerrainCoordinator.shouldYieldToSharedRoute(
						this.crossed,
						activeTarget.getBlockPos(),
						activeTarget.getUuid())) {
			// A terrain route is a multi-stage ownership unit, not merely one block
			// claim. Hold followers before its unfinished frontier so they cannot pack
			// the bridge or shaft and lift/pin the elected executor.
			this.crossed.getNavigation().stop();
			this.crossed.getLookControl().lookAt(activeTarget, 30.0F, 30.0F);
			this.stalledTicks = 0;
			return;
		}
		if (tickCrowdPassageYield(activeTarget, now)) {
			return;
		}

		super.tick();

		LivingEntity target = this.crossed.getTarget();

		if (target == null || !target.isAlive() || target.isRemoved()) {
			resetProgress(null);
			return;
		}

		if (target != this.trackedTarget) {
			resetProgress(target);
		}

		// MeleeAttackGoal can accept a route whose landing is many blocks below a
		// ravine edge. Stop it in the same goal tick, before navigation advances the
		// entity, so the higher-priority terrain goal can bridge from stable ground.
		if (stopUnsafeNavigation(target)) {
			this.stalledTicks = Math.max(this.stalledTicks, STALLED_CHASE_TICKS);
			requestTerrainHandoff(target, now);
			return;
		}

		double objectiveDistanceSquared = this.crossed.squaredDistanceTo(target);
		Path currentPath = this.crossed.getNavigation().getCurrentPath();
		Vec3d currentPos = this.crossed.getPos();
		boolean physicalProgress = this.lastPhysicalProgressPos == null
				|| hasUsefulPhysicalProgress(
						this.lastPhysicalProgressPos.x,
						this.lastPhysicalProgressPos.z,
						currentPos.x,
						currentPos.z,
						target.getX(),
						target.getZ());

		if (this.crossed.isInAttackRange(target)
				|| objectiveDistanceSquared + OBJECTIVE_PROGRESS_DELTA_SQUARED < this.bestObjectiveDistanceSquared
				|| physicalProgress) {
			this.bestObjectiveDistanceSquared = Math.min(this.bestObjectiveDistanceSquared, objectiveDistanceSquared);
			this.lastPhysicalProgressPos = currentPos;
			this.stalledTicks = 0;
			return;
		}

		this.stalledTicks += this.crossed.horizontalCollision || this.crossed.getNavigation().isIdle() ? 2 : 1;
		now = this.crossed.getWorld().getTime();

		if (tryStartCrowdPassageYield(target, now)) {
			return;
		}
		if (tryAssistSafeAdjacentPathNode(target, currentPath)) {
			return;
		}

		if (this.stalledTicks < STALLED_CHASE_TICKS || now < this.nextRecoveryTime || shouldYieldToBuilder(target)) {
			return;
		}
		if (requestTerrainHandoff(target, now)) {
			return;
		}

		// On natural cliffs and ravines the closest three-block ring is often on the
		// wrong side of the obstacle. The helper keeps this to a bounded candidate
		// budget while allowing recovery to choose a genuine side approach.
		CrossedNavigationHelper.findBestReachableApproachPath(this.crossed, target.getBlockPos(), 2, 6, 4)
				.ifPresentOrElse(
						approach -> this.crossed.getNavigation().startMovingAlong(approach.path(), this.speed),
						() -> this.crossed.getNavigation().recalculatePath());

		this.nextRecoveryTime = now + RECOVERY_COOLDOWN_TICKS;
		this.bestObjectiveDistanceSquared = objectiveDistanceSquared;
		this.lastPhysicalProgressPos = this.crossed.getPos();
		this.stalledTicks = 0;
	}

	static boolean hasPhysicalProgress(double lastX, double lastZ, double currentX, double currentZ) {
		double dx = currentX - lastX;
		double dz = currentZ - lastZ;
		return dx * dx + dz * dz >= PHYSICAL_PROGRESS_DISTANCE_SQUARED;
	}

	static boolean hasUsefulPhysicalProgress(
			double lastX,
			double lastZ,
			double currentX,
			double currentZ,
			double targetX,
			double targetZ) {
		if (!hasPhysicalProgress(lastX, lastZ, currentX, currentZ)) {
			return false;
		}

		double movementX = currentX - lastX;
		double movementZ = currentZ - lastZ;
		double targetXFromAnchor = targetX - lastX;
		double targetZFromAnchor = targetZ - lastZ;
		// Path-node advancement already proves a real lateral contour. The fallback
		// physical sample must have positive projection toward the target so collision
		// jitter cannot reset recovery forever while the same path node remains active.
		// Because rejected movement leaves the anchor in place, returning to the same
		// lateral extreme cannot count again either.
		return movementX * targetXFromAnchor + movementZ * targetZFromAnchor > 0.01D;
	}

	private boolean tryAssistSafeAdjacentPathNode(LivingEntity target, Path path) {
		if (this.stalledTicks < CROWD_PASSAGE_STALL_TICKS
				|| target == null
				|| path == null
				|| path.getLength() <= 0
				|| !this.crossed.isOnGround()) {
			return false;
		}

		int first = Math.max(0, Math.min(path.getCurrentNodeIndex(), path.getLength() - 1));
		BlockPos actorCell = this.crossed.getBlockPos();
		for (int index = first; index < Math.min(path.getLength(), first + 2); index++) {
			PathNode node = path.getNode(index);
			BlockPos destination = node == null ? null : node.getBlockPos();
			if (destination == null
					|| destination.equals(actorCell)
					|| !CrossedNavigationHelper.isValidGroundPos(this.crossed.getWorld(), destination)) {
				continue;
			}

			double standY = CrossedTerrainGeometry.findStandY(
					this.crossed.getWorld(), destination, this.crossed.getWidth());
			double distanceSquared = this.crossed.squaredDistanceTo(
					destination.getX() + 0.5D,
					standY,
					destination.getZ() + 0.5D);
			if (!CrossedTerrainAccessGoal.shouldUseLocalMoveAssist(
					true,
					true,
					actorCell,
					destination,
					Math.abs(this.crossed.getY() - standY),
					distanceSquared)) {
				continue;
			}

			double targetDx = target.getX() - this.crossed.getX();
			double targetDz = target.getZ() - this.crossed.getZ();
			double nodeDx = destination.getX() + 0.5D - this.crossed.getX();
			double nodeDz = destination.getZ() + 0.5D - this.crossed.getZ();
			if (targetDx * nodeDx + targetDz * nodeDz < -0.01D) {
				continue;
			}

			this.crossed.getMoveControl().moveTo(
					destination.getX() + 0.5D,
					standY,
					destination.getZ() + 0.5D,
					Math.min(0.8D, this.speed));
			if (shouldPulseAdjacentStepJump(
					this.crossed.isOnGround(),
					Math.abs(this.crossed.getY() - standY),
					distanceSquared)) {
				// A valid path can still stall with forward velocity at the seam between
				// a constructed support and its safe landing. Use vanilla jump control to
				// clear that adjacent seam; no position or velocity is injected.
				this.crossed.getJumpControl().setActive();
			}
			return true;
		}

		return false;
	}

	static boolean shouldPulseAdjacentStepJump(
			boolean onGround,
			double verticalDistance,
			double distanceSquared) {
		return onGround
				&& Double.isFinite(verticalDistance)
				&& verticalDistance <= 0.25D
				&& Double.isFinite(distanceSquared)
				&& distanceSquared > 0.64D
				&& distanceSquared <= 2.25D;
	}

	private boolean requestTerrainHandoff(LivingEntity target, long now) {
		Path currentPath = this.crossed.getNavigation().getCurrentPath();
		boolean usableOrdinaryPath = target != null
				&& CrossedNavigationHelper.isPathUsableForMelee(this.crossed, currentPath, target);
		if (!shouldRequestTerrainHandoff(
				PressureSettings.isTerrainTraversalEnabled(),
				isCrowdYieldTargetValid(target),
				target != null && this.crossed.isInAttackRange(target),
				usableOrdinaryPath,
				this.stalledTicks)
				|| now < this.nextTerrainHandoffAttemptAt) {
			return false;
		}

		// Terrain access has a higher goal priority and will preempt this goal only
		// when it has a verified plan. Do not terminate melee merely to ask: a valid
		// natural path may make terrain decline, and resetting melee here would erase
		// the accumulated crowd-stall evidence on every request.
		this.nextTerrainHandoffAttemptAt = now + RECOVERY_COOLDOWN_TICKS;
		this.crossed.getNavigation().stop();
		return true;
	}

	static boolean shouldRequestTerrainHandoff(
			boolean terrainTraversalEnabled,
			boolean chaseableTarget,
			boolean inAttackRange,
			boolean usableOrdinaryPath,
			int stalledTicks) {
		return terrainTraversalEnabled
				&& chaseableTarget
				&& !inAttackRange
				&& !usableOrdinaryPath
				&& stalledTicks >= STALLED_CHASE_TICKS;
	}

	private boolean tryStartCrowdPassageYield(LivingEntity target, long now) {
		if (!shouldSeekCrowdPassageBlocker(
				isCrowdYieldTargetValid(target),
				this.crossed.isInAttackRange(target),
				this.crossed.isInConstrictedPassageToward(target),
				this.stalledTicks,
				now,
				this.nextCrowdPassageAttemptAt)) {
			return false;
		}

		AbstractCrossedEntity blocker = null;
		double selfTargetDistanceSquared = this.crossed.squaredDistanceTo(target);
		for (AbstractCrossedEntity other : this.crossed.getWorld().getEntitiesByClass(
				AbstractCrossedEntity.class,
				this.crossed.getBoundingBox().expand(1.25D, 0.75D, 1.25D),
				other -> other != this.crossed
						&& other.isAlive()
						&& !other.isRemoved()
						&& other.getTarget() == target
						&& shouldYieldPassage(
								this.crossed.getId(),
								selfTargetDistanceSquared,
								other.getId(),
								other.squaredDistanceTo(target),
								other.isTerrainModificationActive())
						&& other.isInConstrictedPassageToward(target)
						&& isPassageBlockerAhead(other, target)
						&& other.squaredDistanceTo(this.crossed) <= CROWD_BLOCKER_RADIUS_SQUARED)) {
			double otherTargetDistanceSquared = other.squaredDistanceTo(target);
			double blockerTargetDistanceSquared = blocker == null
					? Double.POSITIVE_INFINITY
					: blocker.squaredDistanceTo(target);
			if (blocker == null
					|| other.isTerrainModificationActive() && !blocker.isTerrainModificationActive()
					|| other.isTerrainModificationActive() == blocker.isTerrainModificationActive()
							&& (otherTargetDistanceSquared + 0.01D < blockerTargetDistanceSquared
									|| Math.abs(otherTargetDistanceSquared - blockerTargetDistanceSquared) <= 0.01D
											&& other.getId() < blocker.getId())) {
				blocker = other;
			}
		}

		if (blocker == null) {
			this.nextCrowdPassageAttemptAt = now + CROWD_PASSAGE_RETRY_TICKS;
			return false;
		}

		// Entity order provides deterministic right-of-way. The loser only pauses;
		// it is never teleported, shoved laterally, or given manual velocity, which
		// keeps this safe beside bridges and cliffs while the lower-id mob clears the
		// shared aperture.
		this.crowdYieldUntil = now + CROWD_PASSAGE_YIELD_TICKS;
		this.nextCrowdPassageAttemptAt = now + CROWD_PASSAGE_COOLDOWN_TICKS;
		this.crossed.getNavigation().stop();
		this.stalledTicks = 0;
		return true;
	}

	static boolean shouldYieldPassage(
			int selfId,
			double selfTargetDistanceSquared,
			int otherId,
			double otherTargetDistanceSquared,
			boolean otherIsModifyingTerrain) {
		// A traversal-only terrain plan is not privileged: several such plans may
		// run at once after construction, and treating all of them as workers makes
		// every actor yield to every other actor. Drain a physical choke front-to-back;
		// entity id is only the stable tie-breaker for actors equally far from the
		// objective. Only a current world modifier outranks that spatial queue.
		return otherIsModifyingTerrain
				|| Double.isFinite(selfTargetDistanceSquared)
						&& Double.isFinite(otherTargetDistanceSquared)
						&& (otherTargetDistanceSquared + 0.01D < selfTargetDistanceSquared
								|| Math.abs(otherTargetDistanceSquared - selfTargetDistanceSquared) <= 0.01D
										&& otherId < selfId);
	}

	static boolean shouldSeekCrowdPassageBlocker(
			boolean chaseableTarget,
			boolean inAttackRange,
			boolean constrictedPassage,
			int stalledTicks,
			long now,
			long nextAttemptAt) {
		// Entity collision does not reliably set horizontalCollision. Requiring it
		// leaves a packed one-wide bridge with no elected leader even though every
		// path is valid. No-progress, actual constricted geometry, and a nearby
		// qualifying blocker (checked by the caller) are the bounded evidence.
		return chaseableTarget
				&& !inAttackRange
				&& constrictedPassage
				&& stalledTicks >= CROWD_PASSAGE_STALL_TICKS
				&& now >= nextAttemptAt;
	}

	private boolean isCrowdYieldTargetValid(LivingEntity target) {
		if (target == null) {
			return false;
		}

		boolean spectator = target instanceof PlayerEntity player && player.isSpectator();
		boolean creative = target instanceof PlayerEntity player && player.isCreative();
		return isCrowdYieldTargetValid(
				target.isAlive(),
				target.isRemoved(),
				target.getWorld() == this.crossed.getWorld(),
				spectator,
				creative);
	}

	static boolean isCrowdYieldTargetValid(
			boolean alive,
			boolean removed,
			boolean sameWorld,
			boolean spectator,
			boolean creative) {
		return alive && !removed && sameWorld && !spectator && !creative;
	}

	private boolean isPassageBlockerAhead(AbstractCrossedEntity other, LivingEntity target) {
		double targetDx = target.getX() - this.crossed.getX();
		double targetDz = target.getZ() - this.crossed.getZ();
		double targetLength = Math.sqrt(targetDx * targetDx + targetDz * targetDz);
		if (targetLength < 0.001D) {
			return true;
		}

		double otherDx = other.getX() - this.crossed.getX();
		double otherDz = other.getZ() - this.crossed.getZ();
		return (otherDx * targetDx + otherDz * targetDz) / targetLength >= -0.05D;
	}

	private boolean tickCrowdPassageYield(LivingEntity target, long now) {
		if (this.crowdYieldUntil <= 0L) {
			return false;
		}

		if (!isCrowdYieldTargetValid(target)
				|| target != this.trackedTarget
				|| now >= this.crowdYieldUntil) {
			clearCrowdPassageYield();
			return false;
		}

		this.crossed.getNavigation().stop();
		this.crossed.getLookControl().lookAt(target, 30.0F, 30.0F);
		return true;
	}

	private void clearCrowdPassageYield() {
		this.crowdYieldUntil = 0L;
	}

	private boolean shouldYieldToBuilder(LivingEntity target) {
		if (!PressureSettings.isTerrainTraversalEnabled()
				|| !this.crossed.getWorld().getGameRules().getBoolean(GameRules.DO_MOB_GRIEFING)
				|| !this.crossed.canBuildToReach()
				|| !this.crossed.isTerrainAccessActiveFor(target)
				|| this.crossed.getBuildBlocksAvailable() <= 0
				|| this.crossed.isBuildUpCoolingDown()) {
			return false;
		}

		BlockPos mobPos = this.crossed.getBlockPos();
		BlockPos targetPos = target.getBlockPos();
		double dx = targetPos.getX() - mobPos.getX();
		double dz = targetPos.getZ() - mobPos.getZ();
		return target.getY() - this.crossed.getY() > BUILDER_HANDOFF_VERTICAL_DIFFERENCE
				&& dx * dx + dz * dz <= BUILDER_HANDOFF_HORIZONTAL_DISTANCE_SQUARED;
	}

	private void resetProgress(LivingEntity target) {
		this.trackedTarget = target;
		this.bestObjectiveDistanceSquared = target == null
				? Double.POSITIVE_INFINITY
				: this.crossed.squaredDistanceTo(target);
		this.lastPhysicalProgressPos = this.crossed.getPos();
		this.stalledTicks = 0;
		this.nextRecoveryTime = 0L;
		this.nextCrowdPassageAttemptAt = 0L;
		this.nextTerrainHandoffAttemptAt = 0L;
		clearCrowdPassageYield();
		clearPathSafetyCache();
	}

	private boolean stopUnsafeNavigation(LivingEntity target) {
		Path path = this.crossed.getNavigation().getCurrentPath();
		if (path == null || target == null) {
			return false;
		}

		long now = this.crossed.getWorld().getTime();
		int nodeIndex = path.getCurrentNodeIndex();
		if (!CrossedNavigationHelper.isImmediateTerrainSafePath(
				this.crossed,
				path,
				PressureSettings.getTerrainMaxSafeDrop())) {
			this.crossed.getNavigation().stop();
			clearPathSafetyCache();
			return true;
		}

		if (path != this.validatedTerrainPath
				|| nodeIndex != this.validatedTerrainPathNodeIndex
				|| now >= this.terrainPathValidationExpiresAt) {
			this.validatedTerrainPath = path;
			this.validatedTerrainPathNodeIndex = nodeIndex;
			this.validatedTerrainPathSafe = CrossedNavigationHelper.isTerrainSafePath(
					this.crossed,
					path,
					PressureSettings.getTerrainMaxSafeDrop());
			this.terrainPathValidationExpiresAt = now + PATH_SAFETY_CACHE_TICKS;
		}

		if (this.validatedTerrainPathSafe) {
			return false;
		}

		this.crossed.getNavigation().stop();
		clearPathSafetyCache();
		return true;
	}

	private void clearPathSafetyCache() {
		this.validatedTerrainPath = null;
		this.validatedTerrainPathNodeIndex = -1;
		this.terrainPathValidationExpiresAt = 0L;
		this.validatedTerrainPathSafe = false;
	}
}
