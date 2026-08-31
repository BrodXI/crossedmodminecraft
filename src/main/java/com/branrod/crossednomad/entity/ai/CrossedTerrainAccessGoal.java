package com.branrod.crossednomad.entity.ai;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import com.branrod.crossednomad.entity.AbstractCrossedEntity;
import com.branrod.crossednomad.entity.ai.CrossedTerrainPlanner.ActionType;
import com.branrod.crossednomad.entity.ai.CrossedTerrainPlanner.TerrainAction;
import com.branrod.crossednomad.entity.ai.CrossedTerrainPlanner.TerrainActionKey;
import com.branrod.crossednomad.entity.ai.CrossedTerrainPlanner.TerrainPlan;
import com.branrod.crossednomad.pressure.DisturbanceManager;
import com.branrod.crossednomad.pressure.PressureSettings;
import com.branrod.crossednomad.util.CrossedBlockBreakHelper;
import com.branrod.crossednomad.util.CrossedBlockBreakHelper.BreakTier;
import com.branrod.crossednomad.util.CrossedNaturalPathProbe;
import com.branrod.crossednomad.util.CrossedNavigationHelper;
import com.branrod.crossednomad.util.CrossedTerrainCoordinator;
import com.branrod.crossednomad.util.CrossedTerrainGeometry;
import com.branrod.crossednomad.util.CrossedWorldModificationPolicy;

import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.DoorBlock;
import net.minecraft.block.FallingBlock;
import net.minecraft.block.TrapdoorBlock;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.ai.goal.Goal;
import net.minecraft.entity.ai.pathing.NavigationType;
import net.minecraft.entity.ai.pathing.Path;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.registry.RegistryKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.registry.tag.FluidTags;
import net.minecraft.sound.SoundEvents;
import net.minecraft.state.property.Properties;
import net.minecraft.util.Hand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

/**
 * Executes a bounded {@link CrossedTerrainPlanner} plan without assuming that
 * the world remains unchanged after planning. Normal navigation receives a
 * short no-progress grace period first; every world action is then revalidated
 * immediately before its windup and again at commit time.
 *
 * <p>The same executor handles a live chase target and persisted last-known,
 * hunt, village-warning, or raid objectives. A vanished live target always
 * invalidates its current destructive plan before any remembered search begins.</p>
 */
public final class CrossedTerrainAccessGoal extends Goal {
	private static final int BLOCK_BREAK_WORLD_EVENT = 2001;
	private static final int ACCESS_STALL_TICKS = 16;
	private static final int IDLE_ACCESS_STALL_TICKS = 10;
	private static final int BREACH_PROBE_CONFIRMATION_GAP_TICKS = 10;
	private static final int BREACH_OBSTRUCTION_STALL_TICKS = 32;
	private static final int NORMAL_PATH_RECHECK_TICKS = 12;
	private static final int NORMAL_PATH_ENTRY_LOOKAHEAD_NODES = 8;
	private static final int MOVE_RETRY_TICKS = 7;
	private static final int MOVE_ACTION_TIMEOUT_TICKS = 60;
	private static final int MOVE_NO_PROGRESS_TIMEOUT_TICKS = 28;
	private static final int WATER_EXIT_ACTION_TIMEOUT_TICKS = 100;
	private static final int WATER_EXIT_NO_PROGRESS_TIMEOUT_TICKS = 40;
	private static final int OPEN_WINDUP_TICKS = 4;
	private static final int OPEN_DROP_FALL_TIMEOUT_TICKS = 80;
	private static final int DROP_DOWN_ACTION_TIMEOUT_TICKS = 80;
	private static final int DROP_DOWN_FALL_TIMEOUT_TICKS = 80;
	private static final int DROP_DOWN_CLAIM_WAIT_TICKS =
			DROP_DOWN_ACTION_TIMEOUT_TICKS + DROP_DOWN_FALL_TIMEOUT_TICKS + 20;
	private static final int ACTION_TIMEOUT_GRACE_TICKS = 40;
	private static final int ACTION_CLAIM_WAIT_TICKS = 45;
	private static final int WORLD_MODIFICATION_CLAIM_WAIT_TICKS = 400;
	private static final int CLAIM_REFRESH_INTERVAL_TICKS = 20;
	private static final int PILLAR_ACTION_TIMEOUT_TICKS = 80;
	private static final int PILLAR_LAND_TIMEOUT_TICKS = 35;
	private static final int PLACEMENT_CENTERING_TIMEOUT_TICKS = 80;
	private static final int LOCAL_MOVE_ASSIST_STALL_TICKS = 6;
	private static final int BUILD_BUDGET_WAIT_GRACE_TICKS = 40;
	private static final int GRAVITY_ENVELOPE_MAX_CELLS = 32;
	private static final int GRAVITY_SETTLEMENT_TIMEOUT_TICKS = 120;
	private static final int GRAVITY_STABLE_CONFIRMATION_TICKS = 3;
	private static final int MAX_REPEATED_GRAVITY_REJECTIONS = 3;
	private static final int GRAVITY_REJECTION_WINDOW_TICKS = 400;
	private static final int MAX_FAILED_PLAN_BACKOFF_TICKS = 200;
	private static final int MAX_CONSECUTIVE_PLAN_FAILURES = 5;
	private static final int HARD_FAILURE_BACKOFF_TICKS = 600;
	private static final int FAILED_ACTION_TTL_TICKS = 1200;
	private static final int MAX_REMEMBERED_FAILED_ACTIONS = 12;
	private static final int MAX_PLANS_PER_SERVER_TICK = 4;
	private static final int MAX_NORMAL_PATH_PROBES_PER_SERVER_TICK = 8;
	private static final int MAX_CLAIMED_PATH_PROBES_PER_SERVER_TICK = 4;
	private static final double OBJECTIVE_PROGRESS_DELTA_SQUARED = 0.35D;
	private static final double PHYSICAL_STALL_PROGRESS_DISTANCE_SQUARED = 0.16D;
	private static final double MOVE_DISTANCE_IMPROVEMENT = 0.05D;
	private static final double MAX_WORK_DISTANCE_SQUARED = 12.25D;
	private static final double MAX_OBJECTIVE_DRIFT_SQUARED = 64.0D;
	private static final double MAX_LIVE_TARGET_DRIFT_SQUARED = 36.0D;
	private static final double MAX_UNCOMMITTED_LIVE_MUTATION_DRIFT_SQUARED = 1.0D;
	private static final double MAX_TARGET_DISTANCE_FROM_COMMITTED_WORK_SQUARED = 576.0D;
	private static final double MOVE_SPEED = 1.10D;
	private static final double LOCAL_MOVE_ASSIST_SPEED = 0.8D;
	private static final double WATER_EXIT_SPEED = 1.15D;
	private static final double WATER_EXIT_ARRIVAL_DISTANCE_SQUARED = 0.16D;
	private static final double PILLAR_CENTER_DISTANCE_SQUARED = 0.04D;
	private static final double PLACEMENT_SOURCE_CENTER_DISTANCE_SQUARED = 0.25D;
	private static final double OPEN_DROP_CENTER_DISTANCE_SQUARED = 0.0001D;
	private static final double DROP_DOWN_CENTER_DISTANCE_SQUARED = 0.04D;
	private static final double PILLAR_CLEARANCE_EPSILON = 0.015D;
	private static final double LIVE_TARGET_ARRIVAL_DISTANCE_SQUARED = 2.25D;
	private static final double SEARCH_ARRIVAL_DISTANCE_SQUARED = 20.25D;
	private static final double HUNT_ARRIVAL_DISTANCE_SQUARED = 100.0D;
	private static final double GROUP_REJOIN_TRIGGER_DISTANCE_SQUARED = 576.0D;
	private static final double GROUP_REJOIN_ARRIVAL_DISTANCE_SQUARED = 25.0D;
	private static MinecraftServer plannerBudgetServer;
	private static long plannerBudgetTick = Long.MIN_VALUE;
	private static int plannerBudgetUsed;
	private static final SharedTickBudget NORMAL_PATH_PROBE_BUDGET =
			new SharedTickBudget(MAX_NORMAL_PATH_PROBES_PER_SERVER_TICK);
	private static final SharedTickBudget CLAIMED_PATH_PROBE_BUDGET =
			new SharedTickBudget(MAX_CLAIMED_PATH_PROBES_PER_SERVER_TICK);

	private final AbstractCrossedEntity mob;
	private TerrainPlan plan;
	private LivingEntity planTarget;
	private BlockPos planObjectiveSource;
	private ObjectiveKind planObjectiveKind;
	private UUID planObjectiveToken;
	private RegistryKey<World> planDimension;
	private final LinkedHashSet<BlockPos> committedTerrainCells = new LinkedHashSet<>();
	private int actionIndex;
	private int initializedActionIndex = -1;
	private long planExpiresAt;
	private long actionExpiresAt;
	private long nextMoveAttemptAt;
	private long lastMoveProgressAt;
	private long lastLocalMoveAssistAt = Long.MIN_VALUE;
	private long dynamicObstacleWaitExpiresAt;
	private long buildBudgetWaitExpiresAt;
	private int actionTicks;
	private int requiredActionTicks;
	private int actionWarmupTicks;
	private int placementCenteringTicks;
	private boolean placementSourceCentered;
	private int actionStateGeneration;
	private long lastActionStateResetAt;
	private boolean breakAttemptChecked;
	private int lastBreakProgress = -1;
	// The cell the crack overlay was last sent for. Held independently of the plan and
	// action index so the overlay can always be retracted from the exact block it was
	// shown on, even after the plan is replaced or the index has moved on.
	private BlockPos breakProgressPos;
	private BlockState expectedState;
	private double lastMoveDistanceSquared = Double.MAX_VALUE;
	private int failedPlanAttempts;
	private long nextPlanAt;
	private boolean worldModificationRestricted;
	private int claimedActionIndex = -1;
	private long claimWaitExpiresAt;
	private long nextClaimRefreshAt;
	private long nextRetainedRouteRefreshAt;
	private boolean postModificationHandoff;
	private boolean claimedPathProbePending;
	private Path freshNaturalPath;
	private boolean naturalPathHandoffPending;
	private long firstFailedNaturalPathProbeAt = -1L;
	private boolean running;
	private PillarPhase pillarPhase = PillarPhase.CENTERING;
	private OpenDropPhase openDropPhase = OpenDropPhase.CENTERING;
	private DropDownPhase dropDownPhase = DropDownPhase.APPROACHING;
	private BreakPhase breakPhase = BreakPhase.BREAKING;
	private GravityEnvelope gravityEnvelope;
	private GravitySettlementState gravitySettlementState;
	private long gravitySettlementExpiresAt;
	private boolean openDropDescentObserved;
	private boolean dropDownDescentObserved;
	private double dropDownSourceStandY = Double.NaN;
	private double dropDownLandingStandY = Double.NaN;
	private RegistryKey<World> committedFallDimension;
	private final LinkedHashMap<TerrainActionKey, Long> failedTerrainActions = new LinkedHashMap<>();
	private TerrainActionKey lastGravityRejectedAction;
	private int repeatedGravityRejections;
	private long gravityRejectionWindowExpiresAt;

	private LivingEntity stallTarget;
	private BlockPos stallObjectivePos;
	private ObjectiveKind stallObjectiveKind;
	private UUID stallObjectiveToken;
	private double stallBestObjectiveDistanceSquared = Double.POSITIVE_INFINITY;
	private Path stallPath;
	private int stallPathNodeIndex = -1;
	private Vec3d stallProgressPos;
	private long stalledSince = -1L;

	private LivingEntity normalPathTarget;
	private BlockPos normalPathObjectivePos;
	private ObjectiveKind normalPathObjectiveKind;
	private UUID normalPathObjectiveToken;
	private long nextNormalPathCheckAt;
	private NormalPathProbeResult lastNormalPathResult = NormalPathProbeResult.UNUSABLE;
	private String lastDecision = "idle";
	private long lastCanStartEvaluationAt = -1L;
	private ActionInvalidation lastInvalidation;
	private long lastInvalidationAt = -1L;
	private long lastTerrainTickAt = -1L;
	private long lastPlacementCenteringEvaluationAt = -1L;
	private double lastPlacementCenteringDistanceSquared = Double.NaN;

	public CrossedTerrainAccessGoal(AbstractCrossedEntity mob) {
		this.mob = mob;
		// SwimGoal owns JUMP and supplies vanilla buoyancy while this goal owns the
		// horizontal route. Land step/pillar actions still pulse JumpControl directly.
		this.setControls(terrainAccessControls());
	}

	static EnumSet<Control> terrainAccessControls() {
		return EnumSet.of(Control.MOVE, Control.LOOK);
	}

	public String getDebugSummary() {
		long now = this.mob.getWorld().getTime();
		if (this.plan == null || this.actionIndex < 0 || this.actionIndex >= this.plan.actions().size()) {
			long retry = Math.max(0L, this.nextPlanAt - now);
			long stallAge = this.stalledSince < 0L ? -1L : Math.max(0L, now - this.stalledSince);
			long evaluationAge = this.lastCanStartEvaluationAt < 0L
					? -1L
					: Math.max(0L, now - this.lastCanStartEvaluationAt);
			return "terrain idle retry=" + retry
					+ " fail=" + this.failedPlanAttempts
					+ " learned=" + activeFailedActions(now).size()
					+ " stall=" + stallAge
					+ " evalAgo=" + evaluationAge
					+ " invalid=" + describeLastInvalidation(now)
					+ " normal=" + (this.lastNormalPathResult == NormalPathProbeResult.USABLE)
					+ " nav=" + describeCurrentNavigationPath()
					+ " why=" + this.lastDecision
					+ " blocks=" + this.mob.getBuildBlocksAvailable() + "/" + this.mob.getMaxBuildBlocks();
		}

		TerrainAction action = this.plan.actions().get(this.actionIndex);
		BlockPos pos = action.blockPos();
		String phase = switch (action.type()) {
			case MOVE -> describeMovePhase(action, now);
			case PILLAR_UP -> "/" + this.pillarPhase.name();
			case OPEN_AND_DROP -> "/" + this.openDropPhase.name();
			case DROP_DOWN -> "/" + this.dropDownPhase.name();
			case PLACE_BRIDGE, PLACE_STEP -> describePlacementPhase();
			default -> "";
		};
		return "terrain " + action.type().name() + phase
				+ " " + (this.actionIndex + 1) + "/" + this.plan.actions().size()
				+ " @" + pos.getX() + "," + pos.getY() + "," + pos.getZ()
				+ " invalid=" + describeLastInvalidation(now)
				+ " why=" + this.lastDecision
				+ " blocks=" + this.mob.getBuildBlocksAvailable() + "/" + this.mob.getMaxBuildBlocks();
	}

	private String describeLastInvalidation(long now) {
		return this.lastInvalidation == null
				? "none"
				: this.lastInvalidation.name() + "/" + Math.max(0L, now - this.lastInvalidationAt);
	}

	private String describeMovePhase(TerrainAction action, long now) {
		return "/dist=" + String.format(
				java.util.Locale.ROOT,
				"%.3f",
				squaredDistanceToStand(action.standPos()))
				+ ",progressAgo=" + Math.max(0L, now - this.lastMoveProgressAt)
				+ ",assistAgo=" + (this.lastLocalMoveAssistAt == Long.MIN_VALUE
						? "never"
						: Math.max(0L, now - this.lastLocalMoveAssistAt))
				+ ",nav=" + (this.mob.getNavigation().isIdle() ? "idle" : "moving")
				+ ",pos=" + String.format(
						java.util.Locale.ROOT,
						"%.3f/%.3f/%.3f",
						this.mob.getX(),
						this.mob.getY(),
						this.mob.getZ());
	}

	private String describePlacementPhase() {
		TerrainAction action = this.plan.actions().get(this.actionIndex);
		BlockPos source = action.sourcePos();
		String sourceState = ",src=" + source.toShortString()
				+ ",h2=" + String.format(
						java.util.Locale.ROOT,
						"%.3f",
						squaredHorizontalDistanceToCenter(source))
				+ ",v=" + String.format(
						java.util.Locale.ROOT,
						"%.3f",
						Math.abs(this.mob.getY() - getStandY(source)))
				+ ",latched=" + this.placementSourceCentered
				+ ",evalH2=" + String.format(
						java.util.Locale.ROOT,
						"%.3f",
						this.lastPlacementCenteringDistanceSquared)
				+ ",evalAgo=" + (this.lastPlacementCenteringEvaluationAt < 0L
						? "never"
						: Math.max(0L, this.mob.getWorld().getTime() - this.lastPlacementCenteringEvaluationAt))
				+ ",run=" + this.running
				+ ",tickAgo=" + (this.lastTerrainTickAt < 0L
						? "never"
						: Math.max(0L, this.mob.getWorld().getTime() - this.lastTerrainTickAt))
				+ ",gen=" + this.actionStateGeneration
				+ ",resetAgo=" + Math.max(0L, this.mob.getWorld().getTime() - this.lastActionStateResetAt);
		if (this.placementCenteringTicks > 0) {
			return "/CENTERING(" + this.placementCenteringTicks + sourceState + ")";
		}
		if (this.claimedActionIndex != this.actionIndex) {
			return (this.claimWaitExpiresAt > 0L ? "/CLAIM_WAIT" : "/READY") + "(" + sourceState.substring(1) + ")";
		}
		if (this.initializedActionIndex != this.actionIndex) {
			if (this.claimedPathProbePending) {
				return "/PATH_PROBE";
			}
			return this.dynamicObstacleWaitExpiresAt > 0L ? "/OBSTACLE" : "/CLAIMED";
		}
		return "/WINDUP(" + this.actionTicks + "/" + this.requiredActionTicks + ")";
	}

	private String describeCurrentNavigationPath() {
		Path path = this.mob.getNavigation().getCurrentPath();
		if (path == null || path.getEnd() == null) {
			return this.mob.getNavigation().isIdle() ? "idle" : "moving/no-path";
		}
		int currentIndex = Math.max(0, Math.min(path.getCurrentNodeIndex(), path.getLength() - 1));
		BlockPos currentNode = path.getLength() <= 0
				? null
				: path.getNode(currentIndex).getBlockPos();
		return (this.mob.getNavigation().isIdle() ? "idle" : "moving")
				+ "[" + path.getCurrentNodeIndex() + "/" + path.getLength()
				+ ",node=" + (currentNode == null ? "none" : currentNode.toShortString())
				+ "->" + path.getEnd().getBlockPos().toShortString()
				+ ",reaches=" + path.reachesTarget() + "]";
	}

	public boolean isActivelyAccessing(LivingEntity target) {
		return target != null
				&& this.running
				&& this.plan != null
				&& this.planTarget == target
				&& this.actionIndex >= 0
				&& this.actionIndex < this.plan.actions().size()
				&& this.mob.getWorld().getTime() <= this.planExpiresAt;
	}

	public boolean isActivelyAccessingTerrain() {
		return this.running
				&& this.plan != null
				&& this.actionIndex >= 0
				&& this.actionIndex < this.plan.actions().size()
				&& this.mob.getWorld().getTime() <= this.planExpiresAt;
	}

	/**
	 * Returns whether the current claimed route step can change the world. MOVE,
	 * water-exit, and drop traversal deliberately return false: once a shared
	 * structure is usable, ordinary entity separation must resume so a large
	 * group cannot collapse into one non-moving choke-point stack.
	 */
	public boolean isActivelyModifyingTerrain() {
		return isActivelyAccessingTerrain()
				&& this.plan.actions().get(this.actionIndex).modifiesWorld();
	}

	/**
	 * Returns whether this executor still owns useful unfinished world work, even
	 * when its current action is the safe MOVE prefix to the next mutation. This is
	 * intentionally narrower than general terrain access: MOVE-only and completed
	 * routes must retain normal entity separation.
	 */
	public boolean isActivelyExecutingModificationRoute() {
		return isActivelyAccessingTerrain() && hasPendingWorldModification();
	}

	@Override
	public boolean canStart() {
		World world = this.mob.getWorld();
		this.lastCanStartEvaluationAt = world.getTime();
		if (isGravitySettling()) {
			this.lastDecision = "gravity-settling-resume";
			return true;
		}
		if (resumeCommittedTerrainFall(world.getTime())) {
			this.lastDecision = this.dropDownPhase == DropDownPhase.FALLING
					? "drop-down-resume"
					: "open-drop-resume";
			return true;
		}
		AccessObjective objective = currentObjective();

		if (!(world instanceof ServerWorld serverWorld)
				|| !PressureSettings.isTerrainTraversalEnabled()
				|| objective == null) {
			clearPlan();
			resetStallProbe(null);
			resetNormalPathProbe();
			this.lastDecision = objective == null ? "no-objective" : "disabled";
			return false;
		}

		if (objective.target() == null && !isLoaded(objective.pos())) {
			clearPlan();
			resetStallProbe(objective);
			this.lastDecision = "unloaded-objective";
			return false;
		}

		if (this.breakPhase != BreakPhase.SETTLING
				&& !isCommittedTerrainFall()
				&& shouldDeferToRanged(objective.target())) {
			clearPlan();
			resetStallProbe(objective);
			this.lastDecision = "ranged";
			return false;
		}

		if (this.breakPhase != BreakPhase.SETTLING
				&& !isCommittedTerrainFall()
				&& CrossedTerrainCoordinator.shouldYieldToSharedRoute(
						this.mob,
						objective.pos(),
						objective.token())) {
			clearPlan();
			this.mob.getNavigation().stop();
			this.nextPlanAt = Math.max(
					this.nextPlanAt,
					world.getTime() + 1L + Math.floorMod(this.mob.getId(), 3));
			this.lastDecision = "group-route-yield";
			return false;
		}

		if (canResumePlan(objective)) {
			if (this.breakPhase == BreakPhase.SETTLING) {
				// A committed sand/gravel column must finish its bounded settlement
				// barrier before any ordinary-path probe can retire or advance the route.
				this.lastDecision = "gravity-settling-resume";
				return true;
			}
			if (shouldPreferVerifiedWaterExit(
					isCurrentWaterExitAction(),
					isWaterAtCurrentFeet())) {
				// Vanilla land navigation can repeatedly report a complete route through
				// water while a coordinate-driven hunt/search actor only bobs at its first
				// node. Do not retire an already verified, non-mutating escape route until
				// it has actually reached dry ground.
				this.lastDecision = "resume-water-exit";
				return true;
			}

			NormalPathProbeResult normalPath = probeNormalPath(objective, false);
			if (!normalPathAllowsTerrainWork(normalPath, true)) {
				finishPlan();
				this.lastDecision = "resume-natural-path";
				return false;
			}

			// UNKNOWN means the shared probe budget was saturated. Keep the already
			// verified route alive instead of mistaking a throttled probe for proof
			// that ordinary navigation can solve the objective.
			this.lastDecision = normalPath == NormalPathProbeResult.UNKNOWN
					? "resume-plan-probe-deferred"
					: "resume-plan";
			return true;
		}

		if (this.plan != null) {
			clearPlan();
		}

		long now = world.getTime();

		if (!sameTrackedObjective(
				objective,
				this.stallTarget,
				this.stallObjectivePos,
				this.stallObjectiveKind,
				this.stallObjectiveToken)) {
			this.failedPlanAttempts = 0;
			this.nextPlanAt = now;
			this.failedTerrainActions.clear();
			clearGravityEnvelopeRejections();
			resetStallProbe(objective);
		}

		boolean worldModificationAllowed = CrossedWorldModificationPolicy.isMobWorldModificationAllowed(world);
		this.nextPlanAt = adjustPlanTimeForWorldModificationTransition(
				this.worldModificationRestricted,
				worldModificationAllowed,
				now,
				this.nextPlanAt,
				PressureSettings.getTerrainReplanCooldownTicks());
		if (!worldModificationAllowed) {
			// A gamerule or Peaceful restriction is external, reversible state rather
			// than evidence that this objective or terrain action is impossible. Do not
			// let expected no-plan results poison the exponential failure backoff.
			this.failedPlanAttempts = 0;
		}
		this.worldModificationRestricted = !worldModificationAllowed;

		if (now < this.nextPlanAt || isReadyForMelee(objective.target())) {
			this.lastDecision = now < this.nextPlanAt ? "backoff" : "melee-ready";
			return false;
		}

		boolean immediateWaterExit = shouldPreferVerifiedWaterExit(
				false,
				isWaterAtCurrentFeet());
		if (!immediateWaterExit && !isAccessNeedConfirmed(objective, now)) {
			this.lastDecision = "stall-probe";
			return false;
		}

		// A path that just spent the complete grace window making no objective,
		// node, or horizontal physical progress must not immediately prove itself
		// usable from the cache (or by object identity). Recompute once under the shared probe
		// budget and accept only a genuinely different immediate route.
		if (!immediateWaterExit) {
			NormalPathProbeResult normalPath = probeNormalPath(
					objective,
					true,
					pathProgressSignature(this.stallPath));
			if (!normalPathAllowsTerrainWork(normalPath, false)) {
				if (normalPath == NormalPathProbeResult.USABLE) {
					this.failedPlanAttempts = 0;
					resetStallProbe(objective);
					this.lastDecision = "natural-path";
				} else {
					this.nextPlanAt = Math.max(this.nextPlanAt, now + 1L + Math.floorMod(this.mob.getId(), 3));
					this.lastDecision = "normal-path-budget";
				}
				return false;
			}
		}

		if (!tryAcquirePlannerSlot(serverWorld)) {
			this.nextPlanAt = Math.max(this.nextPlanAt, now + 1L + Math.floorMod(this.mob.getId(), 3));
			this.lastDecision = "planner-budget";
			return false;
		}

		this.nextPlanAt = now + PressureSettings.getTerrainReplanCooldownTicks();
		boolean breakRecoveryActive = this.mob.isTerrainBreakRecoveryActive();
		this.plan = CrossedTerrainPlanner.findPlan(
				this.mob,
				objective.pos(),
				allowsConstruction(objective),
				allowsBreaking(objective) && !breakRecoveryActive,
				true,
				activeFailedActions(now),
				objective.arrivalDistanceSquared(),
				objective.verticalArrivalRange()).orElse(null);

		if (this.plan == null || this.plan.actions().isEmpty()) {
			if (breakRecoveryActive) {
				waitForBreakRecovery();
				this.lastDecision = "break-recovery";
				return false;
			}

			if (worldModificationAllowed) {
				recordPlanFailure(now);
				this.lastDecision = "no-plan";
			} else {
				this.failedPlanAttempts = 0;
				this.lastDecision = "world-modification-disabled";
			}
			return false;
		}

		boolean moveOnlyPlan = this.plan.actions().stream()
				.allMatch(action -> action.type() == ActionType.MOVE);
		boolean constrictedLiveChase = objective.target() != null
				&& this.mob.isInConstrictedPassageToward(objective.target());
		boolean nearbyPursuer = constrictedLiveChase && hasNearbyPursuerFor(objective.target());
		if (shouldDeferMoveOnlyPlanToCrowdRecovery(
				moveOnlyPlan,
				objective.target() != null,
				constrictedLiveChase,
				nearbyPursuer)) {
			this.plan = null;
			this.failedPlanAttempts = 0;
			this.nextPlanAt = now + PressureSettings.getTerrainReplanCooldownTicks();
			resetStallProbe(objective);
			this.lastDecision = "crowded-natural-route";
			return false;
		}

		// Mining is the last resort, so it needs stronger evidence than the escalation
		// window that also admits doors, detours, and construction. The planner is always
		// given identical inputs, so route composition, breach tiers, and apertures are
		// unchanged; only the moment a destructive route may start is deferred. The same
		// stall keeps accumulating while confirmation accrues, so a genuinely sealed legal
		// obstruction still earns its exact breach.
		if (!isBreachEscalationConfirmed(now)
				&& this.plan.actions().stream().anyMatch(action -> action.type() == ActionType.BREAK)) {
			this.plan = null;
			this.failedPlanAttempts = 0;
			this.nextPlanAt = now + PressureSettings.getTerrainReplanCooldownTicks();
			this.lastDecision = "breach-unconfirmed";
			return false;
		}

		TerrainAction firstMutation = this.plan.actions().stream()
				.filter(TerrainAction::modifiesWorld)
				.findFirst()
				.orElse(null);
		if (firstMutation != null
				&& !CrossedTerrainCoordinator.tryReservePlannedRoute(
						this.mob,
						firstMutation.blockPos(),
						firstMutation.standPos(),
						objective.pos(),
						objective.token(),
						firstMutation.type())) {
			this.plan = null;
			this.nextPlanAt = now + PressureSettings.getTerrainReplanCooldownTicks()
					+ Math.floorMod(this.mob.getId(), 3);
			this.lastDecision = "planned-route-yield";
			return false;
		}

		this.planTarget = objective.target();
		this.planObjectiveSource = objective.pos().toImmutable();
		this.planObjectiveKind = objective.kind();
		this.planObjectiveToken = objective.token();
		this.planDimension = this.mob.getWorld().getRegistryKey();
		this.committedTerrainCells.clear();
		this.nextRetainedRouteRefreshAt = 0L;
		this.postModificationHandoff = false;
		this.actionIndex = 0;
		this.planExpiresAt = now + PressureSettings.getTerrainPlanTimeoutTicks();
		resetActionState();
		this.lastDecision = "plan-ready";
		return true;
	}

