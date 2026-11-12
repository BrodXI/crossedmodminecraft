package com.branrod.crossednomad.entity.ai;

import com.branrod.crossednomad.CrossedNomad;
import com.branrod.crossednomad.entity.NamedCrewCrossedEntity;
import com.branrod.crossednomad.gametest.GameTestEntityAccess;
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

import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Geometry-only FRONT_WALL certificate regressions. Full pursuit still needs an autonomous stress fixture. */
public final class NamedCrewSupportedCrownCertificateGameTests implements FabricGameTest {
    private static final String ARENA = "crossed_nomad_gametest:large_empty";

    /** Physical W11 opportunity: a grounded actor has only four target-side
     * cells of projection, but the supported crown admits a return from z12.
     * Two original, material-empty followers must subsequently use the paid
     * world route. No plan injection or actor chase teleport is permitted. */
    @GameTest(templateName = ARENA, batchId = "p43_w11_four_projection_autonomous_reuse", tickLimit = 1040, required = true)
    public void fourBlockProjectionMustBuildReusableRouteForMovingSurvivalAndFollowers(TestContext c) {
        setupTerrace(c);
        PlayerEntity player = c.createMockPlayer(GameMode.SURVIVAL);
        player.refreshPositionAndAngles(c.getAbsolute(new Vec3d(20.5D, 9.0D, 10.5D)), 0.0F, 0.0F);
        player.setInvulnerable(true);
        player.setOnGround(true);
        NamedCrewCrossedEntity builder = spawnLiveActor(c, player, new BlockPos(5, 2, 6));
        NamedCrewCrossedEntity a = spawnLiveActor(c, player, new BlockPos(3, 2, 6));
        NamedCrewCrossedEntity b = spawnLiveActor(c, player, new BlockPos(2, 2, 5));
        for (NamedCrewCrossedEntity follower : List.of(a, b)) {
            follower.setAiDisabled(true);
            while (follower.consumeBuildBlock()) { /* Real material exhaustion. */ }
        }
        List<NamedCrewCrossedEntity> actors = List.of(builder, a, b);
        UUID[] ids = {builder.getUuid(), a.getUuid(), b.getUuid()};
        Vec3d[] previous = {builder.getPos(), a.getPos(), b.getPos()};
        Vec3d[] lastPlayer = {player.getPos()};
        double[] travel = {0.0D};
        int[] builderUpper = {-1}, aUpper = {-1}, bUpper = {-1};
        int initialMaterial = builder.getBuildBlocksAvailable();
        BlockPos initialPillar = c.getAbsolutePos(new BlockPos(5, 2, 6));
        int deckY = c.getAbsolutePos(new BlockPos(6, 9, 10)).getY();
        int wallX = c.getAbsolutePos(new BlockPos(6, 9, 10)).getX();
        c.runAtEveryTick(() -> {
            int tick = (int) c.getTick();
            player.move(MovementType.SELF, new Vec3d(tick % 100 < 50 ? 0.055D : -0.055D, -0.08D, 0.0D));
            travel[0] += player.getPos().distanceTo(lastPlayer[0]);
            lastPlayer[0] = player.getPos();
            c.assertTrue(!player.isCreative() && !player.isSpectator(), "target must remain Survival");
            for (int i = 0; i < actors.size(); i++) {
                NamedCrewCrossedEntity actor = actors.get(i);
                c.assertTrue(actor.isAlive() && actor.getUuid().equals(ids[i]) && actor.getTarget() == player,
                        "original actor, target and identity must remain live: " + i);
                c.assertTrue(actor.getPos().distanceTo(previous[i]) <= 1.15D,
                        "actor was displaced without normal physics: " + i);
                c.assertTrue(!c.getWorld().getBlockCollisions(actor,
                                actor.getBoundingBox().contract(0.015D)).iterator().hasNext(),
                        "actor intersects real terrain: " + i);
                previous[i] = actor.getPos();
            }
            c.assertTrue(!c.getWorld().getBlockState(initialPillar).isOf(Blocks.COBBLESTONE),
                    "a private, unshareable pillar won over an independently supported side climb");
            int placed = 0, initialForwardPrefix = 0;
            for (int z = 7; z <= 12; z++) for (int y = 2; y <= 8; y++) {
                BlockPos p = c.getAbsolutePos(new BlockPos(5, y, z));
                if (!c.getWorld().getBlockState(p).isOf(Blocks.COBBLESTONE)) continue;
                placed++;
                c.assertTrue((z >= 7 && y == z - 5) || (z == 10 && y == 7),
                        "support outside physically supported side climb: " + p);
            }
            for (int i = 0; i < 6; i++) {
                if (c.getWorld().getBlockState(c.getAbsolutePos(new BlockPos(5, 2 + i, 7 + i)))
                        .isOf(Blocks.COBBLESTONE)) initialForwardPrefix++;
                else break;
            }
            if (placed >= 6 && c.getWorld().getBlockState(c.getAbsolutePos(new BlockPos(5, 5, 10)))
                    .isOf(Blocks.COBBLESTONE)) {
                BlockPos earlierStairHeadroom = c.getAbsolutePos(new BlockPos(5, 7, 10));
                c.assertTrue(c.getWorld().getBlockState(earlierStairHeadroom)
                                .getCollisionShape(c.getWorld(), earlierStairHeadroom).isEmpty(),
                        "a new paid top-out support sealed the previous real fourth-stair headroom; "
                                + "original followers cannot reuse this supposedly supported route");
            }
            c.assertTrue(initialMaterial - builder.getBuildBlocksAvailable() == placed,
                    "all paid supports must be real and material-accounted: " + placed);
            if (tick % 40 == 0) {
                CrossedNomad.LOGGER.info("P43_W11_FOUR_TRACE tick={} prefix={} paid={} builder={} state={}",
                        tick, initialForwardPrefix, placed, builder.getPos(),
                        builder.getTraversalGoal().getDebugStateKey());
            }
            if (builderUpper[0] < 0 && builder.isOnGround()
                    && builder.getBlockPos().getY() >= deckY && builder.getBlockPos().getX() >= wallX) {
                c.assertTrue(initialForwardPrefix >= 4 && placed >= 5,
                        "builder must actually construct the supported side ascent, not a private column");
                builderUpper[0] = tick;
                CrossedNomad.LOGGER.info("P43_W11_FOUR_RELEASE tick={} first={} second={} firstBudget={} secondBudget={} firstRecovery={} secondRecovery={}",
                        tick, a.getPos(), b.getPos(), a.getBuildBlockBudgetDebugSummary(),
                        b.getBuildBlockBudgetDebugSummary(), a.getNextBuildBlockRecoveryTick(),
                        b.getNextBuildBlockRecoveryTick());
                for (NamedCrewCrossedEntity follower : List.of(a, b)) {
                    follower.setAiDisabled(false);
                    follower.setTarget(player);
                }
            }
            if (builderUpper[0] >= 0) {
                if (tick % 30 == 0 || a.getBuildBlocksAvailable() != 0 || b.getBuildBlocksAvailable() != 0) {
                    CrossedNomad.LOGGER.info("P43_W11_FOUR_FOLLOWERS tick={} first={} ground={} budget={} state={} second={} ground={} budget={} state={}",
                            tick, a.getPos(), a.isOnGround(), a.getBuildBlockBudgetDebugSummary(),
                            a.getTraversalGoal().getDebugStateKey(), b.getPos(), b.isOnGround(),
                            b.getBuildBlockBudgetDebugSummary(), b.getTraversalGoal().getDebugStateKey());
                }
                c.assertTrue(a.getBuildBlocksAvailable() == 0 && b.getBuildBlocksAvailable() == 0,
                        "original followers must traverse without fresh material");
                if (aUpper[0] < 0 && a.isOnGround() && a.getBlockPos().getY() >= deckY
                        && a.getBlockPos().getX() >= wallX) aUpper[0] = tick;
                if (bUpper[0] < 0 && b.isOnGround() && b.getBlockPos().getY() >= deckY
                        && b.getBlockPos().getX() >= wallX) bUpper[0] = tick;
                if (aUpper[0] >= 0 && bUpper[0] >= 0) {
                    c.assertTrue(travel[0] >= 5.0D, "moving Survival player must travel physically");
                    CrossedNomad.LOGGER.info("P43_W11_FOUR_PASS builder={} followerA={} followerB={} paid={} travel={}",
                            builderUpper[0], aUpper[0], bUpper[0], placed, travel[0]);
                    for (NamedCrewCrossedEntity mob : actors) mob.discard();
                    player.discard();
                    c.complete();
                }
                if (tick - builderUpper[0] >= 500) {
                    c.throwGameTestException("original material-empty followers could not reuse the built route: "
                            + a.getPos() + " / " + b.getPos());
                }
            } else if (tick >= 500) {
                c.throwGameTestException("four-projection builder never reached the real deck: "
                        + builder.getPos() + " " + builder.getTraversalGoal().getDebugStateKey());
            }
        });
    }

