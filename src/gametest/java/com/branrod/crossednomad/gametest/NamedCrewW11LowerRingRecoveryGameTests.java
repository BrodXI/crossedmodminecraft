package com.branrod.crossednomad.gametest;

import com.branrod.crossednomad.CrossedNomad;
import com.branrod.crossednomad.entity.NamedCrewCrossedEntity;
import com.branrod.crossednomad.registry.ModEntities;
import com.branrod.crossednomad.util.CrossedNavigationHelper;
import net.minecraft.entity.ai.pathing.Path;
import net.minecraft.entity.ai.pathing.PathNode;
import net.minecraft.entity.ai.pathing.PathNodeType;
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
import java.util.UUID;

/**
 * W11 RED: a real lower-ring trap beside a seven-high solid wall.
 * The autonomous Named crew must recover through physically supported
 * construction and regain the elevated moving Survival player.
 */
public final class NamedCrewW11LowerRingRecoveryGameTests implements FabricGameTest {
    private static final String ARENA = "crossed_nomad_gametest:large_empty";

    /** The original four-Named physical clearance fixture also belongs to the focused W11 gate. */
    @GameTest(templateName = ARENA, batchId = "w11_live_pillar_four_named_body_vacancy",
            tickLimit = 300, required = true)
    public void namedOriginalThreeBystandersPhysicallyClearClaimedPillar(TestContext c) {
        new CrossedTraversalGameTests().namedSupportedFirstPillarClearsOriginalCrowd(c);
    }

    @GameTest(templateName = ARENA, batchId = "w11_lower_ring_paid_ascent", tickLimit = 730, required = true)
    public void namedRecoverFromSpentLowerRingWithPaidSupportedUpperPursuit(TestContext c) {
        runLowerRing(c, false);
    }

    @GameTest(templateName = ARENA, batchId = "w11_blocked_clock_excludes_usable_partial",
            tickLimit = 730, required = true)
    public void usablePhysicalPartialCannotArmBlockedProbeClock(TestContext c) {
        runLowerRing(c, true);
    }

    private static boolean blockedClockArmed(NamedCrewCrossedEntity mob) {
        try {
            var field = mob.getTraversalGoal().getClass().getDeclaredField("cadenceProbeObjective");
            field.setAccessible(true);
            return field.get(mob.getTraversalGoal()) != null;
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("blocked clock observation unavailable", e);
        }
    }

    private void runLowerRing(TestContext c, boolean checkBlockedClock) {
        // The test template is large enough for the existing P43 30-block arena.
        // Use a bounded real plateau, fully filled so there is no fabricated
        // partial, injected mutation or invisible collision.
        for (int x = 1; x <= 30; x++) {
            for (int z = 1; z <= 13; z++) {
                c.setBlockState(new BlockPos(x, 1, z), Blocks.STONE);
                for (int y = 2; y <= 10; y++) {
                    c.setBlockState(new BlockPos(x, y, z), Blocks.AIR);
                }
            }
        }
        for (int x = 8; x <= 30; x++) {
            for (int z = 4; z <= 10; z++) {
                for (int y = 2; y <= 8; y++) {
                    c.setBlockState(new BlockPos(x, y, z), Blocks.STONE);
                }
            }
        }
        PlayerEntity player = c.createMockPlayer(GameMode.SURVIVAL);
        player.refreshPositionAndAngles(c.getAbsolute(new Vec3d(16.5, 9, 7.5)), 0, 0);
        player.setInvulnerable(true);
        player.setOnGround(true);

        // One naturally pursuing builder plus two original followers, never
        // AI-disabled; all identity and collision checks remain live.
        NamedCrewCrossedEntity builder = spawn(c, new BlockPos(7, 2, 3), player);
        NamedCrewCrossedEntity first = spawn(c, new BlockPos(5, 2, 2), player);
        first.addCommandTag("crossed_nomad.ground_pursuit_debug");
        NamedCrewCrossedEntity second = spawn(c, new BlockPos(4, 2, 3), player);
        var crew = List.of(builder, first, second);
        var ids = crew.stream().map(NamedCrewCrossedEntity::getUuid).toList();
        var previous = new Vec3d[]{builder.getPos(), first.getPos(), second.getPos()};
        int[] upper = {-1, -1, -1};
        boolean[] lowerRingSeen = {false};
        int[] supportCount = {0};
        double[] runnerTravel = {0};
        Vec3d[] lastRunner = {player.getPos()};
        final int upperY = c.getAbsolutePos(new BlockPos(8, 9, 6)).getY();

        c.runAtEveryTick(() -> {
            int tick = (int) c.getTick();
            Vec3d direction = new Vec3d(tick % 90 < 45 ? 0.065 : -0.065, -0.08, 0);
            player.move(MovementType.SELF, direction);
            runnerTravel[0] += player.getPos().distanceTo(lastRunner[0]);
            lastRunner[0] = player.getPos();
            c.assertTrue(player.isAlive() && player.isOnGround(), "runner must remain physically on upper plateau");
            for (int i = 0; i < crew.size(); i++) {
                NamedCrewCrossedEntity mob = crew.get(i);
                c.assertTrue(mob.isAlive() && mob.getUuid().equals(ids.get(i))
                                && mob.getTarget() == player, "original Named identity/target lost: " + i);
                c.assertTrue(mob.getPos().distanceTo(previous[i]) <= 1.15,
                        "nonphysical displacement at tick " + tick + " actor " + i);
                c.assertTrue(!c.getWorld().getBlockCollisions(mob, mob.getBoundingBox().contract(0.015))
                                .iterator().hasNext(), "Named intersects solid geometry: " + i);
                previous[i] = mob.getPos();
                if (checkBlockedClock && mob.getTraversalGoal().getFreshProbeCount() > 0
                        && mob.getTraversalGoal().getDebugStateKey().contains("|probe=USABLE|")) {
                    c.assertTrue(!blockedClockArmed(mob),
                            "W11_CADENCE_SCOPE_RED: usable native result armed blocked clock tick="
                                    + tick + " actor=" + i + " pos=" + mob.getPos());
                    if (i == 2 && mob.getNavigation().getCurrentPath() != null
                            && !mob.getNavigation().getCurrentPath().reachesTarget()
                            && !mob.getNavigation().getCurrentPath().isFinished()
                            && tick >= 8) {
                        CrossedNomad.LOGGER.info("W11_CADENCE_SCOPE_PASS tick={} actor={} actualPartial=true", tick, i);
                        for (var member : crew) member.discard();
                        player.discard();
                        c.complete();
                        return;
                    }
                }
                if (mob.getBlockPos().getY() == c.getAbsolutePos(new BlockPos(1, 2, 1)).getY()
                        && mob.getBlockPos().getX() >= c.getAbsolutePos(new BlockPos(8, 2, 1)).getX()
                        && mob.getBlockPos().getZ() <= c.getAbsolutePos(new BlockPos(8, 2, 3)).getZ()) {
                    lowerRingSeen[0] = true;
                }
                if (upper[i] < 0 && mob.isOnGround()
                        && mob.getBlockPos().getY() >= upperY
                        && mob.getBlockPos().getX() >= c.getAbsolutePos(new BlockPos(8, 9, 4)).getX()
                        && mob.getBlockPos().getZ() >= c.getAbsolutePos(new BlockPos(8, 9, 4)).getZ()
                        && mob.getBlockPos().getZ() <= c.getAbsolutePos(new BlockPos(8, 9, 10)).getZ()) {
                    upper[i] = tick;
                }
            }
            int actualSupports = 0;
            for (int x = 1; x <= 30; x++) for (int z = 1; z <= 13; z++) {
                for (int y = 2; y <= 9; y++) {
                    if (c.getWorld().getBlockState(c.getAbsolutePos(new BlockPos(x, y, z)))
                            .isOf(Blocks.COBBLESTONE)) actualSupports++;
                }
            }
            supportCount[0] = Math.max(supportCount[0], actualSupports);
            if (upper[0] >= 0 && upper[1] >= 0 && upper[2] >= 0) {
                c.assertTrue(lowerRingSeen[0], "actors must visit the real lower flank before ascent");
                c.assertTrue(supportCount[0] >= 1, "recovery must be paid by real placed support, not teleport");
                c.assertTrue(runnerTravel[0] >= 3.0, "runner must have moved under physical collision");
                for (var mob : crew) mob.discard();
                player.discard();
                c.complete();
            }
            if (tick >= 690) {
                c.throwGameTestException("W11_LOWER_RING_RED: no supported upper recovery; seenRing="
                        + lowerRingSeen[0] + " upper=" + java.util.Arrays.toString(upper)
                        + " supports=" + supportCount[0] + " runnerTravel=" + runnerTravel[0]
                        + " builder=" + builder.getPos() + " follower=" + first.getPos()
                        + " followerDebug=" + first.getTraversalGoal().getDebugStateKey()
                        + " second=" + second.getPos()
                        + " firstMaterial=" + first.getBuildBlocksAvailable()
                        + " lowerCobble=" + lowerCobble(c).substring(0, Math.min(180, lowerCobble(c).length())));
            }
        });
    }



    /**
     * Original-AI crowded wall: no scripted climb, AI disabling, collision
     * override, motion injection, fake player, or artificial success marker.
     * Multiple Named must physically clear each other's actual pillar bases,
     * place real support and reach a moving Survival runner on a seven-high
     * solid plateau while retaining every actor identity.
     */
    @GameTest(templateName = ARENA, batchId = "w11_crowded_source_paid_ascent",
            tickLimit = 825, required = true)
    public void namedCrowdMaintainsSafePhysicalAscentWithMovingPlayer(TestContext c) {
        for (int x = 1; x <= 30; x++) for (int z = 1; z <= 13; z++) {
            c.setBlockState(new BlockPos(x, 1, z), Blocks.STONE);
            for (int y = 2; y <= 10; y++) c.setBlockState(new BlockPos(x, y, z), Blocks.AIR);
        }
        for (int x = 8; x <= 30; x++) for (int z = 4; z <= 10; z++) {
            for (int y = 2; y <= 8; y++) c.setBlockState(new BlockPos(x, y, z), Blocks.STONE);
        }
        PlayerEntity player = c.createMockPlayer(GameMode.SURVIVAL);
        player.refreshPositionAndAngles(c.getAbsolute(new Vec3d(16.5, 9, 7.5)), 0, 0);
        player.setInvulnerable(true);
        player.setOnGround(true);

        java.util.ArrayList<NamedCrewCrossedEntity> actors = new java.util.ArrayList<>();
        for (int z = 2; z <= 12; z++) actors.add(spawn(c, new BlockPos(7, 2, z), player));
        for (int z = 3; z <= 11; z++) actors.add(spawn(c, new BlockPos(6, 2, z), player));
        List<NamedCrewCrossedEntity> crew = List.copyOf(actors);
        var ids = crew.stream().map(NamedCrewCrossedEntity::getUuid).toList();
        Vec3d[] previous = crew.stream().map(NamedCrewCrossedEntity::getPos).toArray(Vec3d[]::new);
        int[] upper = new int[crew.size()];
        java.util.Arrays.fill(upper, -1);
        int[] paidSupports = {0};
        double[] runnerTravel = {0};
        Vec3d[] lastRunner = {player.getPos()};
        int upperY = c.getAbsolutePos(new BlockPos(8, 9, 4)).getY();
        int leftX = c.getAbsolutePos(new BlockPos(8, 9, 4)).getX();
        int minZ = c.getAbsolutePos(new BlockPos(8, 9, 4)).getZ();
        int maxZ = c.getAbsolutePos(new BlockPos(8, 9, 10)).getZ();

        c.runAtEveryTick(() -> {
            int tick = (int) c.getTick();
            player.move(MovementType.SELF, new Vec3d(tick % 220 < 110 ? 0.065 : -0.065, -0.08, 0));
            runnerTravel[0] += player.getPos().distanceTo(lastRunner[0]);
            lastRunner[0] = player.getPos();
            c.assertTrue(player.isAlive() && player.isOnGround(),
                    "the moving Survival runner must remain physically supported");

            int upperCount = 0;
            for (int i = 0; i < crew.size(); i++) {
                NamedCrewCrossedEntity mob = crew.get(i);
                c.assertTrue(mob.isAlive() && mob.getUuid().equals(ids.get(i))
                                && mob.getTarget() == player,
                        "original crowded Named identity or live target lost: " + i);
                c.assertTrue(mob.getPos().distanceTo(previous[i]) <= 1.15D,
                        "nonphysical crowded Named displacement: tick=" + tick + " actor=" + i);
                c.assertTrue(!c.getWorld().getBlockCollisions(mob, mob.getBoundingBox().contract(0.015D))
                                .iterator().hasNext(),
                        "crowded Named must not intersect solid geometry: " + i);
                previous[i] = mob.getPos();
                if (upper[i] < 0 && mob.isOnGround() && mob.getBlockPos().getY() >= upperY
                        && mob.getBlockPos().getX() >= leftX
                        && mob.getBlockPos().getZ() >= minZ && mob.getBlockPos().getZ() <= maxZ) {
                    upper[i] = tick;
                }
                if (upper[i] >= 0) upperCount++;
            }
            int placed = 0;
            for (int x = 1; x <= 30; x++) for (int z = 1; z <= 13; z++) {
                for (int y = 2; y <= 9; y++) {
                    if (c.getWorld().getBlockState(c.getAbsolutePos(new BlockPos(x, y, z)))
                            .isOf(Blocks.COBBLESTONE)) placed++;
                }
            }
            paidSupports[0] = Math.max(paidSupports[0], placed);
            if (upperCount >= 5) {
                c.assertTrue(paidSupports[0] >= 5,
                        "five original Named ascents must be supported by real paid construction");
                c.assertTrue(runnerTravel[0] > 15.0D,
                        "the elevated Survival target must have moved while the mob crowd pursued");
                crew.forEach(NamedCrewCrossedEntity::discard);
                player.discard();
                c.complete();
            }
            if (tick >= 780) {
                c.throwGameTestException("W11_CROWD_SOURCE_RED: only " + upperCount + "/" + crew.size()
                        + " original Named reached the seven-high deck; upperTicks="
                        + java.util.Arrays.toString(upper) + " realSupports=" + paidSupports[0]
                        + " runnerTravel=" + runnerTravel[0]
                        + " supportsAt=" + lowerCobble(c).substring(0, Math.min(400, lowerCobble(c).length()))
                        + " sampleActors=" + java.util.stream.IntStream.range(0, crew.size())
                                .filter(i -> i < 5 || upper[i] >= 0)
                                .mapToObj(i -> i + ":pos=" + crew.get(i).getPos()
                                        + ":debug=" + crew.get(i).getTraversalGoal().getDebugStateKey())
                                .toList());
            }
        });
    }


    /**
     * A stale BLOCKED node is not itself a wall, but the entire downhill
     * diagonal must remain physically clear. The two endpoint stands are
     * dry and individually valid; the lower orthogonal corners cannot
     * disappear merely because a high horizontal sweep missed them.
     */
    @GameTest(templateName = ARENA, batchId = "w11_blocked_descending_diagonal_body",
            tickLimit = 80, required = true)
    public void blockedDescendingDiagonalCannotCertifySolidLowerCorners(TestContext c) {
        for (int x = 2; x <= 7; x++) for (int z = 2; z <= 7; z++) {
            for (int y = 2; y <= 7; y++) c.setBlockState(new BlockPos(x, y, z), Blocks.AIR);
        }
        BlockPos from = new BlockPos(3, 4, 3);
        BlockPos to = new BlockPos(4, 3, 4);
        c.setBlockState(from.down(), Blocks.STONE);
        c.setBlockState(to.down(), Blocks.STONE);
        NamedCrewCrossedEntity actor = c.spawnEntity(ModEntities.NAMED_CREW_CROSSED, from);
        actor.refreshPositionAndAngles(c.getAbsolute(
                new Vec3d(from.getX() + 0.5, from.getY(), from.getZ() + 0.5)), 0, 0);
        BlockPos absoluteFrom = c.getAbsolutePos(from);
        BlockPos absoluteTo = c.getAbsolutePos(to);
        PathNode start = new PathNode(absoluteFrom.getX(), absoluteFrom.getY(), absoluteFrom.getZ());
        PathNode end = new PathNode(absoluteTo.getX(), absoluteTo.getY(), absoluteTo.getZ());
        start.type = PathNodeType.BLOCKED;
        end.type = PathNodeType.BLOCKED;
        Path path = new Path(List.of(start, end), absoluteTo, true);

        c.assertTrue(CrossedNavigationHelper.isValidGroundPos(c.getWorld(), absoluteFrom),
                "source must be a real dry supported stand");
        c.assertTrue(CrossedNavigationHelper.isValidGroundPos(c.getWorld(), absoluteTo),
                "destination must be a real dry supported stand");
        c.assertTrue(CrossedNavigationHelper.isEntireTerrainSafeNamedPursuitPath(actor, path, 3),
                "the empty dry diagonal baseline must be traversable");

        c.setBlockState(new BlockPos(from.getX(), to.getY(), to.getZ()), Blocks.STONE);
        c.setBlockState(new BlockPos(to.getX(), to.getY(), from.getZ()), Blocks.STONE);
        c.assertTrue(CrossedNavigationHelper.isValidGroundPos(c.getWorld(), absoluteFrom),
                "source stays clear after corner obstruction");
        c.assertTrue(CrossedNavigationHelper.isValidGroundPos(c.getWorld(), absoluteTo),
                "destination stays clear after corner obstruction");
        c.assertTrue(!c.getWorld().getBlockCollisions(actor, actor.getBoundingBox().contract(0.01))
                        .iterator().hasNext(), "real actor body must remain collision-free at source");
        c.assertTrue(!CrossedNavigationHelper.isEntireTerrainSafeNamedPursuitPath(actor, path, 3),
                "solid lower diagonal corners must never receive a complete BLOCKED route certificate");
        actor.discard();
        c.complete();
    }

    /**
     * Isolate the Goal's real completed-step probe admission boundary. Seed only
     * the completed-step witness and competing budget demand; actual vanilla
     * path searches, live target validation and route installation are unmocked.
     * The separate physical construction/landing fixtures remain unchanged.
     */
    @GameTest(templateName = ARENA, batchId = "w11_completed_step_probe_accounting",
            tickLimit = 25, required = true)
    public void completedStepReservesBothActualSearchesAndRetainsWitnessOnDenial(TestContext c) {
        NamedCrewBuiltStepHeightRetentionGameTests.prepareArena(c);
        BlockPos source = new BlockPos(8, 2, 7);
        BlockPos stand = source.east().up();
        c.setBlockState(stand.down(), Blocks.COBBLESTONE);
        c.setBlockState(new BlockPos(14, 13, 7), Blocks.BEDROCK);
        PlayerEntity player = c.createMockPlayer(GameMode.SURVIVAL);
        player.refreshPositionAndAngles(c.getAbsolute(new Vec3d(14.5, 14, 7.5)), 0, 0);
        player.setInvulnerable(true);
        player.setOnGround(true);
        NamedCrewCrossedEntity named = spawn(c, source, player);
        named.equipStack(net.minecraft.entity.EquipmentSlot.MAINHAND, net.minecraft.item.ItemStack.EMPTY);
        named.equipStack(net.minecraft.entity.EquipmentSlot.OFFHAND, net.minecraft.item.ItemStack.EMPTY);
        var goal = named.getTraversalGoal();
        // Only this fixture calls the real Goal, so no automatic scheduler call
        // can consume a budget or move the actor between the two observations.
        for (var configured : GameTestEntityAccess.configuredGoals(named)) {
            GameTestEntityAccess.removeGoal(named, configured);
        }
        goal.start();
        var counter = (NavigationProbeCounter) named.getNavigation();
        var absoluteStand = c.getAbsolutePos(stand);
        Object budget = newProbeBudget();
        long[] retry = {-1L};
        long[] built = {-1L};
        c.runAtEveryTick(() -> {
            if (c.getTick() < 2L) { return; }
            long now = c.getWorld().getTime();
            long serverTick = c.getWorld().getServer().getOverworld().getTime();
            if (retry[0] >= 0L && now < retry[0]) { return; }
            c.assertTrue(named.isOnGround() && named.isAlive()
                            && named.getTarget() == player && named.isValidLiveTarget(player),
                    "original actor and supported live pursuit target must remain valid");
            if (retry[0] < 0L) {
                // Resolve the authentic objective with a fully occupied temporary
                // budget. This initialization cannot perform any path search.
                Object setupBudget = newProbeBudget();
                c.assertTrue(acquireTestProbe(setupBudget, -1, serverTick, 32),
                        "setup budget must be full");
                withProbeBudget(c, setupBudget, goal::tick);
                var objective = (com.branrod.crossednomad.entity.ai.TraversalObjective)
                        NamedCrewBuiltStepHeightRetentionGameTests.field(goal, "objective");
                c.assertTrue(objective != null && objective.target() == player,
                        "real Goal must resolve the live player objective before seeding the witness");
                built[0] = now;
                setProbeField(goal, "constructionContinuationSource", c.getAbsolutePos(source));
                setProbeField(goal, "constructionContinuationStand", absoluteStand);
                setProbeField(goal, "constructionContinuationObjective", objective);
                setProbeField(goal, "constructionContinuationBuiltAt", now);
                setProbeField(goal, "nextProbeAt", 0L);
                setProbeField(goal, "probeDeniedUntil", 0L);
                c.assertTrue(acquireTestProbe(budget, -1, serverTick, 31),
                        "exactly one probe unit must remain");
                int before = counter.crossedNomad$getPathSearchCount();
                withProbeBudget(c, budget, goal::tick);
                c.assertTrue(counter.crossedNomad$getPathSearchCount() == before,
                        "one remaining unit cannot start either of the two actual vanilla searches");
                c.assertTrue(absoluteStand.equals(NamedCrewBuiltStepHeightRetentionGameTests.field(
                                goal, "constructionContinuationStand"))
                                && Long.valueOf(built[0]).equals(NamedCrewBuiltStepHeightRetentionGameTests.field(
                                goal, "constructionContinuationBuiltAt")),
                        "atomic admission denial must not retire a valid completed-step witness");
                c.assertTrue("UNKNOWN".equals(String.valueOf(NamedCrewBuiltStepHeightRetentionGameTests.field(
                                goal, "lastProbe"))), "denial is not fresh failure evidence");
                c.assertTrue(acquireTestProbe(budget, -2, serverTick, 1),
                        "denial must not spend the remaining unit");
                retry[0] = (Long) NamedCrewBuiltStepHeightRetentionGameTests.field(goal, "probeDeniedUntil");
                c.assertTrue(retry[0] > now && retry[0] <= now + 3L,
                        "existing staggered retry must remain bounded");
                return;
            }
            int before = counter.crossedNomad$getPathSearchCount();
            withProbeBudget(c, budget, goal::tick);
            c.assertTrue(counter.crossedNomad$getPathSearchCount() - before == 2,
                    "admitted objective plus completed-step stand must execute two actual vanilla searches");
            c.assertTrue(Boolean.TRUE.equals(NamedCrewBuiltStepHeightRetentionGameTests.field(
                            goal, "followingConstructionContinuation"))
                            && named.getNavigation().getCurrentPath() != null
                            && named.getNavigation().getCurrentPath().getEnd().getBlockPos().equals(absoluteStand),
                    "admitted retry must preserve and install the real completed-step route");
            c.assertTrue(acquireTestProbe(budget, -3, serverTick, 30),
                    "two actual searches consume exactly two of the 32 units");
            c.assertTrue(!acquireTestProbe(budget, -4, serverTick, 1),
                    "no additional search unit remains after total capacity is charged");
            CrossedNomad.LOGGER.info("W11_COMPLETED_STEP_PROBE_ACCOUNTING denied=0 admitted=2 cap=32 continued=true");
            named.discard();
            c.complete();
        });
    }

