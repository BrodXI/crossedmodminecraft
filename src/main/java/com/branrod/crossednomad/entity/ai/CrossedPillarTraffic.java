package com.branrod.crossednomad.entity.ai;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;

import com.branrod.crossednomad.CrossedNomad;
import com.branrod.crossednomad.entity.Crossed;
import com.branrod.crossednomad.util.CrossedTerrainCoordinator;

import net.minecraft.entity.Entity;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;

/**
 * Bounded vacancy coordination for multiple *actual* physical bodies in one
 * already-owned PILLAR_UP block. Only the individual actor's traversal goal
 * may issue MOVE, and no support is placed before the executor's unchanged
 * physical collision/policy/material/claim checks.
 */
final class CrossedPillarTraffic {
    private static final int MAX_ROOT_BODIES = 6;
    private static final int MAX_CHAIN_ACTORS = 4;
    private static final int MAX_TOTAL_ACTORS = 12;
    private static final int MAX_SEARCH_NODES = 28;
    private static final int MAX_SEARCHES_PER_TICK = 2;
    private static final long SEARCH_RETRY_TICKS = 12L;
    private static final long MAX_LEASE_TICKS = 40L;
    private static final Direction[] CARDINAL = {
            Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST
    };
    private static final Map<MinecraftServer, State> SERVERS = new WeakHashMap<>();

    record Order(BlockPos base, BlockPos source, BlockPos destination, boolean move) {}
    private record Step(UUID actor, BlockPos source, BlockPos destination) {}
    private static final class Chain {
        final List<Step> ordered; // Outermost empty vacancy first, placement-cell occupant last.
        int stage;
        Chain(List<Step> steps) { this.ordered = List.copyOf(steps); }
    }
    private static final class Lease {
        final UUID owner;
        final UUID target;
        final BlockPos base;
        final long claimSequence;
        final long expiresAt;
        final List<Chain> chains = new ArrayList<>();
        Lease(UUID owner, UUID target, BlockPos base, long claimSequence, long expiry) {
            this.owner = owner;
            this.target = target;
            this.base = base.toImmutable();
            this.claimSequence = claimSequence;
            this.expiresAt = expiry;
        }
    }
    private record Assignment(Lease lease, Chain chain, int stage) {}
    private static final class State {
        final Map<UUID, Lease> ownerLeases = new HashMap<>();
        final Map<UUID, Assignment> actorAssignments = new HashMap<>();
        final Map<UUID, Long> nextAttempt = new HashMap<>();
        long currentTick = Long.MIN_VALUE;
        long cleanupTick = Long.MIN_VALUE;
        int searches;
    }

    private CrossedPillarTraffic() {}

