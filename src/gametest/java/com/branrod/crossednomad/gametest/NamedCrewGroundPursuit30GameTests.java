package com.branrod.crossednomad.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import com.branrod.crossednomad.CrossedNomad;
import com.branrod.crossednomad.entity.NamedCrewCrossedEntity;
import com.branrod.crossednomad.entity.ai.CrossedTraversalGoal;
import com.branrod.crossednomad.registry.ModEntities;

import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.Blocks;
import net.minecraft.entity.Entity;
import net.minecraft.entity.MovementType;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.GameMode;

/**
 * Fifteen independent, physical Named Crew pursuit acceptance tests, numbered G01-G15.
 *
 * The target is a real mock Survival player moved with Entity#move and collision, never
 * teleported after initial placement. The Named has its production goals and traverses
 * under its own movement controller. Each completed case logs objective measurements;
 * near-six-block time is reported separately and NEVER substitutes for a passing chase.
 */
public final class NamedCrewGroundPursuit30GameTests implements FabricGameTest {
    private static final String ARENA = "crossed_nomad_gametest:large_empty";

    /** G01: close a sixteen-block initial deficit while the runner keeps moving away. */
    @GameTest(templateName = ARENA, batchId = "pursuit30_g01_long_flat", tickLimit = 400, required = true)
    public void g01LongFlatClosingAgainstWalkingRunner(TestContext c) {
        flat(c);
        run(c, spec("G01_LONG_FLAT", 235).runner(19.5, 2, 7.5).pace(0.055)
                .waypoints(25.0, 7.5).close(11.0, 4.0).travel(12.0, 4.0)
                .near6(18).contact(1).stall(70).noTerrain());
    }

    /** G02: repeated zigzags force live diagonal corrections, not a fixed X-axis pursuit. */
    @GameTest(templateName = ARENA, batchId = "pursuit30_g02_zigzag", tickLimit = 510, required = true)
    public void g02ZigzagCourseTracksChangingLateralTarget(TestContext c) {
        flat(c);
        run(c, spec("G02_ZIGZAG", 390).runner(16.5, 2, 5.5).pace(0.075)
                .waypoints(19.5, 10.5, 22.5, 5.5, 25.0, 9.5)
                .close(8.0, 4.5).travel(11.0, 12.0).near6(15).stall(95).noTerrain()
                .phaseWaypoint(1, 3.5, 3.0, 6)
                .extra((ctx, e) -> ctx.assertTrue(e.waypoints >= 3,
                        "runner must finish three actual zigzag legs: " + e.report())));
    }

    /** G03: a runner turns twice; the pursuer must react and intercept instead of chasing stale X. */
    @GameTest(templateName = ARENA, batchId = "pursuit30_g03_reversal", tickLimit = 540, required = true)
    public void g03RunnerReversalAndReturnCourse(TestContext c) {
        flat(c);
        run(c, spec("G03_DOUBLE_REVERSAL", 440).runner(17.5, 2, 7.5).pace(0.105)
                .waypoints(24.5, 7.5, 7.5, 7.5, 23.5, 7.5)
                .close(8.0, 4.0).travel(10.0, 25.0).near6(22).contact(1).stall(95).noTerrain()
                .phaseWaypoint(1, 5.0, 3.0, 10)
                .extra((ctx, e) -> {
                    ctx.assertTrue(e.waypoints >= 3,
                            "both physical runner reversals must complete: " + e.report());
                    ctx.assertTrue(e.reversedWest >= 2.0 && e.reversedEast >= 2.0
                            && e.actorXAtFirstTurn >= 7.5,
                            "Named must pursue west after the first turn, then east after the second: " + e.report());
                }));
    }

    /** G04: physical ascent across three complete, one-block steps to a moving summit target. */
    @GameTest(templateName = ARENA, batchId = "pursuit30_g04_stairs", tickLimit = 530, required = true)
    public void g04ThreeStepHillMustReachSummit(TestContext c) {
        flat(c);
        raise(c, 10, 13, 2);
        raise(c, 14, 17, 3);
        raise(c, 18, 30, 4);
        run(c, spec("G04_STAIRS_UP", 440).runner(23.0, 5, 7.5).pace(0.05)
                .waypoints(25.0, 7.5, 22.0, 7.5).close(12.0, 4.5)
                .travel(13.0, 2.5).near6(12).stall(100)
                .extra((ctx, e) -> ctx.assertTrue(e.orderedGrounded(
                        step(10, 13.9, 3), step(14, 17.9, 4), step(18, 30, 5)),
                        "Named must land on each of three ascending steps in order: " + e.report())));
    }

    /** G05: five steep stepped climbs require continuous upward pursuit, with no cliff skips. */
    @GameTest(templateName = ARENA, batchId = "pursuit30_g05_steep", tickLimit = 560, required = true)
    public void g05SteepHillFiveRisersSustainsClimb(TestContext c) {
        flat(c);
        raise(c, 9, 11, 2);
        raise(c, 12, 14, 3);
        raise(c, 15, 17, 4);
        raise(c, 18, 20, 5);
        raise(c, 21, 30, 6);
        run(c, spec("G05_STEEP_HILL", 475).runner(24.0, 7, 7.5).pace(0.045)
                .waypoints(26.0, 7.5, 23.0, 7.5).close(12.0, 5.0)
                .travel(15.0, 2.0).near6(9).stall(115)
                .extra((ctx, e) -> ctx.assertTrue(e.orderedGrounded(
                        step(9, 11.9, 3), step(12, 14.9, 4), step(15, 17.9, 5),
                        step(18, 20.9, 6), step(21, 30, 7)),
                        "five actual step landings must precede summit pursuit: " + e.report())));
    }

    /** G06: alternating high/low surface bands test consecutive real jumps and landings. */
    @GameTest(templateName = ARENA, batchId = "pursuit30_g06_jagged", tickLimit = 500, required = true)
    public void g06JaggedAlternatingGroundCloses(TestContext c) {
        flat(c);
        for (int x = 10; x <= 21; x += 4) {
            raise(c, x, x + 1, 2);
        }
        run(c, spec("G06_JAGGED_STEPS", 410).runner(24.0, 2, 7.5).pace(0.055)
                .waypoints(26.0, 7.5, 23.0, 7.5).close(11.0, 4.5)
                .travel(13.0, 2.5).near6(10).stall(100)
                .extra((ctx, e) -> ctx.assertTrue(e.orderedGrounded(
                        step(10, 11.9, 3), step(12, 13.9, 2), step(14, 15.9, 3),
                        step(16, 17.9, 2), step(18, 19.9, 3), step(22, 29, 2)),
                        "must land and recover on alternating high and low surface bands: " + e.report())));
    }

    /** G07: descend four safe one-block drops without falling or abandoning a runner below. */
    @GameTest(templateName = ARENA, batchId = "pursuit30_g07_descent", tickLimit = 510, required = true)
    public void g07LongTerracedDescentStaysSupported(TestContext c) {
        flat(c);
        raise(c, 1, 8, 5);
        raise(c, 9, 12, 4);
        raise(c, 13, 16, 3);
        raise(c, 17, 20, 2);
        run(c, spec("G07_TERRACED_DESCENT", 425).actor(4.5, 6, 7.5)
                .runner(24.0, 2, 7.5).pace(0.055).waypoints(26.0, 7.5, 23.0, 7.5)
                .close(12.0, 4.5).travel(14.0, 2.5).near6(10).stall(105)
                .extra((ctx, e) -> ctx.assertTrue(e.orderedGrounded(
                        step(9, 12.9, 5), step(13, 16.9, 4),
                        step(17, 20.9, 3), step(21, 30, 2)),
                        "descending pursuer must land on all four terraces in order: " + e.report())));
    }

    /** G08: a solid corner blocks direct sight; the Named must walk round its open northern end. */
    @GameTest(templateName = ARENA, batchId = "pursuit30_g08_corner", tickLimit = 510, required = true)
    public void g08SharpBedrockCornerUsesDetour(TestContext c) {
        flat(c);
        guardRails(c);
        wall(c, 12, 12, 3, 9, 2, 6);
        run(c, spec("G08_SHARP_CORNER", 425).runner(22.0, 2, 7.5)
                .pace(0.05).waypoints(25.0, 7.5).close(11.0, 5.0)
                .travel(12.0, 2.5).near6(8).stall(105).noTerrain()
                .extra((ctx, e) -> ctx.assertTrue(e.visited(10.0, 17.0, 9.65, 12.9),
                        "corner must be physically rounded through the northern opening: " + e.report())));
    }

