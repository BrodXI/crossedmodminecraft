package com.branrod.crossednomad.entity;

import java.util.ArrayList;
import java.util.List;

import com.branrod.crossednomad.config.ConfigManager;
import com.branrod.crossednomad.registry.ModEntities;

import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.entity.EntityData;
import net.minecraft.entity.SpawnReason;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.BlockPos;

/** Natural-spawn role sequencing through the production initialize path. */
public final class NamedCrewNaturalRoleGameTests implements FabricGameTest {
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
