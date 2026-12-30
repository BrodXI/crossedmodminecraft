package com.branrod.crossednomad.gametest;

import com.branrod.crossednomad.CrossedNomad;
import com.branrod.crossednomad.entity.NamedCrewCrossedEntity;
import com.branrod.crossednomad.entity.ai.CrossedGroundMoveControl;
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
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.GameMode;

/**
 * Independent reduced observation: keep a real moving target on the supported
 * bank AFTER a completed physical exit, and compare a dry-only native control.
 * No extra path queries, scheduler admissions, actor position/velocity changes
 * after spawning, forced routes or executor state writes.
 */
public final class NamedCrewWaterPostExitObservationGameTests implements FabricGameTest {
    private static final String ARENA = "crossed_nomad_gametest:large_empty";
    private static final int READINESS_DEADLINE = 360;
    private static final int PHYSICAL_DEADLINE = 260;

    @GameTest(templateName = ARENA, batchId = "named_water_postexit_observation", tickLimit = 650, required = true)
    public void observesPursuitAfterRealSwimAndGroundedExit(TestContext c) {
        observe(c, true, new BlockPos(128, 71, 128));
    }

    @GameTest(templateName = ARENA, batchId = "named_water_postexit_native_control", tickLimit = 650, required = true)
    public void preservesNativePursuitOnSameDryBank(TestContext c) {
        observe(c, false, new BlockPos(128, 71, 160));
    }