    @GameTest(templateName = ARENA, batchId = "p43_w11_unowned_backward_stair_negative", tickLimit = 40, required = true)
    public void originalStoneFloorMustNotInventBackwardStairAuthority(TestContext c) {
        setupTerrace(c);
        for (int y = 2; y <= 5; y++) c.setBlockState(new BlockPos(5, y, 10), Blocks.STONE);
        PlayerEntity player = c.createMockPlayer(GameMode.SURVIVAL);
        player.refreshPositionAndAngles(c.getAbsolute(new Vec3d(20.5D, 9.0D, 10.5D)), 0.0F, 0.0F);
        player.setOnGround(true);
        NamedCrewCrossedEntity actor = c.spawnEntity(ModEntities.NAMED_CREW_CROSSED, new BlockPos(5, 6, 10));
        actor.refreshPositionAndAngles(c.getAbsolute(new Vec3d(5.5D, 6.0D, 10.5D)), -90.0F, 0.0F);
        actor.setAiDisabled(true);
        actor.setPersistent();
        actor.setOnGround(true);
        actor.refreshBuildBlockBudget();
        actor.setTarget(player);
        c.assertTrue(c.getWorld().getBlockState(actor.getBlockPos().down()).isOf(Blocks.STONE),
                "source floor must be original stone, not a previously paid and landed support");
        var plan = CrossedTerrainPlanner.certifyFrontWallTopOut(actor, player.getBlockPos(),
                c.getAbsolutePos(new BlockPos(18, 6, 10)), Set.of(), 0.0D);
        c.assertTrue(plan.isEmpty() || plan.get().actions().isEmpty()
                        || plan.get().actions().getFirst().type() != CrossedTerrainPlanner.ActionType.PLACE_STEP,
                "a previously unbuilt natural floor must never gain a backward staircase mutation");
        c.complete();
    }

