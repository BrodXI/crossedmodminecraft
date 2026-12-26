package com.branrod.crossednomad.entity;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.branrod.crossednomad.config.ConfigManager;
import com.branrod.crossednomad.registry.ModEntities;

import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.entity.EntityData;
import net.minecraft.entity.SpawnReason;
import net.minecraft.item.Items;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.BlockPos;

/** Natural-spawn role sequencing through the production initialize path. */
public final class NamedCrewNaturalRoleGameTests implements FabricGameTest {
	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "named_crew_construction_supply", required = true)
	public void namedBuildersBorrowOnlyRealNearbyCrewSupplies(TestContext context) {
		NamedCrewCrossedEntity builder = context.spawnEntity(ModEntities.NAMED_CREW_CROSSED, new BlockPos(2, 2, 2));
		NamedCrewCrossedEntity helper = context.spawnEntity(ModEntities.NAMED_CREW_CROSSED, new BlockPos(4, 2, 2));
		NamedCrewCrossedEntity outsider = context.spawnEntity(ModEntities.NAMED_CREW_CROSSED, new BlockPos(3, 2, 3));
		try {
			UUID crew = UUID.randomUUID();
			builder.refreshBuildBlockBudget();
			helper.refreshBuildBlockBudget();
			outsider.refreshBuildBlockBudget();
			builder.makeCrewLeader(crew);
			helper.assignCrewRole(crew, builder.getUuid(), CrewRole.GUARD);
			outsider.assignCrewRole(UUID.randomUUID(), null, CrewRole.GUARD);
			builder.setAiDisabled(true);
			helper.setAiDisabled(true);
			outsider.setAiDisabled(true);
			int helperBefore = helper.getBuildBlocksAvailable();
			int outsiderBefore = outsider.getBuildBlocksAvailable();
			context.assertTrue(helperBefore > 0, "crew helper must have a real supply to contribute");
			while (builder.consumeBuildBlock()) {
				// Reproduce an exhausted active builder without waiting for 600 ticks.
			}
			context.assertEquals(builder.getBuildBlocksAvailable(), 0, "builder must be empty");
			context.assertTrue(builder.hasConstructionMaterial(), "nearby teammate should sustain an exhausted builder");
			Crossed supplier = builder.consumeConstructionMaterial();
			context.assertTrue(supplier == helper, "only the matching crew member may donate");
			context.assertEquals(helper.getBuildBlocksAvailable(), helperBefore - 1, "one real helper block must be debited");
			context.assertEquals(builder.getBuildBlocksAvailable(), 0, "exhausted builder must not mint blocks");
			context.assertEquals(outsider.getBuildBlocksAvailable(), outsiderBefore, "another crew must keep its budget");
			supplier.refundBuildBlock();
			context.assertEquals(helper.getBuildBlocksAvailable(), helperBefore, "a failed world place refunds the actual donor");

			BlockPos distant = context.getAbsolutePos(new BlockPos(20, 2, 2));
			helper.refreshPositionAndAngles(distant.getX() + 0.5D, distant.getY(), distant.getZ() + 0.5D, 0F, 0F);
			context.assertTrue(!builder.hasConstructionMaterial(), "remote teammates cannot supply a builder");
			context.assertTrue(builder.consumeConstructionMaterial() == null, "outsider blocks cannot bypass the crew boundary");
			context.assertEquals(outsider.getBuildBlocksAvailable(), outsiderBefore, "other crews remain untouched");
		} finally {
			builder.discard();
			helper.discard();
			outsider.discard();
		}
		context.complete();
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "named_crew_named_leader_banner", required = true)
	public void namedNaturalCrewHasOneVisibleNamedLeaderAndSmartUnbadgedMembers(TestContext context) {
		var settings = ConfigManager.get().namedCrews;
		boolean oldLeaderEnabled = settings.crewLeaderEnabled;
		boolean oldRolesEnabled = settings.crewRolesEnabled;
		double oldBruteChance = settings.bruteLeaderChance;
		List<NamedCrewCrossedEntity> spawned = new ArrayList<>();
		try {
			settings.crewRolesEnabled = true;
			settings.crewLeaderEnabled = true;
			// An ordinary leader. The Brute has his own name, no banner and his own test.
			settings.bruteLeaderChance = 0.0D;
			NaturalSpawn first = createNatural(context, new BlockPos(2, 2, 2), null, spawned);
			NaturalSpawn second = createNatural(context, new BlockPos(3, 2, 2), first.groupData(), spawned);
			NaturalSpawn third = createNatural(context, new BlockPos(4, 2, 2), second.groupData(), spawned);
			NamedCrewCrossedEntity leader = first.entity();
			context.assertTrue(leader.isCrewLeader() && leader.isHuntLeader(), "first member must lead both crew and hunt");
			context.assertTrue(leader.getEquippedStack(net.minecraft.entity.EquipmentSlot.OFFHAND).isOf(Items.RED_BANNER),
					"only the leader carries the red banner");
			context.assertTrue(leader.getCustomName() != null && leader.isCustomNameVisible(),
					"leader must display a persistent personal and crew name");
			context.assertTrue(leader.getCustomName().getString().contains(leader.getNamedCrewName()),
					"leader nameplate must identify its crew");
			for (NamedCrewCrossedEntity follower : new NamedCrewCrossedEntity[] {second.entity(), third.entity()}) {
				context.assertEquals(leader.getCrewId(), follower.getCrewId(), "followers must share crew identity");
				context.assertEquals(leader.getNamedCrewName(), follower.getNamedCrewName(), "crew name must be shared");
				context.assertEquals(leader.getUuid(), follower.getCrewLeaderUuid(), "followers keep the leader");
				context.assertTrue(!follower.getEquippedStack(net.minecraft.entity.EquipmentSlot.OFFHAND).isOf(Items.RED_BANNER),
						"ordinary Named followers must not carry leader banners");
				context.assertTrue(follower.getCustomName() == null, "followers must not wear leader nameplates");
				context.assertTrue(follower.canBuildToReach() && follower.canOpenCrossedDoors(),
						"followers must keep Named-level intelligent traversal and terrain tactics");
			}
		} finally {
			settings.bruteLeaderChance = oldBruteChance;
			settings.crewRolesEnabled = oldRolesEnabled;
			settings.crewLeaderEnabled = oldLeaderEnabled;
			discard(spawned);
		}
		context.complete();
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "named_solo_spawn_egg_unbadged", required = true)
	public void solitarySpawnEggIsSmartNamedWithoutPretendingToBeACrewLeader(TestContext context) {
		NamedCrewCrossedEntity entity = ModEntities.NAMED_CREW_CROSSED.create(context.getWorld());
		context.assertTrue(entity != null, "Named spawn egg fixture must create entity");
		try {
			BlockPos position = context.getAbsolutePos(new BlockPos(2, 2, 2));
			entity.refreshPositionAndAngles(position, 0F, 0F);
			entity.initialize(context.getWorld(), context.getWorld().getLocalDifficulty(position), SpawnReason.SPAWN_EGG, null);
			context.assertTrue(!entity.isCrewLeader() && !entity.isHuntLeader(),
					"spawn egg must not fabricate a one-person banner crew");
			context.assertTrue(!entity.getEquippedStack(net.minecraft.entity.EquipmentSlot.OFFHAND).isOf(Items.RED_BANNER),
					"ordinary Named must not carry the leader banner");
			context.assertTrue(entity.canBuildToReach() && entity.canOpenCrossedDoors(),
					"unbadged Named must retain advanced AI");
		} finally {
			entity.discard();
		}
		context.complete();
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "named_natural_leaderless_roles")
	public void leaderlessNaturalMembersAdvanceFromScoutToBreacher(TestContext context) {
		var settings = ConfigManager.get().namedCrews;
		boolean oldLeaderEnabled = settings.crewLeaderEnabled;
		boolean oldRangedEnabled = settings.rangedCrossedEnabled;
		List<NamedCrewCrossedEntity> spawned = new ArrayList<>();

		try {
			settings.crewLeaderEnabled = false;
			settings.rangedCrossedEnabled = true;
			NaturalSpawn firstSpawn = createNatural(context, new BlockPos(2, 2, 2), null, spawned);
			NaturalSpawn secondSpawn = createNatural(
					context,
					new BlockPos(3, 2, 2),
					firstSpawn.groupData(),
					spawned);
			NamedCrewCrossedEntity first = firstSpawn.entity();
			NamedCrewCrossedEntity second = secondSpawn.entity();

			context.assertEquals(first.getCrewRole(), CrewRole.SCOUT,
					"first natural member without a leader must begin at SCOUT");
			context.assertEquals(second.getCrewRole(), CrewRole.BREACHER,
					"second natural member without a leader must advance to BREACHER rather than repeat SCOUT");
		} finally {
			settings.crewLeaderEnabled = oldLeaderEnabled;
			settings.rangedCrossedEnabled = oldRangedEnabled;
			discard(spawned);
		}
		context.complete();
	}

	@GameTest(templateName = EMPTY_STRUCTURE, batchId = "named_natural_ranged_disabled")
	public void rangedDisabledNaturalSequenceNeverPersistsRangedRole(TestContext context) {
		var settings = ConfigManager.get().namedCrews;
		boolean oldLeaderEnabled = settings.crewLeaderEnabled;
		boolean oldRangedEnabled = settings.rangedCrossedEnabled;
		List<NamedCrewCrossedEntity> spawned = new ArrayList<>();

		try {
			settings.crewLeaderEnabled = true;
			settings.rangedCrossedEnabled = false;
			NaturalSpawn leaderSpawn = createNatural(context, new BlockPos(2, 2, 2), null, spawned);
			NaturalSpawn scoutSpawn = createNatural(
					context,
					new BlockPos(3, 2, 2),
					leaderSpawn.groupData(),
					spawned);
			NaturalSpawn breacherSpawn = createNatural(
					context,
					new BlockPos(4, 2, 2),
					scoutSpawn.groupData(),
					spawned);
			NaturalSpawn rangedSpawn = createNatural(
					context,
					new BlockPos(5, 2, 2),
					breacherSpawn.groupData(),
					spawned);
			NamedCrewCrossedEntity leader = leaderSpawn.entity();
			NamedCrewCrossedEntity scout = scoutSpawn.entity();
			NamedCrewCrossedEntity breacher = breacherSpawn.entity();
			NamedCrewCrossedEntity rangedSlot = rangedSpawn.entity();

			context.assertEquals(leader.getCrewRole(), CrewRole.LEADER,
					"control natural group must consume its enabled leader slot");
			context.assertEquals(scout.getCrewRole(), CrewRole.SCOUT,
					"first natural follower must retain the normal SCOUT slot");
			context.assertEquals(breacher.getCrewRole(), CrewRole.BREACHER,
					"second natural follower must retain the normal BREACHER slot");
			context.assertEquals(rangedSlot.getCrewRole(), CrewRole.GUARD,
					"disabled ranged slot must normalize to GUARD during natural initialization");
			context.assertTrue(rangedSlot.getCrewRole() != CrewRole.RANGED,
					"natural initialization must not persist a logical RANGED role while ranged Crossed are disabled");
		} finally {
			settings.crewLeaderEnabled = oldLeaderEnabled;
			settings.rangedCrossedEnabled = oldRangedEnabled;
			discard(spawned);
		}
		context.complete();
	}

	private static NaturalSpawn createNatural(
			TestContext context,
			BlockPos relativePos,
			EntityData groupData,
			List<NamedCrewCrossedEntity> spawned) {
		NamedCrewCrossedEntity entity = ModEntities.NAMED_CREW_CROSSED.create(context.getWorld());
		context.assertTrue(entity != null, "natural Named fixture must create an entity");
		BlockPos absolutePos = context.getAbsolutePos(relativePos);
		entity.refreshPositionAndAngles(
				absolutePos.getX() + 0.5D,
				absolutePos.getY(),
				absolutePos.getZ() + 0.5D,
				0.0F,
				0.0F);
		EntityData nextGroupData = entity.initialize(
				context.getWorld(),
				context.getWorld().getLocalDifficulty(absolutePos),
				SpawnReason.NATURAL,
				groupData);
		entity.setAiDisabled(true);
		entity.setNoGravity(true);
		entity.setPersistent();
		context.assertTrue(context.getWorld().spawnEntity(entity), "natural Named fixture must join the world");
		spawned.add(entity);
		return new NaturalSpawn(entity, nextGroupData);
	}

	private static void discard(List<NamedCrewCrossedEntity> spawned) {
		for (NamedCrewCrossedEntity entity : spawned) {
			entity.discard();
		}
	}

	private record NaturalSpawn(NamedCrewCrossedEntity entity, EntityData groupData) {
	}
}
