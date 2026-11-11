package com.branrod.crossednomad.gametest;

import com.branrod.crossednomad.CrossedNomad;
import com.branrod.crossednomad.entity.NamedCrewCrossedEntity;
import com.branrod.crossednomad.registry.ModEntities;
import com.branrod.crossednomad.util.CrossedNaturalPathProbe;
import net.minecraft.block.Blocks;
import net.minecraft.entity.MovementType;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.ai.pathing.Path;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.GameMode;

import java.util.Map;

/** Physical RED for the terrace's one-block under-height FRONT_WALL top-out. */
final class NamedCrewP43FrontWallCrownGameTests {
    static void run(TestContext c) {
        floor(c);
        for (int x = 18; x <= 42; x++) {
            for (int z = -15; z <= 15; z++) {
                for (int y = 2; y <= 8; y++) {
                    c.setBlockState(new BlockPos(x, y, z), Blocks.STONE);
                }
            }
        }
        // The first real stair is one block below the plateau crown.
        for (int x = 43; x <= 54; x++) {
            for (int z = -15; z <= 15; z++) {
                for (int y = 2; y <= 7; y++) {
                    c.setBlockState(new BlockPos(x, y, z), Blocks.STONE);
                }
            }
        }

        BlockPos start = new BlockPos(17, 2, 0);
        int plateauFeetY = c.getAbsolutePos(new BlockPos(0, 9, 0)).getY();
        int stairFeetY = c.getAbsolutePos(new BlockPos(0, 8, 0)).getY();
        int stairMinX = c.getAbsolutePos(new BlockPos(43, 8, 0)).getX();
        int crownMaxX = c.getAbsolutePos(new BlockPos(42, 9, 0)).getX();
        int wallMinZ = c.getAbsolutePos(new BlockPos(0, 0, -15)).getZ();
        int wallMaxZ = c.getAbsolutePos(new BlockPos(0, 0, 15)).getZ();
        double stairTargetX = c.getAbsolute(new Vec3d(43.5D, 8.0D, 0.5D)).x;
        PlayerEntity player = c.createMockPlayer(GameMode.SURVIVAL);
        player.refreshPositionAndAngles(c.getAbsolute(new Vec3d(41.5D, 9.0D, 0.5D)), 0.0F, 0.0F);
        player.setInvulnerable(true);
        player.setOnGround(true);

        NamedCrewCrossedEntity mob = c.spawnEntity(ModEntities.NAMED_CREW_CROSSED, start);
        GameTestEntityAccess.restoreDefaultGoals(mob);
        GameTestEntityAccess.clearTargetGoals(mob);
        mob.refreshPositionAndAngles(c.getAbsolute(new Vec3d(17.38D, 2.0D, 0.5D)), -90.0F, 0.0F);
        mob.setPersistent();
        mob.setOnGround(true);
        mob.refreshBuildBlockBudget();
        mob.setTarget(player);
        mob.getTraversalGoal().p43EnableGameTestEvents();

        Path initial = CrossedNaturalPathProbe.findFreshPathTo(mob, player, 1);
        CrossedNomad.LOGGER.info("P43_CROWN_INITIAL actor={} target={} reaches={} end={} length={} wallCrown={} firstBlockedStand={} supportedCrownStand={}",
                mob.getPos(), player.getPos(), initial != null && initial.reachesTarget(),
                initial == null ? null : initial.getEnd(), initial == null ? 0 : initial.getLength(),
                c.getAbsolutePos(new BlockPos(18, 8, 0)),
                c.getAbsolutePos(new BlockPos(18, 8, 0)),
                c.getAbsolutePos(new BlockPos(18, 9, 0)));
        c.assertTrue(initial != null && !initial.reachesTarget() && initial.getEnd() != null
                        && initial.getEnd().y == c.getAbsolutePos(start).getY()
                        && initial.getEnd().getBlockPos().getX() > c.getAbsolutePos(start).getX()
                        && (initial.getEnd().getBlockPos().getZ() < wallMinZ
                            || initial.getEnd().getBlockPos().getZ() > wallMaxZ),
                "fixture requires the same incomplete displaced lower-side native route as the terrace");

        final Vec3d[] previousMob = {mob.getPos()};
        final boolean[] movingPlayer = {false};
        final boolean[] playerReachedLowerStep = {false};
        final int[] playerLowerStepTick = {-1};
        final int[] firstCrownPlanTick = {-1};
        final int[] lowerAdmitted = {0};
        final int[] lowerDenied = {0};
        final int[] lowerResults = {0};
        final int[] lowerPlanNodes = {-1};
        final String[] lowerSnapshot = {""};
        final int[] firstConstructionTick = {-1};
        final int[] upperCrownTick = {-1};
        final int[] nearPlayerTick = {-1};

        c.runAtEveryTick(() -> {
            int tick = (int) c.getTick();
            if (player.getBlockPos().getY() == stairFeetY && player.getBlockPos().getX() >= stairMinX
                    && player.isOnGround()) {
                playerReachedLowerStep[0] = true;
                if (playerLowerStepTick[0] < 0) {
                    playerLowerStepTick[0] = tick;
                }
            }
            for (Map<String, Object> event : mob.getTraversalGoal().p43DrainGameTestEvents()) {
                if (!"FRONT_WALL".equals(String.valueOf(event.get("site")))) {
                    continue;
                }
                int objectiveY = objectiveY(event);
                String type = String.valueOf(event.get("type"));
                int expanded = event.get("expandedNodes") instanceof Number number
                        ? number.intValue() : Integer.MIN_VALUE;
                if ("RESULT".equals(type) && objectiveY == plateauFeetY && expanded >= 0 && firstCrownPlanTick[0] < 0) {
                    firstCrownPlanTick[0] = tick;
                    CrossedNomad.LOGGER.info("P43_CROWN_Y9_CERT tick={} nodes={} snapshot={}",
                            tick, expanded, event.get("snapshot"));
                }
                if (playerReachedLowerStep[0] && objectiveY == stairFeetY && "ADMITTED".equals(type)) {
                    lowerAdmitted[0]++;
                } else if (playerReachedLowerStep[0] && objectiveY == stairFeetY && "DENIED".equals(type)) {
                    lowerDenied[0]++;
                } else if (playerReachedLowerStep[0] && objectiveY == stairFeetY && "RESULT".equals(type)) {
                    lowerResults[0]++;
                    lowerPlanNodes[0] = expanded;
                    lowerSnapshot[0] = String.valueOf(event.get("snapshot"));
                    CrossedNomad.LOGGER.info("P43_CROWN_Y8_RESULT tick={} nodes={} snapshot={}",
                            tick, expanded, lowerSnapshot[0]);
                }
            }

            // The player starts moving only after the real AI has certified the
            // seven-high wall at y9. Every subsequent block is reached by SELF motion.
            if (firstCrownPlanTick[0] >= 0 && player.getBlockPos().getY() > stairFeetY
                    && player.getPos().x < stairTargetX) {
                movingPlayer[0] = true;
            }
            if (movingPlayer[0] && player.getBlockPos().getY() > stairFeetY
                    && player.getPos().x < stairTargetX) {
                player.move(MovementType.SELF, new Vec3d(.28D, -.08D, 0.0D));
            }
            if (player.getBlockPos().getY() == stairFeetY && player.getBlockPos().getX() >= stairMinX
                    && player.isOnGround()) {
                playerReachedLowerStep[0] = true;
                if (playerLowerStepTick[0] < 0) {
                    playerLowerStepTick[0] = tick;
                }
                movingPlayer[0] = false;
            }

            Vec3d mobPosition = mob.getPos();
            c.assertTrue(mob.isAlive() && mob.getTarget() == player
                            && mobPosition.distanceTo(previousMob[0]) <= 1.15D
                            && !c.getWorld().getBlockCollisions(mob, mob.getBoundingBox().contract(.015D)).iterator().hasNext(),
                    "unsafe mob motion or collision during the live crown transition");
            previousMob[0] = mobPosition;

            if (firstConstructionTick[0] < 0 && mob.getTraversalGoal().getConstructionStarts() > 0) {
                firstConstructionTick[0] = tick;
            }
            if (playerReachedLowerStep[0] && upperCrownTick[0] < 0 && mob.isOnGround()
                    && mob.getBlockPos().getY() >= plateauFeetY
                    && mob.getBlockPos().getX() <= crownMaxX) {
                upperCrownTick[0] = tick;
            }
            if (upperCrownTick[0] >= 0 && nearPlayerTick[0] < 0
                    && mob.getPos().distanceTo(player.getPos()) <= 1.6D) {
                nearPlayerTick[0] = tick;
            }

            if (lowerResults[0] > 0 && lowerPlanNodes[0] < 0) {
                CrossedNomad.LOGGER.error("P43_FRONT_WALL_CROWN_RED tick={} y9PlanTick={} playerStep={} admitted={} denied={} results={} constructionTick={} actor={} target={} goal={} snapshot={}",
                        tick, firstCrownPlanTick[0], playerReachedLowerStep[0], lowerAdmitted[0], lowerDenied[0],
                        lowerResults[0], firstConstructionTick[0], mob.getPos(), player.getPos(),
                        mob.getTraversalGoal().getDebugStateKey(), lowerSnapshot[0]);
                c.throwGameTestException("P43_FRONT_WALL_CROWN_RED: the live y8 target is admitted, but the actual y8 FRONT_WALL plan is empty while the solid wall crown is y8 and its first east stand is still blocked");
            }

            if (tick >= 200) {
                CrossedNomad.LOGGER.info("P43_CROWN_RESULT y9PlanTick={} playerLowerStep={} lowerStepTick={} admitted={} denied={} results={} nodes={} constructionTick={} upperTick={} nearTick={} actor={} target={} goal={}",
                        firstCrownPlanTick[0], playerReachedLowerStep[0], playerLowerStepTick[0], lowerAdmitted[0], lowerDenied[0],
                        lowerResults[0], lowerPlanNodes[0], firstConstructionTick[0], upperCrownTick[0],
                        nearPlayerTick[0], mob.getPos(), player.getPos(), mob.getTraversalGoal().getDebugStateKey());
                c.assertTrue(firstCrownPlanTick[0] >= 0 && playerReachedLowerStep[0]
                                && lowerAdmitted[0] > 0 && lowerDenied[0] == 0
                                && lowerResults[0] > 0 && lowerPlanNodes[0] >= 0
                                && firstConstructionTick[0] >= 0 && upperCrownTick[0] >= 0
                && nearPlayerTick[0] >= 0
                                && (firstConstructionTick[0] < 0 || firstConstructionTick[0] >= playerLowerStepTick[0]),
                        "FRONT_WALL must retain a budget-admitted, geometry-safe crown route to the actual supported stand after the player descends");
                c.complete();
            }
        });
    }

    private static int objectiveY(Map<String, Object> event) {
        String key = String.valueOf(event.get("key"));
        int block = key.indexOf("BlockPos{x=");
        int y = block < 0 ? -1 : key.indexOf(", y=", block);
        int z = y < 0 ? -1 : key.indexOf(", z=", y);
        if (y < 0 || z < 0) {
            return Integer.MIN_VALUE;
        }
        try {
            return Integer.parseInt(key.substring(y + 4, z).trim());
        } catch (NumberFormatException ignored) {
            return Integer.MIN_VALUE;
        }
    }

    private static void floor(TestContext c) {
        for (int x = 1; x <= 60; x++) {
            for (int z = -20; z <= 20; z++) {
                c.setBlockState(new BlockPos(x, 0, z), Blocks.BEDROCK);
                c.setBlockState(new BlockPos(x, 1, z), Blocks.STONE);
            }
        }
    }
}
