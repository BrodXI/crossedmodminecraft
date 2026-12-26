package com.branrod.crossednomad.gametest;

import com.branrod.crossednomad.entity.NamedCrewCrossedEntity;
import com.branrod.crossednomad.entity.ai.CrossedGroundMoveControl;
import com.branrod.crossednomad.registry.ModEntities;
import com.branrod.crossednomad.util.CrossedNavigationHelper;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.Blocks;
import net.minecraft.entity.MovementType;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.GameMode;

/** Production Goal/controller, moving mock Survival player and real water collision. */
public final class NamedCrewWaterPursuitGameTests implements FabricGameTest {
    private static final String ARENA = "crossed_nomad_gametest:large_empty";

    @GameTest(templateName = ARENA, batchId = "named_water_exit_wet_waypoint_blocked", tickLimit = 300, required = true)
    public void namedRevokesWetExitSteeringWhenOwnedWaypointBecomesBlocked(TestContext c) {
        pool(c);
        for (int x = 6; x < 23; x++) {
            for (int y = 2; y <= 10; y++) {
                c.setBlockState(new BlockPos(x, y, 2), Blocks.BEDROCK);
                c.setBlockState(new BlockPos(x, y, 10), Blocks.BEDROCK);
            }
        }
        PlayerEntity runner = runner(c, new Vec3d(27.5, 6.0, 6.5));
        NamedCrewCrossedEntity named = named(c, runner, new Vec3d(17.5, 5.25, 6.5));
        int budget = named.getBuildBlocksAvailable();
        Vec3d[] previous = {named.getPos()};
        int[] ticks = {0}, blockedAt = {-1}, still = {0}, swimming = {0};
        net.minecraft.util.math.Box[] column = {null};
        BlockPos[] blocked = {null};
        c.runAtEveryTick(() -> {
            try {
                int tick = ++ticks[0];
                Vec3d n = c.getRelative(named.getPos());
                Vec3d r = c.getRelative(runner.getPos());
                runner.move(MovementType.SELF, new Vec3d(r.x < 28.5 ? .025 : 0, 0, 0));
                double step = named.getPos().distanceTo(previous[0]);
                boolean advancing = named.isTouchingWater() && named.getX() - previous[0].x > .03;
                verifyMotion(c, named, previous, budget);
                c.assertTrue(named.getTarget() == runner && named.isAlive(), "same live runner");
                swimming[0] = advancing ? swimming[0] + 1 : 0;
                if (blockedAt[0] < 0 && swimming[0] >= 3) {
                    // A pillar from floor to well above the surface, right across the line being swum.
                    blocked[0] = named.getBlockPos().east(2);
                    column[0] = new net.minecraft.util.math.Box(blocked[0].getX(), c.getAbsolutePos(new BlockPos(0, 2, 0)).getY(),
                            blocked[0].getZ(), blocked[0].getX() + 1, c.getAbsolutePos(new BlockPos(0, 11, 0)).getY(), blocked[0].getZ() + 1);
                    c.assertTrue(!named.getBoundingBox().intersects(column[0]), "obstruction must not spawn inside actor");
                    BlockPos relative = BlockPos.ofFloored(c.getRelative(Vec3d.ofBottomCenter(blocked[0])));
                    c.assertTrue(c.getBlockState(relative).isOf(Blocks.WATER) && relative.getX() < 22, "obstruction must stand in the open water ahead");
                    for (int y = 2; y <= 10; y++) {
                        c.setBlockState(new BlockPos(relative.getX(), y, relative.getZ()), Blocks.BEDROCK);
                    }
                    blockedAt[0] = tick;
                    return;
                }
                if (blockedAt[0] >= 0) {
                    c.assertTrue(!named.getBoundingBox().contract(.001).intersects(column[0]),
                            "Named must never enter the newly blocked column");
                    c.assertTrue(c.getWorld().getBlockState(blocked[0]).isOf(Blocks.BEDROCK), "obstruction remains intact");
                    if (named.isTouchingWater()) {
                        still[0] = step < .02 ? still[0] + 1 : 0;
                        c.assertTrue(still[0] < 10, "Named must turn round the obstruction promptly, not push at it: " + n);
                    }
                    if (n.x >= 23 && named.isOnGround() && !named.isTouchingWater()
                            && CrossedNavigationHelper.isReadyForMelee(named, runner)) {
                        com.branrod.crossednomad.CrossedNomad.LOGGER.info("NAMED_WET_EXIT_BLOCK_REPLAN blockedAt={} t={} actor={}", blockedAt[0], tick, n);
                        named.discard(); runner.discard(); c.complete();
                        return;
                    }
                }
                if (tick == 30) { c.assertTrue(blockedAt[0] >= 0, "must block a line actually being swum"); }
                c.assertTrue(tick < 110, "Named must round the obstruction and reach the runner in time: " + n);
            } catch (RuntimeException | Error failure) {
                named.discard(); runner.discard(); throw failure;
            }
        });
    }

    @GameTest(templateName = ARENA, batchId = "named_water_exit_wet_waypoint", tickLimit = 300, required = true)
    public void namedTraversesOwnedWetExitWaypointAtSwimPace(TestContext c) {
        pool(c);
        for (int x = 6; x < 23; x++) {
            for (int y = 2; y <= 10; y++) {
                c.setBlockState(new BlockPos(x, y, 2), Blocks.BEDROCK);
                c.setBlockState(new BlockPos(x, y, 10), Blocks.BEDROCK);
            }
        }
        PlayerEntity runner = runner(c, new Vec3d(27.5, 6.0, 6.5));
        NamedCrewCrossedEntity named = named(c, runner, new Vec3d(17.5, 5.25, 6.5));
        int budget = named.getBuildBlocksAvailable();
        Vec3d[] previous = {named.getPos()};
        int[] elapsed = {0}, started = {-1};
        double[] startX = {0};
        boolean[] verified = {false};
        c.runAtEveryTick(() -> {
            try {
                int tick = ++elapsed[0];
                Vec3d n = c.getRelative(named.getPos());
                Vec3d r = c.getRelative(runner.getPos());
                runner.move(MovementType.SELF, new Vec3d(r.x < 28.5 ? 0.025 : 0, 0, 0));
                boolean advancing = named.isTouchingWater() && named.getX() - previous[0].x > .005;
                verifyMotion(c, named, previous, budget);
                c.assertTrue(named.getTarget() == runner && named.isAlive(), "same live dry runner");
                if (started[0] < 0 && advancing) {
                    started[0] = tick;
                    startX[0] = n.x;
                }
                if (started[0] >= 0 && !verified[0] && tick == started[0] + 12) {
                    String evidence = "dx=" + (n.x-startX[0]) + " start=" + startX[0] + " now=" + n;
                    com.branrod.crossednomad.CrossedNomad.LOGGER.info("NAMED_WET_EXIT_12T {}", evidence);
                    c.assertTrue(named.isTouchingWater(), "must still be swimming to the bank: " + evidence);
                    c.assertTrue(n.x - startX[0] >= .60,
                            "open water to the bank must be crossed at swim pace: " + evidence);
                    verified[0] = true;
                }
                if (tick == 60) { c.assertTrue(verified[0], "must observe an actual eastward swim"); }
                if (verified[0] && n.x >= 23 && named.isOnGround() && !named.isTouchingWater()
                        && CrossedNavigationHelper.isReadyForMelee(named, runner)) {
                    com.branrod.crossednomad.CrossedNomad.LOGGER.info("NAMED_WET_EXIT_ASHORE t={} actor={}", tick, n);
                    named.discard(); runner.discard(); c.complete();
                    return;
                }
                c.assertTrue(tick < 90, "Named must climb out and reach the runner in time: " + n);
            } catch (RuntimeException | Error failure) {
                named.discard(); runner.discard(); throw failure;
            }
        });
    }

