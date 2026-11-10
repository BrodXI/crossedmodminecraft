package com.branrod.crossednomad.gametest;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Map;

import com.branrod.crossednomad.entity.NamedCrewCrossedEntity;
import com.branrod.crossednomad.entity.ai.CrossedTraversalGoal;
import com.branrod.crossednomad.entity.ai.TraversalObjective;
import com.branrod.crossednomad.registry.ModEntities;
import com.branrod.crossednomad.util.CrossedNaturalPathProbe;
import com.branrod.crossednomad.util.CrossedNavigationHelper;
import com.branrod.crossednomad.util.CrossedNavigationRequest;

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
 * Independent physical upper-bridge regression for the dark A2 first-DOWN,
 * higher-END competitor. The actor must REALLY PLACE_STEP, land off-centre
 * on that cobble footprint, encounter a natural safe incomplete lower-first
 * vanilla partial AND an independently safe supported +1Y route, and then
 * OWN the real complete upper walk. Only the supported Survival mock player's
 * own collision-resolved movement changes its target block. No synthetic Path,
 * Named teleport, velocity, navigation command, forced stop, fabricated
 * mutation permit or simulated post-spawn grounding is used.
 *
 * A missing off-centre landing, qualifying lower competitor, complete upper
 * option, exact navigation owner or physically grounded higher landing FAILS.
 * The original lower-owned mixed fixture is retained in its own clone.
 */
public final class NamedCrewMixedPostStepOwnedDriftGameTests implements FabricGameTest {
    private static final String ARENA = "crossed_nomad_gametest:large_empty";
    private static final Logger LOG = LoggerFactory.getLogger(NamedCrewMixedPostStepOwnedDriftGameTests.class);
    private static final ChunkTicketType<ChunkPos> TICKET = ChunkTicketType.create(
            "named_mixed_poststep_drift", Comparator.comparingLong(ChunkPos::toLong), 600);
    private static final BlockPos EXPECTED_STAND_LOCAL = new BlockPos(15, 4, 7);
    private static final long DISCOVER_LIMIT = 475L, OFFCENTRE_LIMIT = 85L;
    private static final long OWNER_LIMIT = 15L, DRIFT_LIMIT = 14L, RECOVERY_LIMIT = 80L;

    private static final class Witness {
        BlockPos source, support, stand, terminal, upperEnd;
        long selected = -1, placed = -1, offcentreLand = -1, forkAt = -1;
        long ownerAt = -1, driftAt = -1, freshAfterDrift = -1, verifiedAt = -1;
        long driftWorldTick = Long.MIN_VALUE, lastFreshWorldAtDrift = Long.MIN_VALUE;
        long freshProbeCountAtDrift = -1;
        int initialBudget = -1, observedGrounded = 0;
        int unsupportedFrames = 0, retainedFrames = 0, safeUpperNodeCount;
        Path originallyOwned;
        long originalRevision = -1, committedAt = Long.MIN_VALUE;
        int initialPlayerBlockZ, firstDownNodeY = Integer.MIN_VALUE;
        double distanceAtDrift = Double.NaN, bestGroundedDistance = Double.POSITIVE_INFINITY;
        double physicalTravel = 0.0D, lowestFeet = Double.POSITIVE_INFINITY;
        boolean airborne, startedBelow, realLowerLanding, regainedHeight;
        boolean upperOptionProved, lowerCompetitionProved, ownedUpperActivated;
        boolean higherGroundedLanding, ownerStillLiveAfterDrift, upperPathWasSafeAfterDrift;
        Vec3d previousActor, previousPlayer, actorAtDrift;

        String receipt(TestContext c, NamedCrewCrossedEntity named) {
            return "tick=" + c.getTick() + " selected=" + selected + " placed=" + placed
                    + " offcentre=" + offcentreLand + " fork=" + forkAt
                    + " owner=" + ownerAt + " drift=" + driftAt
                    + " driftWorld=" + driftWorldTick
                    + " freshBeforeDrift=" + lastFreshWorldAtDrift
                    + " countBeforeDrift=" + freshProbeCountAtDrift
                    + " freshAfterDrift=" + freshAfterDrift + " verified=" + verifiedAt
                    + " stand=" + stand + " terminal=" + terminal + " upperEnd=" + upperEnd
                    + " initialPlayerZ=" + initialPlayerBlockZ + " revision=" + originalRevision
                    + " committedAt=" + committedAt + " retainedFrames=" + retainedFrames
                    + " upperNodes=" + safeUpperNodeCount
                    + " lowerCompetition=" + lowerCompetitionProved
                    + " upperOption=" + upperOptionProved + " ownerUpper=" + ownedUpperActivated
                    + " groundedHigher=" + higherGroundedLanding
                    + " ownerAfterDrift=" + ownerStillLiveAfterDrift
                    + " safeUpperAfterDrift=" + upperPathWasSafeAfterDrift
                    + " lowerLanding=" + realLowerLanding + " regained=" + regainedHeight
                    + " travel=" + physicalTravel + " bestGap=" + bestGroundedDistance
                    + " driftGap=" + distanceAtDrift + " lowest=" + lowestFeet
                    + " goal=" + named.getTraversalGoal().getDebugSummary();
        }
    }

