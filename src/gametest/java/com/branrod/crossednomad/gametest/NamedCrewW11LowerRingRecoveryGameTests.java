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
        int[] upper = {-1, -1}, paid = {0}, qualifiedApproaches = {0}, usefulStairProofs = {0};
        int[] safeLowerPartials = {0}, progressingLowerPartials = {0}, apronInPartial = {0},
                actualLowerAdoptions = {0}, flankStairProofs = {0};
        long[] previousProbe = {-1};
        var paidCells = new java.util.HashSet<BlockPos>();
        var landedCells = new java.util.HashSet<BlockPos>();
        String[] latest = {"none"};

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
            if (builder.isOnGround() && paidCells.contains(builder.getBlockPos().down())) {
                landedCells.add(builder.getBlockPos().down());
                if (firstLandingAt[0] < 0) firstLandingAt[0] = tick;
            }
            boolean onNaturalApron = builder.isOnGround() && builder.getBlockX() == entry.getX()
                    && builder.getBlockY() == entry.getY() && builder.getBlockZ() >= minZ
                    && builder.getBlockZ() <= maxZ && c.getWorld().getBlockState(builder.getBlockPos().down()).isOf(Blocks.STONE);
            if (onNaturalApron && apronAt[0] < 0) apronAt[0] = tick;

            // Observe only at new admitted native probes. Neither query
            // issues a navigation command, reserves a claim, or changes a block.
            var goal = builder.getTraversalGoal();
            long probes = goal.getFreshProbeCount();
            if (probes > 0 && probes != previousProbe[0] && builder.isOnGround()
                    && firstLandingAt[0] < 0) {
                previousProbe[0] = probes;
                Path approach = com.branrod.crossednomad.util.CrossedNaturalPathProbe
                        .findFreshPathTo(builder, entry, 0);
                boolean safeApproach = approach != null && approach.reachesTarget()
                        && approach.getEnd() != null && approach.getEnd().getBlockPos().equals(entry)
                        && CrossedNavigationHelper.isEntireTerrainSafeNamedPursuitPath(builder, approach, 3);
                if (safeApproach) qualifiedApproaches[0]++;
                Path targetPath = com.branrod.crossednomad.util.CrossedNaturalPathProbe
                        .findFreshPathTo(builder, player, 1);
                BlockPos end = targetPath == null || targetPath.getEnd() == null
                        ? null : targetPath.getEnd().getBlockPos();
                // The Named target-reaching safety overload intentionally
                // rejects every partial. Use the exact ordinary safety
                // predicates that the production Goal uses for incomplete paths.
                boolean safePartial = end != null && !targetPath.reachesTarget() && !targetPath.isFinished()
                        && CrossedNavigationHelper.isImmediateTerrainSafePath(builder, targetPath,
                                builder.getMaximumPlannedDrop())
                        && CrossedNavigationHelper.isEntireTerrainSafePath(builder, targetPath,
                                builder.getMaximumPlannedDrop());
                var nativeNodes = terracePathCells(targetPath);
                var liveNodes = terracePathCells(builder.getNavigation().getCurrentPath());
                var entryNodes = terracePathCells(approach);
                boolean includesApron = nativeNodes.stream().anyMatch(p -> p.getX() == entry.getX()
                        && p.getY() == entry.getY() && p.getZ() >= minZ && p.getZ() <= maxZ);
                int maxY = nativeNodes.stream().mapToInt(BlockPos::getY).max().orElse(Integer.MIN_VALUE);
                var goalObjective = goal.getObjective();
                Vec3d objectiveCenter = Vec3d.ofBottomCenter(goalObjective == null
                        ? player.getBlockPos() : goalObjective.position());
                boolean progressing = safePartial && !end.equals(builder.getBlockPos())
                        && Vec3d.ofBottomCenter(end).squaredDistanceTo(builder.getPos()) > .25D
                        && Vec3d.ofBottomCenter(end).squaredDistanceTo(objectiveCenter) + 1.0D
                            < builder.getPos().squaredDistanceTo(objectiveCenter);
                if (safePartial) safeLowerPartials[0]++;
                if (progressing) progressingLowerPartials[0]++;
                if (includesApron) apronInPartial[0]++;
                if (progressing && !liveNodes.isEmpty() && liveNodes.get(liveNodes.size()-1).equals(end)
                        && !includesApron) actualLowerAdoptions[0]++;
                // A certificate may only be evaluated from the actor's REAL
                // current grounded stand and genuine native endpoint. Never
                // move the actor or create a synthetic path to inspect the apron.
                boolean proof = safePartial && inspectTerraceStairProof(builder, player, end);
                if (proof && onNaturalApron) usefulStairProofs[0]++;
                if (proof && !onNaturalApron) flankStairProofs[0]++;
                latest[0] = "tick=" + tick + " actor=" + builder.getPos() + " runner=" + player.getPos()
                        + " apron=" + onNaturalApron + " nativeEntry=" + safeApproach
                        + " nativePartial=" + safePartial + " progressing=" + progressing
                        + " nativeEnd=" + end + " maxPathY=" + maxY + " includesApron=" + includesApron
                        + " entryNodes=" + entryNodes + " nativeNodes=" + nativeNodes + " liveNodes=" + liveNodes
                        + " completeStairProof=" + proof + " goal=" + goal.getDebugStateKey();
                CrossedNomad.LOGGER.info("W11_TERRACE_EARLY_PROBE {}", latest[0]);
            }
            // Read-only sparse probes at fixed physical samples. The production
            // Goal and its native navigation remain untouched; no route is
            // installed, no block or permit is written, no recovery is changed.
            if (tick == 2 || tick == 22 || tick == 80 || tick == 160 || tick == 180
                    || tick == 200 || tick == 240 || tick == 320 || tick == 400 || tick == 500 || tick == 580) {
                var followerGoal = follower.getTraversalGoal();
                var objective = followerGoal.getObjective();
                Path live = follower.getNavigation().getCurrentPath();
                Path targetPath = com.branrod.crossednomad.util.CrossedNaturalPathProbe.findFreshPathTo(follower, player, 1);
                Path approach = com.branrod.crossednomad.util.CrossedNaturalPathProbe.findFreshPathTo(follower, entry, 0);
                BlockPos highest = paidCells.stream().max(java.util.Comparator.comparingInt(BlockPos::getY)).orElse(null);
                BlockPos top = highest == null || highest.getY() + 2 != upperY ? null
                        : new BlockPos(wallX, upperY, highest.getZ());
                Path topPath = top == null ? null
                        : com.branrod.crossednomad.util.CrossedNaturalPathProbe.findFreshPathTo(follower, top, 0);
                var targetNodes = terracePathCells(targetPath);
                String route = objective == null ? "none" : com.branrod.crossednomad.util.CrossedTerrainCoordinator
                        .getSharedRouteDebugSummary(follower, objective.position(), objective.token());
                boolean yield = objective != null && !targetNodes.isEmpty()
                        && com.branrod.crossednomad.util.CrossedTerrainCoordinator.shouldYieldToSharedRoute(
                            follower, objective.position(), objective.token(), targetNodes);
                boolean ownsLive = false;
                long ownedRevision = -1L, actualRevision = -1L;
                try {
                    var pathField = followerGoal.getClass().getDeclaredField("ownedPath");
                    var revisionField = followerGoal.getClass().getDeclaredField("ownedRequest");
                    pathField.setAccessible(true);
                    revisionField.setAccessible(true);
                    ownedRevision = revisionField.getLong(followerGoal);
                    actualRevision = ((com.branrod.crossednomad.util.CrossedNavigationRequest) follower.getNavigation())
                            .crossedNomad$getRequestRevision();
                    ownsLive = live != null && pathField.get(followerGoal) == live && ownedRevision == actualRevision;
                } catch (ReflectiveOperationException ex) {
                    throw new IllegalStateException("Cannot observe exact follower route ownership", ex);
                }
                CrossedNomad.LOGGER.info(
                        "W11_TERRACE_FOLLOWER tick={} actor={} runner={} paid={} top={} material={} goal={} route={} yield={} ownLive={} revisions={}/{} target={} entry={} topPath={} live={}",
                        tick, follower.getPos(), player.getPos(), paid[0], top, follower.getBuildBlockBudgetDebugSummary(),
                        followerGoal.getDebugStateKey(), route, yield, ownsLive, ownedRevision, actualRevision,
                        terraceFollowerPathReceipt(follower, targetPath, paidCells),
                        terraceFollowerPathReceipt(follower, approach, paidCells),
                        terraceFollowerPathReceipt(follower, topPath, paidCells),
                        terraceFollowerPathReceipt(follower, live, paidCells));
            }
            if (tick % 20 == 0) CrossedNomad.LOGGER.info(
                    "W11_TERRACE_EARLY_TRACE tick={} builder={} follower={} runner={} apron={} paid={} landings={} upper={} state={}",
                    tick, builder.getPos(), follower.getPos(), player.getPos(), apronAt[0], paid[0],
                    landedCells, java.util.Arrays.toString(upper), goal.getDebugStateKey());
            if (upper[0] >= 0 && upper[1] >= 0 && builder.squaredDistanceTo(player) <= 100.0D) {
                c.assertTrue(paid[0] > 0 && landedCells.size() >= 2,
                        "real paid supports and repeated grounded paid landings are required");
                c.assertTrue(travel[0] > 5.0D, "runner must have moved continuously during ascent");
                CrossedNomad.LOGGER.info(
                        "W11_TERRACE_EARLY_PASS apron={} firstPaid={} firstLanding={} approaches={} proofs={} upper={} paid={} travel={}",
                        apronAt[0], firstPaidAt[0], firstLandingAt[0], qualifiedApproaches[0],
                        usefulStairProofs[0], java.util.Arrays.toString(upper), paid[0], travel[0]);
                builder.discard(); follower.discard(); player.discard(); c.complete();
                return;
            }
            if (tick >= 600) c.throwGameTestException(
                    (usefulStairProofs[0] == 0 ? "W11_TERRACE_EARLY_NO_APRON_WITNESS"
                            : "W11_TERRACE_EARLY_ASCENT_RED") + " apron=" + apronAt[0] + " firstPaid=" + firstPaidAt[0]
                    + " firstLanding=" + firstLandingAt[0] + " nativeApproaches=" + qualifiedApproaches[0]
                    + " nativeStairProofs=" + usefulStairProofs[0] + " flankStairProofs=" + flankStairProofs[0]
                    + " safeLowerPartials=" + safeLowerPartials[0] + " progressingLowerPartials=" + progressingLowerPartials[0]
                    + " apronInPartial=" + apronInPartial[0] + " actualLowerAdoptions=" + actualLowerAdoptions[0]
                    + " recoveryDue=" + followerRecoveryDue + " paid=" + paid[0]
                    + " paidLandings=" + landedCells + " upper=" + java.util.Arrays.toString(upper)
                    + " builder=" + builder.getPos() + " follower=" + follower.getPos()
                    + " runner=" + player.getPos() + " lastEarlyProbe=" + latest[0]
                    + " current=" + goal.getDebugStateKey());
        });
    }

    private static String terraceFollowerPathReceipt(NamedCrewCrossedEntity mob, Path path,
            java.util.Set<BlockPos> paidCells) {
        if (path == null) return "null";
        var cells = terracePathCells(path);
        int maxY = cells.stream().mapToInt(BlockPos::getY).max().orElse(Integer.MIN_VALUE);
        long paidContacts = cells.stream().filter(p -> paidCells.contains(p.down())).count();
        int drop = mob.getMaximumPlannedDrop();
        return "reaches=" + path.reachesTarget() + ",finished=" + path.isFinished()
                + ",len=" + path.getLength() + ",index=" + path.getCurrentNodeIndex()
                + ",end=" + (path.getEnd() == null ? null : path.getEnd().getBlockPos())
                + ",maxY=" + maxY + ",paidContacts=" + paidContacts
                + ",ordinaryImmediate=" + CrossedNavigationHelper.isImmediateTerrainSafePath(mob, path, drop)
                + ",ordinaryEntire=" + CrossedNavigationHelper.isEntireTerrainSafePath(mob, path, drop)
                + ",namedEntire=" + CrossedNavigationHelper.isEntireTerrainSafeNamedPursuitPath(mob, path, drop)
                + ",nodes=" + cells;
    }

    private static java.util.List<BlockPos> terracePathCells(Path path) {
        var nodes = new java.util.ArrayList<BlockPos>();
        if (path != null) for (int i = path.getCurrentNodeIndex(); i < path.getLength(); i++) {
            nodes.add(path.getNode(i).getBlockPos());
        }
        return nodes;
    }

    private static boolean inspectTerraceStairProof(NamedCrewCrossedEntity builder,
            PlayerEntity player, BlockPos nativeEnd) {
        // Existing package-private read-only certificate; its detour witness
        // is the actual native endpoint above, never a manufactured path.
        try {
            var method = Class.forName("com.branrod.crossednomad.entity.ai.CrossedTerrainPlanner")
                    .getDeclaredMethod("certifyFrontWallTopOut", com.branrod.crossednomad.entity.Crossed.class,
                            BlockPos.class, BlockPos.class, java.util.Set.class, double.class,
                            net.minecraft.util.math.Direction.class, net.minecraft.util.math.Direction.class);
            method.setAccessible(true);
            var result = (java.util.Optional<?>) method.invoke(null, builder, player.getBlockPos(), nativeEnd,
                    java.util.Set.of(), 2.25D, null, null);
            if (result.isEmpty()) return false;
            var actionsMethod = result.get().getClass().getDeclaredMethod("actions");
            actionsMethod.setAccessible(true);
            for (Object action : (java.util.List<?>) actionsMethod.invoke(result.get())) {
                var typeMethod = action.getClass().getDeclaredMethod("type");
                typeMethod.setAccessible(true);
                if ("PLACE_STEP".equals(String.valueOf(typeMethod.invoke(action)))) return true;
            }
            return false;
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Cannot observe terrace certificate", e);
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
