package com.branrod.crossednomad.gametest;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.branrod.crossednomad.entity.NamedCrewCrossedEntity;
import com.branrod.crossednomad.entity.ai.CrossedTraversalGoal;
import com.branrod.crossednomad.registry.ModEntities;
import com.branrod.crossednomad.util.CrossedNaturalPathProbe;
import com.branrod.crossednomad.util.CrossedNavigationHelper;
import com.branrod.crossednomad.util.CrossedNavigationRequest;

import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.Blocks;
import net.minecraft.block.LeavesBlock;
import net.minecraft.entity.Entity;
import net.minecraft.entity.MovementType;
import net.minecraft.entity.ai.pathing.Path;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.server.world.ChunkTicketType;
import net.minecraft.test.GameTest;
import net.minecraft.test.BeforeBatch;
import net.minecraft.test.AfterBatch;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.GameMode;
import net.minecraft.world.GameRules;
import net.minecraft.server.world.ServerWorld;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * A2 tick 609: an actually landed, newly placed step competes with an incomplete
 * vanilla path that descends FIRST and only later reaches a higher terminal.
 * All routes here are computed by Minecraft over real collision geometry.
 * Neither the Named's path, movement, velocity nor grounded state is scripted.
 *
 * <p>The first case deliberately FAILS AS AN INVALID FIXTURE if vanilla does
 * not produce both independent routes. Merely climbing the initial step cannot
 * count as coverage of this specific route-choice bug. The separate complete
 * down/up negative control preserves vanilla's authoritative safe detours.
 */
public final class NamedCrewFirstLowerHigherPartialGameTests implements FabricGameTest {
    private static final String ARENA = "crossed_nomad_gametest:large_empty";
    private static final Logger LOGGER = LoggerFactory.getLogger(
            NamedCrewFirstLowerHigherPartialGameTests.class);
    private static final ChunkTicketType<ChunkPos> TICKET = ChunkTicketType.create(
            "named_lower_first_higher_partial", Comparator.comparingLong(ChunkPos::toLong), 600);
    private static final BlockPos EXPECTED_LANDED_LOCAL = new BlockPos(15, 4, 7);
    private static final int STEP_DISCOVERY_LIMIT = 475;
    private static final int DUAL_PATH_WITNESS_WINDOW = 12;
    private static final int PHYSICAL_ASCENT_WINDOW = 36;
    private static final String P38_PERMISSION_BATCH = "p38_native_08_permission_revoked";
    private static Boolean p38PriorGriefingPermission;
    private enum PostStepNegative {
        NONE, UPPER_SUPPORT_REMOVED, ORIGINAL_SUPPORT_REMOVED,
        SAME_POSITION_NEW_PLAYER, COMPLETE_PLAYER_ROUTE_OPENED,
        SAME_PLAYER_DIAGONAL_DRIFT, NATIVE_RECALC_ORIGINAL_SUPPORT_REMOVED,
        NATIVE_RECALC_SAFE_CONTINUITY,
        P38_NATIVE_Z_DRIFT, P38_NATIVE_DIAGONAL_DRIFT,
        P38_NATIVE_UPPER_SUPPORT_LOST, P38_NATIVE_HEADROOM_BLOCKED,
        P38_NATIVE_DIFFERENT_UUID, P38_NATIVE_COMPLETE_ROUTE,
        P38_NATIVE_FOREIGN_COMMAND, P38_NATIVE_PERMISSION_REVOKED,
        P38_NATIVE_TASK_REPLACED
    }

    private static final class Evidence {
        BlockPos source, support, stand, lowerTerminal, upperEndpoint;
        long selected = -1, placed = -1, landed = -1, witnessed = -1;
        int budgetAtSelection = -1, lowerFirstHigherProbes, adoptedLowerFirstHigher;
        int nearSix, unsupportedGroundFrames;
        double distanceAtLanding = Double.NaN;
        double bestGroundedDistance = Double.POSITIVE_INFINITY;
        double highestGroundedY = Double.NEGATIVE_INFINITY;
        double lowestY = Double.POSITIVE_INFINITY;
        double postLandingTravel;
        boolean realAirborne, startedBelow, independentCompleteUpward;
        boolean physicallyDescended, physicallyReachedHigher;
        Vec3d previousActor, previousPlayer;
        Path priorInstalledPath;
        long priorRequest = -1L;
        int equivalentLiveFreshWitnesses, redundantOwnedRevisionBumps;
        int changedTopologyCommands;
        long postStepNegativeAt = -1L;
        Path postStepNegativePriorPath;
        long postStepNegativePriorRevision = -1L;
        BlockPos postStepNegativeUpper;
        long postStepCompleteAdoptedAt = -1L;
        double postStepCompleteDistanceAtAdoption = Double.NaN;
        Vec3d postStepCompleteActorAtAdoption;
        double postStepCompleteBestGap = Double.POSITIVE_INFINITY;
        boolean postStepCompletePhysicallyAdvanced;
        BlockPos diagonalInitialPlayerBlock;
        long diagonalCrossedAt = -1L;
        boolean diagonalExactOwnerRetained;
        Path nativeRecalculatedPath;
        long nativeRecalculatedAt = -1L;
        BlockPos p38InitialPlayerBlock;
        long p38RealDriftAt = -1L;
        Path p38ForeignPath;
        long p38ForeignRequest = -1L;
        boolean p38Triggered;

        String receipt(TestContext c, NamedCrewCrossedEntity named) {
            return "tick=" + c.getTick() + " selected=" + selected + " placed=" + placed
                    + " landed=" + landed + " witnessed=" + witnessed
                    + " source=" + source + " support=" + support + " stand=" + stand
                    + " lowerTerminal=" + lowerTerminal + " upper=" + upperEndpoint
                    + " lowerFirstHigher=" + lowerFirstHigherProbes
                    + " ownedLowerFirstHigher=" + adoptedLowerFirstHigher
                    + " equivalentLiveFresh=" + equivalentLiveFreshWitnesses
                    + " redundantOwnedRevisionBumps=" + redundantOwnedRevisionBumps
                    + " changedTopologyCommands=" + changedTopologyCommands
                    + " independentCompleteUp=" + independentCompleteUpward
                    + " airborne=" + realAirborne + " below=" + startedBelow
                    + " descended=" + physicallyDescended + " reachedHigher=" + physicallyReachedHigher
                    + " highestGroundedY=" + highestGroundedY + " lowestY=" + lowestY
                    + " bestGroundedGap=" + bestGroundedDistance
                    + " landingGap=" + distanceAtLanding + " travel=" + postLandingTravel
                    + " nearSix=" + nearSix + " goal=" + named.getTraversalGoal().getDebugSummary();
        }
    }

    // Required physical proof for this R4c-derived *post-step supported spur*
    // candidate. On exact R4c the unchanged height, travel, and closing
    // predicates fail. Never weaken this fixture just to turn the suite green.
    @GameTest(templateName = ARENA, batchId = "named_strict_supported_first_handoff_upper_route",
            tickLimit = 740, required = true)
    public void physicalBuiltStandHasLowerFirstHigherPartialAndIndependentShortUpRoute(TestContext c) {
        runPhysicalFork(c, true);
    }

    // Separately preserved p33 no-op continuity regression. p34 deliberately
    // does not include p33's command-reissue change, so this unrelated test
    // remains unregistered rather than falsely claimed GREEN.
    public void physicallyKeepsEquivalentOwnedPartialWithoutDuplicateCommand(TestContext c) {
        runPhysicalFork(c, false);
    }

    @GameTest(templateName = ARENA, batchId = "named_poststep_upper_support_invalidated_physically",
            tickLimit = 740, required = true)
    public void physicallyDropsUpperSpurWhenRequiredSupportIsRemoved(TestContext c) {
        runPhysicalFork(c, true, PostStepNegative.UPPER_SUPPORT_REMOVED);
    }

    @GameTest(templateName = ARENA, batchId = "named_poststep_original_cobble_removed_while_grounded",
            tickLimit = 740, required = true)
    public void physicallyReleasesUpperSpurWhenBuiltCobbleSupportIsRemoved(TestContext c) {
        runPhysicalFork(c, true, PostStepNegative.ORIGINAL_SUPPORT_REMOVED);
    }

    @GameTest(templateName = ARENA, batchId = "named_poststep_live_replacement_releases_old_owned_spur",
            tickLimit = 740, required = true)
    public void physicallyReleasesUpperSpurOnDistinctLivePlayerReplacement(TestContext c) {
        runPhysicalFork(c, true, PostStepNegative.SAME_POSITION_NEW_PLAYER);
    }

    @GameTest(templateName = ARENA, batchId = "named_poststep_new_complete_player_route_preempts_old_upspur",
            tickLimit = 740, required = true)
    public void physicallyKeepsNewCompletePlayerRouteAfterOldSpurPreemption(TestContext c) {
        runPhysicalFork(c, true, PostStepNegative.COMPLETE_PLAYER_ROUTE_OPENED);
    }

    // The same real moving player is allowed a bounded diagonal drift by
    // canRetainPostStepSpur. An earlier generic objective invalidation must not
    // stop this exact safe Goal-owned upward path before that check executes.
    @GameTest(templateName = ARENA, batchId = "named_poststep_same_player_diagonal_spur_continuity",
            tickLimit = 740, required = true)
    public void physicallyRetainsSafeUpwardSpurAcrossRealDiagonalPlayerDrift(TestContext c) {
        runPhysicalFork(c, true, PostStepNegative.SAME_PLAYER_DIAGONAL_DRIFT);
    }

    // Vanilla replaces its Path directly in recalculatePath() without issuing
    // a new navigation command revision. Removing the ACTUAL built support
    // immediately afterwards must invalidate that same Goal-owned command.
    @GameTest(templateName = ARENA, batchId = "named_poststep_native_recalc_original_support_invalidated",
            tickLimit = 740, required = true)
    public void physicallyStopsSameCommandNativeRecalculatedSpurAfterBuiltSupportLoss(TestContext c) {
        runPhysicalFork(c, true, PostStepNegative.NATIVE_RECALC_ORIGINAL_SUPPORT_REMOVED);
    }

    // Positive counterpart: when native Minecraft recalculates the SAME
    // command to the same safe supported upper stand, a mere new Path object
    // must not erase ownership or strand the legal upward navigation.
    @GameTest(templateName = ARENA, batchId = "named_poststep_native_safe_recalc_keeps_exact_owner",
            tickLimit = 740, required = true)
    public void physicallyRetainsNativeRecalculatedSafeUpperSpurToGroundedLanding(TestContext c) {
        runPhysicalFork(c, true, PostStepNegative.NATIVE_RECALC_SAFE_CONTINUITY);
    }

    @GameTest(templateName = ARENA, batchId = "p38_native_01_safe_lateral_drift",
            tickLimit = 740, required = true)
    public void p38n01NativeSafeRecalculationSurvivesSamePlayerOneBlockLateralDrift(TestContext c) {
        runPhysicalFork(c, true, PostStepNegative.P38_NATIVE_Z_DRIFT);
    }

    @GameTest(templateName = ARENA, batchId = "p38_native_02_safe_diagonal_drift",
            tickLimit = 740, required = true)
    public void p38n02SameCommandNativeRecalculationSurvivesRealDiagonalPlayerReversal(TestContext c) {
        runPhysicalFork(c, true, PostStepNegative.P38_NATIVE_DIAGONAL_DRIFT);
    }

    @GameTest(templateName = ARENA, batchId = "p38_native_03_upper_support_removed",
            tickLimit = 740, required = true)
    public void p38n03NativePathRecalculationCannotRetainDestroyedHigherFloor(TestContext c) {
        runPhysicalFork(c, true, PostStepNegative.P38_NATIVE_UPPER_SUPPORT_LOST);
    }

    @GameTest(templateName = ARENA, batchId = "p38_native_04_upper_headroom_blocked",
            tickLimit = 740, required = true)
    public void p38n04NativeRecalculationCannotKeepHeadCollisionAtUpperGoal(TestContext c) {
        runPhysicalFork(c, true, PostStepNegative.P38_NATIVE_HEADROOM_BLOCKED);
    }

    @GameTest(templateName = ARENA, batchId = "p38_native_05_different_live_uuid",
            tickLimit = 740, required = true)
    public void p38n05NativeRecalculationCannotOwnDistinctRealPlayerAtSameLocation(TestContext c) {
        runPhysicalFork(c, true, PostStepNegative.P38_NATIVE_DIFFERENT_UUID);
    }

    @GameTest(templateName = ARENA, batchId = "p38_native_06_complete_route_preempts",
            tickLimit = 740, required = true)
    public void p38n06NativeRecalculatedSpurYieldToPhysicallyOpenedCompletePlayerStaircase(TestContext c) {
        runPhysicalFork(c, true, PostStepNegative.P38_NATIVE_COMPLETE_ROUTE);
    }

