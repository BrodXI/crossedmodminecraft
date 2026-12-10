package com.branrod.crossednomad.mixin;

import net.minecraft.util.shape.SimpleVoxelShape;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(SimpleVoxelShape.class)
public abstract class NativeSimpleVoxelScalarMarkerMixin {}