    /** Called exclusively from a real CENTERING placement-occupancy veto. */
    static synchronized void blocked(Crossed builder, BlockPos base, long now) {
        if (!(builder.getWorld() instanceof ServerWorld world) || builder.getTarget() == null
                || !builder.isValidLiveTarget(builder.getTarget())) { return; }
        State state = SERVERS.computeIfAbsent(world.getServer(), ignored -> new State());
        cleanup(world, state, now);
        Lease active = state.ownerLeases.get(builder.getUuid());
        if (active != null && !valid(world, active, now)) {
            release(state, active);
            active = null;
        }
        if (active != null && active.chains.stream().anyMatch(
                chain -> chain.stage < chain.ordered.size())) { return; }
        // All physical movement from the prior batch finished. Keep its
        // cleared actors stationary and try another batch of *different*
        // blocking bodies, without renewing the builder's original deadline.
        if (now < state.nextAttempt.getOrDefault(builder.getUuid(), Long.MIN_VALUE)) { return; }
        if (state.currentTick != now) { state.currentTick = now; state.searches = 0; }
        if (state.searches++ >= MAX_SEARCHES_PER_TICK) { return; }
        state.nextAttempt.put(builder.getUuid(), now + SEARCH_RETRY_TICKS);
        UUID target = builder.getTarget().getUuid();
        // Do not impose conflicting movement schedules on distinct builders of
        // the same target. This does NOT release either real terrain claim.
        for (Lease plan : state.ownerLeases.values()) {
            if (plan != active && target.equals(plan.target) && valid(world, plan, now)) { return; }
        }
        Box placement = new Box(base);
        List<Entity> atBase = world.getOtherEntities(builder, placement,
                other -> other.isAlive() && other.getBoundingBox().intersects(placement));
        if (atBase.isEmpty()) { return; }
        CrossedTerrainCoordinator.PillarClearance claim = null;
        for (Entity at : atBase) {
            if (!(at instanceof Crossed follower) || !eligible(follower, target)) { continue; }
            CrossedTerrainCoordinator.PillarClearance found =
                    CrossedTerrainCoordinator.findPillarClearance(follower);
            if (found != null && found.owner().equals(builder.getUuid()) && found.base().equals(base)) {
                claim = found;
                break;
            }
        }
        if (claim == null) {
            if (builder.getCommandTags().contains("crossed_nomad.p43_multi_root_trace"))
                CrossedNomad.LOGGER.info("[P43MultiRoot] tick={} owner={} base={} blockers={} result=no-live-exact-claim",
                        now, builder.getUuid(), base, atBase.size());
            return;
        } // Exact live claim is the sole authority.
        if (active != null && active.claimSequence != claim.sequence()) { return; }
        Lease lease = active != null ? active : new Lease(builder.getUuid(), target, base,
                claim.sequence(), now + MAX_LEASE_TICKS);
        Set<UUID> usedActors = new HashSet<>();
        Set<BlockPos> occupiedStaging = new HashSet<>();
        for (Chain old : lease.chains) {
            for (Step step : old.ordered) {
                usedActors.add(step.actor());
                occupiedStaging.add(step.destination());
            }
        }
        int searchVisits = 0;
        for (Entity at : atBase) {
            if (lease.chains.size() >= MAX_ROOT_BODIES || usedActors.size() >= MAX_TOTAL_ACTORS
                    || searchVisits >= MAX_SEARCH_NODES) { break; }
            if (!(at instanceof Crossed root) || !eligible(root, target)
                    || usedActors.contains(root.getUuid())) { continue; }
            ArrayList<Step> moves = new ArrayList<>();
            // Earlier batches are excluded by `used` itself. Do not count
            // those holders against this NEW chain's four-actor depth.
            HashSet<UUID> seen = new HashSet<>();
            int[] budget = {MAX_SEARCH_NODES - searchVisits};
            int remainingActors = MAX_TOTAL_ACTORS - usedActors.size();
            if (seekVacancy(world, root, base, target, usedActors, occupiedStaging,
                    seen, moves, budget, remainingActors)
                    && !moves.isEmpty() && withinTotalActorLimit(usedActors.size(), moves.size())) {
                Chain chain = new Chain(moves);
                lease.chains.add(chain);
                for (int i = 0; i < chain.ordered.size(); i++) {
                    Step step = chain.ordered.get(i);
                    usedActors.add(step.actor());
                    occupiedStaging.add(step.destination());
                    state.actorAssignments.put(step.actor(), new Assignment(lease, chain, i));
                }
            }
            searchVisits += MAX_SEARCH_NODES - searchVisits - budget[0];
        }
        if (builder.getCommandTags().contains("crossed_nomad.p43_multi_root_trace")) {
            CrossedNomad.LOGGER.info("[P43MultiRoot] tick={} owner={} base={} blockers={} scheduledChains={} assignedActors={} searches={}",
                    now, builder.getUuid(), base, atBase.size(), lease.chains.size(), usedActors.size(), searchVisits);
            if (lease.chains.isEmpty()) {
                // Passive, existing real body positions only. Never run an
                // uncharged physics probe for trace output or assert a false
                // clearance solely from an entity's block-coordinate Y.
                StringBuilder witness = new StringBuilder();
                int reported = 0;
                for (Entity other : atBase) {
                    if (reported++ >= 5) { break; }
                    witness.append("[").append(other.getId())
                            .append(":foot=").append(other.getY())
                            .append(":bodyMin=").append(other.getBoundingBox().minY)
                            .append(":bodyMax=").append(other.getBoundingBox().maxY)
                            .append(":at=").append(other.getBlockPos()).append("]");
                }
                CrossedNomad.LOGGER.info("[P43MultiRootNoExit] tick={} claimBase={} witness={}",
                        now, base, witness);
            }
        }
        if (!lease.chains.isEmpty()) { state.ownerLeases.put(lease.owner, lease); }
    }

