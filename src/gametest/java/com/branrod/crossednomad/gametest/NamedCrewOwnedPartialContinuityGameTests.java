package com.branrod.crossednomad.gametest;

import java.lang.reflect.Field;

import com.branrod.crossednomad.CrossedNomad;
import com.branrod.crossednomad.entity.NamedCrewCrossedEntity;
import com.branrod.crossednomad.entity.ai.CrossedTraversalGoal;
import com.branrod.crossednomad.registry.ModEntities;
import com.branrod.crossednomad.util.CrossedNavigationRequest;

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
 * An independently registered actual moving-target regression for the original
 * dark A2 t600 same-path reissue. A genuine incomplete, world-backed vanilla
 * route must not be continually "reinstalled" with a NEW navigation lease
 * when both the old and the freshly admitted route have identical topology.
 *
 * Every mob/player move is produced by vanilla physics. The wall is bedrock,
 * so construction is not a backdoor around the incomplete vanilla route.
 */
public final class NamedCrewOwnedPartialContinuityGameTests implements FabricGameTest {
    private static final String ARENA = "crossed_nomad_gametest:large_empty";

    @GameTest(templateName = ARENA, batchId = "named_owned_reissue_identical_live_partial_physical",
            tickLimit = 360, required = true)
    public void realMovingPlayerDoesNotReplaceOwnedIdenticalPartialRequest(TestContext c) {
        runPhysicalReissue(c, false);
    }

    @GameTest(templateName = ARENA, batchId = "named_owned_reissue_real_lateral_then_vertical_player",
            tickLimit = 360, required = true)
    public void realMovedThenJumpingPlayerDoesNotReplaceOwnedIdenticalPartialRequest(TestContext c) {
        runPhysicalReissue(c, true);
    }

