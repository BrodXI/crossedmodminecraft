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
    private static final int RETRY_TICKS = 10;
    private static final int MAX_NEW_SEARCHES_PER_TICK = 2;
    // A stage must make real physical progress before its inactivity lease is
    // renewed. A hard four-stage cap prevents an indefinitely held claim; the
    // builder receives a six-tick margin after each no-progress lease. The
    // unrelated generic 45-tick wait is unchanged.
    static final long LEASE_TICKS = 84L;
    static final long PILLAR_OBSTRUCTION_WAIT_TICKS = LEASE_TICKS + 6L;
    static final long MAX_TOTAL_LEASE_TICKS = LEASE_TICKS * MAX_STEPS;
    private static final Direction[] CARDINAL = {
            Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST };
    private static final Map<MinecraftServer, State> STATES = new WeakHashMap<>();

    record Instruction(BlockPos base, BlockPos destination, boolean moving) {}
    private record Step(UUID actor, BlockPos source, BlockPos destination) {}

    private static final class Plan {
        final UUID owner;
        final UUID target;
        final BlockPos base;
        final long claimSequence;
        long expiry;
        final long maximumExpiry;
        final List<Step> steps; // Reverse vacancy order: first outermost, last base occupant.
        int stage;

        Plan(UUID owner, UUID target, BlockPos base, long claimSequence, long now, List<Step> steps) {
            this.owner = owner;
            this.target = target;
            this.base = base.toImmutable();
            this.claimSequence = claimSequence;
            this.expiry = now + LEASE_TICKS;
            this.maximumExpiry = now + MAX_TOTAL_LEASE_TICKS;
            this.steps = List.copyOf(steps);
        }
    }

    private static final class State {
        final Map<UUID, Plan> byOwner = new HashMap<>();
        final Map<UUID, Plan> byActor = new HashMap<>();
        final Map<UUID, Long> nextSearchByOwner = new HashMap<>();
        long tick = Long.MIN_VALUE;
        long lastCleanupAt = Long.MIN_VALUE;
        int searches;
    }

    private CrossedPillarVacancyChain() {}

    /** Called only after the executor's real same-block placement-occupancy veto. */
    static synchronized void onPhysicalPillarObstruction(Crossed owner, BlockPos base, long now) {
        if (!(owner.getWorld() instanceof ServerWorld world) || owner.getTarget() == null
                || !owner.isValidLiveTarget(owner.getTarget())) { return; }
        CrossedTerrainCoordinator.PillarClearance claim =
                CrossedTerrainCoordinator.liveExactPillarClaim(owner, base);
        boolean trace = owner.getCommandTags().contains("crossed_nomad.p43_vacancy_trace");
        if (claim == null) {
            if (trace && now % 40L == 0L) CrossedNomad.LOGGER.info(
                    "[P43VacancyPlan] tick={} owner={} base={} status=no-exact-claim", now, owner.getUuid(), base);
            return;
        }
        State state = STATES.computeIfAbsent(world.getServer(), ignored -> new State());
        cleanup(state, world, now);
        Plan existing = state.byOwner.get(owner.getUuid());
        if (existing != null) {
            if (valid(world, existing, now)) { return; }
            remove(state, existing);
        }
        if (now < state.nextSearchByOwner.getOrDefault(owner.getUuid(), Long.MIN_VALUE)) { return; }
        // One already verified shared moving target has one real vacancy
        // operation at a time. Avoid self-defeating simultaneous clearances
        // on adjacent pillars by unrelated pursuing Named.
        for (Plan active : state.byOwner.values()) {
            if (active.target.equals(owner.getTarget().getUuid()) && valid(world, active, now)) { return; }
        }
        if (state.tick != now) { state.tick = now; state.searches = 0; }
        if (state.searches++ >= MAX_NEW_SEARCHES_PER_TICK) { return; }
        state.nextSearchByOwner.put(owner.getUuid(), now + RETRY_TICKS);

        // The actual placement cube is the sole root of a chain. There is no
        // broad proximity/yield order; other pursuit actors are never enlisted.
        Box placement = new Box(base);
        List<Entity> blocking = world.getOtherEntities(owner, placement,
                entity -> entity.isAlive() && entity.getBoundingBox().intersects(placement));
        for (Entity entity : blocking) {
            if (!(entity instanceof Crossed first) || !eligible(first, owner.getTarget().getUuid())) { continue; }
            List<Step> reverse = new ArrayList<>(MAX_STEPS);
            int[] visited = {0};
            if (!findVacancy(world, first, base, owner.getTarget().getUuid(),
                    new HashSet<>(), reverse, visited)) { continue; }
            // One actor may not be assigned to two concurrent claimed actions.
            if (reverse.stream().anyMatch(step -> state.byActor.containsKey(step.actor()))) { continue; }
            Plan plan = new Plan(owner.getUuid(), owner.getTarget().getUuid(), base,
                    claim.sequence(), now, reverse);
            state.byOwner.put(plan.owner, plan);
            for (Step step : reverse) { state.byActor.put(step.actor(), plan); }
            if (trace) CrossedNomad.LOGGER.info(
                    "[P43VacancyPlan] tick={} owner={} base={} status=assigned blockers={} steps={}",
                    now, owner.getUuid(), base, blocking.size(), reverse);
            return;
        }
        if (trace && now % 20L == 0L) CrossedNomad.LOGGER.info(
                "[P43VacancyPlan] tick={} owner={} base={} status=no-safe-chain blockers={}",
                now, owner.getUuid(), base, blocking.size());
    }

    /**
     * Search only a short, existing physical body chain, not the terrain planner.
     * At most 28 small local certificates per obstruction retry; this never
     * consumes, bypasses or changes the 4/32 planner/probe budgets.
     */
    private static boolean findVacancy(ServerWorld world, Crossed actor, BlockPos base, UUID target,
            Set<UUID> seen, List<Step> reverse, int[] visits) {
        if (seen.size() >= MAX_STEPS || visits[0]++ >= MAX_SEARCH_VISITS
                || !seen.add(actor.getUuid()) || !eligible(actor, target)
                || actor.getBlockPos().getY() != base.getY()) { return false; }
        BlockPos source = actor.getBlockPos();
        int offset = Math.floorMod(actor.getUuid().hashCode(), CARDINAL.length);
        for (int i = 0; i < CARDINAL.length; i++) {
            BlockPos destination = source.offset(CARDINAL[(i + offset) % CARDINAL.length]);
            if (!isBoundedCardinalStep(base, source, destination)
                    || destination.equals(base)
                    || !actor.getTraversalGoal().isBlockSafePillarVacancyStep(world, destination, base)) {
                continue;
            }
            Box body = actor.getBoundingBox();
            Vec3d center = Vec3d.ofBottomCenter(destination);
            Box end = body.offset(center.x - actor.getX(), center.y - actor.getY(),
                    center.z - actor.getZ());
            List<Entity> atEnd = world.getOtherEntities(actor, end,
                    entity -> entity.isAlive() && entity.getBoundingBox().intersects(end));
            if (atEnd.isEmpty() && (reverse.size() > 0
                    || actor.getTraversalGoal().isImmediatelyClearPillarVacancyStep(world, destination, base))
                    && reverse.stream().noneMatch(step -> step.destination().equals(destination))) {
                // Two branches can see the same empty cell before either moves.
                // One actual vacant staging space can be reserved only once.
                reverse.add(new Step(actor.getUuid(), source, destination));
                return true;
            }
            // Recurse through exactly one physically present, independently
            // eligible body. Multiple bodies or an unrelated entity are hard
            // obstacles, not permission to shove, snap, or ignore collision.
            if (!atEnd.isEmpty() && atEnd.size() <= 2
                    && seen.size() + atEnd.size() <= MAX_STEPS) {
                // A packed endpoint can contain *two* physical crew. Drain
                // both independently before this actor is assigned to enter.
                // Never treat an occupied cell as an immediately free MOVE.
                int prior = reverse.size();
                Set<UUID> priorSeen = new HashSet<>(seen);
                boolean canVacateAll = true;
                for (Entity occupied : atEnd) {
                    if (!(occupied instanceof Crossed other) || seen.contains(other.getUuid())
                            || !eligible(other, target)
                            || !findVacancy(world, other, base, target, seen, reverse, visits)) {
                        canVacateAll = false;
                        break;
                    }
                }
                if (canVacateAll && reverse.size() < MAX_STEPS
                        && reverse.stream().noneMatch(step -> step.destination().equals(destination))) {
                    reverse.add(new Step(actor.getUuid(), source, destination));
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

    /** Pure bound used before any chunk read, entity query or clearance permit. */
    static boolean isBoundedCardinalStep(BlockPos base, BlockPos source, BlockPos destination) {
        if (base == null || source == null || destination == null
                || source.getY() != base.getY() || destination.getY() != source.getY()) { return false; }
        int sourceRadius = Math.abs(source.getX() - base.getX()) + Math.abs(source.getZ() - base.getZ());
        int endRadius = Math.abs(destination.getX() - base.getX()) + Math.abs(destination.getZ() - base.getZ());
        return sourceRadius <= MAX_STEPS && endRadius <= MAX_STEPS
                && Math.abs(source.getX() - destination.getX())
                    + Math.abs(source.getZ() - destination.getZ()) == 1;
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
        if (!owner.getTraversalGoal().hasActivePillarObstructionFor(plan.base, now)) { return false; }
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
            if (trace) {
                var path = actor.getNavigation().getCurrentPath();
                String pathState = path == null ? "none" : "finished=" + path.isFinished()
                        + ",reaches=" + path.reachesTarget() + ",node="
                        + path.getCurrentNodeIndex() + "/" + path.getLength();
                CrossedNomad.LOGGER.info(
                        "[P43VacancyInvalid] tick={} owner={} actor={} base={} stage={}/{} valid={} eligible={} path={} state={}",
                        now, plan.owner, actor.getUuid(), plan.base, plan.stage, plan.steps.size(),
                        planValid, actorEligible, pathState, actor.getTraversalGoal().getDebugStateKey());
            }
            remove(state, plan);
            return null;
        }
        for (int i = 0; i < plan.steps.size(); i++) {
            Step step = plan.steps.get(i);
            if (!step.actor().equals(actor.getUuid())) { continue; }
            if (i > plan.stage) {
                // The predecessor must not drift back into an outer mover's
                // staging cell while the real vacancy chain is being drained.
                return new Instruction(plan.base, actor.getBlockPos(), false);
            }
            if (i < plan.stage) {
                return new Instruction(plan.base, step.destination(), false);
            }
            if (hasPhysicallyVacatedStep(actor.getBoundingBox(), actor.getPos(),
                    actor.isOnGround(), step.source(), step.destination(), plan.base)) {
                plan.stage++;
                plan.expiry = nextExpiryAfterProgress(now, plan.maximumExpiry);
                Entity ownerEntity = world.getEntity(plan.owner);
                if (ownerEntity instanceof Crossed owner) {
                    owner.getTraversalGoal().refreshPillarObstructionWaitForPhysicalProgress(now);
                }
                if (trace) {
                    CrossedNomad.LOGGER.info(
                            "[P43VacancyProgress] tick={} owner={} actor={} finished={}/{} expiry={} maximumExpiry={} source={} destination={} base={} pos={} body={} grounded={} destinationDistanceSquared={}",
                            now, plan.owner, actor.getUuid(), plan.stage, plan.steps.size(), plan.expiry,
                            plan.maximumExpiry, step.source(), step.destination(), plan.base, actor.getPos(),
                            actor.getBoundingBox(), actor.isOnGround(),
                            actor.getPos().squaredDistanceTo(Vec3d.ofBottomCenter(step.destination())));
                }
                if (plan.stage >= plan.steps.size()) { remove(state, plan); }
                return new Instruction(plan.base, step.destination(), false);
            }
            if (trace && now % 10L == 0L) {
                Box body = actor.getBoundingBox();
                CrossedNomad.LOGGER.info(
                        "[P43VacancyWait] tick={} owner={} actor={} stage={}/{} source={} destination={} base={} pos={} body={} grounded={} sourceOverlap={} baseOverlap={} destinationDistanceSquared={}",
                        now, plan.owner, actor.getUuid(), plan.stage + 1, plan.steps.size(), step.source(),
                        step.destination(), plan.base, actor.getPos(), body, actor.isOnGround(),
                        body.intersects(new Box(step.source())),
                        body.intersects(new Box(plan.base).expand(0.02D)),
                        actor.getPos().squaredDistanceTo(Vec3d.ofBottomCenter(step.destination())));
            }
            return new Instruction(plan.base, step.destination(), true);
        }
        remove(state, plan);
        return null;
    }

    /**
     * A vacancy is proven only when the full real body has cleared both the
     * original source cube and the claimed placement cube, not by an
     * arbitrarily exact target-center tolerance.
     * In a crowd vanilla pushes may stop the mover short of the 0.3-block
     * center threshold, yet leave its entire real body outside both protected
     * cells. Never allow airborne, faraway, source-overlapping, or claim-
     * overlapping moves to advance.
     * The next actor still requires an independent live swept-body and
     * endpoint-occupancy certificate on the very tick it receives MOVE.
     */
    static boolean hasPhysicallyVacatedStep(Box body, Vec3d location, boolean onGround,
            BlockPos source, BlockPos destination, BlockPos base) {
        return body != null && location != null && source != null && destination != null
                && base != null && onGround && !body.intersects(new Box(source))
                && !body.intersects(new Box(base).expand(0.02D))
                && location.squaredDistanceTo(Vec3d.ofBottomCenter(destination)) <= 0.81D;
    }

    static long nextExpiryAfterProgress(long now, long maximumExpiry) {
        return Math.min(maximumExpiry, now + LEASE_TICKS);
    }

    static synchronized void invalidate(Crossed actor) {
        if (!(actor.getWorld() instanceof ServerWorld world)) { return; }
        State state = STATES.get(world.getServer());
        if (state == null) { return; }
        Plan plan = state.byActor.get(actor.getUuid());
        if (plan != null) { remove(state, plan); }
    }
}
