package com.branrod.crossednomad.entity.ai;

import com.branrod.crossednomad.entity.Crossed;
import com.branrod.crossednomad.entity.CrossedArchetype;
import com.branrod.crossednomad.util.CrossedTerrainGeometry;
import net.minecraft.entity.ai.pathing.Path;
import net.minecraft.entity.ai.pathing.SwimNavigation;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.registry.tag.FluidTags;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;

/** Local, collision-certified water steering. No pathfinder, mutation or MOVE goal. */
final class CrossedSwimPursuit {
    private static final double MAX_LOOKAHEAD = 4.0;

    private CrossedSwimPursuit() {}

    static boolean isWaterTarget(Crossed mob, PlayerEntity player) {
        return mob.getArchetype() == CrossedArchetype.NAMED_CREW
                && player != null && mob.isValidLiveTarget(player) && !player.hasVehicle()
                && mob.getWorld() instanceof ServerWorld world
                && loaded(world, player.getBlockPos())
                && world.getFluidState(player.getBlockPos()).isIn(FluidTags.WATER);
    }

    /** Only authorize a line with actual water under the swimmer's feet throughout.
     * The full standing collision box is deliberately retained, including at depth. */
    static Vec3d aim(Crossed mob, PlayerEntity player) {
        if (!isWaterTarget(mob, player) || !mob.isTouchingWater() || mob.hasVehicle()
                || !(mob.getWorld() instanceof ServerWorld world)) {
            return null;
        }
        return certifiedAim(mob, world, player.getPos());
    }

    static boolean isDryTarget(Crossed mob, PlayerEntity player) {
        return mob.getArchetype() == CrossedArchetype.NAMED_CREW
                && player != null && mob.isValidLiveTarget(player) && !player.hasVehicle()
                && mob.getWorld() instanceof ServerWorld world
                && loaded(world, player.getBlockPos())
                && world.getFluidState(player.getBlockPos()).isEmpty();
    }

    static boolean isLiveWetWitness(Crossed mob, Vec3d witness) {
        if (witness == null || !(mob.getWorld() instanceof ServerWorld world)) { return false; }
        BlockPos feet = BlockPos.ofFloored(witness);
        return loaded(world, feet) && world.getFluidState(feet).isIn(FluidTags.WATER);
    }

    /** Continue toward the exact last wet position, never toward dry air.
     * Close to that position, the existing water-exit planner owns the bank. */
    static Vec3d aimToExitWitness(Crossed mob, PlayerEntity player, Vec3d witness) {
        if (!isDryTarget(mob, player) || !isLiveWetWitness(mob, witness)
                || !mob.isTouchingWater() || mob.hasVehicle()
                || !(mob.getWorld() instanceof ServerWorld world)
                || mob.getPos().squaredDistanceTo(witness) <= MAX_LOOKAHEAD * MAX_LOOKAHEAD) {
            return null;
        }
        Vec3d aim = certifiedAim(mob, world, witness);
        // If the target reverses away from this bank, the old witness may no
        // longer justify progress. Let the ordinary route owner reconsider.
        return aim != null && aim.squaredDistanceTo(player.getPos())
                < mob.getPos().squaredDistanceTo(player.getPos()) ? aim : null;
    }

    private static Vec3d certifiedAim(Crossed mob, ServerWorld world, Vec3d destination) {
        Vec3d start = mob.getPos();
        Vec3d delta = destination.subtract(start);
        double distance = delta.length();
        if (!Double.isFinite(distance)) { return null; }
        Vec3d end = distance > MAX_LOOKAHEAD
                ? start.add(delta.multiply(MAX_LOOKAHEAD / distance)) : destination;
        return safeWaterLine(mob, world, start, end) ? end : null;
    }

    /** The last ground fence may admit a real shoreline, never an unsupported
     * air drop. Water must be adjacent at feet level or one block below. */
    static boolean safeShoreEntry(Crossed mob, ServerWorld world, BlockPos probe) {
        if (mob.getArchetype() != CrossedArchetype.NAMED_CREW) { return false; }
        for (int drop = 0; drop <= 1; drop++) {
            BlockPos wet = probe.down(drop);
            if (!loaded(world, wet) || !world.getFluidState(wet).isIn(FluidTags.WATER)) { continue; }
            Vec3d end = Vec3d.ofBottomCenter(wet).add(0.0, 0.1, 0.0);
            Vec3d start = mob.getPos();
            // The lip must be clear at its present height before descending.
            Vec3d lip = new Vec3d(end.x, start.y, end.z);
            if (start.distanceTo(lip) <= 1.65
                    && clearSweep(mob, world, start, lip)
                    && clearSweep(mob, world, lip, end)) {
                return true;
            }
        }
        return false;
    }

    /** A local exit executor may reuse this geometry check, not target authority. */
    static boolean isCertifiedWetExitSegment(Crossed mob, Vec3d end) {
        return mob.isTouchingWater() && !mob.hasVehicle()
                && mob.getWorld() instanceof ServerWorld world
                && isLiveWetWitness(mob, mob.getPos())
                && mob.getPos().squaredDistanceTo(end) <= MAX_LOOKAHEAD * MAX_LOOKAHEAD
                && safeWaterLine(mob, world, mob.getPos(), end);
    }