	@Override
	public boolean shouldContinue() {
		if (this.plan == null || this.planObjectiveSource == null) {
			return false;
		}
		if (isGravitySettling()) {
			return true;
		}
		if (resumeCommittedTerrainFall(this.mob.getWorld().getTime())) {
			return true;
		}

		long now = this.mob.getWorld().getTime();
		AccessObjective objective = currentObjective();

		if (!PressureSettings.isTerrainTraversalEnabled() || !matchesPlanObjective(objective)) {
			cancelPlanForReevaluation(now);
			return false;
		}

		if (!isGravitySettling()
				&& !isCommittedTerrainFall()
				&& CrossedTerrainCoordinator.shouldYieldToSharedRoute(
						this.mob,
						objective.pos(),
						objective.token())) {
			yieldPlanForContention(now);
			this.lastDecision = "group-route-yield";
			return false;
		}

		if (objective.target() == null && !isLoaded(objective.pos())) {
			cancelPlanForReevaluation(now);
			this.lastDecision = "unloaded-objective";
			return false;
		}

		if (this.actionIndex >= this.plan.actions().size()) {
			finishCompletedPlan(objective, now);
			return false;
		}

		if (this.breakPhase != BreakPhase.SETTLING
				&& !isCommittedTerrainFall()
				&& objective.target() == null
				&& isWithinObjectiveArrival(objective)) {
			finishPlan();
			return false;
		}

		if (currentActionRequiresLiveTargetReplan(objective)) {
			cancelPlanForReevaluation(now);
			return false;
		}

		if (objectiveDriftSquared(objective) > maximumObjectiveDriftSquared(objective)
				&& !canFinishCommittedWorldAction(objective)) {
			cancelPlanForReevaluation(now);
			return false;
		}

		if (now > this.planExpiresAt) {
			if (this.breakPhase == BreakPhase.SETTLING) {
				invalidatePlan(ActionInvalidation.SETTLEMENT_TIMEOUT, now);
				return false;
			}
			if (planExpiryShouldLearnAction(this.initializedActionIndex, this.actionIndex)) {
				invalidatePlan(ActionInvalidation.ACTION_TIMEOUT, now);
			} else {
				// Reaching an overall route deadline before this action ever won a
				// claim or initialized is a stale plan, not a failed terrain edge.
				// Reevaluate after the normal cooldown without poisoning replans for
				// the full failed-action TTL.
				cancelPlanForReevaluation(now);
			}
			return false;
		}

		boolean holdsThroughCombatReadiness = holdsPlanThroughCombatReadiness(
				currentActionType(),
				this.initializedActionIndex == this.actionIndex);

		if (this.breakPhase != BreakPhase.SETTLING
				&& !isCommittedTerrainFall()
				&& !holdsThroughCombatReadiness
				&& isReadyForMelee(objective.target())) {
			finishPlan();
			return false;
		}

		if (this.breakPhase != BreakPhase.SETTLING
				&& !isCommittedTerrainFall()
				&& !holdsThroughCombatReadiness
				&& shouldDeferToRanged(objective.target())) {
			finishPlan();
			return false;
		}

		return true;
	}

	@Override
	public boolean shouldRunEveryTick() {
		return true;
	}

	/**
	 * Gives up the terrain plan because ordinary navigation can reach the objective, and
	 * hands the verified route to the navigator instead of clearing it. Conceding to vanilla
	 * must not cost the actor the very path that justified conceding.
	 */
	private void retireForNaturalPath(String reason) {
		Path handoff = this.freshNaturalPath;
		finishPlan();
		this.lastDecision = reason;
		if (handoff != null) {
			this.mob.getNavigation().startMovingAlong(handoff, MOVE_SPEED);
			this.naturalPathHandoffPending = true;
		}
	}

	static boolean shouldPreserveNavigationOnStop(boolean naturalPathHandoffPending) {
		return naturalPathHandoffPending;
	}

	@Override
	public void start() {
		this.running = true;
		this.naturalPathHandoffPending = false;
		// The remaining plan may survive a short higher-priority interruption, but
		// action windups are restarted by stop() so an old absolute timeout can never
		// make a freshly resumed move or break fail immediately.
	}

	@Override
	public void stop() {
		// Retained plans are resumable state, not current goal ownership. Keeping
		// this distinction explicit prevents several stopped MOVE plans from each
		// being elected as the pack's active terrain worker and yielding forever.
		this.running = false;
		clearBreakProgress();
		boolean preserveNavigation = shouldPreserveNavigationOnStop(this.naturalPathHandoffPending);
		this.naturalPathHandoffPending = false;
		if (!preserveNavigation) {
			this.mob.getNavigation().stop();
		}
		if (resumeCommittedTerrainFall(this.mob.getWorld().getTime())) {
			// A physical descent is irreversible even if another goal briefly wins the
			// scheduler. Keep the entry/landing claim until the bounded fall resolves.
			return;
		}
		if (isGravitySettling()) {
			// Preserve the exact post-break envelope and claim across a short goal
			// scheduler interruption. canStart() resumes it without probing or advancing.
			holdPositionForTerrainWait();
			return;
		}

		if (this.plan != null) {
			if (!canResumePlan(currentObjective())) {
				clearPlan();
			} else {
				resetActionState();
			}
		} else if (this.claimedActionIndex >= 0 || this.initializedActionIndex >= 0) {
			resetActionState();
		}
	}

	@Override
	public void tick() {
		this.lastTerrainTickAt = this.mob.getWorld().getTime();
		if (this.plan == null || this.planObjectiveSource == null || this.actionIndex >= this.plan.actions().size()) {
			return;
		}

		long now = this.mob.getWorld().getTime();
		resumeCommittedTerrainFall(now);
		AccessObjective objective = currentObjective();
		boolean committedFall = isCommittedTerrainFall();
		boolean committedSettlement = isGravitySettling();

		if (!committedFall && !committedSettlement && (objective == null
				|| !matchesPlanObjective(objective)
				|| objective.target() == null && !isLoaded(objective.pos()))) {
			cancelPlanForReevaluation(now);
			return;
		}

		if (!committedFall
				&& !committedSettlement
				&& this.breakPhase != BreakPhase.SETTLING
				&& objective.target() == null
				&& isWithinObjectiveArrival(objective)) {
			finishPlan();
			return;
		}

		TerrainAction action = this.plan.actions().get(this.actionIndex);
		if (!committedFall
				&& !committedSettlement
				&& this.claimedActionIndex < 0
				&& hasPendingWorldModification()
				&& !refreshRetainedRouteDuringBudgetWait(now)) {
			cancelPlanForReevaluation(now);
			this.lastDecision = "active-route-lost";
			return;
		}
		if (this.postModificationHandoff && action.modifiesWorld()) {
			// A newly usable vanilla route is evidence that no more destruction or
			// construction is needed, but it is not evidence that the actor has already
			// cleared the modified edge. Execute only the verified traversal suffix and
			// retire before the next mutation.
			finishPlan();
			this.lastDecision = "post-modification-handoff-complete";
			return;
		}
		if (!committedFall
				&& !committedSettlement
				&& currentActionRequiresLiveTargetReplan(objective)) {
			cancelPlanForReevaluation(now);
			return;
		}

		if (action.type() == ActionType.BREAK
				&& this.breakPhase != BreakPhase.SETTLING
				&& this.mob.isTerrainBreakRecoveryActive()) {
			waitForBreakRecovery();
			return;
		}

		switch (action.type()) {
			case MOVE -> tickMove(action, now);
			case WATER_EXIT -> tickWaterExit(action, now);
			case DROP_DOWN -> tickDropDown(action, now);
			case OPEN -> tickOpen(action, now);
			case OPEN_AND_DROP -> tickOpenAndDrop(action, now);
			case BREAK -> tickBreak(action, now);
			case PLACE_BRIDGE, PLACE_STEP -> tickPlace(action, now);
			case PILLAR_UP -> tickPillar(action, now);
		}
	}

	private boolean hasPendingWorldModification() {
		if (this.plan == null) {
			return false;
		}
		for (int index = Math.max(0, this.actionIndex); index < this.plan.actions().size(); index++) {
			if (this.plan.actions().get(index).modifiesWorld()) {
				return true;
			}
		}
		return false;
	}

	private boolean hasNearbyPursuerFor(LivingEntity target) {
		return target != null && !this.mob.getWorld().getEntitiesByClass(
				AbstractCrossedEntity.class,
				this.mob.getBoundingBox().expand(1.5D, 0.75D, 1.5D),
				other -> other != this.mob
						&& other.isAlive()
						&& !other.isRemoved()
						&& other.getTarget() == target).isEmpty();
	}

	static boolean shouldDeferMoveOnlyPlanToCrowdRecovery(
			boolean moveOnlyPlan,
			boolean liveTarget,
			boolean constrictedPassage,
			boolean nearbyPursuer) {
		return moveOnlyPlan && liveTarget && constrictedPassage && nearbyPursuer;
	}

	private void tickMove(TerrainAction action, long now) {
		if (!isLiveStandSafe(action.standPos())) {
			invalidatePlan(ActionInvalidation.TEMPORARY_STAND_INVALID, now);
			return;
		}

		if (isAtStand(action.standPos())) {
			completeAction(false);
			return;
		}

		if (this.initializedActionIndex != this.actionIndex && !isAtActionSource(action)) {
			invalidatePlan(ActionInvalidation.SOURCE_DISPLACED, now);
			return;
		}
		if (retireStalledMoveForNaturalPath(now)) {
			return;
		}
		if (!ensureActionClaim(action, action.standPos(), now)) {
			return;
		}

		// Elect one stand-cell owner, then require that physical destination to clear.
		// Adjacent claims may coexist, but a claimed move cannot drive through another
		// Crossed and turn a one-wide route into an immovable collision stack.
		if (waitForMoveObstacle(action.standPos(), now)) {
			return;
		}

		ensureActionInitialized(action, now, MOVE_ACTION_TIMEOUT_TICKS, null);

		if (now > this.actionExpiresAt || now - this.lastMoveProgressAt > MOVE_NO_PROGRESS_TIMEOUT_TICKS) {
			invalidatePlan(
					now > this.actionExpiresAt
							? ActionInvalidation.MOVEMENT_TIMEOUT
							: ActionInvalidation.MOVEMENT_STALLED,
					now);
			return;
		}

		double distanceSquared = squaredDistanceToStand(action.standPos());

		if (distanceSquared + MOVE_DISTANCE_IMPROVEMENT < this.lastMoveDistanceSquared) {
			this.lastMoveDistanceSquared = distanceSquared;
			this.lastMoveProgressAt = now;
		}

		this.mob.getLookControl().lookAt(
				action.standPos().getX() + 0.5D,
				action.standPos().getY() + 0.8D,
				action.standPos().getZ() + 0.5D,
				30.0F,
				30.0F);

		if (now >= this.nextMoveAttemptAt || this.mob.getNavigation().isIdle()) {
			double standY = getStandY(action.standPos());
			this.mob.getNavigation().startMovingTo(
					action.standPos().getX() + 0.5D,
					standY,
					action.standPos().getZ() + 0.5D,
					MOVE_SPEED);
			this.nextMoveAttemptAt = now + MOVE_RETRY_TICKS;

			// Vanilla can reject or immediately finish a path to an adjacent edge node,
			// especially on a narrow constructed route or in a crowd. A bounded local
			// MoveControl handoff is safe here because the planner has verified the
			// adjacent stand, the live executor has revalidated it, and the stand claim
			// already serialized competitors. This is ordinary collision-respecting
			// movement, not a teleport or a substitute for longer-range pathfinding.
			if (shouldUseLocalMoveAssist(
					this.mob.getNavigation().isIdle()
							|| now - this.lastMoveProgressAt >= LOCAL_MOVE_ASSIST_STALL_TICKS,
					this.mob.isOnGround(),
					this.mob.getBlockPos(),
					action.standPos(),
					Math.abs(this.mob.getY() - standY),
					distanceSquared)) {
				this.mob.getMoveControl().moveTo(
						action.standPos().getX() + 0.5D,
						standY,
						action.standPos().getZ() + 0.5D,
						LOCAL_MOVE_ASSIST_SPEED);
				this.lastLocalMoveAssistAt = now;
			}
		}
	}

	private boolean retireStalledMoveForNaturalPath(long now) {
		boolean actionStalled = this.initializedActionIndex == this.actionIndex
				&& now - this.lastMoveProgressAt >= MOVE_NO_PROGRESS_TIMEOUT_TICKS;
		boolean pursuitStalled = this.stalledSince >= 0L
				&& now - this.stalledSince >= MOVE_NO_PROGRESS_TIMEOUT_TICKS;
		boolean measuredStall = actionStalled || pursuitStalled;
		if (!measuredStall) {
			return false;
		}

		NormalPathProbeResult result = probeNormalPath(currentObjective(), true);
		if (!shouldRetireStalledMove(measuredStall, hasCommittedWorldModification(), result)) {
			return false;
		}

		retireForNaturalPath("stalled-move-natural-handoff");
		return true;
	}

	/**
	 * Whether this plan has already changed the world. Populated only after a placement,
	 * break, or opening actually succeeds, so it distinguishes a half-built route from a
	 * route that merely intends to mutate later.
	 */
	private boolean hasCommittedWorldModification() {
		return !this.committedTerrainCells.isEmpty();
	}

	private boolean isBreachEscalationConfirmed(long now) {
		return breachEscalationConfirmed(
				now,
				this.firstFailedNaturalPathProbeAt,
				this.stalledSince,
				BREACH_PROBE_CONFIRMATION_GAP_TICKS,
				BREACH_OBSTRUCTION_STALL_TICKS);
	}

	/**
	 * Whether destruction has earned its place as the last resort.
	 *
	 * <p>Either two genuinely recomputed complete-path probes failed at least
	 * {@code confirmationGapTicks} apart, or forward obstruction has been measured for
	 * {@code obstructionTicks} without meaningful progress. A single failed probe is not
	 * enough: ordinary navigation reports transient failures for reasons that resolve on
	 * their own, and mining is irreversible.</p>
	 */
	static boolean breachEscalationConfirmed(
			long now,
			long firstFailedProbeAt,
			long stalledSince,
			int confirmationGapTicks,
			int obstructionTicks) {
		boolean secondFailedProbeIsDue = firstFailedProbeAt >= 0L
				&& now - firstFailedProbeAt >= confirmationGapTicks;
		boolean sustainedObstruction = stalledSince >= 0L
				&& now - stalledSince >= obstructionTicks;
		return secondFailedProbeIsDue || sustainedObstruction;
	}

	static boolean shouldRetireStalledMove(
			boolean measuredStall,
			boolean committedWorldModification,
			NormalPathProbeResult naturalPath) {
		// A MOVE prefix that is walking away from blocks this plan has already placed or
		// broken belongs to that half-built route; handing it back to ordinary pursuit
		// mid-bridge oscillates ownership and local movement state.
		//
		// A merely *planned* later mutation earns no such protection. Terrain work is a
		// fallback for the absence of a route, so a route that has not yet cost anything
		// must yield the moment ordinary navigation can solve the objective — otherwise a
		// BREAK at the end of a plan silently buys the whole approach privileged movement
		// ownership over vanilla navigation.
		return measuredStall
				&& !committedWorldModification
				&& naturalPath == NormalPathProbeResult.USABLE;
	}

	static boolean shouldUseLocalMoveAssist(
			boolean navigationNeedsAssist,
			boolean onGround,
			BlockPos actorCell,
			BlockPos destination,
			double verticalDistance,
			double distanceSquared) {
		if (!navigationNeedsAssist
				|| !onGround
				|| actorCell == null
				|| destination == null
				|| !Double.isFinite(verticalDistance)
				|| verticalDistance > 1.001D
				|| !Double.isFinite(distanceSquared)
				|| distanceSquared <= 0.64D) {
			return false;
		}

		return Math.abs(actorCell.getX() - destination.getX()) <= 1
				&& Math.abs(actorCell.getZ() - destination.getZ()) <= 1;
	}

	private void tickWaterExit(TerrainAction action, long now) {
		BlockPos destination = action.standPos();
		boolean safeWaterWaypoint = isLiveWaterWaypointSafe(destination);
		WaterExitDestination destinationKind = safeWaterWaypoint
				? WaterExitDestination.WATER_WAYPOINT
				: classifyWaterExitDestination(isLiveStandStaticallySafe(destination), false);
		if (destinationKind == WaterExitDestination.INVALID) {
			invalidatePlan(ActionInvalidation.TEMPORARY_STAND_INVALID, now);
			return;
		}
		boolean dryShore = destinationKind == WaterExitDestination.DRY_SHORE;
		double destinationY = dryShore ? getStandY(destination) : destination.getY() + 0.25D;
		WaterExitSteeringPhase steeringPhase = waterExitSteeringPhase(
				dryShore,
				action.sourcePos().getY(),
				dryShore ? destinationY : destination.getY(),
				this.mob.getY(),
				squaredHorizontalDistanceToCenter(destination) <= 0.16D);

		if (isAtWaterExitWaypoint(destination, dryShore)) {
			this.mob.getNavigation().stop();
			if (dryShore) {
				// The ordinary navigator's previous water failure is stale now. Make the
				// next dry tick probe from the actual landing instead of its cached path.
				AccessObjective objective = currentObjective();
				resetStallProbe(objective);
				resetNormalPathProbe();
			}
			completeAction(false);
			return;
		}

		if (this.initializedActionIndex != this.actionIndex && !isAtWaterActionSource(action)) {
			invalidatePlan(ActionInvalidation.SOURCE_DISPLACED, now);
			return;
		}
		if (!isWithinWaterExitCorridor(
				action.sourcePos(),
				destination,
				steeringPhase,
				destinationY,
				this.mob.getX(),
				this.mob.getY(),
				this.mob.getZ())) {
			invalidatePlan(ActionInvalidation.TRANSIENT_WORLD_STATE, now);
			return;
		}
		if (!isLiveWaterTransitionSafe(action.sourcePos(), destination, dryShore)) {
			invalidatePlan(ActionInvalidation.TRANSIENT_WORLD_STATE, now);
			return;
		}

		// Only the scarce dry landing is serialized. Water waypoints remain soft so
		// a pack can swim the same channel without reserving every fluid cell.
		if (dryShore && !ensureActionClaim(action, destination, now)) {
			return;
		}
		if (waitForWaterExitObstacle(destination, now)) {
			return;
		}

		boolean initializing = this.initializedActionIndex != this.actionIndex;
		ensureActionInitialized(action, now, WATER_EXIT_ACTION_TIMEOUT_TICKS, null);
		if (initializing) {
			this.lastMoveDistanceSquared = squaredDistanceToWaterWaypoint(destination, destinationY);
			this.lastMoveProgressAt = now;
		}
		WaterExitProgressDecision progressDecision = waterExitProgressDecision(
				now,
				this.actionExpiresAt,
				this.lastMoveProgressAt);
		if (progressDecision != WaterExitProgressDecision.CONTINUE) {
			invalidatePlan(progressDecision == WaterExitProgressDecision.ACTION_TIMEOUT
					? ActionInvalidation.MOVEMENT_TIMEOUT
					: ActionInvalidation.MOVEMENT_STALLED, now);
			return;
		}

		double distanceSquared = squaredDistanceToWaterWaypoint(destination, destinationY);
		if (distanceSquared + MOVE_DISTANCE_IMPROVEMENT < this.lastMoveDistanceSquared) {
			this.lastMoveDistanceSquared = distanceSquared;
			this.lastMoveProgressAt = now;
		}

		double steeringX = destination.getX() + 0.5D;
		double steeringY = destinationY;
		double steeringZ = destination.getZ() + 0.5D;
		if (steeringPhase == WaterExitSteeringPhase.ASCEND_AT_SOURCE) {
			steeringX = action.sourcePos().getX() + 0.5D;
			steeringZ = action.sourcePos().getZ() + 0.5D;
		} else if (steeringPhase == WaterExitSteeringPhase.CROSS_BEFORE_DESCENT) {
			steeringY = action.sourcePos().getY() + 0.1D;
		}
		if (!isLiveActualWaterSteeringSweepSafe(steeringX, steeringY, steeringZ)) {
			invalidatePlan(ActionInvalidation.TRANSIENT_WORLD_STATE, now);
			return;
		}

		this.mob.getNavigation().stop();
		this.mob.getLookControl().lookAt(
				steeringX,
				steeringY + 0.8D,
				steeringZ,
				30.0F,
				30.0F);
		this.mob.getMoveControl().moveTo(
				steeringX,
				steeringY,
				steeringZ,
				WATER_EXIT_SPEED);
		if (steeringPhase == WaterExitSteeringPhase.ASCEND_AT_SOURCE) {
			Vec3d velocity = this.mob.getVelocity();
			double correctionX = Math.max(-0.08D, Math.min(0.08D, steeringX - this.mob.getX()));
			double correctionZ = Math.max(-0.08D, Math.min(0.08D, steeringZ - this.mob.getZ()));
			this.mob.setVelocity(
					correctionX,
					waterExitVerticalVelocity(steeringPhase, velocity.y),
					correctionZ);
		} else if (steeringPhase == WaterExitSteeringPhase.CROSS_AFTER_ASCENT) {
			Vec3d velocity = this.mob.getVelocity();
			// Once a swimmer rises above a full-block bank, vanilla water buoyancy
			// disappears before its body has crossed the ledge. Hold a small bounded
			// upward component for this single horizontal segment so gravity cannot pull
			// it back into the pool at the block boundary.
			this.mob.setVelocity(
					velocity.x,
					waterExitVerticalVelocity(steeringPhase, velocity.y),
					velocity.z);
		}
	}

