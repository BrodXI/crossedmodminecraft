package com.branrod.crossednomad.entity.ai;

import java.util.List;
import java.util.UUID;

import com.branrod.crossednomad.cohesion.CohesionState;
import com.branrod.crossednomad.entity.Crossed;
import com.branrod.crossednomad.entity.CrossedArchetype;
import com.branrod.crossednomad.entity.CrewRole;
import com.branrod.crossednomad.pressure.ActivitySign;
import com.branrod.crossednomad.pressure.ActivitySignManager;
import com.branrod.crossednomad.pressure.PressureSettings;
import com.branrod.crossednomad.raid.CrossedRaidManager;
import com.branrod.crossednomad.raid.RaidDestruction;
import com.branrod.crossednomad.util.CrossedNavigationHelper;
import com.branrod.crossednomad.util.CrossedWorldModificationPolicy;
import com.branrod.crossednomad.village.VillagePressureManager;

import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.GameRules;

/** Traversal intent providers. Providers never steer navigation or commit world edits. */
public final class CrossedObjectiveProviders {
	private static final double GENERIC_OPERATION_HARD_RETURN_SQUARED = 576.0D;
	private static final double NAMED_HARD_RETURN_SQUARED = 1024.0D;
	private static final double NAMED_OBJECTIVE_HARD_RETURN_SQUARED = 576.0D;
	private static final double LEADER_ASSIST_DISTANCE_SQUARED = 2304.0D;
	private static final int WARNING_SEARCH_RANGE = 72;
	private static final long WARNING_SCAN_INTERVAL_TICKS = 80L;
	private static final long WARNING_OBJECTIVE_TICKS = 700L;
	private static final long COMPLETED_WARNING_COOLDOWN_TICKS = 600L;
	private static final long VILLAGE_DISRUPTION_COMPLETION_COOLDOWN_TICKS = 90L;

	private CrossedObjectiveProviders() { }

	static long villageDisruptionScanDeadline(long completedAt) {
		return completedAt + VILLAGE_DISRUPTION_COMPLETION_COOLDOWN_TICKS;
	}

	public static List<CrossedObjectiveProvider> defaults() {
		return List.of(pursuitProvider(), unlessWrecking(formationProvider()), CrossedObjectiveProviders::wrecking, CrossedObjectiveProviders::withdrawal,
				CrossedObjectiveProviders::homeward, CrossedObjectiveProviders::wayToSearch, CrossedObjectiveProviders::leaderSupport, CrossedObjectiveProviders::search,
				new WarningActivityProvider(), CrossedObjectiveProviders::operation,
				new VillageDisruptionProvider(), CrossedObjectiveProviders::roaming);
	}

	/** Whoever hangs on a ladder of their camp has to get off it first. Their {@code CampRole} moves them; everybody else keeps still. */
	private static TraversalObjective ladder(Crossed mob) {
		return !mob.getCampRole().climbing() ? null : coordinate(mob, TraversalObjective.Kind.ACTIVITY, null, mob.getBlockPos(), 4.0D, false, 1.0D);
	}

	/**
	 * There is a camp's wall between them and whoever they are after, and no walk around it has been found. They know where
	 * the gate is, so that is where they go first. With any complete way there this stays out of it.
	 */
	private static TraversalObjective passage(Crossed mob, LivingEntity target) {
		if (mob.isWithdrawing()) { return null; }
		BlockPos way = com.branrod.crossednomad.population.PopulationDirector.passage(mob, target);
		return way == null ? null : coordinate(mob, TraversalObjective.Kind.ACTIVITY, null, way, 1.0D, false, mob.getTraversalPursuitSpeed(target));
	}

	/** Whoever has been given something to wreck is excused from keeping formation. */
	private static CrossedObjectiveProvider unlessWrecking(CrossedObjectiveProvider formation) {
		return new CrossedObjectiveProvider() {
			@Override
			public TraversalObjective currentObjective(Crossed mob) { return RaidDestruction.errand(mob) != null ? null : formation.currentObjective(mob); }

			@Override
			public TraversalObjective currentObjective(Crossed mob, TargetSnapshot snapshot) {
				return RaidDestruction.errand(mob) != null ? null : formation.currentObjective(mob, snapshot);
			}
		};
	}

	/** Wrecking what a raid came to wreck. They walk there like anybody would; only the target itself is broken. */
	private static TraversalObjective wrecking(Crossed mob) {
		RaidDestruction.Errand errand = RaidDestruction.errand(mob);
		return errand == null ? null : new TraversalObjective(TraversalObjective.Kind.VILLAGE_DISRUPTION, errand.operation(), mob.getWorld().getRegistryKey(),
				errand.stand(), null, mob.getEffectiveHuntingPartyInvestigateSpeed(), 0.64D, false, errand.target());
	}

	/** Leaving a fight outranks everything, keeping formation included, except whoever keeps hitting them. */
	private static TraversalObjective withdrawal(Crossed mob) {
		return mob.isWithdrawing() ? roaming(mob) : null;
	}

