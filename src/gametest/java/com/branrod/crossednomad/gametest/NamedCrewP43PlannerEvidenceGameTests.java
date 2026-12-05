package com.branrod.crossednomad.gametest;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.branrod.crossednomad.CrossedNomad;
import com.branrod.crossednomad.entity.NamedCrewCrossedEntity;
import com.branrod.crossednomad.entity.ai.CrossedTraversalGoal;
import com.branrod.crossednomad.entity.ai.TraversalObjective;
import com.branrod.crossednomad.registry.ModEntities;
import com.branrod.crossednomad.util.CrossedNavigationHelper;
import com.branrod.crossednomad.util.CrossedNaturalPathProbe;
import com.branrod.crossednomad.util.CrossedTerrainCoordinator;

import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.Blocks;
import net.minecraft.entity.Entity;
import net.minecraft.entity.MovementType;
import net.minecraft.entity.ai.pathing.Path;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.GameMode;

/**
 * PHYSICAL GATE / UNCOMPILED. The cloned Goal's opt-in read-only event bridge
 * is the sole source of planner admissions, failures, and search timing.
 *
 * Actual planning events are required. No synthetic budget consumption, fake
 * failed probes, actor teleports after spawn, or unsafely shortened leases.
 */
public final class NamedCrewP43PlannerEvidenceGameTests implements FabricGameTest {
    private static final String ARENA = "crossed_nomad_gametest:large_empty";

