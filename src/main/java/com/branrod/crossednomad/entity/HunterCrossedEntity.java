package com.branrod.crossednomad.entity;

import com.branrod.crossednomad.pressure.ActivitySign;
import com.branrod.crossednomad.pressure.ActivitySignManager;
import com.branrod.crossednomad.pressure.PressureSettings;
import com.branrod.crossednomad.util.CrossedBlockBreakHelper.BreakTier;

import net.minecraft.entity.EntityType;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.attribute.DefaultAttributeContainer;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Items;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.LocalDifficulty;
import net.minecraft.world.World;

public class HunterCrossedEntity extends Crossed {
	public HunterCrossedEntity(EntityType<? extends Crossed> entityType, World world) {
		super(entityType, world, 10);
	}

	public static DefaultAttributeContainer.Builder createAttributes() {
		return createCrossedAttributes(24.0D, 5.0D, 0.29D, 3.0D, 40.0D);
	}

	@Override
	public CrossedArchetype getArchetype() {
		return CrossedArchetype.HUNTER;
	}


	public double getActivityInvestigationSpeed() {
		return 1.08D;
	}

	@Override
	public float getVillagerConversionChance() {
		return (float) (this.isHuntLeader()
				? PressureSettings.getVillagerConversionChanceHuntLeader()
				: PressureSettings.getVillagerConversionChanceHunter());
	}

	@Override
	public int getLastKnownSearchRadius() {
		return this.isHuntLeader() ? 18 : 16;
	}

	@Override
	protected int getMinLastKnownSearchTicks() {
		return 900;
	}

	@Override
	protected int getMaxLastKnownSearchTicks() {
		return 1800;
	}

	@Override
	public void tick() {
		super.tick();

		if (PressureSettings.isActivitySignsEnabled() && !this.getWorld().isClient() && this.age % 40 == 0 && this.getWorld() instanceof ServerWorld world) {
			LivingEntity target = this.getTarget();

			// getTarget() already performed the exact fresh assigned-player V2 admission.
			// Reuse that proof here instead of immediately raycasting the same player again;
			// raid and non-assigned targets retain the visibility-cache check.
			if (target instanceof PlayerEntity player
					&& (this.requiresFreshAssignedPlayerObservation(player)
							|| this.getVisibilityCache().canSee(player))) {
				ActivitySignManager.recordSign(world, player.getBlockPos(), ActivitySign.Type.TRACE, 5.5D, player.getUuid());
			}
		}
	}

	@Override
	protected double getMeleeSpeed() {
		return 1.12D;
	}

	@Override
	protected double getOpenGroundSprintPursuitSpeed() {
		// Hunters share the Named open-ground sprint-pacing requirement. Their lower
		// base movement attribute needs a slightly higher navigation multiplier.
		return 1.30D;
	}

	@Override
	protected int getPlayerTargetChance() {
		return 5;
	}

	@Override
	protected int getPassiveTargetChance() {
		return 5;
	}

	@Override
	public BreakTier getMaxBreakTier() {
		return BreakTier.MEDIUM;
	}

	@Override
	public int getBlockBreakTicks(BreakTier tier) {
		return 60;
	}

	@Override
	public int getBlockBreakWarmupTicks() {
		return 42;
	}

	@Override
	public int getUrgentBlockBreakWarmupTicks() {
		return 14;
	}

	@Override
	public boolean canOpenCrossedDoors() {
		return true;
	}

	@Override
	public boolean canBuildToReach() {
		return true;
	}

	@Override
	public int getBuildBlockTicks() {
		return 4;
	}

	@Override
	public int getBreachScanSideRange() {
		return 2;
	}

	@Override
	public int getBreachScanForwardRange() {
		return 3;
	}

	@Override
	public int getBreachCoordinationRange() {
		return 7;
	}

	@Override
	public float getBreachCoordinationChance() {
		return 0.8F;
	}

	@Override
	protected void initEquipment(Random random, LocalDifficulty localDifficulty) {
		equipMainHand(
				random,
				0.022F,
				gear(Items.IRON_SWORD, 0.34F),
				gear(Items.IRON_AXE, 0.64F),
				gear(Items.CROSSBOW, 0.82F));
		if (isHoldingRangedWeapon()) {
			setRangedShotsRemaining(random.nextBetween(4, 8));
		}

		equipOffHand(random, Items.SHIELD, 0.26F, 0.014F);
		equipChainArmor(random, 0.24F, 0.22F, 0.18F, 0.20F, 0.016F);
		equipIronArmor(random, 0.10F, 0.09F, 0.07F, 0.08F, 0.012F);
	}

	@Override
	protected void onCrewRoleAssigned(CrewRole role) {
		Random random = this.getRandom();
		switch (role) {
			case LEADER -> {
				var health = this.getAttributeInstance(EntityAttributes.GENERIC_MAX_HEALTH);
				if (health != null) {
					health.setBaseValue(health.getBaseValue() + 6.0D);
					this.setHealth(this.getMaxHealth());
				}
				this.equipStack(EquipmentSlot.MAINHAND, damagedStack(Items.IRON_SWORD, random));
				this.equipStack(EquipmentSlot.HEAD, damagedStack(Items.CHAINMAIL_HELMET, random));
			}
			case RANGED -> {
				if (PressureSettings.isRangedCrossedEnabled()) {
					this.equipStack(EquipmentSlot.MAINHAND, damagedStack(Items.CROSSBOW, random));
					setRangedShotsRemaining(random.nextBetween(8, 12));
				}
			}
			case SCOUT -> {
				var speed = this.getAttributeInstance(EntityAttributes.GENERIC_MOVEMENT_SPEED);
				if (speed != null) {
					speed.setBaseValue(speed.getBaseValue() + 0.015D);
				}
			}
			case GUARD -> equipOffHand(random, Items.SHIELD, 0.6F, 0.01F);
			default -> {
			}
		}
	}
}
