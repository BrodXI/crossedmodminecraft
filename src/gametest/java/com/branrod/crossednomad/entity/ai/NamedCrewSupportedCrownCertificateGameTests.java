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

    /**
     * W11 planner RED: a solid obstruction above the first pillar must not
     * force placing through that solid block when one real, grounded,
     * loaded adjacent source has a complete independently certified climb.
     * Geometry and live entities are genuine Minecraft world state.
     */
    @GameTest(templateName = ARENA, batchId = "w11_blocked_shaft_adjacent_certificate",
            tickLimit = 40, required = true)
    public void exhaustedObstructedShaftCertifiesSafeAdjacentPhysicalSource(TestContext c) {
        setupTerrace(c);
        PlayerEntity player = c.createMockPlayer(GameMode.SURVIVAL);
        player.refreshPositionAndAngles(c.getAbsolute(new Vec3d(20.5D, 9.0D, 10.5D)), 0.0F, 0.0F);
        player.setOnGround(true);
        NamedCrewCrossedEntity actor = spawnReadOnlyActor(c, player);
        BlockPos original = c.getAbsolutePos(new BlockPos(5, 2, 10));
        BlockPos obstruction = c.getAbsolutePos(new BlockPos(5, 7, 10));
        c.assertTrue(CrossedTerrainPlanner.certifyExhaustedFrontWallTopOut(
                        actor, player.getBlockPos(), Set.of(), 0.0D).isPresent(),
                "control: a real unobstructed shaft must have a full physical crown certificate");
        c.setBlockState(new BlockPos(5, 7, 10), Blocks.BEDROCK);
        var nearby = CrossedTerrainPlanner.certifyExhaustedFrontWallTopOut(
                actor, player.getBlockPos(), Set.of(), 0.0D);
        c.assertTrue(nearby.isPresent(),
                "W11_BLOCKED_PILLAR_RED: a solid original head obstruction must allow a separately certified adjacent source");
        if (nearby.isPresent()) {
            var plan = nearby.get();
            c.assertTrue(original.equals(plan.start()) && plan.actions().size() >= 2,
                    "alternate construction must begin at the real original actor and include a physical approach");
            var approach = plan.actions().get(0);
            BlockPos source = approach.standPos();
            c.assertTrue(approach.type() == CrossedTerrainPlanner.ActionType.MOVE
                            && approach.sourcePos().equals(original)
                            && source.getY() == original.getY()
                            && Math.abs(source.getX() - original.getX())
                                + Math.abs(source.getZ() - original.getZ()) == 1,
                    "rerouting must require a real one-block grounded MOVE, never a teleport");
            var paid = plan.actions().stream().filter(CrossedTerrainPlanner.TerrainAction::modifiesWorld)
                    .findFirst();
            c.assertTrue(paid.isPresent()
                            && paid.get().type() == CrossedTerrainPlanner.ActionType.PILLAR_UP
                            && paid.get().sourcePos().equals(source)
                            && plan.placements() > 0 && plan.breaks() == 0,
                    "new source must have its own real paid pillar and no break through the obstruction");
            c.assertTrue(c.getWorld().getBlockState(obstruction).isOf(Blocks.BEDROCK),
                    "planner must not modify or reinterpret the original solid head obstruction");
            c.assertTrue(actor.getBlockPos().equals(original),
                    "certification cannot move the live actor without physical traversal");
        }

        // With both real neighboring grounded sources blocked as well, the
        // planner must fail closed rather than fabricate support or collision.
        c.setBlockState(new BlockPos(5, 2, 9), Blocks.BEDROCK);
        c.setBlockState(new BlockPos(5, 2, 11), Blocks.BEDROCK);
        c.assertTrue(CrossedTerrainPlanner.certifyExhaustedFrontWallTopOut(
                        actor, player.getBlockPos(), Set.of(), 0.0D).isEmpty(),
                "no full safe neighboring certificate means no move or construction permission");
        c.complete();
    }

    /**
     * W11 RED: the first grounded neighbor can have a complete solid-wall
     * approach but an obstructed headroom cell higher in its pillar. Another
     * genuinely reachable neighboring source must still be considered within
     * the same bounded admission. Never place through either BEDROCK shaft.
     */
    @GameTest(templateName = ARENA, batchId = "w11_multi_source_certification",
            tickLimit = 40, required = true)
    public void exhaustedWallTriesNextIndependentlySafeSourceAfterFirstHighShaftFails(TestContext c) {
        setupTerrace(c);
        PlayerEntity player = c.createMockPlayer(GameMode.SURVIVAL);
        player.refreshPositionAndAngles(c.getAbsolute(new Vec3d(20.5D, 9.0D, 10.5D)), 0.0F, 0.0F);
        player.setOnGround(true);
        NamedCrewCrossedEntity actor = spawnReadOnlyActor(c, player);
        BlockPos origin = c.getAbsolutePos(new BlockPos(5, 2, 10));
        BlockPos north = c.getAbsolutePos(new BlockPos(5, 2, 9));
        BlockPos south = c.getAbsolutePos(new BlockPos(5, 2, 11));
        BlockPos blockedOrigin = c.getAbsolutePos(new BlockPos(5, 7, 10));
        BlockPos blockedNorth = c.getAbsolutePos(new BlockPos(5, 7, 9));
        BlockPos blockedSouth = c.getAbsolutePos(new BlockPos(5, 7, 11));

        // Real stone ceiling obstructions, not false occupancy overrides.
        c.setBlockState(new BlockPos(5, 7, 10), Blocks.BEDROCK);
        c.setBlockState(new BlockPos(5, 7, 9), Blocks.BEDROCK);
        c.assertTrue(c.getWorld().getBlockState(north).isAir()
                        && c.getWorld().getBlockState(south).isAir(),
                "both source approaches must remain genuinely walkable");
        var attempt = CrossedTerrainPlanner.certifyExhaustedFrontWallTopOut(
                actor, player.getBlockPos(), Set.of(), 0.0D);
        c.assertTrue(attempt.isPresent(),
                "W11_MULTI_SOURCE_RED: do not stop at first walkable candidate with blocked upper pillar");
        if (attempt.isPresent()) {
            var plan = attempt.get();
            c.assertTrue(plan.start().equals(origin) && plan.actions().size() > 2
                            && plan.placements() > 0 && plan.breaks() == 0,
                    "alternate must be a complete paid, non-destructive route from the original actor");
            var approach = plan.actions().get(0);
            c.assertTrue(approach.type() == CrossedTerrainPlanner.ActionType.MOVE
                            && approach.sourcePos().equals(origin) && approach.standPos().equals(south),
                    "must physically approach the SOUTH source after the NORTH pillar proves obstructed");
            var pillar = plan.actions().stream()
                    .filter(CrossedTerrainPlanner.TerrainAction::modifiesWorld).findFirst();
            c.assertTrue(pillar.isPresent()
                            && pillar.get().type() == CrossedTerrainPlanner.ActionType.PILLAR_UP
                            && pillar.get().sourcePos().equals(south),
                    "only a separately certified SOUTH pillar may be constructed");
            c.assertTrue(actor.getBlockPos().equals(origin)
                            && c.getWorld().getBlockState(blockedOrigin).isOf(Blocks.BEDROCK)
                            && c.getWorld().getBlockState(blockedNorth).isOf(Blocks.BEDROCK),
                    "certification cannot move actor or damage either blocked shaft");
        }

        // When the last nearby grounded shaft is blocked as well, the planner
        // must fail closed, not fabricate a path or modify solid material.
        c.setBlockState(new BlockPos(5, 7, 11), Blocks.BEDROCK);
        c.assertTrue(CrossedTerrainPlanner.certifyExhaustedFrontWallTopOut(
                        actor, player.getBlockPos(), Set.of(), 0.0D).isEmpty(),
                "all obstructed high shafts must deny physical ascent");
        c.assertTrue(c.getWorld().getBlockState(blockedSouth).isOf(Blocks.BEDROCK),
                "fail closed without changing the last blocked shaft");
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