    /** Never enroll a 13th distinct body, even across separate claim batches. */
    static boolean withinTotalActorLimit(int alreadyAssigned, int newActors) {
        return alreadyAssigned >= 0 && newActors > 0
                && alreadyAssigned <= MAX_TOTAL_ACTORS - newActors;
    }

    /** A real 1.8-high Named can physically block a NEXT pillar while its
     * feet are on supported lower terrain. Never make it climb to the claim
     * height first; move it horizontally from its own actual grounded Y. */
    static boolean validClaimBlockingFootHeight(int claimBaseY, int actorFootY) {
        return actorFootY == claimBaseY || actorFootY == claimBaseY - 1;
    }

    /** Pure bounded cardinal topology; no diagonal or synthetic vertical hops. */
    static boolean boundedCardinal(BlockPos base, BlockPos from, BlockPos to) {
        if (base == null || from == null || to == null
                || !validClaimBlockingFootHeight(base.getY(), from.getY())
                || to.getY() != from.getY()) { return false; }
        return Math.abs(to.getX() - from.getX()) + Math.abs(to.getZ() - from.getZ()) == 1
                && Math.abs(from.getX() - base.getX()) + Math.abs(from.getZ() - base.getZ()) <= 4
                && Math.abs(to.getX() - base.getX()) + Math.abs(to.getZ() - base.getZ()) <= 4;
    }

    /** Preserve the actor's real lateral offset: a cardinal escape must not
     * steer diagonally TOWARD another still-overlapping real body just to
     * center an arbitrary block. The actual move remains real MoveControl. */
    static Vec3d axisAlignedTarget(Vec3d position, BlockPos source, BlockPos destination) {
        if (source.getX() != destination.getX()) {
            return new Vec3d(destination.getX() + 0.5D, position.y, position.z);
        }
        return new Vec3d(position.x, position.y, destination.getZ() + 0.5D);
    }

    /** Certify clearance using the actual endpoint box, never an optimistic center preview. */
    static boolean clearsClaimBox(Box actualEndpoint, BlockPos base) {
        return !actualEndpoint.intersects(new Box(base).expand(0.02D));
    }

    /** A vacancy stage is physically finished only when the entire live body
     * clears both its previous source cell and the claimed construction cube.
     * Reaching a destination BlockPos alone can leave a lower torso inside it. */
    static boolean vacatedSourceAndClaim(Box body, BlockPos source, BlockPos base) {
        return !body.intersects(new Box(source)) && clearsClaimBox(body, base);
    }

