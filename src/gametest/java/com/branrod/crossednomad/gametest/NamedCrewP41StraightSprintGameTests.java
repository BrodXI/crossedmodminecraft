package com.branrod.crossednomad.gametest;

import com.branrod.crossednomad.CrossedNomad;
import com.branrod.crossednomad.entity.NamedCrewCrossedEntity;
import com.branrod.crossednomad.entity.ai.CrossedGroundMoveControl;
import com.branrod.crossednomad.registry.ModEntities;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.Blocks;
import net.minecraft.entity.MovementType;
import net.minecraft.entity.player.PlayerEntity;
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
        mob.addCommandTag("p43_sprint_focus_debug");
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
            CrossedNomad.LOGGER.info("[P43SprintTestObserve] tick={} now={} eligible={} sprint={} straightTicks={} actor={} target={}",
                    tick, c.getWorld().getTime(), eligible, mob.isSprinting(), goal.getStraightSprintTicks(), mob.getPos(), player.getPos());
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