    @GameTest(templateName = ARENA, batchId = "p38_native_07_foreign_move_revision",
            tickLimit = 740, required = true)
    public void p38n07NewRealForeignMoveCommandRevisionNeverInheritsStaleSpur(TestContext c) {
        runPhysicalFork(c, true, PostStepNegative.P38_NATIVE_FOREIGN_COMMAND);
    }

    @BeforeBatch(batchId = P38_PERMISSION_BATCH)
    public void p38RememberWorldGriefingPermission(ServerWorld world) {
        p38PriorGriefingPermission = world.getGameRules().getBoolean(GameRules.DO_MOB_GRIEFING);
    }

    @AfterBatch(batchId = P38_PERMISSION_BATCH)
    public void p38RestoreWorldGriefingPermission(ServerWorld world) {
        if (p38PriorGriefingPermission != null) {
            world.getGameRules().get(GameRules.DO_MOB_GRIEFING)
                    .set(p38PriorGriefingPermission, world.getServer());
            p38PriorGriefingPermission = null;
        }
    }

    @GameTest(templateName = ARENA, batchId = P38_PERMISSION_BATCH,
            tickLimit = 740, required = true)
    public void p38n08PermissionRevocationPreservesSafeWalkButForbidsNewMutation(TestContext c) {
        runPhysicalFork(c, true, PostStepNegative.P38_NATIVE_PERMISSION_REVOKED);
    }

    @GameTest(templateName = ARENA, batchId = "p38_native_09_task_replaced_after_recalc",
            tickLimit = 740, required = true)
    public void p38n09RealPursuitTaskReleaseCannotKeepNativeSpurOwner(TestContext c) {
        runPhysicalFork(c, true, PostStepNegative.P38_NATIVE_TASK_REPLACED);
    }

    @GameTest(templateName = ARENA, batchId = "p38_native_10_global_probe_contention",
            tickLimit = 380, required = true)
    public void p38n10ManyNamedRealChasersMustRespectSharedServerProbeCeiling(TestContext c) {
        runP38RealGlobalProbeContention(c);
    }

    private static boolean isP38Native(PostStepNegative mode) {
        return mode.name().startsWith("P38_NATIVE_");
    }

    private static String p38CaseId(PostStepNegative mode) {
        return switch (mode) {
            case P38_NATIVE_Z_DRIFT -> "N38_01";
            case P38_NATIVE_DIAGONAL_DRIFT -> "N38_02";
            case P38_NATIVE_UPPER_SUPPORT_LOST -> "N38_03";
            case P38_NATIVE_HEADROOM_BLOCKED -> "N38_04";
            case P38_NATIVE_DIFFERENT_UUID -> "N38_05";
            case P38_NATIVE_COMPLETE_ROUTE -> "N38_06";
            case P38_NATIVE_FOREIGN_COMMAND -> "N38_07";
            case P38_NATIVE_PERMISSION_REVOKED -> "N38_08";
            case P38_NATIVE_TASK_REPLACED -> "N38_09";
            default -> throw new IllegalArgumentException("Not a new p38 native mode: " + mode);
        };
    }

    /**
     * Actual multi-actor server-tick contention, not a standalone budget
     * counter unit test. Fifty-six independent Named entities with production
     * traversal goals pursue ONE moving, physically supported Survival player.
     * The per-tick admitted navigation-probe deltas must stay inside the same
     * shared server budget, including ticks where some goals are denied.
     */
    private static void runP38RealGlobalProbeContention(TestContext c) {
        prepareArena(c);
        prepareOakCanopy(c);
        PlayerEntity target = c.createMockPlayer(GameMode.SURVIVAL);
        target.refreshPositionAndAngles(
                Vec3d.ofBottomCenter(c.getAbsolutePos(new BlockPos(14, 9, 7))), 0, 0);
        target.setInvulnerable(true);
        target.setOnGround(true); // Initial spawn only.
        List<NamedCrewCrossedEntity> actors = new ArrayList<>();
        List<Vec3d> origins = new ArrayList<>();
        List<Long> counts = new ArrayList<>();
        for (int x = 2; x <= 8; x++) {
            for (int z = 2; z <= 9; z++) {
                NamedCrewCrossedEntity named = c.spawnEntity(
                        ModEntities.NAMED_CREW_CROSSED, new BlockPos(x, 2, z));
                GameTestEntityAccess.restoreDefaultGoals(named);
                GameTestEntityAccess.clearTargetGoals(named);
                named.setPersistent();
                named.setOnGround(true); // Spawn initialization only.
                named.refreshBuildBlockBudget();
                named.setTarget(target);
                actors.add(named);
                origins.add(named.getPos());
                counts.add(named.getTraversalGoal().getFreshProbeCount());
            }
        }
        requireBasic(c, actors.size() == 56,
                "P38_NATIVE_BUDGET_INVALID: 56 independent real Named chasers not spawned");
        Vec3d originalTarget = target.getPos();
        final double[] playerTravel = {0.0D};
        final int[] totalAdmitted = {0}, largestTick = {0}, deniedFrames = {0};
        final int[] physicsMovingActors = {0};
        final boolean[] triggered = {false};
        c.runAtEveryTick(() -> {
            long tick = c.getTick();
            double localZ = c.getRelative(target.getPos()).z;
            double dz = localZ <= 5.7D ? 0.085D : localZ >= 8.2D ? -0.085D
                    : tick % 90L < 45L ? -0.085D : 0.085D;
            Vec3d beforePlayer = target.getPos();
            target.move(MovementType.SELF, new Vec3d(0.0D, -0.08D, dz));
            playerTravel[0] += target.getPos().distanceTo(beforePlayer);
            requireBasic(c, target.isAlive() && !target.isRemoved()
                            && target.isOnGround() && hasFootSupport(c, target)
                            && !insideSolid(c, target)
                            && target.getPos().distanceTo(beforePlayer) <= 0.20D,
                    "P38_NATIVE_BUDGET_INVALID: Survival target not physically moving"
                            + " with real leaf support");
            int admittedTick = 0;
            int moving = 0;
            for (int i = 0; i < actors.size(); i++) {
                NamedCrewCrossedEntity named = actors.get(i);
                requireBasic(c, named.isAlive() && !named.isRemoved()
                                && named.getTarget() == target
                                && named.isValidLiveTarget(target)
                                && !insideSolid(c, named),
                        "P38_NATIVE_BUDGET_INVALID: live Named entity or physical target lost"
                                + " index=" + i);
                long admitted = named.getTraversalGoal().getFreshProbeCount();
                long delta = admitted - counts.get(i);
                requireBasic(c, delta >= 0L && delta <= 32L,
                        "P38_NATIVE_BUDGET_RED: probe counter changed nonphysically"
                                + " index=" + i + " delta=" + delta);
                admittedTick += (int) delta;
                counts.set(i, admitted);
                if (named.getPos().distanceTo(origins.get(i)) >= 1.0D) moving++;
                long retryAt = (Long) field(named.getTraversalGoal(), "probeDeniedUntil");
                if (retryAt > c.getWorld().getTime()) deniedFrames[0]++;
            }
            requireBasic(c, admittedTick <= 32,
                    "P38_NATIVE_BUDGET_RED: actual Named navigation exceeded"
                            + " shared 32-probes-per-server-tick ceiling at tick="
                            + tick + " admitted=" + admittedTick);
            totalAdmitted[0] += admittedTick;
            largestTick[0] = Math.max(largestTick[0], admittedTick);
            physicsMovingActors[0] = Math.max(physicsMovingActors[0], moving);
            if (!triggered[0] && tick >= 20 && totalAdmitted[0] >= 25
                    && playerTravel[0] >= 1.0D && physicsMovingActors[0] >= 4) {
                triggered[0] = true;
                LOGGER.info("P38_NEW_TRIGGER case=N38_10 actualActors={} probes={}"
                                + " maxAdmittedServerTick={} playerSELFTravel={}"
                                + " physicallyMovingActors={} actualDeniedFrames={}",
                        actors.size(), totalAdmitted[0], largestTick[0],
                        playerTravel[0], physicsMovingActors[0], deniedFrames[0]);
            }
            if (tick >= 100L) {
                requireBasic(c, triggered[0] && playerTravel[0] >= 4.0D
                                && totalAdmitted[0] >= 40
                                && physicsMovingActors[0] >= 8
                                && largestTick[0] <= 32,
                        "P38_NATIVE_BUDGET_RED: real 56-Named resource contention"
                                + " never produced bounded forward navigation"
                                + " playerTravel=" + playerTravel[0]
                                + " probes=" + totalAdmitted[0] + " activeActors="
                                + physicsMovingActors[0] + " maxServerTick="
                                + largestTick[0] + " deniedFrames=" + deniedFrames[0]);
                LOGGER.info("P38_NEW_RESULT pass=true case=N38_10 actualActors={}"
                                + " totalRealPlannerProbes={} maxSingleServerTick={}"
                                + " playerSELFTravel={} movingNamedActors={}"
                                + " actualDeferredProbeFrames={}",
                        actors.size(), totalAdmitted[0], largestTick[0],
                        playerTravel[0], physicsMovingActors[0], deniedFrames[0]);
                for (NamedCrewCrossedEntity named : actors) named.discard();
                target.discard();
                c.complete();
            }
        });
    }

    private void runPhysicalFork(TestContext c, boolean requireHigherAscent) {
        runPhysicalFork(c, requireHigherAscent, PostStepNegative.NONE);
    }

