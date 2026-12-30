package com.branrod.crossednomad.mixin;

import java.util.function.Consumer;

import com.branrod.crossednomad.entity.Crossed;
import com.branrod.crossednomad.population.PopulationDirector;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.item.ItemStack;
import net.minecraft.loot.LootTable;
import net.minecraft.loot.context.LootContextParameterSet;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Keep vanilla loot generation (including doMobLoot), only diverting edible meat from the hunter's own hunt. */
@Mixin(LivingEntity.class)
abstract class HuntedMeatMixin {
	@WrapOperation(method = "dropLoot", at = @At(value = "INVOKE", target = "Lnet/minecraft/loot/LootTable;generateLoot(Lnet/minecraft/loot/context/LootContextParameterSet;JLjava/util/function/Consumer;)V"))
	private void crossedNomad$harvestHuntedMeat(LootTable table, LootContextParameterSet context, long seed,
			Consumer<ItemStack> drop, Operation<Void> original, DamageSource source, boolean causedByPlayer) {
		if (source.getAttacker() instanceof Crossed hunter && hunter.isFoodKill((LivingEntity)(Object) this)) {
			Consumer<ItemStack> harvest = stack -> {
				PopulationDirector.harvestMeat(hunter, stack);
				if (!stack.isEmpty()) { drop.accept(stack); }
			};
			original.call(table, context, seed, harvest);
		} else {
			original.call(table, context, seed, drop);
		}
	}
}
