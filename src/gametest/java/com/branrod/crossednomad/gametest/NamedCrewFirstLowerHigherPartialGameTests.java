package com.branrod.crossednomad.gametest;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Map;

import com.branrod.crossednomad.entity.NamedCrewCrossedEntity;
import com.branrod.crossednomad.entity.ai.CrossedTraversalGoal;
import com.branrod.crossednomad.registry.ModEntities;
import com.branrod.crossednomad.util.CrossedNaturalPathProbe;
import com.branrod.crossednomad.util.CrossedNavigationHelper;

import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.Blocks;
import net.minecraft.block.LeavesBlock;
import net.minecraft.entity.Entity;
import net.minecraft.entity.MovementType;
import net.minecraft.entity.ai.pathing.Path;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.server.world.ChunkTicketType;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.GameMode;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * A2 tick 609: an actually landed, newly placed step competes with an incomplete
 * vanilla path that descends FIRST and only later reaches a higher terminal.
 * All routes here are computed by Minecraft over real collision geometry.
 * Neither the Named's path, movement, velocity nor grounded state is scripted.
 *
 * <p>The first case deliberately FAILS AS AN INVALID FIXTURE if vanilla does
 * not produce both independent routes. Merely climbing the initial step cannot
 * count as coverage of this specific route-choice bug. The separate complete
 * down/up negative control preserves vanilla's authoritative safe detours.
 */
public final class NamedCrewFirstLowerHigherPartialGameTests implements FabricGameTest {
    private static final String ARENA = "crossed_nomad_gametest:large_empty";
    private static final Logger LOGGER = LoggerFactory.getLogger(
            NamedCrewFirstLowerHigherPartialGameTests.class);
    private static final ChunkTicketType<ChunkPos> TICKET = ChunkTicketType.create(
            "named_lower_first_higher_partial", Comparator.comparingLong(ChunkPos::toLong), 600);
    private static final BlockPos EXPECTED_LANDED_LOCAL = new BlockPos(15, 4, 7);
    private static final int STEP_DISCOVERY_LIMIT = 475;
    private static final int DUAL_PATH_WITNESS_WINDOW = 12;
    private static final int PHYSICAL_ASCENT_WINDOW = 36;

    private static final class Evidence {
        BlockPos source, support, stand, lowerTerminal, upperEndpoint;
        long selected = -1, placed = -1, landed = -1, witnessed = -1;
        int budgetAtSelection = -1, lowerFirstHigherProbes, adoptedLowerFirstHigher;
        int nearSix, unsupportedGroundFrames;
        double distanceAtLanding = Double.NaN;
        double bestGroundedDistance = Double.POSITIVE_INFINITY;
        double highestGroundedY = Double.NEGATIVE_INFINITY;
        double lowestY = Double.POSITIVE_INFINITY;
        double postLandingTravel;
        boolean realAirborne, startedBelow, independentCompleteUpward;
        boolean physicallyDescended, physicallyReachedHigher;
        Vec3d previousActor, previousPlayer;

        String receipt(TestContext c, NamedCrewCrossedEntity named) {
            return "tick=" + c.getTick() + " selected=" + selected + " placed=" + placed
                    + " landed=" + landed + " witnessed=" + witnessed
                    + " source=" + source + " support=" + support + " stand=" + stand
                    + " lowerTerminal=" + lowerTerminal + " upper=" + upperEndpoint
                    + " lowerFirstHigher=" + lowerFirstHigherProbes
                    + " ownedLowerFirstHigher=" + adoptedLowerFirstHigher
                    + " independentCompleteUp=" + independentCompleteUpward
                    + " airborne=" + realAirborne + " below=" + startedBelow
                    + " descended=" + physicallyDescended + " reachedHigher=" + physicallyReachedHigher
                    + " highestGroundedY=" + highestGroundedY + " lowestY=" + lowestY
                    + " bestGroundedGap=" + bestGroundedDistance
                    + " landingGap=" + distanceAtLanding + " travel=" + postLandingTravel
                    + " nearSix=" + nearSix + " goal=" + named.getTraversalGoal().getDebugSummary();
        }
    }