    /** The autonomous W11 runner can entice vanilla to abandon a short, safe
     * lower wall approach for a much longer partial along the outer wall end.
     * Keep the original real actor moving toward the wall before considering
     * that incomplete detour. No path or motion is injected into the mob. */
    @GameTest(templateName = ARENA, batchId = "p43_w11_live_lip_partial_retention", tickLimit = 180, required = true)
    public void movingUpperSurvivalRunnerCannotPullOriginalNamedOffSafeWallApproach(TestContext c) {
        for (int x = 1; x <= 65; x++) for (int z = 1; z <= 40; z++) {
            c.setBlockState(new BlockPos(x, 0, z), Blocks.BEDROCK);
            c.setBlockState(new BlockPos(x, 1, z), Blocks.STONE);
        }
        for (int x = 18; x <= 65; x++) for (int z = 5; z <= 35; z++)
            for (int y = 2; y <= 8; y++) c.setBlockState(new BlockPos(x, y, z), Blocks.STONE);

        PlayerEntity player = c.createMockPlayer(GameMode.SURVIVAL);
        player.refreshPositionAndAngles(c.getAbsolute(new Vec3d(30.5D, 9.0D, 20.5D)), 0.0F, 0.0F);
        player.setInvulnerable(true);
        player.setOnGround(true);
        NamedCrewCrossedEntity actor = spawnLiveActor(c, player, new BlockPos(8, 2, 20));
        actor.refreshPositionAndAngles(c.getAbsolute(new Vec3d(8.2D, 2.0D, 19.9D)), -90.0F, 0.0F);
        UUID original = actor.getUuid();
        Vec3d[] previous = {actor.getPos()};
        boolean[] lipSeen = {false};
        int wallX = c.getAbsolutePos(new BlockPos(18, 2, 20)).getX();
        int lowerY = c.getAbsolutePos(new BlockPos(8, 2, 20)).getY();
        int lowSide = c.getAbsolutePos(new BlockPos(18, 2, 5)).getZ();
        c.runAtEveryTick(() -> {
            int tick = (int) c.getTick();
            player.move(MovementType.SELF, new Vec3d(0.28D, -0.08D, 0.0D));
            c.assertTrue(actor.isAlive() && actor.getUuid().equals(original) && actor.getTarget() == player,
                    "original Named pursuit identity must remain live");
            c.assertTrue(actor.getPos().distanceTo(previous[0]) <= 1.15D,
                    "the original actor must move physically without displacement");
            c.assertTrue(!c.getWorld().getBlockCollisions(actor,
                    actor.getBoundingBox().contract(0.015D)).iterator().hasNext(),
                    "the original actor cannot tunnel through the real wall");
            previous[0] = actor.getPos();
            var path = actor.getNavigation().getCurrentPath();
            BlockPos end = path == null || path.getEnd() == null ? null : path.getEnd().getBlockPos();
            if (end != null && !path.reachesTarget() && end.getY() == lowerY
                    && end.getX() == wallX - 1 && Math.abs(end.getZ() - player.getBlockPos().getZ()) <= 2) {
                lipSeen[0] = true;
            }
            if (lipSeen[0] && actor.getX() < wallX - 2.0D && end != null && !path.reachesTarget()
                    && end.getY() == lowerY && end.getZ() <= lowSide + 1) {
                c.throwGameTestException("W11 original safe lip path was prematurely replaced by lower border detour"
                        + " tick=" + tick + " actor=" + actor.getPos() + " end=" + end
                        + " player=" + player.getPos());
            }
            if (tick % 10 == 0) {
                CrossedNomad.LOGGER.info("P43_W11_LIP_TRACE tick={} actor={} player={} pathEnd={} lipSeen={}",
                        tick, actor.getPos(), player.getPos(), end, lipSeen[0]);
            }
            if (lipSeen[0] && actor.getX() >= wallX - 1.95D) {
                c.assertTrue(player.getX() - c.getAbsolute(new Vec3d(30.5D, 9.0D, 20.5D)).x >= 4.0D,
                        "upper Survival runner must have actually traveled beyond the earlier target");
                CrossedNomad.LOGGER.info("P43_W11_LIP_PASS tick={} actor={} player={}",
                        tick, actor.getPos(), player.getPos());
                actor.discard();
                player.discard();
                c.complete();
            } else if (tick >= 125) {
                c.throwGameTestException("original autonomous Named never retained a physical wall approach: "
                        + actor.getPos() + " lip=" + lipSeen[0] + " path=" + end);
            }
        });
    }

