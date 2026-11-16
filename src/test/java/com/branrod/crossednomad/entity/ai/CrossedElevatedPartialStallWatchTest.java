package com.branrod.crossednomad.entity.ai;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.UUID;

import org.junit.jupiter.api.Test;

import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

final class CrossedElevatedPartialStallWatchTest {
	private static final UUID PLAYER = UUID.fromString("00000000-0000-0000-0000-0000000000f1");
	private static final UUID OTHER = UUID.fromString("00000000-0000-0000-0000-0000000000f2");
	private static final Vec3d PLAYER_ON_CROWN = new Vec3d(2.5D, 72.0D, 2.5D);
	private static final BlockPos PARTIAL_BELOW_CROWN = new BlockPos(3, 66, 2);

	private static boolean probe(CrossedElevatedPartialStallWatch watch, UUID id, Vec3d actor,
			Vec3d target, BlockPos terminal, long now) {
		return watch.rejectLowerPartial(id, actor, target, terminal, 5, terminal.getY(), now);
	}

	@Test
	void repeatedlyFailedShortLowerPathsUnderVeryHighCanopyRetainEightyTickGrace() {
		CrossedElevatedPartialStallWatch watch = new CrossedElevatedPartialStallWatch();
		Vec3d low = new Vec3d(2.5D, 65.0D, 2.5D);
		// Even eight blocks overhead must not invent a failure prematurely:
		// no live A/B evidence established an earlier safe grace cutoff.
		for (int tick = 0; tick < 80; tick += 10) {
			assertFalse(probe(watch, PLAYER, low, new Vec3d(2.5D, 73.0D, 2.5D),
					PARTIAL_BELOW_CROWN, tick));
		}
		assertTrue(probe(watch, PLAYER, low, new Vec3d(2.5D, 73.0D, 2.5D),
					PARTIAL_BELOW_CROWN, 80L),
					"repeated certified lower partials may first count as stalled after the original 80 ticks");
		assertTrue(watch.consumeNewStall(), "first early veto still requires a fresh failure epoch");
		assertFalse(watch.consumeNewStall(), "the veto is not another terrain permission");
	}

	@Test
	void movingHighRunnerBeyondEightHorizontalBlocksCannotEraseRealGroundedPlateau() {
		CrossedElevatedPartialStallWatch watch = new CrossedElevatedPartialStallWatch();
		Vec3d actor = new Vec3d(7.5D, 65.0D, 3.5D);
		BlockPos lowerEndpoint = new BlockPos(8, 65, 3);
		for (int tick = 0; tick < 80; tick += 10) {
			Vec3d movingRunner = new Vec3d(16.5D + tick * 0.065D, 72.0D, 7.5D);
			assertFalse(watch.rejectLowerPartial(
					PLAYER, actor, movingRunner, lowerEndpoint, 5, lowerEndpoint.getY(), tick),
					"still approaching a real elevated target deserves the complete 80-tick grace");
		}
		Vec3d runnerAt80 = new Vec3d(16.5D + 80 * 0.065D, 72.0D, 7.5D);
		assertTrue(watch.rejectLowerPartial(
				PLAYER, actor, runnerAt80, lowerEndpoint, 5, lowerEndpoint.getY(), 80L),
				"the real runner's 9-17-block horizontal arc cannot reset an 80-tick no-ascent witness");
		assertTrue(watch.consumeNewStall());
		assertTrue(watch.suppressesHorizontalProgress(
				PLAYER, actor, runnerAt80, true, 80L));
		assertFalse(watch.suppressesHorizontalProgress(
				PLAYER, actor, runnerAt80.add(8.0D, 0.0D, 0.0D), true, 81L),
				"an abrupt target move still invalidates stale elevated terrain evidence");
		assertFalse(watch.rejectLowerPartial(
				OTHER, actor, runnerAt80, lowerEndpoint, 5, lowerEndpoint.getY(), 82L),
				"a different player cannot inherit the previous pursuit's stalled partial");
	}

