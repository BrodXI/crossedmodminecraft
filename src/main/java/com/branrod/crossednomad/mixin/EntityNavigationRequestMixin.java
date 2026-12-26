package com.branrod.crossednomad.mixin;

import com.branrod.crossednomad.entity.Crossed;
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
	@Shadow protected Path currentPath;
	@Unique private long crossedNomad$requestRevision;
	@Unique private boolean crossedNomad$trackingFlee;
	@Unique private Path crossedNomad$recalcEntryPath;
	@Unique private Path crossedNomad$recalcOriginalPath;
	@Unique private Path crossedNomad$recalcReplacementPath;
	@Unique private long crossedNomad$recalcRevision = -1L;

	@Override public long crossedNomad$getRequestRevision() { return this.crossedNomad$requestRevision; }
	@Override public boolean crossedNomad$isNativeRecalculationOf(Path previous, Path current, long revision) {
		return previous != null && current != previous
				&& this.crossedNomad$recalcOriginalPath == previous
				&& this.crossedNomad$recalcReplacementPath == current
				&& this.crossedNomad$recalcRevision == revision
				&& this.crossedNomad$requestRevision == revision;
	}
	@Unique private void crossedNomad$clearRecalculationWitness() {
		this.crossedNomad$recalcOriginalPath = null;
		this.crossedNomad$recalcReplacementPath = null;
		this.crossedNomad$recalcRevision = -1L;
	}
	@Override public void crossedNomad$trackFleeRequests(boolean enabled) {
		if (this.entity instanceof VillagerEntity) {
			this.crossedNomad$trackingFlee = enabled;
		}
	}

	// Yarn 1.21.1 recalculatePath writes currentPath directly, without issuing a command.
	@Inject(method = "startMovingAlong", at = @At("HEAD"))
	private void crossedNomad$beginRequest(Path path, double speed, CallbackInfoReturnable<Boolean> ci) {
		if (this.entity instanceof Crossed || this.crossedNomad$trackingFlee) {
			this.crossedNomad$requestRevision++;
			crossedNomad$clearRecalculationWitness();
		}
	}

	@Inject(method = "stop", at = @At("HEAD"))
	private void crossedNomad$endRequest(CallbackInfo ci) {
		if (this.entity instanceof Crossed || this.crossedNomad$trackingFlee) {
			this.crossedNomad$requestRevision++;
			crossedNomad$clearRecalculationWitness();
		}
	}

	// Vanilla rewrites currentPath inside recalculatePath, without calling
	// startMovingAlong. Capture both real objects so a later Goal cannot claim
	// an arbitrary same-target Path merely because the request number matches.
	@Inject(method = "recalculatePath", at = @At("HEAD"))
	private void crossedNomad$captureRecalculationEntry(CallbackInfo ci) {
		if (this.entity instanceof Crossed) {
			this.crossedNomad$recalcEntryPath = this.currentPath;
		}
	}

	@Inject(method = "recalculatePath", at = @At("RETURN"))
	private void crossedNomad$captureRecalculationReplacement(CallbackInfo ci) {
		if (!(this.entity instanceof Crossed)) { return; }
		if (this.currentPath != this.crossedNomad$recalcEntryPath) {
			this.crossedNomad$recalcOriginalPath = this.crossedNomad$recalcEntryPath;
			this.crossedNomad$recalcReplacementPath = this.currentPath;
			this.crossedNomad$recalcRevision = this.crossedNomad$requestRevision;
		}
		this.crossedNomad$recalcEntryPath = null;
	}
}
