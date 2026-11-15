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
 * Physical vacancy transfer for one genuinely blocked, live claimed pillar.
 * The coordinator owns only a bounded *instruction sequence*, never movement.
 * Every actor's CrossedTraversalGoal alone issues MoveControl commands after
 * live block, sweep, ground, target, and endpoint collision revalidation.
 */
final class CrossedPillarVacancyChain {
    private static final int MAX_STEPS = 4;
    private static final int MAX_SEARCH_VISITS = 28;
    private static final int MAX_TOTAL_COORDINATED_ACTORS = 12;
    private static final int RETRY_TICKS = 10;
    private static final int NO_SAFE_SEARCHES_BEFORE_YIELD = 3;
    private static final int MAX_NEW_SEARCHES_PER_TICK = 2;
    // A persistently denied physical MOVE is not a usable vacancy plan.
    // Never try to drive through it or consume the remainder of a 42-tick
    // lease while the live collision certificate continuously says no.
    private static final int BLOCKED_MOVE_REPLAN_TICKS = 6;
    static final long LEASE_TICKS = 42L;
    // A builder can encounter an already-running same-target clearance lease.
    // Keep its exact pillar action alive through that lease and one full
    // replacement lease; the generic 45-tick action wait ended only 3 ticks
    // after the first 42-tick vacancy lease expired.
    // This 90-tick ceiling may be shortened only by three identical bounded
    // searches proving that the exact obstruction has no legal vacancy chain.
    static final long PILLAR_OBSTRUCTION_WAIT_TICKS = LEASE_TICKS * 2L + 6L;
    private static final Direction[] CARDINAL = {
            Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST };
    private static final Map<MinecraftServer, State> STATES = new WeakHashMap<>();

    record Instruction(BlockPos base, BlockPos source, BlockPos destination, boolean moving) {}
    /** End body is a planning-only reservation, never physical proof of arrival. */
    record Step(UUID actor, BlockPos source, BlockPos destination, Box projectedBody, Box sourceBody) {
        // Four-argument construction is retained for existing pure geometry tests.
        Step(UUID actor, BlockPos source, BlockPos destination, Box projectedBody) {
            this(actor, source, destination, projectedBody, new Box(source));
        }
        @Override public String toString() {
            return "Step[actor=" + actor + ", source=" + source + ", destination=" + destination + "]";
        }
    }
    /** Consecutive complete bounded searches for the same exact blocked claim. */
    record NoSafeWitness(BlockPos base, long claimSequence, Set<UUID> blockers,
            long firstAt, long lastAt, int searches) {
        NoSafeWitness {
            base = base.toImmutable();
            blockers = Set.copyOf(blockers);
        }
    }
    /** Deferred, already scanned physical dependency. Never a MOVE permit. */
    private record BlockedEdge(BlockPos destination, Box end, List<Entity> bodies) {}

    private static final class Plan {
        final UUID owner;
        final UUID target;
        final BlockPos base;
        final long claimSequence;
        final long expiry;
        final List<Step> steps; // Reverse vacancy order: first outermost, last base occupant.
        // At most four actual moves; independent, disjoint swept corridors may
        // advance concurrently. A dependent stage still waits for every real
        // predecessor's grounded source AND claim vacancy witness.
        final int[] requiredEarlierMask;
        final long[] firstDeniedAt;
        final long[] lastDeniedAt;
        int completedMask;
        int stage; // Number of ACTUALLY completed bodies, not a speculative prefix.

        Plan(UUID owner, UUID target, BlockPos base, long claimSequence, long expiry, List<Step> steps) {
            this.owner = owner;
            this.target = target;
            this.base = base.toImmutable();
            this.claimSequence = claimSequence;
            this.expiry = expiry;
            this.steps = List.copyOf(steps);
            this.requiredEarlierMask = new int[steps.size()];
            this.firstDeniedAt = new long[steps.size()];
            this.lastDeniedAt = new long[steps.size()];
            java.util.Arrays.fill(this.firstDeniedAt, Long.MIN_VALUE);
            java.util.Arrays.fill(this.lastDeniedAt, Long.MIN_VALUE);
            for (int i = 0; i < steps.size(); i++) {
                this.requiredEarlierMask[i] = physicalPredecessorMask(this.steps, i);
            }
        }
    }

    private static final class State {
        final Map<UUID, Plan> byOwner = new HashMap<>();
        final Map<UUID, Plan> byActor = new HashMap<>();
        final Map<UUID, Long> nextSearchByOwner = new HashMap<>();
        final Map<UUID, NoSafeWitness> noSafeByOwner = new HashMap<>();
        long tick = Long.MIN_VALUE;
        long lastCleanupAt = Long.MIN_VALUE;
        int searches;
    }

    private CrossedPillarVacancyChain() {}

