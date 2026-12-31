package com.branrod.crossednomad.entity.ai;

import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import java.lang.ref.WeakReference;

import com.branrod.crossednomad.CrossedNomad;
import com.branrod.crossednomad.entity.Crossed;
import com.branrod.crossednomad.entity.CrossedArchetype;
import com.branrod.crossednomad.entity.ai.CrossedTerrainPlanner.TerrainAction;
import com.branrod.crossednomad.entity.ai.CrossedTerrainPlanner.ActionType;
import com.branrod.crossednomad.entity.ai.CrossedTerrainPlanner.TerrainActionKey;
import com.branrod.crossednomad.raid.RaidDestruction;
import com.branrod.crossednomad.util.CrossedBlockBreakHelper;
import com.branrod.crossednomad.util.CrossedBlockBreakHelper.BreakTier;
import com.branrod.crossednomad.entity.ai.CrossedTerrainPlanner.TerrainPlan;
import com.branrod.crossednomad.mixin.EntityNavigationAccessor;
import com.branrod.crossednomad.mixin.MoveControlAccessor;
import com.branrod.crossednomad.pressure.PressureSettings;
import com.branrod.crossednomad.util.CrossedNaturalPathProbe;
import com.branrod.crossednomad.util.CrossedNavigationRequest;
import com.branrod.crossednomad.util.CrossedNavigationHelper;
import com.branrod.crossednomad.util.CrossedTerrainCoordinator;
import com.branrod.crossednomad.util.CrossedTerrainGeometry;
import com.branrod.crossednomad.util.ParkourTerrainRevision;
import com.branrod.crossednomad.util.CrossedWorldModificationPolicy;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.DoorBlock;

import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.ai.goal.Goal;
import net.minecraft.entity.ai.pathing.Path;
import net.minecraft.entity.ai.pathing.PathNodeType;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.vehicle.BoatEntity;
import net.minecraft.server.MinecraftServer;
import net.minecraft.registry.tag.FluidTags;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;

/**
 * Sole V2 purposeful movement authority. Vanilla owns travel; bounded exact placement
 * and obstruction work is delegated only after fresh route failure.
 */
public final class CrossedTraversalGoal extends Goal {
	private static final String GROUND_PURSUIT_DEBUG_TAG = "crossed_nomad.ground_pursuit_debug";
	private static final int PROBE_INTERVAL = 10;
	/** How far below a jumping or stepping-down player their ground is still looked for. */
	private static final int MAX_HOP_ABOVE_GROUND = 3;
	/** Least spacing when a good route ran out before the ordinary interval did. */
	private static final int USED_UP_ROUTE_INTERVAL = 3;
	private static final int MAX_PLANS_PER_SERVER_TICK = 4;
	private static final Map<MinecraftServer, CrossedFairPlannerBudget> PLANNER_BUDGETS = new WeakHashMap<>();
	// Isolated p43 physical GameTest bridge. Never affects admission decisions,
	// ticket priority, readiness, task/route ownership, or movement.
	private static long p43GameTestGlobalEventOrder;
	private boolean p43GameTestTelemetryEnabled;
	private boolean p43SchedulerTraceEnabled;
	// Test bridge for the scheduler's already emitted, opt-in, genuine events.
	// Each event is stored on the Goal whose acquire/revoke produced the trace,
	// even when a checked older ticket belongs to another actor.
	private List<String> p43SchedulerTraceEvents;
	private final List<Map<String, Object>> p43GameTestEvents = new java.util.ArrayList<>();
	private String p43GameTestDeniedKey;
	private static final long STRAIGHT_SPRINT_LEASE_TICKS = 12L;
	/** A straight chase only breaks into a sprint for a gap this long; nearer, its ordinary pace closes in. */
	private static final double STRAIGHT_SPRINT_START_DISTANCE = 12.0D;
	private static final long SETTLED_TARGET_TICKS = 26L;
	private long straightSprintUntil = Long.MIN_VALUE;
	private boolean straightSprintFromOwnedWalk;
	private int straightSprintTicks;
	// A rear sprint is authorized only at the actual MoveControl tick by a
	// specific remaining straight owned path segment, never a target prefix.
	private Path rearSprintPath;
	private long rearSprintRequest;
	private PlayerEntity rearSprintTarget;
	private PlayerEntity rearSprintSampleTarget;
	private Vec3d rearSprintSample;
	private long rearSprintSampleAt = Long.MIN_VALUE;
	private static final int MAX_PROBES_PER_SERVER_TICK = 32;
	private static final double RANGED_REPOSITION_DISTANCE_SQUARED = 45.0D;
	private static final double RANGED_BLOCKED_REPOSITION_DISTANCE_SQUARED = 324.0D;
	private static final double RANGED_REPOSITION_DISTANCE = 6.0D;
	private static final double RANGED_REPOSITION_SPEED = 1.08D;
	private static final int RANGED_REPOSITION_RECHECK_TICKS = 18;
	private static final double RANGED_STAND_DISTANCE_SQUARED = 17.0D * 17.0D;
	private static final int RANGED_COME_CLOSER_TICKS = 40;
	private static final int FIRE_LANE_PATIENCE_TICKS = 10;
	private static final int FIRE_LANE_CLOSE_IN_TICKS = 60;
	private static final int BOW_ASIDE_AFTER_TICKS = 200;
	private static final int BOW_ASIDE_TICKS = 300;
	/** Closer than {@link Crossed#putTheBowAside} lasts, or it would be over before they have taken a step. */
	private static final double BOW_ASIDE_WITHIN_SQUARED = 144.0D;
	/** Around a teammate, not around the camp. */
	private static final int MAX_FIRE_LANE_STEPS = 26;
	private static final double RANGED_MAX_LEADER_DISTANCE_SQUARED = 625.0D;
	private static final int MAX_FAILED_RANGED_REPOSITIONS = 3;
	private static final int FAILED_RANGED_REPOSITION_COOLDOWN_TICKS = 60;
	private static final int MAX_FAILED_PLAN_BACKOFF_TICKS = 200;
	private static final int MAX_CONSECUTIVE_PLAN_FAILURES = 5;
	private static final int HARD_PLAN_FAILURE_BACKOFF_TICKS = 600;
	private static final int CROWD_PASSAGE_STALL_TICKS = 10;
	private static final int CROWD_PASSAGE_YIELD_TICKS = 24;
	private static final int CROWD_PASSAGE_COOLDOWN_TICKS = 50;
	private static final double CROWD_BLOCKER_RADIUS_SQUARED = 2.25D;
	private static final double CROWD_YIELD_GAP = 0.35D;
	private static final double CROWD_YIELD_PUSH = 0.04D;
	private static final int TERMINAL_EDGE_HOLD_TICKS = 80;
	private static final double TERMINAL_EDGE_HOLD_RADIUS_SQUARED = 4.0D;
	private static final double RETAINED_CONSTRUCTION_TARGET_DRIFT_SQUARED = 2.0D;
	/** Only one same-player Named vertical step may survive modest canopy-runner motion. */
	private static final double RETAINED_NAMED_PILLAR_TARGET_DRIFT_SQUARED = 16.0D;
	/** Bounded gap between route reservation and the installed exact source approach. */
	private static final long SOURCE_APPROACH_ADMISSION_GRACE_TICKS = 20L;
	private static final double RETAINED_NAMED_PILLAR_TARGET_FROM_SOURCE_SQUARED = 100.0D;
	private static final int MAX_EXHAUSTED_PARTIAL_ENDS = 4;
	/** The exact new step must be physically reached soon; it is not a permanent goal. */
	private static final long COMPLETED_STEP_CONTINUATION_TICKS = 40L;
	// Probes fire almost every tick while a player runs. A search that found nothing from this
	// stand is not repeated until Named moves, the pursuit target shifts, or this window passes.
	private static final long FAILED_V3_EXECUTION_RETRY_TICKS = 10L;
	private static final double FAILED_PARKOUR_PLAN_TARGET_DRIFT_SQUARED = 4.0D;
	private static final Map<MinecraftServer, TraversalProbeBudget> PROBE_BUDGETS = new WeakHashMap<>();
	private final Crossed mob;
	private final List<CrossedObjectiveProvider> providers;
	private final CrossedTraversalGuidance guidance;
	private final TraversalEscalation escalation = new TraversalEscalation();
	private final PlayerParkourTrail parkourTrail = new PlayerParkourTrail();
	/** Per-pursuer sight evidence; shared recording alone never grants witnessed movement. */
	private final PlayerMovementObservation playerMovementObservation = new PlayerMovementObservation();
	private long playerMovementTrackEpoch = Long.MIN_VALUE;
	private long lastReportedPlayerMovementEvent = Long.MIN_VALUE;
	private final PlayerParkourReplay parkourReplay = new PlayerParkourReplay();
	private final CrossedMovementKit movementKit = new CrossedMovementKit();
	/** True while this goal holds Named's vanilla sprint for one committed sprint-jump replay. */
	private boolean parkourSprinting;
	private final PursuitTargetPredictor parkourTargetMotion = new PursuitTargetPredictor();
	private final PursuitTargetPredictor steeringTargetMotion = new PursuitTargetPredictor();
	private final ParkourRouteCommitment parkourRoute = new ParkourRouteCommitment();
	/** Prevents short multi-hop loops that per-search progress scoring cannot see. */
	private final ParkourCycleGuard parkourCycleGuard = new ParkourCycleGuard();
	private final CrossedPursuitWalkCommitment pursuitWalkRoute = new CrossedPursuitWalkCommitment();
	/** Short-range heading decisions between A* probes; executed only by this goal's MOVE control. */
	private final CrossedPursuitSteering pursuitSteering;
	/** Its counterpart in water, for the tiers that can swim. */
	private final CrossedSwimSteering swimSteering;
	private static final long FALLBACK_PROBE_INTERVAL = 40L;
	private long lastFallbackProbeAt = -FALLBACK_PROBE_INTERVAL;
	/** Complete, safe walking routes can still be physically stalled against obstacles. */
	private final CrossedPursuitStallWatch pursuitStallWatch = new CrossedPursuitStallWatch();
	/** A lower, incomplete walking path is not infinite progress toward a player in a crown. */
	private final CrossedElevatedPartialStallWatch elevatedPartialStallWatch = new CrossedElevatedPartialStallWatch();
	private final CrossedExhaustedFrontierWatch exhaustedFrontierWatch = new CrossedExhaustedFrontierWatch();
	private TraversalObjective elevatedPartialObjective;
	private boolean pursuitRecoveryPending;
	private int stalledPursuitRecoveries;
	// Navigation V3 Phase 2 owns one bounded, immutable multimodal route at a time.
	// The physical jump/climb executors remain owned by this Goal and the live world.
	private CrossedRoutePlanner.Result v3Route;
	private int v3RouteStarts;
	private int v3InterceptRouteStarts;
	private int v3Searches;
	private int v3TwoJumpRouteStarts;
	private int v3JumpClimbRouteStarts;
	private int v3RouteEdgeIndex;
	private java.util.UUID v3RouteTargetId;
	private long v3RouteTargetRevision;
	private ServerWorld v3RouteWorld;
	private BlockPos v3RouteTargetStand;
	/** Phase 4B: a certified *future* player stand distinct from the current target snapshot. */
	private BlockPos v3RouteInterceptStand;
	private long v3RouteChosenAt;
	private long v3RouteExpiresAt;
	private long v3RouteEdgeStartedAt;
	private boolean v3RoutePhysicalActionStarted;
	private boolean v3JumpArmed;
	private boolean v3OwnedSprint;
	private int v3RouteStalledTicks;
	private Vec3d v3RouteLastPosition;
	private java.util.UUID v3ObservedTargetId;
	private BlockPos v3ObservedTargetStand;
	private long v3ObservedTargetSince;
	/** A certified route rejected at execution must not trigger the same A* every tick. */
	private BlockPos failedV3ExecutionStand;
	private BlockPos failedV3ExecutionTarget;
	private java.util.UUID failedV3ExecutionTargetId;
	private BlockPos failedV3ExecutionRegionMin;
	private BlockPos failedV3ExecutionRegionMax;
	private long failedV3ExecutionTerrainRevision;
	private int failedV3ExecutionLoadedChunks;
	private long failedV3ExecutionUntil;
	private boolean activeParkourAutonomous;
	/** Launch origin used by both planning-time and live collision revalidation of the active jump. */
	private Vec3d activeParkourValidationOrigin;
	private PlayerParkourTrail.Link lastCompletedAutonomousParkour;
	private final CrossedParkourRecovery parkourFailures = new CrossedParkourRecovery();
	private BlockPos failedParkourPlanLaunch;
	private BlockPos failedParkourPlanTarget;
	private long failedParkourPlanUntil = Long.MIN_VALUE;
	/** World region the failed search probed, and its terrain revision/loaded chunks at failure. */
	private BlockPos failedParkourPlanRegionMin;
	private BlockPos failedParkourPlanRegionMax;
	private long failedParkourPlanTerrainRevision;
	private int failedParkourPlanLoadedChunks;
	private int autonomousParkourStarts;
	private int autonomousParkourRoutePlans;
	private int autonomousParkourRetainedHops;
	private int autonomousParkourRunUps;
	private boolean groundPursuitDebugInitialized;
	private boolean groundPursuitDebugWasOnGround;
	private Vec3d groundPursuitDebugPreviousPos;
	private float groundPursuitDebugPreviousYaw;
	private Path groundPursuitDebugPath;
	private int groundPursuitDebugNodeIndex = -1;
	private long groundPursuitDebugRequest = Long.MIN_VALUE;
	private TraversalObjective objective;
	private Path ownedPath;
	private long ownedRequest = -1L;
	private boolean ownedTaskApproach;
	private static final double MIN_SHORE_ROUTE_DISTANCE = 6.0D;
	private int shoreRouteStarts;
	private boolean aboard;
	private boolean lastRouteSwam;
	private boolean lastSearchUsable;
	private TraversalObjective terminalEdgeHoldObjective;
	private BlockPos terminalEdgeHoldStand;
	private long terminalEdgeHoldUntil;
	private long terminalEdgeHoldLastProbe = Long.MIN_VALUE;
	private long terminalEdgeHoldRequest = -1L;
	private long terminalEdgeLastArmedRequest = -1L;
	private long terminalEdgeSafetyEvidenceAt = Long.MIN_VALUE;
	private String terminalEdgeLastArmDiagnostic = "not-attempted";
	private long probeDeniedUntil;
	private TraversalObjective objectiveAnchor;
	private Vec3d progressPosition;
	// Recenter only a real, overlapping support witnessed by a rejected fresh
	// native route. This is a local reversible MOVE, never a path or mutation permit.
	private record SupportedTreadCenter(TraversalObjective objective, BlockPos stand,
			long request, long deadline, Direction apronFace, BlockPos apronDetour) {}
	private SupportedTreadCenter supportedTreadCenter;
	private long nextSupportedTreadCenterAt;
	private long nextProbeAt;
	/** Where the body and its quarry stood at the last admitted search. */
	private BlockPos probedFrom;
	private BlockPos probedTarget;
	private long freshProbeCount;
	// A blocked actor's already scheduled observation, never a cached path or
	// permission to mutate. The geometry witness is only an early-wakeup trigger.
	private TraversalObjective cadenceObservedObjective;
	private Vec3d cadenceObservedPosition;
	private long cadenceObservedAt = Long.MIN_VALUE;
	private long cadenceObservedTargetRevision = Long.MIN_VALUE;
	private double cadenceCourseX, cadenceCourseZ;
	private TraversalObjective cadenceProbeObjective;
	private Vec3d cadenceProbeTargetPosition;
	private BlockPos cadenceProbeStand, cadenceTerrainMin, cadenceTerrainMax;
	private long cadenceTerrainRevision;
	private BlockState[] cadenceTerrainStates;
	// Independent, short-lived permission to keep a physically advancing owned
	// WALK suffix until its already scheduled observation. Never a FAILED witness.
	private record PartialWalkCadence(TraversalObjective objective, Path path, long request,
			long targetRevision, Vec3d targetPosition, BlockPos min, BlockPos max,
			long terrainRevision, long deadline) {}
	private PartialWalkCadence partialWalkCadence;
	private Vec3d partialWalkPreviousPosition;
	private int partialWalkPreviousNode;
	private long partialWalkProgressAt;
	private BlockPos frontWallWitnessStand;
	private TraversalObjective frontWallWitnessObjective;
	private BlockPos frontWallWitnessEnd;
	// Evidence for another fresh search, never an executable plan suffix.
	private record FrontWallStairWitness(TraversalObjective objective, BlockPos detourEnd,
			Direction face, Direction side, TerrainAction action, long expiresAt, boolean completed,
			boolean needsSourceRecertification, boolean raisedSourceApproach) {}
	private FrontWallStairWitness frontWallStair;
	// Original proof and deadline stay immutable. This separate observation is
	// only evidence that the same runner has remained on a supported crown.
	private BlockPos frontWallStairObservedTarget;
	private long frontWallStairObservedAt = Long.MIN_VALUE;
	private final CrossedTerrainAdmissionPreference terrainAdmissionPreference =
			new CrossedTerrainAdmissionPreference(2L * PROBE_INTERVAL);
	private long frontWallStairReplayCenterRequest = Long.MIN_VALUE;
	private TraversalEscalation.Probe lastProbe = TraversalEscalation.Probe.UNKNOWN;
	private String lastTerrainCancellation;
	private long lastTerrainCancellationAt = Long.MIN_VALUE;
	private boolean arrived;
	// A vanilla partial endpoint where the same objective then failed fresh probes. It is
	// a proven dead end, not progress: re-adopting it from a half-built exterior pillar
	// abandons the climb and resets escalation, looping climb -> descend -> replan.
	private BlockPos adoptedPartialEnd;
	private final HashSet<BlockPos> exhaustedPartialEnds = new HashSet<>();
	// The stand created by the last completed exact bridge/step for the still-current objective.
	// Vanilla's partial path onto that support is the construction's own continuation, not new
	// natural progress, so following it must not discard the confirmed failure evidence.
	private BlockPos constructionContinuationStand;
	private BlockPos constructionContinuationSource;
	private boolean activeCompletedStepReplay;
	private long completedStepCenterRequest = Long.MIN_VALUE;
	private BlockPos centeredDistantBuiltStep;
	private TraversalObjective centeredDistantBuiltObjective;
	private long centeredDistantBuiltAt = Long.MIN_VALUE;
	private boolean followingConstructionContinuation;
	private TraversalObjective constructionContinuationObjective;
	private long constructionContinuationBuiltAt = Long.MIN_VALUE;
	/** Recently gained real altitude must not be immediately traded for a dead-end lower partial. */
	private BlockPos recentlyGainedStand;
	private TraversalObjective recentlyGainedObjective;
	private long recentlyGainedAt = Long.MIN_VALUE;
	/** A real landing on the separately supported upper spur remains fresh after its Path finishes. */
	private BlockPos postStepSpurLandedStand;
	private TraversalObjective postStepSpurLandedObjective;
	private long postStepSpurLandedAt = Long.MIN_VALUE;
	/** A complete *world-supported* short ascent, never a synthetic route or mutation grant. */
	private BlockPos postStepSpurStand;
	private TraversalObjective postStepSpurObjective;
	private Path postStepSpurOwnedPath;
	private long postStepSpurOwnedRequest = -1L;
	private long postStepSpurStartedAt = Long.MIN_VALUE;
	private long postStepSpurLastProgressAt = Long.MIN_VALUE;
	private Vec3d postStepSpurLastProgressPos;
	private long postStepSpurAttemptedBuiltAt = Long.MIN_VALUE;
	/** The ordinary fresh probe must atomically reserve the extra unit first. */
	private long postStepSpurProbeReservedAt = Long.MIN_VALUE;
	// An ordinary Goal-owned coordinate approach to a real paid stair exit.
	// This is neither a player-complete path nor authority to mutate terrain.
	private record CompletedStairApproach(CrossedTerrainCoordinator.CompletedStairTop top,
			TraversalObjective objective, Path path, long request, long expiresAt,
			long proofAt, BlockPos proofTarget, BlockPos proofMin, BlockPos proofMax,
			long proofRevision, long progressAt, Vec3d progressPos) {}
	private CompletedStairApproach completedStairApproach;
	// A successfully completed consecutive PILLAR_UP run is real traversal progress
	// across exact-task replans. Preserve the original run base plus the real supports
	// only while the actor remains on that committed top for the same objective.
	private int retainedPillarBaseY = Integer.MIN_VALUE;
	private BlockPos retainedPillarStand;
	private final CrossedPaidAscent paidAscent = new CrossedPaidAscent();
	private long pendingActionPlannedAt = Long.MIN_VALUE;
	private TraversalObjective retainedPillarObjective;
	private final HashSet<BlockPos> retainedPillarSupports = new HashSet<>();
	private final CrossedConstructionService construction;
	private final CrossedBreachService breach;
	private final CrossedOpeningService opening;
	private final CrossedWaterExitService waterExit;
	private final CrossedVillageDisruptionService villageDisruption;
	private int breachStarts;
	private int openingStarts;
	private TerrainAction pendingAction;
	private CrossedTerrainCoordinator.PillarClearance pillarClearance;
	private BlockPos pillarClearanceDestination;
	private BlockPos pillarClearanceRouteEnd;
	private long pillarClearanceUntil;
	private TraversalObjective pendingConstructionObjective;
	private TraversalObjective pendingBreachObjective;
	private CrossedBreachEnclosure breachEnclosure;
	private final Map<BlockPos, BlockState> taskTerrain = new HashMap<>();
	private long taskExpiresAt;
	private long nextTerrainPlanAt;
	private long breachUnwillingUntil;
	private long lastFreshProbeAt = Long.MIN_VALUE;
	private int constructionStarts;
	private boolean sourceProbeReserved;
	private boolean plannedRouteReserved;
	private boolean ownedRangedReposition;
	private long nextRangedRepositionAt;
	private long nextFireLaneSearchAt;
	private boolean fireLaneStandOutOfReach;
	private int failedRangedRepositions;
	private long rangedRepositionBlockedUntil;
	/** Since when they could shoot, or negative. */
	private long rangedInRangeSince = -1L;
	private int failedTerrainPlanAttempts;
	private boolean worldModificationRestricted;
	private Path certifiedSafePath;
	private TraversalObjective certifiedSafeObjective;
	private long certifiedEvidenceRevision = Long.MIN_VALUE;
	private long certifiedTargetRevision = Long.MIN_VALUE;
	private int fullSafetyScanCount;
	private LivingEntity crowdYieldTarget;
	private Crossed crowdYieldBlocker;
	private LivingEntity crowdObservedTarget;
	private Vec3d crowdProgressPosition;
	private Path crowdYieldPath;
	private long crowdYieldRequest = Long.MIN_VALUE;
	private long crowdYieldMoveRevision = Long.MIN_VALUE;
	private long crowdYieldUntil;
	private long nextCrowdPassageAttemptAt;
	private int crowdStalledTicks;
	private CrossedObjectiveProviders.TargetSnapshot targetSnapshot;
	private TraversalObjective arrivalCheckObjective;
	private boolean arrivalCheckResult;
	private TraversalObjective schedulerPreflightObjective;
	private CrossedObjectiveProviders.TargetSnapshot schedulerPreflightTargetSnapshot;
	private ServerWorld schedulerPreflightWorld;
	private long schedulerPreflightTick = Long.MIN_VALUE;
	private long schedulerPreflightTargetRevision = Long.MIN_VALUE;
	private long schedulerPreflightEvidenceRevision = Long.MIN_VALUE;
	private TraversalObjective guidanceRawObjective;
	private boolean guidanceRawObjectiveResolved;
	private ServerWorld guidanceRawWorld;
	private long guidanceRawTick = Long.MIN_VALUE;
	private long guidanceRawTargetRevision = Long.MIN_VALUE;
	private long guidanceRawEvidenceRevision = Long.MIN_VALUE;

	public CrossedTraversalGoal(Crossed mob, List<CrossedObjectiveProvider> providers) {
		this.mob = mob;
		this.providers = List.copyOf(providers);
		this.guidance = new CrossedTraversalGuidance(mob);
		this.pursuitSteering = new CrossedPursuitSteering(mob);
		this.swimSteering = new CrossedSwimSteering(mob);
		this.construction = new CrossedConstructionService(mob);
		this.breach = new CrossedBreachService(mob);
		this.opening = new CrossedOpeningService(mob);
		this.waterExit = new CrossedWaterExitService(mob);
		this.villageDisruption = new CrossedVillageDisruptionService(mob);
		setControls(EnumSet.of(Control.MOVE));
	}

	/** Test-only opt-in. No observer work during ordinary gameplay. */
	public void p43EnableGameTestEvents() {
		this.p43GameTestTelemetryEnabled = true;
		this.p43GameTestEvents.clear();
		this.p43GameTestDeniedKey = null;
	}

	/** Opt-in only for the 56 real Named fairness GameTest; persisted to server.log. */
	public void p43EnableSchedulerTrace() {
		this.p43SchedulerTraceEnabled = true;
		this.p43SchedulerTraceEvents = new java.util.ArrayList<>();
	}

	/** Test-only drain; the caller sorts by the scheduler's global event order. */
	public List<String> p43DrainSchedulerTraceEvents() {
		if (!this.p43SchedulerTraceEnabled) {
			throw new IllegalStateException("P43_INFRA_INVALID: scheduler trace disabled");
		}
		List<String> result = List.copyOf(this.p43SchedulerTraceEvents);
		this.p43SchedulerTraceEvents.clear();
		return result;
	}

	private void p43RecordSchedulerTrace(String event) {
		CrossedNomad.LOGGER.info("P43_SCHED_TRACE {}", event);
		if (this.p43SchedulerTraceEvents.size() >= 8192) {
			throw new IllegalStateException("P43_INFRA_INVALID: real-request trace buffer overflow");
		}
		this.p43SchedulerTraceEvents.add(event);
	}

	/** Identical immutable event shape and actor/key semantics to the physical baseline. */
	public List<Map<String, Object>> p43DrainGameTestEvents() {
		if (!this.p43GameTestTelemetryEnabled) {
			throw new IllegalStateException("P43_INFRA_INVALID: GameTest Goal telemetry disabled");
		}
		List<Map<String, Object>> result = List.copyOf(this.p43GameTestEvents);
		this.p43GameTestEvents.clear();
		return result;
	}

	private String p43GameTestKey(String site) {
		TraversalObjective task = this.objective;
		if (task == null) return site + "|none";
		return site + "|" + task.kind() + "|" + task.token() + "|" + task.dimension()
				+ "|" + (task.target() == null ? "none" : task.target().getUuid())
				// The moving player's block is a planning input, not a new
				// actor/target fairness identity. The search snapshot records it.
				+ "|" + task.destructiveEntryAllowed()
				+ "|" + task.advisoryActionPos();
	}

	private void p43GameTestEvent(ServerWorld world, String type, String site,
			String key, String snapshot, String outcome, long expandedNodes, long elapsedNanos) {
		if (!this.p43GameTestTelemetryEnabled) return;
		if (this.p43GameTestEvents.size() >= 8192) {
			throw new IllegalStateException("P43_INFRA_INVALID: diagnostic event buffer overflow");
		}
		long order;
		synchronized (CrossedTraversalGoal.class) {
			order = ++p43GameTestGlobalEventOrder;
		}
		Map<String, Object> event = new HashMap<>();
		event.put("order", order);
		event.put("serverTick", world.getServer().getOverworld().getTime());
		event.put("actorId", this.mob.getId());
		event.put("type", type);
		event.put("site", site);
		event.put("key", key);
		event.put("snapshot", snapshot);
		event.put("outcome", outcome);
		event.put("expandedNodes", expandedNodes);
		event.put("elapsedNanos", elapsedNanos);
		this.p43GameTestEvents.add(Map.copyOf(event));
	}

	private String p43GameTestObservedSite(PlannerSite site) {
		return switch (site) {
			case V3 -> "V3";
			case CLIMB -> "CLIMB";
			case WATER -> "WATER_EXIT";
			case TERRAIN -> "TERRAIN_EXACT";
			case FRONT_WALL -> "FRONT_WALL";
			case TERRAIN_BREAK -> "TERRAIN_BREAK";
			case PARKOUR -> "PARKOUR";
		};
	}

	/** Pre-observation occurs only when the actual fair Goal reaches acquisition. */
	private String p43GameTestBeforeFairAdmission(ServerWorld world, String observedSite) {
		if (!this.p43GameTestTelemetryEnabled || observedSite == null) return null;
		String key = p43GameTestKey(observedSite);
		if (this.p43GameTestDeniedKey != null) {
			if (this.p43GameTestDeniedKey.equals(key)) {
				p43GameTestEvent(world, "PENDING", observedSite, key, "", "", 0L, 0L);
			} else {
				p43GameTestEvent(world, "WITHDRAWN", observedSite,
						this.p43GameTestDeniedKey, "", "", 0L, 0L);
				this.p43GameTestDeniedKey = null;
			}
		}
		return key;
	}

	/** Post-observation occurs only after fair.acquire returned the real decision. */
	private void p43GameTestAfterFairAdmission(ServerWorld world, String observedSite,
			String key, boolean admitted) {
		if (key == null) return;
		p43GameTestEvent(world, admitted ? "ADMITTED" : "DENIED",
				observedSite, key, "", "", 0L, 0L);
		this.p43GameTestDeniedKey = admitted ? null : key;
	}

	/**
	 * Observational fingerprint only. No live caching or scheduler decisions use
	 * this incomplete signature. The existing test labels it OBSERVED, not VERIFIED.
	 */
	private String p43GameTestSnapshot(ServerWorld world, String site,
			boolean canConstruct, boolean canBreak, boolean canOpen,
			Set<TerrainActionKey> failed, double goalRange, int pillarBase) {
		if (!this.p43GameTestTelemetryEnabled) return "";
		BlockPos start = this.mob.getBlockPos();
		BlockPos target = this.objective.position();
		BlockPos min = new BlockPos(Math.min(start.getX(), target.getX()) - 48,
				Math.min(start.getY(), target.getY()) - 24,
				Math.min(start.getZ(), target.getZ()) - 48);
		BlockPos max = new BlockPos(Math.max(start.getX(), target.getX()) + 48,
				Math.max(start.getY(), target.getY()) + 24,
				Math.max(start.getZ(), target.getZ()) + 48);
		long revision = ParkourTerrainRevision.revision(world, min, max);
		List<String> failedKeys = failed.stream().map(String::valueOf).sorted().toList();
		return "OBSERVED:" + site + "|" + p43GameTestKey(site)
				+ "|actor=" + this.mob.getPos() + "/" + this.mob.getVelocity()
				+ "/" + this.mob.isOnGround() + "/" + this.mob.isInFluid()
				+ "|target=" + (this.objective.target() == null ? "none"
						: this.objective.target().getPos() + "/"
								+ this.objective.target().getVelocity())
				+ "|permissions=" + canConstruct + "/" + canBreak + "/" + canOpen
				+ "|goalRange=" + goalRange + "|pillar=" + pillarBase
				+ "|materials=" + this.mob.getBuildBlocksAvailable()
				+ "|failed=" + failedKeys + "|worldRevision=" + revision
				+ "|loaded=" + world.isChunkLoaded(new ChunkPos(start).toLong())
				+ "/" + world.isChunkLoaded(new ChunkPos(target).toLong());
	}

	private void p43GameTestResult(ServerWorld world, String site, String snapshot,
			TerrainPlan result, boolean actualMutation, long elapsedNanos) {
		if (!this.p43GameTestTelemetryEnabled) return;
		p43GameTestEvent(world, "RESULT", site, p43GameTestKey(site), snapshot,
				actualMutation ? "ACTION" : "NO_ACTION",
				result == null ? -1L : result.expandedNodes(), elapsedNanos);
		// Diagnostic-only receipt of the actual selected mutation, not another planner call.
		if ("FRONT_WALL".equals(site) && result != null) {
			TerrainAction action = firstMutation(result);
			if (action != null) {
				Map<String, Object> receipt = new HashMap<>(this.p43GameTestEvents.getLast());
				receipt.put("firstType", action.type().name());
				receipt.put("firstSource", action.sourcePos().toShortString());
				receipt.put("firstBlock", action.blockPos().toShortString());
				receipt.put("firstStand", reservationStand(action).toShortString());
				this.p43GameTestEvents.set(this.p43GameTestEvents.size() - 1, Map.copyOf(receipt));
			}
		}
	}

	@Override
	public boolean canStart() {
		if (this.mob.getVehicle() instanceof BoatEntity) {
			clearSchedulerPreflight();
			return true;
		}
		if (this.construction.isCommittedJumping() || this.construction.isLanding()
				|| this.breach.isSettling() || this.opening.isCommittedFall()
				|| this.villageDisruption.isActive()) {
			clearSchedulerPreflight();
			return true;
		}
		if (this.parkourReplay.isActive() || this.movementKit.isActive()) {
			clearSchedulerPreflight();
			return this.mob.isAlive();
		}
		TraversalObjective raw = currentObjective(false);
		cacheSchedulerPreflight(raw);
		return raw != null;
	}

	@Override
	public boolean shouldContinue() { return canStart(); }

	@Override
	public boolean canStop() {
		return !this.construction.isCommittedJumping() && !this.construction.isLanding()
				&& !this.breach.isSettling() && !this.opening.isCommittedFall()
				&& !this.parkourReplay.isActive() && !this.movementKit.isActive();
	}

	@Override
	public boolean shouldRunEveryTick() { return true; }

	@Override
	public void start() {
		clearSupportedTreadCenter();
		this.nextSupportedTreadCenterAt = 0L;
		clearBlockedProbeCadence();
		this.exhaustedFrontierWatch.clear();
		revokePlannerTicket();
		clearV3Route();
		this.lastSearchUsable = false;
		this.lastRouteSwam = false;
		clearFailedV3Execution();
		this.pursuitWalkRoute.clear();
		this.pursuitSteering.clear();
		this.swimSteering.clear();
		this.pursuitStallWatch.clear();
		this.elevatedPartialStallWatch.clear();
		this.elevatedPartialObjective = null;
		this.pursuitRecoveryPending = false;
		clearTerminalEdgeHold();
		clearRetainedPillarContinuity();
		clearPostStepSpurLanding();
		this.terminalEdgeLastArmedRequest = -1L;
		this.terminalEdgeSafetyEvidenceAt = Long.MIN_VALUE;
		this.objective = null;
		this.objectiveAnchor = null;
		this.nextProbeAt = 0L;
		resetEscalationEvidence();
	}

	@Override
	public void stop() {
		clearSupportedTreadCenter();
		clearBlockedProbeCadence();
		this.frontWallStair = null;
		this.frontWallStairReplayCenterRequest = Long.MIN_VALUE;
		clearPillarClearance();
		this.exhaustedFrontierWatch.clear();
		revokePlannerTicket();
		this.mob.setSwimsFreely(false);
		clearV3Route();
		clearFailedV3Execution();
		this.pursuitWalkRoute.clear();
		this.pursuitSteering.clear();
		this.swimSteering.clear();
		this.pursuitStallWatch.clear();
		this.elevatedPartialStallWatch.clear();
		this.elevatedPartialObjective = null;
		this.pursuitRecoveryPending = false;
		clearTerminalEdgeHold();
		clearPostStepSpurLanding();
		this.terminalEdgeLastArmedRequest = -1L;
		this.terminalEdgeSafetyEvidenceAt = Long.MIN_VALUE;
		clearSchedulerPreflight();
		clearGuidanceRawObjective();
		CrossedObjectiveProviders.retireWarningActivityForTraversalStop(this.providers, this.mob);
		this.guidance.stop();
		cancelTerrainTask("goal-stopped");
		this.villageDisruption.cancel();
		this.parkourReplay.reset();
		this.activeCompletedStepReplay = false;
		this.centeredDistantBuiltStep = null;
		this.centeredDistantBuiltObjective = null;
		this.centeredDistantBuiltAt = Long.MIN_VALUE;
		this.playerMovementObservation.reset();
		this.playerMovementTrackEpoch = Long.MIN_VALUE;
		this.movementKit.reset();
		syncParkourSprint();
		this.activeParkourAutonomous = false;
		this.lastCompletedAutonomousParkour = null;
		this.parkourCycleGuard.clear();
		this.parkourRoute.clear();
			clearAutonomousParkourFailure();
			clearFailedParkourPlan();
			resetGroundPursuitDebug();
			stopOwnedPath();
		this.objective = null;
		this.objectiveAnchor = null;
		this.progressPosition = null;
		this.arrived = false;
		this.lastProbe = TraversalEscalation.Probe.UNKNOWN;
		clearExhaustedPartialEnds();
		clearRetainedPillarContinuity();
		resetCrowdPassageState();
		clearPathSafetyCertification();
		resetEscalationEvidence();
	}

	@Override
	public void tick() {
		if (this.mob.getVehicle() instanceof BoatEntity) {
			// The boat moves them, and their BoatCrossing the boat.
			if (!this.aboard) { stop(); }
			this.aboard = true;
			return;
		}
		this.aboard = false;
		// Early-return movement/terrain owners must not inherit a crowd lease.
		if (this.crowdObservedTarget != null && !crowdPassageEligible(this.crowdObservedTarget)) {
			resetCrowdPassageState();
		}
		observeFrontWallStairTarget(this.mob.getWorld().getTime());
		updateStraightSprint(this.mob.getWorld().getTime());
		this.arrivalCheckObjective = null;
		if (this.construction.isCommittedJumping() || this.construction.isLanding()) {
				this.elevatedPartialStallWatch.pauseForExactTask(this.mob.getWorld().getTime());
			// Grounded CENTERING already passed the same-tick fresh failed probe before
			// takeoff. The jump is now an atomic one-support commitment, and LANDING is
			// the bounded continuation after that support is placed. Do not resolve a new
			// objective mid-air, but keep executor validity and every live commit check.
			if (!this.mob.isAlive() || !this.construction.isValid(this.mob.getWorld().getTime())) {
				cancelTerrainTask("committed-construction-invalid");
			} else {
				tickExactTask(this.mob.getWorld().getTime());
			}
			return;
		}
		if (this.breach.isSettling()) {
				this.elevatedPartialStallWatch.pauseForExactTask(this.mob.getWorld().getTime());
			// The changed block is irreversible. Finish only its bounded observation even
			// after target loss/drift or a newly usable route; no objective selection or
			// further mutation occurs until settlement is complete.
			if (!this.mob.isAlive() || !this.breach.isValid(this.mob.getWorld().getTime())) {
				cancelTerrainTask("breach-settlement-invalid");
			} else {
				tickExactTask(this.mob.getWorld().getTime());
			}
			return;
		}
		if (this.opening.isCommittedFall()) {
				this.elevatedPartialStallWatch.pauseForExactTask(this.mob.getWorld().getTime());
			// Opening the hatch makes descent irreversible. Finish only the bounded fall
			// observation before resolving a new objective or probing another route.
			if (!this.mob.isAlive() || !this.opening.isValid(this.mob.getWorld().getTime())) {
				cancelTerrainTask("committed-opening-invalid");
			} else {
				tickExactTask(this.mob.getWorld().getTime());
			}
			return;
		}
		if (this.parkourReplay.isActive()) {
			boolean replayOwnsTick = tickActiveParkourReplay();
			syncParkourSprint();
			if (replayOwnsTick) {
				return;
			}
		}
		if (this.movementKit.isActive() && tickActiveCustomMovement()) {
			return;
		}
		if (this.v3Route != null && this.mob.getWorld() instanceof ServerWorld v3World) {
			// A grid route is only useful while the straight chase is obstructed.
			if (!this.v3RoutePhysicalActionStarted && canSteerPursuit() && updateDirectPursuit(v3World)) {
				clearV3Route();
			} else if (tickV3Route(v3World, v3World.getTime())) {
				return;
			}
		}
					TraversalObjective raw = consumeSchedulerPreflightOrResolve();
				CrossedObjectiveProviders.TargetSnapshot resolutionTarget = this.targetSnapshot;
				TraversalObjective next = this.guidance.refresh(raw);
				if (this.guidance.isArrivalSearchExhausted(raw)) {
					retireCompletedLocalWarningIfSearchExhausted(raw);
					raw = currentObjective(true);
					resolutionTarget = this.targetSnapshot;
					next = this.guidance.refresh(raw);
				}
			if (next == null) {
			stop();
			return;
		}
		long now = this.mob.getWorld().getTime();
			if (this.frontWallStair != null && !liveFrontWallStair(next, now)) {
				this.frontWallStair = null;
				this.frontWallStairReplayCenterRequest = Long.MIN_VALUE;
			}
			if (tickFrontWallStairReplayCenter(next, now)) { return; }
			if (tickSupportedTreadCenter(next, now)) { return; }
		if (this.villageDisruption.isActive()) {
			if (next.kind() != TraversalObjective.Kind.VILLAGE_DISRUPTION) {
				this.villageDisruption.cancel();
			} else {
				this.objective = next;
				stopOwnedPath();
				this.villageDisruption.tick();
				return;
			}
		}
					// Same-player drift may preserve a plateau, but a new pursuit
					// token/dimension or changed mutation permissions must never inherit it.
						if (this.elevatedPartialObjective != null) {
							TraversalObjective watched = this.elevatedPartialObjective;
							boolean changedWitness = !sameRetainedPillarObjective(watched, next)
									|| next.target() != this.mob.getTarget()
									|| !this.mob.isValidLiveTarget(next.target());
							// A same-player teleport or large canopy reversal is a NEW terrain
							// problem, even if the pursuit token/UUID remains unchanged.
							// Never reuse the earlier region's first FAILED probe to authorize
							// a mutation at the player's newly reached location.
							boolean abruptDrift = next.position().getSquaredDistance(watched.position()) > 49.0D
									|| Math.abs(next.position().getY() - watched.position().getY()) > 2;
							if (changedWitness || abruptDrift || !this.elevatedPartialStallWatch.isTracking()) {
								boolean wasWatching = this.elevatedPartialStallWatch.isTracking();
								this.elevatedPartialStallWatch.clear();
								this.elevatedPartialObjective = null;
								if (wasWatching && (changedWitness || abruptDrift)) {
									resetEscalationEvidence();
								}
							}
						}
					// A native step can touch down with only its outer footprint supported.
					// Finish that exact owned local landing before target drift or a fresh
					// lower partial can replace the command.
					if (tickDistantBuiltStepCenter(next, now)) { return; }
					if (this.mob.getWorld() instanceof ServerWorld clearanceWorld
							&& tickPillarClearance(clearanceWorld, next, now)) { return; }
					boolean changed = !next.sameDestination(this.objectiveAnchor);
					if (this.postStepSpurLandedObjective != null
							&& !sameRetainedPillarObjective(this.postStepSpurLandedObjective, next)) {
						clearPostStepSpurLanding();
					}
				// Retain one exact obstruction only when target identity and entrance relevance
				// hold. A certified sealed chamber may justify far-away target movement.
				boolean targetDrift = next.target() != null && this.objective != null
						&& !next.position().equals(this.objective.position());
			boolean rejoinDrift = next.kind() == TraversalObjective.Kind.GROUP_REJOIN
					&& this.objective != null && !next.position().equals(this.objective.position());
				boolean retainWaterExit = this.waterExit.isActive()
						&& canRetainWaterExitForMovingTarget(this.objective, next);
			boolean retainBreach = this.pendingAction != null && this.pendingAction.type() == ActionType.BREAK
					&& canRetainLocalBreach(next);
				// A moving player's refreshed block position invalidates old routes by default.
				// One already-selected construction mutation may survive bounded same-target
				// drift when it still moves toward that target; it will replan immediately
				// after the mutation. Independent fresh FAILED-probe evidence also survives
				// same-target movement so the 10-tick escalation gate remains reachable.
				boolean retainConstruction = this.pendingAction != null
						&& CrossedConstructionService.isConstruction(this.pendingAction.type())
						&& canRetainLocalConstruction(next);
				boolean retainPursuitFailureEvidence = this.pendingAction == null
					&& this.objective != null
					&& this.objective.kind() == TraversalObjective.Kind.PURSUIT
					&& next.kind() == TraversalObjective.Kind.PURSUIT
					&& next.target() != null && next.target() == this.objective.target()
					&& this.mob.isValidLiveTarget(next.target())
					&& java.util.Objects.equals(next.token(), this.objective.token())
					&& next.dimension().equals(this.objective.dimension())
					&& java.util.Objects.equals(next.advisoryActionPos(), this.objective.advisoryActionPos())
					&& next.destructiveEntryAllowed() == this.objective.destructiveEntryAllowed();
				// Ordinary coordinate drift is still a new destination snapshot.
				// Only the blocked actor's existing probe deadline may survive it.
				boolean keepPartialWalk = observeProgressingPartialCadence(next, now);
				boolean keepBlockedProbeDeadline = observeBlockedProbeCadence(next, now);
				// Phase 1B: same-player one-block zigzags do not evict an owned, still-usable
				// complete walking route. The immutable committed target/course sets a bounded
				// switching cost; meaningful reversals, obstructions and identity changes replan.
				boolean retainGroundPursuit = (changed || targetDrift)
						&& canRetainCommittedPursuitWalk(next, now);
					// A forward-running player can move beyond the old endpoint a few
					// ticks BEFORE the existing 10-tick probe. Keep only the safe owned
					// WALK command moving until that deadline; never certify its old
					// endpoint as COMPLETE for the player's new position.
					boolean holdForwardPursuit = (changed || targetDrift)
							&& !retainGroundPursuit && canHoldForwardPursuitWalk(next, now);
					boolean retainCompletedStep = (changed || targetDrift)
							&& canContinueCompletedStepWalk(next, now);
						// A real same-player diagonal move changes the generic objective
						// anchor, but must not stop the exact Goal-owned, still-safe
						// post-step upward route before its stricter owner/support/lease
						// retention check below has a chance to run.
						boolean retainPostStepSpur = (changed || targetDrift)
								&& this.postStepSpurStand != null
								&& canRetainPostStepSpur(next, now);
					boolean retainCompletedStair = canRetainCompletedStairApproach(next, now);
					if (!retainCompletedStair && this.completedStairApproach != null) {
						retireCompletedStairApproach();
						this.nextProbeAt = 0L;
					}
					boolean invalidated = (changed || targetDrift || rejoinDrift)
									&& !retainGroundPursuit && !holdForwardPursuit && !retainCompletedStep
									&& !retainPostStepSpur && !retainCompletedStair && !keepPartialWalk
								&& !retainWaterExit && !retainBreach && !retainConstruction;
						if (invalidated) {
							// Only the queue's physical observation survives a small same-player
							// coordinate drift. Ordinary path and escalation invalidation is unchanged.
							boolean retainCrowdPassage = retainPursuitFailureEvidence
									&& next.target() instanceof PlayerEntity
									&& this.crowdObservedTarget == next.target()
									&& resolutionTarget != null && resolutionTarget.matches(next.target())
									&& next.position().getY() == this.objective.position().getY()
									&& next.position().getSquaredDistance(this.objective.position()) <= 4.0D
									&& crowdPassageEligible(next.target());
							// Coordinate drift of the SAME chased player does not change
							// the physical unsupported lip. Keep its safety lease, but let
							// all ordinary path and task invalidation run as usual.
							if (this.mob.getArchetype() == CrossedArchetype.NAMED_CREW
									&& this.terminalEdgeHoldObjective != null
									&& next.position().getY() <= this.terminalEdgeHoldObjective.position().getY()
									&& sameLivePursuitForTerminalHold(this.terminalEdgeHoldObjective, next)) {
								this.terminalEdgeHoldObjective = next;
							} else {
								clearTerminalEdgeHold();
							}
							clearExhaustedPartialEnds();
						if (!sameRetainedPillarObjective(this.retainedPillarObjective, next)) {
							clearRetainedPillarContinuity();
						}
						if (this.terminalEdgeHoldStand == null) {
							this.terminalEdgeSafetyEvidenceAt = Long.MIN_VALUE;
						}
				if (changed) { this.objectiveAnchor = next; }
				cancelTerrainTask("objective-changed-or-target-drift");
					this.construction.resetFailures();
					this.breach.resetFailures();
					this.opening.resetFailures();
					this.waterExit.resetFailures();
				this.nextTerrainPlanAt = now;
					this.failedTerrainPlanAttempts = 0;
					if (!retainPursuitFailureEvidence) { resetEscalationEvidence(); }
					this.progressPosition = this.mob.getPos();
			if (!keepBlockedProbeDeadline) { this.nextProbeAt = 0L; }
			this.arrived = false;
			clearPathSafetyCertification();
			if (!retainCrowdPassage) { resetCrowdPassageState(); }
				if (changed && !isComplete(this.ownedPath, next)) {
					stopOwnedPath();
				}
				} else if (changed) {
					// Reversible water escape, bounded same-target construction, or a
					// still-relevant exact breach keeps its task while the live objective
					// follows the target.
						this.objectiveAnchor = next;
			}
				boolean speedChanged = this.objective != null && Double.compare(this.objective.speed(), next.speed()) != 0;
				this.objective = next;
				debugGroundPursuitMotion(now, next, changed, targetDrift);
			if (speedChanged && this.ownedPath != null && this.mob.getNavigation() instanceof CrossedNavigationRequest request
					&& request.crossedNomad$getRequestRevision() == this.ownedRequest) {
				// Vanilla can replace the Path during recalculation without replacing our command.
				this.mob.getNavigation().setSpeed(next.speed());
			}
			if (handleRangedMovement(next, now, resolutionTarget)) {
				// The straight run that brought them into range is over. Left standing, it took them on towards the player.
				this.pursuitSteering.clear();
				this.arrived = false;
				return;
			}
				if (this.arrived && !isArrived(next)) {
				invalidated = true;
				this.arrived = false;
				this.nextProbeAt = 0L;
			}
			if (this.mob.getMoveControl() instanceof CrossedGroundMoveControl feet && feet.swimsFromLava()) {
				// Climbing out has to wait, or it drags them to the very bank the lava comes over.
				if (this.waterExit.isActive()) { this.waterExit.cancel(); }
				stopOwnedPath();
				return;
			}
			if (trySwimPursuit(next, now)) { return; }
			if (this.waterExit.isActive()) {
				stopOwnedPath();
				tickWaterExitTask(now);
				return;
			}
					// A supported post-step spur remains an ordinary Goal-owned vanilla
					// route. Invalidate it every tick, even when fresh probing is denied.
						if (this.postStepSpurStand != null && !canRetainPostStepSpur(next, now)) {
							// Metadata may be older than a newer, independently certified
							// complete player route. Stop ONLY the exact original spur
							// request; never revoke a successor or a foreign MOVE owner.
							if (stillOwnsPostStepSpurRequest() || stillOwnsPostStepSpurCommand()) { stopOwnedPath(); }
							else { clearPostStepSpurMetadataOnly(); }
						}
				// A one-block support already placed under a moving canopy runner has
				// a bounded, certified walking continuation. Complete that physical
				// ascent before reacquiring more lower partial paths. Each tick checks
				// live path safety, ownership, target identity and the actual support.
				if (this.constructionContinuationBuiltAt != Long.MIN_VALUE
						&& this.followingConstructionContinuation) {
					if (canContinueCompletedStepWalk(next, now)) {
						return;
					}
					clearConstructionContinuation();
					this.nextProbeAt = 0L;
				}
				if (this.pendingAction == null
						&& !isArrived(next)
						&& this.waterExit.isAtWaterSource()
						// Whoever is going somewhere swims on while there is a way on; put back on the near bank they would only step in again.
						&& !(next.target() == null && this.lastSearchUsable)
						// Leaving the water abandons a swimming chase. The last search that really ran decides;
						// one merely postponed by the shared budget says nothing.
						&& !(next.kind() == TraversalObjective.Kind.PURSUIT
								&& (this.lastSearchUsable
										// Stepping off the shore after a player is not a reason to plan a way back out.
										|| this.mob.isStrongSwimmer() && !this.mob.isTouchingWater()
												&& next.target() instanceof PlayerEntity))
					&& this.mob.getWorld() instanceof ServerWorld waterWorld
					&& tryStartImmediateWaterExit(waterWorld, now)) {
				stopOwnedPath();
				tickWaterExitTask(now);
				return;
			}
				Path live = this.mob.getNavigation().getCurrentPath();
			boolean safeLive = isSafe(live);
			if (live != null && !safeLive) {
				// Discard unsafe owned routes without stopping an unrelated command.
				stopOwnedPath();
				this.ownedPath = null;
				live = null;
			}
					boolean liveComplete = safeLive && isCompleteAfterSafetyCheck(live, next);
					if (liveComplete) { this.exhaustedFrontierWatch.clear(); }
					if (liveComplete
							|| next.kind() != TraversalObjective.Kind.PURSUIT
							|| !(next.target() instanceof PlayerEntity)
							|| this.mob.getArchetype() != CrossedArchetype.NAMED_CREW) {
						this.elevatedPartialStallWatch.clear();
							this.elevatedPartialObjective = null;
					} else if (this.pendingAction != null) {
						this.elevatedPartialStallWatch.pauseForExactTask(now);
					}
				brakeFinishedPartialAtUnsupportedEdge(live, liveComplete, now);
			boolean progressed = observeProgress(now, live);
			if (handleCrowdPassageYield(next, now, progressed, resolutionTarget)) {
			return;
		}
			// A path can be complete and terrain-safe yet make no physical progress
			// (for example after a door or obstacle changes). Reconsider only a
			// grounded, active player pursuit; arrivals and exact tasks never qualify.
			boolean activeCompletePursuit = next.kind() == TraversalObjective.Kind.PURSUIT
					&& next.target() instanceof PlayerEntity player
					&& this.mob.getTarget() == player && this.mob.isValidLiveTarget(player)
					&& (this.pursuitSteering.isDirect() || liveComplete && live != null && !live.isFinished()
							&& this.ownedPath != null && !this.ownedTaskApproach
							&& this.mob.getNavigation() instanceof CrossedNavigationRequest ownedRequest
							&& ownedRequest.crossedNomad$getRequestRevision() == this.ownedRequest)
					&& !this.arrived && this.pendingAction == null && !this.ownedRangedReposition
					&& !this.pursuitSteering.isHolding()
					&& this.mob.isOnGround() && !this.mob.isInFluid() && !this.mob.hasVehicle()
					&& (!this.mob.isInAttackRange(player)
							|| !CrossedNavigationHelper.isReadyForMelee(this.mob, player));
			if (this.pursuitStallWatch.shouldRecover(
					activeCompletePursuit ? next.target().getUuid() : null,
					this.mob.getPos(), now, activeCompletePursuit)) {
				this.pursuitRecoveryPending = true;
				this.nextProbeAt = 0L;
				this.pursuitSteering.suspendDirect(now);
			}
			if (!activeCompletePursuit) { this.pursuitRecoveryPending = false; }
			if (tryDirectPursuit(next, now)) {
				return;
			}

			if (this.pendingAction != null) {
			if (!service().isActive() && !refreshPlannedRouteReservation()) {
				invalidated = true;
				cancelTerrainTask("planned-route-lease-lost");
					deferTerrainContentionRetry(now);
					this.nextProbeAt = 0L;
					return;
			} else if (!terrainContextValid(now)) {
				invalidated = true;
				cancelTerrainTask("terrain-context-invalid");
				this.nextTerrainPlanAt = now + PressureSettings.getTerrainReplanCooldownTicks();
				this.nextProbeAt = 0L;
					} else if (service().isActive() || atPendingActionSource()) {
				// Exact work still requires a same-tick failed objective probe. While merely
				// travelling to the source, keep the normal cadence instead of recomputing A*
				// every server tick.
				this.nextProbeAt = 0L;
			}
		}

		if (hasOutrunUsedUpRoute(next, live, now)) { this.nextProbeAt = now; }
		if (now < this.nextProbeAt || now < this.probeDeniedUntil) {
			return;
		}
		this.sourceProbeReserved = this.pendingAction != null && !service().isActive()
				&& !atPendingActionSource() && !hasTaskApproach();
			boolean arrivalCandidateProbe = next.kind() == TraversalObjective.Kind.STRUCTURE_SEARCH
					&& this.guidance.isArrivalSearch() && !liveComplete;
				// An opened shell or newly altered interior can provide a real vanilla exit.
				// Reserve the extra probe atomically; denial cannot authorize mutation.
				boolean shellOpened = this.pendingAction != null && this.breachEnclosure != null
						&& this.breachEnclosure.hasOpenedShell(this.mob);
				boolean interiorChanged = this.pendingAction != null && this.breachEnclosure != null
						&& this.breachEnclosure.hasPotentialInteriorEscapeChange(this.mob, now);
				boolean potentialExit = shellOpened || interiorChanged;
						// An already complete live player route makes the optional spur
						// impossible. Never consume a second global probe unit for it.
						boolean potentialSpurProbe = !liveComplete
								&& canReservePostStepSpurProbe(next, now);
					// An uninstalled continuation can require a second fresh vanilla
					// search to the paid-for stand after the objective search. Charge
					// that potential call atomically with the primary probe, just as
					// for the local source/exit/spur. Denial leaves the witness intact.
					boolean potentialCompletedStepProbe = !liveComplete
							&& canReserveCompletedStepContinuationProbe(next, now);
					CrossedTerrainCoordinator.CompletedStairTop completedStairCandidate =
							!liveComplete && this.completedStairApproach == null
							&& eligibleCompletedStairApproach(next) && this.mob.isOnGround()
							? CrossedTerrainCoordinator.findCompletedStairTop(this.mob, next.position(), next.token())
							: null;
					int probeCost = freshProbeAdmissionCost(
						this.sourceProbeReserved, next.kind() == TraversalObjective.Kind.STRUCTURE_SEARCH,
							arrivalCandidateProbe, liveComplete) + (potentialExit ? 1 : 0)
							+ (potentialSpurProbe ? 1 : 0)
							+ (potentialCompletedStepProbe ? 1 : 0)
							+ (completedStairCandidate != null ? 1 : 0);
				boolean shoreProbeReserved = mayNeedShoreRoute(next);
				if (shoreProbeReserved) { probeCost++; }
				if (!(this.mob.getWorld() instanceof ServerWorld world)
						|| !(this.mob.getNavigation() instanceof EntityNavigationAccessor)
						|| !this.mob.isOnGround() && !this.mob.isInFluid() && !this.mob.hasVehicle()
						|| !acquireProbe(world, now, probeCost, invalidated)) {
					this.lastProbe = TraversalEscalation.Probe.UNKNOWN;
						this.postStepSpurProbeReservedAt = Long.MIN_VALUE;
					this.terminalEdgeSafetyEvidenceAt = Long.MIN_VALUE;
			this.escalation.recordFreshProbe(now, this.lastProbe);
				this.probeDeniedUntil = probeRetryAt(now, this.mob.getId());
			return;
		}

		this.probedFrom = this.mob.getBlockPos().toImmutable();
		this.probedTarget = next.position().toImmutable();
		this.nextProbeAt = now + PROBE_INTERVAL;
		// Every admitted observation retires the prior blocked-clock witness.
		// Only a freshly classified FAILED result may arm another one.
		this.cadenceProbeObjective = null;
		this.partialWalkCadence = null;

		// Even a cached/live complete route or close combat must first pass a fresh probe.
		Path fresh = arrivalCandidateProbe ? null : raw.target() == null
				? CrossedNaturalPathProbe.findFreshPathTo(this.mob, raw.position(), 0)
				: CrossedNaturalPathProbe.findFreshPathTo(this.mob, raw.target(), 1);
			if (next.kind() == TraversalObjective.Kind.STRUCTURE_SEARCH) {
				if (!this.guidance.isArrivalSearch() && (isComplete(fresh, raw) || isArrived(raw))) {
					this.guidance.finishCandidate(false);
					stopOwnedPath();
					cancelTerrainTask("structure-candidate-complete");
					this.objective = raw;
					this.objectiveAnchor = raw;
					next = raw;
					live = null;
						liveComplete = false;
						resetEscalationEvidence();
				} else if (liveComplete) {
					fresh = live;
			} else {
				if (!this.guidance.reserveCandidateProbe()) {
					this.guidance.finishCandidate(false);
					stopOwnedPath();
					return;
				}
				fresh = CrossedNaturalPathProbe.findFreshPathTo(this.mob, next.position(), 0);
			}
		}
			this.freshProbeCount++;
			this.lastFreshProbeAt = now;
			boolean recoveringStalledPursuit = this.pursuitRecoveryPending;
			this.pursuitRecoveryPending = false;
			if (recoveringStalledPursuit) { this.stalledPursuitRecoveries++; }
			this.arrived = isArrived(next);
			if (shoreProbeReserved && tryShoreRoute(world, next, fresh, now)) { return; }
			this.lastRouteSwam = crossesWater(world, fresh);
					boolean complete = fresh == live ? liveComplete : isComplete(fresh, next);
						if (complete) {
							this.elevatedPartialStallWatch.clear();
							this.elevatedPartialObjective = null;
						}
			if (!complete && !liveComplete && !this.arrived
					&& tryStartSupportedTreadCenter(world, next, fresh, now)) {
				return;
			}
			// The target can be beyond vanilla's finite search horizon while a trapped
			// breacher has a newly opened *nearby* exit. Ask vanilla about the local exit
			// only if no safe complete target path exists; this never authorizes mutation.
				boolean checkingLocalExit = !complete && !liveComplete && potentialExit;
				Path openedExit = checkingLocalExit ? this.breachEnclosure.freshOpenedExit(this.mob) : null;
				if (checkingLocalExit && openedExit == null && interiorChanged) {
					// Only cache a genuinely admitted, unsuccessful local path; never a
					// budget denial, successful exit, or objective-only probe.
					this.breachEnclosure.noteInteriorExitProbeFailed(this.mob, now);
				}
				if (openedExit != null) {
					this.lastProbe = TraversalEscalation.Probe.USABLE;
					this.terminalEdgeSafetyEvidenceAt = Long.MIN_VALUE;
				this.escalation.recordFreshProbe(now, this.lastProbe);
				cancelTerrainTask("certified-local-exit-open");
				stopOwnedPath();
				resetTerrainPlanBackoff(now);
				if (this.mob.getNavigation().startMovingAlong(openedExit, next.speed())) {
					rememberOwnedPath(0, false);
				}
				resetEscalationEvidence();
				return;
			}
					boolean usefulPartial = this.pendingAction == null
						&& next.kind() != TraversalObjective.Kind.STRUCTURE_SEARCH
						&& isUsefulPartial(fresh, next);
					// A complete/live player route always wins. Otherwise a real paid
					// staircase can offer an independently complete coordinate approach
					// and supported onward proof, without granting any mutation permit.
					if (!complete && !liveComplete && !this.arrived && this.pendingAction == null
							&& (this.mob.getBuildBlocksAvailable() == 0 || this.completedStairApproach != null)
							&& tryCompletedStairApproach(world, next, fresh, completedStairCandidate, now)) {
						this.lastProbe = TraversalEscalation.Probe.USABLE;
						this.terminalEdgeSafetyEvidenceAt = Long.MIN_VALUE;
						resetEscalationEvidence();
						return;
					}
					// Real height already paid for with this actor's own supports is
					// genuine ascent progress. A fresh lower partial that would walk
					// back down off it toward the runner's ground projection is not.
					if (usefulPartial && !complete && !liveComplete && !fresh.reachesTarget()
							&& fresh.getEnd() != null
							&& holdsPaidAscent(world, next, fresh.getEnd().y,
									highestRemainingPathNodeY(fresh), now)) {
						usefulPartial = false;
					}
							boolean exhaustedFrontier = observeExhaustedFrontier(fresh, next,
									complete, liveComplete, now);
					// A runner moving across a high crown can generate endlessly fresh
					// horizontal partial paths several blocks below their feet. Give the
					// natural approach time to gain real height. Only after sustained
					// nearby vertical stagnation may such a LOWER partial cease to be
					// classified as progress. The standard fresh-FAILED-probe and
					// collision-certified terrain gates still decide any recovery.
					if (usefulPartial && !complete && !liveComplete && !this.arrived
							&& !fresh.reachesTarget()
							&& this.mob.getArchetype() == CrossedArchetype.NAMED_CREW
							&& next.kind() == TraversalObjective.Kind.PURSUIT
							&& next.target() instanceof PlayerEntity player
							&& this.mob.getTarget() == player && this.mob.isValidLiveTarget(player)
							&& this.mob.isOnGround() && !this.mob.isInFluid() && !this.mob.hasVehicle()) {
						this.elevatedPartialObjective = next;
						if (this.elevatedPartialStallWatch.rejectLowerPartial(
									player.getUuid(), this.mob.getPos(), player.getPos(),
									fresh.getEnd().getBlockPos(),
									fresh.getLength() - Math.max(0, fresh.getCurrentNodeIndex()),
									highestRemainingPathNodeY(fresh), now)) {
							usefulPartial = false;
								// Old measured wall-obstruction time may independently confirm
								// TraversalEscalation with only ONE new FAILED probe. That older
								// evidence predates the now-certified elevated-partial plateau;
								// discard it on the first veto so a second independent, admitted
								// fresh FAILED probe at least ten ticks later is necessary.
								if (this.elevatedPartialStallWatch.consumeNewStall()) {
									resetEscalationEvidence();
								}
								if (groundPursuitDebugEnabled(next)) {
									CrossedNomad.LOGGER.info(
											"[GroundPursuitDebug] event=ELEVATED_PARTIAL_STALLED tick={} mob={} actor={} player={} freshEnd={} pathNodes={} maxPathY={} stillRequiresFreshFailures=true",
											now, this.mob.getId(), this.mob.getPos(), player.getPos(),
											fresh.getEnd().getBlockPos(), fresh.getLength(), highestRemainingPathNodeY(fresh));
								}
						}
					}
					this.postStepSpurProbeReservedAt = potentialSpurProbe ? now : Long.MIN_VALUE;
				// Phase 2: a certified Crossed-owned multimodal route may win over a safe
				// vanilla detour, or provide a complete alternative to an incomplete one.
				// Budget exhaustion means UNKNOWN, never evidence for block mutation.
				// A real denied terrain request at this same grounded source gets one
				// opportunity to use the shared budget before another optional V3 search.
				// Complete/live/useful natural routes retain their normal precedence.
				boolean deferV3ForTerrain = !complete && !liveComplete && !usefulPartial
						&& !this.arrived && preferDeniedTerrainAdmission(world, next, now);
				if (deferV3ForTerrain && this.p43GameTestTelemetryEnabled) {
					CrossedNomad.LOGGER.info("P43_TERRAIN_ADMISSION_PREFERENCE tick={} actor={}", now, this.mob.getId());
				}
				V3Selection v3Selection = deferV3ForTerrain ? V3Selection.DEFERRED : tryStartV3Route(world, next,
						// The old complete path has failed to move this actor for 32 ticks.
						// Let a separately certified alternative compete without its stale ETA.
						recoveringStalledPursuit ? null : complete ? fresh : liveComplete ? live : null, now);
				if (v3Selection == V3Selection.STARTED) { return; }
				if (!complete && !liveComplete && !this.arrived && this.pendingAction == null
						&& potentialCompletedStepProbe
						&& tryStartCompletedStepContinuation(world, next, now)) {
					return;
				}
				// A budget-limited V3 attempt is UNKNOWN about its own frontier. It does
				// not overwrite the separately admitted vanilla/world failure evidence:
				// existing proven terrain fallbacks must not be starved forever by a
				// repeatedly deferred optional custom search.
				TerrainPlan frontWallPlan = null;
				BlockPos detourEnd = usefulPartial && !fresh.reachesTarget()
						&& highestRemainingPathNodeY(fresh) < next.position().getY()
						? fresh.getEnd().getBlockPos() : null;
				// The alternative competes only with a real incomplete detour. Once
				// selected, a second fresh failure may confirm the same source witness,
				// but ordinary failed probes retain the original exact terrain planner.
				if (detourEnd == null && !usefulPartial
						&& this.mob.getBlockPos().equals(this.frontWallWitnessStand)
						&& sameRetainedPillarObjective(this.frontWallWitnessObjective, next)
						&& this.frontWallWitnessObjective.position().getSquaredDistance(next.position()) <= 49.0D) {
					detourEnd = this.frontWallWitnessEnd;
				}
				if (!complete && !liveComplete && !this.arrived && this.pendingAction == null) {
					BlockPos competingDetour = isConstructionContinuation(fresh, this.constructionContinuationStand)
							? null : detourEnd;
					frontWallPlan = selectFrontWallPreference(world, next, competingDetour, now,
							!usefulPartial && this.lastFreshProbeAt == now);
					if (frontWallPlan != null && usefulPartial) {
						// The incomplete lower route cannot reach the live player, while this
						// current stand has a complete certified upper approach. Only the
						// separately admitted fresh natural probe becomes FAILED here.
						if (!frontWallPlan.start().equals(this.frontWallWitnessStand)
								|| !sameRetainedPillarObjective(this.frontWallWitnessObjective, next)
								|| this.frontWallWitnessObjective.position().getSquaredDistance(next.position()) > 49.0D) {
							resetEscalationEvidence();
						}
						this.frontWallWitnessStand = frontWallPlan.start();
						this.frontWallWitnessObjective = next;
						this.frontWallWitnessEnd = detourEnd;
						usefulPartial = false;
						stopOwnedPath();
					}
				}
				// A crowded builder standing against a verified seven-high wall may
				// already be at the end of its vanilla lower partial. The old
				// sideways-detour witness then disappears, even though a fully
				// certified shareable staircase could reach the same moving player.
				// Test only after independently confirmed fresh failures; the
				// global FRONT_WALL planner admission and all real-world placement
				// checks remain unchanged. No partial/fabricated MOVE is issued.
				if (frontWallPlan == null && detourEnd == null && !complete && !liveComplete
						&& !usefulPartial && !this.arrived && this.pendingAction == null
						&& this.lastFreshProbeAt == now && this.escalation.isConfirmed()
						&& fresh != null && fresh.getEnd() != null && !fresh.reachesTarget()
						&& highestRemainingPathNodeY(fresh) < next.position().getY()
						&& isSafe(fresh) && hasNearbyNamedPursuitCrowd(world, next)) {
					// This MUST be an actual lower path terminal from the admitted,
					// terrain-safe vanilla probe. The player's elevated block itself
					// is not a detour witness and cannot certify a wall crossing.
					BlockPos observedLowerEnd = fresh.getEnd().getBlockPos();
					TerrainPlan crowdedStair = certifyFrontWallPreference(
							world, next, observedLowerEnd, now);
					if (stairSide(crowdedStair) != null) {
						frontWallPlan = crowdedStair;
						this.frontWallWitnessStand = crowdedStair.start();
						this.frontWallWitnessObjective = next;
						this.frontWallWitnessEnd = observedLowerEnd;
					}
				}
				if (frontWallPlan == null) {
					this.frontWallWitnessStand = null;
					this.frontWallWitnessObjective = null;
					this.frontWallWitnessEnd = null;
				}
				debugGroundPursuitProbe(now, next, changed, targetDrift, live, fresh, complete, usefulPartial);
					boolean continuationPartial = usefulPartial && !complete
							&& isConstructionContinuation(fresh, this.constructionContinuationStand);
						// A verified post-construction continuation is actual progress
						// evidence, not an exhausted lower frontier. Retire the witness
						// before classifying or adopting that independently safe route.
						if (continuationPartial && exhaustedFrontier
								&& canContinueCompletedStepWalk(next, now)) {
							this.exhaustedFrontierWatch.clear();
							exhaustedFrontier = false;
						}
							if (exhaustedFrontier && this.exhaustedFrontierWatch.consumeNewExhaustion()) {
								// Do not clear a verified construction continuation before
								// it has had its independent precedence check above.
								resetEscalationEvidence();
								continuationPartial = false;
							}
					boolean sharedRouteConflict = usefulPartial
							&& CrossedTerrainCoordinator.shouldYieldToSharedRoute(
									this.mob, next.position(), next.token(),
									remainingNaturalRouteCells(fresh));
					this.lastProbe = complete || usefulPartial && !exhaustedFrontier || this.arrived
						? TraversalEscalation.Probe.USABLE : TraversalEscalation.Probe.FAILED;
					rememberBlockedProbeCadence(world, next, complete || liveComplete || this.arrived);
				this.lastSearchUsable = this.lastProbe == TraversalEscalation.Probe.USABLE;
				if (continuationPartial) {
					this.escalation.recordConstructionContinuationProbe();
				} else {
					this.escalation.recordFreshProbe(now, this.lastProbe);
					clearConstructionContinuation();
				}
				if (complete) {
						this.frontWallStair = null;
					// A complete vanilla route is newer topology evidence than any
					// previously exhausted partial endpoint for this objective. Keeping
					// those dead-end markers can suppress legitimate partial progress if
					// the complete route later disappears after another terrain change.
					clearExhaustedPartialEnds();
					clearRetainedPillarContinuity();
				} else if (this.lastProbe == TraversalEscalation.Probe.FAILED) {
					noteExhaustedPartialEnd(this.mob.getBlockPos());
				}
				this.terminalEdgeSafetyEvidenceAt = !complete && !liveComplete && !this.arrived
						&& this.pendingAction == null
						&& (this.lastProbe == TraversalEscalation.Probe.FAILED || sharedRouteConflict)
						? now : Long.MIN_VALUE;
				// A previously owned terminal x5 ceases to be a gap when an exact
				// service places x6. Vanilla then clears the old finished path, often
				// leaving no adoptable partial from an actor already standing on x6.
				// A fresh failed probe, or an incomplete partial that must yield to
				// another builder, cannot carry the actor safely past the next gap.
				// Recheck physical support at the new lip before stopping the partial;
				// the previous support's hold may have retired when x6 was placed.
				if (!complete && !liveComplete && this.pendingAction == null
						&& (this.lastProbe == TraversalEscalation.Probe.FAILED
								|| usefulPartial && sharedRouteConflict)
						&& this.mob.getWorld() instanceof ServerWorld edgeWorld) {
				armFailedProbeTerminalEdgeHold(edgeWorld, next, now);
			}
			// Phase 1C: an immediately executable, complete top-out to the player may
			// outperform a *very* long walking detour. Partial climbs never replace it.
			if ((complete || liveComplete)
					&& tryStartFasterCertifiedClimb(world, next, complete ? fresh : live, now)) {
				return;
			}
			// Phase 1A: a complete walk is a candidate, not an automatic winner for Named
			// pursuing a player. The shortcut probe only reads geometry and route costs.
			if ((complete || liveComplete)
					&& tryStartFasterCertifiedShortcut(world, next,
							complete ? fresh : live, now)) {
				return;
			}

		// Coordinate arrival retires travel at its radius; entity pursuit keeps its live-route behavior.
		if (!recoveringStalledPursuit && (!this.arrived || next.target() != null)
				&& liveComplete && !live.isFinished()) {
			cancelTerrainTask("safe-live-complete-path");
			resetTerrainPlanBackoff(now);
			if (next == raw) { this.guidance.publish(raw, live, true); }
		// A transient failed recomputation cannot evict a still-valid natural route.
			resetEscalationEvidence();
			if (this.ownedPath != null) { refreshPursuitWalkCommitment(now); }
			return;
		}
			if (this.arrived) {
				cancelTerrainTask("objective-arrived");
					resetTerrainPlanBackoff(now);
					stopOwnedPath();
			if (next.kind() == TraversalObjective.Kind.VILLAGE_DISRUPTION) {
				if (this.villageDisruption.start(next)) {
					this.villageDisruption.tick();
				}
				return;
			}
					if (next.kind() == TraversalObjective.Kind.STRUCTURE_SEARCH) {
						boolean arrivalSearch = this.guidance.isArrivalSearch();
						this.guidance.finishCandidate(true);
						if (arrivalSearch) {
							if (!this.guidance.selectArrivalAlternative(raw)) {
								retireCompletedLocalWarningIfSearchExhausted(raw);
							}
							return;
						}
					}
				if (next.kind() == TraversalObjective.Kind.HUNT || next.kind() == TraversalObjective.Kind.RAID) {
					this.mob.markHuntingPartyInvestigationReached();
				}
					if (next == raw) {
						if (this.guidance.selectArrivalAlternative(raw)) {
							this.arrived = false;
						} else {
							retireCompletedLocalWarningIfSearchExhausted(raw);
						}
						}
						return;
				}
			if (sharedRoutePreemptsUsefulPartial(complete, usefulPartial, sharedRouteConflict)) {
				cancelTerrainTask("shared-route-useful-partial");
							stopOwnedPath();
					resetTerrainPlanBackoff(now);
					return;
				}
			if (complete || usefulPartial && !exhaustedFrontier) {
				cancelTerrainTask(complete ? "fresh-complete-path" : "fresh-useful-partial-path");
						resetTerrainPlanBackoff(now);
					}
				if (complete && next == raw) { this.guidance.publish(raw, fresh, true); }
				if (!complete && next.kind() == TraversalObjective.Kind.STRUCTURE_SEARCH) {
					boolean arrivalSearch = this.guidance.isArrivalSearch();
					this.guidance.finishCandidate(false);
					stopOwnedPath();
					if (arrivalSearch && !this.guidance.selectArrivalAlternative(raw)) {
						retireCompletedLocalWarningIfSearchExhausted(raw);
					}
					return;
				}
				if (usefulPartial
						&& shouldAttemptParkourReplay(complete, true, this.lastProbe)
						&& tryStartParkourReplay(world, next, fresh, now)) {
					return;
				}
				if (usefulPartial && tryStartCustomClimb(world, next, now)) {
					return;
				}
						// Complete player routes, certified V3 and parkour have already won
						// their precedence checks. Only then consider one real, complete,
						// very short supported uphill spur against a non-reaching FIRST-DOWN
						// player partial. Never veto legitimate down/up routes globally.
						if (!complete && !liveComplete && !this.arrived && this.pendingAction == null) {
							if (canRetainPostStepSpur(next, now)
									|| tryStartPostStepSpur(world, next, fresh, now)) {
								return;
							}
						}
					if (usefulPartial && !exhaustedFrontier) {
					// Equipped actors may choose a fully certified existing paid stair
					// instead of the lower partial they would otherwise install. Do not
					// replace a construction continuation, FAILED-probe terrain work,
					// complete player route, or any earlier certified movement choice.
					if (!complete && !liveComplete && !this.arrived && !continuationPartial
							&& this.mob.getBuildBlocksAvailable() > 0
							&& completedStairCandidate != null
							&& tryCompletedStairApproach(world, next, fresh, completedStairCandidate, now)) {
						this.lastProbe = TraversalEscalation.Probe.USABLE;
						this.terminalEdgeSafetyEvidenceAt = Long.MIN_VALUE;
						resetEscalationEvidence();
						return;
					}
					long requestBefore = groundPursuitDebugRequestRevision();
					Path pathBefore = this.mob.getNavigation().getCurrentPath();
					if (this.mob.getNavigation().startMovingAlong(fresh, next.speed())) {
						rememberOwnedPath(next.target() == null ? 0 : 1, false);
						debugGroundPursuitReissue(now, next, "useful-partial", requestBefore, pathBefore,
								this.mob.getNavigation().getCurrentPath());
					this.adoptedPartialEnd = fresh.getEnd().getBlockPos().toImmutable();
					this.followingConstructionContinuation = continuationPartial;
				}
				if (!continuationPartial) {
					resetEscalationEvidence();
					rememberProgressingPartialCadence(world, next, now);
				}
				return;
			}
					if (!complete) {
						if (this.pendingAction == null) {
							Path shared = this.guidance.reuse(raw);
							if (isComplete(shared, raw)) {
								if (this.mob.getNavigation().startMovingAlong(shared, raw.speed())) { rememberOwnedPath(raw.target() == null ? 0 : 1, false); }
								resetTerrainPlanBackoff(now);
								resetEscalationEvidence();
								return;
							}
						}
						if (shouldAttemptParkourReplay(complete, false, this.lastProbe)
								&& tryStartParkourReplay(world, next, fresh, now)) {
							return;
						}
						if (tryStartCustomClimb(world, next, now)) {
							return;
						}
						if (this.pendingAction == null
								&& this.escalation.isConfirmed() && this.guidance.selectAlternative(raw)) { return; }
					}
			if (this.lastProbe == TraversalEscalation.Probe.FAILED
					&& CrossedTerrainCoordinator.shouldYieldToSharedRoute(
							this.mob, next.position(), next.token())
					&& !independentCertifiedFrontWallAction(frontWallPlan, next, now)) {
				// Annotate the same actual admitted result; never add an admission or search.
				if (this.p43GameTestTelemetryEnabled && frontWallPlan != null) {
					for (int i = this.p43GameTestEvents.size() - 1; i >= 0; i--) {
						Map<String, Object> event = this.p43GameTestEvents.get(i);
						if ("RESULT".equals(event.get("type")) && "FRONT_WALL".equals(event.get("site"))
								&& Long.valueOf(world.getServer().getOverworld().getTime()).equals(event.get("serverTick"))) {
							Map<String, Object> receipt = new HashMap<>(event);
							receipt.put("sharedRouteYield", true);
							this.p43GameTestEvents.set(i, Map.copyOf(receipt));
							break;
						}
					}
				}
				cancelTerrainTask("shared-route-failed-probe-yield");
					stopOwnedPath();
					resetTerrainPlanBackoff(now);
					return;
				}
					if (!complete && (this.pendingAction != null || this.escalation.isConfirmed())) {
				if (this.pendingAction == null) { planTerrain(world, now, frontWallPlan); }
			if (this.pendingAction != null) {
				approachOrExecute(world, now);
				return;
			}
		}
				// Keep an already owned safe path moving while the independently
				// confirmed failure waits for admission. Do not reissue the exhausted
				// terminal or stop an unrelated navigation owner.
				if (exhaustedFrontier) { return; }

					if (complete) {
				long requestBefore = groundPursuitDebugRequestRevision();
				Path pathBefore = this.mob.getNavigation().getCurrentPath();
					if (recoveringStalledPursuit) {
						// Yarn 1.21.1 EntityNavigation.startMovingAlong retains the old Path
						// (including its stuck node index) when an otherwise fresh path is
						// equalsPath-equivalent. Retire only our owned command before admitting
						// the independently certified complete replacement.
						stopOwnedPath();
					}
				if (this.mob.getNavigation().startMovingAlong(fresh, next.speed())) {
				// Vanilla may retain an equivalent live Path instead of the supplied object.
						rememberOwnedPath(next.target() == null ? 0 : 1, false);
						debugGroundPursuitReissue(now, next, "complete", requestBefore, pathBefore,
								this.mob.getNavigation().getCurrentPath());
				}
		} else if (changed) {
			stopOwnedPath();
		}
		}

	/**
	 * Local steering may only act for an ordinary grounded or falling chase of the current player.
	 * Committed jumps, climbs, terrain work, ranged spacing and edge holds keep exclusive control.
	 */
	/**
	 * A route that was good when searched has been walked to its end and the player has moved on. Waiting out the
	 * ordinary interval would leave the body standing in the open, so the next search is due at once.
	 */
	private boolean hasOutrunUsedUpRoute(TraversalObjective next, Path live, long now) {
		return next.kind() == TraversalObjective.Kind.PURSUIT && next.target() instanceof PlayerEntity
				&& (live == null || live.isFinished()) && !this.arrived && this.pendingAction == null
				&& this.lastProbe == TraversalEscalation.Probe.USABLE
				&& now - this.lastFreshProbeAt >= USED_UP_ROUTE_INTERVAL
				&& this.mob.isOnGround() && !this.mob.isInFluid()
				&& (!next.position().equals(this.probedTarget) || !this.mob.getBlockPos().equals(this.probedFrom));
	}

	private boolean canSteerPursuit() {
		return this.objective != null && this.objective.kind() == TraversalObjective.Kind.PURSUIT
				&& this.objective.target() instanceof PlayerEntity player
				&& this.mob.getTarget() == player && this.mob.isValidLiveTarget(player)
				&& !this.parkourReplay.isActive() && !this.movementKit.isActive()
				&& !this.waterExit.isActive() && !this.villageDisruption.isActive()
				&& !isTerrainServiceSteering()
				&& !this.ownedRangedReposition && !isCrowdPassageYielding()
				&& !this.mob.isInFluid() && !this.mob.hasVehicle() && !this.mob.isClimbing();
	}

	private boolean updateDirectPursuit(ServerWorld world) {
		long now = world.getTime();
		PlayerEntity player = (PlayerEntity) this.objective.target();
		return this.pursuitSteering.updateDirect(world, player, steeringTargetVelocity(player, now),
				steeringGroundSpeed(this.objective.speed()), now);
	}

	/** Named share the witnessed parkour history; the others only need where the player is heading now. */
	private Vec3d steeringTargetVelocity(PlayerEntity player, long now) {
		if (this.mob.getArchetype() == CrossedArchetype.NAMED_CREW) {
			return this.parkourTargetMotion.velocity(now);
		}
		this.steeringTargetMotion.observe(player.getUuid(), player.getPos(), player.isOnGround(), now);
		return this.steeringTargetMotion.velocity(now);
	}

	private double steeringGroundSpeed(double speed) {
		return CrossedJumpTiming.steadyGroundSpeed(speed * this.mob.getAttributeValue(
				net.minecraft.entity.attribute.EntityAttributes.GENERIC_MOVEMENT_SPEED));
	}

	/**
	 * A straight, physically certified corridor to the live player is stronger evidence than any block
	 * path to where they stood: no terrain plan or waypoint is needed while it holds. A* is only
	 * refreshed at a low cadence, so a corridor that closes hands over to a live route, not a pause.
	 */
	private boolean tryDirectPursuit(TraversalObjective next, long now) {
		if (!(this.mob.getWorld() instanceof ServerWorld world) || !canSteerPursuit()
				|| this.mob.shouldUseRangedAttack(next.target()) || !updateDirectPursuit(world)) {
			return false;
		}
		cancelTerrainTask("direct-pursuit-corridor");
		this.exhaustedFrontierWatch.clear();
		revokePlannerTicket();
		resetTerrainPlanBackoff(now);
		this.parkourRoute.clear();
		clearTerminalEdgeHold();
		clearConstructionContinuation();
		clearExhaustedPartialEnds();
		clearRetainedPillarContinuity();
		resetEscalationEvidence();
		this.elevatedPartialStallWatch.clear();
		this.elevatedPartialObjective = null;
		this.pursuitRecoveryPending = false;
		this.lastProbe = TraversalEscalation.Probe.USABLE;
		this.lastSearchUsable = true;
		this.arrived = isArrived(next);
		// The first tick the corridor closes must be free to ask A* for the way around.
		this.nextProbeAt = now;
		refreshFallbackPath(world, next, now);
		leaseStraightSprint((PlayerEntity) next.target(), now);
		return true;
	}

	/**
	 * The straight chase answers before the route planner that used to grant this lease. It only asks for
	 * the sprint, and once begun lets it run: {@link #updateStraightSprint} still certifies the level corridor
	 * and owned path each tick and ends it at the close pursuit band.
	 */
	private void leaseStraightSprint(PlayerEntity player, long now) {
		boolean running = now <= this.straightSprintUntil && !this.straightSprintFromOwnedWalk;
		if (this.rearSprintPath == null && !this.pursuitSteering.isHolding()
				&& (running || this.mob.squaredDistanceTo(player)
						>= STRAIGHT_SPRINT_START_DISTANCE * STRAIGHT_SPRINT_START_DISTANCE
								&& hasWitnessedSprintCourse(player, now))
				&& this.mob.isPhase3ASafeFastGround(player)) {
			this.straightSprintUntil = now + STRAIGHT_SPRINT_LEASE_TICKS;
			this.straightSprintFromOwnedWalk = false;
		}
	}

	/**
	 * The route planner's own bar for committing to a sprint: a runner watched long enough to predict, or one
	 * who has kept to the same block for {@link #SETTLED_TARGET_TICKS}. A first glimpse earns the ordinary pace.
	 */
	private boolean hasWitnessedSprintCourse(PlayerEntity player, long now) {
		BlockPos target = player.getBlockPos().toImmutable();
		if (!CrossedInterceptChoice.select(target, this.parkourTargetMotion.predict(this.mob.getPos(), now),
				this.parkourTargetMotion.velocity(now), this.mob.getPos(),
				this.mob.getVisibilityCache().canSee(player)).equals(target)) {
			return true;
		}
		return observeTargetStand(player, target, now) >= SETTLED_TARGET_TICKS;
	}

	/** Ticks this player has kept to {@code stand}, shared by every sprint and route commitment. */
	private long observeTargetStand(PlayerEntity player, BlockPos stand, long now) {
		if (!player.getUuid().equals(this.v3ObservedTargetId) || !stand.equals(this.v3ObservedTargetStand)) {
			this.v3ObservedTargetId = player.getUuid();
			this.v3ObservedTargetStand = stand;
			this.v3ObservedTargetSince = now;
		}
		return now - this.v3ObservedTargetSince;
	}

	/**
	 * While a strong swimmer is in the water, the swim steering owns the chase and the ground machinery
	 * rests. The first dry tick is free to probe, so the run picks up where the swim ended.
	 */
	private boolean trySwimPursuit(TraversalObjective next, long now) {
		LivingEntity quarry = next.target();
		boolean chase = next.kind() == TraversalObjective.Kind.PURSUIT && quarry instanceof PlayerEntity
				&& this.mob.getTarget() == quarry && this.mob.isValidLiveTarget(quarry);
		this.mob.setSwimsFreely(chase);
		if (!(this.mob.getWorld() instanceof ServerWorld world) || !this.mob.isStrongSwimmer()
				|| !this.mob.isTouchingWater() || this.mob.hasVehicle()
				|| !chase && !((next.kind() == TraversalObjective.Kind.SEARCH || next.kind() == TraversalObjective.Kind.ACTIVITY
						|| next.kind() == TraversalObjective.Kind.RAID) && quarry == null)) {
			return false;
		}
		if (!this.swimSteering.update(world, chase ? quarry : null, next.position(),
				steeringGroundSpeed(next.speed()) * CrossedSwimMotion.SWIM_TO_RUN, now,
				cost -> now >= this.probeDeniedUntil && acquireProbe(world, now, cost, false))) {
			return false;
		}
		cancelTerrainTask("swim-pursuit");
		this.exhaustedFrontierWatch.clear();
		revokePlannerTicket();
		stopOwnedPath();
		resetTerrainPlanBackoff(now);
		this.pursuitSteering.clear();
		this.pursuitWalkRoute.clear();
		this.parkourRoute.clear();
		clearTerminalEdgeHold();
		clearConstructionContinuation();
		clearExhaustedPartialEnds();
		clearRetainedPillarContinuity();
		resetEscalationEvidence();
		this.lastProbe = TraversalEscalation.Probe.USABLE;
		this.lastSearchUsable = true;
		this.lastRouteSwam = true;
		this.arrived = isArrived(next);
		this.nextProbeAt = now;
		return true;
	}

	public boolean isSwimPursuing() { return this.swimSteering.isActive(this.mob.getWorld().getTime()); }

	CrossedSwimSteering getSwimSteering() { return this.swimSteering; }

	/** Velocity the swim wants this tick, or null when ordinary travel applies. */
	public Vec3d getSwimVelocity() {
		return this.swimSteering.commandedAt(this.mob.getWorld().getTime()) ? this.swimSteering.wantedVelocity() : null;
	}

	public int getSwimPursuitStarts() { return this.swimSteering.starts(); }

	public int getSwimRouteSearches() { return this.swimSteering.routeSearches(); }

	/** A distant chase with water under either party, or on the route found last time. */
	private boolean mayNeedShoreRoute(TraversalObjective next) {
		return this.pendingAction == null && !this.mob.hasVehicle()
				&& next.kind() == TraversalObjective.Kind.PURSUIT
				&& next.target() instanceof PlayerEntity player && this.mob.getTarget() == player
				&& this.mob.squaredDistanceTo(player) >= MIN_SHORE_ROUTE_DISTANCE * MIN_SHORE_ROUTE_DISTANCE
				&& (this.lastRouteSwam || this.mob.isTouchingWater() || player.isTouchingWater());
	}

	private static boolean crossesWater(ServerWorld world, Path path) {
		for (int index = 0; path != null && index < path.getLength(); index++) {
			if (world.getFluidState(path.getNode(index).getBlockPos()).isIn(FluidTags.WATER)) { return true; }
		}
		return false;
	}

	/**
	 * Follows the quickest way past water when vanilla cannot see far enough to choose it: swimming is
	 * several times slower than running, so walking round is often faster. Dry complete routes stand.
	 */
	private boolean tryShoreRoute(ServerWorld world, TraversalObjective next, Path fresh, long now) {
		if (this.arrived || service().isActive() || !(next.target() instanceof PlayerEntity player)) {
			return false;
		}
		boolean complete = isComplete(fresh, next);
		float vanillaTicks = 0.0F;
		boolean swims = false;
		for (int index = 0; fresh != null && index < fresh.getLength(); index++) {
			boolean wet = world.getFluidState(fresh.getNode(index).getBlockPos()).isIn(FluidTags.WATER);
			swims |= wet;
			vanillaTicks += wet ? CrossedShoreRoute.swimTicks(this.mob.isStrongSwimmer()) : CrossedShoreRoute.RUN_TICKS;
		}
		if (complete && !swims) { return false; }
		CrossedShoreRoute.Survey survey = CrossedShoreRoute.survey(world, player, now, this.mob.isStrongSwimmer());
		CrossedShoreRoute.Waypoint waypoint = survey == null ? null : survey.from(this.mob.getPos());
		if (waypoint == null || complete && waypoint.ticks() > vanillaTicks * 0.8F) {
			return false;
		}
		Path route = CrossedNaturalPathProbe.findFreshPathTo(this.mob, waypoint.pos(), 1);
		if (route == null || !route.reachesTarget() || route.getLength() < 2 || !isSafe(route)
				|| !this.mob.getNavigation().startMovingAlong(route, next.speed())) {
			return false;
		}
		cancelTerrainTask("shore-route");
		resetTerrainPlanBackoff(now);
		clearTerminalEdgeHold();
		resetEscalationEvidence();
		rememberOwnedPath(1, false);
		this.adoptedPartialEnd = null;
		this.lastProbe = TraversalEscalation.Probe.USABLE;
		this.lastSearchUsable = true;
		this.lastRouteSwam = waypoint.crossesWater();
		this.shoreRouteStarts++;
		return true;
	}

	/** Paths taken because a shared survey found them the quickest way past water. */
	public int getShoreRouteStarts() { return this.shoreRouteStarts; }

	private void refreshFallbackPath(ServerWorld world, TraversalObjective next, long now) {
		if (this.arrived || now - this.lastFallbackProbeAt < FALLBACK_PROBE_INTERVAL
				|| now < this.probeDeniedUntil || !this.mob.isOnGround()) {
			return;
		}
		if (!acquireProbe(world, now, 1, false)) {
			this.probeDeniedUntil = probeRetryAt(now, this.mob.getId());
			return;
		}
		this.lastFallbackProbeAt = now;
		this.lastFreshProbeAt = now;
		this.freshProbeCount++;
		Path fresh = CrossedNaturalPathProbe.findFreshPathTo(this.mob, next.target(), 1);
		if (isComplete(fresh, next) && this.mob.getNavigation().startMovingAlong(fresh, next.speed())) {
			rememberOwnedPath(1, false);
		} else {
			stopOwnedPath();
		}
	}

	/** Certified heading for this tick's MOVE control, or null to keep ordinary path following. */
	CrossedPursuitSteering.Command steerPursuit() {
		if (!(this.mob.getWorld() instanceof ServerWorld world) || !canSteerPursuit()
				|| this.pendingAction != null) {
			return null;
		}
		if (!this.pursuitSteering.isDirect()) {
			Path live = this.mob.getNavigation().getCurrentPath();
			if (this.v3Route != null || this.parkourRoute.isActive() || this.terminalEdgeHoldStand != null
					|| this.ownedPath == null || live != this.ownedPath || this.ownedTaskApproach
					|| this.followingConstructionContinuation
					// These approaches are proved cell by cell; a shortcut would void their own certificate.
					|| this.completedStairApproach != null || this.postStepSpurStand != null
					|| !this.pursuitSteering.updatePath(world, live, world.getTime())) {
				return null;
			}
		}
		return this.pursuitSteering.command(world);
	}

	/** Speed the steering layer should carry this tick. */
	double getPursuitSteeringSpeed() {
		if (this.objective == null) { return 1.0D; }
		double speed = this.objective.speed();
		return this.pursuitSteering.isDirect() && this.objective.target() instanceof PlayerEntity player
				&& this.mob.squaredDistanceTo(player) > 9.0D
				? Math.max(speed, this.mob.getCertifiedCorridorPursuitSpeed(player)) : speed;
	}

	/** Straight chases that began by leading a moving player instead of running at where they are. */
	public int getDirectInterceptStarts() { return this.pursuitSteering.interceptStarts(); }

	/** Approaches bent to one side on a crew leader's surround order. */
	public int getCrewFlankStarts() { return this.pursuitSteering.flankStarts(); }

	public int getDirectPursuitStarts() { return this.pursuitSteering.directStarts(); }

	private enum V3Selection { SKIPPED, STARTED, DEFERRED }

	/**
	 * Only a complete, live-world-certified route gets movement ownership. Partial frontiers,
	 * unproven jump trajectories and budget-limited searches never displace a safe walk or
	 * authorize construction/breach. All action executors remain under this Goal.
	 */
	private V3Selection tryStartV3Route(
			ServerWorld world, TraversalObjective next, Path completeWalk, long now) {
		if (this.mob.getArchetype() != CrossedArchetype.NAMED_CREW || next == null
				|| next.kind() != TraversalObjective.Kind.PURSUIT
				|| !(next.target() instanceof PlayerEntity player)
				|| !this.mob.isValidLiveTarget(player) || this.mob.getTarget() != player
				|| !player.getBlockPos().equals(next.position())
				|| !this.mob.isOnGround() || this.mob.isInFluid() || this.mob.hasVehicle()
				|| this.pendingAction != null || this.parkourReplay.isActive()
				|| this.parkourRoute.isActive() || this.movementKit.isActive()
				|| this.v3Route != null) {
			return V3Selection.SKIPPED;
		}
		BlockPos target = next.position().toImmutable();
		// Phase 4B: observing the actual current player before prediction is essential.
		// A* may aim ahead only while the player is visibly running a sustained course;
		// the committed route still retains the exact live identity/target snapshot.
		observeParkourPlayer(player, world);
		BlockPos proposedIntercept = CrossedInterceptChoice.select(target,
				this.parkourTargetMotion.predict(this.mob.getPos(), now),
				this.parkourTargetMotion.velocity(now), this.mob.getPos(),
				this.mob.getVisibilityCache().canSee(player));
		// V3's exact destination must be a physically safe stand (see
		// CrossedRoutePlanner.plan). When both the live target and predicted
		// intercept are unsupported, no complete V3 route is possible: avoid
		// a capped A* expansion for every member of a crowded canopy chase.
		// A supported predicted landing still admits the normal V3 search.
		if (!isSafeParkourStand(world, target)
				&& !isSafeParkourStand(world, proposedIntercept)) {
			return V3Selection.SKIPPED;
		}
		BlockPos stand = CrossedMotionModel.resolveParkourStand(
				this.mob.getX(), this.mob.getY(), this.mob.getZ(),
				Math.max(0.1D, this.mob.getWidth() * 0.5D - 0.01D),
				feet -> isSafeParkourStand(world, feet),
				feet -> CrossedTerrainGeometry.findStandY(world, feet, this.mob.getWidth()));
		if (stand == null || stand.equals(target)
				|| Math.abs(stand.getX() - target.getX()) > 20
				|| Math.abs(stand.getZ() - target.getZ()) > 20
				|| Math.abs(stand.getY() - target.getY()) > 9) {
			return V3Selection.SKIPPED;
		}
		if (isRecentFailedV3Execution(world, player.getUuid(), target, now)) {
			return V3Selection.SKIPPED;
		}
		// With no reliable intercept, retain the earlier 26-tick settling gate
		// to avoid route churn after harmless player sidesteps. A sustained
		// visible runner must not be excluded merely because their block changes.
		long settledTicks = observeTargetStand(player, target, now);
		if (completeWalk != null && proposedIntercept.equals(target)
				&& settledTicks < SETTLED_TARGET_TICKS) {
			return V3Selection.SKIPPED;
		}
		if (completeWalk != null && proposedIntercept.equals(target)
				&& estimatedCompleteWalkTicks(completeWalk, next) <= 16.0D) {
			return V3Selection.SKIPPED;
		}
		if (!tryAcquirePlannerSlot(world, PlannerSite.V3)) {
			return completeWalk == null ? V3Selection.DEFERRED : V3Selection.SKIPPED;
		}
		java.util.function.BiPredicate<BlockPos, BlockPos> knownUnsafeJump =
				(from, to) -> isRejectedAutonomousParkour(syntheticParkourLink(from, to, now), now);
		CrossedRouteWorldView view = new CrossedRouteWorldView(
				world, this.mob, proposedIntercept, next.speed(), now, knownUnsafeJump);
		BlockPos planTarget = view.safeStand(proposedIntercept) ? proposedIntercept : target;
		if (!planTarget.equals(proposedIntercept)) {
			view = new CrossedRouteWorldView(world, this.mob, target, next.speed(), now, knownUnsafeJump);
		}
		this.v3Searches++;
		CrossedRoutePlanner.Result route = CrossedRoutePlanner.plan(view, stand, planTarget,
				new CrossedRoutePlanner.Limits(200, 2400, 20, 9));
		if (!route.complete() || route.edges().isEmpty()) {
			return route.status() == CrossedRoutePlanner.Status.DEFERRED && completeWalk == null
					? V3Selection.DEFERRED : V3Selection.SKIPPED;
		}
		// A historically validated physical 4x2 sprint jump can already be executed
		// from this exact stand by the legacy replay planner. Keep that proven
		// takeoff controller until Phase 3 reconciles run-up yaw/momentum for
		// arbitrary multimodal A* prefixes. A typed V3 sprint edge alone is not
		// proof that a different preceding WALK edge reproduces those physics.
		if (route.edges().stream().anyMatch(edge ->
				edge.action() == CrossedRoutePlanner.Action.SPRINT_JUMP)) {
			ParkourProbeBounds bounds = new ParkourProbeBounds(stand);
			AutonomousParkourPlanner.View parkourView = createAutonomousParkourView(world, now, bounds);
			AutonomousParkourPlanner.Route existing = AutonomousParkourPlanner.planRouteOrdinaryFirst(
					parkourView, AutonomousParkourPlanner.Request.of(stand, target, now)).orElse(null);
			if (existing != null && existing.hops().stream().anyMatch(hop ->
					CrossedMotionModel.jumpKind(hop.launch(), hop.landing())
							== CrossedMotionModel.JumpKind.SPRINT)) {
				// The established executor still checks real run-up physics at commit.
				return V3Selection.SKIPPED;
			}
		}
		// Phase 1's safe complete walk stays a real candidate, not a mandatory
		// winner. Switching to a mixed route must save meaningful time; never
		// replace a faster or essentially equal safe walk with a slower route.
		double walkTicks = estimatedCompleteWalkTicks(completeWalk, next);
		if (completeWalk != null && Double.isFinite(walkTicks) && walkTicks > 0.0D) {
			boolean hasClimb = route.edges().stream().anyMatch(edge ->
					edge.action() == CrossedRoutePlanner.Action.CLIMB);
			boolean hasJump = route.edges().stream().anyMatch(edge ->
					edge.action() == CrossedRoutePlanner.Action.JUMP
						|| edge.action() == CrossedRoutePlanner.Action.SPRINT_JUMP);
			double requiredRatio = hasClimb ? 0.80D : hasJump ? 0.85D : 0.98D;
			// A leading intercept pursues the player's future position, not their
			// current block. Up to one bounded sprint-equivalent leg may cost more
			// than a path to an already-obsolete position; still reject wasteful detours.
			double threshold = planTarget.equals(target)
					? walkTicks * requiredRatio : walkTicks + 14.0D;
			if (route.ticks() >= threshold) {
				return V3Selection.SKIPPED;
			}
		}
		if (!view.stillValid(route.edges().getFirst())
				|| this.mob.getTarget() != player || !player.getBlockPos().equals(target)) {
			return V3Selection.SKIPPED;
		}
			// Ground pursuit should not trade a real complete safe player walk for
			// visual one-cell zigzags from an equivalent pure WALK/SPRINT grid
			// intercept when the ENTIRE direct player corridor is independently
			// confirmed open, level, loaded and body-collision-free right now.
			// V3 remains eligible on every obstructed/vertical route, including
			// downhill-then-uphill, jumps, climbs and route construction.
			if (completeWalk != null && completeWalk.reachesTarget()
					&& player.isOnGround() && !player.isInFluid()
					&& route.edges().stream().allMatch(edge ->
							edge.action() == CrossedRoutePlanner.Action.WALK
									|| edge.action() == CrossedRoutePlanner.Action.SPRINT)
					&& this.mob.getMoveControl() instanceof CrossedGroundMoveControl ground
					&& ground.hasCertifiedLevelGroundCorridorTo(player.getPos())) {
				if (route.edges().stream().anyMatch(edge -> edge.action() == CrossedRoutePlanner.Action.SPRINT)) {
					this.straightSprintUntil = now + STRAIGHT_SPRINT_LEASE_TICKS;
					this.straightSprintFromOwnedWalk = false;
				}
				if (groundPursuitDebugEnabled(next)) {
					CrossedNomad.LOGGER.info(
							"[GroundPursuitDebug] event=KEEP_STRAIGHT_COMPLETE_GROUND tick={} mob={} walkTicks={} v3Ticks={} unchangedSafePlayer={} actor={} player={}",
							now, this.mob.getId(), walkTicks, route.ticks(),
							player.getUuid(), this.mob.getPos(), player.getPos());
				}
				return V3Selection.SKIPPED;
			}
		stopOwnedPath();
		this.parkourRoute.clear();
		clearTerminalEdgeHold();
		cancelTerrainTask("v3-complete-natural-route");
		resetTerrainPlanBackoff(now);
		this.v3Route = route;
			this.v3RouteStarts++;
			if (!planTarget.equals(target)) {
			// The immutable future endpoint is assigned below; count only
			// actually committed, complete certified interception routes.
			this.v3InterceptRouteStarts++;
		}
		long jumpEdges = route.edges().stream().filter(edge ->
				edge.action() == CrossedRoutePlanner.Action.JUMP
					|| edge.action() == CrossedRoutePlanner.Action.SPRINT_JUMP).count();
		boolean hasClimb = route.edges().stream().anyMatch(edge ->
				edge.action() == CrossedRoutePlanner.Action.CLIMB);
		if (jumpEdges >= 2L) { this.v3TwoJumpRouteStarts++; }
		if (jumpEdges >= 1L && hasClimb) { this.v3JumpClimbRouteStarts++; }
		this.v3RouteEdgeIndex = 0;
		this.v3RouteTargetId = player.getUuid();
		this.v3RouteTargetRevision = this.mob.getTraversalTargetRevision();
		this.v3RouteWorld = world;
		this.v3RouteTargetStand = target;
		this.v3RouteInterceptStand = planTarget.equals(target) ? null : planTarget;
		this.v3RouteChosenAt = now;
		this.v3RouteExpiresAt = now + Math.max(100L,
				Math.min(300L, (long) Math.ceil(route.ticks() * 2.5D + 35.0D)));
		this.v3RouteEdgeStartedAt = now;
		this.v3RoutePhysicalActionStarted = false;
		this.v3JumpArmed = false;
		this.v3RouteStalledTicks = 0;
		this.v3RouteLastPosition = this.mob.getPos();
		this.arrived = false;
		this.nextProbeAt = now + PROBE_INTERVAL;
		if (this.mob.getCommandTags().contains("crossed_nomad.terrain_debug")) {
			CrossedNomad.LOGGER.info(
						"[CrossedRouteV3Debug] mob={} tick={} choice=CUSTOM_ASTAR actions={} eta={} walkEta={} expanded={} checks={} intercept={}",
						this.mob.getId(), now, route.edges().stream().map(edge -> edge.action().name()).toList(),
						route.ticks(), walkTicks, route.expanded(), route.checkedEdges(), this.v3RouteInterceptStand);
		}
		return tickV3Route(world, now) ? V3Selection.STARTED : V3Selection.SKIPPED;
	}

	/** Hard authority only. Same-player motion and visibility remain route-level decisions. */
	private boolean hasV3TargetAuthority(ServerWorld world, PlayerEntity player, long now) {
		return world == this.v3RouteWorld && now <= this.v3RouteExpiresAt
				&& this.mob.getTraversalTargetRevision() == this.v3RouteTargetRevision
				&& player.getUuid().equals(this.v3RouteTargetId);
	}

	/** One certified edge at a time: vanilla gravity/collision and existing jump/climb adapters. */
	private boolean tickV3Route(ServerWorld world, long now) {
		if (this.v3Route == null) { return false; }
		if (this.mob.getTarget() instanceof PlayerEntity tracked && this.mob.isValidLiveTarget(tracked)) {
			observeParkourPlayer(tracked, world);
		}
		boolean interceptStillValid = false;
		if (this.mob.getTarget() instanceof PlayerEntity tracked) {
			if (this.v3RouteInterceptStand == null) {
				interceptStillValid = this.v3RouteTargetStand != null
						&& Math.abs(tracked.getBlockX() - this.v3RouteTargetStand.getX()) <= 2
						&& Math.abs(tracked.getBlockZ() - this.v3RouteTargetStand.getZ()) <= 2
						&& Math.abs(tracked.getBlockY() - this.v3RouteTargetStand.getY()) <= 1;
			} else if (this.mob.getVisibilityCache().canSee(tracked)) {
				Vec3d course = this.parkourTargetMotion.velocity(now);
				interceptStillValid = CrossedInterceptChoice.stillMovingTowardIntercept(
						this.v3RouteInterceptStand,
						CrossedInterceptChoice.select(tracked.getBlockPos(),
								this.parkourTargetMotion.predict(this.mob.getPos(), now),
								course, this.mob.getPos(), true),
						tracked.getBlockPos(), course);
			}
		}
		if (this.mob.getArchetype() != CrossedArchetype.NAMED_CREW
				|| !(this.mob.getTarget() instanceof PlayerEntity player)
				|| !this.mob.isValidLiveTarget(player) || !hasV3TargetAuthority(world, player, now)
				|| this.pendingAction != null || !interceptStillValid) {
			clearV3Route();
			return false;
		}
		int iterations = 0;
		while (this.v3Route != null && this.v3RouteEdgeIndex < this.v3Route.edges().size() && iterations++ < 2) {
			CrossedRoutePlanner.Edge edge = this.v3Route.edges().get(this.v3RouteEdgeIndex);
			BlockPos stand = CrossedMotionModel.resolveParkourStand(
					this.mob.getX(), this.mob.getY(), this.mob.getZ(),
					Math.max(0.1D, this.mob.getWidth() * 0.5D - 0.01D),
					feet -> isSafeParkourStand(world, feet),
					feet -> CrossedTerrainGeometry.findStandY(world, feet, this.mob.getWidth()));
			if (this.v3RoutePhysicalActionStarted) {
				if (this.parkourReplay.isActive() || this.movementKit.isActive()) { return true; }
				CrossedLandingTransition.Outcome touchdown = CrossedLandingTransition.decide(
						edge.to(), stand, this.mob.isOnGround(),
						stand != null && isSafeParkourStand(world, edge.to()),
						this.mob.getX(), this.mob.getZ());
				if (touchdown != CrossedLandingTransition.Outcome.ADVANCE) {
					recordFailedV3Execution(world, now);
					clearV3Route();
					this.nextProbeAt = 0L;
					// A neighboring but fully safe touchdown starts the next plan from
					// the actual grounded cell. A far/unsafe fall cannot inherit the
					// original route or its next jump/climb execution.
					return false;
				}
				advanceV3Route(now);
				continue;
			}
			if (edge.action() == CrossedRoutePlanner.Action.WALK
					|| edge.action() == CrossedRoutePlanner.Action.SPRINT) {
				double distance = Math.hypot(this.mob.getX() - edge.to().getX() - 0.5D,
						this.mob.getZ() - edge.to().getZ() - 0.5D);
				if (distance < 0.30D && this.mob.isOnGround()
						&& Math.abs(this.mob.getY() - edge.to().getY()) < 0.8D) {
					advanceV3Route(now);
					continue;
				}
				if (now - this.v3RouteEdgeStartedAt > 28L || stand == null) {
					recordFailedV3Execution(world, now);
					clearV3Route();
					this.nextProbeAt = 0L;
					return false;
				}
				CrossedRouteWorldView live = new CrossedRouteWorldView(world, this.mob,
						this.v3RouteTargetStand, this.objective == null ? 1.0D : this.objective.speed(), now);
				if (!live.stillValid(edge)) {
					recordFailedV3Execution(world, now);
					clearV3Route();
					this.nextProbeAt = 0L;
					return false;
				}
				if (edge.action() == CrossedRoutePlanner.Action.SPRINT) {
					if (!this.mob.isSprinting()) {
						this.mob.setSprinting(true);
						this.v3OwnedSprint = true;
					}
				} else {
					stopV3Sprint();
				}
				this.mob.getMoveControl().moveTo(edge.to().getX() + 0.5D, edge.to().getY(),
						edge.to().getZ() + 0.5D, this.objective == null ? 1.0D : this.objective.speed());
				if (this.v3RouteLastPosition != null
						&& this.mob.squaredDistanceTo(this.v3RouteLastPosition) < 0.001D) {
					this.v3RouteStalledTicks++;
				} else {
					this.v3RouteStalledTicks = 0;
				}
				this.v3RouteLastPosition = this.mob.getPos();
				if (this.v3RouteStalledTicks > 18) {
					recordFailedV3Execution(world, now);
					clearV3Route();
					this.nextProbeAt = 0L;
					return false;
				}
				return true;
			}
			if (!this.mob.isOnGround() || stand == null || !stand.equals(edge.from())) {
				recordFailedV3Execution(world, now);
				clearV3Route();
				return false;
			}
			stopV3Sprint();
			CrossedRouteWorldView live = new CrossedRouteWorldView(world, this.mob,
						this.v3RouteTargetStand, this.objective == null ? 1.0D : this.objective.speed(), now);
			if (!live.stillValid(edge)) {
				recordFailedV3Execution(world, now);
				clearV3Route();
				this.nextProbeAt = 0L;
				return false;
			}
			boolean started = switch (edge.action()) {
				case JUMP, SPRINT_JUMP -> {
					ParkourProbeBounds bounds = new ParkourProbeBounds(stand);
					AutonomousParkourPlanner.View parkourView = createAutonomousParkourView(world, now, bounds);
					yield commitAutonomousHop(world, parkourView, stand,
							syntheticParkourLink(edge.takeoff() == null ? stand : edge.takeoff(),
									edge.to(), now), now,
							"source=V3_PHASE_2 routeEdge=" + this.v3RouteEdgeIndex);
				}
				case CLIMB -> CrossedMovementKit.findClimb(world, this.mob, stand, edge.to())
						.filter(climb -> climb.topStand().equals(edge.to()))
						.filter(climb -> startCertifiedCustomClimb(world, climb, now)).isPresent();
				case WALK, SPRINT, TURN, TOP_OUT -> false;
			};
			if (!started) {
				recordFailedV3Execution(world, now);
				clearV3Route();
				this.nextProbeAt = 0L;
				return false;
			}
			this.v3RoutePhysicalActionStarted = true;
			this.v3RouteEdgeStartedAt = now;
			return true;
		}
		clearV3Route();
		this.nextProbeAt = 0L;
		return false;
	}

	private void advanceV3Route(long now) {
		stopV3Sprint();
		this.v3RouteEdgeIndex++;
		this.v3RouteEdgeStartedAt = now;
		this.v3RoutePhysicalActionStarted = false;
		this.v3JumpArmed = false;
		this.v3RouteStalledTicks = 0;
		this.v3RouteLastPosition = this.mob.getPos();
	}

	private boolean isRecentFailedV3Execution(ServerWorld world, java.util.UUID targetId,
			BlockPos target, long now) {
		return now < this.failedV3ExecutionUntil
				&& java.util.Objects.equals(targetId, this.failedV3ExecutionTargetId)
				&& target.equals(this.failedV3ExecutionTarget)
				&& this.mob.getBlockPos().equals(this.failedV3ExecutionStand)
				&& ParkourTerrainRevision.revision(world, this.failedV3ExecutionRegionMin,
						this.failedV3ExecutionRegionMax) == this.failedV3ExecutionTerrainRevision
				&& loadedChunks(world, this.failedV3ExecutionRegionMin, this.failedV3ExecutionRegionMax)
						== this.failedV3ExecutionLoadedChunks;
	}

	/** Remember only failed execution, never a successfully completed route or rejected search. */
	private void recordFailedV3Execution(ServerWorld world, long now) {
		if (this.v3Route == null || this.v3RouteEdgeIndex >= this.v3Route.edges().size()
				|| this.v3RouteTargetId == null || this.v3RouteTargetStand == null) {
			return;
		}
		CrossedRoutePlanner.Edge edge = this.v3Route.edges().get(this.v3RouteEdgeIndex);
		BlockPos actor = this.mob.getBlockPos();
		BlockPos destination = edge.to();
		this.failedV3ExecutionStand = actor.toImmutable();
		this.failedV3ExecutionTarget = this.v3RouteTargetStand.toImmutable();
		this.failedV3ExecutionTargetId = this.v3RouteTargetId;
		this.failedV3ExecutionUntil = now + FAILED_V3_EXECUTION_RETRY_TICKS;
		this.failedV3ExecutionRegionMin = new BlockPos(
				Math.min(actor.getX(), destination.getX()) - 2,
				Math.min(actor.getY(), destination.getY()) - 2,
				Math.min(actor.getZ(), destination.getZ()) - 2);
		this.failedV3ExecutionRegionMax = new BlockPos(
				Math.max(actor.getX(), destination.getX()) + 2,
				Math.max(actor.getY(), destination.getY()) + 4,
				Math.max(actor.getZ(), destination.getZ()) + 2);
		this.failedV3ExecutionTerrainRevision = ParkourTerrainRevision.revision(
				world, this.failedV3ExecutionRegionMin, this.failedV3ExecutionRegionMax);
		this.failedV3ExecutionLoadedChunks = loadedChunks(world,
				this.failedV3ExecutionRegionMin, this.failedV3ExecutionRegionMax);
	}

	private void clearFailedV3Execution() {
		this.failedV3ExecutionStand = null;
		this.failedV3ExecutionTarget = null;
		this.failedV3ExecutionTargetId = null;
		this.failedV3ExecutionRegionMin = null;
		this.failedV3ExecutionRegionMax = null;
		this.failedV3ExecutionTerrainRevision = 0L;
		this.failedV3ExecutionLoadedChunks = 0;
		this.failedV3ExecutionUntil = Long.MIN_VALUE;
	}

	private void clearV3Route() {
		stopV3Sprint();
		this.v3Route = null;
		this.v3RouteEdgeIndex = 0;
		this.v3RouteTargetId = null;
		this.v3RouteWorld = null;
		this.v3RouteTargetStand = null;
		this.v3RouteInterceptStand = null;
		this.v3RoutePhysicalActionStarted = false;
		this.v3JumpArmed = false;
		this.v3RouteStalledTicks = 0;
		this.v3RouteLastPosition = null;
	}

	/** Goal-owned sprint on an exact owned walk; the full live certificate is rechecked every tick. */
	private void updateStraightSprint(long now) {
		if (this.rearSprintPath != null) {
			// Keep the provisional state only for the same still-owned route.
			// MoveControl re-certifies and selects the exact segment after the
			// navigation update, before it can actually move this tick.
			if (now <= this.straightSprintUntil
					&& this.rearSprintPath == this.ownedPath
					&& this.rearSprintRequest == this.ownedRequest
					&& this.mob.getTarget() == this.rearSprintTarget
					&& this.mob.squaredDistanceTo(this.rearSprintTarget) > 400.0D
					&& isPhase3ADirectPlayerBearingAllowed()) {
				return;
			}
			revokeRearOwnedSprintSegment();
		}
		if (this.v3Route != null) {
			this.straightSprintUntil = Long.MIN_VALUE;
			this.straightSprintFromOwnedWalk = false;
			return;
		}
		boolean hasLease = this.straightSprintUntil != Long.MIN_VALUE && now <= this.straightSprintUntil;
		if (isPhase3ADirectPlayerBearingAllowed() && this.mob.getTarget() instanceof PlayerEntity player
				// Sprint only closes to the 6-block pursuit band; normal pace tracks dodges inside it.
				&& this.mob.squaredDistanceTo(player) >= 36.0D
				&& (hasLease && !this.straightSprintFromOwnedWalk
						|| player.isSprinting() && player.isOnGround() && !player.isInFluid()
								&& !player.hasVehicle() && this.mob.hurtTime == 0)
				&& this.mob.getMoveControl() instanceof CrossedGroundMoveControl ground
				// Keep the original 20-block full corridor ceiling and physical
				// swept-body certificate. No short-prefix permission through walls.
				&& ground.hasCertifiedLevelGroundCorridorTo(player.getPos())
				&& (hasLease || this.mob.isPhase3ASafeFastGround(player)
							&& isSafe(this.ownedPath))) {
			if (!hasLease) {
				// Direct bearing already requires our live, complete navigation path.
				// Its old melee endpoint may lag a moving player; the full current
				// player corridor above independently certifies the sprint direction.
				// Preserve path safety and never alter path selection.
				this.straightSprintUntil = now + STRAIGHT_SPRINT_LEASE_TICKS;
				this.straightSprintFromOwnedWalk = true;
			}
			if (!this.mob.isSprinting()) {
				this.mob.setSprinting(true);
				this.v3OwnedSprint = true;
			}
			this.straightSprintTicks++;
			return;
		}
		this.straightSprintUntil = Long.MIN_VALUE;
		this.straightSprintFromOwnedWalk = false;
		stopV3Sprint();
	}

	public int getStraightSprintTicks() { return this.straightSprintTicks; }

	/**
	 * Called by our sole MOVE controller after navigation has updated. The
	 * chosen endpoint must be an actual node on the first straight, level
	 * run of the exact live complete path. Leave at least ten blocks of
	 * certified runway before its end/corner, well beyond a normal ground
	 * sprint's physical coast; never sprint a turn or an arbitrary prefix.
	 */
	Vec3d updateRearOwnedSprintSegment(CrossedGroundMoveControl ground, boolean moving) {
		if (this.mob.getArchetype() != CrossedArchetype.NAMED_CREW) { return null; }
		long now = this.mob.getWorld().getTime();
		PlayerEntity runner = this.mob.getTarget() instanceof PlayerEntity p ? p : null;
		Vec3d target = runner == null ? null : runner.getPos();
		Vec3d runnerDelta = runner != null && runner == this.rearSprintSampleTarget
				&& this.rearSprintSample != null && now == this.rearSprintSampleAt + 1
				? target.subtract(this.rearSprintSample) : Vec3d.ZERO;
		this.rearSprintSampleTarget = runner;
		this.rearSprintSample = target;
		this.rearSprintSampleAt = now;
		if (!moving || runner == null || !isPhase3ADirectPlayerBearingAllowed()
				|| this.mob.squaredDistanceTo(runner) <= 400.0D
				|| !runner.isSprinting() || !runner.isOnGround() || runner.isInFluid() || runner.hasVehicle()
				|| this.mob.hurtTime != 0 || !this.mob.isPhase3ASafeFastGround(runner)
				|| Math.abs(target.y - this.mob.getY()) > .14D
				|| Math.abs(runnerDelta.y) > .14D || runnerDelta.horizontalLength() < .04D
				|| runnerDelta.length() > 1.0D || this.mob.getVelocity().horizontalLength() > .65D) {
			revokeRearOwnedSprintSegment();
			return null;
		}
		Path path = this.ownedPath;
		int start = path.getCurrentNodeIndex();
		Vec3d origin = this.mob.getPos();
		var previous = path.getNode(start);
		if (Math.abs(previous.y - origin.y) > .14D
				|| Math.hypot(previous.x + .5D - origin.x, previous.z + .5D - origin.z) > 3.0D) {
			revokeRearOwnedSprintSegment();
			return null;
		}
		int stepX = 0, stepZ = 0;
		int selectedIndex = -1;
		for (int i = start + 1; i < Math.min(path.getLength(), start + 24); i++) {
			var node = path.getNode(i);
			int dx = node.x - previous.x, dz = node.z - previous.z;
			if (node.y != previous.y || Math.abs(dx) > 1 || Math.abs(dz) > 1
					|| dx == 0 && dz == 0) { break; }
			if (i == start + 1) { stepX = dx; stepZ = dz; }
			else if (dx != stepX || dz != stepZ) { break; }
			previous = node;
			double range = Math.hypot(node.x + .5D - origin.x, node.z + .5D - origin.z);
			if (range > 20.0D || Math.abs(node.y - origin.y) > .14D) { break; }
			if (range >= 10.0D) { selectedIndex = i; }
		}
		if (selectedIndex < 0) {
			revokeRearOwnedSprintSegment();
			return null;
		}
		Vec3d selected = Vec3d.ofBottomCenter(path.getNode(selectedIndex).getBlockPos());
		Vec3d direction = selected.subtract(origin).multiply(1, 0, 1).normalize();
		Vec3d velocity = this.mob.getVelocity().multiply(1, 0, 1);
		if (direction.dotProduct(new Vec3d(stepX, 0, stepZ).normalize()) < .98D
				|| direction.dotProduct(target.subtract(origin).multiply(1, 0, 1).normalize()) < .98D
				|| direction.dotProduct(this.mob.getRotationVec(1.0F).multiply(1, 0, 1).normalize()) < .97D
				|| direction.dotProduct(runnerDelta.multiply(1, 0, 1).normalize()) < .90D
				|| velocity.horizontalLength() >= .05D && direction.dotProduct(velocity.normalize()) < .95D
				|| !ground.hasCertifiedLevelGroundCorridorTo(selected) || !isSafe(path)) {
			revokeRearOwnedSprintSegment();
			return null;
		}
		// This is the exact path/revision/target we just certified, at the
		// movement tick. A new route requires a fresh grant, never the old aim.
		this.rearSprintPath = path;
		this.rearSprintRequest = this.ownedRequest;
		this.rearSprintTarget = runner;
		this.straightSprintUntil = now + STRAIGHT_SPRINT_LEASE_TICKS;
		this.straightSprintFromOwnedWalk = true;
		if (!this.mob.isSprinting()) {
			this.mob.setSprinting(true);
			this.v3OwnedSprint = true;
		}
		this.straightSprintTicks++;
		return selected;
	}

	void revokeRearOwnedSprintSegment() {
		if (this.rearSprintPath != null) { stopV3Sprint(); }
	}

	private void stopV3Sprint() {
		if (this.rearSprintPath != null) {
			this.rearSprintPath = null;
			this.rearSprintTarget = null;
			this.straightSprintUntil = Long.MIN_VALUE;
			this.straightSprintFromOwnedWalk = false;
		}
		if (this.v3OwnedSprint) {
			this.mob.setSprinting(false);
			this.v3OwnedSprint = false;
		}
	}

	/**
	 * Compare one directly reachable tagged-column climb with a *complete safe* walking detour.
	 * Never compare an unfinished climbing frontier with a completed walk, and never synthesize
	 * any terrain mutation. All current live climb geometry is checked by findClimb/start/tick.
	 */
	private boolean tryStartFasterCertifiedClimb(
			ServerWorld world, TraversalObjective next, Path completeWalk, long now) {
		if (this.mob.getArchetype() != CrossedArchetype.NAMED_CREW
				|| next == null || next.kind() != TraversalObjective.Kind.PURSUIT
				|| !(next.target() instanceof PlayerEntity player)
				|| !this.mob.isValidLiveTarget(player) || this.mob.getTarget() != player
				|| !player.getBlockPos().equals(next.position())
				|| !this.mob.isOnGround() || this.mob.isInFluid() || this.mob.hasVehicle()
				|| this.pendingAction != null || this.parkourReplay.isActive()
				|| this.parkourRoute.isActive() || this.movementKit.isActive()
				|| completeWalk == null || !isComplete(completeWalk, next)) {
			return false;
		}
		BlockPos targetStand = player.getBlockPos().toImmutable();
		BlockPos stand = this.mob.getBlockPos();
		// The deployed custom executor only climbs up, and Phase 1C only claims a
		// complete route when its proven top-out is the player's actual stand.
		int rise = targetStand.getY() - stand.getY();
		if (rise < 2 || rise > 8 || Math.abs(stand.getX() - targetStand.getX()) > 2
				|| Math.abs(stand.getZ() - targetStand.getZ()) > 2) {
			return false;
		}
		double walkTicks = estimatedCompleteWalkTicks(completeWalk, next);
		// A conservative 0.11 blocks/tick accounts for climb gravity/steering and
		// an extra 16 ticks for initial alignment and grounded top-out.
		double climbTicks = rise / 0.11D + 16.0D;
		if (!CrossedObstacleRouteChoice.preferCertifiedClimb(walkTicks, climbTicks, true)
				|| !tryAcquirePlannerSlot(world, PlannerSite.CLIMB)) {
			return false;
		}
		BlockPos launch = CrossedMotionModel.resolveParkourStand(
				this.mob.getX(), this.mob.getY(), this.mob.getZ(),
				Math.max(0.1D, this.mob.getWidth() * 0.5D - 0.01D),
				feet -> isSafeParkourStand(world, feet),
				feet -> CrossedTerrainGeometry.findStandY(world, feet, this.mob.getWidth()));
		if (launch == null) {
			return false;
		}
		CrossedMovementKit.ClimbPlan climb = CrossedMovementKit.findClimb(
				world, this.mob, launch, targetStand).orElse(null);
		if (climb == null || !climb.topStand().equals(targetStand)
				|| !CrossedNavigationHelper.hasBodySizedApproachFromEndpoint(this.mob, climb.topStand(), player)
				|| player.getBlockPos().equals(targetStand) == false
				|| this.mob.getTarget() != player) {
			return false;
		}
		if (!startCertifiedCustomClimb(world, climb, now)) {
			return false;
		}
		if (this.mob.getCommandTags().contains("crossed_nomad.terrain_debug")) {
			CrossedNomad.LOGGER.info(
					"[CrossedRouteV3Debug] mob={} tick={} choice=CLIMB walkTicks={} climbTicks={} top={} reason=certified-local-topout",
					this.mob.getId(), now, walkTicks, climbTicks, climb.topStand());
		}
		return true;
	}

	private boolean tryStartCustomClimb(ServerWorld world, TraversalObjective next, long now) {
		if (this.movementKit.isActive()
				|| this.mob.getArchetype() != CrossedArchetype.NAMED_CREW
				|| next == null || next.kind() != TraversalObjective.Kind.PURSUIT
				|| !(next.target() instanceof PlayerEntity player)
				|| !this.mob.isOnGround() || this.mob.isInFluid() || this.mob.hasVehicle()
				|| !this.mob.isValidLiveTarget(player)) {
			return false;
		}
		BlockPos stand = CrossedMotionModel.resolveParkourStand(
				this.mob.getX(), this.mob.getY(), this.mob.getZ(),
				Math.max(0.1D, this.mob.getWidth() * 0.5D - 0.01D),
				feet -> isSafeParkourStand(world, feet),
				feet -> CrossedTerrainGeometry.findStandY(world, feet, this.mob.getWidth()));
		if (stand == null) {
			return false;
		}
		CrossedMovementKit.ClimbPlan climb = CrossedMovementKit.findClimb(
				world, this.mob, stand, predictedPursuitTarget(next, now)).orElse(null);
		if (climb == null) {
			return false;
		}
		return startCertifiedCustomClimb(world, climb, now);
	}

	private boolean startCertifiedCustomClimb(ServerWorld world, CrossedMovementKit.ClimbPlan climb, long now) {
		if (climb == null || !this.movementKit.start(climb, now)) {
			return false;
		}

		clearTerminalEdgeHold();
		this.parkourRoute.clear();
		cancelTerrainTask("custom-climb-start");
		stopOwnedPath();
		this.arrived = false;
		this.nextProbeAt = 0L;
		CrossedMovementKit.Tick tick = this.movementKit.tick(this.mob, world, now);
		if (tick.outcome() == CrossedMovementKit.Outcome.ABORT) {
			this.movementKit.reset();
			return false;
		}
		if (tick.applyVelocity()) {
			this.mob.setVelocity(tick.velocity());
		}
		return true;
	}

	private boolean tickActiveCustomMovement() {
		if (!(this.mob.getWorld() instanceof ServerWorld world)
				|| this.mob.getArchetype() != CrossedArchetype.NAMED_CREW
				|| !(this.mob.getTarget() instanceof PlayerEntity player)
				|| !this.mob.isValidLiveTarget(player)) {
			this.movementKit.reset();
			return false;
		}
		CrossedMovementKit.ClimbPlan climb = this.movementKit.activeClimb();
		if (climb == null || player.getBlockY() + 1 < climb.topStand().getY()) {
			this.movementKit.reset();
			return false;
		}

		CrossedMovementKit.Tick tick = this.movementKit.tick(this.mob, world, world.getTime());
		if (tick.outcome() == CrossedMovementKit.Outcome.ABORT) {
			// In particular, damage/knockback aborts without overwriting the external impulse.
			this.movementKit.reset();
			this.nextProbeAt = 0L;
			return false;
		}
		if (tick.outcome() == CrossedMovementKit.Outcome.COMPLETE) {
			this.movementKit.reset();
			resetEscalationEvidence();
			clearFailedParkourPlan();
			this.nextProbeAt = 0L;
			return false;
		}
		if (tick.applyVelocity()) {
			this.mob.setVelocity(tick.velocity());
		}
		return true;
	}

	private boolean tryStartImmediateWaterExit(ServerWorld world, long now) {
		if (this.objective != null && this.objective.target() instanceof PlayerEntity player
				&& this.mob.getArchetype() == CrossedArchetype.NAMED_CREW
				&& CrossedSwimPursuit.isWaterTarget(this.mob, player)) {
			// A swimmer is a water destination, not evidence of a dry-bank problem.
			return false;
		}
		if (world == null || this.objective == null || now < this.nextTerrainPlanAt
				|| !PressureSettings.isTerrainTraversalEnabled() || !this.waterExit.isAtWaterSource()) {
			return false;
		}
		if (!tryAcquirePlannerSlot(world, PlannerSite.WATER)) {
			this.nextTerrainPlanAt = Math.max(this.nextTerrainPlanAt, probeRetryAt(now, this.mob.getId()));
			return false;
		}

		this.nextTerrainPlanAt = now + PressureSettings.getTerrainReplanCooldownTicks();
		boolean modificationAllowed = CrossedWorldModificationPolicy.isMobWorldModificationAllowed(world);
		var failures = new HashSet<TerrainActionKey>(this.waterExit.failedActions(now));
		boolean canConstruct = modificationAllowed && allowsConstruction(this.objective);
		boolean canBreak = modificationAllowed && mayBreach(this.objective)
				&& !this.mob.isTerrainBreakRecoveryActive();
		boolean canOpen = modificationAllowed && allowsOpeningContinuation(this.objective);
		String p43WaterSnapshot = p43GameTestSnapshot(world, "WATER_EXIT",
				canConstruct, canBreak, canOpen, failures,
				this.objective.arrivalDistanceSquared(), Integer.MIN_VALUE);
		long p43WaterStarted = this.p43GameTestTelemetryEnabled ? System.nanoTime() : 0L;
		TerrainPlan planned = CrossedTerrainPlanner.findPlan(
				this.mob,
				this.objective.position(),
				canConstruct,
				canBreak,
				canOpen,
				failures,
				this.objective.arrivalDistanceSquared(),
				1).orElse(null);
		TerrainPlan route = waterExitPrefix(planned);
		p43GameTestResult(world, "WATER_EXIT", p43WaterSnapshot,
				planned, route != null,
				this.p43GameTestTelemetryEnabled ? System.nanoTime() - p43WaterStarted : 0L);
		if (route == null) {
			if (modificationAllowed) {
				recordTerrainPlanFailure(now);
			} else {
				this.failedTerrainPlanAttempts = 0;
			}
			return false;
		}

		this.failedTerrainPlanAttempts = 0;
		return this.waterExit.start(this.objective, route);
	}

	/** Ticks spent swimming a searched way round an obstruction instead of straight at the quarry. */
	public int getSwimDetourSteeringTicks() { return this.swimSteering.routeTicks(); }

	static TerrainPlan waterExitPrefix(TerrainPlan plan) {
		if (plan == null || plan.actions().isEmpty() || plan.actions().get(0).type() != ActionType.WATER_EXIT) {
			return null;
		}
		int end = 1;
		while (end < plan.actions().size() && plan.actions().get(end).type() == ActionType.WATER_EXIT) {
			end++;
		}
		List<TerrainAction> actions = List.copyOf(plan.actions().subList(0, end));
		TerrainAction last = actions.get(actions.size() - 1);
		return new TerrainPlan(
				plan.start(),
				plan.objective(),
				last.standPos(),
				actions,
				actions.size(),
				plan.expandedNodes(),
				0,
				0,
				end == plan.actions().size() && plan.reachesGoal());
	}

	private boolean hasNearbyNamedPursuitCrowd(ServerWorld world, TraversalObjective next) {
		if (this.mob.getArchetype() != CrossedArchetype.NAMED_CREW
				|| next.kind() != TraversalObjective.Kind.PURSUIT
				|| !(next.target() instanceof PlayerEntity player)
				|| this.mob.getTarget() != player || !this.mob.isValidLiveTarget(player)
				|| !this.mob.isOnGround() || this.mob.isInFluid() || this.mob.hasVehicle()) {
			return false;
		}
		// One bounded, on-admission query for live, original same-player crew.
		// A synthetic marker, different target or remote actor never suffices.
		return !world.getEntitiesByClass(Crossed.class,
				this.mob.getBoundingBox().expand(8.0D, 2.0D, 8.0D),
				other -> other != this.mob && other.isAlive() && !other.isRemoved()
						&& other.getArchetype() == CrossedArchetype.NAMED_CREW
						&& other.getTarget() == player).isEmpty();
	}

	/** Prefer a live paid stair before spending a slot on a competing terrain shape. */
	private TerrainPlan selectFrontWallPreference(ServerWorld world, TraversalObjective next,
			BlockPos detourEnd, long now, boolean preferPaid) {
		TerrainPlan paid = preferPaid ? recertifyFrontWallStair(world, next, now) : null;
		if (paid != null) {
			this.frontWallWitnessStand = null;
			this.frontWallWitnessObjective = null;
			this.frontWallWitnessEnd = null;
			return paid;
		}
		return detourEnd == null ? null : certifyFrontWallPreference(world, next, detourEnd, now);
	}

	private TerrainPlan certifyFrontWallPreference(ServerWorld world, TraversalObjective next, BlockPos detourEnd, long now) {
		return certifyFrontWallPreference(world, next, detourEnd, now, null, null);
	}

	private TerrainPlan certifyFrontWallPreference(ServerWorld world, TraversalObjective next, BlockPos detourEnd,
			long now, Direction requiredFace, Direction requiredSide) {
		if (this.mob.getArchetype() != CrossedArchetype.NAMED_CREW
				|| next.kind() != TraversalObjective.Kind.PURSUIT
				|| !(next.target() instanceof PlayerEntity player)
				|| this.mob.getTarget() != player || !this.mob.isValidLiveTarget(player)
				|| !player.getBlockPos().equals(next.position())
				|| !this.mob.isOnGround() || this.mob.isInFluid() || this.mob.hasVehicle()
				|| !PressureSettings.isTerrainTraversalEnabled()
				|| !CrossedWorldModificationPolicy.isMobWorldModificationAllowed(world)
				|| !this.mob.canPillarToReach()
				|| now < this.nextTerrainPlanAt) {
			return null;
		}
		BlockPos start = this.mob.getBlockPos();
		int rise = next.position().getY() - start.getY();
		if (rise < 1 || rise == 1 && committedPillarBaseY(world) == Integer.MIN_VALUE
				|| rise > PressureSettings.getTerrainVerticalPlanRange()
				|| rise > this.mob.getBuildBlocksAvailable()) { return null; }
		// Cheap geometric gate before consuming the unchanged shared planner allowance.
		boolean face = false;
		for (Direction direction : Direction.Type.HORIZONTAL) {
			BlockPos wall = start.offset(direction);
			if (wall.getSquaredDistance(next.position()) >= start.getSquaredDistance(next.position())
					|| !CrossedTerrainPlanner.crossesFrontWallPlane(start, detourEnd, direction)
					|| !world.isChunkLoaded(new ChunkPos(wall).toLong())) { continue; }
			if (world.getBlockState(wall).isSolidBlock(world, wall)
					&& (rise == 1 || world.getBlockState(wall.up()).isSolidBlock(world, wall.up()))
					|| requiredFace == null && requiredSide == null
						&& CrossedTerrainPlanner.hasRaisedFrontWallFace(world, start, next.position(), detourEnd, direction)) {
				face = true;
				break;
			}
		}
		if (!face) { return null; }
		return admitFrontWallCertification(world, next, detourEnd, now, requiredFace, requiredSide).plan();
	}

	private record FrontWallCertification(boolean admitted, TerrainPlan plan) {}

	/** Both the original witness and an arrived alternate source use the same
	 * FRONT_WALL admission site, telemetry and failure keys. */
	private FrontWallCertification admitFrontWallCertification(ServerWorld world, TraversalObjective next,
			BlockPos detourEnd, long now, Direction requiredFace, Direction requiredSide) {
		return admitFrontWallCertification(world, next, detourEnd, now, requiredFace, requiredSide, false);
	}

	private FrontWallCertification admitFrontWallCertification(ServerWorld world, TraversalObjective next,
			BlockPos detourEnd, long now, Direction requiredFace, Direction requiredSide, boolean recertifyRaisedSource) {
		if (!tryAcquirePlannerSlot(world, PlannerSite.FRONT_WALL)) { return new FrontWallCertification(false, null); }
		var failures = new HashSet<TerrainActionKey>(this.construction.failedActions(now));
		failures.addAll(this.breach.failedActions(now));
		failures.addAll(this.opening.failedActions(now));
		String snapshot = p43GameTestSnapshot(world, "FRONT_WALL", true, false, false, failures,
				next.arrivalDistanceSquared(), committedPillarBaseY(world));
		long started = this.p43GameTestTelemetryEnabled ? System.nanoTime() : 0L;
		TerrainPlan plan = CrossedTerrainPlanner.certifyFrontWallTopOut(this.mob, next.position(), detourEnd, failures,
				next.arrivalDistanceSquared(), requiredFace, requiredSide, recertifyRaisedSource, next.token()).orElse(null);
		p43GameTestResult(world, "FRONT_WALL", snapshot, plan, false,
				this.p43GameTestTelemetryEnabled ? System.nanoTime() - started : 0L);
		return new FrontWallCertification(true, plan);
	}


	/**
	 * A certificate already paid for a particular monotonic staircase. The
	 * lateral ranking used to choose a NEW shape must not invalidate an aligned
	 * shared shape merely because the runner advances along the wall normal.
	 * Preserve the original projection floor, never admit a worse lateral course.
	 */
	static boolean frontWallStepProjectionStillRelevant(BlockPos source, BlockPos planned,
			BlockPos current, Direction side, int rise) {
		if (source == null || planned == null || current == null || side == null
				|| !side.getAxis().isHorizontal() || rise < 2) { return false; }
		long original = ((long) planned.getX() - source.getX()) * side.getOffsetX()
				+ ((long) planned.getZ() - source.getZ()) * side.getOffsetZ();
		long live = ((long) current.getX() - source.getX()) * side.getOffsetX()
				+ ((long) current.getZ() - source.getZ()) * side.getOffsetZ();
		return live >= Math.min((long) rise - 1L, original);
	}

	/** No teleport, new target, air/water transition or missed tick can extend the
	 * original seven-block drift bound. Observe even during atomic step landing;
	 * this never changes its executor, objective or fixed expiry. */
	private void observeFrontWallStairTarget(long now) {
		FrontWallStairWitness w = this.frontWallStair;
		BlockPos previous = this.frontWallStairObservedTarget;
		if (w == null || previous == null) {
			this.frontWallStairObservedTarget = null;
			return;
		}
		if (now > w.expiresAt() || now < this.frontWallStairObservedAt
				|| now - this.frontWallStairObservedAt > 1L
				|| !(w.objective().target() instanceof PlayerEntity player)
				|| this.mob.getTarget() != player || !this.mob.isValidLiveTarget(player)
				|| !player.isOnGround() || player.isInFluid() || player.hasVehicle()
				|| !(this.mob.getWorld() instanceof ServerWorld world)) {
			this.frontWallStairObservedTarget = null;
			return;
		}
		BlockPos current = player.getBlockPos();
		BlockPos original = w.objective().position();
		BlockPos source = w.action().sourcePos();
		long horizon = Math.min(128L, 4L * PressureSettings.getTerrainHorizontalPlanRadius());
		long dx = Math.abs((long) current.getX() - source.getX());
		long dz = Math.abs((long) current.getZ() - source.getZ());
		if (current.getY() != original.getY() || w.face() == null
				|| dx + dz > horizon
				|| !CrossedTerrainPlanner.crossesFrontWallPlane(source, current, w.face())
				|| !isContinuousFrontWallCrownCell(world, previous, current)
				// Beyond the original bound, require a real, loaded, full-supported
				// corridor between the old certified crown target and the live one.
				// No world/cache writes, no route installation and no expiry renewal.
				|| original.getSquaredDistance(current) > 49.0D
						&& !hasFrontWallCrownConnection(world, original, current, horizon)) {
			this.frontWallStairObservedTarget = null;
			return;
		}
		this.frontWallStairObservedTarget = current.toImmutable();
		this.frontWallStairObservedAt = now;
	}

	static boolean frontWallCrownCellTransition(BlockPos previous, BlockPos current) {
		return previous != null && current != null && previous.getY() == current.getY()
				&& Math.abs((long) previous.getX() - current.getX()) <= 1L
				&& Math.abs((long) previous.getZ() - current.getZ()) <= 1L;
	}

	private static boolean isFrontWallCrownCell(ServerWorld world, BlockPos stand) {
		return world.isChunkLoaded(new ChunkPos(stand).toLong())
				&& CrossedNavigationHelper.isValidGroundPos(world, stand)
				&& world.getBlockState(stand.down()).isSolidBlock(world, stand.down());
	}

	private static boolean isContinuousFrontWallCrownCell(ServerWorld world,
			BlockPos previous, BlockPos current) {
		if (!frontWallCrownCellTransition(previous, current)
				|| !isFrontWallCrownCell(world, previous)
				|| !isFrontWallCrownCell(world, current)) { return false; }
		// Require both cardinal corner cells on a diagonal. No corner clipping.
		return previous.getX() == current.getX() || previous.getZ() == current.getZ()
				|| isFrontWallCrownCell(world, new BlockPos(previous.getX(), current.getY(), current.getZ()))
						&& isFrontWallCrownCell(world, new BlockPos(current.getX(), current.getY(), previous.getZ()));
	}

	private static boolean hasFrontWallCrownConnection(ServerWorld world, BlockPos from,
			BlockPos to, long horizon) {
		if (from.getY() != to.getY()
				|| Math.abs((long) from.getX() - to.getX()) + Math.abs((long) from.getZ() - to.getZ()) > horizon
				|| !isFrontWallCrownCell(world, from)) { return false; }
		// The existing certificate uses axis-ordered supported crown approaches.
		// Recheck a bounded real connection without an additional A* search.
		for (boolean xFirst : new boolean[] {true, false}) {
			BlockPos cursor = from;
			boolean clear = true;
			while (!cursor.equals(to)) {
				boolean x = cursor.getX() != to.getX()
						&& (xFirst || cursor.getZ() == to.getZ());
				cursor = x ? cursor.add(Integer.compare(to.getX(), cursor.getX()), 0, 0)
						: cursor.add(0, 0, Integer.compare(to.getZ(), cursor.getZ()));
				if (!isFrontWallCrownCell(world, cursor)) { clear = false; break; }
			}
			if (clear) { return true; }
		}
		return false;
	}

	private boolean frontWallStairTargetStillObserved(FrontWallStairWitness w, BlockPos current, long now) {
		return w.objective().position().getSquaredDistance(current) <= 49.0D
				|| this.frontWallStairObservedAt == now
						&& current.equals(this.frontWallStairObservedTarget);
	}

	private boolean liveFrontWallStair(TraversalObjective next, long now) {
		FrontWallStairWitness w = this.frontWallStair;
		if (w == null || now > w.expiresAt() || next == null
				|| next.kind() != TraversalObjective.Kind.PURSUIT
				|| !(next.target() instanceof PlayerEntity player) || this.mob.getTarget() != player
				|| !this.mob.isValidLiveTarget(player) || !player.getBlockPos().equals(next.position())
				|| !sameRetainedPillarObjective(w.objective(), next)
				|| !frontWallStairTargetStillObserved(w, next.position(), now)
				|| next.position().getY() != w.objective().position().getY()
				|| this.mob.isInFluid() || this.mob.hasVehicle()
				|| !(this.mob.getWorld() instanceof ServerWorld world)
				|| !PressureSettings.isTerrainTraversalEnabled()
				|| !CrossedWorldModificationPolicy.isMobWorldModificationAllowed(world)) { return false; }
		if (!w.completed()) { return w.action().equals(this.pendingAction); }
		BlockPos stand = w.action().standPos();
		BlockPos actor = this.mob.getBlockPos();
		return world.isChunkLoaded(new ChunkPos(w.action().blockPos()).toLong())
				&& world.getBlockState(w.action().blockPos()).isOf(Blocks.COBBLESTONE)
				&& horizontalDistanceSquared(actor, stand) <= 2.0D
				&& actor.getY() >= w.action().sourcePos().getY() && actor.getY() <= stand.getY() + 1;
	}

	/** Derive only the monotonic stair shape from the freshly certified prefix. */
	static Direction stairSide(TerrainPlan plan) {
		if (plan == null || plan.actions().size() < 3) { return null; }
		int lastIndex = plan.actions().size() - 1;
		int offset = 0;
		BlockPos start = plan.start();
		TerrainAction approach = plan.actions().getFirst();
		Direction raisedFace = null;
		TerrainAction finalMove = plan.actions().getLast();
		if (approach.type() == ActionType.MOVE && approach.sourcePos().equals(start)
				&& approach.blockPos().equals(approach.standPos()) && finalMove.type() == ActionType.MOVE) {
			for (Direction face : Direction.Type.HORIZONTAL) {
				if (approach.standPos().equals(start.offset(face).up())
						&& finalMove.standPos().equals(finalMove.sourcePos().offset(face).up())) {
					raisedFace = face;
					break;
				}
			}
		}
		if (approach.type() == ActionType.MOVE && (approach.standPos().getY() == start.getY() || raisedFace != null)) {
			if (!approach.sourcePos().equals(start) || !approach.blockPos().equals(approach.standPos())
					|| Math.abs(approach.standPos().getX() - start.getX())
						+ Math.abs(approach.standPos().getZ() - start.getZ()) != 1) { return null; }
			start = approach.standPos();
			offset = 1;
		}
		for (Direction side : Direction.Type.HORIZONTAL) {
			if (offset == 1 && raisedFace == null && !start.offset(side).equals(plan.start())) { continue; }
			BlockPos cursor = start;
			boolean valid = true, hasPlacement = false;
			for (int i = offset; i < lastIndex;) {
				BlockPos stand = cursor.offset(side).up();
				TerrainAction action = plan.actions().get(i++);
				if (action.type() == ActionType.PLACE_STEP) {
					if (!action.sourcePos().equals(cursor) || !action.blockPos().equals(stand.down())
							|| !action.standPos().equals(stand) || i >= lastIndex) { valid = false; break; }
					hasPlacement = true;
					action = plan.actions().get(i++);
				}
				// MOVE-only rises have already been certified on real loaded cobble.
				if (action.type() != ActionType.MOVE || !action.sourcePos().equals(cursor)
						|| !action.standPos().equals(stand)) { valid = false; break; }
				cursor = stand;
			}
			TerrainAction last = plan.actions().getLast();
			if (valid && hasPlacement && last.type() == ActionType.MOVE && last.sourcePos().equals(cursor)) {
				for (Direction face : Direction.Type.HORIZONTAL) {
					if (face.getAxis() != side.getAxis() && (raisedFace == null || face == raisedFace)
							&& last.standPos().equals(cursor.offset(face).up())
							&& last.standPos().getY() == plan.objective().getY()) { return side; }
				}
			}
		}
		return null;
	}

	private static Direction stairFace(TerrainPlan plan, Direction side) {
		TerrainAction last = plan.actions().getLast();
		for (Direction face : Direction.Type.HORIZONTAL) {
			if (face.getAxis() != side.getAxis() && last.standPos().equals(last.sourcePos().offset(face).up())) { return face; }
		}
		return null;
	}

	private TerrainPlan recertifyFrontWallStair(ServerWorld world, TraversalObjective next, long now) {
		FrontWallStairWitness w = this.frontWallStair;
		if (w == null || !w.completed() || !liveFrontWallStair(next, now)
				|| !this.mob.isOnGround() || !this.mob.getBlockPos().equals(w.action().standPos())
				|| !isSafeParkourStand(world, w.action().standPos())
				|| !overlapsOriginalTerminalSupport(world, w.action().standPos())
				|| next.position().getY() <= w.action().standPos().getY() + 1) { return null; }
		// Called only from the fresh player-probe branch after complete/V3 routes
		// have won their normal precedence checks. No extra planner admission.
		// Reprove the paid staircase itself, rather than selecting a new shape
		// that may now rank first as the player moves across the crown.
		TerrainPlan plan = certifyFrontWallPreference(world, next, w.detourEnd(), now, w.face(), w.side());
		Direction side = stairSide(plan);
		return side == w.side() && stairFace(plan, side) == w.face()
				&& plan.start().equals(w.action().standPos()) ? plan : null;
	}

	/** A completed exact stair replay may touch the landing with its footprint
	 * before the floored actor cell enters it. Retire the jump and settle only
	 * that same paid support; a foreign navigation command cannot be displaced. */
	private boolean armFrontWallStairReplayCenter(ServerWorld world, PlayerParkourTrail.Link link,
			BlockPos actualGroundedStand, PlayerEntity player, long now) {
		FrontWallStairWitness w = this.frontWallStair;
		if (w == null || !w.completed() || now > w.expiresAt()
				|| w.objective().target() != player || this.mob.getTarget() != player
				|| !this.mob.isValidLiveTarget(player) || !sameRetainedPillarObjective(w.objective(), this.objective)
				|| !frontWallStairTargetStillObserved(w, player.getBlockPos(), now)
				|| player.getBlockPos().getY() != w.objective().position().getY()
				|| !w.action().sourcePos().equals(link.launch()) || !w.action().standPos().equals(link.landing())
				|| !link.landing().equals(actualGroundedStand) || !this.mob.isOnGround()
				|| !world.isChunkLoaded(new ChunkPos(w.action().blockPos()).toLong())
				|| !world.getBlockState(w.action().blockPos()).isOf(Blocks.COBBLESTONE)
				|| !isSafeParkourStand(world, link.landing()) || !overlapsOriginalTerminalSupport(world, link.landing())
				|| this.mob.getNavigation().getCurrentPath() != null
				|| !(this.mob.getNavigation() instanceof CrossedNavigationRequest request)) { return false; }
		stopParkourRunUpMotion();
		this.frontWallStairReplayCenterRequest = request.crossedNomad$getRequestRevision();
		return true;
	}

	private boolean tickFrontWallStairReplayCenter(TraversalObjective next, long now) {
		if (this.frontWallStairReplayCenterRequest == Long.MIN_VALUE) { return false; }
		FrontWallStairWitness w = this.frontWallStair;
		if (w == null || !w.completed() || !liveFrontWallStair(next, now)
				|| this.pendingAction != null || !this.mob.isOnGround() || this.mob.hurtTime > 0
				|| !(this.mob.getWorld() instanceof ServerWorld world)
				|| !(this.mob.getNavigation() instanceof CrossedNavigationRequest request)
				|| request.crossedNomad$getRequestRevision() != this.frontWallStairReplayCenterRequest
				|| this.mob.getNavigation().getCurrentPath() != null
				|| !isSafeParkourStand(world, w.action().standPos())
				|| !overlapsOriginalTerminalSupport(world, w.action().standPos())
				|| Math.abs(this.mob.getY() - w.action().standPos().getY()) > 0.05D) {
			this.frontWallStairReplayCenterRequest = Long.MIN_VALUE;
			return false;
		}
		BlockPos stand = w.action().standPos();
		Vec3d center = Vec3d.ofBottomCenter(stand);
		if (world.getBlockCollisions(this.mob, this.mob.getBoundingBox().contract(0.01D)
				.stretch(center.x - this.mob.getX(), 0.0D, center.z - this.mob.getZ())).iterator().hasNext()) {
			this.frontWallStairReplayCenterRequest = Long.MIN_VALUE;
			return false;
		}
		this.objective = next;
		stopParkourRunUpMotion();
		if (this.mob.getPos().squaredDistanceTo(center) > 0.30D * 0.30D) {
			this.mob.getMoveControl().moveTo(center.x, center.y, center.z, 0.8D);
			return true;
		}
		this.frontWallStairReplayCenterRequest = Long.MIN_VALUE;
		this.centeredDistantBuiltStep = stand.toImmutable();
		this.centeredDistantBuiltObjective = next;
		this.centeredDistantBuiltAt = now;
		this.recentlyGainedStand = stand.toImmutable();
		this.recentlyGainedObjective = next;
		this.recentlyGainedAt = now;
		this.nextProbeAt = 0L;
		return true;
	}

	private void rememberFrontWallStair(TerrainPlan plan, TerrainAction action, long now) {
		Direction side = stairSide(plan);
		FrontWallStairWitness previous = this.frontWallStair;
		BlockPos detour = previous != null && previous.completed() ? previous.detourEnd() : this.frontWallWitnessEnd;
		if (side == null || detour == null || !action.equals(firstMutation(plan))) {
			this.frontWallStair = null;
			return;
		}
		Direction face = stairFace(plan, side);
		this.frontWallStair = new FrontWallStairWitness(this.objective, detour.toImmutable(), face, side,
				action, now + PressureSettings.getTerrainPlanTimeoutTicks(), false,
				!plan.start().equals(action.sourcePos()),
				plan.actions().getFirst().type() == ActionType.MOVE
					&& action.sourcePos().getY() == plan.start().getY() + 1
					&& plan.actions().getFirst().standPos().equals(action.sourcePos())
					&& action.sourcePos().equals(plan.start().offset(face).up()));
		this.frontWallStairObservedTarget = this.objective.position();
		this.frontWallStairObservedAt = now;
	}

	/** Only a fresh, confirmed, physically local front-wall stair proof may
	 * replace a source-based broad yield with the exact action conflict test.
	 * The original planTerrain path still owns atomic reservation and execution. */
	private boolean independentCertifiedFrontWallAction(TerrainPlan plan, TraversalObjective next, long now) {
		if (plan == null || this.pendingAction != null || this.lastFreshProbeAt != now
				|| !this.escalation.isConfirmed() || this.mob.getArchetype() != CrossedArchetype.NAMED_CREW
				|| next.kind() != TraversalObjective.Kind.PURSUIT
				|| !(next.target() instanceof PlayerEntity player)
				|| this.mob.getTarget() != player || !this.mob.isValidLiveTarget(player)
				|| !player.getBlockPos().equals(next.position())
				|| !plan.objective().equals(next.position()) || !this.mob.isOnGround()
				|| this.mob.isInFluid() || this.mob.hasVehicle()
				|| !plan.start().equals(this.mob.getBlockPos()) || stairSide(plan) == null) { return false; }
		TerrainAction action = firstMutation(plan);
		return action != null && action.type() == ActionType.PLACE_STEP
				&& plan.start().equals(action.sourcePos())
				&& CrossedTerrainCoordinator.independentCertifiedStairStep(this.mob, action.sourcePos(),
						action.blockPos(), action.standPos(), next.position(), next.token());
	}

	private void planTerrain(ServerWorld world, long now) {
		planTerrain(world, now, null);
	}

	private void planTerrain(ServerWorld world, long now, TerrainPlan frontWallPlan) {
		boolean constructionAllowed = allowsConstruction(this.objective)
				|| allowsRecentSearchConstruction(this.objective, this.mob.getArchetype(),
						this.mob.getLastKnownTargetPos(),
						this.mob.hasRecentDirectPlayerSearchEvidence(240L));
		boolean modificationAllowed = CrossedWorldModificationPolicy.isMobWorldModificationAllowed(world);
		if (modificationAllowed && this.worldModificationRestricted) {
			this.failedTerrainPlanAttempts = 0;
			this.nextTerrainPlanAt = Math.min(this.nextTerrainPlanAt, now);
		} else if (!modificationAllowed) {
			this.failedTerrainPlanAttempts = 0;
			this.nextTerrainPlanAt = Math.min(this.nextTerrainPlanAt,
					now + Math.max(1, PressureSettings.getTerrainReplanCooldownTicks()));
		}
		this.worldModificationRestricted = !modificationAllowed;
		if (now < this.nextTerrainPlanAt || !modificationAllowed || !PressureSettings.isTerrainTraversalEnabled()
				|| !constructionAllowed && !mayBreach(this.objective)) {
			return;
		}
		if (frontWallPlan == null && !tryAcquirePlannerSlot(world, PlannerSite.TERRAIN)) { return; }
		this.nextTerrainPlanAt = now + PressureSettings.getTerrainReplanCooldownTicks();
		var failures = new HashSet<TerrainActionKey>(this.construction.failedActions(now));
		failures.addAll(this.breach.failedActions(now));
		failures.addAll(this.opening.failedActions(now));
		int committedPillarBaseY = committedPillarBaseY(world);
		// A living player occupies the destination block. The terrain planner
		// should prove an adjacent, body-clear approach, not search for a place
		// to stand inside the player. Actual melee still requires fresh LOS.
		double exactGoalRangeSquared = this.objective.target() instanceof PlayerEntity
				? Math.max(1.0D, this.objective.arrivalDistanceSquared())
				: this.objective.arrivalDistanceSquared();
		// Construction/opening outrank breaching. Ordinary DoorBlock OPEN remains owned
		// by CrossedOpenDoorGoal; exact OPEN handles other planner-proven openables and
		// OPEN_AND_DROP handles only the atomic safe trapdoor descent.
		boolean exactOpeningAllowed = allowsExactOpening(this.objective);
		String p43TerrainSnapshot = p43GameTestSnapshot(world, "TERRAIN_EXACT",
				constructionAllowed, false, exactOpeningAllowed, failures,
				exactGoalRangeSquared, committedPillarBaseY);
		long p43TerrainStarted = this.p43GameTestTelemetryEnabled ? System.nanoTime() : 0L;
		TerrainPlan plan = frontWallPlan != null ? frontWallPlan : CrossedTerrainPlanner.findExactMutationPlan(this.mob, this.objective.position(),
				constructionAllowed, false, exactOpeningAllowed, failures,
				exactGoalRangeSquared, 1, committedPillarBaseY).orElse(null);
		long p43TerrainElapsed = this.p43GameTestTelemetryEnabled
				? System.nanoTime() - p43TerrainStarted : 0L;
		if (!hasSupportedConstructionContinuation(plan, world)) {
			plan = null;
		}
		TerrainAction action = firstMutation(plan);
		p43GameTestResult(world, "TERRAIN_EXACT", p43TerrainSnapshot,
				plan, action != null, p43TerrainElapsed);
		if (shouldRetryWithBreaking(plan, risesPastObjective(action))
				&& (action == null || CrossedConstructionService.isConstruction(action.type()))
				&& mayBreach(this.objective)
				&& !this.mob.isTerrainBreakRecoveryActive()) {
			if (!tryAcquirePlannerSlot(world, PlannerSite.TERRAIN_BREAK)) { return; }
			String p43BreakSnapshot = p43GameTestSnapshot(world, "TERRAIN_BREAK",
					constructionAllowed, true, false, failures,
					exactGoalRangeSquared, committedPillarBaseY);
			long p43BreakStarted = this.p43GameTestTelemetryEnabled ? System.nanoTime() : 0L;
			TerrainPlan alternative = CrossedTerrainPlanner.findExactMutationPlan(this.mob, this.objective.position(),
					constructionAllowed, true, false, failures, exactGoalRangeSquared, 1,
					committedPillarBaseY).orElse(null);
			p43GameTestResult(world, "TERRAIN_BREAK", p43BreakSnapshot,
					alternative, firstMutation(alternative) != null,
					this.p43GameTestTelemetryEnabled ? System.nanoTime() - p43BreakStarted : 0L);
			if (shouldUseBreakingAlternative(plan, alternative)) {
				plan = alternative;
				action = firstMutation(plan);
			}
		}
		// Never skip an earlier door or give a route containing a future BREAK to an executor.
		if (action == null) {
			recordTerrainPlanFailure(now);
			return;
		}
			if (!CrossedConstructionService.isConstruction(action.type())
					&& !CrossedOpeningService.isOpening(action.type())
					&& action.type() != ActionType.BREAK) { return; }
				this.failedTerrainPlanAttempts = 0;
				this.taskTerrain.clear();
			// This task executes exactly one mutation and replans afterward. Capturing future
			// plan cells would add per-tick validation cost and let unrelated distant changes
			// cancel otherwise-valid exact work.
			for (BlockPos center : List.of(action.sourcePos(), action.standPos(), action.blockPos())) {
				for (BlockPos pos : BlockPos.iterate(center.add(-1, -1, -1), center.add(1, 2, 1))) {
					if (!world.isChunkLoaded(new ChunkPos(pos).toLong())) {
						this.taskTerrain.clear();
						return;
					}
						this.taskTerrain.put(pos.toImmutable(), world.getBlockState(pos));
					}
				}
				if (!CrossedTerrainCoordinator.tryReservePlannedRoute(
						this.mob,
						action.blockPos(),
						reservationStand(action),
						this.objective.position(),
						this.objective.token(),
						action.type())) {
					this.taskTerrain.clear();
					deferTerrainContentionRetry(now);
					return;
				}
				this.plannedRouteReserved = true;
				this.pendingAction = action;
				this.pendingActionPlannedAt = now;
				rememberFrontWallStair(plan == frontWallPlan ? plan : null, action, now);
				clearConstructionContinuation();
				clearTerminalEdgeHold();
					this.pendingConstructionObjective = CrossedConstructionService.isConstruction(action.type())
							? this.objective : null;
					this.pendingBreachObjective = action.type() == ActionType.BREAK ? this.objective : null;
				this.breachEnclosure = this.pendingBreachObjective == null ? null
						: CrossedBreachEnclosure.prove(this.mob, action, this.objective.position());
				this.taskExpiresAt = now + PressureSettings.getTerrainPlanTimeoutTicks();
			// A new exact task gets one prompt source-path admission, then an installed
			// approach returns to the normal objective-probe cadence.
			this.nextProbeAt = Math.min(this.nextProbeAt, now + 1L);
	}

	static boolean shouldRetryWithBreaking(TerrainPlan plan, boolean risesPastObjective) {
		// A returned staged plan already passed the planner's continuation proof.
		return plan == null || risesPastObjective;
	}

	static boolean shouldUseBreakingAlternative(TerrainPlan alternative) {
		TerrainAction first = firstMutation(alternative);
		return first != null && first.type() == ActionType.BREAK;
	}

	static boolean shouldUseBreakingAlternative(TerrainPlan constructionPlan, TerrainPlan alternative) {
		TerrainAction first = firstMutation(alternative);
		if (first == null) { return false; }
		if (constructionPlan != null) {
			return first.type() == ActionType.BREAK;
		}
		return first.type() == ActionType.BREAK || CrossedConstructionService.isConstruction(first.type());
	}

	static boolean allowsOpeningContinuation(TraversalObjective objective) {
		return objective != null && (objective.kind() == TraversalObjective.Kind.HUNT
				|| objective.kind() == TraversalObjective.Kind.GROUP_REJOIN);
	}

	static boolean allowsExactOpening(TraversalObjective objective) {
		return allowsOpeningContinuation(objective) || allowsBreaching(objective);
	}

	static boolean hasSupportedConstructionContinuation(TerrainPlan plan, ServerWorld world) {
		return plan == null || world != null;
	}

	private int committedPillarBaseY(ServerWorld world) {
		if (world == null
				|| this.retainedPillarBaseY == Integer.MIN_VALUE
				|| this.retainedPillarStand == null
				|| this.retainedPillarObjective == null
				|| this.objective == null
				|| this.retainedPillarSupports.isEmpty()) {
			return Integer.MIN_VALUE;
		}
			if (!sameRetainedPillarObjective(this.retainedPillarObjective, this.objective)
					|| this.objective.position().getY() <= this.retainedPillarStand.getY()
					|| !this.mob.getBlockPos().equals(this.retainedPillarStand)) {
			clearRetainedPillarContinuity();
			return Integer.MIN_VALUE;
		}
		for (BlockPos support : this.retainedPillarSupports) {
			if (!world.isChunkLoaded(new ChunkPos(support).toLong())
					|| !world.getBlockState(support).isOf(Blocks.COBBLESTONE)) {
				clearRetainedPillarContinuity();
				return Integer.MIN_VALUE;
			}
		}
		return this.retainedPillarBaseY;
	}

	/**
	 * A grounded Named pursuing a player at least two blocks higher, standing on
	 * cobblestone it placed itself for this same pursuit, must not descend along
	 * a lower partial path while it still has material. Bounded by
	 * {@link CrossedPaidAscent#HOLD_TICKS} without new construction.
	 */
	private boolean holdsPaidAscent(ServerWorld world, TraversalObjective next, int partialEndY,
			int partialMaxY, long now) {
		if (this.mob.getArchetype() != CrossedArchetype.NAMED_CREW || world == null
				|| next.kind() != TraversalObjective.Kind.PURSUIT
				|| !(next.target() instanceof PlayerEntity player)
				|| this.mob.getTarget() != player || !this.mob.isValidLiveTarget(player)
				|| !this.mob.isOnGround() || this.mob.isInFluid() || this.mob.hasVehicle()
				|| !this.mob.hasConstructionMaterial()) {
			return false;
		}
		BlockPos support = this.mob.getBlockPos().down();
		return this.paidAscent.holds(support, next, now)
				&& world.isChunkLoaded(new ChunkPos(support).toLong())
				&& world.getBlockState(support).isOf(Blocks.COBBLESTONE)
				&& player.getBlockY() >= this.mob.getBlockY() + 2
				&& partialEndY < this.mob.getBlockY()
				&& partialMaxY <= this.mob.getBlockY();
	}

	private void rememberCompletedPillar(TerrainAction action) {
		if (action == null || action.type() != ActionType.PILLAR_UP || this.objective == null) {
			return;
		}
		boolean consecutive = this.retainedPillarBaseY != Integer.MIN_VALUE
				&& this.retainedPillarStand != null
					&& this.retainedPillarObjective != null
					&& sameRetainedPillarObjective(this.retainedPillarObjective, this.objective)
					&& action.sourcePos().equals(this.retainedPillarStand);
		if (!consecutive) {
			this.retainedPillarBaseY = action.sourcePos().getY();
			this.retainedPillarSupports.clear();
		}
		this.retainedPillarStand = action.standPos().toImmutable();
		this.retainedPillarObjective = this.objective;
		this.retainedPillarSupports.add(action.blockPos().toImmutable());
	}

		private void clearRetainedPillarContinuity() {
			this.retainedPillarBaseY = Integer.MIN_VALUE;
			this.retainedPillarStand = null;
			this.retainedPillarObjective = null;
			this.retainedPillarSupports.clear();
		}

		static boolean sameRetainedPillarObjective(TraversalObjective retained, TraversalObjective current) {
			if (retained == null || current == null) {
				return false;
			}
			if (retained.target() == null || current.target() == null) {
				return retained.sameDestination(current);
			}
			return retained.kind() == current.kind()
					&& java.util.Objects.equals(retained.token(), current.token())
					&& retained.dimension().equals(current.dimension())
					&& retained.target() == current.target()
					&& java.util.Objects.equals(retained.advisoryActionPos(), current.advisoryActionPos())
					&& retained.destructiveEntryAllowed() == current.destructiveEntryAllowed();
		}

		static boolean completedNonPillarLeavesRetainedStand(BlockPos retainedStand, BlockPos actorPos) {
			return retainedStand != null && actorPos != null && !retainedStand.equals(actorPos);
		}

	private void recordTerrainPlanFailure(long now) {
		this.failedTerrainPlanAttempts = Math.min(MAX_CONSECUTIVE_PLAN_FAILURES, this.failedTerrainPlanAttempts + 1);
		int delay = this.failedTerrainPlanAttempts >= MAX_CONSECUTIVE_PLAN_FAILURES
				? HARD_PLAN_FAILURE_BACKOFF_TICKS
				: failedTerrainPlanBackoffTicks(this.failedTerrainPlanAttempts,
						PressureSettings.getTerrainReplanCooldownTicks());
		this.nextTerrainPlanAt = Math.max(this.nextTerrainPlanAt, now + delay);
	}

	private void resetTerrainPlanBackoff(long now) {
		this.failedTerrainPlanAttempts = 0;
		this.nextTerrainPlanAt = Math.min(this.nextTerrainPlanAt, now);
	}

	private void deferTerrainContentionRetry(long now) {
		long jitter = Math.floorMod(this.mob.getId(), 7);
		this.nextTerrainPlanAt = Math.max(
				this.nextTerrainPlanAt,
				now + PressureSettings.getTerrainReplanCooldownTicks() + jitter);
	}

	static int failedTerrainPlanBackoffTicks(int failures, int cooldownTicks) {
		int cooldown = Math.max(1, cooldownTicks);
		int shift = Math.min(4, Math.max(0, failures - 1));
		return Math.min(MAX_FAILED_PLAN_BACKOFF_TICKS, cooldown << shift);
	}

	private boolean risesPastObjective(TerrainAction action) {
		// Building above a same-level solid obstruction is not vertical access to the
		// destination. Let the bounded planner compare that climb with an exact breach.
		return action != null && (action.type() == ActionType.PILLAR_UP || action.type() == ActionType.PLACE_STEP)
				&& action.standPos().getY() > this.objective.position().getY();
	}

	static boolean canRetainWaterExitForMovingTarget(TraversalObjective current, TraversalObjective next) {
		return current != null
				&& next != null
				&& current.target() != null
				&& current.target() == next.target()
				&& current.kind() == next.kind()
				&& java.util.Objects.equals(current.token(), next.token())
				&& current.dimension().equals(next.dimension());
	}

	private static TerrainAction firstMutation(TerrainPlan plan) {
		return plan == null ? null : plan.actions().stream().filter(TerrainAction::modifiesWorld).findFirst().orElse(null);
	}

	/** Raiders share one limit, and when it is spent nobody of them digs any further. */
	private boolean mayBreach(TraversalObjective objective) { return allowsBreaching(objective) && RaidDestruction.mayBreach(this.mob, this.mob.getBlockPos()); }

	static boolean allowsBreaching(TraversalObjective objective) {
		return objective != null && objective.destructiveEntryAllowed();
	}

	private CrossedExactTerrainService service() {
		if (this.pendingAction != null && CrossedOpeningService.isOpening(this.pendingAction.type())) {
			return this.opening;
		}
		return this.pendingAction != null && this.pendingAction.type() == ActionType.BREAK ? this.breach : this.construction;
	}

	static BlockPos reservationStand(TerrainAction action) {
		return action.type() == ActionType.BREAK || action.type() == ActionType.OPEN
				? action.sourcePos()
				: action.standPos();
	}

	private boolean refreshPlannedRouteReservation() {
		if (this.pendingAction == null || this.objective == null || this.service().isActive()) {
			return this.pendingAction != null && this.service().isActive();
		}
		if (!this.plannedRouteReserved) {
			return false;
		}
		TraversalObjective reserved = this.pendingBreachObjective == null ? this.objective : this.pendingBreachObjective;
		boolean refreshed = CrossedTerrainCoordinator.refreshActivePlannedRoute(
					this.mob,
					reserved.position(),
					reserved.token());
		if (!refreshed) {
			this.plannedRouteReserved = false;
		}
		return refreshed;
	}

		private boolean canRetainLocalBreach(TraversalObjective next) {
		TraversalObjective planned = this.pendingBreachObjective;
		return planned != null && next != null && planned.kind() == TraversalObjective.Kind.PURSUIT
				&& next.kind() == planned.kind() && planned.target() != null && planned.target() == next.target()
				&& this.mob.isValidLiveTarget(next.target())
				&& java.util.Objects.equals(planned.token(), next.token())
				&& planned.dimension().equals(next.dimension())
				&& planned.destructiveEntryAllowed() && next.destructiveEntryAllowed()
				&& java.util.Objects.equals(planned.advisoryActionPos(), next.advisoryActionPos())
					// Wall breaches keep their original bounded/enclosure rules. A single
					// initialized overhead pillar clearance has its own exact live witness.
					&& (locallyRelevantBreachDestination(planned.position(), next.position(), this.pendingAction)
							|| canRetainActiveOverheadBreach(planned, next)
							|| this.breach.activeBreakWindupTicks() > 0 && this.breachEnclosure != null
									&& this.breachEnclosure.remainsRelevant(this.mob, next.position()));
	}

	/**
	 * An initialized one-block pillar clearance is not a horizontal wall breach.
	 * Preserve its paid windup only for the same bounded elevated runner while
	 * the actor is still on the exact source and owns the live action claim.
	 * The ordinary terrain-context snapshot, live FAILED permit, expected state,
	 * work reach and commit policy checks still run before every mutation.
	 */
	private boolean canRetainActiveOverheadBreach(TraversalObjective planned, TraversalObjective next) {
		if (this.mob.getArchetype() != CrossedArchetype.NAMED_CREW
				|| !(next.target() instanceof PlayerEntity player) || this.mob.getTarget() != player
				|| !player.getBlockPos().equals(next.position())
				|| this.breach.activeBreakWindupTicks() <= 0 || !this.plannedRouteReserved
				|| !this.mob.isOnGround() || this.mob.isInFluid() || this.mob.hasVehicle()
				|| !this.mob.getBlockPos().equals(this.pendingAction.sourcePos())
				|| !this.breach.atSource(this.pendingAction)
				|| !this.breach.isValid(this.mob.getWorld().getTime())) {
			return false;
		}
		if (locallyRelevantOverheadBreachDestination(planned.position(), next.position(), this.pendingAction)) {
			return true;
		}
		if (!overheadBreachDestinationCompatible(planned.position(), next.position(), this.pendingAction)) {
			return canRetainSupportedZeroVectorOverhead(planned, next);
		}
		// A medium block needs 118-140 base break ticks; the W11 runner crosses
		// the original four-cell allowance in ~18 ticks. Extend only the live
		// relevance witness, never the reservation's original objective or expiry.
		// A sequence of one-cell supported updates on the same elevated course
		// is not a large teleport or a replacement target. The executor still
		// needs a fresh FAILED permit and its original expected state to commit.
		TraversalObjective previous = this.objective;
		return sameRetainedPillarObjective(planned, previous)
				&& (continuouslyRelevantOverheadBreachDestination(planned.position(), previous.position(),
						next.position(), this.pendingAction)
					|| isAdjacentOverheadDiagonalTransition(planned.position(), previous.position(),
						next.position(), this.pendingAction)
						&& supportedAdjacentOverheadDiagonal(planned, previous, next))
				&& player.isOnGround() && !player.isInFluid() && !player.hasVehicle()
				&& this.mob.getWorld() instanceof ServerWorld world
				&& CrossedNavigationHelper.isValidGroundPos(world, previous.position())
				&& CrossedNavigationHelper.isValidGroundPos(world, next.position());
	}

	/**
	 * Only the one-cell seam of two adjacent octants in the original
	 * nonzero quadrant. Do not roll the reservation or accept further
	 * off-sector drift. A previously accepted seam cell may remain occupied
	 * while the same initialized overhead work finishes.
	 */
	static boolean isAdjacentOverheadDiagonalTransition(BlockPos planned, BlockPos previous,
			BlockPos current, TerrainAction action) {
		if (!overheadBreachDestinationCompatible(planned, previous, action)
				|| !overheadBreachDestinationCompatible(planned, current, action)
				|| previous.getSquaredDistance(current) != 1.0D
				|| planned.getSquaredDistance(current) <= 16.0D) {
			return false;
		}
		BlockPos source = action.sourcePos();
		return sameNonzeroQuadrantNearDiagonal(source, planned, previous)
				&& sameNonzeroQuadrantNearDiagonal(source, planned, current)
				&& sameOverheadAscentSector(source, planned, previous)
						!= sameOverheadAscentSector(source, planned, current);
	}

	private static boolean sameNonzeroQuadrantNearDiagonal(BlockPos source, BlockPos planned, BlockPos cell) {
		long px = (long) planned.getX() - source.getX(), pz = (long) planned.getZ() - source.getZ();
		long cx = (long) cell.getX() - source.getX(), cz = (long) cell.getZ() - source.getZ();
		return px != 0 && pz != 0 && Long.signum(px) == Long.signum(cx)
				&& Long.signum(pz) == Long.signum(cz)
				&& Math.abs(Math.abs(cx) - Math.abs(cz)) <= 1L;
	}

	private static boolean isRetainedOverheadDiagonalCell(TraversalObjective planned,
			TraversalObjective current, TerrainAction action) {
		return planned != null && current != null
				&& overheadBreachDestinationCompatible(planned.position(), current.position(), action)
				&& planned.position().getSquaredDistance(current.position()) > 16.0D
				&& sameNonzeroQuadrantNearDiagonal(action.sourcePos(), planned.position(), current.position())
				&& !sameOverheadAscentSector(action.sourcePos(), planned.position(), current.position());
	}

	private boolean supportedAdjacentOverheadDiagonal(TraversalObjective planned,
			TraversalObjective previous, TraversalObjective next) {
		TerrainAction action = this.pendingAction;
		if (action == null || planned == null || previous == null || next == null
				|| this.mob.getArchetype() != CrossedArchetype.NAMED_CREW
				|| !(next.target() instanceof PlayerEntity player) || this.mob.getTarget() != player
				|| !this.mob.isValidLiveTarget(player) || !player.getBlockPos().equals(next.position())
				|| !sameRetainedPillarObjective(planned, previous) || !sameRetainedPillarObjective(planned, next)
				|| !planned.destructiveEntryAllowed() || !next.destructiveEntryAllowed()
				|| this.breach.activeBreakWindupTicks() <= 0 || !this.plannedRouteReserved
				|| !this.mob.isOnGround() || this.mob.isInFluid() || this.mob.hasVehicle()
				|| !this.mob.getBlockPos().equals(action.sourcePos()) || !this.breach.atSource(action)
				|| !(this.mob.getWorld() instanceof ServerWorld world)
				|| !player.isOnGround() || player.isInFluid() || player.hasVehicle()
				|| !CrossedWorldModificationPolicy.isMobWorldModificationAllowed(world)
				|| !CrossedNavigationHelper.isValidGroundPos(world, previous.position())
				|| !CrossedNavigationHelper.isValidGroundPos(world, next.position())
				|| !overlapsOriginalTerminalSupport(world, action.sourcePos())) {
			return false;
		}
		BlockPos support = next.position().down();
		if (support.getY() <= action.blockPos().getY()
				|| !world.isChunkLoaded(new ChunkPos(support).toLong())) { return false; }
		BlockState floor = world.getBlockState(support);
		if (!floor.isFullCube(world, support) || !floor.getFluidState().isEmpty()
				|| floor.getBlock() instanceof net.minecraft.block.FallingBlock
				|| CrossedTerrainGeometry.isHazardous(floor)
				|| Math.abs(player.getY() - next.position().getY()) > 0.05D
				|| world.getBlockCollisions(player, player.getBoundingBox().contract(0.01D)).iterator().hasNext()
				|| world.getBlockCollisions(this.mob, this.mob.getBoundingBox().contract(0.01D)).iterator().hasNext()) {
			return false;
		}
		return floor.getCollisionShape(world, support).getBoundingBoxes().stream()
				.anyMatch(box -> hasFootprintOverlapWithSupport(player.getBoundingBox(), support, box));
	}

	/**
	 * Only a local arrival at the source column can have a zero horizontal
	 * vector without being a reversal. Do not change the immutable planned
	 * target or permit a new action from this exception. In particular, a
	 * ceiling that is the player's floor must never qualify.
	 */
	private boolean canRetainSupportedZeroVectorOverhead(TraversalObjective planned, TraversalObjective next) {
		TerrainAction action = this.pendingAction;
		if (!isZeroVectorOverheadDestination(planned, next, action)
				|| this.mob.getArchetype() != CrossedArchetype.NAMED_CREW
				|| !(next.target() instanceof PlayerEntity player) || this.mob.getTarget() != player
				|| !this.mob.isValidLiveTarget(player) || !player.getBlockPos().equals(next.position())
				|| !sameRetainedPillarObjective(planned, next)
				|| !planned.destructiveEntryAllowed() || !next.destructiveEntryAllowed()
				|| !sameRetainedPillarObjective(planned, this.objective)
				|| this.objective.position().getSquaredDistance(next.position()) > 1.0D
				|| this.breach.activeBreakWindupTicks() <= 0 || !this.plannedRouteReserved
				|| !this.mob.isOnGround() || this.mob.isInFluid() || this.mob.hasVehicle()
				|| !this.mob.getBlockPos().equals(action.sourcePos()) || !this.breach.atSource(action)
				|| !(this.mob.getWorld() instanceof ServerWorld world)
				|| !this.breach.isValid(world.getTime())
				|| !player.isOnGround() || player.isInFluid() || player.hasVehicle()
				|| !CrossedWorldModificationPolicy.isMobWorldModificationAllowed(world)
				|| !CrossedNavigationHelper.isValidGroundPos(world, this.objective.position())
				|| !CrossedNavigationHelper.isValidGroundPos(world, next.position())
				|| !overlapsOriginalTerminalSupport(world, action.sourcePos())) {
			return false;
		}
		BlockPos support = next.position().down();
		// A separate, non-falling full support above the break, not the
		// proposed break cell itself or gravity-dependent replacement.
		if (support.getY() <= action.blockPos().getY()
				|| !world.isChunkLoaded(new ChunkPos(support).toLong())) { return false; }
		BlockState floor = world.getBlockState(support);
		if (!floor.isFullCube(world, support) || !floor.getFluidState().isEmpty()
				|| floor.getBlock() instanceof net.minecraft.block.FallingBlock
				|| CrossedTerrainGeometry.isHazardous(floor)
				|| Math.abs(player.getY() - next.position().getY()) > 0.05D
				|| world.getBlockCollisions(player, player.getBoundingBox().contract(0.01D)).iterator().hasNext()
				|| world.getBlockCollisions(this.mob, this.mob.getBoundingBox().contract(0.01D)).iterator().hasNext()) {
			return false;
		}
		return floor.getCollisionShape(world, support).getBoundingBoxes().stream()
				.anyMatch(box -> hasFootprintOverlapWithSupport(player.getBoundingBox(), support, box));
	}

	private static boolean isZeroVectorOverheadDestination(TraversalObjective planned,
			TraversalObjective next, TerrainAction action) {
		if (planned == null || next == null || action == null || action.type() != ActionType.BREAK
				|| action.sourcePos() == null || !action.sourcePos().up(2).equals(action.blockPos())
				|| !action.sourcePos().up().equals(action.standPos())
				|| planned.position().getY() != next.position().getY()
				|| next.position().getY() <= action.blockPos().getY() + 1
				|| planned.position().getSquaredDistance(next.position()) > 16.0D) { return false; }
		BlockPos source = action.sourcePos();
		// The immutable original vector must be nonzero. A negative or
		// perpendicular nonzero vector still follows the original rejection.
		return next.position().getX() == source.getX() && next.position().getZ() == source.getZ()
				&& (planned.position().getX() != source.getX() || planned.position().getZ() != source.getZ());
	}

	static boolean locallyRelevantOverheadBreachDestination(BlockPos planned, BlockPos current,
			TerrainAction action) {
		return overheadBreachDestinationCompatible(planned, current, action)
				&& planned.getSquaredDistance(current) <= 16.0D;
	}

	static boolean continuouslyRelevantOverheadBreachDestination(BlockPos planned, BlockPos previous,
			BlockPos current, TerrainAction action) {
		if (!overheadBreachDestinationCompatible(planned, previous, action)
				|| !overheadBreachDestinationCompatible(planned, current, action)
				|| previous.getSquaredDistance(current) > 1.0D) {
			return false;
		}
		// Same original horizontal octant, not a rolling license to clear an
		// unrelated hillside. The previous objective is the last live accepted
		// update of this still-owned action; its immutable reservation stays put.
		BlockPos source = action.sourcePos();
		return sameOverheadAscentSector(source, planned, previous)
				&& sameOverheadAscentSector(source, planned, current);
	}

	private static boolean sameOverheadAscentSector(BlockPos source, BlockPos planned, BlockPos current) {
		long px = (long) planned.getX() - source.getX();
		long pz = (long) planned.getZ() - source.getZ();
		long cx = (long) current.getX() - source.getX();
		long cz = (long) current.getZ() - source.getZ();
		return Long.signum(px) == Long.signum(cx) && Long.signum(pz) == Long.signum(cz)
				&& (Math.abs(px) >= Math.abs(pz)) == (Math.abs(cx) >= Math.abs(cz));
	}

	private static boolean overheadBreachDestinationCompatible(BlockPos planned, BlockPos current,
			TerrainAction action) {
		if (planned == null || current == null || action == null || action.type() != ActionType.BREAK
				|| action.sourcePos() == null || action.blockPos() == null || action.standPos() == null
				|| !action.blockPos().equals(action.sourcePos().up(2))
				|| !action.standPos().equals(action.sourcePos().up())
				|| planned.getY() != current.getY() || current.getY() <= action.blockPos().getY()) {
			return false;
		}
		// Keep the same local ascent relevant; a runner returning across the
		// source is not permission to finish an obsolete overhead break.
		BlockPos source = action.sourcePos();
		long px = (long) planned.getX() - source.getX();
		long pz = (long) planned.getZ() - source.getZ();
		long cx = (long) current.getX() - source.getX();
		long cz = (long) current.getZ() - source.getZ();
		return px * cx + pz * cz > 0L;
	}

		static boolean locallyRelevantBreachDestination(BlockPos planned, BlockPos current, TerrainAction action) {
			if (planned == null || current == null || action == null || action.type() != ActionType.BREAK
					|| planned.getY() != current.getY() || planned.getSquaredDistance(current) > 16.0D) {
				return false;
			}

			int dx = action.blockPos().getX() - action.sourcePos().getX();
			int dz = action.blockPos().getZ() - action.sourcePos().getZ();
			return dx * dx + dz * dz == 1
				&& (planned.getX() - action.blockPos().getX()) * dx
						+ (planned.getZ() - action.blockPos().getZ()) * dz > 0
					&& (current.getX() - action.blockPos().getX()) * dx
						+ (current.getZ() - action.blockPos().getZ()) * dz > 0;
		}

		private boolean canRetainLocalConstruction(TraversalObjective next) {
			TraversalObjective planned = this.pendingConstructionObjective;
			return planned != null && next != null
					&& planned.kind() == TraversalObjective.Kind.PURSUIT
					&& next.kind() == planned.kind()
					&& planned.target() != null && planned.target() == next.target()
					&& this.mob.isValidLiveTarget(next.target())
					&& java.util.Objects.equals(planned.token(), next.token())
					&& planned.dimension().equals(next.dimension())
					&& planned.destructiveEntryAllowed() == next.destructiveEntryAllowed()
					&& java.util.Objects.equals(planned.advisoryActionPos(), next.advisoryActionPos())
						&& (locallyRelevantConstructionDestination(planned.position(), next.position(), this.pendingAction)
								|| this.mob.getArchetype() == CrossedArchetype.NAMED_CREW
										&& next.target() instanceof PlayerEntity
										&& this.mob.getTarget() == next.target()
									&& (canRetainDistantVerifiedPillar(next)
										|| canRetainCertifiedFrontWallStep(next)
										|| (this.construction.isActiveExactPillar()
											|| canRetainVerifiedConstructionSourceApproach())
											&& locallyRelevantMovingPlayerPillarDestination(
													planned.position(), next.position(), this.pendingAction)
										|| (this.construction.isActiveExactStep()
											|| this.construction.isClaimedStepAwaitingClearance(this.mob.getWorld().getTime())
											|| canRetainVerifiedConstructionSourceApproach())
											&& (locallyRelevantMovingPlayerStepDestination(
													planned.position(), next.position(), this.pendingAction)
												|| this.mob.getWorld() instanceof ServerWorld stairWorld
													&& sharedWallStairStepStillRelevant(stairWorld, planned.position(),
															next.position(), this.pendingAction)
													&& hasNearbyNamedPursuitCrowd(stairWorld, next))));
		}

		/**
		 * A distant runner can cross two cells during the windup of the first
		 * certified front-wall stair step. Keep only this already reserved local
		 * mutation under the original stair witness, never a generic remote step.
		 * Fresh objective probes, lease refresh, snapshot and exact executor
		 * checks still decide whether the placement may actually commit.
		 */
		private boolean canRetainCertifiedFrontWallStep(TraversalObjective next) {
			FrontWallStairWitness w = this.frontWallStair;
			long now = this.mob.getWorld().getTime();
			if (w == null || w.completed() || w.face() == null || w.side() == null
					|| this.pendingAction == null || this.pendingAction.type() != ActionType.PLACE_STEP
					|| !this.plannedRouteReserved || !this.mob.isOnGround()
					|| !liveFrontWallStair(next, now)
						|| !this.construction.atSource(w.action())
							&& !(w.needsSourceRecertification()
								&& horizontalDistanceSquared(this.mob.getBlockPos(), w.action().sourcePos()) <= 4.0D
								&& canRetainVerifiedConstructionSourceApproach())) {
				return false;
			}
			BlockPos source = w.action().sourcePos();
			BlockPos target = next.position();
			int rise = target.getY() - source.getY();
			long sideDistance = ((long) target.getX() - source.getX()) * w.side().getOffsetX()
					+ ((long) target.getZ() - source.getZ()) * w.side().getOffsetZ();
			return rise >= 2 && frontWallStepProjectionStillRelevant(source,
					w.objective().position(), target, w.side(), rise)
					// Below the legacy projection floor, only continuously observed
					// supported crown movement may retain this already certified action.
					&& (sideDistance >= rise - 1L || this.frontWallStairObservedAt == now
							&& target.equals(this.frontWallStairObservedTarget))
					&& CrossedTerrainPlanner.crossesFrontWallPlane(source, target, w.face())
					&& terrainContextValid(now);
		}

		/**
		 * A moving crown target can shift before an already selected one-block pillar
		 * reaches its source. Preserve ONLY the owned, live, safe source approach or
		 * the grounded actor already at that source. The planned-route lease, exact
		 * terrain snapshot, expiry, fresh FAILED permit, and live action claim still
		 * revalidate independently before any modification or jump.
		 */
		private boolean canRetainVerifiedConstructionSourceApproach() {
			if (this.pendingAction == null
					|| this.pendingAction.type() != ActionType.PILLAR_UP
						&& this.pendingAction.type() != ActionType.PLACE_STEP
					|| this.construction.isActive() || !this.plannedRouteReserved
					|| !this.mob.isOnGround() || this.mob.isInFluid() || this.mob.hasVehicle()) {
				return false;
			}
			if (this.construction.atSource(this.pendingAction)) {
				return true;
			}
			// A freshly reserved route waits one admitted fresh probe before its
			// exact source path is installed. Same-target drift in that bounded
			// gap is not evidence against the step; later checks still decide.
			long now = this.mob.getWorld().getTime();
			if (!hasTaskApproach() && this.pendingActionPlannedAt != Long.MIN_VALUE
					&& now >= this.pendingActionPlannedAt
					&& now - this.pendingActionPlannedAt <= SOURCE_APPROACH_ADMISSION_GRACE_TICKS) {
				return true;
			}
			return this.ownedTaskApproach && hasTaskApproach()
					&& this.mob.getNavigation() instanceof CrossedNavigationRequest request
					&& request.crossedNomad$getRequestRevision() == this.ownedRequest;
		}

		/**
		 * An elevated player crossing adjacent leaves typically moves two or more
		 * blocks during PILLAR_UP centering. Canceling the already-verified one-step
		 * ascent at every refreshed player block can prevent any vertical recovery.
		 * This admits only one fixed-height, exact local pillar step toward a still
		 * elevated SAME player. Geometry, support, target identity, plan expiry,
		 * terrain snapshots, claim ownership, and live placement/jump safety retain
		 * their independent checks. It never extends other build or breach actions.
		 */
		static boolean locallyRelevantMovingPlayerPillarDestination(
				BlockPos planned, BlockPos current, TerrainAction action) {
			if (planned == null || current == null || action == null
					|| action.type() != ActionType.PILLAR_UP || action.sourcePos() == null
					|| action.standPos() == null || action.blockPos() == null
					|| !action.standPos().equals(action.sourcePos().up())
					|| !action.blockPos().equals(action.sourcePos())
					|| planned.getY() < action.standPos().getY() + 2
					|| current.getY() < action.standPos().getY() + 2
					|| Math.abs(current.getY() - planned.getY()) > 2
					|| horizontalDistanceSquared(planned, current)
							> RETAINED_NAMED_PILLAR_TARGET_DRIFT_SQUARED
					|| horizontalDistanceSquared(action.sourcePos(), current)
							> RETAINED_NAMED_PILLAR_TARGET_FROM_SOURCE_SQUARED) {
				return false;
			}
			return action.standPos().getSquaredDistance(current)
					< action.sourcePos().getSquaredDistance(current);
		}

		/**
		 * A verified lateral step on the way up a crown should finish its one exact
		 * placement after a nearby moving player shifts two cells. It must remain
		 * a real cardinal step upward, with its result still strictly closer to
		 * that same elevated target. The exact executor separately rechecks the
		 * live claim, world state, support, expiry and mutation permission.
		 */
		/**
		 * A crowd's shared wall stair serves every same-target follower reaching
		 * the elevated deck, wherever the runner walks across it. One already
		 * claimed real step beside a solid wall therefore stays relevant while the
		 * same player remains on that deck level within a bounded source radius,
		 * even after it reverses laterally. All placement checks still apply.
		 */
		static boolean sharedWallStairStepStillRelevant(
				ServerWorld world, BlockPos planned, BlockPos current, TerrainAction action) {
			if (world == null || planned == null || current == null || action == null
					|| action.type() != ActionType.PLACE_STEP || action.sourcePos() == null
					|| action.standPos() == null || action.blockPos() == null
					|| !action.standPos().equals(action.blockPos().up())
					|| action.sourcePos().getY() != action.blockPos().getY()
					|| Math.abs(action.sourcePos().getX() - action.blockPos().getX())
							+ Math.abs(action.sourcePos().getZ() - action.blockPos().getZ()) != 1
					|| planned.getY() < action.standPos().getY() + 2
					|| current.getY() < action.standPos().getY() + 2
					|| Math.abs(current.getY() - planned.getY()) > 1
					|| horizontalDistanceSquared(action.sourcePos(), current) > 144.0D) {
				return false;
			}
			Direction along = Direction.fromVector(action.blockPos().getX() - action.sourcePos().getX(), 0,
					action.blockPos().getZ() - action.sourcePos().getZ());
			if (along == null) { return false; }
			for (Direction face : new Direction[] {along.rotateYClockwise(), along.rotateYCounterclockwise()}) {
				BlockPos wall = action.blockPos().offset(face);
				if (world.isChunkLoaded(new ChunkPos(wall).toLong())
						&& world.getBlockState(wall).isSolidBlock(world, wall)
						&& world.getBlockState(wall.up()).isSolidBlock(world, wall.up())) {
					return true;
				}
			}
			return false;
		}

		static boolean locallyRelevantMovingPlayerStepDestination(
				BlockPos planned, BlockPos current, TerrainAction action) {
			if (planned == null || current == null || action == null
					|| action.type() != ActionType.PLACE_STEP || action.sourcePos() == null
					|| action.standPos() == null || action.blockPos() == null
					|| !action.standPos().equals(action.blockPos().up())
					|| action.sourcePos().getY() != action.blockPos().getY()
					|| Math.abs(action.sourcePos().getX() - action.blockPos().getX())
							+ Math.abs(action.sourcePos().getZ() - action.blockPos().getZ()) != 1
					// A climb can reduce 3D distance even after the player reverses
					// behind the step. Do not spend a claim on the wrong side of the source.
					|| ((long) current.getX() - action.sourcePos().getX())
							* (action.blockPos().getX() - action.sourcePos().getX())
							+ ((long) current.getZ() - action.sourcePos().getZ())
								* (action.blockPos().getZ() - action.sourcePos().getZ()) <= 0L
					|| planned.getY() < action.standPos().getY() + 2
					|| current.getY() < action.standPos().getY() + 2
					|| Math.abs(current.getY() - planned.getY()) > 2
					|| horizontalDistanceSquared(planned, current)
							> RETAINED_NAMED_PILLAR_TARGET_DRIFT_SQUARED
					|| horizontalDistanceSquared(action.sourcePos(), current)
							> RETAINED_NAMED_PILLAR_TARGET_FROM_SOURCE_SQUARED) {
				return false;
			}
			return action.standPos().getSquaredDistance(current)
					< action.sourcePos().getSquaredDistance(current);
		}

		private static double horizontalDistanceSquared(BlockPos one, BlockPos two) {
			long dx = (long) one.getX() - two.getX();
			long dz = (long) one.getZ() - two.getZ();
			return (double) dx * dx + (double) dz * dz;
		}

		static boolean locallyRelevantConstructionDestination(
				BlockPos planned, BlockPos current, TerrainAction action) {
			if (planned == null || current == null || action == null
					|| !CrossedConstructionService.isConstruction(action.type())
					|| planned.getSquaredDistance(current) > RETAINED_CONSTRUCTION_TARGET_DRIFT_SQUARED) {
				return false;
			}
			// The planner already proved the action useful for the planned objective.
			// Retain it only while the refreshed target remains close to that snapshot
			// and the resulting stand is still no farther from the live target than the
			// action source. After this single mutation, normal replanning resumes.
			return action.standPos().getSquaredDistance(current)
					<= action.sourcePos().getSquaredDistance(current);
		}

		static boolean breachCriticalSnapshotCell(TerrainAction action, BlockPos pos) {
		return pos.equals(action.blockPos()) || pos.equals(action.blockPos().up())
				|| pos.equals(action.blockPos().down())
				|| pos.equals(action.sourcePos()) || pos.equals(action.sourcePos().up())
				|| pos.equals(action.sourcePos().down())
				|| pos.equals(action.standPos()) || pos.equals(action.standPos().up())
				|| pos.equals(action.standPos().down());
	}

	/**
	 * The natural-cliff trace shows a short complete owned approach to a local
	 * pillar canceled when the same distant elevated runner moves two blocks.
	 * The near-crown radius is not a measure of source reachability. Preserve
	 * one independently authorized exact pillar, never a remote mining task.
	 * The original task snapshot, lease, expiry and live mutation permit still
	 * govern approachOrExecute and tickExactTask.
	 */
	private boolean canRetainDistantVerifiedPillar(TraversalObjective next) {
		TraversalObjective planned = this.pendingConstructionObjective;
		if (planned == null || this.pendingAction == null
				|| !distantPillarDestinationCompatible(planned.position(), next.position(), this.pendingAction)
				|| !this.plannedRouteReserved
				|| !(this.mob.getWorld() instanceof ServerWorld world)
				|| !CrossedWorldModificationPolicy.isMobWorldModificationAllowed(world)
				|| !PressureSettings.isTerrainTraversalEnabled()
				|| this.mob.isInFluid() || this.mob.hasVehicle()) {
			return false;
		}
		long now = world.getTime();
		if (this.construction.isActiveExactPillar()) {
			return this.construction.isValid(now);
		}
		return now <= this.taskExpiresAt
				&& this.mob.getBlockPos().getSquaredDistance(this.pendingAction.sourcePos()) <= 16.0D
				&& canRetainVerifiedConstructionSourceApproach()
				&& terrainContextValid(now);
	}

	static boolean distantPillarDestinationCompatible(BlockPos planned, BlockPos current, TerrainAction action) {
		if (planned == null || current == null || action == null
				|| action.type() != ActionType.PILLAR_UP
				|| action.sourcePos() == null || action.standPos() == null || action.blockPos() == null
				|| !action.standPos().equals(action.sourcePos().up())
				|| !action.blockPos().equals(action.sourcePos())
				|| planned.getY() < action.standPos().getY() + 2
				|| current.getY() < action.standPos().getY() + 2
				|| Math.abs(current.getY() - planned.getY()) > 2
				|| horizontalDistanceSquared(planned, current) > RETAINED_NAMED_PILLAR_TARGET_DRIFT_SQUARED) {
			return false;
		}
		// Do not keep a distant ascent after a reversal across its source.
		long px = (long) planned.getX() - action.sourcePos().getX();
		long pz = (long) planned.getZ() - action.sourcePos().getZ();
		long cx = (long) current.getX() - action.sourcePos().getX();
		long cz = (long) current.getZ() - action.sourcePos().getZ();
		return (double) px * cx + (double) pz * cz > 0.0D
				&& action.standPos().getSquaredDistance(current)
					< action.sourcePos().getSquaredDistance(current);
	}

	static boolean allowsConstruction(TraversalObjective objective) {
		return objective != null && switch (objective.kind()) {
			case PURSUIT, RAID, HUNT, GROUP_REJOIN -> true;
			default -> false;
		};
	}

	static boolean allowsRecentSearchConstruction(TraversalObjective objective,
			CrossedArchetype archetype, BlockPos observedPlayerPos, boolean recentDirectPlayerEvidence) {
		return objective != null && objective.kind() == TraversalObjective.Kind.SEARCH
				&& archetype == CrossedArchetype.NAMED_CREW
				&& objective.target() == null && !objective.destructiveEntryAllowed()
				&& observedPlayerPos != null && observedPlayerPos.equals(objective.position())
				&& recentDirectPlayerEvidence;
	}

	private boolean terrainContextValid(long now) {
		if (!PressureSettings.isTerrainTraversalEnabled()) { return false; }
		if (this.breachEnclosure != null && (this.objective == null
				|| !this.breachEnclosure.remainsRelevant(this.mob, this.objective.position()))) {
			return false;
		}
		// Expiry and lease loss are observed even when the shared probe budget returns UNKNOWN.
		if (service().isActive() && !service().isValid(now)) { return false; }
		// The existing budget-wait service supplies its own bounded expiry extension.
		if (!service().isActive() && now > this.taskExpiresAt) { return false; }
		if (this.construction.isLanding() || this.breach.isSettling() || this.opening.isCommittedFall()) { return true; }
		// The exceptional source-column retention must not outlive its
		// independent support or collision witness, even without target drift.
		if (this.breach.activeBreakWindupTicks() > 0
				&& isZeroVectorOverheadDestination(this.pendingBreachObjective, this.objective, this.pendingAction)
				&& !canRetainSupportedZeroVectorOverhead(this.pendingBreachObjective, this.objective)) {
			return false;
		}
		// A retained off-octant seam cell is not permission to keep mining
		// after that live independent support or target disappears.
		if (this.breach.activeBreakWindupTicks() > 0
				&& isRetainedOverheadDiagonalCell(this.pendingBreachObjective, this.objective, this.pendingAction)
				&& !supportedAdjacentOverheadDiagonal(this.pendingBreachObjective, this.objective, this.objective)) {
			return false;
		}
		// While an inactive exact task is only approaching its source, no mutation can
		// occur. Defer the expensive local snapshot scan until the next scheduled probe
		// (or immediately on source arrival). Active windups still validate every tick.
		if (!service().isActive() && !atPendingActionSource()
				&& (now < this.nextProbeAt || now < this.probeDeniedUntil)) {
			if (!(this.mob.getWorld() instanceof ServerWorld world)) { return false; }
			for (BlockPos pos : this.taskTerrain.keySet()) {
				if (!world.isChunkLoaded(new ChunkPos(pos).toLong())) { return false; }
			}
			return true;
		}
		for (Map.Entry<BlockPos, BlockState> entry : this.taskTerrain.entrySet()) {
			if (!(this.mob.getWorld() instanceof ServerWorld world)
					|| !world.isChunkLoaded(new ChunkPos(entry.getKey()).toLong())
					|| !this.mob.getWorld().getBlockState(entry.getKey()).equals(entry.getValue())
						&& (this.pendingAction.type() != ActionType.BREAK
								|| breachCriticalSnapshotCell(this.pendingAction, entry.getKey()))) {
				return false;
			}
		}
		if (this.pendingAction.type() == ActionType.BREAK
				&& (!mayBreach(this.objective) || CrossedBlockBreakHelper.getBreakTier(this.mob.getWorld(),
						this.pendingAction.blockPos(), this.mob.getMaxBreakTier(), this.mob) == BreakTier.NONE)) {
			return false;
		}
		return true;
	}

	private void approachOrExecute(ServerWorld world, long now) {
		if (service().isActive()) {
			tickExactTask(now);
			return;
		}
		if (atPendingActionSource()) {
			if (!refreshPlannedRouteReservation()) {
				cancelTerrainTask("source-route-lease-lost");
				deferTerrainContentionRetry(now);
				this.nextProbeAt = 0L;
				return;
			}
			if (!recertifyPendingFrontWallSource(world, now)) { return; }
			stopOwnedPath();
				TraversalObjective work = this.pendingBreachObjective == null ? this.objective : this.pendingBreachObjective;
				boolean breaking = this.pendingAction.type() == ActionType.BREAK;
				if (breaking && !this.breach.decidesToBreak(work, now < this.breachUnwillingUntil)) {
					// Nothing is claimed or begun, and a player shifting a block does not make it ask again any sooner.
					if (now >= this.breachUnwillingUntil) {
						this.breachUnwillingUntil = now + PressureSettings.getTerrainReplanCooldownTicks();
					}
					cancelTerrainTask("breaker-not-yet-willing");
					this.nextTerrainPlanAt = Math.max(this.nextTerrainPlanAt, this.breachUnwillingUntil);
					return;
				}
				if (breaking ? this.breach.startDecided(work, this.pendingAction, this::mutationPermitted)
						: service().start(work, this.pendingAction, this::mutationPermitted)) {
					if (this.pendingAction.type() == ActionType.BREAK) { this.breachStarts++; }
					else if (CrossedOpeningService.isOpening(this.pendingAction.type())) { this.openingStarts++; }
					else { this.constructionStarts++; }
				tickExactTask(now);
			} else {
				cancelTerrainTask("exact-service-start-rejected");
			}
			return;
		}
		// A newly planned approach waits for a two-probe admission on the next tick.
		if (hasTaskApproach() || !this.sourceProbeReserved) { return; }
		Path approach = CrossedNaturalPathProbe.findFreshPathTo(this.mob, this.pendingAction.sourcePos(), 0);
		if (approach == null || approach.getEnd() == null || !approach.reachesTarget()
				|| !approach.getEnd().getBlockPos().equals(this.pendingAction.sourcePos()) || !isSafe(approach)) {
			cancelTerrainTask("exact-source-approach-unusable");
			return;
		}
		if (this.mob.getNavigation().startMovingAlong(approach, this.objective.speed())) {
			rememberOwnedPath(0, true);
		}
	}

	/** A nearby source is not an arrived alternate staircase source. Keep the
	 * existing complete safe source approach until the actor enters that cell. */
	private boolean atPendingActionSource() {
		if (this.pendingAction == null || !service().atSource(this.pendingAction)) { return false; }
		FrontWallStairWitness w = this.frontWallStair;
		return w == null || !w.needsSourceRecertification() || !w.action().equals(this.pendingAction)
				|| this.mob.isOnGround() && this.mob.getBlockPos().equals(w.action().sourcePos());
	}

	/** The alternate-source proof only authorizes an approach. Re-run the
	 * exact staircase proof at the arrived source, under a fresh FAILED probe
	 * and the unchanged planner allowance, before starting its first action. */
	private boolean recertifyPendingFrontWallSource(ServerWorld world, long now) {
		FrontWallStairWitness w = this.frontWallStair;
		if (w == null || !w.needsSourceRecertification() || !w.action().equals(this.pendingAction)) { return true; }
		if (!liveFrontWallStair(this.objective, now) || !terrainContextValid(now)) {
			cancelTerrainTask("front-wall-source-witness-invalid");
			return false;
		}
		if (!mutationPermitted()) { return false; }
		FrontWallCertification certification = admitFrontWallCertification(world, this.objective,
				w.detourEnd(), now, w.face(), w.side(), w.raisedSourceApproach());
		if (!certification.admitted()) { return false; }
		TerrainPlan plan = certification.plan();
		Direction side = stairSide(plan);
		if (side != w.side() || stairFace(plan, side) != w.face()
				|| !plan.start().equals(w.action().sourcePos()) || !w.action().equals(firstMutation(plan))) {
			cancelTerrainTask("front-wall-source-recertification-failed");
			this.nextProbeAt = 0L;
			return false;
		}
		this.frontWallStair = new FrontWallStairWitness(w.objective(), w.detourEnd(), w.face(), w.side(),
				w.action(), w.expiresAt(), false, false, false);
		return true;
	}

	private boolean hasTaskApproach() {
		Path live = this.mob.getNavigation().getCurrentPath();
		return this.pendingAction != null && this.ownedTaskApproach
				&& this.ownedPath != null
				&& this.mob.getNavigation() instanceof CrossedNavigationRequest request
				&& request.crossedNomad$getRequestRevision() == this.ownedRequest
				&& live == this.ownedPath && !live.isFinished()
				&& live.reachesTarget() && live.getEnd() != null
				&& live.getEnd().getBlockPos().equals(this.pendingAction.sourcePos()) && isSafe(live);
	}

	private boolean mutationPermitted() {
		long now = this.mob.getWorld().getTime();
		return this.lastFreshProbeAt == now && this.lastProbe == TraversalEscalation.Probe.FAILED;
	}

	private void tickExactTask(long now) {
		CrossedExactTerrainService exact = service();
		TerrainAction finishedAction = this.pendingAction;
		exact.tick();
		if (!exact.isActive()) {
			boolean completed = exact.completedExactly();
			FrontWallStairWitness w = this.frontWallStair;
			if (w != null && !w.completed() && w.action().equals(finishedAction)) {
				this.frontWallStair = completed ? new FrontWallStairWitness(w.objective(), w.detourEnd(),
						w.face(), w.side(), w.action(), now + COMPLETED_STEP_CONTINUATION_TICKS, true, false, false) : null;
			}
			long nextAttempt = exact.nextAttemptAt();
				this.constructionContinuationStand = completed && finishedAction != null
						&& (finishedAction.type() == ActionType.PLACE_BRIDGE || finishedAction.type() == ActionType.PLACE_STEP)
						? finishedAction.standPos().toImmutable() : null;
					this.constructionContinuationSource = completed && finishedAction != null
							&& finishedAction.type() == ActionType.PLACE_STEP
							? finishedAction.sourcePos().toImmutable() : null;
				this.followingConstructionContinuation = false;
				this.constructionContinuationObjective = completed && finishedAction != null
						&& finishedAction.type() == ActionType.PLACE_STEP ? this.objective : null;
				this.constructionContinuationBuiltAt = this.constructionContinuationObjective == null
						? Long.MIN_VALUE : now;
				if (completed && finishedAction != null) {
					if (finishedAction.type() == ActionType.PLACE_STEP
							|| finishedAction.type() == ActionType.PILLAR_UP) {
						this.recentlyGainedStand = finishedAction.standPos().toImmutable();
						this.recentlyGainedObjective = this.objective;
						this.recentlyGainedAt = now;
					}
					if (finishedAction.type() == ActionType.PLACE_STEP
							|| finishedAction.type() == ActionType.PILLAR_UP) {
						this.paidAscent.recordSupport(finishedAction.blockPos(), this.objective, now);
					}
					if (finishedAction.type() == ActionType.PILLAR_UP) {
						rememberCompletedPillar(finishedAction);
					} else if (completedNonPillarLeavesRetainedStand(
							this.retainedPillarStand, this.mob.getBlockPos())) {
						clearRetainedPillarContinuity();
					}
			}
			cancelTerrainTask("exact-service-finished-or-invalidated");
			this.nextProbeAt = 0L;
			this.nextTerrainPlanAt = Math.max(now, nextAttempt);
		}
	}

	private void tickWaterExitTask(long now) {
		this.waterExit.tick();
		if (!this.waterExit.isActive()) {
			long nextAttempt = this.waterExit.nextAttemptAt();
			this.waterExit.cancel();
			this.nextProbeAt = 0L;
			this.nextTerrainPlanAt = Math.max(now, nextAttempt);
		}
	}

	private void cancelTerrainTask(String reason) {
		if (this.frontWallStair != null && !this.frontWallStair.completed()) { this.frontWallStair = null; }
		if (this.pendingAction != null) {
			long now = this.mob.getWorld().getTime();
			this.lastTerrainCancellation = reason;
			this.lastTerrainCancellationAt = now;
				if (this.mob.getCommandTags().contains("crossed_nomad.terrain_debug")) {
					LivingEntity target = this.objective == null ? null : this.objective.target();
						TraversalObjective plannedTask = this.pendingBreachObjective != null
								? this.pendingBreachObjective : this.pendingConstructionObjective;
						CrossedNomad.LOGGER.info(
							"[TraversalCancel] mob={} uuid={} tags={} tick={} reason={} actor={} planned={} liveTarget={} action={} block={} source={} probe={} lastFresh={} windup={} enclosed={} reserved={} service={}",
							this.mob.getId(), this.mob.getUuid(), this.mob.getCommandTags().stream().sorted().toList(),
							now, reason, this.mob.getPos(),
								plannedTask == null ? "none" : plannedTask.position(),
							 target == null ? "none" : target.getBlockPos(), this.pendingAction.type(),
						this.pendingAction.blockPos(), this.pendingAction.sourcePos(), this.lastProbe,
						this.lastFreshProbeAt, this.breach.activeBreakWindupTicks(),
						this.breachEnclosure != null, this.plannedRouteReserved, service().debug());
			}
		}
		// A pending exact task may own a vanilla approach to its source. Once the
		// task is invalidated that route is stale too. Track its provenance rather
		// than its current endpoint because vanilla may recalculate the Path object;
		// request ownership still prevents unrelated navigation from being stopped.
		if (this.ownedTaskApproach) {
			stopOwnedPath();
		}
		this.construction.cancel();
		this.breach.cancel();
		this.opening.cancel();
		this.waterExit.cancel();
		CrossedTerrainCoordinator.releaseActiveRoute(this.mob);
			this.plannedRouteReserved = false;
			this.pendingAction = null;
			this.pendingActionPlannedAt = Long.MIN_VALUE;
			this.pendingConstructionObjective = null;
			this.pendingBreachObjective = null;
		this.breachEnclosure = null;
		this.taskTerrain.clear();
	}

	public TraversalObjective getTerrainWorkObjective() {
		return this.pendingAction == null ? null : this.objective;
	}

	public boolean hasTerrainAccessPrivilege() {
		return terrainAccessPrivilege(
				this.pendingAction != null,
				this.plannedRouteReserved,
				this.pendingAction != null && service().isActive());
	}

	/** Preserve an already-started confined escape while its same live player moves out of sight or range. */
	public boolean isCertifiedConfinedBreachFor(LivingEntity target) {
		return target instanceof PlayerEntity && this.mob.isValidLiveTarget(target)
				&& this.pendingAction != null && this.pendingAction.type() == ActionType.BREAK
				&& this.pendingBreachObjective != null
				&& this.pendingBreachObjective.kind() == TraversalObjective.Kind.PURSUIT
				&& this.pendingBreachObjective.target() == target
				&& this.objective != null && this.objective.kind() == TraversalObjective.Kind.PURSUIT
				&& this.objective.target() == target
				&& this.breachEnclosure != null && this.breach.isActive()
				&& this.breach.activeBreakWindupTicks() > 0
				&& this.breach.isValid(this.mob.getWorld().getTime())
				&& this.breachEnclosure.remainsRelevant(this.mob, target.getBlockPos());
	}

	static boolean terrainAccessPrivilege(boolean pendingAction, boolean plannedRouteReserved, boolean exactServiceActive) {
		return pendingAction && (plannedRouteReserved || exactServiceActive);
	}

	public boolean hasPendingConstruction() {
		return this.pendingAction != null && CrossedConstructionService.isConstruction(this.pendingAction.type());
	}
	public boolean hasPendingBreach() { return this.pendingAction != null && this.pendingAction.type() == ActionType.BREAK; }
	public boolean hasPendingOpening() {
		return this.pendingAction != null && CrossedOpeningService.isOpening(this.pendingAction.type());
	}
	public boolean isBreachActive() { return this.breach.isActive(); }
	public int getBreachStarts() { return this.breachStarts; }
	public int getActiveBreakWindupTicks() { return this.breach.activeBreakWindupTicks(); }
	public boolean isConstructionActive() { return this.construction.isActive(); }
	/** Called only with a live indexed action claim; a planned corridor is insufficient. */
	public boolean ownsLivePillarClearance(BlockPos base, UUID token) {
		return this.mob.getArchetype() == CrossedArchetype.NAMED_CREW
				&& this.pendingAction != null
				&& (this.pendingAction.type() == ActionType.PILLAR_UP && this.construction.isActiveExactPillar()
						|| this.pendingAction.type() == ActionType.PLACE_STEP
								&& this.construction.isClaimedStepAwaitingClearance(this.mob.getWorld().getTime()))
				&& this.pendingAction.blockPos().equals(base) && this.objective != null
				&& token.equals(this.objective.token()) && this.objective.target() == this.mob.getTarget()
				&& this.mob.isValidLiveTarget(this.mob.getTarget());
	}

	private void clearPillarClearance() {
		if (this.pillarClearance != null) {
			CrossedTerrainCoordinator.releaseClearanceDestination(this.mob);
		}
		this.pillarClearance = null;
		this.pillarClearanceDestination = null;
		this.pillarClearanceRouteEnd = null;
	}

	/** Only this Goal commands the follower's own grounded MoveControl. */
	private boolean tickPillarClearance(ServerWorld world, TraversalObjective next, long now) {
		Path live = this.mob.getNavigation().getCurrentPath();
		if (this.mob.getArchetype() != CrossedArchetype.NAMED_CREW
				|| next.kind() != TraversalObjective.Kind.PURSUIT || next.target() != this.mob.getTarget()
				|| next.target() == null || !this.mob.isOnGround() || this.mob.isInFluid() || this.mob.hasVehicle()
				|| this.pendingAction != null || this.waterExit.isActive() || this.v3Route != null
				|| this.parkourReplay.isActive() || this.movementKit.isActive()
				|| this.ownedTaskApproach || this.ownedRangedReposition
				|| (live != null && !live.isFinished() && (this.ownedPath == null
					|| !(this.mob.getNavigation() instanceof CrossedNavigationRequest request)
					|| request.crossedNomad$getRequestRevision() != this.ownedRequest
					|| live.reachesTarget()))) {
			clearPillarClearance();
			return false;
		}
		if (!CrossedTerrainCoordinator.isLivePillarClearance(this.mob, this.pillarClearance)) {
			clearPillarClearance();
			this.pillarClearance = CrossedTerrainCoordinator.findPillarClearance(this.mob);
			if (this.pillarClearance == null) { return false; }
			this.pillarClearanceUntil = now + 45L;
		}
		if (now >= this.pillarClearanceUntil) {
			if (this.pillarClearanceDestination != null || this.pillarClearanceRouteEnd != null) {
				CrossedTerrainCoordinator.releaseClearanceDestination(this.mob);
				this.pillarClearanceDestination = null;
				this.pillarClearanceRouteEnd = null;
			}
			return false;
		}
		BlockPos base = this.pillarClearance.base();
		if (this.pillarClearanceDestination == null
				|| !certifyPillarClearance(world, this.pillarClearanceDestination, base)) {
			this.pillarClearanceDestination = null;
			// Spread equally blocked followers across the four cardinal exits.
			Direction[] directions = {Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST};
			int offset = Math.floorMod(this.mob.getUuid().hashCode(), directions.length);
			double bestDistance = Double.POSITIVE_INFINITY;
			for (int i = 0; i < directions.length; i++) {
				BlockPos candidate = base.offset(directions[(i + offset) % directions.length]);
				double distance = this.mob.getPos().squaredDistanceTo(Vec3d.ofBottomCenter(candidate));
				if (distance < bestDistance && certifyPillarClearance(world, candidate, base)) {
					this.pillarClearanceDestination = candidate;
					bestDistance = distance;
				}
			}
		}
		BlockPos waypoint = this.pillarClearanceDestination;
		if (waypoint == null && this.pillarClearanceRouteEnd != null
				&& this.mob.getBlockPos().equals(this.pillarClearanceRouteEnd)
				&& !this.mob.getBoundingBox().intersects(new Box(base).stretch(0.0D, 1.0D, 0.0D).expand(0.10D))) {
			// Already standing on the reserved empty endpoint: hold it for the lease.
			waypoint = this.pillarClearanceRouteEnd;
		} else if (waypoint == null) {
			// Every adjacent exit is a wall or another body. Walk a short certified
			// same-level route through the soft crowd to a genuinely empty stand.
			CrossedPillarClearanceSearch.Route route = CrossedPillarClearanceSearch.find(
					new ClearanceGrid(world, base, now), this.mob.getBlockPos(),
					Math.floorMod(this.mob.getUuid().hashCode(), 4), this.pillarClearanceRouteEnd);
			if (route == null) {
				CrossedTerrainCoordinator.releaseClearanceDestination(this.mob);
				this.pillarClearanceRouteEnd = null;
				return false;
			}
			this.pillarClearanceRouteEnd = route.destination();
			waypoint = route.firstStep();
		} else {
			this.pillarClearanceRouteEnd = null;
		}
		// Direct and multi-step exits must reserve the same exclusive resource.
		// Otherwise two followers can select the same empty stand before either arrives.
		BlockPos endpoint = this.pillarClearanceRouteEnd != null ? this.pillarClearanceRouteEnd : waypoint;
		if (!CrossedTerrainCoordinator.reserveClearanceDestination(this.mob, endpoint, now)) {
			CrossedTerrainCoordinator.releaseClearanceDestination(this.mob);
			this.pillarClearanceDestination = null;
			this.pillarClearanceRouteEnd = null;
			return false;
		}
		stopOwnedPath();
		this.objective = next;
		Vec3d center = Vec3d.ofBottomCenter(waypoint);
		double dx = center.x - this.mob.getX(), dz = center.z - this.mob.getZ();
		// Hold only this specific cleared actor until the lease ends or the bounded
		// window expires; an unrelated pursuit never inherits the old destination.
		this.mob.getMoveControl().moveTo(center.x, center.y, center.z,
				dx * dx + dz * dz < 0.0025D
						&& !this.mob.getBoundingBox().intersects(new Box(base).expand(0.10D)) ? 0.0D : 0.8D);
		this.nextProbeAt = 0L;
		return true;
	}

	/** World-backed block/body proofs for {@link CrossedPillarClearanceSearch}. */
	private final class ClearanceGrid implements CrossedPillarClearanceSearch.Grid {
		private final ServerWorld world;
		private final BlockPos base;
		private final long now;
		private final Box column;

		ClearanceGrid(ServerWorld world, BlockPos base, long now) {
			this.world = world;
			this.base = base;
			this.now = now;
			this.column = new Box(base).stretch(0.0D, 1.0D, 0.0D).expand(0.02D);
		}

		private Box bodyAt(BlockPos cell) {
			if (cell.equals(CrossedTraversalGoal.this.mob.getBlockPos())) {
				return CrossedTraversalGoal.this.mob.getBoundingBox().contract(0.001D);
			}
			Box body = CrossedTraversalGoal.this.mob.getBoundingBox().contract(0.001D);
			Vec3d center = Vec3d.ofBottomCenter(cell);
			return body.offset(center.x - CrossedTraversalGoal.this.mob.getX(),
					center.y - CrossedTraversalGoal.this.mob.getY(), center.z - CrossedTraversalGoal.this.mob.getZ());
		}

		@Override
		public boolean canStep(BlockPos from, BlockPos to) {
			int level = CrossedTraversalGoal.this.mob.getBlockY();
			if (to.getY() != level || from.getY() != level) { return false; }
			Box swept = bodyAt(from).union(bodyAt(to));
			for (int x = MathHelper.floor(swept.minX); x <= MathHelper.floor(swept.maxX); x++) {
				for (int z = MathHelper.floor(swept.minZ); z <= MathHelper.floor(swept.maxZ); z++) {
					BlockPos floor = new BlockPos(x, to.getY() - 1, z);
					if (!this.world.isChunkLoaded(new ChunkPos(floor).toLong())
							|| !this.world.isInBuildLimit(floor) || !this.world.getWorldBorder().contains(floor)) { return false; }
					BlockState support = this.world.getBlockState(floor);
					if (!support.isFullCube(this.world, floor) || CrossedTerrainGeometry.isHazardous(support)
							|| !support.getFluidState().isEmpty()) { return false; }
					for (int y = to.getY(); y <= MathHelper.floor(swept.maxY); y++) {
						BlockPos cell = new BlockPos(x, y, z);
						if (!this.world.isInBuildLimit(cell) || !this.world.getWorldBorder().contains(cell)) { return false; }
						BlockState state = this.world.getBlockState(cell);
						if (CrossedTerrainGeometry.isHazardous(state) || !state.getFluidState().isEmpty()) { return false; }
					}
				}
			}
			return !this.world.getBlockCollisions(CrossedTraversalGoal.this.mob, swept).iterator().hasNext();
		}

		@Override
		public boolean isEmptyEndpoint(BlockPos cell) {
			Box end = bodyAt(cell);
			if (end.intersects(this.column)
					|| CrossedTerrainCoordinator.isClearanceDestinationReservedByOther(CrossedTraversalGoal.this.mob, cell, this.now)
					|| CrossedTerrainCoordinator.intersectsLiveClaimColumn(this.world, end)) { return false; }
			return this.world.doesNotIntersectEntities(CrossedTraversalGoal.this.mob,
					net.minecraft.util.shape.VoxelShapes.cuboid(end));
		}

		@Override
		public boolean isClaimedColumn(BlockPos cell) {
			return cell.getX() == this.base.getX() && cell.getZ() == this.base.getZ();
		}
	}

	private boolean certifyPillarClearance(ServerWorld world, BlockPos destination, BlockPos base) {
		if (destination.getY() != base.getY() || Math.abs(this.mob.getY() - destination.getY()) > 0.05D) {
			return false;
		}
		Vec3d center = Vec3d.ofBottomCenter(destination);
		Box body = this.mob.getBoundingBox().contract(0.001D);
		Box end = body.offset(center.x - this.mob.getX(), center.y - this.mob.getY(),
				center.z - this.mob.getZ());
		if (end.intersects(new Box(base).expand(0.02D))
				|| CrossedTerrainCoordinator.isClearanceDestinationReservedByOther(this.mob, destination, world.getTime())
				|| CrossedTerrainCoordinator.intersectsLiveClaimColumn(world, end)) { return false; }
		Box swept = body.union(end);
		// Conservative full-footprint support and empty swept body, including
		// the starting footprint. No diagonal void shortcuts or unloaded reads.
		for (int x = MathHelper.floor(swept.minX); x <= MathHelper.floor(swept.maxX); x++) {
			for (int z = MathHelper.floor(swept.minZ); z <= MathHelper.floor(swept.maxZ); z++) {
				BlockPos floor = new BlockPos(x, destination.getY() - 1, z);
				if (!world.isChunkLoaded(new ChunkPos(floor).toLong())
						|| !world.isInBuildLimit(floor) || !world.getWorldBorder().contains(floor)) { return false; }
				BlockState support = world.getBlockState(floor);
				if (!support.isFullCube(world, floor) || CrossedTerrainGeometry.isHazardous(support)
						|| !support.getFluidState().isEmpty()) { return false; }
				for (int y = destination.getY(); y <= MathHelper.floor(swept.maxY); y++) {
					BlockPos cell = new BlockPos(x, y, z);
					if (!world.isInBuildLimit(cell) || !world.getWorldBorder().contains(cell)) { return false; }
					BlockState state = world.getBlockState(cell);
					if (CrossedTerrainGeometry.isHazardous(state) || !state.getFluidState().isEmpty()) { return false; }
				}
			}
		}
		return !world.getBlockCollisions(this.mob, swept).iterator().hasNext()
				&& world.doesNotIntersectEntities(this.mob, net.minecraft.util.shape.VoxelShapes.cuboid(end));
	}
	public int getConstructionStarts() { return this.constructionStarts; }
	public int getAutonomousParkourStarts() { return this.autonomousParkourStarts; }
	/**
	 * A live, physically airborne committed jump may not inherit a lateral
	 * collision shove from another Named while its trajectory is being replayed.
	 * Grounded approaches, run-ups, landings and unrelated movement remain fully
	 * collidable. The active replay is short lived and still obeys gravity.
	 */
	public boolean isCommittedParkourAirborne() {
		return this.parkourReplay.isActive() && !this.mob.isOnGround();
	}
	/** Complete, live-certified Phase 2 mixed-graph route commitments (never partial frontiers). */
	public int getV3RouteStarts() { return this.v3RouteStarts; }
	public int getV3InterceptRouteStarts() { return this.v3InterceptRouteStarts; }
	/**
	 * Phase 3A gives grounded pursuit steering to the entity's one existing
	 * MoveControl, never to a competing navigation or goal. Mixed routes with
	 * jumps/climbs retain their calibrated Phase 2 execution until 3B/3C.
	 */
	public boolean isPhase3AGroundTravel() {
		if (this.mob.getArchetype() != CrossedArchetype.NAMED_CREW
				|| this.objective == null || this.objective.kind() != TraversalObjective.Kind.PURSUIT
				|| !(this.objective.target() instanceof PlayerEntity player)
				|| this.mob.getTarget() != player || !this.mob.isValidLiveTarget(player)
				|| this.pendingAction != null || this.parkourReplay.isActive()
				|| this.parkourRoute.isActive() || this.movementKit.isActive()
				|| this.waterExit.isActive() || this.construction.isActive()
				|| this.breach.isActive() || this.opening.isActive()
				|| this.terminalEdgeHoldStand != null || this.ownedRangedReposition) {
			return false;
		}
		if (this.v3Route != null) {
			return !this.v3RoutePhysicalActionStarted
					&& this.v3Route.edges().stream().allMatch(edge ->
						edge.action() == CrossedRoutePlanner.Action.WALK
								|| edge.action() == CrossedRoutePlanner.Action.SPRINT);
		}
		Path live = this.mob.getNavigation().getCurrentPath();
		return live != null && live == this.ownedPath && !live.isFinished()
				&& live.reachesTarget() && !this.ownedTaskApproach;
	}

		/**
		 * A direct flat-ground heading may replace only MoveControl's transient
		 * waypoint bearing, never a real navigation command or owned Path. This
		 * deliberately excludes V3, parkour, task approaches and foreign requests.
		 * The MoveControl must independently verify every live-world collision,
		 * full-footprint support and loaded chunk along the short straight line.
		 */
		public boolean isPhase3ADirectPlayerBearingAllowed() {
			if (!isPhase3AGroundTravel() || this.v3Route != null
					|| !(this.mob.getNavigation() instanceof CrossedNavigationRequest request)
					|| request.crossedNomad$getRequestRevision() != this.ownedRequest) {
				return false;
			}
			Path live = this.mob.getNavigation().getCurrentPath();
			return live != null && live == this.ownedPath && !live.isFinished()
					&& live.reachesTarget() && !this.ownedTaskApproach;
		}
	public int getV3Searches() { return this.v3Searches; }
	public int getStalledPursuitRecoveries() { return this.stalledPursuitRecoveries; }
	public int getV3TwoJumpRouteStarts() { return this.v3TwoJumpRouteStarts; }
	public int getV3JumpClimbRouteStarts() { return this.v3JumpClimbRouteStarts; }
	public int getAutonomousParkourRoutePlans() { return this.autonomousParkourRoutePlans; }
	public int getAutonomousParkourRetainedHops() { return this.autonomousParkourRetainedHops; }
	public int getAutonomousParkourRunUps() { return this.autonomousParkourRunUps; }
	public boolean isOpeningActive() { return this.opening.isActive(); }
	public int getOpeningStarts() { return this.openingStarts; }
	public boolean isWaterExitActive() { return this.waterExit.isActive(); }

	private TraversalObjective currentObjective(boolean captureRangedVisibility) {
		if (!this.mob.isAlive() || !(this.mob.getWorld() instanceof ServerWorld world)) {
			this.targetSnapshot = null;
			clearGuidanceRawObjective();
			return null;
		}
		CrossedObjectiveProviders.TargetSnapshot targetSnapshot =
				CrossedObjectiveProviders.TargetSnapshot.capture(this.mob, captureRangedVisibility);
		Crossed leader = CrossedTraversalGuidance.leader(this.mob);
		LivingEntity leaderTarget = leader == null ? null : leader.getTarget();
		if (CrossedObjectiveProviders.shouldAdoptLeaderTarget(this.mob, leader, leaderTarget, targetSnapshot.target())) {
			this.mob.setTarget(leaderTarget);
			targetSnapshot = CrossedObjectiveProviders.TargetSnapshot.capture(this.mob, captureRangedVisibility);
		}
		this.targetSnapshot = targetSnapshot;
		observeParkourTarget(targetSnapshot, world);
		for (CrossedObjectiveProvider provider : this.providers) {
			TraversalObjective candidate = provider.currentObjective(this.mob, targetSnapshot);
			if (candidate != null) {
				BlockPos pos = candidate.position();
				BlockPos action = candidate.advisoryActionPos();
				if (candidate.dimension().equals(world.getRegistryKey())
						&& world.isInBuildLimit(pos) && world.getWorldBorder().contains(pos)
						&& CrossedNavigationHelper.isTerrainLoaded(world, pos.getX() >> 4, pos.getZ() >> 4)
						&& (action == null || world.isInBuildLimit(action) && world.getWorldBorder().contains(action)
								&& CrossedNavigationHelper.isTerrainLoaded(world, action.getX() >> 4, action.getZ() >> 4))) {
					CrossedObjectiveProviders.retireWarningActivityAfterEarlierWinner(this.providers, this.mob, provider);
					rememberGuidanceRawObjective(candidate, world);
					return candidate;
				}
			}
		}
		rememberGuidanceRawObjective(null, world);
		return null;
	}

	private void observeParkourTarget(CrossedObjectiveProviders.TargetSnapshot snapshot, ServerWorld world) {
		if (this.mob.getArchetype() != CrossedArchetype.NAMED_CREW
				|| !(snapshot.target() instanceof PlayerEntity player)) {
			this.parkourTrail.reset();
			this.parkourTargetMotion.reset();
			this.playerMovementObservation.reset();
			this.playerMovementTrackEpoch = Long.MIN_VALUE;
			return;
		}
		observeParkourPlayer(player, world);
	}

	private void observeParkourPlayer(PlayerEntity player, ServerWorld world) {
		if (!(player instanceof net.minecraft.server.network.ServerPlayerEntity serverPlayer)) {
			// Existing mock-player and test fixtures may not be server-network players.
			observeLegacyParkourPlayerForTests(player, world);
			return;
		}
		PlayerMovementRecorderService.watch(serverPlayer);
		// Being assigned a player target (including raids and confined breaches) is not
		// proof of watching their flight. Only a continuously visible timeline may
		// authorize previously captured shared jump evidence.
		this.playerMovementObservation.observe(player.getUuid(),
				world.getRegistryKey().getValue().toString(), world.getTime(),
				this.mob.getVisibilityCache().canSee(player),
				this.mob.getTraversalTargetRevision());
		PlayerMovementRecorderService.Track track = PlayerMovementRecorderService.track(serverPlayer);
		if (track == null) {
			// A new target receives no historical movement until its first completed server tick.
			this.parkourTargetMotion.reset();
			return;
		}
		if (this.playerMovementTrackEpoch != track.epoch()) {
			this.playerMovementObservation.reset();
			this.parkourTargetMotion.reset();
			this.playerMovementTrackEpoch = track.epoch();
			this.lastReportedPlayerMovementEvent = Long.MIN_VALUE;
			return;
		}
		PlayerMovementRecorderService.Frame frame = track.newestFrame();
		if (frame != null && frame.tick() >= world.getTime() - 2L
				&& this.playerMovementObservation.permitsFrame(
						player.getUuid(), track.dimension(), frame.tick())) {
			this.parkourTargetMotion.observe(player.getUuid(), frame.pos(), frame.onGround(),
					frame.tick(), frame.onGround() ? frame.feet().getY() : Integer.MIN_VALUE);
		} else {
			this.parkourTargetMotion.reset();
		}
		if (this.mob.getCommandTags().contains("crossed_nomad.terrain_debug")) {
			for (PlayerMovementRecorderService.Event event : track.events(world.getTime(),
						PlayerMovementRecorderService.Kind.POWERED_JUMP, 1)) {
				if (event.endTick() > this.lastReportedPlayerMovementEvent
						&& this.playerMovementObservation.witnessed(player.getUuid(), track.dimension(),
								event.startTick(), event.endTick())) {
					CrossedNomad.LOGGER.info("[PlayerMovementV2Debug] mob={} target={} kind={} launch={} landing={} ticks={}->{} epoch={}",
							this.mob.getId(), player.getUuid(), event.kind(), event.launch(), event.landing(),
							event.startTick(), event.endTick(), event.epoch());
					this.lastReportedPlayerMovementEvent = event.endTick();
				}
			}
		}
	}

	/** Only returns player jumps actually witnessed by this pursuer, never another mob's history. */
	private List<PlayerParkourTrail.Link> witnessedParkourLinks(long now) {
		if (!(this.mob.getTarget() instanceof net.minecraft.server.network.ServerPlayerEntity player)) {
			return this.parkourTrail.links(now);
		}
		PlayerMovementRecorderService.Track track = PlayerMovementRecorderService.track(player);
		if (track == null) {
			// A real player with no current recording cannot inherit per-mob legacy
			// demonstrations from a previous target or server session.
			return List.of();
		}
		if (track.epoch() != this.playerMovementTrackEpoch) {
			return List.of();
		}
		List<PlayerParkourTrail.Link> permitted = new java.util.ArrayList<>(8);
		for (PlayerMovementRecorderService.Event event : track.events(now,
					PlayerMovementRecorderService.Kind.POWERED_JUMP, 8)) {
			if (now - event.endTick() > PlayerParkourTrail.LINK_TTL_TICKS
					|| !this.playerMovementObservation.witnessed(
						player.getUuid(), track.dimension(), event.startTick(), event.endTick())) {
				continue;
			}
			permitted.add(new PlayerParkourTrail.Link(
					event.launch(), event.landing(), event.startTick(), event.endTick(),
					event.horizontalDistanceSquared(), event.verticalDelta()));
		}
		return List.copyOf(permitted);
	}

	private void observeLegacyParkourPlayerForTests(PlayerEntity player, ServerWorld world) {
		BlockPos observedFeet = player.getBlockPos();
		if (player.isOnGround()) {
			BlockPos normalizedFeet = resolveParkourLaunch(
					player.getX(), player.getY(), player.getZ(),
					Math.max(0.1D, player.getWidth() * 0.5D - 0.01D),
					feet -> isSafeParkourStand(world, feet),
					feet -> CrossedTerrainGeometry.findStandY(world, feet, player.getWidth()));
			if (normalizedFeet != null) {
				observedFeet = normalizedFeet;
			}
		}
		this.parkourTargetMotion.observe(player.getUuid(), player.getPos(), player.isOnGround(), world.getTime(),
				player.isOnGround() ? observedFeet.getY() : Integer.MIN_VALUE);
		PlayerParkourTrail.Link link = this.parkourTrail.observe(
				player.getUuid(), observedFeet, player.getPos(), player.isOnGround(), world.getTime());
		if (link != null && this.mob.getCommandTags().contains("crossed_nomad.terrain_debug")) {
			CrossedNomad.LOGGER.info(
					"[ParkourTrailDebug] mob={} uuid={} player={} launch={} landing={} launchTick={} landingTick={} horizontalDistanceSq={} verticalDelta={}",
					this.mob.getId(), this.mob.getUuid(), player.getGameProfile().getName(),
					link.launch(), link.landing(), link.launchTick(), link.landingTick(),
					link.horizontalDistanceSquared(), link.verticalDelta());
		}
	}

				TraversalObjective rawObjective() {
					clearSchedulerPreflight();
					return currentObjective(false);
				}

			TraversalObjective guidanceRawObjective() {
				if (this.guidanceRawObjectiveResolved && this.mob.getWorld() instanceof ServerWorld world
						&& world == this.guidanceRawWorld && world.getTime() == this.guidanceRawTick
						&& this.mob.getTraversalTargetRevision() == this.guidanceRawTargetRevision
						&& this.mob.getTraversalEvidenceRevision() == this.guidanceRawEvidenceRevision) {
					if (this.guidanceRawObjective == null) {
						return null;
					}
					LivingEntity target = this.guidanceRawObjective.target();
					if (target == null || target.isAlive() && !target.isRemoved() && target.getWorld() == world
							&& this.guidanceRawObjective.position().equals(target.getBlockPos())
							&& this.mob.getTarget() == target) {
						return this.guidanceRawObjective;
					}
				}
				return currentObjective(false);
			}
			CrossedTraversalGuidance guidance() { return this.guidance; }
	public int getReusedRouteCount() { return this.guidance.reusedRoutes(); }
	public int getSearchCandidateProbeCount() { return this.guidance.candidateProbes(); }
		public int getCompletedInspectionCount() { return this.guidance.completedInspections(); }

			private void retireCompletedLocalWarningIfSearchExhausted(TraversalObjective raw) {
				if (this.guidance.isArrivalSearchExhausted(raw)) {
					CrossedObjectiveProviders.retireCompletedLocalVillageWarning(this.providers, this.mob, raw);
				}
			}

			private void cacheSchedulerPreflight(TraversalObjective raw) {
			clearSchedulerPreflight();
			if (raw == null || !(this.mob.getWorld() instanceof ServerWorld world)) {
				return;
			}
			this.schedulerPreflightObjective = raw;
			this.schedulerPreflightTargetSnapshot = this.targetSnapshot;
			this.schedulerPreflightWorld = world;
			this.schedulerPreflightTick = world.getTime();
			this.schedulerPreflightTargetRevision = this.mob.getTraversalTargetRevision();
			this.schedulerPreflightEvidenceRevision = this.mob.getTraversalEvidenceRevision();
		}

		private TraversalObjective consumeSchedulerPreflightOrResolve() {
			TraversalObjective cached = this.schedulerPreflightObjective;
			CrossedObjectiveProviders.TargetSnapshot cachedSnapshot = this.schedulerPreflightTargetSnapshot;
			ServerWorld cachedWorld = this.schedulerPreflightWorld;
			long cachedTick = this.schedulerPreflightTick;
			long cachedTargetRevision = this.schedulerPreflightTargetRevision;
			long cachedEvidenceRevision = this.schedulerPreflightEvidenceRevision;
			clearSchedulerPreflight();

			if (cached == null || !(this.mob.getWorld() instanceof ServerWorld world)
					|| world != cachedWorld || world.getTime() != cachedTick
					|| this.mob.getTraversalTargetRevision() != cachedTargetRevision
					|| this.mob.getTraversalEvidenceRevision() != cachedEvidenceRevision) {
				return currentObjective(true);
			}

			CrossedObjectiveProviders.TargetSnapshot upgraded =
					CrossedObjectiveProviders.TargetSnapshot.capture(this.mob, true);
			if (cachedSnapshot == null || upgraded.target() != cachedSnapshot.target()
					|| cached.target() != null && (upgraded.target() != cached.target()
							|| !cached.position().equals(cached.target().getBlockPos()))) {
				return currentObjective(true);
			}
			this.targetSnapshot = upgraded;
			return cached;
		}

		private void clearSchedulerPreflight() {
			this.schedulerPreflightObjective = null;
			this.schedulerPreflightTargetSnapshot = null;
			this.schedulerPreflightWorld = null;
			this.schedulerPreflightTick = Long.MIN_VALUE;
				this.schedulerPreflightTargetRevision = Long.MIN_VALUE;
			this.schedulerPreflightEvidenceRevision = Long.MIN_VALUE;
		}

		private void rememberGuidanceRawObjective(TraversalObjective raw, ServerWorld world) {
			this.guidanceRawObjective = raw;
			this.guidanceRawObjectiveResolved = true;
			this.guidanceRawWorld = world;
			this.guidanceRawTick = world.getTime();
			this.guidanceRawTargetRevision = this.mob.getTraversalTargetRevision();
			this.guidanceRawEvidenceRevision = this.mob.getTraversalEvidenceRevision();
		}

		private void clearGuidanceRawObjective() {
			this.guidanceRawObjective = null;
			this.guidanceRawObjectiveResolved = false;
			this.guidanceRawWorld = null;
			this.guidanceRawTick = Long.MIN_VALUE;
			this.guidanceRawTargetRevision = Long.MIN_VALUE;
			this.guidanceRawEvidenceRevision = Long.MIN_VALUE;
		}

		private boolean isSafe(Path path) {
		boolean namedPursuit = path != null && path.reachesTarget()
				&& this.mob.getArchetype() == CrossedArchetype.NAMED_CREW
				&& this.objective != null && this.objective.kind() == TraversalObjective.Kind.PURSUIT
				&& this.objective.target() instanceof PlayerEntity player
				&& this.mob.getTarget() == player && this.mob.isValidLiveTarget(player);
		boolean steered = this.pursuitSteering.certifies(path);
		int maximumDrop = this.mob.getMaximumPlannedDrop();
		boolean immediate = steered
				? CrossedNavigationHelper.isTerrainSafePathFromCertifiedNode(
						this.mob, path, maximumDrop, false, namedPursuit)
				: namedPursuit
				? CrossedNavigationHelper.isImmediateTerrainSafeNamedPursuitPath(this.mob, path, maximumDrop)
				: CrossedNavigationHelper.isImmediateTerrainSafePath(this.mob, path, maximumDrop);
		if (path == null || !immediate) {
			if (path == this.certifiedSafePath) { clearPathSafetyCertification(); }
			return false;
		}
		long evidenceRevision = this.mob.getTraversalEvidenceRevision();
		long targetRevision = this.mob.getTraversalTargetRevision();
		if (path == this.certifiedSafePath && this.objective != null
				&& this.objective.sameDestination(this.certifiedSafeObjective)
				&& evidenceRevision == this.certifiedEvidenceRevision
				&& targetRevision == this.certifiedTargetRevision) {
			return true;
		}
		this.fullSafetyScanCount++;
		boolean safe = steered
				? CrossedNavigationHelper.isTerrainSafePathFromCertifiedNode(
						this.mob, path, maximumDrop, true, namedPursuit)
				: namedPursuit
				? CrossedNavigationHelper.isEntireTerrainSafeNamedPursuitPath(this.mob, path, maximumDrop)
				: CrossedNavigationHelper.isEntireTerrainSafePath(this.mob, path, maximumDrop);
		if (safe) {
			this.certifiedSafePath = path;
			this.certifiedSafeObjective = this.objective;
			this.certifiedEvidenceRevision = evidenceRevision;
			this.certifiedTargetRevision = targetRevision;
		}
		return safe;
	}

	private void clearPathSafetyCertification() {
		this.certifiedSafePath = null;
		this.certifiedSafeObjective = null;
		this.certifiedEvidenceRevision = Long.MIN_VALUE;
		this.certifiedTargetRevision = Long.MIN_VALUE;
	}

	private boolean isComplete(Path path, TraversalObjective destination) {
		if (path == null || path.getEnd() == null || !path.reachesTarget() || !isSafe(path)) {
			return false;
		}
		return isCompleteAfterSafetyCheck(path, destination);
	}

	private boolean isCompleteAfterSafetyCheck(Path path, TraversalObjective destination) {
		if (path == null || path.getEnd() == null || !path.reachesTarget()) {
			return false;
		}
		return destination.target() != null
				? CrossedNavigationHelper.isTraversalEndpointUsableAfterSafetyCheck(this.mob, path, destination.target())
				: path.getEnd().getBlockPos().equals(destination.position());
	}

	private boolean isArrived(TraversalObjective destination) {
		if (destination == this.arrivalCheckObjective) {
			return this.arrivalCheckResult;
		}
		boolean result;
		if (destination.target() != null) {
			result = CrossedNavigationHelper.isReadyForMelee(this.mob, destination.target());
		} else {
			// Coordinate arrival also requires a clear, body-sized approach, not distance through a wall.
			Vec3d end = Vec3d.ofBottomCenter(destination.position());
			result = this.mob.getPos().squaredDistanceTo(end) <= destination.arrivalDistanceSquared()
					&& CrossedNavigationHelper.isValidGroundPos(this.mob.getWorld(), destination.position())
					&& CrossedNavigationHelper.hasBodySizedCoordinateApproach(this.mob, end);
		}
		this.arrivalCheckObjective = destination;
		this.arrivalCheckResult = result;
		return result;
	}

	private boolean isUsefulPartial(Path path, TraversalObjective destination) {
		if (path == null || path.getEnd() == null || path.isFinished() || !isSafe(path)) {
			return false;
		}
			if (!path.reachesTarget() && rejectsCenteredDistantBuiltStepDescent(path, destination)) {
				return false;
			}
		// A lower-only partial must not pull a climber off a fresh physical
		// perch. The same rule applies after a separately owned upper spur has
		// actually landed: its endpoint/support and landing tick outlive the
		// short Goal-owned Path, but only for this same nearby live player.
		// Reject strictly down-first incomplete suffixes whose terminal and
		// every remaining node stay at/below the current height. A complete
		// route, a level-first route, or any suffix with real upward progress
		// keeps normal vanilla precedence.
		if (!path.reachesTarget()
				&& this.mob.getArchetype() == CrossedArchetype.NAMED_CREW
				&& destination != null && destination.kind() == TraversalObjective.Kind.PURSUIT
				&& destination.target() instanceof PlayerEntity player
				&& this.mob.getTarget() == player && this.mob.isValidLiveTarget(player)
				&& this.mob.isOnGround() && !this.mob.isInFluid()
				&& this.mob.getWorld() instanceof ServerWorld world) {
			BlockPos actor = this.mob.getBlockPos();
			BlockPos terminal = path.getEnd().getBlockPos();
			int firstRemainingY = firstRemainingPathNodeY(path, actor);
			int maxRemainingY = highestRemainingPathNodeY(path);
			boolean abandonsBuiltStep = this.recentlyGainedStand != null
					&& sameRetainedPillarObjective(this.recentlyGainedObjective, destination)
					&& world.isChunkLoaded(new ChunkPos(this.recentlyGainedStand.down()).toLong())
					&& world.getBlockState(this.recentlyGainedStand.down()).isOf(Blocks.COBBLESTONE)
					&& lowerPartialAbandonsFreshAscent(this.recentlyGainedStand, actor,
							destination.position(), terminal, maxRemainingY,
							this.recentlyGainedAt, this.mob.getWorld().getTime());
			boolean abandonsOwnedUpperSpur = hasFreshOwnedPostStepSpurLanding(world, destination,
					this.mob.getWorld().getTime())
					&& lowerPartialAbandonsFreshUpperSpur(this.postStepSpurLandedStand, actor,
							destination.position(), terminal, firstRemainingY, maxRemainingY,
							this.postStepSpurLandedAt, this.mob.getWorld().getTime());
			if (abandonsBuiltStep || abandonsOwnedUpperSpur) {
				BlockPos gained = abandonsOwnedUpperSpur
						? this.postStepSpurLandedStand : this.recentlyGainedStand;
				long gainedAt = abandonsOwnedUpperSpur
						? this.postStepSpurLandedAt : this.recentlyGainedAt;
				if (groundPursuitDebugEnabled(destination)) {
					CrossedNomad.LOGGER.info(
							"[GroundPursuitDebug] event=REJECT_DESCENT_FROM_NEW_STEP tick={} mob={} gained={} gainedAt={} actor={} firstY={} maxY={} pathEnd={} target={}",
							this.mob.getWorld().getTime(), this.mob.getId(), gained, gainedAt,
							actor, firstRemainingY, maxRemainingY, terminal, destination.position());
				}
				return false;
			}
		}
		// Vanilla can return a one-node non-reaching path whose endpoint is the
		// actor's CURRENT block. Its node center may be >0.5 away from the actor,
		// making the old distance-only predicate claim useful progress forever.
		// Re-adopting it on every fresh probe prevents the two-failure escalation
		// gate and can strand an otherwise capable bridge builder indefinitely.
		if (!partialHasDisplacedEndpoint(this.mob.getBlockPos(), path.getEnd().getBlockPos())) {
			return false;
		}
		if (isExhaustedPartialEnd(this.exhaustedPartialEnds, path.getEnd().getBlockPos())) {
			return false;
		}
		Vec3d end = Vec3d.ofBottomCenter(path.getEnd().getBlockPos());
		Vec3d goal = Vec3d.ofBottomCenter(destination.position());
		return end.squaredDistanceTo(this.mob.getPos()) > 0.25D
				&& end.squaredDistanceTo(goal) + 1.0D < this.mob.getPos().squaredDistanceTo(goal);
	}

	/**
	 * A lower suffix is evidence only after full terrain certification and
	 * repeated physical stagnation near its actual terminal. Keep the original
	 * complete/live-complete and exact-task precedence even for long suffixes.
	 */
	private boolean observeExhaustedFrontier(Path fresh, TraversalObjective next,
			boolean complete, boolean liveComplete, long now) {
		if (complete || liveComplete || this.arrived || this.pendingAction != null
				|| fresh == null || fresh.getEnd() == null || fresh.reachesTarget()
				|| !isSafe(fresh) || this.mob.getArchetype() != CrossedArchetype.NAMED_CREW
				|| next == null || next.kind() != TraversalObjective.Kind.PURSUIT
				|| !(next.target() instanceof PlayerEntity frontierPlayer)
				|| this.mob.getTarget() != frontierPlayer || !this.mob.isValidLiveTarget(frontierPlayer)
				|| !this.mob.isOnGround() || this.mob.isInFluid() || this.mob.hasVehicle()) {
			this.exhaustedFrontierWatch.clear();
			return false;
		}
		return this.exhaustedFrontierWatch.observeCertifiedSuffix(frontierPlayer.getUuid(),
				this.mob.getPos(), frontierPlayer.getPos(), fresh.getEnd().getBlockPos(),
				fresh.getLength() - Math.max(0, fresh.getCurrentNodeIndex()),
				highestRemainingPathNodeY(fresh), now);
	}

	/** Real maximum of the complete remaining suffix; length is not height. */
	private static int highestRemainingPathNodeY(Path path) {
		if (path == null) { return Integer.MIN_VALUE; }
		int index = Math.max(0, path.getCurrentNodeIndex());
		int highest = Integer.MIN_VALUE;
		for (int i = index; i < path.getLength(); i++) {
			highest = Math.max(highest, path.getNode(i).y);
		}
		return highest;
	}

	/** First actual movement node after vanilla's root/current actor cell. */
	private static int firstRemainingPathNodeY(Path path, BlockPos actor) {
		if (path == null || actor == null) { return Integer.MAX_VALUE; }
		for (int i = Math.max(0, path.getCurrentNodeIndex()); i < path.getLength(); i++) {
			var node = path.getNode(i);
			if (!node.getBlockPos().equals(actor)) { return node.y; }
		}
		return Integer.MAX_VALUE;
	}

	static boolean partialHasDisplacedEndpoint(BlockPos current, BlockPos terminal) {
		return current != null && terminal != null && !terminal.equals(current);
	}

	/** Records the adopted partial's endpoint once a fresh probe fails after reaching it. */
	private void noteExhaustedPartialEnd(BlockPos actor) {
		if (this.adoptedPartialEnd == null || !nearPartialEnd(actor, this.adoptedPartialEnd)) {
			return;
		}
		if (this.exhaustedPartialEnds.size() >= MAX_EXHAUSTED_PARTIAL_ENDS) {
			this.exhaustedPartialEnds.clear();
		}
		this.exhaustedPartialEnds.add(this.adoptedPartialEnd);
		this.adoptedPartialEnd = null;
	}

	private void clearExhaustedPartialEnds() {
		this.adoptedPartialEnd = null;
		this.exhaustedPartialEnds.clear();
	}

	static boolean isExhaustedPartialEnd(Set<BlockPos> exhausted, BlockPos terminal) {
		if (terminal == null) { return false; }
		for (BlockPos end : exhausted) {
			if (nearPartialEnd(terminal, end)) { return true; }
		}
		return false;
	}

	/** Vanilla stops within a block of its final node; treat that cell's neighbours as the same end. */
	static boolean nearPartialEnd(BlockPos pos, BlockPos end) {
		return pos != null && end != null
				&& Math.abs(pos.getX() - end.getX()) <= 1
				&& Math.abs(pos.getZ() - end.getZ()) <= 1
				&& Math.abs(pos.getY() - end.getY()) <= 1;
	}

	/**
	 * V2 keeps sole MOVE ownership while preserving the legacy ranged spacing contract.
	 * Ordinary ranged actors hold a valid firing position instead of walking into melee;
	 * dedicated ranged crew additionally perform a bounded retreat/reposition.
	 */
	private boolean handleRangedMovement(TraversalObjective destination, long now,
			CrossedObjectiveProviders.TargetSnapshot targetSnapshot) {
		LivingEntity target = destination.target();
		if (target == null || !this.mob.canUseRangedAttack()) {
			if (this.ownedRangedReposition) { stopOwnedPath(); }
			this.nextRangedRepositionAt = 0L;
			return false;
		}

		double distanceSquared = this.mob.squaredDistanceTo(target);
		boolean dedicated = this.mob.isDedicatedRangedRole();
		boolean visible = targetSnapshot != null && targetSnapshot.matches(target) && targetSnapshot.rangedVisibilityKnown()
				? targetSnapshot.rangedVisible()
				: this.mob.canShootRangedTarget(target);
		boolean shouldReposition = dedicated && !(visible && isBowAsideDue(target))
				&& now >= this.rangedRepositionBlockedUntil
				&& !this.mob.hasChaoticOrBrokenCohesion()
				&& isCloseEnoughToRangedLeader()
				&& (distanceSquared <= RANGED_REPOSITION_DISTANCE_SQUARED
						|| distanceSquared <= RANGED_BLOCKED_REPOSITION_DISTANCE_SQUARED && !visible);

		if (shouldReposition) {
			cancelTerrainTask("ranged-reposition");
			Path live = this.mob.getNavigation().getCurrentPath();
			if (this.ownedRangedReposition && live != null && !live.isFinished() && isSafe(live)
					&& now < this.nextRangedRepositionAt) {
				this.failedRangedRepositions = 0;
				resetEscalationEvidence();
				return true;
			}
				stopOwnedPath();
				if (now < this.nextRangedRepositionAt || now < this.probeDeniedUntil
						|| !(this.mob.getWorld() instanceof ServerWorld world)) {
					return true;
				}
				if (!acquireProbe(world, now, 1, false)) {
					long retryAt = probeRetryAt(now, this.mob.getId());
					this.probeDeniedUntil = retryAt;
					this.nextRangedRepositionAt = Math.max(this.nextRangedRepositionAt, retryAt);
					return true;
				}

			Vec3d away = this.mob.getPos().subtract(target.getPos());
			if (away.horizontalLengthSquared() < 0.01D) {
				this.nextRangedRepositionAt = now + RANGED_REPOSITION_RECHECK_TICKS;
				return recordRangedRepositionFailure(now);
			}
			Vec3d direction = new Vec3d(away.x, 0.0D, away.z).normalize();
			if (distanceSquared > RANGED_REPOSITION_DISTANCE_SQUARED && !visible) {
				double side = this.mob.getRandom().nextBoolean() ? 1.0D : -1.0D;
				Vec3d lateral = new Vec3d(-direction.z * side, 0.0D, direction.x * side);
				direction = lateral.add(direction.multiply(0.35D)).normalize();
			}

			Vec3d destinationPoint = this.mob.getPos().add(direction.multiply(RANGED_REPOSITION_DISTANCE));
			BlockPos rawDestination = BlockPos.ofFloored(destinationPoint.x, this.mob.getY(), destinationPoint.z);
			BlockPos retreat = CrossedNavigationHelper.findNearestLoadedGroundPos(world, rawDestination, 3, 4).orElse(null);
			Path retreatPath = retreat == null ? null : CrossedNaturalPathProbe.findFreshPathTo(this.mob, retreat, 0);
			if (retreatPath != null && retreatPath.reachesTarget() && isSafe(retreatPath)
					&& this.mob.getNavigation().startMovingAlong(retreatPath, RANGED_REPOSITION_SPEED)) {
				rememberOwnedPath(0, false);
				this.ownedRangedReposition = true;
				this.failedRangedRepositions = 0;
			} else if (!recordRangedRepositionFailure(now)) {
				this.nextRangedRepositionAt = now + RANGED_REPOSITION_RECHECK_TICKS + this.mob.getRandom().nextInt(15);
				return false;
			}
			this.nextRangedRepositionAt = now + RANGED_REPOSITION_RECHECK_TICKS + this.mob.getRandom().nextInt(15);
			resetEscalationEvidence();
			return true;
		}

		if (this.mob.shouldUseRangedAttack(target, visible)) {
			if (dedicated && comesCloser(distanceSquared, now)) { return false; }
			if (moveToClearFireLane(target, now)) { return true; }
			cancelTerrainTask("ranged-attack-ready");
			stopOwnedPath();
			this.nextRangedRepositionAt = 0L;
			resetEscalationEvidence();
			return true;
		}

		this.rangedInRangeSince = -1L;
		if (this.ownedRangedReposition) { stopOwnedPath(); }
		this.nextRangedRepositionAt = 0L;
		return false;
	}

	/**
	 * Whoever only shoots comes a few steps further than their shots reach. At the very edge the next step back of the target
	 * broke off every one. Not for long: whom they cannot get nearer to, they shoot at from where they are.
	 */
	private boolean comesCloser(double distanceSquared, long now) {
		if (this.rangedInRangeSince < 0L) { this.rangedInRangeSince = now; }
		if (distanceSquared <= RANGED_STAND_DISTANCE_SQUARED) { this.rangedInRangeSince = 0L; }
		return now - this.rangedInRangeSince < RANGED_COME_CLOSER_TICKS;
	}

	/** A teammate has been in the way for a moment: a few steps around the target instead of waiting for them to go. */
	private boolean moveToClearFireLane(LivingEntity target, long now) {
		// Not for food: every step nearer to an animal out of reach would start their patience with it again.
		if (Crossed.isAnimalTarget(target) || this.mob.getHeldFireTicks(target) < FIRE_LANE_PATIENCE_TICKS || !(this.mob.getWorld() instanceof ServerWorld world)) { return false; }
		Path live = this.mob.getNavigation().getCurrentPath();
		if (this.ownedRangedReposition && live != null && !live.isFinished() && isSafe(live)) {
			resetEscalationEvidence();
			return true;
		}
		if (now < this.nextFireLaneSearchAt || now < this.probeDeniedUntil) { return false; }
		this.nextFireLaneSearchAt = now + RANGED_REPOSITION_RECHECK_TICKS + this.mob.getRandom().nextInt(15);
		int near = CrossedFireLane.closeInTo(this.mob);
		boolean mayCloseIn = this.mob.getHeldFireTicks(target) >= FIRE_LANE_CLOSE_IN_TICKS && this.mob.squaredDistanceTo(target) > (near + 1.0D) * (near + 1.0D);
		boolean bowAsideDue = isBowAsideDue(target);
		BlockPos stand = (mayCloseIn || bowAsideDue) && this.fireLaneStandOutOfReach ? null : CrossedFireLane.findClearStand(this.mob, target).orElse(null);
		this.fireLaneStandOutOfReach = false;
		if (stand != null) { return walkForFireLane(world, stand, 0, now); }
		if (bowAsideDue) {
			// Whoever is shut in stays with the bow.
			if (fireLanePath(world, target.getBlockPos(), 2, now) != null) { this.mob.putTheBowAside(BOW_ASIDE_TICKS); }
			return false;
		}
		// Nowhere to shoot from, or no way there: go in with the others rather than stand and aim. On foot only, nothing is built or broken for it.
		return mayCloseIn && walkForFireLane(world, target.getBlockPos(), near, now);
	}

	/** They only shoot, are close by, and have had nothing to shoot at for a long time, however much they moved about. */
	private boolean isBowAsideDue(LivingEntity target) {
		return this.mob.isDedicatedRangedRole() && this.mob.squaredDistanceTo(target) <= BOW_ASIDE_WITHIN_SQUARED
				&& this.mob.getHeldFireTicks(target) >= (CrossedFireLane.isAtArmsLength(this.mob, target) ? FIRE_LANE_CLOSE_IN_TICKS : BOW_ASIDE_AFTER_TICKS);
	}

	/** A way there on foot. Whether every step of it is safe is asked by whoever walks it. */
	private Path fireLanePath(ServerWorld world, BlockPos to, int near, long now) {
		if (!acquireProbe(world, now, 1, false)) {
			this.probeDeniedUntil = probeRetryAt(now, this.mob.getId());
			this.nextFireLaneSearchAt = this.probeDeniedUntil;
			return null;
		}
		Path path = CrossedNaturalPathProbe.findFreshPathTo(this.mob, to, near);
		if (path == null || !path.reachesTarget() || path.getLength() > MAX_FIRE_LANE_STEPS) {
			// One search a tick is all anybody gets, so the other way is tried at the next look.
			this.fireLaneStandOutOfReach = near == 0;
			return null;
		}
		return path;
	}

	private boolean walkForFireLane(ServerWorld world, BlockPos to, int near, long now) {
		Path path = fireLanePath(world, to, near, now);
		if (path == null) { return false; }
		if (!isSafe(path)) {
			this.fireLaneStandOutOfReach = near == 0;
			return false;
		}
		cancelTerrainTask("fire-lane");
		if (!this.mob.getNavigation().startMovingAlong(path, RANGED_REPOSITION_SPEED)) { return false; }
		rememberOwnedPath(near, false);
		this.ownedRangedReposition = true;
		resetEscalationEvidence();
		return true;
	}

	private boolean isCloseEnoughToRangedLeader() {
		Crossed leader = this.mob.getCrewLeader();
		return leader == null || this.mob.squaredDistanceTo(leader) <= RANGED_MAX_LEADER_DISTANCE_SQUARED;
	}

	private boolean recordRangedRepositionFailure(long now) {
		this.failedRangedRepositions++;
		if (this.failedRangedRepositions < MAX_FAILED_RANGED_REPOSITIONS) {
			return true;
		}
		this.failedRangedRepositions = 0;
		this.rangedRepositionBlockedUntil = now + FAILED_RANGED_REPOSITION_COOLDOWN_TICKS;
		return false;
	}

	private boolean observeProgress(long now, Path live) {
		Vec3d pos = this.mob.getPos();
		if (this.objective != null
				&& this.objective.kind() == TraversalObjective.Kind.PURSUIT
				&& this.objective.target() instanceof PlayerEntity frontierPlayer
				&& this.mob.getTarget() == frontierPlayer
				&& this.mob.isValidLiveTarget(frontierPlayer)
				&& this.pendingAction == null && !this.mob.isInFluid() && !this.mob.hasVehicle()) {
			this.exhaustedFrontierWatch.observePhysicalTick(frontierPlayer.getUuid(), pos,
					frontierPlayer.getPos(), this.mob.isOnGround(), now);
		} else {
			this.exhaustedFrontierWatch.clear();
		}
		Vec3d direction = live != null && !live.isFinished()
				? Vec3d.ofBottomCenter(live.getCurrentNodePos()).subtract(pos)
				: Vec3d.ofBottomCenter(this.objective.position()).subtract(pos);
		Vec3d delta = this.progressPosition == null ? Vec3d.ZERO : pos.subtract(this.progressPosition);
			boolean progressed = delta.horizontalLengthSquared() >= 0.04D
				&& delta.x * direction.x + delta.z * direction.z > 0.0D;
			boolean verticalPartialStalled = this.objective != null
					&& this.objective.kind() == TraversalObjective.Kind.PURSUIT
					&& this.pendingAction == null
					&& this.objective.target() instanceof PlayerEntity player
					&& this.mob.getTarget() == player
					&& (this.elevatedPartialStallWatch.suppressesHorizontalProgress(
							player.getUuid(), pos, player.getPos(), this.mob.isOnGround(), now)
						|| this.exhaustedFrontierWatch.suppressesHorizontalProgress(
							player.getUuid(), pos, player.getPos(), this.mob.isOnGround(), now));
		if (progressed || this.progressPosition == null) {
			this.progressPosition = pos;
		}
		// Stepping onto the support that exact construction just created is that construction's
		// continuation, not natural progress. Vanilla marks the path finished within reach of its
		// last node while the actor is still settling, so key this on the route's endpoint, and
		// only while the actor is still beside or on that support.
		boolean continuationWalk = this.followingConstructionContinuation
				&& isConstructionContinuation(live, this.constructionContinuationStand)
				&& nearPartialEnd(this.mob.getBlockPos(), this.constructionContinuationStand);
		if (!continuationWalk) {
				this.escalation.observeProgress(now, this.mob.horizontalCollision,
						progressed && !verticalPartialStalled);
		}
		return progressed;
	}

	static boolean isConstructionContinuation(Path path, BlockPos continuationStand) {
		return continuationStand != null && path != null && path.getEnd() != null
				&& path.getEnd().getBlockPos().equals(continuationStand);
	}

	/** A nearby elevated player does not justify immediately stepping down from a newly built perch. */
	static boolean lowerPartialAbandonsFreshAscent(BlockPos gained, BlockPos actor,
			BlockPos target, BlockPos terminal, int maxRemainingNodeY, long builtAt, long now) {
		return gained != null && actor != null && target != null && terminal != null
				&& builtAt != Long.MIN_VALUE && now >= builtAt
				&& now - builtAt <= COMPLETED_STEP_CONTINUATION_TICKS
				&& actor.getY() == gained.getY() && target.getY() >= gained.getY() + 3
				&& horizontalDistanceSquared(gained, actor) <= 2.0D
				&& horizontalDistanceSquared(gained, target) <= 100.0D
				&& terminal.getY() < actor.getY()
				&& maxRemainingNodeY <= actor.getY();
	}

	/** An owned upper-spur landing rejects only a genuinely down-first suffix with no higher node. */
	static boolean lowerPartialAbandonsFreshUpperSpur(BlockPos gained, BlockPos actor,
			BlockPos target, BlockPos terminal, int firstRemainingNodeY,
			int maxRemainingNodeY, long landedAt, long now) {
		return gained != null && actor != null && target != null && terminal != null
				&& landedAt != Long.MIN_VALUE && now >= landedAt
				&& now - landedAt <= COMPLETED_STEP_CONTINUATION_TICKS
				&& actor.getY() == gained.getY() && target.getY() >= gained.getY() + 3
				&& horizontalDistanceSquared(gained, actor) <= 2.0D
				&& horizontalDistanceSquared(gained, target) <= 100.0D
				&& firstRemainingNodeY < actor.getY()
				&& terminal.getY() <= actor.getY()
				&& maxRemainingNodeY <= actor.getY();
	}

	/** A placed uphill step is real progress only while its player remains above that local crown. */
	static boolean completedStepStillUseful(BlockPos stand, BlockPos actor, BlockPos player,
			long builtAt, long now) {
		return stand != null && actor != null && player != null
				&& builtAt != Long.MIN_VALUE && now >= builtAt
				&& now - builtAt <= COMPLETED_STEP_CONTINUATION_TICKS
				&& (actor.getY() < stand.getY()
						|| actor.getY() == stand.getY() && !actor.equals(stand)
								&& horizontalDistanceSquared(actor, stand) <= 2.0D)
				&& player.getY() >= stand.getY() + 2
				&& horizontalDistanceSquared(actor, stand) <= 36.0D
				&& horizontalDistanceSquared(player, stand) <= 100.0D;
	}

	/**
	 * A distant elevated runner can still justify walking onto an already paid-for
	 * adjacent step. The target's range says nothing about this one-block route.
	 * Unlike a new construction claim, a step can face away from the target to
	 * ascend a wall. Never recover it from below the original source or after
	 * leaving the adjacent source/stand cells.
	 */
	static boolean distantCompletedStepStillUseful(BlockPos source, BlockPos stand, BlockPos actor,
			BlockPos planned, BlockPos player, long builtAt, long now) {
		if (source == null || stand == null || actor == null || planned == null || player == null
				|| stand.getY() != source.getY() + 1
				|| horizontalDistanceSquared(source, stand) != 1.0D
				|| builtAt == Long.MIN_VALUE || now < builtAt
				|| now - builtAt > COMPLETED_STEP_CONTINUATION_TICKS
				|| actor.getY() != source.getY() && actor.getY() != stand.getY()
				|| actor.equals(stand)
				|| horizontalDistanceSquared(source, actor) > 2.0D
				|| horizontalDistanceSquared(stand, actor) > 2.0D
				|| planned.getY() < stand.getY() + 2 || player.getY() < stand.getY() + 2
				|| horizontalDistanceSquared(planned, player) > RETAINED_NAMED_PILLAR_TARGET_DRIFT_SQUARED
				|| Math.abs(planned.getY() - player.getY()) > 2) {
			return false;
		}
		long px = (long) planned.getX() - source.getX(), pz = (long) planned.getZ() - source.getZ();
		long cx = (long) player.getX() - source.getX(), cz = (long) player.getZ() - source.getZ();
		return (double) px * cx + (double) pz * cz > 0.0D;
	}

	private boolean completedStepTargetValid(TraversalObjective next, long now) {
		if (this.mob.getArchetype() != CrossedArchetype.NAMED_CREW
				|| next == null || next.kind() != TraversalObjective.Kind.PURSUIT
				|| !(next.target() instanceof PlayerEntity player)
				|| !this.mob.isValidLiveTarget(player) || this.mob.getTarget() != player
				|| !player.getBlockPos().equals(next.position())
				|| !sameRetainedPillarObjective(this.constructionContinuationObjective, next)
				|| horizontalDistanceSquared(this.constructionContinuationObjective.position(), next.position()) > 49.0D
				|| Math.abs(this.constructionContinuationObjective.position().getY() - next.position().getY()) > 2
				|| this.constructionContinuationStand == null
				|| !(this.mob.getWorld() instanceof ServerWorld world)
				|| !world.isChunkLoaded(new ChunkPos(this.constructionContinuationStand.down()).toLong())
				|| !world.getBlockState(this.constructionContinuationStand.down()).isOf(Blocks.COBBLESTONE)) {
			return false;
		}
		BlockPos actor = this.mob.getBlockPos();
		// A jumping mob can be a cell higher before its feet land on the new
		// support. Avoid dropping the owned path in the middle of that jump.
		if (!this.mob.isOnGround() && actor.getY() >= this.constructionContinuationStand.getY()) {
			actor = new BlockPos(actor.getX(), this.constructionContinuationStand.getY() - 1, actor.getZ());
		}
		return completedStepStillUseful(this.constructionContinuationStand, actor, next.position(),
				this.constructionContinuationBuiltAt, now)
				|| distantCompletedStepStillUseful(this.constructionContinuationSource,
						this.constructionContinuationStand, actor, this.constructionContinuationObjective.position(),
						next.position(), this.constructionContinuationBuiltAt, now)
						&& world.isChunkLoaded(new ChunkPos(this.constructionContinuationSource.down()).toLong())
						&& isSafeParkourStand(world, this.constructionContinuationSource);
	}

	/** Follow the already-built ascent with the same safe, owned vanilla path contract. */
	private boolean canContinueCompletedStepWalk(TraversalObjective next, long now) {
		if (!this.followingConstructionContinuation || this.constructionContinuationBuiltAt == Long.MIN_VALUE
				|| this.pendingAction != null || !completedStepTargetValid(next, now)
				|| this.mob.isOnGround()
						&& this.mob.getBlockPos().equals(this.constructionContinuationStand)
				|| this.ownedPath == null || this.ownedTaskApproach || this.ownedRangedReposition
				|| !(this.mob.getNavigation() instanceof CrossedNavigationRequest request)
				|| request.crossedNomad$getRequestRevision() != this.ownedRequest) {
			return false;
		}
		Path live = this.mob.getNavigation().getCurrentPath();
		return hasInstalledSafeStepPath(live, this.constructionContinuationStand);
	}

	/** Vanilla may keep an equalsPath-equivalent but stale player-directed path. */
	private boolean hasInstalledSafeStepPath(Path path, BlockPos stand) {
		return path != null && stand != null && !path.isFinished() && path.reachesTarget()
				&& stand.equals(path.getTarget())
				&& isConstructionContinuation(path, stand) && isSafe(path)
				&& completedStepRoutePreservesLocalHeight(path);
	}

	private boolean completedStepRoutePreservesLocalHeight(Path path) {
		if (this.constructionContinuationSource == null || this.constructionContinuationObjective == null
				|| this.constructionContinuationStand == null
				|| horizontalDistanceSquared(this.constructionContinuationStand,
						this.constructionContinuationObjective.position()) <= 100.0D) { return true; }
		for (int i = path.getCurrentNodeIndex(); i < path.getLength(); i++) {
			BlockPos node = path.getNode(i).getBlockPos();
			if (node.getY() < this.constructionContinuationSource.getY()
					|| horizontalDistanceSquared(node, this.constructionContinuationSource) > 2.0D) { return false; }
		}
		return true;
	}

	/**
	 * Physically supported post-step route, independent from the player's unreachable
	 * partial. The goal remains the sole MOVE issuer; this retains the exact owned
	 * live Path/revision only while its world geometry and same-target lease hold.
	 */
	private boolean eligibleCompletedStairApproach(TraversalObjective next) {
		return this.mob.getArchetype() == CrossedArchetype.NAMED_CREW
				&& next != null
				&& next.kind() == TraversalObjective.Kind.PURSUIT
				&& next.target() instanceof PlayerEntity player && this.mob.getTarget() == player
				&& this.mob.isValidLiveTarget(player) && player.getBlockPos().equals(next.position())
				&& player.isOnGround() && !this.mob.isInFluid() && !this.mob.hasVehicle()
				&& this.pendingAction == null && !this.plannedRouteReserved
				&& !this.parkourReplay.isActive() && !this.parkourRoute.isActive()
				&& !this.movementKit.isActive() && this.v3Route == null
				&& next.position().getY() >= this.mob.getBlockY();
	}

	private boolean completedStairSupportLive(ServerWorld world, CrossedTerrainCoordinator.CompletedStairTop top) {
		return world.isChunkLoaded(new ChunkPos(top.support()).toLong())
				&& world.getBlockState(top.support()).isOf(Blocks.COBBLESTONE)
				&& world.isChunkLoaded(new ChunkPos(top.stand()).toLong())
				&& isSafeParkourStand(world, top.stand());
	}

	private boolean canRetainCompletedStairApproach(TraversalObjective next, long now) {
		CompletedStairApproach w = this.completedStairApproach;
		if (w == null || !eligibleCompletedStairApproach(next)
				|| !sameRetainedPillarObjective(w.objective(), next)
				|| next.position().getY() != w.top().stand().getY()
				|| now > w.expiresAt() || now - w.proofAt() > 24L
				|| horizontalDistanceSquared(w.proofTarget(), next.position()) > 49.0D
				|| !(this.mob.getWorld() instanceof ServerWorld world)
				|| !completedStairSupportLive(world, w.top())
				|| !blockedCadenceRegionLoaded(world, w.proofMin(), w.proofMax())
				|| ParkourTerrainRevision.revision(world, w.proofMin(), w.proofMax()) != w.proofRevision()
				|| this.ownedPath != w.path() || this.ownedRequest != w.request()
				|| !(this.mob.getNavigation() instanceof CrossedNavigationRequest request)
				|| request.crossedNomad$getRequestRevision() != w.request()
				|| this.mob.getNavigation().getCurrentPath() != w.path()
				|| w.path().isFinished() || !w.path().reachesTarget()
				|| w.path().getEnd() == null || !w.path().getEnd().getBlockPos().equals(w.top().stand())
				|| !isSafe(w.path())
				|| !CrossedNavigationHelper.isImmediateTerrainSafePath(this.mob, w.path(),
						this.mob.getMaximumPlannedDrop())) { return false; }
		// Never keep an obsolete approach after physical arrival.
		if (this.mob.isOnGround() && this.mob.getBlockPos().equals(w.top().stand())) { return false; }
		if (this.mob.getPos().squaredDistanceTo(w.progressPos()) >= .0225D) {
			this.completedStairApproach = new CompletedStairApproach(w.top(), w.objective(), w.path(), w.request(),
					w.expiresAt(), w.proofAt(), w.proofTarget(), w.proofMin(), w.proofMax(), w.proofRevision(),
					now, this.mob.getPos());
			return true;
		}
		return now - w.progressAt() <= 18L;
	}

	private void retireCompletedStairApproach() {
		CompletedStairApproach w = this.completedStairApproach;
		this.completedStairApproach = null;
		if (w != null && this.ownedPath == w.path() && this.ownedRequest == w.request()
				&& this.mob.getNavigation().getCurrentPath() == w.path()
				&& this.mob.getNavigation() instanceof CrossedNavigationRequest request
				&& request.crossedNomad$getRequestRevision() == w.request()) {
			stopOwnedPath();
		}
	}

	/** One native coordinate probe, atomically charged with the primary player
	 * probe, and a normal admitted bounded natural crown proof. No additional
	 * probe is used for retaining a still-safe owned approach. */
	private boolean tryCompletedStairApproach(ServerWorld world, TraversalObjective next, Path fresh,
			CrossedTerrainCoordinator.CompletedStairTop candidate, long now) {
		if (!eligibleCompletedStairApproach(next)) { return false; }
		CompletedStairApproach w = this.completedStairApproach;
		if (w != null && !canRetainCompletedStairApproach(next, now)) {
			retireCompletedStairApproach();
			return false;
		}
		if (w == null && (candidate == null || !this.mob.isOnGround()
				|| fresh == null || fresh.reachesTarget() || fresh.getEnd() == null
				|| highestRemainingPathNodeY(fresh) >= next.position().getY()
				|| !CrossedNavigationHelper.isEntireTerrainSafePath(this.mob, fresh, this.mob.getMaximumPlannedDrop())
				|| !completedStairSupportLive(world, candidate))) { return false; }
		if (!(this.mob.getNavigation() instanceof CrossedNavigationRequest request)) { return false; }
		Path live = this.mob.getNavigation().getCurrentPath();
		if (live != null && !live.isFinished()
				&& (live != this.ownedPath || request.crossedNomad$getRequestRevision() != this.ownedRequest)) {
			return false;
		}
		// A route hint is not a permit. Verify the current runner's real
		// reachable crown with the original global planner cap.
		var top = w == null ? candidate : w.top();
		if (!tryAcquirePlannerSlot(world, PlannerSite.FRONT_WALL)) { return w != null; }
		String snapshot = p43GameTestSnapshot(world, "FRONT_WALL", false, false, false, Set.of(),
				next.arrivalDistanceSquared(), Integer.MIN_VALUE);
		long started = this.p43GameTestTelemetryEnabled ? System.nanoTime() : 0L;
		boolean crown = CrossedTerrainPlanner.certifyCompletedStairCrown(this.mob, top.stand(),
				next.position(), next.arrivalDistanceSquared());
		p43GameTestResult(world, "FRONT_WALL", snapshot, null, false,
				this.p43GameTestTelemetryEnabled ? System.nanoTime() - started : 0L);
		if (!crown) {
			retireCompletedStairApproach();
			return false;
		}
		BlockPos target = next.position();
		BlockPos min = new BlockPos(Math.min(top.stand().getX(), target.getX()) - 1, target.getY() - 1,
				Math.min(top.stand().getZ(), target.getZ()) - 1);
		BlockPos max = new BlockPos(Math.max(top.stand().getX(), target.getX()) + 1, target.getY() + 2,
				Math.max(top.stand().getZ(), target.getZ()) + 1);
		if (!blockedCadenceRegionLoaded(world, min, max)) { retireCompletedStairApproach(); return false; }
		long revision = ParkourTerrainRevision.revision(world, min, max);
		if (w != null) {
			if (!CrossedNavigationHelper.isEntireTerrainSafePath(this.mob, w.path(), this.mob.getMaximumPlannedDrop())) {
				retireCompletedStairApproach(); return false;
			}
			this.completedStairApproach = new CompletedStairApproach(top, w.objective(), w.path(), w.request(),
					w.expiresAt(), now, target, min, max, revision, w.progressAt(), w.progressPos());
			return true;
		}
		// This call was reserved in probeCost, not a new same-tick acquisition.
		this.freshProbeCount++;
		Path approach = CrossedNaturalPathProbe.findFreshPathTo(this.mob, top.stand(), 0);
		if (approach == null || !approach.reachesTarget() || approach.isFinished()
				|| approach.getEnd() == null || !approach.getEnd().getBlockPos().equals(top.stand())
				|| !top.stand().equals(approach.getTarget())
				|| approach.getLength() < 2
				|| !approach.getNode(approach.getLength() - 2).getBlockPos().equals(top.support().up())
				|| !CrossedNavigationHelper.isEntireTerrainSafePath(this.mob, approach, this.mob.getMaximumPlannedDrop())) {
			return false;
		}
		long previousRequest = request.crossedNomad$getRequestRevision();
		if (!this.mob.getNavigation().startMovingAlong(approach, next.speed())) { return false; }
		Path issued = this.mob.getNavigation().getCurrentPath();
		if (issued == null || issued.isFinished() || !issued.reachesTarget() || issued.getEnd() == null
				|| !issued.getEnd().getBlockPos().equals(top.stand()) || !top.stand().equals(issued.getTarget())
				|| !CrossedNavigationHelper.isEntireTerrainSafePath(this.mob, issued, this.mob.getMaximumPlannedDrop())) {
			if (issued != null && request.crossedNomad$getRequestRevision() != previousRequest) {
				this.mob.getNavigation().stop();
			}
			return false;
		}
		rememberOwnedPath(0, false);
		this.completedStairApproach = new CompletedStairApproach(top, next, issued, this.ownedRequest,
				now + Math.min(240L, Math.max(40L, issued.getLength() * 8L)), now, target, min, max,
				revision, now, this.mob.getPos());
		if (groundPursuitDebugEnabled(next)) {
			CrossedNomad.LOGGER.info("[GroundPursuitDebug] event=COMPLETED_STAIR_APPROACH tick={} mob={} support={} exit={} nodes={} request={} target={} charged=true",
					now, this.mob.getId(), top.support(), top.stand(), issued.getLength(), this.ownedRequest, target);
		}
		return true;
	}

	private boolean canRetainPostStepSpur(TraversalObjective next, long now) {
		if (this.postStepSpurStand == null) { return false; }
		if (next == null || next.kind() != TraversalObjective.Kind.PURSUIT
				|| !(next.target() instanceof PlayerEntity player)
				|| this.mob.getTarget() != player || !this.mob.isValidLiveTarget(player)
				|| !player.getBlockPos().equals(next.position())
				|| !sameRetainedPillarObjective(this.postStepSpurObjective, next)
				|| horizontalDistanceSquared(this.postStepSpurObjective.position(), next.position()) > 9.0D
				|| Math.abs(this.postStepSpurObjective.position().getY() - next.position().getY()) > 1
				|| !this.mob.getWorld().getRegistryKey().equals(next.dimension())
				|| CrossedTerrainCoordinator.shouldYieldToSharedRoute(
						this.mob, next.position(), next.token())
				|| this.pendingAction != null || this.plannedRouteReserved
				|| service().isActive() || this.v3Route != null || this.parkourReplay.isActive()
				|| this.parkourRoute.isActive() || this.movementKit.isActive()
				|| this.mob.isInFluid() || this.mob.hasVehicle()
				|| now < this.postStepSpurStartedAt || now - this.postStepSpurStartedAt > 20L
				|| !(this.mob.getWorld() instanceof ServerWorld world)
				|| !world.isChunkLoaded(new ChunkPos(this.postStepSpurStand.down()).toLong())
				|| !isSafeParkourStand(world, this.postStepSpurStand)
				|| this.ownedPath == null || this.ownedTaskApproach || this.ownedRangedReposition
				|| !(this.mob.getNavigation() instanceof CrossedNavigationRequest request)) { return false; }
		// Vanilla may clear a just-finished Path and increment its request once
		// for stop(). Accept only that exact stop revision, with the same stored
		// finished Path and no replacement MOVE, so touchdown evidence is not
		// lost when completion and the Goal tick coincide.
		boolean vanillaFinishedStop = request.crossedNomad$getRequestRevision()
				== this.postStepSpurOwnedRequest + 1L
				&& this.mob.getNavigation().getCurrentPath() == null
				&& this.ownedPath == this.postStepSpurOwnedPath
				&& this.ownedRequest == this.postStepSpurOwnedRequest
				&& this.postStepSpurOwnedPath != null && this.postStepSpurOwnedPath.isFinished()
				&& this.postStepSpurOwnedPath.reachesTarget()
				&& this.postStepSpurOwnedPath.getEnd() != null
				&& this.postStepSpurOwnedPath.getEnd().getBlockPos().equals(this.postStepSpurStand);
		if (vanillaFinishedStop) {
			rememberPostStepSpurLanding(world, next, now);
			return false;
		}
		if (request.crossedNomad$getRequestRevision() != this.ownedRequest
				|| (!stillOwnsPostStepSpurRequest() && !tryRebindNativePostStepSpur())) { return false; }
		Path live = this.mob.getNavigation().getCurrentPath();
		// Vanilla may mark the exact owned Path finished on the same tick as
		// physical touchdown. Capture the supported landing before retiring its
		// short-lived route metadata.
		if (live == this.ownedPath && live != null && live.isFinished()
				&& live.reachesTarget() && live.getEnd() != null
				&& live.getEnd().getBlockPos().equals(this.postStepSpurStand)) {
			rememberPostStepSpurLanding(world, next, now);
			return false;
		}
		if (live != this.ownedPath || live == null || live.isFinished()
				|| !live.reachesTarget() || live.getEnd() == null
				|| !live.getEnd().getBlockPos().equals(this.postStepSpurStand)
				|| !isSafe(live)
				// The spur contains at most four nodes. Do not rely solely on
				// the cached safety certificate / two-node dynamic lookahead
				// when a real supporting block may have changed this tick.
				|| !CrossedNavigationHelper.isEntireTerrainSafePath(
						this.mob, live, this.mob.getMaximumPlannedDrop())) { return false; }
			rememberPostStepSpurLanding(world, next, now);
		// The original cobblestone is required while the actor is still
		// physically standing on the newly built step. It is not required
		// after reaching a separately supported upper stand.
		if (this.recentlyGainedStand != null && this.mob.isOnGround()
				&& this.mob.getBlockPos().equals(this.recentlyGainedStand)
				&& (!world.isChunkLoaded(new ChunkPos(this.recentlyGainedStand.down()).toLong())
						|| !world.getBlockState(this.recentlyGainedStand.down()).isOf(Blocks.COBBLESTONE)
						|| !overlapsOriginalTerminalSupport(world, this.recentlyGainedStand))) {
			return false;
		}
		if (this.postStepSpurLastProgressPos == null
				|| this.mob.getPos().squaredDistanceTo(this.postStepSpurLastProgressPos) >= 0.0225D) {
			this.postStepSpurLastProgressPos = this.mob.getPos();
			this.postStepSpurLastProgressAt = now;
		}
		return now - this.postStepSpurLastProgressAt <= 7L;
	}

	/** Record only a real, supported landing while the exact upper-spur MOVE is still owned. */
	private void rememberPostStepSpurLanding(ServerWorld world, TraversalObjective next, long now) {
		if (this.postStepSpurLandedStand != null) {
			boolean fresh = now >= this.postStepSpurLandedAt
					&& now - this.postStepSpurLandedAt <= COMPLETED_STEP_CONTINUATION_TICKS
					&& sameRetainedPillarObjective(this.postStepSpurLandedObjective, next);
			if (!fresh || this.mob.isOnGround()
					&& !isGroundedOnSafeStand(world, this.postStepSpurLandedStand)) {
				clearPostStepSpurLanding();
			}
		}
		if (this.postStepSpurLandedStand == null
				&& isGroundedOnSafeStand(world, this.postStepSpurStand)) {
			this.postStepSpurLandedStand = this.postStepSpurStand.toImmutable();
			this.postStepSpurLandedObjective = next;
			this.postStepSpurLandedAt = now;
			if (groundPursuitDebugEnabled(next)) {
				CrossedNomad.LOGGER.info(
						"[GroundPursuitDebug] event=POST_STEP_SPUR_PHYSICAL_LANDING tick={} stand={} actor={} request={} target={}",
						now, this.postStepSpurLandedStand, this.mob.getBlockPos(),
						this.postStepSpurOwnedRequest, next.position());
			}
		}
	}

	/** The witness expires, changes with target identity, or leaves its actual support. */
	private boolean hasFreshOwnedPostStepSpurLanding(
			ServerWorld world, TraversalObjective destination, long now) {
		BlockPos stand = this.postStepSpurLandedStand;
		if (stand == null) { return false; }
		if (now < this.postStepSpurLandedAt
				|| now - this.postStepSpurLandedAt > COMPLETED_STEP_CONTINUATION_TICKS
				|| destination == null || destination.kind() != TraversalObjective.Kind.PURSUIT
				|| !(destination.target() instanceof PlayerEntity player)
				|| this.mob.getTarget() != player || !this.mob.isValidLiveTarget(player)
				|| !player.getBlockPos().equals(destination.position())
				|| !sameRetainedPillarObjective(this.postStepSpurLandedObjective, destination)
				|| !world.getRegistryKey().equals(destination.dimension())
				|| destination.position().getY() < stand.getY() + 3
				|| horizontalDistanceSquared(stand, destination.position()) > 100.0D) {
			clearPostStepSpurLanding();
			return false;
		}
		if (!this.mob.isOnGround()) { return false; }
		if (this.mob.isInFluid() || this.mob.hasVehicle()
				|| this.mob.getBlockPos().getSquaredDistance(stand) > 2.0D
				|| !isGroundedOnSafeStand(world, stand)) {
			clearPostStepSpurLanding();
			return false;
		}
		return true;
	}

	private boolean isGroundedOnSafeStand(ServerWorld world, BlockPos stand) {
		return stand != null && this.mob.isOnGround() && !this.mob.isInFluid()
				&& !this.mob.hasVehicle() && this.mob.getBlockY() == stand.getY()
				&& this.mob.getBoundingBox().intersects(new Box(stand))
				&& world.isChunkLoaded(new ChunkPos(stand.down()).toLong())
				&& isSafeParkourStand(world, stand)
				&& overlapsOriginalTerminalSupport(world, stand);
	}

	private void clearPostStepSpurLanding() {
		this.postStepSpurLandedStand = null;
		this.postStepSpurLandedObjective = null;
		this.postStepSpurLandedAt = Long.MIN_VALUE;
	}

	/** Exact path object and command revision, never only an equal endpoint. */
	private boolean stillOwnsPostStepSpurRequest() {
		return this.postStepSpurStand != null && this.postStepSpurOwnedPath != null
				&& this.ownedPath == this.postStepSpurOwnedPath
				&& this.ownedRequest == this.postStepSpurOwnedRequest
				&& this.mob.getNavigation().getCurrentPath() == this.postStepSpurOwnedPath
				&& this.mob.getNavigation() instanceof CrossedNavigationRequest request
				&& request.crossedNomad$getRequestRevision() == this.postStepSpurOwnedRequest
				&& this.postStepSpurOwnedPath.getEnd() != null
				&& this.postStepSpurStand.equals(
						this.postStepSpurOwnedPath.getEnd().getBlockPos());
	}

	/**
	 * Vanilla recalculatePath replaces currentPath internally without issuing
	 * a new MOVE command. The original Goal-issued command is still ours only
	 * while both original ownership snapshots, its revision and the navigator's
	 * original destination agree. This must not claim a newer complete route.
	 */
	private boolean stillOwnsPostStepSpurCommand() {
			if (this.postStepSpurStand == null || this.postStepSpurOwnedPath == null
					|| this.ownedPath != this.postStepSpurOwnedPath
					|| this.ownedRequest != this.postStepSpurOwnedRequest
					|| !(this.mob.getNavigation() instanceof CrossedNavigationRequest request)
					|| request.crossedNomad$getRequestRevision() != this.postStepSpurOwnedRequest
					|| !(this.mob.getNavigation() instanceof EntityNavigationAccessor accessor)
						|| !this.postStepSpurStand.equals(accessor.crossedNomad$getCurrentTarget())
					|| this.postStepSpurOwnedPath.getEnd() == null
					|| !this.postStepSpurStand.equals(
								this.postStepSpurOwnedPath.getEnd().getBlockPos())
						|| !request.crossedNomad$isNativeRecalculationOf(
								this.postStepSpurOwnedPath,
								this.mob.getNavigation().getCurrentPath(), this.postStepSpurOwnedRequest)) { return false; }
			return true;
		}

	/**
	 * Rebind only a physically safe, complete, short native recalculation of
	 * the exact existing MOVE. No startMovingAlong, new probe or revision bump.
	 * Every objective, task, lease, permission and support gate in
	 * canRetainPostStepSpur runs before this call and again after rebinding.
	 */
	private boolean tryRebindNativePostStepSpur() {
			if (!stillOwnsPostStepSpurCommand() || this.recentlyGainedStand == null
					|| !(this.mob.getWorld() instanceof ServerWorld world)
					|| !world.isChunkLoaded(new ChunkPos(this.recentlyGainedStand.down()).toLong())
					|| !isSafeParkourStand(world, this.recentlyGainedStand)
					|| this.mob.isOnGround() && this.mob.getBlockPos().equals(this.recentlyGainedStand)
							&& (!world.getBlockState(this.recentlyGainedStand.down()).isOf(Blocks.COBBLESTONE)
									|| !overlapsOriginalTerminalSupport(world, this.recentlyGainedStand))) {
				return false;
			}
			Path live = this.mob.getNavigation().getCurrentPath();
			if (live == null || live == this.postStepSpurOwnedPath || live.isFinished()
					|| !live.reachesTarget() || live.getEnd() == null
					|| !this.postStepSpurStand.equals(live.getTarget())
					|| !this.postStepSpurStand.equals(live.getEnd().getBlockPos())
					|| live.getLength() < 2 || live.getLength() > 4 || !isSafe(live)
					|| !CrossedNavigationHelper.isEntireTerrainSafePath(
							this.mob, live, this.mob.getMaximumPlannedDrop())) { return false; }
			for (int i = Math.max(0, live.getCurrentNodeIndex()); i < live.getLength(); i++) {
				if (live.getNode(i).y < this.recentlyGainedStand.getY()) { return false; }
			}
			this.ownedPath = live;
			this.postStepSpurOwnedPath = live;
			return true;
		}

	/** Forget old route metadata without issuing MOVE stop or clearing its successor. */
	private void clearPostStepSpurMetadataOnly() {
		this.postStepSpurStand = null;
		this.postStepSpurObjective = null;
		this.postStepSpurOwnedPath = null;
		this.postStepSpurOwnedRequest = -1L;
		this.postStepSpurStartedAt = Long.MIN_VALUE;
		this.postStepSpurLastProgressAt = Long.MIN_VALUE;
		this.postStepSpurLastProgressPos = null;
	}

	/** Read-only eligibility for reserving exactly one additional vanilla path probe. */
	private boolean canReservePostStepSpurProbe(TraversalObjective next, long now) {
		return next != null && next.kind() == TraversalObjective.Kind.PURSUIT
				&& next.target() instanceof PlayerEntity player
				&& this.mob.getArchetype() == CrossedArchetype.NAMED_CREW
				&& this.mob.getTarget() == player && this.mob.isValidLiveTarget(player)
				&& player.getBlockPos().equals(next.position())
				&& sameRetainedPillarObjective(this.recentlyGainedObjective, next)
				&& this.recentlyGainedStand != null && this.recentlyGainedAt != Long.MIN_VALUE
				&& now >= this.recentlyGainedAt + 3L
				&& now - this.recentlyGainedAt <= COMPLETED_STEP_CONTINUATION_TICKS
				&& this.postStepSpurAttemptedBuiltAt != this.recentlyGainedAt
				&& this.postStepSpurStand == null && this.pendingAction == null
				&& !this.plannedRouteReserved && !service().isActive()
				&& this.mob.isOnGround() && !this.mob.isInFluid() && !this.mob.hasVehicle()
				&& this.mob.getBlockPos().equals(this.recentlyGainedStand)
				&& next.position().getY() >= this.recentlyGainedStand.getY() + 3
				&& !CrossedTerrainCoordinator.shouldYieldToSharedRoute(
						this.mob, next.position(), next.token())
				&& horizontalDistanceSquared(this.recentlyGainedStand, next.position()) <= 100.0D
				&& this.mob.getWorld() instanceof ServerWorld world
				&& world.isChunkLoaded(new ChunkPos(this.recentlyGainedStand.down()).toLong())
				&& world.getBlockState(this.recentlyGainedStand.down()).isOf(Blocks.COBBLESTONE);
	}

	/**
	 * One bounded *additional admitted vanilla probe per real completed build*.
	 * Only a supported +1Y neighbor whose full, collision-safe native walking path
	 * reaches it is admitted. No fabricated path, mutation permission, planner
	 * bypass or source-to-stand teleport is involved. Missing support is a normal
	 * no-op, leaving the useful descending partial available.
	 */
	private boolean tryStartPostStepSpur(ServerWorld world, TraversalObjective next, Path fresh, long now) {
		if (this.recentlyGainedAt != Long.MIN_VALUE && now >= this.recentlyGainedAt
				&& now - this.recentlyGainedAt <= COMPLETED_STEP_CONTINUATION_TICKS
				&& groundPursuitDebugEnabled(next)) {
			CrossedNomad.LOGGER.info(
					"[GroundPursuitDebug] event=POST_STEP_SPUR_CHECK phase=enter tick={} actor={} built={} age={} grounded={} task={} reserved={} v3={} freshNodes={} freshTop={} chosenBefore={}",
					now, this.mob.getBlockPos(), this.recentlyGainedStand,
					now - this.recentlyGainedAt, this.mob.isOnGround(),
					this.pendingAction, this.plannedRouteReserved, this.v3Route != null,
					fresh == null ? -1 : fresh.getLength(),
					highestRemainingPathNodeY(fresh), this.postStepSpurAttemptedBuiltAt);
		}
		if (this.mob.getArchetype() != CrossedArchetype.NAMED_CREW
				|| next == null || next.kind() != TraversalObjective.Kind.PURSUIT
				|| !(next.target() instanceof PlayerEntity player)
				|| this.mob.getTarget() != player || !this.mob.isValidLiveTarget(player)
				|| !player.getBlockPos().equals(next.position())
				|| !this.mob.getWorld().getRegistryKey().equals(next.dimension())
				|| CrossedTerrainCoordinator.shouldYieldToSharedRoute(
						this.mob, next.position(), next.token())
				|| this.recentlyGainedStand == null || this.recentlyGainedAt == Long.MIN_VALUE
				|| !sameRetainedPillarObjective(this.recentlyGainedObjective, next)
				|| now < this.recentlyGainedAt
				|| now - this.recentlyGainedAt > COMPLETED_STEP_CONTINUATION_TICKS
				|| this.postStepSpurAttemptedBuiltAt == this.recentlyGainedAt
				|| this.postStepSpurStand != null || this.pendingAction != null
				|| this.plannedRouteReserved || service().isActive() || this.v3Route != null
				|| this.parkourReplay.isActive() || this.parkourRoute.isActive()
				|| this.movementKit.isActive() || !this.mob.isOnGround()
				|| this.mob.isInFluid() || this.mob.hasVehicle()
				|| fresh == null || fresh.getEnd() == null || fresh.reachesTarget()
				|| fresh.isFinished() || !isSafe(fresh)
				|| !(this.mob.getNavigation() instanceof CrossedNavigationRequest request)) {
			return false;
		}
		BlockPos built = this.recentlyGainedStand;
		if (!this.mob.getBlockPos().equals(built)
				|| next.position().getY() < built.getY() + 3
				|| horizontalDistanceSquared(built, next.position()) > 100.0D
				|| !world.isChunkLoaded(new ChunkPos(built.down()).toLong())
				|| !world.getBlockState(built.down()).isOf(Blocks.COBBLESTONE)
				|| !overlapsOriginalTerminalSupport(world, built)
				|| !isSafeParkourStand(world, built)
				|| highestRemainingPathNodeY(fresh) > built.getY() + 1) {
			if (groundPursuitDebugEnabled(next)) {
				CrossedNomad.LOGGER.info(
						"[GroundPursuitDebug] event=POST_STEP_SPUR_CHECK phase=physical-rejected tick={} actorSame={} playerHigh={} supportCobble={} footprint={} safeStand={} maxSuffixY={} builtY={}",
						now, this.mob.getBlockPos().equals(built), next.position().getY() >= built.getY() + 3,
						world.getBlockState(built.down()).isOf(Blocks.COBBLESTONE),
						overlapsOriginalTerminalSupport(world, built), isSafeParkourStand(world, built),
						highestRemainingPathNodeY(fresh), built.getY());
			}
			return false;
		}
		BlockPos first = null;
		for (int i = Math.max(0, fresh.getCurrentNodeIndex()); i < fresh.getLength(); i++) {
			BlockPos node = fresh.getNode(i).getBlockPos();
			if (!node.equals(this.mob.getBlockPos())) { first = node; break; }
		}
		if (first == null || first.getY() >= built.getY()) {
			if (groundPursuitDebugEnabled(next)) {
				CrossedNomad.LOGGER.info(
						"[GroundPursuitDebug] event=POST_STEP_SPUR_CHECK phase=first-not-down tick={} first={} built={}",
						now, first, built);
			}
			return false;
		}
		// Exact current owner: a foreign navigation request is NEVER appropriated.
		Path live = this.mob.getNavigation().getCurrentPath();
		if (live != null
				&& (live != this.ownedPath
					|| request.crossedNomad$getRequestRevision() != this.ownedRequest)) { return false; }
		// A single candidate is chosen by real support and 3D approach cost from
		// at most eight adjoining cells. No repeated unbudgeted pathfinding.
		BlockPos chosen = null;
		double best = Double.POSITIVE_INFINITY;
		for (int dx = -1; dx <= 1; dx++) {
			for (int dz = -1; dz <= 1; dz++) {
				if (dx == 0 && dz == 0) { continue; }
				BlockPos candidate = built.add(dx, 1, dz);
				if (!world.isChunkLoaded(new ChunkPos(candidate.down()).toLong())
						|| !isSafeParkourStand(world, candidate)) { continue; }
				double distance = candidate.getSquaredDistance(next.position());
				if (distance >= built.getSquaredDistance(next.position())) { continue; }
				double score = distance + 2.0D * (dx * dx + dz * dz);
				if (score < best) { best = score; chosen = candidate; }
			}
		}
		if (groundPursuitDebugEnabled(next)) {
			CrossedNomad.LOGGER.info(
					"[GroundPursuitDebug] event=POST_STEP_SPUR_CHECK phase=candidate tick={} built={} firstDown={} chosen={} budgetReserved={}",
					now, built, first, chosen, this.postStepSpurProbeReservedAt == now);
		}
		if (chosen == null) {
			this.postStepSpurAttemptedBuiltAt = this.recentlyGainedAt;
			return false;
		}
		// No second same-tick acquire: the shared global probe budget already
		// admitted both units atomically before the ordinary player probe above.
		if (this.postStepSpurProbeReservedAt != now) { return false; }
		this.postStepSpurAttemptedBuiltAt = this.recentlyGainedAt;
		Path spur = CrossedNaturalPathProbe.findFreshPathTo(this.mob, chosen, 0);
		if (groundPursuitDebugEnabled(next)) {
			CrossedNomad.LOGGER.info(
					"[GroundPursuitDebug] event=POST_STEP_SPUR_CHECK phase=path tick={} chosen={} nodes={} complete={} end={} safe={}",
					now, chosen, spur == null ? -1 : spur.getLength(),
					spur != null && spur.reachesTarget(),
					spur == null || spur.getEnd() == null ? null : spur.getEnd().getBlockPos(), isSafe(spur));
		}
		if (spur == null || !spur.reachesTarget() || spur.isFinished()
				|| spur.getEnd() == null || !spur.getEnd().getBlockPos().equals(chosen)
				|| !chosen.equals(spur.getTarget())
				|| spur.getLength() < 2 || spur.getLength() > 4 || !isSafe(spur)) { return false; }
		for (int i = Math.max(0, spur.getCurrentNodeIndex()); i < spur.getLength(); i++) {
			if (spur.getNode(i).y < built.getY()) { return false; }
		}
		long requestBefore = request.crossedNomad$getRequestRevision();
		if (!this.mob.getNavigation().startMovingAlong(spur, next.speed())) { return false; }
		Path issued = this.mob.getNavigation().getCurrentPath();
		if (issued == null || issued.isFinished() || !issued.reachesTarget()
				|| issued.getEnd() == null || !issued.getEnd().getBlockPos().equals(chosen)
				|| !chosen.equals(issued.getTarget()) || !isSafe(issued)) {
			// The only new request here was issued by this Goal; if the exact
			// newly issued navigation is still current, retire it immediately
			// rather than leaving an uncertified MOVEMENT request unowned.
			if (issued != null && this.mob.getNavigation().getCurrentPath() == issued
					&& request.crossedNomad$getRequestRevision() != requestBefore) {
				this.mob.getNavigation().stop();
			}
			return false;
		}
		rememberOwnedPath(0, false);
		this.postStepSpurStand = chosen.toImmutable();
		this.postStepSpurObjective = next;
		this.postStepSpurOwnedPath = issued;
		this.postStepSpurOwnedRequest = this.ownedRequest;
		this.postStepSpurStartedAt = now;
		this.postStepSpurLastProgressAt = now;
		this.postStepSpurLastProgressPos = this.mob.getPos();
		resetEscalationEvidence();
		if (groundPursuitDebugEnabled(next)) {
			CrossedNomad.LOGGER.info(
					"[GroundPursuitDebug] event=POST_STEP_SUPPORTED_UPWARD_SPUR tick={} mob={} from={} to={} nodes={} request={} player={}",
					now, this.mob.getId(), built, chosen, issued.getLength(),
					this.ownedRequest, next.position());
		}
		return true;
	}

	private boolean canReserveCompletedStepContinuationProbe(TraversalObjective next, long now) {
		return this.constructionContinuationBuiltAt != Long.MIN_VALUE
				&& this.pendingAction == null && !this.parkourReplay.isActive()
				&& !this.parkourRoute.isActive() && !this.movementKit.isActive()
				&& this.mob.isOnGround() && !this.mob.isInFluid() && !this.mob.hasVehicle()
				&& completedStepTargetValid(next, now);
	}

	private boolean tryStartCompletedStepContinuation(ServerWorld world, TraversalObjective next, long now) {
		// The caller already reserved the extra probe before searching for the
		// player. Recheck the original live prerequisites before spending it.
		if (!canReserveCompletedStepContinuationProbe(next, now)) {
			return false;
		}
		Path step = CrossedNaturalPathProbe.findFreshPathTo(this.mob, this.constructionContinuationStand, 0);
		if (step == null || step.getEnd() == null || !step.reachesTarget()
				|| !isConstructionContinuation(step, this.constructionContinuationStand)
				|| !this.constructionContinuationStand.equals(step.getTarget())
				|| !completedStepRoutePreservesLocalHeight(step)
				|| !isSafe(step)) {
			clearConstructionContinuation();
			return false;
		}
		// The distant cliff's exact native step path was owned, but vanilla jumped
		// while turning sideways (t72) and missed the one-block support (t93).
		// For this already-built adjacent ascent, reuse the physical replay's
		// live collision prediction, bounded heading alignment and JumpControl.
		// No new terrain action or mutation permit is granted by this transfer.
		if (tryStartDistantBuiltStepReplay(world, next, now)) { return true; }
		if (!this.mob.getNavigation().startMovingAlong(step, next.speed())) {
			clearConstructionContinuation();
			return false;
		}
		Path installed = this.mob.getNavigation().getCurrentPath();
		if (!hasInstalledSafeStepPath(installed, this.constructionContinuationStand)) {
			// Yarn 1.21.1 EntityNavigation.startMovingAlong reuses an old Path
			// when its node sequence matches, even if its target/reached flag
			// or index does not. Replace only a path this Goal still owns.
			boolean ownedOldRoute = this.ownedPath != null
					&& this.mob.getNavigation() instanceof CrossedNavigationRequest request
					&& request.crossedNomad$getRequestRevision() == this.ownedRequest;
			if (ownedOldRoute) {
				stopOwnedPath();
				if (this.mob.getNavigation().startMovingAlong(step, next.speed())) {
					installed = this.mob.getNavigation().getCurrentPath();
				}
			}
			if (!hasInstalledSafeStepPath(installed, this.constructionContinuationStand)) {
				clearConstructionContinuation();
				return false;
			}
		}
		rememberOwnedPath(0, false);
		this.followingConstructionContinuation = true;
		if (groundPursuitDebugEnabled(next)) {
			CrossedNomad.LOGGER.info(
					"[GroundPursuitDebug] event=FOLLOW_BUILT_STEP tick={} mob={} actor={} stand={} player={}",
					now, this.mob.getId(), this.mob.getBlockPos(), this.constructionContinuationStand,
					next.position());
		}
		return true;
	}

	private boolean tryStartDistantBuiltStepReplay(ServerWorld world, TraversalObjective next, long now) {
		BlockPos source = this.constructionContinuationSource;
		BlockPos stand = this.constructionContinuationStand;
		if (source == null || stand == null || !this.mob.getBlockPos().equals(source)
				|| horizontalDistanceSquared(stand, next.position()) <= 100.0D
				|| !distantCompletedStepStillUseful(source, stand, source,
						this.constructionContinuationObjective.position(), next.position(),
						this.constructionContinuationBuiltAt, now)
				|| !isSafeParkourStand(world, source) || !isSafeParkourStand(world, stand)
				|| !overlapsOriginalTerminalSupport(world, source)) { return false; }
		PlayerParkourTrail.Link link = syntheticParkourLink(source, stand, now);
		// Stop only our existing MOVE request. Face the landing without a jump or
		// horizontal displacement before asking the model to predict that takeoff.
		if (!CrossedMotionModel.canMoveControlFaceTargetThisTick(this.mob.getYaw(),
				stand.getX() + 0.5D, stand.getZ() + 0.5D, this.mob.getX(), this.mob.getZ())) {
			stopOwnedPath();
			alignParkourTakeoffHeading(link);
			return true;
		}
		if (!commitParkourReplay(world, link, now, true)) { return false; }
		this.activeCompletedStepReplay = true;
		return true;
	}

	/**
	 * A native reaching route can start on a dry BLOCKED tread while the actor's
	 * floored feet cell is unsupported. The normal safety rejection is correct:
	 * first physically settle on the already-overlapped support, then search
	 * again from the actual centered stand. No rejected Path is ever installed.
	 */
	private boolean tryStartSupportedTreadCenter(ServerWorld world, TraversalObjective next,
			Path fresh, long now) {
		if (now < this.nextSupportedTreadCenterAt || this.lastFreshProbeAt != now
				|| fresh == null || fresh.getLength() < 2 || fresh.isFinished()
				|| fresh.getCurrentNodeIndex() != 0
				|| this.mob.getNavigation().getCurrentPath() != null
				|| !(this.mob.getNavigation() instanceof CrossedNavigationRequest request)
				|| this.ownedPath != null && request.crossedNomad$getRequestRevision() != this.ownedRequest) {
			return false;
		}
		BlockPos stand = fresh.getNode(0).getBlockPos();
		BlockPos feet = this.mob.getBlockPos();
		if (stand.equals(feet) || stand.getY() != feet.getY()
				|| Math.abs(stand.getX() - feet.getX()) + Math.abs(stand.getZ() - feet.getZ()) != 1
				|| !world.isChunkLoaded(new ChunkPos(feet).toLong())
				|| !world.getBlockState(feet.down()).isAir()
				|| !supportedTreadCenterEligible(next)) {
			return false;
		}
		Direction apronFace = null;
		BlockPos apronDetour = null;
		if (fresh.reachesTarget()) {
			// Preserve the existing rejected complete paid-tread contract.
			if (fresh.getNode(0).type != PathNodeType.BLOCKED
					|| !certifySupportedTreadCenter(world, stand, false)) { return false; }
		} else {
			// A natural one-rise apron landing can be physically supported while
			// its floored center still occupies the unsupported neighbouring cell.
			// The admitted lower partial starts on the real apron, but the wall
			// planner correctly refuses to build from that unsupported cell.
			// Settle on this exact support before another ordinary fresh probe;
			// no synthetic route, extra search, or mutation authorization.
			if (fresh.getEnd() == null || this.mob.getBuildBlocksAvailable() == 0
					|| !this.mob.canPillarToReach() || !this.mob.canBuildToReach()
					|| !PressureSettings.isTerrainTraversalEnabled()
					|| !CrossedWorldModificationPolicy.isMobWorldModificationAllowed(world)
					|| highestRemainingPathNodeY(fresh) >= next.position().getY()
					|| fresh.getEnd().y >= stand.getY()) { return false; }
			for (Direction face : Direction.Type.HORIZONTAL) {
				if (feet.offset(face).equals(stand)) { apronFace = face; break; }
			}
			apronDetour = fresh.getEnd().getBlockPos().toImmutable();
			if (!naturalApronCenterGeometry(world, stand, apronFace, apronDetour, next.position())
					|| !certifySupportedTreadCenter(world, stand, true) || !isSafe(fresh)) { return false; }
		}
		stopOwnedPath();
		this.supportedTreadCenter = new SupportedTreadCenter(next, stand.toImmutable(),
				request.crossedNomad$getRequestRevision(), now + 16L, apronFace, apronDetour);
		this.nextSupportedTreadCenterAt = now + 40L;
		// The admitted search remains counted but is not a mutation authorization.
		this.lastProbe = TraversalEscalation.Probe.UNKNOWN;
		resetEscalationEvidence();
		clearBlockedProbeCadence();
		if (apronFace != null && groundPursuitDebugEnabled(next)) {
			CrossedNomad.LOGGER.info("[GroundPursuitDebug] event=NATURAL_APRON_CENTER tick={} mob={} actor={} feet={} stand={} face={} detour={} request={}",
					now, this.mob.getId(), this.mob.getPos(), feet, stand, apronFace, apronDetour,
					request.crossedNomad$getRequestRevision());
		}
		return tickSupportedTreadCenter(next, now);
	}

	/** Actual one-rise natural apron, adjacent two-high real wall, and admitted
	 * lower detour crossing its plane. Recheck while issuing the bounded center. */
	private boolean naturalApronCenterGeometry(ServerWorld world, BlockPos stand,
			Direction face, BlockPos detour, BlockPos target) {
		if (face == null || detour == null || target == null || target.getY() - stand.getY() < 3
				|| target.getY() - stand.getY() > PressureSettings.getTerrainVerticalPlanRange()
				|| !CrossedTerrainPlanner.crossesFrontWallPlane(stand, target, face)
				|| !CrossedTerrainPlanner.crossesFrontWallPlane(stand, detour, face)) { return false; }
		BlockPos wall = stand.offset(face);
		BlockPos lower = stand.offset(face.getOpposite()).down(2);
		for (BlockPos pos : List.of(stand, wall, lower)) {
			if (!world.isChunkLoaded(new ChunkPos(pos).toLong())) { return false; }
		}
		return world.getBlockState(lower).isFullCube(world, lower)
				&& world.getBlockState(lower.up()).isAir()
				&& world.getBlockState(stand.down(2)).isFullCube(world, stand.down(2))
				&& world.getBlockState(wall).isSolidBlock(world, wall)
				&& world.getBlockState(wall.up()).isSolidBlock(world, wall.up());
	}

	private boolean supportedTreadCenterEligible(TraversalObjective next) {
		return next != null && next.kind() == TraversalObjective.Kind.PURSUIT
				&& this.mob.getArchetype() == CrossedArchetype.NAMED_CREW
				&& next.target() instanceof PlayerEntity player && this.mob.getTarget() == player
				&& this.mob.isValidLiveTarget(player) && player.getBlockPos().equals(next.position())
				&& this.mob.isOnGround() && !this.mob.isInFluid() && !this.mob.hasVehicle()
				&& this.mob.hurtTime == 0 && this.pendingAction == null
				&& !this.construction.isActive() && !this.breach.isActive() && !this.opening.isActive()
				&& !this.waterExit.isActive() && !this.villageDisruption.isActive()
				&& !this.parkourReplay.isActive() && !this.parkourRoute.isActive()
				&& !this.movementKit.isActive() && this.v3Route == null && this.pillarClearance == null
				&& this.terminalEdgeHoldStand == null && !this.ownedTaskApproach
				&& !this.ownedRangedReposition;
	}

	private boolean certifySupportedTreadCenter(ServerWorld world, BlockPos stand, boolean naturalApron) {
		Vec3d center = Vec3d.ofBottomCenter(stand);
		Box footprint = this.mob.getBoundingBox();
		if (Math.abs(this.mob.getY() - center.y) > 0.05D
				|| this.mob.getPos().squaredDistanceTo(center) > 1.0D
				|| !world.isChunkLoaded(new ChunkPos(stand).toLong())
				|| world.getBlockState(stand.down()).isOf(Blocks.COBBLESTONE) == naturalApron
				|| !world.getBlockState(stand.down()).isFullCube(world, stand.down())
				|| !isSafeParkourStand(world, stand) || !overlapsOriginalTerminalSupport(world, stand)) {
			return false;
		}
		// The full-cube top already intersects the real footprint; a straight
		// segment into its own center can only increase that overlap. Check the
		// entire swept body and its loaded columns, not the nominal feet cell.
		Box swept = footprint.contract(0.01D).stretch(center.x - this.mob.getX(),
				0.0D, center.z - this.mob.getZ());
		for (int cx = MathHelper.floor(swept.minX) >> 4; cx <= MathHelper.floor(swept.maxX) >> 4; cx++) {
			for (int cz = MathHelper.floor(swept.minZ) >> 4; cz <= MathHelper.floor(swept.maxZ) >> 4; cz++) {
				if (!world.isChunkLoaded(ChunkPos.toLong(cx, cz))) { return false; }
			}
		}
		return !world.getBlockCollisions(this.mob, swept).iterator().hasNext();
	}

	private boolean ownsSupportedTreadCenter(SupportedTreadCenter center) {
		return center != null && this.mob.getNavigation().getCurrentPath() == null
				&& this.mob.getNavigation() instanceof CrossedNavigationRequest request
				&& request.crossedNomad$getRequestRevision() == center.request();
	}

	private void clearSupportedTreadCenter() {
		SupportedTreadCenter center = this.supportedTreadCenter;
		this.supportedTreadCenter = null;
		if (ownsSupportedTreadCenter(center)
				&& this.mob.getMoveControl() instanceof MoveControlAccessor move) {
			Vec3d aim = Vec3d.ofBottomCenter(center.stand());
			if (move.crossedNomad$getTargetX() == aim.x && move.crossedNomad$getTargetY() == aim.y
					&& move.crossedNomad$getTargetZ() == aim.z) {
				stopParkourRunUpMotion();
			}
		}
	}

	private boolean tickSupportedTreadCenter(TraversalObjective next, long now) {
		SupportedTreadCenter center = this.supportedTreadCenter;
		if (center == null) { return false; }
		if (!ownsSupportedTreadCenter(center) || now >= center.deadline()
				|| !supportedTreadCenterEligible(next)
				|| !sameRetainedPillarObjective(center.objective(), next)
				|| center.objective().position().getSquaredDistance(next.position()) > 4.0D
				|| !(this.mob.getWorld() instanceof ServerWorld world)
				|| !certifySupportedTreadCenter(world, center.stand(), center.apronFace() != null)
				|| center.apronFace() != null && !naturalApronCenterGeometry(world, center.stand(),
						center.apronFace(), center.apronDetour(), next.position())) {
			clearSupportedTreadCenter();
			return false;
		}
		this.objective = next;
		Vec3d aim = Vec3d.ofBottomCenter(center.stand());
		if (this.mob.getBlockPos().equals(center.stand())
				&& this.mob.getPos().squaredDistanceTo(aim) <= 0.25D * 0.25D) {
			clearSupportedTreadCenter();
			this.nextProbeAt = 0L;
			return true;
		}
		// Use the ordinary collision-limited MOVE controller, including its
		// existing last-chance physical edge fence. No position writes.
		stopParkourRunUpMotion();
		this.mob.getMoveControl().moveTo(aim.x, aim.y, aim.z, 0.8D);
		return true;
	}

	/** A physical landing owns just enough steering to settle on the paid-for support. */
	private boolean tickDistantBuiltStepCenter(TraversalObjective next, long now) {
		BlockPos stand = this.constructionContinuationStand;
		BlockPos source = this.constructionContinuationSource;
		if (stand == null || source == null || this.constructionContinuationObjective == null
				|| this.constructionContinuationBuiltAt == Long.MIN_VALUE
				|| now < this.constructionContinuationBuiltAt
				|| now - this.constructionContinuationBuiltAt > COMPLETED_STEP_CONTINUATION_TICKS
				|| !this.followingConstructionContinuation || this.pendingAction != null
				|| this.mob.getArchetype() != CrossedArchetype.NAMED_CREW
				|| !(next.target() instanceof PlayerEntity player) || this.mob.getTarget() != player
				|| !this.mob.isValidLiveTarget(player) || !player.getBlockPos().equals(next.position())
				|| !sameRetainedPillarObjective(this.constructionContinuationObjective, next)
				|| horizontalDistanceSquared(stand, next.position()) <= 100.0D
				|| horizontalDistanceSquared(this.constructionContinuationObjective.position(), next.position()) > 49.0D
				|| next.position().getY() < stand.getY() + 1
				|| Math.abs(this.constructionContinuationObjective.position().getY() - next.position().getY()) > 2
				|| !this.mob.isOnGround() || this.mob.isInFluid() || this.mob.hasVehicle()
				|| this.mob.hurtTime > 0 || Math.abs(this.mob.getY() - stand.getY()) > 0.05D
				|| !(this.mob.getWorld() instanceof ServerWorld world)
				|| !world.isChunkLoaded(new ChunkPos(stand.down()).toLong())
				|| !world.getBlockState(stand.down()).isOf(Blocks.COBBLESTONE)
				|| !isSafeParkourStand(world, stand) || !overlapsOriginalTerminalSupport(world, stand)
				|| !(this.mob.getNavigation() instanceof CrossedNavigationRequest request)) {
			return false;
		}
		Path live = this.mob.getNavigation().getCurrentPath();
		long revision = request.crossedNomad$getRequestRevision();
		Vec3d center = Vec3d.ofBottomCenter(stand);
		// Certify the short grounded slide into the same support, not a new route.
		if (world.getBlockCollisions(this.mob, this.mob.getBoundingBox().contract(0.01D)
				.stretch(center.x - this.mob.getX(), 0.0D, center.z - this.mob.getZ())).iterator().hasNext()) {
			return false;
		}
		if (this.completedStepCenterRequest == Long.MIN_VALUE) {
			if (this.ownedPath == null || live != this.ownedPath || revision != this.ownedRequest
					|| this.ownedTaskApproach || this.ownedRangedReposition
					|| !live.reachesTarget() || !isConstructionContinuation(live, stand)) { return false; }
			stopOwnedPath();
			this.completedStepCenterRequest = request.crossedNomad$getRequestRevision();
		} else if (revision != this.completedStepCenterRequest || live != null) { return false; }
		this.objective = next;
		Vec3d velocity = this.mob.getVelocity();
		// Keep gravity and collision untouched; no positional writes or second MOVE goal.
		this.mob.setVelocity(0.0D, velocity.y, 0.0D);
		if (this.mob.getPos().squaredDistanceTo(center) > 0.30D * 0.30D) {
			this.mob.getMoveControl().moveTo(center.x, center.y, center.z, 0.8D);
			return true;
		}
		this.mob.getMoveControl().moveTo(this.mob.getX(), this.mob.getY(), this.mob.getZ(), 0.0D);
		this.mob.setMovementSpeed(0.0F);
		this.centeredDistantBuiltStep = stand.toImmutable();
		this.centeredDistantBuiltObjective = next;
		this.centeredDistantBuiltAt = now;
		clearConstructionContinuation();
		this.nextProbeAt = 0L;
		return true;
	}

	/** Only the physically centered, constructed distant step may refuse a dead-end descent. */
	private boolean rejectsCenteredDistantBuiltStepDescent(Path path, TraversalObjective next) {
		BlockPos stand = this.centeredDistantBuiltStep;
		long now = this.mob.getWorld().getTime();
		return stand != null && next != null && next.target() instanceof PlayerEntity player
				&& this.mob.getTarget() == player && this.mob.isValidLiveTarget(player)
				&& sameRetainedPillarObjective(this.centeredDistantBuiltObjective, next)
				&& now >= this.centeredDistantBuiltAt && now - this.centeredDistantBuiltAt <= COMPLETED_STEP_CONTINUATION_TICKS
				&& next.position().getY() > stand.getY()
				&& horizontalDistanceSquared(this.centeredDistantBuiltObjective.position(), next.position()) <= 49.0D
				&& this.mob.isOnGround() && this.mob.getBlockPos().equals(stand)
				&& this.mob.getWorld() instanceof ServerWorld world
				&& world.isChunkLoaded(new ChunkPos(stand.down()).toLong())
				&& world.getBlockState(stand.down()).isOf(Blocks.COBBLESTONE)
				&& overlapsOriginalTerminalSupport(world, stand)
				&& path.getEnd().y < stand.getY() && highestRemainingPathNodeY(path) <= stand.getY();
	}

	/**
	 * Construction continuation exists only to preserve failure evidence across the step onto a
	 * just-built support, so it can never outlive that evidence: every reset retires it too.
	 */
	private void resetEscalationEvidence() {
		this.frontWallWitnessStand = null;
		this.frontWallWitnessObjective = null;
		this.frontWallWitnessEnd = null;
		clearConstructionContinuation();
		this.escalation.reset();
	}

	private void clearConstructionContinuation() {
		this.constructionContinuationStand = null;
		this.constructionContinuationSource = null;
		this.completedStepCenterRequest = Long.MIN_VALUE;
		this.followingConstructionContinuation = false;
		this.constructionContinuationObjective = null;
		this.constructionContinuationBuiltAt = Long.MIN_VALUE;
	}

	/** A terminal partial is still our evidence after vanilla clears its finished Path. */
	private void brakeFinishedPartialAtUnsupportedEdge(Path live, boolean liveComplete, long now) {
		if (liveComplete || this.pendingAction != null || this.objective == null
				|| this.mob.getIntelligenceCapabilities().canTakeRecklessFalls()
				|| !this.mob.isOnGround() || this.mob.isInFluid() || this.mob.hasVehicle()
				|| !(this.mob.getWorld() instanceof ServerWorld world)) {
			clearTerminalEdgeHold();
			return;
		}
		boolean terminal = live != null && live.getLength() > 0
				&& live.getCurrentNodeIndex() >= live.getLength() - 1;
		boolean ownsPartial = terminal && this.ownedPath != null && !live.reachesTarget()
				&& this.mob.getNavigation() instanceof CrossedNavigationRequest request
				&& request.crossedNomad$getRequestRevision() == this.ownedRequest;
		if (live != null && (live.reachesTarget() || !terminal)) {
			clearTerminalEdgeHold();
			return;
		}
		if (ownsPartial && this.terminalEdgeLastArmedRequest != this.ownedRequest) {
			BlockPos terminalStand = live.getEnd() == null ? null : live.getEnd().getBlockPos();
			if (terminalStand != null && shouldStartTerminalEdgeHold(ownsPartial,
						this.terminalEdgeLastArmedRequest != this.ownedRequest,
						overlapsOriginalTerminalSupport(world, terminalStand),
						isDeepUnsupportedForwardGap(world, terminalStand, this.objective))) {
				this.terminalEdgeHoldObjective = this.objective;
				this.terminalEdgeHoldStand = terminalStand.toImmutable();
				this.terminalEdgeHoldUntil = now + TERMINAL_EDGE_HOLD_TICKS;
				this.terminalEdgeHoldLastProbe = this.lastFreshProbeAt;
				this.terminalEdgeHoldRequest = this.ownedRequest;
				this.terminalEdgeLastArmedRequest = this.ownedRequest;
			}
		}
		// A bridge support can be committed between ten-tick objective probes. If
		// x6 has just become solid, the old x5 hold correctly expires, but the
		// same cautious actor must not coast across the still-open x7 gap before
		// its next probe. Re-anchor only from recent admitted failed/shared-yield
		// evidence and a newly verified, physically overlapping support top.
		// This never grants a path, extends stale evidence, or stops a complete path.
		if (shouldRefreshTerminalEdgeFromRecentEvidence(
				this.terminalEdgeSafetyEvidenceAt, now, liveComplete,
				this.pendingAction == null, live == null || terminal && !live.reachesTarget())) {
			armFailedProbeTerminalEdgeHold(world, this.objective, now);
		}
		if (!hasActiveTerminalEdgeHold(now, live)) {
			return;
		}
		// Arm from the terminal node early, but do not brake the ordinary approach
		// while the actor is still more than half a block from that node. Otherwise
		// every new vanilla partial remains useful, resets escalation, and strands
		// builders on the near platform before they can reach their actual ledge.
		if (!isWithinTerminalBrakingRange(this.mob.getPos(), this.terminalEdgeHoldStand,
				terminalEdgeDirection())) {
			return;
		}
		Vec3d velocity = this.mob.getVelocity();
		if (!Double.isFinite(velocity.x) || !Double.isFinite(velocity.z)
				|| velocity.horizontalLengthSquared() < 0.0001D) {
			return;
		}
		// Reverse motion stays available to drain the queue. Only momentum toward
		// the unsupported terminal edge is canceled; Y and position are untouched.
		Vec3d outward = terminalEdgeDirection();
		if (velocity.x * outward.x + velocity.z * outward.z <= 0.0D) {
			return;
		}
		this.mob.getMoveControl().moveTo(this.mob.getX(), this.mob.getY(), this.mob.getZ(), 0.0D);
		this.mob.setMovementSpeed(0.0F);
		this.mob.setVelocity(0.0D, velocity.y, 0.0D);
	}

	private static boolean sameLivePursuitForTerminalHold(TraversalObjective held, TraversalObjective next) {
		return held != null && next != null
				&& held.kind() == TraversalObjective.Kind.PURSUIT
				&& next.kind() == TraversalObjective.Kind.PURSUIT
				&& held.target() != null && held.target() == next.target()
				&& java.util.Objects.equals(held.token(), next.token())
				&& held.dimension().equals(next.dimension())
				&& java.util.Objects.equals(held.advisoryActionPos(), next.advisoryActionPos());
	}

	/** Only active physical transfer executors bypass the uncommitted ground-edge fence.
	 * A selected parkour/V3 route is NOT itself an airborne commitment: its WALK
	 * or SPRINT approach may be stale when the player leaves the supported crown.
	 * The replay/movement-kit executors own validated jumps and climbs instead. */
	public boolean isCommittedPhysicalEdgeTransition() {
		return this.parkourReplay.isActive() || this.movementKit.isActive()
				|| this.construction.isCommittedJumping() || this.construction.isLanding()
				|| this.opening.isCommittedFall();
	}

	/** Exact terrain services own their already certified positioning commands.
	 * Their centering and bridge approaches must not be halted by the generic
	 * ground-pursuit edge fence before they can place the next support. */
	public boolean isTerrainServiceSteering() {
		return this.construction.isActive() || this.breach.isActive() || this.opening.isActive();
	}

	/** One-hop, physically certified first slice of Navigation V3's faster-route arbitration. */
	private boolean tryStartFasterCertifiedShortcut(
			ServerWorld world, TraversalObjective next, Path completeWalk, long now) {
		if (this.mob.getArchetype() != CrossedArchetype.NAMED_CREW
				|| next.kind() != TraversalObjective.Kind.PURSUIT
				|| !(next.target() instanceof PlayerEntity player)
				|| !this.mob.isValidLiveTarget(player) || !this.mob.isOnGround()
				|| this.mob.isInFluid() || this.mob.hasVehicle()
				|| this.pendingAction != null || this.parkourReplay.isActive()
				|| this.parkourRoute.isActive() || this.movementKit.isActive()
				|| completeWalk == null || !isComplete(completeWalk, next)) {
			return false;
		}
		BlockPos currentTarget = player.getBlockPos().toImmutable();
		// Phase 1A certifies local shortcuts. Longer mixed routes belong to the route graph in Phase 2.
		if (!currentTarget.equals(next.position())
				|| this.mob.getBlockPos().getSquaredDistance(currentTarget) > 36.0D) {
			return false;
		}
		double walkTicks = estimatedCompleteWalkTicks(completeWalk, next);
		if (!Double.isFinite(walkTicks) || walkTicks <= 15.0D) {
			return false;
		}
		BlockPos launch = resolveParkourLaunch(this.mob.getX(), this.mob.getY(), this.mob.getZ(),
				Math.max(0.1D, this.mob.getWidth() * 0.5D - 0.01D),
				feet -> isSafeParkourStand(world, feet),
				feet -> CrossedTerrainGeometry.findStandY(world, feet, this.mob.getWidth()));
		if (launch == null || isRecentFailedParkourPlan(world, launch, currentTarget, now)
				|| !tryAcquirePlannerSlot(world, PlannerSite.PARKOUR)) {
			return false;
		}
		ParkourProbeBounds probed = new ParkourProbeBounds(launch);
		AutonomousParkourPlanner.View view = createAutonomousParkourView(world, now, probed);
		this.autonomousParkourRoutePlans++;
		// Only one jump straight onto the player's stand can qualify, so longer routes are not searched for here.
		AutonomousParkourPlanner.Request request = AutonomousParkourPlanner.Request.of(launch, currentTarget, now)
				.withMaxHops(1)
				.withRejected(link -> isRejectedAutonomousParkour(link, now))
				.withDiscouraged(link -> isImmediateAutonomousParkourReverse(this.lastCompletedAutonomousParkour, link))
				.withDemonstratedStands(demonstratedParkourStands(now));
		AutonomousParkourPlanner.Route route = AutonomousParkourPlanner.planRouteOrdinaryFirst(view, request)
				.orElse(null);
		if (route == null) {
			// Not a failed plan: a longer route may still exist for the search that is allowed to use one.
			return false;
		}
		// A bounded search's best progress frontier is NOT evidence of reaching the player.
		// In 1A only a single physically executable hop landing at the live player stand qualifies.
		if (route.hops().size() != 1 || !route.first().landing().equals(currentTarget)
				|| !isAutonomousHopGeometryExecutable(world, view, launch, route.first(), now)) {
			logV3ShortcutDecision(now, walkTicks, Double.NaN, false, "WALK", route, "incomplete-or-unsafe");
			return false;
		}
		PlayerParkourTrail.Link hop = route.first();
		Vec3d edge = PlayerParkourReplay.takeoffEdge(hop);
		double launchY = CrossedTerrainGeometry.findStandY(world, hop.launch(), this.mob.getWidth());
		if (!Double.isFinite(launchY)) {
			return false;
		}
		CrossedMotionModel.JumpInput input = CrossedMotionModel.captureParkourJump(
				this.mob, world, hop.launch(), hop.landing(), edge.x, launchY, edge.z, next.speed());
		CrossedMotionModel.JumpPrediction prediction = CrossedMotionModel.predictParkourJump(input);
		if (!prediction.completes()) {
			return false;
		}
		double groundSpeed = Math.max(0.05D,
				this.mob.getAttributeValue(EntityAttributes.GENERIC_MOVEMENT_SPEED) * next.speed());
		double approach = Math.hypot(this.mob.getX() - edge.x, this.mob.getZ() - edge.z);
		double shortcutTicks = approach / groundSpeed + prediction.ticks() + 2.0D;
		CrossedPursuitRouteChoice.Mode chosen = CrossedPursuitRouteChoice.choose(
				new CrossedPursuitRouteChoice.Candidate(CrossedPursuitRouteChoice.Mode.WALK, walkTicks, true),
				new CrossedPursuitRouteChoice.Candidate(CrossedPursuitRouteChoice.Mode.PARKOUR, shortcutTicks, true));
		if (chosen != CrossedPursuitRouteChoice.Mode.PARKOUR) {
			logV3ShortcutDecision(now, walkTicks, shortcutTicks, true, "WALK", route, "walk-faster");
			return false;
		}
		// Recheck target identity/position and the same live geometry at commitment.
		if (next.target() != this.mob.getTarget() || !player.getBlockPos().equals(currentTarget)
				|| !this.mob.isValidLiveTarget(player)
				|| !commitAutonomousHop(world, view, launch, hop, now,
					"source=V3_PHASE_1A walkTicks=" + walkTicks + " shortcutTicks=" + shortcutTicks)) {
			logV3ShortcutDecision(now, walkTicks, shortcutTicks, true, "WALK", route, "commit-rejected");
			return false;
		}
		this.parkourRoute.commit(route, player.getUuid(), this.parkourTargetMotion.velocity(now), now);
		clearFailedParkourPlan();
		logV3ShortcutDecision(now, walkTicks, shortcutTicks, true, "PARKOUR", route, "committed");
		return true;
	}

	private double estimatedCompleteWalkTicks(Path path, TraversalObjective next) {
		if (path == null || path.getLength() == 0 || next == null) {
			return Double.NaN;
		}
		double x = this.mob.getX();
		double y = this.mob.getY();
		double z = this.mob.getZ();
		double distance = 0.0D;
		for (int i = Math.max(0, path.getCurrentNodeIndex()); i < path.getLength(); i++) {
			var node = path.getNode(i);
			double nx = node.x + 0.5D;
			double ny = node.y;
			double nz = node.z + 0.5D;
			distance += Math.sqrt((nx - x) * (nx - x) + (ny - y) * (ny - y) + (nz - z) * (nz - z));
			x = nx;
			y = ny;
			z = nz;
		}
		double speed = this.mob.getAttributeValue(EntityAttributes.GENERIC_MOVEMENT_SPEED) * next.speed();
		return Double.isFinite(speed) && speed > 0.0D ? distance / speed : Double.NaN;
	}

	private void logV3ShortcutDecision(long now, double walkTicks, double parkourTicks,
			boolean certifiedParkour, String choice, AutonomousParkourPlanner.Route route, String reason) {
		if (this.mob.getCommandTags().contains("crossed_nomad.terrain_debug")) {
			CrossedNomad.LOGGER.info(
					"[CrossedRouteV3Debug] mob={} tick={} walkTicks={} parkourTicks={} completeWalk=true completeParkour={} choice={} checks={}/{} reason={}",
					this.mob.getId(), now, walkTicks, parkourTicks, certifiedParkour, choice,
					route == null ? 0 : route.standChecks(), route == null ? 0 : route.jumpChecks(), reason);
		}
	}

	/**
	 * A walk cannot end in the air, so every hop or step of the player makes a perfectly good one look
	 * incomplete. When it ends on or beside the ground right below them there is nothing for a jump to add.
	 */
	private boolean walksToGroundUnder(ServerWorld world, Path walk, PlayerEntity player) {
		if (walk == null || walk.getEnd() == null || player.isOnGround() || player.isInFluid() || player.isClimbing()) {
			return false;
		}
		BlockPos end = walk.getEnd().getBlockPos();
		BlockPos feet = player.getBlockPos();
		if (Math.abs(end.getX() - feet.getX()) > 1 || Math.abs(end.getZ() - feet.getZ()) > 1) { return false; }
		for (int drop = 0; drop <= MAX_HOP_ABOVE_GROUND; drop++) {
			if (isSafeParkourStand(world, feet.down(drop))) {
				return Math.abs(end.getY() - (feet.getY() - drop)) <= 1;
			}
		}
		return false;
	}

	private boolean tryStartParkourReplay(ServerWorld world, TraversalObjective next, Path walk, long now) {
		if (this.mob.getArchetype() != CrossedArchetype.NAMED_CREW
					|| next.kind() != TraversalObjective.Kind.PURSUIT
					|| !(next.target() instanceof PlayerEntity)
					|| !this.mob.isOnGround() || this.mob.isInFluid() || this.mob.hasVehicle()) {
			return false;
		}

		// A committed autonomous route that still holds is Named's own pursuit decision; continue it
		// before replaying an unrelated player jump. Fresh planning still comes after demonstrations.
		if (this.parkourRoute.isActive() && tryStartAutonomousParkour(world, next, now, false)) {
			return true;
		}

		if (walksToGroundUnder(world, walk, (PlayerEntity) next.target())) { return false; }

		// V2 demonstrations are route-planning evidence, not player-input replay.
		// Named must find and execute its own physically certified route. Recorded
		// jump endpoints enter demonstratedParkourStands() as optional planning hints;
		// they must never directly command the mob along the player's precise hop.
		if (next.target() instanceof net.minecraft.server.network.ServerPlayerEntity) {
			return tryStartAutonomousParkour(world, next, now, true);
		}

		// A demonstrated descent under a level/higher player obeys the same elevated-continuation rule
		// as autonomous routes: it is a fallback only when Named's own planning finds no route.
		BlockPos pursuitTarget = predictedPursuitTarget(next, now);
		List<PlayerParkourTrail.Link> deferredDescents = new java.util.ArrayList<>();
		for (PlayerParkourTrail.Link link : witnessedParkourLinks(now)) {
			if (!parkourLinkAdvancesTowardObjective(link, next.position())) {
				continue;
			}
			if (demonstratedLinkDescendsUnderElevatedTarget(link, pursuitTarget)) {
				deferredDescents.add(link);
				continue;
			}
			if (tryCommitDemonstratedParkour(world, next, link, now)) {
				return true;
			}
		}

		if (tryStartAutonomousParkour(world, next, now, true)) {
			return true;
		}
		for (PlayerParkourTrail.Link link : deferredDescents) {
			if (tryCommitDemonstratedParkour(world, next, link, now)) {
				return true;
			}
		}
		return false;
	}

	/** Keep the same certified uphill-step priority in both demonstrated-hop passes. */
	private boolean tryCommitDemonstratedParkour(ServerWorld world, TraversalObjective next,
			PlayerParkourTrail.Link link, long now) {
		if (retainCertifiedUphillStepOverParkour(world, next, link, now)) {
			logAutonomousRoute("DEFERRED", link.launch(), next.position(), now,
					"pending-certified-uphill-step-outranks-demonstrated-descent");
			return false;
		}
		return commitParkourReplay(world, link, now, false);
	}

	static boolean demonstratedLinkDescendsUnderElevatedTarget(PlayerParkourTrail.Link link, BlockPos pursuitTarget) {
		return link != null && pursuitTarget != null
				&& link.landing().getY() < link.launch().getY()
				&& pursuitTarget.getY() >= link.launch().getY();
	}

	/** A downhill hop should not discard an already certified step toward a higher crown. */
	static boolean pendingUphillStepOutranksParkourDescent(TerrainAction step, BlockPos actor,
			BlockPos liveTarget, PlayerParkourTrail.Link hop) {
		if (step == null || step.type() != ActionType.PLACE_STEP || step.sourcePos() == null
				|| step.blockPos() == null || step.standPos() == null || actor == null
				|| liveTarget == null || hop == null
				|| !step.standPos().equals(step.blockPos().up())
				|| step.sourcePos().getY() != step.blockPos().getY()
				|| Math.abs(step.sourcePos().getX() - step.blockPos().getX())
						+ Math.abs(step.sourcePos().getZ() - step.blockPos().getZ()) != 1
				|| step.standPos().getY() <= actor.getY()
				|| liveTarget.getY() < step.standPos().getY() + 2) {
			return false;
		}
		return hop.landing().getY() < hop.launch().getY();
	}

	/** Only a standalone descent yields: a multi-hop route might climb later. */
	static boolean pendingUphillStepOutranksParkourDescent(TerrainAction step, BlockPos actor,
			BlockPos liveTarget, AutonomousParkourPlanner.Route route) {
		return route != null && route.hops().size() == 1
				&& pendingUphillStepOutranksParkourDescent(step, actor, liveTarget, route.first());
	}

	private boolean retainCertifiedUphillStepOverParkour(ServerWorld world, TraversalObjective next,
			AutonomousParkourPlanner.Route route, long now) {
		return route != null && route.hops().size() == 1
				&& retainCertifiedUphillStepOverParkour(world, next, route.first(), now);
	}

	private boolean retainCertifiedUphillStepOverParkour(ServerWorld world, TraversalObjective next,
			PlayerParkourTrail.Link hop, long now) {
		return pendingUphillStepOutranksParkourDescent(
				this.pendingAction, this.mob.getBlockPos(), next.position(), hop)
				&& this.plannedRouteReserved && this.pendingConstructionObjective != null
				&& next.target() instanceof PlayerEntity player
				&& this.mob.getTarget() == player && this.mob.isValidLiveTarget(player)
				&& player.getBlockPos().equals(next.position())
				&& canRetainLocalConstruction(next)
				&& CrossedWorldModificationPolicy.isMobWorldModificationAllowed(world)
				&& terrainContextValid(now) && pendingStepSnapshotStillCurrent(world)
				&& refreshPlannedRouteReservation();
	}

	/** An approach may defer the usual snapshot scan; do not protect stale construction over a hop. */
	private boolean pendingStepSnapshotStillCurrent(ServerWorld world) {
		if (this.taskTerrain.isEmpty()) {
			return false;
		}
		for (Map.Entry<BlockPos, BlockState> entry : this.taskTerrain.entrySet()) {
			if (!world.isChunkLoaded(new ChunkPos(entry.getKey()).toLong())
					|| !world.getBlockState(entry.getKey()).equals(entry.getValue())) {
				return false;
			}
		}
		return true;
	}

	/** @param allowPlanning false continues only a retained route and never starts a fresh search. */
	private boolean tryStartAutonomousParkour(ServerWorld world, TraversalObjective next, long now, boolean allowPlanning) {
		BlockPos launch = resolveParkourLaunch(this.mob.getX(), this.mob.getY(), this.mob.getZ(),
				Math.max(0.1D, this.mob.getWidth() * 0.5D - 0.01D),
				feet -> isSafeParkourStand(world, feet),
				feet -> CrossedTerrainGeometry.findStandY(world, feet, this.mob.getWidth()));
		if (launch == null) {
			this.parkourRoute.clear();
			return false;
		}
		BlockPos pursuitTarget = predictedPursuitTarget(next, now);
		Vec3d pursuitVelocity = this.parkourTargetMotion.velocity(now);
		Vec3d retentionVelocity = retainedParkourTargetVelocity(this.parkourTargetMotion, now);
		ParkourProbeBounds probed = new ParkourProbeBounds(launch);
		AutonomousParkourPlanner.View view = createAutonomousParkourView(world, now, probed);

		// Continue the committed route without a new search while it still leads toward the
		// player. The retained hop is rebuilt from Named's real stand and revalidated live.
		java.util.UUID pursuitTargetId = next.target() instanceof PlayerEntity player ? player.getUuid() : null;
		ParkourRouteCommitment.Retention retention = this.parkourRoute.retain(
				launch, pursuitTarget, pursuitTargetId, retentionVelocity, now);

		if (retention.kind() == ParkourRouteCommitment.Kind.RETAIN) {
			if (commitAutonomousHop(world, view, launch, retention.nextHop(), now,
					"source=RETAINED remaining=" + this.parkourRoute.remainingHops()
							+ " predicted=" + pursuitTarget.toShortString())) {
				this.parkourRoute.onHopStarted(now, pursuitTarget);
				this.autonomousParkourRetainedHops++;
				return true;
			}
			retention = ParkourRouteCommitment.Retention.replan("retained-hop-invalid");
		}
		if (retention.kind() == ParkourRouteCommitment.Kind.REPLAN) {
			logAutonomousRoute("REPLAN", launch, pursuitTarget, now, "reason=" + retention.reason());
			this.parkourRoute.clear();
		}
		if (!allowPlanning) {
			return false;
		}

			// A negative result is reused only while Named's stand, the pursuit target, and every
			// block in the region that search probed are unchanged. Terrain that appears before a
			// reversible construction commits therefore still gets a fresh search on that probe.
			if (isRecentFailedParkourPlan(world, launch, pursuitTarget, now)) {
				return false;
			}
		this.autonomousParkourRoutePlans++;
		AutonomousParkourPlanner.Request request = AutonomousParkourPlanner.Request.of(launch, pursuitTarget, now)
				.withMaxHops(this.mob.getParkourPlanHops())
				.withRejected(link -> isRejectedAutonomousParkour(link, now)
						|| this.parkourCycleGuard.rejects(link, pursuitTargetId, pursuitTarget, now))
				.withDiscouraged(link -> isImmediateAutonomousParkourReverse(this.lastCompletedAutonomousParkour, link))
				.withDemonstratedStands(demonstratedParkourStands(now));
		AutonomousParkourPlanner.Route route = AutonomousParkourPlanner.planRouteOrdinaryFirst(view, request)
				.orElse(null);
		if (route == null) {
			logAutonomousRoute("NO_ROUTE", launch, pursuitTarget, now, "planner-empty");
			noteFailedParkourPlan(world, launch, pursuitTarget, now, probed);
			return false;
		}
		if (retainCertifiedUphillStepOverParkour(world, next, route, now)) {
			logAutonomousRoute("DEFERRED", launch, pursuitTarget, now,
					"pending-certified-uphill-step-outranks-lower-parkour");
			return false;
		}
		if (!commitAutonomousHop(world, view, launch, route.first(), now, describeRoute(route, next))) {
			logAutonomousRoute("REJECTED", launch, pursuitTarget, now, "commit-failed " + describeRoute(route, next));
			noteFailedParkourPlan(world, launch, pursuitTarget, now, probed);
			return false;
		}
		this.parkourRoute.commit(route, pursuitTargetId, pursuitVelocity, now);
		clearFailedParkourPlan();
		return true;
	}

	/** A read-only world-backed planner view shared by normal parkour and Phase 1A probes. */
	private AutonomousParkourPlanner.View createAutonomousParkourView(
			ServerWorld world, long now, ParkourProbeBounds probed) {
		return new AutonomousParkourPlanner.View() {
			@Override
			public boolean safeStand(BlockPos feet) {
				probed.include(feet);
				return isSafeParkourStand(world, feet);
			}

			@Override
			public boolean jumpClear(BlockPos source, BlockPos landing) {
				probed.include(source);
				probed.include(landing);
				PlayerParkourTrail.Link candidate = syntheticParkourLink(source, landing, now);
				return isParkourLinkPhysicallyValid(world, candidate, PlayerParkourReplay.takeoffEdge(candidate));
			}

			@Override
			public boolean runUpClear(BlockPos from, BlockPos to, java.util.function.Predicate<BlockPos> cachedSafeStand) {
				probed.include(from);
				probed.include(to);
				return isParkourRunUpCorridorClear(world, from, to);
			}

			@Override
			public boolean firstHopExecutable(BlockPos stand, PlayerParkourTrail.Link planned) {
				probed.include(stand);
				if (planned != null) {
					probed.include(planned.launch());
					probed.include(planned.landing());
				}
				return isAutonomousHopGeometryExecutable(world, this, stand, planned, now);
			}
		};
	}

	static Vec3d retainedParkourTargetVelocity(PursuitTargetPredictor predictor, long now) {
		return predictor == null ? Vec3d.ZERO : predictor.recentVelocity(now);
	}

	/**
	 * Starts one planned hop from Named's real stand: a jump straight from here when that is a valid
	 * takeoff for the planned landing, otherwise a run-up to the planned takeoff edge first. Both the
	 * run-up support and the jump corridor are revalidated against the live world.
	 */
	private boolean commitAutonomousHop(
			ServerWorld world,
			AutonomousParkourPlanner.View view,
			BlockPos stand,
			PlayerParkourTrail.Link planned,
			long now,
			String detail) {
		if (planned == null) {
			return false;
		}
		PlayerParkourTrail.Link direct = AutonomousParkourPlanner.hopFrom(view, stand, planned.landing(), now, false)
				.filter(link -> !isRejectedAutonomousParkour(link, now))
				.orElse(null);
		if (direct != null) {
			// Standing behind the takeoff center, Named first steps to the edge on its own cell.
			return commitParkourReplay(world, direct, now, true, true, false, detail);
		}
		if (planned.launch().equals(stand)
				|| !view.runUpClear(stand, planned.launch(), view::safeStand)) {
			return false;
		}
		boolean extendedRunUp = Math.max(
				Math.abs(stand.getX() - planned.launch().getX()),
				Math.abs(stand.getZ() - planned.launch().getZ())) >= AutonomousParkourPlanner.MIN_EXTENDED_RUN_UP;
		PlayerParkourTrail.Link runUp = AutonomousParkourPlanner.hopFrom(
				view, planned.launch(), planned.landing(), now, extendedRunUp, true)
				.filter(link -> !isRejectedAutonomousParkour(link, now))
				.orElse(null);
		return runUp != null && commitParkourReplay(world, runUp, now, true, true, extendedRunUp, detail);
	}

	/** Same geometry gate as commitAutonomousHop, but without mutating replay/route state. */
	private boolean isAutonomousHopGeometryExecutable(
			ServerWorld world,
			AutonomousParkourPlanner.View view,
			BlockPos stand,
			PlayerParkourTrail.Link planned,
			long now) {
		if (planned == null) {
			return false;
		}
		PlayerParkourTrail.Link direct = AutonomousParkourPlanner.hopFrom(view, stand, planned.landing(), now, false)
				.filter(link -> !isRejectedAutonomousParkour(link, now))
				.orElse(null);
		if (direct != null) {
			return canCommitParkourReplayGeometry(world, direct, now, true, false);
		}
		if (planned.launch().equals(stand)
				|| !view.runUpClear(stand, planned.launch(), view::safeStand)) {
			return false;
		}
		boolean extendedRunUp = Math.max(
				Math.abs(stand.getX() - planned.launch().getX()),
				Math.abs(stand.getZ() - planned.launch().getZ())) >= AutonomousParkourPlanner.MIN_EXTENDED_RUN_UP;
		PlayerParkourTrail.Link runUp = AutonomousParkourPlanner.hopFrom(
				view, planned.launch(), planned.landing(), now, extendedRunUp, true)
				.filter(link -> !isRejectedAutonomousParkour(link, now))
				.orElse(null);
		return runUp != null && canCommitParkourReplayGeometry(world, runUp, now, true, extendedRunUp);
	}

	private boolean canCommitParkourReplayGeometry(
			ServerWorld world,
			PlayerParkourTrail.Link link,
			long now,
			boolean runUp,
			boolean extendedRunUp) {
		boolean runUpClear = runUp && isParkourRunUpClear(world, link);
		Vec3d actor = new Vec3d(this.mob.getX(), 0.0D, this.mob.getZ());
		Vec3d validationOrigin = parkourValidationOrigin(link, runUp, runUpClear, actor);
		boolean valid = isParkourLinkPhysicallyValid(world, link, validationOrigin);
		double launchStandY = CrossedTerrainGeometry.findStandY(world, link.launch(), this.mob.getWidth());
		double landingStandY = CrossedTerrainGeometry.findStandY(world, link.landing(), this.mob.getWidth());
		PlayerParkourReplay.Decision decision = new PlayerParkourReplay().start(
				link, now, this.mob.getX(), this.mob.getY(), this.mob.getZ(), this.mob.isOnGround(), valid,
				runUpClear, extendedRunUp, launchStandY, landingStandY);
		return decision == PlayerParkourReplay.Decision.TAKEOFF
				|| decision == PlayerParkourReplay.Decision.APPROACH;
	}

	static Vec3d parkourValidationOrigin(
			PlayerParkourTrail.Link link,
			boolean runUp,
			boolean runUpClear,
			Vec3d actor) {
		return runUp && runUpClear ? PlayerParkourReplay.takeoffEdge(link) : actor;
	}

	/** Named is still on the straight supported strip between its stand and the takeoff edge. */
	private boolean isParkourRunUpClear(ServerWorld world, PlayerParkourTrail.Link link) {
		return Double.isFinite(parkourRunUpSupportFloor(world, link));
	}

	/**
	 * Lowest world-proven support surface on the remaining live run-up, or NaN when that run-up is
	 * not clear. Replay judges a fall against this real support rather than the last grounded tick.
	 */
	private double parkourRunUpSupportFloor(ServerWorld world, PlayerParkourTrail.Link link) {
		BlockPos stand = resolveParkourLaunch(this.mob.getX(), this.mob.getY(), this.mob.getZ(),
				Math.max(0.1D, this.mob.getWidth() * 0.5D - 0.01D),
				feet -> isSafeParkourStand(world, feet),
				feet -> CrossedTerrainGeometry.findStandY(world, feet, this.mob.getWidth()));
		if (stand == null || link == null) {
			return Double.NaN;
		}
		Vec3d edge = PlayerParkourReplay.takeoffEdge(link);
		List<BlockPos> cells = AutonomousParkourPlanner.runUpCells(
				this.mob.getX(), this.mob.getZ(), edge.x, edge.z, stand.getY());
		double previousStandY = Double.NaN;
		double minStandY = Double.POSITIVE_INFINITY;
		double maxStandY = Double.NEGATIVE_INFINITY;
		Map<BlockPos, Double> supportStandYs = new HashMap<>();
		for (BlockPos cell : cells) {
			if (!isSafeParkourStand(world, cell)) {
				return Double.NaN;
			}
			double standY = CrossedTerrainGeometry.findStandY(world, cell, this.mob.getWidth());
			if (!Double.isFinite(standY)
					|| Double.isFinite(previousStandY)
							&& !runUpSupportStepReachable(previousStandY, standY, this.mob.getStepHeight())) {
				return Double.NaN;
			}
			previousStandY = standY;
			minStandY = Math.min(minStandY, standY);
			maxStandY = Math.max(maxStandY, standY);
			supportStandYs.put(cell, standY);
		}
		// Mid run-up the center can already be over a lower step while the footprint still rests on
		// the higher support behind it. That support is real floor under the body, not an obstacle;
		// only safe stands actually under the current footprint and step-reachable from the path qualify.
		double halfWidth = Math.max(0.1D, this.mob.getWidth() * 0.5D - 0.01D);
		double firstStandY = supportStandYs.get(cells.getFirst());
		for (int cellX : new int[] {(int) Math.floor(this.mob.getX() - halfWidth), (int) Math.floor(this.mob.getX() + halfWidth)}) {
			for (int cellZ : new int[] {(int) Math.floor(this.mob.getZ() - halfWidth), (int) Math.floor(this.mob.getZ() + halfWidth)}) {
				BlockPos footprint = new BlockPos(cellX, stand.getY(), cellZ);
				if (supportStandYs.containsKey(footprint) || !isSafeParkourStand(world, footprint)) {
					continue;
				}
				double standY = CrossedTerrainGeometry.findStandY(world, footprint, this.mob.getWidth());
				if (Double.isFinite(standY) && runUpSupportStepReachable(standY, firstStandY, this.mob.getStepHeight())) {
					minStandY = Math.min(minStandY, standY);
					maxStandY = Math.max(maxStandY, standY);
					supportStandYs.put(footprint, standY);
				}
			}
		}
		return isExactParkourRunUpBodySweepClear(
				world, this.mob.getX(), this.mob.getZ(), edge.x, edge.z,
				minStandY, maxStandY, supportStandYs) ? minStandY : Double.NaN;
	}

	/**
	 * Live run-up validation: exact entered stand cells provide continuous support while sampled
	 * full-body poses prove that a diagonal/sideways center path does not clip adjacent crown blocks.
	 */
	private boolean isParkourRunUpCorridorClear(ServerWorld world, BlockPos from, BlockPos to) {
		List<BlockPos> cells = AutonomousParkourPlanner.runUpCells(from, to);
		if (cells.isEmpty()) {
			return false;
		}
		double previousStandY = Double.NaN;
		double minStandY = Double.POSITIVE_INFINITY;
		double maxStandY = Double.NEGATIVE_INFINITY;
		Map<BlockPos, Double> supportStandYs = new HashMap<>();
		for (BlockPos cell : cells) {
			if (!isSafeParkourStand(world, cell)) {
				return false;
			}
			double standY = CrossedTerrainGeometry.findStandY(world, cell, this.mob.getWidth());
			if (!Double.isFinite(standY)
					|| Double.isFinite(previousStandY)
							&& !runUpSupportStepReachable(previousStandY, standY, this.mob.getStepHeight())) {
				return false;
			}
			previousStandY = standY;
			minStandY = Math.min(minStandY, standY);
			maxStandY = Math.max(maxStandY, standY);
			supportStandYs.put(cell, standY);
		}
		return isExactParkourRunUpBodySweepClear(world, from, to, minStandY, maxStandY, supportStandYs);
	}

	private boolean isExactParkourRunUpBodySweepClear(
			ServerWorld world, BlockPos from, BlockPos to, double minStandY, double maxStandY,
			Map<BlockPos, Double> supportStandYs) {
		return isExactParkourRunUpBodySweepClear(world,
				from.getX() + 0.5D, from.getZ() + 0.5D, to.getX() + 0.5D, to.getZ() + 0.5D,
				minStandY, maxStandY, supportStandYs);
	}

	private boolean isExactParkourRunUpBodySweepClear(
			ServerWorld world, double fromX, double fromZ, double toX, double toZ,
			double minStandY, double maxStandY, Map<BlockPos, Double> supportStandYs) {
		if (!Double.isFinite(minStandY) || !Double.isFinite(maxStandY)) {
			return false;
		}
		double halfWidth = Math.max(0.1D, this.mob.getWidth() * 0.5D - 0.01D);
		double height = Math.max(1.0D, this.mob.getHeight() - 0.02D);
		int minX = (int) Math.floor(Math.min(fromX, toX) - halfWidth);
		int maxX = (int) Math.floor(Math.max(fromX, toX) + halfWidth);
		int minZ = (int) Math.floor(Math.min(fromZ, toZ) - halfWidth);
		int maxZ = (int) Math.floor(Math.max(fromZ, toZ) + halfWidth);
		int minY = (int) Math.floor(minStandY + 0.01D);
		int maxY = (int) Math.floor(maxStandY + height);
		for (int x = minX; x <= maxX; x++) {
			for (int y = minY; y <= maxY; y++) {
				for (int z = minZ; z <= maxZ; z++) {
					BlockPos pos = new BlockPos(x, y, z);
					for (Box local : world.getBlockState(pos).getCollisionShape(world, pos).getBoundingBoxes()) {
						Box collision = local.offset(x, y, z);
						Double supportTop = supportStandYs == null ? null : supportStandYs.get(pos.up());
						// Only the proven support beneath a traversed center cell is exempt as floor/step
						// geometry. A path-global height exemption can hide an adjacent low obstacle.
						if (supportTop != null && collision.maxY <= supportTop + 1.0E-6D) {
							continue;
						}
						if (collision.maxY <= minStandY + 1.0E-6D
								|| collision.minY >= maxStandY + height) {
							continue;
						}
				if (runUpSweepIntersectsAtLocalHeight(
						world, fromX, fromZ, toX, toZ, halfWidth, height, collision, supportStandYs)) {
					return false;
				}
					}
				}
			}
		}
			return true;
		}

		private static boolean runUpSweepIntersectsAtLocalHeight(
				ServerWorld world,
				double fromX, double fromZ, double toX, double toZ,
				double halfWidth, double height, Box collision, Map<BlockPos, Double> supportStandYs) {
			if (world == null || collision == null || supportStandYs == null || supportStandYs.isEmpty()
					|| halfWidth < 0.0D || height <= 0.0D) {
				return false;
			}
			double dx = toX - fromX;
			double dz = toZ - fromZ;
			double[] obstacleInterval = {0.0D, 1.0D};
			if (!clipRunUpAxis(fromX, dx, collision.minX - halfWidth, collision.maxX + halfWidth, obstacleInterval)
					|| !clipRunUpAxis(fromZ, dz, collision.minZ - halfWidth, collision.maxZ + halfWidth, obstacleInterval)) {
				return false;
			}

			List<double[]> supportIntervals = new java.util.ArrayList<>();
			List<Double> breakpoints = new java.util.ArrayList<>();
			breakpoints.add(obstacleInterval[0]);
			breakpoints.add(obstacleInterval[1]);
			for (Map.Entry<BlockPos, Double> entry : supportStandYs.entrySet()) {
				BlockPos cell = entry.getKey();
				double standY = entry.getValue();
				if (cell == null || !Double.isFinite(standY)) {
					continue;
				}

				BlockPos floorPos = cell.down();
				for (Box localSupport : world.getBlockState(floorPos)
						.getCollisionShape(world, floorPos).getBoundingBoxes()) {
					Box support = localSupport.offset(floorPos.getX(), floorPos.getY(), floorPos.getZ());
					if (Math.abs(support.maxY - standY) > 1.0E-6D) {
						continue;
					}
					double[] interval = {0.0D, 1.0D};
					if (!clipRunUpAxis(fromX, dx, support.minX - halfWidth, support.maxX + halfWidth, interval)
							|| !clipRunUpAxis(fromZ, dz, support.minZ - halfWidth, support.maxZ + halfWidth, interval)) {
						continue;
					}
					double start = Math.max(interval[0], obstacleInterval[0]);
					double end = Math.min(interval[1], obstacleInterval[1]);
					if (start > end) {
						continue;
					}
					supportIntervals.add(new double[] {start, end, standY});
					breakpoints.add(start);
					breakpoints.add(end);
				}
			}
			if (supportIntervals.isEmpty()) {
				return true;
			}
			// Swept intervals are subtractions of large world coordinates. At far world
			// positions a mathematically shared face can acquire slightly different
			// double endpoints for its support and adjacent flush obstacle, falsely
			// manufacturing a tiny unsupported interval. Tolerate only the coordinate's
			// measured ULP in the *parametric* sweep, not a fixed world-space gap.
			double coordinateMagnitude = Math.max(
					Math.max(Math.abs(fromX), Math.abs(toX)),
					Math.max(Math.abs(fromZ), Math.abs(toZ)));
			double sweepPrecision = 8.0D * Math.ulp(coordinateMagnitude)
					/ Math.max(1.0D, Math.max(Math.abs(dx), Math.abs(dz)));

			// Support overlap changes only at these exact interval boundaries. At each boundary and
			// each open interval between them, the body rides the highest proven support top actually
			// under its footprint. Partial-shape blocks such as stairs therefore raise the body only
			// over their real top-bearing collision footprint, not merely on logical-cell overlap.
			breakpoints.sort(Double::compare);
			for (int point = 0; point < breakpoints.size(); point++) {
				double t = breakpoints.get(point);
				if (runUpCollisionIntersectsAtSupportHeight(t, height, collision, supportIntervals,
						sweepPrecision)) {
					return true;
				}
				if (point + 1 < breakpoints.size() && breakpoints.get(point + 1) > t) {
					double mid = (t + breakpoints.get(point + 1)) * 0.5D;
					if (runUpCollisionIntersectsAtSupportHeight(
							mid, height, collision, supportIntervals, sweepPrecision)) {
						return true;
					}
				}
			}
			return false;
		}

		static boolean runUpCollisionIntersectsAtSupportHeight(
				double t, double height, Box collision, List<double[]> supportIntervals,
				double sweepPrecision) {
			double standY = Double.NEGATIVE_INFINITY;
			for (double[] interval : supportIntervals) {
				if (t >= interval[0] - sweepPrecision && t <= interval[1] + sweepPrecision) {
					standY = Math.max(standY, interval[2]);
				}
			}
			if (!Double.isFinite(standY)) {
				return true;
			}
			return collision.maxY > standY + 1.0E-6D && collision.minY < standY + height;
		}

		static boolean runUpSweepIntersects(
			double fromX, double fromZ, double toX, double toZ, double halfWidth, Box collision) {
		if (collision == null || halfWidth < 0.0D) {
			return false;
		}
		double minX = collision.minX - halfWidth;
		double maxX = collision.maxX + halfWidth;
		double minZ = collision.minZ - halfWidth;
		double maxZ = collision.maxZ + halfWidth;
		double dx = toX - fromX;
		double dz = toZ - fromZ;
		double[] interval = {0.0D, 1.0D};
		return clipRunUpAxis(fromX, dx, minX, maxX, interval)
				&& clipRunUpAxis(fromZ, dz, minZ, maxZ, interval);
	}

	private static boolean clipRunUpAxis(double origin, double delta, double min, double max, double[] interval) {
		if (Math.abs(delta) < 1.0E-12D) {
			return origin >= min && origin <= max;
		}
		double first = (min - origin) / delta;
		double second = (max - origin) / delta;
		if (first > second) {
			double swap = first;
			first = second;
			second = swap;
		}
		interval[0] = Math.max(interval[0], first);
		interval[1] = Math.min(interval[1], second);
		return interval[0] <= interval[1];
	}

	static boolean runUpSupportStepReachable(double fromY, double toY, double maxStepHeight) {
		return Double.isFinite(fromY) && Double.isFinite(toY) && maxStepHeight >= 0.0D
				&& Math.abs(toY - fromY) <= maxStepHeight + 1.0E-6D;
	}

	static boolean sampleRunUpBodyPath(
			BlockPos from,
			BlockPos to,
			double maxStep,
			java.util.function.BiPredicate<Double, Double> poseClear) {
		if (from == null || to == null || poseClear == null || from.getY() != to.getY() || maxStep <= 0.0D) {
			return false;
		}
		double fromX = from.getX() + 0.5D;
		double fromZ = from.getZ() + 0.5D;
		double toX = to.getX() + 0.5D;
		double toZ = to.getZ() + 0.5D;
		return sampleRunUpBodyPath(fromX, fromZ, toX, toZ, maxStep, poseClear);
	}

	static boolean sampleRunUpBodyPath(
			double fromX, double fromZ, double toX, double toZ, double maxStep,
			java.util.function.BiPredicate<Double, Double> poseClear) {
		if (poseClear == null || maxStep <= 0.0D) {
			return false;
		}
		double span = Math.hypot(toX - fromX, toZ - fromZ);
		int samples = Math.max(1, (int) Math.ceil(span / maxStep));
		for (int sample = 0; sample <= samples; sample++) {
			double t = (double) sample / samples;
			double x = fromX + (toX - fromX) * t;
			double z = fromZ + (toZ - fromZ) * t;
			if (!poseClear.test(x, z)) {
				return false;
			}
		}
		return true;
	}

	/** Where the pursuit is heading: the player's predicted intercept point, else the live objective. */
	private BlockPos predictedPursuitTarget(TraversalObjective next, long now) {
		BlockPos predicted = next.target() instanceof PlayerEntity
				? this.parkourTargetMotion.predict(this.mob.getPos(), now)
				: null;
		return predicted != null ? predicted : next.position();
	}

	private Set<BlockPos> demonstratedParkourStands(long now) {
		Set<BlockPos> stands = new HashSet<>();
		for (PlayerParkourTrail.Link link : witnessedParkourLinks(now)) {
			stands.add(link.launch());
			stands.add(link.landing());
		}
		return stands;
	}

	private boolean isRecentFailedParkourPlan(ServerWorld world, BlockPos launch, BlockPos target, long now) {
		return now < this.failedParkourPlanUntil
				&& launch.equals(this.failedParkourPlanLaunch)
				&& this.failedParkourPlanTarget != null
				&& squaredBlockDistance(target, this.failedParkourPlanTarget) <= FAILED_PARKOUR_PLAN_TARGET_DRIFT_SQUARED
				&& this.failedParkourPlanRegionMin != null
				&& ParkourTerrainRevision.revision(world, this.failedParkourPlanRegionMin, this.failedParkourPlanRegionMax)
						== this.failedParkourPlanTerrainRevision
				&& loadedChunks(world, this.failedParkourPlanRegionMin, this.failedParkourPlanRegionMax)
						== this.failedParkourPlanLoadedChunks;
	}

	private void noteFailedParkourPlan(
			ServerWorld world, BlockPos launch, BlockPos target, long now, ParkourProbeBounds probed) {
		this.failedParkourPlanLaunch = launch.toImmutable();
		this.failedParkourPlanTarget = target.toImmutable();
		this.failedParkourPlanUntil = now + this.mob.getParkourReplanTicks();
		// Stand probes read the floor below; jump arcs and run-up bodies reach about three blocks above.
		this.failedParkourPlanRegionMin = probed.min().add(-2, -1, -2);
		this.failedParkourPlanRegionMax = probed.max().add(2, 4, 2);
		this.failedParkourPlanTerrainRevision = ParkourTerrainRevision.revision(
				world, this.failedParkourPlanRegionMin, this.failedParkourPlanRegionMax);
		this.failedParkourPlanLoadedChunks = loadedChunks(
				world, this.failedParkourPlanRegionMin, this.failedParkourPlanRegionMax);
	}

	private void clearFailedParkourPlan() {
		this.failedParkourPlanLaunch = null;
		this.failedParkourPlanTarget = null;
		this.failedParkourPlanUntil = Long.MIN_VALUE;
		this.failedParkourPlanRegionMin = null;
		this.failedParkourPlanRegionMax = null;
		this.failedParkourPlanTerrainRevision = 0L;
		this.failedParkourPlanLoadedChunks = 0;
	}

	private static int loadedChunks(ServerWorld world, BlockPos min, BlockPos max) {
		int loaded = 0;
		for (int chunkX = min.getX() >> 4; chunkX <= max.getX() >> 4; chunkX++) {
			for (int chunkZ = min.getZ() >> 4; chunkZ <= max.getZ() >> 4; chunkZ++) {
				if (world.isChunkLoaded(ChunkPos.toLong(chunkX, chunkZ))) {
					loaded++;
				}
			}
		}
		return loaded;
	}

	/** Inclusive bounding box of every cell one parkour search asked the world about. */
	private static final class ParkourProbeBounds {
		private int minX;
		private int minY;
		private int minZ;
		private int maxX;
		private int maxY;
		private int maxZ;

		private ParkourProbeBounds(BlockPos origin) {
			this.minX = origin.getX();
			this.maxX = origin.getX();
			this.minY = origin.getY();
			this.maxY = origin.getY();
			this.minZ = origin.getZ();
			this.maxZ = origin.getZ();
		}

		private void include(BlockPos pos) {
			if (pos == null) {
				return;
			}
			this.minX = Math.min(this.minX, pos.getX());
			this.minY = Math.min(this.minY, pos.getY());
			this.minZ = Math.min(this.minZ, pos.getZ());
			this.maxX = Math.max(this.maxX, pos.getX());
			this.maxY = Math.max(this.maxY, pos.getY());
			this.maxZ = Math.max(this.maxZ, pos.getZ());
		}

		private BlockPos min() {
			return new BlockPos(this.minX, this.minY, this.minZ);
		}

		private BlockPos max() {
			return new BlockPos(this.maxX, this.maxY, this.maxZ);
		}
	}

	private static String describeRoute(AutonomousParkourPlanner.Route route, TraversalObjective next) {
		StringBuilder landings = new StringBuilder();
		for (PlayerParkourTrail.Link hop : route.hops()) {
			if (!landings.isEmpty()) {
				landings.append(" > ");
			}
			landings.append(hop.landing().toShortString());
		}
		return "source=PLANNED route=[" + landings + "] value=" + String.format(java.util.Locale.ROOT, "%.2f", route.value())
				+ " predicted=" + route.target().toShortString() + " live=" + next.position().toShortString()
				+ " checks=" + route.standChecks() + "/" + route.jumpChecks();
	}

	private boolean commitParkourReplay(
			ServerWorld world,
			PlayerParkourTrail.Link link,
			long now,
			boolean autonomous) {
		return commitParkourReplay(world, link, now, autonomous, false, false, null);
	}

	private boolean commitParkourReplay(
			ServerWorld world,
			PlayerParkourTrail.Link link,
			long now,
			boolean autonomous,
			boolean runUp,
			boolean extendedRunUp,
			String autonomousDetail) {
		boolean runUpClear = runUp && isParkourRunUpClear(world, link);
		Vec3d validationOrigin = parkourValidationOrigin(
				link, runUp, runUpClear, new Vec3d(this.mob.getX(), 0.0D, this.mob.getZ()));
		boolean valid = isParkourLinkPhysicallyValid(world, link, validationOrigin);
		double launchStandY = CrossedTerrainGeometry.findStandY(world, link.launch(), this.mob.getWidth());
		double landingStandY = CrossedTerrainGeometry.findStandY(world, link.landing(), this.mob.getWidth());
		PlayerParkourReplay.Decision decision = this.parkourReplay.start(
				link, now, this.mob.getX(), this.mob.getY(), this.mob.getZ(), this.mob.isOnGround(), valid,
				runUpClear, extendedRunUp, launchStandY, landingStandY);
		if (decision != PlayerParkourReplay.Decision.TAKEOFF && decision != PlayerParkourReplay.Decision.APPROACH) {
			return false;
		}

		this.activeParkourAutonomous = autonomous;
		this.activeCompletedStepReplay = false;
		this.activeParkourValidationOrigin = validationOrigin;
		syncParkourSprint();
		if (autonomous) {
			this.autonomousParkourStarts++;
			if (decision == PlayerParkourReplay.Decision.APPROACH) {
				this.autonomousParkourRunUps++;
			}
		} else {
			// Following the player's demonstrated jump replaces any autonomous route intent.
			this.parkourRoute.clear();
		}
		clearTerminalEdgeHold();
		cancelTerrainTask(autonomous ? "autonomous-parkour-start" : "parkour-replay-start");
		stopOwnedPath();
		// Keep fresh failure evidence while parkour is unresolved. Active replay short-circuits
		// terrain planning, COMPLETE clears the evidence, and ABORT can reuse the earlier failure
		// after the mandatory same-tick fresh probe instead of waiting through another gate.
		this.arrived = false;
		this.nextProbeAt = 0L;
				if (decision == PlayerParkourReplay.Decision.APPROACH) {
					steerParkourRunUp(link);
					logParkourReplay("APPROACH", link, now);
				} else {
					if (tryParkourTakeoff(link)) {
						logParkourReplay("TAKEOFF", link, now);
					} else if (!this.parkourReplay.isActive()) {
						return false;
					} else {
						logParkourReplay("ALIGN", link, now);
					}
			}
		if (autonomous) {
			logAutonomousParkour("SELECTED", link, now, autonomousDetail);
		}
		return true;
	}

	private boolean tickActiveParkourReplay() {
		boolean wasRunningUp = this.parkourReplay.isRunningUp();
		if (!(this.mob.getWorld() instanceof ServerWorld world)
				|| this.mob.getArchetype() != CrossedArchetype.NAMED_CREW
				|| !(this.mob.getTarget() instanceof PlayerEntity player)
				|| !this.mob.isValidLiveTarget(player)) {
			if (wasRunningUp) {
				stopParkourRunUpMotion();
			}
			this.parkourReplay.reset();
			this.activeCompletedStepReplay = false;
			this.activeParkourAutonomous = false;
			this.activeParkourValidationOrigin = null;
			this.parkourRoute.clear();
			return false;
		}

		observeParkourPlayer(player, world);
		PlayerParkourTrail.Link link = this.parkourReplay.activeLink();
		boolean autonomous = this.activeParkourAutonomous;
		boolean runningUp = this.parkourReplay.isRunningUp();
		long now = world.getTime();
		// Replay runs before tickV3Route and V3 does not own a legacy parkourRoute.
		// RUN_UP can cross a fractional step. TAKEOFF may be a grounded heading
		// adjustment or an already issued jump, even before the first AIRBORNE tick.
		boolean staleV3 = this.v3RoutePhysicalActionStarted && !hasV3TargetAuthority(world, player, now);
		if (staleV3 && !this.v3JumpArmed && (runningUp
				|| this.mob.isOnGround() && this.parkourReplay.phase() == PlayerParkourReplay.Phase.TAKEOFF)) {
			stopParkourRunUpMotion();
			this.parkourReplay.reset();
			this.activeParkourAutonomous = false;
			this.activeParkourValidationOrigin = null;
			clearV3Route();
			resetEscalationEvidence();
			this.nextProbeAt = 0L;
			this.arrived = false;
			return false;
		}
		if (autonomous && runningUp) {
			BlockPos predictedTarget = this.parkourTargetMotion.predict(this.mob.getPos(), now);
			if (predictedTarget == null) {
				predictedTarget = player.getBlockPos();
			}
			Vec3d targetVelocity = this.parkourTargetMotion.recentVelocity(now);
			BlockPos runUpStand = resolveActiveParkourRunUpStand(
					this.mob.getX(), this.mob.getY(), this.mob.getZ(),
					Math.max(0.1D, this.mob.getWidth() * 0.5D - 0.01D),
					feet -> isSafeParkourStand(world, feet),
					feet -> CrossedTerrainGeometry.findStandY(world, feet, this.mob.getWidth()));
			ParkourRouteCommitment.Retention runUpRetention = this.parkourRoute.reconsiderActiveRunUp(
					runUpStand, predictedTarget, player.getUuid(), targetVelocity, link, now);
			if (runUpRetention.kind() == ParkourRouteCommitment.Kind.REPLAN) {
				logAutonomousRoute("REPLAN", this.mob.getBlockPos(), predictedTarget, now,
						"reason=" + runUpRetention.reason() + " phase=APPROACH");
				stopParkourRunUpMotion();
					this.parkourReplay.reset();
					this.activeParkourAutonomous = false;
					this.activeParkourValidationOrigin = null;
					this.parkourRoute.clear();
				this.nextProbeAt = 0L;
				this.arrived = false;
				return false;
			}
		}
		double runUpSupportFloorY = runningUp ? parkourRunUpSupportFloor(world, link) : Double.NaN;
		boolean linkValid = isParkourLinkPhysicallyValid(world, link, this.activeParkourValidationOrigin);
		double liveLaunchStandY = CrossedTerrainGeometry.findStandY(world, link.launch(), this.mob.getWidth());
		double liveLandingStandY = CrossedTerrainGeometry.findStandY(world, link.landing(), this.mob.getWidth());
		BlockPos actualGroundedStand = null;
		double actualGroundedStandY = Double.NaN;
		if (this.mob.isOnGround()) {
			BlockPos actualStand = resolveParkourLaunch(
					this.mob.getX(), this.mob.getY(), this.mob.getZ(),
					Math.max(0.1D, this.mob.getWidth() * 0.5D - 0.01D),
					feet -> isSafeParkourStand(world, feet),
					feet -> CrossedTerrainGeometry.findStandY(world, feet, this.mob.getWidth()));
			if (actualStand != null) {
				actualGroundedStand = actualStand;
				actualGroundedStandY = CrossedTerrainGeometry.findStandY(world, actualStand, this.mob.getWidth());
			}
		}
		PlayerParkourReplay.Decision decision = this.parkourReplay.tick(
				now, this.mob.getX(), this.mob.getY(), this.mob.getZ(), this.mob.isOnGround(),
				linkValid, Double.isFinite(runUpSupportFloorY),
				liveLaunchStandY, liveLandingStandY, actualGroundedStand, actualGroundedStandY, runUpSupportFloorY);
		switch (decision) {
			case APPROACH -> {
				steerParkourRunUp(link);
				return true;
			}
					case TAKEOFF -> {
						boolean tookOff = tryParkourTakeoff(link);
						if (runningUp && tookOff) {
							logParkourReplay("TAKEOFF", link, world.getTime());
						} else if (runningUp && this.parkourReplay.isActive()) {
							logParkourReplay("ALIGN", link, world.getTime());
						}
						return this.parkourReplay.isActive();
			}
			case STEER -> {
				steerParkourReplay(link, false);
				return true;
			}
			case COMPLETE -> {
				logParkourReplay("COMPLETE", link, world.getTime());
			boolean stairCenter = false;
				if (this.activeCompletedStepReplay) {
					this.activeCompletedStepReplay = false;
				stairCenter = armFrontWallStairReplayCenter(world, link, actualGroundedStand, player, now);
					// A real supported touchdown retires the jump before residual
					// horizontal momentum can carry the actor off this narrow step.
					if (this.mob.isOnGround() && this.mob.getBlockPos().equals(link.landing())
							&& overlapsOriginalTerminalSupport(world, link.landing())) {
						stopParkourRunUpMotion();
						this.recentlyGainedStand = link.landing().toImmutable();
						this.recentlyGainedObjective = this.objective;
						this.recentlyGainedAt = now;
					}
				}
			// A stale flight still lands under live geometry/timeout checks, but
			// that old hop is not a visit made in pursuit of the replacement player.
			if (autonomous && !staleV3) {
				this.lastCompletedAutonomousParkour = link;
				if (player instanceof PlayerEntity) {
					BlockPos pursuit = this.parkourTargetMotion.predict(this.mob.getPos(), world.getTime());
					this.parkourCycleGuard.completed(link,
							actualGroundedStand == null ? this.mob.getBlockPos() : actualGroundedStand,
							player.getUuid(),
							pursuit == null ? player.getBlockPos() : pursuit,
							world.getTime());
				}
				this.parkourRoute.onHopCompleted(link.landing(), world.getTime());
					logAutonomousParkour("COMPLETE", link, world.getTime());
				}
					this.activeParkourAutonomous = false;
					this.activeParkourValidationOrigin = null;
				this.progressPosition = this.mob.getPos();
				this.nextProbeAt = 0L;
				this.arrived = false;
				resetEscalationEvidence();
				return stairCenter;
			}
			case ABORT -> {
				this.activeCompletedStepReplay = false;
				logParkourReplay("ABORT", link, world.getTime());
				if (runningUp) {
					stopParkourRunUpMotion();
				}
				if (autonomous) {
					noteAutonomousParkourFailure(link, world.getTime());
					this.parkourRoute.clear();
					logAutonomousParkour("ABORT", link, world.getTime());
				}
					this.activeParkourAutonomous = false;
					this.activeParkourValidationOrigin = null;
				this.nextProbeAt = 0L;
				return false;
			}
			case NONE -> {
				return false;
			}
		}
		return false;
		}

	/**
		 * Phase 3B: both normal and sprint takeoffs first respect vanilla MoveControl's 90-degree
		 * bounded heading step. A sprint jump still uses an exact landing-facing yaw for its single
		 * vanilla sprint impulse, but never snaps across a larger unmodelled turn on the takeoff tick.
		 * A disturbed off-angle approach waits on supported ground before attempting the same
		 * physically predicted jump. No second controller or new movement impulse is introduced.
	 */
	private boolean tryParkourTakeoff(PlayerParkourTrail.Link link) {
		if (link == null) {
			return false;
		}
		if (this.mob.isOnGround()
				&& !CrossedMotionModel.canMoveControlFaceTargetThisTick(
						this.mob.getYaw(),
						link.landing().getX() + 0.5D,
						link.landing().getZ() + 0.5D,
						this.mob.getX(),
						this.mob.getZ())) {
			alignParkourTakeoffHeading(link);
			return false;
		}
			if (!steerParkourReplay(link, true)) {
				// The frozen validation origin was safe, but the exact *live* position
				// may have drifted or its support/collision geometry changed. Neither
				// preserved momentum nor the assisted seed completes from that pose:
				// never fire JumpControl and hope the fall works out.
				abortUncertifiedParkourTakeoff(link);
				return false;
			}
			return true;
	}

	private void abortUncertifiedParkourTakeoff(PlayerParkourTrail.Link link) {
		long now = this.mob.getWorld().getTime();
		logParkourReplay("ABORT_UNCERTIFIED_TAKEOFF", link, now);
		noteAutonomousParkourFailure(link, now);
		if (this.mob.isOnGround()) {
			stopParkourRunUpMotion();
		}
		this.parkourReplay.reset();
		syncParkourSprint();
		this.activeParkourAutonomous = false;
		this.activeParkourValidationOrigin = null;
		this.parkourRoute.clear();
		clearV3Route();
		this.arrived = false;
		this.nextProbeAt = 0L;
	}

	/** Keep the grounded takeoff footprint still while vanilla MoveControl performs its bounded turn. */
	private void alignParkourTakeoffHeading(PlayerParkourTrail.Link link) {
		double landingX = link.landing().getX() + 0.5D;
		double landingZ = link.landing().getZ() + 0.5D;
		Vec3d velocity = this.mob.getVelocity();
		this.mob.getLookControl().lookAt(landingX, link.landing().getY() + 0.8D, landingZ, 30.0F, 30.0F);
		// MOVE_TO still rotates body yaw with speed zero; zeroing only grounded horizontal momentum
		// prevents a disturbed run-up from drifting off a narrow edge while that turn completes.
		this.mob.getMoveControl().moveTo(landingX, this.mob.getY(), landingZ, 0.0D);
		this.mob.setMovementSpeed(0.0F);
		this.mob.setVelocity(0.0D, velocity.y, 0.0D);
	}

		private boolean steerParkourReplay(PlayerParkourTrail.Link link, boolean takeoff) {
			if (link == null) {
				return false;
			}
		double landingX = link.landing().getX() + 0.5D;
		double landingZ = link.landing().getZ() + 0.5D;
		double speed = CrossedMotionModel.parkourCommandedSpeed(this.objective == null ? 0.0D : this.objective.speed());
			this.mob.getLookControl().lookAt(landingX, link.landing().getY() + 0.8D, landingZ, 30.0F, 30.0F);
			this.mob.getMoveControl().moveTo(landingX, link.landing().getY(), landingZ, speed);
			if (takeoff) {
				CrossedMotionModel.Takeoff jump;
				boolean preserveMomentum = false;
				if (this.mob.getWorld() instanceof ServerWorld world) {
					double requestedSpeed = this.objective == null ? 0.0D : this.objective.speed();
					CrossedMotionModel.JumpInput input = CrossedMotionModel.captureParkourJump(
							this.mob, world, link.launch(), link.landing(),
							this.mob.getX(), this.mob.getY(), this.mob.getZ(), requestedSpeed, this.mob.getYaw());
					CrossedMotionModel.TakeoffSelection selection =
							CrossedMotionModel.selectTakeoff(input, this.mob.getVelocity());
					if (!selection.prediction().completes()) {
						return false;
					}
					jump = selection.takeoff();
					preserveMomentum = selection.preservesMomentum();
				} else {
					jump = CrossedMotionModel.takeoff(
							CrossedMotionModel.jumpKind(link.launch(), link.landing()),
							link.landing(), this.mob.getX(), this.mob.getZ(), this.mob.getVelocity().y);
				}
				// 3B: MOVE_TO is already aiming at the landing. On this grounded tick, vanilla
				// MoveControl performs its bounded final turn before JumpControl fires. Do not
				// snap the body directly to the sprint-impulse yaw; the shared motion model
				// predicts the same vanilla tick order after tryParkourTakeoff's heading gate.
				if (!preserveMomentum) {
					// The old assisted seed remains the conservative fallback whenever live momentum is unproven.
					this.mob.setVelocity(jump.preJumpVelocity());
				}
				this.mob.getJumpControl().setActive();
				// A direct takeoff can arm inside commitAutonomousHop, before it returns.
				if (this.v3Route != null) { this.v3JumpArmed = true; }
			}
			return true;
		}

	/**
	 * Sprint belongs to exactly one committed sprint-jump replay: its final run-up, takeoff and airtime.
	 * Any reset, ABORT, COMPLETE, target loss or goal stop clears it; velocity is never touched here.
	 */
	private void syncParkourSprint() {
		PlayerParkourTrail.Link link = this.parkourReplay.activeLink();
		boolean sprint = link != null
				&& CrossedMotionModel.jumpKind(link.launch(), link.landing()) == CrossedMotionModel.JumpKind.SPRINT;
		if (sprint) {
			if (!this.mob.isSprinting()) {
				this.mob.setSprinting(true);
				this.parkourSprinting = true;
			}
		} else if (this.parkourSprinting) {
			this.mob.setSprinting(false);
			this.parkourSprinting = false;
		}
	}

	/** Runs across the crown top to the takeoff cell's forward edge while already facing the landing. */
	private void steerParkourRunUp(PlayerParkourTrail.Link link) {
		if (link == null) {
			return;
		}
		double speed = CrossedMotionModel.parkourCommandedSpeed(this.objective == null ? 0.0D : this.objective.speed());
		Vec3d edge = PlayerParkourReplay.takeoffEdge(link);
		// Vanilla MoveControl jumps when its target is more than a step above Named and within a block.
		// On thin supports the logical feet cell sits ~1 above the real surface, so aim at that surface.
		double surfaceY = CrossedTerrainGeometry.findStandY(this.mob.getWorld(), link.launch(), this.mob.getWidth());
		this.mob.getLookControl().lookAt(
				link.landing().getX() + 0.5D, link.landing().getY() + 0.8D, link.landing().getZ() + 0.5D, 30.0F, 30.0F);
		this.mob.getMoveControl().moveTo(edge.x, Double.isFinite(surfaceY) ? surfaceY : edge.y, edge.z, speed);
	}

	/** Cancels only a grounded reversible run-up command; airborne replay remains atomic. */
	private void stopParkourRunUpMotion() {
		Vec3d velocity = this.mob.getVelocity();
		this.mob.getMoveControl().moveTo(this.mob.getX(), this.mob.getY(), this.mob.getZ(), 0.0D);
		this.mob.setMovementSpeed(0.0F);
		this.mob.setVelocity(0.0D, velocity.y, 0.0D);
	}

	private static PlayerParkourTrail.Link syntheticParkourLink(BlockPos launch, BlockPos landing, long now) {
		double dx = landing.getX() - launch.getX();
		double dz = landing.getZ() - launch.getZ();
		return new PlayerParkourTrail.Link(
				launch.toImmutable(), landing.toImmutable(), now, now,
				dx * dx + dz * dz, landing.getY() - launch.getY());
	}

	private boolean isRejectedAutonomousParkour(PlayerParkourTrail.Link link, long now) {
		return link != null && this.parkourFailures.mayBeRejected(link.launch(), link.landing(), now)
				&& this.mob.getWorld() instanceof ServerWorld world
				&& this.parkourFailures.rejects(link.launch(), link.landing(), now,
						parkourFailureTerrainRevision(world, link));
	}

	private void noteAutonomousParkourFailure(PlayerParkourTrail.Link link, long now) {
		if (link == null) {
			return;
		}
		long revision = this.mob.getWorld() instanceof ServerWorld world
				? parkourFailureTerrainRevision(world, link) : Long.MIN_VALUE;
		this.parkourFailures.note(link.launch(), link.landing(), now, revision);
	}

	private void clearAutonomousParkourFailure() {
		this.parkourFailures.clear();
	}

	/** Read only a loaded, fixed-radius region around the failed takeoff, flight corridor and landing. */
	private static long parkourFailureTerrainRevision(ServerWorld world, PlayerParkourTrail.Link link) {
		BlockPos from = link.launch();
		BlockPos to = link.landing();
		BlockPos min = new BlockPos(Math.min(from.getX(), to.getX()) - 1,
				Math.min(from.getY(), to.getY()) - 2, Math.min(from.getZ(), to.getZ()) - 1);
		BlockPos max = new BlockPos(Math.max(from.getX(), to.getX()) + 1,
				Math.max(from.getY(), to.getY()) + 3, Math.max(from.getZ(), to.getZ()) + 1);
		for (int cx = min.getX() >> 4; cx <= max.getX() >> 4; cx++) {
			for (int cz = min.getZ() >> 4; cz <= max.getZ() >> 4; cz++) {
				if (!world.isChunkLoaded(ChunkPos.toLong(cx, cz))) {
					return Long.MIN_VALUE;
				}
			}
		}
		return ParkourTerrainRevision.revision(world, min, max);
	}

	static boolean isImmediateAutonomousParkourReverse(
			PlayerParkourTrail.Link completed,
			PlayerParkourTrail.Link candidate) {
		if (completed == null || candidate == null || !candidate.landing().equals(completed.launch())) {
			return false;
		}
		BlockPos current = candidate.launch();
		BlockPos previousLanding = completed.landing();
		return Math.abs(current.getX() - previousLanding.getX()) <= 1
				&& Math.abs(current.getY() - previousLanding.getY()) <= 1
				&& Math.abs(current.getZ() - previousLanding.getZ()) <= 1;
	}

	private boolean isParkourLinkPhysicallyValid(
			ServerWorld world, PlayerParkourTrail.Link link, Vec3d launchOrigin) {
		if (world == null || link == null
				|| !isSafeParkourStand(world, link.launch())
				|| !isSafeParkourStand(world, link.landing())) {
			return false;
		}

		double launchY = CrossedTerrainGeometry.findStandY(world, link.launch(), this.mob.getWidth());
		double landingY = CrossedTerrainGeometry.findStandY(world, link.landing(), this.mob.getWidth());
		if (!Double.isFinite(launchY) || !Double.isFinite(landingY)) {
			return false;
		}

		double launchX = launchOrigin == null ? link.launch().getX() + 0.5D : launchOrigin.x;
		double launchZ = launchOrigin == null ? link.launch().getZ() + 0.5D : launchOrigin.z;
		if (!isParkourPoseClear(world, launchX, launchY, launchZ)) {
			return false;
		}
		// The jump is valid only if Named's real vanilla motion from this takeoff touches down where
		// replay COMPLETE accepts it; a constant-speed arc misjudged both overhangs and landing ceilings.
		double requestedSpeed = this.objective == null ? 0.0D : this.objective.speed();
		CrossedMotionModel.JumpInput input = CrossedMotionModel.captureParkourJump(
				this.mob, world, link.launch(), link.landing(), launchX, launchY, launchZ, requestedSpeed);
		return CrossedMotionModel.predictParkourJump(input).completes();
	}

	private boolean isParkourPoseClear(ServerWorld world, double x, double y, double z) {
		double halfWidth = Math.max(0.1D, this.mob.getWidth() * 0.5D - 0.01D);
		double height = Math.max(1.0D, this.mob.getHeight() - 0.02D);
		Box body = new Box(
				x - halfWidth, y + 0.01D, z - halfWidth,
				x + halfWidth, y + height, z + halfWidth);
		return !world.getBlockCollisions(this.mob, body).iterator().hasNext();
	}

	private boolean isSafeParkourStand(ServerWorld world, BlockPos feet) {
		return CrossedMotionModel.isSafeParkourStand(world, feet, this.mob.getWidth());
	}

	/**
	 * The stand Named actually occupies for parkour. After an imperfect landing its center can hang
	 * over the unsupported cell while its footprint still rests on the neighbouring block.
	 */
	static BlockPos resolveParkourLaunch(
			double x,
			double y,
			double z,
			double halfWidth,
			java.util.function.Predicate<BlockPos> safeStand) {
		BlockPos feet = BlockPos.ofFloored(x, y, z);
		if (safeStand.test(feet)) {
			return feet;
		}
		BlockPos aboveFractionalSupport = feet.up();
		if (safeStand.test(aboveFractionalSupport)) {
			return aboveFractionalSupport;
		}
		BlockPos best = null;
		double bestDistance = Double.MAX_VALUE;
		for (int cellY : new int[] {feet.getY(), feet.getY() + 1}) {
			for (int cellX : new int[] {(int) Math.floor(x - halfWidth), (int) Math.floor(x + halfWidth)}) {
				for (int cellZ : new int[] {(int) Math.floor(z - halfWidth), (int) Math.floor(z + halfWidth)}) {
					BlockPos cell = new BlockPos(cellX, cellY, cellZ);
					if (cell.equals(feet) || cell.equals(aboveFractionalSupport)
							|| cell.equals(best) || !safeStand.test(cell)) {
						continue;
					}
					double dx = cellX + 0.5D - x;
					double dz = cellZ + 0.5D - z;
					double distance = dx * dx + dz * dz;
					if (distance < bestDistance) {
						best = cell;
						bestDistance = distance;
					}
				}
			}
		}
		return best;
	}

	static BlockPos resolveParkourLaunch(
			double x,
			double y,
			double z,
			double halfWidth,
			java.util.function.Predicate<BlockPos> safeStand,
			java.util.function.ToDoubleFunction<BlockPos> standY) {
		return CrossedMotionModel.resolveParkourStand(x, y, z, halfWidth, safeStand, standY);
	}

	static BlockPos resolveActiveParkourRunUpStand(
			double x,
			double y,
			double z,
			double halfWidth,
			java.util.function.Predicate<BlockPos> safeStand) {
		return resolveParkourLaunch(x, y, z, halfWidth, safeStand);
	}

	static BlockPos resolveActiveParkourRunUpStand(
			double x,
			double y,
			double z,
			double halfWidth,
			java.util.function.Predicate<BlockPos> safeStand,
			java.util.function.ToDoubleFunction<BlockPos> standY) {
		return resolveParkourLaunch(x, y, z, halfWidth, safeStand, standY);
	}

	static boolean parkourLinkAdvancesTowardObjective(PlayerParkourTrail.Link link, BlockPos target) {
		if (link == null || target == null) {
			return false;
		}
		return squaredBlockDistance(link.landing(), target) + 0.25D
				< squaredBlockDistance(link.launch(), target);
	}

	static boolean shouldAttemptParkourReplay(
			boolean completeVanilla,
			boolean usefulPartial,
			TraversalEscalation.Probe probe) {
		return !completeVanilla
				&& (usefulPartial || probe == TraversalEscalation.Probe.FAILED);
	}

	private static double squaredBlockDistance(BlockPos first, BlockPos second) {
		double dx = first.getX() - second.getX();
		double dy = first.getY() - second.getY();
		double dz = first.getZ() - second.getZ();
		return dx * dx + dy * dy + dz * dz;
	}

	private void logParkourReplay(String result, PlayerParkourTrail.Link link, long now) {
		if (link != null && this.mob.getCommandTags().contains("crossed_nomad.terrain_debug")) {
			CrossedNomad.LOGGER.info(
					"[ParkourReplayDebug] mob={} uuid={} result={} launch={} landing={} tick={} velocity={}",
					this.mob.getId(), this.mob.getUuid(), result, link.launch(), link.landing(), now, this.mob.getVelocity());
		}
	}

	private void logAutonomousParkour(String result, PlayerParkourTrail.Link link, long now) {
		logAutonomousParkour(result, link, now, null);
	}

	private void logAutonomousParkour(String result, PlayerParkourTrail.Link link, long now, String detail) {
		if (link != null && this.mob.getCommandTags().contains("crossed_nomad.terrain_debug")) {
			CrossedNomad.LOGGER.info(
					"[AutonomousParkourDebug] mob={} uuid={} result={} launch={} landing={} tick={} velocity={}{}",
					this.mob.getId(), this.mob.getUuid(), result, link.launch(), link.landing(), now, this.mob.getVelocity(),
					detail == null ? "" : " " + detail);
		}
	}

	private void logAutonomousRoute(String result, BlockPos launch, BlockPos pursuitTarget, long now, String detail) {
		if (this.mob.getCommandTags().contains("crossed_nomad.terrain_debug")) {
			CrossedNomad.LOGGER.info(
					"[AutonomousParkourDebug] mob={} uuid={} result={} launch={} predicted={} tick={} {}",
					this.mob.getId(), this.mob.getUuid(), result, launch, pursuitTarget, now, detail);
		}
	}

	/** Called before vanilla's collision impulse; direction is that impulse on this mob. */
	public boolean wouldPushThroughUnsafeTerminalEdge(LivingEntity sharedTarget, double pushX, double pushZ) {
		if (sharedTarget == null || this.objective == null || this.objective.target() != sharedTarget
				|| this.mob.getTarget() != sharedTarget || !Double.isFinite(pushX) || !Double.isFinite(pushZ)
				|| !hasActiveTerminalEdgeHold(this.mob.getWorld().getTime(), this.mob.getNavigation().getCurrentPath())) {
			return false;
		}
		if (!isWithinTerminalBrakingRange(this.mob.getPos(), this.terminalEdgeHoldStand,
				terminalEdgeDirection())) {
			return false;
		}
		Vec3d outward = terminalEdgeDirection();
		return isOutwardUnsafeEdgePush(true, pushX, pushZ, outward.x, outward.z);
	}

	static boolean isWithinTerminalBrakingRange(Vec3d actor, BlockPos terminal, Vec3d outward) {
		if (actor == null || terminal == null || outward == null
				|| outward.horizontalLengthSquared() < 0.5D) {
			return false;
		}
		Vec3d center = Vec3d.ofBottomCenter(terminal);
		double dx = actor.x - center.x;
		double dz = actor.z - center.z;
		double along = dx * outward.x + dz * outward.z;
		double sideways = Math.abs(dx * outward.z - dz * outward.x);
		// The rear bound permits real vanilla progress before stopping. The forward
		// bound must NOT be symmetric: at x6.02 the mob still physically overlaps
		// x5's lip but is already 0.52 beyond the terminal center. Releasing at
		// that point lets the next collision impulse finish pushing it into the pit.
		return Math.abs(actor.y - center.y) <= 0.75D
				&& along >= -0.5D && along <= 1.0D && sideways <= 0.75D;
	}

	private boolean hasActiveTerminalEdgeHold(long now, Path live) {
		if (!(this.mob.getNavigation() instanceof CrossedNavigationRequest request)) {
			clearTerminalEdgeHold();
			return false;
		}
		long currentRequest = request.crossedNomad$getRequestRevision();
		// Vanilla may stop its already-finished path. One stop revision with no
		// replacement is not a new MOVE command; startMovingAlong increments again.
		if (currentRequest == this.terminalEdgeHoldRequest + 1L && live == null
				&& this.ownedPath != null && this.ownedPath.isFinished()) {
			this.terminalEdgeHoldRequest = currentRequest;
		}
		if (currentRequest != this.terminalEdgeHoldRequest) {
			clearTerminalEdgeHold();
			return false;
		}
		boolean sameObjective = this.objective != null && this.objective.sameDestination(this.terminalEdgeHoldObjective);
		boolean grounded = this.mob.isOnGround() && !this.mob.isInFluid() && !this.mob.hasVehicle();
		boolean cautious = !this.mob.getIntelligenceCapabilities().canTakeRecklessFalls();
		boolean noTask = this.pendingAction == null && !this.construction.isActive()
				&& !this.opening.isActive() && !this.breach.isActive() && !this.waterExit.isActive();
		boolean noUsablePath = live == null || live.getLength() > 0
				&& !live.reachesTarget() && live.getCurrentNodeIndex() >= live.getLength() - 1;
		boolean nearTerminal = this.terminalEdgeHoldStand != null
				&& Math.abs(this.mob.getY() - this.terminalEdgeHoldStand.getY()) <= 0.75D
				&& this.mob.getPos().squaredDistanceTo(Vec3d.ofBottomCenter(this.terminalEdgeHoldStand))
						<= TERMINAL_EDGE_HOLD_RADIUS_SQUARED;
		boolean supported = this.mob.getWorld() instanceof ServerWorld world
				&& overlapsOriginalTerminalSupport(world, this.terminalEdgeHoldStand);
		boolean gap = this.mob.getWorld() instanceof ServerWorld world
				&& isDeepUnsupportedForwardGap(world, this.terminalEdgeHoldStand, this.objective);
		if (!shouldRetainTerminalEdgeHold(sameObjective, grounded, cautious, noTask, nearTerminal,
				noUsablePath, supported, gap, now <= this.terminalEdgeHoldUntil)) {
			clearTerminalEdgeHold();
			return false;
		}
		// Renewable evidence lease, never an unconditional tick-based extension:
		// exhausted builders can wait >600 ticks while recovery is paced, but a
		// probe denial or a stationary finished Path alone cannot keep the hold alive.
		if (shouldRenewTerminalEdgeHold(this.lastProbe == TraversalEscalation.Probe.FAILED,
				this.lastFreshProbeAt, this.terminalEdgeHoldLastProbe)) {
			this.terminalEdgeHoldLastProbe = this.lastFreshProbeAt;
			this.terminalEdgeHoldUntil = now + TERMINAL_EDGE_HOLD_TICKS;
		}
		return true;
	}

	/** Physics overlap, not the floored center cell: x6 can still stand on x5's lip. */
	private boolean overlapsOriginalTerminalSupport(ServerWorld world, BlockPos terminal) {
		if (terminal == null || !CrossedNavigationHelper.isValidGroundPos(world, terminal)) {
			return false;
		}
		BlockPos floor = terminal.down();
		if (!world.isChunkLoaded(new ChunkPos(floor).toLong())) {
			return false;
		}
		Box footprint = this.mob.getBoundingBox();
		for (Box collision : world.getBlockState(floor).getCollisionShape(world, floor).getBoundingBoxes()) {
			if (hasFootprintOverlapWithSupport(footprint, floor, collision)) {
				return true;
			}
		}
		return false;
	}

	/** A failed fresh vanilla probe can renew physical safety after a bridge advances by one support. */
	private void armFailedProbeTerminalEdgeHold(ServerWorld world, TraversalObjective destination, long now) {
		this.terminalEdgeLastArmDiagnostic = "attempt@" + now;
		if (destination == null || !this.mob.isOnGround() || this.mob.isInFluid()
				|| this.mob.hasVehicle() || this.mob.getIntelligenceCapabilities().canTakeRecklessFalls()
				|| this.construction.isActive() || this.breach.isActive()
				|| this.opening.isActive() || this.waterExit.isActive()
				|| !(this.mob.getNavigation() instanceof CrossedNavigationRequest request)) {
			this.terminalEdgeLastArmDiagnostic += ":ineligible";
			return;
		}
		BlockPos supportedStand = findPhysicalForwardSupport(world, destination.position());
		if (supportedStand == null) {
			this.terminalEdgeLastArmDiagnostic += ":no-physical-support";
			return;
		}
		if (!isDeepUnsupportedForwardGap(world, supportedStand, destination)) {
			this.terminalEdgeLastArmDiagnostic += ":support=" + supportedStand + ":no-forward-gap";
			return;
		}
		this.terminalEdgeLastArmDiagnostic += ":valid-support=" + supportedStand;
		long revision = request.crossedNomad$getRequestRevision();
		if (this.terminalEdgeHoldStand == null
				|| !this.terminalEdgeHoldStand.equals(supportedStand)
				|| this.terminalEdgeHoldRequest != revision) {
			this.terminalEdgeHoldObjective = destination;
			this.terminalEdgeHoldStand = supportedStand.toImmutable();
			this.terminalEdgeHoldRequest = revision;
			this.terminalEdgeHoldUntil = now + TERMINAL_EDGE_HOLD_TICKS;
			this.terminalEdgeHoldLastProbe = this.lastFreshProbeAt;
		}
	}

	private BlockPos findPhysicalForwardSupport(ServerWorld world, BlockPos destination) {
		Box box = this.mob.getBoundingBox();
		int feetY = this.mob.getBlockY();
		BlockPos best = null;
		double bestDistance = Double.POSITIVE_INFINITY;
		for (int x = (int) Math.floor(box.minX + 0.001D); x <= (int) Math.floor(box.maxX - 0.001D); x++) {
			for (int z = (int) Math.floor(box.minZ + 0.001D); z <= (int) Math.floor(box.maxZ - 0.001D); z++) {
				BlockPos candidate = new BlockPos(x, feetY, z);
				if (!overlapsOriginalTerminalSupport(world, candidate)) {
					continue;
				}
				double distance = candidate.getSquaredDistance(destination);
				if (distance < bestDistance) {
					best = candidate;
					bestDistance = distance;
				}
			}
			}
		return best;
	}

	/** A real same-height top face must remain under part of the actor's footprint. */
	static boolean hasFootprintOverlapWithSupport(Box footprint, BlockPos floor, Box localCollision) {
		return footprint != null && floor != null && localCollision != null
				&& Math.abs(footprint.minY - (floor.getY() + localCollision.maxY)) <= 0.125D
				&& Math.min(footprint.maxX, floor.getX() + localCollision.maxX)
						- Math.max(footprint.minX, floor.getX() + localCollision.minX) > 0.001D
				&& Math.min(footprint.maxZ, floor.getZ() + localCollision.maxZ)
						- Math.max(footprint.minZ, floor.getZ() + localCollision.minZ) > 0.001D;
	}

	static boolean shouldStartTerminalEdgeHold(boolean ownsPartial, boolean newlyOwnedRequest,
			boolean footprintSupported, boolean deepGap) {
		return ownsPartial && newlyOwnedRequest && footprintSupported && deepGap;
	}

	static boolean shouldRenewTerminalEdgeHold(boolean admittedFailedProbe,
			long freshProbeTick, long lastRenewedProbeTick) {
		return admittedFailedProbe && freshProbeTick > lastRenewedProbeTick;
	}

	static boolean shouldRefreshTerminalEdgeFromRecentEvidence(long admittedAt, long now,
			boolean liveComplete, boolean noTask, boolean noUsableLivePath) {
		return admittedAt != Long.MIN_VALUE && now >= admittedAt
				&& now - admittedAt <= PROBE_INTERVAL
				&& !liveComplete && noTask && noUsableLivePath;
	}

	private boolean isDeepUnsupportedForwardGap(ServerWorld world, BlockPos terminal, TraversalObjective destination) {
		if (world == null || terminal == null || destination == null) {
			return false;
		}
		// Certify the gap from the PARTIAL PATH'S terminal stand, not the actor's
		// current position. Vanilla can finish a path before its actor reaches the
		// last node center. At x4.8 with a terminal at x5, probing from the actor
		// sees supported x5 and misses the still-unbuilt x6 gap. By the time the
		// actor reaches x5, vanilla may already have cleared that path entirely.
		// This is only a physical stop check, never permission to change terrain.
		BlockPos ahead = terminalForwardGapProbe(terminal, destination.position(), this.mob.getWidth());
		if (ahead == null) {
			return false;
		}
		for (int drop = 0; drop <= Math.max(0, this.mob.getMaximumPlannedDrop()); drop++) {
			BlockPos landing = ahead.down(drop);
			BlockPos floor = landing.down();
			if (world.isChunkLoaded(new ChunkPos(floor).toLong())
				&& !CrossedTerrainGeometry.isHazardous(world.getBlockState(floor))
				&& CrossedTerrainGeometry.hasUsableSupport(world, floor, this.mob.getWidth())) {
				return false;
			}
		}
		return true;
	}

	static BlockPos terminalForwardGapProbe(BlockPos terminal, BlockPos destination, double width) {
		if (terminal == null || destination == null || !Double.isFinite(width) || width <= 0.0D) {
			return null;
		}
		Vec3d center = Vec3d.ofBottomCenter(terminal);
		Vec3d outward = Vec3d.ofBottomCenter(destination).subtract(center);
		double horizontal = Math.hypot(outward.x, outward.z);
		if (horizontal < 0.01D) {
			return null;
		}
		double distance = width * 0.5D + 0.65D;
		return BlockPos.ofFloored(center.x + outward.x / horizontal * distance,
				terminal.getY(), center.z + outward.z / horizontal * distance);
	}

	private Vec3d terminalEdgeDirection() {
		if (this.terminalEdgeHoldStand == null || this.objective == null) {
			return Vec3d.ZERO;
		}
		Vec3d delta = Vec3d.ofBottomCenter(this.objective.position())
				.subtract(Vec3d.ofBottomCenter(this.terminalEdgeHoldStand));
		double horizontal = Math.hypot(delta.x, delta.z);
		return horizontal < 0.01D ? Vec3d.ZERO : new Vec3d(delta.x / horizontal, 0.0D, delta.z / horizontal);
	}

	private void clearTerminalEdgeHold() {
		this.terminalEdgeHoldObjective = null;
		this.terminalEdgeHoldStand = null;
		this.terminalEdgeHoldUntil = 0L;
		this.terminalEdgeHoldLastProbe = Long.MIN_VALUE;
		this.terminalEdgeHoldRequest = -1L;
	}

	static boolean shouldRetainTerminalEdgeHold(boolean sameObjective, boolean grounded,
			boolean cautious, boolean noTask, boolean nearTerminal, boolean noUsablePath,
			boolean supported, boolean deepGap, boolean withinDeadline) {
		return sameObjective && grounded && cautious && noTask && nearTerminal
				&& noUsablePath && supported && deepGap && withinDeadline;
	}

	static boolean isOutwardUnsafeEdgePush(boolean activeHold, double pushX, double pushZ,
			double outwardX, double outwardZ) {
		return activeHold && Double.isFinite(pushX) && Double.isFinite(pushZ)
				&& pushX * outwardX + pushZ * outwardZ > 0.0D;
	}

	static boolean shouldBrakeTerminalPartialEdge(boolean ownsPartial, boolean terminal,
			boolean grounded, boolean reckless, boolean hasPendingAction,
			boolean supportedNow, boolean safeLandingAhead, double horizontalSpeedSquared) {
		return ownsPartial && terminal && grounded && !reckless && !hasPendingAction
				&& supportedNow && !safeLandingAhead && horizontalSpeedSquared >= 0.0001D;
	}

	/** Crowd evidence never acquires a terrain task or a foreign movement request. */
	private boolean crowdPassageEligible(LivingEntity target) {
		if (target == null || target != this.mob.getTarget() || !this.mob.isValidLiveTarget(target)
				|| this.mob.isInFluid() || this.mob.hasVehicle()
				|| this.pendingAction != null || this.plannedRouteReserved || isTerrainServiceSteering()
				|| this.waterExit.isActive() || this.villageDisruption.isActive()
				|| this.parkourReplay.isActive() || this.parkourRoute.isActive() || this.movementKit.isActive()
				|| this.v3Route != null || this.ownedTaskApproach || this.ownedRangedReposition
				|| this.followingConstructionContinuation || this.pillarClearance != null
				|| this.supportedTreadCenter != null || this.frontWallStairReplayCenterRequest != Long.MIN_VALUE
				|| !(this.mob.getNavigation() instanceof CrossedNavigationRequest request)) {
			return false;
		}
		long revision = request.crossedNomad$getRequestRevision();
		Path live = this.mob.getNavigation().getCurrentPath();
		if (!this.mob.isOnGround() && !hasStationaryCrowdSupport(live)) {
			return false;
		}
		if (this.crowdYieldUntil > 0L && (revision != this.crowdYieldRequest
				|| live != this.crowdYieldPath || live != null && !live.isFinished()
				|| this.mob.getMoveControl() instanceof CrossedGroundMoveControl control
						&& control.movementCommandRevision() != this.crowdYieldMoveRevision)) {
			return false;
		}
		// Only an unfinished path exercises MOVE authority. Vanilla can retain
		// an inert finished Path even after a request has ended; it is not ours
		// to claim or stop. For an active Path require the exact issued object
		// or the mixin's witnessed same-revision native replacement.
		if (live != null && !live.isFinished() && (this.ownedPath == null || revision != this.ownedRequest
				|| live != this.ownedPath && !request.crossedNomad$isNativeRecalculationOf(
						this.ownedPath, live, this.ownedRequest))) {
			return false;
		}
		// A pathless command can be issued directly through MoveControl; it
		// must not inherit a navigation-based lease. The Named command epoch
		// above also detects such commands after vanilla consumes their intent.
		if (live == null || live.isFinished()) {
			if (this.mob.getMoveControl() instanceof CrossedGroundMoveControl control
					? control.hasPendingMovementIntent() : this.mob.getMoveControl().isMoving()) {
				return false;
			}
		}
		return this.mob.isInConstrictedPassageToward(target);
	}

	/**
	 * A stationary idle legacy controller can have a stale grounded flag
	 * despite its entire footprint resting exactly on a solid collision top.
	 * Only admit that narrow physical case to crowd accounting, never to path
	 * search, terrain mutation or airborne/committed movement.
	 */
	private boolean hasStationaryCrowdSupport(Path live) {
		if (this.mob.getArchetype() == CrossedArchetype.NAMED_CREW
				|| live != null && !live.isFinished()
				|| this.mob.getMoveControl().isMoving()
				|| this.mob.getVelocity().lengthSquared() != 0.0D
				|| !(this.mob.getWorld() instanceof ServerWorld world)) {
			return false;
		}
		Box body = this.mob.getBoundingBox();
		BlockPos floor = this.mob.getBlockPos().down();
		if (body.minY != floor.getY() + 1.0D
				|| body.minX < floor.getX() || body.maxX > floor.getX() + 1.0D
				|| body.minZ < floor.getZ() || body.maxZ > floor.getZ() + 1.0D
				|| !world.isChunkLoaded(new ChunkPos(floor).toLong())) {
			return false;
		}
		BlockState support = world.getBlockState(floor);
		return !CrossedTerrainGeometry.isHazardous(support)
				&& support.getFluidState().isEmpty()
				&& support.getCollisionShape(world, floor) == net.minecraft.util.shape.VoxelShapes.fullCube();
	}

	private boolean isLiveCrowdBlocker(Crossed other, LivingEntity target) {
		return other != null && other != this.mob && other.isAlive() && !other.isRemoved()
				&& other.getWorld() == this.mob.getWorld() && other.getTarget() == target
				&& this.mob.getBoundingBox().expand(1.25D, 0.75D, 1.25D).intersects(other.getBoundingBox())
				&& other.squaredDistanceTo(this.mob) <= CROWD_BLOCKER_RADIUS_SQUARED
				&& other.isInConstrictedPassageToward(target)
				&& isPassageBlockerAhead(this.mob, other, target)
				&& shouldYieldPassage(this.mob.getId(), this.mob.squaredDistanceTo(target),
						other.getId(), other.squaredDistanceTo(target), other.isTerrainModificationActive());
	}

	private boolean handleCrowdPassageYield(TraversalObjective destination, long now, boolean progressed,
			CrossedObjectiveProviders.TargetSnapshot targetSnapshot) {
		LivingEntity target = destination.kind() == TraversalObjective.Kind.PURSUIT ? destination.target() : null;
		if (targetSnapshot == null || !targetSnapshot.matches(target)
				|| !crowdPassageEligible(target) || isArrived(destination)) {
			resetCrowdPassageState();
			return false;
		}
		if (this.crowdObservedTarget != target) {
			resetCrowdPassageState();
			this.crowdObservedTarget = target;
		}
		if (this.crowdYieldUntil > 0L) {
			if (target == this.crowdYieldTarget && now < this.crowdYieldUntil
					&& isLiveCrowdBlocker(this.crowdYieldBlocker, target)) {
				// Acquisition stopped only an active owned command. A retained
				// inert Path stays untouched; never stop a newer MOVE owner.
				this.mob.getLookControl().lookAt(target, 30.0F, 30.0F);
				makeRoomFor(this.crowdYieldBlocker);
				resetEscalationEvidence();
				return true;
			}
			clearCrowdPassageYield();
		}
		// The general progress anchor resets on objective drift for path and
		// escalation accounting. A separate physical sample keeps real movement
		// from being mistaken for a stall while the crowd's target moves.
		Vec3d pos = this.mob.getPos();
		Vec3d delta = this.crowdProgressPosition == null ? Vec3d.ZERO : pos.subtract(this.crowdProgressPosition);
		Path live = this.mob.getNavigation().getCurrentPath();
		Vec3d direction = live != null && !live.isFinished()
				? Vec3d.ofBottomCenter(live.getCurrentNodePos()).subtract(pos)
				: Vec3d.ofBottomCenter(destination.position()).subtract(pos);
		boolean crowdProgressed = progressed || delta.horizontalLengthSquared() >= 0.04D
				&& delta.x * direction.x + delta.z * direction.z > 0.0D;
		if (crowdProgressed || this.crowdProgressPosition == null) {
			this.crowdProgressPosition = pos;
		}
		this.crowdStalledTicks = crowdProgressed ? 0 : Math.min(CROWD_PASSAGE_STALL_TICKS, this.crowdStalledTicks + 1);
		if (!shouldSeekCrowdPassageBlocker(true, this.crowdStalledTicks, now, this.nextCrowdPassageAttemptAt)) {
			return false;
		}
		for (Crossed other : this.mob.getWorld().getEntitiesByClass(
				Crossed.class, this.mob.getBoundingBox().expand(1.25D, 0.75D, 1.25D),
				other -> isLiveCrowdBlocker(other, target))) {
			this.crowdYieldTarget = target;
			this.crowdYieldBlocker = other;
			this.crowdYieldUntil = now + CROWD_PASSAGE_YIELD_TICKS;
			this.nextCrowdPassageAttemptAt = now + CROWD_PASSAGE_COOLDOWN_TICKS;
			this.crowdStalledTicks = 0;
			// The eligibility check proved active path ownership, or observed
			// an idle controller and a null/finished Path. In the latter case
			// drop only stale Goal metadata, without issuing navigation.stop().
			if (live == null || live.isFinished()) { this.ownedPath = null; }
			stopOwnedPath();
			this.crowdYieldPath = this.mob.getNavigation().getCurrentPath();
			this.crowdYieldRequest = ((CrossedNavigationRequest) this.mob.getNavigation()).crossedNomad$getRequestRevision();
			this.crowdYieldMoveRevision = this.mob.getMoveControl() instanceof CrossedGroundMoveControl control
					? control.movementCommandRevision() : Long.MIN_VALUE;
			resetEscalationEvidence();
			return true;
		}
		this.nextCrowdPassageAttemptAt = now + 8L;
		return false;
	}

	/**
	 * Standing still is no help to somebody who has to line up with a doorway when one's own shoulder is in it. Whoever
	 * yields gives ground until there is a gap, with the same kind of push that bodies give each other anyway, and only
	 * onto ground that holds them.
	 */
	private void makeRoomFor(Crossed other) {
		if (!this.mob.isOnGround() || !(this.mob.getWorld() instanceof ServerWorld world)
				|| !this.mob.getBoundingBox().expand(CROWD_YIELD_GAP, 0.0D, CROWD_YIELD_GAP).intersects(other.getBoundingBox())) { return; }
		Vec3d away = this.mob.getPos().subtract(other.getPos()).multiply(1.0D, 0.0D, 1.0D);
		if (away.lengthSquared() < 1.0E-4D) { return; }
		away = away.normalize();
		// Every cell the whole body would stand on half a block further has to be safe, not just the one under its middle.
		Box there = this.mob.getBoundingBox().offset(away.multiply(0.5D));
		int y = this.mob.getBlockPos().getY();
		for (BlockPos cell : BlockPos.iterate(BlockPos.ofFloored(there.minX, y, there.minZ), BlockPos.ofFloored(there.maxX, y, there.maxZ))) {
			boolean wall = !world.getBlockState(cell).getCollisionShape(world, cell).isEmpty();
			if (!wall && !CrossedNavigationHelper.isValidGroundPos(world, cell)) { return; }
		}
		this.mob.addVelocity(away.x * CROWD_YIELD_PUSH, 0.0D, away.z * CROWD_YIELD_PUSH);
	}

	static boolean shouldSeekCrowdPassageBlocker(boolean constrictedPassage, int stalledTicks, long now, long nextAttemptAt) {
		return constrictedPassage && stalledTicks >= CROWD_PASSAGE_STALL_TICKS && now >= nextAttemptAt;
	}

	private static boolean isPassageBlockerAhead(Crossed self, Crossed other, LivingEntity target) {
		double targetDx = target.getX() - self.getX();
		double targetDz = target.getZ() - self.getZ();
		double targetLength = Math.sqrt(targetDx * targetDx + targetDz * targetDz);
		if (targetLength < 0.001D) {
			return true;
		}
		double otherDx = other.getX() - self.getX();
		double otherDz = other.getZ() - self.getZ();
		return (otherDx * targetDx + otherDz * targetDz) / targetLength >= -0.05D;
	}

	private void clearCrowdPassageYield() {
		this.crowdYieldTarget = null;
		this.crowdYieldBlocker = null;
		this.crowdYieldPath = null;
		this.crowdYieldRequest = Long.MIN_VALUE;
		this.crowdYieldMoveRevision = Long.MIN_VALUE;
		this.crowdYieldUntil = 0L;
		this.crowdStalledTicks = 0;
		this.crowdProgressPosition = null;
	}

	private void resetCrowdPassageState() {
		clearCrowdPassageYield();
		this.crowdObservedTarget = null;
		this.nextCrowdPassageAttemptAt = 0L;
	}

	private void stopOwnedPath() {
		this.completedStairApproach = null;
		this.partialWalkCadence = null;
		this.pursuitWalkRoute.clear();
		if (this.ownedPath != null && this.mob.getNavigation() instanceof CrossedNavigationRequest request
				&& request.crossedNomad$getRequestRevision() == this.ownedRequest) {
			this.mob.getNavigation().stop();
			if (this.terminalEdgeHoldStand != null && this.terminalEdgeHoldRequest == this.ownedRequest) {
				this.terminalEdgeHoldRequest = request.crossedNomad$getRequestRevision();
			}
		}
		this.ownedPath = null;
		clearPostStepSpurMetadataOnly();
		this.ownedTaskApproach = false;
		this.ownedRangedReposition = false;
		clearPathSafetyCertification();
	}

	private void rememberOwnedPath(int distance, boolean taskApproach) {
		this.completedStairApproach = null;
		this.partialWalkCadence = null;
		// Every successfully issued replacement has a new owner snapshot. A
		// newly certified complete player route must NEVER inherit stale spur
		// metadata that could stop it on the next tick. Starting a new spur
		// records its own metadata AFTER this method returns.
		clearPostStepSpurMetadataOnly();
		this.ownedPath = this.mob.getNavigation().getCurrentPath();
		this.ownedTaskApproach = taskApproach;
		this.ownedRangedReposition = false;
		// Fresh probes restore currentTarget/currentDistance; install the command's destination too.
		EntityNavigationAccessor accessor = (EntityNavigationAccessor) this.mob.getNavigation();
		accessor.crossedNomad$setCurrentTarget(this.ownedPath.getTarget());
		accessor.crossedNomad$setCurrentDistance(distance);
		this.ownedRequest = ((CrossedNavigationRequest) this.mob.getNavigation()).crossedNomad$getRequestRevision();
		refreshPursuitWalkCommitment(this.mob.getWorld().getTime());
	}

	private void refreshPursuitWalkCommitment(long now) {
		if (this.ownedPath != null && !this.ownedTaskApproach && this.ownedPath.reachesTarget()
				&& this.ownedPath.getEnd() != null && this.objective != null
				&& this.mob.getArchetype() == CrossedArchetype.NAMED_CREW
				&& this.objective.kind() == TraversalObjective.Kind.PURSUIT
				&& this.objective.target() instanceof PlayerEntity player
				&& this.mob.isValidLiveTarget(player)
				&& isCompleteAfterSafetyCheck(this.ownedPath, this.objective)) {
			this.pursuitWalkRoute.commit(player.getUuid(), this.mob.getBlockPos(),
					this.ownedPath.getEnd().getBlockPos(), this.parkourTargetMotion.recentVelocity(now), now);
		} else {
			this.pursuitWalkRoute.clear();
		}
	}

	private boolean canRetainCommittedPursuitWalk(TraversalObjective next, long now) {
		if (this.mob.getArchetype() != CrossedArchetype.NAMED_CREW
				|| next == null || next.kind() != TraversalObjective.Kind.PURSUIT
				|| !(next.target() instanceof PlayerEntity player)
				|| !this.mob.isValidLiveTarget(player) || this.mob.getTarget() != player
				|| !player.getBlockPos().equals(next.position())
				|| this.objective == null || this.objective.kind() != next.kind()
				|| this.objective.target() != player
				|| !java.util.Objects.equals(this.objective.token(), next.token())
				|| !this.objective.dimension().equals(next.dimension())
				|| !java.util.Objects.equals(this.objective.advisoryActionPos(), next.advisoryActionPos())
				|| this.objective.destructiveEntryAllowed() != next.destructiveEntryAllowed()
				|| Double.compare(this.objective.speed(), next.speed()) != 0
				|| this.pendingAction != null || this.parkourReplay.isActive()
				|| this.parkourRoute.isActive() || this.movementKit.isActive()
				|| !this.mob.isOnGround() || this.mob.isInFluid() || this.mob.hasVehicle()
				|| this.ownedPath == null || this.ownedTaskApproach || this.ownedRangedReposition
				|| !(this.mob.getNavigation() instanceof CrossedNavigationRequest request)
				|| request.crossedNomad$getRequestRevision() != this.ownedRequest) {
			return false;
		}
		Path live = this.mob.getNavigation().getCurrentPath();
		return live != null && !live.isFinished() && live.reachesTarget()
				&& this.pursuitWalkRoute.retain(player.getUuid(), next.position(),
						this.parkourTargetMotion.recentVelocity(now), now)
				&& isCompleteAfterSafetyCheck(live, next);
	}

	/**
	 * This does not declare the old route complete against the current player.
	 * It only prevents a premature fresh path computation while the active, live,
	 * safe vanilla navigation is still advancing straight toward that player.
	 * Every sharp turn, path expiry, nearby endpoint and unsafe route still uses
	 * the existing immediate invalidation/reprobe path.
	 */
	private boolean canHoldForwardPursuitWalk(TraversalObjective next, long now) {
		if (this.mob.getArchetype() != CrossedArchetype.NAMED_CREW
				|| next == null || next.kind() != TraversalObjective.Kind.PURSUIT
				|| !(next.target() instanceof PlayerEntity player)
				|| !this.mob.isValidLiveTarget(player) || this.mob.getTarget() != player
				|| !player.getBlockPos().equals(next.position())
				|| this.objective == null || this.objective.kind() != next.kind()
				|| this.objective.target() != player
				|| !java.util.Objects.equals(this.objective.token(), next.token())
				|| !this.objective.dimension().equals(next.dimension())
				|| !java.util.Objects.equals(this.objective.advisoryActionPos(), next.advisoryActionPos())
				|| this.objective.destructiveEntryAllowed() != next.destructiveEntryAllowed()
				|| Double.compare(this.objective.speed(), next.speed()) != 0
				|| this.pendingAction != null || this.parkourReplay.isActive()
				|| this.parkourRoute.isActive() || this.movementKit.isActive()
				|| this.v3Route != null || this.terminalEdgeHoldStand != null
				|| this.pursuitRecoveryPending || this.arrived
				|| !this.mob.isOnGround() || this.mob.isInFluid() || this.mob.hasVehicle()
				|| this.ownedPath == null || this.ownedTaskApproach || this.ownedRangedReposition
				|| !(this.mob.getNavigation() instanceof CrossedNavigationRequest request)
				|| request.crossedNomad$getRequestRevision() != this.ownedRequest) {
			return false;
		}
		Path live = this.mob.getNavigation().getCurrentPath();
		return live == this.ownedPath && !live.isFinished() && live.reachesTarget()
				&& live.getEnd() != null && isSafe(live)
				&& CrossedPursuitWalkCommitment.holdForwardUntilProbe(
						this.mob.getBlockPos(), live.getEnd().getBlockPos(),
						this.objective.position(), next.position(), now, this.nextProbeAt,
						live.getLength() - live.getCurrentNodeIndex());
	}


	/**
	 * Retain only a freshly admitted, useful, level lower suffix which is
	 * actually moving under this Goal's exact navigation request. The next
	 * probe remains due at its original deadline, irrespective of cell drift.
	 * Terrain revisions are conservative wakeups, not cached path authority.
	 */
	private boolean eligibleProgressingPartial(TraversalObjective next, Path live) {
		return eligibleBlockedProbeCadence(next) && this.mob.isOnGround()
				&& this.lastProbe == TraversalEscalation.Probe.USABLE
				&& this.pendingAction == null && this.terminalEdgeHoldStand == null
				&& !this.followingConstructionContinuation && this.postStepSpurStand == null
				&& this.frontWallStair == null && !this.pursuitRecoveryPending
				&& !this.ownedTaskApproach && !this.ownedRangedReposition
				&& live != null && live == this.ownedPath && !live.reachesTarget()
				&& !live.isFinished() && live.getEnd() != null
				&& live.getLength() - live.getCurrentNodeIndex() >= 3
				&& next.position().getY() >= this.mob.getBlockPos().getY() + 3
				&& highestRemainingPathNodeY(live) == this.mob.getBlockPos().getY()
				&& firstRemainingPathNodeY(live, this.mob.getBlockPos()) == this.mob.getBlockPos().getY()
				&& this.mob.getNavigation() instanceof CrossedNavigationRequest request
				&& request.crossedNomad$getRequestRevision() == this.ownedRequest;
	}

	private void rememberProgressingPartialCadence(ServerWorld world, TraversalObjective next, long now) {
		Path live = this.mob.getNavigation().getCurrentPath();
		if (this.lastFreshProbeAt != now || !eligibleProgressingPartial(next, live) || !isSafe(live)) {
			return;
		}
		// Include the entire remaining physical corridor and the bounded target
		// region. New remote access as well as changed immediate support wakes
		// the clock. Large/unloaded regions use the original fresh cadence.
		BlockPos actor = this.mob.getBlockPos(), target = next.position();
		int minX = Math.min(actor.getX(), target.getX()), maxX = Math.max(actor.getX(), target.getX());
		int minY = Math.min(actor.getY(), target.getY()), maxY = Math.max(actor.getY(), target.getY());
		int minZ = Math.min(actor.getZ(), target.getZ()), maxZ = Math.max(actor.getZ(), target.getZ());
		for (int i = live.getCurrentNodeIndex(); i < live.getLength(); i++) {
			var node = live.getNode(i);
			if (node.y != actor.getY()) { return; }
			minX = Math.min(minX,node.x); maxX = Math.max(maxX,node.x);
			minZ = Math.min(minZ,node.z); maxZ = Math.max(maxZ,node.z);
		}
		if ((long)maxX-minX > 64L || (long)maxZ-minZ > 64L || (long)maxY-minY > 16L) { return; }
		BlockPos min = new BlockPos(minX-4,minY-2,minZ-4);
		BlockPos max = new BlockPos(maxX+4,maxY+3,maxZ+4);
		if (!blockedCadenceRegionLoaded(world,min,max)) { return; }
		this.partialWalkCadence = new PartialWalkCadence(next, live, this.ownedRequest,
				this.mob.getTraversalTargetRevision(), next.target().getPos(), min, max,
				ParkourTerrainRevision.revision(world,min,max), this.nextProbeAt);
		this.partialWalkPreviousPosition = this.mob.getPos();
		this.partialWalkPreviousNode = live.getCurrentNodeIndex();
		this.partialWalkProgressAt = now;
	}

	private boolean observeProgressingPartialCadence(TraversalObjective next, long now) {
		PartialWalkCadence held = this.partialWalkCadence;
		if (held == null) { return false; }
		if (now >= held.deadline() || now >= this.nextProbeAt) {
			this.partialWalkCadence = null;
			return false;
		}
		Path live = this.mob.getNavigation().getCurrentPath();
		boolean valid = eligibleProgressingPartial(next,live)
				&& live == held.path() && this.ownedRequest == held.request()
				&& sameCadenceAuthority(held.objective(),next)
				&& this.mob.getTraversalTargetRevision() == held.targetRevision()
				&& sameCadenceAuthority(this.cadenceObservedObjective,next)
				&& this.cadenceObservedAt == now-1L && this.cadenceObservedPosition != null
				&& next.position().getY() == held.objective().position().getY()
				&& next.target().getPos().squaredDistanceTo(held.targetPosition()) <= 16.0D
				&& this.mob.getWorld() instanceof ServerWorld world
				&& blockedCadenceRegionLoaded(world,held.min(),held.max())
				&& ParkourTerrainRevision.revision(world,held.min(),held.max()) == held.terrainRevision()
				&& isSafe(live);
		if (valid) {
			Vec3d position = next.target().getPos();
			Vec3d motion = position.subtract(this.cadenceObservedPosition);
			double length = motion.horizontalLengthSquared();
			double course = this.cadenceCourseX*this.cadenceCourseX + this.cadenceCourseZ*this.cadenceCourseZ;
			valid = length <= 1.0D && Math.abs(motion.y) <= 0.25D
					&& !(length >= 0.0009D && course >= 0.0009D
							&& motion.x*this.cadenceCourseX + motion.z*this.cadenceCourseZ < 0.0D);
			Vec3d actor = this.mob.getPos();
			Vec3d delta = actor.subtract(this.partialWalkPreviousPosition);
			Vec3d toward = Vec3d.ofBottomCenter(live.getCurrentNodePos()).subtract(this.partialWalkPreviousPosition);
			if (live.getCurrentNodeIndex() > this.partialWalkPreviousNode
					|| delta.horizontalLengthSquared() >= 0.0025D && delta.x*toward.x + delta.z*toward.z > 0.0D) {
				this.partialWalkProgressAt = now;
			}
			valid = valid && delta.squaredDistanceTo(Vec3d.ZERO) <= 1.3225D
					&& live.getCurrentNodeIndex() >= this.partialWalkPreviousNode
					&& now-this.partialWalkProgressAt <= 2L;
			this.partialWalkPreviousPosition = actor;
			this.partialWalkPreviousNode = live.getCurrentNodeIndex();
		}
		if (!valid) {
			this.partialWalkCadence = null;
			this.nextProbeAt = 0L;
			return false;
		}
		return true;
	}

	/**
	 * A bounded scheduling-only commitment for stationary Named with no active
	 * unfinished navigation. Ordinary same-height runner motion does not make
	 * the already scheduled vanilla probe due earlier. All task, route, safety
	 * and fresh mutation-evidence decisions remain in their existing owners.
	 */
	private boolean observeBlockedProbeCadence(TraversalObjective next, long now) {
		if (!eligibleBlockedProbeCadence(next) || !(this.mob.getWorld() instanceof ServerWorld world)) {
			clearBlockedProbeCadence();
			return false;
		}
		Vec3d position = next.target().getPos();
		long revision = this.mob.getTraversalTargetRevision();
		boolean sameObservation = sameCadenceAuthority(this.cadenceObservedObjective, next)
				&& this.cadenceObservedTargetRevision == revision
				&& this.cadenceObservedPosition != null;
		boolean contiguous = sameObservation && this.cadenceObservedAt == now - 1L;
		boolean abrupt = !contiguous;
		if (contiguous) {
			double dx = position.x - this.cadenceObservedPosition.x;
			double dz = position.z - this.cadenceObservedPosition.z;
			double lengthSquared = dx * dx + dz * dz;
			double courseLengthSquared = this.cadenceCourseX * this.cadenceCourseX
					+ this.cadenceCourseZ * this.cadenceCourseZ;
			abrupt = lengthSquared > 1.0D
					|| Math.abs(position.y - this.cadenceObservedPosition.y) > 0.25D
					|| lengthSquared >= 0.0009D && courseLengthSquared >= 0.0009D
							&& dx * this.cadenceCourseX + dz * this.cadenceCourseZ < 0.0D;
			if (lengthSquared >= 0.0009D) {
				this.cadenceCourseX = dx;
				this.cadenceCourseZ = dz;
			}
		} else {
			this.cadenceCourseX = this.cadenceCourseZ = 0.0D;
		}
		this.cadenceObservedObjective = next;
		this.cadenceObservedPosition = position;
		this.cadenceObservedAt = now;
		this.cadenceObservedTargetRevision = revision;

		if (this.cadenceProbeObjective == null || now >= this.nextProbeAt) { return false; }
		Path live = this.mob.getNavigation().getCurrentPath();
		if (!this.mob.getBlockPos().equals(this.cadenceProbeStand)
				|| live != null && !live.isFinished()) {
			// A path may have been installed after the observation. Do not
			// change its schedule, even on a turn, outside the blocked scope.
			this.cadenceProbeObjective = null;
			return false;
		}
		if (!sameCadenceAuthority(this.cadenceProbeObjective, next)
				|| abrupt || this.cadenceProbeObjective.position().getY() != next.position().getY()
				|| position.squaredDistanceTo(this.cadenceProbeTargetPosition) > 16.0D) {
			this.nextProbeAt = 0L;
			this.cadenceProbeObjective = null;
			return false;
		}
		if (blockedCadenceGeometryChanged(world)) {
			this.nextProbeAt = 0L;
			this.cadenceProbeObjective = null;
			return false;
		}
		return true;
	}

	private boolean eligibleBlockedProbeCadence(TraversalObjective next) {
		return this.mob.getArchetype() == CrossedArchetype.NAMED_CREW
				&& next != null && next.kind() == TraversalObjective.Kind.PURSUIT
				&& next.target() instanceof PlayerEntity player
				&& this.mob.getTarget() == player && this.mob.isValidLiveTarget(player)
				&& next.position().equals(player.getBlockPos())
				&& this.pendingAction == null && !this.waterExit.isActive()
				&& !this.parkourReplay.isActive() && !this.parkourRoute.isActive()
				&& !this.movementKit.isActive() && this.v3Route == null
				&& !this.mob.isInFluid() && !this.mob.hasVehicle()
				&& !this.arrived;
	}

	private static boolean sameCadenceAuthority(TraversalObjective previous, TraversalObjective next) {
		return sameRetainedPillarObjective(previous, next)
				&& Double.compare(previous.speed(), next.speed()) == 0
				&& Double.compare(previous.arrivalDistanceSquared(), next.arrivalDistanceSquared()) == 0;
	}

	private void rememberBlockedProbeCadence(ServerWorld world, TraversalObjective next, boolean complete) {
		this.cadenceProbeObjective = null;
		Path live = this.mob.getNavigation().getCurrentPath();
		if (this.lastProbe != TraversalEscalation.Probe.FAILED || complete
				|| !eligibleBlockedProbeCadence(next) || live != null && !live.isFinished()) {
			return;
		}
		BlockPos stand = this.mob.getBlockPos().toImmutable();
		BlockPos min = stand.add(-1, -1, -1);
		BlockPos max = stand.add(1, 2, 1);
		if (!blockedCadenceRegionLoaded(world, min, max)) { return; }
		if (this.cadenceTerrainStates == null) { this.cadenceTerrainStates = new BlockState[36]; }
		int i = 0;
		for (BlockPos pos : BlockPos.iterate(min, max)) {
			this.cadenceTerrainStates[i++] = world.getBlockState(pos);
		}
		this.cadenceProbeStand = stand;
		this.cadenceTerrainMin = min;
		this.cadenceTerrainMax = max;
		this.cadenceTerrainRevision = ParkourTerrainRevision.revision(world, min, max);
		this.cadenceProbeTargetPosition = next.target().getPos();
		this.cadenceProbeObjective = next;
	}

	private boolean blockedCadenceGeometryChanged(ServerWorld world) {
		BlockPos min = this.cadenceTerrainMin, max = this.cadenceTerrainMax;
		if (!blockedCadenceRegionLoaded(world, min, max)) { return true; }
		long revision = ParkourTerrainRevision.revision(world, min, max);
		if (revision == this.cadenceTerrainRevision) { return false; }
		// The existing revision tracker is section-granular. Compare only the
		// actual local body/support cells when it changes, so unrelated block
		// edits elsewhere in a section do not spuriously restart this clock.
		int i = 0;
		for (BlockPos pos : BlockPos.iterate(min, max)) {
			if (!this.cadenceTerrainStates[i++].equals(world.getBlockState(pos))) { return true; }
		}
		this.cadenceTerrainRevision = revision;
		return false;
	}

	private static boolean blockedCadenceRegionLoaded(ServerWorld world, BlockPos min, BlockPos max) {
		for (int x = min.getX() >> 4; x <= max.getX() >> 4; x++) {
			for (int z = min.getZ() >> 4; z <= max.getZ() >> 4; z++) {
				if (!world.isChunkLoaded(ChunkPos.toLong(x, z))) { return false; }
			}
		}
		return true;
	}

	private void clearBlockedProbeCadence() {
		this.cadenceObservedObjective = this.cadenceProbeObjective = null;
		this.cadenceObservedPosition = this.cadenceProbeTargetPosition = null;
		this.cadenceObservedAt = this.cadenceObservedTargetRevision = Long.MIN_VALUE;
		this.cadenceCourseX = this.cadenceCourseZ = 0.0D;
	}

	private boolean acquireProbe(ServerWorld world, long now, int cost, boolean invalidated) {
		long sharedServerTick = world.getServer().getOverworld().getTime();
		return acquireProbe(
				PROBE_BUDGETS.computeIfAbsent(world.getServer(), ignored -> new TraversalProbeBudget(MAX_PROBES_PER_SERVER_TICK)),
				this.mob.getId(), now, sharedServerTick, cost, invalidated);
	}

	static boolean acquireProbe(
			TraversalProbeBudget budget,
			int actorId,
			long localNow,
			long sharedServerTick,
			int cost,
			boolean invalidated) {
		long retryDelay = probeRetryAt(localNow, actorId) - localNow;
		return budget.acquire(actorId, sharedServerTick, cost, invalidated, sharedServerTick + retryDelay);
	}

	static long probeRetryAt(long now, int actorId) {
		return now + 1L + Math.floorMod(actorId, 3);
	}

	static int freshProbeAdmissionCost(
			boolean sourceProbeReserved,
			boolean structureSearch,
			boolean arrivalCandidateProbe,
			boolean liveComplete) {
		return sourceProbeReserved || structureSearch && !arrivalCandidateProbe && !liveComplete ? 2 : 1;
	}

	/** Remaining real vanilla nodes for the already certified fresh partial. */
	private static List<BlockPos> remainingNaturalRouteCells(Path path) {
		if (path == null || path.isFinished() || path.getEnd() == null) {
			return List.of();
		}
		List<BlockPos> cells = new java.util.ArrayList<>(
				Math.max(0, path.getLength() - path.getCurrentNodeIndex()));
		for (int i = path.getCurrentNodeIndex(); i < path.getLength(); i++) {
			cells.add(path.getNode(i).getBlockPos().toImmutable());
		}
		return cells;
	}

	static boolean sharedRoutePreemptsUsefulPartial(
			boolean complete,
			boolean usefulPartial,
			boolean sharedRouteConflict) {
		return !complete && usefulPartial && sharedRouteConflict;
	}

	private boolean groundPursuitDebugEnabled(TraversalObjective pursuit) {
		return pursuit != null
				&& pursuit.kind() == TraversalObjective.Kind.PURSUIT
				&& pursuit.target() != null
				&& this.mob.getCommandTags().contains(GROUND_PURSUIT_DEBUG_TAG);
	}

	private long groundPursuitDebugRequestRevision() {
		return this.mob.getNavigation() instanceof CrossedNavigationRequest request
				? request.crossedNomad$getRequestRevision()
				: Long.MIN_VALUE;
	}

	private void resetGroundPursuitDebug() {
		this.groundPursuitDebugInitialized = false;
		this.groundPursuitDebugWasOnGround = false;
		this.groundPursuitDebugPreviousPos = null;
		this.groundPursuitDebugPreviousYaw = 0.0F;
		this.groundPursuitDebugPath = null;
		this.groundPursuitDebugNodeIndex = -1;
		this.groundPursuitDebugRequest = Long.MIN_VALUE;
	}

	private void debugGroundPursuitMotion(long now, TraversalObjective pursuit, boolean changed, boolean targetDrift) {
		if (!groundPursuitDebugEnabled(pursuit)) {
			resetGroundPursuitDebug();
			return;
		}

		Path path = this.mob.getNavigation().getCurrentPath();
		long request = groundPursuitDebugRequestRevision();
		int nodeIndex = path == null ? -1 : path.getCurrentNodeIndex();
		MoveControlAccessor move = (MoveControlAccessor) this.mob.getMoveControl();
		Vec3d pos = this.mob.getPos();
		boolean onGround = this.mob.isOnGround();

		if (!this.groundPursuitDebugInitialized) {
			this.groundPursuitDebugInitialized = true;
			CrossedNomad.LOGGER.info(
					"[GroundPursuitDebug] event=START tick={} mob={} uuid={} target={} actorPos={} targetPos={} request={} path={}",
					now, this.mob.getId(), this.mob.getUuid(), pursuit.target().getUuid(), pos, pursuit.target().getPos(),
					request, groundPursuitPathReceipt(path));
		} else {
			Vec3d previous = this.groundPursuitDebugPreviousPos;
			if (this.groundPursuitDebugWasOnGround && !onGround) {
				Vec3d velocity = this.mob.getVelocity();
				BlockPos actorBlock = this.mob.getBlockPos();
				BlockState state = this.mob.getWorld().getBlockState(actorBlock);
				double collisionTop = state.getCollisionShape(this.mob.getWorld(), actorBlock).isEmpty()
						? Double.NaN
						: actorBlock.getY() + state.getCollisionShape(this.mob.getWorld(), actorBlock).getMax(Direction.Axis.Y);
				double dx = move.crossedNomad$getTargetX() - this.mob.getX();
				double dz = move.crossedNomad$getTargetZ() - this.mob.getZ();
				CrossedNomad.LOGGER.info(
						"[GroundPursuitDebug] event=TAKEOFF tick={} mob={} kind={} pos={} velocity={} moveTarget=({},{},{}) dy={} horizontalDistanceSq={} stepHeight={} actorBlock={} block={} collisionTop={} moveSpeed={} request={} path={} node={}",
						now, this.mob.getId(), velocity.y > 0.08D ? "powered" : "drop", pos, velocity,
						move.crossedNomad$getTargetX(), move.crossedNomad$getTargetY(), move.crossedNomad$getTargetZ(),
						move.crossedNomad$getTargetY() - this.mob.getY(), dx * dx + dz * dz, this.mob.getStepHeight(),
						actorBlock, state, collisionTop, move.crossedNomad$getSpeed(), request, groundPursuitPathReceipt(path), nodeIndex);
			} else if (!this.groundPursuitDebugWasOnGround && onGround) {
				CrossedNomad.LOGGER.info(
						"[GroundPursuitDebug] event=LAND tick={} mob={} pos={} velocity={} request={} path={} node={}",
						now, this.mob.getId(), pos, this.mob.getVelocity(), request, groundPursuitPathReceipt(path), nodeIndex);
			}

			if (previous != null) {
				Vec3d step = pos.subtract(previous);
				Vec3d toward = pursuit.target().getPos().subtract(previous).multiply(1.0D, 0.0D, 1.0D);
				double horizontal = step.x * step.x + step.z * step.z;
				double along = toward.horizontalLengthSquared() < 1.0E-6D
						? 0.0D
						: (step.x * toward.x + step.z * toward.z) / Math.sqrt(toward.horizontalLengthSquared());
				float yawDelta = Math.abs(MathHelper.wrapDegrees(this.mob.getYaw() - this.groundPursuitDebugPreviousYaw));
				if (horizontal >= 0.0025D && (along < -0.03D || yawDelta >= 90.0F)) {
					CrossedNomad.LOGGER.info(
							"[GroundPursuitDebug] event=TURN tick={} mob={} pos={} step={} along={} yaw={} yawDelta={} targetPos={} request={} path={} node={}",
							now, this.mob.getId(), pos, step, along, this.mob.getYaw(), yawDelta, pursuit.target().getPos(),
							request, groundPursuitPathReceipt(path), nodeIndex);
				}
			}
		}

		if (path != this.groundPursuitDebugPath || nodeIndex != this.groundPursuitDebugNodeIndex
				|| request != this.groundPursuitDebugRequest) {
			CrossedNomad.LOGGER.info(
					"[GroundPursuitDebug] event=NAV_NODE tick={} mob={} changed={} targetDrift={} actorPos={} onGround={} request={} previousRequest={} path={} previousPathId={} moveTarget=({},{},{}) moveSpeed={}",
					now, this.mob.getId(), changed, targetDrift, pos, onGround, request, this.groundPursuitDebugRequest,
					groundPursuitPathReceipt(path), groundPursuitPathId(this.groundPursuitDebugPath),
					move.crossedNomad$getTargetX(), move.crossedNomad$getTargetY(), move.crossedNomad$getTargetZ(),
					move.crossedNomad$getSpeed());
		}

		this.groundPursuitDebugWasOnGround = onGround;
		this.groundPursuitDebugPreviousPos = pos;
		this.groundPursuitDebugPreviousYaw = this.mob.getYaw();
		this.groundPursuitDebugPath = path;
		this.groundPursuitDebugNodeIndex = nodeIndex;
		this.groundPursuitDebugRequest = request;
	}

	private void debugGroundPursuitProbe(
			long now,
			TraversalObjective pursuit,
			boolean changed,
			boolean targetDrift,
			Path live,
			Path fresh,
			boolean complete,
			boolean usefulPartial) {
		if (!groundPursuitDebugEnabled(pursuit)) {
			return;
		}
		CrossedNomad.LOGGER.info(
				"[GroundPursuitDebug] event=PROBE tick={} mob={} targetBlock={} changed={} targetDrift={} request={} live={} fresh={} complete={} usefulPartial={} arrived={}",
				now, this.mob.getId(), pursuit.position(), changed, targetDrift, groundPursuitDebugRequestRevision(),
				groundPursuitPathReceipt(live), groundPursuitPathReceipt(fresh), complete, usefulPartial, this.arrived);
	}

	private void debugGroundPursuitReissue(
			long now,
			TraversalObjective pursuit,
			String reason,
			long requestBefore,
			Path pathBefore,
			Path pathAfter) {
		if (!groundPursuitDebugEnabled(pursuit)) {
			return;
		}
		CrossedNomad.LOGGER.info(
				"[GroundPursuitDebug] event=REISSUE tick={} mob={} reason={} targetBlock={} requestBefore={} requestAfter={} pathBefore={} pathAfter={}",
				now, this.mob.getId(), reason, pursuit.position(), requestBefore, groundPursuitDebugRequestRevision(),
				groundPursuitPathReceipt(pathBefore), groundPursuitPathReceipt(pathAfter));
	}

	private static String groundPursuitPathReceipt(Path path) {
		if (path == null) {
			return "null";
		}
		int index = path.getCurrentNodeIndex();
		String current = index >= 0 && index < path.getLength() ? String.valueOf(path.getNodePos(index)) : "none";
		String next = index + 1 >= 0 && index + 1 < path.getLength() ? String.valueOf(path.getNodePos(index + 1)) : "none";
		return "id=" + groundPursuitPathId(path)
				+ ",index=" + index + "/" + path.getLength()
				+ ",current=" + current + ",next=" + next
				+ ",end=" + (path.getEnd() == null ? "none" : path.getEnd().getBlockPos())
				+ ",reaches=" + path.reachesTarget() + ",finished=" + path.isFinished();
	}

	private static int groundPursuitPathId(Path path) {
		return path == null ? 0 : System.identityHashCode(path);
	}

	public boolean isEscalationConfirmed() { return this.escalation.isConfirmed(); }
	public boolean isCrowdPassageYielding() {
		return this.crowdYieldUntil > this.mob.getWorld().getTime()
				&& crowdPassageEligible(this.crowdYieldTarget)
				&& isLiveCrowdBlocker(this.crowdYieldBlocker, this.crowdYieldTarget);
	}
	public boolean hasArrived() { return this.arrived; }
	public long getFreshProbeCount() { return this.freshProbeCount; }
	public int getFullSafetyScanCount() { return this.fullSafetyScanCount; }
		public TraversalObjective getObjective() { return this.objective; }
	/** Whether the last look at it found a way on from here. */
	public boolean knowsWay() { return this.lastProbe == TraversalEscalation.Probe.USABLE; }
		public String getDebugStateKey() {
			LivingEntity target = this.objective == null ? null : this.objective.target();
			String objectiveKey = this.objective == null
					? "none"
					: this.objective.kind() + ":" + this.objective.token() + ":" + this.objective.dimension().getValue()
							+ ":" + this.objective.position() + ":target="
							+ (target == null ? "none" : target.getUuid())
							+ ":advisory=" + this.objective.advisoryActionPos();
			String actionKey = this.pendingAction == null
					? "none"
					: this.pendingAction.type() + ":" + this.pendingAction.blockPos()
							+ ":source=" + this.pendingAction.sourcePos()
							+ ":stand=" + this.pendingAction.standPos();
			return "objective=" + objectiveKey
					+ "|probe=" + this.lastProbe
					+ "|probeCount=" + this.freshProbeCount
					+ "|arrived=" + this.arrived
					+ "|escalation=" + this.escalation.isConfirmed()
					+ "|action=" + actionKey
					+ "|cancel=" + this.lastTerrainCancellation
					+ "|constructionStarts=" + this.constructionStarts
					+ "|breachStarts=" + this.breachStarts
					+ "|routeReserved=" + this.plannedRouteReserved
					+ "|waterExit=" + this.waterExit.isActive()
					+ "|pillarBase=" + this.retainedPillarBaseY
					+ "|pillarStand=" + this.retainedPillarStand
					+ "|pillarSupports=" + this.retainedPillarSupports.size();
		}
		public String getDebugSummary() {
		if (isSwimPursuing()) { return this.swimSteering.debug(); }
		if (this.waterExit.isActive()) { return this.waterExit.debug(); }
		if (this.pendingAction != null && service().isActive()) { return service().debug(); }
		return "traversal " + (this.objective == null ? "idle" : this.objective.kind())
				+ (this.pendingAction == null && this.lastTerrainCancellation != null
						&& this.mob.getWorld().getTime() - this.lastTerrainCancellationAt <= 120L
						? " cancel=" + this.lastTerrainCancellation : "")
				+ " probe=" + this.lastProbe + " count=" + this.freshProbeCount
					+ " arrived=" + this.arrived + " escalation=" + this.escalation.isConfirmed()
				+ " action=" + this.pendingAction + " constructionStarts=" + this.constructionStarts + " breachStarts=" + this.breachStarts
				+ (this.parkourRoute.isActive() ? " parkourRoute=" + this.parkourRoute.remainingHops() : "");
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

	private enum PlannerSite { V3, CLIMB, WATER, TERRAIN, TERRAIN_BREAK, PARKOUR, FRONT_WALL }

	private record PlannerAuthority(TraversalObjective.Kind kind, UUID token,
			net.minecraft.registry.RegistryKey<net.minecraft.world.World> dimension,
			UUID targetId, boolean destructive, BlockPos advisory) {
		static PlannerAuthority of(TraversalObjective objective) {
			if (objective == null) return null;
			return new PlannerAuthority(objective.kind(), objective.token(),
					objective.dimension(),
					objective.target() == null ? null : objective.target().getUuid(),
					objective.destructiveEntryAllowed(), objective.advisoryActionPos());
		}
	}

	/** Existing identities and flags only. Reading this cannot grant a lease or replan. */
	private String p43SchedulerTraceContext(PlannerSite site) {
		TraversalObjective task = this.objective;
		return "site=" + site
				+ "|taskKind=" + (task == null ? "none" : task.kind())
				+ "|taskToken=" + (task == null ? "none" : task.token())
				+ "|taskPosition=" + (task == null ? "none" : task.position())
				+ "|targetRevision=" + this.mob.getTraversalTargetRevision()
				+ "|evidenceRevision=" + this.mob.getTraversalEvidenceRevision()
				+ "|navigationRevision=" + groundPursuitDebugRequestRevision()
				+ "|ownedRequest=" + this.ownedRequest
				+ "|ownsPath=" + (this.ownedPath != null)
				+ "|plannedRouteReserved=" + this.plannedRouteReserved
				+ "|sourceProbeReserved=" + this.sourceProbeReserved
				+ "|pendingAction=" + (this.pendingAction == null ? "none" : this.pendingAction.type())
				+ "|constructionTaskToken=" + (this.pendingConstructionObjective == null
						? "none" : this.pendingConstructionObjective.token())
				+ "|breachTaskToken=" + (this.pendingBreachObjective == null
						? "none" : this.pendingBreachObjective.token());
	}

	private boolean preferDeniedTerrainAdmission(ServerWorld world, TraversalObjective next, long now) {
		return this.pendingAction == null && this.mob.getArchetype() == CrossedArchetype.NAMED_CREW
				&& next.kind() == TraversalObjective.Kind.PURSUIT && next.target() instanceof PlayerEntity player
				&& this.mob.getTarget() == player && this.mob.isValidLiveTarget(player)
				&& this.mob.isOnGround() && !this.mob.isInFluid() && !this.mob.hasVehicle()
				&& this.escalation.isConfirmed() && now >= this.nextTerrainPlanAt
				&& PressureSettings.isTerrainTraversalEnabled()
				&& CrossedWorldModificationPolicy.isMobWorldModificationAllowed(world)
				&& (allowsConstruction(next) || mayBreach(next))
				&& this.terrainAdmissionPreference.consume(PlannerAuthority.of(next), this.mob.getBlockPos(), now);
	}

	private synchronized boolean tryAcquirePlannerSlot(ServerWorld world, PlannerSite site) {
		// Diagnostic-only side channel. All six real scheduler call sites are
		// visible, so a V3/CLIMB/PARKOUR grant clears an actor's test-side
		// pending demand just as it clears the scheduler's actor-wide ticket.
		String observedSite = this.p43GameTestTelemetryEnabled
				? p43GameTestObservedSite(site) : null;
		String eventKey = p43GameTestBeforeFairAdmission(world, observedSite);
		// Use the same shared overworld clock as the approved R4c planner cap,
		// including deterministic tick-sprint where the outer server counter stops.
		MinecraftServer server = world.getServer();
		long serverTick = server.getOverworld().getTime();
		PlannerAuthority authority = PlannerAuthority.of(this.objective);
		var key = new CrossedFairPlannerBudget.ActorKey(this.mob.getId(), this.mob.getUuid());
		WeakReference<CrossedTraversalGoal> owner = new WeakReference<>(this);
		CrossedFairPlannerBudget.Eligibility eligibility = tick -> {
			CrossedTraversalGoal goal = owner.get();
			return goal == null
					? CrossedFairPlannerBudget.Readiness.REVOKED
					: goal.plannerTicketReadiness(site, authority);
		};
		String traceContext = this.p43SchedulerTraceEnabled
				? p43SchedulerTraceContext(site) : null;
		CrossedFairPlannerBudget.TraceSink traceSink = this.p43SchedulerTraceEnabled
				? this::p43RecordSchedulerTrace : null;
		final boolean admitted;
		synchronized (CrossedTraversalGoal.class) {
			admitted = PLANNER_BUDGETS
					.computeIfAbsent(server, unused -> new CrossedFairPlannerBudget(MAX_PLANS_PER_SERVER_TICK))
					.acquire(key, serverTick, authority, eligibility,
							site.name(), traceContext, traceSink);
		}
		if (site == PlannerSite.TERRAIN || site == PlannerSite.FRONT_WALL) {
			if (admitted) this.terrainAdmissionPreference.clear();
			else if (this.pendingAction == null) this.terrainAdmissionPreference.noteDenied(
					authority, this.mob.getBlockPos(), world.getTime());
		}
		p43GameTestAfterFairAdmission(world, observedSite, eventKey, admitted);
		return admitted;
	}

	/**
	 * A cheap and side-effect-free forecast for existing denied requests.
	 * A dormant actor holds its ticket but never reserves a planner slot.
	 * The real Goal caller still performs every original safety check.
	 */
	private CrossedFairPlannerBudget.Readiness plannerTicketReadiness(
			PlannerSite site, PlannerAuthority expected) {
		if (!this.mob.isAlive() || this.mob.isRemoved()
				|| !(this.mob.getWorld() instanceof ServerWorld world)
				|| !java.util.Objects.equals(expected, PlannerAuthority.of(this.objective))
				|| this.objective == null
				|| this.objective.target() != null && (!this.objective.target().isAlive()
						|| this.objective.target().isRemoved()
						|| this.objective.target().getWorld() != this.mob.getWorld())) {
			return CrossedFairPlannerBudget.Readiness.REVOKED;
		}
		if (site == PlannerSite.TERRAIN_BREAK) {
			// A second pass only exists immediately after the first terrain call.
			// A historical second-pass denial must never reserve next tick's slots.
			return CrossedFairPlannerBudget.Readiness.REVOKED;
		}
		long now = this.mob.getWorld().getTime();
		if (this.objective.target() instanceof PlayerEntity swimmer
				&& CrossedSwimPursuit.isWaterTarget(this.mob, swimmer)
				&& (site == PlannerSite.WATER
				|| isSwimPursuing())) {
			// A wet target cannot justify a dry-bank exit. A recent certified swim
			// also makes prior land/terrain planner reservations obsolete.
			return CrossedFairPlannerBudget.Readiness.REVOKED;
		}
		if (site == PlannerSite.WATER) {
			if (!this.waterExit.isAtWaterSource()) {
				return CrossedFairPlannerBudget.Readiness.REVOKED;
			}
			return now >= this.nextTerrainPlanAt && PressureSettings.isTerrainTraversalEnabled()
					? CrossedFairPlannerBudget.Readiness.READY
					: CrossedFairPlannerBudget.Readiness.DORMANT;
		}
		// A reserved alternate stair source is a real FRONT_WALL caller even
		// though pendingAction is set. Its tick resets nextProbeAt on arrival.
		// Forecast only the arrived, unexpired source; actual mutation permission,
		// lease refresh and the fresh failed probe still belong to the real caller.
		if (site == PlannerSite.FRONT_WALL && this.pendingAction != null) {
			FrontWallStairWitness w = this.frontWallStair;
			if (w != null && w.needsSourceRecertification() && w.action().equals(this.pendingAction)
					&& !service().isActive() && this.plannedRouteReserved && now <= this.taskExpiresAt
					&& now <= w.expiresAt() && sameRetainedPillarObjective(w.objective(), this.objective)
					&& PressureSettings.isTerrainTraversalEnabled()
					&& CrossedWorldModificationPolicy.isMobWorldModificationAllowed(world)) {
				return now >= this.probeDeniedUntil && atPendingActionSource()
						&& !this.parkourReplay.isActive() && !this.movementKit.isActive()
						? CrossedFairPlannerBudget.Readiness.READY : CrossedFairPlannerBudget.Readiness.DORMANT;
			}
			return CrossedFairPlannerBudget.Readiness.DORMANT;
		}
		if (now < this.nextProbeAt || now < this.probeDeniedUntil
				|| this.pendingAction != null || this.parkourReplay.isActive()
				|| this.movementKit.isActive()) {
			return CrossedFairPlannerBudget.Readiness.DORMANT;
		}
		if (site == PlannerSite.TERRAIN) {
			if (!PressureSettings.isTerrainTraversalEnabled()
					|| !CrossedWorldModificationPolicy.isMobWorldModificationAllowed(world)
					|| !this.escalation.isConfirmed()) {
				return CrossedFairPlannerBudget.Readiness.DORMANT;
			}
			return now >= this.nextTerrainPlanAt
					? CrossedFairPlannerBudget.Readiness.READY
					: CrossedFairPlannerBudget.Readiness.DORMANT;
		}
		// These optional V3/climb/parkour paths can be attempted only after a
		// fresh admitted probe. The real path-dependent preconditions still
		// decide whether the actor actually reaches its admission site.
		return this.mob.isOnGround() || this.mob.isInFluid()
				? CrossedFairPlannerBudget.Readiness.READY
				: CrossedFairPlannerBudget.Readiness.DORMANT;
	}

	private void revokePlannerTicket() {
		this.terrainAdmissionPreference.clear();
		if (this.p43GameTestDeniedKey != null
				&& this.mob.getWorld() instanceof ServerWorld p43World) {
			p43GameTestEvent(p43World, "WITHDRAWN", "GOAL_STOP",
					this.p43GameTestDeniedKey, "", "", 0L, 0L);
			this.p43GameTestDeniedKey = null;
		}
		if (!(this.mob.getWorld() instanceof ServerWorld world)) return;
		synchronized (CrossedTraversalGoal.class) {
			CrossedFairPlannerBudget budget = PLANNER_BUDGETS.get(world.getServer());
			if (budget != null) {
				var actor = new CrossedFairPlannerBudget.ActorKey(this.mob.getId(), this.mob.getUuid());
				if (this.p43SchedulerTraceEnabled) {
					budget.revoke(actor, world.getServer().getOverworld().getTime(), "GOAL_STOP",
							p43SchedulerTraceContext(null),
							this::p43RecordSchedulerTrace);
				} else {
					budget.revoke(actor);
				}
			}
		}
	}

	public static synchronized void clearPlannerBudget() {
		PLANNER_BUDGETS.clear();
	}
}