    private static void runPhysicalReissue(TestContext c, boolean verticalJumpPhase) {
        for (int x = 1; x <= 30; x++) {
            for (int z = 2; z <= 13; z++) {
                c.setBlockState(new BlockPos(x, 0, z), Blocks.BEDROCK);
                c.setBlockState(new BlockPos(x, 1, z), Blocks.STONE);
            }
        }
        // The baseline pursuer physically walked toward the wall's unsupported
        // outside rim after tick 80. Guard the *real* arena boundary with
        // collision blocks instead of teleporting or forcibly grounding it.
        // The inner ground and moving player's corridor remain unchanged.
        for (int x = 1; x <= 30; x++) {
            for (int y = 2; y <= 5; y++) {
                c.setBlockState(new BlockPos(x, y, 1), Blocks.BEDROCK);
                c.setBlockState(new BlockPos(x, y, 14), Blocks.BEDROCK);
            }
        }
        for (int z = 1; z <= 14; z++) {
            for (int y = 2; y <= 5; y++) {
                c.setBlockState(new BlockPos(1, y, z), Blocks.BEDROCK);
                c.setBlockState(new BlockPos(30, y, z), Blocks.BEDROCK);
            }
        }
        // A truly unbreachable barrier prevents complete vanilla paths, while
        // leaving a long, collision-safe near-side approach for the pursuer.
        for (int x = 22; x <= 23; x++) {
            for (int z = 1; z <= 14; z++) {
                for (int y = 2; y <= 10; y++) {
                    c.setBlockState(new BlockPos(x, y, z), Blocks.BEDROCK);
                }
            }
        }

        PlayerEntity player = c.createMockPlayer(GameMode.SURVIVAL);
        player.refreshPositionAndAngles(c.getAbsolute(new Vec3d(27.5, 2.0, 7.5)), 0, 0);
        player.setOnGround(true); // Spawn initialization only, never again.
        player.setInvulnerable(true);

        NamedCrewCrossedEntity named = c.spawnEntity(ModEntities.NAMED_CREW_CROSSED,
                new BlockPos(3, 2, 7));
        GameTestEntityAccess.restoreDefaultGoals(named);
        GameTestEntityAccess.clearTargetGoals(named);
        named.refreshPositionAndAngles(c.getAbsolute(new Vec3d(3.5, 2.0, 7.5)), -90, 0);
        named.setOnGround(true); // Spawn initialization only.
        named.setPersistent();
        named.refreshBuildBlockBudget();
        named.setTarget(player);

        CrossedTraversalGoal goal = named.getTraversalGoal();
        CrossedNavigationRequest request = (CrossedNavigationRequest) named.getNavigation();
        final Path[] previousPath = { null };
        final long[] previousRevision = { request.crossedNomad$getRequestRevision() };
        final boolean[] previousOwned = { false };
        final Vec3d[] previousActor = { named.getPos() };
        final Vec3d[] previousPlayer = { player.getPos() };
        final double[] maxActorX = { c.getRelative(named.getPos()).x };
        final double[] playerTravel = { 0.0D };
        final int[] sameLivePathFrames = { 0 };
        final int[] duplicateRequestBumps = { 0 };
        final int[] equivalentTopologyRequestBumps = { 0 };
        final int[] partialOwnedFrames = { 0 };
        final int[] completedRouteFrames = { 0 };
        final int[] playerAirFrames = { 0 };
        final double[] highestPlayerY = { 2.0D };

        c.runAtEveryTick(() -> {
            long tick = c.getTick();
            if (tick > 255L) { return; }
            if (!named.isAlive() || named.isRemoved() || !player.isAlive()
                    || player.isRemoved() || named.getTarget() != player
                    || !named.isValidLiveTarget(player)) {
                c.throwGameTestException("INVALID_TARGET: real Named lost its exact Survival player");
                return;
            }

            // Physical player zigzags behind the solid wall, forcing repeated
            // newly admitted Goal probes without a synthetic teleport.
            double z = c.getRelative(player.getPos()).z;
            double dz = verticalJumpPhase && tick >= 104L ? 0.0D
                    : z >= 10.8D ? -0.09D : z <= 4.2D ? 0.09D
                    : (tick / 42L) % 2L == 0L ? 0.09D : -0.09D;
            if (verticalJumpPhase && tick >= 28L) {
                // GameTest mock players do not consume setJumping() as an input
                // and do not advance movement on their own. Use the real jump
                // impulse and vanilla gravity/drag, passing every displacement
                // through Entity.move so collision, landing and headroom remain
                // world-authoritative. Never teleport or force midair grounding.
                if (tick % 32L == 8L && player.isOnGround()) {
                    player.jump();
                }
                double vy = player.getVelocity().y;
                player.move(MovementType.SELF, new Vec3d(0.0D, vy, dz));
                double nextVy = player.isOnGround() ? -0.0784000015258789D
                        : (vy - 0.08D) * 0.98D;
                player.setVelocity(new Vec3d(0.0D, nextVy, 0.0D));
            } else {
                player.move(MovementType.SELF, new Vec3d(0.0D, -0.10D, dz));
            }
            double playerStep = player.getPos().distanceTo(previousPlayer[0]);
            double actorStep = named.getPos().distanceTo(previousActor[0]);
            double playerY = c.getRelative(player.getPos()).y;
            if (!player.isOnGround()) { playerAirFrames[0]++; }
            highestPlayerY[0] = Math.max(highestPlayerY[0], playerY);
            if (playerStep > (verticalJumpPhase ? 0.85D : 0.20D) || actorStep > 1.15D
                    || c.getRelative(named.getPos()).y < 1.80D
                    || (!verticalJumpPhase && !player.isOnGround())
                    || playerY < 1.95D || playerY > 3.75D) {
                c.throwGameTestException("INVALID_PHYSICS: moved or fell unphysically"
                        + " tick=" + tick + " playerStep=" + playerStep
                        + " actorStep=" + actorStep
                        + " actorLocal=" + c.getRelative(named.getPos())
                        + " actorGround=" + named.isOnGround()
                        + " playerGround=" + player.isOnGround()
                        + " playerY=" + playerY + " verticalPhase=" + verticalJumpPhase);
                return;
            }
            playerTravel[0] += Math.hypot(player.getX() - previousPlayer[0].x,
                    player.getZ() - previousPlayer[0].z);
            maxActorX[0] = Math.max(maxActorX[0], c.getRelative(named.getPos()).x);

            Path live = named.getNavigation().getCurrentPath();
            long revision = request.crossedNomad$getRequestRevision();
            boolean owned = live != null && !live.isFinished() && !live.reachesTarget()
                    && live.getLength() > 1 && goalPath(goal) == live
                    && goalOwnedRequest(goal) == revision;
            if (owned) {
                partialOwnedFrames[0]++;
            }
            if (live != null && live.reachesTarget()) {
                completedRouteFrames[0]++;
            }
            if (owned && previousOwned[0] && live == previousPath[0]) {
                sameLivePathFrames[0]++;
                if (revision != previousRevision[0]) {
                    duplicateRequestBumps[0]++;
                    CrossedNomad.LOGGER.info(
                            "OWNER_REISSUE_PHYSICAL_RED_WITNESS tick={} requestOld={} requestNew={}"
                                    + " current={} end={} actor={} target={}",
                            tick, previousRevision[0], revision, live.getCurrentNodeIndex(),
                            live.getEnd().getBlockPos(), named.getBlockPos(), player.getBlockPos());
                }
            }
            // Distinct Java Path instances can describe an identical set of
            // actual path nodes. Detect that genuine topology-equivalent
            // re-command separately; object identity alone is too narrow.
            if (owned && previousOwned[0] && revision != previousRevision[0]
                    && samePhysicalPathNodes(previousPath[0], live)) {
                equivalentTopologyRequestBumps[0]++;
                CrossedNomad.LOGGER.info(
                        "OWNER_REISSUE_TOPOLOGY_RED_WITNESS tick={} oldRevision={}"
                                + " newRevision={} sameObject={} pathLength={}"
                                + " nodeIndex={} player={} actor={}",
                        tick, previousRevision[0], revision, live == previousPath[0],
                        live.getLength(), live.getCurrentNodeIndex(),
                        player.getBlockPos(), named.getBlockPos());
            }
            if (tick % 20L == 0L) {
                CrossedNomad.LOGGER.info(
                        "OWNER_REISSUE_PHYSICAL_TRACE tick={} owned={} partial={} stable={}"
                                + " duplicate={} topologyBumps={} revision={} live={} index={} length={} reaches={}"
                                + " playerTravel={} actorX={} actorGround={} playerGround={}"
                                + " playerY={} airFrames={} verticalPhase={}",
                        tick, owned, partialOwnedFrames[0], sameLivePathFrames[0],
                        duplicateRequestBumps[0], equivalentTopologyRequestBumps[0], revision, live != null,
                        live == null ? -1 : live.getCurrentNodeIndex(),
                        live == null ? -1 : live.getLength(),
                        live != null && live.reachesTarget(),
                        playerTravel[0], c.getRelative(named.getPos()).x,
                        named.isOnGround(), player.isOnGround(), playerY,
                        playerAirFrames[0], verticalJumpPhase);
            }
            previousPath[0] = live;
            previousRevision[0] = revision;
            previousOwned[0] = owned;
            previousActor[0] = named.getPos();
            previousPlayer[0] = player.getPos();

            if (tick == 240L) {
                if (verticalJumpPhase && (playerAirFrames[0] < 5 || highestPlayerY[0] < 2.5D)) {
                    c.throwGameTestException("INVALID_JUMP_FIXTURE: real player never"
                            + " achieved physical ascent airFrames=" + playerAirFrames[0]
                            + " maxY=" + highestPlayerY[0]);
                    return;
                }
                if (partialOwnedFrames[0] < 10 || sameLivePathFrames[0] < 4
                        || playerTravel[0] < 8.0D || maxActorX[0] < 13.0D
                        || completedRouteFrames[0] > 0
                        || goal.getConstructionStarts() > 0 || goal.getBreachStarts() > 0) {
                    c.throwGameTestException("INVALID_REPRO: moving player or exact"
                            + " owned incomplete world path not exercised"
                            + " partial=" + partialOwnedFrames[0] + " same=" + sameLivePathFrames[0]
                            + " playerTravel=" + playerTravel[0] + " maxX=" + maxActorX[0]
                            + " complete=" + completedRouteFrames[0]
                            + " construction=" + goal.getConstructionStarts()
                            + " breach=" + goal.getBreachStarts());
                    return;
                }
                if (duplicateRequestBumps[0] > 0 || equivalentTopologyRequestBumps[0] > 0) {
                    c.throwGameTestException("RED_FIRST_WRONG_OWNER: physical vanilla"
                            + " route was reissued with unchanged live node topology"
                            + " sameObject=" + duplicateRequestBumps[0]
                            + " sameTopology=" + equivalentTopologyRequestBumps[0]
                            + " over " + sameLivePathFrames[0] + " owned identical-path frames");
                    return;
                }
                CrossedNomad.LOGGER.info(
                        "OWNER_REISSUE_PHYSICAL_RESULT pass=true ownerDuplicateBumps=0"
                                + " equivalentTopologyBumps=0"
                                + " stablePathFrames={} ownedPartialFrames={} playerTravel={}"
                                + " namedMaxX={} verticalPhase={} airFrames={} maxPlayerY={}",
                        sameLivePathFrames[0], partialOwnedFrames[0],
                        playerTravel[0], maxActorX[0], verticalJumpPhase,
                        playerAirFrames[0], highestPlayerY[0]);
                named.discard();
                player.discard();
                c.complete();
            }
        });
    }

