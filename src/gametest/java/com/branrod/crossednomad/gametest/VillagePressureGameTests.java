package com.branrod.crossednomad.gametest;

import java.lang.reflect.Field;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.branrod.crossednomad.pressure.ActivitySign;
import com.branrod.crossednomad.pressure.ActivitySignManager;
import com.branrod.crossednomad.pressure.DisturbanceManager;
import com.branrod.crossednomad.pressure.HeatManager;
import com.branrod.crossednomad.registry.ModEntities;
import com.branrod.crossednomad.village.VillagePressureManager;

import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.Blocks;
import net.minecraft.entity.EntityType;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.test.AfterBatch;
import net.minecraft.test.BeforeBatch;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.random.Random;

public final class VillagePressureGameTests implements FabricGameTest {
	private static VillageWarningEvidenceIsolation.Snapshot warningEvidenceBeforeBatch;
	private static VillageWarningEvidenceIsolation.Snapshot isolationEvidenceBeforeBatch;
	private static VillageWarningEvidenceIsolation.Snapshot exhaustedBudgetEvidenceBeforeBatch;

	@BeforeBatch(batchId = "village_warning_activity_sign")
	public void captureWarningEvidence(ServerWorld world) {
		warningEvidenceBeforeBatch = VillageWarningEvidenceIsolation.capture(world);
	}

	@AfterBatch(batchId = "village_warning_activity_sign")
	public void restoreWarningEvidence(ServerWorld world) {
		VillageWarningEvidenceIsolation.Snapshot snapshot = warningEvidenceBeforeBatch;
		warningEvidenceBeforeBatch = null;
		if (snapshot != null) {
			snapshot.restore(world);
		}
	}

	@BeforeBatch(batchId = "village_warning_isolation_roundtrip")
	public void captureIsolationEvidence(ServerWorld world) {
		isolationEvidenceBeforeBatch = VillageWarningEvidenceIsolation.capture(world);
	}

	@AfterBatch(batchId = "village_warning_isolation_roundtrip")
	public void restoreIsolationEvidence(ServerWorld world) {
		VillageWarningEvidenceIsolation.Snapshot snapshot = isolationEvidenceBeforeBatch;
		isolationEvidenceBeforeBatch = null;
		if (snapshot != null) {
			snapshot.restore(world);
		}
	}

	@BeforeBatch(batchId = "village_warning_exhausted_adjacent")
	public void captureExhaustedBudgetEvidence(ServerWorld world) {
		exhaustedBudgetEvidenceBeforeBatch = VillageWarningEvidenceIsolation.capture(world);
	}