    /** Only tagged original physical fixtures emit bounded passive reasons
     * for a skipped obstruction search. No extra entity/world probes or
     * movement permissions; ordinary untagged gameplay remains unchanged. */
    private static void traceSkippedObstruction(Crossed owner, BlockPos base,
            long now, String reason, State state) {
        if (owner == null || now % 20L != 0L
                || !owner.getCommandTags().contains("crossed_nomad.p43_vacancy_trace")) { return; }
        CrossedNomad.LOGGER.info(
                "[P43VacancySkip] tick={} owner={} base={} reason={} target={} activeOwners={} coordinatedActors={} searches={}",
                now, owner.getUuid(), base, reason,
                owner.getTarget() == null ? "none" : owner.getTarget().getUuid(),
                state == null ? 0 : state.byOwner.size(),
                state == null ? 0 : state.byActor.size(),
                state == null ? 0 : state.searches);
    }

    /**
     * Record only a completed bounded search that found no legal physical chain.
     * A changed base, claim sequence, blocker set, or long retry gap starts a
     * new witness. Skipped searches and assigned chains must never advance it.
     */
    static NoSafeWitness observeNoSafeSearch(NoSafeWitness previous, BlockPos base,
            long claimSequence, Set<UUID> blockers, long now) {
        if (base == null || blockers == null || blockers.isEmpty()) { return null; }
        if (previous != null && previous.base().equals(base)
                && previous.claimSequence() == claimSequence
                && previous.blockers().equals(blockers)
                && now > previous.lastAt()
                && now - previous.lastAt() <= RETRY_TICKS * 2L) {
            return new NoSafeWitness(base, claimSequence, blockers,
                    previous.firstAt(), now, previous.searches() + 1);
        }
        return new NoSafeWitness(base, claimSequence, blockers, now, now, 1);
    }

    static boolean isUnresolvableNoSafeSearch(NoSafeWitness witness, long now) {
        return witness != null && witness.searches() >= NO_SAFE_SEARCHES_BEFORE_YIELD
                && now >= witness.lastAt()
                && now - witness.firstAt() >= (NO_SAFE_SEARCHES_BEFORE_YIELD - 1L) * RETRY_TICKS;
    }

