package com.branrod.crossednomad.gametest.mixin;

import com.branrod.crossednomad.entity.ai.CrossedTraversalGoal;
import com.branrod.crossednomad.gametest.SharedWaitObserver;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = CrossedTraversalGoal.class, remap = false)
public abstract class SharedWaitObserverMixin implements SharedWaitObserver {
    @Unique private long crossedNomad$yieldCount;
    @Override public long crossedNomad$yieldCount() { return crossedNomad$yieldCount; }

    @Inject(method = "cancelTerrainTask", at = @At("HEAD"), remap = false)
    private void crossedNomad$observeYield(String reason, CallbackInfo ci) {
        if ("shared-route-useful-partial".equals(reason) || "shared-route-failed-probe-yield".equals(reason)) {
            crossedNomad$yieldCount++;
        }
    }
}
