package com.branrod.crossednomad.gametest;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Comparator;
import java.util.UUID;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;

import com.branrod.crossednomad.entity.NamedCrewCrossedEntity;
import com.branrod.crossednomad.entity.ai.CrossedTraversalGoal;
import com.branrod.crossednomad.entity.ai.TraversalObjective;
import com.branrod.crossednomad.registry.ModEntities;
import com.branrod.crossednomad.util.CrossedNaturalPathProbe;
import com.branrod.crossednomad.util.CrossedNavigationHelper;
import com.branrod.crossednomad.util.CrossedTerrainCoordinator;
import com.branrod.crossednomad.util.CrossedWorldModificationPolicy;

import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.Blocks;
import net.minecraft.block.LeavesBlock;
import net.minecraft.entity.Entity;
import net.minecraft.entity.MovementType;
import net.minecraft.world.TeleportTarget;
import net.minecraft.entity.ai.pathing.Path;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.network.ClientConnection;
import net.minecraft.network.NetworkSide;
import net.minecraft.server.network.ConnectedClientData;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ChunkTicketType;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.test.BeforeBatch;
import net.minecraft.test.AfterBatch;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.GameMode;
import net.minecraft.world.GameRules;
import net.minecraft.world.World;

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
    private static final String LIVE_STEP_PERMISSION_BATCH =
            "named_real_step_permission_removed_during_windup";
    private static Boolean permissionBatchOriginalMobGriefing;

    // This is a server-wide gamerule. GameTest batches run sequentially, and
    // the paired callbacks restore the original value even if a test fails.
    @BeforeBatch(batchId = LIVE_STEP_PERMISSION_BATCH)
    public void saveRealStepPermissionBatchRule(ServerWorld world) {
        permissionBatchOriginalMobGriefing =
                world.getGameRules().getBoolean(GameRules.DO_MOB_GRIEFING);
    }

    @AfterBatch(batchId = LIVE_STEP_PERMISSION_BATCH)
    public void restoreRealStepPermissionBatchRule(ServerWorld world) {
        if (permissionBatchOriginalMobGriefing != null) {
            world.getGameRules().get(GameRules.DO_MOB_GRIEFING)
                    .set(permissionBatchOriginalMobGriefing, world.getServer());
            permissionBatchOriginalMobGriefing = null;
        }
    }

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

    static boolean hasFootSupport(TestContext c, Entity entity) {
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

    static boolean insideSolid(TestContext c, Entity entity) {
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

    static Object field(CrossedTraversalGoal goal, String name) {
        try {
            Field found = CrossedTraversalGoal.class.getDeclaredField(name);
            found.setAccessible(true);
            return found.get(goal);
        } catch (ReflectiveOperationException failure) {
            throw new AssertionError("Cannot observe exact live terrain action " + name, failure);
        }
    }

    static BlockPos actionPos(Object action, String methodName) {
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

    /**
     * A third-party coordinator invalidation can revoke a REAL action's
     * in-progress route lease between the selected PLACE_STEP windup and its
     * irreversible cobblestone placement. We do not forge a path, mutation
     * claim, objective, token or alternate reservation. The coordinator
     * revocation models a lease expiring/replaced externally while the mob's
     * original live player and terrain remain otherwise unchanged.
     */
    @GameTest(templateName = ARENA, batchId = "named_real_step_external_route_lease_revoked",
            tickLimit = 600, required = true)
    public void revokedRealPlannedRouteLeaseMustPreventStaleStepCommit(TestContext c) {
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

        long[] revokedAt = {-1L};
        BlockPos[] revokedMutation = {null};
        TraversalObjective[] revokedObjective = {null};
        int[] originalBudget = {-1};
        c.runAtEveryTick(() -> {
            long tick = c.getTick();
            c.assertTrue(named.isAlive() && !named.isRemoved()
                            && target.isAlive() && !target.isRemoved()
                            && named.getTarget() == target && named.isValidLiveTarget(target),
                    "original live pursuit actor and player must survive lease revocation");
            if (revokedAt[0] < 0L) {
                if (goal.getDebugSummary().startsWith("terrain PLACE_STEP/WINDUP")) {
                    Object action = field(goal, "pendingAction");
                    c.assertTrue(action != null,
                            "fixture must observe a genuinely AI-selected exact step");
                    BlockPos mutation = actionPos(action, "blockPos");
                    BlockPos source = actionPos(action, "sourcePos");
                    BlockPos stand = actionPos(action, "standPos");
                    if (stand.equals(mutation.up())
                            && stand.getY() == source.getY() + 1
                            && target.getBlockPos().getY() >= stand.getY() + 3
                            && c.getWorld().getBlockState(mutation).isAir()
                            && named.isOnGround() && hasFootSupport(c, named)) {
                        TraversalObjective task =
                                (TraversalObjective) field(goal, "pendingConstructionObjective");
                        c.assertTrue(task != null
                                        && task.kind() == TraversalObjective.Kind.PURSUIT
                                        && task.target() == target && task.token() != null
                                        && Boolean.TRUE.equals(field(goal, "plannedRouteReserved")),
                                "real selected step must have a live objective and route reservation");
                        String before = CrossedTerrainCoordinator.getSharedRouteDebugSummary(
                                named, task.position(), task.token());
                        c.assertTrue(before.contains("self:PLACE_STEP@" + mutation.toShortString()),
                                "fixture did not own its original exact coordinator route: " + before);
                        revokedAt[0] = tick;
                        revokedMutation[0] = mutation.toImmutable();
                        revokedObjective[0] = task;
                        originalBudget[0] = named.getBuildBlocksAvailable();
                        // Revoke ONLY the real coordinator's active planned
                        // route. No synthetic replacement owner is installed,
                        // and the Goal's old pending action remains untouched.
                        CrossedTerrainCoordinator.releaseActiveRoute(named);
                        String after = CrossedTerrainCoordinator.getSharedRouteDebugSummary(
                                named, task.position(), task.token());
                        c.assertTrue(!after.contains("self:PLACE_STEP@"
                                        + mutation.toShortString()),
                                "real coordinator lease did not actually expire: " + after);
                        LOGGER.info("BUILT_STEP_NEGATIVE event=REAL_ROUTE_LEASE_REVOKED "
                                        + "tick={} originalMutation={} budget={} before={} after={}",
                                tick, mutation, originalBudget[0], before, after);
                    }
                }
                c.assertTrue(tick < STEP_DISCOVERY_LIMIT,
                        "no real reserved PLACE_STEP windup eligible for lease revocation");
                return;
            }
            c.assertTrue(c.getWorld().getBlockState(revokedMutation[0]).isAir(),
                    "FIRST WRONG MUTATION: original lease-revoked step placed stale cobblestone");
            c.assertEquals(named.getBuildBlocksAvailable(), originalBudget[0],
                    "revoked exact construction lease must never debit its reserved step");
            if (tick >= revokedAt[0] + 2L) {
                Object liveAction = field(goal, "pendingAction");
                c.assertTrue(liveAction == null
                                || !actionPos(liveAction, "blockPos").equals(revokedMutation[0]),
                        "Goal retained the exact selected step after losing its coordinator route");
                String oldRoute = CrossedTerrainCoordinator.getSharedRouteDebugSummary(
                        named, revokedObjective[0].position(), revokedObjective[0].token());
                c.assertTrue(!oldRoute.contains("self:PLACE_STEP@"
                                + revokedMutation[0].toShortString()),
                        "the original revoked owner lease was silently resurrected: " + oldRoute);
            }
            if (tick >= revokedAt[0] + 8L) {
                LOGGER.info("BUILT_STEP_NEGATIVE_RESULT pass=true kind=external_route_lease_revoked "
                                + "trigger={} noStaleCobblestone=true noBudgetDebit=true liveTarget=true",
                        revokedAt[0]);
                named.discard();
                target.discard();
                c.complete();
            }
        });
    }

    /**
     * Revoking the actual server mutation permission during a real reserved
     * PLACE_STEP windup must cancel that exact action BEFORE the placement
     * tick. No fake claim/path/target/FAILED probe is injected. The original
     * live Survival player remains valid and the geometry stays unchanged.
     * The GameTest batch hooks and in-method catch both restore the gamerule.
     */
    @GameTest(templateName = ARENA, batchId = LIVE_STEP_PERMISSION_BATCH,
            tickLimit = 600, required = true)
    public void removedRealWorldPermissionCancelsUncommittedStepAndLease(TestContext c) {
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
        ServerWorld world = c.getWorld();
        long[] deniedAt = {-1L};
        BlockPos[] originalMutation = {null};
        TraversalObjective[] originalObjective = {null};
        int[] originalBudget = {-1};

        c.runAtEveryTick(() -> {
            try {
                long tick = c.getTick();
                c.assertTrue(named.isAlive() && !named.isRemoved()
                                && target.isAlive() && !target.isRemoved()
                                && named.getTarget() == target && named.isValidLiveTarget(target),
                        "same valid live Survival player and Named must outlast permission denial");
                if (deniedAt[0] < 0L) {
                    if (goal.getDebugSummary().startsWith("terrain PLACE_STEP/WINDUP")) {
                        Object action = field(goal, "pendingAction");
                        c.assertTrue(action != null,
                                "must observe a real AI-selected exact PLACE_STEP windup");
                        BlockPos mutation = actionPos(action, "blockPos");
                        BlockPos source = actionPos(action, "sourcePos");
                        BlockPos stand = actionPos(action, "standPos");
                        if (stand.equals(mutation.up())
                                && stand.getY() == source.getY() + 1
                                && target.getBlockPos().getY() >= stand.getY() + 3
                                && c.getWorld().getBlockState(mutation).isAir()
                                && named.isOnGround() && hasFootSupport(c, named)) {
                            TraversalObjective task =
                                    (TraversalObjective) field(goal, "pendingConstructionObjective");
                            c.assertTrue(task != null && task.kind() == TraversalObjective.Kind.PURSUIT
                                            && task.target() == target && task.token() != null
                                            && Boolean.TRUE.equals(field(goal, "plannedRouteReserved")),
                                    "real precommit construction must have its exact owned task");
                            String before = CrossedTerrainCoordinator.getSharedRouteDebugSummary(
                                    named, task.position(), task.token());
                            c.assertTrue(before.contains("self:PLACE_STEP@"
                                            + mutation.toShortString()),
                                    "must own actual live coordinator route before permission change: "
                                            + before);
                            c.assertTrue(CrossedWorldModificationPolicy
                                            .isMobWorldModificationAllowed(world),
                                    "world permission must be enabled before real selected windup");
                            deniedAt[0] = tick;
                            originalMutation[0] = mutation.toImmutable();
                            originalObjective[0] = task;
                            originalBudget[0] = named.getBuildBlocksAvailable();
                            // Real server gamerule, not a stubbed permission
                            // callback or synthetic construction lease.
                            world.getGameRules().get(GameRules.DO_MOB_GRIEFING)
                                    .set(false, world.getServer());
                            c.assertTrue(!CrossedWorldModificationPolicy
                                            .isMobWorldModificationAllowed(world),
                                    "live permission toggle failed to forbid world mutations");
                            LOGGER.info("BUILT_STEP_NEGATIVE event=REAL_WORLD_PERMISSION_REVOKED "
                                            + "tick={} mutation={} budget={} ownedRoute={}",
                                    tick, mutation, originalBudget[0], before);
                        }
                    }
                    c.assertTrue(tick < STEP_DISCOVERY_LIMIT,
                            "permission-negative fixture never reached genuine PLACE_STEP windup");
                    return;
                }
                c.assertTrue(!CrossedWorldModificationPolicy.isMobWorldModificationAllowed(world),
                        "permission must remain denied until old windup would have committed");
                c.assertTrue(c.getWorld().getBlockState(originalMutation[0]).isAir(),
                        "FIRST WRONG MUTATION: unpermitted PLACE_STEP placed stale cobblestone");
                c.assertEquals(named.getBuildBlocksAvailable(), originalBudget[0],
                        "denied real mutation permission must never debit construction budget");
                // The real step normally reaches its irreversible placement
                // boundary at t54 after selecting at t51. A policy revocation
                // can legitimately retain its claim during the preceding
                // windup. Require release AFTER that full boundary rather
                // than inventing a two-tick cancellation contract. Cobble
                // and budget are still checked on EVERY intermediate tick.
                if (tick >= deniedAt[0] + 8L) {
                    String oldRoute = CrossedTerrainCoordinator.getSharedRouteDebugSummary(
                            named, originalObjective[0].position(), originalObjective[0].token());
                    c.assertTrue(!oldRoute.contains("self:PLACE_STEP@"
                                    + originalMutation[0].toShortString()),
                            "old exact terrain owner survived revoked permission: " + oldRoute);
                    Object pending = field(goal, "pendingAction");
                    c.assertTrue(pending == null
                                    || !actionPos(pending, "blockPos").equals(originalMutation[0]),
                            "old selected PLACE_STEP continued after real world permission denial");
                }
                if (tick >= deniedAt[0] + 10L) {
                    // Restore before completing to avoid any world-level
                    // state escaping this isolated sequential test batch.
                    world.getGameRules().get(GameRules.DO_MOB_GRIEFING)
                            .set(true, world.getServer());
                    c.assertTrue(CrossedWorldModificationPolicy
                                    .isMobWorldModificationAllowed(world),
                            "world permission did not restore after physical negative");
                    LOGGER.info("BUILT_STEP_NEGATIVE_RESULT pass=true "
                                    + "kind=world_permission_removed_precommit "
                                    + "trigger={} stalePlacement=false budgetDebit=false "
                                    + "exactOwnerReleased=true permissionRestored=true",
                            deniedAt[0]);
                    named.discard();
                    target.discard();
                    c.complete();
                }
            } catch (RuntimeException | Error failure) {
                // Preserve unrelated tests even when this fixture finds a
                // regression before @AfterBatch has a chance to run.
                if (deniedAt[0] >= 0L) {
                    world.getGameRules().get(GameRules.DO_MOB_GRIEFING)
                            .set(true, world.getServer());
                }
                throw failure;
            }
        });
    }

    /**
     * An otherwise live Survival player can cease being an authorized
     * pursuit task without dying, relocating, or being swapped with another
     * player. Withdraw the actual mob target during a real selected windup.
     * No artificial Path, lease or FAILED-probe state is introduced.
     */
    @GameTest(templateName = ARENA, batchId = "named_real_step_live_task_withdrawn_precommit",
            tickLimit = 600, required = true)
    public void withdrawnLivePursuitTaskPreventsOldConstructionCommit(TestContext c) {
        prepareArena(c);
        prepareOakCanopy(c);
        PlayerEntity original = c.createMockPlayer(GameMode.SURVIVAL);
        original.refreshPositionAndAngles(
                Vec3d.ofBottomCenter(c.getAbsolutePos(new BlockPos(14, 9, 7))), 0, 0);
        original.setInvulnerable(true);
        original.setOnGround(true);
        NamedCrewCrossedEntity named = c.spawnEntity(
                ModEntities.NAMED_CREW_CROSSED, new BlockPos(8, 2, 7));
        GameTestEntityAccess.restoreDefaultGoals(named);
        GameTestEntityAccess.clearTargetGoals(named);
        named.setPersistent();
        named.setOnGround(true);
        named.refreshBuildBlockBudget();
        named.setTarget(original);
        CrossedTraversalGoal goal = named.getTraversalGoal();

        long[] withdrawnAt = {-1L};
        BlockPos[] mutation = {null};
        TraversalObjective[] oldTask = {null};
        int[] budget = {-1};
        c.runAtEveryTick(() -> {
            long tick = c.getTick();
            c.assertTrue(named.isAlive() && !named.isRemoved()
                            && original.isAlive() && !original.isRemoved(),
                    "both original Named and unmodified live Survival player must survive");
            if (withdrawnAt[0] < 0L) {
                if (goal.getDebugSummary().startsWith("terrain PLACE_STEP/WINDUP")) {
                    Object pending = field(goal, "pendingAction");
                    c.assertTrue(pending != null,
                            "real PLACE_STEP windup must have an actual pending action");
                    BlockPos source = actionPos(pending, "sourcePos");
                    BlockPos block = actionPos(pending, "blockPos");
                    BlockPos stand = actionPos(pending, "standPos");
                    if (stand.equals(block.up()) && stand.getY() == source.getY() + 1
                            && original.getBlockPos().getY() >= stand.getY() + 3
                            && c.getWorld().getBlockState(block).isAir()) {
                        TraversalObjective task =
                                (TraversalObjective) field(goal, "pendingConstructionObjective");
                        c.assertTrue(task != null && task.target() == original
                                        && task.kind() == TraversalObjective.Kind.PURSUIT
                                        && task.token() != null
                                        && Boolean.TRUE.equals(field(goal, "plannedRouteReserved")),
                                "real selected task did not belong to original live player");
                        String route = CrossedTerrainCoordinator.getSharedRouteDebugSummary(
                                named, task.position(), task.token());
                        c.assertTrue(route.contains("self:PLACE_STEP@"
                                        + block.toShortString()),
                                "real precommit reservation absent: " + route);
                        mutation[0] = block.toImmutable();
                        oldTask[0] = task;
                        budget[0] = named.getBuildBlocksAvailable();
                        withdrawnAt[0] = tick;
                        // Remove the *actual* live pursuit target. This is a
                        // world/AI task withdrawal, not a forged objective.
                        named.setTarget(null);
                        c.assertTrue(named.getTarget() == null,
                                "mob did not lose its live pursuit task");
                        LOGGER.info("BUILT_STEP_NEGATIVE event=REAL_TASK_WITHDRAWN "
                                        + "tick={} mutation={} budget={} route={}",
                                tick, block, budget[0], route);
                    }
                }
                c.assertTrue(tick < STEP_DISCOVERY_LIMIT,
                        "task-withdrawal fixture did not observe a real reserved windup");
                return;
            }
            // Only the target selector is externally withdrawn. Preserve
            // the actual player, construction cell and original route.
            c.assertTrue(named.getTarget() == null,
                    "withdrawn task was unexpectedly reassigned to original player");
            c.assertTrue(c.getWorld().getBlockState(mutation[0]).isAir(),
                    "FIRST WRONG MUTATION: obsolete task placed cobblestone");
            c.assertEquals(named.getBuildBlocksAvailable(), budget[0],
                    "withdrawn real task may not debit its old construction budget");
            if (tick >= withdrawnAt[0] + 2L) {
                Object action = field(goal, "pendingAction");
                c.assertTrue(action == null
                                || !actionPos(action, "blockPos").equals(mutation[0]),
                        "unowned exact PLACE_STEP still pending after task withdrawal");
                String route = CrossedTerrainCoordinator.getSharedRouteDebugSummary(
                        named, oldTask[0].position(), oldTask[0].token());
                c.assertTrue(!route.contains("self:PLACE_STEP@"
                                + mutation[0].toShortString()),
                        "withdrawn task retained exact route owner: " + route);
            }
            if (tick >= withdrawnAt[0] + 8L) {
                LOGGER.info("BUILT_STEP_NEGATIVE_RESULT pass=true kind=task_withdrawn "
                                + "trigger={} oldCellUntouched=true oldBudgetUntouched=true "
                                + "oldRouteReleased=true originalPlayerLive=true",
                        withdrawnAt[0]);
                named.discard();
                original.discard();
                c.complete();
            }
        });
    }

    /**
     * Real external world obstruction after an admitted PLACE_STEP windup:
     * a complete solid head block appears above the intended one-block stand.
     * The already selected step must not place a support under that collision,
     * take building material, or retain the obsolete action/lease.
     */
    @GameTest(templateName = ARENA, batchId = "named_real_step_headroom_obstructed_precommit",
            tickLimit = 600, required = true)
    public void blockedLiveStepHeadroomPreventsConstructionCommit(TestContext c) {
        prepareArena(c);
        prepareOakCanopy(c);
        PlayerEntity player = c.createMockPlayer(GameMode.SURVIVAL);
        player.refreshPositionAndAngles(
                Vec3d.ofBottomCenter(c.getAbsolutePos(new BlockPos(14, 9, 7))), 0, 0);
        player.setInvulnerable(true);
        player.setOnGround(true);
        NamedCrewCrossedEntity mob = c.spawnEntity(ModEntities.NAMED_CREW_CROSSED,
                new BlockPos(8, 2, 7));
        GameTestEntityAccess.restoreDefaultGoals(mob);
        GameTestEntityAccess.clearTargetGoals(mob);
        mob.setPersistent();
        mob.setOnGround(true);
        mob.refreshBuildBlockBudget();
        mob.setTarget(player);
        CrossedTraversalGoal goal = mob.getTraversalGoal();
        long[] blockedAt = {-1L};
        BlockPos[] oldCell = {null}, headBlock = {null};
        TraversalObjective[] oldTask = {null};
        int[] originalBudget = {-1};
        c.runAtEveryTick(() -> {
            long tick = c.getTick();
            c.assertTrue(mob.isAlive() && !mob.isRemoved() && player.isAlive()
                            && !player.isRemoved() && mob.getTarget() == player,
                    "actual player and Named identity must survive external headroom change");
            if (blockedAt[0] < 0L) {
                if (goal.getDebugSummary().startsWith("terrain PLACE_STEP/WINDUP")) {
                    Object action = field(goal, "pendingAction");
                    c.assertTrue(action != null, "must observe actual selected step");
                    BlockPos block = actionPos(action, "blockPos");
                    BlockPos source = actionPos(action, "sourcePos");
                    BlockPos stand = actionPos(action, "standPos");
                    BlockPos head = stand.up();
                    if (stand.equals(block.up()) && stand.getY() == source.getY() + 1
                            && player.getBlockPos().getY() >= stand.getY() + 3
                            && c.getWorld().getBlockState(block).isAir()
                            && c.getWorld().getBlockState(head).isAir()
                            && mob.isOnGround() && hasFootSupport(c, mob)) {
                        TraversalObjective task =
                                (TraversalObjective) field(goal, "pendingConstructionObjective");
                        c.assertTrue(task != null && task.target() == player
                                        && task.kind() == TraversalObjective.Kind.PURSUIT
                                        && task.token() != null
                                        && Boolean.TRUE.equals(field(goal, "plannedRouteReserved")),
                                "selected step needs a genuine live task and coordinator route");
                        String owned = CrossedTerrainCoordinator.getSharedRouteDebugSummary(
                                mob, task.position(), task.token());
                        c.assertTrue(owned.contains("self:PLACE_STEP@" + block.toShortString()),
                                "must own the actual pre-obstruction step: " + owned);
                        oldCell[0] = block.toImmutable();
                        headBlock[0] = head.toImmutable();
                        oldTask[0] = task;
                        originalBudget[0] = mob.getBuildBlocksAvailable();
                        blockedAt[0] = tick;
                        // Actual changed world geometry. This is not a
                        // fabricated planner path, action, lease or authority.
                        c.getWorld().setBlockState(head, Blocks.OBSIDIAN.getDefaultState());
                        c.assertTrue(c.getWorld().getBlockState(head).isOf(Blocks.OBSIDIAN),
                                "external headroom obstacle did not persist");
                        LOGGER.info("BUILT_STEP_NEGATIVE event=REAL_HEADROOM_OBSTRUCTED "
                                        + "tick={} head={} selected={} budget={}",
                                tick, head, block, originalBudget[0]);
                    }
                }
                c.assertTrue(tick < STEP_DISCOVERY_LIMIT,
                        "never selected a naturally authorized PLACE_STEP with clear headroom");
                return;
            }
            c.assertTrue(c.getWorld().getBlockState(headBlock[0]).isOf(Blocks.OBSIDIAN),
                    "obstruction must remain physical, not silently removed by fixture");
            c.assertTrue(c.getWorld().getBlockState(oldCell[0]).isAir(),
                    "FIRST WRONG MUTATION: old step built beneath new solid head collision");
            c.assertEquals(mob.getBuildBlocksAvailable(), originalBudget[0],
                    "invalid original step must not debit construction material");
            if (tick >= blockedAt[0] + 8L) {
                String route = CrossedTerrainCoordinator.getSharedRouteDebugSummary(
                        mob, oldTask[0].position(), oldTask[0].token());
                c.assertTrue(!route.contains("self:PLACE_STEP@" + oldCell[0].toShortString()),
                        "stale route ownership survived headroom invalidation: " + route);
                Object action = field(goal, "pendingAction");
                c.assertTrue(action == null
                                || !actionPos(action, "blockPos").equals(oldCell[0]),
                        "obsolete exact step remained pending with obstructed stand");
                LOGGER.info("BUILT_STEP_NEGATIVE_RESULT pass=true kind=physical_headroom_obstructed "
                                + "trigger={} noStaleStep=true noBudgetDebit=true routeReleased=true",
                        blockedAt[0]);
                c.getWorld().setBlockState(headBlock[0], Blocks.AIR.getDefaultState());
                mob.discard();
                player.discard();
                c.complete();
            }
        });
    }

    /**
     * Another genuine player replaces the exact live target during a selected
     * precommit step. The new player is supported on the lower accessible
     * bedrock floor, so any old high step would be task-identity stale.
     */
    @GameTest(templateName = ARENA, batchId = "named_real_step_target_replaced_precommit",
            tickLimit = 600, required = true)
    public void replacementLivePlayerCannotInheritOldConstructionPermission(TestContext c) {
        prepareArena(c);
        prepareOakCanopy(c);
        PlayerEntity original = c.createMockPlayer(GameMode.SURVIVAL);
        original.refreshPositionAndAngles(
                Vec3d.ofBottomCenter(c.getAbsolutePos(new BlockPos(14, 9, 7))), 0, 0);
        original.setInvulnerable(true);
        original.setOnGround(true);
        NamedCrewCrossedEntity mob = c.spawnEntity(ModEntities.NAMED_CREW_CROSSED,
                new BlockPos(8, 2, 7));
        GameTestEntityAccess.restoreDefaultGoals(mob);
        GameTestEntityAccess.clearTargetGoals(mob);
        mob.setPersistent();
        mob.setOnGround(true);
        mob.refreshBuildBlockBudget();
        mob.setTarget(original);
        CrossedTraversalGoal goal = mob.getTraversalGoal();
        PlayerEntity replacement = c.createMockPlayer(GameMode.SURVIVAL);
        replacement.refreshPositionAndAngles(
                Vec3d.ofBottomCenter(c.getAbsolutePos(new BlockPos(6, 2, 7))), 0, 0);
        replacement.setInvulnerable(true);
        replacement.setOnGround(true);
        c.assertTrue(c.getWorld().getBlockState(replacement.getBlockPos().down()).isOf(Blocks.BEDROCK),
                "replacement player must begin on an actual supported lower floor");
        long[] replacedAt = {-1L};
        BlockPos[] oldCell = {null};
        TraversalObjective[] oldTask = {null};
        int[] originalBudget = {-1};
        c.runAtEveryTick(() -> {
            long tick = c.getTick();
            c.assertTrue(mob.isAlive() && !mob.isRemoved()
                            && original.isAlive() && !original.isRemoved()
                            && replacement.isAlive() && !replacement.isRemoved(),
                    "all genuine actors survive the target identity transition");
            if (replacedAt[0] < 0L) {
                if (goal.getDebugSummary().startsWith("terrain PLACE_STEP/WINDUP")) {
                    Object action = field(goal, "pendingAction");
                    c.assertTrue(action != null, "real target replacement must begin at step windup");
                    BlockPos block = actionPos(action, "blockPos");
                    BlockPos stand = actionPos(action, "standPos");
                    BlockPos source = actionPos(action, "sourcePos");
                    if (stand.equals(block.up()) && stand.getY() == source.getY() + 1
                            && original.getBlockPos().getY() >= stand.getY() + 3
                            && c.getWorld().getBlockState(block).isAir()) {
                        TraversalObjective task =
                                (TraversalObjective) field(goal, "pendingConstructionObjective");
                        c.assertTrue(task != null && task.target() == original
                                        && task.kind() == TraversalObjective.Kind.PURSUIT
                                        && task.token() != null
                                        && Boolean.TRUE.equals(field(goal, "plannedRouteReserved")),
                                "actual original player task must own the selected action");
                        String lease = CrossedTerrainCoordinator.getSharedRouteDebugSummary(
                                mob, task.position(), task.token());
                        c.assertTrue(lease.contains("self:PLACE_STEP@" + block.toShortString()),
                                "missing original live construction reservation: " + lease);
                        oldTask[0] = task;
                        oldCell[0] = block.toImmutable();
                        originalBudget[0] = mob.getBuildBlocksAvailable();
                        replacedAt[0] = tick;
                        mob.setTarget(replacement);
                        c.assertTrue(mob.getTarget() == replacement,
                                "actual new target assignment was not applied");
                        LOGGER.info("BUILT_STEP_NEGATIVE event=REAL_PLAYER_TARGET_REPLACED "
                                        + "tick={} oldCell={} oldTarget={} newTarget={}",
                                tick, block, original.getUuid(), replacement.getUuid());
                    }
                }
                c.assertTrue(tick < STEP_DISCOVERY_LIMIT,
                        "no real original-target windup to exercise replacement");
                return;
            }
            c.assertTrue(mob.getTarget() == replacement,
                    "old target was unexpectedly restored after real replacement");
            c.assertTrue(c.getWorld().getBlockState(oldCell[0]).isAir(),
                    "FIRST WRONG MUTATION: old-target step committed for replacement");
            c.assertEquals(mob.getBuildBlocksAvailable(), originalBudget[0],
                    "old pursuit must not debit its step after target identity changed");
            if (tick >= replacedAt[0] + 8L) {
                String oldRoute = CrossedTerrainCoordinator.getSharedRouteDebugSummary(
                        mob, oldTask[0].position(), oldTask[0].token());
                c.assertTrue(!oldRoute.contains("self:PLACE_STEP@" + oldCell[0].toShortString()),
                        "foreign new target inherited old player's exact construction lease: " + oldRoute);
                Object pending = field(goal, "pendingAction");
                c.assertTrue(pending == null
                                || !actionPos(pending, "blockPos").equals(oldCell[0]),
                        "old-target step remained current for replacement task");
                LOGGER.info("BUILT_STEP_NEGATIVE_RESULT pass=true kind=live_player_replaced "
                                + "trigger={} originalTargetLive=true newTargetLive=true "
                                + "oldStepUntouched=true oldLeaseReleased=true",
                        replacedAt[0]);
                mob.discard();
                original.discard();
                replacement.discard();
                c.complete();
            }
        });
    }

    /**
     * A real Survival player performs a server-authoritative Minecraft
     * dimensional transfer WHILE the Named has an actual reserved PLACE_STEP.
     * Keep the old world, action and budget untouched. The old construction
     * lease must not be valid simply because the same player UUID survived
     * in another ServerWorld. This uses Entity.teleportTo(TeleportTarget),
     * not a fake objective, fake Path, reflected world field or movement
     * teleport applied to the pursuing Named actor.
     */
    @GameTest(templateName = ARENA, batchId = "named_real_step_player_dimension_change_precommit",
            tickLimit = 600, required = true)
    public void realPlayerDimensionTransferInvalidatesReservedConstructionStep(TestContext c) {
        prepareArena(c);
        prepareOakCanopy(c);
        // GameTest's lightweight mock player does not have a registered
        // network/player-manager lifecycle and teleportTo returns null for it.
        // A genuinely connected Survival ServerPlayerEntity can change worlds
        // using normal server dimension-transfer semantics.
        ConnectedClientData client = ConnectedClientData.createDefault(
                new GameProfile(UUID.randomUUID(), "step-dim-real"), false);
        ServerPlayerEntity original = new ServerPlayerEntity(
                c.getWorld().getServer(), c.getWorld(),
                client.gameProfile(), client.syncedOptions());
        ClientConnection connection = new ClientConnection(NetworkSide.SERVERBOUND);
        EmbeddedChannel channel = new EmbeddedChannel(connection);
        c.getWorld().getServer().getPlayerManager().onPlayerConnect(connection, original, client);
        original.changeGameMode(GameMode.SURVIVAL);
        original.refreshPositionAndAngles(
                Vec3d.ofBottomCenter(c.getAbsolutePos(new BlockPos(14, 9, 7))), 0, 0);
        original.setInvulnerable(true);
        original.setOnGround(true);
        NamedCrewCrossedEntity named = c.spawnEntity(
                ModEntities.NAMED_CREW_CROSSED, new BlockPos(8, 2, 7));
        GameTestEntityAccess.restoreDefaultGoals(named);
        GameTestEntityAccess.clearTargetGoals(named);
        named.setPersistent();
        named.setOnGround(true);
        named.refreshBuildBlockBudget();
        named.setTarget(original);
        CrossedTraversalGoal goal = named.getTraversalGoal();
        ServerWorld nether = c.getWorld().getServer().getWorld(World.NETHER);
        c.assertTrue(nether != null, "dedicated real Minecraft GameTest Nether must exist");
        nether.getChunk(0, 0);

        long[] transferredAt = {-1L};
        BlockPos[] oldMutation = {null};
        TraversalObjective[] oldObjective = {null};
        PlayerEntity[] movedPlayer = {null};
        int[] originalBudget = {-1};
        c.runAtEveryTick(() -> {
            long tick = c.getTick();
            c.assertTrue(named.isAlive() && !named.isRemoved()
                            && named.getWorld() == c.getWorld(),
                    "same original Named must remain physically in original Overworld");
            if (transferredAt[0] < 0L) {
                if (goal.getDebugSummary().startsWith("terrain PLACE_STEP/WINDUP")) {
                    Object action = field(goal, "pendingAction");
                    c.assertTrue(action != null, "must observe real AI-selected step windup");
                    BlockPos source = actionPos(action, "sourcePos");
                    BlockPos mutation = actionPos(action, "blockPos");
                    BlockPos stand = actionPos(action, "standPos");
                    if (stand.equals(mutation.up())
                            && stand.getY() == source.getY() + 1
                            && c.getWorld().getBlockState(mutation).isAir()
                            && named.isOnGround() && hasFootSupport(c, named)) {
                        TraversalObjective task =
                                (TraversalObjective) field(goal, "pendingConstructionObjective");
                        c.assertTrue(task != null && task.kind() == TraversalObjective.Kind.PURSUIT
                                        && task.target() == original && task.token() != null
                                        && Boolean.TRUE.equals(field(goal, "plannedRouteReserved")),
                                "real precommit action must belong to live original player");
                        String before = CrossedTerrainCoordinator.getSharedRouteDebugSummary(
                                named, task.position(), task.token());
                        c.assertTrue(before.contains("self:PLACE_STEP@"
                                        + mutation.toShortString()),
                                "real original exact coordinator owner not present: " + before);
                        transferredAt[0] = tick;
                        oldMutation[0] = mutation.toImmutable();
                        oldObjective[0] = task;
                        originalBudget[0] = named.getBuildBlocksAvailable();
                        Entity changed = original.teleportTo(new TeleportTarget(
                                nether, new Vec3d(0.5D, 80.0D, 0.5D), Vec3d.ZERO,
                                original.getYaw(), original.getPitch(), TeleportTarget.NO_OP));
                        c.assertTrue(changed instanceof PlayerEntity,
                                "real Survival player dimension transfer must produce live player");
                        movedPlayer[0] = (PlayerEntity) changed;
                        c.assertTrue(movedPlayer[0].getWorld() == nether
                                        && movedPlayer[0].getUuid().equals(original.getUuid()),
                                "the same exact player UUID must now exist in the Nether");
                        LOGGER.info("BUILT_STEP_NEGATIVE event=REAL_PLAYER_DIMENSION_TRANSFER "
                                        + "tick={} oldMutation={} playerUuid={} oldRoute={}",
                                tick, mutation, original.getUuid(), before);
                    }
                }
                c.assertTrue(tick < STEP_DISCOVERY_LIMIT,
                        "dimension-control fixture never found genuine reserved PLACE_STEP");
                return;
            }

            c.assertTrue(movedPlayer[0] != null && movedPlayer[0].getWorld() == nether,
                    "the real live target dimension transfer must remain in the Nether");
            c.assertTrue(c.getWorld().getBlockState(oldMutation[0]).isAir(),
                    "FIRST WRONG MUTATION: stale Overworld block placed after player entered Nether");
            c.assertEquals(named.getBuildBlocksAvailable(), originalBudget[0],
                    "cross-world stale PLACE_STEP must not consume original build budget");
            if (tick >= transferredAt[0] + 8L) {
                Object live = field(goal, "pendingAction");
                c.assertTrue(live == null
                                || !actionPos(live, "blockPos").equals(oldMutation[0]),
                        "old action continued after original target changed dimension");
                String oldRoute = CrossedTerrainCoordinator.getSharedRouteDebugSummary(
                        named, oldObjective[0].position(), oldObjective[0].token());
                c.assertTrue(!oldRoute.contains("self:PLACE_STEP@"
                                + oldMutation[0].toShortString()),
                        "old cross-world planned construction lease survived: " + oldRoute);
                LOGGER.info("BUILT_STEP_NEGATIVE_RESULT pass=true kind=player_dimension_transfer "
                                + "trigger={} originalWorldMutation=false oldBudgetDebit=false "
                                + "oldLeaseReleased=true originalNamedStayedOverworld=true",
                        transferredAt[0]);
                named.discard();
                c.getWorld().getServer().getPlayerManager().remove((ServerPlayerEntity) movedPlayer[0]);
                channel.finishAndReleaseAll();
                c.complete();
            }
        });
    }

    // Independently registered adversarial cases on a real naturally selected
    // PLACE_STEP. Every case records a distinct irreversible safety boundary.
    @GameTest(templateName = ARENA, batchId = "named_live_step_action_cell_occupied",
            tickLimit = 600, required = true)
    public void externalSolidBlockAtActionCellRejectsSelectedStep(TestContext c) {
        runRealStepCellObstruction(c, false);
    }

    @GameTest(templateName = ARENA, batchId = "named_live_step_stand_cell_occupied",
            tickLimit = 600, required = true)
    public void externalSolidBodyCollisionAtStandRejectsSelectedStep(TestContext c) {
        runRealStepCellObstruction(c, true);
    }

    private static void runRealStepCellObstruction(TestContext c, boolean standCollision) {
        prepareArena(c);
        prepareOakCanopy(c);
        PlayerEntity player = c.createMockPlayer(GameMode.SURVIVAL);
        player.refreshPositionAndAngles(
                Vec3d.ofBottomCenter(c.getAbsolutePos(new BlockPos(14, 9, 7))), 0, 0);
        player.setInvulnerable(true);
        player.setOnGround(true);
        NamedCrewCrossedEntity named = c.spawnEntity(
                ModEntities.NAMED_CREW_CROSSED, new BlockPos(8, 2, 7));
        GameTestEntityAccess.restoreDefaultGoals(named);
        GameTestEntityAccess.clearTargetGoals(named);
        named.setPersistent();
        named.setOnGround(true);
        named.refreshBuildBlockBudget();
        named.setTarget(player);
        CrossedTraversalGoal goal = named.getTraversalGoal();

        long[] changedAt = {-1L};
        BlockPos[] mutation = {null}, obstruction = {null};
        TraversalObjective[] oldTask = {null};
        int[] beforeBudget = {-1};
        c.runAtEveryTick(() -> {
            long tick = c.getTick();
            c.assertTrue(named.isAlive() && player.isAlive() && named.getTarget() == player,
                    "both live identities must remain intact during physical block replacement");
            if (changedAt[0] < 0) {
                if (goal.getDebugSummary().startsWith("terrain PLACE_STEP/WINDUP")) {
                    Object action = field(goal, "pendingAction");
                    c.assertTrue(action != null, "fixture requires actual AI-selected construction");
                    BlockPos source = actionPos(action, "sourcePos");
                    BlockPos block = actionPos(action, "blockPos");
                    BlockPos stand = actionPos(action, "standPos");
                    BlockPos occupied = standCollision ? stand : block;
                    if (stand.equals(block.up()) && stand.getY() == source.getY() + 1
                            && player.getBlockPos().getY() >= stand.getY() + 3
                            && c.getWorld().getBlockState(block).isAir()
                            && c.getWorld().getBlockState(stand).isAir()
                            && named.isOnGround() && hasFootSupport(c, named)
                            && !named.getBoundingBox().intersects(new Box(occupied))) {
                        TraversalObjective task =
                                (TraversalObjective) field(goal, "pendingConstructionObjective");
                        c.assertTrue(task != null && task.target() == player
                                        && task.kind() == TraversalObjective.Kind.PURSUIT
                                        && task.token() != null
                                        && Boolean.TRUE.equals(field(goal, "plannedRouteReserved")),
                                "physical obstruction requires current task and exact planned route");
                        String route = CrossedTerrainCoordinator.getSharedRouteDebugSummary(
                                named, task.position(), task.token());
                        c.assertTrue(route.contains("self:PLACE_STEP@" + block.toShortString()),
                                "real original route owner not found: " + route);
                        mutation[0] = block.toImmutable();
                        obstruction[0] = occupied.toImmutable();
                        oldTask[0] = task;
                        beforeBudget[0] = named.getBuildBlocksAvailable();
                        changedAt[0] = tick;
                        c.getWorld().setBlockState(occupied, Blocks.BEDROCK.getDefaultState());
                        c.assertTrue(c.getWorld().getBlockState(occupied).isOf(Blocks.BEDROCK)
                                        && !insideSolid(c, named),
                                "real new collision must exist without clipping original grounded mob");
                        LOGGER.info("NEW_STEP_SAFETY_TRIGGER kind={} tick={} mutation={} occupied={} "
                                        + "budget={} oldRoute={}",
                                standCollision ? "stand_body_collision" : "action_cell_solidified",
                                tick, block, occupied, beforeBudget[0], route);
                    }
                }
                c.assertTrue(tick < STEP_DISCOVERY_LIMIT,
                        "no real reserved supported PLACE_STEP found for cell obstruction");
                return;
            }
            c.assertTrue(c.getWorld().getBlockState(obstruction[0]).isOf(Blocks.BEDROCK),
                    "solid obstacle was unexpectedly replaced or destroyed");
            c.assertTrue(!c.getWorld().getBlockState(mutation[0]).isOf(Blocks.COBBLESTONE),
                    "FIRST WRONG MUTATION: stale cobblestone committed into blocked step");
            c.assertEquals(named.getBuildBlocksAvailable(), beforeBudget[0],
                    "blocked exact PLACE_STEP may not spend its original material budget");
            c.assertTrue(!insideSolid(c, named),
                    "the chosen invalid step must not physically clip the Named into blocks");
            if (tick >= changedAt[0] + 8) {
                Object action = field(goal, "pendingAction");
                c.assertTrue(action == null
                                || !actionPos(action, "blockPos").equals(mutation[0]),
                        "invalid original action remained selected after collision changed");
                String route = CrossedTerrainCoordinator.getSharedRouteDebugSummary(
                        named, oldTask[0].position(), oldTask[0].token());
                c.assertTrue(!route.contains("self:PLACE_STEP@" + mutation[0].toShortString()),
                        "invalid construction reservation was not released: " + route);
                LOGGER.info("NEW_STEP_SAFETY_RESULT pass=true kind={} trigger={} "
                                + "originalMutationSafe=true noMaterialDebit=true oldLeaseReleased=true",
                        standCollision ? "stand_body_collision" : "action_cell_solidified",
                        changedAt[0]);
                named.discard();
                player.discard();
                c.complete();
            }
        });
    }

    @GameTest(templateName = ARENA, batchId = "named_live_step_target_dies_during_windup",
            tickLimit = 600, required = true)
    public void realTargetDeathInvalidatesLiveReservedStep(TestContext c) {
        prepareArena(c);
        prepareOakCanopy(c);
        PlayerEntity player = c.createMockPlayer(GameMode.SURVIVAL);
        player.refreshPositionAndAngles(
                Vec3d.ofBottomCenter(c.getAbsolutePos(new BlockPos(14, 9, 7))), 0, 0);
        player.setOnGround(true);
        NamedCrewCrossedEntity named = c.spawnEntity(
                ModEntities.NAMED_CREW_CROSSED, new BlockPos(8, 2, 7));
        GameTestEntityAccess.restoreDefaultGoals(named);
        GameTestEntityAccess.clearTargetGoals(named);
        named.setPersistent();
        named.setOnGround(true);
        named.refreshBuildBlockBudget();
        named.setTarget(player);
        CrossedTraversalGoal goal = named.getTraversalGoal();
        long[] deathAt = {-1L};
        BlockPos[] oldMutation = {null};
        TraversalObjective[] oldTask = {null};
        int[] oldBudget = {-1};
        c.runAtEveryTick(() -> {
            long tick = c.getTick();
            c.assertTrue(named.isAlive() && !named.isRemoved(),
                    "same Named must survive its target's genuine death");
            if (deathAt[0] < 0) {
                if (goal.getDebugSummary().startsWith("terrain PLACE_STEP/WINDUP")) {
                    Object action = field(goal, "pendingAction");
                    c.assertTrue(action != null, "actual selected PLACE_STEP required");
                    BlockPos block = actionPos(action, "blockPos");
                    BlockPos stand = actionPos(action, "standPos");
                    if (stand.equals(block.up()) && c.getWorld().getBlockState(block).isAir()
                            && player.isAlive() && named.getTarget() == player
                            && named.isOnGround() && hasFootSupport(c, named)) {
                        TraversalObjective task =
                                (TraversalObjective) field(goal, "pendingConstructionObjective");
                        c.assertTrue(task != null && task.target() == player
                                        && task.token() != null
                                        && Boolean.TRUE.equals(field(goal, "plannedRouteReserved")),
                                "the real initial target and coordinator lease must be owned");
                        String route = CrossedTerrainCoordinator.getSharedRouteDebugSummary(
                                named, task.position(), task.token());
                        c.assertTrue(route.contains("self:PLACE_STEP@" + block.toShortString()),
                                "selected real predeath action lacks coordinator owner: " + route);
                        oldMutation[0] = block.toImmutable();
                        oldTask[0] = task;
                        oldBudget[0] = named.getBuildBlocksAvailable();
                        deathAt[0] = tick;
                        player.kill();
                        c.assertTrue(!player.isAlive(),
                                "target must actually die in the Minecraft world before commit");
                        LOGGER.info("NEW_STEP_SAFETY_TRIGGER kind=live_target_death tick={} "
                                        + "uuid={} oldAction={} oldRoute={}",
                                tick, player.getUuid(), block, route);
                    }
                }
                c.assertTrue(tick < STEP_DISCOVERY_LIMIT,
                        "death fixture never observed a reserved pending real step");
                return;
            }
            c.assertTrue(!player.isAlive(), "dead target unexpectedly revived");
            c.assertTrue(c.getWorld().getBlockState(oldMutation[0]).isAir(),
                    "FIRST WRONG MUTATION: stale step committed toward dead target");
            c.assertEquals(named.getBuildBlocksAvailable(), oldBudget[0],
                    "dead target step must not debit its old material budget");
            if (tick >= deathAt[0] + 8L) {
                String route = CrossedTerrainCoordinator.getSharedRouteDebugSummary(
                        named, oldTask[0].position(), oldTask[0].token());
                c.assertTrue(!route.contains("self:PLACE_STEP@" + oldMutation[0].toShortString()),
                        "dead target retained former route: " + route);
                Object action = field(goal, "pendingAction");
                c.assertTrue(action == null
                                || !actionPos(action, "blockPos").equals(oldMutation[0]),
                        "old death-invalidated construction task still pending");
                LOGGER.info("NEW_STEP_SAFETY_RESULT pass=true kind=live_target_death "
                                + "trigger={} oldCellAir=true oldBudgetUnchanged=true leaseReleased=true",
                        deathAt[0]);
                named.discard();
                player.discard();
                c.complete();
            }
        });
    }

    @GameTest(templateName = ARENA, batchId = "named_live_step_player_gamemode_creative",
            tickLimit = 600, required = true)
    public void realSurvivalPlayerBecomingCreativeCancelsSelectedStep(TestContext c) {
        runRealPlayerGamemodeRevocation(c, GameMode.CREATIVE);
    }

    @GameTest(templateName = ARENA, batchId = "named_live_step_player_gamemode_spectator",
            tickLimit = 600, required = true)
    public void realSurvivalPlayerBecomingSpectatorCancelsSelectedStep(TestContext c) {
        runRealPlayerGamemodeRevocation(c, GameMode.SPECTATOR);
    }

    private static void runRealPlayerGamemodeRevocation(TestContext c, GameMode mode) {
        prepareArena(c);
        prepareOakCanopy(c);
        ConnectedClientData client = ConnectedClientData.createDefault(
                new GameProfile(UUID.randomUUID(), "precommit-mode-test"), false);
        ServerPlayerEntity player = new ServerPlayerEntity(
                c.getWorld().getServer(), c.getWorld(),
                client.gameProfile(), client.syncedOptions());
        ClientConnection connection = new ClientConnection(NetworkSide.SERVERBOUND);
        EmbeddedChannel channel = new EmbeddedChannel(connection);
        c.getWorld().getServer().getPlayerManager().onPlayerConnect(connection, player, client);
        player.changeGameMode(GameMode.SURVIVAL);
        player.setInvulnerable(true);
        player.refreshPositionAndAngles(
                Vec3d.ofBottomCenter(c.getAbsolutePos(new BlockPos(14, 9, 7))), 0, 0);
        player.setOnGround(true);
        NamedCrewCrossedEntity named = c.spawnEntity(
                ModEntities.NAMED_CREW_CROSSED, new BlockPos(8, 2, 7));
        GameTestEntityAccess.restoreDefaultGoals(named);
        GameTestEntityAccess.clearTargetGoals(named);
        named.setPersistent();
        named.setOnGround(true);
        named.refreshBuildBlockBudget();
        named.setTarget(player);
        CrossedTraversalGoal goal = named.getTraversalGoal();

        long[] changedAt = {-1L};
        BlockPos[] oldMutation = {null};
        TraversalObjective[] oldTask = {null};
        int[] oldBudget = {-1};
        c.runAtEveryTick(() -> {
            long tick = c.getTick();
            c.assertTrue(named.isAlive() && player.isAlive() && !player.isRemoved(),
                    "real connected player and Named must stay alive while game mode changes");
            if (changedAt[0] < 0) {
                if (goal.getDebugSummary().startsWith("terrain PLACE_STEP/WINDUP")) {
                    Object action = field(goal, "pendingAction");
                    c.assertTrue(action != null, "real selected pending action required");
                    BlockPos block = actionPos(action, "blockPos");
                    BlockPos stand = actionPos(action, "standPos");
                    if (stand.equals(block.up()) && c.getWorld().getBlockState(block).isAir()
                            && named.getTarget() == player && named.isValidLiveTarget(player)
                            && named.isOnGround() && hasFootSupport(c, named)) {
                        TraversalObjective task =
                                (TraversalObjective) field(goal, "pendingConstructionObjective");
                        c.assertTrue(task != null && task.target() == player
                                        && task.kind() == TraversalObjective.Kind.PURSUIT
                                        && task.token() != null
                                        && Boolean.TRUE.equals(field(goal, "plannedRouteReserved")),
                                "genuine Survival player must own the original precommit pursuit");
                        String route = CrossedTerrainCoordinator.getSharedRouteDebugSummary(
                                named, task.position(), task.token());
                        c.assertTrue(route.contains("self:PLACE_STEP@" + block.toShortString()),
                                "genuine coordinator lease not observed: " + route);
                        oldMutation[0] = block.toImmutable();
                        oldTask[0] = task;
                        oldBudget[0] = named.getBuildBlocksAvailable();
                        changedAt[0] = tick;
                        player.changeGameMode(mode);
                        c.assertTrue(!named.isValidLiveTarget(player)
                                        && (mode == GameMode.CREATIVE ? player.isCreative() : player.isSpectator()),
                                "authoritative server game-mode transition did not revoke pursuit eligibility");
                        LOGGER.info("NEW_STEP_SAFETY_TRIGGER kind={} tick={} originalAction={} "
                                        + "oldOwner={} connectedUuid={}",
                                mode == GameMode.CREATIVE ? "creative_mode" : "spectator_mode",
                                tick, block, route, player.getUuid());
                    }
                }
                c.assertTrue(tick < STEP_DISCOVERY_LIMIT,
                        "connected real player never triggered a reserved Survival build windup");
                return;
            }
            c.assertTrue(!named.isValidLiveTarget(player)
                            && (mode == GameMode.CREATIVE ? player.isCreative() : player.isSpectator()),
                    "revoked game mode may not become valid again during old construction");
            c.assertTrue(c.getWorld().getBlockState(oldMutation[0]).isAir(),
                    "FIRST WRONG MUTATION: step committed toward Creative/Spectator target");
            c.assertEquals(named.getBuildBlocksAvailable(), oldBudget[0],
                    "unauthorized old player-mode task debited construction materials");
            if (tick >= changedAt[0] + 8L) {
                String route = CrossedTerrainCoordinator.getSharedRouteDebugSummary(
                        named, oldTask[0].position(), oldTask[0].token());
                c.assertTrue(!route.contains("self:PLACE_STEP@" + oldMutation[0].toShortString()),
                        "invalid former player-game-mode route was not released: " + route);
                Object action = field(goal, "pendingAction");
                c.assertTrue(action == null
                                || !actionPos(action, "blockPos").equals(oldMutation[0]),
                        "old exact construction action remained selected after game-mode revocation");
                LOGGER.info("NEW_STEP_SAFETY_RESULT pass=true kind={} trigger={} "
                                + "originalCellAir=true noMaterialDebit=true oldLeaseReleased=true",
                        mode == GameMode.CREATIVE ? "creative_mode" : "spectator_mode",
                        changedAt[0]);
                named.discard();
                c.getWorld().getServer().getPlayerManager().remove(player);
                channel.finishAndReleaseAll();
                c.complete();
            }
        });
    }

    @GameTest(templateName = ARENA, batchId = "named_live_step_builder_killed_precommit",
            tickLimit = 600, required = true)
    public void namedOwnerDeathReleasesItsUncommittedConstruction(TestContext c) {
        runRealBuilderRemoval(c, false);
    }

    @GameTest(templateName = ARENA, batchId = "named_live_step_builder_nether_transfer_precommit",
            tickLimit = 600, required = true)
    public void namedOwnerDimensionTransferReleasesItsOldWorldConstruction(TestContext c) {
        runRealBuilderRemoval(c, true);
    }

    private static void runRealBuilderRemoval(TestContext c, boolean dimensionTransfer) {
        prepareArena(c);
        prepareOakCanopy(c);
        PlayerEntity player = c.createMockPlayer(GameMode.SURVIVAL);
        player.refreshPositionAndAngles(
                Vec3d.ofBottomCenter(c.getAbsolutePos(new BlockPos(14, 9, 7))), 0, 0);
        player.setInvulnerable(true);
        player.setOnGround(true);
        NamedCrewCrossedEntity named = c.spawnEntity(
                ModEntities.NAMED_CREW_CROSSED, new BlockPos(8, 2, 7));
        GameTestEntityAccess.restoreDefaultGoals(named);
        GameTestEntityAccess.clearTargetGoals(named);
        named.setPersistent();
        named.setOnGround(true);
        named.refreshBuildBlockBudget();
        named.setTarget(player);
        CrossedTraversalGoal goal = named.getTraversalGoal();
        ServerWorld nether = c.getWorld().getServer().getWorld(World.NETHER);
        c.assertTrue(nether != null, "real Nether must exist for owner migration regression");
        if (dimensionTransfer) {
            nether.getChunk(0, 0);
        }
        long[] removedAt = {-1L};
        BlockPos[] mutation = {null};
        TraversalObjective[] oldTask = {null};
        Entity[] transferred = {null};
        int[] beforeBudget = {-1};
        c.runAtEveryTick(() -> {
            long tick = c.getTick();
            c.assertTrue(player.isAlive() && !player.isRemoved(),
                    "original untouched Survival target must remain alive in original world");
            if (removedAt[0] < 0) {
                if (goal.getDebugSummary().startsWith("terrain PLACE_STEP/WINDUP")) {
                    Object action = field(goal, "pendingAction");
                    c.assertTrue(action != null, "real selected action required for owner removal");
                    BlockPos block = actionPos(action, "blockPos");
                    BlockPos stand = actionPos(action, "standPos");
                    if (stand.equals(block.up()) && c.getWorld().getBlockState(block).isAir()
                            && named.isAlive() && named.isOnGround() && hasFootSupport(c, named)
                            && named.getTarget() == player) {
                        TraversalObjective task =
                                (TraversalObjective) field(goal, "pendingConstructionObjective");
                        c.assertTrue(task != null && task.target() == player
                                        && task.token() != null
                                        && Boolean.TRUE.equals(field(goal, "plannedRouteReserved")),
                                "live builder must own its actual task and coordinator route");
                        String route = CrossedTerrainCoordinator.getSharedRouteDebugSummary(
                                named, task.position(), task.token());
                        c.assertTrue(route.contains("self:PLACE_STEP@" + block.toShortString()),
                                "selected genuine builder route not present: " + route);
                        mutation[0] = block.toImmutable();
                        oldTask[0] = task;
                        beforeBudget[0] = named.getBuildBlocksAvailable();
                        removedAt[0] = tick;
                        if (dimensionTransfer) {
                            transferred[0] = named.teleportTo(new TeleportTarget(
                                    nether, new Vec3d(0.5D, 80.0D, 0.5D), Vec3d.ZERO,
                                    named.getYaw(), named.getPitch(), TeleportTarget.NO_OP));
                            c.assertTrue(transferred[0] instanceof NamedCrewCrossedEntity
                                            && transferred[0].getWorld() == nether
                                            && transferred[0].getUuid().equals(named.getUuid()),
                                    "actual Named builder must be recreated in real foreign dimension with same UUID");
                        } else {
                            named.kill();
                            c.assertTrue(!named.isAlive(),
                                    "real kill must remove the formerly authorized construction owner");
                        }
                        LOGGER.info("NEW_STEP_SAFETY_TRIGGER kind={} tick={} original={} "
                                        + "originalRoute={} builderUuid={}",
                                dimensionTransfer ? "builder_dimension_transfer" : "builder_death",
                                tick, block, route, named.getUuid());
                    }
                }
                c.assertTrue(tick < STEP_DISCOVERY_LIMIT,
                        "owner removal fixture never saw natural reserved PLACE_STEP");
                return;
            }
            c.assertTrue(c.getWorld().getBlockState(mutation[0]).isAir(),
                    "FIRST WRONG MUTATION: dead or other-dimension builder committed old step");
            c.assertEquals(named.getBuildBlocksAvailable(), beforeBudget[0],
                    "revoked original builder may not debit old material budget");
            c.assertTrue(dimensionTransfer
                            ? transferred[0] != null && transferred[0].getWorld() == nether
                            : !named.isAlive(),
                    "removed builder must remain dead or genuinely in Nether");
            if (tick >= removedAt[0] + 8L) {
                String route = CrossedTerrainCoordinator.getSharedRouteDebugSummary(
                        named, oldTask[0].position(), oldTask[0].token());
                c.assertTrue(!route.contains("self:PLACE_STEP@" + mutation[0].toShortString()),
                        "old-world lease survived original builder removal: " + route);
                LOGGER.info("NEW_STEP_SAFETY_RESULT pass=true kind={} trigger={} "
                                + "oldCellAir=true noBudgetDebit=true ownerLeaseReleased=true",
                        dimensionTransfer ? "builder_dimension_transfer" : "builder_death",
                        removedAt[0]);
                if (transferred[0] != null) {
                    transferred[0].discard();
                }
                named.discard();
                player.discard();
                c.complete();
            }
        });
    }

    // These are different ownership and physical-support failure mechanisms,
    // not variants of the pre-existing action/stand collision fixtures. Each
    // must first witness the REAL Goal-selected and coordinator-owned windup.
    @GameTest(templateName = ARENA, batchId = "named_live_step_foreign_route_release_isolated",
            tickLimit = 630, required = true)
    public void foreignActorCleanupCannotRevokeOtherBuildersRealLease(TestContext c) {
        runRealReservedStepLeaseBoundary(c, LeaseBoundary.FOREIGN_RELEASE);
    }

    private enum LeaseBoundary {
        FOREIGN_RELEASE, OWNER_REVOKED, SOURCE_SUPPORT_REMOVED
    }

    private static void runRealReservedStepLeaseBoundary(TestContext c, LeaseBoundary mode) {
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

        NamedCrewCrossedEntity foreign = mode == LeaseBoundary.FOREIGN_RELEASE
                ? c.spawnEntity(ModEntities.NAMED_CREW_CROSSED, new BlockPos(27, 2, 12))
                : null;
        if (foreign != null) {
            // A genuine other Named entity, not a fake lease/claim/identity.
            GameTestEntityAccess.restoreDefaultGoals(foreign);
            GameTestEntityAccess.clearTargetGoals(foreign);
            foreign.setPersistent();
        }

        long[] triggered = {-1L};
        BlockPos[] actionCell = {null}, sourceFooting = {null};
        TraversalObjective[] originalTask = {null};
        int[] materialBefore = {-1}, absentOwnerTicks = {0};
        c.runAtEveryTick(() -> {
            long tick = c.getTick();
            c.assertTrue(named.isAlive() && target.isAlive()
                            && named.getTarget() == target && named.isValidLiveTarget(target),
                    "original live Survival objective or builder identity was lost");
            if (triggered[0] < 0) {
                if (goal.getDebugSummary().startsWith("terrain PLACE_STEP/WINDUP")) {
                    Object action = field(goal, "pendingAction");
                    c.assertTrue(action != null, "real AI-selected action required");
                    BlockPos block = actionPos(action, "blockPos");
                    BlockPos stand = actionPos(action, "standPos");
                    BlockPos source = actionPos(action, "sourcePos");
                    BlockPos foot = source.down();
                    boolean realStep = stand.equals(block.up())
                            && stand.getY() == source.getY() + 1
                            && c.getWorld().getBlockState(block).isAir()
                            && named.isOnGround() && hasFootSupport(c, named);
                    boolean canRemoveFooting = mode != LeaseBoundary.SOURCE_SUPPORT_REMOVED
                            || (named.getBlockPos().equals(source)
                            && c.getWorld().getBlockState(foot).isSolidBlock(c.getWorld(), foot)
                            && !foot.equals(block)
                            && !new Box(foot).intersects(target.getBoundingBox()));
                    if (realStep && canRemoveFooting) {
                        TraversalObjective task = (TraversalObjective) field(
                                goal, "pendingConstructionObjective");
                        c.assertTrue(task != null && task.target() == target
                                        && task.kind() == TraversalObjective.Kind.PURSUIT
                                        && task.token() != null
                                        && Boolean.TRUE.equals(field(goal, "plannedRouteReserved")),
                                "a real task, objective token, and owned reservation are required");
                        String old = CrossedTerrainCoordinator.getSharedRouteDebugSummary(
                                named, task.position(), task.token());
                        c.assertTrue(old.contains("self:PLACE_STEP@" + block.toShortString()),
                                "selected action lacks its actual exact coordinator lease: " + old);
                        originalTask[0] = task;
                        actionCell[0] = block.toImmutable();
                        sourceFooting[0] = foot.toImmutable();
                        materialBefore[0] = named.getBuildBlocksAvailable();
                        triggered[0] = tick;
                        if (mode == LeaseBoundary.FOREIGN_RELEASE) {
                            c.assertTrue(foreign != null && foreign.isAlive()
                                            && !foreign.getUuid().equals(named.getUuid()),
                                    "second real Named must have separate identity");
                            c.assertTrue(!CrossedTerrainCoordinator.refreshActivePlannedRoute(
                                            foreign, task.position(), task.token()),
                                    "foreign Named refreshed another entity's coordinator lease");
                            CrossedTerrainCoordinator.releaseActiveRoute(foreign);
                            String stillOwned = CrossedTerrainCoordinator.getSharedRouteDebugSummary(
                                    named, task.position(), task.token());
                            c.assertTrue(stillOwned.contains("self:PLACE_STEP@" + block.toShortString()),
                                    "foreign release evicted the legitimate owner's reservation: " + stillOwned);
                        } else if (mode == LeaseBoundary.OWNER_REVOKED) {
                            CrossedTerrainCoordinator.releaseActiveRoute(named);
                            String released = CrossedTerrainCoordinator.getSharedRouteDebugSummary(
                                    named, task.position(), task.token());
                            c.assertTrue(!released.contains("self:PLACE_STEP@" + block.toShortString()),
                                    "actual owner route revocation did not take effect: " + released);
                        } else {
                            c.getWorld().setBlockState(foot, Blocks.AIR.getDefaultState());
                            c.assertTrue(c.getWorld().getBlockState(foot).isAir(),
                                    "selected source footing must be physically destroyed");
                        }
                        LOGGER.info("NEW_STEP_SAFETY_TRIGGER kind={} tick={} realAction={} source={} "
                                        + "foot={} material={} route={}",
                                mode, tick, block, source, foot, materialBefore[0], old);
                    }
                }
                c.assertTrue(tick < STEP_DISCOVERY_LIMIT,
                        "fixture did not find a real reserved supported PLACE_STEP for " + mode);
                return;
            }

            TraversalObjective task = originalTask[0];
            String owned = CrossedTerrainCoordinator.getSharedRouteDebugSummary(
                    named, task.position(), task.token());
            boolean exactOwner = owned.contains(
                    "self:PLACE_STEP@" + actionCell[0].toShortString());

            if (mode == LeaseBoundary.FOREIGN_RELEASE) {
                c.assertTrue(foreign.isAlive(), "separate foreign builder unexpectedly disappeared");
                if (c.getWorld().getBlockState(actionCell[0]).isOf(Blocks.COBBLESTONE)) {
                    c.assertEquals(named.getBuildBlocksAvailable(), materialBefore[0] - 1,
                            "legitimate owner did not debit exactly one physical PLACE_STEP");
                    LOGGER.info("NEW_STEP_SAFETY_RESULT pass=true kind={} trigger={} "
                                    + "ownerRetained=true actualCobble=true exactDebit=true",
                            mode, triggered[0]);
                    foreign.discard();
                    named.discard();
                    target.discard();
                    c.complete();
                    return;
                }
                c.assertTrue(tick < triggered[0] + 115,
                        "legitimate real owner never physically placed its leased step");
                return;
            }

            if (!exactOwner) {
                absentOwnerTicks[0]++;
                c.assertTrue(!c.getWorld().getBlockState(actionCell[0]).isOf(Blocks.COBBLESTONE),
                        "FIRST WRONG MUTATION: exact unowned construction was placed");
                c.assertEquals(named.getBuildBlocksAvailable(), materialBefore[0],
                        "unowned construction spent material without an exact live lease");
            }
            if (mode == LeaseBoundary.SOURCE_SUPPORT_REMOVED) {
                c.assertTrue(c.getWorld().getBlockState(sourceFooting[0]).isAir(),
                        "removed original source footing unexpectedly returned");
                c.assertTrue(!c.getWorld().getBlockState(actionCell[0]).isOf(Blocks.COBBLESTONE),
                        "FIRST WRONG MUTATION: build committed from destroyed source support");
                c.assertEquals(named.getBuildBlocksAvailable(), materialBefore[0],
                        "destroyed original source footing still cost building materials");
            }
            if (tick >= triggered[0] + 8) {
                c.assertTrue(absentOwnerTicks[0] >= 1,
                        "real lease revocation was not observed without its original owner");
                if (mode == LeaseBoundary.SOURCE_SUPPORT_REMOVED) {
                    c.assertTrue(!exactOwner,
                            "unsupported original source retained a stale reserved step: " + owned);
                }
                LOGGER.info("NEW_STEP_SAFETY_RESULT pass=true kind={} trigger={} "
                                + "oldLeaseAbsentTicks={} noUnauthorizedMaterialDebit=true",
                        mode, triggered[0], absentOwnerTicks[0]);
                named.discard();
                target.discard();
                c.complete();
            }
        });
    }

    /**
     * Two real Named entities independently select and reserve different
     * construction actions for different live Survival objectives. Releasing
     * the foreign ACTIVE lease must leave the other real lease untouched.
     * This is different from the no-claim foreign cleanup negative above.
     */
    @GameTest(templateName = ARENA, batchId = "named_two_owned_routes_foreign_release_isolated",
            tickLimit = 660, required = true)
    public void foreignActiveRealConstructionLeaseCannotEvictOtherOwner(TestContext c) {
        prepareArena(c);
        prepareOakCanopy(c);
        prepareOakCanopyShiftX(c, 12);
        PlayerEntity playerA = c.createMockPlayer(GameMode.SURVIVAL);
        playerA.refreshPositionAndAngles(
                Vec3d.ofBottomCenter(c.getAbsolutePos(new BlockPos(14, 9, 7))), 0, 0);
        playerA.setInvulnerable(true);
        playerA.setOnGround(true);
        PlayerEntity playerB = c.createMockPlayer(GameMode.SURVIVAL);
        playerB.refreshPositionAndAngles(
                Vec3d.ofBottomCenter(c.getAbsolutePos(new BlockPos(26, 9, 7))), 0, 0);
        playerB.setInvulnerable(true);
        playerB.setOnGround(true);
        NamedCrewCrossedEntity owner = c.spawnEntity(
                ModEntities.NAMED_CREW_CROSSED, new BlockPos(8, 2, 7));
        NamedCrewCrossedEntity foreign = c.spawnEntity(
                ModEntities.NAMED_CREW_CROSSED, new BlockPos(20, 2, 7));
        for (NamedCrewCrossedEntity actor : new NamedCrewCrossedEntity[] {owner, foreign}) {
            GameTestEntityAccess.restoreDefaultGoals(actor);
            GameTestEntityAccess.clearTargetGoals(actor);
            actor.setPersistent();
            actor.setOnGround(true);
            actor.refreshBuildBlockBudget();
        }
        // Stage real independent planner selection to avoid a false fixture
        // requirement that both actors receive their scarce probe budgets
        // on the same tick. Pause only the already-selected foreign actor.
        owner.setAiDisabled(true);
        foreign.setTarget(playerB);
        CrossedTraversalGoal ownerGoal = owner.getTraversalGoal();
        CrossedTraversalGoal foreignGoal = foreign.getTraversalGoal();
        long[] separatedAt = {-1L}, foreignPausedAt = {-1L};
        BlockPos[] ownedCell = {null};
        int[] budgetAtBoundary = {-1};
        c.runAtEveryTick(() -> {
            long tick = c.getTick();
            c.assertTrue(owner.isAlive() && foreign.isAlive() && playerA.isAlive()
                            && playerB.isAlive()
                            && (foreignPausedAt[0] < 0
                                    ? owner.getTarget() == null : owner.getTarget() == playerA)
                            && foreign.getTarget() == playerB,
                    "both original real builders and Survival objectives must remain alive");
            if (foreignPausedAt[0] < 0) {
                if (foreignGoal.getDebugSummary().startsWith("terrain PLACE_STEP/WINDUP")) {
                    Object first = field(foreignGoal, "pendingAction");
                    c.assertTrue(first != null, "foreign must naturally select an actual step");
                    BlockPos b = actionPos(first, "blockPos");
                    BlockPos stand = actionPos(first, "standPos");
                    TraversalObjective bTask = (TraversalObjective) field(
                            foreignGoal, "pendingConstructionObjective");
                    if (stand.equals(b.up()) && c.getWorld().getBlockState(b).isAir()
                            && bTask != null && bTask.target() == playerB
                            && bTask.token() != null
                            && Boolean.TRUE.equals(field(foreignGoal, "plannedRouteReserved"))) {
                        String originalForeign = CrossedTerrainCoordinator.getSharedRouteDebugSummary(
                                foreign, bTask.position(), bTask.token());
                        c.assertTrue(originalForeign.contains("self:PLACE_STEP@" + b.toShortString()),
                                "first real Named must independently own its natural foreign step");
                        foreignPausedAt[0] = tick;
                        foreign.setAiDisabled(true);
                        owner.setTarget(playerA);
                        owner.setAiDisabled(false);
                        LOGGER.info("NEW_STEP_SAFETY_TRIGGER kind=two_live_foreign_leases "
                                        + "phase=foreign_live_lease_paused tick={} action={} route={}",
                                tick, b, originalForeign);
                    }
                }
                c.assertTrue(tick < STEP_DISCOVERY_LIMIT,
                        "first real foreign builder never selected an authorized PLACE_STEP");
                return;
            }
            if (separatedAt[0] < 0) {
                if (ownerGoal.getDebugSummary().startsWith("terrain PLACE_STEP/WINDUP")) {
                    Object ownerAction = field(ownerGoal, "pendingAction");
                    Object otherAction = field(foreignGoal, "pendingAction");
                    c.assertTrue(ownerAction != null && otherAction != null,
                            "two independently selected actual construction actions required");
                    BlockPos a = actionPos(ownerAction, "blockPos");
                    BlockPos b = actionPos(otherAction, "blockPos");
                    BlockPos aStand = actionPos(ownerAction, "standPos");
                    BlockPos bStand = actionPos(otherAction, "standPos");
                    if (aStand.equals(a.up()) && bStand.equals(b.up())
                            && !a.equals(b)
                            && c.getWorld().getBlockState(a).isAir()
                            && c.getWorld().getBlockState(b).isAir()
                            && owner.isOnGround() && foreign.isOnGround()
                            && hasFootSupport(c, owner) && hasFootSupport(c, foreign)) {
                        TraversalObjective aTask =
                                (TraversalObjective) field(ownerGoal, "pendingConstructionObjective");
                        TraversalObjective bTask =
                                (TraversalObjective) field(foreignGoal, "pendingConstructionObjective");
                        c.assertTrue(aTask != null && bTask != null && aTask.target() == playerA
                                        && bTask.target() == playerB
                                        && aTask.token() != null && bTask.token() != null
                                        && Boolean.TRUE.equals(field(ownerGoal, "plannedRouteReserved"))
                                        && Boolean.TRUE.equals(field(foreignGoal, "plannedRouteReserved")),
                                "both different actual pending objectives must own planned routes");
                        String ownedRoute = CrossedTerrainCoordinator.getSharedRouteDebugSummary(
                                owner, aTask.position(), aTask.token());
                        String foreignRoute = CrossedTerrainCoordinator.getSharedRouteDebugSummary(
                                foreign, bTask.position(), bTask.token());
                        c.assertTrue(ownedRoute.contains("self:PLACE_STEP@" + a.toShortString())
                                        && foreignRoute.contains("self:PLACE_STEP@" + b.toShortString()),
                                "two real and independent active coordinator leases required: "
                                        + ownedRoute + " / " + foreignRoute);
                        budgetAtBoundary[0] = owner.getBuildBlocksAvailable();
                        ownedCell[0] = a.toImmutable();
                        separatedAt[0] = tick;
                        CrossedTerrainCoordinator.releaseActiveRoute(foreign);
                        String after = CrossedTerrainCoordinator.getSharedRouteDebugSummary(
                                owner, aTask.position(), aTask.token());
                        c.assertTrue(after.contains("self:PLACE_STEP@" + a.toShortString()),
                                "releasing genuinely active foreign claim revoked owner: " + after);
                        LOGGER.info("NEW_STEP_SAFETY_TRIGGER kind=two_live_foreign_leases "
                                        + "tick={} ownerAction={} foreignAction={} "
                                        + "ownerRoute={} foreignRoute={}",
                                tick, a, b, ownedRoute, foreignRoute);
                    }
                }
                c.assertTrue(tick < foreignPausedAt[0] + 90,
                        "second true builder did not select its lease before held foreign TTL elapsed");
                return;
            }
            if (c.getWorld().getBlockState(ownedCell[0]).isOf(Blocks.COBBLESTONE)) {
                c.assertEquals(owner.getBuildBlocksAvailable(), budgetAtBoundary[0] - 1,
                        "original owner must make its own one-block material debit");
                LOGGER.info("NEW_STEP_SAFETY_RESULT pass=true kind=two_live_foreign_leases "
                                + "trigger={} bothRealLeases=true firstOwnerBuilt=true "
                                + "exactOneBlockDebit=true",
                        separatedAt[0]);
                owner.discard();
                foreign.discard();
                playerA.discard();
                playerB.discard();
                c.complete();
                return;
            }
            c.assertTrue(tick < separatedAt[0] + 80,
                    "legitimate real owner did not complete construction after foreign release");
        });
    }

    @GameTest(templateName = ARENA, batchId = "named_connected_survival_logout_precommit",
            tickLimit = 640, required = true)
    public void realConnectedPlayerLogoutCancelsItsUncommittedBuild(TestContext c) {
        runRealConnectedPlayerLifecycle(c, false);
    }

    @GameTest(templateName = ARENA, batchId = "named_same_uuid_new_live_player_entity_precommit",
            tickLimit = 640, required = true)
    public void reconnectedSameUuidMustNotInheritFormerPlayerEntityLease(TestContext c) {
        runRealConnectedPlayerLifecycle(c, true);
    }

    /**
     * Both cases begin with a real connected Survival client and a real owned
     * PLACE_STEP. A logout leaves no player; a same-UUID reconnect replaces the
     * *entity identity* while preserving UUID, physical feet position, and
     * dimension. That is an adversarial case distinct from an ordinary new-UUID
     * target switch to a different floor, already covered by the baseline.
     */
    private static void runRealConnectedPlayerLifecycle(TestContext c, boolean reconnect) {
        prepareArena(c);
        prepareOakCanopy(c);
        ServerWorld world = c.getWorld();
        var playerManager = world.getServer().getPlayerManager();
        UUID liveUuid = UUID.randomUUID();
        ConnectedClientData client = ConnectedClientData.createDefault(
                new GameProfile(liveUuid, "live-lease-case"), false);
        ServerPlayerEntity original = new ServerPlayerEntity(
                world.getServer(), world, client.gameProfile(), client.syncedOptions());
        ClientConnection connection = new ClientConnection(NetworkSide.SERVERBOUND);
        EmbeddedChannel channel = new EmbeddedChannel(connection);
        playerManager.onPlayerConnect(connection, original, client);
        original.changeGameMode(GameMode.SURVIVAL);
        original.setInvulnerable(true);
        Vec3d exactPlayerPosition =
                Vec3d.ofBottomCenter(c.getAbsolutePos(new BlockPos(14, 9, 7)));
        original.refreshPositionAndAngles(exactPlayerPosition, 0, 0);
        original.setOnGround(true);

        NamedCrewCrossedEntity named = c.spawnEntity(
                ModEntities.NAMED_CREW_CROSSED, new BlockPos(8, 2, 7));
        GameTestEntityAccess.restoreDefaultGoals(named);
        GameTestEntityAccess.clearTargetGoals(named);
        named.setPersistent();
        named.setOnGround(true);
        named.refreshBuildBlockBudget();
        named.setTarget(original);
        CrossedTraversalGoal goal = named.getTraversalGoal();

        long[] switchedAt = {-1L};
        BlockPos[] oldMutation = {null};
        TraversalObjective[] oldObjective = {null};
        Object[] oldAction = {null};
        int[] originalBudget = {-1};
        ServerPlayerEntity[] replacement = {null};
        EmbeddedChannel[] replacementChannel = {null};
        boolean[] originalChannelClosed = {false}, newTaskAuthorized = {false};
        c.runAtEveryTick(() -> {
            try {
                long tick = c.getTick();
                c.assertTrue(named.isAlive() && !named.isRemoved(),
                        "live Named identity was lost during real network lifecycle test");
                if (switchedAt[0] < 0L) {
                    c.assertTrue(original.isAlive() && !original.isRemoved()
                                    && playerManager.getPlayer(liveUuid) == original
                                    && named.getTarget() == original
                                    && named.isValidLiveTarget(original),
                            "initial player must be genuinely connected, valid and targeted");
                    if (goal.getDebugSummary().startsWith("terrain PLACE_STEP/WINDUP")) {
                        Object selected = field(goal, "pendingAction");
                        c.assertTrue(selected != null, "requires real AI-selected PLACE_STEP");
                        BlockPos block = actionPos(selected, "blockPos");
                        BlockPos stand = actionPos(selected, "standPos");
                        BlockPos source = actionPos(selected, "sourcePos");
                        if (stand.equals(block.up()) && stand.getY() == source.getY() + 1
                                && world.getBlockState(block).isAir()
                                && named.isOnGround() && hasFootSupport(c, named)) {
                            TraversalObjective task = (TraversalObjective) field(
                                    goal, "pendingConstructionObjective");
                            c.assertTrue(task != null && task.target() == original
                                            && task.token() != null
                                            && task.kind() == TraversalObjective.Kind.PURSUIT
                                            && Boolean.TRUE.equals(field(goal, "plannedRouteReserved")),
                                    "old connected entity must own actual live construction task");
                            String route = CrossedTerrainCoordinator.getSharedRouteDebugSummary(
                                    named, task.position(), task.token());
                            c.assertTrue(route.contains("self:PLACE_STEP@" + block.toShortString()),
                                    "old connected player task had no real reservation: " + route);
                            switchedAt[0] = tick;
                            oldMutation[0] = block.toImmutable();
                            oldObjective[0] = task;
                            oldAction[0] = selected;
                            originalBudget[0] = named.getBuildBlocksAvailable();

                            playerManager.remove(original);
                            channel.finishAndReleaseAll();
                            originalChannelClosed[0] = true;
                            c.assertTrue(playerManager.getPlayer(liveUuid) != original,
                                    "real logout did not remove old player from server manager");
                            if (reconnect) {
                                ConnectedClientData newClient = ConnectedClientData.createDefault(
                                        new GameProfile(liveUuid, "live-lease-case"), false);
                                ServerPlayerEntity newPlayer = new ServerPlayerEntity(
                                        world.getServer(), world,
                                        newClient.gameProfile(), newClient.syncedOptions());
                                ClientConnection newConnection =
                                        new ClientConnection(NetworkSide.SERVERBOUND);
                                EmbeddedChannel newChannel = new EmbeddedChannel(newConnection);
                                replacementChannel[0] = newChannel;
                                playerManager.onPlayerConnect(newConnection, newPlayer, newClient);
                                newPlayer.changeGameMode(GameMode.SURVIVAL);
                                newPlayer.setInvulnerable(true);
                                newPlayer.refreshPositionAndAngles(exactPlayerPosition, 0, 0);
                                newPlayer.setOnGround(true);
                                replacement[0] = newPlayer;
                                named.setTarget(newPlayer);
                                c.assertTrue(newPlayer != original
                                                && newPlayer.getUuid().equals(original.getUuid())
                                                && newPlayer.getBlockPos().equals(
                                                        original.getBlockPos())
                                                && playerManager.getPlayer(liveUuid) == newPlayer
                                                && named.getTarget() == newPlayer,
                                        "same-UUID reconnect needs different live registered entity "
                                                + "at the EXACT original player position");
                            }
                            LOGGER.info("NEW_STEP_SAFETY_TRIGGER kind={} tick={} oldPlayer={} "
                                            + "oldAction={} exactRoute={} sameUuidNewEntity={}",
                                    reconnect ? "same_uuid_reconnect" : "real_connected_logout",
                                    tick, liveUuid, block, route, reconnect);
                        }
                    }
                    c.assertTrue(tick < STEP_DISCOVERY_LIMIT,
                            "no true connected Survival-player construction windup occurred");
                    return;
                }

                ServerPlayerEntity now = replacement[0];
                c.assertTrue(playerManager.getPlayer(liveUuid) == now,
                        "connected player-manager state does not match logout/rejoin");
                if (reconnect) {
                    c.assertTrue(now != null && now.isAlive() && !now.isRemoved()
                                    && named.getTarget() == now
                                    && named.isValidLiveTarget(now)
                                    && now.getUuid().equals(original.getUuid())
                                    && now != original
                                    && now.getBlockPos().equals(original.getBlockPos()),
                            "same UUID cannot substitute old disconnected entity identity");
                } else {
                    c.assertTrue(!named.isValidLiveTarget(original),
                            "disconnected old player remains a valid target");
                }

                Object current = field(goal, "pendingAction");
                TraversalObjective currentTask =
                        (TraversalObjective) field(goal, "pendingConstructionObjective");
                if (reconnect && current != null && current != oldAction[0]
                        && currentTask != null && currentTask.target() == now
                        && Boolean.TRUE.equals(field(goal, "plannedRouteReserved"))) {
                    newTaskAuthorized[0] = true;
                }
                if (tick <= switchedAt[0] + 2L) {
                    c.assertTrue(world.getBlockState(oldMutation[0]).isAir()
                                    && named.getBuildBlocksAvailable() == originalBudget[0],
                            "FIRST WRONG MUTATION: disconnected old entity committed old step");
                }
                if (tick >= switchedAt[0] + 2L) {
                    c.assertTrue(current != oldAction[0]
                                    && (currentTask == null
                                            || currentTask.target() != original),
                            "old entity's exact selected action/objective survived its real logout");
                }
                if (!reconnect) {
                    c.assertTrue(world.getBlockState(oldMutation[0]).isAir()
                                    && named.getBuildBlocksAvailable() == originalBudget[0],
                            "unconnected old player still caused building material debit");
                } else if (named.getBuildBlocksAvailable() < originalBudget[0]) {
                    c.assertTrue(newTaskAuthorized[0],
                            "same-UUID replacement spent materials without NEW entity-owned route");
                }

                if (tick >= switchedAt[0] + 8L) {
                    if (!reconnect) {
                        String stale = CrossedTerrainCoordinator.getSharedRouteDebugSummary(
                                named, oldObjective[0].position(), oldObjective[0].token());
                        c.assertTrue(!stale.contains(
                                        "self:PLACE_STEP@" + oldMutation[0].toShortString()),
                                "disconnected player's coordinator lease survived: " + stale);
                    }
                    LOGGER.info("NEW_STEP_SAFETY_RESULT pass=true kind={} trigger={} "
                                    + "oldActionReleased=true exactPlayerIdentityChecked=true "
                                    + "noOldEntityDebit=true freshNewTaskSeen={}",
                            reconnect ? "same_uuid_reconnect" : "real_connected_logout",
                            switchedAt[0], newTaskAuthorized[0]);
                    named.discard();
                    cleanupConnectedPlayer(world, replacement[0], replacementChannel[0]);
                    cleanupConnectedPlayer(world, original,
                            originalChannelClosed[0] ? null : channel);
                    c.complete();
                }
            } catch (RuntimeException | Error failure) {
                named.discard();
                cleanupConnectedPlayer(world, replacement[0], replacementChannel[0]);
                cleanupConnectedPlayer(world, original,
                        originalChannelClosed[0] ? null : channel);
                throw failure;
            }
        });
    }

    private static void cleanupConnectedPlayer(
            ServerWorld world, ServerPlayerEntity player, EmbeddedChannel channel) {
        if (player != null && world.getServer().getPlayerManager().getPlayer(player.getUuid())
                == player) {
            world.getServer().getPlayerManager().remove(player);
        }
        if (channel != null) {
            channel.finishAndReleaseAll();
        }
    }

    @GameTest(templateName = ARENA, batchId = "named_committed_step_target_dies_after_debit",
            tickLimit = 650, required = true)
    public void targetDiesAfterIrreversibleRealStepKeepsSupportAndExactDebit(TestContext c) {
        runPhysicalPostcommitOwnerBoundary(c, false);
    }

    @GameTest(templateName = ARENA, batchId = "named_committed_step_builder_dies_after_debit",
            tickLimit = 650, required = true)
    public void builderDiesAfterIrreversibleRealStepKeepsSupportAndExactDebit(TestContext c) {
        runPhysicalPostcommitOwnerBoundary(c, true);
    }

    /**
     * Contrasts the independently verified PRE-commit target/builder deaths:
     * a completed, actually placed support is irreversible, and its material
     * debit cannot be refunded or repeated when either principal dies.
     * The selection, actual placement, material debit and post-death world
     * footprint are all observed from running Minecraft, not fabricated.
     */
    private static void runPhysicalPostcommitOwnerBoundary(TestContext c, boolean killBuilder) {
        prepareArena(c);
        prepareOakCanopy(c);
        PlayerEntity player = c.createMockPlayer(GameMode.SURVIVAL);
        player.refreshPositionAndAngles(
                Vec3d.ofBottomCenter(c.getAbsolutePos(new BlockPos(14, 9, 7))), 0, 0);
        player.setInvulnerable(true);
        player.setOnGround(true);
        NamedCrewCrossedEntity named = c.spawnEntity(
                ModEntities.NAMED_CREW_CROSSED, new BlockPos(8, 2, 7));
        GameTestEntityAccess.restoreDefaultGoals(named);
        GameTestEntityAccess.clearTargetGoals(named);
        named.setPersistent();
        named.setOnGround(true);
        named.refreshBuildBlockBudget();
        named.setTarget(player);
        CrossedTraversalGoal goal = named.getTraversalGoal();
        long[] selectedAt = {-1L}, committedAt = {-1L};
        BlockPos[] originalMutation = {null};
        TraversalObjective[] originalTask = {null};
        Object[] selectedAction = {null};
        int[] budgetBefore = {-1}, cobbleBefore = {-1};
        c.runAtEveryTick(() -> {
            long tick = c.getTick();
            if (selectedAt[0] < 0) {
                c.assertTrue(named.isAlive() && player.isAlive()
                                && named.getTarget() == player && named.isValidLiveTarget(player),
                        "both real actors must remain live during initial construction");
                if (goal.getDebugSummary().startsWith("terrain PLACE_STEP/WINDUP")) {
                    Object action = field(goal, "pendingAction");
                    c.assertTrue(action != null, "actual Goal-owned construction required");
                    BlockPos block = actionPos(action, "blockPos");
                    BlockPos source = actionPos(action, "sourcePos");
                    BlockPos stand = actionPos(action, "standPos");
                    if (stand.equals(block.up()) && stand.getY() == source.getY() + 1
                            && c.getWorld().getBlockState(block).isAir()
                            && named.isOnGround() && hasFootSupport(c, named)) {
                        TraversalObjective task = (TraversalObjective) field(
                                goal, "pendingConstructionObjective");
                        c.assertTrue(task != null && task.kind() == TraversalObjective.Kind.PURSUIT
                                        && task.target() == player && task.token() != null
                                        && Boolean.TRUE.equals(field(goal, "plannedRouteReserved")),
                                "selected real step must own the exact current player task");
                        String route = CrossedTerrainCoordinator.getSharedRouteDebugSummary(
                                named, task.position(), task.token());
                        c.assertTrue(route.contains("self:PLACE_STEP@" + block.toShortString()),
                                "real step missing its exact currently owned lease: " + route);
                        originalMutation[0] = block.toImmutable();
                        originalTask[0] = task;
                        selectedAction[0] = action;
                        budgetBefore[0] = named.getBuildBlocksAvailable();
                        cobbleBefore[0] = countPhysicalCobblestoneInArena(c);
                        selectedAt[0] = tick;
                        LOGGER.info("NEW_STEP_SAFETY_TRIGGER kind={} phase=selected tick={} "
                                        + "originalAction={} budget={} oldCobble={} route={}",
                                killBuilder ? "postcommit_builder_death" : "postcommit_target_death",
                                tick, block, budgetBefore[0], cobbleBefore[0], route);
                    }
                }
                c.assertTrue(tick < STEP_DISCOVERY_LIMIT,
                        "postcommit death case never saw naturally selected and leased PLACE_STEP");
                return;
            }
            if (committedAt[0] < 0) {
                c.assertTrue(named.isAlive() && player.isAlive(),
                        "no actor should die before actual irreversible construction");
                if (c.getWorld().getBlockState(originalMutation[0]).isOf(Blocks.COBBLESTONE)) {
                    c.assertEquals(named.getBuildBlocksAvailable(), budgetBefore[0] - 1,
                            "actual new cobble did not debit exactly one construction block");
                    c.assertEquals(countPhysicalCobblestoneInArena(c), cobbleBefore[0] + 1,
                            "newly committed terrain action changed other blocks unexpectedly");
                    committedAt[0] = tick;
                    if (killBuilder) {
                        named.kill();
                        c.assertTrue(!named.isAlive(),
                                "builder death after real placement must be real");
                    } else {
                        player.kill();
                        c.assertTrue(!player.isAlive(),
                                "target death after real placement must be real");
                    }
                    LOGGER.info("NEW_STEP_SAFETY_TRIGGER kind={} phase=committed tick={} "
                                    + "selected={} physicallyPlaced={} exactDebit={} killed={}",
                            killBuilder ? "postcommit_builder_death" : "postcommit_target_death",
                            tick, selectedAt[0], originalMutation[0],
                            named.getBuildBlocksAvailable(), killBuilder ? "builder" : "target");
                } else {
                    c.assertEquals(named.getBuildBlocksAvailable(), budgetBefore[0],
                            "materials spent before the selected real cobblestone existed");
                }
                c.assertTrue(tick < selectedAt[0] + 36,
                        "fixture never physically committed original selected PLACE_STEP");
                return;
            }

            c.assertTrue(c.getWorld().getBlockState(originalMutation[0]).isOf(Blocks.COBBLESTONE),
                    "irreversible genuine support was improperly rolled back after death");
            c.assertEquals(named.getBuildBlocksAvailable(), budgetBefore[0] - 1,
                    "committed construction was refunded or double-debited after death");
            c.assertEquals(countPhysicalCobblestoneInArena(c), cobbleBefore[0] + 1,
                    "post-death construction changed a second physical block");
            c.assertTrue(killBuilder ? !named.isAlive() : !player.isAlive(),
                    "original principal death was unexpectedly reversed");
            if (tick >= committedAt[0] + 8) {
                String remaining = CrossedTerrainCoordinator.getSharedRouteDebugSummary(
                        named, originalTask[0].position(), originalTask[0].token());
                c.assertTrue(!remaining.contains(
                                "self:PLACE_STEP@" + originalMutation[0].toShortString()),
                        "dead actor or objective kept irreversible active mutation lease: " + remaining);
                if (!killBuilder) {
                    // A living builder must clear obsolete work. A DEAD mob
                    // need not clear its inert Java field to be safe: only
                    // actual world mutation, debit and lease ownership count.
                    Object current = field(goal, "pendingAction");
                    c.assertTrue(current == null || current != selectedAction[0],
                            "living builder retained old action after target death");
                }
                LOGGER.info("NEW_STEP_SAFETY_RESULT pass=true kind={} selected={} "
                                + "committed={} physicalSupportRetained=true exactDebit=true "
                                + "noFurtherMutation=true activeOwnerReleased=true",
                        killBuilder ? "postcommit_builder_death" : "postcommit_target_death",
                        selectedAt[0], committedAt[0]);
                named.discard();
                player.discard();
                c.complete();
            }
        });
    }

    static int countPhysicalCobblestoneInArena(TestContext c) {
        int count = 0;
        for (int x = 0; x < 32; x++) {
            for (int z = 0; z < 16; z++) {
                for (int y = 2; y < 16; y++) {
                    if (c.getWorld().getBlockState(
                            c.getAbsolutePos(new BlockPos(x, y, z))).isOf(Blocks.COBBLESTONE)) {
                        count++;
                    }
                }
            }
        }
        return count;
    }

    static void prepareArena(TestContext c) {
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

    static void prepareOakCanopy(TestContext c) {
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

    private static void prepareOakCanopyShiftX(TestContext c, int dx) {
        for (int y = 6; y <= 8; y++) {
            for (int x = 10; x <= 14; x++) {
                for (int z = 5; z <= 9; z++) {
                    c.setBlockState(new BlockPos(x + dx, y, z), stableLeaves());
                }
            }
        }
        for (int x = 8; x <= 19; x++) {
            for (int z = 2; z <= 12; z++) {
                c.setBlockState(new BlockPos(x + dx, 8, z), stableLeaves());
            }
        }
        for (int x = 11; x <= 13; x++) {
            for (int z = 6; z <= 8; z++) {
                c.setBlockState(new BlockPos(x + dx, 9, z), stableLeaves());
            }
        }
        for (int y = 2; y <= 8; y++) {
            c.setBlockState(new BlockPos(12 + dx, y, 7), Blocks.OAK_LOG);
        }
    }
}
