package com.branrod.crossednomad.mixin;

import net.minecraft.util.math.Direction;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Internal bridge to the exact native iterator's backing array. Do not mutate or retain it. */
@Mixin(Direction.Type.class)
public interface NativeDirectionArrayAccess {
    @Accessor("facingArray")
    Direction[] crossed$getNativeFacingArray();
}