    private static boolean safeWaterLine(Crossed mob, ServerWorld world, Vec3d start, Vec3d end) {
        Vec3d delta = end.subtract(start);
        int steps = Math.max(1, (int) Math.ceil(delta.length() / 0.35));
        for (int i = 1; i <= steps; i++) {
            Vec3d next = start.add(delta.multiply((double) i / steps));
            BlockPos feet = BlockPos.ofFloored(next);
            if (!loaded(world, feet) || !world.getFluidState(feet).isIn(FluidTags.WATER)) {
                return false;
            }
        }
        // Most open-water lines need only one live collision query. The broad
        // box is conservative: a diagonal near a wall may pass the exact
        // short-segment sweeps even if the broad bounding box intersects it.
        if (clearSweep(mob, world, start, end)) { return true; }
        Vec3d previous = start;
        for (int i = 1; i <= steps; i++) {
            Vec3d next = start.add(delta.multiply((double) i / steps));
            if (!clearSweep(mob, world, previous, next)) { return false; }
            previous = next;
        }
        return true;
    }

    private static boolean loaded(ServerWorld world, BlockPos pos) {
        return world.isChunkLoaded(ChunkPos.toLong(pos.getX() >> 4, pos.getZ() >> 4));
    }

    private static boolean clearSweep(Crossed mob, ServerWorld world, Vec3d start, Vec3d end) {
        Vec3d delta = end.subtract(start);
        Box box = mob.getBoundingBox().offset(start.subtract(mob.getPos()))
                .contract(0.01).stretch(delta.x, delta.y, delta.z);
        BlockPos.Mutable pos = new BlockPos.Mutable();
        for (int x = MathHelper.floor(box.minX); x <= MathHelper.floor(box.maxX); x++) {
            for (int z = MathHelper.floor(box.minZ); z <= MathHelper.floor(box.maxZ); z++) {
                if (!world.isChunkLoaded(ChunkPos.toLong(x >> 4, z >> 4))) { return false; }
                for (int y = MathHelper.floor(box.minY); y <= MathHelper.floor(box.maxY); y++) {
                    pos.set(x, y, z);
                    var state = world.getBlockState(pos);
                    if (CrossedTerrainGeometry.isHazardous(state)
                            || state.getFluidState().isIn(FluidTags.LAVA)) { return false; }
                }
            }
        }
        return !world.getBlockCollisions(mob, box).iterator().hasNext();
    }

    /**
     * Lazily created, probe-only vanilla water navigator. It is never installed on
     * the entity, ticked, or issued a MOVE command. The scheduled Goal owns its
     * route and revalidates the actual body sweep before every steering command.
     */
    static final class Detour {
        private final SwimNavigation probe;
        private Path path;
        private PlayerEntity target;
        private BlockPos targetAnchor;
        private long expiresAt;
        private long nextProbeAt;
        private int cursor;

        Detour(Crossed mob) {
            this.probe = new SwimNavigation(mob, mob.getWorld());
        }

        boolean canProbe(long now) { return now >= this.nextProbeAt; }
        void deferProbe(long retryAt) { this.nextProbeAt = retryAt; }

        Vec3d probe(Crossed mob, PlayerEntity player, long now) {
            // The caller has acquired one existing global natural-probe unit.
            this.nextProbeAt = now + 10;
            this.path = this.probe.findPathTo(player.getBlockPos(), 0);
            this.target = player;
            this.targetAnchor = player.getBlockPos();
            this.expiresAt = now + 100;
            this.cursor = 0;
            if (this.path == null || !this.path.reachesTarget()) { this.path = null; }
            return retainedAim(mob, player, now);
        }

        Vec3d retainedAim(Crossed mob, PlayerEntity player, long now) {
            if (this.path == null) { return null; }
            if (player != this.target || now > this.expiresAt
                    || this.targetAnchor.getSquaredDistance(player.getBlockPos()) > 9.0
                    || !(mob.getWorld() instanceof ServerWorld world)) {
                this.path = null;
                return null;
            }
            Vec3d start = mob.getPos();
            while (this.cursor < this.path.getLength()
                    && start.squaredDistanceTo(this.path.getNodePosition(mob, this.cursor)) < 0.25) {
                this.cursor++;
            }
            // The live sweep may shortcut safe water corners, but never skip
            // through a solid wall or grant movement from a cached certificate.
            for (int i = Math.min(this.path.getLength() - 1, this.cursor + 4); i >= this.cursor; i--) {
                Vec3d candidate = this.path.getNodePosition(mob, i);
                if (start.squaredDistanceTo(candidate) <= MAX_LOOKAHEAD * MAX_LOOKAHEAD
                        && safeWaterLine(mob, world, start, candidate)) {
                    this.cursor = i;
                    return candidate;
                }
            }
            this.path = null;
            return null;
        }
    }
}