    private void runPhysicalFork(TestContext c, boolean requireHigherAscent, PostStepNegative negative) {
        prepareArena(c);
        prepareOakCanopy(c);
        PlayerEntity player = c.createMockPlayer(GameMode.SURVIVAL);
        player.refreshPositionAndAngles(
                Vec3d.ofBottomCenter(c.getAbsolutePos(new BlockPos(14, 9, 7))), 0, 0);
        player.setInvulnerable(true);
        player.setOnGround(true); // Initial spawn only; all later movement uses real collision.
        // Optional distinct live identity begins at the SAME legal supported
        // initial spawn. Both are moved by collision-limited Entity.move until
        // the actual postcommit swap, never teleported during the chase.
        PlayerEntity replacement = negative == PostStepNegative.SAME_POSITION_NEW_PLAYER
                || negative == PostStepNegative.P38_NATIVE_DIFFERENT_UUID
                ? c.createMockPlayer(GameMode.SURVIVAL) : null;
        if (replacement != null) {
            replacement.refreshPositionAndAngles(
                    Vec3d.ofBottomCenter(c.getAbsolutePos(new BlockPos(14, 9, 7))), 0, 0);
            replacement.setInvulnerable(true);
            replacement.setOnGround(true); // Initial spawn only.
        }

        NamedCrewCrossedEntity named = c.spawnEntity(
                ModEntities.NAMED_CREW_CROSSED, new BlockPos(8, 2, 7));
        GameTestEntityAccess.restoreDefaultGoals(named);
        GameTestEntityAccess.clearTargetGoals(named);
        named.setPersistent();
        named.setOnGround(true); // Initial spawn only; never force the pursuit actor's pose.
        named.refreshBuildBlockBudget();
        // Test-only trace: expose actual mixed commit/retention and owner reissue events.
        named.addCommandTag("crossed_nomad.ground_pursuit_debug");
        named.setTarget(player);

        Evidence e = new Evidence();
        e.previousActor = named.getPos();
        e.previousPlayer = player.getPos();

        c.runAtEveryTick(() -> {
            long now = c.getTick();
            PlayerEntity expectedTarget = (negative == PostStepNegative.SAME_POSITION_NEW_PLAYER
                    || negative == PostStepNegative.P38_NATIVE_DIFFERENT_UUID)
                    && e.postStepNegativeAt >= 0 ? replacement : player;
            boolean releasedP38Task = negative == PostStepNegative.P38_NATIVE_TASK_REPLACED
                    && e.postStepNegativeAt >= 0;
            require(c, named.isAlive() && !named.isRemoved() && player.isAlive()
                            && !player.isRemoved()
                            && (releasedP38Task ? named.getTarget() == null
                                : expectedTarget != null && expectedTarget.isAlive()
                                        && !expectedTarget.isRemoved()
                                        && named.getTarget() == expectedTarget
                                        && named.isValidLiveTarget(expectedTarget)),
                    "TARGET_INVALID: same live Survival player lost", e, named);
            Vec3d actor = named.getPos();
            require(c, actor.distanceTo(e.previousActor) <= 1.15D
                            && !insideSolid(c, named) && !insideSolid(c, player),
                    "PHYSICS_INVALID: teleported or intersected a solid", e, named);
            checkRealSupport(c, named, e, named);
            require(c, c.getRelative(actor).y >= 1.8D,
                    "PHYSICS_INVALID: unsupported cliff fall", e, named);
            if (actor.distanceTo(player.getPos()) <= 6.0D) e.nearSix++;

            CrossedTraversalGoal goal = named.getTraversalGoal();
            Path installedPath = named.getNavigation().getCurrentPath();
            long installedRevision = named.getNavigation() instanceof CrossedNavigationRequest nav
                    ? nav.crossedNomad$getRequestRevision() : -1L;
            if (e.landed >= 0 && now > e.landed && e.priorInstalledPath != null
                    && installedPath == e.priorInstalledPath && installedPath != null
                    && !installedPath.isFinished() && !installedPath.reachesTarget()
                    && installedRevision != e.priorRequest
                    && field(goal, "ownedPath") == installedPath
                    && ((Long) field(goal, "ownedRequest")) == installedRevision) {
                e.redundantOwnedRevisionBumps++;
                LOGGER.info("OWNED_PARTIAL_CONTINUITY event=REDUNDANT_SAME_PATH_REVISION "
                        + "tick={} before={} after={} {}", now, e.priorRequest,
                        installedRevision, e.receipt(c, named));
            }
            if (e.landed >= 0 && now > e.landed && e.priorInstalledPath != null
                    && installedPath != null && installedPath != e.priorInstalledPath
                    && installedRevision != e.priorRequest
                    && !sameNodeTopology(e.priorInstalledPath, installedPath)
                    && field(goal, "ownedPath") == installedPath
                    && ((Long) field(goal, "ownedRequest")) == installedRevision) {
                e.changedTopologyCommands++;
            }
            e.priorInstalledPath = installedPath;
            e.priorRequest = installedRevision;
            if (e.selected < 0 && goal.getDebugSummary().startsWith("terrain PLACE_STEP/WINDUP")) {
                Object action = field(goal, "pendingAction");
                if (action != null) {
                    BlockPos source = actionPos(action, "sourcePos");
                    BlockPos support = actionPos(action, "blockPos");
                    BlockPos stand = actionPos(action, "standPos");
                    if (stand.equals(support.up()) && stand.getY() == source.getY() + 1
                            && player.getBlockY() >= stand.getY() + 3
                            && c.getWorld().getBlockState(support).isAir()) {
                        e.selected = now;
                        e.source = source.toImmutable();
                        e.support = support.toImmutable();
                        e.stand = stand.toImmutable();
                        e.budgetAtSelection = named.getBuildBlocksAvailable();
                        requireFixture(c, localBlock(c, stand).equals(EXPECTED_LANDED_LOCAL),
                                "natural PLACE_STEP chose a different local stand", e, named);
                        LOGGER.info("LOWER_FIRST_HIGHER event=REAL_STEP_WINDUP {}", e.receipt(c, named));
                    }
                }
            }
            if (e.selected < 0) {
                requireFixture(c, now < STEP_DISCOVERY_LIMIT,
                        "no real PLACE_STEP on the expected high-crown approach", e, named);
            } else if (e.placed < 0) {
                if (c.getWorld().getBlockState(e.support).isOf(Blocks.COBBLESTONE)) {
                    require(c, named.getBuildBlocksAvailable() == e.budgetAtSelection - 1,
                            "PHYSICS_INVALID: exact placement budget was not debited", e, named);
                    e.placed = now;
                    LOGGER.info("LOWER_FIRST_HIGHER event=REAL_COBBLESTONE_PLACED {}", e.receipt(c, named));
                } else {
                    requireFixture(c, now - e.selected < 100,
                            "selected exact step never placed its actual cobblestone", e, named);
                }
            }

            if (e.placed >= 0 && e.landed < 0) {
                e.startedBelow |= actor.y < e.stand.getY() - 0.55D;
                e.realAirborne |= !named.isOnGround() && actor.y > e.source.getY() + 0.2D;
                if (named.isOnGround() && named.getBlockPos().equals(e.stand)
                        && hasFootSupport(c, named)) {
                    require(c, e.startedBelow && e.realAirborne
                                    && c.getWorld().getBlockState(e.support).isOf(Blocks.COBBLESTONE),
                            "PHYSICS_INVALID: no real takeoff, landing or constructed support", e, named);
                    e.landed = now;
                    e.distanceAtLanding = actor.distanceTo(player.getPos());
                    // Never place the distant candidate terminal on the
                    // diagonally adjacent +1Y node (14,5,6): vanilla can
                    // legally step there DIRECTLY from S=(15,4,7), which
                    // makes the first actionable node HIGHER, not lower.
                    e.lowerTerminal = c.getAbsolutePos(new BlockPos(13, 5, 6));
                    e.upperEndpoint = c.getAbsolutePos(new BlockPos(16, 5, 8));
                    activatePhysicalFork(c, named, player, e);
                    verifyIndependentCompleteUpperRoute(c, named, e);
                    observeFreshLowerFirstHigher(c, named, player, e);
                    LOGGER.info("LOWER_FIRST_HIGHER event=REAL_LANDED_FORK_READY {}", e.receipt(c, named));
                } else {
                    requireFixture(c, now - e.placed < 90,
                            "real built step was never physically landed", e, named);
                }
            }

            if (e.landed >= 0 && now > e.landed) {
                // A real supported, slowly reversing canopy runner creates ordinary
                // target drift. It never changes identity, teleports or forces grounding.
                double localZ = c.getRelative(player.getPos()).z;
                double dz = now - e.landed <= 16 && localZ > 5.7D ? -0.08D : 0.08D;
                if (localZ >= 8.0D) dz = -0.08D;
                boolean diagonalMoving = (negative == PostStepNegative.SAME_PLAYER_DIAGONAL_DRIFT
                        || negative == PostStepNegative.P38_NATIVE_DIAGONAL_DRIFT)
                        && e.postStepNegativeAt >= 0 && e.diagonalCrossedAt < 0;
                boolean lateralMoving = negative == PostStepNegative.P38_NATIVE_Z_DRIFT
                        && e.postStepNegativeAt >= 0 && e.p38RealDriftAt < 0;
                if (diagonalMoving || lateralMoving) {
                    // REAL collision-resolved diagonal player movement on existing
                    // y=8 oak leaves. Neither the mob nor its navigation is moved.
                    Vec3d destination = Vec3d.ofBottomCenter(
                            c.getAbsolutePos(new BlockPos(lateralMoving ? 14 : 15, 9, 6)));
                    Vec3d toward = destination.subtract(player.getPos());
                    double horizontal = Math.hypot(toward.x, toward.z);
                    double step = Math.min(0.25D, horizontal);
                    player.move(MovementType.SELF, new Vec3d(
                            horizontal > 0.001D ? toward.x / horizontal * step : 0.0D,
                            -0.08D,
                            horizontal > 0.001D ? toward.z / horizontal * step : 0.0D));
                } else {
                    player.move(MovementType.SELF, new Vec3d(0.0D, -0.08D, dz));
                }
                if (replacement != null && e.postStepNegativeAt < 0) {
                    replacement.move(MovementType.SELF, new Vec3d(0.0D, -0.08D, dz));
                    requireFixture(c, replacement.getBlockPos().equals(player.getBlockPos())
                                    && hasFootSupport(c, replacement) && !insideSolid(c, replacement),
                            "distinct replacement player did not physically share the original support",
                            e, named);
                }
                require(c, player.getPos().distanceTo(e.previousPlayer)
                                <= (diagonalMoving || lateralMoving ? 0.28D : 0.20D)
                                && hasFootSupport(c, player) && !insideSolid(c, player),
                        "PHYSICS_INVALID: runner left supported collision-limited crown", e, named);

                if (now <= e.landed + DUAL_PATH_WITNESS_WINDOW
                        && e.witnessed < 0 && (now - e.landed) % 2L == 0L) {
                    observeFreshLowerFirstHigher(c, named, player, e);
                }
                observeOwnedLowerFirstHigher(c, named, e);
                if (negative != PostStepNegative.NONE
                        && negative != PostStepNegative.SAME_PLAYER_DIAGONAL_DRIFT
                        && observePostStepNegative(
                        c, named, player, replacement, goal, e, negative, now)) {
                    return;
                }
                if (!requireHigherAscent && now >= e.landed + 14
                        && now <= e.landed + PHYSICAL_ASCENT_WINDOW
                        && (now - e.landed) % 2 == 0) {
                    Path fresh = CrossedNaturalPathProbe.findFreshPathTo(named, player, 1);
                    Path live = named.getNavigation().getCurrentPath();
                    if (live != null && fresh != null && !live.reachesTarget()
                            && !fresh.reachesTarget() && !live.isFinished()
                            && sameNodeTopology(live, fresh)
                            && field(goal, "ownedPath") == live
                            && named.getNavigation() instanceof CrossedNavigationRequest nav
                            && ((Long) field(goal, "ownedRequest"))
                                    == nav.crossedNomad$getRequestRevision()) {
                        e.equivalentLiveFreshWitnesses++;
                    }
                }
                e.postLandingTravel += Math.hypot(actor.x - e.previousActor.x,
                        actor.z - e.previousActor.z);
                e.lowestY = Math.min(e.lowestY, actor.y);
                if (named.isOnGround() && hasFootSupport(c, named)) {
                    e.bestGroundedDistance = Math.min(e.bestGroundedDistance,
                            actor.distanceTo(player.getPos()));
                    e.highestGroundedY = Math.max(e.highestGroundedY, actor.y);
                    e.physicallyDescended |= actor.y <= e.stand.getY() - 0.75D;
                    e.physicallyReachedHigher |= actor.y >= e.stand.getY() + 0.92D;
                }
                if (negative == PostStepNegative.SAME_PLAYER_DIAGONAL_DRIFT
                        && observeRealDiagonalSpurContinuity(c, named, player, goal, e, now)) {
                    return;
                }
                require(c, actor.y >= e.stand.getY() - 1.18D,
                        "PHYSICS_INVALID: real one-step detour became a deeper fall", e, named);
                if (now == e.landed + DUAL_PATH_WITNESS_WINDOW) {
                    requireFixture(c, e.witnessed >= 0 && e.independentCompleteUpward,
                            "no simultaneous real incomplete first-down/higher-terminal"
                                    + " route and complete +1Y upper route", e, named);
                }
                if (now >= e.landed + PHYSICAL_ASCENT_WINDOW
                        && negative != PostStepNegative.COMPLETE_PLAYER_ROUTE_OPENED) {
                    if (negative != PostStepNegative.NONE
                            && negative != PostStepNegative.SAME_PLAYER_DIAGONAL_DRIFT) {
                        requireFixture(c, false, "required real active upper-spur negative was not triggered",
                                e, named);
                    }
                    requireFixture(c, e.witnessed >= 0 && e.independentCompleteUpward,
                            "dual-route precondition never occurred", e, named);
                    if (requireHigherAscent) {
                        require(c, e.physicallyReachedHigher && e.postLandingTravel >= 0.5D
                                        && e.distanceAtLanding - e.bestGroundedDistance >= 0.25D,
                                "RED_FIRST_WRONG_TRANSITION: fresh step's height not recovered"
                                        + " through a supported +1Y route within the bounded chase", e, named);
                        LOGGER.info("LOWER_FIRST_HIGHER_RESULT pass=true {}", e.receipt(c, named));
                    } else {
                        requireFixture(c, e.equivalentLiveFreshWitnesses >= 1,
                                "no independent same-topology fresh/live physical route witness", e, named);
                        requireFixture(c, e.changedTopologyCommands >= 2,
                                "changed real route topology must still receive fresh owned commands", e, named);
                        require(c, e.redundantOwnedRevisionBumps == 0,
                                "RED_DUPLICATE_COMMAND: identical still-owned live path"
                                        + " had its request revision incremented", e, named);
                        LOGGER.info("OWNED_PARTIAL_CONTINUITY_RESULT pass=true {}", e.receipt(c, named));
                    }
                    named.discard();
                    player.discard();
                    c.complete();
                    return;
                }
            }
            if (now % 10L == 0L) {
                LOGGER.info("LOWER_FIRST_HIGHER_TRACE {} actor={} player={}",
                        e.receipt(c, named), c.getRelative(actor), c.getRelative(player.getPos()));
            }
            e.previousActor = actor;
            e.previousPlayer = player.getPos();
        });
    }