	/** A targetless resident returning from outside the grounds takes its actual walking route before ambient distractions. */
	private static TraversalObjective homeward(Crossed mob) {
		if (!mob.getCampRole().prioritizesHomeward()) { return null; }
		TraversalObjective route = roaming(mob);
		if (route != null) { mob.getCampRole().admitHomewardTravel(); }
		// A temporarily obstructed gate or an in-flight route search has no certified destination yet.
		// Wait on the current ground for the director's next pulse, rather than taking an unrelated clue.
		return route != null ? route : coordinate(mob, TraversalObjective.Kind.ACTIVITY, null, mob.getBlockPos(), 4.0D, false, 1.0D);
	}

	/** The place where somebody was seen may be behind a cliff. Straight at it they would stand in front of that until they have forgotten. */
	private static TraversalObjective wayToSearch(Crossed mob) { return mob.isKnowingTheWay() ? roaming(mob) : null; }

	/** Everyday travel of the living population. Never builds or breaks anything. */
	private static TraversalObjective roaming(Crossed mob) {
		BlockPos destination = mob.getRoamDestination();
		return destination == null || mob.getTarget() != null ? null : coordinate(mob, TraversalObjective.Kind.ACTIVITY,
				null, destination, mob.getRoamArrival(), false, mob.getRoamSpeed());
	}

	static void retireCompletedLocalVillageWarning(
			List<CrossedObjectiveProvider> providers,
			Crossed mob,
			TraversalObjective raw) {
		if (raw == null || raw.kind() != TraversalObjective.Kind.INVESTIGATION) {
			return;
		}
		for (CrossedObjectiveProvider provider : providers) {
			if (provider instanceof WarningActivityProvider warningActivity) {
				warningActivity.retireCompletedLocalWarning(mob, raw);
				return;
			}
		}
	}

	static void retireWarningActivityAfterEarlierWinner(
			List<CrossedObjectiveProvider> providers,
			Crossed mob,
			CrossedObjectiveProvider winner) {
		boolean winnerSeen = false;
		for (CrossedObjectiveProvider provider : providers) {
			if (provider == winner) {
				winnerSeen = true;
				continue;
			}
			if (provider instanceof WarningActivityProvider warningActivity) {
				if (winnerSeen) {
					warningActivity.retireForSchedulerPreemption(mob);
				}
				return;
			}
		}
	}

	static void retireWarningActivityForTraversalStop(
			List<CrossedObjectiveProvider> providers,
			Crossed mob) {
		for (CrossedObjectiveProvider provider : providers) {
			if (provider instanceof WarningActivityProvider warningActivity) {
				warningActivity.retireForSchedulerPreemption(mob);
				return;
			}
		}
	}

	/** Valid live-target state captured once for one traversal objective-resolution pass. */
	public record TargetSnapshot(LivingEntity target, boolean rangedVisibilityKnown, boolean rangedVisible) {
		public static TargetSnapshot capture(Crossed mob, boolean captureRangedVisibility) {
			LivingEntity target = mob.getTarget();
			if (target == null || !mob.canUseRangedAttack()) {
				return new TargetSnapshot(target, false, false);
			}
			// Assigned V2 player admission already performed the required fresh LOS check
			// inside getTarget/canTrackLiveTarget. Do not immediately raycast it again.
			if (mob.requiresFreshAssignedPlayerObservation(target)) {
				return new TargetSnapshot(target, true, true);
			}
			return captureRangedVisibility
					? new TargetSnapshot(target, true, mob.canShootRangedTarget(target))
					: new TargetSnapshot(target, false, false);
		}

		public boolean matches(LivingEntity candidate) {
			return this.target == candidate;
		}
	}

	public static boolean validTarget(Crossed mob, LivingEntity target) {
		return mob.canTrackLiveTarget(target);
	}

	private static CrossedObjectiveProvider pursuitProvider() {
		WaterRun water = new WaterRun();
		return new CrossedObjectiveProvider() {
			@Override
			public TraversalObjective currentObjective(Crossed mob) {
				return currentObjective(mob, TargetSnapshot.capture(mob, false));
			}

			@Override
			public TraversalObjective currentObjective(Crossed mob, TargetSnapshot targetSnapshot) {
				TraversalObjective burning = water.objective(mob);
				if (burning != null) { return burning; }
				TraversalObjective boat = mob.getBoatCrossing() == null ? null : mob.getBoatCrossing().objective(mob);
				return boat != null ? boat : aroundOrStraight(mob, targetSnapshot);
			}
		};
	}

	private static CrossedObjectiveProvider formationProvider() {
		return new CrossedObjectiveProvider() {
			@Override
			public TraversalObjective currentObjective(Crossed mob) {
				return mob.isWithdrawing() ? null : formation(mob, TargetSnapshot.capture(mob, false));
			}

			@Override
			public TraversalObjective currentObjective(Crossed mob, TargetSnapshot targetSnapshot) {
				return mob.isWithdrawing() ? null : formation(mob, targetSnapshot);
			}
		};
	}

	/** Down from the ladder first, then through the gate if there is no other way, and otherwise straight after them. */
	private static TraversalObjective aroundOrStraight(Crossed mob, TargetSnapshot targetSnapshot) {
		TraversalObjective first = ladder(mob);
		if (first == null && targetSnapshot.target() != null) { first = passage(mob, targetSnapshot.target()); }
		return first != null ? first : pursuit(mob, targetSnapshot);
	}

