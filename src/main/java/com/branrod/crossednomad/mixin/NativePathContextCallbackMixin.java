package com.branrod.crossednomad.mixin;

import net.minecraft.entity.ai.pathing.PathContext;
import org.spongepowered.asm.mixin.Mixin;

/** Low-priority anchor for the exact post-injection neighbor-hook verification. */
@Mixin(value = PathContext.class, priority = 100)
public abstract class NativePathContextCallbackMixin {}
