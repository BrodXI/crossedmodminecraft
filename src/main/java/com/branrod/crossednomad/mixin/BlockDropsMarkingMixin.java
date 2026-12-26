package com.branrod.crossednomad.mixin;

import java.util.List;

import com.branrod.crossednomad.marking.BaseMarkings;

import net.minecraft.block.AbstractBlock;
import net.minecraft.block.BlockState;
import net.minecraft.item.ItemStack;
import net.minecraft.loot.context.LootContextParameterSet;
import net.minecraft.loot.context.LootContextParameters;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** The one method behind every block drop: hands, tools, explosions, pistons and lost support. */
@Mixin(AbstractBlock.AbstractBlockState.class)
public abstract class BlockDropsMarkingMixin {
	@Shadow
	protected abstract BlockState asBlockState();

	@Inject(method = "getDroppedStacks", at = @At("RETURN"), cancellable = true)
	private void crossedNomad$markDrops(LootContextParameterSet.Builder builder,
			CallbackInfoReturnable<List<ItemStack>> cir) {
		Vec3d origin = builder.getOptional(LootContextParameters.ORIGIN);
		if (origin != null && !cir.getReturnValue().isEmpty()) {
			cir.setReturnValue(BaseMarkings.markDrops(builder.getWorld(), BlockPos.ofFloored(origin),
					this.asBlockState(), cir.getReturnValue()));
		}
	}
}
