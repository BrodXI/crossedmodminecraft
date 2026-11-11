package com.branrod.crossednomad.gametest;

import com.branrod.crossednomad.CrossedNomad;
import com.branrod.crossednomad.entity.NamedCrewCrossedEntity;
import com.branrod.crossednomad.entity.ai.CrossedGroundMoveControl;
import com.branrod.crossednomad.util.CrossedNaturalPathProbe;
import com.branrod.crossednomad.registry.ModEntities;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.Blocks;
import net.minecraft.entity.MovementType;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.ai.pathing.Path;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.GameMode;

/**
 * p41: a straight kept walk must retain the sprint speed of the V3 route it replaced.
 * Production Named AI vs a physically moving Survival mock player; no forced motion.
 * Non-sprint complete-walk pursuit caps at 0.261 blocks/tick in matched p39 traces.
 */
public final class NamedCrewP41StraightSprintGameTests implements FabricGameTest {
    private static final String ARENA = "crossed_nomad_gametest:large_empty";
    private static final double NON_SPRINT_CAP = 0.30D;

    @GameTest(templateName = ARENA, batchId = "p43_front_wall_early_physical_topout", tickLimit = 520, required = true)
    public void p43FrontWallEarlyPhysicalTopOut(TestContext c) {
        floor(c);
        // A seven-high exterior face with a long, fully supported upper deck.
        // The lower side remains walkable in Z, offering a useful partial that
        // cannot reach the far Survival player.
        for (int x = 6; x <= 30; x++) for (int z = 6; z <= 13; z++) {
            for (int y = 2; y <= 8; y++) c.setBlockState(new BlockPos(x, y, z), Blocks.BEDROCK);
        }
        BlockPos start = new BlockPos(5, 2, 6);
        PlayerEntity player = c.createMockPlayer(GameMode.SURVIVAL);
        player.refreshPositionAndAngles(c.getAbsolute(new Vec3d(20.5D, 9.0D, 10.5D)), 0, 0);
        player.setInvulnerable(true);
        player.setOnGround(true);
        NamedCrewCrossedEntity mob = c.spawnEntity(ModEntities.NAMED_CREW_CROSSED, start);
        GameTestEntityAccess.restoreDefaultGoals(mob);
        GameTestEntityAccess.clearTargetGoals(mob);
        mob.refreshPositionAndAngles(c.getAbsolute(new Vec3d(5.5D, 2.0D, 6.5D)), -90.0F, 0.0F);
        mob.setPersistent();
        mob.setOnGround(true);
        mob.refreshBuildBlockBudget();
        mob.setTarget(player);
        Path initial = CrossedNaturalPathProbe.findFreshPathTo(mob, player, 1);
        CrossedNomad.LOGGER.info("P43_FRONT_WALL_INITIAL source={} target={} reaches={} end={} length={}",
                mob.getBlockPos(), player.getBlockPos(), initial != null && initial.reachesTarget(),
                initial == null ? null : initial.getEnd(), initial == null ? 0 : initial.getLength());
        c.assertTrue(initial != null && !initial.reachesTarget() && initial.getEnd() != null
                        && initial.getEnd().y == c.getAbsolutePos(start).getY()
                        && !initial.getEnd().getBlockPos().equals(c.getAbsolutePos(start)),
                "fixture requires a real incomplete, displaced lower-side vanilla path");
        final Vec3d[] previousMob = {mob.getPos()}, previousPlayer = {player.getPos()};
        final double[] travel = {0.0D};
        final int[] firstPillar = {-1}, upper = {-1}, near = {-1};
        final int lowerY = c.getAbsolutePos(start).getY();
        final int upperY = c.getAbsolutePos(new BlockPos(6, 9, 3)).getY();
        c.runAtEveryTick(() -> {
            int tick = (int) c.getTick();
            if (tick > 480) return;
            // Real collision-constrained movement throughout; no position forcing
            // after either initial spawn.
            double dz = tick % 100 < 50 ? -.065D : .065D;
            double dx = tick % 120 < 60 ? -.035D : .035D;
            player.move(MovementType.SELF, new Vec3d(dx, -.08D, dz));
            travel[0] += player.getPos().distanceTo(previousPlayer[0]);
            previousPlayer[0] = player.getPos();
            Vec3d position = mob.getPos();
            c.assertTrue(mob.isAlive() && mob.getTarget() == player
                            && position.distanceTo(previousMob[0]) <= 1.15D
                            && !c.getWorld().getBlockCollisions(mob, mob.getBoundingBox().contract(.015D)).iterator().hasNext(),
                    "unsafe actor motion during seven-high exterior ascent");
            previousMob[0] = position;
            if (firstPillar[0] < 0 && mob.getTraversalGoal().getConstructionStarts() > 0) {
                firstPillar[0] = tick;
                BlockPos source = mob.getBlockPos();
                BlockPos front = c.getAbsolutePos(start);
                CrossedNomad.LOGGER.info("P43_FRONT_WALL_FIRST tick={} actual={} front={}", tick, source, front);
                c.assertTrue(mob.getBlockPos().getY() >= lowerY && mob.getBlockPos().getY() <= lowerY + 1,
                        "first construction must originate on the lower wall-side stand");
                c.assertTrue(source.getX() == front.getX() && source.getZ() >= front.getZ()
                                && source.getZ() <= c.getAbsolutePos(new BlockPos(5, 2, 13)).getZ(),
                        "first construction must begin at the front wall before the incomplete path rounds its side");
            }
            if (upper[0] < 0 && mob.isOnGround() && mob.getBlockPos().getY() >= upperY
                    && mob.getBlockPos().getX() >= c.getAbsolutePos(new BlockPos(6, 9, 3)).getX()) {
                upper[0] = tick;
            }
            if (upper[0] >= 0 && near[0] < 0 && position.distanceTo(player.getPos()) <= 10.0D) near[0] = tick;
            if (tick == 480) {
                CrossedNomad.LOGGER.info("P43_FRONT_WALL first={} upper={} near10={} travel={} actor={} target={}",
                        firstPillar[0], upper[0], near[0], travel[0], mob.getPos(), player.getPos());
                c.assertTrue(firstPillar[0] >= 0 && firstPillar[0] <= 80 && upper[0] >= 0
                                && near[0] >= 0 && travel[0] >= 15.0D,
                        "early wall ascent, real upper-deck arrival and moving-target interception required");
                mob.discard();
                player.discard();
                c.complete();
            }
        });
    }