	private static TraversalObjective pursuit(Crossed mob, TargetSnapshot targetSnapshot) {
		LivingEntity target = targetSnapshot.target();
		return target != null ? new TraversalObjective(TraversalObjective.Kind.PURSUIT,
				target.getUuid(), mob.getWorld().getRegistryKey(), target.getBlockPos(), target,
					mob.getTraversalPursuitSpeed(target), 0.0D, true) : null;
	}

	/** Role-sensitive Named spacing with the historical generic operation hard-return fallback. */
	private static TraversalObjective formation(Crossed mob, TargetSnapshot targetSnapshot) {
		if (mob.hasBrokenCohesion() || mob.getOutcry().answering()) {
			return null;
		}
		boolean namedFormation = mob.getArchetype() == CrossedArchetype.NAMED_CREW && mob.isNamedCrewMember();
		Crossed leader = CrossedTraversalGuidance.leader(mob);
		// At home everybody goes about their own business. The camp holds them together, not the leader. Whoever is out
		// scavenging walks with the party; their crew's leader may well have stayed at home.
		if (leader == null || leader == mob || (mob.getCampRole().resident() || mob.getCampRole().foraging() || mob.getCampRole().wayfaring() || mob.getCampRole().prioritizesHomeward()) && targetSnapshot.target() == null) {
			return null;
		}
		double distance = mob.squaredDistanceTo(leader);
		LivingEntity currentTarget = targetSnapshot.target();
		boolean livePlayerTarget = namedFormation && currentTarget instanceof PlayerEntity && currentTarget.isAlive();
		boolean travelingToOperation = mob.isTravelingToHuntingGoal();
		double trigger;
		if (livePlayerTarget) {
			trigger = applyFormationDistanceMultiplier(NAMED_HARD_RETURN_SQUARED, mob.getCohesionState());
		} else if (currentTarget != null) {
			// Keep active non-player combat movement on pursuit unless the leader focus itself replaces it.
			return null;
		} else if (namedFormation && travelingToOperation) {
			trigger = applyFormationDistanceMultiplier(NAMED_OBJECTIVE_HARD_RETURN_SQUARED, mob.getCohesionState());
		} else if (namedFormation) {
			trigger = namedIdleFormationStartDistanceSquared(mob.getCrewRole(), mob.getCohesionState());
		} else if (travelingToOperation) {
			// Legacy generic hunt support uses a wider, fixed hard-return boundary while
			// an actor is already travelling to its assigned operation objective.
			trigger = GENERIC_OPERATION_HARD_RETURN_SQUARED;
		} else {
			trigger = genericRejoinStartDistanceSquared(mob.getCohesionState());
		}
		if (distance <= trigger) {
			return null;
		}
		double arrival = namedFormation
				? namedRejoinArrivalDistanceSquared(mob.getCrewRole(), mob.getCohesionState(),
						livePlayerTarget, travelingToOperation)
				: travelingToOperation
						? GENERIC_OPERATION_HARD_RETURN_SQUARED
						: genericRejoinDistanceSquared(mob.getCohesionState());
		return coordinate(mob, TraversalObjective.Kind.GROUP_REJOIN, leader.getUuid(), leader.getBlockPos(),
				arrival, false, namedFormation ? formationSpeed(mob) : mob.getEffectiveHuntingPartyInvestigateSpeed());
	}

	/** Live leader evidence is read through the validated current group scope, never copied with a new TTL. */
	private static TraversalObjective leaderSupport(Crossed mob) {
		if (mob.getTarget() != null || mob.hasChaoticOrBrokenCohesion()) {
			return null;
		}
		Crossed leader = CrossedTraversalGuidance.leader(mob);
		if (leader == null || leader == mob) {
			return null;
		}
		if (mob.hasRecentDirectPlayerSearchEvidence(Long.MAX_VALUE)) {
			// The active search lifetime already bounds this firsthand observation.
			// Do not replace a personally witnessed player position with a leader's
			// older operation or copied search waypoint. The local SEARCH provider follows.
			return null;
		}
		if (leader.hasActiveLastKnownTargetSearch()) {
			// The leader's own SEARCH precedes its still-active HUNT. Followers must
			// investigate the same recent evidence rather than splitting off toward
			// the operation's older travel waypoint. Keep the shared null token.
			return coordinate(mob, TraversalObjective.Kind.SEARCH, null, leader.getLastKnownTargetPos(), 4.0D,
					false, mob.getEffectiveHuntingPartyInvestigateSpeed());
		}
		if (leader.hasActiveHuntingPartyInvestigation()) {
			if (leader.hasMarkedHuntingPartyInvestigationReached()) {
				return null;
			}
			UUID raid = mob.getActiveRaidId();
			return coordinate(mob, raid == null ? TraversalObjective.Kind.HUNT : TraversalObjective.Kind.RAID,
					raid == null ? mob.getHuntingPartyId() : raid, leader.getHuntingPartyInvestigationTarget(), 4.0D,
					raid != null, mob.getEffectiveHuntingPartyInvestigateSpeed());
		}
			if (leader.hasActiveVillageWarningInvestigation()) {
				// INVESTIGATION likewise has no source token. Group/scope validation is
				// what authorizes the copied evidence, not a synthetic objective UUID.
				return coordinate(mob, TraversalObjective.Kind.INVESTIGATION, null,
						leader.getVillageWarningInvestigationTarget(), 4.0D, false, mob.getEffectiveHuntingPartyInvestigateSpeed());
			}
		return null;
	}

