package com.branrod.crossednomad.entity.ai;

import java.util.List;
import java.util.UUID;
import net.minecraft.block.BlockState;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.registry.RegistryKey;
import net.minecraft.world.World;

/** A spent, same-level owned partial is evidence, never permission to mutate. */
final class CrossedSameLevelTerminalWatch {
    private static final int MIN_OBSERVATIONS = 4;
    private static final long MIN_SPAN = 24L, MAX_GAP = 40L, MAX_AGE = 160L;
    private static final double NEAR_SQUARED = 9.0D, START_SQUARED = 2.25D;
    private UUID target;
    private RegistryKey<World> dimension;
    private long terrainRevision;
    private BlockPos terminal;
    private List<BlockState> geometry;
    private Vec3d initialPlayer, lastPlayer, anchor;
    private long first, last, physicalTick;
    private int observations;
    private boolean exhausted, newlyExhausted;

    boolean observe(UUID id, RegistryKey<World> world, Vec3d actor, Vec3d player, BlockPos end,
            List<BlockState> blocks, long revision, boolean ownedTerminal, long now) {
        newlyExhausted = false;
        if (id == null || world == null || end == null || blocks == null || !eligible(actor, player, end)) {
            clear();
            return false;
        }
        if (!id.equals(target) || !world.equals(dimension) || !end.equals(terminal)
                || revision != terrainRevision || !blocks.equals(geometry)
                || now < last || now - last > MAX_GAP || now - first > MAX_AGE
                || physicalTick < now - 1 || !sameCourse(player) || actor.squaredDistanceTo(anchor) > NEAR_SQUARED) {
            clear();
            // Start only at the real terminal of an already owned path, not
            // merely a pathfinder's nearby candidate or an unobserved probe.
            if (!ownedTerminal || actor.squaredDistanceTo(Vec3d.ofBottomCenter(end)) > START_SQUARED) return false;
            target = id;
            dimension = world;
            terrainRevision = revision;
            terminal = end.toImmutable();
            geometry = List.copyOf(blocks);
            initialPlayer = player;
            lastPlayer = player;
            anchor = actor;
            first = last = physicalTick = now;
            observations = 1;
            return false;
        }
        if (now > last) observations++;
        last = now;
        boolean previous = exhausted;
        exhausted = observations >= MIN_OBSERVATIONS && now - first >= MIN_SPAN;
        newlyExhausted = exhausted && !previous;
        return exhausted;
    }

    void observePhysicalTick(UUID id, RegistryKey<World> world, Vec3d actor, Vec3d player,
            boolean grounded, long revision, long now) {
        if (target == null) return;
        if (!grounded || !target.equals(id) || !dimension.equals(world) || terrainRevision != revision || now < physicalTick || now > physicalTick + 1
                || now - first > MAX_AGE || now - last > MAX_GAP || !eligible(actor, player, terminal)
                || actor.squaredDistanceTo(anchor) > NEAR_SQUARED || !sameCourse(player)
                || player.squaredDistanceTo(lastPlayer) > 4.0D) {
            clear();
            return;
        }
        physicalTick = now;
        lastPlayer = player;
    }

    boolean suppressesProgress(long now) {
        return exhausted && physicalTick == now && now - last <= MAX_GAP;
    }

    boolean consumeNewExhaustion() {
        boolean result = newlyExhausted;
        newlyExhausted = false;
        return result;
    }

    boolean isExhausted() { return exhausted; }

    BlockPos trackedTerminal() { return terminal; }

    boolean tracks(BlockPos end) { return terminal != null && terminal.equals(end); }

    void clear() {
        target = null;
        dimension = null;
        terrainRevision = 0L;
        terminal = null;
        geometry = null;
        initialPlayer = lastPlayer = anchor = null;
        first = last = physicalTick = 0L;
        observations = 0;
        exhausted = newlyExhausted = false;
    }

    private static boolean eligible(Vec3d actor, Vec3d player, BlockPos end) {
        Vec3d center = Vec3d.ofBottomCenter(end);
        Vec3d toward = player.subtract(center);
        Vec3d offset = actor.subtract(center);
        // Actual advance beyond the observed terminal is new physical
        // progress, even if the actor remains inside the nearby radius.
        double forward = offset.x * toward.x + offset.z * toward.z;
        return Math.abs(actor.y - end.getY()) < 0.75D
                && Math.abs(player.y - end.getY()) < 1.0D
                && actor.squaredDistanceTo(center) <= NEAR_SQUARED
                && player.squaredDistanceTo(actor) > 64.0D
                && forward <= 0.85D * Math.sqrt(toward.horizontalLengthSquared());
    }

    private boolean sameCourse(Vec3d player) {
        Vec3d center = Vec3d.ofBottomCenter(terminal);
        Vec3d original = initialPlayer.subtract(center);
        Vec3d current = player.subtract(center);
        double dot = original.x * current.x + original.z * current.z;
        // A target that goes back around the obstacle invalidates this evidence.
        return dot > 0.5D * Math.sqrt(original.horizontalLengthSquared() * current.horizontalLengthSquared());
    }
}
