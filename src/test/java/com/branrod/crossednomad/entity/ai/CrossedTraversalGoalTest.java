package com.branrod.crossednomad.entity.ai;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.branrod.crossednomad.entity.ai.CrossedTerrainPlanner.ActionType;
import com.branrod.crossednomad.entity.ai.CrossedTerrainPlanner.TerrainAction;
import com.branrod.crossednomad.entity.ai.CrossedTerrainPlanner.TerrainPlan;
import com.branrod.crossednomad.util.CrossedBlockBreakHelper.BreakTier;

import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;

final class CrossedTraversalGoalTest {
	@Test
	void blockedRunUpImmediateTakeoffValidatesFromActorsActualPosition() {
		PlayerParkourTrail.Link link = new PlayerParkourTrail.Link(
				new BlockPos(0, 10, 0), new BlockPos(-2, 10, 0), 100L, 100L, 2.7D * 2.7D, 0);
		Vec3d actor = new Vec3d(1.2D, 10.0D, 0.5D);

		assertEquals(actor, CrossedTraversalGoal.parkourValidationOrigin(link, true, false, actor),
				"FIRST WRONG TRANSITION: when a blocked run-up falls back to immediate TAKEOFF, physical validation must use the actor's real off-center pose rather than the unreachable takeoff edge");
	}

	@Test
	void waterExitPrefixKeepsEveryWaterWaypointAndStopsBeforeDryTerrainWork() {
		BlockPos start = new BlockPos(0, 4, 0);
		TerrainAction first = water(start, start.up());
		TerrainAction second = water(first.standPos(), first.standPos().east());
		TerrainAction bridge = new TerrainAction(
				ActionType.PLACE_BRIDGE,
				second.standPos().east().down(),
				second.standPos(),
				second.standPos().east(),
				BreakTier.NONE);
		TerrainPlan combined = new TerrainPlan(
				start,
				bridge.standPos(),
				bridge.standPos(),
				List.of(first, second, bridge),
				3.0D,
				8,
				1,
				0,
				true);

		TerrainPlan prefix = CrossedTraversalGoal.waterExitPrefix(combined);
		assertEquals(List.of(first, second), prefix.actions());
		assertEquals(second.standPos(), prefix.endpoint());
		assertFalse(prefix.reachesGoal(), "dry continuation must be replanned after shore arrival");
		assertNull(CrossedTraversalGoal.waterExitPrefix(new TerrainPlan(
				start, bridge.standPos(), bridge.standPos(), List.of(bridge), 1.0D, 1, 1, 0, true)));
	}

	@Test
	void waterOnlyGoalKeepsItsReachedResult() {
		BlockPos start = new BlockPos(0, 4, 0);
		TerrainAction first = water(start, start.up());
		TerrainAction shore = water(first.standPos(), first.standPos().east());
		TerrainPlan waterOnly = new TerrainPlan(
				start, shore.standPos(), shore.standPos(), List.of(first, shore), 2.0D, 4, 0, 0, true);

		TerrainPlan prefix = CrossedTraversalGoal.waterExitPrefix(waterOnly);
		assertEquals(List.of(first, shore), prefix.actions());
		assertTrue(prefix.reachesGoal());
	}

	@Test
	void arrivalDrivenCandidateChargesItsSingleFreshSearch() {
		assertEquals(1, CrossedTraversalGoal.freshProbeAdmissionCost(false, true, true, false));
	}

	@Test
	void nonArrivalStructureSearchRetainsRawAndCandidateAdmissionCost() {
		assertEquals(2, CrossedTraversalGoal.freshProbeAdmissionCost(false, true, false, false));
		assertEquals(1, CrossedTraversalGoal.freshProbeAdmissionCost(false, true, false, true));
		assertEquals(2, CrossedTraversalGoal.freshProbeAdmissionCost(true, false, false, false));
	}

