package com.branrod.crossednomad.gametest;

import com.branrod.crossednomad.CrossedNomad;
import com.branrod.crossednomad.entity.NamedCrewCrossedEntity;
import com.branrod.crossednomad.entity.ai.CrossedGroundMoveControl;
import com.branrod.crossednomad.registry.ModEntities;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.Blocks;
import net.minecraft.entity.Entity;
import net.minecraft.entity.MovementType;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.ai.pathing.Path;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.GameMode;

/**
 * Separate 2026-11-08 straight-ground steering experiment. All measured motion
 * is production Named AI vs a physically moving Survival mock player.
 * No synthetic paths, post-spawn teleportation, extra MOVE owner, forced
 * grounded actor after spawn, or bypassed Minecraft collision/gravity.
 */
public final class NamedCrewP39StraightGroundGameTests implements FabricGameTest {
    private static final String ARENA = "crossed_nomad_gametest:large_empty";

    @GameTest(templateName = ARENA, batchId = "p39_straight_01_real_moving_diagonal",
            tickLimit = 360, required = true)
    public void p39g01PhysicalOpenGroundMustFollowDirectMovingPlayerBearing(TestContext c) {
        createFloor(c);
        run(c, "S39_01", 210, false);
    }

    @GameTest(templateName = ARENA, batchId = "p39_straight_02_wall_requires_safe_detour",
            tickLimit = 360, required = true)
    public void p39g02RealWallMustDefeatUnsafeStraightThroughSteering(TestContext c) {
        createFloor(c);
        for (int z = 2; z <= 9; z++)
            for (int y = 2; y <= 6; y++)
                c.setBlockState(new BlockPos(14, y, z), Blocks.BEDROCK);
        run(c, "S39_02", 220, true);
    }

    private static void createFloor(TestContext c) {
        for (int x = 1; x <= 30; x++) for (int z = 2; z <= 13; z++) {
            c.setBlockState(new BlockPos(x, 0, z), Blocks.BEDROCK);
            c.setBlockState(new BlockPos(x, 1, z), Blocks.STONE);
        }
    }

    private static boolean physicalFootSupport(TestContext c, Entity entity) {
        Box body = entity.getBoundingBox();
        Box under = new Box(body.minX + .015D, body.minY - .14D,
                body.minZ + .015D, body.maxX - .015D, body.minY - .012D,
                body.maxZ - .015D);
        return c.getWorld().getBlockCollisions(entity, under).iterator().hasNext();
    }

