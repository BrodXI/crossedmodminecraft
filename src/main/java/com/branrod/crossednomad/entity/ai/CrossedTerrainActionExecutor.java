package com.branrod.crossednomad.entity.ai;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import com.branrod.crossednomad.entity.Crossed;
import com.branrod.crossednomad.entity.CrossedArchetype;
import com.branrod.crossednomad.entity.ai.CrossedTerrainPlanner.ActionType;
import com.branrod.crossednomad.entity.ai.CrossedTerrainPlanner.TerrainAction;
import com.branrod.crossednomad.entity.ai.CrossedTerrainPlanner.TerrainActionKey;
import com.branrod.crossednomad.entity.ai.CrossedTerrainPlanner.TerrainPlan;
import com.branrod.crossednomad.pressure.ActivitySignManager;
import com.branrod.crossednomad.pressure.PressureSettings;
import com.branrod.crossednomad.util.CrossedBlockBreakHelper;
import com.branrod.crossednomad.util.CrossedBlockBreakHelper.BreakTier;
import com.branrod.crossednomad.util.CrossedNavigationRequest;
import com.branrod.crossednomad.util.CrossedTerrainCoordinator;
import com.branrod.crossednomad.util.CrossedTerrainGeometry;
import com.branrod.crossednomad.util.CrossedWorldModificationPolicy;

import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.DoorBlock;
import net.minecraft.block.FallingBlock;
import net.minecraft.block.TrapdoorBlock;
import net.minecraft.block.enums.DoubleBlockHalf;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.ai.pathing.NavigationType;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.registry.RegistryKey;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.registry.tag.FluidTags;
import net.minecraft.sound.SoundEvents;
import net.minecraft.state.property.Properties;
import net.minecraft.util.Hand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.shape.VoxelShapes;
import net.minecraft.world.World;

/**
 * Executes one bounded construction or breach action, or one bounded WATER_EXIT
 * route, without selecting objectives, planning routes, or owning ordinary travel.
 * Every world action is revalidated immediately before windup and at commit.
 */
final class CrossedTerrainActionExecutor {
	private static final int BLOCK_BREAK_WORLD_EVENT = 2001;
	private static final int WATER_EXIT_ACTION_TIMEOUT_TICKS = 100;
	private static final int WATER_EXIT_NO_PROGRESS_TIMEOUT_TICKS = 40;
	private static final int OPEN_WINDUP_TICKS = 4;
	private static final int OPEN_DROP_FALL_TIMEOUT_TICKS = 80;
	private static final int ACTION_TIMEOUT_GRACE_TICKS = 40;
	private static final int ACTION_CLAIM_WAIT_TICKS = 45;
	private static final int WORLD_MODIFICATION_CLAIM_WAIT_TICKS = 400;
	private static final int CLAIM_REFRESH_INTERVAL_TICKS = 20;
	private static final int PILLAR_ACTION_TIMEOUT_TICKS = 80;
	private static final int PILLAR_LAND_TIMEOUT_TICKS = 35;
	private static final int PLACEMENT_CENTERING_TIMEOUT_TICKS = 80;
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
	private static final double MOVE_DISTANCE_IMPROVEMENT = 0.05D;
	private static final double MAX_WORK_DISTANCE_SQUARED = 12.25D;
	private static final double WATER_EXIT_SPEED = 1.15D;
	/** Height over a dry bank at which the crossing is made: too high to count as arrived while still on its edge. */
	private static final double SHORE_CLEARANCE = 0.25D;
	private static final double SHORE_LANDING = 0.1D;
	private static final double SHORE_LANDING_DISTANCE_SQUARED = 0.04D;
	private static final double WATER_EXIT_ARRIVAL_DISTANCE_SQUARED = 0.16D;
	private static final double PILLAR_CENTER_DISTANCE_SQUARED = 0.04D;
	private static final double PLACEMENT_SOURCE_CENTER_DISTANCE_SQUARED = 0.25D;
	private static final double OPEN_DROP_CENTER_DISTANCE_SQUARED = 0.0001D;
	private static final double PILLAR_CLEARANCE_EPSILON = 0.015D;
	private final Crossed mob;
	private TerrainPlan plan;
	private BlockPos planObjectiveSource;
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
	/** Bounded wait for idle same-target bodies to vacate a claimed PLACE_STEP cell. */
	private long placementClearanceExpiresAt;
	/** Identities observed eligible in the preceding initialized clearance check. */
	private Set<UUID> initializedClearanceBodies = Set.of();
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
	private int claimedActionIndex = -1;
	private long claimWaitExpiresAt;
	private long nextClaimRefreshAt;
	private long nextRetainedRouteRefreshAt;
	private PillarPhase pillarPhase = PillarPhase.CENTERING;
	private long pillarObstructionDeadline;
	private OpenDropPhase openDropPhase = OpenDropPhase.CENTERING;
	private boolean openDropDescentObserved;
	private RegistryKey<World> committedFallDimension;
	private BreakPhase breakPhase = BreakPhase.BREAKING;
	private GravityEnvelope gravityEnvelope;
	private GravitySettlementState gravitySettlementState;
	private long gravitySettlementExpiresAt;
	private final LinkedHashMap<TerrainActionKey, Long> failedTerrainActions = new LinkedHashMap<>();
	private TerrainActionKey lastGravityRejectedAction;
	private int repeatedGravityRejections;
	private long gravityRejectionWindowExpiresAt;

	private String lastDecision = "idle";
	private ActionInvalidation lastInvalidation;
	private long lastInvalidationAt = -1L;
	private long lastTerrainTickAt = -1L;
	private long lastPlacementCenteringEvaluationAt = -1L;
	private double lastPlacementCenteringDistanceSquared = Double.NaN;

	private final Mode mode;
	private TraversalObjective objective;
	private boolean exactCompleted;
	private java.util.function.BooleanSupplier permit;

	static CrossedTerrainActionExecutor construction(Crossed mob) {
		return new CrossedTerrainActionExecutor(mob, Mode.CONSTRUCTION);
	}

	static CrossedTerrainActionExecutor breach(Crossed mob) {
		return new CrossedTerrainActionExecutor(mob, Mode.BREACH);
	}

	static CrossedTerrainActionExecutor opening(Crossed mob) {
		return new CrossedTerrainActionExecutor(mob, Mode.OPENING);
	}

	static CrossedTerrainActionExecutor waterExit(Crossed mob) {
		return new CrossedTerrainActionExecutor(mob, Mode.WATER_EXIT);
	}

	boolean isBreachSettling() { return this.plan != null && this.breakPhase == BreakPhase.SETTLING; }

	boolean beginTask(TraversalObjective objective, TerrainAction action,
			java.util.function.BooleanSupplier permit) {
		boolean supported = switch (this.mode) {
			case BREACH -> action.type() == ActionType.BREAK;
			case CONSTRUCTION -> CrossedConstructionService.isConstruction(action.type());
			case OPENING -> CrossedOpeningService.isOpening(action.type());
			case WATER_EXIT -> false;
		};
		if (!supported) {
			throw new IllegalArgumentException("Executor received an unsupported action");
		}
		clearPlan();
		this.objective = Objects.requireNonNull(objective, "objective");
		this.permit = permit;
		this.exactCompleted = false;
		long now = this.mob.getWorld().getTime();
		if (!CrossedTerrainCoordinator.tryReservePlannedRoute(this.mob, action.blockPos(),
				reservationStand(action), objective.position(), objective.token(), action.type())) {
			return false;
		}
		this.plan = new TerrainPlan(action.sourcePos(), objective.position(), action.standPos(),
				List.of(action), 0.0D, 0,
				this.mode == Mode.CONSTRUCTION ? 1 : 0,
				this.mode == Mode.BREACH ? 1 : 0,
				false);
		this.planObjectiveSource = objective.position();
		this.planObjectiveToken = objective.token();
		this.planDimension = objective.dimension();
		this.planExpiresAt = now + PressureSettings.getTerrainPlanTimeoutTicks();
		this.actionIndex = 0;
		resetActionState();
		return true;
	}

