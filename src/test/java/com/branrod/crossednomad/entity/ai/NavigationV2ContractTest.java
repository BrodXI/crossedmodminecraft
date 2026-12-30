package com.branrod.crossednomad.entity.ai;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.branrod.crossednomad.entity.ai.CrossedTerrainActionExecutor.ActionInvalidation;
import com.branrod.crossednomad.entity.ai.CrossedTerrainActionExecutor.GravityEnvelopeAssessment;
import com.branrod.crossednomad.entity.ai.CrossedTerrainActionExecutor.GravityEnvelopeCell;
import com.branrod.crossednomad.entity.ai.CrossedTerrainActionExecutor.GravitySettlementDecision;
import com.branrod.crossednomad.entity.ai.CrossedTerrainActionExecutor.GravitySettlementObservation;
import com.branrod.crossednomad.entity.ai.CrossedTerrainActionExecutor.GravitySettlementState;
import com.branrod.crossednomad.entity.ai.CrossedTerrainActionExecutor.GravitySettlementUpdate;
import com.branrod.crossednomad.entity.ai.CrossedTerrainActionExecutor.WaterExitDestination;
import com.branrod.crossednomad.entity.ai.CrossedTerrainActionExecutor.WaterExitProgressDecision;
import com.branrod.crossednomad.entity.ai.CrossedTerrainActionExecutor.WaterExitSteeringPhase;
import com.branrod.crossednomad.util.CrossedTerrainGeometry;

import net.minecraft.util.math.BlockPos;

/** Focused unit contracts that survived the Navigation V2 cutover. */
final class NavigationV2ContractTest {
	@Test
	void completedPlacementCenteringDoesNotOscillateOnSubBlockDrift() {
		assertTrue(CrossedTerrainActionExecutor.shouldContinuePlacementCentering(false, 0.0D, 0.2501D));
		assertFalse(CrossedTerrainActionExecutor.shouldContinuePlacementCentering(false, 0.0D, 0.2499D));
		assertFalse(CrossedTerrainActionExecutor.shouldContinuePlacementCentering(true, 0.0D, 0.40D));
	}

	@Test
	void waterExitClassifiesStaticShoreBeforeDynamicOccupancy() {
		assertEquals(WaterExitDestination.DRY_SHORE,
				CrossedTerrainActionExecutor.classifyWaterExitDestination(true, false));
		assertEquals(WaterExitDestination.WATER_WAYPOINT,
				CrossedTerrainActionExecutor.classifyWaterExitDestination(false, true));
		assertEquals(WaterExitDestination.INVALID,
				CrossedTerrainActionExecutor.classifyWaterExitDestination(false, false));
		assertEquals(WaterExitDestination.DRY_SHORE,
				CrossedTerrainActionExecutor.classifyWaterExitDestination(true, true));
	}

	@Test
	void waterExitTimeoutAndNoProgressAreStrictlyBounded() {
		assertEquals(WaterExitProgressDecision.CONTINUE,
				CrossedTerrainActionExecutor.waterExitProgressDecision(140L, 200L, 100L));
		assertEquals(WaterExitProgressDecision.NO_PROGRESS,
				CrossedTerrainActionExecutor.waterExitProgressDecision(141L, 200L, 100L));
		assertEquals(WaterExitProgressDecision.ACTION_TIMEOUT,
				CrossedTerrainActionExecutor.waterExitProgressDecision(201L, 200L, 190L));
	}

