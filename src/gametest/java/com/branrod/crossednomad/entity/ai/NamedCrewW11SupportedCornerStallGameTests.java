package com.branrod.crossednomad.entity.ai;

import java.lang.reflect.Field;
import java.util.Set;

import com.branrod.crossednomad.CrossedNomad;
import com.branrod.crossednomad.entity.NamedCrewCrossedEntity;
import com.branrod.crossednomad.gametest.GameTestEntityAccess;
import com.branrod.crossednomad.pressure.PressureSettings;
import com.branrod.crossednomad.registry.ModEntities;
import com.branrod.crossednomad.util.CrossedNaturalPathProbe;
import com.branrod.crossednomad.util.CrossedWorldModificationPolicy;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.Blocks;
import net.minecraft.entity.MovementType;
import net.minecraft.entity.ai.pathing.Path;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.shape.VoxelShapes;
import net.minecraft.world.GameMode;

/**
 * One separate source-locked physical successor to the failed out-of-template
 * x39 witness. The 32x16 large_empty structure, seven-high wall, support
 * footprint and starting corner match the previously passing real six-step
 * staircase fixture. No test command moves either actor after spawn, creates
 * a stair support, or changes the Goal. A missing full-world certificate is
 * explicitly NON-RED.
 */
public final class NamedCrewW11SupportedCornerStallGameTests implements FabricGameTest {
    private static final String ARENA = "crossed_nomad_gametest:large_empty";
    private static final int FINISH = 260;