    /** G09: two staggered wall ends demand opposite lateral route choices in one chase. */
    @GameTest(templateName = ARENA, batchId = "pursuit30_g09_slalom", tickLimit = 590, required = true)
    public void g09SlalomDetoursAroundAlternatingWalls(TestContext c) {
        flat(c);
        guardRails(c);
        wall(c, 10, 10, 3, 9, 2, 6);
        wall(c, 19, 19, 6, 12, 2, 6);
        run(c, spec("G09_SLALOM_WALLS", 500).runner(25.0, 2, 7.5).pace(0.045)
                .waypoints(26.0, 7.5, 24.0, 7.5).close(13.0, 5.0)
                .travel(17.0, 1.5).near6(8).stall(125).noTerrain()
                .extra((ctx, e) -> ctx.assertTrue(e.orderedSlalomWallCrossings(),
                        "both opposed walls must be crossed in order, north of the first, "
                                + "south of the second, with supported far-side exit: " + e.report())));
    }

    /** G10: headroom is exactly two blocks; the pursuer must pass inside a low tunnel. */
    @GameTest(templateName = ARENA, batchId = "pursuit30_g10_low_roof", tickLimit = 500, required = true)
    public void g10LowCeilingChasePassesInsideTunnel(TestContext c) {
        flat(c);
        guardRails(c);
        wall(c, 9, 9, 3, 5, 2, 6);
        wall(c, 9, 9, 9, 12, 2, 6);
        wall(c, 10, 20, 5, 5, 2, 6);
        wall(c, 10, 20, 9, 9, 2, 6);
        for (int x = 9; x <= 20; x++) {
            for (int z = 6; z <= 8; z++) {
                c.setBlockState(new BlockPos(x, 4, z), Blocks.BEDROCK);
            }
        }
        run(c, spec("G10_LOW_CEILING", 405).runner(23.0, 2, 7.5).pace(0.05)
                .waypoints(25.0, 7.5, 23.0, 7.5).close(11.0, 4.5)
                .travel(13.0, 1.5).near6(10).contact(1).stall(100).noTerrain()
                .extra((ctx, e) -> ctx.assertTrue(e.orderedTunnelPassage(),
                        "Named must physically traverse the low-roof passage from its near entrance "
                                + "to its exit: " + e.report())));
    }

    /** G11: sideways target cut after an advance requires a real diagonal interception. */
    @GameTest(templateName = ARENA, batchId = "pursuit30_g11_sidecut", tickLimit = 540, required = true)
    public void g11LateralSideCutAndDiagonalInterception(TestContext c) {
        flat(c);
        run(c, spec("G11_LATERAL_CUT", 450).runner(20.0, 2, 4.5).pace(0.065)
                .waypoints(23.5, 4.5, 23.5, 11.5, 17.5, 11.5, 20.0, 7.5)
                .close(11.0, 4.5).travel(11.0, 15.0).near6(10).contact(1).stall(90).noTerrain()
                .phaseWaypoint(2, 3.0, 2.0, 6)
                .extra((ctx, e) -> ctx.assertTrue(e.waypoints >= 4 && e.visited(10.0, 29.0, 8.6, 12.9),
                        "pursuer must physically cut across the target's northward run: " + e.report())));
    }

    /** G12: a wall appears mid-chase; route regeneration must find its intact walkaround. */
    @GameTest(templateName = ARENA, batchId = "pursuit30_g12_dynamic_wall", tickLimit = 540, required = true)
    public void g12FreshWallMidChaseForcesNewSafePath(TestContext c) {
        flat(c);
        guardRails(c);
        run(c, spec("G12_DYNAMIC_WALL", 450).runner(23.0, 2, 7.5).pace(0.06)
                .waypoints(26.0, 7.5, 23.0, 7.5).close(11.0, 5.0)
                .travel(12.0, 2.5).near6(8).stall(115).noTerrain()
                .phaseTick(24, 6.0, 4.0, 6)
                .atTick(24, ctx -> wall(ctx, 12, 12, 3, 9, 2, 6))
                .extra((ctx, e) -> ctx.assertTrue(e.visitedSince(24, 10.0, 18.0, 9.65, 12.9)
                        && ctx.getBlockState(new BlockPos(12, 2, 7)).isOf(Blocks.BEDROCK)
                        && e.traversal.getFreshProbeCount() >= 2,
                        "physically round the still-intact inserted wall AFTER insertion: " + e.report())));
    }

    /** G13: wait for a blocked route, then pursue through the physical gate once it opens. */
    @GameTest(templateName = ARENA, batchId = "pursuit30_g13_gate", tickLimit = 570, required = true)
    public void g13BlockedGateOpeningAllowsPhysicalRouteRecovery(TestContext c) {
        flat(c);
        guardRails(c);
        // Seal BOTH outer ends. Previously the Named could run around the
        // unopened gate through x < 1, outside the actual supported arena.
        // With a full perimeter, the opened aperture is the only legal route.
        wall(c, 1, 1, 2, 13, 2, 6);
        wall(c, 30, 30, 2, 13, 2, 6);
        wall(c, 12, 12, 3, 12, 2, 6);
        run(c, spec("G13_OPENING_GATE", 475).runner(23.0, 2, 7.5).pace(0.045)
                .waypoints(25.0, 7.5, 23.0, 7.5).close(12.0, 4.5)
                .travel(13.0, 1.5).near6(12).contact(1).stall(105).ignoreStallUntil(97).noTerrain()
                .phaseTick(85, 7.0, 4.0, 8)
                .atTick(85, ctx -> {
                    for (int y = 2; y <= 5; y++) {
                        ctx.setBlockState(new BlockPos(12, y, 7), Blocks.AIR);
                    }
                })
                .extra((ctx, e) -> ctx.assertTrue(e.visitedSince(85, 11.6, 13.4, 6.1, 8.9)
                        && e.visitedSince(85, 14.0, 29.0, 6.0, 9.0)
                        && ctx.getBlockState(new BlockPos(12, 2, 7)).isAir(),
                        "must physically pass through the opened gate and reach far side: " + e.report())));
    }

    /** G14: short unsupported cut must be crossed physically by a safe landed jump. */
    @GameTest(templateName = ARENA, batchId = "pursuit30_g14_gap", tickLimit = 560, required = true)
    public void g14OneBlockElevatedGapRequiresSafePhysicalCrossing(TestContext c) {
        flat(c);
        raise(c, 1, 30, 7);
        for (int z = 2; z <= 13; z++) {
            // Clear the entire elevated column: retaining stone at Y6 would
            // silently turn this test into an ordinary one-block step-down.
            for (int y = 2; y <= 7; y++) {
                c.setBlockState(new BlockPos(12, y, z), Blocks.AIR);
            }
        }
        run(c, spec("G14_ELEVATED_GAP", 470).actor(4.5, 8, 7.5)
                .runner(23.0, 8, 7.5).pace(0.048)
                .waypoints(25.0, 7.5, 23.0, 7.5).close(11.0, 4.7)
                .travel(13.0, 1.5).near6(10).stall(115).safeFloor(7.5).noTerrain()
                .extra((ctx, e) -> ctx.assertTrue(e.orderedGapCrossing(),
                        "must leave source grounded, pass unsupported void airborne, land on far bank: "
                                + e.report())));
    }

    /** G15: sustained pursuit over many course changes must keep closing and avoid long stalls. */
    @GameTest(templateName = ARENA, batchId = "pursuit30_g15_sustained", tickLimit = 600, required = true)
    public void g15SustainedLoopingTargetCourseStaysOnTail(TestContext c) {
        flat(c);
        run(c, spec("G15_SUSTAINED_COURSE", 510).runner(17.0, 2, 7.5).pace(0.085)
                .waypoints(25.0, 7.5, 25.0, 11.5, 17.0, 11.5,
                        17.0, 4.5, 24.0, 4.5, 24.0, 8.5)
                .close(8.0, 4.5).travel(19.0, 27.0).near6(45).contact(1).stall(90).noTerrain()
                .sustainedCourse()
                // The Named can already be within reach at this turn. Require
                // 4 blocks of ACTOR-driven follow-through, supported checkpoints
                // through the course, and signed rolling closing instead of
                // an impossible 4-block reduction from an already tiny gap.
                .phaseWaypoint(2, 0.0, 4.0, 12)
                .extra((ctx, e) -> ctx.assertTrue(e.waypoints >= 6
                                && e.actorPath >= 30.0 && e.sustainedStageCheckpoints() >= 5,
                        "Named must physically follow at least five moving-runner course stages, "
                                + "not merely take a large straight-line shortcut: " + e.report())));
    }

