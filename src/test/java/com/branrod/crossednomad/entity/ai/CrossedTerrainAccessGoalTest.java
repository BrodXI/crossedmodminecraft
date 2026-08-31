package com.branrod.crossednomad.entity.ai;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import com.branrod.crossednomad.entity.ai.CrossedTerrainAccessGoal.NormalPathProbeResult;
import com.branrod.crossednomad.entity.ai.CrossedTerrainAccessGoal.PathProgressSignature;
import com.branrod.crossednomad.entity.ai.CrossedTerrainAccessGoal.ClaimedPathDecision;
import com.branrod.crossednomad.entity.ai.CrossedTerrainAccessGoal.SharedTickBudget;
import com.branrod.crossednomad.entity.ai.CrossedTerrainAccessGoal.ActionInvalidation;
import com.branrod.crossednomad.entity.ai.CrossedTerrainAccessGoal.GravityEnvelopeAssessment;
import com.branrod.crossednomad.entity.ai.CrossedTerrainAccessGoal.GravityEnvelopeCell;
import com.branrod.crossednomad.entity.ai.CrossedTerrainAccessGoal.GravitySettlementDecision;
import com.branrod.crossednomad.entity.ai.CrossedTerrainAccessGoal.GravitySettlementObservation;
import com.branrod.crossednomad.entity.ai.CrossedTerrainAccessGoal.GravitySettlementState;
import com.branrod.crossednomad.entity.ai.CrossedTerrainAccessGoal.GravitySettlementUpdate;
import com.branrod.crossednomad.entity.ai.CrossedTerrainAccessGoal.WaterExitDestination;
import com.branrod.crossednomad.entity.ai.CrossedTerrainAccessGoal.WaterExitProgressDecision;
import com.branrod.crossednomad.entity.ai.CrossedTerrainAccessGoal.WaterExitSteeringPhase;
import com.branrod.crossednomad.entity.ai.CrossedTerrainPlanner.ActionType;

import net.minecraft.entity.ai.goal.Goal.Control;
import com.branrod.crossednomad.util.CrossedTerrainGeometry;

import net.minecraft.entity.ai.pathing.Path;
import net.minecraft.entity.ai.pathing.PathNode;
import net.minecraft.util.math.BlockPos;

final class CrossedTerrainAccessGoalTest {
	@Test
	void crowdedOrdinaryMoveRouteStaysUnderMeleeRightOfWay() {
		assertTrue(CrossedTerrainAccessGoal.shouldDeferMoveOnlyPlanToCrowdRecovery(
				true, true, true, true));
		assertFalse(CrossedTerrainAccessGoal.shouldDeferMoveOnlyPlanToCrowdRecovery(
				false, true, true, true));
		assertFalse(CrossedTerrainAccessGoal.shouldDeferMoveOnlyPlanToCrowdRecovery(
				true, false, true, true));
		assertFalse(CrossedTerrainAccessGoal.shouldDeferMoveOnlyPlanToCrowdRecovery(
				true, true, false, true));
		assertFalse(CrossedTerrainAccessGoal.shouldDeferMoveOnlyPlanToCrowdRecovery(
				true, true, true, false));
	}

	@Test
	void completedPlacementCenteringDoesNotOscillateOnSubBlockDrift() {
		assertTrue(CrossedTerrainAccessGoal.shouldContinuePlacementCentering(
				false, 0.0D, 0.2501D));
		assertFalse(CrossedTerrainAccessGoal.shouldContinuePlacementCentering(
				false, 0.0D, 0.2499D));
		assertFalse(CrossedTerrainAccessGoal.shouldContinuePlacementCentering(
				true, 0.0D, 0.40D));
	}

	@Test
	void reversibleWorldModificationRestrictionCannotCreateAHardBackoff() {
		assertEquals(
				112L,
				CrossedTerrainAccessGoal.adjustPlanTimeForWorldModificationTransition(
						false, false, 100L, 700L, 12));
		assertEquals(
				100L,
				CrossedTerrainAccessGoal.adjustPlanTimeForWorldModificationTransition(
						true, true, 100L, 700L, 12));
		assertEquals(
				150L,
				CrossedTerrainAccessGoal.adjustPlanTimeForWorldModificationTransition(
						false, true, 100L, 150L, 12));
	}

	@Test
	void usablePathKeepsOnlyTheVerifiedNonMutatingExitSuffix() {
		assertTrue(CrossedTerrainAccessGoal.shouldRetainPostModificationHandoff(true, false));
		assertFalse(CrossedTerrainAccessGoal.shouldRetainPostModificationHandoff(true, true));
		assertFalse(CrossedTerrainAccessGoal.shouldRetainPostModificationHandoff(false, false));
	}

	@Test
	void ordinaryDeepDropGeometryRequiresAnAdjacentLipAndExactShaft() {
		var source = new net.minecraft.util.math.BlockPos(4, 10, 7);
		var entry = source.east();
		var landing = entry.down(3);

		assertTrue(CrossedTerrainAccessGoal.isValidDropDownGeometry(source, entry, landing, 3));
		assertFalse(CrossedTerrainAccessGoal.isValidDropDownGeometry(source, source, source.down(3), 3));
		assertFalse(CrossedTerrainAccessGoal.isValidDropDownGeometry(source, entry, entry.down(), 3));
		assertFalse(CrossedTerrainAccessGoal.isValidDropDownGeometry(source, entry, entry.down(4), 3));
		assertFalse(CrossedTerrainAccessGoal.isValidDropDownGeometry(
				source,
				entry,
				entry.south().down(3),
				3));
	}

	@Test
	void physicalDropHeightHonorsPartialBlockLandingSurfaces() {
		assertTrue(CrossedTerrainAccessGoal.isDropHeightWithinLimit(10.0D, 7.0D, 3));
		assertFalse(CrossedTerrainAccessGoal.isDropHeightWithinLimit(10.0D, 6.5D, 3));
		assertFalse(CrossedTerrainAccessGoal.isDropHeightWithinLimit(Double.NaN, 7.0D, 3));
		assertFalse(CrossedTerrainAccessGoal.isDropHeightWithinLimit(10.0D, 10.0D, 3));
	}

	@Test
	void movingLiveTargetsInvalidateEveryUncommittedWorldMutationPromptly() {
		for (ActionType type : new ActionType[] {
				ActionType.OPEN,
				ActionType.OPEN_AND_DROP,
				ActionType.BREAK,
				ActionType.PLACE_BRIDGE,
				ActionType.PLACE_STEP,
				ActionType.PILLAR_UP }) {
			assertFalse(CrossedTerrainAccessGoal.liveTargetMutationDriftRequiresReplan(
					true, type, false, 1.0D));
			assertTrue(CrossedTerrainAccessGoal.liveTargetMutationDriftRequiresReplan(
					true, type, false, 1.01D));
		}

		assertFalse(CrossedTerrainAccessGoal.liveTargetMutationDriftRequiresReplan(
				false, ActionType.PLACE_BRIDGE, false, 64.0D));
		assertFalse(CrossedTerrainAccessGoal.liveTargetMutationDriftRequiresReplan(
				true, ActionType.MOVE, false, 64.0D));
		assertFalse(CrossedTerrainAccessGoal.liveTargetMutationDriftRequiresReplan(
				true, ActionType.WATER_EXIT, false, 64.0D));
		assertFalse(CrossedTerrainAccessGoal.liveTargetMutationDriftRequiresReplan(
				true, ActionType.DROP_DOWN, true, 64.0D));
	}