	static double waterExitVerticalVelocity(WaterExitSteeringPhase phase, double currentY) {
		return switch (Objects.requireNonNull(phase, "phase")) {
			case ASCEND_AT_SOURCE -> Math.max(0.08D, Math.min(0.12D, currentY));
			case CROSS_AFTER_ASCENT -> Math.max(0.025D, Math.min(0.08D, currentY));
			default -> currentY;
		};
	}

	static WaterExitDestination classifyWaterExitDestination(
			boolean staticallySafeDryShore,
			boolean safeWaterWaypoint) {
		if (staticallySafeDryShore) {
			return WaterExitDestination.DRY_SHORE;
		}
		return safeWaterWaypoint ? WaterExitDestination.WATER_WAYPOINT : WaterExitDestination.INVALID;
	}

	static WaterExitProgressDecision waterExitProgressDecision(
			long now,
			long actionExpiresAt,
			long lastProgressAt) {
		if (now > actionExpiresAt) {
			return WaterExitProgressDecision.ACTION_TIMEOUT;
		}
		return now - lastProgressAt > WATER_EXIT_NO_PROGRESS_TIMEOUT_TICKS
				? WaterExitProgressDecision.NO_PROGRESS
				: WaterExitProgressDecision.CONTINUE;
	}

	static WaterExitSteeringPhase waterExitSteeringPhase(
			boolean dryShore,
			double sourceY,
			double destinationY,
			double actorY,
			boolean horizontallyAtDestination) {
		if ((!dryShore && destinationY <= sourceY)
				|| Math.abs(destinationY - sourceY) < 1.0E-6D) {
			return WaterExitSteeringPhase.DIRECT;
		}
		if (destinationY > sourceY) {
			return actorY < destinationY + 0.015D
					? WaterExitSteeringPhase.ASCEND_AT_SOURCE
					: WaterExitSteeringPhase.CROSS_AFTER_ASCENT;
		}
		return horizontallyAtDestination
				? WaterExitSteeringPhase.DESCEND_AT_DESTINATION
				: WaterExitSteeringPhase.CROSS_BEFORE_DESCENT;
	}

	static boolean isWithinWaterExitCorridor(
			BlockPos source,
			BlockPos destination,
			WaterExitSteeringPhase phase,
			double destinationY,
			double actorX,
			double actorY,
			double actorZ) {
		if (source == null || destination == null || phase == null) {
			return false;
		}
		double sourceX = source.getX() + 0.5D;
		double sourceZ = source.getZ() + 0.5D;
		double destinationX = destination.getX() + 0.5D;
		double destinationZ = destination.getZ() + 0.5D;
		boolean nearSource = squaredHorizontalDistance(actorX, actorZ, sourceX, sourceZ) <= 0.81D;
		boolean nearDestination = squaredHorizontalDistance(
				actorX, actorZ, destinationX, destinationZ) <= 0.81D;
		boolean onHorizontalSegment = actorX >= Math.min(sourceX, destinationX) - 0.45D
				&& actorX <= Math.max(sourceX, destinationX) + 0.45D
				&& actorZ >= Math.min(sourceZ, destinationZ) - 0.45D
				&& actorZ <= Math.max(sourceZ, destinationZ) + 0.45D;
		return switch (phase) {
			case ASCEND_AT_SOURCE -> nearSource
					&& actorY >= source.getY() - 0.25D
					&& actorY <= destinationY + 0.85D;
			case CROSS_AFTER_ASCENT -> onHorizontalSegment
					&& actorY >= destinationY - 0.05D
					&& actorY <= destinationY + 0.85D;
			case CROSS_BEFORE_DESCENT -> onHorizontalSegment
					&& Math.abs(actorY - source.getY()) <= 0.85D;
			case DESCEND_AT_DESTINATION -> nearDestination
					&& actorY >= destinationY - 0.25D
					&& actorY <= source.getY() + 0.85D;
			case DIRECT -> {
				boolean vertical = source.getX() == destination.getX()
						&& source.getZ() == destination.getZ();
				yield (vertical ? nearSource : onHorizontalSegment)
						&& actorY >= Math.min(source.getY(), destinationY) - 0.25D
						&& actorY <= Math.max(source.getY(), destinationY) + 1.35D;
			}
		};
	}

	private static double squaredHorizontalDistance(
			double firstX,
			double firstZ,
			double secondX,
			double secondZ) {
		double dx = firstX - secondX;
		double dz = firstZ - secondZ;
		return dx * dx + dz * dz;
	}

	private void tickDropDown(TerrainAction action, long now) {
		if (this.dropDownPhase == DropDownPhase.FALLING) {
			tickCommittedDropDownFall(action, now);
			return;
		}

		if (!isValidDropDownGeometry(
				action.sourcePos(),
				action.blockPos(),
				action.standPos(),
				PressureSettings.getTerrainMaxSafeDrop())) {
			invalidatePlan(ActionInvalidation.TRANSIENT_WORLD_STATE, now);
			return;
		}

		if (this.initializedActionIndex != this.actionIndex && !isAtActionSource(action)) {
			invalidatePlan(ActionInvalidation.SOURCE_DISPLACED, now);
			return;
		}
		if (!ensureActionClaim(action, action.standPos(), now)) {
			return;
		}

		// The complete collision envelope is intentionally captured only by the
		// claim winner. Contending mobs still reject malformed geometry and displaced
		// sources cheaply, but do not all rescan the same shaft and collision shapes.
		DropDownEnvelope envelope = captureDropDownEnvelope(action);
		if (envelope == null) {
			invalidatePlan(ActionInvalidation.TEMPORARY_STAND_INVALID, now);
			return;
		}
		if (waitForDropDownObstacle(envelope, now)) {
			return;
		}

		boolean initializing = this.initializedActionIndex != this.actionIndex;
		ensureActionInitialized(action, now, DROP_DOWN_ACTION_TIMEOUT_TICKS, null);
		if (initializing) {
			this.dropDownPhase = DropDownPhase.APPROACHING;
			this.dropDownDescentObserved = false;
			this.dropDownSourceStandY = envelope.sourceStandY();
			this.dropDownLandingStandY = envelope.landingStandY();
		}

		if (dropDownFallHasStarted(action)) {
			beginDropDownFall(action, now);
			tickCommittedDropDownFall(action, now);
			return;
		}
		if (now > this.actionExpiresAt) {
			invalidatePlan(ActionInvalidation.ACTION_TIMEOUT, now);
			return;
		}

		steerIntoDropDown(action);
	}

	private void beginDropDownFall(TerrainAction action, long now) {
		if (this.dropDownPhase == DropDownPhase.FALLING) {
			return;
		}

		this.dropDownPhase = DropDownPhase.FALLING;
		this.dropDownDescentObserved = true;
		this.actionExpiresAt = now + DROP_DOWN_FALL_TIMEOUT_TICKS;
		this.planExpiresAt = Math.max(this.planExpiresAt, this.actionExpiresAt);
		this.committedFallDimension = this.mob.getWorld().getRegistryKey();
		this.mob.getNavigation().stop();
		this.lastDecision = "drop-down-committed";
	}

	private void tickCommittedDropDownFall(TerrainAction action, long now) {
		// The actor has crossed the lip. From here target/config/world drift cannot
		// safely replace gravity with another movement goal, and this goal never
		// writes any velocity component.
		boolean ownsClaim = refreshCommittedActionClaim(action, action.standPos(), now);
		if (!ownsClaim) {
			this.lastDecision = "drop-down-claim-recovery";
		}

		this.dropDownDescentObserved |= !this.mob.isOnGround()
				|| this.mob.getY() < this.dropDownSourceStandY - 0.05D;
		if (hasLandedAtDropDown(action)) {
			completeAction(false);
			return;
		}
		if (this.dropDownDescentObserved && this.mob.isOnGround()) {
			// A ledge or changed shaft caught the actor. Replan from that real, stable
			// position without teaching the planner that the original drop is impossible.
			invalidatePlan(ActionInvalidation.TRANSIENT_WORLD_STATE, now);
			return;
		}
		if (now > this.actionExpiresAt) {
			invalidatePlan(ActionInvalidation.COMMITTED_FALL_TIMEOUT, now);
			return;
		}

		if (ownsClaim) {
			this.lastDecision = "drop-down-falling";
		}
		this.mob.getNavigation().stop();
	}

	private void steerIntoDropDown(TerrainAction action) {
		BlockPos entry = action.blockPos();
		this.mob.getNavigation().stop();
		this.mob.getMoveControl().moveTo(
				entry.getX() + 0.5D,
				this.dropDownSourceStandY,
				entry.getZ() + 0.5D,
				0.8D);
		this.mob.getLookControl().lookAt(
				action.standPos().getX() + 0.5D,
				action.standPos().getY() + 0.5D,
				action.standPos().getZ() + 0.5D,
				30.0F,
				30.0F);
	}

	private boolean waitForDropDownObstacle(DropDownEnvelope envelope, long now) {
		World world = this.mob.getWorld();
		boolean blockedApproach = false;
		boolean blockedChute = false;
		Box query = envelope.approach().union(envelope.chute());
		for (Entity entity : world.getOtherEntities(
				this.mob,
				query,
				CrossedTerrainGeometry::isHardTransientTerrainObstacle)) {
			Box entityBox = entity.getBoundingBox();
			blockedApproach |= entityBox.intersects(envelope.approach())
					&& isHardDropApproachObstacle(entity);
			blockedChute |= entityBox.intersects(envelope.chute())
					&& isHardDropChuteObstacle(entity, envelope.landingBody());
			if (blockedApproach && blockedChute) {
				break;
			}
		}
		if (!blockedApproach && !blockedChute) {
			this.dynamicObstacleWaitExpiresAt = 0L;
			return false;
		}
		return waitForClaimedDropObstacle(
				now,
				DROP_DOWN_CLAIM_WAIT_TICKS,
				blockedChute ? "drop-down-chute-occupied" : "drop-down-approach-occupied");
	}

	private boolean waitForOpenDropObstacle(TerrainAction action, BlockState hatchState, long now) {
		if (isOpenDropEnvelopeSafe(action, hatchState, true)) {
			this.dynamicObstacleWaitExpiresAt = 0L;
			return false;
		}
		return waitForClaimedDropObstacle(now, WORLD_MODIFICATION_CLAIM_WAIT_TICKS, "open-drop-chute-occupied");
	}

	private boolean waitForClaimedDropObstacle(long now, int waitTicks, String decision) {
		holdPositionForTerrainWait();
		if (this.dynamicObstacleWaitExpiresAt <= 0L) {
			this.dynamicObstacleWaitExpiresAt = now + Math.max(1, waitTicks);
			this.planExpiresAt = planExpiryForClaimWait(
					this.planExpiresAt,
					this.dynamicObstacleWaitExpiresAt);
		} else if (now > this.dynamicObstacleWaitExpiresAt) {
			yieldPlanForContention(now);
			return true;
		}

		if (this.initializedActionIndex == this.actionIndex) {
			this.actionExpiresAt = actionExpiryAfterObstaclePause(
					this.actionExpiresAt,
					now,
					this.dynamicObstacleWaitExpiresAt);
			this.planExpiresAt = Math.max(this.planExpiresAt, this.actionExpiresAt);
		}
		this.lastDecision = decision;
		return true;
	}

	private boolean isHardDropApproachObstacle(Entity entity) {
		return dropEntityBlocksCorridor(
				CrossedTerrainGeometry.isHardTransientTerrainObstacle(entity),
				false,
				isCoordinatedTerrainMember(entity),
				true);
	}

	private boolean isHardDropChuteObstacle(Entity entity, Box landingBody) {
		boolean targetAtLanding = entity == this.planTarget
				&& entity != null
				&& entity.getBoundingBox().intersects(landingBody);
		return dropEntityBlocksCorridor(
				CrossedTerrainGeometry.isHardTransientTerrainObstacle(entity),
				targetAtLanding,
				false,
				false);
	}

	private boolean isCoordinatedTerrainMember(Entity entity) {
		if (!(entity instanceof AbstractCrossedEntity other)) {
			return false;
		}
		return CrossedTerrainCoordinator.shouldSuppressOrganizedTerrainPush(
				this.mob.getActiveRaidId(),
				this.mob.getHuntingPartyId(),
				this.mob.getCrewId(),
				true,
				other.getActiveRaidId(),
				other.getHuntingPartyId(),
				other.getCrewId(),
				true);
	}

	static boolean dropEntityBlocksCorridor(
			boolean hardTransientObstacle,
			boolean activeTargetAtLanding,
			boolean coordinatedApproachMember,
			boolean inApproach) {
		return hardTransientObstacle
				&& !activeTargetAtLanding
				&& !(inApproach && coordinatedApproachMember);
	}

	private void tickOpen(TerrainAction action, long now) {
		World world = this.mob.getWorld();

		if (!isLoaded(action.blockPos())) {
			invalidatePlan(ActionInvalidation.UNLOADED_BOUNDARY, now);
			return;
		}

		BlockState state = world.getBlockState(action.blockPos());

		if (isOpenOrPassable(state, action.blockPos())) {
			completeAction(true);
			return;
		}

		if (!isWithinWorkReach(action.blockPos())
				|| !isAtActionSource(action)
				|| !CrossedWorldModificationPolicy.canOpen(world, action.blockPos(), state, this.mob)
				|| !CrossedBlockBreakHelper.canCrossedOpen(state, this.mob.getArchetype(), this.mob.isHuntLeader())) {
			invalidatePlan(ActionInvalidation.TRANSIENT_WORLD_STATE, now);
			return;
		}

		if (!ensureActionClaim(action, action.sourcePos(), now)) {
			return;
		}
		if (deferClaimedWorldActionForNaturalPath()) {
			return;
		}

		ensureActionInitialized(action, now, OPEN_WINDUP_TICKS + ACTION_TIMEOUT_GRACE_TICKS, state);

		if (!state.equals(this.expectedState)) {
			invalidatePlan(ActionInvalidation.EXPECTED_STATE_DRIFT, now);
			return;
		}
		if (now > this.actionExpiresAt) {
			invalidatePlan(ActionInvalidation.ACTION_TIMEOUT, now);
			return;
		}

		prepareWorldAction(action.blockPos());
		this.actionTicks++;

		if (this.actionTicks < OPEN_WINDUP_TICKS) {
			return;
		}

		if (!CrossedWorldModificationPolicy.canOpen(world, action.blockPos(), state, this.mob)) {
			invalidatePlan(ActionInvalidation.POLICY_CHANGED, now);
			return;
		}
		if (!openBlock(world, action.blockPos(), state)) {
			invalidatePlan(ActionInvalidation.EXECUTION_FAILURE, now);
			return;
		}

		recordCommittedTerrainCell(action.blockPos());
		completeAction(true);
	}

	private void tickOpenAndDrop(TerrainAction action, long now) {
		if (this.openDropPhase == OpenDropPhase.FALLING) {
			tickCommittedOpenDropFall(action, now);
			return;
		}

		World world = this.mob.getWorld();
		if (!isValidOpenDropGeometry(
				action.sourcePos(),
				action.blockPos(),
				action.standPos(),
				PressureSettings.getTerrainMaxSafeDrop())
				|| !isLoaded(action.sourcePos())
				|| !isLoaded(action.blockPos())
				|| !isLoaded(action.standPos())
				|| !isLoaded(action.standPos().down())) {
			invalidatePlan(ActionInvalidation.UNLOADED_BOUNDARY, now);
			return;
		}

		BlockState state = world.getBlockState(action.blockPos());
		if (!(state.getBlock() instanceof TrapdoorBlock) || !state.contains(TrapdoorBlock.OPEN)) {
			invalidatePlan(ActionInvalidation.TRANSIENT_WORLD_STATE, now);
			return;
		}

		boolean opened = state.get(TrapdoorBlock.OPEN);

		if (opened) {
			if (!isOpenDropEnvelopeSafe(action, state, false)) {
				invalidatePlan(ActionInvalidation.TEMPORARY_STAND_INVALID, now);
				return;
			}
			if (!isNearOpenDropEntry(action)) {
				invalidatePlan(ActionInvalidation.SOURCE_DISPLACED, now);
				return;
			}
			if (!ensureActionClaim(action, action.standPos(), now)) {
				return;
			}
			if (waitForOpenDropObstacle(action, state, now)) {
				return;
			}

			if (openDropFallHasStarted(action)) {
				beginOpenDropFall(action, now, state);
				return;
			}
			if (!isCenteredForOpenDrop(action)) {
				steerToOpenDropCenter(action, false);
				return;
			}

			// Clear only pre-fall horizontal momentum. Once FALLING begins no velocity
			// component is touched by this goal.
			holdPositionForTerrainWait();
			beginOpenDropFall(action, now, state);
			return;
		}

		if (!CrossedWorldModificationPolicy.canOpen(world, action.blockPos(), state, this.mob)
				|| !CrossedBlockBreakHelper.canCrossedOpen(
						state,
						this.mob.getArchetype(),
						this.mob.isHuntLeader())
				|| !isOpenDropEnvelopeSafe(action, state, false)) {
			invalidatePlan(ActionInvalidation.TRANSIENT_WORLD_STATE, now);
			return;
		}
		if (!action.sourcePos().equals(action.blockPos().up())) {
			// Closed hatches are opened only while they support the actor. The adjacent
			// form is reserved for entering a hatch that another worker already opened.
			invalidatePlan(ActionInvalidation.SOURCE_DISPLACED, now);
			return;
		}
		if (!isAtActionSource(action)) {
			invalidatePlan(ActionInvalidation.SOURCE_DISPLACED, now);
			return;
		}
		if (!isCenteredForOpenDrop(action)) {
			steerToOpenDropCenter(action, true);
			return;
		}
		if (!ensureActionClaim(action, action.standPos(), now)) {
			return;
		}
		if (deferClaimedWorldActionForNaturalPath()) {
			return;
		}
		if (waitForOpenDropObstacle(action, state, now)) {
			return;
		}

		ensureActionInitialized(action, now, OPEN_WINDUP_TICKS + ACTION_TIMEOUT_GRACE_TICKS, state);
		this.openDropPhase = OpenDropPhase.OPENING;
		if (!state.equals(this.expectedState)) {
			invalidatePlan(ActionInvalidation.EXPECTED_STATE_DRIFT, now);
			return;
		}
		if (now > this.actionExpiresAt) {
			invalidatePlan(ActionInvalidation.ACTION_TIMEOUT, now);
			return;
		}

		holdPositionForTerrainWait();
		prepareWorldAction(action.blockPos());
		this.actionTicks++;
		if (this.actionTicks < OPEN_WINDUP_TICKS) {
			return;
		}

		if (waitForOpenDropObstacle(action, state, now)) {
			return;
		}
		if (!CrossedWorldModificationPolicy.canOpen(world, action.blockPos(), state, this.mob)
				|| !CrossedBlockBreakHelper.canCrossedOpen(
						state,
						this.mob.getArchetype(),
						this.mob.isHuntLeader())
				|| !isOpenDropEnvelopeSafe(action, state, false)) {
			invalidatePlan(ActionInvalidation.POLICY_CHANGED, now);
			return;
		}
		if (!openBlock(world, action.blockPos(), state)) {
			invalidatePlan(ActionInvalidation.EXECUTION_FAILURE, now);
			return;
		}

		recordCommittedTerrainCell(action.blockPos());
		BlockState openedState = world.getBlockState(action.blockPos());
		beginOpenDropFall(action, now, openedState);
	}

	private void beginOpenDropFall(TerrainAction action, long now, BlockState openedState) {
		ensureActionInitialized(action, now, OPEN_DROP_FALL_TIMEOUT_TICKS, openedState);
		this.expectedState = openedState;
		this.openDropPhase = OpenDropPhase.FALLING;
		this.openDropDescentObserved = !this.mob.isOnGround()
				|| this.mob.getY() < action.blockPos().getY() + 0.9D;
		this.committedFallDimension = this.mob.getWorld().getRegistryKey();
		this.actionExpiresAt = now + OPEN_DROP_FALL_TIMEOUT_TICKS;
		this.planExpiresAt = Math.max(this.planExpiresAt, this.actionExpiresAt);
		this.mob.getNavigation().stop();
	}

	private void tickCommittedOpenDropFall(TerrainAction action, long now) {
		// Target selection and group identity may change after the hatch opens. Keep
		// the captured lease when possible, and reacquire it without resetting the
		// irreversible FALLING phase if coordinator metadata changed.
		boolean ownsClaim = refreshCommittedActionClaim(action, action.standPos(), now);
		if (!ownsClaim) {
			this.lastDecision = "open-drop-claim-recovery";
		}

		this.openDropDescentObserved |= !this.mob.isOnGround()
				|| this.mob.getY() < action.blockPos().getY() + 0.9D;
		if (hasLandedAtOpenDrop(action)) {
			completeAction(true);
			return;
		}
		if (this.openDropDescentObserved && this.mob.isOnGround()) {
			// The actor reached an unexpected safe surface after the committed drop.
			// Replan from the real position without poisoning the hatch edge.
			invalidatePlan(ActionInvalidation.TRANSIENT_WORLD_STATE, now);
			return;
		}
		if (now > this.actionExpiresAt) {
			invalidatePlan(ActionInvalidation.COMMITTED_FALL_TIMEOUT, now);
			return;
		}

		// Hatch closure/removal behind a falling actor cannot undo the descent. Avoid
		// rescanning the entire chute every tick after gravity has become irreversible;
		// touchdown and the bounded non-learning timeout remain authoritative.
		if (ownsClaim) {
			this.lastDecision = "open-drop-falling";
		}
		this.mob.getNavigation().stop();
	}