    @GameTest(templateName = ARENA, batchId = "named_water_dry_witness_revoked", tickLimit = 200, required = true)
    public void namedRevokesDryContinuationWhenLastWetCellIsBlocked(TestContext c) {
        pool(c);
        for (int x = 6; x < 23; x++) {
            for (int y = 2; y <= 10; y++) {
                c.setBlockState(new BlockPos(x, y, 2), Blocks.BEDROCK);
                c.setBlockState(new BlockPos(x, y, 10), Blocks.BEDROCK);
            }
        }
        PlayerEntity runner = runner(c, new Vec3d(20.5, 4.25, 6.5));
        NamedCrewCrossedEntity named = named(c, runner, new Vec3d(8.5, 4.25, 6.5));
        CrossedGroundMoveControl control = (CrossedGroundMoveControl) named.getMoveControl();
        int budget = named.getBuildBlocksAvailable();
        Vec3d[] previous = {named.getPos()};
        BlockPos[] lastWet = {null};
        boolean[] sawSwim = {false};
        int[] elapsed = {0}, blockedAt = {-1};
        c.runAtEveryTick(() -> {
            try {
                int tick = ++elapsed[0];
                Vec3d r = c.getRelative(runner.getPos());
                Vec3d n = c.getRelative(named.getPos());
                boolean wet = c.getWorld().getFluidState(runner.getBlockPos()).isIn(net.minecraft.registry.tag.FluidTags.WATER);
                if (wet) { lastWet[0] = BlockPos.ofFloored(r); }
                sawSwim[0] |= wet && control.isSwimPursuitActive();
                if (sawSwim[0]) {
                    double dx = r.x < 28.0 && (r.x < 22.0 || r.y >= 6.0) ? 0.23 : 0.0;
                    double dy = r.x < 24.0 && r.y < 6.05 ? 0.14 : 0.0;
                    runner.move(MovementType.SELF, new Vec3d(dx, dy, 0));
                }
                verifyMotion(c, named, previous, budget);
                c.assertTrue(named.getTarget() == runner && named.isAlive(), "same live target must survive witness invalidation");
                if (blockedAt[0] < 0 && sawSwim[0] && !wet && r.x >= 23.0 && control.isSwimPursuitActive()) {
                    c.assertTrue(lastWet[0] != null && named.isTouchingWater() && n.x < 15.0,
                            "must block the cell while Named still swims well short of it");
                    c.assertTrue(c.getBlockState(lastWet[0]).isOf(Blocks.WATER), "last wet target cell must still contain real water");
                    c.setBlockState(lastWet[0], Blocks.BEDROCK);
                    blockedAt[0] = tick;
                    com.branrod.crossednomad.CrossedNomad.LOGGER.info("NAMED_DRY_WITNESS_BLOCK t={} cell={} named={}", tick, lastWet[0], n);
                }
                if (blockedAt[0] >= 0) {
                    c.assertTrue(c.getBlockState(lastWet[0]).isOf(Blocks.BEDROCK), "blocked cell must remain intact");
                    c.assertTrue(!named.getBoundingBox().contract(.001).intersects(
                            new net.minecraft.util.math.Box(c.getAbsolutePos(lastWet[0]))), "Named must never enter the blocked cell");
                    if (n.x >= 23 && named.isOnGround() && !named.isTouchingWater()
                            && CrossedNavigationHelper.isReadyForMelee(named, runner)) {
                        com.branrod.crossednomad.CrossedNomad.LOGGER.info("NAMED_DRY_WITNESS_ASHORE blockedAt={} t={} named={}", blockedAt[0], tick, n);
                        named.discard(); runner.discard(); c.complete();
                        return;
                    }
                }
                c.assertTrue(tick < 140, "Named must find another way out and reach the runner in time: " + n);
                if (tick == 60) {
                    c.assertTrue(blockedAt[0] >= 0, "must witness actual dry-target swim continuation before blocking");
                }
            } catch (RuntimeException | Error failure) {
                named.discard(); runner.discard(); throw failure;
            }
        });
    }