    private static boolean seekVacancy(ServerWorld world, Crossed actor, BlockPos base, UUID target,
            Set<UUID> used, Set<BlockPos> reserved, Set<UUID> seen,
            List<Step> reversed, int[] budget, int remainingActors) {
        if (budget[0]-- <= 0 || seen.size() >= Math.min(MAX_CHAIN_ACTORS, remainingActors)
                || !eligible(actor, target) || used.contains(actor.getUuid())
                || !seen.add(actor.getUuid())
                || !validClaimBlockingFootHeight(base.getY(), actor.getBlockPos().getY())
                || reversed.size() >= MAX_CHAIN_ACTORS) { return false; }
        BlockPos source = actor.getBlockPos();
        int offset = Math.floorMod(actor.getUuid().hashCode(), CARDINAL.length);
        for (int outward = 1; outward >= 0; outward--) {
            for (int i = 0; i < CARDINAL.length; i++) {
                BlockPos next = source.offset(CARDINAL[(offset + i) % CARDINAL.length]);
                int currentRadius = Math.abs(source.getX() - base.getX())
                        + Math.abs(source.getZ() - base.getZ());
                int nextRadius = Math.abs(next.getX() - base.getX())
                        + Math.abs(next.getZ() - base.getZ());
                if (!boundedCardinal(base, source, next) || next.equals(base) || reserved.contains(next)
                        || (outward == 1 && nextRadius <= currentRadius)
                        || (outward == 0 && nextRadius > currentRadius)) { continue; }
                if (!CrossedTraversalGoal.reservePhysicalPillarProbe(actor, world)) {
                    // Budget exhaustion is UNKNOWN, not permission to move
                    // or to run an uncharged collision/world scan.
                    budget[0] = 0;
                    return false;
                }
                if (!actor.getTraversalGoal().terrainSafeClaimVacancy(world, source, next, base)) { continue; }
                Vec3d endCenter = axisAlignedTarget(actor.getPos(), source, next);
                Box end = actor.getBoundingBox().offset(endCenter.x - actor.getX(),
                        endCenter.y - actor.getY(), endCenter.z - actor.getZ());
                if (!clearsClaimBox(end, base)) {
                    // A cardinal move that still occupies the claim is not a vacancy stage.
                    continue;
                }
                List<Entity> blockers = world.getOtherEntities(actor, end,
                        other -> other.isAlive() && other.getBoundingBox().intersects(end));
                if (blockers.isEmpty()) {
                    if (!actor.getTraversalGoal().physicallySafeClaimVacancy(world, source, next, base)) { continue; }
                    reversed.add(new Step(actor.getUuid(), source, next));
                    return true;
                }
                if (blockers.isEmpty() || blockers.size() > 2
                        || seen.size() + blockers.size() > Math.min(MAX_CHAIN_ACTORS, remainingActors)) { continue; }
                // A destination cell can itself contain two overlapping real
                // followers. Drain BOTH toward distinct free stands before
                // ever asking the inner actor to take that occupied endpoint.
                int before = reversed.size();
                Set<UUID> beforeSeen = new HashSet<>(seen);
                boolean allCleared = true;
                for (Entity obstruction : blockers) {
                    if (!(obstruction instanceof Crossed other) || seen.contains(other.getUuid())
                            || used.contains(other.getUuid()) || !eligible(other, target)) {
                        allCleared = false;
                        break;
                    }
                    Set<BlockPos> forbidden = new HashSet<>(reserved);
                    for (Step staged : reversed) { forbidden.add(staged.destination()); }
                    if (!seekVacancy(world, other, base, target, used, forbidden,
                            seen, reversed, budget, remainingActors)) {
                        allCleared = false;
                        break;
                    }
                }
                if (allCleared && reversed.size() < MAX_CHAIN_ACTORS) {
                    reversed.add(new Step(actor.getUuid(), source, next));
                    return true;
                }
                while (reversed.size() > before) { reversed.remove(reversed.size() - 1); }
                seen.clear();
                seen.addAll(beforeSeen);
            }
        }
        seen.remove(actor.getUuid());
        return false;
    }

    private static boolean eligible(Crossed mob, UUID target) {
        return mob != null && mob.isAlive() && !mob.isRemoved()
                && mob.getTarget() != null && target.equals(mob.getTarget().getUuid())
                && mob.isValidLiveTarget(mob.getTarget())
                && mob.getTraversalGoal().eligibleForClaimVacancy();
    }

    private static boolean valid(ServerWorld world, Lease lease, long now) {
        if (now >= lease.expiresAt || lease.chains.isEmpty()) { return false; }
        if (!(world.getEntity(lease.owner) instanceof Crossed owner) || owner.getTarget() == null
                || !owner.isAlive() || !lease.target.equals(owner.getTarget().getUuid())) { return false; }
        // A follower remains under its exact claimed builder's coordination
        // even after leaving the placement cube. This prevents reoccupation
        // before the unchanged executor has physically completed its jump.
        Chain first = lease.chains.get(0);
        if (first.ordered.isEmpty() || !(world.getEntity(first.ordered.get(0).actor())
                instanceof Crossed follower)) { return false; }
        return CrossedTerrainCoordinator.isLivePillarClearance(follower,
                new CrossedTerrainCoordinator.PillarClearance(
                        lease.owner, lease.base, lease.claimSequence));
    }

    private static void release(State state, Lease lease) {
        state.ownerLeases.remove(lease.owner, lease);
        for (Chain chain : lease.chains) {
            for (Step step : chain.ordered) {
                Assignment assignment = state.actorAssignments.get(step.actor());
                if (assignment != null && assignment.lease == lease) {
                    state.actorAssignments.remove(step.actor());
                }
            }
        }
    }