	private static TraversalObjective search(Crossed mob) {
		if (mob.isKnowingTheWay()) { return null; }
		BlockPos window = mob.getWindowPeek().stand();
		if (window != null && mob.hasActiveLastKnownTargetSearch()) {
			return coordinate(mob, TraversalObjective.Kind.ACTIVITY, null, window, 0.81D, false,
					mob.getEffectiveHuntingPartyInvestigateSpeed());
		}
		return mob.hasActiveLastKnownTargetSearch()
				? coordinate(mob, TraversalObjective.Kind.SEARCH, null, mob.getLastKnownTargetPos(), 4.0D, false,
						mob.getEffectiveHuntingPartyInvestigateSpeed()) : null;
	}

	private static TraversalObjective operation(Crossed mob) {
		if (!mob.hasActiveHuntingPartyInvestigation() || mob.hasMarkedHuntingPartyInvestigationReached()) {
			return null;
		}
		UUID raid = mob.getActiveRaidId();
		if (raid != null && !CrossedRaidManager.isRaidActive(raid)) {
			return null;
		}
		return coordinate(mob, raid == null ? TraversalObjective.Kind.HUNT : TraversalObjective.Kind.RAID,
				raid == null ? mob.getHuntingPartyId() : raid, mob.getHuntingPartyInvestigationTarget(), 4.0D,
				raid != null, mob.getEffectiveHuntingPartyInvestigateSpeed());
	}

	private static TraversalObjective coordinate(Crossed mob, TraversalObjective.Kind kind,
			UUID token, BlockPos pos, double arrival, boolean destructive, double speed) {
		return pos == null ? null : new TraversalObjective(kind, token, mob.getWorld().getRegistryKey(), pos,
				null, speed, arrival, destructive);
	}

	static boolean shouldAdoptLeaderTarget(Crossed mob, Crossed leader, LivingEntity leaderTarget) {
		return shouldAdoptLeaderTarget(mob, leader, leaderTarget, mob.getTarget());
	}

	static boolean shouldAdoptLeaderTarget(Crossed mob, Crossed leader,
			LivingEntity leaderTarget, LivingEntity currentTarget) {
		if (leader == null || leader == mob || leaderTarget == null || leaderTarget instanceof Crossed
				|| currentTarget == leaderTarget) {
			return false;
		}
		boolean namedCrew = mob.getArchetype() == CrossedArchetype.NAMED_CREW && mob.isNamedCrewMember();
		boolean namedCrewLeader = namedCrew && leader == mob.getCrewLeader();
		if (mob.hasBrokenCohesion()
					|| namedCrew && currentTarget instanceof PlayerEntity && currentTarget.isAlive()
					|| namedCrew && mob.getCohesionState() == CohesionState.CHAOTIC && !namedCrewLeader
					|| !namedCrew && (currentTarget != null || mob.getCohesionState() == CohesionState.CHAOTIC)) {
			return false;
		}
		return mob.squaredDistanceTo(leader) <= LEADER_ASSIST_DISTANCE_SQUARED && validTarget(mob, leaderTarget)
				&& !mob.hasGivenUpOn(leaderTarget);
	}

	static double genericRejoinDistanceSquared(CohesionState state) {
		return switch (state) {
			case STRAINED -> 175.0D;
			case CHAOTIC -> 1600.0D;
			default -> 100.0D;
		};
	}

	static double genericRejoinStartDistanceSquared(CohesionState state) {
		// Legacy CrossedHuntLeaderSupportGoal applies the CHAOTIC 4x gate in both
		// canStart and shouldContinue, so the hard return starts outside 1600 sq and
		// releases as soon as the follower crosses back inside that same boundary.
		return genericRejoinDistanceSquared(state);
	}

	static double namedFormationStartDistanceSquared(CrewRole role, CohesionState state) {
		double base = switch (role) {
			case GUARD -> 64.0D;
			case RANGED, BREACHER -> 196.0D;
			case SCOUT -> 484.0D;
			default -> 144.0D;
		};
		return applyFormationDistanceMultiplier(base, state);
	}

	static double namedIdleFormationStartDistanceSquared(CrewRole role, CohesionState state) {
		// Legacy lets CHAOTIC members drift until the hard-return boundary unless
		// combat or an operation supplies a stronger reason to regroup.
		return state == CohesionState.CHAOTIC
				? applyFormationDistanceMultiplier(NAMED_HARD_RETURN_SQUARED, state)
				: namedFormationStartDistanceSquared(role, state);
	}

	static double namedFormationStopDistanceSquared(CrewRole role, CohesionState state) {
		double base = switch (role) {
			case GUARD -> 36.0D;
			case RANGED, BREACHER -> 100.0D;
			case SCOUT -> 256.0D;
			default -> 81.0D;
		};
		return applyFormationDistanceMultiplier(base, state);
	}