    @GameTest(templateName = ARENA, batchId = "named_water_dry_continuity", tickLimit = 260, required = true)
    public void namedContinuesAcrossPoolAfterFastRunnerLeavesWater(TestContext c) {
        pool(c);
        // Make the side banks impassable; the far bank is the natural exit.
        for (int x = 6; x < 23; x++) {
            for (int y = 2; y <= 10; y++) {
                c.setBlockState(new BlockPos(x, y, 2), Blocks.BEDROCK);
                c.setBlockState(new BlockPos(x, y, 10), Blocks.BEDROCK);
            }
        }
        PlayerEntity runner = runner(c, new Vec3d(20.5, 4.25, 6.5));
        NamedCrewCrossedEntity named = named(c, runner, new Vec3d(8.5, 4.25, 6.5));
        int budget = named.getBuildBlocksAvailable();
        Vec3d[] previous = {named.getPos()};
        boolean[] sawSwim = {false};
        int[] dryTicks = {0};
        int[] elapsed = {0};
        double[] dryStartX = {0};
        c.runAtEveryTick(() -> {
            try {
                Vec3d r = c.getRelative(runner.getPos());
                Vec3d n = c.getRelative(named.getPos());
                sawSwim[0] |= ((CrossedGroundMoveControl) named.getMoveControl()).isSwimPursuitActive();
                // The runner leaves before the pursuer is within the existing
                // eight-block exit-search radius. All movement is collision-limited.
                if (sawSwim[0]) {
                    double dx = r.x < 28.0 && (r.x < 22.0 || r.y >= 6.0) ? 0.23 : 0.0;
                    double dy = r.x < 24.0 && r.y < 6.05 ? 0.14 : 0.0;
                    runner.move(MovementType.SELF, new Vec3d(dx, dy, 0));
                }
                verifyMotion(c, named, previous, budget);
                c.assertTrue(named.getTarget() == runner && named.isAlive(), "same live pursuit must persist");
                // Mock players are not independently ticking their fluid-contact flags.
                // Verify the actual live feet cell, as the production Goal does.
                boolean runnerDry = !c.getWorld().getFluidState(runner.getBlockPos()).isIn(net.minecraft.registry.tag.FluidTags.WATER);
                if (++elapsed[0] % 20 == 0 || (dryTicks[0] == 0 && r.x >= 23.0)) {
                    com.branrod.crossednomad.CrossedNomad.LOGGER.info("NAMED_DRY_TRACE t={} runner={} dry={} named={} wet={} swim={} exit={}",
                            elapsed[0], r, runnerDry, n, named.isTouchingWater(), sawSwim[0], named.getTraversalGoal().isWaterExitActive());
                }
                if (elapsed[0] == 60) {
                    c.assertTrue(sawSwim[0] && dryTicks[0] > 0, "fixture must achieve actual wet pursuit then dry bank within 60 ticks: runner=" + r + " named=" + n);
                }
                if (sawSwim[0] && r.x >= 23.0 && r.y >= 5.95 && runnerDry) {
                    if (dryTicks[0]++ == 0) {
                        dryStartX[0] = n.x;
                        c.assertTrue(named.isTouchingWater() && n.x < 15.0,
                                "runner must leave while Named is beyond far-bank exit range: " + n);
                    }
                    if (dryTicks[0] == 40) {
                        String evidence = "startX=" + dryStartX[0] + " now=" + n + " runner=" + r;
                        com.branrod.crossednomad.CrossedNomad.LOGGER.info("NAMED_DRY_CONTINUITY {}", evidence);
                        c.assertTrue(n.x - dryStartX[0] >= 5.0,
                                "wet Named must continue physically toward the far bank after target dries: " + evidence);
                    }
                    if (dryTicks[0] >= 40 && n.x >= 23.0 && named.isOnGround() && !named.isTouchingWater()
                            && CrossedNavigationHelper.isReadyForMelee(named, runner)) {
                        named.discard(); runner.discard(); c.complete();
                    }
                }
            } catch (RuntimeException | Error failure) {
                named.discard(); runner.discard(); throw failure;
            }
        });
    }

    @GameTest(templateName = ARENA, batchId = "named_water_depth_pursuit", tickLimit = 300, required = true)
    public void namedDescendsAndReascendsToMovingSurvivalSwimmer(TestContext c) {
        pool(c);
        PlayerEntity runner = runner(c, new Vec3d(14.5, 2.25, 6.5));
        NamedCrewCrossedEntity named = named(c, runner, new Vec3d(8.5, 5.25, 6.5));
        int budget = named.getBuildBlocksAvailable();
        Vec3d[] previous = {named.getPos()};
        boolean[] descended = {false};
        boolean[] sawSwim = {false};
        double[] low = {5.25};
        c.runAtEveryTick(() -> {
            try {
                Vec3d r = c.getRelative(runner.getPos());
                // The runner continues collision-limited horizontal swimming; after
                // real lower contact, it swims up while still moving horizontally.
                double dy = descended[0] && r.y < 5.05 ? 0.075 : 0.0;
                double dx = r.x < 19.5 ? 0.035 : -0.025;
                runner.move(MovementType.SELF, new Vec3d(dx, dy, 0));
                verifyMotion(c, named, previous, budget);
                Vec3d n = c.getRelative(named.getPos());
                low[0] = Math.min(low[0], n.y);
                sawSwim[0] |= ((CrossedGroundMoveControl) named.getMoveControl()).isSwimPursuitActive();
                if (!descended[0] && n.y < 3.2 && n.distanceTo(c.getRelative(runner.getPos())) < 1.8
                        && CrossedNavigationHelper.isReadyForMelee(named, runner)) {
                    descended[0] = true;
                }
                if (descended[0] && c.getRelative(runner.getPos()).y >= 5.0 && n.y > 4.5
                        && n.distanceTo(c.getRelative(runner.getPos())) < 1.8
                        && CrossedNavigationHelper.isReadyForMelee(named, runner)) {
                    c.assertTrue(sawSwim[0] && low[0] < 3.2, "Named must swim down before intercepting the rising runner");
                    named.discard(); runner.discard(); c.complete();
                }
            } catch (RuntimeException | Error failure) {
                named.discard(); runner.discard(); throw failure;
            }
        });
    }

    @GameTest(templateName = ARENA, batchId = "named_water_bank_pursuit", tickLimit = 420, required = true)
    public void namedEntersDeepWaterThenFollowsRunnerOntoDryBank(TestContext c) {
        pool(c);
        PlayerEntity runner = runner(c, new Vec3d(11.5, 4.5, 6.5));
        NamedCrewCrossedEntity named = named(c, runner, new Vec3d(4.5, 6.0, 6.5));
        int budget = named.getBuildBlocksAvailable();
        Vec3d[] previous = {named.getPos()};
        boolean[] entered = {false};
        boolean[] sawSwim = {false};
        boolean[] leaving = {false};
        c.runAtEveryTick(() -> {
            try {
                Vec3d r = c.getRelative(runner.getPos());
                Vec3d n = c.getRelative(named.getPos());
                if (named.isTouchingWater() && n.x > 6.5 && n.y < 5.9) { entered[0] = true; }
                sawSwim[0] |= ((CrossedGroundMoveControl) named.getMoveControl()).isSwimPursuitActive();
                // Wait for a real water pursuit, then swim across to the far bank.
                // No reposition, no actor velocity or forced actor AI in either phase.
                if (entered[0] && sawSwim[0] && n.distanceTo(r) < 3.0) { leaving[0] = true; }
                double dx = leaving[0] ? (r.x < 26.5 ? 0.085 : -0.025) : 0.025;
                double dy = leaving[0] && r.x > 20.0 && r.y < 6.03 ? 0.075 : 0.0;
                runner.move(MovementType.SELF, new Vec3d(dx, dy, 0));
                verifyMotion(c, named, previous, budget);
                if (leaving[0] && c.getRelative(runner.getPos()).x > 24.0
                        && n.x > 23.0 && n.y >= 5.95 && named.isOnGround() && !named.isTouchingWater()
                        && CrossedNavigationHelper.isReadyForMelee(named, runner)) {
                    c.assertTrue(entered[0] && sawSwim[0], "shore-to-shore pursuit must include a real swim");
                    named.discard(); runner.discard(); c.complete();
                }
            } catch (RuntimeException | Error failure) {
                named.discard(); runner.discard(); throw failure;
            }
        });
    }