    /**
     * A second, late interception must follow a genuine escape from first contact.
     * A temporary bedrock gate holds the Named on the west bank while the mock
     * Survival runner physically runs east. Reopening it tests fresh pursuit of
     * the SAME player, rather than crediting a close-range stationary pursuer.
     * This is separate from the 30-case evidence batch by design.
     */
    @GameTest(templateName = ARENA, batchId = "named_crew_late_runner_reescape",
            tickLimit = 590, required = true)
    public void lateRunnerReEscapeMustProduceNewPhysicalInterception(TestContext c) {
        flat(c);
        guardRails(c);
        wall(c, 1, 1, 2, 13, 2, 7);
        wall(c, 30, 30, 2, 13, 2, 7);
        wall(c, 13, 13, 3, 12, 2, 7);
        for (int y = 2; y <= 7; y++) {
            c.setBlockState(new BlockPos(13, y, 7), Blocks.AIR);
        }

        PlayerEntity runner = c.createMockPlayer(GameMode.SURVIVAL);
        NamedCrewCrossedEntity created = null;
        try {
            runner.refreshPositionAndAngles(c.getAbsolute(new Vec3d(14.5, 2, 7.5)), 0, 0);
            runner.setInvulnerable(true);
            runner.setOnGround(true);
            created = c.spawnEntity(ModEntities.NAMED_CREW_CROSSED, new BlockPos(4, 2, 7));
            GameTestEntityAccess.restoreDefaultGoals(created);
            GameTestEntityAccess.clearTargetGoals(created);
            created.refreshPositionAndAngles(c.getAbsolute(new Vec3d(4.5, 2, 7.5)), -90, 0);
            created.setPersistent();
            created.setOnGround(true);
            created.refreshBuildBlockBudget();
            created.setTarget(runner);
        } catch (RuntimeException | Error failure) {
            if (created != null) created.discard();
            runner.discard();
            throw failure;
        }

        final NamedCrewCrossedEntity named = created;
        final LateEscapeEvidence e = new LateEscapeEvidence(named.getPos(), runner.getPos());
        final CrossedTraversalGoal traversal = named.getTraversalGoal();
        c.runAtEveryTick(() -> {
            try {
                int tick = (int) c.getTick();
                if (e.contactTick >= 0) {
                    // The only runner input after spawn is collision-limited SELF motion.
                    double runnerX = c.getRelative(runner.getPos()).x;
                    if (runnerX >= 27.5D) e.eastbound = false;
                    if (runnerX <= 25.0D) e.eastbound = true;
                    runner.move(MovementType.SELF,
                            new Vec3d(e.eastbound ? 0.09D : -0.09D, -0.08D, 0.0D));
                } else {
                    runner.move(MovementType.SELF, new Vec3d(0.0D, -0.08D, 0.0D));
                }

                Vec3d actor = named.getPos();
                Vec3d player = runner.getPos();
                Vec3d actorLocal = c.getRelative(actor);
                Vec3d runnerLocal = c.getRelative(player);
                double actorStep = actor.distanceTo(e.previousActor);
                double runnerStep = player.distanceTo(e.previousRunner);
                double runnerHorizontal = Math.hypot(player.x - e.previousRunner.x,
                        player.z - e.previousRunner.z);
                double gap = actor.distanceTo(player);
                boolean actorSupported = hasFooting(c, named);

                lateEscapeExpect(c, named.isAlive() && !named.isRemoved()
                                && runner.isAlive() && !runner.isRemoved()
                                && named.getTarget() == runner && named.isValidLiveTarget(runner),
                        "live Survival target identity or entity was lost", e);
                lateEscapeExpect(c, actorStep <= 1.15D && runnerStep <= 0.20D
                                && !embeddedInBlocks(c, named) && !embeddedInBlocks(c, runner)
                                && (!named.isOnGround() || actorSupported)
                                && runner.isOnGround() && hasFooting(c, runner)
                                && actorLocal.x >= 1.0D && actorLocal.x <= 31.0D
                                && actorLocal.z >= 1.0D && actorLocal.z <= 14.0D
                                && actorLocal.y >= 1.7D && actorLocal.y <= 14.2D
                                && runnerLocal.x >= 1.0D && runnerLocal.x <= 29.0D
                                && Math.abs(runnerLocal.y - 2.0D) <= 0.1D,
                        "unsafe terrain contact, unsupported foot, or impossible displacement", e);
                lateEscapeExpect(c, traversal.getConstructionStarts() == 0
                                && traversal.getBreachStarts() == 0,
                        "gate chase took an unnecessary terrain action", e);

                if (gap <= 6.0D) e.nearSix++;
                if (e.contactTick >= 0) {
                    e.runnerTravelAfterContact += runnerHorizontal;
                    e.maxGapAfterContact = Math.max(e.maxGapAfterContact, gap);
                    if (e.escapeTick >= 0 && gap <= 6.0D) e.nearSixAfterEscape++;
                }
                if (gap > 3.0D && actorStep < 0.025D) {
                    e.stallTicks++;
                } else {
                    e.stallTicks = 0;
                }
                e.maxStall = Math.max(e.maxStall, e.stallTicks);
                lateEscapeExpect(c, e.maxStall <= 115,
                        "stationary pursuit exceeded the bounded gate wait", e);

                if (e.contactTick < 0) {
                    if (gap <= 2.2D) {
                        // Close only when the real Named and runner straddle the
                        // empty aperture; never place a wall into either body.
                        lateEscapeExpect(c, actorLocal.x <= 12.65D
                                        && runnerLocal.x >= 14.4D
                                        && named.getBoundingBox().maxX
                                                < c.getAbsolutePos(new BlockPos(13, 2, 7)).getX() - 0.01D
                                        && runner.getBoundingBox().minX
                                                > c.getAbsolutePos(new BlockPos(14, 2, 7)).getX() + 0.01D,
                                "first contact did not occur on opposite sides of the aperture", e);
                        e.contactTick = tick;
                        for (int y = 2; y <= 7; y++) {
                            c.setBlockState(new BlockPos(13, y, 7), Blocks.BEDROCK);
                        }
                        CrossedNomad.LOGGER.info("PURSUIT_LATE_ESCAPE event=INITIAL_CONTACT tick={} gap={}", tick, gap);
                    }
                    lateEscapeExpect(c, tick <= 130,
                            "Named never established the required first physical contact", e);
                } else {
                    if (e.escapeTick < 0 && gap >= 5.0D
                            && e.runnerTravelAfterContact >= 3.0D) {
                        e.escapeTick = tick;
                        CrossedNomad.LOGGER.info("PURSUIT_LATE_ESCAPE event=REAL_ESCAPE tick={} gap={} runnerTravel={}",
                                tick, gap, e.runnerTravelAfterContact);
                    }
                    if (e.reopenedTick < 0 && tick == e.contactTick + 95) {
                        lateEscapeExpect(c, e.escapeTick >= 0 && gap >= 5.0D
                                        && e.runnerTravelAfterContact >= 6.0D
                                        && actorLocal.x < 13.0D,
                                "runner did not physically escape and stay across the blocked gate", e);
                        for (int y = 2; y <= 7; y++) {
                            c.setBlockState(new BlockPos(13, y, 7), Blocks.AIR);
                        }
                        e.reopenedTick = tick;
                        e.actorAtReopen = actor;
                        e.openingGap = gap;
                        CrossedNomad.LOGGER.info("PURSUIT_LATE_ESCAPE event=GATE_REOPEN tick={} gap={}", tick, gap);
                    }
                    if (e.reopenedTick >= 0) {
                        e.actorTravelAfterOpen += Math.hypot(actor.x - e.previousActor.x,
                                actor.z - e.previousActor.z);
                        e.runnerTravelAfterOpen += runnerHorizontal;
                        e.bestGapAfterOpen = Math.min(e.bestGapAfterOpen, gap);
                        e.bestActorGainAfterOpen = Math.max(e.bestActorGainAfterOpen,
                                e.actorAtReopen.distanceTo(player) - gap);
                        if (runnerHorizontal >= 0.05D) e.runnerActiveAfterOpen++;
                        if (actorLocal.x >= 14.3D && named.isOnGround() && actorSupported) {
                            e.crossedOpenGate = true;
                        }
                        if (tick >= e.reopenedTick + 30 && gap > 3.0D && actorStep < 0.025D) {
                            e.openStallTicks++;
                        } else {
                            e.openStallTicks = 0;
                        }
                        e.maxOpenStall = Math.max(e.maxOpenStall, e.openStallTicks);
                        lateEscapeExpect(c, e.maxOpenStall <= 35,
                                "Named stalled after the opened gate while runner was distant", e);
                        if (e.recontactTick < 0 && tick > e.reopenedTick && gap <= 2.2D
                                && e.actorTravelAfterOpen >= 6.0D
                                && e.runnerTravelAfterOpen >= 3.0D
                                && e.bestActorGainAfterOpen >= 5.0D
                                && e.crossedOpenGate) {
                            e.recontactTick = tick;
                            CrossedNomad.LOGGER.info("PURSUIT_LATE_ESCAPE event=REINTERCEPT tick={} gap={} actorGain={}",
                                    tick, gap, e.bestActorGainAfterOpen);
                        }
                        lateEscapeExpect(c, e.recontactTick >= 0 || tick < e.reopenedTick + 150,
                                "no second actor-driven physical interception within 150 ticks", e);
                        if (e.recontactTick >= 0 && tick >= e.recontactTick + 20) {
                            lateEscapeExpect(c, gap <= 3.2D && e.openingGap - e.bestGapAfterOpen >= 5.0D
                                            && e.actorTravelAfterOpen >= 8.0D
                                            && e.runnerTravelAfterOpen >= 5.0D
                                            && e.runnerActiveAfterOpen >= 35
                                            && e.nearSixAfterEscape >= 12,
                                    "second chase did not maintain moving-runner contact", e);
                            CrossedNomad.LOGGER.info("PURSUIT_LATE_ESCAPE_RESULT pass=true {}", e.report());
                            named.discard();
                            runner.discard();
                            c.complete();
                            return;
                        }
                    }
                }
                if (tick % 20 == 0) {
                    CrossedNomad.LOGGER.info("PURSUIT_LATE_ESCAPE_TRACE tick={} actor={} runner={} gap={} near6={} {}",
                            tick, actorLocal, runnerLocal, gap, e.nearSix, e.report());
                }
                e.previousActor = actor;
                e.previousRunner = player;
            } catch (RuntimeException | AssertionError failure) {
                CrossedNomad.LOGGER.error("PURSUIT_LATE_ESCAPE_FAIL reason={} {}",
                        failure.getMessage(), e.report());
                try { named.discard(); } finally { runner.discard(); }
                throw failure;
            }
        });
    }