	@Test
	void visiblyMovingSevenBlockHighCanopyRunnerRetainsOriginalGrace() {
		CrossedElevatedPartialStallWatch watch = new CrossedElevatedPartialStallWatch();
		Vec3d low = new Vec3d(2.5D, 65.0D, 2.5D);
		for (int tick = 0; tick <= 40; tick += 10) {
			Vec3d runner = new Vec3d(2.5D + tick * 0.035D, 72.0D, 2.5D);
			assertFalse(probe(watch, PLAYER, low, runner, PARTIAL_BELOW_CROWN, tick));
		}
		assertFalse(probe(watch, PLAYER, low, new Vec3d(4.25D, 72.0D, 2.5D),
					PARTIAL_BELOW_CROWN, 50L),
					"a seven-block target keeps the old 80-tick grace for ordinary safe detours");
		for (int tick = 60; tick < 80; tick += 10) {
			assertFalse(probe(watch, PLAYER, low, new Vec3d(2.5D + tick * 0.035D, 72.0D, 2.5D),
						PARTIAL_BELOW_CROWN, tick));
		}
		assertTrue(probe(watch, PLAYER, low, new Vec3d(5.3D, 72.0D, 2.5D),
				PARTIAL_BELOW_CROWN, 80L));
		assertTrue(watch.consumeNewStall());
	}

	@Test
	void visiblyMovingEightBlockHighCanopyRunnerRetainsOriginalGrace() {
		CrossedElevatedPartialStallWatch watch = new CrossedElevatedPartialStallWatch();
		Vec3d low = new Vec3d(2.5D, 65.0D, 2.5D);
		for (int tick = 0; tick < 80; tick += 10) {
			assertFalse(probe(watch, PLAYER, low,
					new Vec3d(2.5D + tick * 0.035D, 73.0D, 2.5D), PARTIAL_BELOW_CROWN, tick));
		}
		assertTrue(probe(watch, PLAYER, low, new Vec3d(5.3D, 73.0D, 2.5D),
				PARTIAL_BELOW_CROWN, 80L));
		assertTrue(watch.consumeNewStall());
	}

	@Test
	void moderateFourBlockCanopyAndActuallyAscendingPathKeepOriginalGrace() {
		CrossedElevatedPartialStallWatch watch = new CrossedElevatedPartialStallWatch();
		Vec3d actor = new Vec3d(2.5D, 65.0D, 2.5D);
		Vec3d moderate = new Vec3d(2.5D, 69.0D, 2.5D);
		for (int tick = 0; tick <= 70; tick += 10) {
			assertFalse(probe(watch, PLAYER, actor, moderate,
					new BlockPos(2, 65, 2), tick), "a modestly elevated target may need a ground detour");
		}
		assertTrue(probe(watch, PLAYER, actor, moderate, new BlockPos(2, 65, 2), 80L));
		assertFalse(watch.rejectLowerPartial(PLAYER, actor, new Vec3d(2.5D, 73.0D, 2.5D),
					new BlockPos(2, 66, 2), 5, 70, 90L),
				"a truly rising route must remain usable even after earlier lower stalls");
	}

	@Test
	void repeatedLateralPathsBelowAnElevatedRunnerStopBeingAcceptedOnlyAfterLongPlateau() {
		CrossedElevatedPartialStallWatch watch = new CrossedElevatedPartialStallWatch();
		for (int tick = 0; tick < 80; tick += 5) {
			Vec3d moving = new Vec3d(2.5D + (tick % 4) * 0.2D, 65.0D, 1.5D);
			assertFalse(probe(watch, PLAYER, moving, PLAYER_ON_CROWN,
					PARTIAL_BELOW_CROWN, tick), "legitimate approach gets an 80-tick grace window");
		}
		assertTrue(probe(watch, PLAYER, new Vec3d(2.9D, 65.0D, 3.5D),
				PLAYER_ON_CROWN, PARTIAL_BELOW_CROWN, 80L));
		assertTrue(watch.suppressesHorizontalProgress(PLAYER, new Vec3d(2.9D, 65.0D, 3.5D),
				PLAYER_ON_CROWN, true, 80L), "lateral looping must no longer erase certified fresh failures");
	}