    @GameTest(templateName = ARENA, batchId = "named_water_obstacle_detour", tickLimit = 320, required = true)
    public void namedSwimsAroundSubmergedWallToMovingSurvivalRunner(TestContext c) {
        pool(c);
        // The wall spans the full water depth. Its two one-block-wide water
        // corridors are the only legitimate submerged routes to the runner.
        for (int z = 4; z <= 8; z++) {
            for (int y = 2; y <= 5; y++) {
                c.setBlockState(new BlockPos(11, y, z), Blocks.BEDROCK);
            }
        }
        PlayerEntity runner = runner(c, new Vec3d(15.5, 2.25, 6.5));
        NamedCrewCrossedEntity named = named(c, runner, new Vec3d(8.5, 2.25, 6.5));
        int budget = named.getBuildBlocksAvailable();
        Vec3d[] previous = {named.getPos()};
        boolean[] passedWall = {false};
        c.runAtEveryTick(() -> {
            try {
                Vec3d r = c.getRelative(runner.getPos());
                runner.move(MovementType.SELF, new Vec3d(r.x < 19.5 ? 0.035 : -0.025, 0, 0));
                verifyMotion(c, named, previous, budget);
                Vec3d n = c.getRelative(named.getPos());
                if (n.x > 10.7 && n.x < 12.3 && (n.z < 3.8 || n.z > 9.2)
                        && n.y < 4.2 && named.isTouchingWater()) {
                    passedWall[0] = true;
                }
                if (n.x > 12.5 && n.y < 3.3 && CrossedNavigationHelper.isReadyForMelee(named, runner)) {
                    c.assertTrue(passedWall[0], "Named must pass the intact wall through a submerged side corridor");
                    c.assertTrue(named.getTraversalGoal().getSwimDetourSteeringTicks() > 0,
                            "physical detour must come from Goal-owned water path steering");
                    for (int z = 4; z <= 8; z++) {
                        for (int y = 2; y <= 5; y++) {
                            c.assertTrue(c.getBlockState(new BlockPos(11, y, z)).isOf(Blocks.BEDROCK),
                                    "underwater obstacle must remain intact");
                        }
                    }
                    named.discard(); runner.discard(); c.complete();
                }
            } catch (RuntimeException | Error failure) {
                named.discard(); runner.discard(); throw failure;
            }
        });
    }

    private static void verifyMotion(TestContext c, NamedCrewCrossedEntity named, Vec3d[] previous, int budget) {
        c.assertTrue(named.getPos().distanceTo(previous[0]) <= 1.1,
                "Named must move physically, without position jumps");
        previous[0] = named.getPos();
        c.assertEquals(named.getBuildBlocksAvailable(), budget, "water pursuit must not spend construction blocks");
        c.assertTrue(!named.getTraversalGoal().isConstructionActive(), "open water and banks require no construction");
        c.assertTrue(!named.getTraversalGoal().isBreachActive(), "water pursuit must not mine an available natural route");
    }

    @GameTest(templateName = ARENA, batchId = "named_water_sustained_pursuit", tickLimit = 240, required = true)
    public void namedKeepsWithinTenOfFastReversingSurvivalSwimmer(TestContext c) {
        pool(c);
        PlayerEntity runner = runner(c, new Vec3d(13.5, 2.25, 6.5));
        NamedCrewCrossedEntity named = named(c, runner, new Vec3d(7.5, 2.25, 6.5));
        int budget = named.getBuildBlocksAvailable();
        Vec3d[] previous = {named.getPos()};
        Vec3d[] previousRunner = {runner.getPos()};
        int[] ticks = {0}, nearTen = {0}, swimTicks = {0}, reversals = {0};
        double[] direction = {1.0}, travel = {0.0}, closest = {Double.MAX_VALUE}, largest = {0.0};
        c.runAtEveryTick(() -> {
            try {
                Vec3d r = c.getRelative(runner.getPos());
                if ((direction[0] > 0 && r.x >= 20.25) || (direction[0] < 0 && r.x <= 7.75)) {
                    direction[0] = -direction[0];
                    reversals[0]++;
                }
                // 4.8 blocks/sec, with collision-limited SELF movement and real
                // reversals. No chase-phase teleport, mob steering, or gravity override.
                runner.move(MovementType.SELF, new Vec3d(direction[0] * 0.24, 0, 0));
                travel[0] += runner.getPos().distanceTo(previousRunner[0]);
                previousRunner[0] = runner.getPos();
                verifyMotion(c, named, previous, budget);
                c.assertTrue(named.getTarget() == runner && named.isAlive(),
                        "Named must retain the same live Survival swimmer");
                double gap = named.getPos().distanceTo(runner.getPos());
                closest[0] = Math.min(closest[0], gap);
                largest[0] = Math.max(largest[0], gap);
                if (gap <= 10.0) { nearTen[0]++; }
                if (named.isTouchingWater()
                        && ((CrossedGroundMoveControl) named.getMoveControl()).isSwimPursuitActive()) {
                    swimTicks[0]++;
                }
                if (++ticks[0] == 160) {
                    String evidence = "near10=" + nearTen[0] + "/" + ticks[0]
                            + " closest=" + closest[0] + " max=" + largest[0]
                            + " swimTicks=" + swimTicks[0] + " travel=" + travel[0]
                            + " reversals=" + reversals[0];
                    com.branrod.crossednomad.CrossedNomad.LOGGER.info("NAMED_SUSTAINED_SWIM {}", evidence);
                    c.assertTrue(travel[0] >= 32.0 && reversals[0] >= 2, "runner must genuinely travel and reverse: " + evidence);
                    c.assertTrue(swimTicks[0] >= 80, "Named must sustain real swim pursuit: " + evidence);
                    c.assertTrue(nearTen[0] >= 144 && closest[0] <= 3.0,
                            "Named must stay within ten for at least 90% and close on the runner: " + evidence);
                    named.discard(); runner.discard(); c.complete();
                }
            } catch (RuntimeException | Error failure) {
                named.discard(); runner.discard(); throw failure;
            }
        });
    }

