package com.branrod.crossednomad.util;

import java.util.List;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.entity.Entity;
import net.minecraft.fluid.FluidState;
import net.minecraft.registry.DynamicRegistryManager;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.resource.featuretoggle.FeatureSet;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.world.Heightmap;
import net.minecraft.world.World;
import net.minecraft.world.WorldView;
import net.minecraft.world.biome.Biome;
import net.minecraft.world.biome.ColorResolver;
import net.minecraft.world.biome.source.BiomeAccess;
import net.minecraft.world.border.WorldBorder;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.ChunkStatus;
import net.minecraft.world.chunk.light.LightingProvider;
import net.minecraft.world.dimension.DimensionType;

/** Read-only survival probe: one state is projected, and no read can request an unloaded chunk. */
final class RemovedSupportView implements WorldView {
	private final World world;
	private final BlockPos removed;
	private final BlockState projectedState;
	private boolean unloadedRead;

	RemovedSupportView(World world, BlockPos removed) { this(world, removed, Blocks.AIR.getDefaultState()); }
	RemovedSupportView(World world, BlockPos removed, BlockState projectedState) {
		this.world = world;
		this.removed = removed;
		this.projectedState = projectedState;
	}
	boolean hadUnloadedRead() { return this.unloadedRead; }
	@Override public BlockState getBlockState(BlockPos pos) {
		if (pos.equals(this.removed)) { return this.projectedState; }
		if (!this.world.getChunkManager().isChunkLoaded(pos.getX() >> 4, pos.getZ() >> 4)) { this.unloadedRead = true; return Blocks.AIR.getDefaultState(); }
		return this.world.getBlockState(pos);
	}
	@Override public FluidState getFluidState(BlockPos pos) { return getBlockState(pos).getFluidState(); }
	@Override public BlockEntity getBlockEntity(BlockPos pos) {
		if (pos.equals(this.removed)) { return null; }
		if (!this.world.getChunkManager().isChunkLoaded(pos.getX() >> 4, pos.getZ() >> 4)) { this.unloadedRead = true; return null; }
		return this.world.getBlockEntity(pos);
	}
	@Override public Chunk getChunk(int x, int z, ChunkStatus status, boolean create) {
		Chunk chunk = this.world.getChunk(x, z, status, false);
		if (chunk == null) { this.unloadedRead = true; }
		return chunk;
	}
	@Deprecated
	@Override public boolean isChunkLoaded(int x, int z) { return this.world.getChunkManager().isChunkLoaded(x, z); }
	@Override public int getTopY(Heightmap.Type type, int x, int z) {
		if (!this.world.getChunkManager().isChunkLoaded(x >> 4, z >> 4)) { this.unloadedRead = true; return getBottomY(); }
		return this.world.getTopY(type, x, z);
	}
	@Override public int getAmbientDarkness() { return this.world.getAmbientDarkness(); }
	@Override public BiomeAccess getBiomeAccess() { return this.world.getBiomeAccess(); }
	@Override public RegistryEntry<Biome> getGeneratorStoredBiome(int x, int y, int z) { return this.world.getGeneratorStoredBiome(x, y, z); }
	@Override public boolean isClient() { return this.world.isClient(); }
	@Deprecated
	@Override public int getSeaLevel() { return this.world.getSeaLevel(); }
	@Override public DimensionType getDimension() { return this.world.getDimension(); }
	@Override public DynamicRegistryManager getRegistryManager() { return this.world.getRegistryManager(); }
	@Override public FeatureSet getEnabledFeatures() { return this.world.getEnabledFeatures(); }
	@Override public float getBrightness(Direction direction, boolean shaded) { return this.world.getBrightness(direction, shaded); }
	@Override public LightingProvider getLightingProvider() { return this.world.getLightingProvider(); }
	@Override public int getColor(BlockPos pos, ColorResolver resolver) { return this.world.getColor(pos, resolver); }
	@Override public WorldBorder getWorldBorder() { return this.world.getWorldBorder(); }
	@Override public List<VoxelShape> getEntityCollisions(Entity entity, Box box) { return this.world.getEntityCollisions(entity, box); }
}