	@Test
	void terrainAccessLetsVanillaSwimOwnJumpWhileLandActionsCanPulseIt() {
		assertEquals(
				EnumSet.of(Control.MOVE, Control.LOOK),
				CrossedTerrainAccessGoal.terrainAccessControls());
		assertFalse(CrossedTerrainAccessGoal.terrainAccessControls().contains(Control.JUMP));
	}

	@Test
	void waterExitClassifiesStaticShoreBeforeDynamicOccupancy() {
		assertEquals(
				WaterExitDestination.DRY_SHORE,
				CrossedTerrainAccessGoal.classifyWaterExitDestination(true, false));
		assertEquals(
				WaterExitDestination.WATER_WAYPOINT,
				CrossedTerrainAccessGoal.classifyWaterExitDestination(false, true));
		assertEquals(
				WaterExitDestination.INVALID,
				CrossedTerrainAccessGoal.classifyWaterExitDestination(false, false));
		assertEquals(
				WaterExitDestination.DRY_SHORE,
				CrossedTerrainAccessGoal.classifyWaterExitDestination(true, true));
	}

	@Test
	void waterExitTimeoutAndNoProgressAreStrictlyBounded() {
		assertEquals(
				WaterExitProgressDecision.CONTINUE,
				CrossedTerrainAccessGoal.waterExitProgressDecision(140L, 200L, 100L));
		assertEquals(
				WaterExitProgressDecision.NO_PROGRESS,
				CrossedTerrainAccessGoal.waterExitProgressDecision(141L, 200L, 100L));
		assertEquals(
				WaterExitProgressDecision.ACTION_TIMEOUT,
				CrossedTerrainAccessGoal.waterExitProgressDecision(201L, 200L, 190L));
	}

	@Test
	void aStartedWaterExitIsNotSurrenderedToTransientCombatReadiness() {
		// The executor lifts the actor above its own source cell, which can put a
		// target on the bank inside attack range mid-exit. Releasing the plan there
		// drops the actor back into the pool, so the exit must keep ownership.
		assertTrue(CrossedTerrainAccessGoal.holdsPlanThroughCombatReadiness(
				ActionType.WATER_EXIT, true));
	}

	@Test
	void anUnstartedWaterExitStillYieldsToCombat() {
		// Nothing is committed before the action initializes: an actor already able
		// to fight from where it stands must not be dragged into the water first.
		assertFalse(CrossedTerrainAccessGoal.holdsPlanThroughCombatReadiness(
				ActionType.WATER_EXIT, false));
	}

	@Test
	void onlyWaterExitHoldsThePlanThroughCombatReadiness() {
		for (ActionType type : ActionType.values()) {
			if (type == ActionType.WATER_EXIT) {
				continue;
			}
			assertFalse(
					CrossedTerrainAccessGoal.holdsPlanThroughCombatReadiness(type, true),
					type + " must still hand a combat-ready actor to its attack goals");
		}
		assertFalse(CrossedTerrainAccessGoal.holdsPlanThroughCombatReadiness(null, true));
	}

	@Test
	void aHeldWaterExitStillAgesIntoItsOwnTimeoutInsteadOfCyclingForever() {
		// Holding the plan through combat readiness is only safe because the action
		// keeps ageing. Drive the real decision every tick with no progress and no
		// re-initialization: it must invalidate inside the no-progress window.
		long start = 1_000L;
		long actionExpiresAt = start + 100L;
		long lastProgressAt = start;
		long invalidatedAt = -1L;
		WaterExitProgressDecision outcome = WaterExitProgressDecision.CONTINUE;

		for (long now = start; now <= start + 400L; now++) {
			assertTrue(CrossedTerrainAccessGoal.holdsPlanThroughCombatReadiness(
					ActionType.WATER_EXIT, true),
					"a started water exit must stay owned while it ages");
			WaterExitProgressDecision decision = CrossedTerrainAccessGoal.waterExitProgressDecision(
					now, actionExpiresAt, lastProgressAt);
			if (decision != WaterExitProgressDecision.CONTINUE) {
				invalidatedAt = now;
				outcome = decision;
				break;
			}
		}

		assertEquals(WaterExitProgressDecision.NO_PROGRESS, outcome);
		assertEquals(start + 41L, invalidatedAt,
				"a stalled water exit must invalidate one tick past the 40-tick window");
	}

	@Test
	void reversibleWaterExitCancelsOnTargetOrDimensionChange() {
		assertTrue(CrossedTerrainAccessGoal.reversibleWaterExitContextMatches(true, true));
		assertFalse(CrossedTerrainAccessGoal.reversibleWaterExitContextMatches(true, false));
		assertFalse(CrossedTerrainAccessGoal.reversibleWaterExitContextMatches(false, true));
		assertFalse(CrossedTerrainAccessGoal.reversibleWaterExitContextMatches(false, false));
	}

	@Test
	void verifiedWaterEscapeOutranksAFalsePositiveVanillaWaterPathUntilDry() {
		assertTrue(CrossedTerrainAccessGoal.shouldPreferVerifiedWaterExit(true, false));
		assertTrue(CrossedTerrainAccessGoal.shouldPreferVerifiedWaterExit(false, true));
		assertFalse(CrossedTerrainAccessGoal.shouldPreferVerifiedWaterExit(false, false));
	}

	@Test
	void raisedAndLoweredBanksUseTheSameSegmentOrderAsTheProvenSweep() {
		assertEquals(
				WaterExitSteeringPhase.DIRECT,
				CrossedTerrainAccessGoal.waterExitSteeringPhase(false, 10.0D, 10.0D, 11.125D, false));
		assertEquals(
				WaterExitSteeringPhase.ASCEND_AT_SOURCE,
				CrossedTerrainAccessGoal.waterExitSteeringPhase(true, 10.0D, 11.0D, 10.2D, false));
		assertEquals(
				WaterExitSteeringPhase.CROSS_AFTER_ASCENT,
				CrossedTerrainAccessGoal.waterExitSteeringPhase(true, 10.0D, 11.0D, 11.02D, false));
		assertEquals(
				WaterExitSteeringPhase.CROSS_BEFORE_DESCENT,
				CrossedTerrainAccessGoal.waterExitSteeringPhase(true, 11.0D, 10.0D, 11.0D, false));
		assertEquals(
				WaterExitSteeringPhase.DESCEND_AT_DESTINATION,
				CrossedTerrainAccessGoal.waterExitSteeringPhase(true, 11.0D, 10.0D, 11.0D, true));
		assertEquals(
				WaterExitSteeringPhase.ASCEND_AT_SOURCE,
				CrossedTerrainAccessGoal.waterExitSteeringPhase(false, 10.0D, 11.0D, 10.0D, false));
		assertEquals(0.08D, CrossedTerrainAccessGoal.waterExitVerticalVelocity(
				WaterExitSteeringPhase.ASCEND_AT_SOURCE, -0.2D));
		assertEquals(0.025D, CrossedTerrainAccessGoal.waterExitVerticalVelocity(
				WaterExitSteeringPhase.CROSS_AFTER_ASCENT, -0.2D));
		assertEquals(-0.2D, CrossedTerrainAccessGoal.waterExitVerticalVelocity(
				WaterExitSteeringPhase.DIRECT, -0.2D));
	}