    private static void lateEscapeExpect(TestContext c, boolean condition,
            String reason, LateEscapeEvidence e) {
        if (!condition) c.throwGameTestException(reason + ": " + e.report());
    }

    private static final class LateEscapeEvidence {
        Vec3d previousActor;
        Vec3d previousRunner;
        Vec3d actorAtReopen;
        int contactTick = -1, escapeTick = -1, reopenedTick = -1, recontactTick = -1;
        int nearSix, nearSixAfterEscape, stallTicks, maxStall, openStallTicks, maxOpenStall;
        int runnerActiveAfterOpen;
        double runnerTravelAfterContact, maxGapAfterContact, openingGap;
        double actorTravelAfterOpen, runnerTravelAfterOpen, bestActorGainAfterOpen;
        double bestGapAfterOpen = Double.POSITIVE_INFINITY;
        boolean eastbound = true, crossedOpenGate;

        LateEscapeEvidence(Vec3d actor, Vec3d runner) {
            previousActor = actor;
            previousRunner = runner;
        }

        String report() {
            return "contact=" + contactTick + " escaped=" + escapeTick
                    + " opened=" + reopenedTick + " recontact=" + recontactTick
                    + " near6=" + nearSix + " postEscapeNear6=" + nearSixAfterEscape
                    + " maxEscapeGap=" + maxGapAfterContact
                    + " releaseGap=" + openingGap + " bestPostGap=" + bestGapAfterOpen
                    + " actorGain=" + bestActorGainAfterOpen
                    + " postActorTravel=" + actorTravelAfterOpen
                    + " postRunnerTravel=" + runnerTravelAfterOpen
                    + " runnerActive=" + runnerActiveAfterOpen
                    + " gateCrossed=" + crossedOpenGate
                    + " maxStall=" + maxStall + " maxOpenStall=" + maxOpenStall;
        }
    }

    private static Spec spec(String id, int endTick) {
        return new Spec(id, endTick);
    }

    private static StepCheck step(double minX, double maxX, double feetY) {
        return new StepCheck(minX, maxX, feetY);
    }

    /** Builds an isolated 30x12 wide walkable arena backed by bedrock beneath the stone. */
    private static void flat(TestContext c) {
        for (int x = 1; x <= 30; x++) {
            for (int z = 2; z <= 13; z++) {
                c.setBlockState(new BlockPos(x, 0, z), Blocks.BEDROCK);
                c.setBlockState(new BlockPos(x, 1, z), Blocks.STONE);
            }
        }
    }

    /** Raises contiguous full-solid terrain rather than teleporting an actor up a slope. */
    private static void raise(TestContext c, int firstX, int lastX, int topY) {
        for (int x = firstX; x <= lastX; x++) {
            for (int z = 2; z <= 13; z++) {
                for (int y = 2; y <= topY; y++) {
                    c.setBlockState(new BlockPos(x, y, z), Blocks.STONE);
                }
            }
        }
    }

    private static void guardRails(TestContext c) {
        wall(c, 1, 30, 2, 2, 2, 6);
        wall(c, 1, 30, 13, 13, 2, 6);
    }

    private static void wall(TestContext c, int x1, int x2, int z1, int z2, int y1, int y2) {
        for (int x = x1; x <= x2; x++) {
            for (int z = z1; z <= z2; z++) {
                for (int y = y1; y <= y2; y++) {
                    c.setBlockState(new BlockPos(x, y, z), Blocks.BEDROCK);
                }
            }
        }
    }