    @GameTest(templateName = ARENA, batchId = "p43_w11_supported_corner_usable_stall",
            tickLimit = FINISH + 25, required = true)
    public void physicallyLegalSixSupportCornerDoesNotStallBehindUsablePartials(TestContext c) {
        // All initial support exists naturally before the pursuer spawns.
        // This is the independent, already physical-proven geometry from the
        // real reusable-staircase control. The prior test used x39, outside
        // the original 32-wide template; this one stays inside x0..31.
        for (int x = 1; x <= 30; x++) for (int z = 2; z <= 13; z++) {
            c.setBlockState(new BlockPos(x, 0, z), Blocks.BEDROCK);
            c.setBlockState(new BlockPos(x, 1, z), Blocks.STONE);
        }
        for (int x = 6; x <= 30; x++) for (int z = 6; z <= 13; z++)
            for (int y = 2; y <= 8; y++)
                c.setBlockState(new BlockPos(x, y, z), Blocks.BEDROCK);

        PlayerEntity player = c.createMockPlayer(GameMode.SURVIVAL);
        player.refreshPositionAndAngles(c.getAbsolute(new Vec3d(20.5D, 9.0D, 12.5D)), 0, 0);
        player.setInvulnerable(true);
        player.setOnGround(true); // Only the original spawn initialization.
        NamedCrewCrossedEntity actor = c.spawnEntity(ModEntities.NAMED_CREW_CROSSED, new BlockPos(5, 2, 6));
        GameTestEntityAccess.restoreDefaultGoals(actor);
        GameTestEntityAccess.clearTargetGoals(actor);
        actor.refreshPositionAndAngles(c.getAbsolute(new Vec3d(5.5D, 2.0D, 6.5D)), -90.0F, 0.0F);
        actor.setPersistent();
        actor.setOnGround(true); // Never set again after spawn.
        actor.refreshBuildBlockBudget();
        actor.setTarget(player);

        BlockPos source = c.getAbsolutePos(new BlockPos(5, 2, 6));
        BlockPos target = c.getAbsolutePos(new BlockPos(20, 9, 12));
        BlockPos lowerDetour = c.getAbsolutePos(new BlockPos(18, 2, 10));
        c.assertTrue(actor.getBlockPos().equals(source) && actor.isOnGround()
                        && player.isOnGround() && player.getBlockPos().equals(target)
                        && actor.getBuildBlocksAvailable() == 16
                        && actor.canBuildToReach() && actor.canPillarToReach()
                        && actor.getTarget() == player
                        && CrossedWorldModificationPolicy.isMobWorldModificationAllowed(c.getWorld())
                        && cap("MAX_PLANS_PER_SERVER_TICK") == 4
                        && cap("MAX_PROBES_PER_SERVER_TICK") == 32
                        && PressureSettings.getTerrainMaxActionsPerPlan() >= 13,
                "P43_W11_S2_NON_RED_PRECONDITION: live rank/material/goal/mob grief or original planner caps invalid");
        // Every required side support is an EMPTY cell beside seven-block
        // naturally solid face. The actor, runner and all chunks must be real.
        c.assertTrue(c.getWorld().isChunkLoaded(new ChunkPos(source).toLong())
                        && c.getWorld().isChunkLoaded(new ChunkPos(target).toLong())
                        && c.getWorld().isChunkLoaded(new ChunkPos(lowerDetour).toLong())
                        && !c.getWorld().getBlockCollisions(actor,
                                actor.getBoundingBox().contract(.015D)).iterator().hasNext(),
                "P43_W11_S2_NON_RED_PRECONDITION: source/crown/detour chunk or real body invalid");
        for (int i = 0; i < 6; i++) {
            BlockPos support = c.getAbsolutePos(new BlockPos(5, 2 + i, 7 + i));
            BlockPos wallLower = c.getAbsolutePos(new BlockPos(6, 2 + i, 7 + i));
            BlockPos wallUpper = wallLower.up();
            c.assertTrue(c.getWorld().isChunkLoaded(new ChunkPos(support).toLong())
                            && c.getWorld().getBlockState(support).isAir()
                            && c.getWorld().getBlockState(wallLower).isOf(Blocks.BEDROCK)
                            && c.getWorld().getBlockState(wallUpper).isOf(Blocks.BEDROCK)
                            && CrossedWorldModificationPolicy.canPlaceAfterActorMoves(
                                    c.getWorld(), support, Blocks.COBBLESTONE.getDefaultState(), actor)
                            && c.getWorld().doesNotIntersectEntities(actor,
                                    VoxelShapes.cuboid(new Box(support)))
                            && !actor.getBoundingBox().intersects(new Box(support))
                            && !player.getBoundingBox().intersects(new Box(support)),
                    "P43_W11_S2_NON_RED_PRECONDITION: support "+i
                            +" lacks wall attachment, real occupancy or live placement permission at "+support);
        }
        BlockPos landing = c.getAbsolutePos(new BlockPos(6, 9, 12));
        c.assertTrue(c.getWorld().getBlockState(landing.down()).isOf(Blocks.BEDROCK)
                        && c.getWorld().getBlockState(landing).isAir()
                        && c.getWorld().getBlockState(landing.up()).isAir()
                        && c.getWorld().getBlockState(lowerDetour.down()).isOf(Blocks.STONE)
                        && c.getWorld().getBlockState(lowerDetour).isOf(Blocks.BEDROCK),
                "P43_W11_S2_NON_RED_PRECONDITION: natural crown/side geometry wrong");
        // The lowerDetour need only be a true lower, face-crossing reference.
        // It is physically inside the wall at y2 (as in the verified original
        // certificate test), so no standalone pedestrian path is fabricated.
        Path originalNatural = CrossedNaturalPathProbe.findFreshPathTo(actor, player, 1);
        c.assertTrue(originalNatural != null && !originalNatural.reachesTarget()
                        && originalNatural.getEnd() != null,
                "P43_W11_S2_NON_RED_PRECONDITION: a complete vanilla route wins");
        var certified = exactSixStep(actor, player, lowerDetour, landing, c);
        c.assertTrue(certified != null,
                "P43_W11_S2_NON_RED_PRECONDITION: source side-stair full-world six-support certificate absent;"
                        +" nativeEnd="+originalNatural.getEnd()+" player="+player.getBlockPos());
        CrossedNomad.LOGGER.info("P43_W11_S2_CERTIFIED source={} player={} naturalEnd={} naturalLen={} naturalMaxY={} stepActions={} cap=4/32 materials={}",
                source, player.getBlockPos(), originalNatural.getEnd(), originalNatural.getLength(),
                maxY(originalNatural), certified.actions(), actor.getBuildBlocksAvailable());

        final Vec3d firstStand = actor.getPos();
        final Vec3d[] lastActor = {firstStand}, lastPlayer = {player.getPos()};
        final long[] lastProbeCount = {actor.getTraversalGoal().getFreshProbeCount()};
        final int[] freshPartial = {0}, freshComplete = {0}, usableAdmitted = {0};
        final int[] idleStartedAt = {-1}, idleTicks = {0}, constructionAt = {-1};
        final double[] playerTravel = {0.0D};
        final boolean[] physicalAscent = {false};

        c.runAtEveryTick(() -> {
            int tick = (int) c.getTick();
            if (tick > FINISH) return;
            double relativeX = c.getRelative(player.getPos()).x;
            double dx = relativeX >= 21.5D ? -0.055D
                    : relativeX <= 20.1D ? 0.055D : tick % 100 < 50 ? 0.055D : -0.055D;
            player.move(MovementType.SELF, new Vec3d(dx, -.08D, 0));
            playerTravel[0] += player.getPos().distanceTo(lastPlayer[0]);
            lastPlayer[0] = player.getPos();
            Vec3d actual = actor.getPos();
            double actorDelta = actual.distanceTo(lastActor[0]);
            lastActor[0] = actual;
            c.assertTrue(actor.isAlive() && player.isAlive()
                            && actor.getTarget() == player
                            && !player.isCreative() && !player.isSpectator() && player.isOnGround()
                            && actorDelta <= 1.15D
                            && actor.getBuildBlocksAvailable() <= 16
                            && !c.getWorld().getBlockCollisions(actor,
                                    actor.getBoundingBox().contract(.015D)).iterator().hasNext(),
                    "P43_W11_S2_NON_RED_PRECONDITION: real collision/motion, player or Named identity invalid");
            physicalAscent[0] |= actor.isOnGround() && actor.getBlockPos().getY() > source.getY();
            if (constructionAt[0] < 0 && actor.getTraversalGoal().getConstructionStarts() > 0)
                constructionAt[0] = tick;
            String key = actor.getTraversalGoal().getDebugStateKey();
            boolean usable = key.contains("|probe=USABLE|");
            boolean idle = actor.getNavigation().isIdle() && actor.getNavigation().getCurrentPath() == null;
            boolean still = actor.isOnGround() && actor.getBlockPos().equals(source)
                    && actor.getPos().squaredDistanceTo(firstStand) < 0.20D * 0.20D
                    && actor.getTraversalGoal().getConstructionStarts() == 0;
            long admitted = actor.getTraversalGoal().getFreshProbeCount();
            if (admitted > lastProbeCount[0]) {
                // Independent fresh vanilla measurement. This probes the real
                // geometry but restores EntityNavigation state at exit.
                Path fresh = CrossedNaturalPathProbe.findFreshPathTo(actor, player, 1);
                if (fresh != null && fresh.getEnd() != null && !fresh.reachesTarget())
                    freshPartial[0]++;
                if (fresh != null && fresh.reachesTarget()) freshComplete[0]++;
                if (usable && still && idle && fresh != null
                        && fresh.getEnd() != null && !fresh.reachesTarget())
                    usableAdmitted[0]++;
                if ((tick % 20) < 4)
                    CrossedNomad.LOGGER.info("P43_W11_S2_PATH tick={} actor={} grounded={} idle={} player={} travel={} admitted={} naturalEnd={} naturalLength={} naturalIndex={} naturalMaxY={} reaches={} usable={} escalated={} goal={}",
                            tick, actor.getPos(), actor.isOnGround(), idle, player.getPos(), playerTravel[0],
                            admitted, fresh==null?null:fresh.getEnd(),
                            fresh==null?0:fresh.getLength(), fresh==null?-1:fresh.getCurrentNodeIndex(),
                            maxY(fresh), fresh!=null && fresh.reachesTarget(), usable,
                            key.contains("|escalation=true|"), key);
                lastProbeCount[0] = admitted;
            }
            if (usable && idle && still && freshComplete[0] == 0) {
                if (idleStartedAt[0] < 0) idleStartedAt[0] = tick;
                idleTicks[0]++;
            } else {
                idleStartedAt[0] = -1;
                idleTicks[0] = 0;
            }
            if (idleStartedAt[0] >= 0 && tick - idleStartedAt[0] >= 80
                    && idleTicks[0] >= 80 && usableAdmitted[0] >= 4) {
                var live = exactSixStep(actor, player, lowerDetour, landing, c);
                if (live == null || playerTravel[0] < 4.0D || freshComplete[0] > 0) {
                    c.throwGameTestException("P43_W11_S2_NON_RED_PRECONDITION: support/player/complete-path"
                            +" changed before 80-tick witness; live="+live+" travel="+playerTravel[0]
                            +" complete="+freshComplete[0]);
                    return;
                }
                c.throwGameTestException("P43_W11_S2_GENUINE_PHYSICAL_RED: grounded unmoving Named"
                        +" ignored >=80 real ticks of USABLE idle fresh nonreaching partial despite"
                        +" CURRENT legal six-step owned material/occupancy/crown certificate,"
                        +" moving Survival target, and zero independent FAILED escalation"
                        +" playerTravel="+playerTravel[0]+" freshPartial="+freshPartial[0]
                        +" usableAdmitted="+usableAdmitted[0]+" actualGoal="+key
                        +" liveSix="+live.actions());
                return;
            }
            // An early real construction is a NON-RED result: escalation is
            // already functioning, so this specific defect wasn't reproduced.
            if (constructionAt[0] >= 0 && tick >= 45 && playerTravel[0] >= 2.2D) {
                CrossedNomad.LOGGER.info("P43_W11_S2_NON_RED_BUILDS constructionAt={} actor={} blockMaterial={} playerTravel={} partial={} usable={} firstSupport={} goal={}",
                        constructionAt[0], actual, actor.getBuildBlocksAvailable(), playerTravel[0],
                        freshPartial[0], usableAdmitted[0],
                        c.getWorld().getBlockState(c.getAbsolutePos(new BlockPos(5,2,7))), key);
                actor.discard(); player.discard(); c.complete(); return;
            }
            if (tick == FINISH) {
                CrossedNomad.LOGGER.info("P43_W11_S2_INCONCLUSIVE_NON_RED actor={} player={} playerTravel={} freshPartial={} freshComplete={} usableAdmitted={} idleWindow={} builtAt={} ascent={} goal={}",
                        actual, player.getPos(), playerTravel[0], freshPartial[0],
                        freshComplete[0], usableAdmitted[0], idleTicks[0],
                        constructionAt[0], physicalAscent[0], key);
                c.assertTrue(playerTravel[0] >= 8.0D,
                        "P43_W11_S2_NON_RED_PRECONDITION: physical Survival runner never walked enough");
                actor.discard(); player.discard(); c.complete();
            }
        });
    }