    private static Object newProbeBudget() {
        try {
            var constructor = Class.forName("com.branrod.crossednomad.entity.ai.TraversalProbeBudget")
                    .getDeclaredConstructor(int.class);
            constructor.setAccessible(true);
            return constructor.newInstance(32);
        } catch (ReflectiveOperationException failure) {
            throw new AssertionError("Cannot create isolated test probe budget", failure);
        }
    }

    private static boolean acquireTestProbe(Object budget, int actor, long tick, int cost) {
        try {
            var method = budget.getClass().getDeclaredMethod("acquire", int.class, long.class, int.class);
            method.setAccessible(true);
            return (Boolean) method.invoke(budget, actor, tick, cost);
        } catch (ReflectiveOperationException failure) {
            throw new AssertionError("Cannot fill isolated test probe budget", failure);
        }
    }

    @SuppressWarnings("unchecked")
    private static void withProbeBudget(TestContext c, Object budget, Runnable tick) {
        try {
            var field = com.branrod.crossednomad.entity.ai.CrossedTraversalGoal.class
                    .getDeclaredField("PROBE_BUDGETS");
            field.setAccessible(true);
            var budgets = (java.util.Map<Object, Object>) field.get(null);
            Object server = c.getWorld().getServer();
            Object old = budgets.put(server, budget);
            try {
                tick.run();
            } finally {
                if (old == null) { budgets.remove(server); }
                else { budgets.put(server, old); }
            }
        } catch (ReflectiveOperationException failure) {
            throw new AssertionError("Cannot isolate shared probe budget for fixture", failure);
        }
    }

    private static void setProbeField(com.branrod.crossednomad.entity.ai.CrossedTraversalGoal goal,
            String name, Object value) {
        try {
            var field = goal.getClass().getDeclaredField(name);
            field.setAccessible(true);
            field.set(goal, value);
        } catch (ReflectiveOperationException failure) {
            throw new AssertionError("Cannot seed isolated completed-step witness: " + name, failure);
        }
    }

    /**
     * Reduced support-boundary witness from the actual lower-ring trace:
     * the nominal feet cell is unsupported, but a small portion of the
     * footprint still rests on the preceding paid tread. No injected paths,
     * mutation leases, planner calls, or movement after the initial spawn.
     */
    @GameTest(templateName = ARENA, batchId = "w11_supported_tread_boundary_recovery",
            tickLimit = 200, required = true)
    public void namedReacquiresStairFromPhysicalSupportBoundary(TestContext c) {
        NamedCrewBuiltStepHeightRetentionGameTests.prepareArena(c);
        // World-axis offsets, not transformed template coordinates: exact
        // first-node neighborhood captured at tick 680 in run 48466095451.
        BlockPos tread = c.getAbsolutePos(new BlockPos(12,3,6));
        for(int dx=-6;dx<=8;dx++)for(int dz=2;dz<=6;dz++)for(int dy=-1;dy<=5;dy++)
            c.getWorld().setBlockState(tread.add(dx,dy,dz),Blocks.STONE.getDefaultState());
        for(int[] cell:new int[][]{{0,-2,1},{0,-1,0},{-1,0,0},{-1,1,1},
                {0,2,1},{1,3,1},{2,4,1},{3,5,1}}){
            c.getWorld().setBlockState(tread.add(cell[0],cell[1],cell[2]),Blocks.COBBLESTONE.getDefaultState());
        }
        PlayerEntity runner=c.createMockPlayer(GameMode.SURVIVAL);
        runner.refreshPositionAndAngles(Vec3d.ofBottomCenter(tread.add(3,6,3)),0,0);
        runner.setInvulnerable(true);
        runner.setOnGround(true);
        NamedCrewCrossedEntity mob=spawn(c,new BlockPos(12,3,6),runner);
        mob.refreshPositionAndAngles(new Vec3d(tread.getX()+0.626833033,
                tread.getY(),tread.getZ()+1.2614868748),180,0);
        var original=mob.getUuid();
        c.assertTrue(mob.getBlockPos().equals(tread.add(0,0,1))
                        && c.getWorld().getBlockState(mob.getBlockPos().down()).isAir()
                        && NamedCrewBuiltStepHeightRetentionGameTests.hasFootSupport(c,mob)
                        && !NamedCrewBuiltStepHeightRetentionGameTests.insideSolid(c,mob),
                "INVALID_TREAD_WITNESS initial physical overlap missing");
        Path observed=com.branrod.crossednomad.util.CrossedNaturalPathProbe.findFreshPathTo(mob,runner,1);
        CrossedNomad.LOGGER.info("TREAD_INITIAL_NATIVE exists={} reaches={} nodes={} first={} firstType={} safe={}",
                observed!=null,observed!=null&&observed.reachesTarget(),observed==null?-1:observed.getLength(),
                observed==null||observed.getLength()==0?"none":observed.getNode(0).getBlockPos(),
                observed==null||observed.getLength()==0?"none":observed.getNode(0).type,
                observed!=null&&CrossedNavigationHelper.isEntireTerrainSafeNamedPursuitPath(mob,observed,mob.getMaximumPlannedDrop()));
        c.assertTrue(observed!=null&&observed.reachesTarget()&&observed.getLength()>1
                        && observed.getNode(0).getBlockPos().equals(tread)
                        && observed.getNode(0).type==PathNodeType.BLOCKED
                        && !CrossedNavigationHelper.isEntireTerrainSafeNamedPursuitPath(
                                mob,observed,mob.getMaximumPlannedDrop()),
                "INVALID_TREAD_WITNESS expected actual rejected reaching route");
        CrossedNomad.LOGGER.info("TREAD_BOUNDARY_WITNESS actor={} support={} first={} type={} nodes={}",
                mob.getPos(),tread,observed.getNode(0).getBlockPos(),observed.getNode(0).type,observed.getLength());
        Vec3d[] last={mob.getPos(),runner.getPos()};
        double[] travel={0};
        int[] centered={-1};
        c.runAtEveryTick(()->{
            int tick=(int)c.getTick();
            runner.move(MovementType.SELF,new Vec3d(tick%40<20?0.03:-0.03,-0.08,0));
            travel[0]+=runner.getPos().distanceTo(last[1]);
            c.assertTrue(mob.isAlive()&&mob.getUuid().equals(original)&&mob.getTarget()==runner
                    &&runner.isAlive()&&runner.isOnGround()
                    &&mob.getPos().distanceTo(last[0])<=1.15
                    &&!NamedCrewBuiltStepHeightRetentionGameTests.insideSolid(c,mob),
                    "INVALID_TREAD_PHYSICS tick="+tick);
            last[0]=mob.getPos();last[1]=runner.getPos();
            if(centered[0]<0&&mob.isOnGround()&&mob.getBlockPos().equals(tread)
                    &&NamedCrewBuiltStepHeightRetentionGameTests.hasFootSupport(c,mob))
                centered[0]=tick;
            if(tick%10==0)CrossedNomad.LOGGER.info("TREAD_BOUNDARY_TRACE tick={} pos={} grounded={} centerTick={} goal={}",
                    tick,c.getRelative(mob.getPos()),mob.isOnGround(),centered[0],mob.getTraversalGoal().getDebugStateKey());
            if(tick>=30&&mob.isOnGround()&&mob.getY()>=runner.getY()-0.05&&mob.distanceTo(runner)<=6.0){
                c.assertTrue(centered[0]>=0&&travel[0]>=0.8
                        &&mob.getTraversalGoal().getConstructionStarts()==0
                        &&mob.getTraversalGoal().getBreachStarts()==0,
                        "TREAD_BOUNDARY_INVALID_SUCCESS no natural tread continuation");
                CrossedNomad.LOGGER.info("TREAD_BOUNDARY_PASS tick={} centerTick={} runnerTravel={}",tick,centered[0],travel[0]);
                mob.discard();runner.discard();c.complete();return;
            }
            if(tick>=170)c.throwGameTestException("TREAD_BOUNDARY_RED centered="+centered[0]+" pos="
                    +c.getRelative(mob.getPos())+" probes="+mob.getTraversalGoal().getFreshProbeCount());
        });
    }

    @GameTest(templateName = ARENA, batchId = "w11_tread_cancel_lost_support",
            tickLimit = 100, required = true)
    public void namedTreadCenterCancelsWhenRealSupportIsLost(TestContext c) {
        runTreadCancellation(c, "support");
    }

    @GameTest(templateName = ARENA, batchId = "w11_tread_cancel_obstruction",
            tickLimit = 100, required = true)
    public void namedTreadCenterCancelsWhenSweptBodyIsObstructed(TestContext c) {
        runTreadCancellation(c, "obstruction");
    }

    @GameTest(templateName = ARENA, batchId = "w11_tread_cancel_foreign_move",
            tickLimit = 100, required = true)
    public void namedTreadCenterDoesNotOverrideForeignMoveOwner(TestContext c) {
        runTreadCancellation(c, "owner");
    }

    @GameTest(templateName = ARENA, batchId = "w11_tread_cancel_pursuit",
            tickLimit = 100, required = true)
    public void namedTreadCenterCancelsWhenLivePursuitChanges(TestContext c) {
        runTreadCancellation(c, "target");
    }

    /** Observe the real short-lived command, never inject a route or center witness. */
    private static boolean treadCenterActive(NamedCrewCrossedEntity mob) {
        try {
            var f=mob.getTraversalGoal().getClass().getDeclaredField("supportedTreadCenter");
            f.setAccessible(true);
            return f.get(mob.getTraversalGoal())!=null;
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Missing tread center observation",e);
        }
    }

    private void runTreadCancellation(TestContext c,String reason) {
        NamedCrewBuiltStepHeightRetentionGameTests.prepareArena(c);
        BlockPos tread=c.getAbsolutePos(new BlockPos(12,3,6));
        for(int dx=-6;dx<=8;dx++)for(int dz=2;dz<=6;dz++)for(int dy=-1;dy<=5;dy++)
            c.getWorld().setBlockState(tread.add(dx,dy,dz),Blocks.STONE.getDefaultState());
        for(int[] cell:new int[][]{{0,-2,1},{0,-1,0},{-1,0,0},{-1,1,1},
                {0,2,1},{1,3,1},{2,4,1},{3,5,1}})
            c.getWorld().setBlockState(tread.add(cell[0],cell[1],cell[2]),Blocks.COBBLESTONE.getDefaultState());
        PlayerEntity runner=c.createMockPlayer(GameMode.SURVIVAL);
        runner.refreshPositionAndAngles(Vec3d.ofBottomCenter(tread.add(3,6,3)),0,0);
        runner.setInvulnerable(true);runner.setOnGround(true);
        NamedCrewCrossedEntity mob=spawn(c,new BlockPos(12,3,6),runner);
        mob.refreshPositionAndAngles(new Vec3d(tread.getX()+0.626833033,
                tread.getY(),tread.getZ()+1.2614868748),180,0);
        var original=mob.getUuid();
        Path initial=com.branrod.crossednomad.util.CrossedNaturalPathProbe.findFreshPathTo(mob,runner,1);
        c.assertTrue(initial!=null&&initial.reachesTarget()&&initial.getLength()>1
                &&initial.getNode(0).getBlockPos().equals(tread)&&initial.getNode(0).type==PathNodeType.BLOCKED
                &&!CrossedNavigationHelper.isEntireTerrainSafeNamedPursuitPath(mob,initial,mob.getMaximumPlannedDrop())
                &&NamedCrewBuiltStepHeightRetentionGameTests.hasFootSupport(c,mob),
                "INVALID_TREAD_NEGATIVE initial real rejected route missing "+reason);
        int[] interrupted={-1};
        Vec3d[] foreignAim={null};
        var foreign=new net.minecraft.entity.ai.goal.Goal(){
            {setControls(java.util.EnumSet.of(Control.MOVE));}
            @Override public boolean canStart(){return interrupted[0]>=0;}
            @Override public boolean shouldContinue(){return true;}
            @Override public boolean shouldRunEveryTick(){return true;}
            @Override public void start(){
                mob.getNavigation().stop();
                foreignAim[0]=mob.getPos();
            }
            @Override public void tick(){
                if(foreignAim[0]!=null)
                    mob.getMoveControl().moveTo(foreignAim[0].x,foreignAim[0].y,foreignAim[0].z,0.0D);
            }
        };
        PlayerEntity replacement=reason.equals("target")?c.createMockPlayer(GameMode.SURVIVAL):null;
        if(replacement!=null){
            replacement.refreshPositionAndAngles(Vec3d.ofBottomCenter(tread.add(5,6,3)),0,0);
            replacement.setInvulnerable(true);replacement.setOnGround(true);
        }
        c.runAtEveryTick(()->{
            int tick=(int)c.getTick();
            runner.move(MovementType.SELF,new Vec3d(tick%40<20?0.03:-0.03,-0.08,0));
            c.assertTrue(mob.isAlive()&&mob.getUuid().equals(original)
                    &&!NamedCrewBuiltStepHeightRetentionGameTests.insideSolid(c,mob),
                    "INVALID_TREAD_NEGATIVE actor identity or collision "+reason+" tick="+tick);
            if(interrupted[0]<0){
                if(!treadCenterActive(mob)){
                    if(tick>=65)c.throwGameTestException("INVALID_TREAD_NEGATIVE no real active centering "+reason);
                    return;
                }
                // The Goal may already have crossed the floored-cell boundary in the
                // same entity tick that issued the first MOVE command. Observe the
                // still-incomplete physical centering, not the previous cell index.
                Vec3d aim=Vec3d.ofBottomCenter(tread);
                var issued=(com.branrod.crossednomad.mixin.MoveControlAccessor)mob.getMoveControl();
                boolean supported=NamedCrewBuiltStepHeightRetentionGameTests.hasFootSupport(c,mob);
                CrossedNomad.LOGGER.info("TREAD_NEGATIVE_WITNESS reason={} tick={} pos={} stand={} grounded={} support={} distance={} move={},{},{} speed={}",
                        reason,tick,mob.getPos(),tread,mob.isOnGround(),supported,mob.getPos().distanceTo(aim),
                        issued.crossedNomad$getTargetX(),issued.crossedNomad$getTargetY(),
                        issued.crossedNomad$getTargetZ(),issued.crossedNomad$getSpeed());
                c.assertTrue(supported&&Math.abs(mob.getY()-aim.y)<=0.05
                        &&mob.getPos().squaredDistanceTo(aim)>0.25*0.25
                        &&issued.crossedNomad$getTargetX()==aim.x&&issued.crossedNomad$getTargetY()==aim.y
                        &&issued.crossedNomad$getTargetZ()==aim.z&&issued.crossedNomad$getSpeed()>0,
                        "INVALID_TREAD_NEGATIVE not an unfinished physically supported MOVE "+reason);
                interrupted[0]=tick;
                switch(reason){
                    case "support" -> c.getWorld().setBlockState(tread.down(),Blocks.AIR.getDefaultState());
                    case "obstruction" -> {
                        c.getWorld().setBlockState(tread,Blocks.OAK_FENCE.getDefaultState());
                        var swept=mob.getBoundingBox().contract(0.01D).stretch(
                                aim.x-mob.getX(),0,aim.z-mob.getZ());
                        c.assertTrue(!NamedCrewBuiltStepHeightRetentionGameTests.insideSolid(c,mob)
                                &&c.getWorld().getBlockCollisions(mob,swept).iterator().hasNext(),
                                "INVALID_TREAD_NEGATIVE obstruction must intersect only future sweep");
                    }
                    case "owner" -> GameTestEntityAccess.addGoal(mob,0,foreign);
                    case "target" -> mob.setTarget(replacement);
                    default -> throw new IllegalArgumentException(reason);
                }
                CrossedNomad.LOGGER.info("TREAD_NEGATIVE_ARMED reason={} tick={} pos={}",reason,tick,mob.getPos());
                return;
            }
            if(tick<interrupted[0]+4)return;
            c.assertTrue(!treadCenterActive(mob),"TREAD_NEGATIVE_RED stale centering "+reason);
            var move=(com.branrod.crossednomad.mixin.MoveControlAccessor)mob.getMoveControl();
            Vec3d center=Vec3d.ofBottomCenter(tread);
            c.assertTrue(move.crossedNomad$getSpeed()==0.0D
                    ||move.crossedNomad$getTargetX()!=center.x||move.crossedNomad$getTargetY()!=center.y
                    ||move.crossedNomad$getTargetZ()!=center.z,
                    "TREAD_NEGATIVE_RED stale powered tread command "+reason);
            if(reason.equals("owner")){
                c.assertTrue(foreignAim[0]!=null&&GameTestEntityAccess.runningMoveGoals(mob).equals(List.of(foreign))
                        &&move.crossedNomad$getTargetX()==foreignAim[0].x
                        &&move.crossedNomad$getTargetZ()==foreignAim[0].z,
                        "TREAD_NEGATIVE_RED foreign MOVE owner displaced");
            }
            if(reason.equals("target"))c.assertTrue(mob.getTarget()==replacement,
                    "TREAD_NEGATIVE_RED old pursuit restored");
            c.assertTrue(mob.getTraversalGoal().getConstructionStarts()==0
                    &&mob.getTraversalGoal().getBreachStarts()==0,
                    "TREAD_NEGATIVE_RED centering created mutation authority "+reason);
            CrossedNomad.LOGGER.info("TREAD_NEGATIVE_PASS reason={} interrupted={} tick={} pos={}",reason,interrupted[0],tick,mob.getPos());
            mob.discard();runner.discard();if(replacement!=null)replacement.discard();c.complete();
        });
    }

    @GameTest(templateName = ARENA, batchId = "w11_native_registry_provider_equivalence",
            tickLimit = 100, required = true)
    @SuppressWarnings("unchecked")
    public void nativePathRegistryFastPathPreservesLiveProviders(TestContext c) throws Exception {
        // A new isolated corridor; no registration survives this synchronous
        // observation, even if a test assertion fails.
        for(int x=1;x<=16;x++) for(int z=1;z<=5;z++){
            c.setBlockState(new BlockPos(x,1,z),Blocks.STONE);
            for(int y=2;y<=5;y++) c.setBlockState(new BlockPos(x,y,z),
                    z==3&&x>=2&&x<=15?Blocks.AIR:Blocks.BEDROCK);
        }
        var block=Blocks.SHORT_GRASS;
        BlockPos plant=c.getAbsolutePos(new BlockPos(8,2,3));
        c.setBlockState(new BlockPos(8,2,3),block);
        PlayerEntity runner=c.createMockPlayer(GameMode.SURVIVAL);
        runner.refreshPositionAndAngles(c.getAbsolute(new Vec3d(13.5,2,3.5)),0,0);
        runner.setOnGround(true);
        NamedCrewCrossedEntity mob=spawn(c,new BlockPos(3,2,3),runner);
        var registry=net.fabricmc.fabric.api.registry.LandPathNodeTypesRegistry.class;
        var field=registry.getDeclaredField("NODE_TYPES");
        field.setAccessible(true);
        var map=(java.util.Map<net.minecraft.block.Block,
                net.fabricmc.fabric.api.registry.LandPathNodeTypesRegistry.PathNodeTypeProvider>)field.get(null);
        var original=map.get(block);
        try {
            if(original!=null)throw new IllegalStateException("unexpected preexisting short-grass provider in isolated fixture");
            c.assertTrue(net.fabricmc.fabric.api.registry.LandPathNodeTypesRegistry.getPathNodeTypeProvider(block)==null,
                    "absent provider must remain absent");
            Path before=com.branrod.crossednomad.util.CrossedNaturalPathProbe.findFreshPathTo(mob,runner,1);
            c.assertTrue(before!=null&&before.reachesTarget(),"real open native corridor must be reachable");
            int[] calls={0,0};
            net.fabricmc.fabric.api.registry.LandPathNodeTypesRegistry.DynamicPathNodeTypeProvider dynamic=
                    (state,world,pos,neighbor)->{
                        if(pos.equals(plant))calls[neighbor?1:0]++;
                        return null; // exactly the original vanilla result, not a path override
                    };
            net.fabricmc.fabric.api.registry.LandPathNodeTypesRegistry.registerDynamic(block,dynamic);
            c.assertTrue(net.fabricmc.fabric.api.registry.LandPathNodeTypesRegistry.getPathNodeTypeProvider(block)==dynamic,
                    "dynamic registration must become immediately visible");
            Path after=com.branrod.crossednomad.util.CrossedNaturalPathProbe.findFreshPathTo(mob,runner,1);
            c.assertTrue(after!=null&&after.reachesTarget()&&after.getLength()==before.getLength(),
                    "null custom result must preserve actual native route");
            for(int i=0;i<before.getLength();i++){
                c.assertTrue(before.getNode(i).getBlockPos().equals(after.getNode(i).getBlockPos()),
                        "native waypoint mismatch at "+i);
            }
            c.assertTrue(calls[0]+calls[1]>0,"actual native search must invoke the registered dynamic provider");
            net.fabricmc.fabric.api.registry.LandPathNodeTypesRegistry.register(block,
                    (state,neighbor)->neighbor?PathNodeType.DANGER_OTHER:PathNodeType.DAMAGE_OTHER);
            c.assertTrue(net.fabricmc.fabric.api.registry.LandPathNodeTypesRegistry.getPathNodeType(
                    c.getWorld().getBlockState(plant),c.getWorld(),plant,false)==PathNodeType.DAMAGE_OTHER
                    &&net.fabricmc.fabric.api.registry.LandPathNodeTypesRegistry.getPathNodeType(
                    c.getWorld().getBlockState(plant),c.getWorld(),plant,true)==PathNodeType.DANGER_OTHER,
                    "provider replacement and direct/neighbor distinction must remain live");
            CrossedNomad.LOGGER.info("NATIVE_REGISTRY_EQUIVALENCE nodes={} dynamicDirect={} dynamicNeighbor={} providers={}",
                    before.getLength(),calls[0],calls[1],map.size());
        }finally{
            if(original==null)map.remove(block);else map.put(block,original);
            mob.discard();runner.discard();
        }
        c.complete();
    }

