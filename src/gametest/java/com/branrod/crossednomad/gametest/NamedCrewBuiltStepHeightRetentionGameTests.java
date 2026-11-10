package com.branrod.crossednomad.gametest;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Comparator;

import com.branrod.crossednomad.entity.NamedCrewCrossedEntity;
import com.branrod.crossednomad.entity.ai.CrossedTraversalGoal;
import com.branrod.crossednomad.entity.ai.TraversalObjective;
import com.branrod.crossednomad.registry.ModEntities;
import com.branrod.crossednomad.util.CrossedNaturalPathProbe;
import com.branrod.crossednomad.util.CrossedNavigationHelper;
import com.branrod.crossednomad.util.CrossedTerrainCoordinator;

import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.Blocks;
import net.minecraft.block.LeavesBlock;
import net.minecraft.entity.Entity;
import net.minecraft.entity.MovementType;
import net.minecraft.entity.ai.pathing.Path;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.server.world.ChunkTicketType;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.GameMode;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Real-physics regression for the dark-forest A2 tick 602-620 failure class:
 * a true PLACE_STEP made at y=66, followed by an owned jump and landing at
 * y=67, must not be abandoned for a fresh nonreaching y=66 partial while the
 * same player remains on the higher crown. This fixture does not assume which
 * support the AI selects: it records the exact live action and real block.
 *
 * A second physical phase is the negative control. A COMPLETE safe vanilla
 * route that descends one supported block and reascends must remain usable.
 * The old 30 ground/canopy cases and their evidence format are untouched.
 */
public final class NamedCrewBuiltStepHeightRetentionGameTests implements FabricGameTest {
    private static final String ARENA = "crossed_nomad_gametest:large_empty";
    private static final Logger LOGGER =
            LoggerFactory.getLogger(NamedCrewBuiltStepHeightRetentionGameTests.class);
    private static final ChunkTicketType<ChunkPos> TICKET = ChunkTicketType.create(
            "named_built_step_height", Comparator.comparingLong(ChunkPos::toLong), 600);
    private static final int STEP_DISCOVERY_LIMIT = 475;
    // This fixture has proven a second supported two-block climb within 36
    // ticks, but has NOT produced A2's first-down/higher-terminal partial.
    private static final int POST_LANDING_WINDOW = 36;
    // If a real certified first-down route appears, the A2 example needed
    // 46 ticks to physically regain an even higher stand. Do not treat that
    // bounded, collision-safe detour as a regression at tick 36.
    private static final int POST_LANDING_DETOUR_WINDOW = 80;
    private static final int CONTROL_LIMIT = 165;

    private enum Phase { ASCENT, HEIGHT_HOLD, COMPLETE_DOWN_UP }

    private static final class Evidence {
        Phase phase = Phase.ASCENT;
        BlockPos source;
        BlockPos support;
        BlockPos stand;
        BlockPos upperEnd;
        long selectedTick = -1, placedTick = -1, landedTick = -1, controlTick = -1;
        int budgetAtSelection = -1;
        int nearSix, unsupportedGroundFrames;
        // A lower-ONLY terminal dead end and a lower-FIRST/higher-terminal route
        // have opposite implications. Never use one as a proxy for the other.
        int lowerPartialSamples, lowerOwnedPathFrames, completeControlPathNodes;
        int lowerFirstHigherPartialSamples, lowerFirstHigherLiveFrames;
        int completeFirstLowerSamples, unsafeFirstLowerHigherSamples;
        double actorHorizontalAfterPlacement, actorTravelAfterLanding, controlTravel;
        double distanceAtLanding, bestDistanceAfterLanding = Double.POSITIVE_INFINITY;
        double bestGroundedDistanceAfterLanding = Double.POSITIVE_INFINITY;
        double lowestFeetAfterLanding = Double.POSITIVE_INFINITY;
        double highestGroundedFeetAfterLanding = Double.NEGATIVE_INFINITY;
        double controlMinimumY = Double.POSITIVE_INFINITY;
        boolean witnessedAirborne, witnessedFromBelow, safeUpperPath;
        boolean physicallyLanded, controlLowerLanding, controlUpperReturn;
        boolean descendedOneSupportedLevel, regainedBuiltStand, climbedAboveBuiltStand;
        boolean supportedTwoBlockRise;
        int idleAfterLanding, maximumIdleAfterLanding;
        long firstLowerHigherTick = -1L, firstPhysicalDropTick = -1L, physicallyRecoveredTick = -1L;
        Vec3d previousActor, previousPlayer, controlPrevious;
        NamedCrewCrossedEntity control;
        PlayerEntity controlPlayer;

        String receipt(TestContext c, NamedCrewCrossedEntity named) {
            return "phase=" + phase + " tick=" + c.getTick()
                    + " selected=" + selectedTick + " placed=" + placedTick
                    + " landed=" + landedTick + " stand=" + stand
                    + " support=" + support + " upperEnd=" + upperEnd
                    + " lowerOnly=" + lowerPartialSamples
                    + " lowerOnlyLive=" + lowerOwnedPathFrames
                    + " lowerFirstHigher=" + lowerFirstHigherPartialSamples
                    + " lowerFirstHigherLive=" + lowerFirstHigherLiveFrames
                    + " completeFirstLower=" + completeFirstLowerSamples
                    + " unsafeFirstLowerHigher=" + unsafeFirstLowerHigherSamples
                    + " firstLowerHigherTick=" + firstLowerHigherTick
                    + " upperSafe=" + safeUpperPath
                    + " air=" + witnessedAirborne + " fromBelow=" + witnessedFromBelow
                    + " actorTravelAfterLanding=" + actorTravelAfterLanding
                    + " bestGroundedGap=" + bestGroundedDistanceAfterLanding
                    + " supportedTwoRise=" + supportedTwoBlockRise
                    + " maxIdle=" + maximumIdleAfterLanding
                    + " lowFeet=" + lowestFeetAfterLanding
                    + " highGroundedFeet=" + highestGroundedFeetAfterLanding
                    + " physicalOneDown=" + descendedOneSupportedLevel
                    + " regainedStand=" + regainedBuiltStand
                    + " climbedAbove=" + climbedAboveBuiltStand
                    + " firstDropTick=" + firstPhysicalDropTick
                    + " recoveryTick=" + physicallyRecoveredTick
                    + " landingGap=" + distanceAtLanding + " bestPostLandingGap=" + bestDistanceAfterLanding
                    + " near6=" + nearSix + " unsupported=" + unsupportedGroundFrames
                    + " controlNodes=" + completeControlPathNodes
                    + " controlLower=" + controlLowerLanding
                    + " controlUpper=" + controlUpperReturn
                    + " controlMinY=" + controlMinimumY + " controlTravel=" + controlTravel
                    + " goal=" + named.getTraversalGoal().getDebugSummary();
        }
    }