    private static Path goalPath(CrossedTraversalGoal goal) {
        return (Path) field(goal, "ownedPath");
    }

    /**
     * Positive physical ascent discriminator. The a2 run demonstrated that
     * the unbreakable wall is climbable using legitimate construction.
     * This is not the W9 persistent-frontier RED fixture.
     */
    @GameTest(templateName = ARENA, batchId = "p43_distant_lower_frontier_physical",
            tickLimit = 420, required = true)
    public void distantElevatedRunnerRetiresRepeatedLowerFrontierWithoutIllegalMutation(TestContext c) {
        for (int x = 1; x <= 30; x++) {
            for (int z = 2; z <= 13; z++) {
                c.setBlockState(new BlockPos(x, 0, z), Blocks.BEDROCK);
                c.setBlockState(new BlockPos(x, 1, z), Blocks.BEDROCK);
                if (x >= 15) {
                    for (int y = 2; y <= 8; y++) {
                        c.setBlockState(new BlockPos(x, y, z), Blocks.BEDROCK);
                    }
                }
            }
        }
        for (int x = 1; x <= 30; x++) {
            for (int y = 2; y <= 10; y++) {
                c.setBlockState(new BlockPos(x, y, 1), Blocks.BEDROCK);
                c.setBlockState(new BlockPos(x, y, 14), Blocks.BEDROCK);
            }
        }
        for (int z = 2; z <= 13; z++) {
            for (int y = 2; y <= 10; y++) {
                c.setBlockState(new BlockPos(1, y, z), Blocks.BEDROCK);
                c.setBlockState(new BlockPos(30, y, z), Blocks.BEDROCK);
            }
        }
        PlayerEntity player = c.createMockPlayer(GameMode.SURVIVAL);
        player.refreshPositionAndAngles(c.getAbsolute(new Vec3d(27.5, 9.0, 7.5)), 0, 0);
        player.setOnGround(true);
        player.setInvulnerable(true);
        NamedCrewCrossedEntity named = c.spawnEntity(ModEntities.NAMED_CREW_CROSSED,
                new BlockPos(11, 2, 7));
        GameTestEntityAccess.restoreDefaultGoals(named);
        GameTestEntityAccess.clearTargetGoals(named);
        named.setPersistent();
        named.refreshBuildBlockBudget();
        named.setTarget(player);
        CrossedTraversalGoal goal = named.getTraversalGoal();
        final long[] lastFresh = {-1};
        final int[] usable = {0}, failed = {0}, nearFrontier = {0}, owned = {0};
        final double[] travel = {0};
        final int[] upperSupported = {0}, upperNearSix = {0};
        final long[] firstUpper = {-1}, firstIntercept = {-1};
        final double[] maxStep = {0};
        final Vec3d[] previousActor = {named.getPos()};
        final Vec3d[] previous = {player.getPos()};
        c.runAtEveryTick(() -> {
            long tick = c.getTick();
            if (tick > 320) return;
            double z = c.getRelative(player.getPos()).z;
            double dz = z >= 10.5 ? -0.09 : z <= 4.5 ? 0.09 :
                    (tick / 50) % 2 == 0 ? 0.09 : -0.09;
            player.move(MovementType.SELF, new Vec3d(0, -0.1, dz));
            travel[0] += player.getPos().distanceTo(previous[0]);
            previous[0] = player.getPos();
            if (!player.isOnGround() || !named.isAlive() || named.getTarget() != player) {
                c.throwGameTestException("INVALID_P43_FRONTIER_PHYSICS tick=" + tick);
                return;
            }
            Path live = named.getNavigation().getCurrentPath();
            if (live != null && live.getEnd() != null && !live.reachesTarget()
                    && goalPath(goal) == live) owned[0]++;
            Vec3d a = c.getRelative(named.getPos());
            maxStep[0] = Math.max(maxStep[0], named.getPos().distanceTo(previousActor[0]));
            previousActor[0] = named.getPos();
            if (a.y >= 8.95 && named.isOnGround()
                    && c.getWorld().getBlockState(named.getBlockPos().down()).isOf(Blocks.BEDROCK)) {
                upperSupported[0]++;
                if (firstUpper[0] < 0) firstUpper[0] = tick;
                if (named.squaredDistanceTo(player) <= 36) upperNearSix[0]++;
                if (named.squaredDistanceTo(player) <= 6.25 && firstIntercept[0] < 0) firstIntercept[0] = tick;
            }
            if (a.x >= 11 && a.x <= 15 && a.y < 3 && named.isOnGround()) nearFrontier[0]++;
            long fresh = (long) field(goal, "lastFreshProbeAt");
            if (fresh != lastFresh[0]) {
                lastFresh[0] = fresh;
                String probe = String.valueOf(field(goal, "lastProbe"));
                if ("USABLE".equals(probe)) usable[0]++;
                if ("FAILED".equals(probe)) failed[0]++;
                CrossedNomad.LOGGER.info("P43_FRONTIER_PHYSICAL tick={} fresh={} probe={} actor={} runner={} owned={} end={} pending={}",
                        tick, fresh, probe, a, c.getRelative(player.getPos()),
                        goalPath(goal) == live && live != null,
                        live == null || live.getEnd() == null ? null : live.getEnd().getBlockPos(),
                        field(goal, "pendingAction"));
            }
            if (tick == 320) {
                c.assertTrue(travel[0] >= 15 && nearFrontier[0] >= 10,
                        "fixture must expose real moving elevated runner and grounded lower approach");
                c.assertTrue(owned[0] > 0 && usable[0] > 0,
                        "must exercise real owned partials; usable="
                                + usable[0] + " failed=" + failed[0] + " owned=" + owned[0]);
                c.assertTrue(upperSupported[0] >= 20 && upperNearSix[0] >= 10 && firstIntercept[0] >= 0,
                        "must achieve sustained supported upper pursuit and proximity interception; upper="
                                + upperSupported[0] + " near6=" + upperNearSix[0] + " intercept=" + firstIntercept[0]);
                c.assertTrue(maxStep[0] <= 1.2,
                        "actor trajectory must remain physically continuous: " + maxStep[0]);
                c.assertTrue(goal.getBreachStarts() == 0,
                        "frontier evidence cannot authorize breaching bedrock");
                CrossedNomad.LOGGER.info("P43_FRONTIER_ASCENT_RESULT usable={} failed={} owned={} lowerGround={} travel={} upperSupported={} upperNear6={} firstUpper={} firstIntercept={} maxStep={}",
                        usable[0], failed[0], owned[0], nearFrontier[0], travel[0], upperSupported[0],
                        upperNearSix[0], firstUpper[0], firstIntercept[0], maxStep[0]);
                named.discard();
                player.discard();
                c.complete();
            }
        });
    }

    private static boolean samePhysicalPathNodes(Path previous, Path current) {
        if (previous == null || current == null || previous.getEnd() == null
                || current.getEnd() == null || previous.getLength() != current.getLength()
                || !previous.getEnd().getBlockPos().equals(current.getEnd().getBlockPos())) {
            return false;
        }
        for (int i = 0; i < previous.getLength(); i++) {
            if (previous.getNode(i).x != current.getNode(i).x
                    || previous.getNode(i).y != current.getNode(i).y
                    || previous.getNode(i).z != current.getNode(i).z) {
                return false;
            }
        }
        return true;
    }

    private static long goalOwnedRequest(CrossedTraversalGoal goal) {
        return (long) field(goal, "ownedRequest");
    }

    private static Object field(Object owner, String name) {
        try {
            Field field = owner.getClass().getDeclaredField(name);
            field.setAccessible(true);
            return field.get(owner);
        } catch (ReflectiveOperationException ex) {
            throw new AssertionError("Real Goal ownership introspection unavailable: " + name, ex);
        }
    }
}
