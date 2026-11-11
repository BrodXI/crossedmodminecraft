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

    @GameTest(templateName = ARENA, batchId = "p43_two_block_stair_overrun_certificate", tickLimit = 40, required = true)
    public void completeSupportedUpperReturnPermitsTwoBlockSideOvershoot(TestContext c) {
        setupTerrace(c);
        PlayerEntity player = c.createMockPlayer(GameMode.SURVIVAL);
        player.refreshPositionAndAngles(c.getAbsolute(new Vec3d(20.5D, 9.0D, 10.5D)), 0.0F, 0.0F);
        player.setInvulnerable(true);
        player.setOnGround(true);
        NamedCrewCrossedEntity actor = spawnReadOnlyActor(c, player, new BlockPos(5, 2, 6));
        var plan = CrossedTerrainPlanner.certifyFrontWallTopOut(actor, player.getBlockPos(),
                c.getAbsolutePos(new BlockPos(18, 2, 10)), Set.of(), 0.0D);
        c.assertTrue(plan.isPresent() && plan.get().actions().size() == 13
                        && plan.get().actions().getFirst().type() == CrossedTerrainPlanner.ActionType.PLACE_STEP
                        && plan.get().actions().getFirst().blockPos().equals(c.getAbsolutePos(new BlockPos(5, 2, 7)))
                        && plan.get().placements() == 6
                        && plan.get().endpoint().equals(c.getAbsolutePos(new BlockPos(6, 9, 12))),
                "a six-step staircase reaching two blocks past the player must win only when the whole upper return is safely certified; plan="
                        + plan);
        c.complete();
    }

    @GameTest(templateName = ARENA, batchId = "p43_unsafe_stair_overrun_certificate", tickLimit = 40, required = true)
    public void cannotOverrunOntoMissingUpperCrownSupport(TestContext c) {
        setupTerrace(c);
        c.setBlockState(new BlockPos(6, 8, 12), Blocks.AIR);
        PlayerEntity player = c.createMockPlayer(GameMode.SURVIVAL);
        player.refreshPositionAndAngles(c.getAbsolute(new Vec3d(20.5D, 9.0D, 10.5D)), 0.0F, 0.0F);
        player.setOnGround(true);
        NamedCrewCrossedEntity actor = spawnReadOnlyActor(c, player, new BlockPos(5, 2, 6));
        var plan = CrossedTerrainPlanner.certifyFrontWallTopOut(actor, player.getBlockPos(),
                c.getAbsolutePos(new BlockPos(18, 2, 10)), Set.of(), 0.0D);
        c.assertTrue(plan.isEmpty() || plan.get().actions().isEmpty()
                        || plan.get().actions().getFirst().type() != CrossedTerrainPlanner.ActionType.PLACE_STEP,
                "a missing actual upper landing must never certify the overshoot stair");
        c.complete();
    }

    @GameTest(templateName = ARENA, batchId = "p43_unowned_stair_overrun_negative", tickLimit = 40, required = true)
    public void initialStoneStandCannotInventBackwardStairContinuation(TestContext c) {
        setupTerrace(c);
        for (int y = 2; y <= 5; y++) {
            c.setBlockState(new BlockPos(5, y, 10), Blocks.STONE);
        }
        PlayerEntity player = c.createMockPlayer(GameMode.SURVIVAL);
        player.refreshPositionAndAngles(c.getAbsolute(new Vec3d(20.5D, 9.0D, 10.5D)), 0.0F, 0.0F);
        player.setOnGround(true);
        NamedCrewCrossedEntity actor = spawnReadOnlyActor(c, player, new BlockPos(5, 6, 10));
        c.assertTrue(c.getWorld().getBlockState(actor.getBlockPos().down()).isOf(Blocks.STONE),
                "source is a real stone stand, not a committed cobblestone staircase");
        var plan = CrossedTerrainPlanner.certifyFrontWallTopOut(actor, player.getBlockPos(),
                c.getAbsolutePos(new BlockPos(18, 6, 10)), Set.of(), 0.0D);
        c.assertTrue(plan.isEmpty() || plan.get().actions().isEmpty()
                        || plan.get().actions().getFirst().type() != CrossedTerrainPlanner.ActionType.PLACE_STEP,
                "no backward or sideways new staircase is admitted from unrelated natural stone");
        c.complete();
    }

    @GameTest(templateName = ARENA, batchId = "p43_physical_stair_overrun_pursuit", tickLimit = 760, required = true)
    public void namedBuildsReusableSixStepOvershootWithMovingSurvivalTarget(TestContext c) {
        setupTerrace(c);
        PlayerEntity player = c.createMockPlayer(GameMode.SURVIVAL);
        player.refreshPositionAndAngles(c.getAbsolute(new Vec3d(20.5D, 9.0D, 10.5D)), 0.0F, 0.0F);
        player.setInvulnerable(true);
        player.setOnGround(true);
        NamedCrewCrossedEntity actor = c.spawnEntity(ModEntities.NAMED_CREW_CROSSED, new BlockPos(5, 2, 6));
        GameTestEntityAccess.restoreDefaultGoals(actor);
        GameTestEntityAccess.clearTargetGoals(actor);
        actor.refreshPositionAndAngles(c.getAbsolute(new Vec3d(5.5D, 2.0D, 6.5D)), -90.0F, 0.0F);
        actor.setPersistent();
        actor.setOnGround(true);
        actor.refreshBuildBlockBudget();
        actor.setTarget(player);
        UUID identity = actor.getUuid();
        int initialMaterial = actor.getBuildBlocksAvailable();
        BlockPos oldPillar = c.getAbsolutePos(new BlockPos(5, 2, 6));
        boolean[] landed = new boolean[6];
        int[] prefix = {0};
        boolean[] fifthStepCertLogged = {false};
        Vec3d[] lastActor = {actor.getPos()};
        Vec3d[] lastPlayer = {player.getPos()};
        double[] playerTravel = {0.0D};
        c.runAtEveryTick(() -> {
            int tick = (int) c.getTick();
            player.move(MovementType.SELF, new Vec3d(tick % 90 < 45 ? 0.055D : -0.055D, -0.08D, 0.0D));
            playerTravel[0] += player.getPos().distanceTo(lastPlayer[0]);
            lastPlayer[0] = player.getPos();
            c.assertTrue(actor.isAlive() && actor.getUuid().equals(identity) && actor.getTarget() == player
                            && !player.isCreative() && !player.isSpectator(),
                    "original Named and original genuinely moving Survival player must remain");
            c.assertTrue(actor.getPos().distanceTo(lastActor[0]) <= 1.15D, "no nonphysical actor movement");
            lastActor[0] = actor.getPos();
            c.assertTrue(!c.getWorld().getBlockState(oldPillar).isOf(Blocks.COBBLESTONE),
                    "a non-reusable vertical pillar displaced the fully supported six-step staircase");
            int currentPrefix = 0;
            for (int i = 0; i < 6; i++) {
                BlockPos support = c.getAbsolutePos(new BlockPos(5, 2 + i, 7 + i));
                if (c.getWorld().getBlockState(support).isOf(Blocks.COBBLESTONE)) {
                    c.assertTrue(currentPrefix == i && (i == 0 || landed[i - 1]),
                            "all six paid supports require ordered real previous touchdown");
                    currentPrefix++;
                    if (actor.isOnGround() && actor.getBlockPos().equals(support.up())) landed[i] = true;
                }
            }
            if (currentPrefix != prefix[0]) {
                prefix[0] = currentPrefix;
                CrossedNomad.LOGGER.info("P43_OVERSHOOT_STAIR_COMMIT tick={} count={} actor={} target={}",
                        tick, currentPrefix, actor.getPos(), player.getPos());
            }
            if (!fifthStepCertLogged[0] && prefix[0] == 5 && landed[4]
                    && actor.isOnGround() && actor.getBlockPos().equals(c.getAbsolutePos(new BlockPos(5, 7, 11)))) {
                fifthStepCertLogged[0] = true;
                var certified = CrossedTerrainPlanner.certifyFrontWallTopOut(actor, player.getBlockPos(),
                        c.getAbsolutePos(new BlockPos(18, 2, 10)), Set.of(), 0.0D);
                CrossedNomad.LOGGER.info("P43_OVERSHOOT_FIFTH_STAND tick={} actor={} target={} nextSide={} vertical={} certificate={} state={}",
                        tick, actor.getPos(), player.getPos(),
                        c.getWorld().getBlockState(c.getAbsolutePos(new BlockPos(5, 7, 12))),
                        c.getWorld().getBlockState(c.getAbsolutePos(new BlockPos(5, 7, 11))),
                        certified.map(p -> "actions=" + p.actions() + " endpoint=" + p.endpoint()).orElse("NONE"),
                        actor.getTraversalGoal().getDebugStateKey());
            }
            if (prefix[0] == 6 && landed[5] && actor.isOnGround()
                    && actor.getBlockPos().getY() >= c.getAbsolutePos(new BlockPos(0, 9, 0)).getY()
                    && actor.getBlockPos().getX() >= c.getAbsolutePos(new BlockPos(6, 9, 12)).getX()) {
                c.assertTrue(initialMaterial - actor.getBuildBlocksAvailable() == 6
                                && playerTravel[0] >= 5.0D,
                        "six physically paid steps and real player movement required");
                CrossedNomad.LOGGER.info("P43_OVERSHOOT_STAIR_PASS tick={} material={} travel={} actor={}",
                        tick, actor.getBuildBlocksAvailable(), playerTravel[0], actor.getPos());
                actor.discard();
                player.discard();
                c.complete();
            }
            if (tick >= 660) {
                StringBuilder extraBlocks = new StringBuilder();
                for (int z = 6; z <= 13; z++) for (int y = 2; y <= 8; y++) {
                    BlockPos pos = new BlockPos(5, y, z);
                    if (c.getBlockState(pos).isOf(Blocks.COBBLESTONE)) extraBlocks.append(pos).append(' ');
                }
                c.throwGameTestException("real six-step overshoot staircase failed: prefix=" + prefix[0]
                            + " actor=" + actor.getPos() + " target=" + player.getPos()
                            + " fifthCertified=" + fifthStepCertLogged[0] + " allPlaced=" + extraBlocks
                            + " state=" + actor.getTraversalGoal().getDebugStateKey());
            }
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
        return spawnReadOnlyActor(c, player, new BlockPos(5, 2, 10));
    }

    private static NamedCrewCrossedEntity spawnReadOnlyActor(TestContext c, PlayerEntity player, BlockPos feet) {
        NamedCrewCrossedEntity actor = c.spawnEntity(ModEntities.NAMED_CREW_CROSSED, feet);
        actor.refreshPositionAndAngles(c.getAbsolute(new Vec3d(feet.getX() + .5D, feet.getY(), feet.getZ() + .5D)), -90.0F, 0.0F);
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