	@Test
	void waterExitCorridorRejectsCurrentOrCrowdDisplacement() {
		BlockPos source = new BlockPos(0, 10, 0);
		BlockPos raisedBank = new BlockPos(1, 11, 0);
		assertTrue(CrossedTerrainAccessGoal.isWithinWaterExitCorridor(
				source, raisedBank, WaterExitSteeringPhase.ASCEND_AT_SOURCE,
				11.0D, 0.5D, 10.6D, 0.5D));
		assertFalse(CrossedTerrainAccessGoal.isWithinWaterExitCorridor(
				source, raisedBank, WaterExitSteeringPhase.ASCEND_AT_SOURCE,
				11.0D, 0.5D, 10.6D, 2.0D));
		assertTrue(CrossedTerrainAccessGoal.isWithinWaterExitCorridor(
				source, raisedBank, WaterExitSteeringPhase.CROSS_AFTER_ASCENT,
				11.0D, 1.0D, 11.05D, 0.5D));
		assertFalse(CrossedTerrainAccessGoal.isWithinWaterExitCorridor(
				source, raisedBank, WaterExitSteeringPhase.CROSS_AFTER_ASCENT,
				11.0D, 1.0D, 10.7D, 0.5D));

		BlockPos surfaceWater = new BlockPos(1, 10, 0);
		assertTrue(CrossedTerrainAccessGoal.isWithinWaterExitCorridor(
				source, surfaceWater, WaterExitSteeringPhase.DIRECT,
				10.25D, 1.0D, 11.125D, 0.5D));
		assertFalse(CrossedTerrainAccessGoal.isWithinWaterExitCorridor(
				source, surfaceWater, WaterExitSteeringPhase.DIRECT,
				10.25D, 1.0D, 11.61D, 0.5D));
	}

	@Test
	void surfaceBuoyancyStillOccupiesThePlannedWaterCell() {
		assertTrue(CrossedTerrainAccessGoal.isWithinWaterWaypointHeight(10, 10, 10.4D));
		assertTrue(CrossedTerrainAccessGoal.isWithinWaterWaypointHeight(10, 11, 11.125D));
		assertFalse(CrossedTerrainAccessGoal.isWithinWaterWaypointHeight(10, 12, 12.0D));
		assertFalse(CrossedTerrainAccessGoal.isWithinWaterWaypointHeight(10, 11, 11.36D));
		assertFalse(CrossedTerrainAccessGoal.isWaterWaypointReached(10, 11, 11.125D, 0.234D));
		assertTrue(CrossedTerrainAccessGoal.isWaterWaypointReached(10, 11, 11.125D, 0.159D));
	}

	@Test
	void fullBlockShoreRequiresFeetInTheDestinationCellButPartialSupportUsesPhysicalHeight() {
		assertFalse(CrossedTerrainAccessGoal.waterShoreVerticallyReached(11, 11.0D, 10, 10.85D));
		assertTrue(CrossedTerrainAccessGoal.waterShoreVerticallyReached(11, 11.0D, 11, 11.02D));
		assertTrue(CrossedTerrainAccessGoal.waterShoreVerticallyReached(11, 10.5D, 10, 10.5D));
		assertFalse(CrossedTerrainAccessGoal.waterShoreVerticallyReached(11, 10.5D, 10, 10.75D));
	}

	@Test
	void onlyCommittedExactBreaksAndOpensKeepTheLargerDriftAllowance() {
		assertFalse(CrossedTerrainAccessGoal.liveTargetMutationDriftRequiresReplan(
				true, ActionType.BREAK, true, 4.0D));
		assertFalse(CrossedTerrainAccessGoal.liveTargetMutationDriftRequiresReplan(
				true, ActionType.OPEN, true, 4.0D));
		assertFalse(CrossedTerrainAccessGoal.liveTargetMutationDriftRequiresReplan(
				true, ActionType.OPEN_AND_DROP, true, 4.0D));
		assertFalse(CrossedTerrainAccessGoal.liveTargetMutationDriftRequiresReplan(
				true, ActionType.PLACE_BRIDGE, true, 4.0D));
		assertFalse(CrossedTerrainAccessGoal.liveTargetMutationDriftRequiresReplan(
				true, ActionType.PILLAR_UP, true, 4.0D));
		assertTrue(CrossedTerrainAccessGoal.liveTargetMutationDriftRequiresReplan(
				true, ActionType.PLACE_BRIDGE, true, 36.01D));
	}

	@Test
	void openDropGeometryIsSameColumnDirectlyUnderfootAndBounded() {
		var source = new net.minecraft.util.math.BlockPos(4, 10, 7);
		var hatch = source.down();
		assertTrue(CrossedTerrainAccessGoal.isValidOpenDropGeometry(
				source, hatch, source.down(3), 3));
		assertTrue(CrossedTerrainAccessGoal.isValidOpenDropGeometry(
				source.add(-1, 0, 0), hatch, source.down(3), 3));
		assertFalse(CrossedTerrainAccessGoal.isValidOpenDropGeometry(
				source, hatch, source.down(4), 3));
		assertFalse(CrossedTerrainAccessGoal.isValidOpenDropGeometry(
				source, source.down(2), source.down(3), 3));
		assertFalse(CrossedTerrainAccessGoal.isValidOpenDropGeometry(
				source, hatch, source.add(1, -2, 0), 3));
		assertFalse(CrossedTerrainAccessGoal.isValidOpenDropGeometry(
				source, hatch, source, 3));
	}

	@Test
	void initializedActionDeadlinePausesWithoutExtendingPastContention() {
		assertEquals(106L, CrossedTerrainAccessGoal.actionExpiryAfterObstaclePause(105L, 105L, 145L));
		assertEquals(111L, CrossedTerrainAccessGoal.actionExpiryAfterObstaclePause(100L, 110L, 145L));
		assertEquals(145L, CrossedTerrainAccessGoal.actionExpiryAfterObstaclePause(144L, 144L, 145L));
		assertEquals(145L, CrossedTerrainAccessGoal.actionExpiryAfterObstaclePause(145L, 145L, 145L));
		assertEquals(200L, CrossedTerrainAccessGoal.actionExpiryAfterObstaclePause(200L, 120L, 145L));
		assertEquals(105L, CrossedTerrainAccessGoal.actionExpiryAfterObstaclePause(105L, 146L, 145L));
	}

	@Test
	void onlyTerrainExecutionFailuresAndPersistentTerrainRejectionsPoisonAnExactAction() {
		assertFalse(ActionInvalidation.SOURCE_DISPLACED.learnsAction());
		assertFalse(ActionInvalidation.EXPECTED_STATE_DRIFT.learnsAction());
		assertFalse(ActionInvalidation.UNLOADED_BOUNDARY.learnsAction());
		assertFalse(ActionInvalidation.POLICY_CHANGED.learnsAction());
		assertFalse(ActionInvalidation.TEMPORARY_STAND_INVALID.learnsAction());
		assertFalse(ActionInvalidation.TRANSIENT_WORLD_STATE.learnsAction());
		assertFalse(ActionInvalidation.MOVEMENT_TIMEOUT.learnsAction());
		assertFalse(ActionInvalidation.MOVEMENT_STALLED.learnsAction());
		assertFalse(ActionInvalidation.SETTLEMENT_TIMEOUT.learnsAction());
		assertFalse(ActionInvalidation.SETTLEMENT_UNSAFE.learnsAction());
		assertFalse(ActionInvalidation.COMMITTED_FALL_TIMEOUT.learnsAction());
		assertTrue(ActionInvalidation.ACTION_TIMEOUT.learnsAction());
		assertTrue(ActionInvalidation.NO_PROGRESS.learnsAction());
		assertTrue(ActionInvalidation.EXECUTION_FAILURE.learnsAction());
	}

