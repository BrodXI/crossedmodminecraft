package com.branrod.crossednomad.gametest;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

import com.branrod.crossednomad.CrossedNomad;
import com.branrod.crossednomad.entity.NamedCrewCrossedEntity;
import com.branrod.crossednomad.entity.ai.CrossedTraversalGoal;
import com.branrod.crossednomad.entity.ai.TraversalObjective;
import com.branrod.crossednomad.registry.ModEntities;
import com.branrod.crossednomad.util.CrossedNavigationRequest;

import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.Blocks;
import net.minecraft.entity.MovementType;
import net.minecraft.entity.ai.pathing.Path;
import net.minecraft.entity.ai.pathing.PathNode;
import net.minecraft.entity.ai.pathing.PathNodeType;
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

    /**
     * A physically enclosed pursuer receives only real vanilla observations of
     * a same-height runner. Ordinary cell crossings must not restart the ten
     * tick clock; a real reversal, identity swap and changed local obstruction
     * are independent reasons to reconsider immediately.
     */
    @GameTest(templateName = ARENA, batchId = "named_blocked_live_runner_probe_cadence",
            tickLimit = 120, required = true)
    public void blockedNamedKeepsProbeCadenceUntilRealPursuitChange(TestContext c) {
        NamedCrewBuiltStepHeightRetentionGameTests.prepareArena(c);
        BlockPos actorStand = new BlockPos(8, 2, 7);
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if (dx == 0 && dz == 0) { continue; }
                for (int y = 2; y <= 5; y++) {
                    c.setBlockState(new BlockPos(8 + dx, y, 7 + dz), Blocks.BEDROCK);
                }
            }
        }
        c.setBlockState(actorStand.up(2), Blocks.BEDROCK);
        PlayerEntity runner = c.createMockPlayer(GameMode.SURVIVAL);
        runner.refreshPositionAndAngles(c.getAbsolute(new Vec3d(14.5, 2, 3.5)), 0, 0);
        runner.setOnGround(true);
        runner.setInvulnerable(true);
        NamedCrewCrossedEntity named = c.spawnEntity(ModEntities.NAMED_CREW_CROSSED, actorStand);
        GameTestEntityAccess.restoreDefaultGoals(named);
        GameTestEntityAccess.clearTargetGoals(named);
        named.refreshPositionAndAngles(c.getAbsolute(new Vec3d(8.5, 2, 7.5)), -90, 0);
        named.setOnGround(true);
        named.setPersistent();
        named.refreshBuildBlockBudget();
        named.setTarget(runner);
        CrossedTraversalGoal goal = named.getTraversalGoal();
        NavigationProbeCounter counter = (NavigationProbeCounter) named.getNavigation();
        Vec3d forward = c.getAbsolute(new Vec3d(0, 0, 0.30D))
                .subtract(c.getAbsolute(Vec3d.ZERO));
        long initialGoalCount = goal.getFreshProbeCount();
        int initialNativeCount = counter.crossedNomad$getPathSearchCount();
        long[] lastCount = {initialGoalCount};
        int[] lastNative = {initialNativeCount};
        long[] lastProbeTick = {-1L}, phaseAt = {-1L};
        int[] phase = {0}, gaps = {0}, minimumGap = {Integer.MAX_VALUE}, crossings = {0};
        BlockPos[] previousRunner = {runner.getBlockPos()};
        Vec3d start = named.getPos();
        double[] travel = {0};
        PlayerEntity[] target = {runner};
        c.runAtEveryTick(() -> {
            long tick = c.getTick();
            PlayerEntity player = target[0];
            c.assertTrue(named.isAlive() && !named.isRemoved() && player.isAlive()
                            && named.getTarget() == player && named.isValidLiveTarget(player),
                    "original physical actor and current live Survival target are required");
            c.assertTrue(player.isOnGround() && Math.abs(player.getY() - start.y) < 0.10D,
                    "runner must stay on the same physical height");
            if (phase[0] < 3) {
                c.assertTrue(named.getBlockPos().equals(c.getAbsolutePos(actorStand))
                                && named.getPos().distanceTo(start) < 0.45D,
                        "unbreachable enclosure must actually keep the Named stationary: tick="
                                + tick + " actor=" + named.getPos() + " start=" + start
                                + " grounded=" + named.isOnGround());
                c.assertTrue(NamedCrewBuiltStepHeightRetentionGameTests.field(goal, "pendingAction") == null,
                        "routine cadence case must not contain an exact pending action");
            }
            long count = goal.getFreshProbeCount();
            int nativeCount = counter.crossedNomad$getPathSearchCount();
            boolean probed = count > lastCount[0];
            if (probed) {
                c.assertTrue(count == lastCount[0] + 1 && nativeCount > lastNative[0],
                        "each counted Goal observation must include a real vanilla path attempt");
                if (phase[0] == 0 && lastProbeTick[0] >= 0L && tick > 4L) {
                    int gap = (int) (tick - lastProbeTick[0]);
                    gaps[0]++;
                    minimumGap[0] = Math.min(minimumGap[0], gap);
                }
                lastProbeTick[0] = tick;
            }
            lastCount[0] = count;
            lastNative[0] = nativeCount;

            if (phase[0] == 0) {
                // Move continuously for at least six real cell transitions,
                // then schedule a reversal just AFTER an admitted observation.
                if (tick >= 24L && probed) {
                    c.assertTrue(crossings[0] >= 6 && travel[0] >= 6.5D && gaps[0] >= 2,
                            "fixture must actually exercise repeated routine target drift and fresh probes");
                    c.assertTrue(minimumGap[0] >= 10,
                            "routine same-height target cell drift restarted the scheduled ten-tick probe: min="
                                    + minimumGap[0] + " gaps=" + gaps[0] + " crossings=" + crossings[0]);
                    CrossedNomad.LOGGER.info("BLOCKED_TARGET_CADENCE_ROUTINE tick={} goalSearches={} nativeAttempts={} minGap={} crossings={} travel={}",
                            tick, count - initialGoalCount, nativeCount - initialNativeCount,
                            minimumGap[0], crossings[0], travel[0]);
                    phase[0] = 1;
                    phaseAt[0] = tick;
                    player.move(MovementType.SELF, forward.multiply(-1).add(0, -0.08D, 0));
                    return;
                }
                c.assertTrue(tick < 36L, "routine runner failed to obtain scheduled probes");
                Vec3d previous = player.getPos();
                player.move(MovementType.SELF, forward.add(0, -0.08D, 0));
                travel[0] += player.getPos().distanceTo(previous);
                if (!player.getBlockPos().equals(previousRunner[0])) {
                    crossings[0]++;
                    previousRunner[0] = player.getBlockPos();
                }
                return;
            }
            if (phase[0] == 1) {
                if (!probed) {
                    c.assertTrue(tick - phaseAt[0] <= 2L, "real reversal did not promptly re-probe");
                    player.move(MovementType.SELF, forward.multiply(-1).add(0, -0.08D, 0));
                    return;
                }
                c.assertTrue(tick - phaseAt[0] <= 2L,
                        "real reversal must not inherit the old scheduled probe deadline");
                PlayerEntity replacement = c.createMockPlayer(GameMode.SURVIVAL);
                replacement.refreshPositionAndAngles(player.getPos(), 0, 0);
                replacement.setOnGround(true);
                replacement.setInvulnerable(true);
                c.assertTrue(replacement != player && !replacement.getUuid().equals(player.getUuid()),
                        "replacement must be a genuinely different target");
                named.setTarget(replacement);
                target[0] = replacement;
                phase[0] = 2;
                phaseAt[0] = tick;
                return;
            }
            if (phase[0] == 2) {
                if (!probed) {
                    c.assertTrue(tick - phaseAt[0] <= 2L, "new target inherited the old deadline");
                    return;
                }
                c.assertTrue(tick - phaseAt[0] <= 2L && goal.getObjective().target() == player,
                        "new target identity requires a real fresh observation");
                // Open the actual near-side obstruction immediately after a
                // fresh observation, without moving the target or actor.
                c.setBlockState(actorStand.east(), Blocks.AIR);
                c.setBlockState(actorStand.east().up(), Blocks.AIR);
                c.setBlockState(actorStand.east().up(2), Blocks.AIR);
                phase[0] = 3;
                phaseAt[0] = tick;
                return;
            }
            if (phase[0] == 3) {
                if (!probed) {
                    c.assertTrue(tick - phaseAt[0] <= 2L,
                            "changed local geometry inherited the old deadline");
                    return;
                }
                c.assertTrue(tick - phaseAt[0] <= 2L, "opened obstruction must trigger prompt fresh probe");
                phase[0] = 4;
                phaseAt[0] = tick;
            }
            if (phase[0] == 4) {
                if (named.getPos().distanceTo(start) >= 0.60D) {
                    c.assertTrue(named.isOnGround(), "reacquired route must move on real support");
                    CrossedNomad.LOGGER.info("BLOCKED_TARGET_CADENCE_OK minGap={} routineGaps={} crossings={} travel={} goalSearches={} nativeAttempts={} reversal=true identity=true localOpening=true",
                            minimumGap[0], gaps[0], crossings[0], travel[0],
                            count - initialGoalCount, nativeCount - initialNativeCount);
                    named.discard();
                    c.complete();
                    return;
                }
                c.assertTrue(tick - phaseAt[0] < 35L, "real opened route did not move the actor");
            }
        });
    }

    /**
     * Reproduce the profiled short-gap searches while the original actor is
     * already making physical progress on a certified lower native suffix.
     * No synthetic paths, mutation, navigation lease, or scheduler admission.
     */
    @GameTest(templateName = ARENA, batchId = "named_progressing_lower_partial_probe_cadence",
            tickLimit = 120, required = true)
    public void progressingOwnedLowerPartialDoesNotRestartProbeClock(TestContext c) {
        NamedCrewBuiltStepHeightRetentionGameTests.prepareArena(c);
        for (int x = 22; x <= 29; x++) for (int z = 2; z <= 13; z++) {
            for (int y = 2; y <= 8; y++) c.setBlockState(new BlockPos(x,y,z), Blocks.BEDROCK);
        }
        for (int x = 1; x <= 30; x++) for (int y = 2; y <= 10; y++) {
            c.setBlockState(new BlockPos(x,y,1), Blocks.BEDROCK);
            c.setBlockState(new BlockPos(x,y,14), Blocks.BEDROCK);
        }
        for (int z = 2; z <= 13; z++) for (int y = 2; y <= 10; y++) {
            c.setBlockState(new BlockPos(1,y,z), Blocks.BEDROCK);
            c.setBlockState(new BlockPos(30,y,z), Blocks.BEDROCK);
        }
        PlayerEntity runner = c.createMockPlayer(GameMode.SURVIVAL);
        runner.refreshPositionAndAngles(c.getAbsolute(new Vec3d(27.5,9,3.5)),0,0);
        runner.setOnGround(true);
        runner.setInvulnerable(true);
        NamedCrewCrossedEntity named = c.spawnEntity(ModEntities.NAMED_CREW_CROSSED,new BlockPos(3,2,7));
        GameTestEntityAccess.restoreDefaultGoals(named);
        GameTestEntityAccess.clearTargetGoals(named);
        named.setPersistent();
        named.refreshBuildBlockBudget();
        named.setTarget(runner);
        CrossedTraversalGoal goal=named.getTraversalGoal();
        CrossedNavigationRequest request=(CrossedNavigationRequest)named.getNavigation();
        NavigationProbeCounter nativeCounter=(NavigationProbeCounter)named.getNavigation();
        Vec3d forward=c.getAbsolute(new Vec3d(0,0,0.30D)).subtract(c.getAbsolute(Vec3d.ZERO));
        Vec3d start=named.getPos();
        Vec3d[] previousActor={start};
        Vec3d[] previousRunner={runner.getPos()};
        BlockPos[] lastTargetCell={runner.getBlockPos()};
        long[] previousCount={goal.getFreshProbeCount()}, lastProbe={-1};
        int[] previousNative={nativeCounter.crossedNomad$getPathSearchCount()};
        int[] ownedFrames={0}, gaps={0}, minGap={Integer.MAX_VALUE}, crossings={0};
        double[] travel={0};
        boolean[] priorOwned={false};
        c.runAtEveryTick(() -> {
            long tick=c.getTick();
            c.assertTrue(named.isAlive() && runner.isAlive() && named.getTarget()==runner
                    && runner.isOnGround() && named.getPos().distanceTo(previousActor[0])<=1.15
                    && !c.getWorld().getBlockCollisions(named,named.getBoundingBox().contract(0.015)).iterator().hasNext(),
                    "INVALID_LOWER_CADENCE_PHYSICS tick="+tick);
            Path live=named.getNavigation().getCurrentPath();
            boolean owned=live!=null && !live.isFinished() && !live.reachesTarget()
                    && live.getEnd()!=null && goalPath(goal)==live
                    && goalOwnedRequest(goal)==request.crossedNomad$getRequestRevision()
                    && (boolean)invokeGoal(goal,"isSafe",new Class<?>[]{Path.class},live)
                    && (int)invokeGoal(goal,"highestRemainingPathNodeY",new Class<?>[]{Path.class},live)<runner.getBlockPos().getY();
            if(owned) ownedFrames[0]++;
            long count=goal.getFreshProbeCount();
            int actual=nativeCounter.crossedNomad$getPathSearchCount();
            if(count>previousCount[0]){
                c.assertTrue(actual>previousNative[0],"fresh Goal probe must correspond to actual vanilla attempt");
                if(priorOwned[0] && owned && lastProbe[0]>=0 && tick>=5){
                    gaps[0]++;
                    minGap[0]=Math.min(minGap[0],(int)(tick-lastProbe[0]));
                }
                lastProbe[0]=tick;
            }
            previousCount[0]=count;
            previousNative[0]=actual;
            priorOwned[0]=owned;
            previousActor[0]=named.getPos();
            if(tick==26){
                c.assertTrue(ownedFrames[0]>=12 && gaps[0]>=2 && crossings[0]>=6
                        && travel[0]>=6.5 && named.getPos().distanceTo(start)>=3.0
                        && goal.getConstructionStarts()==0 && goal.getBreachStarts()==0,
                        "INVALID_LOWER_CADENCE_WITNESS owned="+ownedFrames[0]+" gaps="+gaps[0]+" crossings="+crossings[0]
                            +" travel="+travel[0]+" actorTravel="+named.getPos().distanceTo(start));
                c.assertTrue(minGap[0]>=10,"LOWER_PARTIAL_CADENCE_RED minGap="+minGap[0]+" gaps="+gaps[0]
                        +" owned="+ownedFrames[0]+" crossings="+crossings[0]+" actual="+actual);
                CrossedNomad.LOGGER.info("LOWER_PARTIAL_CADENCE_PASS minGap={} gaps={} owned={} crossings={} actual={}",
                        minGap[0],gaps[0],ownedFrames[0],crossings[0],actual);
                named.discard();
                runner.discard();
                c.complete();
                return;
            }
            runner.move(MovementType.SELF,forward.add(0,-0.08D,0));
            travel[0]+=runner.getPos().distanceTo(previousRunner[0]);
            previousRunner[0]=runner.getPos();
            if(!runner.getBlockPos().equals(lastTargetCell[0])){
                crossings[0]++;
                lastTargetCell[0]=runner.getBlockPos();
            }
        });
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
        runDistantElevatedRunner(c, false);
    }

    @GameTest(templateName = ARENA, batchId = "p43_distant_constructed_step_landing_physical",
            tickLimit = 140, required = true)
    public void distantBuiltStepMustLandOnOriginalSupport(TestContext c) {
        runDistantElevatedRunner(c, true);
    }

    private void runDistantElevatedRunner(TestContext c, boolean focusedStep) {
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
        final BlockPos[] firstStep = {null};
        final long[] firstStepPlacedAt = {-1}, firstStepLandedAt = {-1};
        final double[] firstStepMinY = {Double.POSITIVE_INFINITY};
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
            if (focusedStep) {
                BlockPos built = (BlockPos) field(goal, "constructionContinuationStand");
                BlockPos source = (BlockPos) field(goal, "constructionContinuationSource");
                if (firstStep[0] == null && built != null && source != null
                        && built.getY() == source.getY() + 1
                        && c.getWorld().getBlockState(built.down()).isOf(Blocks.COBBLESTONE)) {
                    firstStep[0] = built.toImmutable();
                    firstStepPlacedAt[0] = tick;
                }
                if (firstStep[0] != null) {
                    firstStepMinY[0] = Math.min(firstStepMinY[0], named.getY());
                    if (named.isOnGround() && named.getBlockPos().equals(firstStep[0])
                            && Math.abs(named.getY() - firstStep[0].getY()) < 0.05
                            && c.getWorld().getBlockState(firstStep[0].down()).isOf(Blocks.COBBLESTONE)
                            && named.getPos().squaredDistanceTo(Vec3d.ofBottomCenter(firstStep[0])) <= 0.35 * 0.35
                            && firstStepLandedAt[0] < 0) firstStepLandedAt[0] = tick;
                    CrossedNomad.LOGGER.info("P43_DISTANT_STEP_LANDING tick={} actor={} velocity={} yaw={} ground={} first={} source={} path={} index={} rev={} owned={} replay={} pending={}",
                            tick, a, named.getVelocity(), named.getYaw(), named.isOnGround(), firstStep[0], source,
                            live == null || live.getEnd() == null ? null : live.getEnd().getBlockPos(),
                            live == null ? -1 : live.getCurrentNodeIndex(),
                            ((CrossedNavigationRequest) named.getNavigation()).crossedNomad$getRequestRevision(),
                            goalPath(goal) == live && live != null, field(goal, "activeCompletedStepReplay"),
                            field(goal, "pendingAction"));
                }
                if (tick == 110) {
                    c.assertTrue(firstStepPlacedAt[0] >= 0, "must place the original real uphill step");
                    c.assertTrue(firstStepLandedAt[0] >= firstStepPlacedAt[0]
                                    && firstStepLandedAt[0] - firstStepPlacedAt[0] <= 30,
                            "must land centered on the exact first built support, placed=" + firstStepPlacedAt[0]
                                    + " landing=" + firstStepLandedAt[0]);
                    c.assertTrue(firstStepMinY[0] >= firstStep[0].getY() - 1.05,
                            "must not lose original elevated support after built-step transfer: minY=" + firstStepMinY[0]);
                    c.assertTrue(maxStep[0] <= 1.2 && goal.getBreachStarts() == 0,
                            "physical continuity and bedrock protection must hold");
                    named.discard(); player.discard(); c.complete(); return;
                }
            }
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

    /**
     * Controlled Goal-level discriminator using the a3 lower-floor/elevated-player
     * geometry. The candidate suffix is an explicit world-backed Path, not a
     * fabricated scheduler grant. Isolate the Goal decision from automatic
     * navigation, while real entities/physics and world time drive the same
     * production safety, eligibility and physical-observation methods.
     * The existing a3 test above remains the independent full autonomous chase.
     */
    @GameTest(templateName = ARENA, batchId = "p43_long_suffix_near_terminal_physical",
            tickLimit = 180, required = true)
    public void certifiedLongLowerSuffixRequiresRealTerminalStagnation(TestContext c) {
        runLongSuffixGoalFixture(c, true);
    }

    @GameTest(templateName = ARENA, batchId = "p43_long_suffix_preserves_routes_physical",
            tickLimit = 180, required = true)
    public void longSuffixLengthAloneCannotRetireSafeRoutes(TestContext c) {
        runLongSuffixGoalFixture(c, false);
    }

    private static void runLongSuffixGoalFixture(TestContext c, boolean nearStagnant) {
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
        // A real, two-block rise beyond the first twelve nodes; it is not
        // allowed to disappear from the suffix height measurement.
        c.setBlockState(new BlockPos(5, 2, 11), Blocks.STONE);
        c.setBlockState(new BlockPos(5, 2, 12), Blocks.STONE);
        c.setBlockState(new BlockPos(5, 3, 12), Blocks.STONE);
        c.setBlockState(new BlockPos(6, 2, 12), Blocks.STONE);
        PlayerEntity player = c.createMockPlayer(GameMode.SURVIVAL);
        player.refreshPositionAndAngles(c.getAbsolute(new Vec3d(27.5, 9.0, 7.5)), 0, 0);
        player.setOnGround(true);
        player.setInvulnerable(true);
        NamedCrewCrossedEntity named = c.spawnEntity(ModEntities.NAMED_CREW_CROSSED,
                new BlockPos(11, 2, 7));
        GameTestEntityAccess.restoreDefaultGoals(named);
        GameTestEntityAccess.clearTargetGoals(named);
        named.refreshPositionAndAngles(c.getAbsolute(new Vec3d(11.5, 2, 7.5)), 0, 0);
        named.setOnGround(true);
        named.setPersistent();
        named.refreshBuildBlockBudget();
        named.setTarget(player);
        CrossedTraversalGoal goal = named.getTraversalGoal();
        // Do not install a synthetic path, mutate its index or teleport the
        // actor. Exercise the real Goal gate with controlled candidate inputs.
        for (var configured : GameTestEntityAccess.configuredGoals(named)) {
            GameTestEntityAccess.removeGoal(named, configured);
        }
        TraversalObjective objective = new TraversalObjective(TraversalObjective.Kind.PURSUIT,
                player.getUuid(), c.getWorld().getRegistryKey(), player.getBlockPos(), player,
                1.0D, 1.0D, true);
        setGoalField(goal, "objective", objective);
        final Vec3d actorStart = named.getPos();
        final Vec3d[] previousRunner = {player.getPos()};
        final double[] runnerTravel = {0.0D};
        final long[] first = {-1};
        final int[] observations = {0};
        c.runAtEveryTick(() -> {
            long tick = c.getTick();
            if (tick < 5 || tick > 105) return;
            player.move(MovementType.SELF, new Vec3d(0, -0.1, tick < 55 ? 0.06 : -0.06));
            runnerTravel[0] += player.getPos().distanceTo(previousRunner[0]);
            previousRunner[0] = player.getPos();
            c.assertTrue(named.isAlive() && named.isOnGround() && player.isOnGround()
                            && named.getTarget() == player,
                    "INVALID_P43_LONG_SUFFIX: real grounded actor/player and target required");
            long now = c.getWorld().getTime();
            invokeGoal(goal, "observeProgress", new Class<?>[]{long.class, Path.class}, now, null);
            if (tick == 5 || tick == 35 || tick == 65 || tick == 95) {
                Path path = longLowerCandidate(c, player, nearStagnant, false, false);
                c.assertTrue(path.getLength() > 12 && (boolean) invokeGoal(goal, "isSafe",
                                new Class<?>[]{Path.class}, path),
                        "INVALID_P43_LONG_SUFFIX: candidate must be a fully world-safe long suffix");
                int maxY = (int) invokeGoal(goal, "highestRemainingPathNodeY",
                        new Class<?>[]{Path.class}, path);
                c.assertTrue(maxY == c.getAbsolutePos(new BlockPos(11, 2, 7)).getY(),
                        "actual complete lower suffix maximum required, not a length sentinel: " + maxY);
                boolean exhausted = (boolean) invokeGoal(goal, "observeExhaustedFrontier",
                        new Class<?>[]{Path.class, TraversalObjective.class, boolean.class, boolean.class, long.class},
                        path, objective, false, false, now);
                if (first[0] < 0) first[0] = now;
                observations[0]++;
                c.assertTrue(exhausted == (nearStagnant && tick == 95),
                        "P43_LONG_SUFFIX_RED: incorrect frontier decision tick=" + tick
                                + " observations=" + observations[0] + " exhausted=" + exhausted);
            }
            if (tick == 100) {
                c.assertTrue(observations[0] == 4 && now - first[0] >= 80
                                && named.getPos().distanceTo(actorStart) < 0.25D
                                && runnerTravel[0] >= 5.0D,
                        "INVALID_P43_LONG_SUFFIX: actual continuous physical observations missing");
                // A complete candidate must retain precedence even after the
                // lower witness; a later upward node must be included in maxY.
                Path complete = longLowerCandidate(c, player, true, true, false);
                c.assertTrue(!(boolean) invokeGoal(goal, "observeExhaustedFrontier",
                                new Class<?>[]{Path.class, TraversalObjective.class, boolean.class, boolean.class, long.class},
                                complete, objective, true, false, now),
                        "complete route must never become lower-frontier evidence");
                Path rising = longLowerCandidate(c, player, true, false, true);
                c.assertTrue((boolean) invokeGoal(goal, "isSafe", new Class<?>[]{Path.class}, rising),
                        "INVALID_P43_LONG_SUFFIX: rising candidate must be world-safe");
                c.assertTrue((int) invokeGoal(goal, "highestRemainingPathNodeY",
                                new Class<?>[]{Path.class}, rising)
                                == c.getAbsolutePos(new BlockPos(5, 4, 12)).getY(),
                        "a late rising node must remain visible in the full suffix");
                c.assertTrue(!(boolean) invokeGoal(goal, "observeExhaustedFrontier",
                                new Class<?>[]{Path.class, TraversalObjective.class, boolean.class, boolean.class, long.class},
                                rising, objective, false, false, now),
                        "a safe rising route must remain eligible for natural progress");
                named.discard();
                player.discard();
                c.complete();
            }
        });
    }

    private static Path longLowerCandidate(TestContext c, PlayerEntity player,
            boolean near, boolean complete, boolean rising) {
        List<PathNode> nodes = new ArrayList<>();
        for (int x = 11; x >= 4; x--) addCandidateNode(c, nodes, x, 2, 7);
        for (int z = 8; z <= 10; z++) addCandidateNode(c, nodes, 4, 2, z);
        addCandidateNode(c, nodes, 5, 2, 10);
        if (rising) {
            addCandidateNode(c, nodes, 5, 3, 11);
            addCandidateNode(c, nodes, 5, 4, 12);
            addCandidateNode(c, nodes, 6, 3, 12);
            addCandidateNode(c, nodes, 7, 2, 12);
            for (int x = 8; x <= 12; x++) addCandidateNode(c, nodes, x, 2, 12);
            for (int z = 11; z >= 7; z--) addCandidateNode(c, nodes, 12, 2, z);
        } else if (near) {
            for (int x = 6; x <= 12; x++) addCandidateNode(c, nodes, x, 2, 10);
            for (int z = 9; z >= 7; z--) addCandidateNode(c, nodes, 12, 2, z);
        } else {
            for (int x = 4; x >= 2; x--) addCandidateNode(c, nodes, x, 2, 10);
            for (int z = 11; z <= 13; z++) addCandidateNode(c, nodes, 2, 2, z);
        }
        return new Path(nodes, player.getBlockPos(), complete);
    }

    private static void addCandidateNode(TestContext c, List<PathNode> nodes, int x, int y, int z) {
        BlockPos p = c.getAbsolutePos(new BlockPos(x, y, z));
        PathNode n = new PathNode(p.getX(), p.getY(), p.getZ());
        n.type = PathNodeType.WALKABLE;
        nodes.add(n);
    }

    private static Object invokeGoal(CrossedTraversalGoal goal, String name,
            Class<?>[] types, Object... args) {
        try {
            Method method = CrossedTraversalGoal.class.getDeclaredMethod(name, types);
            method.setAccessible(true);
            return method.invoke(goal, args);
        } catch (ReflectiveOperationException ex) {
            throw new AssertionError("Real Goal decision introspection unavailable: " + name, ex);
        }
    }

    private static void setGoalField(CrossedTraversalGoal goal, String name, Object value) {
        try {
            Field field = CrossedTraversalGoal.class.getDeclaredField(name);
            field.setAccessible(true);
            field.set(goal, value);
        } catch (ReflectiveOperationException ex) {
            throw new AssertionError("Real Goal fixture setup unavailable: " + name, ex);
        }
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