    /** Called only after the executor's real same-block placement-occupancy veto. */
    static synchronized boolean onPhysicalPillarObstruction(Crossed owner, BlockPos base, long now) {
        if (!(owner.getWorld() instanceof ServerWorld world) || owner.getTarget() == null
                || !owner.isValidLiveTarget(owner.getTarget())) {
            traceSkippedObstruction(owner, base, now, "no-live-target-or-world", null);
            return false;
        }
        CrossedTerrainCoordinator.PillarClearance claim =
                CrossedTerrainCoordinator.liveExactPillarClaim(owner, base);
        boolean trace = owner.getCommandTags().contains("crossed_nomad.p43_vacancy_trace");
        State existingState = STATES.get(world.getServer());
        if (claim == null) {
            if (existingState != null) { existingState.noSafeByOwner.remove(owner.getUuid()); }
            if (trace && now % 40L == 0L) CrossedNomad.LOGGER.info(
                    "[P43VacancyPlan] tick={} owner={} base={} status=no-exact-claim detail={}",
                    now, owner.getUuid(), base,
                    CrossedTerrainCoordinator.debugExactPillarClaimLoss(owner, base));
            return false;
        }
        State state = STATES.computeIfAbsent(world.getServer(), ignored -> new State());
        cleanup(state, world, now);
        Plan existing = state.byOwner.get(owner.getUuid());
        if (existing != null) {
            // This callback occurs only after the SAME actual pillar cube is
            // physically occupied again. A fully completed chain must not
            // suppress a fresh bounded search for a new/re-entering body for
            // the rest of its lease; unfinished real moves stay committed.
            if (hasUnfinishedLeasedMovement(valid(world, existing, now),
                    existing.stage, existing.steps.size())) {
                traceSkippedObstruction(owner, base, now, "unfinished-owner-lease", state);
                return false;
            }
            remove(state, existing);
        }
        // A newly claimed builder cannot also remain a mover in an unrelated
        // live clearance lease, even when both pillar regions are disjoint.
        if (state.byActor.containsKey(owner.getUuid())) {
            state.noSafeByOwner.remove(owner.getUuid());
            traceSkippedObstruction(owner, base, now, "owner-already-moving", state);
            return false;
        }
        if (now < state.nextSearchByOwner.getOrDefault(owner.getUuid(), Long.MIN_VALUE)) {
            traceSkippedObstruction(owner, base, now, "search-cooldown", state);
            return false;
        }
        // Adjacent builders chasing the same player must not enlist one another
        // into opposing physical vacancy chains. Truly distant pillars are a
        // different obstruction, though: serializing a west-flank clearance
        // behind an east-flank clearance needlessly delays both builders.
        // Independence is proved using the complete four-cardinal-step bound,
        // not just the two claimed center points.
        for (Plan active : state.byOwner.values()) {
            if (active.target.equals(owner.getTarget().getUuid()) && valid(world, active, now)
                    && !spatiallyIndependentPillarClaims(active.base, base)) {
                state.noSafeByOwner.remove(owner.getUuid());
                traceSkippedObstruction(owner, base, now, "conflicting-active-lease", state);
                return false;
            }
        }
        // Multiple geographically independent leases still count against the
        // original aggregate coordination ceiling. Never enroll a thirteenth
        // body or search an unbounded number of alternate actors.
        if (!hasAggregateVacancyCapacity(
                state.byOwner.size() + state.byActor.size(), 2)) {
            state.noSafeByOwner.remove(owner.getUuid());
            traceSkippedObstruction(owner, base, now, "aggregate-12-cap", state);
            return false;
        }
        if (state.tick != now) { state.tick = now; state.searches = 0; }
        if (state.searches++ >= MAX_NEW_SEARCHES_PER_TICK) {
            traceSkippedObstruction(owner, base, now, "per-tick-search-cap", state);
            return false;
        }
        state.nextSearchByOwner.put(owner.getUuid(), now + RETRY_TICKS);

        // The actual placement cube is the sole root of a chain. There is no
        // broad proximity/yield order; other pursuit actors are never enlisted.
        Box placement = new Box(base);
        List<Entity> blocking = world.getOtherEntities(owner, placement,
                entity -> entity.isAlive() && entity.getBoundingBox().intersects(placement));
        if (blocking.isEmpty()) {
            state.noSafeByOwner.remove(owner.getUuid());
            return false;
        }
        // The physical placement cube can contain multiple original bodies.
        // Clearing only the first one repeatedly consumed an entire leased
        // turn while the builder's same claimed cell stayed blocked by the
        // others. Accumulate independently certified, ordered moves for as
        // many of the ACTUAL present blockers as four bodies / 28 search
        // visits allow. Each subsequent root is checked against the predicted
        // endpoints of already queued outer stages. No actor moves until the
        // Goal rechecks the exact live claim and every preceding real stage.
        List<Step> reverse = new ArrayList<>(MAX_STEPS);
        Set<UUID> seen = new HashSet<>();
        int[] visits = {0};
        // Passive fixture-only counters. They account for rejection by the
        // EXISTING bounded certificates, without probing blocks/entities a
        // second time or granting a new movement path.
        int[] rejected = trace ? new int[7] : null;
        int coveredBlockers = 0;
        for (Entity entity : blocking) {
            if (!(entity instanceof Crossed first) || !eligible(first, owner.getTarget().getUuid())) {
                if (rejected != null) { rejected[0]++; }
                continue;
            }
            if (seen.contains(first.getUuid())) {
                coveredBlockers++;
                continue;
            }
            if (!hasAvailableVacancyCapacity(reverse.size(), visits[0])) { break; }
            if (findVacancy(world, first, base, owner.getUuid(), owner.getBoundingBox(),
                    owner.getTarget().getUuid(), seen, reverse, visits, rejected)) {
                coveredBlockers++;
            }
        }
        if (!reverse.isEmpty()) {
            if (hasAggregateVacancyCapacity(
                    state.byOwner.size() + state.byActor.size(), reverse.size() + 1)
                    && reverse.stream().noneMatch(step -> state.byActor.containsKey(step.actor()))) {
                Plan plan = new Plan(owner.getUuid(), owner.getTarget().getUuid(), base,
                        claim.sequence(), now + LEASE_TICKS, reverse);
                state.byOwner.put(plan.owner, plan);
                for (Step step : reverse) { state.byActor.put(step.actor(), plan); }
                state.noSafeByOwner.remove(owner.getUuid());
                if (trace) CrossedNomad.LOGGER.info(
                        "[P43VacancyPlan] tick={} owner={} base={} status=assigned blockers={} coveredBlockers={} visits={} steps={}",
                        now, owner.getUuid(), base, blocking.size(), coveredBlockers, visits[0], reverse);
                return false;
            }
            state.noSafeByOwner.remove(owner.getUuid());
            traceSkippedObstruction(owner, base, now, "vacancy-capacity-or-actor-lease", state);
            return false;
        }

        Set<UUID> blockerIds = new HashSet<>(blocking.size());
        for (Entity blocked : blocking) { blockerIds.add(blocked.getUuid()); }
        NoSafeWitness witness = observeNoSafeSearch(
                state.noSafeByOwner.get(owner.getUuid()), base, claim.sequence(), blockerIds, now);
        state.noSafeByOwner.put(owner.getUuid(), witness);
        if (isUnresolvableNoSafeSearch(witness, now)) {
            state.noSafeByOwner.remove(owner.getUuid());
            state.nextSearchByOwner.remove(owner.getUuid());
            if (trace) CrossedNomad.LOGGER.info(
                    "[P43VacancyFallback] tick={} owner={} base={} claimSequence={} searches={} elapsed={} blockers={}",
                    now, owner.getUuid(), base, claim.sequence(), witness.searches(),
                    now - witness.firstAt(), blockerIds);
            return true;
        }
        if (trace) {
            StringBuilder observed = new StringBuilder(96);
            for (int i = 0; i < Math.min(4, blocking.size()); i++) {
                Entity blocked = blocking.get(i);
                if (i != 0) { observed.append(';'); }
                observed.append(blocked.getUuid()).append("@feet=")
                        .append(blocked.getBlockPos().getY())
                        .append("/ground=").append(blocked.isOnGround());
            }
            CrossedNomad.LOGGER.info(
                    "[P43VacancyPlan] tick={} owner={} base={} status=no-safe-chain blockers={} coveredBlockers={} "
                            + "visits={} rejected(ineligible,root,bounds,block,owner,prior,immediate)={} firstBodies={}",
                    now, owner.getUuid(), base, blocking.size(), coveredBlockers, visits[0],
                    java.util.Arrays.toString(rejected), observed);
        }
        return false;
    }