    @GameTest(templateName = ARENA, batchId = "named_fresh_step_lower_first_higher_partial_real",
            tickLimit = 740, required = true)
    public void physicalBuiltStandHasLowerFirstHigherPartialAndIndependentShortUpRoute(TestContext c) {
        prepareArena(c);
        prepareOakCanopy(c);
        PlayerEntity player = c.createMockPlayer(GameMode.SURVIVAL);
        player.refreshPositionAndAngles(
                Vec3d.ofBottomCenter(c.getAbsolutePos(new BlockPos(14, 9, 7))), 0, 0);
        player.setInvulnerable(true);
        player.setOnGround(true); // Initial spawn only; all later movement uses real collision.

        NamedCrewCrossedEntity named = c.spawnEntity(
                ModEntities.NAMED_CREW_CROSSED, new BlockPos(8, 2, 7));
        GameTestEntityAccess.restoreDefaultGoals(named);
        GameTestEntityAccess.clearTargetGoals(named);
        named.setPersistent();
        named.setOnGround(true); // Initial spawn only; never force the pursuit actor's pose.
        named.refreshBuildBlockBudget();
        named.setTarget(player);

        Evidence e = new Evidence();
        e.previousActor = named.getPos();
        e.previousPlayer = player.getPos();

        c.runAtEveryTick(() -> {
            long now = c.getTick();
            require(c, named.isAlive() && !named.isRemoved() && player.isAlive()
                            && !player.isRemoved() && named.getTarget() == player
                            && named.isValidLiveTarget(player),
                    "TARGET_INVALID: same live Survival player lost", e, named);
            Vec3d actor = named.getPos();
            require(c, actor.distanceTo(e.previousActor) <= 1.15D
                            && !insideSolid(c, named) && !insideSolid(c, player),
                    "PHYSICS_INVALID: teleported or intersected a solid", e, named);
            checkRealSupport(c, named, e, named);
            require(c, c.getRelative(actor).y >= 1.8D,
                    "PHYSICS_INVALID: unsupported cliff fall", e, named);
            if (actor.distanceTo(player.getPos()) <= 6.0D) e.nearSix++;

            CrossedTraversalGoal goal = named.getTraversalGoal();
            if (e.selected < 0 && goal.getDebugSummary().startsWith("terrain PLACE_STEP/WINDUP")) {
                Object action = field(goal, "pendingAction");
                if (action != null) {
                    BlockPos source = actionPos(action, "sourcePos");
                    BlockPos support = actionPos(action, "blockPos");
                    BlockPos stand = actionPos(action, "standPos");
                    if (stand.equals(support.up()) && stand.getY() == source.getY() + 1
                            && player.getBlockY() >= stand.getY() + 3
                            && c.getWorld().getBlockState(support).isAir()) {
                        e.selected = now;
                        e.source = source.toImmutable();
                        e.support = support.toImmutable();
                        e.stand = stand.toImmutable();
                        e.budgetAtSelection = named.getBuildBlocksAvailable();
                        requireFixture(c, localBlock(c, stand).equals(EXPECTED_LANDED_LOCAL),
                                "natural PLACE_STEP chose a different local stand", e, named);
                        LOGGER.info("LOWER_FIRST_HIGHER event=REAL_STEP_WINDUP {}", e.receipt(c, named));
                    }
                }
            }
            if (e.selected < 0) {
                requireFixture(c, now < STEP_DISCOVERY_LIMIT,
                        "no real PLACE_STEP on the expected high-crown approach", e, named);
            } else if (e.placed < 0) {
                if (c.getWorld().getBlockState(e.support).isOf(Blocks.COBBLESTONE)) {
                    require(c, named.getBuildBlocksAvailable() == e.budgetAtSelection - 1,
                            "PHYSICS_INVALID: exact placement budget was not debited", e, named);
                    e.placed = now;
                    LOGGER.info("LOWER_FIRST_HIGHER event=REAL_COBBLESTONE_PLACED {}", e.receipt(c, named));
                } else {
                    requireFixture(c, now - e.selected < 100,
                            "selected exact step never placed its actual cobblestone", e, named);
                }
            }

            if (e.placed >= 0 && e.landed < 0) {
                e.startedBelow |= actor.y < e.stand.getY() - 0.55D;
                e.realAirborne |= !named.isOnGround() && actor.y > e.source.getY() + 0.2D;
                if (named.isOnGround() && named.getBlockPos().equals(e.stand)
                        && hasFootSupport(c, named)) {
                    require(c, e.startedBelow && e.realAirborne
                                    && c.getWorld().getBlockState(e.support).isOf(Blocks.COBBLESTONE),
                            "PHYSICS_INVALID: no real takeoff, landing or constructed support", e, named);
                    e.landed = now;
                    e.distanceAtLanding = actor.distanceTo(player.getPos());
                    // Never place the distant candidate terminal on the
                    // diagonally adjacent +1Y node (14,5,6): vanilla can
                    // legally step there DIRECTLY from S=(15,4,7), which
                    // makes the first actionable node HIGHER, not lower.
                    e.lowerTerminal = c.getAbsolutePos(new BlockPos(13, 5, 6));
                    e.upperEndpoint = c.getAbsolutePos(new BlockPos(16, 5, 8));
                    activatePhysicalFork(c, named, player, e);
                    verifyIndependentCompleteUpperRoute(c, named, e);
                    observeFreshLowerFirstHigher(c, named, player, e);
                    LOGGER.info("LOWER_FIRST_HIGHER event=REAL_LANDED_FORK_READY {}", e.receipt(c, named));
                } else {
                    requireFixture(c, now - e.placed < 90,
                            "real built step was never physically landed", e, named);
                }
            }

            if (e.landed >= 0 && now > e.landed) {
                // A real supported, slowly reversing canopy runner creates ordinary
                // target drift. It never changes identity, teleports or forces grounding.
                double localZ = c.getRelative(player.getPos()).z;
                double dz = now - e.landed <= 16 && localZ > 5.7D ? -0.08D : 0.08D;
                if (localZ >= 8.0D) dz = -0.08D;
                player.move(MovementType.SELF, new Vec3d(0.0D, -0.08D, dz));
                require(c, player.getPos().distanceTo(e.previousPlayer) <= 0.20D
                                && hasFootSupport(c, player) && !insideSolid(c, player),
                        "PHYSICS_INVALID: runner left supported collision-limited crown", e, named);

                if (now <= e.landed + DUAL_PATH_WITNESS_WINDOW
                        && e.witnessed < 0 && (now - e.landed) % 2L == 0L) {
                    observeFreshLowerFirstHigher(c, named, player, e);
                }
                observeOwnedLowerFirstHigher(c, named, e);
                e.postLandingTravel += Math.hypot(actor.x - e.previousActor.x,
                        actor.z - e.previousActor.z);
                e.lowestY = Math.min(e.lowestY, actor.y);
                if (named.isOnGround() && hasFootSupport(c, named)) {
                    e.bestGroundedDistance = Math.min(e.bestGroundedDistance,
                            actor.distanceTo(player.getPos()));
                    e.highestGroundedY = Math.max(e.highestGroundedY, actor.y);
                    e.physicallyDescended |= actor.y <= e.stand.getY() - 0.75D;
                    e.physicallyReachedHigher |= actor.y >= e.stand.getY() + 0.92D;
                }
                require(c, actor.y >= e.stand.getY() - 1.18D,
                        "PHYSICS_INVALID: real one-step detour became a deeper fall", e, named);
                if (now == e.landed + DUAL_PATH_WITNESS_WINDOW) {
                    requireFixture(c, e.witnessed >= 0 && e.independentCompleteUpward,
                            "no simultaneous real incomplete first-down/higher-terminal"
                                    + " route and complete +1Y upper route", e, named);
                }
                if (now >= e.landed + PHYSICAL_ASCENT_WINDOW) {
                    requireFixture(c, e.witnessed >= 0 && e.independentCompleteUpward,
                            "dual-route precondition never occurred", e, named);
                    require(c, e.physicallyReachedHigher && e.postLandingTravel >= 0.5D
                                    && e.distanceAtLanding - e.bestGroundedDistance >= 0.25D,
                            "RED_FIRST_WRONG_TRANSITION: fresh step's height not recovered"
                                    + " through a supported +1Y route within the bounded chase", e, named);
                    LOGGER.info("LOWER_FIRST_HIGHER_RESULT pass=true {}", e.receipt(c, named));
                    named.discard();
                    player.discard();
                    c.complete();
                    return;
                }
            }
            if (now % 10L == 0L) {
                LOGGER.info("LOWER_FIRST_HIGHER_TRACE {} actor={} player={}",
                        e.receipt(c, named), c.getRelative(actor), c.getRelative(player.getPos()));
            }
            e.previousActor = actor;
            e.previousPlayer = player.getPos();
        });
    }