    @GameTest(templateName = ARENA,
            batchId = "named_real_upper_bridge_offcenter_owned_drift_physics",
            tickLimit = 790, required = true)
    public void physicalOffcentreStepTakesCompleteUpperRouteThroughLivePlayerDrift(TestContext c) {
        // The archived experimental owner contract is absent from cloud Goal.
        // A missing real field must be a required GameTest failure, not an
        // unchecked reflection error that terminates the whole test server.
        if (!NamedCrewP41FixtureCompat.requireUpperBridgeFields(c)) return;
        prepareArena(c);
        prepareOakCanopy(c);

        PlayerEntity player = c.createMockPlayer(GameMode.SURVIVAL);
        player.refreshPositionAndAngles(
                Vec3d.ofBottomCenter(c.getAbsolutePos(new BlockPos(14, 9, 7))), 0, 0);
        player.setInvulnerable(true);
        player.setOnGround(true); // Initial mock-player spawn only.

        NamedCrewCrossedEntity named = c.spawnEntity(
                ModEntities.NAMED_CREW_CROSSED, new BlockPos(8, 2, 7));
        GameTestEntityAccess.restoreDefaultGoals(named);
        GameTestEntityAccess.clearTargetGoals(named);
        named.setPersistent();
        named.setOnGround(true); // Initial entity spawn only; never touched again.
        named.refreshBuildBlockBudget();
        // Test-only trace: log the production UPPER_SAFE_COMPLETE_STEP event.
        named.addCommandTag("crossed_nomad.ground_pursuit_debug");
        named.setTarget(player);

        Witness w = new Witness();
        w.previousActor = named.getPos();
        w.previousPlayer = player.getPos();
        CrossedNavigationRequest request = (CrossedNavigationRequest) named.getNavigation();
        c.runAtEveryTick(() -> {
            long now = c.getTick();
            require(c, named.isAlive() && !named.isRemoved()
                            && player.isAlive() && !player.isRemoved()
                            && player.getWorld() == named.getWorld()
                            && named.getTarget() == player && named.isValidLiveTarget(player),
                    "TARGET_INVALID: lost original live Survival player", w, named);
            Vec3d actor = named.getPos();
            require(c, actor.distanceTo(w.previousActor) <= 1.15D
                            && !insideSolid(c, named) && !insideSolid(c, player),
                    "PHYSICS_INVALID: entity moved discontinuously or into solid collision", w, named);
            if (named.isOnGround() && !hasFootSupport(c, named)) {
                w.unsupportedFrames++;
                require(c, w.unsupportedFrames <= 2 && hasOneBlockLowerSupport(c, named),
                        "PHYSICS_INVALID: grounded in unsupported air", w, named);
            } else {
                w.unsupportedFrames = 0;
            }
            require(c, c.getRelative(actor).y >= 1.8D,
                    "PHYSICS_INVALID: fell below real arena support", w, named);

            CrossedTraversalGoal goal = named.getTraversalGoal();
            if (w.selected < 0 && goal.getDebugSummary().startsWith("terrain PLACE_STEP/WINDUP")) {
                Object action = field(goal, "pendingAction");
                if (action != null) {
                    BlockPos source = actionPos(action, "sourcePos");
                    BlockPos support = actionPos(action, "blockPos");
                    BlockPos stand = actionPos(action, "standPos");
                    if (stand.equals(support.up()) && stand.getY() == source.getY() + 1
                            && player.getBlockY() >= stand.getY() + 3
                            && c.getWorld().getBlockState(support).isAir()) {
                        w.selected = now;
                        w.source = source.toImmutable();
                        w.support = support.toImmutable();
                        w.stand = stand.toImmutable();
                        w.initialBudget = named.getBuildBlocksAvailable();
                        requireFixture(c, localBlock(c, stand).equals(EXPECTED_STAND_LOCAL),
                                "real PLACE_STEP chose different geometry", w, named);
                        LOG.info("MIXED_OWNER event=REAL_STEP_SELECTED {}", w.receipt(c, named));
                    }
                }
            }
            if (w.selected < 0) {
                requireFixture(c, now < DISCOVER_LIMIT,
                        "no true PLACE_STEP before physical fixture deadline", w, named);
            } else if (w.placed < 0) {
                if (c.getWorld().getBlockState(w.support).isOf(Blocks.COBBLESTONE)) {
                    require(c, named.getBuildBlocksAvailable() == w.initialBudget - 1,
                            "PLACEMENT_INVALID: no exact block-budget debit", w, named);
                    w.placed = now;
                    LOG.info("MIXED_OWNER event=REAL_COBBLESTONE_PLACED {}", w.receipt(c, named));
                } else {
                    requireFixture(c, now - w.selected < 100,
                            "actual selected PLACE_STEP did not materialize", w, named);
                }
            }

            if (w.placed >= 0 && w.offcentreLand < 0) {
                w.startedBelow |= actor.y < w.stand.getY() - 0.55D;
                w.airborne |= !named.isOnGround() && actor.y > w.source.getY() + 0.2D;
                if (w.airborne && named.isOnGround() && hasFootSupport(c, named)
                        && Math.abs(actor.y - w.stand.getY()) <= 0.12D) {
                    w.observedGrounded++;
                    // Require the physical first touchdown to be in the
                    // adjacent CARDINAL block with real cobble footprint overlap.
                    BlockPos feet = named.getBlockPos();
                    int dx = Math.abs(feet.getX() - w.stand.getX());
                    int dz = Math.abs(feet.getZ() - w.stand.getZ());
                    Box body = named.getBoundingBox();
                    boolean touchesBuiltCobble = body.maxX > w.stand.getX()
                            && body.minX < w.stand.getX() + 1
                            && body.maxZ > w.stand.getZ()
                            && body.minZ < w.stand.getZ() + 1;
                    requireFixture(c, w.startedBelow && dx + dz == 1 && touchesBuiltCobble,
                            "first physical Y+1 touchdown was not grounded off-centre"
                                    + " with overlap on newly placed cobble", w, named);
                    requireFixture(c, c.getWorld().getBlockState(w.support).isOf(Blocks.COBBLESTONE),
                            "built support missing at first grounded off-centre touchdown", w, named);
                    w.offcentreLand = now;
                    w.terminal = c.getAbsolutePos(new BlockPos(13, 5, 6));
                    w.upperEnd = c.getAbsolutePos(new BlockPos(16, 5, 7));
                    activatePhysicalMixedFork(c, named, player, w);
                    w.forkAt = now;
                    LOG.info("MIXED_OWNER event=REAL_OFFCENTRE_LANDING_AND_FORK {}", w.receipt(c, named));
                } else {
                    requireFixture(c, now - w.placed < OFFCENTRE_LIMIT,
                            "real off-centre grounded touchdown never occurred", w, named);
                }
            }

            if (w.forkAt >= 0) {
                // The upper branch must physically GAIN Y, not simply select
                // a better-looking endpoint on paper. Keep old supported
                // downhill/re-ascent measurements as adverse telemetry, too.
                if (w.ownerAt >= 0 && named.isOnGround() && hasFootSupport(c, named)
                        && actor.y >= w.stand.getY() + 0.85D
                        && c.getWorld().getBlockState(w.upperEnd.down()).isOf(Blocks.STONE)
                        && named.getBoundingBox().intersects(new Box(w.upperEnd))) {
                    if (!w.higherGroundedLanding) {
                        LOG.info("UPPER_BRIDGE event=REAL_SUPPORTED_HIGHER_LANDING tick={} "
                                        + "feet={} upperStand={} actor={} {}",
                                now, actor.y, w.upperEnd, named.getBlockPos(), w.receipt(c, named));
                    }
                    w.higherGroundedLanding = true;
                }
                if (w.driftAt >= 0 && now > w.driftAt) {
                    w.physicalTravel += Math.hypot(
                            actor.x - w.previousActor.x, actor.z - w.previousActor.z);
                    w.lowestFeet = Math.min(w.lowestFeet, actor.y);
                    if (named.isOnGround() && hasFootSupport(c, named)) {
                        w.bestGroundedDistance = Math.min(w.bestGroundedDistance,
                                actor.distanceTo(player.getPos()));
                        w.realLowerLanding |= actor.y <= w.stand.getY() - 0.85D;
                        w.regainedHeight |= w.realLowerLanding
                                && actor.y >= w.stand.getY() - 0.12D;
                    }
                    require(c, actor.y >= w.stand.getY() - 1.2D,
                            "PHYSICS_INVALID: upper bridge made an unsafe deeper fall", w, named);
                    require(c, c.getWorld().getBlockState(w.support).isOf(Blocks.COBBLESTONE),
                            "PHYSICS_INVALID: original real step support disappeared", w, named);
                }
                if (w.ownerAt < 0) {
                    // BOTH options must actually exist after our physical
                    // terrain fork. Unlike the original mixed test, the
                    // DOWN-first route is a COMPETITOR, not the required
                    // installed owner. The new complete upper route must be
                    // independently pathfindable before Goal ownership.
                    Path freshLower = CrossedNaturalPathProbe.findFreshPathTo(named, player, 1);
                    BlockPos first = firstDescendingNodeAfterVanillaRoot(freshLower, w.stand);
                    if (isRealMixedCandidate(named, player, freshLower, first, w)) {
                        if (!w.lowerCompetitionProved) {
                            w.firstDownNodeY = first.getY();
                            LOG.info("UPPER_BRIDGE event=SAFE_LOWER_FIRST_HIGHER_END_COMPETITOR "
                                    + "tick={} first={} end={} {}", now, first,
                                    freshLower.getEnd().getBlockPos(), w.receipt(c, named));
                        }
                        w.lowerCompetitionProved = true;
                    }
                    Path independentlyUpper = CrossedNaturalPathProbe.findFreshPathTo(
                            named, w.upperEnd, 0);
                    if (isRealUpperOption(named, independentlyUpper, w)) {
                        if (!w.upperOptionProved) {
                            w.safeUpperNodeCount = independentlyUpper.getLength();
                            LOG.info("UPPER_BRIDGE event=INDEPENDENT_COMPLETE_SAFE_UPPER_OPTION "
                                    + "tick={} end={} nodes={} {}", now, w.upperEnd,
                                    independentlyUpper.getLength(), w.receipt(c, named));
                        }
                        w.upperOptionProved = true;
                    }

                    Path installed = named.getNavigation().getCurrentPath();
                    long revision = request.crossedNomad$getRequestRevision();
                    Path owner = (Path) field(goal, "ownedPath");
                    long ownedRev = (Long) field(goal, "ownedRequest");
                    long upperRev = (Long) field(goal, "upperBridgeOwnedRequest");
                    long started = (Long) field(goal, "upperBridgeStartedAt");
                    BlockPos upperOwnedStand = (BlockPos) field(goal, "upperBridgeStand");
                    TraversalObjective upperObjective =
                            (TraversalObjective) field(goal, "upperBridgeObjective");
                    if (w.lowerCompetitionProved && w.upperOptionProved
                            && installed != null && installed == owner
                            && upperOwnedStand != null && upperOwnedStand.equals(w.upperEnd)
                            && upperObjective != null && upperObjective.target() == player
                            && player.getUuid().equals(upperObjective.token())
                            && player.getUuid().equals(field(goal, "upperBridgeTargetId"))
                            && upperObjective.position().equals(player.getBlockPos())
                            && field(goal, "pendingAction") == null
                            && Boolean.FALSE.equals(field(goal, "plannedRouteReserved"))
                            && !installed.isFinished() && installed.reachesTarget()
                            && installed.getEnd() != null
                            && installed.getEnd().getBlockPos().equals(w.upperEnd)
                            && w.upperEnd.equals(installed.getTarget())
                            && installed.getLength() <= 4 && installed.getLength() >= 2
                            && revision == ownedRev && ownedRev == upperRev && ownedRev > 0
                            && started != Long.MIN_VALUE
                            && CrossedNavigationHelper.isEntireTerrainSafePath(
                                    named, installed, named.getMaximumPlannedDrop())
                            && neverBelowGainedHeight(installed, w.stand.getY())) {
                        w.ownerAt = now;
                        w.ownedUpperActivated = true;
                        w.originallyOwned = installed;
                        w.originalRevision = revision;
                        w.committedAt = started;
                        w.initialPlayerBlockZ = player.getBlockZ();
                        LOG.info("UPPER_BRIDGE event=REAL_EXACT_OWNED_SAFE_UPPER_ACTIVATION {}",
                                w.receipt(c, named));
                    }
                    requireFixture(c, now - w.forkAt <= OWNER_LIMIT,
                            "no simultaneously safe lower-first competitor, independent complete"
                                    + " +1Y path and exact Goal-owned upper-bridge route"
                                    + " after physical off-centre landing", w, named);
                } else {
                    if (w.driftAt < 0) {
                        // Only Survival player's natural, collision-resolved movement.
                        // Stop after its first actual one-block target-position change.
                        player.move(MovementType.SELF, new Vec3d(0.0D, -0.08D, -0.08D));
                        require(c, hasFootSupport(c, player) && !insideSolid(c, player)
                                        && player.getPos().distanceTo(w.previousPlayer) <= 0.20D,
                                "PHYSICS_INVALID: Survival runner lost collision/foot support", w, named);
                        int movedZ = Math.abs(player.getBlockZ() - w.initialPlayerBlockZ);
                        requireFixture(c, movedZ <= 1,
                                "fixture moved player through multiple target blocks", w, named);
                        if (movedZ == 1) {
                            w.driftAt = now;
                            w.driftWorldTick = c.getWorld().getTime();
                            w.lastFreshWorldAtDrift = (Long) field(goal, "lastFreshProbeAt");
                            w.freshProbeCountAtDrift = (Long) field(goal, "freshProbeCount");
                            w.distanceAtDrift = actor.distanceTo(player.getPos());
                            w.actorAtDrift = actor;
                            // Natural arrival at the upper endpoint can finish
                            // its owned Path before the runner reaches the next
                            // target block; this is success, not owner theft.
                            require(c, w.higherGroundedLanding
                                            || request.crossedNomad$getRequestRevision()
                                                    == w.originalRevision
                                                && named.getNavigation().getCurrentPath()
                                                    == w.originallyOwned,
                                    "RED_UPPER_OWNER_CHANGED_BEFORE_DRIFT_WITHOUT_HIGHER_LANDING", w, named);
                            LOG.info("UPPER_BRIDGE event=ONE_BLOCK_PHYSICAL_TARGET_DRIFT {}", w.receipt(c, named));
                        }
                        requireFixture(c, now - w.ownerAt <= DRIFT_LIMIT,
                                "supported player failed to drift exactly one block", w, named);
                    } else if (w.verifiedAt < 0) {
                        // Check the Goal's own admitted fresh probe, not our
                        // independent read-only fixture probe. A complete
                        // and safe route to the actual player must be allowed
                        // to replace the temporary upper bridge, never vetoed.
                        long lastFreshWorld = (Long) field(goal, "lastFreshProbeAt");
                        long freshProbeCount = (Long) field(goal, "freshProbeCount");
                        // Goal timestamps are ABSOLUTE ServerWorld ticks. The
                        // GameTest clock starts at zero: comparing the two
                        // previously accepted the PRE-drift probe at world
                        // tick 4697 as "new" at GameTest tick 70. Require an
                        // actual newly ADMITTED Goal probe after physical
                        // player drift, not a denial (lastProbe UNKNOWN).
                        if (now > w.driftAt && freshProbeCount > w.freshProbeCountAtDrift
                                && lastFreshWorld > w.lastFreshWorldAtDrift
                                && lastFreshWorld >= w.driftWorldTick) {
                            Path fresh = CrossedNaturalPathProbe.findFreshPathTo(named, player, 1);
                            boolean safeCompletePlayer = fresh != null && fresh.reachesTarget()
                                    && fresh.getEnd() != null
                                    && CrossedNavigationHelper.isEntireTerrainSafePath(
                                            named, fresh, named.getMaximumPlannedDrop());
                            boolean stillOwnedUpper = !w.originallyOwned.isFinished()
                                    && named.getNavigation().getCurrentPath() == w.originallyOwned
                                    && request.crossedNomad$getRequestRevision() == w.originalRevision
                                    && (Path) field(goal, "ownedPath") == w.originallyOwned
                                    && (Long) field(goal, "ownedRequest") == w.originalRevision
                                    && (Long) field(goal, "upperBridgeOwnedRequest") == w.originalRevision
                                    && w.upperEnd.equals(field(goal, "upperBridgeStand"))
                                    && CrossedNavigationHelper.isEntireTerrainSafePath(
                                            named, w.originallyOwned, named.getMaximumPlannedDrop())
                                    && neverBelowGainedHeight(w.originallyOwned, w.stand.getY());
                            w.freshAfterDrift = now;
                            w.ownerStillLiveAfterDrift |= stillOwnedUpper;
                            w.upperPathWasSafeAfterDrift |= stillOwnedUpper || safeCompletePlayer;
                            require(c, stillOwnedUpper || w.higherGroundedLanding
                                            || safeCompletePlayer,
                                    "RED_UPPER_OWNER_LOST_ON_ONE_BLOCK_DRIFT_WITHOUT"
                                            + " HIGHER_LANDING_OR_COMPLETE_PLAYER_ROUTE", w, named);
                            w.verifiedAt = now;
                            LOG.info("UPPER_BRIDGE event=REAL_POST_DRIFT_FRESH_PROBE "
                                            + "upperStillOwned={} alreadyLandedHigher={} "
                                            + "completePlayer={} {}", stillOwnedUpper,
                                    w.higherGroundedLanding, safeCompletePlayer, w.receipt(c, named));
                        }
                        require(c, now - w.driftAt <= 6L,
                                "RED_UPPER_OWNER_NO_ADMITTED_FRESH_PROBE_AFTER_DRIFT", w, named);
                    } else {
                        w.retainedFrames++;
                        if (w.higherGroundedLanding
                                && w.physicalTravel >= 0.55D
                                && w.distanceAtDrift - w.bestGroundedDistance >= 0.65D) {
                            require(c, named.getBuildBlocksAvailable() <= w.initialBudget - 1,
                                    "PHYSICS_INVALID: built-block budget regained after placement", w, named);
                            require(c, w.ownedUpperActivated && w.upperOptionProved
                                            && w.lowerCompetitionProved && w.freshAfterDrift > w.driftAt,
                                    "PHYSICS_INVALID: no true certified and owned upper route"
                                            + " plus admitted postdrift player probe", w, named);
                            LOG.info("UPPER_BRIDGE event=REAL_SUPPORTED_HIGHER_CLOSING_PASS {}",
                                    w.receipt(c, named));
                            named.discard();
                            player.discard();
                            c.complete();
                            return;
                        }
                        require(c, now - w.verifiedAt <= RECOVERY_LIMIT,
                                "RED_UPPER_BRIDGE_NO_BOUNDED_SUPPORTED_HIGHER_LANDING_AND_CLOSING", w, named);
                    }
                }
            }

            if (now % 10L == 0L) {
                LOG.info("MIXED_OWNER_TRACE {} actor={} player={}",
                        w.receipt(c, named), c.getRelative(actor), c.getRelative(player.getPos()));
            }
            w.previousActor = actor;
            w.previousPlayer = player.getPos();
        });
    }

