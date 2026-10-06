package com.branrod.crossednomad.gametest;

import com.branrod.crossednomad.entity.Crossed;
import com.branrod.crossednomad.entity.HunterCrossedEntity;
import com.branrod.crossednomad.entity.NamedCrewCrossedEntity;
import com.branrod.crossednomad.entity.PackCrossedEntity;
import com.branrod.crossednomad.entity.ScatteredCrossedEntity;
import com.branrod.crossednomad.registry.ModEntities;

import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.attribute.EntityAttributeInstance;
import net.minecraft.entity.attribute.EntityAttributeModifier;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.registry.Registries;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.Identifier;

/**
 * Save-compatibility proof for the ZombieEntity -> HostileEntity base migration.
 *
 * <p>The fixture starts from a real persisted Crossed so MobEntity/LivingEntity
 * state uses the exact runtime NBT shape, then adds the zombie-only fields and
 * persistent attribute modifiers that existed in pre-migration saves. Loading is
 * deliberately performed through EntityType.loadEntityWithPassengers rather than
 * calling Crossed.readCustomDataFromNbt directly.</p>
 */
public final class CrossedBaseMigrationSaveCompatGameTests implements FabricGameTest {
	private static final Identifier LEGACY_ZOMBIE_RANDOM_SPAWN_BONUS =
			Identifier.ofVanilla("zombie_random_spawn_bonus");
	private static final Identifier LEGACY_LEADER_ZOMBIE_BONUS =
			Identifier.ofVanilla("leader_zombie_bonus");
	private static final Identifier LEGACY_RANDOM_SPAWN_BONUS =
			Identifier.ofVanilla("random_spawn_bonus");
	private static final Identifier SURVIVING_ATTRIBUTE_MODIFIER =
			Identifier.of("crossed_nomad", "save_compat_surviving_modifier");