	@Test
	void boundedGravityEnvelopeRequiresLandingFallPathStackAndTopBoundary() {
		List<GravityEnvelopeCell> column = List.of(
				cell(false, false, true, false),
				cell(true, false, false, false),
				cell(true, false, false, false),
				cell(false, false, true, false),
				cell(false, true, true, false),
				cell(false, true, true, false),
				cell(true, false, false, false));

		assertEquals(
				GravityEnvelopeAssessment.SAFE,
				CrossedTerrainAccessGoal.assessGravityEnvelope(column, 3, 32));
		assertEquals(
				GravityEnvelopeAssessment.UNBOUNDED,
				CrossedTerrainAccessGoal.assessGravityEnvelope(column, 3, 6));
	}

	@Test
	void protectedBoundariesAreSafeButProtectedFallingCellsAreNot() {
		List<GravityEnvelopeCell> column = new ArrayList<>(List.of(
				new GravityEnvelopeCell(true, false, false, true, true, true, false, true, true, false),
				cell(true, false, false, false),
				cell(true, false, false, false),
				cell(false, false, true, false),
				cell(false, true, true, false),
				cell(false, true, true, false),
				new GravityEnvelopeCell(true, true, false, true, true, true, false, true, false, false)));

		assertEquals(GravityEnvelopeAssessment.SAFE,
				CrossedTerrainAccessGoal.assessGravityEnvelope(column, 3, 32));

		column.set(4, new GravityEnvelopeCell(true, false, true, true, true, true, false, true, true, false));
		assertEquals(GravityEnvelopeAssessment.UNSAFE,
				CrossedTerrainAccessGoal.assessGravityEnvelope(column, 3, 32));
	}

	@Test
	void protectedReplaceableFallDestinationIsNeverOverwrittenIndirectly() {
		List<GravityEnvelopeCell> column = new ArrayList<>(List.of(
				new GravityEnvelopeCell(true, false, false, true, true, true, false, true, true, false),
				cell(true, false, false, false),
				cell(false, false, true, false),
				cell(false, true, true, false),
				cell(true, false, false, false)));

		column.set(1, new GravityEnvelopeCell(
				true, true, false, true, true, true, false, true, false, false));
		assertEquals(GravityEnvelopeAssessment.UNSAFE,
				CrossedTerrainAccessGoal.assessGravityEnvelope(column, 2, 32));
	}

	@Test
	void gravityEnvelopeRejectsAFluidUnsafeLowerShaftNeighborhood() {
		List<GravityEnvelopeCell> column = new ArrayList<>(List.of(
				cell(false, false, true, false),
				cell(true, false, false, false),
				cell(false, false, true, false),
				cell(false, true, true, false),
				cell(true, false, false, false)));

		column.set(1, new GravityEnvelopeCell(
				true, true, false, true, false, true, true, true, false, false));
		assertEquals(GravityEnvelopeAssessment.UNSAFE,
				CrossedTerrainAccessGoal.assessGravityEnvelope(column, 2, 32));
	}

	@Test
	void gravityEnvelopeRejectsAnUnsafeIndirectlyRemovedFallingCell() {
		List<GravityEnvelopeCell> column = new ArrayList<>(List.of(
				cell(false, false, true, false),
				cell(true, false, false, false),
				cell(false, false, true, false),
				cell(false, true, true, false),
				cell(true, false, false, false)));

		column.set(3, new GravityEnvelopeCell(
				true, false, true, true, false, true, true, true, true, false));
		assertEquals(GravityEnvelopeAssessment.UNSAFE,
				CrossedTerrainAccessGoal.assessGravityEnvelope(column, 2, 32));
	}

	@Test
	void repeatedIdenticalGravityRejectionsBecomeBoundedWhileChangesResetTheCount() {
		assertEquals(1, CrossedTerrainAccessGoal.nextRepeatedGravityRejectionCount(
				false, true, 2, 3));
		assertEquals(1, CrossedTerrainAccessGoal.nextRepeatedGravityRejectionCount(
				true, false, 2, 3));
		assertEquals(2, CrossedTerrainAccessGoal.nextRepeatedGravityRejectionCount(
				true, true, 1, 3));
		assertEquals(3, CrossedTerrainAccessGoal.nextRepeatedGravityRejectionCount(
				true, true, 3, 3));
		assertThrows(IllegalArgumentException.class,
				() -> CrossedTerrainAccessGoal.nextRepeatedGravityRejectionCount(
						true, true, 1, 0));
	}

	@Test
	void gravityEnvelopeRejectsUnknownUnsafeAndActorIntersectingFallPaths() {
		List<GravityEnvelopeCell> safe = new ArrayList<>(List.of(
				cell(false, false, true, false),
				cell(true, false, false, false),
				cell(false, false, true, false),
				cell(false, true, true, false),
				cell(true, false, false, false)));

		safe.set(1, cell(true, false, false, true));
		assertEquals(GravityEnvelopeAssessment.UNSAFE,
				CrossedTerrainAccessGoal.assessGravityEnvelope(safe, 2, 32));

		safe.set(1, new GravityEnvelopeCell(false, true, false, true, true, true, true, true, false, false));
		assertEquals(GravityEnvelopeAssessment.UNLOADED,
				CrossedTerrainAccessGoal.assessGravityEnvelope(safe, 2, 32));

		safe.set(1, new GravityEnvelopeCell(true, true, false, false, true, true, true, true, false, false));
		assertEquals(GravityEnvelopeAssessment.UNSAFE,
				CrossedTerrainAccessGoal.assessGravityEnvelope(safe, 2, 32));

		safe.set(1, new GravityEnvelopeCell(true, true, false, true, true, false, true, true, false, false));
		assertEquals(GravityEnvelopeAssessment.UNSAFE,
				CrossedTerrainAccessGoal.assessGravityEnvelope(safe, 2, 32));

		safe.set(1, cell(true, false, false, false));
		safe.set(2, new GravityEnvelopeCell(true, false, false, true, true, true, false, true, true, false));
		assertEquals(GravityEnvelopeAssessment.UNSAFE,
				CrossedTerrainAccessGoal.assessGravityEnvelope(safe, 2, 32));

		safe.set(2, cell(false, false, true, false));
		safe.set(1, new GravityEnvelopeCell(true, true, false, true, true, true, true, false, false, false));
		assertEquals(GravityEnvelopeAssessment.UNSAFE,
				CrossedTerrainAccessGoal.assessGravityEnvelope(safe, 2, 32));

		safe.set(1, cell(true, false, false, false));
		safe.set(0, cell(true, false, false, false));
		assertEquals(GravityEnvelopeAssessment.UNSAFE,
				CrossedTerrainAccessGoal.assessGravityEnvelope(safe, 2, 32));
	}

	@Test
	void gravitySettlementNeedsThreeUnchangedClearConfirmations() {
		GravitySettlementState state = null;
		for (int confirmation = 0; confirmation < 2; confirmation++) {
			GravitySettlementUpdate update = CrossedTerrainAccessGoal.advanceGravitySettlement(
					state,
					GravitySettlementObservation.STABLE_CANDIDATE,
					99L,
					false,
					3);
			assertEquals(GravitySettlementDecision.WAIT, update.decision());
			state = update.state();
		}

		GravitySettlementUpdate settled = CrossedTerrainAccessGoal.advanceGravitySettlement(
				state,
				GravitySettlementObservation.STABLE_CANDIDATE,
				99L,
				false,
				3);
		assertEquals(GravitySettlementDecision.SETTLED, settled.decision());
	}