	@Test
	void oneCardinalCellMovingRunnerFrontierCountsAsSameLongStalledLowerApproach() {
		CrossedElevatedPartialStallWatch watch = new CrossedElevatedPartialStallWatch();
		Vec3d originalBody = new Vec3d(2.5D, 65.0D, 2.5D);
		BlockPos a = new BlockPos(3, 66, 2);
		BlockPos b = a.east();
		assertTrue(CrossedElevatedPartialStallWatch.sameShortLowerFrontier(a, b));
		assertFalse(CrossedElevatedPartialStallWatch.sameShortLowerFrontier(a, a.east(2)));
		assertFalse(CrossedElevatedPartialStallWatch.sameShortLowerFrontier(a, a.up()));
		assertFalse(CrossedElevatedPartialStallWatch.sameShortLowerFrontier(a, a.east().south()));
		for (int tick = 0; tick < 80; tick += 10) {
			Vec3d runner = PLAYER_ON_CROWN.add((tick % 40) / 10.0D * 0.3D, 0.0D, 0.0D);
			assertFalse(probe(watch, PLAYER, originalBody, runner,
					tick % 20 == 0 ? a : b, tick),
					"one-block oscillation cannot shortcut the 80-tick observation period");
		}
		assertTrue(probe(watch, PLAYER, originalBody, PLAYER_ON_CROWN, a, 80L),
				"alternating adjacent endpoints still document one real-height plateau");
		assertTrue(watch.consumeNewStall());
		assertFalse(probe(watch, PLAYER, originalBody.add(0.0D, 1.0D, 0.0D),
					PLAYER_ON_CROWN, b, 90L), "a genuine ascent resets even adjacent terminal evidence");
	}

	@Test
	void farAndVerticalFrontierChurnNeverBecomesArtificialTerrainFailure() {
		CrossedElevatedPartialStallWatch watch = new CrossedElevatedPartialStallWatch();
		Vec3d low = new Vec3d(2.5D, 65.0D, 2.5D);
		for (int tick = 0; tick <= 180; tick += 10) {
			BlockPos fresh = new BlockPos(3 + (tick / 10) * 3, 66 + (tick / 10) % 2, 2);
			assertFalse(probe(watch, PLAYER, low, PLAYER_ON_CROWN, fresh, tick));
		}
	}

	@Test
	void realAscentRetiresOldStallEvenIfPlayerStillHigher() {
		CrossedElevatedPartialStallWatch watch = new CrossedElevatedPartialStallWatch();
		Vec3d low = new Vec3d(2.0D, 65.0D, 2.0D);
		for (int tick = 0; tick < 80; tick += 10) {
			assertFalse(probe(watch, PLAYER, low, PLAYER_ON_CROWN, PARTIAL_BELOW_CROWN, tick));
		}
		assertTrue(probe(watch, PLAYER, low, PLAYER_ON_CROWN, PARTIAL_BELOW_CROWN, 80L));
		Vec3d up = low.add(0, 1.0D, 0);
		assertFalse(watch.suppressesHorizontalProgress(PLAYER, up, PLAYER_ON_CROWN, true, 81L));
		assertFalse(probe(watch, PLAYER, up, PLAYER_ON_CROWN, PARTIAL_BELOW_CROWN, 81L));
		assertFalse(probe(watch, PLAYER, up, PLAYER_ON_CROWN, PARTIAL_BELOW_CROWN, 160L));
	}