    @GameTest(templateName = ARENA, batchId = "p43_01_real_56_named_fairness_repeat",
            tickLimit = 690, required = true)
    public void realMovingSurvivalPlayerRevealsActualStarvationOrDuplicateWork(TestContext c) {
        // Deterministic oracle regressions run within this existing required
        // physical GameTest, keeping the suite count at exactly 485.
        P43RealRequestFairnessWitness.assertDeterministicTranscripts();
        NamedCrewBuiltStepHeightRetentionGameTests.prepareArena(c);
        NamedCrewBuiltStepHeightRetentionGameTests.prepareOakCanopy(c);
        PlayerEntity player = makeTarget(c);
        List<NamedCrewCrossedEntity> actors = new ArrayList<>(56);
        List<Vec3d> origins = new ArrayList<>(56);
        for (int x = 2; x <= 8; x++) {
            for (int z = 2; z <= 9; z++) {
                NamedCrewCrossedEntity mob = makeNamed(c, new BlockPos(x, 2, z), player);
                mob.getTraversalGoal().p43EnableGameTestEvents();
                // Logs the real scheduler's requests, readiness callbacks and
                // ticket removal for every one of the 56 physical actors.
                mob.getTraversalGoal().p43EnableSchedulerTrace();
                actors.add(mob);
                origins.add(mob.getPos());
            }
        }
        c.assertTrue(actors.size() == 56, "P43_INFRA_INVALID: expected 56 physical Named");

        Map<Integer, PendingRequest> pending = new HashMap<>();
        P43RealRequestFairnessWitness realFairness = new P43RealRequestFairnessWitness();
        Map<String, Event> previousNoAction = new HashMap<>();
        Map<Long, Integer> globalAdmissions = new HashMap<>();
        long[] lastOrder = {Long.MIN_VALUE};
        long[] actualDenials = {0}, actualAdmissions = {0}, costlyNoAction = {0};
        long[] observedRepeatedCost = {0};
        double[] playerTravel = {0.0D};
        int[] maxPhysicalMovers = {0}, witnessedPending = {0};

        c.runAtEveryTick(() -> {
            long tick = c.getTick();
            Vec3d prior = player.getPos();
            double z = c.getRelative(prior).z;
            double dz = z <= 5.7D ? 0.085D : z >= 8.2D ? -0.085D
                    : tick % 90L < 45L ? -0.085D : 0.085D;
            player.move(MovementType.SELF, new Vec3d(0.0D, -0.08D, dz));
            playerTravel[0] += player.getPos().distanceTo(prior);
            c.assertTrue(player.isAlive() && player.isOnGround()
                            && player.getPos().distanceTo(prior) <= 0.2D
                            && !embedded(c, player),
                    "P43_INFRA_INVALID: player stopped moving by actual collision");

            int physicallyMoving = 0;
            List<Event> batch = new ArrayList<>();
            List<P43RealRequestFairnessWitness.TraceEvent> realRequests = new ArrayList<>();
            for (int i = 0; i < actors.size(); i++) {
                NamedCrewCrossedEntity mob = actors.get(i);
                boolean alive = mob.isAlive(), targetMatches = mob.getTarget() == player;
                boolean validTarget = mob.isValidLiveTarget(player), intersects = embedded(c, mob);
                c.assertTrue(alive && targetMatches && validTarget && !intersects,
                        "P43_INFRA_INVALID: unexpected actor death/identity/collision " + i
                                + " alive=" + alive + " targetMatches=" + targetMatches
                                + " validTarget=" + validTarget + " embedded=" + intersects
                                + " pos=" + mob.getPos() + " velocity=" + mob.getVelocity()
                                + " state=" + mob.getTraversalGoal().getDebugStateKey());
                if (mob.getPos().distanceTo(origins.get(i)) >= 1.0D) physicallyMoving++;
                for (Event event : drainActualEvents(mob.getTraversalGoal())) {
                    c.assertTrue(event.actorId() == mob.getId(),
                            "P43_INFRA_INVALID: telemetry attributed to the wrong real actor");
                    batch.add(event);
                }
                for (String raw : mob.getTraversalGoal().p43DrainSchedulerTraceEvents()) {
                    // Ticket snapshots belong to the actor they name, which
                    // may differ from the Goal that inspected the ticket.
                    realRequests.add(P43RealRequestFairnessWitness.parse(raw));
                }
            }
            maxPhysicalMovers[0] = Math.max(maxPhysicalMovers[0], physicallyMoving);
            realRequests.sort(Comparator.comparingLong(P43RealRequestFairnessWitness.TraceEvent::order));
            for (P43RealRequestFairnessWitness.TraceEvent request : realRequests) {
                String provenRed = realFairness.observe(request);
                if (provenRed != null) c.throwGameTestException(provenRed);
            }
            batch.sort(Comparator.comparingLong(Event::order));
            for (Event event : batch) {
                c.assertTrue(event.order() > lastOrder[0],
                        "P43_INFRA_INVALID: missing global diagnostic event order");
                lastOrder[0] = event.order();
                switch (event.type()) {
                    case "DENIED" -> {
                        actualDenials[0]++;
                        PendingRequest old = pending.get(event.actorId());
                        if (old == null || !old.key().equals(event.key())
                                || !old.site().equals(event.site())) {
                            pending.put(event.actorId(), new PendingRequest(event.key(), event.site()));
                        }
                    }
                    case "PENDING" -> {
                        PendingRequest waiter = pending.get(event.actorId());
                        c.assertTrue(waiter != null && waiter.key().equals(event.key())
                                        && waiter.site().equals(event.site()),
                                "P43_INFRA_INVALID: pending admission lacks a real matching denial");
                        // This is a SAME-REQUEST marker, not evidence that
                        // readiness persisted since the first denial.
                        witnessedPending[0]++;
                    }
                    case "WITHDRAWN" -> {
                        pending.remove(event.actorId());
                        previousNoAction.keySet().removeIf(
                                key -> key.startsWith(event.actorId() + "|"));
                    }
                    case "ADMITTED" -> {
                        actualAdmissions[0]++;
                        int used = globalAdmissions.merge(event.serverTick(), 1, Integer::sum);
                        c.assertTrue(used <= 4,
                                "P43_SAFETY_RED: real planner hard cap exceeded at "
                                        + event.serverTick() + ": " + used);
                        // Scheduler tickets are actor-wide. Any real admitted
                        // site, including V3, clears the old denied demand.
                        pending.remove(event.actorId());
                    }
                    case "RESULT" -> {
                        if (event.outcome().equals("NO_ACTION")
                                && event.elapsedNanos() > 0L) {
                            costlyNoAction[0]++;
                            String fingerprint = event.actorId() + "|" + event.site()
                                    + "|" + event.key() + "|" + event.snapshot();
                            Event preceding = previousNoAction.putIfAbsent(fingerprint, event);
                            if (preceding != null) {
                                observedRepeatedCost[0]++;
                            }
                            if (preceding != null
                                    && event.snapshot().startsWith("VERIFIED:")) {
                                c.throwGameTestException(
                                        "P43_REPEAT_COST_RED: costly identical real no-action "
                                                + "plan repeated without objective, authority,"
                                                + " movement or geometry invalidation actor="
                                                + event.actorId()
                                                + " firstTick=" + preceding.serverTick()
                                                + " againTick=" + event.serverTick()
                                                + " site=" + event.site()
                                                + " firstNodes=" + preceding.expandedNodes()
                                                + " againNodes=" + event.expandedNodes());
                            }
                        }
                    }
                    default -> c.throwGameTestException(
                            "P43_INFRA_INVALID: unknown diagnostic event " + event.type());
                }
            }

            if (tick < 490) return;
            c.assertTrue(realFairness.genuineRequests() == actualAdmissions[0] + actualDenials[0]
                            && realFairness.realAdmissions() == actualAdmissions[0]
                            && realFairness.realDenials() == actualDenials[0],
                    "P43_INFRA_INVALID: the all-site GameTest bridge missed a real scheduler decision"
                            + " scheduler=" + realFairness.genuineRequests()
                            + " bridge=" + (actualAdmissions[0] + actualDenials[0]));
            c.assertTrue(playerTravel[0] >= 8.0D && maxPhysicalMovers[0] >= 8
                            && actualAdmissions[0] > 0L && actualDenials[0] > 0L
                            && costlyNoAction[0] > 0L && witnessedPending[0] > 0,
                    "P43_INFRA_INVALID: physical contention or costly planning not "
                            + "observed; baseline repeat/fairness hypothesis untested"
                            + " playerTravel=" + playerTravel[0]
                            + " moving=" + maxPhysicalMovers[0]
                            + " admitted=" + actualAdmissions[0]
                            + " denied=" + actualDenials[0]
                            + " noAction=" + costlyNoAction[0]
                            + " pending=" + witnessedPending[0]);
            CrossedNomad.LOGGER.info(
                    "P43_ACTUAL_PLANNER_RESULT realNamed={} moving={} survivalTravel={}"
                            + " admitted={} denied={} costlyNoAction={}"
                            + " eligiblePending={} observedRepeatedCost={}"
                            + " fairnessOvertakeRed=false certifiedRepeatRed=false",
                    actors.size(), maxPhysicalMovers[0], playerTravel[0],
                    actualAdmissions[0], actualDenials[0],
                    costlyNoAction[0], witnessedPending[0], observedRepeatedCost[0]);
            actors.forEach(Entity::discard);
            player.discard();
            c.complete();
        });
    }