    private static void run(TestContext c, Spec s) {
        PlayerEntity runner = c.createMockPlayer(GameMode.SURVIVAL);
        NamedCrewCrossedEntity createdNamed = null;
        try {
            runner.refreshPositionAndAngles(c.getAbsolute(new Vec3d(s.runnerX, s.runnerY, s.runnerZ)), 0, 0);
            runner.setInvulnerable(true);
            runner.setOnGround(true);
            createdNamed = c.spawnEntity(ModEntities.NAMED_CREW_CROSSED,
                    new BlockPos((int) s.actorX, (int) s.actorY, (int) s.actorZ));
            GameTestEntityAccess.restoreDefaultGoals(createdNamed);
            GameTestEntityAccess.clearTargetGoals(createdNamed);
            createdNamed.refreshPositionAndAngles(c.getAbsolute(
                    new Vec3d(s.actorX, s.actorY, s.actorZ)), -90, 0);
            createdNamed.setPersistent();
            createdNamed.setOnGround(true);
            createdNamed.refreshBuildBlockBudget();
            createdNamed.setTarget(runner);
        } catch (RuntimeException | Error failure) {
            CrossedNomad.LOGGER.error("PURSUIT30_FAIL id={} setup={}", s.id, failure.toString());
            try {
                if (createdNamed != null) { createdNamed.discard(); }
            } finally {
                runner.discard();
            }
            throw failure;
        }
        final NamedCrewCrossedEntity named = createdNamed;
        final CrossedTraversalGoal traversal;
        final Evidence e;
        final RunnerMotion motion;
        try {
            traversal = named.getTraversalGoal();
            e = new Evidence(s.id, named.getPos(), runner.getPos(),
                    c.getRelative(named.getPos()).y, traversal);
            List<Vec3d> absoluteWaypoints = new ArrayList<>();
            for (Vec3d localWaypoint : s.points) {
                absoluteWaypoints.add(c.getAbsolute(localWaypoint));
            }
            motion = new RunnerMotion(runner.getPos(), absoluteWaypoints, s.speed);
        } catch (RuntimeException | Error failure) {
            CrossedNomad.LOGGER.error("PURSUIT30_FAIL id={} fixture-setup={}",
                    s.id, failure.toString());
            try {
                named.discard();
            } finally {
                runner.discard();
            }
            throw failure;
        }
        c.runAtEveryTick(() -> {
            try {
                long tick = c.getTick();
                if (tick > s.endTick) {
                    return;
                }
                if (tick == s.changeTick && s.change != null) {
                    if ("G12_DYNAMIC_WALL".equals(s.id)) {
                        double actorX = c.getRelative(named.getPos()).x;
                        expect(c, actorX < 11.35D,
                                "live wall insertion must not intersect or spawn behind the moving Named", e);
                    }
                    s.change.accept(c);
                }
                motion.advance(runner);
                e.sample(c, named, runner, motion.completed, tick, s);
                expect(c, named.isAlive() && !named.isRemoved() && named.getTarget() == runner,
                        "actual Named pursuit lost its valid target", e);
                expect(c, runner.isAlive() && !runner.isRemoved(),
                        "the physically moving target died or was removed", e);
                expect(c, e.safe && e.longestMobStep <= 1.15 && e.longestRunnerStep <= 0.20,
                        "nonphysical step, lost support, or unsafe fall", e);
                expect(c, e.maxStall <= s.stallLimit,
                        "prolonged pursuit stall while farther than six blocks", e);
                expect(c, e.maxRunnerStill <= 12 && e.runnerLastMoveTick >= tick - 12,
                        "physically scripted runner became motionless or blocked", e);
                if (s.noTerrain) {
                    expect(c, traversal.getConstructionStarts() == 0 && traversal.getBreachStarts() == 0,
                            "complete physical route lost to unnecessary terrain mutation", e);
                }
                if (tick == s.endTick) {
                    e.finalDistance = named.getPos().distanceTo(runner.getPos());
                    expect(c, e.initialDistance - e.closest >= s.minClosing
                            && e.closest <= s.closeWithin, "insufficient physical closing/interception", e);
                    if (!s.sustainedCourse) {
                        expect(c, named.getPos().distanceTo(e.actorStart) >= s.minDisplacement
                                && e.actorPath >= s.minDisplacement * 1.05,
                                "Named did not physically traverse the required distance", e);
                    } else {
                        expect(c, e.actorPath >= 30.0D && e.sustainedStageCheckpoints() >= 5
                                && e.initialDistance - e.closest >= s.minClosing
                                && e.lateNearSix >= s.endTick / 20,
                                "sustained multi-stage chase failed physical checkpoints or closing", e);
                    }
                    expect(c, e.finalDistance <= s.maxFinal,
                            "Named did not finish near the still-moving target", e);
                    expect(c, e.runnerPath >= s.minRunnerPath,
                            "runner failed to travel through collision-limited movement", e);
                    expect(c, e.near6Samples >= s.minNear6 && e.lateNearSix >= s.endTick / 20,
                            "too little actual close pursuit, including the final quarter", e);
                    expect(c, e.contactSamples >= s.minContactSamples,
                            "required physical contact-range interception did not happen", e);
                    expect(c, e.lowY >= s.safeFeetY, "Named fell below safe supported ground", e);
                    expect(c, e.productiveWindows >= 2 && e.bestWindowActorGain >= 1.5D
                            && e.bestWindowNetClosing >= 0.8D,
                            "no sustained 40-tick rolling chase closure despite total movement", e);
                    int quarterTicks = s.endTick - s.endTick * 3 / 4 + 1;
                    boolean lateClosing = e.lateActorPath >= Math.max(2.0D,
                            s.speed * quarterTicks * 0.35D)
                            && e.lateActorActiveTicks >= quarterTicks / 4;
                    boolean holdingContact = e.lateContactSamples >= quarterTicks * 0.70D
                            && e.lateNearSix >= quarterTicks * 0.90D;
                    expect(c, e.maxLateOutOfReachIdle <= 12 && (lateClosing || holdingContact),
                            "Named neither kept moving on an escaping runner nor held sustained "
                                    + "physical contact in the final quarter", e);
                    expect(c, e.lateRunnerActiveTicks >= quarterTicks * 3 / 4
                            && e.lateRunnerPath >= s.speed * quarterTicks * 0.55D
                            && e.last20RunnerPath >= s.speed * 10.0D
                            && e.runnerLastMoveTick >= s.endTick - 2,
                            "runner failed to keep physically moving through the last quarter and final ticks", e);
                    if (s.phaseWaypoint > 0 || s.phaseTick >= 0) {
                        // The phase may start when the mob is already touching
                        // the moving runner. Requiring a 5-block gap reduction
                        // from a 1-block initial gap is physically impossible.
                        // Preserve the full Named-driven gain requirement and
                        // signed closing whenever the starting gap permits it.
                        double feasiblePhaseClosing = Math.min(s.minPhaseClosing,
                                Math.max(0.0D, e.phaseInitialDistance - 2.2D));
                        expect(c, e.phaseStarted
                                && e.phaseInitialDistance - e.phaseBestDistance >= feasiblePhaseClosing
                                && e.phaseBestActorGain >= s.minPhaseActorGain
                                && e.phaseNearSix >= s.minPhaseNear6,
                                "no phase-specific Named-driven closing after the target/route change", e);
                    }
                    if (s.extra != null) {
                        s.extra.verify(c, e);
                    }
                    CrossedNomad.LOGGER.info("PURSUIT30_RESULT pass=true {}", e.report());
                    named.discard();
                    runner.discard();
                    c.complete();
                }
            } catch (RuntimeException | AssertionError failure) {
                // GameTest's own failure cleanup does not necessarily discard mock Players.
                // Log the exact objective metrics before removing both entities, then keep
                // the original throwable so this individual GameTest unmistakably fails.
                CrossedNomad.LOGGER.error("PURSUIT30_FAIL reason={} {}", failure.getMessage(), e.report());
                try {
                    named.discard();
                } finally {
                    runner.discard();
                }
                throw failure;
            }
        });
    }

    /** Avoid formatting dozens of metrics on every ordinary passing tick. */
    private static void expect(TestContext c, boolean condition, String reason, Evidence e) {
        if (!condition) {
            c.throwGameTestException(reason + ": " + e.report());
        }
    }

    private static boolean hasFooting(TestContext c, Entity entity) {
        Box body = entity.getBoundingBox();
        // An actual COLLISION SHAPE must intersect the horizontal footprint
        // immediately below the feet. A block-center/isAir probe incorrectly
        // rejects legitimate ledge straddling and treats non-solid blocks as
        // valid support.
        Box belowFeet = new Box(body.minX + 0.015D, body.minY - 0.14D,
                body.minZ + 0.015D, body.maxX - 0.015D,
                body.minY - 0.012D, body.maxZ - 0.015D);
        return c.getWorld().getBlockCollisions(entity, belowFeet).iterator().hasNext();
    }

    private static boolean hasSafeOneBlockLandingBelow(TestContext c, Entity entity) {
        Box body = entity.getBoundingBox();
        // A falling or temporarily stale-onGround mob on a one-block descent
        // may still have a real landing one block lower. The predicate must
        // never apply to an arbitrarily deep unsupported void.
        Box belowFeet = new Box(body.minX + 0.015D, body.minY - 1.20D,
                body.minZ + 0.015D, body.maxX - 0.015D,
                body.minY - 0.14D, body.maxZ - 0.015D);
        return c.getWorld().getBlockCollisions(entity, belowFeet).iterator().hasNext();
    }

    private static boolean embeddedInBlocks(TestContext c, Entity entity) {
        return c.getWorld().getBlockCollisions(entity,
                entity.getBoundingBox().contract(0.015D)).iterator().hasNext();
    }

    private static final class RunnerMotion {
        private final List<Vec3d> points;
        private final double speed;
        private final Vec3d patrolEnd;
        private final Vec3d patrolStart;
        private int completed;
        private boolean towardStart = true;