    private static boolean isRealMixedCandidate(NamedCrewCrossedEntity named,
            PlayerEntity player, Path path, BlockPos first, Witness w) {
        if (path == null || path.getEnd() == null || first == null || path.isFinished()
                || path.reachesTarget() || !path.getEnd().getBlockPos().equals(w.terminal)
                || first.getY() != w.stand.getY() - 1
                || path.getEnd().getBlockPos().getY() <= w.stand.getY()
                || path.getEnd().getBlockPos().getSquaredDistance(player.getBlockPos()) + 4D
                        >= w.stand.getSquaredDistance(player.getBlockPos())) {
            return false;
        }
        return CrossedNavigationHelper.isEntireTerrainSafePath(
                named, path, named.getMaximumPlannedDrop());
    }

    /** The complete +1Y intermediate is a REAL vanilla route, not a test stub. */
    private static boolean isRealUpperOption(NamedCrewCrossedEntity named,
            Path path, Witness w) {
        if (path == null || path.getEnd() == null || path.isFinished()
                || !path.reachesTarget() || path.getLength() < 2 || path.getLength() > 4
                || w.upperEnd == null || w.stand == null
                || !w.upperEnd.equals(path.getTarget())
                || !w.upperEnd.equals(path.getEnd().getBlockPos())
                || w.upperEnd.getY() != w.stand.getY() + 1
                || !CrossedNavigationHelper.isValidGroundPos(named.getWorld(), w.upperEnd)
                || !CrossedNavigationHelper.isEntireTerrainSafePath(
                        named, path, named.getMaximumPlannedDrop())) {
            return false;
        }
        return neverBelowGainedHeight(path, w.stand.getY());
    }