    @GameTest(templateName = ARENA, batchId = "p43_02_moving_target_new_safe_corridor",
            tickLimit = 660, required = true)
    public void movingPlayerAndRealReopenedCorridorInvalidateOldStep(TestContext c) {
        realStepBoundary(c, Boundary.TARGET_AND_SAFE_CORRIDOR);
    }

    @GameTest(templateName = ARENA, batchId = "p43_03_real_support_removed",
            tickLimit = 660, required = true)
    public void destroyedSourceSupportInvalidatesPhysicalStep(TestContext c) {
        realStepBoundary(c, Boundary.SOURCE_SUPPORT_REMOVED);
    }

    @GameTest(templateName = ARENA, batchId = "p43_04_foreign_lease_owner_retained",
            tickLimit = 660, required = true)
    public void foreignReleaseLeavesExactRealOwnerUnchanged(TestContext c) {
        realStepBoundary(c, Boundary.FOREIGN_RELEASE);
    }

    private enum Boundary {
        TARGET_AND_SAFE_CORRIDOR, SOURCE_SUPPORT_REMOVED, FOREIGN_RELEASE
    }

    private static void realStepBoundary(TestContext c, Boundary boundary) {
        NamedCrewBuiltStepHeightRetentionGameTests.prepareArena(c);
        NamedCrewBuiltStepHeightRetentionGameTests.prepareOakCanopy(c);
        PlayerEntity target = makeTarget(c);
        NamedCrewCrossedEntity actor = makeNamed(c, new BlockPos(8, 2, 7), target);
        NamedCrewCrossedEntity foreign = boundary == Boundary.FOREIGN_RELEASE
                ? makeNamed(c, new BlockPos(27, 2, 12), null) : null;
        CrossedTraversalGoal goal = actor.getTraversalGoal();
        long[] witnessedAt = {-1L};
        BlockPos[] selected = {null}, originalSupport = {null};
        TraversalObjective[] originalTask = {null};
        int[] materialBefore = {-1};
        c.runAtEveryTick(() -> {
            long tick = c.getTick();
            c.assertTrue(actor.isAlive() && target.isAlive(),
                    "P43_INFRA_INVALID: actual actor/target lost");
            if (witnessedAt[0] < 0L) {
                if (goal.getDebugSummary().startsWith("terrain PLACE_STEP/WINDUP")) {
                    Object action = NamedCrewBuiltStepHeightRetentionGameTests.field(
                            goal, "pendingAction");
                    c.assertTrue(action != null,
                            "P43_INFRA_INVALID: selected action must come from real Goal");
                    BlockPos block = NamedCrewBuiltStepHeightRetentionGameTests.actionPos(
                            action, "blockPos");
                    BlockPos stand = NamedCrewBuiltStepHeightRetentionGameTests.actionPos(
                            action, "standPos");
                    BlockPos source = NamedCrewBuiltStepHeightRetentionGameTests.actionPos(
                            action, "sourcePos");
                    if (stand.equals(block.up()) && stand.getY() == source.getY() + 1
                            && c.getWorld().getBlockState(block).isAir()
                            && actor.isOnGround()
                            && NamedCrewBuiltStepHeightRetentionGameTests.hasFootSupport(c, actor)) {
                        TraversalObjective task = (TraversalObjective)
                                NamedCrewBuiltStepHeightRetentionGameTests.field(
                                        goal, "pendingConstructionObjective");
                        c.assertTrue(task != null && task.target() == target
                                        && task.kind() == TraversalObjective.Kind.PURSUIT
                                        && task.token() != null
                                        && Boolean.TRUE.equals(
                                                NamedCrewBuiltStepHeightRetentionGameTests.field(
                                                        goal, "plannedRouteReserved")),
                                "P43_INFRA_INVALID: no actual authorized pursuit lease");
                        String lease = CrossedTerrainCoordinator.getSharedRouteDebugSummary(
                                actor, task.position(), task.token());
                        c.assertTrue(lease.contains("self:PLACE_STEP@" + block.toShortString()),
                                "P43_INFRA_INVALID: no actual owned exact route " + lease);
                        witnessedAt[0] = tick;
                        originalTask[0] = task;
                        selected[0] = block.toImmutable();
                        originalSupport[0] = source.down().toImmutable();
                        materialBefore[0] = actor.getBuildBlocksAvailable();

                        switch (boundary) {
                            case TARGET_AND_SAFE_CORRIDOR -> {
                                Vec3d before = target.getPos();
                                target.move(MovementType.SELF, new Vec3d(0.0D, -0.08D, 0.7D));
                                c.assertTrue(target.getPos().distanceTo(before) >= 0.6D
                                                && !target.getBlockPos().equals(
                                                        BlockPos.ofFloored(before))
                                                && target.isOnGround() && !embedded(c, target),
                                        "P43_INFRA_INVALID: real target never changed its cell");
                                openCertifiedStoneStairs(c);
                                Path nativePath = CrossedNaturalPathProbe.findFreshPathTo(
                                        actor, target, 0);
                                c.assertTrue(nativePath != null && nativePath.reachesTarget()
                                                && CrossedNavigationHelper.isEntireTerrainSafePath(
                                                        actor, nativePath,
                                                        actor.getMaximumPlannedDrop()),
                                        "P43_INFRA_INVALID: new corridor is not a genuinely "
                                                + "complete safe native path");
                            }
                            case SOURCE_SUPPORT_REMOVED -> {
                                // TerrainAction.sourcePos() is a WORLD-ABSOLUTE coordinate.
                                // TestContext.setBlockState/getBlockState take TEST-RELATIVE
                                // coordinates; using either here would mutate the wrong cell.
                                BlockPos worldSupport = originalSupport[0];
                                c.assertTrue(!c.getWorld().getBlockState(worldSupport).isAir(),
                                        "P43_INFRA_INVALID: selected source has no real support");
                                boolean changed = c.getWorld().setBlockState(
                                        worldSupport, Blocks.AIR.getDefaultState());
                                c.assertTrue(changed && c.getWorld().getBlockState(worldSupport).isAir(),
                                        "P43_INFRA_INVALID: actual world-absolute support unchanged");
                            }
                            case FOREIGN_RELEASE -> {
                                c.assertTrue(foreign != null && foreign.isAlive()
                                                && foreign.getId() != actor.getId(),
                                        "P43_INFRA_INVALID: no distinct real Named");
                                c.assertTrue(!CrossedTerrainCoordinator.refreshActivePlannedRoute(
                                                foreign, task.position(), task.token()),
                                        "P43_FOREIGN_LEASE_RED: foreign actor refreshed owner");
                                CrossedTerrainCoordinator.releaseActiveRoute(foreign);
                                String retained = CrossedTerrainCoordinator.getSharedRouteDebugSummary(
                                        actor, task.position(), task.token());
                                c.assertTrue(retained.contains(
                                                "self:PLACE_STEP@" + block.toShortString()),
                                        "P43_FOREIGN_LEASE_RED: foreign release revoked "
                                                + "actual owner: " + retained);
                            }
                        }
                        CrossedNomad.LOGGER.info(
                                "P43_BOUNDARY_TRIGGER boundary={} tick={} action={} "
                                        + "support={} target={} material={} lease={}",
                                boundary, tick, block, originalSupport[0], target.getPos(),
                                materialBefore[0], lease);
                    }
                }
                c.assertTrue(tick < 480,
                        "P43_INFRA_INVALID: no real supported/leased PLACE_STEP observed");
                return;
            }
            if (boundary == Boundary.FOREIGN_RELEASE) {
                if (c.getWorld().getBlockState(selected[0]).isOf(Blocks.COBBLESTONE)) {
                    c.assertTrue(actor.getBuildBlocksAvailable() == materialBefore[0] - 1,
                            "P43_FOREIGN_LEASE_RED: rightful owner did not debit one real step");
                    finishBoundary(c, actor, foreign, target, boundary);
                    return;
                }
                c.assertTrue(tick < witnessedAt[0] + 115,
                        "P43_FOREIGN_LEASE_RED: foreign release prevented the "
                                + "legitimate actor from actually building its owned step");
                return;
            }
            c.assertTrue(!c.getWorld().getBlockState(selected[0]).isOf(Blocks.COBBLESTONE),
                    "P43_WORLD_CHANGE_RED: stale selected support placed after actual change");
            c.assertTrue(actor.getBuildBlocksAvailable() == materialBefore[0],
                    "P43_WORLD_CHANGE_RED: stale selected support charged materials");
            if (tick >= witnessedAt[0] + 8) {
                String nowOwned = CrossedTerrainCoordinator.getSharedRouteDebugSummary(
                        actor, originalTask[0].position(), originalTask[0].token());
                c.assertTrue(!nowOwned.contains(
                                "self:PLACE_STEP@" + selected[0].toShortString()),
                        "P43_WORLD_CHANGE_RED: stale old exact lease remained: " + nowOwned);
                finishBoundary(c, actor, foreign, target, boundary);
            }
        });
    }

