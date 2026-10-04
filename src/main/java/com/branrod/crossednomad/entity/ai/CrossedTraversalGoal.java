package com.branrod.crossednomad.entity.ai;

import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

import com.branrod.crossednomad.CrossedNomad;
import com.branrod.crossednomad.entity.Crossed;
import com.branrod.crossednomad.entity.CrossedArchetype;
import com.branrod.crossednomad.entity.ai.CrossedTerrainPlanner.TerrainAction;
import com.branrod.crossednomad.entity.ai.CrossedTerrainPlanner.ActionType;
import com.branrod.crossednomad.entity.ai.CrossedTerrainPlanner.TerrainActionKey;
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
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.server.MinecraftServer;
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
	private static final int MAX_PLANS_PER_SERVER_TICK = 4;
	private static MinecraftServer plannerBudgetServer;
	private static long plannerBudgetTick = Long.MIN_VALUE;
	private static int plannerBudgetUsed;
	private static final int MAX_PROBES_PER_SERVER_TICK = 32;
	private static final double RANGED_REPOSITION_DISTANCE_SQUARED = 45.0D;
	private static final double RANGED_BLOCKED_REPOSITION_DISTANCE_SQUARED = 324.0D;
	private static final double RANGED_REPOSITION_DISTANCE = 6.0D;
	private static final double RANGED_REPOSITION_SPEED = 1.08D;
	private static final int RANGED_REPOSITION_RECHECK_TICKS = 18;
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
	private static final int TERMINAL_EDGE_HOLD_TICKS = 80;
	private static final double TERMINAL_EDGE_HOLD_RADIUS_SQUARED = 4.0D;
	private static final double RETAINED_CONSTRUCTION_TARGET_DRIFT_SQUARED = 2.0D;
	private static final int MAX_EXHAUSTED_PARTIAL_ENDS = 4;
	private static final double PARKOUR_REPLAY_MIN_SPEED = 1.25D;
	private static final double PARKOUR_STAND_VERTICAL_TOLERANCE = 0.75D;
	private static final long AUTONOMOUS_PARKOUR_RETRY_TICKS = 40L;
	// Probes fire almost every tick while a player runs. A search that found nothing from this
	// stand is not repeated until Named moves, the pursuit target shifts, or this window passes.
	private static final long FAILED_PARKOUR_PLAN_RETRY_TICKS = 10L;
	private static final double FAILED_PARKOUR_PLAN_TARGET_DRIFT_SQUARED = 4.0D;
	private static final Map<MinecraftServer, TraversalProbeBudget> PROBE_BUDGETS = new WeakHashMap<>();
	private final Crossed mob;
	private final List<CrossedObjectiveProvider> providers;
	private final CrossedTraversalGuidance guidance;
	private final TraversalEscalation escalation = new TraversalEscalation();
	private final PlayerParkourTrail parkourTrail = new PlayerParkourTrail();
	private final PlayerParkourReplay parkourReplay = new PlayerParkourReplay();
	private final PursuitTargetPredictor parkourTargetMotion = new PursuitTargetPredictor();
	private final ParkourRouteCommitment parkourRoute = new ParkourRouteCommitment();
	private boolean activeParkourAutonomous;
	/** Launch origin used by both planning-time and live collision revalidation of the active jump. */
	private Vec3d activeParkourValidationOrigin;
	private PlayerParkourTrail.Link lastCompletedAutonomousParkour;
	private BlockPos failedAutonomousParkourLaunch;
	private BlockPos failedAutonomousParkourLanding;
	private long failedAutonomousParkourUntil = Long.MIN_VALUE;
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
	private long nextProbeAt;
	private long freshProbeCount;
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
	private boolean followingConstructionContinuation;
	// A successfully completed consecutive PILLAR_UP run is real traversal progress
	// across exact-task replans. Preserve the original run base plus the real supports
	// only while the actor remains on that committed top for the same objective.
	private int retainedPillarBaseY = Integer.MIN_VALUE;
	private BlockPos retainedPillarStand;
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
	private TraversalObjective pendingConstructionObjective;
	private TraversalObjective pendingBreachObjective;
	private CrossedBreachEnclosure breachEnclosure;
	private final Map<BlockPos, BlockState> taskTerrain = new HashMap<>();
	private long taskExpiresAt;
	private long nextTerrainPlanAt;
	private long lastFreshProbeAt = Long.MIN_VALUE;
	private int constructionStarts;
	private boolean sourceProbeReserved;
	private boolean plannedRouteReserved;
	private boolean ownedRangedReposition;
	private long nextRangedRepositionAt;
	private int failedRangedRepositions;
	private long rangedRepositionBlockedUntil;
	private int failedTerrainPlanAttempts;
	private boolean worldModificationRestricted;
	private Path certifiedSafePath;
	private TraversalObjective certifiedSafeObjective;
	private long certifiedEvidenceRevision = Long.MIN_VALUE;
	private long certifiedTargetRevision = Long.MIN_VALUE;
	private int fullSafetyScanCount;
	private LivingEntity crowdYieldTarget;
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
		this.construction = new CrossedConstructionService(mob);
		this.breach = new CrossedBreachService(mob);
		this.opening = new CrossedOpeningService(mob);
		this.waterExit = new CrossedWaterExitService(mob);
		this.villageDisruption = new CrossedVillageDisruptionService(mob);
		setControls(EnumSet.of(Control.MOVE));
	}

	@Override
	public boolean canStart() {
		if (this.construction.isCommittedJumping() || this.construction.isLanding()
				|| this.breach.isSettling() || this.opening.isCommittedFall()
				|| this.villageDisruption.isActive()) {
			clearSchedulerPreflight();
			return true;
		}
		if (this.parkourReplay.isActive()) {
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
				&& !this.parkourReplay.isActive();
	}

	@Override
	public boolean shouldRunEveryTick() { return true; }

	@Override
	public void start() {
		clearTerminalEdgeHold();
		clearRetainedPillarContinuity();
		this.terminalEdgeLastArmedRequest = -1L;
		this.terminalEdgeSafetyEvidenceAt = Long.MIN_VALUE;
		this.objective = null;
		this.objectiveAnchor = null;
		this.nextProbeAt = 0L;
		resetEscalationEvidence();
	}

	@Override
	public void stop() {
		clearTerminalEdgeHold();
		this.terminalEdgeLastArmedRequest = -1L;
		this.terminalEdgeSafetyEvidenceAt = Long.MIN_VALUE;
		clearSchedulerPreflight();
		clearGuidanceRawObjective();
		CrossedObjectiveProviders.retireWarningActivityForTraversalStop(this.providers, this.mob);
		this.guidance.stop();
		cancelTerrainTask("goal-stopped");
		this.villageDisruption.cancel();
		this.parkourReplay.reset();
		this.activeParkourAutonomous = false;
		this.lastCompletedAutonomousParkour = null;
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
		this.arrivalCheckObjective = null;
		if (this.construction.isCommittedJumping() || this.construction.isLanding()) {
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
			// Opening the hatch makes descent irreversible. Finish only the bounded fall
			// observation before resolving a new objective or probing another route.
			if (!this.mob.isAlive() || !this.opening.isValid(this.mob.getWorld().getTime())) {
				cancelTerrainTask("committed-opening-invalid");
			} else {
				tickExactTask(this.mob.getWorld().getTime());
			}
			return;
		}
		if (this.parkourReplay.isActive() && tickActiveParkourReplay()) {
			return;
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
		boolean changed = !next.sameDestination(this.objectiveAnchor);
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
				boolean invalidated = (changed || targetDrift || rejoinDrift)
						&& !retainWaterExit && !retainBreach && !retainConstruction;
					if (invalidated) {
						clearTerminalEdgeHold();
						clearExhaustedPartialEnds();
						if (!sameRetainedPillarObjective(this.retainedPillarObjective, next)) {
							clearRetainedPillarContinuity();
						}
					this.terminalEdgeSafetyEvidenceAt = Long.MIN_VALUE;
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
			this.nextProbeAt = 0L;
			this.arrived = false;
			clearPathSafetyCertification();
			resetCrowdPassageState();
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
				this.arrived = false;
				return;
			}
				if (this.arrived && !isArrived(next)) {
				invalidated = true;
				this.arrived = false;
				this.nextProbeAt = 0L;
			}
			if (this.waterExit.isActive()) {
				stopOwnedPath();
				tickWaterExitTask(now);
				return;
			}
				if (this.pendingAction == null
						&& !isArrived(next)
						&& this.waterExit.isAtWaterSource()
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
				brakeFinishedPartialAtUnsupportedEdge(live, liveComplete, now);
			boolean progressed = observeProgress(now, live);
			if (handleCrowdPassageYield(next, now, progressed, resolutionTarget)) {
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
					} else if (service().isActive() || service().atSource(this.pendingAction)) {
				// Exact work still requires a same-tick failed objective probe. While merely
				// travelling to the source, keep the normal cadence instead of recomputing A*
				// every server tick.
				this.nextProbeAt = 0L;
			}
		}

		if (now < this.nextProbeAt || now < this.probeDeniedUntil) {
			return;
		}
		this.sourceProbeReserved = this.pendingAction != null && !service().isActive()
				&& !service().atSource(this.pendingAction) && !hasTaskApproach();
			boolean arrivalCandidateProbe = next.kind() == TraversalObjective.Kind.STRUCTURE_SEARCH
					&& this.guidance.isArrivalSearch() && !liveComplete;
				// An opened shell or newly altered interior can provide a real vanilla exit.
				// Reserve the extra probe atomically; denial cannot authorize mutation.
				boolean shellOpened = this.pendingAction != null && this.breachEnclosure != null
						&& this.breachEnclosure.hasOpenedShell(this.mob);
				boolean interiorChanged = this.pendingAction != null && this.breachEnclosure != null
						&& this.breachEnclosure.hasPotentialInteriorEscapeChange(this.mob, now);
				boolean potentialExit = shellOpened || interiorChanged;
				int probeCost = freshProbeAdmissionCost(
						this.sourceProbeReserved, next.kind() == TraversalObjective.Kind.STRUCTURE_SEARCH,
						arrivalCandidateProbe, liveComplete) + (potentialExit ? 1 : 0);
				if (!(this.mob.getWorld() instanceof ServerWorld world)
						|| !(this.mob.getNavigation() instanceof EntityNavigationAccessor)
						|| !this.mob.isOnGround() && !this.mob.isInFluid() && !this.mob.hasVehicle()
						|| !acquireProbe(world, now, probeCost, invalidated)) {
					this.lastProbe = TraversalEscalation.Probe.UNKNOWN;
					this.terminalEdgeSafetyEvidenceAt = Long.MIN_VALUE;
			this.escalation.recordFreshProbe(now, this.lastProbe);
				this.probeDeniedUntil = probeRetryAt(now, this.mob.getId());
			return;
		}

		this.nextProbeAt = now + PROBE_INTERVAL;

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
			this.arrived = isArrived(next);
			boolean complete = fresh == live ? liveComplete : isComplete(fresh, next);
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
					debugGroundPursuitProbe(now, next, changed, targetDrift, live, fresh, complete, usefulPartial);
					boolean continuationPartial = usefulPartial && !complete
							&& isConstructionContinuation(fresh, this.constructionContinuationStand);
					boolean sharedRouteConflict = usefulPartial
							&& CrossedTerrainCoordinator.shouldYieldToSharedRoute(
									this.mob, next.position(), next.token());
				this.lastProbe = complete || usefulPartial || this.arrived
						? TraversalEscalation.Probe.USABLE : TraversalEscalation.Probe.FAILED;
				if (continuationPartial) {
					this.escalation.recordConstructionContinuationProbe();
				} else {
					this.escalation.recordFreshProbe(now, this.lastProbe);
					clearConstructionContinuation();
				}
				if (complete) {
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

		// Coordinate arrival retires travel at its radius; entity pursuit keeps its live-route behavior.
			if ((!this.arrived || next.target() != null) && liveComplete && !live.isFinished()) {
				cancelTerrainTask("safe-live-complete-path");
				resetTerrainPlanBackoff(now);
				if (next == raw) { this.guidance.publish(raw, live, true); }
			// A transient failed recomputation cannot evict a still-valid natural route.
			resetEscalationEvidence();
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
			if (complete || usefulPartial) {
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
						&& tryStartParkourReplay(world, next, now)) {
					return;
				}
				if (usefulPartial) {
					long requestBefore = groundPursuitDebugRequestRevision();
					Path pathBefore = this.mob.getNavigation().getCurrentPath();
					if (this.mob.getNavigation().startMovingAlong(fresh, next.speed())) {
						rememberOwnedPath(next.target() == null ? 0 : 1, false);
						debugGroundPursuitReissue(now, next, "useful-partial", requestBefore, pathBefore,
								this.mob.getNavigation().getCurrentPath());
					this.adoptedPartialEnd = fresh.getEnd().getBlockPos().toImmutable();
					this.followingConstructionContinuation = continuationPartial;
				}
				if (!continuationPartial) { resetEscalationEvidence(); }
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
								&& tryStartParkourReplay(world, next, now)) {
							return;
						}
						if (this.pendingAction == null
								&& this.escalation.isConfirmed() && this.guidance.selectAlternative(raw)) { return; }
					}
			if (this.lastProbe == TraversalEscalation.Probe.FAILED
					&& CrossedTerrainCoordinator.shouldYieldToSharedRoute(
							this.mob, next.position(), next.token())) {
				cancelTerrainTask("shared-route-failed-probe-yield");
					stopOwnedPath();
					resetTerrainPlanBackoff(now);
					return;
				}
					if (!complete && (this.pendingAction != null || this.escalation.isConfirmed())) {
				if (this.pendingAction == null) { planTerrain(world, now); }
			if (this.pendingAction != null) {
				approachOrExecute(world, now);
				return;
			}
		}
				if (complete) {
				long requestBefore = groundPursuitDebugRequestRevision();
				Path pathBefore = this.mob.getNavigation().getCurrentPath();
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

	private boolean tryStartImmediateWaterExit(ServerWorld world, long now) {
		if (world == null || this.objective == null || now < this.nextTerrainPlanAt
				|| !PressureSettings.isTerrainTraversalEnabled() || !this.waterExit.isAtWaterSource()) {
			return false;
		}
		if (!tryAcquirePlannerSlot(world)) {
			this.nextTerrainPlanAt = Math.max(this.nextTerrainPlanAt, probeRetryAt(now, this.mob.getId()));
			return false;
		}

		this.nextTerrainPlanAt = now + PressureSettings.getTerrainReplanCooldownTicks();
		boolean modificationAllowed = CrossedWorldModificationPolicy.isMobWorldModificationAllowed(world);
		var failures = new HashSet<TerrainActionKey>(this.waterExit.failedActions(now));
		TerrainPlan planned = CrossedTerrainPlanner.findPlan(
				this.mob,
				this.objective.position(),
				modificationAllowed && allowsConstruction(this.objective),
				modificationAllowed && allowsBreaching(this.objective) && !this.mob.isTerrainBreakRecoveryActive(),
				modificationAllowed && allowsOpeningContinuation(this.objective),
				failures,
				this.objective.arrivalDistanceSquared(),
				1).orElse(null);
		TerrainPlan route = waterExitPrefix(planned);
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

	private void planTerrain(ServerWorld world, long now) {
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
				|| !allowsConstruction(this.objective) && !allowsBreaching(this.objective)) {
			return;
		}
		if (!tryAcquirePlannerSlot(world)) { return; }
		this.nextTerrainPlanAt = now + PressureSettings.getTerrainReplanCooldownTicks();
		var failures = new HashSet<TerrainActionKey>(this.construction.failedActions(now));
		failures.addAll(this.breach.failedActions(now));
		failures.addAll(this.opening.failedActions(now));
		int committedPillarBaseY = committedPillarBaseY(world);
		// Construction/opening outrank breaching. Ordinary DoorBlock OPEN remains owned
		// by CrossedOpenDoorGoal; exact OPEN handles other planner-proven openables and
		// OPEN_AND_DROP handles only the atomic safe trapdoor descent.
		TerrainPlan plan = CrossedTerrainPlanner.findExactMutationPlan(this.mob, this.objective.position(),
				allowsConstruction(this.objective), false, allowsExactOpening(this.objective), failures,
				this.objective.arrivalDistanceSquared(), 1, committedPillarBaseY).orElse(null);
		if (!hasSupportedConstructionContinuation(plan, world)) {
			plan = null;
		}
		TerrainAction action = firstMutation(plan);
		if (shouldRetryWithBreaking(plan, risesPastObjective(action))
				&& (action == null || CrossedConstructionService.isConstruction(action.type()))
				&& allowsBreaching(this.objective)
				&& !this.mob.isTerrainBreakRecoveryActive()) {
			if (!tryAcquirePlannerSlot(world)) { return; }
			TerrainPlan alternative = CrossedTerrainPlanner.findExactMutationPlan(this.mob, this.objective.position(),
					allowsConstruction(this.objective), true, false, failures, this.objective.arrivalDistanceSquared(), 1,
					committedPillarBaseY).orElse(null);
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
					// A started exact break may outlive *distance* drift only when the actor
					// remains inside its certified enclosure and the target remains outside.
					// An arbitrary started wall break is not a license to mine after relocation.
					&& (locallyRelevantBreachDestination(planned.position(), next.position(), this.pendingAction)
							|| this.breach.activeBreakWindupTicks() > 0 && this.breachEnclosure != null
									&& this.breachEnclosure.remainsRelevant(this.mob, next.position()));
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
					&& locallyRelevantConstructionDestination(planned.position(), next.position(), this.pendingAction);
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

	static boolean allowsConstruction(TraversalObjective objective) {
		return objective != null && switch (objective.kind()) {
			case PURSUIT, RAID, HUNT, GROUP_REJOIN -> true;
			default -> false;
		};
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
		// While an inactive exact task is only approaching its source, no mutation can
		// occur. Defer the expensive local snapshot scan until the next scheduled probe
		// (or immediately on source arrival). Active windups still validate every tick.
		if (!service().isActive() && !service().atSource(this.pendingAction)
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
				&& (!allowsBreaching(this.objective) || CrossedBlockBreakHelper.getBreakTier(this.mob.getWorld(),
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
		if (service().atSource(this.pendingAction)) {
			if (!refreshPlannedRouteReservation()) {
				cancelTerrainTask("source-route-lease-lost");
				deferTerrainContentionRetry(now);
				this.nextProbeAt = 0L;
				return;
			}
			stopOwnedPath();
				TraversalObjective work = this.pendingBreachObjective == null ? this.objective : this.pendingBreachObjective;
				if (service().start(work, this.pendingAction, this::mutationPermitted)) {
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

	private boolean hasTaskApproach() {
		Path live = this.mob.getNavigation().getCurrentPath();
		return this.pendingAction != null && live != null && !live.isFinished()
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
			long nextAttempt = exact.nextAttemptAt();
				this.constructionContinuationStand = completed && finishedAction != null
						&& (finishedAction.type() == ActionType.PLACE_BRIDGE || finishedAction.type() == ActionType.PLACE_STEP)
						? finishedAction.standPos().toImmutable() : null;
				this.followingConstructionContinuation = false;
				if (completed && finishedAction != null) {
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
	public int getConstructionStarts() { return this.constructionStarts; }
	public int getAutonomousParkourStarts() { return this.autonomousParkourStarts; }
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
						&& world.isChunkLoaded(new ChunkPos(pos).toLong())
						&& (action == null || world.isInBuildLimit(action) && world.getWorldBorder().contains(action)
								&& world.isChunkLoaded(new ChunkPos(action).toLong()))) {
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
			return;
		}
		observeParkourPlayer(player, world);
	}

	private void observeParkourPlayer(PlayerEntity player, ServerWorld world) {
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
		if (path == null || !CrossedNavigationHelper.isImmediateTerrainSafePath(
				this.mob, path, this.mob.getMaximumPlannedDrop())) {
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
		boolean safe = CrossedNavigationHelper.isEntireTerrainSafePath(
				this.mob, path, this.mob.getMaximumPlannedDrop());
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
		boolean shouldReposition = dedicated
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
			cancelTerrainTask("ranged-attack-ready");
			stopOwnedPath();
			this.nextRangedRepositionAt = 0L;
			resetEscalationEvidence();
			return true;
		}

		if (this.ownedRangedReposition) { stopOwnedPath(); }
		this.nextRangedRepositionAt = 0L;
		return false;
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
		Vec3d direction = live != null && !live.isFinished()
				? Vec3d.ofBottomCenter(live.getCurrentNodePos()).subtract(pos)
				: Vec3d.ofBottomCenter(this.objective.position()).subtract(pos);
		Vec3d delta = this.progressPosition == null ? Vec3d.ZERO : pos.subtract(this.progressPosition);
		boolean progressed = delta.horizontalLengthSquared() >= 0.04D
				&& delta.x * direction.x + delta.z * direction.z > 0.0D;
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
			this.escalation.observeProgress(now, this.mob.horizontalCollision, progressed);
		}
		return progressed;
	}

	static boolean isConstructionContinuation(Path path, BlockPos continuationStand) {
		return continuationStand != null && path != null && path.getEnd() != null
				&& path.getEnd().getBlockPos().equals(continuationStand);
	}

	/**
	 * Construction continuation exists only to preserve failure evidence across the step onto a
	 * just-built support, so it can never outlive that evidence: every reset retires it too.
	 */
	private void resetEscalationEvidence() {
		clearConstructionContinuation();
		this.escalation.reset();
	}

	private void clearConstructionContinuation() {
		this.constructionContinuationStand = null;
		this.followingConstructionContinuation = false;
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

	private boolean tryStartParkourReplay(ServerWorld world, TraversalObjective next, long now) {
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

		// A demonstrated descent under a level/higher player obeys the same elevated-continuation rule
		// as autonomous routes: it is a fallback only when Named's own planning finds no route.
		BlockPos pursuitTarget = predictedPursuitTarget(next, now);
		List<PlayerParkourTrail.Link> deferredDescents = new java.util.ArrayList<>();
		for (PlayerParkourTrail.Link link : this.parkourTrail.links(now)) {
			if (!parkourLinkAdvancesTowardObjective(link, next.position())) {
				continue;
			}
			if (demonstratedLinkDescendsUnderElevatedTarget(link, pursuitTarget)) {
				deferredDescents.add(link);
				continue;
			}
			if (commitParkourReplay(world, link, now, false)) {
				return true;
			}
		}

		if (tryStartAutonomousParkour(world, next, now, true)) {
			return true;
		}
		for (PlayerParkourTrail.Link link : deferredDescents) {
			if (commitParkourReplay(world, link, now, false)) {
				return true;
			}
		}
		return false;
	}

	static boolean demonstratedLinkDescendsUnderElevatedTarget(PlayerParkourTrail.Link link, BlockPos pursuitTarget) {
		return link != null && pursuitTarget != null
				&& link.landing().getY() < link.launch().getY()
				&& pursuitTarget.getY() >= link.launch().getY();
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
		AutonomousParkourPlanner.View view = new AutonomousParkourPlanner.View() {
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
		AutonomousParkourPlanner.Route route = AutonomousParkourPlanner.planRoute(view,
				AutonomousParkourPlanner.Request.of(launch, pursuitTarget, now)
						.withRejected(link -> isRejectedAutonomousParkour(link, now))
						.withDiscouraged(link -> isImmediateAutonomousParkourReverse(this.lastCompletedAutonomousParkour, link))
						.withDemonstratedStands(demonstratedParkourStands(now)))
				.orElse(null);
		if (route == null) {
			logAutonomousRoute("NO_ROUTE", launch, pursuitTarget, now, "planner-empty");
			noteFailedParkourPlan(world, launch, pursuitTarget, now, probed);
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
				view, planned.launch(), planned.landing(), now, extendedRunUp)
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
				view, planned.launch(), planned.landing(), now, extendedRunUp)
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

			// Support overlap changes only at these exact interval boundaries. At each boundary and
			// each open interval between them, the body rides the highest proven support top actually
			// under its footprint. Partial-shape blocks such as stairs therefore raise the body only
			// over their real top-bearing collision footprint, not merely on logical-cell overlap.
			breakpoints.sort(Double::compare);
			for (int point = 0; point < breakpoints.size(); point++) {
				double t = breakpoints.get(point);
				if (runUpCollisionIntersectsAtSupportHeight(t, height, collision, supportIntervals)) {
					return true;
				}
				if (point + 1 < breakpoints.size() && breakpoints.get(point + 1) > t) {
					double mid = (t + breakpoints.get(point + 1)) * 0.5D;
					if (runUpCollisionIntersectsAtSupportHeight(
							mid, height, collision, supportIntervals)) {
						return true;
					}
				}
			}
			return false;
		}

		private static boolean runUpCollisionIntersectsAtSupportHeight(
				double t, double height, Box collision, List<double[]> supportIntervals) {
			double standY = Double.NEGATIVE_INFINITY;
			for (double[] interval : supportIntervals) {
				if (t >= interval[0] && t <= interval[1]) {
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
		for (PlayerParkourTrail.Link link : this.parkourTrail.links(now)) {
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
		this.failedParkourPlanUntil = now + FAILED_PARKOUR_PLAN_RETRY_TICKS;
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
		this.activeParkourValidationOrigin = validationOrigin;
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
			steerParkourReplay(link, true);
			logParkourReplay("TAKEOFF", link, now);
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
		double runUpSupportFloorY = runningUp ? parkourRunUpSupportFloor(world, link) : Double.NaN;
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
				steerParkourReplay(link, true);
				if (runningUp) {
					logParkourReplay("TAKEOFF", link, world.getTime());
				}
				return true;
			}
			case STEER -> {
				steerParkourReplay(link, false);
				return true;
			}
			case COMPLETE -> {
				logParkourReplay("COMPLETE", link, world.getTime());
				if (autonomous) {
					this.lastCompletedAutonomousParkour = link;
					this.parkourRoute.onHopCompleted(link.landing(), world.getTime());
					logAutonomousParkour("COMPLETE", link, world.getTime());
				}
					this.activeParkourAutonomous = false;
					this.activeParkourValidationOrigin = null;
				this.progressPosition = this.mob.getPos();
				this.nextProbeAt = 0L;
				this.arrived = false;
				resetEscalationEvidence();
				return false;
			}
			case ABORT -> {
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

	private void steerParkourReplay(PlayerParkourTrail.Link link, boolean takeoff) {
		if (link == null) {
			return;
		}
		double landingX = link.landing().getX() + 0.5D;
		double landingZ = link.landing().getZ() + 0.5D;
		double speed = Math.max(PARKOUR_REPLAY_MIN_SPEED, this.objective == null ? 0.0D : this.objective.speed());
		this.mob.getLookControl().lookAt(landingX, link.landing().getY() + 0.8D, landingZ, 30.0F, 30.0F);
		this.mob.getMoveControl().moveTo(landingX, link.landing().getY(), landingZ, speed);
		if (takeoff) {
			Vec3d takeoffVelocity = PlayerParkourReplay.takeoffVelocity(
					link, this.mob.getX(), this.mob.getZ(), this.mob.getVelocity().y);
			this.mob.setVelocity(takeoffVelocity);
			this.mob.getJumpControl().setActive();
		}
	}

	/** Runs across the crown top to the takeoff cell's forward edge while already facing the landing. */
	private void steerParkourRunUp(PlayerParkourTrail.Link link) {
		if (link == null) {
			return;
		}
		double speed = Math.max(PARKOUR_REPLAY_MIN_SPEED, this.objective == null ? 0.0D : this.objective.speed());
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
		return link != null
				&& now < this.failedAutonomousParkourUntil
				&& link.launch().equals(this.failedAutonomousParkourLaunch)
				&& link.landing().equals(this.failedAutonomousParkourLanding);
	}

	private void noteAutonomousParkourFailure(PlayerParkourTrail.Link link, long now) {
		if (link == null) {
			return;
		}
		this.failedAutonomousParkourLaunch = link.launch().toImmutable();
		this.failedAutonomousParkourLanding = link.landing().toImmutable();
		this.failedAutonomousParkourUntil = now + AUTONOMOUS_PARKOUR_RETRY_TICKS;
	}

	private void clearAutonomousParkourFailure() {
		this.failedAutonomousParkourLaunch = null;
		this.failedAutonomousParkourLanding = null;
		this.failedAutonomousParkourUntil = Long.MIN_VALUE;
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
		return simulateParkourJump(world, link, launchX, launchY, launchZ).completes();
	}

	/** Where and when a simulated physical jump first touches down, or why it never completes. */
	record ParkourJumpSimulation(boolean completes, double x, double y, double z, int ticks, String outcome) {
	}

	/**
	 * Replays one autonomous/demonstrated jump with Named's real vanilla 1.21.1 movement order:
	 * replay sets the takeoff velocity and MoveControl input toward the landing, JumpControl jumps,
	 * forward input is damped by 0.98, ground input/friction apply on the takeoff tick, air input and
	 * 0.91 drag afterwards, and every tick moves Named's real bounding box with vanilla block
	 * collision. Any side or head collision before touchdown fails; touchdown must satisfy the same
	 * landing test as replay COMPLETE.
	 */
	ParkourJumpSimulation simulateParkourJump(
			ServerWorld world, PlayerParkourTrail.Link link, double launchX, double launchY, double launchZ) {
		double landingStandY = CrossedTerrainGeometry.findStandY(world, link.landing(), this.mob.getWidth());
		double landingX = link.landing().getX() + 0.5D;
		double landingZ = link.landing().getZ() + 0.5D;
		double jumpVelocity = parkourJumpVelocity(world, link);
		double gravity = Math.max(0.0D, this.mob.getFinalGravity());
		double steerSpeed = Math.max(PARKOUR_REPLAY_MIN_SPEED, this.objective == null ? 0.0D : this.objective.speed());
		double movementSpeed = (float) (steerSpeed * this.mob.getAttributeValue(EntityAttributes.GENERIC_MOVEMENT_SPEED));
		double halfWidth = this.mob.getWidth() * 0.5D;
		double height = this.mob.getHeight();
		Vec3d takeoff = PlayerParkourReplay.takeoffVelocity(link, launchX, launchZ, jumpVelocity);
		double vx = takeoff.x;
		double vy = jumpVelocity;
		double vz = takeoff.z;
		double x = launchX;
		double y = launchY;
		double z = launchZ;
		boolean onGround = true;
		for (int tick = 1; tick <= PlayerParkourReplay.MAX_REPLAY_TICKS; tick++) {
			float slipperiness = world.getBlockState(BlockPos.ofFloored(x, y - 0.5000001D, z)).getBlock().getSlipperiness();
			double inputFactor = onGround
					? movementSpeed * (0.21600002F / (slipperiness * slipperiness * slipperiness))
					: 0.02F;
			double toLandingX = landingX - x;
			double toLandingZ = landingZ - z;
			double toLanding = Math.sqrt(toLandingX * toLandingX + toLandingZ * toLandingZ);
			if (toLanding > 1.0E-4D) {
				double input = movementSpeed * 0.98D * inputFactor;
				vx += toLandingX / toLanding * input;
				vz += toLandingZ / toLanding * input;
			}
			Vec3d movement = new Vec3d(vx, vy, vz);
			Box body = new Box(x - halfWidth, y, z - halfWidth, x + halfWidth, y + height, z + halfWidth);
			Vec3d moved = net.minecraft.entity.Entity.adjustMovementForCollisions(this.mob, movement, body, world, List.of());
			x += moved.x;
			y += moved.y;
			z += moved.z;
			boolean sideX = !MathHelper.approximatelyEquals(moved.x, movement.x);
			boolean sideZ = !MathHelper.approximatelyEquals(moved.z, movement.z);
			if ((sideX || sideZ) && onGround) {
				// Vanilla may step up here; that grounded branch is not modelled, so stay conservative.
				return new ParkourJumpSimulation(false, x, y, z, tick, "takeoff-side-collision");
			}
			// Airborne contact zeroes only the blocked velocity component, exactly as Entity.move does.
			if (sideX) {
				vx = 0.0D;
			}
			if (sideZ) {
				vz = 0.0D;
			}
			if (moved.y != movement.y && movement.y > 0.0D) {
				// A head bump cancels vertical velocity (Block.onEntityLand) but not the jump's momentum.
				vy = 0.0D;
			} else if (moved.y != movement.y) {
				BlockPos actualStand = resolveParkourLaunch(x, y, z, Math.max(0.1D, halfWidth - 0.01D),
						feet -> isSafeParkourStand(world, feet),
						feet -> CrossedTerrainGeometry.findStandY(world, feet, this.mob.getWidth()));
				double actualStandY = actualStand == null ? Double.NaN
						: CrossedTerrainGeometry.findStandY(world, actualStand, this.mob.getWidth());
				boolean completes = PlayerParkourReplay.touchdownCompletes(
						link, landingStandY, actualStand, actualStandY, x, y, z);
				return new ParkourJumpSimulation(completes, x, y, z, tick, completes ? "landed" : "missed-landing");
			}
			BlockPos feet = BlockPos.ofFloored(x, y, z);
			float velocityMultiplier = world.getBlockState(feet).getBlock().getVelocityMultiplier();
			if (velocityMultiplier == 1.0F) {
				velocityMultiplier = world.getBlockState(BlockPos.ofFloored(x, y - 0.5000001D, z)).getBlock().getVelocityMultiplier();
			}
			double friction = onGround ? slipperiness * 0.91F : 0.91F;
			vx *= velocityMultiplier * friction;
			vz *= velocityMultiplier * friction;
			vy = (vy - gravity) * 0.98F;
			onGround = false;
		}
		return new ParkourJumpSimulation(false, x, y, z, (int) PlayerParkourReplay.MAX_REPLAY_TICKS, "timeout");
	}

	private double parkourJumpVelocity(ServerWorld world, PlayerParkourTrail.Link link) {
		float feetMultiplier = world.getBlockState(link.launch()).getBlock().getJumpVelocityMultiplier();
		float supportMultiplier = world.getBlockState(link.launch().down()).getBlock().getJumpVelocityMultiplier();
		float multiplier = feetMultiplier == 1.0F ? supportMultiplier : feetMultiplier;
		return this.mob.getAttributeValue(EntityAttributes.GENERIC_JUMP_STRENGTH) * multiplier
				+ this.mob.getJumpBoostVelocityModifier();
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
		if (feet == null
				|| !world.isInBuildLimit(feet) || !world.isInBuildLimit(feet.up()) || !world.isInBuildLimit(feet.down())
				|| !world.getWorldBorder().contains(feet)
				|| !world.isChunkLoaded(new ChunkPos(feet).toLong())) {
			return false;
		}
		BlockState feetState = world.getBlockState(feet);
		BlockState headState = world.getBlockState(feet.up());
		BlockState floorState = world.getBlockState(feet.down());
		return feetState.getCollisionShape(world, feet).isEmpty()
				&& headState.getCollisionShape(world, feet.up()).isEmpty()
				&& feetState.getFluidState().isEmpty()
				&& headState.getFluidState().isEmpty()
				&& !CrossedTerrainGeometry.isHazardous(feetState)
				&& !CrossedTerrainGeometry.isHazardous(headState)
				&& !CrossedTerrainGeometry.isHazardous(floorState)
				&& Double.isFinite(CrossedTerrainGeometry.findStandY(world, feet, this.mob.getWidth()));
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
		if (safeStand == null || standY == null) {
			return null;
		}
		BlockPos feet = BlockPos.ofFloored(x, y, z);
		java.util.ArrayList<BlockPos> candidates = new java.util.ArrayList<>();
		candidates.add(feet);
		candidates.add(feet.up());
		for (int cellY : new int[] {feet.getY(), feet.getY() + 1}) {
			for (int cellX : new int[] {(int) Math.floor(x - halfWidth), (int) Math.floor(x + halfWidth)}) {
				for (int cellZ : new int[] {(int) Math.floor(z - halfWidth), (int) Math.floor(z + halfWidth)}) {
					candidates.add(new BlockPos(cellX, cellY, cellZ));
				}
			}
		}

		BlockPos best = null;
		double bestVerticalError = Double.MAX_VALUE;
		double bestHorizontalDistance = Double.MAX_VALUE;
		java.util.HashSet<BlockPos> seen = new java.util.HashSet<>();
		for (BlockPos candidate : candidates) {
			if (!seen.add(candidate) || !safeStand.test(candidate)) {
				continue;
			}
			double surfaceY = standY.applyAsDouble(candidate);
			if (!Double.isFinite(surfaceY)) {
				continue;
			}
			double verticalError = Math.abs(y - surfaceY);
			if (verticalError > PARKOUR_STAND_VERTICAL_TOLERANCE) {
				continue;
			}
			double dx = candidate.getX() + 0.5D - x;
			double dz = candidate.getZ() + 0.5D - z;
			double horizontalDistance = dx * dx + dz * dz;
			if (verticalError + 1.0E-9D < bestVerticalError
					|| Math.abs(verticalError - bestVerticalError) <= 1.0E-9D
							&& horizontalDistance + 1.0E-9D < bestHorizontalDistance) {
				best = candidate;
				bestVerticalError = verticalError;
				bestHorizontalDistance = horizontalDistance;
			}
		}
		return best;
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

	private boolean handleCrowdPassageYield(TraversalObjective destination, long now, boolean progressed,
			CrossedObjectiveProviders.TargetSnapshot targetSnapshot) {
		LivingEntity target = destination.kind() == TraversalObjective.Kind.PURSUIT ? destination.target() : null;
		if (this.crowdYieldUntil > 0L) {
			if (target == this.crowdYieldTarget && targetSnapshot != null && targetSnapshot.matches(target)
					&& now < this.crowdYieldUntil) {
				stopOwnedPath();
				this.mob.getLookControl().lookAt(target, 30.0F, 30.0F);
				resetEscalationEvidence();
				return true;
			}
			clearCrowdPassageYield();
		}
		if (target == null || isArrived(destination)) {
			this.crowdStalledTicks = 0;
			return false;
		}
		this.crowdStalledTicks = progressed ? 0 : Math.min(CROWD_PASSAGE_STALL_TICKS, this.crowdStalledTicks + 1);
		if (!shouldSeekCrowdPassageBlocker(this.mob.isInConstrictedPassageToward(target), this.crowdStalledTicks,
				now, this.nextCrowdPassageAttemptAt)) {
			return false;
		}
		double selfDistance = this.mob.squaredDistanceTo(target);
		for (Crossed other : this.mob.getWorld().getEntitiesByClass(
				Crossed.class,
				this.mob.getBoundingBox().expand(1.25D, 0.75D, 1.25D),
				other -> other != this.mob && other.isAlive() && !other.isRemoved()
						&& other.getTarget() == target
						&& other.squaredDistanceTo(this.mob) <= CROWD_BLOCKER_RADIUS_SQUARED
						&& other.isInConstrictedPassageToward(target)
						&& isPassageBlockerAhead(this.mob, other, target)
						&& shouldYieldPassage(
								this.mob.getId(), selfDistance, other.getId(), other.squaredDistanceTo(target),
								other.isTerrainModificationActive()))) {
			this.crowdYieldTarget = target;
			this.crowdYieldUntil = now + CROWD_PASSAGE_YIELD_TICKS;
			this.nextCrowdPassageAttemptAt = now + CROWD_PASSAGE_COOLDOWN_TICKS;
			this.crowdStalledTicks = 0;
			stopOwnedPath();
			resetEscalationEvidence();
			return true;
		}
		this.nextCrowdPassageAttemptAt = now + 8L;
		return false;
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
		this.crowdYieldUntil = 0L;
		this.crowdStalledTicks = 0;
	}

	private void resetCrowdPassageState() {
		clearCrowdPassageYield();
		this.nextCrowdPassageAttemptAt = 0L;
	}

	private void stopOwnedPath() {
		if (this.ownedPath != null && this.mob.getNavigation() instanceof CrossedNavigationRequest request
				&& request.crossedNomad$getRequestRevision() == this.ownedRequest) {
			this.mob.getNavigation().stop();
			if (this.terminalEdgeHoldStand != null && this.terminalEdgeHoldRequest == this.ownedRequest) {
				this.terminalEdgeHoldRequest = request.crossedNomad$getRequestRevision();
			}
		}
		this.ownedPath = null;
		this.ownedTaskApproach = false;
		this.ownedRangedReposition = false;
		clearPathSafetyCertification();
	}

	private void rememberOwnedPath(int distance, boolean taskApproach) {
		this.ownedPath = this.mob.getNavigation().getCurrentPath();
		this.ownedTaskApproach = taskApproach;
		this.ownedRangedReposition = false;
		// Fresh probes restore currentTarget/currentDistance; install the command's destination too.
		EntityNavigationAccessor accessor = (EntityNavigationAccessor) this.mob.getNavigation();
		accessor.crossedNomad$setCurrentTarget(this.ownedPath.getTarget());
		accessor.crossedNomad$setCurrentDistance(distance);
		this.ownedRequest = ((CrossedNavigationRequest) this.mob.getNavigation()).crossedNomad$getRequestRevision();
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
	public boolean isCrowdPassageYielding() { return this.crowdYieldUntil > this.mob.getWorld().getTime(); }
	public boolean hasArrived() { return this.arrived; }
	public long getFreshProbeCount() { return this.freshProbeCount; }
	public int getFullSafetyScanCount() { return this.fullSafetyScanCount; }
		public TraversalObjective getObjective() { return this.objective; }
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

	static synchronized boolean tryAcquirePlannerSlot(ServerWorld world) {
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

	public static synchronized void clearPlannerBudget() {
		plannerBudgetServer = null;
		plannerBudgetTick = Long.MIN_VALUE;
		plannerBudgetUsed = 0;
	}
}