	@Test
	void plannedRouteReservationUsesExecutorStandSemantics() {
		BlockPos source = new BlockPos(2, 4, 6);
		BlockPos block = source.east();
		BlockPos stand = source.east().up();

		assertEquals(source, CrossedTraversalGoal.reservationStand(action(ActionType.BREAK, block, source, stand)));
		assertEquals(source, CrossedTraversalGoal.reservationStand(action(ActionType.OPEN, block, source, stand)));
		assertEquals(stand, CrossedTraversalGoal.reservationStand(action(ActionType.OPEN_AND_DROP, block, source, stand)));
		assertEquals(stand, CrossedTraversalGoal.reservationStand(action(ActionType.PLACE_BRIDGE, block, source, stand)));
		assertEquals(stand, CrossedTraversalGoal.reservationStand(action(ActionType.PLACE_STEP, block, source, stand)));
		assertEquals(stand, CrossedTraversalGoal.reservationStand(action(ActionType.PILLAR_UP, block, source, stand)));
	}

	@Test
	void arbitraryPendingActionDoesNotGrantTerrainAccessPrivilege() {
		assertFalse(CrossedTraversalGoal.terrainAccessPrivilege(true, false, false));
		assertTrue(CrossedTraversalGoal.terrainAccessPrivilege(true, true, false));
		assertTrue(CrossedTraversalGoal.terrainAccessPrivilege(true, false, true));
		assertFalse(CrossedTraversalGoal.terrainAccessPrivilege(false, true, true));
	}

	@Test
	void sharedRouteConflictPreemptsOnlyUsefulPartialFreshHandoff() {
		assertTrue(CrossedTraversalGoal.sharedRoutePreemptsUsefulPartial(false, true, true),
				"an incomplete useful partial must yield before entering another route");
		assertFalse(CrossedTraversalGoal.sharedRoutePreemptsUsefulPartial(true, true, true),
				"a complete vanilla route remains authoritative even across a shared-route lease");
		assertFalse(CrossedTraversalGoal.sharedRoutePreemptsUsefulPartial(false, false, true),
				"a genuinely failed probe keeps the later shared-route decision after guidance reuse");
		assertFalse(CrossedTraversalGoal.sharedRoutePreemptsUsefulPartial(false, true, false));
	}

	@Test
	void terminalPartialBrakesOnlyCautiousUnsupportedHorizontalDrift() {
		assertTrue(CrossedTraversalGoal.shouldBrakeTerminalPartialEdge(
				true, true, true, false, false, true, false, 0.04D),
				"a finished, owned Hunter partial must not coast beyond its supported last node");
		assertFalse(CrossedTraversalGoal.shouldBrakeTerminalPartialEdge(
				false, true, true, false, false, true, false, 0.04D),
				"another goal's movement must remain untouched");
		assertFalse(CrossedTraversalGoal.shouldBrakeTerminalPartialEdge(
				true, false, true, false, false, true, false, 0.04D),
				"ordinary vanilla traversal must retain MOVE ownership before its last partial node");
		assertFalse(CrossedTraversalGoal.shouldBrakeTerminalPartialEdge(
				true, true, true, true, false, true, false, 0.04D),
				"reckless tiers retain their intentional fall behavior");
		assertFalse(CrossedTraversalGoal.shouldBrakeTerminalPartialEdge(
				true, true, true, false, true, true, false, 0.04D),
				"exact construction must retain its committed movement");
		assertFalse(CrossedTraversalGoal.shouldBrakeTerminalPartialEdge(
				true, true, true, false, false, true, true, 0.04D),
				"supported and safely descending exits retain their natural movement");
		assertFalse(CrossedTraversalGoal.shouldBrakeTerminalPartialEdge(
				true, true, false, false, false, true, false, 0.04D),
				"an already-airborne actor must not be artificially suspended");
	}