    /**
     * Search only a short, existing physical body chain, not the terrain planner.
     * At most 28 small local certificates per obstruction retry; this never
     * consumes, bypasses or changes the 4/32 planner/probe budgets.
     */
    private static boolean findVacancy(ServerWorld world, Crossed actor, BlockPos base,
            UUID builderId, Box builderBody, UUID target,
            Set<UUID> seen, List<Step> reverse, int[] visits, int[] rejected) {
        if (seen.size() >= MAX_STEPS || visits[0]++ >= MAX_SEARCH_VISITS
                || !eligible(actor, target)
                || !isGroundedPillarVacancyLevel(base, actor.getBlockPos())
                || !seen.add(actor.getUuid())) {
            if (rejected != null) { rejected[1]++; }
            return false;
        }
        BlockPos source = actor.getBlockPos();
        int offset = Math.floorMod(actor.getUuid().hashCode(), CARDINAL.length);
        // Empty cardinal exits always win before a recursive chain. In the
        // strict20 trace, one root used all four actor slots for just one of
        // multiple actual placement blockers while other roots still waited.
        // Record only four already scanned dependencies for a second pass;
        // this adds no entity queries or graph nodes beyond the hard bounds.
        List<BlockedEdge> dependent = null;
        for (int i = 0; i < CARDINAL.length; i++) {
            BlockPos destination = source.offset(CARDINAL[(i + offset) % CARDINAL.length]);
            if (!isBoundedCardinalStep(base, source, destination) || destination.equals(base)) {
                if (rejected != null) { rejected[2]++; }
                continue;
            }
            if (!actor.getTraversalGoal().isBlockSafePillarVacancyStep(world, source, destination, base)) {
                if (rejected != null) { rejected[3]++; }
                continue;
            }
            Box body = actor.getBoundingBox();
            Vec3d center = axisAlignedTarget(actor.getPos(), source, destination);
            Box end = body.offset(center.x - actor.getX(), center.y - actor.getY(),
                    center.z - actor.getZ());
            // Endpoint queries catch the owner only at the destination. A
            // recursive occupied-endpoint chain could previously plan a MOVE
            // whose swept corridor hits the actual builder between endpoints,
            // which the sole MOVE issuer correctly refused on every tick.
            // Reject such impossible edges before spending more chain visits.
            // Actual execution still certifies all live entities independently.
            if (!hasSafeBuilderSweep(body, end, builderBody)) {
                if (rejected != null) { rejected[4]++; }
                continue;
            }
            // A vacant ENDPOINT is insufficient: another physical body can
            // stand between two cardinal centers without touching either end.
            // Query the exact tight swept AABB ONCE, replacing the old endpoint
            // query (not adding an entity scan). The live MOVE certificate uses
            // precisely this contracted sweep and remains the final authority.
            Box tightFrom = body.contract(0.001D);
            Box tightEnd = end.contract(0.001D);
            Box swept = tightFrom.union(tightEnd);
            if (!priorProjectedStagesClear(tightFrom, tightEnd, reverse)) {
                if (rejected != null) { rejected[5]++; }
                continue;
            }
            List<Entity> obstructing = new ArrayList<>(2);
            for (Entity other : world.getOtherEntities(actor, swept,
                    entity -> entity.isAlive() && entity.getBoundingBox().intersects(swept))) {
                if (other.getUuid().equals(builderId)) { continue; } // separately checked above
                Box projected = projectedEarlierVacancyBody(other, reverse);
                if (sweptBodyClearAfterEarlierVacancy(tightFrom, tightEnd,
                        other.getBoundingBox(), projected)) { continue; }
                // If a prior step still projects into this corridor, moving it
                // again would violate the single-physical-stage order.
                if (projected != null || !(other instanceof Crossed crew)
                        || seen.contains(crew.getUuid()) || !eligible(crew, target)) {
                    obstructing.add(other);
                    break;
                }
                obstructing.add(other);
                if (obstructing.size() > 2) { break; }
            }
            if (obstructing.isEmpty() && (reverse.size() > 0
                    || actor.getTraversalGoal().isImmediatelyClearPillarVacancyStep(world, source, destination, base))
                    && reverse.stream().noneMatch(step -> step.destination().equals(destination))) {
                // Two branches can see the same empty cell before either moves.
                // One actual vacant staging space can be reserved only once.
                reverse.add(new Step(actor.getUuid(), source, destination, end, body));
                return true;
            }
            if (rejected != null && obstructing.isEmpty()) { rejected[6]++; }
            if (!obstructing.isEmpty() && obstructing.size() <= 2
                    && seen.size() + obstructing.size() <= MAX_STEPS) {
                if (dependent == null) { dependent = new ArrayList<>(4); }
                dependent.add(new BlockedEdge(destination, end, obstructing));
            }
        }
        // Only after all independently certified direct exits failed do we
        // attempt physical occupancy chains. Each deferred edge uses its one
        // original bounded swept-entity query, not a second world scan.
        if (dependent != null) {
            for (BlockedEdge edge : dependent) {
                int prior = reverse.size();
                Set<UUID> priorSeen = new HashSet<>(seen);
                boolean canVacateAll = true;
                for (Entity occupied : edge.bodies()) {
                    if (!(occupied instanceof Crossed other) || seen.contains(other.getUuid())
                            || !eligible(other, target)
                            || projectedEarlierVacancyBody(other, reverse) != null
                            || !findVacancy(world, other, base, builderId, builderBody,
                                target, seen, reverse, visits, rejected)) {
                        canVacateAll = false;
                        break;
                    }
                }
                // Recursion just introduced previously unknown physical
                // landing boxes. Recheck the parent's sweep against ALL of
                // those planned endpoints before committing its MOVE; the
                // earlier pre-recursion check alone misses this deadlock.
                if (canVacateAll && reverse.size() < MAX_STEPS
                        && priorProjectedStagesClear(actor.getBoundingBox().contract(0.001D),
                                edge.end().contract(0.001D), reverse)
                        && reverse.stream().noneMatch(step -> step.destination().equals(edge.destination()))) {
                    reverse.add(new Step(actor.getUuid(), source, edge.destination(), edge.end(),
                            actor.getBoundingBox()));
                    return true;
                }
                while (reverse.size() > prior) { reverse.remove(reverse.size() - 1); }
                seen.clear();
                seen.addAll(priorSeen);
            }
        }
        seen.remove(actor.getUuid());
        return false;
    }

