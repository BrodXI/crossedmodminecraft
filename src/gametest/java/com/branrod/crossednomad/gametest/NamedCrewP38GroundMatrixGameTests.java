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
 * Ten distinct NEW source-locked physical pursuit scenarios testing moving Survival players.
 *
 * The target is a real mock Survival player moved with Entity#move and collision, never
 * teleported after initial placement. The Named has its production goals and traverses
 * under its own movement controller. Each completed case logs objective measurements;
 * near-six-block time is reported separately and NEVER substitutes for a passing chase.
 */
public final class NamedCrewP38GroundMatrixGameTests implements FabricGameTest {
    private static final String ARENA = "crossed_nomad_gametest:large_empty";

    @GameTest(templateName = ARENA, batchId = "p38_ground_01_fast_live_runner", tickLimit = 510, required = true)
    public void p38g01FastRunnerForcesSustainedGroundClosure(TestContext c) {
        flat(c);
        run(c, spec("G38_01", 410).runner(20.5,2,7.5).pace(0.12D)
                .waypoints(26.5,7.5,18.5,7.5,26.5,7.5)
                .close(9.0,4.5).travel(12.0,15.0).near6(20).stall(100).noTerrain()
                .phaseWaypoint(1,1.0,3.0,4)
                .extra((ctx,e)->ctx.assertTrue(e.waypoints>=3 && e.runnerPath>=15.0D
                        && e.actorPath>=20.0D && e.lateRunnerActiveTicks>75,
                        "fast runner never forced sustained active chase and reversal: "+e.report())));
    }

    @GameTest(templateName = ARENA, batchId = "p38_ground_02_lateral_switchbacks", tickLimit = 570, required = true)
    public void p38g02FourLateralCutbacksRequireMovingInterception(TestContext c) {
        flat(c);
        run(c, spec("G38_02", 465).runner(18.5,2,5.0).pace(0.085D)
                .waypoints(21.5,11.5,25.0,4.5,17.5,11.5,26.0,6.5)
                .close(9.0,5.0).travel(13.0,18.0).near6(16).stall(110).noTerrain()
                .phaseWaypoint(2,1.0,2.5,5)
                .extra((ctx,e)->ctx.assertTrue(e.waypoints>=4
                        && e.visited(12.0,28.0,9.0,12.9) && e.visited(12.0,29.0,3.0,8.6),
                        "two physically distinct opposite-Z cuts were not tracked: "+e.report())));
    }

    @GameTest(templateName = ARENA, batchId = "p38_ground_03_triple_hard_reversal", tickLimit = 740, required = true)
    public void p38g03ThreeRapidReversalsChallengeOldTargetStability(TestContext c) {
        flat(c);
        run(c, spec("G38_03", 630).runner(19.5,2,7.5).pace(0.10D)
                .waypoints(27.0,7.5,8.5,7.5,26.0,7.5,12.5,7.5)
                // A genuine triple reversal can end near its initial X. Measure
                // physical actor path length instead of mistaking net X for travel.
                .close(10.0,5.0).travel(8.0,28.0).near6(16).stall(110).noTerrain()
                .phaseWaypoint(2,0.0,3.0,8)
                .extra((ctx,e)->ctx.assertTrue(e.waypoints>=4
                        && e.reversedWest>=1.5D && e.reversedEast>=1.5D
                        && e.actorPath>=40.0D,
                        "Named failed to turn west and east after real three runner reversals: "+e.report())));
    }

    @GameTest(templateName = ARENA, batchId = "p38_ground_04_new_wall_while_running", tickLimit = 580, required = true)
    public void p38g04MovingRunnerRemainsReachableAroundInsertedWall(TestContext c) {
        flat(c);
        guardRails(c);
        run(c, spec("G38_04", 475).runner(24.0,2,7.5).pace(0.052D)
                .waypoints(26.0,7.5,23.0,7.5)
                .close(11.0,5.0).travel(12.0,4.0).near6(8).stall(120).noTerrain()
                .atTick(25,ctx->wall(ctx,14,14,3,9,2,6))
                .phaseTick(25,1.0,3.5,6)
                .extra((ctx,e)->ctx.assertTrue(e.visitedSince(25,14.3,22.0,9.65,12.9)
                        && ctx.getBlockState(new BlockPos(14,2,7)).isOf(Blocks.BEDROCK)
                        && e.traversal.getFreshProbeCount()>=2,
                        "after NEW wall installation, real supported north-side detour absent: "+e.report())));
    }

