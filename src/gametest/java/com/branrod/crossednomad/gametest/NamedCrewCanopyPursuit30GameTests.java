package com.branrod.crossednomad.gametest;

import java.util.ArrayDeque;
import java.util.Comparator;

import com.branrod.crossednomad.entity.NamedCrewCrossedEntity;
import com.branrod.crossednomad.entity.ai.CrossedTraversalGoal;
import com.branrod.crossednomad.registry.ModEntities;

import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.Blocks;
import net.minecraft.block.LeavesBlock;
import net.minecraft.block.SlabBlock;
import net.minecraft.block.enums.SlabType;
import net.minecraft.entity.MovementType;
import net.minecraft.server.world.ChunkTicketType;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.GameMode;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Fifteen independent physical Named Crew pursuit trials. Each trial follows a real
 * live Survival target through normal traversal, measures its actual trajectory,
 * and reports proximity separately from objective pass/fail.
 *
 * <p>The mock runner receives bounded, collision-resolved {@code MovementType.SELF}
 * movement on real supported blocks. After its initial spawn neither actor is
 * repositioned or forced grounded; the Named's AI and physics own every chase step.
 */
public final class NamedCrewCanopyPursuit30GameTests implements FabricGameTest {
	private static final String ARENA = "crossed_nomad_gametest:large_empty";
	private static final Logger LOGGER = LoggerFactory.getLogger(NamedCrewCanopyPursuit30GameTests.class);
	private static final ChunkTicketType<ChunkPos> TEST_TICKET = ChunkTicketType.create(
			"named_crew_pursuit30", Comparator.comparingLong(ChunkPos::toLong), 600);
	private static final double RUNNER_MAX_PACE = 0.15D;
	private static final double RUNNER_MAX_OBSERVED_HORIZONTAL_STEP = 0.20D;
	private static final double RUNNER_MAX_OBSERVED_VERTICAL_STEP = 0.65D;
	private static final int MAX_RUNNER_AIRBORNE_STREAK = 7;
	private static final int PURSUIT_WINDOW_TICKS = 40;

	private record ChaseFrame(Vec3d actor, Vec3d runner, double distance, long tick) { }

	private enum Case {
		OAK_ASCENT, TWIN_TREE_ASCENT, STRAIGHT_GAP, DIAGONAL_GAP, THREE_CROWNS,
		ZIGZAG_CROWNS, MOVING_CROWN_RUNNER, HIGH_CROWN_REVERSAL, LATERAL_CUTBACK,
		TRUNK_DETOUR, FOLIAGE_DETOUR, DESCENDING_RIDGE, CLIFF_SWITCHBACK,
		INTERRUPTED_BUILD, DESTROYED_SUPPORT
	}

	/** Concrete per-test thresholds; distances are unsquared world blocks. */
	private record Contract(Vec3d spawn, Vec3d target, int finishTick, double minClosing,
			double minTravel, double maxFinalDistance, int maxStall, double safeFeetY,
			int minNearSixSamples, int minAirborneTicks, boolean terrainAllowed,
			boolean requireContact, double minPostChangeClosing) { }

	private static final class Evidence {
		Vec3d previous;
		Vec3d runnerSpawn;
		Vec3d runnerPrevious;
		Vec3d runnerPhaseOrigin;
		Vec3d actorPhaseOrigin;
		double runnerTravel;
		double runnerLateTravel;
		double runnerFinal20Travel;
		int runnerLateActiveTicks;
		double runnerPreTurnEast;
		double runnerPostTurnWest;
		double runnerPhaseTravel;
		double runnerPhaseDisplacement;
		double runnerMaxStep;
		double runnerMaxVerticalStep;
		double runnerFinalX;
		double runnerFinalY;
		double runnerFinalZ;
		double postPhaseNorthwardActorGain;
		int runnerAirborneTicks;
		int runnerCurrentAirborneStreak;
		int runnerMaxAirborneStreak;
		boolean runnerPhysicallyChanged;
		boolean runnerPhysicallyReversed;
		boolean runnerCrossedOpenedBridge;
		boolean runnerSteppedUp;
		boolean runnerReachedUpperCrown;
		double startingDistance;
		double closestDistance = Double.POSITIVE_INFINITY;
		double currentDistance;
		double actualHorizontalTravel;
		double pursuerDrivenClosing;
		double pursuerDrivenSignedClosing;
		int productive40TickWindows;
		double best40TickNetClosing;
		double best40TickActorGain;
		final ArrayDeque<ChaseFrame> allFrames = new ArrayDeque<>();
		double greatestStartDisplacement;
		double peakX = Double.NEGATIVE_INFINITY;
		double finalX;
		double finalZ;
		double peakY = Double.NEGATIVE_INFINITY;
		double lowestY = Double.POSITIVE_INFINITY;
		double peakZ = Double.NEGATIVE_INFINITY;
		double lowestZ = Double.POSITIVE_INFINITY;
		int samples;
		int nearSix;
		int postChangeNearSix;
		int postChangeContact;
		int airborne;
		int groundedOnFarBank;
		boolean sourceCrownSupported;
		boolean firstGapAirborne;
		boolean secondGapAirborne;
		boolean landedFirstCrown;
		boolean landedSecondCrown;
		boolean firstDescentStand;
		boolean secondDescentStand;
		boolean thirdDescentStand;
		int pendingDropTick = -1;
		double pendingDropFromY;
		int oneStepDropStarts;
		int oneStepDropLandings;
		int maxDropPendingTicks;
		int currentStall;
		int maximumStall;
		int budgetAtChange = -1;
		boolean detoured;
		boolean changed;
		boolean removedSupport;
		long changeTick = -1L;
		double phaseStartDistance;
		double phaseClosestDistance = Double.POSITIVE_INFINITY;
		double phaseTravel;
		double phaseSignedActorGain;
		double phasePositiveActorGain;
		double phaseMaxDistance;
		double phaseClosestAfterMax = Double.POSITIVE_INFINITY;
		int phaseTailWindows;
		int phaseClosingWindows;
		final ArrayDeque<ChaseFrame> phaseFrames = new ArrayDeque<>();

