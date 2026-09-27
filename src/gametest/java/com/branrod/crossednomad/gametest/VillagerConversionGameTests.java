package com.branrod.crossednomad.gametest;

import java.util.List;

import com.branrod.crossednomad.config.ConfigManager;
import com.branrod.crossednomad.entity.ScatteredCrossedEntity;
import com.branrod.crossednomad.registry.ModEntities;

import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.Blocks;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.test.AfterBatch;
import net.minecraft.test.BeforeBatch;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.world.Difficulty;
import net.minecraft.world.GameMode;
import net.minecraft.world.GameRules;

public final class VillagerConversionGameTests implements FabricGameTest {
	private static BatchIsolation realPathIsolation;
	private static BatchIsolation mobSpawningSuppressionIsolation;
	private static BatchIsolation peacefulSuppressionIsolation;

	@BeforeBatch(batchId = "villager_conversion_real_path")
	public void prepareRealConversionEnvironment(ServerWorld world) {
		realPathIsolation = captureAndNormalizeEnvironment(world);
	}

	@AfterBatch(batchId = "villager_conversion_real_path")
	public static void restoreRealConversionEnvironment(ServerWorld world) {
		restoreEnvironment(world, realPathIsolation);
		realPathIsolation = null;
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "villager_conversion_real_path", tickLimit = 350)
	public void crossedKillSchedulesAndSpawnsConvertedVillager(TestContext context) {
		prepareFloor(context);
		BlockPos deathPos = new BlockPos(4, 2, 4);
		var attacker = context.spawnEntity(ModEntities.SCATTERED_CROSSED, new BlockPos(2, 2, 4));
		attacker.setAiDisabled(true);
		VillagerEntity villager = context.spawnEntity(EntityType.VILLAGER, deathPos);
		var observer = context.createMockPlayer(GameMode.SURVIVAL);
		long deathTick = context.getWorld().getTime();
		BlockPos observerPos = context.getAbsolutePos(deathPos.east(2));
		observer.refreshPositionAndAngles(
				observerPos.getX() + 0.5D,
				observerPos.getY(),
				observerPos.getZ() + 0.5D,
				0.0F,
				0.0F);
		observer.setInvulnerable(true);

		context.assertTrue(killWithGuaranteedConversion(context, villager, attacker),
				"fixture Crossed damage must be accepted by the villager");
		context.assertTrue(!villager.isAlive(), "fixture must exercise the real villager death event");
		attacker.discard();

		context.runAtEveryTick(() -> {
			List<ScatteredCrossedEntity> convertedNearby = nearbyConvertedCandidates(context, deathPos);
			for (ScatteredCrossedEntity converted : convertedNearby) {
				if (converted.getMaxHealth() > 12.0001F) {
					continue;
				}
				context.assertTrue(context.getWorld().getTime() - deathTick >= 100L,
						"real death-event conversion must honor the configured minimum delayed-spawn window");
				converted.discard();
				observer.discard();
				context.complete();
				return;
			}
		});
	}

	@BeforeBatch(batchId = "villager_conversion_suppression")
	public void prepareMobSpawningSuppressionEnvironment(ServerWorld world) {
		mobSpawningSuppressionIsolation = captureAndNormalizeEnvironment(world);
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "villager_conversion_suppression", tickLimit = 300)
	public void disabledMobSpawningSuppressesPendingConvertedVillager(TestContext context) {
		prepareFloor(context);
		BlockPos deathPos = new BlockPos(4, 2, 4);
		var attacker = context.spawnEntity(ModEntities.SCATTERED_CROSSED, new BlockPos(2, 2, 4));
		attacker.setAiDisabled(true);
		VillagerEntity villager = context.spawnEntity(EntityType.VILLAGER, deathPos);

		context.assertTrue(killWithGuaranteedConversion(context, villager, attacker),
				"fixture Crossed damage must schedule a pending conversion before suppression");
		attacker.discard();
		var rule = context.getWorld().getGameRules().get(GameRules.DO_MOB_SPAWNING);
		rule.set(false, context.getWorld().getServer());

		context.runAtTick(230L, () -> {
			context.assertTrue(nearbyConvertedCandidates(context, deathPos).isEmpty(),
					"a due pending conversion must be discarded while doMobSpawning is false");
			restoreRules(context.getWorld(), mobSpawningSuppressionIsolation);
			context.complete();
		});
	}

	@AfterBatch(batchId = "villager_conversion_suppression")
	public static void restoreMobSpawningAfterSuppressionBatch(ServerWorld world) {
		restoreEnvironment(world, mobSpawningSuppressionIsolation);
		mobSpawningSuppressionIsolation = null;
	}

