package com.branrod.crossednomad.mixin;

import com.branrod.crossednomad.entity.ai.VillagerFleeCrossedGoal;

import net.minecraft.entity.EntityType;
import net.minecraft.entity.passive.MerchantEntity;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.world.World;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(VillagerEntity.class)
public abstract class VillagerEntityMixin extends MerchantEntity {
	@Unique
	private boolean crossedNomad$addedFearGoal;

	protected VillagerEntityMixin(EntityType<? extends MerchantEntity> entityType, World world) {
		super(entityType, world);
	}

	@Inject(method = "<init>", at = @At("RETURN"))
	private void crossedNomad$ensureFearGoal(CallbackInfo ci) {
		if (this.crossedNomad$addedFearGoal) {
			return;
		}

		this.crossedNomad$addedFearGoal = true;
		this.goalSelector.add(0, new VillagerFleeCrossedGoal((VillagerEntity) (Object) this));
	}
}