    @GameTest(templateName = ARENA, batchId = "p41_sprint_01_open_ground", tickLimit = 300, required = true)
    public void p41s01StraightKeptWalkKeepsSprintSpeedAndAlignment(TestContext c) {
        floor(c);
        run(c, "S41_01", 150, -1);
    }

    @GameTest(templateName = ARENA, batchId = "p41_sprint_02_wall_grants_no_sprint", tickLimit = 300, required = true)
    public void p41s02BlockedCorridorGrantsNoStraightSprint(TestContext c) {
        floor(c);
        wall(c, 14, 2, 9);
        run(c, "S41_02", 150, -1);
    }

    @GameTest(templateName = ARENA, batchId = "p41_sprint_03_corridor_lost_midrun", tickLimit = 300, required = true)
    public void p41s03NewWallEndsStraightSprintImmediately(TestContext c) {
        floor(c);
        run(c, "S41_03", 110, 30);
    }

    @GameTest(templateName = ARENA, batchId = "p43_sprint_early_owned_walk", tickLimit = 180, required = true)
    public void p43CertifiedOwnedWalkClosesSprintGapWithoutV3LeaseDelay(TestContext c) {
        floor(c);
        PlayerEntity player = c.createMockPlayer(GameMode.SURVIVAL);
        player.refreshPositionAndAngles(c.getAbsolute(new Vec3d(23.5D, 2.0D, 10.5D)), -90, 0);
        player.setInvulnerable(true);
        player.setOnGround(true);
        player.setSprinting(true);
        NamedCrewCrossedEntity mob = c.spawnEntity(ModEntities.NAMED_CREW_CROSSED, new BlockPos(4, 2, 4));
        GameTestEntityAccess.restoreDefaultGoals(mob);
        GameTestEntityAccess.clearTargetGoals(mob);
        mob.refreshPositionAndAngles(c.getAbsolute(new Vec3d(4.5D, 2.0D, 4.5D)), -90, 0);
        mob.setPersistent();
        mob.setOnGround(true);
        mob.refreshBuildBlockBudget();
        mob.setTarget(player);
        final int[] firstEligible = {-1}, consecutive = {0}, initialSprint = {-1};
        final Vec3d[] last = {mob.getPos()};
        c.runAtEveryTick(() -> {
            int tick = (int)c.getTick();
            var goal = mob.getTraversalGoal();
            double gap = mob.distanceTo(player);
            boolean eligible = goal.isPhase3ADirectPlayerBearingAllowed()
                    && mob.isOnGround() && player.isOnGround() && player.isSprinting()
                    && mob.isPhase3ASafeFastGround(player) && gap >= 6.0D && gap <= 20.0D
                    && mob.getMoveControl() instanceof CrossedGroundMoveControl control
                    && control.hasCertifiedLevelGroundCorridorTo(player.getPos());
            if (eligible) {
                if (firstEligible[0] < 0) {
                    firstEligible[0] = tick;
                    initialSprint[0] = goal.getStraightSprintTicks();
                }
                consecutive[0]++;
                if (consecutive[0] >= 4) {
                    c.assertTrue(mob.isSprinting() && goal.getStraightSprintTicks() > initialSprint[0],
                            "a sustained certified owned complete walk must start its existing sprint within four ticks; "
                                    + "first=" + firstEligible[0] + " tick=" + tick + " gap=" + gap
                                    + " sprint=" + goal.getStraightSprintTicks() + " " + goal.getDebugSummary());
                    CrossedNomad.LOGGER.info("P43_EARLY_OWNED_SPRINT first={} grant={} gap={} ticks={}",
                            firstEligible[0], tick, gap, goal.getStraightSprintTicks());
                    mob.discard(); player.discard(); c.complete(); return;
                }
            } else {
                consecutive[0] = 0;
                firstEligible[0] = -1;
            }
            c.assertTrue(mob.isAlive() && mob.getTarget() == player && !player.isCreative()
                    && !player.isSpectator() && mob.getPos().subtract(last[0]).length() <= 1.15D
                    && !c.getWorld().getBlockCollisions(mob, mob.getBoundingBox().contract(.015D)).iterator().hasNext(),
                    "the real grounded pursuit must remain physically safe and retain its Survival target");
            last[0] = mob.getPos();
            // Real supported diagonal runner motion; no forced actor speed, position or lease.
            double dx = tick < 25 ? .12D : -.05D;
            player.move(MovementType.SELF, new Vec3d(dx, -.08D, -.025D));
            if (tick >= 130) {
                c.throwGameTestException("never witnessed four consecutive certified owned-walk ticks: " + goal.getDebugSummary());
            }
        });
    }