    /**
     * At the actual landing, create two real, independently navigable supports.
     * The long branch starts one block DOWN, then climbs back to stand+1 under
     * the unreachable canopy. The short branch ascends directly to stand+1.
     * The player and pursuer are NEVER repositioned; only test-world blocks
     * outside their collision volumes are staged once before a fresh probe.
     */
    private static void activatePhysicalFork(TestContext c, NamedCrewCrossedEntity named,
            PlayerEntity player, Evidence e) {
        // The first physical placement is always measured before this staging.
        // Reserved feet positions: S=real built stand; L1..L3 are a
        // one-block-DOWN snake around the sealed (14,*,6) wall; R1 then U
        // form a real two-step climb back UP. U=(13,5,6) cannot be reached
        // directly from S=(15,4,7) by vanilla's legal diagonal +1 step.
        // B1/B2 are a disjoint independently complete short upper route.
        Map<Long, Integer> supportedFeet = new HashMap<>();
        reserve(supportedFeet, 15, 7, 4); // The original cobblestone support.
        reserve(supportedFeet, 15, 6, 3); // L1: required real first DOWN.
        reserve(supportedFeet, 15, 5, 3); // L2.
        reserve(supportedFeet, 14, 5, 3); // L3.
        reserve(supportedFeet, 13, 5, 4); // R1: +1 from adjacent L3.
        reserve(supportedFeet, 13, 6, 5); // U: +1, higher terminal.
        reserve(supportedFeet, 16, 7, 5);
        reserve(supportedFeet, 16, 8, 5);
        // A real ledge beneath the actor's south-side collision overhang.
        reserve(supportedFeet, 15, 8, 4);

        for (int x = 13; x <= 18; x++) {
            for (int z = 4; z <= 9; z++) {
                Integer feet = supportedFeet.get(cellKey(x, z));
                for (int y = 2; y <= 7; y++) {
                    BlockPos local = new BlockPos(x, y, z);
                    BlockPos absolute = c.getAbsolutePos(local);
                    if (absolute.equals(e.support)) continue;
                    // There is an off-center actor AABB at the actual landing.
                    // Its neighboring wall cells must stay air, never spawn a
                    // solid inside a living entity or manufacture a collision.
                    boolean overlapsActor = named.getBoundingBox().intersects(new Box(absolute));
                    boolean overlapsPlayer = player.getBoundingBox().intersects(new Box(absolute));
                    if (overlapsActor || overlapsPlayer) {
                        requireFixture(c, c.getWorld().getBlockState(absolute).isAir(),
                                "fork activation found a solid inside a live body", e, named);
                        continue;
                    }
                    // Keep the northwest edge around the off-center landing
                    // unsupported instead of placing a wall next to its box.
                    boolean nearBodyVoid = x == 14 && (z == 7 || z == 8);
                    net.minecraft.block.BlockState state = feet != null
                            ? y < feet - 1 ? Blocks.BEDROCK.getDefaultState()
                                : y == feet - 1 ? Blocks.STONE.getDefaultState()
                                : Blocks.AIR.getDefaultState()
                            : nearBodyVoid ? Blocks.AIR.getDefaultState()
                                : Blocks.BEDROCK.getDefaultState();
                    c.setBlockState(local, state);
                }
            }
        }
        requireFixture(c, c.getWorld().getBlockState(e.support).isOf(Blocks.COBBLESTONE),
                "new fixture replaced the Named's genuine built support", e, named);
        requireFixture(c, !insideSolid(c, named) && !insideSolid(c, player)
                        && hasFootSupport(c, named) && hasFootSupport(c, player),
                "fork activation altered a living collision or support", e, named);
        for (int x = 13; x <= 18; x++) {
            for (int z = 4; z <= 9; z++) {
                Integer feet = supportedFeet.get(cellKey(x, z));
                if (feet == null || (x == 15 && z == 7)) continue;
                BlockPos localFeet = new BlockPos(x, feet, z);
                BlockPos absoluteFeet = c.getAbsolutePos(localFeet);
                requireFixture(c, CrossedNavigationHelper.isValidGroundPos(c.getWorld(), absoluteFeet)
                                && c.getWorld().getBlockState(absoluteFeet).isAir()
                                && c.getWorld().getBlockState(absoluteFeet.up()).isAir(),
                        "fork support or 2-high collision clearance invalid at " + localFeet, e, named);
            }
        }
        LOGGER.info("LOWER_FIRST_HIGHER event=PHYSICAL_FORK_CREATED {}", e.receipt(c, named));
    }