	@BeforeBatch(batchId = "villager_conversion_peaceful_suppression")
	public void preparePeacefulSuppressionEnvironment(ServerWorld world) {
		peacefulSuppressionIsolation = captureAndNormalizeEnvironment(world);
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "villager_conversion_peaceful_suppression", tickLimit = 300)
	public void peacefulSuppressesAlreadyPendingConvertedVillager(TestContext context) {
		prepareFloor(context);
		BlockPos deathPos = new BlockPos(4, 2, 4);
		var attacker = context.spawnEntity(ModEntities.SCATTERED_CROSSED, new BlockPos(2, 2, 4));
		attacker.setAiDisabled(true);
		VillagerEntity villager = context.spawnEntity(EntityType.VILLAGER, deathPos);

		context.assertTrue(killWithGuaranteedConversion(context, villager, attacker),
				"fixture must schedule conversion before entering Peaceful");
		attacker.discard();
		context.getWorld().getServer().setDifficulty(Difficulty.PEACEFUL, true);

		context.runAtTick(230L, () -> {
			context.assertTrue(nearbyConvertedCandidates(context, deathPos).isEmpty(),
					"a due pending conversion must be discarded after difficulty becomes Peaceful");
			restoreRules(context.getWorld(), peacefulSuppressionIsolation);
			context.complete();
		});
	}

	@AfterBatch(batchId = "villager_conversion_peaceful_suppression")
	public static void restorePeacefulSuppressionBatch(ServerWorld world) {
		restoreEnvironment(world, peacefulSuppressionIsolation);
		peacefulSuppressionIsolation = null;
	}

	private static boolean killWithGuaranteedConversion(
			TestContext context,
			VillagerEntity villager,
			ScatteredCrossedEntity attacker) {
		var targeting = ConfigManager.get().targeting;
		boolean oldEnabled = targeting.villagerConversionEnabled;
		double oldChance = targeting.villagerConversionChanceScattered;
		try {
			targeting.villagerConversionEnabled = true;
			targeting.villagerConversionChanceScattered = 1.0D;
			return villager.damage(context.getWorld().getDamageSources().mobAttack(attacker), 1000.0F);
		} finally {
			targeting.villagerConversionEnabled = oldEnabled;
			targeting.villagerConversionChanceScattered = oldChance;
		}
	}

	private static List<ScatteredCrossedEntity> nearbyConvertedCandidates(TestContext context, BlockPos deathPos) {
		BlockPos absolute = context.getAbsolutePos(deathPos);
		return context.getWorld().getEntitiesByClass(
				ScatteredCrossedEntity.class,
				new Box(absolute).expand(5.0D),
				Entity::isAlive);
	}

	private static BatchIsolation captureAndNormalizeEnvironment(ServerWorld world) {
		BatchIsolation snapshot = new BatchIsolation(
				world.getGameRules().getBoolean(GameRules.DO_MOB_SPAWNING),
				world.getDifficulty(),
				VillageWarningEvidenceIsolation.capture(world),
				VillageWarningEvidenceIsolation.captureVillagerConversions(world));
		world.getServer().setDifficulty(Difficulty.NORMAL, true);
		world.getGameRules().get(GameRules.DO_MOB_SPAWNING).set(true, world.getServer());
		return snapshot;
	}

	private static void restoreEnvironment(ServerWorld world, BatchIsolation snapshot) {
		if (snapshot == null) {
			return;
		}
		restoreRules(world, snapshot);
		snapshot.pendingConversions().restore(world);
		snapshot.evidence().restore(world);
	}

	private static void restoreRules(ServerWorld world, BatchIsolation snapshot) {
		if (snapshot == null) {
			return;
		}
		world.getGameRules().get(GameRules.DO_MOB_SPAWNING).set(snapshot.mobSpawning(), world.getServer());
		world.getServer().setDifficulty(snapshot.difficulty(), true);
	}

	private record BatchIsolation(
			boolean mobSpawning,
			Difficulty difficulty,
			VillageWarningEvidenceIsolation.Snapshot evidence,
			VillageWarningEvidenceIsolation.ConversionSnapshot pendingConversions) {
	}

	private static void prepareFloor(TestContext context) {
		for (int x = 0; x <= 7; x++) {
			for (int z = 0; z <= 7; z++) {
				context.setBlockState(new BlockPos(x, 1, z), Blocks.STONE);
			}
		}
	}
}