    @GameTest(templateName = ARENA, batchId = "p43_rear_owned_segment_reversal", tickLimit = 100, required = true)
    public void p43RearOwnedSegmentSprintsBeforeTwentyAndRevokesOnReversal(TestContext c) {
        rearSegment(c, false);
    }

    @GameTest(templateName = ARENA, batchId = "p43_rear_owned_segment_obstruction", tickLimit = 100, required = true)
    public void p43RearOwnedSegmentRevokesBeforeNewWall(TestContext c) {
        rearSegment(c, true);
    }

    private static void rearSegment(TestContext c, boolean obstruct) {
        floor(c);
        PlayerEntity player = c.createMockPlayer(GameMode.SURVIVAL);
        player.refreshPositionAndAngles(c.getAbsolute(new Vec3d(27.5D, 2, 7.5D)), -90, 0);
        player.setInvulnerable(true);
        player.setOnGround(true);
        player.setSprinting(true);
        NamedCrewCrossedEntity mob = c.spawnEntity(ModEntities.NAMED_CREW_CROSSED, new BlockPos(2, 2, 7));
        GameTestEntityAccess.restoreDefaultGoals(mob);
        GameTestEntityAccess.clearTargetGoals(mob);
        mob.refreshPositionAndAngles(c.getAbsolute(new Vec3d(2.5D, 2, 7.5D)), -90, 0);
        mob.setPersistent();
        mob.setOnGround(true);
        mob.refreshBuildBlockBudget();
        mob.setTarget(player);
        int[] eligible = {0}, grant = {-1}, sprintAtGrant = {0};
        Vec3d[] last = {mob.getPos()};
        c.runAtEveryTick(() -> {
            int tick = (int)c.getTick();
            var goal = mob.getTraversalGoal();
            Path path = mob.getNavigation().getCurrentPath();
            double gap = mob.distanceTo(player);
            c.assertTrue(mob.isAlive() && mob.getTarget() == player && !player.isCreative()
                    && !player.isSpectator() && mob.getPos().subtract(last[0]).length() <= 1.15
                    && !c.getWorld().getBlockCollisions(mob, mob.getBoundingBox().contract(.015)).iterator().hasNext(),
                    "real rear pursuit must retain its target and physical collision envelope");
            last[0] = mob.getPos();
            if (grant[0] < 0) {
                boolean witness = false;
                if (gap > 20 && goal.isPhase3ADirectPlayerBearingAllowed() && path != null
                        && mob.isOnGround() && player.isOnGround() && player.isSprinting()
                        && mob.isPhase3ASafeFastGround(player)
                        && mob.getMoveControl() instanceof CrossedGroundMoveControl control) {
                    int start = path.getCurrentNodeIndex();
                    BlockPos first = path.getNode(start).getBlockPos();
                    for (int i = start + 1; i < Math.min(path.getLength(), start + 24); i++) {
                        BlockPos node = path.getNode(i).getBlockPos();
                        if (node.getY() != first.getY() || node.getZ() != first.getZ()) break;
                        double distance = mob.getPos().distanceTo(Vec3d.ofBottomCenter(node));
                        if (distance > 20) break;
                        if (distance >= 10 && node.getX() > mob.getX()
                                && control.hasCertifiedLevelGroundCorridorTo(Vec3d.ofBottomCenter(node))) {
                            witness = true; break;
                        }
                    }
                }
                eligible[0] = witness ? eligible[0] + 1 : 0;
                if (eligible[0] >= 4) {
                    c.assertTrue(mob.isSprinting() && goal.getStraightSprintTicks() > 0,
                            "four consecutive live owned straight segment ticks must grant sprint before 20: gap="
                                    + gap + " tick=" + tick + " " + goal.getDebugSummary());
                    grant[0] = tick;
                    sprintAtGrant[0] = goal.getStraightSprintTicks();
                    CrossedNomad.LOGGER.info("P43_REAR_SEGMENT_GRANT obstruct={} tick={} gap={} sprintTicks={}",
                            obstruct, tick, gap, sprintAtGrant[0]);
                    if (obstruct) {
                        int wallX = mob.getBlockX() + 5;
                        for (int z = mob.getBlockZ() - 6; z <= mob.getBlockZ() + 6; z++)
                            for (int y = mob.getBlockY(); y <= mob.getBlockY() + 4; y++)
                                c.getWorld().setBlockState(new BlockPos(wallX, y, z), Blocks.BEDROCK.getDefaultState());
                    }
                }
            } else {
                c.assertTrue(gap > 20, "revoke must be tested outside full-target range");
                c.assertTrue(!mob.isSprinting() && goal.getStraightSprintTicks() == sprintAtGrant[0],
                        "segment sprint must revoke on actual runner reversal or newly obstructed route");
                if (tick >= grant[0] + 3) {
                    CrossedNomad.LOGGER.info("P43_REAR_SEGMENT_REVOKED obstruct={} tick={} gap={} sprintTicks={}",
                            obstruct, tick, gap, goal.getStraightSprintTicks());
                    mob.discard(); player.discard(); c.complete(); return;
                }
            }
            player.move(MovementType.SELF, new Vec3d(grant[0] >= 0 && !obstruct ? -.15 : .10, -.08, 0));
            if (tick >= 40) c.throwGameTestException("no sustained real owned rear segment: " + goal.getDebugSummary());
        });
    }