	@Test
	void fallingActivityAndSignatureChangesResetSettlementStability() {
		GravitySettlementState stableTwice = new GravitySettlementState(12L, 2);
		GravitySettlementUpdate active = CrossedTerrainAccessGoal.advanceGravitySettlement(
				stableTwice, GravitySettlementObservation.ACTIVE, 12L, false, 3);
		assertEquals(GravitySettlementDecision.WAIT, active.decision());
		assertEquals(0, active.state().unchangedTicks());

		GravitySettlementUpdate changed = CrossedTerrainAccessGoal.advanceGravitySettlement(
				stableTwice, GravitySettlementObservation.STABLE_CANDIDATE, 13L, false, 3);
		assertEquals(GravitySettlementDecision.WAIT, changed.decision());
		assertEquals(1, changed.state().unchangedTicks());
	}

	@Test
	void gravitySettlementUnloadUnsafeAndTimeoutAbortWithoutLearning() {
		GravitySettlementState state = new GravitySettlementState(1L, 1);
		assertEquals(GravitySettlementDecision.ABORT_UNLOADED,
				CrossedTerrainAccessGoal.advanceGravitySettlement(
						state, GravitySettlementObservation.UNLOADED, 1L, false, 3).decision());
		assertEquals(GravitySettlementDecision.ABORT_UNSAFE,
				CrossedTerrainAccessGoal.advanceGravitySettlement(
						state, GravitySettlementObservation.UNSAFE, 1L, false, 3).decision());
		assertEquals(GravitySettlementDecision.ABORT_TIMEOUT,
				CrossedTerrainAccessGoal.advanceGravitySettlement(
						state, GravitySettlementObservation.STABLE_CANDIDATE, 1L, true, 3).decision());
	}

	@Test
	void pillarShoveIsTransientUntilTheLandingPhase() {
		assertFalse(CrossedTerrainAccessGoal.pillarSourceDisplaced(false, 0.64D));
		assertTrue(CrossedTerrainAccessGoal.pillarSourceDisplaced(false, 0.6401D));
		assertFalse(CrossedTerrainAccessGoal.pillarSourceDisplaced(true, 4.0D));
		assertFalse(CrossedTerrainAccessGoal.pillarVerticalSourceDisplaced(false, 11.75D, 10));
		assertTrue(CrossedTerrainAccessGoal.pillarVerticalSourceDisplaced(false, 11.7501D, 10));
		assertTrue(CrossedTerrainAccessGoal.pillarVerticalSourceDisplaced(false, 9.7499D, 10));
		assertFalse(CrossedTerrainAccessGoal.pillarVerticalSourceDisplaced(true, 40.0D, 10));
	}

	@Test
	void buildBudgetWaitIsRetainedOnlyOnStableDryGroundWithARenewableBudget() {
		assertTrue(CrossedTerrainAccessGoal.canRetainConstructionPlanForBudget(true, false, 4));
		assertFalse(CrossedTerrainAccessGoal.canRetainConstructionPlanForBudget(false, false, 4));
		assertFalse(CrossedTerrainAccessGoal.canRetainConstructionPlanForBudget(true, true, 4));
		assertFalse(CrossedTerrainAccessGoal.canRetainConstructionPlanForBudget(true, false, 0));
	}

	@Test
	void plannerAndExecutorShareTheSameTerrainActionSourceTolerance() {
		BlockPos source = new BlockPos(4, 10, 7);
		assertTrue(CrossedTerrainGeometry.isWithinActionSourceTolerance(
				4.5D, 10.0D, 7.5D, source, 10.0D));
		assertTrue(CrossedTerrainGeometry.isWithinActionSourceTolerance(
				5.26D, 10.0D, 7.5D, source, 10.0D),
				"the observed native-navigation handoff at distance-squared 0.5776 must be accepted");
		assertTrue(CrossedTerrainGeometry.isWithinActionSourceTolerance(
				5.3D, 10.75D, 7.5D, source, 10.0D));
		assertFalse(CrossedTerrainGeometry.isWithinActionSourceTolerance(
				5.3001D, 10.0D, 7.5D, source, 10.0D));
		assertFalse(CrossedTerrainGeometry.isWithinActionSourceTolerance(
				4.5D, 10.7501D, 7.5D, source, 10.0D));
	}

	@Test
	void localMoveAssistOnlyHandlesARejectedAdjacentSafeHandoff() {
		BlockPos actor = new BlockPos(4, 10, 7);
		BlockPos adjacent = new BlockPos(5, 10, 7);
		assertTrue(CrossedTerrainAccessGoal.shouldUseLocalMoveAssist(
				true, true, actor, adjacent, 0.0D, 1.0D));
		assertFalse(CrossedTerrainAccessGoal.shouldUseLocalMoveAssist(
				false, true, actor, adjacent, 0.0D, 1.0D));
		assertFalse(CrossedTerrainAccessGoal.shouldUseLocalMoveAssist(
				true, false, actor, adjacent, 0.0D, 1.0D));
		assertFalse(CrossedTerrainAccessGoal.shouldUseLocalMoveAssist(
				true, true, actor, new BlockPos(6, 10, 7), 0.0D, 4.0D));
		assertFalse(CrossedTerrainAccessGoal.shouldUseLocalMoveAssist(
				true, true, actor, adjacent, 1.01D, 2.0D));
		assertFalse(CrossedTerrainAccessGoal.shouldUseLocalMoveAssist(
				true, true, actor, adjacent, 0.0D, 0.64D));
	}

	@Test
	void stalledMoveHandsOffOnlyForAPureTraversalRemainderWithANaturalRoute() {
		assertTrue(CrossedTerrainAccessGoal.shouldRetireStalledMove(
				true, false, NormalPathProbeResult.USABLE));
		assertFalse(CrossedTerrainAccessGoal.shouldRetireStalledMove(
				true, true, NormalPathProbeResult.USABLE),
				"an unfinished bridge must keep its elected executor and local movement state");
		assertFalse(CrossedTerrainAccessGoal.shouldRetireStalledMove(
				false, false, NormalPathProbeResult.USABLE));
		assertFalse(CrossedTerrainAccessGoal.shouldRetireStalledMove(
				true, false, NormalPathProbeResult.UNUSABLE));
		assertFalse(CrossedTerrainAccessGoal.shouldRetireStalledMove(
				true, false, NormalPathProbeResult.UNKNOWN));
	}

	@Test
	void aliveFallingBlocksRemainHardObstaclesEvenThoughTheyAreNotCollidable() {
		assertTrue(CrossedTerrainGeometry.isHardTransientTerrainObstacle(false, true, true));
		assertTrue(CrossedTerrainGeometry.isHardTransientTerrainObstacle(true, false, false));
		assertFalse(CrossedTerrainGeometry.isHardTransientTerrainObstacle(false, true, false));
		assertFalse(CrossedTerrainGeometry.isHardTransientTerrainObstacle(false, false, true));
	}