    /** The already scheduled outer mover is only absent after actually moving
     * to its cardinal endpoint. Forecast that full body for planning, then
     * independently require real completed physical vacancy at execution. */
    private static Box projectedEarlierVacancyBody(Entity actor, List<Step> reverse) {
        for (Step step : reverse) {
            if (!step.actor().equals(actor.getUuid())) { continue; }
            return step.projectedBody();
        }
        return null;
    }

    /** A prior mover presently outside the sweep could still be scheduled to
     * step INTO it. Such a chain would deadlock after the preceding stage.
     * All future bodies are already known; at most four immutable box tests,
     * no additional entity lookup or world query. */
    static boolean priorProjectedStagesClear(Box from, Box to, List<Step> prior) {
        if (from == null || to == null || prior == null) { return false; }
        for (Step stage : prior) {
            if (!scheduledBodyPermitsSweep(from, to, stage.projectedBody())) {
                return false;
            }
        }
        return true;
    }

    /** Match the live MOVE rule even after a predecessor physically vacates:
     * its destination can only stay touching a later mover if that mover's
     * body already overlaps it and moves strictly away, never through it. */
    private static boolean scheduledBodyPermitsSweep(Box from, Box to, Box earlierFuture) {
        if (from == null || to == null || earlierFuture == null) { return false; }
        return !from.union(to).intersects(earlierFuture)
                || CrossedTraversalGoal.isSeparatingPreexistingBodyOverlap(from, to, earlierFuture);
    }

    /** Pure collision predicate matching the Goal's swept contact semantics.
     * Unplanned bodies can remain only when an existing overlap is strictly
     * separating. A scheduled preceding mover must instead end fully clear
     * of this candidate's complete swept corridor. */
    static boolean sweptBodyClearAfterEarlierVacancy(Box tightFrom, Box tightEnd,
            Box other, Box scheduledFuture) {
        if (tightFrom == null || tightEnd == null || other == null) { return false; }
        Box swept = tightFrom.union(tightEnd);
        if (scheduledFuture != null) {
            return scheduledBodyPermitsSweep(tightFrom, tightEnd, scheduledFuture);
        }
        return !swept.intersects(other)
                || CrossedTraversalGoal.isSeparatingPreexistingBodyOverlap(
                        tightFrom, tightEnd, other);
    }