		String metrics(String id, NamedCrewCrossedEntity named) {
			return "id=" + id + " samples=" + samples + " near6=" + nearSix
					+ " near6Fraction=" + String.format(java.util.Locale.ROOT, "%.4f", samples == 0 ? 0 : (double) nearSix / samples)
					+ " postNear6=" + postChangeNearSix
						+ " postContact=" + postChangeContact
					+ " startDist=" + fmt(startingDistance) + " bestDist=" + fmt(closestDistance)
					+ " closing=" + fmt(startingDistance - closestDistance)
					+ " actorClosing=" + fmt(pursuerDrivenClosing)
						+ " actorSigned=" + fmt(pursuerDrivenSignedClosing)
						+ " productive40=" + productive40TickWindows
						+ " best40Net=" + fmt(best40TickNetClosing)
						+ " best40Actor=" + fmt(best40TickActorGain)
					+ " finalDist=" + fmt(currentDistance)
					+ " runnerTravel=" + fmt(runnerTravel)
					+ " runnerPhaseTravel=" + fmt(runnerPhaseTravel)
						+ " runnerLateTravel=" + fmt(runnerLateTravel)
						+ " runnerLast20=" + fmt(runnerFinal20Travel)
						+ " runnerLateActive=" + runnerLateActiveTicks
					+ " runnerPhaseDisp=" + fmt(runnerPhaseDisplacement)
					+ " runnerMaxStep=" + fmt(runnerMaxStep)
					+ " runnerMaxDy=" + fmt(runnerMaxVerticalStep)
					+ " runnerAir=" + runnerAirborneTicks
					+ " runnerMaxAirStreak=" + runnerMaxAirborneStreak
					+ " runnerX=" + fmt(runnerFinalX)
					+ " runnerY=" + fmt(runnerFinalY)
					+ " runnerZ=" + fmt(runnerFinalZ)
					+ " runnerPreEast=" + fmt(runnerPreTurnEast)
					+ " runnerPostWest=" + fmt(runnerPostTurnWest)
					+ " runnerMoved=" + runnerPhysicallyChanged
					+ " runnerReversed=" + runnerPhysicallyReversed
					+ " runnerBridge=" + runnerCrossedOpenedBridge
					+ " runnerStep=" + runnerSteppedUp
					+ " runnerUpper=" + runnerReachedUpperCrown
					+ " travel=" + fmt(actualHorizontalTravel)
					+ " displacement=" + fmt(greatestStartDisplacement)
					+ " postClosing=" + fmt(changed ? phaseStartDistance - phaseClosestDistance : 0.0)
						+ " postSignedActorGain=" + fmt(phaseSignedActorGain)
						+ " postPositiveActorGain=" + fmt(phasePositiveActorGain)
						+ " postMaxGap=" + fmt(phaseMaxDistance)
						+ " postReclosed=" + fmt(changed ? phaseMaxDistance - phaseClosestAfterMax : 0.0D)
						+ " postTail40=" + phaseTailWindows
						+ " postClosing40=" + phaseClosingWindows
					+ " postTravel=" + fmt(phaseTravel)
						+ " postNorthActor=" + fmt(postPhaseNorthwardActorGain)
						+ " oneStepDrops=" + oneStepDropLandings + "/" + oneStepDropStarts
						+ " maxDropPending=" + maxDropPendingTicks
					+ " maxStall=" + maximumStall + " airborne=" + airborne
						+ " farLandings=" + groundedOnFarBank
						+ " gapAirborne=" + firstGapAirborne + "," + secondGapAirborne
					+ " descentStands=" + (firstDescentStand ? 1 : 0)
					+ (secondDescentStand ? 1 : 0) + (thirdDescentStand ? 1 : 0)
						+ " peakX=" + fmt(peakX) + " finalZ=" + fmt(finalZ)
						+ " peakY=" + fmt(peakY)
					+ " lowY=" + fmt(lowestY) + " peakZ=" + fmt(peakZ)
					+ " lowZ=" + fmt(lowestZ) + " detour=" + detoured
					+ " targetChanged=" + changed + " supportRemoved=" + removedSupport
					+ " construction=" + named.getTraversalGoal().getConstructionStarts()
					+ " breaches=" + named.getTraversalGoal().getBreachStarts()
					+ " budget=" + named.getBuildBlocksAvailable();
		}
	}

	private static String fmt(double value) {
		return String.format(java.util.Locale.ROOT, "%.3f", value);
	}

	private static String tracePosition(Vec3d point) {
		return fmt(point.x) + "," + fmt(point.y) + "," + fmt(point.z);
	}

	/**
	 * A narrow volume immediately BELOW the entire collision box's feet. This
	 * accepts genuine partial edge footing, but never counts air or an adjacent
	 * solid wall at body height as a supported stand.
	 */
	private static boolean hasRealFootSupport(TestContext context,
			net.minecraft.entity.Entity actor) {
		Box body = actor.getBoundingBox();
		double inset = 0.01D;
		Box underside = new Box(body.minX + inset, body.minY - 0.13D,
				body.minZ + inset, body.maxX - inset, body.minY - 0.002D,
				body.maxZ - inset);
		return context.getWorld().getBlockCollisions(actor, underside).iterator().hasNext();
	}

	/** A real full-support collision surface one vertical block beneath the departing feet. */
	private static boolean hasOneLevelLowerLanding(TestContext context,
			net.minecraft.entity.Entity actor, double departingFeetY) {
		Box body = actor.getBoundingBox();
		double worldFeetY = context.getAbsolute(v(0.0D, departingFeetY, 0.0D)).y;
		Box landingTop = new Box(body.minX + 0.02D, worldFeetY - 1.11D,
				body.minZ + 0.02D, body.maxX - 0.02D,
				worldFeetY - 0.985D, body.maxZ - 0.02D);
		return context.getWorld().getBlockCollisions(actor, landingTop).iterator().hasNext();
	}

	/**
	 * Ground flags can be one tick stale as a body departs a terrace corner. Only
	 * admit that transitional state when a REAL collision shape exists exactly
	 * one level below the entire actor's landing footprint; require the entity
	 * to descend and stand on that level within 8 ticks, with no second skipped
	 * height and at most two stale grounded frames. Never forge the ground flag.
	 */
	private static String checkPhysicalOneBlockDescent(TestContext context, Case testCase,
			NamedCrewCrossedEntity named, Vec3d local, boolean hasSupport,
			long tick, Evidence evidence) {
		boolean descending = testCase == Case.DESCENDING_RIDGE
				|| testCase == Case.CLIFF_SWITCHBACK;
		if (!descending) {
			return named.isOnGround() && !hasSupport
					? "onGround without any overlapping support collision shape" : null;
		}
		if (evidence.pendingDropTick >= 0) {
			int elapsed = (int) (tick - evidence.pendingDropTick);
			evidence.maxDropPendingTicks = Math.max(evidence.maxDropPendingTicks, elapsed);
			if (local.y > evidence.pendingDropFromY + 0.10D
					|| local.y < evidence.pendingDropFromY - 1.30D) {
				return "unsafe vertical excursion during physical one-level descent";
			}
			if (named.isOnGround() && hasSupport) {
				if (elapsed > 0 && Math.abs(local.y - (evidence.pendingDropFromY - 1.0D)) <= 0.30D) {
					evidence.pendingDropTick = -1;
					evidence.oneStepDropLandings++;
					return null;
				}
				return "edge departure returned to unexpected elevation instead of lower supported step";
			}
			if (elapsed > 8) return "unsupported descent never landed on the required lower step";
			if (named.isOnGround() && elapsed > 2) return "onGround remained stale over a real unsupported edge";
			if (!hasOneLevelLowerLanding(context, named, evidence.pendingDropFromY)) {
				return "descent drifted off the real one-block-lower collision landing";
			}
			return null;
		}
		if (named.isOnGround() && !hasSupport) {
			if (!hasOneLevelLowerLanding(context, named, local.y)) {
				return "onGround without support or a real one-block-lower landing";
			}
			evidence.pendingDropTick = (int) tick;
			evidence.pendingDropFromY = local.y;
			evidence.oneStepDropStarts++;
		}
		return null;
	}

	/**
	 * Two distinct physical responses are meaningful after a runner cutback:
	 * closing a newly opened gap, or actively following a player who stays within
	 * contact distance throughout the change. Measure 40-tick actor motion in the
	 * same direction as runner motion to reject stationary or circular fake chases.
	 */
	private static void observePursuitWindow(Evidence evidence, Vec3d mob,
			Vec3d runner, double distance, long tick) {
		evidence.phaseFrames.addLast(new ChaseFrame(mob, runner, distance, tick));
		if (evidence.phaseFrames.size() > PURSUIT_WINDOW_TICKS + 1) {
			evidence.phaseFrames.removeFirst();
		}
		if (evidence.phaseFrames.size() < PURSUIT_WINDOW_TICKS + 1 || tick % 20L != 0L) {
			return;
		}
		ChaseFrame old = evidence.phaseFrames.peekFirst();
		Vec3d actorMotion = mob.subtract(old.actor());
		Vec3d runnerMotion = runner.subtract(old.runner());
		double actorTravel = actorMotion.horizontalLength();
		double runnerTravel = runnerMotion.horizontalLength();
		double directionDot = actorMotion.x * runnerMotion.x + actorMotion.z * runnerMotion.z;
		double signedNetClosing = old.distance() - distance;
		double namedGain = old.actor().distanceTo(runner) - distance;
		if (signedNetClosing >= 0.75D && namedGain >= 0.75D && actorTravel >= 1.0D) {
			evidence.phaseClosingWindows++;
		}
		if (old.distance() <= 3.0D && distance <= 3.0D
				&& actorTravel >= 1.0D && runnerTravel >= 1.5D
				&& directionDot >= 0.45D * actorTravel * runnerTravel) {
			evidence.phaseTailWindows++;
		}
	}

