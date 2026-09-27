package com.branrod.crossednomad.gametest.mixin;

import com.branrod.crossednomad.gametest.NavigationProbeCounter;
import net.minecraft.entity.ai.pathing.EntityNavigation;
import net.minecraft.entity.ai.pathing.Path;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(EntityNavigation.class)
public abstract class NavigationProbeCounterMixin implements NavigationProbeCounter {
	@Unique private int crossedNomad$pathSearchCount;
	@Override public int crossedNomad$getPathSearchCount() { return this.crossedNomad$pathSearchCount; }

	@Inject(method = "findPathToAny(Ljava/util/Set;IZIF)Lnet/minecraft/entity/ai/pathing/Path;", at = @At("HEAD"))
	private void crossedNomad$countSearch(CallbackInfoReturnable<Path> ci) {
		this.crossedNomad$pathSearchCount++;
	}
}