	private void tickBreak(TerrainAction action, long now) {
		World world = this.mob.getWorld();
		if (this.breakPhase == BreakPhase.SETTLING) {
			tickGravitySettlement(action, now);
			return;
		}

		if (!isLoaded(action.blockPos())) {
			invalidatePlan(ActionInvalidation.UNLOADED_BOUNDARY, now);
			return;
		}

		BlockState state = world.getBlockState(action.blockPos());

		boolean openedBlockStillPresent = isOpenEntrance(state);
		if (state.isAir()
				|| state.getCollisionShape(world, action.blockPos()).isEmpty() && !openedBlockStillPresent) {
			completeAction(true);
			return;
		}
		if (openedBlockStillPresent) {
			// A door, fence gate, or trapdoor may have been opened after this route was
			// planned. Preserve it and let ordinary navigation/planning re-evaluate the
			// now-passable entrance instead of converting a stale BREAK into damage.
			cancelPlanForReevaluation(now);
			this.lastDecision = "stale-break-open-entry";
			return;
		}

		// A plan may contain several consecutive breach actions. Enforce the same
		// recovery limit between those actions that is enforced before planning a
		// new route; otherwise one long, already-computed plan can bypass the
		// configured structure-damage burst cap. Keep the proven route and exact
		// target commitment while waiting so falling blocks and deep obstacles can
		// still be solved after the cooldown without restarting or forgetting the
		// target.
		if (this.mob.isTerrainBreakRecoveryActive()) {
			waitForBreakRecovery(now);
			return;
		}

		if (!isWithinWorkReach(action.blockPos())
				|| !isAtActionSource(action)) {
			invalidatePlan(ActionInvalidation.SOURCE_DISPLACED, now);
			return;
		}

		if (!ensureActionClaim(action, action.sourcePos(), now)) {
			return;
		}
		if (deferClaimedWorldActionForNaturalPath()) {
			return;
		}

		if (this.initializedActionIndex != this.actionIndex) {
			BreakTier liveTier = CrossedBlockBreakHelper.getBreakTier(
					world,
					action.blockPos(),
					this.mob.getMaxBreakTier(),
					this.mob);
			// getBreakTier performs the complete modification-policy check with this
			// actor, so a second canBreak scan here would only duplicate protection work.
			if (liveTier == BreakTier.NONE) {
				invalidatePlan(ActionInvalidation.TRANSIENT_WORLD_STATE, now);
				return;
			}

			int breakTicks = this.mob.getEffectiveBlockBreakTicks(liveTier);
			boolean urgent = isUrgentTerrainBreak();

			if (breakTicks == Integer.MAX_VALUE) {
				invalidatePlan(ActionInvalidation.EXECUTION_FAILURE, now);
				return;
			}

			if (!urgent
					&& !this.breakAttemptChecked
					&& this.mob.getRandom().nextFloat() > this.mob.getEffectiveBlockBreakAttemptChance()) {
				this.breakAttemptChecked = true;
				this.nextPlanAt = Math.max(
						this.nextPlanAt,
						now + PressureSettings.getTerrainReplanCooldownTicks());
				clearPlan();
				return;
			}

			this.breakAttemptChecked = true;
			int warmupTicks = Math.max(0, this.mob.getEffectiveBlockBreakWarmupTicks(urgent));
			int totalTicks = Math.max(1, breakTicks) + warmupTicks;
			ensureActionInitialized(action, now, totalTicks + ACTION_TIMEOUT_GRACE_TICKS, state);
			this.actionWarmupTicks = warmupTicks;
			this.requiredActionTicks = totalTicks;
			this.planExpiresAt = Math.max(this.planExpiresAt, this.actionExpiresAt);
		}

		if (!state.equals(this.expectedState)) {
			invalidatePlan(ActionInvalidation.EXPECTED_STATE_DRIFT, now);
			return;
		}
		if (now > this.actionExpiresAt) {
			invalidatePlan(ActionInvalidation.ACTION_TIMEOUT, now);
			return;
		}

		prepareWorldAction(action.blockPos());
		this.actionTicks++;

		if (this.actionTicks > this.actionWarmupTicks && this.actionTicks % 10 == 0) {
			this.actionTicks += Math.min(
					2,
					Math.max(0, CrossedTerrainCoordinator.countExactBreakers(this.mob, action.blockPos()) - 1));
		}

		if (this.actionTicks % 15 == 0) {
			this.mob.swingHand(Hand.MAIN_HAND);
		}

		int activeBreakTicks = Math.max(0, this.actionTicks - this.actionWarmupTicks);
		int totalBreakTicks = Math.max(1, this.requiredActionTicks - this.actionWarmupTicks);
		setBreakProgress(Math.min(9, (int) ((activeBreakTicks / (float) totalBreakTicks) * 10.0F)));

		if (this.actionTicks < this.requiredActionTicks) {
			return;
		}

		BreakTier commitTier = CrossedBlockBreakHelper.getBreakTier(
				world,
				action.blockPos(),
				this.mob.getMaxBreakTier(),
				this.mob);
		if (commitTier == BreakTier.NONE) {
			invalidatePlan(ActionInvalidation.POLICY_CHANGED, now);
			return;
		}

		GravityEnvelope gravityRisk = null;
		BlockPos above = action.blockPos().up();
		if (!isLoaded(above)) {
			invalidatePlan(ActionInvalidation.UNLOADED_BOUNDARY, now);
			return;
		}
		if (world.getBlockState(above).getBlock() instanceof FallingBlock) {
			gravityRisk = captureGravityEnvelope(action.blockPos());
			if (gravityRisk == null) {
				// An unknown, unbounded, protected, fluid-bearing, hazardous, or
				// actor-intersecting fall column cannot justify an irreversible edit.
				invalidatePlan(recordGravityEnvelopeRejection(action, now)
						? ActionInvalidation.NO_PROGRESS
						: ActionInvalidation.TRANSIENT_WORLD_STATE, now);
				return;
			}
			clearGravityEnvelopeRejections();
		}

		if (!world.breakBlock(action.blockPos(), false, this.mob, 512)) {
			invalidatePlan(ActionInvalidation.EXECUTION_FAILURE, now);
			return;
		}

		if (world instanceof ServerWorld serverWorld) {
			serverWorld.syncWorldEvent(null, BLOCK_BREAK_WORLD_EVENT, action.blockPos(), Block.getRawIdFromState(state));
			DisturbanceManager.recordCrossedBlockBreak(serverWorld, action.blockPos(), state);
		}

		this.mob.recordTerrainBreak();
		recordCommittedTerrainCell(action.blockPos());

		if (this.mob.isTerrainBreakRecoveryActive()) {
			this.nextPlanAt = Math.max(this.nextPlanAt, this.mob.getTerrainBreakRecoveryUntil());
		}

		if (gravityRisk != null) {
			beginGravitySettlement(gravityRisk, now);
			return;
		}

		completeAction(true);
	}

	private GravityEnvelope captureGravityEnvelope(BlockPos breakPos) {
		World world = this.mob.getWorld();
		if (!(world instanceof ServerWorld) || breakPos == null) {
			return null;
		}

		List<BlockPos> downward = new ArrayList<>();
		BlockPos cursor = breakPos.down();
		boolean foundLanding = false;
		while (downward.size() < GRAVITY_ENVELOPE_MAX_CELLS) {
			if (!isLoaded(cursor)) {
				return null;
			}

			BlockState state = world.getBlockState(cursor);
			downward.add(cursor.toImmutable());
			if (!FallingBlock.canFallThrough(state)) {
				foundLanding = true;
				break;
			}
			cursor = cursor.down();
		}
		if (!foundLanding) {
			return null;
		}

		List<BlockPos> column = new ArrayList<>();
		for (int index = downward.size() - 1; index >= 0; index--) {
			column.add(downward.get(index));
		}
		if (column.size() >= GRAVITY_ENVELOPE_MAX_CELLS) {
			return null;
		}

		int breakIndex = column.size();
		column.add(breakPos.toImmutable());
		cursor = breakPos.up();
		boolean foundTopBoundary = false;
		while (column.size() < GRAVITY_ENVELOPE_MAX_CELLS) {
			if (!isLoaded(cursor)) {
				return null;
			}

			BlockState state = world.getBlockState(cursor);
			column.add(cursor.toImmutable());
			if (!(state.getBlock() instanceof FallingBlock)) {
				foundTopBoundary = true;
				break;
			}
			cursor = cursor.up();
		}
		if (!foundTopBoundary) {
			return null;
		}

		List<GravityEnvelopeCell> cells = new ArrayList<>(column.size());
		boolean collidableOccupancy = hasCollidableEntityIn(verticalColumnBox(column));
		for (int index = 0; index < column.size(); index++) {
			BlockPos pos = column.get(index);
			if (!isLoaded(pos)) {
				return null;
			}
			BlockState state = world.getBlockState(pos);
			boolean lowerShaftCell = index > 0 && index <= breakIndex;
			boolean upperFallingCell = index > breakIndex && state.getBlock() instanceof FallingBlock;
			cells.add(new GravityEnvelopeCell(
					true,
					FallingBlock.canFallThrough(state),
					state.getBlock() instanceof FallingBlock,
					state.getFluidState().isEmpty(),
					lowerShaftCell
							? CrossedWorldModificationPolicy.hasLoadedFluidSafeNeighborhood(world, pos)
							: !upperFallingCell
									|| CrossedWorldModificationPolicy.canBreak(world, pos, state, this.mob),
					!state.hasBlockEntity(),
					state.isAir() || !CrossedBlockBreakHelper.isProtectedFromCrossed(world, pos, state),
					!CrossedTerrainGeometry.isHazardous(state),
					!state.getCollisionShape(world, pos).isEmpty(),
					collidableOccupancy));
		}

		if (assessGravityEnvelope(cells, breakIndex, GRAVITY_ENVELOPE_MAX_CELLS)
				!= GravityEnvelopeAssessment.SAFE) {
			return null;
		}
		return new GravityEnvelope(List.copyOf(column), breakIndex);
	}

	private void beginGravitySettlement(GravityEnvelope envelope, long now) {
		clearBreakProgress();
		this.breakPhase = BreakPhase.SETTLING;
		this.gravityEnvelope = envelope;
		this.gravitySettlementState = null;
		this.gravitySettlementExpiresAt = now + GRAVITY_SETTLEMENT_TIMEOUT_TICKS;
		this.actionExpiresAt = this.gravitySettlementExpiresAt;
		this.planExpiresAt = Math.max(
				this.planExpiresAt,
				this.gravitySettlementExpiresAt + ACTION_TIMEOUT_GRACE_TICKS);
		holdPositionForTerrainWait();
		this.lastDecision = "gravity-settling";
	}

	private void tickGravitySettlement(TerrainAction action, long now) {
		holdPositionForTerrainWait();
		if (this.gravityEnvelope == null) {
			invalidatePlan(ActionInvalidation.SETTLEMENT_UNSAFE, now);
			return;
		}

		GravityWorldObservation observation = observeGravityEnvelope(this.gravityEnvelope);
		if (observation.observation() == GravitySettlementObservation.UNLOADED) {
			invalidatePlan(ActionInvalidation.UNLOADED_BOUNDARY, now);
			return;
		}
		if (!refreshGravitySettlementClaim(action, now)) {
			// The break is irreversible and its FallingBlockEntities can outlive a
			// crew/hunt/raid identity transition. Keep observing the captured column
			// and retry the lease rather than dropping the safety barrier immediately.
			this.lastDecision = "gravity-settling-claim-recovery";
		}

		GravitySettlementUpdate update = advanceGravitySettlement(
				this.gravitySettlementState,
				observation.observation(),
				observation.signature(),
				now > this.gravitySettlementExpiresAt,
				GRAVITY_STABLE_CONFIRMATION_TICKS);
		this.gravitySettlementState = update.state();

		switch (update.decision()) {
			case WAIT -> this.lastDecision = "gravity-settling";
			case SETTLED -> {
				// The old route was proven against pre-fall terrain. Replan from the
				// stable result without a forced natural-path probe or failed-edge memory.
				this.lastDecision = "gravity-settled-replan";
				cancelPlanForReevaluation(now);
			}
			case ABORT_UNLOADED -> invalidatePlan(ActionInvalidation.UNLOADED_BOUNDARY, now);
			case ABORT_UNSAFE -> invalidatePlan(ActionInvalidation.SETTLEMENT_UNSAFE, now);
			case ABORT_TIMEOUT -> invalidatePlan(ActionInvalidation.SETTLEMENT_TIMEOUT, now);
		}
	}

	private GravityWorldObservation observeGravityEnvelope(GravityEnvelope envelope) {
		World world = this.mob.getWorld();
		if (!(world instanceof ServerWorld)) {
			return new GravityWorldObservation(GravitySettlementObservation.UNLOADED, 0L);
		}

		List<BlockState> states = new ArrayList<>(envelope.positions().size());
		Box columnBox = verticalColumnBox(envelope.positions());
		boolean collidableOccupancy = hasCollidableEntityIn(columnBox);
		long signature = 0xcbf29ce484222325L;
		for (int index = 0; index < envelope.positions().size(); index++) {
			BlockPos pos = envelope.positions().get(index);
			if (!isLoaded(pos)) {
				return new GravityWorldObservation(GravitySettlementObservation.UNLOADED, 0L);
			}

			BlockState state = world.getBlockState(pos);
			states.add(state);
			signature ^= Block.getRawIdFromState(state);
			signature *= 0x100000001b3L;
			if (index == 0
						&& (FallingBlock.canFallThrough(state)
								|| state.getCollisionShape(world, pos).isEmpty())
					|| !state.getFluidState().isEmpty()
					|| state.hasBlockEntity()
					|| !state.isAir()
							&& (index == envelope.breakIndex() || state.getBlock() instanceof FallingBlock)
							&& CrossedBlockBreakHelper.isProtectedFromCrossed(world, pos, state)
					|| CrossedTerrainGeometry.isHazardous(state)) {
				return new GravityWorldObservation(GravitySettlementObservation.UNSAFE, signature);
			}
		}
		if (collidableOccupancy) {
			// The break is already irreversible. Occupancy prevents declaring the
			// column stable but must not release its claim to another worker.
			return new GravityWorldObservation(GravitySettlementObservation.ACTIVE, signature);
		}

		for (int index = 0; index < states.size(); index++) {
			BlockState state = states.get(index);
			if (!(state.getBlock() instanceof FallingBlock)) {
				continue;
			}
			if (index == 0 || FallingBlock.canFallThrough(states.get(index - 1))) {
				return new GravityWorldObservation(GravitySettlementObservation.ACTIVE, signature);
			}
		}

		return new GravityWorldObservation(GravitySettlementObservation.STABLE_CANDIDATE, signature);
	}

	private boolean refreshGravitySettlementClaim(TerrainAction action, long now) {
		return refreshCommittedActionClaim(action, action.sourcePos(), now);
	}

	private boolean refreshCommittedActionClaim(TerrainAction action, BlockPos reservationStand, long now) {
		if (this.claimedActionIndex == this.actionIndex) {
			if (!committedClaimRefreshDue(now, this.nextClaimRefreshAt)) {
				return CrossedTerrainCoordinator.ownsCommitted(
						this.mob,
						action.blockPos(),
						reservationStand,
						action.type());
			}

			// Schedule before attempting recovery as well as before a successful
			// refresh. A lost/contended committed lease must not trigger coordinator
			// cleanup and replacement allocation on every falling/settling tick.
			this.nextClaimRefreshAt = now + CLAIM_REFRESH_INTERVAL_TICKS;
			if (CrossedTerrainCoordinator.refreshCommitted(
					this.mob,
					action.blockPos(),
					reservationStand,
					action.type())) {
				return true;
			}
		} else {
			if (!committedClaimRefreshDue(now, this.nextClaimRefreshAt)) {
				return false;
			}
			this.nextClaimRefreshAt = now + CLAIM_REFRESH_INTERVAL_TICKS;
		}

		BlockPos capturedObjective = this.plan == null ? this.planObjectiveSource : this.plan.objective();
		if (capturedObjective != null && CrossedTerrainCoordinator.tryClaim(
				this.mob,
				action.blockPos(),
				reservationStand,
				capturedObjective,
				this.planObjectiveToken,
				action.type())) {
			this.claimedActionIndex = this.actionIndex;
			this.nextClaimRefreshAt = Math.max(
					this.nextClaimRefreshAt,
					now + CLAIM_REFRESH_INTERVAL_TICKS);
			return true;
		}
		return false;
	}

	static boolean committedClaimRefreshDue(long now, long nextRefreshAt) {
		return now >= nextRefreshAt;
	}

	private static Box verticalColumnBox(List<BlockPos> positions) {
		if (positions == null || positions.isEmpty()) {
			return new Box(0.0D, 0.0D, 0.0D, 0.0D, 0.0D, 0.0D);
		}
		BlockPos bottom = positions.get(0);
		BlockPos top = positions.get(positions.size() - 1);
		return new Box(
				bottom.getX(),
				bottom.getY(),
				bottom.getZ(),
				top.getX() + 1.0D,
				top.getY() + 1.0D,
				top.getZ() + 1.0D);
	}

	private boolean hasCollidableEntityIn(Box box) {
		return this.mob.getBoundingBox().intersects(box)
				|| !this.mob.getWorld().getOtherEntities(
						this.mob,
						box,
						CrossedTerrainGeometry::isHardTransientTerrainObstacle).isEmpty();
	}

	private void tickPlace(TerrainAction action, long now) {
		World world = this.mob.getWorld();

		if (!isLoaded(action.blockPos())) {
			invalidatePlan(ActionInvalidation.UNLOADED_BOUNDARY, now);
			return;
		}

		BlockState existing = world.getBlockState(action.blockPos());

		if (isStableSupport(existing, action.blockPos())) {
			completeAction(true);
			return;
		}

		BlockState placement = Blocks.COBBLESTONE.getDefaultState();

		if (!isAtActionSource(action)) {
			invalidatePlan(ActionInvalidation.SOURCE_DISPLACED, now);
			return;
		}

		if (this.mob.getBuildBlocksAvailable() <= 0 || this.mob.getMaxBuildBlocks() <= 0) {
			waitForBuildBudget(now);
			return;
		}

		double placementCenteringDistanceSquared = squaredHorizontalDistanceToCenter(action.sourcePos());
		this.lastPlacementCenteringEvaluationAt = now;
		this.lastPlacementCenteringDistanceSquared = placementCenteringDistanceSquared;
		if (shouldContinuePlacementCentering(
				this.placementSourceCentered,
				Math.abs(this.mob.getY() - getStandY(action.sourcePos())),
				placementCenteringDistanceSquared)) {
			this.placementCenteringTicks++;
			if (placementCenteringTimedOut(
					this.placementCenteringTicks,
					PLACEMENT_CENTERING_TIMEOUT_TICKS)) {
				// Crowding, collision response, or a stale navigation impulse can keep an
				// actor off-center even though the planned support is still valid. Replan
				// from the actor's actual position without blacklisting that terrain edge;
				// otherwise packs progressively abandon the shared bridge and construct
				// lower parallel routes or escape pillars.
				invalidatePlan(ActionInvalidation.MOVEMENT_STALLED, now);
				return;
			}
			steerToActionSourceCenter(action);
			return;
		}
		this.placementSourceCentered = true;
		this.placementCenteringTicks = 0;

		if (!isWithinWorkReach(action.blockPos())) {
			invalidatePlan(ActionInvalidation.SOURCE_DISPLACED, now);
			return;
		}
		if (!ensureActionClaim(action, action.standPos(), now)) {
			return;
		}
		if (deferClaimedWorldActionForNaturalPath()) {
			return;
		}

		if (this.initializedActionIndex != this.actionIndex) {
			if (waitForDynamicObstacle(action.standPos(), now)) {
				return;
			}
			if (!isPlacementDestinationClear(action)) {
				invalidatePlan(ActionInvalidation.TEMPORARY_STAND_INVALID, now);
				return;
			}
			if (!CrossedWorldModificationPolicy.canPlace(world, action.blockPos(), placement, this.mob)) {
				invalidatePlan(ActionInvalidation.POLICY_CHANGED, now);
				return;
			}

			int placementTicks = Math.max(1, this.mob.getBuildBlockTicks());
			ensureActionInitialized(action, now, placementTicks + ACTION_TIMEOUT_GRACE_TICKS, existing);
			this.requiredActionTicks = placementTicks;
		}

		if (!existing.equals(this.expectedState)) {
			invalidatePlan(ActionInvalidation.EXPECTED_STATE_DRIFT, now);
			return;
		}
		if (now > this.actionExpiresAt) {
			invalidatePlan(ActionInvalidation.ACTION_TIMEOUT, now);
			return;
		}

		prepareWorldAction(action.blockPos());
		this.actionTicks++;

		if (this.actionTicks % 5 == 0) {
			this.mob.swingHand(Hand.MAIN_HAND);
		}

		if (this.actionTicks < this.requiredActionTicks) {
			return;
		}

		if (waitForDynamicObstacle(action.standPos(), now)) {
			return;
		}

		if (!isPlacementDestinationClear(action)) {
			invalidatePlan(ActionInvalidation.TEMPORARY_STAND_INVALID, now);
			return;
		}
		if (!CrossedWorldModificationPolicy.canPlace(world, action.blockPos(), placement, this.mob)) {
			invalidatePlan(ActionInvalidation.POLICY_CHANGED, now);
			return;
		}
		if (this.mob.getBuildBlocksAvailable() <= 0 || this.mob.getMaxBuildBlocks() <= 0) {
			invalidatePlan(ActionInvalidation.POLICY_CHANGED, now);
			return;
		}
		if (!this.mob.consumeBuildBlock()) {
			invalidatePlan(ActionInvalidation.POLICY_CHANGED, now);
			return;
		}
		if (!world.setBlockState(action.blockPos(), placement, Block.NOTIFY_ALL)) {
			this.mob.refundBuildBlock();
			invalidatePlan(ActionInvalidation.EXECUTION_FAILURE, now);
			return;
		}
		this.mob.playSound(
				SoundEvents.BLOCK_STONE_PLACE,
				0.8F,
				0.8F + this.mob.getRandom().nextFloat() * 0.4F);

		recordCommittedTerrainCell(action.blockPos());
		completeAction(true);
	}

	private void tickPillar(TerrainAction action, long now) {
		World world = this.mob.getWorld();
		BlockPos base = action.blockPos();
		BlockPos stand = action.standPos();
		BlockState placement = Blocks.COBBLESTONE.getDefaultState();

		if (!isLoaded(base) || !isLoaded(stand) || !isLoaded(stand.up())) {
			invalidatePlan(ActionInvalidation.UNLOADED_BOUNDARY, now);
			return;
		}

		BlockState existing = world.getBlockState(base);

		if (isStableSupport(existing, base)) {
			if (!isAtStand(stand) && waitForDynamicObstacle(stand, now)) {
				return;
			}

			if (this.initializedActionIndex == this.actionIndex && this.pillarPhase == PillarPhase.LANDING) {
				steerToPillarCenter(base);

				if (isAtStand(stand) && this.mob.isOnGround()) {
					completeAction(true);
				} else if (now > this.actionExpiresAt) {
					invalidatePlan(ActionInvalidation.ACTION_TIMEOUT, now);
				}
			} else if (isAtStand(stand) && this.mob.isOnGround()) {
				completeAction(true);
			} else {
				invalidatePlan(ActionInvalidation.EXPECTED_STATE_DRIFT, now);
			}
			return;
		}

		boolean initializing = this.initializedActionIndex != this.actionIndex;
		if (initializing
				&& (Math.abs(this.mob.getY() - base.getY()) > 0.65D
						|| squaredHorizontalDistanceToCenter(base) > 0.64D)) {
			invalidatePlan(ActionInvalidation.SOURCE_DISPLACED, now);
			return;
		}
		if (pillarSourceDisplaced(false, squaredHorizontalDistanceToCenter(base))
				|| pillarVerticalSourceDisplaced(false, this.mob.getY(), base.getY())) {
			invalidatePlan(ActionInvalidation.SOURCE_DISPLACED, now);
			return;
		}

		if (this.mob.getBuildBlocksAvailable() <= 0 || this.mob.getMaxBuildBlocks() <= 0) {
			waitForBuildBudget(now);
			return;
		}

		if (!ensureActionClaim(action, stand, now)) {
			return;
		}
		if (deferClaimedWorldActionForNaturalPath()) {
			return;
		}

		if (this.pillarPhase != PillarPhase.JUMPING && waitForDynamicObstacle(stand, now)) {
			return;
		}

		if (!isPillarBaseReady(base, stand)) {
			invalidatePlan(ActionInvalidation.TEMPORARY_STAND_INVALID, now);
			return;
		}
		if (initializing
				&& !CrossedWorldModificationPolicy.canPlaceAfterActorMoves(world, base, placement, this.mob)) {
			invalidatePlan(ActionInvalidation.POLICY_CHANGED, now);
			return;
		}

		if (initializing) {

			ensureActionInitialized(action, now, PILLAR_ACTION_TIMEOUT_TICKS, existing);
			this.pillarPhase = PillarPhase.CENTERING;
		}

		if (pillarSourceDisplaced(
				this.pillarPhase == PillarPhase.LANDING,
				squaredHorizontalDistanceToCenter(base))) {
			// A shove away from the reserved column is transient crowd/world state,
			// not proof that the pillar edge itself is invalid. Cancel before the
			// windup timeout can poison this exact ascent for the failed-action TTL.
			invalidatePlan(ActionInvalidation.SOURCE_DISPLACED, now);
			return;
		}

		if (!world.getBlockState(base).equals(this.expectedState)) {
			invalidatePlan(ActionInvalidation.EXPECTED_STATE_DRIFT, now);
			return;
		}
		if (now > this.actionExpiresAt) {
			invalidatePlan(ActionInvalidation.ACTION_TIMEOUT, now);
			return;
		}

		prepareWorldAction(base);
		this.actionTicks++;

		switch (this.pillarPhase) {
			case CENTERING -> {
				steerToPillarCenter(base);

				if (!this.mob.isOnGround() || squaredHorizontalDistanceToCenter(base) > PILLAR_CENTER_DISTANCE_SQUARED) {
					return;
				}

				this.pillarPhase = PillarPhase.JUMPING;
				this.mob.getJumpControl().setActive();
			}
			case JUMPING -> {
				steerToPillarCenter(base);

				if (this.mob.isOnGround()) {
					this.mob.getJumpControl().setActive();
				}

				double top = base.getY() + 1.0D;

				if (this.mob.getBoundingBox().minY < top + PILLAR_CLEARANCE_EPSILON) {
					return;
				}

				if (hasCollidableEntityAtStand(stand)
						|| !world.getOtherEntities(
								this.mob,
								new Box(base).contract(0.001D),
								CrossedTerrainGeometry::isHardTransientTerrainObstacle).isEmpty()) {
					yieldPlanForContention(now);
					return;
				}
				if (pillarVerticalSourceDisplaced(false, this.mob.getY(), base.getY())
						|| !isWithinWorkReach(base)) {
					invalidatePlan(ActionInvalidation.SOURCE_DISPLACED, now);
					return;
				}

				if (!CrossedWorldModificationPolicy.canPlace(world, base, placement, this.mob)) {
					invalidatePlan(ActionInvalidation.POLICY_CHANGED, now);
					return;
				}
				if (this.mob.getBuildBlocksAvailable() <= 0
						|| this.mob.getMaxBuildBlocks() <= 0
						|| !this.mob.consumeBuildBlock()) {
					invalidatePlan(ActionInvalidation.POLICY_CHANGED, now);
					return;
				}
				if (!world.setBlockState(base, placement, Block.NOTIFY_ALL)) {
					this.mob.refundBuildBlock();
					invalidatePlan(ActionInvalidation.EXECUTION_FAILURE, now);
					return;
				}

				this.mob.swingHand(Hand.MAIN_HAND);
				this.mob.playSound(
						SoundEvents.BLOCK_STONE_PLACE,
						0.8F,
						0.8F + this.mob.getRandom().nextFloat() * 0.4F);
				recordCommittedTerrainCell(base);
				this.pillarPhase = PillarPhase.LANDING;
				this.actionExpiresAt = now + PILLAR_LAND_TIMEOUT_TICKS;
				this.planExpiresAt = Math.max(this.planExpiresAt, this.actionExpiresAt);
			}
			case LANDING -> {
				steerToPillarCenter(base);

				if (!isStableSupport(world.getBlockState(base), base)) {
					invalidatePlan(ActionInvalidation.EXPECTED_STATE_DRIFT, now);
					return;
				}

				if (isAtStand(stand) && this.mob.isOnGround()) {
					completeAction(true);
				}
			}
		}
	}