    @GameTest(templateName = ARENA, batchId = "named_real_built_step_continued_physical_ascent",
            tickLimit = 1020, required = true)
    public void physicallyLandedStepContinuesHigherPursuitAndPermitsCompleteDownUp(TestContext c) {
        prepareArena(c);
        prepareOakCanopy(c);
        PlayerEntity highPlayer = c.createMockPlayer(GameMode.SURVIVAL);
        highPlayer.refreshPositionAndAngles(
                Vec3d.ofBottomCenter(c.getAbsolutePos(new BlockPos(14, 9, 7))), 0, 0);
        highPlayer.setInvulnerable(true);
        highPlayer.setOnGround(true);

        NamedCrewCrossedEntity named = c.spawnEntity(
                ModEntities.NAMED_CREW_CROSSED, new BlockPos(8, 2, 7));
        GameTestEntityAccess.restoreDefaultGoals(named);
        GameTestEntityAccess.clearTargetGoals(named);
        named.setPersistent();
        named.setOnGround(true);
        named.refreshBuildBlockBudget();
        named.setTarget(highPlayer);
        CrossedTraversalGoal goal = named.getTraversalGoal();
        Evidence e = new Evidence();
        e.previousActor = named.getPos();
        e.previousPlayer = highPlayer.getPos();

        c.runAtEveryTick(() -> {
            long tick = c.getTick();
            if (e.phase == Phase.COMPLETE_DOWN_UP) {
                tickCompleteDownUpControl(c, e);
                return;
            }
            check(c, named.isAlive() && !named.isRemoved()
                            && highPlayer.isAlive() && !highPlayer.isRemoved()
                            && named.getTarget() == highPlayer && named.isValidLiveTarget(highPlayer),
                    "lost the same live Survival player", e, c, named);

            Vec3d actor = named.getPos();
            double actorStep = actor.distanceTo(e.previousActor);
            check(c, actorStep <= 1.15D && !insideSolid(c, named)
                            && !insideSolid(c, highPlayer),
                    "invalid displacement or solid-body intersection", e, c, named);
            checkGroundSupport(c, named, e, c, named);
            check(c, c.getRelative(actor).y >= 1.8D,
                    "unsafe unsupported fall to the void floor", e, c, named);
            if (actor.distanceTo(highPlayer.getPos()) <= 6.0D) e.nearSix++;
            if (tick % 10 == 0L) {
                LOGGER.info("BUILT_STEP_HEIGHT_TRACE {}", e.receipt(c, named)
                        + " actor=" + c.getRelative(actor)
                        + " player=" + c.getRelative(highPlayer.getPos()));
            }

            if (e.selectedTick < 0 && goal.getDebugSummary().startsWith("terrain PLACE_STEP/WINDUP")) {
                Object action = field(goal, "pendingAction");
                if (action != null) {
                    BlockPos source = actionPos(action, "sourcePos");
                    BlockPos support = actionPos(action, "blockPos");
                    BlockPos stand = actionPos(action, "standPos");
                    BlockPos target = highPlayer.getBlockPos();
                    boolean relevant = stand.equals(support.up())
                            && stand.getY() == source.getY() + 1
                            && target.getY() >= stand.getY() + 3
                            && horizontalSquared(stand, target) <= 100
                            && c.getWorld().getBlockState(support).isAir();
                    if (relevant) {
                        e.selectedTick = tick;
                        e.source = source.toImmutable();
                        e.support = support.toImmutable();
                        e.stand = stand.toImmutable();
                        e.budgetAtSelection = named.getBuildBlocksAvailable();
                        LOGGER.info("BUILT_STEP_HEIGHT event=EXACT_WINDUP {}", e.receipt(c, named));
                    }
                }
            }

            if (e.selectedTick >= 0 && e.placedTick < 0
                    && c.getWorld().getBlockState(e.support).isOf(Blocks.COBBLESTONE)) {
                check(c, named.getBuildBlocksAvailable() == e.budgetAtSelection - 1,
                        "real PLACE_STEP did not debit exactly one placed support", e, c, named);
                e.placedTick = tick;
                LOGGER.info("BUILT_STEP_HEIGHT event=ACTUAL_SUPPORT {}", e.receipt(c, named));
            }
            if (e.placedTick >= 0 && e.landedTick < 0) {
                double horizontal = Math.hypot(actor.x - e.previousActor.x, actor.z - e.previousActor.z);
                e.actorHorizontalAfterPlacement += horizontal;
                e.witnessedAirborne |= !named.isOnGround()
                        && actor.y > e.source.getY() + 0.2D;
                e.witnessedFromBelow |= actor.y < e.stand.getY() - 0.55D;
                if (named.isOnGround() && named.getBlockPos().equals(e.stand)
                        && hasFootSupport(c, named)) {
                    check(c, e.witnessedAirborne && e.witnessedFromBelow
                                    && e.actorHorizontalAfterPlacement >= 0.4D,
                            "the cobblestone must be reached through real takeoff and landing",
                            e, c, named);
                    check(c, c.getWorld().getBlockState(e.stand.down()).isOf(Blocks.COBBLESTONE),
                            "landed stand has no real self-built support", e, c, named);
                    e.physicallyLanded = true;
                    e.landedTick = tick;
                    e.distanceAtLanding = actor.distanceTo(highPlayer.getPos());
                    observeLowerPartial(c, named, highPlayer, e);
                    installAndVerifyUpperWalk(c, named, highPlayer, e);
                    e.phase = Phase.HEIGHT_HOLD;
                    LOGGER.info("BUILT_STEP_HEIGHT event=REAL_GROUNDED_LANDING {}", e.receipt(c, named));
                }
            }
            if (e.selectedTick < 0) {
                check(c, tick < STEP_DISCOVERY_LIMIT,
                        "fixture never produced a relevant real ascending PLACE_STEP", e, c, named);
            } else if (e.placedTick < 0) {
                check(c, tick - e.selectedTick < 100,
                        "captured exact step canceled or never physically placed", e, c, named);
            } else if (e.landedTick < 0) {
                check(c, tick - e.placedTick < 90,
                        "real new support was never climbed and landed on", e, c, named);
            }

            if (e.phase == Phase.HEIGHT_HOLD) {
                if (tick > e.landedTick) {
                    Path ownedCandidate = named.getNavigation().getCurrentPath();
                    if (ownedCandidate != null && ownedCandidate.getEnd() != null
                            && !ownedCandidate.reachesTarget()
                            && ownedCandidate.getEnd().getBlockPos().getY() < e.stand.getY()) {
                        e.lowerOwnedPathFrames++;
                        LOGGER.info("BUILT_STEP_HEIGHT event=LOWER_ONLY_LIVE_PATH tick={} end={} actor={} target={}",
                                tick, ownedCandidate.getEnd().getBlockPos(), named.getBlockPos(),
                                highPlayer.getBlockPos());
                    }
                    // A non-reaching route can start DOWN and still end HIGHER.
                    // Record its adoption separately. It can be a legitimate,
                    // collision-safe down/up detour, not a blanket veto target.
                    if (ownedCandidate != null && ownedCandidate.getEnd() != null
                            && !ownedCandidate.reachesTarget()) {
                        BlockPos nextNode = firstActionableNode(ownedCandidate, named.getBlockPos());
                        if (nextNode != null && nextNode.getY() < e.stand.getY()
                                && ownedCandidate.getEnd().getBlockPos().getY() > e.stand.getY()
                                && CrossedNavigationHelper.isEntireTerrainSafePath(
                                        named, ownedCandidate, named.getMaximumPlannedDrop())) {
                            e.lowerFirstHigherLiveFrames++;
                            LOGGER.info("BUILT_STEP_HEIGHT event=LOWER_FIRST_HIGHER_LIVE_PATH "
                                            + "tick={} next={} end={} stand={} actor={} ",
                                    tick, nextNode, ownedCandidate.getEnd().getBlockPos(),
                                    e.stand, named.getBlockPos());
                        }
                    }
                    // Only a SMALL collision-resolved live-target drift, not a
                    // teleport or new player identity, is allowed in this phase.
                    Vec3d playerLocal = c.getRelative(highPlayer.getPos());
                    if (playerLocal.x < 16.3D) {
                        highPlayer.move(MovementType.SELF, new Vec3d(0.045D, -0.08D, 0.0D));
                    } else {
                        highPlayer.move(MovementType.SELF, new Vec3d(-0.045D, -0.08D, 0.0D));
                    }
                    check(c, highPlayer.getPos().distanceTo(e.previousPlayer) <= 0.20D
                                    && hasFootSupport(c, highPlayer),
                            "high player was moved without physical collision/support", e, c, named);
                    e.actorTravelAfterLanding += Math.hypot(actor.x - e.previousActor.x,
                            actor.z - e.previousActor.z);
                    e.bestDistanceAfterLanding = Math.min(e.bestDistanceAfterLanding,
                            actor.distanceTo(highPlayer.getPos()));
                    double perTickTravel = actor.distanceTo(e.previousActor);
                    e.idleAfterLanding = perTickTravel < 0.012D
                            ? e.idleAfterLanding + 1 : 0;
                    e.maximumIdleAfterLanding = Math.max(e.maximumIdleAfterLanding,
                            e.idleAfterLanding);
                    check(c, e.idleAfterLanding <= 28,
                            "no continued physical movement toward the high target for 29 ticks",
                            e, c, named);
                    double fromStand = Math.hypot(actor.x - (e.stand.getX() + 0.5D),
                            actor.z - (e.stand.getZ() + 0.5D));
                    e.lowestFeetAfterLanding = Math.min(e.lowestFeetAfterLanding, actor.y);
                    boolean safeDownUpEvidence = e.lowerFirstHigherPartialSamples > 0
                            || e.completeFirstLowerSamples > 0 || e.lowerFirstHigherLiveFrames > 0;
                    if (actor.y < e.stand.getY() - 0.25D) {
                        check(c, safeDownUpEvidence && actor.y >= e.stand.getY() - 1.18D,
                                "FIRST WRONG TRANSITION: unverified/downward cliff lost built height",
                                e, c, named);
                        if (named.isOnGround() && hasFootSupport(c, named)
                                && actor.y <= e.stand.getY() - 0.75D) {
                            e.descendedOneSupportedLevel = true;
                            if (e.firstPhysicalDropTick < 0) {
                                e.firstPhysicalDropTick = tick;
                                LOGGER.info("BUILT_STEP_HEIGHT event=REAL_ONE_LEVEL_DETOUR_LANDING "
                                                + "tick={} feet={} builtStand={}",
                                        tick, actor.y, e.stand);
                            }
                        }
                    }
                    if (named.isOnGround() && hasFootSupport(c, named)) {
                        e.bestGroundedDistanceAfterLanding = Math.min(
                                e.bestGroundedDistanceAfterLanding,
                                actor.distanceTo(highPlayer.getPos()));
                        e.highestGroundedFeetAfterLanding = Math.max(
                                e.highestGroundedFeetAfterLanding, actor.y);
                        if (actor.y >= e.stand.getY() + 1.95D) {
                            if (!e.supportedTwoBlockRise) {
                                LOGGER.info("BUILT_STEP_HEIGHT event=SECOND_SUPPORTED_RISE "
                                                + "tick={} feet={} gainedStand={} gap={}",
                                        tick, actor.y, e.stand,
                                        actor.distanceTo(highPlayer.getPos()));
                            }
                            e.supportedTwoBlockRise = true;
                        }
                        if (e.descendedOneSupportedLevel && actor.y >= e.stand.getY() - 0.15D) {
                            e.regainedBuiltStand = true;
                            if (e.physicallyRecoveredTick < 0) e.physicallyRecoveredTick = tick;
                        }
                        if (e.descendedOneSupportedLevel && actor.y >= e.stand.getY() + 0.85D) {
                            e.climbedAboveBuiltStand = true;
                            LOGGER.info("BUILT_STEP_HEIGHT event=DELAYED_PHYSICAL_HIGHER_LANDING "
                                            + "tick={} feet={} stand={} firstDrop={} ",
                                    tick, actor.y, e.stand, e.firstPhysicalDropTick);
                        }
                    }
                    check(c, fromStand <= 4.0D || actor.y >= e.stand.getY() + 0.8D
                                    || actor.distanceTo(highPlayer.getPos()) <= e.distanceAtLanding - 0.75D
                                    || safeDownUpEvidence && fromStand <= 10.0D,
                            "early partial sent the actor far sideways without high-ground progress",
                            e, c, named);
                    check(c, c.getWorld().getBlockState(e.support).isOf(Blocks.COBBLESTONE),
                            "newly constructed support vanished during owned ascent hold", e, c, named);
                    check(c, named.getBuildBlocksAvailable() >= 0
                                    && named.getBuildBlocksAvailable() <= e.budgetAtSelection - 1,
                            "post-step continuation created construction blocks from nothing",
                            e, c, named);
                    if ((tick - e.landedTick) % 4L == 0L) {
                        observeLowerPartial(c, named, highPlayer, e);
                    }
                }
                boolean genuineDownUpCandidate = e.lowerFirstHigherPartialSamples > 0
                        || e.completeFirstLowerSamples > 0 || e.descendedOneSupportedLevel;
                int observationWindow = genuineDownUpCandidate
                        ? POST_LANDING_DETOUR_WINDOW : POST_LANDING_WINDOW;
                if (tick >= e.landedTick + observationWindow) {
                    check(c, e.safeUpperPath && e.physicallyLanded
                                    && e.supportedTwoBlockRise
                                    && e.distanceAtLanding - e.bestGroundedDistanceAfterLanding >= 1.5D
                                    && e.actorTravelAfterLanding >= 0.7D
                                    && (!e.descendedOneSupportedLevel
                                            || e.regainedBuiltStand && e.climbedAboveBuiltStand
                                                && e.physicallyRecoveredTick > e.firstPhysicalDropTick),
                            "no independently safe upper route and physically supported"
                                    + " second +2Y climb, >=1.5 grounded closing, or safe detour recovery",
                            e, c, named);
                    // The original A2 first-down/higher-terminal race is NOT
                    // represented unless its separate witness is nonzero.
                    // This required test proves sustained physical construction
                    // pursuit, not an artificial route-competition victory.
                    LOGGER.info("BUILT_STEP_HEIGHT event=VERIFIED_CONSTRUCTIVE_POST_STEP_ASCENT "
                                    + "lowerFirstHigherObserved={} {}",
                            e.lowerFirstHigherPartialSamples > 0,
                            e.receipt(c, named));
                    named.discard();
                    highPlayer.discard();
                    startCompleteDownUpControl(c, e);
                }
            }
            e.previousActor = actor;
            e.previousPlayer = highPlayer.getPos();
        });
    }