    private static void run(TestContext c, String caseId, int finish, boolean blocked) {
        if (!NamedCrewP41FixtureCompat.requireP39GroundApis(c)) return;
        PlayerEntity player = c.createMockPlayer(GameMode.SURVIVAL);
        player.refreshPositionAndAngles(c.getAbsolute(new Vec3d(
                blocked ? 23.5D : 23.5D, 2.0D, blocked ? 7.5D : 10.5D)), 0, 0);
        player.setInvulnerable(true);
        player.setOnGround(true); // Spawn initialization, never force again.
        NamedCrewCrossedEntity mob = c.spawnEntity(ModEntities.NAMED_CREW_CROSSED,
                new BlockPos(4, 2, blocked ? 7 : 4));
        GameTestEntityAccess.restoreDefaultGoals(mob);
        GameTestEntityAccess.clearTargetGoals(mob);
        mob.refreshPositionAndAngles(c.getAbsolute(new Vec3d(4.5D, 2.0D,
                blocked ? 7.5D : 4.5D)), -90.0F, 0.0F);
        mob.setPersistent();
        mob.setOnGround(true); // Spawn initialization, never force again.
        if (!blocked) { mob.addCommandTag("crossed_nomad.terrain_debug"); }
        mob.refreshBuildBlockBudget();
        mob.setTarget(player);
        final Vec3d[] lastMob = {mob.getPos()};
        final Vec3d[] lastPlayer = {player.getPos()};
        final double[] path = {0.0D}, runnerPath = {0.0D}, aligned = {0.0D},
                weight = {0.0D}, closest = {mob.distanceTo(player)},
                largestStep = {0.0D}, maxLateral = {0.0D};
        final int[] alignedTicks = {0}, supportedTicks = {0}, movingTicks = {0};
        final boolean[] detour = {false}, farSide = {false};
        final Vec3d initialMob = mob.getPos();
        final double initialGap = mob.distanceTo(player);
        c.runAtEveryTick(() -> {
            long tick = c.getTick();
            if (tick > finish) return;
            // The runner never teleports after spawn. This corridor-traversing
            // motion is physically collision-resolved in the real world.
            double dz;
            if (blocked) {
                dz = tick % 82 < 41 ? .044D : -.044D;
            } else {
                dz = tick % 116 < 58 ? -.080D : .080D;
            }
            double dx = blocked ? 0.0D : (tick < 90 ? .018D : -.018D);
            player.move(MovementType.SELF, new Vec3d(dx, -.08D, dz));
            Vec3d m = mob.getPos(), p = player.getPos();
            Vec3d dm = m.subtract(lastMob[0]), dp = p.subtract(lastPlayer[0]);
            double mobStep = dm.length(), runnerStep = dp.length();
            largestStep[0] = Math.max(largestStep[0], mobStep);
            path[0] += mobStep; runnerPath[0] += runnerStep;
            double gap = m.distanceTo(p);
            closest[0] = Math.min(closest[0], gap);
            if (mob.isOnGround() && physicalFootSupport(c, mob)) supportedTicks[0]++;
            if (mobStep >= .025D) movingTicks[0]++;
            if (!blocked && tick >= 4 && gap > 4.0D && dm.horizontalLength() >= .035D) {
                Vec3d toPlayer = p.subtract(lastMob[0]);
                double direct = Math.hypot(toPlayer.x, toPlayer.z);
                double distance = Math.hypot(dm.x, dm.z);
                if (direct > .001D && distance > .001D) {
                    double cos = (dm.x * toPlayer.x + dm.z * toPlayer.z) / (distance * direct);
                    aligned[0] += Math.max(-1.0D, Math.min(1.0D, cos)) * distance;
                    weight[0] += distance;
                    alignedTicks[0]++;
                }
                // Perpendicular to the ORIGINAL visible target bearing. A
                // nearby late moving target should not trigger a false detour.
                Vec3d baseline = lastPlayer[0].subtract(initialMob);
                double sx = 19.0D, sz = 6.0D;
                double lateral = Math.abs((m.x-initialMob.x)*sz -
                        (m.z-initialMob.z)*sx)/Math.hypot(sx,sz);
                if (tick <= 45) maxLateral[0] = Math.max(maxLateral[0], lateral);
            }
            if (blocked) {
                Vec3d local = c.getRelative(m);
                detour[0] |= local.x >= 12.0D && local.x <= 17.5D
                        && local.z >= 10.0D && local.z <= 13.0D;
                farSide[0] |= local.x >= 18.0D && local.x <= 29.0D;
            }
            boolean safe = mob.isAlive() && player.isAlive() && mob.getTarget() == player
                    && mobStep <= 1.15D && runnerStep <= .20D
                    && !c.getWorld().getBlockCollisions(mob,
                            mob.getBoundingBox().contract(.015D)).iterator().hasNext()
                    && !c.getWorld().getBlockCollisions(player,
                            player.getBoundingBox().contract(.015D)).iterator().hasNext()
                    && (mob.isOnGround() ? physicalFootSupport(c, mob) : true)
                    && physicalFootSupport(c, player);
            if (!safe) {
                CrossedNomad.LOGGER.error("P39_STRAIGHT_FAIL case={} tick={} unsupportedOrEmbedded=true mob={} player={} actorStep={} runnerStep={}",
                        caseId,tick,c.getRelative(m),c.getRelative(p),mobStep,runnerStep);
                c.throwGameTestException("P39_REAL_PHYSICS_UNSAFE case="+caseId+" tick="+tick);
            }
            if (tick % 10L == 0 || tick == finish) {
                Path currentPath = mob.getNavigation().getCurrentPath();
                CrossedNomad.LOGGER.info("P39_STRAIGHT_TRACE case={} tick={} actor={} player={} gap={} actorPath={} runnerPath={} weightedAlignment={} samples={} maxLateral={} directTicks={} certifiedOwner={} detour={} farSide={}",
                        caseId,tick,c.getRelative(m),c.getRelative(p),gap,path[0],runnerPath[0],
                        weight[0]>0?aligned[0]/weight[0]:0.0D,alignedTicks[0],maxLateral[0],
                        mob.getMoveControl() instanceof CrossedGroundMoveControl ground
                                ? NamedCrewP41FixtureCompat.getDirectGroundSteeringTicks(ground) : -1,
                        NamedCrewP41FixtureCompat.isPhase3ADirectPlayerBearingAllowed(mob.getTraversalGoal()),
                        detour[0],farSide[0]);
                if (!blocked && tick <= 100) {
                    CrossedNomad.LOGGER.info("P39_OWNER_TRACE tick={} phase3A={} directAllowed={} livePath={} reaches={} finished={} goal={}",
                            tick, mob.getTraversalGoal().isPhase3AGroundTravel(),
                            NamedCrewP41FixtureCompat.isPhase3ADirectPlayerBearingAllowed(mob.getTraversalGoal()),
                            currentPath == null ? "null" : System.identityHashCode(currentPath),
                            currentPath != null && currentPath.reachesTarget(),
                            currentPath == null || currentPath.isFinished(),
                            mob.getTraversalGoal().getDebugSummary());
                }
            }
            if (tick == finish) {
                double alignment = weight[0] > 0 ? aligned[0]/weight[0] : Double.NaN;
                CrossedNomad.LOGGER.info("P39_STRAIGHT_MEASURE case={} alignment={} samples={} actorPath={} runnerPath={} maxLateralFirst45={} initialGap={} closest={} groundedSupportedTicks={} movingTicks={} maxMobStep={} directTicks={} detour={} farSide={}",
                        caseId,alignment,alignedTicks[0],path[0],runnerPath[0],maxLateral[0],
                        initialGap,closest[0],supportedTicks[0],movingTicks[0],largestStep[0],
                        mob.getMoveControl() instanceof CrossedGroundMoveControl ground
                                ? NamedCrewP41FixtureCompat.getDirectGroundSteeringTicks(ground) : -1,
                        detour[0],farSide[0]);
                if ((!blocked && (!Double.isFinite(alignment) || alignedTicks[0] < 20))
                        || initialGap - closest[0] < 10.0D || path[0] < 15.0D
                        || runnerPath[0] < 7.0D || supportedTicks[0] < finish*.80D
                        || mob.getTraversalGoal().getConstructionStarts() != 0
                        || mob.getTraversalGoal().getBreachStarts() != 0
                        || blocked && (!detour[0] || !farSide[0])
                        || !blocked && alignment < .980D) {
                    CrossedNomad.LOGGER.error("P39_STRAIGHT_RED case={} weightedAlignment={} threshold=0.98 realDetour={} realFarSide={} physicalPath={} actorSupported={} realRunner={}",
                            caseId,alignment,detour[0],farSide[0],path[0],supportedTicks[0],runnerPath[0]);
                    c.throwGameTestException("P39_STRAIGHT_RED case="+caseId+" alignment="+alignment
                            +" detour="+detour[0]+" farSide="+farSide[0]);
                }
                CrossedNomad.LOGGER.info("P39_STRAIGHT_RESULT pass=true case={} alignment={} realMobPath={} realRunnerPath={} nearGap={} supportedTicks={} detour={}",
                        caseId,alignment,path[0],runnerPath[0],closest[0],supportedTicks[0],detour[0]);
                mob.discard();
                player.discard();
                c.complete();
                return;
            }
            lastMob[0]=m;
            lastPlayer[0]=p;
        });
    }
}