	@AfterBatch(batchId = "village_warning_exhausted_adjacent")
	public void restoreExhaustedBudgetEvidence(ServerWorld world) {
		VillageWarningEvidenceIsolation.Snapshot snapshot = exhaustedBudgetEvidenceBeforeBatch;
		exhaustedBudgetEvidenceBeforeBatch = null;
		if (snapshot != null) {
			snapshot.restore(world);
		}
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "village_warning_activity_sign")
	public void bellWarningCreatesOneActivitySignWithoutHelperAmplification(TestContext context) {
		prepareFloor(context);
		BlockPos bellPos = new BlockPos(4, 2, 4);
		context.setBlockState(bellPos, Blocks.BELL);
		var villager = context.spawnEntity(EntityType.VILLAGER, new BlockPos(3, 2, 4));
		var threat = context.spawnEntity(ModEntities.PACK_CROSSED, new BlockPos(2, 2, 4));
		threat.setAiDisabled(true);

		VillagePressureManager.tryWarnFromVillager(villager, threat);

		List<ActivitySign> signs = ActivitySignManager.getNearbySigns(
				context.getWorld(),
				context.getAbsolutePos(bellPos),
				0,
				8).stream()
				.filter(sign -> sign.getType() == ActivitySign.Type.DISTURBANCE)
				.toList();
		context.assertEquals(signs.size(), 1,
				"one successful bell warning must publish exactly one disturbance activity sign");
		context.assertTrue(Math.abs(signs.getFirst().getStrength() - 11.0D) < 0.0001D,
				"bell warning activity strength must not be reinforced by heat/disturbance helpers");
		villager.discard();
		threat.discard();
		context.complete();
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "village_warning_isolation_roundtrip")
	public void villageEvidenceSnapshotRestoresWarningsPressureSignsAndBudgets(TestContext context) {
		prepareFloor(context);
		BlockPos bellPos = new BlockPos(4, 2, 4);
		context.setBlockState(bellPos, Blocks.BELL);
		var villager = context.spawnEntity(EntityType.VILLAGER, new BlockPos(3, 2, 4));
		var threat = context.spawnEntity(ModEntities.PACK_CROSSED, new BlockPos(2, 2, 4));
		threat.setAiDisabled(true);
		ServerWorld world = context.getWorld();
		BlockPos absoluteBell = context.getAbsolutePos(bellPos);
		ChunkPos bellChunk = new ChunkPos(absoluteBell);
		boolean warningBefore = VillagePressureManager.findRecentWarning(world, absoluteBell, 0).isPresent();
		double heatBefore = HeatManager.getHeat(world, bellChunk);
		double disturbanceBefore = DisturbanceManager.getDisturbance(world, bellChunk);
		int signsBefore = ActivitySignManager.getNearbySigns(world, absoluteBell, 0, 32).size();
		int fearBudgetBefore = VillageWarningEvidenceIsolation.currentVillagerFearWorkBudgetUsed(world);
		int pathBudgetBefore = VillageWarningEvidenceIsolation.currentVillagerPathProbeBudgetUsed(world);
		VillageWarningEvidenceIsolation.Snapshot local = VillageWarningEvidenceIsolation.capture(world);

		try {
			context.assertTrue(VillagePressureManager.tryAcquireVillagerFearWork(world),
					"isolation fixture must be able to consume shared villager fear work");
			var pathBudget = VillagePressureManager.createVillagerPathProbeBudget(world);
			context.assertTrue(pathBudget.tryAcquire(),
					"isolation fixture must be able to consume shared villager path work");
			VillagePressureManager.tryWarnFromVillager(villager, threat, pathBudget);
			context.assertTrue(VillagePressureManager.findRecentWarning(world, absoluteBell, 0).isPresent(),
					"isolation fixture must pollute shared recent-warning evidence before restore");
		} finally {
			local.restore(world);
		}

		context.assertTrue(
				VillagePressureManager.findRecentWarning(world, absoluteBell, 0).isPresent() == warningBefore,
				"snapshot restore must return recent-warning state to its exact pre-test value");
		context.assertTrue(Math.abs(HeatManager.getHeat(world, bellChunk) - heatBefore) < 0.0001D,
				"snapshot restore must return heat to its exact pre-test value");
		context.assertTrue(Math.abs(DisturbanceManager.getDisturbance(world, bellChunk) - disturbanceBefore) < 0.0001D,
				"snapshot restore must return disturbance to its exact pre-test value");
		context.assertEquals(ActivitySignManager.getNearbySigns(world, absoluteBell, 0, 32).size(), signsBefore,
				"snapshot restore must return activity signs to their exact pre-test value");
		context.assertEquals(VillageWarningEvidenceIsolation.currentVillagerFearWorkBudgetUsed(world), fearBudgetBefore,
				"snapshot restore must return shared fear-work budget usage to its pre-test value");
		context.assertEquals(VillageWarningEvidenceIsolation.currentVillagerPathProbeBudgetUsed(world), pathBudgetBefore,
				"snapshot restore must return shared path-probe budget usage to its pre-test value");

		var verificationBudget = VillagePressureManager.createVillagerPathProbeBudget(world);
		VillagePressureManager.tryWarnFromVillager(villager, threat, verificationBudget);
		context.assertTrue(VillagePressureManager.findRecentWarning(world, absoluteBell, 0).isPresent(),
				"restoring bell and villager-warning cooldown maps must allow the same fresh fixture warning again");
		villager.discard();
		threat.discard();
		context.complete();
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "village_warning_exhausted_adjacent")
	public void exhaustedProbeBudgetStillRingsFromCurrentValidBellStand(TestContext context) {
		prepareFloor(context);
		ServerWorld world = context.getWorld();
		BlockPos villagerPos = new BlockPos(3, 2, 4);
		BlockPos bellPos = villagerPos.east().up();
		context.setBlockState(bellPos, Blocks.BELL);
		var villager = context.spawnEntity(EntityType.VILLAGER, villagerPos);
		var threat = context.spawnEntity(ModEntities.PACK_CROSSED, new BlockPos(2, 2, 4));
		threat.setAiDisabled(true);
		BlockPos absoluteBell = context.getAbsolutePos(bellPos);
		ChunkPos bellChunk = new ChunkPos(absoluteBell);
		int warningsBefore = recentWarningCount();
		double heatBefore = HeatManager.getHeat(world, bellChunk);
		double disturbanceBefore = DisturbanceManager.getDisturbance(world, bellChunk);
		long warningAttemptTick = world.getTime();
		var exhaustedBudget = exhaustPathProbeBudget(world);

		VillagePressureManager.tryWarnFromVillager(villager, threat, exhaustedBudget);

		context.assertEquals(recentWarningCount(), warningsBefore + 1,
				"a pre-exhausted path budget must preserve the zero-probe warning when the villager already occupies a valid bell stand");
		context.assertTrue(VillagePressureManager.findRecentWarning(world, absoluteBell, 0).isPresent(),
				"the exhausted-budget current-stand path must publish the real bell warning");
		context.assertTrue(HeatManager.getHeat(world, bellChunk) > heatBefore,
				"the exhausted-budget current-stand path must preserve bell-warning heat side effects");
		context.assertTrue(DisturbanceManager.getDisturbance(world, bellChunk) > disturbanceBefore,
				"the exhausted-budget current-stand path must preserve bell-warning disturbance side effects");
		context.assertEquals(
				warningSearchCooldown(villager.getUuid()),
				warningAttemptTick + VillagePressureManager.pathBudgetRetryDelayTicks(villager.getUuid()),
				"zero-probe exhausted-budget success must retain the same short phased retry deadline");

		villager.discard();
		context.setBlockState(bellPos, Blocks.AIR);
		var controlVillager = context.spawnEntity(EntityType.VILLAGER, villagerPos);
		long seed = 0x6A09E667F3BCC909L;
		Random preview = Random.create(seed);
		preview.nextInt(40);
		int expectedNextRandom = preview.nextInt(1_000_000);
		controlVillager.getRandom().setSeed(seed);
		var controlBudget = VillagePressureManager.createVillagerPathProbeBudget(world);
		context.assertTrue(!controlBudget.tryAcquire() && controlBudget.isExhausted(),
				"control must begin with a genuinely pre-exhausted path budget");
		int warningsBeforeControl = recentWarningCount();
		long controlAttemptTick = world.getTime();

		VillagePressureManager.tryWarnFromVillager(controlVillager, threat, controlBudget);

		context.assertEquals(recentWarningCount(), warningsBeforeControl,
				"a pre-exhausted budget with no current-stand bell must not discover or publish a warning");
		context.assertEquals(
				warningSearchCooldown(controlVillager.getUuid()),
				controlAttemptTick + VillagePressureManager.pathBudgetRetryDelayTicks(controlVillager.getUuid()),
				"the no-bell control must retain the same short phased retry deadline");
		context.assertEquals(controlVillager.getRandom().nextInt(1_000_000), expectedNextRandom,
				"the exhausted-budget fast path must consume exactly the normal warning jitter draw before returning");
		controlVillager.discard();
		threat.discard();
		context.complete();
	}