    /** The exact W11 8x8 original-crowd spawn arrangement. This is a short
     * routing regression, not a 480-tick performance qualification. */
    @GameTest(templateName = ARENA, batchId = "p43_w11_original_crowd_lip_route", tickLimit = 145, required = true)
    public void liveOriginalCrowdKeepsRealWallLipApproachBeforeOuterFloorDetour(TestContext c) {
        for (int x = -4; x <= 80; x++) for (int z = -5; z <= 45; z++) {
            c.setBlockState(new BlockPos(x, 0, z), Blocks.BEDROCK);
            c.setBlockState(new BlockPos(x, 1, z), Blocks.STONE);
        }
        for (int x = 18; x <= 80; x++) for (int z = 5; z <= 35; z++)
            for (int y = 2; y <= 8; y++) c.setBlockState(new BlockPos(x, y, z), Blocks.STONE);
        PlayerEntity player = c.createMockPlayer(GameMode.SURVIVAL);
        player.refreshPositionAndAngles(c.getAbsolute(new Vec3d(30.5D, 9.0D, 20.5D)), 0.0F, 0.0F);
        player.setInvulnerable(true);
        player.setOnGround(true);
        NamedCrewCrossedEntity[] crew = new NamedCrewCrossedEntity[64];
        UUID[] originals = new UUID[64];
        Vec3d[] previous = new Vec3d[64];
        boolean[] lipSeen = new boolean[64];
        int[] tracedSlots = {30, 31, 34, 35, 39};
        // A small live subset of the original W11 cohort retains the actual
        // spawn cells and actor physics without locking all 64 behind one
        // dense GameTest starting gate before any vanilla path can exist.
        int[] spawnSlots = {22, 23, 29, 30, 31, 34, 35, 38, 39, 40, 46, 47};
        for (int slot : spawnSlots) {
            double x = 0.5D + (slot % 8) * 1.1D;
            double z = 15.5D + (slot / 8) * 1.1D;
            NamedCrewCrossedEntity mob = spawnLiveActor(c, player,
                    new BlockPos((int) Math.floor(x), 2, (int) Math.floor(z)));
            mob.refreshPositionAndAngles(c.getAbsolute(new Vec3d(x, 2.0D, z)), -90.0F, 0.0F);
            crew[slot] = mob;
            originals[slot] = mob.getUuid();
            previous[slot] = mob.getPos();
        }
        int wallX = c.getAbsolutePos(new BlockPos(18, 2, 20)).getX();
        int floorY = c.getAbsolutePos(new BlockPos(8, 2, 20)).getY();
        int wallEdgeZ = c.getAbsolutePos(new BlockPos(18, 2, 5)).getZ();
        int targetZ = c.getAbsolutePos(new BlockPos(30, 9, 20)).getZ();
        c.runAtEveryTick(() -> {
            int tick = (int) c.getTick();
            player.move(MovementType.SELF, new Vec3d(0.28D, -0.08D, 0.0D));
            for (int slot : tracedSlots) {
                NamedCrewCrossedEntity mob = crew[slot];
                c.assertTrue(mob.isAlive() && originals[slot].equals(mob.getUuid())
                                && mob.getTarget() == player, "original W11 actor/target changed: " + slot);
                c.assertTrue(mob.getPos().distanceTo(previous[slot]) <= 1.15D,
                        "original W11 actor jumped unrealistically: " + slot);
                c.assertTrue(!c.getWorld().getBlockCollisions(mob,
                                mob.getBoundingBox().contract(0.015D)).iterator().hasNext(),
                        "original W11 actor intersects terrain: " + slot);
                previous[slot] = mob.getPos();
                var path = mob.getNavigation().getCurrentPath();
                BlockPos end = path != null && path.getEnd() != null ? path.getEnd().getBlockPos() : null;
                if (end != null && !path.reachesTarget() && end.getY() == floorY
                        && end.getX() == wallX - 1 && Math.abs(end.getZ() - targetZ) <= 2) {
                    lipSeen[slot] = true;
                }
                if (lipSeen[slot] && mob.getX() < wallX - 2.0D
                        && end != null && !path.reachesTarget() && end.getY() == floorY
                        && end.getZ() <= wallEdgeZ - 1) {
                    c.throwGameTestException("W11 first wrong: original " + slot
                            + " abandoned unfinished safe wall-lip route for lower outer-border partial"
                            + " tick=" + tick + " actor=" + mob.getPos() + " end=" + end
                            + " player=" + player.getPos());
                }
                if (tick % 10 == 0) {
                    CrossedNomad.LOGGER.info("P43_W11_CROWD_LIP_TRACE tick={} slot={} actor={} end={} lip={} aiDisabled={} terrain={}",
                            tick, slot, mob.getPos(), end, lipSeen[slot], mob.isAiDisabled(),
                            mob.getTerrainDebugSummary());
                }
            }
            if (tick == 20) {
                // W11 original baseline: both actors still own a safe,
                // unfinished eight-node lip approach, but have already
                // issued SEVEN fresh A* probes in twenty ticks. With a
                // 10-tick scheduled cadence, same-player block drift must
                // not silently restart a sound lower walk every 3-4 ticks.
                for (int slot : new int[]{31, 39}) {
                    NamedCrewCrossedEntity mob = crew[slot];
                    var path = mob.getNavigation().getCurrentPath();
                    c.assertTrue(lipSeen[slot] && path != null && !path.isFinished()
                                    && !path.reachesTarget() && mob.getX() < wallX - 2.0D,
                            "physical moving-target partial must still be live at tick 20, slot=" + slot);
                    c.assertTrue(mob.getTraversalGoal().getFreshProbeCount() <= 4L,
                            "FIRST WRONG: same-player drift evicted an incomplete safe wall approach before"
                                    + " its 10-tick probe cadence; slot=" + slot + " probes="
                                    + mob.getTraversalGoal().getFreshProbeCount());
                }
            }
            if (tick >= 85) {
                int lips = 0, advanced = 0;
                for (int slot : tracedSlots) {
                    if (lipSeen[slot]) lips++;
                    if (crew[slot].getX() >= c.getAbsolute(new Vec3d(10.0D, 2.0D, 20.0D)).x) advanced++;
                }
                c.assertTrue(lips >= 3 && advanced >= 3,
                        "original crowd must obtain safe lower wall routes and make real progress: lips="
                                + lips + " advanced=" + advanced);
                CrossedNomad.LOGGER.info("P43_W11_CROWD_LIP_PASS tick={} lips={} progressed={} target={}",
                        tick, lips, advanced, player.getPos());
                for (var mob : crew) if (mob != null) mob.discard();
                player.discard();
                c.complete();
            }
        });
    }

