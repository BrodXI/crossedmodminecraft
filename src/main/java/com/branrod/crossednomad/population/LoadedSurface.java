package com.branrod.crossednomad.population;

import java.util.List;

import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.registry.tag.FluidTags;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.Heightmap;

/** The land as it is loaded right now, looked at once for one route. Never loads a chunk. */
final class LoadedSurface implements OverlandRoute.Land {
	private final ServerWorld world;
	private final CampLife camps;
	private final List<BlockPos> trouble;
	private final BlockPos.Mutable at = new BlockPos.Mutable();
	private final Long2IntOpenHashMap heights = new Long2IntOpenHashMap();

	LoadedSurface(ServerWorld world, CampLife camps, List<BlockPos> trouble) {
		this.world = world;
		this.camps = camps;
		this.trouble = trouble;
	}

	@Override
	public int height(int x, int z) {
		long key = BlockPos.asLong(x, 0, z);
		if (this.heights.containsKey(key)) { return this.heights.get(key); }
		int height = look(x, z);
		this.heights.put(key, height);
		return height;
	}

	private int look(int x, int z) {
		if (!this.world.isChunkLoaded(ChunkPos.toLong(x >> 4, z >> 4)) || this.camps.standsAt(x + 0.5D, z + 0.5D)) { return OverlandRoute.NOWHERE; }
		int y = this.world.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, x, z);
		BlockState under = this.world.getBlockState(this.at.set(x, y - 1, z));
		BlockState in = this.world.getBlockState(this.at.set(x, y, z));
		// The crown of a tree lower down a slope fills the steps beside it.
		if (in.isIn(BlockTags.LEAVES) || this.world.getBlockState(this.at.set(x, y + 1, z)).isIn(BlockTags.LEAVES)) { return OverlandRoute.NOWHERE; }
		boolean deadly = under.getFluidState().isIn(FluidTags.LAVA) || under.isOf(Blocks.MAGMA_BLOCK) || under.isOf(Blocks.CACTUS)
				|| under.isIn(BlockTags.CAMPFIRES) || under.isOf(Blocks.POWDER_SNOW) || in.isOf(Blocks.POWDER_SNOW) || in.isIn(BlockTags.FIRE);
		// Nobody steps onto a fence from the ground, but from a bank beside it they do.
		if (!deadly && under.getCollisionShape(this.world, this.at.set(x, y - 1, z)).getMax(net.minecraft.util.math.Direction.Axis.Y) > 1.0D) { return y + 1; }
		return deadly ? OverlandRoute.NOWHERE : under.getFluidState().isIn(FluidTags.WATER) ? y - 1 : y;
	}

	@Override
	public boolean water(int x, int z) {
		int y = height(x, z);
		return y != OverlandRoute.NOWHERE && this.world.getFluidState(this.at.set(x, y, z)).isIn(FluidTags.WATER);
	}

	/** Round where they got stuck before. */
	@Override
	public double trouble(int x, int z) {
		for (BlockPos spot : this.trouble) {
			if (Math.abs(spot.getX() - x) <= 4 && Math.abs(spot.getZ() - z) <= 4) { return 15.0D; }
		}
		return 0.0D;
	}
}
