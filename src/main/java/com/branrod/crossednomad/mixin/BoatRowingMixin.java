package com.branrod.crossednomad.mixin;

import com.branrod.crossednomad.boat.BoatCrossings;
import com.branrod.crossednomad.boat.Strokes;
import com.branrod.crossednomad.entity.Crossed;
import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;

import net.minecraft.entity.vehicle.BoatEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The game only lets players row, and does that on their client. A Crossed at the oars presses the same keys on the server. */
@Mixin(BoatEntity.class)
abstract class BoatRowingMixin {
	@Shadow private float yawVelocity;

	@Shadow public abstract void setInputs(boolean left, boolean right, boolean forward, boolean back);

	@Shadow private void updatePaddles() { throw new AssertionError(); }

	@Inject(method = "tick", at = @At(value = "INVOKE", target = "Lnet/minecraft/entity/vehicle/BoatEntity;updateVelocity()V", shift = At.Shift.AFTER))
	private void crossedNomad$row(CallbackInfo info) {
		BoatEntity boat = (BoatEntity) (Object) this;
		if (boat.getWorld().isClient() || !(boat.getFirstPassenger() instanceof Crossed rower)) { return; }
		Strokes strokes = BoatCrossings.strokes(boat, rower, this.yawVelocity);
		setInputs(strokes.left(), strokes.right(), strokes.forward(), false);
		updatePaddles();
	}

	/** Otherwise the oars would stop and start again every tick, and every client would be told. */
	@WrapWithCondition(method = "tick", at = @At(value = "INVOKE", target = "Lnet/minecraft/entity/vehicle/BoatEntity;setPaddleMovings(ZZ)V"))
	private boolean crossedNomad$keepRowing(BoatEntity boat, boolean left, boolean right) { return !(boat.getFirstPassenger() instanceof Crossed); }
}
