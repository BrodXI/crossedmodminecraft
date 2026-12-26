package com.branrod.crossednomad.gametest;

import com.branrod.crossednomad.entity.NamedCrewCrossedEntity;
import com.branrod.crossednomad.entity.ai.CrossedTraversalGoal;
import com.branrod.crossednomad.entity.ai.TraversalObjective;
import com.branrod.crossednomad.registry.ModEntities;
import com.branrod.crossednomad.util.CrossedNavigationHelper;
import com.branrod.crossednomad.util.CrossedNaturalPathProbe;
import com.branrod.crossednomad.util.CrossedTerrainCoordinator;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.Blocks;
import net.minecraft.entity.ai.pathing.Path;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.test.GameTest;
import net.minecraft.test.BeforeBatch;
import net.minecraft.test.AfterBatch;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.GameMode;
import net.minecraft.world.GameRules;
import net.minecraft.server.world.ServerWorld;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Independent physical permission and route-priority experiments. Every case
 * begins with a real Goal-selected and coordinator-owned supported PLACE_STEP.
 * These are not mock route/claim/FAILED/budget examples.
 */
public final class NamedCrewFreshProbeSafetyGameTests implements FabricGameTest {
    private static final Logger LOGGER =
            LoggerFactory.getLogger(NamedCrewFreshProbeSafetyGameTests.class);
    private static final String ARENA = "crossed_nomad_gametest:large_empty";
    private static final long DISCOVER_UNTIL = 475;
    private static final String REAUTH_BATCH =
            "named_world_permission_reenabled_fresh_authorized_step";
    private static Boolean originalMobGriefing;

    private enum Boundary {
        ACTUAL_FRESH_FAILED,
        WATER_REPLACES_MUTATION_CELL,
        COMPLETE_REAL_STAIRCASE_OPENED,
        FOREIGN_RELEASE_OF_COMPLETED_CORRIDOR,
        COBWEB_OCCUPIES_PASSABLE_STAND,
        PERMISSION_DENIED_THEN_FRESHLY_REAUTHORIZED
    }

    @BeforeBatch(batchId = REAUTH_BATCH)
    public void saveReauthorizationPermission(ServerWorld world) {
        originalMobGriefing = world.getGameRules().getBoolean(GameRules.DO_MOB_GRIEFING);
    }

    @AfterBatch(batchId = REAUTH_BATCH)
    public void restoreReauthorizationPermission(ServerWorld world) {
        if (originalMobGriefing != null) {
            world.getGameRules().get(GameRules.DO_MOB_GRIEFING)
                    .set(originalMobGriefing, world.getServer());
            originalMobGriefing = null;
        }
    }

    @GameTest(templateName = ARENA, batchId = "named_actual_fresh_same_tick_failed_on_committed_step",
            tickLimit = 640, required = true)
    public void immutablePhysicalCommitRequiresActualFreshSameTickFailedProbe(TestContext c) {
        runAuthenticStepBoundary(c, Boundary.ACTUAL_FRESH_FAILED);
    }

    @GameTest(templateName = ARENA, batchId = "named_live_water_flows_into_action_cell_precommit",
            tickLimit = 640, required = true)
    public void liveFluidOccupancyCancelsSelectedStepUnlikeSolidObstruction(TestContext c) {
        runAuthenticStepBoundary(c, Boundary.WATER_REPLACES_MUTATION_CELL);
    }

    @GameTest(templateName = ARENA, batchId = "named_real_complete_safe_staircase_opens_during_windup",
            tickLimit = 640, required = true)
    public void newlyOpenedEntirelySafeVanillaRoutePreemptsOldConstruction(TestContext c) {
        runAuthenticStepBoundary(c, Boundary.COMPLETE_REAL_STAIRCASE_OPENED);
    }

    @GameTest(templateName = ARENA, batchId = "named_foreign_cleanup_while_real_completed_corridor_retained",
            tickLimit = 640, required = true)
    public void foreignRouteReleaseCannotDestroyActualCompletedConstructionCorridor(TestContext c) {
        runAuthenticStepBoundary(c, Boundary.FOREIGN_RELEASE_OF_COMPLETED_CORRIDOR);
    }