    /**
     * Planning-only early veto for the real, immobile claimed pillar builder.
     * Match the MOVE issuer's contracted swept AABB and its strict separation
     * exception. No world scan, new movement authority or collision bypass.
     */
    static boolean hasSafeBuilderSweep(Box from, Box to, Box builderBody) {
        if (from == null || to == null || builderBody == null) { return false; }
        Box tightFrom = from.contract(0.001D);
        Box tightTo = to.contract(0.001D);
        return !tightFrom.union(tightTo).intersects(builderBody)
                || CrossedTraversalGoal.isSeparatingPreexistingBodyOverlap(
                        tightFrom, tightTo, builderBody);
    }

    /** A grounded, two-block-tall Named standing one level below the next
     * pillar's placement cube can physically obstruct it with their torso.
     * The only permitted response is a SAME-level cardinal step from their
     * actual feet; do not turn this into a climb, drop, or fake clearance. */
    static boolean isGroundedPillarVacancyLevel(BlockPos base, BlockPos actorFeet) {
        return base != null && actorFeet != null
                && ((long) base.getY() - actorFeet.getY() == 0L
                        || (long) base.getY() - actorFeet.getY() == 1L);
    }

    /** Pure bound used before any chunk read, entity query or clearance permit. */
    static boolean isBoundedCardinalStep(BlockPos base, BlockPos source, BlockPos destination) {
        if (base == null || source == null || destination == null
                || !isGroundedPillarVacancyLevel(base, source)
                || destination.getY() != source.getY()) { return false; }
        int sourceRadius = Math.abs(source.getX() - base.getX()) + Math.abs(source.getZ() - base.getZ());
        int endRadius = Math.abs(destination.getX() - base.getX()) + Math.abs(destination.getZ() - base.getZ());
        return sourceRadius <= MAX_STEPS && endRadius <= MAX_STEPS
                && Math.abs(source.getX() - destination.getX())
                    + Math.abs(source.getZ() - destination.getZ()) == 1;
    }

    /** On a genuine renewed placement obstruction, only unfinished live
     * physical stages may keep the existing same-owner search slot. */
    static boolean hasUnfinishedLeasedMovement(boolean live, int stage, int totalSteps) {
        return live && totalSteps > 0 && stage < totalSteps;
    }

    static boolean hasAvailableVacancyCapacity(int scheduledSteps, int consumedVisits) {
        return scheduledSteps >= 0 && consumedVisits >= 0
                && scheduledSteps < MAX_STEPS && consumedVisits < MAX_SEARCH_VISITS;
    }

    /** Two local vacancy regions can never share a physical body or cardinal
     * swept corridor when their real placement cells are farther apart than
     * both bounded four-step search radii, plus a two-cell collision margin.
     * Use long arithmetic at world borders and fail closed on different Y. */
    static boolean spatiallyIndependentPillarClaims(BlockPos a, BlockPos b) {
        if (a == null || b == null || a.getY() != b.getY()) { return false; }
        long separation = Math.abs((long) a.getX() - b.getX())
                + Math.abs((long) a.getZ() - b.getZ());
        return separation > 2L * MAX_STEPS + 2L;
    }

    static boolean hasAggregateVacancyCapacity(int alreadyCoordinated, int newlyCoordinated) {
        // Include each actual builder plus its at-most-four physical movers;
        // an owner who also appears in another plan may be counted twice, which
        // is conservative and cannot silently exceed the global twelve cap.
        return alreadyCoordinated >= 0 && newlyCoordinated >= 2
                && newlyCoordinated <= MAX_STEPS + 1
                && alreadyCoordinated <= MAX_TOTAL_COORDINATED_ACTORS - newlyCoordinated;
    }

    /** Plan-time O(4^2) dependency certificate, no world scan or extra actor.
     * Two real cardinal moves are concurrent ONLY if their complete contracted
     * swept bodies are disjoint. Crossing corridors still drain sequentially;
     * all moves independently face the unchanged live MOVE-time certificate. */
    static int physicalPredecessorMask(List<Step> steps, int index) {
        if (steps == null || index < 0 || index >= steps.size()
                || steps.size() > MAX_STEPS) { return -1; }
        Step current = steps.get(index);
        if (current.sourceBody() == null || current.projectedBody() == null) { return -1; }
        Box corridor = current.sourceBody().contract(0.001D)
                .union(current.projectedBody().contract(0.001D));
        int dependencies = 0;
        for (int j = 0; j < index; j++) {
            Step earlier = steps.get(j);
            if (earlier.sourceBody() == null || earlier.projectedBody() == null
                    || corridor.intersects(earlier.sourceBody().contract(0.001D)
                            .union(earlier.projectedBody().contract(0.001D)))) {
                dependencies |= 1 << j;
            }
        }
        return dependencies;
    }