    /**
     * Independent negative control. Keep the original high Survival player
     * alive while replacing the mob's live target with a DIFFERENT, reachable
     * Survival player during a real selected PLACE_STEP windup. The existing
     * exact source, mutation cell, construction budget and coordinator lease
     * must not survive that target-identity change. No path is fabricated, and
     * the test never invokes a production cancel/stop method itself.
     */
    @GameTest(templateName = ARENA, batchId = "named_real_step_identity_swap_cancels_precommit",
            tickLimit = 600, required = true)
    public void changedLivePlayerIdentityCancelsUncommittedStepAndReleasesOwner(TestContext c) {
        prepareArena(c);
        prepareOakCanopy(c);
        PlayerEntity original = c.createMockPlayer(GameMode.SURVIVAL);
        original.refreshPositionAndAngles(
                Vec3d.ofBottomCenter(c.getAbsolutePos(new BlockPos(14, 9, 7))), 0, 0);
        original.setInvulnerable(true);
        original.setOnGround(true);

        // An independent valid target, on the original real bedrock floor.
        // Its identity AND destination differ; do not kill, teleport or
        // invalidate the original player to trigger owner cleanup.
        PlayerEntity replacement = c.createMockPlayer(GameMode.SURVIVAL);
        replacement.refreshPositionAndAngles(
                Vec3d.ofBottomCenter(c.getAbsolutePos(new BlockPos(4, 2, 7))), 0, 0);
        replacement.setInvulnerable(true);
        replacement.setOnGround(true);
        c.assertTrue(replacement != original && hasFootSupport(c, replacement),
                "the replacement must be a different, grounded, live player");

        NamedCrewCrossedEntity named = c.spawnEntity(
                ModEntities.NAMED_CREW_CROSSED, new BlockPos(8, 2, 7));
        GameTestEntityAccess.restoreDefaultGoals(named);
        GameTestEntityAccess.clearTargetGoals(named);
        named.setPersistent();
        named.setOnGround(true);
        named.refreshBuildBlockBudget();
        named.setTarget(original);
        CrossedTraversalGoal goal = named.getTraversalGoal();

        long[] swappedAt = {-1L};
        BlockPos[] oldMutation = {null};
        TraversalObjective[] oldLeaseObjective = {null};
        int[] budget = {-1};
        c.runAtEveryTick(() -> {
            long tick = c.getTick();
            c.assertTrue(named.isAlive() && !named.isRemoved(),
                    "the live Named must survive a precommit target identity change");
            if (swappedAt[0] < 0L) {
                c.assertTrue(original.isAlive() && named.getTarget() == original,
                        "the initial exact task must be pursuing the original player");
                if (goal.getDebugSummary().startsWith("terrain PLACE_STEP/WINDUP")) {
                    Object action = field(goal, "pendingAction");
                    c.assertTrue(action != null,
                            "real PLACE_STEP windup must have a pending exact action");
                    BlockPos source = actionPos(action, "sourcePos");
                    BlockPos support = actionPos(action, "blockPos");
                    BlockPos stand = actionPos(action, "standPos");
                    boolean pertinent = stand.equals(support.up())
                            && stand.getY() == source.getY() + 1
                            && original.getBlockPos().getY() >= stand.getY() + 3
                            && horizontalSquared(stand, original.getBlockPos()) <= 100
                            && c.getWorld().getBlockState(support).isAir();
                    if (pertinent) {
                        TraversalObjective task =
                                (TraversalObjective) field(goal, "pendingConstructionObjective");
                        c.assertTrue(task != null && task.kind() == TraversalObjective.Kind.PURSUIT
                                        && task.target() == original && task.token() != null,
                                "the selected mutation must belong to this original live player");
                        c.assertTrue(Boolean.TRUE.equals(field(goal, "plannedRouteReserved")),
                                "the real selected PLACE_STEP must own its planned route");
                        String ownedRoute = CrossedTerrainCoordinator.getSharedRouteDebugSummary(
                                named, task.position(), task.token());
                        c.assertTrue(ownedRoute.contains("self:PLACE_STEP@"),
                                "precommit fixture did not actually own the exact step route: "
                                        + ownedRoute);
                        oldMutation[0] = support.toImmutable();
                        oldLeaseObjective[0] = task;
                        budget[0] = named.getBuildBlocksAvailable();
                        swappedAt[0] = tick;
                        // Only switch the live target. All cancellation,
                        // invalidation and lease release must come from AI.
                        named.setTarget(replacement);
                        c.assertTrue(named.getTarget() == replacement
                                        && named.isValidLiveTarget(replacement),
                                "the replacement must become the actual live pursuit target");
                        LOGGER.info("BUILT_STEP_NEGATIVE event=IDENTITY_SWITCH_DURING_REAL_WINDUP "
                                        + "tick={} source={} mutation={} stand={} old={} new={} "
                                        + "budget={} originalRoute={}",
                                tick, source, support, stand,
                                original.getUuid(), replacement.getUuid(), budget[0], ownedRoute);
                    }
                }
                c.assertTrue(tick < STEP_DISCOVERY_LIMIT,
                        "negative fixture did not observe a qualifying real PLACE_STEP windup");
                return;
            }

            c.assertTrue(original.isAlive() && !original.isRemoved(),
                    "the original player must remain alive (identity change, not removal)");
            c.assertTrue(replacement.isAlive() && named.getTarget() == replacement
                            && named.isValidLiveTarget(replacement),
                    "the replacement must remain the same valid live target");
            c.assertTrue(c.getWorld().getBlockState(oldMutation[0]).isAir(),
                    "FIRST WRONG MUTATION: obsolete PLACE_STEP placed after target identity changed");
            c.assertEquals(named.getBuildBlocksAvailable(), budget[0],
                    "an obsolete selected PLACE_STEP must not debit construction budget");

            if (tick >= swappedAt[0] + 2L) {
                c.assertTrue(field(goal, "pendingAction") == null
                                && field(goal, "pendingConstructionObjective") == null,
                        "old exact terrain task and its owner objective were not cleared");
                c.assertTrue(Boolean.FALSE.equals(field(goal, "plannedRouteReserved"))
                                && !goal.hasTerrainAccessPrivilege(),
                        "stale construction access privilege or reserved route survived");
                String oldRoute = CrossedTerrainCoordinator.getSharedRouteDebugSummary(
                        named, oldLeaseObjective[0].position(), oldLeaseObjective[0].token());
                c.assertTrue(!oldRoute.contains("self:"),
                        "old target's exact planned route was not released: " + oldRoute);
                LOGGER.info("BUILT_STEP_NEGATIVE event=OLD_OWNER_CLEAN tick={} "
                                + "mutation={} budget={} oldRoute={} currentGoal={}",
                        tick, oldMutation[0], named.getBuildBlocksAvailable(),
                        oldRoute, goal.getDebugSummary());
            }
            if (tick >= swappedAt[0] + 8L) {
                LOGGER.info("BUILT_STEP_NEGATIVE_RESULT pass=true kind=identity_change "
                                + "observedWindup={} canceledWithoutMutation={} "
                                + "oldOwnerReleased={} oldTargetStillAlive=true "
                                + "replacementStillLive=true",
                        swappedAt[0], c.getWorld().getBlockState(oldMutation[0]).isAir(),
                        !CrossedTerrainCoordinator.getSharedRouteDebugSummary(
                                named, oldLeaseObjective[0].position(),
                                oldLeaseObjective[0].token()).contains("self:"));
                named.discard();
                original.discard();
                replacement.discard();
                c.complete();
            }
        });
    }

