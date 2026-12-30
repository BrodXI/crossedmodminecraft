package com.branrod.crossednomad.structure.block;

import com.branrod.crossednomad.camp.CampActivity;
import com.branrod.crossednomad.entity.Crossed;

import net.minecraft.block.BedBlock;
import net.minecraft.block.BlockRenderType;
import net.minecraft.block.BlockState;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.block.enums.BedPart;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.ActionResult;
import net.minecraft.util.DyeColor;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.world.World;

/**
 * A bed out of poles and sacking. For a player it is a bed in every respect, because it is one: the night, the danger
 * nearby, the spawn point, other dimensions and waking up are all the game's own. It has an ordinary model instead of a
 * block entity.
 *
 * <p>A Crossed that lies on it only marks it as occupied. It never sleeps in the sense of the game, so it neither moves the
 * night along nor counts for anybody else who wants to sleep.</p>
 */
public final class CotBlock extends BedBlock implements StructureFurniture {
	/** Where somebody lies on it. */
	public static final double TOP = 0.5625D;

	public CotBlock(DyeColor color, Settings settings) { super(color, settings); }

	@Override
	public BlockEntity createBlockEntity(BlockPos pos, BlockState state) { return null; }

	@Override
	protected BlockRenderType getRenderType(BlockState state) { return BlockRenderType.MODEL; }

	@Override
	protected ActionResult onUse(BlockState state, World world, BlockPos pos, PlayerEntity player, BlockHitResult hit) {
		if (!world.isClient && state.get(OCCUPIED) && sleeper(world, pos, state) == null) {
			// Whoever lay here was never seen getting up: the game stopped, or their piece of the world went away.
			occupy(world, pos, false);
			state = world.getBlockState(pos);
		}
		return super.onUse(state, world, pos, player, hit);
	}

	/** The half with the pillow, or null if this is no whole bed. */
	public static BlockPos head(World world, BlockPos pos) {
		BlockState state = world.getBlockState(pos);
		if (!(state.getBlock() instanceof CotBlock)) { return null; }
		BlockPos head = state.get(PART) == BedPart.HEAD ? pos : pos.offset(state.get(FACING));
		BlockState there = world.getBlockState(head);
		return there.isOf(state.getBlock()) && there.get(PART) == BedPart.HEAD ? head : null;
	}

	/** Marks both halves. */
	public static void occupy(World world, BlockPos pos, boolean occupied) {
		BlockPos head = head(world, pos);
		if (head == null) { return; }
		BlockState state = world.getBlockState(head);
		BlockPos foot = head.offset(state.get(FACING).getOpposite());
		for (BlockPos half : new BlockPos[] {head, foot}) {
			BlockState there = world.getBlockState(half);
			if (there.isOf(state.getBlock()) && there.get(OCCUPIED) != occupied) { world.setBlockState(half, there.with(OCCUPIED, occupied), NOTIFY_ALL); }
		}
	}

	/** Whether a player could not lie down here and nobody else may either. */
	public static boolean occupied(World world, BlockPos pos) {
		BlockState state = world.getBlockState(pos);
		return state.getBlock() instanceof CotBlock && state.get(OCCUPIED) && sleeper(world, pos, state) != null;
	}

	private static LivingEntity sleeper(World world, BlockPos pos, BlockState state) {
		Direction other = state.get(PART) == BedPart.HEAD ? state.get(FACING).getOpposite() : state.get(FACING);
		Box bed = new Box(pos).union(new Box(pos.offset(other))).stretch(0.0D, 0.5D, 0.0D);
		for (LivingEntity body : world.getEntitiesByClass(LivingEntity.class, bed, LivingEntity::isAlive)) {
			if (body.isSleeping() || body instanceof Crossed crossed && crossed.getCampActivity() == CampActivity.SLEEP) { return body; }
		}
		return null;
	}
}
