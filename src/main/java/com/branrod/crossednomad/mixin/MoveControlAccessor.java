package com.branrod.crossednomad.mixin;

import net.minecraft.entity.ai.control.MoveControl;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Read-only access to vanilla movement intent for opt-in pursuit diagnostics. */
@Mixin(MoveControl.class)
public interface MoveControlAccessor {
	@Accessor("targetX")
	double crossedNomad$getTargetX();

	@Accessor("targetY")
	double crossedNomad$getTargetY();

	@Accessor("targetZ")
	double crossedNomad$getTargetZ();

	@Accessor("speed")
	double crossedNomad$getSpeed();
}