    /** A genuine two-rise remnant, analogous to a stalled W11 wall actor.
     * The already-built supports are initial terrain, not counted as new work.
     * No direct planner/executor calls or injected route/claim/witness. */
    @GameTest(templateName = ARENA, batchId = "w11_second_rise_autonomous_continuation",
            tickLimit = 520, required = true)
    public void namedContinuesFromRealSecondRiseTowardDistantMovingRunner(TestContext c) {
        for (int x=1;x<=30;x++) for(int z=1;z<=13;z++) {
            c.setBlockState(new BlockPos(x,1,z),Blocks.STONE);
            for(int y=2;y<=10;y++) c.setBlockState(new BlockPos(x,y,z),Blocks.AIR);
        }
        for(int x=8;x<=30;x++)for(int z=2;z<=12;z++)for(int y=2;y<=8;y++)
            c.setBlockState(new BlockPos(x,y,z),Blocks.STONE);
        BlockPos first=new BlockPos(7,2,4), second=new BlockPos(7,3,5);
        c.setBlockState(first,Blocks.COBBLESTONE);c.setBlockState(second,Blocks.COBBLESTONE);
        PlayerEntity player=c.createMockPlayer(GameMode.SURVIVAL);
        player.refreshPositionAndAngles(c.getAbsolute(new Vec3d(24.5,9,9.5)),0,0);
        player.setInvulnerable(true);player.setOnGround(true);
        NamedCrewCrossedEntity builder=spawn(c,second.up(),player);
        NamedCrewCrossedEntity follower=spawn(c,new BlockPos(6,2,4),player);
        NamedCrewCrossedEntity secondFollower=spawn(c,new BlockPos(6,2,6),player);
        List<NamedCrewCrossedEntity> actors=List.of(builder,follower,secondFollower);
        var ids=actors.stream().map(NamedCrewCrossedEntity::getUuid).toList();
        Vec3d[] previous=actors.stream().map(NamedCrewCrossedEntity::getPos).toArray(Vec3d[]::new);
        int[] initialMaterials=actors.stream().mapToInt(NamedCrewCrossedEntity::getBuildBlocksAvailable).toArray();
        int[] reached={-1,-1,-1};int[] firstRise={-1,-1,-1,-1,-1};
        double[] travel={0};Vec3d[] lastPlayer={player.getPos()};
        final int thirdY=c.getAbsolutePos(second.up(2)).getY(),upperY=c.getAbsolutePos(new BlockPos(8,9,9)).getY();
        c.assertTrue(NamedCrewBuiltStepHeightRetentionGameTests.hasFootSupport(c,builder)
                && builder.isOnGround() && builder.getBlockPos().equals(c.getAbsolutePos(second.up())),
                "INVALID_SECOND_RISE no real starting support");
        c.runAtEveryTick(()->{
            int tick=(int)c.getTick();
            player.move(MovementType.SELF,new Vec3d(tick%64<32?0.13:-0.13,-0.08,0));
            travel[0]+=player.getPos().distanceTo(lastPlayer[0]);lastPlayer[0]=player.getPos();
            c.assertTrue(player.isOnGround()&&player.isAlive(),"runner lost physical deck");
            for(int i=0;i<actors.size();i++){
                var mob=actors.get(i);
                c.assertTrue(mob.isAlive()&&mob.getUuid().equals(ids.get(i))&&mob.getTarget()==player,
                        "second-rise actor identity or target changed");
                c.assertTrue(mob.getPos().distanceTo(previous[i])<=1.15
                        &&!NamedCrewBuiltStepHeightRetentionGameTests.insideSolid(c,mob),
                        "second-rise nonphysical displacement or collision "+i+" tick="+tick);
                previous[i]=mob.getPos();
                var local=c.getRelative(mob.getPos());
                boolean supported=mob.isOnGround()&&NamedCrewBuiltStepHeightRetentionGameTests.hasFootSupport(c,mob);
                if(supported&&i==0) for(int k=0;k<firstRise.length;k++)
                    if(firstRise[k]<0&&mob.getY()>=thirdY+k-.1){
                        firstRise[k]=tick;
                        CrossedNomad.LOGGER.info("SECOND_RISE_ADVANCE tick={} height={} pos={} goal={}",tick,k+3,local,mob.getTraversalGoal().getDebugStateKey());
                    }
                if(supported&&mob.getY()>=upperY-.1&&local.x>=8&&local.x<=30&&local.z>=2&&local.z<=13
                        &&mob.squaredDistanceTo(player)<=100&&reached[i]<0) reached[i]=tick;
            }
            if(tick%40==0) CrossedNomad.LOGGER.info("SECOND_RISE_TRACE tick={} builder={} runner={} path={} goal={}",tick,
                    c.getRelative(builder.getPos()),c.getRelative(player.getPos()),builder.getNavigation().getCurrentPath(),
                    builder.getTraversalGoal().getDebugStateKey());
            if(reached[0]>=0){
                int spent=0;for(int i=0;i<actors.size();i++)spent+=initialMaterials[i]-actors.get(i).getBuildBlocksAvailable();
                int newSupports=0;
                for(int x=1;x<=30;x++)for(int z=1;z<=13;z++)for(int y=2;y<=8;y++){
                    BlockPos pos=new BlockPos(x,y,z);
                    if(!pos.equals(first)&&!pos.equals(second)&&c.getWorld().getBlockState(c.getAbsolutePos(pos)).isOf(Blocks.COBBLESTONE))
                        newSupports++;
                }
                c.assertTrue(spent>=1&&newSupports>=1&&firstRise[0]>=0&&travel[0]>=3,
                        "second-rise arrival requires real new paid support and moving runner");
                CrossedNomad.LOGGER.info("SECOND_RISE_PASS tick={} reached={} rises={} spent={} supports={}",tick,
                        java.util.Arrays.toString(reached),java.util.Arrays.toString(firstRise),spent,newSupports);
                actors.forEach(NamedCrewCrossedEntity::discard);player.discard();c.complete();
            }else if(tick>=480){
                c.throwGameTestException("SECOND_RISE_RED original builder stalled; rises="+java.util.Arrays.toString(firstRise)
                        +" reached="+java.util.Arrays.toString(reached)+" pos="+c.getRelative(builder.getPos())
                        +" goal="+builder.getTraversalGoal().getDebugStateKey()+" supports="+lowerCobble(c));
            }
        });
    }

    /** The same real second-rise scene, but require all three original actors to follow through.
     * The previously qualified builder-only regression remains unchanged. */
    @GameTest(templateName = ARENA, batchId = "w11_second_rise_crowd_continuation",
            tickLimit = 520, required = true)
    public void namedAllThreeContinueFromRealSecondRiseTowardDistantMovingRunner(TestContext c) {
        for (int x=1;x<=30;x++) for(int z=1;z<=13;z++) {
            c.setBlockState(new BlockPos(x,1,z),Blocks.STONE);
            for(int y=2;y<=10;y++) c.setBlockState(new BlockPos(x,y,z),Blocks.AIR);
        }
        for(int x=8;x<=30;x++)for(int z=2;z<=12;z++)for(int y=2;y<=8;y++)
            c.setBlockState(new BlockPos(x,y,z),Blocks.STONE);
        BlockPos first=new BlockPos(7,2,4), second=new BlockPos(7,3,5);
        c.setBlockState(first,Blocks.COBBLESTONE);c.setBlockState(second,Blocks.COBBLESTONE);
        PlayerEntity player=c.createMockPlayer(GameMode.SURVIVAL);
        player.refreshPositionAndAngles(c.getAbsolute(new Vec3d(24.5,9,9.5)),0,0);
        player.setInvulnerable(true);player.setOnGround(true);
        NamedCrewCrossedEntity builder=spawn(c,second.up(),player);
        NamedCrewCrossedEntity follower=spawn(c,new BlockPos(6,2,4),player);
        NamedCrewCrossedEntity secondFollower=spawn(c,new BlockPos(6,2,6),player);
        List<NamedCrewCrossedEntity> actors=List.of(builder,follower,secondFollower);
        var ids=actors.stream().map(NamedCrewCrossedEntity::getUuid).toList();
        Vec3d[] previous=actors.stream().map(NamedCrewCrossedEntity::getPos).toArray(Vec3d[]::new);
        int[] initialMaterials=actors.stream().mapToInt(NamedCrewCrossedEntity::getBuildBlocksAvailable).toArray();
        int[] reached={-1,-1,-1};int[] firstRise={-1,-1,-1,-1,-1};
        int[] maxGroundY={Integer.MIN_VALUE,Integer.MIN_VALUE,Integer.MIN_VALUE};
        boolean[] loggedNear={false,false,false};
        var followedPaid=java.util.List.of(new java.util.HashSet<BlockPos>(),new java.util.HashSet<BlockPos>(),new java.util.HashSet<BlockPos>());
        double[] travel={0};Vec3d[] lastPlayer={player.getPos()};
        final int thirdY=c.getAbsolutePos(second.up(2)).getY(),upperY=c.getAbsolutePos(new BlockPos(8,9,9)).getY();
        c.assertTrue(NamedCrewBuiltStepHeightRetentionGameTests.hasFootSupport(c,builder)
                && builder.isOnGround() && builder.getBlockPos().equals(c.getAbsolutePos(second.up())),
                "INVALID_SECOND_RISE no real starting support");
        c.runAtEveryTick(()->{
            int tick=(int)c.getTick();
            player.move(MovementType.SELF,new Vec3d(tick%64<32?0.13:-0.13,-0.08,0));
            travel[0]+=player.getPos().distanceTo(lastPlayer[0]);lastPlayer[0]=player.getPos();
            c.assertTrue(player.isOnGround()&&player.isAlive(),"runner lost physical deck");
            for(int i=0;i<actors.size();i++){
                var mob=actors.get(i);
                c.assertTrue(mob.isAlive()&&mob.getUuid().equals(ids.get(i))&&mob.getTarget()==player,
                        "second-rise actor identity or target changed");
                c.assertTrue(mob.getPos().distanceTo(previous[i])<=1.15
                        &&!NamedCrewBuiltStepHeightRetentionGameTests.insideSolid(c,mob),
                        "second-rise nonphysical displacement or collision "+i+" tick="+tick);
                previous[i]=mob.getPos();
                var local=c.getRelative(mob.getPos());
                boolean supported=mob.isOnGround()&&NamedCrewBuiltStepHeightRetentionGameTests.hasFootSupport(c,mob);
                if(supported){
                    maxGroundY[i]=Math.max(maxGroundY[i],(int)Math.floor(local.y+0.01));
                    BlockPos foot=mob.getBlockPos().down();
                    if(c.getWorld().getBlockState(foot).isOf(Blocks.COBBLESTONE)
                            &&!foot.equals(c.getAbsolutePos(first))&&!foot.equals(c.getAbsolutePos(second))) followedPaid.get(i).add(foot.toImmutable());
                }
                if(supported&&i==0) for(int k=0;k<firstRise.length;k++)
                    if(firstRise[k]<0&&mob.getY()>=thirdY+k-.1){
                        firstRise[k]=tick;
                        CrossedNomad.LOGGER.info("SECOND_RISE_CREW_ADVANCE tick={} height={} pos={} goal={}",tick,k+3,local,mob.getTraversalGoal().getDebugStateKey());
                    }
                if(supported&&mob.getY()>=upperY-.1&&local.x>=8&&local.x<=30&&local.z>=2&&local.z<=13
                        &&mob.squaredDistanceTo(player)<=100&&reached[i]<0) reached[i]=tick;
            }
            for(int i=0;i<actors.size();i++){
                var member=actors.get(i);
                if(reached[i]>=0&&!loggedNear[i]){
                    loggedNear[i]=true;
                    CrossedNomad.LOGGER.info("SECOND_RISE_CREW_ARRIVAL actor={} tick={} paidFootCells={}",i,reached[i],followedPaid.get(i));
                }
                if(tick%40==0) CrossedNomad.LOGGER.info("SECOND_RISE_CREW_TRACE tick={} actor={} pos={} runner={} ground={} maxY={} paidFootCells={} material={} goal={}",tick,i,c.getRelative(member.getPos()),c.getRelative(player.getPos()),member.isOnGround(),maxGroundY[i],followedPaid.get(i),member.getBuildBlocksAvailable(),member.getTraversalGoal().getDebugStateKey());
            }
            if(reached[0]>=0&&reached[1]>=0&&reached[2]>=0){
                int spent=0;for(int i=0;i<actors.size();i++)spent+=initialMaterials[i]-actors.get(i).getBuildBlocksAvailable();
                int newSupports=0;
                for(int x=1;x<=30;x++)for(int z=1;z<=13;z++)for(int y=2;y<=8;y++){
                    BlockPos pos=new BlockPos(x,y,z);
                    if(!pos.equals(first)&&!pos.equals(second)&&c.getWorld().getBlockState(c.getAbsolutePos(pos)).isOf(Blocks.COBBLESTONE))
                        newSupports++;
                }
                c.assertTrue(spent>=1&&newSupports>=1&&firstRise[0]>=0&&travel[0]>=3 && followedPaid.stream().allMatch(cells->!cells.isEmpty()),
                        "second-rise arrival requires real new paid support and moving runner");
                CrossedNomad.LOGGER.info("SECOND_RISE_CREW_PASS tick={} reached={} rises={} spent={} supports={}",tick,
                        java.util.Arrays.toString(reached),java.util.Arrays.toString(firstRise),spent,newSupports);
                actors.forEach(NamedCrewCrossedEntity::discard);player.discard();c.complete();
            }else if(tick>=480){
                c.throwGameTestException("SECOND_RISE_CREW_RED incomplete original crew pursuit; maxGroundY="+java.util.Arrays.toString(maxGroundY)+" paidFootCells="+followedPaid+" rises="+java.util.Arrays.toString(firstRise)
                        +" reached="+java.util.Arrays.toString(reached)+" pos="+c.getRelative(builder.getPos())
                        +" goal="+builder.getTraversalGoal().getDebugStateKey()+" supports="+lowerCobble(c));
            }
        });
    }

    /**
     * Corner-specific arbitration witness, not a replay ban. The remnant is
     * initial real terrain, not work attributed to the new actor. A RED
     * requires a real same-tick admitted full front-wall certificate AND
     * a separately committed standalone downward replay with a lower
     * physical landing. A fall alone or a missing certificate is not RED.
     */
    @GameTest(templateName = ARENA, batchId = "w11_corner_replay_upward_alternative",
            tickLimit = 360, required = true)
    public void namedCornerReplayDoesNotDiscardAdmittedFullUpwardAlternative(TestContext c) {
        for (int x = 1; x <= 30; x++) for (int z = 1; z <= 14; z++) {
            c.setBlockState(new BlockPos(x, 1, z), Blocks.STONE);
            for (int y = 2; y <= 10; y++) c.setBlockState(new BlockPos(x, y, z), Blocks.AIR);
        }
        // Side boundary is open, as at the observed W11 x18/z-15
        // corner. The earlier tread is inward; do not assume that a
        // staircase reversal through that tread's headroom is legal.
        for (int x = 8; x <= 30; x++) for (int z = 3; z <= 13; z++)
            for (int y = 2; y <= 8; y++) c.setBlockState(new BlockPos(x, y, z), Blocks.STONE);
        BlockPos first = new BlockPos(7, 2, 4), second = new BlockPos(7, 3, 3);
        c.setBlockState(first, Blocks.COBBLESTONE);
        c.setBlockState(second, Blocks.COBBLESTONE);
        PlayerEntity runner = c.createMockPlayer(GameMode.SURVIVAL);
        runner.refreshPositionAndAngles(c.getAbsolute(new Vec3d(25.5, 9, 10.5)), 0, 0);
        runner.setInvulnerable(true);
        runner.setOnGround(true);
        NamedCrewCrossedEntity actor = spawn(c, second.up(), runner);
        actor.refreshPositionAndAngles(c.getAbsolute(new Vec3d(7.467006976144194, 4, 3.142149286278835)), -90, 0);
        actor.setOnGround(true);
        actor.addCommandTag("crossed_nomad.terrain_debug");
        UUID actorId = actor.getUuid(), targetId = runner.getUuid();
        int material = actor.getBuildBlocksAvailable();
        BlockPos initialStand = c.getAbsolutePos(second.up());
        var goal = actor.getTraversalGoal();
        goal.p43EnableGameTestEvents();
        c.assertTrue(actor.getBlockPos().equals(initialStand) && actor.isOnGround()
                && NamedCrewBuiltStepHeightRetentionGameTests.hasFootSupport(c, actor)
                && !NamedCrewBuiltStepHeightRetentionGameTests.insideSolid(c, actor),
                "CORNER_REPLAY_FIXTURE_INVALID: no real initial supported second rise");
        Vec3d[] previous = {actor.getPos(), runner.getPos()};
        boolean[] previousGround = {true}, previousReplay = {false};
        int[] proofCount = {0}, replayCount = {0}, competingAt = {-1};
        BlockPos[] descentLaunch = {null}, descentLanding = {null}, decisionTarget = {null};
        double[] travel = {0};
        c.runAtEveryTick(() -> {
            int tick = (int) c.getTick();
            c.assertTrue(actor.isAlive() && actor.getUuid().equals(actorId)
                    && runner.isAlive() && runner.getUuid().equals(targetId)
                    && actor.getTarget() == runner && runner.isOnGround()
                    && actor.getPos().distanceTo(previous[0]) <= 1.15
                    && !NamedCrewBuiltStepHeightRetentionGameTests.insideSolid(c, actor),
                    "CORNER_REPLAY_FIXTURE_INVALID: physical actor or target continuity lost");
            c.assertTrue(c.getWorld().getBlockState(c.getAbsolutePos(first)).isOf(Blocks.COBBLESTONE)
                    && c.getWorld().getBlockState(c.getAbsolutePos(second)).isOf(Blocks.COBBLESTONE),
                    "initial remnant must remain unchanged");
            boolean admittedProof = false;
            long freshAt = (Long) NamedCrewBuiltStepHeightRetentionGameTests.field(goal, "lastFreshProbeAt");
            for (var e : goal.p43DrainGameTestEvents()) {
                if ("RESULT".equals(e.get("type")) && "FRONT_WALL".equals(e.get("site"))
                        && ((Number)e.get("expandedNodes")).longValue() >= 0) {
                    proofCount[0]++;
                    if (((Number)e.get("serverTick")).longValue() == freshAt) admittedProof = true;
                    CrossedNomad.LOGGER.info("CORNER_REPLAY_CERT tick={} event={} actor={} runner={}",
                            tick, e, actor.getPos(), runner.getPos());
                }
            }
            Object replay = NamedCrewBuiltStepHeightRetentionGameTests.field(goal, "parkourReplay");
            Object link = cornerReplayRead(replay, "activeLink", true);
            boolean replayActive = Boolean.TRUE.equals(cornerReplayRead(replay, "isActive", true));
            Object commitment = NamedCrewBuiltStepHeightRetentionGameTests.field(goal, "parkourRoute");
            List<?> hops = (List<?>) cornerReplayRead(commitment, "hops", false);
            BlockPos predicted = (BlockPos) cornerReplayRead(commitment, "plannedTarget", false);
            BlockPos frontWitness = (BlockPos) NamedCrewBuiltStepHeightRetentionGameTests.field(goal, "frontWallWitnessStand");
            var objective = (com.branrod.crossednomad.entity.ai.TraversalObjective)
                    NamedCrewBuiltStepHeightRetentionGameTests.field(goal, "objective");
            if (replayActive && !previousReplay[0] && link != null) {
                replayCount[0]++;
                BlockPos launch = NamedCrewBuiltStepHeightRetentionGameTests.actionPos(link, "launch");
                BlockPos landing = NamedCrewBuiltStepHeightRetentionGameTests.actionPos(link, "landing");
                boolean autonomous = Boolean.TRUE.equals(NamedCrewBuiltStepHeightRetentionGameTests.field(goal, "activeParkourAutonomous"));
                CrossedNomad.LOGGER.info("CORNER_REPLAY_CHOICE tick={} launch={} landing={} predicted={} live={} hops={} auto={} proof={} witness={} state={}",
                        tick, launch, landing, predicted, runner.getBlockPos(), hops, autonomous,
                        admittedProof, frontWitness, goal.getDebugStateKey());
                if (competingAt[0] < 0 && autonomous && hops.size() == 1 && admittedProof
                        && previousGround[0] && BlockPos.ofFloored(previous[0]).equals(initialStand)
                        && initialStand.equals(frontWitness) && initialStand.equals(launch)
                        && landing.getY() < launch.getY()
                        && predicted != null && predicted.getY() >= launch.getY()
                        && objective != null && objective.target() == runner
                        && runner.getBlockPos().equals(objective.position())
                        && runner.getBlockY() > launch.getY()
                        && actor.getBuildBlocksAvailable() == material
                        && NamedCrewBuiltStepHeightRetentionGameTests.field(goal, "pendingAction") == null
                        && NamedCrewBuiltStepHeightRetentionGameTests.field(goal, "constructionContinuationStand") == null
                        && NamedCrewBuiltStepHeightRetentionGameTests.field(goal, "v3Route") == null) {
                    competingAt[0] = tick;
                    descentLaunch[0] = launch;
                    descentLanding[0] = landing;
                    decisionTarget[0] = runner.getBlockPos().toImmutable();
                }
            }
            if (competingAt[0] >= 0 && tick > competingAt[0] && actor.isOnGround()
                    && NamedCrewBuiltStepHeightRetentionGameTests.hasFootSupport(c, actor)
                    && actor.getBlockPos().equals(descentLanding[0])
                    && actor.getY() < descentLaunch[0].getY() - .1
                    && actor.getBuildBlocksAvailable() == material
                    && runner.getBlockPos().getSquaredDistance(decisionTarget[0]) <= 49
                    && runner.getBlockY() == decisionTarget[0].getY()) {
                c.throwGameTestException("CORNER_REPLAY_RED: same-tick admitted full upward proof lost to "
                        + "standalone lower replay; selected=" + competingAt[0] + " touchdown=" + tick
                        + " launch=" + descentLaunch[0] + " landing=" + descentLanding[0]);
            }
            if (competingAt[0] < 0 && proofCount[0] > 0 && actor.isOnGround()
                    && actor.getY() >= initialStand.getY() + .9
                    && c.getWorld().getBlockState(actor.getBlockPos().down()).isOf(Blocks.COBBLESTONE)
                    && actor.getBuildBlocksAvailable() < material && travel[0] >= .5) {
                CrossedNomad.LOGGER.info("CORNER_REPLAY_PASS tick={} realUpper={} proofs={} replays={}",
                        tick, actor.getPos(), proofCount[0], replayCount[0]);
                actor.discard(); runner.discard(); c.complete(); return;
            }
            previous[0] = actor.getPos();
            previousGround[0] = actor.isOnGround();
            previousReplay[0] = replayActive;
            runner.move(MovementType.SELF, new Vec3d(tick % 20 < 10 ? .28D : -.28D, -.08D, 0));
            travel[0] += runner.getPos().distanceTo(previous[1]);
            previous[1] = runner.getPos();
            if (tick % 10 == 0) CrossedNomad.LOGGER.info(
                    "CORNER_REPLAY_TRACE tick={} actor={} runner={} proofs={} replays={} competing={} state={}",
                    tick, actor.getPos(), runner.getPos(), proofCount[0], replayCount[0],
                    competingAt[0], goal.getDebugStateKey());
            if (tick >= 320) c.throwGameTestException("CORNER_REPLAY_FIXTURE_INVALID: no qualified "
                    + "competing full certificate/lower touchdown or paid upward continuation; proofs="
                    + proofCount[0] + " replays=" + replayCount[0] + " competingAt=" + competingAt[0]);
        });
    }

