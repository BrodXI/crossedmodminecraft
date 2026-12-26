package com.branrod.crossednomad.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import com.branrod.crossednomad.village.VillageFate;

import net.minecraft.structure.StructureLiquidSettings;
import net.minecraft.structure.StructureTemplateManager;
import net.minecraft.structure.pool.SinglePoolElement;
import net.minecraft.util.BlockRotation;
import net.minecraft.util.math.BlockBox;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.StructureWorldAccess;
import net.minecraft.world.gen.StructureAccessor;
import net.minecraft.world.gen.chunk.ChunkGenerator;

/** Abandoned villages are held by Crossed, so the pieces that only place zombie villagers place nothing. */
@Mixin(SinglePoolElement.class)
abstract class SinglePoolElementMixin {
	@Inject(method = "generate", at = @At("HEAD"), cancellable = true)
	private void crossednomad$leaveOutZombieVillagers(StructureTemplateManager templates, StructureWorldAccess world,
			StructureAccessor structures, ChunkGenerator generator, BlockPos pos, BlockPos pivot, BlockRotation rotation,
			BlockBox box, Random random, StructureLiquidSettings liquids, boolean keepJigsaws, CallbackInfoReturnable<Boolean> cir) {
		if (VillageFate.isZombieVillagerPiece((SinglePoolElement) (Object) this)) {
			cir.setReturnValue(true);
		}
	}
}