	private static void observeGlobalClosingWindow(Evidence evidence, Vec3d mob,
			Vec3d runner, double distance, long tick) {
		evidence.allFrames.addLast(new ChaseFrame(mob, runner, distance, tick));
		if (evidence.allFrames.size() > PURSUIT_WINDOW_TICKS + 1) {
			evidence.allFrames.removeFirst();
		}
		if (evidence.allFrames.size() < PURSUIT_WINDOW_TICKS + 1 || tick % 20L != 0L) {
			return;
		}
		ChaseFrame old = evidence.allFrames.peekFirst();
		double netClosing = old.distance() - distance;
		double actorGain = old.actor().distanceTo(runner) - distance;
		double actorDisplacement = mob.subtract(old.actor()).horizontalLength();
		evidence.best40TickNetClosing = Math.max(evidence.best40TickNetClosing, netClosing);
		evidence.best40TickActorGain = Math.max(evidence.best40TickActorGain, actorGain);
		if (netClosing >= 0.6D && actorGain >= 1.0D && actorDisplacement >= 1.2D) {
			evidence.productive40TickWindows++;
		}
	}

	@GameTest(templateName = ARENA, batchId = "pursuit30_oak_ascent", tickLimit = 620, required = true)
	public void naturalOakTrunkAscentEndsAtHighPlayer(TestContext context) {
		run(context, Case.OAK_ASCENT);
	}

	@GameTest(templateName = ARENA, batchId = "pursuit30_twin_tree", tickLimit = 680, required = true)
	public void chasesRelocatingPlayerToSecondHigherOak(TestContext context) {
		run(context, Case.TWIN_TREE_ASCENT);
	}

	@GameTest(templateName = ARENA, batchId = "pursuit30_straight_gap", tickLimit = 400, required = true)
	public void jumpsUnsupportedStraightCrownGapAndLands(TestContext context) {
		run(context, Case.STRAIGHT_GAP);
	}

	@GameTest(templateName = ARENA, batchId = "pursuit30_diagonal_gap", tickLimit = 470, required = true)
	public void jumpsDiagonalCrownOffsetWithRealLanding(TestContext context) {
		run(context, Case.DIAGONAL_GAP);
	}

	@GameTest(templateName = ARENA, batchId = "pursuit30_three_crowns", tickLimit = 550, required = true)
	public void crossesTwoSeparateLeafGapsBeforeIntercept(TestContext context) {
		run(context, Case.THREE_CROWNS);
	}

	@GameTest(templateName = ARENA, batchId = "pursuit30_zigzag_crowns", tickLimit = 580, required = true)
	public void alternatesBetweenOffsetCrownsWithoutFalling(TestContext context) {
		run(context, Case.ZIGZAG_CROWNS);
	}

	@GameTest(templateName = ARENA, batchId = "pursuit30_crown_runner", tickLimit = 430, required = true)
	public void closesOnContinuouslyMovingCrownRunner(TestContext context) {
		run(context, Case.MOVING_CROWN_RUNNER);
	}

	@GameTest(templateName = ARENA, batchId = "pursuit30_high_reversal", tickLimit = 480, required = true)
	public void turnsBackAcrossHighCrownAfterCutback(TestContext context) {
		run(context, Case.HIGH_CROWN_REVERSAL);
	}

	@GameTest(templateName = ARENA, batchId = "pursuit30_lateral_cutback", tickLimit = 500, required = true)
	public void reacquiresLateralRunnerAcrossWideTreeTop(TestContext context) {
		run(context, Case.LATERAL_CUTBACK);
	}

	@GameTest(templateName = ARENA, batchId = "pursuit30_trunk_detour", tickLimit = 470, required = true)
	public void physicallyDetoursAroundSolidTrunkBarrier(TestContext context) {
		run(context, Case.TRUNK_DETOUR);
	}

	@GameTest(templateName = ARENA, batchId = "pursuit30_foliage_detour", tickLimit = 510, required = true)
	public void avoidsObstructiveCanopyBoughsAndContinues(TestContext context) {
		run(context, Case.FOLIAGE_DETOUR);
	}

	@GameTest(templateName = ARENA, batchId = "pursuit30_descending_ridge", tickLimit = 460, required = true)
	public void descendsFourSupportedRidgeLevelsToRunner(TestContext context) {
		run(context, Case.DESCENDING_RIDGE);
	}

	@GameTest(templateName = ARENA, batchId = "pursuit30_cliff_switchback", tickLimit = 560, required = true)
	public void takesSupportedCliffSwitchbackInsteadOfDropping(TestContext context) {
		run(context, Case.CLIFF_SWITCHBACK);
	}

	@GameTest(templateName = ARENA, batchId = "pursuit30_build_interrupted", tickLimit = 650, required = true)
	public void abandonsUnneededGapBuildAfterRunnerReverses(TestContext context) {
		run(context, Case.INTERRUPTED_BUILD);
	}

	@GameTest(templateName = ARENA, batchId = "pursuit30_support_destroyed", tickLimit = 540, required = true)
	public void reroutesAroundDestroyedCrownSupport(TestContext context) {
		run(context, Case.DESTROYED_SUPPORT);
	}