    /**
     * Independent negative control for a real selected PLACE_STEP: before its
     * exact windup can place a block, obstruct the future stand's HEAD cell
     * with a real, solid, unbreakable block. The target identity does NOT
     * change. A stale terrain snapshot, permit or owner lease must not turn
     * this invalidated step into a mutation. We inspect the actual pending
     * action and coordinator lease, never inject a synthetic path or permit.
     */
    @GameTest(templateName = ARENA, batchId = "named_real_step_headroom_invalidation_precommit",
            tickLimit = 600, required = true)
    public void blockedLiveStepHeadroomCancelsUncommittedMutationAndExactOwner(TestContext c) {
        prepareArena(c);
        prepareOakCanopy(c);
        PlayerEntity target = c.createMockPlayer(GameMode.SURVIVAL);
        target.refreshPositionAndAngles(
                Vec3d.ofBottomCenter(c.getAbsolutePos(new BlockPos(14, 9, 7))), 0, 0);
        target.setInvulnerable(true);
        target.setOnGround(true);
        NamedCrewCrossedEntity named = c.spawnEntity(
                ModEntities.NAMED_CREW_CROSSED, new BlockPos(8, 2, 7));
        GameTestEntityAccess.restoreDefaultGoals(named);
        GameTestEntityAccess.clearTargetGoals(named);
        named.setPersistent();
        named.setOnGround(true);
        named.refreshBuildBlockBudget();
        named.setTarget(target);
        CrossedTraversalGoal goal = named.getTraversalGoal();

        long[] obstructedAt = {-1L};
        BlockPos[] originalMutation = {null};
        BlockPos[] headroom = {null};
        TraversalObjective[] selectedObjective = {null};
        int[] originalBudget = {-1};
        c.runAtEveryTick(() -> {
            long tick = c.getTick();
            c.assertTrue(named.isAlive() && !named.isRemoved()
                            && target.isAlive() && !target.isRemoved()
                            && named.getTarget() == target && named.isValidLiveTarget(target),
                    "the original same live target and Named must survive headroom obstruction");
            if (obstructedAt[0] < 0L) {
                if (goal.getDebugSummary().startsWith("terrain PLACE_STEP/WINDUP")) {
                    Object action = field(goal, "pendingAction");
                    c.assertTrue(action != null,
                            "actual PLACE_STEP windup must hold its selected exact action");
                    BlockPos source = actionPos(action, "sourcePos");
                    BlockPos mutation = actionPos(action, "blockPos");
                    BlockPos stand = actionPos(action, "standPos");
                    BlockPos obstruction = stand.up();
                    boolean relevant = stand.equals(mutation.up())
                            && stand.getY() == source.getY() + 1
                            && target.getBlockPos().getY() >= stand.getY() + 3
                            && horizontalSquared(stand, target.getBlockPos()) <= 100
                            && named.isOnGround() && hasFootSupport(c, named)
                            && c.getWorld().getBlockState(mutation).isAir()
                            && c.getWorld().getBlockState(stand).isAir()
                            && c.getWorld().getBlockState(obstruction).isAir()
                            // Do not alter terrain inside the actor's real body.
                            && !named.getBoundingBox().intersects(new Box(obstruction));
                    if (relevant) {
                        TraversalObjective task =
                                (TraversalObjective) field(goal, "pendingConstructionObjective");
                        c.assertTrue(task != null
                                        && task.kind() == TraversalObjective.Kind.PURSUIT
                                        && task.target() == target
                                        && task.token() != null,
                                "real selected step must belong to its exact live pursuit");
                        c.assertTrue(Boolean.TRUE.equals(field(goal, "plannedRouteReserved")),
                                "real selected step must have its own planned route lease");
                        String route = CrossedTerrainCoordinator.getSharedRouteDebugSummary(
                                named, task.position(), task.token());
                        c.assertTrue(route.contains("self:PLACE_STEP@" + mutation.toShortString()),
                                "fixture must confirm real ownership of this exact step: " + route);
                        originalMutation[0] = mutation.toImmutable();
                        headroom[0] = obstruction.toImmutable();
                        selectedObjective[0] = task;
                        originalBudget[0] = named.getBuildBlocksAvailable();
                        obstructedAt[0] = tick;

                        // The actual world collision at the future head position
                        // invalidates this exact step before its placement tick.
                        c.setBlockState(localBlock(c, obstruction), Blocks.BEDROCK);
                        c.assertTrue(c.getWorld().getBlockState(obstruction).isOf(Blocks.BEDROCK)
                                        && !CrossedNavigationHelper.isValidGroundPos(
                                                c.getWorld(), stand)
                                        && !insideSolid(c, named),
                                "placed obstruction must physically close headroom without"
                                        + " intersecting the currently grounded actor");
                        LOGGER.info("BUILT_STEP_NEGATIVE event=HEADROOM_BLOCKED_DURING_REAL_WINDUP "
                                        + "tick={} source={} mutation={} stand={} head={} "
                                        + "budget={} exactOwnedRoute={}",
                                tick, source, mutation, stand, obstruction,
                                originalBudget[0], route);
                    }
                }
                c.assertTrue(tick < STEP_DISCOVERY_LIMIT,
                        "headroom fixture never observed a safe-to-obstruct actual PLACE_STEP windup");
                return;
            }

            c.assertTrue(c.getWorld().getBlockState(headroom[0]).isOf(Blocks.BEDROCK),
                    "physical headroom obstruction unexpectedly disappeared");
            c.assertTrue(c.getWorld().getBlockState(originalMutation[0]).isAir(),
                    "FIRST WRONG MUTATION: canceled step placed under blocked real headroom");
            c.assertEquals(named.getBuildBlocksAvailable(), originalBudget[0],
                    "blocked uncommitted PLACE_STEP must never debit the build budget");
            c.assertTrue(!insideSolid(c, named),
                    "headroom invalidation may not clip the actor into a real block");
            if (tick >= obstructedAt[0] + 2L) {
                // Replanning an entirely different, newly valid exact action
                // is allowed. Reject the ORIGINAL action/lease, rather than
                // forbidding all future terrain ownership for this live target.
                Object liveAction = field(goal, "pendingAction");
                if (liveAction == null) {
                    c.assertTrue(field(goal, "pendingConstructionObjective") == null
                                    && Boolean.FALSE.equals(field(goal, "plannedRouteReserved"))
                                    && !goal.hasTerrainAccessPrivilege(),
                            "canceled step retained task owner, privilege or lease without a task");
                } else {
                    c.assertTrue(!actionPos(liveAction, "blockPos").equals(originalMutation[0]),
                            "invalidated PLACE_STEP was reused at the obstructed mutation cell");
                }
                String oldRoute = CrossedTerrainCoordinator.getSharedRouteDebugSummary(
                        named, selectedObjective[0].position(), selectedObjective[0].token());
                c.assertTrue(!oldRoute.contains("self:PLACE_STEP@"
                                + originalMutation[0].toShortString()),
                        "blocked original step still holds its exact owner lease: " + oldRoute);
                LOGGER.info("BUILT_STEP_NEGATIVE event=BLOCKED_STEP_OWNER_CLEAN tick={} "
                                + "mutation={} budget={} oldRoute={} goal={}",
                        tick, originalMutation[0], named.getBuildBlocksAvailable(),
                        oldRoute, goal.getDebugSummary());
            }
            if (tick >= obstructedAt[0] + 8L) {
                LOGGER.info("BUILT_STEP_NEGATIVE_RESULT pass=true kind=blocked_headroom "
                                + "trigger={} staleMutation=false staleBudgetDebit=false "
                                + "exactOwnerReleased=true sameTargetStillLive=true",
                        obstructedAt[0]);
                named.discard();
                target.discard();
                c.complete();
            }
        });
    }