	private static VillagePressureManager.VillagerPathProbeBudget exhaustPathProbeBudget(ServerWorld world) {
		var budget = VillagePressureManager.createVillagerPathProbeBudget(world);
		while (budget.tryAcquire()) {
			// Bounded by VillagePressureManager's per-server-tick probe cap.
		}
		if (!budget.isExhausted()) {
			throw new IllegalStateException("GameTest failed to exhaust villager path-probe budget");
		}
		return budget;
	}

	private static int recentWarningCount() {
		return ((List<?>) staticVillagePressureField("RECENT_WARNINGS")).size();
	}

	@SuppressWarnings("unchecked")
	private static long warningSearchCooldown(UUID villagerUuid) {
		return ((Map<UUID, Long>) staticVillagePressureField("VILLAGER_WARNING_SEARCH_COOLDOWNS"))
				.getOrDefault(villagerUuid, 0L);
	}

	private static Object staticVillagePressureField(String fieldName) {
		try {
			Field field = VillagePressureManager.class.getDeclaredField(fieldName);
			field.setAccessible(true);
			return field.get(null);
		} catch (ReflectiveOperationException exception) {
			throw new IllegalStateException("Unable to inspect VillagePressureManager GameTest state " + fieldName, exception);
		}
	}

	private static void prepareFloor(TestContext context) {
		for (int x = 0; x <= 7; x++) {
			for (int z = 0; z <= 7; z++) {
				context.setBlockState(new BlockPos(x, 1, z), Blocks.STONE);
			}
		}
	}
}