    @GameTest(templateName = ARENA, batchId = "named_live_noncolliding_cobweb_stand_precommit",
            tickLimit = 640, required = true)
    public void passableCobwebStandObstructionCancelsRealStepWithoutDebit(TestContext c) {
        runAuthenticStepBoundary(c, Boundary.COBWEB_OCCUPIES_PASSABLE_STAND);
    }

    @GameTest(templateName = ARENA, batchId = REAUTH_BATCH,
            tickLimit = 890, required = true)
    public void restoredGriefingPermissionRequiresNewFreshRealStepAuthority(TestContext c) {
        runAuthenticStepBoundary(c, Boundary.PERMISSION_DENIED_THEN_FRESHLY_REAUTHORIZED);
    }

    private static void runAuthenticStepBoundary(TestContext c, Boundary mode) {
        NamedCrewBuiltStepHeightRetentionGameTests.prepareArena(c);
        NamedCrewBuiltStepHeightRetentionGameTests.prepareOakCanopy(c);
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

        long[] selectedAt = {-1L}, placedAt = {-1L}, phaseAt = {-1L};
        BlockPos[] action = {null}, newAction = {null};
        TraversalObjective[] objective = {null};
        Object[] firstAction = {null};
        int[] materials = {-1};
        boolean[] completePriority = {false};
        NamedCrewCrossedEntity[] foreign = {null};
        c.runAtEveryTick(() -> {
            long tick = c.getTick();
            c.assertTrue(named.isAlive() && target.isAlive()
                            && named.getTarget() == target && named.isValidLiveTarget(target),
                    "real original Goal and Survival player must remain live throughout scenario");
            if (selectedAt[0] < 0) {
                if (goal.getDebugSummary().startsWith("terrain PLACE_STEP/WINDUP")) {
                    Object original = NamedCrewBuiltStepHeightRetentionGameTests.field(
                            goal, "pendingAction");
                    c.assertTrue(original != null, "actual AI-selected action cannot be synthetic");
                    BlockPos block = NamedCrewBuiltStepHeightRetentionGameTests.actionPos(
                            original, "blockPos");
                    BlockPos source = NamedCrewBuiltStepHeightRetentionGameTests.actionPos(
                            original, "sourcePos");
                    BlockPos stand = NamedCrewBuiltStepHeightRetentionGameTests.actionPos(
                            original, "standPos");
                    if (stand.equals(block.up()) && stand.getY() == source.getY() + 1
                            && c.getWorld().getBlockState(block).isAir()
                            && named.isOnGround()
                            && NamedCrewBuiltStepHeightRetentionGameTests.hasFootSupport(c, named)) {
                        TraversalObjective task = (TraversalObjective)
                                NamedCrewBuiltStepHeightRetentionGameTests.field(
                                        goal, "pendingConstructionObjective");
                        c.assertTrue(task != null && task.target() == target
                                        && task.kind() == TraversalObjective.Kind.PURSUIT
                                        && task.token() != null
                                        && Boolean.TRUE.equals(
                                                NamedCrewBuiltStepHeightRetentionGameTests.field(
                                                        goal, "plannedRouteReserved")),
                                "real exact pursuit task and route lease are required before scenario");
                        String owned = CrossedTerrainCoordinator.getSharedRouteDebugSummary(
                                named, task.position(), task.token());
                        c.assertTrue(owned.contains("self:PLACE_STEP@" + block.toShortString()),
                                "real coordinator route must own exact mutation: " + owned);
                        action[0] = block.toImmutable();
                        objective[0] = task;
                        selectedAt[0] = tick;
                        materials[0] = named.getBuildBlocksAvailable();
                        firstAction[0] = original;
                        LOGGER.info("NEW_AUTHORITY_TRIGGER kind={} phase=selected tick={} "
                                        + "source={} action={} stand={} budget={} exactRoute={}",
                                mode, tick, source, block, stand, materials[0], owned);
                        if (mode == Boundary.WATER_REPLACES_MUTATION_CELL) {
                            c.getWorld().setBlockState(block, Blocks.WATER.getDefaultState());
                            c.assertTrue(c.getWorld().getBlockState(block).isOf(Blocks.WATER)
                                            && !c.getWorld().getFluidState(block).isEmpty()
                                            && !c.getWorld().getBlockState(block)
                                                    .isSolidBlock(c.getWorld(), block),
                                    "precommit obstruction must be genuine nonsolid flowing water");
                        } else if (mode == Boundary.COMPLETE_REAL_STAIRCASE_OPENED) {
                            createSafePhysicalStaircase(c);
                            c.assertTrue(c.getWorld().getBlockState(block).isAir(),
                                    "real newly opened staircase must not fake occupancy of old cell");
                            Path fresh = CrossedNaturalPathProbe.findFreshPathTo(named, target, 0);
                            boolean complete = fresh != null && fresh.getEnd() != null
                                    && fresh.reachesTarget();
                            boolean entireSafe = complete
                                    && CrossedNavigationHelper.isEntireTerrainSafePath(
                                            named, fresh, named.getMaximumPlannedDrop());
                            LOGGER.info("NEW_AUTHORITY_PATH_DIAGNOSTIC kind={} tick={} "
                                            + "actor={} target={} pathExists={} nodes={} "
                                            + "end={} reaches={} entireSafe={} "
                                            + "oldActionCell={} oldCellAir={}",
                                    mode, tick, named.getPos(), target.getPos(), fresh != null,
                                    fresh == null ? -1 : fresh.getLength(),
                                    fresh == null || fresh.getEnd() == null
                                            ? "none" : fresh.getEnd().getBlockPos(),
                                    complete, entireSafe, block,
                                    c.getWorld().getBlockState(block).isAir());
                            c.assertTrue(complete && entireSafe,
                                    "new actual stone staircase must give a complete, safe "
                                            + "fresh VANILLA path before step cancellation");
                            completePriority[0] = true;
                            LOGGER.info("NEW_AUTHORITY_TRIGGER kind={} phase=actual_safe_path "
                                            + "tick={} nodes={} end={} reaches={} entireSafe=true",
                                    mode, tick, fresh.getLength(),
                                    fresh.getEnd().getBlockPos(), fresh.reachesTarget());
                        } else if (mode == Boundary.COBWEB_OCCUPIES_PASSABLE_STAND) {
                            c.assertTrue(!named.getBoundingBox().intersects(
                                            new net.minecraft.util.math.Box(stand)),
                                    "real actor cannot already occupy selected stand body");
                            c.getWorld().setBlockState(stand, Blocks.COBWEB.getDefaultState());
                            c.assertTrue(c.getWorld().getBlockState(stand).isOf(Blocks.COBWEB)
                                            && !c.getWorld().getBlockState(stand)
                                                    .isSolidBlock(c.getWorld(), stand)
                                            && c.getWorld().getFluidState(stand).isEmpty(),
                                    "obstruction must be actual pass-through COBWEB, "
                                            + "not a repeat of water or solid collision");
                        } else if (mode
                                == Boundary.PERMISSION_DENIED_THEN_FRESHLY_REAUTHORIZED) {
                            c.assertTrue(c.getWorld().getGameRules()
                                            .getBoolean(GameRules.DO_MOB_GRIEFING),
                                    "permission must be TRUE when original genuine step is selected");
                            c.getWorld().getGameRules().get(GameRules.DO_MOB_GRIEFING)
                                    .set(false, c.getWorld().getServer());
                            c.assertTrue(!c.getWorld().getGameRules()
                                            .getBoolean(GameRules.DO_MOB_GRIEFING),
                                    "world permission must physically change to denied");
                        }
                    }
                }
                c.assertTrue(tick < DISCOVER_UNTIL,
                        "fixture did not find a real supported chosen step for " + mode);
                return;
            }

            if (mode == Boundary.WATER_REPLACES_MUTATION_CELL
                    || mode == Boundary.COMPLETE_REAL_STAIRCASE_OPENED
                    || mode == Boundary.COBWEB_OCCUPIES_PASSABLE_STAND) {
                c.assertTrue(!c.getWorld().getBlockState(action[0]).isOf(Blocks.COBBLESTONE),
                        "FIRST WRONG MUTATION: stale step replaced unsafe world/vanilla route");
                c.assertEquals(named.getBuildBlocksAvailable(), materials[0],
                        "stale fluid/complete-route action spent materials after change");
                if (mode == Boundary.WATER_REPLACES_MUTATION_CELL) {
                    c.assertTrue(c.getWorld().getBlockState(action[0]).isOf(Blocks.WATER)
                                    && !c.getWorld().getFluidState(action[0]).isEmpty(),
                            "original liquid action-cell obstruction was not retained");
                } else if (mode == Boundary.COBWEB_OCCUPIES_PASSABLE_STAND) {
                    c.assertTrue(c.getWorld().getBlockState(action[0].up()).isOf(Blocks.COBWEB)
                                    && c.getWorld().getFluidState(action[0].up()).isEmpty(),
                            "passable cobweb stand did not remain a real obstruction");
                }
                if (tick >= selectedAt[0] + 8) {
                    String current = CrossedTerrainCoordinator.getSharedRouteDebugSummary(
                            named, objective[0].position(), objective[0].token());
                    c.assertTrue(!current.contains(
                                    "self:PLACE_STEP@" + action[0].toShortString()),
                            "real stale route still active after new world permission/context: "
                                    + current);
                    c.assertTrue(mode != Boundary.COMPLETE_REAL_STAIRCASE_OPENED
                                    || completePriority[0],
                            "complete-route priority case failed to verify its actual route");
                    LOGGER.info("NEW_AUTHORITY_RESULT pass=true kind={} selected={} "
                                    + "noOldCobble=true noResourceDebit=true oldRouteReleased=true "
                                    + "physicallyVerifiedNewSafeVanilla={}",
                            mode, selectedAt[0], completePriority[0]);
                    named.discard();
                    target.discard();
                    c.complete();
                }
                return;
            }

            if (mode == Boundary.PERMISSION_DENIED_THEN_FRESHLY_REAUTHORIZED) {
                if (phaseAt[0] < 0) {
                    c.assertTrue(!c.getWorld().getBlockState(action[0])
                                            .isOf(Blocks.COBBLESTONE)
                                    && named.getBuildBlocksAvailable() == materials[0]
                                    && !c.getWorld().getGameRules()
                                            .getBoolean(GameRules.DO_MOB_GRIEFING),
                            "world mutation was committed during explicit permission denial");
                    if (tick >= selectedAt[0] + 8) {
                        String previous = CrossedTerrainCoordinator.getSharedRouteDebugSummary(
                                named, objective[0].position(), objective[0].token());
                        c.assertTrue(!previous.contains(
                                        "self:PLACE_STEP@" + action[0].toShortString()),
                                "explicitly revoked old claim remains owned: " + previous);
                        c.getWorld().getGameRules().get(GameRules.DO_MOB_GRIEFING)
                                .set(true, c.getWorld().getServer());
                        phaseAt[0] = tick;
                        LOGGER.info("NEW_AUTHORITY_TRIGGER kind={} phase=permission_restored "
                                        + "tick={} revokedClaim={} originalBudget={} "
                                        + "oldActionCanceled=true",
                                mode, tick, previous, materials[0]);
                    }
                    return;
                }
                c.assertTrue(c.getWorld().getGameRules()
                                .getBoolean(GameRules.DO_MOB_GRIEFING),
                        "reauthorization must remain genuinely enabled");
                if (newAction[0] == null
                        && goal.getDebugSummary().startsWith("terrain PLACE_STEP/WINDUP")) {
                    Object selected = NamedCrewBuiltStepHeightRetentionGameTests.field(
                            goal, "pendingAction");
                    if (selected != null && selected != firstAction[0]) {
                        TraversalObjective task = (TraversalObjective)
                                NamedCrewBuiltStepHeightRetentionGameTests.field(
                                        goal, "pendingConstructionObjective");
                        BlockPos cell = NamedCrewBuiltStepHeightRetentionGameTests.actionPos(
                                selected, "blockPos");
                        c.assertTrue(task != null && task.target() == target
                                        && task.token() != null
                                        && Boolean.TRUE.equals(
                                                NamedCrewBuiltStepHeightRetentionGameTests.field(
                                                        goal, "plannedRouteReserved")),
                                "restored mutation must use FRESH independently selected "
                                        + "task/route, not stale old action");
                        String freshLease = CrossedTerrainCoordinator.getSharedRouteDebugSummary(
                                named, task.position(), task.token());
                        c.assertTrue(freshLease.contains(
                                        "self:PLACE_STEP@" + cell.toShortString()),
                                "restored permission needs genuine new coordinator lease: "
                                        + freshLease);
                        newAction[0] = cell.toImmutable();
                        LOGGER.info("NEW_AUTHORITY_TRIGGER kind={} phase=reauthorized_new_action "
                                        + "tick={} newCell={} newLease={}",
                                mode, tick, cell, freshLease);
                    }
                }
                if (newAction[0] != null
                        && c.getWorld().getBlockState(newAction[0]).isOf(Blocks.COBBLESTONE)) {
                    c.assertEquals(named.getBuildBlocksAvailable(), materials[0] - 1,
                            "new independently authorized physical step must debit ONE block");
                    LOGGER.info("NEW_AUTHORITY_RESULT pass=true kind={} "
                                    + "firstSelected={} permissionRestored={} "
                                    + "newRealAction={} realCobble=true exactDebit=true "
                                    + "oldLeaseCanceled=true",
                            mode, selectedAt[0], phaseAt[0], newAction[0]);
                    c.getWorld().getGameRules().get(GameRules.DO_MOB_GRIEFING)
                            .set(originalMobGriefing == null
                                    ? true : originalMobGriefing, c.getWorld().getServer());
                    named.discard();
                    target.discard();
                    c.complete();
                    return;
                }
                c.assertTrue(tick < phaseAt[0] + 430,
                        "restored permission never yielded a freshly authorized "
                                + "real step under unchanged physically inaccessible player");
                return;
            }

            if (placedAt[0] < 0) {
                if (c.getWorld().getBlockState(action[0]).isOf(Blocks.COBBLESTONE)) {
                    c.assertEquals(named.getBuildBlocksAvailable(), materials[0] - 1,
                            "real first cobblestone must have exact single-material debit");
                    placedAt[0] = tick;
                    if (mode == Boundary.ACTUAL_FRESH_FAILED) {
                        Object at = NamedCrewBuiltStepHeightRetentionGameTests.field(
                                goal, "lastFreshProbeAt");
                        Object probe = NamedCrewBuiltStepHeightRetentionGameTests.field(
                                goal, "lastProbe");
                        long last = ((Number) at).longValue();
                        long now = c.getWorld().getTime();
                        c.assertTrue(last == now
                                        && "FAILED".equals(String.valueOf(probe)),
                                "FIRST WRONG PERMIT: real irreversible placement lacked same-tick "
                                        + "fresh FAILED probe: worldTick=" + now
                                        + " lastFreshAt=" + last + " result=" + probe);
                        LOGGER.info("NEW_AUTHORITY_TRIGGER kind={} phase=actual_commit tick={} "
                                        + "worldTick={} lastFreshAt={} probe={} exactDebit=1",
                                mode, tick, now, last, probe);
                    } else {
                        LOGGER.info("NEW_AUTHORITY_TRIGGER kind={} phase=actual_commit tick={} "
                                        + "cobble={} exactDebit=1",
                                mode, tick, action[0]);
                    }
                }
                c.assertTrue(tick < selectedAt[0] + 35,
                        "original authorized step did not physically commit");
                return;
            }
            c.assertTrue(c.getWorld().getBlockState(action[0]).isOf(Blocks.COBBLESTONE),
                    "already-debited real support disappeared");
            c.assertEquals(named.getBuildBlocksAvailable(), materials[0] - 1,
                    "placed step must not refund or double-debit original building budget");
            if (mode == Boundary.ACTUAL_FRESH_FAILED) {
                if (tick >= placedAt[0] + 4) {
                    LOGGER.info("NEW_AUTHORITY_RESULT pass=true kind={} selected={} "
                                    + "committed={} exactFreshFailed=true exactDebit=true "
                                    + "actualCobble=true",
                            mode, selectedAt[0], placedAt[0]);
                    named.discard();
                    target.discard();
                    c.complete();
                }
                return;
            }

            String old = CrossedTerrainCoordinator.getSharedRouteDebugSummary(
                    named, objective[0].position(), objective[0].token());
            if (phaseAt[0] < 0) {
                if (old.contains("self:COMPLETED@" + action[0].toShortString())) {
                    c.assertTrue(old.contains("cells=1"),
                            "completed owned corridor must contain exactly the physically built cell");
                    phaseAt[0] = tick;
                    foreign[0] = c.spawnEntity(
                            ModEntities.NAMED_CREW_CROSSED, new BlockPos(27, 2, 12));
                    foreign[0].setPersistent();
                    c.assertTrue(foreign[0].isAlive()
                                    && !foreign[0].getUuid().equals(named.getUuid()),
                            "foreign cleanup must use a real independent Named entity");
                    CrossedTerrainCoordinator.releaseActiveRoute(foreign[0]);
                    String after = CrossedTerrainCoordinator.getSharedRouteDebugSummary(
                            named, objective[0].position(), objective[0].token());
                    c.assertTrue(after.contains(
                                    "self:COMPLETED@" + action[0].toShortString())
                                    && after.contains("cells=1"),
                            "foreign cleanup removed actual already-committed corridor: " + after);
                    LOGGER.info("NEW_AUTHORITY_TRIGGER kind={} phase=foreign_complete_release "
                                    + "tick={} committed={} oldCorridor={} preserved={}",
                            mode, tick, placedAt[0], old, after);
                }
                c.assertTrue(tick < placedAt[0] + 40,
                        "no real completed coordinator corridor retained after physical step");
                return;
            }
            c.assertTrue(old.contains("self:COMPLETED@" + action[0].toShortString())
                            && old.contains("cells=1"),
                    "completed physically built corridor vanished before fixed TTL elapsed: " + old);
            if (tick >= phaseAt[0] + 6) {
                LOGGER.info("NEW_AUTHORITY_RESULT pass=true kind={} selected={} "
                                + "committed={} realCompletedCorridor=true "
                                + "independentForeignReleaseSafe=true originalDebit=1",
                        mode, selectedAt[0], placedAt[0]);
                foreign[0].discard();
                named.discard();
                target.discard();
                c.complete();
            }
        });
    }

