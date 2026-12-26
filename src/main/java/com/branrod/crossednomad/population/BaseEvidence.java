package com.branrod.crossednomad.population;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import com.branrod.crossednomad.entity.Crossed;

import net.minecraft.block.AbstractFurnaceBlock;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;

/** Decides whether what a witness is looking at would tell anybody that a survivor lives here. */
final class BaseEvidence {
	private static final int KINDS = 6;
	private static final int KINDS_NEEDED = 3;
	private static final int REACH = 7;
	private static final long CACHE_TICKS = 100L;

	private record Scan(BlockPos around, long at, BlockPos[] found, int kinds) {
	}

	private final ServerWorld world;
	private final Map<UUID, Scan> scans = new HashMap<>();

	BaseEvidence(ServerWorld world) { this.world = world; }

	/**
	 * Where this witness would say the survivor lives, or null. The survivor has to be in the middle of at least three
	 * different kinds of household things, and the witness has to have one of them in plain sight.
	 */
	BlockPos seenBy(Crossed witness, ServerPlayerEntity survivor) {
		Scan scan = this.scans.get(survivor.getUuid());
		long now = this.world.getTime();
		if (scan == null || now - scan.at() > CACHE_TICKS || scan.around().getSquaredDistance(survivor.getBlockPos()) > 9.0D) {
			scan = scan(survivor.getBlockPos(), now);
			this.scans.put(survivor.getUuid(), scan);
		}
		if (scan.kinds() < KINDS_NEEDED) { return null; }
		int x = 0;
		int y = 0;
		int z = 0;
		boolean visible = false;
		for (BlockPos pos : scan.found()) {
			if (pos == null) { continue; }
			x += pos.getX();
			y += pos.getY();
			z += pos.getZ();
			visible = visible || sees(witness, pos);
		}
		return visible ? new BlockPos(x / scan.kinds(), y / scan.kinds(), z / scan.kinds()) : null;
	}

	private boolean sees(Crossed witness, BlockPos pos) {
		BlockHitResult hit = this.world.raycast(new RaycastContext(witness.getEyePos(), Vec3d.ofCenter(pos),
				RaycastContext.ShapeType.COLLIDER, RaycastContext.FluidHandling.NONE, witness));
		return hit.getType() == HitResult.Type.MISS || hit.getBlockPos().equals(pos);
	}

	private Scan scan(BlockPos around, long now) {
		BlockPos[] found = new BlockPos[KINDS];
		int kinds = 0;
		for (BlockPos pos : BlockPos.iterateOutwards(around, REACH, 4, REACH)) {
			int kind = kind(this.world.getBlockState(pos));
			if (kind >= 0 && found[kind] == null) {
				found[kind] = pos.toImmutable();
				if (++kinds == KINDS) { break; }
			}
		}
		return new Scan(around.toImmutable(), now, found, kinds);
	}

	private static int kind(BlockState state) {
		if (state.isAir()) { return -1; }
		if (state.isIn(BlockTags.BEDS)) { return 0; }
		if (state.isOf(Blocks.CHEST) || state.isOf(Blocks.TRAPPED_CHEST) || state.isOf(Blocks.BARREL)
				|| state.isOf(Blocks.ENDER_CHEST) || state.isIn(BlockTags.SHULKER_BOXES)) { return 1; }
		if (state.isOf(Blocks.CRAFTING_TABLE) || state.getBlock() instanceof AbstractFurnaceBlock || state.isIn(BlockTags.ANVIL)
				|| state.isOf(Blocks.SMITHING_TABLE) || state.isOf(Blocks.STONECUTTER) || state.isOf(Blocks.ENCHANTING_TABLE)
				|| state.isOf(Blocks.BREWING_STAND)) { return 2; }
		if (state.isOf(Blocks.TORCH) || state.isOf(Blocks.WALL_TORCH) || state.isOf(Blocks.LANTERN) || state.isIn(BlockTags.CAMPFIRES)
				|| state.isIn(BlockTags.CANDLES) || state.isOf(Blocks.SOUL_LANTERN)) { return 3; }
		if (state.isIn(BlockTags.DOORS) || state.isIn(BlockTags.TRAPDOORS) || state.isIn(BlockTags.FENCE_GATES)) { return 4; }
		return state.isIn(BlockTags.CROPS) || state.isOf(Blocks.FARMLAND) ? 5 : -1;
	}
}