	static double namedRejoinArrivalDistanceSquared(CrewRole role, CohesionState state,
			boolean livePlayerTarget, boolean travelingToOperation) {
		if (livePlayerTarget) {
			return applyFormationDistanceMultiplier(NAMED_HARD_RETURN_SQUARED, state);
		}
		if (travelingToOperation) {
			return applyFormationDistanceMultiplier(NAMED_OBJECTIVE_HARD_RETURN_SQUARED, state);
		}
		if (state == CohesionState.CHAOTIC) {
			return applyFormationDistanceMultiplier(NAMED_HARD_RETURN_SQUARED, state);
		}
		return namedFormationStopDistanceSquared(role, state);
	}

	private static double applyFormationDistanceMultiplier(double distanceSquared, CohesionState state) {
		return switch (state) {
			case STRAINED -> distanceSquared * 1.70D;
			case CHAOTIC -> distanceSquared * 3.0D;
			default -> distanceSquared;
		};
	}

	private static double formationSpeed(Crossed mob) {
		double speed = mob.getCrewRole() == CrewRole.SCOUT ? 1.12D : mob.getEffectiveHuntingPartyInvestigateSpeed();
		return switch (mob.getCohesionState()) {
			case STRAINED -> speed * 0.94D;
			case CHAOTIC -> speed * 0.82D;
			default -> speed;
		};
	}

	private static final class VillageWarningProvider implements CrossedObjectiveProvider {
		private long nextScanAt;
		private BlockPos locallyOwnedTarget;
		private long locallyOwnedRevision = Long.MIN_VALUE;
		private BlockPos suppressedEntityTarget;
		private long suppressedEntityRevision = Long.MIN_VALUE;

		@Override
		public TraversalObjective currentObjective(Crossed mob) {
			if (!(mob.getWorld() instanceof ServerWorld world) || mob.getTarget() != null
					|| mob.hasActiveLastKnownTargetSearch() || mob.hasActiveHuntingPartyInvestigation()) {
				retireLocal(mob);
				return null;
			}
			if (mob.hasActiveVillageWarningInvestigation()) {
				BlockPos activeTarget = mob.getVillageWarningInvestigationTarget();
				long activeRevision = mob.getVillageWarningInvestigationRevision();
				boolean locallyOwned = activeTarget != null && activeTarget.equals(this.locallyOwnedTarget)
						&& activeRevision == this.locallyOwnedRevision;
				boolean suppressedState = activeTarget != null && activeTarget.equals(this.suppressedEntityTarget)
						&& activeRevision == this.suppressedEntityRevision;
				if (locallyOwned || !suppressedState) {
					// Existing/copied/manual entity warning state is valid evidence, but it was not
					// acquired by this provider and must never be retired by the local sweep lifecycle.
					if (!locallyOwned) {
						clearLocalOwnership();
					}
					clearSuppression();
					return coordinate(mob, TraversalObjective.Kind.INVESTIGATION, null,
							activeTarget, 4.0D, false, mob.getEffectiveHuntingPartyInvestigateSpeed());
				}
			} else {
				clearLocalOwnership();
				clearSuppression();
			}
			long now = world.getTime();
			if (now < this.nextScanAt) {
				return null;
			}
			this.nextScanAt = now + WARNING_SCAN_INTERVAL_TICKS + Math.floorMod(mob.getId(), 50);
			BlockPos warning = VillagePressureManager.findRecentWarning(
					world, mob.getBlockPos(), WARNING_SEARCH_RANGE).orElse(null);
			if (warning == null) {
				return null;
			}
			BlockPos resolved = CrossedNavigationHelper.findNearestReachableGroundPos(mob, warning, 10, 5).orElse(null);
			if (resolved == null) {
				return null;
			}
			mob.setVillageWarningInvestigationTarget(resolved, WARNING_OBJECTIVE_TICKS);
			this.locallyOwnedTarget = resolved.toImmutable();
			this.locallyOwnedRevision = mob.getVillageWarningInvestigationRevision();
			clearSuppression();
			return coordinate(mob, TraversalObjective.Kind.INVESTIGATION, null, resolved, 4.0D,
					false, mob.getEffectiveHuntingPartyInvestigateSpeed());
		}

		private void retireLocal(Crossed mob) {
			retireLocal(mob, null, Long.MIN_VALUE);
		}

		private void retireLocal(Crossed mob, BlockPos suppliedTarget, long suppliedRevision) {
			BlockPos activeTarget = mob.hasActiveVillageWarningInvestigation()
					? mob.getVillageWarningInvestigationTarget()
					: null;
			long activeRevision = activeTarget == null ? Long.MIN_VALUE : mob.getVillageWarningInvestigationRevision();
			// When scheduler retirement names the warning that actually supplied traversal,
			// suppress only that still-current entity state. A newer/manual replacement is dormant
			// with respect to the stopped goal and must remain eligible on its own lifecycle.
			if (activeTarget != null && (suppliedTarget == null
					|| activeTarget.equals(suppliedTarget) && activeRevision == suppliedRevision)) {
				this.suppressedEntityTarget = activeTarget.toImmutable();
				this.suppressedEntityRevision = activeRevision;
			} else {
				clearSuppression();
			}
			clearLocalOwnership();
		}

		private boolean hasLocallyOwnedState(Crossed mob) {
			return this.locallyOwnedTarget != null
					&& mob.hasActiveVillageWarningInvestigation()
					&& this.locallyOwnedTarget.equals(mob.getVillageWarningInvestigationTarget())
					&& this.locallyOwnedRevision == mob.getVillageWarningInvestigationRevision();
		}