    @GameTest(templateName = ARENA, batchId = "p43_rear_owned_segment_corner", tickLimit = 100, required = true)
    public void p43RearOwnedSegmentDoesNotSprintIntoShortPhysicalCorner(TestContext c) {
        floor(c);
        // A real wall with walkable bypasses, not an artificial Path. Any
        // straight first leg from the initial stand must turn within 10 blocks.
        wall(c, 12, 4, 10);
        PlayerEntity player = c.createMockPlayer(GameMode.SURVIVAL);
        player.refreshPositionAndAngles(c.getAbsolute(new Vec3d(27.5D, 2, 7.5D)), -90, 0);
        player.setInvulnerable(true);
        player.setOnGround(true);
        player.setSprinting(true);
        NamedCrewCrossedEntity mob = c.spawnEntity(ModEntities.NAMED_CREW_CROSSED, new BlockPos(2, 2, 7));
        GameTestEntityAccess.restoreDefaultGoals(mob);
        GameTestEntityAccess.clearTargetGoals(mob);
        mob.refreshPositionAndAngles(c.getAbsolute(new Vec3d(2.5D, 2, 7.5D)), -90, 0);
        mob.setPersistent(); mob.setOnGround(true); mob.refreshBuildBlockBudget(); mob.setTarget(player);
        int[] witnessed = {0};
        Vec3d[] last = {mob.getPos()};
        c.runAtEveryTick(() -> {
            int tick = (int)c.getTick();
            var goal = mob.getTraversalGoal();
            Path path = mob.getNavigation().getCurrentPath();
            double gap = mob.distanceTo(player);
            if (gap > 20 && goal.isPhase3ADirectPlayerBearingAllowed() && path != null
                    && mob.isOnGround() && player.isOnGround() && player.isSprinting()) {
                int start = path.getCurrentNodeIndex();
                if (start + 2 < path.getLength()) {
                    BlockPos a = path.getNode(start).getBlockPos();
                    BlockPos b = path.getNode(start + 1).getBlockPos();
                    int sx = b.getX()-a.getX(), sz = b.getZ()-a.getZ();
                    for (int i = start + 2; i < Math.min(path.getLength(), start + 24); i++) {
                        BlockPos n = path.getNode(i).getBlockPos();
                        if (n.getY() != b.getY() || n.getX()-b.getX() != sx || n.getZ()-b.getZ() != sz) {
                            double runway = mob.getPos().distanceTo(Vec3d.ofBottomCenter(b));
                            if (runway < 10.0D) {
                                witnessed[0]++;
                                c.assertTrue(!mob.isSprinting() && goal.getStraightSprintTicks() == 0,
                                        "a real owned route that turns inside stopping reserve cannot grant rear sprint");
                                if (witnessed[0] >= 4) {
                                    CrossedNomad.LOGGER.info("P43_REAR_SEGMENT_CORNER tick={} gap={} runway={} witnesses={}",
                                            tick, gap, runway, witnessed[0]);
                                    mob.discard(); player.discard(); c.complete(); return;
                                }
                            }
                            break;
                        }
                        b = n;
                    }
                }
            }
            c.assertTrue(mob.isAlive() && mob.getTarget() == player
                    && mob.getPos().subtract(last[0]).length() <= 1.15
                    && !c.getWorld().getBlockCollisions(mob, mob.getBoundingBox().contract(.015)).iterator().hasNext(),
                    "corner denial must preserve actual pursuit collision safety");
            last[0] = mob.getPos();
            player.move(MovementType.SELF, new Vec3d(.10, -.08, 0));
            if (tick >= 40) c.throwGameTestException("no real owned short corner witness: " + goal.getDebugSummary());
        });
    }