    /** No safe complete upper walk may cheat by first stepping down a level. */
    private static boolean neverBelowGainedHeight(Path path, int gainedY) {
        if (path == null) return false;
        for (int i = Math.max(0, path.getCurrentNodeIndex()); i < path.getLength(); i++) {
            if (path.getNode(i).getBlockPos().getY() < gainedY) return false;
        }
        return true;
    }

    private static BlockPos firstDescendingNodeAfterVanillaRoot(Path path, BlockPos stand) {
        if (path == null || stand == null) return null;
        int index = Math.max(0, path.getCurrentNodeIndex());
        if (index >= path.getLength()) return null;
        BlockPos root = path.getNode(index).getBlockPos();
        int dx = root.getX() - stand.getX(), dz = root.getZ() - stand.getZ();
        if (root.getY() == stand.getY() && dx * dx + dz * dz <= 1
                && index + 1 < path.getLength()) {
            index++;
        }
        return path.getNode(index).getBlockPos();
    }

    private static void activatePhysicalMixedFork(TestContext c,
            NamedCrewCrossedEntity named, PlayerEntity player, Witness w) {
        Map<Long, Integer> feet = new HashMap<>();
        reserve(feet, 15, 7, 4); // Real cobble support, never replaced.
        reserve(feet, 15, 6, 3); // First down.
        reserve(feet, 15, 5, 3);
        reserve(feet, 14, 5, 3);
        reserve(feet, 13, 5, 4);
        reserve(feet, 13, 6, 5); // Higher but still incomplete endpoint.
        reserve(feet, 15, 8, 4); // Support beneath a real off-centre landing.
        // NEW distinct branch: one supported +1Y stand, reachable by a REAL
        // short upper A* from the off-centre touching actor (15,8,y4).
        // It is not a complete path to the player's Y9 crown. Preserve the
        // original DOWN-first/Y5-terminal mixed path as the competing option.
        // x16,z7 is outside the real offcenter actor's bounding box at t59;
        // x14,z7/z8 would overlap the actor while building the y4 foundation,
        // therefore cannot truthfully be placed mid-simulation. This west/east
        // choice avoids synthetic occupancy exceptions and leaves the original
        // first-DOWN corridor at x15,z6 completely unchanged.
        reserve(feet, 16, 7, 5);
        for (int x = 13; x <= 18; x++) {
            for (int z = 4; z <= 9; z++) {
                Integer groundFeet = feet.get(cellKey(x, z));
                for (int y = 2; y <= 7; y++) {
                    BlockPos local = new BlockPos(x, y, z);
                    BlockPos absolute = c.getAbsolutePos(local);
                    if (absolute.equals(w.support)) continue;
                    if (named.getBoundingBox().intersects(new Box(absolute))
                            || player.getBoundingBox().intersects(new Box(absolute))) {
                        requireFixture(c, c.getWorld().getBlockState(absolute).isAir(),
                                "fork wanted to overwrite live actor/player collision", w, named);
                        continue;
                    }
                    boolean adjacentVoid = x == 14 && (z == 7 || z == 8);
                    c.setBlockState(local, groundFeet == null
                            ? adjacentVoid ? Blocks.AIR.getDefaultState() : Blocks.BEDROCK.getDefaultState()
                            : y < groundFeet - 1 ? Blocks.BEDROCK.getDefaultState()
                            : y == groundFeet - 1 ? Blocks.STONE.getDefaultState()
                            : Blocks.AIR.getDefaultState());
                }
            }
        }
        requireFixture(c, c.getWorld().getBlockState(w.support).isOf(Blocks.COBBLESTONE)
                        && !insideSolid(c, named) && !insideSolid(c, player)
                        && hasFootSupport(c, named) && hasFootSupport(c, player),
                "real built support/physical collision lost while opening corridor", w, named);
        for (int x = 13; x <= 18; x++) {
            for (int z = 4; z <= 9; z++) {
                Integer y = feet.get(cellKey(x, z));
                if (y == null || (x == 15 && z == 7)) continue;
                BlockPos cell = c.getAbsolutePos(new BlockPos(x, y, z));
                requireFixture(c, CrossedNavigationHelper.isValidGroundPos(c.getWorld(), cell)
                                && c.getWorld().getBlockState(cell).isAir()
                                && c.getWorld().getBlockState(cell.up()).isAir(),
                        "actual supported mixed corridor became blocked/unsafe at " + cell, w, named);
            }
        }
        requireFixture(c, CrossedNavigationHelper.isValidGroundPos(c.getWorld(), w.upperEnd)
                        && c.getWorld().getBlockState(w.upperEnd.down()).isOf(Blocks.STONE)
                        && w.upperEnd.getY() == w.stand.getY() + 1
                        && w.upperEnd.getSquaredDistance(player.getBlockPos())
                                < w.stand.getSquaredDistance(player.getBlockPos()),
                "independent +1Y upper stand is not supported, clear and closer to live player", w, named);
    }