	@Test
	void safeAscendingPartialOrOrdinaryGroundPursuitIsNeverSuppressed() {
		CrossedElevatedPartialStallWatch watch = new CrossedElevatedPartialStallWatch();
		Vec3d low = new Vec3d(2.5D, 65.0D, 2.5D);
		assertFalse(probe(watch, PLAYER, low, PLAYER_ON_CROWN,
				new BlockPos(2, 71, 2), 0L));
		assertFalse(probe(watch, PLAYER, low, PLAYER_ON_CROWN,
				new BlockPos(2, 71, 2), 500L));
		assertFalse(probe(watch, PLAYER, low, new Vec3d(2.5D, 66.0D, 2.5D),
				PARTIAL_BELOW_CROWN, 800L));
		assertFalse(probe(watch, PLAYER, new Vec3d(30, 65, 2.5D), PLAYER_ON_CROWN,
				PARTIAL_BELOW_CROWN, 1000L), "a distant ground chase may have a legitimate detour");
	}

	@Test
	void targetSwitchAndExplicitClearDiscardExpiredElevationFailure() {
		CrossedElevatedPartialStallWatch watch = new CrossedElevatedPartialStallWatch();
		Vec3d low = new Vec3d(2.5D, 65.0D, 2.5D);
		for (int tick = 0; tick < 80; tick += 10) {
			assertFalse(probe(watch, PLAYER, low, PLAYER_ON_CROWN, PARTIAL_BELOW_CROWN, tick));
		}
		assertTrue(probe(watch, PLAYER, low, PLAYER_ON_CROWN, PARTIAL_BELOW_CROWN, 80L));
		assertFalse(watch.suppressesHorizontalProgress(OTHER, low, PLAYER_ON_CROWN, true, 80L));
		assertFalse(probe(watch, OTHER, low, PLAYER_ON_CROWN, PARTIAL_BELOW_CROWN, 81L));
		watch.clear();
		assertFalse(probe(watch, OTHER, low, PLAYER_ON_CROWN, PARTIAL_BELOW_CROWN, 200L));
	}

	@Test
	void isolatedLateProbeAndLongDetourCannotTurnUnknownIntoFailure() {
		CrossedElevatedPartialStallWatch watch = new CrossedElevatedPartialStallWatch();
		Vec3d low = new Vec3d(2.5D, 65.0D, 2.5D);
		assertFalse(probe(watch, PLAYER, low, PLAYER_ON_CROWN, PARTIAL_BELOW_CROWN, 0L));
		assertFalse(probe(watch, PLAYER, low, PLAYER_ON_CROWN, PARTIAL_BELOW_CROWN, 80L),
				"two isolated snapshots do not certify sustained failure");
		for (int tick = 90; tick <= 200; tick += 10) {
			assertFalse(watch.rejectLowerPartial(PLAYER, low, PLAYER_ON_CROWN,
					PARTIAL_BELOW_CROWN, 20, PARTIAL_BELOW_CROWN.getY(), tick),
					"a long partial path toward a far stair entrance must remain usable");
		}
	}

	@Test
	void unreachedFutureHighNodeCannotHideEightyTicksOfGroundedHeightStagnation() {
		CrossedElevatedPartialStallWatch watch = new CrossedElevatedPartialStallWatch();
		Vec3d low = new Vec3d(2.5D, 65.0D, 2.5D);
		for (int tick = 0; tick < 80; tick += 10) {
			assertFalse(watch.rejectLowerPartial(PLAYER, low, PLAYER_ON_CROWN,
					PARTIAL_BELOW_CROWN, 6, 68, tick),
					"a fresh safe rising suffix still receives the original full grace window");
		}
		assertTrue(watch.rejectLowerPartial(PLAYER, low, PLAYER_ON_CROWN,
				PARTIAL_BELOW_CROWN, 6, 68, 80L),
				"an UNREACHED high node must not mask a sustained real Y plateau");
		assertTrue(watch.consumeNewStall(), "new veto still resets old mutation escalation");
		// Actual grounded ascent, unlike a future path node, retires stale evidence.
		assertFalse(watch.rejectLowerPartial(PLAYER, low.add(0, 1, 0), PLAYER_ON_CROWN,
				PARTIAL_BELOW_CROWN, 6, 68, 90L));
		assertFalse(watch.suppressesHorizontalProgress(
				PLAYER, low.add(0, 1, 0), PLAYER_ON_CROWN, true, 90L));
	}