    private static void floor(TestContext c) {
        for (int x = 1; x <= 30; x++) for (int z = 2; z <= 13; z++) {
            c.setBlockState(new BlockPos(x, 0, z), Blocks.BEDROCK);
            c.setBlockState(new BlockPos(x, 1, z), Blocks.STONE);
        }
    }

    private static void wall(TestContext c, int x, int z0, int z1) {
        for (int z = z0; z <= z1; z++) for (int y = 2; y <= 6; y++) c.setBlockState(new BlockPos(x, y, z), Blocks.BEDROCK);
    }

    private static void run(TestContext c, String id, int finish, int wallTick) {
        boolean blockedAtStart = id.equals("S41_02");
        PlayerEntity player = c.createMockPlayer(GameMode.SURVIVAL);
        player.refreshPositionAndAngles(c.getAbsolute(new Vec3d(23.5D, 2.0D, blockedAtStart ? 7.5D : 10.5D)), 0, 0);
        player.setInvulnerable(true);
        player.setOnGround(true); // Spawn initialization, never force again.
        NamedCrewCrossedEntity mob = c.spawnEntity(ModEntities.NAMED_CREW_CROSSED, new BlockPos(4, 2, blockedAtStart ? 7 : 4));
        GameTestEntityAccess.restoreDefaultGoals(mob);
        GameTestEntityAccess.clearTargetGoals(mob);
        mob.refreshPositionAndAngles(c.getAbsolute(new Vec3d(4.5D, 2.0D, blockedAtStart ? 7.5D : 4.5D)), -90.0F, 0.0F);
        mob.setPersistent();
        mob.setOnGround(true); // Spawn initialization, never force again.
        mob.refreshBuildBlockBudget();
        mob.setTarget(player);
        Vec3d[] history = new Vec3d[finish + 1];
        final Vec3d[] last = {mob.getPos()};
        final double[] aligned = {0.0D}, weight = {0.0D}, peak = {0.0D};
        final int[] lift = {-1};
        final int[] atWall = {-1}, sprintLast = {0}, leaseAfterLost = {0}, lost = {0};
        final boolean[] uncertifiedLast = {false};
        c.runAtEveryTick(() -> {
            int tick = (int) c.getTick();
            if (tick > finish) return;
            int sprintNow = mob.getTraversalGoal().getStraightSprintTicks();
            if (tick == wallTick) { atWall[0] = sprintNow; }
            if (uncertifiedLast[0] && sprintLast[0] > 0) { lost[0]++; }
            if (uncertifiedLast[0] && sprintNow > sprintLast[0]) { leaseAfterLost[0]++; }
            sprintLast[0] = sprintNow;
            uncertifiedLast[0] = !(mob.getMoveControl() instanceof CrossedGroundMoveControl certificate) || !certificate.hasCertifiedLevelGroundCorridorTo(player.getPos());
            double dz = blockedAtStart ? (tick % 82 < 41 ? .044D : -.044D) : (tick % 116 < 58 ? -.080D : .080D);
            if (id.equals("S41_03") && lift[0] < 0 && mob.getTraversalGoal().getStraightSprintTicks() > 0) { lift[0] = tick; }
            double dy = lift[0] < 0 ? -.08D : tick < lift[0] + 4 ? .25D : 0.0D;
            player.move(MovementType.SELF, new Vec3d(blockedAtStart ? 0.0D : (tick < 90 ? .018D : -.018D), dy, dz));
            Vec3d m = mob.getPos(), p = player.getPos();
            history[tick] = m;
            Vec3d dm = m.subtract(last[0]);
            double gap = m.distanceTo(p);
            if (tick >= 10 && gap > 4.0D && history[tick - 10] != null && mob.isOnGround()) {
                peak[0] = Math.max(peak[0], Math.hypot(m.x - history[tick - 10].x, m.z - history[tick - 10].z) / 10.0D);
            }
            if (tick >= 4 && gap > 4.0D && dm.horizontalLength() >= .035D) {
                Vec3d to = p.subtract(last[0]);
                double direct = Math.hypot(to.x, to.z), distance = Math.hypot(dm.x, dm.z);
                aligned[0] += Math.max(-1.0D, Math.min(1.0D, (dm.x * to.x + dm.z * to.z) / (distance * direct))) * distance;
                weight[0] += distance;
            }
            if (!mob.isAlive() || mob.getTarget() != player || dm.length() > 1.15D
                    || c.getWorld().getBlockCollisions(mob, mob.getBoundingBox().contract(.015D)).iterator().hasNext()) {
                c.throwGameTestException("P41_REAL_PHYSICS_UNSAFE case=" + id + " tick=" + tick);
            }
            last[0] = m;
            if (tick != finish) return;
            int sprint = mob.getTraversalGoal().getStraightSprintTicks();
            double alignment = weight[0] > 0 ? aligned[0] / weight[0] : Double.NaN;
            CrossedNomad.LOGGER.info("P41_SPRINT_MEASURE case={} peakSpeed10={} alignment={} straightSprintTicks={} atWall={} leaseAfterLost={} corridorLostTicks={}", id, peak[0], alignment, sprint, atWall[0], leaseAfterLost[0], lost[0]);
            boolean ok = switch (id) {
                case "S41_01" -> peak[0] >= NON_SPRINT_CAP && alignment >= .980D && sprint > 0;
                case "S41_02" -> sprint == 0;
                default -> sprint > 0 && lost[0] > 0 && leaseAfterLost[0] == 0;
            };
            if (!ok) { c.throwGameTestException("P41_SPRINT_RED case=" + id + " peak=" + peak[0] + " alignment=" + alignment + " sprint=" + sprint + " atWall=" + atWall[0]); }
            CrossedNomad.LOGGER.info("P41_SPRINT_RESULT pass=true case={}", id);
            mob.discard();
            player.discard();
            c.complete();
        });
    }
}