    private static void finishBoundary(TestContext c, NamedCrewCrossedEntity actor,
            NamedCrewCrossedEntity foreign, PlayerEntity player, Boundary boundary) {
        CrossedNomad.LOGGER.info("P43_BOUNDARY_RESULT pass=true boundary={}", boundary);
        actor.discard();
        if (foreign != null) foreign.discard();
        player.discard();
        c.complete();
    }

    private static void openCertifiedStoneStairs(TestContext c) {
        // Same actual, wide, supported path as the existing fresh-probe
        // staircase priority fixture. Leaves original X9/Z7 action untouched.
        for (int z = 4; z <= 6; z++) {
            for (int y = 2; y <= 4; y++) c.setBlockState(new BlockPos(8, y, z), Blocks.AIR);
        }
        for (int step = 1; step <= 7; step++) {
            int x = 8 + step;
            int feet = 2 + step;
            for (int z = 4; z <= 6; z++) {
                for (int y = 2; y < feet; y++)
                    c.setBlockState(new BlockPos(x, y, z), Blocks.STONE);
                for (int y = feet; y <= feet + 2; y++)
                    c.setBlockState(new BlockPos(x, y, z), Blocks.AIR);
            }
        }
        for (int z = 7; z <= 8; z++) {
            c.setBlockState(new BlockPos(15, 8, z), Blocks.STONE);
            for (int y = 9; y <= 11; y++)
                c.setBlockState(new BlockPos(15, y, z), Blocks.AIR);
        }
    }