    private static Object cornerReplayRead(Object owner, String name, boolean method) {
        try {
            if (method) {
                var m = owner.getClass().getDeclaredMethod(name);
                m.setAccessible(true);
                return m.invoke(owner);
            }
            var f = owner.getClass().getDeclaredField(name);
            f.setAccessible(true);
            return f.get(owner);
        } catch (ReflectiveOperationException ex) { throw new AssertionError(ex); }
    }

    /**
     * Reduced physical terrace witness: the retained exterior component has a
     * natural one-rise apron before a six-rise discontinuity to the crown.
     * Start on the original lower ground, not on an injected paid perch.
     * This separate arena does not modify the archived 64-actor terrace.
     */
    @GameTest(templateName = ARENA, batchId = "w11_terrace_early_supported_approach",
            tickLimit = 650, required = true)
    public void namedTakesSupportedTerraceApproachTowardContinuouslyMovingRunner(TestContext c) {
        for (int x = 1; x <= 30; x++) for (int z = 1; z <= 14; z++) {
            c.setBlockState(new BlockPos(x, 0, z), Blocks.BEDROCK);
            c.setBlockState(new BlockPos(x, 1, z), Blocks.STONE);
            for (int y = 2; y <= 12; y++) c.setBlockState(new BlockPos(x, y, z), Blocks.AIR);
        }
        // Continuous natural apron, one real rise from the lower exterior.
        // Its crown-facing edge still needs six physical rises to the deck.
        for (int z = 4; z <= 13; z++) c.setBlockState(new BlockPos(5, 2, z), Blocks.STONE);
        for (int x = 6; x <= 30; x++) for (int z = 4; z <= 13; z++)
            for (int y = 2; y <= 8; y++) c.setBlockState(new BlockPos(x, y, z), Blocks.BEDROCK);

        PlayerEntity player = c.createMockPlayer(GameMode.SURVIVAL);
        player.refreshPositionAndAngles(c.getAbsolute(new Vec3d(18.5, 9, 7.5)), 0, 0);
        player.setInvulnerable(true);
        player.setOnGround(true);
        NamedCrewCrossedEntity builder = spawn(c, new BlockPos(4, 2, 7), player);
        NamedCrewCrossedEntity follower = spawn(c, new BlockPos(2, 2, 3), player);
        // Use the real renewable-budget policy to schedule exhaustion beyond
        // the observation horizon, not AI disabling, per-tick drains, or field
        // injection. Restore the config immediately: only the follower's
        // legitimately scheduled recovery timestamp survives setup.
        var terrainConfig = com.branrod.crossednomad.config.ConfigManager.get().terrainTraversal;
        int originalRecoveryTicks = terrainConfig.buildBudgetRecoveryTicks;
        try {
            terrainConfig.buildBudgetRecoveryTicks = Math.max(originalRecoveryTicks, 1200);
            while (follower.consumeBuildBlock()) {}
        } finally {
            terrainConfig.buildBudgetRecoveryTicks = originalRecoveryTicks;
        }
        long followerRecoveryDue = follower.getNextBuildBlockRecoveryTick();
        c.assertTrue(follower.getBuildBlocksAvailable() == 0 && !follower.hasConstructionMaterial()
                        && followerRecoveryDue > c.getWorld().getTime() + 650L,
                "fixture must establish zero material without a donor through the original deadline");
        builder.addCommandTag("crossed_nomad.ground_pursuit_debug");
        builder.addCommandTag("crossed_nomad.terrain_debug");
        follower.addCommandTag("crossed_nomad.ground_pursuit_debug");
        UUID builderId = builder.getUuid(), followerId = follower.getUuid(), targetId = player.getUuid();
        int material = builder.getBuildBlocksAvailable();
        BlockPos entry = c.getAbsolutePos(new BlockPos(5, 3, 7));
        int upperY = c.getAbsolutePos(new BlockPos(6, 9, 7)).getY();
        int wallX = c.getAbsolutePos(new BlockPos(6, 9, 7)).getX();
        int minZ = c.getAbsolutePos(new BlockPos(6, 9, 4)).getZ();
        int maxZ = c.getAbsolutePos(new BlockPos(6, 9, 13)).getZ();
        double minX = c.getAbsolute(new Vec3d(18.5, 9, 7.5)).x;
        double maxX = c.getAbsolute(new Vec3d(29.25, 9, 7.5)).x;
        Vec3d[] previous = {builder.getPos(), follower.getPos(), player.getPos()};
        double[] travel = {0.0D};
        int[] direction = {1}, apronAt = {-1}, firstPaidAt = {-1}, firstLandingAt = {-1};
        int[] upper = {-1, -1}, paid = {0};
        var paidCells = new java.util.HashSet<BlockPos>();
        var landedCells = new java.util.HashSet<BlockPos>();
        var followerLandings = new java.util.HashSet<BlockPos>();

        c.runAtEveryTick(() -> {
            int tick = (int) c.getTick();
            if (player.getX() >= maxX) direction[0] = -1;
            else if (player.getX() <= minX) direction[0] = 1;
            // Match the early terrace runner's approximately .27 block/tick
            // forward travel, continuously from the first AI tick.
            player.move(MovementType.SELF, new Vec3d(.275D * direction[0], -.08D, 0));
            double runnerStep = player.getPos().distanceTo(previous[2]);
            c.assertTrue(player.isAlive() && player.getUuid().equals(targetId) && player.isOnGround()
                            && runnerStep >= .20D && runnerStep <= .276D,
                    "runner must remain the same physically moving supported Survival target");
            travel[0] += runnerStep;
            previous[2] = player.getPos();

            var actors = List.of(builder, follower);
            for (int i = 0; i < actors.size(); i++) {
                var mob = actors.get(i);
                c.assertTrue(mob.isAlive() && mob.getUuid().equals(i == 0 ? builderId : followerId)
                                && mob.getTarget() == player, "original actor/target identity changed: " + i);
                c.assertTrue(mob.getPos().distanceTo(previous[i]) <= 1.15D,
                        "nonphysical actor displacement: " + i);
                c.assertTrue(!c.getWorld().getBlockCollisions(mob, mob.getBoundingBox().contract(.015D))
                                .iterator().hasNext(), "actor intersects terrain: " + i);
                previous[i] = mob.getPos();
                if (mob.isOnGround() && mob.getBlockY() >= upperY && mob.getBlockX() >= wallX
                        && mob.getBlockZ() >= minZ && mob.getBlockZ() <= maxZ && upper[i] < 0) upper[i] = tick;
            }
            c.assertTrue(follower.getBuildBlocksAvailable() == 0 && !follower.hasConstructionMaterial()
                            && follower.getNextBuildBlockRecoveryTick() == followerRecoveryDue
                            && c.getWorld().getTime() < followerRecoveryDue,
                    "original follower must remain legitimately material-empty, without a donor or due refill");

            int spent = material - builder.getBuildBlocksAvailable();
            if (spent != paid[0]) {
                paidCells.clear();
                for (int x = 1; x <= 30; x++) for (int z = 1; z <= 14; z++) for (int y = 2; y <= 9; y++) {
                    BlockPos cell = c.getAbsolutePos(new BlockPos(x, y, z));
                    if (c.getWorld().getBlockState(cell).isOf(Blocks.COBBLESTONE)) paidCells.add(cell);
                }
                c.assertTrue(paidCells.size() == spent, "actual support count must match paid material");
                paid[0] = spent;
                if (spent > 0 && firstPaidAt[0] < 0) firstPaidAt[0] = tick;
            }
            // Count only actual grounded foot contact with live, paid cobble.
            // No observer navigation searches, planner calls, or commands.
            for (int i = 0; i < actors.size(); i++) {
                var mob = actors.get(i);
                BlockPos support = mob.getBlockPos().down();
                if (mob.isOnGround() && paidCells.contains(support)
                        && c.getWorld().getBlockState(support).isOf(Blocks.COBBLESTONE)
                        && NamedCrewBuiltStepHeightRetentionGameTests.hasFootSupport(c, mob)) {
                    var contacts = i == 0 ? landedCells : followerLandings;
                    if (contacts.add(support.toImmutable())) CrossedNomad.LOGGER.info(
                            "W11_TERRACE_PAID_CONTACT tick={} actor={} id={} support={} material={}",
                            tick, i, mob.getUuid(), support, mob.getBuildBlocksAvailable());
                    if (i == 0 && firstLandingAt[0] < 0) firstLandingAt[0] = tick;
                }
            }
            boolean onNaturalApron = builder.isOnGround() && builder.getBlockX() == entry.getX()
                    && builder.getBlockY() == entry.getY() && builder.getBlockZ() >= minZ
                    && builder.getBlockZ() <= maxZ && c.getWorld().getBlockState(builder.getBlockPos().down()).isOf(Blocks.STONE);
            if (onNaturalApron && apronAt[0] < 0) apronAt[0] = tick;

            if (tick % 20 == 0) CrossedNomad.LOGGER.info(
                    "W11_TERRACE_EARLY_TRACE tick={} builder={} follower={} runner={} apron={} paid={} builderLandings={} followerLandings={} upper={} builderState={} followerState={}",
                    tick, builder.getPos(), follower.getPos(), player.getPos(), apronAt[0], paid[0],
                    landedCells, followerLandings, java.util.Arrays.toString(upper),
                    builder.getTraversalGoal().getDebugStateKey(), follower.getTraversalGoal().getDebugStateKey());
            if (upper[0] >= 0 && upper[1] >= 0 && builder.squaredDistanceTo(player) <= 100.0D) {
                c.assertTrue(paid[0] > 0 && landedCells.size() >= 2 && followerLandings.size() >= 2
                                && landedCells.containsAll(paidCells) && followerLandings.containsAll(paidCells),
                        "both original actors must physically land on every actual paid support");
                c.assertTrue(travel[0] > 5.0D, "runner must have moved continuously during ascent");
                CrossedNomad.LOGGER.info(
                        "W11_TERRACE_EARLY_PASS apron={} firstPaid={} firstLanding={} upper={} paid={} builderContacts={} followerContacts={} followerMaterial={} travel={}",
                        apronAt[0], firstPaidAt[0], firstLandingAt[0], java.util.Arrays.toString(upper),
                        paid[0], landedCells.size(), followerLandings.size(), follower.getBuildBlocksAvailable(), travel[0]);
                builder.discard(); follower.discard(); player.discard(); c.complete();
                return;
            }
            if (tick >= 600) c.throwGameTestException(
                    "W11_TERRACE_EARLY_ASCENT_RED apron=" + apronAt[0] + " firstPaid=" + firstPaidAt[0]
                    + " firstLanding=" + firstLandingAt[0] + " recoveryDue=" + followerRecoveryDue
                    + " paid=" + paid[0] + " builderContacts=" + landedCells.size()
                    + " followerContacts=" + followerLandings.size() + " upper=" + java.util.Arrays.toString(upper)
                    + " builder=" + builder.getPos() + " follower=" + follower.getPos()
                    + " runner=" + player.getPos() + " followerState=" + follower.getTraversalGoal().getDebugStateKey());
        });
    }


    /**
     * A real one-wide supported hallway and a single stone head obstruction.
     * The front actor has first access to the obstruction, and both actors
     * pursue the same walking Survival player across real block boundaries.
     * Counters are observed only: no injected path, velocity, task or yield.
     */
    @GameTest(templateName = ARENA, batchId = "crowd_moving_target_physical",
            tickLimit = 540, required = true)
    public void movingRunnerDoesNotEraseConstrictedCrowdYield(TestContext c) {
        for (int x = 1; x <= 30; x++) for (int z = 1; z <= 13; z++) {
            c.setBlockState(new BlockPos(x, 1, z), Blocks.BEDROCK);
            for (int y = 2; y <= 10; y++) c.setBlockState(new BlockPos(x, y, z), Blocks.BEDROCK);
        }
        for (int x = 3; x <= 28; x++) for (int y = 2; y <= 3; y++) {
            c.setBlockState(new BlockPos(x, y, 6), Blocks.AIR);
        }
        BlockPos obstruction = new BlockPos(9, 3, 6);
        c.setBlockState(obstruction, Blocks.STONE);
        PlayerEntity player = c.createMockPlayer(GameMode.SURVIVAL);
        player.refreshPositionAndAngles(c.getAbsolute(new Vec3d(20.55, 2, 6.5)), 0, 0);
        player.setInvulnerable(true);
        player.setOnGround(true);
        NamedCrewCrossedEntity front = spawn(c, new BlockPos(8, 2, 6), player);
        NamedCrewCrossedEntity rear = spawn(c, new BlockPos(7, 2, 6), player);
        var actors = List.of(front, rear);
        var ids = actors.stream().map(NamedCrewCrossedEntity::getUuid).toList();
        Vec3d[] previous = {front.getPos(), rear.getPos()};
        Vec3d[] lastPlayer = {player.getPos()};
        BlockPos[] lastObjective = {null};
        int[] previousCounter = {0}, stall = {0}, maxStall = {0}, driftWhileStalled = {0};
        int[] resetAtDrift = {0}, yieldTicks = {0}, maxYield = {0}, yieldAcrossDrift = {0};
        int[] maxCounter = {0}, frontWorkTicks = {0}, clearedAt = {-1};
        double[] travel = {0};
        boolean[] wasYielding = {false};
        int exitX = c.getAbsolutePos(new BlockPos(12, 2, 6)).getX();
        c.runAtEveryTick(() -> {
            int tick = (int)c.getTick();
            double rearTravel = rear.getPos().distanceTo(previous[1]);
            for (int i = 0; i < actors.size(); i++) {
                var mob = actors.get(i);
                c.assertTrue(mob.isAlive() && mob.getUuid().equals(ids.get(i))
                                && mob.getTarget() == player, "INVALID_CROWD_IDENTITY actor=" + i);
                c.assertTrue(mob.getPos().distanceTo(previous[i]) <= 1.15
                                && !c.getWorld().getBlockCollisions(mob, mob.getBoundingBox().contract(0.015))
                                        .iterator().hasNext(), "INVALID_CROWD_PHYSICS actor=" + i + " tick=" + tick);
                previous[i] = mob.getPos();
            }
            boolean frontWork = front.isTerrainModificationActive();
            boolean obstructed = !c.getWorld().getBlockState(c.getAbsolutePos(obstruction)).isAir();
            if (!obstructed && clearedAt[0] < 0) clearedAt[0] = tick;
            if (frontWork && obstructed) frontWorkTicks[0]++;
            boolean closePriority = front.squaredDistanceTo(rear) <= 2.25
                    && front.getX() >= rear.getX() - 0.05
                    && front.squaredDistanceTo(player) < rear.squaredDistanceTo(player)
                    && front.isInConstrictedPassageToward(player)
                    && rear.isInConstrictedPassageToward(player);
            boolean physicalStall = obstructed && frontWork && closePriority && rear.isOnGround()
                    && front.isOnGround() && !rear.isTerrainModificationActive() && rearTravel < 0.12;
            stall[0] = physicalStall ? stall[0] + 1 : 0;
            maxStall[0] = Math.max(maxStall[0], stall[0]);
            var goal = rear.getTraversalGoal();
            var objective = goal.getObjective();
            BlockPos objectivePos = objective == null ? null : objective.position();
            boolean drift = objectivePos != null && lastObjective[0] != null
                    && !objectivePos.equals(lastObjective[0]);
            int counter = observedCrowdCounter(rear);
            boolean yielding = goal.isCrowdPassageYielding();
            maxCounter[0] = Math.max(maxCounter[0], counter);
            if (drift && physicalStall) {
                driftWhileStalled[0]++;
                if (previousCounter[0] >= 2 && counter <= 1 && !wasYielding[0]) resetAtDrift[0]++;
                if (wasYielding[0] && yielding) yieldAcrossDrift[0]++;
            }
            yieldTicks[0] = yielding && physicalStall ? yieldTicks[0] + 1 : 0;
            maxYield[0] = Math.max(maxYield[0], yieldTicks[0]);
            if (tick % 20 == 0 || drift && physicalStall || yielding != wasYielding[0]) {
                CrossedNomad.LOGGER.info("CROWD_MOVING_TRACE tick={} front={} rear={} frontWork={} obstruction={} priority={} stall={} drift={} counter={}->{} yielding={} rearTravel={} goal={}",
                        tick, front.getPos(), rear.getPos(), frontWork, obstructed, closePriority,
                        stall[0], drift, previousCounter[0], counter, yielding, rearTravel, goal.getDebugStateKey());
            }
            previousCounter[0] = counter;
            lastObjective[0] = objectivePos;
            wasYielding[0] = yielding;
            player.move(MovementType.SELF, new Vec3d(tick % 12 < 6 ? 0.15 : -0.15, -0.08, 0));
            travel[0] += player.getPos().distanceTo(lastPlayer[0]);
            lastPlayer[0] = player.getPos();
            c.assertTrue(player.isAlive() && player.isOnGround(), "INVALID_CROWD_RUNNER");
            boolean drained = !obstructed && front.isOnGround() && rear.isOnGround()
                    && front.getBlockX() >= exitX && rear.getBlockX() >= exitX;
            if (drained || tick >= 500) {
                String evidence = " tick=" + tick + " clearedAt=" + clearedAt[0]
                        + " frontWorkTicks=" + frontWorkTicks[0] + " maxStall=" + maxStall[0]
                        + " driftStalled=" + driftWhileStalled[0] + " resets=" + resetAtDrift[0]
                        + " maxCounter=" + maxCounter[0] + " maxYield=" + maxYield[0]
                        + " yieldAcrossDrift=" + yieldAcrossDrift[0] + " drained=" + drained
                        + " travel=" + travel[0];
                CrossedNomad.LOGGER.info("CROWD_MOVING_SUMMARY{}", evidence);
                c.assertTrue(maxStall[0] >= 10 && driftWhileStalled[0] >= 2 && frontWorkTicks[0] >= 30
                                && travel[0] >= 3, "INVALID_CROWD_WITNESS" + evidence);
                c.assertTrue(maxYield[0] >= 10 && yieldAcrossDrift[0] >= 1 && drained,
                        "CROWD_MOVING_RED" + evidence);
                actors.forEach(NamedCrewCrossedEntity::discard);
                player.discard();
                c.complete();
            }
        });
    }


    @GameTest(templateName = ARENA, batchId = "crowd_negative_target", tickLimit = 140, required = true)
    public void crowdYieldRetiresForReplacementTarget(TestContext c) { runCrowdNegative(c, "target"); }

    @GameTest(templateName = ARENA, batchId = "crowd_negative_geometry", tickLimit = 140, required = true)
    public void crowdYieldRetiresWhenPassageWidens(TestContext c) { runCrowdNegative(c, "geometry"); }

    @GameTest(templateName = ARENA, batchId = "crowd_negative_navigation", tickLimit = 140, required = true)
    public void crowdYieldCannotOwnForeignNavigation(TestContext c) { runCrowdNegative(c, "navigation"); }

    @GameTest(templateName = ARENA, batchId = "crowd_negative_pathless", tickLimit = 140, required = true)
    public void crowdYieldCannotOwnForeignPathlessMove(TestContext c) { runCrowdNegative(c, "pathless"); }

    @GameTest(templateName = ARENA, batchId = "crowd_negative_active_worker", tickLimit = 260, required = true)
    public void actualCrowdWorkerDoesNotInheritFollowerYield(TestContext c) { runCrowdNegative(c, "worker"); }