	@Test
	void terminalEdgeHoldSurvivesVanillaClearingPartialButNotACompleteRouteOrNewTask() {
		assertTrue(CrossedTraversalGoal.shouldRetainTerminalEdgeHold(
				true, true, true, true, true, true, true, true, true),
				"owned partial evidence must survive a null/finished vanilla path while its ledge is unsupported");
		assertFalse(CrossedTraversalGoal.shouldRetainTerminalEdgeHold(
				false, true, true, true, true, true, true, true, true),
				"changing the objective retires the hold");
		assertFalse(CrossedTraversalGoal.shouldRetainTerminalEdgeHold(
				true, true, true, false, true, true, true, true, true),
				"an exact terrain action must own its movement");
		assertFalse(CrossedTraversalGoal.shouldRetainTerminalEdgeHold(
				true, true, true, true, true, false, true, true, true),
				"a new vanilla travel path immediately restores ordinary movement");
		assertFalse(CrossedTraversalGoal.shouldRetainTerminalEdgeHold(
				true, true, true, true, true, true, true, false, true),
				"committing the bridge support restores natural passage");
		assertFalse(CrossedTraversalGoal.shouldRetainTerminalEdgeHold(
				true, true, true, true, false, true, true, true, true),
				"the hold cannot follow an actor away from its proven terminal ledge");
		assertFalse(CrossedTraversalGoal.shouldRetainTerminalEdgeHold(
				true, true, false, true, true, true, true, true, true),
				"reckless actors retain their intentional fall behavior");
		assertFalse(CrossedTraversalGoal.shouldRetainTerminalEdgeHold(
				true, true, true, true, true, true, true, true, false),
				"the hold cannot outlive its finite deadline without timely fresh evidence");
	}

	@Test
	void terminalEdgeSupportUsesRealOverlappingCollisionTopNotFlooredActorCenter() {
		BlockPos floor = new BlockPos(5, 8, 3);
		Box fullBlock = new Box(0.0D, 0.0D, 0.0D, 1.0D, 1.0D, 1.0D);
		assertTrue(CrossedTraversalGoal.hasFootprintOverlapWithSupport(
				new Box(5.75D, 9.0D, 3.2D, 6.35D, 10.8D, 3.8D), floor, fullBlock),
				"center may be in x6 AIR while the actual bounding box still rests on x5");
		assertFalse(CrossedTraversalGoal.hasFootprintOverlapWithSupport(
				new Box(6.01D, 9.0D, 3.2D, 6.61D, 10.8D, 3.8D), floor, fullBlock),
				"once the entire footprint passes the ledge, do not simulate support or hover");
		assertFalse(CrossedTraversalGoal.hasFootprintOverlapWithSupport(
				new Box(5.75D, 8.75D, 3.2D, 6.35D, 10.55D, 3.8D), floor, fullBlock),
				"horizontal overlap alone does not prove the actor stands on that top face");
	}

	@Test
	void terminalHoldCannotRearmOnSameFinishedPartialRequestEveryTick() {
		assertTrue(CrossedTraversalGoal.shouldStartTerminalEdgeHold(true, true, true, true));
		assertFalse(CrossedTraversalGoal.shouldStartTerminalEdgeHold(true, false, true, true),
				"the same completed partial must not refresh its 80-tick deadline each tick");
		assertFalse(CrossedTraversalGoal.shouldStartTerminalEdgeHold(true, true, false, true),
				"a historical node without physical support cannot mint a new hold");
		assertFalse(CrossedTraversalGoal.shouldStartTerminalEdgeHold(true, true, true, false),
				"a supported forward route must release ordinary movement");
		assertTrue(CrossedTraversalGoal.shouldRenewTerminalEdgeHold(true, 200L, 190L),
				"a newly admitted FAILED probe renews the finite wait during 600-tick budget recovery");
		assertFalse(CrossedTraversalGoal.shouldRenewTerminalEdgeHold(true, 190L, 190L),
				"the same stale FAILED probe cannot renew every tick");
		assertFalse(CrossedTraversalGoal.shouldRenewTerminalEdgeHold(false, 200L, 190L),
				"UNKNOWN and denied probes cannot renew the hold");
	}

