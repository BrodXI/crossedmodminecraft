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
     * The older reusable staircase fixture releases its followers only after
     * top-out. Here a material-empty original follower may use a lower paid
     * prefix while the real builder is still extending the same staircase.
     * Independent native path observations never issue movement or mutate terrain.
     */
    @GameTest(templateName = ARENA, batchId = "w11_live_paid_prefix_reuse",
            tickLimit = 540, required = true)
    public void namedFollowerUsesPaidPrefixBeforeBuilderTopOut(TestContext c) {
        for (int x = 1; x <= 30; x++) for (int z = 2; z <= 13; z++) {
            c.setBlockState(new BlockPos(x, 0, z), Blocks.BEDROCK);
            c.setBlockState(new BlockPos(x, 1, z), Blocks.STONE);
        }
        for (int x = 6; x <= 30; x++) for (int z = 6; z <= 13; z++)
            for (int y = 2; y <= 8; y++) c.setBlockState(new BlockPos(x, y, z), Blocks.BEDROCK);
        PlayerEntity player = c.createMockPlayer(GameMode.SURVIVAL);
        player.refreshPositionAndAngles(c.getAbsolute(new Vec3d(20.5, 9, 12.5)), 0, 0);
        player.setInvulnerable(true);
        player.setOnGround(true);
        NamedCrewCrossedEntity builder = spawn(c, new BlockPos(5, 2, 6), player);
        NamedCrewCrossedEntity follower = spawn(c, new BlockPos(5, 2, 4), player);
        // Stage the original follower outside the construction footprint,
        // as in the established reusable-stair fixture. No body override.
        follower.setAiDisabled(true);
        while (follower.consumeBuildBlock()) {}
        follower.addCommandTag("crossed_nomad.ground_pursuit_debug");
        UUID builderId = builder.getUuid(), followerId = follower.getUuid();
        int initialMaterial = builder.getBuildBlocksAvailable();
        BlockPos first = c.getAbsolutePos(new BlockPos(5, 2, 7));
        int upperY = c.getAbsolutePos(new BlockPos(6, 9, 12)).getY();
        int wallX = c.getAbsolutePos(new BlockPos(6, 9, 12)).getX();
        Vec3d[] previous = {builder.getPos(), follower.getPos()};
        Vec3d[] previousRunner = {player.getPos()};
        double[] travel = {0};
        boolean[] grounded = new boolean[6];
        int[] releasedAt = {-1}, firstRiseAt = {-1};
        int[] usefulPrefix = {0}, conflictingFull = {0}, conflictingPrefix = {0};
        long[] observedProbe = {-1};
        String[] witness = {"none"};

        c.runAtEveryTick(() -> {
            int tick = (int) c.getTick();
            player.move(MovementType.SELF, new Vec3d(tick % 100 < 50 ? .055 : -.055, -.08, 0));
            travel[0] += player.getPos().distanceTo(previousRunner[0]);
            previousRunner[0] = player.getPos();
            c.assertTrue(player.isAlive() && player.isOnGround(), "runner remains grounded on the deck");
            var actors = List.of(builder, follower);
            for (int i = 0; i < actors.size(); i++) {
                var mob = actors.get(i);
                c.assertTrue(mob.isAlive() && mob.getTarget() == player
                                && mob.getUuid().equals(i == 0 ? builderId : followerId),
                        "original actor/target identity changed: " + i);
                c.assertTrue(mob.getPos().distanceTo(previous[i]) <= 1.15D,
                        "nonphysical displacement: " + i);
                c.assertTrue(!c.getWorld().getBlockCollisions(mob, mob.getBoundingBox().contract(.015D))
                        .iterator().hasNext(), "actor intersects terrain: " + i);
                previous[i] = mob.getPos();
            }

            int prefix = 0;
            for (int i = 0; i < 6; i++) {
                BlockPos support = first.add(0, i, i);
                if (c.getWorld().getBlockState(support).isOf(Blocks.COBBLESTONE)) {
                    c.assertTrue(prefix == i, "paid supports must form a contiguous staircase");
                    if (i > 0) c.assertTrue(grounded[i - 1], "prior paid step requires grounded builder touchdown");
                    prefix++;
                    if (builder.isOnGround() && builder.getBlockPos().equals(support.up())) grounded[i] = true;
                }
            }
            c.assertTrue(builder.getBuildBlocksAvailable() == initialMaterial - prefix,
                    "every support must be paid by the actual builder");
            c.assertTrue(follower.getBuildBlocksAvailable() == 0, "follower cannot make its own stair");

            if (releasedAt[0] < 0 && prefix >= 3 && grounded[2]) {
                c.assertTrue(prefix < 6, "release must precede completion");
                releasedAt[0] = tick;
                follower.setAiDisabled(false);
                follower.setTarget(player);
                CrossedNomad.LOGGER.info("W11_PREFIX_RELEASE tick={} paid={} builder={} follower={}",
                        tick, prefix, builder.getPos(), follower.getPos());
            }

            if (releasedAt[0] >= 0 && prefix < 6 && follower.isOnGround()) {
                if (follower.getBlockPos().equals(first.up()) && firstRiseAt[0] < 0) firstRiseAt[0] = tick;
                var goal = follower.getTraversalGoal();
                long probes = goal.getFreshProbeCount();
                // At most one read-only diagnostic probe per new actual AI probe.
                if (probes > 0 && probes != observedProbe[0]) {
                    observedProbe[0] = probes;
                    var objective = goal.getObjective();
                    if (objective != null && objective.target() == player) {
                        Path fresh = com.branrod.crossednomad.util.CrossedNaturalPathProbe
                                .findFreshPathTo(follower, player, 1);
                        String lease = com.branrod.crossednomad.util.CrossedTerrainCoordinator
                                .getSharedRouteDebugSummary(follower, player.getBlockPos(), objective.token());
                        if (fresh != null && fresh.getEnd() != null && !fresh.reachesTarget()
                                && CrossedNavigationHelper.isEntireTerrainSafeNamedPursuitPath(follower, fresh, 3)
                                && lease.contains("other:")) {
                            var full = new java.util.ArrayList<BlockPos>();
                            var lower = new java.util.ArrayList<BlockPos>();
                            boolean foundFirstRise = false, clearPrefix = true;
                            for (int i = fresh.getCurrentNodeIndex(); i < fresh.getLength(); i++) {
                                BlockPos node = fresh.getNode(i).getBlockPos();
                                full.add(node);
                                if (!foundFirstRise) {
                                    lower.add(node);
                                    // The lower route must stay clear of the actual builder and live claim.
                                    Vec3d center = Vec3d.ofBottomCenter(node);
                                    var body = follower.getBoundingBox().contract(.015D).offset(
                                            center.x - follower.getX(), center.y - follower.getY(),
                                            center.z - follower.getZ());
                                    clearPrefix &= !body.intersects(builder.getBoundingBox().expand(.10D))
                                            && !com.branrod.crossednomad.util.CrossedTerrainCoordinator
                                                .intersectsLiveClaimColumn(c.getWorld(), body);
                                    foundFirstRise = node.equals(first.up());
                                }
                            }
                            if (foundFirstRise && clearPrefix && lower.size() >= 2
                                    && first.up().getSquaredDistance(builder.getBlockPos()) >= 8.0D
                                    && fresh.getEnd().getBlockPos().getSquaredDistance(player.getBlockPos())
                                        < follower.getBlockPos().getSquaredDistance(player.getBlockPos())) {
                                usefulPrefix[0]++;
                                boolean fullYield = com.branrod.crossednomad.util.CrossedTerrainCoordinator
                                        .shouldYieldToSharedRoute(follower, player.getBlockPos(), objective.token(), full);
                                boolean lowerYield = com.branrod.crossednomad.util.CrossedTerrainCoordinator
                                        .shouldYieldToSharedRoute(follower, player.getBlockPos(), objective.token(), lower);
                                if (fullYield) conflictingFull[0]++;
                                if (lowerYield) conflictingPrefix[0]++;
                                witness[0] = "tick=" + tick + " paid=" + prefix + " lease=" + lease
                                        + " full=" + full + " safeLower=" + lower
                                        + " fullYield=" + fullYield + " lowerYield=" + lowerYield
                                        + " follower=" + follower.getPos() + " builder=" + builder.getPos()
                                        + " actual=" + goal.getDebugStateKey();
                                CrossedNomad.LOGGER.info("W11_PREFIX_WITNESS {}", witness[0]);
                            }
                        }
                    }
                }
            }

            if (firstRiseAt[0] >= 0 && usefulPrefix[0] > 0) {
                c.assertTrue(travel[0] >= 1.0D, "runner must physically move");
                CrossedNomad.LOGGER.info("W11_PREFIX_PASS release={} firstRise={} useful={} fullYield={} lowerYield={}",
                        releasedAt[0], firstRiseAt[0], usefulPrefix[0], conflictingFull[0], conflictingPrefix[0]);
                builder.discard(); follower.discard(); player.discard(); c.complete();
            } else if (prefix == 6 || tick >= 480) {
                // Fail closed: a missing physical witness is not a proven lease defect.
                String reason = usefulPrefix[0] == 0 ? "W11_PREFIX_INFRA_NO_SAFE_PARTIAL"
                        : conflictingFull[0] == 0 ? "W11_PREFIX_NO_SHARED_CONFLICT"
                        : "W11_PREFIX_RED";
                c.throwGameTestException(reason + " release=" + releasedAt[0] + " firstRise=" + firstRiseAt[0]
                        + " useful=" + usefulPrefix[0] + " fullYield=" + conflictingFull[0]
                        + " lowerYield=" + conflictingPrefix[0] + " paid=" + prefix + " witness=" + witness[0]);
            }
        });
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