	/** An urgent break is never put off; otherwise a member still {@code waiting} after a refusal is not asked again. */
	boolean decidesToBreak(TraversalObjective work, boolean waiting) {
		return isUrgentTerrainBreak(work) || !waiting && !declinesToBreak();
	}

	/** Begins a break its owner already decided on, so {@link #tickBreak} does not ask a second time. */
	boolean beginDecidedBreak(TraversalObjective objective, TerrainAction action,
			java.util.function.BooleanSupplier permit) {
		boolean begun = beginTask(objective, action, permit);
		this.breakAttemptChecked = begun;
		return begun;
	}

	private boolean declinesToBreak() {
		return this.mob.getRandom().nextFloat() > this.mob.getEffectiveBlockBreakAttemptChance();
	}

	boolean beginWaterExitRoute(TraversalObjective objective, TerrainPlan route) {
		if (this.mode != Mode.WATER_EXIT || objective == null || route == null
				|| route.actions().isEmpty()
				|| route.actions().stream().anyMatch(action -> action.type() != ActionType.WATER_EXIT)) {
			throw new IllegalArgumentException("WATER_EXIT executor received an unsupported route");
		}
		clearPlan();
		this.objective = objective;
		this.permit = null;
		this.exactCompleted = false;
		long now = this.mob.getWorld().getTime();
		this.plan = route;
		this.planObjectiveSource = objective.position();
		this.planObjectiveToken = objective.token();
		this.planDimension = objective.dimension();
		this.planExpiresAt = now + PressureSettings.getTerrainPlanTimeoutTicks();
		this.actionIndex = 0;
		resetActionState();
		return true;
	}

	boolean isActive() { return this.plan != null; }
	boolean completedExactly() { return this.exactCompleted; }

	long nextAttemptAt() {
		return this.exactCompleted ? this.mob.getWorld().getTime() : this.nextPlanAt;
	}

	Set<TerrainActionKey> failedActions(long now) { return activeFailedActions(now); }

	void resetFailures() {
		this.failedTerrainActions.clear();
		this.failedPlanAttempts = 0;
		this.nextPlanAt = 0L;
	}

	boolean isConstructionCommittedJumping() {
		return this.plan != null && (this.pillarPhase == PillarPhase.COMMITTED_JUMPING
				|| this.pillarPhase == PillarPhase.ABORT_LANDING);
	}

	/** Drift may retain a pillar only after its exact executor has begun the action. */
	boolean isActiveExactPillar() {
		return isActiveInitializedConstructionAction(ActionType.PILLAR_UP);
	}

	/**
	 * A claimed rising step whose cell is blocked only by another body waits a
	 * bounded window (holding position) so that idle followers can physically
	 * vacate it. The ordinary full placement check still runs afterwards.
	 */
	private boolean waitForStepPlacementClearance(TerrainAction action, BlockState placement, long now) {
		if (action.type() != ActionType.PLACE_STEP || this.mob.getArchetype() != CrossedArchetype.NAMED_CREW
				|| this.claimedActionIndex != this.actionIndex
				|| !CrossedWorldModificationPolicy.canPlaceAfterActorMoves(
						this.mob.getWorld(), action.blockPos(), placement, this.mob)
				|| !onlyClearableCrewOccupy(new Box(action.blockPos()))) {
			this.placementClearanceExpiresAt = 0L;
			this.initializedClearanceBodies = Set.of();
			return false;
		}
		if (this.mob.getBoundingBox().intersects(new Box(action.blockPos()))) {
			return false;
		}
		if (this.placementClearanceExpiresAt <= 0L) {
			this.placementClearanceExpiresAt = now + ACTION_CLAIM_WAIT_TICKS;
			this.planExpiresAt = planExpiryForClaimWait(this.planExpiresAt, this.placementClearanceExpiresAt);
		} else if (now > this.placementClearanceExpiresAt) {
			yieldPlanForContention(now);
			return true;
		}
		if (this.initializedActionIndex == this.actionIndex) {
			// Preserve the completed windup during the existing bounded body wait.
			this.actionExpiresAt = actionExpiryAfterObstaclePause(
					this.actionExpiresAt, now, this.placementClearanceExpiresAt);
			this.planExpiresAt = Math.max(this.planExpiresAt, this.actionExpiresAt);
		}
		holdPositionForTerrainWait();
		return true;
	}

	/**
	 * True only when some body intersects the cell and every such body is an
	 * idle, grounded, same-target Named that the clearance lease can move. Any
	 * other entity keeps the ordinary placement-policy outcome.
	 */
	private boolean onlyClearableCrewOccupy(Box cell) {
		var bodies = this.mob.getWorld().getOtherEntities(this.mob, cell,
				entity -> !entity.isRemoved() && entity.intersectionChecked);
		if (bodies.isEmpty() || this.mob.getTarget() == null) {
			return false;
		}
		boolean initialized = this.initializedActionIndex == this.actionIndex;
		for (var body : bodies) {
			if (!(body instanceof Crossed other) || other.getArchetype() != CrossedArchetype.NAMED_CREW
					|| !other.isAlive() || other.isAiDisabled() || other.getTarget() != this.mob.getTarget()
					|| other.hasVehicle() || other.isInFluid()
					|| other.getTraversalGoal().hasPendingConstruction()) {
				return false;
			}
			// A real horizontal clearance step can transiently clear the vanilla
			// grounded flag before the next gravity tick. Only retain an existing
			// initialized wait for the same previously eligible body, and only
			// with exact, loaded, solid support beneath its whole current footprint.
			// This never sets onGround or grants movement/mutation authority.
			if (!other.isOnGround() && !(initialized && this.placementClearanceExpiresAt > 0L
					&& this.initializedClearanceBodies.contains(other.getUuid())
					&& hasExactClearanceFloor(other))) {
				return false;
			}
		}
		if (initialized) {
			Set<UUID> eligible = new LinkedHashSet<>();
			for (var body : bodies) { eligible.add(body.getUuid()); }
			this.initializedClearanceBodies = Set.copyOf(eligible);
		}
		return true;
	}

	private static boolean hasExactClearanceFloor(Crossed actor) {
		Box body = actor.getBoundingBox();
		int feetY = (int)Math.floor(body.minY);
		if (body.minY != feetY) { return false; }
		World world = actor.getWorld();
		int minX = (int)Math.floor(body.minX + 0.000001D);
		int maxX = (int)Math.floor(body.maxX - 0.000001D);
		int minZ = (int)Math.floor(body.minZ + 0.000001D);
		int maxZ = (int)Math.floor(body.maxZ - 0.000001D);
		if (minX > maxX || minZ > maxZ) { return false; }
		for (int x = minX; x <= maxX; x++) {
			for (int z = minZ; z <= maxZ; z++) {
				BlockPos floor = new BlockPos(x, feetY - 1, z);
				if (!isLoaded(world, floor)) { return false; }
				BlockState state = world.getBlockState(floor);
				if (CrossedTerrainGeometry.isHazardous(state) || !state.getFluidState().isEmpty()
						|| state.getCollisionShape(world, floor) != VoxelShapes.fullCube()) { return false; }
			}
		}
		return true;
	}