    /**
     * The changed objective must not retire a still-safe, exactly owned short
     * upward spur just because the SAME Survival player crossed one X and one Z
     * block boundary. This fixture does not rebind any Path or pose.
     */
    private static boolean observeRealDiagonalSpurContinuity(TestContext c,
            NamedCrewCrossedEntity named, PlayerEntity player, CrossedTraversalGoal goal,
            Evidence e, long now) {
        if (e.postStepNegativeAt < 0L) {
            BlockPos upper = (BlockPos) field(goal, "postStepSpurStand");
            Path live = named.getNavigation().getCurrentPath();
            if (upper == null || live == null || live.isFinished() || !live.reachesTarget()
                    || live.getEnd() == null || !live.getEnd().getBlockPos().equals(upper)
                    || field(goal, "ownedPath") != live
                    || !(named.getNavigation() instanceof CrossedNavigationRequest nav)
                    || ((Long) field(goal, "ownedRequest")) != nav.crossedNomad$getRequestRevision()) {
                requireFixture(c, now - e.landed < 10L,
                        "no real exact Goal-owned upward spur before diagonal runner drift", e, named);
                return false;
            }
            requireFixture(c, upper.getY() == e.stand.getY() + 1
                            && CrossedNavigationHelper.isEntireTerrainSafePath(
                                    named, live, named.getMaximumPlannedDrop())
                            && hasFootSupport(c, player) && !insideSolid(c, player)
                            && named.getBuildBlocksAvailable() == e.budgetAtSelection - 1,
                    "active upward spur or original physics not genuine", e, named);
            e.postStepNegativeAt = now;
            e.postStepNegativePriorPath = live;
            e.postStepNegativePriorRevision = nav.crossedNomad$getRequestRevision();
            e.postStepNegativeUpper = upper.toImmutable();
            e.diagonalInitialPlayerBlock = player.getBlockPos().toImmutable();
            LOGGER.info("POST_STEP_DIAGONAL event=ARMED tick={} player={} oldPath={} request={} {}",
                    now, e.diagonalInitialPlayerBlock, System.identityHashCode(live),
                    e.postStepNegativePriorRevision, e.receipt(c, named));
            return false;
        }
        if (e.diagonalCrossedAt < 0L) {
            BlockPos local = localBlock(c, player.getBlockPos());
            if (local.equals(new BlockPos(15, 9, 6))) {
                BlockPos before = e.diagonalInitialPlayerBlock;
                BlockPos after = player.getBlockPos();
                requireFixture(c, after.getY() == before.getY()
                                && Math.abs(after.getX() - before.getX()) == 1
                                && Math.abs(after.getZ() - before.getZ()) == 1
                                && before.getSquaredDistance(after) == 2.0D
                                && hasFootSupport(c, player) && !insideSolid(c, player),
                        "physical diagonal player drift did not cross exactly two block axes",
                        e, named);
                Path live = named.getNavigation().getCurrentPath();
                requireFixture(c, live == e.postStepNegativePriorPath && !live.isFinished()
                                && e.postStepNegativeUpper.equals(field(goal, "postStepSpurStand"))
                                && named.getNavigation() instanceof CrossedNavigationRequest nav
                                && nav.crossedNomad$getRequestRevision()
                                        == e.postStepNegativePriorRevision
                                && CrossedNavigationHelper.isEntireTerrainSafePath(
                                        named, live, named.getMaximumPlannedDrop()),
                        "original safe upward spur ended before real diagonal block crossing",
                        e, named);
                Path competitor = CrossedNaturalPathProbe.findFreshPathTo(named, player, 1);
                requireFixture(c, competitor == null || !competitor.reachesTarget(),
                        "new complete player route would legitimately preempt the spur",
                        e, named);
                e.diagonalCrossedAt = now;
                LOGGER.info("POST_STEP_DIAGONAL event=CROSSED tick={} from={} to={} request={} {}",
                        now, before, after, e.postStepNegativePriorRevision, e.receipt(c, named));
            } else {
                requireFixture(c, now - e.postStepNegativeAt <= 7L,
                        "real supported player never reached the diagonal adjacent block",
                        e, named);
            }
            return false;
        }
        if (now > e.diagonalCrossedAt && now <= e.diagonalCrossedAt + 2L) {
            Path live = named.getNavigation().getCurrentPath();
            boolean exactOwned = live == e.postStepNegativePriorPath && live != null
                    && !live.isFinished() && field(goal, "ownedPath") == live
                    && e.postStepNegativeUpper.equals(field(goal, "postStepSpurStand"))
                    && named.getNavigation() instanceof CrossedNavigationRequest nav
                    && nav.crossedNomad$getRequestRevision()
                            == e.postStepNegativePriorRevision
                    && ((Long) field(goal, "ownedRequest")) == e.postStepNegativePriorRevision;
            require(c, exactOwned
                            && CrossedNavigationHelper.isEntireTerrainSafePath(
                                    named, live, named.getMaximumPlannedDrop()),
                    "RED_DIAGONAL_SPUR_STOP: unchanged, supported Goal-owned upward route"
                            + " was canceled by same-player diagonal target drift",
                    e, named);
            e.diagonalExactOwnerRetained = true;
            LOGGER.info("POST_STEP_DIAGONAL event=RETAINED tick={} request={} {}",
                    now, e.postStepNegativePriorRevision, e.receipt(c, named));
        }
        if (e.diagonalExactOwnerRetained && e.physicallyReachedHigher
                && e.postLandingTravel >= 0.5D
                && e.distanceAtLanding - e.bestGroundedDistance >= 0.25D) {
            LOGGER.info("POST_STEP_DIAGONAL_RESULT pass=true tick={} request={} travel={}"
                            + " closing={} {}",
                    now, e.postStepNegativePriorRevision, e.postLandingTravel,
                    e.distanceAtLanding - e.bestGroundedDistance, e.receipt(c, named));
            named.discard();
            player.discard();
            c.complete();
            return true;
        }
        requireFixture(c, now - e.landed <= PHYSICAL_ASCENT_WINDOW,
                "real higher support not physically reached after safe diagonal retention",
                e, named);
        return false;
    }