    /**
     * Physical dry-bank settling regression using the independently observed exit.
     * Coordinate translation: original x46/47/48/49/50 -> local x10/11/12/13/14,
     * original water top block y76 -> local y5. The final four/three/two/one
     * source-water depths and full-block shore remain unchanged. No forced actor
     * commands, obstacle injections, alternate routes or production timeouts.
     */
    @GameTest(templateName = ARENA, batchId = "named_water_exit_heading", tickLimit = 600, required = true)
    public void namedOwnedDryExitConsumesChangedHeading(TestContext c) {
        // The test server chooses a random world spawn millions of blocks away.
        // Pin this diagnostic alone to the historical original lip coordinates.
        // No global server settings or original tests are changed.
        var world = c.getWorld();
        BlockPos origin = new BlockPos(36, 71, -7);
        Vec3d originVector = new Vec3d(origin.getX(), origin.getY(), origin.getZ());
        c.assertTrue(c.getAbsolute(Vec3d.ZERO).squaredDistanceTo(originVector) > 128.0 * 128.0,
                "DRY_SETTLE_INVALID fixed diagnostic region overlaps test structures");
        java.util.List<net.minecraft.util.math.ChunkPos> addedChunks = new java.util.ArrayList<>();
        Runnable releaseChunks = () -> {
            for (var chunk : addedChunks) {
                world.setChunkForced(chunk.x, chunk.z, false);
            }
        };
        try {
            for (int cx = 2; cx <= 4; cx++) {
                for (int cz = -1; cz <= 0; cz++) {
                    var chunk = new net.minecraft.util.math.ChunkPos(cx, cz);
                    if (!world.getForcedChunks().contains(chunk.toLong())) {
                        world.setChunkForced(cx, cz, true);
                        addedChunks.add(chunk);
                    }
                    world.getChunk(cx, cz);
                }
            }
            // Recreate the original local arena's air volume in the fixed region.
            for (int x = 0; x < 32; x++) {
                for (int z = 0; z < 16; z++) {
                    for (int y = 0; y < 16; y++) {
                        world.setBlockState(origin.add(x,y,z), Blocks.AIR.getDefaultState(), 3);
                    }
                }
            }
            com.branrod.crossednomad.CrossedNomad.LOGGER.info("DRY_SETTLE_FIXED_SITE origin={} chunks={}",origin,addedChunks);
        // Broad local cross-section of the original open bank, with side containment
        // well away from the central pursuit. No artificial narrow corridor.
        for (int x = 1; x <= 30; x++) {
            for (int z = 1; z <= 14; z++) {
                world.setBlockState(origin.add(x, 1, z), Blocks.STONE.getDefaultState(), 3);
                int bottom = x <= 10 ? 2 : x == 11 ? 3 : x == 12 ? 4 : x == 13 ? 5 : 6;
                for (int y = 2; y <= 5; y++) {
                    boolean wall = x == 1 || z == 1 || z == 14;
                    world.setBlockState(origin.add(x, y, z), (wall || y < bottom ? Blocks.STONE : Blocks.WATER).getDefaultState(), 3);
                }
            }
        }
        for (int x = 10; x <= 14; x++) {
            int bottom = x - 8;
            c.assertTrue(world.getBlockState(origin.add(x, bottom - 1, 7)).isOf(Blocks.STONE),
                    "original ramp floor witness x=" + x);
            for (int y = bottom; y <= 5; y++) {
                c.assertTrue(world.getBlockState(origin.add(x, y, 7)).isOf(Blocks.WATER),
                        "original source water witness x=" + x + " y=" + y);
            }
            c.assertTrue(world.getBlockState(origin.add(x, 6, 7)).isAir(), "clear air above original ramp");
        }
        PlayerEntity runner = c.createMockPlayer(GameMode.SURVIVAL);
        runner.refreshPositionAndAngles(originVector.add(10.5, 4.25, 7.5), 0, 0);
        runner.setInvulnerable(true);
        NamedCrewCrossedEntity named = new NamedCrewCrossedEntity(ModEntities.NAMED_CREW_CROSSED, world);
        GameTestEntityAccess.restoreDefaultGoals(named);
        GameTestEntityAccess.clearTargetGoals(named);
        named.refreshPositionAndAngles(originVector.add(4.5, 4.25, 7.5), -90, 0);
        named.setPersistent();
        named.refreshBuildBlockBudget();
        named.setTarget(runner);
        if (!world.spawnEntity(named)) {
            named.discard(); runner.discard();
            c.assertTrue(false, "DRY_SETTLE_INVALID could not spawn actual actor");
        }
        CrossedGroundMoveControl control = (CrossedGroundMoveControl) named.getMoveControl();
        int budget = named.getBuildBlocksAvailable();
        Vec3d[] previous = {named.getPos()}, previousRunner = {runner.getPos()};
        Vec3d[] priorVelocity = {named.getVelocity()};
        // Predeclared independent setup and physical clocks. Loaded blocks alone
        // are NOT evidence that a far-away entity is actually ticking.
        final int readinessDeadline = 360, landingDeadline = 90;
        Vec3d initialRunnerPosition = runner.getPos();
        int[] setupTicks = {0}, previousAge = {named.age}, readyStreak = {0};
        long[] previousWorldTick = {world.getTime()};
        boolean[] ready = {false};
        int[] elapsed = {0}, astray = {0}, crossingTicks = {0};
        boolean[] actualSwim = {false}, runnerLeft = {false};
        double[] runnerTravel = {0}, crossingRunnerTravel = {0};
        c.runAtEveryTick(() -> {
            try {
                int ageDelta = named.age - previousAge[0];
                long worldDelta = world.getTime() - previousWorldTick[0];
                previousAge[0] = named.age;
                previousWorldTick[0] = world.getTime();
                boolean loadedActor = world.getEntity(named.getUuid()) == named
                        && world.isChunkLoaded(new net.minecraft.util.math.ChunkPos(named.getBlockPos()).toLong());
                boolean sameTarget = named.getTarget() == runner && named.isAlive() && runner.isAlive()
                        && !runner.isCreative() && !runner.isSpectator();
                var readyObjective = named.getTraversalGoal().getObjective();
                boolean livePursuit = readyObjective != null && readyObjective.target() == runner
                        && GameTestEntityAccess.runningMoveGoals(named).contains(named.getTraversalGoal());
                if (!ready[0]) {
                    int setup = ++setupTicks[0];
                    double actorStep = named.getPos().distanceTo(previous[0]);
                    verifyMotion(c, named, previous, budget);
                    c.assertTrue(sameTarget && runner.getPos().squaredDistanceTo(initialRunnerPosition) < 1e-10,
                            "DRY_SETTLE_INVALID runner/target changed before readiness");
                    boolean actualTick = loadedActor && ageDelta == 1 && worldDelta == 1
                            && livePursuit && named.isTouchingWater() && control.isSwimPursuitActive()
                            && actorStep > .005;
                    readyStreak[0] = actualTick ? readyStreak[0] + 1 : 0;
                    if (setup == 1 || setup % 20 == 0 || ageDelta != 0 || readyStreak[0] > 0) {
                        com.branrod.crossednomad.CrossedNomad.LOGGER.info(
                                "DRY_SETTLE_READINESS setup={} world={} age={} ageDelta={} worldDelta={} loadedEntity={} livePursuit={} wet={} swim={} actorStep={} streak={} actor={} runner={}",
                                setup,world.getTime(),named.age,ageDelta,worldDelta,loadedActor,livePursuit,
                                named.isTouchingWater(),control.isSwimPursuitActive(),actorStep,readyStreak[0],
                                named.getPos(),runner.getPos());
                    }
                    if (readyStreak[0] >= 2) {
                        ready[0] = true;
                        actualSwim[0] = true;
                        priorVelocity[0] = named.getVelocity();
                        com.branrod.crossednomad.CrossedNomad.LOGGER.info(
                                "DRY_SETTLE_READY setup={} world={} age={} actor={} runner={} landingDeadline={}",
                                setup,world.getTime(),named.age,named.getPos(),runner.getPos(),landingDeadline);
                        // First actual runner movement occurs on the next callback.
                        return;
                    }
                    c.assertTrue(setup < readinessDeadline,
                            "DRY_SETTLE_INVALID setup never established actual entity ticks and autonomous swim");
                    return;
                }
                c.assertTrue(loadedActor && ageDelta == 1 && worldDelta == 1 && sameTarget,
                        "DRY_SETTLE_INVALID actual entity ticking or target identity lost after readiness");
                int t = ++elapsed[0];
                Vec3d r = runner.getPos().subtract(originVector);
                Vec3d n = named.getPos().subtract(originVector);
                // Identical collision-limited runner movement after actual readiness.
                double dx = r.x < 14.5 ? .23 : r.x < 29.25 ? .32 : -.22;
                double dy = r.x < 14.5 && r.y < 6.05 ? .14 : r.x >= 14.5 ? -.08 : 0;
                runner.move(MovementType.SELF, new Vec3d(dx, dy, 0));
                double runnerStep = runner.getPos().distanceTo(previousRunner[0]);
                runnerTravel[0] += runnerStep;
                previousRunner[0] = runner.getPos();
                c.assertTrue(runnerStep <= 1.1, "runner must move physically");
                Vec3d prior = previous[0].subtract(originVector);
                verifyMotion(c, named, previous, budget);
                c.assertTrue(named.getTarget() == runner && named.isAlive() && runner.isAlive(),
                        "same live Survival target");
                boolean wet = named.isTouchingWater();
                boolean swim = control.isSwimPursuitActive();
                actualSwim[0] |= wet && swim;
                runnerLeft[0] |= r.x >= 14.5 && r.y >= 5.95 && runner.isOnGround()
                        && !c.getWorld().getFluidState(runner.getBlockPos()).isIn(net.minecraft.registry.tag.FluidTags.WATER);

                // Leaving the water: airborne or paddling over the lip toward a runner who is ahead on land.
                if (actualSwim[0] && runnerLeft[0] && n.x >= 12 && !named.isOnGround()) {
                    if (crossingTicks[0]++ == 0) { crossingRunnerTravel[0] = runnerTravel[0]; }
                    double ax = r.x - prior.x, az = r.z - prior.z, away = Math.hypot(ax, az);
                    double forward = ((n.x-prior.x)*ax + (n.z-prior.z)*az) / away;
                    double lateral = Math.abs((n.x-prior.x)*az - (n.z-prior.z)*ax) / away;
                    // The historical fault: an old heading held in the air, carrying the body aside or back.
                    astray[0] = forward <= .01 && (lateral >= .01 || forward <= -.01) ? astray[0] + 1 : 0;
                    c.assertTrue(astray[0] < 5, "WATER_HEADING_RED body carried away from the runner while leaving the water: actor=" + n);
                }
                // Real whole footprint contact, not just becoming dry above water.
                var body = named.getBoundingBox();
                boolean fullBank = !wet && named.isOnGround() && n.x >= 14.3;
                if (fullBank) {
                    for (int x=(int)Math.floor(body.minX+1e-6);x<=(int)Math.floor(body.maxX-1e-6);x++) {
                        for (int z=(int)Math.floor(body.minZ+1e-6);z<=(int)Math.floor(body.maxZ-1e-6);z++) {
                            BlockPos floor = new BlockPos(x,(int)Math.floor(named.getY()-.001),z);
                            fullBank &= world.getBlockState(floor).isOf(Blocks.STONE)
                                    && world.getFluidState(floor).isEmpty();
                        }
                    }
                }
                if (fullBank && runnerLeft[0] && actualSwim[0]) {
                    com.branrod.crossednomad.CrossedNomad.LOGGER.info(
                            "WATER_HEADING_LANDED t={} actor={} crossingTicks={} runnerTravel={}",t,n,crossingTicks[0],runnerTravel[0]);
                    c.assertTrue(crossingTicks[0]>=2 && runnerTravel[0]>=10
                                    && runnerTravel[0]-crossingRunnerTravel[0]>=.1,
                            "WATER_HEADING_INVALID missing real crossing or moving target");
                    named.discard(); runner.discard(); releaseChunks.run(); c.complete();
                    return;
                }
                c.assertTrue(t < landingDeadline, "WATER_HEADING_RED no grounded bank contact in time: actor=" + n);
            } catch (RuntimeException | Error failure) {
                named.discard(); runner.discard(); releaseChunks.run(); throw failure;
            }
        });
        } catch (RuntimeException | Error setupFailure) {
            releaseChunks.run();
            throw setupFailure;
        }
    }