    /**
     * Obtain a genuine autonomous yield before intervening. The foreign controls
     * issue real vanilla navigation or MoveControl commands, never a forged
     * request revision or yield timer. The active-worker control observes
     * unchanged physical excavation while its nearby follower actually yields.
     */
    private void runCrowdNegative(TestContext c, String reason) {
        for (int x = 1; x <= 30; x++) for (int z = 1; z <= 13; z++) {
            c.setBlockState(new BlockPos(x, 1, z), Blocks.BEDROCK);
            for (int y = 2; y <= 10; y++) c.setBlockState(new BlockPos(x, y, z), Blocks.BEDROCK);
        }
        for (int x = 3; x <= 28; x++) for (int y = 2; y <= 3; y++)
            c.setBlockState(new BlockPos(x, y, 6), Blocks.AIR);
        BlockPos obstruction = c.getAbsolutePos(new BlockPos(9, 3, 6));
        c.getWorld().setBlockState(obstruction, Blocks.STONE.getDefaultState());
        PlayerEntity player = c.createMockPlayer(GameMode.SURVIVAL);
        player.refreshPositionAndAngles(c.getAbsolute(new Vec3d(20.55, 2, 6.5)), 0, 0);
        player.setInvulnerable(true);
        player.setOnGround(true);
        PlayerEntity replacement = reason.equals("target") ? c.createMockPlayer(GameMode.SURVIVAL) : null;
        if (replacement != null) {
            replacement.refreshPositionAndAngles(c.getAbsolute(new Vec3d(24.5, 2, 6.5)), 0, 0);
            replacement.setInvulnerable(true);
            replacement.setOnGround(true);
        }
        NamedCrewCrossedEntity front = spawn(c, new BlockPos(8, 2, 6), player);
        NamedCrewCrossedEntity rear = spawn(c, new BlockPos(7, 2, 6), player);
        var ids = List.of(front.getUuid(), rear.getUuid());
        var goal = rear.getTraversalGoal();
        var request = (com.branrod.crossednomad.util.CrossedNavigationRequest) rear.getNavigation();
        Vec3d back = c.getAbsolute(new Vec3d(4.5, 2, 6.5));
        Vec3d[] prev = {front.getPos(), rear.getPos()};
        Vec3d[] interruptedPos = {null};
        int[] interrupted = {-1}, activeYield = {0}, ownerTicks = {0};
        long[] foreignRevision = {-1L};
        Path[] foreignPath = {null};
        var foreign = new net.minecraft.entity.ai.goal.Goal() {
            { setControls(java.util.EnumSet.of(Control.MOVE)); }
            @Override public boolean canStart() { return interrupted[0] >= 0; }
            @Override public boolean shouldContinue() { return true; }
            @Override public boolean shouldRunEveryTick() { return true; }
            @Override public void tick() {
                if (reason.equals("pathless")) rear.getMoveControl().moveTo(back.x, back.y, back.z, 0.6D);
            }
        };
        c.runAtEveryTick(() -> {
            int tick = (int)c.getTick();
            player.move(MovementType.SELF, new Vec3d(tick % 12 < 6 ? 0.15 : -0.15, -0.08, 0));
            c.assertTrue(player.isAlive() && player.isOnGround(), "INVALID_CROWD_NEGATIVE runner " + reason);
            for (int i = 0; i < 2; i++) {
                var mob = i == 0 ? front : rear;
                c.assertTrue(mob.isAlive() && mob.getUuid().equals(ids.get(i))
                        && mob.getPos().distanceTo(prev[i]) <= 1.15
                        && !c.getWorld().getBlockCollisions(mob, mob.getBoundingBox().contract(0.015))
                                .iterator().hasNext(), "INVALID_CROWD_NEGATIVE physics " + reason);
                prev[i] = mob.getPos();
            }
            boolean working = front.isTerrainModificationActive();
            boolean yielding = goal.isCrowdPassageYielding();
            if (working) {
                c.assertTrue(!front.getTraversalGoal().isCrowdPassageYielding(),
                        "CROWD_NEGATIVE_RED active terrain worker acquired yield");
                if (yielding) activeYield[0]++;
            }
            if (reason.equals("worker")) {
                if (c.getWorld().getBlockState(obstruction).isAir()) {
                    c.assertTrue(activeYield[0] >= 24 && front.getTraversalGoal().getBreachStarts() == 1,
                            "INVALID_CROWD_NEGATIVE no actual concurrent miner/follower yield");
                    CrossedNomad.LOGGER.info("CROWD_NEGATIVE_PASS reason=worker tick={} simultaneousYield={} realBreak=true",
                            tick, activeYield[0]);
                    front.discard(); rear.discard(); player.discard(); c.complete();
                } else if (tick >= 240) {
                    c.throwGameTestException("CROWD_NEGATIVE_RED actual terrain worker did not complete break");
                }
                return;
            }
            if (interrupted[0] < 0) {
                if (!yielding || !working || !rear.isOnGround()
                        || !rear.isInConstrictedPassageToward(player)) {
                    if (tick >= 100) c.throwGameTestException("INVALID_CROWD_NEGATIVE no autonomous yield " + reason);
                    return;
                }
                Path inert = rear.getNavigation().getCurrentPath();
                c.assertTrue(front.getTarget() == player && rear.getTarget() == player
                        && front.squaredDistanceTo(rear) <= 2.25D
                        && (inert == null || inert.isFinished())
                        && !rear.getMoveControl().isMoving(),
                        "INVALID_CROWD_NEGATIVE no live queue authority with inert navigation " + reason);
                interrupted[0] = tick;
                interruptedPos[0] = rear.getPos();
                long before = request.crossedNomad$getRequestRevision();
                switch (reason) {
                    case "target" -> {
                        rear.setTarget(replacement);
                        c.assertTrue(rear.getTarget() == replacement && rear.isValidLiveTarget(replacement),
                                "INVALID_CROWD_NEGATIVE replacement not live");
                    }
                    case "geometry" -> {
                        for (int x = 5; x <= 10; x++) for (int z : new int[]{5,7})
                            for (int y = 2; y <= 3; y++) c.setBlockState(new BlockPos(x,y,z), Blocks.AIR);
                        c.assertTrue(!rear.isInConstrictedPassageToward(player),
                                "INVALID_CROWD_NEGATIVE passage still constricted");
                    }
                    case "navigation" -> {
                        Path path = com.branrod.crossednomad.util.CrossedNaturalPathProbe.findFreshPathTo(
                                rear, BlockPos.ofFloored(back), 0);
                        c.assertTrue(path != null && path.reachesTarget()
                                && rear.getNavigation().startMovingAlong(path, 0.6D),
                                "INVALID_CROWD_NEGATIVE no real foreign path");
                        foreignPath[0] = rear.getNavigation().getCurrentPath();
                        foreignRevision[0] = request.crossedNomad$getRequestRevision();
                        c.assertTrue(foreignPath[0] != null && foreignRevision[0] != before,
                                "INVALID_CROWD_NEGATIVE no foreign request change");
                    }
                    case "pathless" -> {
                        foreignPath[0] = inert;
                        rear.getMoveControl().moveTo(back.x, back.y, back.z, 0.6D);
                        foreignRevision[0] = request.crossedNomad$getRequestRevision();
                        c.assertTrue(foreignRevision[0] == before
                                && rear.getNavigation().getCurrentPath() == inert
                                && (inert == null || inert.isFinished()),
                                "INVALID_CROWD_NEGATIVE pathless control changed navigation");
                    }
                    default -> throw new IllegalArgumentException(reason);
                }
                c.assertTrue(!goal.isCrowdPassageYielding(),
                        "CROWD_NEGATIVE_RED stale live yield after " + reason);
                if (reason.equals("navigation") || reason.equals("pathless")) {
                    c.assertTrue(request.crossedNomad$getRequestRevision() == foreignRevision[0]
                            && rear.getNavigation().getCurrentPath() == foreignPath[0],
                            "CROWD_NEGATIVE_RED foreign request disturbed by yield revalidation");
                    GameTestEntityAccess.addGoal(rear, 0, foreign);
                }
                CrossedNomad.LOGGER.info("CROWD_NEGATIVE_ARMED reason={} tick={} before={} after={} pos={}",
                        reason,tick,before,request.crossedNomad$getRequestRevision(),rear.getPos());
                return;
            }
            c.assertTrue(!goal.isCrowdPassageYielding(), "CROWD_NEGATIVE_RED stale yield " + reason);
            if (reason.equals("navigation") || reason.equals("pathless")) {
                if (GameTestEntityAccess.runningMoveGoals(rear).equals(List.of(foreign))) ownerTicks[0]++;
                if (ownerTicks[0] < 3) {
                    if (tick >= interrupted[0] + 12)
                        c.throwGameTestException("INVALID_CROWD_NEGATIVE foreign MOVE goal never acquired");
                    return;
                }
                c.assertTrue(rear.getNavigation().getCurrentPath() == foreignPath[0]
                        && request.crossedNomad$getRequestRevision() == foreignRevision[0],
                        "CROWD_NEGATIVE_RED foreign request replaced " + reason);
                c.assertTrue(rear.getX() < interruptedPos[0].x - 0.01D,
                        "CROWD_NEGATIVE_RED foreign backward MOVE made no physical progress " + reason);
            } else {
                if (tick < interrupted[0] + 3) return;
                if (reason.equals("target")) c.assertTrue(rear.getTarget() == replacement,
                        "CROWD_NEGATIVE_RED replacement target lost");
                if (reason.equals("geometry")) c.assertTrue(!rear.isInConstrictedPassageToward(player),
                        "INVALID_CROWD_NEGATIVE constriction returned");
            }
            CrossedNomad.LOGGER.info("CROWD_NEGATIVE_PASS reason={} tick={} ownerTicks={} displacement={}",
                    reason,tick,ownerTicks[0],rear.getPos().distanceTo(interruptedPos[0]));
            front.discard(); rear.discard(); player.discard();
            if (replacement != null) replacement.discard();
            c.complete();
        });
    }

    private static int observedCrowdCounter(NamedCrewCrossedEntity mob) {
        try {
            var field = mob.getTraversalGoal().getClass().getDeclaredField("crowdStalledTicks");
            field.setAccessible(true);
            return field.getInt(mob.getTraversalGoal());
        } catch (ReflectiveOperationException e) {
            throw new AssertionError("crowd stall observation unavailable", e);
        }
    }

    @GameTest(templateName = ARENA, batchId = "w11_terrace_waypoint_support_loss",
            tickLimit = 650, required = true)
    public void namedCompletedStairWaypointRetiresOnPaidSupportLoss(TestContext c) {
        runTerraceWaypointInterruption(c, "support");
    }

    @GameTest(templateName = ARENA, batchId = "w11_terrace_waypoint_crown_loss",
            tickLimit = 650, required = true)
    public void namedCompletedStairWaypointRetiresOnCrownLoss(TestContext c) {
        runTerraceWaypointInterruption(c, "crown");
    }

    @GameTest(templateName = ARENA, batchId = "w11_terrace_waypoint_target_replaced",
            tickLimit = 650, required = true)
    public void namedCompletedStairWaypointRetiresOnReplacementTarget(TestContext c) {
        runTerraceWaypointInterruption(c, "target");
    }

    @GameTest(templateName = ARENA, batchId = "w11_terrace_waypoint_foreign_navigation",
            tickLimit = 650, required = true)
    public void namedCompletedStairWaypointPreservesForeignNavigation(TestContext c) {
        runTerraceWaypointInterruption(c, "owner");
    }

    /** Observe private ownership receipts without setting fields or running a search. */
    private static Object readTerraceReceipt(Object owner, String field) {
        try {
            var f = owner.getClass().getDeclaredField(field);
            f.setAccessible(true);
            return f.get(owner);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("INVALID_TERRACE_INTERRUPTION missing receipt " + field, e);
        }
    }

    private void runTerraceWaypointInterruption(TestContext c, String reason) {
        // The positive fixture is unchanged. Independently reproduce its
        // geometry, original actors, moving runner, and real budget policy.
        for (int x = 1; x <= 30; x++) for (int z = 1; z <= 14; z++) {
            c.setBlockState(new BlockPos(x, 0, z), Blocks.BEDROCK);
            c.setBlockState(new BlockPos(x, 1, z), Blocks.STONE);
            for (int y = 2; y <= 12; y++) c.setBlockState(new BlockPos(x, y, z), Blocks.AIR);
        }
        for (int z = 4; z <= 13; z++) c.setBlockState(new BlockPos(5, 2, z), Blocks.STONE);
        for (int x = 6; x <= 30; x++) for (int z = 4; z <= 13; z++)
            for (int y = 2; y <= 8; y++) c.setBlockState(new BlockPos(x, y, z), Blocks.BEDROCK);
        PlayerEntity runner = c.createMockPlayer(GameMode.SURVIVAL);
        runner.refreshPositionAndAngles(c.getAbsolute(new Vec3d(18.5, 9, 7.5)), 0, 0);
        runner.setInvulnerable(true);
        runner.setOnGround(true);
        var builder = spawn(c, new BlockPos(4, 2, 7), runner);
        var follower = spawn(c, new BlockPos(2, 2, 3), runner);
        UUID builderId = builder.getUuid(), followerId = follower.getUuid(), runnerId = runner.getUuid();
        var config = com.branrod.crossednomad.config.ConfigManager.get().terrainTraversal;
        int recovery = config.buildBudgetRecoveryTicks;
        try {
            config.buildBudgetRecoveryTicks = Math.max(recovery, 1200);
            while (follower.consumeBuildBlock()) {}
        } finally {
            config.buildBudgetRecoveryTicks = recovery;
        }
        long due = follower.getNextBuildBlockRecoveryTick();
        c.assertTrue(due > c.getWorld().getTime() + 650L && !follower.hasConstructionMaterial(),
                "INVALID_TERRACE_INTERRUPTION zero-material setup " + reason);
        int initialMaterial = builder.getBuildBlocksAvailable();
        int upperY = c.getAbsolutePos(new BlockPos(6, 9, 7)).getY();
        double minX = c.getAbsolute(new Vec3d(18.5, 9, 7.5)).x;
        double maxX = c.getAbsolute(new Vec3d(29.25, 9, 7.5)).x;
        var goal = follower.getTraversalGoal();
        var request = (com.branrod.crossednomad.util.CrossedNavigationRequest) follower.getNavigation();
        Vec3d[] previous = {builder.getPos(), follower.getPos(), runner.getPos()};
        int[] direction = {1}, armedAt = {-1}, foreignAt = {-1}, spent = {0}, builderUpper = {-1};
        long[] oldRequest = {-1}, foreignRevision = {-1};
        int[] constructionStartsAtArm = {-1}, breachStartsAtArm = {-1};
        String[] missingWitness = {"no autonomous waypoint"};
        var interruptionTerrain = new java.util.HashMap<BlockPos, net.minecraft.block.BlockState>();
        Path[] oldPath = {null}, foreignPath = {null};
        BlockPos[] removed = {null}, foreignDestination = {null};
        PlayerEntity[] replacement = {null};
        Vec3d[] foreignStart = {null};
        var paid = new java.util.HashSet<BlockPos>();
        var builderContacts = new java.util.HashSet<BlockPos>();
        builder.addCommandTag("crossed_nomad.ground_pursuit_debug");
        follower.addCommandTag("crossed_nomad.ground_pursuit_debug");
        var foreign = new net.minecraft.entity.ai.goal.Goal() {
            { setControls(java.util.EnumSet.of(Control.MOVE)); }
            @Override public boolean canStart() { return armedAt[0] >= 0; }
            @Override public boolean shouldContinue() { return true; }
            @Override public boolean shouldRunEveryTick() { return true; }

        };

        c.runAtEveryTick(() -> {
            int tick = (int)c.getTick();
            if (runner.getX() >= maxX) direction[0] = -1;
            else if (runner.getX() <= minX) direction[0] = 1;
            runner.move(MovementType.SELF, new Vec3d(.275D * direction[0], -.08D, 0));
            double runnerStep = runner.getPos().distanceTo(previous[2]);
            c.assertTrue(runner.isAlive() && runner.getUuid().equals(runnerId) && runner.isOnGround()
                            && runnerStep >= .20D && runnerStep <= .276D,
                    "INVALID_TERRACE_INTERRUPTION original runner stopped " + reason);
            previous[2] = runner.getPos();
            var actors = List.of(builder, follower);
            for (int i = 0; i < actors.size(); i++) {
                var actor = actors.get(i);
                c.assertTrue(actor.isAlive() && actor.getUuid().equals(i == 0 ? builderId : followerId)
                                && actor.getPos().distanceTo(previous[i]) <= 1.15D
                                && !NamedCrewBuiltStepHeightRetentionGameTests.insideSolid(c, actor),
                        (armedAt[0] < 0 ? "INVALID" : "RED") + "_TERRACE_INTERRUPTION unsafe actor " + reason + " tick=" + tick);
                previous[i] = actor.getPos();
            }
            c.assertTrue(follower.getBuildBlocksAvailable() == 0 && !follower.hasConstructionMaterial()
                            && follower.getNextBuildBlockRecoveryTick() == due && c.getWorld().getTime() < due,
                    "INVALID_TERRACE_INTERRUPTION material policy lost " + reason);
            c.assertTrue(builder.getTarget() == runner && follower.getTarget() == (replacement[0] == null ? runner : replacement[0]),
                    (armedAt[0] < 0 ? "INVALID" : "RED") + "_TERRACE_INTERRUPTION live target changed " + reason);
            if (builder.isOnGround() && builder.getBlockY() >= upperY && builderUpper[0] < 0) builderUpper[0] = tick;
            if (armedAt[0] < 0) {
                int used = initialMaterial - builder.getBuildBlocksAvailable();
                if (used != spent[0]) {
                    paid.clear();
                    for (int x = 1; x <= 30; x++) for (int z = 1; z <= 14; z++) for (int y = 2; y <= 9; y++) {
                        BlockPos cell = c.getAbsolutePos(new BlockPos(x, y, z));
                        if (c.getWorld().getBlockState(cell).isOf(Blocks.COBBLESTONE)) paid.add(cell);
                    }
                    c.assertTrue(paid.size() == used, "INVALID_TERRACE_INTERRUPTION unpaid support " + reason);
                    spent[0] = used;
                }
                if (builder.isOnGround() && paid.contains(builder.getBlockPos().down())
                        && NamedCrewBuiltStepHeightRetentionGameTests.hasFootSupport(c, builder))
                    builderContacts.add(builder.getBlockPos().down());
                Object waypoint = readTerraceReceipt(goal, "completedStairApproach");
                if (waypoint == null) {
                    if (tick >= 600) c.throwGameTestException("INVALID_TERRACE_INTERRUPTION no qualifying autonomous waypoint "
                            + reason + " lastPredicates=" + missingWitness[0]);
                    return;
                }
                var top = (com.branrod.crossednomad.util.CrossedTerrainCoordinator.CompletedStairTop)
                        readTerraceReceipt(waypoint, "top");
                Path path = (Path)readTerraceReceipt(waypoint, "path");
                long revision = (Long)readTerraceReceipt(waypoint, "request");
                // Qualify every receipt independently. Some transient snapshots
                // arrive before the builder has cleared the crown or native
                // navigation has exposed the issued request. Never intervene
                // until all physical and ownership predicates are true.
                BlockPos loss = reason.equals("crown") ? top.stand().down() : top.support();
                var missing = new java.util.ArrayList<String>();
                if (builder.getPos().squaredDistanceTo(Vec3d.ofCenter(loss)) < 4.0D
                        || follower.getPos().squaredDistanceTo(Vec3d.ofCenter(loss)) < 16.0D)
                    missing.add("actors-not-clear");
                if (builderUpper[0] < 0) missing.add("builder-not-upper");
                if (spent[0] < 2 || !builderContacts.containsAll(paid)) missing.add("builder-paid-contacts");
                if (!paid.contains(top.support()) || !c.getWorld().getBlockState(top.support()).isOf(Blocks.COBBLESTONE))
                    missing.add("live-paid-top");
                if (!follower.isOnGround() || !NamedCrewBuiltStepHeightRetentionGameTests.hasFootSupport(c, follower))
                    missing.add("follower-ground-support");
                if (goal.getObjective() == null || goal.getObjective().target() != runner
                        || readTerraceReceipt(readTerraceReceipt(waypoint, "objective"), "target") != runner)
                    missing.add("same-live-objective");
                if (path == null || path != follower.getNavigation().getCurrentPath()) missing.add("live-path-identity");
                if (path != readTerraceReceipt(goal, "ownedPath")) missing.add("owned-path-identity");
                if (revision != (Long)readTerraceReceipt(goal, "ownedRequest")
                        || revision != request.crossedNomad$getRequestRevision()) missing.add("request-ownership");
                if (path == null || !path.reachesTarget() || path.isFinished() || path.getEnd() == null
                        || !path.getEnd().getBlockPos().equals(top.stand())) missing.add("complete-unfinished-exit");
                if (path == null || path.getLength() <= 2
                        || !path.getNode(path.getLength() - 2).getBlockPos().equals(top.support().up()))
                    missing.add("paid-top-path-contact");
                if (path == null || !CrossedNavigationHelper.isEntireTerrainSafePath(
                        follower, path, follower.getMaximumPlannedDrop())) missing.add("entire-route-safety");
                if (readTerraceReceipt(goal, "pendingAction") != null
                        || (Boolean)readTerraceReceipt(goal, "plannedRouteReserved")
                        || goal.hasTerrainAccessPrivilege() || goal.isConstructionActive() || goal.isBreachActive())
                    missing.add("active-terrain-authority");
                if (!"USABLE".equals(String.valueOf(readTerraceReceipt(goal, "lastProbe"))))
                    missing.add("usable-not-failed-probe");
                if (goal.getBreachStarts() != 0) missing.add("historical-breach");
                // A construction service START is not a placement. The original
                // corrected positive has one failed historical start while the
                // follower stays empty and all live cobble is paid by the builder.
                // Keep exact lifetime material conservation; freeze the start
                // counter at intervention so no NEW service may start afterwards.
                String missingNow = missing.toString();
                if (!missingNow.equals(missingWitness[0])) {
                    missingWitness[0] = missingNow;
                    CrossedNomad.LOGGER.info("W11_TERRACE_INTERRUPT_PREDICATES reason={} tick={} missing={} request={} liveRequest={} builderUpper={} paid={} builderContacts={} starts={} breaches={} material={} probe={} pending={} reserved={}",
                            reason, tick, missingNow, revision, request.crossedNomad$getRequestRevision(),
                            builderUpper[0], spent[0], builderContacts.size(), goal.getConstructionStarts(), goal.getBreachStarts(),
                            follower.getBuildBlocksAvailable(), readTerraceReceipt(goal, "lastProbe"),
                            readTerraceReceipt(goal, "pendingAction"), readTerraceReceipt(goal, "plannedRouteReserved"));
                }
                if (!missing.isEmpty()) {
                    if (tick >= 600) c.throwGameTestException(
                            "INVALID_TERRACE_INTERRUPTION missing physical predicates " + reason + " " + missingNow);
                    return;
                }
                oldPath[0] = path; oldRequest[0] = revision; armedAt[0] = tick;
                constructionStartsAtArm[0] = goal.getConstructionStarts();
                breachStartsAtArm[0] = goal.getBreachStarts();
                for (int x = 1; x <= 30; x++) for (int z = 1; z <= 14; z++) for (int y = 0; y <= 12; y++) {
                    BlockPos cell = c.getAbsolutePos(new BlockPos(x, y, z));
                    interruptionTerrain.put(cell, c.getWorld().getBlockState(cell));
                }
                CrossedNomad.LOGGER.info("W11_TERRACE_INTERRUPT_WITNESS reason={} tick={} id={} target={} request={} paid={} support={} exit={} nodes={} actor={} builderUpper={} historicalStarts={} material={}",
                        reason, tick, followerId, runnerId, revision, spent[0], top.support(), top.stand(),
                        path.getLength(), follower.getPos(), builderUpper[0], constructionStartsAtArm[0], follower.getBuildBlocksAvailable());
                switch (reason) {
                    case "support", "crown" -> {
                        removed[0] = loss;
                        c.assertTrue(c.getWorld().getBlockState(loss).isSolidBlock(c.getWorld(), loss),
                                "INVALID_TERRACE_INTERRUPTION loss cell was not solid");
                        c.getWorld().setBlockState(loss, Blocks.AIR.getDefaultState());
                        interruptionTerrain.put(loss, Blocks.AIR.getDefaultState());
                        c.assertTrue(c.getWorld().getBlockState(loss).isAir(),
                                "INVALID_TERRACE_INTERRUPTION loss did not occur");
                    }
                    case "target" -> {
                        replacement[0] = c.createMockPlayer(GameMode.SURVIVAL);
                        replacement[0].refreshPositionAndAngles(c.getAbsolute(new Vec3d(10.5, 2, 2.5)), 0, 0);
                        replacement[0].setInvulnerable(true);
                        replacement[0].setOnGround(true);
                        follower.setTarget(replacement[0]);
                        c.assertTrue(follower.getTarget() == replacement[0] && replacement[0].isAlive()
                                        && !replacement[0].getUuid().equals(runnerId),
                                "INVALID_TERRACE_INTERRUPTION replacement not live");
                    }
                    case "owner" -> {
                        BlockPos lower = c.getAbsolutePos(new BlockPos(1, 2, 2));
                        // One genuine adversarial native command, issued while the
                        // exact original owned stair path is live. The native
                        // coordinate search uses range zero (startMovingTo uses
                        // the vanilla nonzero acceptance radius). No fabricated
                        // path or ownership field, and no observer path search.
                        int min = lower.getX() + 1, max = lower.getX() + 27;
                        int currentX = follower.getBlockX();
                        int x = currentX + 4 <= max ? currentX + 4 : currentX - 4;
                        x = Math.max(min, Math.min(max, x));
                        foreignDestination[0] = new BlockPos(x, lower.getY(), lower.getZ());
                        BlockPos dest = foreignDestination[0];
                        c.assertTrue(c.getWorld().getBlockState(dest.down()).isOf(Blocks.STONE)
                                        && c.getWorld().getBlockState(dest).isAir()
                                        && c.getWorld().getBlockState(dest.up()).isAir()
                                        && follower.getPos().squaredDistanceTo(Vec3d.ofBottomCenter(dest)) >= 9.0D,
                                "INVALID_TERRACE_INTERRUPTION foreign destination not supported and separated");
                        foreignStart[0] = follower.getPos();
                        Path planned = com.branrod.crossednomad.util.CrossedNaturalPathProbe.findFreshPathTo(
                                follower, dest, 0);
                        boolean plannedComplete = planned != null && planned.reachesTarget()
                                && !planned.isFinished() && planned.getEnd() != null
                                && dest.equals(planned.getEnd().getBlockPos())
                                && CrossedNavigationHelper.isEntireTerrainSafePath(
                                        follower, planned, follower.getMaximumPlannedDrop());
                        boolean started = plannedComplete && follower.getNavigation().startMovingAlong(planned, 1.0D);
                        foreignPath[0] = follower.getNavigation().getCurrentPath();
                        foreignRevision[0] = request.crossedNomad$getRequestRevision();
                        foreignAt[0] = tick;
                        boolean exact = foreignPath[0] != null && foreignPath[0].reachesTarget()
                                && !foreignPath[0].isFinished() && foreignPath[0].getEnd() != null
                                && dest.equals(foreignPath[0].getEnd().getBlockPos());
                        CrossedNomad.LOGGER.info("W11_TERRACE_INTERRUPT_FOREIGN tick={} planned={} plannedComplete={} started={} live={} exact={} oldRequest={} request={} destination={} end={} nodes={}",
                                tick, planned != null, plannedComplete, started, foreignPath[0] != null,
                                exact, oldRequest[0], foreignRevision[0], dest,
                                foreignPath[0] == null || foreignPath[0].getEnd() == null ? null : foreignPath[0].getEnd().getBlockPos(),
                                foreignPath[0] == null ? 0 : foreignPath[0].getLength());
                        c.assertTrue(started && exact && foreignRevision[0] != oldRequest[0]
                                        && foreignPath[0] != oldPath[0],
                                "INVALID_TERRACE_INTERRUPTION no genuine foreign native request");
                        // Keep the actual request live through traversal Goal.stop.
                        // The existing physical crowd control uses the same
                        // independently competing priority-zero MOVE owner.
                        GameTestEntityAccess.addGoal(follower, 0, foreign);
                    }
                    default -> throw new IllegalArgumentException(reason);
                }
                return;
            }
            if (replacement[0] != null) {
                replacement[0].move(MovementType.SELF, new Vec3d(.10D, -.08D, 0));
                c.assertTrue(replacement[0].isAlive() && replacement[0].isOnGround(),
                        "INVALID_TERRACE_INTERRUPTION replacement lost support");
            }
            if (reason.equals("owner") && foreignAt[0] < 0) {
                if (tick >= armedAt[0] + 6) c.throwGameTestException("INVALID_TERRACE_INTERRUPTION foreign goal never started");
                return;
            }
            int interventionAt = reason.equals("owner") ? foreignAt[0] : armedAt[0];
            if (tick < interventionAt + 4) return;
            c.assertTrue(readTerraceReceipt(goal, "completedStairApproach") == null
                            && follower.getNavigation().getCurrentPath() != oldPath[0],
                    "RED_TERRACE_INTERRUPTION stale waypoint " + reason);
            c.assertTrue(goal.getConstructionStarts() == constructionStartsAtArm[0]
                            && goal.getBreachStarts() == breachStartsAtArm[0]
                            && follower.getBuildBlocksAvailable() == 0
                            && builder.getBuildBlocksAvailable() == initialMaterial - spent[0]
                            && !goal.isConstructionActive() && !goal.isBreachActive()
                            && !goal.hasTerrainAccessPrivilege(),
                    "RED_TERRACE_INTERRUPTION new terrain service or spend after interruption " + reason);
            if (removed[0] != null) c.assertTrue(c.getWorld().getBlockState(removed[0]).isAir(),
                    "RED_TERRACE_INTERRUPTION lost cell was rebuilt " + reason);
            if (reason.equals("owner")) {
                c.assertTrue(GameTestEntityAccess.runningMoveGoals(follower).equals(List.of(foreign))
                                && follower.getNavigation().getCurrentPath() == foreignPath[0]
                                && request.crossedNomad$getRequestRevision() == foreignRevision[0],
                        "RED_TERRACE_INTERRUPTION foreign exact request displaced");
            }
            if (tick < interventionAt + 10) return;
            for (var cell : interruptionTerrain.entrySet()) {
                c.assertTrue(c.getWorld().getBlockState(cell.getKey()).equals(cell.getValue()),
                        "RED_TERRACE_INTERRUPTION unexpected terrain mutation " + reason + " " + cell.getKey());
            }
            if (reason.equals("owner")) c.assertTrue(follower.getPos().squaredDistanceTo(foreignStart[0]) > .04D,
                    "INVALID_TERRACE_INTERRUPTION no physical foreign movement");
            c.assertTrue(follower.isOnGround() && NamedCrewBuiltStepHeightRetentionGameTests.hasFootSupport(c, follower),
                    "RED_TERRACE_INTERRUPTION follower did not remain supported " + reason);
            CrossedNomad.LOGGER.info("W11_TERRACE_INTERRUPT_PASS reason={} armed={} tick={} oldRequest={} liveRequest={} actor={} material={}",
                    reason, armedAt[0], tick, oldRequest[0], request.crossedNomad$getRequestRevision(),
                    follower.getPos(), follower.getBuildBlocksAvailable());
            builder.discard(); follower.discard(); runner.discard();
            if (replacement[0] != null) replacement[0].discard();
            c.complete();
        });
    }

