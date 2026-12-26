package com.branrod.crossednomad.mixin;

import java.util.HashMap;
import java.util.Map;

import com.branrod.crossednomad.marking.BaseMarkings;
import com.branrod.crossednomad.marking.BlockMarks;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalRef;

import net.minecraft.block.PistonBlock;
import net.minecraft.block.piston.PistonHandler;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.World;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Marks travel with a pushed or pulled block. They sit on the moving block until it settles. */
@Mixin(PistonBlock.class)
public abstract class PistonBlockMarkingMixin {
	@WrapOperation(method = "move", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/block/piston/PistonHandler;calculatePush()Z"))
	private boolean crossedNomad$liftMarks(PistonHandler handler, Operation<Boolean> original, World world, BlockPos pos,
			Direction dir, boolean extend, @Share("marks") LocalRef<Map<BlockPos, BlockMarks>> moved) {
		boolean pushes = original.call(handler);
		if (pushes && world instanceof ServerWorld) {
			Map<BlockPos, BlockMarks> marks = new HashMap<>();
			for (BlockPos block : handler.getMovedBlocks()) {
				BlockMarks found = BaseMarkings.get(world, block);
				if (!found.isEmpty()) {
					marks.put(block.offset(handler.getMotionDirection()), found);
				}
			}
			moved.set(marks);
		}
		return pushes;
	}

	@Inject(method = "move", at = @At("RETURN"))
	private void crossedNomad$setMarksDown(World world, BlockPos pos, Direction dir, boolean extend,
			CallbackInfoReturnable<Boolean> cir, @Share("marks") LocalRef<Map<BlockPos, BlockMarks>> moved) {
		if (moved.get() != null && world instanceof ServerWorld serverWorld) {
			moved.get().forEach((target, marks) -> BaseMarkings.set(serverWorld, target, marks));
		}
	}
}
