package com.branrod.crossednomad.entity.ai;

import java.lang.reflect.Field;
import java.util.Set;

import com.branrod.crossednomad.CrossedNomad;
import com.branrod.crossednomad.entity.NamedCrewCrossedEntity;
import com.branrod.crossednomad.gametest.GameTestEntityAccess;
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
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.GameMode;

/**
 * Test-only attempt to reproduce W11's distant USABLE/idle lower-wall trap.
 * Any missing *independently certified* six-support route is a NON-RED fixture
 * failure, not evidence that the Goal wrongly prefers an incomplete path.
 * Neither the Goal, budgets nor the actor's physical movement are modified.
 */
public final class NamedCrewW11DistantPartialRedGameTests implements FabricGameTest {
    private static final String ARENA = "crossed_nomad_gametest:large_empty";
    private static final int FINISH = 260;
    private static final int LOWER_Y = 2; // W11 world feet y77, translated to GameTest local y2.
    private static final int UPPER_Y = 9; // Seven-high solid face: W11 y77..83, top y84.

    @GameTest(templateName = ARENA, batchId = "p43_w11_distant_legal_partial_red",
            tickLimit = FINISH + 25, required = true)
    public void realSixStepStairDoesNotLoseToUnproductiveDistantPartial(TestContext c) {
        for (int x = 12; x <= 47; x++) for (int z = 2; z <= 15; z++) {
            c.setBlockState(new BlockPos(x, 0, z), Blocks.BEDROCK);
            c.setBlockState(new BlockPos(x, 1, z), Blocks.STONE);
        }
        // Exact W11 topology translated into this independent GameTest area.
        // The wall begins immediately east of the lower grounded x17 stand.
        // The six exterior supports must rise along +Z before moving onto
        // the REAL y9 crown at x18. The crown remains supported to the runner.
        for (int x = 18; x <= 44; x++) for (int z = 6; z <= 15; z++)
            for (int y = LOWER_Y; y < UPPER_Y; y++)
                c.setBlockState(new BlockPos(x, y, z), Blocks.BEDROCK);

        PlayerEntity player = c.createMockPlayer(GameMode.SURVIVAL);
        player.refreshPositionAndAngles(c.getAbsolute(new Vec3d(39.5D, UPPER_Y, 13.5D)), 0, 0);
        player.setInvulnerable(true);
        player.setOnGround(true); // Initial pose only; thereafter collision-constrained SELF move.
        NamedCrewCrossedEntity actor = c.spawnEntity(ModEntities.NAMED_CREW_CROSSED,
                new BlockPos(17, LOWER_Y, 6));
        GameTestEntityAccess.restoreDefaultGoals(actor);
        GameTestEntityAccess.clearTargetGoals(actor);
        actor.refreshPositionAndAngles(c.getAbsolute(new Vec3d(17.5D, LOWER_Y, 6.5D)), -90, 0);
        actor.setPersistent();
        actor.setOnGround(true); // Spawn initialization only, never forced after this.
        actor.refreshBuildBlockBudget();
        actor.setTarget(player);

        // This is a geometrically real, ground-supported lower detour beyond the
        // east end of the solid wall, not a path/lease injected into the Goal.
        BlockPos lowerDetour = c.getAbsolutePos(new BlockPos(45, LOWER_Y, 14));
        c.assertTrue(c.getWorld().getBlockState(lowerDetour.down()).isSolidBlock(
                        c.getWorld(), lowerDetour.down())
                        && c.getWorld().getBlockState(lowerDetour).isAir()
                        && c.getWorld().getBlockState(lowerDetour.up()).isAir(),
                "P43_W11_NON_RED_PRECONDITION: lower detour witness is not physically free and supported");
        c.assertTrue(actor.isOnGround() && actor.getBlockPos().equals(
                        c.getAbsolutePos(new BlockPos(17, LOWER_Y, 6)))
                        && actor.getBuildBlocksAvailable() == 16
                        && actor.canBuildToReach() && actor.canPillarToReach()
                        && CrossedWorldModificationPolicy.isMobWorldModificationAllowed(c.getWorld())
                        && budgetConstant("MAX_PLANS_PER_SERVER_TICK") == 4
                        && budgetConstant("MAX_PROBES_PER_SERVER_TICK") == 32,
                "P43_W11_NON_RED_PRECONDITION: actor, full material, world permission or original 4/32 budgets absent");
        Path initial = CrossedNaturalPathProbe.findFreshPathTo(actor, player, 1);
        c.assertTrue(initial != null && initial.getEnd() != null && !initial.reachesTarget(),
                "P43_W11_NON_RED_PRECONDITION: actual fresh vanilla route must be incomplete");
        CrossedTerrainPlanner.TerrainPlan initialStair = certifiedSixStep(actor, player, lowerDetour);
        c.assertTrue(initialStair != null,
                "P43_W11_NON_RED_PRECONDITION: no legally supported fully certified six-step crown from current stand"
                        + "; actor=" + actor.getPos() + " initialEnd=" + initial.getEnd()
                        + " player=" + player.getBlockPos());

        CrossedNomad.LOGGER.info(
                "P43_W11_RED_PRECONDITION source968=968bb06 x17Lower={} yLocal={} player={} naturalEnd={} length={} maxY={} sixStepActions={} materials={} caps=4/32",
                actor.getBlockPos(), LOWER_Y, player.getBlockPos(), initial.getEnd(),
                initial.getLength(), highest(initial), initialStair.actions(), actor.getBuildBlocksAvailable());

        final Vec3d starting = actor.getPos();
        final Vec3d[] previousActor = {starting}, previousPlayer = {player.getPos()};
        final double[] playerTravel = {0.0D};
        final long[] priorProbeCount = {actor.getTraversalGoal().getFreshProbeCount()};
        final int[] qualifiedUsable = {0}, idleUsableTicks = {0}, firstIdle = {-1};
        final int[] observedPartial = {0}, observedComplete = {0}, highestRise = {LOWER_Y};
        final boolean[] anyConstruction = {false}, preconditionBroke = {false};

        c.runAtEveryTick(() -> {
            int tick = (int) c.getTick();
            if (tick > FINISH) return;
            // Continue moving on the actually supported stone crown without
            // changing position directly, levitating, or freezing the runner.
            double z = c.getRelative(player.getPos()).z;
            double dz = z >= 14.2D ? -0.085D : z <= 10.7D ? 0.085D
                    : tick % 88 < 44 ? 0.085D : -0.085D;
            player.move(MovementType.SELF, new Vec3d(0.0D, -0.08D, dz));
            playerTravel[0] += player.getPos().distanceTo(previousPlayer[0]);
            previousPlayer[0] = player.getPos();
            Vec3d now = actor.getPos();
            double moved = now.distanceTo(previousActor[0]);
            previousActor[0] = now;
            c.assertTrue(player.isAlive() && actor.isAlive() && actor.getTarget() == player
                            && player.isOnGround() && actor.getBuildBlocksAvailable() <= 16
                            && moved <= 1.15D
                            && !c.getWorld().getBlockCollisions(actor,
                                    actor.getBoundingBox().contract(0.015D)).iterator().hasNext(),
                    "P43_W11_NON_RED_PRECONDITION: actual collision, target or live actor became invalid");
            highestRise[0] = Math.max(highestRise[0],
                    actor.getBlockPos().getY() - c.getAbsolutePos(new BlockPos(0, 0, 0)).getY());
            anyConstruction[0] |= actor.getTraversalGoal().getConstructionStarts() > 0;

            String goal = actor.getTraversalGoal().getDebugStateKey();
            boolean usable = goal.contains("|probe=USABLE|");
            boolean idle = actor.getNavigation().isIdle()
                    && actor.getNavigation().getCurrentPath() == null;
            boolean lowerStationary = actor.isOnGround()
                    && actor.getBlockPos().getY() == c.getAbsolutePos(new BlockPos(0, LOWER_Y, 0)).getY()
                    && now.squaredDistanceTo(starting) < 0.20D * 0.20D
                    && !anyConstruction[0];
            long admitted = actor.getTraversalGoal().getFreshProbeCount();
            if (admitted > priorProbeCount[0]) {
                // Diagnostic second opinion is another genuinely FRESH vanilla
                // Path; CrossedNaturalPathProbe restores all live navigator state.
                Path fresh = CrossedNaturalPathProbe.findFreshPathTo(actor, player, 1);
                if (fresh != null && fresh.getEnd() != null && !fresh.reachesTarget())
                    observedPartial[0]++;
                if (fresh != null && fresh.reachesTarget()) observedComplete[0]++;
                if (usable && lowerStationary && idle && fresh != null
                        && fresh.getEnd() != null && !fresh.reachesTarget()) qualifiedUsable[0]++;
                if (tick % 20 < 4) {
                    CrossedNomad.LOGGER.info(
                            "P43_W11_RED_PATH tick={} source={} actor={} player={} move={} idle={} grounded={} admitted={} probe={} escalation={} freshEnd={} freshLen={} freshIndex={} freshMaxY={} reaches={} qualified={} material={}",
                            tick, actor.getBlockPos(), actor.getPos(), player.getPos(), moved, idle,
                            actor.isOnGround(), admitted, usable ? "USABLE" : goal,
                            goal.contains("|escalation=true|"),
                            fresh == null ? null : fresh.getEnd(),
                            fresh == null ? 0 : fresh.getLength(),
                            fresh == null ? -1 : fresh.getCurrentNodeIndex(), highest(fresh),
                            fresh != null && fresh.reachesTarget(), qualifiedUsable[0],
                            actor.getBuildBlocksAvailable());
                }
                priorProbeCount[0] = admitted;
            }
            if (usable && idle && lowerStationary) {
                if (firstIdle[0] < 0) firstIdle[0] = tick;
                idleUsableTicks[0]++;
            } else {
                firstIdle[0] = -1;
                idleUsableTicks[0] = 0;
            }
            if (firstIdle[0] >= 0 && tick - firstIdle[0] >= 80
                    && idleUsableTicks[0] >= 80 && qualifiedUsable[0] >= 4) {
                // A failing precondition is NON-RED, even after USABLE history:
                // current actual world/claims/bodies/material may have changed.
                var liveStair = certifiedSixStep(actor, player, lowerDetour);
                if (liveStair == null || playerTravel[0] < 5.0D || observedComplete[0] > 0) {
                    preconditionBroke[0] = true;
                    c.throwGameTestException("P43_W11_NON_RED_PRECONDITION: no current legal six-step staircase,"
                            + " moving grounded Survival player or persistently incomplete vanilla path"
                            + " live=" + liveStair + " travel=" + playerTravel[0]
                            + " complete=" + observedComplete[0]);
                    return;
                }
                c.throwGameTestException("P43_W11_DISTANT_PARTIAL_PHYSICAL_RED: same grounded x17 lower stand"
                        + " suppressed independent FAILED escalation for >=80 ticks despite"
                        + " live certified fully supported 6-PLACE_STEP upper approach"
                        + "; playerTravel=" + playerTravel[0]
                        + " freshPartials=" + observedPartial[0]
                        + " USABLE=" + qualifiedUsable[0]
                        + " navIdle=" + idle + " probeCount=" + admitted
                        + " actualGoal=" + goal
                        + " liveCertificate=" + liveStair.actions());
                return;
            }
            if (tick == FINISH) {
                CrossedNomad.LOGGER.info(
                        "P43_W11_NON_RED_OUTCOME source968=968bb06 actor={} player={} grounded={} maxLocalY={} partial={} complete={} usable={} travel={} idleWindow={} construction={} preconditionBroke={}",
                        actor.getPos(), player.getPos(), actor.isOnGround(), highestRise[0],
                        observedPartial[0], observedComplete[0], qualifiedUsable[0],
                        playerTravel[0], idleUsableTicks[0], anyConstruction[0], preconditionBroke[0]);
                c.assertTrue(playerTravel[0] >= 9.0D,
                        "P43_W11_NON_RED_PRECONDITION: Survival player did not move far enough naturally");
                actor.discard();
                player.discard();
                c.complete();
            }
        });
    }

