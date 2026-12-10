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
     * Reduced physical reproduction of the bounded terrace's natural side pocket:
     * standing-height approach, solid head obstruction, then a real turning
     * corridor to a distant same-height moving player. Bedrock confines the
     * independent fixture so an unrelated climb cannot hide the missing proof.
     * No changes to the original terrace or any existing test.
     */
    @GameTest(templateName = ARENA, batchId = "terrace_low_ceiling_turning_pursuit",
            tickLimit = 1620, required = true)
    public void namedRecoversLowCeilingSidePocketTowardMovingPlayer(TestContext c) {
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
        var heads=new java.util.ArrayList<BlockPos>();
        for (int x=9; x<=16; x++) {
            BlockPos head=new BlockPos(x,3,3);
            c.setBlockState(head,Blocks.STONE);
            heads.add(c.getAbsolutePos(head));
        }
        PlayerEntity player=c.createMockPlayer(GameMode.SURVIVAL);
        player.refreshPositionAndAngles(c.getAbsolute(new Vec3d(25.5,2,8.5)),0,0);
        player.setInvulnerable(true);
        player.setOnGround(true);
        NamedCrewCrossedEntity mob=spawn(c,new BlockPos(7,2,3),player);
        var id=mob.getUuid();
        Vec3d[] previous={mob.getPos(),player.getPos()};
        double[] runnerTravel={0};
        int[] maxRemoved={0}, partialFrames={0};
        int[] maxX={7};
        boolean[] pocket={false};
        java.util.Map<String,Integer> phaseTicks=new java.util.TreeMap<>();
        java.util.Map<String,Long> phaseProbes=new java.util.TreeMap<>();
        long[] priorProbes={0L};
        int[] lastCleared={0}, lastActionTicks={-1};
        Object goal=mob.getTraversalGoal();
        Object breach=traceRead(goal,"breach");
        Object executor=traceRead(breach,"executor");
        c.runAtEveryTick(()->{
            int tick=(int)c.getTick();
            player.move(MovementType.SELF,new Vec3d(tick%80<40?0.055:-0.055,-0.08,0));
            runnerTravel[0]+=player.getPos().distanceTo(previous[1]);
            c.assertTrue(mob.isAlive()&&mob.getUuid().equals(id)&&mob.getTarget()==player
                    && player.isAlive()&&player.isOnGround()
                    && mob.getPos().distanceTo(previous[0])<=1.15
                    && !c.getWorld().getBlockCollisions(mob,mob.getBoundingBox().contract(0.015)).iterator().hasNext(),
                    "INVALID_TERRACE_POCKET_PHYSICS tick="+tick);
            previous[0]=mob.getPos(); previous[1]=player.getPos();
            int localX=mob.getBlockX()-c.getAbsolutePos(BlockPos.ORIGIN).getX();
            int localZ=mob.getBlockZ()-c.getAbsolutePos(BlockPos.ORIGIN).getZ();
            maxX[0]=Math.max(maxX[0],localX);
            pocket[0]|=localX>=8&&localZ==3&&mob.isOnGround();
            Path live=mob.getNavigation().getCurrentPath();
            if(live!=null&&!live.reachesTarget()&&!live.isFinished())partialFrames[0]++;
            int removed=0;
            for(BlockPos head:heads)if(c.getWorld().getBlockState(head).isAir())removed++;
            maxRemoved[0]=Math.max(maxRemoved[0],removed);
            int actionTicks=(Integer)traceRead(executor,"actionTicks");
            int required=(Integer)traceRead(executor,"requiredActionTicks");
            int warmup=(Integer)traceRead(executor,"actionWarmupTicks");
            long recoveryUntil=(Long)traceRead(mob,"terrainBreakRecoveryUntil");
            boolean active=traceRead(executor,"plan")!=null;
            Object pending=traceRead(goal,"pendingAction");
            String phase=recoveryUntil>c.getWorld().getTime()?"mandatory-recovery":
                    active?(required<=0?"active-preinitialization":actionTicks<=warmup?"warmup":"mining"):
                    pending!=null?"pending-approach":"route-or-replan";
            long probes=mob.getTraversalGoal().getFreshProbeCount();
            phaseTicks.merge(phase,1,Integer::sum);
            phaseProbes.merge(phase,probes-priorProbes[0],Long::sum);
            priorProbes[0]=probes;
            if(removed!=lastCleared[0]||actionTicks<lastActionTicks[0]||tick%50==0){
                CrossedNomad.LOGGER.info("POCKET_PHASE tick={} removed={} phase={} actionTicks={}/{} warmup={} recoveryUntil={} pending={} pos={} probes={} tier={} effectiveBreakTicks={} executorDecision={}",
                        tick,removed,phase,actionTicks,required,warmup,recoveryUntil,pending,
                        c.getRelative(mob.getPos()),probes,
                        pending==null?"none":traceRead(pending,"breakTier"),
                        pending==null?-1:mob.getEffectiveBlockBreakTicks((com.branrod.crossednomad.util.CrossedBlockBreakHelper.BreakTier)traceRead(pending,"breakTier")),
                        traceRead(executor,"lastDecision"));
            }
            lastCleared[0]=removed;lastActionTicks[0]=actionTicks;
            if(tick%100==0)CrossedNomad.LOGGER.info("TERRACE_POCKET_TRACE tick={} x={} z={} removed={} partialFrames={} goal={}",tick,localX,localZ,removed,partialFrames[0],mob.getTraversalGoal().getDebugStateKey());
            if(mob.isOnGround()&&localX>=20&&localZ==8&&mob.distanceTo(player)<=6.0){
                c.assertTrue(pocket[0]&&maxRemoved[0]==heads.size()&&runnerTravel[0]>=3
                        && mob.getTraversalGoal().getBreachStarts()>0,
                        "INVALID_TERRACE_POCKET_SUCCESS");
                CrossedNomad.LOGGER.info("POCKET_PHASE_SUMMARY ticks={} probes={}",phaseTicks,phaseProbes);
                CrossedNomad.LOGGER.info("TERRACE_POCKET_PASS tick={} cleared={} runnerTravel={} partialFrames={}",tick,maxRemoved[0],runnerTravel[0],partialFrames[0]);
                mob.discard();player.discard();c.complete();return;
            }
            if(tick>=1580){
                CrossedNomad.LOGGER.info("POCKET_PHASE_SUMMARY ticks={} probes={}",phaseTicks,phaseProbes);
                c.assertTrue(pocket[0]&&runnerTravel[0]>=3&&mob.getTraversalGoal().getFreshProbeCount()>2,
                        "INVALID_TERRACE_POCKET_WITNESS x="+maxX[0]+" travel="+runnerTravel[0]);
                c.throwGameTestException("TERRACE_POCKET_RED x="+localX+" z="+localZ
                        +" cleared="+maxRemoved[0]+" partialFrames="+partialFrames[0]
                        +" runnerTravel="+runnerTravel[0]+" goal="+mob.getTraversalGoal().getDebugStateKey());
            }
        });
    }

    private static Object traceRead(Object target,String field){
        for(Class<?> type=target.getClass();type!=null;type=type.getSuperclass()){
            try{
                var f=type.getDeclaredField(field);f.setAccessible(true);return f.get(target);
            }catch(NoSuchFieldException ignored){}catch(ReflectiveOperationException e){throw new AssertionError(e);}
        }
        throw new AssertionError("Missing diagnostic field "+field);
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
