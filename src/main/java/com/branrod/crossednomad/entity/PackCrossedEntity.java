package com.branrod.crossednomad.entity;

import com.branrod.crossednomad.pressure.PressureSettings;
import com.branrod.crossednomad.util.CrossedBlockBreakHelper.BreakTier;

import net.minecraft.entity.EntityType;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.attribute.DefaultAttributeContainer;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.item.Items;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.LocalDifficulty;
import net.minecraft.world.World;

public class PackCrossedEntity extends Crossed {
	public PackCrossedEntity(EntityType<? extends Crossed> entityType, World world) {
		super(entityType, world, 7);
	}

	@Override
	public CrossedArchetype getArchetype() {
		return CrossedArchetype.PACK;
	}

	public static DefaultAttributeContainer.Builder createAttributes() {
		return createCrossedAttributes(18.0D, 3.5D, 0.27D, 1.0D, 24.0D);
	}

	@Override
	protected int getPassiveTargetChance() {
		return 8;
	}

	@Override
	public float getVillagerConversionChance() {
		return (float) (this.isHuntLeader()
				? PressureSettings.getVillagerConversionChanceHuntLeader()
				: PressureSettings.getVillagerConversionChancePack());
	}

	@Override
	public int getLastKnownSearchRadius() {
		return this.isHuntLeader() ? 18 : 10;
	}

	@Override
	protected int getMinLastKnownSearchTicks() {
		return 400;
	}

	@Override
	protected int getMaxLastKnownSearchTicks() {
		return 800;
	}

	@Override
	public int getBlockBreakTicks(BreakTier tier) {
		return 80;
	}

	@Override
	public int getBlockBreakWarmupTicks() {
		return 70;
	}

	@Override
	public int getUrgentBlockBreakWarmupTicks() {
		return 25;
	}

	@Override
	public float getBlockBreakAttemptChance() {
		return 0.8F;
	}

	@Override
	public int getBreachCoordinationRange() {
		return 6;
	}

	@Override
	public float getBreachCoordinationChance() {
		return 0.65F;
	}

	@Override
	protected void initEquipment(Random random, LocalDifficulty localDifficulty) {
		equipMainHand(
				random,
				0.03F,
				gear(Items.STONE_SWORD, 0.24F),
				gear(Items.STONE_AXE, 0.44F),
				gear(Items.STONE_PICKAXE, 0.56F),
				gear(Items.STONE_SHOVEL, 0.64F),
				gear(Items.IRON_SHOVEL, 0.70F),
				gear(Items.IRON_PICKAXE, 0.75F),
				gear(Items.IRON_SWORD, 0.80F),
				gear(Items.IRON_AXE, 0.84F));
		equipOffHand(random, Items.SHIELD, 0.10F, 0.018F);
		equipLeatherArmor(random, 0.16F, 0.14F, 0.11F, 0.12F, 0.022F);
		equipChainArmor(random, 0.06F, 0.05F, 0.04F, 0.05F, 0.018F);
	}

	@Override
	protected void onCrewRoleAssigned(CrewRole role) {
		Random random = this.getRandom();
		switch (role) {
			case LEADER -> {
				var health = this.getAttributeInstance(EntityAttributes.GENERIC_MAX_HEALTH);
				if (health != null) {
					health.setBaseValue(health.getBaseValue() + 5.0D);
					this.setHealth(this.getMaxHealth());
				}
				this.equipStack(EquipmentSlot.MAINHAND, damagedStack(Items.STONE_SWORD, random));
				this.equipStack(EquipmentSlot.HEAD, damagedStack(Items.LEATHER_HELMET, random));
			}
			case RANGED -> {
				if (PressureSettings.isRangedCrossedEnabled()) {
					this.equipStack(EquipmentSlot.MAINHAND, damagedStack(Items.BOW, random));
					setRangedShotsRemaining(random.nextBetween(4, 6));
				}
			}
			case SCOUT -> {
				var speed = this.getAttributeInstance(EntityAttributes.GENERIC_MOVEMENT_SPEED);
				if (speed != null) {
					speed.setBaseValue(speed.getBaseValue() + 0.015D);
				}
			}
			case GUARD -> equipOffHand(random, Items.SHIELD, 0.45F, 0.01F);
			default -> {
			}
		}
	}
}
