package com.branrod.crossednomad.gametest.mixin;

import net.minecraft.entity.Entity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.test.GameTestState;
import net.minecraft.util.math.Box;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Vanilla 1.21.1 removes non-player entities after a successful GameTest, but
 * {@link GameTestState#fail(Throwable)} only marks the test complete. Mirror the
 * successful cleanup on the failure path so one failed fixture cannot leak mobs
 * into a later test and manufacture secondary failures.
 */
@Mixin(GameTestState.class)
public abstract class GameTestStateFailureCleanupMixin {
	@Inject(method = "fail", at = @At("TAIL"))
	private void crossedNomad$cleanupFailedFixture(Throwable throwable, CallbackInfo ci) {
		GameTestState state = (GameTestState) (Object) this;
		Box box = state.getBoundingBox();
		state.getWorld()
				.getEntitiesByClass(Entity.class, box.expand(1.0D), entity -> !(entity instanceof PlayerEntity))
				.forEach(entity -> entity.remove(Entity.RemovalReason.DISCARDED));
	}
}