	static boolean pillarSourceDisplaced(boolean landingPhase, double horizontalDistanceSquared) {
		return !landingPhase && horizontalDistanceSquared > 0.64D;
	}

	static boolean pillarVerticalSourceDisplaced(boolean landingPhase, double actorY, int baseY) {
		return !landingPhase
				&& (!Double.isFinite(actorY)
						|| actorY < baseY - 0.25D
						|| actorY > baseY + 1.75D);
	}

	private boolean isPillarBaseReady(BlockPos base, BlockPos stand) {
		World world = this.mob.getWorld();
		BlockState baseState = world.getBlockState(base);
		BlockState standState = world.getBlockState(stand);
		BlockState headState = world.getBlockState(stand.up());
		BlockState floorState = world.getBlockState(base.down());
		return CrossedWorldModificationPolicy.canPlaceAfterActorMoves(
					world,
					base,
					Blocks.COBBLESTONE.getDefaultState(),
					this.mob)
				&& isOpenOrPassable(standState, stand)
				&& isOpenOrPassable(headState, stand.up())
				&& standState.getFluidState().isEmpty()
				&& headState.getFluidState().isEmpty()
				&& !CrossedTerrainGeometry.isHazardous(standState)
				&& !CrossedTerrainGeometry.isHazardous(headState)
				&& isStableSupport(floorState, base.down())
				&& isSafeSupportFluid(floorState)
				&& !CrossedTerrainGeometry.isHazardous(floorState)
				&& isFutureBodyClear(stand, stand.getY());
	}

	private void steerToPillarCenter(BlockPos base) {
		this.mob.getMoveControl().moveTo(
				base.getX() + 0.5D,
				this.mob.getY(),
				base.getZ() + 0.5D,
				0.8D);
	}

	static boolean isPlacementSourceCentered(
			double verticalDistance,
			double horizontalDistanceSquared) {
		return Double.isFinite(verticalDistance)
				&& verticalDistance <= 0.75D
				&& Double.isFinite(horizontalDistanceSquared)
				&& horizontalDistanceSquared <= PLACEMENT_SOURCE_CENTER_DISTANCE_SQUARED;
	}

	static boolean shouldContinuePlacementCentering(
			boolean alreadyCentered,
			double verticalDistance,
			double horizontalDistanceSquared) {
		return !alreadyCentered
				&& !isPlacementSourceCentered(verticalDistance, horizontalDistanceSquared);
	}

	static boolean placementCenteringTimedOut(int centeringTicks, int timeoutTicks) {
		return timeoutTicks < 1 || centeringTicks > timeoutTicks;
	}

	private void steerToActionSourceCenter(TerrainAction action) {
		BlockPos source = action.sourcePos();
		this.mob.getNavigation().stop();
		this.mob.getMoveControl().moveTo(
				source.getX() + 0.5D,
				getStandY(source),
				source.getZ() + 0.5D,
				0.8D);
		this.mob.getLookControl().lookAt(
				action.blockPos().getX() + 0.5D,
				action.blockPos().getY() + 0.5D,
				action.blockPos().getZ() + 0.5D,
				30.0F,
				30.0F);
	}

	private boolean hasCollidableEntityAtStand(BlockPos stand) {
		double centerX = stand.getX() + 0.5D;
		double centerZ = stand.getZ() + 0.5D;
		double halfWidth = Math.max(0.1D, this.mob.getWidth() * 0.5D - 0.001D);
		double height = Math.max(1.0D, this.mob.getHeight() - 0.001D);
		Box futureBody = new Box(
				centerX - halfWidth,
				stand.getY() + 0.001D,
				centerZ - halfWidth,
				centerX + halfWidth,
				stand.getY() + height,
				centerZ + halfWidth);
		return !this.mob.getWorld().getOtherEntities(
				this.mob,
				futureBody,
				CrossedTerrainGeometry::isHardTransientTerrainObstacle).isEmpty();
	}

	private boolean waitForMoveObstacle(BlockPos stand, long now) {
		return waitForDynamicObstacle(stand, now);
	}

	private boolean waitForWaterExitObstacle(BlockPos stand, long now) {
		if (!hasWaterExitObstacle(stand)) {
			this.dynamicObstacleWaitExpiresAt = 0L;
			return false;
		}

		holdPositionForTerrainWait();
		if (this.dynamicObstacleWaitExpiresAt <= 0L) {
			this.dynamicObstacleWaitExpiresAt = now + ACTION_CLAIM_WAIT_TICKS;
			this.planExpiresAt = planExpiryForClaimWait(
					this.planExpiresAt,
					this.dynamicObstacleWaitExpiresAt);
		} else if (now > this.dynamicObstacleWaitExpiresAt) {
			yieldPlanForContention(now);
			return true;
		}

		if (this.initializedActionIndex == this.actionIndex) {
			this.actionExpiresAt = actionExpiryAfterObstaclePause(
					this.actionExpiresAt,
					now,
					this.dynamicObstacleWaitExpiresAt);
			this.planExpiresAt = Math.max(this.planExpiresAt, this.actionExpiresAt);
		}
		return true;
	}

	private boolean hasWaterExitObstacle(BlockPos stand) {
		double centerX = stand.getX() + 0.5D;
		double centerZ = stand.getZ() + 0.5D;
		double feetY = isLiveStandStaticallySafe(stand) ? getStandY(stand) : stand.getY();
		double halfWidth = Math.max(0.1D, this.mob.getWidth() * 0.5D - 0.001D);
		double height = Math.max(1.0D, this.mob.getHeight() - 0.001D);
		Box body = new Box(
				centerX - halfWidth,
				feetY + 0.001D,
				centerZ - halfWidth,
				centerX + halfWidth,
				feetY + height,
				centerZ + halfWidth);
		return !this.mob.getWorld().getOtherEntities(
				this.mob,
				body,
				entity -> CrossedTerrainGeometry.isHardTransientTerrainObstacle(entity)
						&& entity != this.planTarget
						&& !(entity instanceof AbstractCrossedEntity)).isEmpty();
	}

	private boolean waitForDynamicObstacle(BlockPos stand, long now) {
		if (!hasCollidableEntityAtStand(stand)) {
			this.dynamicObstacleWaitExpiresAt = 0L;
			return false;
		}

		holdPositionForTerrainWait();
		if (this.dynamicObstacleWaitExpiresAt <= 0L) {
			this.dynamicObstacleWaitExpiresAt = now + ACTION_CLAIM_WAIT_TICKS;
			// Another body in the route is contention, not evidence that this
			// terrain edge is invalid. Keep a late-plan action alive through the
			// complete wait so shouldContinue() cannot falsely learn it as failed.
			this.planExpiresAt = planExpiryForClaimWait(
					this.planExpiresAt,
					this.dynamicObstacleWaitExpiresAt);
		} else if (now > this.dynamicObstacleWaitExpiresAt) {
			yieldPlanForContention(now);
			return true;
		}

		if (this.initializedActionIndex == this.actionIndex) {
			// Body contention pauses an already-started windup. Advance the action
			// deadline with the wait, but never beyond the bounded contention lease;
			// once the body clears, the action therefore retains the time it had left
			// instead of immediately becoming a learned terrain failure.
			this.actionExpiresAt = actionExpiryAfterObstaclePause(
					this.actionExpiresAt,
					now,
					this.dynamicObstacleWaitExpiresAt);
			this.planExpiresAt = Math.max(this.planExpiresAt, this.actionExpiresAt);
		}
		return true;
	}

	static long actionExpiryAfterObstaclePause(long currentExpiry, long now, long contentionDeadline) {
		if (currentExpiry <= 0L || contentionDeadline <= 0L || now > contentionDeadline) {
			return currentExpiry;
		}

		long nextExpiry = currentExpiry == Long.MAX_VALUE ? Long.MAX_VALUE : currentExpiry + 1L;
		long clearsAt = now == Long.MAX_VALUE ? Long.MAX_VALUE : now + 1L;
		long pausedExpiry = Math.min(contentionDeadline, Math.max(nextExpiry, clearsAt));
		return Math.max(currentExpiry, pausedExpiry);
	}

	private boolean isPlacementDestinationClear(TerrainAction action) {
		BlockPos stand = action.standPos();
		if (!isLoaded(stand) || !isLoaded(stand.up())) {
			return false;
		}

		World world = this.mob.getWorld();
		BlockState feetState = world.getBlockState(stand);
		BlockState headState = world.getBlockState(stand.up());
		if (!isOpenOrPassable(feetState, stand)
				|| !isOpenOrPassable(headState, stand.up())
				|| !feetState.getFluidState().isEmpty()
				|| !headState.getFluidState().isEmpty()
				|| CrossedTerrainGeometry.isHazardous(feetState)
				|| CrossedTerrainGeometry.isHazardous(headState)
				|| !isFutureBodyClear(stand, action.blockPos().getY() + 1.0D)) {
			return false;
		}

		if (action.type() != ActionType.PLACE_STEP) {
			return true;
		}

		BlockPos sourceOverhead = action.sourcePos().up(2);
		if (!isLoaded(sourceOverhead)) {
			return false;
		}

		BlockState overhead = world.getBlockState(sourceOverhead);
		return isOpenOrPassable(overhead, sourceOverhead)
				&& overhead.getFluidState().isEmpty()
				&& !CrossedTerrainGeometry.isHazardous(overhead);
	}

	private boolean ensureActionClaim(TerrainAction action, BlockPos reservationStand, long now) {
		AccessObjective liveObjective = currentObjective();
		BlockPos reservationObjective = liveObjective == null
				? this.plan.objective()
				: liveObjective.pos();
		UUID reservationObjectiveToken = liveObjective == null
				? this.planObjectiveToken
				: liveObjective.token();
		if (this.claimedActionIndex == this.actionIndex) {
			if (!CrossedTerrainCoordinator.ownsClaim(
					this.mob,
					action.blockPos(),
					reservationStand,
					reservationObjective,
					reservationObjectiveToken)) {
				// A completed/converging corridor can revoke a lease between scheduled
				// refreshes. Detect that in constant time every terrain tick so no queued
				// mutation can slip through during the former 20-tick refresh window.
				clearBreakProgress();
				resetActionState();
			} else if (now < this.nextClaimRefreshAt) {
				return true;
			}

			if (this.claimedActionIndex == this.actionIndex && CrossedTerrainCoordinator.refresh(
					this.mob,
					reservationObjective,
					reservationObjectiveToken)) {
				this.nextClaimRefreshAt = now + CLAIM_REFRESH_INTERVAL_TICKS;
				return true;
			}

			// A lost lease invalidates the whole action windup. Restart centering,
			// expected-state capture, timers, and the post-claim natural-path probe
			// after reacquisition; never resume mutation across an unowned interval.
			clearBreakProgress();
			resetActionState();
		}

		if (CrossedTerrainCoordinator.tryClaim(
				this.mob,
				action.blockPos(),
				reservationStand,
				reservationObjective,
				reservationObjectiveToken,
				action.type())) {
			this.claimedActionIndex = this.actionIndex;
			this.nextClaimRefreshAt = now + CLAIM_REFRESH_INTERVAL_TICKS;
			this.claimWaitExpiresAt = 0L;
			this.claimedPathProbePending = false;
			return true;
		}

		// A different Crossed may have just completed the shared bridge or breach
		// represented by this stale modification action. Reuse the throttled normal
		// path probe while waiting so followers retire their destructive route as
		// soon as the ordinary navigator can use the new access. UNKNOWN remains a
		// pure deferral, and non-mutating MOVE contention keeps its short claim wait.
		if (action.modifiesWorld()
				&& contendedWorldActionHasNaturalPath(probeNormalPath(currentObjective(), false))) {
			retireForNaturalPath("contended-natural-path");
			return false;
		}

		holdPositionForTerrainWait();

		if (this.claimWaitExpiresAt <= 0L) {
			this.claimWaitExpiresAt = now + claimWaitTicks(action.type(), action.modifiesWorld());
			// Contention is not an action failure. Keep the verified plan alive
			// through its advertised wait, then yield without learning an action
			// that this mob never acquired or attempted as a failed edge.
			this.planExpiresAt = planExpiryForClaimWait(this.planExpiresAt, this.claimWaitExpiresAt);
		} else if (now > this.claimWaitExpiresAt) {
			yieldPlanForContention(now);
		}

		return false;
	}

	static int claimWaitTicks(boolean modifiesWorld) {
		return modifiesWorld ? WORLD_MODIFICATION_CLAIM_WAIT_TICKS : ACTION_CLAIM_WAIT_TICKS;
	}

	static int claimWaitTicks(ActionType actionType, boolean modifiesWorld) {
		return actionType == ActionType.DROP_DOWN
				? DROP_DOWN_CLAIM_WAIT_TICKS
				: claimWaitTicks(modifiesWorld);
	}

	static long planExpiryForClaimWait(long currentPlanExpiry, long claimWaitExpiry) {
		return Math.max(currentPlanExpiry, claimWaitExpiry + ACTION_TIMEOUT_GRACE_TICKS);
	}

	static boolean planExpiryShouldLearnAction(int initializedActionIndex, int actionIndex) {
		return initializedActionIndex >= 0 && initializedActionIndex == actionIndex;
	}

	static boolean contendedWorldActionHasNaturalPath(NormalPathProbeResult result) {
		return claimedPathDecision(result) == ClaimedPathDecision.RETIRE_PLAN;
	}

	private boolean deferClaimedWorldActionForNaturalPath() {
		if (this.initializedActionIndex == this.actionIndex) {
			return false;
		}

		long now = this.mob.getWorld().getTime();
		NormalPathProbeResult result = probeNormalPath(
				currentObjective(),
				!this.claimedPathProbePending,
				null,
				true);
		return switch (claimedPathDecision(result)) {
			case MUTATE -> {
				this.claimedPathProbePending = false;
				this.claimWaitExpiresAt = 0L;
				yield false;
			}
			case RETIRE_PLAN -> {
				retireForNaturalPath("claimed-natural-path");
				yield true;
			}
			case WAIT -> {
				this.claimedPathProbePending = true;
				if (this.claimWaitExpiresAt <= 0L) {
					this.claimWaitExpiresAt = now + ACTION_CLAIM_WAIT_TICKS;
					this.planExpiresAt = planExpiryForClaimWait(this.planExpiresAt, this.claimWaitExpiresAt);
				} else if (now > this.claimWaitExpiresAt) {
					yieldPlanForContention(now);
					this.lastDecision = "claimed-normal-path-starved";
					yield true;
				}

				// UNKNOWN means only that the shared probe allowance was saturated.
				// Retain and refresh the won claim, but never initialize or mutate
				// until a later non-forced probe confirms UNUSABLE.
				holdPositionForTerrainWait();
				this.lastDecision = "claimed-normal-path-budget";
				yield true;
			}
		};
	}

	private void holdPositionForTerrainWait() {
		this.mob.getNavigation().stop();
		Vec3d velocity = this.mob.getVelocity();
		this.mob.setVelocity(0.0D, velocity.y, 0.0D);
	}

	private void ensureActionInitialized(TerrainAction action, long now, int timeoutTicks, BlockState state) {
		if (this.initializedActionIndex == this.actionIndex) {
			return;
		}

		clearBreakProgress();
		this.initializedActionIndex = this.actionIndex;
		this.actionTicks = 0;
		this.requiredActionTicks = 0;
		this.expectedState = state;
		this.actionExpiresAt = now + Math.max(1, timeoutTicks);
		this.planExpiresAt = Math.max(this.planExpiresAt, this.actionExpiresAt);
		this.nextMoveAttemptAt = now;
		this.lastMoveProgressAt = now;
		this.lastMoveDistanceSquared = squaredDistanceToStand(action.standPos());
	}

	private void prepareWorldAction(BlockPos pos) {
		this.mob.getNavigation().stop();
		this.mob.getLookControl().lookAt(
				pos.getX() + 0.5D,
				pos.getY() + 0.5D,
				pos.getZ() + 0.5D,
				30.0F,
				30.0F);
	}

	private boolean openBlock(World world, BlockPos pos, BlockState state) {
		if (state.getBlock() instanceof DoorBlock door) {
			door.setOpen(this.mob, world, state, pos, true);
		} else if (!world.setBlockState(pos, state.with(Properties.OPEN, true), Block.NOTIFY_ALL)) {
			return false;
		}

		if (!isLoaded(pos)) {
			return false;
		}

		BlockState opened = world.getBlockState(pos);
		return opened.contains(Properties.OPEN) && opened.get(Properties.OPEN);
	}

	private void recordCommittedTerrainCell(BlockPos pos) {
		this.committedTerrainCells.add(pos.toImmutable());
		this.nextRetainedRouteRefreshAt = 0L;
		CrossedTerrainCoordinator.recordCommittedCell(this.mob, pos);
	}

	private void completeAction(boolean terrainAccessChanged) {
		clearBreakProgress();
		this.actionIndex++;
		resetActionState();
		AccessObjective objective = currentObjective();

		if (terrainAccessChanged && matchesPlanObjective(objective)) {
			NormalPathProbeResult normalPath = probeNormalPath(objective, true);
			if (!normalPathAllowsTerrainWork(normalPath, true)) {
				boolean nextActionModifiesWorld = this.plan == null
						|| this.actionIndex >= this.plan.actions().size()
						|| this.plan.actions().get(this.actionIndex).modifiesWorld();
				if (shouldRetainPostModificationHandoff(
						normalPath == NormalPathProbeResult.USABLE,
						nextActionModifiesWorld)) {
					this.postModificationHandoff = true;
					this.lastDecision = "post-modification-handoff";
					return;
				}
				retireForNaturalPath("completed-action-natural-path");
				return;
			}
		}

		if (this.plan == null || this.actionIndex >= this.plan.actions().size()) {
			finishCompletedPlan(objective, this.mob.getWorld().getTime());
		}
	}

	static boolean shouldRetainPostModificationHandoff(
			boolean naturalPathUsable,
			boolean nextActionModifiesWorld) {
		return naturalPathUsable && !nextActionModifiesWorld;
	}

	private boolean canResumePlan(AccessObjective objective) {
		return this.plan != null
				&& matchesPlanObjective(objective)
				&& this.actionIndex >= 0
				&& this.actionIndex < this.plan.actions().size()
				&& this.mob.getWorld().getTime() <= this.planExpiresAt
				&& objectiveDriftSquared(objective) <= maximumObjectiveDriftSquared(objective);
	}

	private NormalPathProbeResult probeNormalPath(AccessObjective objective, boolean force) {
		return probeNormalPath(objective, force, null);
	}

	private NormalPathProbeResult probeNormalPath(
			AccessObjective objective,
			boolean force,
			PathProgressSignature rejectedStalledPath) {
		return probeNormalPath(objective, force, rejectedStalledPath, false);
	}

	private NormalPathProbeResult probeNormalPath(
			AccessObjective objective,
			boolean force,
			PathProgressSignature rejectedStalledPath,
			boolean claimedWorldAction) {
		if (objective == null) {
			return NormalPathProbeResult.UNUSABLE;
		}

		long now = this.mob.getWorld().getTime();
		LivingEntity target = objective.target();
		boolean changedObjective = target != this.normalPathTarget
				|| objective.kind() != this.normalPathObjectiveKind
				|| !Objects.equals(objective.token(), this.normalPathObjectiveToken)
				|| target == null
						&& objective.kind() != ObjectiveKind.GROUP_REJOIN
						&& !objective.pos().equals(this.normalPathObjectivePos);

		if (changedObjective) {
			this.normalPathTarget = target;
			this.normalPathObjectivePos = objective.pos().toImmutable();
			this.normalPathObjectiveKind = objective.kind();
			this.normalPathObjectiveToken = objective.token();
			this.nextNormalPathCheckAt = 0L;
			this.lastNormalPathResult = NormalPathProbeResult.UNUSABLE;
		}

		NormalPathProbeResult cached = cachedNormalPathResult(
				force,
				now,
				this.nextNormalPathCheckAt,
				this.lastNormalPathResult);
		if (cached != null) {
			return cached;
		}

		this.nextNormalPathCheckAt = now + NORMAL_PATH_RECHECK_TICKS;
		this.normalPathObjectivePos = objective.pos().toImmutable();
		this.normalPathObjectiveKind = objective.kind();
		this.normalPathObjectiveToken = objective.token();
		Path currentPath = this.plan == null && rejectedStalledPath == null
				? this.mob.getNavigation().getCurrentPath()
				: null;
		if (isUsableLiveTargetPath(currentPath, target)) {
			this.lastNormalPathResult = NormalPathProbeResult.USABLE;
			return NormalPathProbeResult.USABLE;
		}
		if (target == null && isUsableObjectivePath(currentPath, objective)) {
			this.lastNormalPathResult = NormalPathProbeResult.USABLE;
			return NormalPathProbeResult.USABLE;
		}

		if (this.mob.getWorld() instanceof ServerWorld serverWorld
				&& !tryAcquireNormalPathProbeSlot(serverWorld, claimedWorldAction)) {
			// Saturation is neither success nor failure. New plans wait briefly, while
			// callers with an active verified route preserve and resume that route.
			this.nextNormalPathCheckAt = now + 1L + Math.floorMod(this.mob.getId(), 3);
			this.lastNormalPathResult = NormalPathProbeResult.UNKNOWN;
			return this.lastNormalPathResult;
		}

		// Vanilla short-circuits findPathTo back to the live currentPath whenever that path
		// is unfinished and aimed at the same target cell, so calling it directly returned
		// the very route this probe exists to second-guess. The probe helper hides the live
		// route for the call and restores the navigator afterwards, so this answer is both
		// genuinely recomputed and free of side effects on ordinary navigation.
		Path path = target == null
				? CrossedNaturalPathProbe.findFreshPathTo(this.mob, objective.pos(), 0)
				: CrossedNaturalPathProbe.findFreshPathTo(this.mob, target, 1);
		boolean endpointValidated = target == null
				? path != null
						&& path.reachesTarget()
						&& CrossedNavigationHelper.isTerrainSafePath(
								this.mob,
								path,
								PressureSettings.getTerrainMaxSafeDrop())
				: path != null
						&& CrossedNavigationHelper.isPathUsableForMelee(this.mob, path, target);
		boolean usable = endpointValidatedPathIsUsable(
				endpointValidated,
				repeatsStalledPath(path, rejectedStalledPath));
		if (usable && pathContainsForbiddenClosedEntry(path)) {
			usable = false;
		}
		// Retiring in favour of ordinary navigation must not also destroy the route that
		// justified retiring. Keep the verified path so stop() can hand it to the navigator
		// instead of clearing it.
		this.freshNaturalPath = usable ? path : null;
		// Only a genuinely recomputed complete-path answer counts toward breach
		// confirmation. A cached answer, or an UNKNOWN from a saturated probe budget,
		// is not evidence that ordinary navigation failed.
		this.firstFailedNaturalPathProbeAt = usable
				? -1L
				: this.firstFailedNaturalPathProbeAt < 0L ? now : this.firstFailedNaturalPathProbeAt;
		this.lastNormalPathResult = NormalPathProbeResult.fromUsable(usable);
		return this.lastNormalPathResult;
	}

	private void resetNormalPathProbe() {
		this.normalPathTarget = null;
		this.normalPathObjectivePos = null;
		this.normalPathObjectiveKind = null;
		this.normalPathObjectiveToken = null;
		this.nextNormalPathCheckAt = 0L;
		this.lastNormalPathResult = NormalPathProbeResult.UNUSABLE;
	}

	private boolean isUsableLiveTargetPath(Path path, LivingEntity target) {
		return path != null
				&& target != null
				&& CrossedNavigationHelper.isPathUsableForMelee(this.mob, path, target)
				&& !pathContainsForbiddenClosedEntry(path);
	}

	private boolean isUsableObjectivePath(Path path, AccessObjective objective) {
		if (path == null
				|| path.getEnd() == null
				|| objective == null
				|| objective.target() != null
				|| !path.reachesTarget()
				|| !CrossedNavigationHelper.isTerrainSafePath(
						this.mob,
						path,
						PressureSettings.getTerrainMaxSafeDrop())
				|| pathContainsForbiddenClosedEntry(path)) {
			return false;
		}

		return path.getEnd().getBlockPos().getSquaredDistance(objective.pos()) <= 4.0D;
	}

	private boolean pathContainsForbiddenClosedEntry(Path path) {
		if (path == null) {
			return false;
		}

		World world = this.mob.getWorld();
		int firstNode = Math.max(0, path.getCurrentNodeIndex());

		int lastNodeExclusive = Math.min(path.getLength(), firstNode + NORMAL_PATH_ENTRY_LOOKAHEAD_NODES);
		for (int index = firstNode; index < lastNodeExclusive; index++) {
			BlockPos feet = path.getNode(index).getBlockPos();

			for (BlockPos pos : new BlockPos[] {feet, feet.up()}) {
				if (!isLoaded(pos)) {
					return true;
				}

				BlockState state = world.getBlockState(pos);

				if (!CrossedBlockBreakHelper.isDoorOrTrapdoorLike(state) || isOpenEntrance(state)) {
					continue;
				}

				if (!CrossedWorldModificationPolicy.canOpen(world, pos, state, this.mob)
						|| !CrossedBlockBreakHelper.canCrossedOpen(
								state,
								this.mob.getArchetype(),
								this.mob.isHuntLeader())) {
					return true;
				}
			}
		}

		return false;
	}