    @GameTest(templateName = ARENA, batchId = "named_water_integrated_dry_settlement", tickLimit = 600, required = true)
    public void namedOwnedDryExitSettlesWithoutLiftInvalidation(TestContext c) {
        // The test server chooses a random world spawn millions of blocks away.
        // Pin this diagnostic alone to the historical original lip coordinates.
        // No global server settings or original tests are changed.
        var world = c.getWorld();
        BlockPos origin = new BlockPos(36, 71, -7);
        Vec3d originVector = new Vec3d(origin.getX(), origin.getY(), origin.getZ());
        c.assertTrue(c.getAbsolute(Vec3d.ZERO).squaredDistanceTo(originVector) > 128.0 * 128.0,
                "DRY_SETTLE_INVALID fixed diagnostic region overlaps test structures");
        java.util.List<net.minecraft.util.math.ChunkPos> addedChunks = new java.util.ArrayList<>();
        Runnable releaseChunks = () -> {
            for (var chunk : addedChunks) {
                world.setChunkForced(chunk.x, chunk.z, false);
            }
        };
        try {
            for (int cx = 2; cx <= 4; cx++) {
                for (int cz = -1; cz <= 0; cz++) {
                    var chunk = new net.minecraft.util.math.ChunkPos(cx, cz);
                    if (!world.getForcedChunks().contains(chunk.toLong())) {
                        world.setChunkForced(cx, cz, true);
                        addedChunks.add(chunk);
                    }
                    world.getChunk(cx, cz);
                }
            }
            // Recreate the original local arena's air volume in the fixed region.
            for (int x = 0; x < 32; x++) {
                for (int z = 0; z < 16; z++) {
                    for (int y = 0; y < 16; y++) {
                        world.setBlockState(origin.add(x,y,z), Blocks.AIR.getDefaultState(), 3);
                    }
                }
            }
            com.branrod.crossednomad.CrossedNomad.LOGGER.info("DRY_SETTLE_FIXED_SITE origin={} chunks={}",origin,addedChunks);
        // Broad local cross-section of the original open bank, with side containment
        // well away from the central pursuit. No artificial narrow corridor.
        for (int x = 1; x <= 30; x++) {
            for (int z = 1; z <= 14; z++) {
                world.setBlockState(origin.add(x, 1, z), Blocks.STONE.getDefaultState(), 3);
                int bottom = x <= 10 ? 2 : x == 11 ? 3 : x == 12 ? 4 : x == 13 ? 5 : 6;
                for (int y = 2; y <= 5; y++) {
                    boolean wall = x == 1 || z == 1 || z == 14;
                    world.setBlockState(origin.add(x, y, z), (wall || y < bottom ? Blocks.STONE : Blocks.WATER).getDefaultState(), 3);
                }
            }
        }
        for (int x = 10; x <= 14; x++) {
            int bottom = x - 8;
            c.assertTrue(world.getBlockState(origin.add(x, bottom - 1, 7)).isOf(Blocks.STONE),
                    "original ramp floor witness x=" + x);
            for (int y = bottom; y <= 5; y++) {
                c.assertTrue(world.getBlockState(origin.add(x, y, 7)).isOf(Blocks.WATER),
                        "original source water witness x=" + x + " y=" + y);
            }
            c.assertTrue(world.getBlockState(origin.add(x, 6, 7)).isAir(), "clear air above original ramp");
        }
        PlayerEntity runner = c.createMockPlayer(GameMode.SURVIVAL);
        runner.refreshPositionAndAngles(originVector.add(10.5, 4.25, 7.5), 0, 0);
        runner.setInvulnerable(true);
        NamedCrewCrossedEntity named = new NamedCrewCrossedEntity(ModEntities.NAMED_CREW_CROSSED, world);
        GameTestEntityAccess.restoreDefaultGoals(named);
        GameTestEntityAccess.clearTargetGoals(named);
        named.refreshPositionAndAngles(originVector.add(4.5, 4.25, 7.5), -90, 0);
        named.setPersistent();
        named.refreshBuildBlockBudget();
        named.setTarget(runner);
        if (!world.spawnEntity(named)) {
            named.discard(); runner.discard();
            c.assertTrue(false, "DRY_SETTLE_INVALID could not spawn actual actor");
        }
        CrossedGroundMoveControl control = (CrossedGroundMoveControl) named.getMoveControl();
        int budget = named.getBuildBlocksAvailable();
        Vec3d[] previous = {named.getPos()}, previousRunner = {runner.getPos()};
        Vec3d[] priorVelocity = {named.getVelocity()};
        // Predeclared independent setup and physical clocks. Loaded blocks alone
        // are NOT evidence that a far-away entity is actually ticking.
        final int readinessDeadline = 360, landingDeadline = 90;
        Vec3d initialRunnerPosition = runner.getPos();
        int[] setupTicks = {0}, previousAge = {named.age}, readyStreak = {0};
        long[] previousWorldTick = {world.getTime()};
        boolean[] ready = {false};
        int[] elapsed = {0}, lifted = {0}, groundedAt = {-1};
        boolean[] actualSwim = {false}, runnerLeft = {false}, overBank = {false};
        double[] runnerTravel = {0}, landedX = {0};
        final double bankLevel = originVector.y + 6;
        c.runAtEveryTick(() -> {
            try {
                int ageDelta = named.age - previousAge[0];
                long worldDelta = world.getTime() - previousWorldTick[0];
                previousAge[0] = named.age;
                previousWorldTick[0] = world.getTime();
                boolean loadedActor = world.getEntity(named.getUuid()) == named
                        && world.isChunkLoaded(new net.minecraft.util.math.ChunkPos(named.getBlockPos()).toLong());
                boolean sameTarget = named.getTarget() == runner && named.isAlive() && runner.isAlive()
                        && !runner.isCreative() && !runner.isSpectator();
                var readyObjective = named.getTraversalGoal().getObjective();
                boolean livePursuit = readyObjective != null && readyObjective.target() == runner
                        && GameTestEntityAccess.runningMoveGoals(named).contains(named.getTraversalGoal());
                if (!ready[0]) {
                    int setup = ++setupTicks[0];
                    double actorStep = named.getPos().distanceTo(previous[0]);
                    verifyMotion(c, named, previous, budget);
                    c.assertTrue(sameTarget && runner.getPos().squaredDistanceTo(initialRunnerPosition) < 1e-10,
                            "DRY_SETTLE_INVALID runner/target changed before readiness");
                    boolean actualTick = loadedActor && ageDelta == 1 && worldDelta == 1
                            && livePursuit && named.isTouchingWater() && control.isSwimPursuitActive()
                            && actorStep > .005;
                    readyStreak[0] = actualTick ? readyStreak[0] + 1 : 0;
                    if (setup == 1 || setup % 20 == 0 || ageDelta != 0 || readyStreak[0] > 0) {
                        com.branrod.crossednomad.CrossedNomad.LOGGER.info(
                                "DRY_SETTLE_READINESS setup={} world={} age={} ageDelta={} worldDelta={} loadedEntity={} livePursuit={} wet={} swim={} actorStep={} streak={} actor={} runner={}",
                                setup,world.getTime(),named.age,ageDelta,worldDelta,loadedActor,livePursuit,
                                named.isTouchingWater(),control.isSwimPursuitActive(),actorStep,readyStreak[0],
                                named.getPos(),runner.getPos());
                    }
                    if (readyStreak[0] >= 2) {
                        ready[0] = true;
                        actualSwim[0] = true;
                        priorVelocity[0] = named.getVelocity();
                        com.branrod.crossednomad.CrossedNomad.LOGGER.info(
                                "DRY_SETTLE_READY setup={} world={} age={} actor={} runner={} landingDeadline={}",
                                setup,world.getTime(),named.age,named.getPos(),runner.getPos(),landingDeadline);
                        // First actual runner movement occurs on the next callback.
                        return;
                    }
                    c.assertTrue(setup < readinessDeadline,
                            "DRY_SETTLE_INVALID setup never established actual entity ticks and autonomous swim");
                    return;
                }
                c.assertTrue(loadedActor && ageDelta == 1 && worldDelta == 1 && sameTarget,
                        "DRY_SETTLE_INVALID actual entity ticking or target identity lost after readiness");
                int t = ++elapsed[0];
                Vec3d r = runner.getPos().subtract(originVector);
                Vec3d n = named.getPos().subtract(originVector);
                // Identical collision-limited runner movement after actual readiness.
                double dx = r.x < 14.5 ? .23 : r.x < 29.25 ? .32 : -.22;
                double dy = r.x < 14.5 && r.y < 6.05 ? .14 : r.x >= 14.5 ? -.08 : 0;
                runner.move(MovementType.SELF, new Vec3d(dx, dy, 0));
                double runnerStep = runner.getPos().distanceTo(previousRunner[0]);
                runnerTravel[0] += runnerStep;
                previousRunner[0] = runner.getPos();
                c.assertTrue(runnerStep <= 1.1, "runner must move physically");
                Vec3d prior = previous[0].subtract(originVector);
                verifyMotion(c, named, previous, budget);
                c.assertTrue(named.getTarget() == runner && named.isAlive() && runner.isAlive(),
                        "same live Survival target");
                boolean wet = named.isTouchingWater();
                boolean swim = control.isSwimPursuitActive();
                actualSwim[0] |= wet && swim;
                runnerLeft[0] |= r.x >= 14.5 && r.y >= 5.95 && runner.isOnGround()
                        && !c.getWorld().getFluidState(runner.getBlockPos()).isIn(net.minecraft.registry.tag.FluidTags.WATER);

                // Real whole footprint contact, not just becoming dry above water.
                var body = named.getBoundingBox();
                boolean fullBank = !wet && named.isOnGround() && n.x >= 14.3;
                if (fullBank) {
                    for (int x=(int)Math.floor(body.minX+1e-6);x<=(int)Math.floor(body.maxX-1e-6);x++) {
                        for (int z=(int)Math.floor(body.minZ+1e-6);z<=(int)Math.floor(body.maxZ-1e-6);z++) {
                            BlockPos floor = new BlockPos(x,(int)Math.floor(named.getY()-.001),z);
                            fullBank &= world.getBlockState(floor).isOf(Blocks.STONE)
                                    && world.getFluidState(floor).isEmpty();
                        }
                    }
                }
                if (groundedAt[0] < 0) {
                    // Over the bank and out of the water: only gravity may act until the feet are down.
                    if (!wet && actualSwim[0] && runnerLeft[0] && n.x >= 14.3) {
                        if (overBank[0] && priorVelocity[0].y < -.01 && n.y - prior.y > .015) { lifted[0]++; }
                        overBank[0] = true;
                        c.assertTrue(lifted[0] <= 1, "DRY_POST_LIP_RED falling body lifted again over the bank: actor=" + n);
                        c.assertTrue(named.getY() <= bankLevel + .85, "DRY_POST_LIP_RED carried too high over the bank: actor=" + n);
                    }
                    if (fullBank && actualSwim[0] && runnerLeft[0]) {
                        com.branrod.crossednomad.CrossedNomad.LOGGER.info("DRY_POST_LIP_LANDED t={} lifted={} actor={}",t,lifted[0],n);
                        c.assertTrue(Math.abs(named.getY()-bankLevel) < .001 && runnerTravel[0] >= 10,
                                "DRY_POST_LIP_INVALID no landing on exact bank level: actor=" + n);
                        groundedAt[0] = t;
                        landedX[0] = n.x;
                    }
                    c.assertTrue(t < landingDeadline, "DRY_POST_LIP_RED no grounded landing in time: actor=" + n);
                } else {
                    c.assertTrue(!wet && named.getY() >= bankLevel - .001, "DRY_POST_LIP_RED slipped back off the bank: actor=" + n);
                    if (t >= groundedAt[0] + 20) {
                        c.assertTrue(n.x - landedX[0] >= 1.5, "DRY_POST_LIP_RED stalled after landing: actor=" + n);
                        named.discard(); runner.discard(); releaseChunks.run(); c.complete();
                        return;
                    }
                }
                priorVelocity[0] = named.getVelocity();
            } catch (RuntimeException | Error failure) {
                named.discard(); runner.discard(); releaseChunks.run(); throw failure;
            }
        });
        } catch (RuntimeException | Error setupFailure) {
            releaseChunks.run();
            throw setupFailure;
        }
    }

