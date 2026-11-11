package com.branrod.crossednomad.gametest.mixin;

import com.branrod.crossednomad.entity.Crossed;
import com.branrod.crossednomad.gametest.CanopyActor20Probe;

import net.minecraft.entity.Entity;
import net.minecraft.entity.MovementType;
import net.minecraft.util.math.Vec3d;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Passive test-classpath-only trace. Does not alter physics or cancel methods. */
@Mixin(Crossed.class)
public abstract class CanopyActor20PhysicsMixin {
	@Unique private boolean p43$pushActive;
	@Unique private Vec3d p43$pushBeforeSelf;
	@Unique private Vec3d p43$pushBeforeOther;
	@Unique private boolean p43$moveActive;
	@Unique private Vec3d p43$moveBeforePos;
	@Unique private Vec3d p43$moveBeforeVelocity;

	@Inject(method = "pushAwayFrom", at = @At("HEAD"))
	private void p43$beforePush(Entity other, CallbackInfo ci) {
		Entity self = (Entity) (Object) this;
		p43$pushActive = CanopyActor20Probe.watches(self, other);
		if (!p43$pushActive) return;
		p43$pushBeforeSelf = self.getVelocity();
		p43$pushBeforeOther = other.getVelocity();
	}

	@Inject(method = "pushAwayFrom", at = @At("RETURN"))
	private void p43$afterPush(Entity other, CallbackInfo ci) {
		if (!p43$pushActive) return;
		CanopyActor20Probe.push((Entity) (Object) this, other,
				p43$pushBeforeSelf, p43$pushBeforeOther);
		p43$pushActive = false;
	}

	@Inject(method = "move", at = @At("HEAD"))
	private void p43$beforeMove(MovementType type, Vec3d requested, CallbackInfo ci) {
		Entity self = (Entity) (Object) this;
		p43$moveActive = CanopyActor20Probe.watches(self, null);
		if (!p43$moveActive) return;
		p43$moveBeforePos = self.getPos();
		p43$moveBeforeVelocity = self.getVelocity();
	}

	@Inject(method = "move", at = @At("RETURN"))
	private void p43$afterMove(MovementType type, Vec3d requested, CallbackInfo ci) {
		if (!p43$moveActive) return;
		CanopyActor20Probe.movement((Entity) (Object) this,
				requested, p43$moveBeforePos, p43$moveBeforeVelocity, type.toString());
		p43$moveActive = false;
	}
}
