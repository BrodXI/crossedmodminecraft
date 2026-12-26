package com.branrod.crossednomad.mixin;

import com.branrod.crossednomad.marking.BaseMarkings;

import net.minecraft.block.BlockState;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraft.world.chunk.WorldChunk;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Every block change passes here, whatever caused it, so no cause can leave a mark behind on air. */
@Mixin(WorldChunk.class)
public abstract class WorldChunkMarkingMixin {
	@Shadow
	@Final
	World world;

	@Inject(method = "setBlockState", at = @At("RETURN"))
	private void crossedNomad$removeOrMoveMarks(BlockPos pos, BlockState state, boolean moved,
			CallbackInfoReturnable<BlockState> cir) {
		if (cir.getReturnValue() != null && this.world instanceof ServerWorld serverWorld) {
			BaseMarkings.onBlockReplaced(serverWorld, (WorldChunk) (Object) this, pos, cir.getReturnValue(), state);
		}
	}
}