    private static PlayerEntity runner(TestContext c, Vec3d position) {
        PlayerEntity player = c.createMockPlayer(GameMode.SURVIVAL);
        player.refreshPositionAndAngles(c.getAbsolute(position), 0, 0);
        player.setInvulnerable(true);
        return player;
    }

    private static NamedCrewCrossedEntity named(TestContext c, PlayerEntity player, Vec3d position) {
        NamedCrewCrossedEntity actor = c.spawnEntity(ModEntities.NAMED_CREW_CROSSED, BlockPos.ofFloored(position));
        GameTestEntityAccess.restoreDefaultGoals(actor);
        GameTestEntityAccess.clearTargetGoals(actor);
        actor.refreshPositionAndAngles(c.getAbsolute(position), -90, 0);
        actor.setPersistent();
        actor.refreshBuildBlockBudget();
        actor.setTarget(player);
        return actor;
    }

    /** Deep pool with solid one-block-above-water banks, enclosed against runoff. */
    private static void pool(TestContext c) {
        for (int x = 1; x <= 30; x++) {
            for (int z = 2; z <= 10; z++) {
                c.setBlockState(new BlockPos(x, 1, z), Blocks.STONE);
                for (int y = 2; y <= 5; y++) {
                    boolean bank = x <= 5 || x >= 23 || z == 2 || z == 10;
                    c.setBlockState(new BlockPos(x, y, z), bank ? Blocks.STONE : Blocks.WATER);
                }
            }
        }
    }
}