    private static long cellKey(int x, int z) {
        return ((long) x << 32) ^ (z & 0xffffffffL);
    }

    private static void reserve(Map<Long, Integer> feet, int x, int z, int y) {
        feet.put(cellKey(x, z), y);
    }

    private static boolean hasFootSupport(TestContext c, Entity e) {
        Box b = e.getBoundingBox();
        return c.getWorld().getBlockCollisions(e, new Box(
                b.minX + 0.015D, b.minY - 0.13D, b.minZ + 0.015D,
                b.maxX - 0.015D, b.minY - 0.002D, b.maxZ - 0.015D))
                .iterator().hasNext();
    }

    private static boolean hasOneBlockLowerSupport(TestContext c, Entity e) {
        Box b = e.getBoundingBox();
        return c.getWorld().getBlockCollisions(e, new Box(
                b.minX + 0.025D, b.minY - 1.12D, b.minZ + 0.025D,
                b.maxX - 0.025D, b.minY - 0.98D, b.maxZ - 0.025D))
                .iterator().hasNext();
    }

    private static boolean insideSolid(TestContext c, Entity e) {
        return c.getWorld().getBlockCollisions(e,
                e.getBoundingBox().contract(0.015D)).iterator().hasNext();
    }

    private static BlockPos localBlock(TestContext c, BlockPos absolute) {
        return BlockPos.ofFloored(c.getRelative(Vec3d.ofBottomCenter(absolute)));
    }

