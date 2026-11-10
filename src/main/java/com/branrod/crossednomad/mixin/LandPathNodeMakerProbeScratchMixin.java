package com.branrod.crossednomad.mixin;

import com.branrod.crossednomad.util.CrossedNativePathScratch;
import net.minecraft.block.BlockState;
import net.minecraft.entity.ai.pathing.LandPathNodeMaker;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.world.BlockView;
import net.minecraft.world.chunk.ChunkCache;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Yarn 1.21.1: reuse only two temporary coordinates inside a genuine fresh probe.
 * No node, collision shape, block state, route, or world reference is retained.
 *
 * <p>getPathNode sets its mutable before its first getFeetY call; its only other
 * use is the argument to getJumpOnTopNode. That method recursively calls
 * getPathNode, then sets the mutable anew before each of its two reads.
 * The read guard protects the borrowed position even if a world callback
 * synchronously reenters the maker. Nested probe scopes use vanilla allocation.</p>
 */
@Mixin(LandPathNodeMaker.class)
public abstract class LandPathNodeMakerProbeScratchMixin implements CrossedNativePathScratch {
	@Shadow protected abstract double getFeetY(BlockPos pos);

	@Unique private Thread crossedNomad$probeThread;
	@Unique private int crossedNomad$probeDepth;
	@Unique private BlockPos.Mutable crossedNomad$nodeScratch;
	@Unique private BlockPos.Mutable crossedNomad$floorScratch;
	@Unique private boolean crossedNomad$readingNodeScratch;
	@Unique private boolean crossedNomad$readingFloorScratch;

	@Override
	public boolean crossedNomad$beginProbeScratch() {
		// Overrides in third-party node makers need not have vanilla's local lifetimes.
		if (((Object) this).getClass() != LandPathNodeMaker.class) { return false; }
		Thread thread = Thread.currentThread();
		if (this.crossedNomad$probeThread != null && this.crossedNomad$probeThread != thread) {
			return false;
		}
		this.crossedNomad$probeThread = thread;
		this.crossedNomad$probeDepth++;
		return true;
	}

	@Override
	public void crossedNomad$endProbeScratch() {
		if (--this.crossedNomad$probeDepth == 0) {
			this.crossedNomad$probeThread = null;
			this.crossedNomad$readingNodeScratch = false;
			this.crossedNomad$readingFloorScratch = false;
		}
	}

	@Unique
	private boolean crossedNomad$activeScratch() {
		return this.crossedNomad$probeDepth == 1
				&& this.crossedNomad$probeThread == Thread.currentThread();
	}

	@Redirect(method = "getPathNode", at = @At(value = "NEW",
			target = "net/minecraft/util/math/BlockPos$Mutable"), require = 1)
	private BlockPos.Mutable crossedNomad$reuseNodeCoordinate() {
		if (!crossedNomad$activeScratch() || this.crossedNomad$readingNodeScratch) {
			return new BlockPos.Mutable();
		}
		if (this.crossedNomad$nodeScratch == null) {
			this.crossedNomad$nodeScratch = new BlockPos.Mutable();
		}
		return this.crossedNomad$nodeScratch;
	}

	@Redirect(method = {"getPathNode", "getJumpOnTopNode"}, at = @At(value = "INVOKE",
			target = "Lnet/minecraft/entity/ai/pathing/LandPathNodeMaker;getFeetY(Lnet/minecraft/util/math/BlockPos;)D"),
			require = 3)
	private double crossedNomad$readNodeCoordinate(LandPathNodeMaker maker, BlockPos pos) {
		if (!crossedNomad$activeScratch() || pos != this.crossedNomad$nodeScratch
				|| this.crossedNomad$readingNodeScratch) {
			return getFeetY(pos);
		}
		this.crossedNomad$readingNodeScratch = true;
		try {
			return getFeetY(pos);
		} finally {
			this.crossedNomad$readingNodeScratch = false;
		}
	}

	@Redirect(method = "getFeetY(Lnet/minecraft/util/math/BlockPos;)D", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/entity/ai/pathing/LandPathNodeMaker;getFeetY(Lnet/minecraft/world/BlockView;Lnet/minecraft/util/math/BlockPos;)D"),
			require = 1)
	private double crossedNomad$readFloorCoordinate(BlockView world, BlockPos pos) {
		// Vanilla ChunkCache reads coordinates synchronously. For other views,
		// preserve the original immutable BlockPos.down allocation and behavior.
		if (!crossedNomad$activeScratch() || this.crossedNomad$readingFloorScratch
				|| world.getClass() != ChunkCache.class) {
			return LandPathNodeMaker.getFeetY(world, pos);
		}
		this.crossedNomad$readingFloorScratch = true;
		try {
			if (this.crossedNomad$floorScratch == null) {
				this.crossedNomad$floorScratch = new BlockPos.Mutable();
			}
			BlockPos.Mutable floor = this.crossedNomad$floorScratch.set(pos.getX(), pos.getY() - 1, pos.getZ());
			BlockState state = world.getBlockState(floor);
			// Ordinary states have a cached collision shape. Dynamic providers still
			// receive an immutable floor coordinate, exactly as in vanilla.
			BlockPos shapePos = state.getBlock().hasDynamicBounds() ? floor.toImmutable() : floor;
			VoxelShape shape = state.getCollisionShape(world, shapePos);
			return floor.getY() + (shape.isEmpty() ? 0.0D : shape.getMax(Direction.Axis.Y));
		} finally {
			this.crossedNomad$readingFloorScratch = false;
		}
	}
}