    private static NamedCrewCrossedEntity spawnLiveActor(TestContext c, PlayerEntity player, BlockPos p) {
        NamedCrewCrossedEntity actor = c.spawnEntity(ModEntities.NAMED_CREW_CROSSED, p);
        GameTestEntityAccess.restoreDefaultGoals(actor);
        GameTestEntityAccess.clearTargetGoals(actor);
        actor.refreshPositionAndAngles(c.getAbsolute(new Vec3d(p.getX() + 0.5D, p.getY(), p.getZ() + 0.5D)),
                -90.0F, 0.0F);
        actor.setPersistent();
        actor.setOnGround(true);
        actor.refreshBuildBlockBudget();
        actor.setTarget(player);
        return actor;
    }

    @GameTest(templateName = ARENA, batchId = "p43_supported_wall_crown", tickLimit = 160, required = true)
    public void descendingSurvivalTargetKeepsPhysicallySupportedUpperCrownReachable(TestContext c) {
        setupTerrace(c);
        PlayerEntity player = c.createMockPlayer(GameMode.SURVIVAL);
        player.refreshPositionAndAngles(c.getAbsolute(new Vec3d(29.5D, 9.0D, 10.5D)), 0.0F, 0.0F);
        player.setInvulnerable(true);
        player.setOnGround(true);
        NamedCrewCrossedEntity actor = spawnReadOnlyActor(c, player);
        BlockPos detourEnd = c.getAbsolutePos(new BlockPos(18, 2, 10));
        c.assertTrue(CrossedTerrainPlanner.certifyFrontWallTopOut(actor, player.getBlockPos(),
                        detourEnd, Set.of(), 0.0D).isPresent(),
                "precondition: the original, fully supported high-crown route must be certifiable");

        final Vec3d[] lastPlayer = {player.getPos()};
        final double[] travel = {0.0D};
        c.runAtEveryTick(() -> {
            double lowerStandY = c.getAbsolutePos(new BlockPos(0, 8, 0)).getY();
            // Keep actual gravity/collision motion until grounded on the lower
            // stone support. The floored BlockPos changes before true touchdown.
            if (!player.isOnGround() || Math.abs(player.getY() - lowerStandY) > 0.05D) {
                double dx = player.getX() < c.getAbsolute(new Vec3d(31.5D, 8.0D, 10.5D)).x
                        ? 0.24D : 0.0D;
                player.move(MovementType.SELF, new Vec3d(dx, -0.08D, 0.0D));
            }
            travel[0] += player.getPos().distanceTo(lastPlayer[0]);
            lastPlayer[0] = player.getPos();
            c.assertTrue(!player.isCreative() && !player.isSpectator()
                            && actor.getTarget() == player && actor.isOnGround()
                            && !c.getWorld().getBlockCollisions(player,
                                    player.getBoundingBox().contract(0.01D)).iterator().hasNext(),
                    "the original moving Survival target and safe grounded Named must stay real");
            if (player.isOnGround() && Math.abs(player.getY() - lowerStandY) < 0.05D
                    && player.getBlockPos().getX() >= c.getAbsolutePos(new BlockPos(31, 8, 10)).getX()) {
                c.assertTrue(travel[0] >= 1.5D, "the runner must physically walk off the crown");
                var plan = CrossedTerrainPlanner.certifyFrontWallTopOut(actor, player.getBlockPos(),
                        detourEnd, Set.of(), 0.0D);
                // A FRONT_WALL certificate contains only the physically paid
                // pillar prefix. Its verified supported crown walk is a proof,
                // not an injected MOVE or a fabricated complete native path.
                c.assertTrue(plan.isPresent() && plan.get().start().equals(actor.getBlockPos())
                                && plan.get().objective().equals(player.getBlockPos())
                                && plan.get().endpoint().equals(c.getAbsolutePos(new BlockPos(5, 9, 10)))
                                && plan.get().placements() == 7
                                && plan.get().breaks() == 0 && !plan.get().reachesGoal()
                                && c.getBlockState(new BlockPos(5, 2, 10)).isAir(),
                        "a physically paid, safe y9 crown must remain reachable when the moving target steps to y8"
                                + "; actual=" + plan + "; player=" + player.getPos());
                c.complete();
            }
            if (c.getTick() >= 140) {
                c.throwGameTestException("precondition failed: Survival player did not reach the genuine lower step"
                        + "; player=" + player.getPos() + "; travel=" + travel[0]);
            }
        });
    }