    static boolean physicalPredecessorsCompleted(int requiredEarlierMask, int completedMask) {
        return requiredEarlierMask >= 0 && completedMask >= 0
                && (requiredEarlierMask & completedMask) == requiredEarlierMask;
    }

    /** The caller just ran (and failed) the unchanged MOVE-time physics
     * certificate. Retire only a continuous same-stage denial; do not extend
     * its lease, issue movement, or retry an unrelated actor's instruction. */
    static synchronized void notePhysicalMoveDenied(Crossed actor, long now) {
        if (!(actor.getWorld() instanceof ServerWorld world)) { return; }
        State state = STATES.get(world.getServer());
        if (state == null) { return; }
        Plan plan = state.byActor.get(actor.getUuid());
        if (plan == null || !valid(world, plan, now) || plan.stage >= plan.steps.size()) { return; }
        int stageIndex = -1;
        for (int i = 0; i < plan.steps.size(); i++) {
            if (plan.steps.get(i).actor().equals(actor.getUuid())) { stageIndex = i; break; }
        }
        if (stageIndex < 0 || (plan.completedMask & (1 << stageIndex)) != 0
                || !physicalPredecessorsCompleted(
                        plan.requiredEarlierMask[stageIndex], plan.completedMask)) { return; }
        if (isNewDeniedStage(stageIndex, plan.lastDeniedAt[stageIndex], stageIndex, now)) {
            plan.firstDeniedAt[stageIndex] = now;
        }
        plan.lastDeniedAt[stageIndex] = now;
        if (shouldRetirePhysicalDenial(plan.firstDeniedAt[stageIndex], now)) {
            if (actor.getCommandTags().contains("crossed_nomad.p43_vacancy_trace")) {
                CrossedNomad.LOGGER.info(
                        "[P43VacancyInvalid] tick={} owner={} actor={} base={} stage={}/{} reason=continuous-live-move-denial firstDenied={} expiry={}",
                        now, plan.owner, actor.getUuid(), plan.base, stageIndex, plan.steps.size(),
                        plan.firstDeniedAt[stageIndex], plan.expiry);
            }
            remove(state, plan);
        }
    }

    static boolean isNewDeniedStage(int oldStage, long lastDeniedAt, int stage, long now) {
        return oldStage != stage || lastDeniedAt == Long.MIN_VALUE
                || now <= lastDeniedAt || now - lastDeniedAt != 1L;
    }

    static boolean shouldRetirePhysicalDenial(long firstDeniedAt, long now) {
        return firstDeniedAt != Long.MIN_VALUE && now >= firstDeniedAt
                && now - firstDeniedAt >= BLOCKED_MOVE_REPLAN_TICKS;
    }

    /** A displaced actor must not inherit a one-cell instruction from an
     * unrelated current block, even if the original planned edge is valid. */
    static boolean isOnLivePlannedStep(BlockPos actual, BlockPos base, BlockPos source, BlockPos destination) {
        return actual != null && isBoundedCardinalStep(base, source, destination)
                && (actual.equals(source) || actual.equals(destination));
    }

    /** A cardinal vacancy has one intentional travel axis. Never add a
     * diagonal centering component toward a second real body in a crowd. */
    static Vec3d axisAlignedTarget(Vec3d position, BlockPos source, BlockPos destination) {
        return source.getX() != destination.getX()
                ? new Vec3d(destination.getX() + 0.5D, position.y, position.z)
                : new Vec3d(position.x, position.y, destination.getZ() + 0.5D);
    }

    /** The original live body, not approximate block-center arrival, is the
     * vacancy witness. Actual MOVE retains independent swept collision checks. */
    static boolean physicallyVacatedStep(Box body, BlockPos actorBlock, boolean onGround,
            BlockPos source, BlockPos destination, BlockPos base) {
        return body != null && actorBlock != null && onGround
                && actorBlock.equals(destination)
                && !body.intersects(new Box(source))
                && !body.intersects(new Box(base).expand(0.02D));
    }

    private static boolean eligible(Crossed actor, UUID target) {
        return actor != null && actor.isAlive() && !actor.isRemoved()
                && actor.getTarget() != null && target.equals(actor.getTarget().getUuid())
                && actor.isValidLiveTarget(actor.getTarget())
                && actor.getTraversalGoal().eligibleForPhysicalPillarVacancy();
    }

    private static boolean valid(ServerWorld world, Plan plan, long now) {
        if (now >= plan.expiry || plan.steps.isEmpty()) { return false; }
        if (!(world.getEntity(plan.owner) instanceof Crossed owner) || !owner.isAlive()
                || owner.getTarget() == null || !plan.target.equals(owner.getTarget().getUuid())) {
            return false;
        }
        CrossedTerrainCoordinator.PillarClearance actual =
                CrossedTerrainCoordinator.liveExactPillarClaim(owner, plan.base);
        return actual != null && actual.sequence() == plan.claimSequence;
    }