	@Test
	void raisedAndLoweredBanksUseTheSameSegmentOrderAsTheProvenSweep() {
		assertEquals(WaterExitSteeringPhase.DIRECT,
				CrossedTerrainActionExecutor.waterExitSteeringPhase(false, 10.0D, 10.0D, 11.125D, false));
		assertEquals(WaterExitSteeringPhase.ASCEND_AT_SOURCE,
				CrossedTerrainActionExecutor.waterExitSteeringPhase(true, 10.0D, 11.0D, 10.2D, false));
		assertEquals(WaterExitSteeringPhase.CROSS_AFTER_ASCENT,
				CrossedTerrainActionExecutor.waterExitSteeringPhase(true, 10.0D, 11.0D, 11.02D, false));
		assertEquals(WaterExitSteeringPhase.CROSS_BEFORE_DESCENT,
				CrossedTerrainActionExecutor.waterExitSteeringPhase(true, 11.0D, 10.0D, 11.0D, false));
		assertEquals(WaterExitSteeringPhase.DESCEND_AT_DESTINATION,
				CrossedTerrainActionExecutor.waterExitSteeringPhase(true, 11.0D, 10.0D, 11.0D, true));
		assertEquals(WaterExitSteeringPhase.ASCEND_AT_SOURCE,
				CrossedTerrainActionExecutor.waterExitSteeringPhase(false, 10.0D, 11.0D, 10.0D, false));
		assertEquals(0.08D, CrossedTerrainActionExecutor.waterExitVerticalVelocity(
				WaterExitSteeringPhase.ASCEND_AT_SOURCE, -0.2D));
		assertEquals(0.025D, CrossedTerrainActionExecutor.waterExitVerticalVelocity(
				WaterExitSteeringPhase.CROSS_AFTER_ASCENT, -0.2D));
		assertEquals(-0.2D, CrossedTerrainActionExecutor.waterExitVerticalVelocity(
				WaterExitSteeringPhase.DIRECT, -0.2D));
	}

	@Test
	void waterExitCorridorRejectsCurrentOrCrowdDisplacement() {
		BlockPos source = new BlockPos(0, 10, 0);
		BlockPos raisedBank = new BlockPos(1, 11, 0);
		assertTrue(CrossedTerrainActionExecutor.isWithinWaterExitCorridor(
				source, raisedBank, WaterExitSteeringPhase.ASCEND_AT_SOURCE, 11.0D, 0.5D, 10.6D, 0.5D));
		assertFalse(CrossedTerrainActionExecutor.isWithinWaterExitCorridor(
				source, raisedBank, WaterExitSteeringPhase.ASCEND_AT_SOURCE, 11.0D, 0.5D, 10.6D, 2.0D));
		assertTrue(CrossedTerrainActionExecutor.isWithinWaterExitCorridor(
				source, raisedBank, WaterExitSteeringPhase.CROSS_AFTER_ASCENT, 11.0D, 1.0D, 11.05D, 0.5D));
		assertFalse(CrossedTerrainActionExecutor.isWithinWaterExitCorridor(
				source, raisedBank, WaterExitSteeringPhase.CROSS_AFTER_ASCENT, 11.0D, 1.0D, 10.7D, 0.5D));

		BlockPos surfaceWater = new BlockPos(1, 10, 0);
		assertTrue(CrossedTerrainActionExecutor.isWithinWaterExitCorridor(
				source, surfaceWater, WaterExitSteeringPhase.DIRECT, 10.25D, 1.0D, 11.125D, 0.5D));
		assertFalse(CrossedTerrainActionExecutor.isWithinWaterExitCorridor(
				source, surfaceWater, WaterExitSteeringPhase.DIRECT, 10.25D, 1.0D, 11.61D, 0.5D));
	}

	@Test
	void surfaceBuoyancyStillOccupiesThePlannedWaterCell() {
		assertTrue(CrossedTerrainActionExecutor.isWithinWaterWaypointHeight(10, 10, 10.4D));
		assertTrue(CrossedTerrainActionExecutor.isWithinWaterWaypointHeight(10, 11, 11.125D));
		assertFalse(CrossedTerrainActionExecutor.isWithinWaterWaypointHeight(10, 12, 12.0D));
		assertFalse(CrossedTerrainActionExecutor.isWithinWaterWaypointHeight(10, 11, 11.36D));
		assertFalse(CrossedTerrainActionExecutor.isWaterWaypointReached(10, 11, 11.125D, 0.234D));
		assertTrue(CrossedTerrainActionExecutor.isWaterWaypointReached(10, 11, 11.125D, 0.159D));
	}

	@Test
	void fullBlockShoreRequiresFeetInTheDestinationCellButPartialSupportUsesPhysicalHeight() {
		assertFalse(CrossedTerrainActionExecutor.waterShoreVerticallyReached(11, 11.0D, 10, 10.85D));
		assertTrue(CrossedTerrainActionExecutor.waterShoreVerticallyReached(11, 11.0D, 11, 11.02D));
		assertTrue(CrossedTerrainActionExecutor.waterShoreVerticallyReached(11, 10.5D, 10, 10.5D));
		assertFalse(CrossedTerrainActionExecutor.waterShoreVerticallyReached(11, 10.5D, 10, 10.75D));
	}