	@Test
	void worldModificationClaimsWaitForACompleteSerializedBreach() {
		assertEquals(45, CrossedTerrainAccessGoal.claimWaitTicks(false));
		assertEquals(400, CrossedTerrainAccessGoal.claimWaitTicks(true));
		assertEquals(180, CrossedTerrainAccessGoal.claimWaitTicks(ActionType.DROP_DOWN, false));
		assertEquals(45, CrossedTerrainAccessGoal.claimWaitTicks(ActionType.MOVE, false));
		assertEquals(400, CrossedTerrainAccessGoal.claimWaitTicks(ActionType.OPEN_AND_DROP, true));
		assertEquals(440L, CrossedTerrainAccessGoal.planExpiryForClaimWait(240L, 400L));
		assertEquals(900L, CrossedTerrainAccessGoal.planExpiryForClaimWait(900L, 400L));
	}

	@Test
	void committedClaimsUseExactOwnershipUntilTheirScheduledRefreshTick() {
		assertFalse(CrossedTerrainAccessGoal.committedClaimRefreshDue(119L, 120L));
		assertTrue(CrossedTerrainAccessGoal.committedClaimRefreshDue(120L, 120L));
		assertTrue(CrossedTerrainAccessGoal.committedClaimRefreshDue(121L, 120L));
	}

	@Test
	void atomicDropCorridorsPermitOnlyTheClaimedApproachExceptions() {
		assertFalse(CrossedTerrainAccessGoal.dropEntityBlocksCorridor(false, false, false, false));
		assertFalse(CrossedTerrainAccessGoal.dropEntityBlocksCorridor(true, true, false, false),
				"the active target may occupy the promised landing body");
		assertFalse(CrossedTerrainAccessGoal.dropEntityBlocksCorridor(true, false, true, true),
				"a coordinated follower at the approach must not deadlock the claim winner");
		assertTrue(CrossedTerrainAccessGoal.dropEntityBlocksCorridor(true, false, true, false),
				"a coordinated body already inside the chute remains a hard bounded wait");
		assertTrue(CrossedTerrainAccessGoal.dropEntityBlocksCorridor(true, false, false, true));
		assertTrue(CrossedTerrainAccessGoal.dropEntityBlocksCorridor(true, false, false, false));
	}

	@Test
	void overallPlanExpiryLearnsOnlyAnActionThatActuallyInitialized() {
		assertTrue(CrossedTerrainAccessGoal.planExpiryShouldLearnAction(4, 4));
		assertFalse(CrossedTerrainAccessGoal.planExpiryShouldLearnAction(-1, 4));
		assertFalse(CrossedTerrainAccessGoal.planExpiryShouldLearnAction(3, 4));
	}

	@Test
	void aNewlyClaimedWorldMutationRequiresAConfirmedUnusableNaturalPath() {
		assertTrue(CrossedTerrainAccessGoal.normalPathAllowsClaimedWorldMutation(
				NormalPathProbeResult.UNUSABLE));
		assertFalse(CrossedTerrainAccessGoal.normalPathAllowsClaimedWorldMutation(
				NormalPathProbeResult.USABLE));
		assertFalse(CrossedTerrainAccessGoal.normalPathAllowsClaimedWorldMutation(
				NormalPathProbeResult.UNKNOWN));
		assertEquals(ClaimedPathDecision.MUTATE,
				CrossedTerrainAccessGoal.claimedPathDecision(NormalPathProbeResult.UNUSABLE));
		assertEquals(ClaimedPathDecision.RETIRE_PLAN,
				CrossedTerrainAccessGoal.claimedPathDecision(NormalPathProbeResult.USABLE));
		assertEquals(ClaimedPathDecision.WAIT,
				CrossedTerrainAccessGoal.claimedPathDecision(NormalPathProbeResult.UNKNOWN));
	}

	@Test
	void bridgePlacementAcceptsASafeSourceCellButBoundsCenteringFailure() {
		assertTrue(CrossedTerrainAccessGoal.isPlacementSourceCentered(0.0D, 0.25D));
		assertFalse(CrossedTerrainAccessGoal.isPlacementSourceCentered(0.0D, 0.2501D));
		assertFalse(CrossedTerrainAccessGoal.isPlacementSourceCentered(0.751D, 0.0D));
		assertFalse(CrossedTerrainAccessGoal.isPlacementSourceCentered(Double.NaN, 0.0D));
		assertFalse(CrossedTerrainAccessGoal.placementCenteringTimedOut(80, 80));
		assertTrue(CrossedTerrainAccessGoal.placementCenteringTimedOut(81, 80));
	}

	@Test
	void aContendedWorldMutationRetiresOnlyAfterAConfirmedNaturalPathAppears() {
		assertTrue(CrossedTerrainAccessGoal.contendedWorldActionHasNaturalPath(
				NormalPathProbeResult.USABLE));
		assertFalse(CrossedTerrainAccessGoal.contendedWorldActionHasNaturalPath(
				NormalPathProbeResult.UNUSABLE));
		assertFalse(CrossedTerrainAccessGoal.contendedWorldActionHasNaturalPath(
				NormalPathProbeResult.UNKNOWN));
	}

	@Test
	void sharedProbeBudgetEnforcesItsPerTickLimit() {
		SharedTickBudget budget = new SharedTickBudget(2);
		Object server = new Object();

		assertTrue(budget.tryAcquire(server, 40L));
		assertTrue(budget.tryAcquire(server, 40L));
		assertFalse(budget.tryAcquire(server, 40L));
		assertFalse(budget.tryAcquire(server, 40L));
	}

	@Test
	void aClaimedMutationKeepsABoundedProbeLaneWhenOrdinaryChecksAreSaturated() {
		SharedTickBudget ordinary = new SharedTickBudget(1);
		SharedTickBudget claimed = new SharedTickBudget(1);
		Object server = new Object();

		assertTrue(CrossedTerrainAccessGoal.tryAcquireNormalPathProbeSlot(
				ordinary, claimed, false, server, 40L));
		assertFalse(CrossedTerrainAccessGoal.tryAcquireNormalPathProbeSlot(
				ordinary, claimed, false, server, 40L));
		assertTrue(CrossedTerrainAccessGoal.tryAcquireNormalPathProbeSlot(
				ordinary, claimed, true, server, 40L));
		assertFalse(CrossedTerrainAccessGoal.tryAcquireNormalPathProbeSlot(
				ordinary, claimed, true, server, 40L));
	}

	@Test
	void sharedProbeBudgetRenewsForANewTickOrServerIdentity() {
		SharedTickBudget budget = new SharedTickBudget(1);
		Object firstServer = new Object();
		Object secondServer = new Object();

		assertTrue(budget.tryAcquire(firstServer, 40L));
		assertFalse(budget.tryAcquire(firstServer, 40L));
		assertTrue(budget.tryAcquire(firstServer, 41L));
		assertTrue(budget.tryAcquire(secondServer, 41L));
	}

	@Test
	void resettingSharedProbeBudgetRestoresItsAllowance() {
		SharedTickBudget budget = new SharedTickBudget(1);
		Object server = new Object();

		assertTrue(budget.tryAcquire(server, 40L));
		assertFalse(budget.tryAcquire(server, 40L));
		budget.reset();
		assertTrue(budget.tryAcquire(server, 40L));
	}

	@Test
	void sharedProbeBudgetRejectsInvalidConstructionAndNullOwners() {
		assertThrows(IllegalArgumentException.class, () -> new SharedTickBudget(0));
		SharedTickBudget budget = new SharedTickBudget(1);
		assertThrows(NullPointerException.class, () -> budget.tryAcquire(null, 40L));
	}