    private static void observe(TestContext c, boolean fromWater, BlockPos origin) {
        var world = c.getWorld();
        Vec3d offset = Vec3d.of(origin);
        c.assertTrue(c.getAbsolute(Vec3d.ZERO).squaredDistanceTo(offset) > 128 * 128,
                "POSTEXIT_INVALID diagnostic region overlaps ordinary test structure");
        java.util.List<ChunkPos> added = new java.util.ArrayList<>();
        Runnable release = () -> {
            for (ChunkPos chunk : added) world.setChunkForced(chunk.x, chunk.z, false);
        };
        try {
            for (int x = 8; x <= 9; x++) {
                ChunkPos chunk = new ChunkPos(x, origin.getZ() >> 4);
                if (!world.getForcedChunks().contains(chunk.toLong())) {
                    world.setChunkForced(chunk.x, chunk.z, true);
                    added.add(chunk);
                }
                world.getChunk(chunk.x, chunk.z);
            }
            for (int x = 0; x < 32; x++) {
                for (int z = 0; z < 16; z++) {
                    for (int y = 0; y < 16; y++) {
                        world.setBlockState(origin.add(x,y,z), Blocks.AIR.getDefaultState(), 3);
                    }
                }
            }
            // Open shallow ramp and broad bank, no forced narrow exit.
            for (int x = 1; x <= 30; x++) {
                for (int z = 1; z <= 14; z++) {
                    world.setBlockState(origin.add(x,1,z), Blocks.STONE.getDefaultState(), 3);
                    int bottom = x <= 10 ? 2 : x == 11 ? 3 : x == 12 ? 4 : x == 13 ? 5 : 6;
                    for (int y = 2; y <= 5; y++) {
                        boolean wall = x == 1 || z == 1 || z == 14;
                        world.setBlockState(origin.add(x,y,z),
                                (wall || y < bottom ? Blocks.STONE : Blocks.WATER).getDefaultState(), 3);
                    }
                }
            }
            PlayerEntity runner = c.createMockPlayer(GameMode.SURVIVAL);
            runner.refreshPositionAndAngles(offset.add(fromWater ? 10.5 : 23.5, fromWater ? 4.25 : 6.0, 7.5), 0, 0);
            runner.setInvulnerable(true);
            NamedCrewCrossedEntity named = new NamedCrewCrossedEntity(ModEntities.NAMED_CREW_CROSSED, world);
            GameTestEntityAccess.restoreDefaultGoals(named);
            GameTestEntityAccess.clearTargetGoals(named);
            named.refreshPositionAndAngles(offset.add(fromWater ? 4.5 : 16.5, fromWater ? 4.25 : 6.0, 7.5), -90, 0);
            named.setPersistent();
            named.refreshBuildBlockBudget();
            named.setTarget(runner);
            named.addCommandTag("crossed_nomad.ground_pursuit_debug");
            var goal = named.getTraversalGoal();
            goal.p43EnableGameTestEvents();
            goal.p43EnableSchedulerTrace();
            if (!world.spawnEntity(named)) {
                named.discard(); runner.discard(); release.run();
                c.assertTrue(false, "POSTEXIT_INVALID spawn failed");
                return;
            }
            int budget = named.getBuildBlocksAvailable();
            var control = (CrossedGroundMoveControl) named.getMoveControl();
            int[] previousAge = {named.age}, setup = {0}, readiness = {0}, elapsed = {0};
            long[] previousWorld = {world.getTime()}, previousProbeCount = {goal.getFreshProbeCount()};
            Vec3d[] previous = {named.getPos()}, previousRunner = {runner.getPos()};
            boolean[] ready = {false}, actualSwim = {false}, targetDry = {false}, east = {true};
            int[] groundedAt = {-1}, settledAt = {-1}, nativeTicks = {0}, dryTicks = {0};
            int[] fresh = {0}, failed = {0}, still = {0}, maxStill = {0}, lost = {0}, rewet = {0};
            boolean[] previouslyNative = {false};
            double[] dryTravel = {0}, runnerTravel = {0};
            c.runAtEveryTick(() -> {
                try {
                    long now = world.getTime();
                    Vec3d n = named.getPos().subtract(offset);
                    Vec3d r = runner.getPos().subtract(offset);
                    Vec3d step = named.getPos().subtract(previous[0]);
                    boolean ticking = world.getEntity(named.getUuid()) == named
                            && named.age - previousAge[0] == 1 && now - previousWorld[0] == 1;
                    previousAge[0] = named.age;
                    previousWorld[0] = now;
                    previous[0] = named.getPos();
                    boolean live = named.getTarget() == runner && named.isAlive() && runner.isAlive()
                            && goal.getObjective() != null && goal.getObjective().target() == runner
                            && GameTestEntityAccess.runningMoveGoals(named).contains(goal);
                    boolean wet = named.isTouchingWater();
                    boolean swim = control.isSwimPursuitActive();
                    actualSwim[0] |= wet && swim && ticking && live && step.length() > .005;
                    c.assertTrue(step.length() <= 1.1, "POSTEXIT_INVALID actor position jump");
                    c.assertTrue(named.getBuildBlocksAvailable() == budget && !goal.isConstructionActive()
                                    && !goal.isBreachActive() && !goal.isOpeningActive(),
                            "POSTEXIT_NATIVE_PRIORITY natural open bank must not spend or mutate terrain");
                    for (var event : goal.p43DrainGameTestEvents()) {
                        CrossedNomad.LOGGER.info("WATER_POSTEXIT_PLANNER mode={} uuid={} event={}", fromWater, named.getUuid(), event);
                    }
                    goal.p43DrainSchedulerTraceEvents(); // Original event logger already retained exact scheduler receipts.
                    if (!ready[0]) {
                        int s = ++setup[0];
                        boolean qualified = ticking && live && (fromWater ? actualSwim[0] && wet && swim
                                : named.isOnGround() && !wet && !swim);
                        readiness[0] = qualified ? readiness[0] + 1 : 0;
                        if (readiness[0] >= 2) {
                            ready[0] = true;
                            previousProbeCount[0] = goal.getFreshProbeCount();
                            CrossedNomad.LOGGER.info("WATER_POSTEXIT_READY mode={} setup={} world={} actor={} runner={}", fromWater,s,now,n,r);
                        }
                        boolean entitiesLoaded = world.isChunkLoaded(new ChunkPos(named.getBlockPos()).toLong());
                        c.assertTrue(s < READINESS_DEADLINE, "POSTEXIT_INVALID no actual ticking autonomous pursuit"
                                + " (ticking=" + ticking + " live=" + live + " entitiesLoaded=" + entitiesLoaded + ")");
                        // As in NamedCrewMultiWaterBankObservationGameTests: the notice that entities may tick in this
                        // chunk waits in the server's queue, which a sprinting server may not reach before the limit.
                        if (!entitiesLoaded) {
                            long until = System.nanoTime() + 5_000_000L;
                            world.getServer().runTasks(() -> System.nanoTime() >= until);
                        }
                        return;
                    }
                    c.assertTrue(ticking && live, "POSTEXIT_INVALID actor tick or same live target lost");
                    int t = ++elapsed[0];
                    // Existing water fixture movement rates, with bounded dry shuttles only.
                    if (r.x >= 28.5) east[0] = false;
                    if (r.x <= 20.0) east[0] = true;
                    double dx = r.x < 14.5 ? .23 : east[0] ? .32 : -.22;
                    double dy = r.x < 14.5 && r.y < 6.05 ? .14 : r.x >= 14.5 ? -.08 : 0;
                    runner.move(MovementType.SELF, new Vec3d(dx,dy,0));
                    Vec3d runnerStep = runner.getPos().subtract(previousRunner[0]);
                    previousRunner[0] = runner.getPos();
                    c.assertTrue(runnerStep.length() <= 1.1, "POSTEXIT_INVALID runner position jump");
                    targetDry[0] |= runner.getX()-offset.x >= 14.5 && runner.isOnGround()
                            && world.getFluidState(runner.getBlockPos()).isEmpty();
                    boolean grounded = named.isOnGround() && !wet && !swim && n.x >= 14.3
                            && fullStoneSupport(named, 6.0 + offset.y);
                    boolean exit = goal.isWaterExitActive();
                    if (grounded && targetDry[0] && (!fromWater || actualSwim[0])) {
                        if (groundedAt[0] < 0) groundedAt[0] = t;
                        if (!exit && settledAt[0] < 0) settledAt[0] = t;
                    }
                    Path path = named.getNavigation().getCurrentPath();
                    long request = named.getNavigation() instanceof CrossedNavigationRequest nav
                            ? nav.crossedNomad$getRequestRevision() : Long.MIN_VALUE;
                    long owned = (Long) read(goal, "ownedRequest");
                    boolean nativePath = path != null && !path.isFinished() && path.reachesTarget()
                            && path == read(goal,"ownedPath") && request == owned && request >= 0;
                    long probeCount = goal.getFreshProbeCount();
                    long lastFresh = (Long) read(goal,"lastFreshProbeAt");
                    String lastProbe = String.valueOf(read(goal,"lastProbe"));
                    boolean admittedFresh = probeCount > previousProbeCount[0] && lastFresh == now;
                    previousProbeCount[0] = probeCount;
                    boolean freshFailed = admittedFresh && lastProbe.equals("FAILED");
                    var executor = read(read(goal,"waterExit"),"executor");
                    Object plan = read(executor,"plan");
                    Object action = read(goal,"pendingAction");
                    double gap = named.getPos().distanceTo(runner.getPos());
                    boolean runnerGround = runner.isOnGround() && world.getFluidState(runner.getBlockPos()).isEmpty();
                    boolean supportedBank = grounded && runnerGround && targetDry[0];
                    boolean away = runnerStep.dotProduct(runner.getPos().subtract(named.getPos())) > 0;
                    if (settledAt[0] >= 0) {
                        if (wet) rewet[0]++;
                        if (supportedBank) {
                            dryTicks[0]++;
                            dryTravel[0] += Math.hypot(step.x,step.z);
                            runnerTravel[0] += Math.hypot(runnerStep.x,runnerStep.z);
                            if (nativePath) nativeTicks[0]++;
                            if (admittedFresh) fresh[0]++;
                            if (freshFailed) failed[0]++;
                            boolean stationary = gap > 3 && away && !named.horizontalCollision
                                    && Math.hypot(step.x,step.z) <= .01;
                            still[0] = stationary ? still[0] + 1 : 0;
                            maxStill[0] = Math.max(maxStill[0], still[0]);
                            if (previouslyNative[0] && !nativePath && stationary && freshFailed) lost[0]++;
                            previouslyNative[0] = nativePath;
                            if (!fromWater && nativePath) {
                                c.assertTrue(!exit && action == null,
                                        "POSTEXIT_NATIVE_PRIORITY complete owned native route displaced by custom action");
                            }
                        } else {
                            still[0] = 0;
                            previouslyNative[0] = false;
                        }
                    }
                    CrossedNomad.LOGGER.info(
                            "WATER_POSTEXIT_TICK mode={} uuid={} t={} world={} actor={} runner={} step={} runnerStep={} gap={} wet={} swim={} ground={} support={} runnerGround={} collision={} yaw={} velocity={} exit={} planId={} index={} initialized={} claim={} invalid={} invalidAt={} action={} pathId={} pathEnd={} node={} reaches={} finished={} request={} owned={} native={} probeCount={} lastFresh={} lastProbe={} admittedFresh={} freshFailed={} aim=({},{},{}) state={}",
                            fromWater,named.getUuid(),t,now,n,runner.getPos().subtract(offset),step,runnerStep,gap,
                            wet,swim,named.isOnGround(),supportedBank,runnerGround,named.horizontalCollision,named.getYaw(),named.getVelocity(),
                            exit,plan==null?0:System.identityHashCode(plan),read(executor,"actionIndex"),read(executor,"initializedActionIndex"),
                            read(executor,"claimedActionIndex"),read(executor,"lastInvalidation"),read(executor,"lastInvalidationAt"),
                            action,path==null?0:System.identityHashCode(path),path==null||path.getEnd()==null?null:path.getEnd().getBlockPos(),
                            path==null?-1:path.getCurrentNodeIndex(),path!=null&&path.reachesTarget(),path!=null&&path.isFinished(),
                            request,owned,nativePath,probeCount,lastFresh,lastProbe,admittedFresh,freshFailed,
                            control.getTargetX(),control.getTargetY(),control.getTargetZ(),goal.getDebugSummary());
                    if (t == PHYSICAL_DEADLINE) {
                        CrossedNomad.LOGGER.info("WATER_POSTEXIT_SUMMARY mode={} swim={} groundAt={} settledAt={} dryTicks={} nativeTicks={} fresh={} failed={} maxStill={} lostOnFailedFresh={} rewet={} dryTravel={} runnerTravel={}",
                                fromWater,actualSwim[0],groundedAt[0],settledAt[0],dryTicks[0],nativeTicks[0],
                                fresh[0],failed[0],maxStill[0],lost[0],rewet[0],dryTravel[0],runnerTravel[0]);
                        c.assertTrue((!fromWater || actualSwim[0]) && targetDry[0] && groundedAt[0]>=0
                                        && settledAt[0]>=0 && dryTicks[0]>=40 && runnerTravel[0]>=5,
                                "POSTEXIT_INVALID no sustained supported dry pursuit after physical settlement");
                        c.assertTrue(nativeTicks[0]>0, "POSTEXIT_INVALID no actual complete owned native route witnessed");
                        if (!fromWater) c.assertTrue(!actualSwim[0] && rewet[0]==0, "POSTEXIT_INVALID dry control touched water");
                        named.discard(); runner.discard(); release.run(); c.complete();
                    }
                } catch (RuntimeException | Error failure) {
                    named.discard(); runner.discard(); release.run(); throw failure;
                }
            });
        } catch (RuntimeException | Error failure) {
            release.run(); throw failure;
        }
    }

