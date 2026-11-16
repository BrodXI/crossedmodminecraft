package com.branrod.crossednomad.entity.ai;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.branrod.crossednomad.entity.CrossedArchetype;
import com.branrod.crossednomad.entity.ai.CrossedTerrainPlanner.ActionType;
import com.branrod.crossednomad.entity.ai.CrossedTerrainPlanner.TerrainAction;
import com.branrod.crossednomad.entity.ai.CrossedTerrainPlanner.TerrainPlan;
import com.branrod.crossednomad.util.CrossedBlockBreakHelper.BreakTier;

import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;

final class CrossedTraversalGoalTest {
	@Test
	void freshFailedCloseElevatedPursuitCanCompareCertifiedConstructionWithoutPrematureClaims() {
		BlockPos grounded = new BlockPos(7, -58, 7);
		BlockPos elevatedPlayer = new BlockPos(9, -51, 7);
		assertTrue(CrossedTraversalGoal.shouldCompareDirectElevatedConstruction(
				true, true, false, false, TraversalEscalation.Probe.FAILED,
				grounded, elevatedPlayer),
				"a fresh failed exact nearby seven-high pursuit may seek a verified build");
		assertFalse(CrossedTraversalGoal.shouldCompareDirectElevatedConstruction(
				true, true, false, false, TraversalEscalation.Probe.USABLE,
				grounded, elevatedPlayer), "a usable path is not an independently failed probe");
		assertFalse(CrossedTraversalGoal.shouldCompareDirectElevatedConstruction(
				true, true, false, true, TraversalEscalation.Probe.FAILED,
				grounded, elevatedPlayer), "a complete walk remains a genuine competitor");
		assertFalse(CrossedTraversalGoal.shouldCompareDirectElevatedConstruction(
				false, true, false, false, TraversalEscalation.Probe.FAILED,
				grounded, elevatedPlayer), "no unrelated follower movement changes");
		assertFalse(CrossedTraversalGoal.shouldCompareDirectElevatedConstruction(
				true, false, false, false, TraversalEscalation.Probe.FAILED,
				grounded, elevatedPlayer), "airborne actors cannot claim safe start");
		assertFalse(CrossedTraversalGoal.shouldCompareDirectElevatedConstruction(
				true, true, true, false, TraversalEscalation.Probe.FAILED,
				grounded, elevatedPlayer), "fluid and mounted actors must follow their normal authority");
		assertFalse(CrossedTraversalGoal.shouldCompareDirectElevatedConstruction(
				true, true, false, false, TraversalEscalation.Probe.FAILED,
				grounded, new BlockPos(9, -55, 7)), "a modest step-up cannot force construction");
		assertFalse(CrossedTraversalGoal.shouldCompareDirectElevatedConstruction(
				true, true, false, false, TraversalEscalation.Probe.FAILED,
				grounded, new BlockPos(19, -51, 7)),
				"a distant player must not borrow a local direct-build proof");
	}

	@Test
	void sharedPillarLeaseAllowsOnlyIndependentFailedElevatedPlanningNotUnsafeMovement() {
		assertTrue(CrossedTraversalGoal.shouldCompareIndependentElevatedTerrainAfterSharedYield(
				true, true, false, true),
				"one fresh failed vertical route may seek a different certified build site");
		assertFalse(CrossedTraversalGoal.shouldCompareIndependentElevatedTerrainAfterSharedYield(
				true, true, true, true),
				"a body already inside the live exact pillar cannot bypass its vacancy owner");
		assertFalse(CrossedTraversalGoal.shouldCompareIndependentElevatedTerrainAfterSharedYield(
				true, false, false, true),
				"normal followers and usable player walks keep strict shared route yielding");
		assertFalse(CrossedTraversalGoal.shouldCompareIndependentElevatedTerrainAfterSharedYield(
				true, true, false, false),
				"an attempt may not evade the existing terrain replan cooldown");
		assertFalse(CrossedTraversalGoal.shouldCompareIndependentElevatedTerrainAfterSharedYield(
				false, true, false, true),
				"without another active route the regular terrain precedence is unchanged");
	}