		private void retireCompletedLocalWarning(Crossed mob, TraversalObjective raw) {
			if (!(mob.getWorld() instanceof ServerWorld world) || this.locallyOwnedTarget == null
					|| raw.position() == null || !raw.position().equals(this.locallyOwnedTarget)
					|| !hasLocallyOwnedState(mob)) {
				return;
			}
			BlockPos activeTarget = mob.getVillageWarningInvestigationTarget();
			// Retire only this provider's ownership. The retained entity warning remains
			// V2 disruption context, while RECENT_WARNINGS stays shared for other actors.
			// The local provider itself uses the legacy completed-warning 600-tick gate.
			this.suppressedEntityTarget = activeTarget.toImmutable();
			this.suppressedEntityRevision = this.locallyOwnedRevision;
			clearLocalOwnership();
			this.nextScanAt = Math.max(this.nextScanAt, world.getTime() + COMPLETED_WARNING_COOLDOWN_TICKS);
		}

		private void clearLocalOwnership() {
			this.locallyOwnedTarget = null;
			this.locallyOwnedRevision = Long.MIN_VALUE;
		}

		private void clearSuppression() {
			this.suppressedEntityTarget = null;
			this.suppressedEntityRevision = Long.MIN_VALUE;
		}
	}

	private static final class ActivityProvider implements CrossedObjectiveProvider {
		private ActivitySign sign;
		private BlockPos center;
		private BlockPos selected;
		private long nextScanAt;
		private long timeoutAt;
		private long searchUntil = -1L;
		private long nextSearchSelectionAt;
		private int failedSearchSelections;
		private long terminalNullSweepTick = Long.MIN_VALUE;
		private long lastSearchSelectionTick = Long.MIN_VALUE;

		@Override
		public TraversalObjective currentObjective(Crossed mob) {
			if (!(mob.getWorld() instanceof ServerWorld world) || !eligible(mob)) {
				resetActive();
				return null;
				}
				long now = world.getTime();
				boolean terminalSearchFailure = this.failedSearchSelections > maxSearchFailures(mob);
				boolean holdTerminalFailureThisTick = terminalSearchFailure && this.terminalNullSweepTick == now;
				if (this.sign != null && (this.sign.isExpired(now) || now >= this.timeoutAt
						|| !worthLeavingFor(mob, this.sign)
						|| this.searchUntil >= 0L && now >= this.searchUntil
						|| terminalSearchFailure && !holdTerminalFailureThisTick)) {
					resetActive();
				}
			if (this.sign == null) {
				if (now < this.nextScanAt) {
					return null;
				}
				this.nextScanAt = now + PressureSettings.getHunterActivityScanIntervalTicks()
						+ Math.floorMod(mob.getId(), mob.getArchetype() == CrossedArchetype.HUNTER ? 40 : 50);
				int range = mob.getArchetype() == CrossedArchetype.HUNTER ? 96 : 80;
				this.sign = ActivitySignManager.findBestSign(world, mob.getBlockPos(), range, now, sign -> worthLeavingFor(mob, sign)).orElse(null);
				if (this.sign == null) {
					return null;
				}
					this.center = CrossedNavigationHelper.findNearestReachableGroundPos(mob, this.sign.getPos(), 10, 5).orElse(null);
					if (this.center == null) {
						ActivitySignManager.discardSign(world, this.sign);
						resetActive();
						return null;
					}
					this.selected = this.center;
					this.timeoutAt = Math.min(this.sign.getExpiresAtTick(), now + (mob.getArchetype() == CrossedArchetype.HUNTER ? 900L : 700L));
				}

				if (arrived(mob, this.selected)) {
					if (this.searchUntil < 0L) {
						long duration = mob.getArchetype() == CrossedArchetype.HUNTER
								? PressureSettings.getHunterSearchDurationTicks()
								: Math.max(120L, PressureSettings.getHunterSearchDurationTicks() * 3L / 4L);
						this.searchUntil = Math.min(this.timeoutAt, now + duration);
					}
					// GoalSelector may resolve the provider once during cleanup/admission and again
					// from traversal.tick() at the same world time. Legacy advances at most one
					// post-arrival search stand per goal tick, so successful selection is idempotent here.
					if (now >= this.nextSearchSelectionAt && this.lastSearchSelectionTick != now) {
						this.lastSearchSelectionTick = now;
						BlockPos next = nextSearchPosition(mob);
						if (next == null) {
							this.failedSearchSelections++;
							if (this.failedSearchSelections > maxSearchFailures(mob)) {
								this.terminalNullSweepTick = now;
								// Legacy stamps the failure-only rescan cooldown at cap crossing, before
								// selector cleanup retires the activity on the following world tick.
								this.nextScanAt = failureScanDeadline(mob, now);
							}
							this.nextSearchSelectionAt = now + 20L + mob.getRandom().nextInt(15);
						} else {
							this.selected = next;
							this.failedSearchSelections = 0;
							this.terminalNullSweepTick = Long.MIN_VALUE;
							this.nextSearchSelectionAt = 0L;
						}
					}
				}

			return new TraversalObjective(TraversalObjective.Kind.ACTIVITY, this.sign.getPlayerUuid(),
					world.getRegistryKey(), this.selected, null, activitySpeed(mob), 20.25D, false);
		}