	@Test
	void recentlyFailedProbeCanReanchorPhysicalEdgeWhenBridgeAdvancesBetweenProbes() {
		assertTrue(CrossedTraversalGoal.shouldRefreshTerminalEdgeFromRecentEvidence(
				200L, 204L, false, true, true),
				"a newly placed support must not leave a cautious waiter unprotected until its next probe");
		assertTrue(CrossedTraversalGoal.shouldRefreshTerminalEdgeFromRecentEvidence(
				200L, 210L, false, true, true),
				"the admitted evidence remains valid through the ten-tick probe interval");
		assertFalse(CrossedTraversalGoal.shouldRefreshTerminalEdgeFromRecentEvidence(
				200L, 211L, false, true, true),
				"stale evidence must not repeatedly mint new edge holds");
		assertFalse(CrossedTraversalGoal.shouldRefreshTerminalEdgeFromRecentEvidence(
				Long.MIN_VALUE, 204L, false, true, true),
				"a denied probe or a never-admitted probe provides no safety evidence");
		assertFalse(CrossedTraversalGoal.shouldRefreshTerminalEdgeFromRecentEvidence(
				200L, 204L, true, true, true),
				"a complete safe vanilla path must retain authority");
		assertFalse(CrossedTraversalGoal.shouldRefreshTerminalEdgeFromRecentEvidence(
				200L, 204L, false, false, true),
				"a committed exact task must retain its movement");
		assertFalse(CrossedTraversalGoal.shouldRefreshTerminalEdgeFromRecentEvidence(
				200L, 204L, false, true, false),
				"an active usable vanilla path must retain its ordinary traversal");
	}

	@Test
	void terminalGapProbeUsesLastPathNodeNotEarlyFinishingActorsPosition() {
		BlockPos terminal = new BlockPos(5, 9, 3);
		assertEquals(new BlockPos(6, 9, 3), CrossedTraversalGoal.terminalForwardGapProbe(
				terminal, new BlockPos(23, 9, 3), 0.6D),
				"the unbuilt x6 gap is ahead of x5 even if vanilla finishes while the actor is still in x4");
		assertEquals(new BlockPos(4, 9, 3), CrossedTraversalGoal.terminalForwardGapProbe(
				terminal, new BlockPos(1, 9, 3), 0.6D),
				"reverse movement must check its own side, not always the east gap");
		assertNull(CrossedTraversalGoal.terminalForwardGapProbe(terminal, terminal.up(), 0.6D),
				"an objective directly above the terminal has no forward horizontal gap");
	}

	@Test
	void oneNodeVanillaPartialAtCurrentBlockIsNotForwardProgress() {
		BlockPos current = new BlockPos(2, 9, 2);
		assertFalse(CrossedTraversalGoal.partialHasDisplacedEndpoint(current, current),
				"a one-node path back to the current block cannot reset failed-path escalation");
		assertTrue(CrossedTraversalGoal.partialHasDisplacedEndpoint(current, current.east()),
				"a distinct supported endpoint can still be assessed by vanilla's ordinary partial rules");
	}

	@Test
		void provenDeadEndPartialCannotPullAClimberBackDown() {
		BlockPos belowDeck = new BlockPos(11, 9, 7);
		var exhausted = java.util.Set.of(belowDeck);
		assertTrue(CrossedTraversalGoal.isExhaustedPartialEnd(exhausted, belowDeck),
				"the ground below an unreachable deck already failed fresh probes");
		assertTrue(CrossedTraversalGoal.isExhaustedPartialEnd(exhausted, belowDeck.east().north()),
				"vanilla's final node may differ by one block from where the actor stopped");
		assertFalse(CrossedTraversalGoal.isExhaustedPartialEnd(exhausted, belowDeck.east(2)),
				"a genuinely different partial endpoint keeps ordinary partial behaviour");
		assertFalse(CrossedTraversalGoal.isExhaustedPartialEnd(exhausted, belowDeck.up(2)),
				"a higher endpoint above the dead end is new vertical progress");
			assertFalse(CrossedTraversalGoal.isExhaustedPartialEnd(java.util.Set.of(), belowDeck),
					"without failure evidence every partial is judged normally");
		}

		@Test
		void inPlaceExactMutationKeepsCommittedPillarHistoryUntilActorActuallyLeavesTop() {
			BlockPos pillarTop = new BlockPos(4, 12, 7);
			assertFalse(CrossedTraversalGoal.completedNonPillarLeavesRetainedStand(pillarTop, pillarTop),
					"breaking, opening or placing in place must not erase the physical pillar run");
			assertTrue(CrossedTraversalGoal.completedNonPillarLeavesRetainedStand(pillarTop, pillarTop.east()),
					"once the actor physically leaves the retained top, ordinary route history may resume");
			assertFalse(CrossedTraversalGoal.completedNonPillarLeavesRetainedStand(null, pillarTop));
		}