	@Test
	void vacancyMoveMayOnlyReduceExistingCollisionNotTunnelIntoNewNeighbor() {
		Box body = new Box(0.20D, 5.0D, 0.20D, 0.80D, 6.8D, 0.80D);
		Box overlappingRight = new Box(0.55D, 5.0D, 0.55D, 1.15D, 6.8D, 1.15D);
		Box left = body.offset(-1.0D, 0.0D, 0.0D);
		assertTrue(CrossedTraversalGoal.isSeparatingPreexistingBodyOverlap(body, left, overlappingRight),
				"one real cardinal step away from an EXISTING overlap is not a new collision");
		assertFalse(CrossedTraversalGoal.isSeparatingPreexistingBodyOverlap(body,
				body.offset(1.0D, 0.0D, 0.0D), overlappingRight),
				"a move into the same entity cannot gain a clearance certificate");
		assertFalse(CrossedTraversalGoal.isSeparatingPreexistingBodyOverlap(body, left,
				new Box(-0.35D, 5.0D, 0.20D, -0.05D, 6.8D, 0.80D)),
				"a NEW swept contact with a previously separate body must be rejected");
		assertFalse(CrossedTraversalGoal.isSeparatingPreexistingBodyOverlap(body,
				body.offset(-1.0D, 0.0D, 0.5D), overlappingRight),
				"an off-center correction toward the overlapping neighbor is not separating");
		assertTrue(CrossedTraversalGoal.isSeparatingPreexistingBodyOverlap(body,
				body.offset(-1.0D, 0.0D, -0.1D), overlappingRight),
				"small off-center correction away from the neighbor may accompany a real cardinal step");
	}
	@Test
	void farWorldCoordinateClippingDoesNotInventFlushRunUpObstacle() {
		double t = 0.79D;
		double ulp = Math.ulp(14_368_953.5D);
		double precision = 8.0D * ulp;
		List<double[]> supporting = List.of(new double[] {0.0D, Math.nextDown(t), -52.0D});
		Box flush = new Box(0, -52.5D, 0, 1, -52.0D, 1);
		assertFalse(CrossedTraversalGoal.runUpCollisionIntersectsAtSupportHeight(
				t, 1.8D, flush, supporting, precision),
				"near-identical diagonal support and obstacle endpoints must not invent a collision");
		assertTrue(CrossedTraversalGoal.runUpCollisionIntersectsAtSupportHeight(
				t, 1.8D, new Box(0, -52.5D, 0, 1, -51.5D, 1), supporting, precision),
				"actual obstacles extending above the current floor remain blocked");
		assertTrue(CrossedTraversalGoal.runUpCollisionIntersectsAtSupportHeight(
				t + 0.01D, 1.8D, flush, supporting, precision),
				"real unbacked gaps must never be forgiven as numerical rounding");
	}
	@Test
	void directlyObservedRecentPlayerSearchCanKeepConstructingUpward() {
		BlockPos lastSeen = new BlockPos(19, 82, -47);
		TraversalObjective search = new TraversalObjective(
				TraversalObjective.Kind.SEARCH, null, net.minecraft.world.World.OVERWORLD,
				lastSeen, null, 1.0D, 4.0D, false);
		assertTrue(CrossedTraversalGoal.allowsRecentSearchConstruction(
				search, CrossedArchetype.NAMED_CREW, lastSeen, true),
				"FIRST WRONG TRANSITION: recently lost player pursuit should retain a bounded physical build route");
		assertFalse(CrossedTraversalGoal.allowsRecentSearchConstruction(
				search, CrossedArchetype.NAMED_CREW, lastSeen, false),
				"copied or stale search evidence never authorizes construction");
		assertFalse(CrossedTraversalGoal.allowsRecentSearchConstruction(
				search, CrossedArchetype.HUNTER, lastSeen, true),
				"this new recovery policy only applies to Named Crew");
		assertFalse(CrossedTraversalGoal.allowsRecentSearchConstruction(
				search, CrossedArchetype.NAMED_CREW, lastSeen.east(), true),
				"unrelated search coordinates cannot inherit construction authority");
	}

	@Test
	void blockedRunUpImmediateTakeoffValidatesFromActorsActualPosition() {
		PlayerParkourTrail.Link link = new PlayerParkourTrail.Link(
				new BlockPos(0, 10, 0), new BlockPos(-2, 10, 0), 100L, 100L, 2.7D * 2.7D, 0);
		Vec3d actor = new Vec3d(1.2D, 10.0D, 0.5D);

		assertEquals(actor, CrossedTraversalGoal.parkourValidationOrigin(link, true, false, actor),
				"FIRST WRONG TRANSITION: when a blocked run-up falls back to immediate TAKEOFF, physical validation must use the actor's real off-center pose rather than the unreachable takeoff edge");
	}

