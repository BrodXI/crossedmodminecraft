package com.branrod.crossednomad.mixin;

import com.branrod.crossednomad.util.ParkourTerrainRevision;

import net.minecraft.block.BlockState;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerWorld.class)
public abstract class ServerWorldParkourTerrainRevisionMixin {
	@Inject(method = "onBlockChanged", at = @At("HEAD"))
	private void crossedNomad$recordParkourTerrainChange(
			BlockPos pos, BlockState oldBlock, BlockState newBlock, CallbackInfo ci) {
		ParkourTerrainRevision.onBlockChanged((ServerWorld) (Object) this, pos);
	}
}