    private static void cleanup(ServerWorld world, State state, long now) {
        if (state.cleanupTick != Long.MIN_VALUE && now >= state.cleanupTick
                && now - state.cleanupTick < 20L) { return; }
        state.cleanupTick = now;
        for (Lease plan : List.copyOf(state.ownerLeases.values())) {
            if (!valid(world, plan, now)) { release(state, plan); }
        }
        state.nextAttempt.entrySet().removeIf(entry -> entry.getValue() + 20L <= now);
    }

    /** Called in an individual actor's Goal tick, O(1) in idle gameplay. */
    static synchronized Order instruction(Crossed actor, long now) {
        if (!(actor.getWorld() instanceof ServerWorld world)) { return null; }
        State state = SERVERS.get(world.getServer());
        if (state == null) { return null; }
        Assignment assignment = state.actorAssignments.get(actor.getUuid());
        if (assignment == null) { return null; }
        Lease lease = assignment.lease();
        if (now >= lease.expiresAt
                && actor.getCommandTags().contains("crossed_nomad.p43_multi_root_trace")) {
            CrossedNomad.LOGGER.info(
                    "[P43StageLeaseExpired] tick={} owner={} actor={} base={} chainStage={}/{} actorBlock={} body={}",
                    now, lease.owner, actor.getUuid(), lease.base,
                    assignment.chain().stage, assignment.chain().ordered.size(),
                    actor.getBlockPos(), actor.getBoundingBox());
        }
        if (!valid(world, lease, now) || !eligible(actor, lease.target)) {
            release(state, lease);
            return null;
        }
        Chain chain = assignment.chain();
        Step step = chain.ordered.get(assignment.stage());
        if (assignment.stage() < chain.stage) {
            // A finished mover may be shoved farther OUT by actual vanilla
            // collision. That is still a real vacancy, not a reason to drag it
            // back toward its source or abort every other actor's lease.
            // Re-arm only when its actual body reoccupies the old source/base.
            boolean sourceStillClear = vacatedSourceAndClaim(
                    actor.getBoundingBox(), step.source(), lease.base);
            return sourceStillClear
                    ? new Order(lease.base, step.source(), actor.getBlockPos(), false)
                    : new Order(lease.base, step.source(), step.destination(), true);
        }
        if (assignment.stage() > chain.stage) {
            return new Order(lease.base, step.source(), actor.getBlockPos(), false); // Hold until real predecessor has moved.
        }
        if (actor.getBlockPos().equals(step.destination())
                && vacatedSourceAndClaim(actor.getBoundingBox(), step.source(), lease.base)) {
            chain.stage++;
            if (actor.getCommandTags().contains("crossed_nomad.p43_multi_root_trace"))
                CrossedNomad.LOGGER.info("[P43MultiRootMove] tick={} owner={} actor={} stage={}/{} source={} target={}",
                        now, lease.owner, actor.getUuid(), chain.stage, chain.ordered.size(),
                        step.source(), step.destination());
            return new Order(lease.base, step.source(), step.destination(), false);
        }
        if (now % 10L == 0L
                && actor.getCommandTags().contains("crossed_nomad.p43_multi_root_trace")) {
            CrossedNomad.LOGGER.info(
                    "[P43StageWaiting] tick={} owner={} actor={} stage={}/{} leaseExpiresAt={} source={} destination={} actualBlock={} actualPos={} bodyOverSource={} bodyOverClaim={} destinationReached={}",
                    now, lease.owner, actor.getUuid(), chain.stage, chain.ordered.size(),
                    lease.expiresAt, step.source(), step.destination(), actor.getBlockPos(), actor.getPos(),
                    actor.getBoundingBox().intersects(new Box(step.source())),
                    !clearsClaimBox(actor.getBoundingBox(), lease.base),
                    actor.getBlockPos().equals(step.destination()));
        }
        return new Order(lease.base, step.source(), step.destination(), true);
    }

    static synchronized void abandon(Crossed actor) {
        if (!(actor.getWorld() instanceof ServerWorld world)) { return; }
        State state = SERVERS.get(world.getServer());
        if (state == null) { return; }
        Assignment assignment = state.actorAssignments.get(actor.getUuid());
        if (assignment != null) { release(state, assignment.lease()); }
    }
}
