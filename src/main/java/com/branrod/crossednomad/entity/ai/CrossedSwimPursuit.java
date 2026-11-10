package com.branrod.crossednomad.entity.ai;

import com.branrod.crossednomad.entity.Crossed;
import com.branrod.crossednomad.util.CrossedTerrainGeometry;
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
    private static final double MAX_LOOKAHEAD = 8.0;

    private CrossedSwimPursuit() {}

    static boolean isWaterTarget(Crossed mob, PlayerEntity player) {
        return player != null && mob.isValidLiveTarget(player) && !player.hasVehicle()
                && mob.getWorld() instanceof ServerWorld world
                && world.isChunkLoaded(new ChunkPos(player.getBlockPos()).toLong())
                && world.getFluidState(player.getBlockPos()).isIn(FluidTags.WATER);
    }

    /** Only authorize a line with actual water under the swimmer's feet throughout.
     * The full standing collision box is deliberately retained, including at depth. */
    static Vec3d aim(Crossed mob, PlayerEntity player) {
        if (!isWaterTarget(mob, player) || !mob.isTouchingWater() || mob.hasVehicle()
                || !(mob.getWorld() instanceof ServerWorld world)) {
            return null;
        }
        Vec3d start = mob.getPos();
        Vec3d delta = player.getPos().subtract(start);
        double distance = delta.length();
        if (!Double.isFinite(distance)) { return null; }
        Vec3d end = distance > MAX_LOOKAHEAD
                ? start.add(delta.multiply(MAX_LOOKAHEAD / distance)) : player.getPos();
        return safeWaterLine(mob, world, start, end) ? end : null;
    }

    /** The last ground fence may admit a real shoreline, never an unsupported
     * air drop. Water must be adjacent at feet level or one block below. */
    static boolean safeShoreEntry(Crossed mob, ServerWorld world, BlockPos probe) {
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

    private static boolean safeWaterLine(Crossed mob, ServerWorld world, Vec3d start, Vec3d end) {
        Vec3d delta = end.subtract(start);
        int steps = Math.max(1, (int) Math.ceil(delta.length() / 0.35));
        Vec3d previous = start;
        for (int i = 1; i <= steps; i++) {
            Vec3d next = start.add(delta.multiply((double) i / steps));
            BlockPos feet = BlockPos.ofFloored(next);
            if (!loaded(world, feet) || !world.getFluidState(feet).isIn(FluidTags.WATER)
                    || !clearSweep(mob, world, previous, next)) {
                return false;
            }
            previous = next;
        }
        return true;
    }

    private static boolean loaded(ServerWorld world, BlockPos pos) {
        return world.isChunkLoaded(new ChunkPos(pos).toLong());
    }

    private static boolean clearSweep(Crossed mob, ServerWorld world, Vec3d start, Vec3d end) {
        Vec3d delta = end.subtract(start);
        Box box = mob.getBoundingBox().offset(start.subtract(mob.getPos()))
                .contract(0.01).stretch(delta.x, delta.y, delta.z);
        BlockPos.Mutable pos = new BlockPos.Mutable();
        for (int x = MathHelper.floor(box.minX); x <= MathHelper.floor(box.maxX); x++) {
            for (int z = MathHelper.floor(box.minZ); z <= MathHelper.floor(box.maxZ); z++) {
                for (int y = MathHelper.floor(box.minY); y <= MathHelper.floor(box.maxY); y++) {
                    pos.set(x, y, z);
                    if (!loaded(world, pos)) { return false; }
                    var state = world.getBlockState(pos);
                    if (CrossedTerrainGeometry.isHazardous(state)
                            || state.getFluidState().isIn(FluidTags.LAVA)) { return false; }
                }
            }
        }
        return !world.getBlockCollisions(mob, box).iterator().hasNext();
    }
}