    private static long cellKey(int x, int z) {
        return ((long) x << 32) ^ (z & 0xffffffffL);
    }

    private static void reserve(Map<Long, Integer> supportedFeet, int x, int z, int feetY) {
        supportedFeet.put(cellKey(x, z), feetY);
    }

    private static void verifyIndependentCompleteUpperRoute(TestContext c,
            NamedCrewCrossedEntity named, Evidence e) {
        Path upper = CrossedNaturalPathProbe.findFreshPathTo(named, e.upperEndpoint, 0);
        boolean exact = upper != null && upper.getEnd() != null
                && upper.reachesTarget() && upper.getEnd().getBlockPos().equals(e.upperEndpoint);
        int minNodeY = Integer.MAX_VALUE;
        boolean higherNode = false;
        if (upper != null) {
            for (int i = Math.max(0, upper.getCurrentNodeIndex()); i < upper.getLength(); i++) {
                int y = upper.getNode(i).getBlockPos().getY();
                minNodeY = Math.min(minNodeY, y);
                higherNode |= y > e.stand.getY();
            }
        }
        e.independentCompleteUpward = exact && higherNode && minNodeY >= e.stand.getY()
                && upper.getLength() <= 4
                && CrossedNavigationHelper.isEntireTerrainSafePath(
                        named, upper, named.getMaximumPlannedDrop());
        requireFixture(c, e.independentCompleteUpward,
                "short independent +1Y route is not exact, complete, supported and safe", e, named);
        LOGGER.info("LOWER_FIRST_HIGHER event=INDEPENDENT_COMPLETE_UPPER "
                        + "nodes={} minY={} end={} {}", upper.getLength(), minNodeY,
                e.upperEndpoint, e.receipt(c, named));
    }