    private static Object field(CrossedTraversalGoal goal, String name) {
        try {
            Field field = CrossedTraversalGoal.class.getDeclaredField(name);
            field.setAccessible(true);
            return field.get(goal);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError("cannot inspect real pursuit owner field " + name, e);
        }
    }

    private static BlockPos actionPos(Object action, String name) {
        try {
            Method method = action.getClass().getDeclaredMethod(name);
            method.setAccessible(true);
            return (BlockPos) method.invoke(action);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError("cannot inspect real PLACE_STEP " + name, e);
        }
    }

    private static void require(TestContext c, boolean ok, String message,
            Witness w, NamedCrewCrossedEntity named) {
        if (ok) return;
        LOG.error("MIXED_OWNER_FAIL reason={} {}", message, w.receipt(c, named));
        c.throwGameTestException("MIXED_OWNER_FAIL " + message
                + " selected=" + w.selected + " offcentre=" + w.offcentreLand
                + " owner=" + w.ownerAt + " drift=" + w.driftAt);
    }

    private static void requireFixture(TestContext c, boolean ok, String message,
            Witness w, NamedCrewCrossedEntity named) {
        if (ok) return;
        LOG.error("MIXED_OWNER_INVALID_FIXTURE reason={} {}", message, w.receipt(c, named));
        c.throwGameTestException("MIXED_OWNER_INVALID_FIXTURE " + message
                + " selected=" + w.selected + " offcentre=" + w.offcentreLand
                + " owner=" + w.ownerAt + " drift=" + w.driftAt);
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
        for (int x : new int[]{0, 15, 31}) {
            for (int z : new int[]{0, 15}) {
                ChunkPos chunk = new ChunkPos(c.getAbsolutePos(new BlockPos(x, 2, z)));
                c.getWorld().getChunkManager().addTicket(TICKET, chunk, 31, chunk);
            }
        }
    }

    private static void prepareOakCanopy(TestContext c) {
        net.minecraft.block.BlockState leaves = Blocks.OAK_LEAVES.getDefaultState()
                .with(LeavesBlock.PERSISTENT, true);
        for (int y = 6; y <= 8; y++) {
            for (int x = 10; x <= 14; x++) {
                for (int z = 5; z <= 9; z++) c.setBlockState(new BlockPos(x, y, z), leaves);
            }
        }
        for (int x = 8; x <= 19; x++) {
            for (int z = 2; z <= 12; z++) c.setBlockState(new BlockPos(x, 8, z), leaves);
        }
        for (int x = 11; x <= 13; x++) {
            for (int z = 6; z <= 8; z++) c.setBlockState(new BlockPos(x, 9, z), leaves);
        }
        for (int y = 2; y <= 8; y++) c.setBlockState(new BlockPos(12, y, 7), Blocks.OAK_LOG);
    }
}
