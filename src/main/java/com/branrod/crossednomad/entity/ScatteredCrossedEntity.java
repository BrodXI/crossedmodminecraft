package com.branrod.crossednomad.entity;

import com.branrod.crossednomad.util.CrossedBlockBreakHelper.BreakTier;

import net.minecraft.entity.EntityType;
import net.minecraft.entity.attribute.DefaultAttributeContainer;
import net.minecraft.entity.mob.ZombieEntity;
import net.minecraft.item.Items;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.LocalDifficulty;
import net.minecraft.world.World;

public class ScatteredCrossedEntity extends AbstractCrossedEntity {
	public ScatteredCrossedEntity(EntityType<? extends ZombieEntity> entityType, World world) {
		super(entityType, world, 6);
	}

	public static DefaultAttributeContainer.Builder createAttributes() {
		return createCrossedAttributes(16.0D, 3.0D, 0.26D, 0.0D, 16.0D);
	}

	@Override
	public BreakTier getMaxBreakTier() {
		return BreakTier.MEDIUM;
	}

	@Override
	public int getBlockBreakTicks(BreakTier tier) {
		return 110;
	}

	@Override
	public int getBlockBreakWarmupTicks() {
		return 90;
	}

	@Override
	public int getUrgentBlockBreakWarmupTicks() {
		return 35;
	}

	@Override
	public float getBlockBreakAttemptChance() {
		return 0.35F;
	}

	@Override
	public int getBreachScanForwardRange() {
		return 1;
	}

	@Override
	public int getBreachScanHeight() {
		return 2;
	}

	@Override
	public int getBreachCoordinationRange() {
		return 2;
	}

	@Override
	public float getBreachCoordinationChance() {
		return 0.15F;
	}

	@Override
	protected void initEquipment(Random random, LocalDifficulty localDifficulty) {
		equipMainHand(
				random,
				0.035F,
				gear(Items.STICK, 0.16F),
				gear(Items.WOODEN_SHOVEL, 0.23F),
				gear(Items.WOODEN_AXE, 0.30F),
				gear(Items.WOODEN_SWORD, 0.38F),
				gear(Items.STONE_SHOVEL, 0.44F),
				gear(Items.STONE_PICKAXE, 0.50F),
				gear(Items.STONE_SWORD, 0.56F),
				gear(Items.STONE_AXE, 0.60F));
		equipLeatherArmor(random, 0.05F, 0.04F, 0.03F, 0.04F, 0.025F);
	}
}