    /**
     * The physical alternate route is constructed from actual stone support
     * and two-high collision-clearance cells. Nothing fabricates a Path or
     * directly moves the mob; the only native A* used is the fresh result.
     */
    private static void createSafePhysicalStaircase(TestContext c) {
        // Build a genuinely supported, three-block-wide vanilla ascent from
        // actor floor Y2 to player level Y9. A previous one-cell-wide
        // 'staircase' did not produce a COMPLETE native path and thus was an
        // invalid negative-control fixture, not evidence of route preemption.
        // Leave the original selected action at X9/Z7/Y3 fully untouched.
        for (int z = 4; z <= 6; z++) {
            c.setBlockState(new BlockPos(8, 2, z), Blocks.AIR);
            c.setBlockState(new BlockPos(8, 3, z), Blocks.AIR);
            c.setBlockState(new BlockPos(8, 4, z), Blocks.AIR);
        }
        for (int step = 1; step <= 7; step++) {
            int x = 8 + step;
            int feetY = 2 + step;
            for (int z = 4; z <= 6; z++) {
                // Every block in the ascent column is ACTUALLY supported from
                // bedrock and collision-clear in three headroom cells.
                for (int y = 2; y < feetY; y++) {
                    c.setBlockState(new BlockPos(x, y, z), Blocks.STONE);
                }
                for (int y = feetY; y <= feetY + 2; y++) {
                    c.setBlockState(new BlockPos(x, y, z), Blocks.AIR);
                }
            }
        }
        // Physical bridge directly from the final wide stair to the
        // unchanged original Survival player's leaf-supported X14/Z7 cell.
        for (int z = 7; z <= 8; z++) {
            c.setBlockState(new BlockPos(15, 8, z), Blocks.STONE);
            for (int y = 9; y <= 11; y++) {
                c.setBlockState(new BlockPos(15, y, z), Blocks.AIR);
            }
        }
    }
}
