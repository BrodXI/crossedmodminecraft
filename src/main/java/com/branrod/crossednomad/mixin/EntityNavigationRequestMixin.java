package com.branrod.crossednomad.mixin;

import com.branrod.crossednomad.entity.AbstractCrossedEntity;
import com.branrod.crossednomad.util.CrossedNavigationRequest;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.entity.ai.pathing.EntityNavigation;
import net.minecraft.entity.ai.pathing.Path;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(EntityNavigation.class)
public abstract class EntityNavigationRequestMixin implements CrossedNavigationRequest {
	@Shadow protected MobEntity entity;
	@Unique private long crossedNomad$requestRevision;
	@Unique private boolean crossedNomad$trackingFlee;

	@Override public long crossedNomad$getRequestRevision() { return this.crossedNomad$requestRevision; }
	@Override public void crossedNomad$trackFleeRequests(boolean enabled) {
		if (this.entity instanceof VillagerEntity) {
			this.crossedNomad$trackingFlee = enabled;
		}
	}

	// Yarn 1.21.1 recalculatePath writes currentPath directly, without issuing a command.
	@Inject(method = "startMovingAlong", at = @At("HEAD"))
	private void crossedNomad$beginRequest(Path path, double speed, CallbackInfoReturnable<Boolean> ci) {
		if (this.entity instanceof AbstractCrossedEntity || this.crossedNomad$trackingFlee) {
			this.crossedNomad$requestRevision++;
		}
	}

	@Inject(method = "stop", at = @At("HEAD"))
	private void crossedNomad$endRequest(CallbackInfo ci) {
		if (this.entity instanceof AbstractCrossedEntity || this.crossedNomad$trackingFlee) {
			this.crossedNomad$requestRevision++;
		}
	}
}