    private static void observeFreshLowerFirstHigher(TestContext c,
            NamedCrewCrossedEntity named, PlayerEntity player, Evidence e) {
        // Match production's live-player distance=1 probe, not an invented Path
        // and not the old diagnostic coordinate/zero-distance variant.
        Path fresh = CrossedNaturalPathProbe.findFreshPathTo(named, player, 1);
        BlockPos first = firstActionableNode(fresh, named.getBlockPos());
        BlockPos terminal = fresh == null || fresh.getEnd() == null
                ? null : fresh.getEnd().getBlockPos();
        boolean entireSafe = fresh != null && CrossedNavigationHelper.isEntireTerrainSafePath(
                named, fresh, named.getMaximumPlannedDrop());
        boolean candidate = fresh != null && terminal != null && first != null
                && !fresh.reachesTarget() && entireSafe
                && first.getY() == e.stand.getY() - 1
                && terminal.getY() == e.stand.getY() + 1
                && terminal.equals(e.lowerTerminal)
                && e.independentCompleteUpward;
        LOGGER.info("LOWER_FIRST_HIGHER event=FRESH_TARGET_PROBE tick={} actor={} "
                        + "first={} terminal={} expectedTerminal={} reaches={} entireSafe={} "
                        + "nodes={} candidate={} {}",
                c.getTick(), named.getBlockPos(), first, terminal, e.lowerTerminal,
                fresh != null && fresh.reachesTarget(), entireSafe,
                fresh == null ? 0 : fresh.getLength(), candidate, e.receipt(c, named));
        if (candidate) {
            e.lowerFirstHigherProbes++;
            if (e.witnessed < 0) e.witnessed = c.getTick();
            LOGGER.info("LOWER_FIRST_HIGHER event=STRICT_REAL_A2_WITNESS {}", e.receipt(c, named));
        }
    }