	private static void run(TestContext context, Case testCase) {
		clearArena(context);
		Contract plan = createTerrainAndContract(context, testCase);
		var player = context.createMockPlayer(GameMode.SURVIVAL);
		NamedCrewCrossedEntity[] allocated = {null};
		try {
		player.setInvulnerable(true);
		spawnPlayer(context, player, plan.target());

		NamedCrewCrossedEntity named = context.spawnEntity(ModEntities.NAMED_CREW_CROSSED,
				new BlockPos((int) plan.spawn().x, (int) plan.spawn().y, (int) plan.spawn().z));
		allocated[0] = named;
		GameTestEntityAccess.restoreDefaultGoals(named);
		GameTestEntityAccess.clearTargetGoals(named);
		named.refreshPositionAndAngles(context.getAbsolute(plan.spawn()), -90.0F, 0.0F);
		named.setPersistent();
		named.setOnGround(true);
		named.refreshBuildBlockBudget();
		named.setTarget(player);
		CrossedTraversalGoal traversal = named.getTraversalGoal();
		int initialBudget = named.getBuildBlocksAvailable();

		Evidence evidence = new Evidence();
		evidence.previous = context.getRelative(named.getPos());
		evidence.startingDistance = evidence.previous.distanceTo(plan.target());
		evidence.runnerSpawn = context.getRelative(player.getPos());
		evidence.runnerPrevious = evidence.runnerSpawn;

		context.runAtEveryTick(() -> {
			try {
			long tick = context.getTick();
			if (testCase == Case.DESTROYED_SUPPORT && tick == 12L) {
				// Remove the previously viable direct route ahead of the pursuer.
				for (int x = 14; x <= 16; x++) {
					for (int z = 6; z <= 10; z++) {
						context.setBlockState(new BlockPos(x, 8, z), Blocks.AIR);
					}
				}
				evidence.removedSupport = true;
			}
			if (testCase == Case.INTERRUPTED_BUILD && !evidence.changed && tick >= 20L
					&& traversal.isConstructionActive()
					&& traversal.getDebugSummary().contains("WINDUP")) {
				// Real construction windup: a safe player-width crossing reopens.
				// The runner must traverse this actual bridge by collision movement
				// before its reversed position can affect chase evaluation.
				for (int x = 9; x <= 15; x++) {
					context.setBlockState(new BlockPos(x, 7, 7), Blocks.OAK_PLANKS);
				}
				markRunnerPhase(context, named, player, evidence, tick);
				evidence.budgetAtChange = named.getBuildBlocksAvailable();
			}
			if (!evidence.changed && ((testCase == Case.TWIN_TREE_ASCENT && tick >= 160L)
					|| (testCase == Case.MOVING_CROWN_RUNNER && tick >= 15L)
					|| (testCase == Case.HIGH_CROWN_REVERSAL && tick >= 105L)
					|| (testCase == Case.LATERAL_CUTBACK && tick >= 95L))) {
				markRunnerPhase(context, named, player, evidence, tick);
			}
			Vec3d goal = scriptedTarget(testCase, tick, evidence.changed);
			if (!moveAndCheckRunner(context, testCase, plan, player, goal, tick, evidence, named)) {
				return;
			}

			Vec3d mob = context.getRelative(named.getPos());
			Vec3d runner = context.getRelative(player.getPos());
			double distance = mob.distanceTo(runner);
				boolean physicalSupport = hasRealFootSupport(context, named);
				if (tick % 20L == 0L) {
					String route = traversal.getDebugSummary();
					LOGGER.info("PURSUIT30_TRACE id={} tick={} actorLocal={} runnerLocal={} gap={} "
							+ "actorGround={} actorSupport={} runnerGround={} runnerSupport={} "
							+ "phase={} targetIdentity={} construction={} breach={} route={}",
							testCase.name(), tick, tracePosition(mob), tracePosition(runner), fmt(distance),
							named.isOnGround(), physicalSupport, player.isOnGround(),
							hasRealFootSupport(context, player), evidence.changed,
							named.getTarget() == player, traversal.getConstructionStarts(),
							traversal.getBreachStarts(),
							route != null && route.length() <= 160 ? route : "(omitted: long summary)");
				}
			if (!named.isAlive() || !player.isAlive()) {
				fail(context, testCase, "pursuer or runner died during autonomous chase", evidence, named);
				return;
			}
				if (named.getTarget() != player || !named.isValidLiveTarget(player)) {
					fail(context, testCase, "Named lost the same live Survival player identity", evidence, named);
					return;
				}
			if (mob.y < plan.safeFeetY()) {
				fail(context, testCase, "unsafe fall or loss of supported crown: feet=" + mob, evidence, named);
				return;
			}
				String dropProblem = checkPhysicalOneBlockDescent(context, testCase,
						named, mob, physicalSupport, tick, evidence);
				if (dropProblem != null) {
					fail(context, testCase, dropProblem + ": " + mob, evidence, named);
				return;
			}
			Vec3d step = mob.subtract(evidence.previous);
			if (step.horizontalLengthSquared() > 2.25D || Math.abs(step.y) > 1.9D) {
				fail(context, testCase, "impossible one-tick mob displacement (teleport/unsafe fall): "
						+ evidence.previous + " -> " + mob, evidence, named);
				return;
			}
			double horizontalStep = step.horizontalLength();
			evidence.actualHorizontalTravel += horizontalStep;
			// Hold the current runner position fixed while comparing consecutive
			// Named poses. A runner cutback cannot manufacture this actor gain.
			double signedStepGain = evidence.previous.distanceTo(runner) - distance;
			evidence.pursuerDrivenClosing += Math.max(0.0D, signedStepGain);
			evidence.pursuerDrivenSignedClosing += signedStepGain;
			evidence.greatestStartDisplacement = Math.max(evidence.greatestStartDisplacement,
					mob.subtract(plan.spawn()).horizontalLength());
			evidence.currentDistance = distance;
			evidence.closestDistance = Math.min(evidence.closestDistance, distance);
			evidence.peakX = Math.max(evidence.peakX, mob.x);
			evidence.peakY = Math.max(evidence.peakY, mob.y);
			evidence.lowestY = Math.min(evidence.lowestY, mob.y);
			evidence.peakZ = Math.max(evidence.peakZ, mob.z);
			evidence.lowestZ = Math.min(evidence.lowestZ, mob.z);
			evidence.finalX = mob.x;
			evidence.finalZ = mob.z;
			evidence.samples++;
			observeGlobalClosingWindow(evidence, mob, runner, distance, tick);
			if (!named.isOnGround()) evidence.airborne++;
			if (distance <= 6.0D) evidence.nearSix++;
			if (distance > 6.0D && horizontalStep < 0.035D && Math.abs(step.y) < 0.035D) {
				evidence.currentStall++;
			} else {
				evidence.currentStall = 0;
			}
			evidence.maximumStall = Math.max(evidence.maximumStall, evidence.currentStall);

			if (!plan.terrainAllowed() && (named.getBuildBlocksAvailable() != initialBudget
					|| traversal.getConstructionStarts() != 0 || traversal.getBreachStarts() != 0)) {
				fail(context, testCase, "complete physical path triggered unnecessary construction/breaching",
						evidence, named);
				return;
			}
			if (named.getBuildBlocksAvailable() > initialBudget) {
				fail(context, testCase, "terrain action manufactured construction supplies", evidence, named);
				return;
			}
			if (evidence.changed && evidence.changeTick == tick) {
				evidence.phaseStartDistance = distance;
			}
			if (evidence.changed) {
				if (evidence.actorPhaseOrigin != null) {
					evidence.postPhaseNorthwardActorGain = Math.max(
							evidence.postPhaseNorthwardActorGain, mob.z - evidence.actorPhaseOrigin.z);
				}
					double signedActorGain = evidence.previous.distanceTo(runner) - distance;
					evidence.phaseSignedActorGain += signedActorGain;
					evidence.phasePositiveActorGain += Math.max(0.0D, signedActorGain);
					if (distance > evidence.phaseMaxDistance) {
						evidence.phaseMaxDistance = distance;
						evidence.phaseClosestAfterMax = distance;
					} else {
						evidence.phaseClosestAfterMax = Math.min(evidence.phaseClosestAfterMax, distance);
					}
				evidence.phaseClosestDistance = Math.min(evidence.phaseClosestDistance, distance);
				evidence.phaseTravel += horizontalStep;
				if (distance <= 6.0D) evidence.postChangeNearSix++;
					if (distance <= 2.5D) evidence.postChangeContact++;
					observePursuitWindow(evidence, mob, runner, distance, tick);
			}
			if (evidence.currentStall > plan.maxStall()) {
				fail(context, testCase, "prolonged stationary pursuit with distant live target", evidence, named);
				return;
			}

				observeMilestones(testCase, mob, named.isOnGround(), physicalSupport, evidence);
			if (testCase == Case.INTERRUPTED_BUILD && evidence.changed
					&& tick >= evidence.changeTick + 24L
					&& named.getBuildBlocksAvailable() < evidence.budgetAtChange) {
				fail(context, testCase, "obsolete gap construction spent blocks long after runner returned",
						evidence, named);
				return;
			}
			evidence.previous = mob;
			if (tick == plan.finishTick()) {
				if (evidence.pendingDropTick >= 0) {
					fail(context, testCase, "one-level descent never finished with a real grounded landing",
							evidence, named);
					return;
				}
				String fixtureIssue = checkRunnerFixture(testCase, evidence);
				if (fixtureIssue != null) {
					invalidFixture(context, testCase, fixtureIssue, evidence, named);
					return;
				}
				String rejection = checkOutcome(testCase, plan, evidence, named);
				if (rejection != null) {
					fail(context, testCase, rejection, evidence, named);
					return;
				}
				LOGGER.info("PURSUIT30_RESULT pass=true {}", evidence.metrics(testCase.name(), named));
				player.discard();
				named.discard();
				context.complete();
			}
			} catch (RuntimeException | AssertionError failure) {
				String message = failure.getMessage();
				if (message == null || !message.contains("PURSUIT30_")) {
					LOGGER.error("PURSUIT30_FAIL id={} unexpectedError={} {}", testCase.name(),
							failure.toString(), evidence.metrics(testCase.name(), named), failure);
				}
				try {
					named.discard();
				} finally {
					player.discard();
				}
				throw failure;
			}
		});
		} catch (RuntimeException | AssertionError setupFailure) {
			if (allocated[0] != null) {
				allocated[0].discard();
			}
			player.discard();
			throw setupFailure;
		}
	}