    /**
     * Independent physical precommit failure: destroy the REAL cobblestone
     * supporting a Named standing at the source of a selected PLACE_STEP.
     * Its one-block drop onto the existing arena bedrock is observed through
     * vanilla movement/collisions, not teleportation or a synthetic Path.
     * The selected step must never spend its permit or retain its old lease.
     */
    @GameTest(templateName = ARENA, batchId = "named_real_step_source_support_removed_precommit",
            tickLimit = 600, required = true)
    public void removedPhysicalSourceSupportCancelsSelectedStepWithoutStaleCommit(TestContext c) {
        prepareArena(c);
        prepareOakCanopy(c);
        PlayerEntity target = c.createMockPlayer(GameMode.SURVIVAL);
        target.refreshPositionAndAngles(
                Vec3d.ofBottomCenter(c.getAbsolutePos(new BlockPos(14, 9, 7))), 0, 0);
        target.setInvulnerable(true);
        target.setOnGround(true);

        NamedCrewCrossedEntity named = c.spawnEntity(
                ModEntities.NAMED_CREW_CROSSED, new BlockPos(8, 2, 7));
        GameTestEntityAccess.restoreDefaultGoals(named);
        GameTestEntityAccess.clearTargetGoals(named);
        named.setPersistent();
        named.setOnGround(true);
        named.refreshBuildBlockBudget();
        named.setTarget(target);
        CrossedTraversalGoal goal = named.getTraversalGoal();

        long[] removedAt = {-1L};
        BlockPos[] oldMutation = {null};
        BlockPos[] removedSupport = {null};
        TraversalObjective[] originalTask = {null};
        int[] budgetBefore = {-1};
        double[] originalFeetY = {Double.NaN};
        boolean[] sawUnpoweredFall = {false};
        boolean[] supportedLowerLanding = {false};
        boolean[] ownerReleased = {false};

        c.runAtEveryTick(() -> {
            long tick = c.getTick();
            c.assertTrue(named.isAlive() && !named.isRemoved()
                            && target.isAlive() && !target.isRemoved()
                            && named.getTarget() == target && named.isValidLiveTarget(target),
                    "support-loss control must retain the same live Survival target and Named");
            if (removedAt[0] < 0L) {
                if (goal.getDebugSummary().startsWith("terrain PLACE_STEP/WINDUP")) {
                    Object action = field(goal, "pendingAction");
                    c.assertTrue(action != null,
                            "a selected real PLACE_STEP must have its live pending action");
                    BlockPos source = actionPos(action, "sourcePos");
                    BlockPos mutation = actionPos(action, "blockPos");
                    BlockPos stand = actionPos(action, "standPos");
                    BlockPos currentSupport = source.down();
                    Box body = named.getBoundingBox();
                    // A previous REAL cobblestone placement holds the whole
                    // actor footprint above the bedrock safety floor. Removing
                    // it has a single, objectively observable physical effect.
                    boolean exact = stand.equals(mutation.up())
                            && stand.getY() == source.getY() + 1
                            && source.equals(named.getBlockPos())
                            && target.getBlockPos().getY() >= stand.getY() + 3
                            && horizontalSquared(stand, target.getBlockPos()) <= 100
                            && named.isOnGround() && hasFootSupport(c, named)
                            && c.getWorld().getBlockState(mutation).isAir()
                            && c.getWorld().getBlockState(currentSupport).isOf(Blocks.COBBLESTONE)
                            && c.getWorld().getBlockState(currentSupport.down()).isOf(Blocks.BEDROCK)
                            && body.minX >= source.getX() + 0.02D
                            && body.maxX <= source.getX() + 0.98D
                            && body.minZ >= source.getZ() + 0.02D
                            && body.maxZ <= source.getZ() + 0.98D;
                    if (exact) {
                        TraversalObjective task =
                                (TraversalObjective) field(goal, "pendingConstructionObjective");
                        c.assertTrue(task != null && task.kind() == TraversalObjective.Kind.PURSUIT
                                        && task.target() == target && task.token() != null,
                                "selected real support-loss action must own the original pursuit");
                        c.assertTrue(Boolean.TRUE.equals(field(goal, "plannedRouteReserved")),
                                "selected real step must own a planned-route lease before removal");
                        String route = CrossedTerrainCoordinator.getSharedRouteDebugSummary(
                                named, task.position(), task.token());
                        c.assertTrue(route.contains("self:PLACE_STEP@" + mutation.toShortString()),
                                "source-loss fixture must own this exact original step lease: " + route);

                        oldMutation[0] = mutation.toImmutable();
                        removedSupport[0] = currentSupport.toImmutable();
                        originalTask[0] = task;
                        budgetBefore[0] = named.getBuildBlocksAvailable();
                        originalFeetY[0] = named.getY();
                        removedAt[0] = tick;
                        c.setBlockState(localBlock(c, currentSupport), Blocks.AIR);
                        c.assertTrue(c.getWorld().getBlockState(currentSupport).isAir()
                                        && !hasFootSupport(c, named)
                                        && !insideSolid(c, named),
                                "removing the exact source's physical cobble must remove all foot support");
                        LOGGER.info("BUILT_STEP_NEGATIVE event=REAL_SOURCE_SUPPORT_REMOVED "
                                        + "tick={} source={} removed={} mutation={} stand={} "
                                        + "feet={} budget={} route={}",
                                tick, source, currentSupport, mutation, stand,
                                originalFeetY[0], budgetBefore[0], route);
                    }
                }
                c.assertTrue(tick < STEP_DISCOVERY_LIMIT,
                        "never saw a physically supported selected PLACE_STEP with removable cobble");
                return;
            }

            c.assertTrue(!insideSolid(c, named),
                    "removing real source support must not embed the Named in solid collision");
            c.assertTrue(named.getY() >= originalFeetY[0] - 1.12D,
                    "source-support removal caused a fall deeper than the real one-block bedrock floor");
            c.assertTrue(c.getWorld().getBlockState(oldMutation[0]).isAir(),
                    "FIRST WRONG MUTATION: old PLACE_STEP placed after its real source vanished");
            sawUnpoweredFall[0] |= !named.isOnGround()
                    && named.getY() < originalFeetY[0] - 0.02D;
            supportedLowerLanding[0] |= sawUnpoweredFall[0]
                    && named.isOnGround() && hasFootSupport(c, named)
                    && named.getY() <= originalFeetY[0] - 0.85D;

            // Cover the original real step's observed t51->t54 placement
            // deadline with budget remaining intact. After this interval a
            // different, newly planned safe task may legitimately spend.
            if (tick <= removedAt[0] + 5L) {
                c.assertEquals(named.getBuildBlocksAvailable(), budgetBefore[0],
                        "old PLACE_STEP must not debit budget after its source loses support");
            }
            if (tick >= removedAt[0] + 2L) {
                Object currentAction = field(goal, "pendingAction");
                if (currentAction == null) {
                    c.assertTrue(field(goal, "pendingConstructionObjective") == null
                                    && Boolean.FALSE.equals(field(goal, "plannedRouteReserved"))
                                    && !goal.hasTerrainAccessPrivilege(),
                            "orphaned old support-loss action kept objective, route or terrain privilege");
                } else {
                    c.assertTrue(!actionPos(currentAction, "blockPos").equals(oldMutation[0]),
                            "obsolete exact step was reused at the same unsupported mutation cell");
                }
                String staleRoute = CrossedTerrainCoordinator.getSharedRouteDebugSummary(
                        named, originalTask[0].position(), originalTask[0].token());
                c.assertTrue(!staleRoute.contains("self:PLACE_STEP@"
                                + oldMutation[0].toShortString()),
                        "old support-loss PLACE_STEP lease was not released: " + staleRoute);
                if (!ownerReleased[0]) {
                    ownerReleased[0] = true;
                    LOGGER.info("BUILT_STEP_NEGATIVE event=REMOVED_SUPPORT_OWNER_CLEAN "
                                    + "tick={} oldMutation={} oldLease={} budget={} actorY={}",
                            tick, oldMutation[0], staleRoute,
                            named.getBuildBlocksAvailable(), named.getY());
                }
            }
            if (tick >= removedAt[0] + 16L) {
                c.assertTrue(sawUnpoweredFall[0] && supportedLowerLanding[0]
                                && ownerReleased[0],
                        "removed real support must produce an airborne one-block descent, "
                                + "supported lower landing and exact old-owner cleanup");
                LOGGER.info("BUILT_STEP_NEGATIVE_RESULT pass=true kind=removed_source_support "
                                + "selectedTick={} realFall={} groundedLower={} "
                                + "staleStepUnmodified={} originalLeaseReleased={}",
                        removedAt[0], sawUnpoweredFall[0], supportedLowerLanding[0],
                        c.getWorld().getBlockState(oldMutation[0]).isAir(), ownerReleased[0]);
                named.discard();
                target.discard();
                c.complete();
            }
        });
    }