	@Test
	void dryBankRadiusMustNotCompleteOverTheWaterSource() {
		// Actual stalled slot 0: vertically level, inside the arrival radius,
		// but the actor's center still floors to the last water column.
		BlockPos shore = new BlockPos(14, 6, 8);
		BlockPos feet = BlockPos.ofFloored(13.994443498873693D, 6.0D, 8.536386364600475D);
		double dx = 13.994443498873693D - 14.5D;
		double dz = 8.536386364600475D - 8.5D;
		double distanceSquared = dx * dx + dz * dz;
		assertTrue(CrossedTerrainActionExecutor.waterShoreVerticallyReached(6, 6.0D, 6, 6.0D));
		assertTrue(distanceSquared <= 0.36D);
		assertFalse(CrossedTerrainActionExecutor.isDryShoreArrival(distanceSquared, feet, shore, true));
		assertFalse(CrossedTerrainActionExecutor.isDryShoreArrival(0.26D, shore.north(), shore, true));
	}

	@Test
	void certifiedWaterloggedSupportInTheShoreColumnKeepsArrival() {
		// A stable waterlogged top or bottom slab still reports water at the feet.
		// The caller has independently certified the stand and its vertical height.
		BlockPos shore = new BlockPos(14, 6, 8);
		assertTrue(CrossedTerrainActionExecutor.waterShoreVerticallyReached(6, 6.0D, 6, 6.0D));
		assertTrue(CrossedTerrainActionExecutor.isDryShoreArrival(0.0D, shore, shore, true));
		assertTrue(CrossedTerrainActionExecutor.waterShoreVerticallyReached(6, 5.5D, 5, 5.5D));
		assertTrue(CrossedTerrainActionExecutor.isDryShoreArrival(0.0D, shore.down(), shore, true));
	}

	@Test
	void settledDryBankKeepsItsOriginalArrivalRadius() {
		BlockPos shore = new BlockPos(14, 6, 8);
		assertTrue(CrossedTerrainActionExecutor.isDryShoreArrival(0.0D, shore, shore, false));
		assertTrue(CrossedTerrainActionExecutor.isDryShoreArrival(0.36D, shore.west(), shore, false));
		assertFalse(CrossedTerrainActionExecutor.isDryShoreArrival(Math.nextUp(0.36D), shore.west(), shore, false));
	}

