package com.branrod.crossednomad.mixin;

import net.minecraft.entity.ai.pathing.LandPathNodeMaker;
import org.spongepowered.asm.mixin.Mixin;

/** No runtime members or callback allocation; the config plugin checks the exact native shape. */
@Mixin(LandPathNodeMaker.class)
public abstract class NativeLandNodeCacheMarkerMixin {}
