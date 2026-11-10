package com.branrod.crossednomad.entity;

import com.branrod.crossednomad.util.CrossedBlockBreakHelper.BreakTier;

import net.minecraft.entity.EntityType;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.attribute.DefaultAttributeContainer;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.LocalDifficulty;
import net.minecraft.world.World;

public class ScatteredCrossedEntity extends Crossed {
	public ScatteredCrossedEntity(EntityType<? extends Crossed> entityType, World world) {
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
		// Wilderness Scattered are the baseline threat: 45% empty-handed,
		// 35% stick, 20% wooden sword. No stone or iron weapon in this tier.
		// Vanilla zombies may spawn with iron weapons; remove that default first.
		for (EquipmentSlot slot : new EquipmentSlot[] {EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND,
				EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}) {
			this.equipStack(slot, ItemStack.EMPTY);
		}
		equipMainHand(
				random,
				0.035F,
				gear(Items.STICK, 0.35F),
				gear(Items.WOODEN_SWORD, 0.55F));
	}

	@Override
	protected void onCrewRoleAssigned(CrewRole role) {
		if (role == CrewRole.LEADER) {
			var health = this.getAttributeInstance(EntityAttributes.GENERIC_MAX_HEALTH);
			if (health != null) {
				health.setBaseValue(health.getBaseValue() + 4.0D);
				this.setHealth(this.getMaxHealth());
			}
			// A wilderness leader keeps its initial empty/stick/wood-sword roll.
			this.equipStack(EquipmentSlot.HEAD, damagedStack(Items.LEATHER_HELMET, this.getRandom()));
			this.setEquipmentDropChance(EquipmentSlot.HEAD, 0.02F);
		} else if (role == CrewRole.SCOUT) {
			var speed = this.getAttributeInstance(EntityAttributes.GENERIC_MOVEMENT_SPEED);
			if (speed != null) {
				speed.setBaseValue(speed.getBaseValue() + 0.015D);
			}
		}
	}
}