    private static void observeLowerPartial(TestContext c, NamedCrewCrossedEntity named,
            PlayerEntity highPlayer, Evidence e) {
        Path fresh = CrossedNaturalPathProbe.findFreshPathTo(named, highPlayer, 0);
        if (fresh == null || fresh.getEnd() == null) {
            LOGGER.info("BUILT_STEP_HEIGHT event=LOWER_PATH_PROBE tick={} result={} "
                            + "actor={} target={}", c.getTick(),
                    fresh == null ? "NULL" : "NO_END", named.getBlockPos(),
                    highPlayer.getBlockPos());
            return;
        }
        int highestRemaining = Integer.MIN_VALUE;
        for (int i = Math.max(0, fresh.getCurrentNodeIndex()); i < fresh.getLength(); i++) {
            highestRemaining = Math.max(highestRemaining, fresh.getNode(i).getBlockPos().getY());
        }
        // Vanilla's current node often repeats the actor's stand. The first
        // actionable NEXT cell, not the terminal height, decides whether a
        // route initially sacrifices the height that was physically gained.
        BlockPos firstNext = firstActionableNode(fresh, named.getBlockPos());
        BlockPos terminal = fresh.getEnd().getBlockPos();
        boolean firstLower = firstNext != null && firstNext.getY() < e.stand.getY();
        boolean terminalHigher = terminal.getY() > e.stand.getY()
                && highestRemaining > e.stand.getY();
        boolean entireSafe = CrossedNavigationHelper.isEntireTerrainSafePath(
                named, fresh, named.getMaximumPlannedDrop());
        LOGGER.info("BUILT_STEP_HEIGHT event=LOWER_PATH_PROBE tick={} actor={} target={} "
                        + "firstNext={} firstLower={} end={} terminalHigher={} "
                        + "reaches={} entireSafe={} length={} currentNode={} "
                        + "highestRemainingY={} gainedStandY={}",
                c.getTick(), named.getBlockPos(), highPlayer.getBlockPos(),
                firstNext, firstLower, terminal, terminalHigher,
                fresh.reachesTarget(), entireSafe,
                fresh.getLength(), fresh.getCurrentNodeIndex(), highestRemaining,
                e.stand.getY());
        if (firstLower && terminalHigher) {
            if (!entireSafe) {
                e.unsafeFirstLowerHigherSamples++;
            } else if (fresh.reachesTarget()) {
                // A complete safe down/up solution is NOT a bad partial and
                // must remain authoritative over step-continuation preferences.
                e.completeFirstLowerSamples++;
                LOGGER.info("BUILT_STEP_HEIGHT event=SAFE_COMPLETE_DOWN_UP_OPTION "
                        + "tick={} first={} end={}", c.getTick(), firstNext, terminal);
            } else {
                e.lowerFirstHigherPartialSamples++;
                if (e.firstLowerHigherTick < 0) e.firstLowerHigherTick = c.getTick();
                LOGGER.info("BUILT_STEP_HEIGHT event=SAFE_FIRST_LOWER_HIGHER_PARTIAL "
                                + "tick={} first={} terminal={} maxNodeY={} "
                                + "upperWalkIndependentlyCertified={}",
                        c.getTick(), firstNext, terminal, highestRemaining,
                        e.safeUpperPath);
            }
        }
        if (fresh.reachesTarget() || !entireSafe) return;
        if (terminal.getY() < e.stand.getY()
                && highestRemaining <= e.stand.getY()) {
            e.lowerPartialSamples++;
            LOGGER.info("BUILT_STEP_HEIGHT event=LOWER_ONLY_NONREACHING_PARTIAL tick={} end={} "
                            + "highestY={} stand={}", c.getTick(),
                    terminal, highestRemaining, e.stand);
        }
    }

    /** First real future node; a vanilla path commonly begins on the actor's own cell. */
    private static BlockPos firstActionableNode(Path path, BlockPos actor) {
        if (path == null) return null;
        for (int i = Math.max(0, path.getCurrentNodeIndex()); i < path.getLength(); i++) {
            BlockPos node = path.getNode(i).getBlockPos();
            if (!node.equals(actor)) return node;
        }
        return null;
    }

