package com.branrod.crossednomad.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import com.branrod.crossednomad.village.VillageFate;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;

import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.structure.pool.StructurePool;
import net.minecraft.structure.pool.StructurePoolBasedGenerator;
import net.minecraft.structure.pool.StructurePoolElement;
import net.minecraft.util.math.random.Random;

/** Chooses, when a village is first laid out, whether it is still lived in. */
@Mixin(StructurePoolBasedGenerator.class)
abstract class StructurePoolBasedGeneratorMixin {
	@WrapOperation(
			method = "generate(Lnet/minecraft/world/gen/structure/Structure$Context;Lnet/minecraft/registry/entry/RegistryEntry;Ljava/util/Optional;ILnet/minecraft/util/math/BlockPos;ZLjava/util/Optional;ILnet/minecraft/structure/pool/alias/StructurePoolAliasLookup;Lnet/minecraft/world/gen/structure/DimensionPadding;Lnet/minecraft/structure/StructureLiquidSettings;)Ljava/util/Optional;",
			at = @At(value = "INVOKE", target = "Lnet/minecraft/structure/pool/StructurePool;getRandomElement(Lnet/minecraft/util/math/random/Random;)Lnet/minecraft/structure/pool/StructurePoolElement;"))
	private static StructurePoolElement crossednomad$decideVillageFate(StructurePool pool, Random random,
			Operation<StructurePoolElement> original, @Local(argsOnly = true) RegistryEntry<StructurePool> startPool) {
		return VillageFate.chooseCentre(startPool, pool, random, original.call(pool, random));
	}
}