    /**
     * Prospective compulsory overhead witness, NOT the archived oak fixture.
     * A one-cell bedrock shaft cannot be exited at the lower level. The
     * only breakable obstruction is above its source; the target's deck is
     * independently supported three levels higher. The side stairs and deck
     * are installed before either actor spawns and remain physically solid.
     * A cancellation counts as RED only after real subsequent completion of
     * the same obstruction and a supported onward arrival prove feasibility.
     */
    @GameTest(templateName = ARENA, batchId = "w11_compulsory_overhead_drift",
            tickLimit = 820, required = true)
    public void namedCompulsoryOverheadMiningSurvivesSupportedSamePlayerDrift(TestContext c) {
        NamedCrewBuiltStepHeightRetentionGameTests.prepareArena(c);
        for (int x = 7; x <= 9; x++) for (int z = 6; z <= 8; z++) {
            if (x == 8 && z == 7) continue;
            for (int y = 2; y <= 3; y++) c.setBlockState(new BlockPos(x,y,z), Blocks.BEDROCK);
        }
        BlockPos source = c.getAbsolutePos(new BlockPos(8,2,7));
        BlockPos obstruction = source.up(2);
        c.setBlockState(new BlockPos(8,4,7), Blocks.STONE);
        // The roof above the shaft is NOT the obstruction. Exit sideways
        // at y4, then use the separate physical staircase around the roof.
        for (int x = 5; x <= 8; x++) for (int z = 5; z <= 9; z++)
            c.setBlockState(new BlockPos(x,6,z), Blocks.BEDROCK);
        for (int z = 7; z <= 10; z++) c.setBlockState(new BlockPos(9,3,z), Blocks.BEDROCK);
        c.setBlockState(new BlockPos(10,4,7), Blocks.BEDROCK);
        c.setBlockState(new BlockPos(11,5,7), Blocks.BEDROCK);
        for (int x = 5; x <= 12; x++) for (int z = 10; z <= 11; z++)
            c.setBlockState(new BlockPos(x,6,z), Blocks.BEDROCK);
        for (int z = 7; z <= 10; z++) c.setBlockState(new BlockPos(12,6,z), Blocks.BEDROCK);
        var player = c.createMockPlayer(GameMode.SURVIVAL);
        player.refreshPositionAndAngles(c.getAbsolute(new Vec3d(7.5,7,7.5)),0,0);
        player.setInvulnerable(true); player.setOnGround(true);
        var actor = spawn(c, new BlockPos(8,2,7), player);
        actor.addCommandTag("crossed_nomad.terrain_debug");
        actor.addCommandTag("crossed_nomad.ground_pursuit_debug");
        var goal = actor.getTraversalGoal();
        goal.p43EnableGameTestEvents();
        Object executor = cornerReplayRead(NamedCrewBuiltStepHeightRetentionGameTests.field(goal,"breach"), "executor", false);
        UUID actorId = actor.getUuid(), playerId = player.getUuid();
        int material = actor.getBuildBlocksAvailable();
        Vec3d[] previous = {actor.getPos(), player.getPos()};
        int[] stage = {0}, armed = {-1}, crossed = {-1}, canceled = {-1}, completed = {-1};
        int[] armedProgress = {-1}, lastProgress = {-1}, warmup = {-1}, duration = {-1};
        int[] starts = {-1}, generation = {-1}, proofCount = {0};
        int[] crossProgress = {-1}, retainedProgress = {-1};
        boolean[] uninterrupted = {true};
        long[] cancelWorldTick = {-1};
        Object[] originalAction = {null}, originalPlan = {null};
        double[] travel = {0};
        boolean[] newTargetFailed = {false}, reselected = {false};
        c.runAtEveryTick(() -> {
            int tick = (int)c.getTick();
            long now = c.getWorld().getTime();
            Vec3d localPlayer = c.getRelative(player.getPos());
            double dx = stage[0] == 1 ? .065D : stage[0] == 2 ? -.065D : 0.0D;
            double dz = dx == 0 ? (localPlayer.z > 7.70D ? -.025D
                    : localPlayer.z < 7.30D ? .025D : tick % 32 < 16 ? .025D : -.025D) : 0.0D;
            // Keep the same real target moving, including while accumulating
            // mining. Cross the source column once only after a real witness.
            player.move(MovementType.SELF, new Vec3d(dx,-.08D,dz));
            double step = player.getPos().distanceTo(previous[1]); travel[0] += step;
            c.assertTrue(actor.isAlive() && actor.getUuid().equals(actorId)
                            && player.isAlive() && player.getUuid().equals(playerId)
                            && actor.getTarget() == player && actor.isValidLiveTarget(player)
                            && player.isOnGround() && step >= .02D && step <= .07D
                            && actor.getPos().distanceTo(previous[0]) <= 1.15D
                            && !NamedCrewBuiltStepHeightRetentionGameTests.insideSolid(c, actor)
                            && !NamedCrewBuiltStepHeightRetentionGameTests.insideSolid(c, player)
                            && c.getWorld().getBlockState(player.getBlockPos().down()).isOf(Blocks.BEDROCK)
                            && player.getBlockY() >= obstruction.getY()+3,
                    "INVALID_COMPULSORY_OVERHEAD physical continuity or independent support tick="+tick);
            previous[0]=actor.getPos(); previous[1]=player.getPos();
            for (var e : goal.p43DrainGameTestEvents()) {
                if ("RESULT".equals(e.get("type")) && "TERRAIN_BREAK".equals(e.get("site"))
                        && "ACTION".equals(e.get("outcome"))) proofCount[0]++;
                if ("RESULT".equals(e.get("type")) && "TERRAIN_BREAK".equals(e.get("site")))
                    CrossedNomad.LOGGER.info("COMPULSORY_OVERHEAD_PLAN tick={} event={}",tick,e);
            }
            Object action = NamedCrewBuiltStepHeightRetentionGameTests.field(goal,"pendingAction");
            Object plan = cornerReplayRead(executor,"plan",false);
            int progress = (Integer)cornerReplayRead(executor,"actionTicks",false);
            int warm = (Integer)cornerReplayRead(executor,"actionWarmupTicks",false);
            int total = (Integer)cornerReplayRead(executor,"requiredActionTicks",false);
            int gen = (Integer)cornerReplayRead(executor,"actionStateGeneration",false);
            long executorTick = (Long)cornerReplayRead(executor,"lastTerrainTickAt",false);
            long freshAt = (Long)NamedCrewBuiltStepHeightRetentionGameTests.field(goal,"lastFreshProbeAt");
            boolean failed = "FAILED".equals(String.valueOf(NamedCrewBuiltStepHeightRetentionGameTests.field(goal,"lastProbe")));
            boolean exact = action != null && goal.getDebugSummary().startsWith("terrain BREAK/BREAKING")
                    && NamedCrewBuiltStepHeightRetentionGameTests.actionPos(action,"sourcePos").equals(source)
                    && NamedCrewBuiltStepHeightRetentionGameTests.actionPos(action,"blockPos").equals(obstruction)
                    && NamedCrewBuiltStepHeightRetentionGameTests.actionPos(action,"standPos").equals(source.up());
            var objective = goal.getObjective();
            if (armed[0] < 0 && exact && plan != null && progress > warm+4 && total > progress+20
                    && proofCount[0]>0 && freshAt == executorTick && now-executorTick<=1 && failed
                    && actor.isOnGround() && actor.getBlockPos().equals(source)
                    && NamedCrewBuiltStepHeightRetentionGameTests.hasFootSupport(c,actor)
                    && Boolean.TRUE.equals(NamedCrewBuiltStepHeightRetentionGameTests.field(goal,"plannedRouteReserved"))
                    && goal.hasTerrainAccessPrivilege() && objective != null && objective.target() == player
                    && objective.position().equals(player.getBlockPos())
                    && c.getWorld().getBlockState(obstruction).isOf(Blocks.STONE)) {
                armed[0]=tick; armedProgress[0]=progress; warmup[0]=warm; duration[0]=total;
                starts[0]=goal.getBreachStarts(); generation[0]=gen; originalAction[0]=action; originalPlan[0]=plan;
                stage[0]=1;
                CrossedNomad.LOGGER.info("COMPULSORY_OVERHEAD_WITNESS tick={} actor={} player={} obstruction={} source={} progress={}/{} warmup={} fresh={} exec={} generation={} proofCount={}",
                        tick,actorId,playerId,obstruction,source,progress,total,warm,freshAt,executorTick,gen,proofCount[0]);
            }
            if (stage[0]==1 && player.getBlockPos().getX()==source.getX()) {
                crossed[0]=tick; crossProgress[0]=progress; stage[0]=2;
                CrossedNomad.LOGGER.info("COMPULSORY_OVERHEAD_CROSS tick={} target={} support={} progress={} fresh={} executor={}",
                        tick,player.getBlockPos(),player.getBlockPos().down(),progress,freshAt,executorTick);
            }
            if (stage[0]==2 && c.getRelative(player.getPos()).x<=7.5D) stage[0]=3;
            if (armed[0]>=0 && completed[0]<0 && c.getWorld().getBlockState(obstruction).isOf(Blocks.STONE)) {
                boolean sameCycle = action==originalAction[0] && plan==originalPlan[0] && gen==generation[0]
                        && progress>=Math.max(armedProgress[0],lastProgress[0])
                        && total==duration[0] && warm==warmup[0];
                uninterrupted[0] &= sameCycle;
                if (sameCycle && freshAt==executorTick && failed) {
                    lastProgress[0]=progress;
                    if (crossed[0]>=0 && tick>crossed[0] && progress>crossProgress[0]
                            && retainedProgress[0]<0) {
                        retainedProgress[0]=progress;
                        CrossedNomad.LOGGER.info("COMPULSORY_OVERHEAD_RETAIN tick={} generation={} progress={}/{} fresh={} executor={}",
                                tick,gen,progress,total,freshAt,executorTick);
                    }
                }
                String reason=String.valueOf(NamedCrewBuiltStepHeightRetentionGameTests.field(goal,"lastTerrainCancellation"));
                long at=(Long)NamedCrewBuiltStepHeightRetentionGameTests.field(goal,"lastTerrainCancellationAt");
                if (crossed[0]>=0 && canceled[0]<0 && now-at<=1 && reason.equals("objective-changed-or-target-drift")
                        && lastProgress[0]>warmup[0] && (plan!=originalPlan[0] || gen!=generation[0])
                        && actor.getBlockPos().equals(source) && actor.isOnGround()) {
                    canceled[0]=tick; cancelWorldTick[0]=at;
                    newTargetFailed[0]=failed && freshAt==at;
                    CrossedNomad.LOGGER.info("COMPULSORY_OVERHEAD_CANCEL tick={} crossed={} discarded={} warmup={} fresh={} cancellation={} newFailed={} progress={} generation={}",
                            tick,crossed[0],lastProgress[0],warmup[0],freshAt,at,newTargetFailed[0],progress,gen);
                }
                if (canceled[0]>=0 && exact && plan!=originalPlan[0] && progress>warm
                        && failed && freshAt==executorTick) reselected[0]=true;
            }
            if (completed[0]<0 && c.getWorld().getBlockState(obstruction).isAir()) {
                c.assertTrue(armed[0]>=0 && crossed[0]>=0 && actor.getBlockPos().equals(source)
                                && failed && freshAt==executorTick && actor.getBuildBlocksAvailable()==material,
                        "INVALID_COMPULSORY_OVERHEAD unexpected commit without exact witness");
                completed[0]=tick;
                CrossedNomad.LOGGER.info("COMPULSORY_OVERHEAD_COMMIT tick={} cancel={} starts={} fresh={} material={}",
                        tick,canceled[0],goal.getBreachStarts(),freshAt,actor.getBuildBlocksAvailable());
            }
            if (completed[0]>=0 && actor.isOnGround()
                    && actor.getY()>=player.getBlockY()-.1D
                    && NamedCrewBuiltStepHeightRetentionGameTests.hasFootSupport(c,actor)
                    && actor.squaredDistanceTo(player)<=36 && travel[0]>=1.0D) {
                c.assertTrue(c.getWorld().getBlockState(player.getBlockPos().down()).isOf(Blocks.BEDROCK),
                        "INVALID_COMPULSORY_OVERHEAD target support lost");
                if (canceled[0]>=0) {
                    c.assertTrue(newTargetFailed[0] && reselected[0] && goal.getBreachStarts()>starts[0],
                            "INVALID_COMPULSORY_OVERHEAD cancellation lacks exact fresh/reselected proof");
                    c.throwGameTestException("COMPULSORY_OVERHEAD_RED same obligatory obstruction discarded real mining="
                            +(lastProgress[0]-warmup[0])+" cancellation="+canceled[0]+" commit="+completed[0]+" upper="+tick);
                }
                c.assertTrue(uninterrupted[0] && retainedProgress[0]>crossProgress[0]
                                && lastProgress[0]==duration[0]-1 && goal.getBreachStarts()==starts[0]
                                && completed[0]-armed[0]>=duration[0]-armedProgress[0]-1,
                        "COMPULSORY_OVERHEAD_RED interrupted generation/progress, altered duration or new start");
                CrossedNomad.LOGGER.info("COMPULSORY_OVERHEAD_PASS armed={} cross={} commit={} upper={} duration={} warmup={} travel={} generation={} crossingProgress={} retainedProgress={} finalProgress={}",
                        armed[0],crossed[0],completed[0],tick,duration[0],warmup[0],travel[0],generation[0],crossProgress[0],retainedProgress[0],lastProgress[0]);
                actor.discard();player.discard();c.complete();return;
            }
            if(tick%25==0) CrossedNomad.LOGGER.info("COMPULSORY_OVERHEAD_TRACE tick={} stage={} armed={} cross={} cancel={} commit={} progress={}/{} warmup={} proof={} actor={} player={} state={}",
                    tick,stage[0],armed[0],crossed[0],canceled[0],completed[0],progress,total,warm,proofCount[0],actor.getPos(),player.getPos(),goal.getDebugStateKey());
            if(tick>=780) c.throwGameTestException("INVALID_COMPULSORY_OVERHEAD missing full feasible route witness armed="
                    +armed[0]+" cross="+crossed[0]+" cancel="+canceled[0]+" commit="+completed[0]+" proof="+proofCount[0]);
        });
    }

    @GameTest(templateName = ARENA, batchId = "w11_compulsory_overhead_zero_support_loss",
            tickLimit = 240, required = true)
    public void namedRetainedOverheadCancelsWhenIndependentTargetSupportIsLost(TestContext c) {
        runCompulsoryOverheadNegative(c, false);
    }

    @GameTest(templateName = ARENA, batchId = "w11_compulsory_overhead_zero_target_replacement",
            tickLimit = 240, required = true)
    public void namedRetainedOverheadCannotTransferToReplacementTarget(TestContext c) {
        runCompulsoryOverheadNegative(c, true);
    }