    /** Both negatives start only after the Goal actually owns a safe installed upward path. */
    private static boolean observePostStepNegative(TestContext c, NamedCrewCrossedEntity named,
            PlayerEntity original, PlayerEntity replacement, CrossedTraversalGoal goal,
            Evidence e, PostStepNegative negative, long now) {
        if (e.postStepNegativeAt < 0) {
            BlockPos upper = (BlockPos) field(goal, "postStepSpurStand");
            Path live = named.getNavigation().getCurrentPath();
            if (upper == null || live == null || live.isFinished() || !live.reachesTarget()
                    || live.getEnd() == null || !live.getEnd().getBlockPos().equals(upper)
                    || field(goal, "ownedPath") != live
                    || !(named.getNavigation() instanceof CrossedNavigationRequest nav)
                    || ((Long) field(goal, "ownedRequest")) != nav.crossedNomad$getRequestRevision()) {
                requireFixture(c, now - e.landed < 10,
                        "the Goal never issued the real owned +1Y route before the negative", e, named);
                return false;
            }
            requireFixture(c, upper.getY() == e.stand.getY() + 1
                            && CrossedNavigationHelper.isEntireTerrainSafePath(
                                    named, live, named.getMaximumPlannedDrop()),
                    "precondition: owned upward path must be genuine, complete and collision-safe",
                    e, named);
            e.postStepNegativePriorPath = live;
            e.postStepNegativePriorRevision = nav.crossedNomad$getRequestRevision();
            e.postStepNegativeUpper = upper.toImmutable();
            if (negative == PostStepNegative.UPPER_SUPPORT_REMOVED) {
                BlockPos floor = upper.down();
                requireFixture(c, !floor.equals(e.support)
                                && c.getWorld().getBlockState(floor).isOf(Blocks.STONE),
                        "precondition: new upper stand has a separate actual stone support",
                        e, named);
                c.setBlockState(localBlock(c, floor), Blocks.AIR);
                requireFixture(c, !CrossedNavigationHelper.isValidGroundPos(c.getWorld(), upper),
                        "physical removal did not invalidate the upper stand", e, named);
            } else if (negative == PostStepNegative.NATIVE_RECALC_ORIGINAL_SUPPORT_REMOVED
                    || negative == PostStepNegative.NATIVE_RECALC_SAFE_CONTINUITY
                    || isP38Native(negative)) {
                requireFixture(c, named.isOnGround() && named.getBlockPos().equals(e.stand)
                                && c.getWorld().getBlockState(e.support).isOf(Blocks.COBBLESTONE)
                                && c.getWorld().getBlockState(e.support.down()).isOf(Blocks.BEDROCK)
                                && !named.getBoundingBox().intersects(new Box(e.support)),
                        "real Goal-owned upper route did not begin grounded on actual built cobble",
                        e, named);
                // No synthetic Path, accessor assignment, reflected request or
                // synthetic grounded state: ask vanilla to recalculate the
                // currently commanded upper route in the SAME real world.
                named.getNavigation().recalculatePath();
                Path recalculated = named.getNavigation().getCurrentPath();
                long newRevision = nav.crossedNomad$getRequestRevision();
                requireFixture(c, recalculated != null && recalculated != live
                                && !recalculated.isFinished() && recalculated.reachesTarget()
                                && recalculated.getEnd() != null
                                && upper.equals(recalculated.getEnd().getBlockPos())
                                && upper.equals(recalculated.getTarget())
                                && newRevision == e.postStepNegativePriorRevision
                                && CrossedNavigationHelper.isEntireTerrainSafePath(
                                        named, recalculated, named.getMaximumPlannedDrop()),
                        "native recalculatePath did not replace the true safe upper path"
                                + " while preserving exact command revision",
                        e, named);
                e.nativeRecalculatedPath = recalculated;
                e.nativeRecalculatedAt = now;
                LOGGER.info("POST_STEP_NATIVE_RECALC event=RECALCULATED tick={} request={}"
                                + " oldPath={} newPath={} upper={} {}",
                        now, newRevision, System.identityHashCode(live),
                        System.identityHashCode(recalculated), upper, e.receipt(c, named));
                Path competitor = CrossedNaturalPathProbe.findFreshPathTo(named, original, 1);
                requireFixture(c, competitor == null || !competitor.reachesTarget(),
                        "new complete player route would legitimately supersede native safe spur",
                        e, named);
                if (isP38Native(negative)) {
                    e.p38InitialPlayerBlock = original.getBlockPos().toImmutable();
                    switch (negative) {
                        case P38_NATIVE_UPPER_SUPPORT_LOST -> {
                            requireFixture(c, c.getWorld().getBlockState(upper.down())
                                            .isOf(Blocks.STONE)
                                            && !named.getBoundingBox().intersects(
                                                    new Box(upper.down())),
                                    "independent upper stone floor must exist outside body",
                                    e, named);
                            c.setBlockState(localBlock(c, upper.down()), Blocks.AIR);
                            requireFixture(c,
                                    !CrossedNavigationHelper.isValidGroundPos(c.getWorld(), upper),
                                    "destroyed actual upper support remained navigable", e, named);
                        }
                        case P38_NATIVE_HEADROOM_BLOCKED -> {
                            BlockPos head = upper.up();
                            requireFixture(c, c.getWorld().getBlockState(head).isAir()
                                            && !named.getBoundingBox().intersects(new Box(head))
                                            && !original.getBoundingBox().intersects(new Box(head)),
                                    "upper headroom obstruction would overlap actual entity", e, named);
                            c.setBlockState(localBlock(c, head), Blocks.BEDROCK);
                            requireFixture(c, c.getWorld().getBlockState(head).isOf(Blocks.BEDROCK)
                                            && !CrossedNavigationHelper.isValidGroundPos(
                                                    c.getWorld(), upper),
                                    "actual solid overhead collision failed to block upper stand",
                                    e, named);
                        }
                        case P38_NATIVE_DIFFERENT_UUID -> {
                            requireFixture(c, replacement != null && replacement != original
                                            && !replacement.getUuid().equals(original.getUuid())
                                            && replacement.getBlockPos().equals(original.getBlockPos())
                                            && named.isValidLiveTarget(replacement),
                                    "distinct real Survival player must occupy supported same block",
                                    e, named);
                            named.setTarget(replacement);
                        }
                        case P38_NATIVE_COMPLETE_ROUTE -> {
                            openPhysicallySupportedCompletePlayerRoute(c, named, original, e);
                        }
                        case P38_NATIVE_FOREIGN_COMMAND -> {
                            Path independent = CrossedNaturalPathProbe.findFreshPathTo(
                                    named, upper, 0);
                            requireFixture(c, independent != null && independent.reachesTarget()
                                            && !independent.isFinished()
                                            && independent.getEnd() != null
                                            && upper.equals(independent.getEnd().getBlockPos())
                                            && CrossedNavigationHelper.isEntireTerrainSafePath(
                                                    named, independent, named.getMaximumPlannedDrop()),
                                    "foreign command must be independently real vanilla safe route",
                                    e, named);
                            requireFixture(c,
                                    named.getNavigation().startMovingAlong(independent, 1.16D),
                                    "test adversary did not actually issue distinct MOVE command",
                                    e, named);
                            e.p38ForeignPath = named.getNavigation().getCurrentPath();
                            e.p38ForeignRequest = nav.crossedNomad$getRequestRevision();
                            requireFixture(c, e.p38ForeignRequest
                                            > e.postStepNegativePriorRevision
                                            && e.p38ForeignPath != null
                                            && upper.equals(e.p38ForeignPath.getTarget()),
                                    "foreign legitimate startMovingAlong did not advance command revision",
                                    e, named);
                        }
                        case P38_NATIVE_PERMISSION_REVOKED -> {
                            requireFixture(c, c.getWorld().getGameRules().getBoolean(
                                            GameRules.DO_MOB_GRIEFING),
                                    "real mob-griefing permission must start allowed", e, named);
                            c.getWorld().getGameRules().get(GameRules.DO_MOB_GRIEFING)
                                    .set(false, c.getWorld().getServer());
                            requireFixture(c, !c.getWorld().getGameRules().getBoolean(
                                            GameRules.DO_MOB_GRIEFING),
                                    "world gamerule was not genuinely revoked", e, named);
                        }
                        case P38_NATIVE_TASK_REPLACED -> named.setTarget(null);
                        default -> {
                            requireFixture(c, c.getWorld().getBlockState(e.support)
                                            .isOf(Blocks.COBBLESTONE)
                                            && original.getBlockPos().equals(e.p38InitialPlayerBlock),
                                    "new safe drift must begin with exact original live target",
                                    e, named);
                        }
                    }
                    e.p38Triggered = true;
                    LOGGER.info("P38_NEW_TRIGGER case={} nativeRecalc=true oldPath={} newPath={}"
                                    + " originalRequest={} nowRequest={} actorGround={} upper={}"
                                    + " actualCobble={} worldPermission={} {}",
                            p38CaseId(negative), System.identityHashCode(live),
                            System.identityHashCode(recalculated), e.postStepNegativePriorRevision,
                            nav.crossedNomad$getRequestRevision(), named.isOnGround(), upper,
                            c.getWorld().getBlockState(e.support).isOf(Blocks.COBBLESTONE),
                            c.getWorld().getGameRules().getBoolean(GameRules.DO_MOB_GRIEFING),
                            e.receipt(c, named));
                }
                if (negative == PostStepNegative.NATIVE_RECALC_ORIGINAL_SUPPORT_REMOVED) {
                    c.setBlockState(localBlock(c, e.support), Blocks.AIR);
                    requireFixture(c, c.getWorld().getBlockState(e.support).isAir()
                                    && c.getWorld().getBlockState(e.support.down()).isOf(Blocks.BEDROCK)
                                    && !CrossedNavigationHelper.isValidGroundPos(c.getWorld(), e.stand),
                            "actual built original cobble support did not become unsafe after native recalc",
                            e, named);
                }
            } else if (negative == PostStepNegative.ORIGINAL_SUPPORT_REMOVED) {
                requireFixture(c, named.isOnGround() && named.getBlockPos().equals(e.stand)
                                && c.getWorld().getBlockState(e.support).isOf(Blocks.COBBLESTONE)
                                && c.getWorld().getBlockState(e.support.down()).isOf(Blocks.BEDROCK)
                                && !named.getBoundingBox().intersects(new Box(e.support)),
                        "precondition: still grounded on actual just-built cobble with one safe lower floor",
                        e, named);
                c.setBlockState(localBlock(c, e.support), Blocks.AIR);
                requireFixture(c, !CrossedNavigationHelper.isValidGroundPos(c.getWorld(), e.stand),
                        "original construction support removal did not invalidate occupied stand",
                        e, named);
            } else if (negative == PostStepNegative.SAME_POSITION_NEW_PLAYER) {
                requireFixture(c, replacement != null && replacement != original
                                && !replacement.getUuid().equals(original.getUuid())
                                && replacement.getBlockPos().equals(original.getBlockPos())
                                && named.isValidLiveTarget(replacement),
                        "replacement is not an independent live same-position Survival player",
                        e, named);
                named.setTarget(replacement);
            } else {
                openPhysicallySupportedCompletePlayerRoute(c, named, original, e);
            }
            e.postStepNegativeAt = now;
            LOGGER.info("POST_STEP_SAFETY_NEGATIVE_TRIGGER kind={} tick={} oldRequest={} upper={} {}",
                    negative, now, e.postStepNegativePriorRevision, upper, e.receipt(c, named));
            return false;
        }
        if (negative == PostStepNegative.COMPLETE_PLAYER_ROUTE_OPENED
                || negative == PostStepNegative.P38_NATIVE_COMPLETE_ROUTE) {
            Path live = named.getNavigation().getCurrentPath();
            boolean ownedComplete = live != null && !live.isFinished() && live.reachesTarget()
                    && live.getEnd() != null && live != e.postStepNegativePriorPath
                    // A native same-command recalculation of the original
                    // short upward spur is NOT a newly complete player route.
                    && (negative != PostStepNegative.P38_NATIVE_COMPLETE_ROUTE
                            || live != e.nativeRecalculatedPath
                                    && !e.postStepNegativeUpper.equals(live.getTarget())
                                    && live.getEnd().getBlockPos()
                                            .getSquaredDistance(original.getBlockPos()) <= 4.0D)
                    && field(goal, "ownedPath") == live
                    && named.getNavigation() instanceof CrossedNavigationRequest nav
                    && ((Long) field(goal, "ownedRequest"))
                            == nav.crossedNomad$getRequestRevision()
                    && CrossedNavigationHelper.isEntireTerrainSafePath(
                            named, live, named.getMaximumPlannedDrop());
            if (e.postStepCompleteAdoptedAt < 0 && ownedComplete) {
                require(c, field(goal, "postStepSpurStand") == null
                                && named.getTarget() == original,
                        "POST_STEP_PREEMPT_RED: new complete player route inherited stale spur",
                        e, named);
                e.postStepCompleteAdoptedAt = now;
                e.postStepCompleteDistanceAtAdoption =
                        named.getPos().distanceTo(original.getPos());
                e.postStepCompleteActorAtAdoption = named.getPos();
                e.postStepCompleteBestGap = e.postStepCompleteDistanceAtAdoption;
                LOGGER.info("POST_STEP_COMPLETE_PREEMPT event=ADOPTED tick={} end={} request={} {}",
                        now, live.getEnd().getBlockPos(),
                        ((CrossedNavigationRequest) named.getNavigation())
                                .crossedNomad$getRequestRevision(), e.receipt(c, named));
            }
            if (e.postStepCompleteAdoptedAt >= 0) {
                // The independently complete 14-node stair route initially
                // travels away from the player to gain height. A three-tick
                // Euclidean-closing assertion falsely rejected an advancing
                // safe route. Require the route to remain owned for multiple
                // ticks, show genuine locomotion, then close within a finite
                // physical window, without relaxing the ownership assertion.
                double motion = named.getPos().distanceTo(e.postStepCompleteActorAtAdoption);
                e.postStepCompletePhysicallyAdvanced |= motion >= 0.40D;
                if (named.isOnGround() && hasFootSupport(c, named)) {
                    e.postStepCompleteBestGap = Math.min(e.postStepCompleteBestGap,
                            named.getPos().distanceTo(original.getPos()));
                }
                if (now >= e.postStepCompleteAdoptedAt + 3L) {
                    require(c, (ownedComplete || named.getPos().distanceTo(original.getPos()) <= 2.7D)
                                    && field(goal, "postStepSpurStand") == null
                                    && named.getTarget() == original
                                    && e.postStepCompletePhysicallyAdvanced
                                    && !insideSolid(c, named),
                            "POST_STEP_PREEMPT_RED: certified player route stopped before physical advance",
                            e, named);
                }
                if (now >= e.postStepCompleteAdoptedAt + 3L
                        && e.postStepCompletePhysicallyAdvanced
                        && e.postStepCompleteBestGap
                                < e.postStepCompleteDistanceAtAdoption - 0.20D) {
                    if (negative == PostStepNegative.P38_NATIVE_COMPLETE_ROUTE) {
                        require(c, e.p38Triggered && e.nativeRecalculatedPath != null
                                        && e.nativeRecalculatedPath != e.postStepNegativePriorPath,
                                "P38_NATIVE_RED: no prior actual native same-revision replacement",
                                e, named);
                        LOGGER.info("P38_NEW_RESULT pass=true case={} newCompletePath={}"
                                        + " originalRequest={} realMotion={} closing={} {}",
                                p38CaseId(negative), System.identityHashCode(live),
                                e.postStepNegativePriorRevision, motion,
                                e.postStepCompleteDistanceAtAdoption - e.postStepCompleteBestGap,
                                e.receipt(c, named));
                    }
                    LOGGER.info("POST_STEP_COMPLETE_PREEMPT_RESULT pass=true tick={} closing={} travel={} {}",
                            now, e.postStepCompleteDistanceAtAdoption - e.postStepCompleteBestGap,
                            motion, e.receipt(c, named));
                    named.discard();
                    original.discard();
                    c.complete();
                    return true;
                }
                requireFixture(c, now - e.postStepCompleteAdoptedAt < 44L,
                        "complete route did not produce supported player-closing before its deadline",
                        e, named);
            }
            requireFixture(c, now - e.postStepNegativeAt < 34,
                    "fresh real complete player route was not adopted/retained promptly", e, named);
            return false;
        }
        if (negative == PostStepNegative.NATIVE_RECALC_SAFE_CONTINUITY
                || negative == PostStepNegative.P38_NATIVE_Z_DRIFT
                || negative == PostStepNegative.P38_NATIVE_DIAGONAL_DRIFT) {
            Path current = named.getNavigation().getCurrentPath();
            long revision = ((CrossedNavigationRequest) named.getNavigation())
                    .crossedNomad$getRequestRevision();
            boolean p38Drift = negative == PostStepNegative.P38_NATIVE_Z_DRIFT
                    || negative == PostStepNegative.P38_NATIVE_DIAGONAL_DRIFT;
            if (p38Drift && e.p38RealDriftAt < 0) {
                BlockPos targetBlock = original.getBlockPos();
                if (targetBlock.getY() == e.p38InitialPlayerBlock.getY()
                        && targetBlock.getX() ==
                                e.p38InitialPlayerBlock.getX()
                                + (negative == PostStepNegative.P38_NATIVE_DIAGONAL_DRIFT ? 1 : 0)
                        && targetBlock.getZ() == e.p38InitialPlayerBlock.getZ() - 1
                        && original.isOnGround() && hasFootSupport(c, original)) {
                    e.p38RealDriftAt = now;
                    LOGGER.info("P38_NATIVE_REAL_PLAYER_DRIFT case={} tick={}"
                                    + " fromBlock={} toBlock={} movement=SELF",
                            p38CaseId(negative), now, e.p38InitialPlayerBlock, targetBlock);
                }
            }
            if (now <= e.nativeRecalculatedAt + 2L
                    || (!e.physicallyReachedHigher && current != null && !current.isFinished())) {
                require(c, current == e.nativeRecalculatedPath && current != null
                                && !current.isFinished() && current.reachesTarget()
                                && e.postStepNegativeUpper.equals(field(goal, "postStepSpurStand"))
                                && field(goal, "postStepSpurOwnedPath") == current
                                && field(goal, "ownedPath") == current
                                && revision == e.postStepNegativePriorRevision
                                && ((Long) field(goal, "ownedRequest"))
                                        == e.postStepNegativePriorRevision
                                && CrossedNavigationHelper.isEntireTerrainSafePath(
                                        named, current, named.getMaximumPlannedDrop())
                                && c.getWorld().getBlockState(e.support).isOf(Blocks.COBBLESTONE),
                        "RED_NATIVE_SAFE_RECALC_LOST_OWNER: supported same-request native"
                                + " replacement was wrongly retired or reissued",
                        e, named);
            }
            if (e.physicallyReachedHigher && e.postLandingTravel >= 0.5D
                    && e.distanceAtLanding - e.bestGroundedDistance >= 0.25D) {
                if (p38Drift) {
                    require(c, e.p38Triggered && e.p38RealDriftAt > e.nativeRecalculatedAt
                                    && e.p38RealDriftAt <= now
                                    && c.getWorld().getBlockState(e.support).isOf(Blocks.COBBLESTONE),
                            "P38_NATIVE_RED: real supported one-block target drift did not occur"
                                    + " before retained upward grounded landing", e, named);
                    LOGGER.info("P38_NEW_RESULT pass=true case={} tick={} request={}"
                                    + " originalPlayerBlock={} currentPlayerBlock={}"
                                    + " driftAt={} upperGrounded={} travel={} closing={} {}",
                            p38CaseId(negative), now, revision, e.p38InitialPlayerBlock,
                            original.getBlockPos(), e.p38RealDriftAt,
                            e.physicallyReachedHigher, e.postLandingTravel,
                            e.distanceAtLanding - e.bestGroundedDistance, e.receipt(c, named));
                }
                LOGGER.info("POST_STEP_NATIVE_RECALC_SAFE_RESULT pass=true tick={} request={}"
                                + " travel={} closing={} {}",
                        now, e.postStepNegativePriorRevision, e.postLandingTravel,
                        e.distanceAtLanding - e.bestGroundedDistance, e.receipt(c, named));
                named.discard();
                original.discard();
                c.complete();
                return true;
            }
            requireFixture(c, now - e.postStepNegativeAt <= PHYSICAL_ASCENT_WINDOW,
                    "no genuine physically supported height gain after native safe recalculation",
                    e, named);
            return false;
        }
        if (negative == PostStepNegative.P38_NATIVE_UPPER_SUPPORT_LOST
                || negative == PostStepNegative.P38_NATIVE_HEADROOM_BLOCKED) {
            Path current = named.getNavigation().getCurrentPath();
            long revision = ((CrossedNavigationRequest) named.getNavigation())
                    .crossedNomad$getRequestRevision();
            if (now == e.nativeRecalculatedAt + 1L) {
                require(c, !(current == e.nativeRecalculatedPath
                                    && revision == e.postStepNegativePriorRevision)
                                && field(goal, "postStepSpurStand") == null
                                && named.getBuildBlocksAvailable() == e.budgetAtSelection - 1
                                && !insideSolid(c, named),
                        "P38_NATIVE_UNSAFE_RECALC_RED: genuinely invalid upper"
                                + " stand still follows prior same-issued MOVE",
                        e, named);
            }
            if (now < e.postStepNegativeAt + 4L) return false;
            BlockPos unsafe = negative == PostStepNegative.P38_NATIVE_UPPER_SUPPORT_LOST
                    ? e.postStepNegativeUpper.down() : e.postStepNegativeUpper.up();
            require(c, e.p38Triggered && field(goal, "postStepSpurStand") == null
                            && (negative == PostStepNegative.P38_NATIVE_UPPER_SUPPORT_LOST
                                    ? c.getWorld().getBlockState(unsafe).isAir()
                                    : c.getWorld().getBlockState(unsafe).isOf(Blocks.BEDROCK))
                            && named.getBuildBlocksAvailable() == e.budgetAtSelection - 1
                            && !insideSolid(c, named),
                    "P38_NATIVE_UNSAFE_RECALC_RED: changed real upper collision/support"
                            + " or resource debit ignored", e, named);
            LOGGER.info("P38_NEW_RESULT pass=true case={} unsafeWorldCell={}"
                            + " oldRevision={} currentRevision={} current={} {}",
                    p38CaseId(negative), unsafe, e.postStepNegativePriorRevision,
                    revision, current == null ? "null" : System.identityHashCode(current),
                    e.receipt(c, named));
            named.discard();
            original.discard();
            c.complete();
            return true;
        }
        if (negative == PostStepNegative.P38_NATIVE_PERMISSION_REVOKED) {
            Path current = named.getNavigation().getCurrentPath();
            long revision = ((CrossedNavigationRequest) named.getNavigation())
                    .crossedNomad$getRequestRevision();
            require(c, e.p38Triggered && !c.getWorld().getGameRules().getBoolean(
                            GameRules.DO_MOB_GRIEFING)
                            && named.getBuildBlocksAvailable() == e.budgetAtSelection - 1
                            && c.getWorld().getBlockState(e.support).isOf(Blocks.COBBLESTONE)
                            && !insideSolid(c, named),
                    "P38_PERMISSION_RED: newly disabled world mutation permission"
                            + " allowed material debit, destroyed the real existing support"
                            + " or broke a safe body pose", e, named);
            if (now <= e.nativeRecalculatedAt + 2L) {
                // Revoking permission for *new construction* must not veto
                // nonmutating locomotion over the already-owned safe route.
                require(c, current == e.nativeRecalculatedPath
                                && field(goal, "postStepSpurOwnedPath") == current
                                && field(goal, "ownedPath") == current
                                && revision == e.postStepNegativePriorRevision
                                && CrossedNavigationHelper.isEntireTerrainSafePath(
                                        named, current, named.getMaximumPlannedDrop()),
                        "P38_PERMISSION_RED: harmless already-supported native MOVE"
                                + " was incorrectly retired with build permissions", e, named);
            }
            if (now < e.postStepNegativeAt + 18L) return false;
            require(c, e.physicallyReachedHigher && e.postLandingTravel >= 0.50D
                            && e.distanceAtLanding - e.bestGroundedDistance >= 0.25D
                            && named.getBuildBlocksAvailable() == e.budgetAtSelection - 1
                            && !c.getWorld().getGameRules().getBoolean(GameRules.DO_MOB_GRIEFING),
                    "P38_PERMISSION_RED: authorized preexisting route did not physically"
                            + " gain supported height while later forbidden construction"
                            + " remained unpaid/unperformed", e, named);
            LOGGER.info("P38_NEW_RESULT pass=true case={} nativeSameCommand={}"
                            + " originalCobbleStillReal=true permissionRevoked=true"
                            + " subsequentResourceDebits=0 upperGrounded={} travel={}"
                            + " closing={} {}",
                    p38CaseId(negative), e.postStepNegativePriorRevision,
                    e.physicallyReachedHigher, e.postLandingTravel,
                    e.distanceAtLanding - e.bestGroundedDistance, e.receipt(c, named));
            c.getWorld().getGameRules().get(GameRules.DO_MOB_GRIEFING)
                    .set(p38PriorGriefingPermission == null
                            || p38PriorGriefingPermission, c.getWorld().getServer());
            named.discard();
            original.discard();
            c.complete();
            return true;
        }
        if (negative == PostStepNegative.P38_NATIVE_DIFFERENT_UUID
                || negative == PostStepNegative.P38_NATIVE_FOREIGN_COMMAND
                || negative == PostStepNegative.P38_NATIVE_TASK_REPLACED) {
            Path current = named.getNavigation().getCurrentPath();
            long revision = ((CrossedNavigationRequest) named.getNavigation())
                    .crossedNomad$getRequestRevision();
            require(c, e.p38Triggered && e.nativeRecalculatedPath != null
                            && e.nativeRecalculatedPath != e.postStepNegativePriorPath,
                    "P38_NATIVE_RED: real native replacement never happened", e, named);
            if (negative == PostStepNegative.P38_NATIVE_FOREIGN_COMMAND
                    && now == e.postStepNegativeAt + 1L) {
                // Another (test-only adversarial) actor issued a genuine vanilla
                // MOVE with a NEW revision. The old spur cleanup may drop stale
                // metadata but cannot stop its nonexpired foreign command.
                require(c, e.p38ForeignPath != null
                                && e.p38ForeignRequest > e.postStepNegativePriorRevision
                                && current == e.p38ForeignPath
                                && revision == e.p38ForeignRequest,
                        "P38_FOREIGN_MOVE_RED: stale spur stopped or appropriated a"
                                + " different-revision safe foreign command", e, named);
            }
            if (now < e.postStepNegativeAt + 4L) return false;
            require(c, field(goal, "postStepSpurStand") == null
                            && named.getBuildBlocksAvailable() == e.budgetAtSelection - 1
                            && c.getWorld().getBlockState(e.support).isOf(Blocks.COBBLESTONE)
                            && !insideSolid(c, named),
                    "P38_NATIVE_AUTHORITY_RED: old spur metadata/budget survived changed"
                            + " player, foreign command, permission or task", e, named);
            if (negative == PostStepNegative.P38_NATIVE_DIFFERENT_UUID) {
                require(c, replacement != null && named.getTarget() == replacement
                                && !original.getUuid().equals(replacement.getUuid()),
                        "P38_NATIVE_UUID_RED: new live player did not remain distinct",
                        e, named);
            }
            if (negative == PostStepNegative.P38_NATIVE_TASK_REPLACED) {
                require(c, named.getTarget() == null,
                        "P38_NATIVE_TASK_RED: stale player task still selected", e, named);
            }
            LOGGER.info("P38_NEW_RESULT pass=true case={} oldRequest={}"
                            + " currentRequest={} liveCurrent={} oldSpurCleared=true"
                            + " actualCobble=true exactResourceDebit=true {}",
                    p38CaseId(negative), e.postStepNegativePriorRevision, revision,
                    current == null ? "null" : System.identityHashCode(current),
                    e.receipt(c, named));
            named.discard();
            original.discard();
            if (replacement != null) replacement.discard();
            c.complete();
            return true;
        }
        if (negative == PostStepNegative.NATIVE_RECALC_ORIGINAL_SUPPORT_REMOVED) {
            if (now == e.postStepNegativeAt + 1L) {
                // A replaced Path object does NOT mean an externally issued
                // command. It is the SAME original Goal command until a real
                // startMovingAlong/stop changes the navigation request number.
                Path current = named.getNavigation().getCurrentPath();
                long revision = ((CrossedNavigationRequest) named.getNavigation())
                        .crossedNomad$getRequestRevision();
                require(c, !(current == e.nativeRecalculatedPath
                                    && revision == e.postStepNegativePriorRevision)
                                && field(goal, "postStepSpurStand") == null
                                && named.getBuildBlocksAvailable() == e.budgetAtSelection - 1
                                && c.getWorld().getBlockState(e.support).isAir()
                                && !insideSolid(c, named),
                        "RED_NATIVE_RECALC_SAME_COMMAND: unsafe original supported spur"
                                + " still runs under unchanged Goal-issued navigation revision",
                        e, named);
                LOGGER.info("POST_STEP_NATIVE_RECALC event=RETIRED tick={} oldRequest={}"
                                + " nowRequest={} current={} {}",
                        now, e.postStepNegativePriorRevision, revision,
                        current == null ? "null" : System.identityHashCode(current),
                        e.receipt(c, named));
            }
            if (now < e.postStepNegativeAt + 4L) { return false; }
            require(c, field(goal, "postStepSpurStand") == null
                            && named.getBuildBlocksAvailable() == e.budgetAtSelection - 1
                            && !insideSolid(c, named),
                    "POST_STEP_NATIVE_RECALC_RED: invalidated owned spur returned after support loss",
                    e, named);
            LOGGER.info("POST_STEP_NATIVE_RECALC_RESULT pass=true tick={} {}",
                    now, e.receipt(c, named));
            named.discard();
            original.discard();
            c.complete();
            return true;
        }
        if (now < e.postStepNegativeAt + 4) { return false; }
        require(c, field(goal, "postStepSpurStand") == null
                        && (named.getNavigation().getCurrentPath() != e.postStepNegativePriorPath
                                || !(named.getNavigation() instanceof CrossedNavigationRequest nav)
                                || nav.crossedNomad$getRequestRevision() != e.postStepNegativePriorRevision)
                        && named.getBuildBlocksAvailable() == e.budgetAtSelection - 1
                        && !insideSolid(c, named),
                "POST_STEP_SAFETY_RED: stale spur owner survived support or target invalidation",
                e, named);
        if (negative == PostStepNegative.SAME_POSITION_NEW_PLAYER) {
            require(c, named.getTarget() == replacement && named.isValidLiveTarget(replacement),
                    "POST_STEP_SAFETY_RED: replaced player identity was not retained", e, named);
        } else if (negative == PostStepNegative.ORIGINAL_SUPPORT_REMOVED) {
            require(c, c.getWorld().getBlockState(e.support).isAir()
                            && c.getWorld().getBlockState(e.support.down()).isOf(Blocks.BEDROCK)
                            && named.getPos().y >= e.stand.getY() - 1.18D,
                    "POST_STEP_SAFETY_RED: stale owner or unsupported original cobble fall",
                    e, named);
        } else {
            require(c, c.getWorld().getBlockState(e.postStepNegativeUpper.down()).isAir(),
                    "POST_STEP_SAFETY_RED: removed physical upper support reappeared", e, named);
        }
        LOGGER.info("POST_STEP_SAFETY_NEGATIVE_RESULT pass=true kind={} tick={} {}",
                negative, now, e.receipt(c, named));
        named.discard();
        original.discard();
        if (replacement != null) replacement.discard();
        c.complete();
        return true;
    }