    @GameTest(templateName = ARENA, batchId = "p38_ground_05_reopened_offset_gate", tickLimit = 625, required = true)
    public void p38g05RealOffsetGateReopensAfterBlockedPursuit(TestContext c) {
        flat(c);
        guardRails(c);
        wall(c,1,1,2,13,2,7);
        wall(c,30,30,2,13,2,7);
        wall(c,14,14,3,12,2,7);
        run(c, spec("G38_05", 525).runner(23.5,2,8.5).pace(0.052D)
                .waypoints(26.5,8.5,22.5,8.5)
                .close(11.0,5.0).travel(13.0,3.0).near6(10).stall(110).ignoreStallUntil(120).noTerrain()
                .atTick(95,ctx->{for(int y=2;y<=7;y++)ctx.setBlockState(new BlockPos(14,y,8),Blocks.AIR);})
                .phaseTick(95,1.0,3.5,6)
                .extra((ctx,e)->ctx.assertTrue(ctx.getBlockState(new BlockPos(14,2,8)).isAir()
                        && e.visitedSince(95,13.9,14.9,7.2,9.0)
                        && e.visitedSince(95,17.0,28.5,6.5,10.0),
                        "actor must cross newly opened OFF-CENTER aperture on supported feet: "+e.report())));
    }

    @GameTest(templateName = ARENA, batchId = "p38_ground_06_low_roof_turnaround", tickLimit = 555, required = true)
    public void p38g06TwoHighLowCeilingTunnelWithReversal(TestContext c) {
        flat(c);
        guardRails(c);
        wall(c,9,9,3,5,2,6);wall(c,9,9,9,12,2,6);
        wall(c,10,20,5,5,2,6);wall(c,10,20,9,9,2,6);
        for(int x=9;x<=20;x++)for(int z=6;z<=8;z++)c.setBlockState(new BlockPos(x,4,z),Blocks.BEDROCK);
        run(c,spec("G38_06",455).runner(23.5,2,7.5).pace(0.064D)
                .waypoints(26.0,7.5,22.5,7.5,25.5,7.5)
                .close(10.0,5.0).travel(14.0,4.0).near6(12).stall(115).noTerrain()
                .phaseWaypoint(1,0.5,2.5,4)
                .extra((ctx,e)->ctx.assertTrue(e.orderedTunnelPassage() && e.waypoints>=3
                        && e.actorPath>=17.0D,
                        "actor did not traverse actual body-clearance tunnel then track reversal: "+e.report())));
    }

    @GameTest(templateName = ARENA, batchId = "p38_ground_07_downup_real_terraces", tickLimit = 630, required = true)
    public void p38g07DownhillThenUphillRequiresSupportedTerraces(TestContext c) {
        flat(c);
        raise(c,1,8,5);raise(c,9,12,4);raise(c,13,16,3);
        raise(c,17,20,2);raise(c,21,30,3);
        run(c,spec("G38_07",535).actor(4.5,6,7.5).runner(24.0,4,7.5)
                .pace(0.047D).waypoints(26.0,7.5,22.0,7.5)
                .close(13.0,5.0).travel(15.0,2.0).near6(10).stall(135).safeFloor(2.5D)
                .extra((ctx,e)->ctx.assertTrue(e.orderedGrounded(
                        step(9.0,12.9,5.0),step(13.0,16.9,4.0),
                        step(17.0,20.9,3.0),step(21.0,30.0,4.0)),
                        "legitimate down-then-up route must ground on every actual terrace: "+e.report())));
    }