    @GameTest(templateName = ARENA, batchId = "p43_unsafe_wall_crown", tickLimit = 40, required = true)
    public void noCertificateWhenHigherCrownHasActualSolidEntry(TestContext c) {
        setupTerrace(c);
        c.setBlockState(new BlockPos(6, 9, 10), Blocks.BEDROCK);
        PlayerEntity player = c.createMockPlayer(GameMode.SURVIVAL);
        player.refreshPositionAndAngles(c.getAbsolute(new Vec3d(31.5D, 8.0D, 10.5D)), 0.0F, 0.0F);
        player.setOnGround(true);
        NamedCrewCrossedEntity actor = spawnReadOnlyActor(c, player);
        BlockPos detourEnd = c.getAbsolutePos(new BlockPos(18, 2, 10));
        c.assertTrue(CrossedTerrainPlanner.certifyFrontWallTopOut(actor, player.getBlockPos(),
                        detourEnd, Set.of(), 0.0D).isEmpty(),
                "an obstructed actual crown entry cannot grant movement or construction authority");
        c.complete();
    }

    @GameTest(templateName = ARENA, batchId = "p43_exhausted_wall_crown", tickLimit = 40, required = true)
    public void oneExtraStepCannotExceedActualMaterialBudget(TestContext c) {
        setupTerrace(c);
        PlayerEntity player = c.createMockPlayer(GameMode.SURVIVAL);
        player.refreshPositionAndAngles(c.getAbsolute(new Vec3d(31.5D, 8.0D, 10.5D)), 0.0F, 0.0F);
        player.setOnGround(true);
        NamedCrewCrossedEntity actor = spawnReadOnlyActor(c, player);
        int initial = actor.getBuildBlocksAvailable();
        c.assertTrue(initial >= 7, "Named must start with sufficient normal material to exercise the cap");
        while (actor.getBuildBlocksAvailable() > 6) {
            c.assertTrue(actor.consumeBuildBlock(), "only existing material accounting may spend the setup budget");
        }
        c.assertTrue(actor.getBuildBlocksAvailable() == 6
                        && CrossedTerrainPlanner.certifyFrontWallTopOut(actor, player.getBlockPos(),
                                c.getAbsolutePos(new BlockPos(18, 2, 10)), Set.of(), 0.0D).isEmpty(),
                "an extra paid support must not be invented with six blocks for a seven-step crown");
        c.complete();
    }