    /**
     * A new world-supported, collision-clear native vanilla route to the SAME
     * live player appears AFTER the old Goal-owned uphill spur started. No
     * player/actor pose changes, fake navigation nodes or construction debits.
     */
    private static void openPhysicallySupportedCompletePlayerRoute(TestContext c,
            NamedCrewCrossedEntity named, PlayerEntity player, Evidence e) {
        // Original +1 spur reaches local (16,5,7) in the fixture.
        // Each full-block rise gets an independently supported same-height
        // landing before the next rise. Vanilla does NOT traverse a chain of
        // unsupported corner-touching consecutive risers: the earlier narrow
        // staircase honestly failed at (17,6,7) despite each stand itself
        // being valid. This longer complete corridor has real resting pads.
        int[][] feet = {
                {17,6,7}, {18,6,7}, {19,7,7}, {20,7,7},
                {21,8,7}, {22,8,7}, {23,9,7},
                {22,9,8}, {21,9,8}, {20,9,8}, {19,9,8},
                {18,9,8}, {17,9,8}, {16,9,8}, {15,9,8}, {14,9,8}
        };
        requireFixture(c, localBlock(c, e.postStepNegativeUpper)
                        .equals(new BlockPos(16,5,7)),
                "complete-route staircase requires the real selected +1 spur",
                e, named);
        for (int[] step : feet) {
            BlockPos floor = c.getAbsolutePos(new BlockPos(step[0], step[1]-1, step[2]));
            BlockPos body = floor.up();
            BlockPos head = body.up();
            // A 1-block step also needs the *takeoff arc* clear over the
            // preceding stand, not merely two stationary body-air cells.
            // The source oak crown occupies y=8 over the first y=6 step;
            // without clearing the third cell the real vanilla path ends
            // at (17,6,7), as the invalid diagnostic demonstrated.
            BlockPos jumpHeadroom = body.up(2);
            for (BlockPos cell : new BlockPos[] { floor, body, head, jumpHeadroom }) {
                requireFixture(c, !named.getBoundingBox().intersects(new Box(cell))
                                && !player.getBoundingBox().intersects(new Box(cell)),
                        "opening complete route would replace a live body collision cell",
                        e, named);
            }
            c.setBlockState(new BlockPos(step[0],step[1]-1,step[2]),
                    Blocks.STONE.getDefaultState());
            c.setBlockState(new BlockPos(step[0],step[1],step[2]),
                    Blocks.AIR.getDefaultState());
            c.setBlockState(new BlockPos(step[0],step[1]+1,step[2]),
                    Blocks.AIR.getDefaultState());
            c.setBlockState(new BlockPos(step[0],step[1]+2,step[2]),
                    Blocks.AIR.getDefaultState());
            requireFixture(c, CrossedNavigationHelper.isValidGroundPos(c.getWorld(), body),
                    "new physical staircase foot lacks real support or body/headroom", e, named);
        }
        Path complete = CrossedNaturalPathProbe.findFreshPathTo(named, player, 1);
        boolean valid = complete != null && complete.reachesTarget()
                && complete.getEnd() != null
                && CrossedNavigationHelper.isEntireTerrainSafePath(
                        named, complete, named.getMaximumPlannedDrop());
        if (!valid) {
            LOGGER.info("POST_STEP_COMPLETE_PREEMPT_DIAGNOSTIC current={} target={} complete={} len={} end={} safe={}",
                    localBlock(c, named.getBlockPos()), localBlock(c, player.getBlockPos()),
                    complete != null && complete.reachesTarget(),
                    complete == null ? -1 : complete.getLength(),
                    complete == null || complete.getEnd() == null
                            ? null : localBlock(c, complete.getEnd().getBlockPos()),
                    complete != null && CrossedNavigationHelper.isEntireTerrainSafePath(
                            named, complete, named.getMaximumPlannedDrop()));
            for (int[] step : feet) {
                BlockPos targetFeet = c.getAbsolutePos(new BlockPos(step[0],step[1],step[2]));
                Path prefix = CrossedNaturalPathProbe.findFreshPathTo(named, targetFeet, 0);
                LOGGER.info("POST_STEP_COMPLETE_PREEMPT_DIAGNOSTIC prefix={} safeFloor={} feetAir={} headAir={} reached={} nodes={} end={}",
                        new BlockPos(step[0],step[1],step[2]),
                        CrossedNavigationHelper.isValidGroundPos(c.getWorld(), targetFeet),
                        c.getWorld().getBlockState(targetFeet).isAir(),
                        c.getWorld().getBlockState(targetFeet.up()).isAir(),
                        prefix != null && prefix.reachesTarget(),
                        prefix == null ? -1 : prefix.getLength(),
                        prefix == null || prefix.getEnd() == null
                                ? null : localBlock(c,prefix.getEnd().getBlockPos()));
            }
        }
        StringBuilder nodes = new StringBuilder();
        if (complete != null) {
            for (int i = 0; i < complete.getLength(); i++) {
                if (i > 0) nodes.append(" -> ");
                nodes.append(localBlock(c, complete.getNode(i).getBlockPos()));
            }
        }
        LOGGER.info("POST_STEP_COMPLETE_PREEMPT event=FRESH_STAIRCASE_PROBE tick={} "
                        + "actor={} player={} nodes={} reaches={} end={} safe={} trace={}",
                c.getTick(), c.getRelative(named.getPos()), c.getRelative(player.getPos()),
                complete == null ? -1 : complete.getLength(),
                complete != null && complete.reachesTarget(),
                complete == null || complete.getEnd() == null
                        ? null : localBlock(c, complete.getEnd().getBlockPos()),
                complete != null && CrossedNavigationHelper.isEntireTerrainSafePath(
                        named, complete, named.getMaximumPlannedDrop()), nodes);
        requireFixture(c, valid, "new physical staircase did not open a fresh complete vanilla player route",
                e, named);
        LOGGER.info("POST_STEP_COMPLETE_PREEMPT event=COMPLETE_WORLD_ROUTE_OPENED nodes={} end={} {}",
                complete.getLength(), complete.getEnd().getBlockPos(), e.receipt(c, named));
    }