	private boolean isAccessNeedConfirmed(AccessObjective objective, long now) {
		if (!sameTrackedObjective(
				objective,
				this.stallTarget,
				this.stallObjectivePos,
				this.stallObjectiveKind,
				this.stallObjectiveToken)) {
			resetStallProbe(objective);
			return false;
		}

		double objectiveDistanceSquared = squaredDistanceToCenter(objective.pos());
		Path currentPath = this.mob.getNavigation().getCurrentPath();
		boolean advancedAlongPath = currentPath != null
				&& currentPath == this.stallPath
				&& currentPath.getCurrentNodeIndex() > this.stallPathNodeIndex;

		Vec3d currentPos = this.mob.getPos();
		double physicalProgressSquared;
		boolean usefulPhysicalProgress;
		if (this.stallProgressPos == null) {
			physicalProgressSquared = 0.0D;
			usefulPhysicalProgress = false;
		} else {
			double dx = currentPos.x - this.stallProgressPos.x;
			double dz = currentPos.z - this.stallProgressPos.z;
			physicalProgressSquared = dx * dx + dz * dz;
			usefulPhysicalProgress = hasUsefulStallPhysicalProgress(
					this.stallProgressPos.x,
					this.stallProgressPos.z,
					currentPos.x,
					currentPos.z,
					objective.pos().getX() + 0.5D,
					objective.pos().getZ() + 0.5D);
		}
		boolean objectiveProgress = objectiveDistanceSquared + OBJECTIVE_PROGRESS_DELTA_SQUARED
				< this.stallBestObjectiveDistanceSquared;
		if (hasStallProgress(
				objectiveProgress,
				advancedAlongPath,
				usefulPhysicalProgress ? physicalProgressSquared : 0.0D)) {
			this.stallBestObjectiveDistanceSquared = Math.min(
					this.stallBestObjectiveDistanceSquared,
					objectiveDistanceSquared);
			this.stalledSince = now;
			rememberStallPath(currentPath);
			this.stallProgressPos = currentPos;
			return false;
		}

		rememberStallPath(currentPath);

		if (this.stalledSince < 0L) {
			this.stalledSince = now;
		}

		int required = this.mob.horizontalCollision || this.mob.getNavigation().isIdle()
				? IDLE_ACCESS_STALL_TICKS
				: ACCESS_STALL_TICKS;
		return now - this.stalledSince >= required;
	}

	private void resetStallProbe(AccessObjective objective) {
		this.firstFailedNaturalPathProbeAt = -1L;
		this.stallTarget = objective == null ? null : objective.target();
		this.stallObjectivePos = objective == null ? null : objective.pos().toImmutable();
		this.stallObjectiveKind = objective == null ? null : objective.kind();
		this.stallObjectiveToken = objective == null ? null : objective.token();
		this.stallBestObjectiveDistanceSquared = objective == null
				? Double.POSITIVE_INFINITY
				: squaredDistanceToCenter(objective.pos());
		rememberStallPath(this.mob.getNavigation().getCurrentPath());
		this.stallProgressPos = objective == null ? null : this.mob.getPos();
		this.stalledSince = objective == null ? -1L : this.mob.getWorld().getTime();
	}

	private void rememberStallPath(Path path) {
		this.stallPath = path;
		this.stallPathNodeIndex = path == null ? -1 : path.getCurrentNodeIndex();
	}

	/**
	 * Attack range and line of sight together still only prove that the target is
	 * visible and close. A pane, fence, or one-block slit satisfies both while no
	 * mob-sized body can cross it, so requiring a swept-body approach keeps a
	 * visible-but-sealed target from suppressing the terrain planner.
	 */
	private boolean isReadyForMelee(LivingEntity target) {
		return target != null
				&& this.mob.isInAttackRange(target)
				&& this.mob.getVisibilityCache().canSee(target)
				&& CrossedNavigationHelper.hasBodySizedApproach(this.mob, target);
	}

	private ActionType currentActionType() {
		return this.plan == null
				|| this.actionIndex < 0
				|| this.actionIndex >= this.plan.actions().size()
				? null
				: this.plan.actions().get(this.actionIndex).type();
	}

	/**
	 * A started WATER_EXIT holds the actor above its own source cell with vertical
	 * steering the executor applies every tick. Attack range measured from that
	 * lifted position is transient: handing the plan to combat drops the actor
	 * straight back into the pool and out of range, so the plan is rebuilt and the
	 * lift restarts, forever, without the action ever ageing into its own timeouts.
	 * Keep ownership until the exit lands or one of its bounded timeouts fires.
	 */
	static boolean holdsPlanThroughCombatReadiness(ActionType actionType, boolean actionInitialized) {
		return actionType == ActionType.WATER_EXIT && actionInitialized;
	}

	private boolean shouldDeferToRanged(LivingEntity target) {
		return target != null && this.mob.shouldUseRangedAttack(target);
	}

	private boolean isUrgentTerrainBreak() {
		return this.planTarget != null
				&& (this.mob.squaredDistanceTo(this.planTarget) <= 25.0D
						|| this.mob.getVisibilityCache().canSee(this.planTarget));
	}

	private boolean isValidTarget(LivingEntity target) {
		if (target == null
				|| !target.isAlive()
				|| target.isRemoved()
				|| target.getWorld() != this.mob.getWorld()) {
			return false;
		}

		return !(target instanceof PlayerEntity player) || (!player.isSpectator() && !player.isCreative());
	}

	private AccessObjective currentObjective() {
		LivingEntity target = this.mob.getTarget();

		if (target != null) {
			return isValidTarget(target)
					? new AccessObjective(
							ObjectiveKind.LIVE_TARGET,
							target.getUuid(),
							target,
							target.getBlockPos().toImmutable(),
							LIVE_TARGET_ARRIVAL_DISTANCE_SQUARED,
							1)
					: null;
		}

		AbstractCrossedEntity rejoinLeader = getDistantGroupLeader();
		if (rejoinLeader != null) {
			return new AccessObjective(
					ObjectiveKind.GROUP_REJOIN,
					rejoinLeader.getUuid(),
					null,
					rejoinLeader.getBlockPos().toImmutable(),
					GROUP_REJOIN_ARRIVAL_DISTANCE_SQUARED,
					4);
		}

		if (this.mob.hasActiveLastKnownTargetSearch() && this.mob.getLastKnownTargetPos() != null) {
			AccessObjective objective = new AccessObjective(
					ObjectiveKind.LAST_KNOWN,
					null,
					null,
					this.mob.getLastKnownTargetPos().toImmutable(),
					SEARCH_ARRIVAL_DISTANCE_SQUARED,
					4);
			return this.breakPhase == BreakPhase.SETTLING || !isWithinObjectiveArrival(objective)
					? objective
					: null;
		}

		if (this.mob.isTravelingToHuntingGoal() && this.mob.getHuntingPartyInvestigationTarget() != null) {
			UUID raidId = this.mob.getActiveRaidId();
			AccessObjective objective = new AccessObjective(
					raidId == null ? ObjectiveKind.HUNT : ObjectiveKind.RAID,
					raidId == null ? this.mob.getHuntingPartyId() : raidId,
					null,
					this.mob.getHuntingPartyInvestigationTarget().toImmutable(),
					HUNT_ARRIVAL_DISTANCE_SQUARED,
					5);
			return this.breakPhase == BreakPhase.SETTLING || !isWithinObjectiveArrival(objective)
					? objective
					: null;
		}

		if (this.mob.hasActiveVillageWarningInvestigation() && this.mob.getVillageWarningInvestigationTarget() != null) {
			AccessObjective objective = new AccessObjective(
					ObjectiveKind.VILLAGE_WARNING,
					null,
					null,
					this.mob.getVillageWarningInvestigationTarget().toImmutable(),
					SEARCH_ARRIVAL_DISTANCE_SQUARED,
					4);
			return this.breakPhase == BreakPhase.SETTLING || !isWithinObjectiveArrival(objective)
					? objective
					: null;
		}

		return null;
	}

	private AbstractCrossedEntity getDistantGroupLeader() {
		if (this.mob.hasBrokenCohesion()) {
			return null;
		}

		boolean activeOperation = this.mob.getActiveRaidId() != null || this.mob.getHuntingPartyId() != null;
		AbstractCrossedEntity leader = activeOperation
				? this.mob.getHuntingPartyLeader()
				: this.mob.getCrewLeader();
		if (leader == null || !leader.isAlive() || leader.getWorld() != this.mob.getWorld()) {
			leader = activeOperation
					? this.mob.getCrewLeader()
					: this.mob.getHuntingPartyLeader();
		}

		return leader != null
				&& leader != this.mob
				&& leader.isAlive()
				&& leader.getWorld() == this.mob.getWorld()
				&& this.mob.squaredDistanceTo(leader) > GROUP_REJOIN_TRIGGER_DISTANCE_SQUARED
				? leader
				: null;
	}

	private boolean matchesPlanObjective(AccessObjective objective) {
		if (objective == null
				|| this.planObjectiveSource == null) {
			return false;
		}

		boolean objectiveMatches;
		if (this.planTarget != null) {
			objectiveMatches = objective.kind() == ObjectiveKind.LIVE_TARGET
					&& objective.target() == this.planTarget
					&& Objects.equals(objective.token(), this.planObjectiveToken)
					&& isValidTarget(this.planTarget);
		} else {
			objectiveMatches = objective.target() == null
					&& objective.kind() == this.planObjectiveKind
					&& Objects.equals(objective.token(), this.planObjectiveToken);
		}

		return reversibleWaterExitContextMatches(
				this.planDimension != null
						&& this.planDimension.equals(this.mob.getWorld().getRegistryKey()),
				objectiveMatches);
	}

	static boolean reversibleWaterExitContextMatches(boolean sameDimension, boolean sameObjective) {
		return sameDimension && sameObjective;
	}

	private static boolean sameTrackedObjective(
			AccessObjective objective,
			LivingEntity trackedTarget,
			BlockPos trackedPos,
			ObjectiveKind trackedKind,
			UUID trackedToken) {
		if (objective == null) {
			return trackedTarget == null && trackedPos == null && trackedKind == null;
		}

		if (objective.kind() != trackedKind || !Objects.equals(objective.token(), trackedToken)) {
			return false;
		}

		if (objective.kind() == ObjectiveKind.GROUP_REJOIN) {
			return true;
		}

		if (objective.target() != null || trackedTarget != null) {
			return objective.target() == trackedTarget;
		}

		return objective.pos().equals(trackedPos);
	}

	private boolean isLiveStandSafe(BlockPos feet) {
		return isLiveStandStaticallySafe(feet)
				&& isFutureBodyClear(feet, getStandY(feet));
	}

	private boolean isLiveWaterWaypointSafe(BlockPos feet) {
		World world = this.mob.getWorld();
		if (!isLoaded(feet)
				|| !world.getFluidState(feet).isIn(FluidTags.WATER)
				|| world.getFluidState(feet).isIn(FluidTags.LAVA)) {
			return false;
		}
		BlockPos below = feet.down();
		if (!isLoaded(below)
				|| world.getBlockState(feet).isOf(Blocks.BUBBLE_COLUMN)
				|| world.getBlockState(below).isOf(Blocks.MAGMA_BLOCK)
				|| CrossedTerrainGeometry.isHazardous(world.getBlockState(below))) {
			return false;
		}

		double centerX = feet.getX() + 0.5D;
		double centerZ = feet.getZ() + 0.5D;
		double halfWidth = Math.max(0.1D, this.mob.getWidth() * 0.5D - 0.001D);
		double height = Math.max(1.0D, this.mob.getHeight() - 0.002D);
		Box body = new Box(
				centerX - halfWidth,
				feet.getY() + 0.001D,
				centerZ - halfWidth,
				centerX + halfWidth,
				feet.getY() + height,
				centerZ + halfWidth);
		return isLiveWaterSweepSafe(body);
	}

	private boolean isLiveWaterTransitionSafe(
			BlockPos source,
			BlockPos destination,
			boolean dryShore) {
		if (source == null || destination == null || !isLiveWaterWaypointSafe(source)) {
			return false;
		}

		int dx = Math.abs(source.getX() - destination.getX());
		int dy = Math.abs(source.getY() - destination.getY());
		int dz = Math.abs(source.getZ() - destination.getZ());
		boolean adjacent = dryShore
				? dx + dz == 1 && dy <= 2
				: dx + dy + dz == 1;
		if (!adjacent) {
			return false;
		}

		double destinationY = dryShore ? getStandY(destination) : destination.getY();
		double halfWidth = Math.max(0.1D, this.mob.getWidth() * 0.5D - 0.001D);
		double height = Math.max(1.0D, this.mob.getHeight() - 0.002D);
		if (!dryShore && source.getY() != destination.getY()) {
			return isLiveWaterSweepSafe(verticalWaterSweep(
					source,
					source.getY(),
					destinationY,
					halfWidth,
					height));
		}
		if (!dryShore || Math.abs(destinationY - source.getY()) < 1.0E-6D) {
			return isLiveWaterSweepSafe(horizontalWaterSweep(
					source,
					destination,
					destinationY,
					halfWidth,
					height));
		}
		if (destinationY > source.getY()) {
			return isLiveWaterSweepSafe(verticalWaterSweep(
					source,
					source.getY(),
					destinationY,
					halfWidth,
					height))
					&& isLiveWaterSweepSafe(horizontalWaterSweep(
							source,
							destination,
							destinationY,
							halfWidth,
							height));
		}
		return isLiveWaterSweepSafe(horizontalWaterSweep(
				source,
				destination,
				source.getY(),
				halfWidth,
				height))
				&& isLiveWaterSweepSafe(verticalWaterSweep(
						destination,
						destinationY,
						source.getY(),
						halfWidth,
						height));
	}

	private static Box horizontalWaterSweep(
			BlockPos source,
			BlockPos destination,
			double y,
			double halfWidth,
			double height) {
		double sourceX = source.getX() + 0.5D;
		double sourceZ = source.getZ() + 0.5D;
		double destinationX = destination.getX() + 0.5D;
		double destinationZ = destination.getZ() + 0.5D;
		return new Box(
				Math.min(sourceX, destinationX) - halfWidth,
				y + 0.001D,
				Math.min(sourceZ, destinationZ) - halfWidth,
				Math.max(sourceX, destinationX) + halfWidth,
				y + height,
				Math.max(sourceZ, destinationZ) + halfWidth);
	}

	private static Box verticalWaterSweep(
			BlockPos column,
			double lowY,
			double highY,
			double halfWidth,
			double height) {
		double centerX = column.getX() + 0.5D;
		double centerZ = column.getZ() + 0.5D;
		return new Box(
				centerX - halfWidth,
				Math.min(lowY, highY) + 0.001D,
				centerZ - halfWidth,
				centerX + halfWidth,
				Math.max(lowY, highY) + height,
				centerZ + halfWidth);
	}

	private boolean isLiveWaterSweepSafe(Box body) {
		World world = this.mob.getWorld();
		BlockPos minimum = BlockPos.ofFloored(body.minX, body.minY, body.minZ);
		BlockPos maximum = BlockPos.ofFloored(
				body.maxX - 0.0001D,
				body.maxY - 0.0001D,
				body.maxZ - 0.0001D);
		for (BlockPos pos : BlockPos.iterate(minimum, maximum)) {
			if (!isLoaded(pos)) {
				return false;
			}

			BlockState state = world.getBlockState(pos);
			if (!state.getFluidState().isEmpty() && !state.getFluidState().isIn(FluidTags.WATER)) {
				return false;
			}
			if (state.isOf(Blocks.BUBBLE_COLUMN)
					|| CrossedTerrainGeometry.isHazardous(state) && !state.isOf(Blocks.WATER)) {
				return false;
			}
			for (Box local : state.getCollisionShape(world, pos).getBoundingBoxes()) {
				if (body.intersects(local.offset(pos))) {
					return false;
				}
			}
		}

		return true;
	}

	private boolean isLiveActualWaterSteeringSweepSafe(double targetX, double targetY, double targetZ) {
		double halfWidth = Math.max(0.1D, this.mob.getWidth() * 0.5D - 0.001D);
		double height = Math.max(1.0D, this.mob.getHeight() - 0.002D);
		Box sweep = new Box(
				Math.min(this.mob.getX(), targetX) - halfWidth,
				Math.min(this.mob.getY(), targetY) + 0.001D,
				Math.min(this.mob.getZ(), targetZ) - halfWidth,
				Math.max(this.mob.getX(), targetX) + halfWidth,
				Math.max(this.mob.getY(), targetY) + height,
				Math.max(this.mob.getZ(), targetZ) + halfWidth);
		return isLiveWaterSweepSafe(sweep);
	}

	private boolean isLiveStandStaticallySafe(BlockPos feet) {
		if (!isLoaded(feet) || !isLoaded(feet.up()) || !isLoaded(feet.down())) {
			return false;
		}

		World world = this.mob.getWorld();
		BlockState feetState = world.getBlockState(feet);
		BlockState headState = world.getBlockState(feet.up());
		BlockState floorState = world.getBlockState(feet.down());
		double standY = getStandY(feet);
		return isOpenOrPassable(feetState, feet)
				&& isOpenOrPassable(headState, feet.up())
				&& feetState.getFluidState().isEmpty()
				&& headState.getFluidState().isEmpty()
				&& isSafeSupportFluid(floorState)
				&& isStableSupport(floorState, feet.down())
				&& !CrossedTerrainGeometry.isHazardous(feetState)
				&& !CrossedTerrainGeometry.isHazardous(headState)
				&& !CrossedTerrainGeometry.isHazardous(floorState)
				&& Double.isFinite(standY);
	}

	static boolean isValidOpenDropGeometry(
			BlockPos source,
			BlockPos hatch,
			BlockPos landing,
			int maximumSafeDrop) {
		if (source == null || hatch == null || landing == null || maximumSafeDrop < 1) {
			return false;
		}

		BlockPos entry = hatch.up();
		int drop = entry.getY() - landing.getY();
		int horizontalApproach = Math.abs(source.getX() - entry.getX())
				+ Math.abs(source.getZ() - entry.getZ());
		return source.getY() == entry.getY()
				&& horizontalApproach <= 1
				&& entry.getX() == landing.getX()
				&& entry.getZ() == landing.getZ()
				&& drop >= 1
				&& drop <= maximumSafeDrop;
	}

	static boolean isValidDropDownGeometry(
			BlockPos source,
			BlockPos entry,
			BlockPos landing,
			int maximumSafeDrop) {
		if (source == null || entry == null || landing == null || maximumSafeDrop < 2) {
			return false;
		}

		int horizontalApproach = Math.abs(source.getX() - entry.getX())
				+ Math.abs(source.getZ() - entry.getZ());
		int drop = source.getY() - landing.getY();
		return source.getY() == entry.getY()
				&& horizontalApproach == 1
				&& entry.getX() == landing.getX()
				&& entry.getZ() == landing.getZ()
				&& drop >= 2
				&& drop <= maximumSafeDrop;
	}

	static boolean isDropHeightWithinLimit(
			double sourceStandY,
			double landingStandY,
			int maximumSafeDrop) {
		return Double.isFinite(sourceStandY)
				&& Double.isFinite(landingStandY)
				&& maximumSafeDrop >= 2
				&& landingStandY < sourceStandY
				&& sourceStandY - landingStandY <= maximumSafeDrop + 1.0E-6D;
	}

	private DropDownEnvelope captureDropDownEnvelope(TerrainAction action) {
		if (action == null
				|| !isValidDropDownGeometry(
					action.sourcePos(),
					action.blockPos(),
					action.standPos(),
					PressureSettings.getTerrainMaxSafeDrop())) {
			return null;
		}

		BlockPos source = action.sourcePos();
		BlockPos entry = action.blockPos();
		BlockPos landing = action.standPos();
		if (!isLoaded(source)
				|| !isLoaded(source.up())
				|| !isLoaded(entry)
				|| !isLoaded(entry.down())
				|| !isLoaded(landing)
				|| !isLoaded(landing.up())
				|| !isLoaded(landing.down())) {
			return null;
		}

		World world = this.mob.getWorld();
		BlockState landingFloor = world.getBlockState(landing.down());
		if (world.getBlockState(entry.down()).getBlock() instanceof TrapdoorBlock
				|| CrossedTerrainGeometry.bouncesOnLanding(landingFloor)
				|| !isLiveStandStaticallySafe(source)
				|| !isLiveStandStaticallySafe(landing)) {
			return null;
		}
		double sourceStandY = CrossedTerrainGeometry.findStandY(world, source, this.mob.getWidth());
		double landingStandY = CrossedTerrainGeometry.findStandY(world, landing, this.mob.getWidth());
		if (!isDropHeightWithinLimit(
				sourceStandY,
				landingStandY,
				PressureSettings.getTerrainMaxSafeDrop())) {
			return null;
		}

		double halfWidth = Math.max(0.1D, this.mob.getWidth() * 0.5D - 0.001D);
		double height = Math.max(1.0D, this.mob.getHeight() - 0.002D);
		double sourceCenterX = source.getX() + 0.5D;
		double sourceCenterZ = source.getZ() + 0.5D;
		double entryCenterX = entry.getX() + 0.5D;
		double entryCenterZ = entry.getZ() + 0.5D;
		Box approach = new Box(
				Math.min(sourceCenterX, entryCenterX) - halfWidth,
				sourceStandY + 0.001D,
				Math.min(sourceCenterZ, entryCenterZ) - halfWidth,
				Math.max(sourceCenterX, entryCenterX) + halfWidth,
				sourceStandY + height,
				Math.max(sourceCenterZ, entryCenterZ) + halfWidth);
		Box chute = new Box(
				entryCenterX - halfWidth,
				landingStandY + 0.001D,
				entryCenterZ - halfWidth,
				entryCenterX + halfWidth,
				sourceStandY + height,
				entryCenterZ + halfWidth);
		Box landingBody = new Box(
				entryCenterX - halfWidth,
				landingStandY + 0.001D,
				entryCenterZ - halfWidth,
				entryCenterX + halfWidth,
				landingStandY + height,
				entryCenterZ + halfWidth);
		if (!isDropCollisionSweepClear(approach) || !isDropCollisionSweepClear(chute)) {
			return null;
		}

		return new DropDownEnvelope(sourceStandY, landingStandY, approach, chute, landingBody);
	}

	private boolean isDropCollisionSweepClear(Box sweep) {
		World world = this.mob.getWorld();
		BlockPos minimum = BlockPos.ofFloored(sweep.minX, sweep.minY, sweep.minZ);
		BlockPos maximum = BlockPos.ofFloored(
				sweep.maxX - 0.0001D,
				sweep.maxY - 0.0001D,
				sweep.maxZ - 0.0001D);
		for (BlockPos pos : BlockPos.iterate(minimum, maximum)) {
			if (!isLoaded(pos)) {
				return false;
			}

			BlockState state = world.getBlockState(pos);
			if (!state.getFluidState().isEmpty()
					|| CrossedTerrainGeometry.isHazardous(state)
					|| CrossedTerrainGeometry.altersUncontrolledFall(state)) {
				return false;
			}
			for (Box local : state.getCollisionShape(world, pos).getBoundingBoxes()) {
				if (sweep.intersects(local.offset(pos))) {
					return false;
				}
			}
		}
		return true;
	}

	private boolean dropDownFallHasStarted(TerrainAction action) {
		return Double.isFinite(this.dropDownSourceStandY)
				&& squaredHorizontalDistanceToCenter(action.blockPos()) <= DROP_DOWN_CENTER_DISTANCE_SQUARED
				&& (!this.mob.isOnGround()
						|| this.mob.getY() < this.dropDownSourceStandY - 0.05D);
	}

	private boolean hasLandedAtDropDown(TerrainAction action) {
		return Double.isFinite(this.dropDownLandingStandY)
				&& this.mob.isOnGround()
				&& Math.abs(this.mob.getY() - this.dropDownLandingStandY) <= 0.08D
				&& squaredHorizontalDistanceToCenter(action.standPos()) <= 0.49D;
	}

	private boolean isCommittedOpenDropFall() {
		return this.plan != null
				&& this.actionIndex >= 0
				&& this.actionIndex < this.plan.actions().size()
				&& this.initializedActionIndex == this.actionIndex
				&& this.plan.actions().get(this.actionIndex).type() == ActionType.OPEN_AND_DROP
				&& this.openDropPhase == OpenDropPhase.FALLING;
	}

	private boolean isCommittedDropDownFall() {
		return this.plan != null
				&& this.actionIndex >= 0
				&& this.actionIndex < this.plan.actions().size()
				&& this.initializedActionIndex == this.actionIndex
				&& this.plan.actions().get(this.actionIndex).type() == ActionType.DROP_DOWN
				&& this.dropDownPhase == DropDownPhase.FALLING;
	}

	private boolean isCommittedTerrainFall() {
		return isCommittedOpenDropFall() || isCommittedDropDownFall();
	}