    private static void observeOwnedLowerFirstHigher(TestContext c,
            NamedCrewCrossedEntity named, Evidence e) {
        Path live = named.getNavigation().getCurrentPath();
        BlockPos first = firstActionableNode(live, named.getBlockPos());
        if (live == null || live.getEnd() == null || first == null || live.reachesTarget()
                || first.getY() >= e.stand.getY()
                || !live.getEnd().getBlockPos().equals(e.lowerTerminal)
                || !CrossedNavigationHelper.isEntireTerrainSafePath(
                        named, live, named.getMaximumPlannedDrop())) {
            return;
        }
        e.adoptedLowerFirstHigher++;
        if (e.adoptedLowerFirstHigher == 1) {
            LOGGER.info("LOWER_FIRST_HIGHER event=OWNED_LOWER_FIRST_HIGHER_LIVE_PATH "
                            + "tick={} first={} end={} {}", c.getTick(), first,
                    live.getEnd().getBlockPos(), e.receipt(c, named));
        }
    }

    private static BlockPos firstActionableNode(Path path, BlockPos actor) {
        if (path == null) return null;
        for (int i = Math.max(0, path.getCurrentNodeIndex()); i < path.getLength(); i++) {
            BlockPos node = path.getNode(i).getBlockPos();
            if (!node.equals(actor)) return node;
        }
        return null;
    }