	@Test
	void terminalSafetyHoldMustNotFreezeApproachBeforeTheLastNode() {
		BlockPos terminal = new BlockPos(5, 9, 3);
		var east = new net.minecraft.util.math.Vec3d(1.0D, 0.0D, 0.0D);
		assertFalse(CrossedTraversalGoal.isWithinTerminalBrakingRange(new net.minecraft.util.math.Vec3d(
				4.8D, 9.0D, 3.5D), terminal, east),
				"vanilla may finish early, but x4.8 is still a useful path toward x5.5");
		assertTrue(CrossedTraversalGoal.isWithinTerminalBrakingRange(new net.minecraft.util.math.Vec3d(
				5.05D, 9.0D, 3.5D), terminal, east),
				"near the actual terminal, residual movement and pushes must not carry the mob over x6");
		assertTrue(CrossedTraversalGoal.isWithinTerminalBrakingRange(new net.minecraft.util.math.Vec3d(
				6.02D, 9.0D, 3.5D), terminal, east),
				"the lip guard must not vanish when the center crosses x6 but its body still rests on x5");
		assertFalse(CrossedTraversalGoal.isWithinTerminalBrakingRange(new net.minecraft.util.math.Vec3d(
				5.5D, 8.0D, 3.5D), terminal, east),
				"an already-fallen actor must not be treated as a grounded terminal waiter");
	}

	@Test
	void terminalEdgePushGuardBlocksOnlyOutwardUnsafeImpulse() {
		assertTrue(CrossedTraversalGoal.isOutwardUnsafeEdgePush(true, 0.05D, 0.0D, 1.0D, 0.0D),
				"a rear neighbor must not shove a waiting Hunter over the unbuilt bridge edge");
		assertFalse(CrossedTraversalGoal.isOutwardUnsafeEdgePush(true, -0.05D, 0.0D, 1.0D, 0.0D),
				"backward pushes remain available to drain the queue");
		assertFalse(CrossedTraversalGoal.isOutwardUnsafeEdgePush(true, 0.0D, 0.05D, 1.0D, 0.0D),
				"sideways separation is not globally suppressed");
		assertFalse(CrossedTraversalGoal.isOutwardUnsafeEdgePush(false, 0.05D, 0.0D, 1.0D, 0.0D),
				"completed/supported bridges retain vanilla separation");
	}

	@Test
	void uncertifiedBreachFallbackRequiresBoundedSameSideDestinationMovement() {
		BlockPos source = new BlockPos(2, 2, 3);
		BlockPos obstruction = source.east();
		TerrainAction breach = action(ActionType.BREAK, obstruction, source, obstruction.east());
		BlockPos original = obstruction.east().east();
		assertTrue(CrossedTraversalGoal.locallyRelevantBreachDestination(original, original.south(), breach));
		assertTrue(CrossedTraversalGoal.locallyRelevantBreachDestination(original, original.south(2), breach));
		assertFalse(CrossedTraversalGoal.locallyRelevantBreachDestination(original, original.south(5), breach),
					"without proven confinement, distance alone cannot justify the old wall");
		assertFalse(CrossedTraversalGoal.locallyRelevantBreachDestination(original, source, breach),
				"moving back to the breacher's side must retire the old wall");
		assertFalse(CrossedTraversalGoal.locallyRelevantBreachDestination(original, original.up(), breach));
		assertFalse(CrossedTraversalGoal.locallyRelevantBreachDestination(original, original.south(),
				action(ActionType.PLACE_BRIDGE, obstruction, source, obstruction.east())));
	}

