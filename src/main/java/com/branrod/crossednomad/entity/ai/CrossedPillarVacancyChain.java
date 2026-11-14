package com.branrod.crossednomad.entity.ai;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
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
import net.minecraft.registry.RegistryKey;
import net.minecraft.world.World;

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
    private static final int MAX_SIMULTANEOUS_CLAIMS = 8;
    private static final long LEASE_TICKS = 42L;
    private static final Direction[] CARDINAL = {
            Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST };
    private static final Map<MinecraftServer, State> STATES = new WeakHashMap<>();

    record Instruction(BlockPos base, BlockPos destination, boolean moving) {}
    private record Step(UUID actor, BlockPos source, BlockPos destination) {}

    private static final class Plan {
        final UUID owner;
        final UUID target;
        final RegistryKey<World> dimension;
        final BlockPos base;
        final long claimSequence;
        final long expiry;
        final List<Step> steps; // Reverse vacancy order: first outermost, last base occupant.
        int stage;

        Plan(UUID owner, UUID target, RegistryKey<World> dimension,
                BlockPos base, long claimSequence, long expiry, List<Step> steps) {
            this.owner = owner;
            this.target = target;
            this.dimension = dimension;
            this.base = base.toImmutable();
            this.claimSequence = claimSequence;
            this.expiry = expiry;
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
        // Dimensions share one hardware budget. Use the server's monotonic
        // overworld tick for our independent search/cleanup limits; the
        // owner's exact lease still expires against its own world time.
        long sharedTick = world.getServer().getOverworld().getTime();
        if (state.tick != Long.MIN_VALUE && sharedTick < state.tick) {
            state.byOwner.clear();
            state.byActor.clear();
            state.nextSearchByOwner.clear();
            state.tick = Long.MIN_VALUE;
            state.lastCleanupAt = Long.MIN_VALUE;
        }
        cleanup(state, world, sharedTick);
        Plan existing = state.byOwner.get(owner.getUuid());
        if (existing != null) {
            if (valid(world, existing, now)) { return; }
            remove(state, existing);
        }
        if (sharedTick < state.nextSearchByOwner.getOrDefault(owner.getUuid(), Long.MIN_VALUE)) { return; }
        // Serialize only truly competing body corridors. Same-target crew
        // building on independent distant wall faces should not wait through
        // another pillar's 42-tick lease; disjoint work can progress in
        // parallel without extra global planning/probe admissions.
        if (state.byOwner.size() >= MAX_SIMULTANEOUS_CLAIMS) { return; }
        if (state.tick != sharedTick) { state.tick = sharedTick; state.searches = 0; }
        if (state.searches++ >= MAX_NEW_SEARCHES_PER_TICK) { return; }
        state.nextSearchByOwner.put(owner.getUuid(), sharedTick + RETRY_TICKS);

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
            Plan plan = new Plan(owner.getUuid(), owner.getTarget().getUuid(), world.getRegistryKey(),
                    base, claim.sequence(), now + LEASE_TICKS, reverse);
            // Even separate claimed bases may lead to the same future empty
            // staging cell. Compare the actual short reserved source and
            // destination footprints (including pillar cubes), not merely
            // target identity. Every physically overlapping claimed corridor
            // remains serialized regardless of crew/target group.
            boolean conflict = false;
            for (Plan active : state.byOwner.values()) {
                if (valid(world, active, now) && reservedCorridorsOverlap(active, plan)) {
                    conflict = true;
                    break;
                }
            }
            if (conflict) { continue; }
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

    /**
     * Pure overlap predicate for two potentially used real body work cells.
     * A one-block margin prevents a 0.6-wide mover from entering an adjacent
     * reserved landing while another original entity moves. No fake corridor
     * assignment or proximity-only command is produced here.
     */
    static boolean reservedBodyCellsOverlap(BlockPos first, BlockPos second) {
        return first != null && second != null
                && Math.abs(first.getX() - second.getX()) <= 1
                && Math.abs(first.getZ() - second.getZ()) <= 1
                && Math.abs(first.getY() - second.getY()) <= 1;
    }

    private static boolean reservedCorridorsOverlap(Plan first, Plan second) {
        // Identical block coordinates in independent dimensions never share
        // physical occupancy or movement reservations.
        if (!first.dimension.equals(second.dimension)) { return false; }
        if (reservedBodyCellsOverlap(first.base, second.base)) { return true; }
        for (Step a : first.steps) {
            if (reservedBodyCellsOverlap(a.source(), second.base)
                    || reservedBodyCellsOverlap(a.destination(), second.base)) { return true; }
            for (Step b : second.steps) {
                if (reservedBodyCellsOverlap(a.source(), b.source())
                        || reservedBodyCellsOverlap(a.source(), b.destination())
                        || reservedBodyCellsOverlap(a.destination(), b.source())
                        || reservedBodyCellsOverlap(a.destination(), b.destination())) { return true; }
            }
        }
        for (Step b : second.steps) {
            if (reservedBodyCellsOverlap(b.source(), first.base)
                    || reservedBodyCellsOverlap(b.destination(), first.base)) { return true; }
        }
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

    private static boolean valid(ServerWorld invokingWorld, Plan plan, long now) {
        if (plan.steps.isEmpty()) { return false; }
        ServerWorld world = invokingWorld.getServer().getWorld(plan.dimension);
        // Use the claiming dimension's time rather than another caller's
        // clock when revalidating an exact, short-lived physical work lease.
        if (world == null || world.getTime() >= plan.expiry
                || !(world.getEntity(plan.owner) instanceof Crossed owner) || !owner.isAlive()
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
        // Avoid allocating a snapshot every 20 ticks under large original
        // Named crowds. Iterator removal keeps both indexed maps consistent.
        for (Iterator<Map.Entry<UUID, Plan>> it = state.byOwner.entrySet().iterator(); it.hasNext();) {
            Plan plan = it.next().getValue();
            if (!valid(world, plan, now)) {
                it.remove();
                for (Step step : plan.steps) { state.byActor.remove(step.actor(), plan); }
            }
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
        cleanup(state, world, world.getServer().getOverworld().getTime());
        Plan plan = state.byActor.get(actor.getUuid());
        if (plan == null) { return null; }
        if (!valid(world, plan, now) || !plan.dimension.equals(world.getRegistryKey())
                || !eligible(actor, plan.target)) {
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
                    actor.isOnGround(), step.source(), step.destination())) {
                plan.stage++;
                if (actor.getCommandTags().contains("crossed_nomad.p43_vacancy_trace")) {
                    CrossedNomad.LOGGER.info("[P43VacancyProgress] tick={} owner={} actor={} finished={}/{} destination={}",
                            now, plan.owner, actor.getUuid(), plan.stage, plan.steps.size(), step.destination());
                }
                return new Instruction(plan.base, step.destination(), false);
            }
            return new Instruction(plan.base, step.destination(), true);
        }
        remove(state, plan);
        return null;
    }

    /**
     * A vacancy is proven by the original source cube becoming *physically*
     * entity-free, not by an arbitrarily exact target-center tolerance.
     * In a crowd vanilla pushes may stop the mover short of the 0.3-block
     * center threshold, yet leave its entire real body outside the source.
     * Never allow airborne, faraway, or source-overlapping moves to advance.
     * The next actor still requires an independent live swept-body and
     * endpoint-occupancy certificate on the very tick it receives MOVE.
     */
    static boolean hasPhysicallyVacatedStep(Box body, Vec3d location, boolean onGround,
            BlockPos source, BlockPos destination) {
        return body != null && location != null && source != null && destination != null
                && onGround && !body.intersects(new Box(source))
                && location.squaredDistanceTo(Vec3d.ofBottomCenter(destination)) <= 0.81D;
    }

    static synchronized void invalidate(Crossed actor) {
        if (!(actor.getWorld() instanceof ServerWorld world)) { return; }
        State state = STATES.get(world.getServer());
        if (state == null) { return; }
        Plan plan = state.byActor.get(actor.getUuid());
        if (plan != null) { remove(state, plan); }
    }
}