	@Test
	void initializedActionDeadlinePausesWithoutExtendingPastContention() {
		assertEquals(106L, CrossedTerrainActionExecutor.actionExpiryAfterObstaclePause(105L, 105L, 145L));
		assertEquals(111L, CrossedTerrainActionExecutor.actionExpiryAfterObstaclePause(100L, 110L, 145L));
		assertEquals(145L, CrossedTerrainActionExecutor.actionExpiryAfterObstaclePause(144L, 144L, 145L));
		assertEquals(145L, CrossedTerrainActionExecutor.actionExpiryAfterObstaclePause(145L, 145L, 145L));
		assertEquals(200L, CrossedTerrainActionExecutor.actionExpiryAfterObstaclePause(200L, 120L, 145L));
		assertEquals(105L, CrossedTerrainActionExecutor.actionExpiryAfterObstaclePause(105L, 146L, 145L));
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
		assertEquals(GravityEnvelopeAssessment.SAFE,
				CrossedTerrainActionExecutor.assessGravityEnvelope(column, 3, 32));
		assertEquals(GravityEnvelopeAssessment.UNBOUNDED,
				CrossedTerrainActionExecutor.assessGravityEnvelope(column, 3, 6));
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
				CrossedTerrainActionExecutor.assessGravityEnvelope(column, 3, 32));
		column.set(4, new GravityEnvelopeCell(true, false, true, true, true, true, false, true, true, false));
		assertEquals(GravityEnvelopeAssessment.UNSAFE,
				CrossedTerrainActionExecutor.assessGravityEnvelope(column, 3, 32));
	}

	@Test
	void protectedReplaceableFallDestinationIsNeverOverwrittenIndirectly() {
		List<GravityEnvelopeCell> column = new ArrayList<>(List.of(
				new GravityEnvelopeCell(true, false, false, true, true, true, false, true, true, false),
				cell(true, false, false, false),
				cell(false, false, true, false),
				cell(false, true, true, false),
				cell(true, false, false, false)));
		column.set(1, new GravityEnvelopeCell(true, true, false, true, true, true, false, true, false, false));
		assertEquals(GravityEnvelopeAssessment.UNSAFE,
				CrossedTerrainActionExecutor.assessGravityEnvelope(column, 2, 32));
	}

	@Test
	void gravityEnvelopeRejectsFluidOrUnsafeIndirectFallingCells() {
		List<GravityEnvelopeCell> column = new ArrayList<>(List.of(
				cell(false, false, true, false),
				cell(true, false, false, false),
				cell(false, false, true, false),
				cell(false, true, true, false),
				cell(true, false, false, false)));
		column.set(1, new GravityEnvelopeCell(true, true, false, true, false, true, true, true, false, false));
		assertEquals(GravityEnvelopeAssessment.UNSAFE,
				CrossedTerrainActionExecutor.assessGravityEnvelope(column, 2, 32));
		column.set(1, cell(true, false, false, false));
		column.set(3, new GravityEnvelopeCell(true, false, true, true, false, true, true, true, true, false));
		assertEquals(GravityEnvelopeAssessment.UNSAFE,
				CrossedTerrainActionExecutor.assessGravityEnvelope(column, 2, 32));
	}

	@Test
	void repeatedIdenticalGravityRejectionsBecomeBoundedWhileChangesResetTheCount() {
		assertEquals(1, CrossedTerrainActionExecutor.nextRepeatedGravityRejectionCount(false, true, 2, 3));
		assertEquals(1, CrossedTerrainActionExecutor.nextRepeatedGravityRejectionCount(true, false, 2, 3));
		assertEquals(2, CrossedTerrainActionExecutor.nextRepeatedGravityRejectionCount(true, true, 1, 3));
		assertEquals(3, CrossedTerrainActionExecutor.nextRepeatedGravityRejectionCount(true, true, 3, 3));
		assertThrows(IllegalArgumentException.class,
				() -> CrossedTerrainActionExecutor.nextRepeatedGravityRejectionCount(true, true, 1, 0));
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
				CrossedTerrainActionExecutor.assessGravityEnvelope(safe, 2, 32));
		safe.set(1, new GravityEnvelopeCell(false, true, false, true, true, true, true, true, false, false));
		assertEquals(GravityEnvelopeAssessment.UNLOADED,
				CrossedTerrainActionExecutor.assessGravityEnvelope(safe, 2, 32));
		safe.set(1, new GravityEnvelopeCell(true, true, false, false, true, true, true, true, false, false));
		assertEquals(GravityEnvelopeAssessment.UNSAFE,
				CrossedTerrainActionExecutor.assessGravityEnvelope(safe, 2, 32));
		safe.set(1, new GravityEnvelopeCell(true, true, false, true, true, false, true, true, false, false));
		assertEquals(GravityEnvelopeAssessment.UNSAFE,
				CrossedTerrainActionExecutor.assessGravityEnvelope(safe, 2, 32));
		safe.set(1, cell(true, false, false, false));
		safe.set(2, new GravityEnvelopeCell(true, false, false, true, true, true, false, true, true, false));
		assertEquals(GravityEnvelopeAssessment.UNSAFE,
				CrossedTerrainActionExecutor.assessGravityEnvelope(safe, 2, 32));
		safe.set(2, cell(false, false, true, false));
		safe.set(1, new GravityEnvelopeCell(true, true, false, true, true, true, true, false, false, false));
		assertEquals(GravityEnvelopeAssessment.UNSAFE,
				CrossedTerrainActionExecutor.assessGravityEnvelope(safe, 2, 32));
		safe.set(1, cell(true, false, false, false));
		safe.set(0, cell(true, false, false, false));
		assertEquals(GravityEnvelopeAssessment.UNSAFE,
				CrossedTerrainActionExecutor.assessGravityEnvelope(safe, 2, 32));
	}

	@Test
	void gravitySettlementNeedsThreeUnchangedClearConfirmations() {
		GravitySettlementState state = null;
		for (int confirmation = 0; confirmation < 2; confirmation++) {
			GravitySettlementUpdate update = CrossedTerrainActionExecutor.advanceGravitySettlement(
					state, GravitySettlementObservation.STABLE_CANDIDATE, 99L, false, 3);
			assertEquals(GravitySettlementDecision.WAIT, update.decision());
			state = update.state();
		}
		GravitySettlementUpdate settled = CrossedTerrainActionExecutor.advanceGravitySettlement(
				state, GravitySettlementObservation.STABLE_CANDIDATE, 99L, false, 3);
		assertEquals(GravitySettlementDecision.SETTLED, settled.decision());
	}

	@Test
	void fallingActivityAndSignatureChangesResetSettlementStability() {
		GravitySettlementState stableTwice = new GravitySettlementState(12L, 2);
		GravitySettlementUpdate active = CrossedTerrainActionExecutor.advanceGravitySettlement(
				stableTwice, GravitySettlementObservation.ACTIVE, 12L, false, 3);
		assertEquals(GravitySettlementDecision.WAIT, active.decision());
		assertEquals(0, active.state().unchangedTicks());
		GravitySettlementUpdate changed = CrossedTerrainActionExecutor.advanceGravitySettlement(
				stableTwice, GravitySettlementObservation.STABLE_CANDIDATE, 13L, false, 3);
		assertEquals(GravitySettlementDecision.WAIT, changed.decision());
		assertEquals(1, changed.state().unchangedTicks());
	}

	@Test
	void gravitySettlementUnloadUnsafeAndTimeoutAbortWithoutLearning() {
		GravitySettlementState state = new GravitySettlementState(1L, 1);
		assertEquals(GravitySettlementDecision.ABORT_UNLOADED,
				CrossedTerrainActionExecutor.advanceGravitySettlement(
						state, GravitySettlementObservation.UNLOADED, 1L, false, 3).decision());
		assertEquals(GravitySettlementDecision.ABORT_UNSAFE,
				CrossedTerrainActionExecutor.advanceGravitySettlement(
						state, GravitySettlementObservation.UNSAFE, 1L, false, 3).decision());
		assertEquals(GravitySettlementDecision.ABORT_TIMEOUT,
				CrossedTerrainActionExecutor.advanceGravitySettlement(
						state, GravitySettlementObservation.STABLE_CANDIDATE, 1L, true, 3).decision());
	}

	@Test
	void pillarShoveIsTransientUntilTheLandingPhase() {
		assertFalse(CrossedTerrainActionExecutor.pillarSourceDisplaced(false, 0.64D));
		assertTrue(CrossedTerrainActionExecutor.pillarSourceDisplaced(false, 0.6401D));
		assertFalse(CrossedTerrainActionExecutor.pillarSourceDisplaced(true, 4.0D));
		assertFalse(CrossedTerrainActionExecutor.pillarVerticalSourceDisplaced(false, 11.75D, 10));
		assertTrue(CrossedTerrainActionExecutor.pillarVerticalSourceDisplaced(false, 11.7501D, 10));
		assertTrue(CrossedTerrainActionExecutor.pillarVerticalSourceDisplaced(false, 9.7499D, 10));
		assertFalse(CrossedTerrainActionExecutor.pillarVerticalSourceDisplaced(true, 40.0D, 10));
	}

	@Test
	void buildBudgetWaitIsRetainedOnlyOnStableDryGroundWithARenewableBudget() {
		assertTrue(CrossedTerrainActionExecutor.canRetainConstructionPlanForBudget(true, false, 4));
		assertFalse(CrossedTerrainActionExecutor.canRetainConstructionPlanForBudget(false, false, 4));
		assertFalse(CrossedTerrainActionExecutor.canRetainConstructionPlanForBudget(true, true, 4));
		assertFalse(CrossedTerrainActionExecutor.canRetainConstructionPlanForBudget(true, false, 0));
	}

	@Test
	void plannerAndExecutorShareTheSameTerrainActionSourceTolerance() {
		BlockPos source = new BlockPos(4, 10, 7);
		assertTrue(CrossedTerrainGeometry.isWithinActionSourceTolerance(4.5D, 10.0D, 7.5D, source, 10.0D));
		assertTrue(CrossedTerrainGeometry.isWithinActionSourceTolerance(5.26D, 10.0D, 7.5D, source, 10.0D));
		assertTrue(CrossedTerrainGeometry.isWithinActionSourceTolerance(5.3D, 10.75D, 7.5D, source, 10.0D));
		assertFalse(CrossedTerrainGeometry.isWithinActionSourceTolerance(5.3001D, 10.0D, 7.5D, source, 10.0D));
		assertFalse(CrossedTerrainGeometry.isWithinActionSourceTolerance(4.5D, 10.7501D, 7.5D, source, 10.0D));
	}

	@Test
	void aliveFallingBlocksRemainHardObstaclesEvenThoughTheyAreNotCollidable() {
		assertTrue(CrossedTerrainGeometry.isHardTransientTerrainObstacle(false, true, true));
		assertTrue(CrossedTerrainGeometry.isHardTransientTerrainObstacle(true, false, false));
		assertFalse(CrossedTerrainGeometry.isHardTransientTerrainObstacle(false, true, false));
		assertFalse(CrossedTerrainGeometry.isHardTransientTerrainObstacle(false, false, true));
	}

	@Test
	void worldMutationClaimsWaitForSerializedExactWork() {
		assertEquals(45, CrossedTerrainActionExecutor.claimWaitTicks(false));
		assertEquals(400, CrossedTerrainActionExecutor.claimWaitTicks(true));
		assertEquals(440L, CrossedTerrainActionExecutor.planExpiryForClaimWait(240L, 400L));
		assertEquals(900L, CrossedTerrainActionExecutor.planExpiryForClaimWait(900L, 400L));
	}

	@Test
	void committedClaimsUseExactOwnershipUntilTheirScheduledRefreshTick() {
		assertFalse(CrossedTerrainActionExecutor.committedClaimRefreshDue(119L, 120L));
		assertTrue(CrossedTerrainActionExecutor.committedClaimRefreshDue(120L, 120L));
		assertTrue(CrossedTerrainActionExecutor.committedClaimRefreshDue(121L, 120L));
	}

	@Test
	void overallPlanExpiryLearnsOnlyAnActionThatActuallyInitialized() {
		assertTrue(CrossedTerrainActionExecutor.planExpiryShouldLearnAction(4, 4));
		assertFalse(CrossedTerrainActionExecutor.planExpiryShouldLearnAction(-1, 4));
		assertFalse(CrossedTerrainActionExecutor.planExpiryShouldLearnAction(3, 4));
	}

	@Test
	void bridgePlacementAcceptsASafeSourceCellButBoundsCenteringFailure() {
		assertTrue(CrossedTerrainActionExecutor.isPlacementSourceCentered(0.0D, 0.25D));
		assertFalse(CrossedTerrainActionExecutor.isPlacementSourceCentered(0.0D, 0.2501D));
		assertFalse(CrossedTerrainActionExecutor.isPlacementSourceCentered(0.751D, 0.0D));
		assertFalse(CrossedTerrainActionExecutor.isPlacementSourceCentered(Double.NaN, 0.0D));
		assertFalse(CrossedTerrainActionExecutor.placementCenteringTimedOut(80, 80));
		assertTrue(CrossedTerrainActionExecutor.placementCenteringTimedOut(81, 80));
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

	/** Every tick the crossing gives a new lift; it must hold a height and not add up. */
	@Test
	void crossingAShoreStaysCloseAboveIt() {
		for (double start : new double[] {0.02D, 0.1D, 0.3D}) {
			double above = start;
			double velocity = 0.0D;
			for (int tick = 0; tick < 40; tick++) {
				above += CrossedTerrainActionExecutor.shoreCrossingVelocity(above, velocity, tick >= 20);
				velocity = -0.0784D;
				assertTrue(above > 0.015D && above <= 0.301D, "height " + above + " after " + tick);
				// Within 0.2 it counts as landed, which on the very edge left it standing there.
				if (tick == 19) { assertTrue(above > 0.2D, "crosses at " + above); }
			}
			assertTrue(above < 0.2D, "lands from " + above);
		}
	}
}