	/** Exact claimed PLACE_STEP source waiting for its support cell to be vacated. */
	boolean isClaimedStepAwaitingClearance(long now) {
		if (this.mode != Mode.CONSTRUCTION || this.plan == null
				|| this.actionIndex < 0 || this.actionIndex >= this.plan.actions().size()
				|| this.claimedActionIndex != this.actionIndex
				|| this.placementClearanceExpiresAt <= 0L || now > this.placementClearanceExpiresAt) {
			return false;
		}
		return this.plan.actions().get(this.actionIndex).type() == ActionType.PLACE_STEP;
	}

	/** A started lateral step has the same exact claim and commit checks as a pillar. */
	boolean isActiveExactStep() {
		return isActiveInitializedConstructionAction(ActionType.PLACE_STEP);
	}

	private boolean isActiveInitializedConstructionAction(ActionType type) {
		return this.mode == Mode.CONSTRUCTION && this.plan != null
				&& this.actionIndex >= 0 && this.actionIndex < this.plan.actions().size()
				&& this.initializedActionIndex == this.actionIndex
				&& this.plan.actions().get(this.actionIndex).type() == type;
	}

	boolean isConstructionLanding() {
		return this.plan != null && this.pillarPhase == PillarPhase.LANDING;
	}

	boolean isOpeningCommittedFall() {
		return this.mode == Mode.OPENING
				&& this.plan != null
				&& this.actionIndex >= 0
				&& this.actionIndex < this.plan.actions().size()
				&& this.initializedActionIndex == this.actionIndex
				&& this.plan.actions().get(this.actionIndex).type() == ActionType.OPEN_AND_DROP
				&& this.openDropPhase == OpenDropPhase.FALLING;
	}

	boolean isAtWaterSource() { return this.mode == Mode.WATER_EXIT && isWaterAtCurrentFeet(); }

	boolean atSource(TerrainAction action) { return isAtActionSource(action); }

	void cancel() {
		clearPlan();
		this.objective = null;
		this.permit = null;
	}

	boolean isValid(long now) {
		if (this.plan == null || this.actionIndex < 0 || this.actionIndex >= this.plan.actions().size()) { return false; }
		TerrainAction action = this.plan.actions().get(this.actionIndex);
		return this.mob.getWorld().getRegistryKey().equals(this.planDimension)
				&& now <= this.planExpiresAt
				&& (this.initializedActionIndex < 0 || now <= this.actionExpiresAt)
				&& (this.pillarPhase != PillarPhase.CENTERING
						|| this.pillarObstructionDeadline == 0L || now <= this.pillarObstructionDeadline)
				&& isLoaded(action.sourcePos()) && isLoaded(action.standPos())
				&& isLoaded(action.blockPos())
				&& (isBreachSettling() || isConstructionLanding() || isOpeningCommittedFall()
						|| this.claimedActionIndex < 0 || CrossedTerrainCoordinator.ownsClaim(this.mob,
						action.blockPos(), reservationStand(action), this.planObjectiveSource, this.planObjectiveToken));
	}

	void tick() {
		if (this.plan == null) {
			return;
		}
		long now = this.mob.getWorld().getTime();
		this.lastTerrainTickAt = now;
		if (this.actionIndex < 0 || this.actionIndex >= this.plan.actions().size()) {
			cancelPlanForReevaluation(now);
			return;
		}
		TerrainAction action = this.plan.actions().get(this.actionIndex);
		if (!isValid(now)) {
			cancelPlanForReevaluation(now);
			return;
		}
		if (this.mode == Mode.WATER_EXIT) {
			tickWaterExit(action, now);
		} else if (this.mode == Mode.BREACH) {
			tickBreak(action, now);
		} else if (this.mode == Mode.OPENING) {
			if (action.type() == ActionType.OPEN_AND_DROP) {
				tickOpenAndDrop(action, now);
			} else {
				tickOpen(action, now);
			}
		} else if (action.type() == ActionType.PILLAR_UP) {
			tickPillar(action, now);
		} else {
			tickPlace(action, now);
		}
	}

	private CrossedTerrainActionExecutor(Crossed mob, Mode mode) {
		this.mob = mob;
		this.mode = mode;
	}

	private BlockPos reservationStand(TerrainAction action) {
		return this.mode == Mode.BREACH || this.mode == Mode.OPENING && action.type() == ActionType.OPEN
				? action.sourcePos()
				: action.standPos();
	}