    private static void installAndVerifyUpperWalk(TestContext c, NamedCrewCrossedEntity named,
            PlayerEntity player, Evidence e) {
        BlockPos target = player.getBlockPos();
        Direction eastWest = target.getX() >= e.stand.getX() ? Direction.EAST : Direction.WEST;
        Direction northSouth = target.getZ() >= e.stand.getZ() ? Direction.SOUTH : Direction.NORTH;
        Direction[] choices = {eastWest, northSouth, northSouth.getOpposite(), eastWest.getOpposite()};
        // A2 climbed onto a REAL step before vanilla offered a lower, incomplete
        // path. This fixture needs a genuinely reachable upper continuation,
        // not another artificial obstacle. The original diagnostic placed
        // LEAVES then demanded an exact two-node route. Vanilla marks the leaf
        // CELL as PathNodeType.LEAVES (negative penalty), although AIR above
        // leaves can be WALKABLE: that mapping alone does not prove the RED
        // failure. Use ordinary full-block support and inspect the actual
        // returned paths instead of assuming the first candidate is safe.
        LOGGER.info("BUILT_STEP_HEIGHT event=UPPER_SEARCH_BEGIN tick={} stand={} "
                        + "standLocal={} actor={} actorLocal={} actorBox={} target={} "
                        + "targetLocal={} supported={}",
                c.getTick(), e.stand, localBlock(c, e.stand),
                named.getBlockPos(), c.getRelative(named.getPos()), named.getBoundingBox(),
                target, localBlock(c, target),
                hasFootSupport(c, named));
        for (Direction direction : choices) {
            BlockPos first = e.support.offset(direction);
            BlockPos second = first.offset(direction);
            BlockPos firstLocal = localBlock(c, first);
            BlockPos secondLocal = localBlock(c, second);
            boolean firstInside = firstLocal.getX() >= 2 && firstLocal.getX() <= 20
                    && firstLocal.getZ() >= 2 && firstLocal.getZ() <= 13;
            boolean secondInside = secondLocal.getX() >= 2 && secondLocal.getX() <= 20
                    && secondLocal.getZ() >= 2 && secondLocal.getZ() <= 13;
            boolean firstClear = isSafeOrEmptySupportWithHeadroom(c, first);
            boolean secondClear = isSafeOrEmptySupportWithHeadroom(c, second);
            if (!firstInside || !firstClear) {
                LOGGER.info("BUILT_STEP_HEIGHT event=UPPER_SKIP tick={} dir={} "
                                + "first={} supportType={} feetType={} headType={} "
                                + "second={} supportType={} feetType={} headType={} "
                                + "firstInside={} secondInside={} firstClear={} secondClear={}",
                        c.getTick(), direction, firstLocal,
                        c.getWorld().getBlockState(first).getBlock(),
                        c.getWorld().getBlockState(first.up()).getBlock(),
                        c.getWorld().getBlockState(first.up(2)).getBlock(),
                        secondLocal, c.getWorld().getBlockState(second).getBlock(),
                        c.getWorld().getBlockState(second.up()).getBlock(),
                        c.getWorld().getBlockState(second.up(2)).getBlock(),
                        firstInside, secondInside, firstClear, secondClear);
                continue;
            }
            boolean extendTwoCells = secondInside && secondClear;
            boolean placedFirst = c.getWorld().getBlockState(first).isAir();
            boolean placedSecond = extendTwoCells && c.getWorld().getBlockState(second).isAir();
            if (placedFirst) c.setBlockState(firstLocal, Blocks.STONE);
            if (placedSecond) c.setBlockState(secondLocal, Blocks.STONE);

            // Prefer two genuinely safe horizontal steps. Probe the first cell
            // independently: a full route one cell ahead is still an actual
            // upper WALK, and Minecraft can legitimately reject a more distant
            // destination due to a nearby headroom or entry-node restriction.
            // Neither route passes unless vanilla reaches its exact endpoint
            // AND the production full-path geometry/safety validator approves.
            BlockPos[] endpoints = extendTwoCells
                    ? new BlockPos[] {second.up(), first.up()}
                    : new BlockPos[] {first.up()};
            for (BlockPos endpoint : endpoints) {
                Path upper = CrossedNaturalPathProbe.findFreshPathTo(named, endpoint, 0);
                boolean exact = upper != null && upper.reachesTarget()
                        && upper.getEnd() != null
                        && upper.getEnd().getBlockPos().equals(endpoint);
                boolean fullSafe = exact && CrossedNavigationHelper.isEntireTerrainSafePath(
                        named, upper, named.getMaximumPlannedDrop());
                int minY = Integer.MAX_VALUE;
                if (upper != null) {
                    for (int i = 0; i < upper.getLength(); i++) {
                        minY = Math.min(minY, upper.getNode(i).getBlockPos().getY());
                    }
                }
                LOGGER.info("BUILT_STEP_HEIGHT event=UPPER_PATH_PROBE tick={} dir={} "
                                + "stand={} endpoint={} pathEnd={} reaches={} "
                                + "exact={} entireSafe={} nodes={} minNodeY={} "
                                + "actor={} actorFeetY={}",
                        c.getTick(), direction, e.stand, endpoint,
                        upper == null || upper.getEnd() == null ? null : upper.getEnd().getBlockPos(),
                        upper != null && upper.reachesTarget(), exact, fullSafe,
                        upper == null ? 0 : upper.getLength(), minY,
                        named.getBlockPos(), named.getY());
                boolean supportedEnd = CrossedNavigationHelper.isValidGroundPos(
                        c.getWorld(), endpoint);
                if (!fullSafe || !supportedEnd || minY < e.stand.getY()) {
                    LOGGER.info("BUILT_STEP_HEIGHT event=UPPER_NOT_CERTIFIED tick={} dir={} "
                                    + "endpoint={} fullSafe={} supportedEnd={} minY={} gainedY={}",
                            c.getTick(), direction, endpoint, fullSafe, supportedEnd,
                            minY, e.stand.getY());
                    continue;
                }
                e.upperEnd = endpoint.toImmutable();
                e.safeUpperPath = true;
                LOGGER.info("BUILT_STEP_HEIGHT event=SAFE_LEVEL_UPPER_WALK tick={} "
                                + "end={} nodes={} minY={} supportMaterial=STONE "
                                + "firstCreated={} secondCreated={} twoCellCandidate={}",
                        c.getTick(), e.upperEnd, upper.getLength(), minY,
                        placedFirst, placedSecond, extendTwoCells);
                return;
            }
            // A rejected probe is not an excuse to leave artificial terrain
            // behind. Preserve every pre-existing support without modification.
            if (placedFirst) c.setBlockState(firstLocal, Blocks.AIR);
            if (placedSecond) c.setBlockState(secondLocal, Blocks.AIR);
        }
        fail(c, "no actually reachable and collision-safe upper walk from landed stand", e, named);
    }

    private static boolean isSafeOrEmptySupportWithHeadroom(TestContext c, BlockPos support) {
        return (c.getWorld().getBlockState(support).isAir()
                    || c.getWorld().getBlockState(support).isOf(Blocks.COBBLESTONE)
                    || c.getWorld().getBlockState(support).isOf(Blocks.STONE))
                && c.getWorld().getBlockState(support.up()).isAir()
                && c.getWorld().getBlockState(support.up(2)).isAir();
    }

    private static void startCompleteDownUpControl(TestContext c, Evidence e) {
        // Adjacent sealed 3-wide lane: start feet=5, real dip feet=4, end feet=5.
        // There is no cliff bypass and the target is reachable by a COMPLETE route.
        // Negative geometry fixture: an adjacent height-five position with no
        // support at y=4 or y=3 is a cliff, not another walkable ground node.
        BlockPos unsupported = c.getAbsolutePos(new BlockPos(25, 5, 12));
        if (!c.getWorld().getBlockState(unsupported.down()).isAir()
                || !c.getWorld().getBlockState(unsupported.down(2)).isAir()
                || CrossedNavigationHelper.isValidGroundPos(c.getWorld(), unsupported)) {
            throw new AssertionError("NEGATIVE SUPPORT CONTROL: unsupported two-level void was accepted as a stand");
        }
        for (int x = 20; x <= 30; x++) {
            for (int y = 2; y <= 9; y++) {
                c.setBlockState(new BlockPos(x, y, 5), Blocks.BEDROCK);
                c.setBlockState(new BlockPos(x, y, 9), Blocks.BEDROCK);
            }
        }
        for (int z = 6; z <= 8; z++) {
            for (int y = 2; y <= 9; y++) {
                c.setBlockState(new BlockPos(20, y, z), Blocks.BEDROCK);
                c.setBlockState(new BlockPos(30, y, z), Blocks.BEDROCK);
            }
            for (int x = 21; x <= 29; x++) {
                c.setBlockState(new BlockPos(x, x >= 24 && x <= 26 ? 3 : 4, z), Blocks.STONE);
            }
        }
        PlayerEntity player = c.createMockPlayer(GameMode.SURVIVAL);
        player.refreshPositionAndAngles(c.getAbsolute(new Vec3d(28.5D, 5.0D, 7.5D)), 0, 0);
        player.setInvulnerable(true);
        player.setOnGround(true);
        NamedCrewCrossedEntity named =
                c.spawnEntity(ModEntities.NAMED_CREW_CROSSED, new BlockPos(22, 5, 7));
        GameTestEntityAccess.restoreDefaultGoals(named);
        GameTestEntityAccess.clearTargetGoals(named);
        named.refreshPositionAndAngles(c.getAbsolute(new Vec3d(22.5D, 5.0D, 7.5D)), 0, 0);
        named.setPersistent();
        named.setOnGround(true);
        named.refreshBuildBlockBudget();
        named.setTarget(player);
        e.control = named;
        e.controlPlayer = player;
        e.controlPrevious = named.getPos();
        e.controlTick = c.getTick();
        e.unsupportedGroundFrames = 0;
        e.phase = Phase.COMPLETE_DOWN_UP;
        Path safe = CrossedNaturalPathProbe.findFreshPathTo(named, player, 0);
        check(c, safe != null && safe.getEnd() != null && safe.reachesTarget()
                        && CrossedNavigationHelper.isEntireTerrainSafePath(
                                named, safe, named.getMaximumPlannedDrop()),
                "NEGATIVE CONTROL: down-up route must be complete and reachable", e, c, named);
        boolean dip = false, top = false;
        for (int i = 0; i < safe.getLength(); i++) {
            BlockPos node = safe.getNode(i).getBlockPos();
            BlockPos local = localBlock(c, node);
            dip |= local.getX() >= 24 && local.getX() <= 26 && local.getY() == 4;
            top |= local.getX() >= 27 && local.getY() == 5;
        }
        check(c, dip && top, "NEGATIVE CONTROL: full path must actually descend then reascend",
                e, c, named);
        e.completeControlPathNodes = safe.getLength();
        LOGGER.info("BUILT_STEP_HEIGHT event=COMPLETE_DOWN_UP_PATH {}", e.receipt(c, named));
    }