        private RunnerMotion(Vec3d initial, List<Vec3d> points, double speed) {
            this.points = points;
            this.speed = speed;
            if (points.isEmpty()) {
                throw new IllegalArgumentException("every runner needs an original physical course");
            }
            patrolEnd = points.get(points.size() - 1);
            Vec3d prior = points.size() > 1 ? points.get(points.size() - 2) : initial;
            Vec3d lastLeg = patrolEnd.subtract(prior);
            if (lastLeg.horizontalLengthSquared() < 1.0D) {
                throw new IllegalArgumentException("last runner course segment must have meaningful length");
            }
            double patrolLength = Math.min(3.0D, lastLeg.horizontalLength());
            patrolStart = patrolEnd.subtract(lastLeg.normalize().multiply(patrolLength));
        }

        private void advance(PlayerEntity target) {
            // Every runner keeps patrolling a supported 3-block stretch after its
            // original waypoints. No finite-path freeze can create a fake catch.
            Vec3d goal = completed < points.size() ? points.get(completed)
                    : towardStart ? patrolStart : patrolEnd;
            Vec3d current = target.getPos();
            double dx = goal.x - current.x;
            double dz = goal.z - current.z;
            double remaining = Math.hypot(dx, dz);
            if (remaining <= 0.09D) {
                turnOrAdvance();
                return;
            }
            double step = Math.min(remaining, speed);
            // A slight downward collision probe lets actual block geometry establish
            // onGround without manually asserting fake contact on every move.
            target.move(MovementType.SELF, new Vec3d(dx / remaining * step, -0.08D,
                    dz / remaining * step));
            if (target.getPos().squaredDistanceTo(goal.x, target.getY(), goal.z) <= 0.09D * 0.09D) {
                turnOrAdvance();
            }
        }

        private void turnOrAdvance() {
            if (completed < points.size()) {
                completed++;
            } else {
                towardStart = !towardStart;
            }
        }
    }

    @FunctionalInterface
    private interface ExtraCheck {
        void verify(TestContext context, Evidence evidence);
    }

    private static final class Spec {
        final String id;
        final int endTick;
        final List<Vec3d> points = new ArrayList<>();
        double actorX = 4.5, actorY = 2.0, actorZ = 7.5;
        double runnerX = 22.5, runnerY = 2.0, runnerZ = 7.5;
        double speed = 0.06, minClosing = 10, closeWithin = 5, minDisplacement = 8;
        double minRunnerPath = 1.0, maxFinal = 6.0, safeFeetY = 1.7;
        double minPhaseClosing, minPhaseActorGain;
        int minNear6 = 8, minContactSamples = 0, stallLimit = 100, ignoreStallBefore = 12;
        int changeTick = -1, phaseWaypoint = -1, phaseTick = -1, minPhaseNear6;
        boolean noTerrain, sustainedCourse;
        Consumer<TestContext> change;
        ExtraCheck extra;

        private Spec(String id, int endTick) { this.id = id; this.endTick = endTick; }
        Spec actor(double x, double y, double z) { actorX=x; actorY=y; actorZ=z; return this; }
        Spec runner(double x, double y, double z) { runnerX=x; runnerY=y; runnerZ=z; return this; }
        Spec pace(double value) { speed=value; return this; }
        Spec waypoints(double... xz) {
            if (xz.length % 2 != 0) { throw new IllegalArgumentException("waypoints require x/z pairs"); }
            for (int i = 0; i < xz.length; i += 2) { points.add(new Vec3d(xz[i], runnerY, xz[i+1])); }
            return this;
        }
        Spec close(double minimumClosing, double minimumDistance) {
            minClosing=minimumClosing; closeWithin=minimumDistance; maxFinal=minimumDistance + 1.5; return this;
        }
        Spec travel(double minimumActorDisplacement, double minimumRunnerMovement) {
            minDisplacement=minimumActorDisplacement; minRunnerPath=minimumRunnerMovement; return this;
        }
        Spec near6(int ticks) { minNear6=ticks; return this; }
        Spec contact(int ticks) { minContactSamples=ticks; return this; }
        Spec stall(int ticks) { stallLimit=ticks; return this; }
        Spec noTerrain() { noTerrain=true; return this; }
        Spec sustainedCourse() { sustainedCourse=true; return this; }
        Spec safeFloor(double y) { safeFeetY=y; return this; }
        Spec ignoreStallUntil(int tick) { ignoreStallBefore=tick; return this; }
        Spec atTick(int tick, Consumer<TestContext> changer) { changeTick=tick; change=changer; return this; }
        Spec phaseWaypoint(int waypointCount, double closing, double actorGain, int near6) {
            phaseWaypoint=waypointCount; minPhaseClosing=closing;
            minPhaseActorGain=actorGain; minPhaseNear6=near6; return this;
        }
        Spec phaseTick(int tick, double closing, double actorGain, int near6) {
            phaseTick=tick; minPhaseClosing=closing;
            minPhaseActorGain=actorGain; minPhaseNear6=near6; return this;
        }
        Spec extra(ExtraCheck check) { extra=check; return this; }
    }

    private record StepCheck(double minX, double maxX, double feetY) {
    }

    private record Frame(long tick, Vec3d actor, Vec3d runner, Vec3d local,
            double gap, boolean actorGrounded, boolean actorSupported, int runnerWaypoint) {
    }

    private static final class Evidence {
        private static final int WINDOW_TICKS = 40;
        final String id;
        final Vec3d actorStart;
        final CrossedTraversalGoal traversal;
        final List<Vec3d> samples = new ArrayList<>();
        final List<Frame> frames = new ArrayList<>();
        final double initialDistance;
        Vec3d lastActor;
        Vec3d lastRunner;
        Vec3d lastLocalActor;
        Vec3d lastLocalRunner;
        double closest, finalDistance, actorPath, runnerPath;
        double longestMobStep, longestRunnerStep, highY, lowY;
        double lateRunnerPath, last20RunnerPath, lateActorPath, bestWindowActorGain, bestWindowNetClosing;
        double phaseInitialDistance, phaseBestDistance = Double.POSITIVE_INFINITY, phaseBestActorGain;
        Vec3d phaseActorAtStart;
        double actorXAtFirstTurn = Double.NaN, actorXAtSecondTurn = Double.NaN;
        double maxXDuringWestPhase = Double.NEGATIVE_INFINITY;
        double minXDuringEastPhase = Double.POSITIVE_INFINITY;
        double reversedWest, reversedEast;
        int near6Samples, contactSamples, samplesCount, stallTicks, maxStall, airborneTicks, waypoints;
        int lateNearSix, lateRunnerActiveTicks, lateActorActiveTicks, runnerStillTicks;
        int maxRunnerStill, runnerLastMoveTick = -1;
        int lateContactSamples, lateOutOfReachIdle, maxLateOutOfReachIdle;
        int edgeContactWithoutSupportTicks, maxEdgeContactWithoutSupportTicks;
        int actorGroundedTicks, runnerGroundedTicks, actorSupportedTicks, runnerSupportedTicks;
        int productiveWindows, phaseNearSix, lastTick = -1;
        boolean phaseStarted, lastActorGrounded, lastRunnerGrounded, lastActorSupported, lastRunnerSupported;
        boolean lastActorEmbedded, lastRunnerEmbedded;
        boolean safe = true;

        private Evidence(String id, Vec3d actor, Vec3d runner, double localStartY,
                CrossedTraversalGoal traversal) {
            this.id = id;
            actorStart = actor;
            lastActor = actor;
            lastRunner = runner;
            this.traversal = traversal;
            initialDistance = actor.distanceTo(runner);
            closest = initialDistance;
            finalDistance = initialDistance;
            // All fixture-specific safeFeetY and step elevations are STRUCTURE
            // LOCAL. Absolute world Y is ~-60 in the test runtime.
            highY = lowY = localStartY;
        }