	private static String checkOutcome(Case testCase, Contract plan, Evidence stats,
			NamedCrewCrossedEntity named) {
		if (stats.startingDistance - stats.closestDistance < plan.minClosing())
			return "insufficient actual reduction in target distance";
		if (stats.pursuerDrivenClosing < plan.minClosing() * 0.75D)
			return "target movement created apparent closing without enough Named-driven approach";
		if (stats.productive40TickWindows == 0 || stats.pursuerDrivenSignedClosing < 0.5D)
			return "no actor-driven signed net pursuit progress over a real forty-tick window";
		if (stats.actualHorizontalTravel < plan.minTravel()
				|| stats.greatestStartDisplacement < Math.min(4.0D, plan.minTravel() * 0.5D))
			return "insufficient physical movement from spawn, regardless of reported near6";
		if (stats.currentDistance > plan.maxFinalDistance())
			return "failed to stay close to runner at scenario end";
		if (stats.nearSix < plan.minNearSixSamples())
			return "too few time samples within six blocks";
		if (stats.airborne < plan.minAirborneTicks())
			return "never took the required physical unsupported jump";
		if (plan.requireContact() && stats.closestDistance > 2.5D)
			return "failed physical contact-range interception";
		if (plan.minPostChangeClosing() > 0) {
			if (!stats.changed || stats.phaseTravel < 2.4D || stats.postChangeNearSix < 3) {
				return "no physical pursuit after changed runner objective";
			}
			boolean actualReinterception = stats.phaseStartDistance - stats.phaseClosestDistance
					>= plan.minPostChangeClosing()
					&& stats.phaseClosingWindows > 0;
			boolean continuousCloseChase = stats.phaseStartDistance < 3.0D
					&& stats.phasePositiveActorGain >= plan.minPostChangeClosing()
					&& stats.phaseSignedActorGain >= 0.75D
					&& stats.postChangeContact >= 8 && stats.phaseTailWindows > 0
					&& stats.currentDistance <= 2.5D;
			if (!actualReinterception && !continuousCloseChase) {
				return "changed-player chase neither reintercepted an opened gap nor maintained moving contact";
			}
			if (stats.phaseMaxDistance >= 3.5D && stats.phaseClosestAfterMax > 2.5D) {
				return "chase allowed a large new post-change gap without recovering contact";
			}
		}
		if (stats.maximumStall > plan.maxStall())
			return "maximum stall exceeded scenario bound";
		return switch (testCase) {
			case OAK_ASCENT -> stats.peakY >= 8.8D && stats.peakX >= 12.0D
					? null : "never climbed the real oak trunk to the runner crown";
			case TWIN_TREE_ASCENT -> stats.peakY >= 9.8D && stats.peakX >= 18.0D
					? null : "failed to ascend and pursue across the higher second tree";
			case STRAIGHT_GAP, DIAGONAL_GAP, THREE_CROWNS, ZIGZAG_CROWNS ->
					stats.sourceCrownSupported && stats.firstGapAirborne && stats.landedFirstCrown
					&& (testCase == Case.STRAIGHT_GAP || testCase == Case.DIAGONAL_GAP
							|| stats.secondGapAirborne && stats.landedSecondCrown)
					&& (testCase != Case.ZIGZAG_CROWNS || stats.detoured)
					? null : "missing ordered supported source, unsupported jump, or physical far-bank landing";
			case MOVING_CROWN_RUNNER -> stats.peakX >= 20.0D
					? null : "never caught up to moving crown runner's final section";
			case HIGH_CROWN_REVERSAL -> stats.peakX >= 11.0D
					&& stats.peakX - stats.finalX >= 4.0D
					? null : "failed sustained forward chase or physical directional reversal";
			case LATERAL_CUTBACK -> stats.peakX >= 18.0D
					&& stats.runnerPhaseDisplacement >= 4.0D
					&& stats.actorPhaseOrigin != null
					// A pursuer already north of the initial lane needs less
					// travel than one starting on the original z=5.5 lane;
					// both must make positive progress on the new course.
					&& stats.postPhaseNorthwardActorGain >= Math.min(3.0D,
							Math.max(1.0D, stats.runnerFinalZ - stats.actorPhaseOrigin.z - 1.3D))
					&& Math.abs(stats.finalZ - stats.runnerFinalZ) <= 1.30D
					&& stats.postChangeContact >= 8 && stats.phaseTailWindows >= 1
					&& stats.currentDistance <= 2.5D
					? null : "failed actor-driven northward reacquisition of the physical lateral runner";
			case TRUNK_DETOUR, FOLIAGE_DETOUR -> stats.detoured && stats.peakX >= 19.0D
					? null : "never physically rounded a solid obstruction";
			case DESCENDING_RIDGE -> stats.peakY >= 10.8D && stats.lowestY <= 8.4D
					&& stats.firstDescentStand && stats.secondDescentStand && stats.thirdDescentStand
					? null : "did not physically descend all four ridge elevations";
			case CLIFF_SWITCHBACK -> stats.peakY >= 11.8D && stats.lowestY <= 8.4D
					&& stats.detoured && stats.firstDescentStand && stats.secondDescentStand
					&& stats.thirdDescentStand ? null : "failed to land on supported cliff switchback steps";
			case INTERRUPTED_BUILD -> stats.changed
					&& named.getBuildBlocksAvailable() == stats.budgetAtChange
					&& stats.peakX - stats.finalX >= 2.0D
					? null : "did not cancel reversible build and physically turn toward runner";
			case DESTROYED_SUPPORT -> stats.removedSupport && stats.detoured
					&& stats.peakX >= 19.0D ? null : "failed to reroute around freshly destroyed supports";
		};
	}