    private static void tickCompleteDownUpControl(TestContext c, Evidence e) {
        NamedCrewCrossedEntity named = e.control;
        PlayerEntity player = e.controlPlayer;
        check(c, named != null && named.isAlive() && player.isAlive()
                        && named.getTarget() == player && named.isValidLiveTarget(player),
                "NEGATIVE CONTROL: full safe route lost its exact target", e, c, named);
        Vec3d actor = named.getPos();
        Vec3d local = c.getRelative(actor);
        e.controlTravel += Math.hypot(actor.x - e.controlPrevious.x,
                actor.z - e.controlPrevious.z);
        e.controlMinimumY = Math.min(e.controlMinimumY, local.y);
        check(c, actor.distanceTo(e.controlPrevious) <= 1.15D && !insideSolid(c, named)
                        && !insideSolid(c, player),
                "NEGATIVE CONTROL: jump/teleport/collision", e, c, named);
        checkGroundSupport(c, named, e, c, named);
        check(c, local.y >= 3.85D && local.x >= 20.5D && local.x <= 30.0D
                        && local.z >= 5.7D && local.z <= 9.3D,
                "NEGATIVE CONTROL: full safe route entered a cliff or left its corridor",
                e, c, named);
        check(c, named.getTraversalGoal().getConstructionStarts() == 0
                        && named.getTraversalGoal().getBreachStarts() == 0,
                "NEGATIVE CONTROL: safe vanilla down-up route must not demand mutations",
                e, c, named);
        if (named.isOnGround() && hasFootSupport(c, named)) {
            e.controlLowerLanding |= local.x >= 24.0D && local.x < 27.0D
                    && Math.abs(local.y - 4.0D) <= 0.18D;
            e.controlUpperReturn |= e.controlLowerLanding && local.x >= 27.0D
                    && Math.abs(local.y - 5.0D) <= 0.18D
                    && actor.distanceTo(player.getPos()) <= 2.7D;
        }
        if (c.getTick() % 10L == 0L) {
            LOGGER.info("BUILT_STEP_HEIGHT_TRACE {}", e.receipt(c, named)
                    + " controlActor=" + local + " controlTarget=" + c.getRelative(player.getPos()));
        }
        if (e.controlUpperReturn) {
            check(c, e.controlTravel >= 4.5D && e.controlMinimumY <= 4.18D
                            && e.completeControlPathNodes >= 4,
                    "NEGATIVE CONTROL: did not traverse a real supported one-step valley",
                    e, c, named);
            LOGGER.info("BUILT_STEP_HEIGHT_RESULT pass=true {}", e.receipt(c, named));
            named.discard();
            player.discard();
            c.complete();
            return;
        }
        check(c, c.getTick() - e.controlTick < CONTROL_LIMIT,
                "NEGATIVE CONTROL: complete safe down-up path was blocked or abandoned",
                e, c, named);
        e.controlPrevious = actor;
    }

    private static void checkGroundSupport(TestContext c, Entity entity,
            Evidence e, TestContext context, NamedCrewCrossedEntity reporter) {
        boolean supported = hasFootSupport(c, entity);
        if (!entity.isOnGround() || supported) {
            e.unsupportedGroundFrames = 0;
            return;
        }
        // Vanilla may retain onGround for a single departure frame while
        // stepping into an ordinary one-block supported dip. A real lower
        // collision face is mandatory; a two-block cliff NEVER passes.
        e.unsupportedGroundFrames++;
        check(c, e.unsupportedGroundFrames <= 2 && hasOneBlockLowerSupport(c, entity),
                "onGround on air / unsafe cliff with no one-level landing collision",
                e, context, reporter);
    }

    private static boolean hasFootSupport(TestContext c, Entity entity) {
        Box body = entity.getBoundingBox();
        return c.getWorld().getBlockCollisions(entity, new Box(
                body.minX + 0.015D, body.minY - 0.13D, body.minZ + 0.015D,
                body.maxX - 0.015D, body.minY - 0.002D, body.maxZ - 0.015D))
                .iterator().hasNext();
    }

    private static boolean hasOneBlockLowerSupport(TestContext c, Entity entity) {
        Box body = entity.getBoundingBox();
        return c.getWorld().getBlockCollisions(entity, new Box(
                body.minX + 0.025D, body.minY - 1.12D, body.minZ + 0.025D,
                body.maxX - 0.025D, body.minY - 0.98D, body.maxZ - 0.025D))
                .iterator().hasNext();
    }

    private static boolean insideSolid(TestContext c, Entity entity) {
        return c.getWorld().getBlockCollisions(entity,
                entity.getBoundingBox().contract(0.015D)).iterator().hasNext();
    }

    private static int horizontalSquared(BlockPos a, BlockPos b) {
        int dx = a.getX() - b.getX(), dz = a.getZ() - b.getZ();
        return dx * dx + dz * dz;
    }

    /**
     * This GameTest's absolute BlockPos -> local transform must use the same
     * Vec3d transform as live entity positions. TestContext#getRelativePos
     * returns mirrored coordinates in this fixture (e.g. -15 instead of 15)
     * and must not be used for geometry, world edits or path-node assertions.
     * Sampling the bottom CENTER preserves the intended integer block cell.
     */
    private static BlockPos localBlock(TestContext context, BlockPos absolute) {
        return BlockPos.ofFloored(context.getRelative(Vec3d.ofBottomCenter(absolute)));
    }

    private static Object field(CrossedTraversalGoal goal, String name) {
        try {
            Field found = CrossedTraversalGoal.class.getDeclaredField(name);
            found.setAccessible(true);
            return found.get(goal);
        } catch (ReflectiveOperationException failure) {
            throw new AssertionError("Cannot observe exact live terrain action " + name, failure);
        }
    }

    private static BlockPos actionPos(Object action, String methodName) {
        try {
            Method method = action.getClass().getDeclaredMethod(methodName);
            method.setAccessible(true);
            return (BlockPos) method.invoke(action);
        } catch (ReflectiveOperationException failure) {
            throw new AssertionError("Cannot inspect original real PLACE_STEP " + methodName, failure);
        }
    }

    private static void check(TestContext c, boolean value, String reason,
            Evidence e, TestContext context, NamedCrewCrossedEntity named) {
        if (!value) fail(c, reason, e, named);
    }

    private static void fail(TestContext c, String reason,
            Evidence e, NamedCrewCrossedEntity named) {
        LOGGER.error("BUILT_STEP_HEIGHT_FAIL reason={} {}", reason, e.receipt(c, named));
        c.throwGameTestException("BUILT_STEP_HEIGHT_FAIL: " + reason
                + " phase=" + e.phase + " support=" + e.support + " stand=" + e.stand
                + " placed=" + e.placedTick + " landed=" + e.landedTick
                + " lowerPartials=" + e.lowerPartialSamples);
    }

    private static void prepareArena(TestContext c) {
        for (int x = 0; x < 32; x++) {
            for (int z = 0; z < 16; z++) {
                c.setBlockState(new BlockPos(x, 1, z), Blocks.BEDROCK);
                for (int y = 2; y < 16; y++) {
                    c.setBlockState(new BlockPos(x, y, z), Blocks.AIR);
                }
            }
        }
        for (int x : new int[] {0, 15, 31}) {
            for (int z : new int[] {0, 15}) {
                ChunkPos chunk = new ChunkPos(c.getAbsolutePos(new BlockPos(x, 2, z)));
                c.getWorld().getChunkManager().addTicket(TICKET, chunk, 31, chunk);
            }
        }
    }

    private static net.minecraft.block.BlockState stableLeaves() {
        return Blocks.OAK_LEAVES.getDefaultState().with(LeavesBlock.PERSISTENT, true);
    }

    private static void prepareOakCanopy(TestContext c) {
        // Exact geometry used in the existing proven natural step windup
        // GameTest: real trunk, deep crown and a high supported Survival target.
        for (int y = 6; y <= 8; y++) {
            for (int x = 10; x <= 14; x++) {
                for (int z = 5; z <= 9; z++) {
                    c.setBlockState(new BlockPos(x, y, z), stableLeaves());
                }
            }
        }
        for (int x = 8; x <= 19; x++) {
            for (int z = 2; z <= 12; z++) {
                c.setBlockState(new BlockPos(x, 8, z), stableLeaves());
            }
        }
        for (int x = 11; x <= 13; x++) {
            for (int z = 6; z <= 8; z++) {
                c.setBlockState(new BlockPos(x, 9, z), stableLeaves());
            }
        }
        for (int y = 2; y <= 8; y++) {
            c.setBlockState(new BlockPos(12, y, 7), Blocks.OAK_LOG);
        }
    }
}