        private void sample(TestContext c, NamedCrewCrossedEntity named, PlayerEntity runner,
                int reachedWaypoints, long tick, Spec s) {
            Vec3d actor = named.getPos();
            Vec3d player = runner.getPos();
            double actorStep = actor.distanceTo(lastActor);
            double runnerStep = player.distanceTo(lastRunner);
            longestMobStep = Math.max(longestMobStep, actorStep);
            longestRunnerStep = Math.max(longestRunnerStep, runnerStep);
            actorPath += actorStep;
            runnerPath += runnerStep;
            double distance = actor.distanceTo(player);
            closest = Math.min(closest, distance);
            finalDistance = distance;
            Vec3d local = c.getRelative(actor);
            Vec3d localPlayer = c.getRelative(player);
            highY = Math.max(highY, local.y);
            lowY = Math.min(lowY, local.y);
            if (distance <= 6.0) { near6Samples++; }
            if (distance <= 2.2) { contactSamples++; }
            if (!named.isOnGround()) { airborneTicks++; }
            if (tick >= s.ignoreStallBefore && distance > 6.0 && actorStep < 0.025) {
                stallTicks++;
                maxStall = Math.max(maxStall, stallTicks);
            } else {
                stallTicks = 0;
            }
            if (runnerStep > 0.012D) {
                runnerStillTicks = 0;
                runnerLastMoveTick = (int) tick;
            } else {
                runnerStillTicks++;
                maxRunnerStill = Math.max(maxRunnerStill, runnerStillTicks);
            }
            if (tick >= s.endTick * 3L / 4L) {
                lateRunnerPath += runnerStep;
                lateActorPath += actorStep;
                if (runnerStep > 0.012D) { lateRunnerActiveTicks++; }
                if (actorStep > 0.025D) { lateActorActiveTicks++; }
                if (distance <= 6.0) { lateNearSix++; }
                if (distance <= 2.2D) { lateContactSamples++; }
                if (distance > 3.0D && actorStep < 0.025D) {
                    lateOutOfReachIdle++;
                    maxLateOutOfReachIdle = Math.max(maxLateOutOfReachIdle, lateOutOfReachIdle);
                } else {
                    lateOutOfReachIdle = 0;
                }
            }
            if (tick >= s.endTick - 19L) {
                last20RunnerPath += runnerStep;
            }
            lastLocalActor = local;
            lastLocalRunner = localPlayer;
            lastActorGrounded = named.isOnGround();
            lastRunnerGrounded = runner.isOnGround();
            lastActorSupported = hasFooting(c, named);
            lastRunnerSupported = hasFooting(c, runner);
            lastActorEmbedded = embeddedInBlocks(c, named);
            lastRunnerEmbedded = embeddedInBlocks(c, runner);
            if (lastActorGrounded) { actorGroundedTicks++; }
            if (lastRunnerGrounded) { runnerGroundedTicks++; }
            if (lastActorSupported) { actorSupportedTicks++; }
            if (lastRunnerSupported) { runnerSupportedTicks++; }
            boolean steppedDrop = ("G06_JAGGED_STEPS".equals(s.id)
                    || "G07_TERRACED_DESCENT".equals(s.id))
                    && local.x >= 8.0D && local.x <= 22.0D
                    && lastActorGrounded && !lastActorSupported
                    && hasSafeOneBlockLandingBelow(c, named);
            if (steppedDrop) {
                edgeContactWithoutSupportTicks++;
                maxEdgeContactWithoutSupportTicks = Math.max(maxEdgeContactWithoutSupportTicks,
                        edgeContactWithoutSupportTicks);
            } else {
                edgeContactWithoutSupportTicks = 0;
            }
            safe &= local.x >= 1.0 && local.x <= 31.0
                    && local.z >= 1.0 && local.z <= 14.0
                    && local.y >= s.safeFeetY && local.y <= 14.2
                    && !lastActorEmbedded
                    && (!lastActorGrounded || lastActorSupported
                            || steppedDrop && edgeContactWithoutSupportTicks <= 6)
                    && localPlayer.x >= 1.0 && localPlayer.x <= 31.0
                    && localPlayer.z >= 1.0 && localPlayer.z <= 14.0
                    && !lastRunnerEmbedded && lastRunnerSupported && lastRunnerGrounded;
            if (!phaseStarted && (s.phaseWaypoint > 0 && reachedWaypoints >= s.phaseWaypoint
                    || s.phaseTick >= 0 && tick >= s.phaseTick)) {
                phaseStarted = true;
                phaseInitialDistance = distance;
                phaseActorAtStart = actor;
            }
            if (phaseStarted) {
                phaseBestDistance = Math.min(phaseBestDistance, distance);
                // The player may reverse. Hold its CURRENT position fixed when
                // crediting actual closing due to Named's own displacement.
                phaseBestActorGain = Math.max(phaseBestActorGain,
                        phaseActorAtStart.distanceTo(player) - actor.distanceTo(player));
                if (distance <= 6.0) { phaseNearSix++; }
            }
            if (reachedWaypoints >= 1 && Double.isNaN(actorXAtFirstTurn)) {
                actorXAtFirstTurn = local.x;
            }
            if (reachedWaypoints == 1) {
                maxXDuringWestPhase = Math.max(maxXDuringWestPhase, local.x);
                reversedWest = Math.max(reversedWest, maxXDuringWestPhase - local.x);
            }
            if (reachedWaypoints >= 2 && Double.isNaN(actorXAtSecondTurn)) {
                actorXAtSecondTurn = local.x;
            }
            if (reachedWaypoints >= 2) {
                minXDuringEastPhase = Math.min(minXDuringEastPhase, local.x);
                reversedEast = Math.max(reversedEast, local.x - minXDuringEastPhase);
            }
            samples.add(local);
            frames.add(new Frame(tick, actor, player, local, distance,
                    lastActorGrounded, lastActorSupported, reachedWaypoints));
            if (tick % 20L == 0L || tick == s.endTick) {
                CrossedNomad.LOGGER.info(
                        "PURSUIT30_TRACE id={} tick={} actorLocal={},{},{} runnerLocal={},{},{} "
                                + "distance={} actorGround={} actorSupport={} actorEmbed={} "
                                + "runnerGround={} runnerSupport={} runnerEmbed={} phase={} "
                                + "runnerWaypoints={} actorStep={} runnerStep={}",
                        id, tick, fmt(local.x), fmt(local.y), fmt(local.z),
                        fmt(localPlayer.x), fmt(localPlayer.y), fmt(localPlayer.z),
                        fmt(distance), lastActorGrounded, lastActorSupported, lastActorEmbedded,
                        lastRunnerGrounded, lastRunnerSupported, lastRunnerEmbedded,
                        phaseStarted, reachedWaypoints, fmt(actorStep), fmt(runnerStep));
            }
            if (frames.size() > WINDOW_TICKS && tick % 20L == 0L) {
                Frame origin = frames.get(frames.size() - 1 - WINDOW_TICKS);
                // A 40-tick net window cannot be passed by pacing in circles or
                // repeatedly spinning at nonzero instantaneous speed.
                double netClosing = origin.gap() - distance;
                double actorGain = origin.actor().distanceTo(player) - actor.distanceTo(player);
                if (netClosing >= 0.8D && actorGain >= 1.5D
                        && origin.actor().distanceTo(actor) >= 1.2D) {
                    productiveWindows++;
                }
                bestWindowNetClosing = Math.max(bestWindowNetClosing, netClosing);
                bestWindowActorGain = Math.max(bestWindowActorGain, actorGain);
            }
            samplesCount++;
            waypoints = reachedWaypoints;
            lastTick = (int) tick;
            lastActor = actor;
            lastRunner = player;
        }

        private boolean visited(double minX, double maxX, double minZ, double maxZ) {
            for (Vec3d point : samples) {
                if (point.x >= minX && point.x <= maxX && point.z >= minZ && point.z <= maxZ) {
                    return true;
                }
            }
            return false;
        }

        private boolean visitedSince(long startTick, double minX, double maxX, double minZ, double maxZ) {
            for (Frame frame : frames) {
                Vec3d local = frame.local();
                if (frame.tick() >= startTick && local.x >= minX && local.x <= maxX
                        && local.z >= minZ && local.z <= maxZ
                        && frame.actorGrounded() && frame.actorSupported()) {
                    return true;
                }
            }
            return false;
        }