	private boolean resumeCommittedTerrainFall(long now) {
		if (!isCommittedTerrainFall()
				&& this.plan != null
				&& this.actionIndex >= 0
				&& this.actionIndex < this.plan.actions().size()
				&& this.initializedActionIndex == this.actionIndex
				&& this.plan.actions().get(this.actionIndex).type() == ActionType.DROP_DOWN
				&& this.dropDownPhase == DropDownPhase.APPROACHING
				&& dropDownFallHasStarted(this.plan.actions().get(this.actionIndex))) {
			// Physics may carry the actor across the lip between scheduled goal ticks.
			// Promote that irreversible state before stop()/canStart() can hand MOVE to
			// another goal; from this point only gravity controls the descent.
			beginDropDownFall(this.plan.actions().get(this.actionIndex), now);
		}
		if (!isCommittedTerrainFall()) {
			return false;
		}
		if (this.committedFallDimension != null
				&& !this.committedFallDimension.equals(this.mob.getWorld().getRegistryKey())) {
			invalidatePlan(ActionInvalidation.TRANSIENT_WORLD_STATE, now);
			return false;
		}
		this.planExpiresAt = Math.max(this.planExpiresAt, this.actionExpiresAt);
		return true;
	}

	private boolean isGravitySettling() {
		return this.plan != null
				&& this.actionIndex >= 0
				&& this.actionIndex < this.plan.actions().size()
				&& this.initializedActionIndex == this.actionIndex
				&& this.plan.actions().get(this.actionIndex).type() == ActionType.BREAK
				&& this.breakPhase == BreakPhase.SETTLING
				&& this.gravityEnvelope != null;
	}

	private boolean hasLandedAtOpenDrop(TerrainAction action) {
		double standY = getStandY(action.standPos());
		return this.mob.isOnGround()
				&& Math.abs(this.mob.getY() - standY) <= 0.08D
				&& squaredHorizontalDistanceToCenter(action.standPos()) <= 0.49D;
	}

	private boolean isNearOpenDropEntry(TerrainAction action) {
		BlockPos entry = action.blockPos().up();
		return Math.abs(this.mob.getY() - entry.getY()) <= 1.5D
				&& squaredHorizontalDistanceToCenter(entry) <= 2.25D;
	}

	private boolean openDropFallHasStarted(TerrainAction action) {
		return squaredHorizontalDistanceToCenter(action.blockPos().up()) <= OPEN_DROP_CENTER_DISTANCE_SQUARED
				&& (!this.mob.isOnGround() || this.mob.getY() < action.blockPos().getY() + 0.9D);
	}

	private boolean isCenteredForOpenDrop(TerrainAction action) {
		return squaredHorizontalDistanceToCenter(action.blockPos().up()) <= OPEN_DROP_CENTER_DISTANCE_SQUARED;
	}

	private void steerToOpenDropCenter(TerrainAction action, boolean supported) {
		BlockPos source = action.blockPos().up();
		this.mob.getNavigation().stop();
		this.mob.getMoveControl().moveTo(
				source.getX() + 0.5D,
				supported ? getStandY(source) : this.mob.getY(),
				source.getZ() + 0.5D,
				0.8D);
		this.mob.getLookControl().lookAt(
				action.blockPos().getX() + 0.5D,
				action.blockPos().getY() + 0.5D,
				action.blockPos().getZ() + 0.5D,
				30.0F,
				30.0F);
	}

	private boolean isOpenDropEnvelopeSafe(
			TerrainAction action,
			BlockState hatchState,
			boolean checkEntities) {
		return isOpenDropEnvelopeSafe(action, hatchState, checkEntities, false);
	}

	private boolean isOpenDropEnvelopeSafe(
			TerrainAction action,
			BlockState hatchState,
			boolean checkEntities,
			boolean committedFall) {
		if (!isValidOpenDropGeometry(
				action.sourcePos(),
				action.blockPos(),
				action.standPos(),
				PressureSettings.getTerrainMaxSafeDrop())
				|| !committedFall && (!(hatchState.getBlock() instanceof TrapdoorBlock)
						|| !hatchState.contains(TrapdoorBlock.OPEN))) {
			return false;
		}

		World world = this.mob.getWorld();
		BlockPos landing = action.standPos();
		if (!isLoaded(landing) || !isLoaded(landing.down())) {
			return false;
		}

		BlockState landingFloor = world.getBlockState(landing.down());
		double landingY = CrossedTerrainGeometry.findStandY(world, landing, this.mob.getWidth());
		if (!Double.isFinite(landingY)
				|| !isStableSupport(landingFloor, landing.down())
				|| !isSafeSupportFluid(landingFloor)
				|| CrossedTerrainGeometry.isHazardous(landingFloor)
				|| CrossedTerrainGeometry.bouncesOnLanding(landingFloor)) {
			return false;
		}

		BlockPos entry = action.blockPos().up();
		double sourceY = committedFall || hatchState.get(TrapdoorBlock.OPEN)
				? entry.getY()
				: CrossedTerrainGeometry.findStandY(world, entry, this.mob.getWidth());
		if (!Double.isFinite(sourceY) || landingY >= sourceY) {
			return false;
		}

		double centerX = entry.getX() + 0.5D;
		double centerZ = entry.getZ() + 0.5D;
		double halfWidth = Math.max(0.1D, this.mob.getWidth() * 0.5D - 0.001D);
		double height = Math.max(1.0D, this.mob.getHeight() - 0.002D);
		Box sweep = new Box(
				centerX - halfWidth,
				landingY + 0.001D,
				centerZ - halfWidth,
				centerX + halfWidth,
				sourceY + height,
				centerZ + halfWidth);
		Box landingBody = new Box(
				centerX - halfWidth,
				landingY + 0.001D,
				centerZ - halfWidth,
				centerX + halfWidth,
				landingY + height,
				centerZ + halfWidth);
		BlockPos minimum = BlockPos.ofFloored(sweep.minX, sweep.minY, sweep.minZ);
		BlockPos maximum = BlockPos.ofFloored(
				sweep.maxX - 0.0001D,
				sweep.maxY - 0.0001D,
				sweep.maxZ - 0.0001D);
		for (BlockPos pos : BlockPos.iterate(minimum, maximum)) {
			if (!isLoaded(pos)) {
				return false;
			}

			BlockState state = pos.equals(action.blockPos())
					? committedFall
							? Blocks.AIR.getDefaultState()
							: hatchState.with(TrapdoorBlock.OPEN, true)
					: world.getBlockState(pos);
			if (!state.getFluidState().isEmpty()
					|| CrossedTerrainGeometry.isHazardous(state)
					|| CrossedTerrainGeometry.altersUncontrolledFall(state)) {
				return false;
			}
			for (Box local : state.getCollisionShape(world, pos).getBoundingBoxes()) {
				if (sweep.intersects(local.offset(pos))) {
					return false;
				}
			}
		}

		return !checkEntities || world.getOtherEntities(
				this.mob,
				sweep,
				entity -> isHardDropChuteObstacle(entity, landingBody)).isEmpty();
	}

	private boolean isStableSupport(BlockState state, BlockPos pos) {
		return !state.isAir()
				&& isSafeSupportFluid(state)
				&& !CrossedTerrainGeometry.isHazardous(state)
				&& CrossedTerrainGeometry.hasUsableSupport(
						this.mob.getWorld(),
						pos,
						this.mob.getWidth());
	}

	private static boolean isSafeSupportFluid(BlockState state) {
		return state.getFluidState().isEmpty() || state.getFluidState().isIn(FluidTags.WATER);
	}

	private double getStandY(BlockPos feet) {
		if (!isLoaded(feet.down())) {
			return feet.getY();
		}

		double y = CrossedTerrainGeometry.findStandY(this.mob.getWorld(), feet, this.mob.getWidth());
		return Double.isFinite(y)
				&& y >= feet.getY() - 1.001D
				&& y <= feet.getY() + 0.001D
				? y
				: feet.getY();
	}

	private boolean isFutureBodyClear(BlockPos feet, double standY) {
		double centerX = feet.getX() + 0.5D;
		double centerZ = feet.getZ() + 0.5D;
		double halfWidth = Math.max(0.1D, this.mob.getWidth() * 0.5D - 0.001D);
		double height = Math.max(1.0D, this.mob.getHeight() - 0.002D);
		Box body = new Box(
				centerX - halfWidth,
				standY + 0.001D,
				centerZ - halfWidth,
				centerX + halfWidth,
				standY + height,
				centerZ + halfWidth);
		return this.mob.getWorld().isBlockSpaceEmpty(this.mob, body);
	}

	private boolean isOpenOrPassable(BlockState state, BlockPos pos) {
		return state.isAir()
				|| state.getCollisionShape(this.mob.getWorld(), pos).isEmpty()
				|| state.canPathfindThrough(NavigationType.LAND);
	}

	private static boolean isOpenEntrance(BlockState state) {
		return CrossedBlockBreakHelper.isOpenEntrance(state);
	}

	private boolean isLoaded(BlockPos pos) {
		return this.mob.getWorld() instanceof ServerWorld serverWorld
				&& serverWorld.isChunkLoaded(new ChunkPos(pos).toLong())
				&& this.mob.getWorld().isInBuildLimit(pos)
				&& this.mob.getWorld().getWorldBorder().contains(pos);
	}

	private boolean isCurrentWaterExitAction() {
		return this.plan != null
				&& this.actionIndex >= 0
				&& this.actionIndex < this.plan.actions().size()
				&& this.plan.actions().get(this.actionIndex).type() == ActionType.WATER_EXIT;
	}

	private boolean isWaterAtCurrentFeet() {
		BlockPos feet = this.mob.getBlockPos();
		if (isLoaded(feet)
				&& this.mob.getWorld().getFluidState(feet).isIn(FluidTags.WATER)
				&& !this.mob.getWorld().getFluidState(feet).isIn(FluidTags.LAVA)) {
			return true;
		}

		// Surface buoyancy commonly places the floored entity feet in the air cell
		// immediately above the authoritative water cell. Keep WATER_EXIT in control
		// during that narrow band without treating an entity falling high above water
		// as already swimming.
		BlockPos below = feet.down();
		return this.mob.getY() <= feet.getY() + 0.35D
				&& isLoaded(below)
				&& this.mob.getWorld().getFluidState(below).isIn(FluidTags.WATER)
				&& !this.mob.getWorld().getFluidState(below).isIn(FluidTags.LAVA);
	}

	private boolean isAtStand(BlockPos stand) {
		double standY = getStandY(stand);
		// A MOVE hands the reached cell to the following action. Use the same
		// planner/executor tolerance as that handoff; Minecraft's navigator can
		// legitimately finish a node outside the old, tighter 0.70-block radius.
		// Keeping two arrival contracts left actors in an idle MOVE forever even
		// though the next action already considered the source valid.
		return CrossedTerrainGeometry.isWithinActionSourceTolerance(
				this.mob.getX(),
				this.mob.getY(),
				this.mob.getZ(),
				stand,
				standY);
	}

	private boolean isAtWaterExitWaypoint(BlockPos waypoint, boolean dryShore) {
		if (dryShore) {
			double standY = getStandY(waypoint);
			return waterShoreVerticallyReached(
					waypoint.getY(),
					standY,
					this.mob.getBlockPos().getY(),
					this.mob.getY())
					&& squaredHorizontalDistanceToCenter(waypoint) <= 0.36D;
		}
		return isWaterWaypointReached(
				waypoint.getY(),
				this.mob.getBlockPos().getY(),
				this.mob.getY(),
				squaredHorizontalDistanceToCenter(waypoint));
	}

	static boolean isWaterWaypointReached(
			int plannedWaterY,
			int actorBlockY,
			double actorY,
			double horizontalDistanceSquared) {
		// Finish close enough to the waypoint center that the actor is already inside
		// the following segment's swept corridor. The old 0.60-block radius could
		// complete at x=1002.016, just outside a next corridor beginning at x=1002.05,
		// creating a deterministic replan loop at every surface-water handoff.
		return Double.isFinite(horizontalDistanceSquared)
				&& horizontalDistanceSquared <= WATER_EXIT_ARRIVAL_DISTANCE_SQUARED
				&& isWithinWaterWaypointHeight(plannedWaterY, actorBlockY, actorY);
	}

	static boolean isWithinWaterWaypointHeight(
			int plannedWaterY,
			int actorBlockY,
			double actorY) {
		// A swimmer's feet rise about one block above a source cell at the surface.
		// Requiring the floored entity coordinate to equal the fluid cell caused every
		// surface segment to invalidate and replan after ordinary buoyancy lifted it.
		return (actorBlockY == plannedWaterY || actorBlockY == plannedWaterY + 1)
				&& actorY >= plannedWaterY - 0.25D
				&& actorY <= plannedWaterY + 1.35D;
	}

	static boolean waterShoreVerticallyReached(
			int plannedFeetY,
			double standY,
			int actorBlockY,
			double actorY) {
		return Double.isFinite(standY)
				&& Math.abs(actorY - standY) <= 0.2D
				&& (standY < plannedFeetY - 0.001D || actorBlockY == plannedFeetY);
	}

	private boolean isAtWaterActionSource(TerrainAction action) {
		BlockPos source = action.sourcePos();
		return isWithinWaterWaypointHeight(
				source.getY(),
				this.mob.getBlockPos().getY(),
				this.mob.getY())
				&& squaredHorizontalDistanceToCenter(source) <= 0.81D;
	}

	private boolean isWithinWorkReach(BlockPos pos) {
		return squaredDistanceToCenter(pos) <= MAX_WORK_DISTANCE_SQUARED;
	}

	private boolean isAtActionSource(TerrainAction action) {
		BlockPos source = action.sourcePos();
		return CrossedTerrainGeometry.isWithinActionSourceTolerance(
				this.mob.getX(),
				this.mob.getY(),
				this.mob.getZ(),
				source,
				getStandY(source));
	}

	private double squaredDistanceToStand(BlockPos pos) {
		return this.mob.squaredDistanceTo(pos.getX() + 0.5D, getStandY(pos), pos.getZ() + 0.5D);
	}

	private double squaredDistanceToWaterWaypoint(BlockPos pos, double waypointY) {
		return this.mob.squaredDistanceTo(pos.getX() + 0.5D, waypointY, pos.getZ() + 0.5D);
	}

	private double squaredDistanceToCenter(BlockPos pos) {
		return this.mob.squaredDistanceTo(pos.getX() + 0.5D, pos.getY() + 0.5D, pos.getZ() + 0.5D);
	}

	private double squaredHorizontalDistanceToCenter(BlockPos pos) {
		double dx = pos.getX() + 0.5D - this.mob.getX();
		double dz = pos.getZ() + 0.5D - this.mob.getZ();
		return dx * dx + dz * dz;
	}

	private double objectiveDriftSquared(AccessObjective objective) {
		return this.plan == null || objective == null
				? Double.MAX_VALUE
				: this.plan.objective().getSquaredDistance(objective.pos());
	}

	private boolean currentActionRequiresLiveTargetReplan(AccessObjective objective) {
		if (this.plan == null || this.actionIndex < 0 || this.actionIndex >= this.plan.actions().size()) {
			return false;
		}

		return liveTargetMutationDriftRequiresReplan(
				objective != null && objective.kind() == ObjectiveKind.LIVE_TARGET,
				this.plan.actions().get(this.actionIndex).type(),
				this.initializedActionIndex == this.actionIndex,
				objectiveDriftSquared(objective));
	}

	static boolean liveTargetMutationDriftRequiresReplan(
			boolean liveTarget,
			ActionType actionType,
			boolean initialized,
			double driftSquared) {
		if (!liveTarget
				|| actionType == null
				|| actionType == ActionType.MOVE
				|| actionType == ActionType.WATER_EXIT
				|| actionType == ActionType.DROP_DOWN
				|| driftSquared <= MAX_UNCOMMITTED_LIVE_MUTATION_DRIFT_SQUARED) {
			return false;
		}

		if (!initialized) {
			return true;
		}

		// BREAK and OPEN continuously validate one exact block state. A claimed
		// bridge/step/pillar edge is also allowed to finish its short windup while the
		// same target keeps moving on the far side of the obstacle; the route-level
		// drift guard still cancels it after six blocks, so a retreating target cannot
		// drag construction indefinitely through stale space.
		return switch (actionType) {
			case BREAK, OPEN, OPEN_AND_DROP -> false;
			case PLACE_BRIDGE, PLACE_STEP, PILLAR_UP -> driftSquared > MAX_LIVE_TARGET_DRIFT_SQUARED;
			default -> true;
		};
	}

	private boolean canFinishCommittedWorldAction(AccessObjective objective) {
		if (objective == null
				|| objective.kind() != ObjectiveKind.LIVE_TARGET
				|| objective.target() == null
				|| this.plan == null
				|| this.actionIndex < 0
				|| this.actionIndex >= this.plan.actions().size()
				|| this.initializedActionIndex != this.actionIndex) {
			return false;
		}

		TerrainAction action = this.plan.actions().get(this.actionIndex);
		if (action.type() == ActionType.OPEN_AND_DROP && this.openDropPhase == OpenDropPhase.FALLING
				|| action.type() == ActionType.DROP_DOWN && this.dropDownPhase == DropDownPhase.FALLING) {
			return true;
		}
		if (action.type() != ActionType.BREAK && action.type() != ActionType.OPEN) {
			return false;
		}

		// Finish only the exact locally claimed world action. The next action sees
		// the drift and replans immediately, so a pacing target cannot repeatedly
		// reset a valid breach windup or drag the rest of a stale destructive route
		// across a structure.
		return isAtActionSource(action)
				&& isWithinWorkReach(action.blockPos())
				&& objective.target().squaredDistanceTo(
						action.blockPos().getX() + 0.5D,
						action.blockPos().getY() + 0.5D,
						action.blockPos().getZ() + 0.5D)
						<= MAX_TARGET_DISTANCE_FROM_COMMITTED_WORK_SQUARED;
	}

	private static double maximumObjectiveDriftSquared(AccessObjective objective) {
		return objective != null && objective.kind() == ObjectiveKind.LIVE_TARGET
				? MAX_LIVE_TARGET_DRIFT_SQUARED
				: MAX_OBJECTIVE_DRIFT_SQUARED;
	}

	private static boolean allowsConstruction(AccessObjective objective) {
		return objective != null
				&& (objective.kind() == ObjectiveKind.LIVE_TARGET
						|| objective.kind() == ObjectiveKind.HUNT
						|| objective.kind() == ObjectiveKind.RAID
						|| objective.kind() == ObjectiveKind.GROUP_REJOIN);
	}

	private static boolean allowsBreaking(AccessObjective objective) {
		return objective != null
				&& (objective.kind() == ObjectiveKind.LIVE_TARGET
						|| objective.kind() == ObjectiveKind.HUNT
						|| objective.kind() == ObjectiveKind.RAID
						|| objective.kind() == ObjectiveKind.GROUP_REJOIN);
	}

	private int failedPlanBackoffTicks() {
		int cooldown = Math.max(1, PressureSettings.getTerrainReplanCooldownTicks());
		int shift = Math.min(4, Math.max(0, this.failedPlanAttempts - 1));
		return Math.min(MAX_FAILED_PLAN_BACKOFF_TICKS, cooldown << shift);
	}

	static long adjustPlanTimeForWorldModificationTransition(
			boolean wasRestricted,
			boolean modificationAllowed,
			long now,
			long nextPlanAt,
			int normalCooldownTicks) {
		if (modificationAllowed) {
			return wasRestricted ? Math.min(nextPlanAt, now) : nextPlanAt;
		}

		long transientRetryAt = now + Math.max(1, normalCooldownTicks);
		return Math.min(nextPlanAt, transientRetryAt);
	}

	private static synchronized boolean tryAcquirePlannerSlot(ServerWorld world) {
		MinecraftServer server = world.getServer();
		// The dedicated/integrated tick command advances world time while the
		// server's outer-loop counter can remain frozen. Overworld time is shared by
		// the server's dimensions and keeps the global budget fair in both ordinary
		// gameplay and deterministic tick-sprint tests.
		long serverTick = server.getOverworld().getTime();
		if (server != plannerBudgetServer || serverTick != plannerBudgetTick) {
			plannerBudgetServer = server;
			plannerBudgetTick = serverTick;
			plannerBudgetUsed = 0;
		}

		if (plannerBudgetUsed >= MAX_PLANS_PER_SERVER_TICK) {
			return false;
		}

		plannerBudgetUsed++;
		return true;
	}

	private static synchronized boolean tryAcquireNormalPathProbeSlot(
			ServerWorld world,
			boolean claimedWorldAction) {
		MinecraftServer server = world.getServer();
		// Use the same shared clock as the planner budget. A per-dimension clock can
		// otherwise reset this server-wide allowance when dimensions are processed at
		// different times, allowing more probes than the advertised global cap.
		return tryAcquireNormalPathProbeSlot(
				NORMAL_PATH_PROBE_BUDGET,
				CLAIMED_PATH_PROBE_BUDGET,
				claimedWorldAction,
				server,
				server.getOverworld().getTime());
	}

	static boolean tryAcquireNormalPathProbeSlot(
			SharedTickBudget ordinaryBudget,
			SharedTickBudget claimedBudget,
			boolean claimedWorldAction,
			Object owner,
			long tick) {
		Objects.requireNonNull(ordinaryBudget, "ordinaryBudget");
		Objects.requireNonNull(claimedBudget, "claimedBudget");
		return (claimedWorldAction ? claimedBudget : ordinaryBudget).tryAcquire(owner, tick);
	}

	public static synchronized void clearPlannerBudget() {
		plannerBudgetServer = null;
		plannerBudgetTick = Long.MIN_VALUE;
		plannerBudgetUsed = 0;
		NORMAL_PATH_PROBE_BUDGET.reset();
		CLAIMED_PATH_PROBE_BUDGET.reset();
	}

	static final class SharedTickBudget {
		private final int maximumUses;
		private Object owner;
		private long tick = Long.MIN_VALUE;
		private int used;

		SharedTickBudget(int maximumUses) {
			if (maximumUses < 1) {
				throw new IllegalArgumentException("maximumUses must be positive");
			}
			this.maximumUses = maximumUses;
		}

		synchronized boolean tryAcquire(Object owner, long tick) {
			Objects.requireNonNull(owner, "owner");
			if (this.owner != owner || this.tick != tick) {
				this.owner = owner;
				this.tick = tick;
				this.used = 0;
			}

			if (this.used >= this.maximumUses) {
				return false;
			}

			this.used++;
			return true;
		}

		synchronized void reset() {
			this.owner = null;
			this.tick = Long.MIN_VALUE;
			this.used = 0;
		}
	}

	static NormalPathProbeResult cachedNormalPathResult(
			boolean force,
			long now,
			long nextCheckAt,
			NormalPathProbeResult cached) {
		return !force && now < nextCheckAt
				? Objects.requireNonNull(cached, "cached")
				: null;
	}

	static boolean hasStallProgress(
			boolean objectiveProgress,
			boolean pathNodeAdvanced,
			double horizontalPhysicalDistanceSquared) {
		return objectiveProgress
				|| pathNodeAdvanced
				|| Double.isFinite(horizontalPhysicalDistanceSquared)
						&& horizontalPhysicalDistanceSquared >= PHYSICAL_STALL_PROGRESS_DISTANCE_SQUARED;
	}

	static boolean hasUsefulStallPhysicalProgress(
			double lastX,
			double lastZ,
			double currentX,
			double currentZ,
			double objectiveX,
			double objectiveZ) {
		double movementX = currentX - lastX;
		double movementZ = currentZ - lastZ;
		double movementSquared = movementX * movementX + movementZ * movementZ;
		if (!Double.isFinite(movementSquared)
				|| movementSquared < PHYSICAL_STALL_PROGRESS_DISTANCE_SQUARED) {
			return false;
		}

		double objectiveXFromAnchor = objectiveX - lastX;
		double objectiveZFromAnchor = objectiveZ - lastZ;
		// Path-node advancement already proves a real lateral contour. This fallback
		// physical sample must have positive projection toward the objective so side
		// collision jitter cannot reset recovery while the current node is unchanged.
		// Leaving the anchor unchanged after a rejected move also prevents a return to
		// the same lateral extreme from counting again.
		return movementX * objectiveXFromAnchor + movementZ * objectiveZFromAnchor > 0.01D;
	}

	static boolean endpointValidatedPathIsUsable(
			boolean endpointValidated,
			boolean repeatsStalledPath) {
		// Endpoint validation already includes the future attack ray. Current line
		// of sight is deliberately irrelevant: a partial route around a corner is
		// useful precisely because the mob cannot see the target from here yet.
		return endpointValidated && !repeatsStalledPath;
	}

	static PathProgressSignature pathProgressSignature(Path path) {
		if (path == null || path.getEnd() == null || path.getLength() <= 0) {
			return null;
		}

		int first = Math.max(0, Math.min(path.getCurrentNodeIndex(), path.getLength() - 1));
		int lastExclusive = Math.min(path.getLength(), first + NORMAL_PATH_ENTRY_LOOKAHEAD_NODES);
		List<BlockPos> immediateNodes = new ArrayList<>(lastExclusive - first);
		for (int index = first; index < lastExclusive; index++) {
			immediateNodes.add(path.getNode(index).getBlockPos().toImmutable());
		}

		return new PathProgressSignature(
				immediateNodes,
				path.getEnd().getBlockPos().toImmutable(),
				path.getLength() - first,
				path.reachesTarget());
	}

