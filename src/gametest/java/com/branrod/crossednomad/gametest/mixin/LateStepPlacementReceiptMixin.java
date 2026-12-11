package com.branrod.crossednomad.gametest.mixin;

import com.branrod.crossednomad.gametest.LateStepPlacementReceipt;
import com.branrod.crossednomad.util.CrossedWorldModificationPolicy;
import net.minecraft.block.BlockState;
import net.minecraft.entity.Entity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Passive return observers, compiled only in the GameTest source set. */
@Mixin(CrossedWorldModificationPolicy.class)
public abstract class LateStepPlacementReceiptMixin {
    @Inject(method="canPlaceStateAt",at=@At("RETURN"))
    private static void crossedNomad$stateReturn(World world, BlockPos pos, BlockState placement,
            Entity actor, CallbackInfoReturnable<Boolean> cir) {
        if (world instanceof ServerWorld server)
            LateStepPlacementReceipt.stateReturn(server,pos,actor,cir.getReturnValue());
    }
    @Inject(method="canPlace",at=@At("RETURN"))
    private static void crossedNomad$placeReturn(World world, BlockPos pos, BlockState placement,
            Entity actor, CallbackInfoReturnable<Boolean> cir) {
        if (world instanceof ServerWorld server)
            LateStepPlacementReceipt.placeReturn(server,pos,actor,cir.getReturnValue());
    }
}