        /**
         * Wall 1 occupies x=10, z=3..9. To pass on its north side, a normal
         * ~0.6-block-wide Named must have its center z>=10.3 while crossing x10.
         * Wall 2 occupies x=19, z=6..12, so its south passage requires a
         * center z<=5.7 while crossing x19 (not the arbitrary old z<=5.35).
         *
         * Ordered, grounded, supported samples enforce actual traversal of
         * BOTH opposing collision-clear passages followed by a far-side exit.
         * Per-tick arena/body-collision and max-step checks independently
         * prohibit teleporting, clipping, or unsupported shortcut crossings.
         */
        private boolean orderedSlalomWallCrossings() {
            int stage = 0;
            for (Frame frame : frames) {
                if (!frame.actorGrounded() || !frame.actorSupported()) {
                    continue;
                }
                Vec3d local = frame.local();
                if (Math.abs(local.y - 2.0D) > 0.30D) {
                    continue;
                }
                if (stage == 0
                        && local.x >= 10.35D && local.x <= 12.9D
                        && local.z >= 10.30D && local.z <= 12.7D) {
                    stage = 1;
                } else if (stage == 1
                        && local.x >= 18.95D && local.x <= 19.65D
                        && local.z >= 3.3D && local.z <= 5.70D) {
                    stage = 2;
                } else if (stage == 2
                        && local.x >= 20.5D && local.x <= 27.0D
                        && local.z >= 5.5D && local.z <= 10.0D) {
                    return true;
                }
            }
            return false;
        }

        /** Six successive REAL runner course legs, witnessed from supported Named poses. */
        private int sustainedStageCheckpoints() {
            boolean[] completed = new boolean[6];
            for (Frame frame : frames) {
                int stage = frame.runnerWaypoint();
                if (stage < 0 || stage >= completed.length || completed[stage]
                        || !frame.actorGrounded() || !frame.actorSupported()
                        || frame.gap() > 4.5D) {
                    continue;
                }
                Vec3d p = frame.local();
                completed[stage] = switch (stage) {
                    case 0 -> p.x >= 16.0D && p.z >= 4.0D && p.z <= 10.0D;
                    case 1 -> p.x >= 20.0D && p.z >= 6.5D && p.z <= 12.5D;
                    case 2 -> p.x >= 16.0D && p.z >= 8.0D;
                    case 3 -> p.x <= 21.0D && p.z >= 4.5D && p.z <= 11.7D;
                    case 4 -> p.x >= 16.0D && p.z <= 8.0D;
                    case 5 -> p.x >= 20.0D && p.z <= 10.0D;
                    default -> false;
                };
            }
            int count = 0;
            for (boolean witness : completed) {
                if (witness) { count++; }
            }
            return count;
        }

        /** Prevents an unrelated Y peak and late X position passing a hill/descent test. */
        private boolean orderedGrounded(StepCheck... steps) {
            int next = 0;
            for (Frame frame : frames) {
                if (next == steps.length) {
                    break;
                }
                StepCheck goal = steps[next];
                Vec3d local = frame.local();
                if (frame.actorGrounded() && frame.actorSupported()
                        && local.x >= goal.minX() && local.x <= goal.maxX()
                        && Math.abs(local.y - goal.feetY()) <= 0.30D) {
                    next++;
                }
            }
            return next == steps.length;
        }

        /** Requires SOURCE STAND -> unsupported AIRBORNE center -> FAR STAND in tick order. */
        private boolean orderedGapCrossing() {
            int state = 0;
            for (Frame frame : frames) {
                Vec3d local = frame.local();
                if (local.z < 5.0D || local.z > 10.0D) {
                    continue;
                }
                if (state == 0 && frame.actorGrounded() && frame.actorSupported()
                        && local.x >= 9.0D && local.x <= 11.5D
                        && Math.abs(local.y - 8.0D) <= 0.30D) {
                    state = 1;
                } else if (state == 1 && !frame.actorGrounded() && !frame.actorSupported()
                        && local.x >= 12.25D && local.x <= 12.75D
                        && local.y >= 7.5D) {
                    state = 2;
                } else if (state == 2 && frame.actorGrounded() && frame.actorSupported()
                        && local.x >= 14.0D && local.x <= 21.0D
                        && Math.abs(local.y - 8.0D) <= 0.30D) {
                    return true;
                }
            }
            return false;
        }

        private boolean orderedTunnelPassage() {
            int stage = 0;
            for (Frame frame : frames) {
                Vec3d local = frame.local();
                if (!frame.actorGrounded() || !frame.actorSupported()
                        || Math.abs(local.y - 2.0D) > 0.3D
                        || local.z < 6.3D || local.z > 8.7D) {
                    continue;
                }
                if (stage == 0 && local.x >= 9.2D && local.x <= 11.8D) {
                    stage = 1;
                } else if (stage == 1 && local.x >= 14.0D && local.x <= 18.0D) {
                    stage = 2;
                } else if (stage == 2 && local.x >= 21.0D && local.x <= 25.0D) {
                    return true;
                }
            }
            return false;
        }

        private String report() {
            return "id=" + id
                    + " ticks=" + samplesCount
                    + " tick=" + lastTick
                    + " near6=" + near6Samples
                    + " near6_s20=" + fmt(near6Samples / 20.0D)
                    + " contact=" + contactSamples
                    + " near6_fraction=" + String.format(java.util.Locale.ROOT, "%.4f",
                            (double) near6Samples / Math.max(1, samplesCount))
                    + " initial=" + fmt(initialDistance)
                    + " closest=" + fmt(closest)
                    + " closing=" + fmt(initialDistance - closest)
                    + " final=" + fmt(finalDistance)
                    + " displacement=" + fmt(lastActor.distanceTo(actorStart))
                    + " actorPath=" + fmt(actorPath)
                    + " runnerPath=" + fmt(runnerPath)
                    + " runnerStillMax=" + maxRunnerStill
                    + " runnerLastMoveTick=" + runnerLastMoveTick
                    + " lateRunnerPath=" + fmt(lateRunnerPath)
                    + " lateRunnerActive=" + lateRunnerActiveTicks
                    + " lateActorPath=" + fmt(lateActorPath)
                    + " lateActorActive=" + lateActorActiveTicks
                    + " lateContact=" + lateContactSamples
                    + " lateFarIdleMax=" + maxLateOutOfReachIdle
                    + " lateNear6=" + lateNearSix
                    + " last20RunnerPath=" + fmt(last20RunnerPath)
                    + " productive40TickWindows=" + productiveWindows
                    + " bestWindowNetClosing=" + fmt(bestWindowNetClosing)
                    + " bestWindowActorGain=" + fmt(bestWindowActorGain)
                    + " phaseStarted=" + phaseStarted
                    + " phaseClosing=" + fmt(phaseStarted ? phaseInitialDistance - phaseBestDistance : 0)
                    + " phaseActorGain=" + fmt(phaseBestActorGain)
                    + " phaseNear6=" + phaseNearSix
                    + " reversedWest=" + fmt(reversedWest)
                    + " reversedEast=" + fmt(reversedEast)
                    + " maxStall=" + maxStall
                    + " actorMaxStep=" + fmt(longestMobStep)
                    + " runnerMaxStep=" + fmt(longestRunnerStep)
                    + " minY=" + fmt(lowY)
                    + " maxY=" + fmt(highY)
                    + " airborne=" + airborneTicks
                    + " waypoints=" + waypoints
                    + " supportedCourseStages=" + sustainedStageCheckpoints()
                    + " transientEdgeStaleMax=" + maxEdgeContactWithoutSupportTicks
                    + " safe=" + safe
                    + " mobGroundedTicks=" + actorGroundedTicks
                    + " mobSupportTicks=" + actorSupportedTicks
                    + " runnerGroundedTicks=" + runnerGroundedTicks
                    + " runnerSupportTicks=" + runnerSupportedTicks
                    + " mobGrounded=" + lastActorGrounded
                    + " mobSupported=" + lastActorSupported
                    + " mobEmbedded=" + lastActorEmbedded
                    + " runnerGrounded=" + lastRunnerGrounded
                    + " runnerSupported=" + lastRunnerSupported
                    + " runnerEmbedded=" + lastRunnerEmbedded
                    + " probes=" + traversal.getFreshProbeCount()
                    + " construction=" + traversal.getConstructionStarts()
                    + " breach=" + traversal.getBreachStarts()
                    + " actorLocal=" + (lastLocalActor == null ? "unobserved"
                            : fmt(lastLocalActor.x) + "," + fmt(lastLocalActor.y) + "," + fmt(lastLocalActor.z))
                    + " runnerLocal=" + (lastLocalRunner == null ? "unobserved"
                            : fmt(lastLocalRunner.x) + "," + fmt(lastLocalRunner.y) + "," + fmt(lastLocalRunner.z));
        }

        private static String fmt(double value) {
            return String.format(java.util.Locale.ROOT, "%.3f", value);
        }
    }
}