	private static void observeMilestones(Case testCase, Vec3d mob, boolean grounded,
			boolean realFootSupport, Evidence evidence) {
		if (testCase == Case.STRAIGHT_GAP || testCase == Case.DIAGONAL_GAP
				|| testCase == Case.THREE_CROWNS || testCase == Case.ZIGZAG_CROWNS) {
			boolean source = switch (testCase) {
				case STRAIGHT_GAP -> mob.x <= 8.5D && mob.z >= 6.0D && mob.z <= 9.0D;
				case DIAGONAL_GAP -> mob.x <= 8.5D && mob.z >= 4.0D && mob.z <= 7.9D;
				case THREE_CROWNS -> mob.x <= 7.5D && mob.z >= 6.0D && mob.z <= 9.9D;
				case ZIGZAG_CROWNS -> mob.x <= 8.5D && mob.z >= 4.0D && mob.z <= 7.9D;
				default -> false;
			};
			if (grounded && realFootSupport && source && Math.abs(mob.y - 8.0D) < 0.3D) {
				evidence.sourceCrownSupported = true;
			}
			boolean firstGap = switch (testCase) {
				case STRAIGHT_GAP -> mob.x >= 8.3D && mob.x <= 11.5D && mob.z >= 5.7D && mob.z <= 9.3D;
				case DIAGONAL_GAP -> mob.x >= 8.3D && mob.x <= 11.5D && mob.z >= 7.0D && mob.z <= 9.4D;
				case THREE_CROWNS -> mob.x >= 7.3D && mob.x <= 10.5D && mob.z >= 5.7D && mob.z <= 9.5D;
				case ZIGZAG_CROWNS -> mob.x >= 8.3D && mob.x <= 11.5D && mob.z >= 6.5D && mob.z <= 10.0D;
				default -> false;
			};
			if (evidence.sourceCrownSupported && !evidence.landedFirstCrown
					&& !grounded && !realFootSupport && firstGap && mob.y >= 7.8D) {
				evidence.firstGapAirborne = true;
			}
			boolean secondGap = switch (testCase) {
				case THREE_CROWNS -> mob.x >= 14.3D && mob.x <= 17.5D && mob.z >= 5.7D && mob.z <= 9.5D;
				case ZIGZAG_CROWNS -> mob.x >= 15.3D && mob.x <= 18.5D && mob.z >= 5.3D && mob.z <= 9.4D;
				default -> false;
			};
			if (evidence.landedFirstCrown && !evidence.landedSecondCrown
					&& !grounded && !realFootSupport && secondGap && mob.y >= 7.8D) {
				evidence.secondGapAirborne = true;
			}
		}
		if (grounded && realFootSupport) {
			if (testCase == Case.DESCENDING_RIDGE) {
				if (mob.x >= 9.0D && mob.x < 14.0D && Math.abs(mob.y - 10.0D) < 0.35D)
					evidence.firstDescentStand = true;
				if (mob.x >= 14.0D && mob.x < 19.0D && Math.abs(mob.y - 9.0D) < 0.35D)
					evidence.secondDescentStand = true;
				if (mob.x >= 19.0D && Math.abs(mob.y - 8.0D) < 0.35D)
					evidence.thirdDescentStand = true;
			}
			if (testCase == Case.CLIFF_SWITCHBACK) {
				if (mob.x >= 8.5D && mob.z >= 8.5D && Math.abs(mob.y - 11.0D) < 0.35D)
					evidence.firstDescentStand = true;
				if (mob.x >= 9.5D && mob.z >= 9.5D && Math.abs(mob.y - 10.0D) < 0.35D)
					evidence.secondDescentStand = true;
				if (mob.x >= 10.5D && mob.z >= 10.5D && Math.abs(mob.y - 9.0D) < 0.35D)
					evidence.thirdDescentStand = true;
			}
			boolean first = switch (testCase) {
				case STRAIGHT_GAP -> mob.x > 11.5D && mob.x <= 21.5D && mob.y >= 7.9D;
				case DIAGONAL_GAP -> mob.x > 11.5D && mob.z >= 8.0D && mob.y >= 7.9D;
				case THREE_CROWNS -> mob.x > 10.5D && mob.x < 15.0D && mob.y >= 7.9D;
				case ZIGZAG_CROWNS -> mob.x > 11.5D && mob.x < 16.0D && mob.z >= 8.0D && mob.y >= 7.9D;
				default -> false;
			};
			boolean second = switch (testCase) {
				case THREE_CROWNS -> mob.x > 17.5D && mob.y >= 7.9D;
				case ZIGZAG_CROWNS -> mob.x > 18.5D && mob.z <= 7.8D && mob.y >= 7.9D;
				default -> false;
			};
			if (first && evidence.firstGapAirborne && !evidence.landedFirstCrown) {
				evidence.landedFirstCrown = true;
				evidence.groundedOnFarBank++;
			}
			if (second && evidence.landedFirstCrown && evidence.secondGapAirborne
					&& !evidence.landedSecondCrown) {
				evidence.landedSecondCrown = true;
				evidence.groundedOnFarBank++;
			}
		}
		if (testCase == Case.ZIGZAG_CROWNS && mob.x >= 10.0D && mob.x <= 17.0D && mob.z >= 8.3D)
			evidence.detoured = true;
		if ((testCase == Case.TRUNK_DETOUR || testCase == Case.FOLIAGE_DETOUR)
				&& mob.x >= 10.0D && mob.x <= 19.0D && (mob.z <= 4.8D || mob.z >= 10.2D))
			evidence.detoured = true;
		if (testCase == Case.CLIFF_SWITCHBACK && mob.x >= 8.0D && mob.x <= 14.0D && mob.z >= 10.0D)
			evidence.detoured = true;
		if (testCase == Case.DESTROYED_SUPPORT && mob.x >= 13.0D && mob.x <= 20.0D && mob.z > 10.4D)
			evidence.detoured = true;
	}

	private static void fail(TestContext context, Case testCase, String reason,
			Evidence evidence, NamedCrewCrossedEntity named) {
		LOGGER.error("PURSUIT30_FAIL reason={} {} goal={}", reason,
				evidence.metrics(testCase.name(), named), named.getTraversalGoal().getDebugSummary());
		// GameTest adds the test name/location before the reason and caps the
		// resulting string at 1024 characters. The complete evidence stays in the
		// machine-readable server log; the exception remains short and decisive.
		context.throwGameTestException("PURSUIT30_FAIL id=" + testCase.name()
				+ " reason=" + reason + " near6=" + evidence.nearSix
				+ " final=" + fmt(evidence.currentDistance)
				+ " postClosing=" + fmt(evidence.changed
						? evidence.phaseStartDistance - evidence.phaseClosestDistance : 0.0D));
	}

	private static void invalidFixture(TestContext context, Case testCase, String reason,
			Evidence evidence, NamedCrewCrossedEntity named) {
		String detail = "PURSUIT30_INVALID_FIXTURE reason=" + reason + " "
				+ evidence.metrics(testCase.name(), named);
		LOGGER.error(detail);
		context.throwGameTestException("PURSUIT30_INVALID_FIXTURE id=" + testCase.name()
				+ " reason=" + reason + " runnerX=" + fmt(evidence.runnerFinalX)
				+ " runnerY=" + fmt(evidence.runnerFinalY));
	}

	private static void markRunnerPhase(TestContext context,
			NamedCrewCrossedEntity named,
			net.minecraft.entity.player.PlayerEntity runner, Evidence evidence, long tick) {
		evidence.changed = true;
		evidence.changeTick = tick;
		evidence.runnerPhaseOrigin = context.getRelative(runner.getPos());
		evidence.actorPhaseOrigin = context.getRelative(named.getPos());
	}

	/**
	 * A mock Survival player's ordinary entity collision pipeline. The only
	 * scripted input after spawn is a bounded horizontal movement request and a
	 * small downward gravity/support probe; we never force the resulting pose,
	 * grounded flag, vertical step, or collision response.
	 */
	private static boolean moveAndCheckRunner(TestContext context, Case testCase, Contract plan,
			net.minecraft.entity.player.PlayerEntity runner, Vec3d goal, long tick,
			Evidence evidence, NamedCrewCrossedEntity named) {
		double moveX = 0.0D;
		double moveZ = 0.0D;
		if (goal != null) {
			Vec3d now = context.getRelative(runner.getPos());
			double dx = goal.x - now.x;
			double dz = goal.z - now.z;
			double remaining = Math.hypot(dx, dz);
			double pace = Math.min(RUNNER_MAX_PACE, remaining);
			if (remaining > 1.0E-6D) {
				moveX = dx / remaining * pace;
				moveZ = dz / remaining * pace;
			}
		}
		// Even a stationary mock must resolve real downward contact rather than
		// inheriting a manually forced onGround flag from its initial spawn.
		runner.move(MovementType.SELF, new Vec3d(moveX, -0.12D, moveZ));
		Vec3d actual = context.getRelative(runner.getPos());
		Vec3d movement = actual.subtract(evidence.runnerPrevious);
		double horizontal = movement.horizontalLength();
		evidence.runnerTravel += horizontal;
		if (tick >= plan.finishTick() * 3L / 4L) {
			evidence.runnerLateTravel += horizontal;
			if (horizontal > 0.035D) evidence.runnerLateActiveTicks++;
		}
		if (tick >= plan.finishTick() - 19L) {
			evidence.runnerFinal20Travel += horizontal;
		}
		evidence.runnerMaxStep = Math.max(evidence.runnerMaxStep, horizontal);
		evidence.runnerMaxVerticalStep = Math.max(evidence.runnerMaxVerticalStep, Math.abs(movement.y));
		evidence.runnerFinalX = actual.x;
		evidence.runnerFinalY = actual.y;
		evidence.runnerFinalZ = actual.z;
		if (horizontal > RUNNER_MAX_OBSERVED_HORIZONTAL_STEP
				|| Math.abs(movement.y) > RUNNER_MAX_OBSERVED_VERTICAL_STEP) {
			invalidFixture(context, testCase, "runner moved more than collision-limited one-tick pace: "
					+ evidence.runnerPrevious + " -> " + actual, evidence, named);
			return false;
		}
		// Inspect block collision shapes, including leaves and half slabs. The
		// shrunk body excludes harmless contact with the support below its feet.
		if (context.getWorld().getBlockCollisions(runner,
				runner.getBoundingBox().contract(0.015D)).iterator().hasNext()) {
			invalidFixture(context, testCase, "runner bounding box intersects terrain at " + actual,
					evidence, named);
			return false;
		}
		boolean realSupport = hasRealFootSupport(context, runner);
		if (runner.isOnGround()) {
			evidence.runnerCurrentAirborneStreak = 0;
			if (!realSupport) {
				invalidFixture(context, testCase, "runner marked grounded without collision support at " + actual,
						evidence, named);
				return false;
			}
		} else {
			evidence.runnerAirborneTicks++;
			evidence.runnerCurrentAirborneStreak++;
			evidence.runnerMaxAirborneStreak = Math.max(
					evidence.runnerMaxAirborneStreak, evidence.runnerCurrentAirborneStreak);
			if (evidence.runnerCurrentAirborneStreak > MAX_RUNNER_AIRBORNE_STREAK) {
				invalidFixture(context, testCase, "runner was unsupported/airborne for too many ticks",
						evidence, named);
				return false;
			}
		}
		if (actual.y < plan.safeFeetY() || actual.y > 14.3D) {
			invalidFixture(context, testCase, "runner left safe physical height envelope: " + actual,
					evidence, named);
			return false;
		}
		if (testCase == Case.HIGH_CROWN_REVERSAL) {
			if (tick < 105L && movement.x > 0.0D) evidence.runnerPreTurnEast += movement.x;
			if (tick >= 105L && movement.x < -0.02D) {
				evidence.runnerPostTurnWest -= movement.x;
				evidence.runnerPhysicallyReversed = true;
			}
		}
		if (testCase == Case.MOVING_CROWN_RUNNER && movement.x < -0.02D)
			evidence.runnerPhysicallyReversed = true;
		if (testCase == Case.INTERRUPTED_BUILD && runner.isOnGround()
				&& actual.x > 9.0D && actual.x < 16.0D
				&& Math.abs(actual.y - 8.0D) < 0.3D)
			evidence.runnerCrossedOpenedBridge = true;
		if (testCase == Case.TWIN_TREE_ASCENT && runner.isOnGround()) {
			if (actual.x >= 17.0D && actual.x <= 18.1D && actual.y > 9.3D)
				evidence.runnerSteppedUp = true;
			if (actual.x >= 19.4D && actual.y > 9.8D)
				evidence.runnerReachedUpperCrown = true;
		}
		if (evidence.runnerPhaseOrigin != null) {
			evidence.runnerPhaseTravel += horizontal;
			evidence.runnerPhaseDisplacement = Math.max(evidence.runnerPhaseDisplacement,
					actual.subtract(evidence.runnerPhaseOrigin).horizontalLength());
			if (evidence.runnerPhaseDisplacement >= 0.5D) evidence.runnerPhysicallyChanged = true;
		}
		evidence.runnerPrevious = actual;
		return true;
	}