	@Test
	void staleWitnessExpiresAndSameTargetCanceledExactWorkPreservesOnlyHistory() {
		CrossedElevatedPartialStallWatch watch = new CrossedElevatedPartialStallWatch();
		Vec3d low = new Vec3d(2.5D, 65.0D, 2.5D);
		for (int tick = 0; tick < 80; tick += 10) {
			probe(watch, PLAYER, low, PLAYER_ON_CROWN, PARTIAL_BELOW_CROWN, tick);
		}
		assertTrue(probe(watch, PLAYER, low, PLAYER_ON_CROWN, PARTIAL_BELOW_CROWN, 80L));
		for (int tick = 81; tick <= 120; tick++) {
			watch.pauseForExactTask(tick);
			assertFalse(watch.suppressesHorizontalProgress(PLAYER, low, PLAYER_ON_CROWN, true, tick),
					"an active exact task cannot inherit recovery authorization");
		}
		assertFalse(probe(watch, PLAYER, low, PLAYER_ON_CROWN, PARTIAL_BELOW_CROWN, 121L),
				"the first post-task path cannot inherit earlier duplicate evidence");
		assertFalse(probe(watch, PLAYER, low, PLAYER_ON_CROWN, PARTIAL_BELOW_CROWN, 131L));
		assertFalse(probe(watch, PLAYER, low, PLAYER_ON_CROWN, PARTIAL_BELOW_CROWN, 141L));
		assertTrue(probe(watch, PLAYER, low, PLAYER_ON_CROWN, PARTIAL_BELOW_CROWN, 151L),
				"four genuinely fresh repeated lower partials may restore the paused witness");
		assertFalse(watch.suppressesHorizontalProgress(PLAYER, low, PLAYER_ON_CROWN, true, 180L),
				"without a recent fresh path, stale failure must automatically expire");
	}

	@Test
	void historicalRepeatedTerminalsExpireBeforeUnrelatedNovelPartials() {
		CrossedElevatedPartialStallWatch watch = new CrossedElevatedPartialStallWatch();
		Vec3d low = new Vec3d(2.5D, 65.0D, 2.5D);
		for (int tick = 0; tick <= 20; tick += 10) {
			assertFalse(probe(watch, PLAYER, low, PLAYER_ON_CROWN, PARTIAL_BELOW_CROWN, tick));
		}
		for (int tick = 30; tick <= 180; tick += 10) {
			BlockPos newDestination = new BlockPos(tick, 66, tick + 1);
			boolean veto = probe(watch, PLAYER, low, PLAYER_ON_CROWN, newDestination, tick);
			if (tick >= 130) {
				assertFalse(veto,
						"old duplicates can never authorize a late FAILED probe once no longer recent");
			}
		}
	}

