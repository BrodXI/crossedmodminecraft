package com.branrod.crossednomad.gametest.mixin;

import com.branrod.crossednomad.entity.AbstractCrossedEntity;
import com.branrod.crossednomad.gametest.GameTestTargetIsolation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(AbstractCrossedEntity.class)
public abstract class AbstractCrossedEntityGameTestMixin implements GameTestTargetIsolation {
	@Unique
	private boolean crossedNomad$targetIsolation;

	@Override
	public void crossedNomad$setTargetIsolation(boolean isolated) {
		this.crossedNomad$targetIsolation = isolated;
	}

	@Inject(method = "tickPriorityTargeting", at = @At("HEAD"), cancellable = true)
	private void crossedNomad$isolatePriorityTargeting(CallbackInfo ci) {
		if (this.crossedNomad$targetIsolation) {
			ci.cancel();
		}
	}
}