	private static String checkRunnerFixture(Case testCase, Evidence evidence) {
		if (evidence.runnerCurrentAirborneStreak > 0)
			return "runner remained airborne without completing a supported landing";
		return switch (testCase) {
			case TWIN_TREE_ASCENT -> evidence.runnerPhysicallyChanged
					&& evidence.runnerPhaseDisplacement >= 6.0D
					&& evidence.runnerSteppedUp && evidence.runnerReachedUpperCrown
					&& evidence.runnerFinalX >= 19.5D && evidence.runnerFinalY >= 9.8D
					? null : "twin-tree runner never physically crossed the stepped crown bridge";
			case MOVING_CROWN_RUNNER -> evidence.runnerPhysicallyChanged
					&& evidence.runnerTravel >= 22.0D && evidence.runnerPhysicallyReversed
					? null : "moving runner did not execute enough real outbound/return crown travel";
			case HIGH_CROWN_REVERSAL -> evidence.runnerPhysicallyChanged
					&& evidence.runnerPreTurnEast >= 7.0D
					&& evidence.runnerPostTurnWest >= 15.0D
					&& evidence.runnerPhysicallyReversed && evidence.runnerFinalX <= 8.0D
					? null : "runner never physically completed its outbound leg and reversal";
			case LATERAL_CUTBACK -> evidence.runnerPhysicallyChanged
					&& evidence.runnerPhaseTravel >= 4.5D
					&& evidence.runnerPhaseDisplacement >= 4.0D
						&& evidence.runnerFinalZ >= 9.8D
						&& evidence.runnerLateTravel >= 9.0D
						&& evidence.runnerLateActiveTicks >= 75
						&& evidence.runnerFinal20Travel >= 1.5D
						? null : "lateral runner failed real cutback or sustained final-quarter movement";
			case INTERRUPTED_BUILD -> evidence.runnerPhysicallyChanged
					&& evidence.runnerPhaseTravel >= 16.0D
					&& evidence.runnerCrossedOpenedBridge && evidence.runnerFinalX <= 6.0D
					? null : "reversing runner failed to traverse the newly supported bridge";
			default -> evidence.runnerTravel <= 0.45D
					? null : "stationary runner drifted without physical movement input";
		};
	}

	private static Vec3d scriptedTarget(Case testCase, long tick,
			boolean interruptedBuild) {
		return switch (testCase) {
			case TWIN_TREE_ASCENT -> tick >= 160L ? v(20.5D, 10.0D, 7.5D) : null;
			case MOVING_CROWN_RUNNER -> tick < 15L ? null
					: ((tick - 15L) / 62L) % 2L == 0L
					? v(25.5D, 9.0D, 7.5D) : v(16.5D, 9.0D, 7.5D);
			case HIGH_CROWN_REVERSAL -> tick >= 105L
					? v(5.5D, 9.0D, 7.5D) : v(24.5D, 9.0D, 7.5D);
			case LATERAL_CUTBACK -> tick < 95L ? null
					: tick < 132L ? v(21.5D, 9.0D, 10.5D)
					: ((tick - 132L) / 24L) % 2L == 0L
					? v(25.0D, 9.0D, 10.5D) : v(21.5D, 9.0D, 10.5D);
			case INTERRUPTED_BUILD -> interruptedBuild ? v(4.5D, 8.0D, 7.5D) : null;
			default -> null;
		};
	}

	private static void spawnPlayer(TestContext context,
			net.minecraft.entity.player.PlayerEntity player, Vec3d local) {
		// Initial placement only. Every subsequent tick uses Entity.move(SELF).
		player.refreshPositionAndAngles(context.getAbsolute(local), 0.0F, 0.0F);
		player.setOnGround(true);
	}

	private static Vec3d v(double x, double y, double z) {
		return new Vec3d(x, y, z);
	}

	private static Contract c(Vec3d spawn, Vec3d target, int duration, double closing,
			double travel, double finalDist, int stall, double minFeet,
			int nearSix, int air, boolean canBuild, boolean contact, double afterChange) {
		return new Contract(spawn, target, duration, closing, travel, finalDist,
				stall, minFeet, nearSix, air, canBuild, contact, afterChange);
	}