	String debug() {
		long now = this.mob.getWorld().getTime();
		if (this.plan == null || this.actionIndex < 0 || this.actionIndex >= this.plan.actions().size()) {
			long retry = Math.max(0L, this.nextPlanAt - now);
			return "terrain idle retry=" + retry
					+ " fail=" + this.failedPlanAttempts
					+ " learned=" + activeFailedActions(now).size()
					+ " invalid=" + describeLastInvalidation(now)
					+ " why=" + this.lastDecision
					+ " blocks=" + this.mob.getBuildBlocksAvailable() + "/" + this.mob.getMaxBuildBlocks();
		}

		TerrainAction action = this.plan.actions().get(this.actionIndex);
		BlockPos pos = action.blockPos();
		String phase = switch (action.type()) {
			case PILLAR_UP -> "/" + this.pillarPhase.name();
			case BREAK -> "/" + this.breakPhase.name();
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
				return this.dynamicObstacleWaitExpiresAt > 0L ? "/OBSTACLE" : "/CLAIMED";
			}
		return "/WINDUP(" + this.actionTicks + "/" + this.requiredActionTicks + ")";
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
		if (dryShore && steeringPhase == WaterExitSteeringPhase.CROSS_AFTER_ASCENT
				&& this.actionIndex == this.plan.actions().size() - 1
				&& this.mob.getMoveControl() instanceof CrossedGroundMoveControl dryExitControl) {
			// The final dry landing, live sweep and exact claim have already been
			// certified above. Let vanilla consume the changed horizontal bearing
			// even if the preceding wet ascent left its controller in JUMPING.
			dryExitControl.steerOwnedDryExitCrossing(steeringX, steeringY, steeringZ, WATER_EXIT_SPEED);
		} else {
			this.mob.getMoveControl().moveTo(
					steeringX,
					steeringY,
					steeringZ,
					WATER_EXIT_SPEED);
		}
		// Only the already-owned, same-height wet segment may reuse the
		// Named's normal swim thrust. The dry landing and all vertical phases
		// retain the exact original movement and claim/arrival contracts.
		if (!dryShore && steeringPhase == WaterExitSteeringPhase.DIRECT
				&& action.sourcePos().getY() == destination.getY()
				&& this.mob.getMoveControl() instanceof CrossedGroundMoveControl control
				&& this.mob.getNavigation() instanceof CrossedNavigationRequest request) {
			Vec3d aim = new Vec3d(steeringX, steeringY, steeringZ);
			WetExitSwimCommand command = new WetExitSwimCommand(this, this.plan, action,
					this.actionStateGeneration, now, this.mob.getTraversalTargetRevision(),
					this.mob.getTraversalEvidenceRevision(), request.crossedNomad$getRequestRevision(),
					aim, WATER_EXIT_SPEED);
			if (isWetExitSwimCommandValid(command)) {
				control.steerOwnedWetExit(command);
			}
		}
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
			boolean settle = dryShore && this.actionIndex == this.plan.actions().size() - 1
					&& canSettleOverDryWaterExit(destination, destinationY, velocity);
			this.mob.setVelocity(
					velocity.x,
					settle ? Math.min(0.08D, velocity.y)
							: dryShore ? shoreCrossingVelocity(this.mob.getY() - destinationY, velocity.y,
									squaredHorizontalDistanceToCenter(destination) <= SHORE_LANDING_DISTANCE_SQUARED)
							: waterExitVerticalVelocity(steeringPhase, velocity.y),
					velocity.z);
		}
	}

	/**
	 * Only the already claimed final upward dry exit may stop renewing lift.
	 * A dry feet cell alone is insufficient: the complete actual footprint,
	 * its current horizontal momentum and the remaining certified bearing must
	 * all have live, flat, non-bouncing dry support. Partial supports and a
	 * footprint still over water keep the original ascent assistance.
	 */
	private boolean canSettleOverDryWaterExit(BlockPos destination, double standY, Vec3d velocity) {
		if (this.mob.isTouchingWater() || this.mob.isOnGround() || this.mob.hasVehicle()
				|| standY != destination.getY() || this.mob.getY() < standY
				|| squaredHorizontalDistanceToCenter(destination) > 0.36D
				|| !Double.isFinite(velocity.x) || !Double.isFinite(velocity.z)
				|| Math.abs(velocity.x) > 1.0D || Math.abs(velocity.z) > 1.0D) {
			return false;
		}
		World world = this.mob.getWorld();
		Box body = this.mob.getBoundingBox();
		double halfX = (body.maxX - body.minX) * 0.5D;
		double halfZ = (body.maxZ - body.minZ) * 0.5D;
		double centerX = destination.getX() + 0.5D;
		double centerZ = destination.getZ() + 0.5D;
		double minX = Math.min(Math.min(body.minX, body.minX + velocity.x), centerX - halfX);
		double maxX = Math.max(Math.max(body.maxX, body.maxX + velocity.x), centerX + halfX);
		double minZ = Math.min(Math.min(body.minZ, body.minZ + velocity.z), centerZ - halfZ);
		double maxZ = Math.max(Math.max(body.maxZ, body.maxZ + velocity.z), centerZ + halfZ);
		BlockPos floorMin = BlockPos.ofFloored(minX, standY - 0.001D, minZ);
		BlockPos floorMax = BlockPos.ofFloored(Math.nextDown(maxX), standY - 0.001D, Math.nextDown(maxZ));
		for (BlockPos floor : BlockPos.iterate(floorMin, floorMax)) {
			if (!isLoaded(floor) || !isLiveStandStaticallySafe(floor.up())) {
				return false;
			}
			BlockState support = world.getBlockState(floor);
			if (!support.isFullCube(world, floor) || !support.getFluidState().isEmpty()
					|| CrossedTerrainGeometry.bouncesOnLanding(support)) {
				return false;
			}
		}
		Box descent = new Box(minX, standY + 0.001D, minZ, maxX, body.maxY, maxZ);
		if (!isLiveWaterSweepSafe(descent)) {
			return false;
		}
		// Unlike the ordinary water sweep, this settlement proof is entirely dry.
		BlockPos minimum = BlockPos.ofFloored(descent.minX, descent.minY, descent.minZ);
		BlockPos maximum = BlockPos.ofFloored(Math.nextDown(descent.maxX),
				Math.nextDown(descent.maxY), Math.nextDown(descent.maxZ));
		for (BlockPos pos : BlockPos.iterate(minimum, maximum)) {
			if (!isLoaded(pos) || !world.getFluidState(pos).isEmpty()) {
				return false;
			}
		}
		return true;
	}

	/** One-tick movement grant, not a route or a new movement owner. */
	record WetExitSwimCommand(CrossedTerrainActionExecutor owner, TerrainPlan plan,
			TerrainAction action, int generation, long tick, long targetRevision,
			long evidenceRevision, long navigationRevision, Vec3d aim, double speed) {}

	boolean isWetExitSwimCommandValid(WetExitSwimCommand command) {
		long now = this.mob.getWorld().getTime();
		if (command.owner() != this || this.mode != Mode.WATER_EXIT
				|| command.tick() != now || this.lastTerrainTickAt != now
				|| this.plan != command.plan() || this.actionStateGeneration != command.generation()
				|| !isValid(now) || this.initializedActionIndex != this.actionIndex
				|| this.plan.actions().get(this.actionIndex) != command.action()
				|| this.mob.getArchetype() != CrossedArchetype.NAMED_CREW
				|| this.mob.getTraversalTargetRevision() != command.targetRevision()
				|| this.mob.getTraversalEvidenceRevision() != command.evidenceRevision()
				|| !this.mob.getNavigation().isIdle()
				|| !(this.mob.getNavigation() instanceof CrossedNavigationRequest request)
				|| request.crossedNomad$getRequestRevision() != command.navigationRevision()
				|| this.mob.getTraversalGoal() == null || !this.mob.getTraversalGoal().isWaterExitActive()
				|| this.objective == null || this.objective.kind() != TraversalObjective.Kind.PURSUIT
				|| !(this.objective.target() instanceof PlayerEntity player)
				|| this.mob.getTarget() != player || !CrossedSwimPursuit.isDryTarget(this.mob, player)) {
			return false;
		}
		TraversalObjective live = this.mob.getTraversalGoal().getObjective();
		if (live == null || live.kind() != this.objective.kind() || live.target() != player
				|| !Objects.equals(live.token(), this.objective.token())
				|| !live.dimension().equals(this.objective.dimension())
				|| !Objects.equals(live.advisoryActionPos(), this.objective.advisoryActionPos())
				|| live.destructiveEntryAllowed() != this.objective.destructiveEntryAllowed()) {
			return false;
		}
		TerrainAction action = command.action();
		BlockPos source = action.sourcePos(), destination = action.standPos();
		Vec3d aim = command.aim();
		return action.type() == ActionType.WATER_EXIT && source.getY() == destination.getY()
				&& aim.equals(new Vec3d(destination.getX() + .5D, destination.getY() + .25D, destination.getZ() + .5D))
				&& isLiveWaterWaypointSafe(destination) && isLiveWaterTransitionSafe(source, destination, false)
				&& isWithinWaterExitCorridor(source, destination, WaterExitSteeringPhase.DIRECT, aim.y,
						this.mob.getX(), this.mob.getY(), this.mob.getZ())
				&& isLiveActualWaterSteeringSweepSafe(aim.x, aim.y, aim.z)
				&& !hasWaterExitObstacle(destination)
				&& CrossedSwimPursuit.isCertifiedWetExitSegment(this.mob, aim);
	}

	static double waterExitVerticalVelocity(WaterExitSteeringPhase phase, double currentY) {
		return switch (Objects.requireNonNull(phase, "phase")) {
			case ASCEND_AT_SOURCE -> Math.max(0.08D, Math.min(0.12D, currentY));
			case CROSS_AFTER_ASCENT -> Math.max(0.025D, Math.min(0.08D, currentY));
			default -> currentY;
		};
	}

	/** The lift only has to clear the edge: renewed all the way across a slab, it carried them almost a block up. */
	static double shoreCrossingVelocity(double above, double currentY, boolean across) {
		double height = across ? SHORE_LANDING : SHORE_CLEARANCE;
		return above <= height ? waterExitVerticalVelocity(WaterExitSteeringPhase.CROSS_AFTER_ASCENT, currentY)
				: Math.max(-0.06D, height - above);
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

	private boolean isUrgentTerrainBreak() { return isUrgentTerrainBreak(this.objective); }

	private boolean isUrgentTerrainBreak(TraversalObjective work) {
		LivingEntity target = work == null ? null : work.target();
		return target != null
				&& (this.mob.squaredDistanceTo(target) <= 25.0D
						|| this.mob.getVisibilityCache().canSee(target));
	}

	private void tickOpen(TerrainAction action, long now) {
		World world = this.mob.getWorld();
		if (!isLoaded(action.blockPos())) {
			invalidatePlan(ActionInvalidation.UNLOADED_BOUNDARY, now);
			return;
		}

		BlockState state = world.getBlockState(action.blockPos());
		if (state.getBlock() instanceof DoorBlock) {
			cancelPlanForReevaluation(now);
			this.lastDecision = "ordinary-door-owned-by-door-goal";
			return;
		}
		if (isOpenOrPassable(state, action.blockPos())) {
			cancelPlanForReevaluation(now);
			this.lastDecision = "stale-open-already-passable";
			return;
		}
		if (!isWithinWorkReach(action.blockPos())
				|| !isAtActionSource(action)
				|| !CrossedWorldModificationPolicy.canOpen(world, action.blockPos(), state, this.mob)
				|| !CrossedBlockBreakHelper.canCrossedOpen(state, this.mob.getArchetype(), this.mob.isHuntLeader())) {
			invalidatePlan(ActionInvalidation.TRANSIENT_WORLD_STATE, now);
			return;
		}
		if (!ensureActionClaim(action, action.sourcePos(), now) || isMutationPermitDenied()) {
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
		// Revalidate both world policy and archetype/leader opening permission at the
		// actual mutation boundary. Losing leader permission during windup must not
		// commit a stale gate opening.
		if (isMutationPermitDenied()
				|| !CrossedWorldModificationPolicy.canOpen(world, action.blockPos(), state, this.mob)
				|| !CrossedBlockBreakHelper.canCrossedOpen(state, this.mob.getArchetype(), this.mob.isHuntLeader())) {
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

	int activeBreakWindupTicks() {
		return this.mode == Mode.BREACH && this.plan != null
				&& this.breakPhase == BreakPhase.BREAKING && this.initializedActionIndex == this.actionIndex
				? this.actionTicks : 0;
	}

	private void tickOpenAndDrop(TerrainAction action, long now) {
		if (this.openDropPhase == OpenDropPhase.FALLING) {
			tickCommittedOpenDropFall(action, now);
			return;
		}

		World world = this.mob.getWorld();
		if (!isValidOpenDropGeometry(action.sourcePos(), action.blockPos(), action.standPos(),
					this.mob.getMaximumPlannedDrop())
				|| !isLoaded(action.sourcePos()) || !isLoaded(action.blockPos())
				|| !isLoaded(action.standPos()) || !isLoaded(action.standPos().down())) {
			invalidatePlan(ActionInvalidation.UNLOADED_BOUNDARY, now);
			return;
		}

		BlockState state = world.getBlockState(action.blockPos());
		if (!(state.getBlock() instanceof TrapdoorBlock) || !state.contains(TrapdoorBlock.OPEN)) {
			invalidatePlan(ActionInvalidation.TRANSIENT_WORLD_STATE, now);
			return;
		}
		boolean opened = state.get(TrapdoorBlock.OPEN);

		// Once a closed-hatch windup captured its expected state, any external opening
		// is ordinary V2 terrain drift. Retire the uncommitted task and let traversal
		// re-evaluate from the newly open world instead of committing an inherited drop.
		if (opened && this.initializedActionIndex == this.actionIndex
				&& this.expectedState != null && !this.expectedState.equals(state)) {
			invalidatePlan(ActionInvalidation.EXPECTED_STATE_DRIFT, now);
			return;
		}

		if (opened) {
			if (!isOpenDropEnvelopeSafe(action, state, false) || !isNearOpenDropEntry(action)) {
				invalidatePlan(ActionInvalidation.TEMPORARY_STAND_INVALID, now);
				return;
			}
			if (!ensureActionClaim(action, action.standPos(), now)
					|| waitForOpenDropObstacle(action, state, now)) {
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
			holdPositionForTerrainWait();
			beginOpenDropFall(action, now, state);
			return;
		}

		if (!CrossedWorldModificationPolicy.canOpen(world, action.blockPos(), state, this.mob)
				|| !CrossedBlockBreakHelper.canCrossedOpen(state, this.mob.getArchetype(), this.mob.isHuntLeader())
				|| !isOpenDropEnvelopeSafe(action, state, false)) {
			invalidatePlan(ActionInvalidation.TRANSIENT_WORLD_STATE, now);
			return;
		}
		if (!action.sourcePos().equals(action.blockPos().up()) || !isAtActionSource(action)) {
			invalidatePlan(ActionInvalidation.SOURCE_DISPLACED, now);
			return;
		}
		if (!isCenteredForOpenDrop(action)) {
			steerToOpenDropCenter(action, true);
			return;
		}
		if (!ensureActionClaim(action, action.standPos(), now) || isMutationPermitDenied()
				|| waitForOpenDropObstacle(action, state, now)) {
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
		if (isMutationPermitDenied()
				|| !CrossedWorldModificationPolicy.canOpen(world, action.blockPos(), state, this.mob)
				|| !CrossedBlockBreakHelper.canCrossedOpen(state, this.mob.getArchetype(), this.mob.isHuntLeader())
				|| !isOpenDropEnvelopeSafe(action, state, false)) {
			invalidatePlan(ActionInvalidation.POLICY_CHANGED, now);
			return;
		}
		if (!openBlock(world, action.blockPos(), state)) {
			invalidatePlan(ActionInvalidation.EXECUTION_FAILURE, now);
			return;
		}
		recordCommittedTerrainCell(action.blockPos());
		beginOpenDropFall(action, now, world.getBlockState(action.blockPos()));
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
		if (this.committedFallDimension != null
				&& !this.committedFallDimension.equals(this.mob.getWorld().getRegistryKey())) {
			invalidatePlan(ActionInvalidation.TRANSIENT_WORLD_STATE, now);
			return;
		}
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
			invalidatePlan(ActionInvalidation.TRANSIENT_WORLD_STATE, now);
			return;
		}
		if (now > this.actionExpiresAt) {
			invalidatePlan(ActionInvalidation.COMMITTED_FALL_TIMEOUT, now);
			return;
		}
		if (ownsClaim) {
			this.lastDecision = "open-drop-falling";
		}
		this.mob.getNavigation().stop();
	}

	private boolean waitForOpenDropObstacle(TerrainAction action, BlockState hatchState, long now) {
		if (isOpenDropEnvelopeSafe(action, hatchState, true)) {
			this.dynamicObstacleWaitExpiresAt = 0L;
			return false;
		}
		holdPositionForTerrainWait();
		if (this.dynamicObstacleWaitExpiresAt <= 0L) {
			this.dynamicObstacleWaitExpiresAt = now + WORLD_MODIFICATION_CLAIM_WAIT_TICKS;
			this.planExpiresAt = planExpiryForClaimWait(this.planExpiresAt, this.dynamicObstacleWaitExpiresAt);
		} else if (now > this.dynamicObstacleWaitExpiresAt) {
			yieldPlanForContention(now);
			return true;
		}
		if (this.initializedActionIndex == this.actionIndex) {
			this.actionExpiresAt = actionExpiryAfterObstaclePause(
					this.actionExpiresAt, now, this.dynamicObstacleWaitExpiresAt);
			this.planExpiresAt = Math.max(this.planExpiresAt, this.actionExpiresAt);
		}
		this.lastDecision = "open-drop-chute-occupied";
		return true;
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
		this.mob.getMoveControl().moveTo(source.getX() + 0.5D,
				supported ? getStandY(source) : this.mob.getY(), source.getZ() + 0.5D, 0.8D);
		this.mob.getLookControl().lookAt(action.blockPos().getX() + 0.5D,
				action.blockPos().getY() + 0.5D, action.blockPos().getZ() + 0.5D, 30.0F, 30.0F);
	}

	static boolean isValidOpenDropGeometry(BlockPos source, BlockPos hatch, BlockPos landing, int maximumSafeDrop) {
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
				&& drop >= 1 && drop <= maximumSafeDrop;
	}

	private boolean isOpenDropEnvelopeSafe(
			TerrainAction action, BlockState hatchState, boolean checkEntities) {
		if (!isValidOpenDropGeometry(action.sourcePos(), action.blockPos(), action.standPos(),
					this.mob.getMaximumPlannedDrop())
				|| !(hatchState.getBlock() instanceof TrapdoorBlock)
				|| !hatchState.contains(TrapdoorBlock.OPEN)) {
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
		double sourceY = hatchState.get(TrapdoorBlock.OPEN)
				? entry.getY()
				: CrossedTerrainGeometry.findStandY(world, entry, this.mob.getWidth());
		if (!Double.isFinite(sourceY) || landingY >= sourceY) {
			return false;
		}
		double centerX = entry.getX() + 0.5D;
		double centerZ = entry.getZ() + 0.5D;
		double halfWidth = Math.max(0.1D, this.mob.getWidth() * 0.5D - 0.001D);
		double height = Math.max(1.0D, this.mob.getHeight() - 0.002D);
		Box sweep = new Box(centerX - halfWidth, landingY + 0.001D, centerZ - halfWidth,
				centerX + halfWidth, sourceY + height, centerZ + halfWidth);
		Box landingBody = new Box(centerX - halfWidth, landingY + 0.001D, centerZ - halfWidth,
				centerX + halfWidth, landingY + height, centerZ + halfWidth);
		BlockPos minimum = BlockPos.ofFloored(sweep.minX, sweep.minY, sweep.minZ);
		BlockPos maximum = BlockPos.ofFloored(sweep.maxX - 0.0001D, sweep.maxY - 0.0001D, sweep.maxZ - 0.0001D);
		for (BlockPos pos : BlockPos.iterate(minimum, maximum)) {
			if (!isLoaded(pos)) {
				return false;
			}
			BlockState checked = pos.equals(action.blockPos())
					? hatchState.with(TrapdoorBlock.OPEN, true)
					: world.getBlockState(pos);
			if (!checked.getFluidState().isEmpty()
					|| CrossedTerrainGeometry.isHazardous(checked)
					|| CrossedTerrainGeometry.altersUncontrolledFall(checked)) {
				return false;
			}
			for (Box local : checked.getCollisionShape(world, pos).getBoundingBoxes()) {
				if (sweep.intersects(local.offset(pos))) {
					return false;
				}
			}
		}
		if (!checkEntities) {
			return true;
		}
		LivingEntity target = this.objective == null ? null : this.objective.target();
		return world.getOtherEntities(this.mob, sweep, entity -> {
			if (!CrossedTerrainGeometry.isHardTransientTerrainObstacle(entity)) {
				return false;
			}
			return entity != target || !entity.getBoundingBox().intersects(landingBody);
		}).isEmpty();
	}

	private boolean openBlock(World world, BlockPos pos, BlockState state) {
		if (state.getBlock() instanceof DoorBlock || !state.contains(Properties.OPEN)) {
			return false;
		}
		if (!world.setBlockState(pos, state.with(Properties.OPEN, true), Block.NOTIFY_ALL) || !isLoaded(pos)) {
			return false;
		}
		BlockState opened = world.getBlockState(pos);
		return opened.contains(Properties.OPEN) && opened.get(Properties.OPEN);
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
		if (isMutationPermitDenied()) {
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

			if (!urgent && !this.breakAttemptChecked && declinesToBreak()) {
				this.breakAttemptChecked = true;
				this.nextPlanAt = Math.max(
					this.nextPlanAt,
							now + PressureSettings.getTerrainReplanCooldownTicks());
				this.lastDecision = "nonurgent-break-attempt-declined action=" + action;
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
		if (commitTier == BreakTier.NONE || !com.branrod.crossednomad.raid.RaidDestruction.mayBreach(this.mob, action.blockPos())) {
			invalidatePlan(ActionInvalidation.POLICY_CHANGED, now);
			return;
		}

		GravityEnvelope gravityRisk = null;
		BlockPos above = highestAtomicallyRemovedBlock(world, action.blockPos()).up();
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
			ActivitySignManager.recordCrossedBlockBreak(serverWorld, action.blockPos(), state);
		}

		this.mob.recordTerrainBreak();
		com.branrod.crossednomad.raid.RaidDestruction.breached(this.mob, action.blockPos(), state);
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
		return captureGravityEnvelope(this.mob, breakPos, this::hasCollidableEntityIn);
	}

	/** The planner must reject an unsafe falling column before spending on its approach. */
	static boolean hasSafePlannedGravityEnvelope(Crossed mob, BlockPos breakPos) {
		World world = mob.getWorld();
		BlockPos above = highestAtomicallyRemovedBlock(world, breakPos).up();
		if (!isLoaded(world, above)) {
			return false;
		}
		// Dynamic occupancy is rechecked at commit; current actors may have moved by
		// the time a future route reaches this exact work source.
		return !(world.getBlockState(above).getBlock() instanceof FallingBlock)
				|| captureGravityEnvelope(mob, breakPos, box -> false) != null;
	}

	private static BlockPos highestAtomicallyRemovedBlock(World world, BlockPos breakPos) {
		BlockPos companion = atomicDoorCompanion(world, breakPos);
		return companion != null && companion.getY() > breakPos.getY() ? companion : breakPos;
	}

	private static BlockPos atomicDoorCompanion(World world, BlockPos breakPos) {
		if (world == null || breakPos == null || !isLoaded(world, breakPos)) {
			return null;
		}
		BlockState state = world.getBlockState(breakPos);
		if (!(state.getBlock() instanceof DoorBlock)
				|| !state.contains(Properties.DOUBLE_BLOCK_HALF)) {
			return null;
		}
		DoubleBlockHalf half = state.get(Properties.DOUBLE_BLOCK_HALF);
		BlockPos companion = half == DoubleBlockHalf.LOWER ? breakPos.up() : breakPos.down();
		if (!isLoaded(world, companion)) {
			return null;
		}
		BlockState companionState = world.getBlockState(companion);
		return companionState.isOf(state.getBlock())
				&& companionState.contains(Properties.DOUBLE_BLOCK_HALF)
				&& companionState.get(Properties.DOUBLE_BLOCK_HALF) != half
				? companion
				: null;
	}

	private static GravityEnvelope captureGravityEnvelope(
			Crossed mob, BlockPos breakPos, java.util.function.Predicate<Box> occupied) {
		World world = mob.getWorld();
		if (!(world instanceof ServerWorld) || breakPos == null) {
			return null;
		}
		BlockPos companion = atomicDoorCompanion(world, breakPos);
		Set<Long> atomicallyRemoved = companion == null
				? Set.of(breakPos.asLong())
				: Set.of(breakPos.asLong(), companion.asLong());
		BlockPos highestRemoved = companion != null && companion.getY() > breakPos.getY()
				? companion
				: breakPos;

		List<BlockPos> downward = new ArrayList<>();
		BlockPos cursor = highestRemoved.down();
		boolean foundLanding = false;
		while (downward.size() < GRAVITY_ENVELOPE_MAX_CELLS) {
			if (!isLoaded(world, cursor)) {
				return null;
			}

			BlockState state = world.getBlockState(cursor);
			downward.add(cursor.toImmutable());
			if (!atomicallyRemoved.contains(cursor.asLong()) && !FallingBlock.canFallThrough(state)) {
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
		column.add(highestRemoved.toImmutable());
		cursor = highestRemoved.up();
		boolean foundTopBoundary = false;
		while (column.size() < GRAVITY_ENVELOPE_MAX_CELLS) {
			if (!isLoaded(world, cursor)) {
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
		boolean collidableOccupancy = occupied.test(verticalColumnBox(column));
		for (int index = 0; index < column.size(); index++) {
			BlockPos pos = column.get(index);
			if (!isLoaded(world, pos)) {
				return null;
			}
			BlockState state = world.getBlockState(pos);
			boolean removedByBreak = atomicallyRemoved.contains(pos.asLong());
			boolean lowerShaftCell = index > 0 && index <= breakIndex;
			boolean upperFallingCell = index > breakIndex && state.getBlock() instanceof FallingBlock;
			cells.add(new GravityEnvelopeCell(
					true,
					removedByBreak || FallingBlock.canFallThrough(state),
					!removedByBreak && state.getBlock() instanceof FallingBlock,
					state.getFluidState().isEmpty(),
					lowerShaftCell
							? CrossedWorldModificationPolicy.hasLoadedFluidSafeNeighborhood(world, pos)
							: !upperFallingCell
									|| CrossedWorldModificationPolicy.canBreak(world, pos, state, mob),
					!state.hasBlockEntity(),
					state.isAir() || !CrossedBlockBreakHelper.isProtectedFromCrossed(world, pos, state),
					!CrossedTerrainGeometry.isHazardous(state),
					!removedByBreak && !state.getCollisionShape(world, pos).isEmpty(),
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

		if (!this.mob.hasConstructionMaterial()) {
			waitForBuildBudget(now);
			return;
		}

		double placementCenteringDistanceSquared = squaredHorizontalDistanceToCenter(action.sourcePos());
		this.lastPlacementCenteringEvaluationAt = now;
		this.lastPlacementCenteringDistanceSquared = placementCenteringDistanceSquared;
		// The normal center radius can still leave the builder's body inside an
		// adjacent step. Before windup, physically clear that exact support if
		// the same live source/policy/other-body proof still holds.
		boolean clearOwnStepOverlap = action.type() == ActionType.PLACE_STEP
				&& this.initializedActionIndex != this.actionIndex
				&& this.mob.getBoundingBox().intersects(new Box(action.blockPos()))
				&& CrossedTerrainPlanner.canCenterForAdjacentStepSupport(this.mob, action.sourcePos(), action.blockPos());
		if (clearOwnStepOverlap || shouldContinuePlacementCentering(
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
		if (isMutationPermitDenied()) {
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
			if (waitForStepPlacementClearance(action, placement, now)) {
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
		// Once the exact step is ready, clearance is a wait, not extra windup.
		if (this.placementClearanceExpiresAt <= 0L || this.actionTicks < this.requiredActionTicks) {
			this.actionTicks++;
		}

		if (this.actionTicks == 1 || this.actionTicks % 5 == 0) {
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
			// The exact final policy denied placement. Only a still-legal cell
			// occupied exclusively by eligible crew can use the same bounded wait
			// as preinitialization. A later tick must acquire a fresh permit and
			// pass the full final placement policy before material or world changes.
			if (waitForStepPlacementClearance(action, placement, now)) {
				return;
			}
			invalidatePlan(ActionInvalidation.POLICY_CHANGED, now);
			return;
		}
		if (!this.mob.hasConstructionMaterial()) {
			invalidatePlan(ActionInvalidation.POLICY_CHANGED, now);
			return;
		}
		Crossed materialOwner = this.mob.consumeConstructionMaterial();
		if (materialOwner == null) {
			invalidatePlan(ActionInvalidation.POLICY_CHANGED, now);
			return;
		}
		if (!world.setBlockState(action.blockPos(), placement, Block.NOTIFY_ALL)) {
			materialOwner.refundBuildBlock();
			invalidatePlan(ActionInvalidation.EXECUTION_FAILURE, now);
			return;
		}
		materialOwner.commitConstructionMaterial();
		this.mob.swingHand(Hand.MAIN_HAND);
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

		if (!this.mob.hasConstructionMaterial()) {
			waitForBuildBudget(now);
			return;
		}

		if (!ensureActionClaim(action, stand, now)) {
			return;
		}
		if (!isConstructionCommittedJumping() && isMutationPermitDenied()) {
			return;
		}

		if (!isConstructionCommittedJumping() && waitForDynamicObstacle(stand, now)) {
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

				if (this.pillarObstructionDeadline > 0L && now > this.pillarObstructionDeadline) {
					yieldPlanForContention(now);
					return;
				}
				if (this.mob.getArchetype() == CrossedArchetype.NAMED_CREW && pillarPlacementOccupied(base)) {
					beginPillarObstruction(now);
					return;
				}
				// Takeoff is the atomic commitment boundary for a pillar. Reaching this
				// transition means this exact tick already passed the traversal permit,
				// live claim, expected-state, policy, budget, base-geometry, occupancy and
				// centering checks above. Once airborne, vanilla cannot perform a meaningful
				// fresh probe, so this one bounded jump/support/landing sequence must finish
				// without turning UNKNOWN airborne state into a new mutation authorization.
				this.pillarPhase = PillarPhase.COMMITTED_JUMPING;
				if (this.pillarObstructionDeadline > 0L) {
					// A retry admitted before the fixed deadline still owns one
					// physical jump, even if its apex/landing crosses that deadline.
					this.actionExpiresAt = Math.max(this.actionExpiresAt, now + PILLAR_LAND_TIMEOUT_TICKS);
					this.planExpiresAt = Math.max(this.planExpiresAt, this.actionExpiresAt);
				}
				this.mob.getJumpControl().setActive();
			}
			case COMMITTED_JUMPING -> {
				steerToPillarCenter(base);

				// Inside a climbable (vines, ladders) vanilla replaces a jump's upward
				// velocity with its climbing speed, and only while the jump input is still
				// held. A ground-only jump then peaks near 0.57 blocks and never clears the
				// support, so keep the input held for the rest of this committed ascent.
				if (this.mob.isOnGround() || this.mob.isClimbing()) {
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
					if (this.mob.getArchetype() == CrossedArchetype.NAMED_CREW && pillarPlacementOccupied(base)) {
						beginPillarAbort(now);
					} else {
						yieldPlanForContention(now);
					}
					return;
				}
				if (pillarVerticalSourceDisplaced(false, this.mob.getY(), base.getY())
						|| !isWithinWorkReach(base)) {
					invalidatePlan(ActionInvalidation.SOURCE_DISPLACED, now);
					return;
				}

				if (!CrossedWorldModificationPolicy.canPlace(world, base, placement, this.mob)) {
					if (this.mob.getArchetype() == CrossedArchetype.NAMED_CREW
							&& CrossedWorldModificationPolicy.canPlaceAfterActorMoves(world, base, placement, this.mob)
							&& pillarPlacementOccupied(base)) {
						beginPillarAbort(now);
						return;
					}
					invalidatePlan(ActionInvalidation.POLICY_CHANGED, now);
					return;
				}
				Crossed materialOwner = this.mob.consumeConstructionMaterial();
				if (materialOwner == null) {
					invalidatePlan(ActionInvalidation.POLICY_CHANGED, now);
					return;
				}
				if (!world.setBlockState(base, placement, Block.NOTIFY_ALL)) {
					materialOwner.refundBuildBlock();
					invalidatePlan(ActionInvalidation.EXECUTION_FAILURE, now);
					return;
				}

				materialOwner.commitConstructionMaterial();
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
			case ABORT_LANDING -> {
				// No new jump or placement: gravity returns the actor to its original
				// support. The usual claim, geometry and expected-state checks stay live.
				steerToPillarCenter(base);
				if (!this.mob.isOnGround()) { return; }
				if (now > this.pillarObstructionDeadline || this.objective == null
						|| this.objective.target() != this.mob.getTarget()
						|| !this.mob.isValidLiveTarget(this.mob.getTarget())) {
					yieldPlanForContention(now);
					return;
				}
				this.pillarPhase = PillarPhase.CENTERING;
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

	/** Vanilla's full cobblestone placement shape, excluding only the builder. */
	private boolean pillarPlacementOccupied(BlockPos base) {
		return !this.mob.getWorld().doesNotIntersectEntities(this.mob, VoxelShapes.cuboid(new Box(base)));
	}

	private void beginPillarObstruction(long now) {
		if (this.pillarObstructionDeadline == 0L) {
			this.pillarObstructionDeadline = now + ACTION_CLAIM_WAIT_TICKS;
			this.actionExpiresAt = Math.max(this.actionExpiresAt, this.pillarObstructionDeadline);
			this.planExpiresAt = Math.max(this.planExpiresAt, this.actionExpiresAt);
		}
	}

	private void beginPillarAbort(long now) {
		beginPillarObstruction(now);
		this.pillarPhase = PillarPhase.ABORT_LANDING;
		// The clearance deadline never renews. A jump already in progress
		// may finish its natural fall, but cannot start another retry after it.
		this.actionExpiresAt = Math.max(this.actionExpiresAt, now + PILLAR_LAND_TIMEOUT_TICKS);
		this.planExpiresAt = Math.max(this.planExpiresAt, this.actionExpiresAt);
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
						&& (this.objective == null || entity != this.objective.target())
						&& !(entity instanceof Crossed)).isEmpty();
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
			// terrain edge is invalid. Keep the exact action alive through the complete
			// wait so contention alone cannot falsely learn it as a failed edge.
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
		BlockPos reservationObjective = this.objective == null
				? this.plan.objective()
				: this.objective.position();
		UUID reservationObjectiveToken = this.objective == null
				? this.planObjectiveToken
				: this.objective.token();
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
			return true;
		}

		// Contention never authorizes this exact service to choose another route or
		// destination. Traversal owns fresh vanilla probes and retires the task there.
		holdPositionForTerrainWait();

		if (this.claimWaitExpiresAt <= 0L) {
			this.claimWaitExpiresAt = now + claimWaitTicks(action.modifiesWorld());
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

	static long planExpiryForClaimWait(long currentPlanExpiry, long claimWaitExpiry) {
		return Math.max(currentPlanExpiry, claimWaitExpiry + ACTION_TIMEOUT_GRACE_TICKS);
	}

	static boolean planExpiryShouldLearnAction(int initializedActionIndex, int actionIndex) {
		return initializedActionIndex >= 0 && initializedActionIndex == actionIndex;
	}

	private boolean isMutationPermitDenied() {
		return this.permit == null || !this.permit.getAsBoolean();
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

	private void recordCommittedTerrainCell(BlockPos pos) {
		this.committedTerrainCells.add(pos.toImmutable());
		this.nextRetainedRouteRefreshAt = 0L;
		CrossedTerrainCoordinator.recordCommittedCell(this.mob, pos);
	}

	private void completeAction(boolean terrainAccessChanged) {
		if (this.mode == Mode.WATER_EXIT && this.plan != null
				&& this.actionIndex + 1 < this.plan.actions().size()) {
			clearBreakProgress();
			this.actionIndex++;
			resetActionState();
			return;
		}
		this.exactCompleted = true;
		this.failedPlanAttempts = 0;
		clearPlan();
	}

	static boolean shouldRetainPostModificationHandoff(
			boolean naturalPathUsable,
			boolean nextActionModifiesWorld) {
		return naturalPathUsable && !nextActionModifiesWorld;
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

	private boolean isGravitySettling() {
		return this.plan != null
				&& this.actionIndex >= 0
				&& this.actionIndex < this.plan.actions().size()
				&& this.initializedActionIndex == this.actionIndex
				&& this.plan.actions().get(this.actionIndex).type() == ActionType.BREAK
				&& this.breakPhase == BreakPhase.SETTLING
				&& this.gravityEnvelope != null;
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
		return isLoaded(this.mob.getWorld(), pos);
	}

	private static boolean isLoaded(World world, BlockPos pos) {
		return world instanceof ServerWorld serverWorld
				&& serverWorld.isChunkLoaded(new ChunkPos(pos).toLong())
				&& world.isInBuildLimit(pos)
				&& world.getWorldBorder().contains(pos);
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
					&& isDryShoreArrival(squaredHorizontalDistanceToCenter(waypoint),
							this.mob.getBlockPos(), waypoint, isWaterAtCurrentFeet());
		}
		return isWaterWaypointReached(
				waypoint.getY(),
				this.mob.getBlockPos().getY(),
				this.mob.getY(),
				squaredHorizontalDistanceToCenter(waypoint));
	}

	// A 0.60 radius overlaps the adjacent water column. Keep steering there,
	// but preserve a certified shore column even on a waterlogged support.
	static boolean isDryShoreArrival(
			double horizontalDistanceSquared, BlockPos actorFeet, BlockPos shore, boolean atWaterSource) {
		return horizontalDistanceSquared <= 0.36D
				&& (!atWaterSource || (actorFeet.getX() == shore.getX() && actorFeet.getZ() == shore.getZ()));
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

	private int failedPlanBackoffTicks() {
		int cooldown = Math.max(1, PressureSettings.getTerrainReplanCooldownTicks());
		int shift = Math.min(4, Math.max(0, this.failedPlanAttempts - 1));
		return Math.min(MAX_FAILED_PLAN_BACKOFF_TICKS, cooldown << shift);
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
		this.pillarPhase = PillarPhase.CENTERING;
		this.pillarObstructionDeadline = 0L;
		this.placementClearanceExpiresAt = 0L;
		this.initializedClearanceBodies = Set.of();
		this.openDropPhase = OpenDropPhase.CENTERING;
		this.openDropDescentObserved = false;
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

		BlockPos objectivePos = this.objective == null
				? (this.plan == null ? this.planObjectiveSource : this.plan.objective())
				: this.objective.position();
		UUID objectiveToken = this.objective == null ? this.planObjectiveToken : this.objective.token();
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
		if (this.plan == null
				&& this.claimedActionIndex < 0
				&& this.initializedActionIndex < 0
				&& this.lastBreakProgress < 0
				&& this.committedTerrainCells.isEmpty()) {
			this.planObjectiveSource = null;
			this.planObjectiveToken = null;
			this.planDimension = null;
			this.objective = null;
			this.permit = null;
			this.committedTerrainCells.clear();
			this.nextRetainedRouteRefreshAt = 0L;
			return;
		}

		boolean retainRoute = retainCommittedRouteIfPossible();
		if (!retainRoute) {
			CrossedTerrainCoordinator.releaseActiveRoute(this.mob);
		}
		clearBreakProgress();
		this.plan = null;
		this.planObjectiveSource = null;
		this.planObjectiveToken = null;
		this.planDimension = null;
		this.objective = null;
		this.permit = null;
		this.committedTerrainCells.clear();
		this.nextRetainedRouteRefreshAt = 0L;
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

		BlockPos objectivePos = this.objective == null
				? (this.plan == null ? this.planObjectiveSource : this.plan.objective())
				: this.objective.position();
		UUID objectiveToken = this.objective == null ? this.planObjectiveToken : this.objective.token();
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
		COMMITTED_JUMPING,
		ABORT_LANDING,
		LANDING
	}

	private enum OpenDropPhase {
		CENTERING,
		OPENING,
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

	private enum Mode {
		CONSTRUCTION,
		BREACH,
		OPENING,
		WATER_EXIT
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

}