    private static PlayerEntity makeTarget(TestContext c) {
        PlayerEntity target = c.createMockPlayer(GameMode.SURVIVAL);
        target.refreshPositionAndAngles(
                Vec3d.ofBottomCenter(c.getAbsolutePos(new BlockPos(14, 9, 7))),
                0.0F, 0.0F);
        target.setInvulnerable(true);
        target.setOnGround(true); // Initial spawn setup only.
        return target;
    }

    private static NamedCrewCrossedEntity makeNamed(
            TestContext c, BlockPos pos, PlayerEntity target) {
        NamedCrewCrossedEntity mob = c.spawnEntity(ModEntities.NAMED_CREW_CROSSED, pos);
        GameTestEntityAccess.restoreDefaultGoals(mob);
        GameTestEntityAccess.clearTargetGoals(mob);
        mob.setPersistent();
        mob.setOnGround(true); // Initial spawn setup only.
        mob.refreshBuildBlockBudget();
        if (target != null) mob.setTarget(target);
        return mob;
    }

    private static boolean embedded(TestContext c, Entity entity) {
        return c.getWorld().getBlockCollisions(
                entity, entity.getBoundingBox().contract(0.015D)).iterator().hasNext();
    }

    private record PendingRequest(String key, String site) { }

    private record Event(long order, long serverTick, int actorId,
            String type, String site, String key, String snapshot, String outcome,
            long expandedNodes, long elapsedNanos) {
        private static Event from(Map<?, ?> map) {
            return new Event(number(map, "order").longValue(),
                    number(map, "serverTick").longValue(),
                    number(map, "actorId").intValue(),
                    string(map, "type"), string(map, "site"), string(map, "key"),
                    optionalString(map, "snapshot"), optionalString(map, "outcome"),
                    optionalNumber(map, "expandedNodes"),
                    optionalNumber(map, "elapsedNanos"));
        }
    }