	@Test
	void unknownProbeResultRemainsUnknownDuringItsRetryWindow() {
		assertSame(
				NormalPathProbeResult.UNKNOWN,
				CrossedTerrainAccessGoal.cachedNormalPathResult(
						false,
						40L,
						42L,
						NormalPathProbeResult.UNKNOWN));
	}

	@Test
	void forcedAndExpiredProbesBypassTheCache() {
		assertNull(CrossedTerrainAccessGoal.cachedNormalPathResult(
				true,
				40L,
				42L,
				NormalPathProbeResult.USABLE));
		assertNull(CrossedTerrainAccessGoal.cachedNormalPathResult(
				false,
				42L,
				42L,
				NormalPathProbeResult.UNUSABLE));
	}

	@Test
	void endpointValidatedPartialPathDoesNotRequireLineOfSightFromTheCurrentPosition() {
		// CrossedNavigationHelper validates both melee range and the future attack
		// ray from the path endpoint. Current visibility must not veto a useful route
		// that naturally goes around a corner.
		assertTrue(CrossedTerrainAccessGoal.endpointValidatedPathIsUsable(true, false));
		assertFalse(CrossedTerrainAccessGoal.endpointValidatedPathIsUsable(false, false));
	}

	@Test
	void aFreshPathObjectCannotSelfValidateTheSameStalledImmediateRoute() {
		Path stalled = path(false,
				new BlockPos(0, 1, 0),
				new BlockPos(1, 1, 0),
				new BlockPos(2, 1, 0),
				new BlockPos(3, 1, 0));
		stalled.setCurrentNodeIndex(1);
		Path refreshedSameRoute = path(false,
				new BlockPos(0, 1, 0),
				new BlockPos(1, 1, 0),
				new BlockPos(2, 1, 0),
				new BlockPos(3, 1, 0));
		PathProgressSignature stalledSignature = CrossedTerrainAccessGoal.pathProgressSignature(stalled);

		assertTrue(CrossedTerrainAccessGoal.repeatsStalledPath(refreshedSameRoute, stalledSignature));
		assertFalse(CrossedTerrainAccessGoal.endpointValidatedPathIsUsable(
				true,
				CrossedTerrainAccessGoal.repeatsStalledPath(refreshedSameRoute, stalledSignature)));
	}

	@Test
	void aGenuinelyDifferentImmediateRouteDefersTerrainWork() {
		Path stalled = path(false,
				new BlockPos(0, 1, 0),
				new BlockPos(1, 1, 0),
				new BlockPos(2, 1, 0),
				new BlockPos(3, 1, 0));
		stalled.setCurrentNodeIndex(1);
		Path alternative = path(false,
				new BlockPos(0, 1, 0),
				new BlockPos(1, 1, 1),
				new BlockPos(2, 1, 1),
				new BlockPos(3, 1, 0));
		PathProgressSignature stalledSignature = CrossedTerrainAccessGoal.pathProgressSignature(stalled);

		assertFalse(CrossedTerrainAccessGoal.repeatsStalledPath(alternative, stalledSignature));
		assertTrue(CrossedTerrainAccessGoal.endpointValidatedPathIsUsable(
				true,
				CrossedTerrainAccessGoal.repeatsStalledPath(alternative, stalledSignature)));
	}

	@Test
	void objectiveNodeOrHorizontalMovementEachResetTheStallWindow() {
		assertTrue(CrossedTerrainAccessGoal.hasStallProgress(true, false, 0.0D));
		assertTrue(CrossedTerrainAccessGoal.hasStallProgress(false, true, 0.0D));
		assertTrue(CrossedTerrainAccessGoal.hasStallProgress(false, false, 0.16D));
		assertFalse(CrossedTerrainAccessGoal.hasStallProgress(false, false, 0.1599D));
		assertFalse(CrossedTerrainAccessGoal.hasStallProgress(false, false, Double.NaN));
	}

	@Test
	void stallPhysicalProgressRejectsBackwardAndLateralCollisionOscillation() {
		assertTrue(CrossedTerrainAccessGoal.hasUsefulStallPhysicalProgress(
				0.0D, 0.0D, 0.4D, 0.0D, 10.0D, 0.0D));
		assertFalse(CrossedTerrainAccessGoal.hasUsefulStallPhysicalProgress(
				0.0D, 0.0D, 0.0D, 0.4D, 10.0D, 0.0D));
		assertFalse(CrossedTerrainAccessGoal.hasUsefulStallPhysicalProgress(
				0.0D, 0.0D, -0.4D, 0.0D, 10.0D, 0.0D));
		assertFalse(CrossedTerrainAccessGoal.hasUsefulStallPhysicalProgress(
				0.0D, 0.0D, 0.1D, 0.0D, 10.0D, 0.0D));
		assertFalse(CrossedTerrainAccessGoal.hasUsefulStallPhysicalProgress(
				0.0D, 0.0D, Double.NaN, 0.0D, 10.0D, 0.0D));
	}

	@Test
	void saturationPreservesAnActiveVerifiedPlanButDefersANewPlan() {
		assertTrue(CrossedTerrainAccessGoal.normalPathAllowsTerrainWork(
				NormalPathProbeResult.UNKNOWN,
				true));
		assertFalse(CrossedTerrainAccessGoal.normalPathAllowsTerrainWork(
				NormalPathProbeResult.UNKNOWN,
				false));
	}

	@Test
	void onlyAUsableNaturalPathCompletesAnActiveTerrainPlan() {
		assertFalse(CrossedTerrainAccessGoal.normalPathAllowsTerrainWork(
				NormalPathProbeResult.USABLE,
				true));
		assertTrue(CrossedTerrainAccessGoal.normalPathAllowsTerrainWork(
				NormalPathProbeResult.UNUSABLE,
				true));
	}

	@Test
	void aNewTerrainPlanStartsOnlyAfterAConfirmedUnusableNaturalPath() {
		assertFalse(CrossedTerrainAccessGoal.normalPathAllowsTerrainWork(
				NormalPathProbeResult.USABLE,
				false));
		assertTrue(CrossedTerrainAccessGoal.normalPathAllowsTerrainWork(
				NormalPathProbeResult.UNUSABLE,
				false));
		assertFalse(CrossedTerrainAccessGoal.normalPathAllowsTerrainWork(
				NormalPathProbeResult.UNKNOWN,
				false));
	}

	private static GravityEnvelopeCell cell(
			boolean fallThrough,
			boolean fallingBlock,
			boolean solidCollision,
			boolean actorIntersects) {
		return new GravityEnvelopeCell(
				true,
				fallThrough,
				fallingBlock,
				true,
				true,
				true,
				true,
				true,
				solidCollision,
				actorIntersects);
	}

	// --- Navigation V2 Phase 1: vanilla-first ownership regressions ---------------------

	/**
	 * (1) A complete natural route or detour never triggers mining.
	 */
	@Test
	void aUsableNaturalRouteNeverAuthorisesTerrainWork() {
		assertFalse(CrossedTerrainAccessGoal.normalPathAllowsTerrainWork(
				NormalPathProbeResult.USABLE, false),
				"a usable ordinary route must block a new terrain plan");
		assertFalse(CrossedTerrainAccessGoal.normalPathAllowsTerrainWork(
				NormalPathProbeResult.USABLE, true),
				"a usable ordinary route must also retire an already verified terrain plan");
		assertEquals(
				ClaimedPathDecision.RETIRE_PLAN,
				CrossedTerrainAccessGoal.claimedPathDecision(NormalPathProbeResult.USABLE),
				"a usable ordinary route must retire even a claimed world action");
	}