	@Test
	void constructionRetentionRequiresBoundedDriftThatStillAdvancesTowardTarget() {
		BlockPos source = new BlockPos(2, 2, 3);
		BlockPos stand = new BlockPos(3, 3, 3);
		TerrainAction step = action(ActionType.PLACE_STEP, new BlockPos(3, 2, 3), source, stand);
		BlockPos planned = new BlockPos(6, 5, 3);

		assertTrue(CrossedTraversalGoal.locallyRelevantConstructionDestination(
				planned, planned.south(), step), "one-block lateral drift keeps a useful step");
		assertTrue(CrossedTraversalGoal.locallyRelevantConstructionDestination(
				planned, planned.up(), step), "one-block vertical drift keeps a useful step");
		assertTrue(CrossedTraversalGoal.locallyRelevantConstructionDestination(
				planned, planned.south().up(), step), "one-block diagonal jitter keeps a useful step");
		assertFalse(CrossedTraversalGoal.locallyRelevantConstructionDestination(
				planned, planned.south(2), step), "two-block cumulative drift must retire the old construction");
		assertFalse(CrossedTraversalGoal.locallyRelevantConstructionDestination(
				planned, source, step), "a target that moved behind the action must retire it");
		assertFalse(CrossedTraversalGoal.locallyRelevantConstructionDestination(
				planned, planned.south(), action(ActionType.BREAK, stand, source, stand)),
				"construction retention never applies to breach work");
	}

	@Test
	void exactBreachSnapshotProtectsActionAndBodyCellsButNotAdjacentDecoration() {
		BlockPos source = new BlockPos(2, 2, 3);
		BlockPos obstruction = source.east();
		TerrainAction breach = action(ActionType.BREAK, obstruction, source, obstruction.east());
		for (BlockPos core : List.of(source, obstruction, breach.standPos())) {
			assertTrue(CrossedTraversalGoal.breachCriticalSnapshotCell(breach, core));
			assertTrue(CrossedTraversalGoal.breachCriticalSnapshotCell(breach, core.up()));
			assertTrue(CrossedTraversalGoal.breachCriticalSnapshotCell(breach, core.down()));
		}
		assertFalse(CrossedTraversalGoal.breachCriticalSnapshotCell(breach, source.up(2).south()),
				"a decoration beyond the active source/body cells must not reset the break");
	}

	@Test
	void demonstratedDescentIsDeferredOnlyWhileThePlayerIsLevelOrHigher() {
		PlayerParkourTrail.Link descent = new PlayerParkourTrail.Link(
				new BlockPos(4, 8, 9), new BlockPos(6, 6, 11), 100L, 103L, 8.0D, -2);
		PlayerParkourTrail.Link level = new PlayerParkourTrail.Link(
				new BlockPos(4, 8, 9), new BlockPos(7, 8, 9), 100L, 103L, 9.0D, 0);

		assertTrue(CrossedTraversalGoal.demonstratedLinkDescendsUnderElevatedTarget(descent, new BlockPos(13, 8, 7)),
				"a demonstrated drop below a level player must yield to Named's own elevated planning first");
		assertTrue(CrossedTraversalGoal.demonstratedLinkDescendsUnderElevatedTarget(descent, new BlockPos(13, 9, 7)));
		assertFalse(CrossedTraversalGoal.demonstratedLinkDescendsUnderElevatedTarget(descent, new BlockPos(13, 6, 7)),
				"following the player's own drop to a lower player stays immediate");
		assertFalse(CrossedTraversalGoal.demonstratedLinkDescendsUnderElevatedTarget(level, new BlockPos(13, 8, 7)),
				"level demonstrated jumps are not deferred");
	}

	@Test
	void completedAutonomousHopRecognizesImmediateReverseFromLandingRadiusNeighbor() {
		PlayerParkourTrail.Link completed = new PlayerParkourTrail.Link(
				new BlockPos(0, 4, 0), new BlockPos(3, 4, 0), 100L, 112L, 9.0D, 0);
		PlayerParkourTrail.Link reverse = new PlayerParkourTrail.Link(
				new BlockPos(2, 4, 0), new BlockPos(0, 4, 0), 112L, 112L, 4.0D, 0);
		PlayerParkourTrail.Link staging = new PlayerParkourTrail.Link(
				new BlockPos(2, 4, 0), new BlockPos(2, 4, 3), 112L, 112L, 9.0D, 0);

		assertTrue(CrossedTraversalGoal.isImmediateAutonomousParkourReverse(completed, reverse),
				"COMPLETE may occur one block before the nominal landing center, so the reverse guard must still recognize the live 334->337->334 pattern");
		assertFalse(CrossedTraversalGoal.isImmediateAutonomousParkourReverse(completed, staging),
				"ordinary sideways staging must remain available after a successful jump");
	}