    private void runCompulsoryOverheadNegative(TestContext c, boolean replaceTarget) {
        NamedCrewBuiltStepHeightRetentionGameTests.prepareArena(c);
        for (int x = 7; x <= 9; x++) for (int z = 6; z <= 8; z++) {
            if (x == 8 && z == 7) continue;
            for (int y = 2; y <= 3; y++) c.setBlockState(new BlockPos(x,y,z), Blocks.BEDROCK);
        }
        BlockPos source = c.getAbsolutePos(new BlockPos(8,2,7));
        BlockPos obstruction = source.up(2);
        c.setBlockState(new BlockPos(8,4,7), Blocks.STONE);
        // The roof above the shaft is NOT the obstruction. Exit sideways
        // at y4, then use the separate physical staircase around the roof.
        for (int x = 5; x <= 8; x++) for (int z = 5; z <= 9; z++)
            c.setBlockState(new BlockPos(x,6,z), Blocks.BEDROCK);
        for (int z = 7; z <= 10; z++) c.setBlockState(new BlockPos(9,3,z), Blocks.BEDROCK);
        c.setBlockState(new BlockPos(10,4,7), Blocks.BEDROCK);
        c.setBlockState(new BlockPos(11,5,7), Blocks.BEDROCK);
        for (int x = 5; x <= 12; x++) for (int z = 10; z <= 11; z++)
            c.setBlockState(new BlockPos(x,6,z), Blocks.BEDROCK);
        for (int z = 7; z <= 10; z++) c.setBlockState(new BlockPos(12,6,z), Blocks.BEDROCK);
        var player = c.createMockPlayer(GameMode.SURVIVAL);
        player.refreshPositionAndAngles(c.getAbsolute(new Vec3d(7.5,7,7.5)),0,0);
        player.setInvulnerable(true); player.setOnGround(true);
        var actor = spawn(c, new BlockPos(8,2,7), player);
        actor.addCommandTag("crossed_nomad.terrain_debug");
        actor.addCommandTag("crossed_nomad.ground_pursuit_debug");
        var goal = actor.getTraversalGoal();
        goal.p43EnableGameTestEvents();
        Object executor = cornerReplayRead(NamedCrewBuiltStepHeightRetentionGameTests.field(goal,"breach"), "executor", false);
        UUID actorId = actor.getUuid(), playerId = player.getUuid();
        int material = actor.getBuildBlocksAvailable();
        Vec3d[] previous = {actor.getPos(), player.getPos()};
        String reason = replaceTarget ? "target" : "support";
        int[] armed = {-1}, generation = {-1}, cross = {-1}, intervene = {-1}, lastProgress = {-1};
        Object[] originalAction = {null}, originalPlan = {null};
        BlockPos[] lostSupport = {null};
        PlayerEntity[] replacement = {null};
        c.runAtEveryTick(() -> {
            int tick = (int)c.getTick();
            long now = c.getWorld().getTime();
            Vec3d local = c.getRelative(player.getPos());
            double dx = armed[0]>=0 && intervene[0]<0 && local.x<8.5D ? .065D : 0.0D;
            double dz = dx==0 ? (local.z>7.70D ? -.025D
                    : local.z<7.30D ? .025D : tick%32<16 ? .025D : -.025D) : 0.0D;
            if (intervene[0]<0 || replaceTarget) player.move(MovementType.SELF,new Vec3d(dx,-.08D,dz));
            else player.move(MovementType.SELF,new Vec3d(0,-.08D,.025D));
            if (replacement[0]!=null) replacement[0].move(MovementType.SELF,
                    new Vec3d(tick%16<8?.025D:-.025D,-.08D,0));
            double playerStep=player.getPos().distanceTo(previous[1]);
            c.assertTrue(actor.isAlive() && actor.getUuid().equals(actorId)
                            && player.isAlive() && player.getUuid().equals(playerId)
                            && actor.getPos().distanceTo(previous[0])<=1.15D
                            && !NamedCrewBuiltStepHeightRetentionGameTests.insideSolid(c,actor)
                            && c.getWorld().getBlockState(obstruction).isOf(Blocks.STONE)
                            && actor.getBuildBlocksAvailable()==material,
                    "OVERHEAD_NEGATIVE_RED unexpected mutation or actor identity "+reason+" tick="+tick);
            if (intervene[0]<0) c.assertTrue(actor.getTarget()==player && actor.isValidLiveTarget(player)
                            && player.isOnGround() && playerStep>=.02D && playerStep<=.07D
                            && c.getWorld().getBlockState(player.getBlockPos().down()).isOf(Blocks.BEDROCK)
                            && player.getBlockY()>=obstruction.getY()+3
                            && !NamedCrewBuiltStepHeightRetentionGameTests.insideSolid(c,player),
                    "INVALID_OVERHEAD_NEGATIVE target continuity "+reason);
            previous[0]=actor.getPos(); previous[1]=player.getPos();
            goal.p43DrainGameTestEvents();
            Object action=NamedCrewBuiltStepHeightRetentionGameTests.field(goal,"pendingAction");
            Object plan=cornerReplayRead(executor,"plan",false);
            int progress=(Integer)cornerReplayRead(executor,"actionTicks",false);
            int warm=(Integer)cornerReplayRead(executor,"actionWarmupTicks",false);
            int total=(Integer)cornerReplayRead(executor,"requiredActionTicks",false);
            int gen=(Integer)cornerReplayRead(executor,"actionStateGeneration",false);
            long fresh=(Long)NamedCrewBuiltStepHeightRetentionGameTests.field(goal,"lastFreshProbeAt");
            long exec=(Long)cornerReplayRead(executor,"lastTerrainTickAt",false);
            boolean failed="FAILED".equals(String.valueOf(NamedCrewBuiltStepHeightRetentionGameTests.field(goal,"lastProbe")));
            var objective=goal.getObjective();
            boolean exact=action!=null && plan!=null && goal.getDebugSummary().startsWith("terrain BREAK/BREAKING")
                    && NamedCrewBuiltStepHeightRetentionGameTests.actionPos(action,"sourcePos").equals(source)
                    && NamedCrewBuiltStepHeightRetentionGameTests.actionPos(action,"blockPos").equals(obstruction)
                    && NamedCrewBuiltStepHeightRetentionGameTests.actionPos(action,"standPos").equals(source.up())
                    && actor.isOnGround() && actor.getBlockPos().equals(source)
                    && NamedCrewBuiltStepHeightRetentionGameTests.hasFootSupport(c,actor)
                    && goal.hasTerrainAccessPrivilege()
                    && Boolean.TRUE.equals(NamedCrewBuiltStepHeightRetentionGameTests.field(goal,"plannedRouteReserved"))
                    && failed && fresh==exec && now-exec<=1;
            if (armed[0]<0 && exact && progress>warm+4 && total>progress+55
                    && objective!=null && objective.target()==player && objective.position().equals(player.getBlockPos())) {
                armed[0]=tick; generation[0]=gen; originalAction[0]=action; originalPlan[0]=plan;
                lastProgress[0]=progress;
                CrossedNomad.LOGGER.info("OVERHEAD_NEGATIVE_ARM reason={} tick={} actor={} player={} progress={}/{} warmup={} generation={} fresh={}",
                        reason,tick,actorId,playerId,progress,total,warm,gen,fresh);
            }
            if (armed[0]>=0 && intervene[0]<0) {
                c.assertTrue(action==originalAction[0] && plan==originalPlan[0] && gen==generation[0]
                                && progress>=lastProgress[0] && progress<total-15,
                        "INVALID_OVERHEAD_NEGATIVE lost owned mining before intervention "+reason);
                lastProgress[0]=progress;
                if (player.getBlockPos().getX()==source.getX() && player.getBlockPos().getZ()==source.getZ()
                        && objective!=null && objective.target()==player && objective.position().equals(player.getBlockPos())
                        && exact && c.getRelative(player.getPos()).x>=8.45D) {
                    cross[0]=tick; intervene[0]=tick;
                    CrossedNomad.LOGGER.info("OVERHEAD_NEGATIVE_WITNESS reason={} tick={} target={} support={} progress={}/{} generation={} fresh={} exec={}",
                            reason,tick,player.getBlockPos(),player.getBlockPos().down(),progress,total,gen,fresh,exec);
                    if (replaceTarget) {
                        replacement[0]=c.createMockPlayer(GameMode.SURVIVAL);
                        replacement[0].refreshPositionAndAngles(c.getAbsolute(new Vec3d(7.5,7,8.5)),0,0);
                        replacement[0].setInvulnerable(true); replacement[0].setOnGround(true);
                        c.assertTrue(!replacement[0].getUuid().equals(playerId)
                                        && c.getWorld().getBlockState(replacement[0].getBlockPos().down()).isOf(Blocks.BEDROCK),
                                "INVALID_OVERHEAD_NEGATIVE replacement support/identity");
                        actor.setTarget(replacement[0]);
                    } else {
                        lostSupport[0]=player.getBlockPos().down();
                        c.assertTrue(lostSupport[0].getY()>obstruction.getY()
                                        && c.getWorld().getBlockState(lostSupport[0]).isOf(Blocks.BEDROCK),
                                "INVALID_OVERHEAD_NEGATIVE no independent support to remove");
                        c.getWorld().setBlockState(lostSupport[0],Blocks.AIR.getDefaultState());
                    }
                }
            }
            if (intervene[0]>=0 && tick>=intervene[0]+4) {
                c.assertTrue(gen!=generation[0] && plan!=originalPlan[0] && action!=originalAction[0],
                        "OVERHEAD_NEGATIVE_RED stale initialized action survived "+reason);
                if (replaceTarget) c.assertTrue(actor.getTarget()==replacement[0]
                                && actor.isValidLiveTarget(replacement[0]) && replacement[0].isOnGround()
                                && (objective==null || objective.target()!=player),
                        "OVERHEAD_NEGATIVE_RED stale target authority");
                else c.assertTrue(c.getWorld().getBlockState(lostSupport[0]).isAir(),
                        "OVERHEAD_NEGATIVE_RED support unexpectedly restored");
                CrossedNomad.LOGGER.info("OVERHEAD_NEGATIVE_PASS reason={} armed={} cross={} tick={} oldGeneration={} generation={} material={} oldProgress={}",
                        reason,armed[0],cross[0],tick,generation[0],gen,actor.getBuildBlocksAvailable(),lastProgress[0]);
                actor.discard(); player.discard(); if(replacement[0]!=null) replacement[0].discard(); c.complete(); return;
            }
            if(tick>=200) c.throwGameTestException("INVALID_OVERHEAD_NEGATIVE no qualified interruption "+reason
                    +" armed="+armed[0]+" cross="+cross[0]+" progress="+progress);
        });
    }

    /**
     * Separate reduced physical witness for the missing bounded monotonic
     * X-Z-X excavation proof. Same local corridor geometry as the historical
     * eight-head fixture, but only two obligatory head cells in this new
     * test. Its shorter work sequence isolates proof admission from the
     * historical deadline. No injected route or observer path search.
     */
    @GameTest(templateName = ARENA, batchId = "w11_bounded_two_turn_excavation",
            tickLimit = 740, required = true)
    public void namedProvesAndExcavatesRealTwoTurnCorridor(TestContext c) {
        runBoundedTwoTurnExcavation(c, false);
    }

    @GameTest(templateName = ARENA, batchId = "w11_bounded_two_turn_excavation_sealed",
            tickLimit = 330, required = true)
    public void namedRejectsFacadeDamageWhenTwoTurnCorridorIsSealed(TestContext c) {
        runBoundedTwoTurnExcavation(c, true);
    }

    private void runBoundedTwoTurnExcavation(TestContext c, boolean sealed) {
        for (int x=1; x<=30; x++) for (int z=1; z<=13; z++) {
            c.setBlockState(new BlockPos(x,1,z),Blocks.BEDROCK);
            for (int y=2; y<=10; y++) c.setBlockState(new BlockPos(x,y,z),Blocks.BEDROCK);
        }
        for (int x=3; x<=17; x++) for (int y=2; y<=3; y++)
            c.setBlockState(new BlockPos(x,y,3),Blocks.AIR);
        for (int z=3; z<=8; z++) for (int y=2; y<=3; y++)
            c.setBlockState(new BlockPos(17,y,z),Blocks.AIR);
        for (int x=17; x<=28; x++) for (int y=2; y<=3; y++)
            c.setBlockState(new BlockPos(x,y,8),Blocks.AIR);
        BlockPos[] heads = {c.getAbsolutePos(new BlockPos(9,3,3)),
                c.getAbsolutePos(new BlockPos(10,3,3))};
        c.setBlockState(new BlockPos(9,3,3),Blocks.STONE);
        c.setBlockState(new BlockPos(10,3,3),Blocks.STONE);
        if (sealed) for (int y=2; y<=3; y++)
            c.setBlockState(new BlockPos(17,y,5),Blocks.BEDROCK);
        PlayerEntity player=c.createMockPlayer(GameMode.SURVIVAL);
        player.refreshPositionAndAngles(c.getAbsolute(new Vec3d(25.5,2,8.5)),0,0);
        player.setInvulnerable(true); player.setOnGround(true);
        NamedCrewCrossedEntity mob=spawn(c,new BlockPos(7,2,3),player);
        mob.addCommandTag("crossed_nomad.terrain_debug");
        var goal=mob.getTraversalGoal();
        goal.p43EnableGameTestEvents();
        Object executor=cornerReplayRead(NamedCrewBuiltStepHeightRetentionGameTests.field(goal,"breach"),"executor",false);
        UUID id=mob.getUuid(), runnerId=player.getUuid();
        int material=mob.getBuildBlocksAvailable();
        Vec3d[] previous={mob.getPos(),player.getPos()};
        double[] travel={0};
        int[] removed={0}, attempts={0}, accepted={0}, rejected={0}, priorProgress={-1}, priorTotal={-1};
        BlockPos[] priorBlock={null};
        boolean[] pocket={false}, turned={false};
        c.runAtEveryTick(()->{
            int tick=(int)c.getTick();
            player.move(MovementType.SELF,new Vec3d(tick%80<40?.055D:-.055D,-.08D,0));
            double step=player.getPos().distanceTo(previous[1]); travel[0]+=step;
            c.assertTrue(mob.isAlive() && mob.getUuid().equals(id) && mob.getTarget()==player
                            && player.isAlive() && player.getUuid().equals(runnerId)
                            && mob.isValidLiveTarget(player) && player.isOnGround()
                            && step>=.05D && step<=.06D
                            && mob.getPos().distanceTo(previous[0])<=1.15D
                            && !c.getWorld().getBlockCollisions(mob,mob.getBoundingBox().contract(.015D)).iterator().hasNext()
                            && !NamedCrewBuiltStepHeightRetentionGameTests.insideSolid(c,player)
                            && mob.getBuildBlocksAvailable()==material,
                    "INVALID_TWO_TURN_PHYSICS sealed="+sealed+" tick="+tick);
            previous[0]=mob.getPos();previous[1]=player.getPos();
            int localX=mob.getBlockX()-c.getAbsolutePos(BlockPos.ORIGIN).getX();
            int localZ=mob.getBlockZ()-c.getAbsolutePos(BlockPos.ORIGIN).getZ();
            pocket[0]|=localX>=8 && localZ==3 && mob.isOnGround();
            turned[0]|=localX==17 && localZ>=5 && mob.isOnGround();
            boolean failed="FAILED".equals(String.valueOf(NamedCrewBuiltStepHeightRetentionGameTests.field(goal,"lastProbe")));
            long fresh=(Long)NamedCrewBuiltStepHeightRetentionGameTests.field(goal,"lastFreshProbeAt");
            for (var e:goal.p43DrainGameTestEvents()) {
                if ("RESULT".equals(e.get("type")) && "TERRAIN_BREAK".equals(e.get("site"))) {
                    if (failed && ((Number)e.get("serverTick")).longValue()==fresh) {
                        attempts[0]++;
                        if ("ACTION".equals(e.get("outcome"))) accepted[0]++;
                        else if ("NO_ACTION".equals(e.get("outcome"))) rejected[0]++;
                        CrossedNomad.LOGGER.info("TWO_TURN_PLAN sealed={} tick={} fresh={} event={}",sealed,tick,fresh,e);
                    }
                }
            }
            Object action=NamedCrewBuiltStepHeightRetentionGameTests.field(goal,"pendingAction");
            int progress=(Integer)cornerReplayRead(executor,"actionTicks",false);
            int total=(Integer)cornerReplayRead(executor,"requiredActionTicks",false);
            int warmup=(Integer)cornerReplayRead(executor,"actionWarmupTicks",false);
            long executorTick=(Long)cornerReplayRead(executor,"lastTerrainTickAt",false);
            int nowRemoved=0;
            for (BlockPos head:heads) if (c.getWorld().getBlockState(head).isAir()) nowRemoved++;
            if (nowRemoved>removed[0]) {
                c.assertTrue(!sealed && nowRemoved==removed[0]+1 && priorBlock[0]!=null
                                && priorBlock[0].equals(heads[removed[0]])
                                && c.getWorld().getBlockState(priorBlock[0]).isAir()
                                && priorTotal[0]>0 && priorProgress[0]==priorTotal[0]-1
                                && failed && fresh==executorTick && accepted[0]>0
                                && mob.isOnGround() && NamedCrewBuiltStepHeightRetentionGameTests.hasFootSupport(c,mob),
                        "TWO_TURN_RED unauthorized or truncated actual excavation sealed="+sealed+" tick="+tick);
                removed[0]=nowRemoved;
                CrossedNomad.LOGGER.info("TWO_TURN_COMMIT tick={} head={} removed={} duration={} fresh={} material={}",
                        tick,priorBlock[0],removed[0],priorTotal[0],fresh,material);
            }
            if (action!=null && goal.getDebugSummary().startsWith("terrain BREAK/BREAKING") && total>0
                    && failed && fresh==executorTick) {
                BlockPos block=NamedCrewBuiltStepHeightRetentionGameTests.actionPos(action,"blockPos");
                c.assertTrue(!sealed && removed[0]<heads.length && block.equals(heads[removed[0]])
                                && total==warmup+mob.getEffectiveBlockBreakTicks(
                                        com.branrod.crossednomad.util.CrossedBlockBreakHelper.BreakTier.MEDIUM),
                        "TWO_TURN_RED unrelated obstruction or altered duration");
                priorBlock[0]=block;priorProgress[0]=progress;priorTotal[0]=total;
            }
            if (sealed) c.assertTrue(removed[0]==0 && goal.getBreachStarts()==0
                            && goal.getConstructionStarts()==0 && accepted[0]==0,
                    "TWO_TURN_SEALED_RED blind facade work");
            if (!sealed && mob.isOnGround() && localX>=20 && localZ==8 && mob.distanceTo(player)<=6D) {
                c.assertTrue(pocket[0] && turned[0] && removed[0]==heads.length && travel[0]>=3
                                && goal.getBreachStarts()>=heads.length && accepted[0]>0
                                && NamedCrewBuiltStepHeightRetentionGameTests.hasFootSupport(c,mob),
                        "INVALID_TWO_TURN_SUCCESS");
                CrossedNomad.LOGGER.info("TWO_TURN_PASS tick={} removed={} accepted={} attempts={} starts={} travel={}",
                        tick,removed[0],accepted[0],attempts[0],goal.getBreachStarts(),travel[0]);
                mob.discard();player.discard();c.complete();return;
            }
            if (tick%50==0) CrossedNomad.LOGGER.info("TWO_TURN_TRACE sealed={} tick={} removed={} pos={} attempts={} accepted={} rejected={} state={}",
                    sealed,tick,removed[0],c.getRelative(mob.getPos()),attempts[0],accepted[0],rejected[0],goal.getDebugStateKey());
            if (tick>=(sealed?300:700)) {
                c.assertTrue(pocket[0] && travel[0]>=3 && goal.getFreshProbeCount()>2 && attempts[0]>0,
                        "INVALID_TWO_TURN_WITNESS sealed="+sealed+" attempts="+attempts[0]);
                if (sealed) {
                    c.assertTrue(rejected[0]>0 && removed[0]==0 && accepted[0]==0,
                            "INVALID_TWO_TURN_SEALED missing denied continuation");
                    CrossedNomad.LOGGER.info("TWO_TURN_SEALED_PASS tick={} attempts={} rejected={} removed={}",tick,attempts[0],rejected[0],removed[0]);
                    mob.discard();player.discard();c.complete();return;
                }
                c.throwGameTestException("TWO_TURN_RED actual compulsory corridor removed="+removed[0]
                        +" accepted="+accepted[0]+" rejected="+rejected[0]+" starts="+goal.getBreachStarts()
                        +" x="+localX+" z="+localZ+" travel="+travel[0]);
            }
        });
    }

    /** Independent beyond-local-horizon staged excavation and protected-turn control. */
    @GameTest(templateName = ARENA, batchId = "w11_beyond_local_two_turn",
            tickLimit = 940, required = true)
    public void namedProvesTwoTurnBeyondLocalSearchRadius(TestContext c) {
        runBeyondLocalTwoTurnExcavation(c, false);
    }

    @GameTest(templateName = ARENA, batchId = "w11_beyond_local_two_turn_sealed",
            tickLimit = 330, required = true)
    public void namedRejectsFacadeWhenBeyondLocalTurnIsSealed(TestContext c) {
        runBeyondLocalTwoTurnExcavation(c, true);
    }