	private static final float SAVED_HEALTH = 7.5F;
	private static final int SAVED_RANGED_SHOTS = 3;
	private static final int SAVED_COHESION = 63;

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "base_migration_save_scattered")
	public void legacyScatteredCrossedSaveLoadsAfterBaseMigration(TestContext context) {
		assertLegacySaveLoads(
				context,
				ModEntities.SCATTERED_CROSSED,
				ScatteredCrossedEntity.class,
				"crossed_nomad:scattered_crossed",
				false);
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "base_migration_save_pack")
	public void legacyPackCrossedSaveLoadsAfterBaseMigration(TestContext context) {
		assertLegacySaveLoads(
				context,
				ModEntities.PACK_CROSSED,
				PackCrossedEntity.class,
				"crossed_nomad:pack_crossed",
				false);
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "base_migration_save_hunter")
	public void legacyHunterCrossedSaveLoadsAfterBaseMigration(TestContext context) {
		assertLegacySaveLoads(
				context,
				ModEntities.HUNTER_CROSSED,
				HunterCrossedEntity.class,
				"crossed_nomad:hunter_crossed",
				false);
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "base_migration_save_named")
	public void legacyNamedCrewCrossedSaveLoadsAndRoundTripsAfterBaseMigration(TestContext context) {
		assertLegacySaveLoads(
				context,
				ModEntities.NAMED_CREW_CROSSED,
				NamedCrewCrossedEntity.class,
				"crossed_nomad:named_crew_crossed",
				true);
	}

	private static void assertLegacySaveLoads(
			TestContext context,
			EntityType<? extends Crossed> type,
			Class<? extends Crossed> expectedClass,
			String expectedId,
			boolean verifyRoundTrip) {
		Crossed source = type.create(context.getWorld());
		context.assertTrue(source != null, "fixture must create " + expectedId);

		source.setAiDisabled(true);
		source.setPersistent();
		source.setCanPickUpLoot(true);
		source.equipStack(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_AXE));
		source.equipStack(EquipmentSlot.HEAD, new ItemStack(Items.CHAINMAIL_HELMET));
		source.setEquipmentDropChance(EquipmentSlot.MAINHAND, 0.37F);
		source.setEquipmentDropChance(EquipmentSlot.HEAD, 0.23F);
		source.setRangedShotsRemaining(SAVED_RANGED_SHOTS);
		source.setPersistedCohesionValue(SAVED_COHESION);
		source.refreshBuildBlockBudget();

		installLegacyZombieAttributeModifiers(context, source);
		installSurvivingAttributeModifier(context, source);
		source.setHealth(SAVED_HEALTH);

		int expectedBuildBlocks = Math.max(0, source.getMaxBuildBlocks() - 1);
		NbtCompound legacyNbt = new NbtCompound();
		context.assertTrue(source.saveNbt(legacyNbt), "fixture must serialize " + expectedId);
		legacyNbt.putInt("BuildBlocksAvailable", expectedBuildBlocks);
		legacyNbt.putInt("RangedShotsRemaining", SAVED_RANGED_SHOTS);
		legacyNbt.putInt("CohesionValue", SAVED_COHESION);

		// ZombieEntity-only fields emitted by the old superclass.
		legacyNbt.putBoolean("IsBaby", true);
		legacyNbt.putBoolean("CanBreakDoors", true);
		legacyNbt.putInt("InWaterTime", 700);
		legacyNbt.putInt("DrownedConversionTime", 200);

		Crossed loaded = loadCrossed(context, legacyNbt, type, expectedClass, expectedId);
		assertRepresentativeState(context, loaded, expectedBuildBlocks, expectedId);
		assertLegacyZombieModifiersStripped(context, loaded, expectedId);

		NbtCompound cleanNbt = new NbtCompound();
		context.assertTrue(loaded.saveNbt(cleanNbt), "loaded " + expectedId + " must serialize cleanly");
		assertZombieOnlyFieldsAbsent(context, cleanNbt, expectedId);

		if (verifyRoundTrip) {
			Crossed reloaded = loadCrossed(context, cleanNbt, type, expectedClass, expectedId);
			assertRepresentativeState(context, reloaded, expectedBuildBlocks, expectedId + " round trip");
			assertLegacyZombieModifiersStripped(context, reloaded, expectedId + " round trip");
			NbtCompound secondGeneration = new NbtCompound();
			context.assertTrue(reloaded.saveNbt(secondGeneration), "round-tripped " + expectedId + " must serialize");
			assertZombieOnlyFieldsAbsent(context, secondGeneration, expectedId + " round trip");
		}

		context.complete();
	}

	private static Crossed loadCrossed(
			TestContext context,
			NbtCompound nbt,
			EntityType<? extends Crossed> expectedType,
			Class<? extends Crossed> expectedClass,
			String expectedId) {
		Entity loadedEntity = EntityType.loadEntityWithPassengers(nbt, context.getWorld(), entity -> entity);
		context.assertTrue(loadedEntity != null, "EntityType loader must restore " + expectedId);
		context.assertTrue(expectedClass.isInstance(loadedEntity),
				"legacy " + expectedId + " must restore as " + expectedClass.getSimpleName()
						+ ", got " + loadedEntity.getClass().getName());
		context.assertTrue(loadedEntity instanceof Crossed, "legacy " + expectedId + " must remain a Crossed");

		Crossed loaded = (Crossed) loadedEntity;
		context.assertTrue(loaded.getType() == expectedType, "legacy " + expectedId + " must retain its registered EntityType");
		Identifier actualId = Registries.ENTITY_TYPE.getId(loaded.getType());
		context.assertEquals(actualId.toString(), expectedId, "legacy Crossed entity id must remain stable");
		return loaded;
	}

	private static void assertRepresentativeState(
			TestContext context,
			Crossed loaded,
			int expectedBuildBlocks,
			String label) {
		context.assertTrue(!loaded.isBaby(), label + " must ignore legacy IsBaby=true");
		context.assertTrue(Math.abs(loaded.getHealth() - SAVED_HEALTH) < 0.001F,
				label + " must retain saved health");
		context.assertTrue(loaded.isPersistent(), label + " must retain Mob persistence state");
		context.assertTrue(loaded.canPickUpLoot(), label + " must retain Mob loot-pickup state");
		context.assertTrue(loaded.getMainHandStack().isOf(Items.IRON_AXE), label + " must retain main-hand equipment");
		context.assertTrue(loaded.getEquippedStack(EquipmentSlot.HEAD).isOf(Items.CHAINMAIL_HELMET),
				label + " must retain armor equipment");
		context.assertEquals(loaded.getBuildBlocksAvailable(), expectedBuildBlocks,
				label + " must retain Crossed build-budget state");
		context.assertEquals(loaded.getRangedShotsRemaining(), SAVED_RANGED_SHOTS,
				label + " must retain Crossed ranged-ammo state");
		context.assertEquals(loaded.getCohesionValue(), SAVED_COHESION,
				label + " must retain Crossed cohesion state");

		EntityAttributeInstance movementSpeed = loaded.getAttributeInstance(EntityAttributes.GENERIC_MOVEMENT_SPEED);
		context.assertTrue(movementSpeed != null && movementSpeed.hasModifier(SURVIVING_ATTRIBUTE_MODIFIER),
				label + " must retain non-zombie persistent attribute modifiers");
		EntityAttributeInstance followRange = loaded.getAttributeInstance(EntityAttributes.GENERIC_FOLLOW_RANGE);
		context.assertTrue(followRange != null && followRange.hasModifier(LEGACY_RANDOM_SPAWN_BONUS),
				label + " must retain MobEntity's generic random_spawn_bonus on follow range");
	}

	private static void installLegacyZombieAttributeModifiers(TestContext context, Crossed source) {
		EntityAttributeInstance followRange = source.getAttributeInstance(EntityAttributes.GENERIC_FOLLOW_RANGE);
		EntityAttributeInstance maxHealth = source.getAttributeInstance(EntityAttributes.GENERIC_MAX_HEALTH);
		EntityAttributeInstance knockback = source.getAttributeInstance(EntityAttributes.GENERIC_KNOCKBACK_RESISTANCE);
		context.assertTrue(followRange != null && maxHealth != null && knockback != null,
				"fixture requires the vanilla living attributes used by legacy zombie modifiers");

		// MobEntity owns this ID on follow range. The legacy ZombieEntity reused the
		// same ID for a zombie-only knockback modifier; migration must distinguish
		// them by attribute rather than deleting the generic Mob modifier globally.
		followRange.addPersistentModifier(new EntityAttributeModifier(
				LEGACY_RANDOM_SPAWN_BONUS,
				0.02D,
				EntityAttributeModifier.Operation.ADD_MULTIPLIED_BASE));
		followRange.addPersistentModifier(new EntityAttributeModifier(
				LEGACY_ZOMBIE_RANDOM_SPAWN_BONUS,
				0.35D,
				EntityAttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
		maxHealth.addPersistentModifier(new EntityAttributeModifier(
				LEGACY_LEADER_ZOMBIE_BONUS,
				0.50D,
				EntityAttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
		knockback.addPersistentModifier(new EntityAttributeModifier(
				LEGACY_RANDOM_SPAWN_BONUS,
				0.04D,
				EntityAttributeModifier.Operation.ADD_VALUE));
	}

	private static void installSurvivingAttributeModifier(TestContext context, Crossed source) {
		EntityAttributeInstance movementSpeed = source.getAttributeInstance(EntityAttributes.GENERIC_MOVEMENT_SPEED);
		context.assertTrue(movementSpeed != null, "fixture requires movement speed attribute");
		movementSpeed.addPersistentModifier(new EntityAttributeModifier(
				SURVIVING_ATTRIBUTE_MODIFIER,
				0.01D,
				EntityAttributeModifier.Operation.ADD_VALUE));
	}

	private static void assertLegacyZombieModifiersStripped(TestContext context, Crossed loaded, String label) {
		EntityAttributeInstance followRange = loaded.getAttributeInstance(EntityAttributes.GENERIC_FOLLOW_RANGE);
		EntityAttributeInstance maxHealth = loaded.getAttributeInstance(EntityAttributes.GENERIC_MAX_HEALTH);
		EntityAttributeInstance knockback = loaded.getAttributeInstance(EntityAttributes.GENERIC_KNOCKBACK_RESISTANCE);
		context.assertTrue(followRange != null && !followRange.hasModifier(LEGACY_ZOMBIE_RANDOM_SPAWN_BONUS),
				label + " must strip legacy zombie follow-range modifier");
		context.assertTrue(maxHealth != null && !maxHealth.hasModifier(LEGACY_LEADER_ZOMBIE_BONUS),
				label + " must strip legacy leader-zombie max-health modifier");
		context.assertTrue(knockback != null && !knockback.hasModifier(LEGACY_RANDOM_SPAWN_BONUS),
				label + " must strip legacy zombie knockback modifier");
	}

	private static void assertZombieOnlyFieldsAbsent(TestContext context, NbtCompound nbt, String label) {
		context.assertTrue(!nbt.contains("IsBaby"), label + " must not re-emit IsBaby");
		context.assertTrue(!nbt.contains("CanBreakDoors"), label + " must not re-emit CanBreakDoors");
		context.assertTrue(!nbt.contains("InWaterTime"), label + " must not re-emit InWaterTime");
		context.assertTrue(!nbt.contains("DrownedConversionTime"), label + " must not re-emit DrownedConversionTime");
	}
}
