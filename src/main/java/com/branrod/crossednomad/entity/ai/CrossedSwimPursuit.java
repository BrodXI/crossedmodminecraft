package com.branrod.crossednomad.entity.ai;

import com.branrod.crossednomad.entity.Crossed;
import com.branrod.crossednomad.entity.CrossedArchetype;
import com.branrod.crossednomad.util.CrossedTerrainGeometry;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.registry.tag.FluidTags;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;

/** Water checks for shore entry and claimed bank exits. {@link CrossedSwimSteering} owns the swimming chase. */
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
}