	private static Contract createTerrainAndContract(TestContext context, Case testCase) {
		switch (testCase) {
			case OAK_ASCENT -> {
				oakTree(context, 12, 7, 8);
				return c(v(5.5, 2, 7.5), v(14.5, 9, 7.5), 540, 7, 11, 4.2, 175, 1.9, 8, 0, true, false, 0);
			}
			case TWIN_TREE_ASCENT -> {
				oakTree(context, 11, 7, 8);
				oakTree(context, 20, 7, 9);
				leaves(context, 14, 17, 8, 8, 6, 8);
					// Crown one offers feet Y9. Step to a bottom slab at
					// Y9.5, then a top slab at Y10, then the second tree's
					// Y10 leaf crowns. Both half-step surfaces overlap
					// the runner AABB throughout physical transitions.
					// Remove only the
				// narrow corridor through the second crown's Y10 leaf cap;
				// otherwise the runner would spawn inside a solid block.
					context.setBlockState(new BlockPos(16, 9, 7), Blocks.OAK_SLAB.getDefaultState()
							.with(SlabBlock.TYPE, SlabType.BOTTOM));
					context.setBlockState(new BlockPos(17, 9, 7), Blocks.OAK_SLAB.getDefaultState()
							.with(SlabBlock.TYPE, SlabType.TOP));
				for (int x = 19; x <= 21; x++) {
					context.setBlockState(new BlockPos(x, 10, 7), Blocks.AIR);
				}
				return c(v(5.5, 2, 7.5), v(13.5, 9, 7.5), 600, 6.5, 16, 4.5, 195, 1.9, 5, 0, true, false, 3.5);
			}
			case STRAIGHT_GAP -> {
				leaves(context, 3, 8, 7, 7, 6, 8);
				leaves(context, 11, 21, 7, 7, 6, 8);
				return c(v(4.5, 8, 7.5), v(20.5, 8, 7.5), 320, 10, 12, 3.6, 100, 7.8, 6, 3, false, true, 0);
			}
			case DIAGONAL_GAP -> {
				leaves(context, 3, 8, 7, 7, 4, 7);
				leaves(context, 11, 20, 7, 7, 8, 11);
				return c(v(4.5, 8, 5.5), v(19.5, 8, 9.5), 390, 10, 13, 3.8, 120, 7.8, 6, 3, false, true, 0);
			}
			case THREE_CROWNS -> {
				leaves(context, 3, 7, 7, 7, 6, 9);
				leaves(context, 10, 14, 7, 7, 6, 9);
				leaves(context, 17, 24, 7, 7, 6, 9);
				return c(v(4.5, 8, 7.5), v(23.5, 8, 7.5), 470, 13, 17, 3.8, 145, 7.8, 6, 5, false, false, 0);
			}
			case ZIGZAG_CROWNS -> {
				leaves(context, 3, 8, 7, 7, 4, 7);
				leaves(context, 11, 15, 7, 7, 8, 11);
				leaves(context, 18, 25, 7, 7, 4, 7);
				return c(v(4.5, 8, 5.5), v(24.5, 8, 5.5), 500, 14, 19, 4.8, 160, 7.8, 5, 5, false, false, 0);
			}
			case MOVING_CROWN_RUNNER -> {
				leaves(context, 3, 27, 8, 8, 4, 11);
				return c(v(4.5, 9, 7.5), v(16.5, 9, 7.5), 350, 7, 18, 3.4, 95, 8.8, 8, 0, false, true, 0);
			}
			case HIGH_CROWN_REVERSAL -> {
				leaves(context, 3, 27, 8, 8, 4, 11);
				return c(v(4.5, 9, 7.5), v(14.5, 9, 7.5), 400, 9, 17, 3.5, 100, 8.8, 8, 0, false, true, 4);
			}
			case LATERAL_CUTBACK -> {
				leaves(context, 3, 27, 8, 8, 4, 12);
				return c(v(4.5, 9, 5.5), v(23.5, 9, 5.5), 410, 11, 19, 4, 115, 8.8, 6, 0, false, false, 3.5);
			}
			case TRUNK_DETOUR -> {
				leaves(context, 3, 27, 8, 8, 4, 12);
				logs(context, 12, 14, 9, 11, 5, 9);
				return c(v(4.5, 9, 8.5), v(25.5, 9, 8.5), 400, 15, 20, 4, 140, 8.8, 7, 0, false, false, 0);
			}
			case FOLIAGE_DETOUR -> {
				leaves(context, 3, 27, 8, 8, 3, 12);
				leaves(context, 11, 16, 9, 10, 5, 11);
				return c(v(4.5, 9, 8.5), v(25.5, 9, 8.5), 430, 15, 20, 4, 150, 8.8, 7, 0, false, false, 0);
			}
			case DESCENDING_RIDGE -> {
				leaves(context, 3, 8, 10, 10, 5, 9);
				leaves(context, 9, 13, 9, 9, 5, 9);
				leaves(context, 14, 18, 8, 8, 5, 9);
				leaves(context, 19, 27, 7, 7, 5, 9);
				return c(v(4.5, 11, 7.5), v(25.5, 8, 7.5), 380, 14, 19, 4, 120, 7.8, 7, 0, false, false, 0);
			}
			case CLIFF_SWITCHBACK -> {
				leaves(context, 3, 9, 11, 11, 3, 8);
				leaves(context, 9, 9, 10, 10, 9, 9);
				leaves(context, 10, 10, 9, 9, 10, 10);
				leaves(context, 11, 11, 8, 8, 11, 11);
				leaves(context, 12, 27, 7, 7, 8, 12);
				return c(v(4.5, 12, 6.5), v(25.5, 8, 10.5), 480, 14, 20, 4.5, 165, 7.8, 6, 0, false, false, 0);
			}
			case INTERRUPTED_BUILD -> {
				leaves(context, 3, 8, 7, 7, 7, 7);
				leaves(context, 16, 26, 7, 7, 7, 7);
				for (int x = 2; x <= 27; x++) {
					for (int y = 2; y <= 13; y++) {
						context.setBlockState(new BlockPos(x, y, 6), Blocks.BEDROCK);
						context.setBlockState(new BlockPos(x, y, 8), Blocks.BEDROCK);
					}
				}
				return c(v(4.5, 8, 7.5), v(23.5, 8, 7.5), 560, 9, 10, 2.9, 210, 7.8, 6, 0, true, true, 1.0);
			}
			case DESTROYED_SUPPORT -> {
				leaves(context, 3, 27, 8, 8, 6, 10);
				leaves(context, 11, 20, 8, 8, 11, 11);
				return c(v(4.5, 9, 8.5), v(25.5, 9, 8.5), 460, 15, 20, 4, 145, 8.8, 6, 0, false, false, 0);
			}
		}
		throw new IllegalArgumentException("Unknown pursuit trial " + testCase);
	}

	private static void clearArena(TestContext context) {
		for (int x = 0; x < 32; x++) {
			for (int z = 0; z < 16; z++) {
				context.setBlockState(new BlockPos(x, 1, z), Blocks.BEDROCK);
				for (int y = 2; y < 16; y++) {
					context.setBlockState(new BlockPos(x, y, z), Blocks.AIR);
				}
			}
		}
		// The 32-block test structure spans chunk boundaries; keep the far
		// canopy and descending target loaded for the complete trial.
		for (int x : new int[] {0, 15, 31}) {
			for (int z : new int[] {0, 15}) {
				ChunkPos chunk = new ChunkPos(context.getAbsolutePos(new BlockPos(x, 2, z)));
				context.getWorld().getChunkManager().addTicket(TEST_TICKET, chunk, 31, chunk);
			}
		}
	}

	private static void oakTree(TestContext context, int trunkX, int trunkZ, int crownY) {
		leaves(context, trunkX - 2, trunkX + 2, crownY - 2, crownY,
				trunkZ - 2, trunkZ + 2);
		leaves(context, trunkX - 1, trunkX + 1, crownY + 1, crownY + 1,
				trunkZ - 1, trunkZ + 1);
		for (int y = 2; y <= crownY; y++) {
			context.setBlockState(new BlockPos(trunkX, y, trunkZ), Blocks.OAK_LOG);
		}
	}

	private static void leaves(TestContext context, int minX, int maxX, int minY,
			int maxY, int minZ, int maxZ) {
		for (int x = minX; x <= maxX; x++) {
			for (int y = minY; y <= maxY; y++) {
				for (int z = minZ; z <= maxZ; z++) {
					context.setBlockState(new BlockPos(x, y, z),
							Blocks.OAK_LEAVES.getDefaultState().with(LeavesBlock.PERSISTENT, true));
				}
			}
		}
	}

	private static void logs(TestContext context, int minX, int maxX, int minY,
			int maxY, int minZ, int maxZ) {
		for (int x = minX; x <= maxX; x++) {
			for (int y = minY; y <= maxY; y++) {
				for (int z = minZ; z <= maxZ; z++) {
					context.setBlockState(new BlockPos(x, y, z), Blocks.OAK_LOG);
				}
			}
		}
	}
}