    private static CrossedTerrainPlanner.TerrainPlan exactSixStep(
            NamedCrewCrossedEntity actor, PlayerEntity player, BlockPos lowerDetour,
            BlockPos crown, TestContext c) {
        if (!actor.isOnGround() || actor.isInFluid() || actor.hasVehicle()
                || actor.getBuildBlocksAvailable() != 16
                || !CrossedWorldModificationPolicy.isMobWorldModificationAllowed(actor.getWorld()))
            return null;
        var result = CrossedTerrainPlanner.certifyFrontWallTopOut(
                actor, player.getBlockPos(), lowerDetour, Set.of(), 0.0D);
        if (result.isEmpty()) return null;
        var plan = result.get();
        if (!plan.start().equals(actor.getBlockPos()) || !plan.endpoint().equals(crown)
                || plan.placements() != 6 || plan.breaks() != 0
                || plan.actions().size() != 13
                || plan.actions().stream().filter(a ->
                        a.type() == CrossedTerrainPlanner.ActionType.PLACE_STEP).count() != 6
                || plan.actions().stream().anyMatch(a ->
                        a.type() != CrossedTerrainPlanner.ActionType.MOVE
                                && a.type() != CrossedTerrainPlanner.ActionType.PLACE_STEP))
            return null;
        for (int i = 0; i < 6; i++) {
            BlockPos expected = c.getAbsolutePos(new BlockPos(5, 2+i, 7+i));
            if (!plan.actions().get(2*i).blockPos().equals(expected)
                    || plan.actions().get(2*i).type() != CrossedTerrainPlanner.ActionType.PLACE_STEP
                    || !actor.getWorld().getBlockState(expected).isAir()
                    || !actor.getWorld().doesNotIntersectEntities(actor,
                            VoxelShapes.cuboid(new Box(expected))))
                return null;
        }
        return plan;
    }

    private static int maxY(Path path) {
        if (path == null) return Integer.MIN_VALUE;
        int max = Integer.MIN_VALUE;
        for (int i = Math.max(0, path.getCurrentNodeIndex()); i < path.getLength(); i++)
            max = Math.max(max, path.getNode(i).y);
        return max;
    }

    private static int cap(String name) {
        try {
            Field f = CrossedTraversalGoal.class.getDeclaredField(name);
            f.setAccessible(true);
            return f.getInt(null);
        } catch (ReflectiveOperationException ex) {
            throw new IllegalStateException("Cannot inspect unchanged 968bb06 cap", ex);
        }
    }
}