    /** Negative control: a FULL safe route with a real one-step dip must win. */
    @GameTest(templateName = ARENA, batchId = "named_complete_safe_down_up_remains_authoritative",
            tickLimit = 230, required = true)
    public void physicallyTraversesCompleteSafeDownUpVanillaRoute(TestContext c) {
        prepareArena(c);
        // Three-wide, sealed, fully supported corridor: feet5 -> feet4 -> feet5.
        for (int x = 20; x <= 30; x++) {
            for (int y = 2; y <= 9; y++) {
                c.setBlockState(new BlockPos(x, y, 5), Blocks.BEDROCK);
                c.setBlockState(new BlockPos(x, y, 9), Blocks.BEDROCK);
            }
        }
        for (int z = 6; z <= 8; z++) {
            for (int y = 2; y <= 9; y++) {
                c.setBlockState(new BlockPos(20, y, z), Blocks.BEDROCK);
                c.setBlockState(new BlockPos(30, y, z), Blocks.BEDROCK);
            }
            for (int x = 21; x <= 29; x++) {
                c.setBlockState(new BlockPos(x, x >= 24 && x <= 26 ? 3 : 4, z), Blocks.STONE);
            }
        }
        BlockPos voidFeet = c.getAbsolutePos(new BlockPos(25, 5, 12));
        requireBasic(c, !CrossedNavigationHelper.isValidGroundPos(c.getWorld(), voidFeet),
                "NEGATIVE_INVALID: ungrounded two-level void accepted as support");

        PlayerEntity player = c.createMockPlayer(GameMode.SURVIVAL);
        player.refreshPositionAndAngles(c.getAbsolute(new Vec3d(28.5D, 5.0D, 7.5D)), 0, 0);
        player.setInvulnerable(true);
        player.setOnGround(true);
        NamedCrewCrossedEntity named = c.spawnEntity(
                ModEntities.NAMED_CREW_CROSSED, new BlockPos(22, 5, 7));
        GameTestEntityAccess.restoreDefaultGoals(named);
        GameTestEntityAccess.clearTargetGoals(named);
        named.refreshPositionAndAngles(c.getAbsolute(new Vec3d(22.5D, 5.0D, 7.5D)), 0, 0);
        named.setPersistent();
        named.setOnGround(true);
        named.refreshBuildBlockBudget();
        named.setTarget(player);

        Path full = CrossedNaturalPathProbe.findFreshPathTo(named, player, 1);
        boolean complete = full != null && full.getEnd() != null && full.reachesTarget()
                && CrossedNavigationHelper.isEntireTerrainSafePath(
                        named, full, named.getMaximumPlannedDrop());
        requireBasic(c, complete, "NEGATIVE_INVALID: complete safe vanilla route not found");
        boolean hasDip = false, hasReturn = false;
        for (int i = 0; i < full.getLength(); i++) {
            BlockPos pos = localBlock(c, full.getNode(i).getBlockPos());
            hasDip |= pos.getX() >= 24 && pos.getX() <= 26 && pos.getY() == 4;
            hasReturn |= pos.getX() >= 27 && pos.getY() == 5;
        }
        requireBasic(c, hasDip && hasReturn,
                "NEGATIVE_INVALID: complete path omitted its real supported down/up transition");

        final Vec3d[] last = {named.getPos()};
        final double[] travel = {0.0D};
        final int[] unsupportedFrames = {0};
        final boolean[] dipped = {false};
        c.runAtEveryTick(() -> {
            requireBasic(c, named.isAlive() && player.isAlive()
                            && named.getTarget() == player && named.isValidLiveTarget(player),
                    "NEGATIVE_INVALID: same live target lost");
            Vec3d actor = named.getPos();
            Vec3d local = c.getRelative(actor);
            requireBasic(c, actor.distanceTo(last[0]) <= 1.15D
                            && !insideSolid(c, named) && !insideSolid(c, player),
                    "NEGATIVE_INVALID: synthetic movement or collision");
            if (named.isOnGround() && !hasFootSupport(c, named)) {
                unsupportedFrames[0]++;
                requireBasic(c, unsupportedFrames[0] <= 2
                                && hasOneBlockLowerSupport(c, named),
                        "NEGATIVE_INVALID: unsupported grounded void beyond one safe drop");
            } else {
                unsupportedFrames[0] = 0;
            }
            requireBasic(c, local.y >= 3.85D && local.x >= 20.5D && local.x <= 30.0D
                            && local.z >= 5.7D && local.z <= 9.3D,
                    "NEGATIVE_INVALID: escaped safe corridor or fell below supported valley");
            requireBasic(c, named.getTraversalGoal().getConstructionStarts() == 0
                            && named.getTraversalGoal().getBreachStarts() == 0,
                    "NEGATIVE_RED: complete safe vanilla route triggered terrain mutation");
            travel[0] += Math.hypot(actor.x - last[0].x, actor.z - last[0].z);
            if (named.isOnGround() && hasFootSupport(c, named)) {
                dipped[0] |= local.x >= 24.0D && local.x < 27.0D
                        && Math.abs(local.y - 4.0D) <= 0.18D;
                if (dipped[0] && local.x >= 27.0D && Math.abs(local.y - 5.0D) <= 0.18D
                        && actor.distanceTo(player.getPos()) <= 2.7D) {
                    requireBasic(c, travel[0] >= 4.5D,
                            "NEGATIVE_INVALID: claimed complete descent without physical travel");
                    LOGGER.info("COMPLETE_DOWN_UP_NEGATIVE_RESULT pass=true tick={} travel={} pathNodes={}",
                            c.getTick(), travel[0], full.getLength());
                    named.discard();
                    player.discard();
                    c.complete();
                    return;
                }
            }
            requireBasic(c, c.getTick() < 165L,
                    "NEGATIVE_RED: complete safe physical down/up detour was abandoned");
            last[0] = actor;
        });
    }

    private static void checkRealSupport(TestContext c, Entity actor, Evidence e,
            NamedCrewCrossedEntity reporter) {
        if (!actor.isOnGround() || hasFootSupport(c, actor)) {
            e.unsupportedGroundFrames = 0;
            return;
        }
        // Vanilla can retain onGround briefly as the actor begins a one-block
        // descent. Permit only a real lower collision face, never open void.
        e.unsupportedGroundFrames++;
        require(c, e.unsupportedGroundFrames <= 2 && hasOneBlockLowerSupport(c, actor),
                "PHYSICS_INVALID: grounded over air with no lower landing", e, reporter);
    }

    private static boolean hasFootSupport(TestContext c, Entity actor) {
        Box box = actor.getBoundingBox();
        return c.getWorld().getBlockCollisions(actor, new Box(
                box.minX + 0.015D, box.minY - 0.13D, box.minZ + 0.015D,
                box.maxX - 0.015D, box.minY - 0.002D, box.maxZ - 0.015D))
                .iterator().hasNext();
    }