		/** Whoever has a camp to put up does not search the ground beside it for the traces of their own brawls. */
		private static boolean worthLeavingFor(Crossed mob, ActivitySign sign) { return !mob.isSettled() || sign.isLoud(); }

		private boolean eligible(Crossed mob) {
			if (!mob.getIntelligenceCapabilities().canTrackActivityEvidence()
					|| !PressureSettings.isActivitySignsEnabled() || mob.getTarget() != null
					|| mob.isTravelingToHuntingGoal() || mob.hasActiveLastKnownTargetSearch()) {
				return false;
			}
			if (mob.getArchetype() == CrossedArchetype.HUNTER) {
				return PressureSettings.isHunterTrackingEnabled();
			}
			if (mob.getArchetype() != CrossedArchetype.NAMED_CREW || !PressureSettings.areCrewRolesEnabled()
					|| mob.getCrewRole() != CrewRole.SCOUT || mob.getCohesionState().isChaoticOrWorse()) {
				return false;
			}
			Crossed leader = mob.getCrewLeader();
			return leader == null || leader == mob || leader.isAlive() && leader.getWorld() == mob.getWorld()
					&& mob.squaredDistanceTo(leader) <= 900.0D;
		}

		private BlockPos nextSearchPosition(Crossed mob) {
			int radius = mob.getArchetype() == CrossedArchetype.HUNTER ? 14 : 12;
			int attempts = mob.getArchetype() == CrossedArchetype.HUNTER ? 18 : 14;
			return CrossedNavigationHelper.pickSearchPosAround(mob, this.center, radius, 5, attempts).orElse(null);
		}

		private static int maxSearchFailures(Crossed mob) {
			return mob.getArchetype() == CrossedArchetype.HUNTER ? 6 : 5;
		}

		private static long failureScanDeadline(Crossed mob, long now) {
			int configured = PressureSettings.getHunterActivityScanIntervalTicks();
			if (mob.getArchetype() == CrossedArchetype.HUNTER) {
				return now + Math.max(80, configured) + mob.getRandom().nextInt(40);
			}
			return now + Math.max(100, configured) + mob.getRandom().nextInt(50);
		}

		private static boolean arrived(Crossed mob, BlockPos pos) {
			return pos != null && mob.squaredDistanceTo(pos.getX() + 0.5D, pos.getY(), pos.getZ() + 0.5D) <= 20.25D
					&& CrossedNavigationHelper.isValidGroundPos(mob.getWorld(), pos)
					&& CrossedNavigationHelper.hasBodySizedCoordinateApproach(mob, net.minecraft.util.math.Vec3d.ofBottomCenter(pos));
		}

		private static double activitySpeed(Crossed mob) {
			if (mob.getArchetype() == CrossedArchetype.HUNTER) {
				return 1.08D;
			}
			return mob.getCohesionState() == CohesionState.STRAINED ? 0.98D : 1.10D;
		}

		private boolean hasActiveState() {
			return this.sign != null;
		}

		private void resetActive() {
			this.sign = null;
				this.center = null;
				this.selected = null;
				this.timeoutAt = 0L;
				this.searchUntil = -1L;
				this.nextSearchSelectionAt = 0L;
				this.failedSearchSelections = 0;
				this.terminalNullSweepTick = Long.MIN_VALUE;
				this.lastSearchSelectionTick = Long.MIN_VALUE;
			}
		}

	/** Preserves legacy archetype-specific priority between activity tracking and village warnings. */
	private static final class WarningActivityProvider implements CrossedObjectiveProvider {
		private final VillageWarningProvider warning = new VillageWarningProvider();
		private final ActivityProvider activity = new ActivityProvider();
		private CrossedObjectiveProvider samePriorityActive;
		private boolean warningSupplyingTraversal;
		private BlockPos warningTraversalTarget;
		private long warningTraversalRevision = Long.MIN_VALUE;

		@Override
		public TraversalObjective currentObjective(Crossed mob) {
			if (mob.getArchetype() == CrossedArchetype.HUNTER) {
				this.samePriorityActive = null;
				if (mob.isTravelingToHuntingGoal()) {
					this.activity.resetActive();
					retireActiveWarning(mob);
					return null;
				}
				TraversalObjective activityObjective = this.activity.currentObjective(mob);
				if (activityObjective != null) {
					// Legacy priority 6 activity stops a running priority 7 warning before taking MOVE.
					retireActiveWarning(mob);
					return activityObjective;
				}
			TraversalObjective warningObjective = this.warning.currentObjective(mob);
			trackWarningTraversal(mob, warningObjective);
			return warningObjective;
			}
			if (mob.hasActiveHuntingPartyInvestigation()) {
				this.activity.resetActive();
				retireActiveWarning(mob);
				this.samePriorityActive = null;
				return null;
			}
			if (this.samePriorityActive != null) {
				TraversalObjective activeObjective = this.samePriorityActive.currentObjective(mob);
				if (activeObjective != null) {
				if (this.samePriorityActive == this.warning) {
					trackWarningTraversal(mob, activeObjective);
				} else {
					trackWarningTraversal(mob, null);
				}
					return activeObjective;
				}
			if (this.samePriorityActive == this.warning) {
				trackWarningTraversal(mob, null);
			}
				this.samePriorityActive = null;
			}
			TraversalObjective warningObjective = this.warning.currentObjective(mob);
			if (warningObjective != null) {
				this.samePriorityActive = this.warning;
				trackWarningTraversal(mob, warningObjective);
				return warningObjective;
			}
			trackWarningTraversal(mob, null);
			TraversalObjective activityObjective = this.activity.currentObjective(mob);
			if (activityObjective != null) {
				this.samePriorityActive = this.activity;
			}
			return activityObjective;
		}