	@Test
	void clearRunUpKeepsNominalAdmissionOriginUntilExactTakeoffSelection() {
		PlayerParkourTrail.Link link = new PlayerParkourTrail.Link(
				new BlockPos(3, 10, 0), new BlockPos(6, 10, 0), 100L, 100L, 9.0D, 0);
		Vec3d approaching = new Vec3d(1.5D, 10.0D, 0.5D);
		Vec3d atEdge = new Vec3d(3.8D, 10.0D, 0.5D);
		Vec3d nominal = PlayerParkourReplay.takeoffEdge(link);

		assertEquals(nominal,
				CrossedTraversalGoal.parkourValidationOrigin(link, true, true, approaching),
				"while the run-up is still approaching, validate the future jump from its nominal edge");
		assertEquals(nominal, CrossedTraversalGoal.parkourValidationOrigin(link, true, true, atEdge),
					"FIRST WRONG TRANSITION: run-up admission stays anchored to the already-proven nominal edge; the exact"
							+ " live pose and velocity are revalidated by CrossedMotionModel.selectTakeoff at the actual jump tick");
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
	void completedAscendingStepRemainsAUsefulShortCommitmentBelowMovingCanopyPlayer() {
		BlockPos builtStand = new BlockPos(-301, 66, -300);
		BlockPos actor = new BlockPos(-300, 65, -299);
		BlockPos runner = new BlockPos(-299, 72, -302);
		assertTrue(CrossedTraversalGoal.completedStepStillUseful(builtStand, actor, runner, 100L, 107L),
				"newly built safe ascent should be used before another lower horizontal detour");
		assertTrue(CrossedTraversalGoal.completedStepStillUseful(builtStand, actor, runner.east(2), 100L, 110L),
				"a moving player within the same crown does not invalidate an already-built step");
		assertTrue(CrossedTraversalGoal.completedStepStillUseful(builtStand, builtStand.south(), runner, 100L, 107L),
				"landing at the constructed height in the adjacent cell must preserve the exact stand approach");
		assertFalse(CrossedTraversalGoal.completedStepStillUseful(builtStand, builtStand.south(2), runner, 100L, 107L),
				"a same-height commitment is only justified in the immediately neighboring cells");
		assertFalse(CrossedTraversalGoal.completedStepStillUseful(builtStand, builtStand, runner, 100L, 107L),
				"never hold a step commitment after physically entering the built stand");
		assertFalse(CrossedTraversalGoal.completedStepStillUseful(builtStand, actor, runner.down(6), 100L, 107L),
				"player descending to that level removes the reason to climb");
		assertFalse(CrossedTraversalGoal.completedStepStillUseful(builtStand, actor, runner.east(12), 100L, 107L),
				"a player escaping the canopy region must trigger fresh pursuit");
		assertFalse(CrossedTraversalGoal.completedStepStillUseful(builtStand, actor, runner, 100L, 141L),
				"the ascent commitment has a hard 40-tick expiry");
		assertFalse(CrossedTraversalGoal.completedStepStillUseful(builtStand, actor, runner, 100L, 99L),
				"time going backward must retire the old commitment");
	}

	@Test
	void distantAlreadyPlacedStepRetainsOnlyTheAdjacentPhysicalAscent() {
		BlockPos source = new BlockPos(14, 5, 9);
		BlockPos stand = new BlockPos(13, 6, 9);
		BlockPos runner = new BlockPos(27, 9, 8);
		assertFalse(CrossedTraversalGoal.completedStepStillUseful(stand, source, runner, 100, 101));
		assertTrue(CrossedTraversalGoal.distantCompletedStepStillUseful(source, stand, source,
				runner, runner.north(), 100, 101), "one exact already placed step is local even when its target is distant");
		assertTrue(CrossedTraversalGoal.distantCompletedStepStillUseful(source, stand, source.up(),
				runner, runner.north(), 100, 110), "airborne source cell keeps the local climb");
		assertFalse(CrossedTraversalGoal.distantCompletedStepStillUseful(source, stand, source.down(),
				runner, runner, 100, 101), "falling below source retires the commitment");
		assertFalse(CrossedTraversalGoal.distantCompletedStepStillUseful(source, stand, stand,
				runner, runner, 100, 101), "arrived stand retires the commitment");
		assertFalse(CrossedTraversalGoal.distantCompletedStepStillUseful(source, stand, source,
				runner, runner.west(5), 100, 101));
		assertFalse(CrossedTraversalGoal.distantCompletedStepStillUseful(source, stand, source,
				runner, runner.down(2), 100, 101));
		assertFalse(CrossedTraversalGoal.distantCompletedStepStillUseful(source, stand, source,
				runner, runner, 100, 141));
		assertFalse(CrossedTraversalGoal.distantCompletedStepStillUseful(source, stand.west(), source,
				runner, runner, 100, 101));
	}

	@Test
	void freshlyGainedCanopyHeightCannotBeImmediatelyLostToADeadEndLowerPartial() {
		BlockPos gained = new BlockPos(-300, 66, -292);
		BlockPos runner = new BlockPos(-298, 72, -295);
		assertTrue(CrossedTraversalGoal.lowerPartialAbandonsFreshAscent(
				gained, gained, runner, new BlockPos(-297, 65, -295), 66, 200L, 208L),
				"the original built-pillar guard still rejects a lower terminal after a level-first suffix");
		assertFalse(CrossedTraversalGoal.lowerPartialAbandonsFreshAscent(
				gained, gained, runner, new BlockPos(-297, 67, -295), 67, 200L, 208L),
				"a partial with real onward ascent is still allowed");
		assertFalse(CrossedTraversalGoal.lowerPartialAbandonsFreshAscent(
				gained, gained, runner, new BlockPos(-297, 66, -295), 66, 200L, 208L),
				"a level terminal that does not lose height remains eligible");
		assertFalse(CrossedTraversalGoal.lowerPartialAbandonsFreshAscent(
				gained, gained, runner.down(6), new BlockPos(-297, 65, -295), 66, 200L, 208L),
				"a player descending to the pursuer's height permits natural descent");
		assertFalse(CrossedTraversalGoal.lowerPartialAbandonsFreshAscent(
				gained, gained, runner.east(16), new BlockPos(-297, 65, -295), 66, 200L, 208L),
				"the old support cannot anchor a far-away chase");
		assertFalse(CrossedTraversalGoal.lowerPartialAbandonsFreshAscent(
				gained, gained.east(3), runner, new BlockPos(-297, 65, -295), 66, 200L, 208L),
				"after physically leaving the support, ordinary terrain choices resume");
		assertFalse(CrossedTraversalGoal.lowerPartialAbandonsFreshAscent(
				gained, gained, runner, new BlockPos(-297, 65, -295), 66, 200L, 241L),
				"height cannot be locked indefinitely");
	}

	@Test
	void livePaidPerchPreservesRealHeightOnlyUntilIndependentPlannerFallbackIsExhausted() {
		BlockPos actualPaidStand = new BlockPos(17, 69, 3);
		BlockPos movingPlayer = new BlockPos(20, 73, 7);
		BlockPos lowerOnlyEnd = new BlockPos(20, 67, 3);
		assertTrue(CrossedTraversalGoal.lowerPartialAbandonsLivePaidPerch(
				actualPaidStand, movingPlayer, lowerOnlyEnd, 69, 0));
		assertTrue(CrossedTraversalGoal.lowerPartialAbandonsLivePaidPerch(
				actualPaidStand, movingPlayer, lowerOnlyEnd, 69, 1));
		assertFalse(CrossedTraversalGoal.lowerPartialAbandonsLivePaidPerch(
				actualPaidStand, movingPlayer, lowerOnlyEnd, 69, 2),
				"two independently failed terrain attempts allow an alternate safe descent");
		assertFalse(CrossedTraversalGoal.lowerPartialAbandonsLivePaidPerch(
				actualPaidStand, movingPlayer, lowerOnlyEnd, 70, 0),
				"a genuine upward node keeps normal certified vanilla path precedence");
		assertFalse(CrossedTraversalGoal.lowerPartialAbandonsLivePaidPerch(
				actualPaidStand, movingPlayer, actualPaidStand, 69, 0),
				"level progress must not be suppressed");
		assertFalse(CrossedTraversalGoal.lowerPartialAbandonsLivePaidPerch(
				actualPaidStand, movingPlayer.down(3), lowerOnlyEnd, 69, 0),
				"target descent releases the paid-perch preference");
		assertFalse(CrossedTraversalGoal.lowerPartialAbandonsLivePaidPerch(
				actualPaidStand, movingPlayer.east(16), lowerOnlyEnd, 69, 0),
				"far-away pursuits cannot inherit a different staircase");
	}

	@Test
	void smallShuffleOnExactPaidPillarDoesNotEraseTwoRealFailedProbeEscalation() {
		BlockPos paidStand = new BlockPos(17, 69, 3);
		BlockPos movingPlayer = new BlockPos(20, 75, 7);
		assertTrue(CrossedTraversalGoal.shouldIgnorePaidPerchHorizontalShuffle(
				paidStand, paidStand, movingPlayer, true, true, false),
				"within the same grounded paid cell, sub-block centering cannot gain six blocks of height");
		TraversalEscalation realProbeHistory = new TraversalEscalation();
		realProbeHistory.recordFreshProbe(100L, TraversalEscalation.Probe.FAILED);
		realProbeHistory.recordFreshProbe(105L, TraversalEscalation.Probe.UNKNOWN);
		assertTrue(realProbeHistory.hasFreshFailureEvidence(),
				"a same-height partial preserves, but does not fabricate, prior failure evidence");
		assertFalse(realProbeHistory.isConfirmed(),
				"a non-advancing partial cannot confirm escalation by itself");
		realProbeHistory.observeProgress(107L, false, false);
		realProbeHistory.recordFreshProbe(112L, TraversalEscalation.Probe.FAILED);
		assertTrue(realProbeHistory.isConfirmed(),
				"only two actually admitted FAILED probes separated by ten ticks authorize escalation");
		assertFalse(CrossedTraversalGoal.shouldIgnorePaidPerchHorizontalShuffle(
				paidStand, paidStand.up(), movingPlayer, true, true, false),
				"genuine vertical gain can reset the failure witness");
		assertFalse(CrossedTraversalGoal.shouldIgnorePaidPerchHorizontalShuffle(
				paidStand, paidStand.east(), movingPlayer, true, true, false),
				"a full real block of outward movement is no longer a same-cell shuffle");
		assertFalse(CrossedTraversalGoal.shouldIgnorePaidPerchHorizontalShuffle(
				paidStand, paidStand, movingPlayer, false, true, false),
				"an airborne actor cannot pin stale grounded evidence");
		assertFalse(CrossedTraversalGoal.shouldIgnorePaidPerchHorizontalShuffle(
				paidStand, paidStand, movingPlayer, true, false, false),
				"an unproven/usable previous probe does not qualify");
		assertFalse(CrossedTraversalGoal.shouldIgnorePaidPerchHorizontalShuffle(
				paidStand, paidStand, movingPlayer, true, true, true),
				"complete natural walking routes retain normal physical precedence");
		assertFalse(CrossedTraversalGoal.shouldIgnorePaidPerchHorizontalShuffle(
				paidStand, paidStand, paidStand.up(2), true, true, false),
				"a target already reachable at similar height does not justify stalled ascent");
		assertFalse(CrossedTraversalGoal.shouldIgnorePaidPerchHorizontalShuffle(
				paidStand, paidStand, movingPlayer.east(15), true, true, false),
				"a distant runner's new terrain cannot inherit old failure evidence");
		assertFalse(CrossedTraversalGoal.shouldIgnorePaidPerchHorizontalShuffle(
				null, paidStand, movingPlayer, true, true, false));
		assertFalse(CrossedTraversalGoal.shouldIgnorePaidPerchHorizontalShuffle(
				paidStand, null, movingPlayer, true, true, false));
		assertFalse(CrossedTraversalGoal.shouldIgnorePaidPerchHorizontalShuffle(
				paidStand, paidStand, null, true, true, false));
		realProbeHistory.observeProgress(113L, false, true);
		realProbeHistory.recordFreshProbe(114L, TraversalEscalation.Probe.FAILED);
		assertFalse(realProbeHistory.isConfirmed(),
				"actual independently meaningful progress must still retire prior escalation evidence");
	}

	@Test
	void sameHeightPaidPerchPartialPreservesFailureEvidenceButRealAscentDoesNot() {
		BlockPos paidStand = new BlockPos(17, 69, 3);
		BlockPos movingPlayer = new BlockPos(20, 75, 7);
		BlockPos sameHeightTerminal = paidStand.east();

		assertTrue(CrossedTraversalGoal.shouldPreservePaidPerchFailureForPartial(
				paidStand, paidStand, movingPlayer, sameHeightTerminal, 69,
				true, true, false, true, false));
		assertFalse(CrossedTraversalGoal.shouldPreservePaidPerchFailureForPartial(
				paidStand, paidStand, movingPlayer, sameHeightTerminal.up(), 70,
				true, true, false, true, false), "a real upward node is meaningful progress");
		assertFalse(CrossedTraversalGoal.shouldPreservePaidPerchFailureForPartial(
				paidStand, paidStand, movingPlayer, sameHeightTerminal, 70,
				true, true, false, true, false), "a higher remaining node is real ascent");
		assertFalse(CrossedTraversalGoal.shouldPreservePaidPerchFailureForPartial(
				paidStand, paidStand, movingPlayer, sameHeightTerminal, 69,
				false, true, false, true, false), "airborne actors cannot retain grounded evidence");
		assertFalse(CrossedTraversalGoal.shouldPreservePaidPerchFailureForPartial(
				paidStand, paidStand, movingPlayer, sameHeightTerminal, 69,
				true, false, false, true, false), "no prior failure evidence means nothing to preserve");
		assertFalse(CrossedTraversalGoal.shouldPreservePaidPerchFailureForPartial(
				paidStand, paidStand, movingPlayer, sameHeightTerminal, 69,
				true, true, true, true, false), "complete natural routes keep precedence");
		assertFalse(CrossedTraversalGoal.shouldPreservePaidPerchFailureForPartial(
				paidStand, paidStand, movingPlayer, sameHeightTerminal, 69,
				true, true, false, false, false), "non-useful paths do not qualify");
		assertFalse(CrossedTraversalGoal.shouldPreservePaidPerchFailureForPartial(
				paidStand, paidStand, movingPlayer, sameHeightTerminal, 69,
				true, true, false, true, true), "complete paths do not qualify");
		assertFalse(CrossedTraversalGoal.shouldPreservePaidPerchFailureForPartial(
				paidStand, paidStand.up(), movingPlayer, sameHeightTerminal, 69,
				true, true, false, true, false), "the actor must remain on the exact paid stand");
	}
	@Test
	void ownedUpperSpurRejectsOnlyDownFirstSuffixWithoutHigherRemainingNode() {
		BlockPos gained = new BlockPos(-300, 66, -292);
		BlockPos runner = new BlockPos(-298, 72, -295);
		assertTrue(CrossedTraversalGoal.lowerPartialAbandonsFreshUpperSpur(
				gained, gained, runner, new BlockPos(-297, 66, -295), 65, 66, 200L, 208L),
				"the post-spur partial ends at the current upper height but begins by stepping down");
		assertTrue(CrossedTraversalGoal.lowerPartialAbandonsFreshUpperSpur(
				gained, gained, runner, new BlockPos(-297, 65, -295), 65, 66, 200L, 208L),
				"a lower terminal is rejected when the first movement node descends");
		assertFalse(CrossedTraversalGoal.lowerPartialAbandonsFreshUpperSpur(
				gained, gained, runner, new BlockPos(-297, 67, -295), 65, 67, 200L, 208L),
				"a first-down suffix with a later node above the perch has real onward ascent");
		assertFalse(CrossedTraversalGoal.lowerPartialAbandonsFreshUpperSpur(
				gained, gained, runner, new BlockPos(-297, 66, -295), 66, 66, 200L, 208L),
				"a level-first suffix remains eligible");
		assertFalse(CrossedTraversalGoal.lowerPartialAbandonsFreshUpperSpur(
				gained, gained, runner, new BlockPos(-297, 66, -295), 67, 67, 200L, 208L),
				"a genuinely ascending first node remains eligible");
		assertFalse(CrossedTraversalGoal.lowerPartialAbandonsFreshUpperSpur(
				gained, gained, runner.down(6), new BlockPos(-297, 65, -295), 65, 66, 200L, 208L),
				"a player descending to the pursuer's height permits natural descent");
		assertFalse(CrossedTraversalGoal.lowerPartialAbandonsFreshUpperSpur(
				gained, gained, runner.east(16), new BlockPos(-297, 65, -295), 65, 66, 200L, 208L),
				"the landed upper stand cannot anchor a far-away chase");
		assertFalse(CrossedTraversalGoal.lowerPartialAbandonsFreshUpperSpur(
				gained, gained.east(3), runner, new BlockPos(-297, 65, -295), 65, 66, 200L, 208L),
				"after physically leaving the upper stand, ordinary terrain choices resume");
		assertFalse(CrossedTraversalGoal.lowerPartialAbandonsFreshUpperSpur(
				gained, gained, runner, new BlockPos(-297, 65, -295), 65, 66, 200L, 241L),
				"the upper landing witness expires after 40 ticks");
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
	void activeOverheadClearanceRelevanceUsesExactPillarGeometryAndExistingDriftBound() {
		BlockPos source = new BlockPos(33, 77, -16);
		TerrainAction roof = action(ActionType.BREAK, source.up(2), source, source.up());
		BlockPos original = new BlockPos(72, 84, 0);
		assertFalse(CrossedTraversalGoal.locallyRelevantBreachDestination(original, original.east(), roof));
		assertTrue(CrossedTraversalGoal.locallyRelevantOverheadBreachDestination(original, original.east(), roof));
		assertTrue(CrossedTraversalGoal.locallyRelevantOverheadBreachDestination(original, original.east(4), roof));
		assertFalse(CrossedTraversalGoal.locallyRelevantOverheadBreachDestination(original, original.east(5), roof));
		assertFalse(CrossedTraversalGoal.locallyRelevantOverheadBreachDestination(original, original.up(), roof));
		assertFalse(CrossedTraversalGoal.locallyRelevantOverheadBreachDestination(source.up(2), source.up(2).east(), roof));
		assertFalse(CrossedTraversalGoal.locallyRelevantOverheadBreachDestination(source.up(6).east(), source.up(6).west(), roof));
		assertFalse(CrossedTraversalGoal.locallyRelevantOverheadBreachDestination(original, original.east(),
				action(ActionType.BREAK, source.up(2).east(), source, source.up())));
		assertFalse(CrossedTraversalGoal.locallyRelevantOverheadBreachDestination(original, original.east(),
				action(ActionType.BREAK, source.up(2), source, source.up(2))));
	}

	@Test
	void continuousOverheadClearanceRetainsOnlyAdjacentSupportedCourseUpdates() {
		BlockPos source = new BlockPos(33, 77, -16);
		TerrainAction roof = action(ActionType.BREAK, source.up(2), source, source.up());
		BlockPos original = new BlockPos(72, 84, 0);
		// Actual W11 trajectory extends well past the old four-cell anchor.
		assertTrue(CrossedTraversalGoal.continuouslyRelevantOverheadBreachDestination(
				original, original.east(4), original.east(5), roof));
		assertTrue(CrossedTraversalGoal.continuouslyRelevantOverheadBreachDestination(
				original, original.east(21), original.east(22), roof));
		assertTrue(CrossedTraversalGoal.continuouslyRelevantOverheadBreachDestination(
				original, original.east(22), original.east(21), roof));
		assertFalse(CrossedTraversalGoal.continuouslyRelevantOverheadBreachDestination(
				original, original, original.east(5), roof));
		assertFalse(CrossedTraversalGoal.continuouslyRelevantOverheadBreachDestination(
				original, original.east(5), original.east(5).up(), roof));
		assertFalse(CrossedTraversalGoal.continuouslyRelevantOverheadBreachDestination(
				original, new BlockPos(33, 84, 0), new BlockPos(32, 84, 0), roof));
		assertFalse(CrossedTraversalGoal.continuouslyRelevantOverheadBreachDestination(
				original, original.east(5), original.east(6),
				action(ActionType.BREAK, source.east(), source, source.east())));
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
	void oneGroundedNamedPillarStepMaySurviveBoundedElevatedPlayerDrift() {
		BlockPos source = new BlockPos(2, 64, 3);
		BlockPos stand = source.up();
		TerrainAction pillar = action(ActionType.PILLAR_UP, source, source, stand);
		BlockPos planned = new BlockPos(2, 72, 3);

		assertFalse(CrossedTraversalGoal.locallyRelevantConstructionDestination(
				planned, planned.south(2), pillar),
				"ordinary construction must retain its preexisting one-block drift limit");
		assertTrue(CrossedTraversalGoal.locallyRelevantMovingPlayerPillarDestination(
				planned, planned.south(2), pillar),
				"two-block canopy runner drift must not abort the exact vertical step during centering");
		assertTrue(CrossedTraversalGoal.locallyRelevantMovingPlayerPillarDestination(
				planned, planned.south(8), pillar),
				"the exact pillar action survives the full bounded 90-tick obstruction window");
		assertFalse(CrossedTraversalGoal.locallyRelevantMovingPlayerPillarDestination(
				planned, planned.south(9), pillar),
				"a nine-block shift leaves the exact pillar's bounded relevance envelope");
		assertFalse(CrossedTraversalGoal.locallyRelevantMovingPlayerPillarDestination(
				planned, planned.south(9), pillar), "a player leaving the canopy region retires the pillar");
		assertFalse(CrossedTraversalGoal.locallyRelevantMovingPlayerPillarDestination(
				planned, new BlockPos(2, 66, 5), pillar), "descent to ground cannot justify climbing");
		assertFalse(CrossedTraversalGoal.locallyRelevantMovingPlayerPillarDestination(
				planned, planned.up(3), pillar), "large vertical target relocation retires the old objective");
		assertFalse(CrossedTraversalGoal.locallyRelevantMovingPlayerPillarDestination(
				planned, planned.south(2),
						action(ActionType.PLACE_STEP, source, source, stand)),
				"lateral bridge/step work must not inherit the vertical-drift exception");
		assertFalse(CrossedTraversalGoal.locallyRelevantMovingPlayerPillarDestination(
				planned, planned.south(2),
						action(ActionType.PILLAR_UP, source, source, source.east().up())),
				"nonvertical or malformed pillar geometry is never retained");
		BlockPos eastSource = new BlockPos(0, 64, 0);
		TerrainAction eastPillar = action(ActionType.PILLAR_UP, eastSource, eastSource, eastSource.up());
		BlockPos eastPlanned = new BlockPos(4, 72, 0);
		assertTrue(CrossedTraversalGoal.locallyRelevantMovingPlayerPillarDestination(
				eastPlanned, eastPlanned.east(4), eastPillar));
		assertFalse(CrossedTraversalGoal.locallyRelevantMovingPlayerPillarDestination(
				eastPlanned, new BlockPos(-1, 72, 0), eastPillar),
				"a target reversing behind the exact pillar source retires the old ascent");
	}

	@Test
	void recordedDistantPillarApproachRetainsOnlyBoundedCompatibleTarget() {
		BlockPos source = new BlockPos(31, 77, -16);
		BlockPos planned = new BlockPos(87, 84, 0);
		TerrainAction pillar = action(ActionType.PILLAR_UP, source, source, source.up());
		BlockPos drift = new BlockPos(85, 84, 0);
		assertFalse(CrossedTraversalGoal.locallyRelevantConstructionDestination(planned, drift, pillar));
		assertFalse(CrossedTraversalGoal.locallyRelevantMovingPlayerPillarDestination(planned, drift, pillar));
		assertTrue(CrossedTraversalGoal.distantPillarDestinationCompatible(planned, drift, pillar));
		assertTrue(CrossedTraversalGoal.distantPillarDestinationCompatible(planned, planned.west(8), pillar));
		assertFalse(CrossedTraversalGoal.distantPillarDestinationCompatible(planned, planned.west(9), pillar));
		assertFalse(CrossedTraversalGoal.distantPillarDestinationCompatible(planned, planned.down(5), pillar));
		assertFalse(CrossedTraversalGoal.distantPillarDestinationCompatible(planned, source.west().up(7), pillar));
		assertFalse(CrossedTraversalGoal.distantPillarDestinationCompatible(planned, drift,
				action(ActionType.BREAK, source.up(2), source, source.up())));
		assertFalse(CrossedTraversalGoal.distantPillarDestinationCompatible(planned, drift,
				action(ActionType.PILLAR_UP, source, source, source.up().east())));
	}

	@Test
	void movingCanopyRunnerDoesNotCancelRelevantExactLateralStep() {
		// Captured from the 2026-11-07 dark forest: PLACE_STEP reached WINDUP 3/4
		// at tick 231, then a two-cell runner shift canceled its exact claim.
		BlockPos source = new BlockPos(-301, 65, -299);
		BlockPos support = source.north();
		TerrainAction step = action(ActionType.PLACE_STEP, support, source, support.up());
		BlockPos planned = new BlockPos(-299, 71, -300);
		BlockPos moved = new BlockPos(-299, 72, -302);
		assertFalse(CrossedTraversalGoal.locallyRelevantConstructionDestination(planned, moved, step),
				"ordinary construction retention correctly rejects more than one cell of target drift");
		assertTrue(CrossedTraversalGoal.locallyRelevantMovingPlayerStepDestination(planned, moved, step),
				"same-player canopy movement must not erase a still-useful initialized step windup");
		assertFalse(CrossedTraversalGoal.locallyRelevantMovingPlayerStepDestination(
				planned, planned.north(5), step), "runner outside the bounded region retires the step");
		assertFalse(CrossedTraversalGoal.locallyRelevantMovingPlayerStepDestination(
				planned, new BlockPos(-301, 66, -301), step), "a player descending to the step retires it");
		assertFalse(CrossedTraversalGoal.locallyRelevantMovingPlayerStepDestination(
				new BlockPos(-300, 68, -299), new BlockPos(-300, 68, -297), step),
				"a step no closer to the remaining runner position must be abandoned");
		BlockPos eastSource = new BlockPos(0, 64, 0);
		TerrainAction eastStep = action(ActionType.PLACE_STEP, eastSource.east(),
				eastSource, eastSource.east().up());
		assertFalse(CrossedTraversalGoal.locallyRelevantMovingPlayerStepDestination(
				new BlockPos(2, 70, 0), new BlockPos(-2, 70, 0), eastStep),
				"height gain alone cannot justify a step after the runner reverses behind its source");
		assertFalse(CrossedTraversalGoal.locallyRelevantMovingPlayerStepDestination(
				planned, moved, action(ActionType.PLACE_BRIDGE, support, source, support.up())),
				"bridge actions cannot inherit the lateral step rule");
		assertFalse(CrossedTraversalGoal.locallyRelevantMovingPlayerStepDestination(
				planned, moved, action(ActionType.PLACE_STEP, support, source, source.east().up())),
				"a malformed action must not retain exact terrain authority");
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
