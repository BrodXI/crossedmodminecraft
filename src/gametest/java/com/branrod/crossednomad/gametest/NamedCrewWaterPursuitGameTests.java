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
        int[] ticks = {0}, blockedAt = {-1};
        BlockPos[] blocked = {null};
        net.minecraft.util.math.Box[] column = {null};
        boolean[] changedRoute = {false};
        java.util.regex.Pattern action = java.util.regex.Pattern.compile("terrain WATER_EXIT (\\d+)/(\\d+) @(-?\\d+),(-?\\d+),(-?\\d+)");
        c.runAtEveryTick(() -> {
            try {
                int tick = ++ticks[0];
                Vec3d n = c.getRelative(named.getPos());
                Vec3d r = c.getRelative(runner.getPos());
                runner.move(MovementType.SELF, new Vec3d(r.x < 28.5 ? .025 : 0, 0, 0));
                verifyMotion(c, named, previous, budget);
                c.assertTrue(named.getTarget() == runner && named.isAlive(), "same live runner");
                String state = named.getTraversalGoal().getDebugSummary();
                java.util.regex.Matcher m = action.matcher(state);
                if (blockedAt[0] < 0 && named.isTouchingWater() && m.find()) {
                    BlockPos destination = new BlockPos(Integer.parseInt(m.group(3)), Integer.parseInt(m.group(4)), Integer.parseInt(m.group(5)));
                    if (c.getWorld().getFluidState(destination).isIn(net.minecraft.registry.tag.FluidTags.WATER)
                            && destination.getX() + .5 - named.getX() >= .75
                            && Math.abs(destination.getZ() + .5 - named.getZ()) < .3
                            && Math.abs(destination.getY() + .25 - named.getY()) < .6) {
                        BlockPos relative = BlockPos.ofFloored(c.getRelative(Vec3d.ofBottomCenter(destination)));
                        column[0] = new net.minecraft.util.math.Box(destination.getX(), destination.getY()-3,
                                destination.getZ(), destination.getX()+1, destination.getY()+6, destination.getZ()+1);
                        c.assertTrue(!named.getBoundingBox().intersects(column[0]), "obstruction must not spawn inside actor");
                        for (int y = 2; y <= 10; y++) {
                            c.setBlockState(new BlockPos(relative.getX(), y, relative.getZ()), Blocks.BEDROCK);
                        }
                        blocked[0] = destination;
                        blockedAt[0] = tick;
                        com.branrod.crossednomad.CrossedNomad.LOGGER.info("NAMED_WET_EXIT_BLOCK t={} actor={} state={}", tick, n, state);
                    }
                }
                if (blockedAt[0] >= 0) {
                    c.assertTrue(!named.getBoundingBox().contract(.001).intersects(column[0]),
                            "swim steering must never enter the newly blocked column");
                    c.assertTrue(c.getWorld().getBlockState(blocked[0]).isOf(Blocks.BEDROCK), "obstruction remains intact");
                    java.util.regex.Matcher live = action.matcher(state);
                    if (tick > blockedAt[0] && (!live.find()
                            || !new BlockPos(Integer.parseInt(live.group(3)), Integer.parseInt(live.group(4)),
                                    Integer.parseInt(live.group(5))).equals(blocked[0]))) {
                        changedRoute[0] = true;
                    }
                    if (tick == blockedAt[0] + 3) {
                        c.assertTrue(changedRoute[0], "actual blocked wet waypoint must lose its authority promptly: " + state);
                    }
                    if (changedRoute[0] && n.x >= 23 && named.isOnGround() && !named.isTouchingWater()
                            && CrossedNavigationHelper.isReadyForMelee(named, runner)) {
                        com.branrod.crossednomad.CrossedNomad.LOGGER.info("NAMED_WET_EXIT_BLOCK_REPLAN t={} actor={}", tick, n);
                        named.discard(); runner.discard(); c.complete();
                    }
                }
                if (tick == 30) { c.assertTrue(blockedAt[0] >= 0, "must block an actual owned wet waypoint"); }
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
        BlockPos[] waypoint = {null};
        boolean[] verified = {false};
        java.util.regex.Pattern action = java.util.regex.Pattern.compile("terrain WATER_EXIT (\\d+)/(\\d+) @(-?\\d+),(-?\\d+),(-?\\d+)");
        c.runAtEveryTick(() -> {
            try {
                int tick = ++elapsed[0];
                Vec3d n = c.getRelative(named.getPos());
                Vec3d r = c.getRelative(runner.getPos());
                runner.move(MovementType.SELF, new Vec3d(r.x < 28.5 ? 0.025 : 0, 0, 0));
                verifyMotion(c, named, previous, budget);
                c.assertTrue(named.getTarget() == runner && named.isAlive(), "same live dry runner");
                String state = named.getTraversalGoal().getDebugSummary();
                java.util.regex.Matcher m = action.matcher(state);
                if (started[0] < 0 && named.isTouchingWater() && m.find()) {
                    BlockPos destination = new BlockPos(Integer.parseInt(m.group(3)), Integer.parseInt(m.group(4)), Integer.parseInt(m.group(5)));
                    if (c.getWorld().getFluidState(destination).isIn(net.minecraft.registry.tag.FluidTags.WATER)
                            && destination.getX() + .5 - named.getX() >= .75
                            && Math.abs(destination.getZ() + .5 - named.getZ()) < .3
                            && Math.abs(destination.getY() + .25 - named.getY()) < .6) {
                        started[0] = tick;
                        startX[0] = n.x;
                        waypoint[0] = destination;
                        com.branrod.crossednomad.CrossedNomad.LOGGER.info("NAMED_WET_EXIT_START t={} pos={} state={}", tick, n, state);
                    }
                }
                if (started[0] >= 0 && !verified[0] && tick == started[0] + 12) {
                    String evidence = "dx=" + (n.x-startX[0]) + " start=" + startX[0] + " now=" + n + " waypoint=" + waypoint[0] + " state=" + state;
                    com.branrod.crossednomad.CrossedNomad.LOGGER.info("NAMED_WET_EXIT_12T {}", evidence);
                    c.assertTrue(named.isTouchingWater() && named.getTraversalGoal().isWaterExitActive(),
                            "must still execute the actual wet exit route: " + evidence);
                    c.assertTrue(n.x - startX[0] >= .60,
                            "unobstructed certified wet waypoint must advance at swim pace: " + evidence);
                    verified[0] = true;
                }
                if (tick == 60) { c.assertTrue(verified[0], "must observe actual eastward wet waypoint"); }
                if (verified[0] && n.x >= 23 && named.isOnGround() && !named.isTouchingWater()
                        && CrossedNavigationHelper.isReadyForMelee(named, runner)) {
                    named.discard(); runner.discard(); c.complete();
                }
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
        boolean[] sawSwim = {false}, sawExit = {false};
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
                    c.assertTrue(lastWet[0] != null && named.isTouchingWater() && n.x < 15.0
                            && !named.getTraversalGoal().isWaterExitActive(),
                            "must invalidate an actual dry-target swim witness before ordinary exit admission");
                    c.assertTrue(c.getBlockState(lastWet[0]).isOf(Blocks.WATER), "last wet target cell must still contain real water");
                    c.setBlockState(lastWet[0], Blocks.BEDROCK);
                    blockedAt[0] = tick;
                    com.branrod.crossednomad.CrossedNomad.LOGGER.info("NAMED_DRY_WITNESS_BLOCK t={} cell={} named={}", tick, lastWet[0], n);
                }
                if (blockedAt[0] >= 0 && tick >= blockedAt[0] + 2) {
                    c.assertTrue(!control.isSwimPursuitActive(), "blocked wet witness must revoke the dry-target swim command");
                    c.assertTrue(c.getBlockState(lastWet[0]).isOf(Blocks.BEDROCK), "blocked witness must remain intact");
                    sawExit[0] |= named.getTraversalGoal().isWaterExitActive();
                    if (sawExit[0]) {
                        com.branrod.crossednomad.CrossedNomad.LOGGER.info("NAMED_DRY_WITNESS_REVOKED t={} named={} exit={}", tick, n, sawExit[0]);
                        named.discard(); runner.discard(); c.complete();
                    }
                }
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
        final int readinessDeadline = 360, physicalDeadline = 200;
        Vec3d initialRunnerPosition = runner.getPos();
        int[] setupTicks = {0}, previousAge = {named.age}, readyStreak = {0};
        long[] previousWorldTick = {world.getTime()};
        boolean[] ready = {false};
        int[] elapsed = {0}, qualifiedAt = {-1}, stuck = {0}, maxStuck = {0}, crossingTicks = {0};
        boolean[] actualSwim = {false}, runnerLeft = {false}, previousQualified = {false}, witnessedBank = {false};
        Object[] qualifiedPlan = {null};
        float[] priorYaw = {named.getYaw()};
        String[] priorState = {""};
        long[] priorInvalidationAt = {-1};
        boolean[] wrongHeadingInvalidated = {false};
        BlockPos[] qualifiedStand = {null};
        double[] runnerTravel = {0}, qualifiedRunnerTravel = {0};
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
                                "DRY_SETTLE_READY setup={} world={} age={} actor={} runner={} physicalDeadline={}",
                                setup,world.getTime(),named.age,named.getPos(),runner.getPos(),physicalDeadline);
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

                var goal = named.getTraversalGoal();
                Object executor = shallowLipRead(shallowLipRead(goal, "waterExit"), "executor");
                Object plan = shallowLipRead(executor, "plan");
                int index = (Integer) shallowLipRead(executor, "actionIndex");
                boolean active = goal.isWaterExitActive();
                String state = String.valueOf(shallowLipRead(control, "state"));
                float yaw = named.getYaw();
                double aimX = control.getTargetX(), aimY = control.getTargetY(), aimZ = control.getTargetZ();
                Vec3d p = named.getPos();
                double dxAim = aimX-p.x, dzAim = aimZ-p.z;
                double aimDistance = Math.hypot(dxAim,dzAim);
                float wantedYaw = (float)(Math.toDegrees(Math.atan2(dzAim,dxAim))-90.0);
                float headingError = Math.abs(net.minecraft.util.math.MathHelper.wrapDegrees(wantedYaw-yaw));
                float yawStep = Math.abs(net.minecraft.util.math.MathHelper.wrapDegrees(yaw-priorYaw[0]));
                double forward = aimDistance > .001 ? ((n.x-prior.x)*dxAim+(n.z-prior.z)*dzAim)/aimDistance : 0;
                double lateral = aimDistance > .001 ? Math.abs((n.x-prior.x)*dzAim-(n.z-prior.z)*dxAim)/aimDistance : 0;
                boolean qualified = false, claim = false, sweep = false, transition = false, corridor = false;
                boolean exactAim = false, initialized = false;
                BlockPos stand = null;
                double standY = Double.NaN;
                if (active && plan != null) {
                    var actions = (java.util.List<?>) shallowLipCall(plan,"actions",new Class<?>[0]);
                    if (index == actions.size()-1) {
                        Object action = actions.get(index);
                        stand = (BlockPos) shallowLipCall(action,"standPos",new Class<?>[0]);
                        BlockPos source = (BlockPos) shallowLipCall(action,"sourcePos",new Class<?>[0]);
                        standY = (Double) shallowLipCall(executor,"getStandY",new Class<?>[]{BlockPos.class},stand);
                        exactAim = aimX == stand.getX()+.5 && aimY == standY && aimZ == stand.getZ()+.5;
                        initialized = (Integer) shallowLipRead(executor,"initializedActionIndex") == index;
                        claim = (Integer) shallowLipRead(executor,"claimedActionIndex") == index
                                && (Boolean) shallowLipCall(executor,"isValid",new Class<?>[]{long.class},world.getTime());
                        boolean dryStand = (Boolean) shallowLipCall(executor,"isLiveStandStaticallySafe",
                                new Class<?>[]{BlockPos.class},stand);
                        if (dryStand && standY > source.getY() && !wet && !swim && !named.isOnGround()
                                && p.y >= standY+.015 && p.y <= standY+.85 && exactAim) {
                            sweep = (Boolean) shallowLipCall(executor,"isLiveActualWaterSteeringSweepSafe",
                                    new Class<?>[]{double.class,double.class,double.class},aimX,aimY,aimZ);
                            transition = (Boolean) shallowLipCall(executor,"isLiveWaterTransitionSafe",
                                    new Class<?>[]{BlockPos.class,BlockPos.class,boolean.class},source,stand,true);
                            corridor = p.x >= Math.min(source.getX()+.5,aimX)-.45
                                    && p.x <= Math.max(source.getX()+.5,aimX)+.45
                                    && p.z >= Math.min(source.getZ()+.5,aimZ)-.45
                                    && p.z <= Math.max(source.getZ()+.5,aimZ)+.45;
                            qualified = initialized && claim && sweep && transition && corridor
                                    && actualSwim[0] && runnerLeft[0] && livePursuit && !named.horizontalCollision
                                    && named.getNavigation().isIdle();
                            if (qualified) {
                                crossingTicks[0]++;
                                if (qualifiedAt[0] < 0) {
                                    qualifiedAt[0] = t;
                                    qualifiedRunnerTravel[0] = runnerTravel[0];
                                }
                            }
                        }
                    }
                }
                // A fresh owner-issued aim exists, but vanilla airborne JUMPING
                // retains the previous heading despite another moveTo request.
                boolean wrong = qualified && previousQualified[0] && plan == qualifiedPlan[0]
                        && stand.equals(qualifiedStand[0]) && state.equals("JUMPING")
                        && priorState[0].equals("JUMPING") && headingError >= 60 && yawStep < .01
                        && lateral >= .01 && forward <= .01;
                if (wrong) {
                    maxStuck[0] = Math.max(maxStuck[0],++stuck[0]);
                } else { stuck[0] = 0; }
                long invalidAt = (Long) shallowLipRead(executor,"lastInvalidationAt");
                Object invalid = shallowLipRead(executor,"lastInvalidation");
                if (invalidAt > priorInvalidationAt[0] && maxStuck[0] >= 5
                        && "TRANSIENT_WORLD_STATE".equals(String.valueOf(invalid))) {
                    wrongHeadingInvalidated[0] = true;
                    com.branrod.crossednomad.CrossedNomad.LOGGER.info(
                            "WATER_HEADING_INVALIDATED t={} world={} maxStuck={} invalid={} invalidAt={}",
                            t,world.getTime(),maxStuck[0],invalid,invalidAt);
                }
                if (qualified) { qualifiedPlan[0] = plan; qualifiedStand[0] = stand; }
                previousQualified[0] = qualified;
                priorState[0] = state;
                priorYaw[0] = yaw;
                priorInvalidationAt[0] = invalidAt;
                if (t % 10 == 0 || qualified || (runnerLeft[0] && n.x >= 13)) {
                    com.branrod.crossednomad.CrossedNomad.LOGGER.info(
                            "WATER_HEADING_TRACE t={} world={} age={} actor={} runner={} wet={} swim={} ground={} collisionH={} velocity={} yaw={} wanted={} error={} yawStep={} state={} aim=({},{},{}) stand={} standY={} initialized={} claim={} sweep={} transition={} corridor={} exactAim={} qualified={} forward={} lateral={} wrong={} streak={} maxStreak={} owner={} invalid={}",
                            t,world.getTime(),named.age,n,r,wet,swim,named.isOnGround(),named.horizontalCollision,
                            named.getVelocity(),yaw,wantedYaw,headingError,yawStep,state,aimX,aimY,aimZ,stand,standY,
                            initialized,claim,sweep,transition,corridor,exactAim,qualified,forward,lateral,wrong,stuck[0],maxStuck[0],
                            goal.getDebugSummary(),invalid);
                }
                // Real whole footprint contact, not just becoming dry above water.
                var body = named.getBoundingBox();
                boolean fullBank = !wet && named.isOnGround() && n.x >= 14.3;
                if (fullBank) {
                    for (int x=(int)Math.floor(body.minX+1e-6);x<=(int)Math.floor(body.maxX-1e-6);x++) {
                        for (int z=(int)Math.floor(body.minZ+1e-6);z<=(int)Math.floor(body.maxZ-1e-6);z++) {
                            BlockPos floor = new BlockPos(x,(int)Math.floor(p.y-.001),z);
                            fullBank &= world.getBlockState(floor).isOf(Blocks.STONE)
                                    && world.getFluidState(floor).isEmpty();
                        }
                    }
                }
                if (fullBank && runnerLeft[0] && actualSwim[0]) {
                    c.assertTrue(qualifiedAt[0]>=0 && crossingTicks[0]>=2 && runnerTravel[0]>=10
                                    && runnerTravel[0]-qualifiedRunnerTravel[0]>=.1,
                            "WATER_HEADING_INVALID missing real owned crossing or moving target");
                    witnessedBank[0] = true;
                    com.branrod.crossednomad.CrossedNomad.LOGGER.info(
                            "WATER_HEADING_LANDED t={} actor={} crossingTicks={} maxStuck={} invalidated={}",
                            t,n,crossingTicks[0],maxStuck[0],wrongHeadingInvalidated[0]);
                    c.assertTrue(maxStuck[0]<5 && !wrongHeadingInvalidated[0],
                            "WATER_HEADING_RED sustained stale JUMPING heading and wrong movement even before eventual contact");
                    named.discard(); runner.discard(); releaseChunks.run(); c.complete();
                }
                if (t == physicalDeadline) {
                    c.assertTrue(maxStuck[0]>=5 && wrongHeadingInvalidated[0] && !witnessedBank[0],
                            "WATER_HEADING_INVALID missing qualified sustained controller/heading stall; max="+maxStuck[0]);
                    c.assertTrue(false, "WATER_HEADING_RED repeated stale JUMPING heading on certified owned dry exit; max="
                            +maxStuck[0]+" crossingTicks="+crossingTicks[0]+" no grounded bank contact");
                }
            } catch (RuntimeException | Error failure) {
                named.discard(); runner.discard(); releaseChunks.run(); throw failure;
            }
        });
        } catch (RuntimeException | Error setupFailure) {
            releaseChunks.run();
            throw setupFailure;
        }
    }

    @GameTest(templateName = ARENA, batchId = "named_water_dry_claim_observation", tickLimit = 600, required = true)
    public void namedTwoActorsNaturallyShareDryBank(TestContext c) {
        // The test server chooses a random world spawn millions of blocks away.
        // Use the same historical-coordinate lip as the qualified single-actor witness.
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
        NamedCrewCrossedEntity follower = new NamedCrewCrossedEntity(ModEntities.NAMED_CREW_CROSSED, world);
        GameTestEntityAccess.restoreDefaultGoals(follower);
        GameTestEntityAccess.clearTargetGoals(follower);
        // Only initial placement differs: a separate body one block behind the first.
        // Both actors acquire all movement routes and claims autonomously.
        follower.refreshPositionAndAngles(originVector.add(3.5, 4.25, 7.5), -90, 0);
        follower.setPersistent();
        follower.refreshBuildBlockBudget();
        follower.setTarget(runner);
        if (!world.spawnEntity(follower)) {
            named.discard(); follower.discard(); runner.discard();
            c.assertTrue(false,"DRY_CLAIM_INVALID could not spawn second actor");
        }
        NamedCrewCrossedEntity[] actors = {named, follower};
        Vec3d[] previous = {named.getPos(),follower.getPos()};
        int[] budgets = {named.getBuildBlocksAvailable(),follower.getBuildBlocksAvailable()};
        int[] ages = {named.age,follower.age}, groundedAt = {-1,-1};
        int[] denied = {0,0}, deniedStreak = {0,0}, maxDenied = {0,0};
        int[] wetStillStreak = {0,0}, maxWetStill = {0,0}, alternative = {0,0};
        int[] setupTicks={0}, streak={0}, elapsed={0};
        boolean[] ready={false}, runnerLeft={false};
        Vec3d initialRunner=runner.getPos();
        Vec3d[] previousRunner={initialRunner};
        double[] runnerTravel={0};
        long[] previousWorld={world.getTime()};
        c.runAtEveryTick(() -> {
            try {
                long now=world.getTime(), worldDelta=now-previousWorld[0];
                previousWorld[0]=now;
                Vec3d[] before={previous[0],previous[1]};
                boolean actualReady=worldDelta==1;
                boolean ticked=worldDelta==1;
                for (int i=0;i<2;i++) {
                    var actor=actors[i];
                    var control=(CrossedGroundMoveControl)actor.getMoveControl();
                    boolean loaded=world.getEntity(actor.getUuid())==actor
                            && world.isChunkLoaded(new net.minecraft.util.math.ChunkPos(actor.getBlockPos()).toLong());
                    boolean actualTick=loaded && actor.age-ages[i]==1;
                    ages[i]=actor.age;
                    c.assertTrue(actor.getTarget()==runner && actor.isAlive() && runner.isAlive()
                                    && !runner.isCreative() && !runner.isSpectator(),
                            "DRY_CLAIM_INVALID live target changed");
                    var objective=actor.getTraversalGoal().getObjective();
                    boolean livePursuit=objective!=null && objective.target()==runner
                            && GameTestEntityAccess.runningMoveGoals(actor).contains(actor.getTraversalGoal());
                    Vec3d[] prior={before[i]};
                    verifyMotion(c,actor,prior,budgets[i]);
                    previous[i]=prior[0];
                    ticked &= actualTick;
                    actualReady &= actualTick && livePursuit && actor.isTouchingWater()
                            && control.isSwimPursuitActive() && actor.getPos().distanceTo(before[i])>.005;
                }
                if (!ready[0]) {
                    int setup=++setupTicks[0];
                    c.assertTrue(runner.getPos().squaredDistanceTo(initialRunner)<1e-10,
                            "DRY_CLAIM_INVALID runner moved before both actors were ready");
                    streak[0]=actualReady?streak[0]+1:0;
                    if (setup==1 || setup%20==0 || streak[0]>0) {
                        com.branrod.crossednomad.CrossedNomad.LOGGER.info(
                                "DRY_CLAIM_READINESS setup={} world={} ages={}/{} readyStreak={} actors={}/{}",
                                setup,now,ages[0],ages[1],streak[0],named.getPos(),follower.getPos());
                    }
                    if (streak[0]>=2) {
                        ready[0]=true;
                        com.branrod.crossednomad.CrossedNomad.LOGGER.info(
                                "DRY_CLAIM_READY setup={} world={} actorA={} actorB={} runner={} physicalDeadline=200",
                                setup,now,named.getPos(),follower.getPos(),runner.getPos());
                        return;
                    }
                    c.assertTrue(setup<360,"DRY_CLAIM_INVALID both actors never actually ticked/swum");
                    return;
                }
                c.assertTrue(ticked,"DRY_CLAIM_INVALID entity ticking interrupted");
                int t=++elapsed[0];
                Vec3d r=runner.getPos().subtract(originVector);
                runnerLeft[0] |= r.x>=14.5 && r.y>=5.95 && runner.isOnGround()
                        && !world.getFluidState(runner.getBlockPos()).isIn(net.minecraft.registry.tag.FluidTags.WATER);
                double dx=r.x<14.5?.23:r.x<29.25?.32:-.22;
                double dy=r.x<14.5 && r.y<6.05?.14:r.x>=14.5?-.08:0;
                runner.move(MovementType.SELF,new Vec3d(dx,dy,0));
                double step=runner.getPos().distanceTo(previousRunner[0]);
                c.assertTrue(step<=1.1,"DRY_CLAIM_INVALID runner did not move physically");
                runnerTravel[0]+=step;
                previousRunner[0]=runner.getPos();
                DryClaimSample[] samples={dryClaimSample(named,now),dryClaimSample(follower,now)};
                for (int i=0;i<2;i++) {
                    var actor=actors[i];
                    var other=actors[1-i];
                    var own=samples[i];
                    var peer=samples[1-i];
                    Vec3d p=actor.getPos(), local=p.subtract(originVector);
                    boolean wet=actor.isTouchingWater();
                    boolean swim=((CrossedGroundMoveControl)actor.getMoveControl()).isSwimPursuitActive();
                    double flatStep=Math.hypot(p.x-before[i].x,p.z-before[i].z);
                    // The executor has actually entered its denied-claim wait path,
                    // and the other real actor currently owns that exact dry stand.
                    boolean deniedNow=own.finalDry() && peer.finalDry() && !own.claimed()
                            && own.waitExpires()>now && own.valid() && peer.claimed() && peer.valid()
                            && own.stand().equals(peer.stand()) && own.transition();
                    BlockPos alt=null;
                    if (deniedNow) {
                        denied[i]++;
                        maxDenied[i]=Math.max(maxDenied[i],++deniedStreak[i]);
                        alt=clearAdjacentDryClaimCandidate(actor,other,runner,own);
                        if (alt!=null) { alternative[i]++; }
                        if (wet && !swim && flatStep<=1e-9) {
                            maxWetStill[i]=Math.max(maxWetStill[i],++wetStillStreak[i]);
                        } else { wetStillStreak[i]=0; }
                    } else { deniedStreak[i]=0; wetStillStreak[i]=0; }
                    if (t%10==0 || deniedNow || (runnerLeft[0] && local.x>=13)) {
                        com.branrod.crossednomad.CrossedNomad.LOGGER.info(
                                "DRY_CLAIM_TRACE t={} world={} actor={} uuid={} p={} runner={} wet={} swim={} grounded={} velocity={} flatStep={} source={} stand={} initialized={} claim={} valid={} transition={} waitExpires={} denied={} streak={} wetStill={} alternateCandidate={} peer={} peerStand={} peerClaim={} owner={}",
                                t,now,i,actor.getUuid(),local,r,wet,swim,actor.isOnGround(),actor.getVelocity(),flatStep,
                                own.source(),own.stand(),own.initialized(),own.claimed(),own.valid(),own.transition(),
                                own.waitExpires(),deniedNow,deniedStreak[i],wetStillStreak[i],alt,other.getUuid(),peer.stand(),
                                peer.claimed(),actor.getTraversalGoal().getDebugSummary());
                    }
                    // Real whole-footprint contact with the dry open bank.
                    boolean bank=!wet && actor.isOnGround() && local.x>=14.3 && local.y>=5.999;
                    if (bank) {
                        var box=actor.getBoundingBox();
                        for (int x=(int)Math.floor(box.minX+1e-6);x<=(int)Math.floor(box.maxX-1e-6);x++) {
                            for (int z=(int)Math.floor(box.minZ+1e-6);z<=(int)Math.floor(box.maxZ-1e-6);z++) {
                                BlockPos floor=new BlockPos(x,(int)Math.floor(p.y-.001),z);
                                bank &= world.getBlockState(floor).isOf(Blocks.STONE) && world.getFluidState(floor).isEmpty();
                            }
                        }
                    }
                    if (bank && groundedAt[i]<0) {
                        groundedAt[i]=t;
                        com.branrod.crossednomad.CrossedNomad.LOGGER.info(
                                "DRY_CLAIM_BANK t={} actor={} p={}",t,i,local);
                    }
                }
                if (groundedAt[0]>=0 && groundedAt[1]>=0 && runnerLeft[0] && runnerTravel[0]>=10) {
                    // Observation, not an assertion that any lawful contention is a bug.
                    com.branrod.crossednomad.CrossedNomad.LOGGER.info(
                            "{} t={} denied={}/{} maxDenied={}/{} maxWetStill={}/{} alternateCandidateTicks={}/{} groundedAt={}/{}",
                            denied[0]+denied[1]>0?"DRY_CLAIM_OBSERVED":"DRY_CLAIM_NO_WITNESS",
                            t,denied[0],denied[1],maxDenied[0],maxDenied[1],maxWetStill[0],maxWetStill[1],
                            alternative[0],alternative[1],groundedAt[0],groundedAt[1]);
                    named.discard(); follower.discard(); runner.discard(); releaseChunks.run(); c.complete();
                }
                if (t==200) {
                    com.branrod.crossednomad.CrossedNomad.LOGGER.info(
                            "DRY_CLAIM_UNRESOLVED denied={}/{} maxDenied={}/{} maxWetStill={}/{} alternateCandidateTicks={}/{} groundedAt={}/{}",
                            denied[0],denied[1],maxDenied[0],maxDenied[1],maxWetStill[0],maxWetStill[1],
                            alternative[0],alternative[1],groundedAt[0],groundedAt[1]);
                    c.assertTrue(false,"DRY_CLAIM_INVALID two real bank contacts not established");
                }
            } catch (RuntimeException | Error failure) {
                named.discard(); follower.discard(); runner.discard(); releaseChunks.run(); throw failure;
            }
        });
        } catch (RuntimeException | Error setupFailure) {
            releaseChunks.run();
            throw setupFailure;
        }
    }

    /** Read-only receipt of actual executor state; no claim acquisition or release. */
    private record DryClaimSample(Object executor, BlockPos source, BlockPos stand, boolean finalDry,
                                  boolean initialized, boolean claimed, boolean valid,
                                  boolean transition, long waitExpires) {}

    private static DryClaimSample dryClaimSample(NamedCrewCrossedEntity actor,long now) {
        var goal=actor.getTraversalGoal();
        Object executor=shallowLipRead(shallowLipRead(goal,"waterExit"),"executor");
        Object plan=shallowLipRead(executor,"plan");
        int index=(Integer)shallowLipRead(executor,"actionIndex");
        if (goal.isWaterExitActive() && plan!=null) {
            var actions=(java.util.List<?>)shallowLipCall(plan,"actions",new Class<?>[0]);
            if (index==actions.size()-1) {
                Object action=actions.get(index);
                BlockPos source=(BlockPos)shallowLipCall(action,"sourcePos",new Class<?>[0]);
                BlockPos stand=(BlockPos)shallowLipCall(action,"standPos",new Class<?>[0]);
                boolean dry=(Boolean)shallowLipCall(executor,"isLiveStandStaticallySafe",new Class<?>[]{BlockPos.class},stand);
                boolean valid=(Boolean)shallowLipCall(executor,"isValid",new Class<?>[]{long.class},now);
                boolean transition=dry && (Boolean)shallowLipCall(executor,"isLiveWaterTransitionSafe",
                        new Class<?>[]{BlockPos.class,BlockPos.class,boolean.class},source,stand,true);
                return new DryClaimSample(executor,source,stand,dry,
                        (Integer)shallowLipRead(executor,"initializedActionIndex")==index,
                        (Integer)shallowLipRead(executor,"claimedActionIndex")==index && valid,valid,transition,
                        (Long)shallowLipRead(executor,"claimWaitExpiresAt"));
            }
        }
        return new DryClaimSample(executor,null,null,false,false,false,false,false,0);
    }

    /** Candidate geometry only: never calls the planner or attempts a reservation.
     * The adjacent route must be live collision-clear and free of other bodies.
     * This cannot by itself prove that switching beats a lawful bounded wait.
     */
    private static BlockPos clearAdjacentDryClaimCandidate(NamedCrewCrossedEntity actor,
            NamedCrewCrossedEntity other, PlayerEntity runner, DryClaimSample claim) {
        Object executor=claim.executor();
        var world=actor.getWorld();
        for (int dz:new int[]{-1,1}) {
            BlockPos wet=claim.source().add(0,0,dz);
            BlockPos dry=claim.stand().add(0,0,dz);
            boolean safeDry=(Boolean)shallowLipCall(executor,"isLiveStandStaticallySafe",new Class<?>[]{BlockPos.class},dry);
            boolean safeWet=(Boolean)shallowLipCall(executor,"isLiveWaterWaypointSafe",new Class<?>[]{BlockPos.class},wet);
            if (!safeDry || !safeWet) { continue; }
            boolean wetEdge=(Boolean)shallowLipCall(executor,"isLiveWaterTransitionSafe",
                    new Class<?>[]{BlockPos.class,BlockPos.class,boolean.class},claim.source(),wet,false);
            boolean dryEdge=(Boolean)shallowLipCall(executor,"isLiveWaterTransitionSafe",
                    new Class<?>[]{BlockPos.class,BlockPos.class,boolean.class},wet,dry,true);
            boolean liveSweep=(Boolean)shallowLipCall(executor,"isLiveActualWaterSteeringSweepSafe",
                    new Class<?>[]{double.class,double.class,double.class},wet.getX()+.5,wet.getY()+.25,wet.getZ()+.5);
            if (!wetEdge || !dryEdge || !liveSweep) { continue; }
            double half=actor.getWidth()*.5, height=actor.getHeight();
            double sy=(Double)shallowLipCall(executor,"getStandY",new Class<?>[]{BlockPos.class},dry);
            Vec3d p=actor.getPos();
            var sweep=new net.minecraft.util.math.Box(
                    Math.min(p.x,Math.min(wet.getX()+.5,dry.getX()+.5))-half,
                    Math.min(p.y,wet.getY()+.25),
                    Math.min(p.z,Math.min(wet.getZ()+.5,dry.getZ()+.5))-half,
                    Math.max(p.x,Math.max(wet.getX()+.5,dry.getX()+.5))+half,
                    Math.max(p.y,sy)+height,
                    Math.max(p.z,Math.max(wet.getZ()+.5,dry.getZ()+.5))+half);
            if (sweep.intersects(other.getBoundingBox()) || sweep.intersects(runner.getBoundingBox())
                    || !world.getOtherEntities(actor,sweep,e->e.isAlive()).isEmpty()) { continue; }
            return dry;
        }
        return null;
    }

    private static Object shallowLipCall(Object instance, String name, Class<?>[] parameters, Object... arguments) {
        try {
            var m = instance.getClass().getDeclaredMethod(name, parameters);
            m.setAccessible(true);
            return m.invoke(instance, arguments);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError("Missing dry-settling diagnostic: " + name, e);
        }
    }

    /** Read-only diagnostics of actual production ownership; no field writes. */
    private static Object shallowLipRead(Object instance, String field) {
        // MoveControl.state is inherited, unlike the executor's own diagnostics.
        for (Class<?> type=instance.getClass();type!=null;type=type.getSuperclass()) {
            try {
                var f=type.getDeclaredField(field);
                f.setAccessible(true);
                return f.get(instance);
            } catch (NoSuchFieldException absent) {
                // Read-only search up the actual controller's class hierarchy.
            } catch (ReflectiveOperationException e) {
                throw new AssertionError("Missing heading diagnostic: "+field,e);
            }
        }
        throw new AssertionError("Missing heading diagnostic: "+field);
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