		private void retireCompletedLocalWarning(Crossed mob, TraversalObjective raw) {
			boolean wasActiveLocalWarning = this.warningSupplyingTraversal && this.warning.hasLocallyOwnedState(mob);
			this.warning.retireCompletedLocalWarning(mob, raw);
			if (wasActiveLocalWarning) {
				trackWarningTraversal(mob, null);
			}
			if (this.samePriorityActive == this.warning) {
				this.samePriorityActive = null;
			}
		}

		private void retireForSchedulerPreemption(Crossed mob) {
			if (this.activity.hasActiveState()) {
				this.activity.resetActive();
			}
			retireActiveWarning(mob);
			this.samePriorityActive = null;
		}

		private void retireActiveWarning(Crossed mob) {
			if (!this.warningSupplyingTraversal) {
				return;
			}
			// Suppress only a warning that actually owned traversal. Entity warning TTL and
			// the scan deadline remain intact; dormant manual/copied state is not touched.
			this.warning.retireLocal(mob, this.warningTraversalTarget, this.warningTraversalRevision);
			trackWarningTraversal(mob, null);
			if (this.samePriorityActive == this.warning) {
				this.samePriorityActive = null;
			}
		}

		private void trackWarningTraversal(Crossed mob, TraversalObjective objective) {
			this.warningSupplyingTraversal = objective != null;
			this.warningTraversalTarget = objective == null || objective.position() == null
					? null
					: objective.position().toImmutable();
			this.warningTraversalRevision = objective == null
					? Long.MIN_VALUE
					: mob.getVillageWarningInvestigationRevision();
		}
	}

	private static final class VillageDisruptionProvider implements CrossedObjectiveProvider {
		private static final long SCAN_INTERVAL_TICKS = 90L;
		private BlockPos selectedTarget;
		private BlockPos selectedSource;
		private long nextScanAt;

		@Override
		public TraversalObjective currentObjective(Crossed mob) {
			if (!(mob.getWorld() instanceof ServerWorld world)) {
				clear();
				return null;
			}
			CrossedVillageDisruptionService.SuccessfulCompletion completion =
					CrossedVillageDisruptionService.consumeSuccessfulCompletion(mob);
			if (completion != null) {
				this.nextScanAt = Math.max(this.nextScanAt, villageDisruptionScanDeadline(completion.completedAt()));
				clear();
			}
			if (!eligible(mob, world)) {
				clear();
				return null;
			}
			long now = world.getTime();
			if (this.selectedTarget != null) {
				if (CrossedVillageDisruptionService.getVillageBreakTier(mob, world, this.selectedTarget,
						world.getBlockState(this.selectedTarget)) == com.branrod.crossednomad.util.CrossedBlockBreakHelper.BreakTier.NONE
						|| mob.squaredDistanceTo(this.selectedTarget.getX() + 0.5D, this.selectedTarget.getY(),
								this.selectedTarget.getZ() + 0.5D) > 12.0D) {
					clear();
				} else {
					return objective(mob);
				}
			}
			if (now < this.nextScanAt) {
				return null;
			}
			this.nextScanAt = now + SCAN_INTERVAL_TICKS + Math.floorMod(mob.getId(), 70);
			CrossedVillageDisruptionService.DisruptionTarget target =
					CrossedVillageDisruptionService.findBestTarget(mob, world).orElse(null);
			if (target == null) {
				return null;
			}
			this.selectedTarget = target.pos();
			this.selectedSource = mob.getBlockPos().toImmutable();
			return objective(mob);
		}

		private TraversalObjective objective(Crossed mob) {
			return new TraversalObjective(TraversalObjective.Kind.VILLAGE_DISRUPTION, null,
					mob.getWorld().getRegistryKey(), this.selectedSource, null, mob.getEffectiveHuntingPartyInvestigateSpeed(),
					0.64D, false, this.selectedTarget);
		}

		private static boolean eligible(Crossed mob, ServerWorld world) {
			return mob.getTarget() == null && !RaidDestruction.limited(mob) && PressureSettings.isBlockBreakingEnabled()
					&& PressureSettings.isRaidBlockDamageEnabled()
					&& world.getGameRules().getBoolean(GameRules.DO_MOB_GRIEFING)
					&& (mob.hasActiveVillageWarningInvestigation() || mob.hasActiveLastKnownTargetSearch()
							|| mob.hasActiveHuntingPartyInvestigation() && mob.hasReachedHuntingPartyInvestigation());
		}

		private void clear() {
			this.selectedTarget = null;
			this.selectedSource = null;
		}
	}
}
