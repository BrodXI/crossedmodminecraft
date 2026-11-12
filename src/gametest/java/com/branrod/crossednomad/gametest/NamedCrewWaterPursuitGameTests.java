package com.branrod.crossednomad.gametest;

import com.branrod.crossednomad.entity.NamedCrewCrossedEntity;
import com.branrod.crossednomad.entity.ai.CrossedGroundMoveControl;
import com.branrod.crossednomad.registry.ModEntities;
import com.branrod.crossednomad.util.CrossedNavigationHelper;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.entity.MovementType;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.ChunkPos;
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
     * Distinct shoreline diagnosis. Merely being out of contact with water is
     * insufficient: a dry swimmer's body can still overhang the submerged lip.
     * Admit the lift assertion only after the entire real AABB is above loaded,
     * dry, same-height full-cube floor support, with the vanilla on-ground flag
     * still false and the ordinary WATER_EXIT executor still active.
     */
    @GameTest(templateName = ARENA, batchId = "named_water_fully_supported_dry_landing", tickLimit = 420, required = true)
    public void namedFullyDrySupportedLandingStopsWaterExitLift(TestContext c) {
        pool(c);
        PlayerEntity runner = runner(c, new Vec3d(20.5, 4.25, 6.5));
        final int crewSize = 20;
        NamedCrewCrossedEntity[] crew = new NamedCrewCrossedEntity[crewSize];
        Vec3d[] previous = new Vec3d[crewSize];
        int[] budgets = new int[crewSize];
        int[] liftStreak = new int[crewSize];
        int[] supportedFirstAt = new int[crewSize];
        boolean[] enteredWater = new boolean[crewSize];
        boolean[] observedExit = new boolean[crewSize];
        boolean[] gotDry = new boolean[crewSize];
        boolean[] reachedGroundAfterSupport = new boolean[crewSize];
        int[] tick = {0}, supportedAirTicks = {0}, maxLiftStreak = {0};
        double[] bankDirection = {1.0};
        for (int i = 0; i < crewSize; i++) {
            double x = 7.5 + (i % 5) * 1.05;
            double z = 4.8 + (i / 5) * 0.95;
            crew[i] = named(c, runner, new Vec3d(x, 4.25, z));
            previous[i] = crew[i].getPos();
            budgets[i] = crew[i].getBuildBlocksAvailable();
            supportedFirstAt[i] = -1;
        }
        c.runAtEveryTick(() -> {
            try {
                int now = ++tick[0];
                Vec3d r = c.getRelative(runner.getPos());
                // Same real moving-Survival player, untouched pool and crowd as
                // the historical 20-Named fixture. No actor velocity injection.
                double dx;
                if (r.x < 23.25) {
                    dx = 0.17;
                } else {
                    if (r.x >= 28.5) { bankDirection[0] = -1.0; }
                    if (r.x <= 25.0) { bankDirection[0] = 1.0; }
                    dx = bankDirection[0] * 0.05;
                }
                runner.move(MovementType.SELF, new Vec3d(dx, r.y < 6.05 ? 0.13 : 0, 0));
                for (int i = 0; i < crewSize; i++) {
                    NamedCrewCrossedEntity actor = crew[i];
                    Vec3d pos = actor.getPos();
                    Vec3d n = c.getRelative(pos);
                    double dy = pos.y - previous[i].y;
                    c.assertTrue(pos.distanceTo(previous[i]) <= 1.1,
                            "no injected movement or teleport, original slot=" + i);
                    previous[i] = pos;
                    c.assertTrue(actor.isAlive() && actor.getTarget() == runner,
                            "preserve actual Named identity and same live Survival target, slot=" + i);
                    c.assertEquals(actor.getBuildBlocksAvailable(), budgets[i],
                            "natural water escape must spend no materials, slot=" + i);
                    if (actor.getTraversalGoal().isConstructionActive()
                            || actor.getTraversalGoal().isBreachActive()) {
                        com.branrod.crossednomad.CrossedNomad.LOGGER.info(
                                "NAMED_DRY_BANK_UNEXPECTED_TERRAIN_ACTION slot={} tick={} pos={} uuid={} wet={} exit={} bankRunner={} path={} goal={}",
                                i, now, n, actor.getUuid(), actor.isTouchingWater(),
                                actor.getTraversalGoal().isWaterExitActive(),
                                c.getRelative(runner.getPos()), actor.getNavigation().getCurrentPath(),
                                actor.getTraversalGoal().getDebugStateKey());
                    }
                    c.assertTrue(!actor.getTraversalGoal().isConstructionActive()
                                    && !actor.getTraversalGoal().isBreachActive(),
                            "unchanged terrain permissions and natural travel, slot=" + i);
                    enteredWater[i] |= actor.isTouchingWater();
                    observedExit[i] |= enteredWater[i] && actor.isTouchingWater()
                            && actor.getTraversalGoal().isWaterExitActive();
                    gotDry[i] |= enteredWater[i] && !actor.isTouchingWater() && n.x >= 23.0;

                    boolean exitOwns = enteredWater[i] && actor.getTraversalGoal().isWaterExitActive();
                    double fullySupportedY = exitOwns
                            ? fullyDryAirborneSupportY(c, actor) : Double.NaN;
                    boolean supportedAirborne = Double.isFinite(fullySupportedY);
                    if (supportedAirborne) {
                        supportedAirTicks[0]++;
                        if (supportedFirstAt[i] < 0) {
                            supportedFirstAt[i] = now;
                            com.branrod.crossednomad.CrossedNomad.LOGGER.info(
                                    "NAMED_FULL_DRY_SUPPORT_WITNESS slot={} tick={} pos={} standY={} wet={} ground={} WATER_EXIT={}",
                                    i, now, n, fullySupportedY, actor.isTouchingWater(),
                                    actor.isOnGround(), actor.getTraversalGoal().getDebugSummary());
                        }
                    }
                    if (supportedAirborne && dy >= 0.024D && dy <= 0.026D) {
                        liftStreak[i]++;
                        maxLiftStreak[0] = Math.max(maxLiftStreak[0], liftStreak[i]);
                        if (liftStreak[i] >= 8) {
                            String evidence = "slot=" + i + " tick=" + now + " pos=" + n
                                    + " standY=" + fullySupportedY + " wet=false ground=false"
                                    + " full dry AABB support=true WATER_EXIT=true"
                                    + " dy=" + dy + " consecutive=" + liftStreak[i];
                            com.branrod.crossednomad.CrossedNomad.LOGGER.info(
                                    "NAMED_FULL_DRY_SUPPORT_RED {}", evidence);
                            c.assertTrue(false,
                                    "fully supported dry airborne Named must settle, not receive prolonged +.025 lift: "
                                            + evidence);
                        }
                    } else {
                        liftStreak[i] = 0;
                    }
                    if (supportedFirstAt[i] >= 0 && !actor.isTouchingWater()
                            && actor.isOnGround() && n.x >= 23.0) {
                        reachedGroundAfterSupport[i] = true;
                    }
                }
                if (now == 340) {
                    int wet = 0, exits = 0, dry = 0, witnesses = 0, grounded = 0;
                    for (int i = 0; i < crewSize; i++) {
                        if (enteredWater[i]) { wet++; }
                        if (observedExit[i]) { exits++; }
                        if (gotDry[i]) { dry++; }
                        if (supportedFirstAt[i] >= 0) { witnesses++; }
                        if (reachedGroundAfterSupport[i]) { grounded++; }
                    }
                    String evidence = "water=" + wet + "/" + crewSize
                            + " exit=" + exits + "/" + crewSize + " dry=" + dry + "/" + crewSize
                            + " supportedAirborneActors=" + witnesses + " supportedAirTicks=" + supportedAirTicks[0]
                            + " groundedAfterSupport=" + grounded + " maxLiftStreak=" + maxLiftStreak[0]
                            + " runner=" + c.getRelative(runner.getPos());
                    com.branrod.crossednomad.CrossedNomad.LOGGER.info("NAMED_FULL_DRY_SUPPORT_RESULT {}", evidence);
                    c.assertTrue(wet == crewSize && exits >= 1 && dry >= 12,
                            "unchanged pool, swimmer, natural shore and original cohort must be observed: " + evidence);
                    c.assertTrue(witnesses > 0,
                            "NON_RED_PRECONDITION: no real fully supported dry *airborne* WATER_EXIT state: " + evidence);
                    c.assertTrue(grounded > 0,
                            "NON_RED_PRECONDITION: witnessed dry-supported actor never physically landed: " + evidence);
                    for (NamedCrewCrossedEntity actor : crew) { actor.discard(); }
                    runner.discard();
                    c.complete();
                }
            } catch (RuntimeException | Error failure) {
                for (NamedCrewCrossedEntity actor : crew) {
                    if (actor != null) { actor.discard(); }
                }
                runner.discard();
                throw failure;
            }
        });
    }

    /** Independent physical witness: full collision support below EVERY AABB floor cell. */
    private static double fullyDryAirborneSupportY(TestContext c, NamedCrewCrossedEntity actor) {
        if (actor.isTouchingWater() || actor.isOnGround()) { return Double.NaN; }
        Box body = actor.getBoundingBox();
        int feetY = BlockPos.ofFloored(actor.getPos()).getY();
        double standY = feetY;
        if (body.minY <= standY + 0.01D || body.minY > standY + 0.85D) {
            return Double.NaN;
        }
        var world = c.getWorld();
        for (int x = (int) Math.floor(body.minX); x <= (int) Math.floor(Math.nextDown(body.maxX)); x++) {
            for (int z = (int) Math.floor(body.minZ); z <= (int) Math.floor(Math.nextDown(body.maxZ)); z++) {
                BlockPos feet = new BlockPos(x, feetY, z);
                BlockPos floor = feet.down();
                BlockPos head = feet.up();
                if (!world.isChunkLoaded(new ChunkPos(floor).toLong())
                        || !world.isChunkLoaded(new ChunkPos(feet).toLong())
                        || !world.isChunkLoaded(new ChunkPos(head).toLong())) {
                    return Double.NaN;
                }
                BlockState floorState = world.getBlockState(floor);
                BlockState feetState = world.getBlockState(feet);
                BlockState headState = world.getBlockState(head);
                if (!floorState.isFullCube(world, floor) || floorState.isAir()
                        || !floorState.getFluidState().isEmpty()
                        || !feetState.getFluidState().isEmpty()
                        || !headState.getFluidState().isEmpty()
                        || !feetState.getCollisionShape(world, feet).isEmpty()
                        || !headState.getCollisionShape(world, head).isEmpty()
                        || Math.abs(floor.getY() + 1.0D - standY) > 0.001D) {
                    return Double.NaN;
                }
            }
        }
        return standY;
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