	@Test
	void firstVetoRequiresTwoLaterIndependentFreshFailureProbesBeforeEscalation() {
		CrossedElevatedPartialStallWatch watch = new CrossedElevatedPartialStallWatch();
		TraversalEscalation escalation = new TraversalEscalation();
		Vec3d low = new Vec3d(2.5D, 65.0D, 2.5D);
		// An older 32-tick physical obstruction must NOT make the FIRST veto
		// authorize a mutation. The new vertical gate has its own start epoch.
		escalation.observeProgress(0L, true, false);
		for (int tick = 0; tick < 80; tick += 10) {
			assertFalse(probe(watch, PLAYER, low, PLAYER_ON_CROWN, PARTIAL_BELOW_CROWN, tick));
			escalation.observeProgress(tick, true, false);
		}
		assertTrue(probe(watch, PLAYER, low, PLAYER_ON_CROWN, PARTIAL_BELOW_CROWN, 80L));
		assertTrue(watch.consumeNewStall(), "one-time first veto must reset older obstruction evidence");
		escalation.reset();
		escalation.recordFreshProbe(80, TraversalEscalation.Probe.FAILED);
		assertFalse(escalation.isConfirmed(), "mature pre-gate obstruction cannot certify first new failure");
		assertTrue(probe(watch, PLAYER, low, PLAYER_ON_CROWN, PARTIAL_BELOW_CROWN, 90L));
		assertFalse(watch.consumeNewStall(), "only the first veto resets the fresh-failure window");
		escalation.observeProgress(90, false, false);
		escalation.recordFreshProbe(90, TraversalEscalation.Probe.FAILED);
		assertTrue(escalation.isConfirmed(), "only a SECOND fresh failed route probe can confirm escalation");
	}

	@Test
	void horizontalTeleportDiscardsOldStallBeforeNextAdmittedProbe() {
		CrossedElevatedPartialStallWatch watch = new CrossedElevatedPartialStallWatch();
		Vec3d low = new Vec3d(2.5D, 65.0D, 2.5D);
		for (int tick = 0; tick < 80; tick += 10) {
			assertFalse(probe(watch, PLAYER, low, PLAYER_ON_CROWN, PARTIAL_BELOW_CROWN, tick));
		}
		assertTrue(probe(watch, PLAYER, low, PLAYER_ON_CROWN, PARTIAL_BELOW_CROWN, 80L));
		assertFalse(watch.suppressesHorizontalProgress(PLAYER, low,
				PLAYER_ON_CROWN.add(8.0D, 0.0D, 0.0D), true, 81L),
				"same UUID does not preserve a stale plateau across a rapid horizontal teleport");
		assertFalse(probe(watch, PLAYER, low, PLAYER_ON_CROWN, PARTIAL_BELOW_CROWN, 82L));
	}

	@Test
	void transientJumpApexCannotClaimLastingGroundedAscent() {
		CrossedElevatedPartialStallWatch watch = new CrossedElevatedPartialStallWatch();
		Vec3d low = new Vec3d(2.5D, 65.0D, 2.5D);
		for (int tick = 0; tick < 80; tick += 10) {
			assertFalse(probe(watch, PLAYER, low, PLAYER_ON_CROWN, PARTIAL_BELOW_CROWN, tick));
		}
		assertTrue(probe(watch, PLAYER, low, PLAYER_ON_CROWN, PARTIAL_BELOW_CROWN, 80L));
		assertTrue(watch.suppressesHorizontalProgress(PLAYER, low.add(0.0D, 1.25D, 0.0D),
				PLAYER_ON_CROWN, false, 81L), "airborne Y gain is not a safe committed ascent");
		assertTrue(watch.suppressesHorizontalProgress(PLAYER, low.add(0.0D, 3.5D, 0.0D),
				PLAYER_ON_CROWN, false, 82L),
				"a jump apex near the player cannot impersonate grounded vertical arrival");
		assertTrue(watch.suppressesHorizontalProgress(PLAYER, low, PLAYER_ON_CROWN, true, 86L),
				"falling back to the same ground stand retains the valid plateau witness");
		assertTrue(probe(watch, PLAYER, low, PLAYER_ON_CROWN, PARTIAL_BELOW_CROWN, 90L));
		assertFalse(watch.suppressesHorizontalProgress(PLAYER, low.add(0.0D, 1.0D, 0.0D),
				PLAYER_ON_CROWN, true, 91L), "settled, grounded ascent must retire the old stall");
	}
}
