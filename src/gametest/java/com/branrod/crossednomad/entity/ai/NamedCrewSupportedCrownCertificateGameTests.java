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

import java.util.Set;
import java.util.UUID;

/** Geometry-only FRONT_WALL certificate regressions. Full pursuit still needs an autonomous stress fixture. */
public final class NamedCrewSupportedCrownCertificateGameTests implements FabricGameTest {
    private static final String ARENA = "crossed_nomad_gametest:large_empty";

    @GameTest(templateName = ARENA, batchId = "p43_live_crown_constant_player", tickLimit = 660, required = true)
    public void namedNaturallyTopsOutWhenMovingPlayerRemainsOnUpperCrown(TestContext c) {
        autonomousCrownsWithActualSurvivalPlayer(c, false);
    }

    @GameTest(templateName = ARENA, batchId = "p43_live_crown_descending_player", tickLimit = 660, required = true)
    public void namedNaturallyTopsOutAfterMovingSurvivalPlayerStepsDown(TestContext c) {
        autonomousCrownsWithActualSurvivalPlayer(c, true);
    }

    private static void autonomousCrownsWithActualSurvivalPlayer(TestContext c, boolean descend) {
        setupTerrace(c);
        PlayerEntity player = c.createMockPlayer(GameMode.SURVIVAL);
        player.refreshPositionAndAngles(c.getAbsolute(new Vec3d(29.5D, 9.0D, 10.5D)), 0.0F, 0.0F);
        player.setInvulnerable(true);
        player.setOnGround(true);
        NamedCrewCrossedEntity builder = c.spawnEntity(ModEntities.NAMED_CREW_CROSSED, new BlockPos(5, 2, 10));
        GameTestEntityAccess.restoreDefaultGoals(builder);
        GameTestEntityAccess.clearTargetGoals(builder);
        builder.refreshPositionAndAngles(c.getAbsolute(new Vec3d(5.5D, 2.0D, 10.5D)), -90.0F, 0.0F);
        builder.setPersistent();
        builder.setOnGround(true);
        builder.refreshBuildBlockBudget();
        builder.setTarget(player);
        builder.addCommandTag("crossed_nomad.terrain_debug");
        UUID namedId = builder.getUuid(), playerId = player.getUuid();
        BlockPos firstSupport = c.getAbsolutePos(new BlockPos(5, 2, 10));
        double yHigh = c.getAbsolute(new Vec3d(0, 9, 0)).y;
        double yLow = c.getAbsolute(new Vec3d(0, 8, 0)).y;
        double lowerTargetX = c.getAbsolute(new Vec3d(31.5D, 8, 10.5D)).x;
        int material = builder.getBuildBlocksAvailable();
        final int[] firstCommit = {-1};
        final int[] descent = {-1};
        final double[] playerTravel = {0.0D};
        final Vec3d[] lastPlayer = {player.getPos()};
        final Vec3d[] lastBuilder = {builder.getPos()};
        c.runAtEveryTick(() -> {
            int tick = (int) c.getTick();
            String state = builder.getTraversalGoal().getDebugStateKey();
            c.assertTrue(builder.isAlive() && builder.getUuid().equals(namedId)
                            && player.getUuid().equals(playerId) && builder.getTarget() == player
                            && !player.isCreative() && !player.isSpectator(),
                    "must retain the original Named and Survival player throughout pursuit");
            c.assertTrue(builder.getPos().distanceTo(lastBuilder[0]) <= 1.15D,
                    "Named movement was not physically continuous");
            lastBuilder[0] = builder.getPos();
            if (firstCommit[0] < 0 && c.getWorld().getBlockState(firstSupport).isOf(Blocks.COBBLESTONE)) {
                firstCommit[0] = tick;
                c.assertTrue(builder.getBuildBlocksAvailable() == material - 1,
                        "original first pillar support must be physically paid");
                CrossedNomad.LOGGER.info("P43_CROWN_LIVE_FIRST descend={} tick={} actor={} player={} state={}",
                        descend, tick, builder.getPos(), player.getPos(), state);
            }
            if (firstCommit[0] >= 0) {
                if (descend && (player.getX() < lowerTargetX || !player.isOnGround()
                        || Math.abs(player.getY() - yLow) > .05D)) {
                    double dx = player.getX() < lowerTargetX ? .24D : 0.0D;
                    player.move(MovementType.SELF, new Vec3d(dx, -.08D, 0.0D));
                } else if (!descend) {
                    player.move(MovementType.SELF, new Vec3d(tick % 40 < 20 ? .025D : -.025D, -.08D, 0.0D));
                }
            }
            playerTravel[0] += player.getPos().distanceTo(lastPlayer[0]);
            lastPlayer[0] = player.getPos();
            if (descent[0] < 0 && descend && firstCommit[0] >= 0
                    && player.isOnGround() && Math.abs(player.getY() - yLow) < .05D) {
                descent[0] = tick;
                c.assertTrue(playerTravel[0] >= 1.5D, "player must walk onto the real lower shelf");
                CrossedNomad.LOGGER.info("P43_CROWN_LIVE_DESCEND tick={} builder={} target={} state={}",
                        tick, builder.getPos(), player.getPos(), state);
            }
            if (tick % 25 == 0) CrossedNomad.LOGGER.info(
                    "P43_CROWN_LIVE_TICK descend={} tick={} builder={} player={} first={} lower={} material={} state={}",
                    descend, tick, builder.getPos(), player.getPos(), firstCommit[0], descent[0],
                    builder.getBuildBlocksAvailable(), state);
            if (firstCommit[0] >= 0 && (!descend || descent[0] >= 0)
                    && builder.isOnGround() && Math.abs(builder.getY() - yHigh) < .05D
                    && builder.getX() >= c.getAbsolute(new Vec3d(6.0D, 9.0D, 10.5D)).x) {
                c.assertTrue(c.getWorld().getBlockState(firstSupport).isOf(Blocks.COBBLESTONE)
                                && builder.getBuildBlocksAvailable() < material
                                && playerTravel[0] > .5D,
                        "upper-deck ascent must use real paid support and genuine player movement");
                CrossedNomad.LOGGER.info("P43_CROWN_LIVE_PASS descend={} tick={} first={} lower={} playerTravel={}",
                        descend, tick, firstCommit[0], descent[0], playerTravel[0]);
                builder.discard();
                player.discard();
                c.complete();
            }
            if (tick >= 580) c.throwGameTestException(
                    "no true supported crown ascent while pursuing original live player"
                            + " descend=" + descend + " first=" + firstCommit[0]
                            + " lower=" + descent[0] + " builder=" + builder.getPos()
                            + " player=" + player.getPos() + " material=" + builder.getBuildBlocksAvailable()
                            + " state=" + state);
        });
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