    private static boolean hasOneBlockLowerSupport(TestContext c, Entity actor) {
        Box box = actor.getBoundingBox();
        return c.getWorld().getBlockCollisions(actor, new Box(
                box.minX + 0.025D, box.minY - 1.12D, box.minZ + 0.025D,
                box.maxX - 0.025D, box.minY - 0.98D, box.maxZ - 0.025D))
                .iterator().hasNext();
    }

    private static boolean insideSolid(TestContext c, Entity actor) {
        return c.getWorld().getBlockCollisions(actor,
                actor.getBoundingBox().contract(0.015D)).iterator().hasNext();
    }

    private static BlockPos localBlock(TestContext c, BlockPos absolute) {
        // GameTest#getRelativePos mirrors coordinates in this structure. Use
        // the actual Vec3d conversion, matching the user's physical trajectory.
        return BlockPos.ofFloored(c.getRelative(Vec3d.ofBottomCenter(absolute)));
    }

    private static Object field(CrossedTraversalGoal goal, String name) {
        try {
            Field f = CrossedTraversalGoal.class.getDeclaredField(name);
            f.setAccessible(true);
            return f.get(goal);
        } catch (ReflectiveOperationException failure) {
            throw new AssertionError("cannot inspect real terrain action " + name, failure);
        }
    }

    private static BlockPos actionPos(Object action, String methodName) {
        try {
            Method m = action.getClass().getDeclaredMethod(methodName);
            m.setAccessible(true);
            return (BlockPos) m.invoke(action);
        } catch (ReflectiveOperationException failure) {
            throw new AssertionError("cannot inspect real exact step " + methodName, failure);
        }
    }

    private static void require(TestContext c, boolean good, String reason,
            Evidence e, NamedCrewCrossedEntity named) {
        if (good) return;
        LOGGER.error("LOWER_FIRST_HIGHER_FAIL reason={} {}", reason, e.receipt(c, named));
        c.throwGameTestException("LOWER_FIRST_HIGHER_FAIL " + reason
                + " selected=" + e.selected + " placed=" + e.placed
                + " landed=" + e.landed + " witnessed=" + e.witnessed);
    }

    private static void requireFixture(TestContext c, boolean good, String reason,
            Evidence e, NamedCrewCrossedEntity named) {
        if (good) return;
        LOGGER.error("LOWER_FIRST_HIGHER_INVALID_FIXTURE reason={} {}", reason, e.receipt(c, named));
        c.throwGameTestException("LOWER_FIRST_HIGHER_INVALID_FIXTURE " + reason
                + " landed=" + e.landed + " candidate=" + e.witnessed);
    }

    private static void requireBasic(TestContext c, boolean good, String reason) {
        if (!good) c.throwGameTestException(reason);
    }

    private static void prepareArena(TestContext c) {
        for (int x = 0; x < 32; x++) {
            for (int z = 0; z < 16; z++) {
                c.setBlockState(new BlockPos(x, 1, z), Blocks.BEDROCK);
                for (int y = 2; y < 16; y++) {
                    c.setBlockState(new BlockPos(x, y, z), Blocks.AIR);
                }
            }
        }
        for (int x : new int[] {0, 15, 31}) {
            for (int z : new int[] {0, 15}) {
                ChunkPos chunk = new ChunkPos(c.getAbsolutePos(new BlockPos(x, 2, z)));
                c.getWorld().getChunkManager().addTicket(TICKET, chunk, 31, chunk);
            }
        }
    }

    private static void prepareOakCanopy(TestContext c) {
        net.minecraft.block.BlockState leaf = Blocks.OAK_LEAVES.getDefaultState()
                .with(LeavesBlock.PERSISTENT, true);
        for (int y = 6; y <= 8; y++) {
            for (int x = 10; x <= 14; x++) {
                for (int z = 5; z <= 9; z++) c.setBlockState(new BlockPos(x, y, z), leaf);
            }
        }
        for (int x = 8; x <= 19; x++) {
            for (int z = 2; z <= 12; z++) c.setBlockState(new BlockPos(x, 8, z), leaf);
        }
        for (int x = 11; x <= 13; x++) {
            for (int z = 6; z <= 8; z++) c.setBlockState(new BlockPos(x, 9, z), leaf);
        }
        for (int y = 2; y <= 8; y++) c.setBlockState(new BlockPos(12, y, 7), Blocks.OAK_LOG);
    }
}