    private static NamedCrewCrossedEntity spawnReadOnlyActor(TestContext c, PlayerEntity player) {
        NamedCrewCrossedEntity actor = c.spawnEntity(ModEntities.NAMED_CREW_CROSSED, new BlockPos(5, 2, 10));
        actor.refreshPositionAndAngles(c.getAbsolute(new Vec3d(5.5D, 2.0D, 10.5D)), -90.0F, 0.0F);
        actor.setAiDisabled(true);
        actor.setPersistent();
        actor.setOnGround(true);
        actor.refreshBuildBlockBudget();
        actor.setTarget(player);
        return actor;
    }

    private static void setupTerrace(TestContext c) {
        for (int x = 1; x <= 36; x++) for (int z = 2; z <= 17; z++) {
            c.setBlockState(new BlockPos(x, 0, z), Blocks.BEDROCK);
            c.setBlockState(new BlockPos(x, 1, z), Blocks.STONE);
        }
        for (int x = 6; x <= 30; x++) for (int z = 6; z <= 13; z++) for (int y = 2; y <= 8; y++) {
            c.setBlockState(new BlockPos(x, y, z), Blocks.STONE);
        }
        for (int x = 31; x <= 32; x++) for (int z = 6; z <= 13; z++) for (int y = 2; y <= 7; y++) {
            c.setBlockState(new BlockPos(x, y, z), Blocks.STONE);
        }
    }
}