    private static boolean fullStoneSupport(NamedCrewCrossedEntity named, double level) {
        if (Math.abs(named.getY()-level) > .001) return false;
        var body = named.getBoundingBox();
        for (int x=(int)Math.floor(body.minX+1e-6);x<=(int)Math.floor(body.maxX-1e-6);x++) {
            for (int z=(int)Math.floor(body.minZ+1e-6);z<=(int)Math.floor(body.maxZ-1e-6);z++) {
                BlockPos floor = new BlockPos(x,(int)Math.floor(level-.001),z);
                if (!named.getWorld().getBlockState(floor).isOf(Blocks.STONE)
                        || !named.getWorld().getFluidState(floor.up()).isEmpty()) return false;
            }
        }
        return true;
    }

    private static Object read(Object instance, String field) {
        for (Class<?> type=instance.getClass();type!=null;type=type.getSuperclass()) {
            try {
                var f = type.getDeclaredField(field);
                f.setAccessible(true);
                return f.get(instance);
            } catch (NoSuchFieldException absent) {
                // Read-only diagnostics; look in inherited executor fields.
            } catch (ReflectiveOperationException failure) {
                throw new AssertionError("POSTEXIT_INVALID missing diagnostic "+field,failure);
            }
        }
        throw new AssertionError("POSTEXIT_INVALID missing diagnostic "+field);
    }
}