	@Test
	void imperfectLandingResolvesTheSupportingCellAsTheNextLaunch() {
		BlockPos overhang = new BlockPos(337, 85, 28);
		BlockPos support = new BlockPos(336, 85, 28);
		java.util.Set<BlockPos> safe = java.util.Set.of(support);

		assertEquals(support, CrossedTraversalGoal.resolveParkourLaunch(337.2D, 85.0D, 28.5D, 0.3D, safe::contains),
				"FIRST WRONG TRANSITION: Named hanging over the landing edge must plan from the block it stands on,"
						+ " not the unsupported air cell under its center");
		assertEquals(overhang, CrossedTraversalGoal.resolveParkourLaunch(
				337.2D, 85.0D, 28.5D, 0.3D, java.util.Set.of(overhang, support)::contains),
				"a supported center cell stays the launch");
		assertNull(CrossedTraversalGoal.resolveParkourLaunch(337.5D, 85.0D, 28.5D, 0.3D, safe::contains),
				"a footprint that does not overlap any safe stand has no launch");
	}

	@Test
	void fractionalSupportResolvesTheDiscreteFeetCellAboveIt() {
		BlockPos aboveSlab = new BlockPos(12, 8, 4);

		assertEquals(aboveSlab,
				CrossedTraversalGoal.resolveParkourLaunch(12.5D, 7.5D, 4.5D, 0.3D, java.util.Set.of(aboveSlab)::contains),
				"FIRST WRONG TRANSITION: a slab/carpet-height actor must plan from the empty discrete feet cell above its support");
	}

	@Test
	void mixedHeightFootprintChoosesTheSurfaceActuallySupportingTheActor() {
		BlockPos thinCenter = new BlockPos(1, 10, 0);
		BlockPos fullNeighbor = new BlockPos(0, 10, 0);
		java.util.Set<BlockPos> safe = java.util.Set.of(thinCenter, fullNeighbor);

		BlockPos resolved = CrossedTraversalGoal.resolveParkourLaunch(
				1.20D, 10.0D, 0.5D, 0.30D, safe::contains,
				feet -> feet.equals(thinCenter) ? 9.0625D : feet.equals(fullNeighbor) ? 10.0D : Double.NaN);

		assertEquals(fullNeighbor, resolved,
				"FIRST WRONG TRANSITION: a safe thin support under the actor center must not override the neighboring support whose real top matches the grounded actor Y");
	}

	@Test
	void activeRunUpUsesTheSameNormalizedStandAsParkourAdmission() {
		BlockPos aboveSlab = new BlockPos(12, 8, 4);

		assertEquals(aboveSlab,
				CrossedTraversalGoal.resolveActiveParkourRunUpStand(
						12.5D, 7.5D, 4.5D, 0.3D, java.util.Set.of(aboveSlab)::contains),
				"FIRST WRONG TRANSITION: active run-up reconsideration must not use raw block Y on partial-height support because elevation decisions use the logical parkour feet cell");
	}

	@Test
	void retainedHopUsesTheFirstReliableRecentCourseForACutback() {
		UUID player = UUID.fromString("2d9e88a2-1475-4fc9-b23d-c0e6b8bde100");
		PursuitTargetPredictor predictor = new PursuitTargetPredictor();
		double x = 10.5D;
		for (long tick = 100L; tick <= 110L; tick++, x += 0.25D) {
			predictor.observe(player, new Vec3d(x, 10.0D, 3.5D), true, tick);
		}
		x -= 0.25D;
		BlockPos a = new BlockPos(0, 10, 3);
		BlockPos b = new BlockPos(3, 10, 3);
		BlockPos c = new BlockPos(6, 10, 3);
		BlockPos d = new BlockPos(9, 10, 3);
		BlockPos plannedTarget = predictor.predict(Vec3d.ofBottomCenter(a), 110L);
		ParkourRouteCommitment commitment = new ParkourRouteCommitment();
		commitment.commit(new AutonomousParkourPlanner.Route(List.of(
				parkourLink(a, b, 110L), parkourLink(b, c, 110L), parkourLink(c, d, 110L)),
				0.0D, plannedTarget, 0, 0), player, predictor.velocity(110L), 110L);

		predictor.observe(player, new Vec3d(x, 10.0D, 3.75D), true, 111L);
		predictor.observe(player, new Vec3d(x, 10.0D, 4.0D), true, 112L);
		commitment.onHopCompleted(b, 112L);
		BlockPos predicted = predictor.predict(Vec3d.ofBottomCenter(b), 112L);

		ParkourRouteCommitment.Retention retention = commitment.retain(
				b, predicted, player, CrossedTraversalGoal.retainedParkourTargetVelocity(predictor, 112L), 112L);
		assertEquals(ParkourRouteCommitment.Kind.REPLAN, retention.kind(),
				"FIRST WRONG TRANSITION: once two consistent northbound segments establish a reliable >75-degree cut, the retained next hop is still reversible and must not commit on the stale smoothed east course");
		assertEquals("target-turned", retention.reason());
	}

