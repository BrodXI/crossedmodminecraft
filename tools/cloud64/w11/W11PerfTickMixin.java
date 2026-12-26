package com.branrod.crossednomad.mixin;

import com.branrod.crossednomad.entity.ai.W11PerfTelemetry;
import java.util.function.BooleanSupplier;
import net.minecraft.server.MinecraftServer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Exact MinecraftServer.tick work duration, excluding outer run-loop sleep. */
@Mixin(MinecraftServer.class)
public abstract class W11PerfTickMixin {
    @Inject(method = "tick(Ljava/util/function/BooleanSupplier;)V", at = @At("HEAD"), require = 1)
    private void crossedW11Head(BooleanSupplier shouldKeepTicking, CallbackInfo ci) {
        W11PerfTelemetry.head((MinecraftServer)(Object)this);
    }
    @Inject(method = "tick(Ljava/util/function/BooleanSupplier;)V", at = @At("RETURN"), require = 1)
    private void crossedW11Tail(BooleanSupplier shouldKeepTicking, CallbackInfo ci) {
        W11PerfTelemetry.tail((MinecraftServer)(Object)this);
    }
}