	static boolean repeatsStalledPath(Path candidate, PathProgressSignature stalled) {
		return stalled != null && repeatsImmediateRoute(pathProgressSignature(candidate), stalled);
	}

	static boolean repeatsImmediateRoute(
			PathProgressSignature candidate,
			PathProgressSignature stalled) {
		if (candidate == null
				|| stalled == null
				|| candidate.reachesTarget() != stalled.reachesTarget()
				|| !candidate.endpoint().equals(stalled.endpoint())) {
			return false;
		}

		List<BlockPos> candidateNodes = candidate.immediateNodes();
		List<BlockPos> stalledNodes = stalled.immediateNodes();
		if (candidateNodes.isEmpty() || stalledNodes.isEmpty()) {
			return false;
		}
		int required = Math.min(3, Math.min(candidateNodes.size(), stalledNodes.size()));

		// A fresh vanilla path commonly prepends the actor's current block while
		// the old active path already points at the next node. Match small shifted
		// prefixes so allocating a new Path object cannot disguise the same stuck
		// corridor. An alternative that merely shares the start but turns elsewhere
		// is accepted.
		for (int candidateOffset = 0; candidateOffset <= Math.min(2, candidateNodes.size() - 1); candidateOffset++) {
			for (int stalledOffset = 0; stalledOffset <= Math.min(2, stalledNodes.size() - 1); stalledOffset++) {
				int available = Math.min(
						candidateNodes.size() - candidateOffset,
						stalledNodes.size() - stalledOffset);
				if (available < required) {
					continue;
				}

				boolean same = true;
				for (int index = 0; index < required; index++) {
					if (!candidateNodes.get(candidateOffset + index)
							.equals(stalledNodes.get(stalledOffset + index))) {
						same = false;
						break;
					}
				}
				if (same) {
					return true;
				}
			}
		}

		return false;
	}

	static boolean normalPathAllowsTerrainWork(
			NormalPathProbeResult result,
			boolean hasVerifiedPlan) {
		return switch (Objects.requireNonNull(result, "result")) {
			case USABLE -> false;
			case UNUSABLE -> true;
			case UNKNOWN -> hasVerifiedPlan;
		};
	}

	static boolean shouldPreferVerifiedWaterExit(
			boolean currentActionIsWaterExit,
			boolean waterAtFeet) {
		// The authoritative feet cell remains water while surface bobbing can briefly
		// clear Entity#isTouchingWater between fluid-height updates.
		return currentActionIsWaterExit || waterAtFeet;
	}

	static boolean normalPathAllowsClaimedWorldMutation(NormalPathProbeResult result) {
		return claimedPathDecision(result) == ClaimedPathDecision.MUTATE;
	}

	static ClaimedPathDecision claimedPathDecision(NormalPathProbeResult result) {
		return switch (Objects.requireNonNull(result, "result")) {
			case USABLE -> ClaimedPathDecision.RETIRE_PLAN;
			case UNUSABLE -> ClaimedPathDecision.MUTATE;
			case UNKNOWN -> ClaimedPathDecision.WAIT;
		};
	}

	enum ClaimedPathDecision {
		MUTATE,
		RETIRE_PLAN,
		WAIT
	}

	enum NormalPathProbeResult {
		USABLE,
		UNUSABLE,
		UNKNOWN;

		private static NormalPathProbeResult fromUsable(boolean usable) {
			return usable ? USABLE : UNUSABLE;
		}
	}

	static record PathProgressSignature(
			List<BlockPos> immediateNodes,
			BlockPos endpoint,
			int remainingNodes,
			boolean reachesTarget) {
		PathProgressSignature {
			immediateNodes = List.copyOf(immediateNodes);
			endpoint = endpoint.toImmutable();
		}
	}

	private void setBreakProgress(int progress) {
		if (this.plan == null || this.actionIndex >= this.plan.actions().size() || progress == this.lastBreakProgress) {
			return;
		}

		TerrainAction action = this.plan.actions().get(this.actionIndex);

		if (action.type() != ActionType.BREAK) {
			return;
		}

		// Retract an overlay still showing on a different cell before claiming a new one,
		// so a mid-plan action change cannot strand a permanent crack texture on clients.
		if (this.breakProgressPos != null && !this.breakProgressPos.equals(action.blockPos())) {
			clearBreakProgress();
		}

		this.mob.getWorld().setBlockBreakingInfo(this.mob.getId(), action.blockPos(), progress);
		this.breakProgressPos = action.blockPos().toImmutable();
		this.lastBreakProgress = progress;
	}

	private void clearBreakProgress() {
		// Deliberately independent of this.plan and this.actionIndex: both are mutated while
		// an overlay is live, and keying the retraction off them leaked the crack texture
		// permanently whenever the plan was dropped or the index advanced first.
		if (this.breakProgressPos != null) {
			this.mob.getWorld().setBlockBreakingInfo(this.mob.getId(), this.breakProgressPos, -1);
			this.breakProgressPos = null;
		}

		this.lastBreakProgress = -1;
	}

	private void resetActionState() {
		this.actionStateGeneration++;
		this.lastActionStateResetAt = this.mob.getWorld().getTime();
		if (this.claimedActionIndex >= 0) {
			CrossedTerrainCoordinator.release(this.mob);
		}
		this.claimedActionIndex = -1;
		this.claimWaitExpiresAt = 0L;
		this.nextClaimRefreshAt = 0L;
		this.claimedPathProbePending = false;
		this.pillarPhase = PillarPhase.CENTERING;
		this.openDropPhase = OpenDropPhase.CENTERING;
		this.openDropDescentObserved = false;
		this.dropDownPhase = DropDownPhase.APPROACHING;
		this.dropDownDescentObserved = false;
		this.dropDownSourceStandY = Double.NaN;
		this.dropDownLandingStandY = Double.NaN;
		this.committedFallDimension = null;
		this.breakPhase = BreakPhase.BREAKING;
		this.gravityEnvelope = null;
		this.gravitySettlementState = null;
		this.gravitySettlementExpiresAt = 0L;
		this.initializedActionIndex = -1;
		this.actionExpiresAt = 0L;
		this.nextMoveAttemptAt = 0L;
		this.lastMoveProgressAt = 0L;
		this.dynamicObstacleWaitExpiresAt = 0L;
		this.buildBudgetWaitExpiresAt = 0L;
		this.actionTicks = 0;
		this.requiredActionTicks = 0;
		this.actionWarmupTicks = 0;
		this.placementCenteringTicks = 0;
		this.placementSourceCentered = false;
		this.breakAttemptChecked = false;
		this.expectedState = null;
		this.lastMoveDistanceSquared = Double.MAX_VALUE;
		this.lastBreakProgress = -1;
	}

	private void finishPlan() {
		AccessObjective objective = currentObjective();
		BlockPos retentionObjective = objective == null
				? (this.plan == null ? this.planObjectiveSource : this.plan.objective())
				: objective.pos();
		UUID retentionToken = objective == null ? this.planObjectiveToken : objective.token();
		boolean retainCompletedCorridor = !this.committedTerrainCells.isEmpty()
				&& retentionObjective != null
				&& CrossedTerrainCoordinator.retainCompletedRoute(
						this.mob,
						this.committedTerrainCells,
						retentionObjective,
						retentionToken);
		this.failedPlanAttempts = 0;
		this.nextPlanAt = Math.max(
				this.nextPlanAt,
				this.mob.getWorld().getTime() + PressureSettings.getTerrainReplanCooldownTicks());
		resetStallProbe(currentObjective());
		clearPlan(retainCompletedCorridor);
	}

	private void finishOrRejectEndpoint(AccessObjective objective, long now) {
		if (objective != null && objective.target() != null && !isReadyForMelee(objective.target())) {
			if (objectiveDriftSquared(objective) > 1.0D) {
				cancelPlanForReevaluation(now);
			} else {
				recordPlanFailure(now);
				clearPlan();
			}
			return;
		}

		finishPlan();
	}

	private void finishCompletedPlan(AccessObjective objective, long now) {
		if (this.plan != null && this.plan.reachesGoal()) {
			finishOrRejectEndpoint(objective, now);
		} else {
			finishPlan();
		}
	}

	private boolean isWithinObjectiveArrival(AccessObjective objective) {
		return objective != null
				&& objective.target() == null
				&& Math.abs(this.mob.getY() - (objective.pos().getY() + 0.5D)) <= objective.verticalArrivalRange()
				&& squaredDistanceToCenter(objective.pos()) <= objective.arrivalDistanceSquared();
	}

	private void invalidatePlan(ActionInvalidation invalidation, long now) {
		this.lastInvalidation = invalidation;
		this.lastInvalidationAt = now;
		if (!invalidation.learnsAction()) {
			cancelPlanForReevaluation(now);
			return;
		}

		rememberCurrentFailedAction(now);
		recordPlanFailure(now);
		clearPlan();
	}

	private void yieldPlanForContention(long now) {
		long jitter = Math.floorMod(this.mob.getId(), 7);
		this.nextPlanAt = Math.max(
				this.nextPlanAt,
				now + PressureSettings.getTerrainReplanCooldownTicks() + jitter);
		clearPlan();
	}

	private void cancelPlanForReevaluation(long now) {
		this.nextPlanAt = Math.max(
				this.nextPlanAt,
				now + PressureSettings.getTerrainReplanCooldownTicks());
		clearPlan();
	}

	private void recordPlanFailure(long now) {
		this.failedPlanAttempts = Math.min(MAX_CONSECUTIVE_PLAN_FAILURES, this.failedPlanAttempts + 1);
		int delay = this.failedPlanAttempts >= MAX_CONSECUTIVE_PLAN_FAILURES
				? HARD_FAILURE_BACKOFF_TICKS
				: failedPlanBackoffTicks();
		this.nextPlanAt = Math.max(this.nextPlanAt, now + delay);
	}

	private boolean recordGravityEnvelopeRejection(TerrainAction action, long now) {
		TerrainActionKey key = TerrainActionKey.of(action);
		this.repeatedGravityRejections = nextRepeatedGravityRejectionCount(
				key.equals(this.lastGravityRejectedAction),
				now <= this.gravityRejectionWindowExpiresAt,
				this.repeatedGravityRejections,
				MAX_REPEATED_GRAVITY_REJECTIONS);
		this.lastGravityRejectedAction = key;
		this.gravityRejectionWindowExpiresAt = now + GRAVITY_REJECTION_WINDOW_TICKS;
		if (this.repeatedGravityRejections < MAX_REPEATED_GRAVITY_REJECTIONS) {
			return false;
		}

		clearGravityEnvelopeRejections();
		return true;
	}

	private void clearGravityEnvelopeRejections() {
		this.lastGravityRejectedAction = null;
		this.repeatedGravityRejections = 0;
		this.gravityRejectionWindowExpiresAt = 0L;
	}

	static int nextRepeatedGravityRejectionCount(
			boolean sameAction,
			boolean withinWindow,
			int currentCount,
			int maximumCount) {
		if (maximumCount < 1) {
			throw new IllegalArgumentException("maximumCount must be positive");
		}
		return sameAction && withinWindow
				? Math.min(maximumCount, Math.max(0, currentCount) + 1)
				: 1;
	}

	private Set<TerrainActionKey> activeFailedActions(long now) {
		this.failedTerrainActions.entrySet().removeIf(entry -> entry.getValue() <= now);
		return this.failedTerrainActions.isEmpty()
				? Set.of()
				: Set.copyOf(this.failedTerrainActions.keySet());
	}

	private void rememberCurrentFailedAction(long now) {
		if (this.plan == null || this.actionIndex < 0 || this.actionIndex >= this.plan.actions().size()) {
			return;
		}

		TerrainActionKey key = TerrainActionKey.of(this.plan.actions().get(this.actionIndex));
		this.failedTerrainActions.remove(key);
		this.failedTerrainActions.put(key, now + FAILED_ACTION_TTL_TICKS);

		while (this.failedTerrainActions.size() > MAX_REMEMBERED_FAILED_ACTIONS) {
			TerrainActionKey oldest = this.failedTerrainActions.keySet().iterator().next();
			this.failedTerrainActions.remove(oldest);
		}
	}

	private void waitForBuildBudget(long now) {
		if (!canRetainConstructionPlanForBudget(
				this.mob.isOnGround(),
				this.mob.isTouchingWater(),
				this.mob.getMaxBuildBlocks())) {
			// Never monopolize MOVE while recovery is impossible. In water this hands
			// control directly to the reversible WATER_EXIT route; after a shove/fall it
			// lets normal physics and replanning recover from the actual position.
			cancelPlanForReevaluation(now);
			this.lastDecision = "build-recovery-ineligible";
			return;
		}

		long recovery = Math.max(now + 1L, this.mob.getNextBuildBlockRecoveryTick());
		long stagger = Math.floorMod(this.mob.getId(), 3);
		if (this.buildBudgetWaitExpiresAt <= 0L) {
			this.buildBudgetWaitExpiresAt = recovery + stagger + BUILD_BUDGET_WAIT_GRACE_TICKS;
		}
		if (now > this.buildBudgetWaitExpiresAt) {
			cancelPlanForReevaluation(now);
			this.lastDecision = "build-recovery-timeout";
			return;
		}
		if (!refreshRetainedRouteDuringBudgetWait(now)) {
			cancelPlanForReevaluation(now);
			this.lastDecision = "build-recovery-route-lost";
			return;
		}

		holdPositionForTerrainWait();
		this.nextPlanAt = Math.max(
				this.nextPlanAt,
				recovery + stagger);

		if (this.plan != null) {
			// Retain a fully verified bridge/stair/pillar route while the renewable
			// placement budget recovers. Dropping the plan here also dropped the exact
			// unseen target before the 600-tick default recovery, making any gap longer
			// than one burst impossible despite the renewable budget.
			this.planExpiresAt = Math.max(
					this.planExpiresAt,
					this.buildBudgetWaitExpiresAt + PressureSettings.getTerrainPlanTimeoutTicks());
			this.lastDecision = "build-recovery";
			return;
		}

		clearPlan();
	}

	static boolean canRetainConstructionPlanForBudget(
			boolean onGround,
			boolean touchingWater,
			int maximumBuildBlocks) {
		return onGround && !touchingWater && maximumBuildBlocks > 0;
	}

	private boolean refreshRetainedRouteDuringBudgetWait(long now) {
		if (now < this.nextRetainedRouteRefreshAt) {
			return true;
		}

		AccessObjective objective = currentObjective();
		BlockPos objectivePos = objective == null
				? (this.plan == null ? this.planObjectiveSource : this.plan.objective())
				: objective.pos();
		UUID objectiveToken = objective == null ? this.planObjectiveToken : objective.token();
		boolean refreshed = objectivePos != null
				&& (this.committedTerrainCells.isEmpty()
						? CrossedTerrainCoordinator.refreshActivePlannedRoute(
								this.mob, objectivePos, objectiveToken)
						: CrossedTerrainCoordinator.refreshActiveCommittedRoute(
								this.mob, objectivePos, objectiveToken));
		if (!refreshed) {
			return false;
		}

		this.nextRetainedRouteRefreshAt = now + CLAIM_REFRESH_INTERVAL_TICKS;
		return true;
	}

	private void waitForBreakRecovery() {
		waitForBreakRecovery(this.mob.getWorld().getTime());
	}

	private void waitForBreakRecovery(long now) {
		holdPositionForTerrainWait();
		long recovery = Math.max(now + 1L, this.mob.getTerrainBreakRecoveryUntil());
		this.nextPlanAt = Math.max(this.nextPlanAt, recovery);

		if (this.plan != null) {
			this.planExpiresAt = Math.max(
					this.planExpiresAt,
					recovery + PressureSettings.getTerrainPlanTimeoutTicks());
			this.lastDecision = "break-recovery";
			return;
		}

		clearPlan();
	}

	private void clearPlan() {
		clearPlan(false);
	}

	private void clearPlan(boolean retainRouteUntilExpiry) {
		if (this.plan == null
				&& this.claimedActionIndex < 0
				&& this.initializedActionIndex < 0
				&& this.lastBreakProgress < 0
				&& this.committedTerrainCells.isEmpty()) {
			this.planTarget = null;
			this.planObjectiveSource = null;
			this.planObjectiveKind = null;
			this.planObjectiveToken = null;
			this.planDimension = null;
			this.committedTerrainCells.clear();
			this.nextRetainedRouteRefreshAt = 0L;
			return;
		}

		boolean retainRoute = retainRouteUntilExpiry || retainCommittedRouteIfPossible();
		if (!retainRoute) {
			CrossedTerrainCoordinator.releaseActiveRoute(this.mob);
		}
		clearBreakProgress();
		this.plan = null;
		this.planTarget = null;
		this.planObjectiveSource = null;
		this.planObjectiveKind = null;
		this.planObjectiveToken = null;
		this.planDimension = null;
		this.committedTerrainCells.clear();
		this.nextRetainedRouteRefreshAt = 0L;
		this.postModificationHandoff = false;
		this.actionIndex = 0;
		this.planExpiresAt = 0L;
		resetActionState();
	}

	private boolean retainCommittedRouteIfPossible() {
		if (this.committedTerrainCells.isEmpty()
				|| this.planDimension == null
				|| !this.planDimension.equals(this.mob.getWorld().getRegistryKey())) {
			return false;
		}

		AccessObjective objective = currentObjective();
		BlockPos objectivePos = objective == null
				? (this.plan == null ? this.planObjectiveSource : this.plan.objective())
				: objective.pos();
		UUID objectiveToken = objective == null ? this.planObjectiveToken : objective.token();
		return objectivePos != null
				&& CrossedTerrainCoordinator.retainCompletedRoute(
						this.mob,
						this.committedTerrainCells,
						objectivePos,
						objectiveToken);
	}

	static GravityEnvelopeAssessment assessGravityEnvelope(
			List<GravityEnvelopeCell> column,
			int breakIndex,
			int maximumCells) {
		Objects.requireNonNull(column, "column");
		if (maximumCells < 1 || column.size() > maximumCells) {
			return GravityEnvelopeAssessment.UNBOUNDED;
		}
		if (breakIndex < 1 || breakIndex >= column.size() - 1) {
			return GravityEnvelopeAssessment.MALFORMED;
		}

		for (int index = 0; index < column.size(); index++) {
			GravityEnvelopeCell cell = column.get(index);
			Objects.requireNonNull(cell, "column cell");
			if (!cell.loaded()) {
				return GravityEnvelopeAssessment.UNLOADED;
			}
			if (!cell.fluidFree()
					|| index > 0
							&& (index <= breakIndex || cell.fallingBlock())
							&& !cell.fluidNeighborhoodSafe()
					|| !cell.blockEntityFree()
					|| (index == breakIndex
							|| cell.fallingBlock()
							|| index > 0 && index < breakIndex && cell.fallThrough())
							&& !cell.unprotected()
					|| !cell.nonHazardous()
					|| cell.actorIntersects()) {
				return GravityEnvelopeAssessment.UNSAFE;
			}
		}

		GravityEnvelopeCell landing = column.get(0);
		if (landing.fallThrough() || landing.fallingBlock() || !landing.solidCollision()) {
			return GravityEnvelopeAssessment.UNSAFE;
		}
		for (int index = 1; index < breakIndex; index++) {
			GravityEnvelopeCell pathCell = column.get(index);
			if (!pathCell.fallThrough() || pathCell.fallingBlock() || pathCell.actorIntersects()) {
				return GravityEnvelopeAssessment.UNSAFE;
			}
		}
		if (column.get(breakIndex).actorIntersects()) {
			return GravityEnvelopeAssessment.UNSAFE;
		}

		if (!column.get(breakIndex + 1).fallingBlock()) {
			return GravityEnvelopeAssessment.MALFORMED;
		}
		for (int index = breakIndex + 1; index < column.size() - 1; index++) {
			if (!column.get(index).fallingBlock()) {
				return GravityEnvelopeAssessment.MALFORMED;
			}
		}
		if (column.get(column.size() - 1).fallingBlock()) {
			return GravityEnvelopeAssessment.UNBOUNDED;
		}
		return GravityEnvelopeAssessment.SAFE;
	}

	static GravitySettlementUpdate advanceGravitySettlement(
			GravitySettlementState previous,
			GravitySettlementObservation observation,
			long signature,
			boolean timedOut,
			int stableConfirmationTicks) {
		Objects.requireNonNull(observation, "observation");
		if (stableConfirmationTicks < 1) {
			throw new IllegalArgumentException("stableConfirmationTicks must be positive");
		}
		if (timedOut) {
			return new GravitySettlementUpdate(GravitySettlementDecision.ABORT_TIMEOUT, previous);
		}
		if (observation == GravitySettlementObservation.UNLOADED) {
			return new GravitySettlementUpdate(GravitySettlementDecision.ABORT_UNLOADED, previous);
		}
		if (observation == GravitySettlementObservation.UNSAFE) {
			return new GravitySettlementUpdate(GravitySettlementDecision.ABORT_UNSAFE, previous);
		}
		if (observation == GravitySettlementObservation.ACTIVE) {
			return new GravitySettlementUpdate(
					GravitySettlementDecision.WAIT,
					new GravitySettlementState(signature, 0));
		}

		int stableTicks = previous != null && previous.signature() == signature
				? previous.unchangedTicks() + 1
				: 1;
		GravitySettlementState next = new GravitySettlementState(signature, stableTicks);
		return new GravitySettlementUpdate(
				stableTicks >= stableConfirmationTicks
						? GravitySettlementDecision.SETTLED
						: GravitySettlementDecision.WAIT,
				next);
	}

	private enum PillarPhase {
		CENTERING,
		JUMPING,
		LANDING
	}

	enum OpenDropPhase {
		CENTERING,
		OPENING,
		FALLING
	}

	private enum DropDownPhase {
		APPROACHING,
		FALLING
	}

	private enum BreakPhase {
		BREAKING,
		SETTLING
	}

	enum GravityEnvelopeAssessment {
		SAFE,
		MALFORMED,
		UNBOUNDED,
		UNLOADED,
		UNSAFE
	}

	static record GravityEnvelopeCell(
			boolean loaded,
			boolean fallThrough,
			boolean fallingBlock,
			boolean fluidFree,
			boolean fluidNeighborhoodSafe,
			boolean blockEntityFree,
			boolean unprotected,
			boolean nonHazardous,
			boolean solidCollision,
			boolean actorIntersects) {
	}

	enum GravitySettlementObservation {
		ACTIVE,
		STABLE_CANDIDATE,
		UNLOADED,
		UNSAFE
	}

	enum GravitySettlementDecision {
		WAIT,
		SETTLED,
		ABORT_UNLOADED,
		ABORT_UNSAFE,
		ABORT_TIMEOUT
	}

	static record GravitySettlementState(long signature, int unchangedTicks) {
	}

	static record GravitySettlementUpdate(
			GravitySettlementDecision decision,
			GravitySettlementState state) {
	}

	private record GravityEnvelope(List<BlockPos> positions, int breakIndex) {
		private GravityEnvelope {
			positions = List.copyOf(positions);
		}
	}

	private record GravityWorldObservation(
			GravitySettlementObservation observation,
			long signature) {
	}

	private record DropDownEnvelope(
			double sourceStandY,
			double landingStandY,
			Box approach,
			Box chute,
			Box landingBody) {
	}

	enum ActionInvalidation {
		SOURCE_DISPLACED(false),
		EXPECTED_STATE_DRIFT(false),
		UNLOADED_BOUNDARY(false),
		POLICY_CHANGED(false),
		TEMPORARY_STAND_INVALID(false),
		TRANSIENT_WORLD_STATE(false),
		MOVEMENT_TIMEOUT(false),
		MOVEMENT_STALLED(false),
		SETTLEMENT_TIMEOUT(false),
		SETTLEMENT_UNSAFE(false),
		COMMITTED_FALL_TIMEOUT(false),
		ACTION_TIMEOUT(true),
		NO_PROGRESS(true),
		EXECUTION_FAILURE(true);

		private final boolean learnsAction;

		ActionInvalidation(boolean learnsAction) {
			this.learnsAction = learnsAction;
		}

		boolean learnsAction() {
			return this.learnsAction;
		}
	}

	private enum ObjectiveKind {
		LIVE_TARGET,
		GROUP_REJOIN,
		LAST_KNOWN,
		HUNT,
		RAID,
		VILLAGE_WARNING
	}

	enum WaterExitDestination {
		DRY_SHORE,
		WATER_WAYPOINT,
		INVALID
	}

	enum WaterExitProgressDecision {
		CONTINUE,
		NO_PROGRESS,
		ACTION_TIMEOUT
	}

	enum WaterExitSteeringPhase {
		DIRECT,
		ASCEND_AT_SOURCE,
		CROSS_AFTER_ASCENT,
		CROSS_BEFORE_DESCENT,
		DESCEND_AT_DESTINATION
	}

	private record AccessObjective(
			ObjectiveKind kind,
			UUID token,
			LivingEntity target,
			BlockPos pos,
			double arrivalDistanceSquared,
			int verticalArrivalRange) {
	}
}