	/**
	 * (2) Temporary null, partial, or stale paths do not trigger mining.
	 *
	 * <p>The first pair of assertions is the Phase 1 root cause in miniature. Vanilla
	 * {@code findPathToAny} short-circuits and hands back the live {@code currentPath}
	 * whenever it is unfinished and aimed at the same target cell, so the "forced recompute"
	 * at the stall gate used to receive the exact path already recorded as stalled. A path
	 * always repeats itself, so that answer could only ever be UNUSABLE, and mining was
	 * authorised by a probe that never ran.</p>
	 */
	@Test
	void aStalledRouteCanNeverCertifyItselfAsAFreshAlternative() {
		Path stalled = path(true, new BlockPos(0, 64, 0), new BlockPos(1, 64, 0), new BlockPos(2, 64, 0));
		PathProgressSignature signature = CrossedTerrainAccessGoal.pathProgressSignature(stalled);

		assertTrue(CrossedTerrainAccessGoal.repeatsStalledPath(stalled, signature),
				"the identical path object must be recognised as a repeat");
		assertFalse(CrossedTerrainAccessGoal.endpointValidatedPathIsUsable(true, true),
				"a repeated stalled route is not a usable alternative even when endpoint-valid");

		// A single failed probe, and a stall shorter than the obstruction window, is not
		// confirmation. This is what keeps a transient null or partial path from mining.
		assertFalse(CrossedTerrainAccessGoal.breachEscalationConfirmed(100L, 95L, 90L, 10, 32),
				"one failed probe five ticks ago must not authorise mining");
		assertFalse(CrossedTerrainAccessGoal.breachEscalationConfirmed(100L, -1L, 90L, 10, 32),
				"no failed probe at all must not authorise mining");
		assertFalse(CrossedTerrainAccessGoal.breachEscalationConfirmed(100L, -1L, -1L, 10, 32),
				"an unmeasured stall must not authorise mining");
	}

	/**
	 * (3) A retained future-BREAK plan retires when vanilla navigation becomes usable.
	 *
	 * <p>Ownership is earned by what a plan has already committed, not by what it intends.
	 * A plan whose remaining actions merely contain a BREAK has spent nothing, so it must
	 * yield the moment ordinary navigation can solve the objective.</p>
	 */
	@Test
	void anUncommittedFutureBreakDoesNotBuyMovementOwnership() {
		assertTrue(CrossedTerrainAccessGoal.shouldRetireStalledMove(
				true, false, NormalPathProbeResult.USABLE),
				"an uncommitted plan must hand movement back to vanilla navigation");
		assertFalse(CrossedTerrainAccessGoal.shouldRetireStalledMove(
				true, true, NormalPathProbeResult.USABLE),
				"a route that has already placed or broken a block keeps its executor");
		assertFalse(CrossedTerrainAccessGoal.shouldRetireStalledMove(
				false, false, NormalPathProbeResult.USABLE),
				"handoff still requires a measured stall");
		assertFalse(CrossedTerrainAccessGoal.shouldRetireStalledMove(
				true, false, NormalPathProbeResult.UNKNOWN),
				"a saturated probe budget is not proof that ordinary navigation works");
	}

	/**
	 * (4) Cancelling mining does not stop the newly usable normal path.
	 */
	@Test
	void retiringForANaturalPathPreservesThatPath() {
		assertTrue(CrossedTerrainAccessGoal.shouldPreserveNavigationOnStop(true),
				"conceding to ordinary navigation must not clear the route that justified it");
		assertFalse(CrossedTerrainAccessGoal.shouldPreserveNavigationOnStop(false),
				"every other stop still clears the terrain route");
	}

	/**
	 * (5) A genuinely sealed legal obstruction still gets the exact required breach.
	 */
	@Test
	void aSealedObstructionStillConfirmsItsBreach() {
		assertTrue(CrossedTerrainAccessGoal.breachEscalationConfirmed(110L, 100L, 100L, 10, 32),
				"a second failed probe ten ticks after the first confirms the breach");
		assertTrue(CrossedTerrainAccessGoal.breachEscalationConfirmed(132L, -1L, 100L, 10, 32),
				"thirty-two ticks of measured obstruction confirms the breach on its own");
		assertTrue(CrossedTerrainAccessGoal.breachEscalationConfirmed(200L, 100L, 100L, 10, 32),
				"confirmation does not expire while the obstruction persists");
	}

	/**
	 * (6) WATER_EXIT and construction ownership rules are unchanged.
	 *
	 * <p>Pinned here as regression coverage only. The shoreline hold still applies to a
	 * started WATER_EXIT and to nothing else, and the confirmation gate added for mining
	 * reaches no other action type.</p>
	 */
	@Test
	void waterExitAndConstructionOwnershipRulesAreUntouched() {
		assertTrue(CrossedTerrainAccessGoal.holdsPlanThroughCombatReadiness(
				ActionType.WATER_EXIT, true));
		assertFalse(CrossedTerrainAccessGoal.holdsPlanThroughCombatReadiness(
				ActionType.WATER_EXIT, false));
		for (ActionType type : ActionType.values()) {
			if (type != ActionType.WATER_EXIT) {
				assertFalse(CrossedTerrainAccessGoal.holdsPlanThroughCombatReadiness(type, true),
						type + " must not hold the plan through combat readiness");
			}
		}
		assertTrue(CrossedTerrainAccessGoal.shouldPreferVerifiedWaterExit(true, false));
		assertTrue(CrossedTerrainAccessGoal.shouldPreferVerifiedWaterExit(false, true));
		assertFalse(CrossedTerrainAccessGoal.shouldPreferVerifiedWaterExit(false, false));
	}

	/**
	 * (7) Cancellation stays safe. An UNKNOWN probe must never read as permission on any of
	 * the three decision surfaces, so a saturated probe budget cannot substitute for the
	 * target, loading, policy, fluid, and gravity checks that cancel uncommitted work.
	 */
	@Test
	void aSaturatedProbeBudgetIsNeverPermission() {
		assertEquals(
				ClaimedPathDecision.WAIT,
				CrossedTerrainAccessGoal.claimedPathDecision(NormalPathProbeResult.UNKNOWN));
		assertFalse(CrossedTerrainAccessGoal.normalPathAllowsClaimedWorldMutation(
				NormalPathProbeResult.UNKNOWN),
				"an unknown ordinary route must never authorise a claimed mutation");
		assertFalse(CrossedTerrainAccessGoal.normalPathAllowsTerrainWork(
				NormalPathProbeResult.UNKNOWN, false),
				"an unknown ordinary route must not authorise a brand new terrain plan");
		assertFalse(CrossedTerrainAccessGoal.contendedWorldActionHasNaturalPath(
				NormalPathProbeResult.UNKNOWN));
	}

	private static Path path(boolean reachesTarget, BlockPos... nodes) {
		List<PathNode> pathNodes = new ArrayList<>(nodes.length);
		for (BlockPos node : nodes) {
			pathNodes.add(new PathNode(node.getX(), node.getY(), node.getZ()));
		}
		return new Path(pathNodes, nodes[nodes.length - 1], reachesTarget);
	}
}