    private void runBeyondLocalTwoTurnExcavation(TestContext c, boolean sealed) {
        int radius=com.branrod.crossednomad.pressure.PressureSettings.getTerrainHorizontalPlanRadius();
        c.assertTrue(radius==20,"INVALID_BEYOND_LOCAL_TURN_CONFIG radius="+radius);
        // At first source x4 the entire local search stops at x24.  The first
        // real turn is x25; the same-Manhattan continuation remains in the
        // existing rolling proof horizon. Both axis-only orderings hit bedrock.
        c.assertTrue(25-4>radius,"INVALID_BEYOND_LOCAL_TURN_HORIZON");
        for (int x=1; x<=30; x++) for (int z=1; z<=13; z++) {
            c.setBlockState(new BlockPos(x,1,z),Blocks.BEDROCK);
            for (int y=2; y<=10; y++) c.setBlockState(new BlockPos(x,y,z),Blocks.BEDROCK);
        }
        for (int x=3; x<=25; x++) for (int y=2; y<=3; y++)
            c.setBlockState(new BlockPos(x,y,3),Blocks.AIR);
        for (int z=3; z<=8; z++) for (int y=2; y<=3; y++)
            c.setBlockState(new BlockPos(25,y,z),Blocks.AIR);
        for (int x=25; x<=29; x++) for (int y=2; y<=3; y++)
            c.setBlockState(new BlockPos(x,y,8),Blocks.AIR);
        BlockPos[] heads = {c.getAbsolutePos(new BlockPos(5,3,3)),
                c.getAbsolutePos(new BlockPos(6,3,3))};
        c.setBlockState(new BlockPos(5,3,3),Blocks.STONE);
        c.setBlockState(new BlockPos(6,3,3),Blocks.STONE);
        if (sealed) for (int y=2; y<=3; y++)
            c.setBlockState(new BlockPos(25,y,5),Blocks.BEDROCK);
        PlayerEntity player=c.createMockPlayer(GameMode.SURVIVAL);
        player.refreshPositionAndAngles(c.getAbsolute(new Vec3d(26.2,2,8.5)),0,0);
        player.setInvulnerable(true); player.setOnGround(true);
        NamedCrewCrossedEntity mob=spawn(c,new BlockPos(3,2,3),player);
        mob.addCommandTag("crossed_nomad.terrain_debug");
        var goal=mob.getTraversalGoal();
        goal.p43EnableGameTestEvents();
        Object executor=cornerReplayRead(NamedCrewBuiltStepHeightRetentionGameTests.field(goal,"breach"),"executor",false);
        UUID id=mob.getUuid(), runnerId=player.getUuid();
        int material=mob.getBuildBlocksAvailable();
        Vec3d[] previous={mob.getPos(),player.getPos()};
        double[] travel={0};
        int[] removed={0}, attempts={0}, accepted={0}, rejected={0}, priorProgress={-1}, priorTotal={-1};
        BlockPos[] priorBlock={null};
        boolean[] pocket={false}, turned={false};
        c.runAtEveryTick(()->{
            int tick=(int)c.getTick();
            player.move(MovementType.SELF,new Vec3d(tick%80<40?.055D:-.055D,-.08D,0));
            double step=player.getPos().distanceTo(previous[1]); travel[0]+=step;
            c.assertTrue(mob.isAlive() && mob.getUuid().equals(id) && mob.getTarget()==player
                            && player.isAlive() && player.getUuid().equals(runnerId)
                            && mob.isValidLiveTarget(player) && player.isOnGround()
                            && step>=.05D && step<=.06D
                            && mob.getPos().distanceTo(previous[0])<=1.15D
                            && !c.getWorld().getBlockCollisions(mob,mob.getBoundingBox().contract(.015D)).iterator().hasNext()
                            && !NamedCrewBuiltStepHeightRetentionGameTests.insideSolid(c,player)
                            && mob.getBuildBlocksAvailable()==material,
                    "INVALID_BEYOND_LOCAL_TURN_PHYSICS sealed="+sealed+" tick="+tick);
            previous[0]=mob.getPos();previous[1]=player.getPos();
            int localX=mob.getBlockX()-c.getAbsolutePos(BlockPos.ORIGIN).getX();
            int localZ=mob.getBlockZ()-c.getAbsolutePos(BlockPos.ORIGIN).getZ();
            pocket[0]|=localX>=4 && localZ==3 && mob.isOnGround();
            turned[0]|=localX==25 && localZ>=5 && mob.isOnGround();
            boolean failed="FAILED".equals(String.valueOf(NamedCrewBuiltStepHeightRetentionGameTests.field(goal,"lastProbe")));
            long fresh=(Long)NamedCrewBuiltStepHeightRetentionGameTests.field(goal,"lastFreshProbeAt");
            for (var e:goal.p43DrainGameTestEvents()) {
                if ("RESULT".equals(e.get("type")) && "TERRAIN_BREAK".equals(e.get("site"))) {
                    if (failed && ((Number)e.get("serverTick")).longValue()==fresh) {
                        attempts[0]++;
                        if ("ACTION".equals(e.get("outcome"))) {
                            if (removed[0]==0) c.assertTrue(localX>=3 && localX<=4 && localZ==3
                                            && 25-localX>radius && player.isOnGround(),
                                    "INVALID_BEYOND_LOCAL_TURN_FIRST_PLAN_SOURCE x="+localX+" z="+localZ);
                            accepted[0]++;
                        }
                        else if ("NO_ACTION".equals(e.get("outcome"))) rejected[0]++;
                        CrossedNomad.LOGGER.info("BEYOND_LOCAL_TURN_PLAN sealed={} tick={} fresh={} event={}",sealed,tick,fresh,e);
                    }
                }
            }
            Object action=NamedCrewBuiltStepHeightRetentionGameTests.field(goal,"pendingAction");
            int progress=(Integer)cornerReplayRead(executor,"actionTicks",false);
            int total=(Integer)cornerReplayRead(executor,"requiredActionTicks",false);
            int warmup=(Integer)cornerReplayRead(executor,"actionWarmupTicks",false);
            long executorTick=(Long)cornerReplayRead(executor,"lastTerrainTickAt",false);
            int nowRemoved=0;
            for (BlockPos head:heads) if (c.getWorld().getBlockState(head).isAir()) nowRemoved++;
            if (nowRemoved>removed[0]) {
                c.assertTrue(!sealed && nowRemoved==removed[0]+1 && priorBlock[0]!=null
                                && priorBlock[0].equals(heads[removed[0]])
                                && c.getWorld().getBlockState(priorBlock[0]).isAir()
                                && priorTotal[0]>0 && priorProgress[0]==priorTotal[0]-1
                                && failed && fresh==executorTick && accepted[0]>0
                                && mob.isOnGround() && NamedCrewBuiltStepHeightRetentionGameTests.hasFootSupport(c,mob),
                        "BEYOND_LOCAL_TURN_RED unauthorized or truncated actual excavation sealed="+sealed+" tick="+tick);
                removed[0]=nowRemoved;
                CrossedNomad.LOGGER.info("BEYOND_LOCAL_TURN_COMMIT tick={} head={} removed={} duration={} fresh={} material={}",
                        tick,priorBlock[0],removed[0],priorTotal[0],fresh,material);
            }
            if (action!=null && goal.getDebugSummary().startsWith("terrain BREAK/BREAKING") && total>0
                    && failed && fresh==executorTick) {
                BlockPos block=NamedCrewBuiltStepHeightRetentionGameTests.actionPos(action,"blockPos");
                c.assertTrue(!sealed && removed[0]<heads.length && block.equals(heads[removed[0]])
                                && total==warmup+mob.getEffectiveBlockBreakTicks(
                                        com.branrod.crossednomad.util.CrossedBlockBreakHelper.BreakTier.MEDIUM),
                        "BEYOND_LOCAL_TURN_RED unrelated obstruction or altered duration");
                priorBlock[0]=block;priorProgress[0]=progress;priorTotal[0]=total;
            }
            if (sealed) c.assertTrue(removed[0]==0 && goal.getBreachStarts()==0
                            && goal.getConstructionStarts()==0 && accepted[0]==0,
                    "BEYOND_LOCAL_TURN_SEALED_RED blind facade work");
            if (!sealed && mob.isOnGround() && localX>=25 && localZ==8 && mob.distanceTo(player)<=6D) {
                c.assertTrue(pocket[0] && turned[0] && removed[0]==heads.length && travel[0]>=3
                                && goal.getBreachStarts()>=heads.length && accepted[0]>0
                                && NamedCrewBuiltStepHeightRetentionGameTests.hasFootSupport(c,mob),
                        "INVALID_BEYOND_LOCAL_TURN_SUCCESS");
                CrossedNomad.LOGGER.info("BEYOND_LOCAL_TURN_PASS tick={} removed={} accepted={} attempts={} starts={} travel={}",
                        tick,removed[0],accepted[0],attempts[0],goal.getBreachStarts(),travel[0]);
                mob.discard();player.discard();c.complete();return;
            }
            if (tick%50==0) CrossedNomad.LOGGER.info("BEYOND_LOCAL_TURN_TRACE sealed={} tick={} removed={} pos={} attempts={} accepted={} rejected={} state={}",
                    sealed,tick,removed[0],c.getRelative(mob.getPos()),attempts[0],accepted[0],rejected[0],goal.getDebugStateKey());
            if (tick>=(sealed?300:900)) {
                c.assertTrue(pocket[0] && travel[0]>=3 && goal.getFreshProbeCount()>2 && attempts[0]>0,
                        "INVALID_BEYOND_LOCAL_TURN_WITNESS sealed="+sealed+" attempts="+attempts[0]);
                if (sealed) {
                    c.assertTrue(rejected[0]>0 && removed[0]==0 && accepted[0]==0,
                            "INVALID_BEYOND_LOCAL_TURN_SEALED missing denied continuation");
                    CrossedNomad.LOGGER.info("BEYOND_LOCAL_TURN_SEALED_PASS tick={} attempts={} rejected={} removed={}",tick,attempts[0],rejected[0],removed[0]);
                    mob.discard();player.discard();c.complete();return;
                }
                c.throwGameTestException("BEYOND_LOCAL_TURN_RED actual compulsory corridor removed="+removed[0]
                        +" accepted="+accepted[0]+" rejected="+rejected[0]+" starts="+goal.getBreachStarts()
                        +" x="+localX+" z="+localZ+" travel="+travel[0]);
            }
        });
    }

    /**
     * Diagnostic only: the actual final head of the historical corridor,
     * with preceding heads already clear in this independent arena.
     * No injected navigation, velocity, actor movement or mutation.
     */
    @GameTest(templateName = ARENA, batchId = "w11_final_head_elbow_motion_audit",
            tickLimit = 660, required = true)
    public void namedMeasuresActualFinalHeadAndGroundedElbowExit(TestContext c) {
        auditMappedElbowBytecode();
        for (int x=1; x<=30; x++) for (int z=1; z<=13; z++) {
            c.setBlockState(new BlockPos(x,1,z),Blocks.BEDROCK);
            for (int y=2; y<=10; y++) c.setBlockState(new BlockPos(x,y,z),Blocks.BEDROCK);
        }
        for (int x=3; x<=17; x++) for (int y=2; y<=3; y++)
            c.setBlockState(new BlockPos(x,y,3),Blocks.AIR);
        for (int z=3; z<=8; z++) for (int y=2; y<=3; y++)
            c.setBlockState(new BlockPos(17,y,z),Blocks.AIR);
        for (int x=17; x<=28; x++) for (int y=2; y<=3; y++)
            c.setBlockState(new BlockPos(x,y,8),Blocks.AIR);
        c.setBlockState(new BlockPos(16,3,3),Blocks.STONE);
        BlockPos head=c.getAbsolutePos(new BlockPos(16,3,3));
        BlockPos source=c.getAbsolutePos(new BlockPos(15,2,3));
        PlayerEntity player=c.createMockPlayer(GameMode.SURVIVAL);
        player.refreshPositionAndAngles(c.getAbsolute(new Vec3d(25.5,2,8.5)),0,0);
        player.setInvulnerable(true); player.setOnGround(true);
        NamedCrewCrossedEntity mob=spawn(c,new BlockPos(14,2,3),player);
        mob.addCommandTag("crossed_nomad.final_elbow_audit");
        var goal=mob.getTraversalGoal();
        goal.p43EnableGameTestEvents();
        Object executor=cornerReplayRead(NamedCrewBuiltStepHeightRetentionGameTests.field(goal,"breach"),"executor",false);
        var request=(com.branrod.crossednomad.util.CrossedNavigationRequest)mob.getNavigation();
        UUID actorId=mob.getUuid(), playerId=player.getUuid();
        int material=mob.getBuildBlocksAvailable();
        Vec3d[] previous={mob.getPos(),player.getPos()};
        int[] start={-1},commit={-1},last={0},generation={-1},startsAtCommit={-1};
        int[] admitted={0}, groundedFrames={0}, ownedFrames={0};
        Object[] originalPlan={null},originalAction={null};
        double[] travel={0},exitTravel={0},maxStep={0},maxVelocity={0};
        Vec3d[] commitPosition={null};
        boolean[] firstTurn={false};
        CrossedNomad.LOGGER.info("ELBOW_AUDIT_ORIGIN actor={} player={} origin={} head={} source={} width={} height={} start={}",
                actorId,playerId,c.getAbsolutePos(BlockPos.ORIGIN),head,source,mob.getWidth(),mob.getHeight(),mob.getPos());
        c.runAtEveryTick(()->{
            int tick=(int)c.getTick();
            long now=c.getWorld().getTime();
            player.move(MovementType.SELF,new Vec3d(tick%80<40?.055D:-.055D,-.08D,0));
            double runnerStep=player.getPos().distanceTo(previous[1]);
            double actorStep=mob.getPos().distanceTo(previous[0]);
            travel[0]+=runnerStep;
            c.assertTrue(mob.isAlive() && mob.getUuid().equals(actorId) && mob.getTarget()==player
                            && mob.isValidLiveTarget(player) && player.isAlive() && player.getUuid().equals(playerId)
                            && player.isOnGround() && runnerStep>=.05D && runnerStep<=.06D
                            && actorStep<=1.15D && mob.getBuildBlocksAvailable()==material
                            && !c.getWorld().getBlockCollisions(mob,mob.getBoundingBox().contract(.015D)).iterator().hasNext()
                            && !NamedCrewBuiltStepHeightRetentionGameTests.insideSolid(c,player),
                    "INVALID_ELBOW_AUDIT physical continuity tick="+tick);
            previous[0]=mob.getPos();previous[1]=player.getPos();
            boolean failed="FAILED".equals(String.valueOf(NamedCrewBuiltStepHeightRetentionGameTests.field(goal,"lastProbe")));
            long fresh=(Long)NamedCrewBuiltStepHeightRetentionGameTests.field(goal,"lastFreshProbeAt");
            for(var e:goal.p43DrainGameTestEvents()) {
                if("RESULT".equals(e.get("type")) && "TERRAIN_BREAK".equals(e.get("site"))
                        && "ACTION".equals(e.get("outcome")) && failed
                        && ((Number)e.get("serverTick")).longValue()==fresh) {
                    admitted[0]++;
                    CrossedNomad.LOGGER.info("ELBOW_AUDIT_PLAN tick={} fresh={} event={}",tick,fresh,e);
                }
            }
            Object action=NamedCrewBuiltStepHeightRetentionGameTests.field(goal,"pendingAction");
            Object plan=cornerReplayRead(executor,"plan",false);
            int progress=(Integer)cornerReplayRead(executor,"actionTicks",false);
            int total=(Integer)cornerReplayRead(executor,"requiredActionTicks",false);
            int warmup=(Integer)cornerReplayRead(executor,"actionWarmupTicks",false);
            int gen=(Integer)cornerReplayRead(executor,"actionStateGeneration",false);
            long exec=(Long)cornerReplayRead(executor,"lastTerrainTickAt",false);
            if (progress>0 && total>0 && commit[0]<0) {
                c.assertTrue(action!=null && plan!=null && total==170 && warmup==30
                                && NamedCrewBuiltStepHeightRetentionGameTests.actionPos(action,"blockPos").equals(head)
                                && NamedCrewBuiltStepHeightRetentionGameTests.actionPos(action,"sourcePos").equals(source)
                                && NamedCrewBuiltStepHeightRetentionGameTests.actionPos(action,"standPos").equals(head.down())
                                && failed && fresh==exec && now-exec<=1 && admitted[0]>0
                                && mob.isOnGround() && NamedCrewBuiltStepHeightRetentionGameTests.hasFootSupport(c,mob),
                        "INVALID_ELBOW_AUDIT not original exact initialized action tick="+tick);
                if(start[0]<0) {
                    start[0]=tick;generation[0]=gen;originalAction[0]=action;originalPlan[0]=plan;
                    CrossedNomad.LOGGER.info("ELBOW_AUDIT_START tick={} world={} actor={} progress={}/{} warmup={} generation={} fresh={} exec={}",
                            tick,now,mob.getPos(),progress,total,warmup,gen,fresh,exec);
                }
                c.assertTrue(gen==generation[0] && action==originalAction[0] && plan==originalPlan[0]
                                && progress==last[0]+1,
                        "INVALID_ELBOW_AUDIT changed exact generation/progress tick="+tick);
                last[0]=progress;
            }
            if(commit[0]<0 && c.getWorld().getBlockState(head).isAir()) {
                c.assertTrue(start[0]>=0 && last[0]==169 && tick-start[0]==169
                                && failed && fresh==exec && mob.isOnGround()
                                && NamedCrewBuiltStepHeightRetentionGameTests.hasFootSupport(c,mob),
                        "INVALID_ELBOW_AUDIT actual commit lacked exact 170 tick authority");
                commit[0]=tick;commitPosition[0]=mob.getPos();startsAtCommit[0]=goal.getBreachStarts();
                CrossedNomad.LOGGER.info("ELBOW_AUDIT_COMMIT tick={} world={} pos={} velocity={} generation={} prior={} fresh={} exec={} material={}",
                        tick,now,mob.getPos(),mob.getVelocity(),generation[0],last[0],fresh,exec,material);
            }
            Path live=mob.getNavigation().getCurrentPath();
            Object owned=NamedCrewBuiltStepHeightRetentionGameTests.field(goal,"ownedPath");
            long ownedRevision=(Long)NamedCrewBuiltStepHeightRetentionGameTests.field(goal,"ownedRequest");
            boolean exactOwner=live!=null && live==owned && ownedRevision==request.crossedNomad$getRequestRevision();
            int x=mob.getBlockX()-c.getAbsolutePos(BlockPos.ORIGIN).getX();
            int z=mob.getBlockZ()-c.getAbsolutePos(BlockPos.ORIGIN).getZ();
            if(commit[0]>=0) {
                if(tick>commit[0])exitTravel[0]+=actorStep;
                maxStep[0]=Math.max(maxStep[0],actorStep);
                maxVelocity[0]=Math.max(maxVelocity[0],mob.getVelocity().horizontalLength());
                if(mob.isOnGround())groundedFrames[0]++;
                if(exactOwner)ownedFrames[0]++;
                firstTurn[0]|=x==17 && z>=5 && mob.isOnGround();
                c.assertTrue(c.getWorld().getBlockState(head).isAir() && goal.getBreachStarts()==startsAtCommit[0]
                                && goal.getConstructionStarts()==0 && action==null && plan==null,
                        "INVALID_ELBOW_AUDIT extra work after final head");
            }
            if(tick<30 || progress>=167 || commit[0]>=0) {
                CrossedNomad.LOGGER.info("ELBOW_AUDIT_FRAME tick={} world={} pos={} velocity={} step={} grounded={} sprint={} fluid={} vehicle={} ownerGoals={} path={} reaches={} index={} request={} ownedRequest={} exactOwner={} attr={} speed={} effects={} fresh={} probe={}",
                        tick,now,c.getRelative(mob.getPos()),mob.getVelocity(),actorStep,mob.isOnGround(),mob.isSprinting(),
                        mob.isInFluid(),mob.hasVehicle(),GameTestEntityAccess.runningMoveGoals(mob).stream().map(g->g.getClass().getName()).toList(),
                        live==null?"none":System.identityHashCode(live),live!=null&&live.reachesTarget(),
                        live==null?-1:live.getCurrentNodeIndex(),request.crossedNomad$getRequestRevision(),ownedRevision,exactOwner,
                        mob.getAttributeValue(net.minecraft.entity.attribute.EntityAttributes.GENERIC_MOVEMENT_SPEED),mob.getMovementSpeed(),
                        mob.getStatusEffects(),fresh,goal.getDebugStateKey());
            }
            if(commit[0]>=0 && mob.isOnGround() && x>=20 && z==8 && mob.distanceTo(player)<=6.0D) {
                c.assertTrue(firstTurn[0] && travel[0]>=3 && ownedFrames[0]>0
                                && NamedCrewBuiltStepHeightRetentionGameTests.hasFootSupport(c,mob),
                        "INVALID_ELBOW_AUDIT missing physical turn or owned exit");
                CrossedNomad.LOGGER.info("ELBOW_AUDIT_PASS start={} commit={} exit={} elapsed={} commitPos={} finalPos={} exitTravel={} maxStep={} maxVelocity={} groundedFrames={} ownedFrames={} runnerTravel={} material={}",
                        start[0],commit[0],tick,tick-commit[0],commitPosition[0],mob.getPos(),exitTravel[0],
                        maxStep[0],maxVelocity[0],groundedFrames[0],ownedFrames[0],travel[0],material);
                mob.discard();player.discard();c.complete();return;
            }
            if(tick>=620)c.throwGameTestException("INVALID_ELBOW_AUDIT missing actual final commit/exit start="+start[0]+" commit="+commit[0]);
        });
    }

    /** javap the mapped class resources on the exact hosted Java21 runtime.
     * Resource bytes are not claimed to be post-mixin class definitions.
     * The opt-in travel/move observers below separately attest live execution.
     */
    private static void auditMappedElbowBytecode() {
        if(Runtime.version().feature()!=21)throw new AssertionError("ELBOW_AUDIT requires Java21");
        Class<?>[] classes={net.minecraft.entity.LivingEntity.class,net.minecraft.entity.mob.MobEntity.class,
                net.minecraft.entity.ai.control.MoveControl.class,net.minecraft.entity.ai.pathing.EntityNavigation.class,
                net.minecraft.entity.Entity.class,net.minecraft.block.Block.class};
        java.util.Set<String> methods=java.util.Set.of("travel","applyMovementInput","getMovementSpeed",
                "getOffGroundSpeed","getFrictionInfluencedSpeed","jump","tickMovement","tickNewAi",
                "setMovementSpeed","setSprinting","pushAwayFrom","move","moveTo","strafeTo","tick",
                "continueFollowingPath","updateVelocity","movementInputToVelocity","adjustMovementForCollisions",
                "getVelocityMultiplier","getStepHeight","getSlipperiness","getJumpVelocity","getGravity","getFinalGravity");
        for(Class<?> type:classes) {
            String resource="/"+type.getName().replace('.','/')+".class";
            java.nio.file.Path tmp=null;
            try(var stream=type.getResourceAsStream(resource)) {
                if(stream==null)throw new AssertionError("Missing mapped class "+resource);
                byte[] bytes=stream.readAllBytes();
                String hash=java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(bytes));
                CrossedNomad.LOGGER.info("ELBOW_BYTECODE_CLASS name={} java={} bytes={} sha256={} resource={} codeSource={}",
                        type.getName(),Runtime.version(),bytes.length,hash,type.getResource(resource),type.getProtectionDomain().getCodeSource());
                tmp=java.nio.file.Files.createTempFile("crossed-elbow-", ".class");
                java.nio.file.Files.write(tmp,bytes);
                String javap=java.nio.file.Path.of(System.getProperty("java.home"),"bin","javap").toString();
                Process process=new ProcessBuilder(javap,"-c","-p",tmp.toString()).redirectErrorStream(true).start();
                String output=new String(process.getInputStream().readAllBytes(),java.nio.charset.StandardCharsets.UTF_8);
                if(process.waitFor()!=0)throw new AssertionError("Mapped javap failed "+type.getName()+": "+output);
                String header=null;
                StringBuilder code=new StringBuilder();
                java.util.Set<String> found=new java.util.TreeSet<>();
                for(String line:output.split("\\R")) {
                    if(line.startsWith("  ") && !line.startsWith("   ") && line.stripTrailing().endsWith(";")) {
                        if(header!=null)CrossedNomad.LOGGER.info("ELBOW_BYTECODE_METHOD {} {}\n{}",type.getName(),header,code);
                        header=null;code.setLength(0);
                        for(String name:methods)if(line.contains(" "+name+"(")) {
                            header=line.strip();found.add(name);break;
                        }
                    } else if(header!=null)code.append(line).append('\n');
                }
                if(header!=null)CrossedNomad.LOGGER.info("ELBOW_BYTECODE_METHOD {} {}\n{}",type.getName(),header,code);
                CrossedNomad.LOGGER.info("ELBOW_BYTECODE_METHODS name={} found={}",type.getName(),found);
                String essential=type==net.minecraft.entity.LivingEntity.class?"travel":
                        type==net.minecraft.entity.mob.MobEntity.class?"setMovementSpeed":
                        type==net.minecraft.entity.ai.control.MoveControl.class?"tick":
                        type==net.minecraft.entity.ai.pathing.EntityNavigation.class?"tick":
                        type==net.minecraft.entity.Entity.class?"move":"getSlipperiness";
                if(!found.contains(essential))throw new AssertionError("Missing mapped bytecode method "+type.getName()+"."+essential);
            } catch(Exception failure) {
                throw new AssertionError("ELBOW_AUDIT bytecode resource failure "+type.getName(),failure);
            } finally {
                if(tmp!=null)try{java.nio.file.Files.deleteIfExists(tmp);}catch(java.io.IOException failure){throw new AssertionError(failure);}
            }
        }
    }

    private static String lowerCobble(TestContext c) {
        var supports = new java.util.ArrayList<BlockPos>();
        for (int x = 1; x <= 30; x++) for (int z = 1; z <= 13; z++) {
            for (int y = 2; y <= 9; y++) {
                BlockPos p = new BlockPos(x, y, z);
                if (c.getWorld().getBlockState(c.getAbsolutePos(p)).isOf(Blocks.COBBLESTONE)) {
                    supports.add(p);
                }
            }
        }
        return supports.toString();
    }

    private static NamedCrewCrossedEntity spawn(TestContext c, BlockPos pos, PlayerEntity player) {
        NamedCrewCrossedEntity mob = c.spawnEntity(ModEntities.NAMED_CREW_CROSSED, pos);
        GameTestEntityAccess.restoreDefaultGoals(mob);
        GameTestEntityAccess.clearTargetGoals(mob);
        mob.refreshPositionAndAngles(c.getAbsolute(new Vec3d(pos.getX()+0.5, pos.getY(), pos.getZ()+0.5)), -90, 0);
        mob.setPersistent();
        mob.setOnGround(true);
        mob.refreshBuildBlockBudget();
        mob.setTarget(player);
        return mob;
    }
}