    @GameTest(templateName = ARENA, batchId = "p38_ground_08_elevated_gap_with_reversal", tickLimit = 580, required = true)
    public void p38g08RealElevatedGapThenMovingRunnerReversal(TestContext c) {
        flat(c);raise(c,1,30,7);
        for(int z=2;z<=13;z++)for(int y=2;y<=7;y++)c.setBlockState(new BlockPos(12,y,z),Blocks.AIR);
        run(c,spec("G38_08",480).actor(4.5,8,7.5).runner(23.5,8,7.5)
                .pace(0.055D).waypoints(26.5,7.5,22.0,7.5)
                .close(11.5,5.0).travel(13.0,2.5).near6(10).stall(125).safeFloor(7.5).noTerrain()
                .phaseWaypoint(1,0.5,2.5,4)
                .extra((ctx,e)->ctx.assertTrue(e.orderedGapCrossing()
                        && e.waypoints>=2 && e.airborneTicks>=1,
                        "unsupported elevated gap not jumped and landed before runner reverses: "+e.report())));
    }

    @GameTest(templateName = ARENA, batchId = "p38_ground_09_three_staggered_walls", tickLimit = 650, required = true)
    public void p38g09ThreeOpposedWallsRequireTrueSlalom(TestContext c) {
        flat(c);guardRails(c);
        wall(c,10,10,3,9,2,6);wall(c,19,19,6,12,2,6);
        wall(c,26,26,3,9,2,6);
        run(c,spec("G38_09",550).runner(28.0,2,7.5).pace(0.048D)
                .waypoints(29.0,7.5,27.5,7.5)
                .close(15.0,6.0).travel(19.0,3.0).near6(5).stall(145).noTerrain()
                .extra((ctx,e)->ctx.assertTrue(e.orderedSlalomWallCrossings()
                        && e.visited(26.35,29.5,9.8,12.8),
                        "all three collision-clear alternating wall ends must be rounded: "+e.report())));
    }

    @GameTest(templateName = ARENA, batchId = "p38_ground_10_extended_moving_loop", tickLimit = 650, required = true)
    public void p38g10LongMovingLoopTestsRepeatedPhysicalReacquisition(TestContext c) {
        flat(c);
        run(c,spec("G38_10",550).runner(18.0,2,7.5).pace(0.083D)
                .waypoints(26.0,7.5,26.0,11.5,18.0,11.5,18.0,4.0,25.0,4.0,25.0,9.5)
                .close(9.0,5.0).travel(18.0,25.0).near6(40).stall(95).noTerrain()
                .sustainedCourse().phaseWaypoint(2,0.0,3.0,10)
                .extra((ctx,e)->ctx.assertTrue(e.waypoints>=6
                        && e.sustainedStageCheckpoints()>=5 && e.actorPath>=30.0,
                        "six-waypoint moving target loop lacks supported pursuit stage witnesses: "+e.report())));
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
            CrossedNomad.LOGGER.error("P38_GROUND_FAIL id={} setup={}", s.id, failure.toString());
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
            CrossedNomad.LOGGER.error("P38_GROUND_FAIL id={} fixture-setup={}",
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
                    CrossedNomad.LOGGER.info("P38_NEW_TRIGGER case={} observed=true {}", s.id, e.report());
                    CrossedNomad.LOGGER.info("P38_NEW_RESULT pass=true case={} {}", s.id, e.report());
                    named.discard();
                    runner.discard();
                    c.complete();
                }
            } catch (RuntimeException | AssertionError failure) {
                // GameTest's own failure cleanup does not necessarily discard mock Players.
                // Log the exact objective metrics before removing both entities, then keep
                // the original throwable so this individual GameTest unmistakably fails.
                CrossedNomad.LOGGER.error("P38_GROUND_FAIL reason={} {}", failure.getMessage(), e.report());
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
            // GameTest writes failures to a lectern book whose string cap is 1024.
            // Preserve the complete diagnostic in PURSUIT/P38_GROUND_FAIL logs,
            // but keep the in-world failure text bounded so chunk saves work.
            String details = e.report();
            if (details.length() > 360) { details = details.substring(0, 360); }
            c.throwGameTestException(reason + ": " + details);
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
                    || "G07_TERRACED_DESCENT".equals(s.id)
                    || "G38_07".equals(s.id))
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
                        "P38_GROUND_TRACE id={} tick={} actorLocal={},{},{} runnerLocal={},{},{} "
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