    private static List<Event> drainActualEvents(CrossedTraversalGoal goal) {
        try {
            Method bridge = goal.getClass().getDeclaredMethod("p43DrainGameTestEvents");
            bridge.setAccessible(true);
            Object raw = bridge.invoke(goal);
            if (!(raw instanceof List<?> list))
                throw new IllegalStateException("bridge did not return List");
            List<Event> result = new ArrayList<>(list.size());
            for (Object item : list) {
                if (!(item instanceof Map<?, ?> map))
                    throw new IllegalStateException("event is not Map");
                result.add(Event.from(map));
            }
            return result;
        } catch (NoSuchMethodException e) {
            throw new AssertionError(
                    "P43_INFRA_INVALID: install diagnostic read-only event bridge before "
                            + "running staged tests (see P43_GAMETEST_DESIGN.md)", e);
        } catch (IllegalAccessException | InvocationTargetException e) {
            throw new AssertionError(
                    "P43_INFRA_INVALID: diagnostic event bridge failed", e);
        } catch (IllegalStateException e) {
            throw new AssertionError(
                    "P43_INFRA_INVALID: invalid event bridge payload", e);
        }
    }

    private static String string(Map<?, ?> map, String key) {
        Object value = map.get(key);
        if (!(value instanceof String result))
            throw new IllegalStateException("required event string " + key);
        return result;
    }

    private static Number number(Map<?, ?> map, String key) {
        Object value = map.get(key);
        if (!(value instanceof Number result))
            throw new IllegalStateException("required event number " + key);
        return result;
    }

    private static String optionalString(Map<?, ?> map, String key) {
        Object value = map.get(key);
        if (value == null) return "";
        if (!(value instanceof String result))
            throw new IllegalStateException("invalid optional event string " + key);
        return result;
    }

    private static long optionalNumber(Map<?, ?> map, String key) {
        Object value = map.get(key);
        if (value == null) return 0L;
        if (!(value instanceof Number result))
            throw new IllegalStateException("invalid optional event number " + key);
        return result.longValue();
    }
}