	@Test
	void diagonalRunUpBodySweepRejectsAdjacentCollisionOutsideCenterCells() {
		BlockPos from = new BlockPos(0, 10, 0);
		BlockPos to = new BlockPos(3, 10, 2);
		double halfWidth = 0.29D;

		assertFalse(CrossedTraversalGoal.sampleRunUpBodyPath(from, to, 0.20D,
				(x, z) -> !overlapsUnitCell(x, z, halfWidth, 0, 1)),
				"FIRST WRONG TRANSITION: a centerline-only diagonal check would miss an adjacent block clipped by Named's 0.6-wide body");
		assertTrue(CrossedTraversalGoal.sampleRunUpBodyPath(from, to, 0.20D,
				(x, z) -> !overlapsUnitCell(x, z, halfWidth, 3, 0)),
				"an off-corridor corner outside the swept body must not recreate the old bounding-rectangle rejection");
	}

	@Test
	void exactBodySweepCatchesThinCollisionEntirelyBetweenPoseSamples() {
		Box thin = new Box(0.75D, 10.0D, 1.125D, 0.8125D, 11.0D, 1.1875D);
		assertTrue(CrossedTraversalGoal.runUpSweepIntersects(
				0.5D, 0.5D, 3.5D, 2.5D, 0.29D, thin),
				"FIRST WRONG TRANSITION: a 1/16-wide adjacent collision may sit wholly between 0.20 pose samples but still intersects the swept 0.6-wide body");
		Box offCorridor = new Box(3.0D, 10.0D, 0.0D, 4.0D, 11.0D, 1.0D);
		assertFalse(CrossedTraversalGoal.runUpSweepIntersects(
				0.5D, 0.5D, 3.5D, 2.5D, 0.29D, offCorridor),
				"exact body sweep must not recreate the old whole-rectangle rejection");
	}

	@Test
	void runUpCannotTreatCarpetToFullBlockAsLevelGround() {
		assertFalse(CrossedTraversalGoal.runUpSupportStepReachable(7.0625D, 8.0D, 0.6D),
				"FIRST WRONG TRANSITION: equal logical feet Y must not hide a real support-height step taller than grounded movement can climb");
		assertTrue(CrossedTraversalGoal.runUpSupportStepReachable(7.5D, 8.0D, 0.6D),
				"ordinary slab-to-block height remains a reachable grounded step");
	}

	private static boolean overlapsUnitCell(double x, double z, double halfWidth, int cellX, int cellZ) {
		return x + halfWidth > cellX && x - halfWidth < cellX + 1.0D
				&& z + halfWidth > cellZ && z - halfWidth < cellZ + 1.0D;
	}

	private static PlayerParkourTrail.Link parkourLink(BlockPos launch, BlockPos landing, long now) {
		double dx = landing.getX() - launch.getX();
		double dz = landing.getZ() - launch.getZ();
		return new PlayerParkourTrail.Link(
				launch, landing, now, now, dx * dx + dz * dz, landing.getY() - launch.getY());
	}

	private static TerrainAction water(BlockPos source, BlockPos stand) {
		return new TerrainAction(ActionType.WATER_EXIT, stand, source, stand, BreakTier.NONE);
	}

	private static TerrainAction action(ActionType type, BlockPos block, BlockPos source, BlockPos stand) {
		return new TerrainAction(type, block, source, stand, BreakTier.NONE);
	}
}