    private static boolean sameNodeTopology(Path current, Path candidate) {
        if (current == null || candidate == null || current.getLength() != candidate.getLength()
                || current.getLength() == 0 || current.getLength() > 32) return false;
        for (int i = 0; i < current.getLength(); i++) {
            if (!current.getNode(i).getBlockPos().equals(candidate.getNode(i).getBlockPos())) {
                return false;
            }
        }
        return true;
    }

    /**
     * At the actual landing, create two real, independently navigable supports.
     * The long branch starts one block DOWN, then climbs back to stand+1 under
     * the unreachable canopy. The short branch ascends directly to stand+1.
     * The player and pursuer are NEVER repositioned; only test-world blocks
     * outside their collision volumes are staged once before a fresh probe.
     */
    private static void activatePhysicalFork(TestContext c, NamedCrewCrossedEntity named,
            PlayerEntity player, Evidence e) {
        // The first physical placement is always measured before this staging.
        // Reserved feet positions: S=real built stand; L1..L3 are a
        // one-block-DOWN snake around the sealed (14,*,6) wall; R1 then U
        // form a real two-step climb back UP. U=(13,5,6) cannot be reached
        // directly from S=(15,4,7) by vanilla's legal diagonal +1 step.
        // B1/B2 are a disjoint independently complete short upper route.
        Map<Long, Integer> supportedFeet = new HashMap<>();
        reserve(supportedFeet, 15, 7, 4); // The original cobblestone support.
        reserve(supportedFeet, 15, 6, 3); // L1: required real first DOWN.
        reserve(supportedFeet, 15, 5, 3); // L2.
        reserve(supportedFeet, 14, 5, 3); // L3.
        reserve(supportedFeet, 13, 5, 4); // R1: +1 from adjacent L3.
        reserve(supportedFeet, 13, 6, 5); // U: +1, higher terminal.
        reserve(supportedFeet, 16, 7, 5);
        reserve(supportedFeet, 16, 8, 5);
        // A real ledge beneath the actor's south-side collision overhang.
        reserve(supportedFeet, 15, 8, 4);

        for (int x = 13; x <= 18; x++) {
            for (int z = 4; z <= 9; z++) {
                Integer feet = supportedFeet.get(cellKey(x, z));
                for (int y = 2; y <= 7; y++) {
                    BlockPos local = new BlockPos(x, y, z);
                    BlockPos absolute = c.getAbsolutePos(local);
                    if (absolute.equals(e.support)) continue;
                    // There is an off-center actor AABB at the actual landing.
                    // Its neighboring wall cells must stay air, never spawn a
                    // solid inside a living entity or manufacture a collision.
                    boolean overlapsActor = named.getBoundingBox().intersects(new Box(absolute));
                    boolean overlapsPlayer = player.getBoundingBox().intersects(new Box(absolute));
                    if (overlapsActor || overlapsPlayer) {
                        requireFixture(c, c.getWorld().getBlockState(absolute).isAir(),
                                "fork activation found a solid inside a live body", e, named);
                        continue;
                    }
                    // Keep the northwest edge around the off-center landing
                    // unsupported instead of placing a wall next to its box.
                    boolean nearBodyVoid = x == 14 && (z == 7 || z == 8);
                    net.minecraft.block.BlockState state = feet != null
                            ? y < feet - 1 ? Blocks.BEDROCK.getDefaultState()
                                : y == feet - 1 ? Blocks.STONE.getDefaultState()
                                : Blocks.AIR.getDefaultState()
                            : nearBodyVoid ? Blocks.AIR.getDefaultState()
                                : Blocks.BEDROCK.getDefaultState();
                    c.setBlockState(local, state);
                }
            }
        }
        requireFixture(c, c.getWorld().getBlockState(e.support).isOf(Blocks.COBBLESTONE),
                "new fixture replaced the Named's genuine built support", e, named);
        requireFixture(c, !insideSolid(c, named) && !insideSolid(c, player)
                        && hasFootSupport(c, named) && hasFootSupport(c, player),
                "fork activation altered a living collision or support", e, named);
        for (int x = 13; x <= 18; x++) {
            for (int z = 4; z <= 9; z++) {
                Integer feet = supportedFeet.get(cellKey(x, z));
                if (feet == null || (x == 15 && z == 7)) continue;
                BlockPos localFeet = new BlockPos(x, feet, z);
                BlockPos absoluteFeet = c.getAbsolutePos(localFeet);
                requireFixture(c, CrossedNavigationHelper.isValidGroundPos(c.getWorld(), absoluteFeet)
                                && c.getWorld().getBlockState(absoluteFeet).isAir()
                                && c.getWorld().getBlockState(absoluteFeet.up()).isAir(),
                        "fork support or 2-high collision clearance invalid at " + localFeet, e, named);
            }
        }
        LOGGER.info("LOWER_FIRST_HIGHER event=PHYSICAL_FORK_CREATED {}", e.receipt(c, named));
    }

    private static long cellKey(int x, int z) {
        return ((long) x << 32) ^ (z & 0xffffffffL);
    }

    private static void reserve(Map<Long, Integer> supportedFeet, int x, int z, int feetY) {
        supportedFeet.put(cellKey(x, z), feetY);
    }

    private static void verifyIndependentCompleteUpperRoute(TestContext c,
            NamedCrewCrossedEntity named, Evidence e) {
        Path upper = CrossedNaturalPathProbe.findFreshPathTo(named, e.upperEndpoint, 0);
        boolean exact = upper != null && upper.getEnd() != null
                && upper.reachesTarget() && upper.getEnd().getBlockPos().equals(e.upperEndpoint);
        int minNodeY = Integer.MAX_VALUE;
        boolean higherNode = false;
        if (upper != null) {
            for (int i = Math.max(0, upper.getCurrentNodeIndex()); i < upper.getLength(); i++) {
                int y = upper.getNode(i).getBlockPos().getY();
                minNodeY = Math.min(minNodeY, y);
                higherNode |= y > e.stand.getY();
            }
        }
        e.independentCompleteUpward = exact && higherNode && minNodeY >= e.stand.getY()
                && upper.getLength() <= 4
                && CrossedNavigationHelper.isEntireTerrainSafePath(
                        named, upper, named.getMaximumPlannedDrop());
        requireFixture(c, e.independentCompleteUpward,
                "short independent +1Y route is not exact, complete, supported and safe", e, named);
        LOGGER.info("LOWER_FIRST_HIGHER event=INDEPENDENT_COMPLETE_UPPER "
                        + "nodes={} minY={} end={} {}", upper.getLength(), minNodeY,
                e.upperEndpoint, e.receipt(c, named));
    }