    private static CrossedTerrainPlanner.TerrainPlan certifiedSixStep(
            NamedCrewCrossedEntity actor, PlayerEntity player, BlockPos detour) {
        if (!actor.isOnGround() || actor.isInFluid() || actor.hasVehicle()
                || !actor.canBuildToReach() || !actor.canPillarToReach()
                || actor.getBuildBlocksAvailable() < 6
                || !CrossedWorldModificationPolicy.isMobWorldModificationAllowed(actor.getWorld())) return null;
        var certificate = CrossedTerrainPlanner.certifyFrontWallTopOut(
                actor, player.getBlockPos(), detour, Set.of(), 0.0D);
        if (certificate.isEmpty()) return null;
        var plan = certificate.get();
        if (!plan.start().equals(actor.getBlockPos()) || plan.breaks() != 0
                || plan.placements() != 6 || plan.actions().isEmpty()
                || plan.actions().stream().filter(a -> a.type() == CrossedTerrainPlanner.ActionType.PLACE_STEP)
                        .count() != 6
                || plan.actions().stream().anyMatch(a -> a.type() != CrossedTerrainPlanner.ActionType.PLACE_STEP
                        && a.type() != CrossedTerrainPlanner.ActionType.MOVE)
                || plan.endpoint().getY() != actor.getBlockPos().getY() + 7) return null;
        for (var action : plan.actions()) {
            if (action.type() == CrossedTerrainPlanner.ActionType.PLACE_STEP
                    && !actor.getWorld().getBlockState(action.blockPos()).isAir()) return null;
        }
        return plan;
    }

    private static int highest(Path path) {
        if (path == null) return Integer.MIN_VALUE;
        int highest = Integer.MIN_VALUE;
        for (int i = Math.max(0, path.getCurrentNodeIndex()); i < path.getLength(); i++)
            highest = Math.max(highest, path.getNode(i).y);
        return highest;
    }

    private static int budgetConstant(String name) {
        try {
            Field f = CrossedTraversalGoal.class.getDeclaredField(name);
            f.setAccessible(true);
            return f.getInt(null);
        } catch (ReflectiveOperationException ex) {
            throw new IllegalStateException("Cannot inspect source-locked original planner/probe cap", ex);
        }
    }
}