    /** Prune expired plans and failed-search cooldowns at most once per 20 ticks. */
    private static void cleanup(State state, ServerWorld world, long now) {
        if (state.lastCleanupAt != Long.MIN_VALUE && now - state.lastCleanupAt < 20L
                && now >= state.lastCleanupAt) { return; }
        state.lastCleanupAt = now;
        for (Plan plan : List.copyOf(state.byOwner.values())) {
            if (!valid(world, plan, now)) { remove(state, plan); }
        }
        state.nextSearchByOwner.entrySet().removeIf(e -> e.getValue() + 20L <= now);
    }

    private static void remove(State state, Plan plan) {
        state.byOwner.remove(plan.owner, plan);
        for (Step step : plan.steps) { state.byActor.remove(step.actor(), plan); }
    }

    /** O(1) per actor. No new scans or allocations when no vacancy lease exists. */
    static synchronized Instruction instruction(Crossed actor, long now) {
        if (!(actor.getWorld() instanceof ServerWorld world)) { return null; }
        State state = STATES.get(world.getServer());
        if (state == null) { return null; }
        cleanup(state, world, now);
        Plan plan = state.byActor.get(actor.getUuid());
        if (plan == null) { return null; }
        boolean planValid = valid(world, plan, now);
        boolean actorEligible = eligible(actor, plan.target);
        boolean trace = actor.getCommandTags().contains("crossed_nomad.p43_vacancy_trace");
        if (!planValid || !actorEligible) {
            if (trace) CrossedNomad.LOGGER.info(
                    "[P43VacancyInvalid] tick={} owner={} actor={} base={} stage={}/{} valid={} eligible={} expiry={} pos={} body={}",
                    now, plan.owner, actor.getUuid(), plan.base, plan.stage, plan.steps.size(),
                    planValid, actorEligible, plan.expiry, actor.getPos(), actor.getBoundingBox());
            if (trace && !planValid && now < plan.expiry
                    && world.getEntity(plan.owner) instanceof Crossed owner) {
                CrossedNomad.LOGGER.info("[P43VacancyClaimLost] tick={} owner={} base={} detail={}",
                        now, plan.owner, plan.base,
                        CrossedTerrainCoordinator.debugExactPillarClaimLoss(owner, plan.base));
            }
            remove(state, plan);
            return null;
        }
        for (int i = 0; i < plan.steps.size(); i++) {
            Step step = plan.steps.get(i);
            if (!step.actor().equals(actor.getUuid())) { continue; }
            if (!physicalPredecessorsCompleted(plan.requiredEarlierMask[i], plan.completedMask)) {
                // The predecessor must not drift back into an outer mover's
                // staging cell while the real vacancy chain is being drained.
                return new Instruction(plan.base, step.source(), actor.getBlockPos(), false);
            }
            if ((plan.completedMask & (1 << i)) != 0) {
                return new Instruction(plan.base, step.source(), step.destination(), false);
            }
            Vec3d center = axisAlignedTarget(actor.getPos(), step.source(), step.destination());
            if (physicallyVacatedStep(actor.getBoundingBox(), actor.getBlockPos(), actor.isOnGround(),
                    step.source(), step.destination(), plan.base)) {
                plan.completedMask |= 1 << i;
                plan.stage++;
                if (trace) {
                    CrossedNomad.LOGGER.info("[P43VacancyProgress] tick={} owner={} actor={} finished={}/{} destination={}",
                            now, plan.owner, actor.getUuid(), plan.stage, plan.steps.size(), step.destination());
                }
                return new Instruction(plan.base, step.source(), step.destination(), false);
            }
            if (trace && now % 10L == 0L) {
                CrossedNomad.LOGGER.info(
                        "[P43VacancyWait] tick={} owner={} actor={} stage={}/{} expiry={} source={} destination={} actualBlock={} actualPos={} bodyOverSource={} bodyOverClaim={} destinationDistanceSquared={} grounded={}",
                        now, plan.owner, actor.getUuid(), plan.stage + 1, plan.steps.size(), plan.expiry,
                        step.source(), step.destination(), actor.getBlockPos(), actor.getPos(),
                        actor.getBoundingBox().intersects(new Box(step.source())),
                        actor.getBoundingBox().intersects(new Box(plan.base).expand(0.02D)),
                        actor.getPos().squaredDistanceTo(center), actor.isOnGround());
            }
            return new Instruction(plan.base, step.source(), step.destination(), true);
        }
        remove(state, plan);
        return null;
    }

    static synchronized void invalidate(Crossed actor) {
        if (!(actor.getWorld() instanceof ServerWorld world)) { return; }
        State state = STATES.get(world.getServer());
        if (state == null) { return; }
        state.noSafeByOwner.remove(actor.getUuid());
        state.nextSearchByOwner.remove(actor.getUuid());
        Plan plan = state.byActor.get(actor.getUuid());
        if (plan != null) { remove(state, plan); }
    }
}