    private static void observeFreshLowerFirstHigher(TestContext c,
            NamedCrewCrossedEntity named, PlayerEntity player, Evidence e) {
        // Match production's live-player distance=1 probe, not an invented Path
        // and not the old diagnostic coordinate/zero-distance variant.
        Path fresh = CrossedNaturalPathProbe.findFreshPathTo(named, player, 1);
        BlockPos first = firstActionableNode(fresh, named.getBlockPos());
        BlockPos terminal = fresh == null || fresh.getEnd() == null
                ? null : fresh.getEnd().getBlockPos();
        boolean entireSafe = fresh != null && CrossedNavigationHelper.isEntireTerrainSafePath(
                named, fresh, named.getMaximumPlannedDrop());
        boolean candidate = fresh != null && terminal != null && first != null
                && !fresh.reachesTarget() && entireSafe
                && first.getY() == e.stand.getY() - 1
                && terminal.getY() == e.stand.getY() + 1
                && terminal.equals(e.lowerTerminal)
                && e.independentCompleteUpward;
        LOGGER.info("LOWER_FIRST_HIGHER event=FRESH_TARGET_PROBE tick={} actor={} "
                        + "first={} terminal={} expectedTerminal={} reaches={} entireSafe={} "
                        + "nodes={} candidate={} {}",
                c.getTick(), named.getBlockPos(), first, terminal, e.lowerTerminal,
                fresh != null && fresh.reachesTarget(), entireSafe,
                fresh == null ? 0 : fresh.getLength(), candidate, e.receipt(c, named));
        if (candidate) {
            e.lowerFirstHigherProbes++;
            if (e.witnessed < 0) e.witnessed = c.getTick();
            LOGGER.info("LOWER_FIRST_HIGHER event=STRICT_REAL_A2_WITNESS {}", e.receipt(c, named));
        }
    }

    private static void observeOwnedLowerFirstHigher(TestContext c,
            NamedCrewCrossedEntity named, Evidence e) {
        Path live = named.getNavigation().getCurrentPath();
        BlockPos first = firstActionableNode(live, named.getBlockPos());
        if (live == null || live.getEnd() == null || first == null || live.reachesTarget()
                || first.getY() >= e.stand.getY()
                || !live.getEnd().getBlockPos().equals(e.lowerTerminal)
                || !CrossedNavigationHelper.isEntireTerrainSafePath(
                        named, live, named.getMaximumPlannedDrop())) {
            return;
        }
        e.adoptedLowerFirstHigher++;
        if (e.adoptedLowerFirstHigher == 1) {
            LOGGER.info("LOWER_FIRST_HIGHER event=OWNED_LOWER_FIRST_HIGHER_LIVE_PATH "
                            + "tick={} first={} end={} {}", c.getTick(), first,
                    live.getEnd().getBlockPos(), e.receipt(c, named));
        }
    }

    private static BlockPos firstActionableNode(Path path, BlockPos actor) {
        if (path == null) return null;
        for (int i = Math.max(0, path.getCurrentNodeIndex()); i < path.getLength(); i++) {
            BlockPos node = path.getNode(i).getBlockPos();
            if (!node.equals(actor)) return node;
        }
        return null;
    }

    /** Negative control: a FULL safe route with a real one-step dip must win. */
    @GameTest(templateName = ARENA, batchId = "named_complete_safe_down_up_remains_authoritative",
            tickLimit = 230, required = true)
    public void physicallyTraversesCompleteSafeDownUpVanillaRoute(TestContext c) {
        prepareArena(c);
        // Three-wide, sealed, fully supported corridor: feet5 -> feet4 -> feet5.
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
        BlockPos voidFeet = c.getAbsolutePos(new BlockPos(25, 5, 12));
        requireBasic(c, !CrossedNavigationHelper.isValidGroundPos(c.getWorld(), voidFeet),
                "NEGATIVE_INVALID: ungrounded two-level void accepted as support");

        PlayerEntity player = c.createMockPlayer(GameMode.SURVIVAL);
        player.refreshPositionAndAngles(c.getAbsolute(new Vec3d(28.5D, 5.0D, 7.5D)), 0, 0);
        player.setInvulnerable(true);
        player.setOnGround(true);
        NamedCrewCrossedEntity named = c.spawnEntity(
                ModEntities.NAMED_CREW_CROSSED, new BlockPos(22, 5, 7));
        GameTestEntityAccess.restoreDefaultGoals(named);
        GameTestEntityAccess.clearTargetGoals(named);
        named.refreshPositionAndAngles(c.getAbsolute(new Vec3d(22.5D, 5.0D, 7.5D)), 0, 0);
        named.setPersistent();
        named.setOnGround(true);
        named.refreshBuildBlockBudget();
        named.setTarget(player);

        Path full = CrossedNaturalPathProbe.findFreshPathTo(named, player, 1);
        boolean complete = full != null && full.getEnd() != null && full.reachesTarget()
                && CrossedNavigationHelper.isEntireTerrainSafePath(
                        named, full, named.getMaximumPlannedDrop());
        requireBasic(c, complete, "NEGATIVE_INVALID: complete safe vanilla route not found");
        boolean hasDip = false, hasReturn = false;
        for (int i = 0; i < full.getLength(); i++) {
            BlockPos pos = localBlock(c, full.getNode(i).getBlockPos());
            hasDip |= pos.getX() >= 24 && pos.getX() <= 26 && pos.getY() == 4;
            hasReturn |= pos.getX() >= 27 && pos.getY() == 5;
        }
        requireBasic(c, hasDip && hasReturn,
                "NEGATIVE_INVALID: complete path omitted its real supported down/up transition");

        final Vec3d[] last = {named.getPos()};
        final double[] travel = {0.0D};
        final int[] unsupportedFrames = {0};
        final boolean[] dipped = {false};
        c.runAtEveryTick(() -> {
            requireBasic(c, named.isAlive() && player.isAlive()
                            && named.getTarget() == player && named.isValidLiveTarget(player),
                    "NEGATIVE_INVALID: same live target lost");
            Vec3d actor = named.getPos();
            Vec3d local = c.getRelative(actor);
            requireBasic(c, actor.distanceTo(last[0]) <= 1.15D
                            && !insideSolid(c, named) && !insideSolid(c, player),
                    "NEGATIVE_INVALID: synthetic movement or collision");
            if (named.isOnGround() && !hasFootSupport(c, named)) {
                unsupportedFrames[0]++;
                requireBasic(c, unsupportedFrames[0] <= 2
                                && hasOneBlockLowerSupport(c, named),
                        "NEGATIVE_INVALID: unsupported grounded void beyond one safe drop");
            } else {
                unsupportedFrames[0] = 0;
            }
            requireBasic(c, local.y >= 3.85D && local.x >= 20.5D && local.x <= 30.0D
                            && local.z >= 5.7D && local.z <= 9.3D,
                    "NEGATIVE_INVALID: escaped safe corridor or fell below supported valley");
            requireBasic(c, named.getTraversalGoal().getConstructionStarts() == 0
                            && named.getTraversalGoal().getBreachStarts() == 0,
                    "NEGATIVE_RED: complete safe vanilla route triggered terrain mutation");
            travel[0] += Math.hypot(actor.x - last[0].x, actor.z - last[0].z);
            if (named.isOnGround() && hasFootSupport(c, named)) {
                dipped[0] |= local.x >= 24.0D && local.x < 27.0D
                        && Math.abs(local.y - 4.0D) <= 0.18D;
                if (dipped[0] && local.x >= 27.0D && Math.abs(local.y - 5.0D) <= 0.18D
                        && actor.distanceTo(player.getPos()) <= 2.7D) {
                    requireBasic(c, travel[0] >= 4.5D,
                            "NEGATIVE_INVALID: claimed complete descent without physical travel");
                    LOGGER.info("COMPLETE_DOWN_UP_NEGATIVE_RESULT pass=true tick={} travel={} pathNodes={}",
                            c.getTick(), travel[0], full.getLength());
                    named.discard();
                    player.discard();
                    c.complete();
                    return;
                }
            }
            requireBasic(c, c.getTick() < 165L,
                    "NEGATIVE_RED: complete safe physical down/up detour was abandoned");
            last[0] = actor;
        });
    }

    private static void checkRealSupport(TestContext c, Entity actor, Evidence e,
            NamedCrewCrossedEntity reporter) {
        if (!actor.isOnGround() || hasFootSupport(c, actor)) {
            e.unsupportedGroundFrames = 0;
            return;
        }
        // Vanilla can retain onGround briefly as the actor begins a one-block
        // descent. Permit only a real lower collision face, never open void.
        e.unsupportedGroundFrames++;
        require(c, e.unsupportedGroundFrames <= 2 && hasOneBlockLowerSupport(c, actor),
                "PHYSICS_INVALID: grounded over air with no lower landing", e, reporter);
    }

    private static boolean hasFootSupport(TestContext c, Entity actor) {
        Box box = actor.getBoundingBox();
        return c.getWorld().getBlockCollisions(actor, new Box(
                box.minX + 0.015D, box.minY - 0.13D, box.minZ + 0.015D,
                box.maxX - 0.015D, box.minY - 0.002D, box.maxZ - 0.015D))
                .iterator().hasNext();
    }

    private static boolean hasOneBlockLowerSupport(TestContext c, Entity actor) {
        Box box = actor.getBoundingBox();
        return c.getWorld().getBlockCollisions(actor, new Box(
                box.minX + 0.025D, box.minY - 1.12D, box.minZ + 0.025D,
                box.maxX - 0.025D, box.minY - 0.98D, box.maxZ - 0.025D))
                .iterator().hasNext();
    }

    private static boolean insideSolid(TestContext c, Entity actor) {
        return c.getWorld().getBlockCollisions(actor,
                actor.getBoundingBox().contract(0.015D)).iterator().hasNext();
    }

    private static BlockPos localBlock(TestContext c, BlockPos absolute) {
        // GameTest#getRelativePos mirrors coordinates in this structure. Use
        // the actual Vec3d conversion, matching the user's physical trajectory.
        return BlockPos.ofFloored(c.getRelative(Vec3d.ofBottomCenter(absolute)));
    }

    private static Object field(CrossedTraversalGoal goal, String name) {
        try {
            Field f = CrossedTraversalGoal.class.getDeclaredField(name);
            f.setAccessible(true);
            return f.get(goal);
        } catch (ReflectiveOperationException failure) {
            throw new AssertionError("cannot inspect real terrain action " + name, failure);
        }
    }

    private static BlockPos actionPos(Object action, String methodName) {
        try {
            Method m = action.getClass().getDeclaredMethod(methodName);
            m.setAccessible(true);
            return (BlockPos) m.invoke(action);
        } catch (ReflectiveOperationException failure) {
            throw new AssertionError("cannot inspect real exact step " + methodName, failure);
        }
    }

    private static void require(TestContext c, boolean good, String reason,
            Evidence e, NamedCrewCrossedEntity named) {
        if (good) return;
        LOGGER.error("LOWER_FIRST_HIGHER_FAIL reason={} {}", reason, e.receipt(c, named));
        c.throwGameTestException("LOWER_FIRST_HIGHER_FAIL " + reason
                + " selected=" + e.selected + " placed=" + e.placed
                + " landed=" + e.landed + " witnessed=" + e.witnessed);
    }

    private static void requireFixture(TestContext c, boolean good, String reason,
            Evidence e, NamedCrewCrossedEntity named) {
        if (good) return;
        LOGGER.error("LOWER_FIRST_HIGHER_INVALID_FIXTURE reason={} {}", reason, e.receipt(c, named));
        c.throwGameTestException("LOWER_FIRST_HIGHER_INVALID_FIXTURE " + reason
                + " landed=" + e.landed + " candidate=" + e.witnessed);
    }

    private static void requireBasic(TestContext c, boolean good, String reason) {
        if (!good) c.throwGameTestException(reason);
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

    private static void prepareOakCanopy(TestContext c) {
        net.minecraft.block.BlockState leaf = Blocks.OAK_LEAVES.getDefaultState()
                .with(LeavesBlock.PERSISTENT, true);
        for (int y = 6; y <= 8; y++) {
            for (int x = 10; x <= 14; x++) {
                for (int z = 5; z <= 9; z++) c.setBlockState(new BlockPos(x, y, z), leaf);
            }
        }
        for (int x = 8; x <= 19; x++) {
            for (int z = 2; z <= 12; z++) c.setBlockState(new BlockPos(x, 8, z), leaf);
        }
        for (int x = 11; x <= 13; x++) {
            for (int z = 6; z <= 8; z++) c.setBlockState(new BlockPos(x, 9, z), leaf);
        }
        for (int y = 2; y <= 8; y++) c.setBlockState(new BlockPos(12, y, 7), Blocks.OAK_LOG);
    }
}
